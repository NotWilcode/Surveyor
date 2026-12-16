package dev.skysurveyor.journal;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.function.ToLongFunction;
import java.util.regex.Matcher;

import com.google.gson.JsonObject;

import dev.skysurveyor.calc.Fiesta;
import dev.skysurveyor.calc.GameData;
import dev.skysurveyor.detection.ShaftEvent;
import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.mining.MiningMeter;
import dev.skysurveyor.mining.MiningNow;
import dev.skysurveyor.util.Guard;

// design in Docs/journal-run-design.md. never reads a clock. client thread
public final class JournalRun {
	public interface Output {
		void onShaft(JournalEntry entry);

		void onMining(MiningEntry entry);

		void onStash(StashEntry entry);

		void onBreak(BreakEntry entry);

		void onPauseEnded(boolean shaft, boolean stillPaused);

		// playing in an archived session brings it back, save the file
		default void onArchived(Archived archived) {
		}
	}

	public interface Pricer {
		JournalEntry withPrices(JournalEntry entry);

		MiningEntry withPrices(MiningEntry entry);
	}

	private final Journal journal;
	private final OutsideMining outside;
	private final Stash stash;
	private final Breaks breaks;
	private final Pauses pauses;
	private final MiningNow meter;
	// sacks msgs, tab list, election data
	private final Fiesta fiesta;
	private final BooleanSupplier inMiningArea;
	private final BooleanSupplier inShaft;
	private final Pricer pricer;
	private final Output output;
	// loaded lines go in front
	private final List<JournalEntry> entries = new ArrayList<>();
	private final List<MiningEntry> mining = new ArrayList<>();
	private final List<StashEntry> stashed = new ArrayList<>();
	private final List<BreakEntry> paused = new ArrayList<>();
	// the shaft lefts time, for the stamp
	private long eventAt;
	// readers only see these, archived sessions left out. raw lists for resume + allX
	private Archived archived = Archived.NONE;
	private final List<JournalEntry> shown = new ArrayList<>();
	private final List<MiningEntry> shownMining = new ArrayList<>();
	private final List<BreakEntry> shownBreaks = new ArrayList<>();
	// up on every archive change, counts can go down then
	private int views;

	// times read on every use, a settings change counts from then on
	public JournalRun(TextPatterns patterns, BooleanSupplier inMiningArea, BooleanSupplier inShaft, Pricer pricer, Output output,
			Supplier<TrackingTimes> times) {
		journal = new Journal(patterns, inMiningArea, this::onEntry, () -> times.get().sessionGapMillis());
		GameData data = GameData.defaults();
		outside = new OutsideMining(patterns, inMiningArea, journal::activeSession, this::onMining, block -> data.gemOfBlock(block) != null);
		stash = new Stash(patterns, inMiningArea, journal::activeSession, this::onStash);
		breaks = new Breaks(inMiningArea, journal::activeSession, this::onBreak, () -> times.get().breakMillis());
		pauses = new Pauses(inMiningArea, journal::activeSession, this::onBreak, () -> times.get().pauseMillis());
		meter = new MiningNow(inMiningArea);
		fiesta = new Fiesta(patterns);
		this.inMiningArea = inMiningArea;
		this.inShaft = inShaft;
		this.pricer = pricer;
		this.output = output;
	}

	// each part guarded
	public void onEvent(ShaftEvent event, long now) {
		eventAt = now;
		// before the journal, shaft left reads it
		Guard.run("mining meter", () -> meter.onEvent(event, now));
		Guard.run("journal", () -> journal.onEvent(event, now));
		Guard.run("outside mining", () -> outside.onEvent(event, now));
		Guard.run("stash", () -> stash.onEvent(event, now));
		Guard.run("breaks", () -> breaks.onEvent(event, now));
		Guard.run("pause", () -> pauseEnded(pauses.onEvent(event, now), event instanceof ShaftEvent.ShaftEntered));
		// after the journal, like the old listener
		Guard.run("fiesta", () -> {
			// mines only, a bazaar claim elsewhere isnt a drop
			if (event instanceof ShaftEvent.SacksChanged sacks && (inMiningArea.getAsBoolean() || inShaft.getAsBoolean())) {
				fiesta.onSacks(now, sacks.added());
			}
			if (event instanceof ShaftEvent.ShaftEntered) fiesta.onShaftEntered();
		});
	}

	// after the trackers poll
	public void onTabList(List<String> lines, long now) {
		fiesta.onTabList(now, lines);
		meter.onColdResistance(coldResistance(lines));
	}

	// consumable timers running now, for the shafts mining stats
	public void onEffects(Set<String> running) {
		meter.onEffects(running);
	}

