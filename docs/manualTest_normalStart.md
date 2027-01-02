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

**Run 2, 2026-12-30, in a copy of a played world, as this plan asks: 11 pass, 1 inconclusive (NS-06), 0 failed, 0 not
run, of 12.** No person has played it.

| Result | Run 2, in a copy of a played world (counts for the plan) | Run 1, in a new world (history) |
|---|---|---|
| Pass | 11 | 10 |
| Inconclusive | 1 (NS-06) | 1 (NS-06) |
| Failed | 0 | 0 |
| Not run | 0 | 1 (NS-10) |
| **Total** | **12** | **12** |

**Run 2.** Played by an AI agent on the owner's word; no person has played it. Build: `main` at 930f2a5c, version
0.1.0, `hallonia.jar` with SHA-256 `365f7165b3da7b8e7b70a56a9805f1a99b1368de7015216e37af777f22e5a763`. Paper 26.3
build 273, an unmodded client, a direct connection on the same machine, and Hallonia alone, with no demo flag and no
config on the first start. The world was a copy of a world that was played in earlier test sessions. What the console
staged: the player came in in creative mode (the cause was not looked into) and was set to survival; the sword,
shield, bed and spawn, the mobs moved near and the damage of NS-04 and NS-05; the oak, axe and sapling of NS-10, where
the player was also moved eight blocks out and back by console, since the tool cannot walk; and the player's operator
right in NS-09 only. In NS-10 the AI was Claude Code 2.1.358 with the plugin of `ai/claude-code`, as the
orchestrator's record has it. NS-06 stays open because the tool cannot hold a key, so the player could not sprint for
15 minutes; the headless checks `hunger_arithmetic`, `hunger_walk_is_free`, `hunger_sprint_drain`,
`hunger_no_sprint_when_low`, `hunger_strike_cost`, `hunger_eats_bread` and `hunger_heals_when_fed` cover the rules of
hunger. Whether this jar is the one of the release is not stated: the release is still a draft.

**Run 1, 2026-12-30, history.** Played by an AI agent on the owner's word, in a new natural survival world and not a
copy of a played world, with `main` at 949ebda8, version 0.0.1 and Paper 26.3 build 273. It does not count for the
plan. No AI app was attached then, so NS-10 was not run. The server's console staged equipment, the time, positions,
a bed spawn, mobs and damage; the player was an operator only in NS-09.

Each case below shows its run 2 result first, then run 1.

## Cases

"The server's log" is its own output. In every case but NS-09 the player is no operator: `/op` was never used on them.

### NS-01 The start says what it is

- **Steps:** Start the server. Read its log.
- **Expected:** `HALLONIA|normal start: ...`, then the ready line; `HALLONIA|demo|difficulty|<world>|NORMAL` for the
  played world. No warning about `server-ip`, and no line that says somebody was made an operator.
- **Result, run 2:** Pass. Build line 0.1.0+930f2a5; the normal-start line, the ready line, and `NORMAL` for the
  played world. No `server-ip` warning, no operator right given. The Nether and the End each said EASY.
- **Result, run 1:** Pass. The log had the normal-start line, the ready line and the difficulty line of the world, `NORMAL`. No `server-ip` warning, no operator right given.

### NS-02 A join gives a companion and no rights

- **Steps:** Join. Read the chat. Type `/time set day`, then `/gamemode creative`.
- **Expected:** Ranger appears beside you with empty hands, no armour and an empty pack, and none comes later (no
  bread). The welcome is text 1 below. Both commands are refused by the game, as for any player.
- **Result, run 2:** Pass. The player came in in creative mode (the cause was not looked into) and was set to survival
  from the console afterwards. One Ranger with empty hands, no armour and an empty pack; the welcome listed the
  ordinary orders; no kit or bread came later. Both commands were refused. Not compared: the whole world and the
  player's earlier state.
- **Result, run 1:** Pass. Ranger appeared beside the player with empty hands, no armour and an empty pack, and none came later. Both commands were refused by the game.

### NS-03 The world stays as it was

