package dev.skysurveyor.money;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import dev.skysurveyor.effects.Consumable;
import dev.skysurveyor.settings.MoneySettings;

// what own consumables cost, by session (design 0.30 s5). immutable, any thread
// + vanguard sales (design 0.32 s5), so every place that takes this gets them too
public final class Spend {
	public static final Spend NONE = new Spend(Map.of(), Sales.NONE);

	// coins = cost, negative. null = no price
	public record Use(long at, Consumable consumable, Double coins) {
	}

	// one per consumable, coins null = none of them priced
	public record Line(Consumable consumable, int count, Double coins) {
	}

	private final Map<Long, List<Use>> bySession;
	private final Sales sales;

	private Spend(Map<Long, List<Use>> bySession, Sales sales) {
		this.bySession = bySession;
		this.sales = sales;
	}

	public Spend withSales(Sales more) {
		return more == sales ? this : new Spend(bySession, more);
	}

	public Sales sales() {
		return sales;
	}

	// prices null = none yet, saved ones still count
	public static Spend of(List<ConsumableUse> uses, MoneySettings settings, ShaftValue.Prices prices) {
		if (uses.isEmpty() || PriceRules.dontCount(settings)) return NONE;
		Map<Long, List<Use>> bySession = new HashMap<>();
		for (ConsumableUse use : uses) {
			Consumable consumable = Consumable.byId(use.id());
			if (consumable == null) continue;
			Double each = PriceRules.consumable(consumable, use.price(), use.isSplash(), settings, prices);
			bySession.computeIfAbsent(use.session(), id -> new ArrayList<>()).add(new Use(use.at(), consumable, each == null ? null : 0.0 - each));
		}
		bySession.replaceAll((id, list) -> List.copyOf(list));
		return new Spend(Map.copyOf(bySession), Sales.NONE);
	}

	// in file order
	public List<Use> uses(long session) {
		return bySession.getOrDefault(session, List.of());
	}

	// null = none priced
	public Double coins(long session) {
		return coins(uses(session));
	}

	public Double coins(Collection<Long> sessions) {
		Double coins = null;
		for (long session : sessions) coins = MoneyStats.plus(coins, coins(session));
		return coins;
	}

	public static Double coins(List<Use> uses) {
		Double coins = null;
		for (Use use : uses) coins = MoneyStats.plus(coins, use.coins());
		return coins;
	}

	public List<Line> lines(Collection<Long> sessions) {
		List<Use> all = new ArrayList<>();
		for (long session : sessions) all.addAll(uses(session));
		return lines(all);
	}

	// Consumable order
	public static List<Line> lines(List<Use> uses) {
		Map<Consumable, Line> lines = new EnumMap<>(Consumable.class);
		for (Use use : uses) {
			lines.merge(use.consumable(), new Line(use.consumable(), 1, use.coins()),
					(a, b) -> new Line(a.consumable(), a.count() + 1, MoneyStats.plus(a.coins(), b.coins())));
		}
		return List.copyOf(lines.values());
	}
}
