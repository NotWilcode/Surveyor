package dev.skysurveyor.hotm;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import net.fabricmc.loader.api.FabricLoader;

/**
 * All Heart of the Mountain rules and saved progress. No Minecraft rendering code in here,
 * so this class can later move to a server-side mod almost unchanged.
 *
 * Perk definitions come from hotm_perks.json (same format the web editor exports).
 * If config/hotm_perks.json exists it is used instead of the one bundled in the jar.
 * Progress is saved to config/hotm.json.
 */
public final class HotmData {
	/** kind: 'm' = Mithril, 'g' = Gemstone, 'c' = Glacite. */
	public record Cost(char kind, long amount) {}

	public static final class Perk {
		public int id, tier, col, max, tpl;
		public String name, txt, stat = "", unit = "";
		public double exp, mult = 1, base, per;
		public double ybase, yper; // second value (y) = ybase + yper * level
		public double offset = 1;  // cost to reach level n = floor((n + offset)^exp * mult)
		public boolean ability, core;
		public List<Cost> costs; // explicit per-level costs (null = use the formula)
	}

	/** One summed line in the stats sidebar. */
	public record Stat(String name, String unit, double value) {}

	public record Totals(int tokens, long mithril, long gemstone, long glacite) {}

	public static final HotmData INSTANCE = new HotmData();

	public final List<Perk> perks = new ArrayList<>();
	private final char[] tierKind = new char[11]; // 1..10
	private final Map<Integer, Integer> levels = new HashMap<>();
	private final Set<Integer> off = new HashSet<>(); // perks switched off (stats disabled, still bridge the tree)
	public int baseTokens = 20; // tokens you always have; Core of the Mountain levels above 5 add 1 each
	public int hotmTier = 10; // tiers above this are locked
	public int active = -1;   // id of the active ability, -1 = none
	private boolean bordered;
	private Path saveFile;

	private HotmData() {}

	// ---------------------------------------------------------------- loading

	public void load() {
		Path cfg = FabricLoader.getInstance().getConfigDir();
		saveFile = cfg.resolve("hotm.json");
		Path override = cfg.resolve("hotm_perks.json");
		try {
			if (Files.exists(override)) {
				try (Reader r = Files.newBufferedReader(override, StandardCharsets.UTF_8)) {
					readPerks(r);
				}
			} else {
				try (InputStream in = HotmData.class.getResourceAsStream("/assets/hotm/hotm_perks.json")) {
					readPerks(new InputStreamReader(in, StandardCharsets.UTF_8));
				}
			}
		} catch (Exception e) {
			throw new IllegalStateException("Could not read hotm_perks.json", e);
		}
		loadProgress();
		loadPresets();
	}

	private void readPerks(Reader reader) {
		JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
		if (root.has("baseTokens")) baseTokens = root.get("baseTokens").getAsInt();
		for (JsonElement e : root.getAsJsonArray("tiers")) {
			JsonObject t = e.getAsJsonObject();
			tierKind[t.get("n").getAsInt()] = t.get("k").getAsString().charAt(0);
		}
		perks.clear();
		for (JsonElement e : root.getAsJsonArray("perks")) {
			Perk p = parse(e.getAsJsonObject());
			if (p != null) perks.add(p);
		}
	}

	private static Perk parse(JsonObject o) {
		if (!o.has("col") || o.get("col").isJsonNull()) return null; // perk without a slot
		Perk p = new Perk();
		p.id = o.get("id").getAsInt();
		p.tier = o.get("tier").getAsInt();
		p.col = o.get("col").getAsInt();
		p.name = o.get("name").getAsString();
		p.max = o.get("max").getAsInt();
		p.exp = num(o, "exp", 0);
		p.mult = num(o, "mult", 1);
		if (p.mult == 0) p.mult = 1;
		p.base = num(o, "base", 0);
		p.per = num(o, "per", 0);
		p.ybase = num(o, "ybase", 0);
		p.yper = num(o, "yper", 0);
		p.offset = num(o, "costOff", 1);
		p.tpl = (int) num(o, "tpl", 0);
		p.txt = o.has("txt") ? o.get("txt").getAsString() : "";
		p.stat = o.has("stat") && !o.get("stat").isJsonNull() ? o.get("stat").getAsString() : "";
		p.unit = o.has("unit") && !o.get("unit").isJsonNull() ? o.get("unit").getAsString() : "";
		p.ability = flag(o, "ab");
		p.core = flag(o, "core");
		if (o.has("costs") && o.get("costs").isJsonArray()) {
			p.costs = new ArrayList<>();
			for (JsonElement c : o.getAsJsonArray("costs")) {
				JsonArray a = c.getAsJsonArray();
				p.costs.add(new Cost(a.get(0).getAsString().charAt(0), a.get(1).getAsLong()));
			}
		}
		return p;
	}

