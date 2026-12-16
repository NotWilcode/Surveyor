package dev.skysurveyor.calc;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.calc.YourNumbers.Num;
import dev.skysurveyor.calc.YourNumbers.Source;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

// vs guide_model.py (11-25, green loop + layouts 11-26), same model in python
class ShaftModelTest {
	private static final GameData DATA = GameData.defaults();
	// guide_model.py PRICES
	static final Map<String, Double> PRICES = Map.ofEntries(Map.entry("JASP", 3_180_000 / 80.0), Map.entry("ONYX", 38_400.0),
			Map.entry("PERI", 38_400.0), Map.entry("CITR", 38_400.0), Map.entry("AQUA", 38_400.0), Map.entry("TOPA", 32_000.0),
			Map.entry("AMBE", 2_220_000 / 80.0), Map.entry("SAPP", 2_150_000 / 80.0), Map.entry("AMET", 2_120_000 / 80.0),
			Map.entry("JADE", 25_600.0), Map.entry("OPAL", 25_600.0), Map.entry("RUBY", 1_700_000 / 80.0));
	private static final double CAMPFIRE = 2_810_000;

	// guide_model.py NICK
	static Map<NumberId, Double> nick() {
		Map<NumberId, Double> v = new EnumMap<>(NumberId.class);
		v.put(NumberId.FREEZE, 755.0);
		v.put(NumberId.SETUP, 72.0);
		v.put(NumberId.EFFICIENCY, 0.65);
		v.put(NumberId.BOOST, 0.22);
		v.put(NumberId.SPREAD, 0.17);
		v.put(NumberId.GEMS_PER_BLOCK, 110.0);
		v.put(NumberId.FLAWED, 0.15);
		v.put(NumberId.TICKS_4000, 11.0);
		v.put(NumberId.TICKS_3500, 10.0);
		v.put(NumberId.TICKS_3000, 8.0);
		v.put(NumberId.TICKS_2500, 7.0);
		v.put(NumberId.BOOST_TICKS, 4.0);
		v.put(NumberId.EXTRA_CORPSE, 0.32);
		v.put(NumberId.LAPIS_SHARE, 0.59);
		v.put(NumberId.SPAWN_GEM, 0.19);
		v.put(NumberId.OTHER, 72_100.0);
		v.put(NumberId.COINS_PER_SPAWN, 1_400_000.0);
		v.put(NumberId.LAPIS_LOOT, 174_400.0);
		v.put(NumberId.SPAWN, 106.0);
		v.put(NumberId.NOT_MINING, 27.0);
		// same as a skip = model before the way back, guide_model.py w/o "back"
		v.put(NumberId.BACK_MINED, 27.0);
		v.put(NumberId.CLOSE_CALL, 1_000_000.0);
		v.put(NumberId.KEY_CLOSE_CALL, 300_000.0);
		// research/16: wiki table at his prices, 5.80 rolls
		v.put(NumberId.KEY_LOOT, 2_989_000.0);
		v.put(NumberId.EXTRA_ROLL, 0.302);
		// log 2026-12-14_10-09-31 (glossy fortune X), research/11 s14 (refined mind V)
		v.put(NumberId.REFINED_MIND, 5.0);
		v.put(NumberId.GLOSSY_FORTUNE, 10.0);
		// not in guide_model.py, layout presets only
		v.put(NumberId.STEP_CLOSE, 0.875);
		v.put(NumberId.STEP_MOVES, 0.985);
		// lvl 100 golem, guide_model.py w/o "per_corpse"
		v.put(NumberId.PRISTINE_PER_CORPSE, 1.0);
		return v;
	}

	static YourNumbers numbers(Map<NumberId, Double> values, String spawnGem) {
		Map<NumberId, Num> nums = new EnumMap<>(NumberId.class);
		values.forEach((id, value) -> nums.put(id, new Num(value, Source.TRACKED, value, id == NumberId.TICKS_4000 ? 7 : 1, "shafts")));
		for (NumberId id : new NumberId[] {NumberId.TICKS_3500, NumberId.TICKS_3000, NumberId.TICKS_2500}) {
			nums.put(id, new Num(values.get(id), Source.CALCULATED, null, 0, null));
		}
		double freeze = values.get(NumberId.FREEZE);
		double perCold = ColdModel.exposure(freeze) / 100;
		nums.put(NumberId.CAMPFIRE, new Num(ColdModel.secondsUntil(150, perCold) - freeze, Source.CALCULATED, null, 0, null));
		return new YourNumbers(nums, spawnGem);
	}

