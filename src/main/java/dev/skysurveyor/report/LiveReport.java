package dev.skysurveyor.report;

import java.io.IOException;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.systems.DeviceInfo;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;

import dev.skysurveyor.Surveyor;
import dev.skysurveyor.ability.AbilityTimer;
import dev.skysurveyor.calc.FiestaText;
import dev.skysurveyor.calc.GuideRun;
import dev.skysurveyor.calc.LiveGuide;
import dev.skysurveyor.debug.Checks;
import dev.skysurveyor.debug.CrashPickup;
import dev.skysurveyor.debug.DebugInfo;
import dev.skysurveyor.debug.EventLog;
import dev.skysurveyor.debug.LiveDebug;
import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.effects.Consumable;
import dev.skysurveyor.journal.BreakEntry;
import dev.skysurveyor.journal.Journal;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.journal.JournalStats;
import dev.skysurveyor.journal.JournalStats.SessionSummary;
import dev.skysurveyor.journal.MiningEntry;
import dev.skysurveyor.money.Excluded;
import dev.skysurveyor.money.PriceBook;
import dev.skysurveyor.progression.ProgressionList;
import dev.skysurveyor.progression.ProgressionRows;
import dev.skysurveyor.progression.Upgrades;
import dev.skysurveyor.recorder.NameMask;
import dev.skysurveyor.recorder.RecordingFiles;
import dev.skysurveyor.report.ReportText.Part;
import dev.skysurveyor.report.ReportText.Section;
import dev.skysurveyor.settings.LiveSettings;
import dev.skysurveyor.settings.Settings;
import dev.skysurveyor.util.DataFolder;
import dev.skysurveyor.util.Format;
import dev.skysurveyor.util.GameText;
import dev.skysurveyor.util.Guard;

// the report screen reads through here. clipboard only on a click, nothing is sent anywhere
public final class LiveReport {
	private static final DateTimeFormatter MADE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm '(UTC'xxx')'");
	private static final DateTimeFormatter STARTED = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
	// no 0/O, 1/I
	private static final String ID_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
	private static final SecureRandom RANDOM = new SecureRandom();

	private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss");
	// display choices
	private static final int EARLIER_ERRORS = 10;
	private static final int LAST_MARKS = 20;
	private static final int LAST_SETTINGS = 20;
	private static final int LAST_EVENTS = 40;
	private static final long NO_SESSION_LOGS = 2 * 60 * 60_000L;

	private LiveReport() {
	}

	public static String newId() {
		StringBuilder id = new StringBuilder();
		for (int i = 0; i < 4; i++) id.append(ID_CHARS.charAt(RANDOM.nextInt(ID_CHARS.length())));
		return id.toString();
	}

	// for the session picker, newest 1st
	public record SessionPick(long id, long start, int shafts, boolean running) {
	}

	public static List<SessionPick> sessions(int max) {
		Journal.Session active = Surveyor.JOURNAL.activeSession(System.currentTimeMillis());
		List<SessionSummary> sessions = JournalStats.sessions(Surveyor.JOURNAL.entries());
		List<SessionPick> picks = new ArrayList<>();
		for (SessionSummary session : sessions.subList(0, Math.min(max, sessions.size()))) {
			picks.add(new SessionPick(session.id(), session.start(), session.shafts(), active != null && active.id() == session.id()));
		}
		return picks;
	}

	// everything read from the game + the mods live state, client thread
	// from + to = the picked session, null = none
	// others = the sessions besides the picked one, newest 1st. setup null = calculator not built
	public record Gathered(String id, ReportOptions options, List<String> head, List<Section> sections, List<Part> parts, List<SessionSummary> others,
			Scrub scrub, Long from, Long to, Calc calc) {
	}

	// what the calculator read + showed
	public record Calc(GuideRun.Setup setup, JsonObject shown, List<JournalEntry> entries, List<MiningEntry> mining, List<BreakEntry> breaks) {
	}

	// the text + what fit into it. io thread made it
	public record Built(Gathered gathered, ReportText.Report report, String text, ReportRecordings.Pick recordings) {
		public int bytes() {
			return ReportText.bytes(text);
		}

		// null = no session
		public String view() {
			return report.parts().stream().filter(p -> p.name().equals("view")).map(Part::json).findFirst().orElse(null);
		}
	}

