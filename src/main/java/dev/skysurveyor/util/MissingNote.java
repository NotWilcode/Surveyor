package dev.skysurveyor.util;

// note once a tab widget is missing this long. client thread
public final class MissingNote {
	// pity + effects notes. display choice
	public static final long AFTER_MILLIS = 5_000;

	private Long missingSince;
	private boolean on;

	public void update(long now, boolean missing) {
		missingSince = !missing ? null : missingSince == null ? now : missingSince;
		on = missingSince != null && now - missingSince >= AFTER_MILLIS;
	}

	public void reset() {
		update(0, false);
	}

	public boolean on() {
		return on;
	}
}
