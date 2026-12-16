package dev.skysurveyor.detection;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import dev.skysurveyor.detection.RecordingReplay.Entry;
import dev.skysurveyor.detection.RecordingReplay.EntryRow;
import dev.skysurveyor.detection.RecordingReplay.Feed;
import dev.skysurveyor.detection.RecordingReplay.LiveCheck;
import dev.skysurveyor.recorder.RecordingFiles;
import dev.skysurveyor.util.Guard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class LiveCheckTest {
	// rec 4
	private static final String PICKOBULUS = "{\"t\":%d,\"type\":\"chat\",\"legacy\":\"§aYou used your §6Pickobulus §aPickaxe Ability!\"}";

	@Test
	void startsAtTheFirstWorldChange() {
		LiveCheck check = RecordingReplay.liveCheck(records(
				"{\"t\":0,\"type\":\"start\",\"live\":true}",
				PICKOBULUS.formatted(10),
				"{\"t\":10,\"type\":\"live\",\"event\":\"PickaxeAbility[ability=Pickobulus]\"}",
				"{\"t\":100,\"type\":\"world_change\"}",
				"{\"t\":101,\"type\":\"live\",\"event\":\"ShaftLeft[TOPA_1 BYE +0 powder]\"}",
				PICKOBULUS.formatted(500),
				"{\"t\":500,\"type\":\"live\",\"event\":\"PickaxeAbility[ability=Pickobulus]\"}"));
		assertTrue(check.hasLive());
		assertEquals(1, check.live().size());
		assertEquals(-1, check.firstDifference());
	}

	@Test
	void findsTheFirstDifference() {
		LiveCheck check = RecordingReplay.liveCheck(records(
				"{\"t\":0,\"type\":\"start\",\"live\":true}",
				"{\"t\":100,\"type\":\"world_change\"}",
				PICKOBULUS.formatted(500),
				"{\"t\":500,\"type\":\"live\",\"event\":\"PickaxeAbility[ability=Mining Speed Boost]\"}",
				PICKOBULUS.formatted(900)));
		assertEquals(0, check.firstDifference());
	}

	@Test
	void missingLiveEventIsADifference() {
		LiveCheck check = RecordingReplay.liveCheck(records(
				"{\"t\":0,\"type\":\"start\",\"live\":true}",
				"{\"t\":100,\"type\":\"world_change\"}",
				PICKOBULUS.formatted(500)));
		assertEquals(0, check.firstDifference());
	}

	// /sv debug reload after the 1st ability, 2nd line needs the override
	@Test
	void aReloadSwapsThePatternsFromThere() {
		String reworded = "{\"t\":%d,\"type\":\"chat\",\"legacy\":\"§aYou activated §6Pickobulus§a!\"}";
		LiveCheck check = RecordingReplay.liveCheck(records(
				"{\"t\":0,\"type\":\"start\",\"live\":true}",
				"{\"t\":100,\"type\":\"world_change\"}",
				reworded.formatted(300),
				"{\"t\":400,\"type\":\"patterns\",\"patternOverrides\":[\"ability.used ^You activated (?<ability>.+)!$\"]}",
				reworded.formatted(500),
				"{\"t\":500,\"type\":\"live\",\"event\":\"PickaxeAbility[ability=Pickobulus]\"}"));
		assertEquals(-1, check.firstDifference());
		assertEquals(1, check.replayed().size());
	}

	// live knew the golem b4 the log, the start line says so. no PetOut replayed for the same pet
	@Test
	void startLineSeedsThePet() {
		String golem = "§r §7[Lvl 100] §6Glacite Golem";
		LiveCheck check = RecordingReplay.liveCheck(records(
				"{\"t\":0,\"type\":\"start\",\"live\":true,\"version\":\"" + RecordingReplay.PET_SINCE
						+ "\",\"pet\":{\"name\":\"Glacite Golem\",\"level\":100,\"rarity\":\"6\",\"line\":\"" + golem + "\"}}",
				"{\"t\":100,\"type\":\"world_change\"}",
				"{\"t\":600,\"type\":\"tablist\",\"lines\":[\"§e§lPet:\",\"" + golem + "\"]}"));
		assertEquals(-1, check.firstDifference());
		assertEquals(0, check.replayed().size());
	}

	// beta.2 is newer than PET_SINCE by semver but has no PetOut lines
	@Test
	void betaTwoHasNoPetLines() {
		String tab = "{\"t\":600,\"type\":\"tablist\",\"lines\":[\"§e§lPet:\",\"§r §7[Lvl 100] §6Glacite Golem\"]}";
		String start = "{\"t\":0,\"type\":\"start\",\"live\":true,\"version\":\"%s\"}";
		String world = "{\"t\":100,\"type\":\"world_change\"}";
		assertEquals(-1, RecordingReplay.liveCheck(records(start.formatted("0.30.0-beta.2"), world, tab)).firstDifference());
		assertEquals(0, RecordingReplay.liveCheck(records(start.formatted("0.30.0-beta.3"), world, tab)).firstDifference());
	}

	// rec 6 at 0:55.9, alpha.13, before RareDrop
	private static final String RARE_DROP = "{\"t\":%d,\"type\":\"chat\","
			+ "\"legacy\":\"§6§lRARE DROP! §9 Fine Citrine Gemstone §b(§b+103 Magic Find§b)\"}";
	private static final String RARE_DROP_LIVE = "{\"t\":%d,\"type\":\"live\","
			+ "\"event\":\"RareDrop[item=ItemCount[item=Fine Citrine Gemstone, count=1]]\"}";

	@Test
	void olderRecordingsSkipNewerEvents() {
		LiveCheck check = RecordingReplay.liveCheck(records(
				"{\"t\":0,\"type\":\"start\",\"live\":true}",
				"{\"t\":100,\"type\":\"world_change\"}",
				RARE_DROP.formatted(500),
				PICKOBULUS.formatted(600),
				"{\"t\":600,\"type\":\"live\",\"event\":\"PickaxeAbility[ability=Pickobulus]\"}"));
		assertEquals(-1, check.firstDifference());
		assertEquals(1, check.replayed().size());
	}

	@Test
	void newerRecordingsCheckThem() {
		String start = "{\"t\":0,\"type\":\"start\",\"live\":true,\"version\":\"0.25.0-alpha.16\"}";
		LiveCheck missing = RecordingReplay.liveCheck(records(start, "{\"t\":100,\"type\":\"world_change\"}", RARE_DROP.formatted(500)));
		assertEquals(0, missing.firstDifference());
		LiveCheck logged = RecordingReplay.liveCheck(records(start, "{\"t\":100,\"type\":\"world_change\"}", RARE_DROP.formatted(500),
				RARE_DROP_LIVE.formatted(500)));
		assertEquals(-1, logged.firstDifference());
	}

	@Test
	void versionOrder() {
		assertTrue(RecordingReplay.compareVersions("0.25.0-alpha.16", "0.25.0-alpha.9") > 0);
		assertTrue(RecordingReplay.compareVersions("0.25.0", "0.25.0-alpha.16") > 0);
		assertTrue(RecordingReplay.compareVersions("0.25.0-beta.1", "0.25.0-alpha.16") > 0);
		assertTrue(RecordingReplay.compareVersions("0.24.0", "0.25.0-alpha.16") < 0);
		assertEquals(0, RecordingReplay.compareVersions("0.25.0-alpha.16", "0.25.0-alpha.16"));
	}

	@Test
	void oldRecordingsHaveNoLiveLines() {
		assertFalse(RecordingReplay.liveCheck(records("{\"t\":0,\"type\":\"start\"}", "{\"t\":12,\"type\":\"world_change\"}")).hasLive());
	}

	// every rec w/ live lines must replay the same, events + entries
	@Test
	void recordingsMatchLive() throws IOException {
		List<Path> files = logs();
		assumeTrue(!files.isEmpty(), "No recordings");
		for (Path file : files) {
			List<JsonObject> records = RecordingReplay.read(file);
			LiveCheck check = RecordingReplay.liveCheck(records);
			if (!check.hasLive()) continue;
			String run = ", run ./gradlew replay --args=\"" + file + "\"";
			int diff = check.firstDifference();
			assertEquals(-1, diff, file.getFileName() + " differs at live event " + (diff + 1) + run);
			long errors = Guard.errorCount();
			Feed feed = Feed.of(records).all(records);
			assertEquals(errors, Guard.errorCount(), file.getFileName() + " threw in the journal run" + run);
			for (EntryRow row : RecordingReplay.entryCheck(records, feed.entries())) {
				assertTrue(row.ok(), file.getFileName() + " live entry " + row.live() + " replayed as " + row.replayed() + run);
			}
		}
	}

	// ../Recordings + nicks game logs folder (surveyorGameLogs in ~/.gradle/gradle.properties)
	private static List<Path> logs() throws IOException {
		List<Path> files = new ArrayList<>();
		String gameLogs = System.getProperty("skysurveyor.gameLogs");
		for (Path folder : gameLogs == null ? List.of(RecordingReplay.RECORDINGS) : List.of(RecordingReplay.RECORDINGS, Path.of(gameLogs))) {
			if (!Files.isDirectory(folder)) continue;
			try (Stream<Path> list = Files.list(folder)) {
				files.addAll(list.filter(RecordingFiles::isRecording).sorted().toList());
			}
		}
		return files;
	}

	private static final String ENTRY_START = "{\"t\":0,\"type\":\"start\",\"live\":true,\"version\":\"%s\"}";
	private static final String LIVE_ENTRY = "{\"t\":%d,\"type\":\"live_entry\",\"shaft\":\"%s\",\"entered\":%d,\"search\":%d}";

	// 2 shafts of nicks 12-07 log, replayed 2 ms early + spawn 2 s short on the 1st
	@Test
	void entriesMatchWithinTolerance() {
		List<JsonObject> records = records(ENTRY_START.formatted("0.28.4-alpha.7"), LIVE_ENTRY.formatted(869_708, "JASP_1", 113_714, 109_293),
				LIVE_ENTRY.formatted(1_900_000, "ONYX_1", 1_000_000, 90_000));
		List<EntryRow> rows = RecordingReplay.checkEntries(records, List.of(entry("JASP_1", 113_712, 107_000L), entry("ONYX_1", 999_998, 90_004L)));
		assertFalse(rows.get(0).spawnChecked());
		assertTrue(rows.get(1).spawnChecked());
		assertTrue(rows.stream().allMatch(EntryRow::ok));
	}

	@Test
	void entryOffByMoreFails() {
		List<JsonObject> records = records(ENTRY_START.formatted("0.28.4-alpha.7"), LIVE_ENTRY.formatted(869_708, "JASP_1", 113_714, 109_293),
				LIVE_ENTRY.formatted(1_900_000, "ONYX_1", 1_000_000, 90_000));
		assertFalse(RecordingReplay.checkEntries(records, List.of(entry("JASP_1", 113_708, 109_293L), entry("ONYX_1", 1_000_000, 90_000L)))
				.get(0).ok());
		assertFalse(RecordingReplay.checkEntries(records, List.of(entry("JASP_1", 113_714, 109_293L), entry("ONYX_1", 1_000_000, 90_006L)))
				.get(1).ok());
		assertFalse(RecordingReplay.checkEntries(records, List.of(entry("JASP_1", 113_714, 109_293L))).get(1).ok());
	}

	// spawn rule changed in 0.28.1-alpha.4, older live spawn times were that days code
	@Test
	void olderLogsSkipTheSpawnTime() {
		List<JsonObject> records = records(ENTRY_START.formatted("0.28.0-alpha.22"), LIVE_ENTRY.formatted(10, "JASP_1", 1, 1),
				LIVE_ENTRY.formatted(20, "ONYX_1", 1_000, 90_000));
		EntryRow second = RecordingReplay.checkEntries(records, List.of(entry("JASP_1", 1, 1L), entry("ONYX_1", 1_000, 70_000L))).get(1);
		assertFalse(second.spawnChecked());
		assertTrue(second.ok());
	}

	// 12-09 log: rejoined inside ONYX_2, live knew it was entered 105 s before the log
	@Test
	void entryBeforeTheLogIsSkipped() {
		List<JsonObject> records = records(ENTRY_START.formatted("0.30.0-alpha.16"), LIVE_ENTRY.formatted(11_000, "ONYX_2", -105_490, 109_115));
		EntryRow row = RecordingReplay.checkEntries(records, List.of(entry("ONYX_2", 500, null))).getFirst();
		assertTrue(row.beforeLog());
		assertTrue(row.ok());
		assertFalse(RecordingReplay.checkEntries(records(ENTRY_START.formatted("0.30.0-alpha.16"), LIVE_ENTRY.formatted(11_000, "ONYX_2", 400, 109_115)),
				List.of()).getFirst().ok(), "in the log + not replayed still fails");
	}

	private static Entry entry(String shaft, long entered, Long search) {
		return new Entry(shaft, entered, search, null);
	}

	private static List<JsonObject> records(String... lines) {
		return Stream.of(lines).map(line -> JsonParser.parseString(line).getAsJsonObject()).toList();
	}
}