	private static void gains(ShaftModel.Guide guide, String code, double[] gain, double[] campfire) {
		ShaftModel.Row row = guide.row(code);
		for (int k = 0; k <= 4; k++) {
			assertEquals(gain[k], row.lapis().get(k).gain(), 0.5, code + " " + k + " lapis");
			assertEquals(campfire[k], row.lapis().get(k).campfire(), 0.5, code + " campfire " + k + " lapis");
		}
	}

	// guide_model.py "nick, 82 s back" (11-26): mined = inside + 82 s, not 27
	@Test
	void theWayBackAfterAMinedShaftCounts() {
		Map<NumberId, Double> v = nick();
		v.put(NumberId.BACK_MINED, 82.0);
		ShaftModel.Guide guide = ShaftModel.run(numbers(v, "PERI"), PRICES, CAMPFIRE, DATA);
		assertEquals(755 + 82 - 27, guide.away(), 1e-9);
		assertEquals(54_825_089.3, guide.perHour(guide.leaving()), 1);
		assertEquals(45_351_257.9, guide.perHour(guide.skipAll()), 1);
		// green only = the headline + the share since alpha.14, yellow apart
		assertEquals(54_168_486.7, guide.perHour(guide.greenOnly()), 1);
		assertEquals(0.221597, guide.minedShare(), 1e-6);
		assertEquals(0.157816, guide.closeShare(), 1e-6);
		gains(guide, "JASP", new double[] {54735.2, 760701.5, 1466667.7, 2172634.0, 2878600.2},
				new double[] {-2136666.9, -1886788.0, -1636909.0, -1387030.0, -1137151.0});
		gains(guide, "PERI", new double[] {-335257.6, 346732.4, 1028722.5, 1710712.5, 2392702.6},
				new double[] {-2274706.1, -2033313.6, -1791921.1, -1550528.6, -1309136.0});
		gains(guide, "JADE", new double[] {-2471118.8, -1920438.5, -1369758.2, -819078.0, -268397.7},
				new double[] {-3030700.9, -2835785.9, -2640870.9, -2445955.9, -2251040.9});
	}

	// guide_model.py "nick, golem 0.988" (12-15): his own frozen perfection, slice 2
	@Test
	void ownPristinePerCorpse() {
		Map<NumberId, Double> v = nick();
		v.put(NumberId.BACK_MINED, 82.0);
		v.put(NumberId.PRISTINE_PER_CORPSE, 0.988);
		ShaftModel.Guide guide = ShaftModel.run(numbers(v, "PERI"), PRICES, CAMPFIRE, DATA);
		assertEquals(54_777_499.6, guide.perHour(guide.leaving()), 1);
		assertEquals(54_119_250.8, guide.perHour(guide.greenOnly()), 1);
		assertEquals(0.221597, guide.minedShare(), 1e-6);
		assertEquals(0.157816, guide.closeShare(), 1e-6);
		gains(guide, "JASP", new double[] {65442.9, 762937.5, 1460432.2, 2157926.9, 2855421.5},
				new double[] {-2133471.2, -1886590.7, -1639710.3, -1392829.9, -1145949.5});
		gains(guide, "PERI", new double[] {-324549.9, 349256.2, 1023062.4, 1696868.5, 2370674.7},
				new double[] {-2271510.4, -2033014.5, -1794518.7, -1556022.9, -1317527.1});
		assertEquals(697_494.7, guide.row("JASP").lapis().get(0).pristine(), 0.5);
		assertEquals(673_806.2, guide.row("PERI").lapis().get(0).pristine(), 0.5);
	}

