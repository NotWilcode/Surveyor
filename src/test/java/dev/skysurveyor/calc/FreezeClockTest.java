package dev.skysurveyor.calc;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.detection.Shaft.ColdStep;
import dev.skysurveyor.journal.EntryBuilder;
import dev.skysurveyor.journal.JournalEntry;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

// made up from the formula, read 1/s like the scoreboard
class FreezeClockTest {
	// cold res 131: 763.3 s, 1008 w/ a campfire (ColdModelTest)
	private static final double PER_COLD = ColdModel.perCold(131);

	// cold 0 at 1 s, then 1st whole sec after each builds
	private static List<ColdStep> shaft(double perCold, int upTo) {
		List<ColdStep> steps = new ArrayList<>();
		steps.add(new ColdStep(1_000, 0));
		for (int cold = 1; cold <= upTo; cold++) steps.add(new ColdStep(seen(cold, perCold), -cold));
		return steps;
	}

	private static long seen(double built, double perCold) {
		return (long) Math.ceil(ColdModel.secondsUntil(built, perCold)) * 1000;
	}

	@Test
	void fitsThePaceOfThisShaft() {
		// error left = the 1 s scoreboard lag
		assertEquals(763_333, FreezeClock.freezeAt(shaft(PER_COLD, 10), null), 8_000);
		assertEquals(763_333, FreezeClock.freezeAt(shaft(PER_COLD, 50), null), 3_000);
		assertEquals(763_333, FreezeClock.freezeAt(shaft(PER_COLD, 99), null), 1_500);
	}

	@Test
	void needsAFewChangesWithoutAJournal() {
		assertNull(FreezeClock.freezeAt(List.of(), null));
		assertNull(FreezeClock.freezeAt(shaft(PER_COLD, 4), null));
		assertNotNull(FreezeClock.freezeAt(shaft(PER_COLD, 6), null));
	}

	@Test
	void startsFromTheJournal() {
		// on entering, before any cold
		assertEquals(763_333, FreezeClock.freezeAt(List.of(), PER_COLD), 1);
		// 1 change seen a second late = 4 s at the end
		assertEquals(763_333, FreezeClock.freezeAt(shaft(PER_COLD, 2), PER_COLD), 5_000);
	}

	@Test
	void thisShaftWinsOverTheJournal() {
		// journal says 131, +10 buff here: 785.6 s
		double buffed = ColdModel.perCold(141);
		assertEquals(785_556, FreezeClock.freezeAt(shaft(buffed, 60), PER_COLD), 4_000);
	}

	@Test
	void mobHitsDontCountAsPace() {
		// rec 5, 2nd jasper: 2 -> 4 -> 5 in 4 s
		List<ColdStep> steps = new ArrayList<>(shaft(PER_COLD, 2));
		long hit = steps.getLast().millis();
		steps.add(new ColdStep(hit + 1_000, -4));
		steps.add(new ColdStep(hit + 4_000, -5));
		double built = ColdModel.exposure((hit + 4_000) / 1000.0) / PER_COLD;
		for (int cold = 6; cold <= 40; cold++) steps.add(new ColdStep(seen(built + cold - 5, PER_COLD), -cold));
		// 3 cold early = about 35 s sooner
		long expected = Math.round(ColdModel.secondsUntil(built + 95, PER_COLD) * 1000);
		assertEquals(expected, FreezeClock.freezeAt(steps, null), 3_000);
	}

	@Test
	void aCampfireMovesTheFreeze() {
		List<ColdStep> steps = new ArrayList<>(shaft(PER_COLD, 80));
		steps.add(new ColdStep(steps.getLast().millis() + 2_000, -30));
		assertEquals(1_008_000, FreezeClock.freezeAt(steps, null), 4_000);
	}

	@Test
	void noGuessWhenTheModStartedMidShaft() {
		List<ColdStep> steps = List.of(new ColdStep(1_000, -40), new ColdStep(6_000, -41), new ColdStep(11_000, -42),
				new ColdStep(16_000, -43), new ColdStep(21_000, -44), new ColdStep(26_000, -45), new ColdStep(31_000, -46));
		assertNull(FreezeClock.freezeAt(steps, PER_COLD));
	}

	@Test
	void priorIsTheMedianOfTheJournalsFreezes() {
		List<JournalEntry> entries = List.of(
				frozen(763_333).build(),
				// left by the exit, says nothing
				EntryBuilder.entry().durationMillis(500_000).exit("BYE").build(),
				// campfire at 80 cold: 150 to build
				frozen(1_008_000).campfiresAt(List.of(700_000L)).campfireColds(List.of(-80)).build(),
				// campfire at 30 cold wasted 20 of it, left out
				frozen(900_000).campfiresAt(List.of(300_000L)).campfireColds(List.of(-30)).build(),
				frozen(763_333).build());
		assertEquals(PER_COLD, FreezeClock.prior(entries), 0.001);
		assertNull(FreezeClock.prior(List.of()));
	}