	private static double num(JsonObject o, String key, double def) {
		JsonElement e = o.get(key);
		return (e == null || e.isJsonNull()) ? def : e.getAsDouble();
	}

	private static boolean flag(JsonObject o, String key) {
		JsonElement e = o.get(key);
		if (e == null || e.isJsonNull()) return false;
		JsonPrimitive p = e.getAsJsonPrimitive();
		return p.isBoolean() ? p.getAsBoolean() : p.getAsDouble() != 0;
	}

	// ------------------------------------------------------------------ rules

	public int level(Perk p) {
		return levels.getOrDefault(p.id, 0);
	}

	public char kindOfTier(int tier) {
		return tierKind[tier];
	}

	/** Powder (or free) cost to reach level n. Level 1 of a normal perk costs powder 0 (just the unlock token). */
	public Cost cost(Perk p, int n) {
		if (p.costs != null && n - 1 < p.costs.size()) return p.costs.get(n - 1);
		long amount = (p.exp > 0 && n >= 2) ? (long) Math.floor(Math.pow(n + p.offset, p.exp) * p.mult) : 0;
		return new Cost(kindOfTier(p.tier), amount);
	}

	/** Tokens needed to go from level l to l + 1. */
	public int tokensNeeded(Perk p, int l) {
		if (p.costs != null) return 0;
		if (p.tpl > 0) return p.tpl;
		return l == 0 ? 1 : 0;
	}

	public int tokensUsed() {
		int t = 0;
		for (Perk p : perks) {
			int l = level(p);
			if (p.costs != null) continue;
			t += p.tpl > 0 ? l * p.tpl : (l > 0 ? 1 : 0);
		}
		return t;
	}

	public Totals totals() {
		long m = 0, g = 0, c = 0;
		for (Perk p : perks) {
			int l = level(p);
			for (int n = 1; n <= l; n++) {
				Cost cost = cost(p, n);
				switch (cost.kind()) {
					case 'm' -> m += cost.amount();
					case 'g' -> g += cost.amount();
					default -> c += cost.amount();
				}
			}
		}
		return new Totals(tokensUsed(), m, g, c);
	}

	public Perk core() {
		for (Perk p : perks) if (p.core) return p;
		return null;
	}

	/** 20 base tokens, plus 1 for each Core of the Mountain level above 5 (max 25 at level 10). */
	public int tokenCap() {
		Perk c = core();
		int l = c == null ? 0 : level(c);
		return baseTokens + Math.max(0, l - 5);
	}

	public void setHotmTier(int tier) {
		hotmTier = Math.max(1, Math.min(10, tier));
		save();
	}

	public boolean isOff(Perk p) {
		return off.contains(p.id);
	}

	/** Right click: switch a perk off (no stats, shows as redstone, still counts as unlocked for connecting). */
	public void toggleOff(Perk p) {
		if (p.core || level(p) < 1) return;
		if (p.ability) { // abilities just get deactivated
			if (active == p.id) active = -1;
		} else if (!off.remove(p.id)) {
			off.add(p.id);
		}
		save();
	}

	/** All stats you currently gain, summed over every unlocked perk that is switched on. */
	public java.util.List<Stat> stats() {
		Map<String, double[]> sum = new TreeMap<>();
		Map<String, String> units = new HashMap<>();
		for (Perk p : perks) {
			int l = level(p);
			if (l < 1 || off.contains(p.id) || p.stat.isEmpty()) continue;
			for (String name : p.stat.split("\\|")) {
				name = name.trim();
				double v = p.base + p.per * l;
				if (name.endsWith(":y")) { // "Stat Name:y" uses the second value
					name = name.substring(0, name.length() - 2).trim();
					v = p.ybase + p.yper * l;
				}
				sum.computeIfAbsent(name, k -> new double[1])[0] += v;
				units.putIfAbsent(name, p.unit);
			}
		}
		java.util.List<Stat> out = new ArrayList<>();
		sum.forEach((k, v) -> out.add(new Stat(k, units.get(k), v[0])));
		return out;
	}

