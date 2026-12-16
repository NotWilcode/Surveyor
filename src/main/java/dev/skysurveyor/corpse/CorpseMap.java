package dev.skysurveyor.corpse;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import dev.skysurveyor.data.CorpseSpots.Spot;
import dev.skysurveyor.data.CorpseType;
import dev.skysurveyor.detection.Corpse;
import dev.skysurveyor.detection.Shaft;

// one shafts corpse spots: candidates for the pings, what u looted, what u saw
public final class CorpseMap {
	// stand is 0.5 x 1.975 (vanilla), a bit wider for the armour
	public static final double HALF_WIDTH = 0.4;
	public static final double HEIGHT = 2;
	// stand on a fixed spot. spots are the middle of the stands seen there
	static final double SAME_SPOT = 2.5;
	// loot msg comes w/ u next to the corpse (logs 12-08)
	static final double LOOT_REACH = 6;

	// type null + rgb -1 = not seen yet, settings colour
	public record Box(Spot at, CorpseType type, int rgb) {
	}

	private Shaft shaft;
	private final List<Spot> looted = new ArrayList<>();
	// at least this many, the tab list says so ~3 s after a loot
	private int lootedCount;
	// spot (or the stand itself off the data) -> the stand u saw there, in real line of sight only
	private final Map<Spot, Box> seen = new LinkedHashMap<>();
	private final Set<Integer> seenIds = new HashSet<>();
	// proven by count, kept so the tab list lag after a loot cant flicker them
	private final Set<Spot> counted = new LinkedHashSet<>();

	// spots the pings may point to: not looted, not all done
	public List<Spot> candidates(Shaft shaft, List<Spot> fixed) {
		forShaft(shaft);
		if (shaft == null || shaft.id() == null || allLooted(shaft.corpses())) return List.of();
		return fixed.stream().filter(spot -> !looted.contains(spot)).toList();
	}

	// nearest spot or seen corpse, any type. a spot can hold any corpse
	public void onLoot(Shaft shaft, List<Spot> fixed, double x, double y, double z) {
		forShaft(shaft);
		if (shaft == null) return;
		lootedCount = Math.max(lootedCount, tabLooted(shaft)) + 1;
		List<Spot> all = new ArrayList<>(fixed);
		all.addAll(seen.keySet());
		Spot spot = nearest(all, x, y, z, LOOT_REACH);
		if (spot != null && !looted.contains(spot)) looted.add(spot);
	}

	// rgb -1 = no dye, type colour
	public void onSeen(Shaft shaft, List<Spot> fixed, int id, CorpseType type, int rgb, double x, double y, double z) {
		forShaft(shaft);
		if (shaft == null || type == null || !seenIds.add(id)) return;
		Spot at = new Spot(x, y, z);
		Spot spot = nearestFeet(fixed, at);
		seen.putIfAbsent(spot == null ? at : spot, new Box(at, type, rgb < 0 ? type.argb() & 0xFFFFFF : rgb));
	}

	public boolean seen(int id) {
		return seenIds.contains(id);
	}

	// as many spots left as corpses: every one holds a corpse (nick 12-10). only on a complete list,
	// and not once a corpse turned up off the list
	public List<Spot> counted(Shaft shaft, List<Spot> fixed, boolean complete, Set<Spot> ruledOut) {
		forShaft(shaft);
		if (shaft == null || shaft.id() == null || !complete || allLooted(shaft.corpses())) return List.of();
		// a stale tab list would prove one spot too many
		int unlooted = shaft.corpses().size() - Math.max(lootedCount, tabLooted(shaft));
		boolean offList = seen.keySet().stream().anyMatch(spot -> !fixed.contains(spot));
		List<Spot> open = fixed.stream().filter(spot -> !looted.contains(spot) && !ruledOut.contains(spot)).toList();
		if (unlooted > 0 && !offList && open.size() == unlooted) counted.addAll(open);
		return counted.stream().filter(spot -> !looted.contains(spot) && !ruledOut.contains(spot)).toList();
	}

