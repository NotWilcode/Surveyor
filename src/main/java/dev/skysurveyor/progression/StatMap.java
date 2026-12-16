package dev.skysurveyor.progression;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;

import dev.skysurveyor.calc.ColdModel;
import dev.skysurveyor.calc.GameData;
import dev.skysurveyor.calc.NumberId;
import dev.skysurveyor.calc.YourNumbers;
import dev.skysurveyor.calc.YourNumbers.LayoutNum;
import dev.skysurveyor.calc.YourNumbers.Num;
import dev.skysurveyor.journal.GemYield;

// an upgrades stats onto a copy of ur calculator numbers (progression-design.md s4, 4.1)
// same sums as calc-prototype/progression.py apply(), ProgressionTest checks it
public final class StatMap {
	private StatMap() {
	}

	// what the engine needs besides ur numbers (design s4.2). null = from ur numbers
	// carry = break time carries over since skyblock 0.28 (fractional-ticks-proof), else whole ticks
	// fiesta = x on mining fortune. coldShaft = mean cold at ur gem blocks, null = from the cold model
	// gpbTunnel, flawedTunnel, speedTunnel, boostTunnel: while spawning, null = the shafts
	// gemShare = share of coins per spawn thats gems. handShare = spawn time mined by hand, null = 1 - boost
	// boostRate = blocks a sec in boost vs by hand, null = ticks / boost ticks
	// lost = ticks lost between blocks stay (efficiency worked out again), false = efficiency kept (research/19)
	// wholeX = speed gain on the spawn w/ whole ticks (research/19's HAND_X), only when !carry
	public record Context(boolean carry, double fiesta, Double coldShaft, double coldTunnel, Double gpbTunnel, double gemShare, Double handShare,
			Double speedTunnel, double pityBlock, double chance, int boostLevel, double boostGemSpeed, Double flawedTunnel, Double boostTunnel,
			Double boostRate, boolean lost, double wholeX) {
		// starting values come from upgrades.json, see Upgrades.Game.start
		static final Context START = new Context(true, 1, null, 0, null, 1, null, null, 0, 0, 1, 0, null, null, null, true, 0);

		Context withStart(double coldTunnel, double pityBlock, double chance, int boostLevel, double boostGemSpeed) {
			return new Context(carry, fiesta, coldShaft, coldTunnel, gpbTunnel, gemShare, handShare, speedTunnel, pityBlock, chance, boostLevel, boostGemSpeed,
					flawedTunnel, boostTunnel, boostRate, lost, wholeX);
		}

		public Context withBoost(int level, double gemSpeed) {
			return new Context(carry, fiesta, coldShaft, coldTunnel, gpbTunnel, gemShare, handShare, speedTunnel, pityBlock, chance, level, gemSpeed,
					flawedTunnel, boostTunnel, boostRate, lost, wholeX);
		}

		public Context withFiesta(double value) {
			return new Context(carry, value, coldShaft, coldTunnel, gpbTunnel, gemShare, handShare, speedTunnel, pityBlock, chance, boostLevel, boostGemSpeed,
					flawedTunnel, boostTunnel, boostRate, lost, wholeX);
		}

		// what slice 5 tracks
		public Context withTunnel(Double coldShaft, double coldTunnel, Double gpbTunnel, Double handShare, Double speedTunnel, Double boostTunnel,
				Double boostRate) {
			return new Context(carry, fiesta, coldShaft, coldTunnel, gpbTunnel, gemShare, handShare, speedTunnel, pityBlock, chance, boostLevel, boostGemSpeed,
					flawedTunnel, boostTunnel, boostRate, lost, wholeX);
		}

		public Context withTicks(boolean carry, boolean lost, double wholeX) {
			return new Context(carry, fiesta, coldShaft, coldTunnel, gpbTunnel, gemShare, handShare, speedTunnel, pityBlock, chance, boostLevel, boostGemSpeed,
					flawedTunnel, boostTunnel, boostRate, lost, wholeX);
		}
	}

