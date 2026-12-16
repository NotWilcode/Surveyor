package dev.skysurveyor.progression;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

// hotm perks by what their next level adds per 1M powder (progression-design.md s8.3). powder isnt coins: own list, no payback
public final class PowderList {
	private PowderList() {
	}

	// level = urs w/o the omelette's +1, next = level + 1. cost = powder for next
	// shown = what the next level gives as the menu says it, valued = on ur numbers w/ the place rule (null tree = both places)
	// perMillion = gain per 1M powder, the sort. toMax = gain + powder all the way up. empty = adds nothing where its tree counts
	public record PerkRow(Upgrades.Perk perk, String tree, int level, int max, double cost, Map<String, Double> shown, Valued valued, double perMillion,
			double toMax, double toMaxCost, boolean empty, List<ProgressionList.Change> changes, String why) implements ProgressionList.Picked {
		@Override
		public String id() {
			return PowderList.id(perk, tree);
		}

		public int next() {
			return level + 1;
		}
	}

	public static String id(Upgrades.Perk perk, String tree) {
		return "hotm:" + perk.id() + (tree == null ? "" : ":" + tree);
	}

	// most per 1M powder first, the ones that add nothing last
	public static List<PerkRow> build(Valued.Player player, Upgrades all, Gear.Trees trees) {
		List<PerkRow> out = new ArrayList<>();
		if (trees.shaft() == null) return List.of();
		boolean one = trees.shaft().equals(trees.tunnels());
		Set<String> names = new LinkedHashSet<>(List.of(trees.shaft(), trees.tunnels()));
		for (String tree : names) {
			// one tree: counts in both places, no name needed
			String side = one ? null : tree.equals(trees.shaft()) ? Upgrades.SHAFT : Upgrades.TUNNEL;
			Map<String, Gear.Perk> perks = trees.perks().getOrDefault(tree, Map.of());
			for (Upgrades.Perk perk : all.perks()) {
				PerkRow row = row(player, perk, perks.get(perk.name()), one ? null : tree, side);
				if (row != null) out.add(row);
			}
		}
		out.sort(Comparator.comparingDouble(PerkRow::perMillion).thenComparingDouble(r -> r.valued().gain()).reversed());
		return List.copyOf(out);
	}

	// null = not on screen yet, locked, off or maxed
	static PerkRow row(Valued.Player player, Upgrades.Perk perk, Gear.Perk seen, String tree, String side) {
		// locked: hotm.json doesnt know what unlocks it. off: its powder does nothing now
		if (seen == null || seen.level() <= 0 || !seen.enabled() || seen.max() == 0) return null;
		// "Level 52/200" w/ the omelette held is 51 + 1, the upgrade part says 52 either way (logs 11-30 + 12-01)
		// no upgrade part (a slice 2 file): taken as shown, so 1 high if read w/ the omelette
		int level = seen.next() > 0 ? seen.next() - 1 : seen.level();
		int max = seen.max();
		if (level >= max) return null;
		Map<String, Double> shown = Valued.step(perk.at(level), perk.at(level + 1));
		Map<String, Double> step = place(shown, side);
		Valued v = Valued.of(player, step, null);
		double cost = perk.cost(level + 1);
		double toMaxCost = 0;
		for (int l = level + 1; l <= max; l++) toMaxCost += perk.cost(l);
		Map<String, Double> up = place(Valued.step(perk.at(level), perk.at(max)), side);
		double toMax = level + 1 == max ? v.gain() : up.isEmpty() ? 0 : player.gain(up);
		return new PerkRow(perk, tree, level, max, cost, shown, v, v.gain() / (cost / 1e6), toMax, toMaxCost, step.isEmpty(),
				ProgressionList.changes(player, step), ProgressionList.why(step));
	}

	// a perk counts only where its tree is on: the other sides stats drop. null side = both
	static Map<String, Double> place(Map<String, Double> stats, String side) {
		if (side == null) return stats;
		String other = side.equals(Upgrades.SHAFT) ? Upgrades.TUNNEL : Upgrades.SHAFT;
		Map<String, Double> out = new LinkedHashMap<>();
		stats.forEach((key, x) -> {
			if (key.startsWith(other)) return;
			out.merge(key.startsWith(side) ? key : side + key, x, Double::sum);
		});
		return out;
	}
}
