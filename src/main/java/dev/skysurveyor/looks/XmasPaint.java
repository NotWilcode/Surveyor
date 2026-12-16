package dev.skysurveyor.looks;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import dev.skysurveyor.settings.LooksSettings.Snow;
import dev.skysurveyor.settings.LooksSettings.Style;

import static dev.skysurveyor.looks.Pix.breath;
import static dev.skysurveyor.looks.Pix.h2;
import static dev.skysurveyor.looks.Pix.mix;
import static dev.skysurveyor.looks.Pix.mul;
import static dev.skysurveyor.looks.Pix.q;
import static dev.skysurveyor.looks.Pix.rgb;

// snowfall + garland, ported from looks-christmas-v2-template.html. t in ms
public final class XmasPaint {
	public record Opts(Style style, int accent, double opacity, Snow snow, long t) {
	}

	private record Pal(double[] w, double[] l, double[] m, double[] s, double[] d) {
	}

	private static final Pal SN = new Pal(rgb(248, 251, 255), rgb(232, 240, 250), rgb(206, 220, 238), rgb(162, 182, 208),
			rgb(124, 146, 176));
	private static final double[] WHITE = rgb(255, 255, 255);
	// mc-ish bulb colours, display choice
	private static final double[][] BULBS = { rgb(255, 72, 72), rgb(255, 196, 48), rgb(72, 226, 96), rgb(84, 148, 255),
			rgb(255, 110, 220) };
	private static final String[] TREE = { "...*...", "...g...", "..gGg..", "..ggg..", ".gGggg.", ".ggggG.", "gGggggg", ".ggGgg.",
			"ggggGgg", "...t...", "...t..." };
	private static final String[] BOW = { "aa...aa", "aAa.aAa", ".aaKaa.", "..a.a..", ".a...a." };
	private static final String[] HOLLY = { "gg...gg", "gGg.gGg", ".ggrgg.", "..rRr..", "...r..." };
	private static final String[] GIFT = { ".y..y.", "..yy..", "ccyycc", "CcyycC", "yyyyyy", "ccyycc", "CcyycC" };
	// rounded corners, 1 px
	private static final int[] TAB = { 1 };
	// links: gap + overlap, display choice
	private static final int LINK_GAP = 10;
	private static final int LINK_OVERLAP = 6;
	// snowman + tree height above the box, display choice
	private static final int HEADROOM = 16;

	private XmasPaint() {
	}

	// left, top, right, bottom inside the box past the text padding. village wants 10 at the bottom
	public static int[] room(Style style, boolean ground) {
		int bottom = ground ? 10 : 1;
		return style == Style.GARLAND ? new int[] { 1, 3, 1, bottom } : new int[] { 1, 1, 1, bottom };
	}

	// outside the box: top, bottom, left, right
	static int[] margin(Style style) {
		return style == Style.GARLAND ? new int[] { 26, 4, 3, 3 } : new int[] { 26, 6, 3, 3 };
	}

	// hero = biggest hud box, links = a box right under another
	public static void plan(List<El> els) {
		// a box at the screen top has no room for him or the tree
		El hero = biggest(els, HEADROOM);
		if (hero == null) hero = biggest(els, Integer.MIN_VALUE);
		for (El e : els) {
			e.seed = Pix.strHash(e.id);
			e.hero = e == hero;
			e.below = e.above = e.belowScreen = e.aboveScreen = null;
			e.surfY = null;
		}
		for (El a : els) {
			for (El b : els) {
				if (a == b) continue;
				int g = b.y - (a.y + a.h);
				int x0 = Math.max(a.x, b.x);
				int x1 = Math.min(a.x + a.w, b.x + b.w);
				if (g < 0 || g > LINK_GAP || x1 - x0 < LINK_OVERLAP) continue;
				a.belowScreen = new El.Link(g, x0 - a.x, x1 - a.x);
				b.aboveScreen = new El.Link(g, x0 - b.x, x1 - b.x);
				a.below = local(a.belowScreen, a.scale());
				b.above = local(b.aboveScreen, b.scale());
			}
		}
	}

