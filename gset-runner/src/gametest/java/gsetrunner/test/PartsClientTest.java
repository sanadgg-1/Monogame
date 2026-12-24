package gsetrunner.test;

import grindworker.GrindWorker;
import grindworker.Job;
import gsetrunner.PartHelp;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Silverfish;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.phys.AABB;

/** Every part of a run on its own. */
@SuppressWarnings("UnstableApiUsage")
public final class PartsClientTest extends RunTest {
	@Override
	protected void run() {
		joined(() -> {
			// The quick ones can be played alone.
			boolean all = !"shelves".equals(System.getenv("SAMPLES"));
			if (all) chests();
			shelves();
			cramped();
			if (!all) return;
			anvil();
			fenced();
			farm();
			grinder();
		});
	}

	private void part(String test, int ticks, Supplier<Job> job) {
		String problem = context.computeOnClient(client -> GrindWorker.worker().start(List.of(job.get())));
		if (problem != null) System.out.println("RESULT state could not start: " + problem);
		await(test, ticks);
	}

	private void chests() {
		fresh();
		BlockPos far = new BlockPos(12, 101, 6);
		BlockPos full = new BlockPos(-8, 101, 4);
		BlockPos next = new BlockPos(-6, 101, 4);
		BlockPos sorted = new BlockPos(-8, 101, 7);
		chest(far, Blocks.CHEST, true, new ItemStack(Items.SPRUCE_LOG, 64), new ItemStack(Items.OAK_LOG, 64), new ItemStack(Items.SPRUCE_LOG, 64));
		give(new ItemStack(Items.IRON_SWORD));
		command("tp @p 0.5 101 0.5");
		context.waitTicks(5);
		part("fetching logs", 300, () -> PartHelp.fetch("#minecraft:logs", 100));
		check("takes whole stacks until there is enough", () -> carried(stack -> stack.getItem().toString().endsWith("_log")) == 128 && inChest(far, stack -> true) == 64);
		part("fetching what is not there", 100, () -> PartHelp.fetch("minecraft:diamond", 3));
		check("says that there is not enough", () -> result().contains("less Diamond than expected"));

		ItemStack[] junk = IntStream.range(0, 27).mapToObj(i -> new ItemStack(Items.COBBLESTONE, 64)).toArray(ItemStack[]::new);
		junk[26] = new ItemStack(Items.OAK_LOG, 60);
		chest(full, Blocks.CHEST, false, junk);
		chest(next, Blocks.BARREL, false);
		chest(sorted, Blocks.BARREL, false, new ItemStack(Items.DIAMOND));
		give(new ItemStack(Items.IRON_SWORD), new ItemStack(Items.OAK_LOG, 64), new ItemStack(Items.OAK_LOG, 30));
		part("storing logs", 400, () -> PartHelp.store(full, new ItemStack(Items.OAK_LOG)));
		check("goes on in the empty barrel next to a full chest", () -> carried(Items.OAK_LOG) == 0 && inChest(full, stack -> stack.is(Items.OAK_LOG)) == 64 && inChest(next, stack -> stack.is(Items.OAK_LOG)) == 90 && inChest(sorted, stack -> true) == 1 && carried(Items.IRON_SWORD) == 1);
	}

	private void shelves() {
		fresh();
		give(enchant(new ItemStack(Items.DIAMOND_AXE), Enchantments.SILK_TOUCH, 1), new ItemStack(Items.IRON_AXE), new ItemStack(Items.BOOKSHELF, 5));
		part("breaking bookshelves", 900, () -> PartHelp.shelves(5));
		check("gets three books from each", () -> carried(Items.BOOK) == 15 && carried(Items.BOOKSHELF) == 0 && dropped(stack -> true) == 0);
	}

	/** Books fly onto the anvil, behind the chest and into the corners. */
	private void cramped() {
		fresh();
		command("fill -2 101 -3 3 103 -3 minecraft:stone_bricks");
		command("fill -2 101 3 3 103 3 minecraft:stone_bricks");
		command("fill -2 101 -3 -2 103 3 minecraft:stone_bricks");
		command("fill 3 101 -3 3 103 3 minecraft:stone_bricks");
		set(new BlockPos(2, 101, 1), Blocks.ANVIL);
		set(new BlockPos(2, 101, 2), Blocks.CRAFTING_TABLE);
		set(new BlockPos(-1, 101, 2), Blocks.GRINDSTONE);
		set(new BlockPos(0, 101, 2), Blocks.CHEST);
		set(new BlockPos(2, 101, -1), Blocks.BREWING_STAND);
		give(new ItemStack(Items.IRON_AXE), new ItemStack(Items.BOOKSHELF, 40));
		part("breaking bookshelves in a cramped room", 4000, () -> PartHelp.shelves(40));
		check("gets every book there too", () -> carried(Items.BOOK) == 120 && dropped(stack -> true) == 0);
	}