	// shaft side, tunnel side. no prefix = both
	record Sides(Map<String, Double> shaft, Map<String, Double> tunnel) {
		double shaft(String stat) {
			return shaft.getOrDefault(stat, 0.0);
		}

		double tunnel(String stat) {
			return tunnel.getOrDefault(stat, 0.0);
		}
	}

	static Sides split(Map<String, Double> stats) {
		Map<String, Double> shaft = new LinkedHashMap<>();
		Map<String, Double> tunnel = new LinkedHashMap<>();
		stats.forEach((key, x) -> {
			String name = Upgrades.name(key);
			if (!key.startsWith(Upgrades.TUNNEL)) shaft.merge(name, x, Double::sum);
			if (!key.startsWith(Upgrades.SHAFT)) tunnel.merge(name, x, Double::sum);
		});
		return new Sides(shaft, tunnel);
	}

	public static YourNumbers apply(YourNumbers n, Map<String, Double> stats, Context c, Upgrades.Game game, GameData data) {
		Sides s = split(stats);
		Map<NumberId, Double> v = new EnumMap<>(NumberId.class);
		for (NumberId id : NumberId.values()) {
			if (n.num(id) != null) v.put(id, n.get(id));
		}
		Map<NumberId, Double> old = new EnumMap<>(v);
		int strongest = data.strengths().getFirst();
		double minTicks = data.value("min_ticks");

		double coldShaft = c.coldShaft() == null ? meanCold(n) : c.coldShaft();
		// fortune: rough per block = base drops x (1 + fortune / 100), a point is base / 100 rough whatever u have
		// before this upgrades fortune goes in, keep the order
		double gpbTunnel = c.gpbTunnel() == null ? v.get(NumberId.GEMS_PER_BLOCK) : c.gpbTunnel();
		v.put(NumberId.GEMS_PER_BLOCK, v.get(NumberId.GEMS_PER_BLOCK) + game.baseDrops() * fortune(s.shaft(), coldShaft, c) / 100);
		double spawnCoins = v.get(NumberId.COINS_PER_SPAWN) * (1 + c.gemShare() * game.baseDrops() * fortune(s.tunnel(), c.coldTunnel(), c) / 100 / gpbTunnel);
		// pristine = the flawed share, a gem is worth 1 + 79 x it
		double flawedTunnel = c.flawedTunnel() == null ? v.get(NumberId.FLAWED) : c.flawedTunnel();
		double tiers = GemYield.RECIPE - 1;
		spawnCoins *= 1 + c.gemShare() * tiers * s.tunnel("pristine") / 100 / (1 + tiers * flawedTunnel);
		v.put(NumberId.COINS_PER_SPAWN, spawnCoins);
		v.put(NumberId.FLAWED, v.get(NumberId.FLAWED) + s.shaft("pristine") / 100);
		// assumed: 1 point = 1% more spread blocks, the veins cap it
		v.put(NumberId.SPREAD, v.get(NumberId.SPREAD) + s.shaft("gemstone_spread") / 100);
		// cold res: a point = 5 s at the first 150 s pace (ColdModel). cold_saved = cold u dont take (mob hits)
		double exposure = ColdModel.exposure(v.get(NumberId.FREEZE));
		double perPoint = (ColdModel.perCold(1) - ColdModel.perCold(0)) * ColdModel.FREEZE_COLD;
		exposure += perPoint * s.shaft("cold_resistance") + exposure / 100 * s.shaft("cold_saved");
		v.put(NumberId.FREEZE, ColdModel.seconds(exposure));
		v.put(NumberId.CAMPFIRE, ColdModel.campfireSeconds(v.get(NumberId.FREEZE), 1));
		// speed. gem only speed (professional, lapidary) isnt multiplied by the boost
		double ds = s.shaft("mining_speed");
		double dg = s.shaft("gem_speed");
		if (ds != 0 || dg != 0) {
			for (int strength : data.strengths()) {
				NumberId ticks = YourNumbers.ticksOf(strength);
				v.put(ticks, faster(v.get(ticks), strength, ds + dg, c.carry(), minTicks));
			}
			if (v.get(NumberId.BOOST_TICKS) > minTicks) {
				v.put(NumberId.BOOST_TICKS, faster(v.get(NumberId.BOOST_TICKS), strongest, game.boostX(c.boostLevel()) * ds + dg, c.carry(), minTicks));
			}
		}
		// ability: more secs a use, or a shorter cooldown = more of ur time in the boost
		int level = c.boostLevel();
		int up = (int) s.shaft("msb_level");
		double boostTunnel = c.boostTunnel() == null ? v.get(NumberId.BOOST) : c.boostTunnel();
		double boostTunnel2 = boostTunnel;
		double ratio = c.boostRate() == null ? v.get(NumberId.TICKS_4000) / v.get(NumberId.BOOST_TICKS) : c.boostRate();
		if (up != 0 && game.hasLevel(level + up)) {
			double more = game.boostSeconds(level + up) / game.boostSeconds(level);
			boostTunnel2 = Math.min(1, boostTunnel2 * more);
			v.put(NumberId.BOOST, Math.min(1, v.get(NumberId.BOOST) * more));
			if (v.get(NumberId.BOOST_TICKS) > minTicks) {
				// the stat part of ur speed goes from x(level) to x(level + up)
				double stat = (speedOf(strongest, v.get(NumberId.BOOST_TICKS)) - c.boostGemSpeed()) / game.boostX(level);
				v.put(NumberId.BOOST_TICKS, Math.max(minTicks, strongest * 30.0 / (stat * game.boostX(level + up) + c.boostGemSpeed())));
			}
		}
		double cut = s.shaft("cooldown_reduction") / 100;
		if (cut != 0) {
			v.put(NumberId.BOOST, Math.min(1, v.get(NumberId.BOOST) / (1 - cut)));
			boostTunnel2 = Math.min(1, boostTunnel2 / (1 - cut));
		}
		v.put(NumberId.EXTRA_CORPSE, Math.min(1, v.get(NumberId.EXTRA_CORPSE) + s.tunnel("extra_corpse_chance") / 100));

		YourNumbers out = n;
		Map<String, LayoutNum> layouts = n.layouts();
		boolean paceMoved = false;
		for (NumberId id : new NumberId[] {NumberId.TICKS_4000, NumberId.TICKS_3500, NumberId.TICKS_3000, NumberId.TICKS_2500, NumberId.BOOST_TICKS,
				NumberId.BOOST}) {
			if (!v.get(id).equals(old.get(id))) paceMoved = true;
		}
		if (c.lost() && paceMoved) {
			v.put(NumberId.EFFICIENCY, rebase(old.get(NumberId.EFFICIENCY), old, v, strongest, data));
			Map<String, LayoutNum> moved = new LinkedHashMap<>();
			layouts.forEach((id, layout) -> {
				GameData.Layout l = data.layout(id);
				GameData.Gem gem = l == null ? null : data.gem(l.gem());
				if (gem == null) {
					moved.put(id, layout);
					return;
				}
				double eff = rebase(layout.efficiency().value(), old, v, gem.strength(), data);
				moved.put(id, new LayoutNum(with(layout.efficiency(), eff), layout.route(), layout.weight(), layout.seen(), layout.gemShafts(), layout.preset()));
			});
			layouts = moved;
		}
		// spawn time: the same blocks, broken faster by hand
		double spawn = v.get(NumberId.SPAWN);
		double dt = s.tunnel("mining_speed") + s.tunnel("gem_speed");
		if (dt != 0) {
			double hand = c.handShare() == null ? 1 - v.get(NumberId.BOOST) : c.handShare();
			double speed = c.speedTunnel() == null ? speedOf(strongest, old.get(NumberId.TICKS_4000)) : c.speedTunnel();
			double x = c.carry() ? dt / speed : c.wholeX();
			spawn *= 1 - hand * x / (1 + x);
		}
		// more of the spawn in the boost: same blocks at a higher pace
		if (boostTunnel2 != boostTunnel) spawn *= (boostTunnel * ratio + 1 - boostTunnel) / (boostTunnel2 * ratio + 1 - boostTunnel2);
		double chance = s.tunnel("shaft_chance");
		if (chance != 0) spawn *= blocksToPortal(c.chance() + chance / 100, c.pityBlock(), game) / blocksToPortal(c.chance(), c.pityBlock(), game);
		v.put(NumberId.SPAWN, spawn);

		for (Map.Entry<NumberId, Double> e : v.entrySet()) {
			if (!e.getValue().equals(old.get(e.getKey()))) out = out.withNum(e.getKey(), with(n.num(e.getKey()), e.getValue()));
		}
		return out.withLayouts(layouts);
	}

