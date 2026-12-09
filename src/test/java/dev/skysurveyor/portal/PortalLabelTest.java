package dev.skysurveyor.portal;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.settings.PortalSettings;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PortalLabelTest {
	@Test
	void defaultText() {
		assertEquals("§bPortal §f8m", PortalLabel.text(PortalSettings.TEXT, 7.6, "You", 0));
	}

	@Test
	void placeholders() {
		assertEquals("Steve 15m 42s", PortalLabel.text("{owner} {distance} {age}", 14.5, "Steve", 42_000));
		assertEquals("1m 5s", PortalLabel.text("{age}", 0, "x", 65_000));
	}

	@Test
	void codesAndPlainText() {
		assertEquals("§lA§r & {nope} {", PortalLabel.text("&LA&r && {nope} {", 0, "x", 0));
		assertEquals("50&off", PortalLabel.text("50&&off", 0, "x", 0));
		assertEquals("", PortalLabel.text("", 3, "x", 0));
	}
}
