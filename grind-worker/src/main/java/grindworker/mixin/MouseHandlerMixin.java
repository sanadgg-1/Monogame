package grindworker.mixin;

import grindworker.GrindWorker;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
abstract class MouseHandlerMixin {
	/** Runs once per frame, so the view turns smoothly instead of twenty times a second. */
	@Inject(method = "handleAccumulatedMovement", at = @At("TAIL"))
	private void turnForJob(CallbackInfo info) {
		GrindWorker.worker().body().turnFrame();
	}
}
