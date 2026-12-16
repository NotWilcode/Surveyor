package dev.skysurveyor.report;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import dev.skysurveyor.recorder.NameMask;

// every string in a report goes through here. names -> You/PlayerN, no uuids, no home folder name
public final class Scrub {
	private static final Pattern UUID = Pattern.compile("(?i)(?<![0-9a-f])(?:[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}|[0-9a-f]{32})(?![0-9a-f])");
	// /home/x/, /Users/x/, /run/media/x/, /media/x/, C:\Users\x\ (also w/ / and escaped \\). names can have spaces
	private static final Pattern HOME = Pattern.compile(
			"(?i)(/home/|/Users/|/run/media/|/media/|[A-Z]:(?:\\\\\\\\|\\\\|/)Users(?:\\\\\\\\|\\\\|/))[^/\\\\\"\\r\\n]+");
	private static final Pattern ENTITY_NAME = Pattern.compile("\\['([A-Za-z0-9_]{3,16})'/");
	private static final Gson GSON = ReportParts.GSON;

	private final NameMask names;

	public Scrub(NameMask names) {
		this.names = names;
	}

	// ranked names in text lines, before any of them is scrubbed
	public void learn(List<String> lines) {
		lines.forEach(names::learn);
	}

	// crash report players: RemotePlayer['Name'/id, ...]. not online now, so unknown
	public void learnPlayers(String text) {
		List<String> found = new ArrayList<>();
		Matcher matcher = ENTITY_NAME.matcher(text);
		while (matcher.find()) found.add(matcher.group(1));
		names.update(null, found);
	}

	public String line(String text) {
		if (text == null) return null;
		return plain(names.apply(text));
	}

	// a player named like a json key cant break the json
	private static String plain(String text) {
		String out = UUID.matcher(text).replaceAll("[uuid]");
		return HOME.matcher(out).replaceAll("$1<name>");
	}

	// keys stay, only string values masked. not json = scrubbed as text
	public String json(String json) {
		JsonElement element;
		try {
			element = JsonParser.parseString(json);
		} catch (RuntimeException e) {
			return line(json);
		}
		if (element.isJsonObject()) {
			JsonObject object = element.getAsJsonObject();
			names.apply(object);
			ownSoundFiles(object);
			return plain(GSON.toJson(object));
		}
		return line(json);
	}

	// uuids as numbers, not [uuid]: keys w/ one stay apart, two drills stay two
	public String numbered(String json) {
		Map<String, String> ids = new LinkedHashMap<>();
		String out = UUID.matcher(json).replaceAll(m -> ids.computeIfAbsent(m.group().toLowerCase(Locale.ROOT), id -> "item-" + (ids.size() + 1)));
		return json(out);
	}

	// config.json: own .ogg names are the players own words
	private static void ownSoundFiles(JsonObject object) {
		if (!(object.get("sounds") instanceof JsonObject sounds)) return;
		for (String key : List.copyOf(sounds.keySet())) {
			JsonElement value = sounds.get(key);
			if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString() && value.getAsString().startsWith("file:")) {
				sounds.addProperty(key, "file:(custom)");
			}
		}
	}

	// one json object per line
	public String jsonLines(String lines) {
		StringBuilder out = new StringBuilder();
		for (String line : lines.split("\n")) {
			if (line.isBlank()) continue;
			out.append(json(line)).append('\n');
		}
		return out.toString();
	}
}