	// mining + per cold x cold, x fiesta, + gemstone
	private static double fortune(Map<String, Double> side, double cold, Context c) {
		return (side.getOrDefault("mining_fortune", 0.0) + side.getOrDefault("fortune_per_cold", 0.0) * cold) * c.fiesta()
				+ side.getOrDefault("gemstone_fortune", 0.0);
	}

	// cold at ur blocks if u mine evenly from setup to the freeze
	static double meanCold(YourNumbers n) {
		double freeze = n.get(NumberId.FREEZE);
		double setup = Math.min(n.get(NumberId.SETUP), freeze);
		double perCold = ColdModel.exposure(freeze) / ColdModel.FREEZE_COLD;
		int steps = 400;
		double sum = 0;
		for (int i = 0; i < steps; i++) sum += ColdModel.exposure(setup + (freeze - setup) * (i + 0.5) / steps) / perCold;
		return sum / steps;
	}

	static double speedOf(int strength, double ticks) {
		return strength * 30.0 / ticks;
	}

	static double faster(double ticks, int strength, double speed, boolean carry, double floor) {
		if (speed == 0) return ticks;
		double raw = strength * 30.0 / (speedOf(strength, ticks) + speed);
		return Math.max(floor, carry ? raw : Math.floor(raw + 0.5));
	}

