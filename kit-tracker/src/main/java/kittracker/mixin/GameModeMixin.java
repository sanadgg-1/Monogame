package kittracker.mixin;

import kittracker.KitTracker;
import kittracker.Locks;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Every click in a container goes through here, those of other mods too. */
@Mixin(MultiPlayerGameMode.class)
abstract class GameModeMixin {
	@Inject(method = "handleContainerInput", at = @At("HEAD"), cancellable = true)
	private void kittracker$locked(int containerId, int slotId, int button, ContainerInput input, Player player, CallbackInfo info) {
		Locks locks = KitTracker.tracker().locks();
		if (locks != null && locks.stops(slotId, button, input)) info.cancel();
	}
}
