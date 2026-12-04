package dev.skysurveyor.report;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.ZoneId;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.skysurveyor.recorder.NameMask;
import dev.skysurveyor.recorder.RecordingFiles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReportRecordingsTest {
	private static final ZoneId UTC = ZoneId.of("UTC");
	// 2026-12-03 21:00 utc
	private static final long T = 1796331600000L;

	@Test
	void onlyRecordingsThatOverlapTheSession(@TempDir Path folder) throws IOException {
		write(folder, "2026-12-03_20-00-00.jsonl.gz", T - 30 * 60_000L, 100);
		write(folder, "2026-12-03_21-10-00.jsonl.gz", T + 60 * 60_000L, 100);
		write(folder, "2026-12-03_21-10-00_2.jsonl.gz", T + 61 * 60_000L, 100);
		write(folder, "2026-12-01_10-00-00.jsonl.gz", T - 2 * 86_400_000L, 100);
		write(folder, "notes.txt", T, 100);
		// session 21:00 to 22:00
		ReportRecordings.Pick pick = ReportRecordings.pick(folder, T, T + 60 * 60_000L, UTC);
		assertEquals(List.of("2026-12-03_21-10-00.jsonl.gz", "2026-12-03_21-10-00_2.jsonl.gz"),
				pick.in().stream().map(ReportRecordings.Recording::name).sorted().toList());
		assertEquals(List.of(), pick.out());
	}

	@Test
	void newestFirstUntilTheBudget(@TempDir Path folder) throws IOException {
		long big = ReportRecordings.BUDGET / 2 + 1;
		write(folder, "2026-12-03_21-00-00.jsonl.gz", T + 10 * 60_000L, big);
		write(folder, "2026-12-03_21-20-00.jsonl.gz", T + 30 * 60_000L, big);
		ReportRecordings.Pick pick = ReportRecordings.pick(folder, T, T + 60 * 60_000L, UTC);
		assertEquals("2026-12-03_21-20-00.jsonl.gz", pick.in().getFirst().name());
		assertEquals("2026-12-03_21-00-00.jsonl.gz", pick.out().getFirst().name());
		assertTrue(pick.lines().get(1).startsWith("left out, zip over 8 MB: "));
	}

	@Test
	void namesAreStartTimes() {
		assertEquals(T, ReportRecordings.start("2026-12-03_21-00-00_2.jsonl.gz", UTC));
		assertNull(ReportRecordings.start("hud.json", UTC));
	}

	@Test
	void copyScrubsAndDropsAHalfLine(@TempDir Path folder) throws IOException {
		Path file = folder.resolve("2026-12-03_21-00-00.jsonl.gz");
		try (OutputStream out = new GZIPOutputStream(Files.newOutputStream(file))) {
			out.write("{\"type\":\"chat\",\"text\":\"Steve_42 found a corpse\"}\n{\"type\":\"chat\",\"te".getBytes(StandardCharsets.UTF_8));
		}
		NameMask mask = NameMask.defaults();
		mask.update("Steve_42", List.of());
		ByteArrayOutputStream zip = new ByteArrayOutputStream();
		ReportRecordings.copy(new ReportRecordings.Recording(file, T, T, Files.size(file)), zip, new Scrub(mask));
		String text = new String(new GZIPInputStream(new java.io.ByteArrayInputStream(zip.toByteArray())).readAllBytes(), StandardCharsets.UTF_8);
		assertEquals("{\"type\":\"chat\",\"text\":\"You found a corpse\"}\n", text);
		assertFalse(text.contains("Steve_42"));
	}

	// rec 12-03 21:18 in report UNSU: Player23 came out as Player117
	@Test
	void maskedNamesStayAsTheyAre() {
		NameMask mask = NameMask.defaults();
		mask.update("Steve_42", List.of("Alex_99"));
		Scrub scrub = new Scrub(mask);
		String line = "{\"type\":\"tablist\",\"lines\":[\"§8[§2199§8] §bPlayer23 §f\",\"§8[§d341§8] §bYou §f\",\"§8[§d12§8] §bAlex_99 §f\"]}";
		assertEquals("{\"type\":\"tablist\",\"lines\":[\"§8[§2199§8] §bPlayer23 §f\",\"§8[§d341§8] §bYou §f\",\"§8[§d12§8] §bPlayer1 §f\"]}",
				scrub.json(line));
	}

	@Test
	void autoRecordingsPastTheCapGoOldestFirst(@TempDir Path folder) throws IOException {
		for (String name : List.of("2026-12-01_10-00-00", "2026-12-02_10-00-00", "2026-12-03_10-00-00")) {
			Path file = folder.resolve(name + ".jsonl");
			Files.writeString(file, "{\"type\":\"start\",\"auto\":true}\n" + "x".repeat(1000) + "\n");
		}
		Files.writeString(folder.resolve("2026-11-01_10-00-00.jsonl"), "{\"type\":\"start\"}\n" + "x".repeat(5000) + "\n");
		List<Path> over = RecordingFiles.overCap(folder, 2100);
		assertEquals(List.of("2026-12-01_10-00-00.jsonl"), over.stream().map(p -> p.getFileName().toString()).toList());
		assertEquals(List.of(), RecordingFiles.overCap(folder, -1), "forever");
	}

	private static void write(Path folder, String name, long modified, long bytes) throws IOException {
		Path file = folder.resolve(name);
		Files.write(file, new byte[(int) Math.min(bytes, 64)]);
		if (bytes > 64) {
			try (var channel = java.nio.channels.FileChannel.open(file, java.nio.file.StandardOpenOption.WRITE)) {
				channel.write(java.nio.ByteBuffer.wrap(new byte[1]), bytes - 1);
			}
		}
		Files.setLastModifiedTime(file, FileTime.fromMillis(modified));
	}
}
