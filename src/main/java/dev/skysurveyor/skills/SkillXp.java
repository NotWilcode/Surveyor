package dev.skysurveyor.skills;

import java.util.Locale;
import java.util.regex.Matcher;

import dev.skysurveyor.detection.TextPatterns;

// mining xp from the action bar (design 0.32 s2). gained = total going up, the bar repeats while its up. client thread
public final class SkillXp {
	// one bar to the next, more = other profile or a gap, start over. display choice
	static final long MAX_JUMP = 5_000_000;

	// total = maxed, the bars number + level 60, done + need = not maxed (in the level), percent = only %
	public record Reading(double plus, Long total, Long done, Long need, Double percent) {
	}

	// levelUp = the level just reached, null = none
	public record Gain(long xp, Integer levelUp) {
		static final Gain NONE = new Gain(0, null);
	}

	// same, for the 1st bar after a world change: a profile switch is one. 727 at most in nicks logs. display choice
	static final long MAX_WARP_JUMP = 10_000;

	private final TextPatterns patterns;
	// exact total, null = not known yet
	private volatile Long total;
	// not maxed w/ a need no level fits, level unknown
	private Long done;
	private Long need;
	// level seen live this run, so a level up isnt from the saved total
	private Integer liveLevel;
	private String lastBar;
	private boolean warped;

	public SkillXp(TextPatterns patterns) {
		this.patterns = patterns;
	}

	// null = no mining part
	public static Reading parse(TextPatterns patterns, String legacy) {
		Matcher m = patterns.match("skill.mining", TextPatterns.clean(legacy));
		if (m == null) return null;
		double plus = Double.parseDouble(m.group("plus").replace(",", ""));
		if (m.group("percent") != null) return new Reading(plus, null, null, null, Double.parseDouble(m.group("percent")));
		Long done = amount(m.group("done"));
		Long need = amount(m.group("need"));
		if (done == null || need == null) return null;
		// /0 = maxed, done starts at level 60: skills menu 608,223,940, bar 496,551,515 (log 11-27)
		return need == 0 ? new Reading(plus, SkillLevels.total(SkillLevels.CAP) + done, null, null, null) : new Reading(plus, null, done, need, null);
	}

	// 1,234 or 2.5k / 3M. null = cant read
	static Long amount(String text) {
		String t = text.replace(",", "").toLowerCase(Locale.ROOT);
		double unit = 1;
		if (t.endsWith("k")) unit = 1e3;
		else if (t.endsWith("m")) unit = 1e6;
		if (unit > 1) t = t.substring(0, t.length() - 1);
		try {
			return Math.round(Double.parseDouble(t) * unit);
		} catch (NumberFormatException e) {
			return null;
		}
	}

	public Gain onActionBar(String legacy) {
		if (legacy.equals(lastBar)) return Gain.NONE;
		lastBar = legacy;
		Reading reading = parse(patterns, legacy);
		return reading == null ? Gain.NONE : onReading(reading);
	}

	public Gain onReading(Reading r) {
		if (r.percent() != null) return Gain.NONE;
		long most = warped ? MAX_WARP_JUMP : MAX_JUMP;
		warped = false;
		Long now = r.total();
		if (now == null) {
			Integer level = SkillLevels.levelForNeed(r.need());
			if (level != null) {
				now = SkillLevels.total(level) + r.done();
			} else {
				return byDone(r.done(), r.need(), most);
			}
		}
		done = null;
		need = null;
		Long before = total;
		total = now;
		int level = SkillLevels.of(now).level();
		Integer was = liveLevel;
		liveLevel = level;
		if (before == null) return Gain.NONE;
		long xp = now - before;
		if (xp <= 0 || xp > most) return Gain.NONE;
		return new Gain(xp, was != null && level > was ? level : null);
	}

	// level unknown, so wrap by the old need
	private Gain byDone(long nowDone, long nowNeed, long most) {
		total = null;
		liveLevel = null;
		Long beforeDone = done;
		Long beforeNeed = need;
		done = nowDone;
		need = nowNeed;
		if (beforeDone == null) return Gain.NONE;
		long xp = nowNeed == beforeNeed && nowDone >= beforeDone ? nowDone - beforeDone : beforeNeed - beforeDone + nowDone;
		return xp <= 0 || xp > most ? Gain.NONE : new Gain(xp, null);
	}

	// null = not seen this run
	public Long total() {
		return total;
	}

	// null = unknown
	public SkillLevels.Level level() {
		Long t = total();
		return t == null ? null : SkillLevels.of(t);
	}

	// world change
	public void reset() {
		lastBar = null;
		warped = true;
	}
}
