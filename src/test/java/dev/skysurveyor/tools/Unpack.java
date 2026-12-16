package dev.skysurveyor.tools;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.ToLongFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import dev.skysurveyor.money.ItemPrice;
import dev.skysurveyor.money.PriceBook;
import dev.skysurveyor.report.ReportText;

// --unpack <dir>: their data folder from a report, for replay and the screenshot test
public final class Unpack {
	private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().setPrettyPrinting().create();
	// zip files the game doesnt read
	private static final List<String> NOT_DATA = List.of("report.txt", "view.json", "log.txt");
	// "Window: 1920x1080, GUI scale 2" (Game section)
	private static final Pattern WINDOW = Pattern.compile("^Window: (\\d+)x(\\d+), GUI scale (\\d+)$");
	// shots.properties, read by build.gradle for -Preport
	static final String SHOTS = "shots.properties";

	private Unpack() {
	}

	// zip null = from the text alone. returns what it wrote
	static List<String> unpack(ReportText.Parsed report, Map<String, byte[]> zip, Path dir) throws IOException {
		Files.createDirectories(dir);
		List<String> wrote = new ArrayList<>();
		if (zip != null) {
			for (Map.Entry<String, byte[]> file : zip.entrySet()) {
				if (NOT_DATA.contains(file.getKey()) || file.getKey().endsWith("/")) continue;
				Path out = dir.resolve(file.getKey()).normalize();
				// zip slip
				if (!out.startsWith(dir.normalize())) continue;
				Files.createDirectories(out.getParent());
				Files.write(out, file.getValue());
				wrote.add(file.getKey());
			}
		} else {
			write(dir, "journal.jsonl", joined(report, "others", "session", "enteredAt"), wrote);
			write(dir, "mining.jsonl", joined(report, "others-mining", "mining", "at"), wrote);
			write(dir, "breaks.jsonl", joined(report, "others-breaks", "breaks", "from"), wrote);
			write(dir, "config.json", report.parts().get("config"), wrote);
			write(dir, "hud.json", report.parts().get("hud"), wrote);
			write(dir, "excluded.json", report.parts().get("excluded"), wrote);
			write(dir, "consumables.jsonl", report.parts().get("consumables"), wrote);
		}
		Prices prices = prices(report);
		if (!Files.exists(dir.resolve("prices.json"))) write(dir, "prices.json", GSON.toJson(prices.book()), wrote);
		write(dir, "items.json", GSON.toJson(prices.items()), wrote);
		write(dir, SHOTS, shots(report), wrote);
		return wrote;
	}

	private record Prices(JsonObject book, JsonObject items) {
	}

	// the prices the calc + coins asked for, as prices.json + items.json. only what the report holds
	static Prices prices(ReportText.Parsed report) {
		Map<String, ItemPrice> found = new TreeMap<>();
		Map<String, String> names = new TreeMap<>();
		long bazaarAt = 0;
		long binsAt = 0;
		for (String part : List.of("prices", "calc")) {
			if (!report.parts().containsKey(part)) continue;
			JsonObject json = JsonParser.parseString(report.parts().get(part)).getAsJsonObject();
			// ItemPrice writes itself as an array
			if (json.has("prices")) json.getAsJsonObject("prices").entrySet().forEach(e -> found.put(e.getKey(), GSON.fromJson(e.getValue(), ItemPrice.class)));
			if (json.has("names")) json.getAsJsonObject("names").entrySet().forEach(e -> names.put(e.getKey(), e.getValue().getAsString()));
			if (json.has("bazaarAt")) bazaarAt = json.get("bazaarAt").getAsLong();
			if (json.has("binsAt")) binsAt = json.get("binsAt").getAsLong();
		}
		Map<String, ItemPrice> bazaar = new HashMap<>();
		Map<String, Double> bins = new HashMap<>();
		JsonObject npc = new JsonObject();
		found.forEach((id, price) -> {
			if (price.buyOrder() != null || price.sellOffer() != null) bazaar.put(id, new ItemPrice(price.buyOrder(), price.sellOffer(), null));
			if (price.lowestBin() != null) bins.put(id, price.lowestBin());
			if (price.npcSell() != null) npc.addProperty(id, price.npcSell());
		});
		// prices.json the way the game writes it
		JsonObject book = PriceBook.EMPTY.withBazaar(bazaar, bazaarAt).withBins(bins, binsAt).toJson();
		JsonObject items = new JsonObject();
		// fresh, so the game doesnt refetch names over them
		items.addProperty("at", System.currentTimeMillis());
		JsonObject nameJson = new JsonObject();
		names.forEach(nameJson::addProperty);
		items.add("names", nameJson);
		items.add("npc", npc);
		items.add("tiers", new JsonObject());
		return new Prices(book, items);
	}

	// window, scale + the picked session for -Preport. null = not in the report
	static String shots(ReportText.Parsed report) {
		StringBuilder out = new StringBuilder("# from report " + report.id() + ", for ./gradlew runClientGameTest -Preport=<this folder>\n");
		ReportText.Section game = report.section("Game");
		if (game != null) {
			for (String line : game.lines()) {
				Matcher m = WINDOW.matcher(line);
				if (m.matches()) out.append("width=").append(m.group(1)).append("\nheight=").append(m.group(2)).append("\nscale=").append(m.group(3))
						.append('\n');
			}
		}
		String view = report.parts().get("view");
		if (view != null) {
			JsonObject session = JsonParser.parseString(view).getAsJsonObject().getAsJsonObject("session");
			if (session != null && session.has("id")) out.append("session=").append(session.get("id").getAsLong()).append('\n');
		}
		return out.toString();
	}

	// both parts, one line each, sorted by time like the file
	private static String joined(ReportText.Parsed report, String others, String own, String time) {
		List<String> lines = new ArrayList<>();
		for (String part : List.of(others, own)) {
			for (String line : report.parts().getOrDefault(part, "").split("\n")) {
				if (!line.isBlank()) lines.add(line);
			}
		}
		ToLongFunction<String> at = line -> {
			JsonElement value = JsonParser.parseString(line).getAsJsonObject().get(time);
			return value instanceof JsonPrimitive p && p.isNumber() ? p.getAsLong() : 0;
		};
		lines.sort(Comparator.comparingLong(at));
		return lines.isEmpty() ? null : String.join("\n", lines) + "\n";
	}

	private static void write(Path dir, String name, String text, List<String> wrote) throws IOException {
		if (text == null) return;
		Files.writeString(dir.resolve(name), text, StandardCharsets.UTF_8);
		wrote.add(name);
	}
}
