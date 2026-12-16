package dev.skysurveyor.calc;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.calc.Fiesta.State;
import dev.skysurveyor.calc.YourNumbers.Source;
import dev.skysurveyor.calc.YourNumbers.StateNum;
import dev.skysurveyor.detection.Corpse;
import dev.skysurveyor.detection.CorpseLoot;
import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.journal.BreakEntry;
import dev.skysurveyor.journal.EntryBuilder;
import dev.skysurveyor.journal.GemYield;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.journal.JournalStats.SessionSummary;
import dev.skysurveyor.journal.MiningEntry;
import dev.skysurveyor.mining.Efficiency;
import dev.skysurveyor.mining.MiningStats;
import dev.skysurveyor.money.ShaftValue;
import dev.skysurveyor.money.ShaftValue.Line;
import dev.skysurveyor.money.ShaftValue.Part;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

// made up, worked out by hand
class LearnerTest {
	private static final GameData DATA = GameData.defaults();

	private static YourNumbers learn(List<SessionSummary> sessions, Map<String, Double> typed) {
		return Learner.learn(new Learner.Input(sessions, e -> null, e -> 100_000.0, typed, 0, TextPatterns.defaults()), DATA);
	}

	// skips 10 s inside, spawn every 100 s + 20 s
	private static List<JournalEntry> skips(long session, int count, long spawnMillis) {
		List<JournalEntry> out = new ArrayList<>();
		long at = session;
		for (int i = 0; i < count; i++) {
			at += spawnMillis + 20_000;
			out.add(EntryBuilder.entry().sessionId(session).enteredAt(at).durationMillis(10_000).searchMillis(spawnMillis)
					.shaftId(i % 3 == 0 ? "PERI_1" : "JADE_1").corpses(List.of(new Corpse("Lapis", true), new Corpse("Umber", false)))
					.extraCorpses(i % 4 == 0 ? 1 : 0).build());
		}
		return out;
	}

	@Test
	void nothingTrackedGivesTheStartingValues() {
		YourNumbers numbers = learn(List.of(), Map.of());
		assertEquals(Source.START, numbers.num(NumberId.SPAWN).source());
		assertEquals(100, numbers.get(NumberId.SPAWN));
		// speed 10,000: jasper 12, topaz 10.5 -> 11, bp7 9, ruby 7.5 -> 8
		assertEquals(12, numbers.get(NumberId.TICKS_4000));
		assertEquals(11, numbers.get(NumberId.TICKS_3500));
		assertEquals(9, numbers.get(NumberId.TICKS_3000));
		assertEquals(8, numbers.get(NumberId.TICKS_2500));
		assertNull(numbers.spawnGem());
		// 760 s freeze, 1 campfire = 150 cold: 1001.1 s
		assertEquals(Source.CALCULATED, numbers.num(NumberId.CAMPFIRE).source());
		double perCold = ColdModel.exposure(760) / 100;
		assertEquals(ColdModel.secondsUntil(150, perCold) - 760, numbers.get(NumberId.CAMPFIRE), 1e-9);
	}

	// no death needed: nicks 12-02 16:31 sapphire, left at -79 after 637.4 s
	@Test
	void freezeAfterFromAShaftLeftCold() {
		JournalEntry left = EntryBuilder.entry().sessionId(1).enteredAt(1_000_000L).shaftId("SAPP_1").durationMillis(637_394).coldAtExit(-79).build();
		YourNumbers.Num freeze = learn(List.of(new SessionSummary(1, List.of(left))), Map.of()).num(NumberId.FREEZE);
		assertEquals(Source.TRACKED, freeze.source());
		assertEquals(756.2, freeze.value(), 0.1);
		assertEquals(1, freeze.basis());
		assertEquals("shaft", freeze.unit());
		// left at -29 (his 11-27 00:48 peridot): still the starting value
		JournalEntry warm = EntryBuilder.entry().sessionId(1).enteredAt(1_000_000L).shaftId("PERI_1").durationMillis(286_911).coldAtExit(-29).build();
		assertEquals(Source.START, learn(List.of(new SessionSummary(1, List.of(warm))), Map.of()).num(NumberId.FREEZE).source());
	}

	@Test
	void spawnIsTheMedianOfSessionMedians() {
		List<SessionSummary> sessions = List.of(new SessionSummary(2_000_000_000L, skips(2_000_000_000L, 6, 90_000)),
				new SessionSummary(1_000_000_000L, skips(1_000_000_000L, 9, 120_000)),
				// 3 spawns, too few alone
				new SessionSummary(500_000_000L, skips(500_000_000L, 3, 30_000)));
		YourNumbers numbers = learn(sessions, Map.of());
		assertEquals(105, numbers.get(NumberId.SPAWN), 1e-9);
		assertEquals(15, numbers.num(NumberId.SPAWN).basis());
		// cycle = spawn + 20 s, a skip is 10 s of it
		assertEquals(20, numbers.get(NumberId.NOT_MINING), 1e-9);
		// 100k a mining entry, none saved here
		assertEquals(Source.START, numbers.num(NumberId.COINS_PER_SPAWN).source());
	}

	@Test
	void corpseRulesAndSpawnGem() {
		long session = 1_000_000_000L;
		List<JournalEntry> entries = skips(session, 12, 100_000);
		List<MiningEntry> mining = List.of(new MiningEntry(1, session, session + 1, Map.of("Rough Peridot Gemstone", 640_000L), false, Map.of()),
				new MiningEntry(1, session, session + 2, Map.of("Flawed Jade Gemstone", 1_000L), false, Map.of()));
		YourNumbers numbers = learn(List.of(new SessionSummary(session, entries, mining, List.of())), Map.of());
		assertEquals("PERI", numbers.spawnGem(), "100 fine of peridot beats 12.5 of jade");
		assertEquals(4.0 / 12, numbers.get(NumberId.SPAWN_GEM), 1e-9);
		assertEquals(3.0 / 12, numbers.get(NumberId.EXTRA_CORPSE), 1e-9);
		assertEquals(0.5, numbers.get(NumberId.LAPIS_SHARE), 1e-9);
		// 2 mining entries at 100k for 12 spawns
		assertEquals(200_000.0 / 12, numbers.get(NumberId.COINS_PER_SPAWN), 1e-9);
	}

	// mined jasper: 1000 own + 100 spread at 11 ticks, 4 in boost
	private static JournalEntry mined(long at, int looted, double flawedShare) {
		return mined(at, looted, flawedShare, "JASP_1");
	}

	private static JournalEntry mined(long at, int looted, double flawedShare, String shaftId) {
		// 1,100,000 base drops every shaft, a share flawed
		long flawed = Math.round(1_100_000 * flawedShare);
		long rough = 1_100_000 - flawed;
		List<Corpse> corpses = new ArrayList<>();
		for (int i = 0; i < 3; i++) corpses.add(new Corpse("Lapis", i < looted));
		return EntryBuilder.entry().sessionId(1).enteredAt(at).shaftId(shaftId).durationMillis(760_000).corpses(corpses)
				.gems(new GemYield("Jasper", rough, flawed, 0, 0, 0))
				.mining(new MiningStats(700_000, 60_000, 1_000, 100, "magenta_stained_glass", 11.0, 4.0, 140_000, 0, 11.0)).build();
	}

	private static JournalEntry leftEarly(long at, int blocks, int cold, String exit) {
		return EntryBuilder.entry().sessionId(1).enteredAt(at).shaftId("JASP_1").durationMillis(600_000).exit(exit).coldAtExit(cold)
				.gems(new GemYield("Jasper", 900_000, 150_000, 0, 0, 0))
				.mining(new MiningStats(540_000, 60_000, blocks, 100, "magenta_stained_glass", 11.0, 4.0, 108_000, 0, 11.0)).build();
	}

	// report 3NJT, onyx 12-09 19:5x: rough + flawed both compacted, net 0 rough 9 flawed 139 fine read as 82%.
	// pristine procs said 10,539 flawed, the raw mix says 10,552
	@Test
	void roughTheSacksCompactedIsUndone() {
		GemYield gems = new GemYield("Onyx", 0, 9, 139, 2_576, 589);
		assertEquals(0.820, gems.flawedShare(), 1e-3);
		JournalEntry entry = EntryBuilder.entry().shaftId("ONYX_1").gems(gems)
				.sacksAdded(Map.of("Fine Onyx Gemstone", 180L, "Flawed Onyx Gemstone", 11_129L, "Rough Onyx Gemstone", 46_142L))
				.sacksRemoved(Map.of("Flawed Onyx Gemstone", 11_120L, "Rough Onyx Gemstone", 46_160L)).build();
		// (11,129 - 46,160 / 80 + 589) / (46,142 + 2,576 + 11,141)
		assertEquals(11_141.0 / 59_859, entry.flawedShare(), 1e-9);

		// nicks JASP_1 12-06: 16 rough out is no compaction step, old rule stays
		GemYield jasper = new GemYield("Jasper", 220_311, 44_188, 1, 3_256, 653);
		JournalEntry sold = EntryBuilder.entry().shaftId("JASP_1").gems(jasper)
				.sacksAdded(Map.of("Fine Jasper Gemstone", 1L, "Flawed Jasper Gemstone", 44_201L, "Rough Jasper Gemstone", 220_311L))
				.sacksRemoved(Map.of("Fine Jasper Gemstone", 800L, "Flawed Jasper Gemstone", 16L, "Rough Jasper Gemstone", 16L)).build();
		assertEquals(jasper.flawedShare(), sold.flawedShare(), 0);
	}

	// report FXN6, jade 12-06 13:19: sacks +31,047 flawed -31,040 +388 fine. 1,173 own + 136 spread
	@Test
	void fineTheSacksCompactedCountsAsFlawed() {
		GemYield compacted = new GemYield("Jade", 143_680, 7, 388, 2_129, 460);
		GemYield asMined = new GemYield("Jade", 143_680, 31_047, 0, 2_129, 460);
		assertEquals(asMined.flawedShare(), compacted.flawedShare(), 1e-12);
		assertEquals(0.1777, compacted.flawedShare(), 1e-4);

		MiningStats mining = new MiningStats(699_100, 70_967, 1_173, 136, "lime_stained_glass_pane", 9.0, 6.0, 143_555, 6_800, 9.0);
		List<JournalEntry> entries = new ArrayList<>();
		for (int i = 0; i < 3; i++) {
			entries.add(EntryBuilder.entry().sessionId(1).enteredAt(i * 1_000_000L).shaftId("JADE_1").durationMillis(770_067)
					.corpses(List.of()).gems(i == 1 ? asMined : compacted).mining(mining).build());
		}
		YourNumbers numbers = learn(List.of(new SessionSummary(1, entries, List.of(), List.of())), Map.of());
		// was 1,627 w/ the flawed read as 0.3%
		assertEquals(135.4, numbers.get(NumberId.GEMS_PER_BLOCK), 0.1);
		assertEquals(0.1777, numbers.get(NumberId.FLAWED), 1e-4);
	}

