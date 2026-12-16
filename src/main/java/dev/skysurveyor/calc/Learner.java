package dev.skysurveyor.calc;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;

import dev.skysurveyor.calc.Fiesta.State;
import dev.skysurveyor.calc.YourNumbers.Cold;
import dev.skysurveyor.calc.YourNumbers.Mixed;
import dev.skysurveyor.calc.YourNumbers.Num;
import dev.skysurveyor.calc.YourNumbers.Open;
import dev.skysurveyor.calc.YourNumbers.PerState;
import dev.skysurveyor.calc.YourNumbers.Source;
import dev.skysurveyor.calc.YourNumbers.Speed;
import dev.skysurveyor.calc.YourNumbers.StateNum;
import dev.skysurveyor.data.CorpseType;
import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.journal.BreakEntry;
import dev.skysurveyor.journal.Breaks;
import dev.skysurveyor.journal.CorpseCounts;
import dev.skysurveyor.journal.GemYield;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.journal.JournalStats.CorpseCount;
import dev.skysurveyor.journal.JournalStats.SessionSummary;
import dev.skysurveyor.journal.MiningEntry;
import dev.skysurveyor.journal.StatsRange;
import dev.skysurveyor.mining.Efficiency;
import dev.skysurveyor.mining.MiningStats;
import dev.skysurveyor.money.ShaftValue;
import dev.skysurveyor.money.ShaftValue.Part;
import dev.skysurveyor.util.Stats;

// typed on top (calculator-design.md)
public final class Learner {
	// display choices, min before tracked
	public static final int MIN_SPAWNS = 5;
	static final int MIN_SHAFTS = 10;
	static final int MIN_CORPSES = 5;
	static final int MIN_LOOTS = 20;
	// own avg from 20 corpses of the type (nick 11-25)
	static final int MIN_KEY_CORPSES = 20;
	// display choices, own count mixed w/ the starting value till these (your-numbers-design.md 4.5)
	private static final int FULL_SPAWN_GEM = 20;
	private static final int FULL_EXTRA_CORPSE = 30;
	private static final int FULL_LAPIS = 200;
	private static final int FULL_BACK = 10;
	// display choice
	static final int MIN_SESSION_SPAWNS = 5;
	// under 2 min = skipped, journals rule (research/10 s1)
	static final long SKIPPED_MILLIS = 120_000;
	// longer = a break, not a cycle. display choice
	static final long MAX_CYCLE_MILLIS = 600_000;

	private Learner() {
	}

	// sessions newest first. values + outside at the players price settings
	// allTime = every shaft, for corpse odds + layouts. null = the range
	// state null = unknown. glossy = glossy price, null = none
	// minedShafts = mining numbers from this many newest mined shafts of allTime, 0 = the ones in the range
	// spawnGem = gem code u picked, null = tracked
	public record Input(List<SessionSummary> sessions, Function<JournalEntry, ShaftValue> values, Function<MiningEntry, Double> outside,
			Map<String, Double> typed, long patchStart, TextPatterns patterns, State state, Double glossy, List<JournalEntry> allTime,
			int minedShafts, String spawnGem) {
		public Input(List<SessionSummary> sessions, Function<JournalEntry, ShaftValue> values, Function<MiningEntry, Double> outside,
				Map<String, Double> typed, long patchStart, TextPatterns patterns, State state, Double glossy, List<JournalEntry> allTime,
				int minedShafts) {
			this(sessions, values, outside, typed, patchStart, patterns, state, glossy, allTime, minedShafts, null);
		}

		public Input(List<SessionSummary> sessions, Function<JournalEntry, ShaftValue> values, Function<MiningEntry, Double> outside,
				Map<String, Double> typed, long patchStart, TextPatterns patterns) {
			this(sessions, values, outside, typed, patchStart, patterns, null, null, null, 0);
		}

		public Input(List<SessionSummary> sessions, Function<JournalEntry, ShaftValue> values, Function<MiningEntry, Double> outside,
				Map<String, Double> typed, long patchStart, TextPatterns patterns, State state, Double glossy) {
			this(sessions, values, outside, typed, patchStart, patterns, state, glossy, null, 0);
		}

		public Input(List<SessionSummary> sessions, Function<JournalEntry, ShaftValue> values, Function<MiningEntry, Double> outside,
				Map<String, Double> typed, long patchStart, TextPatterns patterns, State state, Double glossy, List<JournalEntry> allTime) {
			this(sessions, values, outside, typed, patchStart, patterns, state, glossy, allTime, 0);
		}
	}

	// own = the players plain count, value has the mix in it
	private record Tracked(double value, int basis, String unit, double own) {
		Tracked(double value, int basis, String unit) {
			this(value, basis, unit, value);
		}
	}

	// own from full counts on, else n of full own + the rest start
	static double mix(double own, int n, int full, double start) {
		return n >= full ? own : (n * own + (full - n) * start) / full;
	}

	// own count needed before the start drops out, 0 = not mixed
	public static int full(NumberId id) {
		return switch (id) {
			case SPAWN_GEM -> FULL_SPAWN_GEM;
			case EXTRA_CORPSE -> FULL_EXTRA_CORPSE;
			case LAPIS_SHARE -> FULL_LAPIS;
			case BACK_MINED -> FULL_BACK;
			default -> 0;
		};
	}

