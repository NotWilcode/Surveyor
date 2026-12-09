package dev.skysurveyor.deployable;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.deployable.DeployableTimers.Change;
import dev.skysurveyor.deployable.DeployableTimers.End;
import dev.skysurveyor.deployable.DeployableTimers.Ended;
import dev.skysurveyor.deployable.DeployableTimers.RanOut;
import dev.skysurveyor.deployable.DeployableTimers.Seen;
import dev.skysurveyor.deployable.DeployableTimers.SetAgain;
import dev.skysurveyor.deployable.DeployableTimers.Shown;
import dev.skysurveyor.deployable.DeployableTimers.Started;
import dev.skysurveyor.detection.TextPatterns;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

// stands + chat from game logs 12-06 21-51 and 11-27 16-57. player spots made up next to them unless said
class DeployableTimersTest {
	private static final String WISP_300 = "§6§lWill-o'-wisp §e300s";
	private static final String REMOVED = "§eYour previous §6Will-o'-wisp §ewas removed!";
	private static final String DESPAWNED = "§cYour Will-o'-wisp despawned.";

	private final DeployableTimers timers = new DeployableTimers(new DeployableText(TextPatterns.defaults(), Deployables.defaults()));
	private final List<Change> changes = new ArrayList<>();

	private static String wisp(int seconds) {
		return "§6§lWill-o'-wisp §e" + seconds + "s";
	}

	private void scan(long now, double px, double py, double pz, Seen... seen) {
		timers.onScan(now, List.of(seen), px, py, pz);
	}

	private void tick(long now, boolean inShaft) {
		changes.addAll(timers.tick(now, inShaft));
	}

	// 12-06 ONYX_1: stands 39527 + 39526 at t=1165999, no chat. player spot from t=1164994, 2 blocks off
	@Test
	void firstPlacementWithoutChat() {
		scan(1_165_999, -174.2, 5.0, -177.1, new Seen(39527, WISP_300, -172.4, 4.0, -176.4), new Seen(39526, "", -172.4, 4.1, -176.4));
		tick(1_165_999, true);
		Started started = (Started) changes.getFirst();
		assertEquals("Will-o'-wisp", started.kind().name());
		assertEquals(300, started.seconds());
		assertTrue(started.own());
		Shown shown = timers.shown(1_165_999, true);
		assertEquals(300_000, shown.millis());
		assertTrue(shown.own());
		assertEquals(250_000, timers.shown(1_215_999, true).millis(), "counts on between scans");
	}

	// 12-06 JASP_1: old stand 68498 at 278s, removed line t=161342, new 68630 at t=161999, old gone then
	@Test
	void replacedWithTheRemovedLine() {
		scan(160_997, -110.0, 8.1, -182.6, new Seen(68498, wisp(278), -133.4, 10.6, -179.1));
		scan(160_997, -152.8, 22.9, -182.8, new Seen(68498, wisp(278), -133.4, 10.6, -179.1));
		tick(160_997, false);
		assertNull(timers.shown(160_997, false), "someone elses in the tunnels");
		assertNotNull(timers.shown(160_997, true), "anyones in a shaft");
		timers.onChat(161_342, REMOVED);
		// 10 blocks off, only the line makes it own
		scan(161_999, -152.8, 22.9, -169.0, new Seen(68630, WISP_300, -151.4, 21.2, -179.6));
		tick(161_999, false);
		Shown shown = timers.shown(161_999, false);
		assertTrue(shown.own());
		assertEquals(300_000, shown.millis());
		assertTrue(changes.stream().noneMatch(c -> c instanceof RanOut));
	}

	@Test
	void standBeforeTheRemovedLine() {
		scan(1_000, 0, 0, 0, new Seen(1, WISP_300, 1, 0, 0));
		scan(5_000, 0, 0, 0, new Seen(1, wisp(296), 1, 0, 0));
		tick(5_000, false);
		assertTrue(timers.shown(5_000, false).own());
		scan(6_000, 50, 0, 0, new Seen(2, WISP_300, 40, 0, 0));
		timers.onChat(6_300, REMOVED);
		tick(6_300, false);
		Shown shown = timers.shown(6_300, false);
		assertTrue(shown.own());
		assertEquals(300_000 - 300, shown.millis(), "the new one");
		assertTrue(changes.contains(new Ended(Deployables.defaults().byName("Will-o'-wisp"), 1, End.REPLACED, true)));
	}

	// 12-02 JADE_1: own 21287 at 9s t=805997, removed line t=806099, new 22227 t=806996. the old one ended on the line
	// and the gap gave "No Will-o'-wisp". 1st sighting made up
	@Test
	void replacedOwnOneCountsTillTheNewOneShows() {
		scan(515_000, -146.0, 26.0, -180.0, new Seen(21287, WISP_300, -148.1, 27.6, -181.4));
		scan(805_997, -137.1, 10.0, -161.3, new Seen(21287, wisp(9), -148.1, 26.3, -181.4));
		tick(805_997, true);
		timers.onChat(806_099, REMOVED);
		tick(806_099, true);
		assertNotNull(timers.shown(806_099, true), "old one till the new shows");
		tick(806_500, true);
		assertNotNull(timers.shown(806_500, true));
		scan(806_996, -137.1, 10.0, -161.3, new Seen(22227, WISP_300, -144.8, 9.6, -154.7));
		tick(806_996, true);
		Shown shown = timers.shown(806_996, true);
		assertTrue(shown.own());
		assertEquals(300_000, shown.millis());
		assertTrue(changes.contains(new Ended(Deployables.defaults().byName("Will-o'-wisp"), 21287, End.REPLACED, true)));
		assertTrue(changes.stream().noneMatch(c -> c instanceof RanOut));
	}

