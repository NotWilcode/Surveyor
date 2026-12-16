package dev.skysurveyor.progression;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.nbt.TagParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.progression.Owned.Answer;
import dev.skysurveyor.progression.Owned.Place;
import dev.skysurveyor.progression.Owned.State;
import dev.skysurveyor.util.SmallFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

// owned gear on nicks real items. fixtures: progression/gear-screens.jsonl, screens + held drill + tab lines
// copied from his game logs (file in _from), lore kept on the hotm screen + Search signs only, skin profiles out
class OwnedTest {
	private static final Upgrades UPGRADES = Upgrades.defaults();
	private static final GearText TEXT = new GearText(TextPatterns.defaults(), UPGRADES);
	private static final long NOW = 1_800_000_000_000L;
	private static final long DAY = 24 * 60 * 60 * 1000L;

	static List<JsonObject> fixtures() {
		try (InputStream in = OwnedTest.class.getResourceAsStream("/progression/gear-screens.jsonl")) {
			List<JsonObject> out = new ArrayList<>();
			for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n")) {
				if (!line.isBlank()) out.add(JsonParser.parseString(line).getAsJsonObject());
			}
			return out;
		} catch (IOException e) {
			throw new RuntimeException(e);
		}
	}

	// n-th screen whose title has this, from that log
	static JsonObject screen(String title, String log) {
		for (JsonObject e : fixtures()) {
			if (e.get("type").getAsString().equals("screen") && TextPatterns.clean(e.get("title").getAsString()).equals(title)
					&& e.get("_from").getAsString().startsWith(log)) {
				return e;
			}
		}
		throw new IllegalArgumentException("no fixture " + title + " " + log);
	}

	private static JsonObject first(String type) {
		return fixtures().stream().filter(e -> e.get("type").getAsString().equals(type)).findFirst().orElseThrow();
	}

	// the same path as the game: snbt -> CompoundTag -> json
	static JsonObject custom(String snbt) {
		try {
			return LiveProgression.json(TagParser.parseCompoundFully(snbt));
		} catch (CommandSyntaxException e) {
			throw new IllegalArgumentException(e);
		}
	}

	static GearText.Slot slot(JsonObject s, int index) {
		List<String> lore = new ArrayList<>();
		if (s.has("lore")) s.getAsJsonArray("lore").forEach(l -> lore.add(l.getAsString()));
		JsonObject custom = s.has("custom_data") ? custom(s.get("custom_data").getAsString()) : null;
		return new GearText.Slot(index, s.get("name").getAsString(), lore, custom);
	}

	static List<String> feed(Gear gear, JsonObject screen, long now) {
		return feed(gear, screen, null, now);
	}

	static List<String> feed(Gear gear, JsonObject screen, Place place, long now) {
		List<GearText.Slot> slots = new ArrayList<>();
		for (JsonElement e : screen.getAsJsonArray("slots")) {
			JsonObject s = e.getAsJsonObject();
			slots.add(slot(s, s.get("slot").getAsInt()));
		}
		return TEXT.screen(gear, screen.get("title").getAsString(), slots, place, now);
	}

	private static GearText.Slot drill() {
		return slot(first("held_item").getAsJsonObject("item"), -1);
	}

	// nicks drill w/ one field changed, for rules his items dont show
	private static GearText.Slot drillWith(String key, String value) {
		GearText.Slot real = drill();
		JsonObject c = real.custom().deepCopy();
		if (key.contains(".")) {
			String[] p = key.split("\\.");
			c.getAsJsonObject(p[0]).addProperty(p[1], value);
		} else {
			c.addProperty(key, value);
		}
		return new GearText.Slot(-1, real.name(), real.lore(), c);
	}

	// only nicks drill, its upgrade module set (null = none)
	static Gear withModule(String module, long now) {
		GearText.Slot real = drill();
		JsonObject c = real.custom().deepCopy();
		c.remove("drill_part_upgrade_module");
		if (module != null) c.addProperty("drill_part_upgrade_module", module);
		Gear gear = new Gear();
		TEXT.blockHit(gear, Place.SHAFT.key, new GearText.Slot(-1, real.name(), real.lore(), c), List.of(), null, now);
		return gear;
	}

	private static Answer answer(Gear gear, String id, Place place) {
		return Owned.of(UPGRADES, gear).answer(id, place, NOW);
	}

	private static void has(Gear gear, String id, Place place, int tier) {
		Answer a = answer(gear, id, place);
		assertEquals(State.HAS, a.state(), id);
		assertEquals(tier, a.have().tier(), id);
	}

	// every fixture screen, then a shaft hit w/ his drill + tab pet. the tabs test + gametest gear
	static Gear nicks(long now) {
		Gear gear = new Gear();
		// oldest log first like in game: 11-22 had empty armour slots, 12-01 the divan set
		List<JsonObject> screens = new ArrayList<>();
		for (JsonObject e : fixtures()) {
			if (e.get("type").getAsString().equals("screen")) screens.add(e);
		}
		screens.sort(java.util.Comparator.comparing((JsonObject e) -> e.get("_from").getAsString()).thenComparingLong(e -> e.get("t").getAsLong()));
		for (JsonObject e : screens) feed(gear, e, now);
		List<String> lines = new ArrayList<>();
		first("tablist").getAsJsonArray("lines").forEach(l -> lines.add(l.getAsString()));
		TEXT.blockHit(gear, Place.SHAFT.key, drill(), List.of(), TEXT.tabPet(lines, now), now);
		return gear;
	}

	private static int tierNamed(String id, String name) {
		List<Upgrades.Tier> tiers = UPGRADES.get(id).tiers();
		for (int i = 0; i < tiers.size(); i++) {
			if (tiers.get(i).name().equals(name)) return i;
		}
		throw new IllegalArgumentException(name);
	}

	@Test
	void everyOnTypeInTheFileIsCovered() {
		// level, value, gem, item, pet, typed (+ loose, second, replaces, alt below)
		for (Upgrades.Upgrade u : UPGRADES.list()) {
			Upgrades.On on = u.on();
			int kinds = (on.level() != null ? 1 : 0) + (on.value() != null ? 1 : 0) + (on.gem() != null ? 1 : 0) + (on.item() ? 1 : 0)
					+ (on.pet() != null ? 1 : 0) + (on.typed() != null ? 1 : 0);
			assertEquals(1, kinds, u.id() + " has one rule");
			assertTrue(on.typed() != null || on.slot() != null, u.id() + " has a slot");
		}
	}

	// stats & equipment, log 12-01: divan armour, pendant, sapphire cloak, jade belt, handwarmers, golem w/ quick claw
	@Test
	void equipmentScreen() {
		Gear gear = new Gear();
		List<String> changed = feed(gear, screen("Stats & Equipment", "2026-12-01"), NOW);
		// 9 slots + the held drill (slot 2, since 12-14)
		assertEquals(10, changed.size(), changed.toString());
		has(gear, "pendant_base", Place.SHAFT, 2);
		has(gear, "pendant_blazing", Place.SHAFT, 0);
		has(gear, "pendant_jade", Place.SHAFT, 4);
		has(gear, "pendant_amber", Place.SHAFT, 4);
		has(gear, "pendant_coating", Place.SHAFT, 0);
		// recombobulated
		has(gear, "pendant_recomb", Place.SHAFT, 0);
		assertTrue(answer(gear, "pendant_blazing", Place.SHAFT).recombed());
		has(gear, "divan_helmet", Place.SHAFT, 3);
		has(gear, "divan_helmet_jaded", Place.SHAFT, 0);
		has(gear, "divan_boots_jade_1", Place.TUNNELS, 4);
		assertTrue(answer(gear, "divan_helmet_amber_0", Place.SHAFT).have().unlocked());
		has(gear, "cloak_base", Place.SHAFT, 2);
		has(gear, "cloak_blazing", Place.SHAFT, 0);
		has(gear, "belt_base", Place.SHAFT, 2);
		has(gear, "handwarmers_base", Place.SHAFT, 2);
		// pet w/ a held item
		has(gear, "glacite_golem_claw", Place.SHAFT, 0);
		assertEquals("menu.pet", answer(gear, "glacite_golem_claw", Place.SHAFT).from());
		// the drill held in the menu counts for both places (12-14). bag + pets menu never opened, typed never marked
		assertEquals("drill.inventory.DIVAN_DRILL", answer(gear, "drill_lapidary", Place.SHAFT).from());
		assertEquals(State.HAS, answer(gear, "drill_lapidary", Place.TUNNELS).state());
		assertEquals(State.NOT_SEEN, answer(gear, "haste_artifact", Place.SHAFT).state());
		assertEquals(State.NOT_SEEN, answer(gear, "scatha_pet", Place.SHAFT).state());
		assertEquals(State.NOT_SEEN, answer(gear, "cut_loose", Place.SHAFT).state());
		assertEquals(State.NOT_SEEN, answer(gear, "wisp", Place.SHAFT).state());
		// same screen again: nothing new, no gear_seen
		assertEquals(List.of(), feed(gear, screen("Stats & Equipment", "2026-12-01"), NOW + 1000));
	}

	// log 11-22: no armour on, blazing titanium cloak, safari belt, epic scatha w/ quick claw
	@Test
	void olderEquipment() {
		Gear gear = new Gear();
		feed(gear, screen("Stats & Equipment", "2026-11-22"), NOW);
		Answer helmet = answer(gear, "divan_helmet", Place.SHAFT);
		assertEquals(State.NONE, helmet.state());
		assertEquals("menu.helmet", helmet.from());
		assertEquals(State.NONE, answer(gear, "divan_helmet_jaded", Place.SHAFT).state());
		// titanium cloak + its blazing: the step below the sapphire cloak, w/ the reforge on top
		Answer cloak = answer(gear, "cloak_base", Place.SHAFT);
		assertEquals(1, cloak.have().tier());
		assertEquals(Map.of("mining_fortune", 15.0, "mining_speed", 30.0), cloak.have().stats());
		assertEquals(State.NONE, answer(gear, "belt_base", Place.SHAFT).state());
		has(gear, "handwarmers_base", Place.SHAFT, 2);
		// epic scatha w/ its claw: the epic rung, its own stats. the pets menu wasnt read, so there may be a better one
		has(gear, "scatha_pet_item", Place.SHAFT, 0);
		has(gear, "scatha_pet", Place.SHAFT, 2);
		assertTrue(answer(gear, "scatha_pet", Place.SHAFT).partly());
	}

	static Gear petsMenu(String... pets) {
		List<GearText.Slot> slots = new ArrayList<>();
		for (String p : pets) {
			JsonObject c = new JsonObject();
			c.addProperty("id", "PET");
			c.add("petInfo", JsonParser.parseString(p));
			slots.add(new GearText.Slot(slots.size() + 10, "pet", List.of(), c));
		}
		Gear gear = new Gear();
		Map<Integer, Gear.Page> page = new LinkedHashMap<>();
		JsonArray items = new JsonArray();
		for (GearText.Slot s : slots) {
			JsonObject o = new JsonObject();
			o.addProperty("name", s.name());
			o.add("data", s.custom());
			items.add(o);
		}
		JsonObject one = new JsonObject();
		one.addProperty("at", NOW);
		one.addProperty("of", 1);
		one.add("items", items);
		JsonObject menu = new JsonObject();
		menu.add("1", one);
		JsonObject all = new JsonObject();
		all.add(Gear.PETS, menu);
		JsonObject root = new Gear().toJson();
		root.add("pages", all);
		return Gear.fromJson(root.toString());
	}

	// made up pets. a lvl 60 has 60% (petnums.json, linear)
	@Test
	void aPetCountsAtItsRarityAndLevel() {
		Upgrades.Upgrade scatha = UPGRADES.get("scatha_pet");
		Answer epic = answer(petsMenu("{type:'SCATHA',tier:'EPIC',level:100}"), "scatha_pet", Place.SHAFT);
		assertEquals(2, epic.have().tier());
		assertNull(epic.have().stats());
		assertFalse(epic.partly());
		// auction tooltips 12-16: infusion 75 rare, 100 epic and legendary
		assertEquals(Map.of("tunnel:gemstone_fortune", 25.0), Valued.step(scatha.stats(1, -1), scatha.stats(2, -1)));
		assertEquals(Map.of(), Valued.step(epic.have().statsOf(scatha), scatha.stats(3, -1)), "epic to legendary adds nothing");
		Answer low = answer(petsMenu("{type:'SCATHA',tier:'LEGENDARY',level:60}"), "scatha_pet", Place.SHAFT);
		assertEquals(3, low.have().tier());
		assertEquals(75, low.have().stats().get("tunnel:mining_fortune"), 1e-9);
		// the one worth more now
		Answer two = answer(petsMenu("{type:'SCATHA',tier:'LEGENDARY',level:20}", "{type:'SCATHA',tier:'EPIC',level:100}"), "scatha_pet", Place.SHAFT);
		assertEquals(2, two.have().tier());
		assertEquals(3, two.highest());
		// level not read: not sure
		assertTrue(answer(petsMenu("{type:'SCATHA',tier:'EPIC'}"), "scatha_pet", Place.SHAFT).partly());
		assertEquals(State.NONE, answer(petsMenu("{type:'BAL',tier:'EPIC',level:100}"), "scatha_pet", Place.SHAFT).state());
	}

	// "i dont have this", then a later read shows it
	@Test
	void aLaterReadBeatsDontHave() {
		Gear gear = petsMenu("{type:'SCATHA',tier:'EPIC',level:100}");
		gear.mark("scatha_pet", -1, NOW - 1000);
		has(gear, "scatha_pet", Place.SHAFT, 2);
		gear.mark("scatha_pet", -1, NOW + 1000);
		assertEquals(State.NONE, answer(gear, "scatha_pet", Place.SHAFT).state());
	}

	// drill held at a block hit, log 12-01. both gem shapes, recomb rarity, parts, levels, a replaced module
	@Test
	void drillAtABlockHit() {
		Gear gear = new Gear();
		List<String> changed = TEXT.blockHit(gear, Place.SHAFT.key, drill(), List.of(), null, NOW);
		assertEquals(List.of("shaft.drill"), changed);
		has(gear, "drill_base", Place.SHAFT, 4);
		has(gear, "drill_lapidary", Place.SHAFT, tierNamed("drill_lapidary", "Lapidary V"));
		has(gear, "drill_prismatic", Place.SHAFT, tierNamed("drill_prismatic", "Prismatic V"));
		has(gear, "drill_polarvoid", Place.SHAFT, 4);
		has(gear, "drill_flowstate", Place.SHAFT, 2);
		has(gear, "drill_fortune", Place.SHAFT, tierNamed("drill_fortune", "Fortune IV"));
		has(gear, "drill_efficiency", Place.SHAFT, tierNamed("drill_efficiency", "Efficiency X"));
		has(gear, "drill_coating", Place.SHAFT, 0);
		has(gear, "drill_recomb", Place.SHAFT, 0);
		has(gear, "drill_blue_cheese", Place.SHAFT, 0);
		has(gear, "drill_engine", Place.SHAFT, tierNamed("drill_engine", "Amber-Polished Drill Engine"));
		has(gear, "ability_fuel_tank", Place.SHAFT, tierNamed("ability_fuel_tank", "Perfectly-Cut Fuel Tank"));
		// {quality: PERFECT} shape, divan's mythic + recomb = divine (3)
		Answer amber = answer(gear, "drill_amber_1", Place.SHAFT);
		assertEquals(4, amber.have().tier());
		assertEquals(3, amber.have().rarity());
		assertTrue(amber.recombed());
		// "MINING_0": "PERFECT" + "MINING_0_gem": "TOPAZ" shape
		Answer topaz = answer(gear, "drill_jade_3", Place.SHAFT);
		assertEquals(4, topaz.have().tier());
		assertTrue(topaz.have().unlocked());
		// glacial on it, not lustrous
		assertEquals(State.NONE, answer(gear, "drill_lustrous", Place.SHAFT).state());
		// blue cheese sits where the sunny side would go
		Answer sunny = answer(gear, "drill_sunny_lustrous", Place.SHAFT);
		assertEquals(State.NONE, sunny.state());
		assertEquals(UPGRADES.get("drill_sunny_lustrous").replaces().getFirst().stats(), sunny.have().stats());
		// one drill, no 2nd
		assertEquals(State.NONE, answer(gear, "glacial_drill", Place.SHAFT).state());
		// tunnels never seen, but a part in any drill counts
		assertEquals(State.NOT_SEEN, answer(gear, "drill_lapidary", Place.TUNNELS).state());
		has(gear, "drill_engine", Place.TUNNELS, tierNamed("drill_engine", "Amber-Polished Drill Engine"));
		// valued from what it found: sunny side over blue cheese
		Upgrades.Upgrade sunnyRow = UPGRADES.get("drill_sunny_lustrous");
		Map<String, Double> step = Valued.step(UPGRADES, sunnyRow, 0, Owned.of(UPGRADES, gear).mine(Place.SHAFT, NOW));
		assertEquals(Valued.step(sunnyRow.replaces().getFirst().stats(), sunnyRow.tiers().getFirst().stats()), step);
	}

	// fuel + compact count move on every block, no gear_seen for those
	@Test
	void noSpamOnEveryHit() {
		Gear gear = new Gear();
		TEXT.blockHit(gear, Place.SHAFT.key, drill(), List.of(), null, NOW);
		GearText.Slot burnt = drillWith("drill_fuel", "1");
		assertEquals(List.of(), TEXT.blockHit(gear, Place.SHAFT.key, burnt, List.of(), null, NOW + 50));
		// an aotv hit keeps the drill
		GearText.Slot aotv = new GearText.Slot(-1, "§9Heroic Aspect of the Void", List.of(), custom("{id:\"ASPECT_OF_THE_VOID\",modifier:\"heroic\"}"));
		assertEquals(List.of(), TEXT.blockHit(gear, Place.SHAFT.key, aotv, List.of(), null, NOW + 100));
		has(gear, "drill_base", Place.SHAFT, 4);
		// a new reforge is news
		assertEquals(List.of("shaft.drill"), TEXT.blockHit(gear, Place.SHAFT.key, drillWith("modifier", "lustrous"), List.of(), null, NOW + 150));
	}

	// shaft drill + tunnel drill kept apart. nick only ever used 1 drill (logs 11-11 to 12-10), so the 2nd is his w/ lustrous + another uuid
	// made up uuids, the fixture has none (public repo)
	@Test
	void twoDrillsKeptApart() {
		Gear gear = new Gear();
		GearText.Slot first = drill();
		first.custom().addProperty("uuid", "00000000-0000-0000-0000-000000000000");
		TEXT.blockHit(gear, Place.SHAFT.key, first, List.of(), null, NOW);
		GearText.Slot lustrous = drillWith("modifier", "lustrous");
		lustrous.custom().addProperty("uuid", "00000000-0000-0000-0000-000000000001");
		TEXT.blockHit(gear, Place.TUNNELS.key, lustrous, List.of(), null, NOW);
		assertEquals(State.NONE, answer(gear, "drill_lustrous", Place.SHAFT).state());
		has(gear, "drill_lustrous", Place.TUNNELS, 0);
		Answer second = answer(gear, "glacial_drill", Place.SHAFT);
		assertEquals(State.HAS, second.state());
		assertEquals(3, second.have().rarity());
	}

	// nicks wisp sat in Ender Chest (2/9) and showed as not seen (12-15). item data as in log 12-10_20-12, made up uuid
	private static GearText.Slot wisp() {
		return new GearText.Slot(20, "§6Will-o'-wisp", List.of(), custom(
				"{donated_museum:1b,id:\"WILL_O_WISP\",mana_disintegrator_count:10,timestamp:1773525263705L,uuid:\"00000000-0000-0000-0000-000000000002\"}"));
	}

	@Test
	void deployableInStorageOrInventory() {
		int top = tierNamed("wisp", "Will-o'-wisp");
		Gear gear = new Gear();
		assertEquals(State.NOT_SEEN, answer(gear, "wisp", Place.SHAFT).state(), "nothing looked at yet");
		// ur inventory w/ only a drill: it can sit in a page u didnt open, so its still not seen, not a buy
		TEXT.inventory(gear, List.of(drill()), NOW);
		assertEquals(State.NOT_SEEN, answer(gear, "wisp", Place.SHAFT).state());
		// the ender chest page w/ it
		assertFalse(TEXT.screen(gear, "§rEnder Chest (2/9)", List.of(wisp()), NOW).isEmpty());
		has(gear, "wisp", Place.SHAFT, top);
		has(gear, "wisp", Place.TUNNELS, top);
		// taken out: the page drops it, ur inventory has it
		TEXT.screen(gear, "§rEnder Chest (2/9)", List.of(), NOW);
		has(gear, "wisp", Place.SHAFT, top);
		// contents in
		TEXT.screen(gear, "§rEnder Chest (2/9)", List.of(new GearText.Slot(0, "§cClose", List.of(), null)), NOW);
		assertEquals(State.NOT_SEEN, answer(gear, "wisp", Place.SHAFT).state());
		TEXT.inventory(gear, List.of(drill(), wisp()), NOW);
		has(gear, "wisp", Place.SHAFT, top);
		assertEquals(1, gear.loose(Gear.DEPLOYABLE, NOW).size(), "one item, one place");
		// survives the file
		has(Gear.fromJson(gear.toJson().toString()), "wisp", Place.SHAFT, top);
		// sold or put somewhere the mod cant look
		TEXT.inventory(gear, List.of(drill()), NOW);
		assertEquals(State.NOT_SEEN, answer(gear, "wisp", Place.SHAFT).state());
		// "dont have" is the players to say
		gear.mark("wisp", -1, NOW);
		assertEquals(State.NONE, answer(gear, "wisp", Place.SHAFT).state());
		// a mark still wins
		gear.mark("wisp", 1, NOW);
		has(gear, "wisp", Place.SHAFT, 1);
	}

	@Test
	void readFromSaysWhere() {
		assertEquals("Inventory or storage", Owned.readFrom(UPGRADES.get("wisp")).text());
		assertEquals(Menu.ATTRIBUTES, Owned.readFrom(UPGRADES.get("attr_freezing_spread")).menu());
		assertEquals(Menu.LEVELS, Owned.readFrom(UPGRADES.get("reaper_pepper")).menu());
		assertEquals(Menu.LEVELS, Owned.readFrom(UPGRADES.get("cut_loose")).menu());
		assertEquals(Menu.PETS, Owned.readFrom(UPGRADES.get("mammoth_pet")).menu());
		assertEquals(Menu.ACCESSORIES, Owned.readFrom(UPGRADES.get("magic_8_ball")).menu());
		assertEquals(Menu.STATS, Owned.readFrom(UPGRADES.get("pendant_base")).menu());
		assertNull(Owned.readFrom(UPGRADES.get("buff_century_cake")).menu());
	}

	// a jade in the universal slot: not the topaz row, its stats from alt
	@Test
	void universalSlotWithAnotherGem() {
		Gear gear = new Gear();
		TEXT.blockHit(gear, Place.SHAFT.key, drillWith("gems.MINING_0_gem", "JADE"), List.of(), null, NOW);
		Answer a = answer(gear, "drill_jade_3", Place.SHAFT);
		assertEquals(State.NONE, a.state());
		Upgrades.Tier jade = UPGRADES.get("drill_jade_3").alt().get("JADE").get(4);
		assertEquals(jade.byRarity().get(3), a.have().stats());
	}

	// amber necklace counts as the titanium step (owned_as). nick has the pendant, so his w/ another id
	@Test
	void ownedAs() {
		Gear gear = new Gear();
		JsonObject amber = custom("{id:\"AMBER_NECKLACE\",modifier:\"blazing\"}");
		gear.slot("menu.necklace", new Gear.Item("Blazing Amber Necklace", Gear.trim(amber, null)), NOW);
		Answer a = answer(gear, "pendant_base", Place.SHAFT);
		assertEquals(1, a.have().tier());
		assertEquals(UPGRADES.get("pendant_base").tiers().get(1).ownedAs().getFirst().stats(), a.have().stats());
	}

	// pets page 1 of 3, log 12-10: legendary scatha w/ hephaestus relic, mammoth, golem w/ claw
	@Test
	void petsPage() {
		Gear gear = new Gear();
		assertEquals(List.of("pets.1"), feed(gear, screen("(1/3) Pets", "2026-12-10"), NOW));
		has(gear, "scatha_pet", Place.SHAFT, 3);
		has(gear, "scatha_pet_item", Place.SHAFT, tierNamed("scatha_pet_item", "Hephaestus Relic on Scatha"));
		has(gear, "mammoth_pet", Place.SHAFT, 0);
		has(gear, "glacite_golem_claw", Place.SHAFT, 0);
		// level from the name, rest from petInfo
		Gear.Item scatha = gear.pageItems(Gear.PETS, NOW).stream().filter(i -> i.name().endsWith("Scatha")).findFirst().orElseThrow();
		assertEquals(100, scatha.data().getAsJsonObject("petInfo").get("level").getAsInt());
		assertFalse(gear.whole(Gear.PETS, NOW));
		// the pet sitters menu is plain "Pets" too (lvl 1 pets), not urs
		Gear other = new Gear();
		assertEquals(List.of(), feed(other, screen("Pets", "2026-11-22"), NOW));
		assertTrue(other.pageItems(Gear.PETS, NOW).isEmpty());
	}

	// all pets on one page: no page in the title (a players log, 12-16)
	@Test
	void petsOnOnePage() {
		Gear gear = new Gear();
		assertEquals(List.of("pets.1"), feed(gear, screen("Pets", "2026-12-16"), NOW));
		assertTrue(gear.whole(Gear.PETS, NOW));
		assertEquals(21, gear.pageItems(Gear.PETS, NOW).size());
		assertEquals(MenuList.State.READ, MenuList.row(gear, Menu.PETS, NOW).state());
		has(gear, "scatha_pet", Place.SHAFT, 3);
		assertEquals(State.NONE, answer(gear, "mammoth_pet", Place.SHAFT).state());
		// made up: the same menu w/ a search on
		JsonObject search = screen("Pets", "2026-12-16");
		sign(search).add("lore", sign(screen("Accessory Bag", "2026-11-22")).get("lore"));
		assertEquals(List.of(), feed(new Gear(), search, NOW));
		// made up: a bag w/ one page, none in a log
		JsonObject bag = screen("Accessory Bag", "2026-11-22");
		sign(bag).add("lore", sign(screen("Pets", "2026-12-16")).get("lore"));
		Gear small = new Gear();
		assertEquals(List.of("accessories.1"), feed(small, bag, NOW));
		assertTrue(small.whole(Gear.ACCESSORIES, NOW));
	}

	private static JsonObject sign(JsonObject screen) {
		for (var s : screen.getAsJsonArray("slots")) {
			if (s.getAsJsonObject().get("slot").getAsInt() == 50) return s.getAsJsonObject();
		}
		throw new IllegalArgumentException("no search sign");
	}

	// all 6 bag pages, log 11-22. glossy, haste, titanium relic, relic of power w/ perfect gems
	@Test
	void accessoryBag() {
		Gear gear = new Gear();
		feed(gear, screen("(1/6) Accessory Bag", "2026-11-22"), NOW);
		// one page: what it shows only
		assertEquals(State.NOT_SEEN, answer(gear, "magic_8_ball", Place.SHAFT).state());
		for (int p = 2; p <= 6; p++) feed(gear, screen("(" + p + "/6) Accessory Bag", "2026-11-22"), NOW);
		assertTrue(gear.whole(Gear.ACCESSORIES, NOW));
		has(gear, "glossy_mineral_talisman", Place.SHAFT, 1);
		has(gear, "haste_artifact", Place.SHAFT, 1);
		has(gear, "titanium_relic", Place.SHAFT, 3);
		has(gear, "relic_of_power", Place.SHAFT, 3);
		// AMBER_0: "PERFECT", the string shape on a fixed slot too
		has(gear, "relic_amber", Place.SHAFT, tierNamed("relic_amber", "Perfect Amber"));
		has(gear, "relic_jade", Place.SHAFT, tierNamed("relic_jade", "Perfect Jade"));
		has(gear, "relic_recomb", Place.SHAFT, 0);
		// whole bag w/o it
		assertEquals(State.NONE, answer(gear, "magic_8_ball", Place.SHAFT).state());
		// the search page (plain title) adds what it shows, never makes the bag whole
		Gear search = new Gear();
		assertEquals(List.of("accessories.0"), feed(search, screen("Accessory Bag", "2026-11-22"), NOW));
		has(search, "glossy_mineral_talisman", Place.SHAFT, 0);
		assertFalse(search.whole(Gear.ACCESSORIES, NOW));
		// then sold, and every page read after: the search is gone
		search.page(Gear.ACCESSORIES, 1, 2, List.of(), NOW + 1);
		has(search, "glossy_mineral_talisman", Place.SHAFT, 0);
		search.page(Gear.ACCESSORIES, 2, 2, List.of(), NOW + 2);
		assertTrue(search.pageItems(Gear.ACCESSORIES, NOW + 2).isEmpty());
	}

	// hotm, log 12-01: maxed w/ the omelette's +1, a level of a max, ENABLED, DISABLED, locked
	@Test
	void hotmScreen() {
		Gear gear = new Gear();
		List<String> changed = feed(gear, screen("Heart of the Mountain", "2026-12-01"), NOW);
		// 21 perks + the tree (slice 7)
		assertEquals(22, changed.size(), changed.toString());
		assertTrue(changed.contains("hotm.Warm Heart"));
		assertTrue(gear.hotm(5));
		assertTrue(changed.contains("trees.crystaline"));
		assertEquals("{\"level\":50,\"max\":0,\"enabled\":false}", gear.seenJson("hotm.Warm Heart").toString());
		Gear.Perk crystalline = gear.perk("Crystalline", NOW);
		assertEquals(51, crystalline.level());
		assertEquals(0, crystalline.max());
		assertTrue(crystalline.enabled());
		Gear.Perk speedy = gear.perk("Speedy Mineman", NOW);
		assertEquals(42, speedy.level());
		assertEquals(50, speedy.max());
		assertTrue(speedy.enabled());
		// read w/ the omelette held: shown 42, its upgrade part buys 42, so his own is 41
		assertEquals(42, speedy.next());
		Gear.Perk warm = gear.perk("Warm Heart", NOW);
		assertEquals(50, warm.level());
		assertFalse(warm.enabled());
		// locked shows "Level 1/50" too
		Gear.Perk locked = gear.perk("Powder Buff", NOW);
		assertEquals(0, locked.level());
		assertEquals(50, locked.max());
		assertNull(gear.perk("Mining Speed", NOW));
	}

	// lore of a tier from the log 11-21_20-02. a locked one is made up, no log has it
	private static GearText.Slot tier(int tier, boolean unlocked) {
		List<String> lore = unlocked ? List.of("§7You have unlocked this tier. All", "§7perks and abilities on this tier are", "", "§a§lUNLOCKED")
				: List.of("§7Made up");
		return new GearText.Slot(tier, (unlocked ? "§a" : "§c") + "Tier " + tier, lore, null);
	}

	private static void tiers(Gear gear, int from, int to, int has) {
		List<GearText.Slot> slots = new ArrayList<>();
		for (int i = from; i <= to; i++) slots.add(tier(i, i <= has));
		slots.add(new GearText.Slot(49, "§cClose", List.of(), null));
		TEXT.screen(gear, "§rHeart of the Mountain", slots, null, NOW);
	}

	@Test
	void hotmTier() {
		Gear gear = new Gear();
		assertNull(gear.hotm(5));
		assertTrue(gear.hotm(0));
		// the menu shows 5 or 6 of them, 7 could still be higher up
		tiers(gear, 1, 5, 7);
		assertTrue(gear.hotm(5));
		assertNull(gear.hotm(6));
		tiers(gear, 5, 10, 7);
		assertTrue(gear.hotm(7));
		assertFalse(gear.hotm(8));
		assertFalse(gear.hotm(10));
		// back down: still known
		tiers(gear, 1, 5, 7);
		assertFalse(gear.hotm(8));
		Gear again = Gear.fromJson(gear.toJson().toString());
		assertEquals(gear.toJson(), again.toJson());
		assertFalse(again.hotm(8));
		tiers(gear, 5, 10, 10);
		assertTrue(gear.hotm(10));
		// another profile
		tiers(gear, 1, 5, 3);
		assertTrue(gear.hotm(3));
		assertFalse(gear.hotm(4));
		// scrolled up from 1 to 5, the top view starts at 6
		Gear low = new Gear();
		tiers(low, 1, 5, 3);
		tiers(low, 6, 10, 3);
		assertFalse(low.hotm(4));
		assertFalse(low.hotm(5));
		tiers(low, 1, 5, 5);
		assertTrue(low.hotm(5));
		// never read: nothing saved
		assertFalse(new Gear().toJson().has("hotm"));
	}

	// tab Pet widget, log 12-01, kept per place at a block hit
	@Test
	void tabPet() {
		List<String> lines = new ArrayList<>();
		first("tablist").getAsJsonArray("lines").forEach(l -> lines.add(l.getAsString()));
		Gear.Pet pet = TEXT.tabPet(lines, NOW);
		assertEquals("Scatha", pet.name());
		assertEquals(100, pet.level());
		assertNull(TEXT.tabPet(List.of("§e§lSkills:", " Mining 60"), NOW));
		Gear gear = new Gear();
		assertEquals(List.of("tunnels.pet"), TEXT.blockHit(gear, Place.TUNNELS.key, null, List.of(), pet, NOW));
		assertEquals("Scatha", gear.activePet("tunnels", NOW).name());
		assertNull(gear.activePet("shaft", NOW));
	}

	// worn armour at a hit beats the menu. one set: the last hit counts for both places
	@Test
	void oneArmourSet() {
		Gear gear = new Gear();
		feed(gear, screen("Stats & Equipment", "2026-12-01"), NOW);
		List<GearText.Slot> none = new ArrayList<>();
		for (int i = 0; i < 4; i++) none.add(null);
		TEXT.blockHit(gear, Place.TUNNELS.key, null, none, null, NOW);
		for (Place p : Place.values()) assertEquals(State.NONE, answer(gear, "divan_helmet", p).state());
		JsonObject data = new JsonObject();
		data.addProperty("id", "DIVAN_HELMET");
		gear.slot("shaft.helmet", new Gear.Item("Helmet of Divan", data), NOW + 1000);
		for (Place p : Place.values()) assertEquals(3, Owned.of(UPGRADES, gear).answer("divan_helmet", p, NOW + 1000).have().tier());
	}

	@Test
	void marks() {
		Gear gear = new Gear();
		assertEquals(State.NOT_SEEN, answer(gear, "cut_loose", Place.SHAFT).state());
		gear.mark("cut_loose", 2, NOW);
		has(gear, "cut_loose", Place.SHAFT, 2);
		gear.mark("frozen_skin", -1, NOW);
		assertEquals(State.NONE, answer(gear, "frozen_skin", Place.SHAFT).state());
		// a mark beats what was seen
		feed(gear, screen("Stats & Equipment", "2026-11-22"), NOW);
		gear.mark("belt_base", 2, NOW);
		has(gear, "belt_base", Place.SHAFT, 2);
		gear.unmark("belt_base");
		assertEquals(State.NONE, answer(gear, "belt_base", Place.SHAFT).state());
		// the level box: what u have, not the next one
		Owned owned = Owned.of(UPGRADES, gear);
		assertEquals(3, owned.level("cut_loose", NOW));
		assertEquals(0, owned.level("frozen_skin", NOW));
		assertNull(owned.level("attr_rotten_pickaxe", NOW));
		// marks dont age
		assertEquals(State.HAS, Owned.of(UPGRADES, gear).answer("cut_loose", Place.SHAFT, NOW + 400 * DAY).state());
	}

	// display choice: 30 days, then not seen again
	@Test
	void thirtyDays() {
		Gear gear = new Gear();
		TEXT.blockHit(gear, Place.SHAFT.key, drill(), List.of(), null, NOW);
		Owned owned = Owned.of(UPGRADES, gear);
		assertEquals(State.HAS, owned.answer("drill_lapidary", Place.SHAFT, NOW + 29 * DAY).state());
		assertEquals(State.NOT_SEEN, owned.answer("drill_lapidary", Place.SHAFT, NOW + 31 * DAY).state());
	}

	@Test
	void fileRoundTrip() {
		Gear gear = new Gear();
		feed(gear, screen("Stats & Equipment", "2026-12-01"), NOW);
		feed(gear, screen("(1/3) Pets", "2026-12-10"), NOW);
		feed(gear, screen("Heart of the Mountain", "2026-12-01"), NOW);
		TEXT.blockHit(gear, Place.SHAFT.key, drill(), List.of(), new Gear.Pet(NOW, "Glacite Golem", 100), NOW);
		gear.mark("cut_loose", 3, NOW);
		gear.synced(true);
		JsonObject json = gear.toJson();
		Gear back = Gear.fromJson(json.toString());
		assertEquals(json, back.toJson());
		has(back, "drill_lapidary", Place.SHAFT, 4);
		has(back, "cut_loose", Place.SHAFT, 3);
		assertEquals("Glacite Golem", back.activePet("shaft", NOW).name());
		assertEquals(List.of("version", "slots", "pages", "perks", "active_pet", "marks", "trees", "hotm", "tiers", "synced"), List.copyOf(json.keySet()));
		assertEquals("crystaline", back.trees(NOW).shaft());
	}

	// a newer version's key survives, after ours
	@Test
	void unknownKeySurvives() {
		JsonObject json = new Gear().toJson();
		JsonObject future = new JsonObject();
		future.addProperty("x", 1);
		json.add("future", future);
		JsonObject back = Gear.fromJson(json.toString()).toJson();
		assertEquals(future, back.get("future"));
		assertEquals("future", List.copyOf(back.keySet()).getLast());
	}

	@Test
	void missingAndBrokenFile(@TempDir Path dir) throws IOException {
		Path file = dir.resolve("progression.json");
		Gear none = new Gear();
		assertTrue(SmallFile.read(file, Gear::fromJson, none, "owned gear") == none);
		Files.writeString(file, "{\"slots\": {\"shaft.drill\": {\"at\": 1, \"data\": {}}}");
		Gear read = SmallFile.read(file, Gear::fromJson, none, "owned gear");
		assertTrue(read == none);
		assertFalse(Files.exists(file));
		try (Stream<Path> files = Files.list(dir)) {
			assertTrue(files.anyMatch(p -> p.getFileName().toString().matches("progression\\.json\\.\\d+\\.bad")));
		}
	}

	@Test
	void listing() {
		Gear gear = new Gear();
		feed(gear, screen("Stats & Equipment", "2026-12-01"), NOW);
		TEXT.blockHit(gear, Place.SHAFT.key, drill(), List.of(), null, NOW);
		List<String> lines = GearListing.lines(gear, UPGRADES, NOW);
		assertTrue(lines.get(1).contains("Glacial Divan's Drill"), lines.get(1));
		assertTrue(lines.get(2).contains("drill not seen"), lines.get(2));
		assertNotNull(lines.stream().filter(l -> l.contains("Not seen") && l.contains("Cut Loose")).findFirst().orElse(null));
	}
}
