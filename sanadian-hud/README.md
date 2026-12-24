# Sanadian HUD

A client-side Fabric mod for Minecraft 26.3 that gives the whole screen one look, and makes chests, mining and travel easier.

## Install

1. Install Fabric Loader for 26.3.
2. Put [`sanadian-hud-26.3.jar`](download/sanadian-hud-26.3.jar) and Fabric API for 26.3 in your `mods` folder.

**Lunar Client:** pick 26.3 with the **Fabric** add-on, click the gear at the bottom right, open **Mods**, drag the jar in and launch. Lunar brings Fabric API itself.

The server does not need the mod. It works next to Stick Trader, Kit Tracker, Kit Autopilot, Auto Replant, Grind Worker and Grind Brain.

## Use

Press `U` to open the window.

- Pick a page on the left. Every card is one thing you can switch on or off.
- Click a card, or its three dots, to see its options on the right.
- Type in the search field to find an option on any page.
- "Arrange" lets you drag every panel to another place and scroll over it to change its size. Press `R` over a panel to put it back.

| Key | What it does |
| --- | --- |
| `U` | The window with every option |
| `R` in a chest or your inventory | Sort the part your mouse is on. The mouse wheel button does the same |
| `Ctrl` + `F` in a chest | Find an item |
| `Alt` + click in your inventory | Lock a slot |
| `Z` | Zoom, scroll to look closer |
| `Y` | Waypoints |
| `F7` | Light levels |

You can change the keys in Controls. There is also one for full brightness, without a key at first.

## What it changes

**On the screen**

- Tab list: heads, ping, scores, spectators, server speed and time played. It fits any number of players on the screen it has, and it is complete the moment you press the key.
- Hotbar with a marker that glides, and bars for health, food, armor, air, your mount and experience. The food in your hand shows what it would fill.
- Scoreboard, boss bars, potion effects with time left, item names.
- Info: FPS, ping, server speed, coordinates, direction, biome, time. More can be switched on, such as light, speed and nether coordinates.
- Gear: durability of everything you wear and hold.
- Supplies: totems, golden apples, pearls, arrows and anything you add, counted over your whole inventory.
- Pickup feed, and the name of the block or mob you look at.
- Alerts: gear that is almost broken, totems left after one saved you, full inventory, potions that end, hunger.
- Off until you want them: compass with your last death, keystrokes, crosshair.

**Menus and chat**

- Every container in dark, also with a texture pack.
- Buttons, sliders, text fields and tooltips in the same look.
- Chat with heads, stacked repeats, a mark and sound when someone writes your name, and 2000 lines of memory. Right-click a message to copy it.
- A new screenshot has buttons in chat: copy the picture, open the folder, delete it.
- The same lettering in chat, menus and tooltips. Signs and names in the world stay the way they are.

**Inventory**

- Small buttons above the slots: sort, take or store everything, take or store only what matches, find.
- Hold `Shift` and swipe over stacks to move them all.
- Locked slots can't be dropped, moved or sorted away. Gear, totems and filled shulker boxes drop only when you press the key twice.
- The next stack comes to your hand when you place the last block or eat the last food, and another tool when one breaks. Never totems, golden apples, pearls or crystals.
- Shulker boxes show what is inside. So does an ender chest, once you have opened one.
- Tooltips show uses left, anvil cost, hunger, and enchantments at their highest level in gold.

**Mining and light**

- Mining stops before an enchanted tool breaks.
- Best tool takes the fastest tool in your hotbar. Off at first.
- `F7` marks where monsters can appear: red for always, yellow for only at night.
- Full brightness, a frame in your colour around the block you look at, and a low fire overlay.
- Your own time of day and weather, only on your screen. Off at first. Beds, mobs and crops still follow the server.
- A smaller totem and fewer sparks when a totem saves you, so you keep seeing the fight.

**Travel**

- Waypoints on the screen with their distance, also through Nether portals. The place where you died is saved until you get there.
- A Reconnect button after you lose the connection. It can also reconnect by itself, which is off at first.

**Style**

- Eleven colour themes. You can also set how dark, round and blurred the panels are, and switch off the glow, the moving colours, the shadows and the animations.
- The game's own font is one option away.
- Movements run at your frame rate, however high that is. Panels, bars, new chat lines, inventories, scrolling and buttons glide to where they belong without a jolt or a bounce. The **Animations** switch turns all of it off.

## Good to know

- Sorting and moving stacks, hotbar refill and best tool click for you. Some servers don't allow that. On DonutSMP all three do nothing, unless you turn off **Off on strict servers**. The mod can't know the rules of other servers. Each of the three has its own switch under Extras, and with them off the mod only changes what you see.
- A shop or menu that a server shows as a chest is never sorted.
- With `F3` open, the panels at the top hide so you can read it.
- On a small window or a large GUI scale, the panels on the right get smaller, and the last ones hide when there is no room.
- Copying a screenshot uses a program of your system: PowerShell on Windows, osascript on a Mac, wl-copy or xclip on Linux. If that fails, the mod says so and you can click the file name.
- If another mod changes the same part of the screen and one of the panels fails, that panel switches itself off and the game goes on.

Everything is saved in `config/sanadianhud.json`, and waypoints in `config/sanadianhud-places.json`. The lettering is [Rubik](https://github.com/googlefonts/rubik), under the SIL Open Font License.

## Build

Needs Java 25. The jar lands in `build/libs`.

```
./gradlew build
```
