package dev.skysurveyor.money;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.journal.EntryBuilder;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.journal.JournalStats.Drops;
import dev.skysurveyor.journal.JournalStats.ItemDrop;
import dev.skysurveyor.money.ShaftValue.CorpseValue;
import dev.skysurveyor.money.ShaftValue.Line;
import dev.skysurveyor.money.ShaftValue.Part;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

// made up coins
class CoinBreakdownTest {
	private static JournalEntry entry(long entered) {
		return EntryBuilder.entry().enteredAt(entered).build();
	}

	private static MoneyStats stats() {
		List<Line> loot = List.of(new Line(Part.CORPSES, "Bejeweled Handle", 1, 600_000.0),
				new Line(Part.CORPSES, "Goblin Egg", 4, null), new Line(Part.CORPSES, "Enchanted Umber", 2, 2_000.0));
		ShaftValue value = new ShaftValue(List.of(new Line(Part.MINED, "Fine Jade Gemstone", 100.5, 3_000_000.0),
				new Line(Part.OTHER, "Coal", 640, 1_000.0), new Line(Part.OTHER, "Mithril", 10, 2_000.0),
				new Line(Part.OTHER, "Glacite", 50, 500.0), new Line(Part.CORPSES, "Bejeweled Handle", 1, 600_000.0),
				new Line(Part.CORPSES, "Goblin Egg", 4, null), new Line(Part.CORPSES, "Enchanted Umber", 2, 2_000.0),
				new Line(Part.KEYS, "Umber Key", 1, -400_000.0)),
				List.of(new CorpseValue("Umber", 602_000, -400_000, 1, loot)));
		List<JournalEntry> entries = List.of(entry(0), entry(120_000));
		return MoneyStats.of(entries, e -> value, false);
	}

	@Test
	void itemsSummedOverShafts() {
		MoneyStats stats = stats();
		assertEquals(201, stats.items().get(Part.MINED).get("Fine Jade Gemstone").count(), 1e-9);
		assertEquals(null, stats.items().get(Part.CORPSES).get("Goblin Egg").coins());
		MoneyStats.CorpseCoins umber = stats.corpses().get("Umber");
		assertEquals(2, umber.items().get("Bejeweled Handle").count(), 1e-9);
		assertEquals(1_200_000, umber.items().get("Bejeweled Handle").coins(), 1e-6);
	}

	@Test
	void detailedSharesAndCosts() {
		List<String> lines = CoinBreakdown.detailed(stats(), null, 0, false, null, 1000);
		// income 3M + 3.5k + 602k per shaft
		assertTrue(lines.contains("§fMined gems §6+6.0M §883%"), lines.toString());
		assertTrue(lines.contains("  §7§9Fine Jade Gemstone §8x201.0 §6+6.0M"), lines.toString());
		assertTrue(lines.contains("§fOther drops §6+7.0k §8<1%"), lines.toString());
		assertTrue(lines.contains("  §72 Umber corpses §6+1.2M"), lines.toString());
		assertTrue(lines.contains("§fKeys §c-800.0k"), "no share on costs");
		assertTrue(lines.contains("§7Spent §c-800.0k"));
		assertTrue(lines.contains("§c1 item without a price"));
		assertEquals(CoinBreakdown.SHIFT_HINT, lines.getLast());
		assertEquals("", lines.get(lines.size() - 2), "gap before the hint");
		assertTrue(lines.stream().noneMatch(l -> l.contains("tax")), "no tax line w/o tax");
		assertTrue(CoinBreakdown.detailed(stats(), null, 0, false, 70_000.0, 1000).contains("§7Bazaar tax taken off: 70.0k"));
	}

	@Test
	void coinsPerHour() {
		// 6h 17m
		long time = (6 * 60 + 17) * 60_000L;
		String line = "§7Coins / h §6+59.6M §8(6h 17m)";
		assertTrue(CoinBreakdown.detailed(stats(), 59_600_000.0, time, false, null, 1000).contains(line));
		assertTrue(CoinBreakdown.basic(stats(), 59_600_000.0, time).contains(line));
	}

