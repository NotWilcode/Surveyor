package dev.skysurveyor.settings;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.annotations.SerializedName;

import dev.skysurveyor.journal.Breaks;
import dev.skysurveyor.journal.StatsRange;
import dev.skysurveyor.journal.TrackingTimes;

// "journal" in config.json, names never rename
// statsRange since 0.27.0-alpha.39, missing or odd = all-time
// pauseAtSpawn since 0.28.0-alpha.7, missing = on
// groupNotMined since 0.30.0-alpha.3, missing = on
// pauseSeconds, breakSeconds, sessionMinutes since 0.30.0-alpha.5, missing or out of range = default
public record JournalSettings(boolean byDay, ChartType spawnChart, ChartType coinChart, StatsRange statsRange, boolean pauseAtSpawn,
		boolean groupNotMined, int pauseSeconds, int breakSeconds, int sessionMinutes) {
	public static final int MIN_PAUSE = 3;
	public static final int MAX_PAUSE = 60;
	public static final int MIN_BREAK = (int) (Breaks.SAVE_MILLIS / 1000);
	public static final int MAX_BREAK = 600;
	public static final int MIN_SESSION = 5;
	public static final int MAX_SESSION = 60;

	// by day off, nick 12-08. all-time = what stats always opened on. pause on, nick 11-28. fold on, nick 12-09
	// times = the old constants, so nothing moves
	public static final JournalSettings DEFAULTS = new JournalSettings(false, ChartType.BARS, ChartType.BARS, StatsRange.ALL_TIME, true, true,
			(int) (TrackingTimes.DEFAULTS.pauseMillis() / 1000), (int) (TrackingTimes.DEFAULTS.breakMillis() / 1000),
			(int) (TrackingTimes.DEFAULTS.sessionGapMillis() / 60_000));

	public JournalSettings {
		if (statsRange == null) statsRange = StatsRange.ALL_TIME;
	}

	public enum ChartType {
		@SerializedName("bars")
		BARS("Bars"),
		@SerializedName("line")
		LINE("Line");

		private final String displayName;

		ChartType(String displayName) {
			this.displayName = displayName;
		}

		public String displayName() {
			return displayName;
		}

		static ChartType read(JsonObject json, String key, ChartType fallback) {
			if (!json.has(key) || !json.get(key).isJsonPrimitive()) return fallback;
			String saved = json.get(key).getAsString();
			for (ChartType type : values()) {
				if (type.name().equalsIgnoreCase(saved)) return type;
			}
			return fallback;
		}
	}

	// by hand not gson, weird = default
	static JournalSettings read(JsonElement json) {
		if (!json.isJsonObject()) return null;
		JsonObject journal = json.getAsJsonObject();
		boolean byDay = journal.has("byDay") && journal.get("byDay").isJsonPrimitive() ? journal.get("byDay").getAsBoolean()
				: DEFAULTS.byDay;
		boolean pause = journal.has("pauseAtSpawn") && journal.get("pauseAtSpawn").isJsonPrimitive()
				? journal.get("pauseAtSpawn").getAsBoolean()
				: DEFAULTS.pauseAtSpawn;
		boolean group = journal.has("groupNotMined") && journal.get("groupNotMined").isJsonPrimitive()
				? journal.get("groupNotMined").getAsBoolean()
				: DEFAULTS.groupNotMined;
		return new JournalSettings(byDay, ChartType.read(journal, "spawnChart", DEFAULTS.spawnChart),
				ChartType.read(journal, "coinChart", DEFAULTS.coinChart), range(journal.get("statsRange"), DEFAULTS.statsRange), pause, group,
				whole(journal, "pauseSeconds", MIN_PAUSE, MAX_PAUSE, DEFAULTS.pauseSeconds),
				whole(journal, "breakSeconds", MIN_BREAK, MAX_BREAK, DEFAULTS.breakSeconds),
				whole(journal, "sessionMinutes", MIN_SESSION, MAX_SESSION, DEFAULTS.sessionMinutes));
	}

	// missing, odd or out of range = fallback
	private static int whole(JsonObject json, String key, int min, int max, int fallback) {
		if (!json.has(key) || !json.get(key).isJsonPrimitive() || !json.get(key).getAsJsonPrimitive().isNumber()) return fallback;
		double value = json.get(key).getAsDouble();
		return value == Math.rint(value) && value >= min && value <= max ? (int) value : fallback;
	}

	public TrackingTimes tracking() {
		return new TrackingTimes(pauseSeconds * 1000L, breakSeconds * 1000L, sessionMinutes * 60_000L);
	}

	// saved by enum name. missing, odd or a later mod's range = fallback
	static StatsRange range(JsonElement json, StatsRange fallback) {
		if (json == null || !json.isJsonPrimitive()) return fallback;
		StatsRange saved = StatsRange.ofSaved(json.getAsString());
		return saved == null ? fallback : saved;
	}

	public JournalSettings withByDay(boolean value) {
		return new JournalSettings(value, spawnChart, coinChart, statsRange, pauseAtSpawn, groupNotMined, pauseSeconds, breakSeconds, sessionMinutes);
	}

	public JournalSettings withSpawnChart(ChartType value) {
		return new JournalSettings(byDay, value, coinChart, statsRange, pauseAtSpawn, groupNotMined, pauseSeconds, breakSeconds, sessionMinutes);
	}

	public JournalSettings withCoinChart(ChartType value) {
		return new JournalSettings(byDay, spawnChart, value, statsRange, pauseAtSpawn, groupNotMined, pauseSeconds, breakSeconds, sessionMinutes);
	}

	public JournalSettings withStatsRange(StatsRange value) {
		return new JournalSettings(byDay, spawnChart, coinChart, value, pauseAtSpawn, groupNotMined, pauseSeconds, breakSeconds, sessionMinutes);
	}

	public JournalSettings withPauseAtSpawn(boolean value) {
		return new JournalSettings(byDay, spawnChart, coinChart, statsRange, value, groupNotMined, pauseSeconds, breakSeconds, sessionMinutes);
	}

	public JournalSettings withGroupNotMined(boolean value) {
		return new JournalSettings(byDay, spawnChart, coinChart, statsRange, pauseAtSpawn, value, pauseSeconds, breakSeconds, sessionMinutes);
	}

	public JournalSettings withPauseSeconds(int value) {
		return new JournalSettings(byDay, spawnChart, coinChart, statsRange, pauseAtSpawn, groupNotMined, value, breakSeconds, sessionMinutes);
	}

	public JournalSettings withBreakSeconds(int value) {
		return new JournalSettings(byDay, spawnChart, coinChart, statsRange, pauseAtSpawn, groupNotMined, pauseSeconds, value, sessionMinutes);
	}

	public JournalSettings withSessionMinutes(int value) {
		return new JournalSettings(byDay, spawnChart, coinChart, statsRange, pauseAtSpawn, groupNotMined, pauseSeconds, breakSeconds, value);
	}
}
