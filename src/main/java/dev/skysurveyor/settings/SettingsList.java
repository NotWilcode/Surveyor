package dev.skysurveyor.settings;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import dev.skysurveyor.calc.GameData;
import dev.skysurveyor.calc.NumberId;
import dev.skysurveyor.journal.Breaks;
import dev.skysurveyor.journal.Pauses;
import dev.skysurveyor.settings.BadgeSettings.Placement;
import dev.skysurveyor.settings.CalculatorSettings.KeyLoot;
import dev.skysurveyor.settings.CalculatorSettings.MinedShafts;
import dev.skysurveyor.settings.DevSettings.AutoRecord;
import dev.skysurveyor.settings.DevSettings.KeepRecordings;
import dev.skysurveyor.settings.MoneySettings.Crystals;
import dev.skysurveyor.settings.MoneySettings.GemTier;
import dev.skysurveyor.settings.MoneySettings.MetalTier;
import dev.skysurveyor.settings.MoneySettings.OldShafts;
import dev.skysurveyor.settings.MoneySettings.OwnMetal;
import dev.skysurveyor.settings.MoneySettings.SellPrice;
import dev.skysurveyor.settings.Setting.Action;
import dev.skysurveyor.settings.Setting.Choice;
import dev.skysurveyor.settings.Setting.Number;
import dev.skysurveyor.settings.Setting.Option;
import dev.skysurveyor.settings.Setting.Toggle;
import dev.skysurveyor.settings.Setting.Unused;
import dev.skysurveyor.settings.SummarySettings.Position;
import dev.skysurveyor.settings.SummarySettings.Show;
import dev.skysurveyor.settings.SummarySettings.Style;

// new setting = one entry here
public final class SettingsList {
	public record Section(String name, List<Setting> settings) {
	}

	// icon = item sprite name. apart = under the line at the bottom
	public record Category(String id, String name, String icon, String description, List<Section> sections, boolean apart) {
		public Category(String id, String name, String icon, String description, List<Section> sections) {
			this(id, name, icon, description, sections, false);
		}

		public List<Setting> settings() {
			return sections.stream().flatMap(s -> s.settings().stream()).toList();
		}

		// a category or section name finds all of it
		public Category matching(String query) {
			String q = query.strip().toLowerCase(Locale.ROOT);
			boolean all = !q.isEmpty() && name.toLowerCase(Locale.ROOT).contains(q);
			List<Section> kept = new ArrayList<>();
			for (Section section : sections) {
				boolean whole = all || !q.isEmpty() && section.name().toLowerCase(Locale.ROOT).contains(q);
				List<Setting> hits = whole ? section.settings() : section.settings().stream().filter(s -> s.matches(query)).toList();
				if (!hits.isEmpty()) kept.add(new Section(section.name(), hits));
			}
			return new Category(id, name, icon, description, kept, apart);
		}

		public boolean isDefault(Settings settings) {
			return settings().stream().allMatch(s -> s.isDefault(settings));
		}

		// what a category page lists: folded ones left out
		public List<Setting> shown(Settings settings) {
			return settings().stream().filter(s -> !s.folded(settings)).toList();
		}

		public Settings reset(Settings settings) {
			for (Setting setting : settings()) settings = setting.reset(settings);
			return settings;
		}
	}

	// ids, not names. names changed in 0.27.0
	public static final String MONEY = "money";
	public static final String SHAFT = "shaft";
	public static final String JOURNAL = "journal";
	public static final String BADGES = "badges";
	public static final String DEV = "dev";
	public static final String MAKE_REPORT = "make_report";
	public static final String OPEN_LOGS = "open_logs";

	// PriceRules: ironman skips these. old shafts still picks saved vs todays npc
	// was "Your call" on the calculator page (review 12-03). typed map key stays
	private static Number yellowUpTo(NumberId id, String name, String description, String line) {
		return new Number(name, description, line, Number.COINS, 0, YELLOW_MAX, s -> s.calculator().typedOr(id, start(id)),
				(s, v) -> s.withCalculator(s.calculator().withSetting(id, v, start(id))));
	}

	private static double start(NumberId id) {
		return GameData.defaults().start(id.key());
	}

	// so a typo cant blow the table up. display choice
	private static final double YELLOW_MAX = 1e9;

	private static final Unused IRONMAN = new Unused(s -> s.money().isIronman(), "Not used while Ironman is on");
	private static final Unused NO_TOAST = new Unused(s -> !s.summary().show().toast(), "Not used while the toast is off", true);
	private static final Unused NO_TITLE = new Unused(s -> !s.entryTitle().isShow(), "Not used while the entry title is off", true);
	// fold only: old auto recordings still get deleted w/ it off
	private static final Unused NO_AUTO = new Unused(s -> s.dev().autoRecord() == AutoRecord.OFF, null, true);

