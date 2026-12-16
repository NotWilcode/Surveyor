package dev.skysurveyor.data;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import dev.skysurveyor.util.Resources;

// corpse_spots.txt: layout code -> where corpses can lie
public final class CorpseSpots {
	private static final Pattern LINE = Pattern.compile("^(?<code>\\*_C|[A-Z]{4}_\\w)\\s*=\\s*(?<spots>[^#]+)");
	private static final Pattern COMPLETE = Pattern.compile("^complete\\s*=\\s*(?<codes>[^#]*)");
	private static final Pattern SPOT = Pattern.compile("^(-?[\\d.]+)\\s+(-?[\\d.]+)\\s+(-?[\\d.]+)$");
	// crystal shafts share one map
	private static final String CRYSTAL = "*_C";

	private static CorpseSpots defaults;

	// stand feet
	public record Spot(double x, double y, double z) {
	}

	private final Map<String, List<Spot>> spots = new LinkedHashMap<>();
	private final Set<String> complete = new HashSet<>();

	CorpseSpots(List<String> lines) {
		for (String line : lines) {
			Matcher c = COMPLETE.matcher(line.strip());
			if (c.find()) {
				for (String code : c.group("codes").split(",")) {
					if (!code.isBlank()) complete.add(code.strip());
				}
				continue;
			}
			Matcher m = LINE.matcher(line.strip());
			if (!m.find()) continue;
			List<Spot> list = new ArrayList<>();
			for (String part : m.group("spots").split(",")) {
				Matcher s = SPOT.matcher(part.strip());
				if (s.matches()) list.add(new Spot(Double.parseDouble(s.group(1)), Double.parseDouble(s.group(2)), Double.parseDouble(s.group(3))));
			}
			if (!list.isEmpty()) spots.put(m.group("code"), List.copyOf(list));
		}
	}

	public static synchronized CorpseSpots defaults() {
		if (defaults == null) {
			List<String> lines = Resources.lines("/skysurveyor/corpse_spots.txt");
			defaults = new CorpseSpots(lines == null ? List.of() : lines);
		}
		return defaults;
	}

	// empty = none known
	public List<Spot> get(String code) {
		if (code == null) return List.of();
		List<Spot> exact = spots.get(code);
		if (exact != null) return exact;
		return code.endsWith("_C") ? spots.getOrDefault(CRYSTAL, List.of()) : List.of();
	}

	// list looks whole, so its spots may be proven by count
	public boolean complete(String code) {
		if (code == null) return false;
		return complete.contains(code) || code.endsWith("_C") && !spots.containsKey(code) && complete.contains(CRYSTAL);
	}

	public List<String> codes() {
		return List.copyOf(spots.keySet());
	}
}