	// corpses u saw + spots the pings proved, looted ones out
	public List<Box> boxes(Shaft shaft, List<Spot> fixed, List<Spot> confirmed) {
		forShaft(shaft);
		if (shaft == null || shaft.id() == null || allLooted(shaft.corpses())) return List.of();
		List<Box> out = new ArrayList<>();
		seen.forEach((spot, box) -> {
			if (!looted.contains(spot)) out.add(box);
		});
		CorpseType only = onlyKindLeft(shaft.corpses());
		for (Spot spot : confirmed) {
			if (!looted.contains(spot) && !seen.containsKey(spot)) out.add(new Box(spot, only, only == null ? -1 : only.argb() & 0xFFFFFF));
		}
		return out;
	}

	// tab list says every unlooted one is f.e. umber, so a proven spot is too. lags a loot by 3 s: 2 kinds, null
	static CorpseType onlyKindLeft(List<Corpse> corpses) {
		CorpseType only = null;
		for (Corpse corpse : corpses) {
			if (corpse.looted()) continue;
			CorpseType type = CorpseType.of(corpse.type());
			if (type == null || only != null && only != type) return null;
			only = type;
		}
		return only;
	}

	// spots one can still be on, none once every corpse is found
	public List<Spot> possible(Shaft shaft, List<Spot> fixed, List<Spot> confirmed, Set<Spot> ruledOut) {
		forShaft(shaft);
		if (shaft == null || shaft.id() == null || allLooted(shaft.corpses())) return List.of();
		Set<Spot> found = new HashSet<>(looted);
		found.addAll(seen.keySet());
		found.addAll(confirmed);
		// empty list = no tab list yet, show them
		if (!shaft.corpses().isEmpty() && found.size() >= shaft.corpses().size()) return List.of();
		return fixed.stream().filter(spot -> !found.contains(spot) && !ruledOut.contains(spot)).toList();
	}

	// empty = no tab list yet
	private static int tabLooted(Shaft shaft) {
		return (int) shaft.corpses().stream().filter(Corpse::looted).count();
	}

	static boolean allLooted(List<Corpse> corpses) {
		return !corpses.isEmpty() && corpses.stream().allMatch(Corpse::looted);
	}

	// nearest point of the box, 0 inside
	public static double distance(Spot spot, double x, double y, double z) {
		double dx = Math.max(0, Math.abs(x - spot.x()) - HALF_WIDTH);
		double dy = Math.max(0, Math.max(spot.y() - y, y - (spot.y() + HEIGHT)));
		double dz = Math.max(0, Math.abs(z - spot.z()) - HALF_WIDTH);
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	public static String label(Box box, double distance) {
		return (box.type() == null ? "Corpse" : box.type().label()) + " " + Math.round(distance) + "m";
	}

	static Spot nearest(List<Spot> spots, double x, double y, double z, double within) {
		Spot best = null;
		double bestDistance = within;
		for (Spot spot : spots) {
			double d = distance(spot, x, y, z);
			if (d <= bestDistance) {
				best = spot;
				bestDistance = d;
			}
		}
		return best;
	}

	private static Spot nearestFeet(List<Spot> spots, Spot at) {
		Spot best = null;
		double bestDistance = SAME_SPOT;
		for (Spot spot : spots) {
			double d = Math.sqrt(Math.pow(spot.x() - at.x(), 2) + Math.pow(spot.y() - at.y(), 2) + Math.pow(spot.z() - at.z(), 2));
			if (d <= bestDistance) {
				best = spot;
				bestDistance = d;
			}
		}
		return best;
	}

	private void forShaft(Shaft shaft) {
		if (shaft == this.shaft) return;
		this.shaft = shaft;
		looted.clear();
		lootedCount = 0;
		seen.clear();
		seenIds.clear();
		counted.clear();
	}
}
