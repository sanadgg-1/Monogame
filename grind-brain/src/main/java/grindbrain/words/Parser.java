package grindbrain.words;

import grindbrain.words.Order.Task;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Turns plain words into orders, without any network. Everything it does not know becomes {@link Order.Unknown}. */
public final class Parser {
	/** Roughly what an ordinary tree gives. */
	private static final int LOGS_PER_TREE = 5;

	private static final Pattern STRONG_BREAK = Pattern.compile("\\s*;\\s*|\\s*[.!]\\s+|\\s*,?\\s*\\b(?:and then|and after that|after that|afterwards|and afterwards|then|(?:and )?(?:when|once) (?:you are|that is|it is) (?:done|finished))\\b\\s*,?\\s*");
	private static final Pattern WEAK_BREAK = Pattern.compile("\\s*,\\s*(?:and\\s+)?|\\s+and\\s+|\\s+&\\s+");
	private static final Pattern BEFORE = Pattern.compile("^(?:(?:hey|hi|hello|yo|ok|okay|so|now|well|please|pls|plz|bro|man|mate|dude|just|quickly|first|also|finally|brain|claude|can you|could you|would you|will you|can we|lets|i want you to|i want to|i would like you to|i would like to|i need you to|i need to|i wanna|you should|you have to|help me|tell me|do you know|start|begin|go and|go ahead and|try to|to)\\b[\\s,]*)+");
	private static final Pattern AFTER = Pattern.compile("(?:[\\s,]*\\b(?:please|pls|plz|thanks|thank you|for me|real quick|quickly|now|right now|asap|bro|man|mate|dude|claude|again|from here|around here|here|nearby|around|will you|would you|at the moment)\\b)+$");

	// What the forms look like is explained at Phrase.
	private static final String MY = "[my|the|our|a|an|some|any|all|all of|those|these|more|enough]+";
	private static final String KITS = "(kit|kits|set|sets|god set|god sets|god kits)";
	private static final String ORES = "(diamonds|diamond|ores|ore|ancient debris|debris|netherite|iron|gold|redstone|lapis|coal|copper|emeralds)";
	private static final String FOREVER = "(all day|all night|forever|nonstop|non stop|over and over|until i stop you|until i say stop|until i say so|until i tell you to stop|until i come back|again and again|on repeat)";

