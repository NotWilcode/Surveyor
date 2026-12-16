package dev.skysurveyor.skills;

// xp.jsonl line, mining xp the mod saw (design 0.32 s2). epoch ms, lines never change, new fields at the end
// shaft = enteredAt of the shaft it came in, 0 = outside one. session 0 = none running
public record XpGain(long at, long session, long shaft, long xp) {
	public static final String FILE = "xp.jsonl";

	public boolean complete() {
		return at > 0 && xp > 0;
	}
}
