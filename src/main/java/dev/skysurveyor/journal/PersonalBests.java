package dev.skysurveyor.journal;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import dev.skysurveyor.data.CorpseType;
import dev.skysurveyor.data.ShaftNames;
import dev.skysurveyor.journal.JournalStats.SessionSummary;
import dev.skysurveyor.mining.Efficiency;
import dev.skysurveyor.money.SessionMoney;
import dev.skysurveyor.money.Worth;

public final class PersonalBests {
	public enum Per {
		SHAFT("Per shaft"),
		SESSION("Per session"),
		STREAK("Streak");

		private final String displayName;

		Per(String displayName) {
			this.displayName = displayName;
		}

		public String displayName() {
			return displayName;
		}
	}

	// ids saved in config.json, never rename
	public enum Stat {
		SHAFT_COINS("shaft_coins", Per.SHAFT, "Coins", false),
		SHAFT_POWDER("shaft_powder", Per.SHAFT, "Powder", false),
		SHAFT_GEMS("shaft_gems", Per.SHAFT, "Gems", false),
		SHAFT_METAL("shaft_metal", Per.SHAFT, "Metal", false),
		SHAFT_SPAWN("shaft_spawn", Per.SHAFT, "Spawn", true),
		SHAFT_INSIDE("shaft_inside", Per.SHAFT, "Time inside", false),
		SHAFT_CORPSES("shaft_corpses", Per.SHAFT, "Corpses", false),
		SHAFT_LAPIS("shaft_lapis", Per.SHAFT, "Lapis", false),
		// cold is negative, lowest = coldest
		SHAFT_COLD("shaft_cold", Per.SHAFT, "Cold", true),
		// shafts w/ 5 min of mining (Efficiency.record)
		SHAFT_EFFICIENCY("shaft_efficiency", Per.SHAFT, "Efficiency", false),
		SESSION_SHAFTS("session_shafts", Per.SESSION, "Shafts", false),
		SESSION_RATE("session_rate", Per.SESSION, "Shafts / h", false),
		SESSION_COINS("session_coins", Per.SESSION, "Coins", false),
		SESSION_COIN_RATE("session_coin_rate", Per.SESSION, "Coins / h", false),
		SESSION_POWDER("session_powder", Per.SESSION, "Powder", false),
		SESSION_SPAWN("session_spawn", Per.SESSION, "Avg spawn", true),
		DRYSTREAK("drystreak", Per.STREAK, "Drystreak", false);

		private final String id;
		private final Per per;
		private final String displayName;
		private final boolean lowest;

		Stat(String id, Per per, String displayName, boolean lowest) {
			this.id = id;
			this.per = per;
			this.displayName = displayName;
			this.lowest = lowest;
		}

		public String id() {
			return id;
		}

		public Per per() {
			return per;
		}

		public String displayName() {
			return displayName;
		}

		public boolean lowestByDefault() {
			return lowest;
		}

		// already per hour, no "/ session"
		public boolean isRate() {
			return this == SESSION_RATE || this == SESSION_COIN_RATE;
		}

		public String label() {
			return switch (per) {
				case SHAFT -> displayName + " / shaft";
				case SESSION -> isRate() ? displayName : displayName + " / session";
				case STREAK -> displayName;
			};
		}

		// f.e. coins / shaft <-> coins / session
		public Stat in(Per other) {
			for (Stat stat : values()) {
				if (stat.per == other && stat.displayName.equals(displayName)) return stat;
			}
			return null;
		}

		public static Stat byId(String id) {
			for (Stat stat : values()) {
				if (stat.id.equals(id)) return stat;
			}
			return null;
		}
	}

	// saved as is. shaft = type code f.e. JASP. best null = stats own, name null = made up
	public record Def(String stat, String shaft, String best, String name) {
		public static final String LOWEST = "lowest";
		public static final String HIGHEST = "highest";

		public Stat type() {
			return Stat.byId(stat);
		}

		public boolean lowest() {
			Stat type = type();
			if (LOWEST.equals(best)) return true;
			if (HIGHEST.equals(best)) return false;
			return type != null && type.lowestByDefault();
		}