- **Steps:** Stay out through a night near Ranger, in survival.
- **Expected:** Monsters come. The difficulty is still `normal` (the operator, or the console, types `/difficulty`).
- **Result, run 2:** Pass. Outside from daylight to dawn; 18 zombies, 10 skeletons and 11 creepers were in the world
  before any fight was staged, the nearest zombie and skeleton sampled were about 80 blocks away. The difficulty
  stayed `normal`. The player's resistance and night vision were on during the night. Nothing here says how often
  monsters spawn near the player.
- **Result, run 1:** Pass, with a limit. The difficulty stayed `normal` through a night, and monsters were there. Some were moved into view or summoned from the console, so this says nothing about how often they spawn.

### NS-04 A fight

- **Steps:** In that night let a zombie and a skeleton come near.
- **Expected:** They go for Ranger too. Ranger fights back with sword and shield.
- **Result, run 2:** Pass, with staging. The console gave the player an iron sword and shield, which were handed to
  Ranger by hand, and moved an existing zombie and skeleton near (nothing summoned). A target check showed both had
  Ranger as their target. Ranger closed in, fought with the sword and held the shield; a skeleton was struck twice and
  Ranger took 4 damage. Nothing is claimed about damage blocked.
- **Result, run 1:** Pass, with the weapons put in by the console, since Ranger starts with none. Ranger went to a zombie and a skeleton, swung the sword and raised the shield; both mobs had Ranger as their target. Nothing is claimed about how much the shield took.

### NS-05 A death

- **Steps:** Let Ranger be killed. Wait at your bed.
- **Expected:** You are told where and when they come back. They come back with their pack, and no second kit.
- **Result, run 2:** Pass, with staging. The console placed a bed, set the spawn there, and gave one named paper and
  12 bread, which were put in the pack by hand; 2 bread were eaten before the death. The death was made from the
  console with a natural zombie as its source. Ranger was gone at 20:48:41; the chat named the bed, five seconds and
  the monster condition; at 20:48:46 Ranger was back on the bed with sword, shield, the paper and 10 bread. No new
  kit.
- **Result, run 1:** Pass. The death was made from the console, with a zombie as the source. Ranger was told to come back at the bed in 5 seconds; they returned there with their pack and no second kit.

### NS-06 Hunger runs down

