package dev.skysurveyor;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.component.ItemLore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.skysurveyor.ability.LiveAbility;
import dev.skysurveyor.badges.LiveBadges;
import dev.skysurveyor.calc.Fiesta;
import dev.skysurveyor.calc.LiveGuide;
import dev.skysurveyor.corpse.LiveCorpses;
import dev.skysurveyor.debug.ChatWatch;
import dev.skysurveyor.debug.CrashPickup;
import dev.skysurveyor.debug.DebugInfo;
import dev.skysurveyor.debug.DebugOverlay;
import dev.skysurveyor.debug.ErrorNotice;
import dev.skysurveyor.debug.EventFile;
import dev.skysurveyor.debug.EventLog;
import dev.skysurveyor.debug.LiveChecks;
import dev.skysurveyor.debug.PatternOverrides;
import dev.skysurveyor.deployable.LiveDeployables;
import dev.skysurveyor.detection.EventText;
import dev.skysurveyor.detection.LiveTracker;
import dev.skysurveyor.detection.Shaft;
import dev.skysurveyor.detection.ShaftEventWatch;
import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.effects.Consumable;
import dev.skysurveyor.effects.LiveEffects;
import dev.skysurveyor.effects.LiveRanOut;
import dev.skysurveyor.hud.AlertTitle;
import dev.skysurveyor.hud.EditHudScreen;
import dev.skysurveyor.hud.EntryTitleOverlay;
import dev.skysurveyor.hud.FossilWaypointRenderer;
import dev.skysurveyor.hud.HudRenderer;
import dev.skysurveyor.hud.LiveHud;
import dev.skysurveyor.journal.Archived;
import dev.skysurveyor.journal.Journal;
import dev.skysurveyor.journal.JournalRun;
import dev.skysurveyor.journal.LiveJournal;
import dev.skysurveyor.journal.Pauses;
import dev.skysurveyor.looks.LiveLooks;
import dev.skysurveyor.mining.BlockWatch;
import dev.skysurveyor.mining.LiveEntryCooldown;
import dev.skysurveyor.mining.LivePityStall;
import dev.skysurveyor.mining.LiveSwapDrill;
import dev.skysurveyor.money.LiveMoney;
import dev.skysurveyor.money.VanguardSales;
import dev.skysurveyor.portal.LivePortal;
import dev.skysurveyor.progression.LiveGoalAlert;
import dev.skysurveyor.progression.LiveProgression;
import dev.skysurveyor.progression.Owned;
import dev.skysurveyor.progression.ProgressionList;
import dev.skysurveyor.progression.ProgressionRows;
import dev.skysurveyor.progression.UpgradeFeed;
import dev.skysurveyor.progression.Upgrades;
import dev.skysurveyor.recorder.AutoRecorder;
import dev.skysurveyor.recorder.MarkKey;
import dev.skysurveyor.recorder.ShaftRecorder;
import dev.skysurveyor.report.LiveGear;
import dev.skysurveyor.screen.EventLogScreen;
import dev.skysurveyor.screen.JournalScreen;
import dev.skysurveyor.screen.MenuGuideOverlay;
import dev.skysurveyor.screen.ModScreen;
import dev.skysurveyor.screen.QuickCalcScreen;
import dev.skysurveyor.screen.QuickMarkScreen;
import dev.skysurveyor.screen.ReportScreen;
import dev.skysurveyor.screen.SettingsScreen;
import dev.skysurveyor.settings.LiveSettings;
import dev.skysurveyor.skills.LiveSkills;
import dev.skysurveyor.sound.LiveSounds;
import dev.skysurveyor.util.DataFolder;
import dev.skysurveyor.util.Guard;
import dev.skysurveyor.util.TextUtil;

/**
 This is my first real Java project i'll make public. The code is probably ass in some places.
 Author is @forenick

 Yes, i did use AI to help me out in some places. (go to README.MD)

 Fun Fact: Lobsters pee out of their faces. From right under their eyes. :o

 **/

public class Surveyor implements ClientModInitializer {
	public static final String MOD_ID = "skysurveyor";
	// not /st = hypixel /storage. /shaftjournal + /sj from before the rename
	private static final List<String> COMMAND_NAMES = List.of("surveyor", "shaftjournal", "sj", "sv");
	private static final Logger LOGGER = LoggerFactory.getLogger("Surveyor");

	public static final ShaftRecorder RECORDER = new ShaftRecorder();
	public static final LiveTracker TRACKER = new LiveTracker();
	// {event}, client thread
	public static final ShaftEventWatch SHAFT_EVENTS = new ShaftEventWatch(TextPatterns.defaults());
	public static final LiveSettings SETTINGS = new LiveSettings();
	public static final LiveMoney MONEY = new LiveMoney(SETTINGS);
	// hooks only, readers ask JOURNAL
	private static final LiveJournal LIVE_JOURNAL = new LiveJournal(TRACKER::inMiningArea, () -> TRACKER.currentShaft() != null, MONEY, SETTINGS);
	public static final JournalRun JOURNAL = LIVE_JOURNAL.run();

