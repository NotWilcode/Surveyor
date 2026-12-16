package dev.skysurveyor.money;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.Gson;
import org.junit.jupiter.api.Test;

import dev.skysurveyor.data.Ladder;
import dev.skysurveyor.detection.CorpseLoot;
import dev.skysurveyor.detection.ItemCount;
import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.journal.EntryBuilder;
import dev.skysurveyor.journal.FossilYield;
import dev.skysurveyor.journal.GemYield;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.journal.MetalYield;
import dev.skysurveyor.journal.SummaryText;
import dev.skysurveyor.money.ItemRules.Sell;
import dev.skysurveyor.money.ShaftValue.Line;
import dev.skysurveyor.money.ShaftValue.Part;
import dev.skysurveyor.settings.MoneySettings;
import dev.skysurveyor.settings.MoneySettings.Crystals;
import dev.skysurveyor.settings.MoneySettings.GemTier;
import dev.skysurveyor.settings.MoneySettings.MetalTier;
import dev.skysurveyor.settings.MoneySettings.OldShafts;
import dev.skysurveyor.settings.MoneySettings.SellPrice;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

// made up round prices, worked by hand
class ShaftValueTest {
	private static final double TAX = 1 - 1.125 / 100;
	private static final Map<String, ItemPrice> PRICES = Map.ofEntries(
			Map.entry("FLAWLESS_JADE_GEM", bz(2_400_000, 2_600_000)),
			Map.entry("FINE_JADE_GEM", bz(28_000, 30_000)),
			Map.entry("FLAWLESS_ONYX_GEM", bz(2_000_000, 2_200_000)),
			Map.entry("PERFECT_JADE_GEM", bz(15_000_000, 16_000_000)),
			Map.entry("GOBLIN_EGG", bz(3_000, 4_000)),
			Map.entry("ENCHANTED_TUNGSTEN", bz(10_000, 11_000)),
			Map.entry("SUSPICIOUS_SCRAP", bz(140_000, 146_000)),
			Map.entry("TUNGSTEN_KEY", bz(2_600_000, 2_800_000)),
			Map.entry("UMBER_KEY", bz(2_900_000, 3_000_000)),
			Map.entry("REFINED_UMBER", bz(2_400_000, 2_500_000)),
			Map.entry("MATCH_STICKS", bz(30, 900)),
			Map.entry("GLOSSY_GEMSTONE", bz(50_000, 55_000)),
			Map.entry("CAGED_WISP", new ItemPrice(null, null, 60_000_000.0)),
			// no buy orders, like redstone on 2026-11-12
			Map.entry("REDSTONE", new ItemPrice(null, 4.0, null, 1.0)),
			Map.entry("PIXIE_DUST", new ItemPrice(null, null, null, 5.0)));
	private static final ItemIds IDS = ItemIds.bundled(Map.of("Glossy Gemstone", "GLOSSY_GEMSTONE", "Redstone Dust", "REDSTONE",
			"Pixie Dust", "PIXIE_DUST"));
	private static final TextPatterns PATTERNS = TextPatterns.defaults();

	private static ItemPrice bz(double buyOrder, double sellOffer) {
		return new ItemPrice(buyOrder, sellOffer, null);
	}

	// 800 flawed = 10 fine jade
	private static JournalEntry entry() {
		List<CorpseLoot> loots = List.of(
				new CorpseLoot("Lapis", false, List.of(new ItemCount("Flawed Onyx Gemstone", 20), new ItemCount("Goblin Egg", 4)), 5_000),
				new CorpseLoot("Tungsten", false, List.of(new ItemCount("Enchanted Tungsten", 8), new ItemCount("Caged Wisp", 1)), 9_000));
		Map<String, Long> other = new HashMap<>();
		other.put("Rough Sapphire Gemstone", 6_400L);
		other.put("Glossy Gemstone", 2L);
		return EntryBuilder.entry().durationMillis(600_000).exitPowder(1_000).loots(loots).campfiresAt(List.of(300_000L))
				.scrapFound(2).gems(new GemYield("Jade", 0, 800, 0, 0, 0)).crystals(List.of("Jade Crystal")).otherDrops(other)
				.build();
	}

	private static ShaftValue value(MoneySettings settings) {
		return ShaftValue.of(entry(), PRICES::get, settings, IDS, PATTERNS);
	}

