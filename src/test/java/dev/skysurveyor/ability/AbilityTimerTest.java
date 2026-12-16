package dev.skysurveyor.ability;

import java.util.List;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.ability.AbilityText.Available;
import dev.skysurveyor.ability.AbilityText.Expired;
import dev.skysurveyor.ability.AbilityText.OnCooldown;
import dev.skysurveyor.ability.AbilityText.Used;
import dev.skysurveyor.ability.AbilityText.Widget;
import dev.skysurveyor.ability.AbilityTimer.Phase;
import dev.skysurveyor.ability.AbilityTimer.View;
import dev.skysurveyor.detection.TextPatterns;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

// lines from logs 11-21 to 12-04. cycle: rec 11-21 20:37 at 171 s, widget 96 at +0.9 s, chat at +98.1 s (late)
class AbilityTimerTest {
	private static final String BOOST = "Mining Speed Boost";
	private static final Widget READY = new Widget(BOOST, -1);
	private final AbilityText text = new AbilityText(TextPatterns.defaults());
	private final AbilityTimer timer = new AbilityTimer();

	@Test
	void readsTheGameText() {
		assertEquals(new Used(BOOST), text.chat("§aYou used your §6Mining Speed Boost §aPickaxe Ability!"));
		assertEquals(new Used("Pickobulus"), text.chat("§aYou used your §6Pickobulus §aPickaxe Ability!"));
		assertEquals(new Expired(BOOST), text.chat("§cYour Mining Speed Boost has expired!"));
		assertEquals(new OnCooldown(56), text.chat("§cYour Pickaxe ability is on cooldown for 56s."));
		assertEquals(new Available(BOOST), text.chat("§6Mining Speed Boost §ais now available!"));
		assertNull(text.chat("§cThis ability is on cooldown for 1s."));
		assertNull(text.chat("§7Your §aPickobulus §7destroyed §e30 §7blocks!"));

		List<String> tab = List.of("§r §fMining Speed Boost: §aAvailable", "", "§9§lPickaxe Ability:", "§r §fMining Speed Boost: §c94s",
				"", "§9§lCommissions:");
		assertEquals(3, text.widgetLine(tab));
		assertEquals(new Widget(BOOST, 94), text.widget(tab));
		assertEquals(READY, text.widget("§r §fMining Speed Boost: §aAvailable"));
		assertEquals(new Widget("Pickobulus", 0), text.widget("§r §fPickobulus: §c0s"));
		assertEquals(Widget.NONE, text.widget("§r §cNone selected!"));
		assertNull(text.widget("§r §fUmber Collector: §aDONE"));
		assertNull(text.widget(List.of("§9§lCommissions:", "§r §fUmber Collector: §aDONE")));
	}

	@Test
	void widgetSetsTheMiddleOfItsSecond() {
		boost(0);
		assertEquals(new View(BOOST, Phase.COOLDOWN, 47_400L), timer.view(50_000));
		timer.tick(97_399);
		assertEquals(Phase.COOLDOWN, timer.view(97_399).phase());
		timer.tick(97_400);
		assertEquals(Phase.READY, timer.view(97_400).phase());
	}

	// BoostHold's holding only turns ready into hold
	@Test
	void holdingTurnsReadyIntoHold() {
		boost(0);
		assertEquals(Phase.COOLDOWN, timer.view(50_000, true).phase());
		timer.tick(97_400);
		assertEquals(Phase.READY, timer.view(97_400, false).phase());
		assertEquals(new View(BOOST, Phase.HOLD, null), timer.view(97_400, true));
		assertNull(new AbilityTimer().view(0, true));
	}

	@Test
	void lateChatDoesntMoveIt() {
		boost(0);
		timer.tick(97_400);
		timer.onAvailable(98_140, BOOST);
		assertEquals(Phase.READY, timer.view(98_140).phase());
		assertEquals(-1, timer.readyAt());
	}

