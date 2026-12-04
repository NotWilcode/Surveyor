package dev.skysurveyor.badges;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.util.Resources;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BadgeListTest {
	@Test
	void builtInListHasPrinses() {
		BadgeList list = BadgeList.parse(String.join("\n", Resources.lines("/skysurveyor/badges.json")));
		BadgeList.Holder prinses = list.byName("prinses");
		assertEquals(UUID.fromString("a50427ae-48e9-4dfa-b44e-f2814d58eda0"), prinses.uuid());
		assertEquals(List.of(Role.DEVELOPER), prinses.roles());
		assertNull(prinses.note());
		assertTrue(list.updated().matches("\\d{4}-\\d\\d-\\d\\d"));
	}

	@Test
	void unknownRolesAndBadEntriesAreSkipped() {
		BadgeList list = BadgeList.parse("""
				{"players": [
				  {"uuid": "a50427ae-48e9-4dfa-b44e-f2814d58eda0", "name": "Prinses", "roles": ["developer", "wizard", "contributor", "developer"]},
				  {"uuid": "00000000-0000-0000-0000-000000000001", "name": "OnlyNew", "roles": ["wizard"]},
				  {"uuid": "not a uuid", "name": "BadUuid", "roles": ["developer"]},
				  {"uuid": "00000000-0000-0000-0000-000000000002", "name": "bad name!", "roles": ["developer"]},
				  {"uuid": "00000000-0000-0000-0000-000000000003", "name": "Helper", "roles": ["respected_miner"], "note": "Found the Jade route."},
				  "junk"
				]}""");
		assertEquals(2, list.holders().size());
		assertEquals(List.of(Role.DEVELOPER, Role.CONTRIBUTOR), list.byName("PRINSES").roles());
		assertEquals("Found the Jade route.", list.byName("helper").note());
		assertNull(list.byName("OnlyNew"));
		assertNull(list.byName("BadUuid"));
		assertNull(list.byName(null));
		assertEquals("", list.updated());
	}

	@Test
	void notAListThrows() {
		assertThrows(RuntimeException.class, () -> BadgeList.parse("{}"));
		assertThrows(RuntimeException.class, () -> BadgeList.parse("<html>404</html>"));
		assertThrows(RuntimeException.class, () -> BadgeList.parse("404: Not Found"));
	}

	@Test
	void cards() {
		assertEquals(List.of("§cSurveyor Developer", "§7Makes the Surveyor mod.", "", "§8Badge from Surveyor", "", "§c§lSPECIAL BADGE"),
				Role.DEVELOPER.card(null));
		assertEquals(List.of("§6Surveyor Contributor", "§7Helped make Surveyor.", "§7Bug reports and recordings.", "",
				"§8Badge from Surveyor", "", "§6§lLEGENDARY BADGE"), Role.CONTRIBUTOR.card(" Bug reports and recordings. "));
		assertEquals("§6§lLEGENDARY BADGE", Role.RESPECTED_MINER.card("").getLast());
		assertNull(Role.of("wizard"));
		assertEquals(Role.RESPECTED_MINER, Role.of("respected_miner"));
	}
}
