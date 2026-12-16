package dev.skysurveyor.effects;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.hud.EntryTitle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RanOutAlertTest {
	private static final Consumable POTATO = Consumable.PRISTINE_POTATO;
	private static final Consumable FILET = Consumable.FILET_O_FORTUNE;

	private static final Set<Consumable> NONE = Set.of();

	private final RanOutAlert alert = new RanOutAlert();

	@Test
	void inTheMinesRightAway() {
		assertNull(alert.tick(true, true, NONE, false));
		alert.onRanOut(List.of(POTATO));
		RanOutAlert.Alert shown = alert.tick(true, true, NONE, false);
		assertEquals(List.of(POTATO), shown.ended());
		assertTrue(shown.sound());
		assertNull(alert.tick(true, true, NONE, true), "once");
	}

	@Test
	void elsewhereWaitsForTheMinesOnce() {
		alert.onRanOut(List.of(POTATO));
		assertNull(alert.tick(false, true, NONE, false));
		assertNull(alert.tick(false, true, NONE, false));
		RanOutAlert.Alert shown = alert.tick(true, true, NONE, false);
		assertEquals(List.of(POTATO), shown.ended());
		assertNull(alert.tick(false, true, NONE, false));
		assertNull(alert.tick(true, true, NONE, false), "not again on the next arrival");
	}

	@Test
	void twoCloseTogetherIsOneTitle() {
		alert.onRanOut(List.of(POTATO));
		assertTrue(alert.tick(true, true, NONE, false).sound());
		alert.onRanOut(List.of(FILET));
		RanOutAlert.Alert both = alert.tick(true, true, NONE, true);
		assertEquals(List.of(POTATO, FILET), both.ended());
		assertFalse(both.sound(), "added to the one on screen");
	}

	// time up, another alert took it or a lobby swap
	@Test
	void afterTheTitleIsGoneANewOne() {
		alert.onRanOut(List.of(POTATO));
		alert.tick(true, true, NONE, false);
		alert.onRanOut(List.of(FILET));
		RanOutAlert.Alert next = alert.tick(true, true, NONE, false);
		assertEquals(List.of(FILET), next.ended());
		assertTrue(next.sound());
	}

	@Test
	void bothElsewhereShowTogether() {
		alert.onRanOut(List.of(POTATO));
		alert.tick(false, true, NONE, false);
		alert.onRanOut(List.of(FILET));
		assertEquals(List.of(POTATO, FILET), alert.tick(true, true, NONE, false).ended());
	}

	@Test
	void eatenAgainBeforeArrivingIsNone() {
		alert.onRanOut(List.of(POTATO));
		assertNull(alert.tick(false, true, NONE, false));
		assertNull(alert.tick(false, true, Set.of(POTATO), false), "new one eaten in the hub");
		assertNull(alert.tick(true, true, Set.of(POTATO), false));
		assertNull(alert.tick(true, true, NONE, false), "not kept for later either");
	}

	@Test
	void twoWaitingOneRunsAgain() {
		alert.onRanOut(List.of(POTATO, FILET));
		assertNull(alert.tick(false, true, NONE, false));
		RanOutAlert.Alert shown = alert.tick(true, true, Set.of(FILET), false);
		assertEquals(List.of(POTATO), shown.ended());
		assertTrue(shown.sound());
	}

	@Test
	void switchOffIsNone() {
		alert.onRanOut(List.of(POTATO));
		assertNull(alert.tick(true, false, NONE, false));
		assertNull(alert.tick(true, true, NONE, false), "dropped, not saved for later");
		alert.onRanOut(List.of(FILET));
		assertNull(alert.tick(false, false, NONE, false));
		assertNull(alert.tick(true, true, NONE, false));
	}

	@Test
	void textHasALinePerEffect() {
		assertEquals(new EntryTitle.Text("§cPristine Potato ran out", List.of(), 1), RanOutAlert.text(List.of(POTATO)));
		assertEquals(new EntryTitle.Text("§cEffects ran out", List.of("§7Pristine Potato", "§7Filet O' Fortune"), 1),
				RanOutAlert.text(List.of(POTATO, FILET)));
	}

	// timers feed the alert like LiveRanOut does
	@Test
	void savedTimersNeverAlert() {
		EffectTimers timers = new EffectTimers(new EffectText(TextPatterns.defaults()));
		timers.restore(Map.of("pristine_potato", 60_000L));
		alert.onRanOut(timers.takeRanOut());
		assertNull(alert.tick(true, true, NONE, false));
	}
}
