package dev.skysurveyor.calc;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.DoubleFunction;
import java.util.function.ToDoubleFunction;

import dev.skysurveyor.calc.YourNumbers.Num;
import dev.skysurveyor.calc.YourNumbers.Source;
import dev.skysurveyor.data.CorpseType;
import dev.skysurveyor.data.ShaftNames;
import dev.skysurveyor.detection.Corpse;
import dev.skysurveyor.detection.Shaft.ColdStep;
import dev.skysurveyor.detection.ShaftId;
import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.journal.GemYield;
import dev.skysurveyor.money.Coins;
import dev.skysurveyor.util.Format;

// the math screen's lines (calculator-design.md "Math screen", mockups/calculator-math-v2.html)
// reads the guide, every result is the list's own number
public final class MathSheet {
	// text w/ § colours. mark null = none. jump = section id, layout = layout index to pick, -1 = none
	public record Part(String text, Mark mark, List<String> tip, String jump, int layout) {
		static Part of(String text) {
			return new Part(text, null, List.of(), null, -1);
		}
	}

	public sealed interface Line permits Sum, Say, Walk, Sub {
	}

	// name = formula = numbers = result. inputs + check = the sum again from its numbers, check null = none
	public record Sum(Part name, String formula, List<Part> numbers, Part result, boolean total, double value, double[] inputs,
			ToDoubleFunction<double[]> check) implements Line {
		// shown only, nothing to check
		static Sum info(Part name, String formula, List<Part> numbers, Part result, double value) {
			return new Sum(name, formula, numbers, result, false, value, null, null);
		}

		static Sum of(Part name, String formula, List<Part> numbers, Part result, double value, ToDoubleFunction<double[]> check, double... inputs) {
			return new Sum(name, formula, numbers, result, false, value, inputs, check);
		}

		// w/ the line over it
		static Sum total(Part name, String formula, List<Part> numbers, Part result, double value, ToDoubleFunction<double[]> check, double... inputs) {
			return new Sum(name, formula, numbers, result, true, value, inputs, check);
		}
	}

	public record Say(List<Part> parts) implements Line {
	}

	// number -1 = the "more" row
	public record WalkRow(int number, String cell, String rate, String often, String loop, boolean lowers) {
	}

	public record Walk(List<WalkRow> rows) implements Line {
	}

	// a heading inside a section
	public record Sub(String text) implements Line {
	}

	// number 0 till sheet() numbers it
	public record Section(String id, int number, String title, String what, Part result, List<Line> lines) {
	}

	// layout = index into layouts(), lapis 0 to 4
	public record Pick(String code, int layout, int lapis) {
	}

	// tier "Flawless" or "Fine", sell f.e. "insta-sell"
	public record Prices(String tier, String sell) {
	}

	// the shaft u are in. keys = key corpse types not looted yet, mining = broke some of its gems
	public record Moment(ShaftId id, List<Corpse> corpses, long insideMillis, List<ColdStep> steps, int placed, List<String> keys, boolean mining) {
	}

	// range = its name, mined = newest mined shafts setting, 0 = the range
	public record Scope(String range, int minedShafts) {
	}

	// layouts = names of the gem's layouts, 1 = no chips. fiesta = state in use, null = unknown
	public record Sheet(Pick pick, String heading, List<String> layouts, Fiesta.State fiesta, List<Section> sections) {
		public String plain() {
			StringBuilder t = new StringBuilder("Surveyor calculator: " + strip(heading));
			if (fiesta == Fiesta.State.COLE) t.append(", Cole");
			if (fiesta == Fiesta.State.FLASK) t.append(", Flask");
			t.append('\n');
			for (Section s : sections) {
				t.append('\n').append(s.number()).append(". ").append(s.title());
				String res = strip(s.result().text());
				if (!res.isEmpty()) t.append(": ").append(res);
				t.append('\n');
				for (Line line : s.lines()) {
					switch (line) {
						case Say say -> t.append("   ").append(strip(join(say.parts()))).append('\n');
						case Sub sub -> t.append("  ").append(sub.text()).append('\n');
						case Walk walk -> {
							for (WalkRow row : walk.rows()) {
								if (row.number() < 0) {
									t.append("       ").append(strip(row.cell())).append('\n');
									continue;
								}
								t.append(String.format(Locale.ROOT, "   %2d  %-24s %13s  %6s  loop %s%s%n", row.number(), strip(row.cell()), row.rate(),
										row.often(), row.loop(), row.lowers() ? "  lowers it" : ""));
							}
						}
						case Sum sum -> {
							List<String> cols = new ArrayList<>();
							if (!sum.formula().isEmpty()) cols.add(sum.formula());
							String numbers = strip(join(sum.numbers()));
							if (!numbers.isEmpty()) cols.add(numbers);
							String result = strip(sum.result().text());
							if (!result.isEmpty()) cols.add(result);
							t.append("   ").append(strip(sum.name().text()));
							if (!cols.isEmpty()) t.append(" = ").append(String.join(" = ", cols));
							t.append('\n');
						}
					}
				}
			}
			return t.toString();
		}

		public Section section(String id) {
			return sections.stream().filter(s -> s.id().equals(id)).findFirst().orElse(null);
		}
	}

	private final ShaftModel.Guide g;
	private final YourNumbers n;
	private final GameData data;
	private final ShaftNames names;
	private final Prices prices;
	private final Moment moment;
	private final Double prior;
	private final Scope scope;

	private MathSheet(ShaftModel.Guide g, YourNumbers n, GameData data, ShaftNames names, Prices prices, Moment moment, Double prior, Scope scope) {
		this.g = g;
		this.n = n;
		this.data = data;
		this.names = names;
		this.prices = prices;
		this.moment = moment;
		this.prior = prior;
		this.scope = scope == null ? new Scope("the range", 0) : scope;
	}

	// null = gem not in the guide
	public static Sheet build(ShaftModel.Guide guide, YourNumbers numbers, GameData data, ShaftNames names, Pick pick, Prices prices) {
		return build(guide, numbers, data, names, pick, prices, null, null, null);
	}

	// moment null = an example moment. prior = journal cold pace for the freeze clock, null = from Freeze after
	public static Sheet build(ShaftModel.Guide guide, YourNumbers numbers, GameData data, ShaftNames names, Pick pick, Prices prices, Moment moment,
			Double prior, Scope scope) {
		return new MathSheet(guide, numbers, data, names, prices, moment, prior, scope).sheet(pick);
	}

	// only "In a shaft" made again for a newer moment, the rest of onto kept. same inputs as onto's build
	// null = onto has none (no price)
	public static Sheet withLive(Sheet onto, ShaftModel.Guide guide, YourNumbers numbers, GameData data, ShaftNames names, Prices prices, Moment moment,
			Double prior, Scope scope) {
		return new MathSheet(guide, numbers, data, names, prices, moment, prior, scope).withLive(onto);
	}

	// the gem's layouts the guide worked out, file order
	public static List<GameData.Layout> layouts(ShaftModel.Guide guide, GameData data, String code) {
		return data.layoutsOf(code).stream().filter(l -> guide.layouts().containsKey(l.id())).toList();
	}

	// first priced row, 2 lapis (display choice)
	public static Pick first(ShaftModel.Guide guide) {
		for (ShaftModel.Row row : guide.rows()) {
			if (row.perFine() != null) return new Pick(row.gem().code(), 0, 2);
		}
		return new Pick(guide.rows().getFirst().gem().code(), 0, 2);
	}

	// what the sheet works out for 1 layout
	private record Ctx(ShaftModel.Row row, ShaftModel.Row lr, GameData.Layout layout, String name, int k, ShaftModel.Shaft shaft,
			List<GameData.Layout> layouts, double weight, double setup, double fullMining, double mining, double efficiency, double perfect0,
			double own, double bps, double blocks, double gpb, double flawed, double campfire) {
	}

	// c null = no price for the gem yet
	private record Setup(Pick pick, ShaftModel.Row row, String heading, List<String> layoutNames, Fiesta.State fiesta, Ctx c) {
	}

	// null = gem not in the guide
	private Setup setup(Pick pick) {
		ShaftModel.Row row = g.row(pick.code());
		if (row == null) return null;
		GameData.Gem gem = row.gem();
		List<GameData.Layout> layouts = layouts(g, data, gem.code());
		int li = layouts.isEmpty() ? 0 : Math.clamp(pick.layout(), 0, layouts.size() - 1);
		int k = Math.clamp(pick.lapis(), 0, ShaftModel.MAX_LAPIS);
		pick = new Pick(gem.code(), li, k);
		GameData.Layout layout = layouts.isEmpty() ? null : layouts.get(li);
		ShaftModel.Row lr = layout == null ? row : g.layouts().get(layout.id());
		String name = layouts.size() > 1 ? Layouts.name(names, layout) : gem.name();
		List<String> layoutNames = layouts.stream().map(l -> variantName(l)).toList();
		String colour = names.colorCode(gem.code());
		String heading = colour + name + "§f, " + GuideText.lapis(k);
		Fiesta.State fiesta = n.fiesta().now();
		Ctx c = row.perFine() == null ? null : ctx(row, lr, layout, name, k, layouts);
		return new Setup(pick, row, heading, layoutNames, fiesta, c);
	}

