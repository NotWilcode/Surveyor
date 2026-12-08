package dev.skysurveyor.money;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.journal.EntryBuilder;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.money.ShaftValue.CorpseValue;
import dev.skysurveyor.money.ShaftValue.Line;
import dev.skysurveyor.money.ShaftValue.Part;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

// made up coins
class MoneyStatsTest {
	private static JournalEntry entry(long session, long entered) {
		return EntryBuilder.entry().sessionId(session).enteredAt(entered).build();
	}

	private static ShaftValue worth(double net, CorpseValue... corpses) {
		return new ShaftValue(List.of(new Line(Part.MINED, "Flawless Jade Gemstone", 1, net)), List.of(corpses));
	}

	@Test
	void totalsBestsAndCorpses() {
		List<JournalEntry> entries = new ArrayList<>();
		Map<JournalEntry, ShaftValue> values = new HashMap<>();
		// session 1: 5 shafts, 2 min apart, 1 min each, 1M each
		for (int i = 0; i < 5; i++) {
			JournalEntry entry = entry(0, i * 120_000L);
			entries.add(entry);
			values.put(entry, worth(1_000_000, new CorpseValue("Umber", 500_000, -300_000, 0, List.of())));
		}
		// session 2: 1 rich shaft, too few for the rate record
		JournalEntry rich = entry(10_000_000, 10_000_000);
		entries.add(rich);
		values.put(rich, worth(9_000_000, new CorpseValue("Umber", 100_000, -300_000, 1, List.of()), new CorpseValue("Lapis", 50_000, 0, 0, List.of())));
		// no prices for this one
		entries.add(entry(10_000_000, 10_100_000));
		// left right away, worth nothing
		JournalEntry empty = entry(10_000_000, 10_200_000);
		entries.add(empty);
		values.put(empty, new ShaftValue(List.of(), List.of()));

		MoneyStats stats = MoneyStats.of(entries, values::get, false);
		assertEquals(14_000_000, stats.coins(), 1e-6);
		assertEquals(7, stats.valued(), "the one without prices is left out, the empty one counts");
		assertEquals(2_000_000, stats.perShaft(), 1e-6);
		assertEquals(Map.of(Part.MINED, 14_000_000.0), stats.parts(), "lines summed per part");

		MoneyStats.CorpseCoins umber = stats.corpses().get("Umber");
		assertEquals(6, umber.corpses());
		assertEquals(2_600_000, umber.loot(), 1e-6);
		assertEquals(-1_800_000, umber.keys(), 1e-6);
		assertEquals(800_000 / 6.0, umber.each(), 1e-6);
		assertEquals(1, umber.unpriced());
		assertEquals(50_000, stats.corpses().get("Lapis").each(), 1e-6);
	}

	@Test
	void noPricesAtAll() {
		List<JournalEntry> entries = List.of(entry(0, 0), entry(0, 120_000));
		MoneyStats stats = MoneyStats.of(entries, e -> null, false);
		assertNull(stats.coins());
		assertNull(stats.perShaft());
		assertEquals(3.0, MoneyStats.plus(null, 3.0));
		assertNull(MoneyStats.plus(null, null));
	}
}
