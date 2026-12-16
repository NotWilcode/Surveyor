package dev.skysurveyor.progression;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

// stat rules that hang on a total, from upgrades.json rules (progression-rework-design.md s2)
// "x of gives for every per points of a stat", whole steps or even. a new one is a line in the file, no code
public final class Rules {
	// a tier carries a rules level as this stat: rule:freezing_spread = 10
	public static final String LEVEL = "rule:";

	private Rules() {
	}

	// per = points a step at level 1.., gives = stats a step (shaft: or tunnel: = only there, and the total is that sides)
	// whole = only full steps count (the lore says "for every")
	public record Rule(String id, String name, String of, double[] per, Map<String, Double> gives, boolean whole, String source) {
		public String levelStat() {
			return LEVEL + id;
		}

		// the side its total is read on: all gives on one side = that side, else both
		String side() {
			String side = null;
			for (String key : gives.keySet()) {
				String s = key.startsWith(Upgrades.SHAFT) ? Upgrades.SHAFT : key.startsWith(Upgrades.TUNNEL) ? Upgrades.TUNNEL : "";
				if (side == null) side = s;
				else if (!side.equals(s)) return "";
			}
			return side == null ? "" : side;
		}

		// key of the total it counts: shaft:cold_resistance
		public String total() {
			return side() + of;
		}

		double steps(double value, int level) {
			if (level <= 0 || value <= 0) return 0;
			double each = per[Math.min(level, per.length) - 1];
			// 139.99999 from float sums is 140
			return whole ? Math.floor(value / each + 1e-9) : value / each;
		}

		public int maxLevel() {
			return per.length;
		}
	}

	// totals: total key -> value -> weight (own blocks at that value). no entry = not known, the rule adds nothing
	// levels: rule id -> the players level, none = 0. guessed = total keys that arent read off the game
	public record State(List<Rule> rules, Map<String, Map<Double, Double>> totals, Map<String, Integer> levels, List<String> guessed) {
		public static final State NONE = new State(List.of(), Map.of(), Map.of(), List.of());

		public int level(Rule rule) {
			return levels.getOrDefault(rule.id(), 0);
		}

		// as it is after a buy: totals moved, levels up
		public State after(Map<String, Double> step) {
			Map<String, Map<Double, Double>> moved = new LinkedHashMap<>();
			totals.forEach((key, dist) -> {
				double delta = delta(step, Upgrades.name(key), key.substring(0, key.length() - Upgrades.name(key).length()));
				if (delta == 0) {
					moved.put(key, dist);
					return;
				}
				Map<Double, Double> shifted = new TreeMap<>();
				dist.forEach((value, weight) -> shifted.merge(value + delta, weight, Double::sum));
				moved.put(key, shifted);
			});
			Map<String, Integer> up = new LinkedHashMap<>(levels);
			for (Rule rule : rules) {
				Double more = step.get(rule.levelStat());
				if (more != null && more != 0) up.put(rule.id(), Math.clamp(level(rule) + (int) Math.round(more), 0, rule.maxLevel()));
			}
			return new State(rules, moved, up, guessed);
		}

		// a consumable that was on for share of ur blocks, taken off: the blocks w/ the most of what it adds go back down (design 8.2)
		// a guessed total is one avg value, so all of it moves by the share
		public State off(Map<String, Double> step, double share) {
			Map<String, Map<Double, Double>> moved = new LinkedHashMap<>();
			totals.forEach((key, dist) -> {
				double delta = delta(step, Upgrades.name(key), key.substring(0, key.length() - Upgrades.name(key).length()));
				if (delta == 0 || !(share > 0)) {
					moved.put(key, dist);
					return;
				}
				Map<Double, Double> out = new TreeMap<>();
				if (guessed.contains(key)) {
					dist.forEach((value, weight) -> out.merge(value - delta * share, weight, Double::sum));
					moved.put(key, out);
					return;
				}
				double left = 0;
				for (double weight : dist.values()) left += weight * Math.min(1, share);
				List<Double> values = new ArrayList<>(dist.keySet());
				values.sort(delta > 0 ? Comparator.reverseOrder() : Comparator.naturalOrder());
				for (double value : values) {
					double weight = dist.get(value);
					double take = Math.min(weight, left);
					left -= take;
					if (take > 0) out.merge(value - delta, take, Double::sum);
					// float crumbs
					if (weight - take > weight * 1e-9) out.merge(value, weight - take, Double::sum);
				}
				moved.put(key, out);
			});
			return new State(rules, moved, levels, guessed);
		}

