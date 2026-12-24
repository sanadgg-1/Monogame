package grindbrain.words;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import grindbrain.words.Order.Task;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

class ParserTest {
	private static Order.Work work(Task... tasks) {
		return new Order.Work(List.of(tasks));
	}

	private static Stream<DynamicTest> all(Order wanted, String... lines) {
		return Arrays.stream(lines).map(line -> DynamicTest.dynamicTest("\"" + line + "\"", () -> assertEquals(wanted, Parser.parse(line))));
	}

	@TestFactory
	Stream<DynamicTest> tunnels() {
		return Stream.of(
				all(work(new Task.Tunnel(100)), "dig 100 blocks", "Dig a tunnel of 100 blocks", "mine 100", "tunnel 100 blocks forward", "please dig me a 100 block tunnel", "can you dig a hundred blocks ahead?", "strip mine for 100 blocks", "Hey Claude, dig a tunnel 100 blocks long please!", "dig 100 blocks for diamonds", "dig 100blocks",
						"mine diamonds for 100 blocks", "dig forward 100m", "go dig 100 blocks", "I want you to tunnel 100 metres", "dig a tunnel for 100 blocks", "dig a straight tunnel 100 blocks"),
				all(work(new Task.Tunnel(0)), "dig a tunnel", "go mining", "mine some diamonds", "tunnel", "dig", "strip mine", "find diamonds", "mine for diamonds"),
				all(work(new Task.Tunnel(250)), "dig two hundred and fifty blocks", "dig 250"),
				all(work(new Task.Tunnel(2000)), "dig 2k blocks", "dig 2,000 blocks", "dig two thousand blocks"),
				all(work(new Task.Tunnel(64)), "dig a stack of blocks", "dig 64 blocks"),
				all(work(new Task.Tunnel(100), new Task.Back()), "dig 100 blocks and come back", "dig a tunnel of 100 blocks then return", "dig 100 blocks, then come back", "Dig 100 blocks. Then come back here.", "dig 100 and walk back to where I was", "dig 100 blocks; go back"),
				all(work(new Task.Tunnel(100), new Task.Back(), new Task.PutAway()), "dig 100 blocks, come back and put everything away", "dig 100 blocks and come back and then put it all in the chests", "dig 100 blocks, then come back, then store my loot", "dig 100 blocks and then come back and after that empty my inventory")).flatMap(tests -> tests);
	}

	@TestFactory
	Stream<DynamicTest> otherJobs() {
		return Stream.of(
				all(work(new Task.Trees(10)), "chop 10 trees", "cut down ten trees", "fell 10 spruce trees", "chop down 10 big spruce trees", "get me 50 logs", "chop 50 oak logs", "lumberjack 10", "go chop 10 trees"),
				all(work(new Task.Trees(0)), "chop trees", "get wood", "chop some trees", "cut down all the trees", "get some wood", "lumberjack", "go and get me some logs"),
				all(work(new Task.Trees(1)), "chop a tree", "cut the tree down", "cut that tree down please", "chop down a tree"),
				all(work(new Task.Trees(13)), "get a stack of logs", "get 64 logs"),
				all(work(new Task.Farm(false)), "farm", "harvest the wheat", "harvest my crops", "farm the nether wart", "go farm", "harvest everything".replace("everything", "the fields"), "do the farm", "harvest carrots and potatoes", "pick the melons"),
				all(work(new Task.Farm(true)), "keep farming", "farm forever", "farm until I stop you", "keep harvesting the wheat", "harvest the wheat over and over"),
				all(work(new Task.Fish(0)), "fish", "go fishing", "fish for a while", "do some fishing", "fish until i say stop"),
				all(work(new Task.Fish(20)), "fish 20 times", "catch 20 fish", "catch twenty fish", "go fish 20"),
				all(work(new Task.Mend()), "mend", "mend my gear", "repair my tools", "fix my armour", "mend everything", "repair all my stuff"),
				all(work(new Task.Build()), "build", "build the schematic", "build it", "finish the build", "build the house", "print the litematic", "keep building", "build everything", "build the schematic from litematica"),
				all(work(new Task.PutAway()), "put everything away", "put my stuff away", "store my loot", "dump my inventory", "sort my inventory into the chests", "unload", "put it all in the chests", "empty my bag", "put away", "put my stuff in my chests", "stash everything"),
				all(work(new Task.Trees(5), new Task.Farm(false), new Task.PutAway()), "chop 5 trees, farm and put everything away", "chop 5 trees then harvest the crops then unload")).flatMap(tests -> tests);
	}

