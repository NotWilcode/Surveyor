package dev.skysurveyor.money;

// sales.jsonl line, one per coins line of a trade in a vanguard window (design 0.32 s5). epoch ms, lines never change
// shaft = enteredAt of the vanguard shaft, session = its session
// coins = what came in, negative = u gave coins (refund). new fields at the end
public record Sale(long at, long shaft, double coins, long session) {
	public static final String FILE = "sales.jsonl";

	public boolean complete() {
		return at > 0 && shaft > 0 && session > 0;
	}
}
