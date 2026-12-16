package dev.skysurveyor.detection;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.LongConsumer;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import dev.skysurveyor.detection.ShaftEvent.AbilityExpired;
import dev.skysurveyor.detection.ShaftEvent.FossilEssence;
import dev.skysurveyor.detection.ShaftEvent.PetOut;
import dev.skysurveyor.detection.ShaftEvent.RareDrop;
import dev.skysurveyor.detection.ShaftEvent.ShaftLeft;
import dev.skysurveyor.detection.ShaftEvent.StashTransfer;
import dev.skysurveyor.detection.ShaftEvent.WarpFailed;
import dev.skysurveyor.journal.BreakEntry;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.journal.JournalRun;
import dev.skysurveyor.journal.MiningEntry;
import dev.skysurveyor.journal.StashEntry;
import dev.skysurveyor.journal.TrackingTimes;
import dev.skysurveyor.recorder.RecordingFiles;

public final class RecordingReplay {
	// not in git (player names), tests skip w/o them
	public static final Path RECORDINGS = Path.of("..", "Recordings");
	// world change + its live ShaftLeft, same tick
	private static final long SAME_TICK_MILLIS = 50;
	// 1st develop jar w/ PetOut lines
	static final String PET_SINCE = "0.30.0-alpha.95";
	// betas sort after every alpha, these 2 came out before it
	private static final List<String> NO_PET = List.of("0.30.0-beta.1", "0.30.0-beta.2");
	// event -> 1st version writing it, replay skips it in older recs
	static final Map<Class<? extends ShaftEvent>, String> NEWER_EVENTS = Map.of(RareDrop.class, "0.25.0-alpha.16",
			AbilityExpired.class, "0.26.0-alpha.1", WarpFailed.class, "0.26.0-alpha.21", FossilEssence.class, "0.26.0-alpha.22",
			StashTransfer.class, "0.28.1-alpha.4", PetOut.class, PET_SINCE);
	// spawn timing rule last changed on purpose (aabaa20), bump w/ the next change
	static final String SPAWN_RULE_SINCE = "0.28.1-alpha.4";
	// test tolerance, measured 1 ms (journal-run-design.md)
	static final long ENTRY_MILLIS = 5;
	// same hits + tab lines, so only double rounding
	static final double PERFECTION_OFF = 1e-9;

	private RecordingReplay() {
	}

	public record Timed(long t, String text) {
	}

	// live = what the game saw, replayed = code now. both from the 1st world change
	public record LiveCheck(boolean hasLive, List<Timed> live, List<Timed> replayed) {
		// -1 = same
		public int firstDifference() {
			for (int i = 0; i < Math.max(live.size(), replayed.size()); i++) {
				if (i >= live.size() || i >= replayed.size() || !live.get(i).text().equals(replayed.get(i).text())) return i;
			}
			return -1;
		}
	}

	// a live_entry line or a replayed entry, entered in rec time like t. perfection null = none or an older log
	public record Entry(String shaft, long entered, Long search, Double perfection) {
		static Entry of(JournalEntry entry) {
			return new Entry(entry.shaftId(), entry.enteredAt(), entry.searchMillis(), entry.perfection());
		}
	}

	// replayed null = not in the replay
	// beforeLog = entered before the log started (rejoined mid shaft), replay cant know when
	public record EntryRow(Entry live, Entry replayed, boolean spawnChecked, boolean beforeLog) {
		public boolean ok() {
			if (beforeLog) return true;
			if (replayed == null) return false;
			if (live.perfection() != null && (replayed.perfection() == null || Math.abs(live.perfection() - replayed.perfection()) > PERFECTION_OFF)) {
				return false;
			}
			if (!spawnChecked) return true;
			if (live.search() == null || replayed.search() == null) return Objects.equals(live.search(), replayed.search());
			return Math.abs(live.search() - replayed.search()) <= ENTRY_MILLIS;
		}
	}

