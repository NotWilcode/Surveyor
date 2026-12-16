package dev.skysurveyor.progression;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;

import com.google.gson.JsonObject;

import dev.skysurveyor.detection.TextPatterns;

// the menus, the tab Pet widget, a block hit, ur inventory + storage into Gear (design s6). slots + formats from the game logs
// returns the keys that changed, for gear_seen + the save
public final class GearText {
	// Stats & Equipment, logs 11-22 + 12-01 + 12-10
	private static final Map<Integer, String> EQUIPMENT = Map.of(10, "necklace", 19, "cloak", 28, "belt", 37, "gloves", 11, "helmet", 20,
			"chestplate", 29, "leggings", 38, "boots", 47, "pet");
	// Loadouts page 1, the worn set: Stats & Equipment's slots, pet at 21 (392 menus 11-21 to 12-10)
	private static final Map<Integer, String> LOADOUT_WORN = Map.of(10, "necklace", 19, "cloak", 28, "belt", 37, "gloves", 11, "helmet", 20,
			"chestplate", 29, "leggings", 38, "boots", 21, "pet");
	// a saved loadouts lore line to our slot
	private static final Map<String, String> LOADOUT_LINES = Map.of("Necklace", "necklace", "Cloak", "cloak", "Belt", "belt", "Gloves/Bracelet",
			"gloves", "Helmet", "helmet", "Chestplate", "chestplate", "Leggings", "leggings", "Boots", "boots", "Pet", "pet");
	public static final List<String> ARMOR = List.of("helmet", "chestplate", "leggings", "boots");
	public static final List<String> EQUIPMENT_SLOTS = List.copyOf(EQUIPMENT.values());
	public static final String MENU = "menu";
	public static final String HOTM = "hotm";
	public static final String TREES = "trees";
	// asked in this order
	private static final List<String> MENUS = List.of("gear.loadouts_screen", "gear.attributes_screen", "gear.xp_essence_screen",
			"gear.xp_consumables_screen", "gear.equipment_screen", "gear.pets_screen", "gear.bag_screen", "gear.hotm_screen");
	// Stats & Equipment, the held item
	private static final int HELD = 2;

	// custom = the items custom data as json, null = none
	public record Slot(int index, String name, List<String> lore, JsonObject custom) {
	}

	private final TextPatterns patterns;
	private final Set<String> drills = new HashSet<>();
	// wisp + lanterns: never worn, only seen loose
	private final Set<String> deployables = new HashSet<>();

	public GearText(TextPatterns patterns, Upgrades upgrades) {
		this.patterns = patterns;
		for (Upgrades.Upgrade u : upgrades.list()) {
			if (Gear.DEPLOYABLE.equals(u.on().slot())) {
				for (Upgrades.Tier t : u.tiers()) deployables.addAll(t.items());
			}
			if (!"drill".equals(u.on().slot())) continue;
			drills.addAll(u.on().items());
			for (Upgrades.Tier t : u.tiers()) {
				if (u.on().item()) drills.addAll(t.items());
			}
		}
	}

	public List<String> screen(Gear gear, String title, List<Slot> slots, long now) {
		return screen(gear, title, slots, null, now);
	}

	// title legacy. place = where the menu was opened, null = neither. empty = not a menu we read, or its contents arent in yet
	public List<String> screen(Gear gear, String title, List<Slot> slots, Owned.Place place, long now) {
		return screen(gear, title, slots, place, null, now);
	}

