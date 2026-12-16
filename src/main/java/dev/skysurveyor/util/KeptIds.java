package dev.skysurveyor.util;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

// ids in a json list under one key, other keys kept on save. excluded.json + archived.json
// immutable so any thread reads it
public final class KeptIds {
	private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

	private final String key;
	private final Set<Long> ids;
	// unknown keys, kept on save
	private final JsonObject rest;

	private KeptIds(String key, Set<Long> ids, JsonObject rest) {
		this.key = key;
		this.ids = ids;
		this.rest = rest;
	}

	public static KeptIds none(String key) {
		return new KeptIds(key, Set.of(), new JsonObject());
	}

	public boolean has(long id) {
		return ids.contains(id);
	}

	public boolean isEmpty() {
		return ids.isEmpty();
	}

	public Set<Long> ids() {
		return ids;
	}

	public KeptIds with(Collection<Long> added) {
		Set<Long> now = new LinkedHashSet<>(ids);
		now.addAll(added);
		return copy(now);
	}

	public KeptIds without(Collection<Long> removed) {
		Set<Long> now = new LinkedHashSet<>(ids);
		now.removeAll(removed);
		return copy(now);
	}

	public KeptIds toggle(long id) {
		Set<Long> now = new LinkedHashSet<>(ids);
		if (!now.remove(id)) now.add(id);
		return copy(now);
	}

	private KeptIds copy(Set<Long> now) {
		return new KeptIds(key, Collections.unmodifiableSet(now), rest);
	}

	// throws on a broken file, null = json null. odd items in the list skipped
	public static KeptIds fromJson(String key, String text) {
		JsonElement parsed = JsonParser.parseString(text);
		if (parsed == null || parsed.isJsonNull()) return null;
		if (!parsed.isJsonObject()) throw new JsonParseException("not an object");
		JsonObject json = parsed.getAsJsonObject().deepCopy();
		JsonElement list = json.remove(key);
		// no list there = broken, moved aside instead of saved over
		if (list != null && !list.isJsonArray()) throw new JsonParseException(key + " is not a list");
		Set<Long> ids = new LinkedHashSet<>();
		if (list != null && list.isJsonArray()) {
			for (JsonElement item : list.getAsJsonArray()) {
				if (item.isJsonPrimitive() && item.getAsJsonPrimitive().isNumber()) ids.add(item.getAsLong());
			}
		}
		return new KeptIds(key, Collections.unmodifiableSet(ids), json);
	}

	// list first, then the kept keys
	public String toJson() {
		JsonObject json = new JsonObject();
		JsonArray list = new JsonArray();
		for (long id : ids) list.add(id);
		json.add(key, list);
		for (String other : rest.keySet()) json.add(other, rest.get(other).deepCopy());
		return GSON.toJson(json);
	}
}
