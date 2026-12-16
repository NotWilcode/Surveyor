package dev.skysurveyor.screen;

import java.util.function.Consumer;

import io.wispforest.owo.ui.component.ButtonComponent;
import io.wispforest.owo.ui.core.Sizing;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.WidgetSprites;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

// vanilla sprites so packs apply, owo has own copy
public class PackButton extends ButtonComponent {
	static final WidgetSprites SPRITES = new WidgetSprites(Identifier.withDefaultNamespace("widget/button"),
			Identifier.withDefaultNamespace("widget/button_disabled"), Identifier.withDefaultNamespace("widget/button_highlighted"));

	public static final ButtonComponent.Renderer RENDERER = tinted(-1);
	// a bit of red: the player has something to do there (nick 12-15). display choice
	public static final ButtonComponent.Renderer ALERT = tinted(0xFFFF7A6E);

	// hovered check: else focus sticks after a click
	private static ButtonComponent.Renderer tinted(int colour) {
		return (graphics, b, delta) -> graphics.blitSprite(RenderPipelines.GUI_TEXTURED,
				SPRITES.get(b.active, b.isHovered() || b.isFocused() && Minecraft.getInstance().getLastInputType().isKeyboard()), b.getX(), b.getY(),
				b.getWidth(), b.getHeight(), colour);
	}

	public PackButton(Component text, Consumer<ButtonComponent> onPress) {
		super(text, onPress);
		renderer(RENDERER);
	}

	public static ButtonComponent button(Component text, Consumer<ButtonComponent> onPress) {
		return new PackButton(text, onPress);
	}

	// text width + pad wide, 16 high
	public static ButtonComponent sized(String text, int pad, Consumer<ButtonComponent> onPress) {
		return sized(button(Component.literal(text), onPress), text, pad);
	}

	// a mouse click only. focus stays after a click, so enter or space would press it again
	public static ButtonComponent clickOnly(String text, int pad, Consumer<ButtonComponent> onPress) {
		return sized(new PackButton(Component.literal(text), onPress) {
			@Override
			public boolean keyPressed(KeyEvent event) {
				return false;
			}
		}, text, pad);
	}

	private static ButtonComponent sized(ButtonComponent button, String text, int pad) {
		button.horizontalSizing(Sizing.fixed(Minecraft.getInstance().font.width(text) + pad));
		button.verticalSizing(Sizing.fixed(16));
		return button;
	}
}