	// loadout = on per the last "You equipped" line, null = unknown
	public List<String> screen(Gear gear, String title, List<Slot> slots, Owned.Place place, String loadout, long now) {
		String menu = menu(title);
		if (menu == null) return List.of();
		String clean = TextPatterns.clean(title);
		// drills + deployables only. no Close yet = not loaded, then nothing is dropped
		if (menu.equals("gear.storage_screen")) return loose(gear, clean.strip(), slots, closes(slots), now);
		if (!closes(slots)) return List.of();
		List<String> changed = new ArrayList<>();
		Matcher m = patterns.match(menu, clean);
		switch (menu) {
			// pages 2 + 3 never opened in a log, the worn set may not be there
			case "gear.loadouts_screen" -> {
				if (Integer.parseInt(m.group("page")) == 1) loadouts(gear, slots, loadout, now, changed);
			}
			case "gear.attributes_screen" -> attributes(gear, slots, Integer.parseInt(m.group("page")), Integer.parseInt(m.group("of")), now, changed);
			case "gear.xp_essence_screen" -> essence(gear, slots, now, changed);
			case "gear.xp_consumables_screen" -> consumed(gear, slots, now, changed);
			case "gear.equipment_screen" -> {
				for (Slot s : slots) {
					// held = in ur inventory, one slot so no prune
					if (s.index() == HELD) changed.addAll(loose(gear, Gear.INVENTORY, List.of(s), false, now));
					String slot = EQUIPMENT.get(s.index());
					if (slot == null) continue;
					String key = MENU + "." + slot;
					// empty = a pane "Empty Helmet Slot" w/o custom data
					if (gear.slot(key, item(s), now)) changed.add(key);
				}
			}
			case "gear.pets_screen" -> {
				int page = page(m, "page", slots);
				// the pet sitters, or a search
				if (page == 0) break;
				List<Gear.Item> items = new ArrayList<>();
				for (Slot s : slots) {
					Gear.Item i = item(s);
					if (i != null && i.data().has("petInfo")) items.add(i);
				}
				if (gear.page(Gear.PETS, page, page(m, "of", slots), items, now)) changed.add(Gear.PETS + "." + page);
			}
			case "gear.bag_screen" -> {
				List<Gear.Item> items = new ArrayList<>();
				for (Slot s : slots) {
					Gear.Item i = item(s);
					if (i != null) items.add(i);
				}
				int page = page(m, "page", slots);
				if (gear.page(Gear.ACCESSORIES, page, page(m, "of", slots), items, now)) changed.add(Gear.ACCESSORIES + "." + page);
			}
			case "gear.hotm_screen" -> hotm(gear, slots, place, now, changed);
			default -> throw new IllegalStateException(menu);
		}
		return changed;
	}

	// "page" or "of". none in the title: 1 = all on one page, 0 = a search or not urs
	private int page(Matcher title, String group, List<Slot> slots) {
		if (title.group(group) != null) return Integer.parseInt(title.group(group));
		return slots.stream().anyMatch(s -> says(s, "gear.search_off")) ? 1 : 0;
	}

	// a line of its lore
	private boolean says(Slot s, String pattern) {
		return s.lore().stream().anyMatch(l -> patterns.matches(pattern, TextPatterns.clean(l).strip()));
	}

	// contents in
	boolean closes(List<Slot> slots) {
		return slots.stream().anyMatch(s -> patterns.matches("gear.close", TextPatterns.clean(s.name())));
	}

	// the pattern a menu title matches, storage first. title legacy, null = not a menu we read
	public String menu(String title) {
		String clean = TextPatterns.clean(title);
		if (patterns.matches("gear.storage_screen", clean.strip())) return "gear.storage_screen";
		for (String key : MENUS) {
			if (patterns.matches(key, clean)) return key;
		}
		return null;
	}

