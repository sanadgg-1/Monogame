package sanadianhud.test;

import com.mojang.blaze3d.platform.InputConstants;
import java.nio.file.Files;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import sanadianhud.SanadianHud;
import sanadianhud.element.Element;

/** Inventories, buttons, chat, the settings and arranging the screen. */
@SuppressWarnings("UnstableApiUsage")
public final class MenusClientTest extends HudTest {
	private static final BlockPos BLOCK = new BlockPos(0, 101, 4);

	@Override
	protected void run() {
		joined(() -> {
			size(1280, 720, 3);
			give(enchant(enchant(new ItemStack(Items.NETHERITE_SWORD), Enchantments.SHARPNESS, 5), Enchantments.LOOTING, 3), new ItemStack(Items.GOLDEN_APPLE, 32), new ItemStack(Items.EMERALD, 64), new ItemStack(Items.BOOK, 20), new ItemStack(Items.STICK, 64));
			containers();
			menus();
			chat();
			settings();
			arrange();
			saved();
		});
	}

	private void containers() {
		context.setScreen(() -> new InventoryScreen(net.minecraft.client.Minecraft.getInstance().player));
		hover(0);
		shot("inventory");
		context.runOnClient(client -> client.gui.screen().onClose());
		for (var block : List.of(Blocks.CHEST, Blocks.FURNACE, Blocks.ANVIL, Blocks.ENCHANTING_TABLE, Blocks.BREWING_STAND, Blocks.CRAFTING_TABLE, Blocks.SMITHING_TABLE, Blocks.HOPPER, Blocks.STONECUTTER, Blocks.BEACON, Blocks.LOOM, Blocks.CARTOGRAPHY_TABLE, Blocks.GRINDSTONE)) {
			onServer(() -> level().setBlockAndUpdate(BLOCK, block.defaultBlockState()));
			context.waitTicks(5);
			openContainer(BLOCK);
			shot("container-" + block.getDescriptionId().replaceAll(".*\\.", ""));
			close();
		}
		onServer(() -> level().setBlockAndUpdate(BLOCK, Blocks.CRAFTING_TABLE.defaultBlockState()));
		context.waitTicks(5);
		openContainer(BLOCK);
		clickAt(146, 79);
		shot("container-recipe-book");
		clickAt(223, 79);
		close();
		onServer(() -> level().setBlockAndUpdate(BLOCK, Blocks.AIR.defaultBlockState()));
		command("gamemode creative @a");
		context.waitTicks(5);
		context.getInput().pressKey(options -> options.keyInventory);
		context.waitTicks(5);
		shot("container-creative");
		close();
		command("gamemode survival @a");
		var villager = villager(3.5, 4.5, VillagerProfession.LIBRARIAN, 3, sells(12, book(Enchantments.MENDING, 1), 12), buys(24, Items.PAPER), sells(20, book(Enchantments.UNBREAKING, 3), 12));
		approach(villager);
		use();
		context.waitFor(client -> client.gui.screen() != null);
		shot("container-villager");
		close();
		onServer(() -> villager.discard());
	}

	private void hover(int hotbarSlot) {
		var at = context.computeOnClient(client -> {
			var screen = (net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>) client.gui.screen();
			var slot = screen.getMenu().slots.stream().filter(s -> s.container == client.player.getInventory() && s.getContainerSlot() == hotbarSlot).findFirst().orElseThrow();
			return new int[] {(screen.width - 176) / 2 + slot.x + 8, (screen.height - 166) / 2 + slot.y + 8};
		});
		moveTo(at[0], at[1]);
	}

	private void menus() {
		context.setScreen(() -> new PauseScreen(true));
		context.waitTicks(3);
		moveTo(213, 100);
		shot("pause");
		context.clickScreenButton("menu.options");
		shot("options");
		context.runOnClient(client -> client.gui.setScreen(null));
		context.waitTicks(3);
	}

	private void chat() {
		fakePlayers(5);
		context.runOnClient(client -> {
			var chat = client.gui.hud.getChat();
			chat.clearMessages(false);
			chat.addServerSystemMessage(Component.literal("<Notch> anyone selling mending books?"));
			for (int i = 0; i < 5; i++) chat.addServerSystemMessage(Component.literal("Vote for the server at vote.example.net"));
			chat.addServerSystemMessage(Component.literal("Grian » " + client.player.getScoreboardName() + " come to spawn"));
			chat.addServerSystemMessage(Component.literal("<" + client.player.getScoreboardName() + "> on my way"));
		});
		shot("chat");
		check("the same message again becomes one line with a count", () -> context.computeOnClient(client -> {
			List<String> texts = messages().stream().map(message -> message.content().getString()).toList();
			return texts.size() == 4 && texts.get(2).endsWith("vote.example.net (x5)");
		}));
		check("a message with your name gets a mark, your own does not", () -> context.computeOnClient(client -> messages().get(1).tag().logTag().equals("Mention") && !messages().get(0).tag().logTag().equals("Mention")));
		check("heads belong to the player who wrote", () -> context.computeOnClient(client -> messages().get(3).content().getString().startsWith("[Notch head]") && !messages().get(2).content().getString().contains("head]")));
		context.runOnClient(client -> {
			for (int i = 0; i < 300; i++) client.gui.hud.getChat().addServerSystemMessage(Component.literal("Line " + i));
		});
		check("the chat remembers more than 100 messages", () -> context.computeOnClient(client -> messages().size() == 304));
		context.setScreen(() -> new ChatScreen("", false));
		shot("chat-open");
		context.runOnClient(client -> client.gui.setScreen(null));
		context.runOnClient(client -> client.gui.hud.getChat().clearMessages(false));
	}

