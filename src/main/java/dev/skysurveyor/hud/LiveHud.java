package dev.skysurveyor.hud;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

import net.minecraft.SharedConstants;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.item.MissingItemModel;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.skysurveyor.Surveyor;
import dev.skysurveyor.ability.AbilityTimer;
import dev.skysurveyor.calc.GuideText;
import dev.skysurveyor.calc.NumberId;
import dev.skysurveyor.calc.ShaftModel;
import dev.skysurveyor.calc.Verdict;
import dev.skysurveyor.calc.YourNumbers;
import dev.skysurveyor.data.CorpseType;
import dev.skysurveyor.data.FossilSpots;
import dev.skysurveyor.data.ItemNames;
import dev.skysurveyor.data.ShaftNames;
import dev.skysurveyor.deployable.DeployableTimers;
import dev.skysurveyor.detection.LiveTracker;
import dev.skysurveyor.detection.Shaft;
import dev.skysurveyor.detection.TabListParser;
import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.effects.Consumable;
import dev.skysurveyor.hud.HudData.SessionTotals;
import dev.skysurveyor.hud.HudData.Totals;
import dev.skysurveyor.hud.HudLayout.Box;
import dev.skysurveyor.journal.BreakEntry;
import dev.skysurveyor.journal.Breaks;
import dev.skysurveyor.journal.CorpseCounts;
import dev.skysurveyor.journal.Journal;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.journal.JournalRun;
import dev.skysurveyor.journal.JournalStats;
import dev.skysurveyor.journal.JournalStats.CorpseCount;
import dev.skysurveyor.journal.MetalYield;
import dev.skysurveyor.journal.MiningEntry;
import dev.skysurveyor.journal.PersonalBests;
import dev.skysurveyor.journal.ToastText;
import dev.skysurveyor.mining.EfficiencyStats;
import dev.skysurveyor.money.Coins;
import dev.skysurveyor.money.DropList;
import dev.skysurveyor.money.LiveMoney;
import dev.skysurveyor.money.MoneyStats;
import dev.skysurveyor.money.SessionMoney;
import dev.skysurveyor.money.ShaftValue;
import dev.skysurveyor.progression.Goal;
import dev.skysurveyor.progression.ProgressionList;
import dev.skysurveyor.screen.ModScreen;
import dev.skysurveyor.settings.LiveSettings;
import dev.skysurveyor.settings.SummarySettings;
import dev.skysurveyor.util.DataFolder;
import dev.skysurveyor.util.Guard;
import dev.skysurveyor.util.MissingNote;

