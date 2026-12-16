package dev.skysurveyor.screen;

import io.wispforest.owo.ui.core.Color;
import io.wispforest.owo.ui.core.OwoUIGraphics;
import net.minecraft.client.gui.Font;

import dev.skysurveyor.portal.PortalLabel;
import dev.skysurveyor.settings.PortalSettings;

// flat portal for the help pane + the panel on the title screen, made up spot. world one is LivePortal
final class PortalPreview {
	// display choices, mockup v2
	private static final int SKY = 0xFF2A3A48;
	private static final int GROUND = 0xFF3A3F45;
	// same spot as the world one, ~7 blocks off to the left
	private static final double DISTANCE = 7;
	private static final int CROSS = 0xC0FFFFFF;
	private static final String STAND = "§b[MVP§a+§b] You§a's Mineshaft Portal";
	private static final String CLICK = "§e§lClick to enter!";
	private static final float STAND_SCALE = 0.5f;

	private PortalPreview() {
	}

	static SettingsPreviews.Drawn of(PortalSettings settings, Font font, int width, int height) {
		return new SettingsPreviews.Drawn(width, height, (graphics, x, y) -> paint(graphics, font, settings, x, y, width, height));
	}

	static void paint(OwoUIGraphics graphics, Font font, PortalSettings s, int x, int y, int w, int h) {
		int horizon = y + h * 7 / 10;
		graphics.fill(x, y, x + w, horizon, SKY);
		graphics.fill(x, horizon, x + w, y + h, GROUND);
		int boxW = Math.max(8, h / 9);
		int boxH = boxW * 2;
		// lower left, so the line runs across
		int boxX = x + w / 4 - boxW / 2;
		int boxY = horizon - boxH + boxW / 2;
		int mid = boxX + boxW / 2;
		graphics.enableScissor(x, y, x + w, y + h);
		if (s.beam()) {
			int half = Math.max(1, boxW * 3 / 20);
			int top = Math.max(y, boxY - (int) Math.round(boxH / 2.0 * s.beamHeight()));
			graphics.fill(mid - half, top, mid + half + 1, boxY, s.beamArgb());
		}
		if (s.box()) {
			if ((s.fillArgb() >>> 24) > 0) graphics.fill(boxX, boxY, boxX + boxW, boxY + boxH, s.fillArgb());
			int stroke = 0xFF000000 | s.boxRgb();
			int t = s.boxWidth();
			graphics.fill(boxX - t / 2, boxY - t / 2, boxX + boxW + (t + 1) / 2, boxY + (t + 1) / 2, stroke);
			graphics.fill(boxX - t / 2, boxY + boxH - t / 2, boxX + boxW + (t + 1) / 2, boxY + boxH + (t + 1) / 2, stroke);
			graphics.fill(boxX - t / 2, boxY, boxX + (t + 1) / 2, boxY + boxH, stroke);
			graphics.fill(boxX + boxW - t / 2, boxY, boxX + boxW + (t + 1) / 2, boxY + boxH, stroke);
		}
		// crosshair, the line starts just under it like in game
		int cx = x + w / 2;
		int cy = y + h / 2;
		// about vanillas size
		int arm = Math.clamp(h / 80, 2, 5);
		graphics.fill(cx - arm, cy, cx + arm + 1, cy + 1, CROSS);
		graphics.fill(cx, cy - arm, cx + 1, cy + arm + 1, CROSS);
		if (s.line()) line(graphics, s, cx, cy + 2 * arm, mid, boxY + boxH / 2);
		// the two stand names, like in game
		int nameY = boxY - 2 - Math.round(2 * (font.lineHeight + 1) * STAND_SCALE);
		small(graphics, font, STAND, mid, nameY);
		small(graphics, font, CLICK, mid, nameY + Math.round((font.lineHeight + 1) * STAND_SCALE));
		if (s.label()) {
			String text = PortalLabel.text(s.labelText(), DISTANCE, "You", 3_000, 27_000L, 12_000L);
			float scale = s.labelSize().scale;
			int tw = font.width(text);
			float labelBottom = nameY - 2;
			float labelTop = labelBottom - font.lineHeight * scale;
			graphics.pose().pushMatrix();
			graphics.pose().translate(mid, labelTop);
			graphics.pose().scale(scale, scale);
			if ((s.backingArgb() >>> 24) > 0) graphics.fill(-tw / 2 - 2, -1, tw - tw / 2 + 2, font.lineHeight, s.backingArgb());
			graphics.text(font, text, -tw / 2, 0, 0xFFFFFFFF, false);
			graphics.pose().popMatrix();
		}
		graphics.disableScissor();
	}

	private static void small(OwoUIGraphics graphics, Font font, String text, int mid, int y) {
		graphics.pose().pushMatrix();
		graphics.pose().translate(mid, y);
		graphics.pose().scale(STAND_SCALE, STAND_SCALE);
		graphics.text(font, text, -font.width(text) / 2, 0, 0xFFFFFFFF, false);
		graphics.pose().popMatrix();
	}

	// dashes in gui px, display choice
	private static void line(OwoUIGraphics graphics, PortalSettings s, int x1, int y1, int x2, int y2) {
		Color color = Color.ofArgb(s.lineArgb());
		double length = Math.hypot(x2 - x1, y2 - y1);
		if (length < 1) return;
		double on = switch (s.lineStyle()) {
			case SOLID -> length;
			case DASHED -> 8;
			case DOTTED -> 2;
		};
		double off = s.lineStyle() == PortalSettings.LineStyle.SOLID ? 0 : 5;
		for (double at = 0; at < length; at += on + off) {
			double end = Math.min(length, at + on);
			graphics.drawLine((int) Math.round(x1 + (x2 - x1) * at / length), (int) Math.round(y1 + (y2 - y1) * at / length),
					(int) Math.round(x1 + (x2 - x1) * end / length), (int) Math.round(y1 + (y2 - y1) * end / length), s.lineWidth(), color);
		}
	}
}
