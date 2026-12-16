package dev.skysurveyor.calc;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import dev.skysurveyor.calc.YourNumbers.LayoutNum;
import dev.skysurveyor.calc.YourNumbers.Num;
import dev.skysurveyor.calc.YourNumbers.Source;
import dev.skysurveyor.data.ShaftNames;
import dev.skysurveyor.detection.Shaft;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.mining.Efficiency;
import dev.skysurveyor.util.Format;
import dev.skysurveyor.util.Stats;

// efficiency per shaft layout (calculator-design.md, research/17, research/20)
public final class Layouts {
	// from the 1st shaft, like the one efficiency (nick 11-26). 1 shaft is off by 2 to 2.5 pts (research/17 s1)
	public static final int MIN_SHAFTS = 1;
	// a layouts own numbers: its newest few shafts whatever the range. u get 1 or 2 a week on a layout,
	// 2 sessions w/o a mined shaft took 2 to 3 layouts out (nick 11-27). display choice
	public static final int LAST_SHAFTS = 5;
	// own layout odds per gem from this many shafts of it. display choice
	public static final int MIN_GEM_SHAFTS = 10;
	// config.json keys, never rename: efficiency_PERI_2, efficiency_CRYS_9 (crystals per bp since alpha.19)
	private static final Pattern KEY = Pattern.compile("^" + NumberId.EFFICIENCY.key() + "_([A-Z]{4}_\\w)$");

	// route_CITR_1, route_CRYS (every crystal: 1 map, 1 route). own blocks, 0 = no limit
	private static final String ROUTE = "route";
	private static final Pattern ROUTE_KEY = Pattern.compile("^" + ROUTE + "_([A-Z]{4}(_\\w)?)$");
	// left w/ cold to spare this often on a layout = its route ended (research/17 s9)
	// 3 since 0.28.0-alpha.45: 2 early leaves (bored) cut a route for good (review 12-03, nick)
	public static final int MIN_ROUTE_SHAFTS = 3;
	// a shaft left under this share of the routes count was cut short, not the route done. display choice (nick 12-03)
	public static final double ROUTE_FLOOR = 0.7;
	// warmer than this at the exit = didnt leave for the cold. display choice
	static final int ROUTE_COLD = -90;
	// typo guard, the longest route is 1,937
	private static final double MAX_ROUTE = 100_000;

	private Layouts() {
	}

	public static String routeGroup(GameData.Layout layout) {
		return crystalGroup(layout) ? "CRYS" : layout.id();
	}

	public static String routeKey(GameData.Layout layout) {
		return ROUTE + "_" + routeGroup(layout);
	}

	// "Peridot 2", "Crystal"
	public static String routeName(ShaftNames names, GameData.Layout layout) {
		return crystalGroup(layout) ? "Crystal" : name(names, layout);
	}

	public static boolean isRouteKey(String key) {
		return ROUTE_KEY.matcher(key).matches();
	}

	public static boolean validRoute(double value) {
		return Double.isFinite(value) && value >= 0 && value <= MAX_ROUTE;
	}

	// null = not a block count. "784", "1,479"
	public static Double parseRoute(String text) {
		String t = NumberId.commas(text.strip().replace(" ", ""));
		if (t == null || t.isEmpty()) return null;
		try {
			double value = Double.parseDouble(t);
			return validRoute(value) ? value : null;
		} catch (NumberFormatException e) {
			return null;
		}
	}

	public static String formatRoute(double blocks) {
		return blocks <= 0 ? "0" : Format.number(Math.round(blocks));
	}

	// he left himself w/ cold to spare: the route was done
	static boolean routeDone(JournalEntry entry) {
		Shaft.ExitReason exit = entry.exitReason();
		return (exit == Shaft.ExitReason.BYE || exit == Shaft.ExitReason.WARP) && entry.coldAtExit() != null && entry.coldAtExit() > ROUTE_COLD
				&& entry.mining() != null && entry.mining().blocks() > 0;
	}

	// the cold ended it, so the route wasnt done yet
	private static boolean coldEnded(JournalEntry entry) {
		Shaft.ExitReason exit = entry.exitReason();
		return exit == Shaft.ExitReason.DEATH || entry.coldAtExit() != null && entry.coldAtExit() <= ROUTE_COLD;
	}

	public static String typedKey(GameData.Layout layout) {
		return NumberId.EFFICIENCY.key() + "_" + layout.group();
	}

	// efficiency_JASP_C (alpha.14 to 18) -> efficiency_CRYS_9. null = not an old crystal key
	public static String movedCrystalKey(String key) {
		String id = layoutOf(key);
		GameData.Layout layout = id == null ? null : GameData.defaults().layout(id);
		return layout == null || !crystalGroup(layout) ? null : typedKey(layout);
	}

	public static boolean crystalGroup(GameData.Layout layout) {
		return !layout.group().equals(layout.id());
	}

