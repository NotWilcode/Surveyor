package dev.skysurveyor.progression;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import dev.skysurveyor.util.Format;

// what the tab prints (design s10, mockup progression-v2). legacy § colours, no minecraft
public final class ProgressionText {
	public static final String GOLD = "§6";
	public static final String GAIN = "§a";
	public static final String LOSS = "§c";
	public static final String NONE = "§8-";

	// name, colour. colours from the Stats widget (logs 12-10: speed + fortune §6, pristine §5, cold res §b, spread §e)
	// ability ones green as in the mockup, no game source. shaft + corpse chance + cold saved have none, plain white
	private static final Map<String, String[]> STATS = new LinkedHashMap<>();

	static {
		STATS.put("pristine", new String[] {"Pristine", "§5"});
		STATS.put("mining_fortune", new String[] {"Mining Fortune", GOLD});
		STATS.put("gemstone_fortune", new String[] {"Gemstone Fortune", GOLD});
		STATS.put("fortune_per_cold", new String[] {"Mining Fortune per Cold", GOLD});
		STATS.put("mining_speed", new String[] {"Mining Speed", GOLD});
		STATS.put("gem_speed", new String[] {"Mining Speed on gems", GOLD});
		STATS.put("gemstone_spread", new String[] {"Gemstone Spread", "§e"});
		STATS.put("cold_resistance", new String[] {"Cold Resistance", "§b"});
		STATS.put("cold_saved", new String[] {"Cold from mobs saved", "§f"});
		STATS.put("msb_level", new String[] {"Ability level", GAIN});
		STATS.put("cooldown_reduction", new String[] {"Ability cooldown", GAIN});
		STATS.put("shaft_chance", new String[] {"Shaft chance", "§f"});
		STATS.put("extra_corpse_chance", new String[] {"Extra corpse chance", "§f"});
	}

	// skyblock rarity colours (lore rarity lines, logs 12-10)
	private static final Map<String, String> RARITY = Map.of("COMMON", "§f", "UNCOMMON", "§a", "RARE", "§9", "EPIC", "§5", "LEGENDARY", "§6", "MYTHIC",
			"§d", "DIVINE", "§b", "SPECIAL", "§c", "VERY_SPECIAL", "§c");

	// the games powder colours, menu cost lines (logs 11-21 to 12-07: 249 mithril §2, 515 gemstone §d, 564 glacite §b)
	private static final Map<String, String> POWDER = Map.of("mithril", "§2", "gemstone", "§d", "glacite", "§b");

	private ProgressionText() {
	}

	public static String powderColour(String powder) {
		return POWDER.getOrDefault(powder, "§f");
	}

	// 81, 5.7k, 170k, 1.2M in the powders colour
	public static String powder(String powder, double amount) {
		return powderColour(powder) + (amount < 999.5 ? Long.toString(Math.round(amount)) : two(amount));
	}

	// mithril -> Mithril Powder
	public static String powderName(String powder) {
		return Character.toUpperCase(powder.charAt(0)) + powder.substring(1) + " Powder";
	}

	// 2 digits: 1.4B, 2.3M, 610k, 7k, 0.8k. cuts at 995: 2 digits round 997k up to 1M
	public static String two(double coins) {
		double a = Math.abs(coins);
		if (a >= 995e6) return digits(a / 1e9) + "B";
		if (a >= 995e3) return digits(a / 1e6) + "M";
		if (a >= 999.5) return digits(a / 1e3) + "k";
		return String.format(Locale.ROOT, "%.1fk", a / 1e3);
	}

	private static String digits(double x) {
		return new BigDecimal(x).round(new MathContext(2)).stripTrailingZeros().toPlainString();
	}

	// 170k, 16.5M, 211.8M
	public static String price(double coins) {
		if (coins >= 999_950_000) return Format.decimal(coins / 1e9) + "B";
		if (coins >= 999_500) return Format.decimal(coins / 1e6) + "M";
		if (coins >= 999.5) return Math.round(coins / 1e3) + "k";
		return Long.toString(Math.round(coins));
	}

	public static String priceText(Double coins) {
		return coins == null ? NONE : GOLD + (coins == 0 ? "Free" : price(coins));
	}

	// +2.3M green, -190k red
	public static String gain(double coins) {
		return (coins < 0 ? LOSS + "-" : GAIN + "+") + two(coins);
	}

	public static String perMillion(Valued v) {
		return v.perMillion() == null || v.gain() <= 0 ? NONE : GAIN + "+" + two(v.perMillion());
	}

