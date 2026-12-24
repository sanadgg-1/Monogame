package kitautopilot;

import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.network.HashedStack;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;

/**
 * Clicks in the open container, spread out so a server's packet limit is never hit.
 *
 * <p>Clicks show their result at once, before the server has seen them. {@link #sync} asks the server
 * for the real contents, so nothing is built on a click that the server refused.
 */
public final class Clicks {
	private static final int LEFT = 0;
	private static final int RIGHT = 1;
	private static final int SYNC_TIMEOUT = 100;

	/** Goes up when the server sends everything in the open container. */
	private static int fullUpdates;
	private static int lastContainer;

	private final Minecraft client = Minecraft.getInstance();
	private final Config config;
	private double left;
	private int awaited = -1;
	private int waited;

	Clicks(Config config) {
		this.config = config;
	}

	public static void onFullUpdate(int containerId) {
		fullUpdates++;
		lastContainer = containerId;
	}

	/** Call once per tick. */
	void tick() {
		left = Math.min(config.packetsPerSecond * 1.5, left + config.packetsPerSecond / 20.0);
		if (awaited >= 0 && (fullUpdates > awaited && lastContainer == client.player.containerMenu.containerId || ++waited > SYNC_TIMEOUT)) awaited = -1;
	}

	/** False while the packet limit is used up or the server's answer is still on its way. */
	boolean ready() {
		return left > 0 && awaited < 0;
	}

	void spend() {
		left--;
	}

	private void click(int slot, int button, ContainerInput input) {
		client.gameMode.handleContainerInput(client.player.containerMenu.containerId, slot, button, input, client.player);
		spend();
	}

	/** Shift-click: moves the stack to the other side. */
	void move(Slot slot) {
		click(slot.index, LEFT, ContainerInput.QUICK_MOVE);
	}

	void leftClick(Slot slot) {
		click(slot.index, LEFT, ContainerInput.PICKUP);
	}

	void rightClick(Slot slot, int times) {
		for (int i = 0; i < times; i++) click(slot.index, RIGHT, ContainerInput.PICKUP);
	}

	/** Moves part of a stack onto a slot that has room for it, with as few clicks as possible. */
	void movePart(Slot from, Slot to, int count) {
		int rest = from.getItem().getCount() - count;
		leftClick(from);
		if (rest == 0) {
			leftClick(to);
		} else if (count <= rest) {
			rightClick(to, count);
			leftClick(from);
		} else {
			rightClick(from, rest);
			leftClick(to);
		}
	}

	/** Splits the held stack evenly between these slots, like dragging with the left button held. */
	void drag(List<Slot> slots) {
		if (slots.size() == 1) {
			leftClick(slots.getFirst());
			return;
		}
		int type = AbstractContainerMenu.QUICKCRAFT_TYPE_CHARITABLE;
		click(AbstractContainerMenu.SLOT_CLICKED_OUTSIDE, AbstractContainerMenu.getQuickcraftMask(AbstractContainerMenu.QUICKCRAFT_HEADER_START, type), ContainerInput.QUICK_CRAFT);
		for (Slot slot : slots) click(slot.index, AbstractContainerMenu.getQuickcraftMask(AbstractContainerMenu.QUICKCRAFT_HEADER_CONTINUE, type), ContainerInput.QUICK_CRAFT);
		click(AbstractContainerMenu.SLOT_CLICKED_OUTSIDE, AbstractContainerMenu.getQuickcraftMask(AbstractContainerMenu.QUICKCRAFT_HEADER_END, type), ContainerInput.QUICK_CRAFT);
	}

	/** Waits for the server to answer everything so far and to send what is really in the container. */
	void sync() {
		AbstractContainerMenu menu = client.player.containerMenu;
		// A click outside with an empty hand does nothing, and an old state number makes the server send everything.
		int oldState = menu.getStateId() + 10_000 & 0x7FFF;
		client.player.connection.send(new ServerboundContainerClickPacket(menu.containerId, oldState, (short) AbstractContainerMenu.SLOT_CLICKED_OUTSIDE, (byte) LEFT,
				ContainerInput.PICKUP, Int2ObjectMaps.emptyMap(), HashedStack.EMPTY));
		awaited = fullUpdates;
		waited = 0;
		spend();
	}

	void reset() {
		awaited = -1;
	}
}
