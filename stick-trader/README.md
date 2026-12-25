# Stick Trader

A client-side Fabric mod for Minecraft 26.3. Carry logs into your trading hall and right-click fletchers. It turns the logs into sticks and sells them for emeralds, then closes the trades so you can click the next fletcher.

## Install

1. Install Fabric Loader for 26.3.
2. Put [`stick-trader-26.3.jar`](download/stick-trader-26.3.jar) and Fabric API for 26.3 in your `mods` folder.

**Lunar Client:** pick 26.3 with the **Fabric** add-on, click the gear at the bottom right, open **Mods**, drag the jar in and launch. Lunar brings Fabric API itself.

The server does not need the mod.

## Use

- Any logs work. They turn into sticks when a fletcher is within 16 blocks, so logs stay logs elsewhere.
- Planks in your inventory are turned into sticks too.
- Right-click a fletcher once. If your sticks run out, it crafts more and opens the same fletcher again until they are sold out.
- Press `I` to sell while you walk past. It then opens every fletcher in reach by itself, sells and goes on to the next. Press `I` again to go back to clicking.
- It remembers who is sold out and skips them for 2 minutes, which is the soonest a villager can restock.
- After each fletcher it asks the server what is really in your bag, so you never see emeralds that you did not get.
- Keep about 9 slots empty. One stack of logs makes 8 stacks of sticks, which is one full fletcher. It leaves the last free slot for the emeralds, so nothing falls on the floor.
- Sneak and right-click to use the trades yourself.
- Press `H` to turn the mod on or off. It remembers this for each server. You can change both keys in Controls.
- It never sells while you carry a named or custom stick, because the fletcher would take that too.

## Settings

Edit `config/sticktrader.json`, then press `H` twice to load it.

| Setting | Default | What it does |
| --- | --- | --- |
| `walkPast` | false | The same as pressing `I` |
| `convertRange` | 16 | How close a fletcher must be before logs become sticks. 0 means anywhere |
| `maxTradesPerRestock` | 0 | Trades per fletcher per restock. 0 sells out, 8 keeps the price from climbing |
| `maxSticksPerEmerald` | 64 | Skips fletchers that ask for more sticks than this |
| `packetsPerSecond` | 25 | How fast the mod clicks. Higher is faster, but servers can kick for too many packets |

## Before you join a server

The mod sends real clicks, only much faster than a person. Some servers ban that, and an anticheat may flag it, so check the rules first. On DonutSMP it starts switched off, because their rules ban macros. The mod can't know the rules of other servers.

## Build

Needs Java 25. The jar lands in `build/libs`.

```
./gradlew build
```

`./gradlew runClientGameTest` plays the mod in a real client on a real server and checks that no items are lost.
