package dev.skysurveyor.corpse;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import dev.skysurveyor.data.CorpseSpots.Spot;
import dev.skysurveyor.detection.Shaft;

// organ donor: a harp ping at u, its pitch = how far the nearest unlooted corpse is.
// no ping past 20, looted ones dont count (log 12-09 21-28, 18 pings).
// hypixel sends pitch as a byte, k/63 rounded down, so a ping is a range: 167 pings
// in 4 logs (12-09, 12-10) all within 0.28 of it, the plain formula was off by 1.8 right on a corpse
// a spot only counts once the pings prove it (nick 12-09). idea from PR 3 (NotWilcode)
// 1 ping is enough if only one spot fits: no wrong spot in logs 12-09 21-28 + 22-12, even w/ a spot left out
public final class PingFinder {
	// pitch 2 = on it, 1 = 20 away
	static final double RANGE = 20;
	// 1.8 server: (int) (pitch * 63)
	static final int STEPS = 63;
	// worst 0.28 in the logs + 1/8 block packet pos
	static final double SLACK = 0.5;
	static final int MAX_PINGS = 40;

	// near..far = distances the pitch can mean
	record Ping(double x, double y, double z, double near, double far) {
	}

	private final List<Ping> pings = new ArrayList<>();
	private final Set<Spot> confirmed = new LinkedHashSet<>();
	// corpses only go away, so a spot a ping ruled out stays out
	private final Set<Spot> ruledOut = new HashSet<>();
	private Shaft shaft;

	static double distance(double pitch) {
		return RANGE * Math.sqrt(Math.max(0, 2 - pitch));
	}

	static Ping ping(double x, double y, double z, float pitch) {
		int step = Math.round(pitch * STEPS);
		return new Ping(x, y, z, distance((step + 1) / (double) STEPS), distance(step / (double) STEPS));
	}

	// candidates = spots not looted
	public void onPing(Shaft shaft, double x, double y, double z, float pitch, List<Spot> candidates) {
		forShaft(shaft);
		if (shaft == null) return;
		pings.add(ping(x, y, z, pitch));
		if (pings.size() > MAX_PINGS) pings.removeFirst();
		// a later ping can rule out a proven one too
		for (Spot spot : candidates) {
			if (contradicted(spot, pings)) ruledOut.add(spot);
		}
		confirmed.removeAll(ruledOut);
		confirmed.addAll(prove(candidates.stream().filter(spot -> !ruledOut.contains(spot)).toList(), pings));
	}

	// nearest unlooted changes, old pings point elsewhere
	public void onLoot(Shaft shaft) {
		forShaft(shaft);
		pings.clear();
	}

	// stays until the shaft ends, looted ones filtered by CorpseMap
	public List<Spot> confirmed(Shaft shaft) {
		return shaft != this.shaft ? List.of() : List.copyOf(confirmed);
	}

	public Set<Spot> ruledOut(Shaft shaft) {
		return shaft != this.shaft ? Set.of() : Set.copyOf(ruledOut);
	}

	// only spot that fits the pings + none closer than a ping says
	static List<Spot> prove(List<Spot> candidates, List<Ping> pings) {
		List<Spot> open = candidates.stream().filter(spot -> !contradicted(spot, pings)).toList();
		List<Spot> out = new ArrayList<>();
		for (Spot spot : open) {
			List<Ping> hits = pings.stream().filter(ping -> matches(spot, ping)).toList();
			if (hits.isEmpty()) continue;
			boolean twin = open.stream().anyMatch(other -> other != spot && hits.stream().allMatch(ping -> matches(other, ping)));
			if (!twin) out.add(spot);
		}
		return out;
	}

	static boolean matches(Spot spot, Ping ping) {
		double far = far(spot, ping);
		return far >= ping.near() - SLACK && far <= ping.far() + SLACK;
	}

	// a corpse there would ping closer
	static boolean contradicted(Spot spot, List<Ping> pings) {
		return pings.stream().anyMatch(ping -> far(spot, ping) < ping.near() - SLACK);
	}

	// stand feet to where the ping played
	private static double far(Spot spot, Ping ping) {
		double dx = spot.x() - ping.x();
		double dy = spot.y() - ping.y();
		double dz = spot.z() - ping.z();
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	private void forShaft(Shaft shaft) {
		if (shaft == this.shaft) return;
		this.shaft = shaft;
		pings.clear();
		confirmed.clear();
		ruledOut.clear();
	}
}
