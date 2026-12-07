package dev.skysurveyor.detection;

import java.util.List;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.data.CorpseSpots;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CorpsePingTrackerTest {
	@Test
	void onlyHarpNoteBlockSoundsArePings() {
		assertTrue(CorpsePingTracker.isHarpPing("minecraft:block.note_block.harp"));
		assertFalse(CorpsePingTracker.isHarpPing("minecraft:block.note_block.pling"));
		assertFalse(CorpsePingTracker.isHarpPing("minecraft:block.anvil.land"));
	}

	@Test
	void pingCadenceAndRisingPitchIdentifyTheMatchingSpot() {
		CorpseSpots.Spot target = new CorpseSpots.Spot(0, 0, 0);
		CorpseSpots.Spot other = new CorpseSpots.Spot(24, 0, 0);
		List<CorpsePingTracker.Observation> observations = List.of(
				new CorpsePingTracker.Observation(19, 0, 0, 3_000, 0.5f),
				new CorpsePingTracker.Observation(16, 0, 0, 2_500, 0.6f),
				new CorpsePingTracker.Observation(13, 0, 0, 2_000, 0.7f),
				new CorpsePingTracker.Observation(10, 0, 0, 1_500, 0.8f),
				new CorpsePingTracker.Observation(7, 0, 0, 900, 0.9f),
				new CorpsePingTracker.Observation(4, 0, 0, 400, 1.0f));

		assertEquals(target, CorpsePingTracker.infer(List.of(target, other), observations));
	}

	@Test
	void risingPitchThatConflictsWithCadenceDoesNotGuess() {
		CorpseSpots.Spot target = new CorpseSpots.Spot(0, 0, 0);
		CorpseSpots.Spot other = new CorpseSpots.Spot(24, 0, 0);
		List<CorpsePingTracker.Observation> observations = List.of(
				new CorpsePingTracker.Observation(19, 0, 0, 3_000, 1.0f),
				new CorpsePingTracker.Observation(16, 0, 0, 2_500, 0.9f),
				new CorpsePingTracker.Observation(13, 0, 0, 2_000, 0.8f),
				new CorpsePingTracker.Observation(10, 0, 0, 1_500, 0.7f),
				new CorpsePingTracker.Observation(7, 0, 0, 900, 0.6f),
				new CorpsePingTracker.Observation(4, 0, 0, 400, 0.5f));

		assertNull(CorpsePingTracker.infer(List.of(target, other), observations));
	}

	@Test
	void insufficientPingHistoryDoesNotGuess() {
		CorpseSpots.Spot first = new CorpseSpots.Spot(0, 0, 0);
		CorpseSpots.Spot second = new CorpseSpots.Spot(0, 0, 1);
		List<CorpsePingTracker.Observation> observations = List.of(
				new CorpsePingTracker.Observation(10, 0, 0, 2_000, 0.5f),
				new CorpsePingTracker.Observation(8, 0, 0, 1_500, 0.6f),
				new CorpsePingTracker.Observation(6, 0, 0, 1_000, 0.7f));

		assertNull(CorpsePingTracker.infer(List.of(first, second), observations));
	}

	@Test
	void ambiguousPingHistoryDoesNotGuess() {
		CorpseSpots.Spot first = new CorpseSpots.Spot(0, 0, 0);
		CorpseSpots.Spot second = new CorpseSpots.Spot(0, 0, 0);
		List<CorpsePingTracker.Observation> observations = List.of(
				new CorpsePingTracker.Observation(19, 0, 0, 3_000, 0.5f),
				new CorpsePingTracker.Observation(16, 0, 0, 2_500, 0.6f),
				new CorpsePingTracker.Observation(13, 0, 0, 2_000, 0.7f),
				new CorpsePingTracker.Observation(10, 0, 0, 1_500, 0.8f),
				new CorpsePingTracker.Observation(7, 0, 0, 900, 0.9f),
				new CorpsePingTracker.Observation(4, 0, 0, 400, 1.0f));

		assertNull(CorpsePingTracker.infer(List.of(first, second), observations));
	}
}
