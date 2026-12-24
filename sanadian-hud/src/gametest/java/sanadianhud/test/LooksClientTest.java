package sanadianhud.test;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import sanadianhud.SanadianHud;
import sanadianhud.element.Element;

/** Everything on the screen, in many situations. */
@SuppressWarnings("UnstableApiUsage")
public final class LooksClientTest extends HudTest {
	@Override
	protected void run() {
		joined(() -> {
			size(1280, 720, 3);
			outfit();
			context.getInput().lookAt(new BlockPos(0, 103, 12));
			shot("plain");
			busy();
			context.waitTicks(20);
			shot("busy");
			cost("everything");
			noOverlap("nothing overlaps at 1280 x 720 with GUI scale 3");
			tabList();
			for (int[] size : new int[][] {{1280, 720, 2}, {1920, 1080, 4}, {1920, 1080, 3}, {960, 720, 3}, {2560, 1440, 5}}) {
				size(size[0], size[1], size[2]);
				shot("busy-" + size[0] + "-" + size[2]);
				noOverlap("nothing overlaps at " + size[0] + " x " + size[1] + " with GUI scale " + size[2]);
			}
			size(1280, 720, 3);
			states();
			extras();
		});
	}

	private void noOverlap(String test) {
		check(test, () -> context.computeOnClient(client -> {
			List<Element> shown = SanadianHud.elements().stream().filter(Element::shown).toList();
			for (Element a : shown) for (Element b : shown) {
				if (a != b && a.x() < b.x() + b.drawnWidth() && b.x() < a.x() + a.drawnWidth() && a.y() < b.y() + b.drawnHeight() && b.y() < a.y() + a.drawnHeight()) {
					throw new AssertionError(a.name + " and " + b.name);
				}
			}
			return shown.size() > 6;
		}));
	}

	private void tabList() {
		context.getInput().holdKey(options -> options.keyPlayerList);
		shot("tab-1");
		fakePlayers(24);
		shot("tab-24");
		fakePlayers(95);
		shot("tab-95");
		cost("everything and 96 players");
		command("scoreboard objectives add points dummy");
		command("scoreboard objectives setdisplay list points");
		command("scoreboard players set Grian points 12");
		command("scoreboard players set PvPGod200986 points 1500");
		command("scoreboard players set @a points 7");
		context.runOnClient(client -> {
			client.gui.hud.getTabList().setHeader(Component.literal("\u00a7b\u00a7lDIAMOND SMP\n\u00a77Season 4"));
			client.gui.hud.getTabList().setFooter(Component.literal("\u00a77store.example.net  |  \u00a7fdiscord.gg/example"));
		});
		size(1920, 1080, 3);
		shot("tab-header");
		context.getInput().releaseKey(options -> options.keyPlayerList);
		context.waitTick();
		context.takeScreenshot("tab-just-closed");
		context.getInput().holdKey(options -> options.keyPlayerList);
		context.waitTick();
		context.takeScreenshot("tab-just-opened");
		context.getInput().releaseKey(options -> options.keyPlayerList);
		size(1280, 720, 3);
	}

	private void states() {
		onServer(() -> {
			player().removeAllEffects();
			player().addEffect(new MobEffectInstance(MobEffects.POISON, 200, 0));
			player().addEffect(new MobEffectInstance(MobEffects.HUNGER, 200, 0));
			player().setHealth(4);
		});
		shot("poison");
		onServer(() -> {
			player().removeAllEffects();
			player().addEffect(new MobEffectInstance(MobEffects.REGENERATION, 400, 0));
			player().getInventory().setItem(0, new ItemStack(Items.COOKED_BEEF, 10));
		});
		command("fill -1 101 -1 1 104 1 water");
		onServer(() -> player().setAirSupply(90));
		context.waitTicks(20);
		shot("under-water");
		command("fill -1 101 -1 1 104 1 air");
		command("summon horse 0.5 101 0.5 {Tame:1b,Tags:[\"ride\"],equipment:{saddle:{id:saddle}}}");
		command("ride @p mount @e[type=horse,limit=1]");
		context.waitTicks(10);
		context.getInput().holdKey(options -> options.keyJump);
		context.waitTicks(8);
		shot("horse");
		context.getInput().releaseKey(options -> options.keyJump);
		command("ride @p dismount");
		command("setblock 0 102 3 air");
		context.waitTicks(5);
		command("tp @e[type=horse] 0.5 101 3.5");
		context.waitTicks(10);
		context.runOnClient(client -> client.player.setXRot(10));
		context.waitTicks(5);
		shot("look-at-horse");
		command("kill @e[type=horse]");
		command("gamemode creative @a");
		shot("creative");
		command("gamemode spectator @a");
		shot("spectator");
		command("gamemode survival @a");
	}

