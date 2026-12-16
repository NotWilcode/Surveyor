package dev.skysurveyor.skills;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.detection.TextPatterns;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class SkillXpTest {
	private static final TextPatterns PATTERNS = TextPatterns.defaults();
	// real bars, logs 2026-12-10_16-12-07 + 19-04-13
	private static final long AT_60 = 111_672_425L;
	private static final String MANA = "§r§c3,822/3,822     §3+13.3 Mining (509,687,060/0)     §b763/941 §3400     §4121/133     ";
	private static final String FUEL = "§r§c3,475/3,475     §250,174/100k Drill Fuel     §3+2.8 Mining (509,687,105/0)";
	private static final String LAST = "§r§63,850/3,475     §242,433/100k Drill Fuel     §3+181.5 Mining (511,049,001/0)";
	private static final String NO_XP = "§r§63,850/3,475     §a841     §b833/833 §3400     §4121/121     ";
	// real combat % bar, log 2026-11-21_16-46-12
	private static final String COMBAT = "§r§64,167/3,792     §3+527.4 Combat (88.49%)     §b743/919 §3400     §4120/132     ";

	@Test
	void maxedBarsGiveTheTotal() {
		assertEquals(new SkillXp.Reading(13.3, AT_60 + 509_687_060L, null, null, null), SkillXp.parse(PATTERNS, MANA));
		assertEquals(new SkillXp.Reading(2.8, AT_60 + 509_687_105L, null, null, null), SkillXp.parse(PATTERNS, FUEL));
		assertEquals(AT_60 + 511_049_001L, SkillXp.parse(PATTERNS, LAST).total());
		assertNull(SkillXp.parse(PATTERNS, NO_XP));
		assertNull(SkillXp.parse(PATTERNS, COMBAT), "other skills not tracked");
	}

	// log 2026-11-27_16-57-59: the bar, then the skills menu w/ 608,223,940.4
	@Test
	void maxedBarStartsAtSixty() {
		SkillXp xp = new SkillXp(PATTERNS);
		xp.onActionBar("§3+158.8 Mining (496,551,515/0)");
		assertEquals(608_223_940L, xp.total());
		assertEquals(86, xp.level().level());
	}

	// made up bars, the last one under 60 and the first maxed one
	@Test
	void sixtyKeepsCounting() {
		SkillXp xp = new SkillXp(PATTERNS);
		xp.onActionBar("§3+100 Mining (6,999,900/7,000,000)");
		SkillXp.Gain gain = xp.onActionBar("§3+150 Mining (50/0)");
		assertEquals(150, gain.xp());
		assertEquals(60, gain.levelUp());
	}

	// made up: not maxed + % mining bars arent in any log yet
	@Test
	void unseenFormats() {
		SkillXp.Reading done = SkillXp.parse(PATTERNS, "§3+181.5 Mining (1,234,567/3,100,000)");
		assertEquals(1_234_567L, done.done());
		assertEquals(3_100_000L, done.need());
		assertNull(done.total());
		assertEquals(3_100_000L, SkillXp.parse(PATTERNS, "§3+181.5 Mining (12,345/3.1M)").need(), "made up short need");
		assertEquals(50_000L, SkillXp.parse(PATTERNS, "§3+5 Mining (12,345/50k)").need(), "made up short need");
		assertEquals(42.5, SkillXp.parse(PATTERNS, "§3+181.5 Mining (42.5%)").percent());
	}

	@Test
	void gainedIsTheTotalGoingUp() {
		SkillXp xp = new SkillXp(PATTERNS);
		assertEquals(0, xp.onActionBar(MANA).xp(), "1st bar only sets the start");
		assertEquals(45, xp.onActionBar(FUEL).xp());
		assertEquals(0, xp.onActionBar(FUEL).xp(), "same bar again");
		assertEquals(0, xp.onActionBar(NO_XP).xp());
		assertEquals(AT_60 + 509_687_105L, xp.total());
		assertEquals(86, xp.level().level());
	}

	// 3 bars in a row from log 2026-12-10_19-04-13, +181.5 each
	@Test
	void realRunSumsToTheTotals() {
		SkillXp xp = new SkillXp(PATTERNS);
		long sum = 0;
		for (long total : new long[] {511_027_013L, 511_027_195L, 511_027_376L}) {
			sum += xp.onActionBar("§r§63,850/3,475     §242,586/100k Drill Fuel     §3+181.5 Mining (" + String.format("%,d", total) + "/0)").xp();
		}
		assertEquals(363, sum);
	}

	@Test
	void dropsAndHugeJumpsStartOver() {
		SkillXp xp = new SkillXp(PATTERNS);
		xp.onReading(new SkillXp.Reading(1, 500_000_000L, null, null, null));
		assertEquals(0, xp.onReading(new SkillXp.Reading(1, 400_000_000L, null, null, null)).xp(), "other profile");
		assertEquals(0, xp.onReading(new SkillXp.Reading(1, 400_000_000L + SkillXp.MAX_JUMP + 1, null, null, null)).xp());
		assertEquals(100, xp.onReading(new SkillXp.Reading(1, 400_000_000L + SkillXp.MAX_JUMP + 101, null, null, null)).xp());
	}

	// a profile switch is a world change too. 727 = the most over a warp in the logs
	@Test
	void otherProfileAfterAWarp() {
		SkillXp xp = new SkillXp(PATTERNS);
		xp.onReading(new SkillXp.Reading(1, 511_000_000L, null, null, null));
		xp.reset();
		assertEquals(727, xp.onReading(new SkillXp.Reading(181.5, 511_000_727L, null, null, null)).xp(), "same profile");
		xp.reset();
		SkillXp.Gain other = xp.onReading(new SkillXp.Reading(1, 514_000_000L, null, null, null));
		assertEquals(0, other.xp());
		assertNull(other.levelUp());
		assertEquals(20_000, xp.onReading(new SkillXp.Reading(1, 514_020_000L, null, null, null)).xp(), "only the 1st bar");
	}

	@Test
	void levelUpOnlyWhenSeenLive() {
		SkillXp xp = new SkillXp(PATTERNS);
		long at84 = SkillLevels.total(84);
		xp.onReading(new SkillXp.Reading(1, at84 - 100, null, null, null));
		SkillXp.Gain gain = xp.onReading(new SkillXp.Reading(1, at84 + 50, null, null, null));
		assertEquals(150, gain.xp());
		assertEquals(84, gain.levelUp());
		assertNull(xp.onReading(new SkillXp.Reading(1, at84 + 60, null, null, null)).levelUp());
		SkillXp fresh = new SkillXp(PATTERNS);
		assertNull(fresh.onReading(new SkillXp.Reading(1, at84 + 50, null, null, null)).levelUp(), "1st bar isnt a level up");
	}

	// made up not maxed run, level 24 (need 600,000) to 25 (need 700,000)
	@Test
	void notMaxedWrapsAtALevelUp() {
		SkillXp xp = new SkillXp(PATTERNS);
		xp.onReading(new SkillXp.Reading(1, null, 599_900L, 600_000L, null));
		assertEquals(SkillLevels.total(23) + 599_900L, xp.total(), "need 600k = level 23 to 24");
		SkillXp.Gain gain = xp.onReading(new SkillXp.Reading(1, null, 50L, 700_000L, null));
		assertEquals(150, gain.xp());
		assertEquals(24, gain.levelUp(), "under 60 the caller skips the title");
	}

	// made up need no level has, level unknown, done wraps by the old need
	@Test
	void notMaxedWithoutALevel() {
		SkillXp xp = new SkillXp(PATTERNS);
		xp.onReading(new SkillXp.Reading(1, null, 900L, 1_001L, null));
		assertEquals(50, xp.onReading(new SkillXp.Reading(1, null, 950L, 1_001L, null)).xp());
		assertEquals(61, xp.onReading(new SkillXp.Reading(1, null, 10L, 1_003L, null)).xp());
		assertNull(xp.total());
		assertNull(xp.level());
	}

	@Test
	void percentGivesNothing() {
		SkillXp xp = new SkillXp(PATTERNS);
		xp.onReading(new SkillXp.Reading(1, null, null, null, 42.0));
		assertEquals(0, xp.onReading(new SkillXp.Reading(1, null, null, null, 43.0)).xp());
		assertNull(xp.level());
	}

	@Test
	void miningXpSavesShaftsAndOutside() {
		List<XpGain> saved = new ArrayList<>();
		List<Integer> levels = new ArrayList<>();
		MiningXp xp = new MiningXp(PATTERNS, saved::add, levels::add);
		long session = 1_000L;
		long shaft = 5_000L;
		xp.onActionBar(bar(511_000_000L), 10_000, session, shaft);
		xp.onActionBar(bar(511_000_500L), 11_000, session, shaft);
		assertEquals(500L, xp.shaft(shaft), "live shaft");
		assertEquals(500L, xp.session(session));
		xp.onShaftSaved(shaft, session, 12_000);
		assertEquals(List.of(new XpGain(12_000, session, shaft, 500)), saved);
		xp.onActionBar(bar(511_000_700L), 20_000, session, null);
		assertEquals(700L, xp.session(session), "outside, not saved yet");
		xp.onTick(20_000 + MiningXp.FLUSH_MILLIS - 1);
		assertEquals(1, saved.size());
		xp.onTick(20_000 + MiningXp.FLUSH_MILLIS);
		assertEquals(new XpGain(20_000 + MiningXp.FLUSH_MILLIS, session, 0, 200), saved.get(1));
		assertEquals(700L, xp.session(session));
		assertEquals(700L, xp.allTime());
		assertNull(xp.session(2_000L));
		assertEquals(List.of(), levels);
	}

	@Test
	void unsavedShaftStillCounts() {
		List<XpGain> saved = new ArrayList<>();
		MiningXp xp = new MiningXp(PATTERNS, saved::add, level -> {
		});
		xp.onActionBar(bar(511_000_000L), 10_000, 1L, 5L);
		xp.onActionBar(bar(511_000_300L), 11_000, 1L, 5L);
		xp.onShaftSaved(6L, 1L, 12_000);
		assertEquals(List.of(), saved, "other shaft");
		xp.onWorldChange(13_000);
		assertEquals(List.of(new XpGain(13_000, 1L, 0, 300)), saved);
		assertNull(xp.shaft(5L));
		assertEquals(300L, xp.session(1L));
	}

	@Test
	void loadedLinesGoInFront() {
		MiningXp xp = new MiningXp(PATTERNS, line -> {
		}, level -> {
		});
		xp.onActionBar(bar(511_000_000L), 10_000, 1L, null);
		xp.onActionBar(bar(511_000_010L), 10_500, 1L, null);
		xp.onWorldChange(11_000);
		xp.loaded(List.of(new XpGain(1, 1L, 9L, 90), new XpGain(2, 0L, 0, 5)));
		assertEquals(100L, xp.session(1L));
		assertEquals(90L, xp.shaft(9L));
		assertEquals(105L, xp.allTime());
	}

	@Test
	void levelUpPastSixtyOnly() {
		List<Integer> levels = new ArrayList<>();
		MiningXp xp = new MiningXp(PATTERNS, line -> {
		}, levels::add);
		long at84 = SkillLevels.total(84);
		xp.onActionBar(bar(at84 - 10), 1, 1L, null);
		xp.onActionBar(bar(at84 + 10), 2, 1L, null);
		assertEquals(List.of(84), levels);
	}

	// total = level 1 to 60 included
	private static String bar(long total) {
		return "§r§63,850/3,475     §3+181.5 Mining (" + String.format("%,d", total - AT_60) + "/0)";
	}
}
