package dev.skysurveyor.tools;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import dev.skysurveyor.calc.GuideRun;
import dev.skysurveyor.data.Patches;
import dev.skysurveyor.data.SkyblockItems;
import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.journal.BreakEntry;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.journal.MiningEntry;
import dev.skysurveyor.money.ItemIds;
import dev.skysurveyor.money.PriceBook;
import dev.skysurveyor.money.PriceRules;
import dev.skysurveyor.money.Valuation;
import dev.skysurveyor.progression.Gear;
import dev.skysurveyor.progression.Goal;
import dev.skysurveyor.progression.ProgressionList;
import dev.skysurveyor.progression.ProgressionRows;
import dev.skysurveyor.progression.Valued;
import dev.skysurveyor.settings.CalculatorSettings;
import dev.skysurveyor.settings.LiveSettings;
import dev.skysurveyor.settings.Settings;

// ./gradlew progression --args="<data folder>": the progression tab of a players skysurveyor folder as text
// same build as the tab (ProgressionRows.build), no game. for checking numbers before + after a change
public final class ProgressionDump {
	private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

	private ProgressionDump() {
	}

	public static void main(String[] args) throws IOException {
		if (args.length < 1) {
			System.err.println("usage: progression <skysurveyor data folder>");
			System.exit(2);
		}
		// --mark id=tier: as if the player said "have it" at that tier (0 = the first, -1 = dont have)
		Map<String, Integer> marks = new HashMap<>();
		for (int i = 1; i + 1 < args.length; i += 2) {
			// --cold-res 128: as if every block was mined at that cold resistance
			if (args[i].equals("--cold-res")) coldRes = Integer.parseInt(args[i + 1]);
			if (!args[i].equals("--mark")) continue;
			String[] kv = args[i + 1].split("=");
			marks.put(kv[0], Integer.parseInt(kv[1]));
		}
		System.out.print(dump(Path.of(args[0]), marks));
	}

	private static Integer coldRes;

	public static String dump(Path dir) throws IOException {
		return dump(dir, Map.of());
	}

	// what the tab read that isnt in a file. now null = the files newest time
	record Live(String ability, Set<String> running, Goal goal, Long now) {
		static final Live NONE = new Live(null, Set.of(), null, null);
	}

	private record Built(CalculatorSettings calc, GuideRun.Result run, dev.skysurveyor.calc.TunnelNumbers tunnel, ProgressionRows.Snapshot snapshot,
			List<dev.skysurveyor.money.ConsumableUse> uses) {
	}

	// a players folder through our build, for the report reader
	static ProgressionList.Result result(Path dir, Live live) throws IOException {
		return ProgressionRows.build(read(dir, Map.of(), live).snapshot());
	}

	private static Built read(Path dir, Map<String, Integer> marks, Live live) throws IOException {
		Settings settings = LiveSettings.fromJson(json(dir.resolve("config.json")));
		PriceBook book = PriceBook.fromJson(json(dir.resolve("prices.json")));
		JsonObject items = Files.exists(dir.resolve("items.json")) ? json(dir.resolve("items.json")) : new JsonObject();
		Map<String, String> fetched = map(items, "names");
		Map<String, String> tiers = map(items, "tiers");
		ItemIds ids = ItemIds.bundled(fetched);
		PriceRules rules = new PriceRules(book::get, settings.money(), ids, TextPatterns.defaults());
		Valuation valuation = new Valuation(book::get, settings.money(), ids);
		List<JournalEntry> entries = lines(dir.resolve("journal.jsonl"), JournalEntry.class);
		List<MiningEntry> mining = lines(dir.resolve("mining.jsonl"), MiningEntry.class);
		List<BreakEntry> breaks = lines(dir.resolve("breaks.jsonl"), BreakEntry.class);
		CalculatorSettings calc = settings.calculator();
		// the files own newest time, so "last 7 days" means the same on any day
		long now = live.now() != null ? live.now() : Math.max(book.bazaarAt(), entries.isEmpty() ? 0 : entries.getLast().enteredAt());
		Patches.Patch patch = Patches.defaults().newest();
		GuideRun.Setup setup = new GuideRun.Setup(calc.typed(), calc.keyLoot(), calc.range(), calc.minedShafts().count(), calc.spawnGem(), null, now,
				patch == null ? 0 : patch.startMillis());
		GuideRun.Result run = GuideRun.run(entries, mining, breaks, setup, valuation::value, valuation::value, rules);
		dev.skysurveyor.calc.TunnelNumbers t = run.tunnel();
		dev.skysurveyor.calc.TunnelNumbers tunnel = coldRes == null ? t
				: new dev.skysurveyor.calc.TunnelNumbers(t.coldShaft(), t.coldTunnel(), t.gemsPerBlock(), t.boost(), t.ability(), t.shafts(), t.spawns(), t.blocks(),
						Map.of(coldRes, 1000L), t.mix());
		List<dev.skysurveyor.money.ConsumableUse> uses = Files.exists(dir.resolve("consumables.jsonl"))
				? lines(dir.resolve("consumables.jsonl"), dev.skysurveyor.money.ConsumableUse.class) : List.of();
		Gear gear = Files.exists(dir.resolve("progression.json")) ? Gear.fromJson(Files.readString(dir.resolve("progression.json"))) : new Gear();
		marks.forEach((id, tier) -> gear.mark(id, tier, now));
		Map<String, String> names = new HashMap<>(fetched);
		names.putAll(SkyblockItems.defaults().ids());
		ProgressionRows.Snapshot s = ProgressionRows.snapshot(gear, run.numbers(), tunnel, live.ability(), ProgressionRows.gemPrices(rules),
				settings.money().upgradePrices(), live.goal(), live.running(), book, names, tiers, uses, now);
		return new Built(calc, run, tunnel, s, uses);
	}

