package dev.skysurveyor.journal;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.LongFunction;
import java.util.function.LongSupplier;

import dev.skysurveyor.detection.ShaftEvent;
import dev.skysurveyor.detection.ShaftEvent.ShaftEntered;

// paused time leaves session time + per hour rates, session stays open (nick, 2026-11-28)
// spawn = on the base camp spawn a while, manual = /sv session pause
// manual ends on mining or a shaft, profits kept counting while paused (0.28.4-design)
public final class Pauses {
	public static final String SPAWN = "spawn";
	public static final String MANUAL = "manual";
	// every warp + shaft exit lands here (recs 11-08 to 11-21)
	public static final double SPAWN_X = 0.5;
	public static final double SPAWN_Y = 128;
	public static final double SPAWN_Z = 200.5;
	// display choice
	public static final double SPAWN_RADIUS = 3;
	// display choice, the settings default. u stood 5 to 10 s after landing a few times (recs)
	public static final long SPAWN_DELAY_MILLIS = 10_000;

	private final MiningClock clock;
	private final LongFunction<Journal.Session> session;
	private final Consumer<BreakEntry> listener;
	private final LongSupplier delay;
	private boolean manual;
	// the session its in, -1 = none
	private long sessionId = -1;
	// -1 = not there
	private long atSpawnSince = -1;
	// -1 = not paused
	private long pausedSince = -1;
	private String kind;

	public Pauses(BooleanSupplier inMiningArea, LongFunction<Journal.Session> session, Consumer<BreakEntry> listener) {
		this(inMiningArea, session, listener, () -> SPAWN_DELAY_MILLIS);
	}

	public Pauses(BooleanSupplier inMiningArea, LongFunction<Journal.Session> session, Consumer<BreakEntry> listener, LongSupplier delay) {
		this.clock = new MiningClock(MiningClock.Scope.MINES_OR_SHAFT, inMiningArea);
		this.session = session;
		this.listener = listener;
		this.delay = delay;
	}

	public static boolean nearSpawn(double x, double y, double z) {
		double dx = x - SPAWN_X;
		double dz = z - SPAWN_Z;
		return dx * dx + dz * dz <= SPAWN_RADIUS * SPAWN_RADIUS && Math.abs(y - SPAWN_Y) <= SPAWN_RADIUS;
	}

	// atSpawn = setting on, in the mines, near the spot
	public void tick(long now, boolean atSpawn) {
		if (!atSpawn) atSpawnSince = -1;
		else if (atSpawnSince < 0) atSpawnSince = now;
		follow(now);
		update(now);
	}

	// true = paused now, null = no session to pause
	public Boolean toggle(long now) {
		follow(now);
		if (sessionId < 0) return null;
		manual = !manual;
		update(now);
		return manual;
	}

	// true = ended the manual pause. after the journal, so a new session is there
	public boolean onBlockHit(long now) {
		return clock.onBlockHit(now) && endManual(now);
	}

	public boolean onEvent(ShaftEvent event, long now) {
		boolean mined = clock.onEvent(event, now);
		return (mined || event instanceof ShaftEntered) && endManual(now);
	}

	// display choice
	public static String endedText(boolean shaft, boolean stillPaused) {
		return "§e[Surveyor] " + (shaft ? "You entered a shaft" : "You started mining") + ", so your pause is off."
				+ (stillPaused ? " Still paused while you stand on the Base Camp spawn." : "");
	}

	private boolean endManual(long now) {
		follow(now);
		if (!manual) return false;
		manual = false;
		// spawn may still hold it, like a toggle
		update(now);
		return true;
	}

	public boolean manual() {
		return manual;
	}

	// as of the last tick or toggle
	public boolean paused() {
		return pausedSince >= 0;
	}

	public boolean paused(long now) {
		follow(now);
		return paused();
	}

	// null = none
	public BreakEntry current(long now) {
		follow(now);
		return open(now);
	}

	private BreakEntry open(long now) {
		if (pausedSince < 0 || sessionId < 0) return null;
		long from = Math.max(pausedSince, sessionId);
		return now > from ? new BreakEntry(BreakEntry.VERSION, sessionId, from, now, kind) : null;
	}

	// session ran out: nothing saved, like before. new one: saved in the old. manual never carries over
	private void follow(long now) {
		Journal.Session current = session.apply(now);
		long id = current == null ? -1 : current.id();
		if (id == sessionId) return;
		if (id >= 0 && pausedSince >= 0) end(now);
		pausedSince = -1;
		kind = null;
		manual = false;
		sessionId = id;
	}

	// open pause saved + manual off, f.e. quit
	public void stop(long now) {
		follow(now);
		manual = false;
		if (pausedSince >= 0) end(now);
	}

	private void update(long now) {
		boolean spawn = atSpawnSince >= 0 && now - atSpawnSince >= delay.getAsLong();
		boolean paused = sessionId >= 0 && (manual || spawn);
		String want = spawn ? SPAWN : MANUAL;
		if (paused && pausedSince < 0) {
			// from landing, the wait only hides the flicker after a shaft
			pausedSince = spawn ? atSpawnSince : now;
			kind = want;
		} else if (paused && !want.equals(kind)) {
			// other kind took over, own entry from here
			end(now);
			pausedSince = now;
			kind = want;
		} else if (!paused && pausedSince >= 0) {
			end(now);
		}
	}

	private void end(long now) {
		BreakEntry ended = open(now);
		if (ended != null) listener.accept(ended);
		pausedSince = -1;
		kind = null;
	}
}
