package dev.skysurveyor.mining;

import java.util.Map;

// saved in the journal, new fields at the end
// millis = 1st main block to leaving, setupMillis = entering to that
// blocks = own, spread on top. all kinds till 0.26.0-alpha.16, main + pane since
// ticks, boostTicks = avg break time, null = none
// boostMillis, pausedMillis inside millis
// blockTicks = main block outside boost, null before 0.26.0-alpha.15
// boostBlocks inside blocks, null before 0.27.0-alpha.3
// cold = avg scoreboard cold at blocks (12.5, no minus), null = no cold line or before the progression tab
// coldRes = own blocks per tab list cold resistance (127 -> 812), null = not in the stats widget or before the rework
// effects = own blocks per consumable timer that ran (Consumable id), empty = none ran, null before 0.30.0-alpha.57
public record MiningStats(long millis, long setupMillis, int blocks, int spread, String block,
		Double ticks, Double boostTicks, long boostMillis, long pausedMillis, Double blockTicks, Integer boostBlocks, Double cold,
		Map<Integer, Integer> coldRes, Map<String, Integer> effects) {
	public MiningStats(long millis, long setupMillis, int blocks, int spread, String block, Double ticks, Double boostTicks, long boostMillis,
			long pausedMillis, Double blockTicks, Integer boostBlocks, Double cold, Map<Integer, Integer> coldRes) {
		this(millis, setupMillis, blocks, spread, block, ticks, boostTicks, boostMillis, pausedMillis, blockTicks, boostBlocks, cold, coldRes, null);
	}

	public MiningStats(long millis, long setupMillis, int blocks, int spread, String block, Double ticks, Double boostTicks, long boostMillis,
			long pausedMillis, Double blockTicks, Integer boostBlocks, Double cold) {
		this(millis, setupMillis, blocks, spread, block, ticks, boostTicks, boostMillis, pausedMillis, blockTicks, boostBlocks, cold, null);
	}

	public MiningStats(long millis, long setupMillis, int blocks, int spread, String block, Double ticks, Double boostTicks, long boostMillis,
			long pausedMillis) {
		this(millis, setupMillis, blocks, spread, block, ticks, boostTicks, boostMillis, pausedMillis, null, null, null);
	}

	public MiningStats(long millis, long setupMillis, int blocks, int spread, String block, Double ticks, Double boostTicks, long boostMillis,
			long pausedMillis, Double blockTicks) {
		this(millis, setupMillis, blocks, spread, block, ticks, boostTicks, boostMillis, pausedMillis, blockTicks, null, null);
	}

	public MiningStats(long millis, long setupMillis, int blocks, int spread, String block, Double ticks, Double boostTicks, long boostMillis,
			long pausedMillis, Double blockTicks, Integer boostBlocks) {
		this(millis, setupMillis, blocks, spread, block, ticks, boostTicks, boostMillis, pausedMillis, blockTicks, boostBlocks, null);
	}

	// gem only, no stone or snow
	public Double shownTicks() {
		return blockTicks != null ? blockTicks : ticks;
	}
}