- **Steps:** Walk, sprint and fight with Ranger for 15 minutes. Type `/companion hunger` now and then.
- **Expected:** Food goes down, Ranger eats from the pack, and heals when fed.
- **Result, run 2:** Inconclusive, as in run 1. The desktop-control tool sends a key press and its release together;
  it cannot hold a key. With Sprint on Toggle and Auto-Jump on, six key combinations gave no sustained movement, so
  the 15 minutes of sprinting, walking and fighting could not be played. Healing was seen in the fights of NS-04 and
  NS-05 and food fell to 19; in this case itself no eating was seen. That is not the plan's test. This is a limit of
  the test input, not evidence of a hunger defect. The headless checks `hunger_arithmetic`, `hunger_walk_is_free`,
  `hunger_sprint_drain`, `hunger_no_sprint_when_low`, `hunger_strike_cost`, `hunger_eats_bread` and
  `hunger_heals_when_fed` cover the rules of hunger (see the [results](../spikes/body-paper/README.md#results)).
- **Result, run 1:** Inconclusive. Food went down, Ranger ate from the pack and healed, over about 16 minutes with fights and walks. The player did not sprint on their own for the 15 minutes: the keyboard did not give steady movement, and the player was moved from the console. Ranger also ate rotten flesh. Not claimed: that the plan was followed as written.

### NS-07 Test commands are refused

- **Steps:** Type `/companion pose sneaking`, `swing`, `hunger 20`, `hunger give golden_apple 64`, `kit`, `fresh`,
  `mob zombie`.
- **Expected:** Each is refused with one line (texts 2 and 3 below; the demo's own for `fresh` and `mob`). Ranger, their
  pack, their hunger and the difficulty are as before.
- **Result, run 2:** Pass. Each of the seven commands gave one refusal, the kit one saying that only an operator can
  give it. The pack stayed empty; food 20, saturation 5, exhaustion 0 and health 20 before and after; difficulty
  `normal`.
- **Result, run 1:** Pass for the refusals: each of the seven gave one line and changed nothing. One line was wrong: for `kit` it said "Only an operator can give Ranger the kit again ... You have it once, with your first companion", though no kit had come. A new wording for the normal start is under "The new texts", 3.

### NS-08 Tab completion offers what you may use

- **Steps:** Type `/companion ` and press Tab; then `/companion hunger ` and Tab.
- **Expected:** No `kit`, `fresh`, `mob`, `swing` or `pose`; nothing after `hunger`.
- **Result, run 2:** Pass. Tab filled `ask`, and scrolling through the list reached `trade`; no test word was offered,
  and nothing followed `hunger` and a space.
- **Result, run 1:** Pass. Neither list offered a test word; nothing followed `hunger`.

### NS-09 An operator can

- **Steps:** From the console `op <player>`. Type `/companion pose sneaking`, then `/companion hunger 10`. Then `deop
  <player>`.
- **Expected:** Both work. After `deop` both are refused again.
- **Result, run 2:** Pass. As an operator, Ranger crouched and food became 10; the same two commands were refused
  straight after the player was deopped. One player online; operators 0, then 1, then 0.
- **Result, run 1:** Pass. As an operator, `pose sneaking` and `hunger 10` worked; after `deop` both were refused again.

### NS-10 The way in for the AI

- **Steps:** Start Claude Code on the server's machine with the plugin of `ai/claude-code`, and give Ranger an order
  through it.
- **Expected:** As in [the orders plan](manualTest_aiLoopOrders.md): Ranger does it.
- **Result, run 2:** Pass, with staging. The AI was Claude Code with the plugin of `ai/claude-code`. The
  orchestrator's record: it ran Claude Code 2.1.358 with that plugin, and its record shows three requests received and
  the orders hold, follow and gather (wood, 4), each answered by the game. The AI port was switched on by the two-line
  opt-in in the plugin's config while the server was stopped. Three orders were given through `ask`: stay here (held),
  come with me (followed), fetch four logs (four logs in the pack and a sapling back at the foot). The first two gave
  no chat line; the third gave the start and the end lines. The console staged an oak of four logs on grass, an iron
  axe and one sapling, and moved the player eight blocks out and back for each distance probe, since the tool cannot
  walk.
- **Result, run 1:** Not run: no AI app was attached in this run.

### NS-11 The pack over a stop

- **Steps:** Put a named item in Ranger's pack, stop the server while you are online, start it, join.
- **Expected:** The item is there once. No kit. Nothing in the world was made peaceful by the start.
- **Result, run 2:** Pass. The server was stopped with the player online. After the rejoin the named paper was there
  once, with the same 10 bread, sword and shield. No kit. The difficulty was still `normal`.
- **Result, run 1:** Pass. The item named in the pack was there once after the stop and start, no kit came, and the difficulty was as before.

### NS-12 The AI port is off until it is switched on

- **Steps:** With no `config.yml`, start the server and read its log. Join and type `/companion ask build a house`. On
  the server's machine list what listens on port 25580 (`netstat -an`). Then stop the server, put `ai-loop:` and
  `  enabled: true` in `plugins/Hallonia/config.yml`, start again and list the ports again.
- **Expected:** The first start logs text 7 and nothing listens on 25580; `ask` answers "No AI is attached to Ranger."
  at once. After the switch the log says `HALLONIA|ai-loop|listening|127.0.0.1:25580` and the port is listed.
- **Result, run 2:** Pass. With no config, `ask` answered "No AI is attached to Ranger." and only the game's port was
  listening. With the opt-in, the AI port listened on IPv4 loopback as well; compared with `netstat -an` before and
  after.
- **Result, run 1:** Pass. With no `config.yml`, `ask` answered "No AI is attached to Ranger." at once and nothing listened on 25580. With `enabled: true` the log said `HALLONIA|ai-loop|listening|127.0.0.1:25580` and the port was listed; it was switched off again after.

## New texts (Proposed)

What a player or a server owner reads that the demo does not have. Each waits for the project owner's word.

1. The welcome and the help, the demo's without its test commands and its peaceful world: "Ranger is your companion.
   /companion follow | hold | come | skin <own, built-in or player name> | pack | trade | backlog | resume | drop | ask
   <words> | book. Right-click the companion for their pack, sneak and right-click to ask them to make something. They follow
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
