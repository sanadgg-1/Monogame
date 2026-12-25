# Auto Replant

A client-side Fabric mod for Minecraft 26.3. Chop a tree and it puts saplings from your inventory back where the trunk stood.

## Install

1. Install Fabric Loader for 26.3.
2. Put [`auto-replant-26.3.jar`](download/auto-replant-26.3.jar) and Fabric API for 26.3 in your `mods` folder.

**Lunar Client:** pick 26.3 with the **Fabric** add-on, click the gear at the bottom right, open **Mods**, drag the jar in and launch. Lunar brings Fabric API itself.

The server does not need the mod.

## Use

- Chop trees as usual with saplings anywhere in your inventory. What you hold stays in your hand.
- Spruce is only planted as a full 2x2: four ground-level logs that stood in a square get four saplings, once all four are gone and you carry enough. Single spruce trunks and half-chopped ones get nothing. A patch of big spruces without gaps works too, however wide it is: every 2x2 goes back exactly where the tree was.
- Other thick trunks, such as dark oak and big jungle trees, also get four saplings once all four bottom logs are gone. If you walk off with some logs still standing, the free spots are planted first.
- Each kind of wood gets its own sapling. Crimson and warped stems get fungus.
- If you run out of saplings, the mod remembers the empty spots for ten minutes. Pick up more saplings and walk past to fill them.
- It also works when a tree felling plugin takes the whole tree at once.
- Sneak while chopping to leave a spot empty.
- Press `]` to let it use the bone meal you carry on new saplings until the tree stands. It is off until you press it. Under a low roof it uses none.
- Press `N` to turn the mod on or off. It remembers this for each server. You can change both keys in Controls.
- The mod places blocks for you, and some servers ban that. On DonutSMP it starts switched off. The mod can't know the rules of other servers, so check them first.

It replants any upright log that stood on ground where its sapling can grow, so old log walls on grass count too. Sneak or turn the mod off before you take those down. Logs you placed yourself since you joined, such as a pillar to climb a tree, are left alone. Stripped logs, logs on their side and mangroves on roots are left alone.

To hide the messages above the hotbar, set `messages` to `false` in `config/autoreplant.json` and restart the game.

## Build

Needs Java 25. The jar lands in `build/libs`.

```
./gradlew build
```

`./gradlew runClientGameTest` chops trees in a real client on a real server and checks what grows back.
