package dev.skysurveyor.money;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;

import dev.skysurveyor.data.Ladder;
import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.effects.Consumable;
import dev.skysurveyor.journal.FossilYield;
import dev.skysurveyor.journal.GemYield;
import dev.skysurveyor.journal.MetalYield;
import dev.skysurveyor.money.ItemRules.Sell;
import dev.skysurveyor.money.ShaftValue.Part;
import dev.skysurveyor.settings.MoneySettings;
import dev.skysurveyor.settings.MoneySettings.Crystals;
import dev.skysurveyor.settings.MoneySettings.GemTier;
import dev.skysurveyor.settings.MoneySettings.OldShafts;
import dev.skysurveyor.settings.MoneySettings.OwnMetal;

// rules in docs/money-design.md
public record PriceRules(ShaftValue.Prices prices, MoneySettings settings, ItemIds ids, TextPatterns patterns) {
	// portable campfire recipe (research/01)
	private static final int CAMPFIRE_MATCH_STICKS = 16;
	// tungsten/umber key = 192 enchanted + bejeweled handle (NEU TUNGSTEN_KEY, UMBER_KEY)
	private static final int KEY_ENCHANTED = 192;
	// perfect = 5 flawless + crystal (research/01)
	private static final int PERFECT_FLAWLESS = 5;
	// brynmor's shop, log 12-09 15-24. npc only, no market price (nick 12-14)
	static final double FLASK = 2_500_000;
	static final double POTATO = 250_000;
	static final double FILET = 100_000;
	// cold res: no npc sells it, brewed from these, splash + gunpowder
	static final List<String> COLD_POTION = List.of("ENCHANTED_GLACITE", "ENCHANTED_REDSTONE", "ENCHANTED_GLOWSTONE");
	static final String SPLASH = "ENCHANTED_GUNPOWDER";
	// one set of parts brews 3 bottles (nick 12-15)
	static final int POTIONS_A_BREW = 3;

	// by chat name w/o a part, own rule only
	public Double each(String item) {
		return each(null, item);
	}

	// by chat name, its own rule else its parts. 0 = not counted
	public Double each(Part part, String item) {
		String key = ruleKey(item);
		if (!counts(part, key)) return 0.0;
		Sell pick = pick(part, key);
		Matcher m = patterns.match("gem.item", item);
		if (m != null) {
			Double perFine = gemPerFine(m.group("gem"), pick);
			return perFine == null ? null : perFine / GemYield.countPerFine(m.group("quality"));
		}
		if ((m = patterns.match("crystal.item", item)) != null) return crystal(m.group("gem"), pick);
		return sell(ids.id(item), pick);
	}

	// rule key of a drop: gem:jade, metal:umber or its id (fossil essence: ESSENCE_FOSSIL). null = its part only
	public String ruleKey(String item) {
		Matcher gem = patterns.match("gem.any_tier", item);
		if (gem != null) return ItemRules.gem(gem.group("gem"));
		Ladder metal = Ladder.metalOfItem(item);
		if (metal != null) return ItemRules.metal(metal.name(MetalYield.RAW, null));
		if (item.equals(FossilYield.ITEM)) return ShaftValue.FOSSIL_ESSENCE_ID;
		return ids.id(item);
	}

	public boolean counts(Part part, String key) {
		return settings.rules().counts(part, key);
	}

	// 0 = not counted
	// mined gems, progression calls this
	public Double gemPerFine(String gem) {
		return gemPerFine(Part.MINED, gem);
	}

	public Double gemPerFine(Part part, String gem) {
		String key = ItemRules.gem(gem);
		if (!counts(part, key)) return 0.0;
		return gemPerFine(gem, pick(part, key));
	}

	private Double gemPerFine(String gem, Sell pick) {
		if (settings.gemTierUsed() == GemTier.FINE) return sell(gemId("FINE", gem), pick);
		Double flawless = sell(gemId("FLAWLESS", gem), pick);
		return flawless == null ? null : flawless / GemYield.RECIPE;
	}

	// mined metal only, corpse metal keeps its own price. 0 = not counted
	// plate: minus its bought input at insta-buy, no tax (design 0.32 s6)
	public Double metalPerRaw(Ladder ladder) {
		String key = ItemRules.metal(ladder.name(MetalYield.RAW, null));
		if (!counts(Part.MINED_METAL, key)) return 0.0;
		int tier = settings.metalTierUsed().tier();
		Double price = sell(ids.id(ladder.name(tier, null)), pick(Part.MINED_METAL, key));
		String bought = ladder.bought(tier);
		if (price == null || bought == null) return price == null ? null : price / ladder.base(tier);
		String id = ids.id(bought);
		Double input = id == null ? null : market(prices.get(id));
		return input == null ? null : (price - input) / ladder.base(tier);
	}

	private Double crystal(String gem, Sell pick) {
		// no npc price, listed w/o coins
		if (settings.isIronman()) return null;
		if (settings.crystals() == Crystals.ZERO) return 0.0;
		Double perfect = sell(gemId("PERFECT", gem), pick);
		Double flawless = sell(gemId("FLAWLESS", gem), pick);
		if (perfect == null || flawless == null) return null;
		return Math.max(0, perfect - PERFECT_FLAWLESS * flawless);
	}

	// by id, own rule else the parts. 0 = not counted
	public Double sell(Part part, String id) {
		if (!counts(part, id)) return 0.0;
		return sell(id, pick(part, id));
	}

	// no rules, just Sell price: costs (keys, campfires)
	public Double sell(String id) {
		return sell(id, Sell.of(settings.sellPrice()));
	}

