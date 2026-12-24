# Kit Autopilot

A client-side Fabric mod for Minecraft 26.3. It does the clicking for your [Kit Tracker](../kit-tracker) plan: buying, enchanting, brewing, packing and rolling librarians.

## Install

1. Install Fabric Loader for 26.3.
2. Put [`kit-autopilot-26.3.jar`](download/kit-autopilot-26.3.jar), [`kit-tracker-26.3.jar`](../kit-tracker/download/kit-tracker-26.3.jar) (1.1 or newer) and Fabric API for 26.3 in your `mods` folder.

The server does not need the mod, but it clicks for you, and some servers do not allow that. Check the rules first. To play without it, take this one jar out. Kit Tracker works alone.

## Use

Set up your kit in Kit Tracker (`J`) first. The **Autopilot** tab there switches each part on and off.

Sneak while you click a villager or a block to use it yourself.

**Kit Buyer**

- Click a villager. It buys what your plan still needs, sells what the plan wants sold, and closes the trades.
- It never buys more than you need, and leaves trades alone that cost more than the highest price you set.
- Out of emeralds with emerald blocks on you? It breaks up as many as it needs and goes back to the villager.

**Auto Anvil**

- Carry the gear, the books and enough levels, then open an anvil. It combines everything in the cheapest order.
- A grindstone wipes junk gear that the plan wants to reuse. A smithing table turns diamond gear into netherite.
- If the anvil breaks, place a new one and open it.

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
- Or pick one book to roll for in the Autopilot tab, and the highest price you accept.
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
