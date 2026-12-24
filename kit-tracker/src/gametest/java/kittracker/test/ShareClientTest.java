package kittracker.test;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import java.util.Map;
import kittracker.Kit;
import kittracker.KitCode;
import kittracker.KitTracker;
import kittracker.Tracker;
import kittracker.Trader;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ServerboundSelectTradePacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.block.Blocks;
import testtools.ClientTest;
import testtools.Schematic;

/** Kits as codes, a schematic as a kit, and the restock clock next to a villager that really restocks. */
public final class ShareClientTest extends ClientTest {
	private static Tracker tracker() {
		return KitTracker.tracker();
	}

	@Override
	protected void run() {
		joined(() -> {
			codes();
			badCodes();
			if (Schematic.available()) schematic();
			restocks();
		});
	}

	/** Made on the client, as items from its inventory are. */
	private static ItemStack gear(Item item, Map<ResourceKey<Enchantment>, Integer> enchantments) {
		ItemStack stack = new ItemStack(item);
		var all = tracker().registries().lookupOrThrow(Registries.ENCHANTMENT);
		EnchantmentHelper.updateEnchantments(stack, set -> enchantments.forEach((enchantment, level) -> set.set(all.getOrThrow(enchantment), level)));
		return stack;
	}

	private static List<String> lines(Kit kit) {
		return kit.lines.stream().map(line -> line.count + " " + line.thing()).toList();
	}

	private void codes() {
		String[] code = new String[1];
		List<String> before = context.computeOnClient(client -> {
			Kit kit = tracker().kit();
			kit.lines.clear();
			kit.name = "Duels ⚔";
			kit.wanted = 7;
			kit.add(gear(Items.DIAMOND_SWORD, Map.of(Enchantments.SHARPNESS, 5, Enchantments.MENDING, 1, Enchantments.UNBREAKING, 3)), 1);
			kit.add(gear(Items.NETHERITE_CHESTPLATE, Map.of(Enchantments.PROTECTION, 4)), 1);
			kit.add(new ItemStack(Items.GOLDEN_APPLE), 64);
			kit.add(new ItemStack(Items.TOTEM_OF_UNDYING), 3);
			tracker().changed();
			code[0] = KitCode.write(kit, tracker().registries());
			return lines(kit);
		});
		System.out.println("RESULT code " + code[0].length() + " " + code[0]);
		openScreen("key.kittracker.open");
		clickButton("Kit");
		clickButton("Share");
		context.waitTicks(3);
		context.takeScreenshot("share");
		clickButton("Copy \"Duels ⚔\" as a code");
		context.takeScreenshot("share-copied");
		context.runOnClient(client -> client.keyboardHandler.setClipboard("yo use this one: " + code[0] + " its good"));
		clickButton("Add the kit you copied");
		check("a copied kit comes back the same", () -> context.computeOnClient(client -> tracker().settings().kits.size() == 2 && tracker().settings().current == 1
				&& tracker().kit().name.equals("Duels ⚔") && tracker().kit().wanted == 7 && tracker().kit().lines.size() == 4 && lines(tracker().kit()).equals(before)));
		context.takeScreenshot("share-added");
		close();
	}

	private void badCodes() {
		context.runOnClient(client -> {
			String good = KitCode.write(tracker().kit(), tracker().registries());
			for (String text : List.of("", "hello", "KIT1-", "KIT1-abc", good.substring(0, good.length() / 2), "KIT1-" + "A".repeat(5000), good.replace("KIT1-", "KIT1-x"))) {
				Kit kit = KitCode.read(text, tracker().registries());
				if (kit != null) throw new AssertionError("Read a kit from " + text);
			}
			client.keyboardHandler.setClipboard("nothing useful");
		});
		openScreen("key.kittracker.open");
		clickButton("Kit");
		clickButton("Share");
		clickButton("Add the kit you copied");
		context.takeScreenshot("share-no-code");
		check("a bad code changes nothing", () -> context.computeOnClient(client -> tracker().settings().kits.size() == 2));
		close();
	}

	private void schematic() {
		BlockPos from = new BlockPos(2, 101, 6);
		onServer(() -> {
			for (int x = 0; x < 4; x++) for (int y = 0; y < 2; y++) level().setBlockAndUpdate(from.offset(x, y, 0), Blocks.STONE_BRICKS.defaultBlockState());
			level().setBlockAndUpdate(from.offset(0, 2, 0), Blocks.TORCH.defaultBlockState());
			level().setBlockAndUpdate(from.offset(1, 2, 0), Blocks.CHEST.defaultBlockState());
		});
		context.waitTicks(10);
		context.runOnClient(client -> Schematic.copy(client.level, from, from.offset(3, 2, 0), from.offset(0, 0, 3), "Little wall"));
		// Two of the eight bricks are already there.
		onServer(() -> {
			level().setBlockAndUpdate(from.offset(0, 0, 3), Blocks.STONE_BRICKS.defaultBlockState());
			level().setBlockAndUpdate(from.offset(1, 0, 3), Blocks.STONE_BRICKS.defaultBlockState());
		});
		context.waitTicks(20);
		openScreen("key.kittracker.open");
		clickButton("Kit");
		clickButton("Share");
		clickButton("Add the schematic you are building");
		check("the schematic becomes a kit", () -> context.computeOnClient(client -> tracker().kit().name.equals("Little wall") && tracker().kit().count(new ItemStack(Items.TORCH)) == 1
				&& tracker().kit().count(new ItemStack(Items.CHEST)) == 1));
		eventually("without the blocks that are already placed", 200, () -> context.computeOnClient(client -> tracker().kit().count(new ItemStack(Items.STONE_BRICKS)) == 6));
		context.waitTicks(5);
		context.takeScreenshot("schematic-kit");
		close();
		onServer(() -> {
			for (int x = 0; x < 4; x++) for (int y = 0; y < 2; y++) level().setBlockAndUpdate(from.offset(x, y, 3), Blocks.STONE_BRICKS.defaultBlockState());
		});
		context.waitTicks(20);
		openScreen("key.kittracker.open");
		clickButton("Kit");
		clickButton("Share");
		clickButton("Add the schematic you are building");
		eventually("adding it again updates the same kit", 200, () -> context.computeOnClient(client -> tracker().kit().name.equals("Little wall") && tracker().settings().kits.size() == 3
				&& tracker().kit().count(new ItemStack(Items.STONE_BRICKS)) == 0 && tracker().kit().count(new ItemStack(Items.CHEST)) == 1));
		close();
		context.runOnClient(client -> Schematic.removeAll());
		openScreen("key.kittracker.open");
		clickButton("Kit");
		clickButton("Share");
		clickButton("Add the schematic you are building");
		context.takeScreenshot("share-no-schematic");
		check("without a placement it says so", () -> screenName().equals("ShareScreen"));
		close();
	}