	@Test
	void nicksNumbers() {
		ShaftModel.Guide guide = ShaftModel.run(numbers(nick(), "PERI"), PRICES, CAMPFIRE, DATA);
		assertEquals(57_552_604.3, guide.perHour(guide.leaving()), 1);
		assertEquals(45_351_257.9, guide.perHour(guide.skipAll()), 1);
		assertEquals(56_632_051.3, guide.perHour(guide.greenOnly()), 1);
		assertEquals(0.239755, guide.minedShare(), 1e-6);
		assertEquals(0.139658, guide.closeShare(), 1e-6);
		// peridot = his spawn gem, 19%. others share the rest
		assertEquals(0.19, guide.row("PERI").chance(), 1e-9);
		assertEquals(0.81 / 16, guide.row("JASP").chance(), 1e-9);
		assertEquals(241.75, guide.campfire(), 1e-4);
		assertArrayEquals(new double[] {0.096136, 0.339285, 0.38861, 0.156581, 0.019388}, guide.lapisChance(), 1e-6);
		gains(guide, "JASP", new double[] {320320.2, 1026286.5, 1732252.7, 2438219.0, 3144185.3},
				new double[] {-2319827.2, -2069948.2, -1820069.2, -1570190.2, -1320311.2});
		gains(guide, "PERI", new double[] {-69672.6, 612317.5, 1294307.5, 1976297.5, 2658287.6},
				new double[] {-2457866.3, -2216473.8, -1975081.3, -1733688.8, -1492296.3});
		gains(guide, "TOPA", new double[] {-1397911.3, -797579.5, -197247.7, 403084.1, 1003415.9},
				new double[] {-2928000.6, -2715511.3, -2503022.0, -2290532.6, -2078043.3});
		gains(guide, "JADE", new double[] {-2205533.8, -1654853.5, -1104173.2, -553492.9, -2812.6},
				new double[] {-3213861.1, -3018946.1, -2824031.1, -2629116.1, -2434201.1});
		gains(guide, "RUBY", new double[] {-3048473.4, -2549615.9, -2050758.3, -1551900.8, -1053043.3},
				new double[] {-3512222.3, -3335650.1, -3159077.9, -2982505.7, -2805933.5});
		// key corpse: pristine whole shaft + loot - key at insta-buy (research/16)
		ShaftModel.Guide keyed = ShaftModel.run(numbers(nick(), "PERI"), PRICES, CAMPFIRE,
				Map.of("Tungsten", 3_213_703.1, "Umber", 3_705_229.4), DATA);
		assertEquals(681_990.0, keyed.row("PERI").lapis().get(2).pristine(), 0.5);
		assertEquals(705_966.3, keyed.row("JASP").lapis().get(0).pristine(), 0.5);
		assertEquals(681_990.0 + 2_989_000 - 3_213_703.1, keyed.keyGain(keyed.row("PERI"), 2, "Tungsten"), 0.5);
		assertEquals(681_990.0 + 2_989_000 - 3_705_229.4, keyed.keyGain(keyed.row("PERI"), 2, "Umber"), 0.5);
		assertNull(guide.keyGain(guide.row("PERI"), 2, "Umber"), "no key price");
		// each corpse adds the same flawed share, so same gain at every count
		for (int k = 0; k <= 4; k++) assertEquals(keyed.keyGain(keyed.row("PERI"), 2, "Tungsten"), keyed.keyGain(keyed.row("PERI"), k, "Tungsten"), 1e-6);
		// tungsten +457k green on the 300k key band (yellow on 1M), umber -34k red
		assertEquals(300_000, keyed.keyBand());
		assertEquals("§a", GuideText.colour(keyed.keyGain(keyed.row("PERI"), 2, "Tungsten"), keyed.keyBand()));
		assertEquals("§c", GuideText.colour(keyed.keyGain(keyed.row("PERI"), 2, "Umber"), keyed.keyBand()));
		assertEquals("§e", GuideText.colour(keyed.keyGain(keyed.row("PERI"), 2, "Tungsten"), keyed.band()));
		// red < 0, yellow < band, green from band
		assertEquals("§c", GuideText.colour(-1, 1_000_000));
		assertEquals("§e", GuideText.colour(0, 1_000_000));
		assertEquals("§e", GuideText.colour(999_999, 1_000_000));
		assertEquals("§a", GuideText.colour(1_000_000, 1_000_000));
		// plain words
		assertEquals("2 Lapis", GuideText.lapis(2));
		assertEquals("Always", GuideText.from(0));
		assertEquals("3 Lapis", GuideText.from(3));
		assertEquals("4 Lapis", GuideText.from(4));
		assertEquals("§7Never", GuideText.campfire(guide.row("JASP"), guide.band()));
		ShaftModel.Guide freeFire = ShaftModel.run(numbers(nick(), "PERI"), PRICES, 0.0, DATA);
		// campfire = 1st green count too (nick 11-26). free one: +483k at 0 is yellow, over 1M from 3 (+1.23M)
		assertEquals("§a3 Lapis", GuideText.campfire(freeFire.row("JASP"), freeFire.band()));
		assertEquals("§aAlways", GuideText.campfire(freeFire.row("JASP"), 400_000));
		// mine from = 1st green cell (nick 11-26). peridot +591k at 1 lapis is yellow, +1.27M at 2
		assertEquals("§a2 Lapis", GuideText.mineFrom(guide.row("PERI")));
		assertEquals("§a1 Lapis", GuideText.mineFrom(guide.row("JASP")));
		assertEquals("§cSkip", GuideText.mineFrom(guide.row("JADE")));
		Map<NumberId, Double> lowBand = nick();
		lowBand.put(NumberId.CLOSE_CALL, 250_000.0);
		assertEquals("§aAlways", GuideText.mineFrom(ShaftModel.run(numbers(lowBand, "PERI"), PRICES, CAMPFIRE, DATA).row("JASP")));
		// key corpse in a skipped shaft: loot - key, no pristine
		assertEquals(2_989_000 - 3_213_703.1, keyed.keyGainSkipped("Tungsten"), 0.5);
		assertNull(guide.keyGainSkipped("Tungsten"), "no key price");
		// ruby w/ a free campfire stays under the band (+4k at 4)
		assertEquals("§7Never", GuideText.campfire(freeFire.row("RUBY"), freeFire.band()));
		// none over 2M: never green
		assertEquals("§7Never", GuideText.campfire(freeFire.row("JASP"), 2_000_000));
		// campfire at 2.81M never pays for him. free: jasper +490k at 0 lapis,
		// over 1M from 3 (+1.24M), ruby only +4k at 4
		assertNull(guide.row("JASP").campfireFrom(guide.band()));
		ShaftModel.Guide free = ShaftModel.run(numbers(nick(), "PERI"), PRICES, 0.0, DATA);
		assertEquals(3, free.row("JASP").campfireFrom(free.band()));
		assertEquals(0, free.row("JASP").campfireFrom(0));
		assertEquals(4, free.row("RUBY").campfireFrom(0));
		// green from 1st count >= close call band
		// 0 + 0 typed: no div by 0 (review 1.4)
		Map<NumberId, Double> noLoop = nick();
		noLoop.put(NumberId.SPAWN, 0.0);
		noLoop.put(NumberId.NOT_MINING, 0.0);
		assertEquals(true, Double.isFinite(ShaftModel.run(numbers(noLoop, "PERI"), PRICES, CAMPFIRE, DATA).leaving()));
		assertEquals(1, guide.row("JASP").mineFrom());
		assertEquals(2, guide.row("PERI").mineFrom());
		assertNull(guide.row("JADE").mineFrom());
	}

