package dev.skysurveyor.screen;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.mining.MiningStats;
import dev.skysurveyor.screen.TableColumns.Column;
import dev.skysurveyor.settings.JournalLayout;

import static dev.skysurveyor.journal.EntryBuilder.entry;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

// made up widths, shaft columns 10 + gap each
class TableColumnsTest {
	private static final int GAP = 6;
	private static final List<String> DEFAULTS = JournalLayout.SHAFTS;
	// the default columns, all on the left
	private static final List<Column> EVEN = TableColumns.picked(TableColumns.SHAFTS, DEFAULTS, DEFAULTS).stream()
			.filter(c -> !TableColumns.free(c)).map(c -> c.withWidth(10)).toList();

	private static List<Column> fit(List<Column> columns, int available) {
		return TableColumns.fitAll(columns, DEFAULTS, available, GAP).columns();
	}

	private static List<Column> even(String... keys) {
		return TableColumns.picked(TableColumns.SHAFTS, List.of(keys), DEFAULTS).stream().map(c -> TableColumns.free(c) ? c : c.withWidth(10))
				.toList();
	}

	private static List<String> keys(List<Column> columns) {
		return columns.stream().map(Column::key).toList();
	}

	// the free room takes none
	private static int needed(List<Column> columns) {
		List<Column> real = columns.stream().filter(c -> !TableColumns.free(c)).toList();
		return real.stream().mapToInt(Column::width).sum() + GAP * (real.size() - 1);
	}

	// columns w/o the free room
	private static List<String> real(List<Column> columns) {
		return keys(columns).stream().filter(key -> !key.equals("right")).toList();
	}

	@Test
	void allFit() {
		assertEquals(keys(EVEN), keys(fit(EVEN, needed(EVEN))));
	}

	@Test
	void dropsInNicksOrder() {
		List<String> dropped = new ArrayList<>();
		// powder before entered + inside since 0.28.0-alpha.36
		List<String> expected = List.of("eff", "number", "powder", "time", "inside", "spawn");
		for (int step = 1; step <= expected.size(); step++) {
			List<String> shown = keys(fit(EVEN, needed(EVEN) - step * (10 + GAP)));
			dropped.clear();
			for (String key : keys(EVEN)) if (!shown.contains(key)) dropped.add(key);
			// each step drops exactly the next one
			assertEquals(Set.copyOf(expected.subList(0, step)), Set.copyOf(dropped));
		}
	}

	@Test
	void shaftCorpsesMinedCoinsNeverDrop() {
		assertEquals(List.of("shaft", "corpses", "mined", "coins"), keys(fit(EVEN, 0)));
	}

	@Test
	void corpsesGetsNoSpareRoom() {
		List<Column> columns = List.of(new Column("shaft", "Shaft", 40, false, 0), new Column("corpses", "Corpses", 90, false, 0).asTight(),
				new Column("coins", "Coins", 20, true, 0));
		// 30 spare over the 60 wide stretchy ones: 2/3 to shaft, 1/3 to coins
		List<Column> fitted = fit(columns, 40 + 90 + 20 + 2 * GAP + 30);
		assertEquals(List.of(20, 0, 10), fitted.stream().map(Column::extra).toList());
	}

	@Test
	void spareCappedAtDoubleWidth() {
		List<Column> columns = List.of(new Column("shaft", "Shaft", 40, false, 0), new Column("corpses", "Corpses", 90, false, 0).asTight());
		List<Column> fitted = fit(columns, 1000);
		assertEquals(List.of(40, 0), fitted.stream().map(Column::extra).toList());
	}

	// journal-edit-design.md: added ones first, rightmost first, then nicks order
	@Test
	void addedColumnsDropFirstFromTheRight() {
		List<Column> picked = even("number", "exit", "shaft", "pristine", "eff", "coins", "blocks");
		assertEquals(List.of("number", "exit", "shaft", "pristine", "eff", "coins"), keys(fit(picked, needed(picked) - 1)));
		assertEquals(List.of("number", "exit", "shaft", "eff", "coins"), keys(fit(picked, needed(picked) - 2 * (10 + GAP))));
		assertEquals(List.of("number", "shaft", "eff", "coins"), keys(fit(picked, needed(picked) - 3 * (10 + GAP))));
		// only now a default one
		assertEquals(List.of("number", "shaft", "coins"), keys(fit(picked, needed(picked) - 4 * (10 + GAP))));
	}

