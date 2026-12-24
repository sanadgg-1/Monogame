package sanadianhud.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.components.AbstractScrollArea;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sanadianhud.Rolling;
import sanadianhud.SanadianHud;
import sanadianhud.Smooth;

@Mixin(AbstractScrollArea.class)
abstract class ScrollMixin implements Rolling {
	@Shadow
	private double scrollAmount;
	@Unique
	private final Smooth sanadianhud$place = new Smooth(18);
	@Unique
	private double sanadianhud$goal;
	@Unique
	private boolean sanadianhud$rolling;
	@Unique
	private boolean sanadianhud$own;

	@Shadow
	public abstract void setScrollAmount(double amount);

	@Shadow
	public abstract int maxScrollAmount();

	@WrapOperation(method = "mouseScrolled", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/AbstractScrollArea;setScrollAmount(D)V"))
	private void sanadianhud$turn(AbstractScrollArea area, double amount, Operation<Void> original) {
		if (!SanadianHud.style().motion.on()) {
			original.call(area, amount);
			return;
		}
		if (!sanadianhud$rolling) {
			sanadianhud$goal = scrollAmount;
			sanadianhud$place.jump(scrollAmount);
		}
		sanadianhud$goal = Math.clamp(sanadianhud$goal + amount - scrollAmount, 0, maxScrollAmount());
		sanadianhud$rolling = true;
	}

	/** Whatever else moves the list, such as its bar or the arrow keys, has the last word. */
	@Inject(method = "setScrollAmount", at = @At("HEAD"))
	private void sanadianhud$stop(double amount, CallbackInfo info) {
		if (!sanadianhud$own && amount != scrollAmount) sanadianhud$rolling = false;
	}

	@Override
	public void sanadianhud$roll() {
		if (!sanadianhud$rolling) return;
		sanadianhud$goal = Math.min(sanadianhud$goal, maxScrollAmount());
		double next = sanadianhud$place.glide(sanadianhud$goal);
		sanadianhud$own = true;
		setScrollAmount(next);
		sanadianhud$own = false;
		if (next == sanadianhud$goal) sanadianhud$rolling = false;
	}

	@Override
	public float sanadianhud$rest() {
		return sanadianhud$rolling ? (float) (scrollAmount - (int) scrollAmount) : 0;
	}
}