	// Jobs
	private static final Phrase BACK = new Phrase("(come|go|walk|run|get|head|bring me|take me) [all the way] back [here|to me|to here|to the start|to the beginning|to where (i|we|you) (was|were|am|are|started|began|came from)]",
			"return [here|to me|to the start]", "come here");
	private static final Phrase GO = new Phrase("(go|walk|run|head|travel|move|get|path|bring me|take me|lead me|guide me|autowalk) [back|over|on|up|down|out|all the way]+ (to|towards|into) *", "(goto|visit) *",
			"(go|walk|run|head|take me|bring me) [back] (home|spawn)");
	private static final Phrase CHEST_WITH = new Phrase("[the|a|my] [nearest|closest|next] (chest|chests|box|shulker|barrel) (with|of|for) [the|my|all|some]+ *");
	private static final Phrase TUNNEL = new Phrase(
			"(dig|tunnel|bore|mine|strip mine|stripmine|branch mine|excavate) [out] [me] [a|the|another|one] [long|straight|mining]+ [#] [block|blocks] [long] [tunnel|shaft|hole|way|strip mine|mine] [forward|forwards|ahead|straight|on]+ [of|for|by|that is|with a length of]+ [about|around]"
					+ " [#] [block|blocks|m|meter|meters|metre|metres] [long|far|deep|forward|forwards|ahead|straight|tunnel]+ [(for|to find|to get|looking for|and look for) [some|any|more]+ " + ORES + "]",
			"(dig|mine|tunnel|strip mine|stripmine|find|look|get|go mining|go strip mining) [me] [for|some|more|up]+ " + ORES + " [for|over|in] [#] [block|blocks]", "go mining", "go strip mining", "do some mining", "strip mining");
	private static final Phrase TREES = new Phrase(
			"(chop|cut|fell|punch|take|knock|harvest|get|collect|farm|gather|bring|mine) [me] [down] [me] [some|a|an|the|all|of the|this|that|these|those|more|another|load of|bunch of|few|couple of]+ [#] [more] [big|giant|huge|tall|small|large|oak|birch|spruce|jungle|acacia|dark oak|cherry|mangrove|pale oak]+ (tree|trees) [down]",
			"[be a] lumberjack [#] [trees]");
	private static final Phrase LOGS = new Phrase("(chop|cut|punch|take|get|collect|farm|gather|bring|mine) [me] [some|the|more|load of|a|bunch of|few]+ [#] [more] [oak|birch|spruce|jungle|acacia|dark oak|cherry|mangrove|pale oak]+ (wood|log|logs|timber)");
	private static final String CROPS = "(wheat|crop|crops|carrots|potatoes|beetroot|beetroots|nether wart|nether warts|warts|sugar cane|sugarcane|cane|melons|pumpkins|field|fields|farm|farms|harvest)";
	private static final Phrase FARM = new Phrase("(farm|harvest|reap) [" + MY.replace("[", "").replace("]+", "") + "]+ [" + CROPS + " [and]]+", "(collect|pick|gather|run|do|get|work) [up|on] " + MY + " " + CROPS + " [farm|field|fields]", "do some farming", "farming");
	private static final Phrase FARM_ON = new Phrase("keep [on] (farming|harvesting) " + MY + " [" + CROPS + "]+", "(farm|harvest) " + MY + " [" + CROPS + "]+ " + FOREVER);
	private static final Phrase FISH = new Phrase("[go|do some] (fish|fishing) [for|up] [a|some|me|few]+ [#] [fish|times|bites|catches|while|treasure]", "[go|do some] (fish|fishing) " + FOREVER, "(catch|get) [me] [some|a|few]+ [#] (fish|fishes)");
	private static final Phrase MEND = new Phrase("(mend|repair|fix) [up]", "(mend|repair|fix) [up] [it|everything|all|my|the|of]+ [gear|tools|tool|armor|armour|stuff|items|kit|set|pickaxe|sword|elytra|things]+");
	private static final Phrase BUILD = new Phrase("(build|construct|print)", "(build|construct|print|finish|continue|do|keep on|place) [building] [it|this|that|my|the|all|of|whole|entire|rest]+ (schematic|schem|litematic|litematica|build|building|house|base|blueprint|structure|hologram|placement|thing) [(in|from|with|using) litematica]",
			"(build|construct|print) [it|this|that|everything|all of it|the rest]", "(continue|keep|finish) building [it|this]");
	private static final String CHESTS = "[(in|into|to) [the|my|a|their|its|right|nearest|closest|storage]+ (chest|chests|box|boxes|storage|place|places|barrel|barrels|stash)]";
	private static final String THINGS = "(it|it all|them all|everything|stuff|things|loot|items|inventory|inv|bag|pockets|all|haul|drops|ores|blocks|junk|cobble|cobblestone|logs|crops|rest)";
	private static final Phrase PUT_AWAY = new Phrase("(put|store|stash|stow|dump|unload|deposit|empty|sort|tidy|clear|clean) [away|out|up|off] [all|of|my|the|this|that|these|those]+ " + THINGS + " [i have|i carry|else]+ [away|out|off|up|back] " + CHESTS, "put away", "unload", "(sort|tidy) up", "empty out");

