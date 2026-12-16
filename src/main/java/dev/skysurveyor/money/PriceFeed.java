package dev.skysurveyor.money;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.zip.GZIPInputStream;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.skysurveyor.util.SafeWrite;

// io thread only (LiveMoney). reads public apis, sends nothing about u
final class PriceFeed {
	private static final Logger LOGGER = LoggerFactory.getLogger("Surveyor");
	// hypixel caches bazaar 60-300s i think, no point asking more
	static final long BAZAAR_MAX_AGE = 5 * 60_000L;
	// display choice, rare drops + campfire only
	static final long BINS_MAX_AGE = 30 * 60_000L;
	static final long NAMES_MAX_AGE = 7 * 24 * 60 * 60_000L;
	static final long RETRY_AFTER = 60_000L;
	// whole download incl body, request timeout stops at headers
	static final long DOWNLOAD_TIMEOUT_SECONDS = 60;
	private static final URI BAZAAR = URI.create("https://api.hypixel.net/v2/skyblock/bazaar");
	// skyhanni + firmament use elite, hysky = skyblockers (research/03)
	private static final List<URI> BINS = List.of(
			URI.create("https://api.eliteskyblock.com/resources/auctions/neu?mode=smooth"),
			URI.create("https://hysky.de/api/auctions/lowestbins"));
	private static final URI ITEMS = URI.create("https://api.hypixel.net/v2/resources/skyblock/items");
	// changes once a term (124 h), display choice
	static final long ELECTION_MAX_AGE = 10 * 60_000L;
	private static final URI ELECTION = URI.create("https://api.hypixel.net/v2/resources/skyblock/election");

	private final Path pricesFile;
	private final Path itemsFile;
	private final String userAgent;
	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
			.followRedirects(HttpClient.Redirect.NORMAL).build();

	private volatile boolean closed;
	private volatile CompletableFuture<?> download;
	private volatile PriceBook book = PriceBook.EMPTY;
	private volatile Map<String, String> names = Map.of();
	// id -> rarity
	private volatile Map<String, String> tiers = Map.of();
	// id -> item_model, id -> skin value + signature
	private volatile Map<String, String> models = Map.of();
	private volatile Map<String, List<String>> skins = Map.of();
	private volatile Set<String> skinIds = Set.of();
	private long namesAt;
	private long failedAt = Long.MIN_VALUE / 2;
	// failures of the newest fetch, null = none
	private volatile String lastFailure;
	private long electionTriedAt = Long.MIN_VALUE / 2;

	PriceFeed(Path folder, String version) {
		this.pricesFile = folder.resolve("prices.json");
		this.itemsFile = folder.resolve("items.json");
		this.userAgent = "Surveyor/" + version;
	}

	// any thread. queued config saves still run
	void close() {
		closed = true;
		CompletableFuture<?> running = download;
		if (running != null) running.cancel(true);
	}

	PriceBook book() {
		return book;
	}

	Map<String, String> names() {
		return names;
	}

	Map<String, String> tiers() {
		return tiers;
	}

	Map<String, String> models() {
		return models;
	}

	Map<String, List<String>> skins() {
		return skins;
	}

	void skinIds(Set<String> ids) {
		skinIds = Set.copyOf(ids);
	}

	void loadCache() {
		JsonObject prices = readJson(pricesFile);
		if (prices != null) {
			try {
				book = PriceBook.fromJson(prices);
			} catch (RuntimeException e) {
				LOGGER.warn("Ignoring broken {}: {}", pricesFile, e.toString());
			}
		}
		JsonObject cached = readJson(itemsFile);
		if (cached != null && cached.has("names") && cached.has("npc")) {
			try {
				Map<String, String> loaded = map(cached, "names", JsonElement::getAsString);
				book = book.withNpc(PriceBook.parseBins(cached.getAsJsonObject("npc")));
				names = loaded;
				// pre 0.25.0 caches have no rarities, older ones no models, refetch
				namesAt = cached.has("at") && cached.has("tiers") && cached.has("models") ? cached.get("at").getAsLong() : 0;
				if (cached.has("tiers")) tiers = map(cached, "tiers", JsonElement::getAsString);
				if (cached.has("models")) models = map(cached, "models", JsonElement::getAsString);
				if (cached.has("skins")) {
					Map<String, List<String>> loadedSkins = new HashMap<>();
					for (Map.Entry<String, JsonElement> e : cached.getAsJsonObject("skins").entrySet()) {
						List<String> parts = new ArrayList<>();
						e.getValue().getAsJsonArray().forEach(part -> parts.add(part.getAsString()));
						if (!parts.isEmpty()) loadedSkins.put(e.getKey(), List.copyOf(parts));
					}
					skins = Map.copyOf(loadedSkins);
				}
			} catch (RuntimeException e) {
				LOGGER.warn("Ignoring broken {}: {}", itemsFile, e.toString());
			}
		}
	}