	// nicks ONYX_2 12-09: onyx sack full, the msgs said 31,333 flawed, the sacks got 18,095
	@Test
	void aFullSackShaftTeachesNoGems() {
		MiningStats mining = new MiningStats(700_000, 60_000, 990, 195, "black_stained_glass", 11.0, 4.0, 140_000, 0, 11.0);
		JournalEntry full = EntryBuilder.entry().sessionId(1).enteredAt(0).shaftId("ONYX_2").durationMillis(760_000).corpses(List.of())
				.gems(new GemYield("Onyx", 80_623, 18_095, 0, 0, 0)).pristineItems(Map.of("Flawed Onyx Gemstone", 31_333L))
				.sacksAdded(Map.of("Rough Onyx Gemstone", 80_623L, "Flawed Onyx Gemstone", 18_095L)).sacksRemoved(Map.of()).mining(mining).build();
		assertTrue(full.sackFull());
		JournalEntry fine = EntryBuilder.from(full).enteredAt(1_000_000).gems(new GemYield("Onyx", 140_000, 31_500, 0, 0, 0))
				.sacksAdded(Map.of("Rough Onyx Gemstone", 140_000L, "Flawed Onyx Gemstone", 31_500L)).build();
		assertFalse(fine.sackFull());
		assertFalse(EntryBuilder.from(full).pristineItems(null).build().sackFull(), "old saves have no msgs");
		YourNumbers numbers = learn(List.of(new SessionSummary(1, List.of(full, fine))), Map.of());
		assertEquals(171_500.0 / 1_185, numbers.get(NumberId.GEMS_PER_BLOCK), 0.1);
		assertEquals(31_500.0 / 171_500, numbers.get(NumberId.FLAWED), 1e-4);
		// all there is: better than the start number
		assertEquals(98_718.0 / 1_185, learn(List.of(new SessionSummary(1, List.of(full))), Map.of()).get(NumberId.GEMS_PER_BLOCK), 0.1);
	}

	// stats + reports count mined like this too
	@Test
	void minedNeedsItsOwnGemAndAnEfficiencyRecord() {
		JournalEntry jasper = mined(0, 0, 0.15);
		assertTrue(Learner.mined(jasper));
		assertFalse(Learner.mined(EntryBuilder.from(jasper).mining(null).build()), "before mining was tracked");
		assertFalse(Learner.mined(EntryBuilder.from(jasper).shaftId("UMBE_1").gems(null).build()), "metal shaft");
		assertFalse(Learner.mined(EntryBuilder.from(jasper)
				.mining(new MiningStats(200_000, 60_000, 300, 30, "magenta_stained_glass", 11.0, 4.0, 40_000, 0, 11.0)).build()),
				"under 5 min of mining");
		assertFalse(Learner.mined(EntryBuilder.from(jasper)
				.mining(new MiningStats(700_000, 60_000, 1_000, 100, "green_stained_glass", 11.0, 4.0, 140_000, 0, 11.0)).build()),
				"mined another gem");
	}

	@Test
	void minedShaftsGiveThePace() {
		List<JournalEntry> entries = new ArrayList<>();
		// flawed 15% + 1 point per looted corpse
		for (int i = 0; i < 8; i++) entries.add(mined(i * 1_000_000L, i % 4, 0.15 + 0.01 * (i % 4)));
		YourNumbers numbers = learn(List.of(new SessionSummary(1, entries)), Map.of());
		assertEquals(Source.TRACKED, numbers.num(NumberId.TICKS_4000).source());
		assertEquals(11, numbers.get(NumberId.TICKS_4000));
		// speed 4000 x 30 / 11 = 10,909: topaz 9.6 -> 10, bp7 8.25 -> 8, ruby 6.9 -> 7
		assertEquals(Source.CALCULATED, numbers.num(NumberId.TICKS_3500).source());
		assertEquals(10, numbers.get(NumberId.TICKS_3500));
		assertEquals(8, numbers.get(NumberId.TICKS_3000));
		assertEquals(7, numbers.get(NumberId.TICKS_2500));
		assertEquals(4, numbers.get(NumberId.BOOST_TICKS));
		assertEquals(0.2, numbers.get(NumberId.BOOST), 1e-9);
		assertEquals(0.1, numbers.get(NumberId.SPREAD), 1e-9);
		assertEquals(60, numbers.get(NumberId.SETUP), 1e-9);
		assertEquals(0.15, numbers.get(NumberId.FLAWED), 1e-5);
		// rough + 80 x flawed = drops x (1 + 79 x share), so 1,100,000 / 1,100 whatever the share
		assertEquals(1_000, numbers.get(NumberId.GEMS_PER_BLOCK), 1e-6);
	}

	// 2 old shafts w/o a pet, then 6 w/ one. 2 looted each, flawed 15% + perfection x 2
	@Test
	void pristinePerCorpseFromThePet() {
		List<JournalEntry> entries = new ArrayList<>();
		for (int i = 0; i < 2; i++) entries.add(mined(i * 1_000_000L, 2, 0.15 + 0.02));
		double[] perfection = {0.5, 1, 0.9, 1, 0.9, 1};
		for (int i = 0; i < 6; i++) {
			entries.add(EntryBuilder.from(mined((i + 2) * 1_000_000L, 2, 0.15 + 0.02 * perfection[i])).perfection(perfection[i]).build());
		}
		List<SessionSummary> sessions = List.of(new SessionSummary(1, entries));
		YourNumbers all = learn(sessions, Map.of());
		YourNumbers.Num perCorpse = all.num(NumberId.PRISTINE_PER_CORPSE);
		assertEquals(Source.TRACKED, perCorpse.source());
		// avg, not the middle: the 0.5 shaft counts
		assertEquals(5.3 / 6, perCorpse.value(), 1e-9);
		assertEquals(6, perCorpse.basis());
		// each shaft takes off its own
		assertEquals(0.15, all.get(NumberId.FLAWED), 1e-5);
		// newest 5 w/ a pet
		YourNumbers newest = Learner.learn(new Learner.Input(sessions, e -> null, e -> 100_000.0, Map.of(), 0, TextPatterns.defaults(), null, null,
				entries, 5), DATA);
		assertEquals(4.8 / 5, newest.get(NumberId.PRISTINE_PER_CORPSE), 1e-9);
		assertEquals(5, newest.num(NumberId.PRISTINE_PER_CORPSE).basis());
		YourNumbers.Num typed = learn(sessions, Map.of("pristine_per_corpse", 0.5)).num(NumberId.PRISTINE_PER_CORPSE);
		assertEquals(Source.SET, typed.source());
		assertEquals(0.5, typed.value());
		assertEquals(5.3 / 6, typed.tracked(), 1e-9);
	}

	// codex 12-16: 4 old shafts w/o a pet known, then one mined w/o a golem. corpses never added anything
	@Test
	void oldShaftsFollowTheKnownPet() {
		List<JournalEntry> entries = new ArrayList<>();
		for (int i = 0; i < 4; i++) entries.add(mined(i * 1_000_000L, 4, 0.15));
		entries.add(EntryBuilder.from(mined(4_000_000L, 4, 0.15)).perfection(0.0).build());
		YourNumbers numbers = learn(List.of(new SessionSummary(1, entries)), Map.of());
		assertEquals(0, numbers.get(NumberId.PRISTINE_PER_CORPSE), 1e-9);
		assertEquals(0.15, numbers.get(NumberId.FLAWED), 1e-5);
	}

	// no pet widget, 0 typed: the old shafts take off nothing. a known pet goes b4 the typed one
	@Test
	void oldShaftsFollowTheTypedPet() {
		List<JournalEntry> entries = new ArrayList<>(List.of(mined(0, 4, 0.10)));
		YourNumbers numbers = learn(List.of(new SessionSummary(1, entries)), Map.of("pristine_per_corpse", 0.0));
		assertEquals(0.10, numbers.get(NumberId.FLAWED), 1e-5);
		entries.add(EntryBuilder.from(mined(1_000_000L, 4, 0.10)).perfection(0.0).build());
		assertEquals(0.10, learn(List.of(new SessionSummary(1, entries)), Map.of("pristine_per_corpse", 1.0)).get(NumberId.FLAWED), 1e-5);
	}

	@Test
	void basePristineNeverUnderZero() {
		YourNumbers numbers = learn(List.of(new SessionSummary(1, List.of(mined(0, 4, 0.029)))), Map.of());
		assertEquals(0, numbers.get(NumberId.FLAWED), 1e-9);
	}

	// no pet known: a lvl 100 golem the whole shaft, like b4
	@Test
	void pristinePerCorpseStartsAtALvl100Golem() {
		YourNumbers numbers = learn(List.of(new SessionSummary(1, List.of(mined(0, 2, 0.15 + 0.02)))), Map.of());
		assertEquals(Source.START, numbers.num(NumberId.PRISTINE_PER_CORPSE).source());
		assertEquals(1, numbers.get(NumberId.PRISTINE_PER_CORPSE), 1e-9);
		assertEquals(0.15, numbers.get(NumberId.FLAWED), 1e-5);
	}

