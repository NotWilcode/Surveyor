package dev.skysurveyor.journal;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.ToLongFunction;
import java.util.function.UnaryOperator;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.skysurveyor.detection.ShaftEvent;
import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.mining.MiningMeter;
import dev.skysurveyor.mining.MiningNow;
import dev.skysurveyor.money.LiveMoney;
import dev.skysurveyor.settings.DevSettings;
import dev.skysurveyor.settings.LiveSettings;
import dev.skysurveyor.settings.SummarySettings;
import dev.skysurveyor.util.DataFolder;
import dev.skysurveyor.util.Guard;

// local chat or toast only, nothing sent
public final class LiveJournal {
	private static final Logger LOGGER = LoggerFactory.getLogger("Surveyor");

	private final Journal journal;
	private final OutsideMining outside;
	private final Stash stash;
	private final PriceCheck priceCheck = new PriceCheck();
	private final Breaks breaks;
	private final Pauses pauses;
	private final MiningNow meter;
	private final FirstRunHint firstRun = new FirstRunHint();
	private final LiveMoney money;
	private final LiveSettings settings;
	// every .jsonl write + load, in order per file
	private final ExecutorService io = Executors.newSingleThreadExecutor(task -> {
		Thread thread = new Thread(task, "Surveyor journal");
		thread.setDaemon(true);
		return thread;
	});
	private final Saved<JournalEntry> saved = new Saved<>();
	private final Saved<MiningEntry> savedMining = new Saved<>();
	private final Saved<StashEntry> savedStash = new Saved<>();
	private final Saved<BreakEntry> savedBreaks = new Saved<>();
	// client thread only, loaded entries go in front
	private final List<JournalEntry> entries = saved.list;
	private final List<MiningEntry> mining = savedMining.list;
	private final List<StashEntry> stashed = savedStash.list;
	private final List<BreakEntry> paused = savedBreaks.list;
	private Consumer<ToastText> toasts = text -> {
	};
	private final List<Consumer<JournalEntry>> entryListeners = new ArrayList<>();
	private UnaryOperator<JournalEntry> stamp = entry -> entry;

	public LiveJournal(BooleanSupplier inMiningArea, LiveMoney money, LiveSettings settings) {
		journal = new Journal(TextPatterns.defaults(), inMiningArea, this::onEntry);
		outside = new OutsideMining(TextPatterns.defaults(), inMiningArea, journal::activeSession, this::onMining);
		stash = new Stash(TextPatterns.defaults(), inMiningArea, journal::activeSession, savedStash::add);
		breaks = new Breaks(inMiningArea, journal::activeSession, savedBreaks::add);
		pauses = new Pauses(journal::activeSession, savedBreaks::add);
		meter = new MiningNow(inMiningArea);
		this.money = money;
		this.settings = settings;
	}

	public void onToast(Consumer<ToastText> listener) {
		toasts = listener;
	}

	// fiesta etc, before its saved
	public void stampEntries(UnaryOperator<JournalEntry> stamp) {
		this.stamp = stamp;
	}

	public void addEntryListener(Consumer<JournalEntry> listener) {
		entryListeners.add(listener);
	}

	public void start(Minecraft client) {
		Path folder = DataFolder.in(client.gameDirectory.toPath());
		saved.load(client, new JournalFile(folder.resolve("journal.jsonl"), io), () -> Resume.shafts(journal, breaks, entries, mining, paused));
		savedMining.load(client, new JsonLinesFile<>(folder.resolve("mining.jsonl"), MiningEntry.class, entry -> entry.items() != null, io),
				() -> Resume.activity(journal, breaks, entries, mining, paused));
		savedStash.load(client, new JsonLinesFile<>(folder.resolve("stash.jsonl"), StashEntry.class, entry -> entry.grew() > 0, io), () -> {
		});
		savedBreaks.load(client, new JsonLinesFile<>(folder.resolve("breaks.jsonl"), BreakEntry.class, entry -> entry.to() > entry.from(), io),
				() -> Resume.activity(journal, breaks, entries, mining, paused));
	}

	private static final class Saved<T> {
		final List<T> list = new ArrayList<>();
		// client thread
		boolean complete;
		private JsonLinesFile<T> file;

		void load(Minecraft client, JsonLinesFile<T> file, Runnable after) {
			this.file = file;
			file.load().thenAccept(loaded -> client.execute(() -> {
				list.addAll(0, loaded);
				complete = !file.failed();
				LOGGER.info("Loaded {} entries from {}", loaded.size(), file.path());
				// entries stay loaded if resume throws
				Guard.run("resume " + file.path().getFileName(), after);
			}));
		}