	@Test
	void everyPartByHand() {
		ShaftValue value = value(MoneySettings.DEFAULTS);
		// 10 fine = 1/8 flawless
		assertEquals(300_000 * TAX, value.total(Part.MINED), 1e-6);
		// glossy own row, rough sapphire has no flawless price
		assertEquals(100_000 * TAX, value.total(Part.GLOSSY), 1e-6);
		assertEquals(0, value.total(Part.OTHER), 1e-6);
		// 20 flawed onyx = 1/4 fine = 6,250, eggs 12k, tungsten 80k taxed, wisp = lowest bin w/o tax
		assertEquals((6_250 + 12_000 + 80_000) * TAX + 60_000_000, value.total(Part.CORPSES), 1e-6);
		assertEquals(280_000 * TAX, value.total(Part.SCRAP), 1e-6);
		// 15M perfect - 5 x 2.4M flawless
		assertEquals(3_000_000 * TAX, value.total(Part.CRYSTALS), 1e-6);
		// insta-buy, no tax
		assertEquals(-2_800_000, value.total(Part.KEYS), 1e-6);
		// refined umber + 16 match-sticks at insta-buy
		assertEquals(-(2_500_000 + 16 * 900), value.total(Part.CAMPFIRES), 1e-6);
		assertEquals(58_421_344.6875, value.net(), 1e-6);

		assertEquals(List.of(new Line(Part.OTHER, "Rough Sapphire Gemstone", 6_400, null)), value.unpriced());
		assertEquals(new Line(Part.MINED, "Flawless Jade Gemstone", 0.125, 300_000 * TAX), value.lines().getFirst());
	}

	@Test
	void eachCorpseOnItsOwn() {
		ShaftValue value = value(MoneySettings.DEFAULTS);
		assertEquals(List.of("Lapis", "Tungsten"), value.corpses().stream().map(ShaftValue.CorpseValue::type).toList());
		ShaftValue.CorpseValue lapis = value.corpses().get(0);
		assertEquals((6_250 + 12_000) * TAX, lapis.loot(), 1e-6);
		assertEquals(0, lapis.key(), "lapis needs no key");
		ShaftValue.CorpseValue tungsten = value.corpses().get(1);
		assertEquals(80_000 * TAX + 60_000_000, tungsten.loot(), 1e-6);
		assertEquals(-2_800_000, tungsten.key(), 1e-6);
		assertEquals(value.total(Part.CORPSES) + value.total(Part.KEYS), lapis.net() + tungsten.net(), 1e-6);
		assertEquals(0, lapis.unpriced() + tungsten.unpriced());

		Map<String, ItemPrice> noKey = new HashMap<>(PRICES);
		noKey.remove("TUNGSTEN_KEY");
		noKey.remove("GOBLIN_EGG");
		ShaftValue missing = ShaftValue.of(entry(), noKey::get, MoneySettings.DEFAULTS, IDS, PATTERNS);
		assertEquals(1, missing.corpses().get(0).unpriced(), "goblin eggs");
		assertEquals(1, missing.corpses().get(1).unpriced(), "the key");
		assertEquals(0, missing.corpses().get(1).key());
	}

	@Test
	void settingsChangeTheValue() {
		MoneySettings fine = MoneySettings.DEFAULTS.withGemTier(GemTier.FINE);
		assertEquals(280_000 * TAX, value(fine).total(Part.MINED), 1e-6);
		assertTrue(value(fine).unpriced().stream().anyMatch(l -> l.item().equals("Flawed Onyx Gemstone")), "no fine onyx price");

		MoneySettings offer = new MoneySettings(SellPrice.SELL_OFFER, GemTier.FLAWLESS, 1.125, OldShafts.THAT_DAY,
				Crystals.PERFECT_MINUS_FLAWLESS, false, MetalTier.ENCHANTED, MoneySettings.OwnMetal.INSTA_BUY);
		assertEquals(325_000 * TAX, value(offer).total(Part.MINED), 1e-6);
		assertEquals(-2_800_000, value(offer).total(Part.KEYS), 1e-6, "keys stay insta-buy");

		MoneySettings noTax = new MoneySettings(SellPrice.INSTA_SELL, GemTier.FLAWLESS, 0.0, OldShafts.THAT_DAY,
				Crystals.ZERO, false, MetalTier.ENCHANTED, MoneySettings.OwnMetal.INSTA_BUY);
		assertEquals(300_000, value(noTax).total(Part.MINED), 1e-6);
		assertEquals(0, value(noTax).total(Part.CRYSTALS), 1e-6);
		assertFalse(value(noTax).unpriced().stream().anyMatch(l -> l.part() == Part.CRYSTALS));
	}

	@Test
	void npcPriceOnlyWhenNothingElse() {
		JournalEntry e = entry();
		Map<String, Long> drops = Map.of("Redstone Dust", 100L, "Pixie Dust", 2L);
		JournalEntry withDrops = EntryBuilder.from(e).loots(List.of()).campfiresAt(List.of()).scrapFound(0).gems(null)
				.crystals(List.of()).otherDrops(drops).build();
		ShaftValue value = ShaftValue.of(withDrops, PRICES::get, MoneySettings.DEFAULTS, IDS, PATTERNS);
		// npc, no bazaar tax
		assertEquals(100 + 10, value.total(Part.OTHER), 1e-6);
		MoneySettings offer = new MoneySettings(SellPrice.SELL_OFFER, GemTier.FLAWLESS, 1.125, OldShafts.THAT_DAY,
				Crystals.ZERO, false, MetalTier.ENCHANTED, MoneySettings.OwnMetal.INSTA_BUY);
		assertEquals(400 * TAX + 10, ShaftValue.of(withDrops, PRICES::get, offer, IDS, PATTERNS).total(Part.OTHER), 1e-6);
	}

