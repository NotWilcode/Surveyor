package dev.skysurveyor.hud;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.BiConsumer;
import java.util.function.IntFunction;
import java.util.function.IntSupplier;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.skysurveyor.journal.BreakEntry;
import dev.skysurveyor.journal.Breaks;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.journal.JournalStats;
import dev.skysurveyor.journal.MiningEntry;
import dev.skysurveyor.journal.PersonalBests;
import dev.skysurveyor.money.DropList;
import dev.skysurveyor.money.Excluded;
import dev.skysurveyor.money.MiningValue;
import dev.skysurveyor.money.MoneyStats;
import dev.skysurveyor.money.RareDrops;
import dev.skysurveyor.money.SessionMoney;
import dev.skysurveyor.money.ShaftValue;
import dev.skysurveyor.money.Spend;
import dev.skysurveyor.money.Valuer;
import dev.skysurveyor.money.Worth;
import dev.skysurveyor.progression.Goal;

// summed on io, new entries added on the client thread
public final class HudSums {
	private static final Logger LOGGER = LoggerFactory.getLogger("Surveyor");

	public record Journal(IntSupplier count, Supplier<JournalEntry> first, IntFunction<List<JournalEntry>> from,
			IntSupplier miningCount, Supplier<MiningEntry> firstMining, IntFunction<List<MiningEntry>> miningFrom,
			IntSupplier breakCount, Supplier<List<BreakEntry>> breaks) {
	}

	// valuer cached, client thread only. fresh uncached, any thread
	// shaft own values, excluded ones are taken out here
	public record Money(Supplier<Valuer> valuer, Supplier<Valuer> fresh, Supplier<Excluded> excluded, Supplier<Spend> spend) {
		public Money(Supplier<Valuer> valuer, Supplier<Valuer> fresh, Supplier<Excluded> excluded) {
			this(valuer, fresh, excluded, () -> Spend.NONE);
		}
	}

	// worth = SessionMoney.allTime of the saved entries, coins null = no prices or not summed yet. lines null = not summed yet
	// shafts + mining = entries summed so far. withShaft = their sessions w/ a shaft
	// waiting = summed mining of sessions w/o a shaft (yet), not in worth
	public record AllTime(Worth worth, int shafts, int mining, Set<Long> withShaft, List<MiningEntry> waiting, DropList.Lines shaftLines,
			DropList.Lines outsideLines) {
		public static final AllTime NONE = new AllTime(Worth.NONE, 0, 0, Set.of(), List.of(), null, null);

		// added was summed on top of this, so its sessions + waiting are the new ones
		AllTime plus(AllTime added) {
			return new AllTime(worth.plus(added.worth), shafts + added.shafts, mining + added.mining, added.withShaft, added.waiting,
					plusLines(shaftLines, added.shaftLines), plusLines(outsideLines, added.outsideLines));
		}

		// in the money
		public int counted() {
			return worth.counted();
		}

		// null = not worked out yet
		private static DropList.Lines plusLines(DropList.Lines a, DropList.Lines b) {
			if (a == null) return b;
			return b == null ? a : a.plus(b).summed();
		}
	}

	private final Journal journal;
	private final Money money;
	private final Executor io;
	private final Executor client;
	// the break after setting, client thread
	private final LongSupplier breakAfter;
	// client thread. at prices `at`, from these first entries on
	private AllTime allTime = AllTime.NONE;
	private int at = -1;
	private JournalEntry firstShaft;
	private MiningEntry firstMining;
	private boolean pending;
	// client thread
	private Map<String, PersonalBests.Result> pbResults = Map.of();
	private List<PersonalBests.Def> pbList;
	private int pbEntries = -1;
	private int pbChanges = -1;
	private JournalEntry pbFirst;
	private MiningEntry pbFirstMining;
	private int pbMining = -1;
	private int pbBreaks = -1;
	private long pbBreakAfter = -1;
	private boolean pbPending;
	// client thread. null = not summed for this goal yet
	private GoalSums goalSums;
	private List<Object> goalAt;
	private boolean goalPending;
	// io only. once per price or settings change
	// null values too (no prices), so containsKey not computeIfAbsent
	private final Map<JournalEntry, Double> nets = new IdentityHashMap<>();
	private final Map<MiningEntry, Double> outsideNets = new IdentityHashMap<>();
	// rare corpse drops of the same entries, for the coins / h pb
	private final Map<JournalEntry, RareDrops> rares = new IdentityHashMap<>();
	private int valuedAt = -1;

