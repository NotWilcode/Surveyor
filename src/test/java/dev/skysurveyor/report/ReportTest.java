package dev.skysurveyor.report;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import dev.skysurveyor.calc.Fiesta;
import dev.skysurveyor.calc.GuideRun;
import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.effects.Consumable;
import dev.skysurveyor.journal.BreakEntry;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.journal.JournalStats;
import dev.skysurveyor.journal.JournalStats.SessionSummary;
import dev.skysurveyor.journal.MiningEntry;
import dev.skysurveyor.journal.StatsRange;
import dev.skysurveyor.money.ConsumableUse;
import dev.skysurveyor.money.Excluded;
import dev.skysurveyor.money.ItemIds;
import dev.skysurveyor.money.ItemPrice;
import dev.skysurveyor.money.PriceRules;
import dev.skysurveyor.money.Spend;
import dev.skysurveyor.money.Valuation;
import dev.skysurveyor.recorder.NameMask;
import dev.skysurveyor.report.ReportText.Part;
import dev.skysurveyor.report.ReportText.Report;
import dev.skysurveyor.report.ReportText.Section;
import dev.skysurveyor.settings.CalculatorSettings.KeyLoot;
import dev.skysurveyor.settings.LiveSettings;
import dev.skysurveyor.settings.Settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReportTest {
	// nicks real files, written by 0.28.0-alpha.4
	private static final Path SAVES = Path.of("src/test/resources/old-saves/0.28.0-alpha.4");
	// made up, today's prices for whatever a shaft didnt save
	private static final Map<String, ItemPrice> TODAY = Map.ofEntries(Map.entry("FINE_JADE_GEM", new ItemPrice(26_000.0, 28_000.0, null, 2_400.0)),
			Map.entry("FLAWLESS_JADE_GEM", new ItemPrice(2_100_000.0, 2_400_000.0, null)),
			Map.entry("GLOSSY_GEMSTONE", new ItemPrice(50_000.0, 55_000.0, null)),
			Map.entry("SUSPICIOUS_SCRAP", new ItemPrice(140_000.0, 146_000.0, null)),
			Map.entry("TUNGSTEN_KEY", new ItemPrice(2_600_000.0, 2_800_000.0, null)),
			Map.entry("UMBER_KEY", new ItemPrice(2_900_000.0, 3_000_000.0, null)),
			Map.entry("FINE_PERIDOT_GEM", new ItemPrice(41_000.0, 43_000.0, null)),
			Map.entry("FINE_ONYX_GEM", new ItemPrice(38_000.0, 40_000.0, null)),
			Map.entry("FINE_TOPAZ_GEM", new ItemPrice(30_000.0, 31_000.0, null)),
			Map.entry("FINE_AMBER_GEM", new ItemPrice(30_000.0, 32_000.0, null)),
			Map.entry("FINE_RUBY_GEM", new ItemPrice(25_000.0, 27_000.0, null)));
	private static final Map<String, String> FETCHED = Map.of("Glossy Gemstone", "GLOSSY_GEMSTONE");

	@Test
	void textRoundTrip() throws IOException {
		Report report = new Report("7F3K", List.of("Made: today", "Session: none"), List.of(new Section("Errors", List.of("none", "a: b"))),
				List.of(new Part("config", "{\"money\":{}}"), new Part("session", "{\"a\":1}\n{\"a\":2}\n")), List.of());
		String text = "hey here it is\n" + ReportText.text(report) + "\nthx";
		ReportText.Parsed parsed = ReportText.parse(text);
		assertNotNull(parsed);
		assertEquals("7F3K", parsed.id());
		assertEquals(ReportText.SCHEMA, parsed.schema());
		assertEquals("today", parsed.head("Made"));
		assertEquals(List.of("none", "a: b"), parsed.section("Errors").lines());
		assertEquals("{\"a\":1}\n{\"a\":2}\n", parsed.parts().get("session"));
		assertTrue(parsed.whole());
		assertTrue(text.startsWith("hey here it is\n```\nSurveyor report 7F3K"));
	}

	@Test
	void cutOffPasteKeepsTheWholeParts() {
		Report report = new Report("AB12", List.of(), List.of(), List.of(new Part("config", "{}"), new Part("session", "x".repeat(500))), List.of());
		String text = ReportText.text(report);
		String cut = text.substring(0, text.indexOf("data session ") + 30);
		ReportText.Parsed parsed = ReportText.parse(cut);
		assertEquals("{}", parsed.parts().get("config"));
		assertEquals(List.of("session"), parsed.broken());
		assertFalse(parsed.whole());
	}

	@Test
	void fitDropsTheLastPartsFirst() {
		List<Part> parts = List.of(new Part("config", "{}"), new Part("session", random(20_000)), new Part("older", random(60_000)));
		Report fitted = ReportText.fit(new Report("AB12", List.of(), List.of(), parts, List.of()), ReportText.MAX_BYTES);
		assertTrue(ReportText.bytes(ReportText.text(fitted)) <= ReportText.MAX_BYTES);
		assertEquals(List.of("config", "session"), fitted.parts().stream().map(Part::name).toList());
		assertEquals(List.of("older"), ReportText.parse(ReportText.text(fitted)).dropped());
	}

	@Test
	void fitCutsLongSectionsLast() {
		List<String> lines = new ArrayList<>();
		for (int i = 0; i < 4000; i++) lines.add("19:06  JADE_1  mined 12:23  eff 61%  3.4M line " + i);
		Report fitted = ReportText.fit(new Report("AB12", List.of(), List.of(new Section("Shafts, as shown", lines)), List.of(), List.of()),
				ReportText.MAX_BYTES);
		assertTrue(ReportText.bytes(ReportText.text(fitted)) <= ReportText.MAX_BYTES);
		assertTrue(fitted.sections().getFirst().lines().getLast().endsWith("more lines left out, too big)"));
	}

	// what the mod writes, read back by ./gradlew report: same numbers on every session of a real journal
	@Test
	void againMatchesWhatWasShown() throws IOException {
		Settings settings = LiveSettings.fromJson(JsonParser.parseString(Files.readString(SAVES.resolve("config.json"))).getAsJsonObject());
		List<SessionSummary> sessions = JournalStats.sessions(read("journal.jsonl", JournalEntry.class), read("mining.jsonl", MiningEntry.class),
				read("breaks.jsonl", BreakEntry.class));
		Valuation live = new Valuation(TODAY::get, settings.money(), ItemIds.bundled(FETCHED));
		Scrub scrub = new Scrub(NameMask.defaults());
		int priced = 0;
		for (SessionSummary session : sessions) {
			SessionView.Shown shown = ReportParts.shown(session, live);
			List<Part> parts = new ArrayList<>();
			parts.add(new Part("config", ReportParts.GSON.toJson(LiveSettings.toJson(settings))));
			parts.addAll(ReportParts.session(session, shown, new ReportParts.Prices(recording(settings), 1, 1, false), scrub));
			ReportText.Parsed parsed = ReportText.parse(ReportText.text(new Report("AB12", List.of(), List.of(), parts, List.of())));
			ReportAgain.Result again = ReportAgain.of(parsed);
			assertEquals(List.of(), again.missing());
			assertEquals(List.of(), again.diff(), "session " + session.id());
			if (shown.view().getAsJsonObject("session").has("coins")) priced++;
		}
		assertTrue(priced > 30, "most sessions have coins, " + priced);
	}

	// an excluded shaft rides along in the text, the reader gets the same numbers
	@Test
	void againWithAnExcludedShaft() throws IOException {
		Settings settings = Settings.DEFAULTS;
		List<SessionSummary> sessions = JournalStats.sessions(read("journal.jsonl", JournalEntry.class), read("mining.jsonl", MiningEntry.class),
				read("breaks.jsonl", BreakEntry.class));
		Valuation live = new Valuation(TODAY::get, settings.money(), ItemIds.bundled(FETCHED));
		SessionSummary session = sessions.stream().filter(s -> s.shafts() >= 3 && s.entries().stream().anyMatch(e -> live.value(e) != null))
				.findFirst().orElseThrow();
		JournalEntry out = session.entries().stream().filter(e -> live.value(e) != null && Math.abs(live.value(e).net()) > 1).findFirst().orElseThrow();
		Excluded excluded = Excluded.NONE.toggle(out);
		SessionView.Shown shown = ReportParts.shown(session, live, excluded);
		List<Part> parts = new ArrayList<>();
		parts.add(new Part("config", ReportParts.GSON.toJson(LiveSettings.toJson(settings))));
		parts.addAll(ReportParts.session(session, shown, new ReportParts.Prices(recording(settings), 1, 1, false), excluded,
				new Scrub(NameMask.defaults())));
		ReportText.Parsed parsed = ReportText.parse(ReportText.text(new Report("AB12", List.of(), List.of(), parts, List.of())));
		assertTrue(parsed.parts().containsKey("excluded"));
		ReportAgain.Result again = ReportAgain.of(parsed);
		assertEquals(List.of(), again.missing());
		assertEquals(List.of(), again.diff());
		assertEquals(1, again.again().view().getAsJsonObject("session").get("excluded").getAsInt());

		// the part dropped: the reader sees the difference
		Map<String, String> without = new java.util.LinkedHashMap<>(parsed.parts());
		without.remove("excluded");
		ReportAgain.Result missed = ReportAgain.of(new ReportText.Parsed(parsed.id(), parsed.schema(), parsed.head(), parsed.sections(), without, parsed.broken(), parsed.dropped(), parsed.whole()));
		assertTrue(missed.diff().stream().anyMatch(d -> d.startsWith("session.coins:")), missed.diff().toString());
	}

	// own consumables come off the card, the reader takes them off too
	@Test
	void againWithConsumables() throws IOException {
		Settings settings = Settings.DEFAULTS;
		List<SessionSummary> sessions = JournalStats.sessions(read("journal.jsonl", JournalEntry.class), read("mining.jsonl", MiningEntry.class),
				read("breaks.jsonl", BreakEntry.class));
		Valuation live = new Valuation(TODAY::get, settings.money(), ItemIds.bundled(FETCHED));
		SessionSummary session = sessions.stream().filter(s -> s.entries().stream().anyMatch(e -> live.value(e) != null)).findFirst().orElseThrow();
		// made up price
		List<ConsumableUse> uses = List.of(new ConsumableUse(session.start() + 1000, Consumable.PRISTINE_POTATO.id(), 250_000.0, session.id(), null));
		Spend spend = Spend.of(uses, settings.money(), live.today());
		SessionView.Shown shown = SessionView.of(session, live, Excluded.NONE, spend, java.time.ZoneId.systemDefault());
		assertTrue(!shown.view().equals(ReportParts.shown(session, live).view()), "the potato changes the card");
		List<Part> parts = new ArrayList<>();
		parts.add(new Part("config", ReportParts.GSON.toJson(LiveSettings.toJson(settings))));
		parts.addAll(ReportParts.session(session, shown, new ReportParts.Prices(recording(settings), 1, 1, false), Excluded.NONE, uses,
				new Scrub(NameMask.defaults())));
		ReportText.Parsed parsed = ReportText.parse(ReportText.text(new Report("AB12", List.of(), List.of(), parts, List.of())));
		assertTrue(parsed.parts().containsKey("consumables"));
		ReportAgain.Result again = ReportAgain.of(parsed);
		assertEquals(List.of(), again.missing());
		assertEquals(List.of(), again.diff());
	}

	@Test
	void againSaysWhatDiffers() throws IOException {
		Settings settings = Settings.DEFAULTS;
		List<SessionSummary> sessions = JournalStats.sessions(read("journal.jsonl", JournalEntry.class), read("mining.jsonl", MiningEntry.class),
				read("breaks.jsonl", BreakEntry.class));
		SessionSummary session = ReportParts.pick(sessions, null);
		Valuation live = new Valuation(TODAY::get, settings.money(), ItemIds.bundled(FETCHED));
		SessionView.Shown shown = ReportParts.shown(session, live);
		JsonObject view = shown.view().deepCopy();
		view.getAsJsonObject("session").addProperty("coins", 1);
		List<Part> parts = new ArrayList<>();
		parts.add(new Part("config", ReportParts.GSON.toJson(LiveSettings.toJson(settings))));
		parts.addAll(ReportParts.session(session, new SessionView.Shown(shown.session(), shown.shafts(), view),
				new ReportParts.Prices(recording(settings), 1, 1, false), new Scrub(NameMask.defaults())));
		ReportAgain.Result again = ReportAgain.of(ReportText.parse(ReportText.text(new Report("AB12", List.of(), List.of(), parts, List.of()))));
		assertEquals(1, again.diff().size());
		assertTrue(again.diff().getFirst().startsWith("session.coins: shown 1, again "), again.diff().getFirst());
	}

	@Test
	void otherSessionsOnlyWhileTheyFit() throws IOException {
		List<SessionSummary> sessions = JournalStats.sessions(read("journal.jsonl", JournalEntry.class), read("mining.jsonl", MiningEntry.class),
				read("breaks.jsonl", BreakEntry.class));
		Report report = new Report("AB12", List.of(), List.of(), List.of(new Part("config", "{}")), List.of());
		Report withOthers = ReportParts.withOthers(report, sessions, new Scrub(NameMask.defaults()));
		assertTrue(ReportText.bytes(ReportText.text(withOthers)) <= ReportText.MAX_BYTES);
		ReportText.Parsed parsed = ReportText.parse(ReportText.text(withOthers));
		List<JournalEntry> others = ReportAgain.lines(parsed.parts().get("others"), JournalEntry.class);
		long kept = others.stream().map(JournalEntry::sessionId).distinct().count();
		assertTrue(kept > 3 && kept < sessions.size(), "newest " + kept + " of " + sessions.size() + " sessions");
		// whole sessions, the newest
		assertEquals(sessions.getFirst().entries().size() + sessions.get(1).entries().size(),
				others.stream().filter(e -> e.sessionId() == sessions.getFirst().id() || e.sessionId() == sessions.get(1).id()).count());
		assertTrue(parsed.parts().containsKey("others-mining") && parsed.parts().containsKey("others-breaks"));
	}

	// the calculator, worked out again from the calc part + every shaft: same as shown
	@Test
	void calcAgainMatchesWhatWasShown() throws IOException {
		Settings settings = LiveSettings.fromJson(JsonParser.parseString(Files.readString(SAVES.resolve("config.json"))).getAsJsonObject());
		List<JournalEntry> entries = read("journal.jsonl", JournalEntry.class);
		List<MiningEntry> mining = read("mining.jsonl", MiningEntry.class);
		List<BreakEntry> breaks = read("breaks.jsonl", BreakEntry.class);
		List<SessionSummary> sessions = JournalStats.sessions(entries, mining, breaks);
		long now = entries.getLast().enteredAt() + 3_600_000;
		for (GuideRun.Setup setup : List.of(new GuideRun.Setup(Map.of(), KeyLoot.WIKI, StatsRange.LAST_5_SESSIONS, 5, null, null, now, 0),
				new GuideRun.Setup(Map.of("spawn", 92.0), KeyLoot.OWN, StatsRange.ALL_TIME, 0, "JADE", Fiesta.State.COLE, now, 0))) {
			Valuation live = new Valuation(TODAY::get, settings.money(), ItemIds.bundled(FETCHED));
			PriceRules rules = new PriceRules(TODAY::get, settings.money(), ItemIds.bundled(FETCHED), TextPatterns.defaults());
			GuideRun.Result shown = GuideRun.run(entries, mining, breaks, setup, live::value, live::value, rules);
			Scrub scrub = new Scrub(NameMask.defaults());
			Part calc = ReportParts.calc(setup, CalcView.data(shown.numbers(), shown.guide()), entries, mining, breaks,
					new ReportParts.CalcSource((p, n) -> recording(settings, p, n), (p, n) -> recordingRules(settings, p, n), false), scrub);
			List<Part> parts = new ArrayList<>();
			parts.add(new Part("config", ReportParts.GSON.toJson(LiveSettings.toJson(settings))));
			SessionSummary picked = sessions.get(2);
			parts.add(new Part("session", ReportParts.lines(scrub, picked.entries())));
			parts.add(new Part("mining", ReportParts.lines(scrub, picked.mining())));
			parts.add(new Part("breaks", ReportParts.lines(scrub, picked.breaks())));
			parts.add(calc);
			List<SessionSummary> others = sessions.stream().filter(x -> x.id() != picked.id()).toList();
			parts.add(new Part("others", ReportParts.lines(scrub, StatsRange.flat(others, SessionSummary::entries))));
			parts.add(new Part("others-mining", ReportParts.lines(scrub, StatsRange.flat(others, SessionSummary::mining))));
			parts.add(new Part("others-breaks", ReportParts.lines(scrub, StatsRange.flat(others, SessionSummary::breaks))));
			ReportText.Parsed parsed = ReportText.parse(ReportText.text(new Report("AB12", List.of(), List.of(), parts, List.of())));

			ReportAgain.Calc again = ReportAgain.calc(parsed, ReportAgain.Files.NONE);
			assertEquals(List.of(), again.missing());
			assertEquals(List.of(), again.diff(), setup.toString());
			assertTrue(again.again().getAsJsonObject("rows").size() > 3, "the guide has rows");
			// from a zip: files written later have more lines, cut to the counts
			String journal = Files.readString(SAVES.resolve("journal.jsonl")) + ReportParts.GSON.toJson(entries.getLast()) + "\n";
			ReportAgain.Calc zip = ReportAgain.calc(parsed, new ReportAgain.Files(journal, Files.readString(SAVES.resolve("mining.jsonl")),
					Files.readString(SAVES.resolve("breaks.jsonl"))));
			assertEquals(List.of(), zip.diff());
			assertEquals("the zip's files", zip.from());
		}
	}

	@Test
	void calcAgainSaysWhatsMissingOrDiffers() throws IOException {
		Settings settings = Settings.DEFAULTS;
		List<JournalEntry> entries = read("journal.jsonl", JournalEntry.class);
		List<MiningEntry> mining = read("mining.jsonl", MiningEntry.class);
		List<BreakEntry> breaks = read("breaks.jsonl", BreakEntry.class);
		GuideRun.Setup setup = new GuideRun.Setup(Map.of(), KeyLoot.WIKI, StatsRange.LAST_5_SESSIONS, 5, null, null,
				entries.getLast().enteredAt() + 3_600_000, 0);
		Valuation live = new Valuation(TODAY::get, settings.money(), ItemIds.bundled(FETCHED));
		PriceRules rules = new PriceRules(TODAY::get, settings.money(), ItemIds.bundled(FETCHED), TextPatterns.defaults());
		GuideRun.Result run = GuideRun.run(entries, mining, breaks, setup, live::value, live::value, rules);
		JsonObject shown = CalcView.data(run.numbers(), run.guide());
		shown.getAsJsonObject("numbers").getAsJsonObject("EFFICIENCY").addProperty("value", 0.9);
		Scrub scrub = new Scrub(NameMask.defaults());
		Part calc = ReportParts.calc(setup, shown, entries, mining, breaks,
				new ReportParts.CalcSource((p, n) -> recording(settings, p, n), (p, n) -> recordingRules(settings, p, n), false), scrub);
		List<Part> parts = List.of(new Part("config", ReportParts.GSON.toJson(LiveSettings.toJson(settings))), calc,
				new Part("session", ReportParts.lines(scrub, entries.subList(0, 10))));
		ReportText.Parsed parsed = ReportText.parse(ReportText.text(new Report("AB12", List.of(), List.of(), parts, List.of())));
		assertEquals(List.of("the text has 10 of " + entries.size() + " shafts, the zip has them all"), ReportAgain.calc(parsed, ReportAgain.Files.NONE).missing());
		ReportAgain.Calc zip = ReportAgain.calc(parsed, new ReportAgain.Files(Files.readString(SAVES.resolve("journal.jsonl")),
				Files.readString(SAVES.resolve("mining.jsonl")), Files.readString(SAVES.resolve("breaks.jsonl"))));
		assertTrue(zip.diff().stream().anyMatch(line -> line.startsWith("numbers.EFFICIENCY.value: shown 0.9")), zip.missing() + " " + zip.diff() + " " + zip.shown().getAsJsonObject("numbers").get("EFFICIENCY"));
		// before this version: no calc part
		ReportText.Parsed old = ReportText.parse(ReportText.text(new Report("AB12", List.of(), List.of(), List.of(parts.getFirst()), List.of())));
		assertTrue(ReportAgain.calc(old, ReportAgain.Files.NONE).missing().getFirst().startsWith("no calc part"));
	}

	@Test
	void referenceFurthestOffFirst() {
		JsonObject shown = new JsonObject();
		JsonObject numbers = new JsonObject();
		numbers.add("TICKS_4000", num(30, "TRACKED", 5));
		numbers.add("EFFICIENCY", num(0.64, "TRACKED", 5));
		numbers.add("SPAWN", num(150, "SET", 0));
		numbers.add("SETUP", num(80, "START", 0));
		shown.add("numbers", numbers);
		GuideRun.Setup setup = new GuideRun.Setup(Map.of(), KeyLoot.WIKI, StatsRange.LAST_5_SESSIONS, 5, null, null, 0, 0);
		List<String> lines = ReportReference.lines(shown, setup);
		assertEquals(3, lines.size(), lines.toString());
		assertTrue(lines.get(0).startsWith("Ticks on Jasper and BP9 gems") && lines.get(0).endsWith("Tracked, 5 shafts  far off, see Gear"), lines.get(0));
		assertTrue(lines.get(1).startsWith("Average spawn") && lines.get(1).contains("+50%") && lines.get(1).endsWith("Set by you  far off, spawn method"),
				lines.get(1));
		assertTrue(lines.get(2).startsWith("Efficiency") && !lines.get(2).contains("far off"), lines.get(2));
	}

	// golem out 98.8% of mining: 0.99 against the start of 1 (golem-pristine slice 3)
	@Test
	void referenceHasPristinePerCorpse() {
		JsonObject shown = new JsonObject();
		JsonObject numbers = new JsonObject();
		numbers.add("PRISTINE_PER_CORPSE", num(0.988, "TRACKED", 5));
		shown.add("numbers", numbers);
		GuideRun.Setup setup = new GuideRun.Setup(Map.of(), KeyLoot.WIKI, StatsRange.LAST_5_SESSIONS, 5, null, null, 0, 0);
		List<String> lines = ReportReference.lines(shown, setup);
		assertEquals(1, lines.size(), lines.toString());
		assertTrue(lines.get(0).matches("Pristine per corpse +0\\.99 +start 1 +-1%  Tracked, 5 shafts"), lines.get(0));
	}

	private static JsonObject num(double value, String source, int basis) {
		JsonObject num = new JsonObject();
		num.addProperty("value", value);
		num.addProperty("source", source);
		if (basis > 0) {
			num.addProperty("basis", basis);
			num.addProperty("unit", "shafts");
		}
		return num;
	}

	@Test
	void picksTheRunningSessionElseTheNewest() throws IOException {
		List<SessionSummary> sessions = JournalStats.sessions(read("journal.jsonl", JournalEntry.class));
		long newest = sessions.stream().mapToLong(SessionSummary::start).max().orElseThrow();
		assertEquals(newest, ReportParts.pick(sessions, null).start());
		assertEquals(newest, ReportParts.pick(sessions, 42L).start());
		SessionSummary old = sessions.get(5);
		assertEquals(old, ReportParts.pick(sessions, old.id()));
	}

	// the design's privacy test: a known name, uuid + home folder never get out
	@Test
	void noNamesUuidsOrHomeFolders() throws IOException {
		NameMask mask = NameMask.defaults();
		mask.update("Steve_42", List.of("Alex_99"));
		Scrub scrub = new Scrub(mask);
		String uuid = "069a79f4-44e9-4726-a5be-fca90e38aaf5";
		List<String> lines = List.of("Box Steve_42 stats at 4, 4", "  Party: Alex_99, Steve_42", "    at net.x(/home/steve/mods/a.jar)",
				"uuid " + uuid + " or " + uuid.replace("-", ""), "C:\\Users\\steve\\AppData\\Roaming\\.minecraft", "/Users/steve/Library");
		String hud = "{\"boxes\":[{\"id\":\"mine\",\"title\":\"Steve_42 coins\",\"lines\":[{\"text\":\"hi Alex_99\"}]}],"
				+ "\"path\":\"C:\\\\Users\\\\steve\\\\x\",\"owner\":\"" + uuid + "\"}";
		Report report = new Report("AB12", List.of(scrub.line("Note: Steve_42 here")), List.of(new Section("HUD, as shown",
				lines.stream().map(scrub::line).toList())), List.of(new Part("hud", scrub.json(hud))), List.of());
		String text = ReportText.text(report);
		ReportText.Parsed parsed = ReportText.parse(text);
		for (String all : List.of(text, parsed.parts().get("hud"))) {
			for (String secret : List.of("Steve_42", "Alex_99", "steve", uuid, uuid.replace("-", ""))) {
				assertFalse(all.contains(secret), secret + " got out:\n" + all);
			}
		}
		assertTrue(text.contains("Box You stats"));
		assertTrue(text.contains("Party: Player1, You"));
		assertTrue(parsed.parts().get("hud").contains("\"title\":\"You coins\""), "keys stay, values masked");
		JsonParser.parseString(parsed.parts().get("hud"));
	}

	// LiveMoney.recording w/o the game
	private static java.util.function.BiFunction<Map<String, ItemPrice>, Map<String, String>, Valuation> recording(Settings settings) {
		return (prices, names) -> recording(settings, prices, names);
	}

	private static Valuation recording(Settings settings, Map<String, ItemPrice> prices, Map<String, String> names) {
		return new Valuation(id -> {
			ItemPrice price = TODAY.get(id);
			if (price != null) prices.put(id, price);
			return price;
		}, settings.money(), ItemIds.bundled(new java.util.AbstractMap<>() {
			@Override
			public String get(Object name) {
				String id = FETCHED.get(name);
				if (id != null) names.put((String) name, id);
				return id;
			}

			@Override
			public java.util.Set<Map.Entry<String, String>> entrySet() {
				return FETCHED.entrySet();
			}
		}));
	}

	// LiveMoney.recordingRules w/o the game
	private static PriceRules recordingRules(Settings settings, Map<String, ItemPrice> prices, Map<String, String> names) {
		Valuation valuation = recording(settings, prices, names);
		return new PriceRules(valuation.today(), settings.money(), valuation.ids(), TextPatterns.defaults());
	}

	private static <T> List<T> read(String file, Class<T> type) throws IOException {
		return ReportAgain.lines(Files.readString(SAVES.resolve(file), StandardCharsets.UTF_8), type);
	}

	private static String random(int length) {
		StringBuilder out = new StringBuilder();
		java.util.Random random = new java.util.Random(1);
		for (int i = 0; i < length; i++) out.append((char) ('a' + random.nextInt(26)));
		return out.toString();
	}
}
