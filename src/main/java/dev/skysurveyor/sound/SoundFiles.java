package dev.skysurveyor.sound;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

// skysurveyor/sounds, the players own .ogg files. off the client thread
public final class SoundFiles {
	public static final String FOLDER = "sounds";
	// display choice, alerts are short
	public static final long MAX_BYTES = 5L * 1024 * 1024;

	private SoundFiles() {
	}

	// names that play, sorted. no folder = none
	public static List<String> list(Path dir) {
		if (!Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) return List.of();
		List<String> names = new ArrayList<>();
		try (Stream<Path> files = Files.list(dir)) {
			files.forEach(file -> {
				String name = file.getFileName().toString();
				if (resolve(dir, name) != null) names.add(name);
			});
		} catch (IOException e) {
			return List.of();
		}
		names.sort(Comparator.comparing(name -> name.toLowerCase(Locale.ROOT)));
		return names;
	}

	// null = not a name we play: bad name, link, folder, too big, gone
	public static Path resolve(Path dir, String name) {
		if (!SoundPick.fileName(name)) return null;
		Path file = dir.resolve(name);
		if (!file.getParent().equals(dir)) return null;
		try {
			if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) return null;
			return Files.size(file) <= MAX_BYTES ? file : null;
		} catch (IOException e) {
			return null;
		}
	}
}
