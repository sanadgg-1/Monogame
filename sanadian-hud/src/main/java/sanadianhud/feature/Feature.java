package sanadianhud.feature;

import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import sanadianhud.Module;
import sanadianhud.SanadianHud;

/** Something that makes playing easier, apart from what is shown on the screen. */
public abstract class Feature extends Module {
	protected final Minecraft client = Minecraft.getInstance();

	Feature(String id, String name, String about, boolean on) {
		super(id, name, about, on);
	}

	/** Hooks it into the game. Called once, when the game starts. */
	abstract void register();

	/** Runs a part of it. If that fails, for example because another mod changed the same part of the game, it is switched off instead of closing the game. */
	protected final void run(Runnable part) {
		test(() -> {
			part.run();
			return true;
		});
	}

	/** @return false while it is off or when it failed */
	protected final boolean test(BooleanSupplier part) {
		if (!on) return false;
		try {
			return part.getAsBoolean();
		} catch (RuntimeException | LinkageError e) {
			SanadianHud.LOGGER.error("{} does not work here and was switched off", name, e);
			on = false;
			return false;
		}
	}
}