	private static El biggest(List<El> els, int minY) {
		El best = null;
		for (El e : els) {
			if (e.kind != El.Kind.HUD || e.y < minY) continue;
			if (best == null || (long) e.w * e.h > (long) best.w * best.h) best = e;
		}
		return best;
	}

	private static El.Link local(El.Link l, double scale) {
		return scale == 1 ? l
				: new El.Link((int) Math.round(l.gap() / scale), (int) Math.round(l.x0() / scale), (int) Math.round(l.x1() / scale));
	}

	public static Buf paint(El e, Opts o) {
		int[] m = margin(o.style);
		int gapB = e.below == null ? 0 : e.below.gap();
		Buf b = new Buf(e.bw + m[2] + m[3], e.bh + m[0] + Math.max(m[1], gapB), m[2], m[0]);
		if (o.style == Style.GARLAND) garlandStyle(b, e, o);
		else snowfall(b, e, o);
		return b;
	}

	// ---------- styles ----------

	private static void snowfall(Buf b, El e, Opts o) {
		int w = e.bw;
		int h = e.bh;
		slate(b, e, o, rgb(22, 28, 38), rgb(14, 17, 25));
		// frost in the bottom corners
		if (!e.ground) {
			for (int side = 0; side < 2; side++) {
				for (int i = 0; i < 16; i++) {
					int x = side == 1 ? w - 2 - (int) Math.floor(h2(i, 1, e.seed + side) * 7) : 1 + (int) Math.floor(h2(i, 1, e.seed + side) * 7);
					int y = h - 2 - (int) Math.floor(h2(i, 2, e.seed + side) * 6);
					if (h2(i, 3, e.seed) < (7 - Math.min(side == 1 ? w - 1 - x : x, h - 1 - y)) / 7.0) b.put(x, y, rgb(160, 190, 225), 0.22);
				}
			}
		}
		rimLine(b, e, rgb(72, 84, 104), rgb(38, 44, 56));
		headerLine(b, e, rgb(72, 84, 104), 0.6);
		if (e.ground) village(b, e, o.t);
		List<int[]> surf = snowCap(b, e, 1.3);
		List<int[]> tips = icicles(b, e);
		if (e.hero && e.kind == El.Kind.HUD && w - 11 > 8 && !sheltered(e, w - 11)) tree(b, e, w - 11, o.t);
		flakes(b, e, o, 24);
		sparkle(b, surf, o.t, e.seed, 1900);
		if (!tips.isEmpty()) {
			long tt = o.t + e.seed * 400L;
			int n = (int) Math.floorDiv(tt, 3100);
			double f = Math.floorMod(tt, 3100) / 3100.0;
			int[] p = tips.get((int) Math.floor(h2(n, 4, e.seed) * tips.size()));
			double a = f < 0.35 ? Math.sin(f / 0.35 * Math.PI) : 0;
			if (a > 0) b.put(p[0], p[1], WHITE, a);
		}
	}