	// the menu scrolls, a perk counts once it was on screen
	private void hotm(Gear gear, List<Slot> slots, Owned.Place place, long now, List<String> changed) {
		boolean top = slots.stream().anyMatch(s -> patterns.matches("gear.hotm_top", TextPatterns.clean(s.name()).strip()));
		boolean bottom = slots.stream().anyMatch(s -> patterns.matches("gear.hotm_bottom", TextPatterns.clean(s.name()).strip()));
		String tree = null;
		Map<String, Gear.Perk> shown = new LinkedHashMap<>();
		int unlocked = 0;
		int locked = 0;
		for (Slot s : slots) {
			if (s.lore().isEmpty()) continue;
			Matcher tier = patterns.match("gear.hotm_tier", TextPatterns.clean(s.name()).strip());
			if (tier != null) {
				int n = (int) TextPatterns.number(tier.group("tier"));
				// a locked one was never in a log, so just not UNLOCKED
				if (says(s, "gear.perk_unlocked")) unlocked = Math.max(unlocked, n);
				else locked = locked == 0 ? n : Math.min(locked, n);
				continue;
			}
			if (patterns.matches("gear.hotm_slot", TextPatterns.clean(s.name()).strip())) {
				for (String line : s.lore()) {
					Matcher t = patterns.match("gear.hotm_tree", TextPatterns.clean(line).strip());
					if (t != null) tree = t.group("tree").strip();
				}
				continue;
			}
			Matcher level = patterns.match("gear.perk_level", TextPatterns.clean(s.lore().getFirst()));
			if (level == null) continue;
			boolean enabled = false;
			boolean owned = false;
			int next = 0;
			boolean upgrade = false;
			for (String line : s.lore()) {
				String l = TextPatterns.clean(line);
				if (upgrade) {
					Matcher m = patterns.match("gear.perk_level", l.strip());
					if (m != null) next = (int) TextPatterns.number(m.group("level"));
					upgrade = false;
				}
				if (patterns.matches("gear.perk_upgrade", l.strip())) {
					upgrade = true;
				} else if (patterns.matches("gear.perk_enabled", l) || patterns.matches("gear.perk_unlocked", l)) {
					owned = true;
					enabled = true;
				} else if (patterns.matches("gear.perk_disabled", l)) {
					owned = true;
				}
			}
			int n = (int) TextPatterns.number(level.group("level"));
			// "Level 51" = maxed, 0
			int max = level.group("max") == null ? 0 : (int) TextPatterns.number(level.group("max"));
			String name = TextPatterns.clean(s.name()).strip();
			// locked shows "Level 1/45" too
			Gear.Perk p = new Gear.Perk(now, owned ? n : 0, max, enabled, owned ? next : 0);
			shown.put(name, p);
			if (gear.perk(name, p)) changed.add(HOTM + "." + name);
		}
		if (unlocked > 0 || locked > 0) gear.hotm(unlocked, locked, now);
		// no tree slot = contents not all in, the flat set still has them
		if (tree != null && !shown.isEmpty() && gear.tree(tree, place == Owned.Place.SHAFT, shown, top, bottom, now)) changed.add(TREES + "." + tree);
	}

	// the worn set answers like Stats & Equipment. a loadouts own set only when its lore names the same pieces,
	// bc the menu can show the new set before the chat line (logs: 24 of 306 reads didnt match the last equip)
	private void loadouts(Gear gear, List<Slot> slots, String loadout, long now, List<String> changed) {
		Map<String, Gear.Item> worn = new LinkedHashMap<>();
		for (Slot s : slots) {
			String slot = LOADOUT_WORN.get(s.index());
			if (slot == null) continue;
			String key = MENU + "." + slot;
			Gear.Item i = item(s);
			worn.put(slot, i);
			if (gear.slot(key, i, now)) changed.add(key);
		}
		gear.loadoutsRead(now);
		if (loadout == null) return;
		for (Slot s : slots) {
			if (!loadout.equals(plain(s.name()))) continue;
			Map<String, String> lines = new LinkedHashMap<>();
			String tree = null;
			for (String line : s.lore()) {
				Matcher m = patterns.match("gear.loadout_line", plain(line));
				if (m == null) continue;
				String name = m.group("name").strip();
				if (m.group("slot").equals("HOTM")) tree = name.equals("None") ? null : name;
				else lines.put(LOADOUT_LINES.get(m.group("slot")), name.equals("None") ? null : name);
			}
			// not a saved loadouts lore
			if (!lines.containsKey("helmet")) return;
			Map<String, Gear.Item> set = new LinkedHashMap<>();
			for (Map.Entry<String, Gear.Item> e : worn.entrySet()) {
				String want = lines.get(e.getKey());
				String have = e.getValue() == null ? null : plain(e.getValue().name());
				boolean same = java.util.Objects.equals(want, have);
				// autopet swaps the pet, the set still counts w/o it
				if (e.getKey().equals("pet")) {
					if (same) set.put("pet", e.getValue());
					continue;
				}
				if (!same) return;
				set.put(e.getKey(), e.getValue());
			}
			if (gear.loadout(loadout, set, tree, now)) changed.add(Gear.LOADOUT + "." + loadout);
			return;
		}
	}