	private Sheet sheet(Pick asked) {
		Setup setup = setup(asked);
		if (setup == null) return null;
		Pick pick = setup.pick();
		String heading = setup.heading();
		List<String> layoutNames = setup.layoutNames();
		Fiesta.State fiesta = setup.fiesta();
		Ctx c = setup.c();
		if (c == null) {
			String gem = setup.row().gem().name();
			Section none = new Section("gain", 1, "Shaft gain", gem, Part.of("§8no price"),
					List.of(new Say(List.of(Part.of("§7No Bazaar price for " + gem + " gems yet")))));
			return new Sheet(pick, heading, layoutNames, fiesta, List.of(none));
		}
		List<Section> sections = new ArrayList<>();
		sections.add(gain(c));
		sections.add(time(c));
		sections.add(freeze());
		sections.add(blocks(c));
		sections.add(coins(c, fiesta));
		sections.add(leaving(c));
		sections.add(odds(c));
		sections.add(campfire(c));
		sections.add(key(c));
		sections.add(live(c));
		sections.add(yours(c));
		// numbered in list order
		for (int i = 0; i < sections.size(); i++) {
			Section s = sections.get(i);
			sections.set(i, new Section(s.id(), i + 1, s.title(), s.what(), s.result(), s.lines()));
		}
		return new Sheet(pick, heading, layoutNames, fiesta, List.copyOf(sections));
	}

	private Sheet withLive(Sheet onto) {
		Setup setup = setup(onto.pick());
		if (setup == null || setup.c() == null) return null;
		List<Section> sections = new ArrayList<>(onto.sections());
		for (int i = 0; i < sections.size(); i++) {
			Section old = sections.get(i);
			if (!old.id().equals("live")) continue;
			Section s = live(setup.c());
			sections.set(i, new Section(s.id(), old.number(), s.title(), s.what(), s.result(), s.lines()));
			return new Sheet(onto.pick(), onto.heading(), onto.layouts(), onto.fiesta(), List.copyOf(sections));
		}
		return null;
	}

	// "1", "crystal"
	private String variantName(GameData.Layout layout) {
		return layout.variant().equals(GameData.CRYSTAL) ? "crystal" : layout.variant();
	}

	private Ctx ctx(ShaftModel.Row row, ShaftModel.Row lr, GameData.Layout layout, String name, int k, List<GameData.Layout> layouts) {
		ShaftModel.Shaft shaft = lr.lapis().get(k);
		double freeze = n.get(NumberId.FREEZE);
		double setup = Math.min(n.get(NumberId.SETUP), freeze);
		double fullMining = freeze - setup;
		double mining = Math.min(fullMining, shaft.route());
		double perfect0 = ShaftModel.perfect(n, lr.ticks(), lr.boostTicks());
		double efficiency = layout == null ? n.get(NumberId.EFFICIENCY) : n.layouts().get(layout.id()).efficiency().value();
		double own = efficiency * perfect0;
		double bps = own * (1 + n.get(NumberId.SPREAD));
		double flawed = n.get(NumberId.FLAWED) + n.get(NumberId.PRISTINE_PER_CORPSE) / 100 * k;
		double campfire = n.get(NumberId.CAMPFIRE);
		if (Double.isFinite(shaft.route())) campfire = Math.max(0, Math.min(campfire, shaft.route() - fullMining));
		return new Ctx(row, lr, layout, name, k, shaft, layouts, weight(layout, layouts), setup, fullMining, mining, efficiency, perfect0, own,
				bps, bps * mining, n.get(NumberId.GEMS_PER_BLOCK), flawed, campfire);
	}

	// share of the gem's shafts, same as the model
	private double weight(GameData.Layout layout, List<GameData.Layout> layouts) {
		if (layout == null) return 1;
		double total = 0;
		for (GameData.Layout l : layouts) total += n.layouts().get(l.id()).weight();
		return total <= 0 ? 0 : n.layouts().get(layout.id()).weight() / total;
	}

	// ---- 1 ----
	private Section gain(Ctx c) {
		List<Line> lines = new ArrayList<>();
		double leaving = g.leaving();
		double band = g.band();
		double rowGain = c.row().lapis().get(c.k()).gain();
		if (c.layouts().size() > 1) {
			List<Part> mix = new ArrayList<>();
			double[] inputs = new double[2 * c.layouts().size()];
			for (int i = 0; i < c.layouts().size(); i++) {
				GameData.Layout l = c.layouts().get(i);
				ShaftModel.Shaft s = g.layouts().get(l.id()).lapis().get(c.k());
				Part name = new Part(Layouts.name(names, l), null, List.of("§f" + Layouts.name(names, l), "§7Click to work this layout out below"), null,
						i);
				lines.add(gainSum(name, s, l == c.layout(), leaving, band));
				double w = weight(l, c.layouts());
				if (i > 0) mix.add(Part.of(" + "));
				mix.add(Part.of(Coins.signed(s.gain()) + " × "));
				mix.add(oddsPart(l, Layouts.name(names, l), c.row().gem().name(), w, true));
				inputs[2 * i] = s.gain();
				inputs[2 * i + 1] = w;
			}
			lines.add(Sum.total(Part.of("Row"), "layouts by how often you get each", mix, Part.of(signed(rowGain, band)), rowGain, x -> {
				double sum = 0;
				for (int i = 0; i < x.length; i += 2) sum += x[i] * x[i + 1];
				return sum;
			}, inputs));
		} else {
			lines.add(gainSum(Part.of("Shaft gain"), c.shaft(), true, leaving, band));
		}
		lines.add(new Say(List.of(Part.of("§7Green from "), num(NumberId.CLOSE_CALL, coins(band)), Part.of("§7, yellow from 0, red below 0."))));
		return new Section("gain", 0, "Shaft gain", c.row().gem().name() + ", " + GuideText.lapis(c.k()), Part.of(signed(rowGain, band)), lines);
	}

	// picked = the layout worked out below, its numbers jump there
	private static Sum gainSum(Part name, ShaftModel.Shaft s, boolean picked, double leaving, double band) {
		List<Part> nums = List.of(picked ? jump(coins(s.coins()), "coins") : Part.of(coins(s.coins())), Part.of(" − "),
				picked ? jump(dur(s.away()), "time") : Part.of(dur(s.away())), Part.of(" × "), jump(hour(leaving), "leave"));
		return Sum.of(name, "Coins − Time away × Leaving is worth", nums, Part.of(signed(s.gain(), band)), s.gain(), x -> x[0] - x[1] * x[2], s.coins(),
				s.away(), leaving);
	}

	// tracked from MIN_GEM_SHAFTS of the gem, even till then. why = the counts in the tip
	private Part oddsPart(GameData.Layout layout, String name, String gem, double weight, boolean why) {
		YourNumbers.LayoutNum num = n.layouts().get(layout.id());
		boolean tracked = num.gemShafts() >= Layouts.MIN_GEM_SHAFTS;
		Mark mark = tracked ? Mark.TRACKED : Mark.CALCULATED;
		List<String> tip = new ArrayList<>(List.of("§f" + name + " odds", mark.line()));
		if (why) {
			tip.add("§7" + (tracked ? num.seen() + " of your " + num.gemShafts() + " " + gem + " shafts"
					: "Even until " + Layouts.MIN_GEM_SHAFTS + " " + gem + " shafts, you have " + num.gemShafts()));
		}
		return new Part(Format.percent(weight), mark, List.copyOf(tip), null, -1);
	}

	// ---- 2 ----
	private Section time(Ctx c) {
		List<Line> lines = new ArrayList<>();
		double freeze = n.get(NumberId.FREEZE);
		ShaftModel.Shaft s = c.shaft();
		lines.add(Sum.info(Part.of("Freeze after"), "", List.of(), jump(clock(freeze), "freeze"), freeze));
		lines.add(Sum.of(Part.of("Mining time"), "Freeze after − Setup", List.of(Part.of(clock(freeze) + " − "), num(NumberId.SETUP, dur(c.setup()))),
				Part.of(dur(c.fullMining())), c.fullMining(), x -> x[0] - x[1], freeze, c.setup()));
		boolean routeHit = c.mining() < c.fullMining();
		if (c.layout() != null) {
			Num route = n.layouts().get(c.layout().id()).route();
			String routeName = Layouts.routeName(names, c.layout()) + " route";
			if (route.value() > 0) {
				lines.add(Sum.of(Part.of("Route done"), "Route ÷ own blocks per second",
						List.of(numPart(route, Format.number(Math.round(route.value())), Layouts::formatRoute, routeName, routeHint(route)), Part.of(" ÷ "),
								jump(two(c.own()), "blocks")),
						Part.of((routeHit ? "§e" : "") + dur(s.route())), s.route(), x -> x[0] / x[1], route.value(), c.own()));
			} else {
				lines.add(Sum.info(Part.of("Route"), "", List.of(numPart(route, "no limit", Layouts::formatRoute, routeName,
						"No limit until " + Layouts.MIN_ROUTE_SHAFTS + " shafts end with cold to spare")), Part.of(""), 0));
			}
		}
		if (routeHit) lines.add(new Say(List.of(Part.of("§7Route done before the freeze: you leave then."))));
		lines.add(Sum.of(Part.of("Inside"), "Setup + Mining time", List.of(Part.of(dur(c.setup()) + " + " + dur(c.mining()))), Part.of(dur(s.seconds())), s.seconds(), x -> x[0] + x[1], c.setup(), c.mining()));
		lines.add(Sum.total(Part.of("Time away"), "Inside + Back after mining − Time per skip",
				List.of(Part.of(dur(s.seconds()) + " + "), num(NumberId.BACK_MINED, dur(n.get(NumberId.BACK_MINED))), Part.of(" − "),
						num(NumberId.NOT_MINING, dur(n.get(NumberId.NOT_MINING)))),
				Part.of(dur(s.away())), s.away(), x -> Math.max(1, x[0] + x[1] - x[2]), s.seconds(), n.get(NumberId.BACK_MINED), n.get(NumberId.NOT_MINING)));
		lines.add(new Say(List.of(Part.of("§7Time per skip is in the loop for every shaft, mined or not."))));
		return new Section("time", 0, "Time", c.name(), Part.of(dur(s.away())), lines);
	}

