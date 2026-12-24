package sanadianhud.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Style;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sanadianhud.SanadianHud;

@Mixin(ChatScreen.class)
abstract class ChatScreenMixin {
	@Inject(method = "handleComponentClicked", at = @At("HEAD"), cancellable = true)
	private void sanadianhud$button(Style clicked, boolean insertion, CallbackInfoReturnable<Boolean> info) {
		if (!insertion && SanadianHud.features().screenshots.click(clicked.getClickEvent())) info.setReturnValue(true);
	}

	@Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
	private void sanadianhud$copy(MouseButtonEvent event, boolean doubleClick, CallbackInfoReturnable<Boolean> info) {
		if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT && SanadianHud.chat().copy(event.x(), event.y())) info.setReturnValue(true);
	}

	@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void sanadianhud$copied(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta, CallbackInfo info) {
		SanadianHud.chat().drawCopied(graphics);
	}
}
