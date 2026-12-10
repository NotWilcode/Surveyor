package dev.skysurveyor.gambler.looks;

import dev.skysurveyor.looks.Buf;
import dev.skysurveyor.looks.El;

// green felt, gold trim and poker-chip accents for every decorated GUI surface
public final class GamblerPaint {
	public record Opts(int accent, double opacity, long t) {
	}

	private static final int HEADER_HEIGHT = 18;
	private static final int[] MARGIN = { 0, 6, 3, 3 };
	private static final int[] BAYER = { 0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5 };
	private static final double[] GOLD = rgb(224, 184, 86);
	private static final double[] PALE_GOLD = rgb(255, 224, 142);
	private static final double[] RED = rgb(172, 40, 48);
	private static final double[] BLACK = rgb(27, 31, 35);
	private static final double[] IVORY = rgb(244, 230, 190);
	private static final String[] DOLLAR = { "..g..", ".ggg.", "g....", ".gg..", "....g", ".ggg.", "..g.." };

	private GamblerPaint() {
	}

	private static double[] rgb(int red, int green, int blue) {
		return new double[] { red, green, blue };
	}

	private static double[] rgb(int color) {
		return rgb(color >> 16 & 255, color >> 8 & 255, color & 255);
	}

	private static double[] mix(double[] a, double[] b, double amount) {
		return new double[] { a[0] + (b[0] - a[0]) * amount, a[1] + (b[1] - a[1]) * amount,
				a[2] + (b[2] - a[2]) * amount };
	}

	private static double q(double value, int levels, int x, int y) {
		double bayer = (BAYER[Math.floorMod(y, 4) * 4 + Math.floorMod(x, 4)] + 0.5) / 16;
		return Math.max(0, Math.floor(value * levels + bayer * 0.999)) / levels;
	}

	private static double breath(double time, double phase, double length) {
		return 0.5 + 0.5 * Math.sin(time / length * Math.PI * 2 + phase * 6.283);
	}

	public static int[] room(boolean ground) {
		return new int[] { 1, HEADER_HEIGHT, 1, ground ? 10 : 1 };
	}

	public static Buf paint(El e, Opts o) {
		Buf b = new Buf(e.boxWidth() + MARGIN[2] + MARGIN[3], e.boxHeight() + MARGIN[0] + MARGIN[1], MARGIN[2], MARGIN[0]);
		felt(b, e, o.opacity());
		rim(b, e);
		shimmer(b, e, o.t());
		fascia(b, e);
		header(b, e);
		charms(b, e, o.accent(), o.t());
		marquee(b, e, o.accent(), o.t());
		borderGlints(b, e, o.t());
		return b;
	}

	private static boolean inside(int x, int y, int w, int h) {
		if (x < 0 || y < 0 || x >= w || y >= h) return false;
		int corner = y == 0 || y == h - 1 ? 1 : 0;
		return x >= corner && x < w - corner;
	}

	private static boolean onRim(int x, int y, int w, int h) {
		return inside(x, y, w, h)
				&& (!inside(x - 1, y, w, h) || !inside(x + 1, y, w, h) || !inside(x, y - 1, w, h) || !inside(x, y + 1, w, h));
	}

	private static void felt(Buf b, El e, double opacity) {
		for (int y = 0; y < e.boxHeight(); y++) {
			for (int x = 0; x < e.boxWidth(); x++) {
				if (!inside(x, y, e.boxWidth(), e.boxHeight())) continue;
				double shade = q(y / (double) Math.max(1, e.boxHeight() - 1), 5, e.x() + x, e.y() + y);
				b.setColor(x, y, mix(rgb(18, 59, 45), rgb(8, 29, 25), shade), opacity);
			}
		}
	}

	private static void rim(Buf b, El e) {
		for (int y = 0; y < e.boxHeight(); y++) {
			for (int x = 0; x < e.boxWidth(); x++) {
				if (onRim(x, y, e.boxWidth(), e.boxHeight()))
					b.setColor(x, y, y == e.boxHeight() - 1 || x == e.boxWidth() - 1 ? GOLD : PALE_GOLD, 1);
				else if (e.boxWidth() > 4 && e.boxHeight() > 4
						&& (x == 2 || x == e.boxWidth() - 3 || y == 2 || y == e.boxHeight() - 3))
					b.putColor(x, y, GOLD, 0.28);
			}
		}
	}