	@Test
	void lastCyclesLateChatIgnored() {
		boost(0);
		timer.tick(97_400);
		timer.onUse(98_000, BOOST, false);
		timer.onAvailable(98_500, BOOST);
		assertEquals(Phase.ACTIVE, timer.view(98_500).phase());
		assertEquals(195_400, timer.readyAt());
	}

	// made up name, no widget + no use yet
	@Test
	void otherAvailableLinesArentTheAbility() {
		timer.onAvailable(1_000, "Some Other Thing");
		assertNull(timer.view(1_000));
	}

	@Test
	void shaftResetEndsItEarly() {
		boost(0);
		timer.onAvailable(30_000, BOOST);
		assertEquals(Phase.READY, timer.view(30_000).phase());
		// early end isnt a length, next use waits for the widget
		timer.onUse(40_000, BOOST, false);
		assertEquals(new View(BOOST, Phase.ACTIVE, 20_000L), timer.view(40_100));
		timer.onExpired(60_000, BOOST);
		assertEquals(new View(BOOST, Phase.COOLDOWN, null), timer.view(60_000));
	}

	// player log 12-10 20:00 at 6,214.73 s: used, shaft reset, used again, the old msg 34.6 s after the 1st use
	@Test
	void oldMessageAfterAResetIsIgnored() {
		String pick = "Pickobulus";
		timer.onWidget(-1_000, new Widget(pick, -1));
		timer.onUse(0, pick, false);
		timer.onWidget(1_000, new Widget(pick, 33));
		timer.onWorldChange(2_790);
		timer.onAvailable(2_980, pick);
		assertEquals(Phase.READY, timer.view(2_980).phase());
		timer.onWorldChange(10_830);
		timer.onUse(20_250, pick, false);
		timer.onWidget(23_170, new Widget(pick, 31));
		timer.onWidget(32_320, new Widget(pick, 21));
		timer.onAvailable(34_580, pick);
		assertEquals(Phase.COOLDOWN, timer.view(34_580).phase());
		assertFalse(timer.alert(34_580, true));
		// the real one still counts
		timer.tick(54_000);
		timer.onAvailable(54_710, pick);
		assertEquals(Phase.READY, timer.view(54_710).phase());
		assertTrue(timer.alert(54_710, true));
	}

	// player log 12-15 15:19 at 796.2 s: widget only in shafts, msg 42.4 s after the use
	@Test
	void lengthFromChatWithoutAWidget() {
		String pick = "Pickobulus";
		timer.onUse(0, pick, false);
		assertEquals(-1, timer.readyAt());
		timer.onAvailable(42_366, pick);
		timer.tick(43_400);
		timer.onUse(145_800, pick, false);
		assertEquals(145_800 + 42_366, timer.readyAt());
		// longer now (no sky mall), the timer ran out first
		timer.tick(188_200);
		timer.onAvailable(198_800, pick);
		timer.tick(199_900);
		timer.onUse(300_000, pick, false);
		assertEquals(353_000, timer.readyAt());
	}

	// same log at 2,296.64 s: the reset msg came 16 ms before the world change
	@Test
	void shaftResetIsNoLength() {
		String pick = "Pickobulus";
		timer.onUse(0, pick, false);
		timer.onAvailable(15_000, pick);
		timer.onWorldChange(15_382);
		timer.tick(17_000);
		timer.onUse(30_000, pick, false);
		assertEquals(-1, timer.readyAt());
		// and the old msg teaches nothing
		timer.onAvailable(42_400, pick);
		timer.tick(44_000);
		timer.onUse(80_000, pick, false);
		assertEquals(-1, timer.readyAt());
	}

	@Test
	void learnedLengthBridgesTheFirstUpdate() {
		boost(0);
		timer.tick(97_400);
		timer.onUse(200_000, BOOST, false);
		timer.onExpired(220_100, BOOST);
		assertEquals(new View(BOOST, Phase.COOLDOWN, 77_300L), timer.view(220_100));
		// mayhem: shafts learn their own
		timer.tick(297_400);
		timer.onUse(400_000, BOOST, true);
		timer.onExpired(420_100, BOOST);
		assertEquals(new View(BOOST, Phase.COOLDOWN, null), timer.view(420_100));
	}

