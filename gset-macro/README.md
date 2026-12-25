# GSET Macro

A client-side Fabric mod for Minecraft 26.3. One key makes your god sets: it looks up what your villagers sell, works out how many emeralds that takes, counts your wood, chops what is missing, sells sticks, buys books and bookshelves, gets the levels at your XP farm, uses the anvil and stores the finished gear.

## Install

1. Install Fabric Loader 0.19.3 or newer for 26.3.
2. Put [`gset-macro-26.3.jar`](download/gset-macro-26.3.jar) and Fabric API for 26.3 in your `mods` folder.

That one jar has everything inside: Kit Tracker, Kit Autopilot, Grind Worker, Stick Trader and Baritone. **Take the old jars of these mods out of the folder**, and `gset-runner-26.3.jar` too. If the old Gset Runner is left, the game does not start and says that it conflicts with it.

**Lunar Client:** pick 26.3 with the **Fabric** add-on, click the gear at the bottom right, open **Mods**, drag the jar in and launch. Lunar brings Fabric API itself.

[Auto Replant](../auto-replant) and [Sanadian HUD](../sanadian-hud) are extra. They are not needed.

This is a macro that plays for you, and many servers ban that. Read the rules first. On DonutSMP it starts switched off, and it tells you what to switch on.

## Keys

| Key | |
| --- | --- |
| `.` | Open the menu |
| `'` | Start or stop. Any movement key stops it too |
| `J` | Kit Tracker, where you put the kit together |

## Set up once per server

1. Press `J`, open the **Kit** tab and add a god set or anything else.
2. Press `.` and open **Places**. Go to each place and click its row:

| Row | Where to stand or look |
| --- | --- |
| Trees | Stand next to your trees. If a rectangle of podzol is in sight, the row offers it to you |
| Wood chest | Look at the chest for logs. More chests next to it are used too |
| Villagers | Stand in the middle of your hall. If you leave it out, it takes the nearest villagers |
| Workshop | Stand beside your anvil and crafting table. If you leave it out, it takes the nearest anvil |
| Stash chest | Look at the chest with your gear, books and iron. Finished sets go here |
| XP farm | Stand where you use it and look at where the silverfish come out |

3. **Place a few barrels within 7 blocks of the workshop.** When the bag is too small for the next load of wood, books, armour and everything else that is not needed yet wait there. If there is room, nothing is put away.
4. Choose how you get emeralds on the **Emeralds** page.

Right-click a place to forget it. What you leave out, you do yourself, and it tells you when.

## Emeralds

| Mode | What it does |
| --- | --- |
| Trees, vanilla | Cuts every log of every tree |
| Trees, insta mine | For servers where the whole tree falls when you mine one log. Mines one log, plants the whole rectangle, then collects the logs |
| Cured cartographers | Not built yet |

**The rectangle.** Your trees stand on podzol, with something else around it such as sand or air. It finds the edge of the podzol, and with it how many saplings belong there. A field of 8 x 6 blocks gets 48 saplings, also where a tree was missing before. Keep that many spruce saplings in your bag or the wood chest.

## What it does

1. **Index.** It opens your wood chest and then every villager once, and remembers what they sell. On the **Villagers** page you can choose to do that yourself: every villager you have not clicked yet glows, the box counts them, and the macro starts after the last one.
2. **Sums.** It tells you in the chat how many emeralds the kits take with these villagers, how many you have, what your wood brings, and how many logs are missing. Villagers raise a price each time they sold out and restocked, and the sums count that in.
3. **Wood.** Only if the wood chest does not have enough. It works out how many slots the logs take. Only if they don't fit does it bring books and gear to the barrels first. A full bag goes into the wood chest.
4. **Emeralds.** It sells sticks from fletcher to fletcher, cheapest first. It never goes there without a proper load.
5. **Trades.** It buys the books, and bookshelves that it breaks for three books each.
6. **XP and anvil.** It gets the gear, and the books if they went to the barrels, then the levels, combines everything, and puts finished gear in the stash.

