package dev.skysurveyor.gametest;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;
import io.wispforest.owo.ui.base.BaseOwoScreen;
import io.wispforest.owo.ui.component.ButtonComponent;
import io.wispforest.owo.ui.component.LabelComponent;
import io.wispforest.owo.ui.container.ScrollContainer;
import io.wispforest.owo.ui.core.OwoUIAdapter;
import io.wispforest.owo.ui.core.ParentUIComponent;
import io.wispforest.owo.ui.core.UIComponent;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;

import dev.skysurveyor.Surveyor;
import dev.skysurveyor.hud.HudLayout;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.journal.JournalStats;
import dev.skysurveyor.journal.JournalStats.SessionSummary;
import dev.skysurveyor.money.CoinBreakdown;
import dev.skysurveyor.money.Excluded;
import dev.skysurveyor.report.LiveReport;
import dev.skysurveyor.report.ReportOptions;
import dev.skysurveyor.screen.JournalScreen;
import dev.skysurveyor.util.DataFolder;

// 0.28.4 slice 4: a shaft out of the money, journal + stats + hud, put back after
// own class bc ScreenShots changes a lot. -Pshots w/o journal skips it
public class ExcludedShots implements FabricClientGameTest {
	private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");
	// money box w/ all-time lines, the seed has no running session
	private static final String BOX = """
			{"version":3,"boxes":[{"id":"money","title":"Money","showTitle":true,"showInShaft":true,"showInMines":true,"showElsewhere":false,
			"background":"FRAME","scale":1.0,"align":"LEFT","labelColor":"7","valueColor":"f","anchorX":"START","anchorY":"START",
			"offsetX":3,"offsetY":37,"lines":[
			{"value":"coins","prefix":"Coins: ","shown":true,"format":0,"range":"ALL_TIME"},
			{"value":"coins_per_shaft","prefix":"Coins/shaft: ","shown":true,"format":0,"range":"ALL_TIME"},
			{"value":"drops","prefix":"","shown":true,"format":0,"range":"ALL_TIME"}]}]}""";

	private interface Finder {
		UIComponent find(UIComponent root);
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		String only = System.getProperty("skysurveyor.shots", "");
		if (Boolean.getBoolean("skysurveyor.fresh") || Boolean.getBoolean("skysurveyor.badges") || Boolean.getBoolean("skysurveyor.pity") || Boolean.getBoolean("skysurveyor.calc")
				|| Boolean.getBoolean("skysurveyor.picked")
				|| System.getProperty("skysurveyor.report") != null || !only.isBlank() && !Arrays.asList(only.split(",")).contains("journal")) {
			return;
		}
		context.getInput().resizeWindow(1920, 1080);
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getConnection().waitForChunksRender();
			parkCursor(context);
			// rows found by start time, w/o by day it drops at scale 4. settings shots reset it off
			context.runOnClient(mc -> Surveyor.SETTINGS.change(s -> s.withJournal(s.journal().withByDay(true))));
			for (int i = 0; i < 200 && !context.computeOnClient(mc -> Surveyor.MONEY.canExclude(Surveyor.JOURNAL.entries().getLast())); i++) {
				context.waitTicks(5);
			}
			SessionSummary session = biggestSession(context);
			// most coins, so the change shows
			JournalEntry entry = context.computeOnClient(mc -> session.entries().stream().filter(e -> Surveyor.MONEY.valuer().value(e) != null)
					.max(Comparator.comparingDouble(e -> Surveyor.MONEY.valuer().value(e).net())).orElseThrow());
			// its coin cell finds the row, the time column drops on narrow screens
			String at = context.computeOnClient(mc -> ChatFormatting.stripFormatting(CoinBreakdown.coins(Surveyor.MONEY.valuer().value(entry).net())));
			System.out.println("[excluded] shaft " + entry.shaftId() + " entered " + clock(entry.enteredAt()) + ", own coins " + at);
			HudLayout layout = context.computeOnClient(mc -> Surveyor.HUD.layout());

