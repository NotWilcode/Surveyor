package dev.skysurveyor.progression;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import dev.skysurveyor.calc.NumberId;
import dev.skysurveyor.calc.YourNumbers;
import dev.skysurveyor.money.ItemIds;
import dev.skysurveyor.progression.Upgrades.Part;
import dev.skysurveyor.progression.Upgrades.Tier;
import dev.skysurveyor.progression.Upgrades.Upgrade;
import dev.skysurveyor.progression.Valued.Have;

// the progression tab's rows (design s2, s8, s10). plain java, the worker runs it
public final class ProgressionList {
	// display choice (design s10): paybacks within 15% are the same to the model
	static final double SAME = 0.15;
	private static final Set<String> GROUPS = Set.of("Armor", "Tool", "Equipment", "Accessory", "Pet", "Pet Item", "Deployable");

	private ProgressionList() {
	}

	// what the build reads. shaft + tunnels = Owned answers per upgrade id, base = whats where it goes (shaft side)
	// names: item id -> name, rarities: item id -> COMMON .. DIVINE, owned: upgrade id -> item id seen there
	// goal null = none, its row shows the goal's tier. running = effects/Consumable ids the timers run now
	// trees = hotm trees per place for the powder list, NONE = menu never read
	// other: upgrade id -> ur item the file has no stats for, for the UNKNOWN ones
	// shares = UsedShare: effect id -> part of the measured blocks it was on. not in = not known, running stands in
	// pets: pet row id -> another pet thats out where it goes. the row is counted from no pet, so it gets a ?
	public record Input(Valued.Player player, Upgrades all, Map<String, Owned.Answer> shaft, Map<String, Owned.Answer> tunnels,
			Map<String, Owned.Base> base, UpgradePrices prices, Function<String, String> names, Function<String, String> rarities,
			Map<String, String> owned, Goal goal, Set<String> running, Gear.Trees trees, Map<String, String> other, Map<String, Double> shares,
			Map<String, String> pets) {
		public Input(Valued.Player player, Upgrades all, Map<String, Owned.Answer> shaft, Map<String, Owned.Answer> tunnels,
				Map<String, Owned.Base> base, UpgradePrices prices, Function<String, String> names, Function<String, String> rarities,
				Map<String, String> owned, Goal goal, Set<String> running, Gear.Trees trees, Map<String, String> other, Map<String, Double> shares) {
			this(player, all, shaft, tunnels, base, prices, names, rarities, owned, goal, running, trees, other, shares, Map.of());
		}

		public Input(Valued.Player player, Upgrades all, Map<String, Owned.Answer> shaft, Map<String, Owned.Answer> tunnels,
				Map<String, Owned.Base> base, UpgradePrices prices, Function<String, String> names, Function<String, String> rarities,
				Map<String, String> owned, Goal goal, Set<String> running, Gear.Trees trees, Map<String, String> other) {
			this(player, all, shaft, tunnels, base, prices, names, rarities, owned, goal, running, trees, other, Map.of());
		}

		public Input(Valued.Player player, Upgrades all, Map<String, Owned.Answer> shaft, Map<String, Owned.Answer> tunnels,
				Map<String, Owned.Base> base, UpgradePrices prices, Function<String, String> names, Function<String, String> rarities,
				Map<String, String> owned, Goal goal, Set<String> running, Gear.Trees trees) {
			this(player, all, shaft, tunnels, base, prices, names, rarities, owned, goal, running, trees, Map.of());
		}

		public Input(Valued.Player player, Upgrades all, Map<String, Owned.Answer> shaft, Map<String, Owned.Answer> tunnels,
				Map<String, Owned.Base> base, UpgradePrices prices, Function<String, String> names, Function<String, String> rarities,
				Map<String, String> owned, Goal goal, Set<String> running) {
			this(player, all, shaft, tunnels, base, prices, names, rarities, owned, goal, running, Gear.Trees.NONE);
		}

		public Input(Valued.Player player, Upgrades all, Map<String, Owned.Answer> shaft, Map<String, Owned.Answer> tunnels,
				Map<String, Owned.Base> base, UpgradePrices prices, Function<String, String> names, Function<String, String> rarities,
				Map<String, String> owned, Goal goal) {
			this(player, all, shaft, tunnels, base, prices, names, rarities, owned, goal, Set.of());
		}

		public Input(Valued.Player player, Upgrades all, Map<String, Owned.Answer> shaft, Map<String, Owned.Answer> tunnels,
				Map<String, Owned.Base> base, UpgradePrices prices, Function<String, String> names, Function<String, String> rarities,
				Map<String, String> owned) {
			this(player, all, shaft, tunnels, base, prices, names, rarities, owned, null);
		}
	}

	// one item in a price. coins null = no price
	public record PricePart(String id, String name, double count, Double coins) {
		public String icon() {
			return iconOf(id);
		}

		// what the stand-in is picked by
		public String iconName() {
			return id != null && id.startsWith("ENCHANTMENT_") ? BOOK_NAME : name;
		}
	}

	// your numbers that move, formatted
	public record Change(String name, String from, String to) {
	}

	// a row u can click
	public interface Picked {
		String id();
	}

	// what Row + Plain share
	public interface UpgradeRow extends Picked {
		Upgrade upgrade();

		String name();

		String where();

		String icon();

		String iconName();
	}

	// why = the ? hover, null = no ?. sameAs = id of the row w/ about the same payback (top row only)
	// marked = the player said it. rarity of the icons item, null = not known
	// unseen = no menu showed it yet, so u may have it
	// bundle = the rows bought together to cross a step, empty = one upgrade. key = a bundles own id, null = the upgrades
	public record Row(Upgrade upgrade, int tier, String name, String where, String icon, String iconName, String rarity, Valued valued, List<PricePart> parts,
			boolean from, List<Change> changes, String why, String sameAs, boolean marked, boolean unseen, List<Row> bundle, String key) implements UpgradeRow {
		public Row(Upgrade upgrade, int tier, String name, String where, String icon, String iconName, String rarity, Valued valued, List<PricePart> parts,
				boolean from, List<Change> changes, String why, String sameAs, boolean marked, boolean unseen) {
			this(upgrade, tier, name, where, icon, iconName, rarity, valued, parts, from, changes, why, sameAs, marked, unseen, List.of(), null);
		}

		@Override
		public String id() {
			return key != null ? key : upgrade.id();
		}

		public boolean isBundle() {
			return !bundle.isEmpty();
		}

		// the heart of the mountain tier it needs, 0 = none
		public int hotm() {
			return isBundle() ? bundle.stream().mapToInt(Row::hotm).max().orElse(0) : upgrade.tiers().get(tier).hotm();
		}

		public boolean priced() {
			return valued.price() != null;
		}
	}

	// a consumable (design 8.2). valued.gain = always on against never on / h, cost = price / hours it lasts, net = gain - cost
	// running = its timer runs now, for the Active mark
	public record UseRow(Upgrades.Use use, String icon, String iconName, String rarity, Valued valued, double cost, double net, boolean running,
			List<PricePart> parts, List<Change> changes) implements Picked {
		@Override
		public String id() {
			return use.id();
		}

		public String name() {
			return use.name();
		}
	}

	// a fold row. tier -1 = nothing there yet
	public record Plain(Upgrade upgrade, int tier, String name, String where, String icon, String iconName, boolean marked) implements UpgradeRow {
		@Override
		public String id() {
			return upgrade.id();
		}
	}

	// a row that cant be valued: item = whats there instead, the file has no stats for it
	public record Blocked(Plain row, String item) {
	}

	// key = the chip, stats = what it holds, point = 1 point of the first adds, coins/h
	public record Chip(String key, String name, List<String> stats, double point) {
	}

	// a by-stat row. perPoint null = no price
	public record StatRow(Row row, double points, Double perPoint, double gain) {
	}

	// a buy in the order: row valued on top of the ones b4 it, then = coins/h after it, spent = coins up to and w/ it
	public record PlanStep(Row row, double then, double spent, Have from) {
	}

