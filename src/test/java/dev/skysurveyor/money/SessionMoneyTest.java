package dev.skysurveyor.money;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.skysurveyor.OldSaves;
import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.journal.BreakEntry;
import dev.skysurveyor.journal.Breaks;
import dev.skysurveyor.journal.EntryBuilder;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.journal.JournalStats;
import dev.skysurveyor.journal.JournalStats.SessionSummary;
import dev.skysurveyor.journal.MiningEntry;
import dev.skysurveyor.journal.PersonalBests;
import dev.skysurveyor.money.ShaftValue.Line;
import dev.skysurveyor.money.ShaftValue.Part;
import dev.skysurveyor.report.SessionView;
import dev.skysurveyor.settings.MoneySettings;
import dev.skysurveyor.settings.MoneySettings.Crystals;
import dev.skysurveyor.settings.MoneySettings.GemTier;
import dev.skysurveyor.settings.MoneySettings.MetalTier;
import dev.skysurveyor.settings.MoneySettings.OldShafts;
import dev.skysurveyor.settings.MoneySettings.SellPrice;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SessionMoneyTest {
	private static final TextPatterns PATTERNS = TextPatterns.defaults();
	// made up prices, same as OutsideCoinsTest
	private static final Map<String, ItemPrice> PRICES = Map.of(
			"FLAWLESS_JADE_GEM", new ItemPrice(8_000_000.0, 8_100_000.0, null),
			"FINE_JADE_GEM", new ItemPrice(90_000.0, 95_000.0, null),
			"GLOSSY_GEMSTONE", new ItemPrice(50_000.0, 55_000.0, null),
			"GLACITE", new ItemPrice(8.0, 9.0, null));
	private static final ItemIds IDS = ItemIds.bundled(Map.of("Glossy Gemstone", "GLOSSY_GEMSTONE", "Glacite", "GLACITE"));
	private static final MoneySettings FINE = new MoneySettings(SellPrice.INSTA_SELL, GemTier.FINE, 1.125, OldShafts.THAT_DAY, Crystals.ZERO,
			false, MetalTier.ENCHANTED, MoneySettings.OwnMetal.INSTA_BUY);

	// rec 5 hour from OutsideCoinsTest: shafts 55.58M, outside 25.78M, 68:13 long
	private static final long START = 1_794_754_944_000L;
	private static final long LAST_EXIT = START + 68 * 60_000L + 13_000;
	private static final long RATE = LAST_EXIT - START;

	private final Map<JournalEntry, ShaftValue> shafts = new HashMap<>();
	private final Map<MiningEntry, Double> outside = new HashMap<>();
	private final Valuer nets = Valuer.ofNets(e -> MoneyStats.net(shafts.get(e)), outside::get);

	private JournalEntry shaft(long session, String id, long entered, long millis, Double net) {
		JournalEntry entry = EntryBuilder.entry().sessionId(session).shaftId(id).enteredAt(entered).durationMillis(millis).build();
		if (net != null) shafts.put(entry, new ShaftValue(List.of(new Line(Part.MINED, "Fine Jasper Gemstone", 1, net)), List.of()));
		return entry;
	}

	private MiningEntry outside(long session, long at, double coins) {
		MiningEntry entry = new MiningEntry(MiningEntry.VERSION, session, at, Map.of("Flawed Jade Gemstone", 1L), false, null);
		outside.put(entry, coins);
		return entry;
	}

	private JournalEntry jasper;
	private JournalEntry jade;

	private SessionSummary hour(List<BreakEntry> breaks) {
		jasper = shaft(START, "JASP_1", START + 60_000, 60_000, 30_000_000.0);
		jade = shaft(START, "JADE_1", LAST_EXIT - 600_000, 600_000, 25_580_000.0);
		List<MiningEntry> mining = List.of(outside(START, START + 30_000, 24_090_000), outside(START, LAST_EXIT - 600_000, 1_690_000));
		return JournalStats.sessions(List.of(jasper, jade), mining, breaks).getFirst();
	}

	private static BreakEntry pause(long from, long to) {
		return new BreakEntry(BreakEntry.VERSION, START, from, to, "manual");
	}

	private static BreakEntry idle(long from, long to) {
		return new BreakEntry(BreakEntry.VERSION, START, from, to, null);
	}

	@Test
	void plainSessionAsBefore() {
		SessionSummary session = hour(List.of());
		Worth worth = new SessionMoney(nets, Excluded.NONE).of(session);
		assertEquals(55_580_000, worth.shafts(), 1e-6);
		assertEquals(25_780_000, worth.outside(), 1e-6);
		assertEquals(81_360_000, worth.coins(), 1e-6);
		assertNull(worth.inside());
		assertEquals(RATE, worth.rateMillis());
		assertEquals(RATE, worth.moneyMillis());
		// 71.6M / h in money-tracker-design.md
		assertEquals(71_560_225, worth.perHour(), 1);
		assertEquals(2, worth.counted());
		assertEquals(2, worth.valued());
		assertEquals(0, worth.excluded());
	}

	@Test
	void exclusionTakesCoinsAndTimeInside() {
		SessionSummary session = hour(List.of());
		Excluded excluded = Excluded.of(Set.of(jade.enteredAt()));
		Worth worth = new SessionMoney(nets, excluded).of(session);
		assertEquals(30_000_000, worth.shafts(), 1e-6);
		assertEquals(55_780_000, worth.coins(), 1e-6);
		assertEquals(1, worth.counted());
		assertEquals(1, worth.excluded());
		assertEquals(RATE, worth.rateMillis());
		assertEquals(RATE - 600_000, worth.moneyMillis());
		assertEquals(600_000, worth.excludedMillis());
		assertEquals(55_780_000 * 3_600_000.0 / (RATE - 600_000), worth.perHour(), 1e-3);
	}

	// review 12-07
	@Test
	void pauseInsideAnExcludedShaftCountsOnce() {
		Excluded out = Excluded.of(Set.of(LAST_EXIT - 600_000));
		long from = LAST_EXIT - 600_000 + 1;
		Worth paused = new SessionMoney(nets, out).of(hour(List.of(pause(from, from + 300_000))));
		assertEquals(RATE - 300_000, paused.rateMillis());
		assertEquals(RATE - 600_000, paused.moneyMillis());
		// a break past its 2 min, same
		Worth idle = new SessionMoney(nets, out).of(hour(List.of(idle(from, from + 300_000))));
		assertEquals(RATE - 180_000, idle.rateMillis());
		assertEquals(RATE - 600_000, idle.moneyMillis());
	}

	@Test
	void outsidePerHourKeepsExcludedTime() {
		SessionSummary session = hour(List.of());
		Worth worth = new SessionMoney(nets, Excluded.of(Set.of(jade.enteredAt()))).of(session);
		assertEquals(25_780_000 * 3_600_000.0 / RATE, worth.outsidePerHour(), 1e-3);
		assertEquals(session.perHour(worth.outside(), session.end()), worth.outsidePerHour(), 1e-6);
	}

	@Test
	void everyShaftExcludedLeavesOutside() {
		SessionSummary session = hour(List.of());
		Worth worth = new SessionMoney(nets, Excluded.of(Set.of(jasper.enteredAt(), jade.enteredAt()))).of(session);
		assertNull(worth.shafts());
		assertEquals(25_780_000, worth.coins(), 1e-6);
		assertEquals(0, worth.counted());
		assertEquals(2, worth.excluded());
		assertEquals(RATE - 660_000, worth.moneyMillis());
	}

	@Test
	void noPricesGivesNullsNotZeros() {
		SessionSummary session = hour(List.of());
		Worth worth = new SessionMoney(Valuer.ofNets(e -> null, m -> null), Excluded.NONE).of(session);
		assertNull(worth.shafts());
		assertNull(worth.outside());
		assertNull(worth.coins());
		assertNull(worth.perHour());
		assertNull(worth.outsidePerHour());
		assertEquals(2, worth.counted());
		assertEquals(0, worth.valued());
		assertEquals(RATE, worth.rateMillis());

		shafts.remove(jade);
		assertEquals(1, new SessionMoney(nets, Excluded.NONE).of(session).valued());
	}

	@Test
	void noRateUnderFiveMinutes() {
		JournalEntry quick = shaft(START, "JASP_1", START + 180_000, 60_000, 1_000_000.0);
		SessionSummary session = JournalStats.sessions(List.of(quick), List.of(outside(START, START + 1_000, 500_000)), List.of()).getFirst();
		Worth worth = new SessionMoney(nets, Excluded.NONE).of(session);
		assertEquals(240_000, worth.rateMillis());
		assertEquals(1_500_000, worth.coins(), 1e-6);
		assertNull(worth.perHour());
		assertNull(worth.outsidePerHour());
	}

	// MoneyStatsTest: 5M over 9 min, start to the last shafts end
	@Test
	void rateRunsToTheLastShaftsEnd() {
		List<JournalEntry> entries = new ArrayList<>();
		for (int i = 0; i < 5; i++) entries.add(shaft(0, "JASP_1", i * 120_000L, 60_000, 1_000_000.0));
		Worth worth = new SessionMoney(nets, Excluded.NONE).of(JournalStats.sessions(entries).getFirst());
		assertEquals(540_000, worth.moneyMillis());
		assertEquals(5_000_000 * 60 / 9.0, worth.perHour(), 1e-6);
	}

	// OutsideCoinsTest.sessionEndsAtItsLastActivity: tunnels after the last shaft count w/ their time
	@Test
	void miningAfterTheLastShaftCounts() {
		JournalEntry first = shaft(START, "JASP_1", START + 60_000, 60_000, 30_000_000.0);
		JournalEntry last = shaft(START, "JADE_1", LAST_EXIT - 600_000, 600_000, 25_580_000.0);
		List<MiningEntry> mining = List.of(outside(START, START + 30_000, 24_090_000), outside(START, LAST_EXIT + 600_000, 2_000_000));
		Worth worth = new SessionMoney(nets, Excluded.NONE).of(JournalStats.sessions(List.of(first, last), mining, List.of()).getFirst());
		assertEquals(LAST_EXIT + 600_000 - START, worth.moneyMillis());
		assertEquals(81_670_000, worth.coins(), 1e-6);
		assertEquals(81_670_000 * 3_600_000.0 / (LAST_EXIT + 600_000 - START), worth.perHour(), 1e-3);
	}

	// OutsideCoinsTest.taxLineAddsUpToBeforeTax: 11 fine jade 990k, 2 glossy 100k, 100 glacite 800
	@Test
	void taxLine() {
		JournalEntry key = shaft(START, "UMBE_1", START + 60_000, 60_000, null);
		shafts.put(key, new ShaftValue(List.of(new Line(Part.KEYS, "Umber Key", 1, -3_000_000.0)), List.of()));
		Map<String, Long> items = new LinkedHashMap<>();
		items.put("Flawed Jade Gemstone", 800L);
		items.put("Glossy Gemstone", 2L);
		items.put("Rough Jade Gemstone", 6_400L);
		items.put("Glacite", 100L);
		List<MiningEntry> mining = List.of(new MiningEntry(MiningEntry.VERSION, START, START + 30_000, items, false, null));
		List<JournalEntry> entries = List.of(key);

		SessionMoney money = new SessionMoney(lines(FINE, true), Excluded.NONE);
		MoneyStats taxed = money.breakdown(entries, mining);
		assertEquals(1_090_800 * 0.98875, taxed.income(), 1e-6);
		double tax = money.tax(entries, mining, taxed);
		assertEquals(1_090_800 * 0.01125, tax, 1e-6);
		assertEquals(1_090_800, taxed.income() + tax, 1e-6);
		// no twin = no tax line
		assertEquals(0, new SessionMoney(lines(FINE, false), Excluded.NONE).tax(entries, mining, taxed));
	}

	private Valuer lines(MoneySettings settings, boolean twin) {
		Valuer untaxed = twin ? lines(settings.withBazaarTax(0), false) : null;
		return new Valuer() {
			@Override
			public ShaftValue value(JournalEntry entry) {
				return shafts.get(entry);
			}

			@Override
			public List<Line> lines(MiningEntry entry) {
				return MiningValue.lines(entry, PRICES::get, settings, IDS, PATTERNS);
			}

			@Override
			public Valuer untaxed() {
				return untaxed;
			}
		};
	}

	@Test
	void rangeIsTheSumOfItsSessions() {
		SessionSummary first = hour(List.of());
		long later = START + 86_400_000L;
		JournalEntry next = shaft(later, "JASP_1", later + 60_000, 600_000, 12_000_000.0);
		SessionSummary second = JournalStats.sessions(List.of(next), List.of(outside(later, later + 30_000, 2_000_000)), List.of()).getFirst();
		Excluded excluded = Excluded.of(Set.of(jade.enteredAt()));
		SessionMoney money = new SessionMoney(nets, excluded);
		Worth range = money.of(List.of(first, second));
		Worth a = money.of(first);
		Worth b = money.of(second);
		assertEquals(a.coins() + b.coins(), range.coins(), 1e-6);
		assertEquals(a.outside() + b.outside(), range.outside(), 1e-6);
		assertEquals(a.moneyMillis() + b.moneyMillis(), range.moneyMillis());
		assertEquals(a.rateMillis() + b.rateMillis(), range.rateMillis());
		assertEquals(2, range.counted());
		assertEquals(1, range.excluded());
		assertEquals(RATE - 600_000 + second.rateMillis(), range.moneyMillis());
		assertEquals(Worth.NONE, money.of(List.of()));
	}

	@Test
	void breakdownTotalIsTheWorthsCoins() {
		SessionSummary session = hour(List.of());
		Valuer lined = Valuer.of(shafts::get, e -> List.of(new Line(Part.MINED, "Flawed Jade Gemstone", 1, outside.get(e))));
		for (Excluded excluded : List.of(Excluded.NONE, Excluded.of(Set.of(jade.enteredAt())))) {
			SessionMoney money = new SessionMoney(lined, excluded);
			MoneyStats breakdown = money.breakdown(session);
			Worth worth = money.of(session);
			assertEquals(worth.coins(), breakdown.total(), 1e-6);
			assertEquals(worth.shafts(), breakdown.coins(), 1e-6);
			assertEquals(worth.valued(), breakdown.valued());
		}
	}

	// pbs: those shafts only, no outside coins, the whole money time
	@Test
	void sessionByShaftType() {
		SessionSummary session = hour(List.of());
		SessionMoney money = new SessionMoney(nets, Excluded.NONE);
		Worth jasp = money.of(session, "JASP");
		assertEquals(30_000_000, jasp.shafts(), 1e-6);
		assertNull(jasp.outside());
		assertEquals(30_000_000, jasp.coins(), 1e-6);
		assertEquals(1, jasp.counted());
		assertEquals(RATE, jasp.moneyMillis());
		assertEquals(money.of(session), money.of(session, null));
		assertNull(money.of(session, "TOPA").coins());

		// other types excluded time still comes off
		Worth less = new SessionMoney(nets, Excluded.of(Set.of(jade.enteredAt()))).of(session, "JASP");
		assertEquals(0, less.excluded());
		assertEquals(RATE - 600_000, less.moneyMillis());
	}

	@Test
	void liveWithAShaft() {
		JournalEntry first = shaft(START, "JASP_1", START + 60_000, 60_000, 30_000_000.0);
		List<MiningEntry> mining = List.of(outside(START, START + 30_000, 24_090_000));
		long now = START + 600_000;
		SessionMoney money = new SessionMoney(nets, Excluded.NONE);
		Worth worth = money.live(START, List.of(first), mining, List.of(), Breaks.BREAK_MILLIS, now, null);
		assertEquals(54_090_000, worth.coins(), 1e-6);
		assertEquals(600_000, worth.rateMillis());
		assertEquals(54_090_000 * 6.0, worth.perHour(), 1e-3);
		SessionSummary saved = new SessionSummary(START, List.of(first), mining, List.of());
		assertEquals(saved.rateMillis(now), worth.moneyMillis());

		// a pause going on now
		Worth paused = money.live(START, List.of(first), mining, List.of(pause(START + 300_000, now)), Breaks.BREAK_MILLIS, now, null);
		assertEquals(300_000, paused.rateMillis());

		// saved one excluded
		Excluded out = Excluded.of(Set.of(first.enteredAt()));
		Worth less = new SessionMoney(nets, out).live(START, List.of(first), mining, List.of(), Breaks.BREAK_MILLIS, now, null);
		assertEquals(24_090_000, less.coins(), 1e-6);
		assertEquals(540_000, less.moneyMillis());
		assertEquals(saved.rateMillis(now) - first.durationMillis(), less.moneyMillis());
	}

	@Test
	void liveWithoutAShaftYet() {
		List<MiningEntry> mining = List.of(outside(START, START + 30_000, 24_090_000));
		Worth worth = new SessionMoney(nets, Excluded.NONE).live(START, List.of(), mining, List.of(), Breaks.BREAK_MILLIS, START + 400_000, null);
		assertNull(worth.shafts());
		assertEquals(24_090_000, worth.coins(), 1e-6);
		assertEquals(400_000, worth.rateMillis());
		assertEquals(0, worth.counted());
		assertEquals(24_090_000 * 9.0, worth.perHour(), 1e-3);
	}

	@Test
	void liveInsideAShaft() {
		JournalEntry first = shaft(START, "JASP_1", START + 60_000, 60_000, 30_000_000.0);
		List<MiningEntry> mining = List.of(outside(START, START + 30_000, 24_090_000));
		Worth worth = new SessionMoney(nets, Excluded.NONE).live(START, List.of(first), mining, List.of(), Breaks.BREAK_MILLIS, START + 600_000, 5_000_000.0);
		assertEquals(30_000_000, worth.shafts(), 1e-6);
		assertEquals(5_000_000, worth.inside(), 1e-6);
		assertEquals(59_090_000, worth.coins(), 1e-6);
		assertEquals(1, worth.counted());
		assertEquals(59_090_000 * 6.0, worth.perHour(), 1e-3);
	}

	// hud all time = what stats shows: a saved session w/o a shaft doesnt count
	@Test
	void hudAllTimeIsWhatStatsShows() {
		SessionSummary session = hour(List.of());
		long later = START + 10 * 3_600_000L;
		MiningEntry noShaft = outside(later, later + 60_000, 2_000_000);
		List<MiningEntry> mining = List.of(session.mining().get(0), session.mining().get(1), noShaft);
		SessionMoney money = new SessionMoney(nets, Excluded.of(Set.of(jade.enteredAt())));
		Worth worth = money.allTime(session.entries(), mining);
		assertEquals(30_000_000, worth.shafts(), 1e-6);
		assertEquals(25_780_000, worth.outside(), 1e-6);
		assertEquals(1, worth.counted());
		assertEquals(1, worth.excluded());
		assertEquals(0, worth.rateMillis());
		assertEquals(List.of(jasper), money.inMoney(session.entries()));
		assertEquals(session.mining(), SessionMoney.allTimeMining(mining, SessionMoney.withShaft(session.entries())));
		Worth stats = money.of(JournalStats.sessions(session.entries(), mining, List.of()));
		assertEquals(stats.coins(), worth.coins(), 1e-6);
		assertEquals(stats.outside(), worth.outside(), 1e-6);
	}

	// running w/o a shaft counts live, its mining stays once it has one
	@Test
	void hudAllTimeRunningSession() {
		SessionSummary session = hour(List.of());
		long later = START + 10 * 3_600_000L;
		MiningEntry first = outside(later, later + 60_000, 2_000_000);
		List<MiningEntry> mining = List.of(session.mining().get(0), session.mining().get(1), first);
		SessionMoney money = new SessionMoney(nets, Excluded.NONE);
		Worth saved = money.allTime(session.entries(), mining);
		assertEquals(25_780_000, saved.outside(), 1e-6);

		// no shaft yet
		Worth live = money.allTime(saved, List.of(), List.of(first), null);
		assertEquals(27_780_000, live.outside(), 1e-6);
		assertEquals(83_360_000, live.coins(), 1e-6);
		assertEquals(2, live.counted());

		// inside its first shaft, not saved yet
		Worth inside = money.allTime(saved, List.of(), List.of(first), 4_000_000.0);
		assertEquals(87_360_000, inside.coins(), 1e-6);

		// saved: its mining now in the saved part, not twice
		JournalEntry shaft = shaft(later, "JADE_1", later + 120_000, 300_000, 4_000_000.0);
		List<JournalEntry> shafts = List.of(jasper, jade, shaft);
		Worth after = money.allTime(money.allTime(shafts, mining), List.of(shaft), List.of(first), null);
		assertEquals(27_780_000, after.outside(), 1e-6);
		assertEquals(87_360_000, after.coins(), 1e-6);
		assertEquals(3, after.counted());
		assertEquals(after.coins(), money.of(JournalStats.sessions(shafts, mining, List.of())).coins(), 1e-6);

		// that session ends w/o a shaft: gone
		assertEquals(saved.coins(), money.allTime(saved, List.of(), List.of(), null).coins(), 1e-6);
	}

	// shaft coins over shafts in the money w/ a value
	@Test
	void perShaftOneRule() {
		JournalEntry a = shaft(START, "JASP_1", START + 60_000, 60_000, 30_000_000.0);
		JournalEntry b = shaft(START, "JADE_1", START + 180_000, 60_000, 20_000_000.0);
		JournalEntry unpriced = shaft(START, "RUBY_1", START + 300_000, 60_000, null);
		JournalEntry out = shaft(START, "OPAL_1", START + 420_000, 60_000, 90_000_000.0);
		SessionSummary session = JournalStats.sessions(List.of(a, b, unpriced, out), List.of(), List.of()).getFirst();
		Valuer full = Valuer.of(shafts::get, m -> null);
		SessionMoney money = new SessionMoney(full, Excluded.of(Set.of(out.enteredAt())));
		Worth worth = money.of(session);
		assertEquals(3, worth.counted());
		assertEquals(2, worth.valued());
		assertEquals(25_000_000, worth.perShaft(), 1e-6);
		assertEquals(worth.perShaft(), money.breakdown(session).perShaft(), 1e-6);
		assertEquals(25_000_000, money.allTime(session.entries(), List.of()).perShaft(), 1e-6);
		assertNull(new SessionMoney(nets, Excluded.of(Set.of(a.enteredAt(), b.enteredAt(), out.enteredAt()))).of(session).perShaft());
		assertNull(Worth.NONE.perShaft());
	}

	// real journal, saved prices only (0.28.0-alpha.4), from ExcludedTest
	private static final ItemIds REAL_IDS = ItemIds.bundled(Map.of());
	private static final Valuer REAL = Valuer.of(SessionMoneyTest::real, SessionMoneyTest::realLines);
	private static final Gson GSON = new Gson();
	private static List<JournalEntry> entries;
	private static List<SessionSummary> sessions;

	@BeforeAll
	static void read() throws IOException {
		Path dir = OldSaves.ROOT.resolve("0.28.0-alpha.4");
		entries = jsonLines(dir.resolve("journal.jsonl"), JournalEntry.class);
		sessions = JournalStats.sessions(entries, jsonLines(dir.resolve("mining.jsonl"), MiningEntry.class),
				jsonLines(dir.resolve("breaks.jsonl"), BreakEntry.class));
	}

	private static <T> List<T> jsonLines(Path file, Class<T> type) throws IOException {
		return Files.readAllLines(file, StandardCharsets.UTF_8).stream().filter(l -> !l.isBlank()).map(l -> GSON.fromJson(l, type)).toList();
	}

	private static ShaftValue real(JournalEntry entry) {
		return ShaftValue.of(entry, ShaftValue.layered(entry.prices(), id -> null), MoneySettings.DEFAULTS, REAL_IDS, PATTERNS);
	}

	private static List<Line> realLines(MiningEntry entry) {
		return MiningValue.lines(entry, ShaftValue.layered(entry.prices(), id -> null), MoneySettings.DEFAULTS, REAL_IDS, PATTERNS);
	}

	private static Double realNet(JournalEntry entry) {
		return MoneyStats.net(real(entry));
	}

	// longest session w/ 3+ priced shafts
	private static SessionSummary realSession() {
		return sessions.stream().filter(s -> s.entries().stream().filter(e -> realNet(e) != null).count() >= 3)
				.max(Comparator.comparingLong(SessionSummary::rateMillis)).orElseThrow();
	}

	private static JournalEntry priced(SessionSummary session) {
		return session.entries().stream().filter(e -> realNet(e) != null && Math.abs(realNet(e)) > 1).findFirst().orElseThrow();
	}

	@Test
	void realSessionLosesExactlyItsNet() {
		SessionSummary session = realSession();
		JournalEntry out = priced(session);
		SessionMoney plain = new SessionMoney(REAL, Excluded.NONE);
		SessionMoney less = new SessionMoney(REAL, Excluded.NONE.toggle(out));
		assertEquals(plain.of(session).coins() - realNet(out), less.of(session).coins(), 1e-6);

		MoneyStats all = plain.breakdown(entries, List.of());
		MoneyStats fewer = less.breakdown(entries, List.of());
		assertEquals(all.coins() - realNet(out), fewer.coins(), 1e-6);
		assertEquals(all.valued() - 1, fewer.valued());
		// own coins stay
		assertNull(less.shaft(out));
		assertEquals(realNet(out), REAL.net(out));
	}

	@Test
	void realCoinRateUsesTheShorterTime() {
		SessionSummary session = realSession();
		JournalEntry out = priced(session);
		Excluded excluded = Excluded.NONE.toggle(out);
		Worth worth = new SessionMoney(REAL, excluded).of(session);
		assertEquals(session.rateMillis() - out.durationMillis(), worth.moneyMillis());
		assertEquals(session.rateMillis(), new SessionMoney(REAL, Excluded.NONE).of(session).moneyMillis());
		assertEquals(worth.coins() * 3_600_000 / (session.rateMillis() - out.durationMillis()), worth.perHour(), 1e-6);

		JsonObject before = SessionView.of(session, REAL, ZoneId.of("UTC")).view().getAsJsonObject("session");
		JsonObject after = SessionView.of(session, REAL, excluded, ZoneId.of("UTC")).view().getAsJsonObject("session");
		// time, shafts, corpses etc keep the shaft
		for (String key : List.of("shafts", "mined", "lengthMillis", "breakMillis", "rateMillis", "powder", "lapisLooted", "avgSpawnMillis",
				"shaftsPerHour", "outsideCoins")) {
			assertEquals(before.get(key), after.get(key), key);
		}
		assertEquals(before.get("coins").getAsDouble() - realNet(out), after.get("coins").getAsDouble(), 1e-3);
		assertEquals(after.get("coins").getAsDouble() * 3_600_000 / worth.moneyMillis(), after.get("coinsPerHour").getAsDouble(), 1e-3);
		assertEquals(1, after.get("excluded").getAsInt());
		assertFalse(before.has("excluded"));
	}

	@Test
	void realEveryShaftOutNeverBelowZero() {
		SessionSummary session = realSession();
		Excluded all = Excluded.of(Set.copyOf(session.entries().stream().map(JournalEntry::enteredAt).toList()));
		Worth worth = new SessionMoney(REAL, all).of(session);
		assertTrue(worth.moneyMillis() >= 0);
		// all out = no coins, not 0
		assertNull(worth.shafts());
	}

	@Test
	void realCoinPbsSkipIt() {
		SessionMoney plain = new SessionMoney(REAL, Excluded.NONE);
		PersonalBests.Def coins = new PersonalBests.Def("shaft_coins", null, null, null);
		PersonalBests.Def corpses = new PersonalBests.Def("shaft_corpses", null, null, null);
		PersonalBests.Def rate = new PersonalBests.Def("session_coin_rate", null, null, null);
		PersonalBests.Result best = PersonalBests.best(coins, entries, sessions, plain);
		assertNotNull(best.entry());
		Excluded excluded = Excluded.NONE.toggle(best.entry());
		SessionMoney less = new SessionMoney(REAL, excluded);
		PersonalBests.Result next = PersonalBests.best(coins, entries, sessions, less);
		assertTrue(next.value() < best.value());
		double second = entries.stream().filter(e -> e != best.entry() && realNet(e) != null).mapToDouble(SessionMoneyTest::realNet).max()
				.orElseThrow();
		assertEquals(second, next.value(), 1e-6);
		assertEquals(PersonalBests.best(corpses, entries, sessions, plain), PersonalBests.best(corpses, entries, sessions, less));

		// session coin rate: w/o its coins, over the shorter time
		SessionSummary session = sessions.stream().filter(s -> s.entries().contains(best.entry())).findFirst().orElseThrow();
		Double shaftCoins = null;
		for (JournalEntry entry : session.entries()) if (entry != best.entry()) shaftCoins = MoneyStats.plus(shaftCoins, realNet(entry));
		Double outsideCoins = null;
		for (MiningEntry entry : session.mining()) outsideCoins = MoneyStats.plus(outsideCoins, REAL.total(entry));
		Double total = MoneyStats.plus(shaftCoins, outsideCoins);
		Double expected = session.shafts() - 1 < JournalStats.MIN_SHAFTS_FOR_RATE_RECORD ? null
				: JournalStats.perHour(total, session.rateMillis() - best.entry().durationMillis());
		Double got = PersonalBests.best(rate, entries, List.of(session), less).value();
		assertEquals(expected, got);
	}

	@Test
	void realToggleBackRestoresEverything() {
		SessionSummary session = realSession();
		JournalEntry out = priced(session);
		Excluded back = Excluded.NONE.toggle(out).toggle(out);
		Worth worth = new SessionMoney(REAL, back).of(session);
		assertEquals(new SessionMoney(REAL, Excluded.NONE).of(session), worth);
		assertEquals(session.rateMillis(), worth.moneyMillis());
		assertEquals(SessionView.of(session, REAL, ZoneId.of("UTC")).view(), SessionView.of(session, REAL, back, ZoneId.of("UTC")).view());
	}

	// nothing excluded: every old save's numbers as before
	@Test
	void oldSavesUnchangedWithNoneExcluded() throws IOException {
		SessionMoney none = new SessionMoney(REAL, Excluded.NONE);
		int checked = 0;
		for (Path dir : OldSaves.withFile("journal.jsonl")) {
			List<JournalEntry> old;
			try {
				old = jsonLines(dir.resolve("journal.jsonl"), JournalEntry.class);
			} catch (RuntimeException e) {
				// oldest formats need JournalFile's upgrades, not this test's
				continue;
			}
			List<MiningEntry> mining = Files.exists(dir.resolve("mining.jsonl")) ? jsonLines(dir.resolve("mining.jsonl"), MiningEntry.class)
					: List.of();
			List<BreakEntry> breaks = Files.exists(dir.resolve("breaks.jsonl")) ? jsonLines(dir.resolve("breaks.jsonl"), BreakEntry.class)
					: List.of();
			assertSame(old, none.inMoney(old));
			List<SessionSummary> oldSessions = JournalStats.sessions(old, mining, breaks);
			long rates = 0;
			for (SessionSummary session : oldSessions) {
				assertEquals(session.rateMillis(), none.of(session).moneyMillis());
				assertEquals(SessionView.of(session, REAL, ZoneId.of("UTC")).view(),
						SessionView.of(session, REAL, Excluded.NONE, ZoneId.of("UTC")).view(), dir + " " + session.id());
				rates += session.rateMillis();
			}
			assertEquals(rates, none.of(oldSessions).moneyMillis());
			checked++;
		}
		assertTrue(checked > 5, "old saves checked " + checked);
	}
}