	boolean stale(long now) {
		if (now - failedAt < RETRY_AFTER) return false;
		return now - book.bazaarAt() > BAZAAR_MAX_AGE || now - book.binsAt() > BINS_MAX_AGE || now - namesAt > NAMES_MAX_AGE;
	}

	// "Bazaar fetched, 1234 items", "Bazaar prices failed: IOException"
	private volatile Consumer<String> status = text -> {
	};

	void fetchStale(long now) {
		boolean changed = false;
		lastFailure = null;
		if (now - book.bazaarAt() > BAZAAR_MAX_AGE) {
			try {
				Map<String, ItemPrice> bazaar = nonEmpty(PriceBook.parseBazaar(get(BAZAAR)), "Bazaar");
				book = book.withBazaar(bazaar, System.currentTimeMillis());
				changed = true;
				status.accept("Bazaar fetched, " + bazaar.size() + " items");
			} catch (IOException | RuntimeException e) {
				failed("Bazaar", e);
			}
		}
		if (now - book.binsAt() > BINS_MAX_AGE) {
			Exception last = null;
			for (URI uri : BINS) {
				try {
					Map<String, Double> bins = nonEmpty(PriceBook.parseBins(get(uri)), uri.getHost());
					book = book.withBins(bins, System.currentTimeMillis());
					changed = true;
					status.accept("lowest BINs fetched from " + uri.getHost() + ", " + bins.size() + " items");
					last = null;
					break;
				} catch (IOException | RuntimeException e) {
					LOGGER.warn("Could not get lowest BIN prices from {}: {}", uri.getHost(), e.toString());
					last = e;
					if (e instanceof Interrupted || e instanceof Closed) break;
				}
			}
			// only when all failed, working fallback shouldnt pause refreshes
			if (last != null) failed("lowest BIN", last);
		}
		if (changed) writeJson(pricesFile, book.toJson());
		if (now - namesAt > NAMES_MAX_AGE) {
			try {
				JsonObject items = get(ITEMS);
				Map<String, Double> npc = ItemIds.parseNpcPrices(items);
				Map<String, String> parsed = nonEmpty(ItemIds.parseHypixelItems(items), "item list");
				names = Map.copyOf(parsed);
				tiers = Map.copyOf(ItemIds.parseTiers(items));
				models = Map.copyOf(ItemIds.parseModels(items));
				skins = Map.copyOf(ItemIds.parseSkins(items, skinIds));
				book = book.withNpc(npc);
				namesAt = System.currentTimeMillis();
				JsonObject json = new JsonObject();
				json.addProperty("at", namesAt);
				json.add("names", json(names, JsonPrimitive::new));
				json.add("npc", json(npc, JsonPrimitive::new));
				json.add("tiers", json(tiers, JsonPrimitive::new));
				json.add("models", json(models, JsonPrimitive::new));
				json.add("skins", json(skins, parts -> {
					JsonArray array = new JsonArray();
					parts.forEach(array::add);
					return array;
				}));
				writeJson(itemsFile, json);
				status.accept("item names fetched, " + names.size() + " items");
			} catch (IOException | RuntimeException e) {
				failed("item names and NPC", e);
			}
		}
	}