	// hidden and put back = still a default column
	@Test
	void defaultColumnsKeepTheirDropOrderAnywhere() {
		List<Column> picked = even("coins", "spawn", "shaft", "number");
		assertEquals(List.of("coins", "spawn", "shaft"), keys(fit(picked, needed(picked) - 1)));
	}

	@Test
	void fitSaysWhatDroppedAndHowFull() {
		List<Column> picked = even("shaft", "coins", "exit", "blocks");
		TableColumns.Fit all = TableColumns.fitAll(picked, DEFAULTS, needed(picked), GAP);
		assertEquals(List.of(), all.dropped());
		assertEquals(false, all.full());
		TableColumns.Fit tight = TableColumns.fitAll(picked, DEFAULTS, needed(picked) - 1, GAP);
		assertEquals(List.of("blocks"), tight.dropped());
		assertEquals(needed(picked), tight.need());
		assertEquals(true, tight.full());
	}

	@Test
	void pickedFollowsTheListAndSkipsWhatItDoesntKnow() {
		assertEquals(List.of("coins", "exit", "shaft"),
				keys(TableColumns.picked(TableColumns.SHAFTS, List.of("coins", "from_later", "exit", "coins", "shaft"), DEFAULTS)));
		assertEquals(DEFAULTS, keys(TableColumns.picked(TableColumns.SHAFTS, List.of("from_later"), DEFAULTS)));
	}

	// overview: mined + coins / shaft are added ones, so they go first
	@Test
	void overviewDropsItsAddedColumnsFirst() {
		List<String> ids = new ArrayList<>(JournalLayout.SESSIONS);
		ids.add("mined");
		ids.add("perShaft");
		List<Column> picked = TableColumns.picked(TableColumns.SESSIONS, ids, JournalLayout.SESSIONS).stream()
				.map(c -> c.width() == 0 && !TableColumns.free(c) ? c.withWidth(40) : c).toList();
		int need = needed(picked);
		TableColumns.Fit all = TableColumns.fitAll(picked, JournalLayout.SESSIONS, need, 6);
		assertEquals(List.of(), all.dropped());
		// what the panel takes off the table while its open
		TableColumns.Fit narrow = TableColumns.fitAll(picked, JournalLayout.SESSIONS, need - 60, 6);
		assertEquals(Set.of("perShaft", "mined"), Set.copyOf(narrow.dropped()));
		assertEquals(real(TableColumns.picked(TableColumns.SESSIONS, JournalLayout.SESSIONS, List.of())), real(narrow.columns()));
	}

	@Test
	void defaultsAreInTheCatalogue() {
		assertEquals(JournalLayout.SHAFTS, keys(TableColumns.picked(TableColumns.SHAFTS, JournalLayout.SHAFTS, List.of())));
		assertEquals(JournalLayout.SESSIONS, keys(TableColumns.picked(TableColumns.SESSIONS, JournalLayout.SESSIONS, List.of())));
		// panel.1s tables
		assertEquals(List.of("number", "shaft", "time", "spawn", "inside", "corpses", "powder", "mined", "eff", "right", "coins"),
				JournalLayout.SHAFTS);
	}

	@Test
	void effAndAddedColumnsLeaveWhenEmpty() {
		assertEquals(true, TableColumns.leavesWhenEmpty("eff", DEFAULTS));
		assertEquals(true, TableColumns.leavesWhenEmpty("campfire", DEFAULTS));
		assertEquals(true, TableColumns.leavesWhenEmpty("blocks", DEFAULTS));
		assertEquals(false, TableColumns.leavesWhenEmpty("mined", DEFAULTS));
		assertEquals(false, TableColumns.leavesWhenEmpty("powder", DEFAULTS));
	}

