package dev.skysurveyor.skills;

import java.util.ArrayList;
import java.util.List;

// the next round levels, f.e. 90 + 100 from 83 (design 0.32 s2)
public final class XpRoad {
	// millis null = no xp/h yet
	public record Step(int level, long xp, Long millis) {
	}

	private XpRoad() {
	}

	public static List<Step> of(SkillLevels.Level now, Double perHour, int count) {
		List<Step> steps = new ArrayList<>();
		if (now == null) return steps;
		long total = SkillLevels.total(now.level()) + now.done();
		int level = now.level();
		for (int i = 0; i < count; i++) {
			level = SkillLevels.nextRound(level);
			if (level > SkillLevels.MAX_LEVEL) break;
			long xp = SkillLevels.total(level) - total;
			Long millis = perHour == null || perHour <= 0 ? null : Math.round(xp / perHour * 3_600_000);
			steps.add(new Step(level, xp, millis));
		}
		return steps;
	}
}
