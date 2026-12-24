package autoreplant;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.event.client.player.ClientPlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Remembers where the trunk of a tree stood while the player chops it, and puts saplings there once
 * the whole trunk is gone. It also notices logs that a tree felling plugin takes away.
 */
public final class AutoReplant implements ClientModInitializer {
	static final Logger LOGGER = LoggerFactory.getLogger("Auto Replant");

	private static final int MAX_TRUNKS = 128;
	private static final int FORGET_AFTER = 10 * 60 * 20;
	private static final int FORGET_DISTANCE = 64;
	/** How far ahead to look for a player walking out of reach. */
	private static final int LEAVING_TICKS = 5;
	private static final int MAX_TRIES = 5;
	private static final int RETRY_TICKS = 10;
	/** How long the server gets to take a sapling back before the trunk counts as done. */
	private static final int CONFIRM_TICKS = 40;
	/** The button that broke the log is often still down, and one hit breaks a sapling. */
	private static final int PROTECT_TICKS = 15;

	private final KeyMapping toggleKey = new KeyMapping("key.autoreplant.toggle", InputConstants.KEY_N,
			KeyMapping.Category.register(Identifier.fromNamespaceAndPath("autoreplant", "main")));
	private Config config;
	private ClientLevel level;
	private long now;
	private final List<Trunk> trunks = new ArrayList<>();

	@Override
	public void onInitializeClient() {
		config = Config.load();
		KeyMappingHelper.registerKeyMapping(toggleKey);
		ClientPlayerBlockBreakEvents.AFTER.register(this::broke);
		AttackBlockCallback.EVENT.register((player, world, hand, pos, side) -> world.isClientSide() && isProtected(pos) ? InteractionResult.FAIL : InteractionResult.PASS);
		ClientTickEvents.END_CLIENT_TICK.register(this::tick);
	}

	private void broke(ClientLevel level, LocalPlayer player, BlockPos pos, BlockState state) {
		if (!config.enabled) return;
		enter(level);
		Trunk known = trunks.stream().filter(trunk -> trunk.spots.contains(pos)).findFirst().orElse(null);
		// Breaking a new sapling, or sneaking, means the player wants the spot empty.
		if (player.isShiftKeyDown() || known != null && !state.is(known.log)) {
			if (known != null) known.spots.remove(pos);
			return;
		}
		for (Trunk trunk : Trunk.of(level, pos.immutable(), state, spot -> trunks.stream().anyMatch(any -> any.spots.contains(spot)), now)) trunks.add(trunk);
		while (trunks.size() > MAX_TRUNKS) trunks.removeFirst();
	}

	private void enter(ClientLevel level) {
		if (this.level != level) trunks.clear();
		this.level = level;
	}

	private boolean isProtected(BlockPos pos) {
		return trunks.stream().anyMatch(trunk -> now - trunk.lastTry < PROTECT_TICKS && trunk.spots.contains(pos) && isSapling(trunk, pos));
	}

	private void tick(Minecraft client) {
		LocalPlayer player = client.player;
		if (player == null) {
			trunks.clear();
			level = null;
			return;
		}
		enter(client.level);
		now++;
		while (toggleKey.consumeClick()) {
			config.enabled = !config.enabled;
			config.save();
			trunks.clear();
			say(player, config.enabled ? "on" : "off");
		}
		if (!config.enabled || !player.isAlive() || !player.mayBuild()) return;
		trunks.removeIf(trunk -> finished(trunk, player));
		for (Trunk trunk : trunks) if (now - trunk.lastTry >= RETRY_TICKS) replant(client, player, trunk);
	}

	private boolean finished(Trunk trunk, LocalPlayer player) {
		if (trunk.spots.isEmpty() || trunk.tries >= MAX_TRIES || now - trunk.started > FORGET_AFTER) return true;
		if (!trunk.spots.getFirst().closerToCenterThan(player.position(), FORGET_DISTANCE)) return true;
		// Something else is there now, so leave it alone.
		trunk.spots.removeIf(spot -> !isLog(trunk, spot) && !isSapling(trunk, spot) && !isFree(spot));
		return trunk.spots.stream().allMatch(spot -> isSapling(trunk, spot)) && now - trunk.lastTry > CONFIRM_TICKS;
	}

	private boolean isLog(Trunk trunk, BlockPos spot) {
		return level.getBlockState(spot).is(trunk.log);
	}

	private boolean isSapling(Trunk trunk, BlockPos spot) {
		return level.getBlockState(spot).is(Block.byItem(trunk.sapling));
	}

	private boolean isFree(BlockPos spot) {
		BlockState state = level.getBlockState(spot);
		return state.canBeReplaced() && state.getFluidState().isEmpty();
	}