	public static final List<Category> CATEGORIES = List.of(
			new Category(MONEY, "Coins", "gold_nugget", "How your drops are counted as coins, in the journal and on the HUD.", List.of(
					new Section("Profile", List.of(
							new Toggle("Ironman", "For Ironman profiles. Gems count as Fine, metal as Tungsten or Umber. Items with no NPC "
									+ "price show no coins. Keys and campfires cost nothing. The Selling, Gems and Metal settings are not used.",
									"Everything counts at NPC sell prices.", "Bazaar and lowest BIN prices.",
									s -> s.money().isIronman(), (s, v) -> s.withMoney(s.money().withIronman(v))))),
					new Section("Selling", List.of(
							new Choice<>("Sell price", "The Bazaar price your drops count at.", List.of(
									new Option<>(SellPrice.INSTA_SELL, "Insta-sell", "What you get right away: the highest buy order."),
									new Option<>(SellPrice.SELL_OFFER, "Sell offer", "The lowest sell offer. More coins, but you wait for a buyer."),
									new Option<>(SellPrice.BEST, "Insta-sell or NPC", "Whichever pays more. BP9 gems often sell better to an NPC.")),
									s -> s.money().sellPrice(), (s, v) -> s.withMoney(s.money().withSellPrice(v)), IRONMAN),
							new Number("Bazaar tax", "Taken off everything sold on the Bazaar. Not off lowest BIN or NPC prices.",
									"Taken off everything sold on the Bazaar.", "%", 0, 100,
									s -> s.money().bazaarTax(), (s, v) -> s.withMoney(s.money().withBazaarTax(v)), IRONMAN))),
					new Section("Gems", List.of(
							new Choice<>("Gem tier", "Rough, Flawed and Fine gems all count as this tier. Crafting up is free.", List.of(
									new Option<>(GemTier.FLAWLESS, "Flawless", "Every 80 Fine count as 1 Flawless."),
									new Option<>(GemTier.FINE, "Fine", "Gems count at the Fine price.")),
									s -> s.money().gemTier(), (s, v) -> s.withMoney(s.money().withGemTier(v)), IRONMAN),
							new Choice<>("Gemstone Crystals", "Crystals from crystal shafts. They can't be sold, so pick what one counts for.", List.of(
									new Option<>(Crystals.PERFECT_MINUS_FLAWLESS, "Perfect minus 5 Flawless",
											"The Perfect gem's price minus 5 Flawless of that gem."),
									new Option<>(Crystals.ZERO, "Zero", "Crystals add no coins.")),
									s -> s.money().crystals(), (s, v) -> s.withMoney(s.money().withCrystals(v)), IRONMAN))),
					new Section("Metal", List.of(
							new Choice<>("Metal tier", "Tungsten mined in Tungsten shafts and Umber in Umber shafts count as this tier. "
									+ "Metal from corpses keeps its own price.", List.of(
											new Option<>(MetalTier.ENCHANTED, "Enchanted", "Every 160 count as 1 Enchanted. Crafting is free."),
											new Option<>(MetalTier.RAW, "Tungsten or Umber", "The price of the metal as you mined it."),
											new Option<>(MetalTier.REFINED, "Refined", "Every 160 Enchanted count as 1 Refined, an hour in the Forge.")),
									s -> s.money().metalTier(), (s, v) -> s.withMoney(s.money().withMetalTier(v)), IRONMAN),
							new Choice<>("Keys and campfires", "What a Tungsten Key, Umber Key or Portable Campfire costs you.", List.of(
									new Option<>(OwnMetal.INSTA_BUY, "Insta-buy", "Bought on the Bazaar."),
									new Option<>(OwnMetal.CRAFT, "Craft from your metal",
											"A key is 192 Enchanted Tungsten or Umber at your sell price plus a Bejeweled Handle. "
													+ "A campfire is 160 Enchanted Umber plus 16 Match-Sticks."),
									new Option<>(OwnMetal.DONT_COUNT, "Don't count", "They cost nothing. A shaft still shows how many you used.")),
									s -> s.money().ownMetal(), (s, v) -> s.withMoney(s.money().withOwnMetal(v)), IRONMAN))),
					new Section("Old shafts", List.of(
							new Choice<>("Prices for old shafts",
									"Each shaft saves its prices when it ends.", List.of(
											new Option<>(OldShafts.THAT_DAY, "That day's", "The prices saved when each shaft ended."),
											new Option<>(OldShafts.TODAY, "Today's", "Every shaft at the latest prices.")),
									s -> s.money().oldShafts(), (s, v) -> s.withMoney(s.money().withOldShafts(v))))))),
			new Category(SHAFT, "In a shaft", "minecart", "What Surveyor shows when you enter and leave a shaft.", List.of(
					new Section("Entering", List.of(
							new Toggle("Entry title", "A title when you enter a shaft: its type, corpses, fossil and Mayhem buff, "
									+ "each as soon as the game shows it.",
									"The shaft's type, corpses, fossil and Mayhem buff when you enter.", "No title when you enter a shaft.",
									s -> s.entryTitle().isShow(), (s, v) -> s.withEntryTitle(s.entryTitle().withShow(v))),
							new Number("Title time", "How long the title stays after its last new line.", "Counted from the last line it added.",
									"s", EntryTitleSettings.MIN_SECONDS, EntryTitleSettings.MAX_SECONDS,
									s -> s.entryTitle().seconds(), (s, v) -> s.withEntryTitle(s.entryTitle().withSeconds(v)), NO_TITLE),
							new Toggle("Mine or skip", "Adds Mine, Skip or Your call to the title, with what mining the shaft makes over leaving. "
									+ "From the Calculator tab, once your mining is tracked.",
									"A last line: Mine, Skip or Your call, with the gain over leaving.", "No Mine or skip line.",
									s -> s.entryTitle().isVerdict(), (s, v) -> s.withEntryTitle(s.entryTitle().withVerdict(v)), NO_TITLE),
							new Toggle("Fossil waypoints", "A box around the fossil you can mine for Fossil Essence, seen through walls, "
									+ "with how far it is. Only in shafts whose fossil Surveyor knows, gone once you mined most of it.",
									"A box around the fossil, seen through walls, with its distance.", "No fossil waypoints.",
									s -> s.waypoints().isFossil(), (s, v) -> s.withWaypoints(s.waypoints().withFossil(v)), null,
									new Setting.Swatch("Waypoint colour", s -> s.waypoints().colorRgb(),
											(s, v) -> s.withWaypoints(s.waypoints().withColor(v)))),
							new Toggle("Corpse waypoints", "Shows possible corpse locations for the current shaft and uses note-block ping "
									+ "timing to highlight the likely location, seen through walls.",
									"Possible corpse locations for this shaft.", "No corpse waypoints.",
									s -> s.waypoints().isCorpseWaypoints(),
									(s, v) -> s.withWaypoints(s.waypoints().withCorpseWaypoints(v))))),
					new Section("Leaving", List.of(
							new Choice<>("Shaft summary", "What you see when you leave a shaft. The journal saves the shaft either way.", List.of(
									new Option<>(Show.TOAST, "Toast", "A short card for a few seconds."),
									new Option<>(Show.CHAT, "Chat", "The full summary in chat."),
									new Option<>(Show.BOTH, "Both", "The card and the chat summary."),
									new Option<>(Show.OFF, "Off", "Nothing. The journal still saves the shaft.")),
									s -> s.summary().show(), (s, v) -> s.withSummary(s.summary().withShow(v))),
							new Choice<>("Toast style", "How the card looks.", List.of(
									new Option<>(Style.VANILLA, "Vanilla", "Like Minecraft's own toasts."),
									new Option<>(Style.FRAME, "Frame", "The tooltip frame the HUD boxes use."),
									new Option<>(Style.DARK, "Dark", "A dark see-through box.")),
									s -> s.summary().style(), (s, v) -> s.withSummary(s.summary().withStyle(v)), NO_TOAST),
							new Choice<>("Toast position", "Where the card shows up.", List.of(
									new Option<>(Position.TOP_RIGHT, "Top right", "Where Minecraft's toasts go. Slides in."),
									new Option<>(Position.MOVABLE, "Movable", "Anywhere you like. Drag it in Edit HUD.")),
									s -> s.summary().position(), (s, v) -> s.withSummary(s.summary().withPosition(v)), NO_TOAST),
							new Number("Toast time", "How long the card stays. Minecraft's Notification Time setting stretches it.",
									"How long the card stays.", "s", SummarySettings.MIN_SECONDS, SummarySettings.MAX_SECONDS,
									s -> s.summary().seconds(), (s, v) -> s.withSummary(s.summary().withSeconds(v)), NO_TOAST))))),
			new Category(JOURNAL, "Journal", "writable_book", "The journal screen and the Calculator tab.", List.of(
					new Section("Overview", List.of(
							new Toggle("Group by day", "Sessions sit under a row per day with that day's totals.",
									"Sessions sit under a row per day with that day's totals.", "One row per session.",
									s -> s.journal().byDay(), (s, v) -> s.withJournal(s.journal().withByDay(v))))),
					new Section("Session", List.of(
							new Toggle("Pause at Base Camp spawn", "Session time and per hour numbers stop while you stand on the "
									+ "Base Camp spawn for " + Pauses.SPAWN_DELAY_MILLIS / 1000 + " seconds, and the session stays open. "
									+ "/sv pause pauses anywhere. Per hour numbers skip breaks either way: after " + Breaks.BREAK_MILLIS / 60_000
									+ " minutes without mining outside a shaft, they stop until you mine again.",
									"Paused after " + Pauses.SPAWN_DELAY_MILLIS / 1000 + " s on the Base Camp spawn.", "Only /sv pause pauses.",
									s -> s.journal().pauseAtSpawn(), (s, v) -> s.withJournal(s.journal().withPauseAtSpawn(v))))),
					new Section("Calculator (WIP)", List.of(
							new Choice<>("Key corpse loot", "What an Umber or Tungsten corpse's loot is worth on the Calculator tab and the HUD.", List.of(
									new Option<>(KeyLoot.WIKI, "Wiki table", "The wiki's loot table at your prices."),
									new Option<>(KeyLoot.OWN, "Your own average", "Your own corpses once you've looted 20. The wiki's table until then."),
									new Option<>(KeyLoot.PRISTINE_ONLY, "Pristine only", "No loot, only the Pristine it gives.")),
									s -> s.calculator().keyLoot(), (s, v) -> s.withCalculator(s.calculator().withKeyLoot(v))),
							new Choice<>("Mining numbers from", "Which mined shafts your Efficiency, ticks, Gems per block and the other "
									+ "mining numbers come from. Spawn numbers always follow the range picked on the Calculator tab.", List.of(
									new Option<>(MinedShafts.NEWEST_5, "Newest 5", "Your newest 5 mined shafts. New gear shows after about 3."),
									new Option<>(MinedShafts.NEWEST_10, "Newest 10", "Steadier. New gear shows after about 6."),
									new Option<>(MinedShafts.RANGE, "The range", "The sessions picked on the Calculator tab, like your spawn numbers.")),
									s -> s.calculator().minedShafts(), (s, v) -> s.withCalculator(s.calculator().withMinedShafts(v))),
							yellowUpTo(NumberId.CLOSE_CALL, "Yellow up to", "A shaft that makes 0 up to this over leaving shows yellow on the "
									+ "Calculator tab, the entry title and the HUD: worth a little, mine it or skip it. More shows green.",
									"Yellow from 0 to this, green above."),
							yellowUpTo(NumberId.KEY_CLOSE_CALL, "Yellow up to, on keys", "The same for the key corpse columns: a key "
									+ "corpse that makes 0 up to this shows yellow.", "Yellow from 0 to this, green above."))))),
			new Category(BADGES, "Badges", "spyglass", "Icons next to the names of Surveyor's developer, contributors and respected "
					+ "miners. Only players with Surveyor see them.", List.of(
							new Section("Badges", List.of(
									new Choice<>("Badge place", "Where the badge goes in chat, the tab list, nametags and menus. Badges are always on.",
											List.of(
													new Option<>(Placement.FRONT, "At the front",
															"In front of the whole chat line and tab list entry, in front of the rank and name in menus "
																	+ "and on nametags."),
													new Option<>(Placement.BEFORE_NAME, "Before the name", "Between the rank and the name."),
													new Option<>(Placement.AFTER, "After everything",
															"After the name and Hypixel's symbols: before the colon in chat, at the end of the "
																	+ "tab list entry and nametag.")),
											s -> s.badges().placement(), (s, v) -> s.withBadges(s.badges().withPlacement(v))))))),
			new Category(DEV, "Bug reports", "spider_eye", "For reporting a bug and for testing. You can leave these alone.", List.of(
					new Section("Report a bug", List.of(
							new Action(MAKE_REPORT, "Make a report", "Shows what we need to find a bug or explain a number: a session's "
									+ "shafts and coins, the calculator, the HUD, your settings, errors and mods. You see all of it before "
									+ "it's copied, then paste it in a Discord DM to @forenick or your GitHub issue. Names are masked, "
									+ "nothing is sent.",
									"You see everything before it's copied. Names are masked, nothing is sent.", "Make a report"))),
					new Section("Game log", List.of(
							new Action(OPEN_LOGS, "Game logs folder", "Opens skysurveyor/logs in your file manager. Send the newest "
									+ "game log to @forenick on Discord or add it to your GitHub issue.",
									"Opens skysurveyor/logs, where your game logs are.", "Open folder"),
							new Choice<>("Auto-log", "Logs what the game shows you to a file in skysurveyor/logs, for bug "
									+ "reports. A game log shows what went wrong. Names are masked and it stays on your PC unless you "
									+ "send it. While it's on, Controls has a key that marks a moment in the game log, from the next "
									+ "start.", List.of(
											new Option<>(AutoRecord.OFF, "Off", "Only /sv log start logs."),
											new Option<>(AutoRecord.MINING_AREAS, "Mining areas",
													"Starts when you mine in the Dwarven Mines or a shaft, stops when your session ends.")),
									s -> s.dev().autoRecord(), (s, v) -> s.withDev(s.dev().withAutoRecord(v))),
							new Choice<>("Keep game logs", "Auto-logs older than this are deleted when the game starts, and the "
									+ "oldest go once they pass 50 MB together. Game logs you started yourself always stay.", List.of(
											new Option<>(KeepRecordings.DAYS_7, "7 days", "About 1.5 MB per hour played, 50 MB at most."),
											new Option<>(KeepRecordings.DAYS_30, "30 days", "About 1.5 MB per hour played, 50 MB at most."),
											new Option<>(KeepRecordings.DAYS_90, "90 days", "About 1.5 MB per hour played, 50 MB at most."),
											new Option<>(KeepRecordings.FOREVER, "Forever", "Never deleted, no size limit.")),
									s -> s.dev().keepRecordings(), (s, v) -> s.withDev(s.dev().withKeepRecordings(v)), NO_AUTO),
							new Toggle("Log screens", "Game logs also note what menus like Sell Sacks show. Your own inventory isn't logged.",
									"Menus like Sell Sacks are logged too. Never your inventory.", "Menus aren't logged.",
									s -> s.dev().isRecordScreens(), (s, v) -> s.withDev(s.dev().withRecordScreens(v))),
							new Toggle("Anonymize game logs", "Player names in new game logs become Player1, Player2 and so on, "
									+ "yours becomes You. Names that are also SkyBlock words stay.",
									"Names become Player1, Player2. Yours becomes You.", "Game logs keep player names.",
									s -> s.dev().isAnonymize(), (s, v) -> s.withDev(s.dev().withAnonymize(v))))),
					new Section("Debug", List.of(
							new Toggle("Debug overlay", "A box in the top left with what Surveyor sees right now: area, shaft, session, "
									+ "spawn timer, last event, errors, prices, ping and game log. /sv debug log lists the last events.",
									"A box in the top left with what Surveyor sees right now.", "No debug box.",
									s -> s.dev().isDebugOverlay(), (s, v) -> s.withDev(s.dev().withDebugOverlay(v)))))), true));