public final class LiveHud {
	private static final Logger LOGGER = LoggerFactory.getLogger("Surveyor");
	private static final int REFRESH_TICKS = 4;
	private static final Identifier HYPIXEL_GEM = Identifier.parse("hypixel_skyblock:item/collections/gemstone/jasper/fine_jasper_gem");
	// shafts today never get near this lol
	private static final int TODAY_LOOKBACK = 2000;
	// display choice
	private static final long TOAST_FADE = 300;
	private static final String DEFAULT_JSON = HudLayout.firstStart().toJson();
	// locale's own 12h/24h
	private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT);
	private static final String MOD_VERSION = Surveyor.modVersion();

	private final LiveTracker tracker;
	private final JournalRun journal;
	private final LiveMoney money;
	private final LiveSettings settings;
	private final Supplier<Map<Consumable, Long>> consumables;
	private final BooleanSupplier effectsMissing;
	private final Supplier<AbilityTimer.View> ability;
	private final BooleanSupplier abilityMissing;
	private final Supplier<DeployableTimers.Shown> deployable;
	// last ability text drawn, a new second redraws right away
	private String abilityShown;
	private HudLayout layout = HudLayout.firstStart();
	// movable shaft toast, client thread only
	private ToastText toast;
	private ToastClock toastClock;
	private Goal.Status goal;
	private HudData data = HudData.live(SessionTotals.NONE, Totals.NONE, null, null, null, 0, ShaftNames.defaults(),
			MetalYield.ENCHANTED);
	// new object per saved shaft, compared by identity
	private Journal.Session totalsSession;
	private SessionTotals totals = SessionTotals.NONE;
	private int totalsEntries;
	private JournalEntry totalsFirst;
	private Totals allTime = Totals.NONE;
	private Totals lastShaft;
	private JournalEntry lastEntry;
	private int moneyChanges = -1;
	private int seenViews;
	private List<JournalEntry> sessionEntries = List.of();
	private Double lastShaftCoins;
	private List<MiningEntry> sessionMining = List.of();
	private int outsideCount = -1;
	private MiningEntry outsideFirst;
	// the shaft ur in, redone when it changes
	private Shaft totalsShaft;
	private int totalsVersion;
	private Totals shaftTotals;
	// type code -> shafts since. redone on save
	private Map<String, Long> savedDry = Map.of();
	private int dryEntries = -1;
	private JournalEntry dryFirst;
	// redone when a shaft is saved
	private List<HudData.Spawn> recentSpawns = List.of();
	private int spawnEntries = -1;
	private JournalEntry spawnFirst;
	// summed on sumsIo
	private final HudSums sums;
	// a drawn box read a pb at the last prepare, pbs only redone then
	private boolean pbsDrawn;
	private long todayCount;
	private LocalDate todayDate;
	private int todayEntries = -1;
	private List<Prepared> prepared;
	private int preparedWidth;
	private int preparedHeight;
	private int preparedLook;
	// own single thread, saves in order + never wait behind sums
	private final ExecutorService fileIo = thread("Surveyor HUD file");
	private final ExecutorService sumsIo = thread("Surveyor HUD");
	private boolean inMines;
	private boolean inShaft;
	private volatile boolean[] testPlace;
	private HudFile file;
	private int tick;
	private final TickRate tickRate = new TickRate();
	private final TabListParser tabList = new TabListParser(TextPatterns.defaults());
	// client thread. null = no widget, or a new world till the next tab list
	private TabListParser.Pity pity;
	// one per tab widget, client thread
	private final Map<WidgetNote, MissingNote> notes = new EnumMap<>(WidgetNote.class);
	// guide's, kept while its numbers rebuild. null = none yet
	private Double closeCall;
	private Map<String, Double> usual = Map.of();
	private int usualCount = -1;
	private JournalEntry usualFirst;
	private final PingTimer pingTimer = new PingTimer();
	// drops line, redone when an input changes + a line wants it. client thread
	private final Cached sessionDrops = new Cached();
	private final Cached shaftDrops = new Cached();
	private final Cached allTimeDrops = new Cached();

	private record Prepared(Box box, HudRenderer.Measured measured, HudRenderer.Bounds bounds) {
	}

	public LiveHud(LiveTracker tracker, JournalRun journal, LiveMoney money, LiveSettings settings,
			Supplier<Map<Consumable, Long>> consumables, BooleanSupplier effectsMissing, Supplier<AbilityTimer.View> ability,
			BooleanSupplier abilityMissing, Supplier<DeployableTimers.Shown> deployable) {
		this.consumables = consumables;
		this.deployable = deployable;
		this.effectsMissing = effectsMissing;
		this.ability = ability;
		this.abilityMissing = abilityMissing;
		for (WidgetNote note : WidgetNote.values()) notes.put(note, new MissingNote());
		this.tracker = tracker;
		this.journal = journal;
		this.money = money;
		this.settings = settings;
		sums = new HudSums(new HudSums.Journal(journal::entryCount, journal::firstEntry, journal::entries, journal::miningCount,
				journal::firstMining, journal::mining, journal::breakCount, journal::breaks),
				new HudSums.Money(money::valuer, money::freshValuer, money::excluded, money::spend), sumsIo,
				task -> Minecraft.getInstance().execute(task), () -> Surveyor.SETTINGS.get().journal().tracking().breakMillis());
	}

	private static ExecutorService thread(String name) {
		return Executors.newSingleThreadExecutor(task -> {
			Thread thread = new Thread(task, name);
			thread.setDaemon(true);
			return thread;
		});
	}

	public void onTabList(List<String> lines) {
		pity = tabList.pity(lines);
		notes.get(WidgetNote.PITY).update(System.currentTimeMillis(), TabListParser.pityMissing(lines, tracker.inMiningArea(), pity));
	}

	// old island's number never lingers after a warp
	public void onWorldChange() {
		pity = null;
		notes.get(WidgetNote.PITY).reset();
	}

	public void start(Minecraft client) {
		file = new HudFile(DataFolder.in(client.gameDirectory.toPath()).resolve("hud.json"), fileIo);
		file.load().thenAccept(read -> client.execute(() -> loaded(read)));
	}

	private void loaded(HudLayout read) {
		file.loaded();
		if (read == null) return;
		// editor changes made before the load win
		if (!unchanged()) {
			LOGGER.warn("Loaded {} after the HUD was changed in the editor; keeping the changes", file.path());
			return;
		}
		layout = read;
		prepared = null;
	}

	private boolean unchanged() {
		return layout.toJson().equals(DEFAULT_JSON);
	}

	// client thread, after changing the layout
	public void save() {
		prepared = null;
		if (file != null) file.save(layout.toJson(), this::unchanged);
	}

	// sums are thrown away, saves still run
	public void close() {
		sumsIo.shutdownNow();
		fileIo.shutdown();
		try {
			if (!fileIo.awaitTermination(5, TimeUnit.SECONDS)) LOGGER.warn("HUD save did not finish in time");
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	public HudLayout layout() {
		return layout;
	}

	// client thread only, call save() after
	public void setLayout(HudLayout layout) {
		this.layout = layout;
		prepared = null;
	}

	public HudData data() {
		return data;
	}

	public boolean visible(Box box) {
		return box.visible(inMines, inShaft);
	}

	public boolean inMines() {
		return inMines;
	}

	public boolean inShaft() {
		return inShaft;
	}

	// screenshot test only, null = where u really are
	public void testPlace(Boolean mines, Boolean shaft) {
		testPlace = mines == null ? null : new boolean[] {mines, shaft};
		if (testPlace != null) {
			inMines = mines;
			inShaft = shaft;
		}
	}

	// mixins, client thread
	public void onServerPing(int id) {
		tickRate.onPing(id, System.currentTimeMillis());
	}

	public void onServerChange() {
		tickRate.reset(System.currentTimeMillis());
		pingTimer.reset();
	}

	public void onBlockSent(int sequence) {
		pingTimer.onSent(sequence, System.currentTimeMillis());
	}

	public void onBlockAck(int sequence) {
		pingTimer.onAck(sequence, System.currentTimeMillis());
	}

	public void onTick(Minecraft client) {
		AbilityTimer.View abilityView = ability.get();
		String abilityText = HudData.abilityText(abilityView);
		boolean abilityMoved = !Objects.equals(abilityText, abilityShown);
		if (++tick % REFRESH_TICKS != 0 && !abilityMoved) return;
		abilityShown = abilityText;
		// hypixel pack check via models, kinda hacky. null till the loading overlay is gone
		if (client.gui.overlay() == null) {
			ItemNames.iconsLoaded(!(client.getModelManager().getItemModel(HYPIXEL_GEM) instanceof MissingItemModel));
		}
		long now = System.currentTimeMillis();
		Shaft shaft = tracker.currentShaft();
		inShaft = shaft != null;
		inMines = tracker.inMiningArea();
		boolean[] place = testPlace;
		if (place != null) {
			inMines = place[0];
			inShaft = place[1];
		}
		Journal.Session session = journal.activeSession(now);
		TextPatterns patterns = TextPatterns.defaults();
		// read once, io thread bumps it
		int changes = money.changes();
		// archived sessions moved: all again, counts can go down. both only go up, so the sum does too
		int views = journal.views();
		if (views != seenViews) {
			seenViews = views;
			totalsSession = null;
			totalsEntries = -1;
			totalsFirst = null;
			lastEntry = null;
			lastShaft = null;
			outsideCount = -1;
			dryEntries = -1;
			spawnEntries = -1;
			todayEntries = -1;
			usualCount = -1;
		}
		changes += views;
		boolean revalue = changes != moneyChanges;
		moneyChanges = changes;
		boolean newSession = session != totalsSession;
		if (newSession) {
			totalsSession = session;
			sessionEntries = journal.sessionEntries(session);
			totals = SessionTotals.of(sessionEntries, patterns);
		}
		JournalEntry last = lastEntry;
		if (journal.entryCount() != totalsEntries) {
			// only new ones, all again if the file loaded in front of them
			JournalEntry first = journal.firstEntry();
			boolean again = first != totalsFirst || totalsEntries < 0;
			List<JournalEntry> added = journal.entries(again ? 0 : totalsEntries);
			allTime = (again ? Totals.NONE : allTime).plus(Totals.of(added, patterns));
			totalsFirst = first;
			totalsEntries = journal.entryCount();
			if (!added.isEmpty()) {
				lastEntry = added.getLast();
				lastShaft = Totals.of(List.of(lastEntry), patterns);
			}
		}
		if (lastEntry != last || revalue) lastShaftCoins = lastEntry == null ? null : money.valuer().net(lastEntry);
		sums.update(changes);
		int miningCount = journal.miningCount();
		if (newSession || miningCount != outsideCount || journal.firstMining() != outsideFirst) {
			sessionMining = journal.sessionMining(session);
			outsideCount = miningCount;
			outsideFirst = journal.firstMining();
		}
		Totals thisShaft = shaft != null ? shaftTotals(shaft, patterns) : lastShaft;
		ShaftValue live = shaft != null ? money.live(shaft) : null;
		Double shaftCoins = shaft != null ? MoneyStats.net(live) : lastShaftCoins;
		int metalTier = money.settings().metalTierUsed().tier();
		List<BreakEntry> breaks = journal.sessionBreaks(session, now);
		HudSums.AllTime coins = sums.allTime();
		// editor shows every pb in its value list. data.pbRead = entry title read one after the boxes
		boolean wantPbs = pbsDrawn || data.pbRead() || client.gui.screen() instanceof EditHudScreen;
		// one change check per refresh, so the next shaft's title has a fresh guide
		Surveyor.GUIDE.refresh();
		ShaftModel.Guide guide = shaft == null || shaft.id() == null ? null : Surveyor.GUIDE.cachedGuide();
		YourNumbers numbers = guide == null ? null : Surveyor.GUIDE.cachedNumbers();
		if (Surveyor.GUIDE.cachedNumbers() != null) closeCall = Surveyor.GUIDE.cachedNumbers().get(NumberId.CLOSE_CALL);
		notes.get(WidgetNote.EFFECTS).update(now, effectsMissing.getAsBoolean());
		notes.get(WidgetNote.ABILITY).update(now, abilityMissing.getAsBoolean());
		long breakAfter = Surveyor.SETTINGS.get().journal().tracking().breakMillis();
		SessionTotals withBreaks = totals.withBreaks(breaks, breakAfter);
		data = HudData.live(withBreaks, allTime, thisShaft, journal.spawnTimerMillis(now), shaft, now, ShaftNames.defaults(),
				metalTier)
				.lastShaft(lastEntry, ShaftNames.defaults())
				.money(HudData.Money.live(money.sessionMoney(), session == null ? null : session.id(), sessionEntries, sessionMining, breaks,
						breakAfter, now, shaft != null ? shaftCoins : null, live == null ? null : live.rare(), shaftCoins, coins.worth(), coins.withShaft()))
				.miningXp(session == null ? null : Surveyor.SKILLS.session(session.id()), Surveyor.SKILLS.allTime(), Surveyor.SKILLS.level())
				.extra(extra(session, shaft, now, changes, wantPbs, metalTier, breaks))
				.paused(journal.paused(now))
				.onBreak(journal.onBreak(now))
				.pity(pity)
				.efficiency(journal.efficiency(now))
				.freezeIn(Surveyor.GUIDE.freezeIn(shaft, now))
				.shaftGain(shaftGain(shaft, guide, numbers))
				.campfireGain(campfireGain(shaft, guide, numbers))
				.keyCorpses(keyCorpses(shaft, now, guide, numbers, journal.efficiency(now) != null))
				.efficiencyTrack(journal.efficiencyTrack(now), shaft == null || shaft.id() == null ? null : usualEfficiency().get(shaft.id().type()))
				.recentSpawns(recentSpawns())
				.consumables(consumables.get())
				.ability(abilityView)
				.deployable(deployable.get())
				.portalLeft(Surveyor.PORTAL.ownLeft())
				.cooldownLeft(Surveyor.ENTRY_COOLDOWN.left())
				.notes(notesOn())
				.closeCall(closeCall)
				.game(game(client, now));
		if (shaft != null) {
			data.shaft(EntryShaft.live(shaft, FossilSpots.defaults()::has, Surveyor.SHAFT_EVENTS.current(), EntryTitleOverlay.fiesta(),
					verdictText(shaft, guide, numbers)), ShaftNames.defaults());
		}
		goal = goalStatus(session, sessionEntries, sessionMining, breaks, breakAfter, now, shaft != null ? shaftCoins : null, changes);
		data.goal(goal);
		drops(client, session, shaft, live, changes, miningCount);
		prepared = null;
	}

	// the progression goal now, null = none or not summed yet. the tab + the reached title read it
	public Goal.Status goal() {
		return goal;
	}

	// saved sessions on the io thread, + the running one w/o a saved shaft + the shaft ur in
	private Goal.Status goalStatus(Journal.Session session, List<JournalEntry> saved, List<MiningEntry> mining, List<BreakEntry> breaks,
			long breakAfter, long now, Double inside, int changes) {
		Goal g = Surveyor.PROGRESSION.goal();
		if (g == null) return null;
		Surveyor.PROGRESSION_ROWS.refresh();
		sums.updateGoal(g.setAt(), changes);
		HudSums.GoalSums sum = sums.goal(g.setAt());
		if (sum == null) return null;
		double made = sum.made();
		// a session isnt in the sums till its 1st shaft
		if (session != null && saved.isEmpty()) {
			long from = Math.max(session.id(), g.setAt());
			List<MiningEntry> after = mining.stream().filter(entry -> entry.at() > g.setAt()).toList();
			Double coins = money.sessionMoney().live(from, List.of(), after, breaks, breakAfter, now, null).coins();
			if (coins != null) made += coins;
		}
		if (inside != null) made += inside;
		ProgressionList.Result rows = Surveyor.PROGRESSION_ROWS.result();
		ProgressionList.Row row = rows.row(g.id());
		// the row says the rows are built for this goal. its price is from now, the goals from where it started
		Double price = row != null && row.tier() == g.tier() ? rows.goalPrice() : null;
		return new Goal.Status(g, price, made, sum.perHour());
	}

	private Set<WidgetNote> notesOn() {
		Set<WidgetNote> on = EnumSet.noneOf(WidgetNote.class);
		notes.forEach((note, missing) -> {
			if (missing.on()) on.add(note);
		});
		return on;
	}

	// only not looted ones, once per type
	private static String keyCorpses(Shaft shaft, long now, ShaftModel.Guide guide, YourNumbers numbers, boolean mining) {
		if (shaft == null || shaft.id() == null || guide == null) return null;
		List<String> parts = new ArrayList<>();
		Map<String, CorpseCount> counts = CorpseCounts.of(shaft);
		for (CorpseType type : CorpseType.KEY_LOOT) {
			CorpseCount count = counts.get(type.label());
			if (count == null || count.looted() >= count.total()) continue;
			Double gain = Verdict.keyNow(guide, numbers, shaft.id(), shaft.corpses(), type.label(), now - shaft.enteredAt(),
					shaft.campfiresPlaced().size(), mining);
			if (gain == null) continue;
			String color = GuideText.colour(gain, guide.keyBand());
			parts.add(CorpseType.color(type.label()) + type.label() + " " + color + Coins.signed(gain));
		}
		return parts.isEmpty() ? null : String.join(" ", parts);
	}

	private static Double campfireGain(Shaft shaft, ShaftModel.Guide guide, YourNumbers numbers) {
		if (shaft == null) return null;
		return Verdict.campfire(guide, numbers, shaft.id(), shaft.corpses(), shaft.campfiresPlaced().size());
	}

	// once the corpses show, like the entry title
	private static String verdictText(Shaft shaft, ShaftModel.Guide guide, YourNumbers numbers) {
		if (shaft.corpses().isEmpty() || guide == null) return null;
		Verdict verdict = Verdict.of(guide, numbers, shaft.id(), shaft.corpses());
		if (verdict != null) return verdict.text();
		return Verdict.waiting(guide, numbers, shaft.id(), shaft.corpses()) ? Verdict.WAITING : null;
	}

	private static Double shaftGain(Shaft shaft, ShaftModel.Guide guide, YourNumbers numbers) {
		if (shaft == null) return null;
		Verdict verdict = Verdict.of(guide, numbers, shaft.id(), shaft.corpses());
		return verdict == null ? null : verdict.gain();
	}

	// type -> median, the line charts dashes. redone when entries change
	private Map<String, Double> usualEfficiency() {
		if (journal.entryCount() != usualCount || journal.firstEntry() != usualFirst) {
			Map<String, Double> map = new HashMap<>();
			for (EfficiencyStats.Type type : EfficiencyStats.of(journal.entries()).types()) map.put(type.type(), type.all().median());
			usual = map;
			usualCount = journal.entryCount();
			usualFirst = journal.firstEntry();
		}
		return usual;
	}

	// cold changes dont bump the version, totals dont use it
	private Totals shaftTotals(Shaft shaft, TextPatterns patterns) {
		if (shaft != totalsShaft || shaft.version() != totalsVersion || shaftTotals == null) {
			shaftTotals = Totals.of(shaft, patterns);
			totalsShaft = shaft;
			totalsVersion = shaft.version();
		}
		return shaftTotals;
	}

	private void drops(Minecraft client, Journal.Session session, Shaft shaft, ShaftValue live, int changes, int miningCount) {
		boolean wantSession = false;
		boolean wantShaft = false;
		boolean wantAllTime = false;
		// editor shows every box + line
		boolean editing = client.gui.screen() instanceof EditHudScreen;
		for (Box box : layout.boxes) {
			if (!editing && !visible(box)) continue;
			for (HudLayout.Line line : box.lines) {
				HudValue value = line.hudValue();
				if (value == null || !value.multiRow() || !editing && !line.shown) continue;
				switch (line.range()) {
					case SHAFT -> wantShaft = true;
					case ALL_TIME -> wantAllTime = true;
					default -> wantSession = true;
				}
			}
		}
		if (wantSession) {
			data.drops(HudValue.Range.SESSION, sessionDrops.get(() -> {
				return list(HudSums.sessionLines(money.sessionMoney(), money.valuer(), sessionEntries, shaft != null ? live : null, sessionMining));
			}, sessionEntries, session, shaft, live, changes, miningCount, journal.firstMining()));
		}
		if (wantShaft) {
			data.drops(HudValue.Range.SHAFT, shaftDrops.get(() -> {
				DropList.Lines in = new DropList.Lines();
				if (shaft != null) in.shaft(live);
				else if (lastEntry != null) in.shaft(money.valuer().value(lastEntry));
				return list(in);
			}, shaft, live, lastEntry, changes));
		}
		if (wantAllTime) {
			DropList.Lines shafts = sums.allTime().shaftLines();
			DropList.Lines outside = sums.allTime().outsideLines();
			// shaft ur in + the running sessions mining count like in all-time coins
			if (shafts != null && outside != null) {
				List<MiningEntry> running = SessionMoney.runningMining(sessionEntries, sessionMining);
				data.drops(HudValue.Range.ALL_TIME, allTimeDrops.get(() -> {
					return list(HudSums.allTimeLines(money.valuer(), shafts.plus(outside), shaft != null, live, running));
				}, shafts, outside, shaft, live, running, changes));
			}
		}
	}

	private DropList list(DropList.Lines in) {
		return in.list(money.settings().isIronman(), TextPatterns.defaults());
	}

	// inputs compared by identity, numbers by value
	private static final class Cached {
		private Object[] inputs;
		private DropList list;

		DropList get(Supplier<DropList> compute, Object... now) {
			if (inputs == null || !same(inputs, now)) {
				list = compute.get();
				inputs = now;
			}
			return list;
		}

		private static boolean same(Object[] a, Object[] b) {
			for (int i = 0; i < a.length; i++) {
				if (a[i] != b[i] && !(a[i] instanceof Number && a[i].equals(b[i]))) return false;
			}
			return true;
		}
	}

	private List<HudData.Spawn> recentSpawns() {
		JournalEntry first = journal.firstEntry();
		if (journal.entryCount() != spawnEntries || first != spawnFirst) {
			recentSpawns = HudData.lastSpawns(journal.entries());
			spawnEntries = journal.entryCount();
			spawnFirst = first;
		}
		return recentSpawns;
	}

	private HudData.Extra extra(Journal.Session session, Shaft shaft, long now, int changes, boolean wantPbs, int metalTier,
			List<BreakEntry> breaks) {
		ShaftNames names = ShaftNames.defaults();
		JournalEntry first = journal.firstEntry();
		if (journal.entryCount() != dryEntries || first != dryFirst) {
			savedDry = JournalStats.drystreaks(journal.entries(), names.codes());
			dryEntries = journal.entryCount();
			dryFirst = first;
		}
		String inType = shaft == null || shaft.id() == null ? null : shaft.id().type();
		Map<String, Long> dry = new HashMap<>();
		savedDry.forEach((type, count) -> dry.put(HudValue.targetTag(names.name(type)), PersonalBests.liveDry(count, type, shaft != null, inType)));
		// paused time left out, breaks not
		Long sessionMillis = session == null ? null : Math.max(0, now - session.id() - Breaks.paused(breaks, session.id(), now));
		Long since = shaft != null || lastEntry == null ? null : Math.max(0, now - lastEntry.endedAt());
		LocalDate today = LocalDate.now();
		if (!today.equals(todayDate) || todayEntries != journal.entryCount()) {
			todayCount = JournalStats.shaftsOn(journal.entries(Math.max(0, journal.entryCount() - TODAY_LOOKBACK)), today, ZoneId.systemDefault());
			todayDate = today;
			todayEntries = journal.entryCount();
		}
		List<PersonalBests.Def> pbs = settings.get().personalBests().list();
		HudValue.personalBests(pbs);
		sums.updatePbs(pbs, changes, wantPbs);
		return new HudData.Extra(dry, sessionMillis, since, todayCount, sums.pbTexts(pbs, inType, metalTier));
	}

	private HudData.Game game(Minecraft client, long now) {
		// java 20+ puts a narrow nbsp before AM/PM, not every font has it
		String clock = LocalTime.now().format(CLOCK).replace('\u202f', ' ').replace('\u00a0', ' ');
		return new HudData.Game(client.getFps(), pingTimer.ping(now), tickRate.tps(now), clock, MOD_VERSION,
				SharedConstants.getCurrentVersion().name());
	}

	// client thread. top right = vanillas toast slot, movable = drawn w/ the hud
	public void showToast(ToastText text) {
		Minecraft client = Minecraft.getInstance();
		SummarySettings summary = settings.get().summary();
		if (summary.position() == SummarySettings.Position.TOP_RIGHT) {
			client.gui.toastManager().addToast(new ShaftToast(client.font, text, summary.style(), summary.seconds()));
			return;
		}
		toast = text;
		toastClock = new ToastClock();
		toastClock.tick(Util.getMillis(), false);
	}

	// toast hides + pauses while one is open
	public static boolean modScreenOpen() {
		return Minecraft.getInstance().gui.screen() instanceof ModScreen;
	}

	// null = not measured yet
	public Long ping(long now) {
		return pingTimer.ping(now);
	}

	public Double tps(long now) {
		return tickRate.tps(now);
	}

	public void render(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft client = Minecraft.getInstance();
		boolean modScreen = modScreenOpen();
		// before the early return, so mod screen time doesnt count
		if (toast != null) toastClock.tick(Util.getMillis(), modScreen);
		// editor draws the boxes itself
		if (client.gui.hud.isHidden() || client.gui.screen() instanceof EditHudScreen) return;
		int width = graphics.guiWidth();
		int height = graphics.guiHeight();
		HudLook look = HudRenderer.look();
		if (prepared == null || width != preparedWidth || height != preparedHeight || look.version() != preparedLook) {
			preparedLook = look.version();
			prepared = prepare(client, width, height);
			preparedWidth = width;
			preparedHeight = height;
		}
		List<HudLook.Drawn> looked = new ArrayList<>();
		for (Prepared box : prepared) {
			if (box.measured().looked()) looked.add(HudRenderer.drawn(box.box(), box.measured(), box.bounds()));
		}
		// own guard, a broken look leaves plain boxes
		if (!looked.isEmpty()) Guard.run("hud look", () -> look.paint(graphics, looked, null, true));
		for (Prepared box : prepared) HudRenderer.draw(graphics, client.font, box.box(), box.measured(), box.bounds());
		if (!modScreen) drawToast(graphics, client, width, height);
	}

	// report: boxes as last drawn, client thread. empty = none drawn yet
	public List<String> shownText() {
		List<String> lines = new ArrayList<>();
		if (prepared == null) return lines;
		for (Prepared box : prepared) {
			HudRenderer.Bounds at = box.bounds();
			String name = box.box().title == null || box.box().title.isBlank() ? box.box().id : TextPatterns.strip(box.box().title);
			lines.add("Box " + name + " at " + at.x() + ", " + at.y() + ", " + at.width() + "x" + at.height());
			for (HudRow row : box.measured().rows()) {
				String text = row.text() == null ? "" : TextPatterns.strip(row.text());
				String right = row.right() == null ? "" : TextPatterns.strip(row.right());
				if (row.graph() != null && text.isEmpty() && right.isEmpty()) text = "(graph)";
				lines.add("  " + text + (right.isEmpty() ? "" : "  " + right));
			}
		}
		return lines;
	}

	private void drawToast(GuiGraphicsExtractor graphics, Minecraft client, int width, int height) {
		if (toast == null) return;
		SummarySettings summary = settings.get().summary();
		long shown = Math.round(summary.seconds() * 1000 * client.gui.toastManager().getNotificationDisplayTimeMultiplier());
		long age = toastClock.age();
		if (!summary.movableToast() || age >= shown + TOAST_FADE) {
			toast = null;
			return;
		}
		float alpha = age < TOAST_FADE ? (float) age / TOAST_FADE : age > shown ? 1 - (float) (age - shown) / TOAST_FADE : 1;
		Box box = layout.toastOrDefault();
		ToastRenderer.Size size = ToastRenderer.size(client.font, toast, summary.style());
		HudRenderer.Bounds bounds = ToastRenderer.bounds(size, box, width, height);
		// text under ~4% alpha isnt drawn anyway
		ToastRenderer.draw(graphics, client.font, toast, summary.style(), size, box, bounds, Math.max(0.05f, alpha));
	}

	private List<Prepared> prepare(Minecraft client, int width, int height) {
		List<Prepared> result = new ArrayList<>();
		// hidden boxes only measured when a shown one hangs on them
		Map<Box, HudRenderer.Measured> measured = new IdentityHashMap<>();
		Function<Box, HudRenderer.Measured> measure = box -> measured.computeIfAbsent(box,
				b -> HudRenderer.measure(client.font, b, HudBoxText.rows(b, data, false)));
		Predicate<Box> shown = box -> visible(box) && !measure.apply(box).rows().isEmpty();
		Map<Box, HudRenderer.Bounds> placed = HudPlace.place(layout.boxes, box -> HudRenderer.size(measure.apply(box), box), shown,
				width, height);
		for (Box box : layout.boxes) {
			if (shown.test(box)) result.add(new Prepared(box, measure.apply(box), placed.get(box)));
		}
		pbsDrawn = data.pbRead();
		return result;
	}
}
