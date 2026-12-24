package sanadianhud.test;

import com.mojang.blaze3d.platform.InputConstants;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import sanadianhud.SanadianHud;
import sanadianhud.Smooth;
import sanadianhud.element.Element;
import sanadianhud.gui.SettingsScreen;

/** Everything that slides, fades or rolls, frame by frame as on a computer with 60 frames per second. */
@SuppressWarnings("UnstableApiUsage")
public final class MotionClientTest extends HudTest {
	private static final int FRAME_MILLIS = 16;

	@Override
	protected void run() {
		springs();
		mainMenu();
		options();
		joined(() -> {
			size(1280, 720, 3);
			onServer(() -> player().teleportTo(0.5, 101, 0.5));
			context.waitTicks(20);
			tabList();
			chat();
			inventories();
			panels();
			hotbar();
			blockFrame();
			settings();
		});
	}

	// Time

	private void frame() {
		context.runOnClient(client -> Clock.advance(FRAME_MILLIS));
		context.waitTick();
	}

	/** From here on time only passes in {@link #frame()}. */
	private void stopClock() {
		context.runOnClient(client -> Clock.stop());
	}

	private void runClock() {
		context.runOnClient(client -> Clock.run());
	}

	private void frames(String name, int count) {
		for (int i = 1; i <= count; i++) {
			frame();
			context.takeScreenshot(name + "-" + i);
		}
		runClock();
	}

