package dev.skysurveyor.sound;

// ids permanent (config.json). LiveSounds maps them to SoundEvents, pitch display choice
public enum BuiltInSound {
	PLING("pling", "Pling", 1.5f),
	BASS("bass", "Bass", 0.7f),
	BELL("bell", "Bell", 1f),
	CHIME("chime", "Chime", 1f),
	HARP("harp", "Harp", 1f),
	BIT("bit", "Bit", 1f),
	XYLOPHONE("xylophone", "Xylophone", 1f),
	COW_BELL("cow_bell", "Cow bell", 1f),
	DING("ding", "Ding", 1f),
	XP("xp", "Experience", 1f),
	LEVEL_UP("level_up", "Level up", 1f),
	ANVIL("anvil", "Anvil", 1f),
	AMETHYST("amethyst", "Amethyst", 1f),
	BEACON("beacon", "Beacon", 1f);

	private final String id;
	private final String label;
	private final float pitch;

	BuiltInSound(String id, String label, float pitch) {
		this.id = id;
		this.label = label;
		this.pitch = pitch;
	}

	public String id() {
		return id;
	}

	public String label() {
		return label;
	}

	public float pitch() {
		return pitch;
	}

	// null = not a built-in
	public static BuiltInSound of(String id) {
		for (BuiltInSound sound : values()) {
			if (sound.id.equals(id)) return sound;
		}
		return null;
	}
}
