package dev.skysurveyor.data;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CorpseSpotsTest {
	@Test
	void loadsLocationsForScoreboardShaftIds() {
		CorpseSpots spots = CorpseSpots.defaults();

		assertEquals(new CorpseSpots.Spot(-122, 24, -159), spots.get("AMBE_1").getFirst());
		assertEquals(5, spots.get("AMET_1").size());
		assertEquals(new CorpseSpots.Spot(-181, 14, -189), spots.get("JASP_C").getFirst());
		assertEquals(1, spots.get("FAIR_1").size());
		assertEquals(new CorpseSpots.Spot(-134, 4, -198), spots.get("LITT_1").getFirst());
	}

	@Test
	void emptyAndUnknownLayoutsHaveNoSpots() {
		CorpseSpots spots = CorpseSpots.defaults();

		assertTrue(spots.get("AQUA_2").isEmpty());
		assertTrue(spots.get("UNKNOWN_1").isEmpty());
		assertTrue(spots.get(null).isEmpty());
	}

}