	private static void header(Buf b, El e) {
		if (e.kind() != El.Kind.BOARD || e.header() <= 0) return;
		for (int x = 2; x < e.boxWidth() - 2; x++) {
			b.putColor(x, e.header(), PALE_GOLD, 0.8);
			b.putColor(x, e.header() + 1, GOLD, 0.45);
		}
	}

	private static void fascia(Buf b, El e) {
		for (int x = 2; x < e.boxWidth() - 2; x++) {
			b.setColor(x, HEADER_HEIGHT - 1, GOLD, 1);
			b.putColor(x, HEADER_HEIGHT, PALE_GOLD, 0.35);
		}
	}

	private static void shimmer(Buf b, El e, long t) {
		double center = -8 + Math.floorMod(t, 4800) / 4800.0 * (e.boxWidth() + 16);
		for (int dx = -5; dx <= 5; dx++) {
			double alpha = Math.max(0, 0.16 * (1 - Math.abs(dx) / 6.0));
			if (alpha == 0) continue;
			int x = (int) Math.round(center) + dx;
			for (int y = 3; y < HEADER_HEIGHT - 2; y++) b.putColor(x, y, PALE_GOLD, alpha);
		}
	}

	private static void charms(Buf b, El e, int accent, long t) {
		if (e.boxHeight() <= HEADER_HEIGHT + 2) return;
		int count = e.boxWidth() >= 78 ? 4 : e.boxWidth() >= 60 ? 3 : e.boxWidth() >= 38 ? 2 : e.boxWidth() >= 12 ? 1 : 0;
		int first = Math.floorMod(Math.floorDiv(e.x(), 32), 4);
		for (int i = 0; i < count; i++) {
			int x = count == 4 ? 9 + i * (e.boxWidth() - 18) / 3 : (i + 1) * e.boxWidth() / (count + 1);
			switch (count == 4 ? i : Math.floorMod(first + i, 4)) {
				case 0 -> card(b, x, 8, accent, t);
				case 1 -> dice(b, x, 8, t);
				case 2 -> money(b, x, 8, t);
				case 3 -> chip(b, x, 8, 5, accent, t);
			}
		}
	}

	private static void card(Buf b, int cx, int cy, int accent, long t) {
		fill(b, cx - 6, cy - 5, 8, 11, BLACK);
		fill(b, cx - 5, cy - 6, 9, 12, IVORY);
		outline(b, cx - 5, cy - 6, 9, 12, GOLD);
		b.setColor(cx - 3, cy - 4, GOLD, 1);
		b.setColor(cx - 2, cy - 4, GOLD, 1);
		b.setColor(cx - 3, cy - 3, GOLD, 1);
		b.setColor(cx - 2, cy - 3, GOLD, 1);
		double glow = 0.2 + 0.55 * breath(t, 0, 1800);
		diamond(b, cx, cy, mix(rgb(accent), PALE_GOLD, glow));
	}

	private static void dice(Buf b, int cx, int cy, long t) {
		fill(b, cx - 5, cy - 5, 11, 11, GOLD);
		fill(b, cx - 4, cy - 4, 9, 9, IVORY);
		outline(b, cx - 4, cy - 4, 9, 9, BLACK);
		int face = 1 + (int) (Math.floorMod(t, 4200) / 700);
		switch (face) {
			case 1 -> pip(b, cx, cy);
			case 2 -> {
				pip(b, cx - 2, cy - 2);
				pip(b, cx + 2, cy + 2);
			}
			case 3 -> {
				pip(b, cx - 2, cy - 2);
				pip(b, cx, cy);
				pip(b, cx + 2, cy + 2);
			}
			case 4 -> {
				pip(b, cx - 2, cy - 2);
				pip(b, cx + 2, cy - 2);
				pip(b, cx - 2, cy + 2);
				pip(b, cx + 2, cy + 2);
			}
			case 5 -> {
				pip(b, cx - 2, cy - 2);
				pip(b, cx + 2, cy - 2);
				pip(b, cx, cy);
				pip(b, cx - 2, cy + 2);
				pip(b, cx + 2, cy + 2);
			}
			case 6 -> {
				pip(b, cx - 2, cy - 2);
				pip(b, cx + 2, cy - 2);
				pip(b, cx - 2, cy);
				pip(b, cx + 2, cy);
				pip(b, cx - 2, cy + 2);
				pip(b, cx + 2, cy + 2);
			}
		}
	}

