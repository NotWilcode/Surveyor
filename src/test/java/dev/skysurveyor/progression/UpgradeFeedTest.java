package dev.skysurveyor.progression;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.concurrent.atomic.AtomicInteger;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

// upgrade data from main (progression-rework-design.md s4). no network: the source is a stub
class UpgradeFeedTest {
	private static final long NOW = 1_800_000_000_000L;
	private static final Upgrades JAR = Upgrades.defaults();

	@AfterEach
	void backToTheJars() {
		Upgrades.reset();
	}

	private static JsonObject jar() throws IOException {
		try (var in = Upgrades.class.getResourceAsStream("/skysurveyor/upgrades.json")) {
			return JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
		}
	}

	// the jars file as a later one: a new built stamp, the pendant worth 11 cold res
	private static String later(String built) throws IOException {
		JsonObject root = jar();
		root.addProperty("built", built);
		for (var e : root.getAsJsonArray("upgrades")) {
			JsonObject u = e.getAsJsonObject();
			if (!u.get("id").getAsString().equals("pendant_base")) continue;
			u.getAsJsonArray("tiers").get(2).getAsJsonObject().getAsJsonObject("stats").addProperty("cold_resistance", 11);
		}
		return root.toString();
	}

	private static double pendant(Upgrades all) {
		return all.get("pendant_base").tiers().get(2).stats().get("cold_resistance");
	}

	@Test
	void theJarsFileIsStamped() throws IOException {
		assertEquals(Upgrades.FORMAT, jar().get("format").getAsInt());
		assertTrue(JAR.built().matches("\\d{4}-\\d\\d-\\d\\dT\\d\\d:\\d\\d"), JAR.built());
		assertSame(JAR, Upgrades.current());
		assertTrue(UpgradeFeed.SOURCE.toString().endsWith("/main/data/upgrades-3.json"));
	}

	// a file written for a later jar: what this one cant read is skipped, the rest counts
	@Test
	void looseSkipsWhatItCantRead() throws IOException {
		JsonObject root = jar();
		root.addProperty("a_new_key", true);
		JsonArray upgrades = root.getAsJsonArray("upgrades");
		// a key on an upgrade this jar doesnt know: still read
		upgrades.get(0).getAsJsonObject().addProperty("a_new_flag", true);
		String kept = upgrades.get(0).getAsJsonObject().get("id").getAsString();
		// a stat this jar has no rule for: that upgrade is left out, a gain from part of it would be wrong
		JsonObject odd = upgrades.get(1).getAsJsonObject();
		String dropped = odd.get("id").getAsString();
		odd.getAsJsonArray("tiers").get(0).getAsJsonObject().getAsJsonObject("stats").addProperty("a_new_stat", 5);
		// a rule it cant read goes, and the row that carries its level w/ it
		root.getAsJsonArray("rules").get(0).getAsJsonObject().addProperty("of", "a_new_stat");
		String json = root.toString();
		assertThrows(IllegalArgumentException.class, () -> Upgrades.parse(json));
		Upgrades loose = Upgrades.parseLoose(json);
		assertEquals(JAR.list().size() - 2, loose.list().size());
		assertNotNull(loose.get(kept));
		assertNull(loose.get(dropped));
		assertTrue(loose.rules().isEmpty());
		assertNull(loose.get("attr_freezing_spread"));
		assertEquals(JAR.uses().size(), loose.uses().size());
		assertEquals(JAR.perks().size(), loose.perks().size());
	}

	@Test
	void anotherFormatOrNoNumbersIsRefused() throws IOException {
		JsonObject two = jar();
		two.addProperty("format", Upgrades.FORMAT + 1);
		assertThrows(IllegalArgumentException.class, () -> Upgrades.parseLoose(two.toString()));
		JsonObject bare = jar();
		bare.getAsJsonObject("numbers").remove("base_drops");
		assertThrows(RuntimeException.class, () -> Upgrades.parseLoose(bare.toString()));
		JsonObject nan = jar();
		nan.getAsJsonArray("upgrades").get(0).getAsJsonObject().getAsJsonArray("tiers").get(0).getAsJsonObject().getAsJsonObject("stats")
				.addProperty("mining_fortune", Double.NaN);
		assertEquals(JAR.list().size() - 1, Upgrades.parseLoose(nan.toString()).list().size());
		assertThrows(RuntimeException.class, () -> Upgrades.parseLoose("not json"));
	}

