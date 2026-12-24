# Gset Runner

A client-side Fabric mod for Minecraft 26.3. One key works through your whole god set plan: it fells trees, sells sticks, buys books and bookshelves, breaks the shelves, brings everything to the anvil, gets the levels at your XP farm, puts the books on and stores the finished gear.

## Install

1. Install Fabric Loader for 26.3.
2. Put these jars and Fabric API for 26.3 in your `mods` folder. It needs all of them:
   - [`gset-runner-26.3.jar`](download/gset-runner-26.3.jar)
   - [`stick-trader-26.3.jar`](../stick-trader/download/stick-trader-26.3.jar) (1.1.2 or newer) makes and sells the sticks
   - [`kit-tracker-26.3.jar`](../kit-tracker/download/kit-tracker-26.3.jar) (1.3 or newer) makes the plan
   - [`kit-autopilot-26.3.jar`](../kit-autopilot/download/kit-autopilot-26.3.jar) (1.3 or newer) buys, crafts and combines
   - [`grind-worker-26.3.jar`](../grind-worker/download/grind-worker-26.3.jar) (1.1 or newer) walks, chops and carries
3. [Auto Replant](../auto-replant) is optional. With it, felled trees grow back.

**Lunar Client:** pick 26.3 with the **Fabric** add-on, click the gear at the bottom right, open **Mods**, drag the jars in and launch. Lunar brings Fabric API itself.

This is a macro that plays for you, and many servers ban that. Read the rules first. It only runs where Kit Autopilot and Grind Worker are switched on, and on DonutSMP both start switched off.

## Set up once per server

1. Press `J` and put your kit together in the **Kit** tab, with how many you want.
2. Go to the places below. At each one press `J`, open the **Run** tab and click its row:

| Row | Where to stand or look |
| --- | --- |
| Trees | Stand next to your trees |
| Wood chest | Look at the chest for logs. More chests next to it are used too |
| Villagers | Stand in the middle of your hall. Doors, ladders, stairs and more than one floor are fine. The only row it can't do without |
| Workshop | Stand where your crafting table and anvil are |
| Stash chest | Look at the chest with your gear, books and iron. Finished sets go here |
| XP farm | Stand where you use it and look at where the silverfish come out |

Right-click a row to forget it. What you leave out, you do yourself, and the run tells you when.

## Run

Press `'` or **Start** in the Run tab. Press `'` again, or any movement key, to stop. It looks at what is there before every step, so you can stop, die, log out or help at any time and just start again.

1. **Looks around.** It opens your chests and every villager it does not know yet.
2. **Wood.** It chops until there are enough logs for what is missing, or no trees left. A full bag goes into the wood chest.
3. **Emeralds.** It goes from fletcher to fletcher and sells sticks until they are sold out.
4. **Trades and books.** It buys bookshelves and breaks them for three books each, then buys every enchanted book.
5. **Crafting.** It crafts, smelts and brews what the plan lists.
6. **XP and anvil, last.** It gets the next levels at your farm, combines, and goes back until all gear is done.

**It works with what you have.** The plan uses only the villagers in your hall and the prices they really ask. It goes to the cheapest who has it in stock. If nobody sells a level IV book but someone sells III, it buys two and combines them. It only plans things it can't do itself, such as hunting cows for leather, when no villager sells them. A book nobody sells is listed under **Needs you**, and everything else still gets done.

**Sold out?** It waits near the villagers until they restock, or until your trees are back, and then goes on. Switch **Wait for restocks** off and it stops instead. With **XP before waiting** on, it first finishes the gear it already has all books for.

**A broken anvil** is replaced: from your chest, or crafted from 3 iron blocks and 4 iron ingots. Keep some iron in the stash chest and a crafting table in the workshop.

## The XP farm

It works with an Infestation farm: a mob in a cell, a dispenser with splash potions of Infestation, a button, and silverfish that come to a fence in front of you.

- It presses the button only when the last press is three minutes ago, because that is how long the potion lasts. If the mob is already infested, it does not press at all.
- It hits the silverfish through the fence. It leaves the mob alone, unless nothing comes for ten seconds and the mob has more than 20 hearts.
- If it can see the dispenser, it opens it before a press and refills it from your bag. Keep Infestation potions in the stash chest. If the dispenser is hidden, fill it yourself.
- Without a button near a dispenser it is an ordinary mob farm, and it hits every hostile mob in reach.
- It takes levels in small batches, because high levels cost much more XP than low ones.

## Keep in mind

- **Lock your own things.** Anything the plan can use counts as material: loose emeralds, books, clean diamond gear. Alt+click a slot in [Sanadian HUD](../sanadian-hud) to lock it, or leave it at home.
- **Damaged gear with Mending eats your XP.** Repair it first or take it off at the farm.
- It walks, clicks and hits only within normal reach and only what you could see yourself. A villager it can't reach is left out, and it tells you which one.
- A villager in a cell needs an opening through which you can click it yourself.
- What the server puts back, such as leaves in someone's claim, it leaves alone after three tries.
- It stops when something hurts you, when your health is low, or when another player comes close. You can change the last one in the settings of Grind Worker.
- Bring an axe, a sword and food. It eats when it is hungry.
- Set a **Highest price** in the Autopilot tab if it should never pay more than that for one item.

Settings are saved in `config/gsetrunner.json`.

## Build

Needs Java 25. Build the other four mods first. The jar lands in `build/libs`.

```
./gradlew build
```

`./gradlew runClientGameTest` plays whole runs in a real client on a real server and counts what lies in the chests afterwards.