	// null = no count yet
	private static Tracked mixed(NumberId id, double own, int n, double start, String unit, Map<NumberId, Mixed> mixes) {
		if (n <= 0) return null;
		int full = full(id);
		double value = mix(own, n, full, start);
		if (n < full) mixes.put(id, new Mixed(start, full));
		return new Tracked(value, n, unit, own);
	}

	// last block rule: its type gets +650 weight on 100 each (research/12 line 46)
	public static double spawnRule(GameData data) {
		double weight = data.value("type_weight");
		double last = data.value("last_block_weight");
		return (weight + last) / (data.value("shaft_types") * weight + last);
	}

	// the shafts behind Freeze after, on its num. null = none cold enough
	private static FreezeClock.Prior freezePrior(Input in, List<JournalEntry> entries, List<JournalEntry> allTime) {
		return in.minedShafts() > 0 ? FreezeClock.prior(allTime, in.minedShafts()) : FreezeClock.prior(entries, Integer.MAX_VALUE);
	}

	// the value moves when the range does (review 3.8). typed follows nothing
	public static boolean followsRange(NumberId id, Source source, int minedShafts) {
		if (source == Source.SET) return false;
		return switch (id) {
			// wiki or pristine only unless u pick your own
			case KEY_LOOT -> source == Source.TRACKED;
			case CAMPFIRE -> followsRange(NumberId.FREEZE, Source.TRACKED, minedShafts);
			default -> switch (id.sample()) {
				case RANGE -> true;
				case MINED -> minedShafts <= 0;
				case EVERY_SHAFT, TYPED_ONLY -> false;
			};
		};
	}

	private static List<JournalEntry> sample(NumberId id, List<JournalEntry> range, List<JournalEntry> mined, List<JournalEntry> allTime) {
		return switch (id.sample()) {
			case RANGE -> range;
			case MINED -> mined;
			case EVERY_SHAFT -> allTime;
			case TYPED_ONLY -> List.of();
		};
	}

	public static YourNumbers learn(Input in, GameData data) {
		List<JournalEntry> entries = StatsRange.flat(in.sessions(), SessionSummary::entries);
		// perks rarely change + 20 shafts are off by 10 pts, so every shaft
		List<JournalEntry> allTime = in.allTime() == null ? entries : in.allTime();
		List<JournalEntry> everMined = everMined(allTime, data);
		List<JournalEntry> mined = minedSample(in, entries, everMined, data);
		Map<NumberId, Tracked> tracked = new EnumMap<>(NumberId.class);
		Map<NumberId, Mixed> mixes = new EnumMap<>(NumberId.class);
		put(tracked, NumberId.SPAWN, spawn(in.sessions()));
		put(tracked, NumberId.NOT_MINING, notMining(in.sessions()));
		put(tracked, NumberId.BACK_MINED, backMined(in.sessions(), data.start(NumberId.BACK_MINED.key()), mixes));
		// fiesta unknown: all shafts together, else the 3 below via perState
		put(tracked, NumberId.COINS_PER_SPAWN, coinsPerSpawn(in));
		if (!mined.isEmpty()) {
			int n = mined.size();
			put(tracked, NumberId.EFFICIENCY, new Tracked(median(mined, e -> Efficiency.shown(e.mining())), n, "shafts"));
			put(tracked, NumberId.SETUP, new Tracked(median(mined, e -> e.mining().setupMillis() / 1000.0), n, "shafts"));
			put(tracked, NumberId.BOOST, new Tracked(median(mined, e -> share(e.mining().boostMillis(), e.mining().millis())), n, "shafts"));
			put(tracked, NumberId.SPREAD, new Tracked(median(mined, e -> share(e.mining().spread(), e.mining().blocks())), n, "shafts"));
			put(tracked, NumberId.GEMS_PER_BLOCK, roughPerBlock(mined));
			put(tracked, NumberId.OTHER, otherPerMinute(mined, in.values()));
		}
		put(tracked, NumberId.PRISTINE_PER_CORPSE, perCorpse(in.minedShafts() > 0 ? everMined : mined, in.minedShafts(), data));
		// loot doesnt follow how u play, the range only shrank the sample (review 12-03, nick)
		put(tracked, NumberId.LAPIS_LOOT, corpseLoot(sample(NumberId.LAPIS_LOOT, entries, mined, allTime), in.values(),
				type -> type.equals(CorpseType.LAPIS.label()), MIN_CORPSES));
		// rare drops need lots of corpses
		put(tracked, NumberId.KEY_LOOT, corpseLoot(sample(NumberId.KEY_LOOT, entries, mined, allTime), in.values(), Learner::isKeyCorpse, MIN_KEY_CORPSES));
		put(tracked, NumberId.EXTRA_ROLL, extraRoll(sample(NumberId.EXTRA_ROLL, entries, mined, allTime)));
		// cold resistance is gear too
		FreezeClock.Prior prior = freezePrior(in, entries, allTime);
		if (prior != null) {
			put(tracked, NumberId.FREEZE, new Tracked(ColdModel.secondsUntil(ColdModel.FREEZE_COLD, prior.perCold()), prior.shafts(), "shafts"));
		}
		String picked = in.spawnGem() != null && data.gems().stream().anyMatch(g -> g.code().equals(in.spawnGem())) ? in.spawnGem() : null;
		Portals portals = portals(entries, data);
		String byPortals = portals.total() >= MIN_SHAFTS ? portals.most(data) : null;
		String guess = byPortals != null ? null : spawnGem(StatsRange.flat(in.sessions(), SessionSummary::mining), in.patterns(), data);
		String spawnGem = picked != null ? picked : byPortals != null ? byPortals : guess != null ? guess : portals.most(data);
		int[] own = spawnGem == null ? null : portals.byGem().get(spawnGem);
		if (own != null) {
			// only its own portals, the rule is the start (nick 12-03)
			put(tracked, NumberId.SPAWN_GEM, mixed(NumberId.SPAWN_GEM, (double) own[1] / own[0], own[0], spawnRule(data), "portals", mixes));
		} else if (guess != null && entries.size() >= MIN_SHAFTS && (picked == null || picked.equals(guess))) {
			// old shafts w/o a spawn block: the gem u mine most, its share of every shaft. no lending to another picked gem
			long of = entries.stream().filter(e -> guess.equals(e.shaftType())).count();
			put(tracked, NumberId.SPAWN_GEM, new Tracked((double) of / entries.size(), entries.size(), "shafts"));
		}
		corpseRules(allTime, tracked, data, mixes);

		Map<NumberId, Map<State, StateNum>> states = perState(in, mined, data);
		Map<NumberId, Num> out = new EnumMap<>(NumberId.class);
		for (NumberId id : NumberId.values()) {
			// set below
			if (id == NumberId.CAMPFIRE || id == NumberId.FLAWED || id.kind() == NumberId.Kind.TICKS) continue;
			if (in.state() != null && Fiesta.perState(id)) out.put(id, states.get(id).get(in.state()).num());
			// no spawn gem: even odds, the model uses those then anyway
			else if (id == NumberId.SPAWN_GEM && spawnGem != null) out.put(id, resolve(id, tracked.get(id), in.typed(), spawnRule(data)));
			// lvl 100 golem the whole shaft
			else if (id == NumberId.PRISTINE_PER_CORPSE) out.put(id, resolve(id, tracked.get(id), in.typed(), data.sharePerCorpse()));
			else out.put(id, resolve(id, tracked.get(id), in.typed(), data.start(id.key())));
		}
		Speed speed = ticks(mined, everMined, in.patchStart(), in.typed(), data, out);
		flawed(mined, in.typed(), data, unknownPet(tracked.get(NumberId.PRISTINE_PER_CORPSE), in.typed(), data), out);
		out.put(NumberId.CAMPFIRE, new Num(ColdModel.campfireSeconds(out.get(NumberId.FREEZE).value(), 1), Source.CALCULATED, null, 0, null));
		mixes.forEach((id, mix) -> out.put(id, out.get(id).withDetail(mix)));
		if (prior != null) out.put(NumberId.FREEZE, out.get(NumberId.FREEZE).withDetail(new Cold(prior)));
		YourNumbers numbers = new YourNumbers(out, spawnGem, new PerState(in.state(), states)).withSpeed(speed);
		return Layouts.learn(numbers, mined, everMined, allTime, in.typed(), data);
	}

