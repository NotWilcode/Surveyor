package dev.skysurveyor.money;

import java.util.List;

import dev.skysurveyor.data.CorpseLootTable;
import dev.skysurveyor.detection.CorpseLoot;
import dev.skysurveyor.detection.ItemCount;
import dev.skysurveyor.money.ShaftValue.Line;
import dev.skysurveyor.money.ShaftValue.Part;

// rare corpse rows at their avg in coins / h (design 0.32 s4)
// dropped = coins of the rare rows a corpse gave, avg = what its type gives on avg. totals keep dropped
public record RareDrops(double dropped, double avg) {
	public static final RareDrops NONE = new RareDrops(0, 0);

	// what coins / h adds to the real coins
	public double shift() {
		return avg - dropped;
	}

	public RareDrops plus(RareDrops other) {
		return other == null ? this : new RareDrops(dropped + other.dropped, avg + other.avg);
	}

	// null = no table for the type. items = the corpses lines, same order as its items
	// today = todays prices, so per-item picks + not counted apply
	static RareDrops of(CorpseLoot corpse, List<Line> items, PriceRules today, ItemIds ids) {
		CorpseLootTable.Table table = CorpseLootTable.defaults().of(corpse.type());
		if (table == null) return null;
		double dropped = 0;
		for (int i = 0; i < corpse.items().size(); i++) {
			ItemCount item = corpse.items().get(i);
			Line line = items.get(i);
			String id = ids.id(item.item());
			if (id != null && line.coins() != null && table.rareDrop(id, item.count())) dropped += line.coins();
		}
		return new RareDrops(dropped, avg(table, today, corpse.bonusDrop()));
	}

	// avg rolls + the bonus roll this corpse got. no weight or no price = 0
	static double avg(CorpseLootTable.Table table, PriceRules today, boolean bonus) {
		double perRoll = 0;
		int total = table.totalWeight();
		for (CorpseLootTable.Row row : table.rareRows()) {
			if (row.weight() <= 0) continue;
			Double each = today.each(Part.CORPSES, row.name());
			if (each == null) each = today.sell(Part.CORPSES, row.id());
			if (each != null) perRoll += (double) row.weight() / total * row.amount() * each;
		}
		return perRoll * (table.averageRolls() + (bonus ? 1 : 0));
	}
}
