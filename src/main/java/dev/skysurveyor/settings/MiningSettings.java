package dev.skysurveyor.settings;

import dev.skysurveyor.mining.EntryCooldown;

// "mining" in config.json, names never rename. since 0.28.2-alpha.2, pityAlert since 0.28.3-alpha.2, effectAlert since 0.28.4-alpha.2,
// deployableAlert since 0.28.4-alpha.3, holdBoostAlert since 0.29.0-alpha.2, readyTitle since 0.29.0-alpha.11,
// swapDrillAlert + swapDrillCold since 0.30.0-alpha.4, goalAlert progression slice 4,
// cooldownAlert + cooldownSeconds + blockEarlyEntry + levelUpAlert since 0.32 (suggestions-032)
public record MiningSettings(Boolean readySound, Boolean pityAlert, Boolean effectAlert, Boolean deployableAlert, Boolean holdBoostAlert,
		Boolean readyTitle, Boolean swapDrillAlert, Integer swapDrillCold, Boolean goalAlert, Boolean cooldownAlert, Integer cooldownSeconds,
		Boolean blockEarlyEntry, Boolean levelUpAlert) {
	public static final int MIN_COLD = 1;
	public static final int MAX_COLD = 100;

	// on, the point of it (nick 12-05: defaults ok, 12-07: effect + deployable alert on, 12-08: hold + ready title on)
	public static final MiningSettings DEFAULTS = new MiningSettings(true, true, true, true, true, true, false, 50, true, true,
			EntryCooldown.DEFAULT_SECONDS, false, true);

	// as 0.30 to 0.31 built it
	public MiningSettings(Boolean readySound, Boolean pityAlert, Boolean effectAlert, Boolean deployableAlert, Boolean holdBoostAlert,
			Boolean readyTitle, Boolean swapDrillAlert, Integer swapDrillCold) {
		this(readySound, pityAlert, effectAlert, deployableAlert, holdBoostAlert, readyTitle, swapDrillAlert, swapDrillCold, null, null, null, null,
				null);
	}

	// as progression slice 4 built it
	public MiningSettings(Boolean readySound, Boolean pityAlert, Boolean effectAlert, Boolean deployableAlert, Boolean holdBoostAlert,
			Boolean readyTitle, Boolean swapDrillAlert, Integer swapDrillCold, Boolean goalAlert) {
		this(readySound, pityAlert, effectAlert, deployableAlert, holdBoostAlert, readyTitle, swapDrillAlert, swapDrillCold, goalAlert, null, null,
				null, null);
	}

	// as 0.32 slice 5 built it
	public MiningSettings(Boolean readySound, Boolean pityAlert, Boolean effectAlert, Boolean deployableAlert, Boolean holdBoostAlert,
			Boolean readyTitle, Boolean swapDrillAlert, Integer swapDrillCold, Boolean cooldownAlert, Integer cooldownSeconds, Boolean blockEarlyEntry) {
		this(readySound, pityAlert, effectAlert, deployableAlert, holdBoostAlert, readyTitle, swapDrillAlert, swapDrillCold, null, cooldownAlert,
				cooldownSeconds, blockEarlyEntry, null);
	}

	// missing = default
	public MiningSettings repaired() {
		return new MiningSettings(readySound == null ? DEFAULTS.readySound : readySound, pityAlert == null ? DEFAULTS.pityAlert : pityAlert,
				effectAlert == null ? DEFAULTS.effectAlert : effectAlert, deployableAlert == null ? DEFAULTS.deployableAlert : deployableAlert,
				holdBoostAlert == null ? DEFAULTS.holdBoostAlert : holdBoostAlert, readyTitle == null ? DEFAULTS.readyTitle : readyTitle,
				swapDrillAlert == null ? DEFAULTS.swapDrillAlert : swapDrillAlert,
				swapDrillCold == null || swapDrillCold < MIN_COLD || swapDrillCold > MAX_COLD ? DEFAULTS.swapDrillCold : swapDrillCold,
				goalAlert == null ? DEFAULTS.goalAlert : goalAlert, cooldownAlert == null ? DEFAULTS.cooldownAlert : cooldownAlert,
				cooldownSeconds == null || cooldownSeconds < EntryCooldown.MIN_SECONDS || cooldownSeconds > EntryCooldown.MAX_SECONDS
						? DEFAULTS.cooldownSeconds : cooldownSeconds,
				blockEarlyEntry == null ? DEFAULTS.blockEarlyEntry : blockEarlyEntry, levelUpAlert == null ? DEFAULTS.levelUpAlert : levelUpAlert);
	}

	// one switch since 0.30.0-alpha.11, readySound decides, readyTitle kept in step
	public boolean isReadyAlert() {
		return readySound;
	}

	public boolean isPityAlert() {
		return pityAlert;
	}

	public boolean isEffectAlert() {
		return effectAlert;
	}

	public boolean isDeployableAlert() {
		return deployableAlert;
	}

	public boolean isHoldBoostAlert() {
		return holdBoostAlert;
	}

	public MiningSettings withReadyAlert(boolean value) {
		return new MiningSettings(value, pityAlert, effectAlert, deployableAlert, holdBoostAlert, value, swapDrillAlert, swapDrillCold, goalAlert, cooldownAlert, cooldownSeconds, blockEarlyEntry, levelUpAlert);
	}

	public MiningSettings withPityAlert(boolean value) {
		return new MiningSettings(readySound, value, effectAlert, deployableAlert, holdBoostAlert, readyTitle, swapDrillAlert, swapDrillCold, goalAlert, cooldownAlert, cooldownSeconds, blockEarlyEntry, levelUpAlert);
	}

	public MiningSettings withEffectAlert(boolean value) {
		return new MiningSettings(readySound, pityAlert, value, deployableAlert, holdBoostAlert, readyTitle, swapDrillAlert, swapDrillCold, goalAlert, cooldownAlert, cooldownSeconds, blockEarlyEntry, levelUpAlert);
	}

	public MiningSettings withDeployableAlert(boolean value) {
		return new MiningSettings(readySound, pityAlert, effectAlert, value, holdBoostAlert, readyTitle, swapDrillAlert, swapDrillCold, goalAlert, cooldownAlert, cooldownSeconds, blockEarlyEntry, levelUpAlert);
	}

	public MiningSettings withHoldBoostAlert(boolean value) {
		return new MiningSettings(readySound, pityAlert, effectAlert, deployableAlert, value, readyTitle, swapDrillAlert, swapDrillCold, goalAlert, cooldownAlert, cooldownSeconds, blockEarlyEntry, levelUpAlert);
	}

	public boolean isSwapDrillAlert() {
		return swapDrillAlert;
	}

	public Integer swapDrillCold() {
		return swapDrillCold;
	}

	public MiningSettings withSwapDrillAlert(boolean value) {
		return new MiningSettings(readySound, pityAlert, effectAlert, deployableAlert, holdBoostAlert, readyTitle, value, swapDrillCold, goalAlert, cooldownAlert, cooldownSeconds, blockEarlyEntry, levelUpAlert);
	}

	public MiningSettings withSwapDrillCold(int value) {
		return new MiningSettings(readySound, pityAlert, effectAlert, deployableAlert, holdBoostAlert, readyTitle, swapDrillAlert, value, goalAlert, cooldownAlert, cooldownSeconds, blockEarlyEntry, levelUpAlert);
	}

	public boolean isGoalAlert() {
		return goalAlert;
	}

	public MiningSettings withGoalAlert(boolean value) {
		return new MiningSettings(readySound, pityAlert, effectAlert, deployableAlert, holdBoostAlert, readyTitle, swapDrillAlert, swapDrillCold, value,
				cooldownAlert, cooldownSeconds, blockEarlyEntry, levelUpAlert);
	}

	public boolean isCooldownAlert() {
		return cooldownAlert;
	}

	public Integer cooldownSeconds() {
		return cooldownSeconds;
	}

	public boolean isBlockEarlyEntry() {
		return blockEarlyEntry;
	}

	public MiningSettings withCooldownAlert(boolean value) {
		return new MiningSettings(readySound, pityAlert, effectAlert, deployableAlert, holdBoostAlert, readyTitle, swapDrillAlert, swapDrillCold, goalAlert, value,
				cooldownSeconds, blockEarlyEntry, levelUpAlert);
	}

	public MiningSettings withCooldownSeconds(int value) {
		return new MiningSettings(readySound, pityAlert, effectAlert, deployableAlert, holdBoostAlert, readyTitle, swapDrillAlert, swapDrillCold, goalAlert,
				cooldownAlert, value, blockEarlyEntry, levelUpAlert);
	}

	public MiningSettings withBlockEarlyEntry(boolean value) {
		return new MiningSettings(readySound, pityAlert, effectAlert, deployableAlert, holdBoostAlert, readyTitle, swapDrillAlert, swapDrillCold, goalAlert,
				cooldownAlert, cooldownSeconds, value, levelUpAlert);
	}

	public boolean isLevelUpAlert() {
		return levelUpAlert;
	}

	public MiningSettings withLevelUpAlert(boolean value) {
		return new MiningSettings(readySound, pityAlert, effectAlert, deployableAlert, holdBoostAlert, readyTitle, swapDrillAlert, swapDrillCold, goalAlert,
				cooldownAlert, cooldownSeconds, blockEarlyEntry, value);
	}
}
