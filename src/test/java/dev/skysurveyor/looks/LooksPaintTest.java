package dev.skysurveyor.looks;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.settings.LooksSettings;
import dev.skysurveyor.settings.LooksSettings.Snow;
import dev.skysurveyor.settings.LooksSettings.Style;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LooksPaintTest {
	// nick's session box w/ profit stuck 4 px under it, spawn further down
	private static List<El> boxes() {
		List<El> els = new ArrayList<>();
		els.add(new El("hud:session", El.Kind.HUD, 5, 39, 92, 47, 92, 47, false, 0));
		els.add(new El("hud:profit", El.Kind.HUD, 5, 90, 190, 128, 190, 128, true, 0));
		els.add(new El("hud:spawn", El.Kind.HUD, 5, 240, 60, 44, 60, 44, true, 0));
		return els;
	}

	@Test
	void paintsEveryStyleAndSize() {
		for (Style style : Style.values()) {
			for (Snow snow : Snow.values()) {
				for (int w = 6; w < 320; w += 37) {
					for (int h = 6; h < 200; h += 41) {
						El e = new El("hud:x" + w, El.Kind.HUD, w, h, w, h, w, h, h % 2 == 0, 0);
						XmasPaint.plan(List.of(e));
						Buf b = XmasPaint.paint(e, new XmasPaint.Opts(style, 0xFF5555, 0.85, snow, 123_456_789L));
						assertTrue(b.width() >= w && b.height() >= h);
					}
				}
			}
		}
	}

	@Test
	void linksTheStuckBoxAndPicksTheBiggestAsHero() {
		List<El> els = boxes();
		XmasPaint.plan(els);
		assertTrue(els.get(1).hero);
		assertEquals(4, els.get(0).below.gap());
		assertEquals(4, els.get(1).above.gap());
		// garland drapes + icicles reach into the box below: buffer is at least that tall
		Buf b = XmasPaint.paint(els.get(0), new XmasPaint.Opts(Style.GARLAND, 0xFFAA00, 0.85, Snow.LIGHT, 0));
		assertTrue(b.height() >= 47 + 26 + 4);
	}

	@Test
	void bodyKeepsTheOpacity() {
		El e = new El("hud:a", El.Kind.HUD, 0, 0, 80, 40, 80, 40, false, 0);
		XmasPaint.plan(List.of(e));
		Buf b = XmasPaint.paint(e, new XmasPaint.Opts(Style.SNOWFALL, 0xFF5555, 0.5, Snow.OFF, 0));
		// middle of the box, no snow or rim there
		int a = b.argb(b.left() + 40, b.top() + 25) >>> 24;
		assertEquals(128, a, 1);
	}

	@Test
	void snowmanDrawsForAMinuteWithoutThrowing() {
		Snowman man = new Snowman();
		for (Style style : Style.values()) {
			for (long t = 0; t < 400_000; t += 50) {
				List<El> els = boxes();
				XmasPaint.plan(els);
				for (El e : els) XmasPaint.paint(e, new XmasPaint.Opts(style, 0xFF5555, 0.85, Snow.LIGHT, t));
				int[] count = { 0 };
				man.draw(els, style, 0xFF5555, true, t, (x, y, argb) -> count[0]++);
				assertTrue(count[0] > 40, "snowman drawn at " + t);
			}
		}
	}

	@Test
	void autoIsDecemberOnly() {
		LooksSettings auto = LooksSettings.DEFAULTS;
		assertTrue(auto.on(LocalDate.of(2026, 12, 24)));
		assertTrue(!auto.on(LocalDate.of(2027, 1, 1)));
		assertTrue(auto.withLook(LooksSettings.Look.ON).on(LocalDate.of(2027, 6, 1)));
		assertTrue(!auto.withLook("unregistered").on(LocalDate.of(2027, 6, 1)));
	}
}