	// a page of the Attribute Menu. the page has no items, its time says it was read
	private void attributes(Gear gear, List<Slot> slots, int page, int of, long now, List<String> changed) {
		for (Slot s : slots) {
			String shard = null;
			int level = 0;
			for (String line : s.lore()) {
				String l = TextPatterns.clean(line).strip();
				Matcher src = patterns.match("gear.attribute_source", l);
				if (src != null) shard = src.group("shard").strip();
				Matcher lvl = patterns.match("gear.attribute_level", l);
				if (lvl != null) level = Integer.parseInt(lvl.group("level"));
			}
			if (shard != null && gear.attribute(shard, level, now)) changed.add(Gear.ATTRIBUTES + "." + shard);
		}
		if (gear.page(Gear.ATTRIBUTES, page, of, List.of(), now)) changed.add(Gear.ATTRIBUTES + "." + page);
	}

	// Tasks ➜ Essence Shop, one page w/ all 11 shops (log 2026-12-15_11-45-51)
	private void essence(Gear gear, List<Slot> slots, long now, List<String> changed) {
		for (Slot s : slots) {
			if (!patterns.matches("gear.xp_shop", TextPatterns.clean(s.name()).strip())) continue;
			for (String line : s.lore()) {
				Matcher m = patterns.match("gear.xp_perk", TextPatterns.clean(line).strip());
				if (m == null) continue;
				String perk = m.group("perk").strip();
				if (gear.essence(perk, Integer.parseInt(m.group("level")), now)) changed.add("essence." + perk);
			}
		}
		if (gear.page(Gear.LEVELS, Gear.LEVELS_ESSENCE, 2, List.of(), now)) changed.add(Gear.LEVELS + "." + Gear.LEVELS_ESSENCE);
	}

	// Tasks ➜ Consumables, 2 pages under one title. the sort button moves tasks, so by item id
	private void consumed(Gear gear, List<Slot> slots, long now, List<String> changed) {
		for (Slot s : slots) {
			if (s.custom() == null || !s.custom().has("id")) continue;
			int each = 0;
			int have = -1;
			for (String line : s.lore()) {
				String l = TextPatterns.clean(line).strip();
				Matcher e = patterns.match("gear.xp_each", l);
				if (e != null) each = Integer.parseInt(e.group("xp"));
				Matcher h = patterns.match("gear.xp_have", l);
				if (h != null) have = Integer.parseInt(h.group("have").replace(",", ""));
			}
			if (each <= 0 || have < 0) continue;
			String id = s.custom().get("id").getAsString();
			if (gear.consumed(id, have / each, now)) changed.add("consumed." + id);
		}
		int page = consumablesPage(patterns, slots.stream().map(Slot::name).toList());
		if (page == 0) return;
		if (gear.page(Gear.CONSUMABLES, page, 2, List.of(), now)) changed.add(Gear.CONSUMABLES + "." + page);
		// as old as the older page
		long whole = gear.wholeAt(Gear.CONSUMABLES, now);
		if (whole > 0 && gear.page(Gear.LEVELS, Gear.LEVELS_CONSUMED, 2, List.of(), whole)) {
			changed.add(Gear.LEVELS + "." + Gear.LEVELS_CONSUMED);
		}
	}

	// no page in the title, so by the arrow. 0 = cant tell: Next Page is gone for a moment mid turn (log 2026-12-15_11-45-51 t=34994)
	static int consumablesPage(TextPatterns patterns, List<String> names) {
		if (names.stream().anyMatch(n -> patterns.matches("gear.previous_page", TextPatterns.clean(n).strip()))) return 2;
		return names.stream().anyMatch(n -> patterns.matches("gear.next_page", TextPatterns.clean(n).strip())) ? 1 : 0;
	}

	// ur inventory, any time. drills + deployables only
	public List<String> inventory(Gear gear, List<Slot> slots, long now) {
		List<String> changed = loose(gear, Gear.INVENTORY, slots, true, now);
		if (gear.slot(Gear.INVENTORY, null, now)) changed.add(Gear.INVENTORY);
		return changed;
	}

