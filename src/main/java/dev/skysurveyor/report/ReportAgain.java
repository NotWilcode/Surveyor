package dev.skysurveyor.report;

import java.lang.reflect.Type;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;

import dev.skysurveyor.calc.GuideRun;
import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.journal.BreakEntry;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.journal.JournalStats;
import dev.skysurveyor.journal.JournalStats.SessionSummary;
import dev.skysurveyor.journal.MiningEntry;
import dev.skysurveyor.money.ConsumableUse;
import dev.skysurveyor.money.Excluded;
import dev.skysurveyor.money.ItemIds;
import dev.skysurveyor.money.ItemPrice;
import dev.skysurveyor.money.PriceRules;
import dev.skysurveyor.money.Sale;
import dev.skysurveyor.money.Sales;
import dev.skysurveyor.money.ShaftValue;
import dev.skysurveyor.money.Spend;
import dev.skysurveyor.money.Valuation;
import dev.skysurveyor.settings.LiveSettings;
import dev.skysurveyor.settings.MoneySettings;
import dev.skysurveyor.settings.Settings;

// the reader's side: a reports data parts worked out w/ our code, against what the player saw
public final class ReportAgain {
	private static final Gson GSON = ReportParts.GSON;
	private static final Type PRICES = new TypeToken<Map<String, ItemPrice>>() {
	}.getType();
	private static final Type NAMES = new TypeToken<Map<String, String>>() {
	}.getType();

	private ReportAgain() {
	}

	// diff empty = same as shown. unpriced = per shaft, items w/o a price. missing = parts it needed
	public record Result(Settings settings, SessionSummary session, SessionView.Shown again, List<String> diff, List<String> unpriced,
			List<String> missing) {
	}

	public static Result of(ReportText.Parsed report) {
		List<String> missing = new ArrayList<>();
		for (String part : List.of("config", "view", "session", "prices")) {
			if (!report.parts().containsKey(part)) missing.add(part);
		}
		if (!missing.isEmpty()) return new Result(null, null, null, List.of(), List.of(), missing);
		Settings read = LiveSettings.fromJson(JsonParser.parseString(report.parts().get("config")).getAsJsonObject());
		JsonObject shown = JsonParser.parseString(report.parts().get("view")).getAsJsonObject();
		// no rareAvg = as dropped, or a report from before 0.32
		Settings settings = shown.getAsJsonObject("session").has("rareAvg") ? read
				: read.withMoney(read.money().withRareDrops(MoneySettings.RareDrops.AS_DROPPED));
		List<JournalEntry> entries = lines(report.parts().get("session"), JournalEntry.class);
		List<MiningEntry> mining = lines(report.parts().getOrDefault("mining", ""), MiningEntry.class);
		List<BreakEntry> breaks = lines(report.parts().getOrDefault("breaks", ""), BreakEntry.class);
		Saved saved = new Saved(JsonParser.parseString(report.parts().get("prices")).getAsJsonObject(), settings);
		Valuation valuation = saved.valuation();
		// no part = none used, or a report from before 0.30.0
		List<ConsumableUse> consumables = lines(report.parts().getOrDefault("consumables", ""), ConsumableUse.class);
		// no part = none sold, or a report from before 0.32
		List<Sale> sales = lines(report.parts().getOrDefault("sales", ""), Sale.class);
		Spend spend = Spend.of(consumables, settings.money(), valuation.today()).withSales(Sales.of(sales, settings.money()));
		// their own break after, missing in reports b4 0.30.0-alpha.5 = default
		List<SessionSummary> sessions = JournalStats.sessions(entries, mining, breaks, settings.journal().tracking().breakMillis());
		long id = shown.getAsJsonObject("session").get("id").getAsLong();
		SessionSummary session = sessions.stream().filter(s -> s.id() == id).findFirst().orElse(null);
		if (session == null) return new Result(settings, null, null, List.of("no session in the data"), List.of(), missing);
		// no part = none excluded, or a report from before 0.28.4-alpha.4
		Excluded excluded = report.parts().containsKey("excluded") ? Excluded.fromJson(report.parts().get("excluded")) : Excluded.NONE;
		SessionView.Shown again = SessionView.of(session, valuation, excluded, spend, ZoneId.systemDefault());
		List<String> unpriced = new ArrayList<>();
		for (JournalEntry entry : session.entries()) {
			ShaftValue value = valuation.value(entry);
			if (value == null) continue;
			for (ShaftValue.Line line : value.unpriced()) unpriced.add(entry.shaftId() + " " + line.item() + " x" + Math.round(line.count()));
		}
		return new Result(settings, session, again, SessionView.diff(shown, again.view()), unpriced, missing);
	}