	// 8 shafts on JASP_1 at 11 ticks
	// same routes, half the blocks: every layout he hasnt mined follows him (your-numbers-design.md 4.2)
	@Test
	void aSlowPlayerScalesEveryRoute() {
		List<JournalEntry> quick = new ArrayList<>();
		List<JournalEntry> slow = new ArrayList<>();
		for (int i = 0; i < 3; i++) {
			quick.add(mined(i * 1_000_000L, 0, 0.15));
			slow.add(EntryBuilder.from(mined(i * 1_000_000L, 0, 0.15))
					.mining(new MiningStats(700_000, 60_000, 500, 50, "magenta_stained_glass", 11.0, 4.0, 140_000, 0, 11.0)).build());
		}
		// 1 peridot shaft at 3/4 of his jasper ones: level = the middle of the 4
		slow.add(EntryBuilder.from(mined(9_000_000L, 0, 0.15, "PERI_1"))
				.mining(new MiningStats(700_000, 60_000, 375, 40, "green_stained_glass", 11.0, 4.0, 140_000, 0, 11.0)).build());
		YourNumbers a = learn(List.of(new SessionSummary(1, quick)), Map.of());
		YourNumbers b = learn(List.of(new SessionSummary(1, slow)), Map.of());
		double route = Layouts.preset(a, DATA.layout("TOPA_1"), DATA);
		assertEquals(route, Layouts.preset(b, DATA.layout("TOPA_1"), DATA), 1e-9, "same ticks + boost = same route");
		assertEquals(a.level().value() / 2, b.level().value(), 1e-9);
		assertEquals(4, b.level().basis());
		assertEquals(a.layouts().get("TOPA_1").efficiency().value() / 2, b.layouts().get("TOPA_1").efficiency().value(), 1e-9);
		// his 1 peridot shaft: 1 of 5 his, 4 of 5 the route for him
		double own = Efficiency.shown(slow.getLast().mining());
		double forHim = b.level().value() * Layouts.preset(b, DATA.layout("PERI_1"), DATA);
		assertEquals((own + 4 * forHim) / 5, b.layouts().get("PERI_1").efficiency().value(), 1e-9);
		assertEquals(forHim, b.scaled(b.layouts().get("PERI_1")), 1e-9);
	}

	@Test
	void efficiencyPerLayout() {
		List<JournalEntry> entries = new ArrayList<>();
		for (int i = 0; i < 8; i++) entries.add(mined(i * 1_000_000L, 0, 0.15));
		double shown = Efficiency.shown(entries.getFirst().mining());
		YourNumbers numbers = learn(List.of(new SessionSummary(1, entries)), Map.of("efficiency_PERI_2", 0.5, "efficiency_CITR_1", 7.0, "efficiency_CRYS_7", 0.4, "efficiency_PERI_C", 0.3));
		assertEquals(24, numbers.layouts().size());
		// enough shafts on it: its own
		YourNumbers.LayoutNum jasper = numbers.layouts().get("JASP_1");
		assertEquals(Source.TRACKED, jasper.efficiency().source());
		assertEquals(shown, jasper.efficiency().value(), 1e-9);
		// its newest 5
		assertEquals(Layouts.LAST_SHAFTS, jasper.efficiency().basis());
		// under 10 jasper shafts: both layouts count the same
		assertEquals(0.5, jasper.weight(), 1e-9);
		assertEquals(8, jasper.seen());
		assertEquals(1.0 / 3, numbers.layouts().get("PERI_1").weight(), 1e-9);
		// never mined: the routes simulated efficiency at his ticks (research/20) x his level (nick 12-03)
		// level = his shafts vs their layouts route, here all on jasper 1
		double level = shown / Layouts.preset(numbers, DATA.layout("JASP_1"), DATA);
		assertEquals(Source.TRACKED, numbers.level().source());
		assertEquals(level, numbers.level().value(), 1e-9);
		assertEquals(8, numbers.level().basis());
		YourNumbers.LayoutNum crystal = numbers.layouts().get("JASP_C");
		assertEquals(Source.CALCULATED, crystal.efficiency().source());
		double crystalPreset = Layouts.preset(numbers, DATA.layout("JASP_C"), DATA);
		assertEquals(level * crystalPreset, crystal.efficiency().value(), 1e-9);
		assertEquals(crystalPreset, crystal.preset(), 1e-9);
		assertEquals(level * crystalPreset, numbers.scaled(crystal), 1e-9);
		assertEquals(level * Layouts.preset(numbers, DATA.layout("PERI_1"), DATA), numbers.layouts().get("PERI_1").efficiency().value(), 1e-9);
		// crystals: typed per bp group, the old key per crystal layout does nothing
		assertEquals(level * crystalPreset, numbers.layouts().get("PERI_C").efficiency().value(), 1e-9);
		assertEquals(Source.SET, numbers.layouts().get("OPAL_C").efficiency().source());
		assertEquals(0.4, numbers.layouts().get("OPAL_C").efficiency().value());
		assertEquals("CRYS_9", DATA.layout("PERI_C").group());
		assertEquals("CRYS_9", DATA.layout("JASP_C").group());
		assertEquals("CRYS_6", DATA.layout("RUBY_C").group());
		assertEquals("PERI_2", DATA.layout("PERI_2").group());
		assertEquals(level * Layouts.preset(numbers, DATA.layout("JADE_1"), DATA), numbers.layouts().get("JADE_1").efficiency().value(), 1e-9);
		// typed for one layout. 700% is no efficiency, skipped
		assertEquals(Source.SET, numbers.layouts().get("PERI_2").efficiency().source());
		assertEquals(0.5, numbers.layouts().get("PERI_2").efficiency().value());
		assertEquals(Source.CALCULATED, numbers.layouts().get("CITR_1").efficiency().source());

		// tracked from the 1st shaft on it (nick 11-26), 1 of 5 mixed w/ the route's (nick 12-03)
		YourNumbers one = learn(List.of(new SessionSummary(1, entries.subList(0, 1))), Map.of());
		assertEquals(Source.TRACKED, one.layouts().get("JASP_1").efficiency().source());
		// his only shaft is the level too, so the route for him = that shaft
		double jasperPreset = Layouts.preset(one, DATA.layout("JASP_1"), DATA);
		assertEquals(shown / jasperPreset, one.level().value(), 1e-9);
		assertEquals(shown, one.layouts().get("JASP_1").efficiency().value(), 1e-9);
		assertEquals(shown / jasperPreset * Layouts.preset(one, DATA.layout("TOPA_1"), DATA), one.layouts().get("TOPA_1").efficiency().value(), 1e-9);
		assertEquals(shown, one.layouts().get("JASP_1").efficiency().tracked(), 1e-9);
		assertEquals(1, one.layouts().get("JASP_1").efficiency().basis());
		assertEquals(Source.CALCULATED, one.layouts().get("JASP_C").efficiency().source());

		// 1 crystal shaft tracks every crystal of that bp, not opals or rubys
		YourNumbers pooled = learn(List.of(new SessionSummary(1, List.of(mined(0, 0, 0.15, "JASP_C")))), Map.of());
		assertEquals(Source.TRACKED, pooled.layouts().get("PERI_C").efficiency().source());
		assertEquals(1, pooled.layouts().get("ONYX_C").efficiency().basis());
		assertEquals(Source.CALCULATED, pooled.layouts().get("OPAL_C").efficiency().source());
		assertEquals(Source.CALCULATED, pooled.layouts().get("JASP_1").efficiency().source());

		// route: the simulated count till 3 shafts left w/ cold to spare (2 till alpha.45). these 8 ended at the cold
		assertEquals(Source.CALCULATED, jasper.route().source());
		assertEquals(1645, jasper.route().value());
		List<JournalEntry> early = new ArrayList<>(entries);
		early.add(leftEarly(9_000_000L, 1_200, -60, "BYE"));
		early.add(leftEarly(10_000_000L, 1_400, -95, "BYE"));
		early.add(leftEarly(11_000_000L, 1_450, -50, "DEATH"));
		YourNumbers routes = learn(List.of(new SessionSummary(1, early)), Map.of("route_CITR_1", 0.0, "route_ONYX_1", -5.0));
		assertEquals(Source.CALCULATED, routes.layouts().get("JASP_1").route().source());
		assertEquals(1_200, routes.layouts().get("JASP_1").route().tracked());
		early.add(leftEarly(12_000_000L, 1_300, -70, "WARP"));
		// under 70% of jaspers 1,645 = cut short, not the route done
		early.add(leftEarly(13_000_000L, 900, -60, "BYE"));
		routes = learn(List.of(new SessionSummary(1, early)), Map.of("route_CITR_1", 0.0, "route_ONYX_1", -5.0));
		assertEquals(Source.CALCULATED, routes.layouts().get("JASP_1").route().source());
		assertEquals(2, routes.layouts().get("JASP_1").route().basis());
		early.add(leftEarly(14_000_000L, 1_350, -60, "BYE"));
		routes = learn(List.of(new SessionSummary(1, early)), Map.of("route_CITR_1", 0.0, "route_ONYX_1", -5.0));
		assertEquals(Source.TRACKED, routes.layouts().get("JASP_1").route().source());
		// middle 1,300, but he broke 1,450 b4 the cold got him
		assertEquals(1_450, routes.layouts().get("JASP_1").route().value());
		// typed 0 = no limit, a bad one skipped
		assertEquals(Source.SET, routes.layouts().get("CITR_1").route().source());
		assertEquals(0, routes.layouts().get("CITR_1").route().value());
		assertEquals(1404, routes.layouts().get("ONYX_1").route().value());
		// crystals: 1 public route till 3 crystal shafts left early, then every crystal has his
		assertEquals(Source.CALCULATED, routes.layouts().get("PERI_C").route().source());
		assertEquals(1250, routes.layouts().get("PERI_C").route().value());
		List<JournalEntry> crystals = List.of(EntryBuilder.from(leftEarly(0, 1_018, -78, "BYE")).shaftId("JASP_C").build(),
				EntryBuilder.from(leftEarly(1_000_000L, 1_107, -89, "BYE")).shaftId("JASP_C").build(),
				EntryBuilder.from(leftEarly(2_000_000L, 1_200, -80, "BYE")).shaftId("JASP_C").build());
		YourNumbers ownRoute = learn(List.of(new SessionSummary(1, crystals.subList(0, 1))), Map.of());
		assertEquals(Source.CALCULATED, ownRoute.layouts().get("JASP_C").route().source());
		assertEquals(1_018, ownRoute.layouts().get("JASP_C").route().tracked());
		ownRoute = learn(List.of(new SessionSummary(1, crystals)), Map.of());
		assertEquals(Source.TRACKED, ownRoute.layouts().get("OPAL_C").route().source());
		assertEquals(1_107, ownRoute.layouts().get("OPAL_C").route().value());
		// his own on 12-16: 2 of 3 left at 89 cold, then 1,201 blocks on the same map
		List<JournalEntry> toTheCold = List.of(crystals.get(0), crystals.get(1),
				EntryBuilder.from(leftEarly(2_000_000L, 1_032, -89, "BYE")).shaftId("JASP_C").build(),
				EntryBuilder.from(leftEarly(3_000_000L, 1_087, -99, "DEATH")).shaftId("JASP_C").build(),
				EntryBuilder.from(leftEarly(4_000_000L, 1_201, 0, "DEATH")).shaftId("JASP_C").build());
		assertEquals(1_032, learn(List.of(new SessionSummary(1, toTheCold.subList(0, 3))), Map.of()).layouts().get("ONYX_C").route().value());
		assertEquals(1_201, learn(List.of(new SessionSummary(1, toTheCold)), Map.of()).layouts().get("ONYX_C").route().value());
		// typed: undo gives the same
		YourNumbers.Num typedRoute = learn(List.of(new SessionSummary(1, toTheCold)), Map.of("route_CRYS", 900.0)).layouts().get("ONYX_C").route();
		assertEquals(900, typedRoute.value());
		assertEquals(1_201, typedRoute.tracked());
		// not another layouts
		assertEquals(1645, learn(List.of(new SessionSummary(1, toTheCold)), Map.of()).layouts().get("JASP_1").route().value());
		assertEquals("route_CRYS", Layouts.routeKey(DATA.layout("OPAL_C")));
		assertEquals(true, Layouts.isRouteKey("route_CRYS"));
		assertEquals(false, Layouts.isRouteKey("route_cole"));

		// a typed Efficiency is the mean of the presets, each layout keeps its place
		YourNumbers typed = learn(List.of(new SessionSummary(1, entries)), Map.of("efficiency", 0.7, "efficiency_PERI_2", 0.5));
		assertEquals(Source.CALCULATED, typed.layouts().get("JASP_1").efficiency().source());
		double mean = Layouts.presetMean(typed, DATA);
		assertEquals(0.7 * Layouts.preset(typed, DATA.layout("JASP_1"), DATA) / mean, typed.layouts().get("JASP_1").efficiency().value(), 1e-9);
		assertEquals(0.7 * Layouts.preset(typed, DATA.layout("TOPA_1"), DATA) / mean, typed.layouts().get("TOPA_1").efficiency().value(), 1e-9);
		assertEquals(shown, typed.layouts().get("JASP_1").efficiency().tracked(), 1e-9);
		assertEquals(0.5, typed.layouts().get("PERI_2").efficiency().value());
		assertEquals(Source.SET, typed.level().source());
		assertEquals(0.7 / mean, typed.level().value(), 1e-9);

		// nothing mined: the route's at the starting ticks + boost
		YourNumbers none = learn(List.of(new SessionSummary(1, skips(1, 12, 100_000))), Map.of());
		assertEquals(Layouts.preset(none, DATA.layout("PERI_2"), DATA), none.layouts().get("PERI_2").efficiency().value(), 1e-9);
		assertEquals(Source.START, none.level().source());
		assertEquals(1, none.level().value());
		assertEquals(Source.START, none.num(NumberId.STEP_CLOSE).source());
		assertEquals(0.875, none.get(NumberId.STEP_CLOSE));
		assertEquals(0.985, none.get(NumberId.STEP_MOVES));
		// 12 skips: 4 PERI_1, 8 JADE_1. peridot under 10 = even
		assertEquals(1.0 / 3, none.layouts().get("PERI_1").weight(), 1e-9);
		assertEquals(1.0, none.layouts().get("JADE_1").weight(), 1e-9);
		YourNumbers many = learn(List.of(new SessionSummary(1, skips(1, 30, 100_000))), Map.of());
		// 30 skips: 10 PERI_1, all his peridot shafts
		assertEquals(1.0, many.layouts().get("PERI_1").weight(), 1e-9);
		assertEquals(0.0, many.layouts().get("PERI_C").weight(), 1e-9);
		assertEquals(10, many.layouts().get("PERI_C").gemShafts());
	}

