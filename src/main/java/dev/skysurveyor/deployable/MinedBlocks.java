package dev.skysurveyor.deployable;

import java.util.ArrayList;
import java.util.List;

import dev.skysurveyor.util.Resources;

// deployable_blocks.txt, what counts toward "none placed"
public final class MinedBlocks {
	private static MinedBlocks defaults;

	private final List<String> suffixes = new ArrayList<>();
	private final List<String> blocks = new ArrayList<>();

	MinedBlocks(List<String> lines) {
		for (String raw : lines) {
			String line = raw.strip();
			if (line.isEmpty() || line.startsWith("#")) continue;
			String[] parts = line.split("\\s+");
			if (parts.length != 2) continue;
			if (parts[0].equals("suffix")) suffixes.add(parts[1]);
			else if (parts[0].equals("block")) blocks.add(parts[1]);
		}
	}

	public static synchronized MinedBlocks defaults() {
		if (defaults == null) {
			List<String> lines = Resources.lines("/skysurveyor/deployable_blocks.txt");
			defaults = new MinedBlocks(lines == null ? List.of() : lines);
		}
		return defaults;
	}

	// id w/o namespace, null = unknown = no
	public boolean counts(String block) {
		if (block == null) return false;
		if (blocks.contains(block)) return true;
		for (String suffix : suffixes) {
			if (block.endsWith(suffix)) return true;
		}
		return false;
	}
}
