package dev.skysurveyor.debug;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import dev.skysurveyor.util.Guard;

// one chat line on the 1st caught error of a game start (reports-design 9)
public final class ErrorNotice {
	private final AtomicBoolean seen = new AtomicBoolean();
	private final AtomicReference<String> pending = new AtomicReference<>();

	// any thread
	public void onFailure(Guard.Failure failure) {
		if (seen.compareAndSet(false, true)) pending.set(failure.what());
	}

	// null = nothing to show. client thread, once there is a player
	public String take() {
		String what = pending.getAndSet(null);
		return what == null ? null : text(what);
	}

	private static String text(String what) {
		return "§b[Surveyor] §7Something went wrong (" + what + "). Your journal is safe. §f/sv report §7makes a report you can send.";
	}
}
