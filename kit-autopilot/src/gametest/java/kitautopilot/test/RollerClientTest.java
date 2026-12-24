package kitautopilot.test;

import java.nio.file.Files;
import java.nio.file.Path;
import kittracker.GodSet;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/** Librarian Roller with a thinking villager in a one block cell, as in a trading hall. */
public final class RollerClientTest extends AutopilotTest {
	private static final BlockPos LECTERN = new BlockPos(0, 101, 4);
	private Villager villager;

	@Override
	protected void run() {
		joined(() -> {
			cell();
			settings();
			rolls();
			stopsOnKey();
			tradedBefore();
		});
	}

	private void cell() {
		command("fill -1 101 4 1 103 6 minecraft:glass");
		command("fill 0 101 5 0 102 5 minecraft:air");
		set(LECTERN, Blocks.LECTERN);
		villager = server.computeOnServer(s -> {
			Villager villager = new Villager(EntityTypes.VILLAGER, level());
			villager.setPos(0.5, 101, 5.5);
			level().addFreshEntity(villager);
			return villager;
		});
		onServer(() -> player().teleportTo(0.5, 101, 2.6));
		eventuallyOnServer(600, "the villager becomes a librarian", () -> villager.getVillagerData().profession().is(VillagerProfession.LIBRARIAN));
	}

	private void settings() {
		openScreen("key.kittracker.open");
		clickButton("Autopilot");
		context.takeScreenshot("settings");
		close();
	}

	private void rolls() {
		context.runOnClient(client -> {
			tracker().kit().lines.clear();
			GodSet.pieces("diamond", tracker().registries()).forEach(piece -> tracker().kit().add(piece, 1));
			tracker().kit().wanted = 5;
			tracker().changed();
		});
		give(new ItemStack(Items.IRON_AXE), new ItemStack(Items.DIRT, 64));
		context.getInput().lookAt(LECTERN);
		context.waitTicks(3);
		press("key.kitautopilot.roll");
		context.waitTicks(60);
		press("key.kitautopilot.roll");
		context.waitTicks(20);
		context.takeScreenshot("stopped");
		// Goes on where it stopped, even if that was in the middle of a roll.
		onServer(() -> {
			player().getInventory().add(new ItemStack(Items.LECTERN, 64));
			if (level().getBlockState(LECTERN).isAir()) level().setBlockAndUpdate(LECTERN, Blocks.LECTERN.defaultBlockState());
		});
		context.waitTicks(5);
		context.getInput().lookAt(LECTERN);
		context.waitTicks(3);
		int lecterns = server.computeOnServer(s -> lecterns());
		long start = System.nanoTime();
		press("key.kitautopilot.roll");
		context.waitTicks(100);
		context.takeScreenshot("rolling");
		boolean[] found = new boolean[1];
		int ticks = 0;
		for (; ticks < 3000 && !found[0]; ticks++) {
			context.waitTick();
			found[0] = context.computeOnClient(client -> client.player.containerMenu instanceof net.minecraft.world.inventory.MerchantMenu menu && menu.getOffers().stream().anyMatch(offer -> tracker().timesWanted(kittracker.Offer.of(offer)) > 0 && offer.getResult().is(Items.ENCHANTED_BOOK) && offer.getCostA().getCount() <= 30));
		}
		System.out.println("RESULT timing rolled for " + ticks + " ticks, " + (System.nanoTime() - start) / 1_000_000 + " ms");
		context.waitTicks(20);
		check("stops at a book the plan needs, with its trades open", () -> found[0] && screenName().equals("MerchantScreen"));
		context.takeScreenshot("rolled");
		eventuallyOnServer(1, "the lectern stands and nothing got lost", () -> level().getBlockState(LECTERN).is(Blocks.LECTERN) && lecterns() == lecterns && has(Items.IRON_AXE) == 1 && player().getInventory().getSelectedSlot() == 0);
		close();
		check("the villager is remembered", () -> tracker().traders().all().size() == 1);
	}

	/** All lecterns there are: carried, on the floor and placed. */
	private int lecterns() {
		int count = has(Items.LECTERN) + (level().getBlockState(LECTERN).is(Blocks.LECTERN) ? 1 : 0);
		for (ItemEntity item : level().getEntitiesOfClass(ItemEntity.class, new AABB(LECTERN).inflate(10))) if (item.getItem().is(Items.LECTERN)) count += item.getItem().getCount();
		return count;
	}

	private void stopsOnKey() {
		kit(1, new ItemStack(Items.DIRT));
		context.getInput().lookAt(LECTERN);
		context.waitTicks(3);
		press("key.kitautopilot.roll");
		context.waitTicks(20);
		context.takeScreenshot("nothing-to-roll-for");
		check("does not start when no book is needed", () -> screenName().isEmpty());
	}

	private void tradedBefore() {
		onServer(() -> {
			villager.setVillagerXp(5);
			villager.setVillagerData(villager.getVillagerData().withProfession(registries, VillagerProfession.LIBRARIAN));
		});
		kit(5, book(net.minecraft.world.item.enchantment.Enchantments.CHANNELING, 1));
		context.getInput().lookAt(LECTERN);
		context.waitTicks(3);
		press("key.kitautopilot.roll");
		context.waitTicks(40);
		context.takeScreenshot("traded-before");
		eventuallyOnServer(1, "never breaks the lectern of a librarian that was traded with", () -> level().getBlockState(LECTERN).is(Blocks.LECTERN) && villager.getVillagerXp() == 5);
		close();
		Path config = FabricLoader.getInstance().getConfigDir().resolve("kitautopilot.json");
		check("settings are only saved when changed", () -> !Files.exists(config));
	}
}
