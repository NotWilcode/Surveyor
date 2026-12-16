package dev.skysurveyor.journal;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.detection.ShaftEvent.PickaxeAbility;
import dev.skysurveyor.detection.ShaftEvent.ShaftEntered;
import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.journal.JournalStats.SessionSummary;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

// made up times
class PausesTest {
	private static final long SECOND = 1000;
	private static final long MINUTE = 60_000;
	private final List<BreakEntry> saved = new ArrayList<>();
	private final Journal journal = new Journal(TextPatterns.defaults(), () -> true, entry -> {
	});
	private boolean inMines = true;
	private final Pauses pauses = new Pauses(() -> inMines, journal::activeSession, saved::add);

	@Test
	void spawnSpotFromTheRecordings() {
		assertTrue(Pauses.nearSpawn(0.5, 128, 200.5));
		assertTrue(Pauses.nearSpawn(2.9, 128, 199.4));
		assertFalse(Pauses.nearSpawn(4.9, 128, 195.2), "a few steps off");
		assertFalse(Pauses.nearSpawn(0.5, 110, 200.5), "under it");
	}

	@Test
	void shortStopAfterAShaftIsNoPause() {
		journal.newSession(0);
		pauses.tick(MINUTE, true);
		pauses.tick(MINUTE + 9 * SECOND, true);
		assertFalse(pauses.paused());
		pauses.tick(MINUTE + 10 * SECOND - 1, false);
		assertFalse(pauses.paused());
		assertTrue(saved.isEmpty());
	}

	@Test
	void spawnPauseCountsFromLanding() {
		journal.newSession(0);
		pauses.tick(MINUTE, true);
		pauses.tick(MINUTE + 10 * SECOND, true);
		assertTrue(pauses.paused());
		assertEquals(new BreakEntry(1, 0, MINUTE, 3 * MINUTE, Pauses.SPAWN), pauses.current(3 * MINUTE));
		pauses.tick(5 * MINUTE, false);
		assertFalse(pauses.paused());
		assertEquals(List.of(new BreakEntry(1, 0, MINUTE, 5 * MINUTE, Pauses.SPAWN)), saved);
		assertEquals(4 * MINUTE, Breaks.counted(saved, 0, 5 * MINUTE, Breaks.BREAK_MILLIS), "no 2 min grace");
	}

	@Test
	void ownDelayMovesTheSpawnPause() {
		long[] delay = {3 * SECOND};
		Pauses own = new Pauses(() -> inMines, journal::activeSession, saved::add, () -> delay[0]);
		journal.newSession(0);
		own.tick(MINUTE, true);
		own.tick(MINUTE + 3 * SECOND - 1, true);
		assertFalse(own.paused());
		own.tick(MINUTE + 3 * SECOND, true);
		assertTrue(own.paused());
		assertEquals(new BreakEntry(1, 0, MINUTE, 2 * MINUTE, Pauses.SPAWN), own.current(2 * MINUTE), "still from landing");
		own.tick(3 * MINUTE, false);
		delay[0] = 60 * SECOND;
		own.tick(4 * MINUTE, true);
		own.tick(4 * MINUTE + 30 * SECOND, true);
		assertFalse(own.paused(), "read on every tick");
		assertEquals(Pauses.SPAWN_DELAY_MILLIS, TrackingTimes.DEFAULTS.pauseMillis());
	}

	@Test
	void commandPausesTillToggledBack() {
		journal.newSession(0);
		assertTrue(pauses.toggle(MINUTE));
		pauses.tick(2 * MINUTE, false);
		assertTrue(pauses.paused(), "not near spawn, still paused");
		assertFalse(pauses.toggle(4 * MINUTE));
		assertEquals(List.of(new BreakEntry(1, 0, MINUTE, 4 * MINUTE, Pauses.MANUAL)), saved);
	}

	// "paused, mined w/o unpausing, time stood still" (0.28.4-design)
	@Test
	void miningEndsTheManualPause() {
		journal.newSession(0);
		pauses.toggle(MINUTE);
		assertTrue(pauses.onBlockHit(3 * MINUTE));
		assertFalse(pauses.paused());
		assertFalse(pauses.manual());
		assertEquals(List.of(new BreakEntry(1, 0, MINUTE, 3 * MINUTE, Pauses.MANUAL)), saved);
		assertFalse(pauses.onBlockHit(4 * MINUTE), "once");
		assertEquals(1, saved.size());
	}

