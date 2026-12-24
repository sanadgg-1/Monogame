package sanadianhud.mixin;

import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.FontDescription;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import sanadianhud.Letters;

@Mixin(Font.class)
abstract class FontMixin {
	@ModifyArg(method = "getGlyphSource", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Font$Provider;glyphs(Lnet/minecraft/network/chat/FontDescription;)Lnet/minecraft/client/gui/GlyphSource;"))
	private FontDescription sanadianhud$modernLetters(FontDescription font) {
		return Letters.choose(font);
	}
}