	public boolean locked(Perk p) {
		return p.tier > hotmTier;
	}

	public boolean isBordered() {
		return bordered;
	}

	public void setBordered(boolean bordered) {
		this.bordered = bordered;
		save();
	}

	public Perk perkAt(int tier, int col) {
		for (Perk q : perks) if (q.tier == tier && q.col == col) return q;
		return null;
	}

	/**
	 * Tree rule: tier 1 is the root. Any other perk can only be unlocked when a perk directly next to it
	 * (below, above, left or right) is already unlocked, so everything stays connected down to tier 1.
	 */
	public boolean connected(Perk p) {
		if (p.tier == 1 || p.core) return true; // the Core only needs its HOTM tier, not a connection (but it bridges others)
		int[][] around = {{p.tier - 1, p.col}, {p.tier + 1, p.col}, {p.tier, p.col - 1}, {p.tier, p.col + 1}};
		for (int[] a : around) {
			Perk q = perkAt(a[0], a[1]);
			if (q != null && level(q) >= 1) return true; // the Core counts: it bridges the tree
		}
		return false;
	}

	public boolean canLevelUp(Perk p) {
		int l = level(p);
		if (locked(p) || l >= p.max) return false;
		if (l == 0 && !connected(p)) return false;
		return tokensUsed() + tokensNeeded(p, l) <= tokenCap();
	}

	public boolean levelUp(Perk p) {
		if (!canLevelUp(p)) return false;
		levels.put(p.id, level(p) + 1);
		if (p.ability && active < 0) active = p.id;
		save();
		return true;
	}

	public boolean levelDown(Perk p) {
		int l = level(p);
		if (l <= 0) return false;
		if (l == 1) {
			levels.remove(p.id);
			off.remove(p.id);
			if (active == p.id) active = -1;
		} else {
			levels.put(p.id, l - 1);
		}
		pruneDisconnected();
		save();
		return true;
	}

	public void maxLevel(Perk p) {
		if (locked(p) || p.max <= level(p)) return;
		while (level(p) < p.max && levelUp(p)) {
			// levelUp preserves normal progression and token limits
		}
	}

	public void importRealState(int tier, Map<Integer, Integer> realLevels, Set<Integer> realOff, int realActive) {
		// Captures can contain only the currently visible tiers. Do not prune an incomplete tree
		// or reject it based on tokens/Core levels that may be outside the captured window.
		hotmTier = Math.max(1, Math.min(10, tier));
		levels.clear();
		levels.putAll(realLevels);
		off.clear();
		off.addAll(realOff);
		active = realActive;
		save();
	}

	public Map<Integer, Integer> levelsSnapshot() {
		return new HashMap<>(levels);
	}

	public Set<Integer> offSnapshot() {
		return new HashSet<>(off);
	}

	public void toggleActive(Perk p) {
		if (!p.ability || level(p) < 1) return;
		active = (active == p.id) ? -1 : p.id;
		save();
	}

	private Perk idToPerk(int id) {
		for (Perk p : perks) if (p.id == id) return p;
		return perks.get(0);
	}

	public void reset() {
		off.clear();
		levels.clear();
		active = -1;
		save();
	}

	public String effect(Perk p, int level) {
		String x = fmt(p.base + p.per * level);
		String y = fmt(p.ybase + p.yper * level);
		return p.txt.replace("{v}", x).replace("{x}", x).replace("{y}", y);
	}

	public static String fmt(double v) {
		return new BigDecimal(v).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
	}

	// ---------------------------------------------------------- import / export

	public Path treeFile() {
		return FabricLoader.getInstance().getConfigDir().resolve("hotm_tree.txt");
	}

	private java.util.List<Perk> sortedPerks() {
		java.util.List<Perk> list = new ArrayList<>(perks);
		list.sort((a, b) -> a.tier != b.tier ? Integer.compare(a.tier, b.tier) : Integer.compare(a.col, b.col));
		return list;
	}

