# All mods in one zip

[**Download `smp-mods-26.3.zip`**](smp-mods-26.3.zip): eight client-side Fabric mods for Minecraft 26.3. All but Kit Autopilot and Gset Runner also work alone.

| Mod | What it does | Opens with |
| --- | --- | --- |
| [Stick Trader](../stick-trader) | Turns logs into sticks and sells them to every fletcher you walk past | `H` on or off, `I` walk-past |
| [Kit Tracker](../kit-tracker) | Counts what your kits still need, and where everything is | `J` |
| [Kit Autopilot](../kit-autopilot) | Buys, crafts, smelts, brews, enchants and packs for the plan. Needs Kit Tracker | Kit Tracker, `K` roll a librarian, `B` pack |
| [Auto Replant](../auto-replant) | Puts saplings back where a tree stood, spruce only as a full 2x2 | `N` on or off, `]` bone meal |
| [Sanadian HUD](../sanadian-hud) | The look of the whole screen, sorting, zoom, waypoints | `U` settings |
| [Grind Worker](../grind-worker) | Builds schematics, tunnels, fells trees, farms, mends, fishes | `X` jobs, `[` put away |
| [Grind Brain](../grind-brain) | Type what you want in plain words | `;` |
| [Gset Runner](../gset-runner) | Makes your god sets from trees to finished gear with one key. Needs Stick Trader, Kit Tracker, Kit Autopilot and Grind Worker | `'` start or stop, **Run** tab in Kit Tracker |

## Install on Lunar Client

1. Unpack the zip.
2. In Lunar Client, pick version 26.3 and the **Fabric** add-on.
3. Click the gear at the bottom right and open the **Mods** tab.
4. Drag the eight jars in and press **Launch Game**. Lunar brings Fabric API itself.

## Install on plain Fabric

1. Install Fabric Loader for 26.3.
2. Unpack the zip into your `mods` folder, and add Fabric API for 26.3.

For the Build job you also need [Litematica](https://modrinth.com/mod/litematica) and MaLiLib for 26.3.

## Baritone does the walking

Gset Runner needs [`baritone-api-fabric-1.20.0.jar`](https://github.com/cabaletta/baritone/releases/download/v1.20.0/baritone-api-fabric-1.20.0.jar) in the same `mods` folder, and Grind Worker walks better with it. It is not in the zip.

- It needs **Fabric Loader 0.19.5** or newer. The game does not start with an older one, which Lunar Client may still have.
- Take exactly this file. The one called `standalone` does not work with other mods.
- To do without it, open the **Run** tab in Kit Tracker and click **Finds the way**.

## Before you join a server

Stick Trader, Kit Autopilot, Auto Replant, Grind Worker, Gset Runner and the jobs of Grind Brain click or walk for you. Many servers ban that, so read the rules and leave those jars out where they do. On DonutSMP all of these start switched off, and so do sorting, hotbar refill and best tool in Sanadian HUD. None of the mods hides from an anticheat, and none fights for you.
