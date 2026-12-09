package dev.skysurveyor.settings;

import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

// "journalLayout" in config.json, since 0.28.5-panel.2. ids never rename
// null = never changed, follows the defaults. ids this jar doesnt know stay in
// "right" in a table list: ids after it sit on the right (0.30.0-alpha.2), none = all left
public record JournalLayout(List<String> shafts, List<String> card, List<String> sessions) {
	// campfire out, nick 12-08. money right since 0.30
	public static final List<String> SHAFTS = List.of("number", "shaft", "time", "spawn", "inside", "corpses", "powder", "mined", "eff",
			"right", "coins");
	// panel.1s card
	public static final List<String> CARD = List.of("length", "shafts", "rate", "spawn", "corpses", "powder", "eff", "coins", "coinRate");
	public static final List<String> SESSIONS = List.of("date", "start", "length", "shafts", "spawn", "rate", "powder", "lapis", "right",
			"coins", "coinRate");
	public static final JournalLayout DEFAULTS = new JournalLayout(null, null, null);

	public JournalLayout {
		shafts = kept(shafts, SHAFTS);
		card = kept(card, CARD);
		sessions = kept(sessions, SESSIONS);
	}

	// same as default = not saved, better defaults still reach it
	private static List<String> kept(List<String> list, List<String> defaults) {
		return list == null || list.isEmpty() || list.equals(defaults) ? null : List.copyOf(list);
	}

	public List<String> shaftList() {
		return shafts == null ? SHAFTS : shafts;
	}

	public List<String> cardList() {
		return card == null ? CARD : card;
	}

	public List<String> sessionList() {
		return sessions == null ? SESSIONS : sessions;
	}

	// by hand not gson, weird = default
	static JournalLayout read(JsonElement json) {
		if (!json.isJsonObject()) return null;
		JsonObject layout = json.getAsJsonObject();
		return new JournalLayout(ids(layout.get("shafts")), ids(layout.get("card")), ids(layout.get("sessions")));
	}

	// a double keeps its 1st place
	private static List<String> ids(JsonElement json) {
		if (json == null || !json.isJsonArray()) return null;
		List<String> ids = new ArrayList<>();
		for (JsonElement item : json.getAsJsonArray()) {
			if (!item.isJsonPrimitive() || !item.getAsJsonPrimitive().isString()) continue;
			String id = item.getAsString();
			if (!ids.contains(id)) ids.add(id);
		}
		return ids;
	}

	public JournalLayout withShafts(List<String> value) {
		return new JournalLayout(value, card, sessions);
	}

	public JournalLayout withCard(List<String> value) {
		return new JournalLayout(shafts, value, sessions);
	}

	public JournalLayout withSessions(List<String> value) {
		return new JournalLayout(shafts, card, value);
	}
}