	static List<JournalEntry> everMined(List<JournalEntry> allTime, GameData data) {
		return allTime.stream().filter(entry -> mined(entry, data)).sorted(Comparator.comparingLong(JournalEntry::enteredAt)).toList();
	}

	// the shafts behind the mining numbers
	// newest few whatever the session: 5 short sessions dont empty it + new gear shows after 3 (nick 11-27)
	static List<JournalEntry> minedSample(Input in, List<JournalEntry> entries, List<JournalEntry> everMined, GameData data) {
		return in.minedShafts() > 0 ? everMined.subList(Math.max(0, everMined.size() - in.minedShafts()), everMined.size())
				: entries.stream().filter(entry -> mined(entry, data)).toList();
	}

	// per fiesta state (calculator-design.md "Next slice")
	// pre-fiesta shafts (null) go in the pool, part-flask ones nowhere
	private static Map<NumberId, Map<State, StateNum>> perState(Input in, List<JournalEntry> mined, GameData data) {
		Map<State, List<JournalEntry>> shafts = new EnumMap<>(State.class);
		for (State state : State.values()) shafts.put(state, new ArrayList<>());
		List<JournalEntry> pool = new ArrayList<>();
		for (JournalEntry entry : mined) {
			State state = stateOf(entry);
			if (entry.fiesta() == null) pool.add(entry);
			else if (state != null) shafts.get(state).add(entry);
		}
		Map<State, Tracked> gems = new EnumMap<>(State.class);
		Map<State, Tracked> other = new EnumMap<>(State.class);
		Map<State, Tracked> coins = new EnumMap<>(State.class);
		for (State state : State.values()) {
			put(gems, state, roughPerBlock(shafts.get(state)));
			put(other, state, otherPerMinute(shafts.get(state), in.values()));
			put(coins, state, coinsPerSpawn(in, entry -> entry.fiesta() != null && stateOf(entry) == state));
		}
		FiestaScale.Perks perks = perks(in.typed(), data);
		Map<NumberId, Map<State, StateNum>> out = new EnumMap<>(NumberId.class);
		out.put(NumberId.GEMS_PER_BLOCK, resolveStates(NumberId.GEMS_PER_BLOCK, gems, finite(roughPerBlock(pool)), in.typed(),
				state -> data.start(NumberId.GEMS_PER_BLOCK.key()) * FiestaScale.fortune(state, data),
				(from, to, value, typed) -> FiestaScale.byFortune(value, from, to, data)));
		out.put(NumberId.OTHER, resolveStates(NumberId.OTHER, other, finite(otherPerMinute(pool, in.values())), in.typed(),
				state -> data.start(NumberId.OTHER.key()), (from, to, value, typed) -> {
					// typed has no glossy part to take out
					Tracked scaled = typed ? null : finite(otherScaled(shafts.get(from), in.values(), to, in.glossy(), perks, data));
					return scaled == null ? value : scaled.value();
				}));
		out.put(NumberId.COINS_PER_SPAWN, resolveStates(NumberId.COINS_PER_SPAWN, coins, coinsPerSpawn(in, entry -> entry.fiesta() == null),
				in.typed(), state -> data.start(NumberId.COINS_PER_SPAWN.key()) * FiestaScale.fortune(state, data),
				(from, to, value, typed) -> FiestaScale.byFortune(value, from, to, data)));
		return out;
	}