	private SettingsList() {
	}

	public enum Preview {
		TOAST, TITLE, WAYPOINT
	}

	// listed ones only, pbs stay. game logs too, else the next start deletes the ones u kept
	public static Settings resetAll(Settings settings) {
		DevSettings dev = settings.dev();
		for (Category category : CATEGORIES) settings = category.reset(settings);
		return withLogs(settings, dev.autoRecord(), dev.keepRecordings());
	}

	public static boolean allDefault(Settings settings) {
		Settings logs = withLogs(settings, DevSettings.DEFAULTS.autoRecord(), DevSettings.DEFAULTS.keepRecordings());
		return CATEGORIES.stream().allMatch(c -> c.isDefault(logs));
	}

	private static Settings withLogs(Settings settings, AutoRecord auto, KeepRecordings keep) {
		return settings.withDev(settings.dev().withAutoRecord(auto).withKeepRecordings(keep));
	}

	// by name, test checks they exist. null = none
	public static Preview preview(Setting setting) {
		return switch (setting.name()) {
			case "Shaft summary", "Toast style", "Toast position", "Toast time" -> Preview.TOAST;
			case "Entry title", "Title time", "Mine or skip" -> Preview.TITLE;
			case "Fossil waypoints" -> Preview.WAYPOINT;
			default -> null;
		};
	}

	public static String label(Object value) {
		for (Category category : CATEGORIES) {
			for (Setting setting : category.settings()) {
				if (!(setting instanceof Choice<?> choice)) continue;
				for (Option<?> option : choice.options()) {
					if (option.value().equals(value)) return option.label();
				}
			}
		}
		return String.valueOf(value);
	}
}