	@Test
	void savedPricesWinOverToday() {
		JournalEntry entry = entry();
		Map<String, ItemPrice> saved = ShaftValue.snapshot(entry, PRICES::get, MoneySettings.DEFAULTS.withCrystals(Crystals.ZERO), IDS, PATTERNS);
		// both gem tiers + perfect even w/ crystals off, nothing the shaft didnt use
		for (String id : List.of("FINE_JADE_GEM", "FLAWLESS_JADE_GEM", "PERFECT_JADE_GEM", "FLAWLESS_ONYX_GEM", "TUNGSTEN_KEY",
				"REFINED_UMBER", "MATCH_STICKS", "SUSPICIOUS_SCRAP", "GOBLIN_EGG", "ENCHANTED_TUNGSTEN", "CAGED_WISP",
				"GLOSSY_GEMSTONE")) {
			assertTrue(saved.containsKey(id), id);
		}
		assertFalse(saved.containsKey("UMBER_KEY"));
		assertEquals(12, saved.size());

		Map<String, ItemPrice> older = Map.of("FLAWLESS_JADE_GEM", bz(4_000_000, 4_100_000));
		ShaftValue value = ShaftValue.of(entry, ShaftValue.layered(older, PRICES::get), MoneySettings.DEFAULTS, IDS, PATTERNS);
		assertEquals(500_000 * TAX, value.total(Part.MINED), 1e-6);
		assertEquals(-2_800_000, value.total(Part.KEYS), 1e-6, "missing from saved = todays");
	}

	@Test
	void oldEntriesGuessOtherDrops() {
		JournalEntry e = entry();
		Map<String, Long> sacks = Map.of("Rough Jade Gemstone", 1_000L, "Flawed Onyx Gemstone", 20L, "Glossy Gemstone", 2L);
		JournalEntry old = EntryBuilder.from(e).sacksAdded(sacks).crystals(null).otherDrops(null).build();
		ShaftValue value = ShaftValue.of(old, PRICES::get, MoneySettings.DEFAULTS, IDS, PATTERNS);
		assertEquals(List.of(new Line(Part.GLOSSY, "Glossy Gemstone", 2, 100_000 * TAX)),
				value.lines().stream().filter(l -> l.part() == Part.GLOSSY).toList());
		assertTrue(value.lines().stream().noneMatch(l -> l.part() == Part.CRYSTALS));
	}

	@Test
	void oldEntriesDropSupercraftInputs() {
		JournalEntry e = entry();
		// 160 glacite supercrafted into 1 enchanted, made up counts
		Map<String, Long> added = Map.of("Glacite", 160L, "Enchanted Glacite", 1L, "Glossy Gemstone", 2L);
		Map<String, Long> removed = Map.of("Glacite", 160L);
		JournalEntry old = EntryBuilder.from(e).loots(List.of()).sacksAdded(added).sacksRemoved(removed).crystals(null)
				.otherDrops(null).build();
		assertEquals(Map.of("Enchanted Glacite", 1L, "Glossy Gemstone", 2L), ShaftValue.otherDrops(old, PATTERNS));
	}

	@Test
	void onlyGemCrystalsUseTheCrystalSetting() {
		JournalEntry e = entry();
		// made up item + price
		ItemIds ids = ItemIds.bundled(Map.of("Frozen Crystal", "FROZEN_CRYSTAL"));
		Map<String, ItemPrice> prices = new HashMap<>(PRICES);
		prices.put("FROZEN_CRYSTAL", bz(1_000, 1_100));
		JournalEntry withDrops = EntryBuilder.from(e).loots(List.of()).campfiresAt(List.of()).scrapFound(0).gems(null)
				.crystals(List.of()).otherDrops(Map.of("Frozen Crystal", 3L)).build();
		MoneySettings zero = MoneySettings.DEFAULTS.withCrystals(Crystals.ZERO);
		assertEquals(3_000 * TAX, ShaftValue.of(withDrops, prices::get, zero, ids, PATTERNS).total(Part.OTHER), 1e-6);
	}

	@Test
	void snapshotsNeedFreshBazaarPrices() {
		long at = 1_000_000_000L;
		PriceBook bazaar = PriceBook.EMPTY.withBazaar(Map.of("FINE_JADE_GEM", bz(28_000, 30_000)), at);
		assertTrue(LiveMoney.freshForSnapshot(bazaar, at + 30 * 60_000L));
		assertFalse(LiveMoney.freshForSnapshot(bazaar, at + LiveMoney.SNAPSHOT_MAX_AGE + 1), "refresh failed, cached prices");
		assertFalse(LiveMoney.freshForSnapshot(PriceBook.EMPTY.withBins(Map.of("CAGED_WISP", 60_000_000.0), at), at),
				"no bazaar = gems at npc price");
		assertFalse(LiveMoney.freshForSnapshot(PriceBook.EMPTY, at));
	}

