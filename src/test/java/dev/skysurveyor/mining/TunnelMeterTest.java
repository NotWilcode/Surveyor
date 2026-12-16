package dev.skysurveyor.mining;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.detection.ShaftEvent.AbilityExpired;
import dev.skysurveyor.detection.ShaftEvent.ColdChanged;
import dev.skysurveyor.detection.ShaftEvent.PickaxeAbility;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

// hand made times (progression-design.md s4.3)
class TunnelMeterTest {
	// the spawn timers 40 s
	private final TunnelMeter meter = new TunnelMeter(40_000);

	@Test
	void nothingMinedIsEmpty() {
		TunnelMeter.Counts counts = meter.take();
		assertEquals(0, counts.blocks());
		assertNull(counts.cold());
		assertEquals(0, counts.minedMillis());
		assertNull(counts.ability());
	}

	@Test
	void coldIsTheMeanAtTheBlocks() {
		// no line yet = 0
		meter.onBreak(0);
		meter.onEvent(new ColdChanged(-4), 1_000);
		meter.onBreak(2);
		meter.onBreak(0);
		meter.onEvent(new ColdChanged(-10), 2_000);
		meter.onBreak(1);
		TunnelMeter.Counts counts = meter.take();
		assertEquals(4, counts.blocks());
		assertEquals(3, counts.spread());
		assertEquals((0 + 4 + 4 + 10) / 4.0, counts.cold());
		// the cold stays for the next line, the sums dont
		meter.onBreak(0);
		counts = meter.take();
		assertEquals(1, counts.blocks());
		assertEquals(0, counts.spread());
		assertEquals(10.0, counts.cold());
	}

	@Test
	void gapsAreCappedLikeTheSpawnTimer() {
		meter.onMined(0);
		meter.onMined(10_000);
		// 2 min away
		meter.onMined(130_000);
		meter.onMined(135_000);
		assertEquals(10_000 + 40_000 + 5_000, meter.take().minedMillis());
	}

	@Test
	void boostTimeIsInsideTheMiningTime() {
		meter.onMined(0);
		meter.onMined(10_000);
		meter.onEvent(new PickaxeAbility(MiningMeter.BOOST), 12_000);
		meter.onMined(12_000);
		meter.onMined(20_000);
		meter.onMined(30_000);
		meter.onEvent(new AbilityExpired(MiningMeter.BOOST), 32_000);
		meter.onMined(40_000);
		meter.onMined(50_000);
		TunnelMeter.Counts counts = meter.take();
		assertEquals(50_000, counts.minedMillis());
		// 12 s to 32 s
		assertEquals(20_000, counts.boostMillis());
	}

	@Test
	void boostInACappedGapIsCappedToo() {
		meter.onMined(0);
		meter.onEvent(new PickaxeAbility(MiningMeter.BOOST), 0);
		// never expired in chat, back 2 min later
		meter.onMined(120_000);
		TunnelMeter.Counts counts = meter.take();
		assertEquals(40_000, counts.minedMillis());
		assertEquals(40_000, counts.boostMillis());
	}

	@Test
	void anotherAbilityIsNoBoost() {
		meter.onMined(0);
		meter.onEvent(new PickaxeAbility("Pickobulus"), 1_000);
		meter.onAbility("Pickobulus");
		meter.onMined(1_000);
		meter.onMined(20_000);
		TunnelMeter.Counts counts = meter.take();
		assertEquals(20_000, counts.minedMillis());
		assertEquals(0, counts.boostMillis());
		assertEquals("Pickobulus", counts.ability());
		// kept for the next line
		assertEquals("Pickobulus", meter.take().ability());
	}

	@Test
	void aWarpEndsTheBoostAndDropsTheSums() {
		meter.onEvent(new ColdChanged(-6), 0);
		meter.onMined(0);
		meter.onEvent(new PickaxeAbility(MiningMeter.BOOST), 0);
		meter.onMined(5_000);
		meter.onBreak(0);
		meter.onWorldChange();
		meter.onMined(60_000);
		meter.onMined(70_000);
		meter.onBreak(0);
		TunnelMeter.Counts counts = meter.take();
		assertEquals(1, counts.blocks());
		// cold line gone w/ the world
		assertEquals(0.0, counts.cold());
		assertEquals(10_000, counts.minedMillis());
		assertEquals(0, counts.boostMillis());
	}

	@Test
	void miningBeforeAShaftIsNoGapAfterIt() {
		meter.onMined(0);
		meter.onMined(10_000);
		meter.onShaftLeft();
		meter.onMined(30_000);
		meter.onMined(35_000);
		assertEquals(15_000, meter.take().minedMillis());
	}

	@Test
	void boostThatStartedInAShaftCountsOutsideFromTheFirstHit() {
		meter.onEvent(new PickaxeAbility(MiningMeter.BOOST), 0);
		meter.onShaftLeft();
		meter.onMined(5_000);
		meter.onMined(15_000);
		meter.onEvent(new AbilityExpired(MiningMeter.BOOST), 20_000);
		meter.onMined(25_000);
		TunnelMeter.Counts counts = meter.take();
		assertEquals(20_000, counts.minedMillis());
		assertEquals(15_000, counts.boostMillis());
	}
}