	/** A villager with its workstation next to it, on a day that goes on. */
	private void restocks() {
		// Stick Trader would sell the sticks before this test does.
		if (FabricLoader.getInstance().isModLoaded("sticktrader")) context.getInput().pressKey(InputConstants.KEY_H);
		command("time set 2500");
		command("gamerule advance_time true");
		BlockPos table = new BlockPos(-4, 101, 6);
		onServer(() -> {
			level().setBlockAndUpdate(table, Blocks.FLETCHING_TABLE.defaultBlockState());
			// A cell of one block, as in a trading hall.
			for (BlockPos wall : List.of(new BlockPos(-5, 101, 5), new BlockPos(-3, 101, 5), new BlockPos(-4, 101, 4), new BlockPos(-5, 102, 5), new BlockPos(-3, 102, 5), new BlockPos(-4, 103, 5), new BlockPos(-4, 102, 6))) level().setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
		});
		Villager fletcher = villager(-3.5, 5.5, VillagerProfession.FLETCHER, 1, buys(32, Items.STICK), sells(1, new ItemStack(Items.ARROW, 16), 12));
		onServer(() -> {
			fletcher.setNoAi(false);
			fletcher.refreshBrain(level());
		});
		context.waitTicks(40);
		give(new ItemStack(Items.STICK, 64), new ItemStack(Items.STICK, 64), new ItemStack(Items.STICK, 64), new ItemStack(Items.STICK, 64), new ItemStack(Items.STICK, 64), new ItemStack(Items.STICK, 64), new ItemStack(Items.STICK, 64), new ItemStack(Items.STICK, 64));
		for (int round = 1; round <= 3; round++) {
			int number = round;
			onServer(() -> {
				for (MerchantOffer offer : fletcher.getOffers()) while (offer.getUses() < offer.getMaxUses() - 1) offer.increaseUses();
			});
			onServer(() -> player().teleportTo(-3.5, 101, 3.5));
			context.waitTicks(5);
			context.getInput().lookAt(new BlockPos(-4, 102, 5));
			use();
			context.waitFor(client -> client.player.containerMenu instanceof MerchantMenu menu && !menu.getOffers().isEmpty());
			context.waitTicks(3);
			sellOnce();
			close();
			context.waitTicks(3);
			int predicted = context.computeOnClient(client -> trader(fletcher).restocksIn());
			long from = server.computeOnServer(s -> level().getGameTime());
			check("sold out, round " + round, () -> context.computeOnClient(client -> trader(fletcher).soldOut(trader(fletcher).offers.getFirst())));
			context.takeScreenshot("restock-clock-" + round);
			if (round == 1) {
				long restocked = 0;
				for (int i = 0; i < 900 && restocked == 0; i++) {
					context.waitTick();
					restocked = server.computeOnServer(s -> fletcher.getOffers().getFirst().getUses() == 0 ? level().getGameTime() : 0);
				}
				long took = restocked - from;
				System.out.println("RESULT timing round 1: predicted " + predicted + ", took " + took);
				check("the first restock comes about when the clock says", () -> took > 0 && Math.abs(took - predicted) < 700);
				eventually("and then the label shows the trade again", 500, () -> context.computeOnClient(client -> !trader(fletcher).soldOut(trader(fletcher).offers.getFirst())));
			} else {
				System.out.println("RESULT timing round " + number + ": predicted " + predicted);
				check(round == 2 ? "the second restock takes two minutes" : "the third restock waits for the next day", () -> number == 2 ? predicted > 2400 && predicted < 3000 : predicted > 10_000);
				// Too long to wait for here.
				onServer(() -> fletcher.restock());
			}
		}
	}

	private void sellOnce() {
		context.runOnClient(client -> {
			MerchantMenu menu = (MerchantMenu) client.player.containerMenu;
			menu.setSelectionHint(0);
			menu.tryMoveItems(0);
			client.player.connection.send(new ServerboundSelectTradePacket(0));
			client.gameMode.handleContainerInput(menu.containerId, 2, 0, ContainerInput.QUICK_MOVE, client.player);
		});
		context.waitTicks(5);
	}

	private static Trader trader(Villager villager) {
		return tracker().traders().get(villager.getUUID());
	}
}
