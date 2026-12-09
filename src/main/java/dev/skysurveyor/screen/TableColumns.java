package dev.skysurveyor.screen;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import dev.skysurveyor.data.ShaftNames;
import dev.skysurveyor.detection.Shaft;
import dev.skysurveyor.journal.CorpseCounts;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.journal.JournalStats;
import dev.skysurveyor.journal.JournalStats.CorpseCount;
import dev.skysurveyor.mining.Efficiency;
import dev.skysurveyor.util.Format;

final class TableColumns {
	// higher dropOrder hides first, 0 = never
	record Column(String key, String title, int width, boolean right, int dropOrder, boolean tight, int extra) {
		Column(String key, String title, int width, boolean right, int dropOrder) {
			this(key, title, width, right, dropOrder, false, 0);
		}

		int total() {
			return width + extra;
		}

		Column withWidth(int width) {
			return new Column(key, title, width, right, dropOrder, tight, 0);
		}

		Column asTight() {
			return new Column(key, title, width, right, dropOrder, true, extra);
		}
	}

	// width 0 = measured. every column there is, JournalLayout picks. keys saved, never rename
	static final List<Column> SHAFTS = List.of(
			new Column("number", "#", 14, false, 5), new Column("shaft", "Shaft", 44, false, 0),
			new Column("time", "Entered", 0, false, 3), new Column("spawn", "Spawn", 66, false, 1),
			new Column("inside", "Inside", 0, true, 2), new Column("corpses", "Corpses", 0, false, 0).asTight(),
			// 1,000 on most rows, goes before inside (nick 12-03)
			new Column("powder", "Powder", 44, true, 4), new Column("mined", "Mined", 40, true, 0),
			new Column("eff", "Eff.", 0, true, 6), new Column("coins", "Coins", 0, true, 0),
			// added ones, drop by place not dropOrder
			new Column("campfire", "Campfire", 0, false, 0), new Column("exit", "Exit", 0, false, 0),
			new Column("mayhem", "Mayhem", 0, false, 0), new Column("cold", "Cold", 0, true, 0),
			new Column("pristine", "Pristine", 0, true, 0), new Column("scrap", "Scrap", 0, true, 0),
			new Column("blocks", "Blocks", 0, true, 0), new Column("boost", "In boost", 0, true, 0));

	// by day: no start column
	static final List<Column> SESSIONS = List.of(
			new Column("date", "Date", 56, false, 0), new Column("start", "Start", 32, false, 5),
			new Column("length", "Length", 44, true, 4), new Column("shafts", "Shafts", 36, true, 0),
			new Column("spawn", "Avg spawn", 78, false, 0), new Column("rate", "Shafts / h", 0, true, 3),
			new Column("powder", "Powder", 58, true, 0), new Column("lapis", "Lapis", 36, true, 6),
			new Column("coins", "Coins", 0, true, 0), new Column("coinRate", "Coins / h", 0, true, 2),
			// added ones
			new Column("mined", "Mined", 0, true, 0), new Column("perShaft", "Coins / shaft", 0, true, 0));

	// the free room between the sides, from the "right" marker. width = what fitAll leaves
	static final Column FREE = new Column(LayoutEdit.RIGHT, "", 0, false, 0);

	// display choice, the buffs in nicks journal (12-08). others show in full
	private static final Map<String, String> MAYHEM = Map.of("Mining Fortune", "Fortune", "Suspicious Scrap chance", "Scrap",
			"Cold Resistance", "Cold Res.", "Pickaxe Ability cooldown", "Cooldown", "Mining Speed", "Speed");
	static final String NONE = "§8-";

	// need = every picked column, dropped = keys that got no room
	record Fit(List<Column> columns, List<String> dropped, int need, int available) {
		boolean full() {
			return need > available;
		}
	}

	private TableColumns() {
	}

	static List<String> keys(List<Column> columns) {
		return columns.stream().map(Column::key).toList();
	}

	// the layouts columns in its order, FREE where the marker is. ids we dont know skipped, none left = defaults
	static List<Column> picked(List<Column> catalogue, List<String> ids, List<String> defaults) {
		List<String> keys = LayoutEdit.withSide(keys(catalogue));
		// defaults come back unchecked
		return LayoutEdit.shown(ids, keys, defaults).stream().filter(keys::contains).distinct()
				.map(id -> id.equals(LayoutEdit.RIGHT) ? FREE : catalogue.get(keys.indexOf(id))).toList();
	}