	public static Gathered gather(Minecraft client, String id, ReportOptions options) {
		Scrub scrub = new Scrub(names(client));
		long now = System.currentTimeMillis();
		ZoneId zone = ZoneId.systemDefault();
		List<String> head = new ArrayList<>();
		head.add("Made: " + MADE.format(ZonedDateTime.now(zone)) + ", Surveyor " + LiveDebug.version(Surveyor.MOD_ID) + ", Minecraft "
				+ LiveDebug.version("minecraft"));
		head.add("About: " + (options.about() == null ? "not picked" : options.about().displayName()));
		String note = ReportOptions.cleanNote(options.note());
		head.add("Note: " + (note.isEmpty() ? "none" : note));
		List<Section> sections = new ArrayList<>();
		sections.add(new Section("Checks", Checks.lines(Surveyor.CHECKS.run())));
		List<Part> parts = new ArrayList<>();
		Settings settings = Surveyor.SETTINGS.get();
		parts.add(new Part("config", scrub.json(ReportParts.GSON.toJson(LiveSettings.toJson(settings)))));

		List<JournalEntry> entries = Surveyor.JOURNAL.entries();
		List<MiningEntry> mining = Surveyor.JOURNAL.mining(0);
		List<BreakEntry> breaks = Surveyor.JOURNAL.breaks();
		List<SessionSummary> sessions = JournalStats.sessions(entries, mining, breaks, settings.journal().tracking().breakMillis());
		Journal.Session active = Surveyor.JOURNAL.activeSession(now);
		SessionSummary session = options.wantsSession()
				? ReportParts.pick(sessions, options.session() != null ? options.session() : active == null ? null : active.id())
				: null;
		if (session == null) {
			head.add("Session: none");
		} else {
			boolean running = active != null && active.id() == session.id();
			head.add("Session: " + STARTED.format(java.time.Instant.ofEpochMilli(session.start()).atZone(zone)) + ", " + session.shafts()
					+ " shafts" + (running ? ", running" : options.session() != null ? ", picked" : ", the newest"));
			Excluded excluded = Surveyor.MONEY.excluded();
			SessionView.Shown shown = SessionView.of(session, Surveyor.MONEY.valuer(), excluded, Surveyor.MONEY.spend(), zone);
			sections.add(new Section("Session, as shown", shown.session()));
			sections.add(new Section("Shafts, as shown", shown.shafts()));
			PriceBook book = Surveyor.MONEY.book();
			parts.addAll(ReportParts.session(session, shown, new ReportParts.Prices(Surveyor.MONEY::recording,
					book.bazaarAt(), book.binsAt(), book.isEmpty()), excluded, Surveyor.MONEY.uses(session.id()), Surveyor.MONEY.sales(session.id()), scrub));
		}
		sections.add(new Section("Marks", marks(session)));
		sections.add(new Section("Calculator, as shown",
				CalcView.lines(Surveyor.GUIDE.cachedNumbers(), Surveyor.GUIDE.cachedGuide(), settings.calculator())));
		ProgressionView.Inputs progressionIn = progressionInputs();
		ProgressionRows rows = Surveyor.PROGRESSION_ROWS;
		ProgressionList.Result progression = rows.state() == ProgressionRows.State.READY ? rows.result() : null;
		sections.add(new Section("Progression, as shown", ProgressionView.lines(rows.state().name(), progression, progressionIn,
				options.about() == ReportOptions.About.PROGRESSION, options.gear())));
		parts.add(new Part("progression", scrub.json(ReportParts.GSON.toJson(ProgressionView.part(progression, progressionIn, options.gear())))));
		sections.add(new Section("HUD, as shown", hud(client)));
		sections.add(ReportOptions.maybe(options.gear(), "Gear", options.gear() ? gear(client, zone) : List.of()));
		List<String> changed = DebugInfo.changedSettings(LiveSettings.toJson(settings), LiveSettings.toJson(Settings.DEFAULTS));
		sections.add(new Section("Settings not at default", changed.isEmpty() ? List.of("none") : changed));
		sections.add(new Section("Settings changed lately", tail(Surveyor.EVENT_LOG.lines(EventLog.Kind.SETTING), LAST_SETTINGS, EventLog.Line::text, "none lately")));
		sections.add(new Section("Errors", errors()));
		CrashPickup.Crash crash = Surveyor.lastCrash;
		if (crash != null) sections.add(new Section("Crash last time", crash.lines()));
		sections.add(new Section("Last events", lastEvents()));
		sections.add(new Section("Game", game(client, now)));
		sections.add(new Section("Versions", versions()));
		sections.add(ReportOptions.maybe(options.pc(), "PC", pc(client)));
		List<String> mods = LiveDebug.mods();
		sections.add(ReportOptions.maybe(options.mods(), "Other mods (" + mods.size() + ")", mods));
		List<String> overrides = TextPatterns.overrides();
		if (!overrides.isEmpty()) parts.add(new Part("patterns", scrub.line(String.join("\n", overrides))));
		List<SessionSummary> others = sessions.stream().filter(s -> session == null || s.id() != session.id()).toList();
		// the lines the shown build read, a newer shaft may not be in it yet
		LiveGuide.Read read = Surveyor.GUIDE.cachedRead();
		Calc calc = new Calc(Surveyor.GUIDE.cachedSetup(), CalcView.data(Surveyor.GUIDE.cachedNumbers(), Surveyor.GUIDE.cachedGuide()),
				read == null ? entries : first(entries, read.entries()), read == null ? mining : first(mining, read.mining()),
				read == null ? breaks : first(breaks, read.breaks()));
		// every line goes through the scrub here, not per section. ranked names 1st, last events are raw chat
		sections.forEach(sec -> scrub.learn(sec.lines()));
		return new Gathered(id, options, scrub(scrub, head), sections.stream().map(sec -> scrub(scrub, sec)).toList(), parts, others, scrub, session == null ? null : session.start(),
				session == null ? null : session.end(), calc);
	}

