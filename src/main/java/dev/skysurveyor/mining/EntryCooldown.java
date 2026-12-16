package dev.skysurveyor.mining;

import java.util.function.LongSupplier;

import dev.skysurveyor.detection.TextPatterns;

// after ur own entry the game takes no new one for a while: the click goes through, no warp, portal gone.
// the game never shows it (suggestions-0.32 s1). client thread
public final class EntryCooldown {
	// miningqol's number, no source. unconfirmed, entry_failed lines will tell
	public static final int DEFAULT_SECONDS = 30;
	public static final int MIN_SECONDS = 1;
	public static final int MAX_SECONDS = 60;
	// green Go on the menu after it ends. display choice
	public static final long GO_MILLIS = 1_000;
	// display choice, Queuing comes w/ the entered line (rec 12-02: 13 to 70 ms)
	static final long QUEUE_MILLIS = 3_000;
	// a click this long after the end still logs, maybe the real one is longer
	static final long AFTER_MILLIS = 30_000;
	private static final long NONE = Long.MIN_VALUE;

	public record Cover(String time, boolean go) {
	}

	private final TextPatterns patterns;
	private final LongSupplier length;
	private long enteredAt = NONE;
	private long clickAt = NONE;
	private boolean ended;

	// length in ms, the setting at the time asked
	public EntryCooldown(TextPatterns patterns, LongSupplier length) {
		this.patterns = patterns;
		this.length = length;
	}

	public void onEntered(long at) {
		enteredAt = at;
		clickAt = NONE;
		ended = false;
	}

	// ms left, null = none running
	public Long left(long now) {
		if (enteredAt == NONE) return null;
		long left = enteredAt + length.getAsLong() - now;
		return left > 0 ? left : null;
	}

	// game logs, null = no entry seen
	public Long sinceEntry(long now) {
		return enteredAt == NONE ? null : now - enteredAt;
	}

	public boolean running(long now) {
		return left(now) != null;
	}

	// once per cooldown, only w/ a portal of urs up to enter
	public boolean overAlert(long now, boolean portalUp) {
		if (ended || enteredAt == NONE || running(now)) return false;
		ended = true;
		return portalUp;
	}

	// ur portal spawned: ms left for the Wait title, null = none
	public Long onPortalSpawned(long now) {
		return left(now);
	}

	// menu cover: seconds left, Go for a sec after. null = nothing
	public Cover cover(long now) {
		Long left = left(now);
		if (left != null) return new Cover(seconds(left), false);
		if (enteredAt != NONE && now - (enteredAt + length.getAsLong()) < GO_MILLIS) return new Cover("Go", true);
		return null;
	}

	// whole s up, 0s never shows while it runs
	public static String seconds(long millis) {
		return (Math.max(0, millis) + 999) / 1000 + "s";
	}

	// the one input change allowed (nick 2026-12-13): Enter Mineshaft in Glacite Mineshaft only
	// only ask it for an enterClick
	public boolean block(boolean on, long now) {
		return on && running(now);
	}

	// exact, not from patterns: a players override must never block another click
	public boolean enterClick(String legacyTitle, String legacySlotName) {
		return legacyTitle != null && legacySlotName != null && TextPatterns.clean(legacyTitle).equals("Glacite Mineshaft")
				&& TextPatterns.clean(legacySlotName).equals("Enter Mineshaft");
	}

	public boolean menu(String legacyTitle) {
		return legacyTitle != null && patterns.match("entry.menu", TextPatterns.clean(legacyTitle)) != null;
	}

	public boolean enter(String legacySlotName) {
		return legacySlotName != null && patterns.match("entry.enter", TextPatterns.clean(legacySlotName)) != null;
	}

	// an Enter click that went through. only while it runs or just after, else not worth a line
	public void onEnterClick(long now) {
		if (enteredAt == NONE || clickAt != NONE) return;
		if (now - (enteredAt + length.getAsLong()) <= AFTER_MILLIS) clickAt = now;
	}

	public void onChat(String legacy) {
		if (clickAt != NONE && patterns.match("entry.queuing", TextPatterns.clean(legacy)) != null) clickAt = NONE;
	}

	// ms from the last entry to a click that got no Queuing, once. null = none
	public Long failed(long now) {
		if (clickAt == NONE || now - clickAt < QUEUE_MILLIS) return null;
		long since = clickAt - enteredAt;
		clickAt = NONE;
		return since;
	}
}
