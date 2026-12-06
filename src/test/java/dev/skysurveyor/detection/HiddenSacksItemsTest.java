package dev.skysurveyor.detection;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.detection.ShaftEvent.CorpseLooted;
import dev.skysurveyor.detection.ShaftEvent.SacksChanged;

import static org.junit.jupiter.api.Assertions.assertEquals;

// rec 8 PERI_C: lapis loot w/ flawed citrine x40 + peridot x20, next sacks msg only "+60 other items."
class HiddenSacksItemsTest {
	private static Shaft looted() {
		Shaft shaft = new Shaft(0);
		shaft.apply(new CorpseLooted(new CorpseLoot("Lapis", true, List.of(new ItemCount("Enchanted Glacite", 2),
				new ItemCount("Flawed Citrine Gemstone", 40), new ItemCount("Flawed Peridot Gemstone", 20)), 4_756)), 585_312);
		return shaft;
	}

	@Test
	void lootInOtherItemsIsntTakenOff() {
		Shaft shaft = looted();
		shaft.apply(new SacksChanged(23, List.of(new ItemCount("Enchanted Glacite", 36), new ItemCount("Fine Peridot Gemstone", 1)),
				List.of(), 60, 0), 606_194);
		assertEquals(Map.of("Enchanted Glacite", 2L), shaft.notMinedInSacks());
	}

	@Test
	void fullListTakesAllLootOff() {
		Shaft shaft = looted();
		shaft.apply(new SacksChanged(23, List.of(new ItemCount("Enchanted Glacite", 36), new ItemCount("Flawed Citrine Gemstone", 40),
				new ItemCount("Flawed Peridot Gemstone", 300)), List.of(), 0, 0), 606_194);
		assertEquals(Map.of("Enchanted Glacite", 2L, "Flawed Citrine Gemstone", 40L, "Flawed Peridot Gemstone", 20L), shaft.notMinedInSacks());
	}

	@Test
	void cappedListTakesOffAtMostWhatItShows() {
		Shaft shaft = looted();
		shaft.apply(new SacksChanged(23, List.of(new ItemCount("Enchanted Glacite", 1), new ItemCount("Flawed Peridot Gemstone", 300)),
				List.of(), 40, 0), 606_194);
		assertEquals(Map.of("Enchanted Glacite", 1L, "Flawed Peridot Gemstone", 20L), shaft.notMinedInSacks());
	}

	// counts made up: loot msg w/o mining doesnt count, so its loot isnt taken off the mined gems later
	@Test
	void lootInAMsgThatDoesntCountIsntTakenOff() {
		Shaft shaft = new Shaft(0, true, -1, -1);
		shaft.mined(1_000);
		shaft.apply(new SacksChanged(5, List.of(new ItemCount("Flawed Peridot Gemstone", 300)), List.of(), 0, 0), 3_000);
		shaft.apply(new CorpseLooted(new CorpseLoot("Lapis", false, List.of(new ItemCount("Flawed Peridot Gemstone", 20)), 4_421)), 20_000);
		shaft.apply(new SacksChanged(5, List.of(new ItemCount("Flawed Peridot Gemstone", 20)), List.of(), 0, 0), 25_000);
		assertEquals(Map.of(), shaft.notMinedInSacks());
		assertEquals(Map.of("Flawed Peridot Gemstone", 300L), shaft.sacksNet());
		assertEquals(Map.of("Flawed Peridot Gemstone", 320L), shaft.sacksAdded());
	}

	// counts made up: spawn block mined just before the world change, 1st msg inside before any hit there
	@Test
	void miningBeforeTheWorldChangeCounts() {
		ShaftTracker tracker = new ShaftTracker(TextPatterns.defaults(), event -> {
		});
		tracker.onWorldChange(0);
		tracker.onBlockHit(10_000);
		tracker.onWorldChange(12_000);
		tracker.onScoreboard(14_000, List.of("§711/21/26 §8m113BD JADE_1"));
		Shaft shaft = tracker.current();
		shaft.apply(new SacksChanged(18, List.of(new ItemCount("Rough Jade Gemstone", 200)), List.of(), 0, 0), 20_000);
		assertEquals(Map.of("Rough Jade Gemstone", 200L), shaft.sacksNet());
	}
}
