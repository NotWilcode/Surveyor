package dev.skysurveyor.corpse;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.data.CorpseSpots;
import dev.skysurveyor.data.CorpseSpots.Spot;
import dev.skysurveyor.data.CorpseType;
import dev.skysurveyor.detection.Shaft;
import dev.skysurveyor.detection.ShaftTracker;
import dev.skysurveyor.detection.TextPatterns;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CorpseMapTest {
	// jasper 1 spots from corpse_spots.txt, 1st two
	private static final List<Spot> FIXED = CorpseSpots.defaults().get("JASP_1");
	private static final Spot A = FIXED.get(0);
	private static final Spot B = FIXED.get(1);
	// tab list format from EntryTitleTest
	private static final List<String> TWO = List.of("§b§lFrozen Corpses:", "§r §9Lapis§f: §c§lNOT LOOTED", "§r §7Tungsten§f: §c§lNOT LOOTED", "");
	private static final List<String> THREE = List.of("§b§lFrozen Corpses:", "§r §9Lapis§f: §c§lNOT LOOTED", "§r §7Tungsten§f: §c§lNOT LOOTED",
			"§r §6Umber§f: §c§lNOT LOOTED", "");
	private static final List<String> DONE = List.of("§b§lFrozen Corpses:", "§r §9Lapis§f: §a§lLOOTED", "§r §7Tungsten§f: §a§lLOOTED", "");
	private static final int LAPIS_DYE = 0x123456;

	private final ShaftTracker tracker = new ShaftTracker(TextPatterns.defaults(), event -> {
	});
	private final CorpseMap map = new CorpseMap();

	private Shaft enter(String code) {
		tracker.onWorldChange(0);
		tracker.onScoreboard(0, List.of("§711/21/26 §8m113BD " + code));
		return tracker.current();
	}

	@Test
	void nothingWithoutProof() {
		Shaft shaft = enter("JASP_1");
		tracker.onTabList(0, THREE);
		assertEquals(FIXED, map.candidates(shaft, FIXED));
		assertTrue(map.boxes(shaft, FIXED, List.of()).isEmpty(), "no pings, no box");
	}

	@Test
	void provenSpotIsPlainUntilSeen() {
		Shaft shaft = enter("JASP_1");
		tracker.onTabList(0, THREE);
		assertEquals(List.of(new CorpseMap.Box(A, null, -1)), map.boxes(shaft, FIXED, List.of(A)));
		assertEquals("Corpse 3m", CorpseMap.label(map.boxes(shaft, FIXED, List.of(A)).getFirst(), 3.2));
		map.onSeen(shaft, FIXED, 7, CorpseType.LAPIS, LAPIS_DYE, A.x() + 0.3, A.y(), A.z());
		CorpseMap.Box seen = map.boxes(shaft, FIXED, List.of(A)).getFirst();
		assertEquals(new CorpseMap.Box(new Spot(A.x() + 0.3, A.y(), A.z()), CorpseType.LAPIS, LAPIS_DYE), seen);
		assertEquals("Lapis 3m", CorpseMap.label(seen, 3.2));
		assertEquals(1, map.boxes(shaft, FIXED, List.of(A)).size(), "seen + proven = one box");
	}

	@Test
	void provenSpotTakesTheOnlyKindLeft() {
		Shaft shaft = enter("JASP_1");
		tracker.onTabList(0, List.of("§b§lFrozen Corpses:", "§r §9Lapis§f: §a§lLOOTED", "§r §6Umber§f: §c§lNOT LOOTED",
				"§r §6Umber§f: §c§lNOT LOOTED", ""));
		CorpseMap.Box box = map.boxes(shaft, FIXED, List.of(A)).getFirst();
		assertEquals(new CorpseMap.Box(A, CorpseType.UMBER, CorpseType.UMBER.argb() & 0xFFFFFF), box);
		assertEquals("Umber 3m", CorpseMap.label(box, 3.2));
		// tab list not caught up yet
		tracker.onTabList(1, List.of("§b§lFrozen Corpses:", "§r §9Lapis§f: §c§lNOT LOOTED", "§r §6Umber§f: §c§lNOT LOOTED", ""));
		assertEquals(new CorpseMap.Box(A, null, -1), map.boxes(shaft, FIXED, List.of(A)).getFirst());
	}

	@Test
	void seenCorpseGetsABoxWithoutPings() {
		Shaft shaft = enter("JASP_1");
		tracker.onTabList(0, THREE);
		// no dye = type colour
		map.onSeen(shaft, FIXED, 8, CorpseType.TUNGSTEN, -1, B.x(), B.y(), B.z());
		assertEquals(List.of(new CorpseMap.Box(B, CorpseType.TUNGSTEN, CorpseType.TUNGSTEN.argb() & 0xFFFFFF)), map.boxes(shaft, FIXED, List.of()));
		// off the data, still a box, and its loot hides it
		map.onSeen(shaft, FIXED, 9, CorpseType.UMBER, -1, 0, 0, 0);
		assertEquals(2, map.boxes(shaft, FIXED, List.of()).size());
		map.onLoot(shaft, FIXED, 1, 0, 0);
		assertEquals(1, map.boxes(shaft, FIXED, List.of()).size());
		assertTrue(map.seen(9));
	}

	@Test
	void lootHidesTheNearestSpot() {
		Shaft shaft = enter("JASP_1");
		tracker.onTabList(0, TWO);
		map.onLoot(shaft, FIXED, B.x() + 1, B.y(), B.z());
		assertTrue(map.boxes(shaft, FIXED, List.of(B)).isEmpty());
		assertEquals(FIXED.size() - 1, map.candidates(shaft, FIXED).size(), "looted is no candidate");
		assertEquals(1, map.boxes(shaft, FIXED, List.of(A, B)).size());
		tracker.onTabList(1, DONE);
		assertTrue(map.boxes(shaft, FIXED, List.of(A)).isEmpty(), "tab list says all looted");
		assertTrue(map.candidates(shaft, FIXED).isEmpty());
	}

	@Test
	void newShaftStartsOver() {
		Shaft first = enter("JASP_1");
		map.onSeen(first, FIXED, 1, CorpseType.LAPIS, -1, A.x(), A.y(), A.z());
		map.onLoot(first, FIXED, B.x(), B.y(), B.z());
		Shaft second = enter("JASP_1");
		assertEquals(List.of(new CorpseMap.Box(A, null, -1)), map.boxes(second, FIXED, List.of(A)));
		assertEquals(FIXED, map.candidates(second, FIXED));
		assertTrue(map.boxes(null, FIXED, List.of(A)).isEmpty());
	}

	@Test
	void crystalSpotsAllProvenByCount() {
		List<Spot> crystal = CorpseSpots.defaults().get("PERI_C");
		Shaft shaft = enter("PERI_C");
		assertTrue(map.counted(shaft, crystal, true, Set.of()).isEmpty(), "no tab list yet");
		// log 2026-12-10_16-12-07: 3 corpses on the 3 crystal spots
		tracker.onTabList(0, THREE);
		assertEquals(crystal, map.counted(shaft, crystal, true, Set.of()));
		assertTrue(map.counted(enter("PERI_C"), crystal, false, Set.of()).isEmpty(), "not on a list that may miss spots");
	}

	@Test
	void countAfterAPingRulesOneOut() {
		Shaft shaft = enter("JASP_1");
		tracker.onTabList(0, List.of("§b§lFrozen Corpses:", "§r §9Lapis§f: §c§lNOT LOOTED", "§r §7Tungsten§f: §c§lNOT LOOTED",
				"§r §6Umber§f: §c§lNOT LOOTED", "§r §6Umber§f: §c§lNOT LOOTED", ""));
		assertTrue(map.counted(shaft, FIXED, true, Set.of()).isEmpty(), "5 spots, 4 corpses");
		Spot empty = FIXED.get(4);
		List<Spot> four = FIXED.subList(0, 4);
		assertEquals(four, map.counted(shaft, FIXED, true, Set.of(empty)));
		// tab list lags the loot: 3 spots, still 4 unlooted. proven ones stay
		map.onLoot(shaft, FIXED, A.x(), A.y(), A.z());
		assertEquals(FIXED.subList(1, 4), map.counted(shaft, FIXED, true, Set.of(empty)));
	}

	@Test
	void aLootTheTabListDoesntShowYetProvesNothing() {
		Shaft shaft = enter("JASP_1");
		tracker.onTabList(0, List.of("§b§lFrozen Corpses:", "§r §9Lapis§f: §c§lNOT LOOTED", "§r §7Tungsten§f: §c§lNOT LOOTED",
				"§r §6Umber§f: §c§lNOT LOOTED", "§r §6Umber§f: §c§lNOT LOOTED", ""));
		// 4 spots left, 3 corpses. the list still says 4
		map.onLoot(shaft, FIXED, A.x(), A.y(), A.z());
		assertTrue(map.counted(shaft, FIXED, true, Set.of()).isEmpty());
		tracker.onTabList(3_000, List.of("§b§lFrozen Corpses:", "§r §9Lapis§f: §a§lLOOTED", "§r §7Tungsten§f: §c§lNOT LOOTED",
				"§r §6Umber§f: §c§lNOT LOOTED", "§r §6Umber§f: §c§lNOT LOOTED", ""));
		assertTrue(map.counted(shaft, FIXED, true, Set.of()).isEmpty());
		Spot empty = FIXED.get(4);
		assertEquals(FIXED.subList(1, 4), map.counted(shaft, FIXED, true, Set.of(empty)), "counted once, not twice");
	}

	@Test
	void noCountOnceACorpseIsOffTheList() {
		Shaft shaft = enter("JASP_1");
		tracker.onTabList(0, THREE);
		map.onSeen(shaft, FIXED, 5, CorpseType.UMBER, -1, 0, 0, 0);
		assertTrue(map.counted(shaft, FIXED, true, Set.of(FIXED.get(3), FIXED.get(4))).isEmpty());
	}

	@Test
	void possibleSpotsUntilEveryCorpseIsFound() {
		Shaft shaft = enter("JASP_1");
		assertEquals(FIXED, map.possible(shaft, FIXED, List.of(), Set.of()), "no tab list yet, all");
		tracker.onTabList(0, THREE);
		Spot c = FIXED.get(2);
		// proven, seen + ruled out ones get their own box or none
		map.onSeen(shaft, FIXED, 3, CorpseType.LAPIS, -1, B.x(), B.y(), B.z());
		assertEquals(List.of(FIXED.get(3), FIXED.get(4)), map.possible(shaft, FIXED, List.of(A), Set.of(c)));
		map.onLoot(shaft, FIXED, A.x(), A.y(), A.z());
		assertEquals(List.of(FIXED.get(3), FIXED.get(4)), map.possible(shaft, FIXED, List.of(A), Set.of(c)), "looted still counts as found");
		// 3 corpses: looted A, seen B, proven c
		assertTrue(map.possible(shaft, FIXED, List.of(A, c), Set.of()).isEmpty());
		tracker.onTabList(0, DONE);
		assertTrue(map.possible(shaft, FIXED, List.of(), Set.of()).isEmpty(), "all looted");
	}

	@Test
	void helmetIdsFromTheLogs() {
		assertEquals(CorpseType.UMBER, CorpseType.ofHelmet("ARMOR_OF_YOG_HELMET"));
		assertEquals(CorpseType.TUNGSTEN, CorpseType.ofHelmet("MINERAL_HELMET"));
		assertEquals(null, CorpseType.ofHelmet("UMBER_HELMET"));
		assertEquals(null, CorpseType.ofHelmet(null));
	}

	@Test
	void distanceToTheBox() {
		Spot spot = new Spot(10.5, 4, 10.5);
		assertEquals(0, CorpseMap.distance(spot, 10.8, 4.5, 10.2));
		assertEquals(2.1, CorpseMap.distance(spot, 13, 4, 10.5), 1e-9);
		assertEquals(3, CorpseMap.distance(spot, 10.5, 1, 10.5), 1e-9);
	}
}
