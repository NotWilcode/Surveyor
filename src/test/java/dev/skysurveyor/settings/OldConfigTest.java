package dev.skysurveyor.settings;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.io.TempDir;

import dev.skysurveyor.OldSaves;
import dev.skysurveyor.calc.Layouts;
import dev.skysurveyor.hud.EntryTemplate;
import dev.skysurveyor.journal.Breaks;
import dev.skysurveyor.journal.Journal;
import dev.skysurveyor.journal.Pauses;
import dev.skysurveyor.journal.StatsRange;
import dev.skysurveyor.journal.TrackingTimes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OldConfigTest {
	@TestFactory
	Stream<DynamicTest> oldSettingsLoadAndSurviveSaves() {
		return OldSaves.withFile("config.json").stream().map(dir -> DynamicTest.dynamicTest(dir.getFileName().toString(), () -> {
			Path tmp = Files.createTempDirectory("old-config");
			Path file = tmp.resolve("config.json");
			Files.copy(dir.resolve("config.json"), file);
			String before = Files.readString(file);
			JsonObject old = JsonParser.parseString(before).getAsJsonObject();

			ConfigFile config = new ConfigFile(tmp);
			config.reloadIfChanged();
			assertEquals(before, Files.readString(file), "loading never rewrites it");
			// no layout in old files b4 0.30.0-alpha.4: panel.1s tables and card. that one has nicks own from 0.29.0
			boolean laid = old.has("journalLayout");
			if (laid) assertEquals(old.getAsJsonObject("journalLayout").getAsJsonArray("sessions").asList().stream().map(e -> e.getAsString()).toList(),
					config.get().journalLayout().sessions(), "own layout kept");
			else assertEquals(JournalLayout.DEFAULTS, config.get().journalLayout(), "old file = default layout");
			// typed flask + potion prices out since 0.30.0-alpha.17, the file keeps them
			OldSaves.assertKept(old.get("money"), new Gson().toJsonTree(config.get().money()), "money",
					Map.of("money", Set.of("flaskPrice", "coldPotionPrice")));
			// no template b4 0.30.0-alpha.8 = the title it always showed. alpha.28 has nicks own
			JsonObject entry = old.has("entryTitle") ? old.getAsJsonObject("entryTitle") : new JsonObject();
			if (entry.has("title")) {
				assertEquals(entry.get("title").getAsString(), config.get().entryTitle().template().title(), "own entry title kept");
				if (entry.has("lines")) assertEquals(entry.getAsJsonArray("lines").asList().stream().map(e -> e.getAsString()).toList(),
						config.get().entryTitle().template().lines(), "own entry lines kept");
			} else {
				assertEquals(EntryTemplate.DEFAULT, config.get().entryTitle().template(), "old file = default entry title");
				assertEquals(EntryTitleSettings.ShowIn.TITLE, config.get().entryTitle().showIn());
			}
			// portal since 0.30.0-alpha.7, its lineFrom + hideAfter are skipped since alpha.11
			if (old.has("portal") && old.getAsJsonObject("portal").has("labelText"))
				assertEquals(old.getAsJsonObject("portal").get("labelText").getAsString(), config.get().portal().labelText(), "own label kept");

			boolean byDay = !byDay(config);
			saveByDay(config, byDay);
			JsonObject saved = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
			old.remove("journal");
			OldSaves.assertKept(old, saved, "config", Map.of());

			ConfigFile reloaded = new ConfigFile(tmp);
			reloaded.reloadIfChanged();
			assertEquals(byDay, byDay(reloaded), "by day comes back");
			assertEquals(config.get().money(), reloaded.get().money());

			// settings page save keeps journal + any other keys
			MoneySettings changed = config.get().money().withGemTier(MoneySettings.GemTier.FINE).withBazaarTax(1.25);
			config.save(ConfigSection.MONEY, config.get().money(), changed);
			JsonObject afterMoney = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
			JsonObject expected = saved.deepCopy();
			expected.remove("money");
			JsonObject withoutMoney = afterMoney.deepCopy();
			withoutMoney.remove("money");
			assertEquals(expected, withoutMoney, "only money changes");
			ConfigFile again = new ConfigFile(tmp);
			again.reloadIfChanged();
			assertEquals(changed, again.get().money(), "money comes back");
			assertEquals(byDay, byDay(again));

			// a layout adds its own key and nothing else, reset takes it out
			if (laid) return;
			JsonObject beforeLayout = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
			JournalLayout layout = JournalLayout.DEFAULTS.withShafts(List.of("shaft", "coins", "exit"));
			config.save(ConfigSection.JOURNAL_LAYOUT, JournalLayout.DEFAULTS, layout);
			JsonObject withLayout = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
			OldSaves.assertKept(beforeLayout, withLayout, "config", Map.of());
			ConfigFile laidOut = new ConfigFile(tmp);
			laidOut.reloadIfChanged();
			assertEquals(layout, laidOut.get().journalLayout(), "layout comes back");
			config.save(ConfigSection.JOURNAL_LAYOUT, layout, JournalLayout.DEFAULTS);
			assertEquals(beforeLayout, JsonParser.parseString(Files.readString(file)).getAsJsonObject(), "reset = the file as it was");
		}));
	}

	// own template in, back to default takes the keys out again
	@Test
	void entryTitleTemplateSavesAndGoesBack(@TempDir Path tmp) throws Exception {
		ConfigFile config = new ConfigFile(tmp);
		config.reloadIfChanged();
		EntryTitleSettings before = config.get().entryTitle();
		EntryTemplate own = new EntryTemplate("&e{shaft_name}", List.of("&9{corpses:lapis} Lapis", "{event}"), "{corpses:lapis} >= 3 &a");
		EntryTitleSettings after = before.withTemplate(own).withShowIn(EntryTitleSettings.ShowIn.BOTH);
		config.save(ConfigSection.ENTRY_TITLE, before, after);
		JsonObject saved = JsonParser.parseString(Files.readString(tmp.resolve("config.json"))).getAsJsonObject().getAsJsonObject("entryTitle");
		assertEquals("&e{shaft_name}", saved.get("title").getAsString());
		assertEquals("both", saved.get("showIn").getAsString());
		ConfigFile reloaded = new ConfigFile(tmp);
		reloaded.reloadIfChanged();
		assertEquals(own, reloaded.get().entryTitle().template());
		assertEquals(EntryTitleSettings.ShowIn.BOTH, reloaded.get().entryTitle().showIn());

		config.save(ConfigSection.ENTRY_TITLE, after, after.withTemplate(EntryTemplate.Preset.DEFAULT.template));
		JsonObject back = JsonParser.parseString(Files.readString(tmp.resolve("config.json"))).getAsJsonObject().getAsJsonObject("entryTitle");
		assertFalse(back.has("title") || back.has("lines") || back.has("rules"), "default = no template keys");
		ConfigFile again = new ConfigFile(tmp);
		again.reloadIfChanged();
		assertEquals(EntryTemplate.DEFAULT, again.get().entryTitle().template());
	}

	// a hand edit w/ junk still loads
	@Test
	void entryTitleHandEdit(@TempDir Path tmp) throws Exception {
		Files.writeString(tmp.resolve("config.json"), """
				{"entryTitle": {"show": true, "lines": ["a", null, "%s"], "showIn": "nope"}}
				""".formatted("x".repeat(400)));
		ConfigFile config = new ConfigFile(tmp);
		config.reloadIfChanged();
		EntryTitleSettings loaded = config.get().entryTitle();
		assertEquals(EntryTitleSettings.ShowIn.TITLE, loaded.showIn());
		assertEquals(EntryTemplate.DEFAULT.title(), loaded.template().title(), "missing title = the default's");
		assertEquals(List.of("a", "", "x".repeat(EntryTemplate.TEXT_LIMIT)), loaded.template().lines());
	}

	@Test
	void savingMoneyKeepsUnknownKeys(@TempDir Path tmp) throws Exception {
		Path file = tmp.resolve("config.json");
		Files.writeString(file, "{\"money\": {\"gemTier\": \"fine\", \"later\": 5}, \"other\": {\"x\": 1}}");
		ConfigFile config = new ConfigFile(tmp);
		config.reloadIfChanged();
		config.save(ConfigSection.MONEY, config.get().money(), config.get().money().withSellPrice(MoneySettings.SellPrice.SELL_OFFER));
		JsonObject json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
		assertEquals(5, json.getAsJsonObject("money").get("later").getAsInt());
		assertEquals("sell_offer", json.getAsJsonObject("money").get("sellPrice").getAsString());
		assertEquals("fine", json.getAsJsonObject("money").get("gemTier").getAsString());
		assertEquals(1, json.getAsJsonObject("other").get("x").getAsInt());
	}

	// no file yet: saving by day keeps money changed on the page before
	@Test
	void firstSaveKeepsMemorySettings(@TempDir Path tmp) throws Exception {
		ConfigFile config = new ConfigFile(tmp);
		config.set(ConfigSection.MONEY, MoneySettings.DEFAULTS.withCrystals(MoneySettings.Crystals.ZERO));
		saveByDay(config, false);
		ConfigFile reloaded = new ConfigFile(tmp);
		reloaded.reloadIfChanged();
		assertEquals(MoneySettings.Crystals.ZERO, reloaded.get().money().crystals());
		assertFalse(byDay(reloaded));
	}

	@Test
	void byDayFollowsTheFile(@TempDir Path tmp) throws Exception {
		Path file = tmp.resolve("config.json");
		Files.writeString(file, "{\"journal\": {\"byDay\": false}}");
		ConfigFile config = new ConfigFile(tmp);
		config.reloadIfChanged();
		assertFalse(byDay(config));
		Files.writeString(file, "{\"journal\": {\"byDay\": \"oops\"}}");
		Files.setLastModifiedTime(file, FileTime.fromMillis(1_000));
		config.reloadIfChanged();
		assertFalse(byDay(config), "only a real true turns it on");
	}

	@Test
	void chartTypesSaveAndLoad(@TempDir Path tmp) throws Exception {
		Path file = tmp.resolve("config.json");
		Files.writeString(file, "{\"journal\": {\"byDay\": false}}");
		ConfigFile config = new ConfigFile(tmp);
		config.reloadIfChanged();
		JournalSettings before = config.get().journal();
		assertEquals(JournalSettings.ChartType.BARS, before.spawnChart(), "old file = bars");
		config.save(ConfigSection.JOURNAL, before, before.withCoinChart(JournalSettings.ChartType.LINE));
		JsonObject journal = JsonParser.parseString(Files.readString(file)).getAsJsonObject().getAsJsonObject("journal");
		assertEquals("line", journal.get("coinChart").getAsString());
		assertFalse(journal.has("spawnChart"), "only changes get written");
		assertFalse(journal.get("byDay").getAsBoolean());
		ConfigFile reloaded = new ConfigFile(tmp);
		reloaded.reloadIfChanged();
		assertEquals(JournalSettings.ChartType.LINE, reloaded.get().journal().coinChart());
		assertFalse(byDay(reloaded));
		Files.writeString(file, "{\"journal\": {\"spawnChart\": \"pie\", \"coinChart\": 3}}");
		Files.setLastModifiedTime(file, FileTime.fromMillis(1_000));
		reloaded.reloadIfChanged();
		assertEquals(JournalSettings.DEFAULTS, reloaded.get().journal(), "weird values = defaults");
	}

	// a money edit made right before toggling by day still loads
	@Test
	void byDayDoesNotSwallowAnEdit(@TempDir Path tmp) throws Exception {
		Path file = tmp.resolve("config.json");
		Files.writeString(file, "{\"money\": {\"gemTier\": \"fine\"}}");
		Files.setLastModifiedTime(file, FileTime.fromMillis(1_000));
		ConfigFile config = new ConfigFile(tmp);
		config.reloadIfChanged();
		assertEquals(MoneySettings.GemTier.FINE, config.get().money().gemTier());
		Files.writeString(file, "{\"money\": {\"gemTier\": \"flawless\"}}");
		Files.setLastModifiedTime(file, FileTime.fromMillis(2_000));
		saveByDay(config, false);
		config.reloadIfChanged();
		assertEquals(MoneySettings.GemTier.FLAWLESS, config.get().money().gemTier());
	}

	private static boolean byDay(ConfigFile config) {
		return config.get().journal().byDay();
	}

	// the page only saves a by day that changed
	private static void saveByDay(ConfigFile config, boolean value) {
		config.save(ConfigSection.JOURNAL, JournalSettings.DEFAULTS.withByDay(!value), JournalSettings.DEFAULTS.withByDay(value));
	}

	private static JsonObject money(Path file) throws Exception {
		return JsonParser.parseString(Files.readString(file)).getAsJsonObject().getAsJsonObject("money");
	}

	// hand edit made after the last load, page saves another setting
	@Test
	void pageSaveKeepsHandEditNotLoadedYet(@TempDir Path tmp) throws Exception {
		Path file = tmp.resolve("config.json");
		ConfigFile config = new ConfigFile(tmp);
		config.reloadIfChanged();
		MoneySettings before = config.get().money();
		JsonObject json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
		json.getAsJsonObject("money").addProperty("crystals", "zero");
		Files.writeString(file, json.toString());
		config.save(ConfigSection.MONEY, before, before.withSellPrice(MoneySettings.SellPrice.SELL_OFFER));
		assertEquals("zero", money(file).get("crystals").getAsString());
		assertEquals("sell_offer", money(file).get("sellPrice").getAsString());
	}

	// gson cant read "1,5", load fails, a page save still leaves it
	@Test
	void pageSaveKeepsBrokenHandEdit(@TempDir Path tmp) throws Exception {
		Path file = tmp.resolve("config.json");
		Files.writeString(file, "{\"money\": {\"bazaarTax\": \"1,5\", \"gemTier\": \"fine\"}}");
		ConfigFile config = new ConfigFile(tmp);
		config.reloadIfChanged();
		assertEquals(MoneySettings.DEFAULTS, config.get().money(), "load failed, defaults kept");
		config.save(ConfigSection.MONEY, config.get().money(), config.get().money().withSellPrice(MoneySettings.SellPrice.SELL_OFFER));
		assertEquals("1,5", money(file).get("bazaarTax").getAsString());
		assertEquals("fine", money(file).get("gemTier").getAsString());
		assertEquals("sell_offer", money(file).get("sellPrice").getAsString());
	}

	// queued saves run after memory moved on, they must not set it back
	@Test
	void savesNeverTouchMemory(@TempDir Path tmp) throws Exception {
		ConfigFile config = new ConfigFile(tmp);
		config.reloadIfChanged();
		MoneySettings a = MoneySettings.DEFAULTS.withGemTier(MoneySettings.GemTier.FINE);
		MoneySettings b = a.withBazaarTax(2);
		config.set(ConfigSection.MONEY, b);
		config.set(ConfigSection.JOURNAL, JournalSettings.DEFAULTS.withByDay(false));
		config.save(ConfigSection.MONEY, MoneySettings.DEFAULTS, a);
		saveByDay(config, true);
		assertEquals(b, config.get().money());
		assertFalse(byDay(config));
		config.save(ConfigSection.MONEY, a, b);
		saveByDay(config, false);
		ConfigFile reloaded = new ConfigFile(tmp);
		reloaded.reloadIfChanged();
		assertEquals(b, reloaded.get().money());
		assertFalse(byDay(reloaded));
	}

	@Test
	void deletedFileBringsBackDefaults(@TempDir Path tmp) throws Exception {
		Path file = tmp.resolve("config.json");
		Files.writeString(file, "{\"money\": {\"gemTier\": \"fine\", \"bazaarTax\": 2}, \"journal\": {\"byDay\": false}}");
		ConfigFile config = new ConfigFile(tmp);
		config.reloadIfChanged();
		assertEquals(MoneySettings.GemTier.FINE, config.get().money().gemTier());
		Files.delete(file);
		config.reloadIfChanged();
		assertEquals(MoneySettings.DEFAULTS, config.get().money());
		assertEquals(JournalSettings.DEFAULTS.byDay(), byDay(config));
		ConfigFile reloaded = new ConfigFile(tmp);
		reloaded.reloadIfChanged();
		assertEquals(MoneySettings.DEFAULTS, reloaded.get().money(), "file written w/ defaults");
	}

	@Test
	void failedSaveIsReported(@TempDir Path tmp) throws Exception {
		Path file = tmp.resolve("config.json");
		Files.writeString(file, "{\"money\": {\"gemTier\": \"fine\",}");
		ConfigFile config = new ConfigFile(tmp);
		config.reloadIfChanged();
		String broken = Files.readString(file);
		config.save(ConfigSection.MONEY, config.get().money(), config.get().money().withCrystals(MoneySettings.Crystals.ZERO));
		assertNotNull(config.saveError());
		assertEquals(broken, Files.readString(file), "never overwritten");
		Files.writeString(file, "{}");
		saveByDay(config, false);
		assertNull(config.saveError());
		assertTrue(Files.readString(file).contains("byDay"));
	}

	@Test
	void summaryLoadsRepairsAndSavesOnlyChanges(@TempDir Path tmp) throws Exception {
		Path file = tmp.resolve("config.json");
		Files.writeString(file, "{\"summary\": {\"show\": \"both\", \"seconds\": 900, \"later\": 1}}");
		ConfigFile config = new ConfigFile(tmp);
		config.reloadIfChanged();
		SummarySettings loaded = config.get().summary();
		assertEquals(SummarySettings.Show.BOTH, loaded.show());
		assertEquals(SummarySettings.DEFAULTS.seconds(), loaded.seconds(), "out of range = default");
		assertEquals(SummarySettings.Style.VANILLA, loaded.style());
		config.save(ConfigSection.SUMMARY, loaded, loaded.withPosition(SummarySettings.Position.MOVABLE));
		JsonObject summary = JsonParser.parseString(Files.readString(file)).getAsJsonObject().getAsJsonObject("summary");
		assertEquals("movable", summary.get("position").getAsString());
		assertEquals(900, summary.get("seconds").getAsInt(), "unchanged hand edit stays");
		assertEquals(1, summary.get("later").getAsInt());
		assertFalse(summary.has("style"));
	}

	// a new install's file. auto-record on + 7 days since 0.28.0 (reports). 0.22.0-alpha.15 first start, key order + layout. new at the end: metalTier 0.23.0, ownMetal 0.24.0, charts 0.24.0-alpha.12, dev 0.26.0-alpha.3, entryTitle alpha.23, waypoints alpha.24, statsRange 0.27.0-alpha.39, pauseAtSpawn 0.28.0-alpha.7, effectAlert 0.28.4-alpha.2, deployableAlert alpha.3, holdBoostAlert 0.29.0-alpha.2, sounds alpha.3, readyTitle alpha.11, looks 0.29.0-christmas.1, groupNotMined 0.30.0-alpha.3, swapDrillAlert + swapDrillCold + sounds swapDrill 0.30.0-alpha.4, pauseSeconds + breakSeconds + sessionMinutes 0.30.0-alpha.5, flaskPrice + coldPotionPrice 0.30.0-alpha.6 to alpha.16, entryTitle showIn 0.30.0-alpha.8, portal lineFrom + hideAfter out 0.30.0-alpha.11, waypoints corpse + corpseColor 0.30.0-alpha.13, money upgradePrices progression slice 3, mining goalAlert + sounds goal progression slice 4, rareDrops + vanguardSales + vanguardMinutes 0.32, cooldownAlert + cooldownSeconds + blockEarlyEntry + levelUpAlert + sounds cooldown + levelUp 0.32
	@Test
	void newFileLooksTheSame(@TempDir Path tmp) throws Exception {
		new ConfigFile(tmp).reloadIfChanged();
		assertEquals("""
				{
				  "money": {
				    "sellPrice": "insta_sell",
				    "gemTier": "flawless",
				    "bazaarTax": 1.125,
				    "oldShafts": "that_day",
				    "crystals": "perfect_minus_flawless",
				    "ironman": false,
				    "metalTier": "enchanted",
				    "ownMetal": "insta_buy",
				    "upgradePrices": "insta_buy",
				    "rareDrops": "at_avg",
				    "vanguardSales": false,
				    "vanguardMinutes": 3
				  },
				  "journal": {
				    "byDay": false,
				    "spawnChart": "bars",
				    "coinChart": "bars",
				    "statsRange": "all_time",
				    "pauseAtSpawn": true,
				    "groupNotMined": true,
				    "pauseSeconds": 10,
				    "breakSeconds": 120,
				    "sessionMinutes": 15
				  },
				  "summary": {
				    "show": "toast",
				    "style": "vanilla",
				    "position": "top_right",
				    "seconds": 5.0
				  },
				  "dev": {
				    "autoRecord": "mining_areas",
				    "keepRecordings": "7_days",
				    "recordScreens": true,
				    "anonymize": true,
				    "debugOverlay": false
				  },
				  "entryTitle": {
				    "show": true,
				    "seconds": 5.0,
				    "verdict": true,
				    "showIn": "title"
				  },
				  "waypoints": {
				    "fossil": true,
				    "color": "#FF55FF",
				    "corpse": true,
				    "corpseColor": "#55FFFF"
				  },
				  "badges": {
				    "placement": "front"
				  },
				  "mining": {
				    "readySound": true,
				    "pityAlert": true,
				    "effectAlert": true,
				    "deployableAlert": true,
				    "holdBoostAlert": true,
				    "readyTitle": true,
				    "swapDrillAlert": false,
				    "swapDrillCold": 50,
				    "goalAlert": true,
				    "cooldownAlert": true,
				    "cooldownSeconds": 30,
				    "blockEarlyEntry": false,
				    "levelUpAlert": true
				  },
				  "sounds": {
				    "ready": "pling",
				    "readyVolume": 80,
				    "hold": "bass",
				    "holdVolume": 80,
				    "pity": "bass",
				    "pityVolume": 80,
				    "effect": "bass",
				    "effectVolume": 80,
				    "deployable": "bass",
				    "deployableVolume": 80,
				    "swapDrill": "pling",
				    "swapDrillVolume": 80,
				    "goal": "pling",
				    "goalVolume": 80,
				    "cooldown": "pling",
				    "cooldownVolume": 80,
				    "levelUp": "level_up",
				    "levelUpVolume": 80
				  },
				  "looks": {
				    "look": "auto",
				    "style": "snowfall",
				    "accent": "red",
				    "snow": "light",
				    "moves": true,
				    "opacity": 85,
				    "hud": true,
				    "board": true
				  },
				  "portal": {
				    "show": true,
				    "line": true,
				    "lineColor": "#D955FFFF",
				    "lineWidth": 2,
				    "lineStyle": "solid",
				    "box": true,
				    "boxColor": "#55FFFF",
				    "boxFill": "#3355FFFF",
				    "boxWidth": 2,
				    "beam": false,
				    "beamColor": "#4055FFFF",
				    "beamHeight": 30,
				    "label": true,
				    "labelText": "\\u0026bPortal \\u0026f{distance}",
				    "labelSize": "1x",
				    "labelBacking": "#80000000",
				    "whose": "yours"
				  }
				}""", Files.readString(tmp.resolve("config.json")));
	}

	// ranges since 0.27.0-alpha.39: older files have neither key
	@TestFactory
	Stream<DynamicTest> oldFilesOpenOnTheOldRanges() {
		return OldSaves.withFile("config.json").stream().map(dir -> DynamicTest.dynamicTest(dir.getFileName().toString(), () -> {
			Path tmp = Files.createTempDirectory("old-config-range");
			Path file = tmp.resolve("config.json");
			Files.copy(dir.resolve("config.json"), file);
			JsonObject old = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
			ConfigFile config = new ConfigFile(tmp);
			config.reloadIfChanged();
			assertEquals(StatsRange.ALL_TIME, config.get().journal().statsRange(), "stats opened on all-time");
			assertEquals(StatsRange.LAST_5_SESSIONS, config.get().calculator().range(), "calculator on last 5 sessions");

			// both picked, like a click on a chip
			JournalSettings journal = config.get().journal();
			config.save(ConfigSection.JOURNAL, journal, journal.withStatsRange(StatsRange.LAST_7_DAYS));
			CalculatorSettings calculator = config.get().calculator();
			config.save(ConfigSection.CALCULATOR, calculator, calculator.withRange(StatsRange.SINCE_PATCH));
			JsonObject saved = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
			assertEquals("last_7_days", saved.getAsJsonObject("journal").get("statsRange").getAsString());
			assertEquals("since_patch", saved.getAsJsonObject("calculator").get("range").getAsString());
			// the calculator section is rewritten whole, a moved crystal key (alpha.19) is the one thing that changes
			JsonObject kept = old.deepCopy();
			// files since alpha.39 can have them, they change on purpose here
			if (kept.has("journal") && kept.getAsJsonObject("journal").has("statsRange")) kept.getAsJsonObject("journal").addProperty("statsRange", "last_7_days");
			if (kept.has("calculator") && kept.getAsJsonObject("calculator").has("range")) kept.getAsJsonObject("calculator").addProperty("range", "since_patch");
			if (kept.has("calculator") && kept.getAsJsonObject("calculator").has("typed")) {
				JsonObject typed = kept.getAsJsonObject("calculator").getAsJsonObject("typed");
				for (String key : List.copyOf(typed.keySet())) {
					if (Layouts.movedCrystalKey(key) != null) typed.remove(key);
				}
			}
			// folded titles (alpha.42 to alpha.51) come back as ids
			if (kept.has("calculator") && kept.getAsJsonObject("calculator").has("folded")) {
				JsonArray ids = new JsonArray();
				kept.getAsJsonObject("calculator").getAsJsonArray("folded").forEach(e -> ids.add(FOLDED_IDS.getOrDefault(e.getAsString(), e.getAsString())));
				kept.getAsJsonObject("calculator").add("folded", ids);
			}
			OldSaves.assertKept(kept, saved, "config", Map.of());

			ConfigFile reloaded = new ConfigFile(tmp);
			reloaded.reloadIfChanged();
			assertEquals(StatsRange.LAST_7_DAYS, reloaded.get().journal().statsRange());
			assertEquals(StatsRange.SINCE_PATCH, reloaded.get().calculator().range());
			assertEquals(config.get().journal().byDay(), reloaded.get().journal().byDay());
			assertEquals(calculator.typed(), reloaded.get().calculator().typed(), "typed numbers stay");
			assertEquals(calculator.keyLoot(), reloaded.get().calculator().keyLoot());
			assertEquals(calculator.minedShafts(), reloaded.get().calculator().minedShafts());
			assertEquals(calculator.folded(), reloaded.get().calculator().folded(), "folds stay");
			assertEquals(config.get().money(), reloaded.get().money());
		}));
	}

	private static final Map<String, String> FOLDED_IDS = Map.of("How you play", "play", "Your gear", "gear", "Your shafts", "shafts",
			"Efficiency per layout", "layouts", "Route blocks per layout", "routes", "Past shafts", "past");

	// nicks config.json + 4 panels folded by the 0.28.0-alpha.50 code, titles back then
	@Test
	void foldedTitlesComeBackAsIds() throws Exception {
		Path tmp = Files.createTempDirectory("old-config-folded");
		Path file = tmp.resolve("config.json");
		Files.copy(OldSaves.ROOT.resolve("0.28.0-alpha.50/config.json"), file);
		String before = Files.readString(file);
		ConfigFile config = new ConfigFile(tmp);
		config.reloadIfChanged();
		assertEquals(before, Files.readString(file), "loading never rewrites it");
		CalculatorSettings calculator = config.get().calculator();
		assertEquals(List.of("play", "shafts", "routes", "past"), calculator.folded());
		assertTrue(calculator.isFolded("routes"));
		assertFalse(calculator.isFolded("gear"));
		assertFalse(calculator.isFolded("layouts"));
		assertEquals(Map.of("setup", 35.0, "back_mined", 20.0), calculator.typed());

		// open past shafts, like a click
		config.save(ConfigSection.CALCULATOR, calculator, calculator.withFolded("past", false));
		JsonObject saved = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
		assertEquals("[\"play\",\"shafts\",\"routes\"]", saved.getAsJsonObject("calculator").get("folded").toString());
		JsonObject kept = JsonParser.parseString(before).getAsJsonObject();
		kept.getAsJsonObject("calculator").remove("folded");
		OldSaves.assertKept(kept, saved, "config", Map.of());
		ConfigFile reloaded = new ConfigFile(tmp);
		reloaded.reloadIfChanged();
		assertEquals(List.of("play", "shafts", "routes"), reloaded.get().calculator().folded());
		assertEquals(calculator.typed(), reloaded.get().calculator().typed());
		assertEquals(config.get().money(), reloaded.get().money());
	}

	@Test
	void rangesSaveByNameAndOddOnesFallBack(@TempDir Path tmp) throws Exception {
		Path file = tmp.resolve("config.json");
		Files.writeString(file, "{\"journal\": {\"byDay\": false, \"statsRange\": \"last_5_sessions\"},"
				+ " \"calculator\": {\"typed\": {\"spawn\": 92.0}, \"range\": \"all_time\"}}");
		ConfigFile config = new ConfigFile(tmp);
		config.reloadIfChanged();
		assertEquals(StatsRange.LAST_5_SESSIONS, config.get().journal().statsRange());
		assertEquals(StatsRange.ALL_TIME, config.get().calculator().range());
		assertFalse(byDay(config));
		assertEquals(92.0, config.get().calculator().typed().get("spawn"));
		long time = 1_000;
		// display names, a later mod's range, wrong types
		for (String odd : new String[] {"\"Since patch 0.27.3\"", "\"last_30_days\"", "3", "null", "[]", "{}", "true"}) {
			Files.writeString(file, "{\"journal\": {\"byDay\": false, \"statsRange\": " + odd + "},"
					+ " \"calculator\": {\"typed\": {\"spawn\": 92.0}, \"range\": " + odd + "}}");
			Files.setLastModifiedTime(file, FileTime.fromMillis(time += 1_000));
			config.reloadIfChanged();
			assertEquals(StatsRange.ALL_TIME, config.get().journal().statsRange(), odd);
			assertEquals(StatsRange.LAST_5_SESSIONS, config.get().calculator().range(), odd);
			assertFalse(byDay(config), odd);
			assertEquals(92.0, config.get().calculator().typed().get("spawn"), odd);
		}
	}

	// calculator is left out while default, the range alone brings it in and takes it out again
	@Test
	void calculatorRangeIsOnlyWrittenOnceItDiffers(@TempDir Path tmp) throws Exception {
		Path file = tmp.resolve("config.json");
		ConfigFile config = new ConfigFile(tmp);
		config.reloadIfChanged();
		assertFalse(Files.readString(file).contains("calculator"));
		CalculatorSettings picked = CalculatorSettings.DEFAULTS.withRange(StatsRange.LAST_7_DAYS);
		config.save(ConfigSection.CALCULATOR, CalculatorSettings.DEFAULTS, picked);
		JsonObject json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
		assertEquals("last_7_days", json.getAsJsonObject("calculator").get("range").getAsString());
		assertEquals(List.of("typed", "keyLoot", "minedShafts", "range"), List.copyOf(json.getAsJsonObject("calculator").keySet()), "new key last");
		config.save(ConfigSection.CALCULATOR, picked, CalculatorSettings.DEFAULTS);
		assertFalse(Files.readString(file).contains("calculator"));
	}

	// journal saves changed keys only
	@Test
	void statsRangeLeavesTheOtherJournalKeysAlone(@TempDir Path tmp) throws Exception {
		Path file = tmp.resolve("config.json");
		Files.writeString(file, "{\"journal\": {\"byDay\": false, \"later\": 1}}");
		ConfigFile config = new ConfigFile(tmp);
		config.reloadIfChanged();
		JournalSettings before = config.get().journal();
		config.save(ConfigSection.JOURNAL, before, before.withCoinChart(JournalSettings.ChartType.LINE));
		assertFalse(Files.readString(file).contains("statsRange"), "not written till picked");
		config.save(ConfigSection.JOURNAL, before, before.withStatsRange(StatsRange.SINCE_PATCH));
		JsonObject journal = JsonParser.parseString(Files.readString(file)).getAsJsonObject().getAsJsonObject("journal");
		assertEquals("since_patch", journal.get("statsRange").getAsString());
		assertEquals(1, journal.get("later").getAsInt());
		assertFalse(journal.get("byDay").getAsBoolean());
		assertEquals(List.of("byDay", "later", "coinChart", "statsRange"), List.copyOf(journal.keySet()));
	}

	// tracking times since 0.30.0-alpha.5: missing or odd = the old constants, a change comes back
	@Test
	void trackingTimesDefaultToTheOldConstants(@TempDir Path tmp) throws Exception {
		assertEquals(TrackingTimes.DEFAULTS, JournalSettings.DEFAULTS.tracking());
		assertEquals(new TrackingTimes(Pauses.SPAWN_DELAY_MILLIS, Breaks.BREAK_MILLIS, Journal.SESSION_GAP_MILLIS), TrackingTimes.DEFAULTS);
		assertEquals(new TrackingTimes(10_000, 120_000, 900_000), TrackingTimes.DEFAULTS);
		Path file = tmp.resolve("config.json");
		Files.writeString(file, "{\"journal\": {\"byDay\": true}}");
		ConfigFile config = new ConfigFile(tmp);
		config.reloadIfChanged();
		JournalSettings before = config.get().journal();
		assertEquals(TrackingTimes.DEFAULTS, before.tracking());
		config.save(ConfigSection.JOURNAL, before, before.withPauseSeconds(5).withBreakSeconds(45).withSessionMinutes(30));
		ConfigFile reloaded = new ConfigFile(tmp);
		reloaded.reloadIfChanged();
		assertEquals(new TrackingTimes(5_000, 45_000, 30 * 60_000), reloaded.get().journal().tracking());
		assertTrue(reloaded.get().journal().byDay());

		Files.writeString(file, "{\"journal\": {\"pauseSeconds\": 2, \"breakSeconds\": 601, \"sessionMinutes\": \"x\"}}");
		ConfigFile odd = new ConfigFile(tmp);
		odd.reloadIfChanged();
		assertEquals(TrackingTimes.DEFAULTS, odd.get().journal().tracking());
		Files.writeString(file, "{\"journal\": {\"pauseSeconds\": 7.5, \"breakSeconds\": 30, \"sessionMinutes\": 60}}");
		ConfigFile edges = new ConfigFile(tmp);
		edges.reloadIfChanged();
		assertEquals(new TrackingTimes(10_000, 30_000, 60 * 60_000), edges.get().journal().tracking());
	}

	// pauseAtSpawn since 0.28.0-alpha.7: missing = on, only written once off
	@Test
	void pauseAtSpawnIsOnTillTurnedOff(@TempDir Path tmp) throws Exception {
		Path file = tmp.resolve("config.json");
		Files.writeString(file, "{\"journal\": {\"byDay\": false}}");
		ConfigFile config = new ConfigFile(tmp);
		config.reloadIfChanged();
		JournalSettings before = config.get().journal();
		assertTrue(before.pauseAtSpawn());
		config.save(ConfigSection.JOURNAL, before, before.withCoinChart(JournalSettings.ChartType.LINE));
		assertFalse(Files.readString(file).contains("pauseAtSpawn"), "not written while on");
		JournalSettings now = config.get().journal();
		config.save(ConfigSection.JOURNAL, now, now.withPauseAtSpawn(false));
		ConfigFile reloaded = new ConfigFile(tmp);
		reloaded.reloadIfChanged();
		assertFalse(reloaded.get().journal().pauseAtSpawn());
		assertFalse(reloaded.get().journal().byDay());
	}

	// mining as 0.28.2-alpha.2 to 0.28.3-alpha.1 wrote it, no pityAlert yet. no real file has it (only changed keys)
	@Test
	void miningWithoutPityAlert(@TempDir Path tmp) throws Exception {
		Path file = tmp.resolve("config.json");
		String before = "{\n  \"mining\": {\n    \"readySound\": false\n  }\n}";
		Files.writeString(file, before);
		ConfigFile config = new ConfigFile(tmp);
		config.reloadIfChanged();
		assertEquals(before, Files.readString(file), "loading never rewrites it");
		MiningSettings mining = config.get().mining();
		assertFalse(mining.isReadyAlert());
		assertTrue(mining.isPityAlert());
		config.save(ConfigSection.MINING, mining, mining.withPityAlert(false));
		ConfigFile reloaded = new ConfigFile(tmp);
		reloaded.reloadIfChanged();
		assertFalse(reloaded.get().mining().isReadyAlert(), "ready sound kept");
		assertFalse(reloaded.get().mining().isPityAlert());
	}

	// mining as 0.31 wrote it, no cooldown keys yet
	@Test
	void miningWithoutCooldown(@TempDir Path tmp) throws Exception {
		Path file = tmp.resolve("config.json");
		Files.writeString(file, "{\n  \"mining\": {\n    \"swapDrillAlert\": true,\n    \"swapDrillCold\": 35\n  }\n}");
		ConfigFile config = new ConfigFile(tmp);
		config.reloadIfChanged();
		MiningSettings mining = config.get().mining();
		assertTrue(mining.isCooldownAlert());
		assertEquals(30, mining.cooldownSeconds());
		assertFalse(mining.isBlockEarlyEntry());
		config.save(ConfigSection.MINING, mining, mining.withBlockEarlyEntry(true).withCooldownSeconds(40));
		ConfigFile reloaded = new ConfigFile(tmp);
		reloaded.reloadIfChanged();
		assertEquals(35, reloaded.get().mining().swapDrillCold(), "old keys kept");
		assertTrue(reloaded.get().mining().isBlockEarlyEntry());
		assertEquals(40, reloaded.get().mining().cooldownSeconds());
		JsonObject saved = JsonParser.parseString(Files.readString(file)).getAsJsonObject().getAsJsonObject("mining");
		assertFalse(saved.has("cooldownAlert"), "only changed keys written");
	}

	// 0.30.0-alpha.26 file has no skills section or levelUpAlert yet
	@Test
	void skillsFromAnOlderFile(@TempDir Path tmp) throws Exception {
		Path file = tmp.resolve("config.json");
		Files.copy(Path.of("src/test/resources/old-saves/0.30.0-alpha.26/config.json"), file);
		ConfigFile config = new ConfigFile(tmp);
		config.reloadIfChanged();
		assertNull(config.get().skills().miningTotal());
		assertTrue(config.get().mining().isLevelUpAlert());
		assertEquals("file:perfect-fart.ogg", config.get().sounds().swapDrill(), "old sounds kept");
		assertEquals("level_up", config.get().sounds().levelUp());
		config.save(ConfigSection.SKILLS, config.get().skills(), config.get().skills().withMiningTotal(622_721_426L));
		ConfigFile reloaded = new ConfigFile(tmp);
		reloaded.reloadIfChanged();
		assertEquals(622_721_426L, reloaded.get().skills().miningTotal());
		assertEquals(50, reloaded.get().mining().swapDrillCold(), "old keys kept");
		List<String> keys = List.copyOf(JsonParser.parseString(Files.readString(file)).getAsJsonObject().keySet());
		assertEquals("skills", keys.getLast(), "new section last");
		Files.writeString(file, "{\n  \"skills\": {\n    \"miningTotal\": -5\n  }\n}");
		ConfigFile broken = new ConfigFile(tmp);
		broken.reloadIfChanged();
		assertNull(broken.get().skills().miningTotal());
	}

	// made up file, how 0.30.0-beta.1 and 2 wrote it: level 60 short past 60
	@Test
	void miningXpFromBeta2(@TempDir Path tmp) throws Exception {
		Path file = tmp.resolve("config.json");
		Files.writeString(file, "{\n  \"skills\": {\n    \"miningXp\": 511049001\n  }\n}");
		ConfigFile config = new ConfigFile(tmp);
		config.reloadIfChanged();
		assertNull(config.get().skills().miningTotal());
		assertEquals(622_721_426L, config.get().skills().total());
		assertNull(new SkillSettings(50_000_000L, null).total(), "under 60 or maxed, cant tell");
		config.save(ConfigSection.SKILLS, config.get().skills(), config.get().skills().withMiningTotal(622_721_426L));
		JsonObject skills = JsonParser.parseString(Files.readString(file)).getAsJsonObject().getAsJsonObject("skills");
		assertEquals(511_049_001L, skills.get("miningXp").getAsLong(), "old value kept");
		assertEquals(622_721_426L, skills.get("miningTotal").getAsLong());
	}

	// mining as 0.29.0 wrote it, no swap drill keys yet
	@Test
	void miningWithoutSwapDrill(@TempDir Path tmp) throws Exception {
		Path file = tmp.resolve("config.json");
		Files.writeString(file, "{\n  \"mining\": {\n    \"readySound\": false\n  }\n}");
		ConfigFile config = new ConfigFile(tmp);
		config.reloadIfChanged();
		MiningSettings mining = config.get().mining();
		assertFalse(mining.isSwapDrillAlert());
		assertEquals(50, mining.swapDrillCold());
		config.save(ConfigSection.MINING, mining, mining.withSwapDrillAlert(true).withSwapDrillCold(35));
		ConfigFile reloaded = new ConfigFile(tmp);
		reloaded.reloadIfChanged();
		assertFalse(reloaded.get().mining().isReadyAlert(), "ready sound kept");
		assertTrue(reloaded.get().mining().isSwapDrillAlert());
		assertEquals(35, reloaded.get().mining().swapDrillCold());
		assertEquals(50, new MiningSettings(null, null, null, null, null, null, null, 500).repaired().swapDrillCold(), "out of range = default");
	}

	// money as 0.30.0-alpha.6 to alpha.16 wrote it, typed consumable prices since gone
	@Test
	void moneyWithOldTypedPrices(@TempDir Path tmp) throws Exception {
		Path file = tmp.resolve("config.json");
		Files.writeString(file, "{\n  \"money\": {\n    \"ownMetal\": \"dont_count\",\n    \"flaskPrice\": 120000.0,\n    \"coldPotionPrice\": 0.0\n  }\n}");
		ConfigFile config = new ConfigFile(tmp);
		config.reloadIfChanged();
		MoneySettings money = config.get().money();
		assertEquals(MoneySettings.OwnMetal.DONT_COUNT, money.ownMetal());
		config.save(ConfigSection.MONEY, money, money.withOwnMetal(MoneySettings.OwnMetal.INSTA_BUY));
		ConfigFile reloaded = new ConfigFile(tmp);
		reloaded.reloadIfChanged();
		assertEquals(MoneySettings.OwnMetal.INSTA_BUY, reloaded.get().money().ownMetal());
		assertTrue(Files.readString(file).contains("\"flaskPrice\": 120000.0"), "old key kept");
	}

	// "plate" since 0.32. an older jar reads a tier it doesnt know as null = enchanted, same as "copper" here,
	// and a money save there keeps the key (ConfigFile unchanged since)
	@Test
	void metalTierFromANewerJar(@TempDir Path tmp) throws Exception {
		Path file = tmp.resolve("config.json");
		Files.writeString(file, "{\n  \"money\": {\n    \"metalTier\": \"copper\"\n  }\n}");
		ConfigFile config = new ConfigFile(tmp);
		config.reloadIfChanged();
		MoneySettings money = config.get().money();
		assertEquals(MoneySettings.MetalTier.ENCHANTED, money.metalTier());
		config.save(ConfigSection.MONEY, money, money.withBazaarTax(1.25));
		assertTrue(Files.readString(file).contains("\"metalTier\": \"copper\""), "newer tier kept");

		Files.writeString(file, "{\n  \"money\": {\n    \"metalTier\": \"plate\"\n  }\n}");
		ConfigFile plate = new ConfigFile(tmp);
		plate.reloadIfChanged();
		assertEquals(MoneySettings.MetalTier.PLATE, plate.get().money().metalTier());
		assertEquals(MoneySettings.MetalTier.RAW, plate.get().money().withIronman(true).metalTierUsed());
	}

	// mining as 0.28.4-alpha.2 wrote it, no deployableAlert yet
	@Test
	void miningWithoutDeployableAlert(@TempDir Path tmp) throws Exception {
		Path file = tmp.resolve("config.json");
		String before = "{\n  \"mining\": {\n    \"readySound\": true,\n    \"pityAlert\": true,\n    \"effectAlert\": false\n  }\n}";
		Files.writeString(file, before);
		ConfigFile config = new ConfigFile(tmp);
		config.reloadIfChanged();
		assertEquals(before, Files.readString(file), "loading never rewrites it");
		MiningSettings mining = config.get().mining();
		assertFalse(mining.isEffectAlert());
		assertTrue(mining.isDeployableAlert());
		config.save(ConfigSection.MINING, mining, mining.withDeployableAlert(false));
		ConfigFile reloaded = new ConfigFile(tmp);
		reloaded.reloadIfChanged();
		assertFalse(reloaded.get().mining().isEffectAlert(), "effect kept");
		assertFalse(reloaded.get().mining().isDeployableAlert());
	}

	// mining as 0.28.3-alpha.2 to 0.28.4-alpha.1 wrote it, no effectAlert yet
	@Test
	void miningWithoutEffectAlert(@TempDir Path tmp) throws Exception {
		Path file = tmp.resolve("config.json");
		String before = "{\n  \"mining\": {\n    \"pityAlert\": false\n  }\n}";
		Files.writeString(file, before);
		ConfigFile config = new ConfigFile(tmp);
		config.reloadIfChanged();
		assertEquals(before, Files.readString(file), "loading never rewrites it");
		MiningSettings mining = config.get().mining();
		assertFalse(mining.isPityAlert());
		assertTrue(mining.isEffectAlert());
		config.save(ConfigSection.MINING, mining, mining.withEffectAlert(false));
		ConfigFile reloaded = new ConfigFile(tmp);
		reloaded.reloadIfChanged();
		assertFalse(reloaded.get().mining().isPityAlert(), "pity kept");
		assertFalse(reloaded.get().mining().isEffectAlert());
	}

	// a section gson cant read keeps its last values, the others still load
	@Test
	void brokenMoneyStillLoadsJournalAndSummary(@TempDir Path tmp) throws Exception {
		Files.writeString(tmp.resolve("config.json"),
				"{\"money\": {\"ironman\": 1}, \"journal\": {\"byDay\": false}, \"summary\": {\"show\": \"chat\"}}");
		ConfigFile config = new ConfigFile(tmp);
		config.reloadIfChanged();
		assertEquals(MoneySettings.DEFAULTS, config.get().money());
		assertFalse(byDay(config));
		assertEquals(SummarySettings.Show.CHAT, config.get().summary().show());
	}

	@Test
	void brokenSummaryKeepsMoneyAndJournal(@TempDir Path tmp) throws Exception {
		Files.writeString(tmp.resolve("config.json"),
				"{\"money\": {\"gemTier\": \"fine\"}, \"journal\": {\"byDay\": false}, \"summary\": {\"seconds\": \"1,5\"}}");
		ConfigFile config = new ConfigFile(tmp);
		config.reloadIfChanged();
		assertEquals(MoneySettings.GemTier.FINE, config.get().money().gemTier());
		assertFalse(byDay(config));
		assertEquals(SummarySettings.DEFAULTS, config.get().summary());
	}

	// by day read by hand, odd = default, the rest still loads
	@Test
	void oddJournalNeverFailsTheLoad(@TempDir Path tmp) throws Exception {
		Path file = tmp.resolve("config.json");
		ConfigFile config = new ConfigFile(tmp);
		long time = 1_000;
		for (String journal : new String[] {"5", "[]", "null", "{}", "{\"byDay\": null}", "{\"byDay\": []}", "{\"byDay\": {}}"}) {
			Files.writeString(file, "{\"journal\": " + journal + ", \"summary\": {\"show\": \"chat\"}}");
			Files.setLastModifiedTime(file, FileTime.fromMillis(time += 1_000));
			config.set(ConfigSection.JOURNAL, JournalSettings.DEFAULTS.withByDay(true));
			config.set(ConfigSection.SUMMARY, SummarySettings.DEFAULTS);
			config.reloadIfChanged();
			assertFalse(byDay(config), journal);
			assertEquals(SummarySettings.Show.CHAT, config.get().summary().show(), journal);
		}
		for (String off : new String[] {"1", "\"yes\"", "false"}) {
			Files.writeString(file, "{\"journal\": {\"byDay\": " + off + "}}");
			Files.setLastModifiedTime(file, FileTime.fromMillis(time += 1_000));
			config.reloadIfChanged();
			assertFalse(byDay(config), off);
		}
		Files.writeString(file, "{\"journal\": {\"byDay\": \"true\"}}");
		Files.setLastModifiedTime(file, FileTime.fromMillis(time += 1_000));
		config.reloadIfChanged();
		assertTrue(byDay(config));
	}

	@Test
	void noSummaryInOldFiles(@TempDir Path tmp) throws Exception {
		Files.writeString(tmp.resolve("config.json"), "{\"money\": {\"gemTier\": \"fine\"}}");
		ConfigFile config = new ConfigFile(tmp);
		config.reloadIfChanged();
		assertEquals(SummarySettings.DEFAULTS, config.get().summary());
		assertTrue(config.get().summary().show().toast());
		assertFalse(config.get().summary().show().chat());
	}
}