	// lvls from settings, the start (0) when not set
	static FiestaScale.Perks perks(Map<String, Double> typed, GameData data) {
		return new FiestaScale.Perks(level(NumberId.REFINED_MIND, typed, data), level(NumberId.GLOSSY_FORTUNE, typed, data));
	}

	private static double level(NumberId id, Map<String, Double> typed, GameData data) {
		Double set = typed.get(id.key());
		return set != null && id.valid(set) ? set : data.start(id.key());
	}

	static State stateOf(JournalEntry entry) {
		return Fiesta.of(entry.fiesta(), entry.flaskMillis(), entry.durationMillis());
	}

	// shafts behind a per state number now (perState): the states own, pre-fiesta ones if it took the pool
	// fiesta unknown = every shaft
	static boolean behindState(JournalEntry entry, YourNumbers numbers, NumberId id) {
		State now = numbers.fiesta().now();
		if (now == null) return true;
		if (entry.fiesta() != null) return stateOf(entry) == now;
		Map<State, YourNumbers.StateNum> byState = numbers.fiesta().of(id);
		return byState != null && byState.get(now) != null && byState.get(now).pool();
	}

	private interface Scale {
		// typed = donor value typed, not tracked
		double to(State from, State to, double value, boolean typed);
	}

	// per state, first w/ a value: typed, tracked, scaled from another (typed first, else
	// most shafts), the pool, the starting value
	private static Map<State, StateNum> resolveStates(NumberId id, Map<State, Tracked> own, Tracked pool, Map<String, Double> typed,
			ToDoubleFunction<State> start, Scale scale) {
		Map<State, StateNum> out = new EnumMap<>(State.class);
		for (State state : State.values()) {
			Tracked mine = own.get(state);
			Double set = typed(typed, id, state);
			if (set != null) {
				out.put(state, new StateNum(num(set, Source.SET, mine), null, false));
				continue;
			}
			if (mine != null) {
				out.put(state, new StateNum(num(mine.value(), Source.TRACKED, mine), null, false));
				continue;
			}
			State donor = null;
			boolean donorTyped = false;
			for (State other : State.values()) {
				if (other != state && donor == null && typed(typed, id, other) != null) {
					donor = other;
					donorTyped = true;
				}
			}
			if (donor == null) {
				for (State other : State.values()) {
					if (other != state && own.get(other) != null && (donor == null || own.get(other).basis() > own.get(donor).basis())) donor = other;
				}
			}
			if (donor != null) {
				Tracked from = own.get(donor);
				double value = donorTyped ? typed(typed, id, donor) : from.value();
				out.put(state, new StateNum(new Num(scale.to(donor, state, value, donorTyped), Source.CALCULATED, null,
						donorTyped ? 0 : from.basis(), donorTyped ? null : from.unit()), donor, false));
			} else if (pool != null) {
				out.put(state, new StateNum(num(pool.value(), Source.TRACKED, pool), null, true));
			} else {
				out.put(state, new StateNum(new Num(start.applyAsDouble(state), Source.START, null, 0, null), null, false));
			}
		}
		return out;
	}

	private static Double typed(Map<String, Double> typed, NumberId id, State state) {
		Double value = typed.get(Fiesta.typedKey(id, state));
		return value != null && Double.isFinite(value) ? value : null;
	}

	private static Tracked finite(Tracked value) {
		return value != null && Double.isFinite(value.value()) ? value : null;
	}

	private static void put(Map<State, Tracked> tracked, State state, Tracked value) {
		if (finite(value) != null) tracked.put(state, value);
	}

	// tracked = what the shafts say, kept next to a typed value
	private static Num num(double value, Source source, Tracked tracked) {
		return tracked == null ? new Num(value, source, null, 0, null) : new Num(value, source, tracked.own(), tracked.basis(), tracked.unit());
	}

	// whole shaft of mining (Efficiency.RECORD_MILLIS), own gem as main block w/ its own ticks. stats + reports too
	// before 0.26.0-alpha.17 ~11% blocks missed, spread counted every kind, stone in ticks
	// (efficiency-design.md)
	public static boolean mined(JournalEntry entry) {
		return mined(entry, GameData.defaults());
	}

	static boolean mined(JournalEntry entry, GameData data) {
		MiningStats mining = entry.mining();
		if (entry.gems() == null || Efficiency.record(mining) == null || mining.blocks() + mining.spread() <= 0) return false;
		GameData.Gem gem = data.gemOfBlock(mining.block());
		return mining.blockTicks() != null && gem != null && gem.code().equals(entry.shaftType());
	}

	private static void put(Map<NumberId, Tracked> tracked, NumberId id, Tracked value) {
		if (finite(value) != null) tracked.put(id, value);
	}

