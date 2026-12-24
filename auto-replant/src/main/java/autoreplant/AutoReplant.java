package autoreplant;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.event.client.player.ClientPlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Remembers where the trunk of a tree stood while the player chops it, and puts saplings there once
 * the whole trunk is gone. It also notices logs that a tree felling plugin takes away, and can use
 * bone meal on the new saplings until the tree stands.
 */
public final class AutoReplant implements ClientModInitializer {
	static final Logger LOGGER = LoggerFactory.getLogger("Auto Replant");

	/** Other mods put a {@link System#nanoTime()} here until which nothing is planted. */
	private static final String HOLD = "autoreplant:hold_until";
	private static final int MAX_TRUNKS = 128;
	private static final double EDGE = 0.1;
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
	/** As often as a player who holds the button down. */
	private static final int BONE_MEAL_TICKS = 4;
	/** Bone meal works about every second time, twice. After this many something must be in the way. */
	private static final int MAX_BONE_MEAL = 30;
	private static final int ROOM_ABOVE = 4;
	private static final int SETTLE_TICKS = 20;
	private static final int PLACED_TICKS = 40;

	private final KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("autoreplant", "main"));
	private final KeyMapping toggleKey = new KeyMapping("key.autoreplant.toggle", InputConstants.KEY_N, category);
	private final KeyMapping boneMealKey = new KeyMapping("key.autoreplant.bonemeal", InputConstants.KEY_RBRACKET, category);
	private Config config;
	/** The server that the player is on, or null in the menus. */
	private String server;
	private ClientLevel level;
	private long now;
	private long lastBoneMeal;
	private long lastSwap = -SETTLE_TICKS;
	private final List<Trunk> trunks = new ArrayList<>();
	/** Logs that the player put there, for a house or to climb on. They are no trees. */
	private final Set<BlockPos> placed = new HashSet<>();

	@Override
	public void onInitializeClient() {
		config = Config.load();
		KeyMappingHelper.registerKeyMapping(toggleKey);
		KeyMappingHelper.registerKeyMapping(boneMealKey);
		ClientPlayerBlockBreakEvents.AFTER.register(this::broke);
		AttackBlockCallback.EVENT.register((player, world, hand, pos, side) -> world.isClientSide() && isProtected(pos) ? InteractionResult.FAIL : InteractionResult.PASS);
		UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
			if (world.isClientSide()) places((ClientLevel) world, player, hand, hit);
			return InteractionResult.PASS;
		});
		ClientTickEvents.END_CLIENT_TICK.register(this::tick);
	}

	private void places(ClientLevel level, Player player, InteractionHand hand, BlockHitResult hit) {
		ItemStack held = player.getItemInHand(hand);
		if (!(held.getItem() instanceof BlockItem item) || !item.getBlock().defaultBlockState().is(BlockTags.LOGS)) return;
		enter(level);
		BlockPlaceContext context = new BlockPlaceContext(player, hand, held, hit);
		if (context.canPlace()) placed.add(context.getClickedPos().immutable());
	}

	private void broke(ClientLevel level, LocalPlayer player, BlockPos pos, BlockState state) {
		if (server == null || !config.isOn(server)) return;
		enter(level);
		if (placed.remove(pos)) return;
		Trunk known = trunks.stream().filter(trunk -> trunk.spots.contains(pos)).findFirst().orElse(null);
		// Breaking a new sapling, or sneaking, means the player wants the spot empty.
		if (known != null && (player.isShiftKeyDown() || !state.is(known.log))) known.spots.remove(pos);
		if (player.isShiftKeyDown() || known != null && state.is(Block.byItem(known.sapling))) return;
		for (Trunk trunk : Trunk.of(level, pos.immutable(), state, spot -> placed.contains(spot) || trunks.stream().anyMatch(any -> any.spots.contains(spot)), now)) trunks.add(trunk);
		while (trunks.size() > MAX_TRUNKS) trunks.removeFirst();
	}

	private void enter(ClientLevel level) {
		if (this.level != level) {
			trunks.clear();
			placed.clear();
		}
		this.level = level;
	}

	private boolean isProtected(BlockPos pos) {
		return trunks.stream().anyMatch(trunk -> now - trunk.lastTry < PROTECT_TICKS && trunk.spots.contains(pos) && isSapling(trunk, pos));
	}

	private void tick(Minecraft client) {
		LocalPlayer player = client.player;
		if (player == null) {
			trunks.clear();
			placed.clear();
			level = null;
			server = null;
			return;
		}
		if (server == null) joined(client, player);
		enter(client.level);
		now++;
		// Once something else stands there, or nothing, a tree can grow there again.
		if (now % PLACED_TICKS == 0) placed.removeIf(pos -> level.isLoaded(pos) && !level.getBlockState(pos).is(BlockTags.LOGS));
		while (toggleKey.consumeClick()) {
			boolean enable = !config.isOn(server);
			config.servers.put(server, enable);
			config.save();
			trunks.clear();
			say(player, enable ? "on" : "off");
		}
		while (boneMealKey.consumeClick()) {
			config.boneMeal = !config.boneMeal;
			config.save();
			say(player, config.boneMeal ? "uses your bone meal on new saplings" : "keeps your bone meal");
		}
		if (!config.isOn(server) || !player.isAlive() || !player.mayBuild()) return;
		trunks.removeIf(trunk -> finished(trunk, player));
		if (!isHeld()) for (Trunk trunk : trunks) if (now - trunk.lastTry >= RETRY_TICKS) replant(client, player, trunk);
		if (config.boneMeal && now - lastBoneMeal >= BONE_MEAL_TICKS) trunks.stream().filter(trunk -> wantsBoneMeal(player, trunk)).findFirst().ifPresent(trunk -> grow(client, player, trunk));
	}

	private void joined(Minecraft client, LocalPlayer player) {
		server = client.getCurrentServer() == null ? "singleplayer" : Config.host(client.getCurrentServer().ip);
		if (Config.isStrict(server) && !config.isOn(server)) {
			player.sendSystemMessage(Component.literal("Auto Replant is off here, because " + server + " does not allow mods that place blocks for you. "
					+ toggleKey.getTranslatedKeyMessage().getString() + " switches it on anyway."));
		}
	}

	/** Whether another mod, such as Grind Worker, still climbs where the saplings go. */
	private static boolean isHeld() {
		return FabricLoader.getInstance().getObjectShare().get(HOLD) instanceof Long until && until - System.nanoTime() > 0;
	}

	private boolean allPlanted(Trunk trunk) {
		return trunk.tries > 0 && trunk.spots.stream().allMatch(spot -> isSapling(trunk, spot));
	}

	private boolean wantsBoneMeal(LocalPlayer player, Trunk trunk) {
		return trunk.boneMeal < MAX_BONE_MEAL && allPlanted(trunk) && now - trunk.lastTry >= BONE_MEAL_TICKS && inReach(player, trunk.spots.getFirst()) && count(player, Items.BONE_MEAL) > 0
				&& trunk.spots.stream().allMatch(this::hasRoom);
	}

	/** Every tree needs a few free blocks above it. Logs and leaves of the old tree do not count. */
	private boolean hasRoom(BlockPos spot) {
		for (int up = 1; up <= ROOM_ABOVE; up++) {
			BlockState state = level.getBlockState(spot.above(up));
			if (!state.canBeReplaced() && !state.is(BlockTags.LOGS) && !state.is(BlockTags.LEAVES)) return false;
		}
		return true;
	}

	/** One bone meal on the first sapling. Four next to each other grow into one big tree. */
	private void grow(Minecraft client, LocalPlayer player, Trunk trunk) {
		if (useFromOneStack(client, player, Items.BONE_MEAL, new ArrayList<>(trunk.spots.subList(0, 1)), true) <= 0) return;
		lastBoneMeal = now;
		if (++trunk.boneMeal == MAX_BONE_MEAL) say(player, "this tree does not grow. It may need more room or light");
	}

	private boolean finished(Trunk trunk, LocalPlayer player) {
		if (trunk.spots.isEmpty() || trunk.tries >= MAX_TRIES || now - trunk.started > FORGET_AFTER) return true;
		if (!trunk.spots.getFirst().closerToCenterThan(player.position(), FORGET_DISTANCE)) return true;
		// Something else is there now, so leave it alone.
		trunk.spots.removeIf(spot -> !isLog(trunk, spot) && !isSapling(trunk, spot) && !isFree(spot));
		if (trunk.isBroken()) return true;
		if (trunk.boneMeal > 0 && trunk.spots.stream().allMatch(spot -> isLog(trunk, spot))) {
			say(player, "the tree grew with " + trunk.boneMeal + " bone meal, " + count(player, Items.BONE_MEAL) + " left");
			return true;
		}
		return trunk.spots.stream().allMatch(spot -> isSapling(trunk, spot)) && now - trunk.lastTry > CONFIRM_TICKS && !(config.boneMeal && trunk.boneMeal < MAX_BONE_MEAL);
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
		if (trunk.onlySquare && !isWholeSquare(player, trunk, free.size())) return;
		boolean leaving = free.stream().anyMatch(spot -> isLeaving(player, spot));
		// A sapling in front of the logs that are left would be in the way.
		if (!leaving && trunk.spots.stream().anyMatch(spot -> isLog(trunk, spot))) return;
		if (!leaving && client.options.keyAttack.isDown() && free.stream().anyMatch(spot -> isAimedAt(player, spot))) return;

		int planted = 0;
		while (!free.isEmpty() && count(player, trunk.sapling) > 0) {
			int plantedNow = useFromOneStack(client, player, trunk.sapling, free, false);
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

	/** Whether the free spots can all be planted now and make a full square together with what already grows there. */
	private boolean isWholeSquare(LocalPlayer player, Trunk trunk, int free) {
		if (free + trunk.spots.stream().filter(spot -> isSapling(trunk, spot)).count() < Trunk.SQUARE) return false;
		int carried = count(player, trunk.sapling);
		if (carried >= free) return true;
		if (!trunk.saidMissing) {
			trunk.saidMissing = true;
			say(player, "a 2x2 needs " + free + " " + new ItemStack(trunk.sapling).getHoverName().getString() + ", you have " + carried);
		}
		return false;
	}

	private static boolean inReach(LocalPlayer player, BlockPos spot) {
		return distance(player.getEyePosition(), spot) <= player.blockInteractionRange();
	}

	/** Whether the player is walking off and this spot is the last chance. Climbing up the trunk does not count. */
	private static boolean isLeaving(LocalPlayer player, BlockPos spot) {
		Vec3 step = new Vec3(player.getX() - player.xo, 0, player.getZ() - player.zo);
		return Math.abs(player.getY() - spot.getY()) < 2 && distance(player.getEyePosition().add(step.scale(LEAVING_TICKS)), spot) > player.blockInteractionRange();
	}

	private static boolean isAimedAt(LocalPlayer player, BlockPos spot) {
		Vec3 eyes = player.getEyePosition();
		return new AABB(spot).clip(eyes, eyes.add(player.getViewVector(1).scale(player.blockInteractionRange()))).isPresent();
	}

	/** The nearest point on top of the block that a sapling stands on, so that four next to each other are in reach more often. */
	private static Vec3 ground(Vec3 eyes, BlockPos spot) {
		return new Vec3(Math.clamp(eyes.x, spot.getX() + EDGE, spot.getX() + 1 - EDGE), spot.getY(), Math.clamp(eyes.z, spot.getZ() + EDGE, spot.getZ() + 1 - EDGE));
	}

	private static double distance(Vec3 eyes, BlockPos spot) {
		return ground(eyes, spot).distanceTo(eyes);
	}

	private static int count(LocalPlayer player, Item sapling) {
		int count = player.getOffhandItem().is(sapling) ? player.getOffhandItem().getCount() : 0;
		for (ItemStack stack : player.getInventory().getNonEquipmentItems()) if (stack.is(sapling)) count += stack.getCount();
		return count;
	}

	/**
	 * Takes one stack in hand, uses it on every spot until it or the spots run out, and puts everything back.
	 *
	 * @param spots loses every spot that was tried
	 * @param onPlant whether to click what grows there instead of the ground
	 * @return how many were used, or -1 when the inventory cannot be used right now
	 */
	private int useFromOneStack(Minecraft client, LocalPlayer player, Item item, List<BlockPos> spots, boolean onPlant) {
		if (player.getOffhandItem().is(item)) return use(client, player, InteractionHand.OFF_HAND, item, spots, onPlant);
		Inventory inventory = player.getInventory();
		int selected = inventory.getSelectedSlot();
		int slot = 0;
		while (!inventory.getItem(slot).is(item)) slot++;
		// The server's answer to the last swap can show the item in hand for a moment, although the axe is there.
		if (slot == selected && now - lastSwap < SETTLE_TICKS) return -1;
		if (Inventory.isHotbarSlot(slot)) {
			inventory.setSelectedSlot(slot);
			int used = use(client, player, InteractionHand.MAIN_HAND, item, spots, onPlant);
			inventory.setSelectedSlot(selected);
			return used;
		}
		// The server only moves items around in the inventory while no chest is open.
		if (player.containerMenu != player.inventoryMenu) return -1;
		swap(client, player, slot, selected);
		int used = use(client, player, InteractionHand.MAIN_HAND, item, spots, onPlant);
		swap(client, player, slot, selected);
		lastSwap = now;
		return used;
	}

	private static void swap(Minecraft client, LocalPlayer player, int slot, int hotbarSlot) {
		client.gameMode.handleContainerInput(player.inventoryMenu.containerId, slot, hotbarSlot, ContainerInput.SWAP, player);
	}

	private int use(Minecraft client, LocalPlayer player, InteractionHand hand, Item item, List<BlockPos> spots, boolean onPlant) {
		int used = 0;
		while (!spots.isEmpty() && player.getItemInHand(hand).is(item)) {
			BlockPos spot = spots.removeFirst();
			ItemStack held = player.getItemInHand(hand);
			BlockHitResult hit = onPlant ? new BlockHitResult(Vec3.atCenterOf(spot), Direction.UP, spot, false) : new BlockHitResult(ground(player.getEyePosition(), spot), Direction.UP, spot.below(), false);
			InteractionResult result = client.gameMode.useItemOn(player, hand, hit);
			// Only the server knows whether a sapling takes bone meal. It nearly always does, so take one off here too.
			if (onPlant && !player.hasInfiniteMaterials()) held.shrink(1);
			if (onPlant || result instanceof InteractionResult.Success) {
				player.swing(hand, held.getInteractAnimation(), false);
				used++;
			}
		}
		return used;
	}

	private void say(LocalPlayer player, String message) {
		if (config.messages) player.sendOverlayMessage(Component.literal("Auto Replant: " + message));
	}
}
