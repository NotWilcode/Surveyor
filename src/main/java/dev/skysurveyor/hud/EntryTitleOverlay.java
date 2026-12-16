package dev.skysurveyor.hud;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ARGB;

import dev.skysurveyor.Surveyor;
import dev.skysurveyor.api.look.LookAddon;
import dev.skysurveyor.api.look.LookAddonRegistry;
import dev.skysurveyor.api.look.LookEntryContext;
import dev.skysurveyor.calc.Fiesta;
import dev.skysurveyor.calc.Verdict;
import dev.skysurveyor.data.FossilSpots;
import dev.skysurveyor.data.ShaftNames;
import dev.skysurveyor.detection.Shaft;
import dev.skysurveyor.detection.ShaftEvent;
import dev.skysurveyor.hud.HudLayout.Box;
import dev.skysurveyor.screen.ScreenParts;
import dev.skysurveyor.settings.EntryTitleSettings;

// client thread
public final class EntryTitleOverlay {
	// display choices, vanilla uses 4 + 2
	private static final float TITLE_SCALE = 3;
	private static final float LINE_SCALE = 1.5f;
	private static final int SIDE_GAP = 10;

	private final EntryTitle title = new EntryTitle(this::look);
	private final Supplier<EntryTitleSettings> settings;
	// example for a moved spot, per settings
	private EntryTitleSettings exampleFor;
	private EntryTitle.Text example;

	public EntryTitleOverlay(Supplier<EntryTitleSettings> settings) {
		this.settings = settings;
	}

	// verdict once the corpses show, the lapis decide it
	private EntryTitle.Look look(Shaft shaft) {
		EntryTitleSettings shown = settings.get();
		EntryShaft facts = facts(shaft, shown);
		return EntryTitle.look(shown.template(), Surveyor.HUD.data(), facts, ShaftNames.defaults());
	}

	private EntryShaft facts(Shaft shaft, EntryTitleSettings shown) {
		String verdict = shaft.corpses().isEmpty() ? null : verdict(shaft, shown);
		return EntryShaft.atEntry(shaft, FossilSpots.defaults()::has, Surveyor.SHAFT_EVENTS.current(), fiesta(), verdict);
	}

	// null = off or unknown
	public static String fiesta() {
		Fiesta.State state = Surveyor.fiestaState();
		return state == null || state == Fiesta.State.NONE ? null : state.displayName();
	}

	public static String verdict(Shaft shaft, EntryTitleSettings shown) {
		if (!shown.isVerdict()) return null;
		// cached, rebuild here stalls a frame
		Verdict verdict = Verdict.of(Surveyor.GUIDE.cachedGuide(), Surveyor.GUIDE.cachedNumbers(), shaft.id(), shaft.corpses());
		if (verdict != null) return verdict.text();
		return Verdict.waiting(Surveyor.GUIDE.cachedGuide(), Surveyor.GUIDE.cachedNumbers(), shaft.id(), shaft.corpses()) ? Verdict.WAITING : null;
	}

	public void onEvent(ShaftEvent event) {
		title.onEvent(event, System.currentTimeMillis());
	}

	// chat w/ the title off too
	public void tick(Minecraft client) {
		EntryTitleSettings shown = settings.get();
		if (!shown.isShow() || !shown.showIn().chat() || client.player == null) return;
		String line = title.chat(System.currentTimeMillis());
		if (line != null) client.gui.hud.getChat().addClientSystemMessage(Component.literal(line));
	}

	public void render(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft client = Minecraft.getInstance();
		EntryTitleSettings shown = settings.get();
		if (!shown.isShow() || !shown.showIn().title() || client.gui.hud.isHidden()) return;
		// still counts down behind a screen
		long now = System.currentTimeMillis();
		LookAddon addon = LookAddonRegistry.find(Surveyor.SETTINGS.get().looks().look());
		EntryTitle.Text text = addon == null ? title.text(now, shown.seconds())
				: title.text(now, shown.seconds(), addon.entryFadeInMillis(), addon.entryFadeOutMillis());
		if (text == null || LiveHud.modScreenOpen()) return;
		Shaft shaft = title.currentShaft();
		if (addon != null && shaft != null
				&& addon.drawEntryTitle(new LookEntryContext(graphics, client.font, facts(shaft, shown), ShaftNames.defaults(),
						shaft.corpsesKnown(), now - shaft.enteredAt(), shown.isVerdict(), text.alpha()))) {
			return;
		}
		Box spot = Surveyor.HUD.layout().entryTitle;
		if (spot == null) {
			draw(graphics, client.font, text);
			return;
		}
		if (shown != exampleFor) {
			exampleFor = shown;
			example = example(shown, false);
		}
		drawAt(graphics, client.font, text, example, spot);
	}

	// settings preview, made up shaft. verdictOnly = the rest greyed
	public static EntryTitle.Text example(EntryTitleSettings shown, boolean verdictOnly) {
		EntryShaft shaft = EntryShaft.examples().getFirst();
		if (!shown.isVerdict()) shaft = shaft.withVerdict(null);
		EntryTemplate template = shown.template();
		EntryTemplate.Rendered rendered = template.render(HudData.EXAMPLE.withShaft(shaft, ShaftNames.defaults()));
		List<String> lines = new ArrayList<>();
		for (int i = 0; i < rendered.lines().size(); i++) {
			String line = rendered.lines().get(i);
			if (line == null) continue;
			boolean keep = !verdictOnly || template.lines().get(i).contains("{verdict");
			lines.add(keep ? line : dim(line));
		}
		String head = rendered.title() == null ? "" : verdictOnly ? dim(rendered.title()) : rendered.title();
		return new EntryTitle.Text(head, lines, 1);
	}

