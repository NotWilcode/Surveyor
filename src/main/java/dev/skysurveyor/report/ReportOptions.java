package dev.skysurveyor.report;

import java.util.List;

import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.report.ReportText.Section;

// what the player picked on the report screen. not saved
// about null = not picked, session null = from about, NONE = none
public record ReportOptions(About about, String note, Long session, boolean mods, boolean pc, boolean gear, boolean recording) {
	public static final ReportOptions DEFAULTS = new ReportOptions(null, "", null, true, true, true, true);
	// session ids are start times, never negative
	public static final long NONE = -1L;
	public static final String LEFT_OUT = "left out by the player";
	// display choice
	public static final int NOTE_MAX = 120;

	public enum About {
		WRONG_NUMBER("Wrong number"),
		MISSED("Something wasn't noticed"),
		CALCULATOR("Calculator"),
		PROGRESSION("Progression"),
		HUD("HUD or screen"),
		CRASH("Crash or error"),
		OTHER("Other");

		private final String displayName;

		About(String displayName) {
			this.displayName = displayName;
		}

		public String displayName() {
			return displayName;
		}
	}

	public ReportOptions withAbout(About value) {
		return new ReportOptions(value, note, session, mods, pc, gear, recording);
	}

	public ReportOptions withNote(String value) {
		return new ReportOptions(about, value, session, mods, pc, gear, recording);
	}

	public ReportOptions withSession(Long value) {
		return new ReportOptions(about, note, value, mods, pc, gear, recording);
	}

	// not picked: only the session kinds get the running one, else the newest
	public boolean wantsSession() {
		if (session != null) return session != NONE;
		return about == About.WRONG_NUMBER || about == About.MISSED;
	}

	public ReportOptions withMods(boolean value) {
		return new ReportOptions(about, note, session, value, pc, gear, recording);
	}

	public ReportOptions withPc(boolean value) {
		return new ReportOptions(about, note, session, mods, value, gear, recording);
	}

	public ReportOptions withGear(boolean value) {
		return new ReportOptions(about, note, session, mods, pc, value, recording);
	}

	public ReportOptions withRecording(boolean value) {
		return new ReportOptions(about, note, session, mods, pc, gear, value);
	}

	// a switched off section keeps its heading, so we see it was left out and not empty
	public static Section maybe(boolean on, String title, List<String> lines) {
		return new Section(title, on ? lines : List.of(LEFT_OUT));
	}

	// one line, no § codes, not too long
	public static String cleanNote(String note) {
		String clean = note == null ? "" : TextPatterns.strip(note).replaceAll("\\p{Cntrl}", " ").strip();
		return clean.length() > NOTE_MAX ? clean.substring(0, NOTE_MAX) : clean;
	}
}