	// boost 250 of 1000 blocks
	@Test
	void addedCells() {
		JournalEntry full = entry().shaftId("JADE_1").exit("DEATH").mayhemBuffs(List.of("Pickaxe Ability cooldown")).coldAtExit(100)
				.pristineProcs(1234).scrapFound(2)
				.mining(new MiningStats(650_000, 0, 1000, 0, "lime_stained_glass", 13.0, null, 0, 0, 13.0, 250)).build();
		assertEquals(List.of("§bFroze", "§eCooldown", "§b100", "§d1,234", "§f2", "§f1,000", "§f25%"),
				List.of(TableColumns.exit(full), TableColumns.mayhem(full), TableColumns.cold(full), TableColumns.pristine(full),
						TableColumns.scrap(full), TableColumns.blocks(full), TableColumns.boost(full)));
		JournalEntry bare = entry().shaftId("JADE_1").exit("BYE").mayhemBuffs(List.of()).build();
		assertEquals(List.of("§7Left", "§8-", "§8-", "§8-", "§8-", "§8-", "§8-"),
				List.of(TableColumns.exit(bare), TableColumns.mayhem(bare), TableColumns.cold(bare), TableColumns.pristine(bare),
						TableColumns.scrap(bare), TableColumns.blocks(bare), TableColumns.boost(bare)));
		// a buff w/o a short name shows whole
		assertEquals("§eSome new buff", TableColumns.mayhem(entry().mayhemBuffs(List.of("Some new buff")).build()));
		assertEquals("§7Warped", TableColumns.exit(entry().exit("WARP").build()));
		assertEquals("§8?", TableColumns.exit(entry().exit("LATER_REASON").build()));
	}

	@Test
	void addedColumnsSortNoneLast() {
		List<JournalEntry> shafts = List.of(entry().exit("BYE").pristineProcs(5).build(), entry().exit("DEATH").pristineProcs(0).build(),
				entry().exit("BYE").pristineProcs(9).build());
		List<Double> coins = Arrays.asList(1.0, 1.0, 1.0);
		assertArrayEquals(new int[] {2, 0, 1}, TableColumns.shaftOrder(shafts, coins, "pristine", false, 1));
		assertArrayEquals(new int[] {0, 2, 1}, TableColumns.shaftOrder(shafts, coins, "pristine", true, 1));
		// Froze before Left
		assertArrayEquals(new int[] {1, 0, 2}, TableColumns.shaftOrder(shafts, coins, "exit", false, 1));
	}

	@Test
	void measuredNeverBelowFixed() {
		// vanilla font fits: width stays
		assertEquals(44, TableColumns.atLeast(44, 30));
		assertEquals(44, TableColumns.atLeast(44, 43));
		// wider font or "Nov 15 2025": grows, +1 slack
		assertEquals(45, TableColumns.atLeast(44, 44));
		assertEquals(61, TableColumns.atLeast(44, 60));
		// 0 = all measured
		assertEquals(31, TableColumns.atLeast(0, 30));
	}

	@Test
	void measureKeepsTheRest() {
		Column corpses = new Column("corpses", "Corpses", 40, false, 3).asTight();
		Column grown = TableColumns.measure(corpses, 50);
		assertEquals(51, grown.width());
		assertEquals(List.of("corpses", "Corpses", false, 3, true), List.of(grown.key(), grown.title(), grown.right(), grown.dropOrder(), grown.tight()));
		assertEquals(40, TableColumns.measure(corpses, 20).width());
	}

	@Test
	void sortOnlyWhileItsColumnShows() {
		List<Column> small = fit(EVEN, 0);
		assertEquals("coins", TableColumns.shownSort("coins", small));
		assertNull(TableColumns.shownSort("inside", small));
		assertEquals("inside", TableColumns.shownSort("inside", EVEN));
		assertNull(TableColumns.shownSort(null, EVEN));
	}

	@Test
	void overviewDropsLapisStartLengthRateFirst() {
		// widths made up
		// the default ten, the catalogue has added ones too
		List<Column> even = TableColumns.picked(TableColumns.SESSIONS, JournalLayout.SESSIONS, JournalLayout.SESSIONS).stream()
				.map(c -> TableColumns.free(c) ? c : c.withWidth(10)).toList();
		List<String> dropped = new ArrayList<>(real(even));
		dropped.removeAll(keys(TableColumns.fitAll(even, JournalLayout.SESSIONS, needed(even) - 4 * (10 + GAP), GAP).columns()));
		assertEquals(Set.of("lapis", "start", "length", "rate"), Set.copyOf(dropped));
		assertEquals(List.of("date", "shafts", "spawn", "powder", "coins"), keys(TableColumns.fitAll(even, JournalLayout.SESSIONS, 0, GAP).columns()));
	}

