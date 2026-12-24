package sanadianhud.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sanadianhud.Smooth;

/** Everything that moves uses the time at which the frame began, in menus too. */
@Mixin(Minecraft.class)
abstract class FrameMixin {
	@Inject(method = "renderFrame", at = @At("HEAD"))
	private void sanadianhud$frame(boolean advanceGameTime, CallbackInfo info) {
		Smooth.nextFrame();
	}
}