	// typed, else tracked, else the fallback
	private static Num resolve(NumberId id, Tracked tracked, Map<String, Double> typed, double fallback, Source fallbackSource) {
		Double set = typed.get(id.key());
		if (set != null && Double.isFinite(set)) return num(set, Source.SET, tracked);
		if (tracked != null) return num(tracked.value(), Source.TRACKED, tracked);
		return new Num(fallback, fallbackSource, null, 0, null);
	}

	private static Num resolve(NumberId id, Tracked tracked, Map<String, Double> typed, double start) {
		return resolve(id, tracked, typed, start, Source.START);
	}

	// median per session, then over sessions. all spawns if no session has enough
	private static Tracked spawn(List<SessionSummary> sessions) {
		List<Double> perSession = new ArrayList<>();
		List<Double> all = new ArrayList<>();
		int counted = 0;
		for (SessionSummary session : sessions) {
			List<Double> spawns = new ArrayList<>();
			for (JournalEntry entry : session.entries()) {
				if (entry.searchMillis() != null) spawns.add(entry.searchMillis() / 1000.0);
			}
			all.addAll(spawns);
			if (spawns.size() >= MIN_SESSION_SPAWNS) {
				perSession.add(Stats.median(spawns));
				counted += spawns.size();
			}
		}
		if (!perSession.isEmpty()) return new Tracked(Stats.median(perSession), counted, "spawns");
		return all.size() >= MIN_SPAWNS ? new Tracked(Stats.median(all), all.size(), "spawns") : null;
	}

	// a saved break covers last mining or exit till the next block, so a gap w/ one says nothing
	private static boolean paused(SessionSummary session, long from, long to) {
		for (BreakEntry pause : session.breaks()) {
			// a spawn or /sv session pause covers only part of it
			// over 2 min only, as saved b4 0.30.0-alpha.5. not break after, the calc keeps its rule
			if (!pause.paused() && pause.to() - pause.from() > Breaks.BREAK_MILLIS && pause.from() < to && pause.to() > from) return true;
		}
		return false;
	}

	// after a skip, minus the spawn time
	private static Tracked notMining(List<SessionSummary> sessions) {
		List<Double> found = new ArrayList<>();
		for (SessionSummary session : sessions) {
			List<JournalEntry> entries = session.entries();
			for (int i = 1; i < entries.size(); i++) {
				JournalEntry before = entries.get(i - 1);
				JournalEntry entry = entries.get(i);
				if (before.durationMillis() >= SKIPPED_MILLIS || entry.searchMillis() == null) continue;
				if (paused(session, before.endedAt(), entry.enteredAt())) continue;
				long cycle = entry.enteredAt() - before.enteredAt();
				long rest = cycle - entry.searchMillis();
				if (cycle <= MAX_CYCLE_MILLIS && rest >= 0) found.add(rest / 1000.0);
			}
		}
		return found.size() >= MIN_SPAWNS ? new Tracked(Stats.median(found), found.size(), "spawns") : null;
	}

	// mined shaft exit to next entry, minus spawn. walk back from respawn is way longer than after a skip
	// gaps w/ a saved break out (8 of nicks 18, one made it 8m 51s), unsaved ones cut by the cycle cap
	private static Tracked backMined(List<SessionSummary> sessions, double start, Map<NumberId, Mixed> mixes) {
		List<Double> found = new ArrayList<>();
		for (SessionSummary session : sessions) {
			List<JournalEntry> entries = session.entries();
			for (int i = 1; i < entries.size(); i++) {
				JournalEntry before = entries.get(i - 1);
				JournalEntry entry = entries.get(i);
				if (before.durationMillis() < Efficiency.RECORD_MILLIS || entry.searchMillis() == null) continue;
				if (paused(session, before.endedAt(), entry.enteredAt())) continue;
				long rest = entry.enteredAt() - before.endedAt() - entry.searchMillis();
				if (rest >= 0 && rest <= MAX_CYCLE_MILLIS) found.add(rest / 1000.0);
			}
		}
		// 3 gaps said 24 to 98 s for nick, so the middle is mixed
		return found.isEmpty() ? null : mixed(NumberId.BACK_MINED, Stats.median(found), found.size(), start, "shafts", mixes);
	}

	// sessions w/ outside coins saved (0.24.0-alpha.11 on)
	private static Tracked coinsPerSpawn(Input in) {
		double coins = 0;
		int spawns = 0;
		for (SessionSummary session : in.sessions()) {
			if (session.mining().isEmpty()) continue;
			long last = session.entries().stream().mapToLong(JournalEntry::enteredAt).max().orElse(Long.MIN_VALUE);
			for (MiningEntry entry : session.mining()) {
				// after the last shaft = a spawn that never came
				if (entry.at() > last) continue;
				Double value = in.outside().apply(entry);
				if (value != null) coins += value;
			}
			for (JournalEntry entry : session.entries()) {
				if (entry.searchMillis() != null) spawns++;
			}
		}
		return spawns >= MIN_SPAWNS ? new Tracked(coins / spawns, spawns, "spawns") : null;
	}

