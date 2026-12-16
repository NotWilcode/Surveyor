package dev.skysurveyor.progression;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

// what the mod saw u own (progression-design.md s6), saved as progression.json. client thread
// slots: "shaft.drill", "tunnels.helmet", "menu.necklace", "menu.pet" (Stats & Equipment)
// pages: "accessories", "pets", page 0 = a search, never makes the menu whole
public final class Gear {
	// display choice
	public static final long FORGET_MILLIS = 30L * 24 * 60 * 60 * 1000;
	public static final String ACCESSORIES = "accessories";
	public static final String PETS = "pets";
	// the Attribute Menu pages, w/o items (the levels sit in attributes)
	public static final String ATTRIBUTES = "attributes";
	// skyblock leveling, page 1 = Tasks ➜ Essence Shop, 2 = Tasks ➜ Consumables. no items, the levels sit in essence + consumed
	public static final String LEVELS = "levels";
	public static final int LEVELS_ESSENCE = 1;
	public static final int LEVELS_CONSUMED = 2;
	// the 2 pages of Tasks ➜ Consumables, LEVELS_CONSUMED once both were on screen
	public static final String CONSUMABLES = "consumables";
	// a drill in ur inventory or storage: "drill.<where>.<uuid>", where = inventory or the storage page title
	public static final String DRILL = "drill";
	// same for a wisp or lantern, "deployable.<where>.<uuid>". stays in ur inventory when placed (log 12-10_16-12: one uuid, placed 8x)
	public static final String DEPLOYABLE = "deployable";
	// ur inventory was looked at, no item. so nothing found there = u dont have it
	public static final String INVENTORY = "inventory";
	// custom data the rules read. the rest (fuel, compact count, timestamps) moves on every block
	private static final List<String> KEEP = List.of("id", "uuid", "modifier", "rarity_upgrades", "enchantments", "gems", "drill_part_engine",
			"drill_part_fuel_tank", "drill_part_upgrade_module", "polarvoid", "divan_powder_coating", "petInfo");
	private static final List<String> PET_KEEP = List.of("type", "tier", "heldItem");
	private static final Set<String> KNOWN = Set.of("version", "tiers", "slots", "pages", "perks", "active_pet", "marks", "goal", "trees", "loadouts", "loadout_place",
			"loadouts_read", "attributes", "essence", "consumed", "hotm", "synced");
	public static final String LOADOUT = "loadout";

	// data = trim()med custom data, always has id
	public record Item(String name, JsonObject data) {
		public String id() {
			return data.get("id").getAsString();
		}
	}

	private record Hotm(long at, int unlocked, int locked) {
	}

	// item null = seen empty
	public record Seen(long at, Item item) {
	}

	public record Page(long at, int of, List<Item> items) {
	}

	// level as shown, 0 = locked. max 0 = maxed. shown w/ the omelette's +1 while a blue cheese drill is held (logs: 749 of 749)
	// next = the level the menus upgrade part offers, so ur own is next - 1 either way. 0 = none (maxed, locked, slice 2 file)
	public record Perk(long at, int level, int max, boolean enabled, int next) {
		public Perk(long at, int level, int max, boolean enabled) {
			this(at, level, max, enabled, 0);
		}
	}

	// a hotm tree by the name its menu shows (Current: crystaline). shaft / outside = last read in a shaft / anywhere else, 0 = never
	// top / bottom = when that end of the scrolling menu was on screen, 0 = never (files before 12-14)
	public record Tree(long shaft, long outside, Map<String, Perk> perks, long top, long bottom) {
	}

	// which tree counts where (design 8.3). null = none read. both the same = one tree for both
	public record Trees(String shaft, String tunnels, Map<String, Map<String, Perk>> perks) {
		public static final Trees NONE = new Trees(null, null, Map.of());
	}

	// tab Pet widget at a block hit
	public record Pet(long at, String name, int level) {
	}

	// players own, never forgotten. tier -1 = doesnt have
	public record Mark(long at, int tier) {
	}

	// the worn set while a loadout was on (menu-scan-design s6). set: slot (necklace .. boots, pet) to item, null = seen empty,
	// no key = not read. tree = its HOTM: line, null = None
	public record Loadout(long at, Map<String, Item> set, String tree) {
	}

	// the loadout on at a block hit there
	public record Placed(long at, String name) {
	}

	// an attribute by its shard (Miner Zombie). level 0 = locked. essence perks + consumed counts too
	public record Attribute(long at, int level) {
	}

