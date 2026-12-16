package dev.skysurveyor.settings;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

// journal-edit-design.md, "The layout in config.json"
class JournalLayoutTest {
	private static JournalLayout read(String json) {
		return JournalLayout.read(JsonParser.parseString(json));
	}

	@Test
	void neverChangedFollowsTheDefaults() {
		assertNull(JournalLayout.DEFAULTS.shafts());
		assertEquals(JournalLayout.SHAFTS, JournalLayout.DEFAULTS.shaftList());
		assertEquals(JournalLayout.CARD, JournalLayout.DEFAULTS.cardList());
		assertEquals(JournalLayout.SESSIONS, JournalLayout.DEFAULTS.sessionList());
	}

	@Test
	void listsReadInOrder() {
		JournalLayout layout = read("{\"shafts\": [\"coins\", \"shaft\", \"exit\"], \"card\": [\"coins\"]}");
		assertEquals(List.of("coins", "shaft", "exit"), layout.shaftList());
		assertEquals(List.of("coins"), layout.cardList());
		assertNull(layout.sessions());
	}

	@Test
	void sameAsDefaultIsNotSaved() {
		assertEquals(JournalLayout.DEFAULTS, JournalLayout.DEFAULTS.withShafts(JournalLayout.SHAFTS).withCard(JournalLayout.CARD)
				.withSessions(JournalLayout.SESSIONS));
		assertEquals(JournalLayout.DEFAULTS, JournalLayout.DEFAULTS.withShafts(List.of("coins")).withShafts(null));
	}

	@Test
	void oddValuesAreDefaults() {
		assertNull(read("[1, 2]"));
		assertEquals(JournalLayout.DEFAULTS, read("{\"shafts\": \"coins\", \"card\": 3, \"sessions\": {}}"));
		assertEquals(JournalLayout.DEFAULTS, read("{\"shafts\": []}"));
	}

	@Test
	void notTextSkippedAndDoublesOnce() {
		assertEquals(List.of("coins", "shaft"), read("{\"shafts\": [\"coins\", 4, null, \"shaft\", \"coins\", [\"x\"]]}").shaftList());
	}

	@Test
	void idsFromLaterStayIn() {
		assertEquals(List.of("shaft", "from_later", "coins"), read("{\"shafts\": [\"shaft\", \"from_later\", \"coins\"]}").shaftList());
	}

	@Test
	void onlyTheSectionIsWrittenAndResetTakesItOut(@TempDir Path tmp) throws Exception {
		Path file = tmp.resolve("config.json");
		Files.writeString(file, "{\"money\": {\"gemTier\": \"fine\", \"later\": 5}, \"other\": {\"x\": 1}}");
		ConfigFile config = new ConfigFile(tmp);
		config.reloadIfChanged();
		JsonObject before = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
		JournalLayout changed = JournalLayout.DEFAULTS.withShafts(List.of("shaft", "coins", "exit"));
		config.save(ConfigSection.JOURNAL_LAYOUT, JournalLayout.DEFAULTS, changed);
		JsonObject saved = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
		assertEquals("{\"shafts\":[\"shaft\",\"coins\",\"exit\"]}", saved.get("journalLayout").toString(), "lists never changed stay out");
		saved.remove("journalLayout");
		assertEquals(before, saved, "nothing else touched");

		ConfigFile reloaded = new ConfigFile(tmp);
		reloaded.reloadIfChanged();
		assertEquals(changed, reloaded.get().journalLayout());

		config.save(ConfigSection.JOURNAL_LAYOUT, changed, JournalLayout.DEFAULTS);
		assertEquals(before, JsonParser.parseString(Files.readString(file)).getAsJsonObject(), "reset = as before");
	}

	@Test
	void brokenSectionKeepsTheRest(@TempDir Path tmp) throws Exception {
		Path file = tmp.resolve("config.json");
		Files.writeString(file, "{\"journalLayout\": \"oops\", \"journal\": {\"byDay\": false}}");
		ConfigFile config = new ConfigFile(tmp);
		config.reloadIfChanged();
		assertEquals(JournalLayout.DEFAULTS, config.get().journalLayout());
		assertFalse(config.get().journal().byDay());
		assertTrue(Files.readString(file).contains("oops"), "never rewritten on load");
	}
}
