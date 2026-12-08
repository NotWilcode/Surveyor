package dev.skysurveyor.screen;

import java.util.List;

// what the session card can show. ids are saved (journalLayout.card), never rename
// group: a line is drawn where two neighbours differ. 3 = coins, brings the prices line
record CardNumber(String id, String label, int group) {
	static final List<CardNumber> ALL = List.of(
			new CardNumber("length", "Length", 1), new CardNumber("shafts", "Shafts", 1), new CardNumber("mined", "Shafts mined", 1),
			new CardNumber("rate", "Shafts / h", 1), new CardNumber("spawn", "Avg spawn", 1), new CardNumber("fastest", "Fastest spawn", 1),
			new CardNumber("inside", "Time inside", 1),
			new CardNumber("corpses", "Corpses", 2), new CardNumber("lapis", "Lapis looted", 2), new CardNumber("powder", "Powder", 2),
			new CardNumber("pristine", "Pristine procs", 2), new CardNumber("eff", "Efficiency", 2),
			new CardNumber("coins", "Coins", 3), new CardNumber("coinRate", "Coins / h", 3), new CardNumber("perShaft", "Coins / shaft", 3));

	static final int COINS = 3;

	static List<String> ids() {
		return ALL.stream().map(CardNumber::id).toList();
	}

	// null = not ours
	static CardNumber of(String id) {
		for (CardNumber number : ALL) {
			if (number.id().equals(id)) return number;
		}
		return null;
	}

	// known ids in the lists order, none left = the defaults
	static List<CardNumber> picked(List<String> ids, List<String> defaults) {
		return LayoutEdit.shown(ids, ids(), defaults).stream().map(CardNumber::of).toList();
	}
}
