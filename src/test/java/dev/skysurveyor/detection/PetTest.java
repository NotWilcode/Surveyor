package dev.skysurveyor.detection;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.detection.ShaftEvent.PetOut;
import dev.skysurveyor.detection.ShaftEvent.ShaftLeft;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

// lines from nicks logs 12-06 to 12-14, Recordings/ for summoned + epic scatha
class PetTest {
	private static final PetParser PARSER = new PetParser(TextPatterns.defaults());
	private static final String GOLEM_TAB = "§r §7[Lvl 100] §6Glacite Golem";
	private static final String MAMMOTH_TAB = "§r §7[Lvl 100] §6Mammoth";
	private static final String AUTOPET_GOLEM = "§r§cAutopet §eequipped your §7[Lvl 100] §6Glacite Golem§e! §a§lVIEW RULE";
	private static final String AUTOPET_MAMMOTH = "§r§cAutopet §eequipped your §7[Lvl 100] §6Mammoth§e! §a§lVIEW RULE";
	private static final Pet GOLEM = new Pet("Glacite Golem", 100, '6');
	private static final Pet MAMMOTH = new Pet("Mammoth", 100, '6');

	private static List<String> tab(String petLine) {
		return List.of("§e§lPet:", petLine, "§r §b§lMAX LEVEL", "");
	}

	private static Shaft left(List<ShaftEvent> events) {
		return events.stream().filter(e -> e instanceof ShaftLeft).map(e -> ((ShaftLeft) e).shaft()).findFirst().orElseThrow();
	}

	@Test
	void readsTheTabWidget() {
		assertEquals(GOLEM_TAB, PARSER.tabLine(tab(GOLEM_TAB)));
		assertEquals(GOLEM, PARSER.tab(GOLEM_TAB));
		assertEquals(new Pet("Ghoul", 87, '6'), PARSER.tab("§r §7[Lvl 87] §6Ghoul"));
		assertEquals(new Pet("Griffin", 100, 'd'), PARSER.tab("§r §7[Lvl 100] §dGriffin"));
		assertEquals(Pet.NONE, PARSER.tab("§r §7No pet selected"));
		assertNull(PARSER.tabLine(List.of("§e§lStats:", "§r §6☘ Mining Fortune: §r§61,234")), "no widget = unknown");
		assertNull(PARSER.tab("§r §b§lMAX LEVEL"));
	}

	@Test
	void readsChat() {
		assertEquals(GOLEM, PARSER.chat(AUTOPET_GOLEM));
		assertEquals(new Pet("Scatha", 100, '5'), PARSER.chat("§r§cAutopet §eequipped your §7[Lvl 100] §5Scatha§e! §a§lVIEW RULE"));
		assertEquals(GOLEM, PARSER.chat("§aYou summoned your §7[Lvl 100] §6Glacite Golem§a!"));
		assertNull(PARSER.chat("§cAutopet rule triggered but couldn't find your pet!"));
		assertNull(PARSER.chat("§aYour §6Mole §aleveled up to level §950§a!"));
	}

	@Test
	void onlyALegendaryGolemHasPerfection() {
		assertEquals(1.0, GOLEM.perfection());
		assertEquals(0.92, new Pet("Glacite Golem", 92, '6').perfection(), 1e-9);
		assertEquals(0, new Pet("Glacite Golem", 100, '5').perfection());
		assertEquals(0, MAMMOTH.perfection());
		assertEquals(0, Pet.NONE.perfection());
	}

	@Test
	void averagesOverHitsWithAKnownPet() {
		List<ShaftEvent> events = new ArrayList<>();
		ShaftTracker tracker = new ShaftTracker(TextPatterns.defaults(), events::add);
		tracker.onWorldChange(0);
		tracker.onScoreboard(100, List.of("§711/21/26 §8m113BD TUNG_1"));
		// widget not there yet, these dont count
		tracker.onBlockHit(200);
		tracker.onBlockHit(300);
		tracker.onTabList(500, tab(GOLEM_TAB));
		for (int t = 1_000; t < 4_000; t += 1_000) tracker.onBlockHit(t);
		tracker.onChat(4_000, AUTOPET_MAMMOTH, List.of());
		// widget lags the chat, the old line again changes nothing
		tracker.onTabList(4_100, tab(GOLEM_TAB));
		tracker.onBlockHit(4_200);
		tracker.onTabList(5_000, tab(MAMMOTH_TAB));
		tracker.onWorldChange(6_000);
		Shaft shaft = left(events);
		assertEquals(0.75, shaft.perfection());
		assertEquals(List.of(new PetOut(GOLEM), new PetOut(MAMMOTH)), events.stream().filter(e -> e instanceof PetOut).toList());
		assertEquals(MAMMOTH, tracker.pet(), "kept over the world change");
	}

	// widget hidden, autopet says it on the last hit only
	@Test
	void mostlyUnknownIsNull() {
		List<ShaftEvent> events = new ArrayList<>();
		ShaftTracker tracker = new ShaftTracker(TextPatterns.defaults(), events::add);
		tracker.onWorldChange(0);
		tracker.onScoreboard(100, List.of("§711/21/26 §8m113BD TUNG_1"));
		for (int i = 0; i < 10; i++) tracker.onBlockHit(200 + i);
		tracker.onTabList(500, tab(MAMMOTH_TAB));
		tracker.onBlockHit(600);
		tracker.onWorldChange(1_000);
		Shaft shaft = left(events);
		assertNull(shaft.perfection());
	}

	@Test
	void noKnownPetIsNull() {
		List<ShaftEvent> events = new ArrayList<>();
		ShaftTracker tracker = new ShaftTracker(TextPatterns.defaults(), events::add);
		tracker.onWorldChange(0);
		tracker.onScoreboard(100, List.of("§711/21/26 §8m113BD TUNG_1"));
		tracker.onBlockHit(200);
		tracker.onWorldChange(1_000);
		Shaft shaft = left(events);
		assertNull(shaft.perfection());
	}
}
