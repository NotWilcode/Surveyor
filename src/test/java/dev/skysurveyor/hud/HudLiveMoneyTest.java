package dev.skysurveyor.hud;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.skysurveyor.OldSaves;
import dev.skysurveyor.data.ShaftNames;
import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.hud.HudData.SessionTotals;
import dev.skysurveyor.hud.HudData.Totals;
import dev.skysurveyor.hud.HudValue.Range;
import dev.skysurveyor.journal.BreakEntry;
import dev.skysurveyor.journal.Breaks;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.journal.JournalFile;
import dev.skysurveyor.journal.JsonLinesFile;
import dev.skysurveyor.journal.MiningEntry;
import dev.skysurveyor.money.DropList;
import dev.skysurveyor.money.Excluded;
import dev.skysurveyor.money.ItemIds;
import dev.skysurveyor.money.MiningValue;
import dev.skysurveyor.money.MoneyStats;
import dev.skysurveyor.money.SessionMoney;
import dev.skysurveyor.money.ShaftValue;
import dev.skysurveyor.money.Valuer;
import dev.skysurveyor.settings.MoneySettings;

import static org.junit.jupiter.api.Assertions.assertEquals;

// live hud money, numbers pinned on the code from before the hud asked SessionMoney (0.28.4-alpha.13)
// all-time moved in alpha.16: mining of saved sessions w/o a shaft out (2,230,582.662 here), the running one counts
// real shafts from the 0.28.0-alpha.4 save, saved prices only
class HudLiveMoneyTest {
	private static final TextPatterns PATTERNS = TextPatterns.defaults();
	private static final ItemIds IDS = ItemIds.bundled(Map.of());
	// 6 shafts, 23 mining, 2 breaks (one over 2 min)
	private static final long RUNNING = 1795775906839L;
	// mining, no shaft
	private static final long NO_SHAFT = 1795883993246L;
	private static List<JournalEntry> entries;
	private static List<MiningEntry> mining;
	private static List<BreakEntry> breaks;

	@BeforeAll
	static void read() throws Exception {
		Path dir = OldSaves.ROOT.resolve("0.28.0-alpha.4");
		entries = new JournalFile(dir.resolve("journal.jsonl"), Runnable::run).load().get();
		mining = new JsonLinesFile<>(dir.resolve("mining.jsonl"), MiningEntry.class, e -> e.items() != null, Runnable::run).load().get();
		breaks = new JsonLinesFile<>(dir.resolve("breaks.jsonl"), BreakEntry.class, e -> e.to() > e.from(), Runnable::run).load().get();
		assertEquals(6, of(entries, RUNNING).size());
		assertEquals(0, of(entries, NO_SHAFT).size());
	}

	private static <T> List<T> of(List<T> list, long session) {
		return list.stream().filter(e -> switch (e) {
			case JournalEntry j -> j.sessionId() == session;
			case MiningEntry m -> m.sessionId() == session;
			case BreakEntry b -> b.sessionId() == session;
			default -> false;
		}).toList();
	}

	private static ShaftValue value(JournalEntry entry) {
		return ShaftValue.of(entry, ShaftValue.layered(entry.prices(), id -> null), MoneySettings.DEFAULTS, IDS, PATTERNS);
	}

	private static List<ShaftValue.Line> lines(MiningEntry entry) {
		return MiningValue.lines(entry, ShaftValue.layered(entry.prices(), id -> null), MoneySettings.DEFAULTS, IDS, PATTERNS);
	}

	private static Double total(MiningEntry entry) {
		List<ShaftValue.Line> l = lines(entry);
		return l == null ? null : MiningValue.total(l);
	}

	// what the hud shows. saved = the sessions saved shafts, all = the whole journal so far
	private record Shown(HudData data, DropList session, DropList allTime) {
	}