	private final Map<String, Seen> slots = new LinkedHashMap<>();
	private final Map<String, Map<Integer, Page>> pages = new LinkedHashMap<>();
	private final Map<String, Perk> perks = new LinkedHashMap<>();
	private final Map<String, Tree> trees = new LinkedHashMap<>();
	private final Map<String, Pet> activePets = new LinkedHashMap<>();
	private final Map<String, Mark> marks = new LinkedHashMap<>();
	private final Map<String, Loadout> loadouts = new LinkedHashMap<>();
	private final Map<String, Placed> loadoutPlace = new LinkedHashMap<>();
	private final Map<String, Attribute> attributes = new LinkedHashMap<>();
	// essence shop perk by its name (Cut Loose), level = levels bought
	private final Map<String, Attribute> essence = new LinkedHashMap<>();
	// eaten for good by item id (REAPER_PEPPER), level = how many
	private final Map<String, Attribute> consumed = new LinkedHashMap<>();
	// the Loadouts menu, 0 = never
	private long loadoutsRead;
	// goes up on every read, times only too
	private int reads;
	// null = never read
	private Hotm hotm;
	// null = none
	private Goal goal;
	// every menu read once, the tab never asks again
	private boolean synced;
	// top level keys a newer version wrote, written back after ours
	private final JsonObject unknown = new JsonObject();

	public static boolean fresh(long at, long now) {
		return now - at <= FORGET_MILLIS;
	}

	// keeps KEEP only, gem uuids out, petInfo (a json string) parsed. level = from the pets name, null = none
	public static JsonObject trim(JsonObject custom, Integer petLevel) {
		JsonObject out = new JsonObject();
		for (String key : KEEP) {
			JsonElement e = custom.get(key);
			if (e == null) continue;
			if (key.equals("gems") && e.isJsonObject()) out.add(key, gems(e.getAsJsonObject()));
			else if (key.equals("petInfo")) out.add(key, pet(e, petLevel));
			else out.add(key, e.deepCopy());
		}
		return out;
	}

	private static JsonObject gems(JsonObject gems) {
		JsonObject out = new JsonObject();
		for (Map.Entry<String, JsonElement> e : gems.entrySet()) {
			JsonElement v = e.getValue().deepCopy();
			if (v.isJsonObject()) v.getAsJsonObject().remove("uuid");
			out.add(e.getKey(), v);
		}
		return out;
	}

	private static JsonObject pet(JsonElement raw, Integer level) {
		JsonObject info = raw.isJsonObject() ? raw.getAsJsonObject() : JsonParser.parseString(raw.getAsString()).getAsJsonObject();
		JsonObject out = new JsonObject();
		for (String key : PET_KEEP) {
			if (info.has(key)) out.add(key, info.get(key).deepCopy());
		}
		if (level != null) out.addProperty("level", level);
		else if (info.has("level")) out.add("level", info.get("level"));
		return out;
	}

	// true = what it holds changed, not just the time
	public boolean slot(String key, Item item, long at) {
		reads++;
		Seen was = slots.put(key, new Seen(at, item));
		return was == null || !same(was.item(), item);
	}

	public boolean page(String menu, int page, int of, List<Item> items, long at) {
		reads++;
		Map<Integer, Page> all = pages.computeIfAbsent(menu, k -> new LinkedHashMap<>());
		// bag got a page more or less, old pages are stale
		if (page > 0) all.keySet().removeIf(p -> p > of);
		Page was = all.put(page, new Page(at, of, List.copyOf(items)));
		// every page read after the search (page 0): it knows nothing new
		Page search = all.get(0);
		if (page > 0 && search != null && whole(menu, at)
				&& all.entrySet().stream().allMatch(e -> e.getKey() == 0 || e.getValue().at() > search.at())) {
			all.remove(0);
			return true;
		}
		return was == null || was.of() != of || !sameItems(was.items(), items);
	}

	public boolean perk(String name, int level, int max, boolean enabled, long at) {
		return perk(name, new Perk(at, level, max, enabled, 0));
	}

	public boolean perk(String name, Perk p) {
		reads++;
		Perk was = perks.put(name, p);
		return was == null || !samePerk(was, p);
	}

	private static boolean samePerk(Perk a, Perk b) {
		return a.level() == b.level() && a.max() == b.max() && a.enabled() == b.enabled() && a.next() == b.next();
	}

	// perks on screen of the tree the menu named. the menu scrolls, others stay. true = a level moved
	public boolean tree(String name, boolean inShaft, Map<String, Perk> shown, long at) {
		return tree(name, inShaft, shown, true, true, at);
	}

	// top / bottom = that end of the menu was on screen
	public boolean tree(String name, boolean inShaft, Map<String, Perk> shown, boolean top, boolean bottom, long at) {
		reads++;
		Tree was = trees.get(name);
		Map<String, Perk> all = new LinkedHashMap<>(was == null ? Map.of() : was.perks());
		boolean moved = was == null;
		for (Map.Entry<String, Perk> e : shown.entrySet()) {
			Perk old = all.put(e.getKey(), e.getValue());
			if (old == null || !samePerk(old, e.getValue())) moved = true;
		}
		long shaft = inShaft ? at : was == null ? 0 : was.shaft();
		long outside = inShaft ? was == null ? 0 : was.outside() : at;
		long topAt = top ? at : was == null ? 0 : was.top();
		long bottomAt = bottom ? at : was == null ? 0 : was.bottom();
		trees.put(name, new Tree(shaft, outside, Collections.unmodifiableMap(all), topAt, bottomAt));
		return moved;
	}