	private static void pip(Buf b, int x, int y) {
		b.setColor(x, y, BLACK, 1);
	}

	private static void money(Buf b, int cx, int cy, long t) {
		fill(b, cx - 8, cy - 5, 17, 11, GOLD);
		fill(b, cx - 7, cy - 4, 15, 9, rgb(30, 104, 67));
		outline(b, cx - 6, cy - 3, 13, 7, rgb(135, 190, 122));
		double shimmer = 0.2 + 0.35 * breath(t, 0.37, 1500);
		double[] dollar = mix(IVORY, PALE_GOLD, shimmer);
		for (int y = -3; y <= 3; y++) {
			for (int x = -2; x <= 2; x++) {
				if (x * x + y * y <= 8) b.setColor(cx + x, cy + y, y == -3 || y == 3 ? PALE_GOLD : GOLD, 1);
			}
		}
		for (int y = 0; y < DOLLAR.length; y++) {
			for (int x = 0; x < DOLLAR[y].length(); x++) {
				if (DOLLAR[y].charAt(x) == 'g') b.setColor(cx + x - 2, cy + y - 3, dollar, 1);
			}
		}
		b.setColor(cx, cy - 4, dollar, 1);
		b.setColor(cx, cy + 4, dollar, 1);
	}

	private static void diamond(Buf b, int cx, int cy, double[] color) {
		for (int y = -2; y <= 2; y++) {
			int half = 2 - Math.abs(y);
			for (int x = -half; x <= half; x++) b.setColor(cx + x, cy + y, color, 1);
		}
	}

	private static void fill(Buf b, int x, int y, int w, int h, double[] color) {
		for (int dy = 0; dy < h; dy++) {
			for (int dx = 0; dx < w; dx++) b.setColor(x + dx, y + dy, color, 1);
		}
	}

	private static void outline(Buf b, int x, int y, int w, int h, double[] color) {
		for (int dx = 0; dx < w; dx++) {
			b.setColor(x + dx, y, color, 1);
			b.setColor(x + dx, y + h - 1, color, 1);
		}
		for (int dy = 1; dy < h - 1; dy++) {
			b.setColor(x, y + dy, color, 1);
			b.setColor(x + w - 1, y + dy, color, 1);
		}
	}

	private static void marquee(Buf b, El e, int accent, long t) {
		int phase = (int) (t / 420);
		double[][] lights = { GOLD, rgb(accent), rgb(55, 190, 120), RED };
		for (int x = 5; x < e.boxWidth() - 5; x++) {
			int step = Math.floorMod(x + phase, 18);
			if (step > 1) continue;
			double[] color = lights[Math.floorMod(Math.floorDiv(x + phase, 18), lights.length)];
			b.setColor(x, HEADER_HEIGHT - 3, color, 1);
		}
	}

	private static void borderGlints(Buf b, El e, long t) {
		if (e.boxWidth() < 12) return;
		int travel = Math.max(1, e.boxWidth() - 8);
		for (int i = 0; i < 3; i++) {
			int x = 4 + Math.floorMod((int) (t / 75) + i * travel / 3, travel);
			double pulse = 0.3 + 0.7 * breath(t, i * 0.31, 1300);
			b.putColor(x, 0, PALE_GOLD, pulse);
			b.putColor(x - 1, 0, GOLD, pulse * 0.35);
			b.putColor(x + 1, 0, GOLD, pulse * 0.35);
		}
	}

	private static void chip(Buf b, int cx, int cy, int r, int accent, long t) {
		double[] center = rgb(accent);
		double rotation = t / 5000.0 * Math.PI * 2;
		for (int y = -r; y <= r; y++) {
			for (int x = -r; x <= r; x++) {
				double d = Math.hypot(x, y);
				if (d > r) continue;
				double[] color;
				if (d >= r - 1) color = GOLD;
				else if (d >= r - 2) {
					int sector = (int) Math.floor((Math.atan2(y, x) + Math.PI + rotation) * 4 / Math.PI);
					color = Math.floorMod(sector, 2) == 0 ? RED : IVORY;
				} else if (d >= r - 3) color = BLACK;
				else if (d <= 1) color = center;
				else color = rgb(37, 83, 64);
				b.putColor(cx + x, cy + y, color, 1);
			}
		}
	}
}