	private static String routeHint(Num route) {
		return switch (route.source()) {
			case TRACKED -> "Yours from the shafts you left with cold to spare";
			case CALCULATED -> "Simulated on the saved map";
			default -> "";
		};
	}

	// ---- 3 ----
	private Section freeze() {
		List<Line> lines = new ArrayList<>();
		double freeze = n.get(NumberId.FREEZE);
		double perCold = ColdModel.perColdAt(freeze);
		double resistance = ColdModel.coldResistance(perCold);
		String base = plainNumber(ColdModel.BASE_SECONDS) + "s";
		String faster = Format.percent(ColdModel.STEP_FASTER);
		lines.add(Sum.info(Part.of("Seconds a cold"),
				base + " × (1 + Cold Resistance ÷ 100) ÷ (1 + " + faster + " × steps of " + dur(ColdModel.STEP_SECONDS) + " inside)",
				List.of(game(base, "Cold pace", "Game log 1, checked on 9 freezes"), Part.of(", "),
						game(faster, "Cold speeds up", "Every " + plainNumber(ColdModel.STEP_SECONDS) + " s inside, game log 1")),
				Part.of(""), 0));
		lines.add(Sum.info(Part.of("Freeze at"), "", List.of(game(ColdModel.FREEZE_COLD + " cold", "Freeze", "The scoreboard shows 99, then you die")),
				Part.of(""), 0));
		lines.add(Sum.of(Part.of("Freeze after"), "", List.of(Part.of("fits " + Format.number(Math.round(resistance)) + " Cold Resistance")),
				num(NumberId.FREEZE, clock(freeze)), freeze, x -> ColdModel.secondsUntil(ColdModel.FREEZE_COLD, ColdModel.perCold(x[0])), resistance));
		double camp = n.get(NumberId.CAMPFIRE);
		double second = ColdModel.campfireSeconds(freeze, 2) - ColdModel.campfireSeconds(freeze, 1);
		lines.add(Sum.of(Part.of("Campfire adds"), ColdModel.CAMPFIRE_COLD + " more cold at the same pace",
				List.of(game(String.valueOf(ColdModel.CAMPFIRE_COLD), "Campfire", "Research 05, less when you have less"),
						Part.of(" from " + clock(freeze))),
				new Part(clock(camp), Mark.CALCULATED, List.of("§fCampfire adds", Mark.CALCULATED.line(), "§7A 2nd adds " + clock(second)), null, -1), camp, x -> ColdModel.campfireSeconds(x[0], 1), freeze));
		return new Section("freeze", 0, "Freeze", "", Part.of(clock(freeze)), lines);
	}

	// ---- 4 ----
	private Section blocks(Ctx c) {
		List<Line> lines = new ArrayList<>();
		GameData.Gem gem = c.row().gem();
		int strongest = data.strengths().getFirst();
		NumberId ticksId = YourNumbers.ticksOf(gem.strength());
		Num ticksNum = n.num(ticksId);
		boolean ownTicks = ticksNum.source() == Source.TRACKED || ticksNum.source() == Source.SET;
		double factor = data.value("tick_factor");
		double minTicks = data.value("min_ticks");
		double ticks = c.lr().ticks();
		double boostTicks = c.lr().boostTicks();
		String ticksName = "Ticks on " + gem.name();
		if (!ownTicks && n.speed() != null) {
			Num speed = n.speed().num();
			boolean start = speed.source() == Source.START;
			if (start) {
				lines.add(Sum.info(Part.of("Mining speed"), "a starting guess", List.of(),
						new Part(Format.number(Math.round(speed.value())), speed.source().mark(),
								List.of("§fMining speed", speed.source().mark().line(), "§7Used until you mine a gem since the newest patch"), null, -1),
						speed.value()));
			} else {
				lines.add(speedLine(List.of(Part.of(speedRange(n.speed())))));
			}
			YourNumbers.Open open = n.open(ticksId);
			List<String> tip = new ArrayList<>(List.of("§f" + ticksName, ticksNum.source().mark().line()));
			if (open != null) tip.add("§7" + open.text() + ", your speed is " + speedRange(n.speed()));
			tip.add("§7Until you mine one since the newest patch");
			lines.add(Sum.of(Part.of(ticksName), "Strength × " + plainNumber(factor) + " ÷ Mining speed, rounded, " + (int) minTicks + " at least",
					List.of(Part.of(gem.strength() + " × "), game(Format.number((long) factor), "Tick factor", "Ticks = strength × " + plainNumber(factor) + " ÷ speed, 0.27.3 patch notes"),
							Part.of(" ÷ " + Format.number(Math.round(speed.value())))),
					new Part(ticks(ticks) + (open == null ? "" : " ?"), ticksNum.source().mark(), List.copyOf(tip), null, -1), ticks,
					x -> data.ticks((int) x[0], x[1]), gem.strength(), speed.value()));
			if (open != null) {
				YourNumbers.Speed range = n.speed();
				String top = Double.isInfinite(range.high()) ? " the faster you are, " : " at " + Format.number(Math.round(range.high())) + ", ";
				lines.add(new Say(List.of(Part.of("§7" + open.text() + ": " + open.fast() + top + open.slow() + " at " + Format.number(Math.round(range.low()))
						+ ". Mine one " + YourNumbers.Open.gems(ticksId) + " shaft to know."))));
			}
		}
		if (gem.strength() != strongest) {
			lines.add(Sum.of(Part.of("Ticks in boost"), "Ticks in boost × Strength ÷ " + strongest + ", rounded, " + (int) minTicks + " at least",
					List.of(num(NumberId.BOOST_TICKS, ticks(n.get(NumberId.BOOST_TICKS))), Part.of(" × " + gem.strength() + " ÷ " + strongest)),
					new Part(ticks(boostTicks), Mark.CALCULATED, List.of("§fTicks in boost on " + gem.name(), Mark.CALCULATED.line()), null, -1), boostTicks, x -> Math.min(x[2], Math.max(minTicks, Math.floor(x[0] * x[1] / strongest + 0.5))), n.get(NumberId.BOOST_TICKS), gem.strength(), ticks));
		}
		double boost = n.get(NumberId.BOOST);
		Part boostTicksPart = gem.strength() == strongest ? num(NumberId.BOOST_TICKS, ticks(boostTicks)) : Part.of(ticks(boostTicks));
		Part ticksPart = ownTicks || n.speed() == null ? num(ticksId, ticks(ticks)) : Part.of(ticks(ticks));
		lines.add(Sum.of(Part.of("Nonstop"), "Boost time × 20 ÷ Ticks in boost + rest × 20 ÷ Ticks",
				List.of(num(NumberId.BOOST, Format.percent(boost)), Part.of(" × 20 ÷ "), boostTicksPart, Part.of(" + " + Format.percent(1 - boost) + " × 20 ÷ "),
						ticksPart),
				Part.of(two(c.perfect0()) + " / s"), c.perfect0(), x -> x[0] * 20 / x[1] + (1 - x[0]) * 20 / x[2], boost, boostTicks, ticks));
		if (c.layout() != null) {
			YourNumbers.LayoutNum ln = n.layouts().get(c.layout().id());
			Num eff = ln.efficiency();
			boolean route = ln.preset() != null;
			String effName = Layouts.groupName(names, c.layout(), data) + " efficiency";
			String hint = switch (eff.source()) {
				case TRACKED -> route ? "Your shafts on this layout, mixed with the route's until you have " + Layouts.LAST_SHAFTS
						: "Middle of your last " + Layouts.LAST_SHAFTS + " mined shafts on this layout";
				case CALCULATED -> route ? "The route's efficiency at your ticks, scaled to your level" : "Your Efficiency, no route for this layout";
				default -> "";
			};
			lines.add(Sum.of(Part.of("Own blocks"), effName + " × nonstop",
					List.of(numPart(eff, Layouts.format(eff.value()), Layouts::format, effName, hint), Part.of(" × " + two(c.perfect0()))),
					Part.of(two(c.own()) + " / s"), c.own(), x -> x[0] * x[1], eff.value(), c.perfect0()));
		} else {
			lines.add(Sum.of(Part.of("Own blocks"), "Efficiency × nonstop",
					List.of(num(NumberId.EFFICIENCY, Format.percent(c.efficiency())), Part.of(" × " + two(c.perfect0()))),
					Part.of(two(c.own()) + " / s"), c.own(), x -> x[0] * x[1], c.efficiency(), c.perfect0()));
		}
		double spread = n.get(NumberId.SPREAD);
		lines.add(Sum.of(Part.of("With spread"), "Own blocks × (1 + Spread blocks)",
				List.of(Part.of(two(c.own()) + " × (1 + "), num(NumberId.SPREAD, Format.percent(spread)), Part.of(")")), Part.of(two(c.bps()) + " / s"), c.bps(), x -> x[0] * (1 + x[1]), c.own(), spread));
		lines.add(Sum.total(Part.of("Blocks"), "per second × Mining time", List.of(Part.of(two(c.bps()) + " × " + dur(c.mining()))),
				Part.of(whole(c.blocks())), c.blocks(), x -> x[0] * x[1], c.bps(), c.mining()));
		return new Section("blocks", 0, "Blocks", c.name(), Part.of(whole(c.blocks())), lines);
	}

