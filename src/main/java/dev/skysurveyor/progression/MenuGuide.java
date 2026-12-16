package dev.skysurveyor.progression;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;

import dev.skysurveyor.detection.TextPatterns;

// a menu opened w/ Open (menu-scan-design s4): which pages were on screen, when to go back to the tab
// draws + clicks nothing itself. a menu opened by hand never starts one
public final class MenuGuide {
	// the menu has this long to show up after Open. display choice
	static final long WAIT_MILLIS = 60_000;
	// no screen this long = closed. a page turn swaps the screen in one go, this is slack
	static final long CLOSED_MILLIS = 250;
	// not up by then = u cant open it (not unlocked yet). display choice
	static final long NO_SHOW_MILLIS = 5000;
	// no button on to the rest this long = there is none. hotms arrow is gone for a moment mid scroll. display choice
	static final long DEAD_END_MILLIS = 2000;

	public enum Step {
		NONE,
		// closed by the player: the progression tab again
		BACK
	}

	public record Page(int page, boolean done) {
	}

	// outline = the arrow to the next page gets one (Next Page, hotm's Scroll Up / Down)
	public record View(String name, List<Page> pages, boolean done, boolean outline) {
	}

	private final TextPatterns patterns;
	// null = none going
	private Menu menu;
	private long started;
	private boolean seen;
	private long goneSince = -1;
	private int of;
	private int current;
	private final Set<Integer> pages = new TreeSet<>();
	// pages w/ their items in, pages counts the title alone
	private final Set<Integer> loaded = new TreeSet<>();
	private long deadSince = -1;
	// pages of Tasks ➜ Consumables
	private final Set<Integer> consumables = new TreeSet<>();
	// this game only: every page was on screen, and clicked but not up yet w/ when
	private final Set<Menu> whole = EnumSet.noneOf(Menu.class);
	private final Map<Menu, Long> waiting = new EnumMap<>(Menu.class);

	public MenuGuide(TextPatterns patterns) {
		this.patterns = patterns;
	}

	public void start(Menu m, long now) {
		menu = m;
		started = now;
		seen = false;
		goneSince = -1;
		of = 0;
		pages.clear();
		loaded.clear();
		consumables.clear();
		deadSince = -1;
		waiting.put(m, now);
	}

	// opened w/ Open and nothing more to get from it, also when it never came up
	public boolean passed(Menu m, long now) {
		Long at = waiting.get(m);
		return whole.contains(m) || at != null && now - at >= NO_SHOW_MILLIS;
	}

	public Menu menu() {
		return menu;
	}

	public Step tick(String container, boolean screen, long now) {
		return tick(container, List.of(), screen, now);
	}

	// every tick. container = the open containers title (legacy), null = none. names = its item names. screen = any screen is open
	public Step tick(String container, List<String> names, boolean screen, long now) {
		if (menu == null) return Step.NONE;
		if (container != null && ours(container, names)) {
			seen = true;
			goneSince = -1;
			waiting.remove(menu);
			if (whole(container, names, now)) whole.add(menu);
			return Step.NONE;
		}
		if (!seen) {
			if (now - started > WAIT_MILLIS) menu = null;
			return Step.NONE;
		}
		if (screen) {
			// another menu or screen: the player went on, no way back
			menu = null;
			return Step.NONE;
		}
		if (goneSince < 0) goneSince = now;
		if (now - goneSince < CLOSED_MILLIS) return Step.NONE;
		menu = null;
		return Step.BACK;
	}

	// every page was in, or no way on to the ones left
	private boolean whole(String container, List<String> names, long now) {
		if (!any("gear.close", names)) {
			deadSince = -1;
			return false;
		}
		// these only count w/ their items in
		boolean byItems = scrolls() || menu == Menu.LEVELS;
		if (byItems) loaded.addAll(pages);
		else loaded.add(current);
		if (loaded.size() >= of) return true;
		if (!byItems || names.stream().anyMatch(n -> outline(container, n))) {
			deadSince = -1;
			return false;
		}
		if (deadSince < 0) deadSince = now;
		return now - deadSince >= DEAD_END_MILLIS;
	}