	/**
	 * Compact tree code: "H1" + url-safe base64 of [hotmTier, activeIndex+1, perkCount, then one varint per perk
	 * = level*2 + off], perks ordered bottom to top, left to right. The web page uses the identical format.
	 */
	public String exportCode() {
		java.util.List<Perk> sorted = sortedPerks();
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		int act = 0;
		for (int i = 0; i < sorted.size(); i++) if (sorted.get(i).id == active) act = i + 1;
		out.write(hotmTier);
		out.write(act);
		out.write(Math.min(255, sorted.size()));
		for (Perk p : sorted) {
			int v = level(p) * 2 + (off.contains(p.id) ? 1 : 0);
			while (v >= 128) {
				out.write((v & 127) | 128);
				v >>>= 7;
			}
			out.write(v);
		}
		return "H1" + Base64.getUrlEncoder().withoutPadding().encodeToString(out.toByteArray());
	}

	private record Decoded(int tier, int activeId, Map<Integer, Integer> levels, Set<Integer> off, String error) {
		static Decoded fail(String message) {
			return new Decoded(0, -1, null, null, message);
		}
	}

	private Decoded decode(String code) {
		if (code == null) return Decoded.fail("Nothing to import.");
		code = code.replaceAll("\\s+", "");
		if (!code.startsWith("H1")) return Decoded.fail("That is not a tree code.");
		byte[] b;
		try {
			b = Base64.getUrlDecoder().decode(code.substring(2));
		} catch (IllegalArgumentException e) {
			return Decoded.fail("That code is damaged.");
		}
		java.util.List<Perk> sorted = sortedPerks();
		if (b.length < 3) return Decoded.fail("That code is too short.");
		int tier = b[0] & 255, act = b[1] & 255, count = b[2] & 255;
		if (tier < 1 || tier > 10) return Decoded.fail("That code is damaged.");
		if (count != Math.min(255, sorted.size())) {
			return Decoded.fail("That tree has a different perk layout (" + count + " perks, you have " + sorted.size() + ").");
		}
		Map<Integer, Integer> newLevels = new HashMap<>();
		Set<Integer> newOff = new HashSet<>();
		int pos = 3;
		for (Perk p : sorted) {
			int v = 0, shift = 0;
			while (true) {
				if (pos >= b.length || shift > 21) return Decoded.fail("That code is damaged.");
				int by = b[pos++] & 255;
				v |= (by & 127) << shift;
				shift += 7;
				if ((by & 128) == 0) break;
			}
			int l = v >> 1;
			if (l > p.max) return Decoded.fail("That code has a level too high for " + p.name + ".");
			if (l > 0) {
				newLevels.put(p.id, l);
				if ((v & 1) != 0) newOff.add(p.id);
			}
		}
		int activeId = (act >= 1 && act <= sorted.size()) ? sorted.get(act - 1).id : -1;
		return new Decoded(tier, activeId, newLevels, newOff, null);
	}

	/** Short summary of a tree code for the save slot lists, or null for an empty code. */
	public String describe(String code) {
		if (code == null || code.isBlank()) return null;
		Decoded dec = decode(code);
		if (dec.error() != null) return "unreadable";
		int tokens = 0;
		for (Perk p : perks) {
			int l = dec.levels().getOrDefault(p.id, 0);
			if (l > 0 && p.costs == null) tokens += p.tpl > 0 ? l * p.tpl : 1;
		}
		return dec.levels().size() + " perks, " + tokens + " tokens";
	}

	/** Returns null on success, otherwise a message saying what is wrong. Nothing changes on failure. */
	public String importCode(String code) {
		Decoded dec = decode(code);
		if (dec.error() != null) return dec.error();
		Map<Integer, Integer> oldLevels = new HashMap<>(levels);
		Set<Integer> oldOff = new HashSet<>(off);
		int oldTier = hotmTier, oldActive = active;
		levels.clear();
		levels.putAll(dec.levels());
		off.clear();
		off.addAll(dec.off());
		hotmTier = dec.tier();
		active = dec.activeId();
		levels.keySet().removeIf(id -> idToPerk(id).tier > hotmTier); // perks above the imported HOTM tier are not allowed
		pruneDisconnected();
		Perk a = null;
		for (Perk p : perks) if (p.id == active) a = p;
		if (a == null || level(a) < 1) active = -1;
		if (tokensUsed() > tokenCap()) {
			levels.clear(); levels.putAll(oldLevels);
			off.clear(); off.addAll(oldOff);
			hotmTier = oldTier; active = oldActive;
			return "That tree needs more tokens than its Core level gives.";
		}
		save();
		return null;
	}