	private static YourNumbers learn(List<SessionSummary> sessions, Map<String, Double> typed, State state) {
		return Learner.learn(new Learner.Input(sessions, LearnerTest::value, e -> 100_000.0, typed, 0, TextPatterns.defaults(), state, 1_000_000.0),
				DATA);
	}

	// 760k scrap + glossy at 1M each
	// the list vs what the shafts made: gems + other drops, corpse loot out
	@Test
	void pastShaftsAgainstTheGuide() {
		List<JournalEntry> entries = new ArrayList<>();
		for (int i = 0; i < 3; i++) entries.add(mined(i * 1_000_000L, i, 0.15 + 0.01 * i));
		// skipped: not in
		entries.add(EntryBuilder.entry().sessionId(1).enteredAt(9_000_000L).shaftId("PERI_1").durationMillis(30_000).build());
		YourNumbers numbers = learn(List.of(new SessionSummary(1, entries)), Map.of());
		ShaftModel.Guide guide = ShaftModel.run(numbers, ShaftModelTest.PRICES, null, DATA);
		Function<JournalEntry, ShaftValue> made = e -> new ShaftValue(List.of(new Line(Part.MINED, "Jasper", 1, 10_000_000.0),
				new Line(Part.OTHER, "Coal", 1, 500_000.0), new Line(Part.CORPSES, "Loot", 1, 9_000_000.0)), List.of());
		PastShafts.Check check = PastShafts.check(entries, made, guide, numbers, DATA);
		assertEquals(3, check.lines().size());
		// newest first, its 2 looted corpses pick the 2l cell of its layout
		PastShafts.Line newest = check.lines().getFirst();
		assertEquals(2, newest.looted());
		assertEquals(guide.row("JASP", "1").lapis().get(2).coins(), newest.predicted(), 1e-6);
		assertEquals(10_500_000, newest.made(), 1e-6);
		assertEquals(10_500_000 / newest.predicted() - 1, newest.off(), 1e-9);
		assertEquals(check.lines().get(1).off(), check.medianOff(), 1e-9);
		// no prices = nothing to hold it against
		assertEquals(0, PastShafts.check(entries, made, null, numbers, DATA).lines().size());
		// these are pre-fiesta: in only while cole's gems per block come from them
		YourNumbers.Num gpb = numbers.num(NumberId.GEMS_PER_BLOCK);
		for (boolean pool : new boolean[] {true, false}) {
			YourNumbers cole = new YourNumbers(numbers.numbers(), numbers.spawnGem(),
					new YourNumbers.PerState(State.COLE, Map.of(NumberId.GEMS_PER_BLOCK, Map.of(State.COLE, new StateNum(gpb, null, pool)))),
					numbers.layouts(), numbers.speed());
			assertEquals(pool ? 3 : 0, PastShafts.check(entries, made, guide, cole, DATA).lines().size(), "pool " + pool);
		}
	}

	private static ShaftValue value(JournalEntry entry) {
		long glossy = entry.otherDrops().getOrDefault(ShaftValue.GLOSSY, 0L);
		return new ShaftValue(List.of(new Line(Part.SCRAP, "Suspicious Scrap", 1, 760_000.0),
				new Line(Part.GLOSSY, ShaftValue.GLOSSY, glossy, glossy * 1_000_000.0)), List.of());
	}

	// like mined() w/ fiesta saved, drops over its 1,100 blocks
	private static JournalEntry fiesta(long at, long drops, Boolean on, Long flask, long glossy) {
		return EntryBuilder.from(mined(at, 0, 0)).gems(new GemYield("Jasper", drops, 0, 0, 0, 0)).fiesta(on, flask)
				.otherDrops(glossy == 0 ? Map.of() : Map.of(ShaftValue.GLOSSY, glossy)).build();
	}

	private static final long SHAFT = 760_000;

	@Test
	void eachFiestaStateFromItsOwnShafts() {
		List<JournalEntry> entries = List.of(fiesta(0, 1_100_000, false, 0L, 0), fiesta(1_000_000, 1_100_000, false, 0L, 0),
				fiesta(2_000_000, 1_650_000, true, SHAFT, 4));
		YourNumbers numbers = learn(List.of(new SessionSummary(1, entries)), Map.of(), State.FLASK);
		assertEquals(1_500, numbers.get(NumberId.GEMS_PER_BLOCK), 1e-6);
		assertEquals(Source.TRACKED, numbers.num(NumberId.GEMS_PER_BLOCK).source());
		assertEquals(1, numbers.num(NumberId.GEMS_PER_BLOCK).basis());
		Map<State, StateNum> gems = numbers.fiesta().of(NumberId.GEMS_PER_BLOCK);
		assertEquals(1_000, gems.get(State.NONE).num().value(), 1e-6);
		assertEquals(2, gems.get(State.NONE).num().basis());
		// no cole shaft: biggest state x 1.25
		assertEquals(1_250, gems.get(State.COLE).num().value(), 1e-6);
		assertEquals(Source.CALCULATED, gems.get(State.COLE).num().source());
		assertEquals(State.NONE, gems.get(State.COLE).from());
		// other drops a minute: scrap 760k + 4 glossy at 1M over 12:40
		assertEquals((760_000 + 4_000_000) / (760 / 60.0), numbers.get(NumberId.OTHER), 1e-6);
		Map<State, StateNum> other = numbers.fiesta().of(NumberId.OTHER);
		assertEquals(760_000 / (760 / 60.0), other.get(State.NONE).num().value(), 1e-6);
		// cole from no cole: scrap + 1,100 blocks x 9 / 5000 x 1M
		assertEquals((760_000 + 1_100 * 0.0018 * 1_000_000) / (760 / 60.0), other.get(State.COLE).num().value(), 1e-6);
		// cole in office: calculated one in use, still counts as ur pace
		YourNumbers cole = learn(List.of(new SessionSummary(1, entries)), Map.of(), State.COLE);
		assertEquals(1_250, cole.get(NumberId.GEMS_PER_BLOCK), 1e-6);
		assertEquals(true, cole.ownPace());
	}

