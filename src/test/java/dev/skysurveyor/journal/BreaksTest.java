package dev.skysurveyor.journal;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.skysurveyor.detection.RecordingReplay;
import dev.skysurveyor.detection.RecordingReplay.Feed;
import dev.skysurveyor.detection.ShaftEvent;
import dev.skysurveyor.detection.ShaftEvent.PickaxeAbility;
import dev.skysurveyor.detection.ShaftEvent.ShaftEntered;
import dev.skysurveyor.detection.ShaftEvent.ShaftLeft;
import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.journal.JournalStats.SessionSummary;
import dev.skysurveyor.util.Guard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

// made up gaps, rec 5 has none over 43s. every gap over 30 s saved since 0.30.0-alpha.5
class BreaksTest {
	private static final long MINUTE = 60_000;
	private final List<BreakEntry> breaks = new ArrayList<>();
	private boolean inMines = true;
	private final Journal journal = new Journal(TextPatterns.defaults(), () -> inMines, entry -> {
	});
	private final Breaks tracker = new Breaks(() -> inMines, journal::activeSession, breaks::add);

	@Test
	void gapOverTwoMinutesIsABreak() {
		hit(0);
		hit(MINUTE);
		hit(6 * MINUTE);
		assertEquals(List.of(new BreakEntry(1, 0, 0, MINUTE), new BreakEntry(1, 0, MINUTE, 6 * MINUTE)), breaks);
		// 1st 2 min still count, the 1 min gap adds nothing
		assertEquals(3 * MINUTE, Breaks.counted(breaks, 0, 6 * MINUTE, Breaks.BREAK_MILLIS));
	}

	@Test
	void gapsUpTo30sArentSaved() {
		hit(0);
		hit(30_000);
		hit(55_000);
		assertTrue(breaks.isEmpty());
	}

	@Test
	void shortGapsArentBreaks() {
		hit(0);
		hit(2 * MINUTE);
		hit(3 * MINUTE + 59_000);
		assertEquals(2, breaks.size(), "saved, so a lower break after can count them");
		assertEquals(0, Breaks.counted(breaks, 0, 4 * MINUTE, Breaks.BREAK_MILLIS));
	}

	@Test
	void breakAfterIsAppliedWhenSummed() {
		hit(0);
		hit(MINUTE);
		hit(4 * MINUTE);
		assertEquals(4 * MINUTE, Breaks.counted(breaks, 0, 4 * MINUTE, 0));
		assertEquals(3 * MINUTE, Breaks.counted(breaks, 0, 4 * MINUTE, Breaks.SAVE_MILLIS));
		assertEquals(2 * MINUTE, Breaks.counted(breaks, 0, 4 * MINUTE, MINUTE));
		assertEquals(MINUTE, Breaks.counted(breaks, 0, 4 * MINUTE, Breaks.BREAK_MILLIS));
		assertEquals(0, Breaks.counted(breaks, 0, 4 * MINUTE, 3 * MINUTE));
		// pauses count whole whatever it is
		BreakEntry pause = new BreakEntry(1, 0, 5 * MINUTE, 6 * MINUTE, Pauses.MANUAL);
		assertEquals(MINUTE, Breaks.counted(List.of(pause), 0, 6 * MINUTE, 10 * MINUTE));
		JournalEntry shaft = EntryBuilder.entry().sessionId(0).enteredAt(4 * MINUTE).durationMillis(MINUTE).build();
		SessionSummary longer = JournalStats.sessions(List.of(shaft), List.of(), breaks, 10 * MINUTE).getFirst();
		SessionSummary shorter = JournalStats.sessions(List.of(shaft), List.of(), breaks, MINUTE).getFirst();
		assertEquals(5 * MINUTE, longer.rateMillis());
		assertEquals(3 * MINUTE, shorter.rateMillis());
		assertEquals(MINUTE, shorter.withBreaks(breaks, 2 * MINUTE).breakMillis());
		assertEquals(4 * MINUTE, JournalStats.allTime(List.of(shaft), List.of(), breaks, 2 * MINUTE).timeMillis());
	}

	@Test
	void breakAfterMovesTheHudMark() {
		long[] after = {Breaks.BREAK_MILLIS};
		Breaks own = new Breaks(() -> inMines, journal::activeSession, e -> {
		}, () -> after[0]);
		journal.onBlockHit(0);
		own.onBlockHit(0);
		assertNotNull(own.current(MINUTE));
		assertFalse(own.onBreak(2 * MINUTE), "2 min isnt over 2 min");
		assertTrue(own.onBreak(2 * MINUTE + 1));
		after[0] = 5 * MINUTE;
		assertFalse(own.onBreak(3 * MINUTE), "read on every ask");
	}

