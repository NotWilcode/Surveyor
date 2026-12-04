package dev.skysurveyor.journal;

// once per game start, till the 1st shaft. nothing saved
public final class FirstRunHint {
	public static final String TEXT = "§b[Surveyor] §7Tracking your shafts. §f/sv §7opens the journal, §f/sv hud §7moves the boxes.";
	// reports design 12-03, only while auto-record is on
	public static final String RECORDING = "§b[Surveyor] §7Surveyor keeps a week of recordings of your mining for bug reports. Names are "
			+ "masked and nothing leaves your PC unless you send it. §fSettings, Bug reports§7.";

	private boolean shown;

	// not loaded = cant tell
	public boolean check(boolean inMines, boolean journalLoaded, int shafts) {
		if (shown || !inMines || !journalLoaded || shafts > 0) return false;
		shown = true;
		return true;
	}
}
