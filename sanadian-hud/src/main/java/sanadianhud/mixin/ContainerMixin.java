package sanadianhud.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sanadianhud.SanadianHud;

/** Lets inventories grow into place. The dark layer behind them keeps its size. */
@Mixin(Screen.class)
abstract class ContainerMixin {
	@Shadow
	public int width;
	@Shadow
	public int height;
	@Unique
	private boolean sanadianhud$scaled;

	@Inject(method = "extractBackground", at = @At("TAIL"))
	private void sanadianhud$grow(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta, CallbackInfo info) {
		if (!((Object) this instanceof AbstractContainerScreen) || sanadianhud$scaled || SanadianHud.menus() == null) return;
		float scale = SanadianHud.menus().popScale(this);
		if (scale >= 1) return;
		sanadianhud$scaled = true;
		graphics.pose().pushMatrix();
		graphics.pose().translate(width / 2F * (1 - scale), height / 2F * (1 - scale));
		graphics.pose().scale(scale, scale);
	}

	@Inject(method = "extractRenderStateWithTooltipAndSubtitles", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;extractDeferredElements(IIF)V"))
	private void sanadianhud$grown(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta, CallbackInfo info) {
		if (!sanadianhud$scaled) return;
		sanadianhud$scaled = false;
		graphics.pose().popMatrix();
	}
}