	// screen only, saves archived.json
	public static void archive(Archived now) {
		LIVE_JOURNAL.archive(now);
	}
	public static final LiveEffects EFFECTS = new LiveEffects();
	public static final LiveSounds SOUNDS = new LiveSounds(() -> SETTINGS.get().sounds(),
			(file, why) -> Surveyor.EVENT_LOG.add(System.currentTimeMillis(), EventLog.Kind.ERROR, "Alert sound " + file + " didn't play: " + why));
	// before ABILITY, static order
	private static final AlertTitle ALERT_TITLE = new AlertTitle(() -> SETTINGS.get().titles());
	public static final LiveAbility ABILITY = new LiveAbility(TRACKER, () -> SETTINGS.get().mining().isReadyAlert(),
			() -> Surveyor.GUIDE.freezeIn(TRACKER.currentShaft(), System.currentTimeMillis()), () -> SETTINGS.get().mining().isHoldBoostAlert(), ALERT_TITLE,
			RECORDER::onAbilityWidget);
	public static final LiveHud HUD = new LiveHud(TRACKER, JOURNAL, MONEY, SETTINGS, EFFECTS::left, EFFECTS::tabMissing, ABILITY::view,
			ABILITY::widgetMissing, () -> Surveyor.DEPLOYABLES.view());
	public static final LiveBadges BADGES = new LiveBadges(() -> SETTINGS.get().badges().placement());
	public static final LiveLooks LOOKS = new LiveLooks(() -> SETTINGS.get().looks(), () -> HUD.layout().boxes);
	public static final LiveGuide GUIDE = new LiveGuide(task -> Minecraft.getInstance().execute(task));
	// pity + ran out titles, one at a time
	public static final LivePityStall PITY_STALL = new LivePityStall(TRACKER, () -> SETTINGS.get().mining().isPityAlert(), ALERT_TITLE);
	public static final LiveRanOut RAN_OUT = new LiveRanOut(EFFECTS, Surveyor::inMines, () -> SETTINGS.get().mining().isEffectAlert(),
			ALERT_TITLE);
	public static final LiveSkills SKILLS = new LiveSkills(SETTINGS, ALERT_TITLE);
	public static final LiveSwapDrill SWAP_DRILL = new LiveSwapDrill(() -> SETTINGS.get().mining().isSwapDrillAlert(),
			() -> SETTINGS.get().mining().swapDrillCold(), ALERT_TITLE);
	// name stands the client has, nothing drawn in the world
	public static final LiveDeployables DEPLOYABLES = new LiveDeployables(TRACKER, () -> SETTINGS.get().mining().isDeployableAlert(),
			ALERT_TITLE);
	private static final EntryTitleOverlay ENTRY_TITLE = new EntryTitleOverlay(() -> SETTINGS.get().entryTitle());
	private static final FossilWaypointRenderer FOSSIL_WAYPOINT = new FossilWaypointRenderer(TRACKER::currentShaft,
			() -> SETTINGS.get().waypoints());
	public static final LiveEntryCooldown ENTRY_COOLDOWN = new LiveEntryCooldown(() -> SETTINGS.get().mining(), () -> Surveyor.PORTAL.ownLeft() != null,
			ALERT_TITLE, RECORDER);
	// portal stands the client has, drawn depth tested
	public static final LivePortal PORTAL = new LivePortal(() -> SETTINGS.get().portal(), ENTRY_COOLDOWN::left);
	public static final LiveCorpses CORPSES = new LiveCorpses(TRACKER::currentShaft, () -> SETTINGS.get().waypoints());
	public static final EventLog EVENT_LOG = new EventLog();
	public static final LiveChecks CHECKS = new LiveChecks();
	public static final LiveGear GEAR = new LiveGear();
	public static final LiveProgression PROGRESSION = new LiveProgression(Surveyor::gearPlace, () -> Surveyor.EFFECTS.onSkyblock(), RECORDER::onGearSeen);
	public static final ProgressionRows PROGRESSION_ROWS = new ProgressionRows(task -> Minecraft.getInstance().execute(task));
	public static final LiveGoalAlert GOAL_ALERT = new LiveGoalAlert(HUD::goal, LiveHud::modScreenOpen, () -> SETTINGS.get().mining().isGoalAlert(),
			ALERT_TITLE);
	public static final ErrorNotice ERROR_NOTICE = new ErrorNotice();
	// set on the io thread at start, null = no crash last time
	public static volatile CrashPickup.Crash lastCrash;
	private static final ChatWatch CHAT_WATCH = ChatWatch.defaults(TextPatterns.defaults());
	private static final DebugOverlay DEBUG_OVERLAY = new DebugOverlay(EVENT_LOG);
	private static final AutoRecorder AUTO_RECORD = new AutoRecorder(RECORDER, SETTINGS, JOURNAL::activeSession,
			Surveyor::inMines);
	// reads the clients world only
	private static final BlockWatch BLOCKS = new BlockWatch((pos, block, ticks, clean, gone) -> {
		Guard.run("recorder block break", () -> RECORDER.onBlockBreak(pos, block, ticks, clean, JOURNAL.boosting(), gone));
		Guard.run("tracker block break", () -> TRACKER.onBlockBreak(block, gone));
		Guard.run("journal block break", () -> LIVE_JOURNAL.onBlockBreak(block, ticks, clean, gone));
		Guard.run("checks block break", CHECKS::onBlockBreak);
		Guard.run("pity stall break", () -> PITY_STALL.onBreak(block));
	});

