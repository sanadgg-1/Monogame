package kittracker.test;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import kittracker.GodSet;
import kittracker.Kit;
import kittracker.KitTracker;
import kittracker.Place;
import kittracker.Tracker;
import kittracker.plan.GearPlanner.Job;
import kittracker.plan.KitPlan;
import kittracker.plan.Planner.Step;
import kittracker.plan.Thing;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.component.ItemContainerContents;
import testtools.ClientTest;

/** Uses the mod for real: a 26.3 client joined to a 26.3 dedicated server, with real clicks. */
public class KitTrackerClientTest extends ClientTest {
	private static final BlockPos CHEST = new BlockPos(0, 101, 3);
	private static final BlockPos DOUBLE_LEFT = new BlockPos(5, 101, 3);
	private static final BlockPos DOUBLE_RIGHT = new BlockPos(4, 101, 3);
	private static final BlockPos BARREL = new BlockPos(8, 101, 3);
	private static final BlockPos SHULKER = new BlockPos(12, 101, 3);
	private static final BlockPos ENDER = new BlockPos(16, 101, 3);
	private static final BlockPos HOPPER = new BlockPos(20, 101, 3);

	@Override
	protected void run() {
		joined(() -> {
			buildStorage();
			copiesTheKitFromTheInventory();
			remembersEveryContainer();
			countsTowardsKits();
			plansWhatIsMissing();
			followsChanges();
			ignoresPluginMenus();
			forgetsBrokenChests();
			editsKits();
			addLag(100);
			worksWithLag();
		});
		command("setblock " + CHEST.getX() + " " + CHEST.getY() + " " + CHEST.getZ() + " minecraft:stone");
		try {
			joined(() -> {
				remembersAfterReconnecting();
				staysQuickWithAHugeBase();
				survivesAKickWithTheScreenOpen();
			});
		} catch (AssertionError e) {
			// The test framework insists on leaving by itself, so being kicked ends up here.
			if (!e.getMessage().startsWith("Disconnected from server")) throw e;
		}
	}

	private void buildStorage() {
		server.runCommand("setblock 0 101 3 minecraft:chest[facing=north]");
		server.runCommand("setblock 4 101 3 minecraft:chest[facing=north,type=left]");
		server.runCommand("setblock 5 101 3 minecraft:chest[facing=north,type=right]");
		server.runCommand("setblock 8 101 3 minecraft:barrel[facing=north]");
		server.runCommand("setblock 12 101 3 minecraft:purple_shulker_box[facing=north]");
		server.runCommand("setblock 16 101 3 minecraft:ender_chest[facing=north]");
		server.runCommand("setblock 20 101 3 minecraft:hopper");
		server.runOnServer(s -> {
			List<ItemStack> set = GodSet.pieces("diamond", level().registryAccess());
			put(CHEST, 0, set.get(0).copy());
			put(CHEST, 1, set.get(0).copy());
			put(CHEST, 5, new ItemStack(Items.GOLDEN_APPLE, 40));
			ItemStack junk = new ItemStack(Items.DIAMOND_BOOTS);
			put(CHEST, 9, junk);

			ItemStack box = new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse("minecraft:red_shulker_box")));
			List<ItemStack> packed = new ArrayList<>();
			for (int i = 0; i < 4; i++) packed.add(set.get(i).copy());
			packed.add(new ItemStack(Items.GOLDEN_APPLE, 64));
			packed.add(potion());
			packed.add(potion());
			box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(packed));
			put(DOUBLE_LEFT, 3, box);
			put(DOUBLE_RIGHT, 7, new ItemStack(Items.STICK, 64));
			put(BARREL, 0, new ItemStack(Items.EMERALD, 20));
			put(SHULKER, 26, new ItemStack(Items.GOLD_INGOT, 64));
			player().getEnderChestInventory().setItem(4, set.get(1).copy());
			put(HOPPER, 2, new ItemStack(Items.BOOK, 9));

