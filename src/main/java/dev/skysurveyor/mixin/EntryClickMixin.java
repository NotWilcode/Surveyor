package dev.skysurveyor.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.skysurveyor.Surveyor;
import dev.skysurveyor.util.Guard;

// hard rule exception (nick 2026-12-13): swallows a click on Enter Mineshaft in Glacite Mineshaft while the
// shaft cooldown runs, setting Block early entry, off by default. every other slot + menu untouched.
// require 0, any error = no cancel. sends nothing, only keeps vanilla from sending that one click
@Mixin(AbstractContainerScreen.class)
public abstract class EntryClickMixin {
	@Inject(method = "slotClicked", require = 0, cancellable = true, at = @At("HEAD"))
	private void skysurveyor$entryClick(Slot slot, int slotId, int button, ContainerInput input, CallbackInfo ci) {
		AbstractContainerScreen<?> self = (AbstractContainerScreen<?>) (Object) this;
		if (Guard.get("entry click", () -> Surveyor.ENTRY_COOLDOWN.onSlotClick(self, slot), () -> false)) ci.cancel();
	}
}