	@Test
	void itemsCutToFit() {
		MoneyStats stats = stats();
		List<String> all = CoinBreakdown.detailed(stats, null, 0, false, null, 1000);
		assertTrue(all.contains("  §7§fCoal §8x1,280 §6+2.0k"), "3 other drops all shown");
		List<String> cut = CoinBreakdown.detailed(stats, null, 0, false, null, CoinBreakdown.height(all) - 1);
		assertTrue(CoinBreakdown.height(cut) < CoinBreakdown.height(all));
		assertTrue(cut.stream().anyMatch(l -> l.startsWith("  §8") && l.contains(" more ")), cut.toString());
	}

	// 2 umber corpses w/ loot seen, 3 looted
	private static Drops drops() {
		Map<String, ItemDrop> items = new LinkedHashMap<>();
		items.put("Bejeweled Handle", new ItemDrop(2, 2));
		items.put("Goblin Egg", new ItemDrop(2, 8));
		items.put("Enchanted Umber", new ItemDrop(1, 4));
		return new Drops(2, items);
	}

	@Test
	void corpseKeepsTotal() {
		MoneyStats stats = stats();
		List<String> lines = CoinBreakdown.corpse("Umber", 3, stats.corpses().get("Umber"), drops(), 1000, false);
		assertTrue(lines.contains("§7Total §6+404.0k §8(2 of 3 with loot seen)"), lines.toString());
		assertTrue(lines.contains("§7Avg §6+202.0k §7each"));
		assertTrue(lines.contains("  §7Key §c-400.0k §7each"));
		int loot = lines.indexOf("§fLoot §8drop chance (2 corpses seen)");
		assertTrue(loot > 0, lines.toString());
		assertEquals("§7§b100% §fBejeweled Handle §8x2 §6+1.2M", lines.get(loot + 1), "biggest first");
		assertEquals("§7§b50% §fEnchanted Umber §8x4 §6+4.0k", lines.get(loot + 2));
		assertEquals("§7§b100% §fGoblin Egg §8x8 §8no price", lines.get(loot + 3), "no price last");
		List<String> tiny = CoinBreakdown.corpse("Umber", 3, stats.corpses().get("Umber"), drops(), 60, false);
		assertTrue(tiny.stream().noneMatch(l -> l.startsWith("§fLoot")));
	}

	@Test
	void dropsWithoutPrices() {
		List<String> lines = CoinBreakdown.corpse("Umber", 2, null, drops(), 1000, false);
		assertTrue(lines.contains("§8No prices yet"));
		assertTrue(lines.contains("§fLoot §8drop chance"));
		// most common first when nothing has a price
		assertEquals("§7§b100% §fBejeweled Handle §8x2", lines.get(lines.indexOf("§fLoot §8drop chance") + 1));
		assertEquals("§7§b50% §fEnchanted Umber §8x4", lines.getLast());
	}

	@Test
	void chances() {
		assertEquals("0.6%", CoinBreakdown.chance(1 / 172.0));
		assertEquals("7.0%", CoinBreakdown.chance(0.07));
		assertEquals("14%", CoinBreakdown.chance(1 / 7.0));
		assertEquals("100%", CoinBreakdown.chance(1));
	}

	@Test
	void shaftTypePerShaft() {
		MoneyStats.TypeCoins jade = stats().types().get("JADE");
		assertEquals(2, jade.shafts());
		// 3M + 3.5k + 602k - 400k per shaft
		assertEquals(3_205_500, jade.each(), 1e-6);
		List<String> lines = CoinBreakdown.shaftType("Jade", jade, 0.25, v -> "Type " + v);
		assertEquals(List.of("§fJade mined shafts", "", "§7Avg §6+3.2M §7per mined shaft §8(2 shafts)", "§7Best §6+3.2M", "§7Total §6+6.4M",
				"§7Share of all mined shaft coins §f25% §8(the bar)", "", "§fPer shaft §8(avg)", "§7Mined gems §6+3.0M",
				"§7Other drops §6+3.5k", "§7Corpse loot §6+602.0k", "§7Keys §c-400.0k"), lines);
		assertTrue(CoinBreakdown.shaftType("Jade", jade, 0.0, v -> v).contains("§7Share of all mined shaft coins §f0% §8(the bar)"),
				"a type that lost coins");
	}
}
