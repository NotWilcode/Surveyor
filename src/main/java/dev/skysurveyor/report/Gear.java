package dev.skysurveyor.report;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;

import dev.skysurveyor.detection.TextPatterns;

// the report's Gear section: for us to read, the calculator doesnt (your-numbers-design)
public final class Gear {
	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
	// stats lines have an icon char before the number (your-numbers-design)
	private static final String ICONS = "\\p{Co}";

	private Gear() {
	}

	// legacy text. at -1 = held now, no block hit since start
	public record Item(String name, List<String> lore, long at) {
	}

	// tool null = empty hand, armor head to feet, null = none
	public static List<String> lines(Item tool, List<String> armor, List<String> tabLines, TextPatterns patterns, ZoneId zone) {
		List<String> lines = new ArrayList<>();
		lines.add("Read when the report was made");
		if (tool == null) {
			lines.add("Tool: none in hand, no block mined since the game started");
		} else {
			lines.add("Tool: " + text(tool.name()) + (tool.at() < 0 ? " (in hand, no block mined since the game started)"
					: " (last mined w/ at " + TIME.format(Instant.ofEpochMilli(tool.at()).atZone(zone)) + ")"));
			// blank lore lines dropped, a report section has none
			for (String line : tool.lore()) {
				String text = text(line);
				if (!text.isEmpty()) lines.add("  " + text);
			}
		}
		List<String> names = new ArrayList<>();
		for (String piece : armor) names.add(piece == null ? "none" : text(piece));
		lines.add("Armor: " + String.join(", ", names));
		List<String> widgets = widgets(tabLines, patterns);
		if (widgets.isEmpty()) lines.add("Pet and Stats: not in the tab list");
		lines.addAll(widgets);
		return lines;
	}

	// "Pet:" and "Stats:" + their lines, as the tab list has them
	static List<String> widgets(List<String> tabLines, TextPatterns patterns) {
		List<String> lines = new ArrayList<>();
		boolean inside = false;
		for (String raw : tabLines) {
			String line = TextPatterns.clean(raw);
			Matcher start = patterns.match("tab.gear_widget", line.strip());
			if (start != null) {
				inside = true;
				lines.add(start.group("name") + ":");
				continue;
			}
			// its lines start w/ a space, blank or next header ends it
			if (inside && (line.isBlank() || !line.startsWith(" "))) inside = false;
			if (inside) lines.add("  " + text(line));
		}
		return lines;
	}

	private static String text(String legacy) {
		return TextPatterns.clean(legacy).replaceAll(ICONS, "").strip();
	}
}
