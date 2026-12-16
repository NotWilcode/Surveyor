package dev.skysurveyor.money;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.OldSaves;
import dev.skysurveyor.calc.Learner;
import dev.skysurveyor.journal.CorpseCounts;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.journal.JournalFile;
import dev.skysurveyor.money.ShaftValue.Part;
import dev.skysurveyor.settings.MoneySettings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PristineCoinsTest {
	// research/10 s3: +1 pristine is +6.0% at a base share of 15.3%, +5.4% at 17.3%
	@Test
	void oneCorpseMatchesResearch10() {
		assertEquals(0.060, onTopOfBase(0.153), 0.0005);
		assertEquals(0.054, onTopOfBase(0.173), 0.0005);
	}

	// share as mined = base + 1 corpse
	private static double onTopOfBase(double base) {
		double added = PristineCoins.perCorpse(1, base + 0.01, 1);
		return added / (1 - added);
	}

	@Test
	void nicksJournalSplitsPerType() throws Exception {
		Path dir = OldSaves.newest("journal.jsonl");
		List<JournalEntry> entries = new JournalFile(dir.resolve("journal.jsonl"), Runnable::run).load().join();
		List<JournalEntry> mined = entries.stream().filter(Learner::mined).toList();
		// saved prices only, so no fetch moves it
		Valuation valuer = new Valuation(id -> null, MoneySettings.DEFAULTS, ItemIds.bundled(Map.of()));
		SessionMoney money = new SessionMoney(valuer, Excluded.NONE);
		PristineCoins pristine = money.pristine(mined, e -> 1);

		assertEquals(mined.size(), pristine.shafts());
		double types = pristine.types().values().stream().mapToDouble(PristineCoins.Type::coins).sum();
		assertEquals(pristine.coins(), types, 1e-6);
		int corpses = mined.stream().mapToInt(e -> CorpseCounts.looted(CorpseCounts.of(e))).sum();
		assertEquals(corpses, pristine.types().values().stream().mapToInt(PristineCoins.Type::corpses).sum());
		double gems = money.breakdown(mined, List.of()).parts().getOrDefault(Part.MINED, 0.0);
		assertTrue(pristine.coins() > 0 && pristine.coins() < gems);

		// one shaft out = its share gone
		JournalEntry first = mined.stream().filter(e -> CorpseCounts.looted(CorpseCounts.of(e)) > 0).findFirst().orElseThrow();
		PristineCoins without = new SessionMoney(valuer, Excluded.of(Set.of(first.enteredAt()))).pristine(mined, e -> 1);
		double itsOwn = PristineCoins.perCorpse(valuer.value(first).total(Part.MINED), first.flawedShare(), 1)
				* CorpseCounts.looted(CorpseCounts.of(first));
		assertEquals(mined.size() - 1, without.shafts());
		assertEquals(pristine.coins() - itsOwn, without.coins(), 1e-3);
		// golem out half that shaft = half its share (golem-pristine slice 3)
		PristineCoins half = money.pristine(mined, e -> e == first ? 0.5 : 1);
		assertEquals(pristine.coins() - itsOwn / 2, half.coins(), 1e-3);
		System.out.printf("pristine %s: %d shafts, %d corpses, %.0f of %.0f mined gems (%.1f%%) %s%n", dir.getFileName(), pristine.shafts(),
				corpses, pristine.coins(), gems, 100 * pristine.coins() / gems, pristine.types());
	}
}
