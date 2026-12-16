package dev.skysurveyor.looks;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import dev.skysurveyor.settings.LooksSettings.Style;

import static dev.skysurveyor.looks.Pix.ease;
import static dev.skysurveyor.looks.Pix.h2;
import static dev.skysurveyor.looks.Pix.lerp;
import static dev.skysurveyor.looks.Pix.mul;
import static dev.skysurveyor.looks.Pix.rgb;

// the snowman on the hud boxes: hop, jump to a near box, wave, throw a snowball. screen gui px
public final class Snowman {
	public interface Dots {
		void dot(int x, int y, int argb);
	}

	private static final String[] SPRITE = { ".prr.....", "..rrrr...", "..wwwww..", "..WWkWkS.", "..WWWWnn.", "..aaaaaA.", "..WaWkWS.",
			".WWaWWWWS", ".WWWWkWWS", ".WWWWWWWS", "..SWWWWS." };
	// one moment per period, display choice (design: 26 s)
	static final int PERIOD = 26000;
	// moments replayed to find where he stands now
	private static final int REPLAY = 8;
	private static final int[] JUMP_HEIGHTS = { 14, 22, 30, 40, 52 };
	private static final double[] ARM = rgb(104, 72, 44);
	private static final double[] SNOWBALL = rgb(250, 252, 255);

	private record Where(El e, int x, int face) {
	}

	private enum Type {
		HOP, JUMP, WAVE, THROW
	}

	private record Event(Type type, int hg, El tg, int tx, El toE, int toX) {
	}

	private record Pose(boolean squash, boolean up) {
	}

	// where he stood after the last finished moment, by box id. client thread
	private String standId;
	private int standX;
	private int standFace = -1;
	private long doneUpTo = -1;

	// els planned + painted (surfY set). moves off = stands still on the biggest box
	public void draw(List<El> els, Style style, int accent, boolean moves, long t, Dots dots) {
		List<El> huds = els.stream().filter(e -> e.kind == El.Kind.HUD).toList();
		El hero = huds.stream().filter(e -> e.hero).findFirst().orElse(null);
		if (hero == null) return;
		El start = spot(hero, style) != null ? hero : huds.stream().filter(e -> spot(e, style) != null).findFirst().orElse(null);
		if (start == null) return;
		int[] sp0 = spot(start, style);
		Where home = new Where(start, (int) Math.round(lerp(sp0[0], sp0[1], 0.65)), -1);
		double[] a = rgb(accent);
		if (!moves) {
			doneUpTo = -1;
			drawChar(dots, a, t, start.x + home.x, footY(start, home.x), -1, new Pose(false, false));
			return;
		}
		long n = Math.floorDiv(t, PERIOD);
		Where state = stand(huds, style);
		// first frame, box gone or a long pause: back home
		if (state == null || doneUpTo < 0 || n - doneUpTo > REPLAY || n < doneUpTo) {
			state = home;
			doneUpTo = n;
		}
		for (long c = doneUpTo; c < n; c++) {
			Event ev = eventOf(huds, style, (int) c, state);
			int face = state.face;
			if (ev.type == Type.THROW) {
				face = ev.tg.x + ev.tx >= state.e.x + state.x ? 1 : -1;
			} else if (ev.type != Type.WAVE) {
				int fx = ev.toE.x + ev.toX;
				int ox = state.e.x + state.x;
				if (fx != ox) face = fx > ox ? 1 : -1;
			}
			state = new Where(ev.toE, ev.toX, face);
		}
		doneUpTo = n;
		standId = state.e.id;
		standX = state.x;
		standFace = state.face;
		Event ev = eventOf(huds, style, (int) n, state);
		long f = t - n * PERIOD;
		int x0 = state.e.x + state.x;
		int y0 = footY(state.e, state.x);
		int x1 = ev.toE.x + ev.toX;
		int y1 = footY(ev.toE, ev.toX);
		int face = state.face;
		double px = x0;
		double py = y0;
		boolean squash = false;
		boolean up = false;
		switch (ev.type) {
			case HOP -> {
				double s = f / 1800.0;
				if (x1 != x0 && s < 1) face = x1 > x0 ? 1 : -1;
				if (s < 1) {
					px = lerp(x0, x1, ease(s));
					py = lerp(y0, y1, ease(s)) - Math.abs(Math.sin(s * Math.PI * 3)) * 3;
				} else {
					px = x1;
					py = y1;
				}
			}
			case JUMP -> {
				double s = f / 2400.0;
				face = x1 >= x0 ? 1 : -1;
				if (s < 0.14) {
					squash = s > 0.05;
				} else if (s < 0.6) {
					double p = (s - 0.14) / 0.46;
					px = lerp(x0, x1, p);
					py = lerp(y0, y1, p) - ev.hg * 4 * p * (1 - p);
					up = true;
				} else {
					px = x1;
					py = y1;
					if (s < 0.7) squash = true;
					if (s < 0.95) puff(dots, x1, y1, (s - 0.6) / 0.35);
				}
			}
			case WAVE -> {
				double s = f / 2200.0;
				if (s < 1) up = (f / 260) % 2 == 1;
			}
			case THROW -> {
				double s = f / 2800.0;
				int tx = ev.tg.x + ev.tx;
				int ty = footY(ev.tg, ev.tx);
				face = tx >= x0 ? 1 : -1;
				if (s < 0.2) squash = s > 0.06;
				else if (s < 0.34) up = true;
				if (s >= 0.28 && s < 0.7) {
					double p = (s - 0.28) / 0.42;
					double hx = x0 + face * 6;
					double hy = y0 - 9;
					double hg = 14 + Math.abs(tx - hx) * 0.12;
					int bx = (int) Math.round(lerp(hx, tx, p));
					int by = (int) Math.round(lerp(hy, ty - 1, p) - hg * 4 * p * (1 - p));
					dots.dot(bx, by, Pix.argb(SNOWBALL, 1));
					dots.dot(bx + 1, by, Pix.argb(rgb(214, 226, 240), 1));
					dots.dot(bx, by + 1, Pix.argb(rgb(214, 226, 240), 1));
					dots.dot(bx + 1, by + 1, Pix.argb(rgb(180, 196, 218), 1));
				}
				if (s >= 0.7 && s < 0.98) puff(dots, tx, ty, (s - 0.7) / 0.28);
			}
		}
		drawChar(dots, a, t, px, py, face, new Pose(squash, up));
	}