	// bins down for days: cached bin isnt saved as that days price
	@Test
	void snapshotsLeaveOldBinsOut() {
		long at = 1_000_000_000L;
		long end = at + 3 * 24 * 60 * 60_000L + 60_000;
		// made up npc prices, live book gets them from the item list
		PriceBook book = PriceBook.EMPTY.withBins(Map.of("CAGED_WISP", 60_000_000.0, "FINE_JADE_GEM", 1.0), at)
				.withBazaar(Map.of("FINE_JADE_GEM", bz(28_000, 30_000)), at + 3 * 24 * 60 * 60_000L)
				.withNpc(Map.of("CAGED_WISP", 50_000.0, "FINE_JADE_GEM", 3_000.0));
		ShaftValue.Prices saved = LiveMoney.forSnapshot(book, end);
		assertNull(saved.get("CAGED_WISP"), "ah item w/ an npc price isnt saved at npc");
		assertEquals(new ItemPrice(28_000.0, 30_000.0, null, 3_000.0), saved.get("FINE_JADE_GEM"));
		// layered = todays bin once it comes back
		JournalEntry withSaved = entry().withPrices(ShaftValue.snapshot(saved, (prices, used) -> {
			prices.get("CAGED_WISP");
			prices.get("FINE_JADE_GEM");
		}));
		assertFalse(withSaved.prices().containsKey("CAGED_WISP"));
		assertEquals(60_000_000.0, LiveMoney.forSnapshot(book.withBins(Map.of("CAGED_WISP", 60_000_000.0), at + 3 * 24 * 60 * 60_000L), end)
				.get("CAGED_WISP").lowestBin(), 1e-6);
		assertNull(LiveMoney.forSnapshot(PriceBook.EMPTY, at));
	}

	@Test
	void pricesSaveAsShortArrays() {
		Gson gson = new Gson();
		assertEquals("[2400000,2600000.5]", gson.toJson(bz(2_400_000, 2_600_000.5)));
		assertEquals("[null,null,null,5]", gson.toJson(new ItemPrice(null, null, null, 5.0)));
		assertEquals(new ItemPrice(null, null, 60_000_000.0), gson.fromJson("[null,null,60000000]", ItemPrice.class));
		// 0.14.0 + 0.14.1 journal entries
		assertEquals(new ItemPrice(2_400_000.0, 2_600_000.0, null, 1.0),
				gson.fromJson("{\"buyOrder\":2400000.0,\"sellOffer\":2600000.0,\"npcSell\":1.0}", ItemPrice.class));
		Map<String, ItemPrice> saved = Map.of("FINE_JADE_GEM", bz(28_000, 30_000));
		String json = gson.toJson(entry().withPrices(saved));
		assertTrue(json.contains("\"prices\":{\"FINE_JADE_GEM\":[28000,30000]}"), json);
		assertEquals(saved, gson.fromJson(json, JournalEntry.class).prices());
	}

	@Test
	void chatSummaryLine() {
		List<String> lines = SummaryText.lines(entry(), null, value(MoneySettings.DEFAULTS), MoneySettings.DEFAULTS);
		String coins = lines.stream().filter(l -> l.contains("Coins")).findFirst().orElseThrow();
		assertEquals(" §7Coins §6+58.4M §8(gems 296.6k, glossy 98.9k, corpses 60.1M, scrap 276.9k, crystals 3.0M, keys -2.8M,"
				+ " campfires -2.5M) §c1 item without a price", coins);
		assertNull(lines.stream().filter(l -> l.contains("no prices")).findFirst().orElse(null));
	}

	@Test
	void ironmanUsesNpcPricesOnly() {
		Map<String, ItemPrice> npc = new HashMap<>(PRICES);
		npc.put("FINE_JADE_GEM", new ItemPrice(28_000.0, 30_000.0, null, 19_200.0));
		npc.put("FINE_ONYX_GEM", new ItemPrice(30_000.0, 33_000.0, null, 25_600.0));
		npc.put("GOBLIN_EGG", new ItemPrice(3_000.0, 4_000.0, null, 10.0));
		MoneySettings ironman = MoneySettings.DEFAULTS.withIronman(true);
		ShaftValue value = ShaftValue.of(entry(), npc::get, ironman, IDS, PATTERNS);
		// 10 fine at npc, flawless setting ignored
		assertEquals(192_000, value.total(Part.MINED), 1e-6);
		assertTrue(value.lines().stream().anyMatch(l -> l.item().equals("Fine Jade Gemstone") && l.count() == 10));
		// 20 flawed onyx = 1/4 fine = 6,400 + 4 eggs at 10, no tax. tungsten + wisp have no npc price
		assertEquals(6_440, value.total(Part.CORPSES), 1e-6);
		assertEquals(0, value.total(Part.KEYS), 1e-6);
		assertEquals(0, value.total(Part.CAMPFIRES), 1e-6);
		assertEquals(1, value.lines().stream().filter(l -> l.part() == Part.KEYS && l.coins() != null).count(), "key shows as used");
		assertTrue(value.unpriced().stream().anyMatch(l -> l.part() == Part.CRYSTALS), "crystal listed w/o coins");
		assertTrue(value.unpriced().stream().anyMatch(l -> l.item().equals("Caged Wisp")));
		assertTrue(value.unpriced().stream().anyMatch(l -> l.part() == Part.SCRAP));
		assertEquals(0, value.corpses().get(1).key(), 1e-6);
	}

