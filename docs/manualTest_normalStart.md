# Manual test plan: the normal start

What a person checks of the Paper plugin as a server owner installs it: started with no flag, on a server with
monsters. The design is [normal-start.md](design/normal-start.md).

- **Covers:** what a join, the chat, the commands and a night with monsters are like for a player who is no operator,
  and what an operator can still do.
- **Test rig:** `hallonia-body-spike.jar` in `plugins`, no `hallonia.spike` flag on the command line, a copy of a
  played world on `normal`, an unmodded client of the same Minecraft version. The companion is called "Ranger".
- **Does not cover:** that the start by itself sets no difficulty and makes nobody an operator, which
  `./gradlew normalStartCheck` shows with nobody online, or anything the
  [headless checks](../spikes/body-paper/README.md#results) prove.
- **Naming:** `docs/manualTest_<testname>.md`; this one is `normalStart`.

## Where it stands

| Result | Cases |
|---|---|
| Not run | 11 |
| **Total** | **11** |

## Cases

"The server's log" is its own output. In every case but NS-09 the player is no operator: `/op` was never used on them.

### NS-01 The start says what it is

- **Steps:** Start the server. Read its log.
- **Expected:** `SPIKE|normal start: ...`, then the ready line; `SPIKE|demo|difficulty|<world>|NORMAL` for the played
  world. No warning about `server-ip`, and no line that says somebody was made an operator.
- **Result:** Not run

### NS-02 A join gives a companion and no rights

- **Steps:** Join. Read the chat. Type `/time set day`, then `/gamemode creative`.
- **Expected:** Ranger appears beside you with empty hands, no armour and an empty pack, and none comes later (no
  bread). The welcome is text 1 below. Both commands are refused by the game, as for any player.
- **Result:** Not run

### NS-03 The world stays as it was

- **Steps:** Stay out through a night near Ranger, in survival.
- **Expected:** Monsters come. The difficulty is still `normal` (the operator, or the console, types `/difficulty`).
- **Result:** Not run

### NS-04 A fight

- **Steps:** In that night let a zombie and a skeleton come near.
- **Expected:** They go for Ranger too. Ranger fights back with sword and shield.
- **Result:** Not run

### NS-05 A death

- **Steps:** Let Ranger be killed. Wait at your bed.
- **Expected:** You are told where and when they come back. They come back with their pack, and no second kit.
- **Result:** Not run

### NS-06 Hunger runs down

- **Steps:** Walk, sprint and fight with Ranger for 15 minutes. Type `/companion hunger` now and then.
- **Expected:** Food goes down, Ranger eats from the pack, and heals when fed.
- **Result:** Not run

### NS-07 Test commands are refused

- **Steps:** Type `/companion pose sneaking`, `swing`, `hunger 20`, `hunger give golden_apple 64`, `kit`, `fresh`,
  `mob zombie`.
- **Expected:** Each is refused with one line (texts 2 and 3 below; the demo's own for the last three). Ranger, their
  pack, their hunger and the difficulty are as before.
- **Result:** Not run

### NS-08 Tab completion offers what you may use

- **Steps:** Type `/companion ` and press Tab; then `/companion hunger ` and Tab.
- **Expected:** No `kit`, `fresh`, `mob`, `swing` or `pose`; nothing after `hunger`.
- **Result:** Not run

### NS-09 An operator can

- **Steps:** From the console `op <player>`. Type `/companion pose sneaking`, then `/companion hunger 10`. Then `deop
  <player>`.
- **Expected:** Both work. After `deop` both are refused again.
- **Result:** Not run

### NS-10 The way in for the AI

- **Steps:** Start Claude Code on the server's machine with the plugin of `ai/claude-code`, and give Ranger an order
  through it.
- **Expected:** As in [the orders plan](manualTest_aiLoopOrders.md): Ranger does it.
- **Result:** Not run

### NS-11 The pack over a stop

- **Steps:** Put a named item in Ranger's pack, stop the server while you are online, start it, join.
- **Expected:** The item is there once. No kit. Nothing in the world was made peaceful by the start.
- **Result:** Not run

## New texts (Proposed)

What a player or a server owner reads that the demo does not have. Each waits for the project owner's word.

1. The welcome and the help, the demo's without its test commands and its peaceful world: "Ranger is your companion.
   /companion follow | hold | come | skin <own, built-in or player name> | pack | trade | backlog | resume | drop | ask
   <words>. Right-click the companion for their pack, sneak and right-click to ask them to make something. They follow
   on foot; come fetches them when they cannot keep up. A new order is weighed against the job in hand: follow and hold
   set the job aside, backlog lists what waits, resume sends them back, drop forgets it. Also: craft <item> [count] |
   gather <wood|crops> [count] | hunger | smelt <item> [count]."
2. "Only an operator can use /companion pose: it is a test command." The same for `swing`.
3. "Only an operator can set hunger or give food: it is a test command."
4. In the server's log: "SPIKE|normal start: no difficulty was set and joining makes nobody an operator".
5. In the server's log, for a flag with a wrong value: "SPIKE|not started: -Dhallonia.spike.mode was "x". Leave it out
   for the normal start; "demo" is for the project's own test servers. Nothing in any world was touched."
6. In `/version` and `/help`: "Gives each player who joins a companion. A prerelease, through the public Paper API
   only." and "Orders and looks for your companion.", with a usage line that names no test command. The demo shows
   these too: a plugin has one descriptor.