		// streaks always need a shaft type
		public String shaftOrDefault() {
			return shaft == null && type() == Stat.DRYSTREAK ? DEFAULT_DRY : shaft;
		}
	}

	// most wanted shaft (Docs/Text File.md)
	public static final String DEFAULT_DRY = "JASP";

	// nicks pick (11-14): fastest spawn, fastest session + lapis / shaft gone
	public static final List<Def> DEFAULTS = List.of(new Def("session_rate", null, null, null),
			new Def("session_shafts", null, null, null), new Def("shaft_powder", null, null, null),
			new Def("shaft_gems", null, null, null), new Def("shaft_efficiency", null, null, null), new Def("shaft_metal", null, null, null),
			new Def("shaft_coins", null, null, null), new Def("session_coin_rate", null, null, null),
			new Def("drystreak", DEFAULT_DRY, null, null));

	// value null = nothing yet. streaks: entry = shaft that ended it, null = still going
	public record Result(Double value, JournalEntry entry, SessionSummary session, Long current) {
		static final Result NONE = new Result(null, null, null, null);
	}

	private PersonalBests() {
	}

	// survives renames + reordering
	public static String key(Def def) {
		String shaft = def.shaftOrDefault();
		return def.stat() + (shaft == null ? "" : "_" + shaft.toLowerCase(java.util.Locale.ROOT)) + (def.best() == null ? "" : "_" + def.best());
	}

	// shaft ur in counts, its own type ends it
	public static long liveDry(long saved, String type, boolean inShaft, String inShaftType) {
		if (!inShaft) return saved;
		return type.equals(inShaftType) ? 0 : saved + 1;
	}

	public static Result live(Def def, Result saved, String inShaftType) {
		if (def.type() != Stat.DRYSTREAK || inShaftType == null || saved.current() == null) return saved;
		long current = liveDry(saved.current(), def.shaftOrDefault(), true, inShaftType);
		return current > saved.value() ? new Result((double) current, null, null, current) : new Result(saved.value(), saved.entry(), null, current);
	}

	public static String name(Def def, ShaftNames names) {
		if (def.name() != null && !def.name().isBlank()) return def.name();
		Stat stat = def.type();
		if (stat == null) return "?";
		String shaft = def.shaftOrDefault() == null ? null : names.name(def.shaftOrDefault());
		return switch (stat.per()) {
			// same word as the hud line (review 11-27)
			case STREAK -> shaft + " drystreak";
			case SHAFT -> stat.displayName() + " / " + (shaft == null ? "" : shaft + " ") + "shaft";
			case SESSION -> {
				String base = stat.displayName();
				if (shaft != null) base = shaft + " " + Character.toLowerCase(base.charAt(0)) + base.substring(1);
				yield stat.isRate() ? base : base + " / session";
			}
		};
	}

	// "Jasper dry" till 0.27.0-alpha.39, hud lines saved "PB Jasper dry: ". null = name never changed
	public static String oldName(Def def, ShaftNames names) {
		if (def.name() != null && !def.name().isBlank() || def.type() != Stat.DRYSTREAK) return null;
		return names.name(def.shaftOrDefault()) + " dry";
	}

	// money = shafts in the money + session worth
	public static Result best(Def def, List<JournalEntry> entries, List<SessionSummary> sessions, SessionMoney money) {
		Stat stat = def.type();
		if (stat == null) return Result.NONE;
		String shaft = def.shaftOrDefault();
		boolean lowest = def.lowest();
		return switch (stat.per()) {
			case STREAK -> drystreak(entries, shaft);
			case SHAFT -> {
				Best<JournalEntry> best = best(entries, lowest, e -> matches(e, shaft) ? shaftValue(stat, e, money) : null);
				yield best == null ? Result.NONE : new Result(best.value(), best.item(), null, null);
			}
			case SESSION -> {
				Best<SessionSummary> best = best(sessions, lowest, s -> sessionValue(stat, s, shaft, money));
				yield best == null ? Result.NONE : new Result(best.value(), null, best.item(), null);
			}
		};
	}

	private record Best<T>(T item, double value) {
	}

