package dev.skysurveyor.calc;

import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LayoutsTest {
	private static final GameData DATA = GameData.defaults();

	// the eff% sheets Efficiency column at its defaults (12-01): maxed ticks, 21.2% boost, 4 in boost, 0.875 / 0.985
	private static final Map<String, Double> SHEET = new LinkedHashMap<>();

	static {
		SHEET.put("TOPA_1", 0.7104989477158098);
		SHEET.put("JADE_1", 0.6969230809561225);
		SHEET.put("JASP_1", 0.6860285694197492);
		SHEET.put("ONYX_2", 0.6839848266603161);
		SHEET.put("PERI_2", 0.6827046779453638);
		SHEET.put("AQUA_1", 0.6784655883302538);
		SHEET.put("PERI_1", 0.6765902805852732);
		SHEET.put("SAPP_1", 0.6751336591804318);
		SHEET.put("CITR_2", 0.671239463385823);
		SHEET.put("CITR_1", 0.6709102810928708);
		SHEET.put("JASP_C", 0.6708402725514071);
		SHEET.put("ONYX_C", 0.6708402725514071);
		SHEET.put("PERI_C", 0.6708402725514071);
		SHEET.put("CITR_C", 0.6708402725514071);
		SHEET.put("AQUA_C", 0.6708402725514071);
		SHEET.put("ONYX_1", 0.6687741097123786);
		SHEET.put("OPAL_1", 0.6671153432192777);
		SHEET.put("RUBY_1", 0.6667431381418912);
		SHEET.put("AQUA_2", 0.6636629944162432);
		SHEET.put("AMBE_1", 0.6620892523397467);
		SHEET.put("OPAL_C", 0.6432768036343065);
		SHEET.put("RUBY_2", 0.640020579939761);
		SHEET.put("RUBY_C", 0.6276156379675978);
		SHEET.put("AMET_1", 0.6217345770513044);
	}

	static YourNumbers sheetPlayer() {
		Map<NumberId, Double> v = ShaftModelTest.nick();
		v.put(NumberId.BOOST, 0.212);
		v.put(NumberId.STEP_CLOSE, DATA.start("step_close"));
		v.put(NumberId.STEP_MOVES, DATA.start("step_moves"));
		return ShaftModelTest.numbers(v, "JASP");
	}

	@Test
	void presetsMatchTheSheet() {
		YourNumbers n = sheetPlayer();
		assertEquals(24, SHEET.size());
		SHEET.forEach((id, sheet) -> assertEquals(sheet, Layouts.preset(n, DATA.layout(id), DATA), 1e-12, id));
	}

	@Test
	void stepCostsAndTicksMoveThePreset() {
		YourNumbers n = sheetPlayer();
		Map<NumberId, Double> v = ShaftModelTest.nick();
		v.put(NumberId.BOOST, 0.212);
		v.put(NumberId.STEP_CLOSE, 0.5);
		v.put(NumberId.STEP_MOVES, 0.5);
		YourNumbers fast = ShaftModelTest.numbers(v, "JASP");
		GameData.Layout topaz = DATA.layout("TOPA_1");
		assertEquals(true, Layouts.preset(fast, topaz, DATA) > Layouts.preset(n, topaz, DATA));
		// slower ticks = a lost tick weighs less
		v.put(NumberId.TICKS_3500, 12.0);
		assertEquals(true, Layouts.preset(ShaftModelTest.numbers(v, "JASP"), topaz, DATA) > Layouts.preset(fast, topaz, DATA));
	}

	@Test
	void ownShaftsMixInTillFive() {
		assertEquals(0.2 * 0.6 + 0.8 * 0.7, Layouts.blend(0.6, 1, 0.7), 1e-12);
		assertEquals(0.6 * 0.6 + 0.4 * 0.7, Layouts.blend(0.6, 3, 0.7), 1e-12);
		assertEquals(0.6, Layouts.blend(0.6, 5, 0.7), 1e-12);
		assertEquals(0.6, Layouts.blend(0.6, 9, 0.7), 1e-12);
	}

	@Test
	void meanCountsTheCrystalOnce() {
		YourNumbers n = sheetPlayer();
		double sum = 0;
		int routes = 0;
		for (String id : SHEET.keySet()) {
			if (id.endsWith("_C") && !id.equals("JASP_C")) continue;
			sum += SHEET.get(id);
			routes++;
		}
		assertEquals(18, routes);
		assertEquals(sum / routes, Layouts.presetMean(n, DATA), 1e-12);
	}
}
