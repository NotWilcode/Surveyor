package dev.skysurveyor.calc;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.stream.Collectors;

import dev.skysurveyor.Surveyor;
import dev.skysurveyor.data.CorpseLootTable;
import dev.skysurveyor.data.CorpseType;
import dev.skysurveyor.data.Patches;
import dev.skysurveyor.detection.Shaft;
import dev.skysurveyor.journal.BreakEntry;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.journal.JournalRun;
import dev.skysurveyor.journal.MiningEntry;
import dev.skysurveyor.journal.StatsRange;
import dev.skysurveyor.money.LiveMoney;
import dev.skysurveyor.money.PriceRules;
import dev.skysurveyor.money.ShaftValue;
import dev.skysurveyor.money.Valuer;
import dev.skysurveyor.settings.CalculatorSettings;
import dev.skysurveyor.settings.CalculatorSettings.KeyLoot;
import dev.skysurveyor.util.Guard;

// redone on journal, price or typed changes. built on its own thread, rest client thread
public final class LiveGuide {
	// display choice
	private static final long AGE_MILLIS = 3_600_000;

	private final ExecutorService worker = Executors.newSingleThreadExecutor(task -> {
		Thread thread = new Thread(task, "Surveyor guide");
		thread.setDaemon(true);
		return thread;
	});
	private final Executor client;
	// client thread. what the last build came from, null = not built
	private Inputs built;
	private long builtAt;
	private boolean pending;
	private Built last;
	// goes up when a build lands
	private int version;
	// last build threw
	private boolean failed;
	// worker only. LiveMoney's cache is client thread only
	private final Map<JournalEntry, ShaftValue> values = new IdentityHashMap<>();
	private final Map<MiningEntry, Double> outside = new IdentityHashMap<>();
	private int valuedAt = -1;
	private JournalEntry valuedFirst;
	private MiningEntry valuedFirstMining;

	// client = runs on the client thread
	public LiveGuide(Executor client) {
		this.client = client;
	}

	// config.json since 0.27.0-alpha.39
	public static StatsRange range() {
		return Surveyor.SETTINGS.get().calculator().range();
	}

	public static void range(StatsRange value) {
		Surveyor.SETTINGS.change(s -> s.withCalculator(s.calculator().withRange(value)));
	}

	// last built, starts a rebuild if stale. null = not built yet
	public YourNumbers numbers() {
		refresh();
		return cachedNumbers();
	}

	// last built, starts a rebuild if stale. null = no prices or not built yet
	public ShaftModel.Guide guide() {
		refresh();
		return cachedGuide();
	}

	// no rebuild, for the render thread. hud tick keeps it fresh. null = not built
	public YourNumbers cachedNumbers() {
		return last == null ? null : last.numbers;
	}

	public ShaftModel.Guide cachedGuide() {
		return last == null ? null : last.guide;
	}

	// no rebuild. NONE = not built
	public TunnelNumbers cachedTunnel() {
		return last == null ? TunnelNumbers.NONE : last.tunnel;
	}

	// no rebuild. newest mined shafts vs the guide
	public PastShafts.Check cachedPast() {
		return last == null ? PastShafts.Check.NONE : last.past;
	}

	// no rebuild. gems w/ a mined shaft, any fiesta or price
	public Set<String> cachedMeasured() {
		return last == null ? Set.of() : last.measured;
	}

	// no rebuild. cold pace for the freeze clock, null = none or not built
	public Double cachedColdPace() {
		return last == null ? null : FreezeClock.guidePrior(last.numbers, last.journalCold);
	}

	// null = not in a shaft, or too few cold changes to tell. hud + boost hold
	public Long freezeIn(Shaft shaft, long now) {
		if (shaft == null) return null;
		// the guide's prior, so hud + math screen agree
		Long at = FreezeClock.freezeAt(shaft.coldSteps(), cachedColdPace());
		return at == null ? null : Math.max(0, shaft.enteredAt() + at - now);
	}