	// the stats widgets line, -1 = not shown (the player picks the stats per island)
	static int coldResistance(List<String> lines) {
		TextPatterns patterns = TextPatterns.defaults();
		for (String line : lines) {
			Matcher m = patterns.match("tab.stat_cold_resistance", TextPatterns.clean(line));
			if (m != null) return (int) TextPatterns.number(m.group("value"));
		}
		return -1;
	}

	// any thread, fiesta syncs
	public void onElection(JsonObject json, long now) {
		fiesta.onElection(now, json);
	}

	public void onChat(String legacy, long now) {
		stash.onChat(now, legacy);
	}

	// after the trackers block hit
	public void onBlockHit(long now) {
		Guard.run("journal block hit", () -> journal.onBlockHit(now));
		Guard.run("outside mining block hit", () -> outside.onBlockHit(now));
		Guard.run("stash block hit", () -> stash.onBlockHit(now));
		Guard.run("breaks block hit", () -> breaks.onBlockHit(now));
		Guard.run("pause block hit", () -> pauseEnded(pauses.onBlockHit(now), false));
		Guard.run("mining meter block hit", () -> meter.onHit(now));
	}

	public void onBlockBreak(String block, int ticks, boolean clean, List<String> gone, long now) {
		int spread = MiningMeter.spread(block, gone);
		Guard.run("outside mining block break", () -> outside.onBlockBreak(block, spread));
		meter.onBreak(now, block, ticks, clean, spread);
	}

	// every tick, so a slow block isnt a pause
	public void onStillMining(long now) {
		meter.onHit(now);
	}

	// after the trackers world change
	public void onWorldChange(long now) {
		journal.onWorldChange(now);
		outside.onWorldChange(now);
		meter.onWorldChange();
	}

	// atSpawn = setting on, in the mines, near the spot. flask = its timer running
	public void onTick(boolean atSpawn, boolean flask, long now) {
		Guard.run("pause tick", () -> {
			pauses.tick(now, atSpawn);
			if (pauses.paused()) journal.keepAlive(now);
		});
		Guard.run("fiesta tick", () -> fiesta.onTick(now, inShaft.getAsBoolean(), flask));
	}

	// true = manual pause on now, null = no session to pause. paused() says if the spawn still holds it
	public Boolean togglePause(long now) {
		Boolean manual = pauses.toggle(now);
		if (manual == null) return null;
		// spawn pause holds w/ manual off
		if (pauses.paused()) journal.keepAlive(now);
		return manual;
	}

	public void newSession(long now) {
		// pauses saves the old ones pause itself
		journal.newSession(now);
	}

	public void close(long now) {
		// open pause, else its time counts again after a restart
		Guard.run("pause close", () -> pauses.stop(now));
	}

	// files load in any order, entries stay loaded if resume throws
	public void loadedShafts(List<JournalEntry> loaded) {
		entries.addAll(0, loaded);
		show();
		Guard.run("resume journal", () -> Resume.shafts(journal, breaks, entries, mining, paused));
	}

	public void loadedMining(List<MiningEntry> loaded) {
		mining.addAll(0, loaded);
		show();
		Guard.run("resume mining", () -> Resume.activity(journal, breaks, entries, mining, paused));
	}

	public void loadedStash(List<StashEntry> loaded) {
		stashed.addAll(0, loaded);
	}

	public void loadedBreaks(List<BreakEntry> loaded) {
		paused.addAll(0, loaded);
		show();
		Guard.run("resume breaks", () -> Resume.activity(journal, breaks, entries, mining, paused));
	}

	// read b4 the lists, or set by the screen
	public void archive(Archived now) {
		archived = now;
		views++;
		show();
	}

	public Archived archived() {
		return archived;
	}

	public int views() {
		return views;
	}

	private void show() {
		shown.clear();
		shownMining.clear();
		shownBreaks.clear();
		for (JournalEntry e : entries) if (!archived.has(e.sessionId())) shown.add(e);
		for (MiningEntry e : mining) if (!archived.has(e.sessionId())) shownMining.add(e);
		for (BreakEntry e : paused) if (!archived.has(e.sessionId())) shownBreaks.add(e);
	}

	// new lines in an archived session (resumed): it comes back, the rebuild shows the line
	private <T> void add(List<T> raw, List<T> shownList, long sessionId, T item) {
		raw.add(item);
		if (!archived.has(sessionId)) {
			shownList.add(item);
			return;
		}
		archive(archived.without(List.of(sessionId)));
		output.onArchived(archived);
	}

	private void pauseEnded(boolean ended, boolean shaft) {
		if (ended) output.onPauseEnded(shaft, pauses.paused());
	}

	private void onMining(MiningEntry found) {
		MiningEntry entry = Guard.get("mining prices", () -> pricer.withPrices(found), () -> found.withPrices(Map.of()));
		add(mining, shownMining, entry.sessionId(), entry);
		output.onMining(entry);
	}

