package dev.skysurveyor.money;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.stream.Stream;

import dev.skysurveyor.data.ItemNames;
import dev.skysurveyor.data.Ladder;
import dev.skysurveyor.journal.JournalStats;
import dev.skysurveyor.journal.JournalStats.Drops;
import dev.skysurveyor.journal.JournalStats.ItemDrop;
import dev.skysurveyor.money.MoneyStats.CorpseCoins;
import dev.skysurveyor.money.MoneyStats.ItemCoins;
import dev.skysurveyor.money.MoneyStats.TypeCoins;
import dev.skysurveyor.money.ShaftValue.Part;
import dev.skysurveyor.settings.MoneySettings;
import dev.skysurveyor.settings.MoneySettings.GemTier;
import dev.skysurveyor.util.Format;

// §-coded lines, "" = small gap, items cut to fit maxHeight
public final class CoinBreakdown {
	public static final String SHIFT_HINT = "§7Hold §fShift §7for the short version";
	// vanilla tooltip line, 2 px under the title
	public static final int LINE_HEIGHT = 10;
	private static final int TITLE_GAP = 2;
	// display choice
	public static final int GAP_HEIGHT = 4;
	// display choice
	private static final int MOST_ITEMS = 5;

	public static final String SALES = "Vanguard sales";

	private CoinBreakdown() {
	}

	private static boolean sold(MoneyStats money) {
		return money.sold() != null && Math.round(money.sold()) != 0;
	}

	// coins / h hover line, null = as dropped or nothing rare (design 0.32 s4)
	public static String rare(RareDrops rare) {
		if (rare == null || Math.round(rare.avg()) == 0 && Math.round(rare.dropped()) == 0) return null;
		return "§7Rare drops at avg §6+" + Coins.format(rare.avg()) + " §8(dropped " + Coins.format(rare.dropped()) + ")";
	}

	// beforeOutside = has sessions from before outside coins were saved
	public static List<String> detailed(MoneyStats money, Double perHour, long timeMillis, boolean beforeOutside, Double tax,
			int maxHeight) {
		return fit(MOST_ITEMS, maxHeight, items -> detailedWith(money, perHour, timeMillis, beforeOutside, tax, items));
	}

	// tax null = none taken off, breakMillis = not counted per hour
	public static List<String> session(MoneyStats money, Double perHour, long breakMillis, Double tax, MoneySettings settings,
			int maxHeight) {
		return fit(MOST_ITEMS, maxHeight, items -> sessionWith(money, perHour, breakMillis, tax, settings, items, true));
	}

	// shift: parts + items left out
	public static List<String> sessionShort(MoneyStats money, Double perHour, long breakMillis, Double tax, MoneySettings settings) {
		return sessionWith(money, perHour, breakMillis, tax, settings, 0, false);
	}

	private static List<String> sessionWith(MoneyStats money, Double perHour, long breakMillis, Double tax, MoneySettings settings,
			int items, boolean detailed) {
		List<String> lines = new ArrayList<>();
		lines.add("§fCoins this session");
		gap(lines);
		boolean outside = !money.outsideItems().isEmpty();
		if (!money.items().isEmpty()) {
			lines.add("§fShafts " + coinsOrNoPrice(money.coins(), money.ironman()));
			if (detailed) {
				for (Part part : shownParts(money)) {
					lines.add("  §7" + part.displayName() + " " + coinsOrNoPrice(money.parts().get(part), money.ironman()));
				}
			}
		}
		if (outside) {
			lines.add("§fOutside shafts " + coinsOrNoPrice(money.outside(), money.ironman()));
			if (detailed) addRows(lines, outsideRows(money), items, "  ", true, money.ironman());
		}
		if (sold(money)) lines.add("§f" + SALES + " " + coins(money.sold()));
		if (detailed) addNotCounted(lines, List.of(money.items(), money.outsideItems()), items);
		gap(lines);
		double income = money.income();
		double costs = money.costs();
		lines.add("§7Earned " + coins(income));
		if (Math.round(costs) != 0 || !money.spent().isEmpty()) {
			lines.add("§7Spent " + coins(costs));
			if (detailed) for (Spend.Line line : money.spent()) lines.add("  " + spentRow(line).text() + " " + spentCoins(line, money.ironman()));
			lines.add("§fNet " + coins(income + costs));
		}
		gap(lines);
		lines.add("§7Per hour " + (perHour == null ? "§8after " + JournalStats.MIN_RATE_MILLIS / 60_000 + " minutes" : coins(perHour)));
		if (perHour != null && breakMillis > 0) lines.add("§8Breaks left out: " + Format.duration(breakMillis));
		// no per shaft, nobody used it (nick, 12-08). hud line keeps it
		gap(lines);
		lines.add(pricing(settings));
		if (tax != null && Math.round(tax) > 0) lines.add(taxLine(tax));
		long unpriced = unpriced(money);
		if (unpriced > 0) lines.add(unpriced(unpriced, money.ironman()));
		if (detailed) {
			gap(lines);
			lines.add(SHIFT_HINT);
		}
		return lines;
	}