	// first wins a tie
	private static <T> Best<T> best(List<T> items, boolean lowest, Function<T, Double> valueOf) {
		Best<T> best = null;
		for (T item : items) {
			Double value = valueOf.apply(item);
			if (value == null || best != null && !(lowest ? value < best.value() : value > best.value())) continue;
			best = new Best<>(item, value);
		}
		return best;
	}

	private static boolean matches(JournalEntry entry, String shaft) {
		return shaft == null || shaft.equals(entry.shaftType());
	}

	// null = doesnt count, f.e. gems in a metal shaft
	static Double shaftValue(Stat stat, JournalEntry entry, SessionMoney money) {
		return switch (stat) {
			case SHAFT_COINS -> money.shaft(entry);
			case SHAFT_POWDER -> (double) JournalStats.powder(entry);
			case SHAFT_GEMS -> entry.gems() == null || entry.gems().fineEquivalent() <= 0 ? null : entry.gems().fineEquivalent();
			// raw, tungsten and umber alike
			case SHAFT_METAL -> entry.metal() == null ? null : entry.metal().in(MetalYield.RAW);
			case SHAFT_SPAWN -> entry.searchMillis() == null ? null : (double) entry.searchMillis();
			case SHAFT_INSIDE -> (double) entry.durationMillis();
			case SHAFT_CORPSES -> (double) CorpseCounts.looted(CorpseCounts.of(entry));
			case SHAFT_LAPIS -> (double) CorpseCounts.looted(entry, CorpseType.LAPIS.label());
			case SHAFT_COLD -> entry.coldAtExit() == null ? null : (double) entry.coldAtExit();
			case SHAFT_EFFICIENCY -> Efficiency.record(entry.mining());
			default -> null;
		};
	}

	static Double sessionValue(Stat stat, SessionSummary session, String shaft, SessionMoney money) {
		List<JournalEntry> counted = shaft == null ? session.entries() : session.entries().stream().filter(e -> matches(e, shaft)).toList();
		if (counted.isEmpty()) return null;
		// so 1 lucky spawn isnt a record. every shaft of the session, any type
		boolean rateOk = session.shafts() >= JournalStats.MIN_SHAFTS_FOR_RATE_RECORD;
		return switch (stat) {
			case SESSION_SHAFTS -> (double) counted.size();
			case SESSION_RATE -> rateOk ? session.perHour(counted.size(), session.end()) : null;
			// all = whole session w/ outside, a type = only those shafts over the whole time
			case SESSION_COINS -> money.of(session, shaft).coins();
			case SESSION_COIN_RATE -> coinRate(session, shaft, money);
			case SESSION_POWDER -> (double) counted.stream().mapToLong(JournalStats::powder).sum();
			case SESSION_SPAWN -> {
				long timed = counted.stream().filter(e -> e.searchMillis() != null).count();
				Long average = JournalStats.averageSearch(counted);
				yield timed >= JournalStats.MIN_TIMED_FOR_RECORD && average != null ? (double) average : null;
			}
			default -> null;
		};
	}

	// needs 5 shafts in the money, any type
	private static Double coinRate(SessionSummary session, String shaft, SessionMoney money) {
		Worth all = money.of(session);
		if (all.counted() < JournalStats.MIN_SHAFTS_FOR_RATE_RECORD) return null;
		return (shaft == null ? all : money.of(session, shaft)).perHour();
	}

	// shafts before the first count too
	static Result drystreak(List<JournalEntry> entries, String shaft) {
		long count = 0;
		long longest = 0;
		JournalEntry ended = null;
		for (JournalEntry entry : entries) {
			if (shaft.equals(entry.shaftType())) {
				if (count > longest) {
					longest = count;
					ended = entry;
				}
				count = 0;
			} else {
				count++;
			}
		}
		if (count > longest) {
			longest = count;
			ended = null;
		}
		return new Result((double) longest, ended, null, count);
	}

	// tests + builders list
	public static List<Stat> stats(Per per) {
		List<Stat> out = new ArrayList<>();
		for (Stat stat : Stat.values()) {
			if (stat.per() == per) out.add(stat);
		}
		return out;
	}
}
