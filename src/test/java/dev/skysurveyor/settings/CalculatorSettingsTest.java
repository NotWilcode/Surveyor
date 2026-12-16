package dev.skysurveyor.settings;

import java.util.List;
import java.util.Map;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import dev.skysurveyor.OldSaves;
import dev.skysurveyor.calc.Fiesta;
import dev.skysurveyor.calc.Layouts;
import dev.skysurveyor.calc.NumberId;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CalculatorSettingsTest {
	// nicks config.json as 0.27.0-alpha.2 wrote it, before numbers were kept per fiesta state
	@Test
	void numbersTypedBeforeTheFiestaStatesStay() {
		JsonObject config = JsonParser.parseString(OldSaves.read(OldSaves.ROOT.resolve("0.27.0-alpha.2/config.json"))).getAsJsonObject();
		CalculatorSettings settings = CalculatorSettings.read(config.get("calculator"));
		assertEquals(Map.of("spawn", 100.0, "not_mining", 20.0, "setup", 40.0), settings.typed());
		assertEquals(CalculatorSettings.KeyLoot.WIKI, settings.keyLoot());
	}

	// nicks config.json as 0.27.0-alpha.22 wrote it, before minedShafts
	@Test
	void aFileFromBeforeMinedShaftsGetsTheDefault() {
		JsonObject config = JsonParser.parseString(OldSaves.read(OldSaves.ROOT.resolve("0.27.0-alpha.22/config.json"))).getAsJsonObject();
		CalculatorSettings settings = CalculatorSettings.read(config.get("calculator"));
		assertEquals(CalculatorSettings.MinedShafts.NEWEST_5, settings.minedShafts());
		assertEquals(92.0, settings.typed().get("spawn"));
		assertEquals(20.0, settings.typed().get("back_mined"));
		// the old crystal key moved to its bp group
		assertEquals(0.66, settings.typed().get("efficiency_CRYS_9"));
		assertEquals(7, settings.typed().size());
	}

	// alpha.14 file has none, null = tracked + not written
	@Test
	void spawnGemSavesAndLoads() {
		JsonObject config = JsonParser.parseString(OldSaves.read(OldSaves.ROOT.resolve("0.28.0-alpha.14/config.json"))).getAsJsonObject();
		assertNull(CalculatorSettings.read(config.get("calculator")).spawnGem());
		assertFalse(ConfigFile.GSON.toJsonTree(CalculatorSettings.DEFAULTS).getAsJsonObject().has("spawnGem"));
		CalculatorSettings jade = CalculatorSettings.DEFAULTS.withSpawnGem("JADE");
		JsonObject json = ConfigFile.GSON.toJsonTree(jade).getAsJsonObject();
		assertEquals("JADE", json.get("spawnGem").getAsString());
		assertEquals(jade, CalculatorSettings.read(json));
		assertNull(jade.withTyped("spawn", 90.0).withoutTyped().spawnGem(), "reset all drops the pick");
	}

	// ticks lost per block left in 0.28.0-alpha.34, a typed one stays in the file unread
	// nicks config.json as 0.28.0-alpha.39 wrote it, before folds were saved
	@Test
	void foldsSaveAndOldFilesOpenEverything() {
		JsonObject config = JsonParser.parseString(OldSaves.read(OldSaves.ROOT.resolve("0.28.0-alpha.39/config.json"))).getAsJsonObject();
		CalculatorSettings old = CalculatorSettings.read(config.get("calculator"));
		assertNull(old.folded());
		assertFalse(old.isFolded("play"));
		assertFalse(ConfigFile.GSON.toJsonTree(old).getAsJsonObject().has("folded"), "nothing folded = no key");
		CalculatorSettings folded = old.withFolded("routes", true);
		JsonObject json = ConfigFile.GSON.toJsonTree(folded).getAsJsonObject();
		assertEquals("routes", json.getAsJsonArray("folded").get(0).getAsString());
		assertEquals(folded, CalculatorSettings.read(json));
		assertEquals(folded.folded(), folded.withTyped("spawn", 90.0).withoutTyped().folded(), "reset all keeps folds");
		assertFalse(ConfigFile.GSON.toJsonTree(folded.withFolded("routes", false)).getAsJsonObject().has("folded"));
	}

	// titles till 0.28.0-alpha.51, ids since alpha.52. unknown kept, odd skipped, a title + its id = once
	@Test
	void foldedTitlesComeBackAsIds() {
		JsonObject json = JsonParser.parseString("{\"folded\": [\"How you play\", \"Your gear\", \"Your shafts\", \"Efficiency per layout\","
				+ " \"Route blocks per layout\", \"Past shafts\", \"Later panel\", 3, null, [], \"past\", \"gear\"]}").getAsJsonObject();
		CalculatorSettings read = CalculatorSettings.read(json);
		assertEquals(List.of("play", "gear", "shafts", "layouts", "routes", "past", "Later panel"), read.folded());
		for (NumberId.Segment segment : NumberId.Segment.values()) assertTrue(read.isFolded(segment.foldId()), segment.name());
		assertFalse(read.isFolded("Past shafts"));
		JsonObject saved = ConfigFile.GSON.toJsonTree(read.withFolded("past", false)).getAsJsonObject();
		assertEquals("[\"play\",\"gear\",\"shafts\",\"layouts\",\"routes\",\"Later panel\"]", saved.get("folded").toString());
	}

	// yellow up to lives in settings since 0.28.0-alpha.41, the calculator's reset all leaves it
	@Test
	void resetAllKeepsYellowUpTo() {
		CalculatorSettings typed = CalculatorSettings.DEFAULTS.withTyped("close_call", 800_000.0).withTyped("spawn", 90.0);
		assertEquals(Map.of("close_call", 800_000.0), typed.withoutTyped().typed());
		assertEquals(500_000.0, CalculatorSettings.DEFAULTS.typedOr(NumberId.CLOSE_CALL, 500_000));
		assertEquals(Map.of(), typed.withSetting(NumberId.CLOSE_CALL, 500_000, 500_000).withoutTyped().typed(), "start = key gone");
	}

	// perk lvls live in settings too (0.30.0-alpha.40)
	@Test
	void perkLevelsStayThroughResetAll() {
		CalculatorSettings typed = CalculatorSettings.DEFAULTS.withSetting(NumberId.REFINED_MIND, 5, 0).withSetting(NumberId.GLOSSY_FORTUNE, 10, 0)
				.withTyped("spawn", 90.0);
		assertEquals(Map.of("refined_mind", 5.0, "glossy_fortune", 10.0), typed.withoutTyped().typed());
		assertEquals(Map.of("glossy_fortune", 10.0), typed.withSetting(NumberId.REFINED_MIND, 0, 0).withoutTyped().typed(), "0 = key gone");
		// refined mind has 5 lvls, glossy fortune 10, whole ones
		JsonObject json = new JsonObject();
		JsonObject map = new JsonObject();
		map.addProperty("refined_mind", 6);
		map.addProperty("glossy_fortune", 2.5);
		json.add("typed", map);
		assertEquals(Map.of(), CalculatorSettings.read(json).typed());
		map.addProperty("refined_mind", 5);
		map.addProperty("glossy_fortune", 10);
		assertEquals(Map.of("refined_mind", 5.0, "glossy_fortune", 10.0), CalculatorSettings.read(json).typed());
	}

	@Test
	void aTypedLostTicksSurvivesUnread() {
		CalculatorSettings settings = CalculatorSettings.read(JsonParser.parseString("{\"typed\":{\"spawn\":92,\"lost_ticks\":2.5}}"));
		assertNull(Fiesta.idOf("lost_ticks"));
		assertEquals(Map.of("spawn", 92.0, "lost_ticks", 2.5), settings.typed());
		JsonObject json = ConfigFile.GSON.toJsonTree(settings.withTyped("spawn", 90.0)).getAsJsonObject();
		assertEquals(2.5, json.getAsJsonObject("typed").get("lost_ticks").getAsDouble());
		assertEquals(Map.of("spawn", 90.0, "lost_ticks", 2.5), CalculatorSettings.read(json).typed());
	}

	@Test
	void minedShaftsSavesAndLoads() {
		CalculatorSettings ten = CalculatorSettings.DEFAULTS.withTyped("spawn", 92.0).withMinedShafts(CalculatorSettings.MinedShafts.NEWEST_10);
		JsonObject json = ConfigFile.GSON.toJsonTree(ten).getAsJsonObject();
		assertEquals("newest_10", json.get("minedShafts").getAsString());
		assertEquals(ten, CalculatorSettings.read(json));
		assertEquals(0, CalculatorSettings.MinedShafts.RANGE.count());
		assertEquals("range", ConfigFile.GSON.toJsonTree(ten.withMinedShafts(CalculatorSettings.MinedShafts.RANGE)).getAsJsonObject().get("minedShafts").getAsString());
		// typed numbers survive a reset of the choice + a bad value
		assertEquals(CalculatorSettings.MinedShafts.NEWEST_5,
				CalculatorSettings.read(JsonParser.parseString("{\"typed\":{\"spawn\":92},\"minedShafts\":\"newest_500\"}")).minedShafts());
		assertEquals(Map.of("spawn", 92.0), CalculatorSettings.read(JsonParser.parseString("{\"typed\":{\"spawn\":92},\"minedShafts\":{\"x\":1}}")).typed());
	}

	@Test
	void commonKeyLootSavesAndLoads() {
		CalculatorSettings common = CalculatorSettings.DEFAULTS.withKeyLoot(CalculatorSettings.KeyLoot.COMMON);
		JsonObject json = ConfigFile.GSON.toJsonTree(common).getAsJsonObject();
		assertEquals("common", json.get("keyLoot").getAsString());
		assertEquals(common, CalculatorSettings.read(json));
	}

	@Test
	void keysPerFiestaState() {
		CalculatorSettings settings = CalculatorSettings.read(JsonParser.parseString("{\"typed\":{\"gems_per_block\":110,"
				+ "\"gems_per_block_cole\":140,\"other_flask\":-5,\"coins_per_spawn_flask\":2100000,\"ticks_4000\":0,\"some_later_key\":3}}"));
		// same limits as typing: no negative coins, no 0 ticks. a key from a later version stays
		assertEquals(Map.of("gems_per_block", 110.0, "gems_per_block_cole", 140.0, "coins_per_spawn_flask", 2_100_000.0, "some_later_key", 3.0),
				settings.typed());
		// a typed gems per block from before means no cole
		assertEquals("gems_per_block", Fiesta.typedKey(NumberId.GEMS_PER_BLOCK, Fiesta.State.NONE));
		assertEquals(NumberId.OTHER, Fiesta.idOf("other_flask"));
		assertEquals(null, Fiesta.idOf("efficiency_cole"));
	}

	@Test
	void efficiencyPerLayout() {
		CalculatorSettings settings = CalculatorSettings.read(JsonParser.parseString("{\"typed\":{\"efficiency\":0.6,"
				+ "\"efficiency_PERI_2\":0.66,\"efficiency_JASP_C\":1.4,\"efficiency_ONYX_C\":-0.1}}"));
		// a percent like the one efficiency: 140% and under 0 skipped
		assertEquals(Map.of("efficiency", 0.6, "efficiency_PERI_2", 0.66), settings.typed());
		assertEquals("efficiency_PERI_2", Layouts.typedKey(dev.skysurveyor.calc.GameData.defaults().layout("PERI_2")));
		assertEquals("efficiency_CRYS_9", Layouts.typedKey(dev.skysurveyor.calc.GameData.defaults().layout("PERI_C")));
		assertEquals("CRYS_9", Layouts.layoutOf("efficiency_CRYS_9"));
		assertEquals("PERI_2", Layouts.layoutOf("efficiency_PERI_2"));
		assertEquals(null, Layouts.layoutOf("efficiency"));
		assertEquals(null, Layouts.layoutOf("efficiency_cole"));
		assertEquals(null, Layouts.layoutOf("setup_PERI_2"));
	}

	// alpha.14 to 18 typed crystals per gem, since alpha.19 per bp
	@Test
	void oldCrystalKeysMoveToTheirGroup() {
		assertEquals(Map.of("efficiency_CRYS_9", 0.9), CalculatorSettings.read(JsonParser.parseString("{\"typed\":{\"efficiency_PERI_C\":0.9}}")).typed());
		assertEquals(Map.of("efficiency_CRYS_9", 0.7),
				CalculatorSettings.read(JsonParser.parseString("{\"typed\":{\"efficiency_PERI_C\":0.9,\"efficiency_CRYS_9\":0.7}}")).typed());
		assertEquals(Map.of("efficiency_CRYS_9", 0.7),
				CalculatorSettings.read(JsonParser.parseString("{\"typed\":{\"efficiency_CRYS_9\":0.7,\"efficiency_PERI_C\":0.9}}")).typed());
	}

	// review 4.2 + 4.3
	@Test
	void aBadKeyLootKeepsTheTypedNumbersInOrder() {
		CalculatorSettings settings = CalculatorSettings.read(JsonParser.parseString("{\"typed\":{\"spawn\":100,\"setup\":70,"
				+ "\"efficiency\":0.6,\"freeze\":700},\"keyLoot\":{\"x\":1}}"));
		assertEquals(CalculatorSettings.KeyLoot.WIKI, settings.keyLoot());
		assertEquals(java.util.List.of("spawn", "setup", "efficiency", "freeze"), java.util.List.copyOf(settings.typed().keySet()));
	}
}