	@SuppressWarnings("unchecked")
	private static List<GuiMessage> messages() {
		try {
			var field = net.minecraft.client.gui.components.ChatComponent.class.getDeclaredField("allMessages");
			field.setAccessible(true);
			return (List<GuiMessage>) field.get(net.minecraft.client.Minecraft.getInstance().gui.hud.getChat());
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private void settings() {
		context.getInput().pressKey(InputConstants.KEY_U);
		context.waitFor(client -> client.gui.screen() != null);
		check("U opens the settings", () -> screenName().equals("SettingsScreen"));
		shot("settings-style");
		clickWindow(440, 120);
		check("a click on a colour picks the theme", () -> context.computeOnClient(client -> SanadianHud.style().theme.chosen().equals("Aurora")));
		shot("settings-theme");
		context.runOnClient(client -> SanadianHud.style().theme.reset());
		clickWindow(140, 100);
		clickWindow(350, 122);
		check("a switch in a card works", () -> context.computeOnClient(client -> !SanadianHud.menus().modernButtons()));
		shot("settings-menus");
		clickWindow(350, 122);
		for (int row = 0; row < 4; row++) {
			clickWindow(140, 141 + row * 10.5);
			shot("settings-screen-" + row);
		}
		for (int row = 0; row < 4; row++) {
			clickWindow(140, 203 + row * 10.5);
			shot("settings-extras-" + row);
		}
		clickWindow(280, 51);
		context.getInput().typeChars("durability");
		context.waitTicks(2);
		shot("settings-search");
		check("typing in the search field does not close the window", () -> screenName().equals("SettingsScreen"));
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		check("Escape leaves the search first", () -> screenName().equals("SettingsScreen"));
		size(1920, 1080, 3);
		shot("settings-large");
		size(1280, 720, 3);
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitTicks(3);
		check("Escape closes the settings", () -> screenName().isEmpty());
	}

	/** Clicks at a place in the settings window, which is two pixels per unit at this size. */
	private void clickWindow(double x, double y) {
		clickAt(x * 2 / 3, y * 2 / 3);
	}

	private void arrange() {
		context.getInput().pressKey(InputConstants.KEY_U);
		context.waitFor(client -> client.gui.screen() != null);
		context.waitTicks(3);
		clickWindow(140, 265);
		check("the button opens the screen to arrange", () -> screenName().equals("ArrangeScreen"));
		shot("arrange");
		Element info = (Element) group("info");
		float[] before = context.computeOnClient(client -> new float[] {info.x(), info.y()});
		drag(before[0] + 10, before[1] + 10, 150, 90);
		shot("arrange-moved");
		check("a panel can be dragged", () -> context.computeOnClient(client -> info.moved() && Math.abs(info.x() - 140) < 6 && Math.abs(info.y() - 80) < 6));
		moveTo(150, 90);
		float height = context.computeOnClient(client -> info.drawnHeight());
		for (int i = 0; i < 4; i++) context.getInput().scroll(1);
		context.waitTicks(3);
		check("scrolling makes it larger", () -> context.computeOnClient(client -> info.drawnHeight() > height * 1.3F));
		float[] corner = context.computeOnClient(client -> new float[] {info.x(), info.y()});
		drag(corner[0] + 5, corner[1] + 5, 420, 236);
		check("it stays on the screen", () -> context.computeOnClient(client -> info.x() + info.drawnWidth() <= client.getWindow().getGuiScaledWidth() + 0.5F && info.y() + info.drawnHeight() <= client.getWindow().getGuiScaledHeight() + 0.5F));
		size(1920, 1080, 3);
		check("it stays in its corner when the window grows", () -> context.computeOnClient(client -> info.x() + info.drawnWidth() > client.getWindow().getGuiScaledWidth() - 8 && info.y() + info.drawnHeight() > client.getWindow().getGuiScaledHeight() - 8));
		size(1280, 720, 3);
	}

	private void drag(double fromX, double fromY, double toX, double toY) {
		moveTo(fromX, fromY);
		context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(2);
		for (int i = 1; i <= 5; i++) moveTo(fromX + (toX - fromX) * i / 5, fromY + (toY - fromY) * i / 5);
		context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(3);
	}

	private void saved() {
		context.runOnClient(client -> client.gui.setScreen(null));
		context.waitTicks(3);
		check("the settings are saved", () -> {
			try {
				String saved = Files.readString(FabricLoader.getInstance().getConfigDir().resolve("sanadianhud.json"));
				return saved.contains("\"anchor\": \"BOTTOM_RIGHT\"") && saved.contains("\"theme\"");
			} catch (java.io.IOException e) {
				throw new java.io.UncheckedIOException(e);
			}
		});
		context.runOnClient(client -> SanadianHud.groups().forEach(group -> group.reset()));
		check("reset puts everything back", () -> context.computeOnClient(client -> SanadianHud.elements().stream().noneMatch(Element::moved)));
	}
}