	private static String pricing(MoneySettings settings) {
		if (settings.isIronman()) return "§7Ironman: NPC sell prices";
		return "§7Gems as " + gemTierName(settings) + ", " + sellName(settings);
	}

	public static String gemTierName(MoneySettings settings) {
		return settings.gemTier() == GemTier.FINE ? "Fine" : "Flawless";
	}

	public static String sellName(MoneySettings settings) {
		return sellName(ItemRules.Sell.of(settings.sellPrice()));
	}

	// a parts own pick, else Sell price
	public static String sellName(MoneySettings settings, Part part) {
		ItemRules.Sell own = settings.rules().sell(part, null);
		return own == null ? sellName(settings) : sellName(own);
	}

	public static String sellName(ItemRules.Sell sell) {
		return switch (sell) {
			case INSTA_SELL -> "insta-sell";
			case SELL_OFFER -> "sell offer";
			case BEST -> "insta-sell or NPC";
			case NPC -> "NPC";
		};
	}

	// earned + this = hypixels sell screens
	private static String taxLine(double tax) {
		return "§7Bazaar tax taken off: " + Coins.format(tax);
	}

	private static long unpriced(MoneyStats money) {
		return Stream.concat(money.items().values().stream(), money.outsideItems().values().stream())
				.flatMap(m -> m.values().stream()).filter(i -> i.coins() == null).count();
	}

	public static List<String> outside(MoneyStats money, int maxHeight) {
		return fit(MOST_ITEMS * 2, maxHeight, items -> {
			List<String> lines = new ArrayList<>();
			outsidePart(lines, money, null, items);
			addNotCounted(lines, List.of(money.outsideItems()), items);
			lines.add("");
			lines.add("§8Mined in the Dwarven Mines, not in a shaft");
			return lines;
		});
	}

	// income null = no share
	private static void outsidePart(List<String> lines, MoneyStats money, Double income, int items) {
		if (money.outsideItems().isEmpty()) return;
		Double total = money.outside();
		String share = total != null && total > 0 && income != null && income > 0 ? " §8" + share(total / income) : "";
		gap(lines);
		lines.add("§fOutside shafts " + coinsOrNoPrice(total, money.ironman()) + share);
		addRows(lines, outsideRows(money), items, "  ", true, money.ironman());
	}

	private static List<Row> outsideRows(MoneyStats money) {
		List<Row> rows = new ArrayList<>();
		money.outsideItems().forEach((part, partItems) -> rows.addAll(itemRows(part, partItems)));
		return rows;
	}

	// minus ones rounding to 0 w/ all priced
	private static List<Part> shownParts(MoneyStats money) {
		List<Part> parts = new ArrayList<>();
		for (Part part : Part.values()) {
			Map<String, ItemCoins> partItems = money.items().getOrDefault(part, Map.of());
			// only not counted = not a source
			if (partItems.values().stream().noneMatch(ItemCoins::counted)) continue;
			Double total = money.parts().get(part);
			if (total != null && Math.round(total) == 0 && partItems.values().stream().allMatch(i -> i.coins() != null)) continue;
			parts.add(part);
		}
		return parts;
	}

	private static List<String> fit(int most, int maxHeight, IntFunction<List<String>> build) {
		List<String> lines = List.of();
		for (int items = most; items >= 0; items--) {
			lines = build.apply(items);
			if (height(lines) <= maxHeight) break;
		}
		return lines;
	}

	public static int height(List<String> lines) {
		int height = lines.size() > 1 ? TITLE_GAP : 0;
		for (String line : lines) height += line.isEmpty() ? GAP_HEIGHT : LINE_HEIGHT;
		return height;
	}

	private static void gap(List<String> lines) {
		if (!lines.isEmpty() && !lines.getLast().isEmpty()) lines.add("");
	}