	// no rebuild. what the last build read, for a report. null = not built
	public GuideRun.Setup cachedSetup() {
		return last == null ? null : last.setup;
	}

	// no rebuild. null = not built
	public Read cachedRead() {
		return last == null ? null : last.read;
	}

	// no rebuild. DONE = nothing missing or not built
	public GuideProgress cachedProgress() {
		return last == null ? GuideProgress.DONE : last.progress;
	}

	// screens redraw when it moves
	public int version() {
		return version;
	}

	// the log has why. next input change retries
	public boolean failed() {
		return failed;
	}

	// breaks split sessions too
	private record Inputs(int entries, JournalEntry firstEntry, int mining, MiningEntry firstMining, int breaks, BreakEntry firstBreak,
			int changes, int views, Map<String, Double> typed, KeyLoot keyLoot, StatsRange range, Fiesta.State fiesta, int minedShafts, String spawnGem) {
	}

	// all read on the client thread, worker only reads this
	private record Snapshot(Inputs inputs, long millis, List<JournalEntry> entries, List<MiningEntry> mining, List<BreakEntry> breaks,
			PriceRules rules, GuideRun.Setup setup) {
	}

	// journalCold = FreezeClock.prior of every entry, null = no cold shafts
	private record Built(YourNumbers numbers, ShaftModel.Guide guide, PastShafts.Check past, Set<String> measured, GuideProgress progress,
			Double journalCold, GuideRun.Setup setup, Read read, TunnelNumbers tunnel) {
	}

	// how many journal lines a build read, oldest 1st. a report pairs its setup w/ these, not the journal now
	public record Read(int entries, int mining, int breaks) {
	}

	// cheap if nothing changed, the build runs on the worker
	public void refresh() {
		// lands first, then the next call checks again
		if (pending) return;
		JournalRun journal = Surveyor.JOURNAL;
		CalculatorSettings settings = Surveyor.SETTINGS.get().calculator();
		Inputs now = new Inputs(journal.entryCount(), journal.firstEntry(), journal.miningCount(), journal.firstMining(), journal.breakCount(),
				journal.firstBreak(), Surveyor.MONEY.priceChanges(), journal.views(), settings.typed(), settings.keyLoot(), settings.range(), Surveyor.fiestaState(),
				settings.minedShafts().count(), settings.spawnGem());
		long millis = System.currentTimeMillis();
		// 7 days drops old sessions w/o a journal change
		boolean aged = settings.range() == StatsRange.LAST_7_DAYS && millis - builtAt >= AGE_MILLIS;
		if (!aged && now.equals(built)) return;
		Patches.Patch patch = Patches.defaults().newest();
		GuideRun.Setup setup = new GuideRun.Setup(now.typed(), now.keyLoot(), now.range(), now.minedShafts(), now.spawnGem(), now.fiesta(), millis,
				patch == null ? 0 : patch.startMillis());
		Snapshot snapshot = new Snapshot(now, millis, journal.entries(), journal.mining(0), journal.breaks(), Surveyor.MONEY.rules(), setup);
		LiveMoney money = Surveyor.MONEY;
		pending = true;
		try {
			CompletableFuture.supplyAsync(() -> Guard.get("guide build", () -> build(snapshot, money), () -> null), worker)
					.whenComplete((result, error) -> client.execute(() -> Guard.run("guide landed", () -> land(snapshot, result))));
		} catch (RejectedExecutionException e) {
			// closing
			pending = false;
		}
	}

	// client thread. null = it threw, marked done anyway, else it retries every tick
	private void land(Snapshot snapshot, Built result) {
		pending = false;
		built = snapshot.inputs();
		builtAt = snapshot.millis();
		failed = result == null;
		if (result != null) last = result;
		version++;
	}

