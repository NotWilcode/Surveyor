package dev.skysurveyor.portal;

import java.util.List;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.portal.PortalStands.Portal;
import dev.skysurveyor.portal.PortalStands.Stand;
import dev.skysurveyor.settings.PortalSettings.Whose;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PortalStandsTest {
	// rec 2026-11-21_16-46-12 t 9725, own name masked to You
	private static final String OWN = "§b[MVP§a+§b] You§a's Mineshaft Portal";
	private static final String CLICK = "§e§lClick to enter!";
	// rec 2026-11-21_19-12-23 t 44992
	private static final String OTHER = "§a[VIP] Player20§a's Mineshaft Portal";

	private final PortalStands stands = new PortalStands(TextPatterns.defaults());

	@Test
	void ownerFromTheNameStand() {
		assertEquals("You", stands.owner(OWN));
		assertEquals("Player20", stands.owner(OTHER));
		// no rank = no brackets
		assertEquals("Steve_1", stands.owner("§7Steve_1§a's Mineshaft Portal"));
		assertNull(stands.owner(CLICK));
		assertNull(stands.owner("§6§lWill-o'-wisp §e257s"));
	}

	@Test
	void boxAtTheNameStandsBlock() {
		stands.onScan(1_000, List.of(new Stand(1220022, OWN, -67.5, 145.8, 290.5), new Stand(1220023, CLICK, -67.5, 145.4, 290.5)));
		List<Portal> all = stands.all();
		assertEquals(1, all.size());
		Portal portal = all.getFirst();
		assertEquals(-68, portal.x());
		assertEquals(145, portal.y());
		assertEquals(290, portal.z());
		// rec: mined at block -67 146 284
		assertEquals(Math.hypot(0.5, 5.5), portal.distance(-66.5, 146.5, 284.5), 1e-9);
	}

	@Test
	void yoursOrAny() {
		stands.onScan(0, List.of(new Stand(1, OWN, 0.5, 64, 0.5), new Stand(2, OTHER, 10.5, 64, 0.5)));
		assertEquals(List.of("You"), owners(stands.shown("you", Whose.YOURS)));
		assertEquals(List.of("You", "Player20"), owners(stands.shown("You", Whose.ANY)));
		assertTrue(stands.shown(null, Whose.YOURS).isEmpty(), "no name = not yours");
	}

	@Test
	void hiddenOnceEntered() {
		stands.onScan(0, List.of(new Stand(1, OWN, 0.5, 64, 0.5)));
		assertEquals(1, stands.shown("You", Whose.YOURS).size());
		// entry seen after the warp, stands already gone
		stands.onWorldChange();
		stands.onScan(1_000, List.of());
		stands.onShaftEntered();
		// back in the same lobby: same portal, new stand id
		stands.onWorldChange();
		stands.onScan(60_000, List.of(new Stand(77, OWN, 0.5, 64, 0.5)));
		assertTrue(stands.shown("You", Whose.YOURS).isEmpty());
		assertEquals(1, stands.all().size(), "still known, just hidden");
		// next spawn somewhere else shows
		stands.onScan(70_000, List.of(new Stand(78, OWN, 20.5, 64, 0.5)));
		assertEquals(1, stands.shown("You", Whose.YOURS).size());
	}

	@Test
	void aNewPortalOnAnEnteredBlockShows() {
		stands.onScan(0, List.of(new Stand(1, OWN, 0.5, 64, 0.5)));
		stands.onWorldChange();
		stands.onShaftEntered();
		stands.onWorldChange();
		stands.onScan(60_000, List.of(new Stand(77, OWN, 0.5, 64, 0.5)));
		assertTrue(stands.shown("You", Whose.YOURS).isEmpty());
		// old one gone, new one spawns on the same block, msg after the stand
		stands.onScan(90_000, List.of());
		stands.onScan(90_500, List.of(new Stand(78, OWN, 0.5, 64, 0.5)));
		stands.onPortalSpawned(91_000);
		stands.onScan(91_500, List.of(new Stand(78, OWN, 0.5, 64, 0.5)));
		assertEquals(90_500, stands.shown("You", Whose.YOURS).getFirst().since());
	}

	@Test
	void aNewPortalAfterTheMsgShows() {
		stands.onScan(0, List.of(new Stand(1, OWN, 0.5, 64, 0.5)));
		stands.onShaftEntered();
		stands.onScan(30_000, List.of());
		stands.onPortalSpawned(40_000);
		stands.onScan(40_500, List.of(new Stand(2, OWN, 0.5, 64, 0.5)));
		assertEquals(1, stands.shown("You", Whose.YOURS).size());
	}

	@Test
	void anOldPortalStaysHiddenOnALaterSpawn() {
		stands.onScan(0, List.of(new Stand(1, OWN, 0.5, 64, 0.5)));
		stands.onShaftEntered();
		stands.onWorldChange();
		stands.onScan(60_000, List.of(new Stand(77, OWN, 0.5, 64, 0.5)));
		stands.onPortalSpawned(120_000);
		stands.onScan(120_500, List.of(new Stand(77, OWN, 0.5, 64, 0.5), new Stand(80, OWN, 20.5, 64, 0.5)));
		assertEquals(List.of(20), stands.shown("You", Whose.YOURS).stream().map(Portal::x).toList());
	}

	@Test
	void aBobbingStandKeepsItsAge() {
		// rec 11-21 19:12: Player20's stand went 147.2 to 146.8
		stands.onScan(0, List.of(new Stand(2419221, OTHER, -64.3, 147.2, 307.3)));
		stands.onScan(3_000, List.of(new Stand(2419221, OTHER, -64.3, 146.8, 307.4)));
		assertEquals(0, stands.all().getFirst().since());
	}

	@Test
	void forgottenAfterTenMinutes() {
		stands.onScan(0, List.of(new Stand(1, OWN, 0.5, 64, 0.5)));
		stands.onShaftEntered();
		stands.onScan(PortalStands.KEEP_MILLIS + 1, List.of());
		stands.onWorldChange();
		stands.onScan(PortalStands.KEEP_MILLIS + 2, List.of(new Stand(5, OWN, 0.5, 64, 0.5)));
		assertEquals(1, stands.shown("You", Whose.YOURS).size());
	}

	private static List<String> owners(List<Portal> portals) {
		return portals.stream().map(Portal::owner).toList();
	}
}
