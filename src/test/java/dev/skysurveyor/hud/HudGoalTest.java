package dev.skysurveyor.hud;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.data.ShaftNames;
import dev.skysurveyor.hud.HudData.SessionTotals;
import dev.skysurveyor.hud.HudData.Totals;
import dev.skysurveyor.hud.HudLayout.Box;
import dev.skysurveyor.hud.HudLayout.Line;
import dev.skysurveyor.hud.HudLayout.ShowAs;
import dev.skysurveyor.progression.Goal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;

class HudGoalTest {
	private static HudData data() {
		return HudFixtures.live(SessionTotals.NONE, Totals.NONE, null, null, null, 0, ShaftNames.defaults());
	}

	private static String text(HudValue value, HudData data) {
		Box box = new Box();
		Line line = new Line(value);
		box.lines.add(line);
		return HudBoxText.line(box, line, data, false).replaceAll("§.", "");
	}

	// mockup progression-v2 hud.png
	@Test
	void goalLines() {
		Goal goal = new Goal("divan_topaz", 0, 0, 1_000_000, false);
		HudData data = data().goal(new Goal.Status(goal, 16_500_000.0, 8_200_000, 19_200_000.0));
		assertEquals("Goal: 9.2M / 16.5M", text(HudValue.GOAL, data));
		assertEquals("Goal left: 7.3M", text(HudValue.GOAL_LEFT, data));
		// 7.3M at 19.2M / h
		assertEquals("Goal time left: 22m", text(HudValue.GOAL_TIME, data));
		Box box = new Box();
		Line both = new Line(HudValue.GOAL);
		both.showAs(ShowAs.BOTH);
		box.lines.add(both);
		HudGraph.Bar bar = assertInstanceOf(HudGraph.Bar.class, HudBoxText.row(box, both, data, false).graph());
		assertEquals(9.2 / 16.5, bar.fill(), 1e-6);
	}

	@Test
	void reachedShowsZero() {
		HudData data = data().goal(new Goal.Status(new Goal("x", 0, 0, 20_000_000, false), 16_500_000.0, 0, null));
		assertEquals("Goal: 20.0M / 16.5M", text(HudValue.GOAL, data));
		assertEquals("Goal left: 0", text(HudValue.GOAL_LEFT, data));
		assertEquals("Goal time left: 0:00", text(HudValue.GOAL_TIME, data));
	}

	// no goal, no price or no rate: - like other values w/o data
	@Test
	void nothingToShow() {
		HudData none = data();
		assertEquals("Goal: -", text(HudValue.GOAL, none));
		assertEquals("Goal left: -", text(HudValue.GOAL_LEFT, none));
		assertEquals("Goal time left: -", text(HudValue.GOAL_TIME, none));
		Box box = new Box();
		Line bar = new Line(HudValue.GOAL);
		bar.showAs(ShowAs.GRAPH);
		box.lines.add(bar);
		assertNull(HudBoxText.row(box, bar, none, false).graph());
		HudData noPrice = data().goal(new Goal.Status(new Goal("x", 0, 0, 0, false), null, 5_000_000, 1.0));
		assertEquals("Goal: -", text(HudValue.GOAL, noPrice));
		HudData noRate = data().goal(new Goal.Status(new Goal("x", 0, 0, 0, false), 16_500_000.0, 5_000_000, null));
		assertEquals("Goal time left: -", text(HudValue.GOAL_TIME, noRate));
	}
}