			setScale(context, 2);
			hudShot(context, "excluded-hud-before-scale2");
			openSession(context, session);
			clickButton(context, "Stats");
			shot(context, "excluded-stats-before-scale2");
			for (int scale : new int[] {2, 3, 4}) {
				setScale(context, scale);
				openSession(context, session);
				if (scale == 2) shot(context, "excluded-session-before-scale2");
				press(context, row(at), InputConstants.MOUSE_BUTTON_RIGHT, "row " + at);
				context.waitTicks(10);
				if (!context.computeOnClient(mc -> Surveyor.MONEY.excluded().has(entry))) throw new AssertionError("right-click didnt exclude " + at);
				shot(context, "excluded-row-scale" + scale);
				hover(context, row(at), "row " + at);
				shot(context, "excluded-row-hover-scale" + scale);
				press(context, row(at), InputConstants.MOUSE_BUTTON_LEFT, "row " + at);
				context.waitTicks(10);
				reveal(context, button("Count in money"), "Count in money");
				parkCursor(context);
				shot(context, "excluded-detail-scale" + scale);
				if (scale == 2) {
					printFile(context);
					report(context, session);
					clickButton(context, "Stats");
					shot(context, "excluded-stats-after-scale2");
					hudShot(context, "excluded-hud-after-scale2");
					openSession(context, session);
					press(context, row(at), InputConstants.MOUSE_BUTTON_LEFT, "row " + at);
					context.waitTicks(10);
				}
				// back via the detail button
				reveal(context, button("Count in money"), "Count in money");
				press(context, button("Count in money"), InputConstants.MOUSE_BUTTON_LEFT, "Count in money");
				context.waitTicks(10);
				if (context.computeOnClient(mc -> Surveyor.MONEY.excluded().has(entry))) throw new AssertionError("button didnt count " + at + " again");
				if (scale == 2) {
					reveal(context, button("Exclude from money"), "Exclude from money");
					parkCursor(context);
					shot(context, "excluded-back-scale2");
				}
			}
			printFile(context);
			context.runOnClient(mc -> Surveyor.HUD.setLayout(layout));
			context.setScreen(() -> null);
		}
	}

	// a report w/ the shaft excluded, for ./gradlew report
	private static void report(ClientGameTestContext context, SessionSummary session) {
		Path zip = context.computeOnClient(mc -> {
			LiveReport.Gathered gathered = LiveReport.gather(mc, LiveReport.newId(),
					new ReportOptions(null, "excluded shaft check", session.id(), false, false, false, false));
			try {
				return LiveReport.zip(LiveReport.build(gathered, DataFolder.in(mc.gameDirectory.toPath())), mc.gameDirectory.toPath());
			} catch (IOException e) {
				throw new AssertionError(e);
			}
		});
		System.out.println("[excluded] report " + zip.toAbsolutePath());
	}

	private static void printFile(ClientGameTestContext context) {
		context.waitTicks(20);
		Path file = context.computeOnClient(mc -> DataFolder.in(mc.gameDirectory.toPath()).resolve(Excluded.FILE));
		try {
			System.out.println("[excluded] " + file.getFileName() + ": " + (Files.exists(file) ? Files.readString(file) : "missing"));
		} catch (IOException e) {
			throw new AssertionError(e);
		}
	}

	// no screen, boxes drawn as in the mines
	private static void hudShot(ClientGameTestContext context, String name) {
		context.setScreen(() -> null);
		context.runOnClient(mc -> {
			Surveyor.HUD.setLayout(HudLayout.fromJson(BOX));
			Surveyor.HUD.testPlace(true, false);
		});
		// all-time sums land from the hud thread
		context.waitTicks(60);
		context.takeScreenshot(name);
		context.runOnClient(mc -> Surveyor.HUD.testPlace(null, null));
	}

	private static void openSession(ClientGameTestContext context, SessionSummary session) {
		context.setScreen(JournalScreen::new);
		context.waitTicks(20);
		press(context, label(clock(session.start())), InputConstants.MOUSE_BUTTON_LEFT, "session " + clock(session.start()));
		context.waitTicks(10);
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

	private static void parkCursor(ClientGameTestContext context) {
		context.getInput().setCursorPos(0, 0);
	}

	private static void clickButton(ClientGameTestContext context, String text) {
		press(context, button(text), InputConstants.MOUSE_BUTTON_LEFT, text);
		context.waitTicks(10);
	}

	private static void press(ClientGameTestContext context, Finder finder, int mouse, String what) {
		hover(context, finder, what);
		context.getInput().pressMouse(mouse);
		parkCursor(context);
	}

	private static void hover(ClientGameTestContext context, Finder finder, String what) {
		reveal(context, finder, what);
		double[] at = context.computeOnClient(mc -> {
			UIComponent c = need(mc, finder, what);
			int scale = mc.getWindow().getGuiScale();
			return new double[] {(c.x() + Math.min(c.width(), 20) / 2.0) * scale, (c.y() + c.height() / 2.0) * scale};
		});
		context.getInput().setCursorPos(at[0], at[1]);
		context.waitTicks(3);
	}

	// one notch at a time till it shows
	private static void reveal(ClientGameTestContext context, Finder finder, String what) {
		for (int i = 0; i < 150; i++) {
			double[] step = context.computeOnClient(mc -> {
				UIComponent c = need(mc, finder, what);
				ScrollContainer<?> scroll = null;
				for (UIComponent p = c.parent(); p != null && scroll == null; p = p.parent()) {
					if (p instanceof ScrollContainer<?> s) scroll = s;
				}
				if (scroll == null) return null;
				int top = scroll.y();
				int bottom = scroll.y() + scroll.height();
				if (c.y() >= top && c.y() + Math.min(c.height(), 12) <= bottom) return null;
				int scale = mc.getWindow().getGuiScale();
				return new double[] {(scroll.x() + scroll.width() / 2.0) * scale, (scroll.y() + scroll.height() / 2.0) * scale, c.y() < top ? 1 : -1};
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

	private static UIComponent need(Minecraft mc, Finder finder, String what) {
		UIComponent c = finder.find(root(mc));
		if (c == null) throw new AssertionError("No " + what + " on " + mc.gui.screen());
		return c;
	}

	// the shaft table row by a cell, 4 cells left at scale 4. 2 alike = fail
	private static Finder row(String cell) {
		return r -> {
			List<LabelComponent> all = new ArrayList<>();
			labels(r, cell, all);
			List<LabelComponent> inRows = all.stream().filter(l -> l.parent() instanceof ParentUIComponent row && row.children().size() >= 3).toList();
			if (inRows.size() > 1) throw new AssertionError(inRows.size() + " rows show " + cell);
			return inRows.isEmpty() ? null : inRows.getFirst();
		};
	}

	private static Finder label(String text) {
		return r -> {
			List<LabelComponent> all = new ArrayList<>();
			labels(r, text, all);
			return all.isEmpty() ? null : all.getFirst();
		};
	}

	private static void labels(UIComponent component, String text, List<LabelComponent> into) {
		if (component instanceof LabelComponent label && text.equals(ChatFormatting.stripFormatting(label.text().getString()))) into.add(label);
		if (component instanceof ParentUIComponent parent) {
			for (UIComponent child : parent.children()) labels(child, text, into);
		}
	}

	private static Finder button(String text) {
		return r -> findButton(r, text);
	}

	private static ButtonComponent findButton(UIComponent component, String text) {
		if (component instanceof ButtonComponent button && text.equals(buttonText(button))) return button;
		if (component instanceof ParentUIComponent parent) {
			for (UIComponent child : parent.children()) {
				ButtonComponent found = findButton(child, text);
				if (found != null) return found;
			}
		}
		return null;
	}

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

	private static UIComponent root(Minecraft mc) {
		try {
			Field field = BaseOwoScreen.class.getDeclaredField("uiAdapter");
			field.setAccessible(true);
			return ((OwoUIAdapter<?>) field.get(mc.gui.screen())).rootComponent;
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("Not an owo screen: " + mc.gui.screen(), e);
		}
	}
}
