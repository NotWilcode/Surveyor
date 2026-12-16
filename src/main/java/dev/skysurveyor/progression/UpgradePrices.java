package dev.skysurveyor.progression;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import dev.skysurveyor.money.ItemPrice;
import dev.skysurveyor.progression.Upgrades.Part;
import dev.skysurveyor.progression.Upgrades.Tier;
import dev.skysurveyor.progression.Upgrades.Upgrade;

// Part.key -> coins for Valued.price (design s7). bazaar side per the setting, else lowest bin
// from = pets w/o a lvl 100 listing, priced at lvl 1 (design s7: "from 8.6M")
public record UpgradePrices(Map<String, Double> prices, Set<String> from) {
	public static final UpgradePrices NONE = new UpgradePrices(Map.of(), Set.of());

	public enum Side {
		// lowest sell offer
		INSTA_BUY,
		// highest buy order
		BUY_ORDER
	}

	public static UpgradePrices of(Upgrades all, Function<String, ItemPrice> book, Side side) {
		Map<String, Double> out = new HashMap<>();
		Set<String> from = new HashSet<>();
		for (Upgrade u : all.list()) {
			for (Part p : u.unlock()) add(p, book, side, out, from);
			for (Tier t : u.tiers()) {
				for (Part p : t.buy()) add(p, book, side, out, from);
				for (Part p : t.forge()) add(p, book, side, out, from);
			}
		}
		for (Upgrades.Use u : all.uses()) {
			for (Part p : u.buy()) add(p, book, side, out, from);
		}
		return new UpgradePrices(Map.copyOf(out), Set.copyOf(from));
	}

	private static void add(Part part, Function<String, ItemPrice> book, Side side, Map<String, Double> out, Set<String> from) {
		String key = part.key();
		if (key == null || out.containsKey(key)) return;
		if (part.rarity() != null) {
			pet(part, book, key, out, from);
			return;
		}
		Double price = price(book.apply(part.id()), side);
		if (price != null) out.put(key, price);
	}

	// PET_SCATHA + LEGENDARY + 100 -> SCATHA;4+100, else SCATHA;4 as a from price
	private static void pet(Part part, Function<String, ItemPrice> book, String key, Map<String, Double> out, Set<String> from) {
		// the bin feed keys pets by its index (SCATHA;4 = legendary, prices.json 12-10)
		int rarity = Owned.RARITY.indexOf(part.rarity());
		if (rarity < 0) return;
		String type = part.id().startsWith("PET_") ? part.id().substring(4) : part.id();
		String base = type + ";" + rarity;
		Double top = part.level() == null ? null : bin(book.apply(base + "+" + part.level()));
		if (top != null) {
			out.put(key, top);
			return;
		}
		Double low = bin(book.apply(base));
		if (low == null) return;
		out.put(key, low);
		if (part.level() != null && part.level() > 1) from.add(key);
	}

	public static Double price(ItemPrice price, Side side) {
		if (price == null) return null;
		if (price.onBazaar()) return side == Side.BUY_ORDER && price.buyOrder() != null ? price.buyOrder() : price.sellOffer();
		return price.lowestBin();
	}

	private static Double bin(ItemPrice price) {
		return price == null ? null : price.lowestBin();
	}

	public boolean isEmpty() {
		return prices.isEmpty();
	}
}
