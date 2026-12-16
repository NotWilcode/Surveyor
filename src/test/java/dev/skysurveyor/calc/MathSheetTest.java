package dev.skysurveyor.calc;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.calc.MathSheet.Sum;
import dev.skysurveyor.calc.YourNumbers.LayoutNum;
import dev.skysurveyor.calc.YourNumbers.Num;
import dev.skysurveyor.calc.YourNumbers.Source;
import dev.skysurveyor.data.ShaftNames;
import dev.skysurveyor.detection.Corpse;
import dev.skysurveyor.detection.Shaft.ColdStep;
import dev.skysurveyor.detection.ShaftId;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

// the sheet reads the guide: its results are the list's, each sum adds up from its own numbers
class MathSheetTest {
	private static final GameData DATA = GameData.defaults();
	private static final ShaftNames NAMES = ShaftNames.defaults();
	private static final MathSheet.Prices PRICES = new MathSheet.Prices("Flawless", "insta-sell");
	private static final Map<String, Double> KEYS = Map.of("Tungsten", 3_213_703.0, "Umber", 3_705_229.0);

	// nick's numbers + made up layouts: peridot 3 ways (1 calculated), topaz 1, crystals w/o a route
	static YourNumbers seeded() {
		YourNumbers base = ShaftModelTest.numbers(ShaftModelTest.nick(), "PERI");
		Map<String, LayoutNum> layouts = new LinkedHashMap<>();
		layouts.put("PERI_1", new LayoutNum(eff(0.64, Source.TRACKED), route(1479, Source.CALCULATED), 31, 31, 76));
		layouts.put("PERI_2", new LayoutNum(eff(0.61, Source.SET), route(1300, Source.TRACKED), 24, 24, 76));
		layouts.put("PERI_C", new LayoutNum(eff(0.58, Source.CALCULATED), route(0, Source.START), 21, 21, 76));
		layouts.put("CITR_1", new LayoutNum(eff(0.66, Source.CALCULATED), route(784, Source.CALCULATED), 1, 1, 3));
		layouts.put("CITR_2", new LayoutNum(eff(0.66, Source.CALCULATED), route(1038, Source.CALCULATED), 1, 1, 3, 0.66));
		layouts.put("CITR_C", new LayoutNum(eff(0.66, Source.CALCULATED), route(0, Source.START), 1, 1, 3));
		layouts.put("TOPA_1", new LayoutNum(eff(0.6, Source.CALCULATED), route(1937, Source.CALCULATED), 6, 6, 6));
		// 11 on jasper + 8 on bp7: 10,588 to 11,429, topaz 9 or 10
		return base.withLayouts(layouts).withSpeed(new YourNumbers.Speed(new Num((90_000 / 8.5 + 120_000 / 10.5) / 2, Source.CALCULATED, null, 7, "shafts"),
				90_000 / 8.5, 120_000 / 10.5)).withNum(NumberId.TICKS_3500, base.num(NumberId.TICKS_3500).withDetail(new YourNumbers.Open(9, 10)));
	}

	private static Num eff(double value, Source source) {
		return new Num(value, source, source == Source.SET ? 0.63 : null, 3, "shafts");
	}

	private static Num route(double value, Source source) {
		return new Num(value, source, null, source == Source.TRACKED ? 2 : 0, "shafts");
	}

	private static ShaftModel.Guide guide(YourNumbers n) {
		return ShaftModel.run(n, ShaftModelTest.PRICES, 3_250_000.0, KEYS, DATA);
	}

	@Test
	void resultsAreTheGuides() {
		YourNumbers n = seeded();
		ShaftModel.Guide g = guide(n);
		int sheets = 0;
		for (ShaftModel.Row row : g.rows()) {
			List<GameData.Layout> layouts = MathSheet.layouts(g, DATA, row.gem().code());
			for (int li = 0; li < Math.max(1, layouts.size()); li++) {
				for (int k = 0; k <= ShaftModel.MAX_LAPIS; k++) {
					MathSheet.Sheet sheet = MathSheet.build(g, n, DATA, NAMES, new MathSheet.Pick(row.gem().code(), li, k), PRICES);
					assertNotNull(sheet);
					String what = sheet.plain().lines().findFirst().orElse("");
					ShaftModel.Row lr = layouts.isEmpty() ? row : g.layouts().get(layouts.get(li).id());
					ShaftModel.Shaft shaft = lr.lapis().get(k);
					// 1 shaft gain = the cell
					Sum gain = last(sheet, "gain", layouts.size() > 1 ? "Row" : "Shaft gain");
					assertEquals(row.lapis().get(k).gain(), gain.value(), 1e-6, what);
					// 6 leaving
					assertEquals(g.leaving(), last(sheet, "leave", "Leaving is worth").value(), 1e-9, what);
					// 5 coins
					assertEquals(shaft.coins(), last(sheet, "coins", "Coins").value(), 1e-6, what);
					// 8 campfire
					assertEquals(shaft.campfire(), last(sheet, "campfire", "Campfire gain").value(), 1e-6, what);
					// 9 keys
					for (String type : KEYS.keySet()) {
						assertEquals(g.keyGain(lr, k, type), last(sheet, "key", type + " key").value(), 1e-6, what);
					}
					// every line adds up from its own numbers
					for (MathSheet.Section section : sheet.sections()) {
						for (MathSheet.Line line : section.lines()) {
							if (!(line instanceof Sum sum) || sum.check() == null) continue;
							double again = sum.check().applyAsDouble(sum.inputs());
							assertEquals(sum.value(), again, Math.max(1e-3, 1e-6 * Math.abs(sum.value())), what + " " + section.title() + " " + sum.name().text());
						}
					}
					String plain = sheet.plain();
					assertFalse(plain.contains("§"), what);
					assertFalse(plain.contains(" · "), what);
					sheets++;
				}
			}
		}
		assertEquals(5 * (12 + 2 + 2), sheets);
	}

