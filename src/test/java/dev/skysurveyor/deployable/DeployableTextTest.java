package dev.skysurveyor.deployable;

import java.util.List;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.deployable.DeployableText.Despawned;
import dev.skysurveyor.deployable.DeployableText.Removed;
import dev.skysurveyor.detection.ScoreboardParser;
import dev.skysurveyor.detection.TextPatterns;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DeployableTextTest {
	private final Deployables deployables = Deployables.defaults();
	private final DeployableText text = new DeployableText(TextPatterns.defaults(), deployables);

	@Test
	void fileHasTheFive() {
		assertEquals(List.of("WILL_O_WISP", "GLACITE_LANTERN", "TITANIUM_LANTERN", "MITHRIL_LANTERN", "LANTERN"),
				deployables.kinds().stream().map(Deployables.Kind::id).toList());
		assertEquals(30, deployables.range());
		assertTrue(deployables.byName("Will-o'-wisp").wholeShaft());
		assertTrue(deployables.byName("Glacite Lantern").wholeShaft());
		assertFalse(deployables.byName("Titanium Lantern").wholeShaft());
		assertFalse(deployables.byName("Mithril Lantern").wholeShaft());
		assertFalse(deployables.byName("Dwarven Lantern").wholeShaft());
		assertEquals('6', deployables.byName("Will-o'-wisp").color());
	}

	// stands from the game logs (12-06 21-51, 11-21 16-46, 11-21 20-37, 11-27 00-24)
	@Test
	void nameStandsOfAllFive() {
		assertStand("§6§lWill-o'-wisp §e300s", "Will-o'-wisp", 300);
		assertStand("§5Glacite Lantern §e242s", "Glacite Lantern", 242);
		assertStand("§9Titanium Lantern §e273s", "Titanium Lantern", 273);
		assertStand("§aMithril Lantern §e257s", "Mithril Lantern", 257);
		assertStand("§fDwarven Lantern §e173s", "Dwarven Lantern", 173);
		assertStand("§6§lWill-o'-wisp §e600s", "Will-o'-wisp", 600);
		assertStand("§6§lWill-o'-wisp §e1s", "Will-o'-wisp", 1);
	}

	// power orbs (12-03) + skyblock timers look alike
	@Test
	void powerOrbsAndOtherCountdownsDontCount() {
		assertNull(text.stand("§5Overflux §e60s"));
		assertNull(text.stand("§9Mana Flux §e60s"));
		assertNull(text.stand("§5§lBlack Hole"));
		assertNull(text.stand("§eTime left: §a1d 7h 20m 5s"));
		assertNull(text.stand("§6§lWill-o'-wisp"));
		assertNull(text.stand("§cWill-o'-wisp §e300"));
	}

	// plain names, the scan skips these before toLegacy
	@Test
	void quickLookSkipsOtherNames() {
		assertFalse(text.maybeStand("Overflux 60s"));
		assertFalse(text.maybeStand("Will-o'-wisp 300"));
		assertFalse(text.maybeStand("[Lvl 100] Glacite Golem"));
		assertTrue(text.maybeStand("Will-o'-wisp 300s "));
		assertTrue(text.maybeStand("§6Will-o'-wisp"), "cant tell w/ codes in it");
	}

	@Test
	void chatLines() {
		assertEquals(new Removed(deployables.byName("Will-o'-wisp")), text.chat("§eYour previous §6Will-o'-wisp §ewas removed!"));
		assertEquals(new Despawned(deployables.byName("Will-o'-wisp")), text.chat("§cYour Will-o'-wisp despawned."));
		// lanterns never logged, same words as the orbs (unconfirmed)
		assertEquals(new Removed(deployables.byName("Glacite Lantern")), text.chat("§eYour previous §5Glacite Lantern §ewas removed!"));
		// real orb lines (12-03)
		assertNull(text.chat("§eYour previous §5Overflux Power Orb §ewas removed!"));
		assertNull(text.chat("§cYour Overflux Power Orb despawned."));
		assertNull(text.chat("§cAutopet §eequipped your §7[Lvl 100] §6Glacite Golem§e! §a§lVIEW RULE"));
	}

	// held item 12-06
	@Test
	void carriedItem() {
		List<String> lore = List.of("§8Mining Deployable", "", "§6Ability: Deploy  §e§lRIGHT CLICK");
		assertEquals(deployables.byName("Will-o'-wisp"), text.item("§6Will-o'-wisp", lore));
		assertEquals(Deployables.UNKNOWN, text.item("§6Some New Lantern", lore));
		assertNull(text.item("§6Will-o'-wisp", List.of("§8Power Orb")));
		assertNull(text.item("§6Will-o'-wisp", List.of()));
	}

	// scoreboard line 2, 12-06
	@Test
	void server() {
		ScoreboardParser scoreboard = new ScoreboardParser(TextPatterns.defaults());
		assertEquals("m25G", scoreboard.server(List.of("§e§lSKYBLOCK", "§8§712/06/26 §8m25G")));
		assertEquals("m91BM", scoreboard.server(List.of("§e§lSKYBLOCK", "§8§712/06/26 §8m91§8§u§8§8BM")));
		assertNull(scoreboard.server(List.of("§e§lSKYBLOCK", "§8§712/06/26 §8m91§8§u§8§8BM ONYX_1")), "shaft");
		assertNull(scoreboard.server(List.of()));
	}

	@Test
	void fresh() {
		assertTrue(deployables.fresh(300));
		assertTrue(deployables.fresh(299));
		assertTrue(deployables.fresh(600));
		assertFalse(deployables.fresh(297));
		assertFalse(deployables.fresh(301));
		assertFalse(deployables.fresh(81));
	}

	private void assertStand(String legacy, String name, int seconds) {
		DeployableText.Stand stand = text.stand(legacy);
		assertEquals(name, stand.kind().name(), legacy);
		assertEquals(seconds, stand.seconds(), legacy);
		assertTrue(text.maybeStand(TextPatterns.strip(legacy)), legacy);
	}
}
