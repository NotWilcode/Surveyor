package dev.skysurveyor.settings;

// new part = record + field here + ConfigSection
public record Settings(MoneySettings money, JournalSettings journal, SummarySettings summary, PersonalBestSettings personalBests,
		DevSettings dev, EntryTitleSettings entryTitle, WaypointSettings waypoints, CalculatorSettings calculator, BadgeSettings badges,
		MiningSettings mining, SoundSettings sounds, TitleSettings titles, JournalLayout journalLayout,
		LooksSettings looks, PortalSettings portal, SkillSettings skills) {
	public static final Settings DEFAULTS = new Settings(MoneySettings.DEFAULTS, JournalSettings.DEFAULTS, SummarySettings.DEFAULTS,
			PersonalBestSettings.DEFAULTS, DevSettings.DEFAULTS, EntryTitleSettings.DEFAULTS,
			WaypointSettings.DEFAULTS, CalculatorSettings.DEFAULTS, BadgeSettings.DEFAULTS, MiningSettings.DEFAULTS,
			SoundSettings.DEFAULTS, TitleSettings.DEFAULTS, JournalLayout.DEFAULTS, LooksSettings.DEFAULTS,
			PortalSettings.DEFAULTS, SkillSettings.DEFAULTS);

	public Settings withMoney(MoneySettings value) {
		return new Settings(value, journal, summary, personalBests, dev, entryTitle, waypoints, calculator, badges, mining, sounds, titles, journalLayout, looks, portal, skills);
	}

	public Settings withJournal(JournalSettings value) {
		return new Settings(money, value, summary, personalBests, dev, entryTitle, waypoints, calculator, badges, mining, sounds, titles, journalLayout, looks, portal, skills);
	}

	public Settings withSummary(SummarySettings value) {
		return new Settings(money, journal, value, personalBests, dev, entryTitle, waypoints, calculator, badges, mining, sounds, titles, journalLayout, looks, portal, skills);
	}

	public Settings withPersonalBests(PersonalBestSettings value) {
		return new Settings(money, journal, summary, value, dev, entryTitle, waypoints, calculator, badges, mining, sounds, titles, journalLayout, looks, portal, skills);
	}

	public Settings withEntryTitle(EntryTitleSettings value) {
		return new Settings(money, journal, summary, personalBests, dev, value, waypoints, calculator, badges, mining, sounds, titles, journalLayout, looks, portal, skills);
	}

	public Settings withWaypoints(WaypointSettings value) {
		return new Settings(money, journal, summary, personalBests, dev, entryTitle, value, calculator, badges, mining, sounds, titles, journalLayout, looks, portal, skills);
	}

	public Settings withDev(DevSettings value) {
		return new Settings(money, journal, summary, personalBests, value, entryTitle, waypoints, calculator, badges, mining, sounds, titles, journalLayout, looks, portal, skills);
	}

	public Settings withCalculator(CalculatorSettings value) {
		return new Settings(money, journal, summary, personalBests, dev, entryTitle, waypoints, value, badges, mining, sounds, titles, journalLayout, looks, portal, skills);
	}

	public Settings withBadges(BadgeSettings value) {
		return new Settings(money, journal, summary, personalBests, dev, entryTitle, waypoints, calculator, value, mining, sounds, titles, journalLayout, looks, portal, skills);
	}

	public Settings withMining(MiningSettings value) {
		return new Settings(money, journal, summary, personalBests, dev, entryTitle, waypoints, calculator, badges, value, sounds, titles, journalLayout, looks, portal, skills);
	}

	public Settings withSounds(SoundSettings value) {
		return new Settings(money, journal, summary, personalBests, dev, entryTitle, waypoints, calculator, badges, mining, value, titles, journalLayout, looks, portal, skills);
	}

	public Settings withTitles(TitleSettings value) {
		return new Settings(money, journal, summary, personalBests, dev, entryTitle, waypoints, calculator, badges, mining, sounds, value, journalLayout, looks, portal, skills);
	}

	public Settings withJournalLayout(JournalLayout value) {
		return new Settings(money, journal, summary, personalBests, dev, entryTitle, waypoints, calculator, badges, mining, sounds, titles, value, looks, portal, skills);
	}

	public Settings withPortal(PortalSettings value) {
		return new Settings(money, journal, summary, personalBests, dev, entryTitle, waypoints, calculator, badges, mining, sounds, titles, journalLayout, looks, value, skills);
	}

	public Settings withLooks(LooksSettings value) {
		return new Settings(money, journal, summary, personalBests, dev, entryTitle, waypoints, calculator, badges, mining, sounds, titles, journalLayout, value, portal, skills);
	}

	public Settings withSkills(SkillSettings value) {
		return new Settings(money, journal, summary, personalBests, dev, entryTitle, waypoints, calculator, badges, mining, sounds, titles, journalLayout, looks, portal, value);
	}
}