	// null = box gone or no room there now
	private Where stand(List<El> huds, Style style) {
		if (standId == null) return null;
		for (El e : huds) {
			if (!e.id.equals(standId)) continue;
			int[] sp = spot(e, style);
			// box shrank, stay on it
			return sp == null ? null : new Where(e, Math.clamp(standX, sp[0], sp[1]), standFace);
		}
		return null;
	}

	// where he may stand on a box, x from its left. null = no room
	static int[] spot(El e, Style style) {
		int lo = e.aboveScreen != null ? e.aboveScreen.x1() + 6 : 7;
		int hi = e.w - 9;
		// clear of the tree or the presents
		if (e.hero && e.kind == El.Kind.HUD) hi = e.w - (style == Style.GARLAND ? 20 : 15);
		return hi - lo >= 6 ? new int[] { lo, hi } : null;
	}

	private static int footY(El e, int x) {
		double s = e.scale();
		int xi = Math.clamp((int) Math.round(x / s), 0, Math.max(0, e.bw - 1));
		return e.y + (int) Math.round(e.surf(xi) * s);
	}

	private static int gap(El a, El b) {
		int dx = Math.max(0, Math.max(a.x, b.x) - Math.min(a.x + a.w, b.x + b.w));
		int dy = Math.max(0, Math.max(a.y, b.y) - Math.min(a.y + a.h, b.y + b.h));
		return Math.max(dx, dy);
	}

	// a jump only when its arc clears every box
	private static boolean clear(List<El> els, double x0, double y0, double x1, double y1, double hg, El from, El to) {
		for (int i = 1; i < 24; i++) {
			double p = i / 24.0;
			double x = lerp(x0, x1, p);
			double y = lerp(y0, y1, p) - hg * 4 * p * (1 - p);
			for (El b : els) {
				if (b == from && p < 0.2 || b == to && p > 0.8) continue;
				if (x + 4 > b.x && x - 4 < b.x + b.w && y > b.y - 1 && y - 12 < b.y + b.h) return false;
			}
		}
		return true;
	}