	@Test
	void fossilEssenceAtTheSellPrice() {
		Map<String, ItemPrice> prices = new HashMap<>(PRICES);
		prices.put("ESSENCE_FOSSIL", bz(1_700, 1_900));
		JournalEntry entry = EntryBuilder.from(entry()).fossil(new FossilYield(43, 17, 112)).build();
		ShaftValue value = ShaftValue.of(entry, prices::get, MoneySettings.DEFAULTS, IDS, PATTERNS);
		assertEquals(List.of(new Line(Part.FOSSIL, "Fossil Essence", 283, 283 * 1_700 * TAX)),
				value.lines().stream().filter(l -> l.part() == Part.FOSSIL).toList());
		assertTrue(ShaftValue.snapshot(entry, prices::get, MoneySettings.DEFAULTS, IDS, PATTERNS).containsKey("ESSENCE_FOSSIL"));
		// no npc price
		ShaftValue ironman = ShaftValue.of(entry, prices::get, MoneySettings.DEFAULTS.withIronman(true), IDS, PATTERNS);
		assertTrue(ironman.unpriced().stream().anyMatch(l -> l.part() == Part.FOSSIL));
		assertTrue(ShaftValue.of(entry(), prices::get, MoneySettings.DEFAULTS, IDS, PATTERNS).lines().stream()
				.noneMatch(l -> l.part() == Part.FOSSIL));
	}

	@Test
	void ironmanSnapshotStillSavesBazaarPrices() {
		MoneySettings ironman = MoneySettings.DEFAULTS.withIronman(true);
		Map<String, ItemPrice> saved = ShaftValue.snapshot(entry(), PRICES::get, ironman, IDS, PATTERNS);
		assertTrue(saved.containsKey("FLAWLESS_JADE_GEM"), "turning ironman off later keeps that days prices");
		assertTrue(saved.containsKey("TUNGSTEN_KEY"));
	}

	@Test
	void ironmanWordingIsNotAWarning() {
		assertEquals("§8no NPC price", CoinBreakdown.noPrice(true));
		assertEquals("§82 items with no NPC price", CoinBreakdown.unpriced(2, true));
		assertEquals("§c1 item without a price", CoinBreakdown.unpriced(1, false));
	}

	// 92 raw + 2 enchanted = 412 raw, corpse loot has 8 enchanted
	@Test
	void keysAndCampfiresCraftedFromOwnMetal() {
		Map<String, ItemPrice> prices = new HashMap<>(PRICES);
		prices.put("ENCHANTED_UMBER", bz(12_000, 13_000));
		prices.put("BEJEWELED_HANDLE", bz(450_000, 500_000));
		MoneySettings craft = MoneySettings.DEFAULTS.withOwnMetal(MoneySettings.OwnMetal.CRAFT);
		ShaftValue value = ShaftValue.of(entry(), prices::get, craft, IDS, PATTERNS);
		// 192 enchanted at insta-sell w/ tax + handle at insta-buy
		assertEquals(-(192 * 10_000 * TAX + 500_000), value.total(Part.KEYS), 1e-6);
		// refined umber = 160 enchanted umber
		assertEquals(-(160 * 12_000 * TAX + 16 * 900), value.total(Part.CAMPFIRES), 1e-6);
		ShaftValue bought = ShaftValue.of(entry(), prices::get, MoneySettings.DEFAULTS, IDS, PATTERNS);
		assertEquals(-2_800_000, bought.total(Part.KEYS), 1e-6);
		assertEquals(-(2_500_000 + 16 * 900), bought.total(Part.CAMPFIRES), 1e-6);
		ShaftValue ironman = ShaftValue.of(entry(), prices::get, craft.withIronman(true), IDS, PATTERNS);
		assertEquals(0, ironman.total(Part.KEYS), 1e-6, "ironman keys still cost nothing");
		assertEquals(0, ironman.total(Part.CAMPFIRES), 1e-6);

		// insta-buy shafts save craft prices too, setting can change later
		Map<String, ItemPrice> saved = ShaftValue.snapshot(entry(), prices::get, MoneySettings.DEFAULTS, IDS, PATTERNS);
		for (String id : List.of("ENCHANTED_UMBER", "BEJEWELED_HANDLE", "ENCHANTED_TUNGSTEN", "TUNGSTEN_KEY", "REFINED_UMBER")) {
			assertTrue(saved.containsKey(id), id);
		}
		Map<String, ItemPrice> missing = new HashMap<>(prices);
		missing.remove("BEJEWELED_HANDLE");
		assertTrue(ShaftValue.of(entry(), missing::get, craft, IDS, PATTERNS).unpriced().stream().anyMatch(l -> l.part() == Part.KEYS),
				"no handle price = key without a price");
	}