	// files = journal.jsonl etc from a zip, else empty: the text's own parts
	public record Files(String journal, String mining, String breaks) {
		public static final Files NONE = new Files(null, null, null);
	}

	// diff empty = same as shown. missing = why it couldnt run, numbers null then
	public record Calc(List<String> diff, List<String> missing, JsonObject shown, JsonObject again, GuideRun.Setup setup, String from) {
	}

	public static Calc calc(ReportText.Parsed report, Files files) {
		String part = report.parts().get("calc");
		if (part == null) return new Calc(List.of(), List.of("no calc part (made before 0.28.0-alpha.68, calculator not worked out, or dropped for size)"),
				null, null, null, null);
		if (!report.parts().containsKey("config")) return new Calc(List.of(), List.of("no config part"), null, null, null, null);
		JsonObject calc = JsonParser.parseString(part).getAsJsonObject();
		JsonObject shown = calc.has("shown") ? calc.getAsJsonObject("shown") : null;
		GuideRun.Setup setup = GSON.fromJson(calc.get("setup"), GuideRun.Setup.class);
		int shafts = calc.get("shafts").getAsInt();
		int miningCount = calc.get("mining").getAsInt();
		int breakCount = calc.get("breaks").getAsInt();
		List<JournalEntry> entries;
		List<MiningEntry> mining;
		List<BreakEntry> breaks;
		String from;
		if (files.journal() != null) {
			// the zip was written later, the files may have grown since
			entries = first(lines(files.journal(), JournalEntry.class), shafts);
			mining = first(lines(files.mining() == null ? "" : files.mining(), MiningEntry.class), miningCount);
			breaks = first(lines(files.breaks() == null ? "" : files.breaks(), BreakEntry.class), breakCount);
			from = "the zip's files";
		} else {
			entries = joined(report, "others", "session", JournalEntry.class, Comparator.comparingLong(JournalEntry::enteredAt));
			mining = joined(report, "others-mining", "mining", MiningEntry.class, Comparator.comparingLong(MiningEntry::at));
			breaks = joined(report, "others-breaks", "breaks", BreakEntry.class, Comparator.comparingLong(BreakEntry::from));
			from = "the text";
		}
		List<String> missing = new ArrayList<>();
		// mining + breaks of sessions w/o a shaft never reach the calculator, so shafts only
		if (entries.size() < shafts) missing.add(from + " has " + entries.size() + " of " + shafts + " shafts, the zip has them all");
		if (!missing.isEmpty()) return new Calc(List.of(), missing, shown, null, setup, from);
		Settings settings = LiveSettings.fromJson(JsonParser.parseString(report.parts().get("config")).getAsJsonObject());
		Saved saved = new Saved(calc, settings);
		Valuation valuation = saved.valuation();
		GuideRun.Result run = GuideRun.run(entries, mining, breaks, setup, valuation::value, valuation::value, saved.rules());
		JsonObject again = CalcView.data(run.numbers(), run.guide());
		List<String> diff = shown == null ? List.of("not shown: the calculator wasn't worked out yet when the report was made")
				: SessionView.diff(shown, again, 1e-9);
		return new Calc(diff, List.of(), shown, again, setup, from);
	}

	// the prices + names a part saved (ReportParts.prices / calc)
	private record Saved(Map<String, ItemPrice> today, ItemIds ids, boolean empty, Settings settings) {
		Saved(JsonObject part, Settings settings) {
			this(GSON.fromJson(part.get("prices"), PRICES), ItemIds.bundled(GSON.fromJson(part.get("names"), NAMES)),
					part.has("empty") && part.get("empty").getAsBoolean(), settings);
		}

		Valuation valuation() {
			return new Valuation(empty ? null : today::get, settings.money(), ids);
		}

		// null = no prices yet
		PriceRules rules() {
			return empty ? null : new PriceRules(today::get, settings.money(), ids, TextPatterns.defaults());
		}
	}

	// sorted by time like the files. others = the sessions besides the picked one
	private static <T> List<T> joined(ReportText.Parsed report, String others, String own, Class<T> type, Comparator<T> byTime) {
		List<T> out = new ArrayList<>(lines(report.parts().getOrDefault(others, ""), type));
		out.addAll(lines(report.parts().getOrDefault(own, ""), type));
		out.sort(byTime);
		return out;
	}

	private static <T> List<T> first(List<T> list, int count) {
		return list.size() <= count ? list : list.subList(0, count);
	}

	static <T> List<T> lines(String text, Class<T> type) {
		List<T> out = new ArrayList<>();
		for (String line : text.split("\n")) {
			if (line.isBlank()) continue;
			out.add(GSON.fromJson(line, type));
		}
		return out;
	}
}
