package dev.skysurveyor.progression;

import java.util.Comparator;
import java.util.List;

import dev.skysurveyor.journal.JournalStats;
import dev.skysurveyor.journal.JournalStats.SessionSummary;
import dev.skysurveyor.money.SessionMoney;
import dev.skysurveyor.money.Worth;

// one upgrade to save up for (progression-design.md s9). plain java
// saved = coins the player had when setting it, typed. reached = the title showed, once per goal
// from = the tier u had when setting it, -1 = none. a ladder is priced from there, so levels bought on the way
// stay in the price + in made. UNKNOWN = a goal from b4 0.30.0-alpha.51: priced from now like it was
// gems = a power accessory: the gem rows u had then, so one bought on the way stays in too. null = another goal or b4 alpha.73
public record Goal(String id, int tier, long setAt, double saved, boolean reached, int from, List<String> gems) {
	// display choice: coins / h from the newest sessions that make 5 h of money time
	public static final long RATE_MILLIS = 5 * 3_600_000L;
	public static final int UNKNOWN = -2;

	public Goal {
		if (!(saved >= 0)) saved = 0;
		if (from < UNKNOWN) from = UNKNOWN;
	}

	public Goal(String id, int tier, long setAt, double saved, boolean reached, int from) {
		this(id, tier, setAt, saved, reached, from, null);
	}

	public Goal(String id, int tier, long setAt, double saved, boolean reached) {
		this(id, tier, setAt, saved, reached, UNKNOWN);
	}

	public Goal withSaved(double value) {
		return new Goal(id, tier, setAt, value, reached, from, gems);
	}

	public Goal withReached() {
		return new Goal(id, tier, setAt, saved, true, from, gems);
	}

	// coins made after setAt in saved sessions (shafts in the money + outside + consumables, the players own settings)
	// a session w/o a shaft isnt in sessions, like all time. the running one is once it has a shaft
	public static double made(SessionMoney money, List<SessionSummary> sessions, long setAt) {
		double made = 0;
		for (SessionSummary s : sessions) {
			if (s.end() <= setAt) {
				// f.e. a vanguard paid after the last shaft
				made += money.paidAfter(s, setAt);
				continue;
			}
			Worth w = s.start() >= setAt ? money.of(s) : money.between(s, setAt, Long.MAX_VALUE);
			Double coins = w.coins();
			if (coins != null) made += coins;
		}
		return made;
	}

	// newest sessions first till RATE_MILLIS of money time, else all. null = too short or no coins yet
	public static Double perHour(SessionMoney money, List<SessionSummary> sessions) {
		List<SessionSummary> newest = sessions.stream().sorted(Comparator.comparingLong(SessionSummary::start).reversed()).toList();
		double coins = 0;
		long millis = 0;
		boolean any = false;
		for (SessionSummary s : newest) {
			if (millis >= RATE_MILLIS) break;
			Worth w = money.of(s);
			millis += w.moneyMillis();
			// same as coins / h: rare drops at avg unless set as dropped
			Double rate = w.rateCoins();
			if (rate == null) continue;
			coins += rate;
			any = true;
		}
		return any ? JournalStats.perHour(coins, millis) : null;
	}

	// price null = no price yet. made = coins made since set, perHour null = no rate yet
	public record Status(Goal goal, Double price, double made, Double perHour) {
		// made + saved, what the bar fills w/
		public double have() {
			return made + goal.saved();
		}

		// null = no price. never below 0
		public Double left() {
			return price == null ? null : Math.max(0, price - have());
		}

		public boolean reached() {
			Double left = left();
			return left != null && left <= 0;
		}

		// time shafting at ur coins / h. null = no price or no rate
		public Long timeLeftMillis() {
			Double left = left();
			if (left == null) return null;
			if (left <= 0) return 0L;
			if (perHour == null || perHour <= 0) return null;
			return Math.round(left / perHour * 3_600_000.0);
		}

		// 0 to 1, null = no price
		public Double fraction() {
			if (price == null) return null;
			if (price <= 0) return 1.0;
			return Math.clamp(have() / price, 0, 1);
		}
	}
}