	@Test
	void noSpawnGemIsEvenOdds() {
		ShaftModel.Guide guide = ShaftModel.run(numbers(nick(), null), PRICES, CAMPFIRE, DATA);
		assertEquals(56_567_339.6, guide.perHour(guide.leaving()), 1);
		assertEquals(45_286_865.6, guide.perHour(guide.skipAll()), 1);
		assertEquals(55_439_267.7, guide.perHour(guide.greenOnly()), 1);
		assertEquals(0.188292, guide.minedShare(), 1e-6);
		assertEquals(0.172371, guide.closeShare(), 1e-6);
		gains(guide, "TOPA", new double[] {-1191279.4, -590947.6, 9384.2, 609716.0, 1210047.8},
				new double[] {-2861837.4, -2649348.0, -2436858.7, -2224369.4, -2011880.0});
	}

	@Test
	void slowPlayer() {
		Map<NumberId, Double> v = nick();
		v.put(NumberId.EFFICIENCY, 0.5);
		v.put(NumberId.TICKS_4000, 14.0);
		v.put(NumberId.TICKS_3500, 13.0);
		v.put(NumberId.TICKS_3000, 11.0);
		v.put(NumberId.TICKS_2500, 9.0);
		v.put(NumberId.BOOST_TICKS, 5.0);
		v.put(NumberId.SPAWN, 140.0);
		v.put(NumberId.COINS_PER_SPAWN, 400_000.0);
		v.put(NumberId.GEMS_PER_BLOCK, 80.0);
		v.put(NumberId.FREEZE, 600.0);
		v.put(NumberId.EXTRA_CORPSE, 0.25);
		v.put(NumberId.LAPIS_SHARE, 0.5);
		ShaftModel.Guide guide = ShaftModel.run(numbers(v, null), PRICES, CAMPFIRE, DATA);
		assertEquals(23_380_642.0, guide.perHour(guide.leaving()), 1);
		assertEquals(13_488_016.9, guide.perHour(guide.skipAll()), 1);
		// big gap: most of his cells are yellow
		assertEquals(18_982_291.3, guide.perHour(guide.greenOnly()), 1);
		assertEquals(0.133272, guide.minedShare(), 1e-6);
		assertEquals(0.539062, guide.closeShare(), 1e-6);
		assertEquals(200.0, guide.campfire(), 1e-4);
		gains(guide, "JADE", new double[] {22605.7, 219237.6, 415869.5, 612501.4, 809133.3},
				new double[] {-2657083.9, -2582602.1, -2508120.3, -2433638.6, -2359156.8});
		gains(guide, "RUBY", new double[] {-188606.5, -4959.6, 178687.3, 362334.1, 545981.0},
				new double[] {-2737088.5, -2667525.3, -2597962.1, -2528398.9, -2458835.7});
	}

