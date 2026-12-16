package dev.skysurveyor.gametest;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.wispforest.owo.ui.base.BaseOwoScreen;
import io.wispforest.owo.ui.component.ButtonComponent;
import io.wispforest.owo.ui.component.ItemComponent;
import io.wispforest.owo.ui.component.LabelComponent;
import io.wispforest.owo.ui.component.TextBoxComponent;
import io.wispforest.owo.ui.container.ScrollContainer;
import io.wispforest.owo.ui.core.OwoUIAdapter;
import io.wispforest.owo.ui.core.ParentUIComponent;
import io.wispforest.owo.ui.core.UIComponent;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsList;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.TeamColor;
import org.lwjgl.glfw.GLFW;

import dev.skysurveyor.Surveyor;
import dev.skysurveyor.data.ShaftNames;
import dev.skysurveyor.debug.CrashPickup;
import dev.skysurveyor.deployable.DeployableAlert;
import dev.skysurveyor.effects.Consumable;
import dev.skysurveyor.hud.EditHudScreen;
import dev.skysurveyor.hud.EntryTemplate;
import dev.skysurveyor.hud.HudLayout;
import dev.skysurveyor.hud.HudRenderer;
import dev.skysurveyor.hud.HudValue;
import dev.skysurveyor.hud.ShaftToast;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.journal.JournalStats;
import dev.skysurveyor.journal.JournalStats.SessionSummary;
import dev.skysurveyor.journal.ToastText;
import dev.skysurveyor.looks.LiveLooks;
import dev.skysurveyor.mixin.AbstractContainerScreenAccessor;
import dev.skysurveyor.money.ItemRules;
import dev.skysurveyor.money.ShaftValue;
import dev.skysurveyor.progression.Gear;
import dev.skysurveyor.progression.Menu;
import dev.skysurveyor.progression.ProgressionList;
import dev.skysurveyor.progression.ProgressionRows;
import dev.skysurveyor.progression.ProgressionText;
import dev.skysurveyor.recorder.MarkKey;
import dev.skysurveyor.screen.EntryTitleScreen;
import dev.skysurveyor.screen.HoverFlow;
import dev.skysurveyor.screen.JournalScreen;
import dev.skysurveyor.screen.MenuGuideOverlay;
import dev.skysurveyor.screen.PerItemScreen;
import dev.skysurveyor.screen.PortalScreen;
import dev.skysurveyor.screen.QuickCalcScreen;
import dev.skysurveyor.screen.SettingsScreen;
import dev.skysurveyor.screen.Switch;
import dev.skysurveyor.settings.BadgeSettings;
import dev.skysurveyor.settings.BadgeSettings.Placement;
import dev.skysurveyor.settings.EntryTitleSettings;
import dev.skysurveyor.settings.JournalLayout;
import dev.skysurveyor.settings.LooksSettings;
import dev.skysurveyor.settings.PortalSettings;
import dev.skysurveyor.settings.SummarySettings;
import dev.skysurveyor.util.Format;
import dev.skysurveyor.util.Guard;

