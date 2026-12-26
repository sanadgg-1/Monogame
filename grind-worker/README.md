# Grind Worker

A client-side Fabric mod for Minecraft 26.3 that does the boring jobs for you: building a schematic, tunnelling, felling trees, farming, putting things away, mending, fishing and walking somewhere. It moves, looks and clicks the way you would, with nothing you could not reach or see yourself.

**This is automation.** Many servers ban mods that play for you, and DonutSMP is one of them. Jobs start switched off there. The mod can't know the rules of other servers, so read them first. It has no way to hide, and it never fights.

## Install

1. Install Fabric Loader for 26.3.
2. Put [`grind-worker-26.3.jar`](download/grind-worker-26.3.jar) and Fabric API for 26.3 in your `mods` folder.

**Lunar Client:** pick 26.3 with the **Fabric** add-on, click the gear at the bottom right, open **Mods**, drag the jar in and launch. Lunar brings Fabric API itself.

[GSET Macro](../gset-macro) uses this mod to work through a whole god set plan. The server does not need the mod. For **Build** you also need [Litematica](https://modrinth.com/mod/litematica) and MaLiLib.

## Use

| Key | What it does |
| --- | --- |
| `X` | The menu. While a job runs, it stops it |
| `[` | Puts what you carry into the chests in reach that already hold the same |
| Any movement key | Stops the job |

Pick a job on the left and press **Start**. **Do this later in a list** puts several jobs behind each other, such as Go to, Tunnel, Put away. You can change the keys in Controls.

While you look into a chest or your inventory, the job waits. The chat does not disturb it.

## Jobs

**Build**

- Places the schematic that is selected in Litematica, from the bottom up, in the layers that Litematica shows. Stairs, slabs, doors, beds, chests, pistons, observers, repeaters, signs, candles, farmland and flower pots come out exactly like in the plan.
- Start it next to your chests. It brings the materials from the ones within 6 blocks, and goes back when it runs out.
- Give it some dirt or cobblestone. It climbs on those to reach high places, puts one beside a block that floats, and takes them away again.
- At the end it tells you what is missing, what is in the way, and what it can't reach.
- It never uses a printer or Easy Place. Every block is a real click on a side that it sees. That also means that a few blocks can't be placed from where a player can stand, and then it says which.

**Tunnel**

- Digs one wide and two high where you look, and takes the ores it uncovers. It only takes what is visible, there is no x-ray.
- Places torches if you carry some.
- Stops at lava, water and holes, when your bag is full, and before the pickaxe breaks.

**Lumberjack**

- Fells whole trees around you, also big spruces and jungle trees. **Tree mining** has two modes:
  - **Vanilla, every log** cuts them all. It climbs on the logs it just cut and digs itself down again. If the server fells trees after all, it notices that and goes on with one log for each tree.
  - **Plugin, 1 log** is for servers that fell the whole tree by themselves. It cuts the lowest log, waits for the rest to drop and collects everything. If the server leaves a tree standing, it cuts that one log by log, and after two of them it says that there is no such plugin. Some plugins stop after a number of logs. What then hangs too high to reach needs a stack of dirt in your bag to climb on, or a pickaxe and a stack of cobblestone.
- Finds a rectangle of podzol with something else around it, such as sand or air, and gives every block of it a spruce sapling, also where a tree was missing before.
- Knows a patch of 2x2 spruces without gaps. It works tree by tree and plants every 2x2 where it was. If the server takes down more than the tree you cut, or the whole patch, it collects all of that and plants all of it again.
- A full bag halfway up a tree is fine. The next job finishes what still hangs there.
- Too few saplings for a full 2x2? It keeps the spot in mind, picks up what the leaves drop and plants it later.
- Cuts low leaves away when a fallen log lies behind them.
- Picks everything up and plants the same saplings again. Spruce is only planted as a full 2x2, never as a single sapling. Works together with Auto Replant.
- Leaves houses alone, because only trees with real leaves count.

**Farm**

- Harvests ripe wheat, carrots, potatoes, beetroot, nether wart, sugar cane, melons and pumpkins, plants again and picks everything up.
- **Wait and harvest again** keeps going until you stop it.

**Put away**

- Opens your chests and puts into each what it already holds. Your hotbar and the items you locked in Kit Tracker or Sanadian HUD stay.

**Mend**

- Throws bottles o' enchanting at your feet until everything with Mending is whole. Worn gear from your bag goes through your off hand piece by piece.

**Fish**

- Look at the water first. It casts, reels in when something bites, and stops after the number of bites you set or before the rod breaks.

**Go to**

- Walks to coordinates or to a waypoint from Sanadian HUD, opens doors on the way, and never takes a way through lava, fire, deep water or a long fall.
- With [Baritone](https://github.com/cabaletta/baritone/releases/download/v1.20.0/baritone-api-fabric-1.20.0.jar) installed (the `api` version, which needs Fabric Loader 0.19.5), all jobs leave the walking to it, except on top of a build. It breaks and places nothing meanwhile. **Finds the way** on this page switches it off.

## When it stops

The **Safety** page has a switch for each:

- something hurts you, or your health drops below the number you set
- another player comes close. You can name friends who may
- your tool is about to break

It also eats when you are hungry. It leaves golden apples and golden carrots alone, and anything that hurts.

## Good to know

- With a list of jobs, the next one starts when the last one is done. If one stops for your safety, the whole list stops.
- A slow server makes it slower, not wrong: it checks every block with the server and tries again.
- It needs you at the computer. It is no bot that plays while you sleep, and an AFK kick will still kick you.

Everything is saved in `config/grindworker.json`.

[Grind Brain](../grind-brain) starts the same jobs when you type them in plain words.

## Build

Needs Java 25. The jar lands in `build/libs`.

```
./gradlew build
```