	private static YourNumbers.LayoutNum layout(double efficiency, double weight) {
		return new YourNumbers.LayoutNum(new Num(efficiency, Source.TRACKED, efficiency, 3, "shafts"), weight, 0, 0);
	}

	// guide_model.py "nick w/ layouts": peridot on 3 layouts, jade on its 1, rest on the one efficiency
	@Test
	void aGemTakesItsLayoutsByHowOftenTheyCome() {
		Map<NumberId, Double> v = nick();
		v.put(NumberId.BACK_MINED, 82.0);
		YourNumbers yours = numbers(v, "PERI").withLayouts(Map.of("PERI_1", layout(0.61, 0.5), "PERI_2", layout(0.66, 0.25),
				"PERI_C", layout(0.70, 0.25), "JADE_1", layout(0.70, 1)));
		ShaftModel.Guide guide = ShaftModel.run(yours, PRICES, CAMPFIRE, DATA);
		// best loop picks per layout since alpha.20 (peridot crystal yes, peridot 1 no)
		assertEquals(54_814_877.2, guide.perHour(guide.leaving()), 1);
		assertEquals(52_882_513.0, guide.perHour(guide.greenOnly()), 1);
		assertEquals(0.147761, guide.minedShare(), 1e-6);
		assertEquals(0.232634, guide.closeShare(), 1e-6);
		double[][] expected = {{57032.9, 762999.2, 1468965.4, 2174931.7, 2880897.9}, {-418291.7, 258452.3, 935196.3, 1611940.2, 2288684.2},
				{-1779800.5, -1186760.2, -593719.9, -679.6, 592360.7}};
		String[] gems = {"JASP", "PERI", "JADE"};
		for (int i = 0; i < gems.length; i++) {
			for (int k = 0; k <= 4; k++) assertEquals(expected[i][k], guide.row(gems[i]).lapis().get(k).gain(), 0.5, gems[i] + " " + k);
		}
		// the shaft u are in: its own layout, vs the same leaving
		double[][] own = {{-1015614.0, -375592.6, 264428.9, 904450.3, 1544471.7}, {-162296.4, 530185.8, 1222668.0, 1915150.2, 2607632.4},
				{520357.7, 1254808.6, 1989259.4, 2723710.2, 3458161.0}};
		String[] variants = {"1", "2", "C"};
		for (int i = 0; i < variants.length; i++) {
			for (int k = 0; k <= 4; k++) assertEquals(own[i][k], guide.row("PERI", variants[i]).lapis().get(k).gain(), 0.5, variants[i] + " " + k);
		}
		// 1 layout = the gems row. 70% at 8 ticks, not at jaspers 11
		assertEquals(guide.row("JADE").lapis().get(3).gain(), guide.row("JADE", "1").lapis().get(3).gain(), 1e-6);
		assertEquals(0.19 * 0.25, guide.row("PERI", "C").chance(), 1e-9);
		// no number for the layout = its gem
		assertEquals(guide.row("JASP"), guide.row("JASP", "1"));
		assertEquals(guide.row("PERI"), guide.row("PERI", null));
		// the crystal is green from 1l (+1.23M), type 1 only from 4l (+879k at 3)
		assertEquals(1, guide.row("PERI", "C").mineFrom());
		assertEquals(4, guide.row("PERI", "1").mineFrom());
	}

