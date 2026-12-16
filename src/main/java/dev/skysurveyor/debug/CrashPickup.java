package dev.skysurveyor.debug;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import dev.skysurveyor.util.DataFolder;

// did the game crash last time? reads the newest crash report written since the last start (reports-design 9)
// a stamp file w/ the start time, not a marker deleted on stop: a crash may still run the stop hooks
public final class CrashPickup {
	public static final String STAMP = "last-start.txt";
	// display choice, the zip has the whole file
	static final int STACK_LINES = 15;

	private CrashPickup() {
	}

	// ours = dev.skysurveyor or one of our mixins is in its stack
	public record Crash(Path file, boolean ours, String description, List<String> stack) {
		public String name() {
			return file.getFileName().toString();
		}

		public String line() {
			return "The game crashed last time (" + name() + "), Surveyor " + (ours ? "is" : "isn't") + " in its stack";
		}

		public List<String> lines() {
			List<String> lines = new ArrayList<>();
			lines.add(line());
			if (description != null) lines.add("Description: " + description);
			lines.addAll(stack);
			return lines;
		}
	}

	// io thread at start. null = no crash or 1st start w/ this. writes the stamp for next time
	public static Crash check(Path data, Path gameDir, long now) throws IOException {
		Path stamp = data.resolve(STAMP);
		Long last = read(stamp);
		Files.createDirectories(data);
		Files.writeString(stamp, Long.toString(now), StandardCharsets.UTF_8);
		if (last == null) return null;
		Path newest = newest(gameDir.resolve("crash-reports"), last, now);
		return newest == null ? null : parse(newest, Files.readString(newest, StandardCharsets.UTF_8));
	}

	static Crash parse(Path file, String text) {
		String description = null;
		List<String> stack = new ArrayList<>();
		boolean ours = false;
		String[] lines = text.split("\r?\n");
		for (int i = 0; i < lines.length; i++) {
			String line = lines[i];
			if (line.contains("dev.skysurveyor") || line.contains("$skysurveyor$")) ours = true;
			if (description == null && line.startsWith("Description: ")) {
				description = line.substring("Description: ".length());
				// exception + its frames after one blank line
				int at = i + 1;
				while (at < lines.length && lines[at].isBlank()) at++;
				for (; at < lines.length && !lines[at].isBlank() && stack.size() < STACK_LINES; at++) stack.add(lines[at].strip());
			}
		}
		return new Crash(file, ours, description, List.copyOf(stack));
	}

	// newest crash-*.txt written after the last start
	static Path newest(Path folder, long since, long now) throws IOException {
		return DataFolder.newest(folder, (f, at) -> f.getFileName().toString().startsWith("crash-") && f.getFileName().toString().endsWith(".txt")
				&& at > since && at <= now);
	}

	private static Long read(Path stamp) {
		try {
			return Long.parseLong(Files.readString(stamp, StandardCharsets.UTF_8).strip());
		} catch (IOException | NumberFormatException e) {
			return null;
		}
	}
}