	// shaft = the tree read in a shaft last, tunnels = the newest read elsewhere that isnt it
	// either missing = the other (one tree for both). nicks logs: 37 of 37 reads in a shaft were his shaft tree
	public Trees trees(long now) {
		String shaft = null;
		long best = 0;
		for (Map.Entry<String, Tree> e : trees.entrySet()) {
			long t = e.getValue().shaft();
			if (t > best && fresh(t, now)) {
				best = t;
				shaft = e.getKey();
			}
		}
		String tunnels = null;
		best = 0;
		for (Map.Entry<String, Tree> e : trees.entrySet()) {
			long t = e.getValue().outside();
			if (t > best && fresh(t, now) && !e.getKey().equals(shaft)) {
				best = t;
				tunnels = e.getKey();
			}
		}
		if (shaft == null) shaft = tunnels;
		if (tunnels == null) tunnels = shaft;
		if (shaft == null) return Trees.NONE;
		Map<String, Map<String, Perk>> perks = new LinkedHashMap<>();
		for (String name : new String[] {shaft, tunnels}) {
			Map<String, Perk> fresh = new LinkedHashMap<>();
			trees.get(name).perks().forEach((perk, p) -> {
				if (fresh(p.at(), now)) fresh.put(perk, p);
			});
			perks.put(name, Collections.unmodifiableMap(fresh));
		}
		return new Trees(shaft, tunnels, Collections.unmodifiableMap(perks));
	}

	public boolean activePet(String place, String name, int level, long at) {
		Pet was = activePets.put(place, new Pet(at, name, level));
		return was == null || !was.name().equals(name) || was.level() != level;
	}

	// true = the set or tree changed
	public boolean loadout(String name, Map<String, Item> set, String tree, long at) {
		reads++;
		Loadout was = loadouts.put(name, new Loadout(at, Collections.unmodifiableMap(new LinkedHashMap<>(set)), tree));
		if (was == null || !java.util.Objects.equals(was.tree(), tree) || !was.set().keySet().equals(set.keySet())) return true;
		for (Map.Entry<String, Item> e : set.entrySet()) {
			if (!same(was.set().get(e.getKey()), e.getValue())) return true;
		}
		return false;
	}

	public boolean loadoutAt(String place, String name, long at) {
		Placed was = loadoutPlace.put(place, new Placed(at, name));
		return was == null || !was.name().equals(name);
	}

	public void loadoutsRead(long at) {
		reads++;
		loadoutsRead = at;
	}

	public long loadoutsRead() {
		return loadoutsRead;
	}

	public int reads() {
		return reads;
	}

	// null = never read or forgotten
	public Loadout loadout(String name, long now) {
		Loadout l = loadouts.get(name);
		return l == null || !fresh(l.at(), now) ? null : l;
	}

	public Map<String, Loadout> loadouts() {
		return Collections.unmodifiableMap(loadouts);
	}

	// null = none tied there or forgotten
	public Placed loadoutAt(String place, long now) {
		Placed p = loadoutPlace.get(place);
		return p == null || !fresh(p.at(), now) ? null : p;
	}

	// the slot key of a piece in the loadout on there, "loadout.shaft mine.necklace". null = not read
	public String loadoutKey(String place, String slot, long now) {
		Placed p = loadoutAt(place, now);
		if (p == null) return null;
		Loadout l = loadout(p.name(), now);
		return l == null || !l.set().containsKey(slot) ? null : LOADOUT + "." + p.name() + "." + slot;
	}

	public void mark(String id, int tier, long at) {
		marks.put(id, new Mark(at, tier));
	}

	public void unmark(String id) {
		marks.remove(id);
	}

	// null = never seen or forgotten. loadout keys too
	public Seen slot(String key, long now) {
		if (key.startsWith(LOADOUT + ".")) {
			int dot = key.lastIndexOf('.');
			Loadout l = dot <= LOADOUT.length() ? null : loadout(key.substring(LOADOUT.length() + 1, dot), now);
			String slot = key.substring(dot + 1);
			return l == null || !l.set().containsKey(slot) ? null : new Seen(l.at(), l.set().get(slot));
		}
		Seen s = slots.get(key);
		return s == null || !fresh(s.at(), now) ? null : s;
	}

