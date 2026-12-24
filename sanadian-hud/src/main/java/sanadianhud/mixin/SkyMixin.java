package sanadianhud.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.renderer.SkyRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import sanadianhud.SanadianHud;

@Mixin(SkyRenderer.class)
abstract class SkyMixin {
	@ModifyExpressionValue(method = "extractRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getRainLevel(F)F"))
	private float sanadianhud$rain(float real) {
		return SanadianHud.features().sky.rain(real);
	}
}
