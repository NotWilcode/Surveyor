package dev.skysurveyor.badges;

import java.util.List;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.detection.TextPatterns;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

// all chat lines from rec 11-08 (legacy + its text pieces), party/guild/private made up, never recorded
class NameFinderTest {
	private final NameFinder names = NameFinder.chat(TextPatterns.defaults());

	private NameFinder.Spot one(String legacy) {
		return names.find(List.of(legacy));
	}

	@Test
	void allChatAsOneLegacyString() {
		String line = "§8[§d338§8] §7α §b[MVP§a+§b] Prinses§f: fiesta flask";
		NameFinder.Spot spot = one(line);
		assertEquals("Prinses", spot.name());
		assertEquals(0, spot.piece());
		assertEquals(line.indexOf("§f:"), spot.at());
		assertEquals("§b", spot.carry());
	}

	@Test
	void allChatAsPieces() {
		// how the component splits, one piece per style
		List<String> pieces = List.of("[", "338", "] ", "α ", "[MVP", "+", "] Prinses", ": fiesta flask");
		NameFinder.Spot spot = names.find(pieces);
		assertEquals("Prinses", spot.name());
		assertEquals(6, spot.piece());
		assertEquals("] Prinses".length(), spot.at());
		assertEquals("", spot.carry());
	}

	@Test
	void otherAllChatLines() {
		assertEquals("GhostBlade830", one("[109] ❂ §a[VIP] GhostBlade830§f: cole is such a scammer give me more refined minerals").name());
		assertEquals("KarmaOk", one("[64] §a[VIP§6+§a] KarmaOk§f: whats a good place to mine coal?").name());
		assertEquals("Gusbanan", one("[300] ⌬ §b[MVP§d+§b] Gusbanan§f: but the tita overall is better").name());
		assertEquals("Matsuro_06", one("[89] ⚝ §b[MVP] Matsuro_06§f: royal mines").name());
		assertEquals("GoldenFishTank", one("[68] §a[VIP] GoldenFishTank§f: ye i get that but wont a titanium drill").name());
		// no rank, no emblem (rec 11-11)
		assertEquals("Chi_Wa_", one("[20] §7Chi_Wa_§7: go to ice wall and then through the gate").name());
	}

	@Test
	void colonInTheMessageDoesntMoveTheName() {
		assertEquals("Chi_Wa_", one("[20] §7Chi_Wa_§7: note: go left").name());
		assertEquals("Prinses", one("[338] α [MVP+] Prinses: a: b").name());
	}

	@Test
	void badgeGoesAfterTheIronmanSymbol() {
		// ♲ after the name like the is-holding lines (rec 11-15), chat w/ it unconfirmed
		String line = "§8[§f55§8] §6[MVP§5++§6] Scathas§f §7♲§7: hi";
		NameFinder.Spot spot = one(line);
		assertEquals("Scathas", spot.name());
		assertEquals(line.indexOf("§7: hi"), spot.at());
	}

	@Test
	void partyGuildAndPrivate() {
		assertEquals("Prinses", one("§9Party §8> §b[MVP§a+§b] Prinses§f: warping in 5").name());
		assertEquals("Prinses", one("§3Co-op > §b[MVP§a+§b] Prinses§f: hi").name());
		assertEquals("Prinses", one("§dFrom §b[MVP§a+§b] Prinses§7: hi").name());
		assertEquals("Prinses", one("§dTo §b[MVP§a+§b] Prinses§7: hi").name());
		assertEquals("Someone", one("§dFrom §7Someone§7: hi").name());
		String guild = "§2Guild > §b[MVP§a+§b] Prinses §3[Officer]§f: hi";
		NameFinder.Spot spot = one(guild);
		assertEquals("Prinses", spot.name());
		assertEquals(guild.indexOf(" §3[Officer]"), spot.at());
	}

	@Test
	void guestAndIslandRankOnAnIsland() {
		// "§a[✌] " before the rank from skyhanni's guest pattern, island rank made up, never recorded
		String guest = "§8[§d342§8] §a[✌] §6[MVP§5++§6] Prinses§f: hi";
		NameFinder.Spot spot = one(guest);
		assertEquals("Prinses", spot.name());
		assertEquals(guest.indexOf("§f: hi"), spot.at());
		assertEquals("Prinses", one("[342] α [✌] [MVP++] Prinses: hi").name());
		assertEquals("Prinses", one("[342] §a[✌] Prinses§7: hi").name());
		assertEquals("Prinses", one("[394] §e[Builder] §b[MVP§a+§b] Prinses§f: hi").name());
	}

	@Test
	void privateUseEmblem() {
		// latest.log 12-06: emblem is a pack glyph now, U+E102
		assertEquals("Prinses", one("§8[§d342§8] §c\uE102 §6[MVP§5++§6] Prinses§f: now you see?").name());
	}

	@Test
	void notPlayerChat() {
		assertNull(one("§aFriend > §aLoomi64 §ejoined."));
		assertNull(one("§2Guild > §aSomeone §ejoined."));
		assertNull(one("§8[§a129§8] §b§lᛝ §b[MVP§c+§b] Someone§f§7 is holding §8[§bLustrous Divan's Drill§8]"));
		assertNull(one("[NPC] Emissary Braum: hi"));
		assertNull(one("§5§lWOW! §aYou found a §bGlacite Mineshaft §aportal!"));
		assertNull(one("[Sacks] +1,234 items. (Last 10s.)"));
		assertNull(one(""));
	}

	@Test
	void carryKeepsTheLastColourAndItsFormats() {
		assertEquals("§b§l", NameFinder.carry("§8x §b§lname"));
		assertEquals("", NameFinder.carry("§b§lx§r name"));
		assertEquals("§a", NameFinder.carry("§l§ax"));
		assertEquals("", NameFinder.carry("plain"));
	}

	@Test
	void codesDontRunAcrossPieces() {
		// lone § at a piece end eats nothing in game
		NameFinder.Spot spot = names.find(List.of("[20] Someone§", "b: hi"));
		assertNull(spot);
	}
}
