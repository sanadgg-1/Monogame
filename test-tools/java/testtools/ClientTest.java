package testtools;

import com.mojang.blaze3d.platform.InputConstants;
import io.netty.channel.Channel;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.ServerSocket;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.Connection;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/** A real client joined to a real dedicated server, with real clicks and optional lag. */
@SuppressWarnings("UnstableApiUsage")
public abstract class ClientTest implements FabricClientGameTest {
	protected ClientGameTestContext context;
	protected TestDedicatedServerContext server;
	/** Set to milliseconds to play every test on a slow connection. */
	private static final String LAG = System.getenv("LAG");

	protected TestDedicatedServerConnection connection;
	protected RegistryAccess registries;
	private final List<String> failures = new ArrayList<>();

	/** Runs on a flat world with a stone floor at y 100. Set the environment variable ONLY to run one class. */
	@Override
	public final void runTest(ClientGameTestContext context) {
		String only = System.getenv("ONLY");
		if (only != null && !only.isBlank() && !getClass().getSimpleName().equals(only)) return;
		this.context = context;
		Properties properties = new Properties();
		properties.setProperty("level-type", "minecraft:flat");
		properties.setProperty("spawn-protection", "0");
		properties.setProperty("server-port", String.valueOf(freePort()));
		try (TestDedicatedServerContext server = context.worldBuilder().createServer(properties)) {
			this.server = server;
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamerule spawn_mobs false");
			server.runCommand("forceload add 0 0");
			run();
		}
		System.out.println("RESULT " + (failures.isEmpty() ? "ALL PASSED " : failures.size() + " FAILED ") + getClass().getSimpleName());
		if (!failures.isEmpty()) throw new AssertionError(String.join("\n", failures));
	}

