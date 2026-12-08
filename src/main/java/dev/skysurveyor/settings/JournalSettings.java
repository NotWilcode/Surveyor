package dev.skysurveyor.settings;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.annotations.SerializedName;

import dev.skysurveyor.journal.StatsRange;

// "journal" in config.json, names never rename
// statsRange since 0.27.0-alpha.39, missing or odd = all-time
// pauseAtSpawn since 0.28.0-alpha.7, missing = on
public record JournalSettings(boolean byDay, ChartType spawnChart, ChartType coinChart, StatsRange statsRange, boolean pauseAtSpawn) {
	// by day off, nick 12-08. all-time = what stats always opened on. pause on, nick 11-28
	public static final JournalSettings DEFAULTS = new JournalSettings(false, ChartType.BARS, ChartType.BARS, StatsRange.ALL_TIME, true);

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
		return new JournalSettings(byDay, ChartType.read(journal, "spawnChart", DEFAULTS.spawnChart),
				ChartType.read(journal, "coinChart", DEFAULTS.coinChart), range(journal.get("statsRange"), DEFAULTS.statsRange), pause);
	}

	// saved by enum name. missing, odd or a later mod's range = fallback
	static StatsRange range(JsonElement json, StatsRange fallback) {
		if (json == null || !json.isJsonPrimitive()) return fallback;
		StatsRange saved = StatsRange.ofSaved(json.getAsString());
		return saved == null ? fallback : saved;
	}

	public JournalSettings withByDay(boolean value) {
		return new JournalSettings(value, spawnChart, coinChart, statsRange, pauseAtSpawn);
	}

	public JournalSettings withSpawnChart(ChartType value) {
		return new JournalSettings(byDay, value, coinChart, statsRange, pauseAtSpawn);
	}

	public JournalSettings withCoinChart(ChartType value) {
		return new JournalSettings(byDay, spawnChart, value, statsRange, pauseAtSpawn);
	}

	public JournalSettings withStatsRange(StatsRange value) {
		return new JournalSettings(byDay, spawnChart, coinChart, value, pauseAtSpawn);
	}

	public JournalSettings withPauseAtSpawn(boolean value) {
		return new JournalSettings(byDay, spawnChart, coinChart, statsRange, value);
	}
}