	// a running session as LiveHud.onTick + drops() feed it
	private static Shown hud(Long start, List<JournalEntry> saved, List<MiningEntry> sessionMining, List<BreakEntry> sessionBreaks, long now,
			JournalEntry inside, Excluded excluded, List<JournalEntry> all, List<MiningEntry> allMining) {
		HudSums sums = new HudSums(new HudSums.Journal(all::size, () -> all.isEmpty() ? null : all.getFirst(), from -> all.subList(from, all.size()),
				allMining::size, () -> allMining.isEmpty() ? null : allMining.getFirst(), from -> allMining.subList(from, allMining.size()), () -> 0,
				List::of), new HudSums.Money(() -> Valuer.of(HudLiveMoneyTest::value, HudLiveMoneyTest::lines),
						() -> Valuer.of(HudLiveMoneyTest::value, HudLiveMoneyTest::lines), () -> excluded), Runnable::run, Runnable::run);
		sums.update(1);
		HudSums.AllTime coins = sums.allTime();
		ShaftValue live = inside == null ? null : value(inside);
		JournalEntry last = saved.isEmpty() ? null : saved.getLast();
		Double lastShaftCoins = last == null ? null : MoneyStats.net(value(last));

		SessionMoney money = new SessionMoney(Valuer.of(HudLiveMoneyTest::value, HudLiveMoneyTest::lines), excluded);
		Double shaftCoins = inside != null ? MoneyStats.net(live) : lastShaftCoins;
		SessionTotals withBreaks = SessionTotals.of(saved, PATTERNS).withBreaks(sessionBreaks);
		HudData data = HudFixtures.live(withBreaks, Totals.NONE, null, null, null, now, ShaftNames.defaults())
				.money(HudData.Money.live(money, start, saved, sessionMining, sessionBreaks, Breaks.BREAK_MILLIS, now, inside != null ? shaftCoins : null, shaftCoins,
						coins.worth()));
		DropList session = HudSums.sessionLines(money, Valuer.of(HudLiveMoneyTest::value, HudLiveMoneyTest::lines), saved, live, sessionMining)
				.list(false, PATTERNS);
		DropList allTime = HudSums.allTimeLines(Valuer.of(HudLiveMoneyTest::value, HudLiveMoneyTest::lines), coins.shaftLines().plus(coins.outsideLines()),
				inside != null, live, SessionMoney.runningMining(saved, sessionMining)).list(false, PATTERNS);
		return new Shown(data, session, allTime);
	}

	private static Shown running(long now, List<BreakEntry> extra, Excluded excluded) {
		List<BreakEntry> sessionBreaks = new ArrayList<>(of(breaks, RUNNING));
		sessionBreaks.addAll(extra);
		return hud(RUNNING, of(entries, RUNNING), of(mining, RUNNING), sessionBreaks, now, null, excluded, entries, mining);
	}

	private static long end() {
		long end = of(entries, RUNNING).getLast().endedAt();
		for (MiningEntry entry : of(mining, RUNNING)) end = Math.max(end, entry.at());
		return end;
	}

	private static String text(Shown shown) {
		HudData d = shown.data();
		return String.format(Locale.ROOT, "coins=%s perHour=%s outside=%s outsidePerHour=%s perShaft=%s shaft=%s allTime=%s allTimeOutside=%s allTimePerShaft=%s drops=%s/%d allTimeDrops=%s/%d",
				n(d.get(HudValue.COINS, Range.SESSION)), n(d.get(HudValue.COINS, Range.PER_HOUR)), n(d.get(HudValue.OUTSIDE_COINS, Range.SESSION)),
				n(d.get(HudValue.OUTSIDE_COINS, Range.PER_HOUR)), n(d.get(HudValue.COINS_PER_SHAFT, Range.SESSION)), n(d.get(HudValue.COINS, Range.SHAFT)),
				n(d.get(HudValue.COINS, Range.ALL_TIME)), n(d.get(HudValue.OUTSIDE_COINS, Range.ALL_TIME)), n(d.get(HudValue.COINS_PER_SHAFT, Range.ALL_TIME)),
				n(shown.session().total()), shown.session().items().size(), n(shown.allTime().total()), shown.allTime().items().size());
	}

	private static String n(Object value) {
		return value == null ? "-" : String.format(Locale.ROOT, "%.3f", ((Number) value).doubleValue());
	}

	private static void pinned(String expected, Shown shown) {
		assertEquals(expected, text(shown));
	}

	@Test
	void savedShafts() {
		pinned("coins=48007817.693 perHour=60468217.788 outside=9364040.722 outsidePerHour=11794471.837 perShaft=6440629.495 shaft=8947754.062 allTime=691645907.127 allTimeOutside=162311510.272 allTimePerShaft=2262112.807 drops=48007817.693/19 allTimeDrops=691645907.127/32", running(end() + 60_000, List.of(), Excluded.NONE));
	}

