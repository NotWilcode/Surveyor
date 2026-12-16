package dev.skysurveyor.money;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Stream;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import dev.skysurveyor.OldSaves;
import dev.skysurveyor.calc.Learner;
import dev.skysurveyor.journal.BreakEntry;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.journal.JournalFile;
import dev.skysurveyor.journal.JournalStats;
import dev.skysurveyor.journal.JournalStats.SessionSummary;
import dev.skysurveyor.journal.JsonLinesFile;
import dev.skysurveyor.journal.MiningEntry;
import dev.skysurveyor.journal.PersonalBests;
import dev.skysurveyor.report.SessionView;
import dev.skysurveyor.settings.MoneySettings;

import static org.junit.jupiter.api.Assertions.assertEquals;

// what every old save is worth, per session, day + range (Docs/session-money-design.md)
// files written by the code from before SessionMoney (0.28.4-alpha.11)
class OldMoneyTest {
	private static final ItemIds IDS = ItemIds.bundled(Map.of());
	// saved prices only, so no fetch moves it. rare drops as dropped, the files from before 0.32
	private static final Valuation TAXED = new Valuation(id -> null, MoneySettings.DEFAULTS.withRareDrops(MoneySettings.RareDrops.AS_DROPPED), IDS);
	// made up round prices, not game ones: todays for the rare rows only, so coins stay saved only
	private static final Map<String, ItemPrice> RARE_TODAY = Map.ofEntries(Map.entry("SKELETON_KEY", new ItemPrice(null, null, 40_000_000.0)),
			Map.entry("CAGED_WISP", new ItemPrice(null, null, 30_000_000.0)), Map.entry("FROZEN_SCUTE", new ItemPrice(null, null, 20_000_000.0)),
			Map.entry("SHATTERED_PENDANT", new ItemPrice(null, null, 50_000_000.0)),
			Map.entry("DWARVEN_OS_METALLIC_MINIS", new ItemPrice(null, null, 2_000_000.0)),
			Map.entry("MITHRIL_PLATE", new ItemPrice(1_000_000.0, 1_100_000.0, null)), Map.entry("TUNGSTEN_PLATE", new ItemPrice(2_000_000.0, 2_200_000.0, null)),
			Map.entry("UMBER_PLATE", new ItemPrice(2_000_000.0, 2_200_000.0, null)), Map.entry("TUNGSTEN_KEY", new ItemPrice(3_000_000.0, 3_300_000.0, null)),
			Map.entry("UMBER_KEY", new ItemPrice(3_000_000.0, 3_300_000.0, null)),
			Map.entry("GLACITE_AMALGAMATION", new ItemPrice(300_000.0, 330_000.0, null)),
			Map.entry("REFINED_TUNGSTEN", new ItemPrice(400_000.0, 440_000.0, null)), Map.entry("REFINED_UMBER", new ItemPrice(400_000.0, 440_000.0, null)),
			Map.entry("BEJEWELED_HANDLE", new ItemPrice(50_000.0, 55_000.0, null)));
	private static final ShaftValue.Prices RARE_PRICES = new ShaftValue.Prices() {
		@Override
		public ItemPrice get(String id) {
			return null;
		}

		@Override
		public ItemPrice today(String id) {
			return RARE_TODAY.get(id);
		}
	};
	private static final Valuation RARE_AS_DROPPED = new Valuation(RARE_PRICES, TAXED.settings(), IDS);
	private static final Valuation RARE_AT_AVG = new Valuation(RARE_PRICES, MoneySettings.DEFAULTS, IDS);
	private static final List<PersonalBests.Def> PBS = List.of(new PersonalBests.Def("shaft_coins", null, null, null),
			new PersonalBests.Def("session_coins", null, null, null), new PersonalBests.Def("session_coin_rate", null, null, null),
			new PersonalBests.Def("shaft_coins", "JASP", null, null), new PersonalBests.Def("session_coins", "JASP", null, null),
			new PersonalBests.Def("session_coin_rate", "JASP", null, null), new PersonalBests.Def("session_coins", null, "lowest", null));

