package dev.skysurveyor.progression;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.progression.PowderList.PerkRow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

// powder list (progression slice 7): costs against the menus own text, nicks tree on his numbers, the place rule
class PowderListTest {
	private static final Upgrades ALL = Upgrades.defaults();
	private static final long NOW = 1_800_000_000_000L;

	private static Upgrades.Perk perk(String id) {
		return ALL.perks().stream().filter(p -> p.id().equals(id)).findFirst().orElseThrow();
	}

	@Test
	void fileHasTheThirteen() {
		List<String> ids = ALL.perks().stream().map(Upgrades.Perk::id).toList();
		assertEquals(List.of("mining_speed", "speedy_mineman", "mining_fortune", "fortunate_mineman", "warm_heart", "rags_to_riches", "eager_adventurer",
				"gem_lover", "mining_master", "steady_hand", "professional", "surveyor", "dead_mans_chest"), ids);
		assertEquals(11, ALL.perksLeftOut().size());
		// perks arent upgrades, not in the coin list
		for (Upgrades.Perk p : ALL.perks()) assertNull(ALL.get(p.id()), p.id());
	}

	// next-level costs the menu showed in his logs (calc-prototype/hotm_check.py, 45 of 45 equal)
	@Test
	void costsAgainstTheMenu() {
		assertEquals(168_693, perk("speedy_mineman").cost(42));
		assertEquals(79_507, perk("mining_speed").cost(42));
		assertEquals(42_802, perk("mining_fortune").cost(32));
		assertEquals(33, perk("fortunate_mineman").cost(2));
		assertEquals(81, perk("gem_lover").cost(2));
		assertEquals(9_243, perk("professional").cost(52));
		assertEquals(9_243, perk("eager_adventurer").cost(52));
		// offset 7
		assertEquals(59_049, perk("mining_master").cost(2));
		assertEquals(30, perk("warm_heart").cost(2));
		assertEquals(81, perk("surveyor").cost(2));
		assertEquals(33, perk("dead_mans_chest").cost(2));
		// stats as the menu says them: "+755 Mining Speed when mining Gemstones" at 141, gem lover 104 at 21, warm heart 20.4 at 51
		assertEquals(755, perk("professional").at(141).get("gem_speed"), 1e-9);
		assertEquals(60, perk("professional").at(2).get("gem_speed"), 1e-9);
		assertEquals(104, perk("gem_lover").at(21).get("gemstone_fortune"), 1e-9);
		assertEquals(20.4, perk("warm_heart").at(51).get("cold_resistance"), 1e-9);
		assertEquals(Map.of("shaft:gemstone_spread", 0.1), perk("steady_hand").stats());
		assertEquals("gemstone", perk("speedy_mineman").powder());
	}

	// the fixture screen itself: speedy mineman's upgrade part and cost line, log 12-01
	@Test
	void costOnTheFixtureScreen() {
		JsonObject screen = OwnedTest.screen("Heart of the Mountain", "2026-12-01");
		for (JsonElement e : screen.getAsJsonArray("slots")) {
			JsonObject s = e.getAsJsonObject();
			if (!TextPatterns.clean(s.get("name").getAsString()).equals("Speedy Mineman")) continue;
			List<String> lore = new ArrayList<>();
			s.getAsJsonArray("lore").forEach(l -> lore.add(TextPatterns.clean(l.getAsString())));
			String cost = lore.get(lore.indexOf("Cost") + 1);
			Matcher m = Pattern.compile("([\\d,]+) Gemstone Powder").matcher(cost);
			assertTrue(m.matches(), cost);
			assertEquals(Double.parseDouble(m.group(1).replace(",", "")), perk("speedy_mineman").cost(42));
			return;
		}
		throw new AssertionError("no Speedy Mineman on the fixture");
	}

	// his tree on 12-01 (opened in the dwarven mines), the research/19 player: only speedy mineman isnt maxed
	@Test
	void nicksTreeOnHisNumbers() {
		Gear gear = new Gear();
		OwnedTest.feed(gear, OwnedTest.screen("Heart of the Mountain", "2026-12-01"), Owned.Place.TUNNELS, NOW);
		Gear.Trees trees = gear.trees(NOW);
		assertEquals("crystaline", trees.shaft());
		assertEquals("crystaline", trees.tunnels());
		Valued.Player p = ConsumableRowsTest.nick();
		List<PerkRow> rows = PowderList.build(p, ALL, trees);
		assertEquals(List.of("hotm:speedy_mineman"), rows.stream().map(PerkRow::id).toList());
		PerkRow r = rows.getFirst();
		// shown 42 w/ the omelette, upgrade part 42: his own is 41
		assertEquals(41, r.level());
		assertEquals(42, r.next());
		assertNull(r.tree());
		assertEquals(168_693, r.cost());
		assertEquals(Map.of("mining_speed", 40.0), r.shown());
		assertEquals(p.gain(Map.of("mining_speed", 40.0)), r.valued().gain(), 1e-6);
		assertEquals(r.valued().gain() / 0.168693, r.perMillion(), 1e-6);
		double toMax = 0;
		for (int l = 42; l <= 50; l++) toMax += perk("speedy_mineman").cost(l);
		assertEquals(toMax, r.toMaxCost());
		assertEquals(p.gain(Map.of("mining_speed", 360.0)), r.toMax(), 1e-6);
		assertTrue(r.valued().gain() > 0);
		assertFalse(r.empty());
		// pinned 12-12, research/19 player
		assertEquals(90_584, r.valued().gain(), 1);
		assertEquals(536_978, r.perMillion(), 1);
		assertEquals(805_951, r.toMax(), 1);
		assertEquals(2_039_597, r.toMaxCost());
	}