	// ---- 5 ----
	private Section coins(Ctx c, Fiesta.State fiesta) {
		List<Line> lines = new ArrayList<>();
		ShaftModel.Shaft s = c.shaft();
		String fiestaText = switch (fiesta == null ? "?" : fiesta.name()) {
			case "NONE" -> "Off";
			case "COLE" -> "Cole: Mining Fortune × ";
			case "FLASK" -> "Flask: Mining Fortune × ";
			default -> "Not known, all your shafts together";
		};
		List<Part> fiestaParts = new ArrayList<>(List.of(Part.of(fiestaText)));
		if (fiesta == Fiesta.State.COLE || fiesta == Fiesta.State.FLASK) {
			fiestaParts.add(game(plainNumber(FiestaScale.fortune(fiesta, data)), fiesta == Fiesta.State.COLE ? "Cole's fortune" : "Fiesta Flask fortune",
					"CW Mining_Fiesta, Fiesta_Flask"));
		}
		lines.add(Sum.info(Part.of("Mining Fiesta"), "", fiestaParts, Part.of(""), 0));
		Part gpbPart = num(NumberId.GEMS_PER_BLOCK, whole(c.gpb()));
		Map<Fiesta.State, YourNumbers.StateNum> byState = fiesta == null ? null : n.fiesta().of(NumberId.GEMS_PER_BLOCK);
		YourNumbers.StateNum scaled = byState == null ? null : byState.get(fiesta);
		if (scaled != null && scaled.from() != null) {
			Fiesta.State from = scaled.from();
			Num donorNum = byState.get(from).num();
			double donor = donorNum.value();
			double ratio = FiestaScale.fortune(fiesta, data) / FiestaScale.fortune(from, data);
			lines.add(Sum.of(Part.of("Gems per block"), from.displayName() + " × fortune",
					List.of(numPart(donorNum, whole(donor), MathSheet::whole, "Gems per block, " + from.displayName(), ""), Part.of(" × " + plainNumber(ratio))), gpbPart, c.gpb(), x -> x[0] * x[1], donor, ratio));
		}
		double perCorpse = n.get(NumberId.PRISTINE_PER_CORPSE);
		lines.add(Sum.of(Part.of("Pristine"), "Pristine + Pristine per corpse × looted corpses",
				List.of(num(NumberId.FLAWED, Format.percent(n.get(NumberId.FLAWED))), Part.of(" + "),
						num(NumberId.PRISTINE_PER_CORPSE, NumberId.PRISTINE_PER_CORPSE.format(perCorpse) + "%"), Part.of(" × " + c.k())),
				Part.of(Format.percent(c.flawed())), c.flawed(), x -> x[0] + x[1] / 100 * x[2], n.get(NumberId.FLAWED), perCorpse, c.k()));
		double perTier = GemYield.RECIPE;
		long fineDrops = Math.round(perTier * perTier);
		lines.add(Sum.of(Part.of("Fine"), "Blocks × Gems per block × (1 + " + Math.round(perTier - 1) + " × Pristine) ÷ " + fineDrops,
				List.of(Part.of(whole(c.blocks()) + " × "), gpbPart, Part.of(" × " + two(1 + (perTier - 1) * c.flawed()) + " ÷ "),
						game(String.valueOf(fineDrops), Math.round(perTier) + " a tier",
								Math.round(perTier) + " Rough = 1 Flawed, " + Math.round(perTier) + " Flawed = 1 Fine")),
				Part.of(one(s.fine())), s.fine(), x -> x[0] * x[1] * (1 + (x[3] - 1) * x[2]) / (x[3] * x[3]), c.blocks(), c.gpb(), c.flawed(), perTier));
		double perFine = c.row().perFine();
		String gemName = c.row().gem().name();
		boolean flawless = prices.tier().equals("Flawless");
		if (flawless) {
			lines.add(Sum.of(Part.of("Price"), "Flawless " + prices.sell() + " ÷ " + Math.round(perTier),
					List.of(price(coins(perFine * perTier), "Flawless " + gemName + " Gemstone"), Part.of(" ÷ " + Math.round(perTier))),
					Part.of(coins(perFine) + " a Fine"), perFine, x -> x[0] / x[1], perFine * perTier, perTier));
		} else {
			lines.add(Sum.info(Part.of("Price"), "Fine " + prices.sell(), List.of(price(coins(perFine), "Fine " + gemName + " Gemstone")),
					Part.of(coins(perFine) + " a Fine"), perFine));
		}
		lines.add(Sum.of(Part.of("Gems"), "Fine × Price", List.of(Part.of(one(s.fine()) + " × " + coins(perFine))), Part.of(coins(s.gems())), s.gems(), x -> x[0] * x[1], s.fine(), perFine));
		double other = n.get(NumberId.OTHER);
		lines.add(Sum.of(Part.of("Other drops"), "a minute × Inside", List.of(num(NumberId.OTHER, coins(other)), Part.of(" × " + dur(s.seconds()))),
				Part.of(coins(s.other())), s.other(), x -> x[0] / 60 * x[1], other, s.seconds()));
		lines.add(Sum.total(Part.of("Coins"), "Gems + Other drops", List.of(Part.of(coins(s.gems()) + " + " + coins(s.other()))), Part.of(coins(s.coins())), s.coins(), x -> x[0] + x[1], s.gems(), s.other()));
		lines.add(new Say(List.of(Part.of("§7Corpse loot is in the loop, not here: you get it mined or skipped."))));
		return new Section("coins", 0, "Coins", c.name(), Part.of(coins(s.coins())), lines);
	}

	// ---- 6 ----
	private Section leaving(Ctx c) {
		List<Line> lines = new ArrayList<>();
		double expected = ShaftModel.expectedLapis(g.lapisChance());
		double cps = n.get(NumberId.COINS_PER_SPAWN);
		double loot = n.get(NumberId.LAPIS_LOOT);
		double spawn = n.get(NumberId.SPAWN);
		double skip = n.get(NumberId.NOT_MINING);
		double notVanguard = 1 - ShaftModel.vanguardChance(n, data);
		lines.add(Sum.of(Part.of("Skip all"), "(Coins per spawn + Lapis loot × Lapis a shaft × Not Vanguard) ÷ (Average spawn + Time per skip)",
				List.of(Part.of("("), num(NumberId.COINS_PER_SPAWN, coins(cps)), Part.of(" + "), num(NumberId.LAPIS_LOOT, coins(loot)), Part.of(" × "),
						jump(two(expected), "odds"), Part.of(" × " + pct(notVanguard, 1)), Part.of(") ÷ ("), num(NumberId.SPAWN, dur(spawn)), Part.of(" + "),
						num(NumberId.NOT_MINING, dur(skip)), Part.of(")")),
				Part.of(hour(g.skipAll())), g.skipAll(), x -> (x[0] + x[1] * x[2] * x[3]) / Math.max(1, x[4] + x[5]), cps, loot, expected, notVanguard, spawn,
				skip));
		lines.add(new Say(List.of(Part.of("§7Vanguard shafts have no Lapis corpses."))));
		ShaftModel.Shaft s = c.shaft();
		double rate = s.coins() / s.away();
		lines.add(Sum.of(Part.of("A cell's rate"), "Coins ÷ Time away",
				List.of(Part.of(strip(c.name()) + ", " + GuideText.lapis(c.k()) + ": " + coins(s.coins()) + " ÷ " + dur(s.away()))), Part.of(hour(rate)), rate, x -> x[0] / x[1], s.coins(), s.away()));
		lines.add(Sum.info(Part.of("Loop"), "add cells best rate first, while the loop goes up", List.of(), Part.of(""), 0));
		List<ShaftModel.Step> walk = g.walk();
		int peak = -1;
		double best = g.skipAll();
		for (int i = 0; i < walk.size(); i++) {
			if (walk.get(i).loop() > best) {
				best = walk.get(i).loop();
				peak = i;
			}
		}
		lines.add(new Walk(walkRows(walk, peak)));
		double mined = 0;
		for (int i = 0; i <= peak; i++) mined += walk.get(i).chance();
		lines.add(Sum.total(Part.of("Leaving is worth"), "the best loop",
				List.of(Part.of((peak + 1) + " of " + walk.size() + " cells, " + Format.percent(mined) + " of shafts")), Part.of("§6" + hour(g.leaving())), g.leaving(), x -> x[0], best));
		// the tile is the green-only loop (nick 11-26), cells use this one
		if (Math.abs(g.greenOnly() - g.leaving()) * 3600 >= 50_000) {
			lines.add(new Say(List.of(Part.of("§7The tab's tile says " + hour(g.greenOnly()) + ": the loop with only the green ones mined."))));
		}
		String layoutId = c.layout() == null ? null : c.layout().id();
		int at = -1;
		for (int i = 0; i < walk.size(); i++) {
			ShaftModel.Step step = walk.get(i);
			if (step.code().equals(c.row().gem().code()) && Objects.equals(step.layout(), layoutId) && step.lapis() == c.k()) at = i;
		}
		if (at >= 0) {
			lines.add(new Say(List.of(Part.of("§7" + strip(c.name()) + ", " + GuideText.lapis(c.k()) + " is number " + (at + 1)
					+ (at <= peak ? "." : ", past the stop.")))));
		}
		return new Section("leave", 0, "Leaving is worth", "", Part.of(hour(g.leaving())), lines);
	}

