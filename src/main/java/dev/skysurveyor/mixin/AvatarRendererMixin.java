package dev.skysurveyor.mixin;

import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.skysurveyor.Surveyor;
import dev.skysurveyor.util.Guard;

// cosmetic (Nick 2026-11-28): only adds the badge to the nametag vanilla already shows, nothing else changes.
// fresh render state every frame + nameTag reset when hidden, so it never stacks
@Mixin(AvatarRenderer.class)
public abstract class AvatarRendererMixin {
	// require 0, no badge beats a crash. full descriptor, the bridges take Entity/LivingEntity
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
			at = @At("TAIL"), require = 0)
	private void skysurveyor$badge(Avatar entity, AvatarRenderState state, float partialTick, CallbackInfo ci) {
		// mannequins are avatars too, players only
		if (!(entity instanceof Player player)) return;
		Guard.run("nametag badge", () -> state.nameTag = Surveyor.BADGES.decorateNametag(state.nameTag, player.getUUID(),
				player.getGameProfile().name()));
	}
}