			for (int i = 0; i < 4; i++) {
				player().setItemSlot(List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET).get(i), set.get(i).copy());
			}
			player().getInventory().setItem(0, new ItemStack(Items.GOLDEN_APPLE, 64));
			player().getInventory().setItem(1, potion());
			player().getInventory().setItem(2, potion());
		});
		context.waitTicks(10);
	}

	private static ItemStack potion() {
		return PotionContents.createItemStack(Items.SPLASH_POTION, Potions.STRONG_STRENGTH);
	}

	private void copiesTheKitFromTheInventory() {
		openTracker();
		context.takeScreenshot("kit-empty");
		clickButton("Copy my inventory");
		check("copies armor, food and potions", () -> kit().lines.size() == 6 && kit().lines.stream().mapToInt(line -> line.count).sum() == 4 + 64 + 2);
		check("worn armor does not count", () -> have("diamond_helmet") == 0 && have("golden_apple") == 64);
		type("Kits wanted", "5");
		type("Kit name", "Crystal kit");
		check("kits wanted", () -> kit().wanted == 5 && need("golden_apple") == 320 && kit().name.equals("Crystal kit"));
		context.takeScreenshot("kit-filled");
		close();
	}

	private void remembersEveryContainer() {
		open(CHEST);
		check("chest", () -> places() == 1 && items(CHEST) == 43);
		open(DOUBLE_LEFT);
		open(DOUBLE_RIGHT);
		check("both halves are one chest", () -> places() == 2 && place(DOUBLE_RIGHT).items().size() == 2);
		open(BARREL);
		open(SHULKER);
		open(ENDER);
		open(HOPPER);
		check("barrel, shulker box, ender chest and hopper", () -> places() == 6 && items(BARREL) == 20 && items(SHULKER) == 64 && items(HOPPER) == 9);
		check("ender chest", () -> tracker().storage().places().stream().anyMatch(place -> place.isEnderChest() && place.items().size() == 1));
	}

	private void countsTowardsKits() {
		openTracker();
		tab("Kit");
		check("counts chests, boxes in chests and the inventory", () -> have("diamond_helmet") == 3 && have("diamond_chestplate") == 2 && have("diamond_leggings") == 1
				&& have("golden_apple") == 40 + 64 + 64 && have("splash_potion") == 4);
		check("whole kits and packed kits", () -> tracker().plan().complete() == 1 && tracker().packed() == 1);
		hoverRow(66, 22, 0);
		context.takeScreenshot("kit-progress");
		close();
	}

	private void plansWhatIsMissing() {
		openTracker();
		tab("Plan");
		check("buys the missing armor", () -> step("minecraft:diamond_helmet") != null && step("minecraft:diamond_helmet").missing() == 2);
		check("uses the boots in the chest", () -> jobs("minecraft:diamond_boots").stream().anyMatch(job -> job.owned() && job.count() == 1)
				&& jobs("minecraft:diamond_boots").stream().mapToInt(Job::count).sum() == 4);
		check("uses gold and emeralds in storage", () -> step("minecraft:golden_apple").missing() == 152 && step("minecraft:emerald").have() == 20);
		context.takeScreenshot("plan-top");
		hoverRow(44, 24, 1);
		context.takeScreenshot("plan-hover");
		scrollList(-100);
		hoverRow(44, 24, 6);
		context.takeScreenshot("plan-bottom");
		scrollList(100);

		int emerald = plan().steps().indexOf(step("minecraft:emerald"));
		scrollRowIntoView(emerald);
		clickRow(44, 24, emerald - scrolledRows(24));
		context.waitTicks(3);
		context.takeScreenshot("plan-methods");
		check("offers other ways", () -> screenName().equals("MethodScreen"));
		clickRow(54, 24, 2);
		context.waitTicks(3);
		check("uses the way that was picked", () -> screenName().equals("PlanScreen") && !step("minecraft:emerald").method().inputs().containsKey("minecraft:stick"));
		context.runOnClient(client -> {
			tracker().settings().methods.clear();
			tracker().changed();
		});

		clickButton("Show while playing: off");
		close();
		context.waitTicks(25);
		context.takeScreenshot("hud");
		check("pinned", () -> tracker().settings().pinned);
	}

	private void followsChanges() {
		openContainer(CHEST);
		context.runOnClient(client -> client.gameMode.handleContainerInput(client.player.containerMenu.containerId, 5, 0, ContainerInput.QUICK_MOVE, client.player));
		connection.waitForServerboundPackets();
		context.waitTicks(3);
		close();
		check("taking items out moves them", () -> items(CHEST) == 3 && total(Items.GOLDEN_APPLE) == 104);
		openTracker();
		tab("Kit");
		check("still counted once", () -> have("golden_apple") == 168);
		tab("Storage");
		type("Search", "golden apple");
		context.takeScreenshot("storage-search");
		type("Search", "");
		context.takeScreenshot("storage");
		clickRow(52, 24, 1);
		context.waitTicks(2);
		type("Name", "Kit chest");
		context.takeScreenshot("storage-place");
		check("naming", () -> tracker().storage().places().stream().anyMatch(place -> place.name.equals("Kit chest")));
		clickButton("Counts for kits: yes");
		check("not counted", () -> tracker().storage().places().stream().filter(place -> !place.counted).count() == 1);
		clickButton("Counts for kits: no");
		clickButton("Back");
		check("back to storage", () -> screenName().equals("StorageScreen"));
		close();
	}

	private void ignoresPluginMenus() {
		int before = places();
		server.runOnServer(s -> player().openMenu(new SimpleMenuProvider((id, inventory, player) -> {
			SimpleContainer shop = new SimpleContainer(27);
			shop.setItem(0, new ItemStack(Items.NETHERITE_BLOCK, 64));
			return ChestMenu.threeRows(id, inventory, shop);
		}, Component.literal("Shop"))));
		context.waitTicks(10);
		close();
		check("server menus are not storage", () -> places() == before);
	}

	private void forgetsBrokenChests() {
		int before = places();
		server.runCommand("setblock 8 101 3 minecraft:air");
		context.waitTicks(80);
		check("forgets a broken barrel", () -> places() == before - 1 && place(BARREL) == null);
	}

	private void editsKits() {
		openTracker();
		tab("Kit");
		clickButton("New");
		server.runOnServer(s -> player().getInventory().setItem(8, ((Container) level().getBlockEntity(DOUBLE_LEFT)).getItem(3).copy()));
		context.runOnClient(client -> client.player.getInventory().setSelectedSlot(8));
		close();
		openTracker();
		clickButton("Copy held shulker");
		check("copies a packed shulker box", () -> kit().lines.size() == 7 && kit().lines.stream().mapToInt(line -> line.count).sum() == 4 + 64 + 2 + 1
				&& tracker().packed() == 2 && tracker().plan().complete() == 1);
		server.runOnServer(s -> player().getInventory().setItem(8, ItemStack.EMPTY));
		clickButton("New");
		clickButton("Add items");
		context.waitTicks(2);
		type("Search", "strength splash");
		context.takeScreenshot("pick-search");
		clickCell(0);
		clickCell(0);
		check("adds what was clicked", () -> kit().lines.size() == 1 && kit().lines.getFirst().count == 2);
		clickButton("Netherite god set");
		check("adds a god set", () -> kit().lines.size() == 9 && screenName().equals("KitScreen"));
		context.takeScreenshot("kit-godset");
		clickRow(66, 22, 1);
		context.waitTicks(2);
		check("opens enchantments", () -> screenName().equals("EnchantScreen"));
		context.takeScreenshot("enchant");
		clickRow(54, 18, 6);
		context.takeScreenshot("enchant-changed");
		clickButton("Done");
		tab("Plan");
		check("netherite plan", () -> jobs("minecraft:netherite_helmet").stream().allMatch(Job::upgrade) && step("minecraft:ancient_debris") != null);
		context.takeScreenshot("plan-netherite");
		context.getInput().resizeWindow(1280, 720);
		context.waitTicks(5);
		context.takeScreenshot("plan-large");
		tab("Kit");
		context.takeScreenshot("kit-large");
		context.getInput().resizeWindow(854, 480);
		context.waitTicks(5);
		clickButton("Delete");
		check("delete needs shift", () -> tracker().settings().kits.size() == 3);
		context.getInput().holdShift();
		clickButton("Delete");
		clickButton("Delete");
		context.getInput().releaseShift();
		check("deletes", () -> tracker().settings().kits.size() == 1 && kit().name.equals("Crystal kit"));
		context.getInput().pressKey(options -> KeyMapping.get("key.kittracker.open"));
		context.waitTicks(3);
		check("same key closes it", () -> screenName().isEmpty());
	}

	private void worksWithLag() {
		server.runCommand("setblock 8 101 3 minecraft:barrel[facing=north]");
		server.runOnServer(s -> put(BARREL, 0, new ItemStack(Items.EMERALD, 33)));
		context.waitTicks(10);
		openContainer(BARREL);
		context.waitTicks(10);
		close();
		check("200 ms ping", () -> items(BARREL) == 33);
		aim(BARREL);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitFor(client -> client.gui.screen() != null);
		close();
		context.waitTicks(10);
		check("closing at once keeps the contents", () -> place(BARREL) != null && items(BARREL) == 33);
	}

	private void remembersAfterReconnecting() {
		context.waitTicks(80);
		check("storage survives", () -> places() == 6 && items(BARREL) == 33 && place(DOUBLE_RIGHT).items().size() == 2);
		check("kits survive", () -> kit().name.equals("Crystal kit") && kit().wanted == 5 && kit().lines.size() == 6);
		check("a chest missing on arrival is marked, not forgotten", () -> place(CHEST) != null && place(CHEST).notFound && !place(BARREL).notFound);
		openTracker();
		tab("Storage");
		context.takeScreenshot("storage-missing");
		check("still one packed kit", () -> tracker().packed() == 1 && tracker().plan().complete() == 1);
		close();
	}

	/** 200 double chests full of packed shulker boxes. */
	private void staysQuickWithAHugeBase() {
		Path folder = FabricLoader.getInstance().getConfigDir().resolve("kittracker/storage");
		try (Stream<Path> files = Files.walk(folder)) {
			Path chest = files.filter(file -> file.getFileName().toString().equals("minecraft_overworld_4_101_3.json")).findFirst().orElseThrow();
			JsonObject json = JsonParser.parseString(Files.readString(chest)).getAsJsonObject();
			JsonElement box = json.getAsJsonArray("items").asList().stream().filter(item -> item.toString().contains("shulker_box")).findFirst().orElseThrow();
			JsonArray items = new JsonArray();
			for (int i = 0; i < 54; i++) items.add(box);
			json.add("items", items);
			for (int x = 1000; x < 1200; x++) {
				json.addProperty("x", x);
				Files.writeString(chest.resolveSibling("minecraft_overworld_" + x + "_101_3.json"), json.toString());
			}
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		context.runOnClient(client -> {
			long start = System.nanoTime();
			loadStorageAgain(client.getConnection().registryAccess());
			long loaded = System.nanoTime();
			for (int i = 0; i < 10; i++) {
				tracker().changed();
				tracker().refresh();
			}
			System.out.printf("RESULT timing: loading %d boxes takes %d ms, planning again %d ms%n", tracker().packed(), (loaded - start) / 1_000_000, (System.nanoTime() - loaded) / 10_000_000);
		});
		check("huge base", () -> tracker().packed() == 200 * 54 + 1 && tracker().plan().complete() == 5);
	}

	private void loadStorageAgain(RegistryAccess registries) {
		try {
			Method join = Tracker.class.getDeclaredMethod("join", RegistryAccess.class);
			join.setAccessible(true);
			join.invoke(tracker(), registries);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private void survivesAKickWithTheScreenOpen() {
		openTracker();
		tab("Storage");
		server.runOnServer(s -> player().connection.disconnect(Component.literal("Kicked")));
		context.waitFor(client -> client.level == null);
		context.waitTicks(25);
		context.setScreen(TitleScreen::new);
		System.out.println("RESULT PASS kicked with the screen open");
	}

	// Helpers

	private Tracker tracker() {
		return KitTracker.tracker();
	}

	private Kit kit() {
		return tracker().kit();
	}

	private KitPlan plan() {
		return tracker().plan();
	}

	private KitPlan.Line line(String item) {
		for (Map.Entry<Thing, KitPlan.Line> entry : plan().lines().entrySet()) if (entry.getKey().toString().contains("minecraft:" + item)) return entry.getValue();
		throw new AssertionError(item + " is not in the kit");
	}

	private int have(String item) {
		return line(item).have();
	}

	private int need(String item) {
		return line(item).need();
	}

	private Step step(String output) {
		return plan().steps().stream().filter(step -> step.output().equals(output)).findFirst().orElse(null);
	}

	private List<Job> jobs(String item) {
		return plan().jobs().stream().filter(job -> job.want().item().equals(item)).toList();
	}

	private int places() {
		return tracker().storage().places().size();
	}

	private Place place(BlockPos pos) {
		return tracker().storage().places().stream().filter(place -> !place.isEnderChest() && place.pos.equals(pos)).findFirst().orElse(null);
	}

	private int items(BlockPos pos) {
		return place(pos).items().stream().mapToInt(ItemStack::getCount).sum();
	}

	private int total(Item item) {
		return server.computeOnServer(s -> player().getInventory().countItem(item));
	}

	private void openTracker() {
		openScreen("key.kittracker.open");
	}

	private void tab(String name) {
		boolean open = context.computeOnClient(client -> !widget(name, AbstractWidget.class).active);
		if (!open) clickButton(name);
	}

	private int left() {
		return context.computeOnClient(client -> (client.getWindow().getGuiScaledWidth() - Math.min(client.getWindow().getGuiScaledWidth() - 16, 420)) / 2);
	}

	private void hoverRow(int listTop, int rowHeight, int row) {
		moveTo(left() + 60, listTop + row * rowHeight + 8);
		context.waitTicks(2);
	}

	private void clickRow(int listTop, int rowHeight, int row) {
		clickAt(left() + 60, listTop + row * rowHeight + 8);
	}

	private void clickCell(int column) {
		clickAt(left() + column * 18 + 8, 52 + 8);
	}

	private int scrolled;

	private void scrollList(int notches) {
		moveTo(left() + 60, 100);
		context.getInput().scroll(notches);
		scrolled = 0;
		context.waitTicks(3);
	}

	/** Scrolls down three notches, two rows, at a time until the row is on screen. */
	private void scrollRowIntoView(int row) {
		while (row - scrolledRows(24) > 4) {
			moveTo(left() + 60, 100);
			context.getInput().scroll(-3);
			scrolled += 48;
			context.waitTicks(1);
		}
	}

	private int scrolledRows(int rowHeight) {
		return scrolled / rowHeight;
	}

	@Override
	protected void beforeCheck(Minecraft client) {
		if (tracker().storage() != null) tracker().refresh();
	}

	@Override
	protected String describeState() {
		return plan() == null ? "no plan" : "lines=" + plan().lines() + " complete=" + plan().complete() + " packed=" + tracker().packed() + " places=" + places();
	}
}
