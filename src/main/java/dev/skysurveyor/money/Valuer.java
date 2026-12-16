package dev.skysurveyor.money;

import java.util.List;
import java.util.function.Function;

import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.journal.MiningEntry;

// price input of SessionMoney: a shafts own value + an outside entrys lines
// own = excluded or not, SessionMoney takes those out
public interface Valuer {
	// null = no prices yet
	ShaftValue value(JournalEntry entry);

	// null = no prices yet
	List<ShaftValue.Line> lines(MiningEntry entry);

	// overridden where only the net is kept (hud thread)
	default Double net(JournalEntry entry) {
		return MoneyStats.net(value(entry));
	}

	// rare corpse drops, null = as dropped or none
	default RareDrops rare(JournalEntry entry) {
		ShaftValue value = value(entry);
		return value == null ? null : value.rare();
	}

	default Double total(MiningEntry entry) {
		List<ShaftValue.Line> lines = lines(entry);
		return lines == null ? null : MiningValue.total(lines);
	}

	// same prices w/o bazaar tax. null = no tax line
	default Valuer untaxed() {
		return null;
	}

	// npc only, for wording
	default boolean ironman() {
		return false;
	}

	static Valuer of(Function<JournalEntry, ShaftValue> values, Function<MiningEntry, List<ShaftValue.Line>> lines) {
		return new Valuer() {
			@Override
			public ShaftValue value(JournalEntry entry) {
				return values.apply(entry);
			}

			@Override
			public List<ShaftValue.Line> lines(MiningEntry entry) {
				return lines.apply(entry);
			}
		};
	}

	// nets only: a worth yes, a breakdown no
	static Valuer ofNets(Function<JournalEntry, Double> nets, Function<MiningEntry, Double> totals) {
		return ofNets(nets, entry -> null, totals);
	}

	static Valuer ofNets(Function<JournalEntry, Double> nets, Function<JournalEntry, RareDrops> rares, Function<MiningEntry, Double> totals) {
		return new Valuer() {
			@Override
			public ShaftValue value(JournalEntry entry) {
				throw new IllegalStateException("nets only");
			}

			@Override
			public List<ShaftValue.Line> lines(MiningEntry entry) {
				throw new IllegalStateException("nets only");
			}

			@Override
			public Double net(JournalEntry entry) {
				return nets.apply(entry);
			}

			@Override
			public RareDrops rare(JournalEntry entry) {
				return rares.apply(entry);
			}

			@Override
			public Double total(MiningEntry entry) {
				return totals.apply(entry);
			}
		};
	}
}
