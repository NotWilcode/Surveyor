package dev.skysurveyor.journal;

import java.util.List;

// shafts = fiesta on when u left, known = shafts that track it (0.27.0-alpha.3+)
public record FiestaUse(int shafts, int known) {
	public static FiestaUse of(List<JournalEntry> entries) {
		int shafts = 0;
		int known = 0;
		for (JournalEntry entry : entries) {
			Boolean fiesta = entry.fiesta();
			if (fiesta == null) continue;
			known++;
			if (fiesta) shafts++;
		}
		return new FiestaUse(shafts, known);
	}

	public boolean any() {
		return shafts > 0;
	}
}
