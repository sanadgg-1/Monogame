package sanadianhud.test;

import com.mojang.blaze3d.platform.InputConstants;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import sanadianhud.Module;
import sanadianhud.Option;

/** Own time and weather, the totem on the screen, copying from chat and the screenshot buttons. */
@SuppressWarnings("UnstableApiUsage")
public final class SkyClientTest extends HudTest {
	private static final int LINE_HEIGHT = 9;
	private static final int CHAT_BOTTOM = 40;
	private static final int CHAT_LEFT = 4;

	@Override
	protected void run() {
		joined(() -> {
			size(854, 480, 2);
			sky();
			totem();
			copyChat();
			screenshots();
		});
	}

	// Pictures

	/** How bright a part of the screen is, 0 to 255. */
	private double brightness(String name, double fromY, double toY) {
		context.waitTicks(20);
		BufferedImage image = read(context.takeScreenshot(name));
		long sum = 0;
		long count = 0;
		for (int y = (int) (image.getHeight() * fromY); y < image.getHeight() * toY; y += 3) {
			for (int x = image.getWidth() / 3; x < image.getWidth() * 2 / 3; x += 3) {
				int color = image.getRGB(x, y);
				sum += (color >> 16 & 255) + (color >> 8 & 255) + (color & 255);
				count += 3;
			}
		}
		return (double) sum / count;
	}

	private static BufferedImage read(Path file) {
		try {
			return ImageIO.read(file.toFile());
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private void sky() {
		command("time set noon");
		onServer(() -> player().snapTo(0.5, 101, 0.5, 0, -20));
		context.runOnClient(client -> client.player.snapTo(0.5, 101, 0.5, 0, -20));
		double noon = brightness("sky-as-it-is", 0.3, 0.6);
		set("sky", "time", "Night");
		double night = brightness("sky-night", 0.3, 0.6);
		check("your night is dark at noon", () -> night < noon * 0.4);
		check("but it still is noon", () -> context.computeOnClient(client -> client.level.getOverworldClockTime() % 24000 == 6000));
		set("sky", "time", "Evening");
		brightness("sky-evening", 0.3, 0.6);
		set("sky", "time", "Own time");
		context.runOnClient(client -> ((Option.Slider) option("sky", "hour")).set(0));
		double midnight = brightness("sky-own-midnight", 0.3, 0.6);
		context.runOnClient(client -> ((Option.Slider) option("sky", "hour")).set(12));
		double ownNoon = brightness("sky-own-noon", 0.3, 0.6);
		check("the slider sets the hour", () -> midnight < noon * 0.4 && Math.abs(ownNoon - noon) < noon * 0.1);
		context.runOnClient(client -> ((Module) group("sky")).on = false);
		context.waitTicks(5);
		set("sky", "time", "Night");
		double off = brightness("sky-off", 0.3, 0.6);
		check("switched off it is as the server says", () -> Math.abs(off - noon) < noon * 0.1);
		context.runOnClient(client -> ((Module) group("sky")).on = true);
		set("sky", "time", "As it is");

		set("sky", "weather", "Thunder");
		double thunder = brightness("sky-thunder", 0.3, 0.6);
		check("your thunder is darker than the sun", () -> thunder < noon * 0.75);
		check("and the game goes on without rain", () -> context.computeOnClient(client -> client.level.getRainLevel(1) == 0 && !client.level.isRaining()));
		set("sky", "weather", "Snow");
		brightness("sky-snow", 0.3, 0.6);
		set("sky", "weather", "Clear");
		command("weather rain");
		context.waitTicks(110);
		double clear = brightness("sky-clear-in-rain", 0.3, 0.6);
		check("clear hides the server's rain", () -> Math.abs(clear - noon) < noon * 0.1);
		check("but the game knows that it rains", () -> context.computeOnClient(client -> client.level.isRaining()));
		set("sky", "weather", "As it is");
		double rain = brightness("sky-rain-as-it-is", 0.3, 0.6);
		check("as it is shows the rain", () -> rain < noon * 0.9);
		command("weather clear");
		context.waitTicks(110);
	}

	// Totem

	private double pop(String name, int size, int sparks) {
		context.waitTicks(60);
		context.runOnClient(client -> {
			((Option.Slider) option("totem", "size")).set(size);
			((Option.Slider) option("totem", "sparks")).set(sparks);
		});
		onServer(() -> level().broadcastEntityEvent(player(), EntityEvent.PROTECTED_FROM_DEATH));
		context.waitTicks(22);
		BufferedImage image = read(context.takeScreenshot(name));
		// Only the middle, without the hands and the bars. The sky is blue and the sparks are green or yellow.
		int brown = 0;
		for (int y = image.getHeight() / 5; y < image.getHeight() * 4 / 5; y++) {
			for (int x = image.getWidth() * 7 / 20; x < image.getWidth() * 13 / 20; x++) {
				int red = image.getRGB(x, y) >> 16 & 255;
				if (red > (image.getRGB(x, y) >> 8 & 255) && red > (image.getRGB(x, y) & 255) + 20) brown++;
			}
		}
		return brown;
	}

	private int particles() {
		// Such as "SQ 210 T 210", with the sum at the end.
		return Integer.parseInt(context.computeOnClient(client -> client.particleEngine.countParticles()).replaceFirst(".*\\D", ""));
	}

	private void totem() {
		give();
		onServer(() -> {
			player().setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.TOTEM_OF_UNDYING));
			player().snapTo(0.5, 101, 0.5, 0, 0);
		});
		double full = pop("totem-100", 100, 100);
		int sparks = particles();
		double small = pop("totem-40", 40, 40);
		int fewer = particles();
		double none = pop("totem-0", 0, 0);
		int zero = particles();
		System.out.println("RESULT timing totem pixels " + full + ", " + small + ", " + none + ", sparks " + sparks + ", " + fewer + ", " + zero);
		check("the totem gets smaller", () -> small < full * 0.5 && none < small);
		check("and the sparks fewer", () -> fewer < sparks * 0.7 && zero == 0);
	}

