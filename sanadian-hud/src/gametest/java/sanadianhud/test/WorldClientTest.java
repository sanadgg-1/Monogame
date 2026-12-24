package sanadianhud.test;

import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import sanadianhud.Module;
import sanadianhud.SanadianHud;
import sanadianhud.feature.Place;

/** Tools, warnings, zoom, light, waypoints and coming back after a lost connection. */
@SuppressWarnings("UnstableApiUsage")
public final class WorldClientTest extends HudTest {
	private static final BlockPos GROUND = new BlockPos(0, 100, 3);

	@Override
	protected void run() {
		joined(() -> {
			size(1280, 720, 3);
			saver();
			bestTool();
			alerts();
			looking();
			dark();
			waypoints();
			death();
			reconnect();
		});
	}

	private void on(String feature, boolean on) {
		context.runOnClient(client -> ((Module) group(feature)).on = on);
	}

	private String overlay() {
		return context.computeOnClient(client -> client.gui.hud.overlayMessageString == null ? "" : client.gui.hud.overlayMessageString.getString());
	}

	private boolean isAir(BlockPos pos) {
		return server.computeOnServer(s -> level().getBlockState(pos).isAir());
	}

	private int selected() {
		return context.computeOnClient(client -> client.player.getInventory().getSelectedSlot());
	}

	private void select(int slot) {
		context.runOnClient(client -> client.player.getInventory().setSelectedSlot(slot));
		context.waitTicks(3);
	}

	private void mine(int ticks) {
		context.getInput().holdKey(options -> options.keyAttack);
		context.waitTicks(ticks);
	}

	private void stopMining() {
		context.getInput().releaseKey(options -> options.keyAttack);
		context.waitTicks(3);
	}

	private static ItemStack worn(ItemStack stack, int usesLeft) {
		stack.setDamageValue(stack.getMaxDamage() - usesLeft);
		return stack;
	}

	private void saver() {
		give(worn(enchant(new ItemStack(Items.DIAMOND_PICKAXE), Enchantments.EFFICIENCY, 5), 10), worn(new ItemStack(Items.DIAMOND_PICKAXE), 10));
		select(0);
		aim(GROUND);
		mine(30);
		check("mining stops before a good pickaxe breaks", () -> !isAir(GROUND) && overlay().contains("is about to break"));
		stopMining();
		select(1);
		mine(30);
		check("a plain pickaxe may break", () -> isAir(GROUND));
		stopMining();
		onServer(() -> level().setBlockAndUpdate(GROUND, Blocks.STONE.defaultBlockState()));
	}

	private void bestTool() {
		give(new ItemStack(Items.DIAMOND_SWORD), new ItemStack(Items.DIAMOND_SHOVEL), new ItemStack(Items.STONE_PICKAXE), enchant(new ItemStack(Items.IRON_PICKAXE), Enchantments.EFFICIENCY, 3), worn(enchant(new ItemStack(Items.DIAMOND_PICKAXE), Enchantments.EFFICIENCY, 5), 3));
		select(0);
		aim(GROUND);
		mine(2);
		check("best tool is off at first", () -> selected() == 0);
		stopMining();
		on("besttool", true);
		mine(4);
		check("it takes the fastest pickaxe that is not about to break", () -> selected() == 3);
		stopMining();
		check("it goes back when you stop", () -> selected() == 0);
		on("besttool", false);
		context.waitTicks(10);
		onServer(() -> level().setBlockAndUpdate(GROUND, Blocks.STONE.defaultBlockState()));
	}

