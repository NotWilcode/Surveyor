package dev.skysurveyor.settings;

import com.google.gson.annotations.SerializedName;

import dev.skysurveyor.money.ItemRules;

// "money" in config.json, names never rename (docs/money-design.md)
// flaskPrice + coldPotionPrice 0.30.0-alpha.6 to alpha.16, left in old files unread
// itemRules null = none (0.31), only written w/ a rule. rareDrops null = at avg (0.32)
// vanguardSales + vanguardMinutes last keys, null = off, 3 (0.32)
public record MoneySettings(SellPrice sellPrice, GemTier gemTier, Double bazaarTax, OldShafts oldShafts, Crystals crystals,
		Boolean ironman, MetalTier metalTier, OwnMetal ownMetal, UpgradePrice upgradePrices, ItemRules itemRules, RareDrops rareDrops,
		Boolean vanguardSales, Integer vanguardMinutes) {
	// nick 11-12, tax is his own rate. metal ones nick 11-14
	// rare drops at avg nick 12-13, vanguard sales off nick 12-14, 3 min the asks number
	public static final MoneySettings DEFAULTS = new MoneySettings(SellPrice.INSTA_SELL, GemTier.FLAWLESS, 1.125,
			OldShafts.THAT_DAY, Crystals.PERFECT_MINUS_FLAWLESS, false, MetalTier.ENCHANTED, OwnMetal.INSTA_BUY, UpgradePrice.INSTA_BUY, null,
			RareDrops.AT_AVG, false, 3);
	public static final int MIN_VANGUARD_MINUTES = 1;
	public static final int MAX_VANGUARD_MINUTES = 10;

	// empty = null, so no rules equals an old file
	public MoneySettings {
		if (itemRules != null && itemRules.isEmpty()) itemRules = null;
	}

	public MoneySettings(SellPrice sellPrice, GemTier gemTier, Double bazaarTax, OldShafts oldShafts, Crystals crystals, Boolean ironman,
			MetalTier metalTier, OwnMetal ownMetal) {
		this(sellPrice, gemTier, bazaarTax, oldShafts, crystals, ironman, metalTier, ownMetal, UpgradePrice.INSTA_BUY, null, null, null, null);
	}

	public MoneySettings(SellPrice sellPrice, GemTier gemTier, Double bazaarTax, OldShafts oldShafts, Crystals crystals, Boolean ironman,
			MetalTier metalTier, OwnMetal ownMetal, ItemRules itemRules) {
		this(sellPrice, gemTier, bazaarTax, oldShafts, crystals, ironman, metalTier, ownMetal, UpgradePrice.INSTA_BUY, itemRules, null, null, null);
	}

	public MoneySettings(SellPrice sellPrice, GemTier gemTier, Double bazaarTax, OldShafts oldShafts, Crystals crystals, Boolean ironman,
			MetalTier metalTier, OwnMetal ownMetal, ItemRules itemRules, RareDrops rareDrops) {
		this(sellPrice, gemTier, bazaarTax, oldShafts, crystals, ironman, metalTier, ownMetal, UpgradePrice.INSTA_BUY, itemRules, rareDrops, null, null);
	}

	public enum SellPrice {
		@SerializedName("insta_sell")
		INSTA_SELL,
		@SerializedName("sell_offer")
		SELL_OFFER,
		// best of insta-sell + npc. npc wins on bp9 since 0.27.3 (research/11 s1)
		@SerializedName("insta_sell_or_npc")
		BEST
	}

	public enum GemTier {
		@SerializedName("fine")
		FINE,
		@SerializedName("flawless")
		FLAWLESS
	}

	public enum OldShafts {
		@SerializedName("that_day")
		THAT_DAY,
		@SerializedName("today")
		TODAY
	}

	public enum Crystals {
		@SerializedName("perfect_minus_flawless")
		PERFECT_MINUS_FLAWLESS,
		@SerializedName("zero")
		ZERO
	}

	// ladder tier = MetalYield.RAW, ENCHANTED, REFINED, PLATE
	public enum MetalTier {
		@SerializedName("raw")
		RAW,
		@SerializedName("enchanted")
		ENCHANTED,
		@SerializedName("refined")
		REFINED,
		// 0.32, older jars read it as null = enchanted
		@SerializedName("plate")
		PLATE;

		public int tier() {
			return ordinal();
		}
	}

	// corpse rows under 0.35% a roll, in coins / h only (design 0.32 s4)
	public enum RareDrops {
		@SerializedName("at_avg")
		AT_AVG,
		@SerializedName("as_dropped")
		AS_DROPPED
	}

	// tungsten + umber keys, campfires and consumables
	public enum OwnMetal {
		@SerializedName("insta_buy")
		INSTA_BUY,
		@SerializedName("craft")
		CRAFT,
		@SerializedName("dont_count")
		DONT_COUNT
	}

	// progression tab, bazaar side (design s7, q3). bins are bins either way
	public enum UpgradePrice {
		@SerializedName("insta_buy")
		INSTA_BUY,
		@SerializedName("buy_order")
		BUY_ORDER
	}

	// missing or weird = default
	public MoneySettings repaired() {
		double tax = bazaarTax == null || !(bazaarTax >= 0 && bazaarTax <= 100) ? DEFAULTS.bazaarTax : bazaarTax;
		return new MoneySettings(sellPrice == null ? DEFAULTS.sellPrice : sellPrice, gemTier == null ? DEFAULTS.gemTier : gemTier,
				tax, oldShafts == null ? DEFAULTS.oldShafts : oldShafts, crystals == null ? DEFAULTS.crystals : crystals,
				ironman == null ? DEFAULTS.ironman : ironman, metalTier == null ? DEFAULTS.metalTier : metalTier,
				ownMetal == null ? DEFAULTS.ownMetal : ownMetal, upgradePrices == null ? DEFAULTS.upgradePrices : upgradePrices, itemRules, rareDropsUsed(), vanguardSalesOn(), vanguardMinutesUsed());
	}

	public MoneySettings withSellPrice(SellPrice value) {
		return new MoneySettings(value, gemTier, bazaarTax, oldShafts, crystals, ironman, metalTier, ownMetal, upgradePrices, itemRules, rareDrops, vanguardSales, vanguardMinutes);
	}

	public MoneySettings withBazaarTax(double value) {
		return new MoneySettings(sellPrice, gemTier, value, oldShafts, crystals, ironman, metalTier, ownMetal, upgradePrices, itemRules, rareDrops, vanguardSales, vanguardMinutes);
	}

	public MoneySettings withOldShafts(OldShafts value) {
		return new MoneySettings(sellPrice, gemTier, bazaarTax, value, crystals, ironman, metalTier, ownMetal, upgradePrices, itemRules, rareDrops, vanguardSales, vanguardMinutes);
	}

	public MoneySettings withGemTier(GemTier tier) {
		return new MoneySettings(sellPrice, tier, bazaarTax, oldShafts, crystals, ironman, metalTier, ownMetal, upgradePrices, itemRules, rareDrops, vanguardSales, vanguardMinutes);
	}

	public MoneySettings withCrystals(Crystals value) {
		return new MoneySettings(sellPrice, gemTier, bazaarTax, oldShafts, value, ironman, metalTier, ownMetal, upgradePrices, itemRules, rareDrops, vanguardSales, vanguardMinutes);
	}

	public MoneySettings withIronman(boolean value) {
		return new MoneySettings(sellPrice, gemTier, bazaarTax, oldShafts, crystals, value, metalTier, ownMetal, upgradePrices, itemRules, rareDrops, vanguardSales, vanguardMinutes);
	}

	public MoneySettings withMetalTier(MetalTier value) {
		return new MoneySettings(sellPrice, gemTier, bazaarTax, oldShafts, crystals, ironman, value, ownMetal, upgradePrices, itemRules, rareDrops, vanguardSales, vanguardMinutes);
	}

	public MoneySettings withOwnMetal(OwnMetal value) {
		return new MoneySettings(sellPrice, gemTier, bazaarTax, oldShafts, crystals, ironman, metalTier, value, upgradePrices, itemRules, rareDrops, vanguardSales, vanguardMinutes);
	}

	public MoneySettings withUpgradePrices(UpgradePrice value) {
		return new MoneySettings(sellPrice, gemTier, bazaarTax, oldShafts, crystals, ironman, metalTier, ownMetal, value, itemRules, rareDrops, vanguardSales,
				vanguardMinutes);
	}

	public MoneySettings withItemRules(ItemRules value) {
		return new MoneySettings(sellPrice, gemTier, bazaarTax, oldShafts, crystals, ironman, metalTier, ownMetal, upgradePrices, value, rareDrops, vanguardSales, vanguardMinutes);
	}

	public MoneySettings withRareDrops(RareDrops value) {
		return new MoneySettings(sellPrice, gemTier, bazaarTax, oldShafts, crystals, ironman, metalTier, ownMetal, upgradePrices, itemRules, value, vanguardSales, vanguardMinutes);
	}

	public MoneySettings withVanguardSales(boolean value) {
		return new MoneySettings(sellPrice, gemTier, bazaarTax, oldShafts, crystals, ironman, metalTier, ownMetal, upgradePrices, itemRules, rareDrops, value,
				vanguardMinutes);
	}

	public MoneySettings withVanguardMinutes(int value) {
		return new MoneySettings(sellPrice, gemTier, bazaarTax, oldShafts, crystals, ironman, metalTier, ownMetal, upgradePrices, itemRules, rareDrops,
				vanguardSales, value);
	}

	public boolean vanguardSalesOn() {
		return vanguardSales != null && vanguardSales;
	}

	// never out of range
	public int vanguardMinutesUsed() {
		if (vanguardMinutes == null) return DEFAULTS.vanguardMinutes;
		return Math.clamp(vanguardMinutes, MIN_VANGUARD_MINUTES, MAX_VANGUARD_MINUTES);
	}

	// never null
	public RareDrops rareDropsUsed() {
		return rareDrops == null ? RareDrops.AT_AVG : rareDrops;
	}

	public boolean rareAtAvg() {
		return rareDropsUsed() == RareDrops.AT_AVG;
	}

	// never null
	public ItemRules rules() {
		return itemRules == null ? ItemRules.NONE : itemRules;
	}

	// flawless has no npc price
	public GemTier gemTierUsed() {
		return isIronman() ? GemTier.FINE : gemTier;
	}

	// ironman = raw npc price
	public MetalTier metalTierUsed() {
		return isIronman() ? MetalTier.RAW : metalTier;
	}

	// null in configs from before 0.22.0
	public boolean isIronman() {
		return Boolean.TRUE.equals(ironman);
	}

	public double taxFactor() {
		return 1 - bazaarTax / 100;
	}
}
