package dev.skysurveyor.report;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

// latest.log for the zip: surveyor's own lines + guard errors w/ their stack. no chat
// prod log has no logger name: "[10:47:13] [Surveyor badges/INFO]: ..."
public final class ReportLog {
	private static final Pattern START = Pattern.compile("^\\[\\d\\d:\\d\\d:\\d\\d\\] ");
	private static final Pattern LOADING = Pattern.compile("Loading \\d+ mods:");
	// display choices
	static final int MAX_STACK = 30;
	static final int MAX_RECORDS = 400;
	static final int MAX_LINE = 500;

	private ReportLog() {
	}

	// newest MAX_RECORDS kept, oldest 1st
	public static List<String> filter(String log) {
		List<List<String>> records = new ArrayList<>();
		List<String> current = null;
		for (String line : log.replace("\r", "").split("\n")) {
			if (START.matcher(line).find() || current == null) {
				current = new ArrayList<>();
				records.add(current);
			}
			current.add(line);
		}
		List<String> out = new ArrayList<>();
		List<List<String>> chosen = new ArrayList<>();
		for (int i = records.size() - 1; i >= 0 && chosen.size() < MAX_RECORDS; i--) {
			if (keeps(records.get(i))) chosen.addFirst(records.get(i));
		}
		for (List<String> record : chosen) {
			for (int i = 0; i < record.size() && i <= MAX_STACK; i++) {
				String line = record.get(i);
				out.add(line.length() > MAX_LINE ? line.substring(0, MAX_LINE) + "..." : line);
			}
			if (record.size() > MAX_STACK + 1) out.add("\t... " + (record.size() - MAX_STACK - 1) + " more");
		}
		return out;
	}

	static boolean keeps(List<String> record) {
		String first = record.getFirst();
		// chat can hold names + dms. reload + loader list every mod, the Other mods switch decides that
		if (first.contains("[CHAT]") || first.contains("Reloading ResourceManager") || LOADING.matcher(first).find()) return false;
		for (String line : record) {
			String lower = line.toLowerCase(Locale.ROOT);
			// guard logs "Error in X, carrying on"
			if (lower.contains("surveyor") || lower.contains("carrying on")) return true;
		}
		return false;
	}
}
