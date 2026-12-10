package dev.skysurveyor.hotm;

import java.util.EnumMap;
import java.util.Map;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** The vanilla item icons used in the GUI, drawn as real ItemStacks and scaled to fit the slot. */
final class Icons {
	enum Kind { COAL, EMERALD, DIAMOND, COAL_BLOCK, REDSTONE_BLOCK, EMERALD_BLOCK, REDSTONE, BARRIER, EXPORT, IMPORT }

	private static final Map<Kind, ItemStack> STACKS = new EnumMap<>(Kind.class);

	private Icons() {}

	private static ItemStack stack(Kind kind) {
		return STACKS.computeIfAbsent(kind, k -> new ItemStack(switch (k) {
			case COAL -> Items.COAL;
			case EMERALD -> Items.EMERALD;
			case DIAMOND -> Items.DIAMOND;
			case COAL_BLOCK -> Items.COAL_BLOCK;
			case REDSTONE_BLOCK -> Items.REDSTONE_BLOCK;
			case EMERALD_BLOCK -> Items.EMERALD_BLOCK;
			case REDSTONE -> Items.REDSTONE;
			case BARRIER -> Items.BARRIER;
			case EXPORT -> Items.WRITABLE_BOOK;
			case IMPORT -> Items.BOOK;
		}));
	}

	/** x, y = top-left of the slot, size = slot size. Items are 16x16, so larger slots scale the icon up. */
	static void draw(GuiGraphicsExtractor g, Kind kind, int x, int y, int size) {
		float k = (size - 4) / 16f;
		if (Math.abs(k - 1f) < 0.06f) {
			g.item(stack(kind), x + (size - 16) / 2, y + (size - 16) / 2);
			return;
		}
		float off = (size - 16 * k) / 2f;
		g.pose().pushMatrix();
		g.pose().translate(x + off, y + off);
		g.pose().scale(k, k);
		g.item(stack(kind), 0, 0);
		g.pose().popMatrix();
	}
}
