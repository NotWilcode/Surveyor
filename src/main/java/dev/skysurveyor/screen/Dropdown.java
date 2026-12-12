package dev.skysurveyor.screen;

import java.util.Objects;
import java.util.function.Supplier;

import com.mojang.blaze3d.platform.InputConstants;
import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.container.UIContainers;
import io.wispforest.owo.ui.core.Insets;
import io.wispforest.owo.ui.core.Positioning;
import io.wispforest.owo.ui.core.Sizing;
import io.wispforest.owo.ui.core.UIComponent;
import io.wispforest.owo.ui.core.VerticalAlignment;
import net.minecraft.client.gui.Font;

// guide, settings + pb dropdowns
final class Dropdown {
	static final int ITEM = 12;
	static final String ARROW = " §7▾";
	static final String DEFAULT_TAG = " §8(default)";

	private Dropdown() {
	}

	// one per screen: whats open, where, and how it closes
	static final class Open {
		// what is open (a row, "gems", "value"), null = none
		private Object key;
		private Anchor anchor;
		// remade on every attach, the screen may have rebuilt
		private Supplier<UIComponent> list;
		private FlowLayout root;
		private int width;
		private int height;
		private UIComponent catcher;
		private UIComponent shown;

		boolean isOpen() {
			return key != null;
		}

		// null = none
		Object key() {
			return key;
		}

		boolean isOpen(Object which) {
			return key != null && key.equals(which);
		}

		// same one again closes it
		void toggle(Object which, UIComponent button, Supplier<UIComponent> list) {
			boolean same = isOpen(which);
			close();
			if (same) return;
			key = Objects.requireNonNull(which);
			anchor = Anchor.of(button);
			this.list = list;
			show();
		}

		// after every screen build, puts an open list back on top. width + height = the screen
		void attach(FlowLayout root, int width, int height) {
			this.root = root;
			this.width = width;
			this.height = height;
			catcher = null;
			shown = null;
			show();
		}

		private void show() {
			if (key == null || root == null) return;
			// over everything, so nothing under the list lights up. clicks go thru click()
			Insets pad = root.padding().get();
			FlowLayout cover = UIContainers.horizontalFlow(Sizing.fixed(width), Sizing.fixed(height));
			cover.positioning(Positioning.absolute(-pad.left(), -pad.top()));
			cover.mouseDown().subscribe((event, doubleClick) -> close());
			catcher = cover;
			shown = list.get();
			root.child(catcher);
			root.child(shown);
		}

		// same one made again, f.e. after a pick that keeps it open
		void refresh() {
			if (key == null || root == null || shown == null) return;
			root.removeChild(shown);
			shown = list.get();
			root.child(shown);
		}

		// false = wasnt open
		boolean close() {
			if (key == null) return false;
			if (root != null) {
				if (catcher != null) root.removeChild(catcher);
				if (shown != null) root.removeChild(shown);
			}
			key = null;
			anchor = null;
			list = null;
			catcher = null;
			shown = null;
			return true;
		}

		boolean over(double x, double y) {
			return shown != null && shown.isInBoundingBox(x, y);
		}

		// click outside = only closes, so a stray click changes nothing
		// its own button too, a tall list can sit over it (alpha.26)
		boolean click(double x, double y) {
			if (key == null || over(x, y) && !anchor.contains(x, y)) return false;
			close();
			return true;
		}

		// closes, the scroll still goes on
		void scroll(double x, double y) {
			if (key != null && !over(x, y)) close();
		}
	}

	// kept past a rebuild, the button is a new one then
	record Anchor(int x, int y, int width, int height) {
		static Anchor of(UIComponent c) {
			return new Anchor(c.x(), c.y(), c.width(), c.height());
		}

		boolean contains(double px, double py) {
			return px >= x && px < x + width && py >= y && py < y + height;
		}
	}

	// widest label + arrow, so the button doesnt jump
	static int buttonWidth(Font font, Iterable<String> labels, int pad) {
		int widest = 0;
		for (String label : labels) widest = Math.max(widest, font.width(label + ARROW));
		return widest + pad;
	}

	// picked = yellow, colour = the rest
	static String itemText(String label, boolean picked, boolean isDefault, String colour) {
		return (picked ? "§e" : colour) + label + (isDefault ? DEFAULT_TAG : "");
	}

	static String itemText(String label, boolean picked, boolean isDefault) {
		return itemText(label, picked, isDefault, "§f");
	}

	// widest label + item padding
	static int width(int min, Font font, Iterable<String> labels) {
		int width = min;
		for (String label : labels) width = Math.max(width, font.width(label) + 12);
		return width;
	}

	static FlowLayout item(Sizing width, int height, String text, Runnable action) {
		FlowLayout item = new HoverFlow(width, Sizing.fixed(height), HoverFlow.SMALL);
		item.padding(Insets.horizontal(5));
		item.verticalAlignment(VerticalAlignment.CENTER);
		item.child(ScreenParts.label(text));
		item.mouseDown().subscribe((event, doubleClick) -> {
			// left only, like chips and rows
			if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) return false;
			action.run();
			return true;
		});
		return item;
	}

	static FlowLayout panel(UIComponent list) {
		FlowLayout panel = UIContainers.verticalFlow(Sizing.content(), Sizing.content());
		panel.surface(JournalScreen.OVERLAY);
		panel.padding(Insets.of(2));
		panel.child(list);
		return panel;
	}

	// under the button, above if no room, else on the bottom edge. right edges line up
	// pad = root's padding, absolute is inside it
	static FlowLayout under(UIComponent list, int items, int listWidth, Anchor anchor, int screenHeight, int pad) {
		int listHeight = items * ITEM + 4;
		int top = anchor.y() + anchor.height();
		if (top + listHeight > screenHeight - pad) {
			top = anchor.y() - listHeight >= pad ? anchor.y() - listHeight : Math.max(pad, screenHeight - pad - listHeight);
		}
		int left = Math.max(pad, anchor.x() + anchor.width() - listWidth - 4);
		FlowLayout panel = panel(list);
		panel.positioning(Positioning.absolute(left - pad, top - pad));
		return panel;
	}
}