		void add(T entry) {
			list.add(entry);
			if (file != null) file.append(entry);
		}
	}

	// each part guarded
	public void onEvent(ShaftEvent event) {
		boolean wasRunning = journal.searchRunning();
		long now = System.currentTimeMillis();
		// before the journal, shaft left reads it
		Guard.run("mining meter", () -> meter.onEvent(event, now));
		Guard.run("journal", () -> journal.onEvent(event, now));
		Guard.run("outside mining", () -> outside.onEvent(event, now));
		Guard.run("stash", () -> stash.onEvent(event, now));
		Guard.run("breaks", () -> breaks.onEvent(event, now));
		// prices age in a long shaft too
		Guard.run("price check", () -> {
			if (priceCheck.onEvent(event, now)) money.refresh();
		});
		logTimerStart(wasRunning);
	}

	public void onChat(String legacy) {
		stash.onChat(System.currentTimeMillis(), legacy);
	}

	public void onBlockHit() {
		boolean wasRunning = journal.searchRunning();
		long now = System.currentTimeMillis();
		Guard.run("journal block hit", () -> journal.onBlockHit(now));
		Guard.run("outside mining block hit", () -> outside.onBlockHit(now));
		Guard.run("stash block hit", () -> stash.onBlockHit(now));
		Guard.run("price check block hit", () -> priceCheck.onBlockHit(now));
		Guard.run("breaks block hit", () -> breaks.onBlockHit(now));
		Guard.run("mining meter block hit", () -> meter.onHit(now));
		logTimerStart(wasRunning);
	}

	// atSpawn = setting on, in the mines, near the spot. client thread
	public void onPauseTick(boolean atSpawn) {
		long now = System.currentTimeMillis();
		pauses.tick(now, atSpawn);
		if (pauses.paused()) journal.keepAlive(now);
	}

	// true = manual pause on now, null = no session to pause. paused() says if the spawn still holds it. client thread
	public Boolean togglePause() {
		long now = System.currentTimeMillis();
		Boolean manual = pauses.toggle(now);
		if (manual == null) return null;
		// spawn pause holds w/ manual off
		if (pauses.paused()) journal.keepAlive(now);
		return manual;
	}

	// client thread
	public boolean paused() {
		return pauses.paused(System.currentTimeMillis());
	}

	public boolean onBreak(long now) {
		return breaks.current(now) != null;
	}

	// local chat only, nothing sent. client thread
	public void onTick(boolean inMines) {
		if (firstRun.check(inMines, saved.complete, entries.size())) {
			Minecraft.getInstance().gui.hud.getChat().addClientSystemMessage(Component.literal(FirstRunHint.TEXT));
			if (settings.get().dev().autoRecord() == DevSettings.AutoRecord.MINING_AREAS) {
				Minecraft.getInstance().gui.hud.getChat().addClientSystemMessage(Component.literal(FirstRunHint.RECORDING));
			}
		}
	}

	public void onBlockBreak(String block, int ticks, boolean clean, List<String> gone) {
		meter.onBreak(System.currentTimeMillis(), block, ticks, clean, MiningMeter.spread(block, gone));
	}

	// every tick, so a slow block isnt a pause
	public void onStillMining() {
		meter.onHit(System.currentTimeMillis());
	}

	public boolean boosting() {
		return meter.boosting();
	}

	// null = -. client thread
	public Long efficiency(long now) {
		return meter.percent(now);
	}

	// oldest 1st. client thread
	public List<Double> efficiencyTrack(long now) {
		return meter.track(now);
	}

	// after the trackers world change
	public void onWorldChange() {
		journal.onWorldChange(System.currentTimeMillis());
		outside.onWorldChange(System.currentTimeMillis());
		meter.onWorldChange();
	}

	private void logTimerStart(boolean wasRunning) {
		if (!wasRunning && journal.searchRunning()) LOGGER.info("Spawn timer started");
	}

	// only goes up. client thread
	public int entryCount() {
		return entries.size();
	}

	public List<JournalEntry> entries() {
		return List.copyOf(entries);
	}

	public List<JournalEntry> entries(int from) {
		return List.copyOf(entries.subList(from, entries.size()));
	}

	// changes on file load. client thread
	public JournalEntry firstEntry() {
		return entries.isEmpty() ? null : entries.getFirst();
	}

