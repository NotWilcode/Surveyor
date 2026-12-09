package dev.skysurveyor.journal;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.LongFunction;
import java.util.function.LongSupplier;

import dev.skysurveyor.detection.ShaftEvent;
import dev.skysurveyor.detection.ShaftEvent.ShaftEntered;
import dev.skysurveyor.detection.ShaftEvent.ShaftLeft;

// per hour rates skip breaks (money-tracker-design 3.8 B)
// mining = block hit or ability. shaft time always counts
// 1st breakAfter still counts, so live rate doesnt jump
// every gap over SAVE_MILLIS saved since 0.30.0-alpha.5, break after applied when summed
public final class Breaks {
	// nicks pick (11-15), display choice, not a game number. the default of break after
	public static final long BREAK_MILLIS = 2 * 60_000L;
	// break afters min. only gaps over 2 min saved b4 0.30.0-alpha.5
	public static final long SAVE_MILLIS = 30_000L;

	private final MiningClock clock;
	private final LongFunction<Journal.Session> session;
	private final Consumer<BreakEntry> listener;
	private final LongSupplier breakAfter;
	private long lastActiveAt = -1;
	// -1 = none
	private long activeSession = -1;

	public Breaks(BooleanSupplier inMiningArea, LongFunction<Journal.Session> session, Consumer<BreakEntry> listener) {
		this(inMiningArea, session, listener, () -> BREAK_MILLIS);
	}

	public Breaks(BooleanSupplier inMiningArea, LongFunction<Journal.Session> session, Consumer<BreakEntry> listener, LongSupplier breakAfter) {
		this.clock = new MiningClock(MiningClock.Scope.MINES_OR_SHAFT, inMiningArea);
		this.session = session;
		this.listener = listener;
		this.breakAfter = breakAfter;
	}

	// of breaks ended between from and until. pauses count whole
	// a pause sits inside a break, so overlap counts once
	public static long counted(List<BreakEntry> breaks, long from, long until, long breakAfter) {
		return within(spans(breaks, from, until, breakAfter), Long.MIN_VALUE, Long.MAX_VALUE);
	}

	// the counted time as spans, sorted, no overlap. a gap under breakAfter adds nothing
	public static List<long[]> spans(List<BreakEntry> breaks, long from, long until, long breakAfter) {
		List<long[]> spans = new ArrayList<>();
		for (BreakEntry entry : breaks) {
			if (entry.to() > until) continue;
			long start = Math.max(entry.from(), from) + (entry.paused() ? 0 : breakAfter);
			if (entry.to() > start) spans.add(new long[] {start, entry.to()});
		}
		spans.sort(Comparator.comparingLong(span -> span[0]));
		List<long[]> merged = new ArrayList<>();
		long end = Long.MIN_VALUE;
		for (long[] span : spans) {
			long start = Math.max(span[0], end);
			if (span[1] > start) merged.add(new long[] {start, span[1]});
			end = Math.max(end, span[1]);
		}
		return merged;
	}

	// of the spans inside from-to, so cut parts add up
	public static long within(List<long[]> spans, long from, long to) {
		long total = 0;
		for (long[] span : spans) {
			long start = Math.max(span[0], from);
			long end = Math.min(span[1], to);
			if (end > start) total += end - start;
		}
		return total;
	}

	// pauses only, for session time
	public static long paused(List<BreakEntry> breaks, long from, long until) {
		return counted(breaks.stream().filter(BreakEntry::paused).toList(), from, until, 0);
	}

	public void onBlockHit(long now) {
		if (clock.onBlockHit(now)) mining(now);
	}

	// after the journal, so new session is there
	public void onEvent(ShaftEvent event, long now) {
		// before the clock flips, call order matters
		if (event instanceof ShaftEntered) active(now);
		if (clock.onEvent(event, now)) mining(now);
		if (event instanceof ShaftLeft) mark(now);
	}

	public void resume(long sessionId, long at) {
		if (lastActiveAt >= 0 && (sessionId != activeSession || at <= lastActiveAt)) return;
		activeSession = sessionId;
		lastActiveAt = at;
	}

	// over break after now, the hud mark
	public boolean onBreak(long now) {
		BreakEntry current = current(now);
		return current != null && now - current.from() > breakAfter.getAsLong();
	}

	// null = none. any gap thats saved, sums cut it
	public BreakEntry current(long now) {
		if (clock.inShaft() || lastActiveAt < 0 || now - lastActiveAt <= SAVE_MILLIS) return null;
		Journal.Session current = session.apply(now);
		if (current == null || current.id() != activeSession) return null;
		return new BreakEntry(BreakEntry.VERSION, activeSession, lastActiveAt, now);
	}

	private void mining(long now) {
		if (clock.inShaft()) mark(now);
		else active(now);
	}

	private void active(long now) {
		BreakEntry ended = current(now);
		if (ended != null) listener.accept(ended);
		mark(now);
	}

	private void mark(long now) {
		Journal.Session current = session.apply(now);
		if (current == null) return;
		activeSession = current.id();
		lastActiveAt = now;
	}
}
