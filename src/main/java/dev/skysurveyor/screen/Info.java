package dev.skysurveyor.screen;

import io.wispforest.owo.ui.component.UIComponents;
import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.container.UIContainers;
import io.wispforest.owo.ui.core.Sizing;
import net.minecraft.resources.Identifier;

// the i next to a heading, the caller shows the details on click (Nick 12-08: no hint lines)
final class Info {
	private static final Identifier ICON = Identifier.fromNamespaceAndPath("skysurveyor", "textures/gui/info_icon.png");
	private static final Identifier ICON_ON = Identifier.fromNamespaceAndPath("skysurveyor", "textures/gui/info_on_icon.png");
	static final int SIZE = 8;

	private Info() {
	}

	// open = yellow, so is hover. caller does what a click shows
	static Icon icon(boolean open, Runnable click) {
		Icon icon = new Icon(open);
		icon.holder.mouseEnter().subscribe(() -> {
			icon.hover = true;
			icon.paint();
		});
		icon.holder.mouseLeave().subscribe(() -> {
			icon.hover = false;
			icon.paint();
		});
		ScreenParts.clickable(icon.holder, "info icon", click);
		return icon;
	}

	static final class Icon {
		final FlowLayout holder = UIContainers.horizontalFlow(Sizing.fixed(SIZE), Sizing.fixed(SIZE));
		private boolean open;
		private boolean hover;

		private Icon(boolean open) {
			this.open = open;
			paint();
		}

		void open(boolean value) {
			open = value;
			paint();
		}

		private void paint() {
			swap(holder, open || hover);
		}
	}

	private static void swap(FlowLayout holder, boolean on) {
		holder.clearChildren();
		holder.child(UIComponents.texture(on ? ICON_ON : ICON, 0, 0, SIZE, SIZE, SIZE, SIZE).blend(true));
	}
}