	@TestFactory
	Stream<DynamicTest> walks() {
		return Stream.of(
				all(work(new Task.GoTo("base")), "go to base", "go to my base", "walk to the base", "take me to base", "go back to base", "bring me to my base please", "head over to the base"),
				all(work(new Task.GoTo("black and white house")), "go to the black and white house"),
				all(work(new Task.GoTo("home")), "go home", "take me home", "go back home"),
				all(work(new Task.GoTo("totems")), "take me to my totems", "go to the chest with totems", "bring me to the nearest chest with my totems"),
				all(work(new Task.GoTo("base"), new Task.PutAway()), "go to base and put everything away", "go to base, then put my stuff away"),
				all(work(new Task.GoToSpot(100, 64, -200)), "go to 100 64 -200", "go to 100, 64, -200", "walk to x: 100 y: 64 z: -200", "100 64 -200", "go to x=100, y=64, z=-200"),
				all(work(new Task.GoToSpot(100, null, -200)), "go to 100 -200", "take me to 100, -200"),
				all(work(new Task.GoToSpot(1000, 64, 2000), new Task.Tunnel(50)), "go to 1000, 64, 2000 and dig 50 blocks", "go to 1000 64 2000, dig 50 blocks"),
				all(work(new Task.Back()), "come back", "go back", "return", "come here", "come back here")).flatMap(tests -> tests);
	}

	@TestFactory
	Stream<DynamicTest> kits() {
		return Stream.of(
				all(new Order.Missing(0, false), "what do I still need", "what am I missing", "What's missing?", "what do i need for my kits", "what is left to get", "what do I still need to farm", "what do i need"),
				all(new Order.Missing(5, true), "what do I need for five more kits?", "what do i need for another 5 kits"),
				all(new Order.Missing(5, false), "what do I still need for 5 kits", "what's missing for 5 god sets", "what do I need to make 5 netherite kits"),
				all(new Order.Missing(1, true), "what do I need for another kit", "what do i need for one more kit"),
				all(new Order.Missing(1, false), "what do I need for a kit", "what do i need for one kit"),
				all(new Order.Missing(10, false), "how much stuff do i need for 10 kits?", "how many items do I still need for ten kits", "how many more things do i need to make 10 god sets"),
				all(new Order.Missing(0, false), "how much stuff is left", "how many things are still missing"),
				all(new Order.Ready(), "how many kits do I have", "how many kits can i make", "how many kits are done", "progress", "how is my kit going"),
				all(new Order.Next(), "what's next", "what should I do next", "what next?", "next", "what do i do now", "what's the plan", "what should i grind"),
				all(new Order.TimeLeft(), "how long will it take", "how long until I'm done", "how much longer", "how long is left"),
				all(new Order.Goal(10), "set the goal to 10", "I want 10 kits", "set my goal to ten kits", "goal 10", "make my target 10 kits", "I want to have 10 god sets"),
				all(new Order.HowToGet("golden apples"), "how do I get golden apples", "how can i get some golden apples fast", "what's the fastest way to get golden apples", "best way to farm golden apples", "how to make golden apples"),
				all(new Order.Traders("glass"), "who sells glass", "which villager buys glass", "where can I sell my glass", "who buys glass")).flatMap(tests -> tests);
	}

