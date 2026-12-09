package dev.skysurveyor.mining;

// plain java. fires once on the way up past the number, again only after Cold was back under it
public final class SwapDrillAlert {
	private boolean above;

	// cold is 0 or negative, the number is the size. null = fire
	public Integer onCold(int cold, int at, boolean on) {
		boolean now = Math.abs(cold) >= at;
		boolean fire = on && now && !above;
		above = now;
		return fire ? Math.abs(cold) : null;
	}

	// new shaft or lobby, cold starts over
	public void reset() {
		above = false;
	}
}
