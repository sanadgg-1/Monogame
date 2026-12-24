package sanadianhud.feature;

import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import sanadianhud.Module;
import sanadianhud.SanadianHud;

/** Something that makes playing easier, apart from what is shown on the screen. */
public abstract class Feature extends Module {
	protected final Minecraft client = Minecraft.getInstance();
	/** Set for what clicks for the player. */
	private Strict strict;

	Feature(String id, String name, String about, boolean on) {
		super(id, name, about, on);
	}

	/** Hooks it into the game. Called once, when the game starts. */
	abstract void register();

	/** It clicks for the player, so it rests on servers that ban that. */
	final void restsWhere(Strict strict) {
		this.strict = strict;
	}

	/** Runs a part of it. If that fails, for example because another mod changed the same part of the game, it is switched off instead of closing the game. */
	protected final void run(Runnable part) {
		test(() -> {
			part.run();
			return true;
		});
	}

	/** @return false while it is off or resting, or when it failed */
	protected final boolean test(BooleanSupplier part) {
		if (!on || strict != null && strict.isHere()) return false;
		try {
			return part.getAsBoolean();
		} catch (RuntimeException | LinkageError e) {
			SanadianHud.LOGGER.error("{} does not work here and was switched off", name, e);
			on = false;
			return false;
		}
	}
}