	private Sell pick(Part part, String key) {
		Sell own = settings.rules().sell(part, key);
		return own != null ? own : Sell.of(settings.sellPrice());
	}

	// bazaar w/ tax, else bin, else npc (soulbound drops, empty books). ironman = npc only, picks ignored
	private Double sell(String id, Sell pick) {
		if (id == null) return null;
		ItemPrice price = prices.get(id);
		if (settings.isIronman()) return price == null ? null : price.npcSell();
		if (pick == Sell.NPC) return npc(id, price);
		if (price == null) return null;
		Double side = pick == Sell.SELL_OFFER ? price.sellOffer() : price.buyOrder();
		if (side != null) {
			double bazaar = side * settings.taxFactor();
			Double npc = price.npcSell();
			return pick == Sell.BEST && npc != null ? Math.max(bazaar, npc) : bazaar;
		}
		if (!price.onBazaar() && price.lowestBin() != null) return price.lowestBin();
		return price.npcSell();
	}

	// saved w/o npc price = todays, npc prices dont move (display choice)
	private Double npc(String id, ItemPrice price) {
		if (price != null && price.npcSell() != null) return price.npcSell();
		ItemPrice today = prices.today(id);
		return today == null ? null : today.npcSell();
	}

	// insta-buy. ironman crafts keys + campfires, nicks pick: no cost
	public Double buy(String id) {
		if (settings.isIronman()) return 0.0;
		if (id == null) return null;
		return market(prices.get(id));
	}

	// insta-buy or lowest bin, no settings. null = none
	public static Double market(ItemPrice price) {
		if (price == null) return null;
		return price.onBazaar() ? price.sellOffer() : price.lowestBin();
	}

	// one use, npc price or the potion at insta-buy, no settings. null = none
	public static Double market(Consumable consumable, boolean splash, ShaftValue.Prices prices) {
		return switch (consumable) {
			case FIESTA_FLASK -> FLASK;
			case PRISTINE_POTATO -> POTATO;
			case FILET_O_FORTUNE -> FILET;
			case COLD_RESISTANCE -> {
				Double brew = saved(consumable, splash, prices);
				yield brew == null ? null : brew / POTIONS_A_BREW;
			}
		};
	}

	// what a use line saves. the potion: its whole brew, old lines hold that, consumable() takes the third
	public static Double saved(Consumable consumable, boolean splash, ShaftValue.Prices prices) {
		if (consumable != Consumable.COLD_RESISTANCE) return market(consumable, splash, prices);
		double sum = 0;
		for (String id : splash ? concat(COLD_POTION, SPLASH) : COLD_POTION) {
			Double each = market(prices.get(id));
			if (each == null) return null;
			sum += each;
		}
		return sum;
	}

	private static List<String> concat(List<String> ids, String id) {
		List<String> out = new ArrayList<>(ids);
		out.add(id);
		return out;
	}

	// one own use (design 0.30 s5). saved = price then, prices null = none yet
	// ironman too (0.32 s3). npc ones skip saved, old lines hold market prices. null = no price
	public static Double consumable(Consumable consumable, Double saved, boolean splash, MoneySettings settings, ShaftValue.Prices prices) {
		if (consumable != Consumable.COLD_RESISTANCE) return market(consumable, splash, prices);
		Double today = prices == null ? null : market(consumable, splash, prices);
		return settings.oldShafts() == OldShafts.TODAY && today != null || saved == null ? today : Double.valueOf(saved / POTIONS_A_BREW);
	}

	// consumables left out, keys + campfires cost 0
	public static boolean dontCount(MoneySettings settings) {
		return !settings.isIronman() && settings.ownMetal() == OwnMetal.DONT_COUNT;
	}

	// craft = enchanted u could sell + bought handle
	public Double key(String key) {
		String id = ids.id(key);
		if (settings.ownMetal() == OwnMetal.DONT_COUNT) return 0.0;
		String metal = "TUNGSTEN_KEY".equals(id) ? "ENCHANTED_TUNGSTEN" : "UMBER_KEY".equals(id) ? "ENCHANTED_UMBER" : null;
		// skeleton key isnt ur metal, craft buys it
		if (metal == null || !crafts()) return buy(id);
		Double enchanted = sell(metal);
		Double handle = buy("BEJEWELED_HANDLE");
		return enchanted == null || handle == null ? null : KEY_ENCHANTED * enchanted + handle;
	}

	public Double campfireCost() {
		if (settings.ownMetal() == OwnMetal.DONT_COUNT) return 0.0;
		Double umber = crafts() ? refinedUmberFromOwn() : buy("REFINED_UMBER");
		Double sticks = buy("MATCH_STICKS");
		return umber == null || sticks == null ? null : umber + CAMPFIRE_MATCH_STICKS * sticks;
	}

	// costs 0 w/ these settings, shown as used
	public static boolean free(MoneySettings settings, ShaftValue.Part part) {
		if (part != ShaftValue.Part.KEYS && part != ShaftValue.Part.CAMPFIRES) return false;
		if (settings.isIronman()) return true;
		return settings.ownMetal() == OwnMetal.DONT_COUNT;
	}

	// ironman: no cost
	private boolean crafts() {
		return settings.ownMetal() == OwnMetal.CRAFT && !settings.isIronman();
	}

	private Double refinedUmberFromOwn() {
		Ladder umber = Ladder.metal("Umber");
		Double enchanted = sell("ENCHANTED_UMBER");
		return enchanted == null ? null : enchanted * umber.base(MetalYield.REFINED) / umber.base(MetalYield.ENCHANTED);
	}

	private static String gemId(String tier, String gem) {
		return tier + "_" + gem.toUpperCase(Locale.ROOT) + "_GEM";
	}
}
