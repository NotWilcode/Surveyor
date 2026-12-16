package dev.skysurveyor.settings;

import dev.skysurveyor.sound.AlertSound;

// "sounds" in config.json since 0.29.0-alpha.3, names never rename. pick = none, a built-in id or file:<name>.ogg,
// an unknown one stays in the file and plays the default. volume 0 to 100. swapDrill since 0.30.0-alpha.4, goal progression slice 4,
// cooldown + levelUp since 0.32
public record SoundSettings(String ready, Integer readyVolume, String hold, Integer holdVolume, String pity, Integer pityVolume,
		String effect, Integer effectVolume, String deployable, Integer deployableVolume, String swapDrill, Integer swapDrillVolume, String goal,
		Integer goalVolume, String cooldown, Integer cooldownVolume, String levelUp, Integer levelUpVolume) {
	public static final SoundSettings DEFAULTS = new SoundSettings(AlertSound.READY.fallback().id(), AlertSound.DEFAULT_VOLUME,
			AlertSound.HOLD.fallback().id(), AlertSound.DEFAULT_VOLUME, AlertSound.PITY.fallback().id(), AlertSound.DEFAULT_VOLUME,
			AlertSound.EFFECT.fallback().id(), AlertSound.DEFAULT_VOLUME, AlertSound.DEPLOYABLE.fallback().id(), AlertSound.DEFAULT_VOLUME,
			AlertSound.SWAP_DRILL.fallback().id(), AlertSound.DEFAULT_VOLUME, AlertSound.GOAL.fallback().id(), AlertSound.DEFAULT_VOLUME,
			AlertSound.COOLDOWN.fallback().id(), AlertSound.DEFAULT_VOLUME, AlertSound.LEVEL_UP.fallback().id(), AlertSound.DEFAULT_VOLUME);

	public SoundSettings(String ready, Integer readyVolume, String hold, Integer holdVolume, String pity, Integer pityVolume, String effect,
			Integer effectVolume, String deployable, Integer deployableVolume, String swapDrill, Integer swapDrillVolume) {
		this(ready, readyVolume, hold, holdVolume, pity, pityVolume, effect, effectVolume, deployable, deployableVolume, swapDrill, swapDrillVolume, null,
				null, null, null, null, null);
	}

	// missing = default
	public SoundSettings repaired() {
		SoundSettings d = DEFAULTS;
		return new SoundSettings(ready == null ? d.ready : ready, readyVolume == null ? d.readyVolume : readyVolume, hold == null ? d.hold : hold,
				holdVolume == null ? d.holdVolume : holdVolume, pity == null ? d.pity : pity, pityVolume == null ? d.pityVolume : pityVolume,
				effect == null ? d.effect : effect, effectVolume == null ? d.effectVolume : effectVolume,
				deployable == null ? d.deployable : deployable, deployableVolume == null ? d.deployableVolume : deployableVolume,
				swapDrill == null ? d.swapDrill : swapDrill, swapDrillVolume == null ? d.swapDrillVolume : swapDrillVolume,
				goal == null ? d.goal : goal, goalVolume == null ? d.goalVolume : goalVolume,
				cooldown == null ? d.cooldown : cooldown, cooldownVolume == null ? d.cooldownVolume : cooldownVolume,
				levelUp == null ? d.levelUp : levelUp, levelUpVolume == null ? d.levelUpVolume : levelUpVolume);
	}

	public String pick(AlertSound sound) {
		return switch (sound) {
			case READY -> ready;
			case HOLD -> hold;
			case PITY -> pity;
			case EFFECT -> effect;
			case DEPLOYABLE -> deployable;
			case SWAP_DRILL -> swapDrill;
			case GOAL -> goal;
			case COOLDOWN -> cooldown;
			case LEVEL_UP -> levelUp;
		};
	}

	// hand edits out of range clamp
	public int volume(AlertSound sound) {
		int volume = switch (sound) {
			case READY -> readyVolume;
			case HOLD -> holdVolume;
			case PITY -> pityVolume;
			case EFFECT -> effectVolume;
			case DEPLOYABLE -> deployableVolume;
			case SWAP_DRILL -> swapDrillVolume;
			case GOAL -> goalVolume;
			case COOLDOWN -> cooldownVolume;
			case LEVEL_UP -> levelUpVolume;
		};
		return Math.clamp(volume, 0, 100);
	}

	public SoundSettings with(AlertSound sound, String pick) {
		return new SoundSettings(sound == AlertSound.READY ? pick : ready, readyVolume, sound == AlertSound.HOLD ? pick : hold, holdVolume,
				sound == AlertSound.PITY ? pick : pity, pityVolume, sound == AlertSound.EFFECT ? pick : effect, effectVolume,
				sound == AlertSound.DEPLOYABLE ? pick : deployable, deployableVolume, sound == AlertSound.SWAP_DRILL ? pick : swapDrill,
				swapDrillVolume, sound == AlertSound.GOAL ? pick : goal, goalVolume, sound == AlertSound.COOLDOWN ? pick : cooldown, cooldownVolume,
				sound == AlertSound.LEVEL_UP ? pick : levelUp, levelUpVolume);
	}

	public SoundSettings withVolume(AlertSound sound, int volume) {
		return new SoundSettings(ready, sound == AlertSound.READY ? volume : readyVolume, hold, sound == AlertSound.HOLD ? volume : holdVolume,
				pity, sound == AlertSound.PITY ? volume : pityVolume, effect, sound == AlertSound.EFFECT ? volume : effectVolume, deployable,
				sound == AlertSound.DEPLOYABLE ? volume : deployableVolume, swapDrill,
				sound == AlertSound.SWAP_DRILL ? volume : swapDrillVolume, goal, sound == AlertSound.GOAL ? volume : goalVolume, cooldown,
				sound == AlertSound.COOLDOWN ? volume : cooldownVolume, levelUp, sound == AlertSound.LEVEL_UP ? volume : levelUpVolume);
	}
}
