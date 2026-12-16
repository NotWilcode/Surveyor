package dev.skysurveyor.detection;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;

public final class TabListParser {
	private final TextPatterns patterns;

	public TabListParser(TextPatterns patterns) {
		this.patterns = patterns;
	}

	public boolean inMineshaft(List<String> lines) {
		return lines.stream().anyMatch(line -> patterns.matches("tab.mineshaft_area", TextPatterns.clean(line)));
	}

	// glacite tunnels count too
	public boolean inMiningArea(List<String> lines) {
		return lines.stream().anyMatch(line -> patterns.matches("tab.mining_area", TextPatterns.clean(line)));
	}

	public boolean hasCorpsesWidget(List<String> lines) {
		return lines.stream().anyMatch(line -> patterns.matches("tab.corpses_header", TextPatterns.clean(line)));
	}

	// null = widget not in the tab list
	// widget only in the mines, not in shafts. empty tab = still loading
	public static boolean pityMissing(List<String> lines, boolean inMiningArea, Pity pity) {
		return !lines.isEmpty() && inMiningArea && pity == null;
	}

	public Pity pity(List<String> lines) {
		for (String line : lines) {
			Matcher m = patterns.match("tab.pity_mineshafts", TextPatterns.clean(line));
			if (m != null) return new Pity(TextPatterns.number(m.group("now")), TextPatterns.number(m.group("max")));
		}
		return null;
	}

	public record Pity(long now, long max) {
	}

	public List<Corpse> corpses(List<String> lines) {
		List<Corpse> corpses = new ArrayList<>();
		boolean inWidget = false;
		for (String line : lines) {
			String text = TextPatterns.clean(line);
			if (!inWidget) {
				inWidget = patterns.matches("tab.corpses_header", text);
				continue;
			}
			Matcher m = patterns.match("tab.corpse", text);
			if (m == null) break;
			corpses.add(new Corpse(m.group("type"), m.group("status").equals("LOOTED")));
		}
		return List.copyOf(corpses);
	}
}
