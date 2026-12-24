package kitautopilot.test;

import java.util.List;
import kittracker.GodSet;
import kittracker.Things;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;

/** Auto Anvil: wiping, combining and upgrading with everything counted on the server. */
public final class WorkshopClientTest extends AutopilotTest {
	private static final BlockPos ANVIL = new BlockPos(0, 101, 3);
	private static final BlockPos GRINDSTONE = new BlockPos(1, 101, 3);
	private static final BlockPos TABLE = new BlockPos(-1, 101, 3);

	@Override
	protected void run() {
		joined(() -> {
			set(ANVIL, Blocks.ANVIL);
			set(GRINDSTONE, Blocks.GRINDSTONE);
			set(TABLE, Blocks.SMITHING_TABLE);
			godSet();
			wipesFirst();
			netherite();
			brokenAnvil();
			notEnough();
			leavesAlone();
			addLag(100);
			wipesFirst();
			netherite();
		});
	}

	private ItemStack sword() {
		return enchant(enchant(enchant(new ItemStack(Items.DIAMOND_SWORD), Enchantments.SHARPNESS, 5), Enchantments.MENDING, 1), Enchantments.UNBREAKING, 3);
	}

	/** Opens a station and leaves the rest to the mod. */
	private void click(BlockPos pos) {
		onServer(() -> player().teleportTo(0.5, 101, 0.5));
		context.waitTicks(10);
		context.getInput().lookAt(pos);
		context.waitTicks(2);
		use();
	}

	private boolean made(ItemStack like, int count) {
		int found = 0;
		for (ItemStack stack : player().getInventory().getNonEquipmentItems()) if (stack.is(like.getItem()) && Things.enchants(stack).equals(Things.enchants(like))) found += stack.getCount();
		return found == count;
	}

	/** Every piece of a diamond god set out of single books, on an anvil that does not break. */
	private void godSet() {
		List<ItemStack> pieces = context.computeOnClient(client -> GodSet.pieces("diamond", tracker().registries()));
		for (List<ItemStack> half : List.of(pieces.subList(0, 4), pieces.subList(4, 8))) {
			kit(1, half.toArray(ItemStack[]::new));
			List<ItemStack> parts = new java.util.ArrayList<>();
			for (ItemStack piece : half) {
				parts.add(new ItemStack(piece.getItem()));
				piece.getEnchantments().entrySet().forEach(entry -> parts.add(enchant(new ItemStack(Items.ENCHANTED_BOOK), entry.getKey().unwrapKey().orElseThrow(), entry.getIntValue())));
			}
			give(parts.toArray(ItemStack[]::new));
			levels(200);
			int before = server.computeOnServer(s -> player().experienceLevel);
			// Anvils break at random, so keep putting new ones down.
			click(ANVIL);
			for (int i = 0; i < 400 && !server.computeOnServer(s -> half.stream().allMatch(piece -> made(piece, 1))); i++) {
				if (server.computeOnServer(s -> level().getBlockState(ANVIL).isAir())) {
					set(ANVIL, Blocks.ANVIL);
					context.waitTicks(5);
					click(ANVIL);
				}
				context.waitTick();
			}
			eventuallyOnServer(1, "makes " + half.stream().map(piece -> piece.getItem().toString().replace("minecraft:diamond_", "")).toList(), () -> half.stream().allMatch(piece -> made(piece, 1)) && has(Items.ENCHANTED_BOOK) == 0 && dropped() == 0);
			System.out.println("RESULT timing levels " + before + " to " + server.computeOnServer(s -> player().experienceLevel));
			context.waitTicks(10);
			check("closes when done", () -> screenName().isEmpty());
		}
	}

	private void wipesFirst() {
		set(ANVIL, Blocks.ANVIL);
		kit(1, sword());
		give(enchant(enchant(new ItemStack(Items.DIAMOND_SWORD), Enchantments.KNOCKBACK, 2), Enchantments.SHARPNESS, 3), book(Enchantments.SHARPNESS, 5), book(Enchantments.MENDING, 1), book(Enchantments.UNBREAKING, 3));
		levels(60);
		click(ANVIL);
		eventuallyOnServer(500, "wipes the wrong enchantments off, then adds the books", () -> made(sword(), 1) && has(Items.ENCHANTED_BOOK) == 0 && dropped() == 0);
		context.waitTicks(10);
		close();
	}

