package dev.slayer.client.mixin;

import dev.slayer.client.module.Modules;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

/** Chat Timestamps: puts [HH:mm] in front of every chat message. */
@Mixin(ChatComponent.class)
public class ChatComponentMixin {
	private static final DateTimeFormatter SLAYER_TIME = DateTimeFormatter.ofPattern("HH:mm");

	@ModifyVariable(method = "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/multiplayer/chat/GuiMessageSource;Lnet/minecraft/client/multiplayer/chat/GuiMessageTag;)V",
			at = @At("HEAD"), argsOnly = true, require = 0)
	private Component slayer$timestamp(Component message) {
		if (!Modules.CHAT_TIMESTAMPS.isEnabled()) return message;
		return Component.literal("§5[" + LocalTime.now().format(SLAYER_TIME) + "] §r").append(message);
	}
}