	// io = 1 thread, client = runs on the thread that calls the rest
	public HudSums(Journal journal, Money money, Executor io, Executor client) {
		this(journal, money, io, client, () -> Breaks.BREAK_MILLIS);
	}

	public HudSums(Journal journal, Money money, Executor io, Executor client, LongSupplier breakAfter) {
		this.journal = journal;
		this.money = money;
		this.io = io;
		this.client = client;
		this.breakAfter = breakAfter;
	}

	public AllTime allTime() {
		return allTime;
	}

	// client thread, every refresh. changes = LiveMoney.changes() read once
	public void update(int changes) {
		if (at == changes && firstShaft == journal.first().get() && firstMining == journal.firstMining().get()) {
			addNew();
			return;
		}
		if (pending) return;
		// all again on io, thousands = a hitch here
		List<JournalEntry> shafts = journal.from().apply(0);
		List<MiningEntry> mining = journal.miningFrom().apply(0);
		pending = true;
		if (!submit("all-time coins", () -> sum(shafts, mining, changes), (result, error) -> {
			pending = false;
			// marked done on error too, else it retries every refresh
			allTime = error == null ? result
					: new AllTime(allTime.worth, shafts.size(), mining.size(), allTime.withShaft, allTime.waiting, allTime.shaftLines, allTime.outsideLines);
			at = changes;
			firstShaft = shafts.isEmpty() ? null : shafts.getFirst();
			firstMining = mining.isEmpty() ? null : mining.getFirst();
		})) {
			// closing
			pending = false;
		}
	}

	// cached client values, same as the session line
	private void addNew() {
		int shafts = journal.count().getAsInt();
		int mining = journal.miningCount().getAsInt();
		if (allTime.shafts >= shafts && allTime.mining >= mining) return;
		List<JournalEntry> newShafts = allTime.shafts < shafts ? journal.from().apply(allTime.shafts) : List.of();
		List<MiningEntry> newMining = allTime.mining < mining ? journal.miningFrom().apply(allTime.mining) : List.of();
		// waiting first, a sessions first shaft brings its earlier mining in
		List<MiningEntry> candidates = new ArrayList<>(allTime.waiting);
		candidates.addAll(newMining);
		allTime = allTime.plus(sum(newShafts, candidates, newMining.size(), allTime.withShaft, money.valuer().get(), money.excluded().get(),
				new IdentityHashMap<>(), new IdentityHashMap<>(), new IdentityHashMap<>()));
	}

	// io thread
	private AllTime sum(List<JournalEntry> shafts, List<MiningEntry> mining, int changes) {
		forget(changes);
		return sum(shafts, mining, mining.size(), Set.of(), money.fresh().get(), money.excluded().get(), nets, rares, outsideNets);
	}

	// each entry valued once, its net kept in nets + outside, the worth sums those
	// count = how many of mining are new (the rest waited), before = withShaft so far
	private static AllTime sum(List<JournalEntry> shafts, List<MiningEntry> mining, int count, Set<Long> before, Valuer valuer, Excluded excluded,
			Map<JournalEntry, Double> nets, Map<JournalEntry, RareDrops> rares, Map<MiningEntry, Double> outside) {
		SessionMoney money = new SessionMoney(Valuer.ofNets(nets::get, outside::get), excluded);
		Set<Long> withShaft = new HashSet<>(before);
		withShaft.addAll(SessionMoney.withShaft(shafts));
		DropList.Lines shaftLines = new DropList.Lines();
		for (JournalEntry entry : money.inMoney(shafts)) {
			ShaftValue v = valuer.value(entry);
			nets.put(entry, MoneyStats.net(v));
			rares.put(entry, v == null ? null : v.rare());
			shaftLines.shaft(v);
		}
		// SessionMoney.allTimeMining split in one go, the rest waits
		List<MiningEntry> counted = new ArrayList<>();
		List<MiningEntry> waiting = new ArrayList<>();
		DropList.Lines outsideLines = new DropList.Lines();
		for (MiningEntry entry : mining) {
			if (!withShaft.contains(entry.sessionId())) {
				waiting.add(entry);
				continue;
			}
			counted.add(entry);
			List<ShaftValue.Line> l = valuer.lines(entry);
			outside.put(entry, total(l));
			outsideLines.outside(l);
		}
		return new AllTime(money.allTime(shafts, counted, withShaft), shafts.size(), count, Set.copyOf(withShaft), List.copyOf(waiting),
				shaftLines.summed(), outsideLines.summed());
	}

