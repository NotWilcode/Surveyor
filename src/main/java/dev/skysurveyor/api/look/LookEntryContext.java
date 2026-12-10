package dev.skysurveyor.api.look;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import dev.skysurveyor.data.ShaftNames;
import dev.skysurveyor.hud.EntryShaft;

public record LookEntryContext(GuiGraphicsExtractor graphics, Font font, EntryShaft shaft, ShaftNames names, boolean corpsesKnown,
		long elapsedMillis, boolean verdictEnabled, float alpha) {
}
