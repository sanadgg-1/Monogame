package kitautopilot;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;
import kittracker.Offer;
import kittracker.Things;
import kittracker.Tracker;
import kittracker.plan.Anvil;
import kittracker.plan.Gear;
import kittracker.plan.GearPlanner;
import kittracker.plan.GearPlanner.Job;
import kittracker.plan.KitPlan;
import kittracker.plan.Keys;
import kittracker.plan.Method;
import kittracker.plan.Planner.Step;
import kittracker.plan.Stock;
import kittracker.plan.Thing;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.GrindstoneMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.SmithingMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Finishes gear for the kit from what the player carries: wipes it on a grindstone, adds books on an
 * anvil in the cheapest order, and upgrades it to netherite. Starts when the player opens any of the
 * three, and moves on to the others if they are within reach.
 */
final class Workshop {
	private static final String NAME = "Auto Anvil";
	private static final int OPEN_TIMEOUT = 60;
	private static final int RESULT_TIMEOUT = 40;

	enum Station {
		GRINDSTONE("a grindstone", state -> state.is(Blocks.GRINDSTONE)),
		ANVIL("an anvil", state -> state.is(BlockTags.ANVIL)),
		SMITHING_TABLE("a smithing table", state -> state.is(Blocks.SMITHING_TABLE));

		final String name;
		final Predicate<BlockState> block;

		Station(String name, Predicate<BlockState> block) {
			this.name = name;
			this.block = block;
		}

		static Station of(AbstractContainerMenu menu) {
			if (menu instanceof GrindstoneMenu) return GRINDSTONE;
			if (menu instanceof AnvilMenu) return ANVIL;
			return menu instanceof SmithingMenu ? SMITHING_TABLE : null;
		}
	}

	/** One anvil use. The gear here only names items and enchantments; past anvil work can differ. */
	record Combine(Gear left, Gear right, Gear result) {}

	/**
	 * A piece of gear to finish, or two books to make one of the next level.
	 *
	 * @param job null for books
	 * @param books null for gear
	 * @param missing what the player does not carry yet, or null when it can be done now
	 * @param levels what the next anvil step costs
	 * @param onlyLevels whether nothing but levels is missing
	 */
	record Task(Job job, Combine books, String missing, int levels, boolean onlyLevels) {
		Station station() {
			if (job == null) return Station.ANVIL;
			if (job.wipe()) return Station.GRINDSTONE;
			return job.books().steps().isEmpty() ? Station.SMITHING_TABLE : Station.ANVIL;
		}

		String name() {
			return KitAutopilot.name(job == null ? Keys.book(books.result().enchants()) : job.want().item());
		}
	}

	private final Config config;
	private final Clicks clicks;

	private BlockPos clicked;
	private boolean sneaking;
	private AbstractContainerMenu menu;
	private BlockPos stationPos;
	private boolean working;
	private final Deque<Combine> combines = new ArrayDeque<>();
	private Gear finishing;
	private int finished;
	/** The station being opened next, after the current one closes. */
	private Station next;
	private int waited;
	private boolean smithing;
	/** Items that did not move when they were clicked, by slot of the bag. Others like them are used instead. */
	private final Map<Integer, ItemStack> stuck = new HashMap<>();
	/** What was put into the station last, by slot of the bag. The server may still send it back. */
	private final Map<Integer, ItemStack> sent = new HashMap<>();

	Workshop(Config config, Clicks clicks) {
		this.config = config;
		this.clicks = clicks;
	}

	void clicked(BlockPos pos, boolean sneaking) {
		clicked = pos;
		this.sneaking = sneaking;
	}

	/** Whether it is at work here or on its way to the next station. */
	boolean isWorking() {
		return working;
	}

	void stop() {
		working = false;
		menu = null;
		next = null;
		combines.clear();
		finishing = null;
		finished = 0;
		smithing = false;
		stuck.clear();
		sent.clear();
	}