	private static List<String> detailedWith(MoneyStats money, Double perHour, long timeMillis, boolean beforeOutside, Double tax,
			int items) {
		List<String> lines = new ArrayList<>();
		lines.add("§fWhere your coins came from");
		double income = money.income();
		double costs = money.costs();
		for (Part part : shownParts(money)) {
			Double total = money.parts().get(part);
			String share = total != null && total > 0 && income > 0 ? " §8" + share(total / income) : "";
			gap(lines);
			lines.add("§f" + part.displayName() + " " + coinsOrNoPrice(total, money.ironman()) + share);
			List<Row> rows = part == Part.CORPSES ? corpseRows(money) : itemRows(part, money.items().get(part));
			addRows(lines, rows, items, "  ", true, money.ironman());
		}
		outsidePart(lines, money, income, items);
		if (sold(money)) {
			String share = money.sold() > 0 && income > 0 ? " §8" + share(money.sold() / income) : "";
			gap(lines);
			lines.add("§f" + SALES + " " + coins(money.sold()) + share);
		}
		if (!money.spent().isEmpty()) {
			gap(lines);
			lines.add("§fConsumables " + coinsOrNoPrice(money.spentCoins(), money.ironman()));
			addRows(lines, spentRows(money), items, "  ", true, money.ironman());
		}
		addNotCounted(lines, List.of(money.items(), money.outsideItems()), items);
		gap(lines);
		if (Math.round(costs) != 0) {
			lines.add("§7Earned " + coins(income));
			lines.add("§7Spent " + coins(costs));
			lines.add("§fNet " + coins(income + costs));
			gap(lines);
		}
		if (money.perShaft() != null) {
			lines.add("§7Avg per shaft " + coins(money.perShaft()) + " §8(" + money.valued() + " shafts)");
		}
		if (perHour != null) {
			lines.add("§7Coins / h " + coins(perHour) + " §8(" + Format.duration(timeMillis) + ")");
		}
		if (tax != null && Math.round(tax) > 0) lines.add(taxLine(tax));
		if (beforeOutside) lines.add("§8Outside shafts counted since 0.24.0");
		long unpriced = unpriced(money);
		if (unpriced > 0) lines.add(unpriced(unpriced, money.ironman()));
		gap(lines);
		lines.add(SHIFT_HINT);
		return lines;
	}

	// one per source for the stats bars, coins null = no price
	public record Source(String name, Double coins, Double share, List<String> tooltip) {
	}

	public static List<Source> sources(MoneyStats money, int maxHeight) {
		List<Source> sources = new ArrayList<>();
		double income = money.income();
		for (Part part : shownParts(money)) {
			Double total = money.parts().get(part);
			List<Row> rows = part == Part.CORPSES ? corpseRows(money) : itemRows(part, money.items().get(part));
			sources.add(source(part.displayName(), total, income, rows, money.ironman(), maxHeight, null));
		}
		if (!money.outsideItems().isEmpty()) {
			sources.add(source("Outside shafts", money.outside(), income, outsideRows(money), money.ironman(), maxHeight,
					"§8Mined in the Dwarven Mines, not in a shaft"));
		}
		if (sold(money)) sources.add(source(SALES, money.sold(), income, List.of(), money.ironman(), maxHeight, null));
		if (!money.spent().isEmpty()) {
			sources.add(source("Consumables", money.spentCoins(), income, spentRows(money), money.ironman(), maxHeight, null));
		}
		return sources;
	}

	private static Source source(String name, Double total, double income, List<Row> rows, boolean ironman, int maxHeight, String note) {
		Double share = total != null && total > 0 && income > 0 ? total / income : null;
		List<String> tooltip = fit(MOST_ITEMS * 2, maxHeight, items -> {
			List<String> lines = new ArrayList<>();
			lines.add("§f" + name + " " + coinsOrNoPrice(total, ironman) + (share == null ? "" : " §8" + share(share)));
			gap(lines);
			addRows(lines, rows, items, "", true, ironman);
			if (total != null && total < 0) {
				gap(lines);
				lines.add("§8A cost, not in the shares");
			}
			if (note != null) {
				gap(lines);
				lines.add(note);
			}
			return lines;
		});
		return new Source(name, total, share, tooltip);
	}

	public static List<String> basic(MoneyStats money, Double perHour, long timeMillis) {
		List<String> lines = new ArrayList<>();
		lines.add("§fWhere your coins came from");
		gap(lines);
		money.parts().forEach((part, coins) -> {
			if (Math.round(coins) != 0) lines.add("§7" + part.displayName() + " " + coins(coins));
		});
		if (money.outside() != null && Math.round(money.outside()) != 0) lines.add("§7Outside shafts " + coins(money.outside()));
		if (sold(money)) lines.add("§7" + SALES + " " + coins(money.sold()));
		Double spent = money.spentCoins();
		if (spent != null && Math.round(spent) != 0) lines.add("§7Consumables " + coins(spent));
		gap(lines);
		if (money.perShaft() != null) {
			lines.add("§7Avg per shaft " + coins(money.perShaft()) + " §8(" + money.valued() + " shafts)");
		}
		if (perHour != null) {
			lines.add("§7Coins / h " + coins(perHour) + " §8(" + Format.duration(timeMillis) + ")");
		}
		return lines;
	}

