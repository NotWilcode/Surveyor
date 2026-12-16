package dev.skysurveyor.money;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import dev.skysurveyor.money.MoneyStats.ItemCoins;
import dev.skysurveyor.money.ShaftValue.Part;

// rows of the per item panel (design 0.31 s5): the parts, under each the items the journal has
// coins from the journals own all time breakdown, never worked out here
public final class ItemPanel {
	public static final List<Part> PARTS = List.of(Part.MINED, Part.MINED_METAL, Part.GLOSSY, Part.OTHER, Part.CORPSES, Part.SCRAP,
			Part.CRYSTALS, Part.FOSSIL);
	// one item each, no fold
	private static final Set<Part> SINGLE = Set.of(Part.GLOSSY, Part.SCRAP, Part.CRYSTALS, Part.FOSSIL);
	// icon of a part w/ no drops yet
	private static final Map<Part, String> ICONS = Map.of(Part.GLOSSY, ShaftValue.GLOSSY, Part.SCRAP, "Suspicious Scrap", Part.CRYSTALS,
			"Jade Crystal", Part.FOSSIL, "Fossil Essence");
	private static final String GEM = "gem:";
	private static final String METAL = "metal:";

	// coins null = no price. drops = chat name + count, biggest first
	public record Item(String key, String name, Double coins, boolean counted, Map<String, Double> drops) {
		public String icon() {
			return drops.keySet().iterator().next();
		}
	}

	// icon null = none (a part w/ items)
	public record Row(Part part, String key, Double coins, List<Item> items) {
		public boolean folds() {
			return !SINGLE.contains(part);
		}

		public String name() {
			return part.displayName();
		}

		public String icon() {
			if (folds()) return null;
			return items.isEmpty() ? ICONS.get(part) : items.getFirst().icon();
		}

		// every drop of the part, for a single part's hover
		public Map<String, Double> drops() {
			Map<String, Double> all = new LinkedHashMap<>();
			for (Item item : items) item.drops.forEach((name, count) -> all.merge(name, count, Double::sum));
			return all;
		}
	}

	private ItemPanel() {
	}

	// ruleKey null = no own rule, left out. order = keys in the order shown last time, new ones after by coins
	public static List<Row> rows(MoneyStats money, Function<String, String> ruleKey, List<String> order) {
		List<Row> rows = new ArrayList<>();
		for (Part part : PARTS) {
			Map<String, Group> groups = new LinkedHashMap<>();
			Double partCoins = null;
			if (money != null) {
				for (Map<Part, Map<String, ItemCoins>> side : List.of(money.items(), money.outsideItems())) {
					Map<String, ItemCoins> items = side.get(part);
					if (items == null) continue;
					for (Map.Entry<String, ItemCoins> e : items.entrySet()) {
						ItemCoins coins = e.getValue();
						if (coins.counted()) partCoins = MoneyStats.plus(partCoins, coins.coins());
						String key = ruleKey.apply(e.getKey());
						if (key == null) continue;
						groups.computeIfAbsent(key, k -> new Group()).add(e.getKey(), coins);
					}
				}
			}
			List<Item> items = new ArrayList<>();
			groups.forEach((key, group) -> items.add(group.item(key)));
			items.sort(Comparator.comparingInt((Item item) -> shownAt(order, part, item.key)).thenComparing(item -> item.coins == null)
					.thenComparing(item -> item.coins == null ? 0 : -item.coins));
			rows.add(new Row(part, ItemRules.part(part), partCoins, List.copyOf(items)));
		}
		return List.copyOf(rows);
	}

	// so a row doesnt jump when its switch goes off. new = last
	private static int shownAt(List<String> order, Part part, String key) {
		int at = order.indexOf(part.name() + " " + key);
		return at < 0 ? Integer.MAX_VALUE : at;
	}

	public static List<String> order(List<Row> rows) {
		List<String> order = new ArrayList<>();
		for (Row row : rows) for (Item item : row.items) order.add(row.part.name() + " " + item.key);
		return order;
	}

	// gem:jade = Jade, metal:umber = Umber, part:mined = Mined gems. else the item
	public static String name(String key, String item) {
		if (key.startsWith(GEM)) return title(key.substring(GEM.length()));
		if (key.startsWith(METAL)) return title(key.substring(METAL.length()));
		for (Part part : PARTS) {
			if (ItemRules.part(part).equals(key)) return part.displayName();
		}
		return item;
	}

	private static String title(String word) {
		return word.isEmpty() ? word : word.substring(0, 1).toUpperCase(Locale.ROOT) + word.substring(1);
	}

	private static final class Group {
		private final Map<String, Double> drops = new LinkedHashMap<>();
		private final Map<String, Double> worth = new LinkedHashMap<>();
		private Double coins;
		private boolean counted;

		void add(String name, ItemCoins item) {
			drops.merge(name, item.count(), Double::sum);
			if (item.coins() != null) worth.merge(name, item.coins(), Double::sum);
			// one key = one rule, so all or none counted. not counted = 0
			counted |= item.counted();
			coins = MoneyStats.plus(coins, item.coins());
		}

		Item item(String key) {
			List<String> names = new ArrayList<>(drops.keySet());
			// biggest first, the icon + name come from it
			names.sort(Comparator.comparingDouble((String n) -> -worth.getOrDefault(n, 0.0)).thenComparingDouble(n -> -drops.get(n)));
			Map<String, Double> sorted = new LinkedHashMap<>();
			for (String n : names) sorted.put(n, drops.get(n));
			return new Item(key, name(key, names.getFirst()), coins, counted, sorted);
		}
	}
}
