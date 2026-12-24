package sticktrader.test;

import io.netty.channel.Channel;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.village.ReputationEventType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerData;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.npc.villager.VillagerType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.GameType;

/** Plays the mod for real: a 26.3 client joined to a 26.3 dedicated server over the network. */
@SuppressWarnings("UnstableApiUsage")
public class StickTraderClientTest implements FabricClientGameTest {
	private static final double Y = 100;

	private ClientGameTestContext context;
	private TestDedicatedServerContext server;
	private TestDedicatedServerConnection connection;
	private String lag = "";
	private final List<String> failures = new ArrayList<>();

	@Override
	public void runTest(ClientGameTestContext context) {
		this.context = context;
		Properties properties = new Properties();
		properties.setProperty("level-type", "minecraft:flat");
		properties.setProperty("spawn-protection", "0");
		try (TestDedicatedServerContext server = context.worldBuilder().createServer(properties);
				TestDedicatedServerConnection connection = server.connect()) {
			this.server = server;
			this.connection = connection;
			connection.waitForChunksDownload();
			server.runCommand("fill -40 99 -10 40 99 10 minecraft:stone");
			server.runCommand("gamerule advance_time false");

			oneStackOfLogsSellsOutOneFletcher();
			clicksThroughSeveralFletchers();
			crampedInventoryStillSellsOut();
			curedPriceLosesNothing();
			demandPriceLosesNothing();
			fullBagOfSticksLosesNothing();
			fullInventoryIsLeftAlone();
			namedStickIsNeverSold();
			sneakingKeepsTheTradesOpen();
			otherVillagersAreUntouched();
			logsStayLogsAwayFromFletchers();
			pausedItIsNotBusyForever();
			toggleKeyTurnsItOff();
			tradeLimitKeepsThePriceDown();
			openingScreensMidCraftLosesNothing();
			walkingPastSellsToEveryFletcher();

			addLag(50);
			walkingPastSellsToEveryFletcher();
			oneStackOfLogsSellsOutOneFletcher();
			clicksThroughSeveralFletchers();
			crampedInventoryStillSellsOut();
			openingScreensMidCraftLosesNothing();
		}
		if (!failures.isEmpty()) throw new AssertionError(String.join("\n", failures));
	}

	private void oneStackOfLogsSellsOutOneFletcher() {
		reset(1);
		fill(Items.SPRUCE_LOG, 1);
		int crafting = waitForItem(Items.STICK, 512);
		int trading = clickFletcher(0, 16);
		check("one stack", () -> emeralds() == 16 && total(Items.STICK) == 0 && total(Items.SPRUCE_LOG) == 0);
		context.takeScreenshot("sold" + lag.replace(' ', '-'));
		fill(Items.STICK, 8);
		click(0);
		context.waitTicks(20);
		check("sold out", () -> !tradesOpen() && emeralds() == 16 && total(Items.STICK) == 512);
		System.out.println("RESULT timing" + lag + ": 64 logs to 512 sticks in " + crafting + " ticks, 16 trades in " + trading + " ticks");
	}

	private void clicksThroughSeveralFletchers() {
		reset(6);
		fill(Items.SPRUCE_LOG, 20);
		int ticks = 0;
		for (int i = 0; i < 6; i++) ticks += clickFletcher(i, 16 * (i + 1));
		check("six fletchers", () -> emeralds() == 96 && wood() == 20 * 64 * 8 - 96 * 32);
		System.out.println("RESULT timing" + lag + ": six fletchers sold out in " + ticks + " ticks");
	}

	private void crampedInventoryStillSellsOut() {
		reset(1);
		fill(Items.OAK_LOG, 34);
		int ticks = clickFletcher(0, 16);
		check("two free slots", () -> emeralds() == 16 && wood() == 34 * 64 * 8 - 512);
		System.out.println("RESULT timing" + lag + ": cramped inventory sold out in " + ticks + " ticks");
	}