	// corpse null = no prices, drops null = no loot seen
	public static List<String> corpse(String type, int looted, CorpseCoins corpse, Drops drops, int maxHeight, boolean ironman) {
		return fit(MOST_ITEMS * 2, maxHeight, items -> corpseWith(type, looted, corpse, drops, items, ironman));
	}

	private static List<String> corpseWith(String type, int looted, CorpseCoins corpse, Drops drops, int items, boolean ironman) {
		List<String> lines = new ArrayList<>();
		lines.add("§f" + type + " corpses");
		gap(lines);
		if (corpse != null) {
			String counted = corpse.corpses() == looted ? corpse.corpses() + " corpses"
					: corpse.corpses() + " of " + looted + " with loot seen";
			lines.add("§7Total " + coins(corpse.net()) + " §8(" + counted + ")");
			lines.add("§7Avg " + coins(corpse.each()) + " §7each");
			if (Math.round(corpse.keys()) != 0) {
				lines.add("  §7Loot " + coins(corpse.loot() / corpse.corpses()) + " §7each");
				lines.add("  §7Key " + coins(corpse.keys() / corpse.corpses()) + " §7each");
			}
		} else {
			lines.add("§8No prices yet");
		}
		if (drops != null && !drops.items().isEmpty() && items > 0) {
			gap(lines);
			lines.add("§fLoot §8drop chance" + (drops.corpses() == looted ? "" : " (" + drops.corpses() + " corpses seen)"));
			List<Row> rows = new ArrayList<>();
			drops.items().entrySet().stream()
					.sorted(Comparator.comparingInt((Map.Entry<String, ItemDrop> e) -> -e.getValue().corpses()))
					.forEach(e -> {
						ItemCoins priced = corpse == null ? null : corpse.items().get(e.getKey());
						rows.add(new Row("§b" + chance(e.getValue().chance(drops.corpses())) + " "
								+ ItemNames.current().styled(e.getKey(), Format.number(e.getValue().count())), priced == null ? null : priced.coins(),
								priced == null || priced.counted()));
					});
			addRows(lines, rows, items, "", corpse != null, ironman);
		}
		if (corpse != null && corpse.unpriced() > 0) lines.add(unpriced(corpse.unpriced(), ironman));
		return lines;
	}

	// share null = no type made coins
	public static List<String> shaftType(String name, TypeCoins type, Double share, Function<String, String> variantNames) {
		List<String> lines = new ArrayList<>();
		lines.add("§f" + name + " mined shafts");
		gap(lines);
		lines.add("§7Avg " + coins(type.each()) + " §7per mined shaft §8(" + type.shafts() + (type.shafts() == 1 ? " shaft)" : " shafts)"));
		lines.add("§7Best " + coins(type.best()));
		lines.add("§7Total " + coins(type.coins()));
		if (share != null) lines.add("§7Share of all mined shaft coins §f" + (share <= 0 ? "0%" : share(share)) + " §8(the bar)");
		List<String> parts = new ArrayList<>();
		type.parts().forEach((part, coins) -> {
			if (Math.round(coins / type.shafts()) != 0) parts.add("§7" + part.displayName() + " " + coins(coins / type.shafts()));
		});
		if (!parts.isEmpty()) {
			gap(lines);
			lines.add("§fPer shaft §8(avg)");
			lines.addAll(parts);
		}
		if (type.variants().size() > 1) {
			gap(lines);
			lines.add("§fPer variant §8(avg)");
			type.variants().forEach((variant, avg) -> lines.add(variantNames.apply(variant) + " " + coins(avg.each())
					+ " §8(" + avg.shafts() + (avg.shafts() == 1 ? " shaft)" : " shafts)")));
		}
		return lines;
	}

	// under 10% w/ a decimal, rare drops matter
	static String chance(double fraction) {
		double percent = 100 * fraction;
		return percent >= 9.95 ? Math.round(percent) + "%" : String.format(Locale.ROOT, "%.1f%%", percent);
	}

	// not counted = item rules, last + greyed
	private record Row(String text, Double coins, boolean counted) {
		Row(String text, Double coins) {
			this(text, coins, true);
		}
	}

	// counted only, the rest is addNotCounted
	private static List<Row> itemRows(Part part, Map<String, ItemCoins> items) {
		List<Row> rows = new ArrayList<>();
		items.forEach((item, coins) -> {
			if (coins.counted()) rows.add(new Row(ItemNames.current().styled(item, count(part, item, coins.count())), coins.coins()));
		});
		return rows;
	}