	// Questions
	private static final Phrase STOP = new Phrase("(stop|halt|cancel|abort|quit|enough|wait|freeze|never mind|nevermind|forget it|stand still|do not move) [it|that|this|everything|all|working|the|your|job|jobs|work|what you are doing|digging|mining|walking|farming|fishing|building|chopping|moving|doing that|tunnel]+");
	private static final Phrase STATUS = new Phrase("status", "what (are|is) (you|it|the worker) (doing|up to|working on) [right|now]+", "what is happening", "how is (it|the job|the tunnel|the build|the farm|the work) [going|doing|coming along]", "how far (are you|is it|is the job|is the tunnel|is the build) [now|yet]",
			"are you (done|finished|busy|working|ready|there) [yet]", "what happened");
	private static final Phrase HELP = new Phrase("help [me]", "commands", "examples", "options", "what can (you|i) (do|say|ask|type|write) [here|for me]", "what do you (do|know|understand)", "how (do|does) (you|this|it) work", "how do i use (you|this|it)", "(who|what) are you");
	private static final Phrase GOAL = new Phrase("(set|change|raise|lower|put|update) [the|my|it|kit]+ [goal|target|number of kits|amount of kits|kits] (to|at) # [more|full|god]+ [" + KITS + "]", "(set|make) [the|my|a]+ (goal|target) [of|to] # [" + KITS + "]", "[my|the] (goal|target) [is|of|to] # [" + KITS + "]",
			"[i] (want|would like|aim for|go for|plan|plan for) [to have|to make|a total of] # [full|whole|god|neth|netherite|diamond]+ " + KITS + " [in total]");
	private static final String FOR_KITS = "[(for|to (make|finish|get|have|complete|pack|do)) [the|my|all|a|an|another|one more]+ [#] [more|full|whole|god|neth|netherite|diamond]+ [" + KITS + "]]";
	private static final Phrase MISSING = new Phrase("what [things|items|stuff|resources|materials|all|else]+ (do|am|is|are|will|have) [i|we] [still|even|got|have|to]+ (need|needed|missing|lack|left|get|farm|grind|collect|gather) [still|to get|to farm|to grind|left|now|yet|more]+ " + FOR_KITS,
			"what is [still] (missing|needed|left|left to do|left to get) " + FOR_KITS, "how much (more|is left|is missing) " + FOR_KITS, "how (much|many) [more]+ (stuff|things|items|materials|resources) [more|still]+ (do|will|would|is|are) [i|we] [still|even]+ (need|needed|missing|left|have to get|have to farm) " + FOR_KITS, "(missing|needed|shopping list|missing items)", "what (do|does|will) [i|we|it] (need|take) " + FOR_KITS, "(list|show me|show) (what is missing|what i need|what i still need) " + FOR_KITS);
	private static final Pattern ONE_KIT = Pattern.compile(".*\\b(?:another|one more|a|an)(?: (?:full|whole|god|neth|netherite|diamond))* (?:kit|set)");
	private static final Pattern MORE_KITS = Pattern.compile(".*\\b(?:another|\\d+ more)\\b.*");
	private static final Phrase READY = new Phrase("how many [more|full|whole|complete|god|finished|packed]+ (kits|sets|god sets) [do|can|have|are|did] [i|we|there] [have|make|got|pack|done|ready|finished|packed|build|now|already|right|with what i have]+", "how (is|are) [my|the]+ (kit|kits|goal|progress|grind) [going|coming along|doing|looking]",
			"[kit|my]+ progress", "how far (am i|are we) [with] [the|my]+ [kit|kits|goal|grind]");
	private static final Phrase NEXT = new Phrase("(next|next step|plan)", "what is [the|my]+ (next|next step|next thing|plan|next thing to do)", "what (should|shall|can|do|must) (i|we) (do|grind|farm|get|work on|start with) [next|now|first]", "what (next|now|to do|to do next|to do now)", "what comes next");
	private static final Phrase TIME = new Phrase("how (long|much time|much longer) [will|does|is|until|till|to|am|are|do]+ [it|this|that|i|we]+ [take|left|still|need|finish|finished|done|be]+ [until|till|to|for|finish|make]+ [the|my|all|i am|we are|it is]+ [kit|kits|goal|grind|plan|rest|done|finished|ready]+");
	private static final Phrase HOW_TO = new Phrase("how (do|can|should|would|to) [i|we|you] (get|make|craft|farm|obtain|find|brew|grind|buy|acquire) [some|a|an|the|more|loads of|lots of|enough]+ * [fast|quickly|the fastest|asap|quick|easily]",
			"[what is|which is|show me] [the|a]+ (best|fastest|quickest|easiest|most efficient|good|fast|quick) way [to|of|for] (get|getting|make|making|craft|farm|farming|obtain|find|brew|grind|buy) [some|a|an|the|more|loads of|lots of|enough]+ *", "how to (get|make|craft|farm|obtain|find|brew|grind|buy) [some|a|an|the|more]+ *");
	private static final Phrase TRADERS = new Phrase("(who|which villager|which villagers|what villager|which trader) [can|do|does|will|would] [i|we] (sells|sell|has|trades|trade|gives|offers|buys|buy|takes) [me|a|an|some|my|the|from]+ *", "where (can|do|could|should) i (buy|sell|trade) [a|an|some|my|the]+ *");
	private static final Phrase WHERE = new Phrase("(where|whereabouts) (is|are) " + MY + " *", "where (did|do|have) (i|we) (put|keep|store|stash|have|leave|left) " + MY + " *", "where (can|do) i (find|have|see|get) " + MY + " *", "(find|locate|look for|search for|search) [me] " + MY + " *",
			"(which|what) (chest|chests|box|boxes|barrel|shulker) (has|have|holds|is|are) " + MY + " *", "how far [away] is " + MY + " *");
	private static final Phrase HOW_MANY = new Phrase("how (many|much) [of] " + MY + " * (do|have|did|are|is) [i|we|there|you] [still|even|got|have|own|there|left|in|stored|storage|my|chests|total|my stash]+", "(count|number of) " + MY + " *", "do (i|we) [still|even]+ (have|own) " + MY + " * [left|stored|somewhere|anywhere]",
			"(have|has) (i|we) [still] got " + MY + " * [left|stored|somewhere|anywhere]", "how (many|much) " + MY + " *");
	private static final Phrase SHOW = new Phrase("(show|highlight|light up|point at|point to|mark) [me|where|all|of]+ [the] [(chest|chests|box|boxes) (with|for|of)] " + MY + " * [is|are]");
	private static final Phrase PLACES = new Phrase("[list|show|show me|what are|which are|where are] [all|of|my|the|saved]+ (places|waypoints|spots|locations)", "(what|which) (places|waypoints|spots|locations) (do i have|are there|have i saved|do you know)");
	private static final Phrase SAVE = new Phrase("(save|remember|mark|store|note|keep|set|call|name) [down] (this|here|where i am|where i stand|my|the|that) [current] [place|spot|location|position|waypoint|coords|coordinates|chest|area|room]+ (as|called|named|is) [a|the|my]+ *", "(call|name) (this|it|here) [place|spot] [the|my]+ *", "(remember|save) (this|here) [place|spot] for [the|my]+ *",
			"(this|here) is [the|my]+ *", "(add|make|create|save|new|set) [a|new|the]+ waypoint [here] [called|named|for|as|at]+ [the|my]+ *");
	private static final Phrase SAVE_PLAIN = new Phrase("(save|remember|mark) (this|here|this place|this spot|where i am|my position|my location|my coords|this location|the place)", "(add|make|create|save|new|set) [a|new|the]+ waypoint [here]");

