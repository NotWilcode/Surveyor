package dev.skysurveyor.report;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BiFunction;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;

import dev.skysurveyor.calc.GuideRun;
import dev.skysurveyor.journal.BreakEntry;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.journal.JournalStats.SessionSummary;
import dev.skysurveyor.journal.MiningEntry;
import dev.skysurveyor.money.ConsumableUse;
import dev.skysurveyor.money.Excluded;
import dev.skysurveyor.money.ItemPrice;
import dev.skysurveyor.money.PriceRules;
import dev.skysurveyor.money.Sale;
import dev.skysurveyor.money.Spend;
import dev.skysurveyor.money.Valuation;
import dev.skysurveyor.money.Valuer;
import dev.skysurveyor.report.ReportText.Part;
import dev.skysurveyor.report.ReportText.Report;

// the data parts, no minecraft in here so the round trip test runs what the mod runs
public final class ReportParts {
	// same as journal.jsonl
	static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
	// display choice, other sessions only while room is left
	private static final int MAX_SESSIONS = 200;

	private ReportParts() {
	}

	// the prices + names the coins asked for. bazaarAt etc only for the reader to print
	public record Prices(BiFunction<Map<String, ItemPrice>, Map<String, String>, Valuation> recording, long bazaarAt, long binsAt,
			boolean empty) {
	}

	// view + journal lines of 1 session + its prices
	public static List<Part> session(SessionSummary session, SessionView.Shown shown, Prices prices, Scrub scrub) {
		return session(session, shown, prices, Excluded.NONE, scrub);
	}

	// + excluded.json whole when any, its tiny
	public static List<Part> session(SessionSummary session, SessionView.Shown shown, Prices prices, Excluded excluded, Scrub scrub) {
		return session(session, shown, prices, excluded, List.of(), scrub);
	}

	// + the sessions own consumables.jsonl lines, so the reader takes them off too
	public static List<Part> session(SessionSummary session, SessionView.Shown shown, Prices prices, Excluded excluded,
			List<ConsumableUse> consumables, Scrub scrub) {
		return session(session, shown, prices, excluded, consumables, List.of(), scrub);
	}

	// + its sales.jsonl lines, so the reader adds them too
	public static List<Part> session(SessionSummary session, SessionView.Shown shown, Prices prices, Excluded excluded,
			List<ConsumableUse> consumables, List<Sale> sales, Scrub scrub) {
		List<Part> parts = new ArrayList<>();
		if (!excluded.isEmpty()) parts.add(new Part("excluded", excluded.toJson()));
		parts.add(new Part("view", scrub.json(GSON.toJson(shown.view()))));
		parts.add(new Part("session", lines(scrub, session.entries())));
		if (!session.mining().isEmpty()) parts.add(new Part("mining", lines(scrub, session.mining())));
		if (!session.breaks().isEmpty()) parts.add(new Part("breaks", lines(scrub, session.breaks())));
		if (!consumables.isEmpty()) parts.add(new Part("consumables", lines(scrub, consumables)));
		if (!sales.isEmpty()) parts.add(new Part("sales", lines(scrub, sales)));
		parts.add(new Part("prices", scrub.json(prices(session, consumables, prices))));
		return parts;
	}

	static String lines(Scrub scrub, List<?> entries) {
		StringBuilder out = new StringBuilder();
		for (Object entry : entries) out.append(scrub.json(GSON.toJson(entry))).append('\n');
		return out.toString();
	}

	// todays prices + fetched names the sessions coins ask for, so the reader prices it the same
	static String prices(SessionSummary session, List<ConsumableUse> consumables, Prices source) {
		Map<String, ItemPrice> prices = new LinkedHashMap<>();
		Map<String, String> names = new HashMap<>();
		Valuation valuation = source.recording().apply(prices, names);
		for (JournalEntry entry : session.entries()) valuation.value(entry);
		for (MiningEntry entry : session.mining()) valuation.value(entry);
		// todays prices for Today's setting
		Spend.of(consumables, valuation.settings(), valuation.today());
		JsonObject json = new JsonObject();
		json.addProperty("bazaarAt", source.bazaarAt());
		json.addProperty("binsAt", source.binsAt());
		// empty = no prices yet, only saved ones count
		json.addProperty("empty", source.empty());
		json.add("prices", GSON.toJsonTree(prices));
		json.add("names", GSON.toJsonTree(names));
		return GSON.toJson(json);
	}

