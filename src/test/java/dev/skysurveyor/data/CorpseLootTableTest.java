package dev.skysurveyor.data;

import java.util.List;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

// corpse_loot.txt against research/16
class CorpseLootTableTest {
	private static final CorpseLootTable.Table TABLE = CorpseLootTable.defaults().of("Umber");

	@Test
	void umberAndTungstenShareTheWikiTable() {
		assertSame(TABLE, CorpseLootTable.defaults().of("Tungsten"));
		assertNull(CorpseLootTable.defaults().of("Glacite"));
		// what the pages own chances use (research/16 s2)
		assertEquals(6_640, TABLE.totalWeight());
		assertEquals(38, TABLE.rows().size());
		assertEquals(5.5, TABLE.averageRolls());
	}

	@Test
	void worthIsRollsTimesTheAverageRoll() {
		// 1 coin each: weight x amount = 37,090, 5.586 a roll
		CorpseLootTable.Value value = CorpseLootTable.value(TABLE, row -> 1.0, 0.302);
		assertEquals(37_090.0 / 6_640, value.perRoll(), 1e-9);
		assertEquals(5.802, value.rolls(), 1e-9);
		assertEquals(37_090.0 / 6_640 * 5.802, value.worth(), 1e-9);
	}

	@Test
	void lapisAndVanguardAddUpLikeTheWiki() {
		// research/16 s3 + s4, chestplate w/o weight left out
		CorpseLootTable.Table lapis = CorpseLootTable.defaults().of("Lapis");
		assertEquals(16_750, lapis.totalWeight());
		assertEquals(48, lapis.rows().size());
		assertEquals(4.5, lapis.averageRolls());
		CorpseLootTable.Table vanguard = CorpseLootTable.defaults().of("Vanguard");
		assertEquals(3_515, vanguard.totalWeight());
		assertEquals(40, vanguard.rows().size());
		assertEquals(6.5, vanguard.averageRolls());
	}

	@Test
	void rareRowsPerTable() {
		// design 0.32 decided 11
		assertEquals(List.of("Caged Wisp", "Frozen Scute", "Skeleton Key", "Tungsten Plate", "Umber Plate", "Mithril Plate", "Tungsten Key",
				"Umber Key", "Dwarven O's Metallic Minis", "Glacite Amalgamation", "Refined Tungsten", "Refined Umber"), names(TABLE.rareRows()));
		assertEquals(List.of("Bejeweled Handle x4", "Glacite Amalgamation", "Refined Tungsten", "Refined Umber", "Tungsten Key", "Umber Key",
				"Bejeweled Handle x2"), names(CorpseLootTable.defaults().of("Lapis").rareRows()));
		assertEquals(List.of("Dead Man's Chestplate", "Shattered Locket", "Caged Wisp", "Frozen Scute", "Skeleton Key"),
				names(CorpseLootTable.defaults().of("Vanguard").rareRows()));
	}

	@Test
	void rareDropByIdAndCount() {
		CorpseLootTable.Table lapis = CorpseLootTable.defaults().of("Lapis");
		assertTrue(lapis.rareDrop("UMBER_KEY", 1));
		assertFalse(lapis.rareDrop("BEJEWELED_HANDLE", 1));
		assertTrue(lapis.rareDrop("BEJEWELED_HANDLE", 2));
		assertFalse(lapis.rareDrop("GOBLIN_EGG", 4));
		// vanguard keys are common there, x4 too
		CorpseLootTable.Table vanguard = CorpseLootTable.defaults().of("Vanguard");
		assertFalse(vanguard.rareDrop("TUNGSTEN_KEY", 4));
		assertTrue(vanguard.rareDrop("SKELETON_KEY", 1));
		assertTrue(vanguard.rareDrop("DEAD_MANS_CHESTPLATE", 1));
		assertFalse(TABLE.rareDrop("DEAD_MANS_CHESTPLATE", 1));
		assertTrue(TABLE.rareDrop("SKELETON_KEY", 1));
	}

	private static List<String> names(List<CorpseLootTable.Row> rows) {
		return rows.stream().map(r -> r.name() + (r.amount() > 1 ? " x" + r.amount() : "")).toList();
	}

	@Test
	void unpricedRowsCountAsNothingAndAreNamed() {
		CorpseLootTable.Value value = CorpseLootTable.value(TABLE, row -> row.id().equals("CAGED_WISP") ? null : 0.0, 0);
		assertEquals(0, value.worth());
		assertEquals(List.of("Caged Wisp"), value.unpriced());
	}
}
