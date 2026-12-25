package gsetrunner;

import java.util.Arrays;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

/** What Stick Trader tells other mods, and what it lets them set. */
final class StickTraderLink {
	private static final String KEY = "key.sticktrader.toggle";

	private StickTraderLink() {}

	static Object get(String name) {
		return FabricLoader.getInstance().getObjectShare().get("sticktrader:" + name);
	}

	/** Why it won't sell anything on this server, or null. */
	static String whyOff() {
		if (!Boolean.FALSE.equals(get("on"))) return null;
		String key = Arrays.stream(Minecraft.getInstance().options.keyMappings).filter(any -> any.getName().equals(KEY)).findFirst().map(any -> any.getTranslatedKeyMessage().getString()).orElse("H");
		return "Stick Trader is off on this server. Press " + key + " to switch it on, then start again";
	}

	/** Why the villager that was opened last got no sticks, or an empty text. */
	static String problem() {
		return get("problem") instanceof String problem ? problem : "";
	}

	/** Sells only to villagers who ask for at most this many sticks. 0 leaves it to the player's settings. */
	static void limit(int sticks) {
		set("limit", sticks);
	}

	/** Makes no more sticks than this at once. 0 leaves it to Stick Trader. */
	static void enough(int sticks) {
		set("enough", sticks);
	}

	/** Goes back to how the player has it. */
	static void release() {
		limit(0);
		enough(0);
	}

	private static void set(String name, int sticks) {
		if (sticks > 0) FabricLoader.getInstance().getObjectShare().put("sticktrader:" + name, sticks);
		else FabricLoader.getInstance().getObjectShare().remove("sticktrader:" + name);
	}
}