	// view for a valuation, mods MONEY::value or the reader's own
	public static SessionView.Shown shown(SessionSummary session, Valuer valuer) {
		return shown(session, valuer, Excluded.NONE);
	}

	public static SessionView.Shown shown(SessionSummary session, Valuer valuer, Excluded excluded) {
		return SessionView.of(session, valuer, excluded, java.time.ZoneId.systemDefault());
	}

	// whole sessions besides the picked one, newest 1st, as many as fit. the calculator reads every shaft
	public static Report withOthers(Report report, List<SessionSummary> others, Scrub scrub) {
		if (others.isEmpty() || ReportText.bytes(ReportText.text(report)) >= ReportText.MAX_BYTES) return report;
		List<SessionSummary> newest = others.subList(0, Math.min(others.size(), MAX_SESSIONS));
		// scrubbed once, the search below joins them up to 8 times
		List<String[]> scrubbed = newest.stream()
				.map(session -> new String[] {lines(scrub, session.entries()), lines(scrub, session.mining()), lines(scrub, session.breaks())}).toList();
		int low = 0;
		int high = newest.size();
		Report best = report;
		while (low < high) {
			int count = (low + high + 1) / 2;
			Report tried = withSessions(report, scrubbed.subList(0, count));
			if (ReportText.bytes(ReportText.text(tried)) <= ReportText.MAX_BYTES) {
				low = count;
				best = tried;
			} else {
				high = count - 1;
			}
		}
		return best;
	}

	// oldest 1st, like the files
	private static Report withSessions(Report report, List<String[]> newestFirst) {
		Report out = report;
		String[] names = {"others", "others-mining", "others-breaks"};
		for (int i = 0; i < names.length; i++) {
			StringBuilder joined = new StringBuilder();
			for (String[] session : newestFirst.reversed()) joined.append(session[i]);
			// entries always, the rest only when there are any
			if (i == 0 || !joined.isEmpty()) out = plus(out, new Part(names[i], joined.toString()));
		}
		return out;
	}

	// what the calculator read: setup, how many lines each file had, the prices + names it asked for, what it showed
	public record CalcSource(BiFunction<Map<String, ItemPrice>, Map<String, String>, Valuation> valuation,
			BiFunction<Map<String, ItemPrice>, Map<String, String>, PriceRules> rules, boolean empty) {
	}

	// null = calculator not built
	public static Part calc(GuideRun.Setup setup, JsonObject shown, List<JournalEntry> entries, List<MiningEntry> mining, List<BreakEntry> breaks,
			CalcSource source, Scrub scrub) {
		if (setup == null) return null;
		Map<String, ItemPrice> prices = new TreeMap<>();
		Map<String, String> names = new TreeMap<>();
		Valuation valuation = source.valuation().apply(prices, names);
		// run again only to see which prices it asks for
		GuideRun.run(entries, mining, breaks, setup, valuation::value, valuation::value, source.rules().apply(prices, names));
		JsonObject json = new JsonObject();
		json.add("setup", GSON.toJsonTree(setup));
		json.addProperty("shafts", entries.size());
		json.addProperty("mining", mining.size());
		json.addProperty("breaks", breaks.size());
		json.addProperty("empty", source.empty());
		json.add("prices", GSON.toJsonTree(prices));
		json.add("names", GSON.toJsonTree(names));
		if (shown != null) json.add("shown", shown);
		return new Part("calc", scrub.json(GSON.toJson(json)));
	}

	private static Report plus(Report report, Part part) {
		List<Part> parts = new ArrayList<>(report.parts());
		parts.add(part);
		return new Report(report.id(), report.head(), report.sections(), parts, report.dropped());
	}

	// running one, else the newest. JournalStats.sessions = newest 1st
	public static SessionSummary pick(List<SessionSummary> sessions, Long activeId) {
		if (sessions.isEmpty()) return null;
		if (activeId != null) {
			for (SessionSummary session : sessions) {
				if (session.id() == activeId) return session;
			}
		}
		return sessions.getFirst();
	}
}
