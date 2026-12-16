package dev.skysurveyor.journal;

import java.util.List;

import org.junit.jupiter.api.Test;

import static dev.skysurveyor.journal.EntryBuilder.entry;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FiestaUseTest {
	@Test
	void countsShaftsDuringTheFiesta() {
		FiestaUse use = FiestaUse.of(List.of(entry().fiesta(true, 0L).build(), entry().fiesta(false, 0L).build(),
				entry().fiesta(true, 60_500L).build()));
		assertEquals(new FiestaUse(2, 3), use);
		assertTrue(use.any());
	}

	@Test
	void olderShaftsDontCount() {
		FiestaUse use = FiestaUse.of(List.of(entry().build(), entry().fiesta(false, 0L).build()));
		assertEquals(new FiestaUse(0, 1), use);
		assertFalse(use.any());
	}
}
