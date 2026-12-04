package dev.skysurveyor.badges;

import java.util.List;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.detection.TextPatterns;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

// lore from recs 11-08 to 11-29 as recorded, other players' names swapped for made up ones
class LoreNamesTest {
	private final NameFinder names = NameFinder.lore(TextPatterns.defaults());

	private NameFinder.Spot one(String legacy) {
		return names.find(List.of(legacy));
	}

	@Test
	void auctionSeller() {
		String line = "§7Seller: §b[MVP§a+§b] Prinses";
		NameFinder.Spot spot = one(line);
		assertEquals("Prinses", spot.name());
		assertEquals(line.length(), spot.at());
		assertEquals("TunnelRat42", one("§7Seller: §6[MVP§c++§6] TunnelRat42").name());
		assertEquals("Mole_22", one("§7Seller: §a[VIP§6+§a] Mole_22").name());
		assertEquals("Mole_22", one("§7Seller: §b[MVP] Mole_22").name());
		// no rank
		assertEquals("Steel_Frost", one("§7Seller: §7Steel_Frost").name());
	}

	@Test
	void bazaarOrders() {
		assertEquals("Prinses", one("§r §7for §626k coins §7by §b[MVP§a+§b] Prinses").name());
		assertEquals("Prinses", one("§r §7for §641.8M coins §7by §b[MVP§a+§b] Prinses").name());
		assertEquals("Prinses", one("§r §7by §b[MVP§a+§b] Prinses").name());
		assertEquals("Prinses", one("§r §7at §63,053,611 coins §7each §8(total 12.2M) §7by §b[MVP§a+§b] Prinses").name());
		assertEquals("Prinses", one("§r §7worth §678 coins §7by §b[MVP§a+§b] Prinses").name());
	}

	@Test
	void trade() {
		String line = "§7Trading with §b[MVP§6+§b] Prinses§7.";
		NameFinder.Spot spot = one(line);
		assertEquals("Prinses", spot.name());
		assertEquals(line.indexOf("§7."), spot.at());
	}

	@Test
	void partyFinderMembers() {
		String line = "§r §bPrinses§f: §eArcher§b (§e37§b)";
		NameFinder.Spot spot = one(line);
		assertEquals("Prinses", spot.name());
		assertEquals(line.indexOf("§f:"), spot.at());
		assertEquals("Mole_22", one("§r §6Mole_22§f: §eTank§b (§e38§b)").name());
		assertEquals("Steel_Frost", one("§r §7Steel_Frost§f: §eBerserk§b (§e42§b)").name());
	}

	@Test
	void partyFinderMembersDevonian() {
		String line = "§r§8[§cA§8] §bPrinses §8[§e37 §7| §640§8] §8[§35.29K §7| §b7.0§8] §8[§a1:41§8]";
		NameFinder.Spot spot = one(line);
		assertEquals("Prinses", spot.name());
		assertEquals(line.indexOf(" §8[§e37"), spot.at());
		assertEquals("Mole_22", one("§r§8[§aT§8] §6Mole_22 §8[§e38 §7| §60§8] §8[§30.0 §7| §b0.0§8] §8[§cNO PB§8]").name());
	}

	@Test
	void partyFinderOtherLinesNeverMatch() {
		for (String line : List.of("§7Members: ", "§8 Empty", "§7Note: §fs+ know gyros", "§7Dungeon Level Required: §b40",
				"§r§eMissing: §7Berserk§7, §7Mage", "§7Floor: §bFloor VI", "§aClass Level: §f0-50", "§6Prinses's Party")) {
			assertNull(one(line), line);
		}
	}

	@Test
	void otherLoreWithByNeverMatches() {
		for (String line : List.of("§7Find items for sale by players", "§8Upgrade your Pickaxe Abilities by", "§7Find products by name!",
				"§7item by §a50%§7.", "§7Seller: §7Refreshing...", "§7Increases §c Strength §7by §a30§7.",
				"§7Craft this recipe by using a crafting", "§7Couldn't find any product by that", "§7Your Player67: §eAttaché",
				"§7Trading with Prinses", "")) {
			assertNull(one(line), line);
		}
	}
}
