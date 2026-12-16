package dev.skysurveyor.calc;

import java.lang.reflect.Method;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.calc.YourNumbers.Num;
import dev.skysurveyor.calc.YourNumbers.Source;

import static dev.skysurveyor.calc.NumberId.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

// pins what the 5 old switches answered at alpha.52 (refactor slice 3)
class NumberSamplePlaceTest {
	private static final Set<NumberId> FROM_MINED = EnumSet.of(EFFICIENCY, SETUP, BOOST, SPREAD, GEMS_PER_BLOCK, OTHER, FLAWED, FREEZE, BOOST_TICKS,
			PRISTINE_PER_CORPSE, TICKS_4000, TICKS_3500, TICKS_3000, TICKS_2500);
	private static final Set<NumberId> FROM_EVERY = EnumSet.of(EXTRA_CORPSE, LAPIS_SHARE, EXTRA_ROLL, LAPIS_LOOT);
	// perk lvls since 0.30.0-alpha.40
	private static final Set<NumberId> IN_SETTINGS = EnumSet.of(CLOSE_CALL, KEY_CLOSE_CALL, REFINED_MIND, GLOSSY_FORTUNE);
	private static final Set<NumberId> ON_PAGE_WHEN_SET = EnumSet.of(STEP_CLOSE, STEP_MOVES, LAPIS_SHARE);
	private static final Set<NumberId> NEVER_ON_PAGE = EnumSet.of(CLOSE_CALL, KEY_CLOSE_CALL, CAMPFIRE, REFINED_MIND, GLOSSY_FORTUNE);
	private static final Set<NumberId> RANGE_NEWEST = EnumSet.of(SPAWN, NOT_MINING, BACK_MINED, COINS_PER_SPAWN, SPAWN_GEM);
	private static final Set<NumberId> RANGE_ALL = EnumSet.of(SPAWN, NOT_MINING, BACK_MINED, COINS_PER_SPAWN, EFFICIENCY, SETUP, BOOST, OTHER,
			TICKS_4000, TICKS_3500, TICKS_3000, TICKS_2500, BOOST_TICKS, SPREAD, GEMS_PER_BLOCK, FLAWED, FREEZE, CAMPFIRE, SPAWN_GEM,
			PRISTINE_PER_CORPSE);

	// was Learner.fromMinedShafts. campfire = freeze's now, only read on tracked rows, it never is
	private static boolean fromMined(NumberId id) {
		return id.sample() == NumberId.Sample.MINED && id != CAMPFIRE;
	}

	// was Learner.fromEveryShaft
	private static boolean fromEvery(NumberId id) {
		return id.sample() == NumberId.Sample.EVERY_SHAFT;
	}

	// was NumberId.inSettings
	private static boolean inSettings(NumberId id) {
		return id.place() == NumberId.Place.SETTINGS;
	}

	// GuidePanel.onPage, by reflection
	private static boolean onPage(NumberId id, boolean typed) throws Exception {
		Method m = Class.forName("dev.skysurveyor.screen.GuidePanel").getDeclaredMethod("onPage", NumberId.class, YourNumbers.class);
		m.setAccessible(true);
		Map<NumberId, Num> nums = new EnumMap<>(NumberId.class);
		nums.put(id, new Num(1, typed ? Source.SET : Source.TRACKED, null, 0, null));
		return (boolean) m.invoke(null, id, new YourNumbers(nums, null));
	}

	@Test
	void sample() {
		for (NumberId id : NumberId.values()) {
			assertEquals(FROM_MINED.contains(id), fromMined(id), "mined " + id);
			assertEquals(FROM_EVERY.contains(id), fromEvery(id), "every " + id);
		}
	}

	@Test
	void place() throws Exception {
		for (NumberId id : NumberId.values()) {
			assertEquals(IN_SETTINGS.contains(id), inSettings(id), "settings " + id);
			boolean always = !NEVER_ON_PAGE.contains(id) && !ON_PAGE_WHEN_SET.contains(id);
			assertEquals(always, onPage(id, false), "page " + id);
			assertEquals(always || ON_PAGE_WHEN_SET.contains(id), onPage(id, true), "page typed " + id);
		}
	}

	@Test
	void followsRange() {
		for (NumberId id : NumberId.values()) {
			for (int mined : new int[] {0, 1, 5}) {
				Set<NumberId> base = mined > 0 ? RANGE_NEWEST : RANGE_ALL;
				assertEquals(false, Learner.followsRange(id, Source.SET, mined), "set " + id + " " + mined);
				// key loot only when tracked
				assertEquals(base.contains(id) || id == KEY_LOOT, Learner.followsRange(id, Source.TRACKED, mined), "tracked " + id + " " + mined);
				assertEquals(base.contains(id), Learner.followsRange(id, Source.START, mined), "start " + id + " " + mined);
				assertEquals(base.contains(id), Learner.followsRange(id, Source.CALCULATED, mined), "calculated " + id + " " + mined);
			}
		}
	}

	@Test
	void campfireSampleIsFreezes() {
		assertEquals(FREEZE.sample(), CAMPFIRE.sample());
	}
}
