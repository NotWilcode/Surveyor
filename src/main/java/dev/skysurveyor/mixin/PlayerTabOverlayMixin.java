package dev.skysurveyor.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import dev.skysurveyor.Surveyor;
import dev.skysurveyor.util.Guard;

// cosmetic (Nick 2026-11-28): only adds the badge to the name tab draws, nothing else changes.
// only the draw call, GameText + the recorder call getNameForDisplay themselves and never see it
@Mixin(PlayerTabOverlay.class)
public abstract class PlayerTabOverlayMixin {
	// require 0, no badge beats a crash. chains w/ other mods' wraps of the same call
	@ModifyExpressionValue(method = "extractRenderState", require = 0, at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/gui/components/PlayerTabOverlay;getNameForDisplay(Lnet/minecraft/client/multiplayer/PlayerInfo;)Lnet/minecraft/network/chat/Component;"))
	private Component skysurveyor$badge(Component name) {
		return Guard.get("tab badge", () -> Surveyor.BADGES.decorateTab(name), () -> name);
	}
}
