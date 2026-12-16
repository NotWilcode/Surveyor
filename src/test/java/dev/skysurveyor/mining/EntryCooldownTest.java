package dev.skysurveyor.mining;

import java.util.List;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.hud.AlertText;
import dev.skysurveyor.portal.PortalLabel;
import dev.skysurveyor.settings.MiningSettings;
import dev.skysurveyor.settings.TitleSettings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EntryCooldownTest {
	// rec 2026-12-02_21-08-45
	private static final String MENU = "§rGlacite Mineshaft";
	private static final String ENTER = "§aEnter Mineshaft";
	private static final String QUEUING = "§8Queuing... (Attempt 1/3)";

	private static EntryCooldown cooldown() {
		return new EntryCooldown(TextPatterns.defaults(), () -> 30_000L);
	}

	@Test
	void timer() {
		EntryCooldown c = cooldown();
		assertNull(c.left(0), "none before an entry");
		assertNull(c.cover(0));
		c.onEntered(1_000);
		assertEquals(30_000L, c.left(1_000));
		assertEquals(17_500L, c.left(13_500));
		assertTrue(c.running(30_999));
		assertNull(c.left(31_000), "over at 30 s");
		assertEquals("13s", EntryCooldown.seconds(12_001));
		assertEquals("1s", EntryCooldown.seconds(1));
		assertEquals(new EntryCooldown.Cover("18s", false), c.cover(13_500));
		assertEquals(new EntryCooldown.Cover("Go", true), c.cover(31_000));
		assertEquals(new EntryCooldown.Cover("Go", true), c.cover(31_999));
		assertNull(c.cover(32_000), "Go for 1 s");
		c.onEntered(40_000);
		assertEquals(30_000L, c.left(40_000), "a new entry starts over");
	}

	@Test
	void lengthFromTheSetting() {
		long[] length = {30_000};
		EntryCooldown c = new EntryCooldown(TextPatterns.defaults(), () -> length[0]);
		c.onEntered(0);
		length[0] = 45_000;
		assertEquals(5_000L, c.left(40_000));
		assertEquals(30, MiningSettings.DEFAULTS.cooldownSeconds());
		assertFalse(MiningSettings.DEFAULTS.isBlockEarlyEntry(), "block off by default");
		assertEquals(30, new MiningSettings(null, null, null, null, null, null, null, null, null, 61, null).repaired().cooldownSeconds());
		assertEquals(1, new MiningSettings(null, null, null, null, null, null, null, null, null, 1, null).repaired().cooldownSeconds());
	}

	@Test
	void tagText() {
		assertEquals("Portal 12s", PortalLabel.text("Portal {cooldown}", 0, "You", 0, null, 11_400L));
		assertEquals("Portal ", PortalLabel.text("Portal {cooldown}", 0, "You", 0, 20_000L, null), "empty when none runs");
		assertEquals("Steve 12s", PortalLabel.text("{owner} {cooldown}", 0, "Steve", 0, null, 12_000L), "any portal");
		assertEquals("§cWait 12s", TitleSettings.DEFAULTS.text(AlertText.COOLDOWN_WAIT, "12s").title());
		assertEquals("§aShaft cooldown over", TitleSettings.DEFAULTS.text(AlertText.COOLDOWN_OVER, null).title());
	}

	@Test
	void alertOnlyWithAPortalUp() {
		EntryCooldown c = cooldown();
		assertFalse(c.overAlert(0, true), "no entry yet");
		c.onEntered(0);
		assertFalse(c.overAlert(29_999, true), "still running");
		assertTrue(c.overAlert(30_000, true));
		assertFalse(c.overAlert(30_050, true), "once");
		c.onEntered(100_000);
		assertFalse(c.overAlert(130_000, false), "no portal, no alert");
		assertFalse(c.overAlert(131_000, true), "a portal after the end gets none");
	}

	@Test
	void waitTitleWhileItRuns() {
		EntryCooldown c = cooldown();
		assertNull(c.onPortalSpawned(5_000));
		c.onEntered(0);
		assertEquals(12_000L, c.onPortalSpawned(18_000));
		assertNull(c.onPortalSpawned(30_000));
	}

	@Test
	void failedEntry() {
		EntryCooldown c = cooldown();
		c.onEnterClick(1_000);
		assertNull(c.failed(10_000), "no entry seen, nothing to compare");
		c.onEntered(0);
		// click that worked
		c.onEnterClick(35_000);
		c.onChat(QUEUING);
		assertNull(c.failed(40_000));
		// click w/ no queuing, 20 s in
		c.onEnterClick(20_000);
		c.onChat("§aSending to Mineshaft...");
		assertNull(c.failed(22_999), "waits 3 s");
		assertEquals(20_000L, c.failed(23_000));
		assertNull(c.failed(30_000), "once");
		// just after the end still counts, past 30 s after it doesn't
		c.onEnterClick(59_000);
		assertEquals(59_000L, c.failed(62_000));
		c.onEnterClick(60_001);
		assertNull(c.failed(70_000));
	}

	@Test
	void blockDecision() {
		EntryCooldown c = cooldown();
		c.onEntered(0);
		assertTrue(c.enterClick(MENU, ENTER));
		assertTrue(c.block(true, 10_000));
		assertFalse(c.block(false, 10_000), "setting off");
		assertFalse(c.block(true, 30_000), "timer over");
		assertFalse(c.enterClick("§rCreating instance....", ENTER), "wrong title");
		assertFalse(c.enterClick("Glacite Mineshafts", ENTER), "other glacite menu");
		assertFalse(c.enterClick(MENU, "§cClose"), "close");
		assertFalse(c.enterClick(MENU, "§aMineshaft Info!"), "wrong slot");
		assertFalse(c.enterClick(null, null));
		// a players broad override moves the cover, never the block
		EntryCooldown broad = new EntryCooldown(TextPatterns.builtInWith(List.of("entry.menu .*", "entry.enter .*")), () -> 30_000);
		assertTrue(broad.menu("Chest"));
		assertFalse(broad.enterClick("Chest", "Stone"));
		assertFalse(cooldown().block(true, 10_000), "no entry seen");
	}
}
