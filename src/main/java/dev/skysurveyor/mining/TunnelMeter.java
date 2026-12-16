package dev.skysurveyor.mining;

import dev.skysurveyor.detection.ShaftEvent;
import dev.skysurveyor.detection.ShaftEvent.AbilityExpired;
import dev.skysurveyor.detection.ShaftEvent.ColdChanged;
import dev.skysurveyor.detection.ShaftEvent.PickaxeAbility;

// gem blocks outside shafts between two sacks msgs, for mining.jsonl (progression-design.md s4.3)
// measured only, no speed or fortune in here. the caller says whats in scope
public final class TunnelMeter {
	// blocks = own gem blocks, spread on top. cold = avg at the own ones, null = no blocks
	// minedMillis = spawn timers rule, boostMillis inside it. ability = last used outside a shaft, null = none yet
	public record Counts(int blocks, int spread, Double cold, long minedMillis, long boostMillis, String ability) {
	}

	// longest gap that still counts, the spawn timers (Journal.PAUSE_MILLIS)
	private final long gapMillis;
	private int blocks;
	private int spread;
	private long coldSum;
	private long minedMillis;
	private long boostMillis;
	// tunnels hide the cold line at 0 (274 of 274 times it came back at 0 or 1), so none = 0
	private int cold;
	private String ability;
	// -1 = not mining yet
	private long lastMined = -1;
	private long boostSince = -1;
	// boost that ended since lastMined
	private long boostedSince;

	public TunnelMeter(long gapMillis) {
		this.gapMillis = gapMillis;
	}

	// no expired msg after a warp (MiningMeter)
	public void onWorldChange() {
		clear();
		cold = 0;
		lastMined = -1;
		boostSince = -1;
		boostedSince = 0;
	}

	// mining b4 a shaft isnt a gap after it
	public void onShaftLeft() {
		lastMined = -1;
		boostedSince = 0;
	}

	// every event, in a shaft too: cold + boost are the same player
	public void onEvent(ShaftEvent event, long now) {
		switch (event) {
			// scoreboard says -4
			case ColdChanged changed -> cold = Math.abs(changed.cold());
			case PickaxeAbility used when MiningMeter.BOOST.equals(used.ability()) -> {
				endBoost(now);
				boostSince = now;
			}
			case AbilityExpired expired when MiningMeter.BOOST.equals(expired.ability()) -> {
				endBoost(now);
				boostSince = -1;
			}
			default -> {
			}
		}
	}

	private void endBoost(long now) {
		if (boostSince >= 0 && lastMined >= 0) boostedSince += Math.max(0, now - Math.max(boostSince, lastMined));
	}

	// in scope only
	public void onAbility(String used) {
		ability = used;
	}

	// block hit or ability in scope. gap since the last one counts, capped like the spawn timer
	public void onMined(long now) {
		if (lastMined >= 0 && now > lastMined) {
			long gap = now - lastMined;
			long boosted = boostedSince + (boostSince >= 0 ? now - Math.max(boostSince, lastMined) : 0);
			long counted = Math.min(gap, gapMillis);
			minedMillis += counted;
			boostMillis += Math.max(0, Math.min(boosted, counted));
		}
		lastMined = now;
		boostedSince = 0;
	}

	// a gem block in scope
	public void onBreak(int spreadBlocks) {
		blocks++;
		spread += Math.max(0, spreadBlocks);
		coldSum += cold;
	}

	// whats in since the last take, then from 0
	public Counts take() {
		Counts counts = new Counts(blocks, spread, blocks == 0 ? null : (double) coldSum / blocks, minedMillis, boostMillis, ability);
		clear();
		return counts;
	}

	private void clear() {
		blocks = 0;
		spread = 0;
		coldSum = 0;
		minedMillis = 0;
		boostMillis = 0;
	}
}