	private static YourNumbers.LayoutNum layout(double efficiency, double weight, double route) {
		return new YourNumbers.LayoutNum(new Num(efficiency, Source.TRACKED, efficiency, 3, "shafts"), new Num(route, Source.CALCULATED, null, 0, null),
				weight, 0, 0);
	}

	// guide_model.py "routes": u leave when the route is done
	@Test
	void aShortRouteEndsTheShaftEarly() {
		Map<NumberId, Double> v = nick();
		v.put(NumberId.BACK_MINED, 82.0);
		YourNumbers yours = numbers(v, "PERI").withLayouts(Map.of("CITR_1", layout(0.65, 0.5, 784), "CITR_2", layout(0.65, 0.5, 556),
				"PERI_2", layout(0.66, 1, 1394), "JADE_1", layout(0.64, 1, 1100)));
		ShaftModel.Guide guide = ShaftModel.run(yours, PRICES, CAMPFIRE, DATA);
		assertEquals(54_785_244.6, guide.perHour(guide.leaving()), 1);
		assertEquals(53_926_830.4, guide.perHour(guide.greenOnly()), 1);
		assertEquals(0.193016, guide.minedShare(), 1e-6);
		assertEquals(0.149548, guide.closeShare(), 1e-6);
		double[][] expected = {{-935292.5, -526567.0, -117841.5, 290883.9, 699609.4}, {-155629.0, 536853.2, 1229335.4, 1921817.6, 2614299.8},
				{-2468101.8, -2020740.6, -1573379.4, -1126018.2, -678657.0}};
		String[] gems = {"CITR", "PERI", "JADE"};
		for (int i = 0; i < gems.length; i++) {
			for (int k = 0; k <= 4; k++) assertEquals(expected[i][k], guide.row(gems[i]).lapis().get(k).gain(), 0.5, gems[i] + " " + k);
		}
		// citrine 1: 784 blocks are done after 9:11, he took 9:45 and 8:21 (research/17 s9)
		assertEquals(550.978, guide.row("CITR", "1").lapis().getFirst().seconds(), 0.001);
		assertEquals(411.683, guide.row("CITR", "2").lapis().getFirst().seconds(), 0.001);
		assertEquals(176234.3, guide.row("CITR", "1").lapis().get(2).gain(), 0.5);
		assertEquals(-72736.2, guide.row("CITR", "2").lapis().get(3).gain(), 0.5);
		// a route he never finishes changes nothing
		assertEquals(755, guide.row("PERI", "2").lapis().getFirst().seconds(), 1e-9);
		// no campfire on a route thats done b4 the freeze: only its cost
		assertEquals(-CAMPFIRE, guide.row("CITR").lapis().get(4).campfire(), 1e-6);
		assertEquals(-1792850.3, guide.row("PERI").lapis().get(4).campfire(), 0.5);
	}

