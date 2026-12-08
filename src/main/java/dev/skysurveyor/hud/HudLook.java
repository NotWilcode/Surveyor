package dev.skysurveyor.hud;

import java.util.List;

import net.minecraft.client.gui.GuiGraphicsExtractor;

import dev.skysurveyor.hud.HudLayout.Box;

// a look that draws box backgrounds instead of Dark or Frame. client thread
public interface HudLook {
	HudLook NONE = new HudLook() {
		public int[] room(Box box) {
			return null;
		}

		public void paint(GuiGraphicsExtractor graphics, List<Drawn> boxes, Drawn only, boolean moving) {
		}
	};

	// w + h unscaled, rim included
	record Drawn(Box box, HudRenderer.Bounds bounds, int width, int height) {
	}

	// left, top, right, bottom past the padding. null = box keeps its own background
	int[] room(Box box);

	// all shown boxes, before any text. only = draw just that one (editor), null = all
	// moving = the snowman, off in the editor
	void paint(GuiGraphicsExtractor graphics, List<Drawn> boxes, Drawn only, boolean moving);

	// goes up when room() may answer differently, boxes get measured again
	default int version() {
		return 0;
	}
}