	// one game log line to the tracker, then the journal run. tracker first, like the hooks in Surveyor
	public static final class Feed {
		private final TextPatterns patterns;
		private final ShaftTracker tracker;
		private final JournalRun run;
		private final List<JournalEntry> entries = new ArrayList<>();
		private final List<MiningEntry> mining = new ArrayList<>();
		private final List<StashEntry> stashed = new ArrayList<>();
		private final List<BreakEntry> breaks = new ArrayList<>();
		private long now;
		// no slot or use key in logs, so a guess
		private BooleanSupplier flask = () -> false;

		public Feed(TextPatterns patterns) {
			this(patterns, event -> {
			}, null);
		}

		// beforeRun = live's recorder spot, output after the lists like LiveJournal
		public Feed(TextPatterns patterns, Consumer<ShaftEvent> beforeRun, JournalRun.Output output) {
			this(patterns, UNPRICED, beforeRun, output);
		}

		public Feed(TextPatterns patterns, JournalRun.Pricer pricer, Consumer<ShaftEvent> beforeRun, JournalRun.Output output) {
			this.patterns = patterns;
			tracker = new ShaftTracker(patterns, event -> {
				beforeRun.accept(event);
				run().onEvent(event, now);
			});
			JournalRun.Output then = output != null ? output : NO_OUTPUT;
			run = new JournalRun(patterns, tracker::inMiningArea, () -> tracker.current() != null, pricer, new JournalRun.Output() {
				@Override
				public void onShaft(JournalEntry entry) {
					entries.add(entry);
					then.onShaft(entry);
				}

				@Override
				public void onMining(MiningEntry entry) {
					mining.add(entry);
					then.onMining(entry);
				}

				@Override
				public void onStash(StashEntry entry) {
					stashed.add(entry);
					then.onStash(entry);
				}

				@Override
				public void onBreak(BreakEntry entry) {
					breaks.add(entry);
					then.onBreak(entry);
				}

				@Override
				public void onPauseEnded(boolean shaft, boolean stillPaused) {
					then.onPauseEnded(shaft, stillPaused);
				}
			}, () -> TrackingTimes.DEFAULTS);
		}

		// w/ the recs own overrides
		public static Feed of(List<JsonObject> records) {
			return new Feed(patterns(records));
		}

		public Feed flask(BooleanSupplier flask) {
			this.flask = flask;
			return this;
		}

		public Feed all(List<JsonObject> records) {
			for (JsonObject record : records) accept(record);
			return this;
		}

		// a tick per line, no at spawn + no still mining in game logs
		public void accept(JsonObject record) {
			now = time(record);
			switch (type(record)) {
				case "patterns" -> patterns.replaceOverrides(strings(record.getAsJsonArray("patternOverrides")));
				case "start" -> knowPet(record, tracker);
				case "chat" -> {
					feed(record, tracker, t -> {
					});
					run.onChat(record.get("legacy").getAsString(), now);
				}
				case "block_hit" -> feed(record, tracker, run::onBlockHit);
				case "block_break" -> {
					feed(record, tracker, t -> {
					});
					// ticks + clean since 0.26.0-alpha.16 like the line
					if (record.has("ticks")) {
						run.onBlockBreak(record.get("block").getAsString(), record.get("ticks").getAsInt(), record.get("clean").getAsBoolean(),
								record.has("gone") ? strings(record.getAsJsonArray("gone")) : List.of(), now);
					}
				}
				case "world_change" -> {
					feed(record, tracker, t -> {
					});
					run.onWorldChange(now);
				}
				case "tablist" -> {
					feed(record, tracker, t -> {
					});
					run.onTabList(strings(record.getAsJsonArray("lines")), now);
				}
				default -> feed(record, tracker, t -> {
				});
			}
			run.onTick(false, flask.getAsBoolean(), now);
		}

		public ShaftTracker tracker() {
			return tracker;
		}

		public JournalRun run() {
			return run;
		}

		public List<JournalEntry> entries() {
			return entries;
		}

		public List<MiningEntry> mining() {
			return mining;
		}

		public List<StashEntry> stashed() {
			return stashed;
		}

		public List<BreakEntry> breaks() {
			return breaks;
		}
	}

	// no prices in a replay
	private static final JournalRun.Pricer UNPRICED = new JournalRun.Pricer() {
		@Override
		public JournalEntry withPrices(JournalEntry entry) {
			return entry;
		}

		@Override
		public MiningEntry withPrices(MiningEntry entry) {
			return entry;
		}
	};