	// null = not a layout key
	public static String layoutOf(String key) {
		Matcher m = KEY.matcher(key);
		return m.matches() ? m.group(1) : null;
	}

	// 1 decimal, layouts are 1 to 5 pts apart
	public static String format(double efficiency) {
		return Format.decimal(efficiency * 100) + "%";
	}

	// "Peridot 2", "BP9 crystal"
	public static String groupName(ShaftNames names, GameData.Layout layout, GameData data) {
		return crystalGroup(layout) ? "BP" + data.gem(layout.gem()).breakingPower() + " crystal" : name(names, layout);
	}

	// "Peridot 2", "Peridot crystal"
	public static String name(ShaftNames names, GameData.Layout layout) {
		return names.shaftName(layout.gem(), layout.variant());
	}

	// the eff% sheets formula (research/20 step 3) at ur ticks + boost. null = no card
	public static Double preset(YourNumbers n, GameData.Layout layout, GameData data) {
		GameData.Gem gem = data.gem(layout.gem());
		GameData.Card card = layout.card();
		if (gem == null || card == null) return null;
		double ticks = n.get(YourNumbers.ticksOf(gem.strength()));
		double boostTicks = ShaftModel.boostTicks(n, gem.strength(), ticks, data);
		double b = n.get(NumberId.BOOST);
		double close = n.get(NumberId.STEP_CLOSE);
		double move = n.get(NumberId.STEP_MOVES) * card.moves();
		double made = b / (boostTicks + close * card.closeBoost() + move) + (1 - b) / (ticks + close * card.close() + move);
		return made / (b / boostTicks + (1 - b) / ticks);
	}

	// layout id -> preset, once per build. null values = no card
	private static Map<String, Double> presets(YourNumbers n, GameData data) {
		Map<String, Double> out = new HashMap<>();
		for (GameData.Layout layout : data.layouts()) out.put(layout.id(), preset(n, layout, data));
		return out;
	}

	static Double presetMean(YourNumbers n, GameData data) {
		return presetMean(presets(n, data), data);
	}

	// plain mean over the routes, crystals once (research/20), at each gems ticks. null = no cards
	private static Double presetMean(Map<String, Double> presets, GameData data) {
		Map<String, Double> perRoute = new LinkedHashMap<>();
		for (GameData.Layout layout : data.layouts()) {
			Double preset = presets.get(layout.id());
			if (preset != null) perRoute.putIfAbsent(routeGroup(layout), preset);
		}
		return perRoute.isEmpty() ? null : perRoute.values().stream().mapToDouble(Double::doubleValue).average().orElseThrow();
	}

	// ur efficiency vs the routes: typed Efficiency / the mean route, else the middle of
	// shaft / its layouts route over the mined shafts, else 1. null = no cards
	// routes alone are 1 players step costs, same for every1 (nick 12-03, your-numbers-design.md 4.2)
	private static Num level(YourNumbers n, List<JournalEntry> mined, Map<String, Double> presets, Double mean, GameData data) {
		if (mean == null || mean <= 0) return null;
		if (n.num(NumberId.EFFICIENCY).source() == Source.SET) return new Num(n.get(NumberId.EFFICIENCY) / mean, Source.SET, null, 0, null);
		List<Double> found = new ArrayList<>();
		for (JournalEntry entry : mined) {
			Double efficiency = Efficiency.shown(entry.mining());
			GameData.Layout layout = data.layout(entry.shaftId());
			Double preset = layout == null ? null : presets.get(layout.id());
			if (efficiency != null && Double.isFinite(efficiency) && preset != null && preset > 0) found.add(efficiency / preset);
		}
		if (found.isEmpty()) return new Num(1, Source.START, null, 0, null);
		double level = Stats.median(found);
		return new Num(level, Source.TRACKED, level, found.size(), "shafts");
	}

	// the route as it counts for u. null = no card, level null = as is
	static Double scaled(Double preset, Num level) {
		if (preset == null) return null;
		// 100% = nonstop
		return level == null ? preset : Math.min(1, preset * level.value());
	}

	// n shafts of LAST_SHAFTS are urs, the rest the preset (nick 12-03)
	static double blend(double tracked, int basis, double preset) {
		return Learner.mix(tracked, basis, LAST_SHAFTS, preset);
	}

