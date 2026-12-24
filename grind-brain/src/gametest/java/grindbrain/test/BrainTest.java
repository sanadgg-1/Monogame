package grindbrain.test;

import com.mojang.blaze3d.platform.InputConstants;
import grindbrain.Brain;
import grindbrain.GrindBrain;
import java.util.List;
import testtools.ClientTest;

/** Types to the mod and looks at what it answers. */
@SuppressWarnings("UnstableApiUsage")
abstract class BrainTest extends ClientTest {
	protected Brain brain() {
		return GrindBrain.brain();
	}

	protected List<Brain.Entry> entries() {
		return context.computeOnClient(client -> List.copyOf(brain().entries()));
	}

	protected String last() {
		List<Brain.Entry> entries = entries();
		return entries.isEmpty() ? "" : entries.getLast().text();
	}

	protected Brain.Who lastWho() {
		return entries().getLast().who();
	}

	/** Types a line into the open window. */
	protected void say(String text) {
		type("Order", text);
		context.getInput().pressKey(InputConstants.KEY_RETURN);
		context.waitTicks(3);
	}

	/** Opens the window if it is closed, and types a line. @return the answer */
	protected String answer(String text) {
		if (!screenName().equals("BrainScreen")) openScreen("key.grindbrain.open");
		say(text);
		System.out.println("RESULT timing " + text + " -> " + last().replace("\n", " | "));
		return last();
	}

	/** Sends a line as a command, as from the chat. @return the answer */
	protected String command(String text, int ticks) {
		context.runOnClient(client -> client.player.connection.sendCommand("brain " + text));
		context.waitTicks(ticks);
		System.out.println("RESULT timing /brain " + text + " -> " + last().replace("\n", " | "));
		return last();
	}

	@Override
	protected String describeState() {
		return entries().stream().skip(Math.max(0, entries().size() - 4)).map(entry -> entry.who() + ": " + entry.text().replace("\n", " | ")).toList().toString();
	}
}