	// session drops: shafts in the money, the one ur in, mined outside
	static DropList.Lines sessionLines(SessionMoney money, Valuer valuer, List<JournalEntry> saved, ShaftValue inside,
			List<MiningEntry> mining) {
		DropList.Lines in = new DropList.Lines();
		for (JournalEntry entry : money.inMoney(saved)) in.shaft(valuer.value(entry));
		if (inside != null) in.shaft(inside);
		for (MiningEntry entry : mining) in.outside(valuer.lines(entry));
		return in;
	}

	// all-time drops: saved = the summed lines, + the shaft ur in (live null = no prices) + SessionMoney.runningMining
	static DropList.Lines allTimeLines(Valuer valuer, DropList.Lines saved, boolean inShaft, ShaftValue live, List<MiningEntry> running) {
		DropList.Lines in = inShaft ? saved.plus(new DropList.Lines().shaft(live)) : saved;
		if (running.isEmpty()) return in;
		DropList.Lines mined = new DropList.Lines();
		for (MiningEntry entry : running) mined.outside(valuer.lines(entry));
		return in.plus(mined);
	}

	private static Double total(List<ShaftValue.Line> lines) {
		return lines == null ? null : MiningValue.total(lines);
	}

	// client thread. wanted = a line or the editor reads a pb (sacks msgs every ~30 s)
	public void updatePbs(List<PersonalBests.Def> list, int changes, boolean wanted) {
		if (!wanted || pbPending) return;
		JournalEntry first = journal.first().get();
		MiningEntry firstMiningNow = journal.firstMining().get();
		// outside coins + breaks count in session pbs too
		if (list.equals(pbList) && journal.count().getAsInt() == pbEntries && changes == pbChanges && first == pbFirst
				&& firstMiningNow == pbFirstMining && journal.miningCount().getAsInt() == pbMining
				&& journal.breakCount().getAsInt() == pbBreaks && breakAfter.getAsLong() == pbBreakAfter) {
			return;
		}
		List<JournalEntry> all = journal.from().apply(0);
		List<MiningEntry> mining = journal.miningFrom().apply(0);
		List<BreakEntry> breaks = journal.breaks().get();
		pbList = list;
		pbEntries = all.size();
		pbChanges = changes;
		pbFirst = first;
		pbFirstMining = firstMiningNow;
		pbMining = journal.miningCount().getAsInt();
		pbBreaks = journal.breakCount().getAsInt();
		long after = breakAfter.getAsLong();
		pbBreakAfter = after;
		pbPending = true;
		if (!submit("personal bests", () -> pbs(list, all, mining, breaks, after, changes), (results, error) -> {
			pbPending = false;
			if (error == null) pbResults = results;
		})) {
			// closing, try again next time
			pbPending = false;
			pbList = null;
		}
	}

	// io thread
	private Map<String, PersonalBests.Result> pbs(List<PersonalBests.Def> list, List<JournalEntry> all, List<MiningEntry> mining,
			List<BreakEntry> breaks, long breakAfter, int changes) {
		keep(all, mining, changes);
		List<JournalStats.SessionSummary> sessions = JournalStats.sessions(all, mining, breaks, breakAfter);
		Excluded excluded = money.excluded().get();
		// nets kept between runs, a pb only needs those
		Valuer fresh = money.fresh().get();
		SessionMoney worth = new SessionMoney(Valuer.ofNets(entry -> net(fresh, entry), entry -> rare(fresh, entry), entry -> outsideNet(fresh, entry)), excluded,
				money.spend().get());
		Map<String, PersonalBests.Result> results = new HashMap<>();
		for (PersonalBests.Def def : list) results.put(PersonalBests.key(def), PersonalBests.best(def, all, sessions, worth));
		return results;
	}

	// saved sessions only: coins made since setAt + coins / h (progression design s9)
	public record GoalSums(long setAt, double made, Double perHour) {
	}

