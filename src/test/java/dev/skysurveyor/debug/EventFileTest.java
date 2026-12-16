package dev.skysurveyor.debug;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.skysurveyor.debug.EventLog.Kind;
import dev.skysurveyor.debug.EventLog.Line;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EventFileTest {
	@Test
	void keptOverARestart(@TempDir Path folder) throws Exception {
		EventFile file = new EventFile(folder);
		file.append(new Line(1, Kind.START, "Surveyor 0.28.0 started"));
		file.append(new Line(2, Kind.SETTING, "money.gemTier: \"flawless\" -> \"fine\""));
		Files.writeString(folder.resolve(EventFile.FILE), "not json\n{\"at\":3,\"kind\":\"newer_kind\",\"text\":\"x\"}\n",
				java.nio.file.StandardOpenOption.APPEND);
		file.append(new Line(4, Kind.MARK, "bug: corpse not counted"));
		List<Line> read = new EventFile(folder).load(EventLog.SIZE);
		assertEquals(List.of(new Line(1, Kind.START, "Surveyor 0.28.0 started"), new Line(2, Kind.SETTING, "money.gemTier: \"flawless\" -> \"fine\""),
				new Line(4, Kind.MARK, "bug: corpse not counted")), read);
	}

	@Test
	void oneOlderFileStays(@TempDir Path folder) throws Exception {
		EventFile file = new EventFile(folder);
		int all = EventFile.MAX_LINES * 2 + 10;
		for (int i = 0; i < all; i++) file.append(new Line(i, Kind.EVENT, "line " + i));
		assertTrue(Files.exists(folder.resolve(EventFile.OLD)));
		List<Line> read = new EventFile(folder).load(Integer.MAX_VALUE);
		assertEquals(EventFile.MAX_LINES + 10, read.size());
		assertEquals("line " + (all - 1), read.getLast().text());
		assertEquals(EventLog.SIZE, new EventFile(folder).load(EventLog.SIZE).size());
	}

	@Test
	void loadedLinesComeBeforeNewOnes() {
		EventLog log = new EventLog();
		log.add(100, Kind.START, "now");
		log.load(List.of(new Line(1, Kind.ERROR, "old: java.lang.X at a.B(B.java:1)")), 100);
		assertEquals(List.of("old: java.lang.X at a.B(B.java:1)", "now"), log.lines().stream().map(Line::text).toList());
		assertEquals(100, log.startedAt());
		assertEquals(1, log.lines(Kind.ERROR).size());
	}

	@Test
	void errorLinesLoseTheirMessage() {
		assertEquals("hud tick: java.lang.IllegalStateException at dev.skysurveyor.X.y(X.java:3)",
				DebugInfo.errorLine("hud tick: java.lang.IllegalStateException: For input string: \"Alex\" at dev.skysurveyor.X.y(X.java:3)"));
		assertEquals("hud tick: java.lang.X at a.B(B.java:1)", DebugInfo.errorLine("hud tick: java.lang.X at a.B(B.java:1)"));
	}
}
