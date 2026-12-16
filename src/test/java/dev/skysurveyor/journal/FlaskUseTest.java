package dev.skysurveyor.journal;

import java.util.List;

import org.junit.jupiter.api.Test;

import static dev.skysurveyor.journal.EntryBuilder.entry;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FlaskUseTest {
	@Test
	void countsShaftsWithTheFlaskRunning() {
		FlaskUse use = FlaskUse.of(List.of(entry().fiesta(true, 300_000L).build(), entry().fiesta(true, 0L).build(),
				entry().fiesta(false, 0L).build(), entry().fiesta(true, 60_500L).build()));
		assertEquals(new FlaskUse(2, 4, 360_500), use);
		assertTrue(use.any());
	}

	@Test
	void olderShaftsDontCount() {
		FlaskUse use = FlaskUse.of(List.of(entry().build(), entry().fiesta(true, 120_000L).build()));
		assertEquals(new FlaskUse(1, 1, 120_000), use);
		assertFalse(FlaskUse.of(List.of(entry().build())).any());
	}
}