	// spawns ending in a counted shaft + coins mined on the way, none after the last shaft
	private static Tracked coinsPerSpawn(Input in, Predicate<JournalEntry> counts) {
		double coins = 0;
		int spawns = 0;
		for (SessionSummary session : in.sessions()) {
			if (session.mining().isEmpty() || session.entries().isEmpty()) continue;
			List<JournalEntry> shafts = session.entries().stream().sorted(Comparator.comparingLong(JournalEntry::enteredAt)).toList();
			for (MiningEntry entry : session.mining()) {
				JournalEntry ended = null;
				for (JournalEntry shaft : shafts) {
					if (shaft.enteredAt() >= entry.at()) {
						ended = shaft;
						break;
					}
				}
				if (ended == null || !counts.test(ended)) continue;
				Double value = in.outside().apply(entry);
				if (value != null) coins += value;
			}
			for (JournalEntry entry : shafts) {
				if (entry.searchMillis() != null && counts.test(entry)) spawns++;
			}
		}
		return spawns >= MIN_SPAWNS ? new Tracked(coins / spawns, spawns, "spawns") : null;
	}

	// rough before pristine = fine x 6400 / (blocks x (1 + 79 x flawed share)). own + spread
	private static Tracked roughPerBlock(List<JournalEntry> mined) {
		if (mined.isEmpty()) return null;
		double perTier = GemYield.RECIPE;
		List<Double> found = new ArrayList<>();
		for (JournalEntry entry : allGems(mined)) {
			double p = entry.flawedShare();
			int blocks = entry.mining().blocks() + entry.mining().spread();
			found.add(entry.gems().fineEquivalent() * perTier * perTier / (blocks * (1 + (perTier - 1) * p)));
		}
		return new Tracked(Stats.median(found), found.size(), "shafts");
	}

	// w/o the ones a full sack hid gems of, unless thats all there is
	static List<JournalEntry> allGems(List<JournalEntry> mined) {
		List<JournalEntry> whole = mined.stream().filter(e -> !e.sackFull()).toList();
		return whole.isEmpty() ? mined : whole;
	}

	// glossy, scrap, fossil + others per min inside. no crystals (crystal shafts only)
	private static Tracked otherPerMinute(List<JournalEntry> mined, Function<JournalEntry, ShaftValue> values) {
		List<Double> found = new ArrayList<>();
		for (JournalEntry entry : mined) {
			ShaftValue value = values.apply(entry);
			if (value == null) continue;
			double coins = value.total(Part.OTHER) + value.total(Part.GLOSSY) + value.total(Part.SCRAP) + value.total(Part.FOSSIL);
			found.add(coins / (entry.durationMillis() / 60_000.0));
		}
		return found.isEmpty() ? null : new Tracked(Stats.median(found), found.size(), "shafts");
	}

	// as if mined in another state: their glossy out, game-rate glossy in
	private static Tracked otherScaled(List<JournalEntry> donor, Function<JournalEntry, ShaftValue> values, State to, Double glossy,
			FiestaScale.Perks perks, GameData data) {
		List<Double> found = new ArrayList<>();
		for (JournalEntry entry : donor) {
			ShaftValue value = values.apply(entry);
			if (value == null) continue;
			double coins = value.total(Part.OTHER) + value.total(Part.SCRAP) + value.total(Part.FOSSIL);
			GameData.Gem gem = data.gem(entry.shaftType());
			if (gem != null && glossy != null) {
				coins += (entry.mining().blocks() + entry.mining().spread()) * FiestaScale.glossyPerBlock(gem, to, perks, data) * glossy;
			}
			found.add(coins / (entry.durationMillis() / 60_000.0));
		}
		return found.isEmpty() ? null : new Tracked(Stats.median(found), found.size(), "shafts");
	}

	// avg loot of the corpse types that pass, pristine not in
	private static Tracked corpseLoot(List<JournalEntry> entries, Function<JournalEntry, ShaftValue> values, Predicate<String> type, int min) {
		double sum = 0;
		int count = 0;
		for (JournalEntry entry : entries) {
			if (entry.loots().stream().noneMatch(l -> type.test(l.type()))) continue;
			ShaftValue value = values.apply(entry);
			if (value == null) continue;
			for (ShaftValue.CorpseValue corpse : value.corpses()) {
				if (!type.test(corpse.type())) continue;
				sum += corpse.loot();
				count++;
			}
		}
		return count >= min ? new Tracked(sum / count, count, "corpses") : null;
	}

	static boolean isKeyCorpse(String type) {
		return CorpseType.KEY_LOOT.contains(CorpseType.of(type));
	}

	// "+1 bonus drop!" under a loot, any type
	private static Tracked extraRoll(List<JournalEntry> entries) {
		int loots = 0;
		int bonus = 0;
		for (JournalEntry entry : entries) {
			for (var loot : entry.loots()) {
				loots++;
				if (loot.bonusDrop()) bonus++;
			}
		}
		return loots >= MIN_LOOTS ? new Tracked((double) bonus / loots, loots, "corpses") : null;
	}

	// gem -> portals w/ a saved spawn block on it, how many gave its own shaft
	private record Portals(Map<String, int[]> byGem, int total) {
		// most portals, null = none
		String most(GameData data) {
			String best = null;
			for (GameData.Gem gem : data.gems()) {
				int[] counts = byGem.get(gem.code());
				if (counts != null && (best == null || counts[0] > byGem.get(best)[0])) best = gem.code();
			}
			return best;
		}
	}

	// spawn block saved since 0.27.0-alpha.3, else the mining.jsonl rule below
	private static Portals portals(List<JournalEntry> entries, GameData data) {
		Map<String, int[]> byGem = new HashMap<>();
		int total = 0;
		for (JournalEntry entry : entries) {
			GameData.Gem gem = data.gemOfBlock(entry.spawnBlock());
			if (gem == null) continue;
			total++;
			int[] counts = byGem.computeIfAbsent(gem.code(), code -> new int[2]);
			counts[0]++;
			if (gem.code().equals(entry.shaftType())) counts[1]++;
		}
		return new Portals(byGem, total);
	}

