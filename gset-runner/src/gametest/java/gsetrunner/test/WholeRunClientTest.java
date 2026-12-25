package gsetrunner.test;

import gsetrunner.PartHelp;
import gsetrunner.Spot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.DispenserBlock;

/** From trees to finished helmets, with nothing but clean helmets and an axe to begin with. */
@SuppressWarnings("UnstableApiUsage")
public final class WholeRunClientTest extends RunTest {
	private static final BlockPos WOOD = new BlockPos(-10, 101, -6);
	private static final BlockPos STASH = new BlockPos(8, 101, -8);
	private static final BlockPos ANVIL = new BlockPos(12, 101, -4);
	private static final BlockPos FARM = new BlockPos(18, 101, 8);

	@Override
	protected void run() {
		joined(() -> {
			fresh();
			patch(-24, -7, 3, 3);
			villager(-2.5, 10.5, VillagerProfession.FLETCHER, 5, buys(32, Items.STICK));
			villager(0.5, 10.5, VillagerProfession.FLETCHER, 5, buys(32, Items.STICK));
			villager(3.5, 10.5, VillagerProfession.FLETCHER, 5, buys(32, Items.STICK));
			villager(6.5, 10.5, VillagerProfession.LIBRARIAN, 5, sells(3, new ItemStack(Items.BOOKSHELF), 12), sells(9, book(Enchantments.PROTECTION, 4), 12));
			villager(9.5, 10.5, VillagerProfession.LIBRARIAN, 5, sells(5, book(Enchantments.UNBREAKING, 3), 12), sells(20, book(Enchantments.PROTECTION, 4), 12));
			chest(WOOD, Blocks.CHEST, false, new ItemStack(Items.SPRUCE_LOG, 64), new ItemStack(Items.SPRUCE_LOG, 40));
			chest(STASH, Blocks.CHEST, false, new ItemStack(Items.DIAMOND_HELMET), new ItemStack(Items.DIAMOND_HELMET));
			set(ANVIL, Blocks.ANVIL);
			set(ANVIL.east(2), Blocks.CRAFTING_TABLE);
			farm();
			kit(2, helmet());
			give(enchant(new ItemStack(Items.DIAMOND_AXE), Enchantments.EFFICIENCY, 5), new ItemStack(Items.DIAMOND_SWORD), new ItemStack(Items.COOKED_BEEF, 32), new ItemStack(Items.SPRUCE_SAPLING, 36));
			wearArmor();
			context.runOnClient(client -> {
				PartHelp.forgetPlaces();
				PartHelp.place(Spot.TREES, new BlockPos(-20, 101, 3));
				PartHelp.place(Spot.WOOD, WOOD);
				PartHelp.place(Spot.VILLAGERS, new BlockPos(3, 101, 8));
				PartHelp.place(Spot.WORKSHOP, new BlockPos(13, 101, -2));
				PartHelp.place(Spot.STASH, STASH);
				PartHelp.place(Spot.XP_FARM, FARM, 0, 10);
			});
			context.waitTicks(20);
			context.takeScreenshot("base");
			startRun();
			await("a whole run", 24000);
			System.out.println("RESULT log needs " + context.computeOnClient(client -> PartHelp.needsYou()));
			check("both helmets lie in the stash", () -> inChest(STASH, stack -> isLike(stack, helmet())) == 2);
			// Single logs stay on the leaves until those are gone.
			check("nothing was dropped", () -> dropped(stack -> !stack.is(ItemTags.LOGS) && !stack.is(ItemTags.SAPLINGS) && !stack.is(Items.STICK) && !stack.is(Items.APPLE)) == 0);
			check("nearly no log was left behind", () -> dropped(stack -> stack.is(ItemTags.LOGS)) <= 40);
			check("the kits are complete", () -> context.computeOnClient(client -> tracker().plan().complete() == 2));
			check("says that it is ready", () -> result().contains("all 2 kits are ready"));
			check("kept the player's things", () -> carried(Items.DIAMOND_AXE) == 1 && carried(Items.DIAMOND_SWORD) == 1);
		});
	}

	/** A husk under a dispenser with one potion. */
	private void farm() {
		int x = FARM.getX();
		int z = FARM.getZ();
		command("fill " + (x - 2) + " 101 " + (z + 1) + " " + (x + 2) + " 103 " + (z + 4) + " minecraft:glass");
		command("fill " + (x - 1) + " 101 " + (z + 1) + " " + (x + 1) + " 102 " + (z + 3) + " minecraft:air");
		BlockPos dispenser = new BlockPos(x, 103, z + 2);
		set(dispenser, Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.DOWN));
		set(dispenser.north(), Blocks.STONE_BUTTON.defaultBlockState().setValue(ButtonBlock.FACING, Direction.NORTH));
		onServer(() -> {
			put(dispenser, 0, PotionContents.createItemStack(Items.SPLASH_POTION, BuiltInRegistries.POTION.wrapAsHolder(Potions.INFESTED.value())));
			put(dispenser, 1, PotionContents.createItemStack(Items.SPLASH_POTION, BuiltInRegistries.POTION.wrapAsHolder(Potions.INFESTED.value())));
			Mob husk = EntityTypes.HUSK.create(level(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
			husk.setPos(x + 0.5, 101, z + 2.5);
			husk.setNoAi(true);
			husk.setPersistenceRequired();
			husk.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
			husk.setHealth(1000);
			level().addFreshEntity(husk);
		});
	}
}
