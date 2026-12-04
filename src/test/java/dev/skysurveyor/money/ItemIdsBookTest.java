package dev.skysurveyor.money;

import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ItemIdsBookTest {
	@Test
	void corpseBook() {
		// rec line "    Enchanted Book (Ice Cold I)"
		ItemIds ids = new ItemIds(n -> null, Map.of());
		assertEquals("ENCHANTMENT_ICE_COLD_1", ids.id("Enchanted Book (Ice Cold I)"));
		assertNull(ids.id("Enchanted Book"));
	}
}
