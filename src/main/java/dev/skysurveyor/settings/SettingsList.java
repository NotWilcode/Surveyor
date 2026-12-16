package dev.skysurveyor.settings;

import java.util.AbstractList;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import dev.skysurveyor.api.look.LookAddon;
import dev.skysurveyor.api.look.LookAddonRegistry;
import dev.skysurveyor.calc.GameData;
import dev.skysurveyor.calc.NumberId;
import dev.skysurveyor.mining.EntryCooldown;
import dev.skysurveyor.settings.BadgeSettings.Placement;
import dev.skysurveyor.settings.CalculatorSettings.KeyLoot;
import dev.skysurveyor.settings.CalculatorSettings.MinedShafts;
import dev.skysurveyor.settings.DevSettings.AutoRecord;
import dev.skysurveyor.settings.DevSettings.KeepRecordings;
import dev.skysurveyor.settings.EntryTitleSettings.ShowIn;
import dev.skysurveyor.settings.LooksSettings.Accent;
import dev.skysurveyor.settings.LooksSettings.Look;
import dev.skysurveyor.settings.LooksSettings.Snow;
import dev.skysurveyor.settings.MoneySettings.Crystals;
import dev.skysurveyor.settings.MoneySettings.GemTier;
import dev.skysurveyor.settings.MoneySettings.MetalTier;
import dev.skysurveyor.settings.MoneySettings.OldShafts;
import dev.skysurveyor.settings.MoneySettings.OwnMetal;
import dev.skysurveyor.settings.MoneySettings.RareDrops;
import dev.skysurveyor.settings.MoneySettings.SellPrice;
import dev.skysurveyor.settings.MoneySettings.UpgradePrice;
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
	// Edit on its row opens PerItemScreen
	public static final String PER_ITEM = "per_item";

	// alert rows, AlertSound + AlertText find their row by these
	public static final String READY_ALERT = "Ability ready alert";
	public static final String HOLD_BOOST = "Hold your boost";
	public static final String SWAP_DRILL = "Swap drill alert";
	public static final String PITY_ALERT = "Pity stuck alert";
	public static final String EFFECT_ALERT = "Effect ran out alert";
	public static final String DEPLOYABLE_ALERT = "Deployable alert";
	public static final String GOAL_ALERT = "Goal reached alert";
	public static final String COOLDOWN_ALERT = "Shaft cooldown";
	public static final String BLOCK_EARLY_ENTRY = "Block early entry";
	public static final String LEVEL_UP_ALERT = "Mining level up";
	public static final String ENTRY_TITLE = "Entry title";
	// Edit on its row opens EntryTitleScreen
	public static final String ENTRY_TITLE_PANEL = "entryTitle";
	public static final String CORPSE_WAYPOINTS = "Corpse waypoints";
	public static final String PORTAL_WAYPOINT = "Portal waypoint";
	// Edit on its row opens PortalScreen
	public static final String PORTAL_PANEL = "portal";
	// saved key stays ownMetal
	public static final String COSTS = "Keys, campfires and consumables";

	// PriceRules: ironman skips these. old shafts still picks saved vs todays npc
	// was "Your call" on the calculator page (review 12-03). typed map key stays
	private static Number yellowUpTo(NumberId id, String name, String description, String line) {
		return new Number(name, description, line, Number.COINS, 0, YELLOW_MAX, s -> s.calculator().typedOr(id, start(id)),
				(s, v) -> s.withCalculator(s.calculator().withSetting(id, v, start(id))));
	}

	// perk lvl slider, same typed map
	private static Number level(NumberId id, String line) {
		return new Number(id.displayName(), line, line, "", 0, id.levels(), s -> s.calculator().typedOr(id, start(id)),
				(s, v) -> s.withCalculator(s.calculator().withSetting(id, v, start(id))), null, 1);
	}

	private static double start(NumberId id) {
		return GameData.defaults().start(id.key());
	}

	// so a typo cant blow the table up. display choice
	private static final double YELLOW_MAX = 1e9;

	private static final Unused IRONMAN = new Unused(s -> s.money().isIronman(), "Not used while Ironman is on");
	// typed prices fold under the costs row
	private static final Unused NO_TOAST = new Unused(s -> !s.summary().show().toast(), "Not used while the toast is off", true);
	private static final Unused NO_TITLE = new Unused(s -> !s.entryTitle().isShow(), "Not used while the entry title is off", true);
	// fold only: old auto recordings still get deleted w/ it off
	// fold only, the rows mean nothing w/ it off
	private static final Unused NO_LOOK = new Unused(s -> s.looks().isOff(), null, true);
	private static final Unused NO_SEASONAL = new Unused(s -> !s.looks().isSeasonal(), null, true);
	private static final List<Option<String>> LOOK_OPTIONS = new AbstractList<>() {
		@Override
		public Option<String> get(int index) {
			return lookOptions().get(index);
		}

		@Override
		public int size() {
			return lookOptions().size();
		}
	};
	private static final Unused NO_AUTO = new Unused(s -> s.dev().autoRecord() == AutoRecord.OFF, null, true);

	public static final List<Category> CATEGORIES = List.of(
			new Category(MONEY, "Coins", "gold_nugget", "How your drops count as coins.", List.of(
					new Section("Profile", List.of(
							new Toggle("Ironman", "NPC prices only, for Ironman profiles.",
									"NPC prices only, for Ironman profiles.",
									s -> s.money().isIronman(), (s, v) -> s.withMoney(s.money().withIronman(v))))),
					new Section("Selling", List.of(
							new Choice<>("Sell price", "The Bazaar price your drops count at.", List.of(
									new Option<>(SellPrice.INSTA_SELL, "Insta-sell", "What you get right away: the highest buy order."),
									new Option<>(SellPrice.SELL_OFFER, "Sell offer", "The lowest sell offer. More coins, but you wait."),
									new Option<>(SellPrice.BEST, "Insta-sell or NPC", "Whichever pays more.")),
									s -> s.money().sellPrice(), (s, v) -> s.withMoney(s.money().withSellPrice(v)), IRONMAN),
							new Number("Bazaar tax", "Taken off Bazaar sales, not lowest BIN or NPC.", "Taken off Bazaar sales.", "%", 0, 100,
									s -> s.money().bazaarTax(), (s, v) -> s.withMoney(s.money().withBazaarTax(v)), IRONMAN),
							// not greyed w/ ironman, the switches still work
							new Action(PER_ITEM, "Per item", "Price and counting per drop.", "Price and counting per drop.", "Edit"))),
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
											new Option<>(MetalTier.REFINED, "Refined", "160 Enchanted count as 1 Refined."),
											new Option<>(MetalTier.PLATE, "Plate", "640 Enchanted + 1 Amalgamation count as 1 Plate.")),
									s -> s.money().metalTier(), (s, v) -> s.withMoney(s.money().withMetalTier(v)), IRONMAN))),
					new Section("Costs", List.of(
							new Choice<>(COSTS, "Where their price comes from.", List.of(
									new Option<>(OwnMetal.INSTA_BUY, "Insta-buy", "Bought on the Bazaar."),
									new Option<>(OwnMetal.CRAFT, "Craft from your metal",
											"Keys and campfires made from your own metal at your sell price."),
									new Option<>(OwnMetal.DONT_COUNT, "Don't count",
											"They cost nothing.")),
									s -> s.money().ownMetal(), (s, v) -> s.withMoney(s.money().withOwnMetal(v)), IRONMAN))),
					new Section("Upgrades", List.of(
							new Choice<>("Upgrade prices", "What the Progression tab pays for an upgrade.", List.of(
									new Option<>(UpgradePrice.INSTA_BUY, "Insta-buy", "The lowest sell offer."),
									new Option<>(UpgradePrice.BUY_ORDER, "Buy order", "The highest buy order.")),
									s -> s.money().upgradePrices(), (s, v) -> s.withMoney(s.money().withUpgradePrices(v))),
							new Toggle(GOAL_ALERT, "A title when you've made the coins for your goal.",
									"A title when you've made the coins for your goal.",
									s -> s.mining().isGoalAlert(), (s, v) -> s.withMining(s.mining().withGoalAlert(v))))),
					new Section("Corpses", List.of(
							new Choice<>("Rare corpse drops in Coins / h", "Skeleton Keys and other rare loot.", List.of(
									new Option<>(RareDrops.AT_AVG, "At their avg", "Each corpse counts its average rare loot."),
									new Option<>(RareDrops.AS_DROPPED, "As dropped", "What each corpse really dropped.")),
									s -> s.money().rareDropsUsed(), (s, v) -> s.withMoney(s.money().withRareDrops(v))),
							new Toggle("Vanguard sales", "Coins from trades after a Vanguard shaft count.",
									"Coins from trades after a Vanguard shaft count.",
									s -> s.money().vanguardSalesOn(), (s, v) -> s.withMoney(s.money().withVanguardSales(v)), null, null,
									new Number("Within", "How long after you leave the shaft.", "", " min", MoneySettings.MIN_VANGUARD_MINUTES,
											MoneySettings.MAX_VANGUARD_MINUTES, s -> s.money().vanguardMinutesUsed(),
											(s, v) -> s.withMoney(s.money().withVanguardMinutes((int) Math.round(v))))))),
					new Section("Old shafts", List.of(
							new Choice<>("Prices for old shafts",
									"Which prices your past shafts count at.", List.of(
											new Option<>(OldShafts.THAT_DAY, "That day's", "The prices saved when each shaft ended."),
											new Option<>(OldShafts.TODAY, "Today's", "Every shaft at the latest prices.")),
									s -> s.money().oldShafts(), (s, v) -> s.withMoney(s.money().withOldShafts(v))))))),
			new Category(SHAFT, "In a shaft", "minecart", "What shows when you enter and leave a shaft.", List.of(
					new Section("Entering", List.of(
							new Toggle(ENTRY_TITLE, "Your shaft, its corpses and buffs when you enter.",
									"Your shaft, its corpses and buffs when you enter.",
									s -> s.entryTitle().isShow(), (s, v) -> s.withEntryTitle(s.entryTitle().withShow(v)), null, null, null,
									ENTRY_TITLE_PANEL, new Choice<>("Show in", "Where the entry title shows.",
											List.of(new Option<>(ShowIn.TITLE, ShowIn.TITLE.label, ShowIn.TITLE.tip),
													new Option<>(ShowIn.CHAT, ShowIn.CHAT.label, ShowIn.CHAT.tip),
													new Option<>(ShowIn.BOTH, ShowIn.BOTH.label, ShowIn.BOTH.tip)),
											s -> s.entryTitle().showIn(), (s, v) -> s.withEntryTitle(s.entryTitle().withShowIn(v)))),
							new Number("Title time", "How long the title stays after its last line.", "How long it stays after its last line.",
									"s", EntryTitleSettings.MIN_SECONDS, EntryTitleSettings.MAX_SECONDS,
									s -> s.entryTitle().seconds(), (s, v) -> s.withEntryTitle(s.entryTitle().withSeconds(v)), NO_TITLE),
							new Toggle("Mine or skip", "Says in the entry title if the shaft is worth mining.",
									"Says in the entry title if the shaft is worth mining.",
									s -> s.entryTitle().isVerdict(), (s, v) -> s.withEntryTitle(s.entryTitle().withVerdict(v)), NO_TITLE),
							new Toggle("Fossil waypoints", "A box around the fossil, seen through walls.",
									"A box around the fossil, seen through walls.",
									s -> s.waypoints().isFossil(), (s, v) -> s.withWaypoints(s.waypoints().withFossil(v)), null,
									new Setting.Swatch("Waypoint colour", s -> s.waypoints().colorRgb(),
											(s, v) -> s.withWaypoints(s.waypoints().withColor(v)))),
							new Toggle(CORPSE_WAYPOINTS, "Marks corpses you see or your Organ Donor finds, and spots left to check.",
									"Marks corpses you see or your Organ Donor finds, and spots left to check.",
									s -> s.waypoints().isCorpse(), (s, v) -> s.withWaypoints(s.waypoints().withCorpse(v)), null,
									new Setting.Swatch("Box colour", s -> s.waypoints().corpseRgb(),
											(s, v) -> s.withWaypoints(s.waypoints().withCorpseColor(v)))))),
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
			new Category(MINING, "Mining", "diamond_pickaxe", "Pickaxe ability, shaft spawn and mining alerts.", List.of(
					new Section("Pickaxe ability", List.of(
							new Toggle(READY_ALERT, "A title and sound when your ability is ready.",
									"A title and sound when your ability is ready.",
									s -> s.mining().isReadyAlert(), (s, v) -> s.withMining(s.mining().withReadyAlert(v))),
							new Toggle(HOLD_BOOST, "A title when a boost used now won't be back for your next spawn.",
									"A title when a boost used now won't be back for your next spawn.",
									s -> s.mining().isHoldBoostAlert(), (s, v) -> s.withMining(s.mining().withHoldBoostAlert(v))))),
					new Section("Shaft spawn", List.of(
							new Toggle(PITY_ALERT, "A title when you mine but your shaft pity doesn't go up.",
									"A title when you mine but your shaft pity doesn't go up.",
									s -> s.mining().isPityAlert(), (s, v) -> s.withMining(s.mining().withPityAlert(v))),
							new Toggle(PORTAL_WAYPOINT, "Shows the way to your shaft portal.",
									"Shows the way to your shaft portal.",
									s -> s.portal().isShow(), (s, v) -> s.withPortal(s.portal().withShow(v)), null, null, null, PORTAL_PANEL),
							new Toggle(COOLDOWN_ALERT, "A title and sound when you can enter a shaft again.",
									"A title and sound when you can enter a shaft again.",
									s -> s.mining().isCooldownAlert(), (s, v) -> s.withMining(s.mining().withCooldownAlert(v)), null, null,
									new Number("Length", "From your last shaft entry.", "", "s", EntryCooldown.MIN_SECONDS, EntryCooldown.MAX_SECONDS,
											s -> s.mining().cooldownSeconds(), (s, v) -> s.withMining(s.mining().withCooldownSeconds((int) Math.round(v))))),
							new Toggle(BLOCK_EARLY_ENTRY, "Enter Mineshaft does nothing while the cooldown runs.",
									"Enter Mineshaft does nothing while the cooldown runs.",
									s -> s.mining().isBlockEarlyEntry(), (s, v) -> s.withMining(s.mining().withBlockEarlyEntry(v))))),
					new Section("Mining XP", List.of(
							new Toggle(LEVEL_UP_ALERT, "A title and sound for each Mining level past 60.",
									"A title and sound for each Mining level past 60.",
									s -> s.mining().isLevelUpAlert(), (s, v) -> s.withMining(s.mining().withLevelUpAlert(v))))),
					new Section("Cold", List.of(
							new Toggle(SWAP_DRILL, "A title to swap drills when your Cold reaches this.",
									"A title to swap drills when your Cold reaches this.",
									s -> s.mining().isSwapDrillAlert(), (s, v) -> s.withMining(s.mining().withSwapDrillAlert(v)), null, null,
									new Number("At Cold", "The Cold that sets it off.", "", "", MiningSettings.MIN_COLD, MiningSettings.MAX_COLD,
											s -> s.mining().swapDrillCold(), (s, v) -> s.withMining(s.mining().withSwapDrillCold((int) Math.round(v))))))),
					new Section("Consumables", List.of(
							new Toggle(EFFECT_ALERT, "A title when a potato, Filet, potion or Flask runs out.",
									"A title when a potato, Filet, potion or Flask runs out.",
									s -> s.mining().isEffectAlert(), (s, v) -> s.withMining(s.mining().withEffectAlert(v))),
							new Toggle(DEPLOYABLE_ALERT, "A title when your Will-o'-wisp or lantern runs out or isn't placed.",
									"A title when your Will-o'-wisp or lantern runs out or isn't placed.",
									s -> s.mining().isDeployableAlert(), (s, v) -> s.withMining(s.mining().withDeployableAlert(v))))))),
			new Category(JOURNAL, "Journal", "writable_book", "The journal screen and the Calculator tab.", List.of(
					new Section("Overview", List.of(
							new Toggle("Group by day", "Sessions under a row per day with its totals.",
									"Sessions under a row per day with its totals.",
									s -> s.journal().byDay(), (s, v) -> s.withJournal(s.journal().withByDay(v))))),
					new Section("Session", List.of(
							new Toggle("Group shafts not mined", "Shafts you didn't mine go in one row at the bottom.",
									"Shafts you didn't mine go in one row at the bottom.",
									s -> s.journal().groupNotMined(), (s, v) -> s.withJournal(s.journal().withGroupNotMined(v))))),
					new Section("Tracking", List.of(
							new Toggle("Pause at Base Camp spawn", "Session time stops while you stand on the Base Camp spawn.",
									"Session time stops while you stand on the Base Camp spawn.",
									s -> s.journal().pauseAtSpawn(), (s, v) -> s.withJournal(s.journal().withPauseAtSpawn(v)), null, null,
									new Number("After", "How long you stand there first.", "", "s", JournalSettings.MIN_PAUSE, JournalSettings.MAX_PAUSE,
											s -> s.journal().pauseSeconds(), (s, v) -> s.withJournal(s.journal().withPauseSeconds((int) Math.round(v))))),
							new Number("Break after", "Time without mining past this is left out of per hour numbers.",
									"Time without mining past this is left out of per hour numbers.", " min", JournalSettings.MIN_BREAK / 60.0,
									JournalSettings.MAX_BREAK / 60.0, s -> Math.round(s.journal().breakSeconds() / 0.6) / 100.0,
									(s, v) -> s.withJournal(s.journal().withBreakSeconds((int) Math.round(v * 60)))),
							new Number("New session after", "A new session starts after this long without mining or shafts.", "A new session starts after this long without mining or shafts.", " min",
									JournalSettings.MIN_SESSION, JournalSettings.MAX_SESSION, s -> s.journal().sessionMinutes(),
									(s, v) -> s.withJournal(s.journal().withSessionMinutes((int) Math.round(v)))))),
					new Section("Calculator (WIP)", List.of(
							new Choice<>("Key corpse loot", "What a key corpse's loot is worth.", List.of(
									new Option<>(KeyLoot.WIKI, "Wiki table", "The wiki's average at your prices."),
									new Option<>(KeyLoot.COMMON, "Common drops only", "The wiki's table without the rare drops."),
									new Option<>(KeyLoot.OWN, "Your own average", "Yours once you've looted 20."),
									new Option<>(KeyLoot.PRISTINE_ONLY, "Pristine only", "Only the Pristine it gives.")),
									s -> s.calculator().keyLoot(), (s, v) -> s.withCalculator(s.calculator().withKeyLoot(v))),
							new Choice<>("Mining numbers from", "Which mined shafts your mining numbers come from.", List.of(
									new Option<>(MinedShafts.NEWEST_5, "Newest 5", "New gear shows after about 3."),
									new Option<>(MinedShafts.NEWEST_10, "Newest 10", "Steadier, new gear shows after about 6."),
									new Option<>(MinedShafts.RANGE, "The range", "The range on the Calculator tab.")),
									s -> s.calculator().minedShafts(), (s, v) -> s.withCalculator(s.calculator().withMinedShafts(v))),
							yellowUpTo(NumberId.CLOSE_CALL, "Yellow up to", "A shaft making 0 up to this over leaving shows yellow.",
									"A shaft making less than this over leaving shows yellow."),
							yellowUpTo(NumberId.KEY_CLOSE_CALL, "Yellow up to, on keys", "The same for the key corpse columns.", "The same for the key corpse columns."),
							level(NumberId.REFINED_MIND, "Your level from Doug's shop at the Carnival."),
							level(NumberId.GLOSSY_FORTUNE, "Your level of the Scatha Shard attribute."))))),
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
			new Category(LOOKS, "Looks", "snowball", "Seasonal and add-on looks for your HUD boxes and the scoreboard.", List.of(
					new Section("GUI look", List.of(
							new Choice<>("GUI look", "Choose Christmas decorations, an add-on look, or your own backgrounds.", LOOK_OPTIONS,
									s -> s.looks().look(), (s, v) -> s.withLooks(s.looks().withLook(v))),
							new Choice<>("Style", "Which decorations.", List.of(
											new Option<>(LooksSettings.Style.SNOWFALL, "Snowfall", "Deep snow, icicles and a little tree."),
											new Option<>(LooksSettings.Style.GARLAND, "Garland", "Pine garland, a bow and presents.")),
									s -> s.looks().style(), (s, v) -> s.withLooks(s.looks().withStyle(v)), NO_SEASONAL),
							new Choice<>("Colour", "Accent colour for the selected look.", List.of(
											accent(Accent.RED, "Red"), accent(Accent.GOLD, "Gold"), accent(Accent.AQUA, "Aqua"),
											accent(Accent.GREEN, "Green"), accent(Accent.PINK, "Pink"), accent(Accent.WHITE, "White")),
									s -> s.looks().accent(), (s, v) -> s.withLooks(s.looks().withAccent(v)), NO_LOOK),
							new Choice<>("Falling snow", "Snow falling onto the boxes.", List.of(
											new Option<>(Snow.LIGHT, "Light", "A few flakes."),
											new Option<>(Snow.HEAVY, "Heavy", "About twice as many."),
											new Option<>(Snow.OFF, "Off", "No falling snow.")),
									s -> s.looks().snow(), (s, v) -> s.withLooks(s.looks().withSnow(v)), NO_SEASONAL),
							new Toggle("Snowman moves", "He hops, jumps between boxes and throws snowballs.",
									"He hops, jumps between boxes and throws snowballs.",
									s -> s.looks().isMoves(), (s, v) -> s.withLooks(s.looks().withMoves(v)), NO_SEASONAL),
							new Number("Opacity", "How much of the game shows through the boxes.", "How much of the game shows through the boxes.", "%",
									LooksSettings.MIN_OPACITY, LooksSettings.MAX_OPACITY, s -> s.looks().opacity(),
									(s, v) -> s.withLooks(s.looks().withOpacity((int) Math.round(v))), NO_LOOK, 5),
							new Toggle("HUD boxes", "The look on HUD boxes with a Dark or Frame background.", "The look on HUD boxes with a Dark or Frame background.", s -> s.looks().isHud(),
									(s, v) -> s.withLooks(s.looks().withHud(v)), NO_LOOK),
							new Toggle("Scoreboard", "The look on the scoreboard sidebar.", "The look on the scoreboard sidebar.", s -> s.looks().isBoard(),
									(s, v) -> s.withLooks(s.looks().withBoard(v)), NO_LOOK))))),
			new Category(DEV, "Bug reports", "spider_eye", "For bug reports and testing.", List.of(
					new Section("Report a bug", List.of(
							new Action(MAKE_REPORT, "Make a report", "Copies what we need to find a bug.",
									"Copies what we need to find a bug. Nothing is sent.", "Make a report"))),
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
									"Also logs menus like Sell Sacks.",
									s -> s.dev().isRecordScreens(), (s, v) -> s.withDev(s.dev().withRecordScreens(v))),
							new Toggle("Anonymize game logs", "Player names become Player1, Player2. Yours becomes You.",
									"Names become Player1, Player2. Yours becomes You.",
									s -> s.dev().isAnonymize(), (s, v) -> s.withDev(s.dev().withAnonymize(v))))),
					new Section("Debug", List.of(
							new Toggle("Debug overlay", "A box in the top left with what Surveyor sees.",
									"A box in the top left with what Surveyor sees right now.",
									s -> s.dev().isDebugOverlay(), (s, v) -> s.withDev(s.dev().withDebugOverlay(v)))))), true));

	private SettingsList() {
	}

	private static Option<Accent> accent(Accent accent, String name) {
		return new Option<>(accent, name, name + " accent.", accent.rgb);
	}

	private static List<Option<String>> lookOptions() {
		List<Option<String>> options = new ArrayList<>();
		options.add(new Option<>(Look.AUTO.id(), "Christmas (auto)", "Snow, a snowman and decorations in December."));
		options.add(new Option<>(Look.ON.id(), "Christmas (all year)", "Snow, a snowman and decorations all year."));
		for (LookAddon addon : LookAddonRegistry.all()) options.add(new Option<>(addon.id(), addon.label(), addon.description()));
		options.add(new Option<>(Look.OFF.id(), "Off", "Your own backgrounds."));
		return options;
	}

	public enum Preview {
		TOAST, TITLE, WAYPOINT, CORPSE, PITY, EFFECT, DEPLOYABLE, HOLD, SWAP, READY, LOOKS, PORTAL, GOAL, COOLDOWN, LEVEL_UP
	}

	// listed ones only, pbs stay. game logs too, else the next start deletes the ones u kept
	public static Settings resetAll(Settings settings) {
		DevSettings dev = settings.dev();
		for (Category category : CATEGORIES) settings = category.reset(settings);
		settings = settings.withMoney(settings.money().withItemRules(null));
		return withLogs(settings.withTitles(TitleSettings.DEFAULTS).withSounds(SoundSettings.DEFAULTS).withPortal(PortalSettings.DEFAULTS),
				dev.autoRecord(), dev.keepRecordings());
	}

	public static boolean allDefault(Settings settings) {
		Settings logs = withLogs(settings, DevSettings.DEFAULTS.autoRecord(), DevSettings.DEFAULTS.keepRecordings());
		return logs.titles().equals(TitleSettings.DEFAULTS) && logs.sounds().equals(SoundSettings.DEFAULTS) && logs.portal().equals(PortalSettings.DEFAULTS)
				&& logs.money().rules().isEmpty() && CATEGORIES.stream().allMatch(c -> c.isDefault(logs));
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
			case COSTS -> "A potato, Filet, potion or Flask you use costs the session it's used in. Crafted: a "
					+ "Tungsten or Umber Key is 192 Enchanted Tungsten or Umber plus a Bejeweled Handle, a campfire 160 Enchanted Umber plus 16 "
					+ "Match-Sticks. A Skeleton Key is always bought. A potato, Filet or Flask costs Brynmor's price, a Cold Resistance potion its Enchanted "
					+ "Glacite, Redstone and Glowstone at its price then, plus Enchanted Gunpowder for a splash one.";
			case ENTRY_TITLE -> "Edit picks a preset or writes your own lines with HUD values. A line whose values are all empty "
					+ "doesn't show. The chat line is only on your screen.";
			case "Mine or skip" -> "What mining the shaft makes over leaving, from the Calculator tab. Shows once your mining is tracked.";
			case "Fossil waypoints" -> "Only in shafts whose fossil Surveyor knows. Gone once you mined most of it.";
			case "Toast time" -> "Minecraft's Notification Time setting stretches it.";
			case READY_ALERT -> "Once per cooldown. Outside the mines and shafts it waits until you mine there again. Not while "
					+ HOLD_BOOST + " holds it.";
			case HOLD_BOOST -> "The HUD reads Hold for spawn and no ready alert shows. The cooldown carries over when you "
					+ "leave, so a late boost is missing at your next spawn. Needs Freeze in and one full cooldown seen in a shaft.";
			case SWAP_DRILL -> "Once each time Cold goes past it, and again after it dropped back under: a new shaft or a campfire.";
			case PITY_ALERT -> "Gemstones or Glacite in the Glacite Tunnels. Switching lobbies fixes it. Needs the Pity widget "
					+ "in /tab.";
			case EFFECT_ALERT -> "Pristine Potato, Filet O' Fortune, Cold Resistance and Fiesta Flask. Only in the Dwarven "
					+ "Mines, Glacite Tunnels and shafts.";
			case DEPLOYABLE_ALERT -> "In a shaft with a Will-o'-wisp or lantern on you. The none out title comes once per shaft, "
					+ "after 3s of mining.";
			case PORTAL_WAYPOINT -> "Found by the portal's name. Hidden behind blocks.";
			case COOLDOWN_ALERT -> "An early Enter click wastes your portal. The game doesn't say how long it is, 30s is a guess. "
					+ "Titles only come with your portal up.";
			case BLOCK_EARLY_ENTRY -> "Only that button in the Glacite Mineshaft menu. Close and Esc still work.";
			case LEVEL_UP_ALERT -> "Levels past 60 follow SkyHanni's overflow rule. The game shows its own title up to 60.";
			case "Pause at Base Camp spawn" -> "/sv session pause pauses anywhere.";
			case "Break after" -> "Counts for sessions from this version on.";
			case "New session after" -> "Sessions you already have stay as they are.";
			case "Mining numbers from" -> "Efficiency, ticks, Gems per block and the rest. Spawn numbers follow the range on the "
					+ "Calculator tab.";
			case "Yellow up to" -> "On the Calculator tab, the entry title and the HUD. More shows green.";
			case "Badge place" -> "Only players with Surveyor see badges.";
			case "Make a report" -> "Your settings, the calculator, the HUD, errors and mods, plus a session if you pick one. Save it "
					+ "and send the file to @forenick in a Discord DM or a GitHub issue.";
			case "Game logs folder" -> "Send the newest one to @forenick on Discord or add it to your GitHub issue.";
			case "Auto-log" -> "Names are masked and it stays on your PC. While it's on, Controls has a key that marks a moment.";
			case "Keep game logs" -> "Checked when the game starts. Game logs you started yourself always stay.";
			case "Log screens" -> "Never your own inventory.";
			case "Debug overlay" -> "/sv debug log lists the last events.";
			case "GUI look" -> "Add-on looks are available when their mod is installed.";
			default -> null;
		};
	}

	// by name, test checks they exist. null = none
	public static Preview preview(Setting setting) {
		return switch (setting.name()) {
			case "Shaft summary", "Toast style", "Toast position", "Toast time" -> Preview.TOAST;
			case ENTRY_TITLE, "Title time", "Mine or skip" -> Preview.TITLE;
			case "Fossil waypoints" -> Preview.WAYPOINT;
			case CORPSE_WAYPOINTS -> Preview.CORPSE;
			case READY_ALERT -> Preview.READY;
			case PITY_ALERT -> Preview.PITY;
			case PORTAL_WAYPOINT -> Preview.PORTAL;
			case HOLD_BOOST -> Preview.HOLD;
			case SWAP_DRILL -> Preview.SWAP;
			case EFFECT_ALERT -> Preview.EFFECT;
			case DEPLOYABLE_ALERT -> Preview.DEPLOYABLE;
			case GOAL_ALERT -> Preview.GOAL;
			case COOLDOWN_ALERT -> Preview.COOLDOWN;
			case LEVEL_UP_ALERT -> Preview.LEVEL_UP;
			case "GUI look", "Style", "Colour", "Falling snow", "Snowman moves", "Opacity", "HUD boxes", "Scoreboard" -> Preview.LOOKS;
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