	// top 4, the rows around the stop, the 1st that lowers it
	private List<WalkRow> walkRows(List<ShaftModel.Step> walk, int peak) {
		List<WalkRow> rows = new ArrayList<>();
		int top = Math.min(4, walk.size());
		for (int i = 0; i < top; i++) rows.add(walkRow(walk.get(i), i, peak));
		int from = Math.max(top, peak - 1);
		int to = Math.min(walk.size() - 1, peak + 1);
		if (from > top && from <= to) rows.add(new WalkRow(-1, "§8… " + (from - top) + " more", "", "", "", false));
		for (int i = from; i <= to; i++) rows.add(walkRow(walk.get(i), i, peak));
		return rows;
	}

	private WalkRow walkRow(ShaftModel.Step step, int i, int peak) {
		String name = shaftName(step.layout(), step.code());
		return new WalkRow(i + 1, names.colorCode(step.code()) + name + "§f, " + GuideText.lapis(step.lapis()), hour(step.rate()),
				pct(step.chance(), 2), hour(step.loop()), i > peak);
	}

	// ---- 7 ----
	private Section odds(Ctx c) {
		List<Line> lines = new ArrayList<>();
		double extra = n.get(NumberId.EXTRA_CORPSE);
		double third = data.value("third_corpse");
		int base = (int) data.value("corpses_base");
		double[] corpses = {(1 - third) * (1 - extra), third * (1 - extra) + (1 - third) * extra, third * extra};
		lines.add(Sum.of(Part.of("Corpses"), base + ", a 3rd half the time, Extra corpse chance adds 1",
				List.of(game(String.valueOf(base), "Corpses", "Research 11"), Part.of(", "), game(Format.percent(third), "Third corpse", "Wiki, fits your journal"),
						Part.of(", "), num(NumberId.EXTRA_CORPSE, Format.percent(extra))),
				Part.of(base + ": " + Format.percent(corpses[0]) + "  " + (base + 1) + ": " + Format.percent(corpses[1]) + "  " + (base + 2) + ": "
						+ Format.percent(corpses[2])), corpses[0], x -> (1 - x[0]) * (1 - x[1]), third, extra));
		double[] chance = g.lapisChance();
		StringBuilder spread = new StringBuilder();
		for (int k = 0; k < chance.length; k++) {
			if (k > 0) spread.append("  ");
			spread.append(k).append(": ").append(pct(chance[k], 1));
		}
		double expected = ShaftModel.expectedLapis(chance);
		lines.add(Sum.info(Part.of("Lapis"), "each corpse at Lapis share", List.of(num(NumberId.LAPIS_SHARE, Format.percent(n.get(NumberId.LAPIS_SHARE)))),
				Part.of(spread.toString()), 0));
		lines.add(Sum.of(Part.of("Lapis a shaft"), "average", List.of(), Part.of(two(expected)), expected, x -> {
			double sum = 0;
			for (int k = 0; k < x.length; k++) sum += k * x[k];
			return sum;
		}, chance));
		GameData.Gem gem = c.row().gem();
		double type = c.row().chance();
		String spawnGem = n.spawnGem();
		double types = data.value("shaft_types");
		if (spawnGem == null) {
			lines.add(Sum.of(Part.of("Shaft type"), "1 ÷ shaft types", List.of(Part.of("1 ÷ "), game(Format.number(Math.round(types)), "Shaft types",
					"CW Glacite_Mineshafts")), Part.of(pct(type, 2)), type, x -> 1 / x[0], types));
		} else if (spawnGem.equals(gem.code()) && n.num(NumberId.SPAWN_GEM).source() == Source.START) {
			// where the 32% comes from
			double weight = data.value("type_weight");
			double last = data.value("last_block_weight");
			lines.add(Sum.of(Part.of("Shaft type"), "your spawn gem, last block rule: (weight + last block) ÷ (types × weight + last block)",
					List.of(Part.of("("), game(plainNumber(weight), "Weight per type", "CW Glacite_Mineshafts"), Part.of(" + "),
							game(plainNumber(last), "Last block weight", "CW Glacite_Mineshafts, unconfirmed"), Part.of(") ÷ ("),
							game(Format.number(Math.round(types)), "Shaft types", "CW Glacite_Mineshafts"), Part.of(" × " + plainNumber(weight) + " + "
									+ plainNumber(last) + ")")),
					Part.of(pct(type, 2)), type, x -> (x[0] + x[1]) / (x[2] * x[0] + x[1]), weight, last, types));
		} else if (spawnGem.equals(gem.code())) {
			lines.add(Sum.of(Part.of("Shaft type"), "your spawn gem", List.of(num(NumberId.SPAWN_GEM, Format.percent(n.get(NumberId.SPAWN_GEM)))),
					Part.of(pct(type, 2)), type, x -> x[0], n.get(NumberId.SPAWN_GEM)));
		} else {
			lines.add(Sum.of(Part.of("Shaft type"), "(100% − spawn gem share) ÷ " + Math.round(types - 1),
					List.of(Part.of("(100% − "), num(NumberId.SPAWN_GEM, Format.percent(n.get(NumberId.SPAWN_GEM))), Part.of(") ÷ "),
							game(Format.number(Math.round(types - 1)), "Shaft types", Math.round(types) + ", the rest share it, CW Glacite_Mineshafts")),
					Part.of(pct(type, 2)), type, x -> (1 - x[0]) / (x[1] - 1), n.get(NumberId.SPAWN_GEM), types));
		}
		boolean multi = c.layouts().size() > 1;
		if (multi) {
			lines.add(Sum.info(Part.of("Layout"), strip(c.name()) + " share of " + gem.name(), List.of(),
					oddsPart(c.layout(), strip(c.name()), gem.name(), c.weight(), true), c.weight()));
		}
		double cell = type * c.weight() * chance[c.k()];
		lines.add(Sum.total(Part.of("This cell"), multi ? "Shaft type × Layout × Lapis" : "Shaft type × Lapis",
				List.of(Part.of(pct(type, 2) + (multi ? " × " + Format.percent(c.weight()) : "") + " × " + pct(chance[c.k()], 1))), Part.of(pct(cell, 2)), cell, x -> x[0] * x[1] * x[2], type, c.weight(), chance[c.k()]));
		return new Section("odds", 0, "How often", "", Part.of(pct(cell, 2)), lines);
	}

	// ---- 8 ----
	private Section campfire(Ctx c) {
		List<Line> lines = new ArrayList<>();
		ShaftModel.Shaft s = c.shaft();
		if (g.campfireCost() == null || s.campfire() == null) {
			lines.add(new Say(List.of(Part.of("§7No Bazaar price for a campfire yet"))));
			return new Section("campfire", 0, "Campfire", c.name(), Part.of(""), lines);
		}
		double leaving = g.leaving();
		double full = n.get(NumberId.CAMPFIRE);
		boolean cut = c.campfire() < full - 0.5;
		lines.add(Sum.info(Part.of("Adds"), "Campfire adds, cut where the route ends", List.of(),
				cut ? Part.of("§e" + dur(c.campfire())) : jump(dur(c.campfire()), "freeze"), c.campfire()));
		double other = n.get(NumberId.OTHER);
		double extraRate = c.mining() <= 0 ? 0 : s.gems() / c.mining() + other / 60;
		lines.add(Sum.of(Part.of("Extra rate"), "Gems ÷ Mining time + Other drops",
				List.of(Part.of(coins(s.gems()) + " ÷ " + dur(c.mining()) + " + " + coins(other) + " a minute")), Part.of(hour(extraRate)), extraRate, x -> x[1] <= 0 ? 0 : x[0] / x[1] + x[2] / 60, s.gems(), c.mining(), other));
		double earns = c.campfire() * (extraRate - leaving);
		lines.add(Sum.of(Part.of("Earns"), "(Extra rate − Leaving is worth) × Adds",
				List.of(Part.of("(" + hour(extraRate) + " − " + hour(leaving) + ") × " + dur(c.campfire()))), Part.of(coins(earns)), earns, x -> (x[0] - x[1]) * x[2], extraRate, leaving, c.campfire()));
		double cost = g.campfireCost();
		lines.add(Sum.info(Part.of("Costs"), "Refined Umber + 16 Match Sticks", List.of(),
				new Part(coins(cost), Mark.GAME, List.of("§fA campfire", Mark.GAME.line(), "§7Bazaar insta-buy", "§8Settings, Coins"), null, -1), cost));
		double gain = s.campfire();
		lines.add(Sum.total(Part.of("Campfire gain"), "Earns − Costs", List.of(Part.of(coins(earns) + " − " + coins(cost))),
				Part.of(signed(gain, g.band())), gain, x -> x[0] - x[1], earns, cost));
		return new Section("campfire", 0, "Campfire", c.name(), Part.of(signed(gain, g.band())), lines);
	}

