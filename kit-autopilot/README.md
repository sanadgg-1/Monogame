# Kit Autopilot

A client-side Fabric mod for Minecraft 26.3. It does the clicking for your [Kit Tracker](../kit-tracker) plan: buying, crafting, smelting, brewing, enchanting, packing and rolling librarians.

## Install

1. Install Fabric Loader for 26.3.
2. Put [`kit-autopilot-26.3.jar`](download/kit-autopilot-26.3.jar), [`kit-tracker-26.3.jar`](../kit-tracker/download/kit-tracker-26.3.jar) (1.3 or newer) and Fabric API for 26.3 in your `mods` folder.

**Lunar Client:** pick 26.3 with the **Fabric** add-on, click the gear at the bottom right, open **Mods**, drag both jars in and launch. Lunar brings Fabric API itself.

The server does not need the mod, but it clicks for you, and some servers do not allow that. Check the rules first. To play without it, take this one jar out. Kit Tracker works alone.

To have it go from villager to villager and to the anvil by itself, add [GSET Macro](../gset-macro).

## Use

Set up your kit in Kit Tracker (`J`) first. The **Autopilot** tab there switches each part on and off. **On this server** at the top switches all of it off for the server you are on. On DonutSMP it starts switched off, because their rules ban macros. The mod can't know the rules of other servers.

Sneak while you click a villager to trade yourself. Blocks need an empty hand for that, because Minecraft places what you hold when you sneak.

**Kit Buyer**

- Click a villager. It buys what your plan still needs, sells what the plan wants sold, and closes the trades.
- It never buys more than you need. There is no price limit unless you set one: **Highest price** in the Autopilot tab leaves trades alone that cost more emeralds per item. Use - and +, or click the number to switch the limit off and on.
- Out of emeralds with emerald blocks on you? It breaks up as many as it needs and goes back to the villager.
- After it bought something it asks the server what is really in your bag, so a trade that did not go through does not count.
- Switch on **Buy while walking past** and it opens every villager in reach that has a trade for your plan. It looks at villagers it does not know yet once, so Kit Tracker learns them too.

**Auto Crafter**

- Carry the materials and open a crafting table. It crafts what your kits still need, from planks to shulker boxes, and never more than that.
- It leaves the sticks that you sell to Stick Trader.

**Auto Smelter**

- Carry what has to be smelted plus coal or charcoal, then open a furnace, blast furnace or smoker. It shares the work between all of them in reach.
- Stay in reach. Sneak to stop.

**Auto Enchanter**

- Carry clean diamond or netherite gear and lapis, then open an enchanting table with 15 bookshelves. It takes the level 30 offer for one piece after the other, until your level drops under 30.
- The table shows one enchantment of every offer. With different pieces on you, it first looks for one whose hint your kit wants.
- **Enchant books too** also uses the plain books you carry.

**Auto Anvil**

- Carry the gear, the books and enough levels, then open an anvil. It combines everything in the cheapest order. It also makes higher books out of two lower ones when the plan says so.
- A grindstone wipes junk gear that the plan wants to reuse. A smithing table turns diamond gear into netherite.
- If the anvil breaks, place a new one and open it.
- Items you locked in Kit Tracker (Alt+click) are left alone. If something is locked or doesn't move, it uses another one like it.

**Kit Packer**

- Buttons beside every chest and shulker box:
  - **Pack kit** puts exactly one kit in, or tells you what is missing.
  - **Take kit** takes exactly one kit out.
  - **Take supplies** takes what your plan still uses: emeralds, books, gear for the anvil, brewing ingredients.
- `B` packs one kit while a chest is open.

**Auto Brewer**

- Carry the bottles, ingredients and blaze powder, then open a brewing stand. It uses every stand in reach at the same time until your potions are done.
- Stay in reach. Sneak to stop.

**Librarian Roller**

- Look at a new librarian's lectern and press `K`. It breaks and places the lectern until the librarian sells a book your plan needs at a good price, then stops with the trades open. Press `K` again to stop.
- Or pick one book to roll for in the Autopilot tab, and the highest price you accept (30 at first, or no limit).
- Carry an axe and a few spare lecterns, and close the villager in so it stays beside the lectern.
- It does not roll a librarian you have traded with, because its trades cannot change any more.

You can change the keys in Controls.

## Settings

Most are in the Autopilot tab. `config/kitautopilot.json` also has `packetsPerSecond` (25). Lower it if a server kicks you for clicking too fast.

## Build

Needs Java 25. Build Kit Tracker first. The jar lands in `build/libs`.

```
./gradlew build
```

`./gradlew runClientGameTest` uses every part in a real client on a real server and counts the items.