	@Test
	void replacedOwnOneEndsWhenNoNewOneShows() {
		scan(1_000, 0, 0, 0, new Seen(1, WISP_300, 1, 0, 0));
		timers.onChat(100_000, REMOVED);
		tick(103_000, true);
		assertNotNull(timers.shown(103_000, true));
		tick(103_001, true);
		assertNull(timers.shown(103_001, true));
		assertTrue(changes.contains(new Ended(Deployables.defaults().byName("Will-o'-wisp"), 1, End.REPLACED, true)));
		assertTrue(changes.stream().noneMatch(c -> c instanceof RanOut));
	}

	// 12-06 ONYX_1: 39527 at 9s t=1457997, out of view 1458995, back at 1s t=1465997, despawn line t=1466281
	@Test
	void countsThroughAnOutOfViewGapThenDespawns() {
		scan(1_165_999, -174.2, 5.0, -177.1, new Seen(39527, WISP_300, -172.4, 4.0, -176.4));
		tick(1_165_999, true);
		scan(1_457_997, -172.0, 5.0, -170.0, new Seen(39527, wisp(9), -172.4, 4.1, -176.4));
		scan(1_458_995, -120.0, 5.0, -170.0);
		tick(1_458_995, true);
		changes.clear();
		assertEquals(4_002, timers.shown(1_462_995, true).millis(), "9s - 5 s out of view");
		scan(1_465_997, -170.0, 5.0, -170.0, new Seen(39527, wisp(1), -172.4, 4.0, -176.4));
		tick(1_465_997, true);
		SetAgain again = (SetAgain) changes.getFirst();
		assertEquals(1, again.seconds());
		assertEquals(1_000, again.counted(), "counted spot on");
		timers.onChat(1_466_281, DESPAWNED);
		tick(1_466_281, true);
		assertTrue(changes.contains(new Ended(Deployables.defaults().byName("Will-o'-wisp"), 39527, End.DESPAWNED, true)));
		assertTrue(changes.contains(new RanOut(Deployables.defaults().byName("Will-o'-wisp"))));
		assertNull(timers.shown(1_466_281, true));
	}

	@Test
	void countdownAtZeroEndsIt() {
		scan(0, 0, 0, 0, new Seen(1, wisp(3), 1, 0, 0));
		tick(0, true);
		scan(100, 200, 0, 0);
		tick(2_999, true);
		assertNotNull(timers.shown(2_999, true));
		tick(3_000, true);
		assertNull(timers.shown(3_000, true));
		assertTrue(changes.contains(new Ended(Deployables.defaults().byName("Will-o'-wisp"), 1, End.COUNTDOWN, false)));
		assertTrue(changes.contains(new RanOut(Deployables.defaults().byName("Will-o'-wisp"))));
	}

	// 11-27 m218F: 900536 first seen 11 blocks off a second after the last spot
	@Test
	void useKeyMakesItOwnPastNear() {
		Deployables.Kind wisp = Deployables.defaults().byName("Will-o'-wisp");
		timers.onUse(1_516_500, wisp);
		scan(1_516_998, 11, 0, 0, new Seen(900536, WISP_300, 0, 0, 0));
		assertTrue(timers.shown(1_516_998, false).own());
		tick(1_516_998, false);
		scan(1_530_000, 11, 0, 0, new Seen(900537, WISP_300, 0, 0, 0));
		tick(1_530_000, false);
		assertFalse(((Started) changes.getLast()).own(), "too long after the use");
	}

	// 11-26 23-10: the only 600s start in 58 logs
	@Test
	void sixHundredStart() {
		scan(468_995, 1, 0, 0, new Seen(1752081, "§6§lWill-o'-wisp §e600s", 0, 0, 0));
		tick(468_995, false);
		Shown shown = timers.shown(468_995, false);
		assertTrue(shown.own());
		assertEquals(600_000, shown.millis());
	}

	@Test
	void shaftExitEndsItSilently() {
		scan(0, 1, 0, 0, new Seen(1, WISP_300, 0, 0, 0));
		tick(0, true);
		changes.clear();
		timers.onWorldChange(10_000, true);
		tick(10_000, false);
		assertNull(timers.shown(10_000, false));
		assertEquals(List.of(new Ended(Deployables.defaults().byName("Will-o'-wisp"), 1, End.LEFT, true)), changes);
	}