	@Test
	void abilityEndsTheManualPause() {
		journal.newSession(0);
		pauses.toggle(MINUTE);
		assertTrue(pauses.onEvent(new PickaxeAbility("Mining Speed Boost"), 2 * MINUTE));
		assertEquals(List.of(new BreakEntry(1, 0, MINUTE, 2 * MINUTE, Pauses.MANUAL)), saved);
	}

	@Test
	void shaftEntryEndsTheManualPause() {
		journal.newSession(0);
		pauses.toggle(MINUTE);
		assertTrue(pauses.onEvent(new ShaftEntered(null), 2 * MINUTE));
		assertFalse(pauses.paused());
		assertEquals(List.of(new BreakEntry(1, 0, MINUTE, 2 * MINUTE, Pauses.MANUAL)), saved);
	}

	@Test
	void hitOutsideTheMinesKeepsThePause() {
		journal.newSession(0);
		pauses.toggle(MINUTE);
		inMines = false;
		assertFalse(pauses.onBlockHit(2 * MINUTE), "not mining, same as MiningClock");
		assertTrue(pauses.paused());
	}

	@Test
	void hitLeavesTheSpawnPause() {
		journal.newSession(0);
		pauses.tick(MINUTE, true);
		pauses.tick(MINUTE + 10 * SECOND, true);
		assertFalse(pauses.onBlockHit(2 * MINUTE));
		assertTrue(pauses.paused());
		assertTrue(saved.isEmpty());
	}

	@Test
	void hitEndsManualButSpawnStillHolds() {
		journal.newSession(0);
		pauses.tick(MINUTE, true);
		pauses.tick(MINUTE + 10 * SECOND, true);
		pauses.toggle(2 * MINUTE);
		assertTrue(pauses.onBlockHit(3 * MINUTE));
		assertFalse(pauses.manual());
		assertTrue(pauses.paused(), "spawn holds it");
		assertTrue(saved.isEmpty(), "spawn kind, no split");
	}

	@Test
	void hitsWithoutAPauseDoNothing() {
		journal.newSession(0);
		assertFalse(pauses.onBlockHit(MINUTE));
		assertFalse(pauses.onEvent(new ShaftEntered(null), 2 * MINUTE));
		assertFalse(pauses.paused());
		assertTrue(saved.isEmpty());
	}

	@Test
	void noSessionHitDoesNothing() {
		pauses.toggle(MINUTE);
		assertFalse(pauses.onBlockHit(2 * MINUTE));
		assertFalse(pauses.onEvent(new ShaftEntered(null), 3 * MINUTE));
		assertTrue(saved.isEmpty());
	}

	@Test
	void endedTextSaysWhy() {
		assertEquals("§e[Surveyor] You started mining, so your pause is off.", Pauses.endedText(false, false));
		assertTrue(Pauses.endedText(true, true).contains("You entered a shaft") && Pauses.endedText(true, true).contains("Base Camp spawn"));
	}

	@Test
	void otherKindTakingOverGetsItsOwnEntry() {
		journal.newSession(0);
		pauses.tick(MINUTE, true);
		pauses.tick(MINUTE + 10 * SECOND, true);
		pauses.toggle(2 * MINUTE);
		// spawn still wins, no split
		assertTrue(saved.isEmpty());
		pauses.tick(3 * MINUTE, false);
		assertEquals(List.of(new BreakEntry(1, 0, MINUTE, 3 * MINUTE, Pauses.SPAWN)), saved);
		assertTrue(pauses.paused(), "manual still on");
		pauses.toggle(4 * MINUTE);
		assertEquals(new BreakEntry(1, 0, 3 * MINUTE, 4 * MINUTE, Pauses.MANUAL), saved.getLast());
		assertFalse(pauses.paused());
	}

	@Test
	void stopSavesTheOpenPauseAndTurnsManualOff() {
		journal.newSession(0);
		pauses.toggle(MINUTE);
		pauses.stop(11 * MINUTE);
		assertEquals(List.of(new BreakEntry(1, 0, MINUTE, 11 * MINUTE, Pauses.MANUAL)), saved);
		assertFalse(pauses.paused());
		assertFalse(pauses.manual());
		pauses.stop(12 * MINUTE);
		assertEquals(1, saved.size(), "nothing open, nothing saved");
	}

