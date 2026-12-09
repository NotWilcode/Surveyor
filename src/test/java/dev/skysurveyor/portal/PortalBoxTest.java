package dev.skysurveyor.portal;

import java.util.List;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.settings.PortalSettings.LineStyle;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PortalBoxTest {
	@Test
	void distanceToTheBox() {
		assertEquals(0, PortalBox.distance(0, 64, 0, 0.5, 65.9, 0.5), 1e-9);
		assertEquals(1, PortalBox.distance(0, 64, 0, 0.5, 67, 0.5), 1e-9);
		assertEquals(5, PortalBox.distance(0, 64, 0, 4, 65, -4), 1e-9);
	}

	@Test
	void dashes() {
		assertArrayEquals(new double[] {0, 10}, PortalBox.dashes(LineStyle.SOLID, 10).getFirst());
		List<double[]> dashed = PortalBox.dashes(LineStyle.DASHED, 3.2);
		assertEquals(2, dashed.size());
		assertArrayEquals(new double[] {1.6, 2.6}, dashed.get(1), 1e-9);
		List<double[]> dotted = PortalBox.dashes(LineStyle.DOTTED, 1);
		assertEquals(2, dotted.size());
		assertEquals(0.12, dotted.getFirst()[1], 1e-9);
	}

	@Test
	void farLinesGetLongerDashesNotMore() {
		List<double[]> far = PortalBox.dashes(LineStyle.DOTTED, 10_000);
		assertTrue(far.size() <= PortalBox.MAX_DASHES + 1);
		assertTrue(far.getLast()[1] <= 10_000);
	}
}
