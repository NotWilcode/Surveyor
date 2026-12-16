package dev.skysurveyor.progression;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;

import dev.skysurveyor.calc.GameData;
import dev.skysurveyor.calc.ShaftModel;
import dev.skysurveyor.calc.YourNumbers;
import dev.skysurveyor.progression.Upgrades.Part;
import dev.skysurveyor.progression.Upgrades.Upgrade;

// what an upgrade adds for u (progression-design.md s2): gain = leaving w/ it - leaving now, coins/h
// perMillion = gain per 1M spent (the sort), payback = hours of shafting. null = no price
// step = the stats it adds on top of what u have. parts = each stat alone
// derived = what the step rules add on top (freezing spread), in the gain already
public record Valued(double gain, Double price, Double perMillion, Double payback, Map<String, Double> step, List<StatPart> parts,
		Map<String, Double> derived) {
	// points = shaft side, tunnel side if only there. pointPrice = price x its share of the parts / points, null = no price or no gain
	public record StatPart(String stat, double points, double gain, Double pointPrice) {
	}

	// what u have in that place now (slice 2 fills it). tier -1 = nothing, rarity -1 = the top items own
	// stats = whats in that place if not one of the tiers (a replaced part, another gem), null = the tiers
	public record Have(int tier, int rarity, boolean unlocked, Map<String, Double> stats) {
		public static final Have NONE = new Have(-1, -1, false, null);

		public Have(int tier) {
			this(tier, -1, true, null);
		}

		public Map<String, Double> statsOf(Upgrade u) {
			return stats != null ? stats : tier >= 0 ? u.stats(tier, rarity) : Map.of();
		}
	}

	// one player: ur numbers + what the engine needs. gemPrices = coins per fine like the calculator
	public static final class Player {
		private final YourNumbers numbers;
		private final StatMap.Context context;
		private final Map<String, Double> gemPrices;
		private final Upgrades.Game game;
		private final GameData data;
		private final double leaving;
		private final Rules.State rules;

		public Player(YourNumbers numbers, StatMap.Context context, Map<String, Double> gemPrices, Upgrades.Game game, GameData data) {
			this(numbers, context, gemPrices, game, data, Rules.State.NONE);
		}

		public Player(YourNumbers numbers, StatMap.Context context, Map<String, Double> gemPrices, Upgrades.Game game, GameData data, Rules.State rules) {
			this.rules = rules;
			this.numbers = numbers;
			this.context = context;
			this.gemPrices = Map.copyOf(gemPrices);
			this.game = game;
			this.data = data;
			this.leaving = run(numbers);
		}

		// coins/h of the loop now
		public double leaving() {
			return leaving;
		}

		public YourNumbers numbers() {
			return numbers;
		}

		public Rules.State rules() {
			return rules;
		}

		// the step rules go in here, so every gain, part and consumable counts them
		public YourNumbers with(Map<String, Double> stats) {
			return StatMap.apply(numbers, Rules.expand(stats, rules), context, game, data);
		}

		// u after buying it: numbers, totals, rule levels and ability level moved. for the buy order
		public Player after(Map<String, Double> stats) {
			int level = context.boostLevel() + (int) Math.round(StatMap.split(stats).shaft("msb_level"));
			StatMap.Context next = game.hasLevel(level) ? context.withBoost(level, context.boostGemSpeed()) : context;
			return new Player(with(stats), next, gemPrices, game, data, rules.after(stats));
		}

		public double gain(Map<String, Double> stats) {
			return run(with(stats)) - leaving;
		}

		// u as if a consumable was never on. share = part of ur measured blocks it was on (design 8.2). flat stats only, no cooldown cut
		public Player off(Map<String, Double> stats, double share) {
			double part = Math.min(1, share);
			if (!(part > 0)) return this;
			Rules.State off = rules.off(stats, part);
			Map<String, Double> minus = new LinkedHashMap<>();
			stats.forEach((key, x) -> {
				if (!key.startsWith(Rules.LEVEL)) minus.put(key, -x * part);
			});
			// not expand: only the blocks it was on lose a step
			Rules.moved(rules, off).forEach((key, x) -> minus.merge(key, x, Double::sum));
			return new Player(StatMap.apply(numbers, minus, context, game, data), context, gemPrices, game, data, off);
		}

		// what 1 point of a stat adds, coins/h
		public double point(String stat) {
			return gain(Map.of(stat, 1.0));
		}

		private double run(YourNumbers n) {
			return ShaftModel.run(n, gemPrices, null, data).leaving() * 3600;
		}
	}

	public static Valued of(Player player, Map<String, Double> step, Double price) {
		return of(player::gain, step, price, Rules.derived(step, player.rules()));
	}

	private static Valued of(ToDoubleFunction<Map<String, Double>> gainOf, Map<String, Double> step, Double price, Map<String, Double> derived) {
		double gain = gainOf.applyAsDouble(step);
		Set<String> names = new LinkedHashSet<>();
		for (String key : step.keySet()) names.add(Upgrades.name(key));
		List<double[]> raw = new ArrayList<>();
		double positive = 0;
		for (String name : names) {
			Map<String, Double> alone = new LinkedHashMap<>();
			step.forEach((key, x) -> {
				if (Upgrades.name(key).equals(name)) alone.put(key, x);
			});
			// one stat = the whole run, no 2nd run
			double part = names.size() == 1 ? gain : gainOf.applyAsDouble(alone);
			StatMap.Sides sides = StatMap.split(alone);
			double points = sides.shaft(name) != 0 ? sides.shaft(name) : sides.tunnel(name);
			raw.add(new double[] {points, part});
			if (part > 0) positive += part;
		}
		List<StatPart> parts = new ArrayList<>();
		int i = 0;
		for (String name : names) {
			double points = raw.get(i)[0];
			double part = raw.get(i)[1];
			i++;
			Double pointPrice = price == null || price <= 0 || part <= 0 || points == 0 ? null : price * part / positive / Math.abs(points);
			parts.add(new StatPart(name, points, part, pointPrice));
		}
		Double perMillion = price == null || price <= 0 ? null : gain / (price / 1e6);
		Double payback = price == null || gain <= 0 ? null : price / gain;
		return new Valued(gain, price, perMillion, payback, Map.copyOf(step), List.copyOf(parts), Map.copyOf(derived));
	}

	// mine = what u have per upgrade id, prices = item id (Part.key) -> coins
	public static Valued of(Player player, Upgrades all, Upgrade upgrade, int tier, Function<String, Have> mine, Map<String, Double> prices) {
		return of(player, step(all, upgrade, tier, mine), price(upgrade, tier, mine.apply(upgrade.id()), prices));
	}

	// the stats going from what u have to that tier
	public static Map<String, Double> step(Upgrades all, Upgrade upgrade, int tier, Function<String, Have> mine) {
		Have have = mine.apply(upgrade.id());
		if (!upgrade.boosts().isEmpty()) return recomb(all, upgrade, mine);
		return step(have.statsOf(upgrade), upgrade.stats(tier, have.rarity()));
	}

	// a recomb: every row it bumps that u have, 1 rarity up
	private static Map<String, Double> recomb(Upgrades all, Upgrade upgrade, Function<String, Have> mine) {
		Map<String, Double> out = new LinkedHashMap<>();
		for (String id : upgrade.boosts()) {
			Upgrade row = all.get(id);
			Have have = mine.apply(id);
			if (row == null || have.tier() < 0) continue;
			Map<String, Double> up = row.recombStats(have.tier(), have.rarity());
			if (up == null) continue;
			step(row.stats(have.tier(), have.rarity()), up).forEach((key, x) -> out.merge(key, x, Double::sum));
		}
		return out;
	}

	// to - from. cooldown cuts multiply (wiki: tank 10% + abyssal miner 10% = 32.4 s of 40)
	public static Map<String, Double> step(Map<String, Double> from, Map<String, Double> to) {
		Map<String, Double> out = new LinkedHashMap<>();
		Set<String> keys = new LinkedHashSet<>(to.keySet());
		keys.addAll(from.keySet());
		for (String key : keys) {
			double a = from.getOrDefault(key, 0.0);
			double b = to.getOrDefault(key, 0.0);
			double x = Upgrades.name(key).equals("cooldown_reduction") ? 100 * (1 - (1 - b / 100) / (1 - a / 100)) : b - a;
			if (x != 0) out.put(key, x);
		}
		return out;
	}

	// two steps bought together. cooldown cuts multiply, the rest adds up
	public static Map<String, Double> merge(Map<String, Double> a, Map<String, Double> b) {
		Map<String, Double> out = new LinkedHashMap<>(a);
		b.forEach((key, x) -> out.merge(key, x,
				(one, two) -> Upgrades.name(key).equals("cooldown_reduction") ? 100 * (1 - (1 - one / 100) * (1 - two / 100)) : one + two));
		return out;
	}

	// null = cant be bought or a part has no price. steps: every tier from urs up, else the cheaper of buy and forge
	// what u replace isnt sold back, but a swapped pet or pet item is (design s7)
	public static Double price(Upgrade upgrade, int tier, Have have, Map<String, Double> prices) {
		return price(upgrade, tier, have, prices, Map.of(), false);
	}

	static Double price(Upgrade upgrade, int tier, Have have, Map<String, Double> prices, Map<String, Double> paid, boolean keep) {
		List<Part> bill = bill(upgrade, tier, have, prices, paid, keep);
		if (bill == null) return null;
		double total = cost(bill, prices);
		Double back = soldBack(upgrade, tier, have, prices);
		if (back != null) total = Math.max(0, total - back);
		if (!have.unlocked() && !upgrade.unlock().isEmpty()) {
			Double unlock = sum(upgrade.unlock(), prices);
			if (unlock == null) return null;
			total += unlock;
		}
		return total;
	}

	// what u pay for, w/o the slots unlock. null = no price
	// paid = part id -> how many of the forges parts are in what u have. keep = whats on urs has to come along, so only the forge
	static List<Part> bill(Upgrade upgrade, int tier, Have have, Map<String, Double> prices, Map<String, Double> paid, boolean keep) {
		if (!upgrade.steps()) return route(upgrade, tier, have.tier(), prices, paid, keep);
		List<Part> out = new ArrayList<>();
		for (int t = Math.max(0, have.tier() + 1); t <= tier; t++) {
			List<Part> buy = upgrade.tiers().get(t).buy();
			if (sum(buy, prices) == null) return null;
			out.addAll(buy);
		}
		return out;
	}

	// x355 to x655: urs is free, the ones in between are forged from it too
	private static List<Part> route(Upgrade upgrade, int tier, int from, Map<String, Double> prices, Map<String, Double> paid, boolean keep) {
		Upgrades.Tier target = upgrade.tiers().get(tier);
		List<Part> buy = keep || sum(target.buy(), prices) == null ? null : target.buy();
		List<Part> forge = new ArrayList<>();
		List<Part> parts = less(target.forge(), paid);
		for (Part p : parts) {
			int at = from < 0 ? -1 : upgrade.tierOf(p.id());
			if (at >= 0 && at == from) continue;
			List<Part> made = at > from && at < tier ? route(upgrade, at, from, prices, paid, keep) : List.of(p);
			if (made == null || sum(made, prices) == null && !made.isEmpty()) return buy;
			forge.addAll(made);
		}
		if (parts.isEmpty()) return buy;
		return buy != null && cost(buy, prices) <= cost(forge, prices) ? buy : forge;
	}

	// all of them priced
	private static double cost(List<Part> parts, Map<String, Double> prices) {
		Double total = sum(parts, prices);
		return total == null ? 0 : total;
	}

	// a pet or pet item u swap out is still yours to sell. lowest bin, no ah tax. null = nothing sold
	public static Double soldBack(Upgrade upgrade, int tier, Have have, Map<String, Double> prices) {
		if (upgrade.steps() || have.tier() < 0 || have.tier() >= tier || have.stats() != null) return null;
		String sold = sold(upgrade, have.tier());
		return sold == null || sold.equals(sold(upgrade, tier)) ? null : prices.get(sold);
	}

	// the price key of what goes, null = not a pet row
	static String sold(Upgrade upgrade, int tier) {
		Upgrades.Tier t = upgrade.tiers().get(tier);
		if (t.held() != null) return t.held();
		return t.rarity() == null || t.buy().isEmpty() ? null : t.buy().getFirst().key();
	}

	static List<Part> less(List<Part> parts, Map<String, Double> paid) {
		if (paid.isEmpty()) return parts;
		List<Part> out = new ArrayList<>();
		for (Part p : parts) {
			double left = p.count() - (p.id() == null ? 0 : paid.getOrDefault(p.id(), 0.0));
			if (left > 0) out.add(new Part(p.kind(), p.id(), left, p.rarity(), p.level()));
		}
		return out;
	}

	// null = a part has no price, or no parts
	static Double sum(List<Part> parts, Map<String, Double> prices) {
		if (parts.isEmpty()) return null;
		double total = 0;
		for (Part part : parts) {
			if (part.kind() == Part.Kind.COINS) {
				total += part.count();
				continue;
			}
			Double each = prices.get(part.key());
			if (each == null) return null;
			total += each * part.count();
		}
		return total;
	}
}
