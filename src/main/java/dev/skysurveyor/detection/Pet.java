package dev.skysurveyor.detection;

// rarity = the names colour code, '6' legendary. NONE = "No pet selected"
public record Pet(String name, int level, char rarity) {
	public static final Pet NONE = new Pet("", 0, ' ');

	// frozen perfection, +lvl/100 pristine a corpse, legendary only (golem-pristine-design)
	public double perfection() {
		return name.equals("Glacite Golem") && rarity == '6' ? level / 100.0 : 0;
	}
}
