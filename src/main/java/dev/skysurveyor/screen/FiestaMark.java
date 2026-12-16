package dev.skysurveyor.screen;

import java.util.List;

import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.container.UIContainers;
import io.wispforest.owo.ui.core.Insets;
import io.wispforest.owo.ui.core.Sizing;
import net.minecraft.network.chat.Component;

import dev.skysurveyor.journal.FiestaUse;

// overview mark next to the flask, same size
final class FiestaMark {
	// display choice
	private static final ItemSprite ROCKET = ItemSprite.item("firework_rocket");

	private FiestaMark() {
	}

	static FlowLayout of(FiestaUse use) {
		FlowLayout mark = UIContainers.horizontalFlow(Sizing.fixed(FlaskMark.SIZE), Sizing.fixed(FlaskMark.SIZE));
		mark.margins(Insets.left(FlaskMark.GAP));
		mark.surface((graphics, c) -> ROCKET.draw(graphics, c.x(), c.y(), FlaskMark.SIZE));
		mark.tooltip(List.of(Component.literal("§6Mining Fiesta"), Component.literal("§7" + use.shafts() + " of " + use.known() + " shafts")));
		return mark;
	}
}
