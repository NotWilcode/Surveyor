package dev.skysurveyor.badges;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

// badges.json: who has which role. roles + icons live in Role
public final class BadgeList {
	public static final BadgeList EMPTY = new BadgeList("", List.of());
	// a minecraft name
	static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{1,16}");

	public record Holder(UUID uuid, String name, List<Role> roles, String note) {
	}

	// yyyy-mm-dd, "" = unknown. newest of cache + built-in wins offline
	private final String updated;
	private final List<Holder> holders;
	// lowercase name
	private final Map<String, Holder> byName = new HashMap<>();
	private final Map<UUID, Holder> byUuid = new HashMap<>();

	private BadgeList(String updated, List<Holder> holders) {
		this.updated = updated;
		this.holders = List.copyOf(holders);
		for (Holder holder : this.holders) {
			byName.putIfAbsent(holder.name().toLowerCase(Locale.ROOT), holder);
			byUuid.putIfAbsent(holder.uuid(), holder);
		}
	}

	// throws on a file thats not a list at all, bad entries are skipped
	public static BadgeList parse(String json) {
		JsonObject root = JsonParser.parseString(json).getAsJsonObject();
		JsonArray players = root.getAsJsonArray("players");
		if (players == null) throw new IllegalArgumentException("No players in badges.json");
		List<Holder> holders = new ArrayList<>();
		for (JsonElement element : players) {
			Holder holder = holder(element);
			if (holder != null) holders.add(holder);
		}
		JsonElement updated = root.get("updated");
		return new BadgeList(updated != null && updated.isJsonPrimitive() ? updated.getAsString() : "", holders);
	}

	private static Holder holder(JsonElement element) {
		try {
			JsonObject player = element.getAsJsonObject();
			UUID uuid = UUID.fromString(player.get("uuid").getAsString());
			String name = player.get("name").getAsString();
			if (!NAME.matcher(name).matches()) return null;
			List<Role> roles = new ArrayList<>();
			JsonArray ids = player.getAsJsonArray("roles");
			if (ids != null) {
				for (JsonElement id : ids) {
					Role role = id.isJsonPrimitive() ? Role.of(id.getAsString()) : null;
					// unknown = newer list, skip it
					if (role != null && !roles.contains(role)) roles.add(role);
				}
			}
			if (roles.isEmpty()) return null;
			JsonElement note = player.get("note");
			return new Holder(uuid, name, List.copyOf(roles), note != null && note.isJsonPrimitive() ? note.getAsString() : null);
		} catch (RuntimeException e) {
			return null;
		}
	}

	public String updated() {
		return updated;
	}

	public List<Holder> holders() {
		return holders;
	}

	public boolean isEmpty() {
		return holders.isEmpty();
	}

	// null = no badge
	public Holder byName(String name) {
		return name == null ? null : byName.get(name.toLowerCase(Locale.ROOT));
	}

	// null = no badge
	public Holder byUuid(UUID uuid) {
		return uuid == null ? null : byUuid.get(uuid);
	}
}
