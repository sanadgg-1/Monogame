package grindworker.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import grindworker.GrindWorker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class MinecraftMixin {
	/** The game stops breaking a block on every tick the attack key is up. */
	@Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
	private void keepBreaking(boolean down, CallbackInfo info) {
		if (GrindWorker.worker().body().isMining()) info.cancel();
	}

	/** And it stops eating when the use key is up. */
	@WrapWithCondition(method = "handleKeybinds", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/MultiPlayerGameMode;releaseUsingItem(Lnet/minecraft/world/entity/player/Player;)V"))
	private boolean keepEating(MultiPlayerGameMode gameMode, Player player) {
		return !GrindWorker.worker().isEating();
	}
}
