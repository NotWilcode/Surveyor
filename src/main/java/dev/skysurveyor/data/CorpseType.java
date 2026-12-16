package dev.skysurveyor.data;

import java.util.List;

// enum order = display order, colours display choice. keys research/01
public enum CorpseType {
	// helmet = the corpse stands head id (game logs 12-08)
	LAPIS("Lapis", "§9", 0xFF5555FF, null, "LAPIS_ARMOR_HELMET"),
	UMBER("Umber", "§6", 0xFFFFAA00, "Umber Key", "ARMOR_OF_YOG_HELMET"),
	TUNGSTEN("Tungsten", "§7", 0xFFAAAAAA, "Tungsten Key", "MINERAL_HELMET"),
	VANGUARD("Vanguard", "§b", 0xFF55FFFF, "Skeleton Key", "VANGUARD_HELMET");

	public static final List<String> ORDER = List.of(LAPIS.label, UMBER.label, TUNGSTEN.label, VANGUARD.label);
	// share a loot table + the calculators key columns (research/16)
	public static final List<CorpseType> KEY_LOOT = List.of(TUNGSTEN, UMBER);

	private final String label;
	private final String color;
	private final int argb;
	private final String key;
	private final String helmet;

	CorpseType(String label, String color, int argb, String key, String helmet) {
		this.label = label;
		this.color = color;
		this.argb = argb;
		this.key = key;
		this.helmet = helmet;
	}

	// tab list name, f.e. "Lapis"
	public String label() {
		return label;
	}

	// null = unknown
	public static CorpseType of(String label) {
		for (CorpseType type : values()) {
			if (type.label.equals(label)) return type;
		}
		return null;
	}

	public static String color(String label) {
		CorpseType type = of(label);
		return type == null ? "§f" : type.color;
	}

	public static int argb(String label) {
		CorpseType type = of(label);
		return type == null ? 0xFFFFFFFF : type.argb;
	}

	// null = no key needed
	public static String key(String label) {
		CorpseType type = of(label);
		return type == null ? null : type.key;
	}

	// skyblock id on the stands head, null = no corpse
	public static CorpseType ofHelmet(String id) {
		for (CorpseType type : values()) {
			if (type.helmet.equals(id)) return type;
		}
		return null;
	}

	public int argb() {
		return argb;
	}
}
