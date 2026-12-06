package dev.skysurveyor.gametest.mixin;

import java.util.List;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import dev.skysurveyor.gametest.OtherChatSeen;

// stand in for better hypixel chat 0.3.2: wraps the same call at default priority, reads the methods param
@Mixin(ChatComponent.class)
public abstract class OtherChatModMixin {
	@WrapOperation(method = "addMessageToDisplayQueue", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/multiplayer/chat/GuiMessage;splitLines(Lnet/minecraft/client/gui/Font;I)Ljava/util/List;"))
	private List<FormattedCharSequence> skysurveyorGametest$read(GuiMessage message, Font font, int width, Operation<List<FormattedCharSequence>> original,
			@Local(argsOnly = true) GuiMessage param) {
		// bhc reads the methods own param, not the receiver
		OtherChatSeen.last = param.content().getString();
		return original.call(message, font, width);
	}
}