	// ------------------------------------------------- save slots (per player)

	public static final int SLOT_COUNT = 1;
	private final java.util.List<String> slots = new java.util.ArrayList<>(java.util.List.of(""));
	private final java.util.List<String> slotNames = new java.util.ArrayList<>(java.util.List.of(""));
	private String playerKey = "local";
	private boolean slotsLoaded;

	/** Selects whose save slots are used (the player's UUID). Slots live in config/hotm/saves-<uuid>.json. */
	public void setPlayer(String key) {
		if (slotsLoaded && key.equals(playerKey)) return;
		playerKey = key;
		slotsLoaded = true;
		loadSlots();
	}

	private Path slotFile() {
		return FabricLoader.getInstance().getConfigDir().resolve("hotm").resolve("saves-" + playerKey + ".json");
	}

	private void loadSlots() {
		slots.clear();
		slotNames.clear();
		Path f = slotFile();
		if (!Files.exists(f)) {
			slots.add("");
			slotNames.add("");
			return;
		}
		try (Reader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
			JsonObject root = JsonParser.parseReader(r).getAsJsonObject();
			JsonArray a = root.getAsJsonArray("slots");
			if (a == null || a.isEmpty()) {
				slots.add("");
			} else {
				for (JsonElement code : a) slots.add(code.getAsString());
			}
			if (root.has("names")) {
				JsonArray n = root.getAsJsonArray("names");
				for (int i = 0; i < slots.size(); i++) slotNames.add(i < n.size() ? n.get(i).getAsString() : "");
			}
			while (slotNames.size() < slots.size()) slotNames.add("");
		} catch (Exception ignored) {
			slots.clear();
			slotNames.clear();
			slots.add("");
			slotNames.add("");
		}
	}

	public String slotCode(int i) {
		return i >= 0 && i < slots.size() ? slots.get(i) : "";
	}

	public int slotCount() {
		return slots.size();
	}

	public void saveSlot(int i) {
		while (slots.size() <= i) {
			slots.add("");
			slotNames.add("");
		}
		slots.set(i, exportCode());
		if (i == slots.size() - 1) {
			slots.add("");
			slotNames.add("");
		}
		writeSlots();
	}

	public boolean deleteSlot(int i) {
		if (i < 0 || i >= slots.size() - 1 || slots.get(i).isEmpty()) return false;
		slots.remove(i);
		slotNames.remove(i);
		writeSlots();
		return true;
	}

	public String slotName(int i) {
		if (i < 0) return "Slot 1";
		if (i >= slotNames.size()) return "Slot " + (i + 1);
		return slotNames.get(i).isEmpty() ? "Slot " + (i + 1) : slotNames.get(i);
	}

	public void setSlotName(int i, String name) {
		while (slotNames.size() <= i) slotNames.add("");
		slotNames.set(i, cleanName(name, ""));
		writeSlots();
	}

	/** Trims a typed name and caps it at 20 characters. */
	public static String cleanName(String name, String fallback) {
		String n = name == null ? "" : name.trim();
		if (n.length() > 20) n = n.substring(0, 20).trim();
		return n.isEmpty() ? fallback : n;
	}

	private void writeSlots() {
		JsonArray a = new JsonArray();
		for (String code : slots) a.add(code);
		JsonArray n = new JsonArray();
		for (String name : slotNames) n.add(name);
		JsonObject o = new JsonObject();
		o.add("slots", a);
		o.add("names", n);
		try {
			Path f = slotFile();
			Files.createDirectories(f.getParent());
			Files.writeString(f, new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(o), StandardCharsets.UTF_8);
		} catch (IOException ignored) {
			// not fatal
		}
	}

	public String loadSlot(int i) {
		if (i < 0 || i >= slots.size() || slots.get(i).isEmpty()) return "That slot is empty.";
		return importCode(slots.get(i));
	}

	// ------------------------------------------- presets (shipped with the mod)

	public static final int PRESET_COUNT = 5;

	public record Preset(String name, String code) {}

	public final List<Preset> presets = new ArrayList<>();