	private static String dim(String line) {
		return "§8" + ScreenParts.strip(line);
	}

	static void draw(GuiGraphicsExtractor graphics, Font font, EntryTitle.Text text) {
		draw(graphics, font, text, graphics.guiWidth() / 2f, graphics.guiHeight() / 2f, graphics.guiWidth() - 2 * SIDE_GAP, 1);
	}

	// size 1 = in game, settings preview draws it smaller
	public static void draw(GuiGraphicsExtractor graphics, Font font, EntryTitle.Text text, float centerX, float centerY, float room,
			float size) {
		int color = ARGB.white(text.alpha());
		float scale = fit(font.width(text.title()), room, TITLE_SCALE * size);
		drawLine(graphics, font, text.title(), centerX, centerY - (font.lineHeight + 1) * scale, scale, color);
		float y = centerY + 5 * size;
		for (String line : text.lines()) {
			float lineScale = fit(font.width(line), room, LINE_SCALE * size);
			drawLine(graphics, font, line, centerX, y, lineScale, color);
			y += (font.lineHeight + 2) * lineScale;
		}
	}

	// moved spot: title where the example's title is, lines down from it
	public static void drawAt(GuiGraphicsExtractor graphics, Font font, EntryTitle.Text text, EntryTitle.Text example, Box spot) {
		int screenWidth = graphics.guiWidth();
		int screenHeight = graphics.guiHeight();
		HudRenderer.Bounds at = bounds(font, example, spot, screenWidth, screenHeight);
		float room = room(screenWidth);
		float size = spot.scale;
		float half = width(font, text, room, size) / 2;
		float tall = textHeight(font, text, room, size);
		int margin = HudLayout.MARGIN;
		// wider or taller than the example: kept on screen, up first
		float centerX = Math.max(margin + half, Math.min(at.x() + at.width() / 2f, screenWidth - margin - half));
		float top = Math.max(margin, Math.min(at.y(), screenHeight - margin - tall));
		draw(graphics, font, text, centerX, top + titleRise(font, size), room, size);
	}

	// outline of the example, null spot = the middle like today
	public static HudRenderer.Bounds bounds(Font font, EntryTitle.Text example, Box spot, int screenWidth, int screenHeight) {
		float room = room(screenWidth);
		float size = spot == null ? 1 : spot.scale;
		// never 0 wide, else u cant grab it
		int w = Math.max(8, Math.round(width(font, example, room, size)));
		int h = Math.round(textHeight(font, example, room, size));
		if (spot == null) return new HudRenderer.Bounds(Math.round((screenWidth - w) / 2f), Math.round(screenHeight / 2f - titleRise(font, 1)), w, h);
		return new HudRenderer.Bounds(spot.anchorX.start(spot.offsetX, w, screenWidth), spot.anchorY.start(spot.offsetY, h, screenHeight), w, h);
	}

	private static float room(int screenWidth) {
		return screenWidth - 2 * SIDE_GAP;
	}

	// title top above centerY, unshrunk
	private static float titleRise(Font font, float size) {
		return (font.lineHeight + 1) * TITLE_SCALE * size;
	}

	// widest line as drawn
	private static float width(Font font, EntryTitle.Text text, float room, float size) {
		int titleWidth = font.width(text.title());
		float widest = titleWidth * fit(titleWidth, room, TITLE_SCALE * size);
		for (String line : text.lines()) {
			int lineWidth = font.width(line);
			widest = Math.max(widest, lineWidth * fit(lineWidth, room, LINE_SCALE * size));
		}
		return widest;
	}

	// title spot to the last texts bottom, same steps as draw()
	private static float textHeight(Font font, EntryTitle.Text text, float room, float size) {
		float rise = titleRise(font, size);
		if (text.lines().isEmpty()) {
			float scale = fit(font.width(text.title()), room, TITLE_SCALE * size);
			return rise - scale;
		}
		float y = 5 * size;
		float bottom = y;
		for (String line : text.lines()) {
			float lineScale = fit(font.width(line), room, LINE_SCALE * size);
			bottom = y + font.lineHeight * lineScale;
			y += (font.lineHeight + 2) * lineScale;
		}
		return rise + bottom;
	}

	// preview box height, title top to last line
	public static float height(Font font, EntryTitle.Text text, float size) {
		return (font.lineHeight + 1) * TITLE_SCALE * size + 5 * size + text.lines().size() * (font.lineHeight + 2) * LINE_SCALE * size;
	}

	private static float fit(int width, float room, float most) {
		return width <= 0 ? most : Math.min(most, room / width);
	}

	private static void drawLine(GuiGraphicsExtractor graphics, Font font, String line, float centerX, float y, float scale, int color) {
		graphics.pose().pushMatrix();
		try {
			graphics.pose().translate(centerX, y);
			graphics.pose().scale(scale, scale);
			graphics.text(font, line, -font.width(line) / 2, 0, color, true);
		} finally {
			graphics.pose().popMatrix();
		}
	}
}
