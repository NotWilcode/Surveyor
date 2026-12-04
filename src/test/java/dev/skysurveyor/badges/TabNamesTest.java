package dev.skysurveyor.badges;

import java.util.List;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.detection.TextPatterns;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

// tab lines from recs 11-08 to 11-29 (legacy as recorded), other players' names swapped for made up ones
class TabNamesTest {
	private final NameFinder names = NameFinder.tab(TextPatterns.defaults());

	private NameFinder.Spot one(String legacy) {
		return names.find(List.of(legacy));
	}

	@Test
	void hypixelsPlayerColumn() {
		String line = "§8[§d338§8] §bPrinses §7α";
		NameFinder.Spot spot = one(line);
		assertEquals("Prinses", spot.name());
		// after everything, emblem + ironman included
		assertEquals(line.length(), spot.at());
		assertEquals("§7", spot.carry());
		String spaced = "§8[§3263§8] §bMole22 ";
		assertEquals(spaced.length() - 1, one(spaced).at());
		assertEquals("Prinses", one("§8[§d341§8] §bPrinses §6§l⸕").name());
		assertEquals("TunnelRat42", one("§8[§5393§8] §bTunnelRat42 §b§lᛝ§7♲").name());
		assertEquals("Ice_Crawler", one("§8[§4599§8] §bIce_Crawler §b🐸").name());
		assertEquals("Mole22", one("§8[§3263§8] §bMole22").name());
		assertEquals("lapislad", one("§8[§715§8] §7lapislad").name());
		assertEquals("GreenGem", one("§8[§2180§8] §aGreenGem §7§l⚝§7♲").name());
	}

	@Test
	void realEntriesBelowTheColumn() {
		// team prefix + name + suffix, the order toLegacy gives
		String line = "§b§8[§d338§8] §b§bPrinses§b §7α";
		NameFinder.Spot spot = one(line);
		assertEquals("Prinses", spot.name());
		assertEquals(line.length(), spot.at());
		assertEquals("Mole22", one("§b§8[§3263§8] §b§bMole22").name());
		assertEquals("Frost", one("§7§8[§e91§8] §7§7Frost§7 §7❂").name());
	}

	@Test
	void asPieces() {
		// prefix, name, suffix as the team formats it
		NameFinder.Spot spot = names.find(List.of("[", "338", "] ", "Prinses", " ", "α"));
		assertEquals("Prinses", spot.name());
		assertEquals(5, spot.piece());
		assertEquals(1, spot.at());
		assertEquals(3, names.find(List.of("[", "338", "] ", "Prinses")).piece());
	}

	@Test
	void otherColumnsNeverMatch() {
		for (String line : List.of("§r         §a§lPlayers §f(23)", "§7and 4 other players...", "§r               §3§lInfo",
				"§b§lArea: §7Dwarven Mines", "§r Server: §8mini18BU", "§r §7[Lvl 100] §5Scatha", "§r SB Level§f: §8[§d338§8] §b16§3/§b100 XP",
				"§e§lProfile: §aApple", "§r 1) §7EMPTY", "§r §9Lapis§f: §a§lLOOTED", "§r §bGlacite Mineshafts§f: §c0§7/§a2,000",
				"§r Mining Speed: §65309", "§e§lEvent: §5Year of the Witch", "§0Goblin ", "§0Ice Walker", "§rH_RM", "§7Prinses", "")) {
			assertNull(one(line), line);
		}
	}
}