It looks at what is there before every step. You can stop, die, log out or help at any time and just start again.

## The box

While it runs, a box at the top right shows the stage, what it is doing, emeralds there and needed, emeralds in your bag, gsets done, **gsets per hour** and the time left. The estimate counts the work that a whole kit takes, how fast that work went so far on your base, and how often your villagers have to restock for it. It gets better after the first few minutes. Switch the box off on the **Settings** page.

## Good to know

- **It works with what you have.** Only villagers in your hall count, with the prices they really ask. If nobody sells a level IV book but someone sells III, it buys two and combines them. A book nobody sells is listed under **Needs you**, and everything else still gets done.
- **Sold out?** It waits near the villagers until they restock, or until your trees are back. Switch **Wait for restocks** off and it stops instead.
- **A broken anvil** is replaced from your chest, or crafted from 3 iron blocks and 4 iron ingots. Keep some iron in the stash. If a big order starts without any, it tells you.
- **Your own tools stay with you.** Gear in your bag that is used, enchanted or named when you press start is yours: it never goes into a chest, onto the anvil or into the kit. The axe it chops with is yours too, even a plain new one. If a piece like that is meant for the kit, put it in the stash chest.
- **Everything else counts as material** if the plan can use it: loose emeralds, books, clean diamond gear. Alt+click a slot in Sanadian HUD to lock it, or leave it at home.
- **Damaged gear with Mending eats your XP.** Take it off at the farm.
- **It counts the emeralds that are really there.** After every trade and every chest it asks the server what is in your bag, so a trade that did not go through never counts. Emeralds in an ender chest, a shulker box, another dimension or more than 96 blocks away don't count either, because it can't get to them. It tells you how many those are.
- **It walks to every spot from which a villager can be clicked**, one after the other, up to the edge of a block if it has to look past something. If none works, it does everything else first and comes back up to three times, as villagers move. Only then it says so, and what is in the way.
- It clicks only within normal reach and only what you could see yourself. A villager in a cell needs an opening through which you can click them.
- It stops when something hurts you, when your health is low, or when another player comes close. The **Settings** page has all of these.
- Bring an axe, a sword and food. A stack of dirt helps where a plugin leaves the top of big trees hanging.

## The XP farm

It works with an Infestation farm: a mob in a cell, a dispenser with splash potions of Infestation, a button, and silverfish that come to a fence in front of you.

- It presses the button only when the last press is three minutes ago, because that is how long the potion lasts.
- It hits the silverfish through the fence and leaves the mob alone, unless nothing comes for ten seconds and the mob has more than 20 hearts.
- If it can see the dispenser, it refills it from your bag. Keep Infestation potions in the stash chest.
- Without a button near a dispenser it is an ordinary mob farm, and it hits every hostile mob in reach.

## Baritone

[Baritone](https://github.com/cabaletta/baritone) finds every way. It is inside the jar, under the LGPL-3.0. One line is changed: it accepts Fabric Loader 0.19.3, so that it also runs where you cannot choose the loader. The licence, the original file and a link to its source are in [`bundled/baritone`](bundled/baritone).

- While it walks for the macro it breaks and places nothing. Your own Baritone settings come back afterwards.
- Baritone reads chat for commands, so a message such as `stop` or `goto` may not reach the server. Type `#set chatControl false` once to end that. Commands with `#` still work.
- Switch off **Walk with Baritone** on the Settings page to use the built-in path finder instead. It gets stuck more easily.

Settings are saved in `config/gsetrunner.json`.

## Build

Needs Java 25. The parts come from the `download` folders of the other mods. The jar lands in `build/libs`.

```
./gradlew build
```

`./gradlew runClientGameTest` plays whole runs in a real client on a real server and counts what lies in the chests afterwards.
