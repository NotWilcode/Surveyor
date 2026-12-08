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
import dev.skysurveyor.settings.LooksSettings.Accent;
import dev.skysurveyor.settings.LooksSettings.Look;
import dev.skysurveyor.settings.LooksSettings.Snow;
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
				List<Setting> hits = whole ? section.settings() : section.settings().stream().filter(s -> s.matches(query) || inInfo(s, q)).toList();
				if (!hits.isEmpty()) kept.add(new Section(section.name(), hits));
			}
			return new Category(id, name, icon, description, kept, apart);
		}

		private static boolean inInfo(Setting setting, String q) {
			String info = info(setting);
			return !q.isEmpty() && info != null && info.toLowerCase(Locale.ROOT).contains(q);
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
	public static final String MINING = "mining";
	public static final String JOURNAL = "journal";
	public static final String BADGES = "badges";
	public static final String LOOKS = "looks";
	public static final String DEV = "dev";
	public static final String MAKE_REPORT = "make_report";
	public static final String OPEN_LOGS = "open_logs";

	// alert rows, AlertSound + AlertText find their row by these
	public static final String READY_SOUND = "Ready sound";
	public static final String READY_TITLE = "Ready title";
	public static final String HOLD_BOOST = "Hold your boost";
	public static final String PITY_ALERT = "Pity stuck alert";
	public static final String EFFECT_ALERT = "Effect ran out alert";
	public static final String DEPLOYABLE_ALERT = "Deployable alert";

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
	// fold only, the rows mean nothing w/ it off
	private static final Unused NO_LOOK = new Unused(s -> s.looks().look() == Look.OFF, null, true);
	private static final Unused NO_AUTO = new Unused(s -> s.dev().autoRecord() == AutoRecord.OFF, null, true);

	public static final List<Category> CATEGORIES = List.of(
			new Category(MONEY, "Coins", "gold_nugget", "How your drops count as coins.", List.of(
					new Section("Profile", List.of(
							new Toggle("Ironman", "NPC prices only, for Ironman profiles.",
									"Everything counts at NPC sell prices.", "Bazaar and lowest BIN prices.",
									s -> s.money().isIronman(), (s, v) -> s.withMoney(s.money().withIronman(v))))),
					new Section("Selling", List.of(
							new Choice<>("Sell price", "The Bazaar price your drops count at.", List.of(
									new Option<>(SellPrice.INSTA_SELL, "Insta-sell", "What you get right away: the highest buy order."),
									new Option<>(SellPrice.SELL_OFFER, "Sell offer", "The lowest sell offer. More coins, but you wait."),
									new Option<>(SellPrice.BEST, "Insta-sell or NPC", "Whichever pays more.")),
									s -> s.money().sellPrice(), (s, v) -> s.withMoney(s.money().withSellPrice(v)), IRONMAN),
							new Number("Bazaar tax", "Taken off Bazaar sales, not lowest BIN or NPC.", "Taken off Bazaar sales.", "%", 0, 100,
									s -> s.money().bazaarTax(), (s, v) -> s.withMoney(s.money().withBazaarTax(v)), IRONMAN))),
					new Section("Gems", List.of(
							new Choice<>("Gem tier", "Rough, Flawed and Fine count as this tier.", List.of(
									new Option<>(GemTier.FLAWLESS, "Flawless", "80 Fine count as 1 Flawless."),
									new Option<>(GemTier.FINE, "Fine", "At the Fine price.")),
									s -> s.money().gemTier(), (s, v) -> s.withMoney(s.money().withGemTier(v)), IRONMAN),
							new Choice<>("Gemstone Crystals", "What a Gemstone Crystal counts for.", List.of(
									new Option<>(Crystals.PERFECT_MINUS_FLAWLESS, "Perfect minus 5 Flawless",
											"The Perfect gem's price minus 5 Flawless of that gem."),
									new Option<>(Crystals.ZERO, "Zero", "Crystals add no coins.")),
									s -> s.money().crystals(), (s, v) -> s.withMoney(s.money().withCrystals(v)), IRONMAN))),
					new Section("Metal", List.of(
							new Choice<>("Metal tier", "What mined Tungsten and Umber count as.", List.of(
											new Option<>(MetalTier.ENCHANTED, "Enchanted", "160 count as 1 Enchanted."),
											new Option<>(MetalTier.RAW, "Tungsten or Umber", "As you mined it."),
											new Option<>(MetalTier.REFINED, "Refined", "160 Enchanted count as 1 Refined.")),
									s -> s.money().metalTier(), (s, v) -> s.withMoney(s.money().withMetalTier(v)), IRONMAN),
							new Choice<>("Keys and campfires", "What your keys and campfires cost.", List.of(
									new Option<>(OwnMetal.INSTA_BUY, "Insta-buy", "Bought on the Bazaar."),
									new Option<>(OwnMetal.CRAFT, "Craft from your metal",
											"Made from your own metal at your sell price."),
									new Option<>(OwnMetal.DONT_COUNT, "Don't count",
											"They cost nothing.")),
									s -> s.money().ownMetal(), (s, v) -> s.withMoney(s.money().withOwnMetal(v)), IRONMAN))),
					new Section("Old shafts", List.of(
							new Choice<>("Prices for old shafts",
									"Each shaft saves its prices when it ends.", List.of(
											new Option<>(OldShafts.THAT_DAY, "That day's", "The prices saved when each shaft ended."),
											new Option<>(OldShafts.TODAY, "Today's", "Every shaft at the latest prices.")),
									s -> s.money().oldShafts(), (s, v) -> s.withMoney(s.money().withOldShafts(v))))))),
			new Category(SHAFT, "In a shaft", "minecart", "What shows when you enter and leave a shaft.", List.of(
					new Section("Entering", List.of(
							new Toggle("Entry title", "A title with the shaft's type, corpses, fossil and Mayhem buff.",
									"Type, corpses, fossil and Mayhem buff when you enter.", "No title.",
									s -> s.entryTitle().isShow(), (s, v) -> s.withEntryTitle(s.entryTitle().withShow(v))),
							new Number("Title time", "How long the title stays after its last line.", "After its last line.",
									"s", EntryTitleSettings.MIN_SECONDS, EntryTitleSettings.MAX_SECONDS,
									s -> s.entryTitle().seconds(), (s, v) -> s.withEntryTitle(s.entryTitle().withSeconds(v)), NO_TITLE),
							new Toggle("Mine or skip", "Adds Mine, Skip or Your call to the title.",
									"Mine, Skip or Your call, with the gain over leaving.", "No Mine or skip line.",
									s -> s.entryTitle().isVerdict(), (s, v) -> s.withEntryTitle(s.entryTitle().withVerdict(v)), NO_TITLE),
							new Toggle("Fossil waypoints", "A box around the fossil, seen through walls.",
									"A box around the fossil with its distance.", "No fossil waypoints.",
									s -> s.waypoints().isFossil(), (s, v) -> s.withWaypoints(s.waypoints().withFossil(v)), null,
									new Setting.Swatch("Waypoint colour", s -> s.waypoints().colorRgb(),
											(s, v) -> s.withWaypoints(s.waypoints().withColor(v)))))),
					new Section("Leaving", List.of(
							new Choice<>("Shaft summary", "What you see when you leave a shaft.", List.of(
									new Option<>(Show.TOAST, "Toast", "A short card."),
									new Option<>(Show.CHAT, "Chat", "The full summary in chat."),
									new Option<>(Show.BOTH, "Both", "The card and the chat summary."),
									new Option<>(Show.OFF, "Off", "Nothing. The journal still saves it.")),
									s -> s.summary().show(), (s, v) -> s.withSummary(s.summary().withShow(v))),
							new Choice<>("Toast style", "How the card looks.", List.of(
									new Option<>(Style.VANILLA, "Vanilla", "Like Minecraft's own toasts."),
									new Option<>(Style.FRAME, "Frame", "The tooltip frame the HUD boxes use."),
									new Option<>(Style.DARK, "Dark", "A dark see-through box.")),
									s -> s.summary().style(), (s, v) -> s.withSummary(s.summary().withStyle(v)), NO_TOAST),
							new Choice<>("Toast position", "Where the card shows up.", List.of(
									new Option<>(Position.TOP_RIGHT, "Top right", "Where Minecraft's toasts go."),
									new Option<>(Position.MOVABLE, "Movable", "Drag it in Edit HUD.")),
									s -> s.summary().position(), (s, v) -> s.withSummary(s.summary().withPosition(v)), NO_TOAST),
							new Number("Toast time", "How long the card stays.",
									"How long the card stays.", "s", SummarySettings.MIN_SECONDS, SummarySettings.MAX_SECONDS,
									s -> s.summary().seconds(), (s, v) -> s.withSummary(s.summary().withSeconds(v)), NO_TOAST))))),
			new Category(MINING, "Mining", "diamond_pickaxe", "Pickaxe ability, pity and mining alerts.", List.of(
					new Section("Pickaxe ability", List.of(
							new Toggle(READY_SOUND, "A sound when your ability is ready and you're mining.",
									"A sound when it's ready and you're mining.", "No sound.",
									s -> s.mining().isReadySound(), (s, v) -> s.withMining(s.mining().withReadySound(v))),
							new Toggle(READY_TITLE, "A title when your ability is ready and you're mining.",
									"A title when it's ready and you're mining.", "No title.",
									s -> s.mining().isReadyTitle(), (s, v) -> s.withMining(s.mining().withReadyTitle(v))),
							new Toggle(HOLD_BOOST, "A title when a boost used now won't be back before you freeze.",
									"A title when a boost now won't be back in time.", "No title.",
									s -> s.mining().isHoldBoostAlert(), (s, v) -> s.withMining(s.mining().withHoldBoostAlert(v)))
					)),
					new Section("Shaft pity", List.of(
							new Toggle(PITY_ALERT, "A title when you mine but your shaft pity doesn't go up.",
									"A title when pity stops going up.", "No alert.",
									s -> s.mining().isPityAlert(), (s, v) -> s.withMining(s.mining().withPityAlert(v))))),
					new Section("Consumables", List.of(
							new Toggle(EFFECT_ALERT, "A title when a consumable runs out.",
									"A title when one runs out.", "No alert.",
									s -> s.mining().isEffectAlert(), (s, v) -> s.withMining(s.mining().withEffectAlert(v))),
							new Toggle(DEPLOYABLE_ALERT, "A title when your deployable runs out or isn't out.",
									"Titles when it runs out or isn't out.", "No alert.",
									s -> s.mining().isDeployableAlert(), (s, v) -> s.withMining(s.mining().withDeployableAlert(v))))))),
			new Category(JOURNAL, "Journal", "writable_book", "The journal screen and the Calculator tab.", List.of(
					new Section("Overview", List.of(
							new Toggle("Group by day", "Sessions under a row per day with its totals.",
									"Sessions under a row per day.", "One row per session.",
									s -> s.journal().byDay(), (s, v) -> s.withJournal(s.journal().withByDay(v))))),
					new Section("Session", List.of(
							new Toggle("Pause at Base Camp spawn", "Session time stops while you stand on the Base Camp spawn.",
									"Paused after " + Pauses.SPAWN_DELAY_MILLIS / 1000 + " s on the Base Camp spawn.", "Only /sv session pause pauses.",
									s -> s.journal().pauseAtSpawn(), (s, v) -> s.withJournal(s.journal().withPauseAtSpawn(v))))),
					new Section("Calculator (WIP)", List.of(
							new Choice<>("Key corpse loot", "What a key corpse's loot is worth.", List.of(
									new Option<>(KeyLoot.WIKI, "Wiki table", "The wiki's loot table at your prices."),
									new Option<>(KeyLoot.OWN, "Your own average", "Yours once you've looted 20."),
									new Option<>(KeyLoot.PRISTINE_ONLY, "Pristine only", "Only the Pristine it gives.")),
									s -> s.calculator().keyLoot(), (s, v) -> s.withCalculator(s.calculator().withKeyLoot(v))),
							new Choice<>("Mining numbers from", "Which mined shafts your mining numbers come from.", List.of(
									new Option<>(MinedShafts.NEWEST_5, "Newest 5", "New gear shows after about 3."),
									new Option<>(MinedShafts.NEWEST_10, "Newest 10", "Steadier, new gear shows after about 6."),
									new Option<>(MinedShafts.RANGE, "The range", "The range on the Calculator tab.")),
									s -> s.calculator().minedShafts(), (s, v) -> s.withCalculator(s.calculator().withMinedShafts(v))),
							yellowUpTo(NumberId.CLOSE_CALL, "Yellow up to", "A shaft making 0 up to this over leaving shows yellow.",
									"Yellow from 0 to this, green above."),
							yellowUpTo(NumberId.KEY_CLOSE_CALL, "Yellow up to, on keys", "The same for the key corpse columns.", "Yellow from 0 to this, green above."))))),
			new Category(BADGES, "Badges", "spyglass", "Icons by the names of Surveyor's developer, contributors and respected miners.", List.of(
							new Section("Badges", List.of(
									new Choice<>("Badge place", "Where the badge goes.",
											List.of(
													new Option<>(Placement.FRONT, "At the front",
															"In front of the line or the name."),
													new Option<>(Placement.BEFORE_NAME, "Before the name", "Between rank and name."),
													new Option<>(Placement.AFTER, "After everything",
															"After the name and Hypixel's symbols.")),
											s -> s.badges().placement(), (s, v) -> s.withBadges(s.badges().withPlacement(v))))))),
			new Category(LOOKS, "Looks", "snowball", "A Christmas look for your HUD boxes and the scoreboard.", List.of(
					new Section("Christmas", List.of(
							new Choice<>("Christmas look", "Snow, a snowman and decorations on your HUD boxes.", List.of(
											new Option<>(Look.AUTO, "Auto", "In December."),
											new Option<>(Look.ON, "On", "All year."),
											new Option<>(Look.OFF, "Off", "Your own backgrounds.")),
									s -> s.looks().look(), (s, v) -> s.withLooks(s.looks().withLook(v))),
							new Choice<>("Style", "Which decorations.", List.of(
											new Option<>(LooksSettings.Style.SNOWFALL, "Snowfall", "Deep snow, icicles and a little tree."),
											new Option<>(LooksSettings.Style.GARLAND, "Garland", "Pine garland, a bow and presents.")),
									s -> s.looks().style(), (s, v) -> s.withLooks(s.looks().withStyle(v)), NO_LOOK),
							new Choice<>("Colour", "Scarf, bow and ties.", List.of(
											accent(Accent.RED, "Red"), accent(Accent.GOLD, "Gold"), accent(Accent.AQUA, "Aqua"),
											accent(Accent.GREEN, "Green"), accent(Accent.PINK, "Pink"), accent(Accent.WHITE, "White")),
									s -> s.looks().accent(), (s, v) -> s.withLooks(s.looks().withAccent(v)), NO_LOOK),
							new Choice<>("Falling snow", "Snow falling onto the boxes.", List.of(
											new Option<>(Snow.LIGHT, "Light", "A few flakes."),
											new Option<>(Snow.HEAVY, "Heavy", "About twice as many."),
											new Option<>(Snow.OFF, "Off", "No falling snow.")),
									s -> s.looks().snow(), (s, v) -> s.withLooks(s.looks().withSnow(v)), NO_LOOK),
							new Toggle("Snowman moves", "He hops, jumps between boxes and throws snowballs.",
									"He hops, jumps between boxes and throws snowballs.", "He stands still on your biggest box.",
									s -> s.looks().isMoves(), (s, v) -> s.withLooks(s.looks().withMoves(v)), NO_LOOK),
							new Number("Opacity", "How much of the game shows through.", "Of the box backgrounds.", "%",
									LooksSettings.MIN_OPACITY, LooksSettings.MAX_OPACITY, s -> s.looks().opacity(),
									(s, v) -> s.withLooks(s.looks().withOpacity((int) Math.round(v))), NO_LOOK, 5),
							new Toggle("HUD boxes", "Boxes with a Dark or Frame background.", "Boxes with a Dark or Frame background.",
									"Your HUD boxes keep their own background.", s -> s.looks().isHud(),
									(s, v) -> s.withLooks(s.looks().withHud(v)), NO_LOOK),
							new Toggle("Scoreboard", "The sidebar on the right.", "The sidebar on the right.",
									"The sidebar keeps its black boxes.", s -> s.looks().isBoard(),
									(s, v) -> s.withLooks(s.looks().withBoard(v)), NO_LOOK))))),
			new Category(DEV, "Bug reports", "spider_eye", "For bug reports and testing.", List.of(
					new Section("Report a bug", List.of(
							new Action(MAKE_REPORT, "Make a report", "Copies what we need to find a bug.",
									"Names are masked, nothing is sent.", "Make a report"))),
					new Section("Game log", List.of(
							new Action(OPEN_LOGS, "Game logs folder", "Opens skysurveyor/logs.",
									"Where your game logs are.", "Open folder"),
							new Choice<>("Auto-log", "Logs what the game shows you, for bug reports.", List.of(
											new Option<>(AutoRecord.OFF, "Off", "Only /sv log start logs."),
											new Option<>(AutoRecord.MINING_AREAS, "Mining areas",
													"From mining in the Dwarven Mines or a shaft to the end of your session.")),
									s -> s.dev().autoRecord(), (s, v) -> s.withDev(s.dev().withAutoRecord(v))),
							new Choice<>("Keep game logs", "How long auto-logs are kept.", List.of(
											new Option<>(KeepRecordings.DAYS_7, "7 days", "50 MB at most."),
											new Option<>(KeepRecordings.DAYS_30, "30 days", "50 MB at most."),
											new Option<>(KeepRecordings.DAYS_90, "90 days", "50 MB at most."),
											new Option<>(KeepRecordings.FOREVER, "Forever", "No size limit.")),
									s -> s.dev().keepRecordings(), (s, v) -> s.withDev(s.dev().withKeepRecordings(v)), NO_AUTO),
							new Toggle("Log screens", "Also logs menus like Sell Sacks.",
									"Menus like Sell Sacks are logged too.", "Menus aren't logged.",
									s -> s.dev().isRecordScreens(), (s, v) -> s.withDev(s.dev().withRecordScreens(v))),
							new Toggle("Anonymize game logs", "Player names become Player1, Player2. Yours becomes You.",
									"Names become Player1, Player2. Yours becomes You.", "Game logs keep player names.",
									s -> s.dev().isAnonymize(), (s, v) -> s.withDev(s.dev().withAnonymize(v))))),
					new Section("Debug", List.of(
							new Toggle("Debug overlay", "A box in the top left with what Surveyor sees.",
									"A box in the top left with what Surveyor sees right now.", "No debug box.",
									s -> s.dev().isDebugOverlay(), (s, v) -> s.withDev(s.dev().withDebugOverlay(v)))))), true));

	private SettingsList() {
	}

	private static Option<Accent> accent(Accent accent, String name) {
		return new Option<>(accent, name, name + " scarf, bow and ties.", accent.rgb);
	}

	public enum Preview {
		TOAST, TITLE, WAYPOINT, PITY, EFFECT, DEPLOYABLE, HOLD, READY, LOOKS
	}

	// listed ones only, pbs stay. game logs too, else the next start deletes the ones u kept
	public static Settings resetAll(Settings settings) {
		DevSettings dev = settings.dev();
		for (Category category : CATEGORIES) settings = category.reset(settings);
		return withLogs(settings.withTitles(TitleSettings.DEFAULTS).withSounds(SoundSettings.DEFAULTS), dev.autoRecord(), dev.keepRecordings());
	}

	public static boolean allDefault(Settings settings) {
		Settings logs = withLogs(settings, DevSettings.DEFAULTS.autoRecord(), DevSettings.DEFAULTS.keepRecordings());
		return logs.titles().equals(TitleSettings.DEFAULTS) && logs.sounds().equals(SoundSettings.DEFAULTS)
				&& CATEGORIES.stream().allMatch(c -> c.isDefault(logs));
	}

	private static Settings withLogs(Settings settings, AutoRecord auto, KeepRecordings keep) {
		return settings.withDev(settings.dev().withAutoRecord(auto).withKeepRecordings(keep));
	}

	// behind the i in the help pane. by name, test checks they exist. null = none
	public static String info(Setting setting) {
		return switch (setting.name()) {
			case "Ironman" -> "Gems count as Fine, metal as Tungsten or Umber. Items with no NPC price show no coins. Keys and "
					+ "campfires cost nothing.";
			case "Gemstone Crystals" -> "They can't be sold.";
			case "Metal tier" -> "Metal from corpses keeps its own price.";
			case "Keys and campfires" -> "Crafted: a Tungsten or Umber Key is 192 Enchanted Tungsten or Umber plus a Bejeweled Handle, "
					+ "a campfire 160 Enchanted Umber plus 16 Match-Sticks. A Skeleton Key is always bought.";
			case "Mine or skip" -> "What mining the shaft makes over leaving, from the Calculator tab. Shows once your mining is tracked.";
			case "Fossil waypoints" -> "Only in shafts whose fossil Surveyor knows. Gone once you mined most of it.";
			case "Toast time" -> "Minecraft's Notification Time setting stretches it.";
			case READY_SOUND -> "Once per cooldown. If you weren't mining when it got ready, it plays when you start.";
			case READY_TITLE -> "Not while " + HOLD_BOOST + " holds it.";
			case HOLD_BOOST -> "The HUD reads Hold for spawn and no ready sound plays. The cooldown carries over when you "
					+ "leave, so a late boost is missing at your next spawn. Needs Freeze in and one full cooldown seen in a shaft.";
			case PITY_ALERT -> "Gemstones or Glacite in the Glacite Tunnels. Switching lobbies fixes it. Needs the Pity widget "
					+ "in /tab.";
			case EFFECT_ALERT -> "Pristine Potato, Filet O' Fortune, Cold Resistance and Fiesta Flask. Only in the Dwarven "
					+ "Mines, Glacite Tunnels and shafts.";
			case DEPLOYABLE_ALERT -> "In a shaft with a Will-o'-wisp or lantern on you. The none out title comes once per shaft, "
					+ "after 3s of mining.";
			case "Pause at Base Camp spawn" -> "After " + Pauses.SPAWN_DELAY_MILLIS / 1000 + " s there. /sv session pause pauses "
					+ "anywhere. Per hour numbers also skip breaks of " + Breaks.BREAK_MILLIS / 60_000 + "+ minutes without mining.";
			case "Mining numbers from" -> "Efficiency, ticks, Gems per block and the rest. Spawn numbers follow the range on the "
					+ "Calculator tab.";
			case "Yellow up to" -> "On the Calculator tab, the entry title and the HUD. More shows green.";
			case "Badge place" -> "Only players with Surveyor see badges.";
			case "Make a report" -> "A session's shafts and coins, the calculator, the HUD, your settings, errors and mods. You see it "
					+ "all before it's copied. Paste it in a Discord DM to @forenick or your GitHub issue.";
			case "Game logs folder" -> "Send the newest one to @forenick on Discord or add it to your GitHub issue.";
			case "Auto-log" -> "Names are masked and it stays on your PC. While it's on, Controls has a key that marks a moment.";
			case "Keep game logs" -> "Checked when the game starts. Game logs you started yourself always stay.";
			case "Log screens" -> "Never your own inventory.";
			case "Debug overlay" -> "/sv debug log lists the last events.";
			case "Christmas look" -> "Auto goes by your computer's date.";
			default -> null;
		};
	}

	// by name, test checks they exist. null = none
	public static Preview preview(Setting setting) {
		return switch (setting.name()) {
			case "Shaft summary", "Toast style", "Toast position", "Toast time" -> Preview.TOAST;
			case "Entry title", "Title time", "Mine or skip" -> Preview.TITLE;
			case "Fossil waypoints" -> Preview.WAYPOINT;
			case READY_TITLE -> Preview.READY;
			case PITY_ALERT -> Preview.PITY;
			case HOLD_BOOST -> Preview.HOLD;
			case EFFECT_ALERT -> Preview.EFFECT;
			case DEPLOYABLE_ALERT -> Preview.DEPLOYABLE;
			case "Christmas look", "Style", "Colour", "Falling snow", "Snowman moves", "Opacity", "HUD boxes", "Scoreboard" -> Preview.LOOKS;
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
