package sanadianhud.test.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import sanadianhud.Smooth;
import sanadianhud.test.Clock;

@Mixin(value = Smooth.class, remap = false)
abstract class SmoothMixin {
	@Redirect(method = "nextFrame", at = @At(value = "INVOKE", target = "Ljava/lang/System;nanoTime()J"))
	private static long testClock() {
		return Clock.nanoTime();
	}
}
