package dev.skysurveyor.debug;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

import dev.skysurveyor.detection.ShaftEvent;
import dev.skysurveyor.detection.ShaftEvent.ColdChanged;
import dev.skysurveyor.detection.ShaftEvent.FossilEssence;

// the mods own diary, for /sv debug log + reports. any thread. EventFile keeps it on disk
public final class EventLog {
	// display choice, enough for a session's marks + settings
	public static final int SIZE = 500;

	// names saved in events.jsonl, never rename
	public enum Kind {
		EVENT, UNMATCHED, ERROR, START, WORLD, SESSION, SETTING, MARK, SCREEN, PRICES;

		public String key() {
			return name().toLowerCase(Locale.ROOT);
		}

		// null = not one of ours (newer version wrote it)
		public static Kind of(String key) {
			for (Kind kind : values()) {
				if (kind.key().equals(key)) return kind;
			}
			return null;
		}
	}

	public record Line(long at, Kind kind, String text) {
	}

	private final Deque<Line> lines = new ArrayDeque<>();
	private final List<Consumer<Line>> sinks = new CopyOnWriteArrayList<>();
	private int unmatched;
	// lines before this from an earlier game start
	private long startedAt = Long.MIN_VALUE;

	// fossil bars come 2-3 per block, cold every few secs, would push the rest out
	public static boolean keeps(ShaftEvent event) {
		return !(event instanceof FossilEssence || event instanceof ColdChanged);
	}

	public void onAdd(Consumer<Line> sink) {
		sinks.add(sink);
	}

	public void add(long at, Kind kind, String text) {
		Line line = new Line(at, kind, text);
		synchronized (this) {
			keep(line);
			if (kind == Kind.UNMATCHED) unmatched++;
		}
		for (Consumer<Line> sink : sinks) sink.accept(line);
	}

	// from events.jsonl at start, before anything new. not counted as this run
	public synchronized void load(List<Line> earlier, long started) {
		List<Line> now = new ArrayList<>(lines);
		lines.clear();
		for (Line line : earlier) keep(line);
		for (Line line : now) keep(line);
		startedAt = started;
	}

	private void keep(Line line) {
		lines.addLast(line);
		if (lines.size() > SIZE) lines.removeFirst();
	}

	public synchronized List<Line> lines() {
		return new ArrayList<>(lines);
	}

	public synchronized List<Line> lines(Kind kind) {
		return lines.stream().filter(l -> l.kind() == kind).toList();
	}

	// Long.MIN_VALUE = not loaded yet
	public synchronized long startedAt() {
		return startedAt;
	}

	// null = none yet
	public synchronized Line last(Kind kind) {
		var it = lines.descendingIterator();
		while (it.hasNext()) {
			Line line = it.next();
			if (line.kind() == kind) return line;
		}
		return null;
	}

	// since start, not just whats kept
	public synchronized int unmatched() {
		return unmatched;
	}
}