	public static String dump(Path dir, Map<String, Integer> marks) throws IOException {
		Built b = read(dir, marks, Live.NONE);
		CalculatorSettings calc = b.calc();
		GuideRun.Result run = b.run();
		dev.skysurveyor.calc.TunnelNumbers tunnel = b.tunnel();
		ProgressionRows.Snapshot s = b.snapshot();
		StringBuilder out = new StringBuilder();
		// the calculator these gains are counted from
		for (String line : dev.skysurveyor.report.CalcView.lines(run.numbers(), run.guide(), calc)) out.append("calc  ").append(line).append('\n');
		out.append("tunnel  ").append(tunnel).append('\n');
		dev.skysurveyor.progression.Rules.State steps = ProgressionRows.rules(s.all(), s.shaft(), tunnel, run.numbers());
		out.append("rules  totals ").append(steps.totals()).append(" levels ").append(steps.levels()).append(" guessed ").append(steps.guessed()).append("\n\n");
		ProgressionList.Result built = ProgressionRows.build(s);
		// part of the measured shafts each consumable was on, none = no shaft knows
		out.insert(out.length() - 1, "used  " + new java.util.TreeMap<>(ProgressionRows.shares(s.all(), tunnel, b.uses())) + "\n");
		return out + text(built);
	}

	static String text(ProgressionList.Result r) {
		StringBuilder out = new StringBuilder();
		out.append(String.format(Locale.ROOT, "You now %.3fM / h%n", r.now() / 1e6));
		out.append("1 point adds:");
		for (ProgressionList.Chip c : r.chips()) out.append(String.format(Locale.ROOT, " %s %+.0f", c.name(), c.point()));
		out.append('\n');
		out.append("\nBuy order ").append(r.plan().size()).append('\n');
		for (ProgressionList.PlanStep step : r.plan()) {
			Valued v = step.row().valued();
			out.append(String.format(Locale.ROOT, "  %-58s %-22s price %12.0f adds %+10.0f pays %7.1fh  then %.3fM / h, spent %.1fM%n", step.row().name(),
					step.row().where(), v.price(), v.gain(), v.payback(), step.then() / 1e6, step.spent() / 1e6));
		}
		rows(out, "List", r.list());
		rows(out, "Not worth it", r.notWorth());
		rows(out, "No price", r.noPrice());
		out.append("\nConsumables\n");
		for (ProgressionList.UseRow u : r.uses()) {
			out.append(String.format(Locale.ROOT, "  %-44s cost/h %9.0f adds %+10.0f net %+10.0f%s%n", u.name(), u.cost(), u.valued().gain(), u.net(),
					u.running() ? " active" : ""));
		}
		out.append("\nPowder").append(r.perksSeen() ? "" : " (menu not read)").append('\n');
		r.perks().forEach(p -> out.append("  ").append(p).append('\n'));
		plain(out, "Not seen yet", r.notSeen());
		plain(out, "Owned", r.owned());
		out.append("\nLeft out (something there w/o stats): ").append(r.leftOut().stream().map(b -> b.row().id() + " (" + b.item() + ")").toList()).append('\n');
		return out.toString();
	}

	private static void rows(StringBuilder out, String title, List<ProgressionList.Row> rows) {
		out.append('\n').append(title).append(' ').append(rows.size()).append('\n');
		for (ProgressionList.Row row : rows) {
			Valued v = row.valued();
			out.append(String.format(Locale.ROOT, "  %-44s %-18s price %12s adds %+10.0f per1M %10s pays %8s%s%n", row.name() + " [" + row.id() + ":" + row.tier() + "]",
					row.where(), v.price() == null ? "-" : String.format(Locale.ROOT, "%.0f", v.price()), v.gain(),
					v.perMillion() == null ? "-" : String.format(Locale.ROOT, "%+.0f", v.perMillion()),
					v.payback() == null ? "-" : String.format(Locale.ROOT, "%.1fh", v.payback()), row.why() == null ? "" : "  ? " + row.why()));
			out.append("      ").append(v.step());
			for (Valued.StatPart p : v.parts()) out.append(String.format(Locale.ROOT, "  | %s %+.2f: %+.0f", p.stat(), p.points(), p.gain()));
			if (!v.derived().isEmpty()) out.append("  | rules add ").append(v.derived());
			out.append('\n');
		}
	}

	private static void plain(StringBuilder out, String title, List<ProgressionList.Plain> rows) {
		out.append('\n').append(title).append(' ').append(rows.size()).append('\n');
		List<String> names = new ArrayList<>();
		for (ProgressionList.Plain p : rows) names.add(p.name() + " [" + p.id() + ":" + p.tier() + "]");
		out.append("  ").append(String.join(", ", names)).append('\n');
	}

	private static JsonObject json(Path file) throws IOException {
		return JsonParser.parseString(Files.readString(file)).getAsJsonObject();
	}

	private static Map<String, String> map(JsonObject o, String key) {
		Map<String, String> out = new HashMap<>();
		if (o.has(key)) o.getAsJsonObject(key).entrySet().forEach(e -> out.put(e.getKey(), e.getValue().getAsString()));
		return out;
	}

	private static <T> List<T> lines(Path file, Class<T> type) throws IOException {
		List<T> out = new ArrayList<>();
		if (!Files.exists(file)) return out;
		for (String line : Files.readAllLines(file)) {
			if (!line.isBlank()) out.add(GSON.fromJson(line, type));
		}
		return out;
	}
}
