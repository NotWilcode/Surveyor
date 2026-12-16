package dev.skysurveyor.progression;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

// step rules (progression-rework-design.md s2). freezing spread x: +0.5 gemstone spread for every 20 cold res in shafts
// lore from nicks attribute menu, game log 2026-12-14_10-09-31
class RulesTest {
	private static final Upgrades ALL = Upgrades.defaults();
	private static final Rules.Rule FREEZING = ALL.rule("freezing_spread");
	private static final String CR = "shaft:cold_resistance";
	private static final String SPREAD = "shaft:gemstone_spread";

	private static Rules.State state(int level, double... valueWeight) {
		Map<Double, Double> dist = new TreeMap<>();
		for (int i = 0; i < valueWeight.length; i += 2) dist.put(valueWeight[i], valueWeight[i + 1]);
		return new Rules.State(ALL.rules(), Map.of(CR, dist), Map.of("freezing_spread", level), List.of());
	}

	@Test
	void theFileHasTheRule() {
		assertNotNull(FREEZING);
		assertEquals("cold_resistance", FREEZING.of());
		assertEquals(10, FREEZING.maxLevel());
		assertEquals(29, FREEZING.per()[0]);
		assertEquals(20, FREEZING.per()[9]);
		assertTrue(FREEZING.whole());
		assertEquals(CR, FREEZING.total());
		Upgrades.Upgrade row = ALL.get("attr_freezing_spread");
		assertNotNull(row);
		for (int i = 0; i < 10; i++) assertEquals(i + 1.0, row.tiers().get(i).stats().get("rule:freezing_spread"));
	}

	@Test
	void onlyAFullStepCounts() {
		// nick: 127 in a shaft = 6 steps
		Rules.State s = state(10, 127, 1);
		assertTrue(Rules.derived(Map.of("cold_resistance", 12.0), s).isEmpty());
		assertEquals(0.5, Rules.derived(Map.of("cold_resistance", 13.0), s).get(SPREAD), 1e-12);
		assertEquals(1.0, Rules.derived(Map.of("cold_resistance", 33.0), s).get(SPREAD), 1e-12);
		assertEquals(13.0, s.missing(FREEZING), 1e-12);
		// 5 + 2.5 x 3 in floats still lands on 140
		assertEquals(0.5, Rules.derived(Map.of("cold_resistance", 0.1 + 0.2 + 12.7), s).get(SPREAD), 1e-12);
	}

	// nicks game logs since 11-29, potion on: 118 x 6.8k, 128 x 36.3k, 138 x 11.5k blocks (138 = a mayhem buff on top). here in thousands
	@Test
	void aConsumableComesOffTheBlocksThatHadIt() {
		Rules.State s = state(10, 118, 8, 128, 41, 138, 12);
		Map<String, Double> potion = Map.of("cold_resistance", 10.0);
		// on for all of it: every block 10 down
		assertEquals(Map.of(108.0, 8.0, 118.0, 41.0, 128.0, 12.0), s.off(potion, 1).totals().get(CR));
		// on for 53 of the 61: the top ones had it. 138 -> 128, 128 -> 118, the 118s stay
		Rules.State off = s.off(potion, 53.0 / 61);
		assertEquals(2, off.totals().get(CR).size());
		assertEquals(49.0, off.totals().get(CR).get(118.0), 1e-9);
		assertEquals(12.0, off.totals().get(CR).get(128.0), 1e-9);
		// 41 of the 61 lose a step of 0.5
		assertEquals(-0.5 * 41 / 61, Rules.moved(s, off).get(SPREAD), 1e-12);
		// never on, or another stat: nothing moves
		assertEquals(s.totals(), s.off(potion, 0).totals());
		assertEquals(s.totals(), s.off(Map.of("mining_fortune", 20.0), 1).totals());
		assertTrue(Rules.moved(s, s).isEmpty());
		// levels + guessed ride along
		assertEquals(s.levels(), off.levels());
	}

	// a total worked back from freeze after is one avg value over the measured shafts
	@Test
	void aGuessedTotalMovesByTheShare() {
		Rules.State g = new Rules.State(ALL.rules(), Map.of(CR, Map.of(122.75, 1.0)), Map.of("freezing_spread", 10), List.of(CR));
		Map<String, Double> potion = Map.of("cold_resistance", 10.0);
		assertEquals(Map.of(112.75, 1.0), g.off(potion, 1).totals().get(CR));
		assertEquals(Map.of(117.75, 1.0), g.off(potion, 0.5).totals().get(CR));
		// 122 -> 112: under 120, a step gone
		assertEquals(-0.5, Rules.moved(g, g.off(potion, 1)).get(SPREAD), 1e-12);
		assertEquals(List.of(CR), g.off(potion, 1).guessed());
	}