	@TestFactory
	Stream<DynamicTest> oldSavesKeepTheirMoney() {
		return OldSaves.withFile("journal.jsonl").stream().map(dir -> DynamicTest.dynamicTest(dir.getFileName().toString(), () -> {
			List<JournalEntry> entries = new JournalFile(dir.resolve("journal.jsonl"), Runnable::run).load().join();
			List<MiningEntry> mining = read(dir.resolve("mining.jsonl"), MiningEntry.class, e -> e.items() != null);
			List<BreakEntry> breaks = read(dir.resolve("breaks.jsonl"), BreakEntry.class, e -> e.to() > e.from());
			StringBuilder out = new StringBuilder();
			out.append("# nothing excluded\n");
			money(out, entries, mining, breaks, Excluded.NONE);
			// made up pick, so the rule is pinned on real shafts
			Set<Long> third = new LinkedHashSet<>();
			for (int i = 0; i < entries.size(); i += 3) {
				if (Excluded.canExclude(entries.get(i))) third.add(entries.get(i).enteredAt());
			}
			out.append("# every 3rd shaft excluded\n");
			money(out, entries, mining, breaks, Excluded.of(third));
			OldSaves.assertExpected(dir, "expected-money.txt", out.toString());

			// 0.32: rare corpse drops at their avg, only coins / h moves
			StringBuilder avg = new StringBuilder("# rare drops at avg, nothing excluded\n");
			rates(avg, entries, mining, breaks, Excluded.NONE);
			avg.append("# every 3rd shaft excluded\n");
			rates(avg, entries, mining, breaks, Excluded.of(third));
			OldSaves.assertExpected(dir, "expected-money-avg.txt", avg.toString());
		}));
	}