	private static ProgressionView.Inputs progressionInputs() {
		AbilityTimer.View ability = Surveyor.ABILITY.view();
		return new ProgressionView.Inputs(Upgrades.current().built(), ability == null ? null : ability.ability(), Set.copyOf(Surveyor.EFFECTS.running()),
				Surveyor.PROGRESSION.goal(), System.currentTimeMillis());
	}

	private static <T> List<T> first(List<T> list, int count) {
		return list.size() <= count ? list : list.subList(0, count);
	}

	private static List<String> gear(Minecraft client, ZoneId zone) {
		return Gear.lines(Surveyor.GEAR.tool(client.player), LiveGear.armor(client.player), GameText.tabListLines(client), TextPatterns.defaults(), zone);
	}

	// io thread
	public static Built build(Gathered gathered, Path folder) {
		List<Section> sections = new ArrayList<>(gathered.sections());
		List<String> files = new ArrayList<>(LiveDebug.files(folder));
		Surveyor.journalSkippedLines().forEach((file, skipped) -> {
			if (skipped > 0) files.add(file + ": " + skipped + " lines couldn't be read");
		});
		ReportRecordings.Pick recordings = ReportRecordings.Pick.NONE;
		if (gathered.options().recording()) {
			long now = System.currentTimeMillis();
			// no session: the last 2 h, a calc or hud bug is usually just now
			long from = gathered.from() != null ? gathered.from() : now - NO_SESSION_LOGS;
			long to = gathered.to() != null ? gathered.to() : now;
			try {
				recordings = ReportRecordings.pick(DataFolder.logs(folder), from, to, ZoneId.systemDefault());
			} catch (IOException e) {
				recordings = ReportRecordings.Pick.NONE;
			}
		}
		// after Game, before Versions
		int versions = sections.indexOf(sections.stream().filter(sec -> sec.title().equals("Versions")).findFirst().orElseThrow());
		sections.add(versions, scrub(gathered.scrub(), new Section("Files", files.isEmpty() ? List.of("none") : files)));
		sections.add(versions + 1, scrub(gathered.scrub(), ReportOptions.maybe(gathered.options().recording(), "Game logs", recordings.lines())));
		List<Part> parts = new ArrayList<>(gathered.parts());
		Calc in = gathered.calc();
		Part calc = ReportParts.calc(in.setup(), in.shown(), in.entries(), in.mining(), in.breaks(),
				new ReportParts.CalcSource(Surveyor.MONEY::recording, Surveyor.MONEY::recordingRules, Surveyor.MONEY.book().isEmpty()), gathered.scrub());
		// after prices, dropped before them when too big
		if (calc != null) parts.add(Math.min(parts.size(), indexAfter(parts, "prices")), calc);
		String hud = read(folder.resolve("hud.json"));
		if (hud != null) parts.add(new Part("hud", gathered.scrub().json(hud)));
		ReportText.Report report = new ReportText.Report(gathered.id(), gathered.head(), sections, parts, List.of());
		report = ReportText.fit(ReportParts.withOthers(report, gathered.others(), gathered.scrub()), ReportText.MAX_BYTES);
		return new Built(gathered, report, ReportText.text(report), recordings);
	}

