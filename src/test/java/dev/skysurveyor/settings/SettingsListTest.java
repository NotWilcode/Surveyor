package dev.skysurveyor.settings;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.settings.Setting.Choice;
import dev.skysurveyor.settings.SettingsList.Category;
import dev.skysurveyor.settings.SettingsList.Section;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SettingsListTest {
	private static Category money() {
		return SettingsList.CATEGORIES.stream().filter(c -> c.id().equals(SettingsList.MONEY)).findFirst().orElseThrow();
	}

	private static Setting named(String name) {
		return SettingsList.CATEGORIES.stream().flatMap(c -> c.settings().stream()).filter(s -> s.name().equals(name)).findFirst()
				.orElseThrow();
	}

	@Test
	void defaultsAreDefault() {
		for (Category c : SettingsList.CATEGORIES) {
			assertTrue(c.isDefault(Settings.DEFAULTS), c.name());
			for (Setting s : c.settings()) assertTrue(s.isDefault(Settings.DEFAULTS), s.name());
		}
	}

	// typo = missing texture purple
	@Test
	void everyCategoryHasAnIcon() {
		for (Category c : SettingsList.CATEGORIES) {
			assertNotNull(SettingsListTest.class.getResource("/assets/minecraft/textures/item/" + c.icon() + ".png"), c.name());
		}
	}

	@Test
	void namesAndIdsAreUnique() {
		Set<String> names = new HashSet<>();
		for (Category c : SettingsList.CATEGORIES) {
			for (Setting s : c.settings()) assertTrue(names.add(s.name()), s.name());
		}
		assertEquals(SettingsList.CATEGORIES.size(), SettingsList.CATEGORIES.stream().map(Category::id).distinct().count());
	}

	// every option of every choice round trips through set + get
	@Test
	void choicesSetWhatTheyShow() {
		for (Category c : SettingsList.CATEGORIES) {
			for (Setting s : c.settings()) {
				if (!(s instanceof Choice<?> choice)) continue;
				roundTrip(choice);
			}
		}
	}

	private static <T> void roundTrip(Choice<T> choice) {
		for (Setting.Option<T> option : choice.options()) {
			Settings set = choice.set().apply(Settings.DEFAULTS, option.value());
			assertEquals(option.value(), choice.get().apply(set), choice.name());
			assertEquals(choice.isDefault(option), choice.isDefault(set), choice.name());
		}
	}

	// tracking rows: seconds and minutes in, ms out
	@Test
	void trackingRowsSetTheTimes() {
		Setting.Number breakAfter = (Setting.Number) named("Break after");
		Setting.Number newSession = (Setting.Number) named("New session after");
		Setting.Number after = ((Setting.Toggle) named("Pause at Base Camp spawn")).beside();
		assertEquals("2 min", breakAfter.defaultText());
		assertEquals("15 min", newSession.defaultText());
		assertEquals("10s", after.defaultText());
		assertNull(breakAfter.parse("0.4"), "under 30 s");
		assertNull(breakAfter.parse("10.5"));
		Settings set = breakAfter.set().apply(Settings.DEFAULTS, breakAfter.parse("0,5"));
		set = newSession.set().apply(set, newSession.parse("45"));
		set = after.set().apply(set, after.parse("3"));
		assertEquals(new dev.skysurveyor.journal.TrackingTimes(3_000, 30_000, 45 * 60_000), set.journal().tracking());
		assertEquals(0.5, breakAfter.get().applyAsDouble(set));
		Settings odd = breakAfter.set().apply(Settings.DEFAULTS, 1.33);
		assertEquals(80_000, odd.journal().tracking().breakMillis());
		assertEquals(1.33, breakAfter.get().applyAsDouble(odd), "shown short");
		assertFalse(breakAfter.isDefault(odd));
		assertTrue(breakAfter.isDefault(breakAfter.reset(odd)));
	}

	@Test
	void everyMoneyFieldHasASetting() {
		MoneySettings changed = new MoneySettings(MoneySettings.SellPrice.SELL_OFFER, MoneySettings.GemTier.FINE, 2.0,
				MoneySettings.OldShafts.TODAY, MoneySettings.Crystals.ZERO, true, MoneySettings.MetalTier.REFINED,
				MoneySettings.OwnMetal.CRAFT);
		Settings all = Settings.DEFAULTS.withMoney(changed);
		assertFalse(money().isDefault(all));
		assertEquals(Settings.DEFAULTS, money().reset(all));
	}

	@Test
	void resetCategoryLeavesOthers() {
		Settings changed = Settings.DEFAULTS.withJournal(JournalSettings.DEFAULTS.withByDay(false)).withMoney(MoneySettings.DEFAULTS.withGemTier(MoneySettings.GemTier.FINE));
		Settings reset = money().reset(changed);
		assertEquals(MoneySettings.DEFAULTS, reset.money());
		assertFalse(reset.journal().byDay());
	}

	@Test
	void taxParses() {
		Setting.Number tax = (Setting.Number) named("Bazaar tax");
		assertEquals(1.25, tax.parse(" 1,25 "));
		assertEquals(0.0, tax.parse("0"));
		assertEquals(100.0, tax.parse("100"));
		assertNull(tax.parse("100.5"));
		assertNull(tax.parse("-1"));
		assertNull(tax.parse(""));
		assertNull(tax.parse("abc"));
		assertNull(tax.parse("NaN"));
		assertNull(tax.parse("Infinity"));
		assertNull(tax.parse("5f"));
		assertNull(tax.parse("2d"));
		assertNull(tax.parse("1e1"));
		assertNull(tax.parse("0x1p1"));
		assertNull(tax.parse("1.2.3"));
		assertEquals(2.0, tax.parse("2."));
		assertEquals(0.5, tax.parse(".5"));
		assertEquals("1.125%", tax.defaultText());
		assertEquals("2", Setting.Number.format(2.0));
	}

	@Test
	void searchFindsNamesDescriptionsAndChoices() {
		assertEquals(List.of("Bazaar tax"), names(money().matching("TAX")));
		assertEquals(List.of("Gemstone Crystals"), names(money().matching("perfect")));
		assertEquals(List.of("Ironman", "Gem tier", "Gemstone Crystals"), names(money().matching("gem")));
		assertTrue(money().matching("nothing like this").sections().isEmpty());
		assertEquals(money().settings().size(), money().matching("  ").settings().size());
	}

	// "money" or "selling" finds the whole part
	@Test
	void searchFindsCategoryAndSectionNames() {
		assertEquals(money().settings().size(), money().matching("Coins").settings().size());
		assertEquals(List.of("Sell price", "Bazaar tax", "Per item"), names(money().matching("selling")));
	}

	private static List<String> names(Category category) {
		return category.settings().stream().map(Setting::name).toList();
	}

	@Test
	void defaultTexts() {
		assertEquals("Insta-sell", named("Sell price").defaultText());
		assertEquals("Flawless", named("Gem tier").defaultText());
		assertEquals("Off", named("Group by day").defaultText());
	}

	@Test
	void labelsComeFromTheOptions() {
		assertEquals("Tungsten or Umber", SettingsList.label(MoneySettings.MetalTier.RAW));
		assertEquals("Enchanted", SettingsList.label(MoneySettings.MetalTier.ENCHANTED));
		assertEquals("Christmas (auto)", SettingsList.label(LooksSettings.Look.AUTO.id()));
	}

	private static Category category(String id) {
		return SettingsList.CATEGORIES.stream().filter(c -> c.id().equals(id)).findFirst().orElseThrow();
	}

	// ids are what code keys on, names can change
	@Test
	void categoryIdsAndOrder() {
		assertEquals(List.of("money", "shaft", "mining", "journal", "badges", "looks", "dev"), SettingsList.CATEGORIES.stream().map(Category::id).toList());
		assertEquals(List.of("Coins", "In a shaft", "Mining", "Journal", "Badges", "Looks", "Bug reports"),
				SettingsList.CATEGORIES.stream().map(Category::name).toList());
		// only bug reports sits under the line
		assertEquals(List.of("dev"), SettingsList.CATEGORIES.stream().filter(Category::apart).map(Category::id).toList());
		assertEquals("Make a report", category(SettingsList.DEV).settings().getFirst().name());
	}

	@Test
	void everyPreviewNamesASetting() {
		Set<String> all = new HashSet<>();
		for (Category c : SettingsList.CATEGORIES) c.settings().forEach(s -> all.add(s.name()));
		for (String name : List.of("Shaft summary", "Toast style", "Toast position", "Toast time", "Entry title", "Title time", "GUI look",
				"Mine or skip", "Fossil waypoints", "Corpse waypoints", "Pity stuck alert", "Effect ran out alert", "Deployable alert")) {
			assertTrue(all.contains(name), name);
			assertNotNull(SettingsList.preview(named(name)), name);
		}
		assertNull(SettingsList.preview(named("Gem tier")));
	}

	// a renamed setting would lose its i
	@Test
	void everyInfoNamesASetting() {
		Set<String> all = new HashSet<>();
		for (Category c : SettingsList.CATEGORIES) c.settings().forEach(s -> all.add(s.name()));
		for (String name : List.of("Ironman", "Gemstone Crystals", "Metal tier", "Keys, campfires and consumables", "Mine or skip", "Fossil waypoints",
				"Toast time", "Ability ready alert", "Hold your boost", "Pity stuck alert", "Effect ran out alert",
				"Deployable alert", "Pause at Base Camp spawn", "Mining numbers from", "Yellow up to", "Badge place", "Make a report",
				"Game logs folder", "Auto-log", "Keep game logs", "Log screens", "Debug overlay")) {
			assertTrue(all.contains(name), name);
			assertNotNull(SettingsList.info(named(name)), name);
		}
		assertNull(SettingsList.info(named("Gem tier")));
	}

	// the grey line under a name stays put, on or off
	@Test
	void linesDontFollowThePick() {
		Settings chat = Settings.DEFAULTS.withSummary(SummarySettings.DEFAULTS.withShow(SummarySettings.Show.OFF));
		assertEquals(named("Shaft summary").line(Settings.DEFAULTS), named("Shaft summary").line(chat));
		Settings noTitle = Settings.DEFAULTS.withEntryTitle(Settings.DEFAULTS.entryTitle().withShow(false));
		assertEquals(named("Entry title").line(Settings.DEFAULTS), named("Entry title").line(noTitle));
		for (Category c : SettingsList.CATEGORIES) {
			for (Setting s : c.settings()) assertFalse(s.line(Settings.DEFAULTS).isBlank(), s.name());
		}
	}

	private static List<String> shown(String category, Settings settings) {
		return category(category).shown(settings).stream().map(Setting::name).toList();
	}

	@Test
	void childrenFoldWhileTheirParentIsOff() {
		assertEquals(List.of("Entry title", "Title time", "Mine or skip", "Fossil waypoints", "Corpse waypoints", "Shaft summary",
				"Toast style", "Toast position", "Toast time"), shown(SettingsList.SHAFT, Settings.DEFAULTS));
		Settings noTitle = Settings.DEFAULTS.withEntryTitle(Settings.DEFAULTS.entryTitle().withShow(false));
		assertEquals(List.of("Entry title", "Fossil waypoints", "Corpse waypoints", "Shaft summary", "Toast style", "Toast position",
				"Toast time"),
				shown(SettingsList.SHAFT, noTitle));
		for (SummarySettings.Show show : List.of(SummarySettings.Show.CHAT, SummarySettings.Show.OFF)) {
			Settings noToast = Settings.DEFAULTS.withSummary(SummarySettings.DEFAULTS.withShow(show));
			assertEquals(List.of("Entry title", "Title time", "Mine or skip", "Fossil waypoints", "Corpse waypoints", "Shaft summary"),
					shown(SettingsList.SHAFT, noToast), show.name());
		}
		Settings off = Settings.DEFAULTS.withDev(Settings.DEFAULTS.dev().withAutoRecord(DevSettings.AutoRecord.OFF));
		assertFalse(shown(SettingsList.DEV, off).contains("Keep game logs"));
		assertTrue(shown(SettingsList.DEV, Settings.DEFAULTS).contains("Keep game logs"));
		// fold only, its old files still get deleted, so no dim
		assertNull(named("Keep game logs").unused(off));
		// coins: ironman only dims
		assertEquals(money().settings().size(), money().shown(Settings.DEFAULTS).size());
		assertEquals(money().settings().size(), money().shown(Settings.DEFAULTS.withMoney(MoneySettings.DEFAULTS.withIronman(true))).size());
		Settings addonLook = Settings.DEFAULTS.withLooks(LooksSettings.DEFAULTS.withLook("unregistered"));
		assertEquals(List.of("GUI look", "Colour", "Opacity", "HUD boxes", "Scoreboard"), shown(SettingsList.LOOKS, addonLook));
	}

	// a child sits right under its parent or another child
	@Test
	void childrenSitUnderAParent() {
		for (Category c : SettingsList.CATEGORIES) {
			for (Section section : c.sections()) {
				List<Setting> list = section.settings();
				for (int i = 0; i < list.size(); i++) {
					if (list.get(i).isChild()) assertTrue(i > 0, list.get(i).name());
				}
				if (!list.isEmpty()) assertFalse(list.getFirst().isChild(), section.name());
			}
		}
	}

	// search finds folded ones too
	@Test
	void searchFindsFoldedSettings() {
		Settings off = Settings.DEFAULTS.withSummary(SummarySettings.DEFAULTS.withShow(SummarySettings.Show.OFF));
		assertFalse(category(SettingsList.SHAFT).shown(off).contains(named("Toast style")));
		assertEquals(List.of("Shaft summary", "Toast style", "Toast position", "Toast time"), names(category(SettingsList.SHAFT).matching("toast")));
		assertEquals(List.of("Keep game logs"), names(category(SettingsList.DEV).matching("keep game")));
	}
}