	private static final JournalRun.Output NO_OUTPUT = new JournalRun.Output() {
		@Override
		public void onShaft(JournalEntry entry) {
		}

		@Override
		public void onMining(MiningEntry entry) {
		}

		@Override
		public void onStash(StashEntry entry) {
		}

		@Override
		public void onBreak(BreakEntry entry) {
		}

		@Override
		public void onPauseEnded(boolean shaft, boolean stillPaused) {
		}
	};

	public static List<ShaftEvent> replay(Path file) throws IOException {
		List<ShaftEvent> events = new ArrayList<>();
		replay(file, new ShaftTracker(TextPatterns.defaults(), events::add), t -> {
		}, t -> {
		});
		return events;
	}

	// clock set before each record is fed
	public static void replay(Path file, ShaftTracker tracker, LongConsumer clock, LongConsumer onBlockHit) throws IOException {
		for (JsonObject record : read(file)) {
			clock.accept(time(record));
			feed(record, tracker, onBlockHit);
		}
	}

	public static List<JsonObject> read(Path file) throws IOException {
		List<JsonObject> records = new ArrayList<>();
		for (String line : RecordingFiles.lines(file)) records.add(JsonParser.parseString(line).getAsJsonObject());
		return records;
	}

	// replay w/ the recs own overrides (0.26.0-alpha.9+)
	public static TextPatterns patterns(List<JsonObject> records) {
		for (JsonObject record : records) {
			if (!type(record).equals("start") || !record.has("patternOverrides")) continue;
			return TextPatterns.builtInWith(strings(record.getAsJsonArray("patternOverrides")));
		}
		// own copy, a patterns line swaps it
		return TextPatterns.builtInWith(List.of());
	}

	public static void feed(JsonObject record, ShaftTracker tracker, LongConsumer onBlockHit) {
		long t = time(record);
		switch (type(record)) {
			case "world_change" -> tracker.onWorldChange(t);
			case "chat" -> tracker.onChat(t, record.get("legacy").getAsString(), strings(record.getAsJsonArray("hover")));
			case "scoreboard" -> tracker.onScoreboard(t, strings(record.getAsJsonArray("lines")));
			case "tablist" -> tracker.onTabList(t, strings(record.getAsJsonArray("lines")));
			case "actionbar" -> tracker.onActionBar(t, record.get("legacy").getAsString());
			// 0.26.0-alpha.16+, older recs have none
			case "block_break" -> tracker.onBlockBreak(record.get("block").getAsString(),
					record.has("gone") ? strings(record.getAsJsonArray("gone")) : List.of());
			case "block_hit" -> {
				tracker.onBlockHit(t);
				onBlockHit.accept(t);
			}
			default -> {
			}
		}
	}

	// before the 1st world change live knew stuff replay doesnt
	public static LiveCheck liveCheck(List<JsonObject> records) {
		boolean hasLive = records.stream().anyMatch(record -> type(record).equals("start") && record.has("live"));
		String version = version(records);
		List<Timed> live = new ArrayList<>();
		List<Timed> replayed = new ArrayList<>();
		long[] now = {0};
		boolean[] synced = {false};
		TextPatterns patterns = patterns(records);
		ShaftTracker tracker = new ShaftTracker(patterns, event -> {
			if (synced[0] && knows(version, event)) replayed.add(new Timed(now[0], EventText.of(event)));
		});
		long syncedAt = -1;
		for (JsonObject record : records) {
			now[0] = time(record);
			switch (type(record)) {
				case "live" -> {
					if (!synced[0]) continue;
					String text = record.get("event").getAsString();
					// shaft from before the rec, replay never saw it start
					boolean syncLeft = live.isEmpty() && text.startsWith(ShaftLeft.class.getSimpleName())
							&& now[0] - syncedAt <= SAME_TICK_MILLIS;
					if (!syncLeft) live.add(new Timed(now[0], text));
				}
				// /sv debug reload mid recording (0.26.0-alpha.21+)
				case "patterns" -> patterns.replaceOverrides(strings(record.getAsJsonArray("patternOverrides")));
				case "start" -> knowPet(record, tracker);
				case "world_change" -> {
					feed(record, tracker, t -> {
					});
					if (!synced[0]) {
						synced[0] = true;
						syncedAt = now[0];
					}
				}
				default -> feed(record, tracker, t -> {
				});
			}
		}
		return new LiveCheck(hasLive, live, replayed);
	}

