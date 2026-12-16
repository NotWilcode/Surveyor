package dev.skysurveyor.journal;

import java.util.Map;

import dev.skysurveyor.mining.TunnelMeter;
import dev.skysurveyor.money.ItemPrice;

// mining.jsonl line: sacks msg while mining outside shafts. epoch ms
// new fields at the end, bump VERSION if a meaning changes
// estimated = tail before a world change, from pristine msgs (research/09)
// prices = by skyblock id then, empty = none
// the rest since the last sacks msg outside a shaft, all null before the progression tab (progression-design.md s4.3):
// blocks = own gem blocks, spread = on top. 0 = none seen (pickobulus)
// cold = avg scoreboard cold at blocks (4.7, no minus), null = no blocks
// minedMillis = mining time by the spawn timers rule, boostMillis = of that w/ mining speed boost on
// ability = last pickaxe ability used outside a shaft, null = none yet
public record MiningEntry(int version, long sessionId, long at, Map<String, Long> items, boolean estimated,
		Map<String, ItemPrice> prices, Integer blocks, Integer spread, Double cold, Long minedMillis, Long boostMillis, String ability) {
	public static final int VERSION = 1;

	public MiningEntry(int version, long sessionId, long at, Map<String, Long> items, boolean estimated, Map<String, ItemPrice> prices) {
		this(version, sessionId, at, items, estimated, prices, null, null, null, null, null, null);
	}

	public MiningEntry withPrices(Map<String, ItemPrice> prices) {
		return new MiningEntry(version, sessionId, at, items, estimated, prices, blocks, spread, cold, minedMillis, boostMillis, ability);
	}

	public MiningEntry withTunnel(TunnelMeter.Counts counts) {
		return new MiningEntry(version, sessionId, at, items, estimated, prices, counts.blocks(), counts.spread(), counts.cold(), counts.minedMillis(),
				counts.boostMillis(), counts.ability());
	}
}
