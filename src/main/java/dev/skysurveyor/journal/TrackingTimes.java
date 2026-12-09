package dev.skysurveyor.journal;

// journal > tracking settings in ms. display choices, not game numbers
public record TrackingTimes(long pauseMillis, long breakMillis, long sessionGapMillis) {
	// what it always was b4 0.30
	public static final TrackingTimes DEFAULTS = new TrackingTimes(Pauses.SPAWN_DELAY_MILLIS, Breaks.BREAK_MILLIS, Journal.SESSION_GAP_MILLIS);
}
