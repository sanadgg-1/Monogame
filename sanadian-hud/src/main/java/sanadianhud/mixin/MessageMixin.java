package sanadianhud.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import sanadianhud.SanadianHud;

@Mixin(Minecraft.class)
abstract class MessageMixin {
	/** The narrator reads the message as it was. */
	@ModifyArg(method = "showDebugChat", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/ChatComponent;addClientSystemMessage(Lnet/minecraft/network/chat/Component;)V"))
	private Component sanadianhud$screenshot(Component message) {
		return SanadianHud.features().screenshots.withButtons(message);
	}
}