	// 11-27: 546951 fresh at 300 but 47 blocks off, Glacite Lantern 481893 first seen at 287
	@Test
	void othersInTheTunnelsDontCount() {
		scan(1_127_999, 0, 0, 0, new Seen(546951, WISP_300, 46, 5, 10));
		scan(1_293_998, 0, 0, 0, new Seen(481893, "§5Glacite Lantern §e287s", 2, 0, 0));
		tick(1_293_998, false);
		assertNull(timers.shown(1_293_998, false));
		assertTrue(changes.stream().allMatch(c -> c instanceof Started s && !s.own()));
	}

	// 11-27 m10AG: 460060 at 81s, 56 blocks off
	@Test
	void partyWispInAShaftCounts() {
		scan(1_293_998, 0, 0, 0, new Seen(460060, wisp(81), 56, 0, 0));
		tick(1_293_998, true);
		Shown shown = timers.shown(1_293_998, true);
		assertEquals("Will-o'-wisp", shown.kind().name());
		assertFalse(shown.own());
		scan(1_294_999, 0, 0, 0);
		assertEquals(79_999, timers.shown(1_294_999, true).millis(), "out of view still counts");
	}

	@Test
	void lowerLanternOnlyWithin30() {
		scan(0, 0, 0, 0, new Seen(1, "§9Titanium Lantern §e273s", 35, 0, 0));
		tick(0, true);
		assertNull(timers.shown(0, true));
		scan(1_000, 10, 0, 0, new Seen(1, "§9Titanium Lantern §e272s", 35, 0, 0));
		assertEquals("Titanium Lantern", timers.shown(1_000, true).kind().name());
		scan(2_000, 100, 0, 0);
		assertNull(timers.shown(2_000, true), "walked off, its spot stays known");
		scan(3_000, 0, 0, 0, new Seen(2, "§5Glacite Lantern §e242s", 200, 0, 0));
		assertEquals("Glacite Lantern", timers.shown(3_000, true).kind().name(), "glacite counts anywhere");
	}

	@Test
	void ownFirstThenMostLeft() {
		scan(0, 0, 0, 0, new Seen(1, wisp(250), 50, 0, 0), new Seen(2, "§5Glacite Lantern §e100s", 60, 0, 0));
		assertEquals(250_000, timers.shown(0, true).millis());
		scan(1_000, 0, 0, 0, new Seen(3, "§fDwarven Lantern §e300s", 1, 0, 0));
		Shown shown = timers.shown(1_000, true);
		assertEquals("Dwarven Lantern", shown.kind().name());
		assertTrue(shown.own());
	}

	// 11-27 m221R: own 546524 placed t=1117000, back on m221R t=1398999 at 21s, removed t=1402247, new 564076 t=1402999
	@Test
	void pickedUpOnTheSameTunnelServer() {
		timers.onServer("m221R");
		scan(1_117_000, 0, 0, 0, new Seen(546524, WISP_300, 1, 0, 0));
		tick(1_117_000, false);
		timers.onWorldChange(1_241_389, false);
		timers.onServer("m17BU");
		timers.onWorldChange(1_280_422, true);
		timers.onServer("m10AG");
		scan(1_297_001, 0, 0, 0, new Seen(483611, WISP_300, 1, 0, 0));
		timers.onWorldChange(1_387_802, false);
		timers.onServer("m221R");
		changes.clear();
		scan(1_401_001, 400, 0, 0, new Seen(546524, wisp(21), 0, 0, 0));
		tick(1_401_001, false);
		Started back = changes.stream().filter(c -> c instanceof Started s && s.id() == 546524).map(c -> (Started) c).findFirst().orElseThrow();
		assertTrue(back.own() && back.picked());
		assertEquals(21_000, timers.shown(1_401_001, false).millis());
		timers.onChat(1_402_247, REMOVED);
		scan(1_402_999, 400, 0, 0, new Seen(564076, WISP_300, 30, 0, 0));
		tick(1_402_999, false);
		Shown shown = timers.shown(1_402_999, false);
		assertTrue(shown.own());
		assertEquals(300_000, shown.millis());
	}

	// same as above, but the stand loads b4 the scoreboard says the server
	@Test
	void pickedUpWhenTheServerComesLate() {
		timers.onServer("m221R");
		scan(1_117_000, 0, 0, 0, new Seen(546524, WISP_300, 1, 0, 0));
		tick(1_117_000, false);
		timers.onWorldChange(1_241_389, false);
		timers.onWorldChange(1_280_422, true);
		scan(1_401_001, 400, 0, 0, new Seen(546524, wisp(21), 0, 0, 0));
		tick(1_401_001, false);
		assertNull(timers.shown(1_401_001, false), "not known as own yet");
		timers.onServer("m221R");
		assertEquals(21_000, timers.shown(1_401_001, false).millis());
	}

	@Test
	void noPickUpOnAnotherServer() {
		timers.onServer("m221R");
		scan(0, 0, 0, 0, new Seen(7, WISP_300, 1, 0, 0));
		timers.onWorldChange(10_000, false);
		timers.onServer("m34DA");
		scan(11_000, 0, 0, 0, new Seen(7, wisp(289), 40, 0, 0));
		assertNull(timers.shown(11_000, false));
	}
}