	public static String payback(Valued v) {
		// payback is in hours of shafting already
		return v.payback() == null || v.payback() == 0 ? NONE : "§f" + hours(v.payback());
	}

	// mod time at 2 digits: 17m, 8h 10m, 18h, 160h, 5,200h. no cap (nick 12-15: players want to see the 5,000 h)
	public static String hours(double h) {
		if (h < 1) return Math.max(1, Math.round(h * 60)) + "m";
		if (h < 10) {
			long m = Math.round(h * 6) * 10;
			return m % 60 == 0 ? m / 60 + "h" : m / 60 + "h " + m % 60 + "m";
		}
		return String.format(Locale.ROOT, "%,d", new BigDecimal(h).round(new MathContext(2)).longValue()) + "h";
	}

	// how long a consumable runs: 1h, 51m
	public static String lasts(double minutes) {
		return "§f" + hours(minutes / 60);
	}

	// a points price: 8.3M, 59k
	public static String each(double coins) {
		if (coins == 0) return "Free";
		if (coins >= 999_950) return Format.decimal(coins / 1e6) + "M";
		if (coins >= 999.5) return digits(coins / 1e3) + "k";
		return Long.toString(Math.round(coins));
	}

	// 2, 0.1, 1.7
	public static String points(double x) {
		double a = Math.abs(x);
		if (Math.abs(a - Math.rint(a)) < 1e-9) return Long.toString(Math.round(a));
		return new BigDecimal(a).round(new MathContext(2)).stripTrailingZeros().toPlainString();
	}

	// where a bundle gets u, after its name: "to 140 Cold Resistance"
	public static String target(Rules.Rule rule, double total) {
		return "to " + points(total) + " " + statName(rule.of());
	}

	public static String statName(String stat) {
		Rules.Rule rule = rule(stat);
		if (rule != null) return rule.name() + " level";
		String[] s = STATS.get(stat);
		return s == null ? stat : s[0];
	}

	// a rules level stat (rule:freezing_spread), null = a plain stat
	private static Rules.Rule rule(String stat) {
		return stat.startsWith(Rules.LEVEL) ? Upgrades.current().rule(stat.substring(Rules.LEVEL.length())) : null;
	}

	public static String statColour(String stat) {
		Rules.Rule rule = rule(stat);
		// the colour of what it gives
		if (rule != null) return statColour(Upgrades.name(rule.gives().keySet().iterator().next()));
		String[] s = STATS.get(stat);
		return s == null ? "§f" : s[1];
	}

	// +2 Pristine, -4% Ability cooldown, in the stats colour
	public static String stat(String stat, double points) {
		String colour = statColour(stat);
		if (stat.equals("cooldown_reduction")) return colour + (points > 0 ? "-" : "+") + points(points) + "% " + statName(stat);
		String unit = stat.equals("shaft_chance") || stat.equals("extra_corpse_chance") || stat.equals("cold_saved") ? "%" : "";
		return colour + (points < 0 ? "-" : "+") + points(points) + unit + " " + statName(stat);
	}

	// the points a stat adds, its part of the gain, biggest gain first
	public record Gives(String stat, double points, double gain, Double pointPrice) {
	}

	public static List<Gives> gives(Valued v) {
		List<Gives> out = new ArrayList<>();
		for (Valued.StatPart p : v.parts()) out.add(new Gives(p.stat(), p.points(), p.gain(), p.pointPrice()));
		out.sort(Comparator.comparingDouble((Gives g) -> Math.abs(g.gain())).reversed());
		return out;
	}

	// what a step rule adds on top of the stats bought: the stat (no side), its points, the rules name
	public record Extra(String stat, double points, String rule) {
	}

	public static List<Extra> extras(Valued v) {
		List<Extra> out = new ArrayList<>();
		v.derived().forEach((key, x) -> {
			if (x == 0) return;
			String from = "";
			for (Rules.Rule r : Upgrades.current().rules()) {
				if (r.gives().containsKey(key)) from = r.name();
			}
			out.add(new Extra(Upgrades.name(key), x, from));
		});
		return out;
	}

	public static String rarity(String tier) {
		String c = tier == null ? null : RARITY.get(tier);
		return c == null ? "§f" : c;
	}

	// a chips name, in its first stats colour
	public static String chipColour(ProgressionList.Chip chip) {
		return statColour(chip.stats().getFirst());
	}

	// the game's default tree name, cut at scale 4 otherwise
	public static String tree(String name) {
		return name.startsWith("Heart of the Mountain") ? "HOTM" + name.substring("Heart of the Mountain".length()) : name;
	}
}
