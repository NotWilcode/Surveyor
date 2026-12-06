package dev.skysurveyor.mixin;

import com.llamalad7.mixinextras.injector.ModifyReceiver;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import dev.skysurveyor.Surveyor;
import dev.skysurveyor.util.Guard;

// cosmetic (Nick 2026-11-28): only adds the badge to the chat line drawn, nothing else changes.
// only the copy split into drawn lines, the stored message + every chat listener keep the line as it came
@Mixin(ChatComponent.class)
public abstract class ChatComponentMixin {
	// last line in + its badged copy, so the two hooks below decorate once. client thread
	@Unique private GuiMessage skysurveyor$in;
	@Unique private GuiMessage skysurveyor$out;

	// the param too, right b4 the split: better hypixel chat reads it + never calls the split on hypixel.
	// not at HEAD, enhanced chat keys its lines by the original object there. require 0, no badge beats a crash
	@ModifyVariable(method = "addMessageToDisplayQueue", argsOnly = true, require = 0, at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/multiplayer/chat/GuiMessage;splitLines(Lnet/minecraft/client/gui/Font;I)Ljava/util/List;"))
	private GuiMessage skysurveyor$badgeParam(GuiMessage message) {
		return skysurveyor$badged(message);
	}

	// receiver was loaded b4 the param changed
	@ModifyReceiver(method = "addMessageToDisplayQueue", require = 0, at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/multiplayer/chat/GuiMessage;splitLines(Lnet/minecraft/client/gui/Font;I)Ljava/util/List;"))
	private GuiMessage skysurveyor$badge(GuiMessage message, Font font, int width) {
		return skysurveyor$badged(message);
	}

	@Unique private GuiMessage skysurveyor$badged(GuiMessage message) {
		if (message == skysurveyor$out) return message;
		if (message == skysurveyor$in) return skysurveyor$out;
		// server lines only, like the old game msg hook
		if (message.source() != GuiMessageSource.SYSTEM_SERVER) return message;
		GuiMessage out = Guard.get("chat badge", () -> {
			Component badged = Surveyor.BADGES.decorate(message.content());
			return badged == message.content() ? message
					: new GuiMessage(message.addedTime(), badged, message.signature(), message.source(), message.tag());
		}, () -> message);
		skysurveyor$in = message;
		skysurveyor$out = out;
		return out;
	}
}
