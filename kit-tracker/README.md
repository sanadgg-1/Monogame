# Kit Tracker

A client-side Fabric mod for Minecraft 26.3. Set up a kit, say how many you want, and it shows what is missing, the quickest way to get it, which chest everything is in and which villager sells it.

## Install

1. Install Fabric Loader for 26.3.
2. Put [`kit-tracker-26.3.jar`](download/kit-tracker-26.3.jar) and Fabric API for 26.3 in your `mods` folder.

**Lunar Client:** pick 26.3 with the **Fabric** add-on, click the gear at the bottom right, open **Mods**, drag the jar in and launch. Lunar brings Fabric API itself.

The server does not need the mod. It works next to Stick Trader. [Kit Autopilot](../kit-autopilot) does the clicking for the plan, and [GSET Macro](../gset-macro) works through all of it by itself.

## Use

Press `J` to open it. You can change the key in Controls.

**Kit**

- Fill a kit by copying what you carry and wear, copying a packed shulker box in your hand, searching for items, or adding a diamond or netherite god set.
- Click a piece of gear to change its enchantments.
- "Share" copies a kit as a short code that a friend with this mod can add. It can also add the schematic you placed in Litematica as a goal, so the plan covers the building materials.
- Set how many kits you want. The bars show how far along you are, and pointing at an item shows where yours are.

**Plan**

- Lists every step in order: gather, trade, craft, brew, then the anvil.
- It uses what you already have first. Half-finished gear gets the missing books, and junk gear gets wiped on a grindstone. It never wipes gear with Mending.
- Point at a step for the exact amounts, villager restocks, or the cheapest anvil order.
- Click a step to pick another way to get that item. The quickest ways are at the top.
- Emeralds come from selling sticks unless you pick something else.
- "Prices" switches between usual prices and **your villagers**. Then the plan uses only trades you have really seen, for what those villagers charge. If nobody sells a level IV book, it combines two of level III.
- Right-click a step to light up the chests that hold the item and the villagers that sell it, through walls.
- "Show while playing" keeps your progress and next steps in the corner of the screen.

**Storage**

- Open a chest, barrel, shulker box, ender chest, hopper, dropper, dispenser or brewing stand once and the mod remembers what is inside, including shulker boxes in chests.
- Search for an item to find which chest has it. Click a chest to name it, stop counting it, or forget it.
- A chest that breaks while you are near is forgotten. One that is missing when you arrive is marked in red instead, because some servers hide buried chests.
- Right-click a chest, or an item you searched for, to light it up through walls.
- Each server and world has its own list. Kits are shared between all of them.

**Villagers**

- Open a villager's trades once and the mod remembers them, with the price and whether it is sold out.
- Every villager shows its best trade above its head. Point at one to see all its trades.
- Sold-out villagers show a clock that counts down to when they restock, above their head and in the tab. It knows that they restock at most twice a day and need their workstation.
- Trades your plan asks for are marked and listed first.
- The tab lists every trade you have seen. Search it, and right-click a trade to light up that villager.

**Item lock**

- Hold `Alt` and click an item in your inventory or hotbar to lock it. It gets a yellow frame and a small padlock. The same click unlocks it.
- A locked item can't be clicked away, dropped, swapped or pushed out by picking a block, and no mod of this family counts or uses it.
- The lock belongs to that item in that slot. When the slot is empty or holds something else, it is free. Every server has its own locks.
- If a villager would take a locked item as payment, the trade doesn't start and you're told why.
- Sanadian HUD has a lock on the same click. Where it is installed, that one is used.
- The recipe book can still use locked items, because the server picks them. A plugin that sorts your inventory can move them too.

## Good to know

- It only knows what was in a chest the last time you opened it. If someone else takes items, open it again.
- Times are rough. They only compare ways of getting something.
- "Prices: cured" assumes villagers you cured once and trade with a lot. Switch it off if yours are not cured. Book prices are the average of the cheaper half.
- Books with more than one enchantment are used when everything on them suits the gear.
- Chest minecarts, chest boats and donkeys are not remembered.
- Recipes and trades come from the normal game, so plugins or data packs that change them are not seen.

Everything is saved in `config/kittracker`.

## Build

Needs Java 25. The jar lands in `build/libs`.

```
./gradlew build
```

`./gradlew runClientGameTest` uses the mod in a real client on a real server and checks the numbers.
