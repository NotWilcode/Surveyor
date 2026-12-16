package dev.skysurveyor.report;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.skysurveyor.recorder.NameMask;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReportZipTest {
	// shape of nicks prism latest.log, 12-04
	private static final String LOG = """
			[10:46:50] [main/INFO]: Loading 60 mods:
				- skysurveyor 0.28.0-alpha.57
				- sodium 0.8.1
			[10:47:10] [Render thread/INFO]: Reloading ResourceManager: vanilla, skysurveyor, sodium
			[10:47:13] [Surveyor badges/INFO]: Badge list not fetched (java.io.IOException: HTTP 404), using the built-in one
			[10:47:13] [Render thread/INFO]: Loaded 275 entries from /home/steve/.minecraft/skysurveyor/journal.jsonl
			[10:50:00] [Render thread/INFO]: [CHAT] Steve_42: surveyor is cool
			[10:51:00] [Render thread/INFO]: Sodium did something
			[10:52:00] [Render thread/ERROR]: Error in hud tick, carrying on
			java.lang.IllegalStateException: boom
				at dev.skysurveyor.hud.LiveHud.onTick(LiveHud.java:300)
				at net.minecraft.client.Minecraft.tick(Minecraft.java:1)
			[10:53:00] [Render thread/WARN]: Some other mod failed
			java.lang.RuntimeException: not ours
				at other.Mod.tick(Mod.java:1)
			""";

	@Test
	void logKeepsOurLinesAndStacksOnly() {
		List<String> lines = ReportLog.filter(LOG);
		assertEquals(List.of("[10:47:13] [Surveyor badges/INFO]: Badge list not fetched (java.io.IOException: HTTP 404), using the built-in one",
				"[10:47:13] [Render thread/INFO]: Loaded 275 entries from /home/steve/.minecraft/skysurveyor/journal.jsonl",
				"[10:52:00] [Render thread/ERROR]: Error in hud tick, carrying on", "java.lang.IllegalStateException: boom",
				"\tat dev.skysurveyor.hud.LiveHud.onTick(LiveHud.java:300)", "\tat net.minecraft.client.Minecraft.tick(Minecraft.java:1)"), lines);
	}

	// two drills by uuid have to stay two, the uuids themselves stay home
	@Test
	void gearKeepsItemsApart(@TempDir Path game) throws IOException {
		Path data = game.resolve("skysurveyor");
		Files.createDirectories(data);
		String a = "11111111-2222-3333-4444-555555555555";
		String b = "aaaaaaaa-2222-3333-4444-555555555555";
		Files.writeString(data.resolve("progression.json"), "{\"slots\":{\"drill.inventory." + a + "\":{\"uuid\":\"" + a + "\"},\"drill.inventory." + b
				+ "\":{\"uuid\":\"" + b + "\"}}}");
		Files.writeString(data.resolve("consumables.jsonl"), "{\"at\":1}\n");
		Files.writeString(data.resolve("sales.jsonl"), "{\"at\":2}\n");
		Files.writeString(data.resolve("xp.jsonl"), "{\"at\":3}\n");
		Map<String, String> files = read(ReportZip.write(data, game, "r", "text", null, new Scrub(NameMask.defaults()), List.of(), null, true));
		assertEquals("{\"slots\":{\"drill.inventory.item-1\":{\"uuid\":\"item-1\"},\"drill.inventory.item-2\":{\"uuid\":\"item-2\"}}}", files.get("progression.json"));
		assertTrue(files.keySet().containsAll(List.of("consumables.jsonl", "sales.jsonl", "xp.jsonl")));
		// gear switch off: not the file, not its backup
		Files.writeString(data.resolve("progression.json.1.bad"), "{}");
		Set<String> off = read(ReportZip.write(data, game, "r", "text", null, new Scrub(NameMask.defaults()), List.of(), null, false)).keySet();
		assertTrue(off.stream().noneMatch(f -> f.startsWith("progression.json")), off.toString());
	}

	@Test
	void longStacksAreCut() {
		StringBuilder log = new StringBuilder("[10:52:00] [Render thread/ERROR]: Error in x, carrying on\n");
		for (int i = 0; i < 100; i++) log.append("\tat dev.skysurveyor.A.b(A.java:").append(i).append(")\n");
		List<String> lines = ReportLog.filter(log.toString());
		assertEquals(ReportLog.MAX_STACK + 2, lines.size());
		assertEquals("\t... 70 more", lines.getLast());
	}

	@Test
	void zipHoldsTheFilesScrubbed(@TempDir Path game) throws IOException {
		Path data = game.resolve("skysurveyor");
		Files.createDirectories(data);
		Files.createDirectories(game.resolve("logs"));
		Files.writeString(data.resolve("journal.jsonl"), "{\"shaftId\":\"JADE_1\",\"note\":\"Steve_42\"}\n{\"shaftId\":\"TOPA_1\"}\n");
		Files.writeString(data.resolve("hud.json"), "{\"boxes\":[{\"title\":\"Steve_42 coins\"}]}");
		Files.writeString(data.resolve("hud.json.2026-12-01_10-00-00.old"), "{\"old\":true}");
		Files.writeString(data.resolve("prices.json"), "{\"bazaar\":{}}");
		Files.writeString(game.resolve("logs").resolve("latest.log"), LOG);
		NameMask mask = NameMask.defaults();
		mask.update("Steve_42", List.of());
		Path crash = game.resolve("crash-reports").resolve("crash-2026-12-04_10.00.00-client.txt");
		Files.createDirectories(crash.getParent());
		Files.writeString(crash, "Description: Ticking\n\tat dev.skysurveyor.X(/home/steve/mods/a.jar)\n");
		Path zip = ReportZip.write(data, game, "report-2026-12-04_11-00-00-AB12", "the text", "{\"session\":{}}", new Scrub(mask), List.of(), crash, true);
		Map<String, String> files = read(zip);
		assertEquals(List.of("report.txt", "view.json", "journal.jsonl", "hud.json", "hud.json.2026-12-01_10-00-00.old", "prices.json", "log.txt",
				"crash.txt"), List.copyOf(files.keySet()));
		assertEquals("Description: Ticking\n\tat dev.skysurveyor.X(/home/<name>/mods/a.jar)\n", files.get("crash.txt"));
		assertEquals("the text", files.get("report.txt"));
		assertEquals("{\"shaftId\":\"JADE_1\",\"note\":\"You\"}\n{\"shaftId\":\"TOPA_1\"}\n", files.get("journal.jsonl"));
		for (String content : files.values()) {
			assertFalse(content.contains("Steve_42"), content);
			assertFalse(content.contains("/home/steve"), content);
		}
		assertTrue(files.get("log.txt").contains("/home/<name>/.minecraft"));
		assertFalse(Files.exists(data.resolve("reports").resolve("report-2026-12-04_11-00-00-AB12.zip.tmp")));
	}

	@Test
	void newestTwentyStay(@TempDir Path game) throws IOException {
		Path folder = game.resolve("skysurveyor").resolve("reports");
		Files.createDirectories(folder);
		for (int i = 10; i < 40; i++) Files.writeString(folder.resolve("report-2026-11-" + i + "_10-00-00-AAAA.zip"), "x");
		Files.writeString(folder.resolve("notes.txt"), "mine");
		Path keep = folder.resolve("report-2026-11-39_10-00-00-AAAA.zip");
		ReportZip.prune(folder, keep);
		try (var list = Files.list(folder)) {
			List<String> left = list.map(p -> p.getFileName().toString()).sorted().toList();
			assertEquals(ReportZip.KEEP + 1, left.size());
			assertTrue(left.contains("notes.txt"), "only report zips go");
			assertTrue(left.contains("report-2026-11-20_10-00-00-AAAA.zip"));
			assertFalse(left.contains("report-2026-11-19_10-00-00-AAAA.zip"));
		}
	}

	@Test
	void oldAndNewNamesPruneByTime(@TempDir Path game) throws IOException {
		Path folder = game.resolve("skysurveyor").resolve("reports");
		Files.createDirectories(folder);
		for (int i = 10; i < 30; i++) Files.writeString(folder.resolve("report-2026-11-" + i + "_10-00-00-AAAA.zip"), "x");
		Path keep = folder.resolve(ReportZip.PREFIX + "2026-12-01_10-00-00-BBBB.zip");
		Files.writeString(keep, "x");
		ReportZip.prune(folder, keep);
		try (var list = Files.list(folder)) {
			List<String> left = list.map(p -> p.getFileName().toString()).toList();
			assertEquals(ReportZip.KEEP, left.size());
			assertTrue(left.contains(keep.getFileName().toString()));
			assertFalse(left.contains("report-2026-11-10_10-00-00-AAAA.zip"), "oldest goes, not the new name");
		}
	}

	@Test
	void sessionOnlyForSessionKinds() {
		ReportOptions none = ReportOptions.DEFAULTS;
		assertFalse(none.wantsSession(), "not picked = none");
		assertTrue(none.withAbout(ReportOptions.About.WRONG_NUMBER).wantsSession());
		assertTrue(none.withAbout(ReportOptions.About.MISSED).wantsSession());
		assertFalse(none.withAbout(ReportOptions.About.CALCULATOR).wantsSession());
		assertTrue(none.withAbout(ReportOptions.About.HUD).withSession(1_700_000_000_000L).wantsSession(), "picked by hand");
		assertFalse(none.withAbout(ReportOptions.About.WRONG_NUMBER).withSession(ReportOptions.NONE).wantsSession());
	}

	@Test
	void optionsLeaveOutAndCleanTheNote() {
		assertEquals(List.of(ReportOptions.LEFT_OUT), ReportOptions.maybe(false, "PC", List.of("OS: x")).lines());
		assertEquals(List.of("OS: x"), ReportOptions.maybe(true, "PC", List.of("OS: x")).lines());
		assertEquals("corpse not counted", ReportOptions.cleanNote("  corpse\n§cnot counted "));
		assertEquals(ReportOptions.NOTE_MAX, ReportOptions.cleanNote("x".repeat(500)).length());
	}

	private static Map<String, String> read(Path zip) throws IOException {
		Map<String, String> files = new LinkedHashMap<>();
		try (ZipInputStream in = new ZipInputStream(Files.newInputStream(zip))) {
			ZipEntry entry;
			while ((entry = in.getNextEntry()) != null) files.put(entry.getName(), new String(in.readAllBytes(), StandardCharsets.UTF_8));
		}
		return files;
	}
}
