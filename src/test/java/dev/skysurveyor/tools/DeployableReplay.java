package dev.skysurveyor.tools;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import dev.skysurveyor.deployable.DeployableAlert;
import dev.skysurveyor.deployable.DeployableText;
import dev.skysurveyor.deployable.DeployableTimers;
import dev.skysurveyor.deployable.DeployableTimers.Change;
import dev.skysurveyor.deployable.DeployableTimers.Ended;
import dev.skysurveyor.deployable.DeployableTimers.RanOut;
import dev.skysurveyor.deployable.DeployableTimers.SetAgain;
import dev.skysurveyor.deployable.DeployableTimers.Started;
import dev.skysurveyor.deployable.Deployables;
import dev.skysurveyor.deployable.MinedBlocks;
import dev.skysurveyor.detection.RecordingReplay;
import dev.skysurveyor.detection.ScoreboardParser;
import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.settings.TitleSettings;

// deployable timers over a rec. the recorder logs stands in a 48 block box once a second and the spot every 5 s,
// live sees every stand the client has 4x a second, so own + set again lines can differ a bit
final class DeployableReplay {
	private record Spot(long t, int world, double x, double y, double z) {
	}

	private record Break(long t, String block) {
	}

	// hit lines have no block, the break at that spot after it does. display choice
	private static final long BREAK_AFTER_HIT_MILLIS = 30_000;

	private final DeployableText text = new DeployableText(TextPatterns.defaults(), Deployables.defaults());
	private final DeployableTimers timers = new DeployableTimers(text);
	private final ScoreboardParser scoreboard = new ScoreboardParser(TextPatterns.defaults());
	private final DeployableAlert alert = new DeployableAlert();
	private final Map<Integer, DeployableTimers.Seen> visible = new LinkedHashMap<>();
	private final List<Spot> spots = new ArrayList<>();
	private final Map<String, List<Break>> breaks = new HashMap<>();
	private final Consumer<String> out;
	// held once in this rec = carried, recs dont log the inventory
	private Deployables.Kind carried;
	private int world;
	private int next;
	private boolean inShaft;

	DeployableReplay(List<JsonObject> records, Consumer<String> out) {
		this.out = out;
		int w = 0;
		for (JsonObject record : records) {
			String type = RecordingReplay.type(record);
			if (type.equals("world_change")) w++;
			if (type.equals("block_break")) {
				breaks.computeIfAbsent(spot(record), k -> new ArrayList<>()).add(new Break(RecordingReplay.time(record),
						record.get("block").getAsString()));
			}
			if (type.equals("position")) {
				spots.add(new Spot(RecordingReplay.time(record), w, record.get("x").getAsDouble(), record.get("y").getAsDouble(),
						record.get("z").getAsDouble()));
			}
			if (carried == null && type.equals("held_item") && record.has("item") && record.get("item").isJsonObject()) {
				JsonObject item = record.getAsJsonObject("item");
				if (item.has("lore")) carried = text.item(item.get("name").getAsString(), strings(item.getAsJsonArray("lore")));
			}
		}
	}

	void onHit(JsonObject record, long now, boolean inMines) {
		if (inMines || inShaft) alert.onHit(now, MinedBlocks.defaults().counts(hitBlock(record, now)));
	}

	// null = no break there soon after
	private String hitBlock(JsonObject record, long now) {
		for (Break b : breaks.getOrDefault(spot(record), List.of())) {
			if (b.t() >= now && b.t() - now <= BREAK_AFTER_HIT_MILLIS) return b.block();
		}
		return null;
	}

	private static String spot(JsonObject record) {
		return record.get("x").getAsInt() + "," + record.get("y").getAsInt() + "," + record.get("z").getAsInt();
	}