	// fresh pages only, page 0 (search) too
	public List<Item> pageItems(String menu, long now) {
		List<Item> out = new ArrayList<>();
		for (Page p : pages.getOrDefault(menu, Map.of()).values()) {
			if (fresh(p.at(), now)) out.addAll(p.items());
		}
		return out;
	}

	// same, w/ each pages time
	public List<Seen> pageSeen(String menu, long now) {
		List<Seen> out = new ArrayList<>();
		for (Page p : pages.getOrDefault(menu, Map.of()).values()) {
			if (!fresh(p.at(), now)) continue;
			for (Item i : p.items()) out.add(new Seen(p.at(), i));
		}
		return out;
	}

	// every page 1 to of seen and fresh, so a missing item isnt there
	public boolean whole(String menu, long now) {
		Map<Integer, Page> all = pages.getOrDefault(menu, Map.of());
		int of = 0;
		for (Page p : all.values()) of = Math.max(of, p.of());
		if (of == 0) return false;
		for (int i = 1; i <= of; i++) {
			Page p = all.get(i);
			if (p == null || p.of() != of || !fresh(p.at(), now)) return false;
		}
		return true;
	}

	// page numbers seen and fresh, for the listing
	public List<Integer> pagesSeen(String menu, long now) {
		List<Integer> out = new ArrayList<>();
		for (Map.Entry<Integer, Page> e : pages.getOrDefault(menu, Map.of()).entrySet()) {
			if (e.getKey() > 0 && fresh(e.getValue().at(), now)) out.add(e.getKey());
		}
		out.sort(null);
		return out;
	}

	// oldest page of a whole read, 0 = not whole
	public long wholeAt(String menu, long now) {
		if (!whole(menu, now)) return 0;
		Map<Integer, Page> all = pages.get(menu);
		long at = Long.MAX_VALUE;
		for (int i = 1; i <= pageCount(menu); i++) at = Math.min(at, all.get(i).at());
		return at;
	}


	// the newest read tree: when its top + bottom were on screen, 0 = not fresh or never. {0, 0} = no tree
	public long[] hotmEnds(long now) {
		Tree newest = null;
		for (Tree t : trees.values()) {
			if (newest == null || Math.max(t.shaft(), t.outside()) > Math.max(newest.shaft(), newest.outside())) newest = t;
		}
		if (newest == null) return new long[] {0, 0};
		return new long[] {fresh(newest.top(), now) ? newest.top() : 0, fresh(newest.bottom(), now) ? newest.bottom() : 0};
	}

	// the menus tiers, only part of them on screen. unlocked = highest w/ UNLOCKED, locked = lowest w/o, 0 = none
	public void hotm(int unlocked, int locked, long at) {
		reads++;
		Hotm was = hotm == null ? new Hotm(at, 0, 0) : hotm;
		// lower than b4 = another profile
		boolean other = locked > 0 && was.unlocked() >= locked;
		int has = other ? unlocked : Math.max(was.unlocked(), unlocked);
		// scrolled up the lowest locked one is off screen, keep it
		int known = !other && was.locked() > has ? was.locked() : 0;
		hotm = new Hotm(at, has, locked > 0 && known > 0 ? Math.min(locked, known) : Math.max(locked, known));
	}

	// null = the menu never showed it
	public Boolean hotm(int tier) {
		if (tier <= 0) return true;
		if (hotm == null) return null;
		if (hotm.unlocked() >= tier) return true;
		return hotm.locked() > 0 && hotm.locked() <= tier ? false : null;
	}

	// true = the level moved
	public boolean attribute(String shard, int level, long at) {
		reads++;
		Attribute was = attributes.put(shard, new Attribute(at, level));
		return was == null || was.level() != level;
	}

	public Map<String, Attribute> attributes(long now) {
		return freshOnly(attributes, now);
	}

	// true = the level moved
	public boolean essence(String perk, int level, long at) {
		reads++;
		Attribute was = essence.put(perk, new Attribute(at, level));
		return was == null || was.level() != level;
	}

	public Map<String, Attribute> essence(long now) {
		return freshOnly(essence, now);
	}

	// true = the count moved
	public boolean consumed(String id, int count, long at) {
		reads++;
		Attribute was = consumed.put(id, new Attribute(at, count));
		return was == null || was.level() != count;
	}

	public Map<String, Attribute> consumed(long now) {
		return freshOnly(consumed, now);
	}

	private static Map<String, Attribute> freshOnly(Map<String, Attribute> all, long now) {
		Map<String, Attribute> out = new LinkedHashMap<>();
		all.forEach((name, a) -> {
			if (fresh(a.at(), now)) out.put(name, a);
		});
		return out;
	}