	// made up shafts: spawn 30s, none, 10s, 30s. coins 5, null, 9, 5
	private static final List<JournalEntry> SHAFTS = List.of(
			entry().shaftId("TOPAZ_1").searchMillis(30_000L).build(), entry().shaftId("AMBER_1").build(),
			entry().shaftId("JADE_1").searchMillis(10_000L).build(), entry().shaftId("AMBER_2").searchMillis(30_000L).build());
	private static final List<Double> COINS = Arrays.asList(5.0, null, 9.0, 5.0);

	private static int[] order(String key, boolean flipped) {
		return TableColumns.shaftOrder(SHAFTS, COINS, key, flipped, 1);
	}

	@Test
	void noSortIsPlayedOrder() {
		assertArrayEquals(new int[] {0, 1, 2, 3}, order(null, false));
	}

	@Test
	void spawnFastestFirstThenFlipped() {
		// ties in played order, no spawn last both ways
		assertArrayEquals(new int[] {2, 0, 3, 1}, order("spawn", false));
		assertArrayEquals(new int[] {0, 3, 2, 1}, order("spawn", true));
	}

	// FAIR_1 is Vanguard, so after Jade
	@Test
	void shaftByShownName() {
		List<JournalEntry> shafts = List.of(entry().shaftId("JASP_C").build(), entry().shaftId("FAIR_1").build(), entry().shaftId(null).build(),
				entry().shaftId("JADE_1").build(), entry().shaftId("JASP_1").build());
		List<Double> coins = Arrays.asList(null, null, null, null, null);
		assertArrayEquals(new int[] {3, 4, 0, 1, 2}, TableColumns.shaftOrder(shafts, coins, "shaft", false, 1));
		assertArrayEquals(new int[] {1, 0, 4, 3, 2}, TableColumns.shaftOrder(shafts, coins, "shaft", true, 1));
	}

	@Test
	void coinsBiggestFirst() {
		assertArrayEquals(new int[] {2, 0, 3, 1}, order("coins", false));
		assertArrayEquals(new int[] {0, 3, 2, 1}, order("coins", true));
	}

	// 1,000 blocks at 13 ticks = 650 s nonstop. 99 blocks shows nothing, old entry has none
	private static MiningStats mined(int blocks, long millis) {
		return new MiningStats(millis, 0, blocks, 0, "magenta_stained_glass", 13.0, null, 0, 0);
	}

	private static final List<JournalEntry> MINED = List.of(
			entry().shaftId("JASP_1").mining(mined(1000, 1_300_000)).build(), entry().shaftId("TOPA_1").build(),
			entry().shaftId("JASP_C").mining(mined(1000, 650_000)).build(), entry().shaftId("RUBY_1").mining(mined(99, 60_000)).build());

	@Test
	void efficiencyCells() {
		assertEquals(List.of("§f50%", "§8-", "§f100%", "§8-"), MINED.stream().map(TableColumns::efficiency).toList());
	}

	@Test
	void efficiencyBestFirstNoneLast() {
		List<Double> coins = Arrays.asList(1.0, 1.0, 1.0, 1.0);
		assertArrayEquals(new int[] {2, 0, 1, 3}, TableColumns.shaftOrder(MINED, coins, "eff", false, 1));
		assertArrayEquals(new int[] {0, 2, 1, 3}, TableColumns.shaftOrder(MINED, coins, "eff", true, 1));
	}

	@Test
	void shaftNamesAToZ() {
		assertArrayEquals(new int[] {1, 3, 2, 0}, order("shaft", false));
	}