	@Test
	void shaftOnlyStatsCountTunnelOnlyDont() {
		Rules.State s = state(10, 127, 1);
		assertEquals(0.5, Rules.derived(Map.of("shaft:cold_resistance", 13.0), s).get(SPREAD), 1e-12);
		assertTrue(Rules.derived(Map.of("tunnel:cold_resistance", 13.0), s).isEmpty());
	}

	@Test
	void losingPointsCanLoseAStep() {
		Rules.State s = state(10, 145, 1);
		assertEquals(-0.5, Rules.derived(Map.of("cold_resistance", -10.0), s).get(SPREAD), 1e-12);
		assertTrue(Rules.derived(Map.of("cold_resistance", -5.0), s).isEmpty());
	}

	@Test
	void blocksAtEachValueWeighIt() {
		// 60% of the blocks at 127, 40% at 137 (a potion): +5 takes only the 137 ones over 140
		Rules.State s = state(10, 127, 600, 137, 400);
		assertEquals(0.2, Rules.derived(Map.of("cold_resistance", 5.0), s).get(SPREAD), 1e-12);
		assertEquals(0.5, Rules.derived(Map.of("cold_resistance", 13.0), s).get(SPREAD), 1e-12);
		// most blocks at 127
		assertEquals(13.0, s.missing(FREEZING), 1e-12);
	}

	@Test
	void aLevelOfTheRuleMovesTheStepSize() {
		// 120: every 21 at ix = 5 steps, every 20 at x = 6
		assertEquals(0.5, Rules.derived(Map.of("rule:freezing_spread", 1.0), state(9, 120, 1)).get(SPREAD), 1e-12);
		// 127: 6 either way
		assertTrue(Rules.derived(Map.of("rule:freezing_spread", 1.0), state(9, 127, 1)).isEmpty());
		// from nothing to x at 127: all 6 steps
		assertEquals(3.0, Rules.derived(Map.of("rule:freezing_spread", 10.0), state(0, 127, 1)).get(SPREAD), 1e-12);
	}

	@Test
	void offOrUnknownAddsNothing() {
		assertTrue(Rules.derived(Map.of("cold_resistance", 40.0), state(0, 127, 1)).isEmpty());
		Rules.State unknown = new Rules.State(ALL.rules(), Map.of(), Map.of("freezing_spread", 10), List.of());
		assertTrue(Rules.derived(Map.of("cold_resistance", 40.0), unknown).isEmpty());
		assertNull(unknown.missing(FREEZING));
		assertTrue(Rules.derived(Map.of("cold_resistance", 40.0), Rules.State.NONE).isEmpty());
	}

	@Test
	void expandPutsTheSpreadInAndTheLevelOut() {
		Map<String, Double> out = Rules.expand(Map.of("cold_resistance", 13.0, "rule:freezing_spread", 0.0, "mining_fortune", 5.0), state(10, 127, 1));
		assertEquals(Map.of("cold_resistance", 13.0, "mining_fortune", 5.0, SPREAD, 0.5), out);
	}

	@Test
	void afterABuyTheTotalsAndLevelsMoved() {
		Rules.State s = state(9, 127, 1).after(Map.of("cold_resistance", 13.0, "rule:freezing_spread", 1.0));
		assertEquals(10, s.level(FREEZING));
		assertEquals(140.0, s.total(CR), 1e-9);
		assertEquals(20.0, s.missing(FREEZING), 1e-9);
		assertTrue(Rules.derived(Map.of("cold_resistance", 19.0), s).isEmpty());
	}

	@Test
	void aGuessedTotalIsSaid() {
		Rules.State guessed = new Rules.State(ALL.rules(), Map.of(CR, Map.of(122.6, 1.0)), Map.of("freezing_spread", 10), List.of(CR));
		assertTrue(Rules.guessed(Map.of("cold_resistance", 5.0), guessed));
		assertFalse(Rules.guessed(Map.of("mining_fortune", 5.0), guessed));
		assertFalse(Rules.guessed(Map.of("cold_resistance", 5.0), state(10, 127, 1)));
	}

	// the engine: 13 more cold res at 127 is worth 12 more + half a point of spread
	@Test
	void theGainHasTheStepIn() {
		Valued.Player plain = ProgressionTest.midPlayer();
		Valued.Player player = ProgressionTest.midPlayer(state(10, 127, 1));
		assertEquals(plain.leaving(), player.leaving(), 1e-9);
		assertEquals(plain.gain(Map.of("cold_resistance", 12.0)), player.gain(Map.of("cold_resistance", 12.0)), 1e-9);
		double with = player.gain(Map.of("cold_resistance", 13.0));
		double without = plain.gain(Map.of("cold_resistance", 13.0, SPREAD, 0.5));
		assertEquals(without, with, 1e-6);
		assertTrue(with > plain.gain(Map.of("cold_resistance", 13.0)) + 1000, "the step is on top");
		Valued v = Valued.of(player, Map.of("cold_resistance", 13.0), 1e6);
		assertEquals(Map.of(SPREAD, 0.5), v.derived());
	}
}