	// guide_model.py "every gem on a layout", numbers from b4 0.28.0-alpha.34 (lost ticks 2):
	// ticks lost per block cancel out when every gem has a layout, so no cell moved
	@Test
	void everyGemOnALayoutMovesNoCell() {
		Map<NumberId, Double> v = nick();
		v.put(NumberId.BACK_MINED, 82.0);
		Map<String, YourNumbers.LayoutNum> layouts = new HashMap<>();
		layouts.put("JASP_1", layout(0.66, 0.5));
		layouts.put("JASP_C", layout(0.69, 0.5));
		layouts.put("ONYX_1", layout(0.63, 1));
		layouts.put("PERI_1", layout(0.61, 0.5));
		layouts.put("PERI_2", layout(0.66, 0.25));
		layouts.put("PERI_C", layout(0.70, 0.25));
		layouts.put("CITR_1", layout(0.65, 0.5, 784));
		layouts.put("CITR_2", layout(0.65, 0.5, 556));
		layouts.put("AQUA_2", layout(0.67, 1));
		layouts.put("TOPA_1", layout(0.71, 1));
		layouts.put("AMBE_1", layout(0.64, 1));
		layouts.put("SAPP_1", layout(0.66, 1, 1196));
		layouts.put("AMET_1", layout(0.62, 1));
		layouts.put("JADE_1", layout(0.64, 1, 1100));
		layouts.put("OPAL_1", layout(0.65, 1));
		layouts.put("RUBY_1", layout(0.68, 0.5));
		layouts.put("RUBY_2", layout(0.66, 0.5));
		ShaftModel.Guide guide = ShaftModel.run(numbers(v, "PERI").withLayouts(layouts), PRICES, CAMPFIRE, DATA);
		assertEquals(54_875_086.1, guide.perHour(guide.leaving()), 1);
		assertEquals(52_704_701.7, guide.perHour(guide.greenOnly()), 1);
		assertEquals(0.125591, guide.minedShare(), 1e-6);
		assertEquals(0.210562, guide.closeShare(), 1e-6);
		gains(guide, "JASP", new double[] {485144.5, 1218263.3, 1951382.1, 2684500.9, 3417619.7},
				new double[] {-1983697.9, -1724208.2, -1464718.5, -1205228.8, -945739.1});
		gains(guide, "PERI", new double[] {-431838.6, 244905.3, 921649.3, 1598393.2, 2275137.2},
				new double[] {-2308267.0, -2068731.4, -1829195.7, -1589660.0, -1350124.4});
		gains(guide, "TOPA", new double[] {-773371.1, -117624.0, 538123.0, 1193870.0, 1849617.0},
				new double[] {-2429153.5, -2197049.8, -1964946.0, -1732842.3, -1500738.6});
		gains(guide, "SAPP", new double[] {-1886091.7, -1375462.9, -864834.0, -354205.2, 156423.6},
				new double[] {-2810000.0, -2810000.0, -2810000.0, -2810000.0, -2810000.0});
		gains(guide, "JADE", new double[] {-2485334.5, -2037973.3, -1590612.1, -1143250.9, -695889.7},
				new double[] {-2810000.0, -2810000.0, -2810000.0, -2810000.0, -2810000.0});
		gains(guide, "RUBY", new double[] {-3075636.1, -2561429.1, -2047222.1, -1533015.1, -1018808.1},
				new double[] {-3244047.4, -3062042.2, -2880037.1, -2698031.9, -2516026.7});
	}

	@Test
	void gemLayouts() {
		// koenigs public routes (research/20 sheet)
		assertEquals(1346, DATA.layout("CITR_1").route());
		assertEquals(1250, DATA.layout("PERI_C").route());
		assertEquals(1.079, DATA.layout("TOPA_1").card().moves());
		for (GameData.Layout layout : DATA.layouts()) assertEquals(true, layout.card() != null, layout.id());
		assertEquals("PERI", DATA.layout("PERI_2").gem());
		assertEquals("2", DATA.layout("PERI_2").variant());
		assertEquals(24, DATA.layouts().size());
		assertEquals(3, DATA.layoutsOf("PERI").size());
		assertNull(DATA.layout("TUNG_1"));
		assertNull(DATA.layout(null));
		for (GameData.Gem gem : DATA.gems()) assertEquals(false, DATA.layoutsOf(gem.code()).isEmpty(), gem.code());
	}

	@Test
	void aGemWithoutAPriceIsLeftOut() {
		Map<String, Double> prices = new HashMap<>(PRICES);
		prices.remove("RUBY");
		ShaftModel.Guide guide = ShaftModel.run(numbers(nick(), "PERI"), prices, CAMPFIRE, DATA);
		assertNull(guide.row("RUBY").perFine());
		assertNull(guide.row("RUBY").mineFrom());
		// ruby never worth mining lol, leaving unchanged
		assertEquals(57_552_604.3, guide.perHour(guide.leaving()), 1);
	}
}