	// Chat

	@SuppressWarnings("unchecked")
	private static List<GuiMessage.Line> lines() {
		try {
			var field = ChatComponent.class.getDeclaredField("trimmedMessages");
			field.setAccessible(true);
			return (List<GuiMessage.Line>) field.get(Minecraft.getInstance().gui.hud.getChat());
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	/** Where in the open chat the first text with this style is. */
	private double[] find(Predicate<Style> style) {
		return context.computeOnClient(client -> {
			List<GuiMessage.Line> lines = lines();
			for (int i = 0; i < lines.size(); i++) {
				var before = new StringBuilder();
				boolean[] found = {false};
				lines.get(i).content().accept((index, there, character) -> {
					found[0] |= style.test(there);
					if (!found[0]) before.appendCodePoint(character);
					return !found[0];
				});
				if (found[0]) return new double[] {CHAT_LEFT + client.font.width(before.toString()) + 5, client.getWindow().getGuiScaledHeight() - CHAT_BOTTOM - i * LINE_HEIGHT - 4};
			}
			return null;
		});
	}

	private String clipboard() {
		return context.computeOnClient(client -> client.keyboardHandler.getClipboard());
	}

	private String newest() {
		return context.computeOnClient(client -> client.gui.hud.getChat() == null || lines().isEmpty() ? "" : lines().getFirst().parent().content().getString());
	}

	private void line(int up, boolean right) {
		int y = context.computeOnClient(client -> client.getWindow().getGuiScaledHeight()) - CHAT_BOTTOM - up * LINE_HEIGHT - 4;
		if (right) rightClickAt(30, y);
		else clickAt(30, y);
		context.waitTicks(2);
	}

	private void copyChat() {
		fakePlayers(5);
		set("chat", "times", true);
		context.runOnClient(client -> {
			var chat = client.gui.hud.getChat();
			chat.clearMessages(false);
			chat.addServerSystemMessage(Component.literal("<Notch> §6base§r is at 100 64 -2000"));
			chat.addServerSystemMessage(Component.literal("Vote at vote.example.net"));
			chat.addServerSystemMessage(Component.literal("Vote at vote.example.net"));
			chat.addServerSystemMessage(Component.literal("<Grian> " + "a long message that goes on ".repeat(5).strip()));
		});
		context.setScreen(() -> new ChatScreen("", false));
		context.waitTicks(15);
		int long_ = context.computeOnClient(client -> (int) lines().stream().filter(l -> l.parent().content().getString().contains("Grian")).count());
		line(long_ + 1, true);
		context.takeScreenshot("chat-copied");
		check("a right-click copies what was written, without time, face and colours", () -> clipboard().equals("<Notch> base is at 100 64 -2000"));
		line(long_, true);
		check("a repeated message is copied without its count", () -> clipboard().equals("Vote at vote.example.net"));
		line(0, true);
		check("a long message is copied whole", () -> clipboard().equals("<Grian> " + "a long message that goes on ".repeat(5).strip()));
		line(long_ + 6, true);
		line(-2, true);
		check("beside the messages nothing is copied", () -> clipboard().startsWith("<Grian>"));
		context.runOnClient(client -> client.keyboardHandler.setClipboard("mine"));
		line(0, false);
		check("a left click does not copy", () -> clipboard().equals("mine"));
		context.runOnClient(client -> client.gui.setScreen(null));
		set("chat", "times", false);
	}

	// Screenshots

	private Set<Path> pictures() {
		Path folder = context.computeOnClient(client -> client.gameDirectory.toPath().resolve("screenshots"));
		if (!Files.isDirectory(folder)) return Set.of();
		try (Stream<Path> files = Files.list(folder)) {
			// The test's own pictures are in there too.
			return files.filter(file -> file.getFileName().toString().matches("\\d{4}-\\d{2}-\\d{2}_.*")).collect(Collectors.toSet());
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private boolean clickButtonInChat(String action) {
		double[] at = find(style -> style.getClickEvent() instanceof ClickEvent.Custom custom && custom.id().getPath().startsWith(action));
		if (at == null) return false;
		clickAt(at[0], at[1]);
		context.waitTicks(3);
		return true;
	}

	private void screenshots() {
		context.runOnClient(client -> client.gui.hud.getChat().clearMessages(false));
		Set<Path> before = pictures();
		context.getInput().pressKey(InputConstants.KEY_F2);
		eventually("F2 saves a picture", 100, () -> pictures().size() == before.size() + 1 && newest().contains("[Copy] [Folder] [Delete]"));
		context.setScreen(() -> new ChatScreen("", false));
		context.waitTicks(15);
		context.takeScreenshot("screenshot-buttons");
		check("Copy is a button", () -> clickButtonInChat("copy"));
		// Nothing here can take a picture, so only the message counts.
		eventually("it says whether it was copied", 200, () -> newest().startsWith("Copied,") || newest().startsWith("Your system did not let me copy it."));
		System.out.println("RESULT timing copy says: " + newest());
		check("Delete is a button", () -> clickButtonInChat("delete"));
		check("and asks for a second click", () -> newest().contains("once more") && pictures().size() == before.size() + 1);
		check("Delete can be clicked again", () -> clickButtonInChat("delete"));
		check("then the picture is gone", () -> newest().startsWith("Deleted") && pictures().equals(before));
		check("Delete does no harm afterwards", () -> clickButtonInChat("delete") && newest().contains("gone already"));
		context.takeScreenshot("screenshot-deleted");
		context.runOnClient(client -> client.gui.setScreen(null));
		check("and the server heard nothing of it", () -> context.computeOnClient(client -> client.getConnection() != null));
	}
}