	private static final Pattern SPOT = Pattern.compile("(?:x ?[:=]? ?)?(-?\\d{1,8})[, ]+(?:(?:y ?[:=]? ?)?(-?\\d{1,4})[, ]+)?(?:z ?[:=]? ?)?(-?\\d{1,8})");
	/** Words that point at something said before, not at a thing with a name. */
	private static final Pattern VAGUE = Pattern.compile("(?:it|this|that|them|those|these|you|me|there|stuff|things|something|anything|everything|one|ones|he|she|they)");

	private Parser() {}

	/** What a line means. */
	public static Order parse(String line) {
		String text = clean(line);
		String bare = trim(text);
		// "please" is no part of a name, but "come here" needs all of its words.
		Order order = bare.isEmpty() ? new Order.Help() : order(bare);
		if (order == null && !bare.equals(text)) order = order(text);
		return order == null ? new Order.Unknown(line.strip()) : order;
	}

	private static Order order(String text) {
		if (STOP.matches(text)) return new Order.Stop();
		if (HELP.matches(text)) return new Order.Help();
		if (STATUS.matches(text)) return new Order.Status();
		List<Task> tasks = tasks(text);
		return tasks.isEmpty() ? question(text) : new Order.Work(tasks);
	}

	/** Lower case, without quotes and question marks, and with numbers in digits. */
	static String clean(String line) {
		String text = line.toLowerCase(Locale.ROOT).replaceAll("[\u2018\u2019`]", "'").strip();
		text = text.replaceAll("[\"\u201c\u201d?]+", " ").replaceAll("[.!,;:\\s]+$", "");
		text = text.replaceAll("\\b(what|where|how|who|that|it|here)'?s\\b(?! own)", "$1 is").replace("i'm", "i am").replaceAll("\\bim\\b", "i am").replace("you're", "you are").replace("don't", "do not").replaceAll("\\bdont\\b", "do not").replace("i'd", "i would").replace("i've", "i have").replace("let's", "lets")
				.replaceAll("\\bu\\b", "you").replaceAll("\\br\\b", "are").replaceAll("\\bn\\b", "and").replaceAll("\\bcos\\b", "because").replaceAll("\\bgimme\\b", "get me");
		// 1,000 is one number, 10, 20 are two.
		text = text.replaceAll("(?<![\\d,-])(\\d{1,3}),(\\d{3})(?![\\d,]|[\\s]+-?\\d)", "$1$2");
		return Numbers.digits(text.replaceAll("\\b(\\d+)(?=(?:m|blocks?)\\b)", "$1 ").replaceAll("\\s+", " ").strip());
	}

