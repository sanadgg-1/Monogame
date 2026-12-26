package kittracker.mixin;

import kittracker.KitTracker;
import kittracker.Locks;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class MinecraftMixin {
	@Inject(method = "handleKeybinds", at = @At("HEAD"))
	private void kittracker$locked(CallbackInfo info) {
		Locks locks = KitTracker.tracker().locks();
		if (locks != null) locks.stopKeys();
	}

	@Inject(method = "pickBlockOrEntity", at = @At("HEAD"), cancellable = true)
	private void kittracker$lockedPick(CallbackInfo info) {
		Locks locks = KitTracker.tracker().locks();
		if (locks != null && locks.stopsPick()) info.cancel();
	}
}