	// n = every other number, ticks in. mined = the shafts behind the mining numbers,
	// everMined = every mined shaft oldest first, allTime = every shaft
	// per group (a layout, crystals per bp): typed, tracked from MIN_SHAFTS on it mixed w/ the preset
	// till LAST_SHAFTS, else the preset, else ur Efficiency. the preset = the route x ur level
	// a typed Efficiency is the level (its the mean route) + beats tracked layouts
	static YourNumbers learn(YourNumbers n, List<JournalEntry> mined, List<JournalEntry> everMined, List<JournalEntry> allTime,
			Map<String, Double> typed, GameData data) {
		boolean typedLevel = n.num(NumberId.EFFICIENCY).source() == Source.SET;
		Map<String, List<Double>> own = new HashMap<>();
		Map<String, List<Double>> routes = new HashMap<>();
		Map<String, List<Double>> cold = new HashMap<>();
		for (JournalEntry entry : everMined) {
			Double efficiency = Efficiency.shown(entry.mining());
			GameData.Layout layout = data.layout(entry.shaftId());
			if (layout == null) continue;
			if (routeDone(entry) && !(layout.route() > 0 && entry.mining().blocks() < ROUTE_FLOOR * layout.route())) {
				routes.computeIfAbsent(routeGroup(layout), id -> new ArrayList<>()).add((double) entry.mining().blocks());
			} else if (coldEnded(entry)) {
				cold.computeIfAbsent(routeGroup(layout), id -> new ArrayList<>()).add((double) entry.mining().blocks());
			}
			if (efficiency != null && Double.isFinite(efficiency)) own.computeIfAbsent(layout.group(), id -> new ArrayList<>()).add(efficiency);
		}
		own.replaceAll((group, list) -> last(list));
		routes.replaceAll((group, list) -> last(list));
		cold.replaceAll((group, list) -> last(list));

		Map<String, Integer> seen = new HashMap<>();
		Map<String, Integer> perGem = new HashMap<>();
		for (JournalEntry entry : allTime) {
			GameData.Layout layout = data.layout(entry.shaftId());
			if (layout == null) continue;
			seen.merge(layout.id(), 1, Integer::sum);
			perGem.merge(layout.gem(), 1, Integer::sum);
		}

		Map<String, Double> presets = presets(n, data);
		Num level = level(n, mined, presets, presetMean(presets, data), data);
		Map<String, LayoutNum> out = new LinkedHashMap<>();
		for (GameData.Layout layout : data.layouts()) {
			GameData.Gem gem = data.gem(layout.gem());
			if (gem == null) continue;
			List<Double> mine = own.get(layout.group());
			Double tracked = mine == null ? null : Stats.median(mine);
			int basis = mine == null ? 0 : mine.size();
			String unit = mine == null ? null : "shafts";
			Double set = typed.get(typedKey(layout));
			Double preset = presets.get(layout.id());
			Double route = scaled(preset, level);
			Num num;
			if (set != null && NumberId.EFFICIENCY.valid(set)) {
				num = new Num(set, Source.SET, tracked, basis, unit);
			} else if (!typedLevel && basis >= MIN_SHAFTS) {
				num = new Num(route == null ? tracked : blend(tracked, basis, route), Source.TRACKED, tracked, basis, unit);
			} else if (route != null) {
				num = new Num(route, Source.CALCULATED, tracked, basis, unit);
			} else {
				num = new Num(n.get(NumberId.EFFICIENCY), Source.CALCULATED, tracked, basis, unit);
			}
			int ofGem = perGem.getOrDefault(layout.gem(), 0);
			int here = seen.getOrDefault(layout.id(), 0);
			// even till MIN_GEM_SHAFTS, variant odds unconfirmed
			double weight = ofGem >= MIN_GEM_SHAFTS ? (double) here / ofGem : 1.0 / data.layoutsOf(layout.gem()).size();
			out.put(layout.id(), new LayoutNum(num, route(layout, routes.get(routeGroup(layout)), cold.get(routeGroup(layout)), typed), weight, here, ofGem, preset));
		}
		return n.withLayouts(out, level);
	}

	private static List<Double> last(List<Double> oldestFirst) {
		return oldestFirst.subList(Math.max(0, oldestFirst.size() - LAST_SHAFTS), oldestFirst.size());
	}

	// typed, his own from MIN_ROUTE_SHAFTS left early, else the simulated count or no limit
	// cold = own blocks till the cold, the route is at least that long. leaves at 89 cold made crystals 1,032, he broke 1,201
	private static Num route(GameData.Layout layout, List<Double> left, List<Double> cold, Map<String, Double> typed) {
		Double tracked = left == null ? null : Stats.median(left);
		int basis = left == null ? 0 : left.size();
		if (basis >= MIN_ROUTE_SHAFTS && cold != null) tracked = Math.max(tracked, Collections.max(cold));
		String unit = left == null ? null : "shafts";
		Double set = typed.get(routeKey(layout));
		if (set != null && validRoute(set)) return new Num(set, Source.SET, tracked, basis, unit);
		if (basis >= MIN_ROUTE_SHAFTS) return new Num(tracked, Source.TRACKED, tracked, basis, unit);
		// 0 in calculator.txt = no simulated count, no limit till his own
		if (layout.route() <= 0) return new Num(layout.route(), Source.START, tracked, basis, unit);
		// broke more = the sim is too short (sapphire 1,196, he broke 1,289)
		double most = Math.max(left == null ? 0 : Collections.max(left), cold == null ? 0 : Collections.max(cold));
		return new Num(Math.max(layout.route(), most), Source.CALCULATED, tracked, basis, unit);
	}
}