	private static String trim(String text) {
		String before;
		do {
			before = text;
			text = BEFORE.matcher(text).replaceFirst("").strip();
			text = AFTER.matcher(text).replaceFirst("").replaceAll("[,.!\\s]+$", "").strip();
		} while (!text.equals(before));
		return text;
	}

	// Jobs

	/** All jobs in the order they are named, or nothing if any part is something else. */
	private static List<Task> tasks(String text) {
		List<Task> tasks = new ArrayList<>();
		for (String part : STRONG_BREAK.split(text)) {
			if (trim(part).isEmpty()) continue;
			List<Task> found = tasksIn(part);
			if (found.isEmpty()) return List.of();
			tasks.addAll(found);
		}
		return tasks;
	}

	private static List<Task> tasksIn(String part) {
		Task whole = task(part);
		if (whole instanceof Task.GoToSpot) return List.of(whole);
		String[] pieces = WEAK_BREAK.split(part);
		List<Task> tasks = new ArrayList<>();
		for (int from = 0; from < pieces.length; from++) {
			Task task = null;
			// Coordinates may have commas of their own.
			for (int count = Math.min(3, pieces.length - from); count > 1 && task == null; count--) {
				if (task(String.join(" ", List.of(pieces).subList(from, from + count))) instanceof Task.GoToSpot spot) {
					task = spot;
					from += count - 1;
				}
			}
			if (task == null) task = task(pieces[from]);
			// "go to black and white house" is one place.
			if (task == null) return whole == null ? List.of() : List.of(whole);
			tasks.add(task);
		}
		return tasks;
	}

	/** One job, or null. */
	private static Task task(String part) {
		String text = part.strip();
		String bare = trim(text);
		Task task = exactTask(bare);
		if (task == null && !bare.equals(text)) task = exactTask(text);
		// "go chop trees" has a needless go.
		return task == null && bare.startsWith("go ") ? exactTask(trim(bare.substring(3))) : task;
	}

