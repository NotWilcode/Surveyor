package dev.skysurveyor.progression;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.progression.Owned.Place;
import dev.skysurveyor.progression.Owned.State;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

// progression slice 8: the send path, the Menus fold, the in-menu guide, the Loadouts reader
// loadouts fixture: nicks (1/3) Loadouts, log 2026-12-10_20-12-04, uuids + timestamps out
class MenuScanTest {
	private static final TextPatterns PATTERNS = TextPatterns.defaults();
	private static final GearText TEXT = new GearText(PATTERNS, Upgrades.defaults());
	private static final long NOW = 1_800_000_000_000L;
	private static final long HOUR = 60 * 60 * 1000L;
	private static final long DAY = 24 * HOUR;

	// send path

	// a new command must show up here first
	@Test
	void commandsArePinned() {
		Map<String, String> all = new LinkedHashMap<>();
		List<String> confirmed = new ArrayList<>();
		List<String> sendable = new ArrayList<>();
		for (Menu m : Menu.values()) {
			all.put(m.name(), m.command());
			if (m.confirmed) confirmed.add(m.command());
			if (m.confirmed && m.read) sendable.add(m.command());
		}
		assertEquals(Map.of("STATS", "stats", "PETS", "pets", "ACCESSORIES", "accessories", "HOTM", "hotm", "LOADOUTS", "loadouts", "ATTRIBUTES", "attributemenu", "LEVELS", "levels"), all);
		// nick 12-12. levels 12-15, named in the menus own lore
		assertEquals(List.of("stats", "pets", "accessories", "hotm", "loadouts", "attributemenu", "levels"), confirmed);
		// attributemenu got its reader 12-14, levels 12-15
		assertEquals(List.of("stats", "pets", "accessories", "hotm", "loadouts", "attributemenu", "levels"), sendable);
		for (Menu m : Menu.values()) assertTrue(m.command().matches("[a-z]+"), m.name());
	}

	// no reader, no send, even when confirmed
	@Test
	void gateNoReaderNever() {
		MenuGate gate = new MenuGate();
		for (Menu m : Menu.values()) {
			if (!m.read) assertEquals(MenuGate.No.NO_READER, gate.check(m, true, false, NOW), m.name());
		}
		assertNull(gate.check(Menu.HOTM, true, false, NOW));
	}

	@Test
	void gateOnlyOnSkyblock() {
		assertEquals(MenuGate.No.OFF_SKYBLOCK, new MenuGate().check(Menu.PETS, false, false, NOW));
	}

	@Test
	void gateNeverInAContainer() {
		assertEquals(MenuGate.No.CONTAINER_OPEN, new MenuGate().check(Menu.PETS, true, true, NOW));
	}

	// a double click sends once, a refused one doesnt count
	@Test
	void gateOncePerClick() {
		MenuGate gate = new MenuGate();
		assertEquals(MenuGate.No.OFF_SKYBLOCK, gate.check(Menu.PETS, false, false, NOW));
		assertNull(gate.check(Menu.PETS, true, false, NOW));
		assertEquals(MenuGate.No.TOO_SOON, gate.check(Menu.PETS, true, false, NOW + 200));
		assertEquals(MenuGate.No.TOO_SOON, gate.check(Menu.STATS, true, false, NOW + MenuGate.GAP_MILLIS - 1));
		assertNull(gate.check(Menu.STATS, true, false, NOW + MenuGate.GAP_MILLIS));
	}

