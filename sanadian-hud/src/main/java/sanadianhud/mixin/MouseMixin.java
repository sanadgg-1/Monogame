package sanadianhud.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sanadianhud.element.Keys;

@Mixin(MouseHandler.class)
abstract class MouseMixin {
	@Inject(method = "onButton", at = @At("HEAD"))
	private void sanadianhud$count(long window, MouseButtonInfo button, int action, CallbackInfo info) {
		if (action != InputConstants.PRESS || Minecraft.getInstance().gui.screen() != null) return;
		if (button.button() == InputConstants.MOUSE_BUTTON_LEFT) Keys.onClick(true);
		else if (button.button() == InputConstants.MOUSE_BUTTON_RIGHT) Keys.onClick(false);
	}
}