	// new object on every change
	public Journal.Session activeSession(long now) {
		return journal.activeSession(now);
	}

	public long lastActivity() {
		return journal.lastActivity();
	}

	public List<JournalEntry> sessionEntries(Journal.Session session) {
		return trailing(entries, JournalEntry::sessionId, session);
	}

	// saved in order, so its entries are last
	private static <T> List<T> trailing(List<T> list, ToLongFunction<T> sessionId, Journal.Session session) {
		if (session == null) return List.of();
		int first = list.size();
		while (first > 0 && sessionId.applyAsLong(list.get(first - 1)) == session.id()) first--;
		return List.copyOf(list.subList(first, list.size()));
	}

	// only goes up. client thread
	public int miningCount() {
		return mining.size();
	}

	public List<MiningEntry> mining(int from) {
		return List.copyOf(mining.subList(from, mining.size()));
	}

	// changes on file load. client thread
	public MiningEntry firstMining() {
		return mining.isEmpty() ? null : mining.getFirst();
	}

	public List<MiningEntry> sessionMining(Journal.Session session) {
		return trailing(mining, MiningEntry::sessionId, session);
	}

	// client thread
	public long stashed(long sessionId) {
		return Stash.grew(stashed, sessionId);
	}

	// only goes up. client thread
	public int breakCount() {
		return paused.size();
	}

	public List<BreakEntry> breaks() {
		return List.copyOf(paused);
	}

	// changes on file load. client thread
	public BreakEntry firstBreak() {
		return paused.isEmpty() ? null : paused.getFirst();
	}

	// incl the one going on now. client thread
	public List<BreakEntry> sessionBreaks(Journal.Session session, long now) {
		if (session == null) return List.of();
		List<BreakEntry> list = new ArrayList<>(trailing(paused, BreakEntry::sessionId, session));
		BreakEntry current = breaks.current(now);
		if (current != null && current.sessionId() == session.id()) list.add(current);
		BreakEntry pause = pauses.current(now);
		if (pause != null && pause.sessionId() == session.id()) list.add(pause);
		return list;
	}

	public Long spawnTimerMillis(long now) {
		return journal.spawnTimerMillis(now);
	}

	// for bug reports
	public Map<String, Integer> skippedLines() {
		Map<String, Integer> skipped = new LinkedHashMap<>();
		for (Saved<?> part : List.of(saved, savedMining, savedStash, savedBreaks)) {
			if (part.file != null) skipped.put(part.file.path().getFileName().toString(), part.file.skipped());
		}
		return skipped;
	}

	public void newSession() {
		// pauses saves the old ones pause itself
		journal.newSession(System.currentTimeMillis());
	}

	public void close() {
		// open pause, else its time counts again after a restart
		Guard.run("pause close", () -> pauses.stop(System.currentTimeMillis()));
		io.shutdown();
		try {
			if (!io.awaitTermination(5, TimeUnit.SECONDS)) LOGGER.warn("Journal writes did not finish in time");
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	// fetches only whats stale
	private void onMining(MiningEntry found) {
		savedMining.add(Guard.get("mining prices", () -> money.withPrices(found), () -> found.withPrices(Map.of())));
		money.refresh();
	}

	// inside journal.onEvent, a throw leaves it half done
	private void onEntry(JournalEntry finished) {
		JournalEntry mined = Guard.get("entry mining", () -> finished.withMining(meter.shaftStats(finished.enteredAt(), finished.endedAt())), () -> finished);
		// only ur own portal, like the spawn timer
		JournalEntry spawned = mined.searchMillis() == null ? mined : mined.withSpawnBlock(meter.spawnBlock());
		JournalEntry stamped = Guard.get("entry stamp", () -> stamp.apply(spawned), () -> spawned);
		JournalEntry entry = Guard.get("entry prices", () -> money.withPrices(stamped), () -> stamped.withPrices(Map.of()));
		saved.add(entry);
		Guard.each("entry listener", entryListeners, entry);
		SummarySettings.Show show = settings.get().summary().show();
		if (show.chat()) {
			Guard.run("chat summary", () -> {
				var chat = Minecraft.getInstance().gui.hud.getChat();
				for (String line : SummaryText.lines(entry, journal.session(), money.value(entry), money.settings())) {
					chat.addClientSystemMessage(Component.literal(line));
				}
			});
		}
		if (show.toast()) {
			Guard.run("toast", () -> toasts.accept(ToastText.of(entry, journal.session(), money.value(entry), money.settings().isIronman())));
		}
	}
}
