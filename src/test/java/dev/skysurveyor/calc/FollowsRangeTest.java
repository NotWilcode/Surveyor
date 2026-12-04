package dev.skysurveyor.calc;

import java.util.EnumSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.calc.YourNumbers.Source;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FollowsRangeTest {
	private static Set<NumberId> marked(int minedShafts) {
		Set<NumberId> out = EnumSet.noneOf(NumberId.class);
		for (NumberId id : NumberId.values()) if (Learner.followsRange(id, Source.TRACKED, minedShafts)) out.add(id);
		return out;
	}

	@Test
	void newestMinedShaftsLeaveSpawnNumbers() {
		// default setting, newest 5 mined
		assertEquals(EnumSet.of(NumberId.SPAWN, NumberId.NOT_MINING, NumberId.BACK_MINED, NumberId.COINS_PER_SPAWN, NumberId.SPAWN_GEM,
				NumberId.KEY_LOOT), marked(5));
	}

	@Test
	void rangeSettingAddsMiningNumbers() {
		Set<NumberId> marked = marked(0);
		assertTrue(marked.containsAll(Set.of(NumberId.EFFICIENCY, NumberId.TICKS_4000, NumberId.FREEZE, NumberId.CAMPFIRE, NumberId.FLAWED)));
		for (NumberId id : Set.of(NumberId.EXTRA_CORPSE, NumberId.LAPIS_SHARE, NumberId.EXTRA_ROLL, NumberId.LAPIS_LOOT, NumberId.CLOSE_CALL)) {
			assertFalse(marked.contains(id), id.name());
		}
	}

	@Test
	void typedAndWikiFollowNothing() {
		assertFalse(Learner.followsRange(NumberId.SPAWN, Source.SET, 5));
		assertFalse(Learner.followsRange(NumberId.KEY_LOOT, Source.CALCULATED, 5));
		assertTrue(Learner.followsRange(NumberId.SPAWN, Source.START, 5));
	}
}
