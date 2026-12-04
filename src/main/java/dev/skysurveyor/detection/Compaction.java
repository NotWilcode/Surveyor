package dev.skysurveyor.detection;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import dev.skysurveyor.data.Ladder;
import dev.skysurveyor.detection.ShaftEvent.SacksChanged;

// sacks compact since skyblock 0.27.3: msg adds gross + removes what got compacted
// f.e. +4,133 Glacite +32 Enchanted Glacite, -4,160 Glacite (rec 6 at 0:01.8)
// other removes (sell sacks, withdraw) stay ignored
public final class Compaction {
	// per item, short from earlier msgs, off its next adds
	private final Map<String, Long> owed = new HashMap<>();
	// in the sacks but never counted (stash, loot only msgs)
	private final Map<String, Long> free = new HashMap<>();

	// crafted = supercraft results since the last msg
	// compaction removes whole steps (always 160s / 576s in rec 6), max one per compacted add
	// else sell or withdraw, f.e. selling rough while pristine adds flawed
	// compaction + a sell of the same item in one msg = plain remove, rare
	public static Map<String, Long> of(SacksChanged sacks, Map<String, Long> crafted) {
		Map<String, Long> added = new HashMap<>();
		sacks.added().forEach(item -> added.merge(item.item(), item.count(), Long::sum));
		Map<String, Long> removed = new LinkedHashMap<>();
		sacks.removed().forEach(item -> removed.merge(item.item(), item.count(), Long::sum));
		Map<String, Long> compacted = new LinkedHashMap<>();
		removed.forEach((item, count) -> {
			Ladder.Step step = Ladder.compactsInto(item);
			if (step == null) return;
			long craftedInto = crafted.getOrDefault(step.into(), 0L);
			// no compacted form in the same msg = plain remove
			long into = added.getOrDefault(step.into(), 0L) - craftedInto;
			// supercraft inputs arent compaction
			long taken = count - craftedInto * step.per();
			if (into <= 0 || taken <= 0 || taken % step.per() != 0 || taken / step.per() > into) return;
			compacted.put(item, taken);
		});
		return compacted;
	}

	// tier mix before compacting, for tail ratios. never below 0
	public static Map<String, Long> beforeCompacting(Map<String, Long> added, Map<String, Long> compacted) {
		Map<String, Long> made = new LinkedHashMap<>(added);
		compacted.forEach((item, count) -> {
			Ladder.Step step = Ladder.compactsInto(item);
			if (step != null) made.computeIfPresent(step.into(), (into, has) -> Math.max(0, has - count / step.per()));
		});
		return made;
	}

	// what a msg brought itself + left in the sacks. made from older items = not its own
	// f.e. +100 rough +52 flawed -4,160 rough: 51 of the flawed came from 4,060 older rough
	public static Map<String, Long> own(SacksChanged sacks, Map<String, Long> compacted) {
		Map<String, Long> added = new LinkedHashMap<>();
		sacks.added().forEach(item -> added.merge(item.item(), item.count(), Long::sum));
		Map<String, Long> own = new LinkedHashMap<>();
		added.forEach((item, count) -> {
			long left = count - compacted.getOrDefault(item, 0L);
			if (left > 0) own.put(item, left);
		});
		compacted.forEach((item, count) -> {
			long older = count - added.getOrDefault(item, 0L);
			Ladder.Step step = Ladder.compactsInto(item);
			if (older <= 0 || step == null) return;
			long made = Math.round(older / (double) step.per());
			own.computeIfPresent(step.into(), (into, has) -> has > made ? has - made : null);
		});
		return own;
	}

	// uncounted items a later msg compacts: not short, + what they made isnt counted either
	public void free(Map<String, Long> uncounted) {
		uncounted.forEach((item, count) -> free.merge(item, count, Long::sum));
	}

	// compaction can use earlier msgs adds (4,133 in, 4,160 out),
	// that shortfall is owed, comes off the next adds
	public Map<String, Long> net(Map<String, Long> added, Map<String, Long> compacted) {
		Set<String> items = new LinkedHashSet<>(added.keySet());
		items.addAll(compacted.keySet());
		Map<String, Long> made = fromFree(added, compacted);
		Map<String, Long> net = new LinkedHashMap<>();
		for (String item : items) {
			long count = added.getOrDefault(item, 0L) - compacted.getOrDefault(item, 0L) - owed.getOrDefault(item, 0L)
					- made.getOrDefault(item, 0L);
			if (count < 0) {
				owed.put(item, -count);
			} else {
				owed.remove(item);
				if (count > 0) net.put(item, count);
			}
		}
		return net;
	}

	// per item: + what compacting free items made (not ours), - the free inputs used (not short)
	// lowest tier first, what free items made is free too
	private Map<String, Long> fromFree(Map<String, Long> added, Map<String, Long> compacted) {
		Map<String, Long> made = new HashMap<>();
		List<String> items = new ArrayList<>(compacted.keySet());
		items.sort(Comparator.comparingInt(Compaction::stepsLeft).reversed());
		for (String item : items) {
			Ladder.Step step = Ladder.compactsInto(item);
			long shortBy = compacted.get(item) + owed.getOrDefault(item, 0L) - added.getOrDefault(item, 0L) + made.getOrDefault(item, 0L);
			long used = Math.min(shortBy, free.getOrDefault(item, 0L));
			if (step == null || used <= 0) continue;
			long into = Math.round(used / (double) step.per());
			free.merge(item, -used, Long::sum);
			free.merge(step.into(), into, Long::sum);
			made.merge(item, -used, Long::sum);
			made.merge(step.into(), into, Long::sum);
		}
		return made;
	}

	private static int stepsLeft(String item) {
		int steps = 0;
		for (Ladder.Step step = Ladder.compactsInto(item); step != null && steps < 8; step = Ladder.compactsInto(step.into())) steps++;
		return steps;
	}

	public Map<String, Long> owed() {
		return Map.copyOf(owed);
	}

	// f.e. a shafts shortfall, paid by the adds after it
	public void owe(Map<String, Long> more) {
		more.forEach((item, count) -> owed.merge(item, count, Long::sum));
	}
}
