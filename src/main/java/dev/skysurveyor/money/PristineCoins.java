package dev.skysurveyor.money;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;

import dev.skysurveyor.journal.CorpseCounts;
import dev.skysurveyor.journal.GemYield;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.journal.JournalStats.CorpseCount;
import dev.skysurveyor.money.ShaftValue.Part;

// what frozen perfection added to ur mined gems (Docs/suggestions-0.29-design.md, Pristine)
// part of Mined gems, not on top
public record PristineCoins(double coins, int shafts, Map<String, Type> types) {
	public static final PristineCoins NONE = new PristineCoins(0, 0, Map.of());

	public record Type(int corpses, double coins) {
		public double each() {
			return corpses == 0 ? 0 : coins / corpses;
		}
	}

	// mined = mined shafts in the money, perCorpse = share pts a corpse in that shaft (GameData.sharePerCorpse)
	public static PristineCoins of(List<JournalEntry> mined, Function<JournalEntry, ShaftValue> values, ToDoubleFunction<JournalEntry> perCorpse) {
		double total = 0;
		int shafts = 0;
		Map<String, double[]> types = new LinkedHashMap<>();
		for (JournalEntry entry : mined) {
			GemYield gems = entry.gems();
			ShaftValue value = gems == null ? null : values.apply(entry);
			if (value == null) continue;
			shafts++;
			double each = perCorpse(value.total(Part.MINED), entry.flawedShare(), perCorpse.applyAsDouble(entry));
			for (Map.Entry<String, CorpseCount> e : CorpseCounts.of(entry).entrySet()) {
				int looted = e.getValue().looted();
				if (looted == 0) continue;
				double[] t = types.computeIfAbsent(e.getKey(), k -> new double[2]);
				t[0] += looted;
				t[1] += each * looted;
				total += each * looted;
			}
		}
		Map<String, Type> out = new LinkedHashMap<>();
		types.forEach((type, t) -> out.put(type, new Type((int) t[0], t[1])));
		return new PristineCoins(total, shafts, out);
	}

	// 1 pristine = +1% rough to flawed (80 rough), so gems ∝ 1 + 79 x share
	// share as mined has the corpses in it already: g x 79 x k / (1 + 79 x p)
	static double perCorpse(double gemCoins, double share, double perCorpse) {
		double step = GemYield.RECIPE - 1;
		return gemCoins * step * (perCorpse / 100) / (1 + step * share);
	}

	// biggest first
	public List<Map.Entry<String, Type>> byCoins() {
		return types.entrySet().stream().sorted((a, b) -> Double.compare(b.getValue().coins(), a.getValue().coins())).toList();
	}
}
