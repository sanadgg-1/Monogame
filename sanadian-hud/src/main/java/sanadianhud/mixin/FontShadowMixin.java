package sanadianhud.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import sanadianhud.Letters;

@Mixin(targets = "net.minecraft.client.gui.Font$PreparedTextBuilder")
abstract class FontShadowMixin {
	@ModifyExpressionValue(method = "accept(ILnet/minecraft/network/chat/Style;Lnet/minecraft/client/gui/font/glyphs/BakedGlyph;)Z", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/font/GlyphInfo;getShadowOffset()F"))
	private float sanadianhud$closerShadow(float offset) {
		return Letters.shadow(offset);
	}
}
