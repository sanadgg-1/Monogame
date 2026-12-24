# Grind Brain

A client-side Fabric mod for Minecraft 26.3. Type what you want in plain words: it starts jobs, finds your stash and tells you what your kits still need. Everything else it can ask Claude, if you add your own key.

## Install

1. Install Fabric Loader for 26.3.
2. Put [`grind-brain-26.3.jar`](download/grind-brain-26.3.jar) and Fabric API for 26.3 in your `mods` folder.
3. Add the mods it works with. Each one is optional, and Grind Brain says so if it needs one that is missing:
   - [Grind Worker](../grind-worker) does the jobs
   - [Kit Tracker](../kit-tracker) (1.2 or newer) knows your kits, chests and villagers
   - [Sanadian HUD](../sanadian-hud) (1.2 or newer) keeps the waypoints

**Lunar Client:** pick 26.3 with the **Fabric** add-on, click the gear at the bottom right, open **Mods**, drag the jars in and launch. Lunar brings Fabric API itself.

The server does not need the mod. Jobs are automation, and the [rules for Grind Worker](../grind-worker#grind-worker) count here too: they start switched off on DonutSMP.

## Use

Press `;` to open the window, or type `/brain` and your line in the chat. Your words stay on your computer unless Claude is asked, and nobody on the server sees them.

| You type | It does |
| --- | --- |
| `dig 100 blocks, come back and put everything away` | Starts the three jobs one after the other |
| `chop 10 trees`, `harvest the farm`, `fish for 20 bites`, `mend my gear`, `build the schematic` | Starts that job |
| `stop`, `what are you doing` | Stops it, or says how far it is |
| `what do I still need for 5 kits` | Lists what is missing |
| `what should I do next`, `how long will it take`, `how many kits can I make` | Reads your plan |
| `set the goal to 10 kits` | Changes the plan |
| `where are my totems`, `how many pearls do I have` | Finds them in your bag, chests and shulker boxes, and lights the chests up |
| `how do I get gapples`, `who sells mending` | The quickest ways, or your villagers with their prices |
| `save this place as base`, `where is my base` | Waypoints |
| `take me to base`, `go to my pearls`, `go to 100 64 -200` | Walks to a waypoint, to the chest with the most of something, or to coordinates |

Small spelling mistakes and the usual short names (gapple, pearl, obby, xp, neth) are fine. The arrow keys bring back what you typed before.

It only knows chests and villagers that you have opened since you installed Kit Tracker.

## Claude

All of the above works without the internet and without a key. For open questions ("which farm should I build first with what I have?") it can ask Claude:

1. Make an API key at [console.anthropic.com](https://console.anthropic.com). This is a separate account with its own credit, a claude.ai subscription does not cover it.
2. Press `;`, then **Settings**, paste the key and press **Save**.

- **It costs money.** Every question is paid from the credit of your key. The window shows how many tokens were used. A cheaper model or "low" under **How long it thinks** costs less, and you can set a limit in the console.
- Start a line with `ask` to send it to Claude even if the mod could answer it.
- Claude can look things up in your kit, chests and waypoints. Before it starts a job, changes your goal or saves a waypoint, you get a **Yes** and a **No**.

**What is sent, and when.** Nothing before you add a key, and nothing for lines that the mod answers itself. With a question go: your words, your coordinates, the current job, the last lines that the mod answered, and what Claude looks up (kit, chest contents and their places, villagers, waypoints, bag, health, biome, time). Your player name, other players, the chat and the server's address are never sent. It goes only to `api.anthropic.com`.

**Where the key is.** In `config/grindbrain-key.txt`, as plain text that only your computer account may read (on Windows it has the rights of your folder). Do not share your config folder with that file in it. **Remove** in the settings deletes it. If your key belongs to a whole organization, put the workspace id on a second line in that file.

Claude can be wrong, above all about things that changed in the newest version. Check before you spend your netherite on it.

## Good to know

- The mod talks to the API directly instead of using Anthropic's Java library, because that would bring a second set of web and JSON libraries into the game and could clash with other mods.
- Settings are saved in `config/grindbrain.json`. What you typed is not saved.

## Build

Needs Java 25. The jar lands in `build/libs`.

```
./gradlew build
```