	@Test
	void campfiresPlacedOrUsed() {
		assertEquals(0, TableColumns.campfires(entry().build()));
		assertEquals(2, TableColumns.campfires(entry().campfiresAt(List.of(1L, 2L)).campfireColds(List.of(-50)).build()));
		assertEquals(3, TableColumns.campfires(entry().campfiresAt(List.of(1L)).campfireColds(Arrays.asList(-50, null, -70)).build()));
	}

	// 0.30 sides, journal 0.30 design section 1
	@Test
	void pickedPutsTheFreeRoomAtTheMarker() {
		assertEquals(List.of("shaft", "right", "coins"), keys(TableColumns.picked(TableColumns.SHAFTS, List.of("shaft", "right", "coins"), DEFAULTS)));
		// saved before 0.30: all left, no free room
		assertEquals(List.of("shaft", "coins"), keys(TableColumns.picked(TableColumns.SHAFTS, List.of("shaft", "coins"), DEFAULTS)));
		assertEquals(List.of("shaft", "right", "coins"), keys(TableColumns.picked(TableColumns.SHAFTS, List.of("shaft", "later", "right", "coins"), DEFAULTS)));
	}

	@Test
	void nothingOnTheRightIsTodaysLook() {
		List<Column> columns = List.of(new Column("shaft", "Shaft", 40, false, 0), new Column("coins", "Coins", 20, true, 0));
		List<Column> marked = List.of(columns.get(0), columns.get(1), TableColumns.FREE);
		assertEquals(fit(columns, 1000), fit(marked, 1000));
		assertEquals(fit(columns, 75), fit(marked, 75));
	}

	@Test
	void sidesSpreadAQuarterAndLeaveTheRestFree() {
		List<Column> columns = List.of(new Column("shaft", "Shaft", 40, false, 0), TableColumns.FREE, new Column("coins", "Coins", 20, true, 0));
		List<Column> fitted = fit(columns, 1000);
		assertEquals(List.of("shaft", "right", "coins"), keys(fitted));
		assertEquals(List.of(10, 0, 5), fitted.stream().map(Column::extra).toList());
		// everything adds up to the table: 40 + 10 + gap + free + gap + 20 + 5
		assertEquals(1000 - 40 - 10 - 20 - 5 - 2 * GAP, fitted.get(1).width());
	}

	@Test
	void freeRoomGoesFirst() {
		List<Column> columns = List.of(new Column("shaft", "Shaft", 40, false, 0), TableColumns.FREE, new Column("coins", "Coins", 20, true, 0));
		// 6 spare: all spread, no free room, sides touch
		assertEquals(List.of("shaft", "coins"), keys(fit(columns, 40 + 20 + GAP + 6)));
		// exactly what they need: no spread, no free room
		List<Column> tight = fit(columns, 40 + 20 + GAP);
		assertEquals(List.of(0, 0), tight.stream().map(Column::extra).toList());
		// spread maxed (10 + 5), one gap more = a free room of 0
		assertEquals(List.of("shaft", "right", "coins"), keys(fit(columns, 40 + 20 + GAP + 15 + GAP)));
	}

	@Test
	void tooNarrowDropsInNicksOrderOnBothSides() {
		List<Column> sided = even("number", "shaft", "time", "spawn", "inside", "corpses", "powder", "mined", "right", "eff", "coins");
		List<String> shown = real(TableColumns.fitAll(sided, DEFAULTS, needed(sided) - 2 * (10 + GAP), GAP).columns());
		assertEquals(List.of("shaft", "time", "spawn", "inside", "corpses", "powder", "mined", "coins"), shown);
		assertEquals(List.of("shaft", "corpses", "mined", "coins"), keys(fit(sided, 0)));
	}

	@Test
	void editingShowsTheFreeRoomWithNothingRight() {
		List<Column> columns = List.of(new Column("shaft", "Shaft", 40, false, 0), new Column("coins", "Coins", 20, true, 0), TableColumns.FREE);
		List<Column> fitted = TableColumns.fitAll(columns, DEFAULTS, 1000, GAP, true).columns();
		assertEquals(List.of("shaft", "coins", "right"), keys(fitted));
		assertEquals(List.of(10, 5, 1000 - 40 - 10 - 20 - 5 - 2 * GAP), fitted.stream().map(c -> TableColumns.free(c) ? c.width() : c.extra()).toList());
	}
}
