package dev.skysurveyor.debug;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;

import dev.skysurveyor.Surveyor;
import dev.skysurveyor.recorder.ShaftRecorder;

// version, mod + file bits for the report
public final class LiveDebug {
	private LiveDebug() {
	}

	public static String recording(ShaftRecorder recorder) {
		if (!recorder.isRecording()) return "off";
		return (recorder.autoSession() == null ? "manual, " : "auto, ") + DebugInfo.size(recorder.writtenBytes()) + " written, "
				+ String.format(java.util.Locale.ROOT, "%.2f", recorder.tickMillis()) + " ms a tick";
	}

	public static String version(String id) {
		return FabricLoader.getInstance().getModContainer(id).map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("none");
	}

	// top level only, fabric api modules + jar in jar left out
	public static List<String> mods() {
		List<String> mods = new ArrayList<>();
		for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
			String id = mod.getMetadata().getId();
			if (mod.getContainingMod().isPresent() || id.equals(Surveyor.MOD_ID) || id.equals("minecraft") || id.equals("java")
					|| id.equals("fabricloader") || id.startsWith("fabric-") && !id.equals("fabric-api")) {
				continue;
			}
			mods.add(id + " " + mod.getMetadata().getVersion().getFriendlyString());
		}
		mods.sort(String::compareTo);
		return mods;
	}

	// own files, not recordings or caches
	public static List<String> files(Path folder) {
		List<String> files = new ArrayList<>();
		if (!Files.isDirectory(folder)) return files;
		try (Stream<Path> list = Files.list(folder)) {
			for (Path file : list.filter(Files::isRegularFile).sorted().toList()) {
				String name = file.getFileName().toString();
				if (name.equals("prices.json") || name.equals("items.json")) continue;
				long lines = name.endsWith(".jsonl") ? countLines(file) : -1;
				files.add(DebugInfo.file(name, Files.size(file), lines));
			}
		} catch (IOException e) {
			files.add("could not list: " + e);
		}
		return files;
	}

	private static long countLines(Path file) throws IOException {
		try (Stream<String> lines = Files.lines(file)) {
			return lines.filter(line -> !line.isBlank()).count();
		} catch (UncheckedIOException e) {
			return -1;
		}
	}
}
