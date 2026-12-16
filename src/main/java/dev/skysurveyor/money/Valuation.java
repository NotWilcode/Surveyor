package dev.skysurveyor.money;

import java.util.List;
import java.util.Map;

import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.journal.MiningEntry;
import dev.skysurveyor.settings.MoneySettings;
import dev.skysurveyor.settings.MoneySettings.OldShafts;
import dev.skysurveyor.settings.MoneySettings.SellPrice;

// one shafts coins from todays prices + its saved ones. LiveMoney + the report reader share it
// today null = no prices yet
public record Valuation(ShaftValue.Prices today, MoneySettings settings, ItemIds ids) implements Valuer {
	// null = no prices yet
	@Override
	public ShaftValue value(JournalEntry entry) {
		ShaftValue.Prices prices = prices(entry.prices());
		return prices == null ? null : ShaftValue.of(entry, prices, settings, ids, TextPatterns.defaults());
	}

	// null = no prices yet
	@Override
	public List<ShaftValue.Line> lines(MiningEntry entry) {
		ShaftValue.Prices prices = prices(entry.prices());
		return prices == null ? null : MiningValue.lines(entry, prices, settings, ids, TextPatterns.defaults());
	}

	// null = no prices yet
	public Double value(MiningEntry entry) {
		List<ShaftValue.Line> lines = lines(entry);
		return lines == null ? null : MiningValue.total(lines);
	}

	@Override
	public Valuation untaxed() {
		MoneySettings untaxed = untaxedSettings(settings);
		return untaxed == null ? null : new Valuation(today, untaxed, ids);
	}

	@Override
	public boolean ironman() {
		return settings.isIronman();
	}

	// null = no tax line. w/o tax bazaar can beat npc, no honest tax line then
	static MoneySettings untaxedSettings(MoneySettings settings) {
		boolean best = settings.sellPrice() == SellPrice.BEST || settings.rules().picks(ItemRules.Sell.BEST);
		return settings.isIronman() || settings.bazaarTax() == 0 || best ? null : settings.withBazaarTax(0);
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
