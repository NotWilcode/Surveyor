package dev.skysurveyor.money;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.detection.CorpseLoot;
import dev.skysurveyor.detection.ItemCount;
import dev.skysurveyor.journal.EntryBuilder;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.journal.JournalStats;
import dev.skysurveyor.journal.JournalStats.SessionSummary;
import dev.skysurveyor.settings.MoneySettings;
import dev.skysurveyor.settings.MoneySettings.RareDrops;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

// rare corpse drops at their avg in coins / h (design 0.32 s4)
class RareDropsTest {
	private static final ItemIds IDS = ItemIds.bundled(Map.of());
	// made up round prices
	private static final Map<String, ItemPrice> PRICES = Map.of("SKELETON_KEY", new ItemPrice(null, null, 40_000_000.0), "TUNGSTEN_KEY",
			new ItemPrice(3_000_000.0, 3_300_000.0, null), "SUSPICIOUS_SCRAP", new ItemPrice(80_000.0, 90_000.0, null), "DEAD_MANS_CHESTPLATE",
			new ItemPrice(null, null, 50_000.0));
	private static final MoneySettings AT_AVG = MoneySettings.DEFAULTS;
	private static final MoneySettings AS_DROPPED = MoneySettings.DEFAULTS.withRareDrops(RareDrops.AS_DROPPED);
	private static final long START = 1_800_000_000_000L;
	private static final long TEN_MIN = 600_000;
	private static final double TAX = 1 - 1.125 / 100;
	// umber + tungsten, w/o bonus: 5.5 rolls x (4 x 40M + 10 x 3M taxed) / 6,640
	private static final double TUNGSTEN_AVG = 5.5 * (4 * 40_000_000.0 + 10 * 3_000_000.0 * TAX) / 6_640;

	private static JournalEntry shaft(CorpseLoot... loots) {
		return EntryBuilder.entry().sessionId(START).shaftId("TUNG_1").enteredAt(START).durationMillis(TEN_MIN).loots(List.of(loots)).build();
	}

	private static CorpseLoot tungsten(boolean bonus, ItemCount... items) {
		return new CorpseLoot("Tungsten", bonus, List.of(items), 9_000);
	}

	private static ShaftValue value(JournalEntry entry, MoneySettings settings) {
		return new Valuation(PRICES::get, settings, IDS).value(entry);
	}

	@Test
	void avgByHand() {
		JournalEntry entry = shaft(tungsten(false, new ItemCount("Suspicious Scrap", 2)));
		ShaftValue value = value(entry, AT_AVG);
		assertEquals(0, value.rare().dropped());
		assertEquals(TUNGSTEN_AVG, value.rare().avg(), 1e-6);
		assertEquals(157_099.96, value.rare().avg(), 0.01);
		// bonus roll = 1 more roll
		assertEquals(TUNGSTEN_AVG / 5.5 * 6.5, value(shaft(tungsten(true)), AT_AVG).rare().avg(), 1e-6);
		assertNull(value(entry, AS_DROPPED).rare());
	}

	@Test
	void skeletonKeyMovesTheRateNotTheCoins() {
		JournalEntry entry = shaft(tungsten(false, new ItemCount("Skeleton Key", 1), new ItemCount("Suspicious Scrap", 2)));
		ShaftValue avg = value(entry, AT_AVG);
		ShaftValue dropped = value(entry, AS_DROPPED);
		assertEquals(dropped.net(), avg.net(), 1e-6);
		assertEquals(40_000_000.0, avg.rare().dropped(), 1e-6);
		assertEquals(TUNGSTEN_AVG, avg.rare().avg(), 1e-6);

		SessionSummary session = JournalStats.sessions(List.of(entry)).getFirst();
		Worth atAvg = new SessionMoney(new Valuation(PRICES::get, AT_AVG, IDS), Excluded.NONE).of(session);
		Worth asDropped = new SessionMoney(new Valuation(PRICES::get, AS_DROPPED, IDS), Excluded.NONE).of(session);
		assertEquals(asDropped.coins(), atAvg.coins(), 1e-6);
		assertEquals(asDropped.shafts(), atAvg.shafts(), 1e-6);
		assertEquals(asDropped.perShaft(), atAvg.perShaft(), 1e-6);
		assertNull(asDropped.rare());
		assertEquals(asDropped.coins(), asDropped.rateCoins(), 1e-6);
		assertEquals(atAvg.coins() - 40_000_000 + TUNGSTEN_AVG, atAvg.rateCoins(), 1e-6);
		double hours = atAvg.moneyMillis() / 3_600_000.0;
		assertEquals(atAvg.rateCoins() / hours, atAvg.perHour(), 1e-3);
		assertEquals(asDropped.coins() / hours, asDropped.perHour(), 1e-3);
	}

	@Test
	void vanguardChestplateHasNoWeight() {
		// dropped counts, at avg its row is 0 (no weight on the wiki)
		JournalEntry entry = shaft(new CorpseLoot("Vanguard", false, List.of(new ItemCount("Dead Man's Chestplate", 1)), 25_000));
		ShaftValue value = value(entry, AT_AVG);
		assertEquals(50_000.0, value.rare().dropped(), 1e-6);
		// skeleton key only priced rare row: 6.5 rolls x 10 x 40M / 3,515
		assertEquals(6.5 * 10 * 40_000_000.0 / 3_515, value.rare().avg(), 1e-6);
	}

	@Test
	void liveShaftAddsItsRare() {
		JournalEntry entry = shaft(tungsten(false, new ItemCount("Skeleton Key", 1)));
		ShaftValue inside = value(entry, AT_AVG);
		SessionMoney money = new SessionMoney(new Valuation(PRICES::get, AT_AVG, IDS), Excluded.NONE);
		Worth live = money.live(START, List.of(), List.of(), List.of(), 120_000, START + TEN_MIN, inside.net(), inside.rare());
		assertEquals(inside.net(), live.coins(), 1e-6);
		assertEquals(inside.net() - 40_000_000 + TUNGSTEN_AVG, live.rateCoins(), 1e-6);
	}
}