	private void netherite() {
		set(ANVIL, Blocks.ANVIL);
		ItemStack want = enchant(enchant(new ItemStack(Items.NETHERITE_SWORD), Enchantments.SHARPNESS, 5), Enchantments.MENDING, 1);
		kit(1, want);
		give(new ItemStack(Items.DIAMOND_SWORD), book(Enchantments.SHARPNESS, 5), book(Enchantments.MENDING, 1), new ItemStack(Items.NETHERITE_INGOT, 3), new ItemStack(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE, 2));
		levels(60);
		click(ANVIL);
		eventuallyOnServer(500, "upgrades to netherite at the smithing table", () -> made(want, 1) && has(Items.NETHERITE_INGOT) == 2 && has(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE) == 1 && dropped() == 0);
		context.waitTicks(10);
		check("closes the smithing table", () -> screenName().isEmpty());
	}

	/** The anvil is taken away while the mod works on it. */
	private void brokenAnvil() {
		set(ANVIL, Blocks.ANVIL);
		kit(1, sword());
		give(new ItemStack(Items.DIAMOND_SWORD), book(Enchantments.SHARPNESS, 5), book(Enchantments.MENDING, 1), book(Enchantments.UNBREAKING, 3));
		levels(60);
		click(ANVIL);
		context.waitTicks(1);
		onServer(() -> level().setBlockAndUpdate(ANVIL, Blocks.AIR.defaultBlockState()));
		context.waitTicks(30);
		context.takeScreenshot("broken-anvil");
		eventuallyOnServer(1, "loses nothing when the anvil breaks", () -> has(Items.DIAMOND_SWORD) + dropped() >= 1);
		set(ANVIL, Blocks.ANVIL);
		click(ANVIL);
		eventuallyOnServer(500, "goes on at the next anvil", () -> made(sword(), 1) && has(Items.ENCHANTED_BOOK) == 0);
		context.waitTicks(10);
		close();
	}

	private void notEnough() {
		set(ANVIL, Blocks.ANVIL);
		kit(1, sword());
		give(new ItemStack(Items.DIAMOND_SWORD), book(Enchantments.SHARPNESS, 5), book(Enchantments.MENDING, 1));
		levels(60);
		click(ANVIL);
		context.waitTicks(20);
		context.takeScreenshot("missing-book");
		eventuallyOnServer(1, "does not start without all books", () -> has(Items.ENCHANTED_BOOK) == 2 && player().experienceLevel == 60);
		check("the anvil stays open to use by hand", () -> screenName().equals("AnvilScreen"));
		close();

		give(new ItemStack(Items.DIAMOND_SWORD), book(Enchantments.SHARPNESS, 5), book(Enchantments.MENDING, 1), book(Enchantments.UNBREAKING, 3));
		levels(2);
		click(ANVIL);
		context.waitTicks(20);
		context.takeScreenshot("missing-levels");
		eventuallyOnServer(1, "does not start without enough levels", () -> has(Items.ENCHANTED_BOOK) == 3 && player().experienceLevel == 2);
		close();
	}

	private void leavesAlone() {
		ItemStack named = new ItemStack(Items.DIAMOND_SWORD);
		named.set(DataComponents.CUSTOM_NAME, Component.literal("Mine"));
		kit(1, sword());
		give(named, book(Enchantments.SHARPNESS, 5), book(Enchantments.MENDING, 1), book(Enchantments.UNBREAKING, 3));
		levels(60);
		click(ANVIL);
		context.waitTicks(20);
		eventuallyOnServer(1, "leaves named gear alone", () -> has(Items.ENCHANTED_BOOK) == 3);
		close();

		give(new ItemStack(Items.DIAMOND_SWORD), book(Enchantments.SHARPNESS, 5), book(Enchantments.MENDING, 1), book(Enchantments.UNBREAKING, 3));
		context.getInput().holdKey(options -> options.keyShift);
		context.waitTicks(3);
		context.runOnClient(client -> client.player.getInventory().setSelectedSlot(8));
		click(ANVIL);
		context.waitTicks(20);
		context.getInput().releaseKey(options -> options.keyShift);
		eventuallyOnServer(1, "leaves the anvil alone when sneaking", () -> has(Items.ENCHANTED_BOOK) == 3);
		close();
	}
}
