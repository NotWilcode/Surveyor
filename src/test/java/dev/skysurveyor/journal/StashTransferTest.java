package dev.skysurveyor.journal;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.detection.Shaft;
import dev.skysurveyor.detection.ShaftEvent.ShaftLeft;
import dev.skysurveyor.detection.ShaftTracker;
import dev.skysurveyor.detection.TextPatterns;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

// report S7LF 12-04 (research/22): sacks msgs + times from its events.jsonl, T0 = the shafts world change
// the report has no block hits + clean text only, so hit times + colours are made up
class StashTransferTest {
	private static final TextPatterns PATTERNS = TextPatterns.defaults();
	private static final String TRANSFER = "§aYou have successfully transferred your items from this stash to your sacks!";

	private static final long T0 = 100_000;

	private final List<Shaft> left = new ArrayList<>();
	private final ShaftTracker tracker = new ShaftTracker(PATTERNS, event -> {
		if (event instanceof ShaftLeft l) left.add(l.shaft());
	});

	private JournalEntry entry() {
		return JournalEntry.of(left.getFirst(), 0, null, PATTERNS);
	}

	// mined in the tunnels first, like every real session
	private void enter(String id) {
		tracker.onBlockHit(T0 - 60_000);
		tracker.onWorldChange(T0);
		tracker.onScoreboard(T0 + 1_500, List.of("§e§lSKYBLOCK", "§711/17/26 §8m19AB " + id));
	}

	private void hits(long from, long to) {
		for (long t = from; t <= to; t += 500) tracker.onBlockHit(T0 + t);
	}

	private void chat(long now, String legacy) {
		tracker.onChat(T0 + now, legacy, List.of());
	}

	private void leave(long now) {
		tracker.onWorldChange(T0 + now);
	}

	// "1,536 Rough Peridot Gemstone"
	private void sacks(long now, int window, List<String> added, List<String> removed) {
		List<String> hovers = new ArrayList<>();
		hovers.add("§aAdded items:\n" + String.join("\n", added.stream().map(item -> line("§a  +", item)).toList()));
		if (!removed.isEmpty()) hovers.add("§cRemoved items:\n" + String.join("\n", removed.stream().map(item -> line("§c  -", item)).toList()));
		tracker.onChat(T0 + now, "§6[Sacks] §a+1§e items§e.§8 (Last " + window + "s.)", hovers);
	}

	private static String line(String sign, String item) {
		String[] parts = item.split(" ", 2);
		return sign + parts[0] + " §e" + parts[1] + "§8 (Gemstones Sack)§a";
	}

	// AQUA_C: no mining, 1.7M of stash peridot counted as other drops
	@Test
	void transferWithoutMiningIsntADrop() {
		enter("AQUA_C");
		// magic find + icons unknown, format from RareDropTest
		chat(11_200, "§6§lRARE DROP! §9\ue054 Fine Aquamarine Gemstone §b(§b+105\ue01a Magic Find§b)");
		sacks(30_800, 22, List.of("17 Enchanted Glacite", "1 Enchanted Hard Stone", "332 Hard Stone"), List.of("576 Hard Stone"));
		// 1st batch, 2.3 s before the line
		sacks(49_800, 10, List.of("4 Fine Peridot Gemstone", "276 Flawed Peridot Gemstone", "1,536 Rough Peridot Gemstone"),
				List.of("320 Flawed Peridot Gemstone", "1,600 Rough Peridot Gemstone"));
		chat(52_100, TRANSFER);
		sacks(57_800, 6,
				List.of("3 Flawed Sapphire Gemstone", "200 Rough Sapphire Gemstone", "60 Flawed Onyx Gemstone", "2 Flawed Amethyst Gemstone",
						"200 Rough Amethyst Gemstone", "1 Fine Aquamarine Gemstone", "3 Flawed Amber Gemstone", "200 Rough Amber Gemstone",
						"2 Flawed Topaz Gemstone", "200 Rough Topaz Gemstone", "40 Fine Peridot Gemstone", "3,110 Flawed Peridot Gemstone",
						"14,476 Rough Peridot Gemstone", "2 Flawed Jade Gemstone", "200 Rough Jade Gemstone"),
				List.of("240 Rough Sapphire Gemstone", "80 Flawed Onyx Gemstone", "160 Rough Amethyst Gemstone", "240 Rough Amber Gemstone",
						"160 Rough Topaz Gemstone", "3,120 Flawed Peridot Gemstone", "14,480 Rough Peridot Gemstone", "160 Rough Jade Gemstone"));
		leave(71_000);

		JournalEntry entry = entry();
		// rare drop from chat stays
		assertEquals(Map.of("Fine Aquamarine Gemstone", 1L), entry.otherDrops());
		assertNull(entry.gems());
		// raw msgs still saved
		assertEquals(44L, entry.sacksAdded().get("Fine Peridot Gemstone"));
		assertEquals(Map.of(), left.getFirst().compactionOwed(), "nothing billed to mining outside shafts");
	}

