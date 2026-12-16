package dev.skysurveyor.portal;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.settings.PortalSettings;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PortalLabelTest {
	@Test
	void defaultText() {
		assertEquals("§bPortal §f8m", PortalLabel.text(PortalSettings.TEXT, 7.6, "You", 0, null));
	}

	@Test
	void placeholders() {
		assertEquals("Steve 15m 42s", PortalLabel.text("{owner} {distance} {age}", 14.5, "Steve", 42_000, null));
		assertEquals("1m 5s", PortalLabel.text("{age}", 0, "x", 65_000, null));
	}

	@Test
	void despawnOnlyForYours() {
		// log 2026-11-30_19-18-45: stands seen 275 ms after the WOW!
		assertEquals("Portal 30s", PortalLabel.text("Portal {despawn}", 0, "You", 0, 29_725L));
		assertEquals("0s", PortalLabel.text("{despawn}", 0, "You", 0, 0L));
		assertEquals("1s", PortalLabel.text("{despawn}", 0, "You", 0, 1L));
		assertEquals("Portal ", PortalLabel.text("Portal {despawn}", 0, "Steve", 0, null));
	}

	@Test
	void codesAndPlainText() {
		assertEquals("§lA§r & {nope} {", PortalLabel.text("&LA&r && {nope} {", 0, "x", 0, null));
		assertEquals("50&off", PortalLabel.text("50&&off", 0, "x", 0, null));
		assertEquals("", PortalLabel.text("", 3, "x", 0, null));
	}
}