	private static Gear.Perk seen(int level, int max, int next) {
		return new Gear.Perk(NOW, level, max, true, next);
	}

	// shaft tree read in a shaft, spawning tree outside: each counts only where it's on. maxed, off and locked left out
	@Test
	void twoTreesPlaceRuleAndSort() {
		Gear gear = new Gear();
		Map<String, Gear.Perk> shaft = new LinkedHashMap<>();
		shaft.put("Rags to Riches", seen(21, 50, 21));
		shaft.put("Professional", seen(101, 140, 101));
		shaft.put("Mining Fortune", seen(51, 0, 0));
		shaft.put("Warm Heart", new Gear.Perk(NOW, 20, 50, false, 21));
		shaft.put("Steady Hand", seen(0, 100, 0));
		gear.tree("shaft mine", true, shaft, NOW);
		Map<String, Gear.Perk> spawn = new LinkedHashMap<>();
		spawn.put("Rags to Riches", seen(10, 50, 11));
		spawn.put("Surveyor", seen(5, 20, 6));
		spawn.put("Mining Master", seen(3, 10, 4));
		gear.tree("spawning", false, spawn, NOW);
		// his shaft tree opened in the dwarven mines after a shaft: still the shaft tree
		gear.tree("shaft mine", false, Map.of("Rags to Riches", seen(21, 50, 21)), NOW + 1);
		Gear.Trees trees = gear.trees(NOW + 2);
		assertEquals("shaft mine", trees.shaft());
		assertEquals("spawning", trees.tunnels());
		Valued.Player p = ConsumableRowsTest.nick();
		List<PerkRow> rows = PowderList.build(p, ALL, trees);
		Map<String, PerkRow> by = new LinkedHashMap<>();
		for (PerkRow r : rows) by.put(r.id(), r);
		assertEquals(List.of("hotm:rags_to_riches:shaft mine", "hotm:professional:shaft mine", "hotm:rags_to_riches:spawning", "hotm:surveyor:spawning",
				"hotm:mining_master:spawning").stream().sorted().toList(), by.keySet().stream().sorted().toList());
		assertEquals(Map.of("shaft:mining_fortune", 4.0), by.get("hotm:rags_to_riches:shaft mine").valued().step());
		assertEquals(Map.of("shaft:gem_speed", 5.0), by.get("hotm:professional:shaft mine").valued().step());
		assertEquals(0.1, by.get("hotm:mining_master:spawning").valued().step().get("tunnel:pristine"), 1e-9);
		// a shaft-only stat in the spawning tree adds nothing, last
		PerkRow nothing = by.get("hotm:rags_to_riches:spawning");
		assertTrue(nothing.empty());
		assertEquals(0, nothing.valued().gain());
		assertEquals(Map.of("shaft:mining_fortune", 4.0), nothing.shown());
		assertSame(nothing, rows.getLast());
		for (int i = 1; i < rows.size(); i++) assertTrue(rows.get(i - 1).perMillion() >= rows.get(i).perMillion(), rows.toString());
		// mining master 3 to 4: level 4 at offset 7
		assertEquals(Math.floor(Math.pow(11, 5)), by.get("hotm:mining_master:spawning").cost());
	}

	// no hotm read: no rows, the tab says not seen. a slice 2 to 6 file loads and writes back the same
	@Test
	void saveWithoutPerks() {
		Gear empty = new Gear();
		assertFalse(empty.toJson().has("trees"));
		assertSame(Gear.Trees.NONE, empty.trees(NOW));
		assertEquals(List.of(), PowderList.build(ConsumableRowsTest.nick(), ALL, Gear.Trees.NONE));
		String old = "{\"version\":1,\"slots\":{},\"pages\":{},\"perks\":{\"Speedy Mineman\":{\"at\":" + NOW
				+ ",\"level\":42,\"max\":50,\"enabled\":true}},\"active_pet\":{},\"marks\":{}}";
		Gear back = Gear.fromJson(old);
		assertEquals(JsonParser.parseString(old), back.toJson());
		// flat perks have no tree, not used for the list
		assertSame(Gear.Trees.NONE, back.trees(NOW));
		assertEquals(42, back.perk("Speedy Mineman", NOW).level());
		assertEquals(0, back.perk("Speedy Mineman", NOW).next());
		Owned owned = Owned.of(ALL, back);
		ProgressionList.Input in = new ProgressionList.Input(ConsumableRowsTest.nick(), ALL, owned.all(Owned.Place.SHAFT, NOW),
				owned.all(Owned.Place.TUNNELS, NOW), Map.of(), UpgradePrices.of(ALL, id -> null, UpgradePrices.Side.INSTA_BUY), id -> null, id -> null, Map.of());
		ProgressionList.Result result = ProgressionList.build(in);
		assertFalse(result.perksSeen());
		assertEquals(List.of(), result.perks());
	}

	// trees round trip, next kept, an older file's trees key survives in it
	@Test
	void treesRoundTrip() {
		Gear gear = new Gear();
		OwnedTest.feed(gear, OwnedTest.screen("Heart of the Mountain", "2026-12-01"), Owned.Place.SHAFT, NOW);
		JsonObject json = gear.toJson();
		Gear back = Gear.fromJson(json.toString());
		assertEquals(json, back.toJson());
		assertEquals(42, back.trees(NOW).perks().get("crystaline").get("Speedy Mineman").next());
		assertTrue(json.getAsJsonObject("trees").getAsJsonObject("crystaline").get("shaft").getAsLong() == NOW);
		// forgotten after 30 days like the rest
		assertSame(Gear.Trees.NONE, back.trees(NOW + 31L * 24 * 3_600_000));
	}
}
