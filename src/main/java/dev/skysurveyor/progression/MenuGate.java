package dev.skysurveyor.progression;

// when MenuCommands may send (hard rules, Nick 2026-12-12). plain java so every check has a test
public final class MenuGate {
	// a double click sends once. display choice
	static final long GAP_MILLIS = 1500;

	public enum No {
		NOT_CONFIRMED,
		NO_READER,
		OFF_SKYBLOCK,
		CONTAINER_OPEN,
		TOO_SOON
	}

	private long last = Long.MIN_VALUE;

	// null = may send now, and counts as sent
	public No check(Menu menu, boolean skyblock, boolean containerOpen, long now) {
		if (!menu.confirmed) return No.NOT_CONFIRMED;
		if (!menu.read) return No.NO_READER;
		if (!skyblock) return No.OFF_SKYBLOCK;
		if (containerOpen) return No.CONTAINER_OPEN;
		if (last != Long.MIN_VALUE && now - last < GAP_MILLIS) return No.TOO_SOON;
		last = now;
		return null;
	}
}
