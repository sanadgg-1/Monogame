package sanadianhud.mixin;

import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sanadianhud.SanadianHud;

@Mixin(MultiPlayerGameMode.class)
abstract class DropMixin {
	@Inject(method = "dropItem", at = @At("HEAD"), cancellable = true)
	private void sanadianhud$keep(LocalPlayer player, boolean all, CallbackInfo info) {
		if (SanadianHud.features().locks.stopsDrop()) info.cancel();
		else SanadianHud.features().refill.onDrop();
	}
}