	@Test
	void aNewerFileFromMainIsUsedAndCached(@TempDir Path dir) throws IOException {
		Path cache = dir.resolve(UpgradeFeed.CACHE);
		String main = later("2099-01-01T00:00");
		AtomicInteger asked = new AtomicInteger();
		UpgradeFeed.Source source = () -> {
			asked.incrementAndGet();
			return main;
		};
		assertTrue(UpgradeFeed.load(cache, source, NOW));
		assertEquals(11, pendant(Upgrades.current()));
		assertEquals(10, pendant(JAR));
		assertEquals(main, Files.readString(cache));
		assertEquals(1, asked.get());
		// next start, the same day: the cache, main isnt asked
		Upgrades.reset();
		Files.setLastModifiedTime(cache, FileTime.fromMillis(NOW));
		assertTrue(UpgradeFeed.load(cache, source, NOW + 3_600_000));
		assertEquals(11, pendant(Upgrades.current()));
		assertEquals(1, asked.get());
		// a day on: asked again, nothing newer
		assertFalse(UpgradeFeed.load(cache, source, NOW + UpgradeFeed.EVERY_MILLIS + 1));
		assertEquals(2, asked.get());
		assertEquals(11, pendant(Upgrades.current()));
	}

	// main rolled back: the newer cache stays, only its age moves
	@Test
	void anOlderAnswerKeepsANewerCache(@TempDir Path dir) throws IOException {
		Path cache = dir.resolve(UpgradeFeed.CACHE);
		String newest = later("2099-01-01T00:00");
		assertTrue(UpgradeFeed.load(cache, () -> newest, NOW));
		Files.setLastModifiedTime(cache, FileTime.fromMillis(NOW));
		assertFalse(UpgradeFeed.load(cache, () -> later("2098-01-01T00:00"), NOW + UpgradeFeed.EVERY_MILLIS + 1));
		assertEquals(newest, Files.readString(cache));
		assertTrue(Files.getLastModifiedTime(cache).toMillis() > NOW);
		assertEquals(11, pendant(Upgrades.current()));
	}

	// an alpha b4 its release: mains file is older than the jars
	@Test
	void anOlderFileIsNeverUsed(@TempDir Path dir) throws IOException {
		Path cache = dir.resolve(UpgradeFeed.CACHE);
		String old = later("2020-01-01T00:00");
		assertFalse(UpgradeFeed.load(cache, () -> old, NOW));
		assertSame(JAR, Upgrades.current());
		// kept anyway: its age says when main was asked
		assertTrue(Files.exists(cache));
		assertFalse(UpgradeFeed.load(cache, () -> {
			throw new AssertionError("asked twice a day");
		}, Files.getLastModifiedTime(cache).toMillis() + 1000));
		assertSame(JAR, Upgrades.current());
	}

	@Test
	void noFileOnMainOrABrokenOneKeepsTheJars(@TempDir Path dir) throws IOException {
		Path cache = dir.resolve(UpgradeFeed.CACHE);
		assertFalse(UpgradeFeed.load(cache, () -> {
			throw new IOException("HTTP 404");
		}, NOW));
		assertFalse(Files.exists(cache));
		assertFalse(UpgradeFeed.load(cache, () -> "<html>", NOW));
		assertFalse(UpgradeFeed.load(cache, () -> "x".repeat(UpgradeFeed.MAX_CHARS + 1), NOW));
		assertFalse(Files.exists(cache));
		assertSame(JAR, Upgrades.current());
		// a broken cache is skipped and main asked
		Files.writeString(cache, "{");
		Files.setLastModifiedTime(cache, FileTime.fromMillis(NOW));
		assertTrue(UpgradeFeed.load(cache, () -> later("2099-01-01T00:00"), NOW + 1));
		assertEquals(11, pendant(Upgrades.current()));
	}
}