	private void curedPriceLosesNothing() {
		reset(1);
		server.runOnServer(s -> level().getEntities(EntityTypes.VILLAGER, v -> true)
				.forEach(villager -> villager.onReputationEventFrom(ReputationEventType.ZOMBIE_VILLAGER_CURED, player())));
		fill(Items.BIRCH_LOG, 1);
		clickFletcher(0, 16);
		check("cured price", () -> emeralds() == 16 && wood() == 512 - 16 * 26);
	}

	/** The first emerald takes the last slot, and 64 sticks are no multiple of the price. */
	private void fullBagOfSticksLosesNothing() {
		reset(1);
		server.runOnServer(s -> level().getEntities(EntityTypes.VILLAGER, v -> true)
				.forEach(villager -> villager.onReputationEventFrom(ReputationEventType.ZOMBIE_VILLAGER_CURED, player())));
		fill(Items.STICK, 36);
		clickFletcher(0, 16);
		check("full bag of sticks", () -> !tradesOpen() && emeralds() == 16 && wood() == 36 * 64 - 16 * 26);
		// With only two trades left there is no place for the rest.
		reset(1, 0, 14);
		server.runOnServer(s -> level().getEntities(EntityTypes.VILLAGER, v -> true)
				.forEach(villager -> villager.onReputationEventFrom(ReputationEventType.ZOMBIE_VILLAGER_CURED, player())));
		fill(Items.STICK, 36);
		context.waitTicks(5);
		click(0);
		context.waitTicks(20);
		check("full bag and too few trades", () -> emeralds() == 0 && wood() == 36 * 64);
		// Logs first become sticks, which leaves a slot.
		reset(1, 0, 14);
		server.runOnServer(s -> level().getEntities(EntityTypes.VILLAGER, v -> true)
				.forEach(villager -> villager.onReputationEventFrom(ReputationEventType.ZOMBIE_VILLAGER_CURED, player())));
		fill(Items.OAK_LOG, 20);
		waitForItem(Items.STICK, 64 * 8);
		context.waitTicks(80);
		clickFletcher(0, 2);
		check("crafted full and two trades", () -> !tradesOpen() && emeralds() == 2 && wood() == 20 * 512 - 2 * 26);
	}

	private void demandPriceLosesNothing() {
		reset(1, 16);
		fill(Items.MANGROVE_LOG, 3);
		clickFletcher(0, 16);
		check("demand price", () -> emeralds() == 16 && wood() == 3 * 512 - 16 * 57);
	}

	private void fullInventoryIsLeftAlone() {
		reset(1);
		fill(Items.SPRUCE_LOG, 36);
		context.waitTicks(20);
		click(0);
		context.waitTicks(20);
		check("full inventory", () -> tradesOpen() && total(Items.SPRUCE_LOG) == 36 * 64);
	}

	private void namedStickIsNeverSold() {
		reset(1);
		server.runOnServer(s -> {
			ItemStack wand = new ItemStack(Items.STICK);
			wand.set(DataComponents.CUSTOM_NAME, Component.literal("Wand"));
			player().getInventory().setItem(0, wand);
		});
		fill(Items.STICK, 10);
		context.waitTicks(5);
		click(0);
		context.waitTicks(20);
		check("named stick", () -> emeralds() == 0 && total(Items.STICK) >= 577);
	}

	private void sneakingKeepsTheTradesOpen() {
		reset(1);
		fill(Items.STICK, 8);
		context.waitTicks(5);
		context.getInput().holdKey(options -> options.keyShift);
		context.waitTicks(3);
		click(0);
		context.waitTicks(10);
		context.getInput().releaseKey(options -> options.keyShift);
		check("sneak click", () -> tradesOpen() && emeralds() == 0);
	}

	private void otherVillagersAreUntouched() {
		reset(0);
		spawn(0, VillagerProfession.FARMER, new MerchantOffer(new ItemCost(Items.WHEAT, 20), new ItemStack(Items.EMERALD), 16, 2, 0.05F));
		fill(Items.STICK, 8);
		context.waitTicks(5);
		click(0);
		context.waitTicks(10);
		check("farmer", () -> tradesOpen() && total(Items.STICK) == 512);
	}

