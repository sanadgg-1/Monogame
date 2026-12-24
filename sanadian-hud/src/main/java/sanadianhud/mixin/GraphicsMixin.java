package sanadianhud.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import sanadianhud.SanadianHud;

@Mixin(GuiGraphicsExtractor.class)
abstract class GraphicsMixin {
	/** Dark labels would not be readable on a dark inventory. Every other way to draw text ends up here. */
	@ModifyVariable(method = "text(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;IIIZ)V", at = @At("HEAD"), argsOnly = true, ordinal = 2)
	private int sanadianhud$label(int color) {
		return SanadianHud.menus() == null ? color : SanadianHud.menus().label(color);
	}
}