	// shown in one place (ur inventory, a storage page), by uuid. a uuid lives in one place only. kind = DRILL or DEPLOYABLE
	// prune = one that place no longer shows is gone (sold, moved). returns the keys that moved
	public List<String> loose(String kind, String where, Map<String, Item> shown, boolean prune, long at) {
		List<String> changed = new ArrayList<>();
		String prefix = kind + "." + where + ".";
		if (prune) {
			slots.keySet().removeIf(key -> {
				boolean gone = key.startsWith(prefix) && !shown.containsKey(key.substring(prefix.length()));
				if (gone) changed.add(key);
				return gone;
			});
		}
		shown.forEach((uuid, item) -> {
			String key = prefix + uuid;
			slots.keySet().removeIf(k -> {
				boolean moved = k.startsWith(kind + ".") && !k.equals(key) && k.endsWith("." + uuid);
				if (moved) changed.add(k);
				return moved;
			});
			if (slot(key, item, at)) changed.add(key);
		});
		return changed;
	}

	// drills seen in ur inventory or storage, fresh only, by key
	public Map<String, Seen> drills(long now) {
		return loose(DRILL, now);
	}

	public Map<String, Seen> loose(String kind, long now) {
		Map<String, Seen> out = new LinkedHashMap<>();
		slots.forEach((key, seen) -> {
			if (key.startsWith(kind + ".") && seen.item() != null && fresh(seen.at(), now)) out.put(key, seen);
		});
		return out;
	}

	// 0 = no page seen
	public int pageCount(String menu) {
		int of = 0;
		for (Page p : pages.getOrDefault(menu, Map.of()).values()) of = Math.max(of, p.of());
		return of;
	}

	// null = never seen or forgotten
	public Perk perk(String name, long now) {
		Perk p = perks.get(name);
		return p == null || !fresh(p.at(), now) ? null : p;
	}

	public Map<String, Perk> perks(long now) {
		Map<String, Perk> out = new LinkedHashMap<>();
		perks.forEach((name, p) -> {
			if (fresh(p.at(), now)) out.put(name, p);
		});
		return out;
	}

	public Pet activePet(String place, long now) {
		Pet p = activePets.get(place);
		return p == null || !fresh(p.at(), now) ? null : p;
	}

	public Mark mark(String id) {
		return marks.get(id);
	}

	public boolean synced() {
		return synced;
	}

	public void synced(boolean value) {
		synced = value;
	}

	public Goal goal() {
		return goal;
	}

	public void goal(Goal value) {
		goal = value;
	}

	// a changed key as one json value, for the gear_seen line. null item = seen empty
	public JsonElement seenJson(String key) {
		JsonObject out = new JsonObject();
		if (key.startsWith(LOADOUT + ".")) {
			Loadout l = loadouts.get(key.substring(LOADOUT.length() + 1));
			if (l != null) loadoutJson(out, l);
			return out;
		}
		if (key.endsWith("." + LOADOUT) && loadoutPlace.containsKey(key.substring(0, key.length() - LOADOUT.length() - 1))) {
			out.addProperty("name", loadoutPlace.get(key.substring(0, key.length() - LOADOUT.length() - 1)).name());
			return out;
		}
		if (key.startsWith(GearText.TREES + ".")) {
			Tree t = trees.get(key.substring(GearText.TREES.length() + 1));
			if (t != null) out.addProperty("in_shaft", t.shaft() > 0 && t.shaft() >= t.outside());
			return out;
		}
		if (key.startsWith(ATTRIBUTES + ".") && attributes.containsKey(key.substring(ATTRIBUTES.length() + 1))) {
			out.addProperty("level", attributes.get(key.substring(ATTRIBUTES.length() + 1)).level());
			return out;
		}
		for (Map.Entry<String, Map<String, Attribute>> e : Map.of("essence", essence, "consumed", consumed).entrySet()) {
			String prefix = e.getKey() + ".";
			if (key.startsWith(prefix) && e.getValue().containsKey(key.substring(prefix.length()))) {
				out.addProperty("level", e.getValue().get(key.substring(prefix.length())).level());
				return out;
			}
		}
		if (key.startsWith(GearText.HOTM + ".")) {
			Perk p = perks.get(key.substring(GearText.HOTM.length() + 1));
			if (p == null) return out;
			out.addProperty("level", p.level());
			out.addProperty("max", p.max());
			out.addProperty("enabled", p.enabled());
			if (p.next() > 0) out.addProperty("next", p.next());
			return out;
		}
		int dot = key.lastIndexOf('.');
		String head = dot < 0 ? key : key.substring(0, dot);
		String tail = dot < 0 ? "" : key.substring(dot + 1);
		if (tail.equals("pet") && activePets.containsKey(head)) {
			Pet p = activePets.get(head);
			out.addProperty("name", p.name());
			out.addProperty("level", p.level());
			return out;
		}
		if (pages.containsKey(head)) {
			Page p = pages.get(head).get(Integer.parseInt(tail));
			if (p != null) pageJson(out, p);
			return out;
		}
		Seen seen = slots.get(key);
		if (seen != null && seen.item() != null) item(out, seen.item());
		return out;
	}

