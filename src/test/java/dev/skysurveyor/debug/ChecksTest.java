package dev.skysurveyor.debug;

import java.util.List;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.debug.Checks.Check;
import dev.skysurveyor.debug.Checks.Input;
import dev.skysurveyor.debug.Checks.Status;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ChecksTest {
	// a player w/ everything set up, 30 min into a game
	private static final Input FINE = new Input(30 * 60_000L, true, true, 4, 4, 600, 20 * 60_000L, 40, 2, 0, 34_000L, 750_000L, null, 0, 0,
			null, 0, 0, true, null, true);

	@Test
	void allFine() {
		List<Check> checks = Checks.run(FINE);
		assertEquals(List.of(), checks.stream().filter(c -> c.status() != Status.OK).toList());
		assertNull(Checks.worst(checks));
		assertEquals(List.of("ok Prices, Calculator, SkyBlock seen, Corpse list in the tab list, Area in the tab list, Sacks messages, Game text, "
				+ "Data files, Errors, Recording"), Checks.lines(checks));
	}

	@Test
	void justStartedIsWaitingNotBroken() {
		Input fresh = new Input(5_000L, false, false, 0, 0, 0, 0, 0, 0, 0, -1, -1, null, 0, 0, null, 0, 0, true, null, false);
		List<Check> checks = Checks.run(fresh);
		assertNull(Checks.worst(checks));
		assertEquals(Status.WAIT, status(checks, "prices"));
		assertEquals(Status.WAIT, status(checks, "skyblock"));
		assertEquals(Status.WAIT, status(checks, "corpses"));
		assertEquals(Status.WAIT, status(checks, "sacks"));
		assertEquals(Status.WAIT, status(checks, "calculator"));
	}

	@Test
	void setupProblemsAreBad() {
		// shafts w/o corpse lines, mining w/o sacks, no area line
		Input broken = new Input(30 * 60_000L, true, false, 3, 0, 400, 10 * 60_000L, 0, 0, 0, 34_000L, 750_000L, null, 0, 0, null, 0, 0, true,
				null, true);
		List<Check> checks = Checks.run(broken);
		assertEquals(Status.BAD, status(checks, "corpses"));
		assertEquals("No Frozen Corpses lines in 3 shafts", line(checks, "corpses"));
		assertEquals(Status.BAD, status(checks, "area"));
		assertEquals(Status.BAD, status(checks, "sacks"));
		assertEquals("None after 400 blocks", line(checks, "sacks"));
		assertEquals(Status.BAD, Checks.worst(checks));
	}

	@Test
	void oldPricesThenWarningsSortedFirst() {
		Input in = new Input(3 * 60 * 60_000L, true, true, 4, 4, 600, 20 * 60_000L, 40, 12, 1, 3 * 60 * 60_000L, 750_000L,
				"Bazaar prices failed: ConnectException", 3, 2, null, 5, 2, false, "Starting values until yours are in: 1 of 5 mined shafts", true);
		List<Check> checks = Checks.run(in);
		assertEquals("Bazaar not fetched for 3h 00m, Bazaar prices failed: ConnectException", line(checks, "prices"));
		assertEquals("12 lines not understood, 1 overrides", line(checks, "text"));
		assertEquals(Status.WARN, status(checks, "recording"));
		List<String> lines = Checks.lines(checks);
		assertEquals("!! Prices: Bazaar not fetched for 3h 00m, Bazaar prices failed: ConnectException", lines.getFirst());
		assertEquals("!  Calculator: Starting values until yours are in: 1 of 5 mined shafts", lines.get(1));
		assertEquals("ok SkyBlock seen, Corpse list in the tab list, Area in the tab list, Sacks messages", lines.getLast());
	}

	private static Status status(List<Check> checks, String id) {
		return checks.stream().filter(c -> c.id().equals(id)).findFirst().orElseThrow().status();
	}

	private static String line(List<Check> checks, String id) {
		return checks.stream().filter(c -> c.id().equals(id)).findFirst().orElseThrow().line();
	}
}
