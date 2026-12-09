package dev.skysurveyor.portal;

import java.util.ArrayList;
import java.util.List;

import dev.skysurveyor.settings.PortalSettings.LineStyle;

// where things go around a portal, all display choices
public final class PortalBox {
	// 1 x 2 at the name stands block (design 7)
	public static final int HEIGHT = 2;
	// over the two stand names, they sit ~2.1 to 2.5 over the stand
	public static final double LABEL_ABOVE = 1.9;
	// dash + gap in blocks
	static final double DASH = 1.0;
	static final double DASH_GAP = 0.6;
	static final double DOT = 0.12;
	static final double DOT_GAP = 0.4;
	// far portal = longer dashes, not more
	static final int MAX_DASHES = 400;

	private PortalBox() {
	}

	// nearest point of the box, 0 inside
	public static double distance(int x, int y, int z, double fromX, double fromY, double fromZ) {
		double dx = Math.max(0, Math.max(x - fromX, fromX - (x + 1)));
		double dy = Math.max(0, Math.max(y - fromY, fromY - (y + HEIGHT)));
		double dz = Math.max(0, Math.max(z - fromZ, fromZ - (z + 1)));
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	// {from, to} along a line this long
	public static List<double[]> dashes(LineStyle style, double length) {
		if (style == LineStyle.SOLID || length <= 0) return List.of(new double[] {0, Math.max(0, length)});
		double on = style == LineStyle.DASHED ? DASH : DOT;
		double off = style == LineStyle.DASHED ? DASH_GAP : DOT_GAP;
		double grow = Math.max(1, length / (on + off) / MAX_DASHES);
		on *= grow;
		off *= grow;
		List<double[]> out = new ArrayList<>();
		for (double at = 0; at < length; at += on + off) out.add(new double[] {at, Math.min(length, at + on)});
		return out;
	}

	// gizmo px, display choice
	public static float lineWidth(int width) {
		return width + 0.5f;
	}
}
