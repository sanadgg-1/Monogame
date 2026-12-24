package sanadianhud.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import sanadianhud.Letters;

/** Signs and names in the world keep the game's own letters. */
@Mixin(GameRenderer.class)
abstract class WorldTextMixin {
	@WrapMethod(method = "renderLevel")
	private void sanadianhud$worldLetters(Operation<Void> original) {
		Letters.startWorld();
		try {
			original.call();
		} finally {
			Letters.endWorld();
		}
	}
}