	@Test
	void skyMallReadingStartsOver() {
		boost(0);
		timer.tick(97_400);
		timer.onUse(200_000, BOOST, false);
		timer.onWidget(200_900, new Widget(BOOST, 76));
		assertEquals(277_400, timer.readyAt());
	}

	@Test
	void cooldownMessageWithoutWidget() {
		timer.onUse(0, BOOST, false);
		timer.onCooldown(41_000, 56);
		assertEquals(96_500, timer.readyAt());
		timer.onCooldown(41_700, 55);
		assertEquals(96_350, timer.readyAt());
	}

	@Test
	void staleAvailableRightAfterAUse() {
		timer.onWidget(-1_000, new Widget(BOOST, 0));
		timer.onUse(0, BOOST, false);
		timer.onWidget(300, READY);
		assertEquals(Phase.ACTIVE, timer.view(300).phase());
		timer.onExpired(20_000, BOOST);
		assertEquals(new View(BOOST, Phase.COOLDOWN, null), timer.view(20_000));
		// a switch only renames it
		timer.onWidget(21_000, new Widget("Pickobulus", -1));
		assertEquals(new View("Pickobulus", Phase.COOLDOWN, null), timer.view(21_000));
	}

	@Test
	void joinedMidCooldown() {
		timer.onWidget(10_000, new Widget(BOOST, 50));
		assertEquals(59_000, timer.readyAt());
		timer.onWidget(12_000, new Widget(BOOST, 47));
		assertEquals(59_500, timer.readyAt());
	}

	@Test
	void switchKeepsTheTime() {
		boost(0);
		timer.onWidget(20_000, new Widget("Pickobulus", 90));
		assertEquals(new View("Pickobulus", Phase.COOLDOWN, 77_400L), timer.view(20_000));
	}

	@Test
	void readyCountsUpWhileMining() {
		boost(0);
		for (long t = 90_000; t <= 105_000; t += 1_000) {
			timer.onHit(t);
			timer.tick(t);
			boolean alert = timer.alert(t, true);
			assertEquals(t == 98_000, alert, "alert at " + t);
		}
		assertEquals(new View(BOOST, Phase.READY, 7_600L), timer.view(105_000));
		// stopped mining: plain Ready, no 2nd alert when back
		assertEquals(new View(BOOST, Phase.READY, null), timer.view(111_000));
		timer.onHit(120_000);
		assertFalse(timer.alert(120_000, true));
		assertEquals(new View(BOOST, Phase.READY, 3_000L), timer.view(123_000));
	}

	// walking, looting or waiting at a vein: no hit for a while, still alerts at ready
	@Test
	void alertAtReadyInTheMines() {
		boost(0);
		timer.onHit(60_000);
		timer.tick(97_300);
		assertFalse(timer.alert(97_300, true));
		timer.tick(97_400);
		assertTrue(timer.alert(97_400, true));
	}

	@Test
	void alertWaitsOutsideTheMines() {
		boost(0);
		timer.tick(97_400);
		assertFalse(timer.alert(100_000, false));
		timer.onHit(130_000);
		assertTrue(timer.alert(130_000, false));
	}

	@Test
	void noAlertBeforeAnyCooldown() {
		timer.onWidget(0, READY);
		timer.onHit(1_000);
		assertFalse(timer.alert(1_000, true));
		assertEquals(new View(BOOST, Phase.READY, null), timer.view(1_000));
		assertNull(new AbilityTimer().view(0));
	}

	@Test
	void activeLengthLearnedFromExpired() {
		boost(0);
		timer.tick(97_400);
		timer.onUse(200_000, BOOST, false);
		assertEquals(new View(BOOST, Phase.ACTIVE, 15_100L), timer.view(205_000));
		timer.onUse(400_000, "Pickobulus", false);
		assertEquals(Phase.COOLDOWN, timer.view(400_100).phase());
	}