	private void extras() {
		for (String id : List.of("compass", "keys", "crosshair")) context.runOnClient(client -> ((Element) group(id)).on = true);
		set("info", "nether", true);
		set("info", "clock", true);
		set("info", "played", true);
		set("info", "light", true);
		set("info", "speed", true);
		set("compass", "degrees", true);
		context.getInput().holdKey(options -> options.keyUp);
		context.getInput().holdKey(options -> options.keyLeft);
		set("style", "theme", "Crimson");
		set("crosshair", "shape", "Circle and dot");
		shot("extras");
		noOverlap("nothing overlaps with everything switched on");
		context.getInput().releaseKey(options -> options.keyUp);
		context.getInput().releaseKey(options -> options.keyLeft);
		set("style", "font", "Minecraft");
		set("style", "theme", "Emerald");
		shot("minecraft-font");
		set("style", "font", "Modern");
		context.getInput().pressKey(InputConstants.KEY_F3);
		context.waitTicks(5);
		shot("debug-screen");
		context.getInput().pressKey(InputConstants.KEY_F3);
		context.getInput().pressKey(InputConstants.KEY_F1);
		context.waitTicks(5);
		shot("hidden");
		context.getInput().pressKey(InputConstants.KEY_F1);
	}

	private void outfit() {
		give(new ItemStack(Items.NETHERITE_SWORD), new ItemStack(Items.NETHERITE_AXE), new ItemStack(Items.GOLDEN_APPLE, 32), new ItemStack(Items.ENDER_PEARL, 16), new ItemStack(Items.COOKED_BEEF, 64),
				new ItemStack(Items.OAK_LOG, 64), new ItemStack(Items.EXPERIENCE_BOTTLE, 64), new ItemStack(Items.TOTEM_OF_UNDYING), new ItemStack(Items.BOW), new ItemStack(Items.ARROW, 64), new ItemStack(Items.ARROW, 40), new ItemStack(Items.TOTEM_OF_UNDYING));
		onServer(() -> {
			player().setItemSlot(EquipmentSlot.HEAD, damaged(new ItemStack(Items.NETHERITE_HELMET), 0.1));
			player().setItemSlot(EquipmentSlot.CHEST, damaged(new ItemStack(Items.NETHERITE_CHESTPLATE), 0.5));
			player().setItemSlot(EquipmentSlot.LEGS, damaged(new ItemStack(Items.NETHERITE_LEGGINGS), 0.95));
			player().setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.NETHERITE_BOOTS));
			player().setItemSlot(EquipmentSlot.OFFHAND, damaged(new ItemStack(Items.SHIELD), 0.3));
			player().teleportTo(0.5, 101, 0.5);
			player().giveExperienceLevels(37);
			player().giveExperiencePoints(80);
		});
	}

	private static ItemStack damaged(ItemStack stack, double part) {
		stack.setDamageValue((int) (stack.getMaxDamage() * part));
		return stack;
	}

	private void busy() {
		command("scoreboard objectives add kills dummy {\"text\":\"DIAMOND SMP\",\"color\":\"aqua\",\"bold\":true}");
		command("scoreboard objectives setdisplay sidebar kills");
		int line = 6;
		for (String text : new String[]{"Balance: $1200", "Kills: 14", "Deaths: 3", "Clan: Spruce", "play.example.net"}) {
			command("scoreboard players set line" + line + " kills " + line);
			command("scoreboard players display name line" + line + " kills \"" + text + "\"");
			line--;
		}
		command("bossbar add test:raid {\"text\":\"Raid\"}");
		command("bossbar set test:raid players @a");
		command("bossbar set test:raid color red");
		command("bossbar set test:raid style notched_10");
		command("bossbar set test:raid max 100");
		command("bossbar set test:raid value 62");
		onServer(() -> {
			player().addEffect(new MobEffectInstance(MobEffects.STRENGTH, 9600, 1));
			player().addEffect(new MobEffectInstance(MobEffects.SPEED, 1800, 1));
			player().addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, -1, 0));
			player().addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 150, 0));
			player().addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 2400, 1));
			player().setHealth(13);
			player().getFoodData().setFoodLevel(14);
			player().getFoodData().setSaturation(6);
			player().getInventory().add(new ItemStack(Items.DIAMOND, 12));
			level().setBlockAndUpdate(new BlockPos(0, 102, 3), Blocks.DIAMOND_ORE.defaultBlockState());
		});
		context.getInput().lookAt(new BlockPos(0, 102, 3));
		context.waitTicks(2);
	}
}
