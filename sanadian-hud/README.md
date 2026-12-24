# Sanadian HUD

A client-side Fabric mod for Minecraft 26.3 that gives the whole screen one look: dark grey, indigo, blurred glass panels and smooth lettering.

## Install

1. Install Fabric Loader for 26.3.
2. Put [`sanadian-hud-26.3.jar`](download/sanadian-hud-26.3.jar) and Fabric API for 26.3 in your `mods` folder.

The server does not need the mod. It works next to Stick Trader, Kit Tracker, Kit Autopilot and Auto Replant.

## Use

Press `U` to open the window. You can change the key in Controls.

- Pick a page on the left. Every card is one thing you can switch on or off.
- Click a card, or its three dots, to see its options on the right.
- Type in the search field to find an option on any page.
- "Arrange" lets you drag every panel to another place and scroll over it to change its size. Press `R` over a panel to put it back.

## What it changes

**On the screen**

- Tab list: heads, ping, scores, spectators, server speed and time played. It fits any number of players on the screen it has.
- Hotbar with a marker that glides, and bars for health, food, armor, air, your mount and experience. The food in your hand shows what it would fill.
- Scoreboard, boss bars, potion effects with time left, item names.
- Info: FPS, ping, server speed, coordinates, direction, biome, time. More can be switched on, such as light, speed and nether coordinates.
- Gear: durability of everything you wear and hold.
- Supplies: totems, golden apples, pearls, arrows and anything you add, counted over your whole inventory.
- Pickup feed, and the name of the block or mob you look at.
- Off until you want them: compass with your last death, keystrokes, crosshair.

**Menus and chat**

- Every container in dark, also with a texture pack.
- Buttons, sliders, text fields and tooltips in the same look.
- Chat with heads, stacked repeats, a mark and sound when someone writes your name, and 2000 lines of memory.
- The same lettering in chat, menus and tooltips. Signs and names in the world stay the way they are.

**Style**

- Eleven colour themes. You can also set how dark, round and blurred the panels are, and switch off the glow, the moving colours, the shadows and the animations.
- The game's own font is one option away.

## Good to know

- It only changes what you see. It never clicks, moves or sends anything for you.
- With `F3` open, the panels at the top hide so you can read it.
- On a small window or a large GUI scale, the panels on the right get smaller, and the last ones hide when there is no room.
- If another mod changes the same part of the screen and one of the panels fails, that panel switches itself off and the game goes on.

Everything is saved in `config/sanadianhud.json`. The lettering is [Rubik](https://github.com/googlefonts/rubik), under the SIL Open Font License.

## Build

Needs Java 25. The jar lands in `build/libs`.

```
./gradlew build
```