	// unbound, opens our own screen only. old key name, options.txt saves by name
	private static final KeyMapping JOURNAL_KEY = new KeyMapping("key.shaftjournal.journal", InputConstants.Type.KEYSYM,
			InputConstants.UNKNOWN.getValue(), KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main")));

	// unbound, only opens our own screen. null = not in controls (MarkKey)
	private static KeyMapping markKey;
	// unbound, our own screen only
	private static final KeyMapping CALC_KEY = new KeyMapping("key.skysurveyor.calculator", InputConstants.Type.KEYSYM,
			InputConstants.UNKNOWN.getValue(), JOURNAL_KEY.getCategory());

	// next tick, after chat closes. null = none
	private Supplier<Screen> openNext;
	// shown once a world is loaded
	private volatile String pendingChat;
	// event log, client thread
	private static Screen lastLogged;
	private static Long loggedSession;
	private static int tradeTicks;

	@Override
	public void onInitializeClient() {
		moveOldDataFolder();
		// every hook guarded, a throw crashes or disconnects
		ClientTickEvents.END_CLIENT_TICK.register(client -> Guard.run("recorder tick", () -> RECORDER.onTick(client)));
		ClientTickEvents.END_CLIENT_TICK.register(client -> Guard.run("tracker tick", () -> TRACKER.onTick(client)));
		ClientTickEvents.END_CLIENT_TICK.register(client -> Guard.run("block watch tick", () -> {
			BLOCKS.onTick(client);
			if (BLOCKS.holding()) LIVE_JOURNAL.onStillMining();
		}));
		KeyMappingHelper.registerKeyMapping(JOURNAL_KEY);
		KeyMappingHelper.registerKeyMapping(CALC_KEY);
		registerMarkKey();
		ClientTickEvents.END_CLIENT_TICK.register(client -> Guard.run("open journal", () -> openJournalIfAsked(client)));
		ClientLifecycleEvents.CLIENT_STARTED.register(client -> Guard.run("settings + prices start", () -> {
			Path folder = DataFolder.in(client.gameDirectory.toPath());
			// moneys io thread, config + price refreshes stay in order
			// events.jsonl read before the 1st line is added to it, same io thread
			EventFile events = new EventFile(folder);
			long started = System.currentTimeMillis();
			MONEY.run(() -> EVENT_LOG.load(events.load(EventLog.SIZE), started));
			EVENT_LOG.onAdd(line -> MONEY.run(() -> events.append(line)));
			EVENT_LOG.add(started, EventLog.Kind.START, "Surveyor " + Objects.requireNonNullElse(modVersion(), "dev") + " started");
			MONEY.onPriceStatus(text -> EVENT_LOG.add(System.currentTimeMillis(), EventLog.Kind.PRICES, text));
			SETTINGS.start(folder, MONEY::run);
			MONEY.start(folder, Objects.requireNonNullElse(modVersion(), "dev"), () -> ProgressionList.iconIds(Upgrades.current()));
			SKILLS.start(folder, MONEY::run);
			// queued behind the config load
			MONEY.run(() -> AUTO_RECORD.deleteOld(DataFolder.logs(folder)));
			MONEY.run(() -> pendingChat = PatternOverrides.load(folder));
			MONEY.run(() -> Guard.run("crash pickup", () -> {
				try {
					lastCrash = CrashPickup.check(folder, client.gameDirectory.toPath(), started);
				} catch (IOException e) {
					throw new UncheckedIOException(e);
				}
			}));
			EFFECTS.start(folder, MONEY::run);
			PROGRESSION.start(folder, MONEY::run);
			// after the start: a newer file rebuilds what start made from the jars
			UpgradeFeed.start(folder, Objects.requireNonNullElse(modVersion(), "dev"),
					() -> client.execute(() -> Guard.run("upgrade data", PROGRESSION::upgradesChanged)));
		}));
		ClientLifecycleEvents.CLIENT_STARTED.register(client -> Guard.run("badges start",
				() -> BADGES.start(DataFolder.in(client.gameDirectory.toPath()), Objects.requireNonNullElse(modVersion(), "dev"))));
		// chat + menu badges only where drawn, ChatComponentMixin + AbstractContainerScreenMixin
		ClientLifecycleEvents.CLIENT_STARTED.register(client -> Guard.run("journal start", () -> LIVE_JOURNAL.start(client)));
		ClientLifecycleEvents.CLIENT_STARTED.register(client -> Guard.run("hud start", () -> HUD.start(client)));
		// before the hud, so it shows this ticks timers
		ClientTickEvents.END_CLIENT_TICK.register(client -> Guard.run("effects tick", () -> EFFECTS.onTick(client)));
		ClientTickEvents.END_CLIENT_TICK.register(client -> Guard.run("progression tick", () -> PROGRESSION.onTick(client)));
		TRACKER.addPollListener(poll -> Guard.run("progression tab", () -> PROGRESSION.onPoll(poll)));
		ClientTickEvents.END_CLIENT_TICK.register(client -> Guard.run("ran out tick", () -> RAN_OUT.onTick(client)));
		ClientTickEvents.END_CLIENT_TICK.register(client -> Guard.run("deployables tick", () -> DEPLOYABLES.onTick(client)));
		ClientTickEvents.END_CLIENT_TICK.register(client -> Guard.run("ability tick", () -> ABILITY.onTick(client)));
		ClientTickEvents.END_CLIENT_TICK.register(client -> Guard.run("pity stall tick", () -> PITY_STALL.onTick(client)));
		ClientTickEvents.END_CLIENT_TICK.register(client -> Guard.run("hud tick", () -> HUD.onTick(client)));
		ClientTickEvents.END_CLIENT_TICK.register(client -> Guard.run("goal alert tick", () -> GOAL_ALERT.onTick(client, PROGRESSION, PROGRESSION_ROWS)));
		ClientTickEvents.END_CLIENT_TICK.register(client -> Guard.run("auto record", () -> AUTO_RECORD.onTick(client)));
		SETTINGS.onChange((before, after) -> Guard.run("recorder settings", () -> RECORDER.onSettings(after)));
		SETTINGS.onChange((before, after) -> Guard.run("settings log", () -> {
			if (before.equals(after)) return;
			long now = System.currentTimeMillis();
			for (String change : DebugInfo.changes(LiveSettings.toJson(before), LiveSettings.toJson(after))) {
				// xp total, not a setting
				if (change.startsWith("skills.")) continue;
				EVENT_LOG.add(now, EventLog.Kind.SETTING, change);
			}
		}));
		RECORDER.onMark((at, note) -> EVENT_LOG.add(at, EventLog.Kind.MARK, note));
		ClientTickEvents.END_CLIENT_TICK.register(client -> Guard.run("session log", Surveyor::logSession));
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> Guard.run("screen log", () -> {
			// resize inits again, same screen
			if (!(screen instanceof ModScreen) || screen == lastLogged) return;
			lastLogged = screen;
			EVENT_LOG.add(System.currentTimeMillis(), EventLog.Kind.SCREEN, "opened " + screen.getTitle().getString());
		}));
		ClientTickEvents.END_CLIENT_TICK.register(client -> Guard.run("first run hint",
				() -> LIVE_JOURNAL.onTick(inMines())));
		// after effects, flask reads them
		ClientTickEvents.END_CLIENT_TICK.register(client -> Guard.run("journal tick", () -> LIVE_JOURNAL.tick(atSpawn(client), flaskRunning())));
		// after the journal, a new session waits for no tick
		ClientTickEvents.END_CLIENT_TICK.register(client -> Guard.run("consumables tick",
				() -> MONEY.tickConsumables(runningSession(System.currentTimeMillis()), c -> EFFECTS.left(c) != null)));
		EFFECTS.onUsed(use -> Guard.run("consumable used", () -> MONEY.used(use.consumable(), use.at(), use.splash(), runningSession(use.at()))));
		// vanguard sales, reads chat + the trade menu only
		LIVE_JOURNAL.addEntryListener(entry -> Guard.run("vanguard shaft", () -> MONEY.onShaftLeft(entry)));
		TRACKER.addChatListener(legacy -> Guard.run("vanguard trade chat", () -> MONEY.onTradeChat(legacy, System.currentTimeMillis())));
		ClientTickEvents.END_CLIENT_TICK.register(client -> Guard.run("vanguard trade menu", () -> tradeMenu(client)));
		HudRenderer.look(LOOKS);
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, Identifier.fromNamespaceAndPath(MOD_ID, "hud"),
				(graphics, delta) -> Guard.run("hud render", () -> HUD.render(graphics, delta)));
		ClientTickEvents.END_CLIENT_TICK.register(client -> Guard.run("debug overlay tick", () -> DEBUG_OVERLAY.onTick(client)));
		ClientTickEvents.END_CLIENT_TICK.register(client -> Guard.run("pending chat", () -> {
			String text = pendingChat;
			if (text == null || client.player == null) return;
			pendingChat = null;
			client.gui.hud.getChat().addClientSystemMessage(Component.literal(text));
		}));
		ClientTickEvents.END_CLIENT_TICK.register(client -> Guard.run("fossil waypoint tick", () -> FOSSIL_WAYPOINT.tick(client)));
		LevelRenderEvents.BEFORE_GIZMOS.register(context -> Guard.run("fossil waypoint", FOSSIL_WAYPOINT::render));
		ClientTickEvents.END_CLIENT_TICK.register(client -> Guard.run("portal tick", () -> PORTAL.onTick(client)));
		LevelRenderEvents.BEFORE_GIZMOS.register(context -> Guard.run("portal waypoint", PORTAL::render));
		TRACKER.addListener(event -> Guard.run("portal event", () -> PORTAL.onEvent(event)));
		TRACKER.onWorldChange(() -> Guard.run("portal world", PORTAL::onWorldChange));
		RECORDER.particlesNear(PORTAL::near);
		TRACKER.addListener(event -> Guard.run("entry cooldown event", () -> ENTRY_COOLDOWN.onEvent(event)));
		TRACKER.addChatListener(legacy -> Guard.run("entry cooldown chat", () -> ENTRY_COOLDOWN.onChat(legacy)));
		ClientTickEvents.END_CLIENT_TICK.register(client -> Guard.run("entry cooldown tick", () -> ENTRY_COOLDOWN.onTick(client)));
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> Guard.run("entry cooldown menu", () -> {
			if (!ENTRY_COOLDOWN.isMenu(screen)) return;
			ScreenEvents.afterExtract(screen).register((shown, graphics, mouseX, mouseY, delta) -> Guard.run("entry cooldown cover",
					() -> ENTRY_COOLDOWN.renderCover(shown, graphics)));
		}));
		ClientTickEvents.END_CLIENT_TICK.register(client -> Guard.run("corpses tick", () -> CORPSES.onTick(client)));
		LevelRenderEvents.BEFORE_GIZMOS.register(context -> Guard.run("corpse waypoints", CORPSES::render));
		HudElementRegistry.attachElementAfter(VanillaHudElements.TITLE_AND_SUBTITLE, Identifier.fromNamespaceAndPath(MOD_ID, "entry_title"),
				(graphics, delta) -> Guard.run("entry title render", () -> ENTRY_TITLE.render(graphics, delta)));
		HudElementRegistry.attachElementAfter(VanillaHudElements.TITLE_AND_SUBTITLE, Identifier.fromNamespaceAndPath(MOD_ID, "pity_stall"),
				(graphics, delta) -> Guard.run("alert title render", () -> ALERT_TITLE.render(graphics)));
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, Identifier.fromNamespaceAndPath(MOD_ID, "debug"),
				(graphics, delta) -> Guard.run("debug overlay render", () -> DEBUG_OVERLAY.render(graphics, delta)));
		// one failing doesnt skip journal close
		ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
			// before journal.close, else the shaft ur in is lost
			Guard.run("quit", TRACKER::onQuit);
			// after onQuit so the last shaft is recorded. waits, recorder thread dies w/ the game
			Guard.run("recorder stop", () -> RECORDER.stop(true));
			Guard.run("journal close", LIVE_JOURNAL::close);
			Guard.run("hud close", HUD::close);
			Guard.run("guide close", GUIDE::close);
			Guard.run("progression rows close", PROGRESSION_ROWS::close);
			// queues its save, before the io thread closes
			Guard.run("effects close", EFFECTS::close);
			Guard.run("progression close", PROGRESSION::close);
			Guard.run("money close", MONEY::close);
		});
		LIVE_JOURNAL.onToast(HUD::showToast);
		LIVE_JOURNAL.addEntryListener(RECORDER::onLiveEntry);
		// 1st, so live lines come before the journals
		TRACKER.addListener(RECORDER::onLiveEvent);
		TRACKER.addListener(LIVE_JOURNAL::onEvent);
		TRACKER.addListener(event -> Guard.run("shaft event", () -> SHAFT_EVENTS.onEvent(event)));
		TRACKER.addChatListener(legacy -> Guard.run("shaft event chat", () -> SHAFT_EVENTS.onChat(legacy, System.currentTimeMillis())));
		TRACKER.onWorldChange(() -> Guard.run("shaft event world", () -> SHAFT_EVENTS.onWorldChange(System.currentTimeMillis())));
		TRACKER.addListener(ENTRY_TITLE::onEvent);
		ClientTickEvents.END_CLIENT_TICK.register(client -> Guard.run("entry title chat", () -> ENTRY_TITLE.tick(client)));
		TRACKER.addListener(event -> Guard.run("ability event", () -> ABILITY.onEvent(event)));
		TRACKER.addListener(event -> Guard.run("corpses event", () -> CORPSES.onEvent(event)));
		MONEY.onElection(LIVE_JOURNAL::onElection);
		TRACKER.addPollListener(poll -> LIVE_JOURNAL.onTabList(poll.tab()));
		TRACKER.addChatListener(LIVE_JOURNAL::onChat);
		TRACKER.addChatListener(EFFECTS::onChat);
		TRACKER.addChatListener(ABILITY::onChat);
		TRACKER.addChatListener(legacy -> Guard.run("deployables chat", () -> DEPLOYABLES.onChat(legacy)));
		TRACKER.addChatListener(legacy -> Guard.run("progression chat", () -> PROGRESSION.onChat(legacy)));
		MenuGuideOverlay.register();
		TRACKER.addListener(event -> {
			if (EventLog.keeps(event)) EVENT_LOG.add(System.currentTimeMillis(), EventLog.Kind.EVENT, EventText.of(event));
		});
		TRACKER.addChatListener(legacy -> {
			String unmatched = CHAT_WATCH.unmatched(legacy);
			if (unmatched == null) return;
			EVENT_LOG.add(System.currentTimeMillis(), EventLog.Kind.UNMATCHED, unmatched);
			if (RECORDER.isRecording()) RECORDER.onUnmatched(unmatched);
		});
		Guard.addListener(ERROR_NOTICE::onFailure);
		ClientTickEvents.END_CLIENT_TICK.register(client -> Guard.run("error notice", () -> {
			if (client.player == null) return;
			String text = ERROR_NOTICE.take();
			if (text != null) client.gui.hud.getChat().addClientSystemMessage(Component.literal(text));
		}));
		// class only, the message can hold the game text it choked on, and this goes to disk now
		Guard.addListener(failure -> EVENT_LOG.add(System.currentTimeMillis(), EventLog.Kind.ERROR,
				failure.what() + ": " + DebugInfo.errorClass(failure.error()) + " at " + failure.frame()));
		// any thread, recorder client thread only. no guard, would loop
		Guard.addListener(failure -> Minecraft.getInstance().execute(() -> {
			try {
				RECORDER.onError(failure);
			} catch (RuntimeException e) {
				LOGGER.warn("Could not record an error: {}", e.toString());
			}
		}));
		TRACKER.addListener(MONEY::onEvent);
		TRACKER.addListener(event -> Guard.run("checks event", () -> CHECKS.onEvent(event)));
		TRACKER.addPollListener(poll -> Guard.run("checks tab", () -> CHECKS.onTabList(poll.tab())));
		TRACKER.onWorldChange(LIVE_JOURNAL::onWorldChange);
		TRACKER.onWorldChange(() -> EVENT_LOG.add(System.currentTimeMillis(), EventLog.Kind.WORLD, "world change"));
		TRACKER.onWorldChange(BLOCKS::reset);
		TRACKER.addPollListener(poll -> HUD.onTabList(poll.tab()));
		TRACKER.addPollListener(EFFECTS::onPoll);
		// after the timers read the tab
		TRACKER.addPollListener(poll -> Guard.run("journal effects", () -> LIVE_JOURNAL.onEffects(EFFECTS.running())));
		TRACKER.addPollListener(poll -> Guard.run("pity stall tab", () -> PITY_STALL.onPoll(poll)));
		TRACKER.addListener(event -> Guard.run("pity stall event", () -> PITY_STALL.onEvent(event)));
		TRACKER.onWorldChange(PITY_STALL::onWorldChange);
		TRACKER.addListener(event -> Guard.run("swap drill event", () -> SWAP_DRILL.onEvent(event)));
		// mining xp, action bar only
		TRACKER.addActionBarListener(legacy -> Guard.run("mining xp", () -> {
			long now = System.currentTimeMillis();
			Shaft shaft = TRACKER.currentShaft();
			SKILLS.onActionBar(legacy, now, runningSession(now), shaft == null ? null : shaft.enteredAt());
		}));
		LIVE_JOURNAL.addEntryListener(entry -> Guard.run("mining xp shaft", () -> SKILLS.onShaftSaved(entry)));
		TRACKER.onWorldChange(() -> Guard.run("mining xp world", SKILLS::onWorldChange));
		ClientTickEvents.END_CLIENT_TICK.register(client -> Guard.run("mining xp tick", SKILLS::onTick));
		TRACKER.onWorldChange(() -> Guard.run("swap drill world", SWAP_DRILL::onWorldChange));
		// lobby swap hides any alert title
		TRACKER.onWorldChange(ALERT_TITLE::clear);
		TRACKER.onWorldChange(() -> Guard.run("deployables world", DEPLOYABLES::onWorldChange));
		TRACKER.addPollListener(poll -> Guard.run("deployables scoreboard", () -> DEPLOYABLES.onPoll(poll)));
		TRACKER.onWorldChange(ABILITY::onWorldChange);
		TRACKER.onWorldChange(HUD::onWorldChange);
		// own hits only, PASS = never changes the hit
		AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) -> {
			if (level.isClientSide()) {
				Guard.run("tracker block hit", TRACKER::onBlockHit);
				Guard.run("block hit", LIVE_JOURNAL::onBlockHit);
				Guard.run("ability hit", ABILITY::onBlockHit);
				Guard.run("deployables hit",
						() -> DEPLOYABLES.onBlockHit(BlockWatch.id(level.getBlockState(pos).getBlock())));
				Guard.run("recorder block hit", () -> RECORDER.onBlockHit(pos));
				Guard.run("block watch hit", () -> BLOCKS.onAttack(level, pos));
				Guard.run("gear hit", () -> GEAR.onBlockHit(player.getItemInHand(hand)));
				Guard.run("progression hit", () -> PROGRESSION.onBlockHit(player));
			}
			return InteractionResult.PASS;
		});

		// own right-clicks only, PASS = never changes the use
		UseItemCallback.EVENT.register((player, level, hand) -> {
			if (level.isClientSide()) Guard.run("item use", EFFECTS::onUse);
			return InteractionResult.PASS;
		});

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, buildContext) -> {
			for (String name : COMMAND_NAMES) dispatcher.register(command(name));
		});
	}

	private LiteralArgumentBuilder<FabricClientCommandSource> command(String name) {
		return ClientCommands.literal(name)
				.executes(this::openJournal)
				.then(ClientCommands.literal("journal").executes(this::openJournal))
				.then(ClientCommands.literal("settings").executes(this::openSettings))
				.then(ClientCommands.literal("hud").executes(this::openHud))
				.then(gameLog("log"))
				// old name, muscle memory
				.then(gameLog("record"))
				.then(ClientCommands.literal("debug")
						.then(ClientCommands.literal("info").executes(this::openReport))
						.then(ClientCommands.literal("log").executes(context -> open(() -> new EventLogScreen(EVENT_LOG))))
						.then(ClientCommands.literal("reload").executes(this::reloadPatterns))
						.then(ClientCommands.literal("gear").executes(this::listGear)))
				.then(ClientCommands.literal("report").executes(this::openReport))
				.then(ClientCommands.literal("bug").executes(this::openReport)
						.then(ClientCommands.literal("report").executes(this::openReport)))
				.then(ClientCommands.literal("calc").executes(context -> open(QuickCalcScreen::new)))
				.then(ClientCommands.literal("session")
						.then(ClientCommands.literal("new").executes(this::newSession))
						.then(ClientCommands.literal("pause").executes(this::togglePause)))
				// old name, still works
				.then(ClientCommands.literal("pause").executes(this::togglePause))
				.then(ClientCommands.literal("mark")
						.then(ClientCommands.argument("note", StringArgumentType.greedyString())
								.executes(this::mark)));
	}

	private LiteralArgumentBuilder<FabricClientCommandSource> gameLog(String name) {
		return ClientCommands.literal(name)
				.then(ClientCommands.literal("start").executes(context -> startRecording(context, false))
						.then(ClientCommands.literal("extra").executes(context -> startRecording(context, true))))
				.then(ClientCommands.literal("stop").executes(this::stopRecording));
	}

	private int open(Supplier<Screen> screen) {
		openNext = screen;
		return 1;
	}

	private int openJournal(CommandContext<FabricClientCommandSource> context) {
		return open(Surveyor::journal);
	}

	private int openSettings(CommandContext<FabricClientCommandSource> context) {
		// back from settings lands in the journal
		return open(() -> new SettingsScreen(journal()));
	}

	// no parent, done goes back to the game
	private int openHud(CommandContext<FabricClientCommandSource> context) {
		return open(() -> new EditHudScreen(null, HUD));
	}

	private static JournalScreen journal() {
		MONEY.refresh();
		return new JournalScreen();
	}

	// only now, fabric throws once Options exists. after the folder move, it reads config.json
	private static void registerMarkKey() {
		Path gameDir = FabricLoader.getInstance().getGameDir();
		if (!MarkKey.inControls(gameDir, DataFolder.in(gameDir))) return;
		markKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(MarkKey.NAME, InputConstants.Type.KEYSYM,
				InputConstants.UNKNOWN.getValue(), JOURNAL_KEY.getCategory()));
	}

	private static void moveOldDataFolder() {
		Path gameDir = FabricLoader.getInstance().getGameDir();
		try {
			String moved = DataFolder.migrate(gameDir);
			if (moved != null) LOGGER.info("Moved the old {} folder to {}", moved, DataFolder.in(gameDir));
		} catch (IOException e) {
			LOGGER.error("Could not move the old data folder, still using {}", DataFolder.in(gameDir), e);
		}
		// before any game log opens
		Path folder = DataFolder.in(gameDir);
		try {
			if (DataFolder.migrateLogs(folder)) LOGGER.info("Moved recordings to {}", DataFolder.logs(folder));
		} catch (IOException e) {
			LOGGER.error("Could not move the recordings folder, still using {}", DataFolder.logs(folder), e);
		}
	}

	// null = none. client thread
	private static Long runningSession(long now) {
		Journal.Session session = JOURNAL.activeSession(now);
		return session == null ? null : session.id();
	}

	// session start + end in the event log
	private static void logSession() {
		long now = System.currentTimeMillis();
		Journal.Session session = JOURNAL.activeSession(now);
		Long id = session == null ? null : session.id();
		if (Objects.equals(id, loggedSession)) return;
		if (loggedSession != null) EVENT_LOG.add(now, EventLog.Kind.SESSION, "session ended");
		if (id != null) EVENT_LOG.add(now, EventLog.Kind.SESSION, "session " + id + " running");
		loggedSession = id;
	}

	private void openJournalIfAsked(Minecraft client) {
		while (JOURNAL_KEY.consumeClick()) openNext = Surveyor::journal;
		if (CALC_KEY.consumeClick()) {
			while (CALC_KEY.consumeClick()) {
				// one screen per press burst
			}
			if (client.gui.screen() == null) client.gui.setScreen(new QuickCalcScreen());
		}
		if (markKey != null && markKey.consumeClick()) {
			while (markKey.consumeClick()) {
				// one screen per press burst
			}
			if (client.gui.screen() == null) client.gui.setScreen(new QuickMarkScreen(System.currentTimeMillis()));
		}
		if (openNext == null) return;
		Supplier<Screen> next = openNext;
		openNext = null;
		client.gui.setScreen(next.get());
	}

	// every 5 ticks like the recorder, the menu waits for both to confirm anyway
	private static void tradeMenu(Minecraft client) {
		if (++tradeTicks % 5 != 0 || !(client.gui.screen() instanceof AbstractContainerScreen<?> shown) || shown instanceof InventoryScreen
				|| shown instanceof CreativeModeInventoryScreen) {
			return;
		}
		String title = TextUtil.toLegacy(shown.getTitle());
		if (!MONEY.readsTradeMenu(title)) return;
		List<VanguardSales.Item> items = new ArrayList<>();
		for (Slot slot : shown.getMenu().slots) {
			if (slot.container instanceof Inventory || slot.getItem().isEmpty()) continue;
			ItemLore lore = slot.getItem().get(DataComponents.LORE);
			List<String> lines = lore == null ? List.of() : lore.lines().stream().map(TextUtil::toLegacy).toList();
			items.add(new VanguardSales.Item(slot.index, TextUtil.toLegacy(slot.getItem().getHoverName()), lines));
		}
		MONEY.onTradeMenu(title, items);
	}

	// base camp spawn, not in a shaft
	private static boolean atSpawn(Minecraft client) {
		if (client.player == null || !SETTINGS.get().journal().pauseAtSpawn()) return false;
		if (!TRACKER.inMiningArea() || TRACKER.currentShaft() != null) return false;
		return Pauses.nearSpawn(client.player.getX(), client.player.getY(), client.player.getZ());
	}

	// shaft drill + armour kept apart from the tunnels ones, null = neither
	private static Owned.Place gearPlace() {
		if (TRACKER.currentShaft() != null) return Owned.Place.SHAFT;
		return TRACKER.inMiningArea() ? Owned.Place.TUNNELS : null;
	}

	// a shaft counts as the mines too
	private static boolean inMines() {
		return TRACKER.inMiningArea() || TRACKER.currentShaft() != null;
	}

	// client thread
	public static boolean flaskRunning() {
		Long left = EFFECTS.left(Consumable.FIESTA_FLASK);
		return left != null && left > 0;
	}

	// null = unknown. client thread
	public static Fiesta.State fiestaState() {
		return JOURNAL.fiestaState(System.currentTimeMillis(), flaskRunning());
	}

	// file side, for bug reports
	public static Map<String, Integer> journalSkippedLines() {
		return LIVE_JOURNAL.skippedLines();
	}

	public static String modVersion() {
		return FabricLoader.getInstance().getModContainer(MOD_ID)
				.map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse(null);
	}

	// extra = boss bar + sounds, does hypixel use them in the mines?
	private int startRecording(CommandContext<FabricClientCommandSource> context, boolean extra) {
		Path file = RECORDER.start(context.getSource().getClient(), null, extra);
		context.getSource().sendFeedback(Component.literal("§a[Surveyor] Game log started: " + file.getFileName()));
		return 1;
	}

	private int stopRecording(CommandContext<FabricClientCommandSource> context) {
		// only auto ones, stopping ur own keeps auto record on
		if (RECORDER.autoSession() != null) AUTO_RECORD.stoppedByHand();
		Path file = RECORDER.stop();
		context.getSource().sendFeedback(Component.literal(file == null
				? "§e[Surveyor] No game log running."
				: "§a[Surveyor] Saved " + file.toAbsolutePath()));
		return 1;
	}

	// no parent, done goes back to the game
	private int openReport(CommandContext<FabricClientCommandSource> context) {
		return open(() -> new ReportScreen(null));
	}

	private int reloadPatterns(CommandContext<FabricClientCommandSource> context) {
		Minecraft client = context.getSource().getClient();
		Path folder = DataFolder.in(client.gameDirectory.toPath());
		MONEY.run(() -> {
			PatternOverrides.Read read = PatternOverrides.read(folder);
			// swap between two chat lines + in the recording, so replay switches there too
			client.execute(() -> Guard.run("pattern reload", () -> {
				List<String> before = TextPatterns.overrides();
				String text = PatternOverrides.apply(read);
				if (!TextPatterns.overrides().equals(before)) RECORDER.onPatterns(TextPatterns.overrides());
				pendingChat = text != null ? text : "§7[Surveyor] No skysurveyor/" + PatternOverrides.FILE + ", using the built-in patterns.";
			}));
		});
		return 1;
	}

	// what the progression tab knows u own, chat only
	private int listGear(CommandContext<FabricClientCommandSource> context) {
		Guard.run("gear listing", () -> PROGRESSION.listing().forEach(line -> context.getSource().sendFeedback(Component.literal(line))));
		return 1;
	}

	private int newSession(CommandContext<FabricClientCommandSource> context) {
		LIVE_JOURNAL.newSession();
		context.getSource().sendFeedback(Component.literal("§a[Surveyor] Started a new session."));
		return 1;
	}

	private int togglePause(CommandContext<FabricClientCommandSource> context) {
		Boolean manual = LIVE_JOURNAL.togglePause();
		if (manual == null) {
			context.getSource().sendError(Component.literal("[Surveyor] No session running, nothing to pause."));
			return 0;
		}
		String text;
		if (manual) text = "§e[Surveyor] Session paused. /sv session pause again to go on.";
		else if (JOURNAL.paused(System.currentTimeMillis())) text = "§e[Surveyor] Your pause is off. Still paused while you stand on the Base Camp spawn.";
		else text = "§a[Surveyor] Session goes on.";
		context.getSource().sendFeedback(Component.literal(text));
		return 1;
	}

	private int mark(CommandContext<FabricClientCommandSource> context) {
		if (!RECORDER.isRecording()) {
			context.getSource().sendError(Component.literal("[Surveyor] No game log running."));
			return 0;
		}
		RECORDER.mark(StringArgumentType.getString(context, "note"));
		context.getSource().sendFeedback(Component.literal("§7[Surveyor] Marked."));
		return 1;
	}
}
