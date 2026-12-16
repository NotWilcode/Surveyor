package dev.skysurveyor.sound;

import dev.skysurveyor.settings.SettingsList;

// ids permanent (config.json keys). defaults = the sounds before 0.29
public enum AlertSound {
	READY("ready", SettingsList.READY_ALERT, BuiltInSound.PLING),
	HOLD("hold", SettingsList.HOLD_BOOST, BuiltInSound.BASS),
	PITY("pity", SettingsList.PITY_ALERT, BuiltInSound.BASS),
	EFFECT("effect", SettingsList.EFFECT_ALERT, BuiltInSound.BASS),
	DEPLOYABLE("deployable", SettingsList.DEPLOYABLE_ALERT, BuiltInSound.BASS),
	SWAP_DRILL("swap_drill", SettingsList.SWAP_DRILL, BuiltInSound.PLING),
	GOAL("goal", SettingsList.GOAL_ALERT, BuiltInSound.PLING),
	COOLDOWN("cooldown", SettingsList.COOLDOWN_ALERT, BuiltInSound.PLING),
	LEVEL_UP("level_up", SettingsList.LEVEL_UP_ALERT, BuiltInSound.LEVEL_UP);

	// 0.8 before 0.29
	public static final int DEFAULT_VOLUME = 80;

	private final String id;
	private final String setting;
	private final BuiltInSound fallback;

	AlertSound(String id, String setting, BuiltInSound fallback) {
		this.id = id;
		this.setting = setting;
		this.fallback = fallback;
	}

	public String id() {
		return id;
	}

	// the settings row it sits on
	public String setting() {
		return setting;
	}

	public BuiltInSound fallback() {
		return fallback;
	}

	// null = no sound on that row
	public static AlertSound ofSetting(String name) {
		for (AlertSound sound : values()) {
			if (sound.setting.equals(name)) return sound;
		}
		return null;
	}
}
