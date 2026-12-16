package dev.skysurveyor.hud;

import java.util.List;

// a note when a tab widget the hud reads is off (nick 11-29). order = row order
public enum WidgetNote {
	EFFECTS(List.of("§cEffects widget not in tab", "§7Turn it on in /tab, 5+ effects"), false),
	// note says it instead of Pity: -
	PITY(List.of("§cPity widget not in tab", "§7Turn it on in /tab"), true),
	// chat still runs it, less exact
	ABILITY(List.of("§cPickaxe Ability widget not in tab", "§7Turn it on in /tab"), false);

	private final List<String> text;
	private final boolean hidesLine;

	WidgetNote(List<String> text, boolean hidesLine) {
		this.text = text;
		this.hidesLine = hidesLine;
	}

	public List<String> text() {
		return text;
	}

	// easy lines only, typed text stays
	public boolean hidesLine() {
		return hidesLine;
	}

	public boolean covers(HudValue value) {
		return switch (this) {
			case EFFECTS -> value.consumable() != null;
			case PITY -> value == HudValue.PITY;
			case ABILITY -> value == HudValue.PICKAXE_ABILITY;
		};
	}
}
