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
			boolean alert = timer.alert(t);
			assertEquals(t == 98_000, alert, "alert at " + t);
		}
		assertEquals(new View(BOOST, Phase.READY, 7_600L), timer.view(105_000));
		// stopped mining: plain Ready, no 2nd alert when back
		assertEquals(new View(BOOST, Phase.READY, null), timer.view(111_000));
		timer.onHit(120_000);
		assertFalse(timer.alert(120_000));
		assertEquals(new View(BOOST, Phase.READY, 3_000L), timer.view(123_000));
	}

	@Test
	void alertWaitsForMining() {
		boost(0);
		timer.tick(97_400);
		assertFalse(timer.alert(100_000));
		timer.onHit(130_000);
		assertTrue(timer.alert(130_000));
	}

	@Test
	void noAlertBeforeAnyCooldown() {
		timer.onWidget(0, READY);
		timer.onHit(1_000);
		assertFalse(timer.alert(1_000));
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