	// cole on, gems per block scaled from no fiesta
	@Test
	void fiestaScaledGemsPerBlock() {
		YourNumbers plain = seeded();
		double donor = plain.get(NumberId.GEMS_PER_BLOCK);
		double cole = donor * DATA.value("fiesta_fortune");
		Map<NumberId, Num> nums = new EnumMap<>(plain.numbers());
		nums.put(NumberId.GEMS_PER_BLOCK, new Num(cole, Source.CALCULATED, null, 7, "shafts"));
		Map<Fiesta.State, YourNumbers.StateNum> states = new EnumMap<>(Fiesta.State.class);
		states.put(Fiesta.State.NONE, new YourNumbers.StateNum(new Num(donor, Source.TRACKED, donor, 7, "shafts"), null, false));
		states.put(Fiesta.State.COLE, new YourNumbers.StateNum(nums.get(NumberId.GEMS_PER_BLOCK), Fiesta.State.NONE, false));
		YourNumbers n = new YourNumbers(nums, plain.spawnGem(), new YourNumbers.PerState(Fiesta.State.COLE, Map.of(NumberId.GEMS_PER_BLOCK, states)),
				plain.layouts(), plain.speed());
		ShaftModel.Guide g = guide(n);
		MathSheet.Sheet sheet = MathSheet.build(g, n, DATA, NAMES, new MathSheet.Pick("JASP", 0, 2), PRICES);
		Sum gpb = last(sheet, "coins", "Gems per block");
		assertEquals(cole, gpb.value(), 1e-9);
		assertEquals(cole, gpb.check().applyAsDouble(gpb.inputs()), 1e-9);
		assertTrue(sheet.plain().startsWith("Surveyor calculator: Jasper"));
		assertTrue(sheet.plain().contains(", Cole"));
	}

	// the walk the sheet shows is the one the guide took
	@Test
	void walkPeaksAtLeaving() {
		ShaftModel.Guide g = guide(seeded());
		double best = g.walk().stream().mapToDouble(ShaftModel.Step::loop).max().orElseThrow();
		assertEquals(g.leaving(), Math.max(best, 0), 1e-9);
		for (int i = 1; i < g.walk().size(); i++) assertTrue(g.walk().get(i - 1).rate() >= g.walk().get(i).rate());
	}

	// example moment: cold at the usual pace, so it freezes at freeze after
	@Test
	void exampleMomentFreezesOnTime() {
		YourNumbers n = seeded();
		ShaftModel.Guide g = guide(n);
		double freeze = n.get(NumberId.FREEZE);
		MathSheet.Sheet sheet = MathSheet.build(g, n, DATA, NAMES, new MathSheet.Pick("PERI", 1, 2), PRICES, null, null, null);
		assertEquals(freeze, last(sheet, "live", "Freeze at").value(), 1.5);
		ShaftId id = new ShaftId("PERI_2", "PERI", "2");
		List<Corpse> corpses = List.of(new Corpse("Lapis", true), new Corpse("Lapis", true));
		assertEquals(Verdict.of(g, n, id, corpses).gain(), last(sheet, "live", "Shaft gain").value(), 1e-9);
		assertEquals(Verdict.campfire(g, n, id, corpses, 0), last(sheet, "live", "1st campfire").value(), 1e-9);
		assertEquals(Verdict.campfire(g, n, id, corpses, 1), last(sheet, "live", "2nd campfire").value(), 1e-9);
		double left = Verdict.left(g, n, id, 360_000, 0);
		assertEquals(left, last(sheet, "live", "Mining left").value(), 1e-12);
		assertEquals(Verdict.key(g, n, id, corpses, "Tungsten", left), last(sheet, "live", "Tungsten key").value(), 1e-9);
	}

