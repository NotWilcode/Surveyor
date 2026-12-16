package dev.skysurveyor.report;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import dev.skysurveyor.util.DataFolder;

// skysurveyor/reports/surveyor-report-<time>-<id>.zip, the files whole. io thread
public final class ReportZip {
	public static final String FOLDER = "reports";
	// "report-" before 0.30.0, so it means something in Downloads
	public static final String PREFIX = "surveyor-report-";
	private static final String OLD_PREFIX = "report-";
	// display choices
	static final int KEEP = 20;
	static final int LOG_TAIL = 256 * 1024;
	private static final List<String> JSON_LINES = List.of("journal.jsonl", "mining.jsonl", "breaks.jsonl", "stash.jsonl", "consumables.jsonl", "sales.jsonl",
			"xp.jsonl", "events.jsonl", "events.old.jsonl");
	private static final List<String> JSON = List.of("config.json", "hud.json", "effects.json", "excluded.json", "archived.json");

	// items are told apart by uuid in here
	public static final String GEAR = "progression.json";

	private ReportZip() {
	}

	// data = skysurveyor/, name w/o .zip. crash null = none. returns the zip
	public static Path write(Path data, Path gameDir, String name, String text, String view, Scrub scrub,
			List<ReportRecordings.Recording> recordings, Path crash, boolean withGear) throws IOException {
		Path folder = data.resolve(FOLDER);
		Files.createDirectories(folder);
		Path zip = folder.resolve(name + ".zip");
		Path temp = folder.resolve(name + ".zip.tmp");
		try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(temp))) {
			put(out, "report.txt", text);
			if (view != null) put(out, "view.json", view);
			for (String file : JSON_LINES) {
				String content = read(data.resolve(file));
				if (content != null) put(out, file, scrub.jsonLines(content));
			}
			for (String file : JSON) {
				String content = read(data.resolve(file));
				if (content != null) put(out, file, scrub.json(content));
			}
			String gear = withGear ? read(data.resolve(GEAR)) : null;
			if (gear != null) put(out, GEAR, scrub.numbered(gear));
			Path backup = newestBackup(data);
			// progression.json.<time>.bad is gear too
			if (backup != null && (withGear || !backup.getFileName().toString().startsWith(GEAR))) put(out, backup.getFileName().toString(), scrub.json(read(backup)));
			String patterns = read(data.resolve("patterns.txt"));
			if (patterns != null) put(out, "patterns.txt", scrub.line(patterns));
			// bazaar + bins, no names in it
			Path prices = data.resolve("prices.json");
			if (Files.isRegularFile(prices)) {
				out.putNextEntry(new ZipEntry("prices.json"));
				Files.copy(prices, out);
				out.closeEntry();
			}
			String log = tail(gameDir.resolve("logs").resolve("latest.log"));
			if (log != null) put(out, "log.txt", String.join("\n", ReportLog.filter(log).stream().map(scrub::line).toList()) + "\n");
			String crashText = crash == null ? null : read(crash);
			// level section names other players
			if (crashText != null) scrub.learnPlayers(crashText);
			if (crashText != null) put(out, "crash.txt", String.join("\n", crashText.lines().map(scrub::line).toList()) + "\n");
			for (ReportRecordings.Recording recording : recordings) {
				out.putNextEntry(new ZipEntry(DataFolder.LOGS + "/" + recording.name()));
				ReportRecordings.copy(recording, out, scrub);
				out.closeEntry();
			}
		} catch (IOException | RuntimeException e) {
			Files.deleteIfExists(temp);
			throw e;
		}
		Files.move(temp, zip, StandardCopyOption.REPLACE_EXISTING);
		prune(folder, zip);
		return zip;
	}

	private static void put(ZipOutputStream out, String name, String content) throws IOException {
		if (content == null) return;
		out.putNextEntry(new ZipEntry(name));
		out.write(content.getBytes(StandardCharsets.UTF_8));
		out.closeEntry();
	}

	// hud.json.<time>.old / .bad etc, null = none
	static Path newestBackup(Path data) throws IOException {
		return DataFolder.newest(data, (p, at) -> p.getFileName().toString().endsWith(".old") || p.getFileName().toString().endsWith(".bad"));
	}

	// newest KEEP stay, names sort by time
	static void prune(Path folder, Path keep) throws IOException {
		List<Path> zips = new ArrayList<>();
		try (Stream<Path> files = Files.list(folder)) {
			files.filter(p -> stamp(p) != null).forEach(zips::add);
		}
		zips.sort(Comparator.comparing(ReportZip::stamp).reversed());
		for (int i = KEEP; i < zips.size(); i++) {
			if (!zips.get(i).equals(keep)) Files.deleteIfExists(zips.get(i));
		}
	}

	// the time + id, both names. null = not a report zip
	private static String stamp(Path zip) {
		String name = zip.getFileName().toString();
		if (!name.endsWith(".zip")) return null;
		if (name.startsWith(PREFIX)) return name.substring(PREFIX.length());
		return name.startsWith(OLD_PREFIX) ? name.substring(OLD_PREFIX.length()) : null;
	}

	// null = no file
	static String read(Path file) throws IOException {
		return Files.isRegularFile(file) ? new String(Files.readAllBytes(file), StandardCharsets.UTF_8) : null;
	}

	// last LOG_TAIL bytes, a cut 1st line dropped
	static String tail(Path file) throws IOException {
		if (!Files.isRegularFile(file)) return null;
		long size = Files.size(file);
		try (InputStream in = Files.newInputStream(file)) {
			in.skipNBytes(Math.max(0, size - LOG_TAIL));
			String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
			if (size <= LOG_TAIL) return text;
			int newline = text.indexOf('\n');
			return newline < 0 ? "" : text.substring(newline + 1);
		}
	}
}