	// refined mind V + glossy fortune X from settings
	@Test
	void perkLevelsMoveOnlyTheGlossyWorkedOut() {
		List<JournalEntry> entries = List.of(fiesta(0, 1_100_000, false, 0L, 0), fiesta(1_000_000, 1_100_000, false, 0L, 0));
		Map<String, Double> perks = Map.of("refined_mind", 5.0, "glossy_fortune", 10.0);
		Map<State, StateNum> other = learn(List.of(new SessionSummary(1, entries)), perks, State.COLE).fiesta().of(NumberId.OTHER);
		// scrap + 1,100 blocks x 9 / 5000 x 1M, x 1.2 w/ cole, x 2.3 w/ a flask
		assertEquals((760_000 + 1_100 * 0.0018 * 1.2 * 1_000_000) / (760 / 60.0), other.get(State.COLE).num().value(), 1e-6);
		assertEquals((760_000 + 1_100 * 0.0018 * 2.3 * 1_000_000) / (760 / 60.0), other.get(State.FLASK).num().value(), 1e-6);
		assertEquals(760_000 / (760 / 60.0), other.get(State.NONE).num().value(), 1e-6);
		// own flask shaft: its real glossy, no formula
		List<JournalEntry> own = new ArrayList<>(entries);
		own.add(fiesta(2_000_000, 1_650_000, true, SHAFT, 4));
		YourNumbers flask = learn(List.of(new SessionSummary(1, own)), perks, State.FLASK);
		assertEquals((760_000 + 4_000_000) / (760 / 60.0), flask.get(NumberId.OTHER), 1e-6);
		assertEquals(Source.SET, flask.num(NumberId.REFINED_MIND).source());
		assertEquals(10, flask.get(NumberId.GLOSSY_FORTUNE));
		// not set = 0
		assertEquals(0, learn(List.of(), Map.of(), State.COLE).get(NumberId.REFINED_MIND));
		// a bad lvl from a hand edited file counts as none
		other = learn(List.of(new SessionSummary(1, entries)), Map.of("refined_mind", 7.0), State.COLE).fiesta().of(NumberId.OTHER);
		assertEquals((760_000 + 1_100 * 0.0018 * 1_000_000) / (760 / 60.0), other.get(State.COLE).num().value(), 1e-6);
	}

	@Test
	void shaftsFromBeforeTheFiestaWasSavedAreAPool() {
		List<JournalEntry> old = List.of(fiesta(0, 1_100_000, null, null, 0), fiesta(1_000_000, 1_100_000, null, null, 0));
		YourNumbers numbers = learn(List.of(new SessionSummary(1, old)), Map.of(), State.COLE);
		StateNum gems = numbers.fiesta().of(NumberId.GEMS_PER_BLOCK).get(State.COLE);
		assertEquals(1_000, gems.num().value(), 1e-6, "as it is, nobody knows what state they were");
		assertEquals(Source.TRACKED, gems.num().source());
		assertEquals(true, gems.pool());
		// known shaft beats the pool, any state
		List<JournalEntry> both = new ArrayList<>(old);
		both.add(fiesta(2_000_000, 1_210_000, false, 0L, 0));
		numbers = learn(List.of(new SessionSummary(1, both)), Map.of(), State.COLE);
		assertEquals(1_100 * 1.25, numbers.get(NumberId.GEMS_PER_BLOCK), 1e-6);
		assertEquals(Source.CALCULATED, numbers.num(NumberId.GEMS_PER_BLOCK).source());
		// fiesta unknown: all shafts together
		numbers = learn(List.of(new SessionSummary(1, both)), Map.of(), null);
		assertEquals(1_000, numbers.get(NumberId.GEMS_PER_BLOCK), 1e-6);
		assertEquals(3, numbers.num(NumberId.GEMS_PER_BLOCK).basis());
	}

	@Test
	void aShaftWithHalfAFlaskCountsForNeitherState() {
		List<JournalEntry> entries = List.of(fiesta(0, 1_500_000, true, SHAFT / 2, 3));
		YourNumbers numbers = learn(List.of(new SessionSummary(1, entries)), Map.of(), State.COLE);
		assertEquals(Source.START, numbers.num(NumberId.GEMS_PER_BLOCK).source());
		assertEquals(96 * 1.25, numbers.get(NumberId.GEMS_PER_BLOCK), 1e-9);
		assertEquals(false, numbers.ownPace());
	}

	@Test
	void typedNumbersBelongToTheirState() {
		Map<String, Double> typed = Map.of("gems_per_block", 900.0, "other_cole", 300_000.0);
		YourNumbers none = learn(List.of(), typed, State.NONE);
		assertEquals(Source.SET, none.num(NumberId.GEMS_PER_BLOCK).source());
		assertEquals(900, none.get(NumberId.GEMS_PER_BLOCK));
		// typed for cole only: no cole takes it as is, no glossy to take out
		assertEquals(300_000, none.get(NumberId.OTHER));
		assertEquals(Source.CALCULATED, none.num(NumberId.OTHER).source());
		YourNumbers cole = learn(List.of(), typed, State.COLE);
		assertEquals(900 * 1.25, cole.get(NumberId.GEMS_PER_BLOCK), 1e-9);
		assertEquals(Source.CALCULATED, cole.num(NumberId.GEMS_PER_BLOCK).source());
		assertEquals(Source.SET, cole.num(NumberId.OTHER).source());
		// fiesta unknown: the plain key
		assertEquals(900, learn(List.of(), typed, null).get(NumberId.GEMS_PER_BLOCK));
	}

	@Test
	void coinsPerSpawnPerState() {
		long a = 1_000_000_000L;
		long b = 2_000_000_000L;
		List<JournalEntry> none = skips(a, 6, 100_000).stream().map(e -> EntryBuilder.from(e).fiesta(false, 0L).build()).toList();
		List<JournalEntry> cole = skips(b, 5, 100_000).stream().map(e -> EntryBuilder.from(e).fiesta(true, 0L).build()).toList();
		List<MiningEntry> noneMining = new ArrayList<>();
		for (int i = 0; i < 3; i++) noneMining.add(new MiningEntry(1, a, a + 1 + i, Map.of("Rough Jade Gemstone", 1L), false, Map.of()));
		List<MiningEntry> coleMining = new ArrayList<>();
		for (int i = 0; i < 10; i++) coleMining.add(new MiningEntry(1, b, b + 1 + i, Map.of("Rough Jade Gemstone", 1L), false, Map.of()));
		List<SessionSummary> sessions = List.of(new SessionSummary(b, cole, coleMining, List.of()), new SessionSummary(a, none, noneMining, List.of()));
		YourNumbers numbers = learn(sessions, Map.of(), State.COLE);
		// 10 msgs at 100k over 5 spawns
		assertEquals(200_000, numbers.get(NumberId.COINS_PER_SPAWN), 1e-6);
		assertEquals(5, numbers.num(NumberId.COINS_PER_SPAWN).basis());
		Map<State, StateNum> coins = numbers.fiesta().of(NumberId.COINS_PER_SPAWN);
		assertEquals(50_000, coins.get(State.NONE).num().value(), 1e-6);
		// no flask spawns: no cole (6 vs 5 spawns) x 1.5
		assertEquals(75_000, coins.get(State.FLASK).num().value(), 1e-6);
		assertEquals(State.NONE, coins.get(State.FLASK).from());
		// unknown: 13 msgs over 11 spawns
		assertEquals(1_300_000.0 / 11, learn(sessions, Map.of(), null).get(NumberId.COINS_PER_SPAWN), 1e-6);
	}

	// ticks lost per block left in 0.28.0-alpha.34, one typed b4 changes nothing
	@Test
	void aTypedLostTicksIsIgnored() {
		// rec 8 peridot crystal shaft, as RecordedBreaksTest replays it
		MiningStats recorded = new MiningStats(714_891, 39_675, 1054, 180, "green_stained_glass", 11.0, 4.0, 140_490, 55_500, 11.0, 373);
		MiningStats made = new MiningStats(700_000, 60_000, 1_000, 100, "magenta_stained_glass", 11.0, 4.0, 140_000, 0, 11.0, 400);
		List<JournalEntry> entries = new ArrayList<>();
		for (MiningStats stats : List.of(recorded, made, made)) {
			// shaft must match its main blocks gem
			entries.add(EntryBuilder.from(mined(9_000_000L, 0, 0.15)).shaftId(stats == recorded ? "PERI_C" : "JASP_1").mining(stats).build());
		}
		YourNumbers plain = learn(List.of(new SessionSummary(1, entries)), Map.of());
		YourNumbers typed = learn(List.of(new SessionSummary(1, entries)), Map.of("lost_ticks", 2.5));
		for (NumberId id : NumberId.values()) assertEquals(plain.num(id), typed.num(id), id.key());
		assertEquals(plain.layouts(), typed.layouts());
	}

	@Test
	void spawnGemFromTheSavedSpawnBlock() {
		long session = 1_000_000_000L;
		List<JournalEntry> skips = skips(session, 14, 100_000);
		List<JournalEntry> entries = new ArrayList<>();
		for (int i = 0; i < skips.size(); i++) {
			// 9 peridot (block or pane), 3 jade, 1 stone main block, 1 not timed
			String block = i < 9 ? (i % 2 == 0 ? "green_stained_glass" : "green_stained_glass_pane") : i < 12 ? "lime_stained_glass" : i == 12 ? "stone" : null;
			entries.add(EntryBuilder.from(skips.get(i)).spawnBlock(block).build());
		}
		// tunnels say jade, portals peridot
		List<MiningEntry> mining = List.of(new MiningEntry(1, session, session + 1, Map.of("Flawed Jade Gemstone", 1_000L), false, Map.of()));
		YourNumbers numbers = learn(List.of(new SessionSummary(session, entries, mining, List.of())), Map.of());
		assertEquals("PERI", numbers.spawnGem());
		double rule = Learner.spawnRule(DATA);
		// skips() makes every 3rd peridot: 0, 3, 6 of 9, the rule fills 11 of 20
		assertEquals((3 + 11 * rule) / 20, numbers.get(NumberId.SPAWN_GEM), 1e-9);
		assertEquals(3.0 / 9, numbers.num(NumberId.SPAWN_GEM).tracked(), 1e-9);
		assertEquals(9, numbers.num(NumberId.SPAWN_GEM).basis());
		// under 10 portals: gem mined most outside, its own 3 portals (9 peri, 10 + 11 jade)
		List<JournalEntry> few = new ArrayList<>(skips.subList(0, 6));
		for (int i = 6; i < 14; i++) few.add(entries.get(i));
		numbers = learn(List.of(new SessionSummary(session, few, mining, List.of())), Map.of());
		assertEquals("JADE", numbers.spawnGem());
		assertEquals(3, numbers.num(NumberId.SPAWN_GEM).basis());
		assertEquals((2 + 17 * rule) / 20, numbers.get(NumberId.SPAWN_GEM), 1e-9);
		// picked peri: its own 3 (6 peri, 7 + 8 jade), nothing from jade
		numbers = Learner.learn(new Learner.Input(List.of(new SessionSummary(session, few, mining, List.of())), e -> null, e -> 100_000.0, Map.of(),
				0, TextPatterns.defaults(), null, null, null, 0, "PERI"), DATA);
		assertEquals("PERI", numbers.spawnGem());
		assertEquals((1 + 17 * rule) / 20, numbers.get(NumberId.SPAWN_GEM), 1e-9);

		// picked jade: its own 3, 2 matched. no lending from peridot (nick 12-03)
		SessionSummary all = new SessionSummary(session, entries, mining, List.of());
		numbers = Learner.learn(new Learner.Input(List.of(all), e -> null, e -> 100_000.0, Map.of(), 0, TextPatterns.defaults(), null, null,
				null, 0, "JADE"), DATA);
		assertEquals("JADE", numbers.spawnGem());
		assertEquals((2 + 17 * rule) / 20, numbers.get(NumberId.SPAWN_GEM), 1e-9);
		assertEquals(3, numbers.num(NumberId.SPAWN_GEM).basis());
		// picked peridot = the tracked one
		numbers = Learner.learn(new Learner.Input(List.of(all), e -> null, e -> 100_000.0, Map.of(), 0, TextPatterns.defaults(), null, null,
				null, 0, "PERI"), DATA);
		assertEquals("PERI", numbers.spawnGem());
		assertEquals((3 + 11 * rule) / 20, numbers.get(NumberId.SPAWN_GEM), 1e-9);
		// unknown code = tracked
		numbers = Learner.learn(new Learner.Input(List.of(all), e -> null, e -> 100_000.0, Map.of(), 0, TextPatterns.defaults(), null, null,
				null, 0, "NOPE"), DATA);
		assertEquals("PERI", numbers.spawnGem());
		assertEquals((3 + 11 * rule) / 20, numbers.get(NumberId.SPAWN_GEM), 1e-9);
	}

