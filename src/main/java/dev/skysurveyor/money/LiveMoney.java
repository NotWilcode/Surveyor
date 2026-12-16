package dev.skysurveyor.money;

import java.nio.file.Path;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

import com.google.gson.JsonObject;

import dev.skysurveyor.data.ItemNames;
import dev.skysurveyor.data.SkyblockItems;
import dev.skysurveyor.detection.Shaft;
import dev.skysurveyor.detection.ShaftEvent;
import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.effects.Consumable;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.journal.JsonLinesFile;
import dev.skysurveyor.journal.MiningEntry;
import dev.skysurveyor.settings.LiveSettings;
import dev.skysurveyor.settings.MoneySettings;
import dev.skysurveyor.util.Guard;
import dev.skysurveyor.util.SmallFile;

// refresh on shaft entry + journal open, no timer, no traffic when idle
public final class LiveMoney {
	// display choice, older = failed or running, not that days prices
	static final long SNAPSHOT_MAX_AGE = 60 * 60_000L;
	public static final long BAZAAR_MAX_AGE = PriceFeed.BAZAAR_MAX_AGE;
	public static final long BINS_MAX_AGE = PriceFeed.BINS_MAX_AGE;

	private final ExecutorService io = Executors.newSingleThreadExecutor(task -> {
		Thread thread = new Thread(task, "Surveyor prices");
		thread.setDaemon(true);
		return thread;
	});
	private final AtomicBoolean refreshing = new AtomicBoolean();
	private final AtomicInteger changes = new AtomicInteger();
	// toggles redraw too but keep the value caches
	private final AtomicInteger excludedChanges = new AtomicInteger();
	private final LiveSettings config;
	// io thread
	private volatile Consumer<JsonObject> election = json -> {
	};
	private volatile Consumer<String> priceStatus = text -> {
	};
	// read by 3 threads, careful
	private volatile PriceFeed feed;
	// client thread only, saved entries only. cleared when changes() moves
	private final Map<JournalEntry, ShaftValue> values = new IdentityHashMap<>();
	private final Map<MiningEntry, List<ShaftValue.Line>> miningValues = new IdentityHashMap<>();
	private final Map<JournalEntry, ShaftValue> untaxedValues = new IdentityHashMap<>();
	private final Map<MiningEntry, List<ShaftValue.Line>> untaxedMining = new IdentityHashMap<>();
	private int valuesAt = -1;
	// client thread only
	private Shaft liveShaft;
	private int liveVersion;
	private int liveAt = -1;
	private ShaftValue liveValue;
	// set on the client thread, read anywhere
	private volatile Excluded excluded = Excluded.NONE;
	// null = not loaded yet, or a broken file still there
	private volatile Path excludedFile;
	// consumables.jsonl, loaded + new ones. null file = not started
	private final AtomicReference<List<ConsumableUse>> uses = new AtomicReference<>(List.of());
	private final AtomicInteger usesChanges = new AtomicInteger();
	private volatile JsonLinesFile<ConsumableUse> usesFile;
	// client thread
	private final ConsumableLog log = new ConsumableLog();
	// sales.jsonl, loaded + new ones (design 0.32 s5)
	private final AtomicReference<List<Sale>> sales = new AtomicReference<>(List.of());
	private final AtomicInteger salesChanges = new AtomicInteger();
	private volatile JsonLinesFile<Sale> salesFile;
	// client thread
	private final VanguardSales vanguard = new VanguardSales(TextPatterns.defaults());
	// key = changes + uses + sales changes, any thread
	private volatile SpendAt spendAt;

	private record SpendAt(int changes, int uses, int sales, Spend spend) {
	}

	private final Valuer cachedUntaxed = Valuer.of(this::untaxed, this::untaxedLines);
	private final Valuer cached = new Valuer() {
		@Override
		public ShaftValue value(JournalEntry entry) {
			return LiveMoney.this.value(entry);
		}

		@Override
		public List<ShaftValue.Line> lines(MiningEntry entry) {
			return LiveMoney.this.lines(entry);
		}

		@Override
		public Valuer untaxed() {
			return taxed() ? cachedUntaxed : null;
		}

		@Override
		public boolean ironman() {
			return settings().isIronman();
		}
	};

	public LiveMoney(LiveSettings config) {
		this.config = config;
		// hand edits seen by refresh()
		config.onChange((before, after) -> {
			if (!after.money().equals(before.money())) changes.incrementAndGet();
		});
	}