	// no portal from pity R1 down to R2 has chance (R2 / R1) ^ (chance / pity a block) (wiki + thread)
	static double blocksToPortal(double chance, double pityBlock, Upgrades.Game game) {
		return game.pityFull() / (chance + pityBlock);
	}

	// Layouts.preset w/ one lost ticks number: blocks made vs nonstop ones
	private static double share(Map<NumberId, Double> v, int strength, double lost, GameData data) {
		double t = v.get(YourNumbers.ticksOf(strength));
		double bt = boostTicks(v, strength, data);
		double b = v.get(NumberId.BOOST);
		return (b / (bt + lost) + (1 - b) / (t + lost)) / (b / bt + (1 - b) / t);
	}

	// same as ShaftModel.boostTicks, on the map so rebase doesnt build numbers 60 times
	private static double boostTicks(Map<NumberId, Double> v, int strength, GameData data) {
		int strongest = data.strengths().getFirst();
		double scaled = Math.max(data.value("min_ticks"), Math.floor(v.get(NumberId.BOOST_TICKS) * strength / strongest + 0.5));
		return Math.min(v.get(YourNumbers.ticksOf(strength)), scaled);
	}

	// the lost ticks that give eff at the old ticks, then eff at the new ones
	static double rebase(double eff, Map<NumberId, Double> old, Map<NumberId, Double> now, int strength, GameData data) {
		double lo = 0;
		double hi = 200;
		for (int i = 0; i < 60; i++) {
			double mid = (lo + hi) / 2;
			if (share(old, strength, mid, data) > eff) lo = mid;
			else hi = mid;
		}
		return share(now, strength, lo, data);
	}

	private static Num with(Num num, double value) {
		return new Num(value, num.source(), num.tracked(), num.basis(), num.basisText(), num.detail());
	}
}
