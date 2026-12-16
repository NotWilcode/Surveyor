package dev.skysurveyor.settings;

import java.nio.file.Files;
import java.nio.file.Path;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.skysurveyor.settings.PortalSettings.LineStyle;
import dev.skysurveyor.settings.PortalSettings.Whose;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PortalSettingsTest {
	@Test
	void defaultsAreTheClearLookAndOn() {
		PortalSettings d = PortalSettings.DEFAULTS;
		assertTrue(d.isShow());
		assertEquals(d, d.repaired(), "defaults need no repair");
		assertEquals("#D955FFFF", d.lineColor());
		assertEquals(LineStyle.SOLID, d.lineStyle());
		assertEquals("#55FFFF", d.boxColor());
		assertFalse(d.beam());
		assertEquals(PortalSettings.TEXT, d.labelText());
		assertEquals(Whose.YOURS, d.whose());
	}

	@Test
	void anEditBackToTheDefaultIsTheDefault() {
		PortalSettings changed = PortalSettings.DEFAULTS.edit(e -> e.lineWidth = 3);
		assertFalse(changed.equals(PortalSettings.DEFAULTS));
		assertEquals(PortalSettings.DEFAULTS, changed.edit(e -> e.lineWidth = PortalSettings.DEFAULTS.lineWidth()));
		PortalSettings colour = PortalSettings.DEFAULTS.edit(e -> e.boxFill = 0x20FF0000);
		assertEquals(PortalSettings.DEFAULTS, colour.edit(e -> e.boxFill = PortalSettings.DEFAULTS.fillArgb()));
	}

	@Test
	void repairedClampsAndFillsIn() {
		PortalSettings broken = new PortalSettings(null, false, "red", 9, null, null, "#55ffff", "#3355ffff", 0, null, null, 500, null,
				null, null, null, null);
		PortalSettings fixed = broken.repaired();
		assertTrue(fixed.isShow());
		assertFalse(fixed.line());
		assertEquals(PortalSettings.DEFAULTS.lineColor(), fixed.lineColor());
		assertEquals(PortalSettings.MAX_WIDTH, fixed.lineWidth());
		assertEquals(PortalSettings.MIN_WIDTH, fixed.boxWidth());
		assertEquals(PortalSettings.MAX_BEAM, fixed.beamHeight());
		assertEquals("#55FFFF", fixed.boxColor(), "hand edits match the default");
		assertEquals(PortalSettings.TEXT, fixed.labelText());
	}

	@Test
	void savedOnlyWhatChangedAndComesBack(@TempDir Path tmp) throws Exception {
		Path file = tmp.resolve("config.json");
		Files.writeString(file, "{\"journal\": {\"byDay\": true}}");
		ConfigFile config = new ConfigFile(tmp);
		config.reloadIfChanged();
		assertEquals(PortalSettings.DEFAULTS, config.get().portal(), "old file = defaults");
		PortalSettings changed = PortalSettings.DEFAULTS.edit(e -> {
			e.lineStyle = LineStyle.DASHED;
			e.whose = Whose.ANY;
		});
		config.save(ConfigSection.PORTAL, PortalSettings.DEFAULTS, changed);
		JsonObject json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
		JsonObject portal = json.getAsJsonObject("portal");
		assertEquals("any", portal.get("whose").getAsString());
		assertEquals("dashed", portal.get("lineStyle").getAsString());
		assertFalse(portal.has("labelText"), "only changes get written");
		assertFalse(portal.has("show"));
		assertTrue(json.getAsJsonObject("journal").get("byDay").getAsBoolean());
		ConfigFile reloaded = new ConfigFile(tmp);
		reloaded.reloadIfChanged();
		assertEquals(changed, reloaded.get().portal());
	}

	@Test
	void resetAllPutsTheLookBack() {
		Settings changed = Settings.DEFAULTS.withPortal(PortalSettings.DEFAULTS.edit(e -> e.beam = true));
		assertFalse(SettingsList.allDefault(changed));
		assertEquals(PortalSettings.DEFAULTS, SettingsList.resetAll(changed).portal());
	}

	// alpha.7 to alpha.10 wrote lineFrom + hideAfter, gone since alpha.11
	@Test
	void oldKeysLoadAndAreSkipped(@TempDir Path tmp) throws Exception {
		Path file = tmp.resolve("config.json");
		Files.writeString(file, """
				{"portal": {"lineFrom": "feet", "hideAfter": "30s", "lineWidth": 4, "labelText": "&bPortal! &f{distance}"}}""");
		ConfigFile config = new ConfigFile(tmp);
		config.reloadIfChanged();
		PortalSettings loaded = config.get().portal();
		assertEquals(4, loaded.lineWidth());
		assertEquals("&bPortal! &f{distance}", loaded.labelText());
		assertEquals(PortalSettings.DEFAULTS.lineStyle(), loaded.lineStyle());
		config.save(ConfigSection.PORTAL, loaded, loaded.edit(e -> e.lineWidth = 3));
		JsonObject portal = JsonParser.parseString(Files.readString(file)).getAsJsonObject().getAsJsonObject("portal");
		assertEquals(3, portal.get("lineWidth").getAsInt());
		assertEquals("&bPortal! &f{distance}", portal.get("labelText").getAsString());
		ConfigFile reloaded = new ConfigFile(tmp);
		reloaded.reloadIfChanged();
		assertEquals(loaded.edit(e -> e.lineWidth = 3), reloaded.get().portal());
	}
}
