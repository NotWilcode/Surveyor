package dev.skysurveyor.mining;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.detection.TabListParser.Pity;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PityStallTest {
	private static void mine(PityStall stall, long from, int blocks, String block) {
		for (int i = 0; i < blocks; i++) stall.onBreak(from + i * 500L, block);
	}

	@Test
	void stuckPityAlertsOnce() {
		PityStall stall = new PityStall();
		stall.onPity(0, new Pity(1_097, 2_000));
		mine(stall, 0, 29, "green_stained_glass");
		assertFalse(stall.alert(20_000));
		stall.onBreak(20_000, "green_stained_glass_pane");
		assertTrue(stall.alert(20_000));
		mine(stall, 20_000, 40, "packed_ice");
		assertFalse(stall.alert(60_000));
	}

	@Test
	void risingPityNeverAlerts() {
		PityStall stall = new PityStall();
		for (int i = 0; i < 20; i++) {
			stall.onPity(i * 5_000L, new Pity(100 + i * 70, 2_000));
			mine(stall, i * 5_000L, 8, "black_stained_glass");
			assertFalse(stall.alert(i * 5_000L + 4_999));
		}
	}

	@Test
	void needsTimeToo() {
		PityStall stall = new PityStall();
		stall.onPity(0, new Pity(500, 2_000));
		mine(stall, 0, 40, "lime_stained_glass");
		assertFalse(stall.alert(14_000));
		assertTrue(stall.alert(15_000));
	}

	@Test
	void hardStoneDoesntCount() {
		PityStall stall = new PityStall();
		stall.onPity(0, new Pity(500, 2_000));
		mine(stall, 0, 100, "stone");
		mine(stall, 50_000, 100, "cobblestone");
		assertFalse(stall.alert(120_000));
	}

	@Test
	void openPortalAndMaxAreFine() {
		PityStall stall = new PityStall();
		stall.onPity(0, new Pity(1_900, 2_000));
		stall.onPortal(1_000);
		stall.onPity(2_000, new Pity(0, 2_000));
		mine(stall, 2_000, 60, "green_stained_glass");
		assertFalse(stall.alert(40_000));
		// portal gone, still stuck
		mine(stall, 46_000, 30, "green_stained_glass");
		assertTrue(stall.alert(62_000));

		PityStall full = new PityStall();
		full.onPity(0, new Pity(2_000, 2_000));
		mine(full, 0, 60, "green_stained_glass");
		assertFalse(full.alert(60_000));
	}

	@Test
	void noWidgetOrNewLobbyStartsOver() {
		PityStall stall = new PityStall();
		mine(stall, 0, 60, "green_stained_glass");
		assertFalse(stall.alert(60_000));
		stall.onPity(60_000, new Pity(800, 2_000));
		mine(stall, 60_000, 29, "green_stained_glass");
		stall.onWorldChange();
		stall.onPity(80_000, new Pity(800, 2_000));
		mine(stall, 80_000, 29, "green_stained_glass");
		assertFalse(stall.alert(100_000));
	}
}