	@Test
	void keysAndCampfiresNotCounted() {
		MoneySettings none = MoneySettings.DEFAULTS.withOwnMetal(MoneySettings.OwnMetal.DONT_COUNT);
		ShaftValue value = value(none);
		assertEquals(0, value.total(Part.KEYS), 1e-6);
		assertEquals(0, value.total(Part.CAMPFIRES), 1e-6);
		assertTrue(value.lines().stream().anyMatch(l -> l.part() == Part.KEYS && l.count() == 1), "still listed as used");
		assertEquals(0, value.corpses().get(1).key(), 1e-6);
		assertEquals(value(MoneySettings.DEFAULTS).net() + 2_800_000 + 2_500_000 + 16 * 900, value.net(), 1e-6);
		assertTrue(PriceRules.free(none, Part.KEYS));
		assertTrue(PriceRules.free(none, Part.CAMPFIRES));
		assertTrue(!PriceRules.free(MoneySettings.DEFAULTS, Part.KEYS));
		assertTrue(!PriceRules.free(none.withOwnMetal(MoneySettings.OwnMetal.CRAFT), Part.KEYS));
	}

	// noiserat 2026-12-07: dont count skipped the skeleton key
	@Test
	void skeletonKeyFollowsTheSetting() {
		Map<String, ItemPrice> prices = new HashMap<>(PRICES);
		prices.put("SKELETON_KEY", bz(90_000, 100_000));
		JournalEntry vanguard = EntryBuilder.entry().durationMillis(600_000)
				.loots(List.of(new CorpseLoot("Vanguard", false, List.of(new ItemCount("Goblin Egg", 4)), 9_000))).build();
		MoneySettings none = MoneySettings.DEFAULTS.withOwnMetal(MoneySettings.OwnMetal.DONT_COUNT);
		ShaftValue free = ShaftValue.of(vanguard, prices::get, none, IDS, PATTERNS);
		assertEquals(0, free.total(Part.KEYS), 1e-6);
		assertEquals(0, free.corpses().getFirst().key(), 1e-6);
		assertTrue(free.lines().stream().anyMatch(l -> l.part() == Part.KEYS && l.item().equals("Skeleton Key") && l.count() == 1),
				"still listed as used");
		assertTrue(PriceRules.free(none, Part.KEYS));
		for (MoneySettings.OwnMetal bought : List.of(MoneySettings.OwnMetal.INSTA_BUY, MoneySettings.OwnMetal.CRAFT)) {
			ShaftValue value = ShaftValue.of(vanguard, prices::get, MoneySettings.DEFAULTS.withOwnMetal(bought), IDS, PATTERNS);
			assertEquals(-100_000, value.total(Part.KEYS), 1e-6, bought.name());
			assertEquals(-100_000, value.corpses().getFirst().key(), 1e-6, bought.name());
			assertEquals(free.net() - 100_000, value.net(), 1e-6, bought.name());
		}
	}

	@Test
	void resourcefulKeyCostsNothing() {
		JournalEntry saved = EntryBuilder.from(entry()).keysSaved(List.of(1)).build();
		Map<String, ItemPrice> noKey = new HashMap<>(PRICES);
		noKey.remove("TUNGSTEN_KEY");
		ShaftValue value = ShaftValue.of(saved, noKey::get, MoneySettings.DEFAULTS, IDS, PATTERNS);
		assertTrue(value.lines().stream().noneMatch(l -> l.part() == Part.KEYS), "no key used");
		assertEquals(0, value.corpses().get(1).key());
		assertEquals(0, value.corpses().get(1).unpriced(), "a saved key needs no price");
		assertEquals(value(MoneySettings.DEFAULTS).net() + 2_800_000, ShaftValue.of(saved, PRICES::get, MoneySettings.DEFAULTS,
				IDS, PATTERNS).net(), 1e-6);
	}

	private static JournalEntry metalEntry() {
		return EntryBuilder.from(entry()).shaftId("TUNG_1").gems(null).crystals(List.of())
				.metal(new MetalYield("Tungsten", 92, 2, 0)).build();
	}

	private static final Map<String, ItemPrice> METAL_PRICES = metalPrices();

	private static Map<String, ItemPrice> metalPrices() {
		Map<String, ItemPrice> prices = new HashMap<>(PRICES);
		prices.put("TUNGSTEN", new ItemPrice(60.0, 70.0, null, 10.0));
		prices.put("REFINED_TUNGSTEN", bz(1_700_000, 1_800_000));
		return prices;
	}

	private static ShaftValue metalValue(MoneySettings settings) {
		return ShaftValue.of(metalEntry(), METAL_PRICES::get, settings, IDS, PATTERNS);
	}

