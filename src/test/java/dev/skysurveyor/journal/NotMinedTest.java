package dev.skysurveyor.journal;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;

import com.google.gson.Gson;
import org.junit.jupiter.api.Test;

import dev.skysurveyor.detection.Corpse;
import dev.skysurveyor.journal.JournalStats.CorpseCount;

import static dev.skysurveyor.journal.EntryBuilder.entry;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NotMinedTest {
	private static final GemYield JADE = new GemYield("Jade", 0, 1600, 20, 0, 0);
	private static final MetalYield UMBER = new MetalYield("Umber", 0, 3, 0);

	private static JournalEntry mined(long at) {
		return entry().enteredAt(at).gems(JADE).build();
	}

	private static JournalEntry skipped(long at) {
		return entry().enteredAt(at).build();
	}

	private static int[] played(List<JournalEntry> shafts) {
		return IntStream.range(0, shafts.size()).toArray();
	}

	@Test
	void minedIsGemsOrMetal() {
		assertFalse(NotMined.of(mined(0)));
		assertFalse(NotMined.of(entry().shaftId("TUNG_1").metal(UMBER).build()));
		assertTrue(NotMined.of(skipped(0)));
	}

	// 0.28.0-alpha.4 journal line, gems saved but all 0
	@Test
	void allZeroGemsFromOldSavesIsNotMined() {
		GemYield zero = new Gson().fromJson("{\"gem\":\"Aquamarine\",\"rough\":0,\"flawed\":0,\"fine\":0,\"tailRough\":0,\"tailFlawed\":0}",
				GemYield.class);
		assertTrue(NotMined.of(entry().gems(zero).build()));
		assertTrue(NotMined.of(entry().metal(new MetalYield("Umber", 0, 0, 0)).build()));
	}

	// 0.25.0 save: no mining numbers yet, 127 shafts w/o gems or metal + 1 w/ all-0 gems (python count 12-09)
	@Test
	void oldSaveWithoutMiningNumbers() throws Exception {
		Path path = Path.of(NotMinedTest.class.getResource("/old-saves/0.25.0/journal.jsonl").toURI());
		List<JournalEntry> entries = new JournalFile(path, Runnable::run).load().join();
		assertEquals(154, entries.size());
		assertTrue(entries.stream().allMatch(e -> e.mining() == null));
		assertEquals(128, entries.stream().filter(NotMined::of).count());
	}

	@Test
	void splitKeepsTheOrderInEachPart() {
		List<JournalEntry> shafts = List.of(skipped(0), mined(1), skipped(2), mined(3), skipped(4));
		NotMined.Split split = NotMined.split(shafts, played(shafts), true);
		assertArrayEquals(new int[] {1, 3}, split.mined());
		assertArrayEquals(new int[] {0, 2, 4}, split.fold());
		// a sort sorts inside each part
		NotMined.Split sorted = NotMined.split(shafts, new int[] {4, 3, 2, 1, 0}, true);
		assertArrayEquals(new int[] {3, 1}, sorted.mined());
		assertArrayEquals(new int[] {4, 2, 0}, sorted.fold());
	}

	@Test
	void noFoldOffOrUnderTwoOrNoneMined() {
		List<JournalEntry> both = List.of(skipped(0), mined(1), skipped(2));
		assertNull(NotMined.split(both, played(both), false));
		List<JournalEntry> one = List.of(skipped(0), mined(1), mined(2));
		assertNull(NotMined.split(one, played(one), true));
		List<JournalEntry> none = List.of(skipped(0), skipped(1), skipped(2));
		assertNull(NotMined.split(none, played(none), true));
		assertEquals(2, NotMined.split(both, played(both), true).fold().length);
	}

	@Test
	void sumsAddUpTheFold() {
		JournalEntry a = entry().enteredAt(5_000).durationMillis(40_000).searchMillis(30_000L).exitPowder(1_000).pristineProcs(2)
				.corpses(List.of(new Corpse("Lapis", true), new Corpse("Lapis", false), new Corpse("Tungsten", true))).build();
		JournalEntry b = entry().enteredAt(2_000).durationMillis(20_000).searchMillis(60_000L).exitPowder(1_500).scrapFound(1)
				.campfiresAt(List.of(9L)).corpses(List.of(new Corpse("Lapis", true))).build();
		JournalEntry c = entry().enteredAt(9_000).durationMillis(10_000).exitPowder(500).build();
		List<JournalEntry> shafts = List.of(a, mined(3_000), b, c);
		NotMined.Split split = NotMined.split(shafts, played(shafts), true);
		NotMined.Sums sums = NotMined.sums(shafts, split.fold(), Arrays.asList(1.5e6, 9e6, null, 0.5e6));
		assertEquals(3, sums.shafts());
		assertEquals(2_000, sums.firstEntered());
		// avg of the ones w/ a spawn
		assertEquals(45_000L, sums.spawn());
		assertEquals(70_000, sums.inside());
		assertEquals(3_000, sums.powder());
		assertEquals(2e6, sums.coins());
		assertEquals(1, sums.campfires());
		assertEquals(2, sums.pristine());
		assertEquals(1, sums.scrap());
		assertEquals(0, sums.blocks());
		assertEquals(new CorpseCount(2, 3), sums.corpses().get("Lapis"));
		assertEquals(new CorpseCount(1, 1), sums.corpses().get("Tungsten"));
	}

	@Test
	void noSpawnOrPriceStaysNull() {
		List<JournalEntry> shafts = List.of(skipped(0), mined(1), skipped(2));
		NotMined.Sums sums = NotMined.sums(shafts, NotMined.split(shafts, played(shafts), true).fold(), Arrays.asList(null, 1.0, null));
		assertNull(sums.spawn());
		assertNull(sums.coins());
	}
}
