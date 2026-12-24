package gsetrunner;

import gsetrunner.Goods.Want;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.world.inventory.Slot;

/** Brings things from the chests that Kit Tracker remembers. */
final class Fetch extends ChestRound {
	private final Goods goods;
	private final List<Want> wants;
	/** Bag slots to leave empty. */
	private final int spare;

	Fetch(Goods goods, List<Want> wants, int spare) {
		super(chests(goods, wants));
		this.goods = goods;
		this.wants = wants;
		this.spare = spare;
	}

	private static Set<BlockPos> chests(Goods goods, List<Want> wants) {
		Set<BlockPos> chests = new LinkedHashSet<>();
		for (Want want : wants) if (goods.carried(want.item()) < want.count()) chests.addAll(goods.chestsWith(want.item()));
		return chests;
	}

	@Override
	public String name() {
		return "Fetch";
	}

	@Override
	public String progress() {
		return "fetches " + wants.stream().map(want -> want.count() + " " + want.name()).limit(3).collect(Collectors.joining(", ")) + (wants.size() > 3 ? " and more" : "");
	}

	@Override
	boolean isEnough() {
		return hands.freeSlots() <= spare || wants.stream().allMatch(want -> goods.carried(want.item()) >= want.count());
	}

	@Override
	boolean act() {
		List<Slot> inside = new ArrayList<>(chests.contents());
		for (Want want : wants) {
			int missing = want.count() - goods.carried(want.item());
			for (Slot slot : inside) {
				if (missing <= 0) break;
				if (!slot.hasItem() || !want.item().test(slot.getItem())) continue;
				if (hands.freeSlots() <= spare) return true;
				if (!clicks.ready()) return false;
				missing -= slot.getItem().getCount();
				clicks.move(slot);
			}
		}
		return true;
	}

	@Override
	void finish() {
		List<Want> missing = wants.stream().filter(want -> goods.carried(want.item()) < want.count()).toList();
		if (missing.isEmpty()) done("everything is in the bag");
		else if (hands.freeSlots() <= spare) done("the bag is full");
		else fail(problem.isEmpty() ? "there is less " + missing.getFirst().name() + " than expected" : problem);
	}
}