	void tick(Minecraft client, LocalPlayer player) {
		if (player.containerMenu != menu) {
			AbstractContainerMenu before = menu;
			menu = player.containerMenu;
			if (Station.of(menu) != null) {
				boolean continuing = next != null;
				next = null;
				waited = 0;
				stationPos = clicked;
				if (!continuing) begin(player);
			} else if (working && next == null && Station.of(before) != null) {
				closed(client, player, Station.of(before));
			}
		}
		if (!working) return;
		if (next != null && menu == player.inventoryMenu) {
			openNext(client);
			return;
		}
		if (Station.of(menu) != null && clicks.ready()) work(player, Station.of(menu));
	}

	private void begin(LocalPlayer player) {
		stop();
		menu = player.containerMenu;
		if (!config.workshop || sneaking) return;
		List<Task> tasks = tasks(menu);
		if (tasks.stream().noneMatch(task -> task.missing() == null)) {
			// Someone who only wants to rename a sword does not need a list of missing books.
			tasks.stream().findFirst().ifPresent(task -> KitAutopilot.say(NAME, task.name() + " still needs " + task.missing()));
			return;
		}
		working = true;
	}

	/** The menu closed while there was work left: an anvil broke, or the player closed it. */
	private void closed(Minecraft client, LocalPlayer player, Station station) {
		if (stationPos == null || station.block.test(client.level.getBlockState(stationPos))) {
			stop();
			return;
		}
		next = station;
		waited = 0;
		if (Stations.inReach(station.block).isEmpty()) done("the " + station.name.substring(station.name.indexOf(' ') + 1) + " broke. Place a new one and open it to go on");
	}

	private void openNext(Minecraft client) {
		if (client.gui.screen() != null) return;
		if (waited++ == 0) {
			List<BlockHitResult> stations = Stations.inReach(next.block);
			if (stations.isEmpty()) {
				done("next: open " + next.name);
				return;
			}
			Stations.use(stations.getFirst());
		} else if (waited > OPEN_TIMEOUT) {
			done("could not open " + next.name);
		}
	}

	private void done(String message) {
		String made = finished == 0 ? "" : finished + (finished == 1 ? " piece" : " pieces") + " finished";
		KitAutopilot.say(NAME, made.isEmpty() ? message : message.isEmpty() ? made : made + ", " + message);
		boolean close = Station.of(menu) != null;
		AbstractContainerMenu open = menu;
		stop();
		menu = open;
		if (close) Minecraft.getInstance().player.closeContainer();
	}

	private void work(LocalPlayer player, Station here) {
		if (refused(here)) return;
		if (here == Station.ANVIL && !combines.isEmpty()) {
			combine(player);
			return;
		}
		if (smithing) {
			takeUpgraded();
			return;
		}
		List<Task> tasks = tasks(menu);
		List<Task> ready = tasks.stream().filter(task -> task.missing() == null).toList();
		if (ready.isEmpty()) {
			done(!stuck.isEmpty() ? cannotMove(stuck.values().iterator().next()) : tasks.isEmpty() ? "" : tasks.getFirst().name() + " still needs " + tasks.getFirst().missing());
			return;
		}
		Task task = ready.stream().filter(any -> any.station() == here).findFirst().orElse(null);
		if (task == null) {
			next = ready.getFirst().station();
			waited = 0;
			if (Stations.inReach(next.block).isEmpty()) done("next: open " + next.name);
			else player.closeContainer();
			return;
		}
		switch (here) {
			case GRINDSTONE -> wipe(task.job().start());
			case ANVIL -> {
				finishing = task.job() == null || task.job().upgrade() ? null : task.job().want();
				if (task.job() == null) combines.add(task.books());
				else listCombines(task.job());
			}
			case SMITHING_TABLE -> upgrade(task.job().start());
		}
	}

	// What to do

