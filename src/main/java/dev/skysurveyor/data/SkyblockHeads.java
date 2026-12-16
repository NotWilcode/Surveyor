package dev.skysurveyor.data;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import dev.skysurveyor.util.Resources;

public final class SkyblockHeads {
	// signature null = unsigned
	public record Skin(String value, String signature) {
	}

	private static SkyblockHeads defaults;

	private final Map<String, Skin> byId = new HashMap<>();

	SkyblockHeads(List<String> lines) {
		for (String line : lines) {
			line = line.strip();
			if (line.isEmpty() || line.startsWith("#")) continue;
			String[] fields = line.split("\\s+");
			if (fields.length < 2) continue;
			byId.put(fields[0], new Skin(fields[1], fields.length > 2 ? fields[2] : null));
		}
	}

	public static synchronized SkyblockHeads defaults() {
		if (defaults == null) {
			List<String> lines = Resources.lines("/skysurveyor/skyblock_heads.txt");
			defaults = new SkyblockHeads(lines == null ? List.of() : lines);
		}
		return defaults;
	}

	public Skin get(String id) {
		return byId.get(id);
	}
}