	// leftOut = upgrades w/ something there the file has no stats for
	// plan = the buy order (rework design s3), best per coin first, each on top of the ones b4
	// uses = consumables, the most net / h first. perks = hotm, the most per 1M powder first. perksSeen = the menu was read
	public record Result(double now, List<Row> list, List<Row> notWorth, List<Row> noPrice, List<Plain> notSeen, List<Plain> owned,
			List<Chip> chips, List<Blocked> leftOut, boolean prices, List<UseRow> uses, List<PowderList.PerkRow> perks, boolean perksSeen,
			List<PlanStep> plan, Double goalPrice) {
		public static final Result EMPTY = new Result(0, List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), false, List.of(),
				List.of(), true, List.of(), null);

		public PowderList.PerkRow perk(String id) {
			for (PowderList.PerkRow p : perks) {
				if (p.id().equals(id)) return p;
			}
			return null;
		}

		public UseRow use(String id) {
			for (UseRow u : uses) {
				if (u.id().equals(id)) return u;
			}
			return null;
		}

		// a row anywhere, null = none
		public Row row(String id) {
			for (List<Row> rows : List.of(list, notWorth, noPrice)) {
				for (Row r : rows) {
					if (r.id().equals(id)) return r;
				}
			}
			return null;
		}

		public Plain plain(String id) {
			for (List<Plain> rows : List.of(notSeen, owned)) {
				for (Plain p : rows) {
					if (p.id().equals(id)) return p;
				}
			}
			Blocked b = blocked(id);
			return b == null ? null : b.row();
		}