	private static boolean same(Item a, Item b) {
		if (a == null || b == null) return a == b;
		return a.data().equals(b.data()) && a.name().equals(b.name());
	}

	private static boolean sameItems(List<Item> a, List<Item> b) {
		if (a.size() != b.size()) return false;
		for (int i = 0; i < a.size(); i++) {
			if (!same(a.get(i), b.get(i))) return false;
		}
		return true;
	}

	// progression.json. ours in a fixed order, unknown top level keys after
	// a key inside an entry that we dont know is lost on a save (an older version reading a newer file)
	public JsonObject toJson() {
		JsonObject root = new JsonObject();
		root.addProperty("version", 1);
		JsonObject s = new JsonObject();
		slots.forEach((key, seen) -> {
			JsonObject o = new JsonObject();
			o.addProperty("at", seen.at());
			if (seen.item() != null) item(o, seen.item());
			s.add(key, o);
		});
		root.add("slots", s);
		JsonObject p = new JsonObject();
		pages.forEach((menu, all) -> {
			JsonObject m = new JsonObject();
			all.forEach((n, page) -> {
				JsonObject o = new JsonObject();
				o.addProperty("at", page.at());
				pageJson(o, page);
				m.add(Integer.toString(n), o);
			});
			p.add(menu, m);
		});
		root.add("pages", p);
		root.add("perks", perksJson(perks));
		JsonObject a = new JsonObject();
		activePets.forEach((place, pet) -> {
			JsonObject o = new JsonObject();
			o.addProperty("at", pet.at());
			o.addProperty("name", pet.name());
			o.addProperty("level", pet.level());
			a.add(place, o);
		});
		root.add("active_pet", a);
		JsonObject mk = new JsonObject();
		marks.forEach((id, mark) -> {
			JsonObject o = new JsonObject();
			o.addProperty("at", mark.at());
			o.addProperty("tier", mark.tier());
			mk.add(id, o);
		});
		root.add("marks", mk);
		// progression slice 4, older code keeps it as an unknown key
		if (goal != null) {
			JsonObject g = new JsonObject();
			g.addProperty("id", goal.id());
			g.addProperty("tier", goal.tier());
			g.addProperty("set_at", goal.setAt());
			g.addProperty("saved", goal.saved());
			g.addProperty("reached", goal.reached());
			// 0.30.0-alpha.51, left out when unknown so an older goal saves as it was
			if (goal.from() != Goal.UNKNOWN) g.addProperty("from", goal.from());
			// 0.30.0-alpha.73, power accessories only
			if (goal.gems() != null) {
				JsonArray gems = new JsonArray();
				goal.gems().forEach(gems::add);
				g.add("gems", gems);
			}
			root.add("goal", g);
		}
		// progression slice 7, older code keeps it as an unknown key
		if (!trees.isEmpty()) {
			JsonObject t = new JsonObject();
			trees.forEach((name, tree) -> {
				JsonObject o = new JsonObject();
				o.addProperty("shaft", tree.shaft());
				o.addProperty("outside", tree.outside());
				o.add("perks", perksJson(tree.perks()));
				// 12-14, only once seen
				if (tree.top() > 0) o.addProperty("top", tree.top());
				if (tree.bottom() > 0) o.addProperty("bottom", tree.bottom());
				t.add(name, o);
			});
			root.add("trees", t);
		}
		// progression slice 8, older code keeps them as unknown keys
		if (!loadouts.isEmpty()) {
			JsonObject l = new JsonObject();
			loadouts.forEach((name, loadout) -> {
				JsonObject o = new JsonObject();
				o.addProperty("at", loadout.at());
				loadoutJson(o, loadout);
				l.add(name, o);
			});
			root.add("loadouts", l);
		}
		if (!loadoutPlace.isEmpty()) {
			JsonObject lp = new JsonObject();
			loadoutPlace.forEach((place, placed) -> {
				JsonObject o = new JsonObject();
				o.addProperty("at", placed.at());
				o.addProperty("name", placed.name());
				lp.add(place, o);
			});
			root.add("loadout_place", lp);
		}
		if (loadoutsRead > 0) root.addProperty("loadouts_read", loadoutsRead);
		// 12-14, the Attribute Menu. older code keeps it as an unknown key
		levelsJson(root, "attributes", attributes);
		// 12-15, skyblock leveling. older code keeps them as unknown keys
		levelsJson(root, "essence", essence);
		levelsJson(root, "consumed", consumed);
		// 0.30.0-alpha.78, older code keeps it as an unknown key
		if (hotm != null) {
			JsonObject h = new JsonObject();
			h.addProperty("at", hotm.at());
			h.addProperty("unlocked", hotm.unlocked());
			h.addProperty("locked", hotm.locked());
			root.add("hotm", h);
		}
		// 0.30.0-alpha.71, the numbering of the tiers in marks + goal (Upgrades.FORMAT). none saved = nothing to number
		if (!marks.isEmpty() || goal != null) root.addProperty("tiers", Upgrades.FORMAT);
		// 0.30.0-alpha.87, only when true. older code keeps it as an unknown key
		if (synced) root.addProperty("synced", true);
		for (Map.Entry<String, JsonElement> e : unknown.entrySet()) root.add(e.getKey(), e.getValue().deepCopy());
		return root;
	}