	// MenuCommands is the only sender, only ProgressionPanel's Open calls it
	@Test
	void oneSender() throws IOException {
		Pattern send = Pattern.compile("sendCommand|sendChat|sendUnattendedCommand|sendUnsignedCommand|Serverbound|connection\\.send\\(|getConnection\\(\\)\\.send|handleContainerInput|handleInventoryMouseClick");
		Pattern open = Pattern.compile("MenuCommands\\.open\\(");
		List<String> senders = new ArrayList<>();
		List<String> openers = new ArrayList<>();
		try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
			for (Path f : files.filter(p -> p.toString().endsWith(".java")).toList()) {
				for (String line : Files.readAllLines(f)) {
					if (line.strip().startsWith("//")) continue;
					if (send.matcher(line).find()) senders.add(f.getFileName().toString());
					if (open.matcher(line).find()) openers.add(f.getFileName().toString());
				}
			}
		}
		assertEquals(List.of("MenuCommands.java"), senders);
		assertEquals(List.of("ProgressionPanel.java"), openers);
	}

	// the Menus fold

	@Test
	void foldStates() {
		Gear gear = new Gear();
		List<MenuList.Row> rows = MenuList.rows(gear, NOW);
		assertEquals(List.of(Menu.STATS, Menu.PETS, Menu.ACCESSORIES, Menu.HOTM, Menu.LOADOUTS, Menu.ATTRIBUTES, Menu.LEVELS), rows.stream().map(MenuList.Row::menu).toList());
		assertTrue(rows.stream().allMatch(r -> r.read(NOW).equals("Not yet")));
		assertEquals(7, MenuList.left(rows));

		gear.slot("menu.cloak", null, NOW - 2 * HOUR);
		gear.page(Gear.PETS, 1, 3, List.of(), NOW);
		gear.loadoutsRead(NOW - 3 * DAY);
		gear.perk("Mining Speed", 50, 0, true, NOW - 40 * DAY);
		rows = MenuList.rows(gear, NOW);
		// not read, then pages missing, then the oldest
		assertEquals(List.of(Menu.ACCESSORIES, Menu.HOTM, Menu.ATTRIBUTES, Menu.LEVELS, Menu.PETS, Menu.LOADOUTS, Menu.STATS), rows.stream().map(MenuList.Row::menu).toList());
		assertEquals(List.of("Not yet", "Not yet", "Not yet", "Not yet", "1 of 3 pages", "3d ago", "2h ago"), rows.stream().map(r -> r.read(NOW)).toList());
		assertEquals(5, MenuList.left(rows));

		for (int p = 2; p <= 3; p++) gear.page(Gear.PETS, p, 3, List.of(), NOW - HOUR);
		MenuList.Row pets = MenuList.row(gear, Menu.PETS, NOW);
		// as old as its oldest page
		assertEquals(MenuList.State.READ, pets.state());
		assertEquals("1h ago", pets.read(NOW));
		// a search page never makes it whole
		Gear search = new Gear();
		search.page(Gear.ACCESSORIES, 0, 0, List.of(), NOW);
		assertEquals("Not yet", MenuList.row(search, Menu.ACCESSORIES, NOW).read(NOW));
	}

	// the menu opens on tiers 1 to 5, the rest needs Scroll Up (log 2026-12-14_10-09-31)
	@Test
	void hotmNeedsBothEnds() {
		Gear gear = new Gear();
		OwnedTest.feed(gear, OwnedTest.screen("Heart of the Mountain", "2026-12-14"), NOW - 2 * HOUR);
		MenuList.Row row = MenuList.row(gear, Menu.HOTM, NOW);
		assertEquals(MenuList.State.PAGES, row.state());
		assertEquals("1 of 2 pages", row.read(NOW));
		assertNull(gear.trees(NOW).perks().get("crystaline").get("Crystalline"));
		OwnedTest.feed(gear, top(), NOW - HOUR);
		// as old as the older end
		assertEquals("2h ago", MenuList.row(gear, Menu.HOTM, NOW).read(NOW));
		Map<String, Gear.Perk> perks = gear.trees(NOW).perks().get("crystaline");
		assertEquals(50, perks.get("Mining Speed").level());
		assertEquals(50, perks.get("Crystalline").level());
		// mid scroll the arrow is gone but the tiers are the same (log 2026-12-14_10-09-31 t=52389): no top
		Gear mid = new Gear();
		OwnedTest.feed(mid, midScroll(), NOW);
		assertEquals("1 of 2 pages", MenuList.row(mid, Menu.HOTM, NOW).read(NOW));
		assertTrue(mid.hotmEnds(NOW)[1] > 0);
		assertEquals(0, mid.hotmEnds(NOW)[0]);
		// a tree from before 12-14 has no ends
		Gear old = Gear.fromJson("{\"trees\": {\"crystaline\": {\"shaft\": 0, \"outside\": " + (NOW - HOUR) + ", \"perks\": {}}}}");
		assertEquals("Not yet", MenuList.row(old, Menu.HOTM, NOW).read(NOW));
	}

	// the bottom view w/o its Scroll Up, like the frame mid scroll
	private static JsonObject midScroll() {
		JsonObject e = OwnedTest.screen("Heart of the Mountain", "2026-12-14").deepCopy();
		JsonArray rest = new JsonArray();
		for (var s : e.getAsJsonArray("slots")) {
			if (!TextPatterns.clean(s.getAsJsonObject().get("name").getAsString()).equals("Scroll Up")) rest.add(s);
		}
		e.add("slots", rest);
		return e;
	}

	private static JsonObject top() {
		for (JsonObject e : allScreens("Heart of the Mountain", "2026-12-14")) {
			for (var s : e.getAsJsonArray("slots")) {
				if (TextPatterns.clean(s.getAsJsonObject().get("name").getAsString()).equals("Scroll Down")) return e;
			}
		}
		throw new IllegalStateException("no top view");
	}

	private static List<JsonObject> allScreens(String title, String log) {
		List<JsonObject> out = new ArrayList<>();
		try (var in = MenuScanTest.class.getResourceAsStream("/progression/gear-screens.jsonl")) {
			for (String line : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).split("\n")) {
				if (line.isBlank()) continue;
				JsonObject e = JsonParser.parseString(line).getAsJsonObject();
				if (e.get("type").getAsString().equals("screen") && TextPatterns.clean(e.get("title").getAsString()).equals(title)
						&& e.get("_from").getAsString().startsWith(log)) {
					out.add(e);
				}
			}
		} catch (IOException e) {
			throw new RuntimeException(e);
		}
		return out;
	}

	// pages 2, 9, 10, 12 hold the 7 attributes in upgrades.json (log 2026-12-14_10-09-31, lore cut to Source + level)
	@Test
	void attributeMenuLevels() {
		Gear gear = new Gear();
		for (String page : List.of("(2/12)", "(9/12)", "(10/12)", "(12/12)")) OwnedTest.feed(gear, OwnedTest.screen(page + " Attribute Menu", "2026-12-14"), NOW);
		assertEquals(10, gear.attributes(NOW).get("Miner Zombie").level());
		// locked, no level line
		assertEquals(0, gear.attributes(NOW).get("Nilbog").level());
		Owned owned = Owned.of(Upgrades.defaults(), gear);
		for (String id : List.of("attr_rotten_pickaxe", "attr_fortunate_miner", "attr_pickaxe_cooldown", "attr_deep_technique", "attr_devouring_spread",
				"attr_ultimate_dna", "attr_cold_resistance")) {
			Owned.Answer a = owned.answer(id, Place.SHAFT, NOW);
			assertEquals(State.HAS, a.state(), id);
			assertEquals(9, a.have().tier(), id);
			assertEquals(Gear.ATTRIBUTES, a.from(), id);
		}
		MenuList.Row row = MenuList.row(gear, Menu.ATTRIBUTES, NOW);
		assertEquals("4 of 12 pages", row.read(NOW));
		// a typed level still wins
		gear.mark("attr_rotten_pickaxe", 4, NOW);
		assertEquals(4, Owned.of(Upgrades.defaults(), gear).answer("attr_rotten_pickaxe", Place.SHAFT, NOW).have().tier());
	}

	@Test
	void attributeLockedIsNone() {
		Gear gear = new Gear();
		gear.attribute("Miner Zombie", 0, NOW);
		assertEquals(State.NONE, Owned.of(Upgrades.defaults(), gear).answer("attr_rotten_pickaxe", Place.SHAFT, NOW).state());
	}

	// drills

	// ender chest page 2 w/ his drill + his wisp, log 2026-12-10_20-12-04, uuids out
	@Test
	void drillInStorageCounts() {
		Gear gear = new Gear();
		JsonObject chest = OwnedTest.screen("Ender Chest (2/9)", "2026-12-10");
		assertEquals(List.of("drill.Ender Chest (2/9).DIVAN_DRILL", "deployable.Ender Chest (2/9).WILL_O_WISP"), OwnedTest.feed(gear, chest, NOW));
		Owned owned = Owned.of(Upgrades.defaults(), gear);
		// the wisp was "not seen yet" in that chest (nick 12-15)
		assertEquals(State.HAS, owned.answer("wisp", Place.SHAFT, NOW).state());
		for (Place p : Place.values()) {
			Owned.Answer engine = owned.answer("drill_engine", p, NOW);
			assertEquals("drill.Ender Chest (2/9).DIVAN_DRILL", engine.from(), p.name());
			assertEquals(State.HAS, owned.answer("drill_blue_cheese", p, NOW).state(), p.name());
		}
		// the same items in someone elses menu count for nothing
		Gear other = new Gear();
		JsonObject copy = chest.deepCopy();
		copy.addProperty("title", "§rPlayer1's Profile");
		assertTrue(OwnedTest.feed(other, copy, NOW).isEmpty());
		copy.addProperty("title", "§rBIN Auction View");
		assertTrue(OwnedTest.feed(other, copy, NOW).isEmpty());
		assertTrue(other.drills(NOW).isEmpty());
	}

	// a drill mined w/ in that place wins over storage
	@Test
	void placeDrillFirst() {
		Gear gear = new Gear();
		OwnedTest.feed(gear, OwnedTest.screen("Ender Chest (2/9)", "2026-12-10"), NOW);
		gear.slot("shaft.drill", gear.drills(NOW).values().iterator().next().item(), NOW);
		assertEquals("shaft.drill", Owned.of(Upgrades.defaults(), gear).answer("drill_blue_cheese", Place.SHAFT, NOW).from());
		assertEquals("drill.Ender Chest (2/9).DIVAN_DRILL", Owned.of(Upgrades.defaults(), gear).answer("drill_blue_cheese", Place.TUNNELS, NOW).from());
	}

	// stats + equipment slot 2 = the held item
	@Test
	void drillHeldInStatsMenu() {
		Gear gear = new Gear();
		List<String> changed = OwnedTest.feed(gear, OwnedTest.screen("Stats & Equipment", "2026-12-01"), NOW);
		assertTrue(changed.contains("drill.inventory.DIVAN_DRILL"), changed.toString());
	}

	@Test
	void drillInInventory() {
		Gear gear = new Gear();
		JsonObject chest = OwnedTest.screen("Ender Chest (2/9)", "2026-12-10");
		List<GearText.Slot> inv = new ArrayList<>();
		for (var e : chest.getAsJsonArray("slots")) inv.add(OwnedTest.slot(e.getAsJsonObject(), -1));
		assertEquals(List.of("drill.inventory.DIVAN_DRILL", "deployable.inventory.WILL_O_WISP", "inventory"), TEXT.inventory(gear, inv, NOW));
		// the same again only moves the time
		assertTrue(TEXT.inventory(gear, inv, NOW + 1000).isEmpty());
		assertEquals(NOW + 1000, gear.drills(NOW + 1000).get("drill.inventory.DIVAN_DRILL").at());
	}

	// sold or moved: gone from the place that no longer shows it
	@Test
	void drillGoneWhenNotShown() {
		Gear gear = new Gear();
		JsonObject chest = OwnedTest.screen("Ender Chest (2/9)", "2026-12-10");
		OwnedTest.feed(gear, chest, NOW);
		List<GearText.Slot> inv = new ArrayList<>();
		for (var e : chest.getAsJsonArray("slots")) inv.add(OwnedTest.slot(e.getAsJsonObject(), -1));
		// taken out: one place only
		TEXT.inventory(gear, inv, NOW + 1000);
		assertEquals(List.of("drill.inventory.DIVAN_DRILL"), List.copyOf(gear.drills(NOW + 1000).keySet()));
		// sold: the next read w/o it drops it
		GearText.Slot other = inv.stream().filter(s -> s.custom() == null || !s.custom().has("id") || !TEXT.drill(s)).findFirst().orElseThrow();
		assertEquals(List.of("drill.inventory.DIVAN_DRILL", "deployable.inventory.WILL_O_WISP"), TEXT.inventory(gear, List.of(other), NOW + 2000));
		assertTrue(gear.drills(NOW + 2000).isEmpty());
		assertEquals(State.NOT_SEEN, Owned.of(Upgrades.defaults(), gear).answer("drill_blue_cheese", Place.SHAFT, NOW + 2000).state());
		// put back in the chest, then the page shows it gone
		OwnedTest.feed(gear, chest, NOW + 3000);
		JsonObject empty = chest.deepCopy();
		JsonArray rest = new JsonArray();
		for (var e : chest.getAsJsonArray("slots")) {
			GearText.Slot slot = OwnedTest.slot(e.getAsJsonObject(), -1);
			if (slot.custom() == null || !slot.custom().has("id") || !TEXT.drill(slot)) rest.add(e);
		}
		empty.add("slots", rest);
		assertEquals(List.of("drill.Ender Chest (2/9).DIVAN_DRILL"), OwnedTest.feed(gear, empty, NOW + 4000));
		assertTrue(gear.drills(NOW + 4000).isEmpty());
	}

	// in the menu

	@Test
	void guideTurnsPagesAndGoesBack() {
		MenuGuide guide = new MenuGuide(PATTERNS);
		guide.start(Menu.PETS, NOW);
		// still on the tab, the menu comes a moment later
		assertEquals(MenuGuide.Step.NONE, guide.tick(null, true, NOW + 100));
		assertEquals(MenuGuide.Step.NONE, guide.tick("§r(1/3) Pets", true, NOW + 300));
		MenuGuide.View view = guide.view("§r(1/3) Pets");
		assertEquals("Pets", view.name());
		assertEquals(List.of(new MenuGuide.Page(1, true), new MenuGuide.Page(2, false), new MenuGuide.Page(3, false)), view.pages());
		assertTrue(view.outline());
		assertFalse(view.done());
		guide.tick("§r(2/3) Pets", true, NOW + 1000);
		guide.tick("§r(3/3) Pets", true, NOW + 2000);
		view = guide.view("§r(3/3) Pets");
		assertTrue(view.done());
		assertFalse(view.outline());
		// esc: a moment w/o a screen, then back
		assertEquals(MenuGuide.Step.NONE, guide.tick(null, false, NOW + 3000));
		assertEquals(MenuGuide.Step.BACK, guide.tick(null, false, NOW + 3000 + MenuGuide.CLOSED_MILLIS));
		assertNull(guide.menu());
		assertNull(guide.view("§r(3/3) Pets"));
	}

	@Test
	void guideHotmScrolls() {
		MenuGuide guide = new MenuGuide(PATTERNS);
		guide.start(Menu.HOTM, NOW);
		guide.tick("§rHeart of the Mountain", names(OwnedTest.screen("Heart of the Mountain", "2026-12-14")), true, NOW + 300);
		MenuGuide.View view = guide.view("§rHeart of the Mountain");
		assertEquals(List.of(new MenuGuide.Page(1, true), new MenuGuide.Page(2, false)), view.pages());
		assertTrue(view.outline());
		assertTrue(guide.nextPage("§aScroll Up"));
		assertFalse(guide.nextPage("§aNext Page"));
		guide.tick("§rHeart of the Mountain", names(top()), true, NOW + 1000);
		view = guide.view("§rHeart of the Mountain");
		assertTrue(view.done());
		assertFalse(view.outline());
		// mid scroll: still only the bottom
		MenuGuide mid = new MenuGuide(PATTERNS);
		mid.start(Menu.HOTM, NOW);
		mid.tick("§rHeart of the Mountain", names(midScroll()), true, NOW + 300);
		assertEquals(List.of(new MenuGuide.Page(1, true), new MenuGuide.Page(2, false)), mid.view("§rHeart of the Mountain").pages());
		// contents not in yet: no end counted
		MenuGuide early = new MenuGuide(PATTERNS);
		early.start(Menu.HOTM, NOW);
		early.tick("§rHeart of the Mountain", List.of(), true, NOW + 100);
		assertEquals(List.of(new MenuGuide.Page(1, false), new MenuGuide.Page(2, false)), early.view("§rHeart of the Mountain").pages());
	}

	private static List<String> names(JsonObject screen) {
		List<String> out = new ArrayList<>();
		for (var s : screen.getAsJsonArray("slots")) out.add(s.getAsJsonObject().get("name").getAsString());
		return out;
	}

	// all pets on one page: done at once, back to the tab on close
	@Test
	void guideOnePage() {
		MenuGuide guide = new MenuGuide(PATTERNS);
		guide.start(Menu.PETS, NOW);
		assertEquals(MenuGuide.Step.NONE, guide.tick("§rPets", true, NOW + 300));
		MenuGuide.View view = guide.view("§rPets");
		assertEquals(List.of(), view.pages());
		assertTrue(view.done());
		assertFalse(view.outline());
		guide.tick(null, false, NOW + 1000);
		assertEquals(MenuGuide.Step.BACK, guide.tick(null, false, NOW + 1300));
		// a search on a bag w/ pages isnt a page
		guide.start(Menu.ACCESSORIES, NOW);
		guide.tick("§r(1/6) Accessory Bag", true, NOW + 300);
		guide.tick("§rAccessory Bag", true, NOW + 600);
		assertNull(guide.menu());
	}

	@Test
	void guideNoPanelOnOtherMenus() {
		MenuGuide guide = new MenuGuide(PATTERNS);
		// never started = a menu opened by hand
		assertEquals(MenuGuide.Step.NONE, guide.tick("§r(1/3) Pets", true, NOW));
		assertEquals(MenuGuide.Step.NONE, guide.tick(null, false, NOW + 1000));
		assertNull(guide.view("§r(1/3) Pets"));
		guide.start(Menu.STATS, NOW);
		assertNull(guide.view("§r(1/3) Pets"));
		guide.tick("§rStats & Equipment", true, NOW + 100);
		MenuGuide.View view = guide.view("§rStats & Equipment");
		assertEquals(List.of(), view.pages());
		assertTrue(view.done());
		assertFalse(view.outline());
		// on to another menu: no way back
		assertEquals(MenuGuide.Step.NONE, guide.tick("§rSkyBlock Menu", true, NOW + 200));
		assertNull(guide.menu());
		assertEquals(MenuGuide.Step.NONE, guide.tick(null, false, NOW + 2000));
	}

	// the first time: every menu, but one u cant open never locks the tab
	@Test
	void firstTimeNeedsEveryMenu() {
		Gear gear = new Gear();
		assertFalse(gear.synced());
		MenuGuide guide = new MenuGuide(PATTERNS);
		feed(gear, "spawning");
		List<MenuList.Row> rows = MenuList.rows(gear, NOW);
		assertFalse(MenuList.synced(rows, m -> guide.passed(m, NOW)));
		// loadouts + stats read above, the rest by what the guide saw
		List<Menu> rest = List.of(Menu.PETS, Menu.ACCESSORIES, Menu.HOTM, Menu.ATTRIBUTES, Menu.LEVELS);
		assertTrue(MenuList.synced(rows, rest::contains));
		assertFalse(MenuList.synced(rows, rest.subList(1, 5)::contains));
	}

	private static final List<String> CLOSE = List.of("§cClose");

	// closed b4 its items came in: gear read nothing, so not done
	@Test
	void guideTitleAloneIsNotPassed() {
		MenuGuide guide = new MenuGuide(PATTERNS);
		guide.start(Menu.PETS, NOW);
		guide.tick("§rPets", true, NOW + 300);
		assertFalse(guide.passed(Menu.PETS, NOW + 60_000));
		guide.tick("§rPets", CLOSE, true, NOW + 400);
		assertTrue(guide.passed(Menu.PETS, NOW + 500));
		// page 2 turned b4 it was in
		guide.start(Menu.ATTRIBUTES, NOW);
		guide.tick("§r(1/2) Attribute Menu", CLOSE, true, NOW + 300);
		guide.tick("§r(2/2) Attribute Menu", true, NOW + 400);
		assertFalse(guide.passed(Menu.ATTRIBUTES, NOW + 60_000));
	}

	// a tree or leveling menu w/o the button on: cant be finished, doesnt lock the tab
	@Test
	void guideDeadEndPasses() {
		MenuGuide guide = new MenuGuide(PATTERNS);
		for (Menu m : List.of(Menu.HOTM, Menu.LEVELS)) {
			String title = "§r" + m.label;
			guide.start(m, NOW);
			guide.tick(title, CLOSE, true, NOW + 300);
			guide.tick(title, CLOSE, true, NOW + 300 + MenuGuide.DEAD_END_MILLIS - 1);
			assertFalse(guide.passed(m, NOW + 60_000), m.label);
			guide.tick(title, CLOSE, true, NOW + 300 + MenuGuide.DEAD_END_MILLIS);
			assertTrue(guide.passed(m, NOW + 60_000), m.label);
		}
		// the arrow is there: still to do
		MenuGuide up = new MenuGuide(PATTERNS);
		up.start(Menu.HOTM, NOW);
		for (int t = 0; t < 10; t++) up.tick("§rHeart of the Mountain", List.of("§cClose", "§aScroll Up"), true, NOW + t * 1000);
		assertFalse(up.passed(Menu.HOTM, NOW + 60_000));
	}

	@Test
	void guidePassed() {
		MenuGuide guide = new MenuGuide(PATTERNS);
		assertFalse(guide.passed(Menu.PETS, NOW));
		// closed after 1 of 3 pages: still to do, however long ago
		guide.start(Menu.PETS, NOW);
		guide.tick("§r(1/3) Pets", true, NOW + 300);
		guide.tick(null, false, NOW + 1000);
		guide.tick(null, false, NOW + 2000);
		assertFalse(guide.passed(Menu.PETS, NOW + 60_000));
		guide.start(Menu.PETS, NOW + 60_000);
		for (int page = 1; page <= 3; page++) guide.tick("§r(" + page + "/3) Pets", CLOSE, true, NOW + 60_000 + page * 100);
		assertTrue(guide.passed(Menu.PETS, NOW + 61_000));
		// never came up, another one clicked meanwhile
		guide.start(Menu.LOADOUTS, NOW + 70_000);
		guide.start(Menu.STATS, NOW + 72_000);
		assertFalse(guide.passed(Menu.LOADOUTS, NOW + 74_000));
		assertTrue(guide.passed(Menu.LOADOUTS, NOW + 70_000 + MenuGuide.NO_SHOW_MILLIS));
		assertFalse(guide.passed(Menu.STATS, NOW + 76_000));
	}

	@Test
	void syncedSavedOnceTrue() {
		Gear gear = new Gear();
		assertFalse(gear.toJson().has("synced"));
		assertFalse(Gear.fromJson(gear.toJson().toString()).synced());
		gear.synced(true);
		assertTrue(Gear.fromJson(gear.toJson().toString()).synced());
		// reads alone dont say the tab was used
		Gear read = new Gear();
		feed(read, "spawning");
		assertFalse(Gear.fromJson(read.toJson().toString()).synced());
	}

	@Test
	void guideWaitsAMinute() {
		MenuGuide guide = new MenuGuide(PATTERNS);
		guide.start(Menu.PETS, NOW);
		guide.tick(null, true, NOW + MenuGuide.WAIT_MILLIS + 1);
		assertNull(guide.menu());
		assertEquals(MenuGuide.Step.NONE, guide.tick("§r(1/3) Pets", true, NOW + MenuGuide.WAIT_MILLIS + 2));
		assertEquals(MenuGuide.Step.NONE, guide.tick(null, false, NOW + MenuGuide.WAIT_MILLIS + 2000));
	}

	@Test
	void nextPageByName() {
		MenuGuide guide = new MenuGuide(PATTERNS);
		assertTrue(guide.nextPage("§aNext Page"));
		assertFalse(guide.nextPage("§aPrevious Page"));
	}

	// loadouts

	@Test
	void equippedLines() {
		assertEquals("spawning", TEXT.equipped("§aYou equipped spawning!"));
		assertEquals("shaft mine", TEXT.equipped("§aYou equipped shaft mine!"));
		assertEquals("Loadout 9", TEXT.equipped("§aYou equipped Loadout 9!"));
		assertNull(TEXT.equipped("§aAutopet §eequipped your §7[Lvl 100] §6Glacite Golem§e! §a§lVIEW RULE"));
	}

	// the worn set answers like Stats & Equipment, w/o a loadout name
	@Test
	void wornSetIsStatsAndEquipment() {
		Gear gear = new Gear();
		List<String> changed = feed(gear, null);
		assertTrue(changed.containsAll(List.of("menu.necklace", "menu.cloak", "menu.belt", "menu.gloves", "menu.helmet", "menu.chestplate", "menu.leggings", "menu.boots",
				"menu.pet")), changed.toString());
		assertEquals("SAPPHIRE_CLOAK", gear.slot("menu.cloak", NOW).item().id());
		assertEquals("PET", gear.slot("menu.pet", NOW).item().id());
		assertEquals(NOW, gear.loadoutsRead());
		assertTrue(gear.loadouts().isEmpty());
	}

	@Test
	void loadoutSetWhenItsLoreAgrees() {
		Gear gear = new Gear();
		List<String> changed = feed(gear, "spawning");
		assertTrue(changed.contains("loadout.spawning"));
		Gear.Loadout l = gear.loadout("spawning", NOW);
		assertEquals("crystaline", l.tree());
		assertEquals("DIVAN_PENDANT", l.set().get("necklace").id());
		// lore says Scatha, Scatha is out
		assertEquals("SCATHA", l.set().get("pet").data().getAsJsonObject("petInfo").get("type").getAsString());
		// same pieces, but its pet is the golem: the set counts, the pet doesnt
		feed(gear, "shaft mine");
		Gear.Loadout shaft = gear.loadout("shaft mine", NOW);
		assertEquals("Heart of the Mountain 1", shaft.tree());
		assertFalse(shaft.set().containsKey("pet"));
		assertEquals(8, shaft.set().size());
		// other pieces in its lore
		feed(gear, "Loadout 9");
		assertNull(gear.loadout("Loadout 9", NOW));
		// not on this page
		feed(gear, "Loadout 40");
		assertNull(gear.loadout("Loadout 40", NOW));
	}

	// the loadout on at a block hit answers equipment for that place
	@Test
	void loadoutPerPlace() {
		Gear gear = new Gear();
		gear.loadout("shaft mine", Map.of("cloak", item("Sapphire Cloak", "SAPPHIRE_CLOAK")), "Heart of the Mountain 1", NOW);
		gear.slot("menu.cloak", item("Titanium Cloak", "TITANIUM_CLOAK"), NOW);
		List<String> changed = TEXT.blockHit(gear, Place.SHAFT.key, null, List.of(), null, "shaft mine", NOW);
		assertEquals(List.of("shaft.loadout"), changed);
		Owned owned = Owned.of(Upgrades.defaults(), gear);
		Owned.Answer shaft = owned.answer("cloak_base", Place.SHAFT, NOW);
		assertEquals(State.HAS, shaft.state());
		assertEquals(2, shaft.have().tier());
		assertEquals("loadout.shaft mine.cloak", shaft.from());
		assertEquals("SAPPHIRE_CLOAK", gear.slot(shaft.from(), NOW).item().id());
		assertEquals(1, owned.answer("cloak_base", Place.TUNNELS, NOW).have().tier());
		// forgotten loadout: Stats & Equipment again
		gear.slot("menu.cloak", item("Titanium Cloak", "TITANIUM_CLOAK"), NOW + 31 * DAY);
		assertEquals(1, Owned.of(Upgrades.defaults(), gear).answer("cloak_base", Place.SHAFT, NOW + 31 * DAY).have().tier());
	}

	// saved

	@Test
	void savedKeysLast() {
		Gear gear = new Gear();
		feed(gear, "spawning");
		TEXT.blockHit(gear, Place.TUNNELS.key, null, List.of(), null, "spawning", NOW);
		JsonObject json = gear.toJson();
		assertEquals(List.of("version", "slots", "pages", "perks", "active_pet", "marks", "loadouts", "loadout_place", "loadouts_read"), List.copyOf(json.keySet()));
		Gear back = Gear.fromJson(json.toString());
		assertEquals(json, back.toJson());
		assertEquals("spawning", back.loadoutAt("tunnels", NOW).name());
		assertEquals("crystaline", back.loadout("spawning", NOW).tree());
		JsonObject seen = gear.seenJson("loadout.spawning").getAsJsonObject();
		assertEquals("crystaline", seen.get("tree").getAsString());
		assertEquals("Blazing Sapphire Cloak", seen.getAsJsonObject("set").getAsJsonObject("cloak").get("name").getAsString());
		assertEquals("spawning", gear.seenJson("tunnels.loadout").getAsJsonObject().get("name").getAsString());
		// /sv debug gear
		List<String> listing = GearListing.lines(gear, Upgrades.defaults(), NOW);
		assertTrue(listing.stream().anyMatch(l -> l.startsWith("§eTunnels") && l.contains("loadout spawning")), listing.toString());
		assertTrue(listing.stream().anyMatch(l -> l.startsWith("§eLoadout spawning§7 just now, crystaline: ")), listing.toString());
	}

	// 12-14: attributes last, a trees ends inside it, storage drills as slots
	@Test
	void attributesAndEndsSaved() {
		Gear gear = new Gear();
		feed(gear, "spawning");
		OwnedTest.feed(gear, OwnedTest.screen("Heart of the Mountain", "2026-12-14"), NOW);
		OwnedTest.feed(gear, top(), NOW);
		OwnedTest.feed(gear, OwnedTest.screen("(9/12) Attribute Menu", "2026-12-14"), NOW);
		OwnedTest.feed(gear, OwnedTest.screen("Ender Chest (2/9)", "2026-12-10"), NOW);
		JsonObject json = gear.toJson();
		assertEquals(List.of("version", "slots", "pages", "perks", "active_pet", "marks", "trees", "loadouts", "loadouts_read", "attributes", "hotm"),
				List.copyOf(json.keySet()));
		JsonObject tree = json.getAsJsonObject("trees").getAsJsonObject("crystaline");
		assertEquals(List.of("shaft", "outside", "perks", "top", "bottom"), List.copyOf(tree.keySet()));
		assertTrue(json.getAsJsonObject("slots").has("drill.Ender Chest (2/9).DIVAN_DRILL"));
		Gear back = Gear.fromJson(json.toString());
		assertEquals(json, back.toJson());
		assertEquals(10, back.attributes(NOW).get("Abyssal Miner").level());
		assertEquals(10, gear.seenJson("attributes.Abyssal Miner").getAsJsonObject().get("level").getAsInt());
		List<String> listing = GearListing.lines(gear, Upgrades.defaults(), NOW);
		assertTrue(listing.stream().anyMatch(l -> l.startsWith("§eDrill§7 in inventory or storage just now: Glacial Divan's Drill")), listing.toString());
		assertTrue(listing.stream().anyMatch(l -> l.startsWith("§eAttribute Menu§7: pages [9] of 12, ")), listing.toString());
	}

	// a slice 7 file (the game test seed) loads + saves as it was
	@Test
	void sliceSevenFileUnchanged() throws IOException {
		String raw = Files.readString(Path.of("src/gametest/resources/seed/progression.json"));
		JsonObject file = JsonParser.parseString(raw).getAsJsonObject();
		JsonObject saved = Gear.fromJson(raw).toJson();
		// its marks get their numbering next to them (format 2)
		saved.remove("tiers");
		// marks = used b4
		assertTrue(saved.remove("synced").getAsBoolean());
		assertEquals(file, saved);
		assertFalse(file.has("loadouts"));
	}

	private static Gear.Item item(String name, String id) {
		JsonObject data = new JsonObject();
		data.addProperty("id", id);
		return new Gear.Item(name, data);
	}

	private static List<String> feed(Gear gear, String loadout) {
		JsonObject screen = OwnedTest.screen("(1/3) Loadouts", "2026-12-10");
		List<GearText.Slot> slots = new ArrayList<>();
		screen.getAsJsonArray("slots").forEach(e -> slots.add(OwnedTest.slot(e.getAsJsonObject(), e.getAsJsonObject().get("slot").getAsInt())));
		List<String> changed = TEXT.screen(gear, screen.get("title").getAsString(), slots, null, loadout, NOW);
		assertNotNull(changed);
		return changed;
	}

	// skyblock leveling, log 2026-12-15_11-45-51: Tasks ➜ Essence Shop + Tasks ➜ Consumables

	@Test
	void levelsReadsEssenceAndEaten() {
		Gear gear = new Gear();
		OwnedTest.feed(gear, OwnedTest.screen("Tasks ➜ Essence Shop", "2026-12-15"), NOW);
		// " ✔ Cut Loose (5/5)", " ✖ Cooled Forges (1/5)", " ✔ Eager Miner (10/10)"
		Map<String, Gear.Attribute> essence = gear.essence(NOW);
		assertEquals(5, essence.get("Cut Loose").level());
		assertEquals(5, essence.get("Frozen Skin").level());
		assertEquals(1, essence.get("Cooled Forges").level());
		assertEquals(10, essence.get("Eager Miner").level());
		assertEquals(10, essence.get("Rhinestone Infusion").level());
		assertEquals(0, essence.get("Prehistorian").level());
		// one step of two
		assertEquals(MenuList.State.PAGES, MenuList.row(gear, Menu.LEVELS, NOW).state());
		OwnedTest.feed(gear, consumables(33998), NOW);
		// 1 of its 2 pages, also while it turns
		assertEquals(MenuList.State.PAGES, MenuList.row(gear, Menu.LEVELS, NOW).state());
		OwnedTest.feed(gear, consumables(34994), NOW);
		assertEquals(MenuList.State.PAGES, MenuList.row(gear, Menu.LEVELS, NOW).state());
		OwnedTest.feed(gear, consumables(35246), NOW);
		// xp / xp each: peppers 50 / 10, grahams 10 / 2, venom 8 / 2
		Map<String, Gear.Attribute> eaten = gear.consumed(NOW);
		assertEquals(5, eaten.get("REAPER_PEPPER").level());
		assertEquals(5, eaten.get("DWARVEN_OS_GEMSTONE_GRAHAMS").level());
		assertEquals(4, eaten.get("VIAL_OF_VENOM").level());
		assertEquals(0, eaten.get("DIVINE_GIFT").level());
		assertEquals(MenuList.State.READ, MenuList.row(gear, Menu.LEVELS, NOW).state());
		// the six typed rows it answers, all maxed on nicks profile
		Owned owned = Owned.of(Upgrades.defaults(), gear);
		for (String id : List.of("frozen_skin", "cut_loose", "eager_miner", "rhinestone_infusion", "reaper_pepper", "gemstone_grahams")) {
			Owned.Answer a = owned.answer(id, Place.SHAFT, NOW);
			assertEquals(State.HAS, a.state(), id);
			assertEquals(Upgrades.defaults().get(id).tiers().size() - 1, a.have().tier(), id);
		}
		// forgotten after 30 days like the rest
		assertEquals(State.NOT_SEEN, Owned.of(Upgrades.defaults(), gear).answer("cut_loose", Place.SHAFT, NOW + Gear.FORGET_MILLIS + 1).state());
	}

	// the stage pages stop short of max (Frozen Skin IV there, 5/5 in the tasks), never read
	@Test
	void levelsOtherPagesNotRead() {
		Gear gear = new Gear();
		assertEquals(List.of(), OwnedTest.feed(gear, OwnedTest.screen("Ways to Level Up", "2026-12-15"), NOW));
		assertEquals(List.of(), OwnedTest.feed(gear, OwnedTest.screen("Essence Shop ➜ Ice Essence Shop", "2026-12-15"), NOW));
		assertTrue(gear.essence(NOW).isEmpty());
	}

	@Test
	void levelsSavedAndLoaded() {
		Gear gear = new Gear();
		OwnedTest.feed(gear, OwnedTest.screen("Tasks ➜ Essence Shop", "2026-12-15"), NOW);
		OwnedTest.feed(gear, consumables(33998), NOW);
		// page 2 after a restart
		gear = Gear.fromJson(gear.toJson().toString());
		OwnedTest.feed(gear, consumables(35246), NOW);
		Gear back = Gear.fromJson(gear.toJson().toString());
		assertEquals(gear.essence(NOW), back.essence(NOW));
		assertEquals(gear.consumed(NOW), back.consumed(NOW));
		assertEquals(MenuList.State.READ, MenuList.row(back, Menu.LEVELS, NOW).state());
		// a file from before has neither key
		assertTrue(Gear.fromJson("{\"version\":1}").essence(NOW).isEmpty());
	}

	// page 2 was never opened again, so its items are forgotten
	@Test
	void levelsAsOldAsItsOldestPage() {
		long later = NOW + Gear.FORGET_MILLIS - 1000;
		Gear gear = new Gear();
		OwnedTest.feed(gear, consumables(33998), NOW);
		OwnedTest.feed(gear, consumables(35246), NOW);
		OwnedTest.feed(gear, consumables(33998), later);
		OwnedTest.feed(gear, OwnedTest.screen("Tasks ➜ Essence Shop", "2026-12-15"), later);
		assertEquals(MenuList.State.READ, MenuList.row(gear, Menu.LEVELS, later).state());
		assertEquals(MenuList.State.PAGES, MenuList.row(gear, Menu.LEVELS, NOW + Gear.FORGET_MILLIS + 1000).state());
	}

	// page 1, page 1 mid turn (Next Page gone), page 2
	private static JsonObject consumables(int t) {
		return OwnedTest.fixtures().stream().filter(e -> e.has("t") && e.get("t").getAsInt() == t && e.get("title").getAsString().endsWith("Consumables"))
				.findFirst().orElseThrow();
	}

	@Test
	void guideWalksLeveling() {
		MenuGuide guide = new MenuGuide(PATTERNS);
		guide.start(Menu.LEVELS, NOW);
		JsonObject home = OwnedTest.screen("SkyBlock Leveling", "2026-12-15");
		JsonObject ways = OwnedTest.screen("Ways to Level Up", "2026-12-15");
		JsonObject shops = OwnedTest.screen("Tasks ➜ Essence Shop", "2026-12-15");
		guide.tick("§rSkyBlock Leveling", names(home), true, NOW + 300);
		MenuGuide.View view = guide.view("§rSkyBlock Leveling");
		assertEquals("SkyBlock Leveling", view.name());
		assertEquals(List.of(new MenuGuide.Page(1, false), new MenuGuide.Page(2, false)), view.pages());
		assertEquals("Essence Shop", guide.pageName(1));
		assertTrue(view.outline());
		assertTrue(guide.outline("§rSkyBlock Leveling", "§aWays to Level Up"));
		assertFalse(guide.outline("§rSkyBlock Leveling", "§aGo Back"));
		guide.tick("§rWays to Level Up", names(ways), true, NOW + 600);
		assertTrue(guide.outline("§rWays to Level Up", "§aEssence Shop Tasks"));
		assertFalse(guide.outline("§rWays to Level Up", "§aConsumables Tasks"));
		guide.tick("§rTasks ➜ Essence Shop", names(shops), true, NOW + 900);
		assertTrue(guide.outline("§rTasks ➜ Essence Shop", "§aGo Back"));
		guide.tick("§rWays to Level Up", names(ways), true, NOW + 1200);
		assertTrue(guide.outline("§rWays to Level Up", "§aConsumables Tasks"));
		guide.tick("§rTasks ➜ Consumables", names(consumables(33998)), true, NOW + 1400);
		assertFalse(guide.view("§rTasks ➜ Consumables").done());
		assertTrue(guide.outline("§rTasks ➜ Consumables", "§aNext Page"));
		assertFalse(guide.outline("§rTasks ➜ Consumables", "§aGo Back"));
		guide.tick("§rTasks ➜ Consumables", names(consumables(34994)), true, NOW + 1450);
		assertFalse(guide.view("§rTasks ➜ Consumables").done());
		guide.tick("§rTasks ➜ Consumables", names(consumables(35246)), true, NOW + 1500);
		view = guide.view("§rTasks ➜ Consumables");
		assertTrue(view.done());
		assertFalse(view.outline());
		assertFalse(guide.outline("§rTasks ➜ Consumables", "§aGo Back"));
		assertEquals(MenuGuide.Step.NONE, guide.tick(null, false, NOW + 2000));
		assertEquals(MenuGuide.Step.BACK, guide.tick(null, false, NOW + 2000 + MenuGuide.CLOSED_MILLIS));
	}
}