	@Test
	void newSessionEndsThePause() {
		journal.newSession(0);
		pauses.toggle(MINUTE);
		journal.newSession(5 * MINUTE);
		pauses.tick(5 * MINUTE, false);
		assertEquals(List.of(new BreakEntry(1, 0, MINUTE, 5 * MINUTE, Pauses.MANUAL)), saved, "saved in the old one");
		assertFalse(pauses.paused());
		assertFalse(pauses.manual(), "never carries over");
		assertNull(pauses.current(6 * MINUTE));
	}

	@Test
	void sessionRunningOutDropsThePause() {
		journal.newSession(0);
		pauses.toggle(MINUTE);
		assertTrue(pauses.paused(2 * MINUTE));
		// no keepAlive, so the session runs out
		assertFalse(pauses.paused(20 * MINUTE));
		assertFalse(pauses.manual());
		assertTrue(saved.isEmpty(), "no session to put it in");
		assertNull(pauses.toggle(21 * MINUTE), "nothing to pause");
	}

	@Test
	void spawnPauseStartsOverInANewSession() {
		journal.newSession(0);
		pauses.tick(MINUTE, true);
		pauses.tick(MINUTE + 10 * SECOND, true);
		journal.newSession(2 * MINUTE);
		pauses.tick(2 * MINUTE, true);
		assertEquals(List.of(new BreakEntry(1, 0, MINUTE, 2 * MINUTE, Pauses.SPAWN)), saved);
		assertTrue(pauses.paused(), "still at spawn");
		assertEquals(new BreakEntry(1, 2 * MINUTE, 2 * MINUTE, 3 * MINUTE, Pauses.SPAWN), pauses.current(3 * MINUTE));
	}

	@Test
	void noSessionNothingSaved() {
		pauses.toggle(MINUTE);
		assertNull(pauses.current(2 * MINUTE));
		pauses.toggle(2 * MINUTE);
		assertTrue(saved.isEmpty());
	}

	@Test
	void pauseKeepsTheSessionOpen() {
		journal.newSession(0);
		pauses.toggle(MINUTE);
		for (long t = MINUTE; t <= 30 * MINUTE; t += MINUTE) {
			pauses.tick(t, false);
			if (pauses.paused()) journal.keepAlive(t);
		}
		assertNotNull(journal.activeSession(40 * MINUTE), "15 min gap counts from the pause");
	}

	@Test
	void pauseInsideABreakCountsOnce() {
		// break 1 to 11 min, paused 3 to 8 min inside it
		BreakEntry gap = new BreakEntry(1, 0, MINUTE, 11 * MINUTE);
		BreakEntry pause = new BreakEntry(1, 0, 3 * MINUTE, 8 * MINUTE, Pauses.SPAWN);
		assertEquals(8 * MINUTE, Breaks.counted(List.of(gap, pause), 0, 11 * MINUTE, Breaks.BREAK_MILLIS));
		// pause over the grace, break part after it
		BreakEntry early = new BreakEntry(1, 0, MINUTE, 2 * MINUTE, Pauses.MANUAL);
		assertEquals(9 * MINUTE, Breaks.counted(List.of(gap, early), 0, 11 * MINUTE, Breaks.BREAK_MILLIS));
		assertEquals(5 * MINUTE, Breaks.paused(List.of(gap, pause), 0, 11 * MINUTE));
	}

	@Test
	void sessionRatesLeavePausesOut() {
		JournalEntry first = EntryBuilder.entry().sessionId(0).enteredAt(10 * MINUTE).durationMillis(5 * MINUTE).build();
		JournalEntry second = EntryBuilder.entry().sessionId(0).enteredAt(50 * MINUTE).durationMillis(10 * MINUTE).build();
		BreakEntry testing = new BreakEntry(1, 0, 20 * MINUTE, 30 * MINUTE, Pauses.MANUAL);
		SessionSummary session = JournalStats.sessions(List.of(first, second), List.of(), List.of(testing)).getFirst();
		assertEquals(50 * MINUTE, session.rateMillis());
	}
}
