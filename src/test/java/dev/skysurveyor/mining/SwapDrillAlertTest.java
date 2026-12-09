package dev.skysurveyor.mining;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.hud.AlertText;
import dev.skysurveyor.settings.TitleSettings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class SwapDrillAlertTest {
	@Test
	void firesOnceWhenColdGoesPast() {
		SwapDrillAlert alert = new SwapDrillAlert();
		assertNull(alert.onCold(-20, 50, true));
		assertNull(alert.onCold(-49, 50, true));
		assertEquals(50, alert.onCold(-50, 50, true));
		assertNull(alert.onCold(-51, 50, true));
		assertNull(alert.onCold(-80, 50, true));
	}

	@Test
	void againOnlyAfterBackUnder() {
		SwapDrillAlert alert = new SwapDrillAlert();
		assertEquals(55, alert.onCold(-55, 50, true));
		// campfire
		assertNull(alert.onCold(-30, 50, true));
		assertEquals(52, alert.onCold(-52, 50, true));
	}

	@Test
	void resetStartsOver() {
		SwapDrillAlert alert = new SwapDrillAlert();
		assertEquals(60, alert.onCold(-60, 50, true));
		alert.reset();
		assertEquals(60, alert.onCold(-60, 50, true));
	}

	@Test
	void offFiresNothing() {
		SwapDrillAlert alert = new SwapDrillAlert();
		assertNull(alert.onCold(-70, 50, false));
		// switched on while above: waits for the next crossing
		assertNull(alert.onCold(-71, 50, true));
		assertNull(alert.onCold(-10, 50, true));
		assertEquals(50, alert.onCold(-50, 50, true));
	}

	@Test
	void titleShowsColdPositive() {
		var text = TitleSettings.DEFAULTS.text(AlertText.SWAP_DRILL, "50");
		assertEquals("§bSwap drill", text.title());
		assertEquals("§750 Cold", text.lines().get(0));
	}
}
