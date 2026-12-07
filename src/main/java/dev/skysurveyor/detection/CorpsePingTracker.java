package dev.skysurveyor.detection;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.phys.Vec3;

import dev.skysurveyor.data.CorpseSpots;
import dev.skysurveyor.data.CorpseSpots.Spot;

// Uses harp ping cadence and pitch while the player moves among the known corpse spots.
public final class CorpsePingTracker {
	private static final double RADIUS = 20;
	private static final long MIN_PING_GAP_MILLIS = 100;
	private static final long MAX_PING_GAP_MILLIS = 10_000;
	private static final long TARGET_TIMEOUT_MILLIS = 15_000;
	private static final int MAX_SAMPLES = 12;

	record Observation(double x, double y, double z, long intervalMillis, float pitch) {
	}

	private final Supplier<Shaft> shaft;
	private final List<Observation> observations = new ArrayList<>();
	private String shaftId;
	private long lastPingNanos;
	private boolean hasLastPing;
	private Spot target;

	public CorpsePingTracker(Supplier<Shaft> shaft) {
		this.shaft = shaft;
	}

	public void onSound(Holder<SoundEvent> sound, float pitch) {
		if (!isHarpPing(sound)) return;
		Minecraft client = Minecraft.getInstance();
		if (client.player == null || client.level == null) return;
		Shaft current = shaft.get();
		if (current == null || current.id() == null) {
			reset();
			return;
		}
		selectShaft(current.id().id());

		Vec3 playerPosition = client.player.position();
		List<Spot> nearby = CorpseSpots.defaults().get(shaftId).stream()
				.filter(spot -> distance(spot, playerPosition) <= RADIUS)
				.toList();
		if (nearby.isEmpty()) return;

		long now = System.nanoTime();
		long intervalNanos = hasLastPing ? now - lastPingNanos : 0;
		if (intervalNanos > 0 && intervalNanos < MIN_PING_GAP_MILLIS * 1_000_000) return;
		long intervalMillis = intervalNanos / 1_000_000;
		if (intervalMillis > MAX_PING_GAP_MILLIS) {
			observations.clear();
			target = null;
			intervalMillis = 0;
		}
		lastPingNanos = now;
		hasLastPing = true;
		if (intervalMillis > 0) {
			observations.add(new Observation(playerPosition.x, playerPosition.y, playerPosition.z, intervalMillis, pitch));
			if (observations.size() > MAX_SAMPLES) observations.removeFirst();
		}

		if (nearby.size() == 1 && intervalMillis > 0) {
			target = nearby.getFirst();
			return;
		}
		Spot inferred = infer(CorpseSpots.defaults().get(shaftId), observations);
		if (inferred != null) target = inferred;
	}

	public void tick(Minecraft client) {
		Shaft current = shaft.get();
		if (client.player == null || client.level == null || current == null || current.id() == null) {
			reset();
			return;
		}
		selectShaft(current.id().id());
		long now = System.nanoTime();
		if (hasLastPing && now - lastPingNanos > TARGET_TIMEOUT_MILLIS * 1_000_000) {
			observations.clear();
			hasLastPing = false;
			target = null;
		}
	}

	public Spot target() {
		return target;
	}

	static boolean isHarpPing(Holder<SoundEvent> sound) {
		String id = sound.unwrapKey().map(key -> key.identifier().toString()).orElseGet(() -> sound.value().location().toString());
		return isHarpPing(id);
	}

	static boolean isHarpPing(String id) {
		int namespace = id.indexOf(':');
		String path = namespace < 0 ? id : id.substring(namespace + 1);
		return path.equals("block.note_block.harp");
	}

	static Spot infer(List<Spot> candidates, List<Observation> observations) {
		if (observations.size() < 4) return null;
		Spot best = null;
		double bestScore = -1;
		double secondScore = -1;
		for (Spot candidate : candidates) {
			List<Double> distances = new ArrayList<>();
			List<Double> intervals = new ArrayList<>();
			List<Double> pitches = new ArrayList<>();
			for (Observation observation : observations) {
				double distance = distance(candidate, observation.x(), observation.y(), observation.z());
				if (distance <= RADIUS) {
					distances.add(distance);
					intervals.add((double) observation.intervalMillis());
					pitches.add((double) observation.pitch());
				}
			}
			if (distances.size() < 4) continue;
			double cadenceScore = rankCorrelation(distances, intervals);
			double pitchScore = -rankCorrelation(distances, pitches);
			double score = (cadenceScore + pitchScore) / 2;
			if (score > bestScore) {
				secondScore = bestScore;
				bestScore = score;
				best = candidate;
			} else if (score > secondScore) {
				secondScore = score;
			}
		}
		return bestScore >= 0.6 && bestScore - secondScore >= 0.12 ? best : null;
	}

	private static double rankCorrelation(List<Double> first, List<Double> second) {
		double[] firstRanks = ranks(first);
		double[] secondRanks = ranks(second);
		double firstMean = mean(firstRanks);
		double secondMean = mean(secondRanks);
		double numerator = 0;
		double firstSquares = 0;
		double secondSquares = 0;
		for (int i = 0; i < firstRanks.length; i++) {
			double firstDelta = firstRanks[i] - firstMean;
			double secondDelta = secondRanks[i] - secondMean;
			numerator += firstDelta * secondDelta;
			firstSquares += firstDelta * firstDelta;
			secondSquares += secondDelta * secondDelta;
		}
		double denominator = Math.sqrt(firstSquares * secondSquares);
		return denominator == 0 ? 0 : numerator / denominator;
	}

	private static double[] ranks(List<Double> values) {
		double[] ranks = new double[values.size()];
		for (int i = 0; i < values.size(); i++) {
			int below = 0;
			int tied = 0;
			for (double value : values) {
				if (value < values.get(i)) below++;
				else if (value == values.get(i)) tied++;
			}
			ranks[i] = below + (tied + 1) / 2.0;
		}
		return ranks;
	}

	private static double mean(double[] values) {
		double total = 0;
		for (double value : values) total += value;
		return total / values.length;
	}

	private static double distance(Spot spot, Vec3 position) {
		return distance(spot, position.x, position.y, position.z);
	}

	private static double distance(Spot spot, double x, double y, double z) {
		double dx = spot.x() + 0.5 - x;
		double dy = spot.y() + 0.5 - y;
		double dz = spot.z() + 0.5 - z;
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	private void selectShaft(String currentShaftId) {
		if (currentShaftId.equals(shaftId)) return;
		reset();
		shaftId = currentShaftId;
	}

	private void reset() {
		shaftId = null;
		hasLastPing = false;
		target = null;
		observations.clear();
	}
}
