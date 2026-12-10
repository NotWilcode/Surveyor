package dev.skysurveyor.gambler;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.api.look.LookAddonRegistry;
import dev.skysurveyor.settings.LooksSettings;
import dev.skysurveyor.settings.SettingsList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GamblerLookTest {
	@Test
	void registersTheLookWithSurveyor() {
		GamblerLook addon = new GamblerLook();
		LookAddonRegistry.register(addon);

		assertSame(addon, LookAddonRegistry.find("gambler"));
		assertEquals("Gambler", SettingsList.label("gambler"));
		assertTrue(LooksSettings.DEFAULTS.withLook("gambler").on(LocalDate.of(2027, 6, 1)));
		assertEquals(60, addon.entryFadeInMillis());
		assertEquals(120, addon.entryFadeOutMillis());
	}
}