	private void onStash(StashEntry entry) {
		stashed.add(entry);
		output.onStash(entry);
	}

	private void onBreak(BreakEntry entry) {
		add(paused, shownBreaks, entry.sessionId(), entry);
		output.onBreak(entry);
	}

	// inside journal.onEvent, a throw leaves it half done
	private void onEntry(JournalEntry finished) {
		JournalEntry mined = Guard.get("entry mining", () -> finished.withMining(meter.shaftStats(finished.enteredAt(), finished.endedAt())), () -> finished);
		// only ur own portal, like the spawn timer
		JournalEntry spawned = mined.searchMillis() == null ? mined : mined.withSpawnBlock(meter.spawnBlock());
		JournalEntry stamped = Guard.get("entry stamp", () -> spawned.withFiesta(fiesta.reading(eventAt).on(), fiesta.flaskMillis()), () -> spawned);
		JournalEntry entry = Guard.get("entry prices", () -> pricer.withPrices(stamped), () -> stamped.withPrices(Map.of()));
		add(entries, shown, entry.sessionId(), entry);
		output.onShaft(entry);
	}

	public boolean searchRunning() {
		return journal.searchRunning();
	}

	// newest session, alive or not
	public Journal.Session session() {
		return journal.session();
	}

	// new object on every change
	public Journal.Session activeSession(long now) {
		return journal.activeSession(now);
	}

	public long lastActivity() {
		return journal.lastActivity();
	}

	public Long spawnTimerMillis(long now) {
		return journal.spawnTimerMillis(now);
	}

	public boolean paused(long now) {
		return pauses.paused(now);
	}

	public boolean onBreak(long now) {
		return breaks.onBreak(now);
	}

	public Fiesta.Reading fiesta(long now) {
		return fiesta.reading(now);
	}

	// null = unknown
	public Fiesta.State fiestaState(long now, boolean flask) {
		return fiesta.state(now, flask);
	}

	public boolean boosting() {
		return meter.boosting();
	}

	// null = -
	public Long efficiency(long now) {
		return meter.percent(now);
	}

	// oldest 1st
	public List<Double> efficiencyTrack(long now) {
		return meter.track(now);
	}

	// up w/ new shafts, down only when views() moves
	public int entryCount() {
		return shown.size();
	}

	public List<JournalEntry> entries() {
		return List.copyOf(shown);
	}

	public List<JournalEntry> entries(int from) {
		return List.copyOf(shown.subList(from, shown.size()));
	}

	// changes on file load
	public JournalEntry firstEntry() {
		return shown.isEmpty() ? null : shown.getFirst();
	}

	public List<JournalEntry> sessionEntries(Journal.Session session) {
		return trailing(shown, JournalEntry::sessionId, session);
	}

	// archived ones too, for show archived
	public List<JournalEntry> allEntries() {
		return List.copyOf(entries);
	}

	public List<MiningEntry> allMining() {
		return List.copyOf(mining);
	}

	public List<BreakEntry> allBreaks() {
		return List.copyOf(paused);
	}

	// saved in order, so its entries are last
	private static <T> List<T> trailing(List<T> list, ToLongFunction<T> sessionId, Journal.Session session) {
		if (session == null) return List.of();
		int first = list.size();
		while (first > 0 && sessionId.applyAsLong(list.get(first - 1)) == session.id()) first--;
		return List.copyOf(list.subList(first, list.size()));
	}

	// up w/ new mining, down only when views() moves
	public int miningCount() {
		return shownMining.size();
	}

	public List<MiningEntry> mining(int from) {
		return List.copyOf(shownMining.subList(from, shownMining.size()));
	}

	// changes on file load
	public MiningEntry firstMining() {
		return shownMining.isEmpty() ? null : shownMining.getFirst();
	}

	public List<MiningEntry> sessionMining(Journal.Session session) {
		return trailing(shownMining, MiningEntry::sessionId, session);
	}

	public long stashed(long sessionId) {
		return Stash.grew(stashed, sessionId);
	}

	// up w/ new breaks, down only when views() moves
	public int breakCount() {
		return shownBreaks.size();
	}

	public List<BreakEntry> breaks() {
		return List.copyOf(shownBreaks);
	}

	// changes on file load
	public BreakEntry firstBreak() {
		return shownBreaks.isEmpty() ? null : shownBreaks.getFirst();
	}

	// incl the one going on now
	public List<BreakEntry> sessionBreaks(Journal.Session session, long now) {
		if (session == null) return List.of();
		List<BreakEntry> list = new ArrayList<>(trailing(shownBreaks, BreakEntry::sessionId, session));
		BreakEntry current = breaks.current(now);
		if (current != null && current.sessionId() == session.id()) list.add(current);
		BreakEntry pause = pauses.current(now);
		if (pause != null && pause.sessionId() == session.id()) list.add(pause);
		return list;
	}
}