	/** Lets several test runs go side by side. */
	private static int freePort() {
		try (ServerSocket socket = new ServerSocket(0)) {
			return socket.getLocalPort();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	protected abstract void run();

	/** Joins, runs the steps and leaves again. */
	protected void joined(Runnable steps) {
		try (TestDedicatedServerConnection connection = server.connect()) {
			this.connection = connection;
			connection.waitForChunksDownload();
			if (LAG != null) addLag(Integer.parseInt(LAG));
			server.runOnServer(s -> player().setGameMode(GameType.SURVIVAL));
			server.runCommand("fill -12 100 -12 30 100 12 minecraft:stone");
			registries = server.computeOnServer(s -> s.registryAccess());
			context.waitTicks(10);
			steps.run();
		}
	}

	// The server's side

	protected ServerPlayer player() {
		return connection.getServerPlayer();
	}

	protected ServerLevel level() {
		return connection.getServerLevel();
	}

	protected void onServer(Runnable action) {
		server.runOnServer(s -> action.run());
	}

	protected void command(String command) {
		server.runCommand(command);
	}

	protected void put(BlockPos pos, int slot, ItemStack stack) {
		((Container) level().getBlockEntity(pos)).setItem(slot, stack);
	}

	/** Replaces everything the player carries. */
	protected void give(ItemStack... stacks) {
		onServer(() -> {
			player().getInventory().clearContent();
			for (int i = 0; i < stacks.length; i++) player().getInventory().setItem(i, stacks[i].copy());
		});
		context.waitTicks(5);
	}

	protected int carried(Item item) {
		return server.computeOnServer(s -> player().getInventory().countItem(item));
	}

	protected int carried(Predicate<ItemStack> item) {
		return server.computeOnServer(s -> {
			int count = 0;
			for (int i = 0; i < player().getInventory().getContainerSize(); i++) if (item.test(player().getInventory().getItem(i))) count += player().getInventory().getItem(i).getCount();
			return count;
		});
	}

	protected ItemStack enchant(ItemStack stack, ResourceKey<Enchantment> enchantment, int level) {
		EnchantmentHelper.updateEnchantments(stack, enchants -> enchants.set(registries.lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(enchantment), level));
		return stack;
	}

	protected ItemStack book(ResourceKey<Enchantment> enchantment, int level) {
		return enchant(new ItemStack(Items.ENCHANTED_BOOK), enchantment, level);
	}

	/** A villager that stands still and has been traded with. */
	protected Villager villager(double x, double z, ResourceKey<VillagerProfession> profession, int villagerLevel, MerchantOffer... trades) {
		return server.computeOnServer(s -> {
			Villager villager = new Villager(EntityTypes.VILLAGER, level());
			villager.setPos(x, 101, z);
			villager.setNoAi(true);
			villager.setVillagerXp(500);
			villager.setVillagerData(villager.getVillagerData().withProfession(registries, profession).withLevel(villagerLevel));
			MerchantOffers offers = new MerchantOffers();
			offers.addAll(List.of(trades));
			villager.setOffers(offers);
			level().addFreshEntity(villager);
			return villager;
		});
	}

	/** Enchanted books cost a book on top. */
	protected static MerchantOffer sells(int emeralds, ItemStack item, int maxUses) {
		return new MerchantOffer(new ItemCost(Items.EMERALD, emeralds), item.is(Items.ENCHANTED_BOOK) ? Optional.of(new ItemCost(Items.BOOK)) : Optional.empty(), item, maxUses, 10, 0.05F);
	}

	protected static MerchantOffer buys(int count, Item item) {
		return new MerchantOffer(new ItemCost(item, count), new ItemStack(Items.EMERALD), 16, 2, 0.05F);
	}

	// Moving and clicking

	/** Stands in front of a villager and looks at it. */
	protected void approach(Entity entity) {
		onServer(() -> player().teleportTo(entity.getX(), 101, entity.getZ() - 2.5));
		context.waitTicks(10);
		lookAt(entity);
	}

	protected void open(Entity entity) {
		approach(entity);
		use();
		context.waitFor(client -> client.gui.screen() != null);
		context.waitTicks(3);
		close();
	}

	/** Stands three blocks in front of a block and looks at it. */
	protected void aim(BlockPos pos) {
		onServer(() -> player().teleportTo(pos.getX() + 0.5, 101, pos.getZ() - 2.5));
		context.waitTicks(10);
		context.getInput().lookAt(pos);
		context.waitTicks(2);
	}

	protected void lookAt(Entity entity) {
		Vec3 eyes = server.computeOnServer(s -> entity.getEyePosition());
		context.runOnClient(client -> client.player.lookAt(EntityAnchorArgument.Anchor.EYES, eyes));
		context.waitTicks(3);
	}

	protected void use() {
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTick();
	}

	protected void openContainer(BlockPos pos) {
		aim(pos);
		use();
		context.waitFor(client -> client.gui.screen() != null);
		context.waitTicks(3);
	}

	protected void open(BlockPos pos) {
		openContainer(pos);
		close();
	}

	protected void close() {
		context.runOnClient(client -> {
			if (client.gui.screen() != null) client.gui.screen().onClose();
		});
		context.waitTicks(3);
	}

	/** Presses a mod's key and waits for its screen. */
	protected void openScreen(String key) {
		press(key);
		context.waitFor(client -> client.gui.screen() != null);
		context.waitTicks(3);
	}

	protected void press(String key) {
		context.getInput().pressKey(options -> KeyMapping.get(key));
		context.waitTicks(3);
	}

	protected String screenName() {
		return context.computeOnClient(client -> client.gui.screen() == null ? "" : client.gui.screen().getClass().getSimpleName());
	}

	protected <T extends AbstractWidget> T widget(String name, Class<T> type) {
		return context.computeOnClient(client -> client.gui.screen().children().stream()
				.filter(type::isInstance).map(type::cast).filter(widget -> widget.getMessage().getString().equals(name)).findFirst()
				.orElseThrow(() -> new AssertionError("No widget called " + name + " on " + client.gui.screen())));
	}

	protected void clickButton(String name) {
		AbstractWidget button = widget(name, AbstractWidget.class);
		clickAt(button.getX() + button.getWidth() / 2, button.getY() + button.getHeight() / 2);
	}

	protected void type(String field, String text) {
		EditBox box = widget(field, EditBox.class);
		clickAt(box.getX() + 5, box.getY() + 5);
		context.runOnClient(client -> box.setValue(""));
		context.getInput().typeChars(text);
		context.waitTicks(2);
	}

	protected void moveTo(double x, double y) {
		double scale = context.computeOnClient(client -> (double) client.getWindow().getScreenWidth() / client.getWindow().getGuiScaledWidth());
		context.getInput().setCursorPos(x * scale, y * scale);
		context.waitTicks(2);
	}

	protected void clickAt(double x, double y) {
		moveTo(x, y);
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(3);
	}

	/** Moves the mouse over a slot of the bag in the open container. */
	protected void hoverBag(int index) {
		int[] at = context.computeOnClient(client -> {
			AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) client.gui.screen();
			Slot slot = screen.getMenu().slots.stream().filter(any -> any.container == client.player.getInventory() && any.getContainerSlot() == index).findFirst().orElseThrow();
			return new int[] {corner(screen, "leftPos") + slot.x + 8, corner(screen, "topPos") + slot.y + 8};
		});
		moveTo(at[0], at[1]);
	}

	private static int corner(AbstractContainerScreen<?> screen, String name) {
		try {
			Field field = AbstractContainerScreen.class.getDeclaredField(name);
			field.setAccessible(true);
			return field.getInt(screen);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	/** Alt and a left click on a slot of the bag, which locks what is in it. */
	protected void altClick(int index) {
		hoverBag(index);
		clickWith(InputConstants.MOD_ALT);
	}

	protected void clickWith(int modifiers) {
		for (int action : new int[] {InputConstants.PRESS, InputConstants.RELEASE}) {
			context.runOnClient(client -> {
				try {
					Method method = MouseHandler.class.getDeclaredMethod("onButton", long.class, MouseButtonInfo.class, int.class);
					method.setAccessible(true);
					method.invoke(client.mouseHandler, client.getWindow().handle(), new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, modifiers), action);
				} catch (ReflectiveOperationException e) {
					throw new AssertionError(e);
				}
			});
			context.waitTicks(2);
		}
	}

	protected void rightClickAt(double x, double y) {
		moveTo(x, y);
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
		context.waitTicks(3);
	}

	// Checks

	/** Waits for something to become true, up to a number of ticks, then checks it. */
	protected void eventually(String test, int ticks, Supplier<Boolean> condition) {
		for (int i = 0; i < ticks; i++) {
			try {
				if (condition.get()) break;
			} catch (RuntimeException | AssertionError e) {
				// Not there yet.
			}
			context.waitTick();
		}
		check(test, condition);
	}

	protected void check(String test, Supplier<Boolean> condition) {
		if (connection != null) connection.waitForServerboundPackets();
		context.waitTicks(2);
		context.runOnClient(client -> {
			client.gui.toastManager().clear();
			beforeCheck(client);
		});
		boolean passed;
		String error = "";
		try {
			passed = condition.get();
		} catch (RuntimeException | AssertionError e) {
			passed = false;
			error = " " + e;
		}
		System.out.println("RESULT " + (passed ? "PASS " : "FAIL ") + test + error);
		if (!passed) {
			failures.add(test + error);
			context.takeScreenshot("fail-" + test.replaceAll("[^a-z0-9]+", "-"));
			System.out.println("RESULT state " + describeState());
		}
	}

	protected void beforeCheck(Minecraft client) {}

	/** Printed when a check fails. */
	protected String describeState() {
		return "";
	}

	/** Delays packets both ways, so twice this is the ping. */
	protected void addLag(int millis) {
		context.runOnClient(client -> channel(client.getConnection().getConnection()).pipeline().addFirst("lag", new ChannelDuplexHandler() {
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
		}));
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
}
