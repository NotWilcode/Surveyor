package dev.skysurveyor.settings;

import dev.skysurveyor.skills.SkillLevels;

// "skills" in config.json since 0.32 (suggestions-032), names never rename. not a setting, the mod writes it
// miningXp = written up to 0.30.0-beta.2: the bars number, so past 60 its level 60 short. stays in the file
// miningTotal = last total xp, level 1 to 60 included, null = never seen
public record SkillSettings(Long miningXp, Long miningTotal) {
	public static final SkillSettings DEFAULTS = new SkillSettings(null, null);

	public SkillSettings repaired() {
		return miningTotal == null || miningTotal >= 0 ? this : withMiningTotal(null);
	}

	// null = never seen. old value: at level 60s total or more it can only be a maxed bar, under it cant tell
	public Long total() {
		if (miningTotal != null) return miningTotal;
		long capped = SkillLevels.total(SkillLevels.CAP);
		return miningXp != null && miningXp >= capped ? (Long) (miningXp + capped) : null;
	}

	public SkillSettings withMiningTotal(Long value) {
		return new SkillSettings(miningXp, value);
	}
}
