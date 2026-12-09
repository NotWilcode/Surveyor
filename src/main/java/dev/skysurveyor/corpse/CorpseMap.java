package dev.skysurveyor.corpse;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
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
	// spot (or the stand itself off the data) -> the stand u saw there, in real line of sight only
	private final Map<Spot, Box> seen = new LinkedHashMap<>();
	private final Set<Integer> seenIds = new HashSet<>();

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

	// corpses u saw + spots the pings proved, looted ones out
	public List<Box> boxes(Shaft shaft, List<Spot> fixed, List<Spot> confirmed) {
		forShaft(shaft);
		if (shaft == null || shaft.id() == null || allLooted(shaft.corpses())) return List.of();
		List<Box> out = new ArrayList<>();
		seen.forEach((spot, box) -> {
			if (!looted.contains(spot)) out.add(box);
		});
		for (Spot spot : confirmed) {
			if (!looted.contains(spot) && !seen.containsKey(spot)) out.add(new Box(spot, null, -1));
		}
		return out;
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
		seen.clear();
		seenIds.clear();
	}
}
