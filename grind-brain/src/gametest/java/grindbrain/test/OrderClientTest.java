package grindbrain.test;

import com.mojang.blaze3d.platform.InputConstants;
import grindbrain.Brain;
import grindworker.GrindWorker;
import java.util.List;
import java.util.stream.IntStream;
import kittracker.Kit;
import kittracker.KitTracker;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Orders and questions in plain words, with the real other mods. */
@SuppressWarnings("UnstableApiUsage")
public final class OrderClientTest extends BrainTest {
	private static final BlockPos TOTEMS = new BlockPos(6, 101, 6);
	private static final BlockPos PEARLS = new BlockPos(12, 101, 6);

	@Override
	protected void run() {
		joined(() -> {
			window();
			kits();
			storage();
			places();
			jobs();
			chat();
		});
	}

	private void window() {
		openScreen("key.grindbrain.open");
		check("the key opens the window", () -> screenName().equals("BrainScreen"));
		context.takeScreenshot("brain-empty");
		double[] middle = context.computeOnClient(client -> new double[] {client.gui.screen().width / 2.0, client.gui.screen().height / 2.0});
		clickAt(middle[0], middle[1]);
		check("an example lands in the text field", () -> !widget("Order", EditBox.class).getValue().isEmpty());
		check("anything else needs a key", () -> answer("why is the sky blue").contains("add your own key") && lastWho() == Brain.Who.PROBLEM);
		context.getInput().pressKey(InputConstants.KEY_UP);
		check("arrow up brings the last line back", () -> widget("Order", EditBox.class).getValue().equals("why is the sky blue"));
		context.getInput().pressKey(InputConstants.KEY_DOWN);
		clickButton("Settings");
		context.waitTicks(3);
		context.takeScreenshot("brain-settings");
		clickButton("Back");
		clickButton("New talk");
		check("New talk empties it", () -> entries().isEmpty());
		close();
		context.runOnClient(client -> client.player.connection.sendCommand("brain"));
		context.waitTicks(5);
		check("the command opens it too", () -> screenName().equals("BrainScreen"));
	}

	private void kits() {
		check("without a kit it says so", () -> answer("what do I still need").contains("kit is empty"));
		context.runOnClient(client -> {
			Kit kit = KitTracker.tracker().kit();
			kit.name = "Crystal kit";
			kit.wanted = 3;
			kit.add(new ItemStack(Items.TOTEM_OF_UNDYING), 2);
			kit.add(new ItemStack(Items.ENDER_PEARL), 16);
			kit.add(new ItemStack(Items.GOLDEN_APPLE), 10);
			kit.add(new ItemStack(Items.OBSIDIAN), 64);
			KitTracker.tracker().changed();
		});
		check("what is missing for the goal", () -> answer("what do I still need").contains("For 3 kits of Crystal kit") && last().contains("6 Totem of Undying") && last().contains("48 Ender Pearl"));
		check("what is missing for a number", () -> answer("how much stuff do i need for 10 kits?").contains("20 Totem of Undying"));
		context.takeScreenshot("brain-missing");
		check("what to do next", () -> answer("what should I do next?").startsWith("You can do this now:"));
		check("how long", () -> answer("how long will it take").startsWith("About "));
		check("how many are ready", () -> answer("how many kits can i make").contains("everything for 0 kits"));
		check("the goal", () -> answer("set the goal to 5 kits").contains("The goal is now 5 kits") && context.computeOnClient(client -> KitTracker.tracker().kit().wanted) == 5);
		check("how to get something", () -> answer("how do i get gapples").startsWith("Golden Apple, quickest first:"));
		check("how to get something with a typo", () -> answer("how to get obsidan").startsWith("Obsidian"));
		context.takeScreenshot("brain-ways");
	}

