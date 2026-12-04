package dev.skysurveyor.mixin;

import com.llamalad7.mixinextras.injector.ModifyReceiver;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import dev.skysurveyor.Surveyor;
import dev.skysurveyor.util.Guard;

// cosmetic (Nick 2026-11-28): only adds the badge to the chat line drawn, nothing else changes.
// only the copy split into drawn lines, the stored message + every chat listener keep the line as it came
@Mixin(ChatComponent.class)
public abstract class ChatComponentMixin {
	// require 0, no badge beats a crash. chains w/ other mods' wraps of the same call
	@ModifyReceiver(method = "addMessageToDisplayQueue", require = 0, at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/multiplayer/chat/GuiMessage;splitLines(Lnet/minecraft/client/gui/Font;I)Ljava/util/List;"))
	private GuiMessage skysurveyor$badge(GuiMessage message, Font font, int width) {
		// server lines only, like the old game msg hook
		if (message.source() != GuiMessageSource.SYSTEM_SERVER) return message;
		return Guard.get("chat badge", () -> {
			Component out = Surveyor.BADGES.decorate(message.content());
			return out == message.content() ? message
					: new GuiMessage(message.addedTime(), out, message.signature(), message.source(), message.tag());
		}, () -> message);
	}
}