		// points to the next step for most of ur blocks, null = rule off, total unknown or not in steps
		public Double missing(Rule rule) {
			Map<Double, Double> dist = totals.get(rule.total());
			int level = level(rule);
			if (dist == null || dist.isEmpty() || level <= 0 || !rule.whole()) return null;
			double each = rule.per()[Math.min(level, rule.per().length) - 1];
			double main = main(dist);
			double left = each - (main % each);
			return left < 1e-9 ? each : left;
		}

		// the value most blocks were mined at
		static double main(Map<Double, Double> dist) {
			double best = 0;
			double weight = -1;
			for (Map.Entry<Double, Double> e : dist.entrySet()) {
				if (e.getValue() > weight) {
					best = e.getKey();
					weight = e.getValue();
				}
			}
			return best;
		}

		// the value at most of ur blocks, null = not known
		public Double total(String key) {
			Map<Double, Double> dist = totals.get(key);
			return dist == null || dist.isEmpty() ? null : main(dist);
		}
	}

	// the step w/ what the rules add put in and the level stats taken out, ready for StatMap
	public static Map<String, Double> expand(Map<String, Double> step, State state) {
		Map<String, Double> out = new LinkedHashMap<>();
		step.forEach((key, x) -> {
			if (!key.startsWith(LEVEL)) out.put(key, x);
		});
		derived(step, state).forEach((key, x) -> out.merge(key, x, Double::sum));
		out.values().removeIf(x -> x == 0);
		return out;
	}

	// only what the rules add
	public static Map<String, Double> derived(Map<String, Double> step, State state) {
		Map<String, Double> out = new LinkedHashMap<>();
		for (Rule rule : state.rules()) {
			int from = state.level(rule);
			Double more = step.get(rule.levelStat());
			int to = more == null ? from : Math.clamp(from + (int) Math.round(more), 0, rule.maxLevel());
			double delta = delta(step, rule.of(), rule.side());
			if (to == from && delta == 0) continue;
			Map<Double, Double> dist = state.totals().get(rule.total());
			if (dist == null || dist.isEmpty()) continue;
			double sum = 0;
			double weight = 0;
			for (Map.Entry<Double, Double> e : dist.entrySet()) {
				sum += e.getValue() * (rule.steps(e.getKey() + delta, to) - rule.steps(e.getKey(), from));
				weight += e.getValue();
			}
			if (weight <= 0 || sum == 0) continue;
			double steps = sum / weight;
			rule.gives().forEach((key, x) -> out.merge(key, x * steps, Double::sum));
		}
		return out;
	}

	// what the rules give at b's totals on top of a's, a's levels. for totals that moved for some blocks only
	public static Map<String, Double> moved(State a, State b) {
		Map<String, Double> out = new LinkedHashMap<>();
		for (Rule rule : a.rules()) {
			int level = a.level(rule);
			Double was = mean(rule, a.totals().get(rule.total()), level);
			Double now = mean(rule, b.totals().get(rule.total()), level);
			if (was == null || now == null || was.equals(now)) continue;
			rule.gives().forEach((key, x) -> out.merge(key, x * (now - was), Double::sum));
		}
		return out;
	}

	// avg steps over the blocks, null = total not known
	private static Double mean(Rule rule, Map<Double, Double> dist, int level) {
		if (dist == null || dist.isEmpty()) return null;
		double sum = 0;
		double weight = 0;
		for (Map.Entry<Double, Double> e : dist.entrySet()) {
			sum += e.getValue() * rule.steps(e.getKey(), level);
			weight += e.getValue();
		}
		return weight <= 0 ? null : sum / weight;
	}

	// a guessed total is under this steps rule value
	public static boolean guessed(Map<String, Double> step, State state) {
		for (Rule rule : state.rules()) {
			if (!state.guessed().contains(rule.total())) continue;
			if (step.containsKey(rule.levelStat()) || delta(step, rule.of(), rule.side()) != 0 && state.level(rule) > 0) return true;
		}
		return false;
	}

	// what a step adds to a stat on one side. side "" = both: only keys w/o a prefix
	static double delta(Map<String, Double> step, String stat, String side) {
		double sum = 0;
		for (Map.Entry<String, Double> e : step.entrySet()) {
			String key = e.getKey();
			if (!Upgrades.name(key).equals(stat)) continue;
			boolean plain = key.equals(stat);
			if (plain || !side.isEmpty() && key.startsWith(side)) sum += e.getValue();
		}
		return sum;
	}
}
