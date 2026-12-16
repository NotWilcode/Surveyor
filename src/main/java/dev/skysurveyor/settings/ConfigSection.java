package dev.skysurveyor.settings;

import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.UnaryOperator;

import com.google.gson.JsonElement;

// read: null = default. whole = left out while default, better defaults reach every1
record ConfigSection<T>(String key, Function<Settings, T> get, BiFunction<Settings, T, Settings> with, Function<JsonElement, T> read,
		boolean whole) {
	static final ConfigSection<MoneySettings> MONEY = gson("money", MoneySettings.class, Settings::money, Settings::withMoney,
			MoneySettings::repaired);
	static final ConfigSection<JournalSettings> JOURNAL = new ConfigSection<>("journal", Settings::journal, Settings::withJournal,
			JournalSettings::read, false);
	static final ConfigSection<SummarySettings> SUMMARY = gson("summary", SummarySettings.class, Settings::summary, Settings::withSummary,
			SummarySettings::repaired);
	static final ConfigSection<PersonalBestSettings> PERSONAL_BESTS = new ConfigSection<>("personalBests", Settings::personalBests,
			Settings::withPersonalBests, PersonalBestSettings::read, true);
	static final ConfigSection<DevSettings> DEV = gson("dev", DevSettings.class, Settings::dev, Settings::withDev, DevSettings::repaired);
	static final ConfigSection<EntryTitleSettings> ENTRY_TITLE = gson("entryTitle", EntryTitleSettings.class, Settings::entryTitle,
			Settings::withEntryTitle, EntryTitleSettings::repaired);
	static final ConfigSection<WaypointSettings> WAYPOINTS = gson("waypoints", WaypointSettings.class, Settings::waypoints,
			Settings::withWaypoints, WaypointSettings::repaired);
	static final ConfigSection<CalculatorSettings> CALCULATOR = new ConfigSection<>("calculator", Settings::calculator,
			Settings::withCalculator, CalculatorSettings::read, true);
	static final ConfigSection<BadgeSettings> BADGES = gson("badges", BadgeSettings.class, Settings::badges, Settings::withBadges,
			BadgeSettings::repaired);
	// key + load order, new ones last
	static final ConfigSection<MiningSettings> MINING = gson("mining", MiningSettings.class, Settings::mining, Settings::withMining,
			MiningSettings::repaired);
	static final ConfigSection<SoundSettings> SOUNDS = gson("sounds", SoundSettings.class, Settings::sounds, Settings::withSounds,
			SoundSettings::repaired);
	// whole: only in the file once a title differs
	static final ConfigSection<TitleSettings> TITLES = new ConfigSection<>("titles", Settings::titles, Settings::withTitles, json -> {
		TitleSettings loaded = ConfigFile.GSON.fromJson(json, TitleSettings.class);
		return loaded == null ? null : loaded.repaired();
	}, true);
	static final ConfigSection<JournalLayout> JOURNAL_LAYOUT = new ConfigSection<>("journalLayout", Settings::journalLayout,
			Settings::withJournalLayout, JournalLayout::read, true);
	static final ConfigSection<LooksSettings> LOOKS = gson("looks", LooksSettings.class, Settings::looks, Settings::withLooks,
			LooksSettings::repaired);
	static final ConfigSection<PortalSettings> PORTAL = gson("portal", PortalSettings.class, Settings::portal, Settings::withPortal,
			PortalSettings::repaired);
	// whole: only in the file once a total is seen
	static final ConfigSection<SkillSettings> SKILLS = new ConfigSection<>("skills", Settings::skills, Settings::withSkills, json -> {
		SkillSettings loaded = ConfigFile.GSON.fromJson(json, SkillSettings.class);
		return loaded == null ? null : loaded.repaired();
	}, true);
	// new ones last
	static final List<ConfigSection<?>> ALL = List.of(MONEY, JOURNAL, SUMMARY, PERSONAL_BESTS, DEV, ENTRY_TITLE, WAYPOINTS, CALCULATOR, BADGES,
			MINING, SOUNDS, TITLES, JOURNAL_LAYOUT, LOOKS, PORTAL, SKILLS);

	private static <T> ConfigSection<T> gson(String key, Class<T> type, Function<Settings, T> get, BiFunction<Settings, T, Settings> with,
			UnaryOperator<T> repaired) {
		return new ConfigSection<>(key, get, with, json -> {
			T loaded = ConfigFile.GSON.fromJson(json, type);
			return loaded == null ? null : repaired.apply(loaded);
		}, false);
	}

	boolean isDefault(Settings settings) {
		return of(settings).equals(of(Settings.DEFAULTS));
	}

	T of(Settings settings) {
		return get.apply(settings);
	}

	Settings in(Settings settings, T value) {
		return with.apply(settings, value);
	}
}
