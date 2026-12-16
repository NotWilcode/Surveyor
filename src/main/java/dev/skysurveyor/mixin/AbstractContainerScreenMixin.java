package dev.skysurveyor.mixin;

import java.util.List;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import dev.skysurveyor.Surveyor;
import dev.skysurveyor.util.Guard;

// cosmetic (Nick 2026-11-28): only adds the badge to the menu tooltip drawn, nothing else changes.
// a copy of the lines, getTooltipLines + other mods' lore readers never see it
@Mixin(AbstractContainerScreen.class)
public abstract class AbstractContainerScreenMixin {
	// require 0, no badge beats a crash. chains w/ other mods' wraps of the same call
	@ModifyExpressionValue(method = "extractTooltip", require = 0, at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/gui/screens/inventory/AbstractContainerScreen;getTooltipFromContainerItem(Lnet/minecraft/world/item/ItemStack;)Ljava/util/List;"))
	private List<Component> skysurveyor$badge(List<Component> lines) {
		return Guard.get("menu badge", () -> Surveyor.BADGES.decorateLore(lines), () -> lines);
	}
}
