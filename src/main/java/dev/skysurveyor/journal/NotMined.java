package dev.skysurveyor.journal;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import dev.skysurveyor.journal.JournalStats.CorpseCount;

// no gems or metal mined = the Mined column's "-". old shafts w/o mining numbers too
public final class NotMined {
	// both parts keep the order they came in (played or sorted)
	public record Split(int[] mined, int[] fold) {
	}

	// what the fold row shows. spawn/coins null = none had one
	public record Sums(int shafts, long firstEntered, Long spawn, long inside, Map<String, CorpseCount> corpses, long powder,
			Double coins, int campfires, int pristine, int scrap, long blocks) {
	}

	private NotMined() {
	}

	// old saves have all-0 gem yields, same as none
	public static boolean of(JournalEntry entry) {
		boolean gems = entry.gems() != null && entry.gems().fineEquivalent() > 0;
		boolean metal = entry.metal() != null && entry.metal().raw() + entry.metal().enchanted() + entry.metal().refined() > 0;
		return !gems && !metal;
	}

	// null = no fold: off, under 2 not mined or none mined
	public static Split split(List<JournalEntry> shafts, int[] order, boolean on) {
		if (!on) return null;
		List<Integer> mined = new ArrayList<>();
		List<Integer> fold = new ArrayList<>();
		for (int i : order) (of(shafts.get(i)) ? fold : mined).add(i);
		if (fold.size() < 2 || mined.isEmpty()) return null;
		return new Split(ints(mined), ints(fold));
	}

	// coins in shafts order, null = no price
	public static Sums sums(List<JournalEntry> shafts, int[] fold, List<Double> coins) {
		List<JournalEntry> in = new ArrayList<>();
		long first = Long.MAX_VALUE;
		long spawnSum = 0;
		int spawns = 0;
		long inside = 0;
		long powder = 0;
		Double coinSum = null;
		int campfires = 0;
		int pristine = 0;
		int scrap = 0;
		long blocks = 0;
		for (int i : fold) {
			JournalEntry entry = shafts.get(i);
			in.add(entry);
			first = Math.min(first, entry.enteredAt());
			if (entry.searchMillis() != null) {
				spawnSum += entry.searchMillis();
				spawns++;
			}
			inside += entry.durationMillis();
			powder += JournalStats.powder(entry);
			if (coins.get(i) != null) coinSum = (coinSum == null ? 0 : coinSum) + coins.get(i);
			campfires += JournalStats.campfireCount(entry);
			pristine += entry.pristineProcs();
			scrap += entry.scrapFound();
			if (entry.mining() != null) blocks += entry.mining().blocks();
		}
		Long spawn = spawns == 0 ? null : Math.round(spawnSum / (double) spawns);
		return new Sums(fold.length, first, spawn, inside, CorpseCounts.of(in), powder, coinSum, campfires, pristine, scrap, blocks);
	}

	private static int[] ints(List<Integer> list) {
		return list.stream().mapToInt(Integer::intValue).toArray();
	}
}