	@TestFactory
	Stream<DynamicTest> stash() {
		return Stream.of(
				all(new Order.Where("totems"), "where are my totems", "where are my totems?", "find my totems", "where did I put my totems", "Where's my totems", "which chest has totems", "where are all my totems", "where can i find totems", "hey claude where are my totems at the moment"),
				all(new Order.Where("totems and pearls"), "where are my totems and pearls"),
				all(new Order.Where("base"), "where is base please", "where is base", "where's my base", "how far is the base"),
				all(new Order.HowMany("totems"), "how many totems do I have", "how many totems", "do I have any totems", "count my totems", "how many totems are there in my chests", "do i still have some totems left", "have I got any totems"),
				all(new Order.HowMany("diamonds"), "how many diamonds have i got", "how many diamonds do i have left"),
				all(new Order.Show("totems"), "show me my totems", "highlight totems", "show me where my totems are", "light up the chests with totems", "show me the chest with the totems")).flatMap(tests -> tests);
	}

	@TestFactory
	Stream<DynamicTest> rest() {
		return Stream.of(
				all(new Order.Places(), "list my waypoints", "waypoints", "show my places", "what waypoints do i have"),
				all(new Order.SavePlace("base"), "save this place as base", "remember this as my base", "call this place base", "this is my base", "add a waypoint called base", "mark this spot as base", "remember this spot as the base", "set waypoint base"),
				all(new Order.SavePlace(""), "save this place", "remember where i am", "add a waypoint"),
				all(new Order.Stop(), "stop", "STOP!", "stop it", "cancel", "wait", "stop digging", "never mind", "ok stop now", "stop what you're doing"),
				all(new Order.Status(), "what are you doing", "status", "how is it going", "are you done yet?", "how far are you"),
				all(new Order.Help(), "help", "what can you do?", "", "  ", "?", "how does this work")).flatMap(tests -> tests);
	}

	@TestFactory
	Stream<DynamicTest> leavesTheRestToClaude() {
		return Stream.of("why is my nether portal broken", "design me a good stash room", "dig 100 blocks and tell me a joke", "is it worth getting a mace", "what enchants go on a mace", "where should I build my base", "kill that guy", "go away", "what is the best armour", "take it to them",
				"where is it", "make me a sandwich", "how do I win a fight against two players").map(line -> DynamicTest.dynamicTest(line, () -> assertEquals(line, assertInstanceOf(Order.Unknown.class, Parser.parse(line)).text())));
	}

	@Test
	void numbers() {
		assertEquals("250 logs", Numbers.digits("two hundred and fifty logs"));
		assertEquals("64 logs", Numbers.digits("a stack of logs"));
		assertEquals("192 logs", Numbers.digits("three stacks of logs"));
		assertEquals("32 logs", Numbers.digits("half a stack of logs"));
		assertEquals("22 trees", Numbers.digits("twenty two trees"));
		assertEquals("22 trees", Numbers.digits("twenty-two trees"));
		assertEquals("1500 blocks", Numbers.digits("1.5k blocks"));
		assertEquals("1200 blocks", Numbers.digits("one thousand two hundred blocks"));
		assertEquals("a chest and 1 more", Numbers.digits("a chest and one more"));
		assertEquals("10 64 20", Numbers.digits("10 64 20"));
		assertEquals("100000 blocks", Numbers.digits("999999999999 blocks"));
		assertEquals("24 eggs", Numbers.digits("two dozen eggs"));
	}

	@Test
	void survivesOddInput() {
		for (String line : List.of("a".repeat(5000), "go to ".repeat(400), "how many ".repeat(300), "dig the a the a the a the a the a the a the a the a the a the a the a the a the a", "farm the all the all the all the all the all the all the all the all x", ",,,,", "and and and", "then", ";;;", "-", "go to -", "99999999999999999999 blocks", "ß\u0130\u0131\uD83D\uDE00")) {
			long before = System.nanoTime();
			Parser.parse(line);
			assertEquals(true, System.nanoTime() - before < 1_000_000_000L, "took too long: " + line.substring(0, Math.min(40, line.length())));
		}
	}
}
