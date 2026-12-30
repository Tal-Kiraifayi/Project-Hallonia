# Manual test plan: the normal start

What a person checks of the Paper plugin as a server owner installs it: started with no flag, on a server with
monsters. The design is [normal-start.md](design/normal-start.md).

- **Covers:** what a join, the chat, the commands and a night with monsters are like for a player who is no operator,
  and what an operator can still do.
- **Test rig:** `hallonia.jar` in `plugins`, no `hallonia.spike` flag on the command line, a copy of a
  played world on `normal`, an unmodded client of the same Minecraft version. The companion is called "Ranger".
- **Does not cover:** that the start by itself sets no difficulty and makes nobody an operator, which
  `./gradlew normalStartCheck` shows with nobody online, or anything the
  [headless checks](../spikes/body-paper/README.md#results) prove.
- **Naming:** `docs/manualTest_<testname>.md`; this one is `normalStart`.

## Where it stands

**In a copy of a played world, as this plan asks: 0 of 12 run.** Run 1 was made in a new world, so its results are
observations and do not count as passes of the plan:

| Result | Cases in the plan's test rig | Observed in run 1, in a new world |
|---|---|---|
| Pass | 0 | 10 |
| Inconclusive | 0 | 1 (NS-06) |
| Not run | 12 | 1 (NS-10) |
| **Total** | **12** | **12** |

The "Result" line of each case below is what run 1 showed.

**Run 1, 2026-12-30.** Played by an AI agent on the owner's word; no person has played it. Build: `main` at 949ebda8,
`hallonia.jar` with SHA-256 `f7e88da82c8bda12c7ac283bd51ad77b38ff396f68f111637cb451a66e82b076`, whose log line was
`HALLONIA|build|0.0.1+949ebda`. Paper 26.3 build 273, an unmodded client, a direct connection on the same machine.
What differs from the test rig above: a new natural survival world, not a copy of a played world, so nothing here
says anything about putting the plugin into a world that has been played. The server's console did part of the work:
it staged equipment, the time, the player's position, a bed spawn, mobs and damage. The player's resistance kept
them from dying, and night vision was on for parts of the night. The player was an operator only in NS-09. The jar
is not the one of the release: its version is 0.0.1, and the release's is a later one.

## Cases

"The server's log" is its own output. In every case but NS-09 the player is no operator: `/op` was never used on them.

### NS-01 The start says what it is

- **Steps:** Start the server. Read its log.
- **Expected:** `HALLONIA|normal start: ...`, then the ready line; `HALLONIA|demo|difficulty|<world>|NORMAL` for the
  played world. No warning about `server-ip`, and no line that says somebody was made an operator.
- **Result:** Pass. The log had the normal-start line, the ready line and the difficulty line of the world, `NORMAL`. No `server-ip` warning, no operator right given.

### NS-02 A join gives a companion and no rights

- **Steps:** Join. Read the chat. Type `/time set day`, then `/gamemode creative`.
- **Expected:** Ranger appears beside you with empty hands, no armour and an empty pack, and none comes later (no
  bread). The welcome is text 1 below. Both commands are refused by the game, as for any player.
- **Result:** Pass. Ranger appeared beside the player with empty hands, no armour and an empty pack, and none came later. Both commands were refused by the game.

### NS-03 The world stays as it was

- **Steps:** Stay out through a night near Ranger, in survival.
- **Expected:** Monsters come. The difficulty is still `normal` (the operator, or the console, types `/difficulty`).
- **Result:** Pass, with a limit. The difficulty stayed `normal` through a night, and monsters were there. Some were moved into view or summoned from the console, so this says nothing about how often they spawn.

### NS-04 A fight

- **Steps:** In that night let a zombie and a skeleton come near.
- **Expected:** They go for Ranger too. Ranger fights back with sword and shield.
- **Result:** Pass, with the weapons put in by the console, since Ranger starts with none. Ranger went to a zombie and a skeleton, swung the sword and raised the shield; both mobs had Ranger as their target. Nothing is claimed about how much the shield took.

### NS-05 A death

- **Steps:** Let Ranger be killed. Wait at your bed.
- **Expected:** You are told where and when they come back. They come back with their pack, and no second kit.
- **Result:** Pass. The death was made from the console, with a zombie as the source. Ranger was told to come back at the bed in 5 seconds; they returned there with their pack and no second kit.

### NS-06 Hunger runs down

- **Steps:** Walk, sprint and fight with Ranger for 15 minutes. Type `/companion hunger` now and then.
- **Expected:** Food goes down, Ranger eats from the pack, and heals when fed.
- **Result:** Inconclusive. Food went down, Ranger ate from the pack and healed, over about 16 minutes with fights and walks. The player did not sprint on their own for the 15 minutes: the keyboard did not give steady movement, and the player was moved from the console. Ranger also ate rotten flesh. Not claimed: that the plan was followed as written.

### NS-07 Test commands are refused

- **Steps:** Type `/companion pose sneaking`, `swing`, `hunger 20`, `hunger give golden_apple 64`, `kit`, `fresh`,
  `mob zombie`.
- **Expected:** Each is refused with one line (texts 2 and 3 below; the demo's own for `fresh` and `mob`). Ranger, their
  pack, their hunger and the difficulty are as before.
- **Result:** Pass for the refusals: each of the seven gave one line and changed nothing. One line was wrong: for `kit` it said "Only an operator can give Ranger the kit again ... You have it once, with your first companion", though no kit had come. A new wording for the normal start is under "The new texts", 3.

### NS-08 Tab completion offers what you may use

- **Steps:** Type `/companion ` and press Tab; then `/companion hunger ` and Tab.
- **Expected:** No `kit`, `fresh`, `mob`, `swing` or `pose`; nothing after `hunger`.
- **Result:** Pass. Neither list offered a test word; nothing followed `hunger`.

### NS-09 An operator can

- **Steps:** From the console `op <player>`. Type `/companion pose sneaking`, then `/companion hunger 10`. Then `deop
  <player>`.
- **Expected:** Both work. After `deop` both are refused again.
- **Result:** Pass. As an operator, `pose sneaking` and `hunger 10` worked; after `deop` both were refused again.

### NS-10 The way in for the AI

- **Steps:** Start Claude Code on the server's machine with the plugin of `ai/claude-code`, and give Ranger an order
  through it.
- **Expected:** As in [the orders plan](manualTest_aiLoopOrders.md): Ranger does it.
- **Result:** Not run: no AI app was attached in this run.

### NS-11 The pack over a stop

- **Steps:** Put a named item in Ranger's pack, stop the server while you are online, start it, join.
- **Expected:** The item is there once. No kit. Nothing in the world was made peaceful by the start.
- **Result:** Pass. The item named in the pack was there once after the stop and start, no kit came, and the difficulty was as before.

### NS-12 The AI port is off until it is switched on

- **Steps:** With no `config.yml`, start the server and read its log. Join and type `/companion ask build a house`. On
  the server's machine list what listens on port 25580 (`netstat -an`). Then stop the server, put `ai-loop:` and
  `  enabled: true` in `plugins/Hallonia/config.yml`, start again and list the ports again.
- **Expected:** The first start logs text 7 and nothing listens on 25580; `ask` answers "No AI is attached to Ranger."
  at once. After the switch the log says `HALLONIA|ai-loop|listening|127.0.0.1:25580` and the port is listed.
- **Result:** Pass. With no `config.yml`, `ask` answered "No AI is attached to Ranger." at once and nothing listened on 25580. With `enabled: true` the log said `HALLONIA|ai-loop|listening|127.0.0.1:25580` and the port was listed; it was switched off again after.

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
   For `kit` in a normal start (confirmed by the owner, 2026-12-30: "Use it"): "Only an operator can give Ranger a kit: it is
   a test command." The demo keeps "Only an operator can give Ranger the kit again: it is a test command. You have
   it once, with your first companion.", which is false in a normal start, where no kit comes.
4. In the server's log: "HALLONIA|normal start: no difficulty was set and joining makes nobody an operator".
5. In the server's log, for a flag with a wrong value: "HALLONIA|not started: -Dhallonia.spike.mode was "x". Leave it
   out for the normal start; "demo" is for the project's own test servers. Nothing in any world was touched."
6. In `/version` and `/help`: "Gives each player who joins a companion. A prerelease, through the public Paper API
   only." and "Orders and looks for your companion.", with a usage line that names no test command. The demo shows
   these too: a plugin has one descriptor.
7. In the server's log, with no `ai-loop.enabled` setting or a wrong one: "HALLONIA|ai-loop|off|ai-loop.enabled is
   false; port 25580 not opened. To switch it on, put "enabled: true" under "ai-loop:" in the plugin's config.yml".
8. In the server's log, when an earlier test build's folder is moved: "HALLONIA|data folder|the settings and records of
   an earlier build are now in the folder Hallonia (before: HalloniaBodySpike)", or, when it cannot be: "HALLONIA|data
   folder|the folder HalloniaBodySpike of an earlier build is left as it is: <reason>" or "... is left as it is: the
   folder Hallonia is there already".
9. In the server's log, when the earlier test build is installed beside this plugin: "HALLONIA|not started: the earlier
   test build HalloniaBodySpike is installed beside this plugin and would handle the same players. Delete
   hallonia-body-spike.jar from the plugins folder and start the server again. Nothing in any world was touched."
10. To a player who types `/companion ask <words>` with the AI port off, the line that exists: "No AI is attached to
   Ranger." (no new sentence).