	// young numbers (your-numbers-design.md 4.5): n of full own, the starting value the rest
	private static Learner.Input picked(List<JournalEntry> entries, Map<String, Double> typed, String gem) {
		List<SessionSummary> sessions = entries.isEmpty() ? List.of() : List.of(new SessionSummary(1_000_000_000L, entries));
		return new Learner.Input(sessions, e -> null, e -> 100_000.0, typed, 0, TextPatterns.defaults(), null, null, null, 0, gem);
	}

	// n skips, each a peridot portal on peridot, 1 lapis corpse + an extra corpse
	private static List<JournalEntry> young(int n) {
		List<JournalEntry> out = new ArrayList<>();
		for (int i = 0; i < n; i++) {
			out.add(EntryBuilder.entry().sessionId(1_000_000_000L).enteredAt(1_000_000_000L + i * 120_000L).durationMillis(10_000).searchMillis(100_000L)
					.shaftId("PERI_1").spawnBlock("green_stained_glass").corpses(List.of(new Corpse("Lapis", false))).extraCorpses(1).build());
		}
		return out;
	}

	@Test
	void theRuleIs750Of2350() {
		assertEquals(750.0 / 2350, Learner.spawnRule(DATA), 1e-12);
		assertEquals(0.75 * 0.5 + 0.25 * 0.25, Learner.mix(0.5, 3, 4, 0.25), 1e-12);
		assertEquals(0.9, Learner.mix(0.9, 60, 50, 0.3), 1e-12);
	}

	@Test
	void youngNumbersMixWithTheStartingValue() {
		double rule = Learner.spawnRule(DATA);
		// own is 100% on all three: value = n / full + (full - n) / full x start
		int[] counts = {0, 1, 10, 15, 20, 30, 50, 100, 200};
		for (int n : counts) {
			YourNumbers numbers = Learner.learn(picked(young(n), Map.of(), "PERI"), DATA);
			Source expect = n == 0 ? Source.START : Source.TRACKED;
			assertEquals(expect, numbers.num(NumberId.EXTRA_CORPSE).source(), "extra " + n);
			assertEquals(n >= 30 ? 1 : (n + (30 - n) * 0.25) / 30, numbers.get(NumberId.EXTRA_CORPSE), 1e-9, "extra " + n);
			assertEquals(expect, numbers.num(NumberId.LAPIS_SHARE).source(), "lapis " + n);
			assertEquals(n >= 200 ? 1 : (n + (200 - n) * 0.5) / 200, numbers.get(NumberId.LAPIS_SHARE), 1e-9, "lapis " + n);
			assertEquals(expect, numbers.num(NumberId.SPAWN_GEM).source(), "spawn gem " + n);
			assertEquals(n >= 20 ? 1 : (n + (20 - n) * rule) / 20, numbers.get(NumberId.SPAWN_GEM), 1e-9, "spawn gem " + n);
			assertEquals(n > 0 && n < 30, numbers.num(NumberId.EXTRA_CORPSE).mixed() != null, "extra mix " + n);
			assertEquals(n > 0 && n < 200, numbers.num(NumberId.LAPIS_SHARE).mixed() != null, "lapis mix " + n);
			assertEquals(n > 0 && n < 20, numbers.num(NumberId.SPAWN_GEM).mixed() != null, "spawn gem mix " + n);
		}
		// 1 count: own value + count kept for the hover
		YourNumbers one = Learner.learn(picked(young(1), Map.of(), "PERI"), DATA);
		assertEquals(1.0, one.num(NumberId.EXTRA_CORPSE).tracked(), 1e-9);
		assertEquals(1, one.num(NumberId.EXTRA_CORPSE).basis());
		assertEquals(0.25, one.num(NumberId.EXTRA_CORPSE).mixed().start(), 1e-9);
		assertEquals(30, one.num(NumberId.EXTRA_CORPSE).mixed().full());
		assertEquals(rule, one.num(NumberId.SPAWN_GEM).mixed().start(), 1e-9);
		assertEquals("portals", one.num(NumberId.SPAWN_GEM).basisText());
		// no portal yet, gem picked: the rule as the starting value
		YourNumbers none = Learner.learn(picked(List.of(), Map.of(), "PERI"), DATA);
		assertEquals(Source.START, none.num(NumberId.SPAWN_GEM).source());
		assertEquals(rule, none.get(NumberId.SPAWN_GEM), 1e-9);
		// no gem known: even odds as b4
		YourNumbers unknown = learn(List.of(), Map.of());
		assertNull(unknown.spawnGem());
		assertEquals(DATA.start("spawn_gem"), unknown.get(NumberId.SPAWN_GEM), 1e-9);
	}

	@Test
	void aPickedGemDoesntBorrowOtherPortals() {
		// 12 peridot portals, all on peridot, jade picked
		YourNumbers numbers = Learner.learn(picked(young(12), Map.of(), "JADE"), DATA);
		assertEquals("JADE", numbers.spawnGem());
		assertEquals(Source.START, numbers.num(NumberId.SPAWN_GEM).source());
		assertEquals(Learner.spawnRule(DATA), numbers.get(NumberId.SPAWN_GEM), 1e-9);
	}

	@Test
	void theWayBackMixesWith40Seconds() {
		long session = 1_000_000_000L;
		for (int n : new int[] {0, 1, 5, 10, 12}) {
			List<JournalEntry> entries = new ArrayList<>();
			long at = session;
			// every gap 100 s back + 100 s spawn
			for (int i = 0; i <= n; i++) {
				entries.add(EntryBuilder.from(mined(at, 0, 0.15)).sessionId(session).searchMillis(100_000L).build());
				at += 760_000 + 100_000 + 100_000;
			}
			YourNumbers numbers = learn(List.of(new SessionSummary(session, entries)), Map.of());
			assertEquals(40.0, DATA.start("back_mined"));
			assertEquals(n == 0 ? Source.START : Source.TRACKED, numbers.num(NumberId.BACK_MINED).source(), "gaps " + n);
			assertEquals(n >= 10 ? 100 : (n * 100 + (10 - n) * 40) / 10.0, numbers.get(NumberId.BACK_MINED), 1e-9, "gaps " + n);
		}
	}

	@Test
	void extraLootRollStaysOwnFrom20() {
		List<JournalEntry> entries = new ArrayList<>();
		for (int i = 0; i < 20; i++) {
			CorpseLoot loot = new CorpseLoot("Lapis", i < 5, List.of(), 0);
			entries.add(EntryBuilder.from(young(1).getFirst()).enteredAt(1_000_000_000L + i * 120_000L).corpses(List.of(new Corpse("Lapis", true)))
					.loots(List.of(loot)).build());
		}
		YourNumbers few = learn(List.of(new SessionSummary(1_000_000_000L, entries.subList(0, 19))), Map.of());
		assertEquals(Source.START, few.num(NumberId.EXTRA_ROLL).source());
		assertNull(few.num(NumberId.EXTRA_ROLL).mixed());
		YourNumbers twenty = learn(List.of(new SessionSummary(1_000_000_000L, entries)), Map.of());
		assertEquals(Source.TRACKED, twenty.num(NumberId.EXTRA_ROLL).source());
		assertEquals(0.25, twenty.get(NumberId.EXTRA_ROLL), 1e-9);
	}

	@Test
	void aTypedYoungNumberStillWins() {
		Map<String, Double> typed = Map.of(NumberId.EXTRA_CORPSE.key(), 0.1, NumberId.SPAWN_GEM.key(), 0.2, NumberId.LAPIS_SHARE.key(), 0.4,
				NumberId.BACK_MINED.key(), 30.0);
		YourNumbers numbers = Learner.learn(picked(young(15), typed, "PERI"), DATA);
		assertEquals(Source.SET, numbers.num(NumberId.EXTRA_CORPSE).source());
		assertEquals(0.1, numbers.get(NumberId.EXTRA_CORPSE), 1e-9);
		assertEquals(0.2, numbers.get(NumberId.SPAWN_GEM), 1e-9);
		assertEquals(0.4, numbers.get(NumberId.LAPIS_SHARE), 1e-9);
		assertEquals(30.0, numbers.get(NumberId.BACK_MINED), 1e-9);
		// what undo gives stays next to it
		assertEquals(1.0, numbers.num(NumberId.EXTRA_CORPSE).tracked(), 1e-9);
		assertEquals((15 + 15 * 0.25) / 30, numbers.num(NumberId.EXTRA_CORPSE).mixed().value(numbers.num(NumberId.EXTRA_CORPSE)), 1e-9);
	}

	@Test
	void everyGemHasItsGlass() {
		assertEquals("PERI", DATA.gemOfBlock("green_stained_glass").code());
		assertEquals("SAPP", DATA.gemOfBlock("light_blue_stained_glass_pane").code());
		assertNull(DATA.gemOfBlock("infested_stone"));
		assertNull(DATA.gemOfBlock(null));
		for (GameData.Gem gem : DATA.gems()) {
			long blocks = List.of("magenta", "black", "green", "brown", "blue", "yellow", "orange", "light_blue", "purple", "lime", "white", "red")
					.stream().filter(colour -> DATA.gemOfBlock(colour + "_stained_glass") == gem).count();
			assertEquals(1, blocks, gem.name());
		}
	}

