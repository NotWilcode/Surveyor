package dev.skysurveyor.progression;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.calc.GameData;
import dev.skysurveyor.money.ItemPrice;
import dev.skysurveyor.progression.ProgressionList.Result;
import dev.skysurveyor.progression.ProgressionList.UseRow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConsumableRowsTest {
	private static final long NOW = 1_800_000_000_000L;
	private static final Upgrades ALL = Upgrades.defaults();
	// nicks prices.json 12-12: lowest bin, bazaar [buy order, insta-buy]
	private static final Map<String, ItemPrice> BOOK = Map.of("CHILLED_PRISTINE_POTATO", new ItemPrice(null, null, 234375.0), "FILET_O_FORTUNE",
			new ItemPrice(null, null, 140625.0), "ENCHANTED_GLACITE", new ItemPrice(1753.8, 1947.9, null), "ENCHANTED_REDSTONE", new ItemPrice(197.5, 269.4, null),
			"ENCHANTED_GLOWSTONE", new ItemPrice(105091.9, 130279.6, null), "ENCHANTED_GUNPOWDER", new ItemPrice(3333.5, 4099.7, null));

	static Valued.Player nick() {
		return new Valued.Player(ProgressionTest.r19(), ProgressionTest.r19Context(), ProgressionTest.R19_PRICES, ALL.game(), GameData.defaults());
	}

	private static Result build(Valued.Player player, Function<String, ItemPrice> book, Set<String> running) {
		return build(player, book, running, Map.of());
	}

	private static Result build(Valued.Player player, Function<String, ItemPrice> book, Set<String> running, Map<String, Double> shares) {
		Gear gear = new Gear();
		Owned owned = Owned.of(ALL, gear);
		ProgressionList.Input in = new ProgressionList.Input(player, ALL, owned.all(Owned.Place.SHAFT, NOW), owned.all(Owned.Place.TUNNELS, NOW), Map.of(),
				UpgradePrices.of(ALL, book, UpgradePrices.Side.INSTA_BUY), id -> null, id -> null, Map.of(), null, running, Gear.Trees.NONE, Map.of(), shares);
		return ProgressionList.build(in);
	}

	@Test
	void fileHasTheSourcedThree() {
		assertEquals(3, ALL.uses().size());
		Upgrades.Use potato = use("buff_pristine_potato");
		assertEquals(Map.of("shaft:pristine", 0.1), potato.stats());
		assertEquals(60, potato.minutes());
		assertEquals(250_000, potato.shop());
		assertEquals("pristine_potato", potato.effect());
		Upgrades.Use filet = use("buff_filet");
		assertEquals(Map.of("mining_fortune", 20.0), filet.stats());
		assertEquals(100_000, filet.shop());
		Upgrades.Use cold = use("buff_cold_potion");
		assertEquals(Map.of("cold_resistance", 10.0), cold.stats());
		// 61440 ticks on his splash
		assertEquals(51.2, cold.minutes());
		assertNull(cold.shop());
		// used up = not an upgrade row
		for (Upgrades.Use u : ALL.uses()) assertNull(ALL.get(u.id()), u.id());
		// cakes stay placed (wiki), so they're upgrades
		assertEquals("island", ALL.get("buff_century_cake").on().slot());
		assertEquals("island", ALL.get("buff_corpse_cake").on().slot());
	}

	private static Upgrades.Use use(String id) {
		return ALL.uses().stream().filter(u -> u.id().equals(id)).findFirst().orElseThrow();
	}

	// research/19 player, nicks 12-12 prices: filet pays, potato loses, the potion about breaks even
	@Test
	void netPerHourOnNicksNumbers() {
		Valued.Player p = nick();
		Result r = build(p, BOOK::get, Set.of());
		assertEquals(3, r.uses().size());
		for (UseRow u : r.uses()) {
			assertFalse(u.running(), u.id());
			double hours = u.use().minutes() / 60;
			assertEquals(p.gain(u.use().stats()), u.valued().gain(), 1e-6, u.id());
			assertEquals(u.valued().price() / hours, u.cost(), 1e-6, u.id());
			assertEquals(u.valued().gain() - u.cost(), u.net(), 1e-6, u.id());
		}
		// most net first
		for (int i = 1; i < r.uses().size(); i++) assertTrue(r.uses().get(i - 1).net() >= r.uses().get(i).net());
		UseRow filet = r.use("buff_filet");
		UseRow potato = r.use("buff_pristine_potato");
		UseRow cold = r.use("buff_cold_potion");
		// brynmor's price, the bin left out (nick 12-14)
		assertEquals(100_000, filet.valued().price());
		assertEquals(250_000, potato.valued().price());
		// brewed: the parts at insta-buy, the session costs' sum. one brew = 3 bottles (nick 12-15)
		assertEquals((1947.9 + 269.4 + 130279.6 + 4099.7) / 3, cold.valued().price(), 1e-6);
		assertEquals(4, cold.parts().size());
		assertTrue(filet.parts().isEmpty());
		assertEquals(373933.26297556236, filet.valued().gain(), 0.5);
		assertEquals(273933.26297556236, filet.net(), 0.5);
		// shaft side only: less than a pristine points 2.68M / 10 (that one counts the spawn side too)
		assertEquals(199771.33880581707, potato.valued().gain(), 0.5);
		assertEquals(199771.33880581707 - 250_000, potato.net(), 0.5);
		// +10 cold res, as whatPointsAreWorthForNick. 51.2 min a potion
		assertEquals(53146.734168649346, cold.valued().gain(), 0.5);
		assertEquals(160074.140625 / 3, cold.cost(), 0.01);
		assertEquals(53146.734168649346 - 160074.140625 / 3, cold.net(), 0.5);
		assertEquals(p.leaving(), r.now());
		assertTrue(potato.net() < 0, "a loss stays in the list");
	}

	// running: ur numbers have it already, its worth is now minus now w/o it, never added on top
	@Test
	void runningIsNotCountedTwice() {
		Valued.Player p = nick();
		Result off = build(p, BOOK::get, Set.of());
		Result on = build(p, BOOK::get, Set.of("filet_o_fortune"));
		UseRow running = on.use("buff_filet");
		assertTrue(running.running());
		Map<String, Double> stats = running.use().stats();
		Valued.Player without = p.off(stats, 1);
		assertEquals(without.gain(stats), running.valued().gain(), 1e-6);
		// off then on again = where u are, but for the 2nd order bit (fortune is a ratio): 0.3%
		assertEquals(p.leaving() - without.leaving(), running.valued().gain(), 0.003 * running.valued().gain());
		assertNotEquals(p.gain(stats), running.valued().gain());
		// you now stays the same, nothing added to it
		assertEquals(off.now(), on.now());
		assertEquals(p.leaving(), on.now());
		// the other two are still offered on top
		assertFalse(on.use("buff_pristine_potato").running());
		assertEquals(off.use("buff_pristine_potato").valued().gain(), on.use("buff_pristine_potato").valued().gain());
		// your numbers go from w/o it to now
		assertFalse(running.changes().isEmpty());
		// cold res is worth more taken off than put on (the freeze isnt linear): 106.5k against 53.1k
		UseRow cold = build(p, BOOK::get, Set.of("cold_resistance")).use("buff_cold_potion");
		assertEquals(106523.25055518746, cold.valued().gain(), 0.5);
		assertEquals(running.net(), running.valued().gain() - running.cost(), 1e-6);
	}

	// nick 12-15: 118 cold res in a shaft, 128 w/ the potion (game logs since 11-29), and every measured shaft had it on
	// the list put +10 on top of the 128: no 20 crossed, a loss. off first: 118 -> 128 is a freezing spread step
	@Test
	void aPotionInTheMeasuredShaftsIsntAddedOnTop() {
		Rules.State at128 = new Rules.State(ALL.rules(), Map.of("shaft:cold_resistance", Map.of(128.0, 1.0)), Map.of("freezing_spread", 10), List.of());
		Valued.Player p = new Valued.Player(ProgressionTest.r19(), ProgressionTest.r19Context(), ProgressionTest.R19_PRICES, ALL.game(), GameData.defaults(),
				at128);
		String potion = "buff_cold_potion";
		UseRow onTop = build(p, BOOK::get, Set.of(), Map.of()).use(potion);
		UseRow real = build(p, BOOK::get, Set.of(), Map.of("cold_resistance", 1.0)).use(potion);
		assertTrue(onTop.valued().derived().isEmpty());
		assertEquals(0.5, real.valued().derived().get("shaft:gemstone_spread"), 1e-12);
		// was a loss at a whole brew a potion, at a 3rd its about even. the step is what counts
		assertTrue(onTop.valued().gain() < real.valued().gain() / 3);
		assertTrue(real.net() > 0, "net " + real.net());
		// its timer isnt running now, the measured shafts decide
		assertFalse(real.running());
		// no shaft knows: the timer stands in, same answer when it runs
		assertEquals(real.valued().gain(), build(p, BOOK::get, Set.of("cold_resistance"), Map.of()).use(potion).valued().gain(), 1e-6);
		// the shafts know better than the timer
		assertEquals(onTop.valued().gain(), build(p, BOOK::get, Set.of("cold_resistance"), Map.of("cold_resistance", 0.0)).use(potion).valued().gain(), 1e-6);
		// on for half the blocks: those were at 128 (118 w/o), the rest at 118 already. a step for all of them either way
		Rules.State mixed = new Rules.State(ALL.rules(), Map.of("shaft:cold_resistance", Map.of(118.0, 1.0, 128.0, 1.0)), Map.of("freezing_spread", 10), List.of());
		Valued.Player half = new Valued.Player(ProgressionTest.r19(), ProgressionTest.r19Context(), ProgressionTest.R19_PRICES, ALL.game(), GameData.defaults(),
				mixed);
		assertEquals(0.5, build(half, BOOK::get, Set.of(), Map.of("cold_resistance", 0.5)).use(potion).valued().derived().get("shaft:gemstone_spread"), 1e-12);
		// you now never moves
		assertEquals(p.leaving(), build(p, BOOK::get, Set.of(), Map.of("cold_resistance", 1.0)).now());
		// the others w/ a share: filet on in all of them = as if its timer ran
		assertEquals(build(p, BOOK::get, Set.of("filet_o_fortune"), Map.of()).use("buff_filet").valued().gain(),
				build(p, BOOK::get, Set.of(), Map.of("filet_o_fortune", 1.0)).use("buff_filet").valued().gain(), 1e-6);
	}

	@Test
	void noPriceOrNoLengthIsLeftOut() {
		// bazaar not in: the potion has no price, the other two have brynmor's
		Result r = build(nick(), id -> null, Set.of());
		assertNull(r.use("buff_cold_potion"));
		assertEquals(100_000, r.use("buff_filet").valued().price());
		assertEquals(250_000, r.use("buff_pristine_potato").valued().price());
		// one part missing = no price, not a cheaper one
		Result part = build(nick(), id -> id.equals("ENCHANTED_GLOWSTONE") ? null : BOOK.get(id), Set.of());
		assertNull(part.use("buff_cold_potion"));
		// no length
		String json = """
				{"numbers": %s, "upgrades": [], "consumables": [
				 {"id": "a", "name": "A", "stats": {"mining_fortune": 20}, "buy": [], "shop": 100000, "source": "MEASURED"},
				 {"id": "b", "name": "B", "stats": {"mining_fortune": 20}, "minutes": 60, "buy": [], "shop": 100000, "source": "MEASURED"},
				 {"id": "c", "name": "C", "stats": {"mining_fortune": 20}, "minutes": 60, "buy": [], "source": "MEASURED"}]}
				""".formatted(numbersJson());
		Upgrades few = Upgrades.parse(json);
		Owned owned = Owned.of(few, new Gear());
		ProgressionList.Input in = new ProgressionList.Input(nick(), few, owned.all(Owned.Place.SHAFT, NOW), owned.all(Owned.Place.TUNNELS, NOW), Map.of(),
				UpgradePrices.of(few, BOOK::get, UpgradePrices.Side.INSTA_BUY), id -> null, id -> null, Map.of(), null, Set.of());
		Result small = ProgressionList.build(in);
		assertEquals(1, small.uses().size());
		assertEquals("b", small.uses().getFirst().id());
	}

	// the real files numbers block, so the parse sees a whole file
	private static String numbersJson() {
		try (var in = Upgrades.class.getResourceAsStream("/skysurveyor/upgrades.json")) {
			com.google.gson.JsonObject root = com.google.gson.JsonParser.parseString(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8))
					.getAsJsonObject();
			return root.get("numbers").toString();
		} catch (java.io.IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
	}
}