	// PERI_2: 2 blocks mined before the transfer, 520k of own gem from the stash counted as mined
	@Test
	void transferOfTheShaftsOwnGem() {
		enter("PERI_2");
		hits(2_000, 15_000);
		chat(8_000, "§d§lPRISTINE! §fYou found §a\ue053 Flawed Peridot Gemstone §8x24§f!");
		chat(12_000, "§d§lPRISTINE! §fYou found §a\ue053 Flawed Peridot Gemstone §8x24§f!");
		sacks(15_800, 10, List.of("3 Enchanted Hard Stone", "2 Enchanted Iron Ingot", "1,710 Hard Stone", "359 Iron Ingot"),
				List.of("1,728 Hard Stone", "320 Iron Ingot"));
		chat(27_200, TRANSFER);
		sacks(44_900, 18, List.of("13 Fine Peridot Gemstone", "1,084 Flawed Peridot Gemstone", "4,965 Rough Peridot Gemstone"),
				List.of("1,040 Flawed Peridot Gemstone", "4,960 Rough Peridot Gemstone"));
		// a kill, no mining near it
		sacks(63_900, 5,
				List.of("2 Enchanted Glacite", "40 Rough Sapphire Gemstone", "40 Flawed Amethyst Gemstone", "40 Rough Amber Gemstone",
						"1 Flawed Topaz Gemstone", "40 Rough Topaz Gemstone", "1 Flawed Jade Gemstone", "40 Rough Jade Gemstone"),
				List.of("80 Rough Topaz Gemstone", "80 Rough Jade Gemstone"));
		leave(74_900);

		JournalEntry entry = entry();
		assertNull(entry.gems(), "the 2 blocks went to the stash too");
		assertEquals(Map.of("Enchanted Hard Stone", 3L, "Enchanted Iron Ingot", 2L, "Iron Ingot", 359L), entry.otherDrops());
	}

	// counts made up: the line in a msgs window drops it, its procs become the tail
	@Test
	void transferWhileMining() {
		enter("JADE_1");
		hits(2_000, 100_000);
		sacks(30_000, 28, List.of("500 Flawed Jade Gemstone", "3,000 Rough Jade Gemstone"), List.of());
		chat(40_000, "§d§lPRISTINE! §fYou found §a\ue053 Flawed Jade Gemstone §8x25§f!");
		chat(45_000, "§d§lPRISTINE! §fYou found §a\ue053 Flawed Jade Gemstone §8x25§f!");
		chat(50_000, TRANSFER);
		sacks(60_000, 30, List.of("600 Flawed Jade Gemstone", "4,000 Rough Jade Gemstone", "40 Fine Peridot Gemstone", "16,000 Rough Peridot Gemstone"),
				List.of());
		sacks(90_000, 30, List.of("500 Flawed Jade Gemstone", "3,000 Rough Jade Gemstone"), List.of());
		leave(100_000);

		JournalEntry entry = entry();
		assertEquals(Map.of(), entry.otherDrops());
		assertEquals(new GemYield("Jade", 6_000, 1_000, 0, 300, 50), entry.gems());
	}