	// after config.start, its file loads on this io thread
	public void start(Path folder, String version, Supplier<Set<String>> skinIds) {
		feed = new PriceFeed(folder, version);
		feed.onStatus(text -> priceStatus.accept(text));
		run(() -> {
			feed.skinIds(skinIds.get());
			config.reloadIfChanged();
			feed.loadCache();
			ItemNames.use(itemNames());
			changes.incrementAndGet();
		});
		JsonLinesFile<ConsumableUse> consumables = new JsonLinesFile<>(folder.resolve(ConsumableUse.FILE), ConsumableUse.class,
				ConsumableUse::complete, this::run);
		usesFile = consumables;
		// queued 1st, so appends after it arent read twice
		consumables.load().thenAccept(read -> {
			if (read.isEmpty()) return;
			uses.updateAndGet(added -> concat(read, added));
			usesChanges.incrementAndGet();
		});
		JsonLinesFile<Sale> sold = new JsonLinesFile<>(folder.resolve(Sale.FILE), Sale.class, Sale::complete, this::run);
		salesFile = sold;
		sold.load().thenAccept(read -> {
			if (read.isEmpty()) return;
			sales.updateAndGet(added -> concat(read, added));
			salesChanges.incrementAndGet();
		});
		Path file = folder.resolve(Excluded.FILE);
		run(() -> {
			Excluded read = SmallFile.read(file, Excluded::fromJson, Excluded.NONE, "excluded shafts");
			if (read == null) return;
			excluded = read;
			excludedFile = file;
			excludedChanges.incrementAndGet();
		});
	}

	public Excluded excluded() {
		return excluded;
	}

	// what a session, day or range is worth. cached values, client thread only
	public SessionMoney sessionMoney() {
		return new SessionMoney(cached, excluded, spend());
	}

	// own consumables priced w/ todays settings + vanguard sales, any thread
	public Spend spend() {
		int now = changes.get();
		int added = usesChanges.get();
		int sold = salesChanges.get();
		SpendAt at = spendAt;
		if (at != null && at.changes() == now && at.uses() == added && at.sales() == sold) return at.spend();
		PriceBook book = book();
		MoneySettings settings = settings();
		Spend spend = Spend.of(uses.get(), settings, book.isEmpty() ? null : book::get).withSales(Sales.of(sales.get(), settings));
		spendAt = new SpendAt(now, added, sold, spend);
		return spend;
	}

	// sales of this session, any thread
	public List<Sale> sales(long session) {
		return sales.get().stream().filter(sale -> sale.session() == session).toList();
	}

	// a shaft just saved, client thread
	public void onShaftLeft(JournalEntry entry) {
		vanguard.onShaftLeft(entry);
	}

	// false = its items arent needed
	public boolean readsTradeMenu(String title) {
		return settings().vanguardSalesOn() && vanguard.isMenu(title);
	}

	// open container menu, client thread. false = not a trade menu
	public boolean onTradeMenu(String title, List<VanguardSales.Item> items) {
		return vanguard.onMenu(title, items);
	}

	// chat, client thread
	public void onTradeChat(String legacy, long at) {
		MoneySettings settings = settings();
		Sale sale = vanguard.onChat(legacy, at, settings.vanguardSalesOn() ? settings.vanguardMinutesUsed() : 0);
		JsonLinesFile<Sale> file = salesFile;
		if (sale == null || file == null) return;
		sales.updateAndGet(had -> concat(had, List.of(sale)));
		salesChanges.incrementAndGet();
		file.append(sale);
	}

	// every own use on file, any thread
	public List<ConsumableUse> uses() {
		return uses.get();
	}

	// own uses charged to this session, any thread
	public List<ConsumableUse> uses(long session) {
		return uses.get().stream().filter(use -> use.session() == session).toList();
	}

	// own use of a consumable, client thread. session null = none running
	public void used(Consumable consumable, long at, boolean splash, Long session) {
		var book = book();
		save(log.used(consumable, at, splash, PriceRules.saved(consumable, splash, book::get), session));
	}

	// every tick, client thread. running = its effect timer still on
	public void tickConsumables(Long session, Predicate<Consumable> running) {
		for (ConsumableUse use : log.tick(session, running)) save(use);
	}

	private void save(ConsumableUse use) {
		JsonLinesFile<ConsumableUse> file = usesFile;
		if (use == null || file == null) return;
		uses.updateAndGet(had -> concat(had, List.of(use)));
		usesChanges.incrementAndGet();
		file.append(use);
	}

	private static <T> List<T> concat(List<T> a, List<T> b) {
		List<T> all = new ArrayList<>(a);
		all.addAll(b);
		return List.copyOf(all);
	}

	// cached, client thread only. saved entries only
	public Valuer valuer() {
		return cached;
	}

	// uncached, any thread
	public Valuer freshValuer() {
		return valuation(settings());
	}

	// false till excluded.json loaded
	public boolean canExclude(JournalEntry entry) {
		return excludedFile != null && Excluded.canExclude(entry);
	}

	// client thread. saved in order on the io thread
	public void toggleExcluded(JournalEntry entry) {
		if (Excluded.canExclude(entry)) setExcluded(List.of(entry), !excluded.has(entry));
	}