	// 12-08 log: world change, reset msg +1.9 s, ShaftEntered +3.2 s
	@Test
	void shaftResetAlertDroppedOnEntry() {
		boost(0);
		timer.onHit(30_000);
		timer.onWorldChange(30_800);
		timer.onAvailable(32_700, BOOST);
		assertEquals(Phase.READY, timer.view(32_700).phase());
		assertFalse(timer.alert(32_700, true));
		assertTrue(timer.onShaftEntered(34_100));
		timer.onHit(34_500);
		assertFalse(timer.alert(40_000, true));
		assertEquals(Phase.READY, timer.view(40_000).phase());
	}

	// 16 of 118 entries: reset msg up to 38 ms before the world change
	@Test
	void resetJustBeforeTheWorldChange() {
		boost(0);
		timer.onHit(30_000);
		timer.onAvailable(32_000, BOOST);
		assertFalse(timer.alert(32_000, true));
		timer.onWorldChange(32_013);
		assertFalse(timer.alert(32_050, true));
		assertEquals(Phase.READY, timer.view(32_050).phase());
		assertTrue(timer.onShaftEntered(34_200));
		assertFalse(timer.alert(40_000, true));
	}

	@Test
	void noShaftEntryAlertsLate() {
		boost(0);
		timer.onWorldChange(30_000);
		timer.onAvailable(31_000, BOOST);
		timer.onHit(31_000);
		assertEquals(Phase.READY, timer.view(31_000).phase());
		assertFalse(timer.alert(34_900, true));
		assertTrue(timer.alert(35_000, true));
		assertFalse(timer.onShaftEntered(36_000));
	}

	// late entry, alert already out
	@Test
	void entryAfterTheHoldDropsNothing() {
		boost(0);
		timer.onWorldChange(30_000);
		timer.onAvailable(30_500, BOOST);
		timer.onHit(34_500);
		assertTrue(timer.alert(34_500, true));
		assertFalse(timer.onShaftEntered(35_000));
	}

	@Test
	void midMiningReadyAlertsAtOnce() {
		boost(0);
		timer.onWorldChange(10_000);
		timer.onHit(97_400);
		timer.tick(97_400);
		assertEquals(Phase.READY, timer.view(97_400).phase());
		assertTrue(timer.alert(97_400, true));
		// its chat 0.5 s later changes nothing
		timer.onAvailable(97_900, BOOST);
		assertFalse(timer.onShaftEntered(98_000));
	}

	// 12-08 log: chat ends it 0.2 s early, alerts at once
	@Test
	void chatReadyNearTheTimerAlertsAtOnce() {
		boost(0);
		timer.onHit(97_000);
		timer.onAvailable(97_200, BOOST);
		assertEquals(Phase.READY, timer.view(97_200).phase());
		assertTrue(timer.alert(97_200, true));
	}

	// 12-09 log: chat 0.4 s before the timer, alerted 0.2 s late
	@Test
	void chatInsideTheWindowAlertsAtOnce() {
		boost(0);
		timer.onAvailable(97_000, BOOST);
		assertEquals(Phase.READY, timer.view(97_000).phase());
		assertTrue(timer.alert(97_000, true));
	}

	// reset w/o a warp yet waits a moment for one
	@Test
	void earlyResetWaitsForTheWarp() {
		boost(0);
		timer.onHit(50_000);
		timer.onAvailable(50_000, BOOST);
		assertFalse(timer.alert(50_200, true));
		assertTrue(timer.alert(50_250, true));
	}

	// a boost at `at` like the 11-21 one: widget 96 at +0.9 s, then every 3 s, expired at +20.1 s
	private void boost(long at) {
		timer.onWidget(at - 500, READY);
		timer.onUse(at, BOOST, false);
		timer.onWidget(at + 900, new Widget(BOOST, 96));
		timer.onWidget(at + 3_900, new Widget(BOOST, 93));
		timer.onWidget(at + 6_900, new Widget(BOOST, 90));
		timer.onExpired(at + 20_100, BOOST);
	}
}