	private static Event eventOf(List<El> els, Style style, int c, Where s) {
		double r = h2(c, 1, 33);
		List<El> nb = new ArrayList<>();
		for (El b : els) {
			if (b != s.e && gap(s.e, b) <= 40) nb.add(b);
		}
		List<El> jb = nb.stream().filter(b -> spot(b, style) != null).toList();
		int ox = s.e.x + s.x;
		int oy = footY(s.e, s.x);
		if (!jb.isEmpty() && r < 0.3) {
			El tg = jb.get((int) Math.floor(h2(c, 2, 33) * jb.size()));
			int[] sp = spot(tg, style);
			for (int j = 0; j < 6; j++) {
				int tx = (int) Math.round(lerp(sp[0], sp[1], h2(c, 3 + j, 33)));
				int ax = tg.x + tx;
				int ay = footY(tg, tx);
				for (int hg : JUMP_HEIGHTS) {
					if (clear(els, ox, oy, ax, ay, hg, s.e, tg)) return new Event(Type.JUMP, hg, null, 0, tg, tx);
				}
			}
		}
		if (!nb.isEmpty() && r < 0.58) {
			El tg = nb.get((int) Math.floor(h2(c, 5, 33) * nb.size()));
			int tx = (int) Math.round(lerp(6, tg.w - 7, h2(c, 6, 33)));
			return new Event(Type.THROW, 0, tg, tx, s.e, s.x);
		}
		int[] sp = spot(s.e, style);
		if (r < 0.78 || sp == null) return new Event(Type.WAVE, 0, null, 0, s.e, s.x);
		return new Event(Type.HOP, 0, null, 0, s.e, (int) Math.round(lerp(sp[0], sp[1], h2(c, 4, 33))));
	}

	private static void drawChar(Dots dots, double[] accent, long t, double fx, double fy, int face, Pose pose) {
		List<String> rows = new ArrayList<>(List.of(SPRITE));
		// blink
		if (Math.floorMod(t, 4300) < 150) rows.set(3, rows.get(3).replace('k', 'W'));
		if (pose.squash) rows.remove(8);
		int x0 = (int) Math.round(fx) - 4;
		int y0 = (int) Math.round(fy) - rows.size() + 1;
		boolean fl = face < 0;
		Map<Character, double[]> map = Map.of('p', rgb(255, 255, 255), 'r', rgb(206, 38, 44), 'w', rgb(238, 238, 238), 'W', rgb(250, 252, 255),
				'S', rgb(192, 206, 226), 'k', rgb(30, 30, 36), 'n', rgb(244, 134, 42), 'a', accent, 'A', mul(accent, 0.6));
		int ay = y0 + 6;
		int[][] back = { { 1, 0 }, { 0, -1 }, { -1, -1 }, { -2, -2 } };
		for (int[] p : back) arm(dots, x0, ay, fl, p[0], p[1]);
		for (int y = 0; y < rows.size(); y++) {
			String r = rows.get(y);
			for (int x = 0; x < r.length(); x++) {
				double[] c = map.get(r.charAt(x));
				if (c != null) dots.dot(x0 + (fl ? r.length() - 1 - x : x), y0 + y, Pix.argb(c, 1));
			}
		}
		int[][] front = pose.up ? new int[][] { { 8, -1 }, { 9, -2 }, { 9, -3 }, { 10, -4 } } : new int[][] { { 8, 0 }, { 9, -1 }, { 10, -1 }, { 11, -2 } };
		for (int[] p : front) arm(dots, x0, ay, fl, p[0], p[1]);
	}

	private static void arm(Dots dots, int x0, int ay, boolean fl, int dx, int dy) {
		dots.dot(fl ? x0 + 8 - dx : x0 + dx, ay + dy, Pix.argb(ARM, 1));
	}

	private static void puff(Dots dots, double x, double y, double p) {
		for (int i = 0; i < 7; i++) {
			double dx = (i < 3 ? -1 : i < 6 ? 1 : 0) * (1 + i % 3) * p * 4;
			double dy = -Math.sin(p * Math.PI) * (2 + i % 2 * 2) - (i == 6 ? p * 4 : 0);
			double a = 1 - p;
			if (a <= 0) continue;
			dots.dot((int) Math.round(x + dx), (int) Math.round(y - 1 + dy), Pix.argb(rgb(240, 246, 252), a));
		}
	}
}
