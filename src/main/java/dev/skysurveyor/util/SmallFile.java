package dev.skysurveyor.util;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Function;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// one small json file read whole, io thread only
public final class SmallFile {
	private static final Logger LOGGER = LoggerFactory.getLogger("Surveyor");

	private SmallFile() {
	}

	// missing = none, unreadable = moved aside + none, null = couldnt move it, never save over it
	// parse throws on a broken file, never returns null. what = whats lost w/o it, for the log
	public static <T> T read(Path file, Function<String, T> parse, T none, String what) {
		if (!Files.isRegularFile(file)) return none;
		try {
			return parse.apply(Files.readString(file, StandardCharsets.UTF_8));
		} catch (IOException | RuntimeException e) {
			LOGGER.warn("Could not read {}, starting w/o {}: {}", file, what, e.toString());
			try {
				Files.move(file, file.resolveSibling(file.getFileName() + "." + System.currentTimeMillis() + ".bad"));
			} catch (IOException moveFailed) {
				LOGGER.warn("Could not move {} aside, not saving {}: {}", file, what, moveFailed.toString());
				return null;
			}
			return none;
		}
	}

	public static void write(Path file, String text) {
		try {
			SafeWrite.write(file, text);
		} catch (IOException e) {
			LOGGER.warn("Could not save {}: {}", file, e.toString());
		}
	}
}