	static boolean free(Column column) {
		return column.key().equals(LayoutEdit.RIGHT);
	}

	// eff always did, added ones too. all "-" = no room taken
	static boolean leavesWhenEmpty(String key, List<String> defaults) {
		return key.equals("eff") || !defaults.contains(key);
	}

	// added ones go first, rightmost first. then nicks drop order. FREE in columns = sides
	static Fit fitAll(List<Column> columns, List<String> defaults, int available, int gap) {
		return fitAll(columns, defaults, available, gap, false);
	}

	// editing: the free room shows w/ nothing on the right too, to drag into
	static Fit fitAll(List<Column> columns, List<String> defaults, int available, int gap, boolean editing) {
		int marker = keys(columns).indexOf(LayoutEdit.RIGHT);
		List<Column> left = marker < 0 ? columns : columns.subList(0, marker);
		List<Column> visible = new ArrayList<>(columns.stream().filter(c -> !free(c)).toList());
		int need = needed(visible, gap);
		List<String> dropped = new ArrayList<>();
		while (needed(visible, gap) > available) {
			Column drop = null;
			for (Column c : visible) {
				if (!defaults.contains(c.key())) drop = c;
			}
			if (drop == null) {
				drop = visible.stream().filter(c -> c.dropOrder() > 0).max(Comparator.comparingInt(Column::dropOrder)).orElse(null);
			}
			if (drop == null) break;
			visible.remove(drop);
			dropped.add(drop.key());
		}
		int leftCount = (int) visible.stream().filter(left::contains).count();
		boolean sided = marker >= 0 && (leftCount < visible.size() || editing);
		int spare = available - needed(visible, gap);
		int base = visible.stream().filter(c -> !c.tight()).mapToInt(Column::width).sum();
		if (!sided && (spare <= 0 || base <= 0)) return new Fit(visible, dropped, need, available);
		List<Column> spread = new ArrayList<>();
		int used = 0;
		for (Column c : visible) {
			// up to 2x, w/ sides up to 25% (display choice), the rest is free room
			int most = sided ? c.width() / 4 : c.width();
			int extra = c.tight() || spare <= 0 || base <= 0 ? 0 : Math.min(most, spare * c.width() / base);
			used += extra;
			spread.add(new Column(c.key(), c.title(), c.width(), c.right(), c.dropOrder(), c.tight(), extra));
		}
		// free room goes first: under a gap left = sides touch
		int free = spare - used - gap;
		if (sided && free >= 0) spread.add(leftCount, FREE.withWidth(free));
		return new Fit(spread, dropped, need, available);
	}

	static int needed(List<Column> columns, int gap) {
		return columns.stream().mapToInt(Column::width).sum() + gap * Math.max(0, columns.size() - 1);
	}

	// never below fixed, wider fonts grow it
	static int atLeast(int fixed, int widest) {
		return Math.max(fixed, widest + 1);
	}

	// width 0 = all measured
	static Column measure(Column column, int widest) {
		if (free(column)) return column;
		return column.withWidth(atLeast(column.width(), widest));
	}

	// hidden sort column = played order
	static String shownSort(String sort, List<Column> shown) {
		if (sort == null) return null;
		return shown.stream().anyMatch(c -> c.key().equals(sort)) ? sort : null;
	}

	// names a-z, spawn fastest, rest biggest first
	static boolean ascending(String key, boolean flipped) {
		boolean first = key.equals("shaft") || key.equals("spawn") || key.equals("exit") || key.equals("mayhem");
		return first != flipped;
	}

	// nulls last both ways, ties in played order
	static int[] shaftOrder(List<JournalEntry> shafts, List<Double> coins, String key, boolean flipped, int metalTier) {
		List<Integer> order = new ArrayList<>();
		for (int i = 0; i < shafts.size(); i++) order.add(i);
		if (key != null) {
			boolean ascending = ascending(key, flipped);
			order.sort((a, b) -> {
				Comparable<?> ka = sortKey(key, a, shafts.get(a), coins.get(a), metalTier);
				Comparable<?> kb = sortKey(key, b, shafts.get(b), coins.get(b), metalTier);
				if (ka == null || kb == null) return ka == kb ? Integer.compare(a, b) : ka == null ? 1 : -1;
				int compared = compare(ka, kb);
				if (!ascending) compared = -compared;
				return compared != 0 ? compared : Integer.compare(a, b);
			});
		}
		return order.stream().mapToInt(Integer::intValue).toArray();
	}

