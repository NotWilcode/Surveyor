package dev.skysurveyor.progression;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

import dev.skysurveyor.util.Format;

// the Menus fold (menu-scan-design s3): each menu the tab reads, when, pages left. from what Gear saves
public final class MenuList {
	public enum State {
		NOT_YET,
		PAGES,
		READ
	}

	// at = when read (READ only). seen + of = pages (PAGES only)
	public record Row(Menu menu, State state, long at, int seen, int of) {
		public String read(long now) {
			return switch (state) {
				case NOT_YET -> "Not yet";
				case PAGES -> seen + " of " + of + " pages";
				case READ -> Format.ago(now - at);
			};
		}
	}

	private MenuList() {
	}

	// not read first, then pages missing, then oldest. a read older than Gear.FORGET_MILLIS is not yet
	public static List<Row> rows(Gear gear, long now) {
		List<Row> out = new ArrayList<>();
		for (Menu m : Menu.values()) {
			if (m.read) out.add(row(gear, m, now));
		}
		out.sort(Comparator.comparing(Row::state).thenComparingLong(Row::at));
		return out;
	}

	// what the fold's title counts
	public static int left(List<Row> rows) {
		return (int) rows.stream().filter(r -> r.state() != State.READ).count();
	}

	// nothing left for the first time. passed = MenuGuide.passed, a menu u cant open must not lock the tab
	public static boolean synced(List<Row> rows, Predicate<Menu> passed) {
		return rows.stream().allMatch(r -> r.state() == State.READ || passed.test(r.menu()));
	}

	static Row row(Gear gear, Menu m, long now) {
		long at = switch (m) {
			case STATS -> newest(gear, now);
			case HOTM -> hotm(gear, now);
			case LOADOUTS -> Gear.fresh(gear.loadoutsRead(), now) ? gear.loadoutsRead() : 0;
			case PETS, ACCESSORIES, ATTRIBUTES, LEVELS -> paged(gear, m, now);
		};
		if (at > 0) return new Row(m, State.READ, at, 0, 0);
		if (m == Menu.HOTM) {
			// the bottom + top of the scrolling tree as 2 pages
			long[] ends = gear.hotmEnds(now);
			int seen = (ends[0] > 0 ? 1 : 0) + (ends[1] > 0 ? 1 : 0);
			return seen > 0 ? new Row(m, State.PAGES, 0, seen, 2) : new Row(m, State.NOT_YET, 0, 0, 0);
		}
		String key = key(m);
		int of = key == null ? 0 : gear.pageCount(key);
		int seen = key == null ? 0 : (int) gear.pagesSeen(key, now).stream().filter(p -> p <= of).count();
		return seen > 0 ? new Row(m, State.PAGES, 0, seen, of) : new Row(m, State.NOT_YET, 0, 0, 0);
	}

	// both ends of the newest tree, the older one counts
	private static long hotm(Gear gear, long now) {
		long[] ends = gear.hotmEnds(now);
		return ends[0] > 0 && ends[1] > 0 ? Math.min(ends[0], ends[1]) : 0;
	}

	private static long paged(Gear gear, Menu m, long now) {
		return gear.wholeAt(key(m), now);
	}

	// the pages key in Gear, null = not a paged menu
	static String key(Menu m) {
		return switch (m) {
			case PETS -> Gear.PETS;
			case ACCESSORIES -> Gear.ACCESSORIES;
			case ATTRIBUTES -> Gear.ATTRIBUTES;
			// essence shop + consumables as 2 pages
			case LEVELS -> Gear.LEVELS;
			default -> null;
		};
	}

	// Stats & Equipment slots, the Loadouts worn set fills them too
	private static long newest(Gear gear, long now) {
		long at = 0;
		for (String slot : GearText.EQUIPMENT_SLOTS) {
			Gear.Seen s = gear.slot(GearText.MENU + "." + slot, now);
			if (s != null) at = Math.max(at, s.at());
		}
		return at;
	}
}
