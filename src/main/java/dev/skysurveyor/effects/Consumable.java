package dev.skysurveyor.effects;

import dev.skysurveyor.detection.TextPatterns;

// ids saved in effects.json + pattern keys, never rename
public enum Consumable {
	// price ids from the price cache 12-09. cold resistance isnt in the item list
	PRISTINE_POTATO("pristine_potato", "Pristine Potato", "Chilled Pristine Potato", "CHILLED_PRISTINE_POTATO"),
	FILET_O_FORTUNE("filet_o_fortune", "Filet O' Fortune", "Filet O' Fortune", "FILET_O_FORTUNE"),
	COLD_RESISTANCE("cold_resistance", "Cold Resistance", "Cold Resistance potion", null),
	FIESTA_FLASK("fiesta_flask", "Fiesta Flask", "Fiesta Flask", "FIESTA_FLASK");

	private final String id;
	// same as the hud lines
	private final String label;
	// coins hover
	private final String item;
	// null = no market price
	private final String priceId;

	Consumable(String id, String label, String item, String priceId) {
		this.id = id;
		this.label = label;
		this.item = item;
		this.priceId = priceId;
	}

	public String item() {
		return item;
	}

	public String priceId() {
		return priceId;
	}

	public String id() {
		return id;
	}

	public String label() {
		return label;
	}

	public static Consumable byId(String id) {
		for (Consumable c : values()) {
			if (c.id.equals(id)) return c;
		}
		return null;
	}

	// codes stripped
	public static Consumable ofItem(TextPatterns patterns, String name) {
		for (Consumable c : values()) {
			if (patterns.matches("consumable." + c.id, name)) return c;
		}
		return null;
	}

	// w/o level
	public static Consumable ofEffect(TextPatterns patterns, String effect) {
		for (Consumable c : values()) {
			if (patterns.matches("effect." + c.id, effect)) return c;
		}
		return null;
	}
}
