package dev.skysurveyor.util;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// throw in packet handler = disconnect, in tick = crash
// RuntimeException only, Errors still go up
public final class Guard {
	// display choice, no log flood
	static final int LOG_EVERY = 1000;
	private static final Logger LOGGER = LoggerFactory.getLogger("Surveyor");
	private static final List<Consumer<Failure>> LISTENERS = new CopyOnWriteArrayList<>();
	private static final Guard SHARED = new Guard((failure, error) -> {
		if (failure.count() == 1) LOGGER.error("Error in {}, carrying on", failure.what(), error);
		else LOGGER.error("Error in {} again ({} times), carrying on", failure.what(), failure.count(), error);
		for (Consumer<Failure> listener : LISTENERS) {
			try {
				listener.accept(failure);
			} catch (RuntimeException e) {
				// not through the guard, it'd loop
				LOGGER.warn("Error listener failed: {}", e.toString());
			}
		}
	});

	// logged ones only, any thread. stack = 1st one of the kind, STACK frames + causes
	public record Failure(String what, long count, String error, String frame, List<String> stack) {
	}

	// display choice, the report shows them
	static final int STACK = 30;

	interface Report {
		void failed(Failure failure, RuntimeException error);
	}

	private final Report report;
	private final Map<String, AtomicLong> counts = new ConcurrentHashMap<>();
	private final Map<String, Failure> firsts = new ConcurrentHashMap<>();

	Guard(Report report) {
		this.report = report;
	}

	public static List<Failure> failures() {
		return SHARED.all();
	}

	List<Failure> all() {
		List<Failure> all = new ArrayList<>();
		firsts.forEach((key, first) -> all.add(new Failure(first.what(), counts.get(key).get(), first.error(), first.frame(), first.stack())));
		all.sort(Comparator.comparing(Failure::what));
		return all;
	}

	// listeners only get logged ones
	public static long errorCount() {
		return SHARED.total();
	}

	long total() {
		return counts.values().stream().mapToLong(AtomicLong::get).sum();
	}

	public static void addListener(Consumer<Failure> listener) {
		LISTENERS.add(listener);
	}

	// false = it threw
	public static boolean run(String what, Runnable task) {
		return SHARED.attempt(what, task);
	}

	// fallback only built when it threw
	public static <T> T get(String what, Supplier<T> task, Supplier<T> fallback) {
		return SHARED.attemptGet(what, task, fallback);
	}

	// one throwing doesnt skip the rest
	public static <T> void each(String what, List<? extends Consumer<? super T>> listeners, T value) {
		SHARED.attemptEach(what, listeners, value);
	}

	public static void each(String what, List<? extends Runnable> tasks) {
		for (Runnable task : tasks) SHARED.attempt(what, task);
	}

	boolean attempt(String what, Runnable task) {
		try {
			task.run();
			return true;
		} catch (RuntimeException e) {
			failed(what, e);
			return false;
		}
	}

	<T> T attemptGet(String what, Supplier<T> task, Supplier<T> fallback) {
		try {
			return task.get();
		} catch (RuntimeException e) {
			failed(what, e);
			return fallback.get();
		}
	}

	<T> void attemptEach(String what, List<? extends Consumer<? super T>> listeners, T value) {
		for (Consumer<? super T> listener : listeners) attempt(what, () -> listener.accept(value));
	}

	// kind = where it threw, 2 bugs per label both get a stack
	private void failed(String what, RuntimeException error) {
		String key = what + "|" + error.getClass().getName() + "|" + ownFrame(error.getStackTrace());
		long count = counts.computeIfAbsent(key, k -> new AtomicLong()).incrementAndGet();
		if (count == 1) {
			Failure first = new Failure(what, 1, error.toString(), ownFrame(error.getStackTrace()), stack(error));
			firsts.put(key, first);
			report.failed(first, error);
		} else if (count % LOG_EVERY == 0) {
			// stack of the 1st one, walked once
			Failure first = firsts.get(key);
			report.failed(new Failure(what, count, error.toString(), ownFrame(error.getStackTrace()), first == null ? List.of() : first.stack()), error);
		}
	}

	// "at x.y(Z.java:1)" lines, then "Caused by: ..." w/ its frames
	static List<String> stack(Throwable error) {
		List<String> lines = new ArrayList<>();
		Throwable at = error;
		for (int depth = 0; at != null && depth < 3 && lines.size() < STACK; depth++) {
			if (depth > 0) lines.add("Caused by: " + at.getClass().getName());
			for (StackTraceElement frame : at.getStackTrace()) {
				if (lines.size() >= STACK) break;
				lines.add("at " + frame);
			}
			at = at.getCause() == at ? null : at.getCause();
		}
		return List.copyOf(lines);
	}

	private static String ownFrame(StackTraceElement[] stack) {
		for (StackTraceElement frame : stack) {
			if (frame.getClassName().startsWith("dev.skysurveyor.")) return frame.toString();
		}
		return stack.length > 0 ? stack[0].toString() : "";
	}
}