	// before 0.26.0-alpha.17: missed blocks + stone counted (efficiency-design.md)
	@Test
	void badlySavedOldShaftsDontCount() {
		List<JournalEntry> entries = new ArrayList<>();
		for (int i = 0; i < 3; i++) entries.add(mined(i * 1_000_000L, 0, 0.15));
		// alpha.10: every kind averaged, no blockTicks. alpha.15: stone as the main block
		entries.add(EntryBuilder.from(mined(5_000_000L, 0, 0.15))
				.mining(new MiningStats(700_000, 60_000, 500, 300, "magenta_stained_glass", 10.8, 4.0, 140_000, 0)).build());
		entries.add(EntryBuilder.from(mined(6_000_000L, 0, 0.15)).mining(new MiningStats(700_000, 60_000, 1_949, 100, "stone", 7.7, 3.9, 140_000, 0, 7.7))
				.build());
		YourNumbers numbers = learn(List.of(new SessionSummary(1, entries)), Map.of());
		assertEquals(3, numbers.num(NumberId.EFFICIENCY).basis());
		assertEquals(0.1, numbers.get(NumberId.SPREAD), 1e-9);
		assertEquals(11, numbers.get(NumberId.TICKS_4000));
	}

	@Test
	void corpseOddsComeFromEveryShaft() {
		long recent = 2_000_000_000L;
		long old = 1_000_000_000L;
		// in range: 12 shafts, 1 lapis of 2, extra corpse every 4th
		List<JournalEntry> inRange = skips(recent, 12, 100_000);
		// older: 20 shafts, lapis only, no extra corpse
		List<JournalEntry> all = new ArrayList<>();
		for (JournalEntry entry : skips(old, 20, 100_000)) {
			all.add(EntryBuilder.from(entry).corpses(List.of(new Corpse("Lapis", true), new Corpse("Lapis", false))).extraCorpses(0).build());
		}
		all.addAll(inRange);
		YourNumbers numbers = Learner.learn(new Learner.Input(List.of(new SessionSummary(recent, inRange)), e -> null, e -> 100_000.0, Map.of(), 0,
				TextPatterns.defaults(), null, null, all), DATA);
		// 32 shafts, past 30: own count
		assertEquals(3.0 / 32, numbers.get(NumberId.EXTRA_CORPSE), 1e-9);
		assertEquals(32, numbers.num(NumberId.EXTRA_CORPSE).basis());
		assertNull(numbers.num(NumberId.EXTRA_CORPSE).mixed());
		// 64 corpses of 200: (52 + 136 x 50%) / 200
		assertEquals(0.6, numbers.get(NumberId.LAPIS_SHARE), 1e-9);
		assertEquals(52.0 / 64, numbers.num(NumberId.LAPIS_SHARE).tracked(), 1e-9);
		// range decides the rest
		assertEquals(12, numbers.num(NumberId.SPAWN).basis());
	}

	// 6 old shafts at 15% flawed, 3 new ones at 20%, then a session w/ skips only
	@Test
	void miningNumbersFromTheNewestMinedShafts() {
		List<JournalEntry> old = new ArrayList<>();
		for (int i = 0; i < 6; i++) old.add(mined(i * 1_000_000L, 0, 0.15));
		for (int i = 6; i < 9; i++) old.add(mined(i * 1_000_000L, 0, 0.20));
		long later = 100_000_000L;
		List<JournalEntry> skips = skips(later, 8, 100_000);
		List<JournalEntry> all = new ArrayList<>(old);
		all.addAll(skips);
		List<SessionSummary> range = List.of(new SessionSummary(later, skips));
		// the range has no mined shaft: nothing tracked
		YourNumbers ranged = Learner.learn(new Learner.Input(range, e -> null, e -> 100_000.0, Map.of(), 0, TextPatterns.defaults(), null, null, all, 0), DATA);
		assertEquals(Source.START, ranged.num(NumberId.FLAWED).source());
		assertEquals(Source.START, ranged.num(NumberId.EFFICIENCY).source());
		// newest 5 whatever the session: 2 old + 3 new, the middle one is new
		YourNumbers newest = Learner.learn(new Learner.Input(range, e -> null, e -> 100_000.0, Map.of(), 0, TextPatterns.defaults(), null, null, all, 5), DATA);
		assertEquals(Source.TRACKED, newest.num(NumberId.FLAWED).source());
		assertEquals(0.20, newest.get(NumberId.FLAWED), 1e-5);
		assertEquals(5, newest.num(NumberId.FLAWED).basis());
		assertEquals(5, newest.num(NumberId.EFFICIENCY).basis());
		assertEquals(11, newest.get(NumberId.TICKS_4000));
		// 10: 6 old + 3 new, the middle is old
		YourNumbers ten = Learner.learn(new Learner.Input(range, e -> null, e -> 100_000.0, Map.of(), 0, TextPatterns.defaults(), null, null, all, 10), DATA);
		assertEquals(0.15, ten.get(NumberId.FLAWED), 1e-5);
		assertEquals(9, ten.num(NumberId.FLAWED).basis());
		// spawn numbers stay on the range
		assertEquals(8, newest.num(NumberId.SPAWN).basis());
		// the layout keeps its shafts under every rule, they sit outside the range
		assertEquals(Source.TRACKED, ranged.layouts().get("JASP_1").efficiency().source());
		assertEquals(Layouts.LAST_SHAFTS, ranged.layouts().get("JASP_1").efficiency().basis());
		assertEquals(Source.CALCULATED, ranged.layouts().get("PERI_1").efficiency().source());
	}

	// his amber 12-09: left early twice, over the simulated 1,150
	@Test
	void aSimulatedRouteGrowsWithWhatYouBroke() {
		for (String exit : List.of("BYE", "DEATH")) {
			List<JournalEntry> crystals = List.of(EntryBuilder.from(leftEarly(0, 1_300, -60, exit)).shaftId("JASP_C").build());
			YourNumbers.Num route = learn(List.of(new SessionSummary(1, crystals)), Map.of()).layouts().get("JASP_C").route();
			assertEquals(1_300, route.value());
			assertEquals(Source.CALCULATED, route.source());
		}
		// fewer than simulated = no change
		List<JournalEntry> fewer = List.of(EntryBuilder.from(leftEarly(0, 1_240, -60, "BYE")).shaftId("JASP_C").build());
		assertEquals(1250, learn(List.of(new SessionSummary(1, fewer)), Map.of()).layouts().get("JASP_C").route().value());
	}

	// a layouts own numbers: its newest 5 shafts, the 6th back is out
	@Test
	void aLayoutKeepsItsNewestShafts() {
		List<JournalEntry> entries = new ArrayList<>();
		// 1st one mined 1,200 blocks, the 5 after it 1,000
		entries.add(EntryBuilder.from(mined(0, 0, 0.15))
				.mining(new MiningStats(700_000, 60_000, 1_200, 100, "magenta_stained_glass", 11.0, 4.0, 140_000, 0, 11.0)).build());
		for (int i = 1; i <= 5; i++) entries.add(mined(i * 1_000_000L, 0, 0.15));
		YourNumbers numbers = learn(List.of(new SessionSummary(1, entries)), Map.of());
		YourNumbers.LayoutNum jasper = numbers.layouts().get("JASP_1");
		assertEquals(5, jasper.efficiency().basis());
		assertEquals(Efficiency.shown(entries.getLast().mining()), jasper.efficiency().value(), 1e-9);
		// routes too: 6 left early, the oldest w/ 2,000 blocks
		List<JournalEntry> early = new ArrayList<>();
		early.add(leftEarly(0, 2_000, -60, "BYE"));
		for (int i = 1; i <= 5; i++) early.add(leftEarly(i * 1_000_000L, 1_200 + i, -60, "BYE"));
		YourNumbers routes = learn(List.of(new SessionSummary(1, early)), Map.of());
		assertEquals(5, routes.layouts().get("JASP_1").route().basis());
		assertEquals(1_203, routes.layouts().get("JASP_1").route().value());
	}

	@Test
	void theWayBackAfterAMinedShaft() {
		long session = 1_000_000_000L;
		List<JournalEntry> entries = new ArrayList<>();
		long at = session;
		// 760 s mined, 80 s back + 100 s spawn. 4th gap = 20 min break
		long[] back = {80_000, 60_000, 100_000, 1_200_000};
		for (int i = 0; i <= back.length; i++) {
			entries.add(EntryBuilder.from(mined(at, 0, 0.15)).sessionId(session).searchMillis(100_000L).build());
			if (i < back.length) at += 760_000 + back[i] + 100_000;
		}
		YourNumbers numbers = learn(List.of(new SessionSummary(session, entries)), Map.of());
		// middle 80 of 3 gaps, 40 s fills 7 of 10
		assertEquals((3 * 80 + 7 * 40) / 10.0, numbers.get(NumberId.BACK_MINED), 1e-9);
		assertEquals(80, numbers.num(NumberId.BACK_MINED).tracked(), 1e-9);
		assertEquals(3, numbers.num(NumberId.BACK_MINED).basis());
		// a saved break in the 3rd gap (100 s back): that gap says nothing. 2 left, middle 70
		long gapStart = entries.get(2).endedAt();
		List<BreakEntry> breaks = List.of(new BreakEntry(BreakEntry.VERSION, session, gapStart, gapStart + 130_000));
		numbers = learn(List.of(new SessionSummary(session, entries, List.of(), breaks)), Map.of());
		assertEquals((2 * 70 + 8 * 40) / 10.0, numbers.get(NumberId.BACK_MINED), 1e-9);
		// gaps up to 2 min saved since 0.30.0-alpha.5 change nothing, like b4
		breaks = List.of(new BreakEntry(BreakEntry.VERSION, session, gapStart, gapStart + 90_000));
		numbers = learn(List.of(new SessionSummary(session, entries, List.of(), breaks)), Map.of());
		assertEquals(80, numbers.num(NumberId.BACK_MINED).tracked(), 1e-9);
		// one outside every gap changes nothing
		breaks = List.of(new BreakEntry(BreakEntry.VERSION, session, session - 500_000, session - 100_000));
		numbers = learn(List.of(new SessionSummary(session, entries, List.of(), breaks)), Map.of());
		assertEquals(80, numbers.num(NumberId.BACK_MINED).tracked(), 1e-9);
		// skips only, nothing to learn from
		numbers = learn(List.of(new SessionSummary(session, skips(session, 8, 100_000))), Map.of());
		assertEquals(Source.START, numbers.num(NumberId.BACK_MINED).source());
		assertEquals(40, numbers.get(NumberId.BACK_MINED));
	}

