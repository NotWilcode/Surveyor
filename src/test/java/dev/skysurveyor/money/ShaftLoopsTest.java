package dev.skysurveyor.money;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Stream;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import dev.skysurveyor.OldSaves;
import dev.skysurveyor.journal.BreakEntry;
import dev.skysurveyor.journal.Breaks;
import dev.skysurveyor.journal.EntryBuilder;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.journal.JournalFile;
import dev.skysurveyor.journal.JournalStats;
import dev.skysurveyor.journal.JournalStats.SessionSummary;
import dev.skysurveyor.journal.JsonLinesFile;
import dev.skysurveyor.journal.MiningEntry;
import dev.skysurveyor.journal.ShaftLoops;
import dev.skysurveyor.journal.ShaftLoops.Loop;
import dev.skysurveyor.money.ShaftValue.Line;
import dev.skysurveyor.money.ShaftValue.Part;
import dev.skysurveyor.settings.MoneySettings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

// loops + tail = the session (Docs/suggestions-0.29-design.md, add shafts up)
class ShaftLoopsTest {
	private static final long MIN = 60_000L;
	// made up session, round minutes so the sums read by hand
	private static final long START = 1_794_754_944_000L;

	private final Map<JournalEntry, ShaftValue> values = new HashMap<>();
	private final Map<MiningEntry, Double> outside = new HashMap<>();
	private final Valuer nets = Valuer.ofNets(e -> MoneyStats.net(values.get(e)), outside::get);

	private JournalEntry shaft(long entered, long millis, double net) {
		JournalEntry entry = EntryBuilder.entry().sessionId(START).shaftId("JADE_1").enteredAt(START + entered).durationMillis(millis).build();
		values.put(entry, new ShaftValue(List.of(new Line(Part.MINED, "Fine Jade Gemstone", 1, net)), List.of()));
		return entry;
	}

	private MiningEntry mined(long at, double coins) {
		MiningEntry entry = new MiningEntry(MiningEntry.VERSION, START, START + at, Map.of("Flawed Jade Gemstone", 1L), false, null);
		outside.put(entry, coins);
		return entry;
	}

	// 3 shafts: exits at 10, 25, 40 min, mining till 45
	// idle 12 to 18 before shaft 2 (counts from 14), a pause from 24 (in shaft 2) to 27 (after its exit)
	@Test
	void byHand() {
		JournalEntry a = shaft(2 * MIN, 8 * MIN, 10e6);
		JournalEntry b = shaft(20 * MIN, 5 * MIN, 20e6);
		JournalEntry c = shaft(30 * MIN, 10 * MIN, 30e6);
		List<MiningEntry> mining = List.of(mined(MIN, 1e6), mined(10 * MIN, 2e6), mined(11 * MIN, 3e6), mined(45 * MIN, 4e6));
		List<BreakEntry> breaks = List.of(new BreakEntry(BreakEntry.VERSION, START, START + 12 * MIN, START + 18 * MIN, null),
				new BreakEntry(BreakEntry.VERSION, START, START + 24 * MIN, START + 27 * MIN, "manual"));
		SessionSummary session = JournalStats.sessions(List.of(a, b, c), mining, breaks).getFirst();
		SessionMoney money = new SessionMoney(nets, Excluded.of(Set.of(b.enteredAt())));

		List<Loop> loops = ShaftLoops.of(session);
		Worth first = money.between(session, loops.get(0).from(), loops.get(0).to());
		// mining at the exit goes w/ that shaft
		assertEquals(13e6, first.coins(), 1e-6);
		assertEquals(10 * MIN, first.rateMillis());
		Worth second = money.between(session, loops.get(1).from(), loops.get(1).to());
		// excluded: its coins out, outside stays. 15 min - 4 idle - 1 paused, 5 inside off w/o the paused bit twice
		assertNull(second.shafts());
		assertEquals(3e6, second.coins(), 1e-6);
		assertEquals(10 * MIN, second.rateMillis());
		assertEquals(6 * MIN, second.moneyMillis());
		assertEquals(1, second.excluded());
		Worth third = money.between(session, loops.get(2).from(), loops.get(2).to());
		// the pause past the exit: 2 min of it here
		assertEquals(30e6, third.coins(), 1e-6);
		assertEquals(13 * MIN, third.rateMillis());
		Loop tail = ShaftLoops.tail(session);
		assertNull(tail.shaft());
		Worth after = money.between(session, tail.from(), tail.to());
		assertEquals(4e6, after.coins(), 1e-6);
		assertEquals(5 * MIN, after.rateMillis());

		same(money.of(session), first.plus(second).plus(third).plus(after), "by hand");
	}