	// ---- 9 ----
	private Section key(Ctx c) {
		List<Line> lines = new ArrayList<>();
		ShaftModel.Shaft s = c.shaft();
		double perTier = GemYield.RECIPE;
		double perCorpse = n.get(NumberId.PRISTINE_PER_CORPSE);
		double perFine = c.row().perFine();
		lines.add(Sum.of(Part.of("Pristine"),
				"Blocks × Gems per block × " + Math.round(perTier - 1) + " × " + plainNumber(perCorpse) + "% ÷ " + Math.round(perTier * perTier) + " × Price",
				List.of(Part.of(whole(c.blocks()) + " × " + whole(c.gpb()) + " × " + Math.round(perTier - 1) + " × " + plainNumber(perCorpse) + "% ÷ "
						+ Math.round(perTier * perTier) + " × " + coins(perFine))),
				Part.of(coins(s.pristine())), s.pristine(), x -> x[0] * x[1] * (x[2] - 1) * x[3] / 100 / (x[2] * x[2]) * x[4], c.blocks(), c.gpb(), perTier, perCorpse, perFine));
		double loot = g.keyLoot();
		lines.add(Sum.info(Part.of("Loot"), "", List.of(), num(NumberId.KEY_LOOT, coins(loot)), loot));
		List<String> types = new ArrayList<>(g.keyCosts().keySet());
		types.sort(null);
		for (String type : types) {
			double key = g.keyCosts().get(type);
			Double gain = g.keyGain(c.lr(), c.k(), type);
			if (gain == null) continue;
			lines.add(Sum.of(Part.of(type + " key"), "Pristine + Loot − Key",
					List.of(Part.of(coins(s.pristine()) + " + " + coins(loot) + " − "),
							new Part(coins(key), Mark.GAME, List.of("§f" + type + " Key", Mark.GAME.line(), "§7Bazaar insta-buy", "§8Settings, Coins"), null, -1)),
					Part.of(signed(gain, g.keyBand())), gain, x -> x[0] + x[1] - x[2], s.pristine(), loot, key));
		}
		if (types.isEmpty()) lines.add(new Say(List.of(Part.of("§7No Bazaar price for keys yet"))));
		if (c.row().mineFrom() == null) {
			lines.add(new Say(List.of(Part.of("§7You skip it at every Lapis count, so the tab shows Loot − Key."))));
		}
		lines.add(new Say(List.of(Part.of("§7Green from "), num(NumberId.KEY_CLOSE_CALL, coins(g.keyBand())), Part.of("§7."))));
		return new Section("key", 0, "Key corpse", c.name() + ", looted at the start", Part.of(""), lines);
	}

	// ---- 10 ----
	private Section live(Ctx c) {
		List<Line> lines = new ArrayList<>();
		boolean real = moment != null;
		double freeze = n.get(NumberId.FREEZE);
		double usual = prior != null ? prior : ColdModel.perColdAt(freeze);
		Moment m = real ? moment : example(c, usual);
		ShaftModel.Row row = g.row(m.id().type(), m.id().variant());
		int lapis = Verdict.lapis(m.corpses());
		String name = shaftName(m.id());
		double inside = m.insideMillis() / 1000.0;
		int cold = m.steps().isEmpty() ? 0 : Math.abs(m.steps().getLast().cold());
		String campfires = m.placed() == 0 ? "no campfire" : m.placed() == 1 ? "1 campfire placed" : m.placed() + " campfires placed";
		if (real) {
			lines.add(new Say(List.of(Part.of("§7Your shaft now: " + name + ", " + clock(inside) + " inside, cold " + cold + ", " + GuideText.lapis(lapis)
					+ ", " + campfires + "."))));
		} else {
			lines.add(new Say(List.of(Part.of("§7Example: " + clock(inside) + " inside, cold " + cold + " at your usual pace, " + campfires + ", "
					+ GuideText.lapis(lapis) + ". In a " + c.row().gem().name() + " shaft it shows yours."))));
		}
		// freeze in
		lines.add(new Sub("Freeze in"));
		Double pacePrior = prior != null || !real ? usual : null;
		Long at = FreezeClock.freezeAt(m.steps(), pacePrior);
		FreezeClock.Fit fit = FreezeClock.fit(m.steps(), pacePrior);
		Part result = Part.of("");
		if (at == null || fit == null) {
			lines.add(new Say(List.of(Part.of("§7Too few cold changes yet to tell, or Surveyor started mid shaft."))));
		} else {
			double pace = fit.perCold();
			if (fit.kept() > 0 && fit.prior() != null) {
				double w = FreezeClock.PRIOR_WEIGHT;
				lines.add(Sum.of(Part.of("Pace"), "(last steps of +1 cold × their average + " + plainNumber(w) + " × your usual pace) ÷ (steps + "
						+ plainNumber(w) + ")",
						List.of(Part.of("(" + fit.kept() + " × " + two(fit.mean()) + "s + " + plainNumber(w) + " × "), usualPart(usual),
								Part.of(") ÷ " + plainNumber(fit.kept() + w))),
						Part.of(two(pace) + "s a cold"), pace, x -> (x[0] * x[1] + x[3] * x[2]) / (x[0] + x[3]), fit.kept(), fit.mean(), fit.prior(), w));
			} else if (fit.kept() > 0) {
				lines.add(Sum.of(Part.of("Pace"), "average of the last steps of +1 cold", List.of(Part.of(fit.kept() + " steps")),
						Part.of(two(pace) + "s a cold"), pace, x -> x[0], fit.mean()));
			} else {
				lines.add(Sum.of(Part.of("Pace"), "your usual pace, no steps yet", List.of(usualPart(usual)), Part.of(two(pace) + "s a cold"), pace, x -> x[0], fit.prior()));
			}
			lines.add(new Say(List.of(Part.of("§7The last " + FreezeClock.WINDOW + " steps count, steps under " + plainNumber(FreezeClock.TOO_FAST)
					+ " or over " + plainNumber(FreezeClock.TOO_SLOW) + " times the middle one left out (mob hits, campfires): " + fit.kept() + " of "
					+ fit.gaps() + " kept."))));
			ColdStep last = m.steps().isEmpty() ? new ColdStep(0, 0) : m.steps().getLast();
			int level = Math.abs(last.cold());
			double atSeconds = at / 1000.0;
			lines.add(Sum.of(Part.of("Freeze at"), "last cold change + the cold left at the pace",
					List.of(Part.of(clock(last.millis() / 1000.0) + ", " + Math.max(0, ColdModel.FREEZE_COLD - level) + " cold left × " + two(pace) + "s")),
					Part.of(clock(atSeconds)), atSeconds, x -> x[1] >= ColdModel.FREEZE_COLD ? x[0] : ColdModel.seconds(ColdModel.exposure(x[0]) + (ColdModel.FREEZE_COLD - x[1]) * x[2]), last.millis() / 1000.0, level, pace));
			double in = Math.max(0, atSeconds - inside);
			lines.add(Sum.total(Part.of("Freeze in"), "Freeze at − now", List.of(Part.of(clock(atSeconds) + " − " + clock(inside))), Part.of(dur(in)), in, x -> Math.max(0, x[0] - x[1]), atSeconds, inside));
			result = Part.of(dur(in));
		}
		// entry title
		lines.add(new Sub("Entry title and Shaft gain"));
		Verdict verdict = Verdict.of(g, n, m.id(), m.corpses());
		if (verdict == null) {
			lines.add(new Say(List.of(Part.of(n.ownPace() ? "§7No price for its gems yet."
					: "§7Shows once your own pace is tracked: Efficiency, Gems per block and ticks from a mined shaft."))));
		} else {
			double gain = row.lapis().get(lapis).gain();
			boolean same = row == c.lr() && lapis == c.k();
			String text = signed(verdict.gain(), g.band());
			lines.add(Sum.of(Part.of("Shaft gain"), "the cell for this layout and its Lapis count",
					List.of(Part.of(name + ", " + GuideText.lapis(lapis) + ": "), Part.of(verdict.text())),
					same ? jump(Coins.signed(verdict.gain()), "gain") : Part.of(text), verdict.gain(), x -> x[0], gain));
		}
		// campfires
		lines.add(new Sub("Campfire gain"));
		double setup = c.setup();
		double freezeMining = c.fullMining();
		boolean said = false;
		for (int placed = m.placed(); placed <= m.placed() + 1; placed++) {
			Double gain = Verdict.campfire(g, n, m.id(), m.corpses(), placed);
			if (gain == null) {
				if (!said) lines.add(new Say(List.of(Part.of("§7Needs your own pace and a campfire price."))));
				said = true;
				continue;
			}
			ShaftModel.Shaft shaft = row.lapis().get(lapis);
			double after = Math.max(0, shaft.route() - freezeMining);
			double extra = Math.min(ColdModel.campfireSeconds(freeze, placed + 1), after) - Math.min(ColdModel.campfireSeconds(freeze, placed), after);
			double cost = g.campfireCost();
			lines.add(Sum.of(Part.of(ordinal(placed + 1) + " campfire"),
					placed == m.placed() ? "Adds × (Extra rate − Leaving is worth) − Costs" : "same, it adds less",
					List.of(Part.of(dur(extra) + " × " + hour(shaft.extraSecond()) + " − " + coins(cost))), Part.of(signed(gain, g.band())), gain, x -> x[0] * x[1] - x[2], extra, shaft.extraSecond(), cost));
		}
		// keys
		lines.add(new Sub("Key corpse, looted now"));
		double left = Verdict.left(g, n, m.id(), m.insideMillis(), m.placed());
		double route = row.lapis().getFirst().route();
		double mining = Math.min(freezeMining, route);
		double done = Math.max(0, inside - setup);
		double until = Math.min(freezeMining + ColdModel.campfireSeconds(freeze, m.placed()), route);
		lines.add(Sum.of(Part.of("Mining left"), "(Mining time, campfires in − mined so far) ÷ Mining time",
				List.of(Part.of("(" + dur(until) + " − " + dur(done) + ") ÷ " + dur(mining))), Part.of(Format.percent(left)), left, x -> x[2] <= 0 ? 0 : Math.max(0, (x[0] - x[1]) / x[2]), until, done, mining));
		boolean any = false;
		boolean leaving = Verdict.leaving(g, n, m.id(), m.corpses(), m.placed(), m.mining());
		for (String type : m.keys()) {
			Double gain = Verdict.keyNow(g, n, m.id(), m.corpses(), type, m.insideMillis(), m.placed(), m.mining());
			Double key = g.keyCosts().get(type);
			if (gain == null || key == null) continue;
			any = true;
			double pristine = row.lapis().get(lapis).pristine();
			double loot = g.keyLoot();
			if (leaving) {
				lines.add(Sum.of(Part.of(type + " key"), "Loot − Key, you skip it", List.of(Part.of(coins(loot) + " − " + coins(key))),
						Part.of(signed(gain, g.keyBand())), gain, x -> x[0] - x[1], loot, key));
				continue;
			}
			lines.add(Sum.of(Part.of(type + " key"), "Loot + Pristine × Mining left − Key",
					List.of(Part.of(coins(loot) + " + " + coins(pristine) + " × " + Format.percent(left) + " − " + coins(key))),
					Part.of(signed(gain, g.keyBand())), gain, x -> x[0] + x[1] * Math.max(0, x[2]) - x[3], loot, pristine, left, key));
		}
		if (!any) lines.add(new Say(List.of(Part.of(real && m.keys().isEmpty() ? "§7No key corpse left to loot." : "§7No key price or pace yet."))));
		return new Section("live", 0, "In a shaft", real ? "your shaft now" : "an example moment", result, lines);
	}