	// a mined shaft w/ its own block + ticks
	private static JournalEntry ticksShaft(long at, String shaftId, String block, double ticks) {
		return EntryBuilder.from(mined(at, 0, 0.15, shaftId))
				.mining(new MiningStats(700_000, 60_000, 1_000, 100, block, ticks, 4.0, 140_000, 0, ticks)).build();
	}

	private static JournalEntry jasper(long at) {
		return ticksShaft(at, "JASP_1", "magenta_stained_glass", 11);
	}

	private static JournalEntry jade(long at, double ticks) {
		return ticksShaft(at, "JADE_1", "lime_stained_glass", ticks);
	}

	// the apps default: newest 5 mined
	private static YourNumbers newest(List<JournalEntry> entries, Map<String, Double> typed) {
		return Learner.learn(new Learner.Input(List.of(new SessionSummary(1, entries)), e -> null, e -> 100_000.0, typed, 0, TextPatterns.defaults(), null,
				null, entries, 5), DATA);
	}

	// 11 on jasper = 10,435 to 11,429 (your-numbers-design.md 4.4)
	@Test
	void jasperAloneLeavesTopazAndBp7Open() {
		List<JournalEntry> entries = new ArrayList<>();
		for (int i = 0; i < 5; i++) entries.add(jasper(i * 1_000_000L));
		YourNumbers numbers = newest(entries, Map.of());
		assertEquals(120_000 / 11.5, numbers.speed().low(), 1e-6);
		assertEquals(120_000 / 10.5, numbers.speed().high(), 1e-6);
		assertEquals(new YourNumbers.Open(9, 10), numbers.open(NumberId.TICKS_3500));
		assertEquals(10, numbers.get(NumberId.TICKS_3500));
		assertEquals(new YourNumbers.Open(8, 9), numbers.open(NumberId.TICKS_3000));
		assertEquals(8, numbers.get(NumberId.TICKS_3000));
		assertNull(numbers.open(NumberId.TICKS_2500));
		assertEquals(7, numbers.get(NumberId.TICKS_2500));
		assertNull(numbers.open(NumberId.TICKS_4000), "tracked");
	}

	// nick 12-03: 10,588 to 11,429, the old middle of 5 flipped topaz between 9 and 10
	@Test
	void jasperAndBp7KeepTopazSteady() {
		List<JournalEntry> bp9 = List.of(jasper(0), jasper(1_000_000L), jasper(2_000_000L), jade(3_000_000L, 8), jade(4_000_000L, 8));
		List<JournalEntry> bp7 = List.of(jasper(0), jasper(1_000_000L), jade(2_000_000L, 8), jade(3_000_000L, 8), jade(4_000_000L, 8));
		for (List<JournalEntry> entries : List.of(bp9, bp7)) {
			YourNumbers numbers = newest(entries, Map.of());
			assertEquals(90_000 / 8.5, numbers.speed().low(), 1e-6);
			assertEquals(120_000 / 10.5, numbers.speed().high(), 1e-6);
			assertEquals(Source.TRACKED, numbers.num(NumberId.TICKS_3000).source());
			assertEquals(new YourNumbers.Open(9, 10), numbers.open(NumberId.TICKS_3500));
			assertEquals(10, numbers.get(NumberId.TICKS_3500));
			assertEquals(7, numbers.get(NumberId.TICKS_2500));
			assertNull(numbers.open(NumberId.TICKS_2500));
		}
	}

	// 6 on bp7 = 13,846 to 16,364, no overlap w/ jasper 11: new gear, the newest shaft says
	@Test
	void rangesThatDontOverlapTakeTheNewestShaft() {
		YourNumbers numbers = newest(List.of(jasper(0), jasper(1_000_000L), jade(2_000_000L, 6)), Map.of());
		assertEquals(90_000 / 6.5, numbers.speed().low(), 1e-6);
		assertEquals(90_000 / 5.5, numbers.speed().high(), 1e-6);
		// 105,000 / 15,105 = 6.95
		assertEquals(7, numbers.get(NumberId.TICKS_3500));
		assertEquals(new YourNumbers.Open(6, 8), numbers.open(NumberId.TICKS_3500));
		assertEquals(11, numbers.get(NumberId.TICKS_4000), "own ticks stay");
	}

	// a bp7 shaft older than the newest 5 counts while it fits them
	@Test
	void anOlderStrengthStaysWhileItFits() {
		List<JournalEntry> entries = new ArrayList<>();
		entries.add(jade(0, 8));
		for (int i = 1; i <= 5; i++) entries.add(jasper(i * 1_000_000L));
		YourNumbers numbers = newest(entries, Map.of());
		assertEquals(Source.TRACKED, numbers.num(NumberId.TICKS_3000).source());
		assertEquals(1, numbers.num(NumberId.TICKS_3000).basis());
		assertEquals(90_000 / 8.5, numbers.speed().low(), 1e-6);
		// old gear: 6 on bp7 doesnt touch 11 on jasper
		entries.set(0, jade(0, 6));
		numbers = newest(entries, Map.of());
		assertEquals(Source.CALCULATED, numbers.num(NumberId.TICKS_3000).source());
		assertEquals(new YourNumbers.Open(8, 9), numbers.open(NumberId.TICKS_3000));
		assertEquals(120_000 / 11.5, numbers.speed().low(), 1e-6);
	}

	@Test
	void aTypedCountNarrowsTheRange() {
		List<JournalEntry> entries = new ArrayList<>();
		for (int i = 0; i < 5; i++) entries.add(jasper(i * 1_000_000L));
		YourNumbers numbers = newest(entries, Map.of("ticks_3000", 8.0));
		assertEquals(Source.SET, numbers.num(NumberId.TICKS_3000).source());
		assertEquals(90_000 / 8.5, numbers.speed().low(), 1e-6);
		assertEquals(120_000 / 10.5, numbers.speed().high(), 1e-6);
		assertEquals(new YourNumbers.Open(9, 10), numbers.open(NumberId.TICKS_3500));
		assertNull(numbers.open(NumberId.TICKS_3000), "typed");
	}

	// a middle like 10.5 covers 10 and 11: 120,000 / 11.5 to 120,000 / 9.5
	@Test
	void aMiddleBetweenCountsCoversBoth() {
		YourNumbers numbers = newest(List.of(ticksShaft(0, "JASP_1", "magenta_stained_glass", 10.5)), Map.of());
		assertEquals(120_000 / 11.5, numbers.speed().low(), 1e-6);
		assertEquals(120_000 / 9.5, numbers.speed().high(), 1e-6);
	}

	// 4 is the floor: no top, the speed 4 says
	@Test
	void fourTicksHasNoTop() {
		YourNumbers numbers = newest(List.of(ticksShaft(0, "RUBY_1", "red_stained_glass", 4)), Map.of());
		assertEquals(75_000 / 4.5, numbers.speed().low(), 1e-6);
		assertEquals(Double.POSITIVE_INFINITY, numbers.speed().high());
		assertEquals(75_000 / 4.0, numbers.speed().num().value(), 1e-6);
		// jasper 7.2 at the bottom, 4 at the top
		assertEquals(new YourNumbers.Open(4, 7), numbers.open(NumberId.TICKS_4000));
	}

	@Test
	void typedWinsAndKeepsTheTracked() {
		List<SessionSummary> sessions = List.of(new SessionSummary(1_000_000_000L, skips(1_000_000_000L, 6, 90_000)));
		YourNumbers numbers = learn(sessions, Map.of("spawn", 75.0, "ticks_3000", 6.0));
		assertEquals(Source.SET, numbers.num(NumberId.SPAWN).source());
		assertEquals(75, numbers.get(NumberId.SPAWN));
		assertEquals(90, numbers.num(NumberId.SPAWN).tracked());
		// typed bp7 ticks set the speed: 3000 x 30 / 6 = 15,000, jasper 8
		assertEquals(6, numbers.get(NumberId.TICKS_3000));
		assertEquals(8, numbers.get(NumberId.TICKS_4000));
	}

	@Test
	void typingParses() {
		assertEquals(104, NumberId.SPAWN.parse("1:44"));
		assertEquals(104, NumberId.SPAWN.parse("1m 44s"));
		assertEquals(104, NumberId.SPAWN.parse("104"));
		assertEquals(0.64, NumberId.EFFICIENCY.parse("64%"), 1e-9);
		assertEquals(1_400_000, NumberId.COINS_PER_SPAWN.parse("1.4M"), 1e-6);
		assertEquals(500_000, NumberId.COINS_PER_SPAWN.parse("500k"), 1e-6);
		assertNull(NumberId.EFFICIENCY.parse("150"), "over 100%");
		assertNull(NumberId.TICKS_4000.parse("0"));
		assertNull(NumberId.SPAWN.parse("abc"));
		// a comma w/ 3 digits after = thousands, else the decimal point (review 3.5)
		assertEquals(1_500_000, NumberId.COINS_PER_SPAWN.parse("1,500,000"), 1e-6);
		assertEquals(1_500_000, NumberId.COINS_PER_SPAWN.parse("1,5m"), 1e-6);
		assertEquals(1_500_000, NumberId.COINS_PER_SPAWN.parse("1,500k"), 1e-6);
		assertEquals(10.5, NumberId.TICKS_4000.parse("10,5"), 1e-9);
		assertEquals(0.645, NumberId.EFFICIENCY.parse("64,5%"), 1e-9);
		assertNull(NumberId.TICKS_4000.parse("1,5,2"));
		assertNull(NumberId.TICKS_4000.parse("1,5.2"));
		// a typo cant blow the table up
		assertNull(NumberId.COINS_PER_SPAWN.parse("1e300"));
		assertNull(NumberId.TICKS_4000.parse("1000"));
		// java float syntax isnt a number here
		assertNull(NumberId.TICKS_4000.parse("5d"));
		assertNull(NumberId.SPAWN.parse("2e1"));
		assertNull(NumberId.SPAWN.parse("1:0x1p3"));
		assertNull(NumberId.COINS_PER_SPAWN.parse("5fk"));
		assertEquals("12:50", NumberId.FREEZE.format(770));
		assertEquals("1m 44s", NumberId.SPAWN.format(104));
	}
}
