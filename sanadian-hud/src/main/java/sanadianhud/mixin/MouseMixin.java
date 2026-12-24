package sanadianhud.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sanadianhud.SanadianHud;
import sanadianhud.element.Keys;

@Mixin(MouseHandler.class)
abstract class MouseMixin {
	@Inject(method = "onButton", at = @At("HEAD"))
	private void sanadianhud$count(long window, MouseButtonInfo button, int action, CallbackInfo info) {
		if (action != InputConstants.PRESS || Minecraft.getInstance().gui.screen() != null) return;
		if (button.button() == InputConstants.MOUSE_BUTTON_LEFT) Keys.onClick(true);
		else if (button.button() == InputConstants.MOUSE_BUTTON_RIGHT) Keys.onClick(false);
	}

	@ModifyArg(method = "turnPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"), index = 0)
	private double sanadianhud$turn(double sideways) {
		return SanadianHud.features().zoom.mouse(sideways);
	}

	@ModifyArg(method = "turnPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"), index = 1)
	private double sanadianhud$tilt(double upwards) {
		return SanadianHud.features().zoom.mouse(upwards);
	}
}
