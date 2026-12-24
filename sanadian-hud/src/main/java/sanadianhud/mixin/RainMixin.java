package sanadianhud.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import sanadianhud.SanadianHud;

/** Drops on the ground and the sound of rain. */
@Mixin(ClientLevel.class)
abstract class RainMixin {
	@ModifyExpressionValue(method = "tickWeatherEffects", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getRainLevel(F)F"))
	private float sanadianhud$rain(float real) {
		return SanadianHud.features().sky.rain(real);
	}

	@ModifyExpressionValue(method = "tickWeatherEffects", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getPrecipitationAt(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/biome/Biome$Precipitation;"))
	private Biome.Precipitation sanadianhud$kind(Biome.Precipitation real) {
		return SanadianHud.features().sky.kind(real);
	}
}