	// 6:00 inside (half the freeze if shorter), cold at ur usual pace, no campfire, the cell's lapis
	private Moment example(Ctx c, double pace) {
		GameData.Gem gem = c.row().gem();
		ShaftId id = c.layout() == null ? new ShaftId(gem.code(), gem.code(), null) : new ShaftId(c.layout().id(), gem.code(), c.layout().variant());
		List<Corpse> corpses = new ArrayList<>();
		for (int i = 0; i < c.k(); i++) corpses.add(new Corpse(CorpseType.LAPIS.label(), true));
		for (int i = c.k(); i < 2; i++) corpses.add(new Corpse(CorpseType.UMBER.label(), false));
		double inside = Math.min(EXAMPLE_SECONDS, n.get(NumberId.FREEZE) / 2);
		List<ColdStep> steps = new ArrayList<>();
		steps.add(new ColdStep(0, 0));
		for (int level = 1; level < ColdModel.FREEZE_COLD; level++) {
			double at = ColdModel.seconds(level * pace);
			if (at > inside) break;
			steps.add(new ColdStep(Math.round(at * 1000), -level));
		}
		List<String> keys = new ArrayList<>(g.keyCosts().keySet());
		Collections.sort(keys);
		return new Moment(id, corpses, Math.round(inside * 1000), steps, 0, keys, true);
	}

	// display choice, like the mockup
	private static final double EXAMPLE_SECONDS = 360;

	private Part usualPart(double usual) {
		Num freeze = n.num(NumberId.FREEZE);
		boolean fromFreeze = prior == null || freeze.source() != Source.START;
		return new Part(two(usual) + "s", Mark.CALCULATED, List.of("§fYour usual cold pace", Mark.CALCULATED.line(),
				"§7" + (fromFreeze ? "From Freeze after, " + clock(n.get(NumberId.FREEZE)) : "From your last cold shafts in the journal")), null, -1);
	}

	// "Peridot 2", a gem w/ 1 layout just its name
	private String shaftName(ShaftId id) {
		return shaftName(id.id(), id.type());
	}

	private String shaftName(String layoutId, String code) {
		GameData.Layout layout = data.layout(layoutId);
		boolean multi = layout != null && layouts(g, data, code).size() > 1;
		return multi ? Layouts.name(names, layout) : data.gem(code).name();
	}

	private static String ordinal(int n) {
		return switch (n) {
			case 1 -> "1st";
			case 2 -> "2nd";
			case 3 -> "3rd";
			default -> n + "th";
		};
	}

	// ---- 11 ----
	private Section yours(Ctx c) {
		List<Line> lines = new ArrayList<>();
		lines.add(new Say(List.of(Part.of("§7Set by you if typed, else Tracked once there is enough, else Calculated or the Starting value."))));
		String range = scope.range();
		String mined = scope.minedShafts() > 0 ? "newest " + scope.minedShafts() + " mined" : range;
		String freezes = scope.minedShafts() > 0 ? "your newest" : range;
		String every = "every shaft";
		String factor = plainNumber(data.value("tick_factor"));
		int tier = GemYield.RECIPE;
		String state = n.fiesta().now() == null ? "" : ", per Fiesta state";
		lines.add(new Sub("How you play"));
		yourLine(lines, NumberId.SPAWN, "middle per session with " + Learner.MIN_SESSION_SPAWNS + " spawns, then middle of the sessions", range);
		yourLine(lines, NumberId.NOT_MINING, "entry to next entry after a skip, minus the spawn, from " + Learner.MIN_SPAWNS, range);
		mixLine(lines, NumberId.BACK_MINED, "exit of a mined shaft to next entry, minus the spawn, middle", range, "the starting value");
		lines.add(new Say(List.of(Part.of("§7Both leave out gaps with a saved break and gaps over " + Learner.MAX_CYCLE_MILLIS / 60_000
				+ " minutes. A skip is under " + Learner.SKIPPED_MILLIS / 60_000 + " minutes inside."))));
		yourLine(lines, NumberId.COINS_PER_SPAWN, "coins mined outside shafts ÷ spawns, from " + Learner.MIN_SPAWNS + state, range);
		yourLine(lines, NumberId.EFFICIENCY, "blocks against nonstop mining, from the 1st gem block, middle", mined);
		yourLine(lines, NumberId.STEP_CLOSE, "× one player's measured time per close step, for the route's efficiency", "");
		yourLine(lines, NumberId.STEP_MOVES, "× one player's measured time per move", "");
		yourLine(lines, NumberId.SETUP, "entry to the 1st gem block, middle", mined);
		yourLine(lines, NumberId.BOOST, "time in Mining Speed Boost ÷ mining time, middle", mined);
		yourLine(lines, NumberId.LAPIS_LOOT, "average loot per Lapis corpse, Pristine out, from " + Learner.MIN_CORPSES, every);
		yourLine(lines, NumberId.OTHER, "Glossy, Scrap, Fossil Essence and the rest ÷ minutes inside, middle" + state, mined);
		lines.add(new Sub("Your gear"));
		for (int strength : data.strengths()) {
			NumberId id = YourNumbers.ticksOf(strength);
			YourNumbers.Open open = n.open(id);
			String how = "middle of your newest " + Layouts.LAST_SHAFTS + " per gem since the newest patch, else from your mining speed";
			if (open == null) yourLine(lines, id, how, mined);
			else lines.add(Sum.info(Part.of(id.displayName()), how, List.of(Part.of(open.text() + " in your speed range")),
					num(id, id.format(n.get(id)) + " ?"), n.get(id)));
		}
		if (n.speed() != null) {
			Num speed = n.speed().num();
			if (speed.source() == Source.START) {
				lines.add(Sum.info(Part.of("Mining speed"), "a starting guess", List.of(), numPart(speed, Format.number(Math.round(speed.value())), MathSheet::whole, "Mining speed", ""),
						speed.value()));
			} else {
				lines.add(speedLine(List.of(Part.of(speedRange(n.speed()) + ", " + mined))));
			}
		}
		yourLine(lines, NumberId.BOOST_TICKS, "middle on Jasper and BP9 gems since the newest patch", mined);
		yourLine(lines, NumberId.SPREAD, "spread blocks ÷ own blocks, middle", mined);
		yourLine(lines, NumberId.GEMS_PER_BLOCK, "Fine × " + tier * tier + " ÷ (blocks × (1 + " + (tier - 1) + " × Pristine)), middle" + state, mined);
		yourLine(lines, NumberId.FLAWED, "Flawed ÷ (Rough + Flawed) − each shaft's Pristine per corpse × looted, middle", mined);
		// only move Other drops worked out from another fiesta state
		yourLine(lines, NumberId.REFINED_MIND, "+" + plainNumber(data.value("refined_mind_glossy") * 100) + "% Glossy chance per level", "Settings, Journal");
		yourLine(lines, NumberId.GLOSSY_FORTUNE, "+" + plainNumber(data.value("glossy_fortune_glossy") * 100) + "% Glossy chance per level, × "
				+ plainNumber(data.value("flask_glossy_fortune")) + " with a Fiesta Flask", "Settings, Journal");
		lines.add(new Sub("Your shafts"));
		yourLine(lines, NumberId.FREEZE, "cold pace of the shafts you froze in or left at " + FreezeClock.MIN_EXIT_COLD + " cold or more, " + ColdModel.CAMPFIRE_COLD
				+ " more cold per full campfire, middle", freezes);
		yourLine(lines, NumberId.CAMPFIRE, ColdModel.CAMPFIRE_COLD + " more cold at your Freeze after pace", "Freeze after");
		mixLine(lines, NumberId.SPAWN_GEM, "your spawn gem's share of the shafts its portals gave", range, "the last block rule");
		mixLine(lines, NumberId.EXTRA_CORPSE, "shafts with an extra corpse", every, "the starting value");
		mixLine(lines, NumberId.LAPIS_SHARE, "Lapis ÷ corpses, Vanguard out", every, "the starting value");
		yourLine(lines, NumberId.EXTRA_ROLL, "corpses with a bonus drop, from " + Learner.MIN_LOOTS, every);
		yourLine(lines, NumberId.PRISTINE_PER_CORPSE, "Frozen Perfection over your block hits, average", mined);
		yourLine(lines, NumberId.KEY_LOOT, "wiki loot table at your prices, or your average from " + Learner.MIN_KEY_CORPSES, "Settings, Journal");
		yourLine(lines, NumberId.CLOSE_CALL, "a gain from 0 up to this shows yellow", "");
		yourLine(lines, NumberId.KEY_CLOSE_CALL, "the same for key corpses", "");
		if (c.layout() != null) {
			YourNumbers.LayoutNum ln = n.layouts().get(c.layout().id());
			lines.add(new Sub("Layout " + strip(c.name())));
			String group = Layouts.groupName(names, c.layout(), data);
			if (ln.preset() != null) {
				lines.add(Sum.info(Part.of("Route's efficiency"),
						"(boost ÷ (Ticks in boost + close in boost + moves) + rest ÷ (Ticks + close + moves)) ÷ nonstop, close and moves = "
								+ "lost ticks per block on the simulated route × your Step costs",
						List.of(Part.of("close " + two(c.layout().card().close()) + " × " + NumberId.STEP_CLOSE.format(n.get(NumberId.STEP_CLOSE)) + ", in boost "
								+ two(c.layout().card().closeBoost()) + ", moves " + two(c.layout().card().moves()) + " × "
								+ NumberId.STEP_MOVES.format(n.get(NumberId.STEP_MOVES)))),
						Part.of(Layouts.format(ln.preset())), ln.preset()));
				Num level = n.level(ln);
				if (level != null) {
					String how = switch (level.source()) {
						case SET -> "the Efficiency you set ÷ the mean route";
						case TRACKED -> "shaft efficiency ÷ its layout's route, middle";
						default -> "1 until you mine a shaft";
					};
					lines.add(Sum.info(Part.of("Your level"), how, level.basis() > 0 ? List.of(Part.of(rests(level, mined))) : List.of(),
							numPart(level, pct(level.value(), 1), x -> pct(x, 1), "Your level", "How your efficiency compares with the routes'"), level.value()));
					lines.add(Sum.of(Part.of("Route for you"), "Route's efficiency × Your level, 100% at most",
							List.of(Part.of(Layouts.format(ln.preset()) + " × " + pct(level.value(), 1))), Part.of(Layouts.format(n.scaled(ln))), n.scaled(ln),
							x -> Math.min(1, x[0] * x[1]), ln.preset(), level.value()));
				}
			}
			lines.add(Sum.info(Part.of("Efficiency"), "middle of your last " + Layouts.LAST_SHAFTS + " mined shafts on " + group + ", from "
					+ Layouts.MIN_SHAFTS + (ln.preset() != null ? ", mixed with the route for you until " + Layouts.LAST_SHAFTS + ", else the route for you" : ", else your Efficiency"),
					List.of(Part.of(rests(ln.efficiency(), "every mined shaft"))),
					numPart(ln.efficiency(), Layouts.format(ln.efficiency().value()), Layouts::format, group + " efficiency", ""), ln.efficiency().value()));
			Num route = ln.route();
			lines.add(Sum.info(Part.of("Route"), "middle of the last " + Layouts.LAST_SHAFTS + " you left with cold to spare (warmer than "
					+ Layouts.ROUTE_COLD + "), from " + Layouts.MIN_ROUTE_SHAFTS + ", else simulated. Goes up if you broke more",
					List.of(Part.of(rests(route, "every mined shaft"))), numPart(route, route.value() > 0 ? Layouts.formatRoute(route.value()) : "no limit", Layouts::formatRoute,
							Layouts.routeName(names, c.layout()) + " route", routeHint(route)), route.value()));
			String gem = c.row().gem().name();
			lines.add(Sum.info(Part.of("Odds"), "share of the " + gem + " shafts, from " + Layouts.MIN_GEM_SHAFTS + ", even until then",
					List.of(Part.of(ln.seen() + " of " + ln.gemShafts() + " " + gem + " shafts")), oddsPart(c.layout(), strip(c.name()), gem, c.weight(), false),
					c.weight()));
		}
		return new Section("yours", 0, "Your numbers", "", Part.of(""), lines);
	}