	@SuppressWarnings("unchecked")
	private static int compare(Comparable<?> a, Comparable<?> b) {
		return ((Comparable<Object>) a).compareTo(b);
	}

	private static Comparable<?> sortKey(String key, int index, JournalEntry entry, Double coins, int metalTier) {
		return switch (key) {
			// a-z by what the column shows
			case "shaft" -> ShaftNames.defaults().shaftName(entry.shaftId());
			case "spawn" -> entry.searchMillis();
			case "inside" -> entry.durationMillis();
			case "corpses" -> {
				int looted = 0;
				int total = 0;
				for (CorpseCount count : CorpseCounts.of(entry).values()) {
					looted += count.looted();
					total += count.total();
				}
				yield looted * 1000L + total;
			}
			case "powder" -> JournalStats.powder(entry);
			case "mined" -> entry.gems() != null ? (Comparable<?>) entry.gems().fineEquivalent()
					: entry.metal() != null ? entry.metal().in(metalTier) : null;
			case "coins" -> coins;
			case "eff" -> Efficiency.shown(entry.mining());
			case "campfire" -> campfires(entry) == 0 ? null : campfires(entry);
			case "exit" -> exit(entry).substring(2);
			case "mayhem" -> entry.mayhemBuffs().isEmpty() ? null : mayhem(entry).substring(2);
			case "cold" -> entry.coldAtExit();
			case "pristine" -> entry.pristineProcs() == 0 ? null : entry.pristineProcs();
			case "scrap" -> entry.scrapFound() == 0 ? null : entry.scrapFound();
			case "blocks" -> mined(entry) ? entry.mining().blocks() : null;
			case "boost" -> boostShare(entry);
			default -> index;
		};
	}

	// - = skipped or before 0.26.0
	static String efficiency(JournalEntry entry) {
		Double efficiency = Efficiency.shown(entry.mining());
		return efficiency == null ? "§8-" : "§f" + Format.percent(efficiency);
	}

	static int campfires(JournalEntry entry) {
		return JournalStats.campfireCount(entry);
	}

	static String exit(JournalEntry entry) {
		Shaft.ExitReason exit = entry.exitReason();
		if (exit == null) return "§8?";
		return switch (exit) {
			case BYE -> "§7Left";
			case WARP -> "§7Warped";
			case DEATH -> "§bFroze";
			default -> "§8?";
		};
	}

	static String mayhem(JournalEntry entry) {
		if (entry.mayhemBuffs().isEmpty()) return NONE;
		return "§e" + String.join(", ", entry.mayhemBuffs().stream().map(buff -> MAYHEM.getOrDefault(buff, buff)).toList());
	}

	static String cold(JournalEntry entry) {
		return entry.coldAtExit() == null ? NONE : "§b" + entry.coldAtExit();
	}

	static String pristine(JournalEntry entry) {
		return entry.pristineProcs() == 0 ? NONE : "§d" + Format.number(entry.pristineProcs());
	}

	static String scrap(JournalEntry entry) {
		return entry.scrapFound() == 0 ? NONE : "§f" + entry.scrapFound();
	}

	private static boolean mined(JournalEntry entry) {
		return entry.mining() != null && entry.mining().blocks() > 0;
	}

	static String blocks(JournalEntry entry) {
		return mined(entry) ? "§f" + Format.number(entry.mining().blocks()) : NONE;
	}

	// null before 0.27.0-alpha.3
	static Double boostShare(JournalEntry entry) {
		if (!mined(entry) || entry.mining().boostBlocks() == null) return null;
		return entry.mining().boostBlocks() / (double) entry.mining().blocks();
	}

	static String boost(JournalEntry entry) {
		Double share = boostShare(entry);
		return share == null ? NONE : "§f" + Format.percent(share);
	}
}