	// "Glossy Gemstone x12 not counted", merged over parts. items 0 = none
	private static void addNotCounted(List<String> lines, List<Map<Part, Map<String, ItemCoins>>> from, int items) {
		if (items == 0) return;
		Map<String, Double> counts = new LinkedHashMap<>();
		Map<String, Part> parts = new LinkedHashMap<>();
		for (Map<Part, Map<String, ItemCoins>> byPart : from) {
			byPart.forEach((part, partItems) -> partItems.forEach((item, coins) -> {
				if (coins.counted()) return;
				counts.merge(item, coins.count(), Double::sum);
				parts.putIfAbsent(item, part);
			}));
		}
		if (counts.isEmpty()) return;
		gap(lines);
		List<String> names = counts.keySet().stream().sorted().toList();
		int shown = names.size() <= items + 1 ? names.size() : items;
		for (String item : names.subList(0, shown)) {
			lines.add(notCounted(item + " x" + count(parts.get(item), item, counts.get(item))));
		}
		if (shown < names.size()) lines.add(notCounted((names.size() - shown) + " more"));
	}

	public static String notCounted(String text) {
		return "§8" + text + " not counted";
	}

	private static List<Row> spentRows(MoneyStats money) {
		return money.spent().stream().map(CoinBreakdown::spentRow).toList();
	}

	// "2x Filet O' Fortune"
	private static Row spentRow(Spend.Line line) {
		return new Row("§7" + (line.count() > 1 ? line.count() + "x " : "") + line.consumable().item(), line.coins());
	}

	// ironman w/o npc price costs 0
	private static String spentCoins(Spend.Line line, boolean ironman) {
		return line.coins() != null && line.coins() == 0 ? "§8used" : coinsOrNoPrice(line.coins(), ironman);
	}

	private static List<Row> corpseRows(MoneyStats money) {
		List<Row> rows = new ArrayList<>();
		money.corpses().forEach((type, corpse) -> rows.add(new Row(corpse.corpses() + " " + type
				+ (corpse.corpses() == 1 ? " corpse" : " corpses"), corpse.loot())));
		return rows;
	}

	// biggest first, unpriced last
	private static void addRows(List<String> lines, List<Row> rows, int items, String indent, boolean withCoins, boolean ironman) {
		if (items == 0) return;
		List<Row> sorted = rows.stream().sorted(Comparator.comparing((Row r) -> !r.counted()).thenComparing(r -> r.coins() == null)
				.thenComparing(r -> r.coins() == null ? 0 : -Math.abs(r.coins()))).toList();
		// "1 more" takes the same room lol
		int shown = sorted.size() <= items + 1 ? sorted.size() : items;
		for (Row row : sorted.subList(0, shown)) {
			String coins = !withCoins ? "" : " " + (row.counted() ? coinsOrNoPrice(row.coins(), ironman) : "§8not counted");
			lines.add(indent + "§7" + row.text() + coins);
		}
		if (shown == sorted.size()) return;
		Double rest = null;
		for (Row row : sorted.subList(shown, sorted.size())) rest = MoneyStats.plus(rest, row.coins());
		lines.add(indent + "§8" + (sorted.size() - shown) + " more" + (rest == null || !withCoins ? "" : " " + coins(rest)));
	}

	private static String coinsOrNoPrice(Double coins, boolean ironman) {
		return coins == null ? noPrice(ironman) : coins(coins);
	}

	public static String noPrice(boolean ironman) {
		return ironman ? "§8no NPC price" : "§8no price";
	}

	// ironman: expected, so not red
	public static String unpriced(long count, boolean ironman) {
		return (ironman ? "§8" : "§c") + unpricedText(count, ironman);
	}

	public static String unpricedText(long count, boolean ironman) {
		String items = count + (count == 1 ? " item" : " items");
		return items + (ironman ? " with no NPC price" : " without a price");
	}

	private static String share(double fraction) {
		long percent = Math.round(100 * fraction);
		return percent == 0 ? "<1%" : percent + "%";
	}

	// 1 decimal like fine gems, raw metal whole
	public static String count(Part part, String item, double count) {
		boolean decimal = part == Part.MINED || part == Part.MINED_METAL && Ladder.metal(item) == null;
		if (decimal) return Format.decimal(count);
		return Format.number(Math.round(count));
	}

	public static String coins(double coins) {
		return (Math.round(coins) < 0 ? "§c" : "§6") + Coins.signed(coins);
	}
}
