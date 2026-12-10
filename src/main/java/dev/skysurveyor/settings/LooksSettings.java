package dev.skysurveyor.settings;

import java.time.LocalDate;
import java.time.Month;

import com.google.gson.annotations.SerializedName;

import dev.skysurveyor.api.look.LookAddonRegistry;

// "looks" in config.json, names never rename. since 0.29.0-christmas.1
public record LooksSettings(String look, Style style, Accent accent, Snow snow, Boolean moves, Integer opacity, Boolean hud, Boolean board) {
	// design round 2 (12-08): auto, snowfall, red, light, 85%
	public static final LooksSettings DEFAULTS = new LooksSettings(Look.AUTO.id(), Style.SNOWFALL, Accent.RED, Snow.LIGHT, true, 85, true, true);
	public static final int MIN_OPACITY = 40;
	public static final int MAX_OPACITY = 100;

	public enum Look {
		AUTO("auto"),
		ON("on"),
		OFF("off");

		private final String id;

		Look(String id) {
			this.id = id;
		}

		public String id() {
			return id;
		}
	}

	public enum Style {
		@SerializedName("snowfall")
		SNOWFALL,
		@SerializedName("garland")
		GARLAND
	}

	// mc colour codes
	public enum Accent {
		@SerializedName("red")
		RED(0xFF5555),
		@SerializedName("gold")
		GOLD(0xFFAA00),
		@SerializedName("aqua")
		AQUA(0x55FFFF),
		@SerializedName("green")
		GREEN(0x55FF55),
		@SerializedName("pink")
		PINK(0xFF55FF),
		@SerializedName("white")
		WHITE(0xFFFFFF);

		public final int rgb;

		Accent(int rgb) {
			this.rgb = rgb;
		}
	}

	public enum Snow {
		@SerializedName("light")
		LIGHT,
		@SerializedName("heavy")
		HEAVY,
		@SerializedName("off")
		OFF
	}

	// missing or a later mods choice = default
	public LooksSettings repaired() {
		int op = opacity == null ? DEFAULTS.opacity : Math.clamp(opacity, MIN_OPACITY, MAX_OPACITY);
		return new LooksSettings(look == null ? DEFAULTS.look : look, style == null ? DEFAULTS.style : style,
				accent == null ? DEFAULTS.accent : accent, snow == null ? DEFAULTS.snow : snow, moves == null ? DEFAULTS.moves : moves, op,
				hud == null ? DEFAULTS.hud : hud, board == null ? DEFAULTS.board : board);
	}

	// auto = december
	public boolean on(LocalDate today) {
		return switch (look) {
			case "on" -> true;
			case "off" -> false;
			case "auto" -> today.getMonth() == Month.DECEMBER;
			default -> LookAddonRegistry.find(look) != null;
		};
	}

	public boolean isSeasonal() {
		return Look.AUTO.id().equals(look) || Look.ON.id().equals(look);
	}

	public boolean isOff() {
		return Look.OFF.id().equals(look);
	}

	public boolean isMoves() {
		return moves;
	}

	public boolean isHud() {
		return hud;
	}

	public boolean isBoard() {
		return board;
	}

	public LooksSettings withLook(Look value) {
		return withLook(value.id());
	}

	public LooksSettings withLook(String value) {
		return new LooksSettings(value, style, accent, snow, moves, opacity, hud, board);
	}

	public LooksSettings withStyle(Style value) {
		return new LooksSettings(look, value, accent, snow, moves, opacity, hud, board);
	}

	public LooksSettings withAccent(Accent value) {
		return new LooksSettings(look, style, value, snow, moves, opacity, hud, board);
	}

	public LooksSettings withSnow(Snow value) {
		return new LooksSettings(look, style, accent, value, moves, opacity, hud, board);
	}

	public LooksSettings withMoves(boolean value) {
		return new LooksSettings(look, style, accent, snow, value, opacity, hud, board);
	}

	public LooksSettings withOpacity(int value) {
		return new LooksSettings(look, style, accent, snow, moves, Math.clamp(value, MIN_OPACITY, MAX_OPACITY), hud, board);
	}

	public LooksSettings withHud(boolean value) {
		return new LooksSettings(look, style, accent, snow, moves, opacity, value, board);
	}

	public LooksSettings withBoard(boolean value) {
		return new LooksSettings(look, style, accent, snow, moves, opacity, hud, value);
	}
}
