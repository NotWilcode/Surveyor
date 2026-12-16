package dev.skysurveyor.journal;

import java.util.List;

// shafts = w/ flask running, known = shafts that track it (0.27.0-alpha.3+)
public record FlaskUse(int shafts, int known, long millis) {
	public static FlaskUse of(List<JournalEntry> entries) {
		int shafts = 0;
		int known = 0;
		long millis = 0;
		for (JournalEntry entry : entries) {
			Long flask = entry.flaskMillis();
			if (flask == null) continue;
			known++;
			if (flask <= 0) continue;
			shafts++;
			millis += flask;
		}
		return new FlaskUse(shafts, known, millis);
	}

	public boolean any() {
		return shafts > 0;
	}
}