	private void logsStayLogsAwayFromFletchers() {
		reset(0);
		fill(Items.SPRUCE_LOG, 2);
		context.waitTicks(40);
		check("away from fletchers", () -> total(Items.SPRUCE_LOG) == 128);
	}

	/** Other mods wait until it is not busy any more, also while they keep it paused. */
	private void pausedItIsNotBusyForever() {
		reset(0);
		spawn(0, VillagerProfession.NITWIT);
		fill(Items.SPRUCE_LOG, 1);
		FabricLoader.getInstance().getObjectShare().put("sticktrader:pause", true);
		click(0);
		context.waitTicks(2);
		boolean busy = isBusy();
		context.waitTicks(40);
		check("paused", () -> busy && !isBusy() && total(Items.STICK) == 0 && total(Items.SPRUCE_LOG) == 64);
		FabricLoader.getInstance().getObjectShare().put("sticktrader:pause", false);
	}

	private static boolean isBusy() {
		return Boolean.TRUE.equals(FabricLoader.getInstance().getObjectShare().get("sticktrader:busy"));
	}

	private void toggleKeyTurnsItOff() {
		reset(1);
		context.getInput().pressKey(options -> KeyMapping.get("key.sticktrader.toggle"));
		context.waitTicks(2);
		fill(Items.SPRUCE_LOG, 2);
		context.waitTicks(40);
		check("switched off", () -> total(Items.SPRUCE_LOG) == 128);
		context.getInput().pressKey(options -> KeyMapping.get("key.sticktrader.toggle"));
		waitForItem(Items.STICK, 1024);
		check("switched on again", () -> total(Items.STICK) == 1024);
	}

	private void tradeLimitKeepsThePriceDown() {
		reset(1);
		setConfig("{\"maxTradesPerRestock\": 8}");
		fill(Items.SPRUCE_LOG, 1);
		waitForItem(Items.STICK, 512);
		clickFletcher(0, 8);
		check("limit of 8", () -> emeralds() == 8 && wood() == 256);
		setConfig("{}");
	}

	private void openingScreensMidCraftLosesNothing() {
		reset(1);
		server.runCommand("setblock 0 101 -2 minecraft:chest");
		context.getInput().lookAt(180, 0);
		for (int delay = 0; delay < 8; delay++) {
			server.runOnServer(s -> player().getInventory().clearContent());
			context.waitTicks(10);
			fill(Items.SPRUCE_LOG, 3);
			context.waitTicks(delay);
			boolean chest = delay % 2 == 0;
			context.getInput().pressKey(options -> chest ? options.keyUse : options.keyInventory);
			context.waitTicks(10);
			context.runOnClient(client -> {
				if (client.gui.screen() != null) client.player.closeContainer();
			});
			waitForItem(Items.STICK, 3 * 512);
			check((chest ? "chest" : "inventory") + " opened after " + delay + " ticks", () -> total(Items.STICK) == 3 * 512);
		}
		server.runCommand("setblock 0 101 -2 minecraft:air");
	}