	@Test
	void noShaftYet() {
		List<MiningEntry> sessionMining = of(mining, NO_SHAFT);
		long now = sessionMining.getLast().at() + 10 * 60_000;
		pinned("coins=1187684.784 perHour=6170378.741 outside=1187684.784 outsidePerHour=6170378.741 perShaft=- shaft=- allTime=692833591.911 allTimeOutside=163499195.056 allTimePerShaft=2262112.807 drops=1187684.784/1 allTimeDrops=692833591.911/32", hud(NO_SHAFT, List.of(), sessionMining, List.of(), now, null, Excluded.NONE, entries, mining));
		// made up 5 min break before now, 3 min of it off
		List<BreakEntry> pause = List.of(new BreakEntry(BreakEntry.VERSION, NO_SHAFT, now - 5 * 60_000, now));
		pinned("coins=1187684.784 perHour=8335702.492 outside=1187684.784 outsidePerHour=8335702.492 perShaft=- shaft=- allTime=692833591.911 allTimeOutside=163499195.056 allTimePerShaft=2262112.807 drops=1187684.784/1 allTimeDrops=692833591.911/32", hud(NO_SHAFT, List.of(), sessionMining, pause, now, null, Excluded.NONE, entries, mining));
	}

	@Test
	void insideAShaft() {
		List<JournalEntry> session = of(entries, RUNNING);
		JournalEntry inside = session.getLast();
		long now = inside.endedAt();
		List<MiningEntry> sessionMining = of(mining, RUNNING).stream().filter(e -> e.at() <= now).toList();
		List<JournalEntry> all = entries.stream().filter(e -> e != inside).toList();
		List<MiningEntry> allMining = mining.stream().filter(e -> e.sessionId() != RUNNING || e.at() <= now).toList();
		pinned("coins=48007817.693 perHour=61764815.046 outside=9364040.722 outsidePerHour=12047376.262 perShaft=5939204.582 shaft=8947754.062 allTime=691645907.127 allTimeOutside=162311510.272 allTimePerShaft=2233419.068 drops=48007817.693/19 allTimeDrops=691645907.127/32", hud(RUNNING, session.subList(0, session.size() - 1), sessionMining, of(breaks, RUNNING), now, inside, Excluded.NONE, all,
				allMining));
	}

	@Test
	void excludedShaft() {
		JournalEntry second = of(entries, RUNNING).get(1);
		Excluded excluded = Excluded.of(Set.of(second.enteredAt()));
		pinned("coins=47334271.777 perHour=60385102.750 outside=9364040.722 outsidePerHour=11794471.837 perShaft=7594046.211 shaft=8947754.062 allTime=690972361.211 allTimeOutside=162311510.272 allTimePerShaft=2268930.691 drops=47334271.777/19 allTimeDrops=690972361.211/32", running(end() + 60_000, List.of(), excluded));
		// made up pause inside it, counts once
		long quarter = second.durationMillis() / 4;
		BreakEntry pause = new BreakEntry(BreakEntry.VERSION, RUNNING, second.enteredAt() + quarter, second.enteredAt() + 3 * quarter, "manual");
		pinned("coins=47334271.777 perHour=60385102.750 outside=9364040.722 outsidePerHour=11869680.903 perShaft=7594046.211 shaft=8947754.062 allTime=690972361.211 allTimeOutside=162311510.272 allTimePerShaft=2268930.691 drops=47334271.777/19 allTimeDrops=690972361.211/32", running(end() + 60_000, List.of(pause), excluded));
	}

	@Test
	void pauseGoingOn() {
		long now = end() + 5 * 60_000;
		pinned("coins=48007817.693 perHour=59224938.855 outside=9364040.722 outsidePerHour=11551967.280 perShaft=6440629.495 shaft=8947754.062 allTime=691645907.127 allTimeOutside=162311510.272 allTimePerShaft=2262112.807 drops=48007817.693/19 allTimeDrops=691645907.127/32", running(now, List.of(new BreakEntry(BreakEntry.VERSION, RUNNING, now - 3 * 60_000, now, "manual")), Excluded.NONE));
	}

	@Test
	void breakOverTwoMinutes() {
		long now = end() + 20 * 60_000;
		pinned("coins=48007817.693 perHour=59224938.855 outside=9364040.722 outsidePerHour=11551967.280 perShaft=6440629.495 shaft=8947754.062 allTime=691645907.127 allTimeOutside=162311510.272 allTimePerShaft=2262112.807 drops=48007817.693/19 allTimeDrops=691645907.127/32", running(now, List.of(new BreakEntry(BreakEntry.VERSION, RUNNING, end(), now)), Excluded.NONE));
	}
}
