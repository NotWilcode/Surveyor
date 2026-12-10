package dev.skysurveyor.hotm;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.resources.Identifier;

public final class HotmClient {
	public static final String MOD_ID = "hotm";

	private static KeyMapping openKey;
	private static KeyMapping overlayKey;

	private HotmClient() {}

	public static void initialize() {
		HotmData.INSTANCE.load();

		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
		openKey = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.hotm.open", InputConstants.KEY_H, category));

		overlayKey = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.hotm.overlay", InputConstants.KEY_O, category));

		// Guide overlay: draw the draft on top of the real Hypixel Heart of the Mountain menu.
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
			if (screen instanceof AbstractContainerScreen<?>) {
				org.slf4j.LoggerFactory.getLogger(MOD_ID).info("Container screen opened: '{}'", screen.getTitle().getString());
			}
			if (screen instanceof AbstractContainerScreen<?> container && GuideOverlay.isHotmScreen(screen)) {
				GuideOverlay.attached(screen);
				ScreenEvents.afterExtract(screen).register((s, graphics, mouseX, mouseY, tickProgress) ->
						GuideOverlay.draw(container, graphics, mouseX, mouseY));
				ScreenKeyboardEvents.afterKeyPress(screen).register((s, event) -> {
					if (overlayKey.matches(event)) GuideOverlay.toggle();
					if (event.key() == InputConstants.KEY_LEFT) GuideOverlay.previousStep();
					if (event.key() == InputConstants.KEY_RIGHT) {
						GuideOverlay.nextStep(GuideOverlay.planSize());
					}
				});
				ScreenMouseEvents.afterMouseClick(screen).register((s, event, doubleClick) -> {
					if (event.button() == 0) GuideOverlay.handleMouseClick(container, event.x(), event.y());
					return false;
				});
			}
		});

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (openKey.consumeClick()) {
				Minecraft mc = Minecraft.getInstance();
				if (mc.gui.screen() == null) {
					mc.gui.setScreen(new HotmScreen());
				}
			}
		});
	}
}
