package dev.skysurveyor.journal;

// breaks.jsonl line: gap w/o mining over Breaks.SAVE_MILLIS (over 2 min b4 0.30.0-alpha.5). epoch ms
// from = last mining/exit, to = next mining/entry. whole gap, counted part on read
// new fields at the end, bump VERSION if a meaning changes
// pause since 0.28.0-alpha.7: null = break, "spawn" or "manual" = paused, all of it counts
public record BreakEntry(int version, long sessionId, long from, long to, String pause) {
	public static final int VERSION = 1;

	public BreakEntry(int version, long sessionId, long from, long to) {
		this(version, sessionId, from, to, null);
	}

	public boolean paused() {
		return pause != null;
	}
}
