package sanadianhud.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sanadianhud.SanadianHud;

@Mixin(ScreenEffectRenderer.class)
abstract class FireMixin {
	@Inject(method = "submitFire", at = @At("HEAD"))
	private static void sanadianhud$lower(PoseStack pose, SubmitNodeCollector collector, TextureAtlasSprite sprite, CallbackInfo info) {
		pose.pushPose();
		pose.translate(0, -SanadianHud.features().lowFire.shift(), 0);
	}

	@Inject(method = "submitFire", at = @At("TAIL"))
	private static void sanadianhud$lowered(PoseStack pose, SubmitNodeCollector collector, TextureAtlasSprite sprite, CallbackInfo info) {
		pose.popPose();
	}

	@ModifyConstant(method = "renderItemActivationAnimation", constant = @Constant(floatValue = 0.8F))
	private float sanadianhud$totem(float size) {
		return size * SanadianHud.features().totemPop.size();
	}
}
