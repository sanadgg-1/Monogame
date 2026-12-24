package sanadianhud.mixin;

import net.minecraft.client.gui.render.GuiRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sanadianhud.Frost;

/** The world is finished and nothing of the screen is drawn yet. */
@Mixin(GuiRenderer.class)
abstract class FrostMixin {
	@Inject(method = "render", at = @At("HEAD"))
	private void sanadianhud$blurWorld(CallbackInfo info) {
		Frost.beforeScreen();
	}
}
