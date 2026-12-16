package dev.skysurveyor.report;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.recorder.NameMask;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class GearTest {
	private static final ZoneId ZONE = ZoneId.of("Europe/Amsterdam");
	// tab list of the 12-04 recording, masked + cut
	private static final List<String> TAB = List.of(
			"§r         §a§lPlayers §f(23)",
			"§8[§d341§8] §6You §f",
			"§r Mist§f: §7for 19m §7",
			"",
			"§e§lPet:",
			"§r §7[Lvl 92] §6Tarantula",
			"§r §e936,276.5§6/§e1.1M XP §6(85%)",
			"",
			"§e§lProfile: §aApple",
			"§r Bank: §61B",
			"",
			"§e§lStats:",
			"§r Mining Speed: §63715",
			"§r Pristine: §52",
			"§r Cold Resistance: §b18",
			"§r Gemstone Spread: §e2",
			"§6§8[§c453§8] §6§6Player48§6 §f");

	@Test
	void widgetsAsTheTabListHasThem() {
		assertEquals(List.of("Pet:", "  [Lvl 92] Tarantula", "  936,276.5/1.1M XP (85%)", "Stats:", "  Mining Speed: 3715", "  Pristine: 2",
				"  Cold Resistance: 18", "  Gemstone Spread: 2"), Gear.widgets(TAB, TextPatterns.defaults()));
	}

	@Test
	void toolArmorAndWidgets() {
		long at = ZonedDateTime.of(2026, 12, 4, 19, 42, 0, 0, ZONE).toInstant().toEpochMilli();
		Gear.Item drill = new Gear.Item("§5Titanium Drill DR-X655", List.of("§7Breaking Power 9", "", "§7Mining Speed: §a+1,580"), at);
		List<String> lines = Gear.lines(drill, Arrays.asList("§6Divan's Helmet", null, "§6Divan's Leggings", "§6Divan's Boots"), TAB,
				TextPatterns.defaults(), ZONE);
		assertEquals(List.of("Read when the report was made", "Tool: Titanium Drill DR-X655 (last mined w/ at 19:42)", "  Breaking Power 9",
				"  Mining Speed: +1,580", "Armor: Divan's Helmet, none, Divan's Leggings, Divan's Boots"), lines.subList(0, 5));
		assertEquals("Stats:", lines.get(8));
		// bank is a widget we dont copy
		assertFalse(String.join("\n", lines).contains("Bank"));
	}

	@Test
	void heldNowOrNothing() {
		List<String> none = List.of();
		List<String> armor = Arrays.asList(null, null, null, null);
		assertEquals("Tool: none in hand, no block mined since the game started", Gear.lines(null, armor, none, TextPatterns.defaults(), ZONE).get(1));
		Gear.Item held = new Gear.Item("§aStonk", List.of(), -1);
		List<String> lines = Gear.lines(held, armor, none, TextPatterns.defaults(), ZONE);
		assertEquals("Tool: Stonk (in hand, no block mined since the game started)", lines.get(1));
		assertEquals("Armor: none, none, none, none", lines.get(2));
		assertEquals("Pet and Stats: not in the tab list", lines.get(3));
	}

	@Test
	void namesInLoreMasked() {
		NameMask mask = NameMask.defaults();
		mask.update("Steve_42", List.of("Alex_99"));
		Scrub scrub = new Scrub(mask);
		Gear.Item gift = new Gear.Item("§6Steve_42's Drill", List.of("§8Gifted by Alex_99"), 0);
		String text = String.join("\n", Gear.lines(gift, Arrays.asList(null, null, null, null), TAB, TextPatterns.defaults(), ZONE).stream()
				.map(scrub::line).toList());
		assertFalse(text.contains("Steve_42") || text.contains("Alex_99"), text);
	}
}
