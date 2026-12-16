package dev.skysurveyor.screen;

import java.util.ArrayList;
import java.util.List;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.mixin.AbstractContainerScreenAccessor;
import dev.skysurveyor.progression.Menu;
import dev.skysurveyor.progression.MenuGuide;
import dev.skysurveyor.util.Guard;
import dev.skysurveyor.util.TextUtil;

// the panel next to a menu opened w/ Open + an outline on Next Page or hotm's scroll arrow (menu-scan-design s4)
// draws over the menu only: no slot click, no item move, no key sent
public final class MenuGuideOverlay {
	// display choices
	private static final int GAP = 4;
	private static final int PAD = 5;
	private static final int LINE = 11;
	private static final int OUTLINE = 0xFFFFFF55;
	private static final MenuGuide GUIDE = new MenuGuide(TextPatterns.defaults());

	private MenuGuideOverlay() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(client -> Guard.run("menu guide tick", () -> tick(client)));
		// fabric resets a screens own events on each init
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> Guard.run("menu guide init", () -> {
			if (!(screen instanceof AbstractContainerScreen<?> container)) return;
			ScreenEvents.afterExtract(screen).register((s, graphics, mouseX, mouseY, delta) -> Guard.run("menu guide", () -> draw(container, graphics)));
		}));
	}

	// after a sent Open only
	public static void started(Menu menu) {
		GUIDE.start(menu, System.currentTimeMillis());
	}

	static boolean passed(Menu menu) {
		return GUIDE.passed(menu, System.currentTimeMillis());
	}

	private static void tick(Minecraft client) {
		if (GUIDE.menu() == null) return;
		String title = null;
		List<String> names = new ArrayList<>();
		if (client.gui.screen() instanceof AbstractContainerScreen<?> c) {
			title = TextUtil.toLegacy(c.getTitle());
			for (Slot s : c.getMenu().slots) {
				if (!(s.container instanceof Inventory) && !s.getItem().isEmpty()) names.add(TextUtil.toLegacy(s.getItem().getHoverName()));
			}
		}
		if (GUIDE.tick(title, names, client.gui.screen() != null, System.currentTimeMillis()) == MenuGuide.Step.BACK) {
			client.gui.setScreen(JournalScreen.onProgression());
		}
	}

	private static void draw(AbstractContainerScreen<?> screen, GuiGraphicsExtractor graphics) {
		// every container, every frame
		if (GUIDE.menu() == null) return;
		String title = TextUtil.toLegacy(screen.getTitle());
		MenuGuide.View view = GUIDE.view(title);
		if (view == null) return;
		AbstractContainerScreenAccessor at = (AbstractContainerScreenAccessor) screen;
		int left = at.skysurveyor$getLeftPos();
		int top = at.skysurveyor$getTopPos();
		if (view.outline()) {
			for (Slot s : screen.getMenu().slots) {
				if (s.container instanceof Inventory || s.getItem().isEmpty() || !GUIDE.outline(title, TextUtil.toLegacy(s.getItem().getHoverName()))) {
					continue;
				}
				graphics.outline(left + s.x - 1, top + s.y - 1, 18, 18, OUTLINE);
			}
		}
		Font font = Minecraft.getInstance().font;
		List<String> lines = new ArrayList<>();
		lines.add("§f" + view.name());
		for (MenuGuide.Page p : view.pages()) lines.add((p.done() ? "§a" : "§7") + GUIDE.pageName(p.page()));
		if (view.done()) lines.add("§aDone");
		int width = 0;
		for (String l : lines) width = Math.max(width, font.width(l));
		int x = left + at.skysurveyor$getImageWidth() + GAP;
		int height = lines.size() * LINE - 2 + 2 * PAD;
		// ScreenParts.PANEL's colours
		graphics.fill(x, top, x + width + 2 * PAD, top + height, 0xE8141414);
		graphics.outline(x, top, width + 2 * PAD, height, 0x30FFFFFF);
		int y = top + PAD;
		for (String l : lines) {
			graphics.text(font, l, x + PAD, y, 0xFFFFFFFF, true);
			y += LINE;
		}
	}
}