	// most mined outside shafts, by fine. null = none
	static String spawnGem(List<MiningEntry> mining, TextPatterns patterns, GameData data) {
		Map<String, Double> fine = new HashMap<>();
		for (MiningEntry entry : mining) GemYield.fineByGem(entry.items(), patterns).forEach((gem, count) -> fine.merge(gem, count, Double::sum));
		return fine.entrySet().stream().max(Map.Entry.comparingByValue())
				.map(e -> data.gemByName(e.getKey())).map(GameData.Gem::code).orElse(null);
	}

	static boolean corpseShaft(JournalEntry entry) {
		String type = entry.shaftType();
		return type != null && !type.equals("FAIR") && !type.equals("LITT");
	}

	// what spawn() counts
	static int spawns(List<SessionSummary> sessions) {
		int count = 0;
		for (SessionSummary session : sessions) {
			for (JournalEntry entry : session.entries()) if (entry.searchMillis() != null) count++;
		}
		return count;
	}

	// vanguard always 1 corpse, littlefoot never extra (research/11 s10)
	private static void corpseRules(List<JournalEntry> entries, Map<NumberId, Tracked> tracked, GameData data, Map<NumberId, Mixed> mixes) {
		int shafts = 0;
		int extra = 0;
		int lapis = 0;
		int corpses = 0;
		for (JournalEntry entry : entries) {
			if (!corpseShaft(entry)) continue;
			shafts++;
			if (entry.extraCorpses() > 0) extra++;
			for (Map.Entry<String, CorpseCount> count : CorpseCounts.of(entry).entrySet()) {
				if (count.getKey().equals(CorpseType.VANGUARD.label())) continue;
				corpses += count.getValue().total();
				if (count.getKey().equals(CorpseType.LAPIS.label())) lapis += count.getValue().total();
			}
		}
		if (shafts > 0) put(tracked, NumberId.EXTRA_CORPSE, mixed(NumberId.EXTRA_CORPSE, (double) extra / shafts, shafts,
				data.start(NumberId.EXTRA_CORPSE.key()), "shafts", mixes));
		if (corpses > 0) put(tracked, NumberId.LAPIS_SHARE, mixed(NumberId.LAPIS_SHARE, (double) lapis / corpses, corpses,
				data.start(NumberId.LAPIS_SHARE.key()), "corpses", mixes));
	}

	// measured since the newest patch (it changed strengths), rest from ur speed
	// a strength keeps its newest LAST_SHAFTS whatever the window, like a layout (your-numbers-design.md 4.4)
	// mining speed back w/ the range ur ticks allow
	private static Speed ticks(List<JournalEntry> mined, List<JournalEntry> everMined, long patchStart, Map<String, Double> typed, GameData data,
			Map<NumberId, Num> out) {
		int strongest = data.strengths().getFirst();
		List<Double> boost = new ArrayList<>();
		Set<Integer> inWindow = new HashSet<>();
		JournalEntry newest = null;
		for (JournalEntry entry : mined) {
			if (entry.enteredAt() < patchStart) continue;
			GameData.Gem gem = data.gem(entry.shaftType());
			if (gem == null || entry.mining().shownTicks() == null) continue;
			inWindow.add(gem.strength());
			if (newest == null || entry.enteredAt() > newest.enteredAt()) newest = entry;
			if (gem.strength() == strongest && entry.mining().boostTicks() != null) boost.add(entry.mining().boostTicks());
		}
		Map<Integer, List<Double>> byStrength = new HashMap<>();
		if (newest != null) {
			for (int i = everMined.size() - 1; i >= 0; i--) {
				JournalEntry entry = everMined.get(i);
				if (entry.enteredAt() < patchStart) break;
				GameData.Gem gem = data.gem(entry.shaftType());
				Double shown = entry.mining().shownTicks();
				if (gem == null || shown == null) continue;
				List<Double> found = byStrength.computeIfAbsent(gem.strength(), s -> new ArrayList<>());
				if (found.size() < Layouts.LAST_SHAFTS) found.add(shown);
			}
		}
		Map<Integer, Double> medians = new HashMap<>();
		byStrength.forEach((strength, found) -> medians.put(strength, Stats.median(found)));
		Range latest = newest == null ? null : Range.of(data.gem(newest.shaftType()).strength(), newest.mining().shownTicks(), data);
		// the window's own strengths, else its newest shaft
		List<Range> window = new ArrayList<>();
		for (int strength : inWindow) {
			Double median = medians.get(strength);
			if (median != null) window.add(Range.of(strength, median, data));
		}
		Range now = Range.overlap(window);
		if (now == null) now = latest;
		Range near = now;
		// older shafts out of reach of the window = old gear
		byStrength.keySet().removeIf(strength -> !inWindow.contains(strength) && !Range.of(strength, medians.get(strength), data).touches(near));
		List<Range> own = new ArrayList<>();
		int basis = 0;
		for (int strength : data.strengths()) {
			Double set = typed.get(YourNumbers.ticksOf(strength).key());
			List<Double> found = byStrength.get(strength);
			if (set != null && Double.isFinite(set)) {
				own.add(Range.of(strength, set, data));
				basis++;
			} else if (found != null) {
				own.add(Range.of(strength, medians.get(strength), data));
				basis += found.size();
			}
		}
		Range range = Range.overlap(own);
		// new gear or a speed buff between shafts
		if (range == null && latest != null) {
			range = latest;
			basis = 1;
		}
		if (range == null && !own.isEmpty()) range = own.getFirst();
		double speed = range == null ? data.start("speed") : range.middle(data);
		for (int strength : data.strengths()) {
			NumberId id = YourNumbers.ticksOf(strength);
			List<Double> found = byStrength.get(strength);
			Tracked mine = found == null ? null : new Tracked(medians.get(strength), found.size(), "shafts");
			Num num = resolve(id, mine, typed, data.ticks(strength, speed), range == null ? Source.START : Source.CALCULATED);
			out.put(id, num);
			if (range == null || num.source() != Source.CALCULATED) continue;
			int fast = data.ticks(strength, range.high());
			// low itself isnt in it
			int slow = data.ticks(strength, range.low() * (1 + 1e-9));
			if (fast != slow) out.put(id, num.withDetail(new Open(fast, slow)));
		}
		Tracked boostTicks = boost.isEmpty() ? null : new Tracked(Stats.median(boost), boost.size(), "shafts");
		out.put(NumberId.BOOST_TICKS, resolve(NumberId.BOOST_TICKS, boostTicks, typed, data.start(NumberId.BOOST_TICKS.key())));
		if (range == null) return new Speed(new Num(speed, Source.START, null, 0, null));
		return new Speed(new Num(speed, Source.CALCULATED, null, basis, "shafts"), range.low(), range.high());
	}