	// after the tracker saw the record. inShaft = now, the last record's for a world change
	void feed(JsonObject record, String type, long now, boolean inShaftNow) {
		switch (type) {
			case "world_change" -> {
				timers.onWorldChange(now, inShaft);
				alert.onWorldChange();
				visible.clear();
				world++;
			}
			case "chat" -> {
				String legacy = record.get("legacy").getAsString();
				if (text.chat(legacy) != null) out.accept("deployable chat: " + TextPatterns.clean(legacy));
				timers.onChat(now, legacy);
			}
			case "scoreboard" -> timers.onServer(scoreboard.server(strings(record.getAsJsonArray("lines"))));
			case "armor_stand" -> {
				JsonObject stand = record.getAsJsonObject("stand");
				int id = stand.get("id").getAsInt();
				if (stand.has("name")) {
					visible.put(id, new DeployableTimers.Seen(id, stand.get("name").getAsString(), stand.get("x").getAsDouble(),
							stand.get("y").getAsDouble(), stand.get("z").getAsDouble()));
				}
				scan(now);
			}
			case "armor_stand_gone" -> {
				visible.remove(record.get("id").getAsInt());
				scan(now);
			}
			default -> {
			}
		}
		boolean wasInShaft = inShaft;
		inShaft = inShaftNow;
		Deployables.Kind ranOut = null;
		for (Change change : timers.tick(now, inShaft)) {
			if (change instanceof RanOut r) ranOut = r.kind();
			print(change, change instanceof Ended e && e.why() == DeployableTimers.End.LEFT ? wasInShaft : inShaft);
		}
		DeployableAlert.Alert shown = alert.tick(now, inShaft, true, carried, timers.shown(now, inShaft), ranOut);
		if (shown != null) {
			out.accept("deployable alert: " + TextPatterns.clean(DeployableAlert.text(shown, TitleSettings.DEFAULTS).title()) + (shown.sound() ? ", sound" : ""));
		}
	}

	private void scan(long now) {
		Spot spot = spot(now);
		if (spot == null) return;
		timers.onScan(now, List.copyOf(visible.values()), spot.x(), spot.y(), spot.z());
	}

	// between the 5 s samples of this world, straight line. time only goes up
	private Spot spot(long now) {
		while (next < spots.size() && (spots.get(next).world() < world || spots.get(next).t() <= now && spots.get(next).world() == world)) next++;
		Spot before = next > 0 && spots.get(next - 1).world() == world ? spots.get(next - 1) : null;
		Spot after = next < spots.size() && spots.get(next).world() == world ? spots.get(next) : null;
		if (before == null) return after;
		if (after == null || after.t() == before.t()) return before;
		double f = (now - before.t()) / (double) (after.t() - before.t());
		return new Spot(now, world, before.x() + f * (after.x() - before.x()), before.y() + f * (after.y() - before.y()),
				before.z() + f * (after.z() - before.z()));
	}

	// others in the tunnels left out, there are hundreds
	private void print(Change change, boolean shaft) {
		switch (change) {
			case Started s -> {
				if (s.own() || shaft) {
					out.accept("deployable seen: " + s.kind().name() + " " + s.seconds() + "s"
							+ (s.picked() ? ", own, picked up again" : s.own() ? ", own" : ", not own"));
				}
			}
			case SetAgain s -> {
				if (s.own() || shaft) {
					out.accept("deployable set again: " + s.kind().name() + " " + s.seconds() + "s, counted " + Math.round(s.counted() / 1000.0) + "s");
				}
			}
			case Ended e -> {
				if (e.own() || shaft) {
					String why = switch (e.why()) {
						case COUNTDOWN -> "countdown at 0";
						case DESPAWNED -> "despawn line";
						case REPLACED -> "replaced";
						case LEFT -> "left the server";
					};
					out.accept("deployable ended: " + e.kind().name() + (e.own() ? " (own)" : "") + ", " + why);
				}
			}
			case RanOut r -> {
			}
		}
	}

	private static List<String> strings(JsonArray array) {
		List<String> lines = new ArrayList<>();
		if (array != null) for (JsonElement e : array) lines.add(e.getAsString());
		return lines;
	}
}
