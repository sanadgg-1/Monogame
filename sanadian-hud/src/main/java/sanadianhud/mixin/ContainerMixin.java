package sanadianhud.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sanadianhud.Canvas;
import sanadianhud.Colors;
import sanadianhud.SanadianHud;

/** Lets inventories slide into place while the dark layer behind them fades in. */
@Mixin(Screen.class)
abstract class ContainerMixin {
	@Unique
	private boolean sanadianhud$moved;
	@Unique
	private float sanadianhud$opening;

	@Inject(method = "extractBackground", at = @At("HEAD"))
	private void sanadianhud$open(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta, CallbackInfo info) {
		sanadianhud$opening = (Object) this instanceof AbstractContainerScreen && SanadianHud.menus() != null ? SanadianHud.menus().opening(this) : 0;
	}

	@WrapOperation(method = "extractTransparentBackground", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;fillGradient(IIIIII)V"))
	private void sanadianhud$darken(GuiGraphicsExtractor graphics, int left, int top, int right, int bottom, int from, int to, Operation<Void> original) {
		float dark = 1 - sanadianhud$opening;
		original.call(graphics, left, top, right, bottom, Colors.fade(from, dark), Colors.fade(to, dark));
	}

	@Inject(method = "extractBackground", at = @At("TAIL"))
	private void sanadianhud$slide(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta, CallbackInfo info) {
		if (sanadianhud$opening <= 0 || sanadianhud$moved) return;
		sanadianhud$moved = true;
		new Canvas(graphics).pushWhole(0, SanadianHud.menus().distance(sanadianhud$opening), 1);
	}

	@Inject(method = "extractRenderStateWithTooltipAndSubtitles", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;extractDeferredElements(IIF)V"))
	private void sanadianhud$arrived(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta, CallbackInfo info) {
		if (!sanadianhud$moved) return;
		sanadianhud$moved = false;
		graphics.pose().popMatrix();
	}
}
