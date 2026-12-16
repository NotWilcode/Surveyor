package dev.skysurveyor.debug;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.skysurveyor.util.Guard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CrashPickupTest {
	// shape of a 26.2 client crash report, cut + made up
	private static final String REPORT = """
			---- Minecraft Crash Report ----
			// Who set us up the TNT?

			Time: 2026-12-04 10:00:00
			Description: Ticking screen

			java.lang.IllegalStateException: boom
				at net.minecraft.client.gui.screens.Screen.tick(Screen.java:1)
				at net.minecraft.client.Minecraft.handler$zza000$skysurveyor$onTick(Minecraft.java:2)
				at net.minecraft.client.Minecraft.tick(Minecraft.java:3)

			A detailed walkthrough of the error, its code path and all known details is as follows:
			""";

	@Test
	void picksUpACrashSinceTheLastStart(@TempDir Path game) throws IOException {
		Path data = game.resolve("skysurveyor");
		Path crashes = game.resolve("crash-reports");
		Files.createDirectories(crashes);
		// 1st start w/ this: nothing to compare against
		assertNull(CrashPickup.check(data, game, 1_000_000));
		Path old = crashes.resolve("crash-2026-12-01_10.00.00-client.txt");
		Files.writeString(old, REPORT);
		Files.setLastModifiedTime(old, FileTime.fromMillis(500_000));
		assertNull(CrashPickup.check(data, game, 2_000_000), "older than the last start");
		Path fresh = crashes.resolve("crash-2026-12-04_10.00.00-client.txt");
		Files.writeString(fresh, REPORT);
		Files.setLastModifiedTime(fresh, FileTime.fromMillis(2_500_000));
		CrashPickup.Crash crash = CrashPickup.check(data, game, 3_000_000);
		assertEquals(fresh, crash.file());
		assertTrue(crash.ours(), "our mixin in a frame");
		assertEquals("Ticking screen", crash.description());
		assertEquals("java.lang.IllegalStateException: boom", crash.stack().getFirst());
		assertEquals(4, crash.stack().size());
		assertEquals("The game crashed last time (crash-2026-12-04_10.00.00-client.txt), Surveyor is in its stack", crash.line());
		// next start: shown once
		assertNull(CrashPickup.check(data, game, 4_000_000));
	}

	@Test
	void notOurs() {
		CrashPickup.Crash crash = CrashPickup.parse(Path.of("crash.txt"), REPORT.replace("handler$zza000$skysurveyor$onTick", "tick"));
		assertFalse(crash.ours());
		assertTrue(crash.line().endsWith("Surveyor isn't in its stack"));
	}

	@Test
	void errorNoticeOncePerStart() {
		ErrorNotice notice = new ErrorNotice();
		assertNull(notice.take());
		notice.onFailure(new Guard.Failure("hud render", 1, "java.lang.NullPointerException", "x", java.util.List.of()));
		notice.onFailure(new Guard.Failure("journal tick", 1, "java.lang.IllegalStateException", "y", java.util.List.of()));
		assertEquals("§b[Surveyor] §7Something went wrong (hud render). Your journal is safe. §f/sv report §7makes a report you can send.", notice.take());
		assertNull(notice.take());
	}
}