	// client thread. what was summed for setAt, null = not yet
	public GoalSums goal(long setAt) {
		return goalSums != null && goalSums.setAt() == setAt ? goalSums : null;
	}

	// client thread, every refresh while a goal is set
	public void updateGoal(long setAt, int changes) {
		if (goalPending) return;
		List<Object> at = List.of(setAt, changes, journal.count().getAsInt(), journal.miningCount().getAsInt(), journal.breakCount().getAsInt(),
				identity(journal.first().get()), identity(journal.firstMining().get()), breakAfter.getAsLong());
		if (at.equals(goalAt)) return;
		List<JournalEntry> all = journal.from().apply(0);
		List<MiningEntry> mining = journal.miningFrom().apply(0);
		List<BreakEntry> breaks = journal.breaks().get();
		long after = breakAfter.getAsLong();
		goalAt = at;
		goalPending = true;
		if (!submit("goal", () -> goalSums(setAt, all, mining, breaks, after, changes), (result, error) -> {
			goalPending = false;
			if (error == null) goalSums = result;
		})) {
			goalPending = false;
			goalAt = null;
		}
	}

	// a new journal load = new objects
	private static int identity(Object o) {
		return System.identityHashCode(o);
	}

	// io thread
	private GoalSums goalSums(long setAt, List<JournalEntry> all, List<MiningEntry> mining, List<BreakEntry> breaks, long breakAfter, int changes) {
		keep(all, mining, changes);
		List<JournalStats.SessionSummary> sessions = JournalStats.sessions(all, mining, breaks, breakAfter);
		Valuer fresh = money.fresh().get();
		SessionMoney worth = new SessionMoney(Valuer.ofNets(entry -> net(fresh, entry), entry -> rare(fresh, entry), entry -> outsideNet(fresh, entry)), money.excluded().get(),
				money.spend().get());
		return new GoalSums(setAt, Goal.made(worth, sessions, setAt), Goal.perHour(worth, sessions));
	}

	// io thread. values of other prices go, a smaller journal = reloaded, old keys go too
	private void keep(List<JournalEntry> all, List<MiningEntry> mining, int changes) {
		if (changes != valuedAt || nets.size() > all.size() || outsideNets.size() > mining.size()) forget(changes);
	}

	private void forget(int changes) {
		nets.clear();
		outsideNets.clear();
		rares.clear();
		valuedAt = changes;
	}

	// io thread, null = no prices
	private Double net(Valuer fresh, JournalEntry entry) {
		if (!nets.containsKey(entry)) value(fresh, entry);
		return nets.get(entry);
	}

	private RareDrops rare(Valuer fresh, JournalEntry entry) {
		if (!rares.containsKey(entry)) value(fresh, entry);
		return rares.get(entry);
	}

	// valued once for both
	private void value(Valuer fresh, JournalEntry entry) {
		ShaftValue v = fresh.value(entry);
		nets.put(entry, MoneyStats.net(v));
		rares.put(entry, v == null ? null : v.rare());
	}

	private Double outsideNet(Valuer fresh, MiningEntry entry) {
		if (!outsideNets.containsKey(entry)) outsideNets.put(entry, fresh.total(entry));
		return outsideNets.get(entry);
	}

	// client thread. shaft ur in counts for drystreaks
	public Map<String, String> pbTexts(List<PersonalBests.Def> list, String inShaftType, int metalTier) {
		Map<String, String> texts = new HashMap<>();
		for (PersonalBests.Def def : list) {
			PersonalBests.Result result = pbResults.get(PersonalBests.key(def));
			if (result == null) continue;
			String text = HudData.pbText(def, PersonalBests.live(def, result, inShaftType), metalTier);
			if (text != null) texts.put(PersonalBests.key(def), text);
		}
		return texts;
	}

	// false = not queued (closing)
	private <T> boolean submit(String what, Supplier<T> work, BiConsumer<T, Throwable> done) {
		try {
			CompletableFuture.supplyAsync(work, io).whenComplete((result, error) -> client.execute(() -> {
				if (error != null) LOGGER.warn("Could not work out {}", what, error);
				done.accept(result, error);
			}));
			return true;
		} catch (RejectedExecutionException e) {
			return false;
		}
	}
}
