package dev.skysurveyor.calc;

import java.util.ArrayList;
import java.util.List;

import dev.skysurveyor.detection.Shaft.ColdStep;
import dev.skysurveyor.detection.Shaft.ExitReason;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.util.Stats;

// fit to the real cold pace, so buffs + potions count w/o reading stats
public final class FreezeClock {
	// display choice, follows a buff ending in ~2 min
	static final int WINDOW = 20;
	// w/o a journal prior, display choice
	static final int MIN_STEPS = 5;
	// journal pace weighs as this many, display choice
	static final double PRIOR_WEIGHT = 5;
	// faster = mob hit, not cold (rec 5: +3 in 4 s)
	static final double TOO_FAST = 0.6;
	static final double TOO_SLOW = 1.6;
	// else mod started mid shaft, 150 s steps unknown
	static final long START_MILLIS = 40_000;
	// display choice
	static final int PRIOR_FREEZES = 10;
	// left alive under this = too early to tell (30 cold: 12 s off, 55: 7 s). display choice
	public static final int MIN_EXIT_COLD = 50;

	private FreezeClock() {
	}

	// ms since entry, null = cant tell yet. prior = journal exposure per cold, null = none
	public static Long freezeAt(List<ColdStep> steps, Double prior) {
		if (steps.isEmpty()) return prior == null ? null : at(0, 0, prior);
		ColdStep first = steps.getFirst();
		if (first.millis() > START_MILLIS || level(first) > 1) return null;
		Double perCold = perCold(steps, prior);
		if (perCold == null) return null;
		ColdStep last = steps.getLast();
		return at(last.millis(), level(last), perCold);
	}

	private static long at(long millis, int level, double perCold) {
		if (level >= ColdModel.FREEZE_COLD) return millis;
		double exposure = ColdModel.exposure(millis / 1000.0) + (ColdModel.FREEZE_COLD - level) * perCold;
		return Math.round(ColdModel.seconds(exposure) * 1000);
	}

	// null = too few changes
	static Double perCold(List<ColdStep> steps, Double prior) {
		Fit fit = fit(steps, prior);
		return fit == null ? null : fit.perCold();
	}

	// the pace + what went in, for the math screen. kept of gaps, mean = of the kept ones, prior null = none
	public record Fit(double perCold, int kept, int gaps, double mean, Double prior) {
	}

	// null = too few changes
	public static Fit fit(List<ColdStep> steps, Double prior) {
		List<Double> gaps = new ArrayList<>();
		// 1st value = when the scoreboard showed up
		for (int i = Math.max(2, steps.size() - WINDOW); i < steps.size(); i++) {
			ColdStep from = steps.get(i - 1);
			ColdStep to = steps.get(i);
			// campfires + mob hits jump, only +1s count
			if (level(to) != level(from) + 1) continue;
			gaps.add(ColdModel.exposure(to.millis() / 1000.0) - ColdModel.exposure(from.millis() / 1000.0));
		}
		double sum = 0;
		int count = 0;
		if (!gaps.isEmpty()) {
			double median = Stats.median(gaps);
			for (double gap : gaps) {
				if (gap < TOO_FAST * median || gap > TOO_SLOW * median) continue;
				sum += gap;
				count++;
			}
		}
		double mean = count == 0 ? 0 : sum / count;
		if (prior != null) return new Fit((sum + PRIOR_WEIGHT * prior) / (count + PRIOR_WEIGHT), count, gaps.size(), mean, prior);
		return count < MIN_STEPS ? null : new Fit(sum / count, count, gaps.size(), mean, null);
	}

	// calculators freeze (typed or tracked), so it matches the verdicts. journal deaths till it has one
	public static Double guidePrior(YourNumbers numbers, Double journal) {
		YourNumbers.Num freeze = numbers == null ? null : numbers.num(NumberId.FREEZE);
		if (freeze == null || freeze.source() == YourNumbers.Source.START) return journal;
		return ColdModel.perColdAt(freeze.value());
	}

	// null = none
	public static Double prior(List<JournalEntry> entries) {
		Prior prior = prior(entries, PRIOR_FREEZES);
		return prior == null ? null : prior.perCold();
	}

	// froze = died of cold, left = alive at MIN_EXIT_COLD or colder
	public record Prior(double perCold, int froze, int left) {
		public int shafts() {
			return froze + left;
		}

		// "3 you froze in, 2 you left at 50❄ or more"
		public String mix() {
			String frozen = froze + " you froze in";
			String alive = left + " you left at " + MIN_EXIT_COLD + "❄ or more";
			return left == 0 ? frozen : froze == 0 ? alive : frozen + ", " + alive;
		}
	}

	// newest first. campfire under 50 cold wastes some, those shafts say nothing
	public static Prior prior(List<JournalEntry> entries, int max) {
		List<Double> found = new ArrayList<>();
		int froze = 0;
		for (int i = entries.size() - 1; i >= 0 && found.size() < max; i--) {
			JournalEntry entry = entries.get(i);
			Integer campfires = fullCampfires(entry);
			if (campfires == null) continue;
			Double cold = built(entry, campfires);
			if (cold == null) continue;
			if (entry.exitReason() == ExitReason.DEATH) froze++;
			found.add(ColdModel.exposure(entry.durationMillis() / 1000.0) / cold);
		}
		return found.isEmpty() ? null : new Prior(Stats.median(found), froze, found.size() - froze);
	}

	// cold built by the exit, null = says nothing
	// left alive counts too, nick 12-03 (your-numbers-design.md 4.3): cut at 8 + 10 min his 20 recorded
	// deaths miss by 7 + 4 s
	private static Double built(JournalEntry entry, int campfires) {
		double warmed = ColdModel.CAMPFIRE_COLD * campfires;
		ExitReason exit = entry.exitReason();
		if (exit == ExitReason.DEATH) return ColdModel.FREEZE_COLD + warmed;
		if ((exit != ExitReason.BYE && exit != ExitReason.WARP) || entry.coldAtExit() == null) return null;
		// as the scoreboard showed it, +0.5 fit his deaths worse
		double cold = Math.abs(entry.coldAtExit()) + warmed;
		return cold < MIN_EXIT_COLD ? null : cold;
	}

	// null = used too early or w/o a cold line
	private static Integer fullCampfires(JournalEntry entry) {
		List<Integer> colds = entry.campfireColds();
		// before 0.22.0 only placed is known
		if (colds == null) return entry.campfiresAt().isEmpty() ? 0 : null;
		for (Integer cold : colds) {
			if (cold == null || Math.abs(cold) < ColdModel.CAMPFIRE_COLD) return null;
		}
		return colds.size();
	}

	private static int level(ColdStep step) {
		return Math.abs(step.cold());
	}

}