	/** The 5 preset trees ship inside the jar (assets/hotm/presets.json). Players cannot change them in game. */
	private void loadPresets() {
		presets.clear();
		try (InputStream in = HotmData.class.getResourceAsStream("/assets/hotm/presets.json")) {
			if (in != null) {
				JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
				for (JsonElement e : root.getAsJsonArray("presets")) {
					JsonObject o = e.getAsJsonObject();
					String name = o.has("name") ? o.get("name").getAsString() : "Preset " + (presets.size() + 1);
					String code = o.has("code") ? o.get("code").getAsString().trim() : "";
					presets.add(new Preset(name, code));
				}
			}
		} catch (Exception ignored) {
			// fall back to empty presets
		}
		while (presets.size() < PRESET_COUNT) presets.add(new Preset("Preset " + (presets.size() + 1), ""));
		while (presets.size() > PRESET_COUNT) presets.remove(presets.size() - 1);
	}

	public String loadPreset(int i) {
		String code = presets.get(i).code();
		if (code.isEmpty()) return "That preset is empty.";
		return importCode(code);
	}

	// ------------------------------------------------------------ persistence

	private void loadProgress() {
		levels.clear();
		off.clear();
		active = -1;
		if (saveFile == null || !Files.exists(saveFile)) return;
		try (Reader r = Files.newBufferedReader(saveFile, StandardCharsets.UTF_8)) {
			JsonObject o = JsonParser.parseReader(r).getAsJsonObject();
			if (o.has("tier")) hotmTier = Math.max(1, Math.min(10, o.get("tier").getAsInt()));
			if (o.has("bordered")) bordered = o.get("bordered").getAsBoolean();
			if (o.has("active")) active = o.get("active").getAsInt();
			if (o.has("off")) for (JsonElement e : o.getAsJsonArray("off")) off.add(e.getAsInt());
			if (o.has("levels")) {
				for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("levels").entrySet()) {
					int id = Integer.parseInt(e.getKey());
					for (Perk p : perks) {
						if (p.id == id) levels.put(id, Math.max(0, Math.min(p.max, e.getValue().getAsInt())));
					}
				}
			}
		} catch (Exception ignored) {
			// corrupt save: start fresh
		}
		pruneDisconnected();
		Perk a = null;
		for (Perk p : perks) if (p.id == active) a = p;
		if (a == null || level(a) < 1) active = -1;
	}

	/** Drops unlocked perks that no longer connect down to tier 1 (old saves or edited perk files). */
	private void pruneDisconnected() {
		java.util.Set<Integer> ok = new java.util.HashSet<>();
		java.util.ArrayDeque<Perk> queue = new java.util.ArrayDeque<>();
		for (Perk p : perks) {
			if ((p.tier == 1 || p.core) && level(p) >= 1) { // tier 1 and the Core are roots the tree connects through
				ok.add(p.id);
				queue.add(p);
			}
		}
		while (!queue.isEmpty()) {
			Perk p = queue.poll();
			int[][] around = {{p.tier - 1, p.col}, {p.tier + 1, p.col}, {p.tier, p.col - 1}, {p.tier, p.col + 1}};
			for (int[] a : around) {
				Perk q = perkAt(a[0], a[1]);
				if (q != null && level(q) >= 1 && ok.add(q.id)) queue.add(q);
			}
		}
		levels.keySet().removeIf(id -> !ok.contains(id));
		off.removeIf(id -> level(idToPerk(id)) < 1);
	}

	public void save() {
		if (saveFile == null) return;
		JsonObject o = new JsonObject();
		o.addProperty("tier", hotmTier);
		o.addProperty("active", active);
		o.addProperty("bordered", bordered);
		JsonObject lv = new JsonObject();
		for (Map.Entry<Integer, Integer> e : levels.entrySet()) {
			if (e.getValue() > 0) lv.addProperty(String.valueOf(e.getKey()), e.getValue());
		}
		o.add("levels", lv);
		JsonArray offArr = new JsonArray();
		for (int id : off) offArr.add(id);
		o.add("off", offArr);
		Gson gson = new GsonBuilder().setPrettyPrinting().create();
		try {
			Files.writeString(saveFile, gson.toJson(o), StandardCharsets.UTF_8);
		} catch (IOException ignored) {
			// not fatal
		}
	}
}