	/** Walks along seven villagers without a click: a farmer, a sold-out fletcher, one behind a wall and four that buy. */
	private void walkingPastSellsToEveryFletcher() {
		reset(4);
		spawn(-1, VillagerProfession.FARMER, new MerchantOffer(new ItemCost(Items.WHEAT, 20), new ItemStack(Items.EMERALD), 16, 2, 0.05F));
		MerchantOffer soldOut = new MerchantOffer(new ItemCost(Items.STICK, 32), Optional.empty(), new ItemStack(Items.EMERALD), 16, 16, 2, 0.05F, 0);
		spawn(4, VillagerProfession.FLETCHER, soldOut);
		spawn(5, VillagerProfession.FLETCHER, new MerchantOffer(new ItemCost(Items.STICK, 32), Optional.empty(), new ItemStack(Items.EMERALD), 0, 16, 2, 0.05F, 0));
		server.runCommand("fill 14 101 1 17 103 1 minecraft:stone");
		context.getInput().pressKey(options -> KeyMapping.get("key.sticktrader.walk"));
		server.runOnServer(s -> player().teleportTo(-5.5, Y, 0.5));
		context.getInput().lookAt(-90, 0);
		fill(Items.SPRUCE_LOG, 5);
		waitForItem(Items.STICK, 512);
		context.getInput().holdKey(options -> options.keyUp);
		int[] opened = new int[1];
		for (int i = 0; i < 300 && context.computeOnClient(client -> client.player.getX()) < 16; i++) {
			context.waitTick();
			if (tradesOpen()) opened[0]++;
		}
		context.getInput().releaseKey(options -> options.keyUp);
		context.waitTicks(20);
		check("walking past sells to every fletcher that buys", () -> !tradesOpen() && emeralds() == 64 && wood() == 5 * 512 - 4 * 512);
		context.takeScreenshot("walked-past" + lag.replace(' ', '-'));
		context.waitTicks(40);
		check("it leaves sold out villagers and walls alone", () -> !tradesOpen() && emeralds() == 64);
		context.getInput().pressKey(options -> KeyMapping.get("key.sticktrader.walk"));
		server.runCommand("fill 14 101 1 17 103 1 minecraft:air");
		context.waitTicks(2);
		server.runOnServer(s -> player().teleportTo(15.5, Y, 0.5));
		context.waitTicks(20);
		check("switched off it waits for a click again", () -> !tradesOpen() && emeralds() == 64);
	}

	// Helpers

	/** Writes the settings file, then turns the mod off and on so it reads them. */
	private void setConfig(String json) {
		context.getInput().pressKey(options -> KeyMapping.get("key.sticktrader.toggle"));
		context.waitTick();
		try {
			Files.writeString(FabricLoader.getInstance().getConfigDir().resolve("sticktrader.json"), json);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		context.getInput().pressKey(options -> KeyMapping.get("key.sticktrader.toggle"));
		context.waitTick();
	}

	/** Delays every packet by this long in both directions, like a server with twice that ping. */
	private void addLag(int millis) {
		context.runOnClient(client -> {
			channel(client.getConnection().getConnection()).pipeline().addFirst("lag", new ChannelDuplexHandler() {
				@Override
				public void channelRead(ChannelHandlerContext ctx, Object msg) {
					ctx.executor().schedule(() -> {
						ctx.fireChannelRead(msg);
						ctx.fireChannelReadComplete();
					}, millis, TimeUnit.MILLISECONDS);
				}

				@Override
				public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) {
					ctx.executor().schedule(() -> ctx.writeAndFlush(msg, promise), millis, TimeUnit.MILLISECONDS);
				}
			});
		});
		lag = " with " + millis * 2 + " ms ping";
	}

