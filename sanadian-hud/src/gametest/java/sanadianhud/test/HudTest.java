package sanadianhud.test;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket.Action;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket.Entry;
import net.minecraft.world.level.GameType;
import sanadianhud.Group;
import sanadianhud.Option;
import sanadianhud.SanadianHud;
import sanadianhud.Smooth;
import testtools.ClientTest;

@SuppressWarnings("UnstableApiUsage")
abstract class HudTest extends ClientTest {
	private static final List<String> NAMES = List.of("Notch", "Technoblade", "Dream", "Grian", "Mumbo", "xX_Shadow_Xx", "PvPGod2009", "SpruceLord", "Mango", "Fletcher", "ObsidianJoe", "WardenBait", "Pearl", "TotemPopper", "Sweaty_Tryhard", "Elytra");

	protected void size(int width, int height, int guiScale) {
		context.getInput().resizeWindow(width, height);
		context.runOnClient(client -> client.options.guiScale().set(guiScale));
		context.waitTicks(3);
	}

	/** Adds players to the list that only this client sees. */
	protected void fakePlayers(int count) {
		context.runOnClient(client -> {
			List<Entry> entries = new ArrayList<>();
			for (int i = 0; i < count; i++) {
				String name = i < NAMES.size() ? NAMES.get(i) : NAMES.get(i % NAMES.size()) + i;
				UUID id = UUID.nameUUIDFromBytes(name.getBytes());
				GameType mode = i % 9 == 8 ? GameType.SPECTATOR : GameType.SURVIVAL;
				Component shown = i == 1 ? Component.literal("[King] ").withColor(0xFFC542).append(Component.literal(name).withColor(0xFFFFFF)) : null;
				entries.add(new Entry(id, new GameProfile(id, name), true, i * 37 % 420, mode, shown, true, 0, null));
			}
			var packet = new ClientboundPlayerInfoUpdatePacket(EnumSet.of(Action.ADD_PLAYER, Action.UPDATE_LISTED, Action.UPDATE_LATENCY, Action.UPDATE_GAME_MODE, Action.UPDATE_DISPLAY_NAME, Action.UPDATE_HAT), List.of());
			try {
				var field = ClientboundPlayerInfoUpdatePacket.class.getDeclaredField("entries");
				field.setAccessible(true);
				field.set(packet, entries);
			} catch (ReflectiveOperationException e) {
				throw new AssertionError(e);
			}
			client.getConnection().handlePlayerInfoUpdate(packet);
		});
		context.waitTicks(3);
	}

	protected Group group(String id) {
		return SanadianHud.groups().stream().filter(group -> group.id.equals(id)).findFirst().orElseThrow();
	}

	@SuppressWarnings("unchecked")
	protected <T extends Option> T option(String group, String key) {
		return (T) group(group).options().stream().filter(option -> option.key.equals(key)).findFirst().orElseThrow();
	}

	protected void set(String group, String key, boolean on) {
		context.runOnClient(client -> ((Option.Toggle) option(group, key)).set(on));
	}

	protected void set(String group, String key, String choice) {
		context.runOnClient(client -> {
			Option.Choice option = option(group, key);
			option.set(option.choices.indexOf(choice));
		});
	}

	/** A key together with Shift, Ctrl or Alt. The game reads those from the event, and the usual test input leaves them out. */
	protected void pressWith(int modifiers, int key) {
		context.runOnClient(client -> {
			for (int action : new int[] {InputConstants.PRESS, InputConstants.RELEASE}) call(client.keyboardHandler, "keyPress", client.getWindow().handle(), action, new KeyEvent(key, 0, modifiers));
		});
		context.waitTicks(3);
	}

	protected void mouseWith(int modifiers, int button, boolean down) {
		context.runOnClient(client -> call(client.mouseHandler, "onButton", client.getWindow().handle(), new MouseButtonInfo(button, modifiers), down ? InputConstants.PRESS : InputConstants.RELEASE));
		context.waitTicks(2);
	}

	private static void call(Object target, String name, Object... arguments) {
		try {
			var method = Stream.of(target.getClass().getDeclaredMethods()).filter(m -> m.getName().equals(name) && m.getParameterCount() == arguments.length).findFirst().orElseThrow();
			method.setAccessible(true);
			method.invoke(target, arguments);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	/** Prints how long the HUD takes per frame, once the game has warmed up. */
	protected void cost(String name) {
		for (int part = 0; part < 4; part++) {
			long before = context.computeOnClient(client -> {
				Meter.take(1);
				return Smooth.frame();
			});
			context.waitTicks(100);
			String taken = context.computeOnClient(client -> Meter.take(Smooth.frame() - before));
			System.out.println("RESULT timing " + name + ": " + taken);
		}
	}

	protected void shot(String name) {
		context.runOnClient(client -> client.gui.toastManager().clear());
		context.waitTicks(12);
		context.takeScreenshot(name);
	}
}
