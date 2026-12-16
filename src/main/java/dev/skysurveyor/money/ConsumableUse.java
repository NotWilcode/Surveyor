package dev.skysurveyor.money;

// consumables.jsonl line, one per own use (design 0.30 s5). epoch ms, lines never change
// id = Consumable id. price = insta-buy or lowest bin then, null = none. the potion: one of each brew part, a use = a 3rd (PriceRules)
// session = the one its charged to, used w/o one = the next that started while it ran
// splash since 0.30.0-alpha.17, null = not one. new fields at the end
public record ConsumableUse(long at, String id, Double price, long session, Boolean splash) {
	public static final String FILE = "consumables.jsonl";

	public boolean isSplash() {
		return Boolean.TRUE.equals(splash);
	}

	public boolean complete() {
		return id != null && at > 0 && session > 0;
	}
}