	@Test
	void aSkipShowsLootMinusKey() {
		YourNumbers n = seeded();
		ShaftModel.Guide g = guide(n);
		ShaftId id = new ShaftId("RUBY_C", "RUBY", "C");
		List<Corpse> corpses = List.of(new Corpse("Umber", false), new Corpse("Tungsten", false));
		assertEquals(Verdict.State.SKIP, Verdict.of(g, n, id, corpses).state());
		MathSheet.Moment moment = new MathSheet.Moment(id, corpses, 5_000, List.of(new ColdStep(2_000, 0)), 0, List.of("Tungsten"), false);
		MathSheet.Sheet sheet = MathSheet.build(g, n, DATA, NAMES, new MathSheet.Pick("RUBY", 2, 0), PRICES, moment, 4.0, new MathSheet.Scope("Last 5 sessions", 5));
		Sum key = last(sheet, "live", "Tungsten key");
		assertEquals(g.keyGainSkipped("Tungsten"), key.value(), 1e-9);
		assertEquals(key.value(), key.check().applyAsDouble(key.inputs()), 1e-9);
	}

	// a real shaft: uneven steps, a mob hit, a campfire placed
	@Test
	void liveMomentIsTheHuds() {
		YourNumbers n = seeded();
		ShaftModel.Guide g = guide(n);
		double prior = ColdModel.exposure(n.get(NumberId.FREEZE)) / ColdModel.FREEZE_COLD;
		List<ColdStep> steps = new ArrayList<>();
		steps.add(new ColdStep(2_000, 0));
		long at = 2_000;
		for (int cold = 1; cold <= 30; cold++) {
			at += cold == 12 ? 1_000 : 9_000 + (cold % 3) * 1_500;
			steps.add(new ColdStep(at, -(cold == 12 ? cold + 2 : cold > 12 ? cold + 2 : cold)));
		}
		ShaftId id = new ShaftId("CITR_2", "CITR", "2");
		List<Corpse> corpses = List.of(new Corpse("Lapis", true), new Corpse("Tungsten", false), new Corpse("Umber", true));
		long inside = at + 4_000;
		MathSheet.Moment moment = new MathSheet.Moment(id, corpses, inside, steps, 1, List.of("Tungsten"), true);
		MathSheet.Sheet sheet = MathSheet.build(g, n, DATA, NAMES, new MathSheet.Pick("CITR", 1, 1), PRICES, moment, prior,
				new MathSheet.Scope("Last 5 sessions", 5));
		Long freezeAt = FreezeClock.freezeAt(steps, prior);
		assertEquals(freezeAt / 1000.0, last(sheet, "live", "Freeze at").value(), 1e-9);
		assertEquals(Math.max(0, freezeAt - inside) / 1000.0, last(sheet, "live", "Freeze in").value(), 1e-9);
		assertEquals(Verdict.campfire(g, n, id, corpses, 1), last(sheet, "live", "2nd campfire").value(), 1e-9);
		assertEquals(Verdict.campfire(g, n, id, corpses, 2), last(sheet, "live", "3rd campfire").value(), 1e-9);
		double left = Verdict.left(g, n, id, inside, 1);
		assertEquals(left, last(sheet, "live", "Mining left").value(), 1e-12);
		assertEquals(Verdict.key(g, n, id, corpses, "Tungsten", left), last(sheet, "live", "Tungsten key").value(), 1e-9);
		assertTrue(sheet.section("live").lines().stream().noneMatch(l -> l instanceof Sum sum && sum.name().text().equals("Umber key")));
		for (MathSheet.Line line : sheet.section("live").lines()) {
			if (line instanceof Sum sum && sum.check() != null) // freeze clock rounds to ms
			assertEquals(sum.value(), sum.check().applyAsDouble(sum.inputs()), 1e-3, sum.name().text());
		}
		// only in a shaft again for a later moment = a full build at it
		MathSheet.Scope scope = new MathSheet.Scope("Last 5 sessions", 5);
		MathSheet.Moment later = new MathSheet.Moment(id, corpses, inside + 7_000, steps, 2, List.of("Tungsten"), true);
		MathSheet.Sheet full = MathSheet.build(g, n, DATA, NAMES, new MathSheet.Pick("CITR", 1, 1), PRICES, later, prior, scope);
		MathSheet.Sheet swapped = MathSheet.withLive(sheet, g, n, DATA, NAMES, PRICES, later, prior, scope);
		assertNotEquals(sheet.plain(), full.plain());
		assertEquals(full.plain(), swapped.plain());
		assertEquals(full.sections().stream().map(x -> x.id() + x.number() + x.result().text()).toList(),
				swapped.sections().stream().map(x -> x.id() + x.number() + x.result().text()).toList());
		// your numbers: every number once, its own value
		for (NumberId num : NumberId.values()) {
			Sum line = sheet.section("yours").lines().stream().filter(l -> l instanceof Sum sum && sum.name().text().equals(num.displayName()))
					.map(l -> (Sum) l).findFirst().orElseThrow();
			assertEquals(n.get(num), line.value(), 0, num.name());
		}
		assertTrue(sheet.plain().contains("Layout Citrine 2"));
		assertTrue(sheet.plain().contains("Route's efficiency"));
	}

	private static Sum last(MathSheet.Sheet sheet, String section, String name) {
		Sum found = null;
		for (MathSheet.Line line : sheet.section(section).lines()) {
			if (line instanceof Sum sum && MathSheet.strip(sum.name().text()).equals(name)) found = sum;
		}
		assertNotNull(found, section + " has no " + name);
		return found;
	}
}
