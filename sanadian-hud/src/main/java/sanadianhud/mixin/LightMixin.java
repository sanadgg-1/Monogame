package sanadianhud.mixin;

import net.minecraft.client.renderer.LightmapRenderStateExtractor;
import net.minecraft.client.renderer.state.LightmapRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sanadianhud.SanadianHud;

@Mixin(LightmapRenderStateExtractor.class)
abstract class LightMixin {
	@Inject(method = "extract", at = @At("TAIL"))
	private void sanadianhud$light(LightmapRenderState state, float delta, CallbackInfo info) {
		SanadianHud.features().bright.light(state);
	}
}
