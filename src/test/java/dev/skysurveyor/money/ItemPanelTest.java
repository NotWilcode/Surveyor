package dev.skysurveyor.money;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.OldSaves;
import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.journal.JournalFile;
import dev.skysurveyor.money.ItemRules.Rule;
import dev.skysurveyor.money.ShaftValue.Part;
import dev.skysurveyor.settings.MoneySettings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

// nicks real journal + its saved prices (old-saves 0.28.0-alpha.4, 234 shafts)
class ItemPanelTest {
	private static final Path NICK = OldSaves.ROOT.resolve("0.28.0-alpha.4/journal.jsonl");
	private static final ItemIds IDS = ItemIds.bundled(Map.of("Glossy Gemstone", "GLOSSY_GEMSTONE"));

	private static List<JournalEntry> nick() {
		return new JournalFile(NICK, Runnable::run).load().join();
	}

	private static MoneyStats money(List<JournalEntry> entries, MoneySettings settings) {
		Valuation valuation = new Valuation(id -> null, settings, IDS);
		return MoneyStats.of(entries, valuation::value, settings.isIronman());
	}

	private static List<ItemPanel.Row> rows(MoneyStats money, MoneySettings settings, List<String> order) {
		PriceRules keys = new PriceRules(id -> null, settings, IDS, TextPatterns.defaults());
		return ItemPanel.rows(money, keys::ruleKey, order);
	}

	private static ItemPanel.Row row(List<ItemPanel.Row> rows, Part part) {
		return rows.stream().filter(r -> r.part() == part).findFirst().orElseThrow();
	}

	@Test
	void freshInstallShowsOnlyTheParts() {
		List<ItemPanel.Row> rows = rows(null, MoneySettings.DEFAULTS, List.of());
		assertEquals(ItemPanel.PARTS, rows.stream().map(ItemPanel.Row::part).toList());
		assertTrue(rows.stream().allMatch(r -> r.items().isEmpty() && r.coins() == null));
		assertEquals("Glossy Gemstone", row(rows, Part.GLOSSY).icon());
		assertNull(row(rows, Part.MINED).icon(), "a part w/ items has a fold, no icon");
		assertFalse(row(rows, Part.SCRAP).folds());
	}

	// item coins add up to the parts, the parts to the shafts coins (costs aside)
	@Test
	void sameSumsAsTheJournal() {
		List<JournalEntry> entries = nick();
		MoneyStats money = money(entries, MoneySettings.DEFAULTS);
		List<ItemPanel.Row> rows = rows(money, MoneySettings.DEFAULTS, List.of());
		for (ItemPanel.Row row : rows) {
			double items = row.items().stream().mapToDouble(i -> i.coins() == null ? 0 : i.coins()).sum();
			assertEquals(money.parts().getOrDefault(row.part(), 0.0), row.coins() == null ? 0 : row.coins(), 1e-6, row.name());
			assertEquals(row.coins() == null ? 0 : row.coins(), items, 1e-6, row.name() + " items");
		}
		ItemPanel.Row mined = row(rows, Part.MINED);
		assertFalse(mined.items().isEmpty());
		assertTrue(mined.items().stream().allMatch(i -> i.key().startsWith("gem:")));
		// most coins first
		for (int i = 1; i < mined.items().size(); i++) assertTrue(mined.items().get(i - 1).coins() >= mined.items().get(i).coins());
		ItemPanel.Item first = mined.items().getFirst();
		assertEquals(first.name(), ItemPanel.name(first.key(), "x"));
		assertTrue(first.icon().endsWith(first.name() + " Gemstone"), first.icon());
	}

	// a switched off row stays where it was, coins 0
	@Test
	void offKeepsItsPlace() {
		List<JournalEntry> entries = nick();
		MoneyStats money = money(entries, MoneySettings.DEFAULTS);
		List<ItemPanel.Row> before = rows(money, MoneySettings.DEFAULTS, List.of());
		ItemPanel.Item top = row(before, Part.MINED).items().getFirst();
		MoneySettings off = MoneySettings.DEFAULTS.withItemRules(ItemRules.NONE.with(top.key(), new Rule(null, false)));
		List<ItemPanel.Row> after = rows(money(entries, off), off, ItemPanel.order(before));
		ItemPanel.Item still = row(after, Part.MINED).items().getFirst();
		assertEquals(top.key(), still.key());
		assertFalse(still.counted());
		assertEquals(0.0, still.coins());
		assertEquals(top.drops(), still.drops(), "drops still shown");
	}

	@Test
	void names() {
		assertEquals("Jade", ItemPanel.name("gem:jade", "Flawless Jade Gemstone"));
		assertEquals("Umber", ItemPanel.name("metal:umber", "Enchanted Umber"));
		assertEquals("Mined gems", ItemPanel.name("part:mined", null));
		assertEquals("Glacite Jewel", ItemPanel.name("GLACITE_JEWEL", "Glacite Jewel"));
	}
}