	private void replant(Minecraft client, LocalPlayer player, Trunk trunk) {
		List<BlockPos> free = new ArrayList<>(trunk.spots.stream().filter(this::isFree).filter(spot -> Trunk.canGrow(trunk.sapling, level, spot) && inReach(player, spot)).toList());
		if (free.isEmpty()) return;
		boolean leaving = free.stream().anyMatch(spot -> isLeaving(player, spot));
		// A sapling in front of the logs that are left would be in the way.
		if (!leaving && trunk.spots.stream().anyMatch(spot -> isLog(trunk, spot))) return;
		if (!leaving && client.options.keyAttack.isDown() && free.stream().anyMatch(spot -> isAimedAt(player, spot))) return;

		int planted = 0;
		while (!free.isEmpty() && count(player, trunk.sapling) > 0) {
			int plantedNow = plantFromOneStack(client, player, trunk.sapling, free);
			if (plantedNow < 0) return;
			planted += plantedNow;
		}
		if (planted > 0) {
			trunk.tries++;
			trunk.lastTry = now;
		}
		if (free.isEmpty()) {
			if (trunk.tries == 1 || trunk.saidMissing) say(player, "planted " + planted + ", " + count(player, trunk.sapling) + " left");
		} else if (!trunk.saidMissing) {
			trunk.saidMissing = true;
			say(player, (planted == 0 ? "" : "planted " + planted + ", ") + "no " + new ItemStack(trunk.sapling).getHoverName().getString() + " for " + free.size() + (planted == 0 ? "" : " more") + (free.size() == 1 ? " spot" : " spots"));
		}
	}

	private static boolean inReach(LocalPlayer player, BlockPos spot) {
		return ground(spot).distanceTo(player.getEyePosition()) <= player.blockInteractionRange();
	}

	/** Whether the player is walking off and this spot is the last chance. Climbing up the trunk does not count. */
	private static boolean isLeaving(LocalPlayer player, BlockPos spot) {
		Vec3 step = new Vec3(player.getX() - player.xo, 0, player.getZ() - player.zo);
		return Math.abs(player.getY() - spot.getY()) < 2 && ground(spot).distanceTo(player.getEyePosition().add(step.scale(LEAVING_TICKS))) > player.blockInteractionRange();
	}

	private static boolean isAimedAt(LocalPlayer player, BlockPos spot) {
		Vec3 eyes = player.getEyePosition();
		return new AABB(spot).clip(eyes, eyes.add(player.getViewVector(1).scale(player.blockInteractionRange()))).isPresent();
	}

	/** The middle of the top of the block a sapling stands on. */
	private static Vec3 ground(BlockPos spot) {
		return Vec3.atBottomCenterOf(spot);
	}

	private static int count(LocalPlayer player, Item sapling) {
		int count = player.getOffhandItem().is(sapling) ? player.getOffhandItem().getCount() : 0;
		for (ItemStack stack : player.getInventory().getNonEquipmentItems()) if (stack.is(sapling)) count += stack.getCount();
		return count;
	}

	/**
	 * Takes one stack in hand, plants until it or the spots run out, and puts everything back.
	 *
	 * @param free loses every spot that was tried
	 * @return how many were planted, or -1 when the inventory cannot be used right now
	 */
	private int plantFromOneStack(Minecraft client, LocalPlayer player, Item sapling, List<BlockPos> free) {
		if (player.getOffhandItem().is(sapling)) return plant(client, player, InteractionHand.OFF_HAND, sapling, free);
		Inventory inventory = player.getInventory();
		int selected = inventory.getSelectedSlot();
		int slot = 0;
		while (!inventory.getItem(slot).is(sapling)) slot++;
		if (Inventory.isHotbarSlot(slot)) {
			inventory.setSelectedSlot(slot);
			int planted = plant(client, player, InteractionHand.MAIN_HAND, sapling, free);
			inventory.setSelectedSlot(selected);
			return planted;
		}
		// The server only moves items around in the inventory while no chest is open.
		if (player.containerMenu != player.inventoryMenu) return -1;
		swap(client, player, slot, selected);
		int planted = plant(client, player, InteractionHand.MAIN_HAND, sapling, free);
		swap(client, player, slot, selected);
		return planted;
	}

	private static void swap(Minecraft client, LocalPlayer player, int slot, int hotbarSlot) {
		client.gameMode.handleContainerInput(player.inventoryMenu.containerId, slot, hotbarSlot, ContainerInput.SWAP, player);
	}

	private int plant(Minecraft client, LocalPlayer player, InteractionHand hand, Item sapling, List<BlockPos> free) {
		int planted = 0;
		while (!free.isEmpty() && player.getItemInHand(hand).is(sapling)) {
			BlockPos spot = free.removeFirst();
			ItemStack held = player.getItemInHand(hand);
			BlockHitResult hit = new BlockHitResult(ground(spot), Direction.UP, spot.below(), false);
			if (client.gameMode.useItemOn(player, hand, hit) instanceof InteractionResult.Success) {
				player.swing(hand, held.getInteractAnimation(), false);
				planted++;
			}
		}
		return planted;
	}

	private void say(LocalPlayer player, String message) {
		if (config.messages) player.sendOverlayMessage(Component.literal("Auto Replant: " + message));
	}
}