	// n of full yours, the start fills the rest (your-numbers-design.md 4.5)
	private void mixLine(List<Line> lines, NumberId id, String how, String from, String start) {
		Num num = n.num(id);
		if (num == null) return;
		YourNumbers.Mixed mix = num.mixed();
		int full = Learner.full(id);
		String rule = how + ", " + start + " fills the rest until " + full;
		if (mix == null || num.source() != Source.TRACKED || num.tracked() == null) {
			yourLine(lines, id, rule, from);
			return;
		}
		int count = num.basis();
		double own = num.tracked();
		String shown = "(" + count + " × " + id.format(own) + " + " + (full - count) + " × " + id.format(mix.start()) + ") ÷ " + full;
		lines.add(Sum.of(Part.of(id.displayName()), how + ", (n × yours + (" + full + " − n) × " + start + ") ÷ " + full,
				List.of(Part.of(from.isEmpty() ? shown : shown + ", " + from)), num(id, id.format(num.value())), num.value(),
				x -> (x[0] * x[1] + (x[3] - x[0]) * x[2]) / x[3], count, own, mix.start(), full));
	}

	private void yourLine(List<Line> lines, NumberId id, String how, String from) {
		Num num = n.num(id);
		if (num == null) return;
		lines.add(Sum.info(Part.of(id.displayName()), how, from.isEmpty() && num.basis() == 0 ? List.of() : List.of(Part.of(rests(num, from))),
				num(id, id.format(num.value())), num.value()));
	}

	// "38 spawns, Last 5 sessions"
	private static String rests(Num num, String from) {
		if (num.basis() <= 0) return from;
		String what = num.basis() + " " + num.unit();
		return from.isEmpty() ? what : what + ", " + from;
	}

	// middle of the speeds all ur ticks allow, no top = what min ticks says (your-numbers-design.md 4.4)
	private Sum speedLine(List<Part> numbers) {
		YourNumbers.Speed range = n.speed();
		Num speed = range.num();
		String factor = plainNumber(data.value("tick_factor"));
		double min = data.value("min_ticks");
		String text = Format.number(Math.round(speed.value()));
		List<String> tip = new ArrayList<>(List.of("§fMining speed", speed.source().mark().line(), "§7Between " + speedRange(range)));
		tip.add("§7From your ticks since the newest patch");
		return Sum.of(Part.of("Mining speed"), "middle of the speeds all your ticks allow, T on strength S: S × " + factor + " ÷ (T + 0.5) to S × " + factor
				+ " ÷ (T − 0.5), no top at " + (int) min, numbers, new Part(text, speed.source().mark(), List.copyOf(tip), null, -1),
				speed.value(), x -> Double.isInfinite(x[1]) ? x[0] * (x[2] + 0.5) / x[2] : (x[0] + x[1]) / 2, range.low(), range.high(), min);
	}

	// "10,588 to 11,429"
	private static String speedRange(YourNumbers.Speed range) {
		String low = Format.number(Math.round(range.low()));
		return Double.isInfinite(range.high()) ? "over " + low : low + " to " + Format.number(Math.round(range.high()));
	}

	// ---- parts ----
	private Part num(NumberId id, String text) {
		return numPart(n.num(id), text, id::format, id.displayName(), "");
	}

	// format = how the tracked value shows when typed over
	private Part numPart(Num num, String text, DoubleFunction<String> format, String name, String hint) {
		Mark mark = num.source().mark();
		List<String> tip = new ArrayList<>();
		tip.add("§f" + name);
		tip.add(sourceLine(num));
		if (num.source() == Source.SET && num.tracked() != null) tip.add("§7Tracked: " + strip(format.apply(num.tracked())));
		if (!hint.isEmpty()) tip.add("§7" + hint);
		return new Part(text, mark, List.copyOf(tip), null, -1);
	}

	private static String sourceLine(Num num) {
		return num.source().mark().line() + switch (num.source()) {
			case TRACKED -> num.basis() == 0 ? "" : " from " + num.basis() + " " + num.unit();
			case START -> ", nothing tracked yet";
			default -> "";
		};
	}

	private static Part game(String text, String name, String source) {
		return new Part(text, Mark.GAME, List.of("§f" + name, Mark.GAME.line(), "§7" + source), null, -1);
	}

	private Part price(String text, String item) {
		return new Part(text, Mark.GAME, List.of("§f" + item, Mark.GAME.line(), prices.sell().equals("NPC") ? "§7NPC sell price" : "§7Bazaar " + prices.sell(), "§8Settings, Coins"), null, -1);
	}

	private static Part jump(String text, String section) {
		return new Part(text, null, List.of(), section, -1);
	}

	// ---- text ----
	static String strip(String text) {
		return TextPatterns.strip(text);
	}

	static String join(List<Part> parts) {
		StringBuilder t = new StringBuilder();
		for (Part part : parts) t.append(part.text());
		return t.toString();
	}

	// coloured by the close call band
	private static String signed(double gain, double band) {
		return GuideText.colour(gain, band) + Coins.signed(gain);
	}

	private static String coins(double value) {
		return Coins.format(value);
	}

	private static String hour(double perSecond) {
		return Coins.format(perSecond * 3600) + " / h";
	}

	private static String dur(double seconds) {
		return Format.duration(Math.round(seconds) * 1000);
	}

	private static String clock(double seconds) {
		return NumberId.FREEZE.format(seconds);
	}

	private static String whole(double value) {
		return Format.number(Math.round(value));
	}

	private static String one(double value) {
		return Format.decimal(value);
	}

	private static String two(double value) {
		return String.format(Locale.ROOT, "%.2f", value);
	}

	private static String ticks(double value) {
		return NumberId.TICKS_4000.format(value);
	}

	// 1.25, 2, 1.5
	private static String plainNumber(double value) {
		String text = String.format(Locale.ROOT, "%.2f", value);
		return text.replaceAll("\\.?0+$", "");
	}

	private static String pct(double fraction, int decimals) {
		return String.format(Locale.ROOT, "%." + decimals + "f%%", fraction * 100);
	}
}