	@TestFactory
	Stream<DynamicTest> oldSavesAddUp() {
		Valuation valuation = new Valuation(id -> null, MoneySettings.DEFAULTS, ItemIds.bundled(Map.of()));
		return OldSaves.withFile("journal.jsonl").stream().map(dir -> DynamicTest.dynamicTest(dir.getFileName().toString(), () -> {
			List<JournalEntry> entries = new JournalFile(dir.resolve("journal.jsonl"), Runnable::run).load().join();
			List<MiningEntry> mining = read(dir.resolve("mining.jsonl"), MiningEntry.class, e -> e.items() != null);
			List<BreakEntry> breaks = read(dir.resolve("breaks.jsonl"), BreakEntry.class, e -> e.to() > e.from());
			Set<Long> third = new LinkedHashSet<>();
			for (int i = 0; i < entries.size(); i += 3) {
				if (Excluded.canExclude(entries.get(i))) third.add(entries.get(i).enteredAt());
			}
			for (Excluded excluded : List.of(Excluded.NONE, Excluded.of(third))) {
				SessionMoney money = new SessionMoney(valuation, excluded);
				for (SessionSummary session : JournalStats.sessions(entries, mining, breaks)) {
					Worth sum = Worth.NONE;
					for (Loop loop : ShaftLoops.of(session)) sum = sum.plus(money.between(session, loop.from(), loop.to()));
					Loop tail = ShaftLoops.tail(session);
					sum = sum.plus(money.between(session, tail.from(), tail.to()));
					same(money.of(session), sum, dir.getFileName() + " session " + session.id());
					// many at once = one at a time, every 2nd loop like a pick
					List<Loop> picked = new ArrayList<>();
					List<Worth> each = new ArrayList<>();
					List<Loop> loops = ShaftLoops.of(session);
					for (int i = 0; i < loops.size(); i += 2) picked.add(loops.get(i));
					picked.add(tail);
					for (Loop loop : picked) each.add(money.between(session, loop.from(), loop.to()));
					assertEquals(each, money.between(session, picked), dir.getFileName() + " session " + session.id());
				}
			}
		}));
	}

	// counted the old way too, so the spans refactor changed nothing
	@Test
	void spansSumLikeBefore() {
		List<BreakEntry> breaks = List.of(new BreakEntry(BreakEntry.VERSION, START, START, START + 10 * MIN, null),
				new BreakEntry(BreakEntry.VERSION, START, START + 5 * MIN, START + 8 * MIN, "manual"),
				new BreakEntry(BreakEntry.VERSION, START, START + 20 * MIN, START + 21 * MIN, null));
		assertEquals(8 * MIN, Breaks.counted(breaks, START, START + 30 * MIN, Breaks.BREAK_MILLIS));
		assertEquals(3 * MIN, Breaks.within(Breaks.spans(breaks, START, START + 30 * MIN, Breaks.BREAK_MILLIS), START + 4 * MIN, START + 7 * MIN));
	}

	private static void same(Worth expected, Worth actual, String what) {
		near(expected.shafts(), actual.shafts(), what + " shafts");
		near(expected.outside(), actual.outside(), what + " outside");
		assertEquals(expected.counted(), actual.counted(), what + " counted");
		assertEquals(expected.valued(), actual.valued(), what + " valued");
		assertEquals(expected.excluded(), actual.excluded(), what + " excluded");
		assertEquals(expected.rateMillis(), actual.rateMillis(), what + " rate");
		assertEquals(expected.moneyMillis(), actual.moneyMillis(), what + " money");
	}

	private static void near(Double expected, Double actual, String what) {
		if (expected == null || actual == null) {
			assertEquals(expected, actual, what);
			return;
		}
		assertEquals(expected, actual, Math.max(1e-6, Math.abs(expected) * 1e-12), what);
	}

	private static <T> List<T> read(Path file, Class<T> type, Predicate<T> complete) throws Exception {
		if (!Files.exists(file)) return List.of();
		return new JsonLinesFile<>(file, type, complete, Runnable::run).load().join();
	}
}
