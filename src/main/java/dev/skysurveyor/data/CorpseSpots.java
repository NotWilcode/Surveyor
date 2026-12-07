package dev.skysurveyor.data;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import dev.skysurveyor.util.Resources;

// Corpse candidate locations, keyed by scoreboard shaft ID.
public final class CorpseSpots {
	private static final String RESOURCE = "/skysurveyor/corpse_waypoints/";
	private static final Pattern LAYOUT_FILE = Pattern.compile("^([A-Za-z]+)(\\d+)\\.json$", Pattern.CASE_INSENSITIVE);

	private static CorpseSpots defaults;

	public record Spot(int x, int y, int z) {
	}

	private final Map<String, List<Spot>> byShaft;

	private CorpseSpots(Map<String, List<Spot>> byShaft) {
		this.byShaft = Map.copyOf(byShaft);
	}

	public static synchronized CorpseSpots defaults() {
		if (defaults == null) defaults = load();
		return defaults;
	}

	public List<Spot> get(String shaftId) {
		return shaftId == null ? List.of() : byShaft.getOrDefault(shaftId, List.of());
	}

	private static CorpseSpots load() {
		List<String> files = Resources.lines(RESOURCE + "index.json");
		if (files == null) throw new IllegalStateException("Missing " + RESOURCE + "index.json");

		JsonElement index = JsonParser.parseString(String.join("\n", files));
		if (!index.isJsonArray()) throw new IllegalStateException("Invalid corpse waypoint index");

		Map<String, List<Spot>> byShaft = new HashMap<>();
		for (JsonElement entry : index.getAsJsonArray()) {
			if (!entry.isJsonPrimitive() || !entry.getAsJsonPrimitive().isString()) {
				throw new IllegalStateException("Invalid filename in corpse waypoint index");
			}
			String filename = entry.getAsString();
			if (filename.contains("/") || filename.contains("\\") || !filename.endsWith(".json")) {
				throw new IllegalStateException("Invalid corpse waypoint filename: " + filename);
			}
			String shaftId = shaftId(filename);
			if (shaftId == null) throw new IllegalStateException("Unknown corpse waypoint filename: " + filename);

			String content = readResource(filename);
			List<Spot> spots;
			if (content.isBlank()) {
				spots = List.of();
			} else {
				JsonElement waypoints = JsonParser.parseString(content);
				if (!waypoints.isJsonArray()) throw new IllegalStateException("Invalid corpse waypoint file: " + filename);
				spots = new ArrayList<>();
				for (JsonElement waypoint : waypoints.getAsJsonArray()) spots.add(spot(waypoint, filename));
			}
			if (byShaft.putIfAbsent(shaftId, List.copyOf(spots)) != null) {
				throw new IllegalStateException("Duplicate corpse waypoint layout: " + shaftId);
			}
		}
		return new CorpseSpots(byShaft);
	}

	private static String readResource(String filename) {
		String path = RESOURCE + filename;
		try (InputStream stream = CorpseSpots.class.getResourceAsStream(path)) {
			if (stream == null) throw new IllegalStateException("Missing " + path);
			return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
		} catch (IOException e) {
			throw new UncheckedIOException("Could not read " + path, e);
		}
	}

	private static Spot spot(JsonElement element, String filename) {
		if (!element.isJsonObject()) throw new IllegalStateException("Invalid waypoint in " + filename);
		JsonObject waypoint = element.getAsJsonObject();
		return new Spot(coordinate(waypoint, "x", filename), coordinate(waypoint, "y", filename),
				coordinate(waypoint, "z", filename));
	}

	private static int coordinate(JsonObject waypoint, String key, String filename) {
		JsonElement value = waypoint.get(key);
		if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
			throw new IllegalStateException("Missing numeric " + key + " coordinate in " + filename);
		}
		return value.getAsInt();
	}

	private static String shaftId(String filename) {
		if (filename.equalsIgnoreCase("Crystal.json")) return "JASP_C";
		Matcher matcher = LAYOUT_FILE.matcher(filename);
		if (!matcher.matches()) return null;

		String name = matcher.group(1);
		String code = switch (name.toLowerCase(Locale.ROOT)) {
			// These resource names predate Surveyor's display names.
			case "fairy" -> "FAIR";
			case "little" -> "LITT";
			default -> codeForName(name);
		};
		return code == null ? null : code + "_" + matcher.group(2);
	}

	private static String codeForName(String name) {
		ShaftNames shaftNames = ShaftNames.defaults();
		for (String code : shaftNames.codes()) {
			if (shaftNames.name(code).equalsIgnoreCase(name)) return code;
		}
		return null;
	}
}