	/** Gear and books for the kit that can be made from what the player carries, or almost. */
	List<Task> tasks(AbstractContainerMenu menu) {
		Tracker tracker = KitAutopilot.tracker();
		tracker.refresh();
		Map<Gear, Integer> wants = new HashMap<>();
		Map<Gear, Integer> have = new HashMap<>();
		for (Map.Entry<Thing, KitPlan.Line> line : tracker.plan().lines().entrySet()) if (line.getKey() instanceof Gear gear && !gear.isBook()) wants.put(gear, line.getValue().need());
		// Finished pieces in chests count, so no more are made than the kits need.
		tracker.storage().places().stream().filter(place -> place.counted).flatMap(place -> place.stock().gear().entrySet().stream())
				.filter(piece -> wants.keySet().stream().anyMatch(piece.getKey()::covers)).forEach(piece -> have.merge(piece.getKey(), piece.getValue(), Integer::sum));

		Stock carried = Slots.stock(bag(menu).stream().filter(slot -> usable(slot.getItem(), wants.keySet())).toList());
		carried.gear().forEach((piece, count) -> have.merge(piece, count, Integer::sum));
		Map<String, Double> left = new HashMap<>(carried.plain());
		GearPlanner planner = new GearPlanner(tracker.game());
		List<Task> tasks = new ArrayList<>();
		for (Job job : planner.plan(wants, have).jobs()) {
			if (!job.owned() || job.books() == null || Slots.find(bag(menu), stack -> is(stack, job.start())) == null) continue;
			for (int i = 0; i < Math.min(job.count(), carried.gear().getOrDefault(job.start(), 0)); i++) {
				String missing = null;
				for (Map.Entry<String, Double> need : job.needs().entrySet()) {
					if (!need.getKey().equals(Keys.XP) && left.getOrDefault(need.getKey(), 0.0) < need.getValue()) missing = KitAutopilot.name(need.getKey());
				}
				if (missing == null) job.needs().forEach((key, count) -> left.merge(key, -count, Double::sum));
				tasks.add(task(job, null, missing, job.wipe() ? 0 : firstCost(menu, planner, job)));
			}
		}
		for (Step step : tracker.plan().steps()) {
			if (step.method().kind() != Method.Kind.COMBINE) continue;
			String from = step.method().inputs().keySet().stream().filter(key -> !key.equals(Keys.XP)).findFirst().orElseThrow();
			Combine books = new Combine(book(from), book(from), book(step.output()));
			for (int i = 0; i < step.times() && left.getOrDefault(from, 0.0) >= 1; i++) {
				String missing = left.get(from) < 2 ? KitAutopilot.name(from) : null;
				left.merge(from, -2.0, Double::sum);
				tasks.add(task(null, books, missing, planner.book(books.result()).cost() + 2 * penalty(menu, books.left())));
			}
		}
		return tasks;
	}

