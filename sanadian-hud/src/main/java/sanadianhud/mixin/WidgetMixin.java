package sanadianhud.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sanadianhud.Rolling;

@Mixin(AbstractWidget.class)
abstract class WidgetMixin {
	@Inject(method = "extractRenderState", at = @At("HEAD"))
	private void sanadianhud$roll(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick, CallbackInfo info) {
		if (this instanceof Rolling list) list.sanadianhud$roll();
	}
}