	private static void garlandStyle(Buf b, El e, Opts o) {
		int w = e.bw;
		int h = e.bh;
		slate(b, e, o, rgb(20, 30, 27), rgb(12, 18, 17));
		rimLine(b, e, rgb(56, 78, 66), rgb(28, 38, 34));
		headerLine(b, e, rgb(56, 78, 66), 0.6);
		if (e.ground) village(b, e, o.t);
		List<int[]> surf = snowCap(b, e, 0.7);
		garland(b, e, o);
		double[] acc = rgb(o.accent);
		if (e.hero && e.kind == El.Kind.HUD) {
			int ax = -1;
			for (int x = 4; x < w - 8; x++) {
				if (Math.floorMod(e.x + x + 40000, 26) == 0) {
					ax = x;
					break;
				}
			}
			if (ax >= 0) stamp(b, BOW, ax - 3, -3, Map.of('a', acc, 'A', mul(acc, 0.62), 'K', mix(acc, WHITE, 0.3)));
			int gx = w - 16;
			if (gx > 8 && !sheltered(e, gx)) {
				int s1 = e.surf(gx + 2);
				int s2 = e.surf(gx + 9);
				stamp(b, GIFT, gx, s1 - GIFT.length + 1, Map.of('c', rgb(52, 140, 70), 'C', rgb(36, 100, 50), 'y', rgb(220, 50, 50)));
				stamp(b, GIFT, gx + 7, s2 - GIFT.length + 2, Map.of('c', rgb(200, 46, 52), 'C', rgb(150, 30, 36), 'y', rgb(250, 206, 70)));
			}
		} else if (e.kind == El.Kind.HUD && !sheltered(e, w - 6)) {
			stamp(b, HOLLY, w - 10, -2, Map.of('g', rgb(46, 120, 58), 'G', rgb(30, 84, 42), 'r', rgb(220, 40, 40), 'R', rgb(255, 120, 120)));
		}
		// garland hangs down the side into the box below
		if (e.below != null) {
			int x0 = e.below.x0() + 1;
			for (int y = h - 1; y < h + e.below.gap() + 1; y++) {
				for (int dx = 0; dx < 3; dx++) {
					double r = h2(dx, e.y + y, 23);
					if (dx != 1 && r < 0.35) continue;
					b.set(x0 + dx, y, r < 0.5 ? rgb(38, 96, 52) : rgb(24, 64, 36), 1);
				}
			}
		}
		flakes(b, e, o, 24);
		sparkle(b, surf, o.t, e.seed, 2300);
	}

	// ---------- parts ----------

	private static int inset(int y, int h) {
		int r = y < TAB.length ? y : y >= h - TAB.length ? h - 1 - y : -1;
		return r < 0 ? 0 : TAB[r];
	}

	private static boolean inside(int x, int y, int w, int h) {
		if (y < 0 || y >= h) return false;
		int i = inset(y, h);
		return x >= i && x < w - i;
	}

	private static boolean onRim(int x, int y, int w, int h) {
		return inside(x, y, w, h) && (!inside(x - 1, y, w, h) || !inside(x + 1, y, w, h) || !inside(x, y - 1, w, h) || !inside(x, y + 1, w, h));
	}

