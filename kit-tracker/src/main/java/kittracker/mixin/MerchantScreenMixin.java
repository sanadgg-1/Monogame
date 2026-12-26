package kittracker.mixin;

import kittracker.KitTracker;
import kittracker.Locks;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.world.item.trading.MerchantOffers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MerchantScreen.class)
abstract class MerchantScreenMixin {
	@Shadow
	private int shopItem;

	@Inject(method = "postButtonClick", at = @At("HEAD"), cancellable = true)
	private void kittracker$locked(CallbackInfo info) {
		Locks locks = KitTracker.tracker().locks();
		MerchantOffers offers = ((MerchantScreen) (Object) this).getMenu().getOffers();
		if (locks == null || shopItem < 0 || shopItem >= offers.size()) return;
		String payment = locks.payment(offers.get(shopItem));
		if (payment == null) return;
		locks.say("Your " + payment + " is locked. Unlock it, or put the payment in by hand");
		info.cancel();
	}
}