		public Blocked blocked(String id) {
			for (Blocked b : leftOut) {
				if (b.row().id().equals(id)) return b;
			}
			return null;
		}
	}

	// design s15 chips. per cold isnt a fortune point, so not in Fortune
	public static final List<Chip> CHIPS = List.of(new Chip("pristine", "Pristine", List.of("pristine"), 0),
			new Chip("fortune", "Fortune", List.of("mining_fortune", "gemstone_fortune"), 0),
			new Chip("speed", "Speed", List.of("mining_speed", "gem_speed"), 0),
			new Chip("cooldown", "Cooldown", List.of("cooldown_reduction"), 0),
			new Chip("cold", "Cold Resistance", List.of("cold_resistance"), 0));

	// display choice: how far the buy order looks
	static final int PLAN_STEPS = 15;
	// rungs that get skipped again dont count
	private static final int PLAN_SPARE = 10;
	// display choice: nobody buys one to replace it this soon
	static final double PLAN_KEEP_HOURS = 1;
	// levels of a ladder count as looks, not steps
	static final int PLAN_LOOKS = 90;
	// display choice: a buy that takes longer to pay back is in the list, never in the order (nick 12-15)
	static final double PLAN_MAX_HOURS = 1000;

	// a row that can be valued. pin = the goals tier, -1 = none. why = whats there isnt in the file, so its not taken off
	// needs = the piece it goes on isnt there: only once the order bought that one, null = its there
	// top = Answer.top, a pet u own is never a buy
	private record Eligible(Upgrade u, boolean marked, int pin, boolean unseen, String why, Upgrade needs, int top) {
		// in the list, never in the order: nicks wisp sat in an unread page and 4 lanterns were his whole order (12-15)
		boolean maybe() {
			return unseen;
		}
	}

	// where the buy order stands: the player as valued now + what was bought on top of what was seen
	private record Buys(Valued.Player player, Map<String, Have> bought) {
		Have shaft(Input in, String id) {
			Have h = bought.get(id);
			return h != null ? h : gem(in, in.shaft(), id);
		}

		Have tunnels(Input in, String id) {
			Have h = bought.get(id);
			return h != null ? h : gem(in, in.tunnels(), id);
		}

		private Have gem(Input in, Map<String, Owned.Answer> answers, String id) {
			Upgrade u = in.all().get(id);
			return u != null && drill(u) ? onDrill(in, answers, u) : inAccessory(in.all(), answers, bought, id);
		}

		// at the drills rarity, a marked drill or recomb counts too
		private Have onDrill(Input in, Map<String, Owned.Answer> answers, Upgrade u) {
			Have h = answer(answers, u.id()).have();
			Upgrade on = piece(in.all(), u);
			if (on == null || u.on().rarity().isEmpty()) return h;
			Function<String, Have> mine = id -> bought.getOrDefault(id, answer(answers, id).have());
			int rarity = rarity(u, on, mine.apply(on.id()));
			if (rarity < 0) return h;
			if (recombed(in.all(), on, mine)) rarity++;
			return atRarity(u, h, rarity);
		}

		boolean has(Input in, String id) {
			Have h = bought.get(id);
			return h != null ? h.tier() >= 0 : answer(in.shaft(), id).state() == Owned.State.HAS;
		}
	}

	// one upgrade at a tier. gain = on top of the buys so far, coins/h
	private record Pick(Eligible e, Have have, int tier, Map<String, Double> step, Double price, double gain) {
	}

	// one buy: an upgrade, or a few that cross a step together (rule != null, target = the total they reach)
	private record Cand(List<Pick> picks, Map<String, Double> step, Double price, double gain, Rules.Rule rule, double target) {
		double perCoin() {
			return price == null ? 0 : price <= 0 ? Double.MAX_VALUE : gain / price;
		}

		boolean tooLong() {
			return price != null && gain > 0 && price / gain > PLAN_MAX_HOURS;
		}
	}

	public static Result build(Input in) {
		List<Row> list = new ArrayList<>();
		List<Row> notWorth = new ArrayList<>();
		List<Row> noPrice = new ArrayList<>();
		List<Plain> notSeen = new ArrayList<>();
		List<Plain> owned = new ArrayList<>();
		List<Blocked> leftOut = new ArrayList<>();
		List<Eligible> eligible = new ArrayList<>();
		for (Upgrade u : in.all().list()) {
			Owned.Answer a = answer(in.shaft(), u.id());
			boolean marked = "mark".equals(a.from());
			int last = u.tiers().size() - 1;
			if (a.state() == Owned.State.HAS) owned.add(plain(u, a.have().tier(), in, marked));
			boolean unseen = a.state() == Owned.State.NOT_SEEN;
			boolean partly = a.partly();
			Upgrade on = own(u) ? null : piece(in.all(), u);
			// u dont have the helmet: its gems only once the order bought one
			if (on != null && a.state() != Owned.State.HAS && answer(in.shaft(), on.id()).state() == Owned.State.NONE) {
				eligible.add(new Eligible(u, marked, -1, false, null, on, -1));
				continue;
			}
			// a gem on a helmet nobody saw: the helmet is the row
			if (unseen && !own(u)) {
				notSeen.add(plain(u, -1, in, false));
				continue;
			}
			// a top pet under its level still has levels to go
			if (a.state() == Owned.State.HAS && a.have().tier() >= last && !growing(u, a.have())) {
				// jaded on ur sorrow: the divans after it comes without
				if (on != null && worn(u)) eligible.add(new Eligible(u, marked, -1, false, null, on, -1));
				continue;
			}
			String why = null;
			Upgrade needs = null;
			if (!marked && !unseen && !partly) {
				Owned.Base base = in.base().getOrDefault(u.id(), Owned.Base.OK);
				if (base == Owned.Base.MISSING) {
					needs = on;
					if (needs == null) continue;
				}
				if (base == Owned.Base.UNKNOWN) {
					String item = in.other().get(u.id());
					// a gem drill: most of it is its gem slots
					if (u.on().item() && "drill".equals(u.on().slot())) {
						leftOut.add(new Blocked(plain(u, -1, in, false), item));
						continue;
					}
					why = item == null ? "What's there now isn't taken off" : u.on().item() ? "Your " + item + " counts as no mining stats"
							: "What's on your " + item + " now isn't taken off";
				}
			}
			int pin = in.goal() != null && in.goal().id().equals(u.id()) && in.goal().tier() > a.highest() ? in.goal().tier() : -1;
			eligible.add(new Eligible(u, marked, pin, unseen || partly, why, needs, a.top()));
		}
		Buys start = new Buys(in.player(), Map.of());
		List<Cand> cands = cands(in, eligible, start);
		for (Cand c : cands) {
			Row row = row(c, in, start);
			// only a loss is not worth it, slow ones stay in (nick 12-15: some just max their stats)
			if (row.valued().gain() < 0) notWorth.add(row);
			// no item prices yet: gains only, coin-only rows too
			else if (!row.priced() || in.prices().isEmpty()) noPrice.add(row);
			else list.add(row);
		}
		// free = on top
		list.sort(Comparator.comparingDouble((Row r) -> r.valued().perMillion() != null ? r.valued().perMillion() : r.valued().gain() > 0 ? Double.MAX_VALUE : 0)
				.thenComparingDouble(r -> r.valued().gain()).reversed());
		noPrice.sort(Comparator.comparingDouble((Row r) -> r.valued().gain()).reversed());
		notWorth.sort(Comparator.comparingDouble((Row r) -> r.valued().gain()).reversed());
		if (list.size() >= 2) list.set(0, same(list.get(0), list.get(1)));
		return new Result(in.player().leaving(), List.copyOf(list), List.copyOf(notWorth), List.copyOf(noPrice), List.copyOf(notSeen),
				List.copyOf(owned), chips(in.player(), list), List.copyOf(leftOut), !in.prices().isEmpty(), uses(in),
				PowderList.build(in.player(), in.all(), in.trees()), in.trees().shaft() != null, in.prices().isEmpty() ? List.of() : plan(in, eligible, start, cands),
				goalPrice(in));
	}

	// the goals price from the tier u had when setting it (Goal.from), at todays prices. null = no goal or no price
	// a level bought on the way stays in: its coins are in made too, so the bar doesnt jump ahead
	static Double goalPrice(Input in) {
		Goal g = in.goal();
		Upgrade u = g == null ? null : in.all().get(g.id());
		// a newer upgrade file can have fewer tiers
		if (u == null || g.tier() < 0 || g.tier() >= u.tiers().size()) return null;
		Owned.Answer a = answer(in.shaft(), g.id());
		Have now = a.have();
		if (a.highest() >= g.tier()) return null;
		Have from = now;
		// a forged ladder too, a drill made on the way stays in
		if ((u.steps() || u.forgedUp(g.from(), g.tier())) && g.from() != Goal.UNKNOWN && g.from() < now.tier()) from = new Have(g.from(), now.rarity(), now.unlocked(), null);
		if (carries(u, g.tier()) && g.gems() != null) {
			from = g.from() < 0 ? Have.NONE : new Have(g.from());
			Map<String, Integer> with = u.tiers().get(g.tier()).comesWith();
			return Valued.price(u, g.tier(), from, in.prices().prices(),
					paid(in, u, g.tier(), from, id -> g.gems().contains(id) ? new Have(with.get(id)) : Have.NONE), false);
		}
		return price(u, g.tier(), from, in, new Buys(in.player(), Map.of()));
	}

	private static List<Cand> cands(Input in, List<Eligible> eligible, Buys now) {
		List<Cand> singles = singles(in, eligible, now);
		List<Cand> out = new ArrayList<>(singles);
		out.addAll(bundles(in, eligible, now, singles));
		return out;
	}

	// every upgrade that can be valued now, at its best tier
	private static List<Cand> singles(Input in, List<Eligible> eligible, Buys now) {
		List<Cand> out = new ArrayList<>();
		for (Eligible e : eligible) {
			if (!required(e.u(), in, now) || !there(e, now)) continue;
			Pick p = pick(e, in, now);
			if (p != null) out.add(new Cand(List.of(p), p.step(), p.price(), p.gain(), null, 0));
		}
		return out;
	}

	// a planned buy b4 its valued: which tiers, and the rule + total a bundle reaches
	private record Spec(List<Eligible> who, List<Integer> tiers, Rules.Rule rule, double target) {
		boolean ladder() {
			return rule == null && who.getFirst().u().steps();
		}
	}

	// the buy order: the best per coin, bought, then everything valued again on top of it
	// ends when nothing left pays back inside the 1,000 h. first = the cands at start
	private static List<PlanStep> plan(Input in, List<Eligible> eligible, Buys start, List<Cand> first) {
		List<Spec> specs = new ArrayList<>();
		Buys now = start;
		for (int i = 0; i < PLAN_LOOKS; i++) {
			Cand best = null;
			for (Cand c : i == 0 ? first : cands(in, eligible, now)) {
				if (c.price() == null || c.gain() <= 0 || c.tooLong()) continue;
				// a drill swap is a way to play, not a buy
				// a lvl 1 listing isnt the lvl 100 pet its valued as
				if (c.picks().stream().anyMatch(p -> p.e().u().swap() || p.e().maybe() || from(p.e().u(), p.tier(), in.prices()))) continue;
				if (best == null || c.perCoin() > best.perCoin()) best = c;
			}
			if (best == null) break;
			Spec spec = new Spec(best.picks().stream().map(Pick::e).toList(), best.picks().stream().map(Pick::tier).toList(), best.rule(), best.target());
			if (!join(specs, spec)) {
				if (specs.size() >= PLAN_STEPS + PLAN_SPARE) break;
				specs.add(spec);
			}
			now = after(in, now, best);
		}
		List<PlanStep> out = replay(in, specs, start);
		for (int i = wasted(in, specs, out, start); i >= 0; i = wasted(in, specs, out, start)) {
			specs.remove(i);
			out = replay(in, specs, start);
		}
		return List.copyOf(out.size() > PLAN_STEPS ? out.subList(0, PLAN_STEPS) : out);
	}

	// the first buy a later one replaces b4 it earned back what it costs extra, -1 = none
	// flowstate i then iii: straight to iii. a pet sells for what it cost, so epic then legendary stays
	private static int wasted(Input in, List<Spec> specs, List<PlanStep> steps, Buys start) {
		for (int i = 0; i < specs.size(); i++) {
			Spec low = specs.get(i);
			Upgrade u = low.who().getFirst().u();
			if (low.rule() != null || u.steps()) continue;
			double hours = 0;
			for (int j = i + 1; j < specs.size(); j++) {
				Valued v = steps.get(j).row().valued();
				hours += v.price() / Math.max(1, steps.get(j - 1).then());
				if (specs.get(j).rule() != null || specs.get(j).who().getFirst().u() != u) continue;
				Valued first = steps.get(i).row().valued();
				Have have = steps.get(i).from();
				int to = specs.get(j).tiers().getFirst();
				Double direct = price(u, to, have, in, start);
				double extra = direct == null ? 0 : first.price() + v.price() - direct;
				if (extra > 0 && (hours < PLAN_KEEP_HOURS || first.gain() * hours < extra)) return i;
				break;
			}
		}
		return -1;
	}

	// valued again in the order shown, a joined ladder moved up
	private static List<PlanStep> replay(Input in, List<Spec> specs, Buys start) {
		List<PlanStep> out = new ArrayList<>();
		Buys now = start;
		double spent = 0;
		for (java.util.Iterator<Spec> it = specs.iterator(); it.hasNext();) {
			Spec spec = it.next();
			Buys at = now;
			// jaded on a sorrow the order skipped
			if (!spec.who().stream().allMatch(e -> there(e, at) && required(e.u(), in, at))) {
				it.remove();
				continue;
			}
			List<Pick> picks = new ArrayList<>();
			Map<String, Double> all = new LinkedHashMap<>();
			double price = 0;
			boolean priced = true;
			for (int k = 0; k < spec.who().size(); k++) {
				Eligible e = spec.who().get(k);
				Have have = have(e, in, at);
				Map<String, Double> step = step(e, spec.tiers().get(k), in, at);
				Double cost = price(e.u(), spec.tiers().get(k), have, in, at);
				if (cost == null) priced = false;
				else price += cost;
				picks.add(new Pick(e, have, spec.tiers().get(k), step, cost, at.player().gain(step)));
				all = Valued.merge(all, step);
			}
			if (!priced) {
				it.remove();
				continue;
			}
			Cand cand = new Cand(List.copyOf(picks), all, price, at.player().gain(all), spec.rule(), spec.target());
			Row row = row(cand, in, at);
			now = after(in, at, cand);
			spent += price;
			out.add(new PlanStep(row, now.player().leaving(), spent, picks.getFirst().have()));
		}
		return out;
	}

	// more levels of a ladder thats in the order already read as one buy: wumpa i .. x = one row at the first ones place
	// not across a bundle that holds the same ladder, its tier would be passed
	private static boolean join(List<Spec> specs, Spec next) {
		if (!next.ladder()) return false;
		Upgrade u = next.who().getFirst().u();
		for (int i = specs.size() - 1; i >= 0; i--) {
			Spec s = specs.get(i);
			// efficiency v is free, x isnt
			if (s.who().getFirst().u() == u && free(u.tiers().get(s.tiers().getFirst()))) return false;
			if (s.rule() != null && s.who().stream().anyMatch(e -> e.u() == u)) return false;
			if (s.rule() == null && s.who().getFirst().u() == u) {
				specs.set(i, new Spec(s.who(), next.tiers(), null, 0));
				return true;
			}
		}
		return false;
	}

	private static boolean free(Tier tier) {
		return !tier.buy().isEmpty() && tier.buy().stream().allMatch(p -> p.kind() == Part.Kind.COINS && p.count() == 0);
	}

	private static Buys after(Input in, Buys now, Cand bought) {
		Map<String, Have> have = new LinkedHashMap<>(now.bought());
		for (Pick p : bought.picks()) {
			Upgrade u = p.e().u();
			// another piece: whats on the old one stays on it
			for (Upgrade on : onOld(in, u, p.tier(), id -> now.shaft(in, id))) have.put(on.id(), Have.NONE);
			for (Upgrade on : onOld(in, u, p.tier(), id -> now.tunnels(in, id))) have.put(on.id(), Have.NONE);
			// divans comes w/ the topaz in its price
			if (carries(u, p.tier())) have.putAll(gems(in, u, p.tier(), id -> now.shaft(in, id)));
			else if (keeps(u, p.have().tier(), p.tier())) have.putAll(moved(in, u, p.tier(), id -> now.shaft(in, id)));
			else u.tiers().get(p.tier()).comesWith().forEach((id, tier) -> have.put(id, new Have(tier)));
			have.put(u.id(), new Have(p.tier(), p.have().rarity(), true, null));
			// a recomb: the rows it bumps are a rarity up from here
			for (String id : u.boosts()) {
				Upgrade row = in.all().get(id);
				if (row == null) continue;
				Have h = now.shaft(in, id);
				// no rarity map: 1 = recombobulated
				int rarity = h.rarity() >= 0 ? h.rarity() + 1 : row.on().rarity().isEmpty() ? 1 : recombed(in, now, row);
				have.put(id, new Have(h.tier(), rarity, h.unlocked(), h.stats()));
			}
		}
		return new Buys(now.player().after(bought.step()), have);
	}

	// the cheapest set that reaches a rules next step, when no part gets there alone (rework design s3)
	private static List<Cand> bundles(Input in, List<Eligible> eligible, Buys now, List<Cand> singles) {
		List<Cand> out = new ArrayList<>();
		Rules.State state = now.player().rules();
		for (Rules.Rule rule : state.rules()) {
			Double need = state.missing(rule);
			if (need == null) continue;
			// per upgrade: every tier above urs that adds points and has a price
			List<List<Pick>> groups = new ArrayList<>();
			for (Eligible e : eligible) {
				if (e.u().swap() || e.maybe() || !e.u().boosts().isEmpty() || !required(e.u(), in, now) || !there(e, now)) continue;
				List<Pick> options = new ArrayList<>();
				Have have = have(e, in, now);
				int first = Math.max(0, Math.max(have.tier(), e.top()) + 1);
				int last = oneStep(e.u()) ? Math.min(first, e.u().tiers().size() - 1) : e.u().tiers().size() - 1;
				for (int t = first; t <= last; t++) {
					Map<String, Double> step = step(e, t, in, now);
					Double price = price(e.u(), t, have, in, now);
					// a lvl 1 pet price, the order skips those
					if (price == null || from(e.u(), t, in.prices()) || Rules.delta(step, rule.of(), rule.side()) <= 0) continue;
					options.add(new Pick(e, have, t, step, price, 0));
				}
				if (!options.isEmpty()) groups.add(options);
			}
			List<Pick> set = cheapest(groups, rule, need);
			if (set == null || set.isEmpty()) continue;
			if (set.size() == 1) {
				// the list has that row already
				Pick only = set.getFirst();
				if (singles.stream().anyMatch(c -> c.picks().getFirst().e().u() == only.e().u() && c.picks().getFirst().tier() == only.tier())) continue;
			}
			Map<String, Double> step = new LinkedHashMap<>();
			double price = 0;
			for (Pick p : set) {
				step = Valued.merge(step, p.step());
				price += p.price();
			}
			// only when the step is what makes it: more from the rules than its parts get alone
			double together = total(Rules.derived(step, state));
			double alone = 0;
			for (Pick p : set) alone += total(Rules.derived(p.step(), state));
			if (set.size() > 1 && together <= alone + 1e-9) continue;
			Double total = state.total(rule.total());
			out.add(new Cand(List.copyOf(set), step, price, now.player().gain(step), rule, total == null ? 0 : total + need));
		}
		return out;
	}

	private static double total(Map<String, Double> stats) {
		double sum = 0;
		for (double x : stats.values()) sum += x;
		return sum;
	}

	// one option a group at most, points >= need, least coins. null = cant get there
	// points in hundredths so 0.4 + 0.5 adds up
	private static List<Pick> cheapest(List<List<Pick>> groups, Rules.Rule rule, double need) {
		int goal = (int) Math.ceil(need * 100 - 1e-6);
		if (goal <= 0) return null;
		double[] cost = new double[goal + 1];
		java.util.Arrays.fill(cost, Double.MAX_VALUE);
		cost[0] = 0;
		// which option of group g got to j and from where, -1 = none
		int[][] took = new int[groups.size()][goal + 1];
		for (int g = 0; g < groups.size(); g++) {
			java.util.Arrays.fill(took[g], -1);
			double[] next = cost.clone();
			List<Pick> options = groups.get(g);
			for (int o = 0; o < options.size(); o++) {
				Pick p = options.get(o);
				int points = (int) Math.round(Rules.delta(p.step(), rule.of(), rule.side()) * 100);
				for (int j = 0; j <= goal; j++) {
					if (cost[j] == Double.MAX_VALUE) continue;
					int to = Math.min(goal, j + points);
					if (cost[j] + p.price() < next[to]) {
						next[to] = cost[j] + p.price();
						took[g][to] = o * (goal + 1) + j;
					}
				}
			}
			cost = next;
		}
		if (cost[goal] == Double.MAX_VALUE) return null;
		List<Pick> out = new ArrayList<>();
		int j = goal;
		for (int g = groups.size() - 1; g >= 0; g--) {
			int t = took[g][j];
			if (t < 0) continue;
			out.add(groups.get(g).get(t / (goal + 1)));
			j = t % (goal + 1);
		}
		return out.reversed();
	}

	// consumables, the most net / h first. no price = left out, a cost / h w/o one would be wrong
	// an hour = an hour of the loop: assumes u mine while it runs, the timers count on all of skyblock
	static List<UseRow> uses(Input in) {
		List<UseRow> out = new ArrayList<>();
		for (Upgrades.Use u : in.all().uses()) {
			Double price = usePrice(u, in.prices().prices());
			if (price == null || !(u.minutes() > 0)) continue;
			boolean running = u.effect() != null && in.running().contains(u.effect());
			// ur numbers have it for the part of the measured shafts it was on. no shaft knows = on now is all we have
			Double share = u.effect() == null ? null : in.shares().get(u.effect());
			Valued.Player off = in.player().off(u.stats(), share != null ? share : running ? 1 : 0);
			Valued v = Valued.of(off, u.stats(), price);
			List<Change> changes = changes(off.numbers(), off.with(u.stats()));
			double cost = price / (u.minutes() / 60);
			String icon = u.item();
			out.add(new UseRow(u, icon, iconName(in.names(), icon, u.name()), icon == null ? null : in.rarities().apply(icon), v, cost, v.gain() - cost, running,
					useParts(u, in), changes));
		}
		out.sort(Comparator.comparingDouble(UseRow::net).reversed());
		return List.copyOf(out);
	}

	// npc price, else the parts (nick 12-14: npc ones have no market price) over what they make. null = none
	public static Double usePrice(Upgrades.Use u, Map<String, Double> prices) {
		if (u.shop() != null) return u.shop();
		Double parts = Valued.sum(u.buy(), prices);
		return parts == null ? null : Double.valueOf(parts / u.makes());
	}

	// brewed: the parts. one item or the npc: none
	private static List<PricePart> useParts(Upgrades.Use u, Input in) {
		Map<String, Double> prices = in.prices().prices();
		Double buy = Valued.sum(u.buy(), prices);
		if (buy == null || u.shop() != null) return List.of();
		Map<String, double[]> counts = new LinkedHashMap<>();
		add(u.buy(), counts);
		List<PricePart> out = new ArrayList<>();
		counts.forEach((key, c) -> {
			Double each = prices.get(key);
			out.add(new PricePart(key, partName(in.names(), base(key)), c[0], each == null ? null : each * c[0]));
		});
		if (out.size() == 1 && out.getFirst().count() == 1 && u.makes() == 1) return List.of();
		return List.copyOf(out);
	}

	private static Owned.Answer answer(Map<String, Owned.Answer> answers, String id) {
		Owned.Answer a = answers.get(id);
		return a == null ? Owned.Answer.NOT_SEEN : a;
	}

	// a pet item w/o the pet. an id not in the file (the golem) counts as had
	private static boolean required(Upgrade u, Input in, Buys now) {
		for (String id : u.requires()) {
			if (in.all().get(id) == null) continue;
			if (!now.has(in, id)) return false;
		}
		return true;
	}

	// a thing of its own, not something on another item
	private static boolean own(Upgrade u) {
		return u.on().item() || u.on().pet() != null || u.on().typed() != null;
	}

	// a pet under its level. held = a pet item, no level
	private static boolean growing(Upgrade u, Have have) {
		return u.on().pet() != null && have.tier() >= 0 && have.stats() != null && u.tiers().get(have.tier()).held() == null;
	}

	// the item row whose piece this goes on, null = none in the file
	private static Upgrade piece(Upgrades all, Upgrade u) {
		if (u.on().second() || u.swap()) return null;
		for (Upgrade w : all.list()) {
			if (!w.on().item() || !java.util.Objects.equals(w.on().slot(), u.on().slot())) continue;
			for (Tier t : w.tiers()) {
				if (fits(u, t)) return w;
			}
		}
		return null;
	}

	private static boolean fits(Upgrade u, Tier piece) {
		return piece.items().stream().anyMatch(u.on().items()::contains);
	}

	private static boolean there(Eligible e, Buys now) {
		if (e.needs() == null) return true;
		Have piece = now.bought().get(e.needs().id());
		return piece != null && piece.tier() >= 0 && fits(e.u(), e.needs().tiers().get(piece.tier()));
	}

	// one up from the piece its on, -1 = not known
	private static int recombed(Input in, Buys now, Upgrade u) {
		Upgrade on = piece(in.all(), u);
		int rarity = on == null ? -1 : rarity(u, on, now.shaft(in, on.id()));
		return rarity < 0 ? -1 : rarity + 1;
	}

	// u on that piece, -1 = not in its map
	private static int rarity(Upgrade u, Upgrade on, Have piece) {
		if (piece == null || piece.tier() < 0) return -1;
		for (String item : on.tiers().get(piece.tier()).items()) {
			Integer rarity = u.on().rarity().get(item);
			if (rarity != null) return rarity;
		}
		return -1;
	}

	// on a piece the order bought: nothing there yet, at that pieces own rarity
	private static Have have(Eligible e, Input in, Buys now) {
		Have have = now.shaft(in, e.u().id());
		if (e.needs() == null || have.rarity() >= 0 || e.u().on().rarity().isEmpty()) return have;
		int rarity = rarity(e.u(), e.needs(), now.bought().get(e.needs().id()));
		return rarity < 0 ? have : new Have(have.tier(), rarity, have.unlocked(), have.stats());
	}

	private static boolean worn(Upgrade u) {
		String slot = u.on().slot();
		return slot != null && (GearText.ARMOR.contains(slot) || List.of("necklace", "cloak", "belt", "gloves").contains(slot));
	}

	// gems + reforge on the piece a new one replaces there, empty ones w/ its recomb too. a drill is forged up and keeps its own
	private static List<Upgrade> onOld(Input in, Upgrade u, int tier, Function<String, Have> mine) {
		if (!u.on().item() || !worn(u) || mine.apply(u.id()).tier() == tier) return List.of();
		List<Upgrade> out = new ArrayList<>();
		for (Upgrade on : in.all().list()) {
			if (own(on) || !java.util.Objects.equals(on.on().slot(), u.on().slot())) continue;
			Have h = mine.apply(on.id());
			if (h.tier() >= 0 || h.stats() != null || h.rarity() >= 0) out.add(on);
		}
		return out;
	}

	// a power accessory: all its stats are its gems, and they move up w/ it
	private static boolean carries(Upgrade u, int tier) {
		return u.on().item() && "accessory".equals(u.on().slot()) && !u.tiers().get(tier).comesWith().isEmpty();
	}

	// a gem in a power accessory, at that ones rarity. the rest as answered
	// a mark on the accessory beats an older look at the bag: it has the gems its row names. a mark on the recomb counts too
	private static Have inAccessory(Upgrades all, Map<String, Owned.Answer> answers, Map<String, Have> bought, String id) {
		Owned.Answer a = answer(answers, id);
		Have h = a.have();
		Upgrade u = all.get(id);
		if (u == null || u.on().gem() == null || !"accessory".equals(u.on().slot())) return h;
		Upgrade on = piece(all, u);
		if (on == null) return h;
		Owned.Answer said = answer(answers, on.id());
		Have piece = bought.getOrDefault(on.id(), said.have());
		int rarity = rarity(u, on, piece);
		if (rarity < 0) return h;
		int seen = h.rarity() < 0 ? -1 : h.rarity() - (a.recombed() ? 1 : 0);
		int tier = h.tier();
		if ("mark".equals(said.from()) && !"mark".equals(a.from()) && seen < rarity) {
			tier = Math.max(tier, on.tiers().get(piece.tier()).comesWith().getOrDefault(id, -1));
		}
		boolean up = recombed(all, on, other -> bought.getOrDefault(other, answer(answers, other).have()));
		return new Have(tier, rarity + (up ? 1 : 0), true, h.stats());
	}

	// the recomb row of an accessory or drill
	private static boolean recombed(Upgrades all, Upgrade on, Function<String, Have> mine) {
		for (Upgrade u : all.list()) {
			if (!u.boosts().isEmpty() && piece(all, u) == on) return mine.apply(u.id()).tier() >= 0;
		}
		return false;
	}

	// for a new goal: the gems in its price u have, null = not a power accessory
	static List<String> gemsHad(Upgrades all, Map<String, Owned.Answer> answers, String id, int tier) {
		Upgrade u = all.get(id);
		if (u == null || tier < 0 || tier >= u.tiers().size() || !carries(u, tier)) return null;
		List<String> out = new ArrayList<>();
		u.tiers().get(tier).comesWith().forEach((gem, with) -> {
			if (inAccessory(all, answers, Map.of(), gem).tier() >= with) out.add(gem);
		});
		return List.copyOf(out);
	}

	// whats in it at that tier: ur own gem or the one in its price, at its rarity
	// a recomb stays on: forging keeps it (wiki The_Forge). the crafted steps b4 the relic: first guess
	private static Map<String, Have> gems(Input in, Upgrade u, int tier, Function<String, Have> mine) {
		Map<String, Have> out = new LinkedHashMap<>();
		int up = recombed(in.all(), u, mine) ? 1 : 0;
		u.tiers().get(tier).comesWith().forEach((id, with) -> {
			Upgrade gem = in.all().get(id);
			if (gem == null) return;
			out.put(id, new Have(Math.max(mine.apply(id).tier(), with), rarity(gem, u, new Have(tier)) + up, true, null));
		});
		return out;
	}

	// what those rows add going from urs to then
	private static Map<String, Double> along(Input in, Map<String, Double> step, Map<String, Have> then, Function<String, Have> mine) {
		for (Map.Entry<String, Have> e : then.entrySet()) {
			Upgrade on = in.all().get(e.getKey());
			step = Valued.merge(step, Valued.step(mine.apply(on.id()).statsOf(on), e.getValue().statsOf(on)));
		}
		return step;
	}

	private static boolean drill(Upgrade u) {
		return "drill".equals(u.on().slot());
	}

	// a drill forged up from urs: all thats on it comes along
	private static boolean keeps(Upgrade u, int from, int tier) {
		return u.on().item() && drill(u) && u.forgedUp(from, tier);
	}

	private static Have atRarity(Upgrade u, Have h, int rarity) {
		return new Have(h.tier(), rarity, h.unlocked(), h.stats() == null ? null : u.other(h.stats(), h.rarity(), rarity));
	}

	// gems, reforge, enchants .. on ur drill, a bought one comes w/o
	private static boolean forgeOnly(Input in, Upgrade u, int tier, Have have, Function<String, Have> mine) {
		return keeps(u, have.tier(), tier) && on(in, u).stream().map(on -> mine.apply(on.id())).anyMatch(h -> h.tier() >= 0 || h.stats() != null);
	}

	private static List<Upgrade> on(Input in, Upgrade u) {
		return in.all().list().stream().filter(on -> !own(on) && !on.on().second() && !on.swap() && java.util.Objects.equals(on.on().slot(), u.on().slot())).toList();
	}

	// what gives more on a rarer drill, at the new ones rarity. empty slots too, their gems come later
	private static Map<String, Have> moved(Input in, Upgrade u, int tier, Function<String, Have> mine) {
		Map<String, Have> out = new LinkedHashMap<>();
		boolean up = recombed(in.all(), u, mine);
		for (Upgrade on : on(in, u)) {
			int rarity = rarity(on, u, new Have(tier));
			if (rarity < 0) continue;
			if (up) rarity++;
			out.put(on.id(), atRarity(on, mine.apply(on.id()), rarity));
		}
		return out;
	}

	// the forge list is from nothing: what the one u have was made of comes off, and ur gems. taking a gem out costs a fee, not counted
	private static Map<String, Double> paid(Input in, Upgrade u, int tier, Have from, Function<String, Have> mine) {
		if (!carries(u, tier) || from.tier() < 0) return Map.of();
		Map<String, Double> out = new LinkedHashMap<>();
		for (Part p : u.tiers().get(from.tier()).forge()) out.put(p.id(), p.count());
		u.tiers().get(tier).comesWith().forEach((id, with) -> {
			Upgrade gem = in.all().get(id);
			if (gem == null) return;
			String part = gem.tiers().get(with).buy().getFirst().id();
			if (mine.apply(id).tier() >= with) out.put(part, 1.0);
			else out.remove(part);
		});
		return out;
	}

	private static Double price(Upgrade u, int tier, Have have, Input in, Buys now) {
		Function<String, Have> mine = id -> now.shaft(in, id);
		return Valued.price(u, tier, have, in.prices().prices(), paid(in, u, tier, have, mine), forgeOnly(in, u, tier, have, mine));
	}

	// the stats going to that tier, less whats lost w/ the old piece there
	private static Map<String, Double> step(Eligible e, int tier, Input in, Buys now) {
		Upgrade u = e.u();
		Have have = have(e, in, now);
		Map<String, Double> step = sides(swapped(in, u, tier, id -> id.equals(u.id()) ? have : now.shaft(in, id)),
				swapped(in, u, tier, id -> id.equals(u.id()) && e.needs() != null ? have : now.tunnels(in, id)));
		step.values().removeIf(x -> Math.abs(x) < 1e-9);
		return step;
	}

	private static Map<String, Double> swapped(Input in, Upgrade u, int tier, Function<String, Have> mine) {
		Map<String, Double> step = carries(u, tier) ? along(in, Map.of(), gems(in, u, tier, mine), mine) : Valued.step(in.all(), u, tier, mine);
		if (keeps(u, mine.apply(u.id()).tier(), tier)) step = along(in, step, moved(in, u, tier, mine), mine);
		for (Upgrade on : onOld(in, u, tier, mine)) step = Valued.merge(step, Valued.step(mine.apply(on.id()).statsOf(on), Map.of()));
		return step;
	}

	// the tier w/ the most per 1M above urs, cheap rungs b4 the top one. forged parts in a drill go one step at a time
	// null = nothing to get there
	private static Pick pick(Eligible e, Input in, Buys now) {
		Upgrade u = e.u();
		Have have = have(e, in, now);
		int first = Math.max(0, Math.max(have.tier(), e.top()) + 1);
		int last = u.tiers().size() - 1;
		// ur own top pet: levels, no coins
		if ((growing(u, have) || e.top() > have.tier()) && first > last) {
			Map<String, Double> step = step(e, last, in, now);
			return step.isEmpty() ? null : new Pick(e, have, last, step, null, now.player().gain(step));
		}
		if (!u.boosts().isEmpty()) last = Math.min(last, first);
		// the books cost next to nothing, only the top one is a buy (kokito)
		// a goal on a lower one keeps its row
		if (u.onlyTop() && e.pin() < first) first = last;
		if (oneStep(u)) last = Math.min(last, first);
		if (e.pin() >= first && e.pin() < u.tiers().size()) {
			first = e.pin();
			last = e.pin();
		}
		// the lowest step w/ stats unless a priced one w/ a gain beats it
		int best = -1;
		double bestPer = 0;
		boolean won = false;
		Map<String, Double> bestStep = null;
		Double bestPrice = null;
		double bestGain = 0;
		for (int t = first; t <= last; t++) {
			Map<String, Double> step = step(e, t, in, now);
			// nothing counted: only a rung that says whats missing
			if (step.isEmpty() && u.tiers().get(t).assumed() == null) continue;
			Double price = price(u, t, have, in, now);
			double gain = now.player().gain(step);
			// free b4 anything u pay for, the most of it
			boolean free = price != null && price <= 0 && gain > 0;
			double per = price == null || from(u, t, in.prices()) ? 0 : free ? Double.MAX_VALUE : price <= 0 ? 0 : gain / price;
			boolean wins = per > 0 && (!won || per > bestPer || free && gain > bestGain);
			// a rung below whats there now is no step up
			boolean less = !won && best >= 0 && bestGain < 0 && gain > bestGain;
			if (best >= 0 && !wins && !less) continue;
			best = t;
			won = wins;
			bestPer = per;
			bestStep = step;
			bestPrice = price;
			bestGain = gain;
		}
		if (best < 0) return null;
		return new Pick(e, have, best, bestStep, bestPrice, bestGain);
	}

	private static Row row(Cand c, Input in, Buys now) {
		if (c.rule() == null) return row(c.picks().getFirst(), in, now);
		List<Row> parts = new ArrayList<>();
		List<PricePart> prices = new ArrayList<>();
		List<String> names = new ArrayList<>();
		String why = null;
		for (Pick p : c.picks()) {
			Row r = row(p, in, now);
			parts.add(r);
			names.add(r.name());
			prices.add(new PricePart(r.icon(), r.name(), 1, r.valued().price()));
			if (r.why() != null) why = r.why();
		}
		Row top = parts.getFirst();
		String name = names.size() <= 2 ? String.join(" + ", names) : names.get(0) + " + " + (names.size() - 1) + " more";
		Valued v = Valued.of(now.player(), c.step(), c.price());
		if (why == null) why = why(top.upgrade(), c.step(), now.player().rules());
		return new Row(top.upgrade(), top.tier(), name, ProgressionText.target(c.rule(), c.target()), top.icon(), top.iconName(), top.rarity(), v,
				List.copyOf(prices), parts.stream().anyMatch(Row::from), changes(now.player(), c.step()), why, null, false, parts.stream().anyMatch(Row::unseen), List.copyOf(parts),
				"bundle:" + c.rule().id());
	}

	private static Row row(Pick p, Input in, Buys now) {
		Upgrade u = p.e().u();
		Valued v = Valued.of(now.player(), p.step(), p.price());
		Tier tier = u.tiers().get(p.tier());
		String icon = icon(u, p.tier());
		Function<String, Have> mine = id -> now.shaft(in, id);
		List<PricePart> parts = parts(u, p.tier(), p.have(), in, paid(in, u, p.tier(), p.have(), mine), forgeOnly(in, u, p.tier(), p.have(), mine));
		boolean from = parts.stream().anyMatch(part -> part.id() != null && in.prices().from().contains(part.id())) || from(u, p.tier(), in.prices());
		// the file has no stats for the pet thats out, so its not taken off
		String pet = p.have().tier() < 0 ? in.pets().get(u.id()) : null;
		String why = tier.assumed() != null ? tier.assumed() : pet != null ? "Counted from no pet, yours is a " + pet
				: p.e().why() != null ? p.e().why() : why(u, p.step(), now.player().rules());
		// "Lustrous reforge" stays whole: "Lustrous Drill" read as a 2nd drill (nick 12-15)
		boolean levels = p.tier() == p.have().tier() ? growing(u, p.have()) : p.tier() == p.e().top();
		String name = levels ? tier.name() + " to Lvl " + tier.level() : tier.name();
		return new Row(u, p.tier(), name, with(in, u, tier, parts), icon, iconName(in.names(), icon, tier.name()), icon == null ? null : in.rarities().apply(icon), v,
				parts, from, changes(now.player(), p.step()), why, null, p.e().marked(), p.e().unseen());
	}

	private static boolean from(Upgrade u, int tier, UpgradePrices prices) {
		for (Part p : u.tiers().get(tier).buy()) {
			if (p.key() != null && prices.from().contains(p.key())) return true;
		}
		return false;
	}

	private static boolean oneStep(Upgrade u) {
		if (u.on().item() || u.on().pet() != null) return false;
		for (Tier t : u.tiers()) {
			if (!t.forge().isEmpty()) return true;
		}
		return false;
	}

	// shaft drill and tunnel drill can differ: each side from its own (design s6.2)
	static Map<String, Double> step(Upgrades all, Upgrade u, int tier, Function<String, Have> shaft, Function<String, Have> tunnels) {
		return sides(Valued.step(all, u, tier, shaft), Valued.step(all, u, tier, tunnels));
	}

	private static Map<String, Double> sides(Map<String, Double> a, Map<String, Double> b) {
		if (a.equals(b)) return a;
		Map<String, Double> out = new LinkedHashMap<>();
		a.forEach((key, x) -> {
			if (key.startsWith(Upgrades.TUNNEL)) return;
			out.merge(key.startsWith(Upgrades.SHAFT) ? key : Upgrades.SHAFT + key, x, Double::sum);
		});
		b.forEach((key, x) -> {
			if (key.startsWith(Upgrades.SHAFT)) return;
			out.merge(key.startsWith(Upgrades.TUNNEL) ? key : Upgrades.TUNNEL + key, x, Double::sum);
		});
		return out;
	}

	// what a price is made of, when its more than one item. mirrors Valued.price
	static List<PricePart> parts(Upgrade u, int tier, Have have, Input in) {
		return parts(u, tier, have, in, Map.of(), false);
	}

	private static List<PricePart> parts(Upgrade u, int tier, Have have, Input in, Map<String, Double> paid, boolean keep) {
		Map<String, Double> prices = in.prices().prices();
		Map<String, double[]> counts = new LinkedHashMap<>();
		List<Part> bill = Valued.bill(u, tier, have, prices, paid, keep);
		if (bill != null) add(bill, counts);
		else if (u.steps()) for (int t = Math.max(0, have.tier() + 1); t <= tier; t++) add(u.tiers().get(t).buy(), counts);
		else add(u.tiers().get(tier).buy(), counts);
		if (!have.unlocked()) add(u.unlock(), counts);
		List<PricePart> out = new ArrayList<>();
		counts.forEach((key, c) -> {
			String id = key.startsWith("$") ? null : key;
			Double each = id == null ? null : prices.get(id);
			out.add(new PricePart(id, id == null ? "Coins" : id.startsWith("ENCHANTMENT_") ? bookName(u, id) : partName(in.names(), base(id)), c[0], id == null ? (Double) c[1] : each == null ? null : each * c[0]));
		});
		Double back = Valued.soldBack(u, tier, have, prices);
		// coins < 0 = sold
		if (back != null) {
			String sold = Valued.sold(u, have.tier());
			out.add(new PricePart(base(sold), "Sell " + (u.tiers().get(have.tier()).held() == null ? u.tiers().get(have.tier()).name() : partName(in.names(), sold)), 1, -back));
		}
		if (out.size() == 1 && out.getFirst().count() == 1) return List.of();
		return List.copyOf(out);
	}

	// pets carry ;RARITY;LEVEL in their key
	private static String base(String key) {
		int semi = key.indexOf(';');
		return semi < 0 ? key : key.substring(0, semi);
	}

	// coins parts as "$", keyed apart
	private static void add(List<Part> parts, Map<String, double[]> counts) {
		for (Part p : parts) {
			if (p.kind() == Part.Kind.COINS) {
				if (p.count() > 0) counts.computeIfAbsent("$", k -> new double[2])[1] += p.count();
				continue;
			}
			counts.computeIfAbsent(p.key(), k -> new double[2])[0] += p.count();
		}
	}

	// calculator numbers that move, in NumberId order
	static List<Change> changes(Valued.Player player, Map<String, Double> step) {
		return changes(player.numbers(), player.with(step));
	}

	static List<Change> changes(YourNumbers now, YourNumbers then) {
		List<Change> out = new ArrayList<>();
		for (NumberId id : NumberId.values()) {
			if (now.num(id) == null || then.num(id) == null) continue;
			String a = id.format(now.get(id));
			String b = id.format(then.get(id));
			if (!a.equals(b)) out.add(new Change(id.displayName(), a, b));
		}
		return List.copyOf(out);
	}

	// design s10: a ? on a guess, an assumed rule or a gain that hangs on how u play
	static String why(Upgrade u, Map<String, Double> step, Rules.State rules) {
		if (u.source().equals("GUESS") || u.source().equals("MEMORY")) return "Rests on a guessed number";
		if (u.swap()) return "Assumes you swap drills";
		if (u.assumed() != null) return u.assumed();
		if (!u.partly().isEmpty()) return "Some of its stats aren't counted";
		if (Rules.guessed(step, rules)) return "Cold Resistance worked back from your Freeze after";
		return why(Rules.expand(step, rules));
	}

	static String why(Map<String, Double> step) {
		for (String key : step.keySet()) {
			if (Upgrades.name(key).equals("gemstone_spread")) return "Gemstone Spread: 1 point taken as 1% more blocks";
		}
		return null;
	}

	private static Row same(Row top, Row next) {
		Double a = top.valued().payback();
		Double b = next.valued().payback();
		if (a == null || b == null || a <= 0 || b > a * (1 + SAME)) return top;
		return new Row(top.upgrade(), top.tier(), top.name(), top.where(), top.icon(), top.iconName(), top.rarity(), top.valued(), top.parts(), top.from(), top.changes(),
				top.why(), next.id(), top.marked(), top.unseen(), top.bundle(), top.key());
	}

	// only stats an upgrade in the list gives (design s8)
	private static List<Chip> chips(Valued.Player player, List<Row> list) {
		List<Chip> out = new ArrayList<>();
		for (Chip chip : CHIPS) {
			boolean any = list.stream().anyMatch(r -> !byStat(r, chip).isEmpty());
			if (any) out.add(new Chip(chip.key(), chip.name(), chip.stats(), player.point(chip.stats().getFirst())));
		}
		return List.copyOf(out);
	}

	private static List<Valued.StatPart> byStat(Row r, Chip chip) {
		return r.valued().parts().stream().filter(p -> chip.stats().contains(p.stat()) && p.points() > 0).toList();
	}

	// cheapest point first, a points price = the part of the price that stat earns / points
	public static List<StatRow> byStat(List<Row> list, Chip chip) {
		List<StatRow> out = new ArrayList<>();
		for (Row r : list) {
			List<Valued.StatPart> parts = byStat(r, chip);
			if (parts.isEmpty()) continue;
			double points = parts.stream().mapToDouble(Valued.StatPart::points).sum();
			double gain = parts.stream().mapToDouble(Valued.StatPart::gain).sum();
			if (gain <= 0) continue;
			double positive = r.valued().parts().stream().mapToDouble(p -> Math.max(0, p.gain())).sum();
			Double price = r.valued().price();
			Double each = price == null || positive <= 0 ? null : price * gain / positive / points;
			out.add(new StatRow(r, points, each, gain));
		}
		out.sort(Comparator.comparing(StatRow::perPoint, Comparator.nullsLast(Comparator.naturalOrder())));
		return List.copyOf(out);
	}

	private static Plain plain(Upgrade u, int tier, Input in, boolean marked) {
		int shown = tier < 0 ? u.tiers().size() - 1 : tier;
		String seen = in.owned().get(u.id());
		String icon = tier >= 0 && seen != null ? seen : icon(u, shown);
		// wisp: "Deployable" is the group, say the item
		String name = tier >= 0 ? u.tiers().get(tier).name() : u.name().equals(u.group()) ? u.tiers().get(shown).name() : u.name();
		return new Plain(u, tier, name, where(u, name), icon, iconName(in.names(), icon, name), marked);
	}

	// where it goes: Drill, Divan's Helmet, Necklace
	static final String BOOK_NAME = "Enchanted Book";

	// ur ability level: the starting one w/o nicks blue cheese, plus what ur own gear adds. no ur gear = w/o it
	public static int boostLevel(Upgrades all, Map<String, Owned.Answer> shaft) {
		Upgrades.Game game = all.game();
		double own = 0;
		for (Map<String, Double> stats : ownStats(all, shaft)) own += stats.getOrDefault("msb_level", 0.0);
		int level = game.start().boostLevel() - game.boostItems() + (int) Math.round(own);
		return Math.clamp(level, 1, game.boostX().length);
	}

	private static List<Map<String, Double>> ownStats(Upgrades all, Map<String, Owned.Answer> shaft) {
		List<Map<String, Double>> out = new ArrayList<>();
		for (Upgrade u : all.list()) {
			Owned.Answer a = shaft.get(u.id());
			if (a != null && a.state() == Owned.State.HAS) out.add(a.have().statsOf(u));
		}
		return out;
	}

	// rule id -> the level ur gear gives it (a tier carries it as rule:<id>)
	public static Map<String, Integer> ruleLevels(Upgrades all, Map<String, Owned.Answer> shaft) {
		Map<String, Integer> out = new LinkedHashMap<>();
		for (Map<String, Double> stats : ownStats(all, shaft)) {
			stats.forEach((key, x) -> {
				if (key.startsWith(Rules.LEVEL)) out.merge(key.substring(Rules.LEVEL.length()), (int) Math.round(x), Integer::sum);
			});
		}
		return out;
	}

	public static String iconOf(String id) {
		return id != null && id.startsWith("ENCHANTMENT_") ? "ENCHANTED_BOOK" : id;
	}

	// item name for the stand-in, the row name when there's no item (frozen skin)
	static String iconName(Function<String, String> names, String icon, String fallback) {
		if (icon == null) return fallback;
		if (icon.equals("ENCHANTED_BOOK")) return BOOK_NAME;
		return partName(names, base(icon));
	}

	// game name of a book: the tier that is just that book (ENCHANTMENT_PRISTINE_1 is Prismatic I)
	static String bookName(Upgrade u, String id) {
		for (Tier t : u.tiers()) {
			if (t.buy().size() == 1 && id.equals(t.buy().getFirst().id()) && t.buy().getFirst().count() == 1) return t.name();
		}
		java.util.regex.Matcher book = java.util.regex.Pattern.compile("ENCHANTMENT_.+_(\\d+)").matcher(id);
		return book.matches() ? u.name() + " " + ItemIds.roman(Integer.parseInt(book.group(1))) : partName(n -> null, id);
	}

	// no item list yet (first start, offline): GOBLIN_OMELETTE -> Goblin Omelette
	static String partName(Function<String, String> names, String id) {
		String name = names.apply(id);
		if (name != null) return name;
		// books aren't in the item list: ENCHANTMENT_PRISMATIC_1 -> Prismatic I
		String level = "";
		java.util.regex.Matcher book = java.util.regex.Pattern.compile("ENCHANTMENT_(.+)_(\\d+)").matcher(id);
		if (book.matches()) {
			id = book.group(1);
			int n = Integer.parseInt(book.group(2));
			level = " " + ItemIds.roman(n);
			if (id.startsWith("ULTIMATE_")) id = id.substring("ULTIMATE_".length());
		}
		StringBuilder out = new StringBuilder();
		for (String word : id.toLowerCase(java.util.Locale.ROOT).split("_")) {
			if (word.isEmpty()) continue;
			if (!out.isEmpty()) out.append(' ');
			out.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
		}
		return out + level;
	}

	// "Divan's Helmet Helmet", wisp "Deployable Deployable": said once
	static String where(Upgrade u, String name) {
		// "2nd Divan's Drill with Lustrous Reforge" names its drill
		if (u.on().second()) return "";
		String where = where(u);
		return name.toLowerCase(java.util.Locale.ROOT).endsWith(where.toLowerCase(java.util.Locale.ROOT)) ? "" : where;
	}

	// +1 pristine is the topaz in its price, not the relic
	private static String with(Input in, Upgrade u, Tier tier, List<PricePart> parts) {
		boolean paid = tier.with() != null && tier.comesWith().entrySet().stream().anyMatch(e -> {
			Upgrade on = in.all().get(e.getKey());
			return on != null && on.tiers().get(e.getValue()).buy().stream().anyMatch(b -> parts.stream().anyMatch(p -> b.key() != null && b.key().equals(p.id())));
		});
		return paid ? tier.with() : where(u, tier.name());
	}

	public static String where(Upgrade u) {
		if (!GROUPS.contains(u.group())) return u.group();
		String slot = u.on().slot();
		if (slot == null) return u.group();
		return Character.toUpperCase(slot.charAt(0)) + slot.substring(1);
	}

	// item id the icon shows (design s8 Icons): the item, the reforge stone, a book for an enchant, the gem. null = stand-in
	public static String icon(Upgrade u, int tier) {
		Tier t = u.tiers().get(tier);
		if (u.on().pet() != null && t.held() != null) return t.held();
		if (u.on().item() && !t.items().isEmpty()) return t.items().getFirst();
		for (Part p : t.buy()) {
			if (p.kind() == Part.Kind.COINS) continue;
			return iconOf(p.id());
		}
		// the free ones off the table
		if (u.on().level() != null && u.on().level().startsWith("enchantments.")) return "ENCHANTED_BOOK";
		return t.items().isEmpty() ? null : t.items().getFirst();
	}

	// skins kept in items.json, only these
	public static Set<String> iconIds(Upgrades upgrades) {
		Set<String> ids = new HashSet<>();
		for (Upgrade u : upgrades.list()) {
			for (int i = 0; i < u.tiers().size(); i++) {
				String id = icon(u, i);
				if (id != null) ids.add(id);
				ids.addAll(u.tiers().get(i).items());
			}
		}
		for (Upgrades.Use u : upgrades.uses()) {
			if (u.item() != null) ids.add(u.item());
		}
		return ids;
	}
}