	private static void slate(Buf b, El e, Opts o, double[] top, double[] bot) {
		int w = e.bw;
		int h = e.bh;
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				if (!inside(x, y, w, h)) continue;
				b.set(x, y, mix(top, bot, q(y / (double) Math.max(1, h - 1), 5, e.x + x, e.y + y)), o.opacity);
			}
		}
	}

	private static void rimLine(Buf b, El e, double[] lite, double[] dark) {
		int w = e.bw;
		int h = e.bh;
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				if (onRim(x, y, w, h)) b.set(x, y, y == h - 1 || x == w - 1 ? dark : lite, 1);
			}
		}
	}

	private static void headerLine(Buf b, El e, double[] c, double a) {
		if (e.kind != El.Kind.BOARD || e.header <= 0) return;
		for (int x = 2; x < e.bw - 2; x++) b.put(x, e.header, c, a);
	}

	private static boolean sheltered(El e, int x) {
		return e.above != null && x >= e.above.x0() && x < e.above.x1();
	}

	// drifts on a 19 px screen grid
	private static int capProf(El e, int x, double d) {
		int w = e.bw;
		int n0 = Math.floorDiv(e.x - 40, 19);
		int n1 = Math.floorDiv(e.x + w + 40, 19);
		double h = 1.5;
		for (int n = n0; n <= n1; n++) {
			double mx = n * 19 + h2(n, 1, 4) * 11 - e.x;
			double mw = 7 + h2(n, 2, 4) * 10;
			double mh = (2.4 + h2(n, 3, 4) * 3.4) * d;
			double dd = Math.abs(x - mx) / mw;
			if (dd < 1) h = Math.max(h, mh * (1 - dd * dd) + 1.5);
		}
		double edge = Math.min(1, Math.min(x + 3, w + 2 - x) / 7.0);
		return (int) Math.max(1, Math.round(h * (0.5 + 0.5 * edge)));
	}

	// snow on top. leaves surfY for flakes, presents + the snowman
	private static List<int[]> snowCap(Buf b, El e, double d) {
		int w = e.bw;
		List<int[]> surf = new ArrayList<>();
		e.surfY = new Integer[w];
		for (int x = -2; x < w + 2; x++) {
			boolean side = x < 0 || x >= w;
			int g = e.x + x;
			if (!side && sheltered(e, x)) {
				boolean dust = h2(g, 4, 5) < 0.6;
				boolean up = dust && h2(g, 9, 5) < 0.3;
				if (dust) {
					b.set(x, 0, SN.m, 1);
					if (up) b.set(x, -1, SN.l, 1);
					surf.add(new int[] { x, up ? -1 : 0 });
				}
				e.surfY[x] = up ? -1 : 0;
				continue;
			}
			int hgt = side ? 0 : capProf(e, x, d);
			int hang = side ? (x == -1 || x == w ? 3 + (h2(g, 7, 5) < 0.5 ? 1 : 0) : 2) : (h2(g, 5, 5) < 0.12 ? 2 : h2(g, 6, 5) < 0.35 ? 1 : 0);
			int topY = side ? 1 : -hgt;
			boolean lit = !side && capProf(e, x - 1, d) <= hgt;
			for (int y = topY; y <= hang; y++) {
				int dep = y - topY;
				double[] c = dep == 0 ? (lit ? SN.w : SN.l) : dep == 1 ? SN.l : y == hang ? (side ? SN.d : SN.s) : SN.m;
				b.set(x, y, c, 1);
			}
			if (!side) {
				b.put(x, hang + 1, rgb(40, 60, 100), 0.3);
				surf.add(new int[] { x, topY });
				e.surfY[x] = topY;
			}
		}
		return surf;
	}

	private static void sparkle(Buf b, List<int[]> pts, long t, int seed, int period) {
		if (pts.isEmpty()) return;
		for (int j = 0; j < 2; j++) {
			long tt = t + seed * 613L + (long) j * period / 2;
			int step = (int) Math.floorDiv(tt, period);
			double f = Math.floorMod(tt, period) / (double) period;
			int[] p = pts.get((int) Math.floor(h2(step, 6 + j, seed) * pts.size()));
			double a = Math.sin(f * Math.PI);
			b.put(p[0], p[1], WHITE, a);
			if (a > 0.6) {
				double e = (a - 0.6) * 1.5;
				b.put(p[0] - 1, p[1], WHITE, e);
				b.put(p[0] + 1, p[1], WHITE, e);
				b.put(p[0], p[1] - 1, WHITE, e * 0.7);
			}
		}
	}

	// falls onto the box and lands on the snow
	private static void flakes(Buf b, El e, Opts o, int top) {
		if (o.snow == Snow.OFF) return;
		int w = e.bw;
		int h = e.bh;
		int s = e.seed + 3;
		int n = (int) Math.max(2, Math.round(w * (o.snow == Snow.HEAVY ? 0.22 : 0.12)));
		double sec = o.t / 1000.0;
		for (int j = 0; j < n; j++) {
			double sp = 4 + h2(j, 2, s) * 5;
			double len = top + h + 6;
			double yy = ((sec * sp + h2(j, 3, s) * len) % len) - top;
			int x = (int) Math.round(h2(j, 1, s) * (w + 2) - 1 + 1.6 * Math.sin(sec * (0.5 + h2(j, 5, s)) + j * 1.7));
			int y = (int) Math.round(yy);
			boolean big = h2(j, 4, s) < 0.18;
			int surf = e.surf(Math.clamp(x, 0, w - 1));
			if (y >= surf) continue;
			double a = Math.min(1, (y + top) / 10.0) * 0.9;
			if (a <= 0) continue;
			b.put(x, y, rgb(245, 248, 255), a);
			if (big) {
				double[] c = rgb(230, 238, 250);
				b.put(x + 1, y, c, a * 0.45);
				b.put(x - 1, y, c, a * 0.45);
				b.put(x, y + 1, c, a * 0.45);
				b.put(x, y - 1, c, a * 0.45);
			}
		}
	}

	// under the box, over a stuck box below they freeze down into it
	private static List<int[]> icicles(Buf b, El e) {
		int w = e.bw;
		int h = e.bh;
		List<int[]> tips = new ArrayList<>();
		for (int x = 2; x < w - 2; x++) {
			int g = e.x + x;
			boolean link = e.below != null && x >= e.below.x0() && x < e.below.x1();
			if (h2(g, 11, 5) > (link ? 0.06 : 0.16)) continue;
			int len = link ? e.below.gap() : 1 + (int) Math.floor(h2(g, 12, 5) * 4);
			for (int y = 0; y < len; y++) {
				b.set(x, h + y, y == 0 ? rgb(214, 232, 248) : y == len - 1 ? rgb(170, 200, 232) : rgb(196, 220, 244), 1);
			}
			if (len > 2 && !link) b.set(x + 1, h, rgb(176, 204, 236), 0.9);
			tips.add(new int[] { x, h + len - 1 });
		}
		return tips;
	}

	// little tree w/ lights and a star, stands in the snow
	private static void tree(Buf b, El e, int x0, long t) {
		int y0 = e.surf(x0 + 3) - TREE.length + 2;
		for (int y = 0; y < TREE.length; y++) {
			String r = TREE[y];
			for (int x = 0; x < r.length(); x++) {
				char ch = r.charAt(x);
				if (ch == '.') continue;
				int px = x0 + x;
				int py = y0 + y;
				double[] c = switch (ch) {
					case 'G' -> rgb(26, 72, 40);
					case 't' -> rgb(96, 64, 40);
					default -> rgb(38, 104, 54);
				};
				if (ch == '*') {
					b.set(px, py, mix(rgb(200, 150, 30), rgb(255, 236, 120), 0.6 + 0.4 * breath(t, 0.3, 2400)), 1);
					continue;
				}
				if (ch != 't' && (x + y * 3) % 4 == 1 && y > 1 && y < 9) {
					double[] bc = BULBS[(x + y) % BULBS.length];
					c = mix(mul(bc, 0.45), bc, 0.45 + 0.55 * breath(t, h2(x, y, e.seed), 2600 + h2(y, x, 7) * 1800));
				} else if (ch == 'g' && y > 0 && TREE[y - 1].charAt(x) == '.' && h2(x, y, e.seed + 1) < 0.7) {
					c = SN.l;
				}
				b.set(px, py, c, 1);
			}
		}
		glow(b, x0 + 3, y0, rgb(255, 220, 110), 4, 0.25 * (0.6 + 0.4 * breath(t, 0.3, 2400)));
	}

	private static void glow(Buf b, int x0, int y0, double[] c, int r, double a) {
		for (int y = -r; y <= r; y++) {
			for (int x = -r; x <= r; x++) {
				double d = Math.hypot(x, y);
				if (d > r) continue;
				double v = q((1 - d / r) * a, 4, x0 + x, y0 + y);
				if (v > 0) b.put(x0 + x, y0 + y, c, v);
			}
		}
	}

	// pine garland in swags on a 26 px screen grid, snow on its top needles
	private static void garland(Buf b, El e, Opts o) {
		int w = e.bw;
		for (int x = -2; x < w + 2; x++) {
			int g = e.x + x + 40000;
			double u = Math.floorMod(g, 26) / 26.0;
			int c = (int) Math.round(2.6 * 4 * u * (1 - u)) - 1;
			for (int dy = -2; dy <= 2; dy++) {
				int y = c + dy;
				double r = h2(g, y + 50, 17);
				if (Math.abs(dy) == 2 && r < 0.45) continue;
				double[] col = r < 0.3 ? rgb(24, 64, 36) : r < 0.7 ? rgb(38, 96, 52) : rgb(54, 124, 66);
				if (dy <= -1 && r > 0.82) col = rgb(86, 150, 90);
				if (dy == -2 && h2(g, 3, 18) < 0.55) col = SN.l;
				b.set(x, y, col, 1);
			}
		}
		double[] a = rgb(o.accent);
		for (int x = -2; x < w + 2; x++) {
			if (Math.floorMod(e.x + x + 40000, 26) != 0) continue;
			b.set(x, -1, a, 1);
			b.set(x - 1, -2, a, 1);
			b.set(x + 1, -2, a, 1);
			b.set(x - 1, 0, mul(a, 0.7), 1);
			b.set(x + 1, 0, mul(a, 0.7), 1);
		}
	}

	private static void stamp(Buf b, String[] rows, int x0, int y0, Map<Character, double[]> map) {
		for (int y = 0; y < rows.length; y++) {
			for (int x = 0; x < rows[y].length(); x++) {
				double[] c = map.get(rows[y].charAt(x));
				if (c != null) b.set(x0 + x, y0 + y, c, 1);
			}
		}
	}

	// snowy village along the bottom, lit windows on a 17 px screen grid
	private static void village(Buf b, El e, long t) {
		int w = e.bw;
		int base = e.bh - 2;
		double[] wall = rgb(18, 20, 44);
		double[] roofC = rgb(11, 12, 28);
		for (int x = 1; x < w - 1; x++) {
			int g = e.x + x + 40000;
			int id = Math.floorDiv(g, 17);
			int u = Math.floorMod(g, 17);
			int hw = 9 + (int) Math.floor(h2(id, 1, 63) * 5);
			int hh = 3 + (int) Math.floor(h2(id, 2, 63) * 3);
			int pk = (hw - 1) / 2;
			if (u >= hw) {
				int tc = hw + (17 - hw) / 2;
				int d = Math.abs(u - tc);
				if (h2(id, 9, 63) < 0.7 && d <= 2) {
					int th = new int[] { 7, 5, 3 }[d];
					for (int y = base - th; y <= base; y++) {
						b.set(x, y, y == base - th ? SN.l : (y - base + th) % 3 == 0 && d < 2 ? rgb(40, 96, 56) : rgb(14, 40, 26), 1);
					}
				}
				continue;
			}
			int roof = Math.min(Math.min(u, hw - 1 - u), Math.min(pk, 4));
			int top = base - hh - roof;
			for (int y = top; y <= base; y++) {
				boolean inRoof = y < base - hh + 1;
				b.set(x, y, y == top ? SN.w : y == top + 1 ? SN.s : inRoof ? roofC : wall, 1);
			}
			if (u == hw - 3 && h2(id, 7, 63) < 0.5) {
				for (int y = top - 2; y < top; y++) b.set(x, y, roofC, 1);
				b.set(x, top - 3, SN.l, 1);
			}
			boolean window = u == 2 || u == hw - 3 || hw >= 12 && u == hw / 2;
			if (window) {
				boolean on = h2(id, 3 + u, 63) < 0.7 && !(h2((int) Math.floorDiv(t + id * 900L, 5300), id + u, 64) < 0.08);
				double[] c = on ? mix(rgb(255, 170, 60), rgb(255, 214, 120), breath(t, h2(id, u, 65), 3100)) : rgb(30, 30, 52);
				b.set(x, base - 2, c, 1);
				b.set(x, base - 1, mul(c, 0.85), 1);
				if (hh >= 4) b.set(x, base - 3, c, 1);
				if (on) glow(b, x, base - 2, rgb(255, 190, 90), 3, 0.2);
			}
			if (u == pk && h2(id, 8, 63) < 0.4) {
				b.set(x, base, rgb(90, 60, 36), 1);
				b.set(x, base - 1, rgb(90, 60, 36), 1);
			}
		}
	}
}
