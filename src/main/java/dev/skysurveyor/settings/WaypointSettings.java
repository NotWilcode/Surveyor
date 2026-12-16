package dev.skysurveyor.settings;

import dev.skysurveyor.util.Format;

// "waypoints" in config.json, names never rename. colors = "#RRGGBB". corpse + corpseColor 0.29.1
public record WaypointSettings(Boolean fossil, String color, Boolean corpse, String corpseColor) {
	// both on, nick 11-21 + 12-08. colours = display choice
	public static final WaypointSettings DEFAULTS = new WaypointSettings(true, "#FF55FF", true, "#55FFFF");

	// missing or weird = default
	public WaypointSettings repaired() {
		return new WaypointSettings(fossil == null ? DEFAULTS.fossil : fossil, Format.rgb(color) == null ? DEFAULTS.color : color,
				corpse == null ? DEFAULTS.corpse : corpse, Format.rgb(corpseColor) == null ? DEFAULTS.corpseColor : corpseColor);
	}

	public boolean isFossil() {
		return fossil;
	}

	public int colorRgb() {
		Integer rgb = Format.rgb(color);
		return rgb == null ? Format.rgb(DEFAULTS.color) : rgb;
	}

	public boolean isCorpse() {
		return corpse;
	}

	public int corpseRgb() {
		Integer rgb = Format.rgb(corpseColor);
		return rgb == null ? Format.rgb(DEFAULTS.corpseColor) : rgb;
	}

	public WaypointSettings withFossil(boolean value) {
		return new WaypointSettings(value, color, corpse, corpseColor);
	}

	public WaypointSettings withColor(int rgb) {
		return new WaypointSettings(fossil, Format.hex(rgb), corpse, corpseColor);
	}

	public WaypointSettings withCorpse(boolean value) {
		return new WaypointSettings(fossil, color, value, corpseColor);
	}

	public WaypointSettings withCorpseColor(int rgb) {
		return new WaypointSettings(fossil, color, corpse, Format.hex(rgb));
	}
}
