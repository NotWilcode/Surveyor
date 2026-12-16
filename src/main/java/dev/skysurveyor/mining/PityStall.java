package dev.skysurveyor.mining;

import dev.skysurveyor.detection.TabListParser;

// game bug: pity sometimes stops going up in the tunnels, lobby swap fixes it (nick 12-06)
public final class PityStall {
	// recordings to 12-06: at most 29 hits of any block between 2 changes, median 7
	static final int BLOCKS = 30;
	static final long MILLIS = 15_000;
	// portal open 30 s (research/01), ur pity sits at 0 meanwhile. + margin
	static final long PORTAL_MILLIS = 45_000;

	// -1 = no widget or at max
	private long pity = -1;
	private long changedAt;
	private int blocks;
	private long portalAt = Long.MIN_VALUE;
	private boolean alerted;

	public void onPity(long now, TabListParser.Pity value) {
		long next = value == null || value.now() >= value.max() ? -1 : value.now();
		if (next == pity) return;
		pity = next;
		changedAt = now;
		blocks = 0;
		alerted = false;
	}

	// mines only, not in a shaft
	public void onBreak(long now, String block) {
		if (pity < 0 || portalOpen(now) || !givesPity(block)) return;
		blocks++;
	}

	public void onPortal(long now) {
		portalAt = now;
		blocks = 0;
	}

	public void onWorldChange() {
		pity = -1;
		blocks = 0;
		alerted = false;
		portalAt = Long.MIN_VALUE;
	}

	// true once per stall
	public boolean alert(long now) {
		if (alerted || pity < 0 || portalOpen(now) || blocks < BLOCKS || now - changedAt < MILLIS) return false;
		alerted = true;
		return true;
	}

	private boolean portalOpen(long now) {
		return portalAt != Long.MIN_VALUE && now - portalAt < PORTAL_MILLIS;
	}

	// gems (block + pane) and glacite. umber, tungsten, titanium, mithril left out, ids not checked
	static boolean givesPity(String block) {
		return block != null && (block.endsWith("_stained_glass") || block.endsWith("_stained_glass_pane") || block.equals("packed_ice"));
	}
}