	@Test
	void minedMetalAtTheMetalTier() {
		ShaftValue enchanted = metalValue(MoneySettings.DEFAULTS);
		assertEquals(new Line(Part.MINED_METAL, "Enchanted Tungsten", 412 / 160.0, 412 / 160.0 * 10_000 * TAX),
				enchanted.lines().getFirst());
		assertEquals(0, enchanted.total(Part.MINED), "no gems");
		assertEquals(412 * 60 * TAX, metalValue(MoneySettings.DEFAULTS.withMetalTier(MetalTier.RAW)).total(Part.MINED_METAL), 1e-6);
		assertEquals(412 / 25_600.0 * 1_700_000 * TAX,
				metalValue(MoneySettings.DEFAULTS.withMetalTier(MetalTier.REFINED)).total(Part.MINED_METAL), 1e-6);
		// npc 10 per raw, refined setting ignored
		assertEquals(4_120, metalValue(MoneySettings.DEFAULTS.withIronman(true).withMetalTier(MetalTier.REFINED))
				.total(Part.MINED_METAL), 1e-6);
	}

	@Test
	void corpseMetalKeepsItsOwnPrice() {
		double corpses = metalValue(MoneySettings.DEFAULTS).total(Part.CORPSES);
		assertEquals(corpses, metalValue(MoneySettings.DEFAULTS.withMetalTier(MetalTier.RAW)).total(Part.CORPSES), 1e-6);
		assertEquals(corpses, metalValue(MoneySettings.DEFAULTS.withMetalTier(MetalTier.REFINED)).total(Part.CORPSES), 1e-6);
		assertEquals(value(MoneySettings.DEFAULTS).total(Part.CORPSES), corpses, 1e-6);
	}

	@Test
	void metalLineMissingPriceIsUnpriced() {
		ShaftValue value = ShaftValue.of(metalEntry(), PRICES::get, MoneySettings.DEFAULTS.withMetalTier(MetalTier.RAW), IDS, PATTERNS);
		assertTrue(value.unpriced().contains(new Line(Part.MINED_METAL, "Tungsten", 412, null)));
	}

	@Test
	void snapshotSavesEveryMetalTier() {
		Map<String, ItemPrice> saved = ShaftValue.snapshot(metalEntry(), METAL_PRICES::get, MoneySettings.DEFAULTS, IDS, PATTERNS);
		assertTrue(saved.keySet().containsAll(List.of("TUNGSTEN", "ENCHANTED_TUNGSTEN", "REFINED_TUNGSTEN")), saved.keySet().toString());
		ShaftValue layered = ShaftValue.of(metalEntry(), ShaftValue.layered(saved, id -> null),
				MoneySettings.DEFAULTS.withMetalTier(MetalTier.REFINED), IDS, PATTERNS);
		assertEquals(metalValue(MoneySettings.DEFAULTS.withMetalTier(MetalTier.REFINED)).net(), layered.net(), 1e-6);
	}

	// ladders.txt renamed later, saved metal still counts
	@Test
	void metalWithoutLadderKeepsEachTier() {
		JournalEntry entry = EntryBuilder.from(metalEntry()).metal(new MetalYield("Mithril", 5, 2, 0)).build();
		ShaftValue value = ShaftValue.of(entry, METAL_PRICES::get, MoneySettings.DEFAULTS, IDS, PATTERNS);
		assertEquals(List.of("Mithril", "Enchanted Mithril"),
				value.lines().stream().filter(l -> l.part() == Part.MINED_METAL).map(Line::item).toList());
		assertEquals("5 Mithril, 2 Enchanted Mithril", entry.metal().text(MetalYield.ENCHANTED));
	}

	@Test
	void metalSummaryAndCounts() {
		List<String> lines = SummaryText.lines(metalEntry(), null, metalValue(MoneySettings.DEFAULTS), MoneySettings.DEFAULTS);
		assertTrue(lines.contains(" §7Metal §fEnchanted Tungsten §8x2.6"), lines.toString());
		assertTrue(lines.stream().anyMatch(l -> l.contains("(metal 25.5k, glossy")), lines.toString());
		List<String> raw = SummaryText.lines(metalEntry(), null, null, MoneySettings.DEFAULTS.withMetalTier(MetalTier.RAW));
		assertTrue(raw.contains(" §7Metal §fTungsten §8x412"), raw.toString());
		assertFalse(String.join("\n", SummaryText.lines(entry(), null, null, MoneySettings.DEFAULTS)).contains("Metal"));
		assertEquals("412", CoinBreakdown.count(Part.MINED_METAL, "Tungsten", 412));
		assertEquals("2.6", CoinBreakdown.count(Part.MINED_METAL, "Enchanted Tungsten", 412 / 160.0));
		assertEquals("0.1", CoinBreakdown.count(Part.MINED, "Flawless Jade Gemstone", 0.125));
	}

