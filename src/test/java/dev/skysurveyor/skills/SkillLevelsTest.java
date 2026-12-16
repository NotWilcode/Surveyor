package dev.skysurveyor.skills;

import java.util.List;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class SkillLevelsTest {
	// neu-repo leveling.json sum, design 0.32 measured first
	@Test
	void levelSixty() {
		assertEquals(111_672_425L, SkillLevels.total(60));
		assertEquals(60, SkillLevels.of(111_672_425L).level());
		assertEquals(59, SkillLevels.of(111_672_424L).level());
		assertEquals(7_000_000L, SkillLevels.cost(59));
	}

	// skyhannis rule worked out by hand in the design doc
	@Test
	void overflowTotals() {
		assertEquals(7_600_000L, SkillLevels.cost(60));
		assertEquals(8_200_000L, SkillLevels.cost(61));
		assertEquals(13_600_000L, SkillLevels.cost(70), "slope doubles after 70");
		assertEquals(14_800_000L, SkillLevels.cost(71));
		assertEquals(214_672_425L, SkillLevels.total(70));
		assertEquals(404_672_425L, SkillLevels.total(80));
		assertEquals(768_672_425L, SkillLevels.total(90));
		assertEquals(1_480_672_425L, SkillLevels.total(100));
	}

	// nicks skills menu, "Mining LXXXVI", log 2026-11-27_16-57-59
	@Test
	void nicksLevel() {
		assertEquals(new SkillLevels.Level(86, 13_951_515L, 40_000_000L), SkillLevels.of(608_223_940L));
		assertEquals(26_048_485L, SkillLevels.of(608_223_940L).left());
	}

	@Test
	void levelFromTheNeed() {
		assertEquals(0, SkillLevels.levelForNeed(50));
		assertEquals(23, SkillLevels.levelForNeed(600_000));
		assertEquals(59, SkillLevels.levelForNeed(7_000_000));
		assertNull(SkillLevels.levelForNeed(1_001));
	}

	@Test
	void roadToRoundLevels() {
		SkillLevels.Level now = SkillLevels.of(622_721_426L);
		List<XpRoad.Step> road = XpRoad.of(now, 1_000_000.0, 2);
		assertEquals(new XpRoad.Step(90, 768_672_425L - 622_721_426L, Math.round((768_672_425L - 622_721_426L) / 1e6 * 3_600_000)), road.get(0));
		assertEquals(100, road.get(1).level());
		assertNull(XpRoad.of(now, null, 1).getFirst().millis());
		assertEquals(70, XpRoad.of(SkillLevels.of(SkillLevels.total(60)), null, 1).getFirst().level());
	}
}