	private static void money(StringBuilder out, List<JournalEntry> entries, List<MiningEntry> mining, List<BreakEntry> breaks, Excluded excluded) {
		Valuer valuer = cached(TAXED);
		SessionMoney money = new SessionMoney(valuer, excluded);
		List<SessionSummary> sessions = new ArrayList<>(JournalStats.sessions(entries, mining, breaks));
		sessions.sort((a, b) -> Long.compare(a.start(), b.start()));

		Map<String, List<SessionSummary>> days = new LinkedHashMap<>();
		for (SessionSummary session : sessions) {
			Worth worth = money.of(session);
			MoneyStats tile = money.breakdown(session);
			Double coins = worth.coins();
			same(coins, tile.total(), "tile " + session.id());
			same(worth.shafts(), tile.coins(), "tile shafts " + session.id());
			assertEquals(tile.valued(), worth.valued(), "valued " + session.id());
			JsonObject view = SessionView.of(session, valuer, excluded, ZoneOffset.UTC).view().getAsJsonObject("session");
			same(coins, number(view, "coins"), "report " + session.id());
			same(worth.perHour(), number(view, "coinsPerHour"), "report / h " + session.id());
			Double hudPerShaft = worth.perShaft();
			same(hudPerShaft, tile.perShaft(), "per shaft " + session.id());
			out.append(String.format(Locale.ROOT,
					"session %d shafts=%d excluded=%d valued=%d shaftCoins=%s outside=%s coins=%s rateMillis=%d moneyMillis=%d perHour=%s outsidePerHour=%s perShaft=%s hudPerShaft=%s tax=%s%n",
					session.id(), session.shafts(), worth.excluded(), worth.valued(), n(worth.shafts()), n(worth.outside()), n(coins), worth.rateMillis(),
					worth.moneyMillis(), n(worth.perHour()), n(worth.outsidePerHour()), n(tile.perShaft()), n(hudPerShaft),
					n(money.tax(session.entries(), session.mining(), tile))));
			String day = Instant.ofEpochMilli(session.start()).atZone(ZoneOffset.UTC).toLocalDate().toString();
			days.computeIfAbsent(day, d -> new ArrayList<>()).add(session);
		}
		days.forEach((day, list) -> {
			Worth worth = money.of(list);
			out.append(String.format(Locale.ROOT, "day %s sessions=%d coins=%s moneyMillis=%d perHour=%s%n", day, list.size(), n(worth.coins()),
					worth.moneyMillis(), n(worth.perHour())));
		});

		// picked sessions panel (0.29 slice 5): any two add up to their own worths
		for (int i = 0; i < sessions.size(); i++) {
			Worth a = money.of(sessions.get(i));
			for (int j = i + 1; j < sessions.size(); j++) {
				Worth b = money.of(sessions.get(j));
				Worth pair = money.of(List.of(sessions.get(i), sessions.get(j)));
				Double sum = a.coins() == null ? b.coins() : b.coins() == null ? a.coins() : a.coins() + b.coins();
				same(sum, pair.coins(), "pair coins " + i + " " + j);
				assertEquals(a.moneyMillis() + b.moneyMillis(), pair.moneyMillis(), "pair time " + i + " " + j);
			}
		}

		List<MiningEntry> inSessions = new ArrayList<>();
		for (SessionSummary session : sessions) inSessions.addAll(session.mining());
		MoneyStats range = money.breakdown(entries, inSessions);
		Worth all = money.of(sessions);
		same(all.coins(), range.total(), "range");
		out.append(String.format(Locale.ROOT, "range shaftCoins=%s outside=%s coins=%s valued=%d moneyMillis=%d perHour=%s perShaft=%s income=%s costs=%s tax=%s%n",
				n(range.coins()), n(range.outside()), n(range.total()), range.valued(), all.moneyMillis(), n(all.perHour()), n(range.perShaft()),
				n(range.income()), n(range.costs()), n(money.tax(entries, inSessions, range))));
		range.parts().forEach((part, coins) -> out.append(String.format(Locale.ROOT, "part %s %s%n", part, n(coins))));
		range.types().forEach((type, coins) -> out.append(String.format(Locale.ROOT, "type %s shafts=%d coins=%s best=%s%n", type, coins.shafts(),
				n(coins.coins()), n(coins.best()))));
		range.corpses().forEach((type, coins) -> out.append(String.format(Locale.ROOT, "corpse %s corpses=%d loot=%s keys=%s%n", type, coins.corpses(),
				n(coins.loot()), n(coins.keys()))));
		MoneyStats mined = money.breakdown(entries.stream().filter(Learner::mined).toList(), List.of());
		out.append(String.format(Locale.ROOT, "mined shaftCoins=%s valued=%d%n", n(mined.coins()), mined.valued()));

		// hud all-time = what stats shows (slice 5)
		Worth hud = money.allTime(entries, mining);
		same(all.coins(), hud.coins(), "hud all time");
		same(all.outside(), hud.outside(), "hud all time outside");
		out.append(String.format(Locale.ROOT, "hud allTime shaftCoins=%s outside=%s coins=%s shafts=%d perShaft=%s%n", n(hud.shafts()), n(hud.outside()),
				n(hud.coins()), hud.counted(), n(hud.perShaft())));

		List<SessionSummary> newestFirst = JournalStats.sessions(entries, mining, breaks);
		for (PersonalBests.Def def : PBS) {
			PersonalBests.Result best = PersonalBests.best(def, entries, newestFirst, money);
			out.append(String.format(Locale.ROOT, "pb %s value=%s shaft=%s session=%s%n", PersonalBests.key(def), n(best.value()),
					best.entry() == null ? "-" : Long.toString(best.entry().enteredAt()), best.session() == null ? "-" : Long.toString(best.session().id())));
		}
	}

