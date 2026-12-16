package dev.skysurveyor.journal;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.skysurveyor.OldSaves;
import dev.skysurveyor.mining.MiningStats;
import dev.skysurveyor.mining.TunnelMeter;
import dev.skysurveyor.money.ItemPrice;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

// the progression tabs fields in mining.jsonl + journal.jsonl: last, and older code reads past them
class TunnelSavedTest {
	private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

	// a line as 0.30.0 reads it
	private record OldMiningEntry(int version, long sessionId, long at, Map<String, Long> items, boolean estimated, Map<String, ItemPrice> prices) {
	}

	private record OldMiningStats(long millis, long setupMillis, int blocks, int spread, String block, Double ticks, Double boostTicks, long boostMillis,
			long pausedMillis, Double blockTicks, Integer boostBlocks) {
	}

	@Test
	void newFieldsAreLastAndOldCodeReadsTheLine(@TempDir Path dir) throws Exception {
		Map<String, Long> items = new LinkedHashMap<>();
		items.put("Rough Jade Gemstone", 5_370L);
		items.put("Flawed Jade Gemstone", 810L);
		MiningEntry entry = new MiningEntry(MiningEntry.VERSION, 1_000L, 2_000L, items, false, Map.of("Rough Jade Gemstone", new ItemPrice(3.1, 3.3, null)))
				.withTunnel(new TunnelMeter.Counts(212, 9, 5.25, 61_000, 17_500, "Mining Speed Boost"));
		Path file = dir.resolve("mining.jsonl");
		new JsonLinesFile<>(file, MiningEntry.class, e -> e.items() != null, Runnable::run).append(entry);
		String line = Files.readString(file, StandardCharsets.UTF_8).strip();
		JsonObject json = JsonParser.parseString(line).getAsJsonObject();
		assertEquals(List.of("version", "sessionId", "at", "items", "estimated", "prices", "blocks", "spread", "cold", "minedMillis", "boostMillis",
				"ability"), new ArrayList<>(json.keySet()));
		// back in whole
		assertEquals(List.of(entry), new JsonLinesFile<>(file, MiningEntry.class, e -> e.items() != null, Runnable::run).read());
		// the version b4 keeps what it knew
		OldMiningEntry old = GSON.fromJson(line, OldMiningEntry.class);
		assertEquals(new OldMiningEntry(entry.version(), entry.sessionId(), entry.at(), entry.items(), entry.estimated(), entry.prices()), old);
	}

	@Test
	void nothingCountedWritesNoNewKeysButTheTimes() {
		MiningEntry entry = new MiningEntry(MiningEntry.VERSION, 1_000L, 2_000L, Map.of("Glacite", 64L), false, null)
				.withTunnel(new TunnelMeter.Counts(0, 0, null, 0, 0, null));
		JsonObject json = GSON.toJsonTree(entry).getAsJsonObject();
		assertFalse(json.has("cold"));
		assertFalse(json.has("ability"));
		assertEquals(0, json.get("blocks").getAsInt());
	}

	@Test
	void shaftColdIsLastInTheMiningObject() {
		MiningStats stats = new MiningStats(700_000, 60_000, 1_000, 100, "magenta_stained_glass", 11.0, 4.0, 140_000, 0, 11.0, 200, 41.5);
		String text = GSON.toJson(stats);
		JsonObject json = JsonParser.parseString(text).getAsJsonObject();
		assertEquals("cold", new ArrayList<>(json.keySet()).getLast());
		assertEquals(stats, GSON.fromJson(text, MiningStats.class));
		assertEquals(new OldMiningStats(700_000, 60_000, 1_000, 100, "magenta_stained_glass", 11.0, 4.0, 140_000, 0, 11.0, 200),
				GSON.fromJson(text, OldMiningStats.class));
		// no cold line: the key isnt written, like b4
		assertFalse(GSON.toJsonTree(new MiningStats(700_000, 60_000, 1_000, 100, "magenta_stained_glass", 11.0, 4.0, 140_000, 0, 11.0, 200)).getAsJsonObject()
				.has("cold"));
	}

	// every line an older version wrote: the new fields are null, not 0
	@Test
	void oldLinesHaveNoTunnelNumbers() throws Exception {
		int lines = 0;
		for (Path dir : OldSaves.withFile("mining.jsonl")) {
			for (MiningEntry entry : OldSessionsTest.read(dir.resolve("mining.jsonl"), MiningEntry.class, e -> e.items() != null)) {
				lines++;
				assertNull(entry.blocks());
				assertNull(entry.spread());
				assertNull(entry.cold());
				assertNull(entry.minedMillis());
				assertNull(entry.boostMillis());
				assertNull(entry.ability());
			}
		}
		int shafts = 0;
		for (Path dir : OldSaves.withFile("journal.jsonl")) {
			for (JournalEntry entry : OldSessionsTest.read(dir.resolve("journal.jsonl"), JournalEntry.class, e -> e.shaftId() != null)) {
				if (entry.mining() == null) continue;
				shafts++;
				assertNull(entry.mining().cold());
			}
		}
		// 0.28.0-alpha.4 alone has 523 lines
		assertFalse(lines < 523 || shafts == 0, lines + " lines, " + shafts + " shafts");
	}
}
