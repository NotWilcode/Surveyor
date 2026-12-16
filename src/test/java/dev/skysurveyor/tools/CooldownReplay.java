package dev.skysurveyor.tools;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import com.google.gson.JsonObject;

import dev.skysurveyor.detection.ShaftEvent;
import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.mining.EntryCooldown;
import dev.skysurveyor.util.Format;

// shaft entry cooldown over a rec, at the default length. clicks only in logs from 0.32 on
final class CooldownReplay {
	private final EntryCooldown cooldown = new EntryCooldown(TextPatterns.defaults(), () -> EntryCooldown.DEFAULT_SECONDS * 1000L);
	private final Consumer<String> out;
	private final BooleanSupplier portalUp;
	private long lastEntry = Long.MIN_VALUE;
	private boolean running;

	CooldownReplay(Consumer<String> out, BooleanSupplier portalUp) {
		this.out = out;
		this.portalUp = portalUp;
	}

	void onEvent(ShaftEvent event, long now) {
		if (event instanceof ShaftEvent.ShaftEntered entered) {
			long at = entered.shaft().enteredAt();
			out.accept("shaft cooldown: " + (running ? "still running, " : "") + "started"
					+ (lastEntry == Long.MIN_VALUE ? "" : ", " + seconds(at - lastEntry) + " after the last entry"));
			cooldown.onEntered(at);
			lastEntry = at;
			running = true;
		}
		if (event instanceof ShaftEvent.PortalSpawned spawned && spawned.foundByYou()) {
			Long left = cooldown.onPortalSpawned(now);
			if (left != null) out.accept("shaft cooldown: title Wait " + EntryCooldown.seconds(left));
		}
	}

	void feed(JsonObject record, String type, long now) {
		switch (type) {
			case "chat" -> cooldown.onChat(record.get("legacy").getAsString());
			case "enter_click" -> {
				boolean blocked = record.has("blocked") && record.get("blocked").getAsBoolean();
				out.accept("shaft cooldown: Enter clicked" + (blocked ? ", blocked" : ""));
				if (!blocked) cooldown.onEnterClick(now);
			}
			case "entry_failed" -> out.accept("shaft cooldown: entry_failed logged, " + seconds(record.get("since").getAsLong()) + " after the entry");
			default -> {
			}
		}
		check(now);
	}

	void check(long now) {
		if (running && !cooldown.running(now)) {
			running = false;
			boolean alert = cooldown.overAlert(now, portalUp.getAsBoolean());
			out.accept("shaft cooldown: over" + (alert ? ", alert (portal up)" : ", no portal up, no alert"));
		}
		Long failed = cooldown.failed(now);
		if (failed != null) out.accept("shaft cooldown: entry failed (replayed), " + seconds(failed) + " after the entry");
	}

	private static String seconds(long millis) {
		return Format.decimal(millis / 1000.0) + " s";
	}
}
