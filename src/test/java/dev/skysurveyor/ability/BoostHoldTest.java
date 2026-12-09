package dev.skysurveyor.ability;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.ability.AbilityText.Widget;
import dev.skysurveyor.ability.BoostHold.Step;
import dev.skysurveyor.settings.TitleSettings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// cycle from AbilityTimerTest (rec 11-21 20:37), used in a shaft: ready 97.4 s after the use
class BoostHoldTest {
	private static final String BOOST = "Mining Speed Boost";
	private static final Widget READY = new Widget(BOOST, -1);
	private final AbilityTimer timer = new AbilityTimer();
	private final BoostHold hold = new BoostHold();

	@Test
	void noHoldBeforeACooldownIsSeenInAShaft() {
		timer.onWidget(0, READY);
		timer.onHit(1_000);
		assertEquals(new Step(false, false, false), hold.tick(1_000, 30_000L, timer, true, true));
	}

	@Test
	void readyInAHoldTitlesOnceAndKeepsTheReadySoundBack() {
		cycle(0);
		timer.onHit(100_000);
		assertEquals(97_400L, timer.shaftLength(BOOST));
		assertEquals(new Step(true, true, false), hold.tick(100_000, 90_000L, timer, true, true));
		assertEquals(new Step(true, false, false), hold.tick(100_050, 89_950L, timer, true, true));
	}

	@Test
	void aCampfireEndsItTheReadySoundComesAndTheNextHoldTitlesAgain() {
		cycle(0);
		timer.onHit(100_000);
		hold.tick(100_000, 90_000L, timer, true, true);
		assertEquals(new Step(false, false, true), hold.tick(101_000, 200_000L, timer, true, true));
		assertEquals(new Step(true, true, false), hold.tick(190_000, 95_000L, timer, true, true));
	}

	@Test
	void onCooldownPastTheFreezeNothing() {
		cycle(0);
		use(110_000);
		timer.onHit(150_000);
		assertEquals(new Step(false, false, false), hold.tick(150_000, 60_000L, timer, true, true));
		assertEquals(new Step(false, false, false), hold.tick(206_000, 0L, timer, true, true));
	}

	@Test
	void readyDuringAHoldTitles() {
		cycle(0);
		use(110_000);
		timer.onHit(200_000);
		assertEquals(new Step(false, false, false), hold.tick(200_000, 95_000L, timer, true, true));
		timer.tick(207_400);
		assertEquals(new Step(true, true, false), hold.tick(207_400, 87_600L, timer, true, true));
	}

	@Test
	void offOrNoFreezeInSaysReady() {
		cycle(0);
		timer.onHit(100_000);
		assertEquals(new Step(false, false, true), hold.tick(100_000, 90_000L, timer, false, true));
		BoostHold other = new BoostHold();
		AbilityTimer fresh = new AbilityTimer();
		assertEquals(new Step(false, false, false), other.tick(0, null, fresh, true, true));
	}

	@Test
	void titleNamesTheAbility() {
		assertEquals("§6Hold your boost", BoostHold.text(BOOST, TitleSettings.DEFAULTS).title());
		assertEquals("§6Hold your Pickobulus", BoostHold.text("Pickobulus", TitleSettings.DEFAULTS).title());
		assertTrue(BoostHold.text(null, TitleSettings.DEFAULTS).lines().getFirst().contains("before you freeze"));
		assertFalse(BoostHold.text(BOOST, TitleSettings.DEFAULTS).lines().isEmpty());
	}

	private void cycle(long at) {
		use(at);
		timer.tick(at + 97_400);
	}

	// use in a shaft, widget readings, expired msg
	private void use(long at) {
		timer.onWidget(at - 500, READY);
		timer.onUse(at, BOOST, true);
		timer.onWidget(at + 900, new Widget(BOOST, 96));
		timer.onWidget(at + 3_900, new Widget(BOOST, 93));
		timer.onWidget(at + 6_900, new Widget(BOOST, 90));
		timer.onExpired(at + 20_100, BOOST);
	}
}