	// worker thread
	private Built build(Snapshot s, LiveMoney money) {
		Inputs in = s.inputs();
		JournalEntry first = s.entries().isEmpty() ? null : s.entries().getFirst();
		MiningEntry firstMining = s.mining().isEmpty() ? null : s.mining().getFirst();
		// new file or prices = all again
		if (in.changes() != valuedAt || first != valuedFirst || firstMining != valuedFirstMining) {
			values.clear();
			outside.clear();
			valuedAt = in.changes();
			valuedFirst = first;
			valuedFirstMining = firstMining;
		}
		PriceRules rules = s.rules();
		Valuer fresh = money.freshValuer();
		// containsKey bc null is kept too
		GuideRun.Result run = GuideRun.run(s.entries(), s.mining(), s.breaks(), s.setup(), entry -> {
			if (values.containsKey(entry)) return values.get(entry);
			ShaftValue value = fresh.value(entry);
			values.put(entry, value);
			return value;
		}, entry -> {
			if (outside.containsKey(entry)) return outside.get(entry);
			Double value = fresh.total(entry);
			outside.put(entry, value);
			return value;
		}, rules);
		YourNumbers numbers = run.numbers();
		GuideProgress progress = GuideProgress.of(run.input(), run.learned(), GameData.defaults());
		ShaftModel.Guide guide = run.guide();
		// every shaft: layouts keep their own numbers whatever the range
		Set<String> measured = s.entries().stream().filter(e -> Learner.mined(e, GameData.defaults())).map(JournalEntry::shaftType)
				.collect(Collectors.toUnmodifiableSet());
		// not all in values yet, the learner only prices the range
		return new Built(numbers, guide, PastShafts.check(s.entries(), entry -> values.computeIfAbsent(entry, fresh::value), guide, numbers,
				GameData.defaults()), measured, progress, FreezeClock.prior(s.entries()), s.setup(),
				new Read(s.entries().size(), s.mining().size(), s.breaks().size()), run.tunnel());
	}

	// null = no prices yet. key loot already picked (withKeyLoot)
	static ShaftModel.Guide run(YourNumbers numbers, PriceRules rules) {
		if (rules == null) return null;
		Map<String, Double> prices = new HashMap<>();
		for (GameData.Gem gem : GameData.defaults().gems()) {
			Double perFine = rules.gemPerFine(ShaftValue.Part.MINED, gem.name());
			if (perFine != null) prices.put(gem.code(), perFine);
		}
		if (prices.isEmpty()) return null;
		Map<String, Double> keys = new HashMap<>();
		for (CorpseType type : CorpseType.KEY_LOOT) {
			Double key = rules.key(CorpseType.key(type.label()));
			if (key != null) keys.put(type.label(), key);
		}
		return ShaftModel.run(numbers, prices, rules.campfireCost(), keys, GameData.defaults());
	}

	// wiki table, own avg or none. typed always wins
	static YourNumbers withKeyLoot(YourNumbers numbers, PriceRules rules, KeyLoot choice) {
		YourNumbers.Num own = numbers.num(NumberId.KEY_LOOT);
		if (own.source() == YourNumbers.Source.SET) return numbers;
		if (choice == KeyLoot.OWN && own.source() == YourNumbers.Source.TRACKED) return numbers;
		double value = choice == KeyLoot.PRISTINE_ONLY ? 0 : wiki(rules, numbers.get(NumberId.EXTRA_ROLL), choice == KeyLoot.COMMON);
		return numbers.withNum(NumberId.KEY_LOOT, new YourNumbers.Num(value, YourNumbers.Source.CALCULATED, own.tracked(), own.basis(), own.basisText()));
	}

	// gems + crystals by tier + crystal settings, rest by id
	// common = rare rows at 0, still a roll (1 corpse in 9 gets one, nick 12-15)
	public static double wiki(PriceRules rules, double extraRoll, boolean common) {
		CorpseLootTable.Table table = CorpseLootTable.defaults().of(CorpseType.UMBER.label());
		return CorpseLootTable.value(table, row -> {
			if (common && table.rare(row)) return 0.0;
			Double each = rules.each(ShaftValue.Part.CORPSES, row.name());
			return each != null ? each : rules.sell(ShaftValue.Part.CORPSES, row.id());
		}, extraRoll).worth();
	}

	public void close() {
		worker.shutdownNow();
	}
}
