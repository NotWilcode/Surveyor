package dev.skysurveyor.screen;

import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.container.UIContainers;
import io.wispforest.owo.ui.core.Sizing;
import io.wispforest.owo.ui.core.UIComponent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fStack;

// plain sprites from the atlas, no ItemStack (title screen)
public final class ItemSprite {
	public static final int SIZE = 16;
	public static final ItemSprite COMPASS = item("compass_16");
	public static final ItemSprite GOLDEN_PICKAXE = item("golden_pickaxe");
	public static final ItemSprite EMERALD = item("emerald");
	public static final ItemSprite ARMOR_STAND = item("armor_stand");
	public static final ItemSprite SPYGLASS = item("spyglass");
	public static final ItemSprite UPGRADE = item("netherite_upgrade_smithing_template");
	public static final ItemSprite COMMAND_BLOCK = cube("command_block_side", "command_block_front", "command_block_side");

	// block item in a slot: top, front right, side left. gui transform 30/225, scale 0.625 (block.json)
	// texel (a,b) -> slot px, {m00, m01, m10, m11, m20, m21}
	private static final float[] TOP = {-0.44194f, 0.22097f, -0.44194f, -0.22097f, 15.0711f, 3.6699f};
	// north face, no uv rotation
	private static final float[] FRONT = {0.44194f, -0.22097f, 0f, 0.54127f, 8f, 7.2054f};
	// east face, uv rotated 90 (cube_directional)
	private static final float[] SIDE = {0f, 0.54127f, -0.44194f, -0.22097f, 8f, 7.2054f};
	// measured off the game's own item render: 1.0, 0.40, 0.65
	private static final int TOP_SHADE = 0xFFFFFFFF;
	private static final int FRONT_SHADE = 0xFF666666;
	private static final int SIDE_SHADE = 0xFFA6A6A6;

	private final Identifier flat;
	private final Identifier top;
	private final Identifier front;
	private final Identifier side;

	private ItemSprite(Identifier flat, Identifier top, Identifier front, Identifier side) {
		this.flat = flat;
		this.top = top;
		this.front = front;
		this.side = side;
	}

	public static ItemSprite item(String name) {
		return new ItemSprite(Identifier.withDefaultNamespace("item/" + name), null, null, null);
	}

	private static ItemSprite cube(String top, String front, String side) {
		return new ItemSprite(null, block(top), block(front), block(side));
	}

	private static Identifier block(String name) {
		return Identifier.withDefaultNamespace("block/" + name);
	}

	// looked up per draw, a pack reload swaps the atlas. unknown id = missing texture
	public void draw(GuiGraphicsExtractor graphics, int x, int y, int size) {
		if (flat != null) {
			graphics.blitSprite(RenderPipelines.GUI_TEXTURED, sprite(AtlasIds.ITEMS, flat), x, y, size, size);
			return;
		}
		face(graphics, top, TOP, TOP_SHADE, x, y, size);
		face(graphics, front, FRONT, FRONT_SHADE, x, y, size);
		face(graphics, side, SIDE, SIDE_SHADE, x, y, size);
	}

	private static void face(GuiGraphicsExtractor graphics, Identifier id, float[] m, int shade, int x, int y, int size) {
		Matrix3x2fStack pose = graphics.pose();
		pose.pushMatrix();
		pose.translate(x, y);
		pose.scale(size / (float) SIZE);
		pose.mul(new Matrix3x2f(m[0], m[1], m[2], m[3], m[4], m[5]));
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, sprite(AtlasIds.BLOCKS, id), 0, 0, SIZE, SIZE, shade);
		pose.popMatrix();
	}

	private static TextureAtlasSprite sprite(Identifier atlas, Identifier id) {
		return Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(atlas).getSprite(id);
	}

	public UIComponent component() {
		FlowLayout box = UIContainers.horizontalFlow(Sizing.fixed(SIZE), Sizing.fixed(SIZE));
		box.surface((graphics, c) -> draw(graphics, c.x(), c.y(), SIZE));
		return box;
	}
}
