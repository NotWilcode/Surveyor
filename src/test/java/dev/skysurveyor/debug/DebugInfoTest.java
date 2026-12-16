package dev.skysurveyor.debug;

import java.util.List;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import dev.skysurveyor.settings.DevSettings;
import dev.skysurveyor.settings.LiveSettings;
import dev.skysurveyor.settings.MoneySettings;
import dev.skysurveyor.settings.Settings;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DebugInfoTest {
	@Test
	void changedSettingsFromConfigShape() {
		Settings changed = Settings.DEFAULTS.withMoney(Settings.DEFAULTS.money().withGemTier(MoneySettings.GemTier.FINE))
				.withDev(DevSettings.DEFAULTS.withAutoRecord(DevSettings.AutoRecord.OFF));
		assertEquals(List.of("money.gemTier: \"fine\"", "dev.autoRecord: \"off\""),
				DebugInfo.changedSettings(LiveSettings.toJson(changed), LiveSettings.toJson(Settings.DEFAULTS)));
		assertEquals(List.of(), DebugInfo.changedSettings(LiveSettings.toJson(Settings.DEFAULTS), LiveSettings.toJson(Settings.DEFAULTS)));
	}

	@Test
	void changesSayBeforeAndAfter() {
		Settings before = Settings.DEFAULTS;
		Settings after = before.withMoney(before.money().withGemTier(MoneySettings.GemTier.FINE));
		assertEquals(List.of("money.gemTier: \"flawless\" -> \"fine\""),
				DebugInfo.changes(LiveSettings.toJson(before), LiveSettings.toJson(after)));
		assertEquals(List.of(), DebugInfo.changes(LiveSettings.toJson(before), LiveSettings.toJson(before)));
	}

	@Test
	void wholeSectionsSayChanged() {
		JsonObject now = JsonParser.parseString("{\"personalBests\": {\"list\": []}}").getAsJsonObject();
		assertEquals(List.of("personalBests: changed"), DebugInfo.changedSettings(now, new JsonObject()));
	}

	@Test
	void errorsKeepTheClassOnly() {
		// message can hold game text, f.e. a name
		assertEquals("java.lang.X", DebugInfo.errorClass("java.lang.X: For input string: \"Alex\""));
		assertEquals("java.lang.X", DebugInfo.errorClass("java.lang.X"));
	}

	@Test
	void fileLines() {
		assertEquals("journal.jsonl: 2 KB, 12 lines", DebugInfo.file("journal.jsonl", 2048, 12));
		assertEquals("hud.json: 8 KB", DebugInfo.file("hud.json", 8 * 1024, -1));
	}

	@Test
	void sizes() {
		assertEquals("512 B", DebugInfo.size(512));
		assertEquals("3 KB", DebugInfo.size(3 * 1024 + 5));
		assertEquals("1.5 MB", DebugInfo.size(3 * 512 * 1024));
	}
}
