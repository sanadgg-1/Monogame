package kitautopilot.test;

import java.util.function.Supplier;
import kittracker.KitTracker;
import kittracker.Tracker;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import testtools.ClientTest;

/** Shared helpers for a kit, and checks that read the server's side. */
@SuppressWarnings("UnstableApiUsage")
abstract class AutopilotTest extends ClientTest {
	static Tracker tracker() {
		return KitTracker.tracker();
	}

	/** Replaces the kit. Each stack is one line. */
	void kit(int wanted, ItemStack... stacks) {
		context.runOnClient(client -> {
			tracker().kit().lines.clear();
			for (ItemStack stack : stacks) tracker().kit().add(stack, stack.getCount());
			tracker().kit().wanted = wanted;
			tracker().changed();
			tracker().refresh();
		});
	}

	void eventuallyOnServer(int ticks, String test, Supplier<Boolean> condition) {
		eventually(test, ticks, () -> server.computeOnServer(s -> condition.get()));
	}

	/** Call on the server only. */
	int has(Item item) {
		return player().getInventory().countItem(item);
	}

	int has(ItemStack like) {
		int count = 0;
		for (int i = 0; i < player().getInventory().getContainerSize(); i++) if (ItemStack.isSameItemSameComponents(player().getInventory().getItem(i), like)) count += player().getInventory().getItem(i).getCount();
		return count;
	}

	/** Items lying around, which would mean the mod dropped something. */
	int dropped() {
		return level().getEntitiesOfClass(ItemEntity.class, new AABB(player().blockPosition()).inflate(20)).size();
	}

	void set(BlockPos pos, Block block) {
		onServer(() -> level().setBlockAndUpdate(pos, block.defaultBlockState()));
		command("kill @e[type=item]");
		context.waitTicks(3);
	}

	void levels(int levels) {
		onServer(() -> player().setExperienceLevels(levels));
		context.waitTicks(3);
	}

	/** Uses a block while sneaking. That only works with nothing in hand. */
	void useSneaking() {
		context.getInput().pressKey(options -> options.keyHotbarSlots[8]);
		context.getInput().holdKey(options -> options.keyShift);
		context.waitTicks(3);
		use();
		context.waitTicks(20);
		context.getInput().releaseKey(options -> options.keyShift);
		context.getInput().pressKey(options -> options.keyHotbarSlots[0]);
	}

	@Override
	protected void beforeCheck(Minecraft client) {
		if (tracker().storage() != null) tracker().refresh();
	}

	@Override
	protected String describeState() {
		String client = context.computeOnClient(c -> "screen " + c.gui.screen() + ", plan " + tracker().plan().steps().stream().map(step -> step.output() + " x" + step.missing()).toList() + " jobs " + tracker().plan().jobs());
		return server.computeOnServer(s -> player().getInventory().getNonEquipmentItems().stream().filter(stack -> !stack.isEmpty()).toList() + ", level " + player().experienceLevel) + " " + client;
	}
}
