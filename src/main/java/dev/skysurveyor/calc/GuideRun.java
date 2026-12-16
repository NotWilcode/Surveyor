package dev.skysurveyor.calc;

import java.util.List;
import java.util.Map;
import java.util.function.Function;

import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.journal.BreakEntry;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.journal.JournalStats;
import dev.skysurveyor.journal.MiningEntry;
import dev.skysurveyor.journal.StatsRange;
import dev.skysurveyor.money.PriceRules;
import dev.skysurveyor.money.ShaftValue;
import dev.skysurveyor.settings.CalculatorSettings.KeyLoot;

// one calculator build w/o the game: LiveGuide's worker and the report reader run this
public final class GuideRun {
	// item id, rec 2026-11-22_14-07-41 (held item)
	static final String GLOSSY = "GLOSSY_GEMSTONE";

	private GuideRun() {
	}

	// all a build reads besides the journal + prices. fiesta null = unknown
	public record Setup(Map<String, Double> typed, KeyLoot keyLoot, StatsRange range, int minedShafts, String spawnGem, Fiesta.State fiesta,
			long millis, long patchStart) {
	}

	// learned = before key loot, numbers after. guide null = no prices. tunnel = for the progression tab
	public record Result(Learner.Input input, YourNumbers learned, YourNumbers numbers, ShaftModel.Guide guide, TunnelNumbers tunnel) {
	}

	// rules null = no prices yet
	public static Result run(List<JournalEntry> entries, List<MiningEntry> mining, List<BreakEntry> breaks, Setup setup,
			Function<JournalEntry, ShaftValue> values, Function<MiningEntry, Double> outside, PriceRules rules) {
		List<JournalStats.SessionSummary> sessions = JournalStats.sessions(entries, mining, breaks);
		Learner.Input input = new Learner.Input(setup.range().sessions(sessions, setup.millis()), values, outside, setup.typed(), setup.patchStart(),
				TextPatterns.defaults(), setup.fiesta(), rules == null ? null : rules.sell(ShaftValue.Part.GLOSSY, GLOSSY), entries, setup.minedShafts(), setup.spawnGem());
		YourNumbers learned = Learner.learn(input, GameData.defaults());
		YourNumbers numbers = rules == null ? learned : LiveGuide.withKeyLoot(learned, rules, setup.keyLoot());
		return new Result(input, learned, numbers, LiveGuide.run(numbers, rules), TunnelNumbers.of(input, GameData.defaults()));
	}
}