	// nicks journal 12-02 16:31, SAPP_1: BYE at -79 after 637.4 s
	@Test
	void aShaftLeftColdSaysThePaceToo() {
		FreezeClock.Prior prior = FreezeClock.prior(List.of(left(637_394, -79)), 5);
		assertEquals(0, prior.froze());
		assertEquals(1, prior.left());
		// 12:36, not the 10:37 he stayed. his 5 deaths that day: 12:18 to 12:54
		assertEquals(756.2, ColdModel.secondsUntil(ColdModel.FREEZE_COLD, prior.perCold()), 0.1);
		assertEquals("1 you left at 50❄ or more", prior.mix());
	}

	// nicks journal 12-02, oldest first: 16:01 CITR_C, 16:16 AQUA_2, 16:31 SAPP_1, 21:16 JADE_1, 21:41 ONYX_1, 21:59 JADE_1
	@Test
	void newestOfBothKindsTogether() {
		List<JournalEntry> entries = List.of(frozen(746_118).build(), frozen(774_173).build(), left(637_394, -79), frozen(745_132).build(),
				frozen(737_524).build(), frozen(743_206).build());
		FreezeClock.Prior prior = FreezeClock.prior(entries, 5);
		assertEquals(4, prior.froze());
		assertEquals(1, prior.left());
		assertEquals(5, prior.shafts());
		// middle of the newest 5 = the 21:16 jade. his 5 deaths alone gave the same 12:25
		assertEquals(745.132, ColdModel.secondsUntil(ColdModel.FREEZE_COLD, prior.perCold()), 0.001);
		assertEquals("4 you froze in, 1 you left at 50❄ or more", prior.mix());
		assertEquals("1 you froze in", FreezeClock.prior(List.of(frozen(745_132).build()), 5).mix());
	}

	@Test
	void tooWarmOrUnknownSaysNothing() {
		List<JournalEntry> entries = List.of(
				// nicks journal 11-27 00:48, PERI_1: BYE at -29 after 286.9 s
				left(286_911, -29),
				// 11-18 14:35, JASP_1: WARP at 0 after 353.8 s
				EntryBuilder.entry().durationMillis(353_841).exit("WARP").coldAtExit(0).build(),
				// 11-24 19:24, ONYX_1: UNKNOWN. made longer + colder here, an unknown exit has no time u can trust
				EntryBuilder.entry().durationMillis(697_678).exit("UNKNOWN").coldAtExit(-90).build(),
				// no cold line seen
				EntryBuilder.entry().durationMillis(700_000).exit("BYE").build(),
				// 1 under the floor
				left(600_000, -(FreezeClock.MIN_EXIT_COLD - 1)));
		assertNull(FreezeClock.prior(entries, 5));
	}

	@Test
	void campfiresAndWarpsCount() {
		// nicks journal 11-17 22:46, JASP_1: froze after 1042.7 s, campfire at -89 = 150 cold. 13:09 w/o it
		FreezeClock.Prior death = FreezeClock.prior(
				List.of(frozen(1_042_739).campfiresAt(List.of(731_587L)).campfireColds(List.of(-89)).build()), 5);
		assertEquals(789.1, ColdModel.secondsUntil(ColdModel.FREEZE_COLD, death.perCold()), 0.1);
		// made up from the formula: campfire at -80, left at -60 = 110 cold built
		long inside = Math.round(ColdModel.secondsUntil(110, PER_COLD) * 1000);
		JournalEntry warmed = EntryBuilder.entry().durationMillis(inside).exit("BYE").coldAtExit(-60).campfiresAt(List.of(700_000L))
				.campfireColds(List.of(-80)).build();
		assertEquals(PER_COLD, FreezeClock.prior(List.of(warmed), 5).perCold(), 0.001);
		// campfire at -30 wasted some, says nothing
		JournalEntry wasted = EntryBuilder.entry().durationMillis(inside).exit("BYE").coldAtExit(-60).campfiresAt(List.of(300_000L))
				.campfireColds(List.of(-30)).build();
		assertNull(FreezeClock.prior(List.of(wasted), 5));
		// his 3 warps were all warm, so made up: -60 by warp
		JournalEntry warp = EntryBuilder.entry().durationMillis(Math.round(ColdModel.secondsUntil(60, PER_COLD) * 1000)).exit("WARP")
				.coldAtExit(-60).build();
		assertEquals(PER_COLD, FreezeClock.prior(List.of(warp), 5).perCold(), 0.001);
	}

	private static EntryBuilder frozen(long millis) {
		return EntryBuilder.entry().durationMillis(millis).exit("DEATH");
	}

	private static JournalEntry left(long millis, int cold) {
		return EntryBuilder.entry().durationMillis(millis).exit("BYE").coldAtExit(cold).build();
	}
}