	// 1 past the named part, else past config
	private static int indexAfter(List<Part> parts, String name) {
		for (int i = 0; i < parts.size(); i++) {
			if (parts.get(i).name().equals(name)) return i + 1;
		}
		return parts.isEmpty() ? 0 : 1;
	}

	// io thread. the zip w/ the files whole, returns it
	public static Path zip(Built built, Path gameDir) throws IOException {
		String name = ReportZip.PREFIX + RecordingFiles.NAME_TIME.format(ZonedDateTime.now()) + "-" + built.gathered().id();
		// a crash report holds the mod list + pc details, only w/ both switches on
		ReportOptions options = built.gathered().options();
		boolean crash = Surveyor.lastCrash != null && options.mods() && options.pc();
		return ReportZip.write(DataFolder.in(gameDir), gameDir, name, built.text(), built.view(), built.gathered().scrub(), built.recordings().in(),
				crash ? Surveyor.lastCrash.file() : null, options.gear());
	}

	public static Path folder(Path gameDir) {
		return DataFolder.in(gameDir).resolve(ReportZip.FOLDER);
	}

	private static NameMask names(Minecraft client) {
		NameMask mask = NameMask.defaults();
		List<String> online = new ArrayList<>();
		if (client.getConnection() != null) {
			for (PlayerInfo info : client.getConnection().getOnlinePlayers()) online.add(info.getProfile().name());
		}
		mask.update(client.getUser().getName(), online);
		return mask;
	}

	private static List<String> scrub(Scrub scrub, List<String> lines) {
		return lines.stream().map(scrub::line).toList();
	}

	private static Section scrub(Scrub scrub, Section section) {
		return new Section(section.title(), scrub(scrub, section.lines()));
	}

	// newest n, "when  text"
	private static List<String> tail(List<EventLog.Line> lines, int n, Function<EventLog.Line, String> text, String none) {
		if (lines.isEmpty()) return List.of(none);
		return lines.subList(Math.max(0, lines.size() - n), lines.size()).stream().map(l -> when(l.at()) + "  " + text.apply(l)).toList();
	}

	private static List<String> hud(Minecraft client) {
		List<String> lines = Surveyor.HUD.shownText();
		if (lines.isEmpty()) lines = List.of(client.gui.hud.isHidden() ? "hidden (F1)" : "no box shown here");
		return lines;
	}

	// this start w/ stacks, then earlier starts from the event log
	private static List<String> errors() {
		List<Guard.Failure> failures = Guard.failures();
		List<String> lines = new ArrayList<>();
		if (failures.isEmpty()) lines.add("none since start");
		for (Guard.Failure failure : failures) {
			// class only, a message can hold the game text it choked on
			lines.add(failure.what() + " (" + failure.count() + "x): " + DebugInfo.errorClass(failure.error()));
			if (failure.stack().isEmpty()) lines.add("    at " + failure.frame());
			for (String frame : failure.stack()) lines.add("    " + frame);
		}
		long started = Surveyor.EVENT_LOG.startedAt();
		List<EventLog.Line> earlier = Surveyor.EVENT_LOG.lines(EventLog.Kind.ERROR).stream().filter(l -> l.at() < started).toList();
		if (!earlier.isEmpty()) {
			lines.add("Earlier starts:");
			tail(earlier, EARLIER_ERRORS, l -> DebugInfo.errorLine(l.text()), "").forEach(line -> lines.add("  " + line));
		}
		return lines;
	}