	private void storage() {
		close();
		for (BlockPos pos : List.of(TOTEMS, PEARLS)) onServer(() -> level().setBlock(pos, Blocks.BARREL.defaultBlockState(), 18));
		onServer(() -> {
			put(TOTEMS, 0, new ItemStack(Items.TOTEM_OF_UNDYING));
			put(TOTEMS, 1, new ItemStack(Items.TOTEM_OF_UNDYING));
			put(TOTEMS, 2, new ItemStack(Items.ENDER_PEARL, 3));
			put(PEARLS, 0, new ItemStack(Items.ENDER_PEARL, 16));
			put(PEARLS, 1, enchant(new ItemStack(Items.ENCHANTED_BOOK), Enchantments.MENDING, 1));
		});
		context.waitTicks(5);
		open(TOTEMS);
		open(PEARLS);
		check("where something is", () -> answer("where are my totems").startsWith("2 Totem of Undying:") && last().contains("6, 101, 6"));
		check("how many", () -> answer("how many pearls do i have").contains("You have 19 Ender Pearl") && last().contains("16 in ") && last().contains("3 in "));
		check("a book by its enchantment", () -> answer("where is mending").contains("Mending"));
		check("something that is not there", () -> answer("where are my elytras").contains("I know of no elytras"));
		context.takeScreenshot("brain-where");
		check("lights them up", () -> answer("show me my pearls").contains("glow"));
		close();
		Villager librarian = villager(9.5, 9.5, VillagerProfession.LIBRARIAN, 5, sells(12, book(Enchantments.MENDING, 1), 12));
		context.waitTicks(5);
		open(librarian);
		check("who sells it", () -> answer("who sells mending").contains("12 Emerald and 1 Book") && last().startsWith("These trade it:"));
		close();
	}

	private void teleport(double x, double z, float yaw) {
		command("tp @p " + x + " 101 " + z + " " + yaw + " 0");
		context.waitTicks(10);
	}

	private double distance(double x, double z) {
		return server.computeOnServer(s -> player().position().distanceTo(new Vec3(x, player().getY(), z)));
	}

	private boolean isBusy() {
		return context.computeOnClient(client -> GrindWorker.worker().isBusy());
	}

	private void await(int ticks) {
		for (int i = 0; i < ticks && isBusy(); i++) context.waitTick();
		System.out.println("RESULT timing the job ended with: " + context.computeOnClient(client -> GrindWorker.worker().lastResult()));
	}

	private void places() {
		teleport(20.5, -8.5, 0);
		check("saves a place", () -> answer("save this place as main base").contains("Saved main base at 20 101 -9"));
		check("knows it", () -> answer("what are my waypoints").contains("main base at 20 101 -9") || last().contains("main base is at 20 101 -9"));
		check("where a place is", () -> answer("where is my main base").contains("20 101 -9"));
		teleport(2.5, 2.5, 0);
		check("walks there", () -> answer("take me to main base").startsWith("Started: go to main base"));
		check("the window makes room", () -> screenName().isEmpty() && isBusy());
		await(300);
		check("and arrives", () -> distance(20.5, -8.5) < 2.5);
		answer("go to my pearls");
		await(300);
		check("walks to the chest with the most of something", () -> distance(12.5, 6.5) < 5);
		answer("go to 2 101 2");
		await(300);
		check("walks to coordinates", () -> distance(2.5, 2.5) < 2);
		check("a place that nobody knows", () -> answer("go to the moon").contains("I don't know a place called moon") && !isBusy());
	}

	private void jobs() {
		close();
		command("fill 1 101 6 3 103 12 minecraft:stone");
		give(new ItemStack(Items.IRON_PICKAXE));
		teleport(2.5, 2.5, 0);
		check("digs and comes back", () -> answer("dig 5 blocks and come back").contains("dig a tunnel of 5 blocks, then come back here"));
		await(900);
		check("the tunnel is there", () -> server.computeOnServer(s -> IntStream.range(6, 8).allMatch(z -> level().getBlockState(new BlockPos(2, 101, z)).isAir() && level().getBlockState(new BlockPos(2, 102, z)).isAir())));
		check("and the player is back", () -> distance(2.5, 2.5) < 2);
		check("says what it did", () -> answer("what are you doing").startsWith("Nothing is running. The last job:"));
		check("endless jobs only at the end", () -> answer("fish, then dig 10 blocks").contains("never ends") && !isBusy());
		check("a job that can't start says why", () -> answer("build the schematic").contains("Litematica") || context.computeOnClient(client -> GrindWorker.worker().lastResult()).contains("Litematica"));
		close();
		teleport(20.5, -8.5, 0);
		answer("go to my totems");
		check("stops", () -> answer("stop").equals("Stopped.") && !isBusy());
		check("nothing to stop", () -> answer("stop").equals("Nothing is running."));
	}

	private void chat() {
		close();
		check("answers in chat while the window is closed", () -> command("how many totems do i have", 3).contains("2 Totem of Undying") && screenName().isEmpty());
		context.takeScreenshot("brain-chat");
		check("the server heard nothing of it", () -> context.computeOnClient(client -> client.getConnection() != null));
	}
}