	private static void advance(double seconds) {
		try {
			Method advance = Smooth.class.getDeclaredMethod("advance", double.class);
			advance.setAccessible(true);
			advance.invoke(null, seconds);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private static Field field(Class<?> type, String name) throws ReflectiveOperationException {
		Field field = type.getDeclaredField(name);
		field.setAccessible(true);
		return field;
	}

	private static <T> T read(Object from, Class<?> type, String name) {
		try {
			@SuppressWarnings("unchecked")
			T value = (T) field(type, name).get(from);
			return value;
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private void springs() {
		check("a movement looks the same at 30, 60, 144 and 240 frames per second", () -> context.computeOnClient(client -> {
			List<Double> places = new ArrayList<>();
			for (int fps : new int[] {30, 60, 150, 240}) {
				for (int i = 0; i < 100; i++) advance(1.0 / fps);
				Smooth smooth = new Smooth(20);
				smooth.jump(0);
				for (int i = 0; i < fps / 10; i++) {
					advance(1.0 / fps);
					smooth.to(1);
				}
				places.add((double) smooth.value());
			}
			return places.stream().allMatch(place -> Math.abs(place - places.getFirst()) < 0.001) && places.getFirst() > 0.85;
		}));
		check("it never swings past its goal, however often that changes", () -> context.computeOnClient(client -> {
			Random random = new Random(1);
			Smooth smooth = new Smooth(20);
			smooth.jump(0.5);
			float goal = 0;
			for (int i = 0; i < 5000; i++) {
				if (random.nextInt(4) == 0) goal = random.nextInt(2);
				advance(0.002 + 0.03 * random.nextDouble());
				float at = smooth.to(goal);
				if (at < -0.0001 || at > 1.0001) throw new AssertionError("at " + at);
			}
			return true;
		}));
		check("it speeds up and slows down without a jolt", () -> context.computeOnClient(client -> {
			for (int i = 0; i < 100; i++) advance(1 / 240.0);
			Smooth smooth = new Smooth(20);
			smooth.jump(0);
			float last = 0;
			float lastStep = 0;
			float hardest = 0;
			for (int i = 0; i < 120; i++) {
				advance(1 / 240.0);
				float at = smooth.to(1);
				hardest = Math.max(hardest, Math.abs(at - last - lastStep));
				lastStep = at - last;
				last = at;
			}
			// A movement that only slows down would jolt by 0.08 in its first frame.
			return last == 1 && hardest < 0.025F;
		}));
		check("one slow frame does not swallow an animation", () -> context.computeOnClient(client -> {
			for (int i = 0; i < 100; i++) advance(1 / 60.0);
			Smooth smooth = new Smooth(20);
			smooth.jump(0);
			advance(0.2);
			return smooth.to(1) < 0.4F;
		}));
	}

	/** The clock used to stand still outside a world. */
	private void mainMenu() {
		context.setScreen(TitleScreen::new);
		context.waitTicks(10);
		AbstractWidget button = context.computeOnClient(client -> client.gui.screen().children().stream().filter(Button.class::isInstance).map(AbstractWidget.class::cast).skip(1).findFirst().orElseThrow());
		context.getInput().setCursorPos(0, 0);
		context.waitTicks(20);
		float before = hot(button);
		int scale = context.computeOnClient(client -> client.getWindow().getGuiScale());
		context.getInput().setCursorPos((button.getX() + button.getWidth() / 2.0) * scale, (button.getY() + button.getHeight() / 2.0) * scale);
		eventually("a button in the main menu lights up", 40, () -> {
			if (before != 0 || hot(button) != 1) throw new AssertionError(before + " " + hot(button));
			return true;
		});
		context.takeScreenshot("main-menu");
	}

	/** The game's own lists roll too. */
	private void options() {
		context.setScreen(() -> new KeyBindsScreen(new TitleScreen(), Minecraft.getInstance().options));
		context.waitTicks(10);
		AbstractSelectionList<?> list = context.computeOnClient(client -> client.gui.screen().children().stream().filter(AbstractSelectionList.class::isInstance).map(AbstractSelectionList.class::cast).findFirst().orElseThrow());
		moveTo(200, 120);
		stopClock();
		context.getInput().scroll(-3);
		List<Double> places = new ArrayList<>();
		for (int i = 1; i <= 30; i++) {
			frame();
			places.add(context.computeOnClient(client -> list.scrollAmount()));
			if (i < 6) context.takeScreenshot("options-" + i);
		}
		runClock();
		check("the game's own lists roll when the wheel turns", () -> {
			for (int i = 1; i < places.size(); i++) if (places.get(i) < places.get(i - 1)) throw new AssertionError(places);
			double end = places.getLast();
			if (end <= 20 || end != Math.min(list.maxScrollAmount(), Math.round(end)) || places.stream().filter(place -> place > 0 && place < end).count() < 5) throw new AssertionError(places + " of " + list.maxScrollAmount());
			return true;
		});
		context.runOnClient(client -> {
			list.mouseScrolled(200, 120, 0, 3);
			list.setScrollAmount(5);
		});
		context.waitTicks(10);
		check("the bar has the last word", () -> list.scrollAmount() == 5);
	}

	private static float hot(AbstractWidget button) {
		for (Class<?> type = button.getClass(); type != null; type = type.getSuperclass()) {
			for (Field field : type.getDeclaredFields()) if (field.getType() == Smooth.class) return MotionClientTest.<Smooth>read(button, type, field.getName()).value();
		}
		throw new AssertionError("no light in " + button);
	}

	private void tabList() {
		fakePlayers(30);
		context.getInput().holdKey(options -> options.keyPlayerList);
		frame();
		context.takeScreenshot("tab-first-frame");
		check("the tab list stands complete in its first frame", () -> context.computeOnClient(client -> read(group("tab"), group("tab").getClass(), "sheet") != null));
		context.getInput().releaseKey(options -> options.keyPlayerList);
		frame();
		check("and is gone one frame after the key is let go", () -> context.computeOnClient(client -> read(group("tab"), group("tab").getClass(), "sheet") == null));
	}

	// Chat

	private int scrolled() {
		return context.computeOnClient(client -> read(client.gui.hud.getChat(), ChatComponent.class, "chatScrollbarPos"));
	}

	private float slide() {
		return context.computeOnClient(client -> MotionClientTest.<Smooth>read(SanadianHud.chat(), SanadianHud.chat().getClass(), "offset").value());
	}

	private void say(int from, int to) {
		context.runOnClient(client -> {
			for (int i = from; i <= to; i++) client.gui.hud.getChat().addServerSystemMessage(Component.literal("Message number " + i + (i % 3 == 0 ? " with a lot more to say, so that it needs more than one line of the chat to fit in there" : "")));
		});
	}

	private void chat() {
		say(1, 40);
		context.waitTicks(20);
		stopClock();
		say(41, 43);
		float start = slide();
		check("four new lines start below the chat", () -> start >= 4);
		frames("chat-new", 4);
		eventually("and arrive at their place", 40, () -> slide() == 0 && scrolled() == 0);
		context.setScreen(() -> new ChatScreen("", false));
		context.waitTicks(10);
		context.takeScreenshot("chat-open");
		context.getInput().setCursorPos(200, 400);
		stopClock();
		context.getInput().scroll(1);
		check("the wheel goes seven lines up", () -> scrolled() == 7);
		frames("chat-scroll", 4);
		eventually("and rolls there", 40, () -> slide() == 0 && scrolled() == 7);
		context.takeScreenshot("chat-scrolled");
		say(44, 46);
		float moved = slide();
		check("new messages do not move what the player is reading", () -> moved == 0 && scrolled() == 11);
		context.waitTick();
		context.takeScreenshot("chat-scrolled-more-below");
		context.runOnClient(client -> {
			for (int i = 0; i < 4; i++) client.gui.hud.getChat().addServerSystemMessage(Component.literal("The same again"));
		});
		context.setScreen(() -> null);
		context.waitTicks(20);
	}

	private void inventories() {
		give(new ItemStack(Items.DIAMOND, 12), new ItemStack(Items.OAK_LOG, 64));
		stopClock();
		context.runOnClient(client -> client.gui.setScreen(new InventoryScreen(client.player)));
		Smooth opening = context.computeOnClient(client -> read(SanadianHud.menus(), SanadianHud.menus().getClass(), "opening"));
		frames("inventory", 5);
		eventually("an inventory slides into place", 40, () -> opening.value() == 0);
		context.takeScreenshot("inventory-open");
		context.runOnClient(client -> client.gui.setScreen(new InventoryScreen(client.player)));
		frame();
		float page = opening.value();
		check("the next page of a menu opens in place", () -> page == 0);
		context.setScreen(() -> null);
		context.waitTicks(10);
	}

	// Panels

	private static float drawnY(Element element) {
		return read(element, Element.class, "drawnY");
	}

	private void panels() {
		onServer(() -> level().setBlockAndUpdate(new BlockPos(0, 102, 3), Blocks.DIAMOND_ORE.defaultBlockState()));
		context.getInput().lookAt(new BlockPos(0, 102, 3));
		context.waitTicks(20);
		Element target = (Element) group("target");
		float before = drawnY(target);
		command("bossbar add test:raid {\"text\":\"Raid\"}");
		command("bossbar set test:raid max 100");
		command("bossbar set test:raid value 62");
		stopClock();
		command("bossbar set test:raid players @a");
		List<Float> places = new ArrayList<>();
		for (int i = 0; i < 60; i++) {
			frame();
			places.add(drawnY(target));
			if (i < 8) context.takeScreenshot("boss-bar-" + i);
		}
		runClock();
		float distance = places.getLast() - before;
		check("a new boss bar slides the panel below it down", () -> {
			float last = before;
			for (float place : places) {
				if (place < last - 0.01F || place - last > 0.5F * distance) throw new AssertionError(before + " " + places);
				last = place;
			}
			if (distance <= 15 || places.getLast() != target.y()) throw new AssertionError(before + " " + places + " " + target.y());
			return true;
		});
		onServer(() -> {
			player().addEffect(new MobEffectInstance(MobEffects.STRENGTH, 9600, 1));
			player().addEffect(new MobEffectInstance(MobEffects.SPEED, 1800, 1));
			player().addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, -1, 0));
		});
		context.waitTicks(20);
		stopClock();
		onServer(() -> player().removeEffect(MobEffects.STRENGTH));
		context.waitTicks(2);
		frames("effect-gone", 6);
		stopClock();
		onServer(() -> {
			player().getInventory().add(new ItemStack(Items.EMERALD, 3));
			player().getInventory().add(new ItemStack(Items.GOLDEN_APPLE, 2));
		});
		frames("pickups", 7);
		stopClock();
		context.getInput().lookAt(new BlockPos(0, 130, 3));
		frames("look-away", 5);
		context.waitTicks(20);
		eventually("nothing is left of the block that was looked at", 40, () -> !target.shown());
		command("bossbar remove test:raid");
		context.waitTicks(30);
		context.takeScreenshot("panels-gone");
		check("the boss bar is gone too", () -> !((Element) group("boss")).shown());
	}

	private void hotbar() {
		Smooth slot = context.computeOnClient(client -> read(group("hotbar"), group("hotbar").getClass(), "slot"));
		context.getInput().pressKey(InputConstants.KEY_1);
		context.waitTicks(20);
		stopClock();
		context.getInput().pressKey(InputConstants.KEY_9);
		List<Float> places = new ArrayList<>();
		for (int i = 0; i < 30; i++) {
			frame();
			places.add(slot.value());
			if (i < 5) context.takeScreenshot("hotbar-" + i);
		}
		runClock();
		check("the marker glides over the slots to the last one", () -> {
			if (places.stream().filter(place -> place > 0.05F && place < 7.95F).count() < 4 || places.getLast() != 8) throw new AssertionError(places);
			return true;
		});
	}

	private void blockFrame() {
		onServer(() -> {
			for (int x = -2; x <= 2; x++) level().setBlockAndUpdate(new BlockPos(x, 102, 3), Blocks.STONE.defaultBlockState());
			level().setBlockAndUpdate(new BlockPos(2, 102, 3), Blocks.OAK_STAIRS.defaultBlockState());
		});
		context.getInput().lookAt(new BlockPos(0, 102, 3));
		context.waitTicks(20);
		stopClock();
		context.getInput().lookAt(new BlockPos(1, 102, 3));
		frames("block-frame", 5);
		context.getInput().lookAt(new BlockPos(2, 102, 3));
		context.waitTicks(20);
		context.takeScreenshot("block-frame-stairs");
		stopClock();
		context.getInput().lookAt(new BlockPos(0, 130, 3));
		frames("block-frame-away", 4);
	}

	private void settings() {
		context.runOnClient(client -> client.gui.setScreen(new SettingsScreen(SanadianHud.style())));
		context.waitTicks(10);
		context.getInput().setCursorPos(640, 400);
		stopClock();
		context.getInput().scroll(-1);
		context.getInput().scroll(-1);
		context.getInput().scroll(-1);
		frames("settings-scroll", 5);
		context.waitTicks(20);
		context.takeScreenshot("settings-scrolled");
		context.getInput().setCursorPos(640, 330);
		context.getInput().scroll(9);
		context.waitTicks(20);
		context.takeScreenshot("settings-top");
		context.setScreen(() -> null);
	}
}