	/** Levels only have to last for the next step. Farmed a few at a time they go much further than all at once. */
	private static Task task(Job job, Combine books, String missing, int levels) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (missing != null || player.hasInfiniteMaterials() || player.experienceLevel >= levels) return new Task(job, books, missing, levels, false);
		return new Task(job, books, "level " + levels, levels, true);
	}

	/** What the first anvil step of a job costs. */
	private int firstCost(AbstractContainerMenu menu, GearPlanner planner, Job job) {
		if (job.books().steps().isEmpty()) return 0;
		Anvil.Step step = job.books().steps().getFirst();
		if (step.added().isEmpty()) return cost(menu, planner, step) + job.start().penalty();
		// Books that go together come before the piece itself.
		while (!step.added().getFirst().added().isEmpty()) step = step.added().getFirst();
		return cost(menu, planner, step.added().getFirst()) + penalty(menu, book(step.book()));
	}

	private int cost(AbstractContainerMenu menu, GearPlanner planner, Anvil.Step step) {
		return planner.book(book(step.book())).cost() + penalty(menu, book(step.book()));
	}

	private int penalty(AbstractContainerMenu menu, Gear gear) {
		Slot slot = carried(menu, gear);
		return slot == null ? 0 : penalty(slot);
	}

	/** The book with this name in a plan. */
	private static Gear book(String key) {
		Map<String, Integer> enchants = new TreeMap<>();
		for (String part : Keys.contents(key).split(",")) enchants.put(part.substring(0, part.indexOf('/')), Integer.parseInt(part.substring(part.indexOf('/') + 1)));
		return new Gear(Keys.ENCHANTED_BOOK, enchants, 0);
	}

	/** Named gear is left alone, and so is used gear that would have to be wiped. */
	private static boolean usable(ItemStack stack, Set<Gear> wants) {
		if (stack.has(DataComponents.CUSTOM_NAME)) return false;
		if (!(Things.of(stack) instanceof Gear gear) || !stack.isDamaged() || gear.isBook()) return true;
		return wants.stream().anyMatch(gear::fits);
	}

	// Grindstone

	private void wipe(Gear start) {
		Slot from = carried(start);
		if (menu.getSlot(0).hasItem() || menu.getSlot(1).hasItem() || from == null) {
			done("the grindstone is in use");
			return;
		}
		if (!move(start)) {
			done(cannotMove(start));
			return;
		}
		clicks.move(menu.getSlot(2));
		clicks.sync();
	}

	// Anvil

	private void listCombines(Job job) {
		Gear piece = job.start();
		for (Anvil.Step step : job.books().steps()) piece = add(piece, build(step));
	}

	/** Lists the combines that make one book out of several, and returns that book. */
	private Gear build(Anvil.Step step) {
		Gear book = book(step.book());
		for (Anvil.Step added : step.added()) book = add(book, build(added));
		return book;
	}

	private Gear add(Gear left, Gear right) {
		Map<String, Integer> enchants = new TreeMap<>(left.enchants());
		right.enchants().forEach((enchantment, level) -> enchants.merge(enchantment, level, Math::max));
		Gear result = new Gear(left.item(), enchants, 0);
		combines.add(new Combine(left, right, result));
		return result;
	}

	private void combine(LocalPlayer player) {
		AnvilMenu anvil = (AnvilMenu) menu;
		Combine combine = combines.peek();
		if (anvil.getSlot(0).hasItem() || anvil.getSlot(1).hasItem()) {
			done("the anvil is in use");
			return;
		}
		Slot left = carried(combine.left());
		if (left == null || carried(combine.right()) == null) {
			done("an item for " + KitAutopilot.name(combine.left().item()) + " is gone");
			return;
		}
		if (!move(combine.left()) || !move(combine.right())) {
			boolean first = !anvil.getSlot(0).hasItem();
			takeBack(anvil);
			done(cannotMove(first ? combine.left() : combine.right()));
			return;
		}
		ItemStack result = anvil.getSlot(2).getItem();
		int cost = anvil.getCost();
		String problem = null;
		if (result.isEmpty() || !is(result, combine.result())) problem = cost >= 40 ? "the next step got too expensive" : "the anvil refused the next step";
		else if (player.experienceLevel < cost && !player.hasInfiniteMaterials()) problem = "the next step needs " + cost + " levels, you have " + player.experienceLevel;
		if (problem == null) {
			clicks.move(anvil.getSlot(2));
			if (anvil.getSlot(2).hasItem()) problem = "your inventory is full";
		}
		if (problem != null) {
			takeBack(anvil);
			done(problem);
			return;
		}
		combines.poll();
		if (combines.isEmpty() && finishing != null) finished++;
		// Anvils break. Waiting for the server means no click is ever sent to one that is gone.
		clicks.sync();
	}

	// Smithing table

	private void upgrade(Gear start) {
		for (int slot = 0; slot < 3; slot++) if (menu.getSlot(slot).hasItem()) clicks.move(menu.getSlot(slot));
		Slot template = Slots.find(Slots.carried(menu), stack -> stack.is(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE));
		Slot ingot = Slots.find(Slots.carried(menu), stack -> stack.is(Items.NETHERITE_INGOT));
		Slot base = carried(start);
		if (template == null || ingot == null || base == null) {
			done("an item for the netherite upgrade is gone");
			return;
		}
		clicks.move(template);
		if (!move(start)) {
			clicks.move(menu.getSlot(0));
			done(cannotMove(start));
			return;
		}
		clicks.move(ingot);
		clicks.sync();
		smithing = true;
		waited = 0;
	}

	/** Only the server knows what a smithing table makes, so this waits for the result to show up. */
	private void takeUpgraded() {
		Slot result = menu.getSlot(3);
		if (!result.hasItem()) {
			if (++waited > RESULT_TIMEOUT) done("the smithing table refused the upgrade");
			return;
		}
		clicks.move(result);
		smithing = false;
		if (result.hasItem()) {
			done("your inventory is full");
			return;
		}
		finished++;
		clicks.sync();
	}

	// Items

	/** What the player carries, without what does not move. */
	private List<Slot> bag(AbstractContainerMenu menu) {
		return Slots.carried(menu).stream().filter(slot -> !stuck.containsKey(slot.getContainerSlot()) || !ItemStack.matches(stuck.get(slot.getContainerSlot()), slot.getItem())).toList();
	}

	/** The carried item with the least past anvil work, or null. */
	private Slot carried(AbstractContainerMenu menu, Gear gear) {
		return Slots.with(bag(menu), stack -> is(stack, gear) && !stack.has(DataComponents.CUSTOM_NAME)).min(Comparator.comparingInt(Workshop::penalty)).orElse(null);
	}

	private Slot carried(Gear gear) {
		return carried(menu, gear);
	}

	/** Puts this item into the station. If one does not move, the next one like it is tried. */
	private boolean move(Gear gear) {
		for (Slot slot = carried(gear); slot != null; slot = carried(gear)) {
			ItemStack before = slot.getItem().copy();
			clicks.move(slot);
			if (!ItemStack.matches(before, slot.getItem())) {
				sent.put(slot.getContainerSlot(), before);
				return true;
			}
			stuck.put(slot.getContainerSlot(), before);
		}
		return false;
	}

	/** Whether the server put something back into the bag. Then everything starts over without it. */
	private boolean refused(Station here) {
		Map<Integer, ItemStack> back = new HashMap<>();
		for (Slot slot : Slots.carried(menu)) if (sent.containsKey(slot.getContainerSlot()) && ItemStack.matches(sent.get(slot.getContainerSlot()), slot.getItem())) back.put(slot.getContainerSlot(), slot.getItem().copy());
		sent.clear();
		if (back.isEmpty()) return false;
		stuck.putAll(back);
		if (here == Station.ANVIL && combines.isEmpty() && finishing != null) finished--;
		combines.clear();
		smithing = false;
		for (int slot = 0; slot < (here == Station.SMITHING_TABLE ? 3 : 2); slot++) if (menu.getSlot(slot).hasItem()) clicks.move(menu.getSlot(slot));
		clicks.sync();
		return true;
	}

	private static String cannotMove(Gear gear) {
		return cannotMove(KitAutopilot.name(gear.isBook() ? Keys.book(gear.enchants()) : gear.item()));
	}

	private static String cannotMove(ItemStack stack) {
		return cannotMove(KitAutopilot.name(Offer.key(stack)));
	}

	private static String cannotMove(String name) {
		return name + " can't be moved, and there is no other one";
	}

	private void takeBack(AnvilMenu anvil) {
		sent.clear();
		for (int slot = 0; slot < 2; slot++) if (anvil.getSlot(slot).hasItem()) clicks.move(anvil.getSlot(slot));
	}

	private static int penalty(Slot slot) {
		return slot.getItem().getOrDefault(DataComponents.REPAIR_COST, 0);
	}

	private static boolean is(ItemStack stack, Gear gear) {
		return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(gear.item()) && Things.enchants(stack).equals(gear.enchants());
	}
}
