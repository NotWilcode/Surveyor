package dev.skysurveyor.money;

import java.util.List;
import java.util.Map;

import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.journal.MiningEntry;
import dev.skysurveyor.settings.MoneySettings;
import dev.skysurveyor.settings.MoneySettings.OldShafts;

// one shafts coins from todays prices + its saved ones. LiveMoney + the report reader share it
// today null = no prices yet
public record Valuation(ShaftValue.Prices today, MoneySettings settings, ItemIds ids) {
	// null = no prices yet
	public ShaftValue value(JournalEntry entry) {
		ShaftValue.Prices prices = prices(entry.prices());
		return prices == null ? null : ShaftValue.of(entry, prices, settings, ids, TextPatterns.defaults());
	}

	// null = no prices yet
	public List<ShaftValue.Line> lines(MiningEntry entry) {
		ShaftValue.Prices prices = prices(entry.prices());
		return prices == null ? null : MiningValue.lines(entry, prices, settings, ids, TextPatterns.defaults());
	}

	// null = no prices yet
	public Double value(MiningEntry entry) {
		List<ShaftValue.Line> lines = lines(entry);
		return lines == null ? null : MiningValue.total(lines);
	}

	ShaftValue.Prices prices(Map<String, ItemPrice> saved) {
		boolean useSaved = usesSaved(saved, settings);
		if (today == null && !useSaved) return null;
		if (!useSaved) return today;
		return ShaftValue.layered(saved, today == null ? id -> null : today);
	}

	static boolean usesSaved(Map<String, ItemPrice> saved, MoneySettings settings) {
		return settings.oldShafts() == OldShafts.THAT_DAY && saved != null && !saved.isEmpty();
	}
}
