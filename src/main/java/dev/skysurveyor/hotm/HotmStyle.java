package dev.skysurveyor.hotm;

import net.minecraft.client.gui.GuiGraphicsExtractor;

import dev.skysurveyor.Surveyor;
import dev.skysurveyor.settings.LooksSettings;

final class HotmStyle {
	private HotmStyle() {}

	static void panel(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
		if (!HotmData.INSTANCE.isBordered()) {
			graphics.fill(x, y, x + width, y + height, 0xFF000000);
			graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, 0xF0181820);
			return;
		}
		LooksSettings settings = Surveyor.SETTINGS.get().looks().withLook(LooksSettings.Look.ON).withHud(true);
		int innerWidth = Math.max(1, width - 6);
		int innerHeight = Math.max(1, height - 32);
		Surveyor.LOOKS.preview(graphics, settings, new int[][] {{x + 3, y + 26, innerWidth, innerHeight}});
	}
}
