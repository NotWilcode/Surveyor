package dev.skysurveyor.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

// read only, where the chest sits for the menu guide panel + the cooldown cover
@Mixin(AbstractContainerScreen.class)
public interface AbstractContainerScreenAccessor {
	@Accessor("leftPos")
	int skysurveyor$getLeftPos();

	@Accessor("topPos")
	int skysurveyor$getTopPos();

	@Accessor("imageWidth")
	int skysurveyor$getImageWidth();
}