	// at avg next to as dropped w/ the same prices: coins the same, rates w/ the rare shift
	private static void rates(StringBuilder out, List<JournalEntry> entries, List<MiningEntry> mining, List<BreakEntry> breaks, Excluded excluded) {
		SessionMoney dropped = new SessionMoney(cached(RARE_AS_DROPPED), excluded);
		Valuer valuer = cached(RARE_AT_AVG);
		SessionMoney money = new SessionMoney(valuer, excluded);
		List<SessionSummary> sessions = new ArrayList<>(JournalStats.sessions(entries, mining, breaks));
		sessions.sort((a, b) -> Long.compare(a.start(), b.start()));
		Map<String, List<SessionSummary>> days = new LinkedHashMap<>();
		for (SessionSummary session : sessions) {
			Worth was = dropped.of(session);
			Worth worth = money.of(session);
			same(was.coins(), worth.coins(), "coins " + session.id());
			assertEquals(null, was.rare(), "as dropped " + session.id());
			JsonObject view = SessionView.of(session, valuer, excluded, ZoneOffset.UTC).view().getAsJsonObject("session");
			same(worth.perHour(), number(view, "coinsPerHour"), "report / h " + session.id());
			RareDrops rare = worth.rare();
			out.append(String.format(Locale.ROOT, "session %d coins=%s rareAvg=%s rareDropped=%s perHour=%s droppedPerHour=%s%n", session.id(),
					n(worth.coins()), rare == null ? "-" : n(rare.avg()), rare == null ? "-" : n(rare.dropped()), n(worth.perHour()), n(was.perHour())));
			String day = Instant.ofEpochMilli(session.start()).atZone(ZoneOffset.UTC).toLocalDate().toString();
			days.computeIfAbsent(day, d -> new ArrayList<>()).add(session);
		}
		days.forEach((day, list) -> out.append(String.format(Locale.ROOT, "day %s perHour=%s%n", day, n(money.of(list).perHour()))));
		Worth all = money.of(sessions);
		same(dropped.of(sessions).coins(), all.coins(), "range coins");
		out.append(String.format(Locale.ROOT, "range coins=%s rareAvg=%s rareDropped=%s perHour=%s%n", n(all.coins()),
				all.rare() == null ? "-" : n(all.rare().avg()), all.rare() == null ? "-" : n(all.rare().dropped()), n(all.perHour())));
		List<SessionSummary> newestFirst = JournalStats.sessions(entries, mining, breaks);
		for (PersonalBests.Def def : PBS) {
			if (!def.stat().equals("session_coin_rate")) continue;
			PersonalBests.Result best = PersonalBests.best(def, entries, newestFirst, money);
			out.append(String.format(Locale.ROOT, "pb %s value=%s session=%s%n", PersonalBests.key(def), n(best.value()),
					best.session() == null ? "-" : Long.toString(best.session().id())));
		}
	}

	// values cached for speed, the untaxed twin too
	private static Valuer cached(Valuation valuation) {
		Map<JournalEntry, ShaftValue> values = new IdentityHashMap<>();
		Map<MiningEntry, List<ShaftValue.Line>> lines = new IdentityHashMap<>();
		Valuation untaxed = valuation.untaxed();
		Valuer twin = untaxed == null ? null : cached(untaxed);
		return new Valuer() {
			@Override
			public ShaftValue value(JournalEntry entry) {
				return values.computeIfAbsent(entry, valuation::value);
			}

			@Override
			public List<ShaftValue.Line> lines(MiningEntry entry) {
				return lines.computeIfAbsent(entry, valuation::lines);
			}

			@Override
			public Valuer untaxed() {
				return twin;
			}
		};
	}

	private static void same(Double expected, Double actual, String what) {
		if (expected == null || actual == null) {
			assertEquals(expected, actual, what);
			return;
		}
		assertEquals(expected, actual, Math.max(1e-6, Math.abs(expected) * 1e-12), what);
	}

	private static Double number(JsonObject json, String key) {
		return json.has(key) && !json.get(key).isJsonNull() ? json.get(key).getAsDouble() : null;
	}

	private static String n(Double value) {
		return value == null ? "-" : String.format(Locale.ROOT, "%.1f", value);
	}

	private static <T> List<T> read(Path file, Class<T> type, Predicate<T> complete) throws Exception {
		if (!Files.exists(file)) return List.of();
		return new JsonLinesFile<>(file, type, complete, Runnable::run).load().join();
	}
}