	// null = asked recently or failed. failure doesnt pause prices
	JsonObject fetchElection(long now) {
		if (now - electionTriedAt < ELECTION_MAX_AGE) return null;
		electionTriedAt = now;
		try {
			return get(ELECTION);
		} catch (IOException | RuntimeException e) {
			if (e instanceof Interrupted) Thread.currentThread().interrupt();
			LOGGER.warn("Could not get the election data: {}", e.toString());
			return null;
		}
	}

	// 200 w/ error body parses empty, never wipe the cache
	private static <T extends Map<?, ?>> T nonEmpty(T parsed, String what) throws IOException {
		if (parsed.isEmpty()) throw new IOException(what + " sent no prices");
		return parsed;
	}

	private void failed(String what, Exception e) {
		failedAt = System.currentTimeMillis();
		if (e instanceof Interrupted) Thread.currentThread().interrupt();
		LOGGER.warn("Could not get {} prices: {}", what, e.toString());
		String text = what + " prices failed: " + e.getClass().getSimpleName();
		lastFailure = lastFailure == null ? text : lastFailure + ", " + text;
		status.accept(text);
	}

	String lastFailure() {
		return lastFailure;
	}

	// io thread calls it, event log
	void onStatus(Consumer<String> value) {
		status = value;
	}

	private JsonObject get(URI uri) throws IOException {
		if (closed) throw new Closed();
		HttpRequest request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(30))
				.header("User-Agent", userAgent).header("Accept-Encoding", "gzip").GET().build();
		CompletableFuture<HttpResponse<byte[]>> pending = http.sendAsync(request, HttpResponse.BodyHandlers.ofByteArray());
		download = pending;
		HttpResponse<byte[]> response;
		try {
			if (closed) throw new Closed();
			response = pending.get(DOWNLOAD_TIMEOUT_SECONDS, TimeUnit.SECONDS);
		} catch (InterruptedException e) {
			pending.cancel(true);
			throw new Interrupted(e);
		} catch (TimeoutException e) {
			pending.cancel(true);
			throw new IOException(uri.getHost() + " took over " + DOWNLOAD_TIMEOUT_SECONDS + "s", e);
		} catch (CancellationException e) {
			throw new Closed();
		} catch (ExecutionException e) {
			if (e.getCause() instanceof IOException io) throw io;
			throw new IOException(uri.getHost() + " failed", e.getCause());
		} finally {
			download = null;
		}
		if (response.statusCode() != 200) throw new IOException(uri.getHost() + " answered " + response.statusCode());
		boolean gzip = response.headers().firstValue("Content-Encoding").filter("gzip"::equalsIgnoreCase).isPresent();
		try (InputStream body = new ByteArrayInputStream(response.body());
				InputStream in = gzip ? new GZIPInputStream(body) : body) {
			return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
		} catch (JsonParseException | IllegalStateException e) {
			throw new IOException(uri.getHost() + " sent unreadable json", e);
		}
	}

	private static <V> Map<String, V> map(JsonObject json, String key, Function<JsonElement, V> value) {
		Map<String, V> out = new HashMap<>();
		for (Map.Entry<String, JsonElement> e : json.getAsJsonObject(key).entrySet()) out.put(e.getKey(), value.apply(e.getValue()));
		return Map.copyOf(out);
	}

	private static <V> JsonObject json(Map<String, V> map, Function<V, JsonElement> value) {
		JsonObject out = new JsonObject();
		map.forEach((key, v) -> out.add(key, value.apply(v)));
		return out;
	}

	private static JsonObject readJson(Path file) {
		if (!Files.exists(file)) return null;
		try {
			return JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
		} catch (IOException | RuntimeException e) {
			LOGGER.warn("Could not read {}: {}", file, e.toString());
			return null;
		}
	}

	private static void writeJson(Path file, JsonObject json) {
		try {
			SafeWrite.write(file, json.toString());
		} catch (IOException e) {
			LOGGER.warn("Could not write {}: {}", file, e.toString());
		}
	}

	private static final class Closed extends IOException {
		Closed() {
			super("game closing");
		}
	}

	private static final class Interrupted extends IOException {
		Interrupted(InterruptedException cause) {
			super("interrupted", cause);
		}
	}
}
