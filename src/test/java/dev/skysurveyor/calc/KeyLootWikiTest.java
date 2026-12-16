package dev.skysurveyor.calc;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.data.CorpseLootTable;
import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.money.ItemIds;
import dev.skysurveyor.money.ItemPrice;
import dev.skysurveyor.money.PriceRules;
import dev.skysurveyor.settings.MoneySettings;

import static org.junit.jupiter.api.Assertions.assertEquals;

class KeyLootWikiTest {
	// scrap common, wisp + skeleton key rare. report 3DVS prices (12-15)
	private static final Map<String, ItemPrice> PRICES = Map.of("SUSPICIOUS_SCRAP", new ItemPrice(146_312.1, 158_628.6, null),
			"CAGED_WISP", new ItemPrice(null, null, 60_000_000.0), "SKELETON_KEY", new ItemPrice(42_747_834.4, 44_201_836.6, null));
	private static final PriceRules RULES = new PriceRules(PRICES::get, MoneySettings.DEFAULTS, ItemIds.bundled(Map.of()), TextPatterns.defaults());
	private static final CorpseLootTable.Table TABLE = CorpseLootTable.defaults().of("Umber");

	private static double only(String... ids) {
		return CorpseLootTable.value(TABLE, row -> List.of(ids).contains(row.id()) ? RULES.sell(row.id()) : 0.0, 0).worth();
	}

	@Test
	void averageKeepsRareRows() {
		assertEquals(only("SUSPICIOUS_SCRAP", "CAGED_WISP", "SKELETON_KEY"), LiveGuide.wiki(RULES, 0, false), 1);
	}

	@Test
	void commonLeavesRareRowsOut() {
		assertEquals(only("SUSPICIOUS_SCRAP"), LiveGuide.wiki(RULES, 0, true), 1);
	}
}
