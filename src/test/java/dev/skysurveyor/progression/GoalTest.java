package dev.skysurveyor.progression;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import dev.skysurveyor.journal.EntryBuilder;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.journal.JournalStats.SessionSummary;
import dev.skysurveyor.journal.MiningEntry;
import dev.skysurveyor.money.Excluded;
import dev.skysurveyor.money.MoneyStats;
import dev.skysurveyor.money.RareDrops;
import dev.skysurveyor.money.Sale;
import dev.skysurveyor.money.Sales;
import dev.skysurveyor.money.SessionMoney;
import dev.skysurveyor.money.ShaftValue;
import dev.skysurveyor.money.ShaftValue.Line;
import dev.skysurveyor.money.ShaftValue.Part;
import dev.skysurveyor.money.Spend;
import dev.skysurveyor.money.Valuer;
import dev.skysurveyor.settings.MoneySettings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GoalTest {
	private static final long H = 3_600_000L;
	private static final long M = 60_000L;
	private static final long DAY = 1_800_000_000_000L;
	// made up coins
	private final Map<JournalEntry, ShaftValue> shafts = new HashMap<>();
	private final Map<MiningEntry, Double> outside = new HashMap<>();
	private final SessionMoney money = new SessionMoney(Valuer.ofNets(e -> MoneyStats.net(shafts.get(e)), outside::get), Excluded.NONE);

	private JournalEntry shaft(long session, long entered, long millis, double net) {
		JournalEntry entry = EntryBuilder.entry().sessionId(session).shaftId("JADE_1").enteredAt(entered).durationMillis(millis).build();
		shafts.put(entry, new ShaftValue(List.of(new Line(Part.MINED, "Fine Jade Gemstone", 1, net)), List.of()));
		return entry;
	}

	private MiningEntry mined(long session, long at, double coins) {
		MiningEntry entry = new MiningEntry(MiningEntry.VERSION, session, at, Map.of("Flawed Jade Gemstone", 1L), false, null);
		outside.put(entry, coins);
		return entry;
	}

	// n shafts of 10 min each w/ net coins, back to back from start
	private SessionSummary session(long start, int n, double each) {
		List<JournalEntry> entries = new ArrayList<>();
		for (int i = 0; i < n; i++) entries.add(shaft(start, start + i * 10 * M, 10 * M, each));
		return new SessionSummary(start, entries, List.of(), List.of());
	}

	private static Goal goal(long setAt, double saved) {
		return new Goal("divan_topaz", 0, setAt, saved, false);
	}

	@Test
	void madeCountsOnlyAfterItWasSet() {
		SessionSummary before = session(DAY, 6, 1_000_000);
		SessionSummary after = session(DAY + 5 * H, 3, 2_000_000);
		assertEquals(6_000_000, Goal.made(money, List.of(before, after), DAY + 2 * H), 1e-6);
		// set halfway: the 3 shafts that ended after it, mining after it too
		MiningEntry early = mined(DAY, DAY + 5 * M, 400_000);
		MiningEntry late = mined(DAY, DAY + 50 * M, 300_000);
		SessionSummary mixed = new SessionSummary(DAY, before.entries(), List.of(early, late), List.of());
		assertEquals(3 * 1_000_000 + 300_000, Goal.made(money, List.of(mixed), DAY + 30 * M), 1e-6);
		// set before it all
		assertEquals(6_000_000 + 700_000, Goal.made(money, List.of(mixed), DAY - H), 1e-6);
	}

	@Test
	void noSessionsYet() {
		assertEquals(0, Goal.made(money, List.of(), DAY), 1e-9);
		assertNull(Goal.perHour(money, List.of()));
		Goal.Status s = new Goal.Status(goal(DAY, 0), 16_500_000.0, 0, null);
		assertEquals(16_500_000, s.left(), 1e-6);
		assertNull(s.timeLeftMillis());
		assertEquals(0, s.fraction(), 1e-9);
		assertFalse(s.reached());
	}

	@Test
	void timeLeftAtYourRate() {
		// 6 shafts of 10 min, 3M each: 18M in 1 h
		SessionSummary s = session(DAY, 6, 3_000_000);
		Double rate = Goal.perHour(money, List.of(s));
		assertEquals(18_000_000, rate, 1e-3);
		Goal.Status status = new Goal.Status(goal(DAY - H, 0), 16_500_000.0, 9_200_000, rate);
		assertEquals(7_300_000, status.left(), 1e-6);
		// 7.3M at 18M / h
		assertEquals(Math.round(7_300_000 / 18_000_000.0 * H), status.timeLeftMillis());
	}

	@Test
	void aRareDropCountsForTheBarNotTheRate() {
		// 18M in 1 h, 6M of it one rare drop that gives 1M on avg
		SessionSummary s = session(DAY, 6, 3_000_000);
		SessionMoney rare = new SessionMoney(Valuer.ofNets(e -> MoneyStats.net(shafts.get(e)),
				e -> e == s.entries().getFirst() ? new RareDrops(6_000_000, 1_000_000) : null, outside::get), Excluded.NONE);
		assertEquals(18_000_000, Goal.made(rare, List.of(s), DAY - H), 1e-3);
		assertEquals(13_000_000, Goal.perHour(rare, List.of(s)), 1e-3);
		assertEquals(rare.of(s).perHour(), Goal.perHour(rare, List.of(s)), 1e-3);
	}

	@Test
	void rateIsTheNewestFiveHours() {
		// oldest 3 h at 6M / h, then two 3 h sessions at 12M / h: the newest two make 6 h, the oldest is left out
		SessionSummary old = session(DAY, 18, 1_000_000);
		SessionSummary mid = session(DAY + 10 * H, 18, 2_000_000);
		SessionSummary last = session(DAY + 20 * H, 18, 2_000_000);
		assertEquals(12_000_000, Goal.perHour(money, List.of(old, mid, last)), 1e-3);
		// less than 5 h: all of it
		SessionSummary small = session(DAY + 30 * H, 6, 3_000_000);
		assertEquals(18_000_000, Goal.perHour(money, List.of(small)), 1e-3);
		// 3 h + 1 h: both
		assertEquals((18 * 2_000_000 + 18_000_000) / 4.0, Goal.perHour(money, List.of(mid, small)), 1e-3);
	}

	// JournalStats gives newest first
	@Test
	void rateOrderDoesntMatter() {
		SessionSummary old = session(DAY, 30, 1_000_000);
		SessionSummary last = session(DAY + 20 * H, 30, 2_000_000);
		assertEquals(12_000_000, Goal.perHour(money, List.of(last, old)), 1e-3);
		assertEquals(12_000_000, Goal.perHour(money, List.of(old, last)), 1e-3);
	}

	// made up: goal set after the last shaft, then paid
	@Test
	void aSaleAfterTheSessionsEndCounts() {
		SessionSummary s = session(DAY, 6, 1_000_000);
		Sales sales = Sales.of(List.of(new Sale(s.end() - M, DAY, 5_000_000, DAY), new Sale(s.end() + 2 * M, DAY, 10_000_000, DAY)),
				MoneySettings.DEFAULTS.withVanguardSales(true));
		SessionMoney paid = new SessionMoney(Valuer.ofNets(e -> MoneyStats.net(shafts.get(e)), outside::get), Excluded.NONE, Spend.NONE.withSales(sales));
		assertEquals(10_000_000, Goal.made(paid, List.of(s), s.end() + M), 1e-6);
		assertEquals(0, Goal.made(paid, List.of(s), s.end() + 3 * M), 1e-6);
	}

	@Test
	void priceThatRisesMovesTheBarBack() {
		Goal g = goal(DAY, 0);
		Goal.Status cheap = new Goal.Status(g, 10_000_000.0, 8_000_000, 20_000_000.0);
		Goal.Status dear = new Goal.Status(g, 16_000_000.0, 8_000_000, 20_000_000.0);
		assertEquals(0.8, cheap.fraction(), 1e-9);
		assertEquals(0.5, dear.fraction(), 1e-9);
		assertEquals(2_000_000, cheap.left(), 1e-6);
		assertEquals(8_000_000, dear.left(), 1e-6);
		assertTrue(cheap.timeLeftMillis() < dear.timeLeftMillis());
		// reached, then the price goes past it
		assertTrue(new Goal.Status(g, 7_000_000.0, 8_000_000, null).reached());
		assertFalse(dear.reached());
	}

	@Test
	void reachedBySavedCoinsAlone() {
		Goal.Status s = new Goal.Status(goal(DAY, 20_000_000), 16_500_000.0, 0, null);
		assertTrue(s.reached());
		assertEquals(0, s.left(), 1e-9);
		assertEquals(0L, s.timeLeftMillis());
		assertEquals(1, s.fraction(), 1e-9);
	}

	@Test
	void noPriceNoNumbers() {
		Goal.Status s = new Goal.Status(goal(DAY, 5), null, 1_000_000, 18_000_000.0);
		assertNull(s.left());
		assertNull(s.timeLeftMillis());
		assertNull(s.fraction());
		assertFalse(s.reached());
	}

	@Test
	void savedNeverBelowZero() {
		assertEquals(0, new Goal("x", 0, DAY, -5, false).saved(), 1e-9);
		assertEquals(0, new Goal("x", 0, DAY, Double.NaN, false).saved(), 1e-9);
	}

	@Test
	void savedInProgressionJson() {
		Gear gear = new Gear();
		gear.mark("cut_loose", 3, DAY);
		gear.goal(new Goal("divan_topaz", 0, DAY, 2_500_000, false).withReached());
		gear.synced(true);
		JsonObject json = gear.toJson();
		// new key at the end
		assertEquals(List.of("version", "slots", "pages", "perks", "active_pet", "marks", "goal", "tiers", "synced"), List.copyOf(json.keySet()));
		JsonObject g = json.getAsJsonObject("goal");
		assertEquals(List.of("id", "tier", "set_at", "saved", "reached"), List.copyOf(g.keySet()));
		Gear back = Gear.fromJson(json.toString());
		assertEquals(new Goal("divan_topaz", 0, DAY, 2_500_000, true), back.goal());
		assertEquals(json, back.toJson());
		// cleared = no key
		back.goal(null);
		assertFalse(back.toJson().has("goal"));
	}

	// 0.30.0-alpha.51: the tier u had, at the goals end. an older goal has none and saves as it was
	@Test
	void fromIsSavedOnlyWhenKnown() {
		Gear gear = new Gear();
		gear.goal(new Goal("drill_prismatic", 4, DAY, 0, false, 0));
		JsonObject g = gear.toJson().getAsJsonObject("goal");
		assertEquals(List.of("id", "tier", "set_at", "saved", "reached", "from"), List.copyOf(g.keySet()));
		assertEquals(0, Gear.fromJson(gear.toJson().toString()).goal().from());
		gear.goal(new Goal("drill_prismatic", 4, DAY, 0, false, -1));
		assertEquals(-1, Gear.fromJson(gear.toJson().toString()).goal().from());
		Gear old = Gear.fromJson("{\"version\":1,\"goal\":{\"id\":\"drill_prismatic\",\"tier\":4,\"set_at\":1,\"saved\":0,\"reached\":false}}");
		assertEquals(Goal.UNKNOWN, old.goal().from());
		assertFalse(old.toJson().getAsJsonObject("goal").has("from"));
		assertEquals(Goal.UNKNOWN, old.goal().withSaved(5).withReached().from());
		// 0.30.0-alpha.73: the gems u had, at the end, power accessories only
		assertFalse(old.toJson().getAsJsonObject("goal").has("gems"));
		Goal relic = new Goal("relic_of_power", 3, DAY, 0, false, 2, List.of("relic_topaz")).withSaved(5).withReached();
		gear.goal(relic);
		assertEquals(relic, Gear.fromJson(gear.toJson().toString()).goal());
		assertEquals(List.of("relic_topaz"), relic.gems());
	}

	// slice 3 wrote this, w/o a goal (trees added for the slice 7 shots)
	@Test
	void olderFileLoadsAsNoGoal() throws IOException {
		String raw = Files.readString(Path.of("src/gametest/resources/seed/progression.json"));
		Gear gear = Gear.fromJson(raw);
		assertNull(gear.goal());
		// written back the same
		JsonObject saved = gear.toJson();
		saved.remove("tiers");
		saved.remove("synced");
		assertEquals(JsonParser.parseString(raw), saved);
	}

	// a goal w/o its keys loads as none, the rest stays
	@Test
	void brokenGoalIsNoGoal() {
		JsonObject json = new Gear().toJson();
		json.add("goal", new JsonObject());
		Gear gear = Gear.fromJson(json.toString());
		assertNull(gear.goal());
	}
}
