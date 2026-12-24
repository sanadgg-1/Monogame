package kitautopilot.test;

import kitautopilot.Autopilot;
import kittracker.plan.Keys;
import kittracker.plan.Method;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;

/** Real villagers and prices: buys lower books when nobody sells the right one, and combines them with a few levels at a time. */
public final class CombineClientTest extends AutopilotTest {
	private static final BlockPos ANVIL = new BlockPos(3, 101, 3);
	private static final String THREE = Keys.book("minecraft:protection", 3);
	private static final String FOUR = Keys.book("minecraft:protection", 4);

	@Override
	protected void run() {
		joined(() -> {
			set(ANVIL, Blocks.ANVIL);
			Villager librarian = villager(0.5, 6.5, VillagerProfession.LIBRARIAN, 5, sells(9, book(Enchantments.PROTECTION, 3), 12), sells(17, book(Enchantments.UNBREAKING, 3), 12));
			ItemStack want = enchant(enchant(new ItemStack(Items.DIAMOND_CHESTPLATE), Enchantments.PROTECTION, 4), Enchantments.UNBREAKING, 3);
			kit(1, want);
			context.runOnClient(client -> tracker().tradeOnlyWith(trader -> true));
			give(new ItemStack(Items.EMERALD, 64), new ItemStack(Items.BOOK, 5), new ItemStack(Items.DIAMOND_CHESTPLATE));
			levels(1);
			check("before anyone was asked nobody sells books", () -> context.computeOnClient(client -> tracker().methods().of(FOUR).stream().noneMatch(method -> method.kind() == Method.Kind.BUY)));
			approach(librarian);
			use();
			eventually("buys two level III books", 200, () -> server.computeOnServer(s -> has(book(Enchantments.PROTECTION, 3)) == 2 && has(book(Enchantments.UNBREAKING, 3)) == 1 && has(Items.EMERALD) == 64 - 35 && has(Items.BOOK) == 2) && screenName().isEmpty());
			check("the plan combines them", () -> context.computeOnClient(client -> tracker().plan().steps().stream().anyMatch(step -> step.output().equals(FOUR) && step.method().kind() == Method.Kind.COMBINE)));

			click();
			context.waitTicks(20);
			context.takeScreenshot("needs-levels");
			eventuallyOnServer(1, "waits for the first level it needs", () -> has(book(Enchantments.PROTECTION, 3)) == 2);
			check("says that only levels are missing", () -> context.computeOnClient(client -> Autopilot.work().stream().anyMatch(work -> work.station().equals("anvil") && work.onlyLevels() && work.levels() == 4)));
			close();

			levels(4);
			click();
			eventuallyOnServer(200, "makes a level IV book", () -> made(book(Enchantments.PROTECTION, 4)) && has(book(Enchantments.PROTECTION, 3)) == 0 && player().experienceLevel == 0);
			context.waitTicks(10);
			check("is not working any more", () -> context.computeOnClient(client -> !Autopilot.isWorking()));
			close();
			// One step at a time, with only as many levels as that step costs.
			for (int i = 0; i < 6 && !server.computeOnServer(s -> has(want) == 1 || made(want)); i++) {
				int needed = context.computeOnClient(client -> Autopilot.work().stream().mapToInt(Autopilot.Work::levels).max().orElse(0));
				System.out.println("RESULT timing step " + i + " needs level " + needed);
				levels(needed);
				click();
				context.waitTicks(40);
				close();
			}
			eventuallyOnServer(1, "finishes the chestplate step by step", () -> made(want) && has(Items.ENCHANTED_BOOK) == 0 && dropped() == 0);
		});
	}

	private boolean made(ItemStack want) {
		return player().getInventory().getNonEquipmentItems().stream().anyMatch(stack -> stack.is(want.getItem()) && kittracker.Things.enchants(stack).equals(kittracker.Things.enchants(want)));
	}

	private void click() {
		aim(ANVIL);
		use();
	}
}