	// picked shafts all in or all out, one save
	public void setExcluded(List<JournalEntry> entries, boolean out) {
		Path file = excludedFile;
		if (file == null) return;
		Excluded now = excluded;
		for (JournalEntry entry : entries) {
			if (Excluded.canExclude(entry) && now.has(entry) != out) now = now.toggle(entry);
		}
		if (now == excluded) return;
		Excluded saved = now;
		excluded = saved;
		excludedChanges.incrementAndGet();
		run(() -> SmallFile.write(file, saved.toJson()));
	}

	public void refresh() {
		if (feed == null || !refreshing.compareAndSet(false, true)) return;
		run(() -> {
			try {
				MoneySettings settings = settings();
				PriceBook book = feed.book();
				config.reloadIfChanged();
				long now = System.currentTimeMillis();
				Map<String, String> tiers = feed.tiers();
				if (feed.stale(now)) feed.fetchStale(now);
				if (feed.tiers() != tiers) ItemNames.use(itemNames());
				if (!settings().equals(settings) || feed.book() != book || feed.tiers() != tiers) changes.incrementAndGet();
				JsonObject mayor = feed.fetchElection(now);
				if (mayor != null) Guard.run("election", () -> election.accept(mayor));
			} finally {
				refreshing.set(false);
			}
		});
	}

	// io thread
	public void onPriceStatus(Consumer<String> listener) {
		priceStatus = listener;
	}

	// "Bazaar prices failed: IOException", newest fetch only. null = none
	public String lastPriceFailure() {
		PriceFeed now = feed;
		return now == null ? null : now.lastFailure();
	}

	// fetched w/ prices, called on the io thread
	public void onElection(Consumer<JsonObject> listener) {
		election = listener;
	}

	public void onEvent(ShaftEvent event) {
		if (event instanceof ShaftEvent.ShaftEntered) refresh();
	}

	// goes up on price, setting, excluded, consumable or sale change, screens redraw on it
	public int changes() {
		return changes.get() + excludedChanges.get() + usesChanges.get() + salesChanges.get();
	}

	// prices + settings only, for what keeps excluded shafts (calculator)
	public int priceChanges() {
		return changes.get();
	}

	public boolean refreshing() {
		return refreshing.get();
	}

	public MoneySettings settings() {
		return config.get().money();
	}

	public PriceBook book() {
		return feed == null ? PriceBook.EMPTY : feed.book();
	}

	// null = none yet
	public PriceRules rules() {
		PriceBook book = book();
		return book.isEmpty() ? null : new PriceRules(book::get, settings(), ids(), TextPatterns.defaults());
	}

	// every name we know, bundled wins
	public Map<String, String> allItemIds() {
		Map<String, String> out = new HashMap<>(feed == null ? Map.of() : feed.names());
		out.putAll(SkyblockItems.defaults().ids());
		return out;
	}

	// id -> rarity, empty till the item list is in
	public Map<String, String> tiers() {
		return feed == null ? Map.of() : feed.tiers();
	}

	// id -> item_model from hypixels list
	public Map<String, String> models() {
		return feed == null ? Map.of() : feed.models();
	}

	// id -> head texture value + signature
	public Map<String, List<String>> skins() {
		return feed == null ? Map.of() : feed.skins();
	}

	public ItemIds ids() {
		return ItemIds.bundled(feed == null ? Map.of() : feed.names());
	}

	private ItemNames itemNames() {
		ItemIds ids = ids();
		Map<String, String> tiers = feed.tiers();
		return new ItemNames(name -> {
			String id = ids.id(name);
			return id == null ? null : tiers.get(id);
		});
	}

	public JournalEntry withPrices(JournalEntry entry) {
		ShaftValue.Prices prices = forSnapshot(book(), entry.endedAt());
		if (prices == null) return entry.withPrices(Map.of());
		return entry.withPrices(ShaftValue.snapshot(entry, prices, settings(), ids(), TextPatterns.defaults()));
	}

	public MiningEntry withPrices(MiningEntry entry) {
		ShaftValue.Prices prices = forSnapshot(book(), entry.at());
		if (prices == null) return entry.withPrices(Map.of());
		return entry.withPrices(MiningValue.snapshot(entry, prices, settings(), ids(), TextPatterns.defaults()));
	}

	// no bazaar = npc/bin only, would undercut gems for good
	static boolean freshForSnapshot(PriceBook book, long end) {
		return book.hasBazaar() && end - book.bazaarAt() <= SNAPSHOT_MAX_AGE;
	}

	// null = nothing saved. old bins = bazaar items only, rest keep todays price
	// not just bins dropped: get() would save an npc only price for an ah item
	static ShaftValue.Prices forSnapshot(PriceBook book, long end) {
		if (!freshForSnapshot(book, end)) return null;
		if (end - book.binsAt() <= SNAPSHOT_MAX_AGE) return book::get;
		return id -> {
			ItemPrice price = book.get(id);
			return price == null || !price.onBazaar() ? null : new ItemPrice(price.buyOrder(), price.sellOffer(), null, price.npcSell());
		};
	}

