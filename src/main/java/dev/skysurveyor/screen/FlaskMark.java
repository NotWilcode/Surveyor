package dev.skysurveyor.screen;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.container.UIContainers;
import io.wispforest.owo.ui.core.Insets;
import io.wispforest.owo.ui.core.Sizing;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.PlayerSkinRenderCache;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3x2fStack;

import dev.skysurveyor.data.SkyblockHeads;
import dev.skysurveyor.journal.FlaskUse;
import dev.skysurveyor.util.Format;
import dev.skysurveyor.util.Guard;

// overview mark, Docs/suggestions-0.31-design.md 1 v2 A
final class FlaskMark {
	static final String ID = "FIESTA_FLASK";
	// display choice: half an item, 4 px off the time
	static final int SIZE = 8;
	static final int GAP = 4;
	static final int WIDTH = GAP + SIZE;
	private static final ItemSprite FALLBACK = ItemSprite.item("honey_bottle");

	// null = not made yet, EMPTY = cant (no skin, no world)
	private static ItemStack head;
	private static CompletableFuture<Optional<PlayerSkinRenderCache.RenderInfo>> skin;

	private FlaskMark() {
	}

	static FlowLayout of(FlaskUse use) {
		FlowLayout mark = UIContainers.horizontalFlow(Sizing.fixed(SIZE), Sizing.fixed(SIZE));
		mark.margins(Insets.left(GAP));
		mark.surface((graphics, c) -> draw(graphics, c.x(), c.y()));
		mark.tooltip(List.of(Component.literal("§6Fiesta Flask"), Component.literal("§7" + use.shafts() + " of " + use.known() + " shafts"),
				Component.literal("§7" + Format.duration(use.millis()) + " in shafts")));
		return mark;
	}

	private static void draw(GuiGraphicsExtractor graphics, int x, int y) {
		ItemStack stack = ready();
		if (stack == null) {
			FALLBACK.draw(graphics, x, y, SIZE);
			return;
		}
		Matrix3x2fStack pose = graphics.pose();
		pose.pushMatrix();
		pose.translate(x, y);
		pose.scale(SIZE / (float) ItemSprite.SIZE);
		graphics.item(stack, 0, 0);
		pose.popMatrix();
	}

	// head only once its skin is in, else the default skin would show. vanilla downloads it off thread
	private static ItemStack ready() {
		// stacks need a world (components bind on join), try again later
		if (head == null && Minecraft.getInstance().level == null) return null;
		if (head == null) head = Guard.get("flask head", FlaskMark::make, () -> ItemStack.EMPTY);
		if (head.isEmpty() || skin == null || !skin.isDone() || skin.isCompletedExceptionally()) return null;
		return skin.getNow(Optional.empty()).isPresent() ? head : null;
	}

	private static ItemStack make() {
		SkyblockHeads.Skin texture = SkyblockHeads.defaults().get(ID);
		if (texture == null) return ItemStack.EMPTY;
		ItemStack stack = ItemIcons.head(ID, texture.value(), texture.signature());
		skin = Minecraft.getInstance().playerSkinRenderCache().lookup(stack.get(DataComponents.PROFILE));
		return stack;
	}
}