	// 412 raw = 92 + 2 enchanted. plate = 640 enchanted = 102,400 raw, minus 1 amalgamation insta-buy, no tax on it
	private static Map<String, ItemPrice> platePrices(boolean amalgamation) {
		Map<String, ItemPrice> prices = new HashMap<>(METAL_PRICES);
		prices.put("TUNGSTEN_PLATE", bz(9_000_000, 9_500_000));
		if (amalgamation) prices.put("GLACITE_AMALGAMATION", bz(1_000_000, 1_200_000));
		return prices;
	}

	private static final MoneySettings PLATE = MoneySettings.DEFAULTS.withMetalTier(MetalTier.PLATE);

	@Test
	void minedMetalAsPlates() {
		// enchanted by hand: 412 / 160 x 10,000 x tax = 25,460.31
		assertEquals(25_460.3125, metalValue(MoneySettings.DEFAULTS).total(Part.MINED_METAL), 1e-6);
		// plate by hand: (9M x tax - 1.2M) / 102,400 x 412 = 30,975.44
		ShaftValue plate = ShaftValue.of(metalEntry(), platePrices(true)::get, PLATE, IDS, PATTERNS);
		Line line = plate.lines().getFirst();
		assertEquals("Tungsten Plate", line.item());
		assertEquals(412 / 102_400.0, line.count(), 1e-12);
		assertEquals(30_975.44, line.coins(), 0.01);
		assertEquals("0.0", CoinBreakdown.count(Part.MINED_METAL, line.item(), line.count()));
		assertEquals("0.0 Plate", metalEntry().metal().shortText(MetalYield.PLATE));
		assertEquals(plate.total(Part.CORPSES), metalValue(MoneySettings.DEFAULTS).total(Part.CORPSES), 1e-6, "corpse metal keeps its price");
	}

	@Test
	void plateFollowsTheMetalsOwnPick() {
		MoneySettings offer = PLATE.withItemRules(ItemRules.NONE.withSell(ItemRules.metal("Tungsten"), Sell.SELL_OFFER));
		ShaftValue value = ShaftValue.of(metalEntry(), platePrices(true)::get, offer, IDS, PATTERNS);
		assertEquals((9_500_000 * TAX - 1_200_000) / 102_400 * 412, value.total(Part.MINED_METAL), 1e-6);
		// whole sell price setting too
		ShaftValue all = ShaftValue.of(metalEntry(), platePrices(true)::get, PLATE.withSellPrice(SellPrice.SELL_OFFER), IDS, PATTERNS);
		assertEquals(value.total(Part.MINED_METAL), all.total(Part.MINED_METAL), 1e-6);
	}

	@Test
	void plateWithoutAmalgamationPriceIsUnpriced() {
		ShaftValue value = ShaftValue.of(metalEntry(), platePrices(false)::get, PLATE, IDS, PATTERNS);
		assertTrue(value.unpriced().contains(new Line(Part.MINED_METAL, "Tungsten Plate", 412 / 102_400.0, null)), value.unpriced().toString());
		ShaftValue noPlate = ShaftValue.of(metalEntry(), METAL_PRICES::get, PLATE, IDS, PATTERNS);
		assertTrue(noPlate.unpriced().stream().anyMatch(l -> l.part() == Part.MINED_METAL), noPlate.unpriced().toString());
	}

	@Test
	void plateUnderIronmanIsRaw() {
		MoneySettings ironman = PLATE.withIronman(true);
		assertEquals(4_120, ShaftValue.of(metalEntry(), platePrices(true)::get, ironman, IDS, PATTERNS).total(Part.MINED_METAL), 1e-6);
	}

	@Test
	void snapshotSavesPlateAndAmalgamation() {
		Map<String, ItemPrice> saved = ShaftValue.snapshot(metalEntry(), platePrices(true)::get, MoneySettings.DEFAULTS, IDS, PATTERNS);
		assertTrue(saved.keySet().containsAll(List.of("TUNGSTEN_PLATE", "GLACITE_AMALGAMATION")), saved.keySet().toString());
		ShaftValue layered = ShaftValue.of(metalEntry(), ShaftValue.layered(saved, id -> null), PLATE, IDS, PATTERNS);
		assertEquals(30_975.44, layered.total(Part.MINED_METAL), 0.01);
	}

	// plate step is bought, no compaction, never mined
	@Test
	void plateIsNoCompactionStep() {
		assertNull(Ladder.compactsInto("Refined Umber"));
		assertEquals(new Ladder.Step("Refined Umber", 160), Ladder.compactsInto("Enchanted Umber"));
		Ladder umber = Ladder.metal("Umber");
		assertEquals(102_400, umber.base(MetalYield.PLATE));
		assertEquals("Glacite Amalgamation", umber.bought(MetalYield.PLATE));
		assertNull(umber.tier("Umber Plate", null));
		assertFalse(MetalYield.isShaftMetal("Umber Plate", "UMBE_1"));
		assertEquals(umber, Ladder.metalOfItem("Umber Plate"));
	}
}
