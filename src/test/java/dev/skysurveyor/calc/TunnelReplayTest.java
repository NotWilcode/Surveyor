package dev.skysurveyor.calc;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import dev.skysurveyor.calc.Fiesta.State;
import dev.skysurveyor.detection.RecordingReplay;
import dev.skysurveyor.detection.RecordingReplay.Feed;
import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.journal.JournalStats;
import dev.skysurveyor.journal.MiningEntry;
import dev.skysurveyor.mining.MiningMeter;
import dev.skysurveyor.util.Guard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

// 2 of nicks game logs through the journal like live, then the tunnel numbers (progression-design.md s4.3). skipped w/o his logs
// numbers = what this code gave on 12-12, cold cross checked w/ calc-prototype/cold_blocks.py
class TunnelReplayTest {
	// 14 spawns, 1 mined shaft. fiesta wasnt in logs yet
	private static final String TUNNELS = "2026-11-27_16-57-59.jsonl.gz";
	// 3 mined shafts in a fiesta
	private static final String SHAFTS = "2026-12-10_16-12-07.jsonl.gz";

	private record Replayed(List<JournalEntry> entries, List<MiningEntry> mining) {
	}

	private static Replayed replay(String name) throws IOException {
		String logs = System.getProperty("skysurveyor.gameLogs");
		assumeTrue(logs != null && Files.isRegularFile(Path.of(logs, name)), "No game logs");
		long errors = Guard.errorCount();
		List<JsonObject> records = RecordingReplay.read(Path.of(logs, name));
		Feed feed = Feed.of(records).all(records);
		assertEquals(errors, Guard.errorCount());
		return new Replayed(feed.entries(), feed.mining());
	}

	private static TunnelNumbers numbers(List<JournalEntry> entries, List<MiningEntry> mining, State state) {
		return TunnelNumbers.of(new Learner.Input(JournalStats.sessions(entries, mining, List.of()), e -> null, e -> 0.0, Map.of(), 0,
				TextPatterns.defaults(), state, null, null, 0), GameData.defaults());
	}

	@Test
	void aTunnelSession() throws IOException {
		Replayed log = replay(TUNNELS);
		assertEquals(14, log.entries().size());
		assertEquals(50, log.mining().size());
		assertEquals(2_464, log.mining().stream().mapToInt(MiningEntry::blocks).sum());
		assertEquals(109, log.mining().stream().mapToInt(MiningEntry::spread).sum());
		assertEquals(1_370_447L, log.mining().stream().mapToLong(MiningEntry::minedMillis).sum());
		assertEquals(426_852L, log.mining().stream().mapToLong(MiningEntry::boostMillis).sum());
		TunnelNumbers t = numbers(log.entries(), log.mining(), null);
		assertEquals(14, t.spawns());
		assertEquals(2_464, t.blocks());
		// design quoted 4.7 over 16.6k blocks
		assertEquals(4.215097402597403, t.coldTunnel(), 1e-12);
		assertEquals(0.31146917757490805, t.boost(), 1e-12);
		assertEquals(MiningMeter.BOOST, t.ability());
		assertEquals(104.68642890226957, t.gemsPerBlock(), 1e-9);
		// 1 mined shaft, PERI_C: 1,032 blocks
		assertEquals(1, t.shafts());
		assertEquals(38.98158914728682, t.coldShaft(), 1e-12);
		// its shafts have no fiesta state: nothing for a state
		assertNull(numbers(log.entries(), log.mining(), State.NONE).gemsPerBlock());
	}

	@Test
	void aShaftSession() throws IOException {
		Replayed log = replay(SHAFTS);
		assertEquals(5, log.entries().size());
		List<JournalEntry> mined = log.entries().stream().filter(Learner::mined).toList();
		assertEquals(List.of("TOPA_1", "ONYX_2", "PERI_C"), mined.stream().map(JournalEntry::shaftId).toList());
		assertEquals(List.of(1_241, 1_161, 1_201), mined.stream().map(e -> e.mining().blocks()).toList());
		assertEquals(49.34730056406124, mined.get(0).mining().cold(), 1e-12);
		assertEquals(42.169681309216195, mined.get(1).mining().cold(), 1e-12);
		assertEquals(40.56036636136553, mined.get(2).mining().cold(), 1e-12);
		TunnelNumbers t = numbers(log.entries(), log.mining(), State.COLE);
		// per block over the 3. design quoted 41.2 over 27.6k blocks
		assertEquals(44.10546766583403, t.coldShaft(), 1e-12);
		assertEquals(3, t.shafts());
		// 4 spawns w/ lines: too few
		assertEquals(4, t.spawns());
		assertNull(t.coldTunnel());
		assertNull(t.boost());
		assertNull(t.gemsPerBlock());
		// rework: cold resistance at each block, tab list stats widget
		// 118 = b4 the last cut loose kills, 138 = a potion on
		assertEquals(Map.of(118, 54, 128, 1_187), mined.get(0).mining().coldRes());
		assertEquals(Map.of(118, 4, 128, 1_157), mined.get(1).mining().coldRes());
		assertEquals(Map.of(128, 7, 138, 1_194), mined.get(2).mining().coldRes());
		assertEquals(Map.of(118, 58L, 128, 2_351L, 138, 1_194L), t.coldRes());
	}

	@Test
	void bothAsOneJournal() throws IOException {
		Replayed a = replay(TUNNELS);
		Replayed b = replay(SHAFTS);
		List<JournalEntry> entries = new ArrayList<>(a.entries());
		entries.addAll(b.entries());
		List<MiningEntry> mining = new ArrayList<>(a.mining());
		mining.addAll(b.mining());
		TunnelNumbers t = numbers(entries, mining, null);
		assertEquals(42.964617044228696, t.coldShaft(), 1e-12);
		assertEquals(4, t.shafts());
		assertEquals(4.668048469387755, t.coldTunnel(), 1e-12);
		assertEquals(0.3157560333922442, t.boost(), 1e-12);
		assertEquals(18, t.spawns());
		assertEquals(3_136, t.blocks());
	}
}
