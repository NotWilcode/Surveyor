package dev.skysurveyor.money;

import dev.skysurveyor.journal.JournalStats;

// what a span is worth (Docs/session-money-design.md). 2 add up, so a day = its sessions
// shafts = nets of the ones in the money, null = none has a value. outside null = none or no prices
// inside = the unsaved shaft ur in, live only
// counted = shafts in the money, valued = those w/ a value, excluded = left out
// rateMillis = w/o breaks + pauses, moneyMillis = w/o excluded time inside too
// spent = own consumables, negative. null = none or no price
// rare = rare corpse drops of the valued shafts, coins / h only (design 0.32 s4). null = as dropped or none
// sold = vanguard sales, session coins not shaft coins (design 0.32 s5). null = none
public record Worth(Double shafts, Double outside, Double inside, int counted, int valued, int excluded, long rateMillis,
		long moneyMillis, Double spent, RareDrops rare, Double sold) {
	public static final Worth NONE = new Worth(null, null, null, 0, 0, 0, 0, 0, null, null, null);

	public Worth(Double shafts, Double outside, Double inside, int counted, int valued, int excluded, long rateMillis, long moneyMillis) {
		this(shafts, outside, inside, counted, valued, excluded, rateMillis, moneyMillis, null, null, null);
	}

	public Worth(Double shafts, Double outside, Double inside, int counted, int valued, int excluded, long rateMillis, long moneyMillis,
			Double spent, RareDrops rare) {
		this(shafts, outside, inside, counted, valued, excluded, rateMillis, moneyMillis, spent, rare, null);
	}

	public Double coins() {
		return MoneyStats.plus(MoneyStats.plus(MoneyStats.plus(MoneyStats.plus(shafts, outside), inside), spent), sold);
	}

	public Worth plusSpent(Double more) {
		return more == null ? this
				: new Worth(shafts, outside, inside, counted, valued, excluded, rateMillis, moneyMillis, MoneyStats.plus(spent, more), rare, sold);
	}

	public Worth plusSold(Double more) {
		return more == null ? this
				: new Worth(shafts, outside, inside, counted, valued, excluded, rateMillis, moneyMillis, spent, rare, MoneyStats.plus(sold, more));
	}

	// + more rare drops, f.e. the shaft ur in
	public Worth withRare(RareDrops more) {
		return more == null ? this
				: new Worth(shafts, outside, inside, counted, valued, excluded, rateMillis, moneyMillis, spent, rare == null ? more : rare.plus(more),
						sold);
	}

	// coins w/ rare drops at avg, what coins / h divides. = coins as dropped
	public Double rateCoins() {
		Double coins = coins();
		if (coins == null || rare == null) return coins;
		return coins + rare.shift();
	}

	// null under JournalStats.MIN_RATE_MILLIS
	public Double perHour() {
		Double coins = rateCoins();
		return coins == null ? null : JournalStats.perHour(coins, moneyMillis);
	}

	// nothing outside is excluded, so its time stays
	public Double outsidePerHour() {
		return outside == null ? null : JournalStats.perHour(outside, rateMillis);
	}

	// shaft coins over shafts in the money w/ a value, the one per shaft rule
	public Double perShaft() {
		return perShaft(shafts, valued);
	}

	// breakdown too
	static Double perShaft(Double shafts, int valued) {
		return shafts == null || valued == 0 ? null : shafts / valued;
	}

	// excluded time inside taken off coins / h
	public long excludedMillis() {
		return rateMillis - moneyMillis;
	}

	public Worth plus(Worth other) {
		return new Worth(MoneyStats.plus(shafts, other.shafts), MoneyStats.plus(outside, other.outside), MoneyStats.plus(inside, other.inside),
				counted + other.counted, valued + other.valued, excluded + other.excluded, rateMillis + other.rateMillis,
				moneyMillis + other.moneyMillis, MoneyStats.plus(spent, other.spent), rare == null ? other.rare : rare.plus(other.rare),
				MoneyStats.plus(sold, other.sold));
	}
}
