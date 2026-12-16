package dev.skysurveyor.settings;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.skysurveyor.OldSaves;
import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.money.ItemIds;
import dev.skysurveyor.money.ItemPrice;
import dev.skysurveyor.money.ItemRules;
import dev.skysurveyor.money.ItemRules.Rule;
import dev.skysurveyor.money.ItemRules.Sell;
import dev.skysurveyor.money.PriceRules;
import dev.skysurveyor.money.ShaftValue.Part;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

// money.itemRules in config.json (Docs/suggestions-0.31-design.md s4)
class ItemRulesConfigTest {
	private static final Path NICK = OldSaves.ROOT.resolve("0.30.0-alpha.28/config.json");

	private static JsonObject file(Path tmp) throws Exception {
		return JsonParser.parseString(Files.readString(tmp.resolve("config.json"))).getAsJsonObject();
	}

	private static ConfigFile load(Path tmp) {
		ConfigFile config = new ConfigFile(tmp);
		config.reloadIfChanged();
		return config;
	}

	// nicks real file: rules in as the last money key, out again when the last one follows
	@Test
	void roundTripOnNicksFile(@TempDir Path tmp) throws Exception {
		Files.copy(NICK, tmp.resolve("config.json"));
		JsonObject before = file(tmp);
		ConfigFile config = load(tmp);
		MoneySettings plain = config.get().money();
		assertNull(plain.itemRules());

		ItemRules rules = ItemRules.NONE.withSell(ItemRules.part(Part.MINED), Sell.SELL_OFFER).withCount("GLOSSY_GEMSTONE", false);
		MoneySettings ruled = plain.withItemRules(rules);
		config.save(ConfigSection.MONEY, plain, ruled);
		JsonObject money = file(tmp).getAsJsonObject("money");
		assertEquals("itemRules", List.copyOf(money.keySet()).getLast(), "last key of money");
		assertEquals(JsonParser.parseString("{\"part:mined\": {\"sell\": \"sell_offer\"}, \"GLOSSY_GEMSTONE\": {\"count\": false}}"),
				money.get("itemRules"));
		assertEquals(ruled, load(tmp).get().money(), "comes back");

		JsonObject withoutRules = file(tmp);
		withoutRules.getAsJsonObject("money").remove("itemRules");
		assertEquals(before, withoutRules, "nothing else changed");

		MoneySettings fewer = ruled.withItemRules(rules.withSell(ItemRules.part(Part.MINED), null));
		config.save(ConfigSection.MONEY, ruled, fewer);
		assertEquals(JsonParser.parseString("{\"GLOSSY_GEMSTONE\": {\"count\": false}}"), file(tmp).getAsJsonObject("money").get("itemRules"));
		config.save(ConfigSection.MONEY, fewer, fewer.withItemRules(ItemRules.NONE));
		assertEquals(before, file(tmp), "last rule gone = the file as it was");
	}

	@Test
	void badValuesReadAsFollow(@TempDir Path tmp) throws Exception {
		Files.writeString(tmp.resolve("config.json"), """
				{"money": {"sellPrice": "sell_offer", "itemRules": {
				  "part:mined": {"sell": "x"},
				  "GLOSSY_GEMSTONE": {"count": "no"},
				  "part:glossy": {"sell": "npc", "count": 0},
				  "gem:jade": "npc",
				  "ENCHANTED_GLACITE": {"sell": 3, "count": false}
				}}}
				""");
		ConfigFile config = load(tmp);
		assertTrue(config.readCleanly(), "never a broken money section");
		MoneySettings money = config.get().money();
		assertEquals(MoneySettings.SellPrice.SELL_OFFER, money.sellPrice());
		assertEquals(Map.of("part:glossy", new Rule(Sell.NPC, null), "ENCHANTED_GLACITE", new Rule(null, false)), money.rules().rules());

		Files.writeString(tmp.resolve("config.json"), "{\"money\": {\"gemTier\": \"fine\", \"itemRules\": \"oops\"}}");
		ConfigFile odd = load(tmp);
		assertTrue(odd.readCleanly());
		assertNull(odd.get().money().itemRules());
		assertEquals(MoneySettings.GemTier.FINE, odd.get().money().gemTier());
	}

	// a newer versions part or gem: kept in the file, never asked
	@Test
	void unknownKeysKeptAndIgnored(@TempDir Path tmp) throws Exception {
		Files.writeString(tmp.resolve("config.json"), """
				{"money": {"itemRules": {"part:lava": {"count": false}, "gem:unobtainium": {"sell": "npc"}, "metal:mithril": {"count": false}}}}
				""");
		ConfigFile config = load(tmp);
		MoneySettings money = config.get().money();
		assertEquals(3, money.rules().rules().size());
		// made up price, only the rule matters
		Map<String, ItemPrice> prices = Map.of("FLAWLESS_JADE_GEM", new ItemPrice(80.0, 160.0, null));
		PriceRules rules = new PriceRules(prices::get, money, ItemIds.bundled(Map.of()), TextPatterns.defaults());
		PriceRules none = new PriceRules(prices::get, MoneySettings.DEFAULTS, ItemIds.bundled(Map.of()), TextPatterns.defaults());
		for (Part part : Part.values()) assertTrue(rules.counts(part, "gem:jade"));
		assertEquals(none.gemPerFine(Part.MINED, "Jade"), rules.gemPerFine(Part.MINED, "Jade"));

		MoneySettings more = money.withItemRules(money.rules().withCount("GLOSSY_GEMSTONE", false));
		config.save(ConfigSection.MONEY, money, more);
		JsonObject saved = file(tmp).getAsJsonObject("money").getAsJsonObject("itemRules");
		assertEquals(List.of("part:lava", "gem:unobtainium", "metal:mithril", "GLOSSY_GEMSTONE"), List.copyOf(saved.keySet()));
		assertFalse(saved.getAsJsonObject("gem:unobtainium").has("count"));
		assertEquals(more, load(tmp).get().money());
	}

	// settings reset all takes the panel's rules too, like the portal look
	@Test
	void resetAllTakesTheRules() {
		Settings ruled = Settings.DEFAULTS.withMoney(MoneySettings.DEFAULTS.withItemRules(ItemRules.NONE.withCount("GLOSSY_GEMSTONE", false)));
		assertFalse(SettingsList.allDefault(ruled));
		assertTrue(SettingsList.resetAll(ruled).money().rules().isEmpty());
		assertTrue(SettingsList.allDefault(SettingsList.resetAll(ruled)));
	}
}