	/** Where to go, by coordinates or by name. */
	public static Task place(String place) {
		String text = trim(clean(place));
		Task spot = spot(text);
		return spot != null ? spot : new Task.GoTo(withoutArticle(text));
	}

	private static Task exactTask(String text) {
		if (text.isEmpty()) return null;
		if (BACK.matches(text)) return new Task.Back();
		Task spot = spot(text);
		if (spot != null) return spot;
		String place = GO.find(text);
		if (place != null) {
			spot = spot(place);
			if (spot != null) return spot;
			if (place.isEmpty()) return new Task.GoTo(text.endsWith("home") ? "home" : "spawn");
			String item = CHEST_WITH.find(place);
			String name = item == null ? withoutArticle(place) : item;
			return name.isEmpty() || VAGUE.matcher(name).matches() ? null : new Task.GoTo(name);
		}
		if (PUT_AWAY.matches(text)) return new Task.PutAway();
		if (MEND.matches(text)) return new Task.Mend();
		String logs = LOGS.find(text);
		if (logs != null) return new Task.Trees(Math.ceilDiv(count(logs), LOGS_PER_TREE));
		String trees = TREES.find(text);
		if (trees != null) return new Task.Trees(trees.isEmpty() && (text.endsWith(" a tree") || text.endsWith(" the tree") || text.endsWith(" tree down")) ? 1 : count(trees));
		String blocks = TUNNEL.find(text);
		if (blocks != null) return new Task.Tunnel(count(blocks));
		if (FARM_ON.matches(text)) return new Task.Farm(true);
		if (FARM.matches(text)) return new Task.Farm(false);
		String fish = FISH.find(text);
		if (fish != null) return new Task.Fish(count(fish));
		return BUILD.matches(text) ? new Task.Build() : null;
	}

	private static Task spot(String text) {
		Matcher matcher = SPOT.matcher(text);
		if (!matcher.matches()) return null;
		return new Task.GoToSpot(Integer.parseInt(matcher.group(1)), matcher.group(2) == null ? null : Integer.valueOf(matcher.group(2)), Integer.parseInt(matcher.group(3)));
	}

	private static int count(String digits) {
		return digits.isEmpty() ? 0 : (int) Math.min(Numbers.MOST, Double.parseDouble(digits));
	}

	private static String withoutArticle(String name) {
		return name.replaceFirst("^(?:where )?(?:(?:my|the|our|a|an|all|some) )+", "").replaceFirst(" (?:is|are)$", "");
	}

	// Questions

	private static Order question(String text) {
		if (PLACES.matches(text)) return new Order.Places();
		String goal = GOAL.find(text);
		if (goal != null) return new Order.Goal(count(goal));
		if (NEXT.matches(text)) return new Order.Next();
		String missing = MISSING.find(text);
		if (missing != null) return new Order.Missing(!missing.isEmpty() ? count(missing) : ONE_KIT.matcher(text).matches() ? 1 : 0, MORE_KITS.matcher(text).matches());
		if (READY.matches(text)) return new Order.Ready();
		if (TIME.matches(text)) return new Order.TimeLeft();
		if (SAVE_PLAIN.matches(text)) return new Order.SavePlace("");
		Order order = named(SAVE, text, Order.SavePlace::new);
		if (order == null) order = named(TRADERS, text, Order.Traders::new);
		if (order == null) order = named(HOW_TO, text, Order.HowToGet::new);
		if (order == null) order = named(HOW_MANY, text, Order.HowMany::new);
		if (order == null) order = named(WHERE, text, Order.Where::new);
		if (order == null) order = named(SHOW, text, Order.Show::new);
		return order;
	}

	private static Order named(Phrase phrase, String text, Function<String, Order> order) {
		String name = phrase.find(text);
		return name == null || name.isBlank() || VAGUE.matcher(name).matches() ? null : order.apply(name.strip());
	}
}
