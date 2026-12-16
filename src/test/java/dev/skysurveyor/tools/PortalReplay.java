package dev.skysurveyor.tools;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

import com.google.gson.JsonObject;

import dev.skysurveyor.detection.ShaftEvent;
import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.portal.PortalStands;
import dev.skysurveyor.util.Format;

// portal despawn countdown over a rec. recs mask ur name to You, stands logged once a second
final class PortalReplay {
	private static final String OWN = "You";

	private final PortalStands stands = new PortalStands(TextPatterns.defaults());
	private final Map<Integer, PortalStands.Stand> visible = new LinkedHashMap<>();
	private final Consumer<String> out;
	// due = when the countdown hits 0, null = no own portal up
	private Long due;

	PortalReplay(Consumer<String> out) {
		this.out = out;
	}

	void onEvent(ShaftEvent event, long now) {
		if (event instanceof ShaftEvent.ShaftEntered) stands.onShaftEntered();
		if (event instanceof ShaftEvent.PortalSpawned spawned) stands.onPortalSpawned(now, spawned.foundByYou());
		check(now);
	}

	void feed(JsonObject record, String type, long now) {
		switch (type) {
			case "world_change" -> {
				stands.onWorldChange();
				visible.clear();
			}
			case "armor_stand" -> {
				JsonObject stand = record.getAsJsonObject("stand");
				if (!stand.has("name")) return;
				int id = stand.get("id").getAsInt();
				visible.put(id, new PortalStands.Stand(id, stand.get("name").getAsString(), stand.get("x").getAsDouble(),
						stand.get("y").getAsDouble(), stand.get("z").getAsDouble()));
			}
			case "armor_stand_gone" -> visible.remove(record.get("id").getAsInt());
			default -> {
				return;
			}
		}
		stands.onScan(now, new ArrayList<>(visible.values()));
		check(now);
	}

	boolean ownUp() {
		return due != null;
	}

	private void check(long now) {
		Long left = stands.ownLeft(OWN, now);
		if (left != null && due == null) {
			due = now + left;
			out.accept("portal despawn: own portal up, " + seconds(left) + " left");
		} else if (left == null && due != null) {
			long late = now - due;
			out.accept("portal despawn: own portal gone, " + (late >= 0 ? seconds(late) + " after" : seconds(-late) + " before")
					+ " the countdown hit 0");
			due = null;
		}
	}

	private static String seconds(long millis) {
		return Format.decimal(millis / 1000.0) + " s";
	}
}
