package kitautopilot;

import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import kittracker.Offer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/** For other mods that open villagers and workstations: whether Kit Autopilot is done there, and what it needs next. */
public final class Autopilot {
	/** The parts that can be switched off one by one. */
	public enum Part { BUYER, WORKSHOP, CRAFTER, SMELTER, BREWER }

	/**
	 * Gear or a book to work on with what the player carries.
	 *
	 * @param name what players call it
	 * @param station the block it needs next: "anvil", "grindstone" or "smithing table"
	 * @param missing what is not carried yet, or null when it can be done now
	 * @param levels what the next anvil step costs
	 * @param onlyLevels whether nothing but levels is missing
	 */
	public record Work(String name, String station, String missing, int levels, boolean onlyLevels) {}

	private Autopilot() {}

	/** Whether it is switched on for this server. */
	public static boolean isOn() {
		return KitAutopilot.isOn();
	}

	public static boolean isOn(Part part) {
		Config config = KitAutopilot.config();
		return isOn() && switch (part) {
			case BUYER -> config.buyer;
			case WORKSHOP -> config.workshop;
			case CRAFTER -> config.crafter;
			case SMELTER -> config.smelter;
			case BREWER -> config.brewer;
		};
	}

	/** Whether it is still busy with what is open, or about to open something itself. */
	public static boolean isWorking() {
		LocalPlayer player = Minecraft.getInstance().player;
		return player != null && KitAutopilot.isWorking(player);
	}

	/** What it said last, such as "Kit Buyer: +3 Bookshelf". */
	public static String lastMessage() {
		return KitAutopilot.lastMessage();
	}

	/** Whether a trade costs more than the player allows. */
	public static boolean isTooDear(double emeraldsEach) {
		return Config.isTooDear(emeraldsEach, KitAutopilot.config().buyLimit);
	}

	/** Keeps Stick Trader from turning logs into sticks until this is called again with false. */
	public static void holdSticks(boolean hold) {
		KitAutopilot.holdsSticks = hold;
	}

	/** Leaves everything that opens alone, because another mod is at it. Call again with false when it is done. */
	public static void pause(boolean pause) {
		KitAutopilot.paused = pause;
	}

	/** Buys and sells only what this allows, so that a cheaper villager further on gets the trade. Null lifts it. */
	public static void onlyTrade(Predicate<Offer> allowed) {
		KitAutopilot.onlyTrades = allowed;
	}

	/** What the player could work on at an anvil, grindstone or smithing table, or almost. */
	public static List<Work> work() {
		LocalPlayer player = Minecraft.getInstance().player;
		return KitAutopilot.workshop().tasks(player.containerMenu).stream()
				.map(task -> new Work(task.name(), task.station().name().toLowerCase(Locale.ROOT).replace('_', ' '), task.missing(), task.levels(), task.onlyLevels())).toList();
	}
}