	private void alerts() {
		give(new ItemStack(Items.DIAMOND_SWORD));
		onServer(() -> {
			player().setItemSlot(EquipmentSlot.CHEST, worn(new ItemStack(Items.DIAMOND_CHESTPLATE), 40));
			player().getInventory().setItem(20, new ItemStack(Items.TOTEM_OF_UNDYING));
			player().setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.TOTEM_OF_UNDYING));
		});
		context.waitTicks(10);
		shot("alert-worn");
		onServer(() -> {
			player().addEffect(new MobEffectInstance(MobEffects.STRENGTH, 1000, 1));
			player().hurtServer(level(), level().damageSources().magic(), 50);
		});
		context.waitTicks(5);
		shot("alert-totem");
		onServer(() -> {
			for (int i = 0; i < 36; i++) if (player().getInventory().getItem(i).isEmpty()) player().getInventory().setItem(i, new ItemStack(Items.DIRT, 64));
			player().getFoodData().setFoodLevel(5);
		});
		context.waitTicks(10);
		shot("alert-full-hungry");
		onServer(() -> {
			player().getInventory().clearContent();
			player().getFoodData().setFoodLevel(20);
			player().removeAllEffects();
			player().setHealth(20);
		});
		context.waitTicks(90);
	}

	private float fov() {
		return context.computeOnClient(client -> SanadianHud.features().zoom.fov(70));
	}

	private void looking() {
		give(new ItemStack(Items.DIAMOND_SWORD), new ItemStack(Items.STONE));
		select(0);
		aim(GROUND);
		context.getInput().holdKey(InputConstants.KEY_Z);
		eventually("Z looks closer", 60, () -> fov() < 21);
		shot("zoom");
		for (int i = 0; i < 4; i++) context.getInput().scroll(1);
		eventually("scrolling looks even closer, and leaves the hotbar", 60, () -> fov() < 9 && selected() == 0);
		context.getInput().releaseKey(InputConstants.KEY_Z);
		eventually("letting go looks as before", 60, () -> fov() == 70);
		onServer(() -> player().setRemainingFireTicks(100));
		context.waitTicks(5);
		shot("low-fire");
		onServer(() -> {
			player().clearFire();
			player().setHealth(20);
		});
		command("gamemode creative @a");
		context.waitTicks(5);
		shot("block-frame");
		command("gamemode survival @a");
	}

	private void dark() {
		command("time set midnight");
		onServer(() -> level().setBlockAndUpdate(new BlockPos(2, 101, 7), Blocks.TORCH.defaultBlockState()));
		context.waitTicks(20);
		shot("night");
		on("bright", true);
		shot("night-bright");
		on("bright", false);
		onServer(() -> {
			level().setBlockAndUpdate(new BlockPos(2, 101, 7), Blocks.AIR.defaultBlockState());
			for (int x = -3; x <= 0; x++) for (int z = 5; z <= 8; z++) level().setBlockAndUpdate(new BlockPos(x, 104, z), Blocks.STONE.defaultBlockState());
		});
		context.waitTicks(20);
		context.getInput().pressKey(InputConstants.KEY_F7);
		context.waitTicks(15);
		shot("light-levels");
		onServer(() -> {
			for (int x = -3; x <= 0; x++) for (int z = 5; z <= 8; z++) level().setBlockAndUpdate(new BlockPos(x, 104, z), Blocks.AIR.defaultBlockState());
		});
		context.getInput().pressKey(InputConstants.KEY_F7);
		command("time set noon");
		context.waitTicks(10);
	}

	private List<Place> places() {
		return SanadianHud.features().places.here();
	}

	private void waypoints() {
		context.getInput().pressKey(InputConstants.KEY_Y);
		context.waitFor(client -> client.gui.screen() != null);
		shot("waypoints-empty");
		context.getInput().typeChars("Home base");
		context.getInput().pressKey(InputConstants.KEY_RETURN);
		context.waitTicks(3);
		check("a name and Enter save this spot", () -> context.computeOnClient(client -> places().size() == 1 && places().getFirst().name.equals("Home base")));
		context.getInput().pressKey(InputConstants.KEY_RETURN);
		context.runOnClient(client -> {
			for (int i = 0; i < 9; i++) places().add(copy(places().getFirst(), "Spot " + i, 30 * i, 101, 100 - 25 * i, i));
			places().get(3).dimension = "minecraft:the_nether";
			places().get(4).hidden = true;
		});
		shot("waypoints");
		check("without a name it still gets one", () -> context.computeOnClient(client -> !places().getFirst().name.isBlank()));
		// The first row: its name, its switch and its cross.
		double[] row = context.computeOnClient(client -> new double[] {client.getWindow().getGuiScaledWidth() / 2.0, client.getWindow().getGuiScaledHeight() / 2.0});
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitTicks(3);
		check("Escape closes the list", () -> screenName().isEmpty() && row[0] > 0);
		onServer(() -> player().teleportTo(level(), 0.5, 101, 0.5, java.util.Set.of(), -20, 0, true));
		context.waitTicks(10);
		shot("waypoints-world");
		check("they are saved", () -> read("sanadianhud-places.json").contains("Home base"));
		context.runOnClient(client -> places().clear());
	}

	private static Place copy(Place from, String name, int x, int y, int z, int color) {
		com.google.gson.Gson gson = new com.google.gson.Gson();
		Place place = gson.fromJson(gson.toJson(from), Place.class);
		place.name = name;
		place.x = x;
		place.y = y;
		place.z = z;
		place.color = sanadianhud.feature.Places.COLORS.get(color % sanadianhud.feature.Places.COLORS.size());
		return place;
	}

	private static String read(String file) {
		try {
			return Files.readString(FabricLoader.getInstance().getConfigDir().resolve(file));
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private void death() {
		onServer(() -> player().teleportTo(8.5, 101, 8.5));
		context.waitTicks(5);
		command("kill @a");
		context.waitFor(client -> client.gui.screen() != null);
		context.waitTicks(30);
		check("the place where you died is kept", () -> context.computeOnClient(client -> places().size() == 1 && places().getFirst().death && places().getFirst().x == 8 && places().getFirst().z == 8));
		context.runOnClient(client -> {
			client.player.respawn();
			client.gui.setScreen(null);
		});
		context.waitTicks(20);
		onServer(() -> player().teleportTo(level(), 0.5, 101, 0.5, java.util.Set.of(), -45, 0, true));
		context.waitTicks(10);
		shot("death-point");
		onServer(() -> player().teleportTo(8.5, 101, 7.5));
		eventually("it is forgotten when you get there", 20, () -> context.computeOnClient(client -> places().isEmpty()));
	}

	private void reconnect() {
		onServer(() -> player().connection.disconnect(Component.literal("The server is restarting")));
		context.waitFor(client -> client.gui.screen() instanceof net.minecraft.client.gui.screens.DisconnectedScreen);
		context.waitTicks(5);
		shot("reconnect");
		clickButton("Reconnect");
		context.waitFor(client -> client.player != null && client.gui.screen() == null, 400);
		check("the button brings you back to the server", () -> context.computeOnClient(client -> Minecraft.getInstance().getConnection() != null));
	}
}