	// transfer in the tunnels, msg after entering
	@Test
	void transferRightBeforeEntering() {
		tracker.onBlockHit(T0 - 60_000);
		tracker.onWorldChange(T0 - 50_000);
		tracker.onChat(T0 - 2_000, TRANSFER, List.of());
		tracker.onWorldChange(T0);
		tracker.onScoreboard(T0 + 1_500, List.of("§e§lSKYBLOCK", "§711/17/26 §8m19AB JADE_1"));
		hits(2_000, 6_000);
		sacks(6_000, 10, List.of("40 Fine Peridot Gemstone", "300 Rough Jade Gemstone"), List.of());
		leave(30_000);
		assertEquals(Map.of(), entry().otherDrops());
		assertNull(entry().gems());
	}

	// rec 12-02 21:08 JADE_1 at 45.9 s: mob drops, last block hit 11.7 s before
	@Test
	void mobDropsWithoutMiningArentCounted() {
		enter("JADE_1");
		hits(2_000, 34_200);
		mobDrops(45_900);
		leave(60_000);
		assertEquals(Map.of(), entry().otherDrops());
		assertNull(entry().gems());
	}

	@Test
	void mobDropsWhileMiningCount() {
		enter("JADE_1");
		hits(2_000, 44_000);
		mobDrops(45_900);
		leave(60_000);
		assertEquals(Map.of("Enchanted Glacite", 3L, "Flawed Sapphire Gemstone", 40L, "Rough Amethyst Gemstone", 40L, "Rough Amber Gemstone", 40L,
				"Rough Topaz Gemstone", 40L), entry().otherDrops());
		assertEquals(40, entry().gems().rough());
	}

	private void mobDrops(long now) {
		sacks(now, 5, List.of("3 Enchanted Glacite", "40 Flawed Sapphire Gemstone", "40 Rough Amethyst Gemstone", "40 Rough Amber Gemstone",
				"40 Rough Topaz Gemstone", "40 Rough Jade Gemstone"), List.of());
	}

	// recs before 0.2.0 have no block hits, everything counts like before
	@Test
	void noHitsEverSeenCountsEveryMsg() {
		tracker.onWorldChange(T0);
		tracker.onScoreboard(T0 + 1_500, List.of("§e§lSKYBLOCK", "§711/17/26 §8m19AB JADE_1"));
		sacks(40_000, 30, List.of("500 Flawed Jade Gemstone", "3,000 Rough Jade Gemstone"), List.of());
		leave(60_000);
		assertEquals(new GemYield("Jade", 3_000, 500, 0, 0, 0), entry().gems());
	}

	// hits before the world change dont count for the shaft
	@Test
	void hitsBeforeEnteringDontCount() {
		tracker.onBlockHit(T0 - 1_000);
		tracker.onWorldChange(T0);
		tracker.onScoreboard(T0 + 1_500, List.of("§e§lSKYBLOCK", "§711/17/26 §8m19AB JADE_1"));
		sacks(4_000, 10, List.of("1,497 Hard Stone", "928 Flawed Peridot Gemstone"), List.of());
		leave(60_000);
		assertEquals(Map.of(), entry().otherDrops());
	}

	@Test
	void pickaxeAbilityCountsAsMining() {
		enter("JADE_1");
		chat(20_000, "§aYou used your §6Pickobulus §aPickaxe Ability!");
		sacks(40_000, 30, List.of("500 Flawed Jade Gemstone", "3,000 Rough Jade Gemstone"), List.of());
		leave(60_000);
		assertEquals(new GemYield("Jade", 3_000, 500, 0, 0, 0), entry().gems());
	}
}