	// the open containers title. true = the guided menu, its page counted
	private boolean ours(String title, List<String> names) {
		Matcher m = patterns.match(menu.title, TextPatterns.clean(title).strip());
		if (m == null) return false;
		if (menu == Menu.LEVELS) {
			of = 2;
			if (!any("gear.close", names)) return true;
			String t = TextPatterns.clean(title).strip();
			if (patterns.matches("gear.xp_essence_screen", t)) pages.add(Gear.LEVELS_ESSENCE);
			if (patterns.matches("gear.xp_consumables_screen", t)) {
				int page = GearText.consumablesPage(patterns, names);
				if (page > 0) consumables.add(page);
				if (consumables.size() == 2) pages.add(Gear.LEVELS_CONSUMED);
			}
		} else if (scrolls()) {
			of = 2;
			// contents not in yet, cant tell the end
			if (!any("gear.close", names)) return true;
			// page 1 = the bottom, where it opens
			if (any("gear.hotm_bottom", names)) pages.add(1);
			if (any("gear.hotm_top", names)) pages.add(2);
		} else if (menu.paged) {
			// no page in the title = all on one, or a search after the pages
			boolean one = m.group("page") == null;
			if (one && of > 1) return false;
			int page = one ? 1 : Integer.parseInt(m.group("page"));
			int all = one ? 1 : Integer.parseInt(m.group("of"));
			// the bag grew or shrank, start over
			if (all != of) {
				pages.clear();
				loaded.clear();
			}
			of = all;
			current = page;
			pages.add(page);
		} else {
			of = 1;
			current = 1;
			pages.add(1);
		}
		return true;
	}

	// null = no panel on this container
	public View view(String container) {
		if (menu == null || container == null || patterns.match(menu.title, TextPatterns.clean(container).strip()) == null) return null;
		List<Page> lines = new ArrayList<>();
		if (steps() && of > 1) {
			for (int i = 1; i <= of; i++) lines.add(new Page(i, pages.contains(i)));
		}
		boolean done = of > 0 && pages.size() >= of;
		return new View(menu.label, lines, done, steps() && !done);
	}

	// what the panel calls a page
	public String pageName(int page) {
		if (menu == Menu.LEVELS) return page == Gear.LEVELS_ESSENCE ? "Essence Shop" : "Consumables";
		return "Page " + page;
	}

	// the slot to outline on this container: the arrow to the next page, or on leveling the button on the way
	public boolean outline(String container, String itemName) {
		if (menu != Menu.LEVELS) return nextPage(itemName);
		boolean essence = pages.contains(Gear.LEVELS_ESSENCE);
		if (essence && pages.contains(Gear.LEVELS_CONSUMED)) return false;
		String title = TextPatterns.clean(container).strip();
		if (patterns.matches("gear.levels_home", title)) return is("gear.levels_ways", itemName);
		if (patterns.matches("gear.levels_ways", title)) return is(essence ? "gear.levels_consumables" : "gear.levels_essence", itemName);
		if (patterns.matches("gear.xp_consumables_screen", title) && !pages.contains(Gear.LEVELS_CONSUMED)) {
			return is(consumables.contains(2) ? "gear.previous_page" : "gear.next_page", itemName);
		}
		return is("gear.go_back", itemName);
	}

	// more than one page or step to see
	private boolean steps() {
		return menu.paged || scrolls() || menu == Menu.LEVELS;
	}

	// the arrow to outline, by its name. hotm: the one to the end not seen yet
	public boolean nextPage(String itemName) {
		if (menu != null && scrolls()) return is(pages.contains(2) ? "gear.scroll_down" : "gear.scroll_up", itemName);
		return is("gear.next_page", itemName);
	}

	// hotm scrolls instead of pages
	private boolean scrolls() {
		return menu == Menu.HOTM;
	}

	private boolean any(String pattern, List<String> names) {
		return names.stream().anyMatch(n -> is(pattern, n));
	}

	private boolean is(String pattern, String name) {
		return patterns.matches(pattern, TextPatterns.clean(name).strip());
	}
}
