package dev.skysurveyor.corpse;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.data.CorpseSpots;
import dev.skysurveyor.data.CorpseSpots.Spot;
import dev.skysurveyor.detection.Shaft;
import dev.skysurveyor.detection.ShaftTracker;
import dev.skysurveyor.detection.TextPatterns;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PingFinderTest {
	// harp pings of log 2026-12-09_21-28-56, ONYX_2: x y z pitch. corpses there: tungsten -133.6 0.3 -169.7,
	// lapis -136.6 20.3 -178.2, tungsten -191.6 10.8 -197.7 not looted, lapis -162.6 7.6 -161.7 looted
	private static final double[][] PINGS = { { -151.4, 6.0, -165.2, 1.08 }, { -150.9, 6.0, -173.4, 1.13 }, { -151.7, 6.0, -172.0, 1.06 },
			{ -132.6, 6.0, -187.7, 1.21 }, { -131.2, 6.4, -189.0, 1.14 }, { -130.5, 6.5, -187.7, 1.19 }, { -129.1, 18.8, -182.0, 1.81 },
			{ -131.1, 18.0, -186.0, 1.75 }, { -132.4, 18.0, -185.2, 1.81 }, { -132.5, 18.0, -184.5, 1.84 }, { -131.6, 19.3, -175.7, 1.92 },
			{ -136.6, 20.0, -169.1, 1.79 }, { -141.1, 20.0, -170.0, 1.78 }, { -149.9, 18.5, -176.2, 1.52 }, { -178.4, 9.0, -192.5, 1.48 },
			{ -188.9, 11.0, -195.5, 1.97 }, { -189.0, 11.0, -195.6, 1.97 }, { -188.5, 11.4, -186.4, 1.65 } };
	private static final Spot TUNGSTEN = new Spot(-133.6, 0.3, -169.7);
	private static final Spot LAPIS = new Spot(-136.6, 20.3, -178.2);
	private static final Spot FAR_TUNGSTEN = new Spot(-191.6, 10.8, -197.7);
	private static final Spot LOOTED = new Spot(-162.6, 7.5, -161.7);

	private static Shaft shaft() {
		ShaftTracker tracker = new ShaftTracker(TextPatterns.defaults(), event -> {
		});
		tracker.onWorldChange(0);
		tracker.onScoreboard(0, List.of("§711/21/26 §8m113BD ONYX_2"));
		return tracker.current();
	}

	private static List<List<Spot>> play(PingFinder finder, Shaft shaft, List<Spot> spots) {
		List<List<Spot>> after = new ArrayList<>();
		for (double[] p : PINGS) {
			finder.onPing(shaft, p[0], p[1], p[2], (float) p[3], spots);
			after.add(finder.confirmed(shaft));
		}
		return after;
	}

	// log 2026-12-09_22-12-14, PERI_2 up to the lapis loot: corpses on 4 of 5 spots, -116 21.2 -161.9 empty
	private static final double[][] PERI_PINGS = {
			{ -187.7, 12.0, -176.4, 1.22 }, { -189.9, 12.0, -184.7, 1.63 }, { -190.1, 12.0, -183.9, 1.62 }, { -190.4, 12.0, -183.5, 1.6 },
			{ -182.4, 10.9, -184.7, 1.48 }, { -173.9, 4.6, -178.5, 1.1 }, { -168.6, 5.5, -187.5, 1.79 }, { -160.5, 7.0, -185.1, 1.49 },
			{ -111.2, 21.5, -174.6, 1.16 }, { -111.1, 14.9, -174.2, 1.65 }, { -112.1, 4.0, -172.1, 1.94 }, { -114.1, 4.0, -169.9, 1.86 },
			{ -115.2, 4.0, -172.4, 1.92 }, { -116.4, 4.0, -182.5, 1.84 }, { -117.4, 4.0, -182.7, 1.81 }, { -114.1, 4.0, -178.9, 1.97 },
			{ -112.2, 6.8, -177.1, 1.97 }, { -113.0, 9.8, -179.2, 1.87 }, { -121.6, 10.3, -183.7, 1.49 }, { -153.0, 12.1, -190.6, 1.16 },
			{ -163.5, 5.0, -194.9, 1.92 }, { -166.7, 5.0, -196.1, 1.98 }, { -167.6, 5.3, -190.6, 1.9 }, { -175.5, 8.0, -189.2, 1.7 },
			{ -180.9, 9.6, -189.1, 1.38 }, { -179.6, 9.5, -188.7, 1.44 }, { -169.6, 6.8, -188.5, 1.81 }, { -167.7, 5.5, -187.1, 1.76 },
			{ -174.6, 11.3, -188.7, 1.62 }, { -193.6, 14.0, -183.2, 1.63 }, { -192.4, 17.9, -186.4, 1.87 }, { -196.4, 21.6, -191.6, 1.86 },
			{ -194.0, 25.6, -192.9, 1.89 }, { -192.7, 25.6, -193.2, 1.9 }, { -191.0, 24.4, -192.1, 1.97 }, { -183.6, 27.0, -190.4, 1.86 },
			{ -157.6, 9.6, -183.9, 1.24 }, { -147.5, 14.8, -160.6, 1.38 }, { -157.7, 11.5, -160.6, 1.67 }, { -158.5, 11.3, -160.7, 1.67 },
			{ -159.5, 11.0, -160.7, 1.65 }, { -153.5, 11.4, -168.5, 1.73 }, { -153.4, 11.0, -168.9, 1.75 }, { -153.5, 8.9, -168.5, 1.84 },
			{ -153.7, 3.6, -167.2, 1.98 } };

	@Test
	void peridotTwoProvesAllFourNeverTheEmptySpot() {
		ShaftTracker tracker = new ShaftTracker(TextPatterns.defaults(), event -> {
		});
		tracker.onWorldChange(0);
		tracker.onScoreboard(0, List.of("§711/21/26 §8m113BD PERI_2"));
		Shaft shaft = tracker.current();
		PingFinder finder = new PingFinder();
		List<Spot> spots = CorpseSpots.defaults().get("PERI_2");
		Spot empty = new Spot(-116, 21.2, -161.9);
		for (double[] p : PERI_PINGS) {
			finder.onPing(shaft, p[0], p[1], p[2], (float) p[3], spots);
			assertTrue(!finder.confirmed(shaft).contains(empty));
		}
		assertEquals(4, finder.confirmed(shaft).size(), finder.confirmed(shaft).toString());
	}

	// log 2026-12-09_22-36-41, ONYX_2 again up to the lapis loot: umber, tungsten, lapis. 2 spots empty
	private static final double[][] ONYX_AGAIN = {
			{ -169.6, 8.0, -175.9, 1.35 }, { -166.9, 8.0, -160.9, 1.94 }, { -160.2, 8.0, -156.9, 1.92 }, { -154.9, 7.0, -157.1, 1.79 },
			{ -149.6, 6.0, -164.5, 1.54 }, { -151.2, 6.0, -169.2, 1.52 }, { -152.7, 6.0, -176.0, 1.22 }, { -135.0, 4.0, -184.4, 1.22 },
			{ -134.2, 3.0, -172.4, 1.14 }, { -112.9, 7.0, -174.2, 1.7 }, { -112.6, 7.0, -178.0, 1.81 }, { -112.6, 7.0, -178.0, 1.81 },
			{ -108.2, 13.1, -179.5, 1.95 }, { -107.2, 11.0, -179.9, 1.98 }, { -112.7, 9.8, -182.7, 1.84 }, { -113.1, 11.4, -182.4, 1.83 },
			{ -109.6, 13.5, -179.9, 1.92 }, { -107.5, 11.0, -179.6, 1.97 } };

	@Test
	void onyxAgainProvesAllThreeRulesOutTheEmptyOne() {
		ShaftTracker tracker = new ShaftTracker(TextPatterns.defaults(), event -> {
		});
		tracker.onWorldChange(0);
		tracker.onScoreboard(0, List.of("§711/21/26 §8m113BD ONYX_2"));
		Shaft shaft = tracker.current();
		PingFinder finder = new PingFinder();
		List<Spot> spots = CorpseSpots.defaults().get("ONYX_2");
		// types differ per visit
		Spot umber = new Spot(-162.6, 7.5, -161.7);
		Spot tungsten = new Spot(-136.6, 20.3, -178.2);
		Spot lapis = new Spot(-105.2, 10.3, -180.9);
		Spot empty = new Spot(-133.6, 0.3, -169.7);
		finder.onPing(shaft, ONYX_AGAIN[0][0], ONYX_AGAIN[0][1], ONYX_AGAIN[0][2], (float) ONYX_AGAIN[0][3], spots);
		assertEquals(List.of(umber), finder.confirmed(shaft), "first ping");
		for (double[] p : ONYX_AGAIN) finder.onPing(shaft, p[0], p[1], p[2], (float) p[3], spots);
		assertEquals(List.of(umber, tungsten, lapis), finder.confirmed(shaft));
		assertTrue(finder.ruledOut(shaft).contains(empty));
		// corpses dont come back
		finder.onLoot(shaft);
		assertTrue(finder.ruledOut(shaft).contains(empty), "after a loot too");
	}

	// log 2026-12-10_16-12-07, PERI_C: umber on the 1st crystal spot, looted after the last ping. u stand 1.2 from it at
	// pitch 1.98, the plain formula said 2.8 and ruled the spot out
	private static final double[][] RIGHT_ON_IT = { { -184.7, 21.4, -174.2, 1.32 }, { -180.6, 15.0, -176.5, 1.63 },
			{ -181.0, 15.0, -179.1, 1.78 }, { -177.0, 15.0, -188.2, 1.95 }, { -179.6, 15.0, -188.2, 1.98 }, { -178.0, 15.0, -189.1, 1.97 },
			{ -177.1, 15.0, -187.7, 1.97 }, { -179.6, 15.0, -190.0, 1.98 } };

	@Test
	void standingOnTheCorpseKeepsIt() {
		ShaftTracker tracker = new ShaftTracker(TextPatterns.defaults(), event -> {
		});
		tracker.onWorldChange(0);
		tracker.onScoreboard(0, List.of("§712/10/26 §8m113BD PERI_C"));
		Shaft shaft = tracker.current();
		PingFinder finder = new PingFinder();
		List<Spot> spots = CorpseSpots.defaults().get("PERI_C");
		Spot umber = spots.getFirst();
		for (double[] p : RIGHT_ON_IT) {
			finder.onPing(shaft, p[0], p[1], p[2], (float) p[3], spots);
			assertEquals(List.of(umber), finder.confirmed(shaft));
		}
		assertTrue(finder.ruledOut(shaft).isEmpty(), finder.ruledOut(shaft).toString());
	}

	@Test
	void pitchStepIsARange() {
		// 125/63 rounded down: anything from on it to 2.5 away
		PingFinder.Ping on = PingFinder.ping(0, 0, 0, 1.98f);
		assertEquals(0, on.near(), 0.01);
		assertEquals(2.52, on.far(), 0.01);
		// 70/63: 18.69 to 18.86, narrow far out
		PingFinder.Ping out = PingFinder.ping(0, 0, 0, 1.11f);
		assertEquals(18.69, out.near(), 0.01);
		assertEquals(18.86, out.far(), 0.01);
	}

	@Test
	void pitchIsTheDistance() {
		assertEquals(19.2, PingFinder.distance(1.08f), 0.05);
		assertEquals(3.5, PingFinder.distance(1.97f), 0.05);
		assertEquals(0, PingFinder.distance(2.1f));
	}

	@Test
	void realPingsProveTheUnlootedCorpses() {
		Shaft shaft = shaft();
		PingFinder finder = new PingFinder();
		List<Spot> spots = CorpseSpots.defaults().get("ONYX_2");
		List<List<Spot>> after = play(finder, shaft, spots);
		assertEquals(List.of(TUNGSTEN), after.getFirst(), "only spot 19.2 away");
		assertTrue(after.get(5).contains(LAPIS), "6.8 s in, not 26.9 like w/ 2 pings");
		List<Spot> end = after.getLast();
		assertEquals(3, end.size(), end.toString());
		assertTrue(end.contains(TUNGSTEN) && end.contains(LAPIS) && end.contains(FAR_TUNGSTEN));
		assertTrue(!end.contains(LOOTED), "looted lapis is closer than the pings say");
	}

	@Test
	void missingSpotGetsNoBox() {
		Shaft shaft = shaft();
		PingFinder finder = new PingFinder();
		// far tungsten not in the data
		List<Spot> spots = CorpseSpots.defaults().get("ONYX_2").stream().filter(spot -> !spot.equals(FAR_TUNGSTEN)).toList();
		List<Spot> end = play(finder, shaft, spots).getLast();
		assertEquals(2, end.size(), end.toString());
	}

	@Test
	void lootKeepsProvenNewShaftClearsAll() {
		Shaft shaft = shaft();
		PingFinder finder = new PingFinder();
		List<Spot> spots = CorpseSpots.defaults().get("ONYX_2");
		finder.onPing(shaft, PINGS[0][0], PINGS[0][1], PINGS[0][2], (float) PINGS[0][3], spots);
		finder.onLoot(shaft);
		// 19.2 from here: lapis gone from the spot, tungsten still fits
		assertEquals(List.of(TUNGSTEN), finder.confirmed(shaft), "proven stays");
		play(finder, shaft, spots);
		assertTrue(finder.confirmed(shaft()).isEmpty(), "other shaft");
	}
}