	// speeds over low, up to high. high infinite = min ticks, no top
	record Range(double low, double high) {
		// t not whole (a middle): both counts next to it
		static Range of(int strength, double ticks, GameData data) {
			double factor = strength * data.value("tick_factor");
			double min = data.value("min_ticks");
			double fewest = Math.max(min, Math.floor(ticks));
			double most = Math.max(min, Math.ceil(ticks));
			return new Range(factor / (most + 0.5), fewest <= min ? Double.POSITIVE_INFINITY : factor / (fewest - 0.5));
		}

		// null = none or they dont overlap
		static Range overlap(List<Range> ranges) {
			if (ranges.isEmpty()) return null;
			double low = 0;
			double high = Double.POSITIVE_INFINITY;
			for (Range range : ranges) {
				low = Math.max(low, range.low());
				high = Math.min(high, range.high());
			}
			return low < high ? new Range(low, high) : null;
		}

		boolean touches(Range other) {
			return other != null && low <= other.high() && other.low() <= high;
		}

		// no top: the speed min ticks says, like b4
		double middle(GameData data) {
			double min = data.value("min_ticks");
			return Double.isInfinite(high) ? low * (min + 0.5) / min : (low + high) / 2;
		}
	}

	// avg frozen perfection x share per pt, newest count mined shafts w/ a pet known (oldest first). count 0 = all of them
	// avg not middle: a shaft w/o the golem out counts too
	private static Tracked perCorpse(List<JournalEntry> mined, int count, GameData data) {
		List<JournalEntry> known = mined.stream().filter(e -> e.perfection() != null).toList();
		if (count > 0) known = known.subList(Math.max(0, known.size() - count), known.size());
		if (known.isEmpty()) return null;
		double avg = known.stream().mapToDouble(JournalEntry::perfection).average().orElseThrow();
		return new Tracked(data.sharePerCorpse(avg), known.size(), "shafts");
	}

	// flawed share = base + share per corpse x looted, each shaft its own perfection (golem-pristine-design)
	// unknown = share a corpse for shafts w/o a known pet. never under 0
	static List<Double> bases(List<JournalEntry> mined, GameData data, double unknown) {
		return allGems(mined).stream().map(e -> {
			double each = e.perfection() == null ? unknown : data.sharePerCorpse(e.perfection());
			return Math.max(0, e.flawedShare() - each / 100 * CorpseCounts.looted(CorpseCounts.of(e)));
		}).toList();
	}

	static List<Double> bases(List<JournalEntry> mined, Map<String, Double> typed, GameData data) {
		return bases(mined, data, unknownPet(perCorpse(mined, 0, data), typed, data));
	}

	// older shafts: the pet u turned out to use, else what u typed. tracked first, a typed golem is a what if
	private static double unknownPet(Tracked perCorpse, Map<String, Double> typed, GameData data) {
		if (perCorpse != null) return perCorpse.value();
		return resolve(NumberId.PRISTINE_PER_CORPSE, null, typed, data.sharePerCorpse()).value();
	}

	private static void flawed(List<JournalEntry> mined, Map<String, Double> typed, GameData data, double unknown, Map<NumberId, Num> out) {
		Tracked base = null;
		if (!mined.isEmpty()) {
			List<Double> bases = bases(mined, data, unknown);
			base = new Tracked(Stats.median(bases), bases.size(), "shafts");
		}
		out.put(NumberId.FLAWED, resolve(NumberId.FLAWED, base, typed, data.start(NumberId.FLAWED.key())));
	}

	private static double share(double part, double of) {
		return of <= 0 ? 0 : part / of;
	}

	private static double median(List<JournalEntry> entries, Function<JournalEntry, Double> value) {
		List<Double> found = new ArrayList<>();
		for (JournalEntry entry : entries) {
			Double v = value.apply(entry);
			if (v != null && Double.isFinite(v)) found.add(v);
		}
		return found.isEmpty() ? Double.NaN : Stats.median(found);
	}
}
