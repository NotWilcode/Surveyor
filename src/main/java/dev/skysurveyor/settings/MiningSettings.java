package dev.skysurveyor.settings;

// "mining" in config.json, names never rename. since 0.28.2-alpha.2, pityAlert since 0.28.3-alpha.2, effectAlert since 0.28.4-alpha.2,
// deployableAlert since 0.28.4-alpha.3, holdBoostAlert since 0.29.0-alpha.2, readyTitle since 0.29.0-alpha.11,
// swapDrillAlert + swapDrillCold since 0.30.0-alpha.4
public record MiningSettings(Boolean readySound, Boolean pityAlert, Boolean effectAlert, Boolean deployableAlert, Boolean holdBoostAlert,
		Boolean readyTitle, Boolean swapDrillAlert, Integer swapDrillCold) {
	public static final int MIN_COLD = 1;
	public static final int MAX_COLD = 100;

	// on, the point of it (nick 12-05: defaults ok, 12-07: effect + deployable alert on, 12-08: hold + ready title on)
	public static final MiningSettings DEFAULTS = new MiningSettings(true, true, true, true, true, true, false, 50);

	// missing = default
	public MiningSettings repaired() {
		return new MiningSettings(readySound == null ? DEFAULTS.readySound : readySound, pityAlert == null ? DEFAULTS.pityAlert : pityAlert,
				effectAlert == null ? DEFAULTS.effectAlert : effectAlert, deployableAlert == null ? DEFAULTS.deployableAlert : deployableAlert,
				holdBoostAlert == null ? DEFAULTS.holdBoostAlert : holdBoostAlert, readyTitle == null ? DEFAULTS.readyTitle : readyTitle,
				swapDrillAlert == null ? DEFAULTS.swapDrillAlert : swapDrillAlert,
				swapDrillCold == null || swapDrillCold < MIN_COLD || swapDrillCold > MAX_COLD ? DEFAULTS.swapDrillCold : swapDrillCold);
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
		return new MiningSettings(value, pityAlert, effectAlert, deployableAlert, holdBoostAlert, value, swapDrillAlert, swapDrillCold);
	}

	public MiningSettings withPityAlert(boolean value) {
		return new MiningSettings(readySound, value, effectAlert, deployableAlert, holdBoostAlert, readyTitle, swapDrillAlert, swapDrillCold);
	}

	public MiningSettings withEffectAlert(boolean value) {
		return new MiningSettings(readySound, pityAlert, value, deployableAlert, holdBoostAlert, readyTitle, swapDrillAlert, swapDrillCold);
	}

	public MiningSettings withDeployableAlert(boolean value) {
		return new MiningSettings(readySound, pityAlert, effectAlert, value, holdBoostAlert, readyTitle, swapDrillAlert, swapDrillCold);
	}

	public MiningSettings withHoldBoostAlert(boolean value) {
		return new MiningSettings(readySound, pityAlert, effectAlert, deployableAlert, value, readyTitle, swapDrillAlert, swapDrillCold);
	}

	public boolean isSwapDrillAlert() {
		return swapDrillAlert;
	}

	public Integer swapDrillCold() {
		return swapDrillCold;
	}

	public MiningSettings withSwapDrillAlert(boolean value) {
		return new MiningSettings(readySound, pityAlert, effectAlert, deployableAlert, holdBoostAlert, readyTitle, value, swapDrillCold);
	}

	public MiningSettings withSwapDrillCold(int value) {
		return new MiningSettings(readySound, pityAlert, effectAlert, deployableAlert, holdBoostAlert, readyTitle, swapDrillAlert, value);
	}
}
