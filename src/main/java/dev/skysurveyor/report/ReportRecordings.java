package dev.skysurveyor.report;

import java.io.BufferedReader;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.GZIPOutputStream;

import dev.skysurveyor.debug.DebugInfo;
import dev.skysurveyor.recorder.RecordingFiles;

// the recordings that overlap a session, for the zip. io thread
public final class ReportRecordings {
	// display choice, discord's free upload limit is 10 MB
	public static final long BUDGET = 8L * 1024 * 1024;
	// session gap, a recording runs on till the session ends
	static final long AFTER = 15 * 60_000L;

	private ReportRecordings() {
	}

	// start from the file name, end = last write
	public record Recording(Path file, long start, long end, long bytes) {
		public String name() {
			return file.getFileName().toString();
		}
	}

	// in = goes in the zip, newest 1st. out = over the budget
	public record Pick(List<Recording> in, List<Recording> out) {
		public static final Pick NONE = new Pick(List.of(), List.of());

		public List<String> lines() {
			List<String> lines = new ArrayList<>();
			for (Recording r : in) lines.add("in the zip: " + r.name() + " (" + DebugInfo.size(r.bytes()) + ")");
			for (Recording r : out) lines.add("left out, zip over " + BUDGET / (1024 * 1024) + " MB: " + r.name());
			if (lines.isEmpty()) lines.add("none for this session");
			return lines;
		}
	}

	public static Pick pick(Path folder, long from, long to, ZoneId zone) throws IOException {
		List<Recording> overlap = overlapping(folder, from, to, zone);
		List<Recording> in = new ArrayList<>();
		List<Recording> out = new ArrayList<>();
		long used = 0;
		for (Recording r : overlap) {
			if (used + r.bytes() <= BUDGET) {
				in.add(r);
				used += r.bytes();
			} else {
				out.add(r);
			}
		}
		return new Pick(List.copyOf(in), List.copyOf(out));
	}

	// newest 1st
	static List<Recording> overlapping(Path folder, long from, long to, ZoneId zone) throws IOException {
		if (!Files.isDirectory(folder)) return List.of();
		List<Recording> found = new ArrayList<>();
		try (Stream<Path> files = Files.list(folder)) {
			for (Path file : files.filter(f -> Files.isRegularFile(f) && RecordingFiles.isRecording(f)).toList()) {
				Long start = start(file.getFileName().toString(), zone);
				if (start == null) continue;
				long end = Files.getLastModifiedTime(file).toMillis();
				if (start <= to + AFTER && end >= from - 60_000L) found.add(new Recording(file, start, end, Files.size(file)));
			}
		}
		found.sort(Comparator.comparingLong(Recording::start).reversed());
		return found;
	}

	// "2026-12-03_21-08-45.jsonl.gz", "_2" after a taken name. null = not ours
	static Long start(String name, ZoneId zone) {
		if (name.length() < 19) return null;
		try {
			return LocalDateTime.parse(name.substring(0, 19), RecordingFiles.NAME_TIME).atZone(zone).toInstant().toEpochMilli();
		} catch (DateTimeParseException e) {
			return null;
		}
	}

	// every line scrubbed, gzipped again. a half last line (still being written) is dropped
	static void copy(Recording recording, OutputStream zip, Scrub scrub) throws IOException {
		Writer out = new OutputStreamWriter(new GZIPOutputStream(new KeepOpen(zip), 1 << 16), StandardCharsets.UTF_8);
		try (BufferedReader in = RecordingFiles.open(recording.file())) {
			String line;
			while ((line = in.readLine()) != null) {
				if (line.isBlank() || !line.endsWith("}")) continue;
				out.write(scrub.json(line));
				out.write('\n');
			}
		} finally {
			// finishes the gzip, zip entry stays open
			out.close();
		}
	}

	// closing the gzip mustnt close the zip
	private static final class KeepOpen extends FilterOutputStream {
		KeepOpen(OutputStream out) {
			super(out);
		}

		@Override
		public void write(byte[] b, int off, int len) throws IOException {
			out.write(b, off, len);
		}

		@Override
		public void close() throws IOException {
			flush();
		}
	}
}
