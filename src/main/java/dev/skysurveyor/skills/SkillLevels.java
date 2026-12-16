package dev.skysurveyor.skills;

import java.util.ArrayList;
import java.util.List;

import dev.skysurveyor.util.Resources;

// total xp <-> level. 1 to 60 from skill_levels.txt (NEU-REPO), past 60 SkyHanni's overflow rule
public final class SkillLevels {
	public static final int CAP = 60;
	// SkyHanni SkillUtil.calculateSkillLevel: 61 costs 7M + slope, each next one + slope,
	// slope starts 600k and doubles after every level thats a multiple of 10
	private static final long OVERFLOW_START = 7_000_000;
	private static final long OVERFLOW_SLOPE = 600_000;
	// slope doubles every 10, longs run out way before this lol
	public static final int MAX_LEVEL = 300;

	private static long[] costs;

	// done = xp into this level, need = xp from this level to the next
	public record Level(int level, long done, long need) {
		public long left() {
			return Math.max(0, need - done);
		}
	}

	private SkillLevels() {
	}

	static long[] parse(List<String> lines) {
		List<Long> out = new ArrayList<>();
		for (String line : lines) {
			line = line.strip();
			if (line.isEmpty() || line.startsWith("#")) continue;
			out.add(Long.parseLong(line));
		}
		return out.stream().mapToLong(Long::longValue).toArray();
	}

	private static synchronized long[] costs() {
		if (costs == null) {
			List<String> lines = Resources.lines("/skysurveyor/skill_levels.txt");
			if (lines == null) throw new IllegalStateException("skysurveyor/skill_levels.txt missing");
			long[] read = parse(lines);
			if (read.length != CAP) throw new IllegalStateException("skysurveyor/skill_levels.txt needs " + CAP + " levels, has " + read.length);
			costs = read;
		}
		return costs;
	}

	// xp from level to level + 1
	public static long cost(int level) {
		long[] c = costs();
		if (level < 0) return c[0];
		if (level < CAP) return c[level];
		long need = OVERFLOW_START + OVERFLOW_SLOPE;
		long slope = OVERFLOW_SLOPE;
		for (int at = CAP + 1; at <= level; at++) {
			need += slope;
			if (at % 10 == 0) slope *= 2;
		}
		return need;
	}

	// total xp at the start of a level
	public static long total(int level) {
		long total = 0;
		for (int at = 0; at < Math.min(level, MAX_LEVEL); at++) total += cost(at);
		return total;
	}

	public static Level of(long total) {
		long base = 0;
		int level = 0;
		long need = cost(0);
		// exactly on a level = that level, skyhanni waits for 1 more xp
		while (level < MAX_LEVEL && total >= base + need) {
			base += need;
			level++;
			need = cost(level);
		}
		return new Level(level, Math.max(0, total - base), need);
	}

	// not maxed bar shows done/need in the level, every cost up to 60 is different. null = none fits
	public static Integer levelForNeed(long need) {
		long[] c = costs();
		for (int level = 0; level < CAP; level++) {
			if (c[level] == need) return level;
		}
		return null;
	}

	// next multiple of 10 above level
	public static int nextRound(int level) {
		return (level / 10 + 1) * 10;
	}
}
