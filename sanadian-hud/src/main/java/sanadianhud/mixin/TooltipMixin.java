package sanadianhud.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.TooltipRenderUtil;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sanadianhud.SanadianHud;

@Mixin(TooltipRenderUtil.class)
abstract class TooltipMixin {
	/** Items that bring a tooltip style of their own keep it. */
	@Inject(method = "extractTooltipBackground", at = @At("HEAD"), cancellable = true)
	private static void sanadianhud$draw(GuiGraphicsExtractor graphics, int x, int y, int width, int height, Identifier style, CallbackInfo info) {
		if (style != null || SanadianHud.menus() == null || !SanadianHud.menus().modernTooltips()) return;
		SanadianHud.menus().tooltip(graphics, x, y, width, height);
		info.cancel();
	}
}