	@Test
	void pickaxeAbilityCountsAsMining() {
		hit(0);
		event(20_000, new PickaxeAbility("Pickobulus"));
		hit(45_000);
		assertTrue(breaks.isEmpty());
	}

	@Test
	void timeInAShaftAlwaysCounts() {
		hit(0);
		event(30_000, new ShaftEntered(null));
		// looting, campfire, afk: in a shaft, not mining
		event(12 * MINUTE, new ShaftLeft(null));
		hit(12 * MINUTE + 20_000);
		assertTrue(breaks.isEmpty());
	}

	@Test
	void breakAfterAShaftStartsAtTheExit() {
		hit(0);
		event(30_000, new ShaftEntered(null));
		event(MINUTE, new ShaftLeft(null));
		hit(7 * MINUTE);
		assertEquals(List.of(new BreakEntry(1, 0, MINUTE, 7 * MINUTE)), breaks);
	}

	@Test
	void breakEndsAtTheNextShaftEntry() {
		hit(0);
		event(5 * MINUTE, new ShaftEntered(null));
		assertEquals(List.of(new BreakEntry(1, 0, 0, 5 * MINUTE)), breaks);
	}

	@Test
	void hitsOutsideTheMinesDontEndABreak() {
		hit(0);
		inMines = false;
		// hub, garden
		hit(3 * MINUTE);
		inMines = true;
		hit(8 * MINUTE);
		assertEquals(List.of(new BreakEntry(1, 0, 0, 8 * MINUTE)), breaks);
	}

	@Test
	void noBreakAcrossSessions() {
		hit(0);
		hit(Journal.SESSION_GAP_MILLIS + MINUTE);
		assertTrue(breaks.isEmpty());
		assertEquals(Journal.SESSION_GAP_MILLIS + MINUTE, journal.activeSession(Journal.SESSION_GAP_MILLIS + MINUTE).id());
	}

	@Test
	void currentBreakForLiveRates() {
		hit(0);
		hit(10 * MINUTE);
		assertNull(tracker.current(10 * MINUTE + 30_000), "30 s isnt over 30 s");
		assertEquals(new BreakEntry(1, 0, 10 * MINUTE, 11 * MINUTE), tracker.current(11 * MINUTE), "counts 0 till 2 min");
		assertEquals(new BreakEntry(1, 0, 10 * MINUTE, 14 * MINUTE), tracker.current(14 * MINUTE));
		event(14 * MINUTE, new ShaftEntered(null));
		assertNull(tracker.current(20 * MINUTE), "in a shaft");
	}

	@Test
	void liveRateStopsFallingAfterTwoMinutes() {
		JournalEntry shaft = EntryBuilder.entry().sessionId(0).enteredAt(5 * MINUTE).durationMillis(MINUTE).build();
		SessionSummary session = new SessionSummary(0, List.of(shaft));
		hit(0);
		event(5 * MINUTE, new ShaftEntered(null));
		event(6 * MINUTE, new ShaftLeft(null));
		Double before = rate(session, 8 * MINUTE);
		Double later = rate(session, 14 * MINUTE);
		assertNotNull(before);
		assertEquals(before, later);
		assertEquals(1 * 60.0 / 8, later, 1e-9);
		// w/o breaks it kept falling
		assertEquals(1 * 60.0 / 14, session.perHour(1, 14 * MINUTE), 1e-9);
	}

	@Test
	void resumesAfterARestart() {
		Journal.Session session = journal.activeSession(0);
		assertNull(session);
		hit(0);
		Breaks restarted = new Breaks(() -> inMines, journal::activeSession, breaks::add);
		restarted.resume(0, 30_000);
		restarted.onBlockHit(6 * MINUTE);
		journal.onBlockHit(6 * MINUTE);
		assertEquals(List.of(new BreakEntry(1, 0, 30_000, 6 * MINUTE)), breaks);
	}

	@Test
	void sessionRatesLeaveBreaksOut() {
		JournalEntry first = EntryBuilder.entry().sessionId(0).enteredAt(10 * MINUTE).durationMillis(5 * MINUTE).build();
		JournalEntry second = EntryBuilder.entry().sessionId(0).enteredAt(50 * MINUTE).durationMillis(10 * MINUTE).build();
		// made up: 25 min selling, 23 of it a break
		BreakEntry selling = new BreakEntry(1, 0, 15 * MINUTE, 40 * MINUTE);
		SessionSummary session = JournalStats.sessions(List.of(first, second), List.of(), List.of(selling)).getFirst();
		assertEquals(60 * MINUTE, session.lengthMillis());
		assertEquals(23 * MINUTE, session.breakMillis());
		assertEquals(37 * MINUTE, session.rateMillis());
		assertEquals(2 * 60.0 / 37, session.shaftsPerHour(), 1e-9);
		assertEquals(37 * MINUTE, JournalStats.allTime(List.of(first, second), List.of(), List.of(selling)).timeMillis());
		// break after the last activity isnt in it
		BreakEntry after = new BreakEntry(1, 0, 60 * MINUTE, 70 * MINUTE);
		assertEquals(23 * MINUTE, session.withBreaks(List.of(selling, after)).breakMillis());
	}