	private static void pageJson(JsonObject o, Page page) {
		o.addProperty("of", page.of());
		JsonArray items = new JsonArray();
		for (Item i : page.items()) {
			JsonObject io = new JsonObject();
			item(io, i);
			items.add(io);
		}
		o.add("items", items);
	}

	private static void levelsJson(JsonObject root, String key, Map<String, Attribute> all) {
		if (all.isEmpty()) return;
		JsonObject out = new JsonObject();
		all.forEach((name, a) -> {
			JsonObject o = new JsonObject();
			o.addProperty("at", a.at());
			o.addProperty("level", a.level());
			out.add(name, o);
		});
		root.add(key, out);
	}

	private static void levels(JsonObject root, String key, Map<String, Attribute> into) {
		for (Map.Entry<String, JsonElement> e : obj(root, key).entrySet()) {
			JsonObject o = e.getValue().getAsJsonObject();
			into.put(e.getKey(), new Attribute(o.get("at").getAsLong(), o.get("level").getAsInt()));
		}
	}

	// tree only when there is one, set: a slot w/o data was seen empty
	private static void loadoutJson(JsonObject o, Loadout l) {
		if (l.tree() != null) o.addProperty("tree", l.tree());
		JsonObject set = new JsonObject();
		l.set().forEach((slot, item) -> {
			JsonObject io = new JsonObject();
			if (item != null) item(io, item);
			set.add(slot, io);
		});
		o.add("set", set);
	}

	// next last, only when there is one (slice 7)
	private static JsonObject perksJson(Map<String, Perk> perks) {
		JsonObject k = new JsonObject();
		perks.forEach((name, perk) -> {
			JsonObject o = new JsonObject();
			o.addProperty("at", perk.at());
			o.addProperty("level", perk.level());
			o.addProperty("max", perk.max());
			o.addProperty("enabled", perk.enabled());
			if (perk.next() > 0) o.addProperty("next", perk.next());
			k.add(name, o);
		});
		return k;
	}

	private static Map<String, Perk> perks(JsonObject k) {
		Map<String, Perk> out = new LinkedHashMap<>();
		for (Map.Entry<String, JsonElement> e : k.entrySet()) {
			JsonObject o = e.getValue().getAsJsonObject();
			out.put(e.getKey(), new Perk(o.get("at").getAsLong(), o.get("level").getAsInt(), o.get("max").getAsInt(), o.get("enabled").getAsBoolean(),
					o.has("next") ? o.get("next").getAsInt() : 0));
		}
		return out;
	}

	private static void item(JsonObject o, Item item) {
		o.addProperty("name", item.name());
		o.add("data", item.data().deepCopy());
	}

