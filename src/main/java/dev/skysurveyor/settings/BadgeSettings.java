package dev.skysurveyor.settings;

import com.google.gson.annotations.SerializedName;

// "badges" in config.json, names never rename. since 0.28.0-alpha.15
public record BadgeSettings(Placement placement) {
	// front, nick 11-29
	public static final BadgeSettings DEFAULTS = new BadgeSettings(Placement.FRONT);

	public enum Placement {
		@SerializedName("front")
		FRONT,
		@SerializedName("before_name")
		BEFORE_NAME,
		@SerializedName("after")
		AFTER
	}

	// missing or a later mods choice = default
	public BadgeSettings repaired() {
		return new BadgeSettings(placement == null ? DEFAULTS.placement : placement);
	}

	public BadgeSettings withPlacement(Placement value) {
		return new BadgeSettings(value);
	}
}