	// null = no prices yet. saved entries only, cached
	// = valuer().value, gametest ScreenShots still calls it
	public ShaftValue value(JournalEntry entry) {
		return cached(values, entry, e -> compute(e, settings()));
	}

	// cached
	private ShaftValue untaxed(JournalEntry entry) {
		MoneySettings untaxed = untaxedSettings();
		return untaxed == null ? value(entry) : cached(untaxedValues, entry, e -> compute(e, untaxed));
	}

	private List<ShaftValue.Line> untaxedLines(MiningEntry entry) {
		MoneySettings untaxed = untaxedSettings();
		return untaxed == null ? lines(entry) : cached(untaxedMining, entry, e -> computeLines(e, untaxed));
	}

	// false = no tax line
	private boolean taxed() {
		return untaxedSettings() != null;
	}

	// null = no tax
	private MoneySettings untaxedSettings() {
		return Valuation.untaxedSettings(settings());
	}

	// containsKey bc null is cached too
	private <K, V> V cached(Map<K, V> map, K key, Function<K, V> compute) {
		clearIfChanged();
		if (map.containsKey(key)) return map.get(key);
		V value = compute.apply(key);
		map.put(key, value);
		return value;
	}

	private void clearIfChanged() {
		int now = changes.get();
		if (now == valuesAt) return;
		values.clear();
		miningValues.clear();
		untaxedValues.clear();
		untaxedMining.clear();
		valuesAt = now;
	}

	// null = no prices yet. saved entries only, cached
	private List<ShaftValue.Line> lines(MiningEntry entry) {
		return cached(miningValues, entry, e -> computeLines(e, settings()));
	}

	private List<ShaftValue.Line> computeLines(MiningEntry entry, MoneySettings settings) {
		return valuation(settings).lines(entry);
	}

	// todays prices
	public ShaftValue live(Shaft shaft) {
		int now = changes.get();
		if (shaft != liveShaft || shaft.version() != liveVersion || now != liveAt) {
			liveValue = compute(JournalEntry.of(shaft, 0, null, TextPatterns.defaults()));
			liveShaft = shaft;
			liveVersion = shaft.version();
			liveAt = now;
		}
		return liveValue;
	}

	private ShaftValue compute(JournalEntry entry) {
		return compute(entry, settings());
	}

	private ShaftValue compute(JournalEntry entry, MoneySettings settings) {
		return valuation(settings).value(entry);
	}

	private Valuation valuation(MoneySettings settings) {
		PriceBook book = book();
		return new Valuation(book.isEmpty() ? null : book::get, settings, ids());
	}

	// report: todays prices + fetched names the coins asked for, any thread
	public Valuation recording(Map<String, ItemPrice> prices, Map<String, String> names) {
		PriceBook book = book();
		return new Valuation(book.isEmpty() ? null : recorded(book, prices), settings(), recordedIds(names));
	}

	// report: same for the calculator. null = no prices yet
	public PriceRules recordingRules(Map<String, ItemPrice> prices, Map<String, String> names) {
		PriceBook book = book();
		return book.isEmpty() ? null : new PriceRules(recorded(book, prices), settings(), recordedIds(names), TextPatterns.defaults());
	}

	private static ShaftValue.Prices recorded(PriceBook book, Map<String, ItemPrice> prices) {
		return id -> {
			ItemPrice price = book.get(id);
			if (price != null) prices.put(id, price);
			return price;
		};
	}

	private ItemIds recordedIds(Map<String, String> names) {
		Map<String, String> fetched = feed == null ? Map.of() : feed.names();
		return ItemIds.bundled(new AbstractMap<>() {
			@Override
			public String get(Object name) {
				String id = fetched.get(name);
				if (id != null) names.put((String) name, id);
				return id;
			}

			@Override
			public Set<Map.Entry<String, String>> entrySet() {
				return fetched.entrySet();
			}
		});
	}

	public boolean usesSavedPrices(JournalEntry entry) {
		return Valuation.usesSaved(entry.prices(), settings());
	}

	// not shutdownNow, queued config saves must run
	public void close() {
		if (feed != null) feed.close();
		io.shutdown();
		try {
			if (!io.awaitTermination(5, TimeUnit.SECONDS)) io.shutdownNow();
		} catch (InterruptedException e) {
			io.shutdownNow();
			Thread.currentThread().interrupt();
		}
	}

	// config saves queue here too, behind a fetch
	public void run(Runnable task) {
		try {
			io.execute(task);
		} catch (RejectedExecutionException e) {
			refreshing.set(false);
		}
	}
}