	@Test
	void breaksOfOtherSessionsDontCount() {
		JournalEntry shaft = EntryBuilder.entry().sessionId(0).enteredAt(10 * MINUTE).durationMillis(5 * MINUTE).build();
		BreakEntry other = new BreakEntry(1, 99, MINUTE, 9 * MINUTE);
		assertEquals(0, JournalStats.sessions(List.of(shaft), List.of(), List.of(other)).getFirst().breakMillis());
	}

	@Test
	void fileRoundTrip(@TempDir Path dir) throws IOException {
		BreakEntry entry = new BreakEntry(BreakEntry.VERSION, 1_794_754_944_760L, 1_794_755_452_390L, 1_794_755_812_390L);
		JsonLinesFile<BreakEntry> file = new JsonLinesFile<>(dir.resolve("breaks.jsonl"), BreakEntry.class, e -> e.to() > e.from(), Runnable::run);
		file.append(entry);
		assertEquals(List.of(entry), file.read());
	}

	// rec 5: no gap over 43s, same rates
	@Test
	void recordingFiveHasNoBreaks() throws IOException {
		Replayed plain = replay(-1);
		assumeTrue(plain != null, "Recording not available");
		assertTrue(plain.breaks.stream().allMatch(b -> b.to() - b.from() <= 43_000), "none over 43 s");
		SessionSummary without = JournalStats.sessions(plain.entries, plain.mining, List.of()).getFirst();
		SessionSummary with = JournalStats.sessions(plain.entries, plain.mining, plain.breaks).getFirst();
		assertEquals(without.rateMillis(), with.rateMillis());
		assertEquals(without.lengthMillis(), with.rateMillis());
		assertEquals(without.shaftsPerHour(), with.shaftsPerHour());
	}

	// same + made up 10 min pause after the 10th shaft
	@Test
	void recordingFiveWithAMadeUpBreak() throws IOException {
		Replayed plain = replay(-1);
		assumeTrue(plain != null, "Recording not available");
		Replayed paused = replay(10);
		List<BreakEntry> over = paused.breaks.stream().filter(b -> b.to() - b.from() > Breaks.BREAK_MILLIS).toList();
		assertEquals(1, over.size());
		BreakEntry pause = over.getFirst();
		long before = pause.to() - pause.from() - 10 * MINUTE;
		assertTrue(before >= 0 && before < Breaks.BREAK_MILLIS, "gap there w/o the pause " + before);
		SessionSummary original = JournalStats.sessions(plain.entries, plain.mining, List.of()).getFirst();
		SessionSummary session = JournalStats.sessions(paused.entries, paused.mining, paused.breaks).getFirst();
		assertEquals(original.shafts(), session.shafts());
		assertEquals(original.lengthMillis() + 10 * MINUTE, session.lengthMillis());
		// only the 1st 2 min of the whole gap count
		assertEquals(original.rateMillis() + Breaks.BREAK_MILLIS - before, session.rateMillis());
	}

	private record Replayed(List<JournalEntry> entries, List<MiningEntry> mining, List<BreakEntry> breaks) {
	}

	// pauseAfter -1 = no pause
	private static Replayed replay(int pauseAfter) throws IOException {
		Path recording = RecordingReplay.RECORDINGS.resolve("2026-11-15_16-10-29.jsonl");
		if (!Files.exists(recording)) return null;
		long errors = Guard.errorCount();
		Feed feed = new Feed(TextPatterns.defaults());
		long offset = 0;
		for (JsonObject record : RecordingReplay.read(recording)) {
			if (offset == 0 && feed.entries().size() == pauseAfter && RecordingReplay.type(record).equals("block_hit")) offset = 10 * MINUTE;
			record.addProperty("t", RecordingReplay.time(record) + offset);
			feed.accept(record);
		}
		assertEquals(errors, Guard.errorCount());
		return new Replayed(feed.entries(), feed.mining(), feed.breaks());
	}

	private Double rate(SessionSummary session, long now) {
		return session.withBreaks(tracker.current(now) == null ? List.of() : List.of(tracker.current(now))).perHour(1, now);
	}

	private void hit(long at) {
		journal.onBlockHit(at);
		tracker.onBlockHit(at);
	}

	// no real shaft, session stays up w/o it
	private void event(long at, ShaftEvent event) {
		if (!(event instanceof ShaftLeft)) journal.onEvent(event, at);
		tracker.onEvent(event, at);
	}
}
