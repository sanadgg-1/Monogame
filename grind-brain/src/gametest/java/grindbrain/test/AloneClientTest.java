package grindbrain.test;

import net.fabricmc.loader.api.FabricLoader;

/** Without the other mods it still opens and says what is missing. Run it with -Palone. */
@SuppressWarnings("UnstableApiUsage")
public final class AloneClientTest extends BrainTest {
	@Override
	protected void run() {
		if (FabricLoader.getInstance().isModLoaded("grindworker")) {
			System.out.println("RESULT state this test is for the mod alone");
			return;
		}
		joined(() -> {
			openScreen("key.grindbrain.open");
			context.takeScreenshot("alone");
			check("jobs need Grind Worker", () -> answer("dig 10 blocks").contains("Grind Worker"));
			check("kits need Kit Tracker", () -> answer("what do I need for 5 kits").contains("Kit Tracker"));
			check("waypoints need Sanadian HUD", () -> answer("save this place as base").contains("Sanadian HUD"));
			check("places without any mod", () -> answer("where is my base").contains("Kit Tracker") && last().contains("Sanadian HUD") && !last().contains("opened"));
			check("help works", () -> answer("help").contains("plain words"));
			check("anything else needs a key", () -> answer("why is the sky blue").contains("add your own key"));
			check("stop does no harm", () -> answer("stop").contains("Grind Worker"));
		});
	}
}