	// each live_entry against the replayed entries. spawn not on the logs 1st shaft (its opening hit isnt logged)
	// nor before the spawn rule changed
	public static List<EntryRow> entryCheck(List<JsonObject> records, List<JournalEntry> replayed) {
		return checkEntries(records, replayed.stream().map(Entry::of).toList());
	}

	static List<EntryRow> checkEntries(List<JsonObject> records, List<Entry> replayed) {
		String version = version(records);
		boolean spawnRule = version != null && compareVersions(version, SPAWN_RULE_SINCE) >= 0;
		List<EntryRow> rows = new ArrayList<>();
		long logStart = records.isEmpty() ? 0 : time(records.getFirst());
		for (JsonObject record : records) {
			if (!type(record).equals("live_entry")) continue;
			Entry live = new Entry(record.get("shaft").isJsonNull() ? null : record.get("shaft").getAsString(), record.get("entered").getAsLong(),
					record.has("search") ? record.get("search").getAsLong() : null,
					record.has("perfection") ? record.get("perfection").getAsDouble() : null);
			Entry match = replayed.stream()
					.filter(entry -> Objects.equals(entry.shaft(), live.shaft()) && Math.abs(entry.entered() - live.entered()) <= ENTRY_MILLIS)
					.findFirst().orElse(null);
			rows.add(new EntryRow(live, match, spawnRule && !rows.isEmpty(), live.entered() < logStart));
		}
		return rows;
	}

	// the pet live knew at the logs start, none in older logs
	public static void knowPet(JsonObject start, ShaftTracker tracker) {
		if (!start.has("pet")) return;
		JsonObject pet = start.getAsJsonObject("pet");
		String rarity = pet.get("rarity").getAsString();
		tracker.knowPet(new Pet(pet.get("name").getAsString(), pet.get("level").getAsInt(), rarity.isEmpty() ? ' ' : rarity.charAt(0)),
				pet.has("line") ? pet.get("line").getAsString() : null);
	}

	// null = before 0.25.0-alpha.16
	public static String version(List<JsonObject> records) {
		return records.stream().filter(record -> type(record).equals("start") && record.has("version")
				&& !record.get("version").isJsonNull()).map(record -> record.get("version").getAsString()).findFirst().orElse(null);
	}

	// no version = before 0.25.0-alpha.16
	static boolean knows(String version, ShaftEvent event) {
		if (event instanceof PetOut && version != null && NO_PET.contains(version)) return false;
		String since = NEWER_EVENTS.get(event.getClass());
		return since == null || version != null && compareVersions(version, since) >= 0;
	}

	// semver, a release beats its prereleases
	static int compareVersions(String a, String b) {
		String[] aParts = a.split("-", 2);
		String[] bParts = b.split("-", 2);
		int core = compareDotted(aParts[0], bParts[0]);
		if (core != 0) return core;
		if (aParts.length != bParts.length) return aParts.length == 1 ? 1 : -1;
		return aParts.length == 1 ? 0 : compareDotted(aParts[1], bParts[1]);
	}

	private static int compareDotted(String a, String b) {
		String[] as = a.split("\\.");
		String[] bs = b.split("\\.");
		for (int i = 0; i < Math.min(as.length, bs.length); i++) {
			boolean numbers = as[i].matches("\\d+") && bs[i].matches("\\d+");
			int c = numbers ? Long.compare(Long.parseLong(as[i]), Long.parseLong(bs[i])) : as[i].compareTo(bs[i]);
			if (c != 0) return c;
		}
		return Integer.compare(as.length, bs.length);
	}

	public static long time(JsonObject record) {
		return record.get("t").getAsLong();
	}

	public static String type(JsonObject record) {
		return record.get("type").getAsString();
	}

	public static List<String> strings(JsonArray array) {
		if (array == null) return List.of();
		return array.asList().stream().map(JsonElement::getAsString).toList();
	}
}
