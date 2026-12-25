package gsetrunner;

/** Places the player shows the run once. */
public enum Spot {
	TREES("Trees", "Stand among your trees. Without it only the wood you have is sold", "your trees"),
	WOOD("Wood chest", "Look at the chest for logs", "your wood chest"),
	VILLAGERS("Villagers", "Stand in the middle of your trading hall. The run can't do without it", "your villagers"),
	WORKSHOP("Workshop", "Stand beside your anvil, crafting table and other workstations. Barrels there keep books and gear", "your workshop"),
	EMERALDS("Emerald stash", "Look at the chest with your emeralds. One is enough to begin, and what the glass panes bring goes in there", "your emerald stash"),
	STASH("Stash chest", "Look at the chest for books and finished gear", "your stash chest"),
	XP_FARM("XP farm", "Stand where you hit the silverfish and look at them, with the button and dispenser in reach", "your XP farm");

	final String title;
	final String help;
	/** In a sentence. */
	final String name;

	Spot(String title, String help, String name) {
		this.title = title;
		this.help = help;
		this.name = name;
	}

	/** Whether it is a block to look at and not a place to stand. */
	boolean isChest() {
		return this == WOOD || this == EMERALDS || this == STASH;
	}
}
