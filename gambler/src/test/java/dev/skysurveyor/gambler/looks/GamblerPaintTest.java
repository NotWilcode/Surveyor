package dev.skysurveyor.gambler.looks;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.looks.Buf;
import dev.skysurveyor.looks.El;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class GamblerPaintTest {
	@Test
	void paintsTheBoxAndReservesGroundDecorationSpace() {
		El element = new El("test", El.Kind.HUD, 0, 0, 80, 40, 80, 40, true, 0);
		Buf painted = GamblerPaint.paint(element, new GamblerPaint.Opts(0xFFFF5555, 0.85, 1000));

		assertEquals(86, painted.width());
		assertEquals(46, painted.height());
		assertNotEquals(0, painted.argb(painted.left() + 40, painted.top() + 20));
		assertEquals(10, GamblerPaint.room(true)[3]);
		assertEquals(1, GamblerPaint.room(false)[3]);
	}
}
