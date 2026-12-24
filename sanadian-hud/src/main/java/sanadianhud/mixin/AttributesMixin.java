package sanadianhud.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.attribute.WeatherAttributes;
import net.minecraft.world.clock.ClockManager;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import sanadianhud.SanadianHud;

/** Sky, light and fog follow the time and weather that the player wants to see. The server's own levels are left alone. */
@Mixin(EnvironmentAttributeSystem.class)
abstract class AttributesMixin {
	@ModifyExpressionValue(method = "addDynamicLayers", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;clockManager()Lnet/minecraft/world/clock/ClockManager;"))
	private static ClockManager sanadianhud$time(ClockManager real, @Local(argsOnly = true) Level level) {
		return level instanceof ClientLevel ? SanadianHud.features().sky.clock(real) : real;
	}

	@ModifyExpressionValue(method = "addDynamicLayers", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/attribute/WeatherAttributes$WeatherAccess;from(Lnet/minecraft/world/level/Level;)Lnet/minecraft/world/attribute/WeatherAttributes$WeatherAccess;"))
	private static WeatherAttributes.WeatherAccess sanadianhud$weather(WeatherAttributes.WeatherAccess real, @Local(argsOnly = true) Level level) {
		return level instanceof ClientLevel ? SanadianHud.features().sky.weather(real) : real;
	}
}
