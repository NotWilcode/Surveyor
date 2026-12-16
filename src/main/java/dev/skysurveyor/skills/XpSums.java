package dev.skysurveyor.skills;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

// xp.jsonl summed by session + shaft, any thread
// locked: the file loads on the io thread while new lines come in
final class XpSums {
	private final Map<Long, Long> bySession = new HashMap<>();
	private final Map<Long, Long> byShaft = new HashMap<>();
	private long all;

	synchronized void add(List<XpGain> lines) {
		for (XpGain line : lines) {
			all += line.xp();
			if (line.session() != 0) bySession.merge(line.session(), line.xp(), Long::sum);
			if (line.shaft() != 0) byShaft.merge(line.shaft(), line.xp(), Long::sum);
		}
	}

	// null = none saved, sessions b4 0.32 too
	synchronized Long session(long id) {
		return bySession.get(id);
	}

	// key = the shafts enteredAt, null = none
	synchronized Long shaft(long enteredAt) {
		return byShaft.get(enteredAt);
	}

	synchronized long allTime() {
		return all;
	}
}