	// every drill and deployable in these slots, by uuid
	private List<String> loose(Gear gear, String where, List<Slot> slots, boolean prune, long now) {
		Map<String, Gear.Item> drillsShown = new LinkedHashMap<>();
		Map<String, Gear.Item> deployablesShown = new LinkedHashMap<>();
		for (Slot s : slots) {
			if (s.custom() == null || !s.custom().has("id")) continue;
			boolean deployable = deployables.contains(s.custom().get("id").getAsString());
			if (!deployable && !drill(s)) continue;
			Gear.Item i = item(s);
			(deployable ? deployablesShown : drillsShown).put(i.data().has("uuid") ? i.data().get("uuid").getAsString() : i.id(), i);
		}
		List<String> changed = new ArrayList<>(gear.loose(Gear.DRILL, where, drillsShown, prune, now));
		changed.addAll(gear.loose(Gear.DEPLOYABLE, where, deployablesShown, prune, now));
		return changed;
	}

	// "You equipped spawning!", legacy. null = not that line
	public String equipped(String legacy) {
		Matcher m = patterns.match("gear.loadout_equipped", TextPatterns.clean(legacy).strip());
		return m == null ? null : m.group("name");
	}

	// names as both lore + item show them: no colours, no pack glyphs (\ue068 before starred items), one space
	static String plain(String legacy) {
		return TextPatterns.clean(legacy).replaceAll("[\\ue000-\\uf8ff]", "").replaceAll("\\s+", " ").strip();
	}

	// tab lines legacy, null = no Pet widget
	public Gear.Pet tabPet(List<String> tab, long now) {
		for (int i = 0; i + 1 < tab.size(); i++) {
			if (!patterns.matches("gear.tab_pet", TextPatterns.clean(tab.get(i)).strip())) continue;
			Matcher m = patterns.match("gear.pet_name", TextPatterns.clean(tab.get(i + 1)));
			return m == null ? null : new Gear.Pet(now, m.group("name").strip(), Integer.parseInt(m.group("level")));
		}
		return null;
	}

	// at a block hit. held + armor head to feet, pet from the last tab look (null = none)
	public List<String> blockHit(Gear gear, String place, Slot held, List<Slot> armor, Gear.Pet pet, long now) {
		return blockHit(gear, place, held, armor, pet, null, now);
	}

	// loadout = on per the last "You equipped" line, null = unknown
	public List<String> blockHit(Gear gear, String place, Slot held, List<Slot> armor, Gear.Pet pet, String loadout, long now) {
		List<String> changed = new ArrayList<>();
		if (loadout != null && gear.loadoutAt(place, loadout, now)) changed.add(place + "." + Gear.LOADOUT);
		Gear.Item tool = held == null ? null : item(held);
		// aotv, gauntlet, a wisp: not a drill, the last drill stays
		if (tool != null && drill(held)) {
			String key = place + ".drill";
			if (gear.slot(key, tool, now)) changed.add(key);
		}
		for (int i = 0; i < ARMOR.size() && i < armor.size(); i++) {
			String key = place + "." + ARMOR.get(i);
			if (gear.slot(key, armor.get(i) == null ? null : item(armor.get(i)), now)) changed.add(key);
		}
		if (pet != null && gear.activePet(place, pet.name(), pet.level(), now)) changed.add(place + ".pet");
		return changed;
	}

	// a drill in upgrades.json, or anything w/ drill fuel (divan's has it, log 12-01)
	boolean drill(Slot held) {
		return drills.contains(held.custom().get("id").getAsString()) || held.custom().has("drill_fuel");
	}

	// null = no skyblock id (panes, menu buttons)
	public Gear.Item item(Slot s) {
		if (s.custom() == null || !s.custom().has("id")) return null;
		Integer level = null;
		if (s.custom().has("petInfo")) {
			Matcher m = patterns.match("gear.pet_name", TextPatterns.clean(s.name()));
			if (m != null) level = Integer.parseInt(m.group("level"));
		}
		return new Gear.Item(TextPatterns.clean(s.name()).strip(), Gear.trim(s.custom(), level));
	}
}
