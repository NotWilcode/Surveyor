package dev.skysurveyor.deployable;

import java.util.List;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.deployable.DeployableAlert.Alert;
import dev.skysurveyor.deployable.DeployableAlert.Type;
import dev.skysurveyor.deployable.DeployableTimers.Shown;
import dev.skysurveyor.deployable.Deployables.Kind;
import dev.skysurveyor.settings.TitleSettings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DeployableAlertTest {
	private static final Kind WISP = Deployables.defaults().byName("Will-o'-wisp");
	private static final Shown OUT = new Shown(WISP, 100_000, true);

	private final DeployableAlert alert = new DeployableAlert();

	// gem hits every 250 ms from..to, a tick after each
	private Alert mine(long from, long to, boolean inShaft, boolean on, Kind carried, Shown shown) {
		return mine(from, to, inShaft, on, carried, shown, "green_stained_glass");
	}

	private Alert mine(long from, long to, boolean inShaft, boolean on, Kind carried, Shown shown, String block) {
		Alert first = null;
		for (long t = from; t <= to; t += 250) {
			alert.onHit(t, MinedBlocks.defaults().counts(block));
			Alert a = alert.tick(t, inShaft, on, carried, shown, null);
			if (a != null && first == null) first = a;
		}
		return first;
	}

	@Test
	void ranOutWhileMining() {
		assertNull(mine(0, 10_000, true, true, WISP, OUT));
		Alert ran = alert.tick(10_100, true, true, WISP, null, WISP);
		assertEquals(new Alert(Type.RAN_OUT, "Will-o'-wisp"), ran);
		assertTrue(ran.sound());
		assertNull(mine(10_250, 30_000, true, true, WISP, null), "no none after a ran out");
	}

	@Test
	void ranOutIdleThenNoneOnceMiningAgain() {
		assertNull(mine(0, 1_000, true, true, WISP, OUT));
		assertNull(alert.tick(20_000, true, true, WISP, null, WISP), "not mining");
		assertNull(mine(30_000, 32_750, true, true, WISP, null), "under 3 s");
		Alert none = mine(33_000, 33_000, true, true, WISP, null);
		assertEquals(new Alert(Type.NONE, "Will-o'-wisp"), none);
		assertFalse(none.sound());
	}

	@Test
	void noneOncePerShaft() {
		assertEquals(Type.NONE, mine(0, 5_000, true, true, WISP, null).type());
		assertNull(mine(5_250, 60_000, true, true, WISP, null));
		alert.onWorldChange();
		assertNull(mine(70_000, 80_000, false, true, WISP, null), "tunnels");
		alert.onWorldChange();
		assertEquals(Type.NONE, mine(90_000, 95_000, true, true, WISP, null).type(), "next shaft");
	}

	@Test
	void switchOffOrNoneCarried() {
		assertNull(mine(0, 10_000, true, false, WISP, null));
		assertNull(alert.tick(10_100, true, false, WISP, null, WISP));
		alert.onWorldChange();
		assertNull(mine(0, 10_000, true, true, null, null));
		assertNull(alert.tick(10_100, true, true, null, null, WISP));
	}

	// 12-06 JASP_1: one hit 3.4 s in, next 14 s later
	@Test
	void oneHitIsntThreeSeconds() {
		alert.onHit(3_400, true);
		for (long t = 3_400; t <= 8_000; t += 50) assertNull(alert.tick(t, true, true, WISP, null, null));
	}

	// nick 12-07: stone + wool on the way to the corpses isnt mining for this title
	@Test
	void stoneThenGemsTitleThreeSecondsAfterTheFirstGem() {
		assertNull(mine(0, 20_000, true, true, WISP, null, "stone"));
		assertNull(mine(20_250, 23_000, true, true, WISP, null, "light_gray_wool"), "wool neither");
		assertNull(mine(23_250, 26_000, true, true, WISP, null, "stone"));
		assertNull(mine(26_250, 29_000, true, true, WISP, null));
		assertEquals(Type.NONE, mine(29_250, 29_250, true, true, WISP, null).type(), "3 s after the 1st gem hit at 26.25");
	}

	@Test
	void gemPaneCounts() {
		assertEquals(Type.NONE, mine(0, 3_000, true, true, WISP, null, "black_stained_glass_pane").type());
	}

	@Test
	void stoneOnlyNever() {
		assertNull(mine(0, 120_000, true, true, WISP, null, "stone"));
		assertNull(mine(120_250, 240_000, true, true, WISP, null, "packed_ice"), "glacite neither");
	}

	// metal ids from nick 12-07, no break of them in his logs
	@Test
	void tungstenAndUmberCount() {
		for (String block : java.util.List.of("clay", "infested_cobblestone", "terracotta", "brown_terracotta", "smooth_red_sandstone")) {
			assertTrue(MinedBlocks.defaults().counts(block), block);
		}
		assertFalse(MinedBlocks.defaults().counts("red_terracotta"), "only those two terracottas");
		assertFalse(MinedBlocks.defaults().counts(null));
		assertTrue(MinedBlocks.defaults().counts("lime_stained_glass"));
	}

	@Test
	void metalMiningGivesTheTitle() {
		assertEquals(Type.NONE, mine(0, 3_000, true, true, WISP, null, "clay").type());
	}

	@Test
	void ranOutStillAnyMining() {
		assertNull(mine(0, 2_000, true, true, WISP, OUT, "stone"));
		assertEquals(Type.RAN_OUT, alert.tick(2_100, true, true, WISP, null, WISP).type());
	}

	@Test
	void placedInTimeNoTitle() {
		assertNull(mine(0, 2_500, true, true, WISP, null));
		assertNull(mine(2_750, 20_000, true, true, WISP, OUT));
	}

	@Test
	void texts() {
		assertEquals("§cWill-o'-wisp ran out", DeployableAlert.text(new Alert(Type.RAN_OUT, "Will-o'-wisp"), TitleSettings.DEFAULTS).title());
		assertEquals(List.of(), DeployableAlert.text(new Alert(Type.RAN_OUT, "Will-o'-wisp"), TitleSettings.DEFAULTS).lines());
		assertEquals("§cNo Glacite Lantern", DeployableAlert.text(new Alert(Type.NONE, "Glacite Lantern"), TitleSettings.DEFAULTS).title());
	}
}