	private void anvil() {
		fresh();
		BlockPos pos = new BlockPos(9, 101, -6);
		give(new ItemStack(Items.IRON_SWORD), new ItemStack(Items.ANVIL));
		part("placing an anvil", 300, () -> PartHelp.anvil(pos));
		check("the anvil stands there", () -> server.computeOnServer(s -> level().getBlockState(pos).is(BlockTags.ANVIL)) && carried(Items.ANVIL) == 0);
	}

	private static final BlockPos STAND = new BlockPos(5, 101, 5);
	private static final BlockPos DISPENSER = new BlockPos(5, 103, 7);

	/** A husk that nothing kills soon stands in a cell under a dispenser. Silverfish get out in front. */
	private Mob host() {
		command("fill 3 101 6 7 103 9 minecraft:glass");
		command("fill 4 101 6 6 102 8 minecraft:air");
		set(DISPENSER, Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.DOWN));
		set(DISPENSER.north(), Blocks.STONE_BUTTON.defaultBlockState().setValue(ButtonBlock.FACING, Direction.NORTH));
		return server.computeOnServer(s -> {
			Mob husk = EntityTypes.HUSK.create(level(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
			husk.setPos(5.5, 101, 7.5);
			husk.setNoAi(true);
			husk.setPersistenceRequired();
			husk.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
			husk.setHealth(1000);
			level().addFreshEntity(husk);
			return husk;
		});
	}

	private static ItemStack infestation() {
		return PotionContents.createItemStack(Items.SPLASH_POTION, BuiltInRegistries.POTION.wrapAsHolder(Potions.INFESTED.value()));
	}

	private void farm() {
		fresh();
		Mob host = host();
		onServer(() -> put(DISPENSER, 0, infestation()));
		Villager bystander = villager(-3.5, -3.5, VillagerProfession.FARMER, 1);
		give(new ItemStack(Items.STICK), enchant(new ItemStack(Items.NETHERITE_SWORD), Enchantments.MENDING, 1), new ItemStack(Items.DIAMOND_SWORD));
		onServer(() -> {
			player().getInventory().getItem(1).setDamageValue(500);
			player().getInventory().setItem(8, new ItemStack(Items.COOKED_BEEF, 16));
		});
		wearArmor();
		context.takeScreenshot("farm");
		part("an Infestation farm", 6000, () -> PartHelp.farm(STAND, 0, 10, 5));
		check("gets the levels", () -> server.computeOnServer(s -> player().experienceLevel >= 5));
		check("used the potion in the dispenser", () -> inChest(DISPENSER, stack -> true) == 0);
		check("takes the sword without Mending", () -> server.computeOnServer(s -> player().getInventory().getItem(1).getDamageValue() == 500));
		check("harms nobody else", () -> server.computeOnServer(s -> bystander.getHealth() == bystander.getMaxHealth()));

		// The potion wears off, and the player carries more.
		onServer(() -> {
			host.removeAllEffects();
			level().getEntitiesOfClass(Silverfish.class, new AABB(MIDDLE).inflate(30)).forEach(fish -> fish.discard());
			player().getInventory().setItem(5, infestation());
			player().getInventory().setItem(6, infestation());
			player().setHealth(20);
			player().setExperienceLevels(0);
		});
		context.waitTicks(10);
		part("a farm without potions", 6000, () -> PartHelp.farm(STAND, 0, 10, 3));
		check("fills the dispenser and goes on", () -> server.computeOnServer(s -> player().experienceLevel >= 3) && carried(Items.SPLASH_POTION) == 0);

		onServer(() -> {
			host.removeAllEffects();
			for (int i = 0; i < 9; i++) put(DISPENSER, i, ItemStack.EMPTY);
			level().getEntitiesOfClass(Silverfish.class, new AABB(MIDDLE).inflate(30)).forEach(fish -> fish.discard());
			player().setHealth(20);
			player().setExperienceLevels(0);
		});
		context.waitTicks(10);
		part("a farm that is out of potions", 600, () -> PartHelp.farm(STAND, 0, 10, 3));
		check("says so", () -> result().contains("out of Infestation potions"));
		onServer(host::discard);
		context.waitTicks(10);
		part("a farm without its mob", 600, () -> PartHelp.farm(STAND, 0, 10, 3));
		check("says that too", () -> result().contains("no mob is in the XP farm"));
	}

	/** Something hurts the mob all the time, and the silverfish can't get out from behind a fence. */
	private void fenced() {
		fresh();
		command("fill 3 101 6 7 103 12 minecraft:glass");
		command("fill 4 101 6 6 102 11 minecraft:air");
		command("fill 4 101 6 6 101 6 minecraft:oak_fence");
		BlockPos dispenser = new BlockPos(5, 103, 10);
		set(dispenser, Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.DOWN));
		// A line of dust on the roof leads from the button to the dispenser.
		command("fill 3 103 6 3 103 10 minecraft:smooth_quartz");
		set(new BlockPos(3, 103, 5), Blocks.STONE_BUTTON.defaultBlockState().setValue(ButtonBlock.FACING, Direction.NORTH));
		command("fill 4 103 10 4 103 10 minecraft:smooth_quartz");
		command("fill 3 104 6 3 104 10 minecraft:redstone_wire");
		command("setblock 4 104 10 minecraft:redstone_wire");
		Mob host = server.computeOnServer(s -> {
			for (int i = 0; i < 3; i++) put(dispenser, i, infestation());
			Mob husk = EntityTypes.HUSK.create(level(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
			husk.setPos(5.5, 101, 10.5);
			husk.setNoAi(true);
			husk.setPersistenceRequired();
			husk.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
			husk.setHealth(1000);
			level().addFreshEntity(husk);
			return husk;
		});
		give(new ItemStack(Items.DIAMOND_SWORD));
		context.waitTicks(10);
		String problem = context.computeOnClient(client -> GrindWorker.worker().start(List.of(PartHelp.farm(STAND, 0, 30, 30))));
		if (problem != null) System.out.println("RESULT state could not start: " + problem);
		int[] ticks = {0};
		List<Integer> presses = new java.util.ArrayList<>();
		while (isBusy() && ticks[0] < 3900) {
			context.waitTick();
			if (ticks[0]++ % 12 == 0) command("damage @e[type=minecraft:husk,limit=1] 1 minecraft:cactus");
			if (ticks[0] == 600) context.takeScreenshot("fence");
			if (ticks[0] % 5 == 0 && inChest(dispenser, stack -> true) < 3 - presses.size()) presses.add(ticks[0]);
			// The way to the anvil and back.
			if (ticks[0] == 1500) context.runOnClient(client -> {
				GrindWorker.worker().stop(null);
				GrindWorker.worker().start(List.of(PartHelp.farm(STAND, 0, 30, 30)));
			});
		}
		System.out.println("RESULT log pressed at " + presses + ", " + status());
		check("presses the button again after three minutes", () -> presses.size() == 2 && presses.get(0) < 200 && presses.get(1) - presses.get(0) >= 3595 && presses.get(1) - presses.get(0) < 3700);
		context.runOnClient(client -> GrindWorker.worker().stop(null));
		check("hits the silverfish through the fence", () -> server.computeOnServer(s -> player().experienceLevel >= 5));
		check("leaves the mob alone", () -> server.computeOnServer(s -> host.isAlive() && host.getLastHurtByMob() == null));
		check("nothing got out", () -> server.computeOnServer(s -> player().getHealth() == 20));
	}

	/** Zombies fall down one after the other. */
	private void grinder() {
		fresh();
		give(new ItemStack(Items.DIAMOND_SWORD));
		String problem = context.computeOnClient(client -> GrindWorker.worker().start(List.of(PartHelp.farm(STAND, 0, 10, 3))));
		if (problem != null) System.out.println("RESULT state could not start: " + problem);
		int[] ticks = {0};
		await("an ordinary mob farm", 1500, () -> {
			if (ticks[0]++ % 40 == 0) command("summon minecraft:husk 5.5 101 7.5 {NoAI:1b,Health:4f}");
		});
		check("hits what comes", () -> server.computeOnServer(s -> player().experienceLevel >= 3));
	}
}
