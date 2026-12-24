package sanadianhud.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.spongepowered.asm.mixin.Mixin;
import sanadianhud.Letters;

/** Signs and names in the world keep the game's own letters, also while they are measured. */
@Mixin(LevelExtractor.class)
abstract class WorldTextExtractMixin {
	@WrapMethod(method = "extract")
	private void sanadianhud$worldLetters(DeltaTracker time, Camera camera, float part, Operation<Void> original) {
		Letters.startWorld();
		try {
			original.call(time, camera, part);
		} finally {
			Letters.endWorld();
		}
	}
}
