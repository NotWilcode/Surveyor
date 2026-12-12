package dev.skysurveyor.mixin;

import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockChangedAckPacket;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.skysurveyor.Surveyor;
import dev.skysurveyor.util.Guard;

// read only, never cancels or edits a packet
// after ensureRunningOnSameThread (not HEAD) = once, on client thread
// sees chat before fabric events + chat hud. a cancelling HEAD inject elsewhere still hides it
// guarded, a throw = vanilla disconnects. chat required, rest require 0 so a moved target cant crash on join
@Mixin(value = ClientPacketListener.class, priority = 500)
public abstract class ClientPacketListenerMixin {
	private static final String ENSURE_THREAD =
			"Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V";

	@Inject(method = "handleSystemChat", at = @At(value = "INVOKE", target = ENSURE_THREAD, shift = At.Shift.AFTER))
	private void skysurveyor$onSystemChat(ClientboundSystemChatPacket packet, CallbackInfo ci) {
		Guard.run("recorder chat", () -> Surveyor.RECORDER.onGameMessage(packet.content(), packet.overlay()));
		Guard.run("chat", () -> Surveyor.TRACKER.onGameMessage(packet.content(), packet.overlay()));
	}

	@Inject(method = "setTitleText", require = 0, at = @At(value = "INVOKE", target = ENSURE_THREAD, shift = At.Shift.AFTER))
	private void skysurveyor$onTitle(ClientboundSetTitleTextPacket packet, CallbackInfo ci) {
		Guard.run("recorder title", () -> Surveyor.RECORDER.onTitle(packet.text(), false));
	}

	@Inject(method = "setSubtitleText", require = 0, at = @At(value = "INVOKE", target = ENSURE_THREAD, shift = At.Shift.AFTER))
	private void skysurveyor$onSubtitle(ClientboundSetSubtitleTextPacket packet, CallbackInfo ci) {
		Guard.run("recorder title", () -> Surveyor.RECORDER.onTitle(packet.text(), true));
	}

	// every server switch, even same dimension (keeps the old ClientLevel)
	@Inject(method = "handleLogin", require = 0, at = @At(value = "INVOKE", target = ENSURE_THREAD, shift = At.Shift.AFTER))
	private void skysurveyor$onLogin(ClientboundLoginPacket packet, CallbackInfo ci) {
		Guard.run("server change", () -> Surveyor.HUD.onServerChange());
	}

	@Inject(method = "handleRespawn", require = 0, at = @At(value = "INVOKE", target = ENSURE_THREAD, shift = At.Shift.AFTER))
	private void skysurveyor$onRespawn(ClientboundRespawnPacket packet, CallbackInfo ci) {
		Guard.run("server change", () -> Surveyor.HUD.onServerChange());
	}

	@Inject(method = "handleSoundEvent", require = 0, at = @At(value = "INVOKE", target = ENSURE_THREAD, shift = At.Shift.AFTER))
	private void skysurveyor$onSound(ClientboundSoundPacket packet, CallbackInfo ci) {
		Guard.run("recorder sound", () -> Surveyor.RECORDER.onSound(packet.getSound(), packet.getSource(), packet.getX(), packet.getY(),
				packet.getZ(), packet.getVolume(), packet.getPitch(), null));
		// where the server played it, ur client pos runs ahead when moving
		Guard.run("corpse ping", () -> Surveyor.CORPSES.onSound(packet.getSound(), packet.getPitch(), packet.getX(), packet.getY(), packet.getZ()));
	}

	@Inject(method = "handleSoundEntityEvent", require = 0, at = @At(value = "INVOKE", target = ENSURE_THREAD, shift = At.Shift.AFTER))
	private void skysurveyor$onEntitySound(ClientboundSoundEntityPacket packet, CallbackInfo ci) {
		Guard.run("recorder sound", () -> Surveyor.RECORDER.onSound(packet.getSound(), packet.getSource(), 0, 0, 0, packet.getVolume(),
				packet.getPitch(), packet.getId()));
		Guard.run("corpse ping", () -> Surveyor.CORPSES.onEntitySound(packet.getSound(), packet.getPitch(), packet.getId()));
	}

	// extra game logs only, near a portal
	@Inject(method = "handleParticleEvent", require = 0, at = @At(value = "INVOKE", target = ENSURE_THREAD, shift = At.Shift.AFTER))
	private void skysurveyor$onParticle(ClientboundLevelParticlesPacket packet, CallbackInfo ci) {
		Guard.run("recorder particle", () -> Surveyor.RECORDER.onParticle(packet.particle(), packet.x(), packet.y(), packet.z(),
        packet.count(), packet.xDist(), packet.yDist(), packet.zDist(),
        // 26.3 split the one speed into 3, the log keeps one number like the spread
        Math.max(packet.xMaxSpeed(), Math.max(packet.yMaxSpeed(), packet.zMaxSpeed()))));
	}

	@Inject(method = "handleBlockChangedAck", require = 0, at = @At(value = "INVOKE", target = ENSURE_THREAD, shift = At.Shift.AFTER))
	private void skysurveyor$onBlockAck(ClientboundBlockChangedAckPacket packet, CallbackInfo ci) {
		Guard.run("block ack", () -> Surveyor.HUD.onBlockAck(packet.sequence()));
	}
}
