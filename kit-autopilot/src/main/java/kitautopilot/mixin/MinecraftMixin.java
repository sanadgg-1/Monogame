package kitautopilot.mixin;

import kitautopilot.Roller;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class MinecraftMixin {
	/** The game stops breaking a block on every tick the attack key is up. */
	@Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
	private void keepBreaking(boolean down, CallbackInfo info) {
		if (Roller.isBreaking()) info.cancel();
	}
}