	private static Channel channel(Connection connection) {
		try {
			Field field = Connection.class.getDeclaredField("channel");
			field.setAccessible(true);
			return (Channel) field.get(connection);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private void check(String test, BooleanSupplier condition) {
		String name = test + lag;
		// The client predicts its trades, so give the server a moment to have the final say.
		connection.waitForServerboundPackets();
		context.waitTicks(5);
		boolean passed = condition.getAsBoolean();
		int dropped = server.computeOnServer(s -> level().getEntities(EntityTypes.ITEM, item -> true).size());
		String state = " emeralds=" + emeralds() + " wood=" + wood() + " dropped=" + dropped;
		System.out.println("RESULT " + (passed && dropped == 0 ? "PASS " : "FAIL ") + name + state);
		if (!passed || dropped != 0) {
			failures.add(name + state);
			context.takeScreenshot("fail-" + name.replace(' ', '-'));
		}
	}

	private void reset(int fletchers) {
		reset(fletchers, 0);
	}

	private void reset(int fletchers, int demand) {
		reset(fletchers, demand, 0);
	}

	private void reset(int fletchers, int demand, int uses) {
		context.runOnClient(client -> {
			if (client.gui.screen() != null) client.player.closeContainer();
		});
		connection.waitForServerboundPackets();
		server.runOnServer(s -> {
			level().getEntities(EntityTypes.VILLAGER, v -> true).forEach(v -> v.discard());
			level().getEntities(EntityTypes.ITEM, v -> true).forEach(ItemEntity::discard);
			player().setGameMode(GameType.SURVIVAL);
			player().getInventory().clearContent();
			player().teleportTo(0.5, Y, 0.5);
		});
		for (int i = 0; i < fletchers; i++) {
			MerchantOffer arrows = new MerchantOffer(new ItemCost(Items.EMERALD), new ItemStack(Items.ARROW, 16), 12, 1, 0.05F);
			MerchantOffer sticks = new MerchantOffer(new ItemCost(Items.STICK, 32), Optional.empty(), new ItemStack(Items.EMERALD), uses, 16, 2, 0.05F, demand);
			spawn(i, VillagerProfession.FLETCHER, arrows, sticks);
		}
		context.waitTicks(10);
	}

	private void spawn(int index, ResourceKey<VillagerProfession> profession, MerchantOffer... offers) {
		server.runOnServer(s -> {
			Villager villager = EntityTypes.VILLAGER.create(level(), EntitySpawnReason.COMMAND);
			villager.setNoAi(true);
			villager.setVillagerData(new VillagerData(
					level().registryAccess().lookupOrThrow(Registries.VILLAGER_TYPE).getOrThrow(VillagerType.PLAINS),
					level().registryAccess().lookupOrThrow(Registries.VILLAGER_PROFESSION).getOrThrow(profession), 1));
			MerchantOffers list = new MerchantOffers();
			list.addAll(List.of(offers));
			villager.setOffers(list);
			villager.snapTo(index * 3 + 0.5, Y, 2.5, 180, 0);
			level().addFreshEntity(villager);
		});
	}

	private void fill(Item item, int stacks) {
		server.runOnServer(s -> {
			for (int i = 0; i < stacks; i++) player().getInventory().add(new ItemStack(item, 64));
		});
	}

	/** Walks up to a fletcher and right-clicks once, like a player would. */
	private void click(int index) {
		server.runOnServer(s -> player().teleportTo(index * 3 + 0.5, Y, 0.5));
		context.waitTicks(5);
		context.getInput().lookAt(0, 0);
		context.waitTicks(1);
		context.getInput().pressKey(options -> options.keyUse);
	}

	/** Returns the ticks from the click until the emeralds are in and the screen is closed. */
	private int clickFletcher(int index, int emeraldsAfter) {
		click(index);
		try {
			return context.waitFor(client -> client.gui.screen() == null
					&& client.player.getInventory().countItem(Items.EMERALD) >= emeraldsAfter, 400);
		} catch (AssertionError e) {
			return -1;
		}
	}

	private int waitForItem(Item item, int count) {
		try {
			return context.waitFor(client -> client.player.getInventory().countItem(item) >= count, 400);
		} catch (AssertionError e) {
			return -1;
		}
	}

	private boolean tradesOpen() {
		return context.computeOnClient(client -> client.gui.screen() instanceof MerchantScreen);
	}

	/** Counts what the server holds, the only count that matters. */
	private int total(Item item) {
		return server.computeOnServer(s -> player().getInventory().countItem(item)
				+ player().inventoryMenu.getInputGridSlots().stream().map(slot -> slot.getItem()).filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum());
	}

	private int emeralds() {
		return total(Items.EMERALD);
	}

	/** All logs, planks and sticks, counted in sticks. */
	private int wood() {
		return server.computeOnServer(s -> {
			int sum = 0;
			for (ItemStack stack : player().getInventory().getNonEquipmentItems()) {
				if (stack.is(ItemTags.LOGS)) sum += stack.getCount() * 8;
				if (stack.is(ItemTags.PLANKS)) sum += stack.getCount() * 2;
				if (stack.is(Items.STICK)) sum += stack.getCount();
			}
			return sum;
		});
	}

	private ServerPlayer player() {
		return connection.getServerPlayer();
	}

	private ServerLevel level() {
		return connection.getServerLevel();
	}
}
