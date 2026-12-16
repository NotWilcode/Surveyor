package dev.skysurveyor.calc;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.calc.Fiesta.State;
import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.journal.EntryBuilder;
import dev.skysurveyor.journal.GemYield;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.journal.JournalStats.SessionSummary;
import dev.skysurveyor.journal.MiningEntry;
import dev.skysurveyor.mining.MiningMeter;
import dev.skysurveyor.mining.MiningStats;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

// made up, worked out by hand (progression-design.md s4.2)
class TunnelNumbersTest {
	private static final GameData DATA = GameData.defaults();

	private static TunnelNumbers of(List<SessionSummary> sessions, State state) {
		return TunnelNumbers.of(new Learner.Input(sessions, e -> null, e -> 0.0, Map.of(), 0, TextPatterns.defaults(), state, null, null, 0), DATA);
	}

	// a 10 s skip every 100 s
	private static List<JournalEntry> skips(long session, int count, Boolean fiesta) {
		List<JournalEntry> out = new ArrayList<>();
		for (int i = 1; i <= count; i++) {
			out.add(EntryBuilder.entry().sessionId(session).enteredAt(session + i * 100_000L).durationMillis(10_000).fiesta(fiesta, fiesta == null ? null : 0L)
					.build());
		}
		return out;
	}

	// one line b4 each shaft: 100 blocks + 10 spread, 60 s mined, 15 s of it in boost
	private static List<MiningEntry> lines(long session, int count, double cold, long rough) {
		List<MiningEntry> out = new ArrayList<>();
		for (int i = 1; i <= count; i++) {
			out.add(line(session, session + i * 100_000L - 5_000, cold, rough, false, MiningMeter.BOOST));
		}
		return out;
	}

	private static MiningEntry line(long session, long at, double cold, long rough, boolean estimated, String ability) {
		return new MiningEntry(MiningEntry.VERSION, session, at, Map.of("Rough Jade Gemstone", rough), estimated, null, 100, 10, cold, 60_000L, 15_000L,
				ability);
	}

	private static JournalEntry mined(long session, long at, int blocks, Double cold) {
		return EntryBuilder.entry().sessionId(session).enteredAt(at).shaftId("JASP_1").durationMillis(760_000)
				.gems(new GemYield("Jasper", 1_000_000, 150_000, 0, 0, 0))
				.mining(new MiningStats(700_000, 60_000, blocks, 100, "magenta_stained_glass", 11.0, 4.0, 140_000, 0, 11.0, 200, cold)).build();
	}

	@Test
	void nothingTrackedIsNone() {
		assertEquals(TunnelNumbers.NONE, of(List.of(), State.NONE));
		// lines from b4 the progression tab
		long s = 1_000_000_000L;
		List<MiningEntry> old = List.of(new MiningEntry(1, s, s + 95_000, Map.of("Rough Jade Gemstone", 9_000L), false, Map.of()));
		assertEquals(TunnelNumbers.NONE, of(List.of(new SessionSummary(s, skips(s, 6, false), old, List.of())), State.NONE));
	}

	@Test
	void fourSpawnsAreTooFewFiveAreEnough() {
		long s = 1_000_000_000L;
		TunnelNumbers four = of(List.of(new SessionSummary(s, skips(s, 4, false), lines(s, 4, 5.0, 11_000), List.of())), State.NONE);
		assertNull(four.coldTunnel());
		assertNull(four.gemsPerBlock());
		assertNull(four.boost());
		assertNull(four.ability());
		assertEquals(4, four.spawns());

		TunnelNumbers five = of(List.of(new SessionSummary(s, skips(s, 5, false), lines(s, 5, 5.0, 11_000), List.of())), State.NONE);
		assertEquals(5.0, five.coldTunnel());
		// rough only: 11,000 over 100 + 10 blocks
		assertEquals(100.0, five.gemsPerBlock(), 1e-9);
		assertEquals(0.25, five.boost());
		assertEquals(MiningMeter.BOOST, five.ability());
		assertEquals(5, five.spawns());
		assertEquals(500, five.blocks());
		assertNull(five.coldShaft());
	}

	@Test
	void linesAfterTheLastShaftDontCount() {
		long s = 1_000_000_000L;
		List<MiningEntry> mining = new ArrayList<>(lines(s, 5, 4.0, 11_000));
		// never became a shaft
		mining.add(line(s, s + 600_000, 40.0, 99_000, false, MiningMeter.BOOST));
		TunnelNumbers t = of(List.of(new SessionSummary(s, skips(s, 5, false), mining, List.of())), State.NONE);
		assertEquals(4.0, t.coldTunnel());
		assertEquals(100.0, t.gemsPerBlock(), 1e-9);
		assertEquals(500, t.blocks());
	}

	@Test
	void coldIsPerBlockNotPerLine() {
		long s = 1_000_000_000L;
		List<MiningEntry> mining = new ArrayList<>(lines(s, 5, 4.0, 11_000));
		// 300 more blocks at 8 b4 the first shaft
		mining.add(new MiningEntry(1, s, s + 50_000, Map.of("Rough Jade Gemstone", 33_000L), false, null, 300, 30, 8.0, 60_000L, 45_000L, MiningMeter.BOOST));
		TunnelNumbers t = of(List.of(new SessionSummary(s, skips(s, 5, false), mining, List.of())), State.NONE);
		assertEquals((500 * 4.0 + 300 * 8.0) / 800, t.coldTunnel(), 1e-12);
		assertEquals((5 * 15_000 + 45_000) / (6 * 60_000.0), t.boost(), 1e-12);
	}

