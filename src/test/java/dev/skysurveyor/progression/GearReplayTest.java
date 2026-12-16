package dev.skysurveyor.progression;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.progression.Owned.Place;
import dev.skysurveyor.progression.Owned.State;
import dev.skysurveyor.recorder.RecordingFiles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

// a whole game log through the same reads as live: screens, the held item at each block hit, the tab
// nicks 12-01 log (glacial divan's drill in shafts + tunnels, Stats & Equipment, hotm, pets). skipped w/o his logs
class GearReplayTest {
	private static final String LOG = "2026-12-01_11-42-28.jsonl.gz";

	@Test
	void replayNicksLog() throws IOException {
		String logs = System.getProperty("skysurveyor.gameLogs");
		assumeTrue(logs != null && Files.isRegularFile(Path.of(logs, LOG)), "No game logs");
		Upgrades upgrades = Upgrades.defaults();
		GearText text = new GearText(TextPatterns.defaults(), upgrades);
		Gear gear = new Gear();
		// log time, ms from its start
		long end = 0;
		GearText.Slot held = null;
		Place place = null;
		Gear.Pet pet = null;
		int hits = 0;
		List<String> changed = new ArrayList<>();
		try (BufferedReader in = RecordingFiles.open(Path.of(logs, LOG))) {
			String line;
			while ((line = in.readLine()) != null) {
				JsonObject e = JsonParser.parseString(line).getAsJsonObject();
				long at = e.get("t").getAsLong();
				end = Math.max(end, at);
				switch (e.get("type").getAsString()) {
					case "held_item" -> held = e.has("item") && e.get("item").isJsonObject() ? OwnedTest.slot(e.getAsJsonObject("item"), -1) : null;
					case "tablist" -> {
						List<String> tab = new ArrayList<>();
						e.getAsJsonArray("lines").forEach(l -> tab.add(l.getAsString()));
						for (String l : tab) {
							String clean = TextPatterns.clean(l).strip();
							if (clean.equals("Area: Mineshaft")) place = Place.SHAFT;
							else if (clean.equals("Area: Dwarven Mines")) place = Place.TUNNELS;
							else if (clean.startsWith("Area: ")) place = null;
						}
						Gear.Pet p = text.tabPet(tab, at);
						if (p != null) pet = p;
					}
					case "block_hit" -> {
						if (place == null) break;
						hits++;
						// worn armour isnt in game logs, gear_seen lines will have it
						changed.addAll(text.blockHit(gear, place.key, held, List.of(), pet, at));
					}
					case "screen" -> {
						List<GearText.Slot> slots = new ArrayList<>();
						for (JsonElement s : e.getAsJsonArray("slots")) {
							slots.add(OwnedTest.slot(s.getAsJsonObject(), s.getAsJsonObject().get("slot").getAsInt()));
						}
						changed.addAll(text.screen(gear, e.get("title").getAsString(), slots, at));
					}
					default -> {
					}
				}
			}
		}
		System.out.println(hits + " hits, " + changed.size() + " gear_seen: " + changed);
		GearListing.lines(gear, upgrades, end).forEach(l -> System.out.println(TextPatterns.strip(l)));
		// no spam: thousands of hits, a line only when the drill or pet changes. hotm lines are real, he reset + relevelled it that day
		assertTrue(hits > 1000, "hits " + hits);
		List<String> fromHits = changed.stream().filter(k -> k.startsWith("shaft.") || k.startsWith("tunnels.")).toList();
		assertTrue(fromHits.size() < 20, fromHits.toString());
		Gear.Seen shaft = gear.slot("shaft.drill", end);
		Gear.Seen tunnels = gear.slot("tunnels.drill", end);
		assertNotNull(shaft);
		assertNotNull(tunnels);
		assertEquals("DIVAN_DRILL", shaft.item().id());
		assertEquals("glacial", shaft.item().data().get("modifier").getAsString());
		// one drill in both places
		assertEquals(shaft.item().data().get("uuid"), tunnels.item().data().get("uuid"));
		Owned owned = Owned.of(upgrades, gear);
		assertEquals(State.HAS, owned.answer("drill_lapidary", Place.SHAFT, end).state());
		assertEquals(State.HAS, owned.answer("pendant_base", Place.SHAFT, end).state());
		assertEquals(State.HAS, owned.answer("glacite_golem_claw", Place.SHAFT, end).state());
		assertEquals(State.NONE, owned.answer("glacial_drill", Place.SHAFT, end).state());
		assertTrue(gear.perks(end).size() > 20, "perks " + gear.perks(end).size());
		assertNotNull(gear.activePet("shaft", end));
	}
}
