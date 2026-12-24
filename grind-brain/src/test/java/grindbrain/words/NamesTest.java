package grindbrain.words;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class NamesTest {
	private static final List<String> NAMES = List.of("Totem of Undying", "Diamond", "Diamond Sword", "Diamond Helmet", "Netherite Sword", "Netherite Helmet", "Golden Apple", "Enchanted Golden Apple", "Ender Pearl", "Potion of Strength", "Splash Potion of Strength II", "Bottle o' Enchanting", "Firework Rocket", "Protection IV book",
			"Obsidian", "Crying Obsidian", "Shulker Box", "Cobweb", "Diamond Leggings", "Glass", "Torch", "Potato", "Chest", "Ender Chest", "Sticks and Stones", "Stick", "Ender Eye", "Netherite Upgrade");

	private static void finds(String wanted, String... names) {
		assertEquals(Set.of(names), Names.find(wanted, NAMES), wanted);
	}

	@Test
	void sameNames() {
		finds("diamond", "Diamond");
		finds("diamonds", "Diamond");
		finds("golden apples", "Golden Apple");
		finds("glass", "Glass");
		finds("torches", "Torch");
		finds("potatoes", "Potato");
		finds("chests", "Chest");
		finds("diamond leggings", "Diamond Leggings");
	}

	@Test
	void whatPlayersSay() {
		finds("totems", "Totem of Undying");
		finds("gaps", "Golden Apple");
		finds("gapples", "Golden Apple");
		finds("god apples", "Enchanted Golden Apple");
		finds("pearls", "Ender Pearl");
		finds("ender pearls", "Ender Pearl");
		finds("xp bottles", "Bottle o' Enchanting");
		finds("rockets", "Firework Rocket");
		finds("obby", "Obsidian");
		finds("shulkers", "Shulker Box");
		finds("neth sword", "Netherite Sword");
		finds("dia helm", "Diamond Helmet");
		finds("webs", "Cobweb");
		finds("prot 4 book", "Protection IV book");
		finds("prot 4", "Protection IV book");
		finds("strength 2", "Splash Potion of Strength II");
		finds("strength pots", "Potion of Strength", "Splash Potion of Strength II");
	}

	@Test
	void groups() {
		finds("swords", "Diamond Sword", "Netherite Sword");
		finds("helmets", "Diamond Helmet", "Netherite Helmet");
	}

	@Test
	void mistakes() {
		finds("totms", "Totem of Undying");
		finds("dimaond", "Diamond");
		finds("nethrite helmet", "Netherite Helmet");
		finds("obsidain", "Obsidian");
		finds("elytra");
		finds("");
		finds("of the");
	}

	@Test
	void distances() {
		assertEquals(0, Names.distance("same", "same"));
		assertEquals(1, Names.distance("dimaond", "diamond"));
		assertEquals(4, Names.distance("", "four"));
	}
}
