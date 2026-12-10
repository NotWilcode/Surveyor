package dev.skysurveyor.gambler.hud;

import java.util.List;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.detection.Corpse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GamblerEntrySlotTest {
	@Test
	void reelsStartImmediatelyAndSettleWhenCorpseDataArrives() {
		assertTrue(GamblerEntrySlot.typeSpinning(0));
		assertFalse(GamblerEntrySlot.typeSpinning(200));
		assertTrue(GamblerEntrySlot.corpseSpinning(false));
		assertFalse(GamblerEntrySlot.corpseSpinning(true));
	}

	@Test
	void corpseReelsShowRealTypesAndEmptySlots() {
		List<Corpse> corpses = List.of(new Corpse("Lapis", false), new Corpse("Vanguard", false));
		assertEquals("Lapis", GamblerEntrySlot.corpseResult(corpses, 0));
		assertEquals("Vanguard", GamblerEntrySlot.corpseResult(corpses, 1));
		assertEquals("None", GamblerEntrySlot.corpseResult(corpses, 2));
	}

	@Test
	void eventPanelUsesOnlyTheTrackedServerEvent() {
		assertEquals("Fortunate Freezing", GamblerEntrySlot.serverEventText("Fortunate Freezing"));
		assertEquals("No server event", GamblerEntrySlot.serverEventText(null));
	}
}
