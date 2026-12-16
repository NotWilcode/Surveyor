package dev.skysurveyor.hud;

import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import dev.skysurveyor.OldSaves;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OldHudTest {
	// v1 x/y -> anchors, v2 visibility -> show in (HudTest checks)
	private static final Map<String, Set<String>> CONVERTED = Map.of("boxes[]", Set.of("x", "y", "visibility"));

	@TestFactory
	Stream<DynamicTest> oldLayoutsKeepEveryBoxAndLine() {
		return OldSaves.withFile("hud.json").stream().map(dir -> DynamicTest.dynamicTest(dir.getFileName().toString(), () -> {
			String json = OldSaves.read(dir.resolve("hud.json"));
			JsonObject old = JsonParser.parseString(json).getAsJsonObject();
			HudLayout read = HudLayout.fromJson(json);
			assertEquals(0, read.cutParts(), "caps never cut a real file");
			JsonObject now = JsonParser.parseString(read.toJson()).getAsJsonObject();
			OldSaves.assertKept(old.get("boxes"), now.get("boxes"), "boxes", CONVERTED);
			// moved toast spot, 0.22.0+
			if (old.has("toast")) OldSaves.assertKept(old.get("toast"), now.get("toast"), "toast", CONVERTED);
			// moved title spots, 0.31.0+
			for (String spot : new String[] {"alerts", "entryTitle"}) {
				if (old.has(spot)) OldSaves.assertKept(old.get(spot), now.get(spot), spot, CONVERTED);
			}
		}));
	}

	// else every start makes a needless hud.json backup
	@Test
	void newestLayoutLoadsUnchanged() {
		Path dir = OldSaves.newest("hud.json");
		String json = OldSaves.read(dir.resolve("hud.json"));
		assertEquals(OldSaves.normalizeLineEndings(json), OldSaves.normalizeLineEndings(HudLayout.fromJson(json).toJson()));
	}
}
