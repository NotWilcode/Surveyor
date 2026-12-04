package dev.skysurveyor.util;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.BiPredicate;
import java.util.stream.Stream;

public final class DataFolder {
	public static final String NAME = "skysurveyor";
	// newest first: shaftjournal 0.4.0 to 0.20.x, shafttools before that
	static final List<String> OLD_NAMES = List.of("shaftjournal", "shafttools");
	// game logs, "recordings" till 0.28.0
	public static final String LOGS = "logs";
	static final String OLD_LOGS = "recordings";

	private DataFolder() {
	}

	// old one if the move failed, logs never split
	public static Path logs(Path dataFolder) {
		Path logs = dataFolder.resolve(LOGS);
		Path old = dataFolder.resolve(OLD_LOGS);
		return !Files.exists(logs) && Files.isDirectory(old) ? old : logs;
	}

	// never over a file in logs
	public static boolean migrateLogs(Path dataFolder) throws IOException {
		Path logs = dataFolder.resolve(LOGS);
		Path old = dataFolder.resolve(OLD_LOGS);
		if (!Files.isDirectory(old)) return false;
		if (!Files.exists(logs)) {
			Files.move(old, logs);
			return true;
		}
		if (!Files.isDirectory(logs)) return false;
		// an older jar wrote here again after the move
		boolean moved = false;
		try (Stream<Path> files = Files.list(old)) {
			for (Path file : files.toList()) {
				Path to = logs.resolve(file.getFileName());
				if (Files.exists(to)) continue;
				Files.move(file, to);
				moved = true;
			}
		}
		try (Stream<Path> left = Files.list(old)) {
			if (left.findAny().isEmpty()) Files.delete(old);
		}
		return moved;
	}

	// old one if the move failed, data never splits
	public static Path in(Path gameDir) {
		Path current = gameDir.resolve(NAME);
		if (Files.exists(current)) return current;
		Path old = old(gameDir);
		return old == null ? current : old;
	}

	// skip if new exists, never over newer data
	// one rename, never half copied
	public static String migrate(Path gameDir) throws IOException {
		Path current = gameDir.resolve(NAME);
		Path old = old(gameDir);
		if (old == null || Files.exists(current)) return null;
		Files.move(old, current);
		return old.getFileName().toString();
	}

	private static Path old(Path gameDir) {
		for (String name : OLD_NAMES) {
			Path old = gameDir.resolve(name);
			if (Files.isDirectory(old)) return old;
		}
		return null;
	}

	// newest file in folder by mtime that passes the filter, null = none
	public static Path newest(Path folder, BiPredicate<Path, Long> keep) throws IOException {
		if (!Files.isDirectory(folder)) return null;
		Path newest = null;
		long newestAt = Long.MIN_VALUE;
		try (Stream<Path> files = Files.list(folder)) {
			for (Path file : (Iterable<Path>) files::iterator) {
				long at = modified(file);
				if (Files.isRegularFile(file) && keep.test(file, at) && at > newestAt) {
					newest = file;
					newestAt = at;
				}
			}
		}
		return newest;
	}

	// 0 = gone or unreadable
	public static long modified(Path file) {
		try {
			return Files.getLastModifiedTime(file).toMillis();
		} catch (IOException e) {
			return 0;
		}
	}
}