	// a tails gems are a guess, a throws blocks arent seen: both stay in cold + boost
	@Test
	void guessedTailsAndThrowsStayOutOfGemsPerBlock() {
		long s = 1_000_000_000L;
		List<MiningEntry> mining = new ArrayList<>(lines(s, 5, 4.0, 11_000));
		mining.add(line(s, s + 40_000, 4.0, 55_000, true, MiningMeter.BOOST));
		mining.add(line(s, s + 50_000, 4.0, 77_000, false, "Pickobulus"));
		TunnelNumbers t = of(List.of(new SessionSummary(s, skips(s, 5, false), mining, List.of())), State.NONE);
		assertEquals(100.0, t.gemsPerBlock(), 1e-9);
		assertEquals(700, t.blocks());
		// newest lines ability
		assertEquals(MiningMeter.BOOST, t.ability());
	}

	@Test
	void theNewestAbilityIsTheOneHeSpawnsWith() {
		long s = 1_000_000_000L;
		List<MiningEntry> mining = new ArrayList<>(lines(s, 4, 4.0, 11_000));
		mining.add(line(s, s + 495_000, 4.0, 11_000, false, "Pickobulus"));
		TunnelNumbers t = of(List.of(new SessionSummary(s, skips(s, 5, false), mining, List.of())), State.NONE);
		assertEquals("Pickobulus", t.ability());
		// 4 lines by hand = 4 spawns, too few for gems per block
		assertNull(t.gemsPerBlock());
		assertEquals(4.0, t.coldTunnel());
	}

	@Test
	void gemsPerBlockIsPerFiestaState() {
		long a = 1_000_000_000L;
		long b = 2_000_000_000L;
		List<SessionSummary> sessions = List.of(new SessionSummary(b, skips(b, 3, true), lines(b, 3, 4.0, 16_500), List.of()),
				new SessionSummary(a, skips(a, 6, false), lines(a, 6, 4.0, 11_000), List.of()));
		assertEquals(100.0, of(sessions, State.NONE).gemsPerBlock(), 1e-9);
		// 3 fiesta spawns are too few: no fiesta moved by its fortune
		assertEquals(FiestaScale.byFortune(100.0, State.NONE, State.COLE, DATA), of(sessions, State.COLE).gemsPerBlock(), 1e-9);
		assertEquals(FiestaScale.byFortune(100.0, State.NONE, State.FLASK, DATA), of(sessions, State.FLASK).gemsPerBlock(), 1e-9);
		// fiesta unknown: every line
		assertEquals((6 * 11_000 + 3 * 16_500) / (9 * 110.0), of(sessions, null).gemsPerBlock(), 1e-9);
		// cold + boost dont care
		assertEquals(9, of(sessions, State.COLE).spawns());
		assertEquals(4.0, of(sessions, State.COLE).coldTunnel());
	}

	// 8,000 rough + 1,200 flawed a line, the sacks made 20 flawed + 16 fine of it
	@Test
	void roughTheSacksCompactedUsesTheShaftsPristine() {
		long s = 1_000_000_000L;
		List<MiningEntry> mining = new ArrayList<>();
		for (int i = 1; i <= 5; i++) {
			mining.add(new MiningEntry(MiningEntry.VERSION, s, s + i * 100_000L - 5_000, Map.of("Flawed Jade Gemstone", 20L, "Fine Jade Gemstone", 16L), false,
					null, 100, 10, 5.0, 60_000L, 15_000L, MiningMeter.BOOST));
		}
		List<JournalEntry> entries = new ArrayList<>(skips(s, 5, false));
		// no shaft to say how much was pristine
		assertNull(of(List.of(new SessionSummary(s, entries, mining, List.of())), State.NONE).gemsPerBlock());
		// 150k of 1,150k flawed, same share as the lines had
		entries.add(mined(s, s + 2_000_000, 1_000, 5.0));
		assertEquals(9_200 / 110.0, of(List.of(new SessionSummary(s, entries, mining, List.of())), State.NONE).gemsPerBlock(), 1e-9);
	}

	@Test
	void shaftColdIsPerBlockOverTheMinedShafts() {
		long s = 1_000_000_000L;
		List<JournalEntry> entries = List.of(mined(s, s + 1_000_000, 1_000, 40.0), mined(s, s + 2_000_000, 3_000, 44.0),
				// b4 the progression tab
				mined(s, s + 3_000_000, 2_000, null));
		TunnelNumbers t = of(List.of(new SessionSummary(s, entries)), State.NONE);
		assertEquals((1_000 * 40.0 + 3_000 * 44.0) / 4_000, t.coldShaft(), 1e-12);
		assertEquals(2, t.shafts());
		assertNull(t.coldTunnel());
		// a skip has no mining
		assertNull(of(List.of(new SessionSummary(s, skips(s, 6, false))), State.NONE).coldShaft());
	}
}