	// throws on a broken file (SmallFile moves it aside)
	public static Gear fromJson(String raw) {
		JsonObject root = JsonParser.parseString(raw).getAsJsonObject();
		Gear g = new Gear();
		for (Map.Entry<String, JsonElement> e : obj(root, "slots").entrySet()) {
			JsonObject o = e.getValue().getAsJsonObject();
			g.slots.put(e.getKey(), new Seen(o.get("at").getAsLong(), o.has("data") ? item(o) : null));
		}
		for (Map.Entry<String, JsonElement> e : obj(root, "pages").entrySet()) {
			Map<Integer, Page> all = new LinkedHashMap<>();
			for (Map.Entry<String, JsonElement> pe : e.getValue().getAsJsonObject().entrySet()) {
				JsonObject o = pe.getValue().getAsJsonObject();
				List<Item> items = new ArrayList<>();
				for (JsonElement i : o.getAsJsonArray("items")) items.add(item(i.getAsJsonObject()));
				all.put(Integer.parseInt(pe.getKey()), new Page(o.get("at").getAsLong(), o.get("of").getAsInt(), List.copyOf(items)));
			}
			g.pages.put(e.getKey(), all);
		}
		g.perks.putAll(perks(obj(root, "perks")));
		if (root.get("hotm") instanceof JsonObject h) g.hotm = new Hotm(h.get("at").getAsLong(), h.get("unlocked").getAsInt(), h.get("locked").getAsInt());
		for (Map.Entry<String, JsonElement> e : obj(root, "active_pet").entrySet()) {
			JsonObject o = e.getValue().getAsJsonObject();
			g.activePets.put(e.getKey(), new Pet(o.get("at").getAsLong(), o.get("name").getAsString(), o.get("level").getAsInt()));
		}
		for (Map.Entry<String, JsonElement> e : obj(root, "marks").entrySet()) {
			JsonObject o = e.getValue().getAsJsonObject();
			g.marks.put(e.getKey(), new Mark(o.get("at").getAsLong(), o.get("tier").getAsInt()));
		}
		int tiers = root.has("tiers") ? root.get("tiers").getAsInt() : 1;
		// a goal w/o its keys is no goal
		if (root.get("goal") instanceof JsonObject o && o.has("id") && o.has("tier") && o.has("set_at")) {
			g.goal = new Goal(o.get("id").getAsString(), o.get("tier").getAsInt(), o.get("set_at").getAsLong(),
					o.has("saved") ? o.get("saved").getAsDouble() : 0, o.has("reached") && o.get("reached").getAsBoolean(),
					o.has("from") ? o.get("from").getAsInt() : Goal.UNKNOWN, goalGems(o));
		}
		if (tiers < Upgrades.FORMAT) g.renumber(Upgrades.defaults(), tiers);
		for (Map.Entry<String, JsonElement> e : obj(root, "trees").entrySet()) {
			JsonObject o = e.getValue().getAsJsonObject();
			g.trees.put(e.getKey(), new Tree(o.get("shaft").getAsLong(), o.get("outside").getAsLong(), Collections.unmodifiableMap(perks(obj(o, "perks"))),
					o.has("top") ? o.get("top").getAsLong() : 0, o.has("bottom") ? o.get("bottom").getAsLong() : 0));
		}
		for (Map.Entry<String, JsonElement> e : obj(root, "loadouts").entrySet()) {
			JsonObject o = e.getValue().getAsJsonObject();
			Map<String, Item> set = new LinkedHashMap<>();
			for (Map.Entry<String, JsonElement> se : obj(o, "set").entrySet()) {
				JsonObject io = se.getValue().getAsJsonObject();
				set.put(se.getKey(), io.has("data") ? item(io) : null);
			}
			g.loadouts.put(e.getKey(), new Loadout(o.get("at").getAsLong(), Collections.unmodifiableMap(set), o.has("tree") ? o.get("tree").getAsString() : null));
		}
		for (Map.Entry<String, JsonElement> e : obj(root, "loadout_place").entrySet()) {
			JsonObject o = e.getValue().getAsJsonObject();
			g.loadoutPlace.put(e.getKey(), new Placed(o.get("at").getAsLong(), o.get("name").getAsString()));
		}
		if (root.has("loadouts_read")) g.loadoutsRead = root.get("loadouts_read").getAsLong();
		// older files: a mark or goal only comes from the tab, so not their first time
		g.synced = root.has("synced") ? root.get("synced").getAsBoolean() : !g.marks.isEmpty() || g.goal != null;
		levels(root, "attributes", g.attributes);
		levels(root, "essence", g.essence);
		levels(root, "consumed", g.consumed);
		for (Map.Entry<String, JsonElement> e : root.entrySet()) {
			if (!KNOWN.contains(e.getKey())) g.unknown.add(e.getKey(), e.getValue().deepCopy());
		}
		return g;
	}

	// saved b4 rungs came in at the bottom: a tier is that many higher now
	private void renumber(Upgrades all, int from) {
		marks.replaceAll((id, m) -> new Mark(m.at(), moved(all, from, id, m.tier())));
		if (goal != null) {
			goal = new Goal(goal.id(), moved(all, from, goal.id(), goal.tier()), goal.setAt(), goal.saved(), goal.reached(), moved(all, from, goal.id(), goal.from()), goal.gems());
		}
	}

	private static int moved(Upgrades all, int from, String id, int tier) {
		Upgrades.Upgrade u = all.get(id);
		return u == null || tier < 0 || from >= u.addedIn() ? tier : tier + u.added();
	}

	private static List<String> goalGems(JsonObject goal) {
		if (!(goal.get("gems") instanceof JsonArray a)) return null;
		List<String> out = new ArrayList<>();
		for (JsonElement e : a) out.add(e.getAsString());
		return List.copyOf(out);
	}

	private static JsonObject obj(JsonObject root, String key) {
		return root.has(key) ? root.getAsJsonObject(key) : new JsonObject();
	}

	private static Item item(JsonObject o) {
		JsonObject data = o.getAsJsonObject("data");
		if (data == null || !data.has("id")) throw new IllegalArgumentException("item w/o id: " + o);
		return new Item(o.get("name").getAsString(), data);
	}
}
