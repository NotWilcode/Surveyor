package dev.skysurveyor.deployable;

import java.util.ArrayList;
import java.util.List;

import dev.skysurveyor.util.Resources;

// deployables.txt, file order kept
public final class Deployables {
	// wholeShaft = anyones counts anywhere in a shaft
	public record Kind(String id, String name, char color, boolean wholeShaft) {
	}

	// lore says mining deployable, name not in the file
	public static final Kind UNKNOWN = new Kind("", "deployable", 'f', false);
	// a fresh stand is seen a tick or two after its first count. display choice
	static final int FRESH_SLACK = 2;

	private static Deployables defaults;

	private final List<Kind> kinds = new ArrayList<>();
	private final List<Integer> full = new ArrayList<>();
	private int range;

	Deployables(List<String> lines) {
		for (String raw : lines) {
			String line = raw.strip();
			int eq = line.indexOf('=');
			if (line.startsWith("#") || eq < 0) continue;
			String key = line.substring(0, eq).strip();
			String value = line.substring(eq + 1).strip();
			if (key.equals("range")) {
				range = Integer.parseInt(value);
			} else if (key.equals("full")) {
				for (String n : value.split(",")) full.add(Integer.parseInt(n.strip()));
			} else {
				String[] parts = value.split(",");
				if (parts.length < 3) continue;
				String color = parts[1].strip();
				kinds.add(new Kind(key, parts[0].strip(), color.length() == 2 ? color.charAt(1) : 'f', parts[2].strip().equals("shaft")));
			}
		}
	}

	public static synchronized Deployables defaults() {
		if (defaults == null) {
			List<String> lines = Resources.lines("/skysurveyor/deployables.txt");
			defaults = new Deployables(lines == null ? List.of() : lines);
		}
		return defaults;
	}

	public List<Kind> kinds() {
		return kinds;
	}

	// null = not a mining deployable
	public Kind byName(String name) {
		for (Kind kind : kinds) {
			if (kind.name().equals(name)) return kind;
		}
		return null;
	}

	// blocks
	public int range() {
		return range;
	}

	// a countdown this high was just placed
	public boolean fresh(int seconds) {
		for (int start : full) {
			if (seconds <= start && seconds >= start - FRESH_SLACK) return true;
		}
		return false;
	}
}