	// marks made in the session, else the newest few
	private static List<String> marks(SessionSummary session) {
		List<EventLog.Line> marks = Surveyor.EVENT_LOG.lines(EventLog.Kind.MARK);
		if (session != null) {
			long from = session.start() - 60_000L;
			long to = session.end() + ReportRecordings.AFTER;
			marks = marks.stream().filter(m -> m.at() >= from && m.at() <= to).toList();
		}
		return tail(marks, LAST_MARKS, EventLog.Line::text, "none");
	}

	// newest last, w/o the kinds that have their own section
	private static List<String> lastEvents() {
		List<EventLog.Line> events = Surveyor.EVENT_LOG.lines().stream()
				.filter(l -> l.kind() != EventLog.Kind.MARK && l.kind() != EventLog.Kind.SETTING).toList();
		return tail(events, LAST_EVENTS, l -> l.kind().key() + "  " + (l.kind() == EventLog.Kind.ERROR ? DebugInfo.errorLine(l.text()) : l.text()), "none");
	}

	private static String when(long at) {
		return WHEN.format(java.time.Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()));
	}

	private static List<String> game(Minecraft client, long now) {
		List<String> lines = new ArrayList<>();
		lines.add("Area: " + (Surveyor.HUD.inShaft() ? "in a shaft" : Surveyor.HUD.inMines() ? "mining area" : "elsewhere"));
		Long ping = Surveyor.HUD.ping(now);
		Double tps = Surveyor.HUD.tps(now);
		lines.add("Ping: " + (ping == null ? "-" : ping + " ms") + ", TPS: " + (tps == null ? "-" : Format.decimal(tps)));
		PriceBook book = Surveyor.MONEY.book();
		lines.add("Prices: Bazaar " + age(book.bazaarAt(), now) + ", lowest BINs " + age(book.binsAt(), now)
				+ (Surveyor.MONEY.refreshing() ? ", fetching now" : ""));
		lines.add("Mining Fiesta: " + FiestaText.debug(Surveyor.JOURNAL.fiesta(now),
				Surveyor.flaskRunning() ? Surveyor.EFFECTS.left().get(Consumable.FIESTA_FLASK) : null, now));
		lines.add("Language: " + client.options.languageCode);
		lines.add("Pattern overrides: " + TextPatterns.overrides().size());
		lines.add("Game log: " + LiveDebug.recording(Surveyor.RECORDER));
		lines.add("Window: " + client.getWindow().getWidth() + "x" + client.getWindow().getHeight() + ", GUI scale " + client.getWindow().getGuiScale());
		return lines;
	}

	private static String age(long at, long now) {
		return at <= 0 ? "never fetched" : Format.duration(now - at) + " old";
	}

	private static List<String> versions() {
		List<String> lines = new ArrayList<>();
		for (String[] mod : new String[][] {{"Surveyor", Surveyor.MOD_ID}, {"Minecraft", "minecraft"}, {"Fabric Loader", "fabricloader"},
				{"Fabric API", "fabric-api"}, {"owo-lib", "owo"}}) {
			lines.add(mod[0] + ": " + LiveDebug.version(mod[1]));
		}
		return lines;
	}

	private static List<String> pc(Minecraft client) {
		List<String> lines = new ArrayList<>();
		lines.add("OS: " + System.getProperty("os.name") + " " + System.getProperty("os.version") + " " + System.getProperty("os.arch"));
		lines.add("Java: " + System.getProperty("java.version") + ", " + Runtime.getRuntime().maxMemory() / (1024 * 1024) + " MB for the game");
		lines.add("GPU: " + Guard.get("report gpu", () -> {
			GpuDevice device = RenderSystem.tryGetDevice();
			if (device == null) return "unknown";
			DeviceInfo info = device.getDeviceInfo();
			return info.name() + ", " + info.vendorName() + ", " + info.backendName() + " " + info.driverInfo();
		}, () -> "unknown"));
		// mods each add a pack, only the players own ones
		List<String> packs = client.getResourcePackRepository().getSelectedIds().stream().filter(id -> id.startsWith("file/") || id.startsWith("server"))
				.map(TextPatterns::strip).map(String::strip).toList();
		lines.add("Resource packs: " + (packs.isEmpty() ? "none" : String.join(", ", packs)));
		return lines;
	}

	// null = no file or unreadable
	private static String read(Path file) {
		try {
			return ReportZip.read(file);
		} catch (IOException e) {
			return null;
		}
	}
}