public class ScreenShots implements FabricClientGameTest {
	// 1080p at scale 2, 3, 4 (nick's rule)
	// -Pshots=settings,hud: only those groups, unset = all
	private static final List<String> GROUPS = List.of("journal", "stats", "guide", "settings", "hud", "overlays", "badges", "report", "controls",
			"looks", "portal", "progression", "cooldown", "xp");
	private static final Set<String> SHOTS = groups();
	// -Pscales=2: only those gui scales
	private static final int[] SCALES = scales();
	// … = starts w/
	private static final String STARTING = "Starting values until…";
	// same as the journal's
	private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);
	private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH);
	private static final LocalDate CHRISTMAS = LocalDate.of(2026, 12, 24);
	private static final LocalDate NOT_DECEMBER = LocalDate.of(2026, 11, 20);
	// data dependent shots that found nothing, logged at the end
	private static final List<String> SKIPPED = new ArrayList<>();

	@FunctionalInterface
	private interface Finder {
		UIComponent find(UIComponent root);
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		// not december, so the other shots stay as they were. looks shots set the 24th
		LiveLooks.today = () -> NOT_DECEMBER;
		context.getInput().resizeWindow(1920, 1080);
		// title screen = the panel's flat preview
		if (wants("portal") && !Boolean.getBoolean("skysurveyor.fresh")) portalFlatShots(context);
		// item icons need a world
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getConnection().waitForChunksRender();
			parkCursor(context);
			if (Boolean.getBoolean("skysurveyor.badges")) {
				badgeShots(context);
				logSkipped();
				return;
			}
			if (Boolean.getBoolean("skysurveyor.pity")) {
				pityShots(context);
				logSkipped();
				return;
			}
			if (Boolean.getBoolean("skysurveyor.picked")) {
				pickedShots(context);
				logSkipped();
				return;
			}
			if (Boolean.getBoolean("skysurveyor.howto")) {
				howtoShots(context);
				logSkipped();
				return;
			}
			if (Boolean.getBoolean("skysurveyor.calc")) {
				calcShots(context);
				logSkipped();
				return;
			}
			if (System.getProperty("skysurveyor.report") != null) {
				reportShots(context);
				logSkipped();
				return;
			}
			if (Boolean.getBoolean("skysurveyor.fresh")) {
				freshShots(context);
				// new install: auto-record off + unbound, so no mark key
				controlsShot(context, "controls-scale2");
				context.setScreen(() -> null);
				logSkipped();
				return;
			}
			// typed numbers, else no Reset all
			context.runOnClient(mc -> Surveyor.SETTINGS.change(s -> s.withCalculator(s.calculator().withTyped("spawn", 92.0).withTyped("setup", 30.0))));
			String biggest = null;
			for (int scale : SCALES) {
				setScale(context, scale);
				Surveyor.MONEY.refresh();
				if (wants("journal")) {
					context.setScreen(JournalScreen::new);
					context.waitTicks(20);
					context.takeScreenshot("journal-scale" + scale);
					flaskShot(context, scale);

					// session w/ the most shafts
					if (biggest == null) biggest = clock(biggestSession(context).start());
					overviewShots(context, scale, biggest);
					click(context, label(biggest), "session " + biggest);
					context.waitTicks(10);
					// opens on the session card
					context.takeScreenshot("session-scale" + scale);
					foldShots(context, scale);
					click(context, label(lastShaftName(context)), "last shaft row");
					context.waitTicks(5);
					parkCursor(context);
					context.takeScreenshot("session-shaft-scale" + scale);
					layoutShots(context, scale);
					cardShots(context, scale);
				}

				if (wants("stats")) statsShots(context, scale);
				if (wants("guide")) guideShots(context, scale);
				if (wants("progression")) progressionShots(context, scale);
				if (wants("settings")) settingsShots(context, scale);
				if (wants("hud")) hudShots(context, scale);
				if (wants("looks")) looksShots(context, world, scale);
			}
			// extras are scale 2 only
			if (Arrays.stream(SCALES).anyMatch(scale -> scale == 2)) {
				setScale(context, 2);
				if (wants("journal")) {
					overviewExtras(context, biggest);
					sessionExtras(context, biggest);
					rareDropShot(context);
				}
				if (wants("stats")) statsExtras(context);
				if (wants("settings")) {
					settingsExtras(context);
					entryTitleShots(context);
				}
				if (wants("hud")) editorExtras(context);
				if (wants("cooldown")) cooldownShots(context);
				if (wants("xp")) xpShots(context);
				if (wants("overlays")) overlays(context);
				if (wants("badges")) badgeShots(context);
			}
			if (wants("portal")) portalShots(context, world);
			if (wants("report")) {
				reportText(context);
				crashShots(context);
			}
			// seeded config records, so the mark key is listed
			if (wants("controls")) controlsShot(context, "controls-scale2");
			context.setScreen(() -> null);
			logSkipped();
		}
	}

	private static Set<String> groups() {
		String list = System.getProperty("skysurveyor.shots", "");
		Set<String> out = new LinkedHashSet<>();
		for (String group : list.split(",")) {
			if (group.isBlank()) continue;
			// typo = 0 shots + a green build otherwise
			if (!GROUPS.contains(group.trim())) throw new AssertionError("Unknown -Pshots group " + group + ", pick from " + GROUPS);
			out.add(group.trim());
		}
		return out;
	}

	private static int[] scales() {
		String list = System.getProperty("skysurveyor.scales", "");
		int[] out = Arrays.stream(list.split(",")).filter(s -> !s.isBlank()).mapToInt(s -> Integer.parseInt(s.trim())).toArray();
		return out.length == 0 ? new int[] {2, 3, 4} : out;
	}

	private static boolean wants(String group) {
		return SHOTS.isEmpty() || SHOTS.contains(group);
	}

	// stats + guide click its tabs
	private static void openJournal(ClientGameTestContext context) {
		if (context.computeOnClient(mc -> mc.gui.screen() instanceof JournalScreen)) return;
		context.setScreen(JournalScreen::new);
		context.waitTicks(20);
	}

	private static void statsShots(ClientGameTestContext context, int scale) {
		openJournal(context);
		clickButton(context, "Stats");
		context.waitTicks(10);
		context.takeScreenshot("stats-scale" + scale);
		// the longest pb names, below the fold at scale 4. no hover, its tip covers the rows
		if (has(context, label("Vanguard drystreak"))) {
			reveal(context, label("Vanguard drystreak"), "last pb row");
			parkCursor(context);
			context.waitTicks(5);
			context.takeScreenshot("stats-pb-list-scale" + scale);
		} else {
			skip("stats-pb-list-scale" + scale);
		}
		// pb list in edit mode + the builder
		click(context, button("Edit"), "Edit");
		context.waitTicks(10);
		context.takeScreenshot("stats-pb-edit-scale" + scale);
		click(context, button("+ Add PB"), "+ Add PB");
		context.waitTicks(10);
		context.takeScreenshot("stats-pb-new-scale" + scale);
		clickButton(context, "Cancel");
		context.waitTicks(5);
		click(context, button("Done"), "Done");
		context.waitTicks(10);
	}

	// seed gear (progression.json) + seed prices: list, a forged row, by stat, the pages
	private static void progressionShots(ClientGameTestContext context, int scale) {
		openJournal(context);
		clickButton(context, "Progression");
		// built off thread
		for (int i = 0; i < 60 && !context.computeOnClient(mc -> Surveyor.PROGRESSION_ROWS.state() == ProgressionRows.State.READY); i++) {
			context.waitTicks(5);
		}
		context.waitTicks(10);
		// the view is kept for the game: back to the buy order for this scale
		if (has(context, button("What to buy"))) click(context, button("What to buy"), "buy order chip");
		context.waitTicks(5);
		parkCursor(context);
		context.takeScreenshot("progression-scale" + scale);
		click(context, button("All upgrades"), "all chip");
		context.waitTicks(5);
		parkCursor(context);
		context.takeScreenshot("progression-all-scale" + scale);
		bundleShots(context, scale);
		if (has(context, label("Blue Cheese Goblin Omelette…"))) {
			click(context, label("Blue Cheese Goblin Omelette…"), "forged row");
			context.waitTicks(5);
			parkCursor(context);
			context.takeScreenshot("progression-forged-scale" + scale);
			// scale 4: over the list, esc closes it. elsewhere esc would close the journal
			if (scale == 4) {
				context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
				context.waitTicks(5);
			}
		} else {
			skip("progression-forged-scale" + scale);
		}
		// quick claw on the seed scatha: the relic is priced w/ the claw sold
		if (has(context, label("Hephaestus Relic…"))) {
			click(context, label("Hephaestus Relic…"), "sold row");
			context.waitTicks(5);
			parkCursor(context);
			context.takeScreenshot("progression-sold-scale" + scale);
			if (scale == 4) {
				context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
				context.waitTicks(5);
			}
		} else {
			skip("progression-sold-scale" + scale);
		}
		if (has(context, button("Pristine"))) {
			click(context, button("Pristine"), "pristine chip");
			context.waitTicks(5);
			parkCursor(context);
			context.takeScreenshot("progression-stat-scale" + scale);
			click(context, button("All upgrades"), "all chip");
			context.waitTicks(5);
		} else {
			skip("progression-stat-scale" + scale);
		}
		// view bar (nick 12-15, was folds): not seen + owned pages, then back for the next scale
		for (String[] page : new String[][] {{"Not seen yet", "notseen"}, {"Owned", "owned"}}) {
			if (!has(context, buttonStarting(page[0]))) {
				skip("progression-" + page[1] + "-scale" + scale);
				continue;
			}
			click(context, buttonStarting(page[0]), page[0] + " view");
			context.waitTicks(5);
			parkCursor(context);
			context.takeScreenshot("progression-" + page[1] + "-scale" + scale);
		}
		click(context, buttonStarting("Upgrades"), "upgrades view");
		context.waitTicks(3);
		consumableShots(context, scale);
		powderShots(context, scale);
		goalShots(context, scale);
		menuShots(context, scale);
		unseenShots(context, scale);
		firstDrillShots(context, scale);
		if (scale == 2) blockedShot(context);
	}

	// a wisp no menu showed: in the list w/ its menu, i dont have this, then report it. unmarked after
	private static void unseenShots(ClientGameTestContext context, int scale) {
		Map<String, Gear.Mark> was = new HashMap<>();
		Map<String, Gear.Seen> slots = new HashMap<>();
		context.runOnClient(mc -> {
			Gear gear = Surveyor.PROGRESSION.gear();
			long now = System.currentTimeMillis();
			Gear.Mark mark = gear.mark("wisp");
			if (mark != null) was.put("wisp", mark);
			gear.unmark("wisp");
			for (String key : List.copyOf(gear.toJson().getAsJsonObject("slots").keySet())) {
				if (!key.startsWith(Gear.DEPLOYABLE)) continue;
				slots.put(key, gear.slot(key, now));
				gear.slot(key, null, now);
			}
			Surveyor.PROGRESSION.upgradesChanged();
		});
		openJournal(context);
		clickButton(context, "Progression");
		rowsBuilt(context);
		if (has(context, button("All upgrades"))) click(context, button("All upgrades"), "all chip");
		context.waitTicks(5);
		Finder row = context.computeOnClient(mc -> Surveyor.PROGRESSION_ROWS.result().list().stream().filter(r -> r.unseen() && !r.isBundle())
				.findFirst().map(r -> label(r.name() + "…")).orElse(null));
		if (row == null || !has(context, row)) {
			skip("progression-unseen-scale" + scale);
		} else {
			reveal(context, row, "unseen row");
			click(context, row, "unseen row");
			context.waitTicks(5);
			parkCursor(context);
			context.takeScreenshot("progression-unseen-scale" + scale);
			click(context, button("Report"), "report button");
			context.waitTicks(20);
			context.takeScreenshot("progression-report-scale" + scale);
			context.setScreen(() -> null);
		}
		context.runOnClient(mc -> {
			Gear gear = Surveyor.PROGRESSION.gear();
			slots.forEach((key, seen) -> gear.slot(key, seen.item(), System.currentTimeMillis()));
			was.forEach((id, mark) -> gear.mark(id, mark.tier(), mark.at()));
			Surveyor.PROGRESSION.upgradesChanged();
		});
	}

	// a drill the file has no stats for: its rows go under Can't be valued w/ its name. the seeds drills are put back after
	private static void blockedShot(ClientGameTestContext context) {
		// made up id, only has to be none of the files
		Map<String, Gear.Seen> was = onlyDrill(context, "SOME_OTHER_DRILL", "Jasper Drill X");
		openJournal(context);
		clickButton(context, "Progression");
		rowsBuilt(context);
		if (has(context, button("All upgrades"))) click(context, button("All upgrades"), "all chip");
		context.waitTicks(5);
		Finder heading = label("Can't be valued…");
		if (has(context, heading)) {
			reveal(context, heading, "can't be valued heading");
			Finder row = label("Jasper Drill X");
			if (has(context, row)) click(context, row, "blocked row");
			context.waitTicks(5);
			parkCursor(context);
			context.takeScreenshot("progression-blocked-scale2");
		} else {
			skip("progression-blocked-scale2 (no blocked row)");
		}
		drillsBack(context, was);
	}

	// a bare dr-x355 and no power accessory: free enchants, then the relic w/ its gems
	private static void firstDrillShots(ClientGameTestContext context, int scale) {
		List<String> power = List.of("relic_of_power", "relic_jade", "relic_amber", "relic_topaz", "relic_recomb");
		Map<String, Gear.Seen> was = onlyDrill(context, "TITANIUM_DRILL_1", "Titanium Drill DR-X355");
		Map<String, Gear.Mark> marks = new HashMap<>();
		context.runOnClient(mc -> power.forEach(id -> {
			Gear.Mark mark = Surveyor.PROGRESSION.gear().mark(id);
			if (mark != null) marks.put(id, mark);
			// the seed bag was seen in 2100, later than that
			Surveyor.PROGRESSION.gear().mark(id, -1, 4_200_000_000_000L);
			Surveyor.PROGRESSION.upgradesChanged();
		}));
		// made up: hotm 4, so the drill rows say what they need
		context.runOnClient(mc -> Surveyor.PROGRESSION.gear().hotm(4, 5, System.currentTimeMillis()));
		openJournal(context);
		clickButton(context, "Progression");
		rowsBuilt(context);
		if (has(context, button("What to buy"))) click(context, button("What to buy"), "buy order chip");
		context.waitTicks(5);
		if (has(context, label("Efficiency V…"))) click(context, label("Efficiency V…"), "free row");
		context.waitTicks(5);
		parkCursor(context);
		context.takeScreenshot("progression-free-scale" + scale);
		if (scale == 4) {
			context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
			context.waitTicks(5);
		}
		click(context, button("All upgrades"), "all chip");
		context.waitTicks(5);
		String name = context.computeOnClient(mc -> {
			ProgressionList.Row r = Surveyor.PROGRESSION_ROWS.result().row("relic_of_power");
			return r == null ? null : r.name();
		});
		Finder drill = label("Titanium Drill DR-X455…");
		if (has(context, drill)) {
			reveal(context, drill, "hotm row");
			click(context, drill, "hotm row");
			context.waitTicks(5);
			parkCursor(context);
			context.takeScreenshot("progression-hotm-scale" + scale);
			if (scale == 4) {
				context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
				context.waitTicks(5);
			}
		} else {
			skip("progression-hotm-scale" + scale);
		}
		Finder row = name == null ? r -> null : label(name + "…");
		if (has(context, row)) {
			reveal(context, row, "power row");
			click(context, row, "power row");
			context.waitTicks(5);
			parkCursor(context);
			context.takeScreenshot("progression-power-scale" + scale);
		} else {
			skip("progression-power-scale" + scale);
		}
		context.runOnClient(mc -> power.forEach(id -> {
			Surveyor.PROGRESSION.gear().unmark(id);
			if (marks.containsKey(id)) Surveyor.PROGRESSION.gear().mark(id, marks.get(id).tier(), marks.get(id).at());
		}));
		context.runOnClient(mc -> Surveyor.PROGRESSION.gear().hotm(10, 0, System.currentTimeMillis()));
		drillsBack(context, was);
	}

	private static Map<String, Gear.Seen> onlyDrill(ClientGameTestContext context, String id, String name) {
		Map<String, Gear.Seen> was = new HashMap<>();
		context.runOnClient(mc -> {
			Gear gear = Surveyor.PROGRESSION.gear();
			long now = System.currentTimeMillis();
			com.google.gson.JsonObject data = new com.google.gson.JsonObject();
			data.addProperty("id", id);
			for (String key : List.copyOf(gear.toJson().getAsJsonObject("slots").keySet())) {
				boolean held = key.endsWith(".drill");
				if (!held && !key.startsWith(Gear.DRILL + ".")) continue;
				was.put(key, gear.slot(key, now));
				// a loose one w/o an item isnt a drill any more
				gear.slot(key, held ? new Gear.Item(name, data) : null, now);
			}
			Surveyor.PROGRESSION.upgradesChanged();
		});
		return was;
	}

	private static void drillsBack(ClientGameTestContext context, Map<String, Gear.Seen> was) {
		context.runOnClient(mc -> {
			was.forEach((key, seen) -> {
				if (seen != null) Surveyor.PROGRESSION.gear().slot(key, seen.item(), seen.at());
			});
			Surveyor.PROGRESSION.upgradesChanged();
		});
		rowsBuilt(context);
	}

	// a bundle (rework 12-14): freezing spread X + three cold sources said to be level 1, so two rows make the next 20 together
	// cold resistance is worked back from the seeds freeze after (127). all unmarked again after
	private static void bundleShots(ClientGameTestContext context, int scale) {
		List<String> ids = List.of("attr_freezing_spread", "frozen_skin", "reaper_pepper", "attr_cold_resistance");
		context.runOnClient(mc -> ids.forEach(id -> Surveyor.PROGRESSION.mark(id, id.equals("attr_freezing_spread") ? 9 : 0)));
		rowsBuilt(context);
		// the row starts w/ where it gets u: "To 140 Cold Resistance"
		String to = context.computeOnClient(mc -> Surveyor.PROGRESSION_ROWS.result().list().stream().filter(r -> r.isBundle())
				.map(r -> Character.toUpperCase(r.where().charAt(0)) + r.where().substring(1)).findFirst().orElse(null));
		Finder row = to == null ? r -> null : label(to + "…");
		if (has(context, row)) {
			reveal(context, row, "bundle row");
			click(context, row, "bundle row");
			context.waitTicks(5);
			parkCursor(context);
			context.takeScreenshot("progression-bundle-scale" + scale);
			if (scale == 4) {
				context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
				context.waitTicks(5);
			}
			// the order w/ the step in it
			click(context, button("What to buy"), "buy order chip");
			context.waitTicks(5);
			parkCursor(context);
			context.takeScreenshot("progression-bundle-order-scale" + scale);
			click(context, button("All upgrades"), "all chip");
			context.waitTicks(5);
		} else {
			skip("progression-bundle-scale" + scale);
		}
		context.runOnClient(mc -> ids.forEach(Surveyor.PROGRESSION::unmark));
		rowsBuilt(context);
	}

	// the list is built off thread after a change
	private static void rowsBuilt(ClientGameTestContext context) {
		context.waitTicks(20);
		for (int i = 0; i < 60 && !context.computeOnClient(mc -> Surveyor.PROGRESSION_ROWS.state() == ProgressionRows.State.READY); i++) {
			context.waitTicks(5);
		}
		context.waitTicks(20);
	}

	// menus strip (rework 12-14, was a fold). seed: pets 1 of 3 pages, loadouts never read, the rest just now
	// the buttons stay grey: the scoreboard isnt SKYBLOCK + -Dskysurveyor.gametest turns MenuCommands off. nothing is clicked on them
	private static void menuShots(ClientGameTestContext context, int scale) {
		if (!has(context, label("Update from"))) {
			skip("progression-menus-scale" + scale);
			return;
		}
		parkCursor(context);
		context.takeScreenshot("progression-menus-scale" + scale);
		if (scale == 2) {
			// as on skyblock: lit, the ones left to read red. only for the shot, the tab builds them grey again
			context.runOnClient(mc -> {
				for (Menu m : Menu.values()) {
					for (String text : List.of(m.label, "✔ " + m.label)) {
						ButtonComponent b = findStarting(root(mc), ProgressionText.tree(text));
						if (b != null) b.active(true);
					}
				}
			});
			context.waitTicks(2);
			context.takeScreenshot("progression-menus-lit-scale2");
			// a read 2h ago: not yellow any more. a chip click builds the tab again
			context.runOnClient(mc -> Surveyor.PROGRESSION.gear().loadoutsRead(System.currentTimeMillis() - 2 * 60 * 60_000L));
			click(context, button("All upgrades"), "all chip");
			context.waitTicks(5);
			parkCursor(context);
			context.takeScreenshot("progression-menus-read-scale2");
		}
		// the panel over a menu opened w/ Open. started by hand here, nothing sent
		context.runOnClient(mc -> MenuGuideOverlay.started(Menu.PETS));
		context.setScreen(() -> fakeMenu("(1/3) Pets"));
		context.waitTicks(10);
		context.setScreen(() -> fakeMenu("(2/3) Pets"));
		context.waitTicks(10);
		parkCursor(context);
		context.takeScreenshot("progression-menu-panel-scale" + scale);
		// closed: back on the tab
		context.setScreen(() -> null);
		context.waitTicks(20);
		boolean back = context.computeOnClient(mc -> mc.gui.screen() instanceof JournalScreen);
		if (!back) throw new AssertionError("closing the menu didnt bring the tab back");
		if (scale == 2) {
			parkCursor(context);
			context.takeScreenshot("progression-menu-back-scale2");
			// leveling: 2 steps, the button on the way outlined
			context.runOnClient(mc -> MenuGuideOverlay.started(Menu.LEVELS));
			context.setScreen(ScreenShots::fakeLeveling);
			context.waitTicks(10);
			parkCursor(context);
			context.takeScreenshot("progression-menu-levels-scale2");
			context.setScreen(() -> null);
			context.waitTicks(20);
			// all pets on one page
			context.runOnClient(mc -> MenuGuideOverlay.started(Menu.PETS));
			context.setScreen(() -> fakeMenu("Pets"));
			context.waitTicks(10);
			parkCursor(context);
			context.takeScreenshot("progression-menu-one-page-scale2");
			context.setScreen(() -> null);
			context.waitTicks(20);
			// pages turned fast are all read. attributes: no items on a page, the seed stays as it is
			int reads = context.computeOnClient(mc -> Surveyor.PROGRESSION.gear().reads());
			for (int page = 9; page <= 12; page++) {
				String title = "(" + page + "/12) Attribute Menu";
				context.setScreen(() -> fakeMenu(title));
				context.waitTicks(2);
			}
			context.setScreen(() -> null);
			int read = context.computeOnClient(mc -> Surveyor.PROGRESSION.gear().reads()) - reads;
			if (read < 4) throw new AssertionError("only " + read + " of 4 fast pages read");
			context.waitTicks(5);
		}
	}

	// SkyBlock Leveling w/ Ways to Level Up at 16 + Close at 49, like log 2026-12-15_11-45-51
	private static net.minecraft.client.gui.screens.Screen fakeLeveling() {
		net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
		net.minecraft.world.SimpleContainer box = new net.minecraft.world.SimpleContainer(54);
		ItemStack pane = new ItemStack(Items.STAINED_GLASS_PANE.black());
		pane.set(DataComponents.CUSTOM_NAME, Component.literal(" "));
		for (int i = 0; i < 54; i++) box.setItem(i, pane.copy());
		ItemStack ways = new ItemStack(Items.WRITABLE_BOOK);
		ways.set(DataComponents.CUSTOM_NAME, Component.literal("§aWays to Level Up"));
		box.setItem(16, ways);
		ItemStack close = new ItemStack(Items.BARRIER);
		close.set(DataComponents.CUSTOM_NAME, Component.literal("§cClose"));
		box.setItem(49, close);
		return new net.minecraft.client.gui.screens.inventory.ContainerScreen(net.minecraft.world.inventory.ChestMenu.sixRows(1, mc.player.getInventory(), box),
				mc.player.getInventory(), Component.literal("SkyBlock Leveling"));
	}

	// a chest made on the client, nothing to do w/ the test world. no Close item, so the gear reader skips it
	private static net.minecraft.client.gui.screens.Screen fakeMenu(String title) {
		net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
		net.minecraft.world.SimpleContainer box = new net.minecraft.world.SimpleContainer(54);
		ItemStack pane = new ItemStack(Items.STAINED_GLASS_PANE.black());
		pane.set(DataComponents.CUSTOM_NAME, Component.literal(" "));
		for (int i = 0; i < 54; i++) {
			if (i < 9 || i >= 45 || i % 9 == 0 || i % 9 == 8) box.setItem(i, pane.copy());
		}
		for (int i = 0; i < 12; i++) box.setItem(10 + i / 7 * 9 + i % 7, new ItemStack(Items.BONE));
		ItemStack next = new ItemStack(Items.ARROW);
		next.set(DataComponents.CUSTOM_NAME, Component.literal("§aNext Page"));
		box.setItem(53, next);
		ItemStack close = new ItemStack(Items.BARRIER);
		close.set(DataComponents.CUSTOM_NAME, Component.literal("§cClose"));
		box.setItem(49, close);
		return new net.minecraft.client.gui.screens.inventory.ContainerScreen(net.minecraft.world.inventory.ChestMenu.sixRows(1, mc.player.getInventory(), box),
				mc.player.getInventory(), Component.literal(title));
	}

	// powder view (progression slice 7): seed trees, list, the top perk's panel, one that adds nothing
	private static void powderShots(ClientGameTestContext context, int scale) {
		List<String> names = context.computeOnClient(mc -> Surveyor.PROGRESSION_ROWS.result().perks().stream().map(p -> p.perk().name()).toList());
		if (names.isEmpty() || !has(context, buttonStarting("Powder"))) {
			skip("progression-powder-scale" + scale);
			return;
		}
		click(context, buttonStarting("Powder"), "powder view");
		context.waitTicks(5);
		parkCursor(context);
		context.takeScreenshot("progression-powder-scale" + scale);
		List<String> picks = scale == 2 ? List.of(names.getFirst(), "Eager Adventurer") : List.of(names.getFirst());
		for (String pick : picks) {
			if (!has(context, label(pick + "…"))) {
				skip("progression-perk-" + pick + "-scale" + scale);
				continue;
			}
			click(context, label(pick + "…"), pick);
			context.waitTicks(5);
			parkCursor(context);
			context.takeScreenshot("progression-perk-" + (pick.equals(names.getFirst()) ? "top" : "nothing") + "-scale" + scale);
			if (scale == 4) {
				context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
				context.waitTicks(5);
			}
		}
		click(context, buttonStarting("Upgrades"), "upgrades view");
		context.waitTicks(3);
	}

	// consumables view (progression slice 6): seed effects.json runs the potato. list, the running ones panel, a brewed ones parts
	private static void consumableShots(ClientGameTestContext context, int scale) {
		List<String> names = context.computeOnClient(mc -> Surveyor.PROGRESSION_ROWS.result().uses().stream().map(u -> u.name()).toList());
		if (names.isEmpty() || !has(context, buttonStarting("Consumables"))) {
			skip("progression-consumables-scale" + scale);
			return;
		}
		click(context, buttonStarting("Consumables"), "consumables view");
		context.waitTicks(5);
		parkCursor(context);
		context.takeScreenshot("progression-consumables-scale" + scale);
		List<String> picks = scale == 2 ? List.of("Chilled Pri", "Cold Resistance IV") : List.of("Chilled Pri");
		for (String pick : picks) {
			if (!has(context, label(pick + "…"))) {
				skip("progression-consumable-" + pick + "-scale" + scale);
				continue;
			}
			click(context, label(pick + "…"), pick);
			context.waitTicks(5);
			parkCursor(context);
			context.takeScreenshot("progression-consumable-" + (pick.startsWith("Cold") ? "potion" : "potato") + "-scale" + scale);
			if (scale == 4) {
				context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
				context.waitTicks(5);
			}
		}
		click(context, buttonStarting("Upgrades"), "upgrades view");
		context.waitTicks(3);
	}

	private static void guideShots(ClientGameTestContext context, int scale) {
		openJournal(context);
		clickCalculator(context);
		context.waitTicks(10);
		context.takeScreenshot("guide-scale" + scale);
		if (scale == 2) {
			maybeHover(context, label("A campfire never pays at your numbers"), "guide-campfire-line-scale2");
			maybeHover(context, label("Your last…"), "guide-past-line-scale2");
			if (has(context, label("Your last…"))) {
				click(context, label("Your last…"), "past line");
				context.waitTicks(10);
				context.takeScreenshot("guide-past-jump-scale2");
				toTop(context);
			}
		}
		// name, then 0 to 4 lapis: 2 lapis
		hoverCell(context, "Peridot", 3);
		context.waitTicks(5);
		context.takeScreenshot("guide-cell-scale" + scale);
		hoverLabel(context, "Your call");
		context.waitTicks(5);
		context.takeScreenshot("guide-legend-scale" + scale);
		hoverLabel(context, "All-time");
		context.waitTicks(5);
		context.takeScreenshot("guide-range-scale" + scale);
		hoverLabel(context, "Leaving is worth");
		context.waitTicks(5);
		context.takeScreenshot("guide-leaving-scale" + scale);
		hoverLabel(context, "Peridot");
		context.waitTicks(5);
		context.takeScreenshot("guide-gem-scale" + scale);
		mathShots(context, scale);
		if (scale == 2) {
			hoverLabel(context, "Mining Fiesta");
			context.waitTicks(5);
			context.takeScreenshot("guide-fiesta-scale" + scale);
		}
		// the explanation, closed by default
		clickLabel(context, "? How it works");
		context.waitTicks(10);
		context.takeScreenshot("guide-help-scale" + scale);
		clickLabel(context, "? How it works");
		context.waitTicks(5);
		// numbers always there, under the list
		scrollTo(context, "▼ How you play");
		context.takeScreenshot("guide-numbers-scale" + scale);
		// below the fold on 3 + 4
		if (scale == 2) {
			// typed spawn: its yellow mark undoes
			hover(context, sibling(label("Average spawn"), 2), "spawn mark");
			context.waitTicks(5);
			context.takeScreenshot("guide-undo-mark-scale" + scale);
			// text the box cant read stays, red
			click(context, sibling(label("Setup"), 1), "setup box");
			context.getInput().pressKey(GLFW.GLFW_KEY_END);
			backspace(context, 12);
			context.getInput().typeChars("1.5 mil");
			context.getInput().pressKey(GLFW.GLFW_KEY_ENTER);
			context.waitTicks(10);
			hoverLabel(context, "Setup");
			context.waitTicks(5);
			context.takeScreenshot("guide-unread-scale" + scale);
			click(context, sibling(label("Setup"), 1), "setup box");
			// click puts the cursor mid text
			context.getInput().pressKey(GLFW.GLFW_KEY_END);
			backspace(context, 12);
			context.getInput().pressKey(GLFW.GLFW_KEY_ENTER);
			context.waitTicks(10);
			hoverLabel(context, "Gems per block");
			context.waitTicks(5);
			context.takeScreenshot("guide-number-scale" + scale);
			hoverLabel(context, "Shafts of your spawn gem");
			context.waitTicks(5);
			context.takeScreenshot("guide-spawn-gem-scale" + scale);
			// mixed w/ the starting value till 10 gaps (your-numbers-design.md 4.5)
			hoverLabel(context, "Back after mining");
			context.waitTicks(5);
			context.takeScreenshot("guide-back-mined-scale" + scale);
			// no pet in the seed journal: lvl 100 golem start
			hoverLabel(context, "Pristine per corpse");
			context.waitTicks(5);
			context.takeScreenshot("guide-pristine-per-corpse-scale" + scale);
			// pick jade, then back to tracked
			clickButton(context, "Peridot ▾");
			context.waitTicks(5);
			hover(context, inList("Jade"), "Jade");
			shot(context, "guide-gem-list-scale" + scale);
			click(context, inList("Jade"), "Jade");
			context.waitTicks(20);
			hoverLabel(context, "Shafts of your spawn gem");
			context.waitTicks(5);
			context.takeScreenshot("guide-gem-picked-scale" + scale);
			clickButton(context, "Jade ▾");
			context.waitTicks(5);
			click(context, inList("Tracked"), "Tracked");
			context.waitTicks(20);
			hoverLabel(context, "Freeze after");
			context.waitTicks(5);
			context.takeScreenshot("guide-campfire-adds-scale" + scale);
			hoverLabel(context, "Freeze after");
			context.waitTicks(5);
			context.takeScreenshot("guide-freeze-after-scale" + scale);
			// ticks ur ticks leave open: ? + both counts
			hoverLabel(context, "Ticks on Topaz");
			context.waitTicks(5);
			context.takeScreenshot("guide-open-ticks-scale" + scale);
			parkCursor(context);
		}
		// fold one to its title, then back
		scrollTo(context, "▼ How you play");
		clickLabel(context, "▼ How you play");
		context.waitTicks(10);
		context.takeScreenshot("guide-folded-scale" + scale);
		clickLabel(context, "▶ How you play");
		context.waitTicks(10);
		scrollTo(context, "▼ Efficiency per layout");
		context.takeScreenshot("guide-layouts-scale" + scale);
		hoverLabel(context, "Peridot 2");
		context.waitTicks(5);
		context.takeScreenshot("guide-layout-tip-scale" + scale);
		parkCursor(context);
		if (scale == 2) {
			scrollTo(context, "▼ Past shafts");
			context.takeScreenshot("guide-past-scale" + scale);
		}
		// reset all sits up top now, asks twice. hover sth on screen to scroll
		toTop(context);
		clickButton(context, "Reset all");
		context.waitTicks(5);
		context.takeScreenshot("guide-reset-scale" + scale);
	}

	private static void settingsShots(ClientGameTestContext context, int scale) {
		context.setScreen(() -> new SettingsScreen(null));
		context.waitTicks(10);
		context.takeScreenshot("settings-scale" + scale);
		for (String[] cat : new String[][]{{"In a shaft", "shaft"}, {"Mining", "mining"}, {"Journal", "journal"}, {"Badges", "badges"}, {"Bug reports", "dev"}}) {
			clickLabel(context, cat[0]);
			context.waitTicks(10);
			context.takeScreenshot("settings-" + cat[1] + "-scale" + scale);
		}
		// scale 2 = help pane, 3 and 4 = the row's hover
		clickLabel(context, "In a shaft");
		context.waitTicks(10);
		hoverLabel(context, "Shaft summary");
		shot(context, "settings-row-hover-scale" + scale);
		if (scale > 2) {
			openDrop(context, "Shaft summary");
			hover(context, inList("Toast"), "Toast option");
			shot(context, "settings-option-tip-scale" + scale);
			context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
			context.waitTicks(5);
		}
		parkCursor(context);
		perItemShots(context, scale);
	}

	// per item panel (0.31 s5): folded, mined gems open w/ picks + a switch off, a hover, ironman
	private static void perItemShots(ClientGameTestContext context, int scale) {
		context.runOnClient(mc -> Surveyor.SETTINGS.change(s -> s.withMoney(s.money().withItemRules(ItemRules.NONE).withIronman(false))));
		clickLabel(context, "Coins");
		context.waitTicks(10);
		// below the fold at scale 4
		click(context, button("Edit"), "Per item Edit");
		context.waitTicks(10);
		if (!context.computeOnClient(mc -> mc.gui.screen() instanceof PerItemScreen)) throw new AssertionError("Edit didnt open the panel");
		shot(context, "per-item-scale" + scale);
		Finder part = up(label("Mined gems…"), 3);
		if (!has(context, part)) {
			skip("per-item-open-scale" + scale + " (no mined gems)");
			context.setScreen(() -> null);
			return;
		}
		click(context, child(child(part, 0), 0), "fold Mined gems");
		context.waitTicks(5);
		clickChip(context, child(part, 1), 1);
		clickChip(context, child(sibling(part, 1), 1), 2);
		click(context, child(sibling(part, 2), -1), "2nd gem switch");
		click(context, child(up(label("Glossy Gemstones"), 3), -1), "Glossy switch");
		context.waitTicks(5);
		ItemRules rules = context.computeOnClient(mc -> Surveyor.SETTINGS.get().money().rules());
		if (rules.get(ItemRules.part(ShaftValue.Part.MINED)).sell() != ItemRules.Sell.SELL_OFFER || rules.rules().size() != 4
				|| !Boolean.FALSE.equals(rules.get(ItemRules.part(ShaftValue.Part.GLOSSY)).count())) {
			throw new AssertionError("Panel clicks gave " + rules.rules());
		}
		shot(context, "per-item-open-scale" + scale);
		hover(context, child(child(sibling(part, 1), 0), 0), "1st gem name");
		shot(context, "per-item-hover-scale" + scale);
		parkCursor(context);
		context.runOnClient(mc -> Surveyor.SETTINGS.change(s -> s.withMoney(s.money().withIronman(true))));
		context.waitTicks(5);
		shot(context, "per-item-ironman-scale" + scale);
		context.runOnClient(mc -> Surveyor.SETTINGS.change(s -> s.withMoney(s.money().withIronman(false))));
		context.waitTicks(5);
		if (scale == 2) {
			clickButton(context, "Done");
			context.waitTicks(10);
			hover(context, label("Per item"), "Per item row");
			shot(context, "settings-per-item-help-scale2");
			parkCursor(context);
			click(context, button("Edit"), "Per item Edit");
			context.waitTicks(10);
		}
		clickButton(context, "Reset all");
		context.waitTicks(5);
		if (!context.computeOnClient(mc -> Surveyor.SETTINGS.get().money().rules().isEmpty())) throw new AssertionError("Reset all left rules");
		context.setScreen(() -> null);
	}

	// i = chip from the left, 4 of them
	private static void clickChip(ClientGameTestContext context, Finder chips, int i) {
		reveal(context, chips, "chips");
		double[] at = context.computeOnClient(mc -> {
			UIComponent c = need(mc, chips, "chips");
			int scale = mc.getWindow().getGuiScale();
			return new double[]{(c.x() + c.width() * (i + 0.5) / 4) * scale, (c.y() + c.height() / 2.0) * scale};
		});
		context.getInput().setCursorPos(at[0], at[1]);
		context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
		parkCursor(context);
		context.waitTicks(3);
	}

	// christmas look on the hud boxes + sidebar, both styles, then off
	private static void looksShots(ClientGameTestContext context, TestSingleplayerContext world, int scale) {
		LiveLooks.today = () -> CHRISTMAS;
		sidebar(world);
		Map<String, Boolean> elsewhere = new HashMap<>();
		context.runOnClient(mc -> {
			HudLayout layout = Surveyor.HUD.layout();
			layout.boxes.forEach(box -> {
				elsewhere.put(box.id, box.showElsewhere);
				box.showElsewhere = true;
			});
			Surveyor.HUD.setLayout(layout);
		});
		context.setScreen(() -> null);
		for (LooksSettings.Style style : LooksSettings.Style.values()) {
			context.runOnClient(mc -> Surveyor.SETTINGS.change(s -> s.withLooks(s.looks().withStyle(style))));
			context.waitTicks(20);
			context.takeScreenshot("looks-" + style.name().toLowerCase(Locale.ROOT) + "-scale" + scale);
		}
		context.runOnClient(mc -> Surveyor.SETTINGS.change(s -> s.withLooks(s.looks().withLook(LooksSettings.Look.OFF))));
		context.waitTicks(20);
		context.takeScreenshot("looks-off-scale" + scale);
		context.runOnClient(mc -> Surveyor.SETTINGS.change(s -> s.withLooks(LooksSettings.DEFAULTS)));
		context.setScreen(() -> new EditHudScreen(null, Surveyor.HUD));
		context.waitTicks(10);
		context.takeScreenshot("looks-editor-scale" + scale);
		context.setScreen(() -> new SettingsScreen(null));
		context.waitTicks(10);
		clickLabel(context, "Looks");
		context.waitTicks(10);
		context.takeScreenshot("looks-settings-scale" + scale);
		hoverLabel(context, "Snowman moves");
		shot(context, "looks-help-scale" + scale);
		parkCursor(context);
		openDrop(context, "Colour");
		shot(context, "looks-colour-drop-scale" + scale);
		context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
		context.waitTicks(5);
		context.setScreen(() -> null);
		context.runOnClient(mc -> {
			HudLayout layout = Surveyor.HUD.layout();
			layout.boxes.forEach(box -> box.showElsewhere = elsewhere.getOrDefault(box.id, box.showElsewhere));
			Surveyor.HUD.setLayout(layout);
		});
		world.getServer().runCommand("scoreboard objectives setdisplay sidebar");
		LiveLooks.today = () -> NOT_DECEMBER;
	}

	// a sidebar like skyblock's, lines from rec 2026-11-21 shortened
	private static void sidebar(TestSingleplayerContext world) {
		world.getServer().runCommand("scoreboard objectives add sv dummy \"SKYBLOCK\"");
		world.getServer().runCommand("scoreboard objectives setdisplay sidebar sv");
		String[] lines = { "Glacite_Mineshafts", "Purse:_58,213,004", "Bits:_1,204", "Cold:_-12", "Corpses:_2", "www.hypixel.net" };
		for (int i = 0; i < lines.length; i++) {
			world.getServer().runCommand("scoreboard players set " + lines[i] + " sv " + (lines.length - i));
		}
	}

	private static void hudShots(ClientGameTestContext context, int scale) {
		context.setScreen(() -> new EditHudScreen(null, Surveyor.HUD));
		context.waitTicks(10);
		context.takeScreenshot("hud-editor-scale" + scale);
		placeShots(context, "hud-editor", scale);
		clickButton(context, "?");
		context.waitTicks(5);
		context.takeScreenshot("hud-help-scale" + scale);
		// scrolls on small screens
		double[] card = helpCard(context);
		if (card[4] > 0) {
			context.getInput().setCursorPos(card[0], card[1]);
			context.getInput().scroll(-60);
			context.waitTicks(5);
			parkCursor(context);
			context.waitTicks(3);
			context.takeScreenshot("hud-help-end-scale" + scale);
		}
		clickButton(context, "?");
		context.waitTicks(5);
		clickButton(context, "+ Preset");
		context.waitTicks(5);
		context.takeScreenshot("hud-preset-scale" + scale);
		// 1st click outside only closes it
		context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
		context.waitTicks(5);
		clickBox(context, "spawn");
		context.waitTicks(10);
		context.takeScreenshot("hud-edit-box-scale" + scale);
		// format buttons say 1:42, not m:ss
		click(context, sibling(up(label("Lines (…"), 1), 1), "first line");
		context.waitTicks(10);
		context.takeScreenshot("hud-line-page-scale" + scale);
		context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
		context.waitTicks(10);
		// periods are chips
		clickButton(context, "+ Add line");
		context.waitTicks(10);
		context.takeScreenshot("hud-add-line-scale" + scale);
		context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
		context.waitTicks(10);
		titleShots(context, scale);
	}

	// alert titles dragged up left + scrolled smaller, then the alert in game there
	private static void titleShots(ClientGameTestContext context, int scale) {
		context.setScreen(() -> new EditHudScreen(null, Surveyor.HUD));
		context.waitTicks(10);
		double[] from = boxCenter(context, HudLayout.ALERTS_ID);
		context.getInput().setCursorPos(from[0], from[1]);
		context.getInput().holdMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
		context.waitTicks(2);
		double[] to = {from[0] * 0.6, from[1] * 0.45};
		context.getInput().setCursorPos((from[0] + to[0]) / 2, (from[1] + to[1]) / 2);
		context.waitTicks(2);
		context.getInput().setCursorPos(to[0], to[1]);
		context.waitTicks(2);
		context.getInput().releaseMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
		context.waitTicks(2);
		context.getInput().scroll(-3);
		context.waitTicks(5);
		parkCursor(context);
		context.waitTicks(5);
		context.takeScreenshot("hud-titles-moved-scale" + scale);
		HudLayout.Box moved = context.computeOnClient(mc -> Surveyor.HUD.layout().alerts);
		if (moved == null || Math.abs(moved.scale - 0.7f) > 0.01f) throw new AssertionError("Alert spot not moved + sized: " + moved);
		if (context.computeOnClient(mc -> Surveyor.HUD.layout().entryTitle) != null) throw new AssertionError("Entry title moved too");
		context.setScreen(() -> null);
		context.runOnClient(mc -> Surveyor.ABILITY.showReady());
		context.waitTicks(10);
		context.takeScreenshot("alert-moved-scale" + scale);
		context.runOnClient(mc -> {
			Surveyor.HUD.layout().alerts = null;
			Surveyor.HUD.save();
		});
		context.waitTicks(2);
	}

	// bug reports page: a check's help in the pane, then the fine ones opened
	private static void checkShots(ClientGameTestContext context) {
		// only a row of its own when not fine, fresh prices fold it in
		if (context.computeOnClient(mc -> findLabel(root(mc), "Prices") != null)) {
			hoverLabel(context, "Prices");
			shot(context, "settings-checks-help-scale2");
		} else {
			skip("settings-checks-help (Prices is fine)");
		}
		// "4 fine, 4 can't tell yet  Calculator, ..."
		for (int n = 1; n <= 12; n++) {
			String fine = n + " fine…";
			if (context.computeOnClient(mc -> findLabel(root(mc), fine) != null)) {
				clickLabel(context, fine);
				context.waitTicks(10);
				shot(context, "settings-checks-open-scale2");
				clickLabel(context, "Show less");
				context.waitTicks(10);
				return;
			}
		}
		skip("checks: no fine row");
	}

	// last, they leave an error + a crash behind. the crash report is made up
	private static void crashShots(ClientGameTestContext context) {
		setScale(context, 2);
		context.setScreen(() -> null);
		context.runOnClient(mc -> Guard.run("shots test", () -> {
			throw new IllegalStateException("test");
		}));
		context.waitTicks(10);
		shot(context, "error-notice-chat");
		Path file = Path.of("crash-reports", "crash-2026-12-04_10.00.00-client.txt");
		context.runOnClient(mc -> Surveyor.lastCrash = new CrashPickup.Crash(file, true, "Ticking screen",
				List.of("java.lang.IllegalStateException: boom", "at net.minecraft.client.Minecraft.tick(Minecraft.java:3)")));
		context.setScreen(() -> new SettingsScreen(null));
		context.waitTicks(10);
		clickLabel(context, "Bug reports");
		context.waitTicks(10);
		parkCursor(context);
		shot(context, "settings-crash-scale2");
		context.runOnClient(mc -> Surveyor.lastCrash = null);
		context.setScreen(() -> null);
	}

	// frames for the bug report how-to gif (Docs/tools/report-gif), cursor spots in howto-cursor.txt
	private static void howtoShots(ClientGameTestContext context) {
		List<String> cursor = new ArrayList<>();
		setScale(context, 4);
		context.setScreen(() -> null);
		context.runOnClient(mc -> mc.gui.hud.getChat().clearMessages(false));
		context.setScreen(() -> new ChatScreen("", false));
		context.waitTicks(5);
		shot(context, "howto-chat-0");
		String command = "/sv bug";
		for (int i = 0; i < command.length(); i++) {
			context.getInput().typeChars(String.valueOf(command.charAt(i)));
			shot(context, "howto-chat-" + (i + 1));
		}
		context.getInput().pressKey(GLFW.GLFW_KEY_ENTER);
		// built on the io thread
		context.waitTicks(60);
		parkCursor(context);
		shot(context, "howto-report");
		cursor.add("howto-report-chip " + howtoAt(context, label -> findLabel(label, "Wrong number")));
		hoverLabel(context, "Wrong number");
		shot(context, "howto-report-chip");
		context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
		context.waitTicks(60);
		shot(context, "howto-picked");
		// cursor off the chip while it moves to Save
		parkCursor(context);
		shot(context, "howto-picked-plain");
		double[] save = context.computeOnClient(mc -> {
			ButtonComponent button = find(root(mc), "Save report");
			int scale = mc.getWindow().getGuiScale();
			return new double[]{(button.x() + button.width() / 2.0) * scale, (button.y() + button.height() / 2.0) * scale};
		});
		context.getInput().setCursorPos(save[0], save[1]);
		cursor.add("howto-save " + (int) save[0] + " " + (int) save[1]);
		shot(context, "howto-save");
		context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
		context.waitTicks(60);
		shot(context, "howto-saved");
		parkCursor(context);
		try {
			java.nio.file.Path out = java.nio.file.Path.of("screenshots", "howto-cursor.txt");
			java.nio.file.Files.createDirectories(out.getParent());
			java.nio.file.Files.write(out, cursor);
		} catch (java.io.IOException e) {
			throw new AssertionError("Couldnt save the cursor spots", e);
		}
		context.setScreen(() -> null);
	}

	// window px of a label's left end, where hoverLabel puts the cursor
	private static String howtoAt(ClientGameTestContext context, java.util.function.Function<UIComponent, LabelComponent> finder) {
		return context.computeOnClient(mc -> {
			LabelComponent label = finder.apply(root(mc));
			int scale = mc.getWindow().getGuiScale();
			return (int) ((label.x() + 4) * scale) + " " + (int) ((label.y() + label.height() / 2.0) * scale);
		});
	}

	// the report screen as a player gets there, the copied text saved for ./gradlew report
	private static void reportText(ClientGameTestContext context) {
		context.runOnClient(mc -> mc.keyboardHandler.setClipboard(""));
		for (int scale : SCALES) {
			setScale(context, scale);
			context.setScreen(() -> new SettingsScreen(null));
			context.waitTicks(10);
			clickLabel(context, "Bug reports");
			context.waitTicks(10);
			if (scale == 2) checkShots(context);
			// checks on top push it down
			reveal(context, button("Make a report"), "Make a report");
			clickButton(context, "Make a report");
			// built on the io thread
			context.waitTicks(40);
			parkCursor(context);
			shot(context, "report-scale" + scale);
			if (scale == 2) {
				clickLabel(context, "Wrong number");
				click(context, first(TextBoxComponent.class), "report note");
				context.getInput().typeChars("coins / h looks low");
				clickLabel(context, "PC");
				context.waitTicks(40);
				parkCursor(context);
				shot(context, "report-picked-scale2");
				// leaving w/o copying stays open once
				clickButton(context, "Close");
				context.waitTicks(5);
				parkCursor(context);
				shot(context, "report-not-sent-scale2");
			}
			clickButton(context, "Copy text");
			for (int i = 0; i < 100 && context.computeOnClient(mc -> mc.keyboardHandler.getClipboard()).isEmpty(); i++) context.waitTicks(2);
			context.waitTicks(20);
			parkCursor(context);
			shot(context, "report-copied-scale" + scale);
			if (scale == 2) {
				String copied = context.computeOnClient(mc -> mc.keyboardHandler.getClipboard());
				try {
					java.nio.file.Path out = java.nio.file.Path.of("screenshots", "report.txt");
					java.nio.file.Files.createDirectories(out.getParent());
					java.nio.file.Files.writeString(out, copied);
				} catch (java.io.IOException e) {
					throw new AssertionError("Couldnt save the report", e);
				}
			}
			context.runOnClient(mc -> mc.keyboardHandler.setClipboard(""));
		}
		setScale(context, 2);
		context.setScreen(() -> null);
	}

	// vanilla controls at its end, where mod keys sit. the mark key is only there for recorders or once bound
	// calculator math: the chip opens the first row, a cell opens on that cell
	private static void mathShots(ClientGameTestContext context, int scale) {
		clickButton(context, "Math");
		context.waitTicks(10);
		context.takeScreenshot("math-scale" + scale);
		clickButton(context, "Done");
		context.waitTicks(10);
		hoverCell(context, "Peridot", 3);
		context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
		parkCursor(context);
		context.waitTicks(10);
		context.takeScreenshot("math-cell-scale" + scale);
		if (scale == 2) {
			// a number's hover: time away's 2nd number (back after mining)
			double[] at = context.computeOnClient(mc -> {
				LabelComponent name = findLabel(root(mc), "Time away");
				if (name == null) throw new AssertionError("No Time away on " + mc.gui.screen());
				UIComponent numbers = ((ParentUIComponent) name.parent().parent()).children().get(2);
				return center(mc, ((ParentUIComponent) numbers).children().get(2));
			});
			context.getInput().setCursorPos(at[0], at[1]);
			shot(context, "math-number-scale" + scale);
			hoverLabel(context, "Time away");
			shot(context, "math-name-scale" + scale);
			parkCursor(context);
			clickLabel(context, "Leaving is worth");
			shot(context, "math-leaving-scale" + scale);
			clickLabel(context, "Coins");
			shot(context, "math-coins-scale" + scale);
			clickLabel(context, "Key corpse");
			shot(context, "math-key-scale" + scale);
			clickLabel(context, "In a shaft");
			shot(context, "math-live-scale" + scale);
			clickLabel(context, "Your numbers");
			shot(context, "math-yours-scale" + scale);
			clickButton(context, "Copy");
			shot(context, "math-copied-scale" + scale);
			String copied = context.computeOnClient(mc -> mc.keyboardHandler.getClipboard());
			try {
				java.nio.file.Path out = java.nio.file.Path.of("screenshots", "math-copy.txt");
				java.nio.file.Files.createDirectories(out.getParent());
				java.nio.file.Files.writeString(out, copied);
			} catch (java.io.IOException e) {
				throw new AssertionError("Couldnt save the copied math", e);
			}
		} else {
			scrollIn(context, label("Shaft gain"), -12);
			shot(context, "math-scrolled-scale" + scale);
			reveal(context, label("In a shaft"), "In a shaft");
			scrollIn(context, label("In a shaft"), -6);
			shot(context, "math-live-scale" + scale);
			reveal(context, label("Your gear"), "Your gear");
			scrollIn(context, label("Your gear"), -6);
			shot(context, "math-yours-scale" + scale);
		}
		clickButton(context, "Done");
		context.waitTicks(10);
	}

	private static void controlsShot(ClientGameTestContext context, String name) {
		setScale(context, 2);
		context.setScreen(() -> new KeyBindsScreen(null, Minecraft.getInstance().options));
		context.waitTicks(10);
		boolean mark = context.computeOnClient(mc -> {
			try {
				Field field = KeyBindsScreen.class.getDeclaredField("keyBindsList");
				field.setAccessible(true);
				KeyBindsList keys = (KeyBindsList) field.get(mc.gui.screen());
				keys.setScrollAmount(keys.maxScrollAmount());
			} catch (ReflectiveOperationException e) {
				throw new AssertionError(e);
			}
			return Arrays.stream(mc.options.keyMappings).anyMatch(key -> key.getName().equals(MarkKey.NAME));
		});
		context.waitTicks(5);
		context.takeScreenshot(name);
		System.out.println("[shots] mark key in controls: " + mark);
	}

	// some menus read: still no list. the last one read: the list
	private static void firstTimeShots(ClientGameTestContext context) {
		setScale(context, 2);
		context.runOnClient(mc -> {
			Gear gear = Surveyor.PROGRESSION.gear();
			long now = System.currentTimeMillis();
			gear.slot("menu.cloak", null, now);
			gear.loadoutsRead(now);
			gear.page(Gear.PETS, 1, 3, List.of(), now);
		});
		context.setScreen(JournalScreen::onProgression);
		rowsBuilt(context);
		parkCursor(context);
		context.takeScreenshot("progression-fresh-some-scale2");
		if (has(context, label("Update from"))) throw new AssertionError("the list shows w/ menus left to read");
		context.runOnClient(mc -> {
			Gear gear = Surveyor.PROGRESSION.gear();
			long now = System.currentTimeMillis();
			for (int page = 1; page <= 3; page++) gear.page(Gear.PETS, page, 3, List.of(), now);
			gear.page(Gear.ACCESSORIES, 1, 1, List.of(), now);
			gear.page(Gear.ATTRIBUTES, 1, 1, List.of(), now);
			gear.page(Gear.LEVELS, Gear.LEVELS_ESSENCE, 2, List.of(), now);
			gear.page(Gear.LEVELS, Gear.LEVELS_CONSUMED, 2, List.of(), now);
			gear.tree("test", true, Map.of(), true, true, now);
		});
		context.setScreen(JournalScreen::onProgression);
		rowsBuilt(context);
		parkCursor(context);
		context.takeScreenshot("progression-fresh-done-scale2");
		if (!has(context, label("Update from"))) throw new AssertionError("every menu read and still no list");
		if (!context.computeOnClient(mc -> Surveyor.PROGRESSION.gear().synced())) throw new AssertionError("not saved as synced");
		clickButton(context, "Overview");
		context.waitTicks(10);
	}

	// -Pfresh, no journal: empty screens + the starting values line on top
	private static void freshShots(ClientGameTestContext context) {
		for (int scale : SCALES) {
			setScale(context, scale);
			Surveyor.MONEY.refresh();
			context.setScreen(JournalScreen::new);
			context.waitTicks(20);
			context.takeScreenshot("journal-scale" + scale);
			clickButton(context, "Stats");
			context.waitTicks(10);
			context.takeScreenshot("stats-scale" + scale);
			// scale 4 cuts the tab to its name
			clickCalculator(context);
			context.waitTicks(20);
			context.takeScreenshot("guide-fresh-scale" + scale);
			hoverLabel(context, STARTING);
			context.waitTicks(5);
			context.takeScreenshot("guide-fresh-tip-scale" + scale);
			parkCursor(context);
			// show/hide chip went in 0.28.0-alpha.29. a picked gem w/o portals starts at the last block rule
			if (scale == 2) {
				clickButton(context, "Tracked ▾");
				context.waitTicks(5);
				context.takeScreenshot("guide-gem-list-scale" + scale);
				click(context, inList("Peridot"), "Peridot");
				context.waitTicks(20);
				hoverLabel(context, "Shafts of your spawn gem");
				context.waitTicks(5);
				context.takeScreenshot("guide-fresh-gem-scale" + scale);
				clickButton(context, "Peridot ▾");
				context.waitTicks(5);
				click(context, inList("Tracked"), "Tracked");
				context.waitTicks(20);
				parkCursor(context);
			}
			// no menu read yet: the menus in place of the list
			clickButton(context, "Progression");
			rowsBuilt(context);
			parkCursor(context);
			context.takeScreenshot("progression-fresh-scale" + scale);
			// the journal reopens on the last tab
			clickButton(context, "Overview");
			context.waitTicks(10);
		}
		firstTimeShots(context);
		for (int scale : SCALES) {
			setScale(context, scale);
			context.setScreen(() -> new EditHudScreen(null, Surveyor.HUD));
			context.waitTicks(10);
			context.takeScreenshot("hud-editor-scale" + scale);
			placeShots(context, "hud-editor", scale);
		}
		setScale(context, 2);
		// spawn + shaft box share a spot, a click picks the one on top
		context.setScreen(() -> new EditHudScreen(null, Surveyor.HUD));
		context.waitTicks(10);
		clickBox(context, "spawn");
		context.waitTicks(10);
		context.takeScreenshot("hud-click-elsewhere-scale2");
		place(context, false, true);
		clickLabel(context, "HUD");
		context.waitTicks(5);
		clickBox(context, "spawn");
		context.waitTicks(10);
		context.takeScreenshot("hud-click-shaft-scale2");
		// same spot again = the box under it
		clickBox(context, "spawn");
		context.waitTicks(10);
		context.takeScreenshot("hud-click-through-scale2");
		place(context, null, null);
		// default shaft box title + shaft name in add line
		context.setScreen(() -> new EditHudScreen(null, Surveyor.HUD));
		context.waitTicks(10);
		place(context, false, true);
		clickBox(context, "shaft");
		context.waitTicks(10);
		context.takeScreenshot("hud-shaft-box-scale2");
		clickButton(context, "+ Add line");
		context.waitTicks(10);
		reveal(context, label("Shaft name"), "Shaft name");
		hoverLabel(context, "Shaft name");
		context.waitTicks(5);
		context.takeScreenshot("hud-add-line-shaft-name-scale2");
		parkCursor(context);
		// pickaxe ability line, 0.28.2-alpha.2
		reveal(context, label("Pickaxe ability"), "Pickaxe ability");
		hoverLabel(context, "Pickaxe ability");
		context.waitTicks(5);
		context.takeScreenshot("hud-add-line-ability-scale2");
		clickLabel(context, "Pickaxe ability");
		context.waitTicks(10);
		parkCursor(context);
		context.takeScreenshot("hud-ability-line-scale2");
		context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
		context.waitTicks(10);
		place(context, null, null);
		context.setScreen(() -> new SettingsScreen(null));
		context.waitTicks(10);
		context.takeScreenshot("settings-scale2");
		clickLabel(context, "In a shaft");
		context.waitTicks(10);
		context.takeScreenshot("settings-shaft-scale2");
		context.setScreen(() -> new EditHudScreen(null, Surveyor.HUD));
		context.waitTicks(10);
		clickButton(context, "+ Preset");
		context.waitTicks(5);
		context.takeScreenshot("hud-preset-scale2");
		context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
		context.waitTicks(5);
		clickBox(context, null);
		context.waitTicks(10);
		context.takeScreenshot("hud-edit-box-scale2");
	}

	private static void overviewExtras(ClientGameTestContext context, String biggest) {
		context.setScreen(JournalScreen::new);
		context.waitTicks(20);
		// only Lapis has a header tip on the overview
		if (has(context, label("Lapis"))) {
			hover(context, label("Lapis"), "Lapis header");
			shot(context, "overview-header-tip-scale2");
		} else {
			skip("overview-header-tip (no Lapis column)");
		}
		// every column has one since alpha.30
		maybeHover(context, label("Avg spawn"), "overview-spawn-tip-scale2");
		maybeHover(context, label("Coins / h"), "overview-coinrate-tip-scale2");
		hover(context, label(biggest), "session row");
		shot(context, "overview-row-hover-scale2");
		// length cell has the breaks tip
		hover(context, sibling(label(biggest), 1), "session length");
		shot(context, "overview-length-tip-scale2");
		String day = DAY.format(Instant.ofEpochMilli(biggestSession(context).start()).atZone(ZoneId.systemDefault()));
		if (has(context, label(day))) {
			hover(context, label(day), "day row");
			shot(context, "overview-day-hover-scale2");
			hover(context, sibling(label(day), 1), "day length");
			shot(context, "overview-day-length-tip-scale2");
		} else {
			skip("overview-day-hover (no " + day + " day row)");
		}
		hover(context, button("Settings"), "Settings button");
		shot(context, "topbar-hover-scale2");
		// the one tab that says what its for
		hover(context, button("Calculator (WIP)"), "Calculator tab");
		shot(context, "topbar-calculator-tip-scale2");
		parkCursor(context);
	}

	// edit mode on the open session, a shaft picked. ends on the default layout again
	private static void layoutShots(ClientGameTestContext context, int scale) {
		hover(context, label("Shaft"), "Shaft header");
		context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
		parkCursor(context);
		context.waitTicks(10);
		shown(context, label("Not shown"), "layout panel after a right-click");
		context.takeScreenshot("layout-scale" + scale);

		for (String add : List.of("Exit", "Pristine")) {
			click(context, lastLabel(add), add + " row");
			context.waitTicks(5);
		}
		click(context, lastLabel("Powder"), "Powder row");
		context.waitTicks(5);
		List<String> picked = context.computeOnClient(mc -> Surveyor.SETTINGS.get().journalLayout().shaftList());
		if (!picked.equals(List.of("number", "shaft", "time", "spawn", "inside", "corpses", "mined", "eff", "exit", "pristine", "right", "coins"))) {
			throw new AssertionError("Layout after 3 clicks: " + picked);
		}
		context.takeScreenshot("layout-changed-scale" + scale);

		// a row held over another one
		hover(context, lastLabel("Pristine"), "Pristine row");
		context.getInput().holdMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
		context.waitTicks(2);
		double[] to = context.computeOnClient(mc -> {
			UIComponent target = need(mc, lastLabel("Corpses"), "Corpses row");
			int guiScale = mc.getWindow().getGuiScale();
			return new double[]{(target.x() + 20) * guiScale, (target.y() + 2) * guiScale};
		});
		context.getInput().setCursorPos(to[0], to[1]);
		context.waitTicks(5);
		context.takeScreenshot("layout-row-drag-scale" + scale);
		context.getInput().releaseMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
		parkCursor(context);
		context.waitTicks(5);
		picked = context.computeOnClient(mc -> Surveyor.SETTINGS.get().journalLayout().shaftList());
		if (picked.indexOf("pristine") != picked.indexOf("corpses") - 1) throw new AssertionError("Pristine not before Corpses: " + picked);
		// a title over the free room, past its middle: the start of the right side, in front of Coins
		double[] free = context.computeOnClient(mc -> {
			UIComponent coins = need(mc, label("Coins"), "Coins header");
			int guiScale = mc.getWindow().getGuiScale();
			return new double[]{(coins.x() + 1) * guiScale, (coins.y() + 4) * guiScale};
		});
		// corpses never drops, so its a title at every scale
		hover(context, label("Corpses"), "Corpses header");
		context.getInput().holdMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
		context.waitTicks(2);
		context.getInput().setCursorPos(free[0], free[1]);
		context.waitTicks(5);
		context.takeScreenshot("layout-title-side-scale" + scale);
		context.getInput().releaseMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
		parkCursor(context);
		context.waitTicks(5);
		picked = context.computeOnClient(mc -> Surveyor.SETTINGS.get().journalLayout().shaftList());
		if (picked.indexOf("corpses") != picked.indexOf("right") + 1) throw new AssertionError("Corpses not on the right: " + picked);
		// a panel row under the Right heading
		reveal(context, label("Right"), "Right heading");
		hover(context, lastLabel("Inside"), "Inside row");
		context.getInput().holdMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
		context.waitTicks(2);
		double[] under = context.computeOnClient(mc -> {
			UIComponent heading = need(mc, label("Right"), "Right heading").parent();
			int guiScale = mc.getWindow().getGuiScale();
			return new double[]{(heading.x() + 20) * guiScale, (heading.y() + heading.height() - 2) * guiScale};
		});
		context.getInput().setCursorPos(under[0], under[1]);
		context.waitTicks(5);
		context.takeScreenshot("layout-row-side-scale" + scale);
		context.getInput().releaseMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
		parkCursor(context);
		context.waitTicks(5);
		picked = context.computeOnClient(mc -> Surveyor.SETTINGS.get().journalLayout().shaftList());
		if (picked.indexOf("inside") != picked.indexOf("right") + 1) throw new AssertionError("Inside not first on the right: " + picked);
		context.takeScreenshot("layout-sides-scale" + scale);

		for (String add : List.of("Mayhem", "Cold", "Scrap", "Blocks", "In boost", "Campfire")) {
			click(context, lastLabel(add), add + " row");
			context.waitTicks(5);
		}
		context.takeScreenshot("layout-full-scale" + scale);
		if (has(context, label("no room"))) {
			reveal(context, label("no room"), "no room row");
			parkCursor(context);
			context.waitTicks(5);
			context.takeScreenshot("layout-no-room-scale" + scale);
		} else {
			skip("layout-no-room-scale" + scale);
		}
		// titles: Coins in front of Shaft, Mined off the table. both always have a title
		double[] shaft = context.computeOnClient(mc -> {
			UIComponent target = need(mc, label("Shaft"), "Shaft header");
			int guiScale = mc.getWindow().getGuiScale();
			return new double[]{(target.x() + 1) * guiScale, (target.y() + 4) * guiScale};
		});
		hover(context, label("Coins"), "Coins header");
		context.getInput().holdMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
		context.waitTicks(2);
		context.getInput().setCursorPos(shaft[0], shaft[1]);
		context.waitTicks(5);
		context.takeScreenshot("layout-title-drag-scale" + scale);
		context.getInput().releaseMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
		parkCursor(context);
		context.waitTicks(5);
		picked = context.computeOnClient(mc -> Surveyor.SETTINGS.get().journalLayout().shaftList());
		if (picked.indexOf("coins") != picked.indexOf("shaft") - 1) throw new AssertionError("Coins not before Shaft: " + picked);
		double[] mined = context.computeOnClient(mc -> center(mc, need(mc, label("Mined"), "Mined header")));
		context.getInput().setCursorPos(mined[0], mined[1]);
		context.getInput().holdMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
		context.waitTicks(2);
		context.getInput().setCursorPos(mined[0] + 10, mined[1] + 40 * scale);
		context.waitTicks(5);
		context.takeScreenshot("layout-title-hide-scale" + scale);
		context.getInput().releaseMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
		parkCursor(context);
		context.waitTicks(5);
		picked = context.computeOnClient(mc -> Surveyor.SETTINGS.get().journalLayout().shaftList());
		if (picked.contains("mined")) throw new AssertionError("Mined still shown: " + picked);
		// a click on a title still sorts
		click(context, label("Shaft"), "Shaft header in edit mode");
		context.waitTicks(5);
		if (scale == 2) context.takeScreenshot("layout-sorted-scale2");
		// 3rd click = played order again
		click(context, label("Shaft…"), "Shaft header");
		context.waitTicks(5);
		click(context, label("Shaft…"), "Shaft header");
		context.waitTicks(5);

		click(context, button("Done"), "Done");
		context.waitTicks(10);
		context.takeScreenshot("layout-done-scale" + scale);

		// back in by the footer link, it reads Done then
		click(context, label("Edit layout"), "Edit layout link");
		parkCursor(context);
		context.waitTicks(10);
		shown(context, label("Not shown"), "layout panel from the footer link");
		shown(context, label("Done"), "footer link while editing");
		context.takeScreenshot("layout-link-scale" + scale);
		click(context, button("Reset"), "Reset");
		context.waitTicks(10);
		if (!context.computeOnClient(mc -> Surveyor.SETTINGS.get().journalLayout()).equals(JournalLayout.DEFAULTS)) {
			throw new AssertionError("Reset left a layout");
		}
		context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
		context.waitTicks(10);
		shown(context, button("< Session"), "shaft details after esc");
	}

	// edit mode on the overview. ends on the default layout, panel closed
	// seeded fiesta + flask in nov 19 (build.gradle), session starts 19:03. first 19:03 on the list
	private static void flaskShot(ClientGameTestContext context, int scale) {
		if (!has(context, label("19:03"))) {
			skip("overview-flask (no 19:03 row)");
			return;
		}
		hover(context, sibling(label("19:03"), 1), "fiesta mark");
		shot(context, "overview-fiesta-scale" + scale);
		hover(context, sibling(label("19:03"), 2), "flask mark");
		shot(context, "overview-flask-scale" + scale);
		parkCursor(context);
	}

	private static void overviewShots(ClientGameTestContext context, int scale, String session) {
		// a pick gives way to the layout: one panel on the right
		// below the fold at scale 3 + 4
		reveal(context, label(session), "session " + session);
		rightClick(context, label(session));
		context.waitTicks(10);
		shown(context, button("Stats for these"), "picked panel after a right-click on a session");
		hover(context, label("Shafts"), "Shafts header");
		context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
		parkCursor(context);
		context.waitTicks(10);
		shown(context, label("Not shown"), "layout panel on the overview");
		if (has(context, button("Stats for these"))) throw new AssertionError("Picked panel next to the layout panel");
		// nothing picks while editing
		reveal(context, label(session), "session " + session);
		rightClick(context, label(session));
		context.waitTicks(10);
		shown(context, label("Not shown"), "layout panel after a right-click on a row");
		if (has(context, button("Stats for these"))) throw new AssertionError("A right-click picked in edit mode");
		context.takeScreenshot("layout-overview-scale" + scale);
		for (String add : List.of("Mined", "Coins / shaft")) {
			click(context, lastLabel(add), add + " row");
			context.waitTicks(5);
		}
		click(context, lastLabel("Lapis"), "Lapis row");
		context.waitTicks(5);
		List<String> picked = context.computeOnClient(mc -> Surveyor.SETTINGS.get().journalLayout().sessionList());
		if (!picked.equals(List.of("date", "start", "length", "shafts", "spawn", "rate", "powder", "mined", "perShaft", "right", "coins", "coinRate"))) {
			throw new AssertionError("Overview layout after 3 clicks: " + picked);
		}
		// a click on a session samples it, no session opens
		click(context, label(session), "session " + session + " in edit mode");
		context.waitTicks(5);
		shown(context, label("Not shown"), "still the overview after a row click");
		context.takeScreenshot("layout-overview-changed-scale" + scale);
		click(context, button("Done"), "Done");
		context.waitTicks(10);
		context.takeScreenshot("journal-layout-changed-scale" + scale);

		hover(context, label("Shafts"), "Shafts header");
		context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
		parkCursor(context);
		context.waitTicks(10);
		click(context, button("Reset"), "Reset");
		context.waitTicks(10);
		if (!context.computeOnClient(mc -> Surveyor.SETTINGS.get().journalLayout()).equals(JournalLayout.DEFAULTS)) {
			throw new AssertionError("Reset left a layout");
		}
		context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
		context.waitTicks(10);
		if (has(context, label("Not shown"))) throw new AssertionError("Esc left the layout panel open");
	}

	// the session cards numbers. starts + ends on a picked shaft, default layout
	private static void cardShots(ClientGameTestContext context, int scale) {
		click(context, button("< Session"), "back to the session card");
		context.waitTicks(5);
		hover(context, label("Avg spawn"), "Avg spawn on the card");
		context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
		parkCursor(context);
		context.waitTicks(10);
		shown(context, label("Session card"), "card part after a right-click on the card");
		context.takeScreenshot("layout-card-scale" + scale);

		for (String flip : List.of("Coins / shaft", "Fastest spawn", "Shafts / h")) {
			click(context, label(flip), flip + " row");
			context.waitTicks(5);
		}
		hover(context, label("Coins / h"), "Coins / h row");
		context.getInput().holdMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
		context.waitTicks(2);
		reveal(context, label("Length"), "Length row");
		double[] to = context.computeOnClient(mc -> {
			UIComponent target = need(mc, label("Length"), "Length row");
			int guiScale = mc.getWindow().getGuiScale();
			return new double[]{(target.x() + 20) * guiScale, (target.y() + 2) * guiScale};
		});
		context.getInput().setCursorPos(to[0], to[1]);
		context.waitTicks(5);
		context.getInput().releaseMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
		parkCursor(context);
		context.waitTicks(5);
		List<String> card = context.computeOnClient(mc -> Surveyor.SETTINGS.get().journalLayout().cardList());
		if (!card.equals(List.of("coinRate", "length", "shafts", "spawn", "corpses", "powder", "eff", "coins", "perShaft", "fastest"))) {
			throw new AssertionError("Card after 3 clicks and a drag: " + card);
		}
		context.takeScreenshot("layout-card-changed-scale" + scale);
		click(context, button("Done"), "Done");
		context.waitTicks(10);
		shown(context, label("Fastest spawn"), "new number on the card");
		context.takeScreenshot("session-card-changed-scale" + scale);
		if (scale == 2) {
			hover(context, label("Coins / shaft"), "Coins / shaft on the card");
			shot(context, "session-card-per-shaft-tip-scale2");
		}

		// a column title opens it on Columns
		hover(context, label("Shaft"), "Shaft header");
		context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
		parkCursor(context);
		context.waitTicks(10);
		context.takeScreenshot("layout-both-scale" + scale);
		click(context, button("Reset"), "Reset");
		context.waitTicks(10);
		if (!context.computeOnClient(mc -> Surveyor.SETTINGS.get().journalLayout()).equals(JournalLayout.DEFAULTS)) {
			throw new AssertionError("Reset left a layout");
		}
		context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
		context.waitTicks(10);
		shown(context, label("Avg spawn"), "session card after esc");
		// as it was before these shots
		click(context, label(lastShaftName(context)), "last shaft row");
		context.waitTicks(5);
	}

	// 0.32 rare corpse drops at avg: the seeds session w/ the biggest rare drop (4.0M dropped, expected-money-avg.txt)
	private static void rareDropShot(ClientGameTestContext context) {
		context.setScreen(JournalScreen::new);
		context.waitTicks(20);
		context.runOnClient(mc -> {
			List<SessionSummary> all = JournalStats.sessions(Surveyor.JOURNAL.entries(), Surveyor.JOURNAL.mining(0), Surveyor.JOURNAL.breaks());
			((JournalScreen) mc.gui.screen()).openSession(all.stream().filter(s -> s.id() == 1794776185033L).findFirst().orElseThrow());
		});
		context.waitTicks(10);
		hover(context, label("Coins / h"), "card Coins / h line");
		shot(context, "session-rare-drops-tip-scale2");
		parkCursor(context);
		context.setScreen(() -> null);
	}

	private static void sessionExtras(ClientGameTestContext context, String biggest) {
		context.setScreen(JournalScreen::new);
		context.waitTicks(20);
		click(context, label(biggest), "session " + biggest);
		context.waitTicks(10);
		SessionSummary session = biggestSession(context);
		// the row shows the name, not the id
		String other = session.entries().size() > 2 ? ShaftNames.defaults().shaftName(session.entries().get(2).shaftId()) : null;
		if (other != null && has(context, label(other))) {
			hover(context, label(other), "shaft row");
			shot(context, "session-row-hover-scale2");
		} else {
			skip("session-row-hover (no 3rd shaft id)");
		}
		hover(context, label("Corpses"), "Corpses header");
		shot(context, "session-header-tip-scale2");
		hover(context, label("Mined"), "Mined header");
		shot(context, "session-mined-header-tip-scale2");
		maybeHover(context, label("Shaft"), "session-shaft-header-tip-scale2");
		// card lines, table's Coins header comes first
		// seed sales.jsonl, sales off by default
		context.runOnClient(mc -> Surveyor.SETTINGS.change(s -> s.withMoney(s.money().withVanguardSales(true))));
		context.waitTicks(20);
		hover(context, lastLabel("Coins"), "card Coins line");
		shot(context, "session-coins-tip-scale2");
		context.getInput().holdShift();
		context.waitTicks(5);
		shot(context, "session-coins-shift-scale2");
		context.getInput().releaseShift();
		context.runOnClient(mc -> Surveyor.SETTINGS.change(s -> s.withMoney(s.money().withVanguardSales(false))));
		// item rules (0.31 s4): not counted greyed at the end, then none again
		context.runOnClient(mc -> Surveyor.SETTINGS.change(s -> s.withMoney(s.money().withItemRules(ItemRules.NONE
				.withCount(ItemRules.part(ShaftValue.Part.SCRAP), false).withCount(ItemRules.gem("Amethyst"), false)))));
		context.waitTicks(10);
		hover(context, label("Shafts / h"), "card Shafts / h line");
		hover(context, lastLabel("Coins"), "card Coins line");
		shot(context, "session-coins-not-counted-scale2");
		context.runOnClient(mc -> Surveyor.SETTINGS.change(s -> s.withMoney(s.money().withItemRules(ItemRules.NONE))));
		context.waitTicks(10);
		hover(context, label("Shafts / h"), "card Shafts / h line");
		shot(context, "session-rate-tip-scale2");
		maybeHover(context, label("Efficiency"), "session-card-efficiency-tip-scale2");
		// a shaft, then < Session, then the same shaft twice, then esc
		click(context, label(lastShaftName(context)), "last shaft row");
		context.waitTicks(5);
		hover(context, button("< Session"), "< Session button");
		shot(context, "session-to-card-hover-scale2");
		click(context, button("< Session"), "< Session button");
		context.waitTicks(5);
		shown(context, label("Shafts / h"), "card after < Session");
		click(context, label(lastShaftName(context)), "last shaft row");
		context.waitTicks(5);
		click(context, label(lastShaftName(context)), "last shaft row again");
		context.waitTicks(5);
		shown(context, label("Shafts / h"), "card after a 2nd click");
		click(context, label(lastShaftName(context)), "last shaft row");
		context.waitTicks(5);
		context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
		context.waitTicks(5);
		shown(context, label("Shafts / h"), "card after esc");
		// shaft details below need one picked
		click(context, label(lastShaftName(context)), "last shaft row");
		context.waitTicks(5);
		maybeHover(context, label("Coins …"), "session-detail-coins-tip-scale2");
		maybeHover(context, label("Mined gems"), "session-detail-part-tip-scale2");
		maybeHover(context, label("Efficiency"), "session-detail-efficiency-tip-scale2");
		maybeHover(context, first(ItemComponent.class), "session-loot-tip-scale2");
		maybeHover(context, label("Outside shafts"), "session-outside-tip-scale2");
		// 3rd click = played order again
		click(context, label("Spawn"), "Spawn header");
		context.waitTicks(10);
		context.takeScreenshot("session-sorted-scale2");
		click(context, label("Spawn…"), "Spawn header");
		context.waitTicks(5);
		click(context, label("Spawn…"), "Spawn header");
		context.waitTicks(10);
		scrollIn(context, label(other != null ? other : "Corpses"), -60);
		context.takeScreenshot("session-table-scrolled-scale2");
		// Entered is also a column header
		scrollIn(context, label("Spawned in"), -60);
		context.takeScreenshot("session-detail-scrolled-scale2");
		hover(context, button("‹ All sessions"), "back button");
		shot(context, "session-back-hover-scale2");
		parkCursor(context);

		// strip instead of the side list at 480 wide
		setScale(context, 4);
		context.setScreen(JournalScreen::new);
		context.waitTicks(20);
		click(context, label(biggest), "session " + biggest);
		context.waitTicks(10);
		if (has(context, label("S"))) {
			click(context, label("S"), "Sessions strip");
			context.waitTicks(10);
			context.takeScreenshot("session-strip-open-scale4");
		} else {
			skip("session-strip-open (no strip)");
		}
		setScale(context, 2);
	}

	private static void statsExtras(ClientGameTestContext context) {
		context.setScreen(JournalScreen::new);
		context.waitTicks(20);
		clickButton(context, "Stats");
		context.waitTicks(10);
		hover(context, label("Coins"), "Coins total");
		shot(context, "stats-coins-tip-scale2");
		context.getInput().holdShift();
		context.waitTicks(5);
		shot(context, "stats-coins-shift-scale2");
		context.getInput().releaseShift();
		hover(context, label("Time shafting"), "Time shafting");
		shot(context, "stats-time-tip-scale2");
		maybeHover(context, label("Coins / h"), "stats-per-hour-tip-scale2");
		maybeHover(context, label("Mined gems"), "stats-source-tip-scale2");
		maybeHover(context, label("Keys"), "stats-source-cost-tip-scale2");
		maybeHover(context, label("Campfires"), "stats-campfires-hover-scale2");
		maybeHover(context, label("Efficiency"), "stats-efficiency-tip-scale2");
		hover(context, label("Lapis"), "Lapis corpses");
		shot(context, "stats-corpse-tip-scale2");
		maybeHover(context, label("Corpses looted"), "stats-corpse-share-tip-scale2");
		maybeHover(context, label("Pristine"), "stats-pristine-tip-scale2");
		maybeHover(context, sibling(up(label("Time shafting"), 1), 1), "stats-time-split-tip-scale2");
		// right column: efficiency, coins per mined shaft, types seen
		maybeHover(context, nthLabel("Jade", 0), "stats-type-efficiency-tip-scale2");
		maybeHover(context, nthLabel("Jade", 1), "stats-type-coins-tip-scale2");
		maybeHover(context, nthLabel("Jade", 2), "stats-type-tip-scale2");
		// a type w/ more than 1 layout
		maybeHover(context, nthLabel("Peridot", 0), "stats-type-layouts-efficiency-tip-scale2");
		maybeHover(context, nthLabel("Peridot", 1), "stats-type-layouts-coins-tip-scale2");
		maybeHover(context, nthLabel("Peridot", 2), "stats-type-layouts-tip-scale2");
		hover(context, label("Gems / shaft"), "Gems PB");
		shot(context, "stats-pb-hover-scale2");

		// range chips: the word's tip, a chip's tip, then one pick and back
		hover(context, label("Range"), "range word");
		shot(context, "stats-range-tip-scale2");
		hover(context, label("Since patch 0.27.3"), "since patch chip");
		shot(context, "stats-range-chip-tip-scale2");
		click(context, label("Last 7 days"), "Last 7 days chip");
		context.waitTicks(10);
		context.takeScreenshot("stats-range-next-scale2");
		click(context, label("All-time"), "All-time chip");
		context.waitTicks(10);

		hover(context, tallestBar(), "chart bar");
		shot(context, "stats-chart-bar-scale2");
		hover(context, label("Avg spawn per session"), "chart title");
		shot(context, "stats-chart-legend-scale2");
		hover(context, child(child(up(label("Avg spawn per session"), 1), 1), 1), "line chip");
		shot(context, "stats-chart-cycler-tip-scale2");
		// spawn chart as a line, then back to bars
		click(context, child(child(up(label("Avg spawn per session"), 1), 1), 1), "line chip");
		context.waitTicks(10);
		context.takeScreenshot("stats-chart-line-scale2");
		hover(context, tallestBar(), "line chart point");
		shot(context, "stats-chart-line-hover-scale2");
		click(context, child(child(up(label("Avg spawn per session"), 1), 1), 0), "bars chip");
		context.waitTicks(10);

		// pb opens its shaft
		click(context, label("Gems / shaft"), "Gems PB");
		context.waitTicks(10);
		context.takeScreenshot("stats-pb-open-scale2");
		clickButton(context, "‹ Stats");
		context.waitTicks(10);

		click(context, button("Edit"), "Edit");
		context.waitTicks(10);
		hover(context, label("Gems / shaft"), "pb edit row");
		shot(context, "stats-pb-edit-hover-scale2");
		hover(context, label("×"), "pb remove");
		shot(context, "stats-pb-remove-tip-scale2");
		// asks twice, the next click lets go of it
		if (has(context, button("Reset"))) {
			click(context, button("Reset"), "pb reset");
			context.waitTicks(10);
			maybeHover(context, button("Really reset?"), "stats-pb-reset-armed-scale2");
		} else {
			skip("stats-pb-reset-armed (default pb list)");
		}
		click(context, label("Gems / shaft"), "pb edit row");
		context.waitTicks(10);
		context.takeScreenshot("stats-pb-builder-edit-scale2");
		click(context, button("Gems / shaft ▾"), "value dropdown");
		context.waitTicks(10);
		context.takeScreenshot("stats-pb-dropdown-value-scale2");
		context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
		context.waitTicks(5);
		click(context, button("Any ▾"), "shaft dropdown");
		context.waitTicks(10);
		context.takeScreenshot("stats-pb-dropdown-shaft-scale2");
		context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
		context.waitTicks(5);
		click(context, first(TextBoxComponent.class), "pb name field");
		context.getInput().typeChars("My best gems");
		context.waitTicks(10);
		context.takeScreenshot("stats-pb-builder-named-scale2");
		clickButton(context, "Cancel");
		context.waitTicks(5);
		click(context, button("Done"), "Done");
		context.waitTicks(10);
	}

	// alert in game + its settings help
	// drag over the 3 newest sessions
	private static void pickedShots(ClientGameTestContext context) {
		List<String> newest = context.computeOnClient(mc -> JournalStats.sessions(Surveyor.JOURNAL.entries(), Surveyor.JOURNAL.mining(0),
				Surveyor.JOURNAL.breaks()).stream().sorted(Comparator.comparingLong(SessionSummary::start).reversed()).limit(3)
				.map(s -> clock(s.start())).toList());
		for (int scale : SCALES) {
			setScale(context, scale);
			Surveyor.MONEY.refresh();
			context.setScreen(JournalScreen::new);
			context.waitTicks(20);
			drag(context, label(newest.getFirst()), label(newest.getLast()));
			context.waitTicks(10);
			context.takeScreenshot("picked-scale" + scale);
			if (scale == 2) {
				// a plain right-click clears, a 2nd picks one
				rightClick(context, label(newest.get(1)));
				context.waitTicks(10);
				context.takeScreenshot("picked-cleared-scale2");
				rightClick(context, label(newest.get(1)));
				context.waitTicks(10);
				context.takeScreenshot("picked-one-scale2");
				clickButton(context, "Stats for these");
				context.waitTicks(10);
				context.takeScreenshot("picked-stats-scale2");
				// archive, undo bar, show archived, restore (slice 6)
				clickButton(context, "Overview");
				context.waitTicks(10);
				drag(context, label(newest.getFirst()), label(newest.getLast()));
				context.waitTicks(10);
				clickButton(context, "Archive 3");
				context.waitTicks(10);
				context.takeScreenshot("archived-undo-scale2");
				click(context, label("Show archived (3)"), "show archived");
				context.waitTicks(10);
				context.takeScreenshot("archived-shown-scale2");
				drag(context, label(newest.getFirst()), label(newest.getLast()));
				context.waitTicks(10);
				context.takeScreenshot("archived-picked-scale2");
				clickButton(context, "Restore 3");
				context.waitTicks(10);
				context.takeScreenshot("restored-scale2");
				// held under the table: it scrolls and picks on (alpha.8)
				double[] a = context.computeOnClient(mc -> center(mc, need(mc, label(newest.getFirst()), "scroll start")));
				double bottom = context.computeOnClient(mc -> (double) mc.getWindow().getHeight() - 4);
				context.getInput().setCursorPos(a[0], a[1]);
				context.getInput().holdMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
				context.waitTicks(2);
				context.getInput().setCursorPos(a[0], bottom);
				context.waitTicks(25);
				context.takeScreenshot("picked-scrolling-scale2");
				context.getInput().releaseMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
				parkCursor(context);
				context.waitTicks(10);
				context.takeScreenshot("picked-scrolled-scale2");
				context.getInput().holdControl();
				context.getInput().pressKey(GLFW.GLFW_KEY_A);
				context.getInput().releaseControl();
				context.waitTicks(10);
				context.takeScreenshot("picked-all-scale2");
				// panel scrolls to the last bars (alpha.9)
				double[] side = context.computeOnClient(mc -> new double[]{mc.getWindow().getWidth() - 100.0, mc.getWindow().getHeight() / 2.0});
				context.getInput().setCursorPos(side[0], side[1]);
				context.getInput().scroll(-20);
				context.waitTicks(10);
				context.takeScreenshot("picked-all-scrolled-scale2");
				parkCursor(context);
				context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
				context.waitTicks(5);
			}
		}
		shaftShots(context);
		context.setScreen(() -> null);
	}

	// 6 shafts of the longest session (slice 7). by spawn time, a column every scale keeps
	// times no other label shows, so the finder hits the shaft
	private static void shaftShots(ClientGameTestContext context) {
		List<String> picks = context.computeOnClient(mc -> {
			List<SessionSummary> all = JournalStats.sessions(Surveyor.JOURNAL.entries(), Surveyor.JOURNAL.mining(0), Surveyor.JOURNAL.breaks());
			SessionSummary big = all.stream().max(Comparator.comparingInt(SessionSummary::shafts)).orElseThrow();
			List<String> taken = new ArrayList<>(all.stream().map(s -> clock(s.start())).toList());
			big.entries().forEach(e -> taken.add(Format.duration(e.durationMillis())));
			if (big.averageSearchMillis() != null) taken.add(Format.duration(big.averageSearchMillis()));
			List<String> spawns = big.entries().stream().map(e -> e.searchMillis() == null ? "-" : Format.duration(e.searchMillis())).toList();
			// from the end, the table opens scrolled to the last shaft
			List<String> picks2 = null;
			for (int a = spawns.size() - 6; a >= 0 && picks2 == null; a--) {
				String from = spawns.get(a);
				String to = spawns.get(a + 5);
				if (!from.equals("-") && !to.equals("-") && Collections.frequency(spawns, from) == 1 && Collections.frequency(spawns, to) == 1
						&& !taken.contains(from) && !taken.contains(to)) {
					picks2 = List.of(from, to);
				}
			}
			// scale 4 drops spawn: names seen once, any span
			List<String> names = big.entries().stream().map(e -> e.shaftId() == null ? "?" : ChatFormatting.stripFormatting(ShaftNames.defaults().coloredName(e.shaftId()))).toList();
			List<String> picks4 = null;
			for (int b = names.size() - 1; b > 0 && picks4 == null; b--) {
				for (int a = Math.max(0, b - 5); a < b && picks4 == null; a++) {
					if (Collections.frequency(names, names.get(a)) == 1 && Collections.frequency(names, names.get(b)) == 1) picks4 = List.of(names.get(a), names.get(b));
				}
			}
			if (picks2 == null || picks4 == null) throw new AssertionError("no clean shaft pick");
			return List.of(clock(big.start()), picks2.get(0), picks2.get(1), picks4.get(0), picks4.get(1));
		});
		for (int scale : SCALES) {
			setScale(context, scale);
			context.setScreen(JournalScreen::new);
			context.waitTicks(20);
			context.runOnClient(mc -> {
				List<SessionSummary> all = JournalStats.sessions(Surveyor.JOURNAL.entries(), Surveyor.JOURNAL.mining(0), Surveyor.JOURNAL.breaks());
				((JournalScreen) mc.gui.screen()).openSession(all.stream().max(Comparator.comparingInt(SessionSummary::shafts)).orElseThrow());
			});
			context.waitTicks(10);
			int at = has(context, label(picks.get(1))) && has(context, label(picks.get(2))) ? 1 : 3;
			drag(context, label(picks.get(at)), label(picks.get(at + 1)));
			context.waitTicks(10);
			context.takeScreenshot("shafts-picked-scale" + scale);
			if (scale == 2) {
				clickButton(context, "Exclude 6 from money");
				context.waitTicks(10);
				context.takeScreenshot("shafts-excluded-scale2");
				clickButton(context, "Count 6");
				context.waitTicks(10);
				context.takeScreenshot("shafts-counted-scale2");
			}
		}
	}

	private static void drag(ClientGameTestContext context, Finder from, Finder to) {
		double[] a = context.computeOnClient(mc -> center(mc, need(mc, from, "drag start")));
		double[] b = context.computeOnClient(mc -> center(mc, need(mc, to, "drag end")));
		context.getInput().setCursorPos(a[0], a[1]);
		context.getInput().holdMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
		context.waitTicks(2);
		context.getInput().setCursorPos((a[0] + b[0]) / 2, (a[1] + b[1]) / 2);
		context.waitTicks(2);
		context.getInput().setCursorPos(b[0], b[1]);
		context.waitTicks(2);
		context.getInput().releaseMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
		parkCursor(context);
	}

	private static void rightClick(ClientGameTestContext context, Finder at) {
		double[] a = context.computeOnClient(mc -> center(mc, need(mc, at, "right-click")));
		context.getInput().setCursorPos(a[0], a[1]);
		context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
		parkCursor(context);
	}

	// seed prices have fine jade
	private static void calcShots(ClientGameTestContext context) {
		for (int scale : SCALES) {
			setScale(context, scale);
			Surveyor.MONEY.refresh();
			context.setScreen(QuickCalcScreen::new);
			context.waitTicks(10);
			context.takeScreenshot("calc-empty-scale" + scale);
			context.getInput().typeChars("\"Fine Jade Gemstone\" * 64");
			context.waitTicks(5);
			context.getInput().pressKey(GLFW.GLFW_KEY_ENTER);
			context.waitTicks(5);
			context.takeScreenshot("calc-price-scale" + scale);
			context.setScreen(QuickCalcScreen::new);
			context.waitTicks(10);
			context.getInput().typeChars("shaft_type * 2");
			context.waitTicks(5);
			context.takeScreenshot("calc-text-scale" + scale);
			context.setScreen(QuickCalcScreen::new);
			context.waitTicks(10);
			context.getInput().typeChars("\"jade\" + 1");
			context.waitTicks(5);
			context.takeScreenshot("calc-two-items-scale" + scale);
			context.setScreen(QuickCalcScreen::new);
			context.waitTicks(10);
			for (String key : List.of("1", "2", "×", "3", "=", "+", "4")) click(context, button(key), key);
			context.waitTicks(5);
			context.takeScreenshot("calc-pad-scale" + scale);
		}
		context.setScreen(() -> null);
	}

	// goal (progression slice 4): set from the panel, saved already typed, strip + mark + panel
	private static void goalShots(ClientGameTestContext context, int scale) {
		String top = context.computeOnClient(mc -> Surveyor.PROGRESSION_ROWS.result().list().stream()
				.filter(r -> r.priced() && r.valued().gain() > 0).map(r -> r.name()).findFirst().orElse(null));
		if (top == null) {
			skip("progression-goal-scale" + scale);
			return;
		}
		String start = (top.length() > 10 ? top.substring(0, 10) : top) + "…";
		click(context, label(start), "goal row");
		context.waitTicks(5);
		clickButton(context, "Set as goal");
		context.waitTicks(10);
		if (!has(context, label("Saved already"))) click(context, label(start), "goal row again");
		context.waitTicks(5);
		reveal(context, label("Saved already"), "saved already");
		click(context, sibling(label("Saved already"), 1), "saved already box");
		context.getInput().typeChars("50k");
		context.getInput().pressKey(GLFW.GLFW_KEY_ENTER);
		context.waitTicks(20);
		parkCursor(context);
		context.takeScreenshot("progression-goal-scale" + scale);
		if (scale == 4) {
			context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
			context.waitTicks(5);
			parkCursor(context);
			context.takeScreenshot("progression-goal-strip-scale4");
		}
		// HUD w/ the three values, the editor shows example numbers
		if (scale == 2) {
			String before = context.computeOnClient(mc -> Surveyor.HUD.layout().toJson());
			context.runOnClient(mc -> {
				HudLayout layout = HudLayout.fromJson(before);
				HudLayout.Box box = new HudLayout.Box();
				box.id = "goal-shot";
				box.title = "Goal";
				box.showElsewhere = true;
				box.anchorX = HudLayout.Anchor.MIDDLE;
				box.anchorY = HudLayout.Anchor.MIDDLE;
				for (HudLayout.ShowAs as : HudLayout.ShowAs.values()) {
					HudLayout.Line line = new HudLayout.Line(HudValue.GOAL);
					line.showAs(as);
					box.lines.add(line);
				}
				box.lines.add(new HudLayout.Line(HudValue.GOAL_LEFT));
				box.lines.add(new HudLayout.Line(HudValue.GOAL_TIME));
				layout.boxes.add(box);
				Surveyor.HUD.setLayout(layout);
			});
			context.setScreen(() -> new EditHudScreen(null, Surveyor.HUD));
			context.waitTicks(10);
			context.takeScreenshot("hud-goal-lines-scale2");
			context.setScreen(() -> null);
			context.runOnClient(mc -> Surveyor.HUD.setLayout(HudLayout.fromJson(before)));
			context.waitTicks(5);
		}
		context.setScreen(() -> null);
		String name = top;
		context.runOnClient(mc -> Surveyor.GOAL_ALERT.show(name, System.currentTimeMillis()));
		context.waitTicks(10);
		context.takeScreenshot("goal-reached-scale" + scale);
		context.runOnClient(mc -> Surveyor.PROGRESSION.clearGoal());
		openJournal(context);
		clickButton(context, "Progression");
		context.waitTicks(10);
	}

	private static void pityShots(ClientGameTestContext context) {
		for (int scale : SCALES) {
			setScale(context, scale);
			context.setScreen(() -> null);
			context.runOnClient(mc -> Surveyor.PITY_STALL.show(System.currentTimeMillis()));
			context.waitTicks(10);
			context.takeScreenshot("pity-alert-scale" + scale);
			context.runOnClient(mc -> Surveyor.RAN_OUT.show(List.of(Consumable.PRISTINE_POTATO)));
			context.waitTicks(10);
			context.takeScreenshot("effect-alert-scale" + scale);
			context.runOnClient(mc -> Surveyor.RAN_OUT.show(List.of(Consumable.PRISTINE_POTATO, Consumable.FILET_O_FORTUNE)));
			context.waitTicks(10);
			context.takeScreenshot("effect-alert-two-scale" + scale);
			context.runOnClient(mc -> Surveyor.DEPLOYABLES.show(new DeployableAlert.Alert(DeployableAlert.Type.RAN_OUT, "Will-o'-wisp")));
			context.waitTicks(10);
			context.takeScreenshot("deployable-ran-out-scale" + scale);
			context.runOnClient(mc -> Surveyor.DEPLOYABLES.show(new DeployableAlert.Alert(DeployableAlert.Type.NONE, "Will-o'-wisp")));
			context.waitTicks(10);
			context.takeScreenshot("deployable-none-scale" + scale);
		}
		setScale(context, 2);
		context.setScreen(() -> null);
		context.runOnClient(mc -> Surveyor.ABILITY.showHold());
		context.waitTicks(10);
		context.takeScreenshot("hold-title-scale2");
		context.runOnClient(mc -> Surveyor.ABILITY.showReady());
		context.waitTicks(10);
		context.takeScreenshot("ready-title-scale2");
		context.setScreen(() -> new SettingsScreen(null));
		context.waitTicks(10);
		clickLabel(context, "Mining");
		context.waitTicks(10);
		hoverLabel(context, "Ability ready alert");
		shot(context, "settings-ready-title-scale2");
		hoverLabel(context, "Hold your boost");
		shot(context, "settings-hold-scale2");
		hoverLabel(context, "Pity stuck alert");
		shot(context, "settings-pity-scale2");
		// own title text (alpha.12): type, the pane stays, the preview + the alert follow
		// the i's (alpha.14): details + colour codes only on a click
		// no park in between, the cursor would hover another row
		hover(context, sibling(nthLabel("Pity stuck alert", 1), 1), "pity info icon");
		context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
		context.waitTicks(5);
		hover(context, sibling(label("Title text"), 1), "codes info icon");
		context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
		context.waitTicks(5);
		shot(context, "settings-info-open-scale2");
		click(context, sibling(label("Title"), 1), "pity title box");
		context.getInput().pressKey(GLFW.GLFW_KEY_END);
		backspace(context, 25);
		context.getInput().typeChars("&dPity stuck, &lswap lobby");
		context.waitTicks(15);
		shot(context, "settings-title-typed-scale2");
		hoverLabel(context, "Deployable alert");
		shot(context, "settings-title-kept-scale2");
		context.setScreen(() -> null);
		context.runOnClient(mc -> Surveyor.PITY_STALL.show(System.currentTimeMillis()));
		context.waitTicks(10);
		context.takeScreenshot("pity-alert-own-text-scale2");
		context.setScreen(() -> new SettingsScreen(null));
		context.waitTicks(10);
		clickLabel(context, "Mining");
		context.waitTicks(10);
		hoverLabel(context, "Pity stuck alert");
		context.waitTicks(5);
		hover(context, label("Reset text"), "reset text");
		context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
		context.waitTicks(10);
		shot(context, "settings-title-reset-scale2");
		hoverLabel(context, "Effect ran out alert");
		shot(context, "settings-effect-alert-scale2");
		hoverLabel(context, "Deployable alert");
		shot(context, "settings-deployable-alert-scale2");
		context.runOnClient(mc -> ((SettingsScreen) mc.gui.screen()).openSounds("Effect ran out alert"));
		context.waitTicks(10);
		hoverLabel(context, "Effect ran out alert");
		shot(context, "settings-sounds-scale2");
		// popup (alpha.13): a pick keeps it open, a click outside only closes it
		clickLabel(context, "Chime");
		context.waitTicks(5);
		shot(context, "settings-sounds-picked-scale2");
		clickLabel(context, "Coins");
		context.waitTicks(5);
		shot(context, "settings-sounds-closed-scale2");
		setScale(context, 3);
		context.waitTicks(10);
		context.runOnClient(mc -> ((SettingsScreen) mc.gui.screen()).openSounds("Deployable alert"));
		context.waitTicks(10);
		shot(context, "settings-sounds-scale3");
		context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
		context.waitTicks(5);
		setScale(context, 2);
		context.waitTicks(10);
		// consumables preset box, editor shows the example deployable line
		String before = context.computeOnClient(mc -> Surveyor.HUD.layout().toJson());
		context.runOnClient(mc -> {
			HudLayout layout = HudLayout.fromJson(before);
			layout.boxes.add(HudLayout.presets().stream().filter(p -> p.name().equals("Consumables")).findFirst().orElseThrow().box().get());
			Surveyor.HUD.setLayout(layout);
		});
		context.setScreen(() -> new EditHudScreen(null, Surveyor.HUD));
		context.waitTicks(10);
		context.takeScreenshot("hud-deployable-line-scale2");
		context.setScreen(() -> null);
		context.runOnClient(mc -> Surveyor.HUD.setLayout(HudLayout.fromJson(before)));
	}

	// changed look: resets show, box folded away
	private static PortalSettings changedPortal(PortalSettings s) {
		return s.edit(e -> {
			e.lineWidth = 3;
			e.lineStyle = PortalSettings.LineStyle.DASHED;
			e.lineColor = 0xE0FFAA00;
			e.box = false;
			e.beam = true;
			e.labelText = "&e{owner} &7{age} &f{despawn}";
			e.whose = PortalSettings.Whose.ANY;
		});
	}

	private static void openPortal(ClientGameTestContext context, String name) {
		context.setScreen(() -> new PortalScreen(null));
		context.waitTicks(10);
		parkCursor(context);
		shot(context, name);
	}

	// the colour bar right of a key
	private static Finder swatchOf(String key) {
		return r -> {
			UIComponent name = findLabel(r, key);
			return name == null ? null : ((ParentUIComponent) name.parent()).children().get(1);
		};
	}

	// before the world, title screen = the flat preview
	private static void portalFlatShots(ClientGameTestContext context) {
		for (int scale : SCALES) {
			setScale(context, scale);
			context.runOnClient(mc -> Surveyor.SETTINGS.change(s -> s.withPortal(PortalSettings.DEFAULTS)));
			openPortal(context, "portal-flat-default-scale" + scale);
			context.runOnClient(mc -> Surveyor.SETTINGS.change(s -> s.withPortal(changedPortal(s.portal()))));
			openPortal(context, "portal-flat-changed-scale" + scale);
		}
		setScale(context, 2);
		context.setScreen(() -> new PortalScreen(null));
		context.waitTicks(10);
		click(context, swatchOf("Colour"), "line colour");
		context.waitTicks(5);
		hover(context, r -> {
			UIComponent name = findLabel(r, "Width");
			return name == null ? null : ((ParentUIComponent) name.parent()).children().get(2);
		}, "width reset");
		shot(context, "portal-flat-picker-scale2");
		// tags list on the text box
		context.setScreen(() -> new PortalScreen(null));
		context.waitTicks(10);
		hover(context, first(TextBoxComponent.class), "label text");
		shot(context, "portal-flat-tags-scale2");
		context.runOnClient(mc -> Surveyor.SETTINGS.change(s -> s.withPortal(PortalSettings.DEFAULTS)));
		context.setScreen(() -> null);
	}

	// panel over the world. gizmos dont show in game test shots (vanilla chunk borders neither)
	private static void portalShots(ClientGameTestContext context, TestSingleplayerContext world) {
		setScale(context, 2);
		context.setScreen(() -> new SettingsScreen(null));
		context.waitTicks(10);
		clickLabel(context, "Mining");
		context.waitTicks(10);
		hover(context, label("Portal waypoint"), "Portal waypoint row");
		shot(context, "settings-portal-help-scale2");
		parkCursor(context);
		world.getServer().runCommand("time set noon");
		world.getServer().runCommand("execute as @a at @s run tp @s ~ ~ ~ 0 10");
		context.waitTicks(10);
		for (int scale : SCALES) {
			setScale(context, scale);
			context.runOnClient(mc -> Surveyor.SETTINGS.change(s -> s.withPortal(PortalSettings.DEFAULTS)));
			openPortal(context, "portal-world-default-scale" + scale);
			context.runOnClient(mc -> Surveyor.SETTINGS.change(s -> s.withPortal(changedPortal(s.portal()))));
			openPortal(context, "portal-world-changed-scale" + scale);
		}
		context.runOnClient(mc -> Surveyor.SETTINGS.change(s -> s.withPortal(PortalSettings.DEFAULTS)));
		context.setScreen(() -> null);
		setScale(context, 2);
	}

	// default, then own w/ a line hidden for the shown shaft (no event in a saved one)
	private static void entryTitleShots(ClientGameTestContext context) {
		EntryTemplate own = new EntryTemplate("&e&l{shaft_name}",
				List.of("&9{corpses:lapis} Lapis &6{corpses:umber} Umber &7{corpses:tungsten} Tungsten &b{corpses:vanguard} Vanguard",
						"&eEvent: &f{event}", "&7Mayhem: &f{mayhem}", "&7Dry: &f{dry}"),
				"{corpses:vanguard} >= 1 &a");
		for (int scale : new int[] {2, 4}) {
			setScale(context, scale);
			context.runOnClient(mc -> Surveyor.SETTINGS.change(s -> s.withEntryTitle(s.entryTitle().withTemplate(EntryTemplate.DEFAULT))));
			context.setScreen(() -> new EntryTitleScreen(null));
			context.waitTicks(10);
			parkCursor(context);
			shot(context, "entry-title-default-scale" + scale);
			context.runOnClient(mc -> Surveyor.SETTINGS.change(s -> s.withEntryTitle(s.entryTitle().withTemplate(own))));
			context.setScreen(() -> new EntryTitleScreen(null));
			context.waitTicks(10);
			parkCursor(context);
			shot(context, "entry-title-own-scale" + scale);
		}
		context.runOnClient(mc -> Surveyor.SETTINGS.change(s -> s.withEntryTitle(EntryTitleSettings.DEFAULTS)));
		context.setScreen(() -> null);
		setScale(context, 2);
	}

	private static void settingsExtras(ClientGameTestContext context) {
		context.setScreen(() -> new SettingsScreen(null));
		context.waitTicks(10);
		clickLabel(context, "In a shaft");
		context.waitTicks(10);
		hover(context, label("Mine or skip"), "Mine or skip row");
		shot(context, "settings-help-verdict-scale2");
		parkCursor(context);
		clickLabel(context, "Coins");
		context.waitTicks(10);
		scrollIn(context, label("Ironman"), -60);
		context.takeScreenshot("settings-money-bottom-scale2");
		hover(context, label("Keys, campfires and consumables"), "costs row");
		shot(context, "settings-help-keys-scale2");
		hover(context, label("Sell price"), "Sell price row");
		shot(context, "settings-help-choice-scale2");
		openDrop(context, "Sell price");
		hover(context, inList("Sell offer"), "Sell offer option");
		shot(context, "settings-dropdown-scale2");
		// outside click only closes
		click(context, label("Ironman"), "outside the list");
		context.waitTicks(5);
		// 0.32 plate tier
		reveal(context, label("Metal tier"), "Metal tier row");
		openDrop(context, "Metal tier");
		hover(context, inList("Plate"), "Plate option");
		shot(context, "settings-metal-tier-scale2");
		click(context, inList("Plate"), "Plate option");
		context.waitTicks(10);
		hover(context, label("Metal tier"), "Metal tier row");
		shot(context, "settings-metal-plate-scale2");
		parkCursor(context);
		// 0.32 rare corpse drops
		reveal(context, label("Rare corpse drops in Coins / h"), "Rare drops row");
		openDrop(context, "Rare corpse drops in Coins / h");
		hover(context, inList("As dropped"), "As dropped option");
		shot(context, "settings-rare-drops-scale2");
		click(context, label("Ironman"), "outside the list");
		context.waitTicks(5);
		// 0.32 vanguard sales row
		reveal(context, label("Vanguard sales"), "Vanguard sales row");
		hover(context, label("Vanguard sales"), "Vanguard sales row");
		shot(context, "settings-vanguard-sales-scale2");
		parkCursor(context);
		reveal(context, label("Ironman"), "Ironman row");
		hover(context, first(Switch.class), "Ironman switch");
		shot(context, "settings-toggle-tip-scale2");
		// on: selling, gems and metal dim
		click(context, first(Switch.class), "Ironman switch");
		context.waitTicks(10);
		context.takeScreenshot("settings-ironman-on-scale2");
		hover(context, sibling(label("Ironman"), 1), "reset icon");
		shot(context, "settings-reset-tip-scale2");
		parkCursor(context);
		context.waitTicks(5);
		hover(context, button("Reset all"), "Reset all");
		shot(context, "settings-reset-all-tip-scale2");
		click(context, button("Reset all"), "Reset all");
		context.waitTicks(5);
		// asks twice in place now
		hover(context, button("Really reset all?"), "armed reset all");
		shot(context, "settings-reset-confirm-scale2");
		click(context, button("Really reset all?"), "Really reset all");
		context.waitTicks(10);
		context.takeScreenshot("settings-reset-done-scale2");
		hover(context, label("Bug reports"), "Bug reports entry");
		shot(context, "settings-side-hover-scale2");
		parkCursor(context);

		clickLabel(context, "In a shaft");
		context.waitTicks(10);
		for (String[] row : new String[][]{{"Entry title", "title"}, {"Fossil waypoints", "waypoint"}, {"Toast style", "toast"}}) {
			hover(context, label(row[0]), row[0]);
			shot(context, "settings-preview-" + row[1] + "-scale2");
		}
		// changed: reset icons, toast + chat preview
		pick(context, "Shaft summary", "Both");
		pick(context, "Toast style", "Frame");
		context.waitTicks(5);
		hover(context, label("Shaft summary"), "Shaft summary");
		shot(context, "settings-changed-both-scale2");
		hover(context, label("Toast style"), "Toast style");
		shot(context, "settings-changed-frame-scale2");
		// chat only folds the toast settings away
		pick(context, "Shaft summary", "Chat");
		context.waitTicks(10);
		hover(context, label("Shaft summary"), "Shaft summary");
		shot(context, "settings-folded-toast-scale2");
		click(context, first(Switch.class), "Entry title switch");
		context.waitTicks(10);
		hover(context, label("Entry title"), "Entry title");
		shot(context, "settings-folded-title-scale2");
		parkCursor(context);

		Finder swatch = child(child(up(label("Fossil waypoints"), 3), 2), 0);
		hover(context, swatch, "waypoint swatch");
		shot(context, "settings-swatch-tip-scale2");
		click(context, swatch, "waypoint swatch");
		context.waitTicks(10);
		context.takeScreenshot("settings-color-picker-scale2");
		click(context, swatch, "waypoint swatch");
		context.waitTicks(5);

		// search finds folded ones too
		click(context, first(TextBoxComponent.class), "search");
		context.getInput().typeChars("toast");
		context.waitTicks(10);
		context.takeScreenshot("settings-search-folded-scale2");
		backspace(context, 5);
		context.getInput().typeChars("price");
		context.waitTicks(10);
		context.takeScreenshot("settings-search-scale2");
		backspace(context, 5);
		context.getInput().typeChars("zzz");
		context.waitTicks(10);
		context.takeScreenshot("settings-search-none-scale2");
		backspace(context, 3);
		context.waitTicks(5);
		parkCursor(context);
		context.waitTicks(5);
		click(context, button("Reset all"), "Reset all");
		context.waitTicks(5);
		click(context, button("Really reset all?"), "Really reset all");
		context.waitTicks(10);

		clickLabel(context, "Bug reports");
		context.waitTicks(10);
		pick(context, "Auto-log", "Mining areas");
		context.waitTicks(10);
		context.takeScreenshot("settings-dev-auto-scale2");
		pick(context, "Auto-log", "Off");
		context.waitTicks(10);

		click(context, button("Edit HUD"), "Edit HUD");
		context.waitTicks(10);
		context.takeScreenshot("settings-hud-editor-scale2");
		click(context, button("Done"), "Edit HUD done");
		context.waitTicks(10);
		context.takeScreenshot("settings-hud-back-scale2");
	}

	// 0.32 shaft entry cooldown: settings rows, the hud line, titles, a fake Glacite Mineshaft menu w/ the cover + click block
	private static void cooldownShots(ClientGameTestContext context) {
		context.setScreen(() -> new SettingsScreen(null));
		context.waitTicks(10);
		clickLabel(context, "Mining");
		context.waitTicks(10);
		reveal(context, label("Block early entry"), "Block early entry row");
		hoverLabel(context, "Shaft cooldown");
		shot(context, "settings-cooldown-scale2");
		hoverLabel(context, "Block early entry");
		shot(context, "settings-block-entry-scale2");
		parkCursor(context);

		context.setScreen(() -> new EditHudScreen(null, Surveyor.HUD));
		context.waitTicks(10);
		clickButton(context, "+ New box");
		context.waitTicks(10);
		parkCursor(context);
		context.getInput().typeChars("cooldown");
		context.waitTicks(5);
		context.takeScreenshot("hud-cooldown-search-scale2");
		click(context, label("Shaft cooldown"), "Shaft cooldown");
		context.waitTicks(10);
		context.takeScreenshot("hud-cooldown-added-scale2");
		context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
		context.waitTicks(10);
		context.takeScreenshot("hud-cooldown-box-scale2");
		hover(context, sibling(button("+ New box"), -2), "undo");
		context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
		context.waitTicks(5);

		context.setScreen(() -> null);
		context.runOnClient(mc -> Surveyor.ENTRY_COOLDOWN.showWait(12_000, System.currentTimeMillis()));
		context.waitTicks(10);
		context.takeScreenshot("cooldown-wait-title-scale2");
		context.runOnClient(mc -> Surveyor.ENTRY_COOLDOWN.showOver(System.currentTimeMillis()));
		context.waitTicks(10);
		context.takeScreenshot("cooldown-over-title-scale2");

		// 18 s in, 12s left
		context.runOnClient(mc -> Surveyor.ENTRY_COOLDOWN.onEntered(System.currentTimeMillis() - 18_000));
		openEntryMenu(context);
		context.takeScreenshot("cooldown-menu-scale2");
		context.runOnClient(mc -> Surveyor.SETTINGS.change(s -> s.withMining(s.mining().withBlockEarlyEntry(true))));
		context.waitTicks(5);
		context.takeScreenshot("cooldown-menu-blocked-scale2");
		// just ended: Go
		context.runOnClient(mc -> Surveyor.ENTRY_COOLDOWN.onEntered(System.currentTimeMillis() - 30_000));
		context.waitTicks(4);
		context.takeScreenshot("cooldown-menu-go-scale2");
		context.runOnClient(mc -> Surveyor.ENTRY_COOLDOWN.onEntered(System.currentTimeMillis() - 18_000));
		// blocked: the click never reaches the menu, nothing picked up
		clickEntrySlot(context, 13);
		if (!carried(context).isEmpty()) throw new AssertionError("Enter click not blocked, carried " + carried(context));
		// Close is never blocked
		clickEntrySlot(context, 31);
		if (!carried(context).is(Items.BARRIER)) throw new AssertionError("Close click blocked, carried " + carried(context));
		clickEntrySlot(context, 31);
		openEntryMenu(context);
		// setting off: goes through
		context.runOnClient(mc -> Surveyor.SETTINGS.change(s -> s.withMining(s.mining().withBlockEarlyEntry(false))));
		clickEntrySlot(context, 13);
		if (!carried(context).is(Items.IRON_PICKAXE)) throw new AssertionError("Enter click blocked w/ the setting off, carried " + carried(context));
		context.runOnClient(mc -> Surveyor.ENTRY_COOLDOWN.onEntered(Long.MIN_VALUE / 2));
		context.setScreen(() -> null);
		context.runOnClient(mc -> mc.player.containerMenu = mc.player.inventoryMenu);
	}

	// 0.32 mining xp: alerts row, a box w/ the four values, the level up title, stats line (seed xp.jsonl)
	private static void xpShots(ClientGameTestContext context) {
		// nicks total on 12-10, level 86
		context.runOnClient(mc -> Surveyor.SETTINGS.change(s -> s.withSkills(s.skills().withMiningTotal(622_721_426L))));
		context.setScreen(() -> new SettingsScreen(null));
		context.waitTicks(10);
		clickLabel(context, "Mining");
		context.waitTicks(10);
		reveal(context, label("Mining level up"), "Mining level up row");
		hoverLabel(context, "Mining level up");
		shot(context, "settings-level-up-scale2");
		parkCursor(context);

		String before = context.computeOnClient(mc -> Surveyor.HUD.layout().toJson());
		context.runOnClient(mc -> {
			HudLayout layout = HudLayout.fromJson(before);
			HudLayout.Box box = HudLayout.presets().stream().filter(p -> p.name().equals("Consumables")).findFirst().orElseThrow().box().get();
			box.id = "mining_xp_test";
			box.title = "Mining";
			box.showTitle = true;
			box.lines.clear();
			box.lines.add(new HudLayout.Line(HudValue.MINING_XP));
			HudLayout.Line perHour = new HudLayout.Line(HudValue.MINING_XP);
			perHour.setRange(HudValue.Range.PER_HOUR);
			box.lines.add(perHour);
			HudLayout.Line level = new HudLayout.Line(HudValue.MINING_LEVEL);
			level.format = 1;
			level.showAs = "both";
			box.lines.add(level);
			box.lines.add(new HudLayout.Line(HudValue.NEXT_LEVEL));
			layout.boxes.add(box);
			Surveyor.HUD.setLayout(layout);
		});
		context.setScreen(() -> new EditHudScreen(null, Surveyor.HUD));
		context.waitTicks(10);
		context.takeScreenshot("hud-mining-xp-scale2");
		clickButton(context, "+ New box");
		context.waitTicks(10);
		parkCursor(context);
		context.getInput().typeChars("mining");
		context.waitTicks(5);
		context.takeScreenshot("hud-mining-xp-search-scale2");
		context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
		context.waitTicks(5);
		context.setScreen(() -> null);
		context.runOnClient(mc -> Surveyor.HUD.setLayout(HudLayout.fromJson(before)));

		context.runOnClient(mc -> Surveyor.SKILLS.show(84, System.currentTimeMillis()));
		context.waitTicks(10);
		context.takeScreenshot("mining-level-up-title-scale2");

		openJournal(context);
		clickButton(context, "Stats");
		context.waitTicks(10);
		hoverLabel(context, "Mining XP");
		context.takeScreenshot("stats-mining-xp-scale2");
		parkCursor(context);
		context.setScreen(() -> null);
	}

	// like the 12-02 log: panes, Enter Mineshaft in 13, Close in 31, Mineshaft Info in 32
	private static void openEntryMenu(ClientGameTestContext context) {
		context.runOnClient(mc -> {
			SimpleContainer items = new SimpleContainer(36);
			for (int i = 0; i < 36; i++) items.setItem(i, new ItemStack(Items.STAINED_GLASS_PANE.pick(DyeColor.BLACK)));
			items.setItem(13, named(Items.IRON_PICKAXE, "Enter Mineshaft", ChatFormatting.GREEN));
			items.setItem(31, named(Items.BARRIER, "Close", ChatFormatting.RED));
			items.setItem(32, named(Items.REDSTONE_TORCH, "Mineshaft Info!", ChatFormatting.GREEN));
			ChestMenu menu = new ChestMenu(MenuType.GENERIC_9x4, 77, mc.player.getInventory(), items, 4);
			mc.player.containerMenu = menu;
			mc.gui.setScreen(new ContainerScreen(menu, mc.player.getInventory(), Component.literal("Glacite Mineshaft")));
		});
		context.waitTicks(10);
	}

	private static ItemStack named(Item item, String name, ChatFormatting color) {
		ItemStack stack = new ItemStack(item);
		stack.set(DataComponents.CUSTOM_NAME, Component.literal(name).withStyle(color));
		return stack;
	}

	private static ItemStack carried(ClientGameTestContext context) {
		return context.computeOnClient(mc -> mc.player.containerMenu.getCarried().copy());
	}

	private static void clickEntrySlot(ClientGameTestContext context, int index) {
		double[] at = context.computeOnClient(mc -> {
			AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) mc.gui.screen();
			AbstractContainerScreenAccessor pos = (AbstractContainerScreenAccessor) screen;
			Slot slot = screen.getMenu().slots.get(index);
			int scale = mc.getWindow().getGuiScale();
			return new double[]{(pos.skysurveyor$getLeftPos() + slot.x + 8) * scale, (pos.skysurveyor$getTopPos() + slot.y + 8) * scale};
		});
		context.getInput().setCursorPos(at[0], at[1]);
		context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
		context.waitTicks(3);
		parkCursor(context);
	}

	private static void editorExtras(ClientGameTestContext context) {
		context.setScreen(() -> new EditHudScreen(null, Surveyor.HUD));
		context.waitTicks(10);
		hover(context, button("+ New box"), "+ New box");
		shot(context, "hud-toolbar-tip-scale2");
		click(context, button("Reset all"), "Reset all");
		context.waitTicks(5);
		context.takeScreenshot("hud-reset-armed-scale2");
		// toolbar click lets go
		clickLabel(context, "Edit HUD");
		context.waitTicks(5);

		clickButton(context, "+ Preset");
		context.waitTicks(5);
		hover(context, label("Spawn"), "Spawn preset");
		shot(context, "hud-preset-tip-scale2");
		click(context, label("Performance"), "Performance preset");
		context.waitTicks(10);
		context.takeScreenshot("hud-preset-added-scale2");
		clickLabel(context, "HUD");
		context.waitTicks(5);

		clickBox(context, "spawn");
		context.waitTicks(10);
		Finder linesHead = up(label("Lines (…"), 1);
		Finder firstLine = sibling(linesHead, 1);
		hover(context, child(firstLine, 2), "line text");
		shot(context, "hud-line-tip-scale2");
		// 2nd line is per session, tag sits after the text
		Finder tag = r -> child(sibling(linesHead, 2), 3).find(r) instanceof LabelComponent label
				&& !"›".equals(ChatFormatting.stripFormatting(label.text().getString())) ? label : null;
		maybeHover(context, tag, "hud-period-tip-scale2");
		hover(context, label("Elsewhere"), "Elsewhere check");
		shot(context, "hud-showin-tip-scale2");
		click(context, sibling(label("Labels"), 1), "labels colour");
		context.waitTicks(5);
		context.takeScreenshot("hud-color-menu-scale2");
		hover(context, child(child(lastRootChild(), -1), 3), "colour swatch");
		shot(context, "hud-color-swatch-tip-scale2");
		context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
		context.waitTicks(5);
		click(context, first(TextBoxComponent.class), "title field");
		context.getInput().pressKey(GLFW.GLFW_KEY_END);
		context.getInput().typeChars(" test");
		context.waitTicks(10);
		context.takeScreenshot("hud-title-edit-scale2");
		click(context, child(child(up(linesHead, 1), -1), 0), "Delete box");
		context.waitTicks(5);
		context.takeScreenshot("hud-delete-armed-scale2");
		// any other click lets go
		click(context, label("Lines (…"), "Lines heading");
		context.waitTicks(5);

		// line page, easy then advanced
		click(context, firstLine, "first line");
		context.waitTicks(10);
		context.takeScreenshot("hud-line-page-scale2");
		hover(context, sibling(up(label("Mode"), 1), -1), "line preview");
		shot(context, "hud-line-preview-tip-scale2");
		if (has(context, label("Period"))) {
			hover(context, child(sibling(label("Period"), 1), 0), "period choice");
			shot(context, "hud-line-period-choice-tip-scale2");
		} else {
			skip("hud-line-period-choice-tip (no Period row)");
		}
		click(context, sibling(label("Colour"), 1), "line colour");
		context.waitTicks(5);
		context.takeScreenshot("hud-line-color-menu-scale2");
		context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
		context.waitTicks(5);
		click(context, button("Advanced"), "Advanced");
		context.waitTicks(10);
		context.takeScreenshot("hud-line-advanced-scale2");
		hover(context, label("{…"), "value list row");
		shot(context, "hud-value-tip-scale2");
		click(context, first(TextBoxComponent.class), "value search");
		context.getInput().typeChars("coin");
		context.waitTicks(10);
		context.takeScreenshot("hud-value-search-scale2");
		backspace(context, 4);
		context.waitTicks(5);
		hover(context, label("Colour rules"), "rules heading");
		shot(context, "hud-rules-tip-scale2");
		click(context, button("+ Rule"), "+ Rule");
		context.waitTicks(10);
		context.takeScreenshot("hud-rule-added-scale2");
		click(context, button("Values"), "Values");
		context.waitTicks(10);
		context.takeScreenshot("hud-line-advanced-nolist-scale2");
		click(context, button("Values"), "Values");
		context.waitTicks(5);
		context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
		context.waitTicks(10);
		context.takeScreenshot("hud-box-after-advanced-scale2");

		// help beside the panel
		clickButton(context, "?");
		context.waitTicks(5);
		context.takeScreenshot("hud-help-box-scale2");
		clickButton(context, "?");
		context.waitTicks(5);

		// new box goes straight to the picker
		clickButton(context, "+ New box");
		context.waitTicks(10);
		context.takeScreenshot("hud-new-box-scale2");
		hover(context, sibling(up(label("Pick a value…"), 1), 2), "first value");
		shot(context, "hud-add-line-tip-scale2");
		scrollIn(context, label("Pick a value…"), -10);
		context.takeScreenshot("hud-add-line-scrolled-scale2");
		scrollIn(context, label("Pick a value…"), -300);
		context.takeScreenshot("hud-add-line-bottom-scale2");
		// search is focused, an add stays in the picker
		parkCursor(context);
		context.getInput().typeChars("pity");
		context.waitTicks(5);
		context.takeScreenshot("hud-add-line-search-scale2");
		click(context, label("Shaft pity"), "Shaft pity");
		context.waitTicks(10);
		context.takeScreenshot("hud-add-line-added-scale2");
		context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
		context.waitTicks(10);
		context.takeScreenshot("hud-new-box-empty-scale2");
		hover(context, sibling(button("+ New box"), -2), "undo");
		shot(context, "hud-undo-tip-scale2");
		hover(context, sibling(button("+ New box"), -1), "redo");
		shot(context, "hud-redo-tip-scale2");

		// drops line: Amount + Spent switches
		String[] drops = context.computeOnClient(mc -> {
			for (HudLayout.Box box : Surveyor.HUD.layout().boxes) {
				for (int i = 0; i < box.lines.size(); i++) {
					if (box.lines.get(i).hudValue() == HudValue.DROPS) return new String[]{box.id, String.valueOf(i)};
				}
			}
			return null;
		});
		if (drops != null) {
			clickLabel(context, "HUD");
			context.waitTicks(5);
			clickBox(context, drops[0]);
			context.waitTicks(10);
			click(context, sibling(up(label("Lines (…"), 1), 1 + Integer.parseInt(drops[1])), "drops line");
			context.waitTicks(10);
			context.takeScreenshot("hud-drops-page-scale2");
			context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
			context.waitTicks(10);
		} else {
			skip("hud-drops-page (no drops line)");
		}

		// movable toast shows in the editor
		context.runOnClient(mc -> Surveyor.SETTINGS.change(s -> s.withSummary(s.summary().withPosition(SummarySettings.Position.MOVABLE))));
		clickLabel(context, "HUD");
		context.waitTicks(10);
		context.takeScreenshot("hud-editor-toast-scale2");
		clickBox(context, HudLayout.TOAST_ID);
		context.waitTicks(10);
		context.takeScreenshot("hud-toast-page-scale2");
		context.runOnClient(mc -> Surveyor.SETTINGS.change(s -> s.withSummary(s.summary().withPosition(SummarySettings.Position.TOP_RIGHT))));
		context.waitTicks(5);
	}

	// public api only, no fake game text
	private static void overlays(ClientGameTestContext context) {
		context.setScreen(() -> null);
		context.waitTicks(10);
		for (SummarySettings.Style style : SummarySettings.Style.values()) {
			context.runOnClient(mc -> {
				mc.gui.toastManager().clear();
				JournalEntry last = Surveyor.JOURNAL.entries().getLast();
				ToastText text = ToastText.of(last, null, Surveyor.MONEY.value(last), false);
				mc.gui.toastManager().addToast(new ShaftToast(mc.font, text, style, 20));
			});
			context.waitTicks(25);
			context.takeScreenshot("toast-" + style.name().toLowerCase(Locale.ROOT) + "-scale2");
		}
		context.runOnClient(mc -> mc.gui.toastManager().clear());
		// every box is hidden outside the mines, show them here
		context.runOnClient(mc -> {
			HudLayout layout = Surveyor.HUD.layout();
			layout.boxes.forEach(box -> box.showElsewhere = true);
			Surveyor.HUD.setLayout(layout);
		});
		context.waitTicks(20);
		context.takeScreenshot("world-hud-scale2");
		context.runOnClient(mc -> Surveyor.SETTINGS.change(s -> s.withDev(s.dev().withDebugOverlay(true))));
		context.waitTicks(20);
		context.takeScreenshot("world-debug-overlay-scale2");
		context.runOnClient(mc -> Surveyor.SETTINGS.change(s -> s.withDev(s.dev().withDebugOverlay(false))));
	}

	// every place per badge placement: front (default) at 2, 3, 4, the others at 2
	private static void badgeShots(ClientGameTestContext context) {
		chatModCheck(context);
		for (int scale : SCALES) {
			setScale(context, scale);
			context.setScreen(() -> new SettingsScreen(null));
			context.waitTicks(10);
			clickLabel(context, "Badges");
			context.waitTicks(10);
			context.takeScreenshot("badges-settings-scale" + scale);
		}
		context.setScreen(() -> null);
		for (Placement placement : Placement.values()) {
			context.runOnClient(mc -> Surveyor.SETTINGS.change(s -> s.withBadges(s.badges().withPlacement(placement))));
			String name = switch (placement) {
				case FRONT -> "";
				case BEFORE_NAME -> "-before";
				case AFTER -> "-after";
			};
			int[] scales = placement == Placement.FRONT ? SCALES : new int[] {2};
			chatShots(context, name, scales);
			tabShots(context, name, scales);
			nametagShots(context, name);
			loreShots(context, name, scales);
		}
		context.runOnClient(mc -> Surveyor.SETTINGS.change(s -> s.withBadges(BadgeSettings.DEFAULTS)));
		setScale(context, 2);
	}

	// chat w/ badges. prinses line from rec 11-08, the rest made up
	// a server line through the real hook, another mod that wraps the same call has to see the badge
	private static void chatModCheck(ClientGameTestContext context) {
		context.runOnClient(mc -> {
			OtherChatSeen.last = null;
			mc.gui.hud.getChat().addServerSystemMessage(prinsesAllChat());
		});
		context.waitTicks(2);
		context.runOnClient(mc -> {
			String seen = OtherChatSeen.last;
			if (seen == null || seen.equals(prinsesAllChat().getString()))
				throw new AssertionError("other chat mod got no badge: " + seen);
			System.out.println("[shots] other chat mod saw: " + seen);
			mc.gui.hud.getChat().clearMessages(false);
		});
	}

	private static void chatShots(ClientGameTestContext context, String name, int[] scales) {
		for (int scale : scales) {
			setScale(context, scale);
			context.setScreen(() -> null);
			context.runOnClient(mc -> {
				ChatComponent chat = mc.gui.hud.getChat();
				chat.clearMessages(false);
				chat.addClientSystemMessage(Component.literal("§8[§e91§8] §7IceCrawler_§7: anyone got an umber key"));
				chat.addClientSystemMessage(Surveyor.BADGES.decorate(Component.literal("§2Guild > §b[MVP§a+§b] Prinses §3[Officer]§f: 7 lapis in a jade shaft lol")));
				chat.addClientSystemMessage(Component.literal("§8[§3266§8] §a[VIP] TunnelRat42§f: gg"));
				chat.addClientSystemMessage(Surveyor.BADGES.decorate(Component.literal("§dFrom §b[MVP§a+§b] Prinses§7: the cold timer works now")));
				chat.addClientSystemMessage(Surveyor.BADGES.decorate(Component.literal("§9Party §8> §b[MVP§a+§b] Prinses§f: warping in 5")));
				chat.addClientSystemMessage(Surveyor.BADGES.decorate(prinsesAllChat()));
			});
			context.waitTicks(5);
			context.takeScreenshot("badges-chat" + name + "-scale" + scale);
			if (!name.isEmpty()) continue;
			context.setScreen(() -> new ChatScreen("", false));
			context.waitTicks(5);
			// bottom line's badge at the front, gui units measured off the first shot (line centre 44 up)
			context.runOnClient(mc -> {
				double x = 4 + mc.font.width("[") + 4;
				double y = mc.getWindow().getGuiScaledHeight() - 44;
				int guiScale = mc.getWindow().getGuiScale();
				setMouse(mc, x * guiScale, y * guiScale);
			});
			context.waitTicks(2);
			context.runOnClient(mc -> setMouse(mc, mouse(mc, "xpos"), mouse(mc, "ypos")));
			shot(context, "badges-hover-scale" + scale);
			parkCursor(context);
			context.setScreen(() -> null);
		}
		context.runOnClient(mc -> mc.gui.hud.getChat().clearMessages(false));
	}

	// auction item tooltip, lore of a rec 11-21 auction w/ prinses as seller
	private static void loreShots(ClientGameTestContext context, String name, int[] scales) {
		loreShots(context, "badges-lore" + name, scales, Items.ROTTEN_FLESH, "§6Digested Mosquito",
				List.of("§eRight-click to view recipes!", "", "§6§lLEGENDARY", "§8§m-----------------", "§7Seller: §b[MVP§a+§b] Prinses",
						"§7Buy it now: §623,999,900 coins", "", "§7Ends in: §e3d", "", "§eClick to inspect!"));
		// party finder, rec 11-29 party lore, other names made up. devonians rewrite on the 2nd member
		loreShots(context, "badges-pf" + name, scales, Items.PLAYER_HEAD, "§bPrinses's Party",
				List.of("§7Dungeon: §bMaster Mode The Catacombs", "§7Floor: §bFloor I", "§7Note: §f41", "§7Dungeon Level Required: §b40", "",
						"§7Members: ", "§r §bPrinses§f: §eArcher§b (§e37§b)",
						"§r§8[§aT§8] §6Mole_22 §8[§e38 §7| §642§8] §8[§32.64K §7| §b4.6§8] §8[§a2:36§8]", "§8 Empty", "§8 Empty", "§8 Empty", "",
						"§eClick to join!"));
	}

	private static void loreShots(ClientGameTestContext context, String prefix, int[] scales, Item item, String name, List<String> lines) {
		context.runOnClient(mc -> {
			ItemStack stack = new ItemStack(item);
			stack.set(DataComponents.CUSTOM_NAME, Component.literal(name));
			List<Component> lore = new ArrayList<>();
			for (String line : lines) {
				lore.add(Component.literal(line));
			}
			stack.set(DataComponents.LORE, new ItemLore(lore));
			mc.player.getInventory().setItem(0, stack);
		});
		for (int scale : scales) {
			setScale(context, scale);
			context.setScreen(() -> new InventoryScreen(Minecraft.getInstance().player));
			context.waitTicks(5);
			// hotbar slot 0 centre, gui units
			context.runOnClient(mc -> {
				AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) mc.gui.screen();
				int guiScale = mc.getWindow().getGuiScale();
				setMouse(mc, (containerPos(screen, "leftPos") + 16) * guiScale, (containerPos(screen, "topPos") + 150) * guiScale);
			});
			context.waitTicks(2);
			context.runOnClient(mc -> setMouse(mc, mouse(mc, "xpos"), mouse(mc, "ypos")));
			shot(context, prefix + "-scale" + scale);
			parkCursor(context);
			context.setScreen(() -> null);
		}
		context.runOnClient(mc -> mc.player.getInventory().setItem(0, ItemStack.EMPTY));
	}

	private static int containerPos(AbstractContainerScreen<?> screen, String name) {
		try {
			Field field = AbstractContainerScreen.class.getDeclaredField(name);
			field.setAccessible(true);
			return field.getInt(screen);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	// fake players in front of the camera, prinses w/ her real uuid. nametags dont follow gui scale, one shot.
	// rank prefix made up, hypixels nametag format unconfirmed
	private static void nametagShots(ClientGameTestContext context, String name) {
		List<RemotePlayer> fakes = new ArrayList<>();
		context.runOnClient(mc -> {
			mc.player.setYRot(0);
			mc.player.setXRot(0);
			Scoreboard board = mc.level.getScoreboard();
			PlayerTeam mvp = board.addPlayerTeam("sv_mvp");
			mvp.setPlayerPrefix(Component.literal("§b[MVP§a+§b] "));
			mvp.setColor(Optional.of(TeamColor.AQUA));
			PlayerTeam vip = board.addPlayerTeam("sv_vip");
			vip.setPlayerPrefix(Component.literal("§a[VIP] "));
			vip.setColor(Optional.of(TeamColor.GREEN));
			Object[][] players = {{"a50427ae-48e9-4dfa-b44e-f2814d58eda0", "Prinses", mvp, -0.9, 2.6}, {UUID.nameUUIDFromBytes("rat".getBytes()).toString(), "TunnelRat42", vip, 1.2, 4.0}};
			for (Object[] p : players) {
				RemotePlayer fake = new RemotePlayer(mc.level, new GameProfile(UUID.fromString((String) p[0]), (String) p[1]));
				// test only id, far from the worlds own
				fake.setId(900_000 + fakes.size());
				fake.snapTo(mc.player.getX() + (double) p[3], mc.player.getY(), mc.player.getZ() + (double) p[4], 180, 0);
				fake.setYHeadRot(180);
				fake.setYBodyRot(180);
				board.addPlayerToTeam((String) p[1], (PlayerTeam) p[2]);
				mc.level.addEntity(fake);
				fakes.add(fake);
			}
		});
		context.waitTicks(10);
		context.takeScreenshot("badges-nametag" + name);
		context.runOnClient(mc -> {
			for (RemotePlayer fake : fakes) mc.level.removeEntity(fake.getId(), Entity.RemovalReason.DISCARDED);
			// runs once per placement, teams can't be added twice
			Scoreboard board = mc.level.getScoreboard();
			board.removePlayerTeam(board.getPlayerTeam("sv_mvp"));
			board.removePlayerTeam(board.getPlayerTeam("sv_vip"));
		});
	}

	// tab list w/ fake hypixel entries, formats from recs 11-08 to 11-29, names besides prinses made up
	private static void tabShots(ClientGameTestContext context, String name, int[] scales) {
		List<String> lines = List.of("§r         §a§lPlayers §f(5)", "§8[§d338§8] §bPrinses §7α", "§8[§5393§8] §bTunnelRat42 §b§lᛝ§7♲",
				"§8[§6403§8] §bIceCrawler_", "§8[§2180§8] §aGreenGem §7§l⚝§7♲", "§8[§715§8] §7lapislad", "§r               §3§lInfo",
				"§b§lArea: §7Dwarven Mines", "§r Server: §8mini18BU");
		List<PlayerInfo> fakes = new ArrayList<>();
		context.runOnClient(mc -> {
			for (int i = 0; i < lines.size(); i++) {
				PlayerInfo info = new PlayerInfo(new GameProfile(UUID.nameUUIDFromBytes(("tab" + i).getBytes()), "!tab" + i), false);
				info.setTabListDisplayName(Component.literal(lines.get(i)));
				info.setTabListOrder(100 - i);
				fakes.add(info);
				tabEntries(mc, "playerInfoMap", Map.class).put(info.getProfile().id(), info);
				tabEntries(mc, "listedPlayers", Set.class).add(info);
			}
			mc.options.keyPlayerList.setDown(true);
		});
		for (int scale : scales) {
			setScale(context, scale);
			context.waitTicks(5);
			context.takeScreenshot("badges-tab" + name + "-scale" + scale);
		}
		context.runOnClient(mc -> {
			mc.options.keyPlayerList.setDown(false);
			for (PlayerInfo info : fakes) {
				tabEntries(mc, "playerInfoMap", Map.class).remove(info.getProfile().id());
				tabEntries(mc, "listedPlayers", Set.class).remove(info);
			}
		});
	}

	@SuppressWarnings("unchecked")
	private static <T> T tabEntries(Minecraft mc, String name, Class<T> type) {
		try {
			Field field = ClientPacketListener.class.getDeclaredField(name);
			field.setAccessible(true);
			return (T) field.get(mc.getConnection());
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	// chat hover reads MouseHandler, not glfw alone
	private static void setMouse(Minecraft mc, double x, double y) {
		GLFW.glfwSetCursorPos(mc.getWindow().handle(), x, y);
		try {
			for (String name : new String[]{"xpos", "ypos"}) {
				Field field = MouseHandler.class.getDeclaredField(name);
				field.setAccessible(true);
				field.setDouble(mc.mouseHandler, name.equals("xpos") ? x : y);
			}
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private static double mouse(Minecraft mc, String name) {
		try {
			Field field = MouseHandler.class.getDeclaredField(name);
			field.setAccessible(true);
			return field.getDouble(mc.mouseHandler);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	// as hypixel sends it, a piece per style
	private static Component prinsesAllChat() {
		Style card = Style.EMPTY.withHoverEvent(new HoverEvent.ShowText(Component.literal("§b[MVP§a+§b] Prinses§f\n\n§7SkyBlock Level: §8[§d338§8]")));
		return Component.empty()
				.append(Component.literal("[").withStyle(ChatFormatting.DARK_GRAY))
				.append(Component.literal("338").withStyle(ChatFormatting.LIGHT_PURPLE))
				.append(Component.literal("] ").withStyle(ChatFormatting.DARK_GRAY))
				.append(Component.literal("α ").withStyle(ChatFormatting.GRAY))
				.append(Component.literal("[MVP").setStyle(card.withColor(ChatFormatting.AQUA)))
				.append(Component.literal("+").setStyle(card.withColor(ChatFormatting.GREEN)))
				.append(Component.literal("] Prinses").setStyle(card.withColor(ChatFormatting.AQUA)))
				.append(Component.literal(": fiesta flask").withStyle(ChatFormatting.WHITE));
	}

	// -Preport: a players data from ./gradlew report --unpack, at their window + gui scale
	private void reportShots(ClientGameTestContext context) {
		String[] size = System.getProperty("skysurveyor.report").split("x");
		context.getInput().resizeWindow(Integer.parseInt(size[0]), Integer.parseInt(size[1]));
		setScale(context, Integer.getInteger("skysurveyor.report.scale", 2));
		Surveyor.MONEY.refresh();
		context.setScreen(JournalScreen::new);
		context.waitTicks(20);
		context.takeScreenshot("their-journal");
		Long id = Long.getLong("skysurveyor.report.session");
		SessionSummary picked = id == null ? null : context.computeOnClient(mc -> JournalStats.sessions(Surveyor.JOURNAL.entries(),
				Surveyor.JOURNAL.mining(0), Surveyor.JOURNAL.breaks()).stream().filter(s -> s.id() == id).findFirst().orElse(null));
		if (picked != null && has(context, label(clock(picked.start())))) {
			click(context, label(clock(picked.start())), "their session");
			context.waitTicks(10);
			context.takeScreenshot("their-session");
			maybeHover(context, label("Length"), "their-session-length-tip");
		} else {
			skip("their-session (not in the list)");
		}
		clickButton(context, "Stats");
		context.waitTicks(10);
		context.takeScreenshot("their-stats");
		clickCalculator(context);
		// built on its own thread
		context.waitTicks(40);
		context.takeScreenshot("their-guide");
		scrollTo(context, "▼ How you play");
		context.takeScreenshot("their-numbers");
		context.setScreen(() -> new EditHudScreen(null, Surveyor.HUD));
		context.waitTicks(10);
		context.takeScreenshot("their-hud-editor");
		context.setScreen(() -> null);
	}

	// fails the test if its gone
	private static void shown(ClientGameTestContext context, Finder finder, String what) {
		context.runOnClient(mc -> need(mc, finder, what));
	}

	// first row w/ that name gets the click
	// the not mined row: open, at scale 2 sorted too, then folded again (0.30.0-alpha.3)
	private static void foldShots(ClientGameTestContext context, int scale) {
		Finder fold = r -> findEnding(r, " not mined");
		if (!has(context, fold)) {
			skip("session-fold-open-scale" + scale + " (no not mined row)");
			return;
		}
		click(context, fold, "not mined row");
		shot(context, "session-fold-open-scale" + scale);
		if (scale == 2) {
			// biggest first, each part on its own. 3 clicks = played order again. sorted title has an arrow
			Finder inside = r -> findEnding(r, "Inside");
			click(context, inside, "Inside header");
			shot(context, "session-fold-sorted-scale2");
			click(context, inside, "Inside header");
			click(context, inside, "Inside header");
			context.waitTicks(5);
		}
		click(context, fold, "not mined row");
		context.waitTicks(5);
		if (scale != 2) return;
		// folded row picks as one, a right-click takes them all out and back in
		drag(context, fold, lastLabel(lastShaftName(context)));
		shot(context, "session-fold-picked-scale2");
		context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
		context.waitTicks(5);
		rightClick(context, fold);
		shot(context, "session-fold-excluded-scale2");
		rightClick(context, fold);
		context.waitTicks(5);
	}

	private static LabelComponent findEnding(UIComponent component, String end) {
		if (component instanceof LabelComponent label && ChatFormatting.stripFormatting(label.text().getString()).endsWith(end)) return label;
		if (component instanceof ParentUIComponent parent) {
			for (UIComponent child : parent.children()) {
				LabelComponent found = findEnding(child, end);
				if (found != null) return found;
			}
		}
		return null;
	}

	private static String lastShaftName(ClientGameTestContext context) {
		return ShaftNames.defaults().shaftName(biggestSession(context).entries().getLast().shaftId());
	}

	private static SessionSummary biggestSession(ClientGameTestContext context) {
		return context.computeOnClient(mc -> JournalStats.sessions(Surveyor.JOURNAL.entries(), Surveyor.JOURNAL.mining(0), Surveyor.JOURNAL.breaks())
				.stream().max(Comparator.comparingInt(SessionSummary::shafts)).orElseThrow(() -> new AssertionError("No sessions")));
	}

	private static String clock(long millis) {
		return CLOCK.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()));
	}

	private static void setScale(ClientGameTestContext context, int scale) {
		context.runOnClient(mc -> {
			mc.options.guiScale().set(scale);
			mc.resizeGui();
		});
	}

	private static void shot(ClientGameTestContext context, String name) {
		context.waitTicks(5);
		context.takeScreenshot(name);
	}

	private static void skip(String what) {
		SKIPPED.add(what);
	}

	private static void logSkipped() {
		System.out.println("[shots] skipped: " + (SKIPPED.isEmpty() ? "none" : String.join("; ", SKIPPED)));
	}

	private static void backspace(ClientGameTestContext context, int times) {
		for (int i = 0; i < times; i++) context.getInput().pressKey(GLFW.GLFW_KEY_BACKSPACE);
	}

	// owo buttons arent screen children
	// the tab drops its (WIP) when the bar is tight (scale 4)
	private static void clickCalculator(ClientGameTestContext context) {
		clickButton(context, has(context, button("Calculator (WIP)")) ? "Calculator (WIP)" : "Calculator");
	}

	private static void clickButton(ClientGameTestContext context, String text) {
		double[] at = context.computeOnClient(mc -> {
			ButtonComponent button = find(root(mc), text);
			if (button == null) throw new AssertionError("No button " + text + " on " + mc.gui.screen());
			int scale = mc.getWindow().getGuiScale();
			return new double[]{(button.x() + button.width() / 2.0) * scale, (button.y() + button.height() / 2.0) * scale};
		});
		context.getInput().setCursorPos(at[0], at[1]);
		context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
		parkCursor(context);
	}

	// settings dropdown: row name -> its button
	private static void openDrop(ClientGameTestContext context, String row) {
		click(context, child(child(up(label(row), 3), -1), 0), row + " dropdown");
		context.waitTicks(5);
	}

	private static Finder inList(String text) {
		return r -> {
			UIComponent list = lastRootChild().find(r);
			if (list == null) return null;
			LabelComponent plain = findLabel(list, text);
			return plain != null ? plain : findLabel(list, text + " (default)");
		};
	}

	private static void pick(ClientGameTestContext context, String row, String option) {
		openDrop(context, row);
		click(context, inList(option), option);
		context.waitTicks(5);
	}

	// plain minecraft screens, f.e. the confirm
	private static void clickVanilla(ClientGameTestContext context, String text) {
		double[] at = context.computeOnClient(mc -> {
			for (var child : mc.gui.screen().children()) {
				if (child instanceof AbstractWidget w && text.equals(w.getMessage().getString())) {
					int scale = mc.getWindow().getGuiScale();
					return new double[]{(w.getX() + w.getWidth() / 2.0) * scale, (w.getY() + w.getHeight() / 2.0) * scale};
				}
			}
			throw new AssertionError("No vanilla button " + text + " on " + mc.gui.screen());
		});
		context.getInput().setCursorPos(at[0], at[1]);
		context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
		parkCursor(context);
	}

	// chips are flows w/ a label
	private static void clickLabel(ClientGameTestContext context, String text) {
		hoverLabel(context, text);
		context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
		parkCursor(context);
	}

	// mid window is always over the page, a label can be scrolled off
	private static void toTop(ClientGameTestContext context) {
		double[] mid = context.computeOnClient(mc -> new double[]{mc.getWindow().getWidth() / 2.0, mc.getWindow().getHeight() / 2.0});
		context.getInput().setCursorPos(mid[0], mid[1]);
		for (int i = 0; i < 4; i++) context.getInput().scroll(60);
		context.waitTicks(5);
	}

	// down till the label sits in the upper half
	private static void scrollTo(ClientGameTestContext context, String text) {
		toTop(context);
		context.waitTicks(5);
		for (int i = 0; i < 80; i++) {
			boolean there = context.computeOnClient(mc -> {
				LabelComponent label = findLabel(root(mc), text);
				if (label == null) throw new AssertionError("No label " + text + " on " + mc.gui.screen());
				return label.y() < mc.getWindow().getGuiScaledHeight() / 2;
			});
			if (there) break;
			context.getInput().scroll(-1);
			context.waitTicks(2);
		}
		context.waitTicks(8);
		parkCursor(context);
		context.waitTicks(5);
	}


	private static void hoverLabel(ClientGameTestContext context, String text) {
		double[] at = context.computeOnClient(mc -> {
			LabelComponent label = findLabel(root(mc), text);
			if (label == null) throw new AssertionError("No label " + text + " on " + mc.gui.screen());
			int scale = mc.getWindow().getGuiScale();
			return new double[]{(label.x() + 4) * scale, (label.y() + label.height() / 2.0) * scale};
		});
		context.getInput().setCursorPos(at[0], at[1]);
	}

	// index = cell in the row, f.e. 2 lapis of a gem
	private static void hoverCell(ClientGameTestContext context, String rowLabel, int index) {
		double[] at = context.computeOnClient(mc -> {
			LabelComponent label = findLabel(root(mc), rowLabel);
			if (label == null) throw new AssertionError("No label " + rowLabel + " on " + mc.gui.screen());
			UIComponent row = label.parent().parent();
			UIComponent cell = ((ParentUIComponent) row).children().get(index);
			int scale = mc.getWindow().getGuiScale();
			return new double[]{(cell.x() + cell.width() / 2.0) * scale, (cell.y() + cell.height() / 2.0) * scale};
		});
		context.getInput().setCursorPos(at[0], at[1]);
	}

	// center, scrolled into view first
	private static void hover(ClientGameTestContext context, Finder finder, String what) {
		reveal(context, finder, what);
		double[] at = context.computeOnClient(mc -> center(mc, need(mc, finder, what)));
		context.getInput().setCursorPos(at[0], at[1]);
	}

	private static void click(ClientGameTestContext context, Finder finder, String what) {
		hover(context, finder, what);
		context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
		parkCursor(context);
	}

	// data dependent, skipped not failed
	private static void maybeHover(ClientGameTestContext context, Finder finder, String name) {
		if (!has(context, finder)) {
			skip(name);
			return;
		}
		hover(context, finder, name);
		shot(context, name);
	}

	private static boolean has(ClientGameTestContext context, Finder finder) {
		return context.computeOnClient(mc -> finder.find(root(mc)) != null);
	}

	// wheel over the scroll holding it
	private static void scrollIn(ClientGameTestContext context, Finder finder, double amount) {
		double[] at = context.computeOnClient(mc -> {
			ScrollContainer<?> scroll = scrollOf(need(mc, finder, "scroll anchor"));
			if (scroll == null) throw new AssertionError("No scroll around anchor on " + mc.gui.screen());
			return center(mc, scroll);
		});
		context.getInput().setCursorPos(at[0], at[1]);
		context.getInput().scroll(amount);
		context.waitTicks(10);
		parkCursor(context);
		context.waitTicks(5);
	}

	// one notch at a time till its top shows
	private static void reveal(ClientGameTestContext context, Finder finder, String what) {
		for (int i = 0; i < 150; i++) {
			double[] step = context.computeOnClient(mc -> {
				UIComponent c = need(mc, finder, what);
				ScrollContainer<?> scroll = scrollOf(c);
				if (scroll == null) return null;
				int top = scroll.y();
				int bottom = scroll.y() + scroll.height();
				if (c.y() >= top && c.y() + Math.min(c.height(), 12) <= bottom) return null;
				double[] at = center(mc, scroll);
				return new double[]{at[0], at[1], c.y() < top ? 1 : -1};
			});
			if (step == null) {
				if (i > 0) context.waitTicks(8);
				return;
			}
			context.getInput().setCursorPos(step[0], step[1]);
			context.getInput().scroll(step[2]);
			context.waitTicks(3);
		}
		throw new AssertionError("Couldnt scroll to " + what);
	}

	private static ScrollContainer<?> scrollOf(UIComponent c) {
		for (UIComponent p = c.parent(); p != null; p = p.parent()) {
			if (p instanceof ScrollContainer<?> scroll) return scroll;
		}
		return null;
	}

	private static double[] center(Minecraft mc, UIComponent c) {
		int scale = mc.getWindow().getGuiScale();
		return new double[]{(c.x() + c.width() / 2.0) * scale, (c.y() + c.height() / 2.0) * scale};
	}

	private static UIComponent need(Minecraft mc, Finder finder, String what) {
		UIComponent c = finder.find(root(mc));
		if (c == null) throw new AssertionError("No " + what + " on " + mc.gui.screen());
		return c;
	}

	private static Finder label(String text) {
		return r -> findLabel(r, text);
	}

	private static Finder lastLabel(String text) {
		return r -> {
			List<LabelComponent> all = new ArrayList<>();
			allLabels(r, text, all);
			return all.isEmpty() ? null : all.getLast();
		};
	}

	private static Finder nthLabel(String text, int n) {
		return r -> {
			List<LabelComponent> all = new ArrayList<>();
			allLabels(r, text, all);
			return all.size() > n ? all.get(n) : null;
		};
	}

	private static Finder button(String text) {
		return r -> find(r, text);
	}

	// a page button ends w/ its count
	private static Finder buttonStarting(String text) {
		return r -> findStarting(r, text);
	}

	private static ButtonComponent findStarting(UIComponent component, String text) {
		if (component instanceof ButtonComponent button && buttonText(button).startsWith(text)) return button;
		if (component instanceof ParentUIComponent parent) {
			for (UIComponent child : parent.children()) {
				ButtonComponent found = findStarting(child, text);
				if (found != null) return found;
			}
		}
		return null;
	}

	private static Finder first(Class<? extends UIComponent> type) {
		return r -> firstOf(r, type);
	}

	// negative = from the end
	private static Finder child(Finder of, int index) {
		return r -> {
			if (!(of.find(r) instanceof ParentUIComponent parent)) return null;
			List<? extends UIComponent> kids = parent.children();
			int i = index < 0 ? kids.size() + index : index;
			return i >= 0 && i < kids.size() ? kids.get(i) : null;
		};
	}

	private static Finder sibling(Finder of, int offset) {
		return r -> {
			UIComponent c = of.find(r);
			if (c == null || c.parent() == null) return null;
			List<? extends UIComponent> kids = c.parent().children();
			int i = kids.indexOf(c) + offset;
			return i >= 0 && i < kids.size() ? kids.get(i) : null;
		};
	}

	private static Finder up(Finder of, int levels) {
		return r -> {
			UIComponent c = of.find(r);
			for (int i = 0; i < levels && c != null; i++) c = c.parent();
			return c;
		};
	}

	// menus get added last
	private static Finder lastRootChild() {
		return r -> r instanceof ParentUIComponent parent && !parent.children().isEmpty() ? parent.children().getLast() : null;
	}

	// chart bars + line points
	private static Finder tallestBar() {
		return r -> {
			List<UIComponent> bars = new ArrayList<>();
			allOf(r, HoverFlow.Box.class, bars);
			return bars.stream().max(Comparator.comparingInt(UIComponent::height)).orElse(null);
		};
	}

	// null = where the test world is (elsewhere)
	private static void place(ClientGameTestContext context, Boolean mines, Boolean shaft) {
		context.runOnClient(mc -> Surveyor.HUD.testPlace(mines, shaft));
		context.waitTicks(5);
	}

	// the editor in the mines and in a shaft
	private static void placeShots(ClientGameTestContext context, String name, int scale) {
		place(context, true, false);
		context.takeScreenshot(name + "-mines-scale" + scale);
		place(context, false, true);
		context.takeScreenshot(name + "-shaft-scale" + scale);
		place(context, null, null);
	}

	private static void clickBox(ClientGameTestContext context, String id) {
		double[] at = boxCenter(context, id);
		context.getInput().setCursorPos(at[0], at[1]);
		context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
		parkCursor(context);
	}

	// boxes are drawn, not owo parts. window pixels
	@SuppressWarnings("unchecked")
	private static double[] boxCenter(ClientGameTestContext context, String id) {
		return context.computeOnClient(mc -> {
			try {
				Field field = EditHudScreen.class.getDeclaredField("drawn");
				field.setAccessible(true);
				Map<HudLayout.Box, HudRenderer.Bounds> drawn = (Map<HudLayout.Box, HudRenderer.Bounds>) field.get(mc.gui.screen());
				String wanted = id != null ? id : Surveyor.HUD.layout().boxes.getFirst().id;
				for (Map.Entry<HudLayout.Box, HudRenderer.Bounds> box : drawn.entrySet()) {
					if (!wanted.equals(box.getKey().id)) continue;
					HudRenderer.Bounds b = box.getValue();
					int scale = mc.getWindow().getGuiScale();
					return new double[]{(b.x() + b.width() / 2.0) * scale, (b.y() + b.height() / 2.0) * scale};
				}
				throw new AssertionError("No box " + wanted + " drawn");
			} catch (ReflectiveOperationException e) {
				throw new AssertionError("Not the hud editor: " + mc.gui.screen(), e);
			}
		});
	}

	// x, y center, then w, h, hidden part. 0 hidden = no scroll
	private static double[] helpCard(ClientGameTestContext context) {
		return context.computeOnClient(mc -> {
			try {
				Field helpField = EditHudScreen.class.getDeclaredField("help");
				helpField.setAccessible(true);
				Object help = helpField.get(mc.gui.screen());
				int x = intField(help, "x");
				int y = intField(help, "y");
				int w = intField(help, "w");
				int h = intField(help, "h");
				int full = intField(help, "height");
				int scale = mc.getWindow().getGuiScale();
				return new double[]{(x + w / 2.0) * scale, (y + h / 2.0) * scale, w, h, Math.max(0, full - h)};
			} catch (ReflectiveOperationException e) {
				throw new AssertionError("No help card on " + mc.gui.screen(), e);
			}
		});
	}

	private static int intField(Object of, String name) throws ReflectiveOperationException {
		Field field = of.getClass().getDeclaredField(name);
		field.setAccessible(true);
		return field.getInt(of);
	}

	private static LabelComponent findLabel(UIComponent component, String text) {
		if (component instanceof LabelComponent label && matches(label, text)) return label;
		if (component instanceof ParentUIComponent parent) {
			for (UIComponent child : parent.children()) {
				LabelComponent found = findLabel(child, text);
				if (found != null) return found;
			}
		}
		return null;
	}

	private static void allLabels(UIComponent component, String text, List<LabelComponent> into) {
		if (component instanceof LabelComponent label && matches(label, text)) into.add(label);
		if (component instanceof ParentUIComponent parent) {
			for (UIComponent child : parent.children()) allLabels(child, text, into);
		}
	}

	private static boolean matches(LabelComponent label, String text) {
		String shown = ChatFormatting.stripFormatting(label.text().getString());
		return text.equals(shown) || text.endsWith("…") && shown.startsWith(text.substring(0, text.length() - 1));
	}

	private static UIComponent firstOf(UIComponent component, Class<? extends UIComponent> type) {
		if (type.isInstance(component)) return component;
		if (component instanceof ParentUIComponent parent) {
			for (UIComponent child : parent.children()) {
				UIComponent found = firstOf(child, type);
				if (found != null) return found;
			}
		}
		return null;
	}

	private static void allOf(UIComponent component, Class<? extends UIComponent> type, List<UIComponent> into) {
		if (type.isInstance(component)) into.add(component);
		if (component instanceof ParentUIComponent parent) {
			for (UIComponent child : parent.children()) allOf(child, type, into);
		}
	}

	// so nothing shows hovered
	private static void parkCursor(ClientGameTestContext context) {
		context.getInput().setCursorPos(0, 0);
	}

	private static UIComponent root(Minecraft mc) {
		try {
			Field field = BaseOwoScreen.class.getDeclaredField("uiAdapter");
			field.setAccessible(true);
			return ((OwoUIAdapter<?>) field.get(mc.gui.screen())).rootComponent;
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("Not an owo screen: " + mc.gui.screen(), e);
		}
	}

	// drawn buttons have no message, their name is the narration's
	private static String buttonText(ButtonComponent button) {
		String message = ChatFormatting.stripFormatting(button.getMessage().getString());
		if (!message.isEmpty()) return message;
		try {
			Field name = button.getClass().getDeclaredField("name");
			name.setAccessible(true);
			return ChatFormatting.stripFormatting((String) name.get(button));
		} catch (ReflectiveOperationException | ClassCastException e) {
			return message;
		}
	}

	private static ButtonComponent find(UIComponent component, String text) {
		if (component instanceof ButtonComponent button && text.equals(buttonText(button))) return button;
		if (component instanceof ParentUIComponent parent) {
			for (UIComponent child : parent.children()) {
				ButtonComponent found = find(child, text);
				if (found != null) return found;
			}
		}
		return null;
	}
}
