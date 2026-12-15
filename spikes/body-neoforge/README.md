# Spike: companion body on NeoForge

Throwaway code. It answers one question: can a vanilla mannequin do what a Hallonia companion needs, on a real server, without changing game classes?

- **Run on:** Minecraft 26.3, NeoForge 26.3.0.119, headless dedicated server, 2026-12-04. That is the Minecraft version the [Paper spike](../body-paper/README.md) runs on.
- **Run again on 2026-12-08** at `5d8cbce`, one full run, AS EXPECTED: "35 checks: 32 passed, 3 failed; 2 known gaps, 2 accepted either way". `vex_hunt_goal` failed and `blaze_hunt_goal` passed, both accepted either way.
- **Thirty runs on 2026-12-08** at `3a531ba`, after the hunt checks were taken off chance (see [Mob targeting](#mob-targeting)): every one AS EXPECTED, "35 checks: 33 passed, 2 failed; 2 known gaps, 0 accepted either way". Every check gave the same result in all 30. The vex's first charge came between tick 1 and tick 280. In 4 runs (7, 11, 16 and 18) the blaze passed on its launch with no fireball landing by tick 400.
- **Thirty more runs on 2026-12-08** at `cc906e2`, after each hunt scene was given to its check and every join from the first check tick was passed on: every one AS EXPECTED, "35 checks: 33 passed, 2 failed; 2 known gaps, 0 accepted either way". Every check gave the same result in all 30. The vex's first charge came between tick 1 and tick 238; in run 19 it charged at tick 14 and no blow landed by tick 400. In 2 runs (2 and 22) the blaze passed on its launch with no fireball landing.
- **Five runs on 2026-12-12** at `f8ac186`, after `piglin_brute_angry_at_memory` came (it failed first on a broken copy, with no anger memory set): every one AS EXPECTED, "36 checks: 34 passed, 2 failed; 2 known gaps, 0 accepted either way". Every check gave the same result in all five. These are the NeoForge verdicts in the special-mob [results](../../docs/epic-0-server-cost-and-mobs-results.md).
- **First run on 26.1.2** (NeoForge 26.1.2.126, 2026-12-02), because that build was already in the local Gradle cache. The move to 26.3 changed no result: the same 33 of 35 checks pass, and every number in the details of the walking, jumping, knockback, damage and armour checks is the same. What the code needed for 26.3 is listed under [Moving to 26.3](#moving-to-263).
- **Not covered:** anything a person has to see (leg animation, arm swing, skin, inventory screen). The "velocity" checks emulate Paper's only public movement route on NeoForge; the [Paper spike](../body-paper/README.md) repeats them through the real Paper API.

## How to run

1. Create `run/server.properties` with these lines: `level-type=minecraft\:flat`, `server-port=25599`, `server-ip=127.0.0.1`, `online-mode=true`, `pause-when-empty-seconds=0`. The `run/` folder is not in git, because the server writes a generated secret into that file.
2. Accept the Minecraft EULA for this local server: put `eula=true` in `run/eula.txt`.
3. Create `build/moddev/minecraft_assets.properties` with two lines, `assets_root=<path to .minecraft/assets>` and `asset_index=34`, the asset index Minecraft 26.3 names (`assetIndex.id` in the game's version file, `versions/26.3/26.3.json`). A server never reads it, but the run task wants the file. The task that normally writes it needs Java 21.
4. Run `./gradlew headlessChecks -x downloadAssets`.

That starts the server, which runs the checks, and then judges the run. It ends with `AS EXPECTED` and exit status 0 only if the results match [expected-results.tsv](expected-results.tsv): every check passes except the known gaps listed there, the known gaps still fail, and 58 checks ran. `./gradlew runChecks -x downloadAssets` runs the same checks without the verdict.

**The mod does nothing until it is told which mode**, as the Paper spike: it reads the system property `hallonia.spike.mode` once, as it loads. `checks` runs the checks and stops the server; `demo` is the play start; anything else, or nothing, does nothing and logs `SPIKE|not started` with the reason, so the checks, which build their arenas in the overworld and stop the server, never run unasked. Which task sets which:

| Task | Mode | What it starts |
|---|---|---|
| `headlessChecks` | `checks` | The run `checks` (task `runChecks`), in `run/`, then the verdict |
| `startFromBuiltJar` | `checks` | The run `serverWithBuiltJar`, in `run-from-jar/`, then the verdict |
| `runServer` | `demo` | The play start, in `run/`: no check, no arena, no difficulty change, no forced chunk, and it does not stop on its own: type `stop` in its console. It registers only the rule that keeps a companion's body out of a level unless the mod made it (see [The mod's adapters](#the-mods-adapters)); nothing makes a companion yet, so a player who joins gets none. It logs `SPIKE\|demo\|started: registered only the companion body's entry rule; nothing makes a companion yet` |
| `runServerModOff -PmodOffWorld=<name>` | none | The run `serverModOff`: the same start in `run/` with the mode property absent, in the world named (a plain name of letters, digits, `.`, `_` or `-`; the build refuses any other). The mod does nothing and logs `SPIKE\|not started`; type `stop` in its console. [The conversion's proof](#the-conversions-proof) starts its NeoForge server by this run alone |

The server binds to `127.0.0.1:25599`, runs every check at once in its own roofed arena, writes `run/spike-results.tsv`, logs `SPIKE|...` lines and stops itself. One run takes about 30 seconds.

**In a second checkout** (a git worktree), steps 1 and 2 are replaced by `bash copy-run.sh <a run folder that already works> <port>`, the twin of Paper's [copy-server.sh](../body-paper/copy-server.sh). Give every copy its own port, from 1024 to 65535.
- **Copied:** the EULA file as it is (the script accepts nothing on anyone's behalf), `config` and `defaultconfigs`, and the settings file, written filtered: the generated management secret left out, the given port and the level `world`. The copy binds to that port instead of 25599.
- **Not copied:** the world, `mods` (the spike's mod is loaded from the build), logs, results and the lists of players.
- **Refused, naming the key and never its value:** a source with a remote console, query or management server switched on (`true` in any case), or with a remote-console password, keystore or keystore password set, or with no EULA or settings file. Keys are read as the game reads them, with `=`, `:` or a space between key and value. A refused or failed copy leaves nothing behind; the copy is moved into place only when it is complete.
- **Marked** as a check server with an empty `.hallonia-check-server`, as Paper's script marks its copies ([check_server.py](../body-paper/check_server.py)), so the conversion's proof may write in it. The start from the built jar's own folder, made by the same script, is marked too. A step towards known issue TD-25, which it does not close.
- **Still needed in each checkout:** step 3, the assets file.
- **Tested** with Paper's script by [test_copy_scripts.py](../body-paper/test_copy_scripts.py), which CI runs.

## Converting a copy of a world Paper opened

A world a Paper 26.3 server has opened does not start on this server as it is (known issue LIM-10): Paper keeps the overworld's world-level saved data in that dimension's own data folder, and the game reads it from the world's. [paper_world_to_vanilla.py](paper_world_to_vanilla.py) makes, in a new folder, a copy that does start here. Tested on Minecraft 26.3 only; it refuses a world of any other version.

**The check that starts this server on a converted copy and reads the values back is `prove_paper_world_conversion`** ([the conversion's proof](#the-conversions-proof)). Each "Tested" below about what this server reads from a converted copy names it; "Tested by hand" marks what rests on runs made by hand on 26.3 before it.

### Use

Stop the Paper server first, as Paper's guide says. Then, with Python 3 and nothing else installed:

    python paper_world_to_vanilla.py <source world folder> <target world folder>

The source is only read; the target must not exist. The tool copies the whole source into a temporary folder beside the target (`.paper-world-to-vanilla.partial`), moves six files in that copy from `dimensions/minecraft/overworld/data/minecraft/` to `data/minecraft/`, writes a marker at its root and moves it into place only when every step has gone through. A failure at any step removes the temporary folder and leaves no target. Just before that final move it checks again that the target does not exist. Limit: on POSIX, an empty folder another process makes there between that look and the move is replaced (TD-32). To start the result here, put it in the server's folder under the world name the server starts with.

**Cost:** the source is hashed twice (SHA-256 of every file, before and after) and copied once, so the run reads the world three times and writes it once: minutes for a large world (Estimate; not timed).

**It never writes its source, and shows that each time.** Before the copy it lists the source (every folder, empty ones included, and every file: relative path, size and SHA-256) and lists it again after the moves, before the final move into place. If the two differ, it removes what it made and says how many entries differ, never their names. If they are equal, it prints "source unchanged" with the count. That covers names, sizes and contents, not times or attributes.

**It cannot know where its source came from.** That the source is a copy made for it, and not a world a server uses, is the operator's part. What the tool holds to: it never writes its source, it works on 26.3 only, and it refuses a source a server holds open.

The marker, `.hallonia-converted`, says which tool made the copy, its version and the date; no path and no world name. Do not open a converted copy with a Paper server again; the tool refuses a source with the marker.

### The six files moved

| File | From | If one is already at the world level |
|---|---|---|
| `game_rules.dat` | Paper's guide | Refused |
| `scheduled_events.dat` | Paper's guide | Refused |
| `wandering_trader.dat` | Paper's guide | Refused |
| `weather.dat` | Paper's guide | Refused |
| `world_gen_settings.dat` | Paper's guide | Refused |
| `world_clocks.dat` | This project's addition | Replaced, and the report says "replaced the world-level file" with its size |

The first five, in its order, are Paper's administration guide's ("Migrating from Paper", "To Vanilla" and "To Fabric/Forge"), which moves them in place where this tool copies. **The guide does not list `world_clocks.dat`.** Paper keeps the overworld's clock (the day time and its pause) there and writes a world-level file of its own beside it, all zero and not paused. Tested on 26.3: with it, the clock and its pause carry over (Tested, `prove_paper_world_conversion`); without it the overworld's clock starts from 0 and runs, not paused (Tested by hand; a proof run with it left off read 10, then 112 tick(s) five seconds later). A listed file the source does not have is reported as "not in the source" and is no error: Paper wrote no `wandering_trader.dat` in either of those worlds. No judged value shows that scheduled events or the wandering trader carry; they are on the list by the guide's word (Read).

### Refusals

Each is one line, and comes before anything is written: the source is not a folder; the target is the source, inside it, or holds it (paths resolved, case folded on Windows); the target exists (a link counts, even one that points nowhere); the source carries the marker; the source has no `level.dat`; a symbolic link or junction anywhere in the source; a server holds the source's `session.lock`; `session.lock` exists and cannot be opened for reading (a permissions problem, worded as such); `level.dat` cannot be read, or its data version is not 5023 (26.3's); no `world_gen_settings.dat` in the overworld's data folder (not Paper's layout); a listed file other than `world_clocks.dat` already at the world level; a temporary folder left by an earlier run beside the target (delete it, after checking that nothing uses it); on Windows, a path in the target that would pass the 259-character limit. `level.dat` is read, never edited.

**The held lock.** The game holds `session.lock` while the world is open. The tool asks for a lock that conflicts with that one on a read-only handle and lets it go at once. Limits: on Linux the lock is advisory, so a process that does not lock is not seen; a lock file left in a copy made while a server ran is harmless, as only a live lock is seen; network file systems may not honour locks (Not verified). Only a refused lock counts as held; an error while letting go of the probe's own lock does not. Tested on Windows with a byte-range lock held by another process. Against a lock held by a Java program the way the game takes it, the probe was reported once to refuse on Windows; that run was not kept. Tested on Linux with a POSIX record lock held by another process; the checks workflow runs the test file on Linux. That the game's own lock on Linux is of that kind rests on the JDK's mapping (Read).

### What is not carried, and what stays

Printed after each conversion, each entry with its label, and for each file it names, whether the source had it:

| List | Entry | Label |
|---|---|---|
| Not carried | The difficulty: this server's own setting, which a dedicated server sets from its settings at every load; to match, set it in this server's settings by hand | Read; Tested by hand |
| Not carried | The nether's and the end's own game rules, weather and clocks: left in place and unchanged, not read from there | Tested by hand; Read |
| Not carried | Everything under each dimension's `data/paper/` (plugin data on the world, Paper's own spawn, game time and difficulty): left untouched | Tested by hand |
| Not carried | The "paper" data pack's entry: dropped on the first start, with one warning ("Missing data pack paper") | Tested, `prove_paper_world_conversion` |
| Not carried | Paper-only tags in chunks, entities and player files | Read |
| Not carried | Maps made on Paper | Not examined |
| Stays where it is and is read from there | Each dimension's border (the overworld's came over unmoved) | Tested for the overworld, `prove_paper_world_conversion`; the others Tested by hand |
| Stays where it is and is read from there | Raids, chunk tickets and the dragon fight (the files are still there after a start) | Read |
| Added by this server on the first start | `data/neoforge/session_attachments.dat`, each dimension's `data/neoforge/data_attachments.dat`, `syncedconfig/readme.txt`, and a default `data/minecraft/game_rules.dat` when there is none | Tested by hand |
| Changed by this server on the first start | `level.dat` (and `level.dat_old`), `data/minecraft/weather.dat` and `world_gen_settings.dat`, each dimension's `chunk_tickets.dat` and `world_border.dat`; nothing removed | Tested by hand |

The spawn and the game time stay in `level.dat`, which the tool copies as it is. **Tests:** [test_paper_world_to_vanilla.py](test_paper_world_to_vanilla.py), over small made-up folder trees. The checks workflow runs the test file on Linux; its Windows-only cases run only on a Windows machine.

**Platform note.** The tool's `@platform.paper` and `@platform.neoforge` pair, topic `world-data-layout`, is beside the moved list. The collector, [platform_notes.py](../platform_notes.py), scans only the Java sources, so the pair is not in its count; a test reads the pair with the collector's own parser.

### The conversion's proof

[prove_paper_world_conversion.py](prove_paper_world_conversion.py) makes one recorded run of the claim: a world set up on a Paper server, converted by the tool, has the same game rules, weather, day time, border and seed on this server.

    python prove_paper_world_conversion.py <java> <the Paper check server's jar> <folder for this run's output>

It needs a Paper check server made by `../body-paper/copy-server.sh` and this spike's `run/` made by `copy-run.sh`; it refuses either folder unless it is marked as a check server, and an output folder that exists. In a world of its own name, made by the Paper server with the plugin's mode property absent, it types into the console: `gamerule keep_inventory true`, `gamerule players_sleeping_percentage 37`, `weather thunder 1000000`, `time pause`, `time set 13000`, `worldborder set 4321`, `setworldspawn 100 70 -200`, `seed`, `save-all flush`, then `stop`. It converts that world with the tool into `run/`, starts this server on it by `runServerModOff` and reads back. It runs `gradlew` under bash: on Windows Git for Windows' bash, found beside `git` on PATH; Windows' own `bash.exe`, the launcher for WSL, is refused. Elsewhere, bash on PATH.

| Judged on this server | Expected answer |
|---|---|
| The two game rules | "Game rule keep_inventory is currently set to true", "Game rule players_sleeping_percentage is currently set to 37" |
| Thunder | The weather predicate with `thundering:true` "Test passed", with `false` "Test failed" |
| The day time | "Clock minecraft:overworld is at 13000 tick(s)" twice, five seconds apart, and `time pause` "Clock minecraft:overworld is already paused" |
| The border | "The world border is currently 4321 block(s) wide" |
| The seed | "Seed: [<n>]", the same number Paper gave (shown red by unit test only: with the generation settings left off, the server did not start) |
| The tool | "source unchanged" |
| Both logs | No line at WARN, ERROR or FATAL but those on the harness's allowed lists, each with its reason, taken from the starts made by hand on 26.3 before the proof; "Missing data pack paper" exactly once here |
| Both worlds' locks | Free after the stops (unit-tested only: never red in a real run) |
| Both exit statuses | 0: Paper's, the server's own; NeoForge's, the Gradle wrapper's that runs it. Read from the process the proof started once its stop command has ended it; a row of its own beside "ended by its stop command" |

Both servers must say `SPIKE|not started` before anything is read; a command line that would start either in checks mode is refused. Answers are read from each server's own output with colour codes stripped, never from a log file. The difficulty is asked and noted, never set here: it is this server's own setting. The spawn is stamped and read back with the location predicate at x 100 ("Test passed") and x 101 ("Test failed"), and recorded, not judged: nothing the tool does carries it (`level.dat` is copied as it is), so no fault of the tool could turn it red. Scheduled events and the wandering trader are on the tool's list by Paper's guide's word, and no value here proves them (Read).

The run prints one line per value and "proof: PASS" or "proof: FAIL". It removes its two worlds after a pass, and after a failure leaves them for reading and prints their name. If the clean-up after a pass fails or is interrupted, it looks in each folder and names where the world is still found, possibly partly removed; an interrupted clean-up writes "proof: FAIL" and its result first, then the interrupt goes on. The harness itself writes only its output folder and its own world in each folder; the servers it starts write their own files there (logs, caches, their lists), as any start does, and the `world` folder a first Paper start makes in a fresh check server is not the harness's (Not examined). It ends only the processes it started, with their children, and before it reports, it asks whether either world's lock is still held. Gradle's own daemon, which `gradlew` starts or reuses, is left running, as Gradle intends (Read). **Tests:** [test_prove_paper_world_conversion.py](test_prove_paper_world_conversion.py), against stand-in servers on a made-up world, which the checks workflow runs.

## Moving to 26.3

Done on 2026-12-04 by changing `neoforge.version` and fixing what no longer compiled. Read from the 26.3 game jar with `javap`.

| In 26.1.2 | In 26.3 | Where the spike uses it |
|---|---|---|
| `EntityType.ZOMBIE` and the other entity type constants | `EntityTypes.ZOMBIE`: the constants moved to a class of their own | Every spawn |
| `entity.hurtMarked = true` | `entity.needsSync = true` | Sending a velocity set by code |
| `living.knockback(strength, x, z)` | `living.knockback(strength, x, z, damageSource, damage)` | The knockback checks |
| `living.swing(hand)` | `living.swing(hand, SwingAnimation.DEFAULT, false)` | The swing check |
| `living.swinging` | `living.isSwinging()` | The swing check |
| Mod file: `versionRange = "[26.1,26.2)"` | `"[26.3,26.4)"` | The loader refuses the mod otherwise |

## The same check on both platforms

A check has the same id in both spikes where it proves the same claim by the same route, so the two `spike-results.tsv` files can be joined on it. Where the route differs, the claim differs, and the id says which route.

| This spike | Paper spike | Same claim? |
|---|---|---|
| `baseline_zombie_ignores`, the 14 `*_hunt_goal` checks, `zombie_set_target_only`, `enderman_set_target_only`, `piglin_angry_at_memory`, `piglin_brute_angry_at_memory`, `step_up_slab`, `jump_full_block`, `damage_and_retaliation`, `attack_damage_attribute`, `armour_reduces_damage` | The same ids | Yes: 24 ids |
| `walk_by_velocity` | `walk_stone` | The same route (velocity), the same 16.64 blocks. The names differ because this spike compares two routes and Paper walks three surfaces. |
| `walk_by_input` | none | The input route is not in Paper's public API |
| `walk_parity_ice`, `walk_parity_water` | `walk_ice`, `walk_water` | Here: the two routes cover the same distance. There: the distance by velocity (the same 14.68 and 7.35). |
| `knockback_input`, `knockback_velocity` | `knockback_while_walking` | Here both routes; there the velocity route only |
| `hoglin_attack_target_memory`, `breeze_attack_target_memory`, `creaking_attack_target_memory` | `hoglin_set_target_only`, `breeze_set_target_only`, `creaking_set_target_only` | No: this spike writes the brain's memory, which Paper's API cannot. The hoglin passes here and fails there. |
| `warden_attack_target` | `warden_anger` | No: different calls |
| `vanilla_brain_on_mannequin` | none | Needs game classes |
| `swing_and_sleep_pose` | `swing_pose_and_screens` | Partly: the Paper check also opens the pack and trade screens |
| `way_terrain_thin_shapes`, `way_terrain_under_a_low_floor` and the seven rule checks of `WayTerrainRuleChecks` (see [The way-finding's terrain](#the-way-findings-terrain)) | The same ids | Yes: 9 ids, the same scenes and the same expected values written in each check |
| `terrain_refuses_an_unloaded_chunk` | The same id | Yes, but for one step: Paper's check asks two steps across a corner beside a chunk not loaded, this one asks the first. The second asks room from where a body stands (`hasRoomFrom`), which only steering asks and this spike's terrain does not have. |
| `terrain_refuses_a_chunk_still_loading` | none | Mod only: Paper's API has no way to hold a chunk ticketed for full load and not yet full from a check. "Loaded" means the same on both: the full chunk is there now ([#241](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/241)) |
| `presence_keeps_a_body_made_as_its_chunk_becomes_full` | The same id | Yes: the same scene (a body made by the core's presence in the tick its far chunk is made full, then one tick of the presence on each of the next 20) and the same seven values, each written as a literal. Each platform's own chunk calls: here `setChunkForced`, there `getChunkAt` and a plugin chunk ticket. On Paper a body is valid in the tick it is made, so that check passes on Paper with nothing changed |
| `ground_chunk_loaded_only_when_full`, `ground_loads_a_chunk_when_asked`, `ground_terrain_by_dimension_name`, `owner_not_on_the_list_is_refused`, `session_tagged_mannequin_does_not_enter_unless_the_maker_added_it` and the four `mannequin_` checks (see [The mod's adapters](#the-mods-adapters)) | none | Mod only: they ask the mod's adapters directly. Paper's `WorldGround`, `PlayerOwner`, `MannequinBody` and `MannequinMaker` are asked through its demo's checks, never on their own |

The V2 behaviours (hunger, crafting and smelting, gathering) and the demo companion are on Paper only: 78 further checks there have no counterpart here yet, and nor has the Paper spike's `phantom_hunt_goal`, which needs a scene open to the sky that this spike does not have.

## Results

58 checks since `session_tagged_mannequin_does_not_enter_unless_the_maker_added_it` came with the mod's rule that keeps a companion's body out of a level unless the mod's maker added it; 57 since `presence_keeps_a_body_made_as_its_chunk_becomes_full` came with the mod's fix for a body made in the tick its chunk becomes full (issue #248, known issue HAL-DEF-15); 56 since the mod's adapters came with eight checks of their own (#209); 48 since `terrain_refuses_a_chunk_still_loading` came with the mod's loaded test made true only for a full chunk (issue #241); 47 since the mod's terrain was grown to the Paper spike's and the nine terrain checks came with it (issue #233); 38 since `core_way_finder_finds_a_route` and `terrain_refuses_an_unloaded_chunk` came with the shared core's first change (S0.4.4); the 36 before it: 34 passed in every one of the five runs of 2026-12-12; the 33 of them that were there then passed in every one of the thirty runs of 2026-12-08. The other two are mob types that cannot be made to attack. The eight special mobs of story S0.5.5, per platform: [results](../../docs/epic-0-server-cost-and-mobs-results.md).

### Mob targeting

Hunting mobs were given vanilla's own `NearestAttackableTargetGoal` for the mannequin class. Nothing else about the mob was changed.

**What a hunt check judges.** The claim is that the mob *attacks* an untouched mannequin, so "attacks" is judged as the attack made at the mannequin, not as the blow landing: where a projectile or a charge goes is the game's aim, and a check that waits for a hit rests on chance. The judge is the one the [Paper spike's](../body-paper/README.md) hunt checks use (`TargetingChecks.HuntGoal`): the attack made at the mannequin, or the mannequin hurt, whichever comes first. After an attack the check keeps watching for damage until tick 400, or 100 ticks after the attack if that is later, and its detail says whether a blow landed.
- **Skeleton, pillager, blaze and witch:** the attack is a projectile whose owner is the mob, launched while the mob's target is the mannequin: an arrow, an arrow, a small fireball, a splash potion. The check sees it through NeoForge's `EntityJoinLevelEvent`, which `Level#addFreshEntity` fires as the projectile enters the level. A blaze fires its small fireballs three to a volley (`Blaze.BlazeAttackGoal`: steps 2, 3 and 4 of a volley fire, and the fifth starts a 100-tick wait): about 60, 66 and 72 ticks after it has its target in sight, and again at about 238, 244 and 250, so at most six in 400 ticks, and all can miss. Every kept first-damage tick fits, 12 or 13 ticks after one of those shots. It failed 3 runs of 22 when a blow was asked for, and in the thirty runs it passed 4 times on its launch with no fireball landing.
- **Vex:** the attack is its charge (`Vex#isCharging`) while its target is the mannequin. In the arena as built, a vex's random moves can take it out through the floor or the roof, where it loses sight of the mannequin and its target: in 12 runs it left in 6 and never charged. So this check's scene is its own. The vex is bound to the mannequin's block (`Vex#setBoundOrigin`, which an evoker uses for each vex it summons), and every block its random move could pick outside the room is made solid. The game's `VexRandomMoveGoal` picks up to 7 blocks away in x and z and 5 in y, and takes any empty block. The vex flies through blocks. Its charge needs a free move control and the target in sight. Its limit for the first charge is the Paper check's, 2,000 ticks; every other hunt check has 400. A simulation of the game's rules, [estimates/vex-first-charge](estimates/vex-first-charge/VexSim.java), puts no charge by tick 400 at 0.0034 of runs, in a tail that halves about every 50 ticks. It reads light against the first 35 full runs of this scene: their median first charge was tick 86 against the simulation's 61, and 4 came after tick 200 against its 2. So no charge by tick 2,000 is put at about one run in 10^8 to one in 10^12: an estimate, not a proof. The file says what the simulation leaves out.
- **Silverfish:** the attack is the blow; its judge is unchanged. This check's floor is smooth stone. On the arena's stone floor the silverfish failed 3 runs of 34 ("never targeted"): with no target yet, the game's `SilverfishMergeWithStoneGoal` can turn a host block next to it into its infested form and remove it. The host blocks are those `Blocks` builds an `InfestedBlock` for (stone, cobblestone, four kinds of stone bricks, deepslate); smooth stone is not one of them. Still left to chance: the arena's open sides, 6 blocks from the silverfish, over which a silverfish that strolled off before it had its target would fall. In 35 full runs it had its target by tick 40 and stayed on the floor.
- **Every other hunt check:** the attack is the blow, as before.
- **Still left to chance in every hunt check:** the added target goal takes its target on a roll of 1 in 5, made about every other tick while the mannequin is in sight; from the roll alone, no target in 400 ticks is about 4 in 10^20. The runs show a longer tail than the roll alone gives: in 35 full runs the latest first target was tick 88, about a 1 in 20,000 chance for one check from the roll alone. Why is not known; no hunt check went untargeted in them.

| Check | Result | Detail from the last full run (run 30 of 2026-12-08) |
|---|---|---|
| `baseline_zombie_ignores` | PASS | Unaided, a zombie 5 blocks away never targets a mannequin (200 ticks) |
| `zombie_hunt_goal` | PASS | Targeted at tick 3, first damage at tick 53 |
| `skeleton_hunt_goal` | PASS | Targeted at tick 15, arrow launched at it at tick 35, first damage at tick 102 |
| `creeper_hunt_goal` | PASS | Targeted at tick 7, exploded at tick 67, mannequin left on 1.8 health |
| `spider_hunt_goal` | PASS | First damage at tick 45 |
| `witch_hunt_goal` | PASS | Splash potion launched at it at tick 61, first damage at tick 72 |
| `pillager_hunt_goal` | PASS | Arrow launched at it at tick 86, first damage at tick 147 |
| `vindicator_hunt_goal` | PASS | First damage at tick 36 |
| `evoker_hunt_goal` | PASS | First damage at tick 44 |
| `ravager_hunt_goal` | PASS | First damage at tick 39 |
| `drowned_hunt_goal` | PASS | First damage at tick 134, with the mannequin standing in water (see findings) |
| `endermite_hunt_goal` | PASS | First damage at tick 73 |
| `silverfish_hunt_goal` | PASS | Targeted at tick 9, first damage at tick 42 |
| `blaze_hunt_goal` | PASS | Small fireball launched at it at tick 71, first damage at tick 84 |
| `vex_hunt_goal` | PASS | Targeted at tick 7, charged at it at tick 81, first damage at tick 98 |
| `zombie_set_target_only` | PASS | Setting the target once, with no added goal, is enough. Target still set at first damage, tick 53. |
| `enderman_set_target_only` | PASS | Same, first damage at tick 31 |
| `piglin_angry_at_memory` | PASS | Anger memory naming the mannequin, first damage at tick 19 |
| `piglin_brute_angry_at_memory` | PASS | The piglin's route, first damage at tick 19 (run 5 of 2026-12-12) |
| `hoglin_attack_target_memory` | PASS | Attack-target memory set, first damage at tick 22 |
| `warden_attack_target` | PASS | Anger raised and target set with the warden's own public methods, first damage at tick 18 |
| `breeze_attack_target_memory` | FAIL | The memory is erased at once |
| `creaking_attack_target_memory` | FAIL | The memory is erased at once |

### The way-finding's terrain

The core's way-finding asks the mod's terrain, [LevelTerrain.java](src/main/java/dev/hallonia/spike/LevelTerrain.java), about the blocks, as Paper's asks `BlockTerrain`. These checks ask it directly: the same ids, claims, scenes and expected values as the [Paper spike's](../body-paper/README.md), each value written in the check. Each scene is made by command, block by block, most of it without block updates ([Arena.java](src/main/java/dev/hallonia/spike/Arena.java), `blockWithoutUpdates`, with the flags Paper passes for the same thing). **Seen failing:** every check below was committed first and run on the terrain as it was before (full and empty blocks only; four questions refused with an exception), with what each would do written beforehand; each failed or threw as written, and none passed.

| Check | Result | What it asserts | On the terrain before |
|---|---|---|---|
| `way_terrain_thin_shapes` | PASS | 30 answers about thin and low shapes: a body stands on a slab (+0.5), a carpet (+0.0625), a trapdoor laid flat (+0.1875), two snow layers (+0.125), a stair's top and beside an upright trapdoor's board; never on or in a pane, bars, a fence or a lantern, in a stair's own block or in the block over a slab; room to pass through a slab's block; no room across a board; room across a corner past a lone fence post | Failed: 18 of 30 not as expected, every shape with a collision box read as a full block |
| `way_terrain_under_a_low_floor` | PASS | A carpet on a fence is not stood on (the post is in the footprint); a carpet on a wall is stood on at the wall's top, 0.5 above the carpet's block | Failed: the carpet on the wall not stood on |
| `way_terrain_floats_at_a_water_surface` | PASS | A pool two deep: the top water block is stood in at +0.5, the one under it is not; both are water, the air over them is not, and a bottom slab holding water is not | Threw: the floated answer wrong, then `isWater` refused |
| `way_terrain_room_above_a_floor` | PASS | Stone one block over the floor (1.0 of room): not stood in, no room at the floor's top; stone two over (2.0): stood in at the floor's top, room there | Threw: `hasRoomAt` refused |
| `way_terrain_closed_door_is_a_wall` | PASS | An oak door facing east, hinge on the left. Closed: not stood in, no room, no room across into or out of it either way. Open: stood in, room, room across both ways along its way through, and none across the north edge, where its open leaf lies | Failed: 7 clauses, room across out of a closed door, and the open door read as a full block |
| `way_terrain_closed_gate_stops` | PASS | An oak fence gate between two lengths of fence, its bar across the passage. Closed: no room across through it either way, not stood in. Open: stood in and crossed both ways | Failed: room across out of the closed gate, both ways |
| `way_terrain_keeps_out_of_harm` | PASS | Each of the eleven harmful blocks, the list written in the check, placed, asked and taken away in one tick, is harmful; stone and air are not. The cell over a magma floor is not stood in; a sweet berry bush's is not stood in and has no room | Threw: `isHarmful` refused |
| `way_terrain_no_floor_under_the_worlds_bottom` | PASS | The two lowest blocks of one column set to air and put back in the same tick: the lowest cell is not stood in; the lowest height is -64; both blocks are back. The cell is picked by the game's own lowest height; the terrain's answer is judged against the literal -64, the lowest height of a flat world in this Minecraft version, to be checked again when the version changes | Failed: the lowest cell stood in, the block under the world's bottom read as a floor |
| `way_terrain_in_the_way_of_a_fall` | PASS | A lone oak fence post is in the way of a fall; the empty block beside it is not | Threw: `isInTheWay` refused |
| `terrain_refuses_an_unloaded_chunk` | PASS | Every question of the terrain, asked of a cell in a chunk not loaded, refuses it (not stood in, no room, no room across or at a height, not water, not harmful, in the way), the chunk looked at after each; then a step across a corner whose two side chunks are not loaded is refused, and neither is loaded afterwards | Threw: `isWater` refused, after the first three were refused |
| `terrain_refuses_a_chunk_still_loading` | PASS | Mod only. A chunk given a loading ticket in this tick and not yet full: every question of the terrain, asked of one cell of it, refuses it (as above), and the chunk is not full after any of them, so none waited for the load | On the loaded test before (`Level.hasChunk`, true from the ticket on): failed. The first question, standing, read the cell's block and waited for the load: the chunk full afterwards at every question, and the answers what the generated chunk held there (room given, not in the way) |

### The mod's adapters

The mod's answers to the core's ports, for the companion who will appear for their owner (#209): [PlayerOwner.java](src/main/java/dev/hallonia/spike/PlayerOwner.java) (`Owner`), [LevelGround.java](src/main/java/dev/hallonia/spike/LevelGround.java) (`Ground`, with [Levels.java](src/main/java/dev/hallonia/spike/Levels.java), which finds a level by its dimension id such as `minecraft:overworld`), [MannequinBody.java](src/main/java/dev/hallonia/spike/MannequinBody.java) (`BodyLife`, `BodyState`, `BodyPose`) and [MannequinMaker.java](src/main/java/dev/hallonia/spike/MannequinMaker.java) (`BodyMaker`), with [Skins.java](src/main/java/dev/hallonia/spike/Skins.java), [Companions.java](src/main/java/dev/hallonia/spike/Companions.java) and [HeldBodies.java](src/main/java/dev/hallonia/spike/HeldBodies.java), the server's one set of the body ids the mod holds. **No adapter is registered yet:** in `demo` mode the mod registers only the entry rule below and makes no body; the join comes with the next change. These checks ask them directly, each clause's reading written into the line. **Seen failing:** in nine staged runs, each with the expectation written first, breaks of the adapters (or, for the below-full scene and its stage's bound, of the check) were run and never committed; the breaks and the runs are described in the pull request. Each value below was red in at least one of them, with these exceptions. One break could not turn its clause red: a description given to the hidden line, because the game saves a description only while the line is shown, and only the flag that hides it otherwise; that clause now reads the flag alone, which was red under another break. Some values were red only together with their partner in the same record, never alone: a chunk's "full afterwards" beside its "loaded", the head and body yaw, the skin's kind and name, and the hurt time and last damage. The staging guards, which make a check report that it cannot stage instead of judging, were never broken, except two that were seen to trip: the new body not in the world and held in `mannequin_taken_out_is_gone_and_not_held`, and the below-full stage. **With #248** (known issue HAL-DEF-15), four more staged runs, each with the expectation written first and the break never committed: two on the mod, described here, and two on Paper, described in [its body count checks](../body-paper/README.md#death-and-return-lines): the first, with the fault for every body on the server, ran out of memory and did not end by itself; the second had the fault confined to the check's chunk. With the mod's earlier rule back (in the world only when the level's lookup finds this same body), `presence_keeps_a_body_made_as_its_chunk_becomes_full` failed, and nothing else beyond the known gaps: 7 bodies made, another body held from t1 on, not in the world and AWAY from t0 to t6, "unloaded with its chunk" said once for each body after the first, nothing told, and 1 mannequin with the companion's tag in the chunk at t20. The count written before that run was 3 bodies, and it was wrong: it came from the earlier scene that found the fault, but how many ticks the lookup takes to find a body made in that tick varies from run to run (a number of ticks that varies by run: from 3 to 15 in the runs made up to this change), and the earlier rule makes another body on each of them. With the rule's lookup half taken out (in the world whenever not removed), only `mannequin_made_where_and_as_asked` failed, at the copy made directly with the body's id: in the world yes. Two values of the new check were never red in any of these runs that wrote results (all but the first on Paper) and are known gaps: "told" and the tag count at t20. Two pairs were red only together: in the world and HERE, and the bodies made and the same body held.

**The entry rule** ([BodyEntry.java](src/main/java/dev/hallonia/spike/BodyEntry.java)), registered in both modes: a mannequin with the companion's tag does not enter a level if it comes from a save, or if its id is not in `HeldBodies`. A copy read back from a save carries the id of the body it was saved from, so the id alone cannot tell them apart; a body the maker adds is fresh and its id is held before it is added, so it enters. A body saved with its chunk therefore does not come back when the chunk is full again, nor after a crash, which leaves bodies saved with their chunks; that a refused copy is not written back by the next save, and the crash case, are Read (26.3 source), not run. **A mannequin summoned with the companion's tag does not appear**, whoever summons it (added by code; the command not tried; known limit LIM-12). The rule listens at a priority above the default (`EventPriority.HIGH`), so it does not rest on the order of registration, and an entity it refuses is not handed to the checks' pass-through. The maker drops a body's id on every way out that does not add the body, the add throwing included: Read, not tested, as nothing headless makes the game's add throw.

**Seen failing:** three staged runs, each with the expectation written first and the break never committed, each a change to the rule's one condition; each turned exactly one record of `session_tagged_mannequin_does_not_enter_unless_the_maker_added_it` red and nothing else beyond the known gaps. With the "id not held" half taken out, record 1's tagged mannequin entered (the add answered true and the level found it). With the "from a save" half taken out, record 2's saved copy entered, its id still held. With every tagged mannequin refused, held ids too, record 3's body was refused and the maker threw, written as "threw yes"; that fault was confined to the chunk of records 1 and 3, because in its natural form every check that makes a body fails at its first step and nothing of them would be judged. Not staged: the maker dropping the id when its add throws (Read, above), the below-full check losing its last phase, the core's corrected comments, and what the play start registers.

| Check | Result | What it asserts |
|---|---|---|
| `ground_chunk_loaded_only_when_full` | PASS | A chunk not loaded and one ticketed for full load and still loading (staged as `terrain_refuses_a_chunk_still_loading` stages it) are not loaded, and asking loads and waits for neither; the arena's own chunk, held full, is loaded; the same place in a level not loaded is not |
| `ground_loads_a_chunk_when_asked` | PASS | A chunk not full is full once the ground is asked to load it, and then counts as loaded; a load in a level not loaded is refused with an `IllegalArgumentException` |
| `ground_terrain_by_dimension_name` | PASS | `minecraft:overworld` gives that level's terrain, which stands a body on the arena's floor at 101.0; an id no level has and a name that is not an id give none, and nothing is thrown |
| `owner_not_on_the_list_is_refused` | PASS | An owner not on the server's player list is refused with an `IllegalStateException` at each of the four asks; no player is online in a checks run, so a real player's answers are for a played case |
| `mannequin_made_where_and_as_asked` | PASS | A body made at a standing place stands there (within 0.001) in `minecraft:overworld` and faces its yaw and pitch, its head and body turned the same way, a tick later; it carries the companion's tag; its plate reads "Ranger" and is shown; it wears the built-in skin asked (texture, model, no name); its description line is hidden, read in its saved form and in the values a client is sent; its id is version 4; it is in the world and its id held; a second mannequin created directly with its id and never added is not in the world, though not removed, because its level's lookup finds the body, another object; a place in a level not loaded is refused |
| `mannequin_health_and_poses` | PASS | Health and greatest health 20; health set to 10 reads 10 with no hurt and no damage; each row of the pose table (standing, sneaking as the game's crouching, sleeping) set and read back on both sides; the game's swimming read as standing; a pose not in the table refused; at 0 health the body is dead |
| `mannequin_taken_out_is_gone_and_not_held` | PASS | Taken out, the body is removed as discarded, not in the world, not found by its level and no longer held; taken out again, nothing changes |
| `mannequin_below_full_is_not_in_the_world` | PASS | Its chunk let go to below full (held there by a forced chunk three chunks off), the body is not in the world from the tick the game saves and removes it, its health above 0, its id still held; taken out then, the id is dropped and the game's removal stands. The chunk is not held full again: that the saved copy stays out then is `session_tagged_mannequin_does_not_enter_unless_the_maker_added_it`'s second record |
| `presence_keeps_a_body_made_as_its_chunk_becomes_full` | PASS | New with #248. A chunk far from the arenas, not full, is forced in one tick, and the core's `BodyPresence`, with the mod's maker and ground, makes a body there for a stand-in owner in that tick, before the level's lookup can find it (a staging guard). The presence is then ticked on each of the next 20 ticks: one body made; the same body held at every tick; in the world and HERE at every tick from t0; only "body spawned" said; nothing told; 1 mannequin with the companion's tag in the chunk at t20. The tick the lookup first finds the body is written into the line, not judged (t4 in the first good run). The route through the ground's `loadChunkAt` has no check of its own: in that scene the game's one-tick ticket ends and nothing else holds the chunk, so the body goes with its chunk and is rightly read as gone; in play the owner's own tickets hold it. Why the lookup found a body sooner after `loadChunkAt` (at t1 in an earlier scene) is not tested |
| `session_tagged_mannequin_does_not_enter_unless_the_maker_added_it` | PASS | Three records, in far chunks of the check's own held full by its own forced chunks. (1) A mannequin the check creates, gives the companion's tag and adds itself, its id not held: the add answers false and the level's lookup finds nothing by that id. (2) A body made by the maker directly, with no session: once the lookup finds it, its chunk is let go to below full; once the body is gone with its chunk, its id still held, the chunk is held full again, and once its saved entities are read back the level holds no entity of that id. That wait for the read-back is trusted, not too early, because the staged run with the from-a-save half removed found the copy in the level at that moment. The check then takes the body out itself, which drops the id. (3) A body the maker adds: the add did not throw, and the body is in the level; a throw is caught and written as a value. Each wait is bounded, and a bound passed is "cannot stage" |

### Movement

| Check | Result | Detail |
|---|---|---|
| `walk_by_input` | PASS | 0.2159 blocks a tick (player walking speed), 16.64 blocks in 80 ticks, no sideways drift |
| `walk_by_velocity` | PASS | Identical: 0.2159 blocks a tick, 16.64 blocks |
| `walk_parity_ice` | PASS | Both routes 14.68 blocks in 80 ticks |
| `walk_parity_water` | PASS | Both routes 7.35 blocks in 80 ticks |
| `step_up_slab` | PASS | Walks up a half block with no jump |
| `jump_full_block` | PASS | Clears a full block when told to jump on collision |
| `knockback_input` | PASS | A knockback while walking pushed it 5.17 blocks sideways |
| `knockback_velocity` | PASS | Identical: 5.17 blocks |

### Combat, items and brain

| Check | Result | Detail |
|---|---|---|
| `damage_and_retaliation` | PASS | The vanilla attack call returned false and dealt 0. A damage source naming the mannequin dealt 3.9, and the zombie hit back at tick 63 with no added goal. |
| `attack_damage_attribute` | PASS | Attribute added through `EntityAttributeModificationEvent`. Bare-handed 2.0, with an iron sword 7.0. |
| `armour_reduces_damage` | PASS | 10 damage: bare lost 10.0, in full iron lost 6.0 |
| `vanilla_brain_on_mannequin` | PASS, with a condition | Sensors filled memories only after the brain replaced the entity's own protected `brain` field (see findings) |
| `swing_and_sleep_pose` | PASS | The server accepts an arm swing and keeps a sleeping pose. Whether a client shows them is not tested here. |

## Findings

1. **The mannequin body works for movement.** The game's own physics move it at player speed, and the Paper-style velocity route matches the NeoForge input route to two decimal places on stone, ice and in water, including knockback. The velocity route has to copy vanilla's acceleration rule: 0.02 in water or in the air, otherwise speed times 0.216 divided by the cube of the block's friction.
2. **Mobs can be made to hunt it.** One extra vanilla target goal was enough for 12 goal-based mob types. Setting a target once also works, which is the route Paper's public API offers.
3. **Two mob types cannot be made to attack it without changing game classes.** The breeze only accepts a player or an iron golem (`Breeze.canAttack`). The creaking only accepts a player (`CreakingAi.isAttackTargetStillReachable`). Not tested here: phantom (needs open sky; the [Paper spike](../body-paper/README.md#mob-targeting) has a check), slime and magma cube, ghast, ender dragon.
4. **Mobs keep their own rules.** A drowned only attacks a target on land at night; in daylight the target must be in water. That is the same rule a player gets.
5. **A warden needs anger as well as a target.** `increaseAngerAt` then `setAttackTarget`, both public.
6. **The vanilla attack call is useless on a mannequin; a damage source works.** Weapon damage needs the attack-damage attribute added. Neither that attribute nor follow range is marked syncable, so neither is sent to clients.
7. **A real vanilla brain cannot simply sit beside the mannequin.** Sensors write to `body.getBrain()`, the entity's own brain, which is a protected field. Replacing it worked here by reflection. A real mod would need an access transformer on NeoForge and internals on Paper. The nearest-entity sensor also needs the follow-range attribute added.
8. **The Paper spike's vex check rests on its limit alone.** Its arena is the open room that the vex here left through the floor or the roof in 6 runs of 12, and it gets by with its 2,000-tick limit. If this check's scene holds, the bound origin and the closed room, the same scene on Paper would let that limit come down. Nothing is changed there for it; it is listed in [known issues](../../docs/known-issues.md).

## The shared core in the mod

The mod builds on the shared core in `core/` at the repository's top level, a build of its own that this build and the Paper spike's include ([the shared core story](../../docs/shared-core-story.md)). Its adapters answer the core's `Owner`, `Ground` and body ports ([The mod's adapters](#the-mods-adapters)); nothing registers them yet. Beyond those, it uses the core in one place: [CoreRoute.java](src/main/java/dev/hallonia/spike/CoreRoute.java) asks the core's way-finding over [LevelTerrain.java](src/main/java/dev/hallonia/spike/LevelTerrain.java), the core's `Terrain` answered from the server's own blocks, by the rules of the Paper spike's `BlockTerrain` (see [The way-finding's terrain](#the-way-findings-terrain)). The check `core_way_finder_finds_a_route` asks it for the way round a stone wall three wide and two high, closed at one end by the arena's edge, and passes only on a found route of 8 steps: the count the core's own unit test gives for the same layout over a fake terrain (`WayFinderTest.roundTheOpenEndOfAWallInTheNeoForgeCheckArena`). With the call taken out it fails. The check `terrain_refuses_an_unloaded_chunk`, under the same id as on Paper, asks `LevelTerrain` about a cell in a chunk far from every arena, first found not loaded: every question must refuse it and the chunk must still not be loaded afterwards, and so must a step across a corner beside such a chunk. It failed first on a copy whose terrain read the block without asking.

| Command | What it does | Needs |
|---|---|---|
| `./gradlew build` | The mod jar, with the core inside it as an embedded jar (NeoForge's jar-in-jar), then `coreInModJar`, which opens that jar and fails unless the jar-in-jar metadata names `dev.hallonia:core` and the jar it names holds the core | Java 25. No server. This is what CI runs |
| `./gradlew startFromBuiltJar -PjarStartPort=<port> -x downloadAssets` | Copies `run/` into `run-from-jar/` with `copy-run.sh` on that port, puts the built jar in its `mods` folder, starts a server with neither the mod's classes nor the core's on its class path, judges the run as `headlessChecks` does, keeps `build/jar-start/` and removes `run-from-jar/` | A `run/` folder as above (another with `-PjarStartFrom=<folder>`), a port no other server uses. Still the development launcher, not an installed NeoForge server |

A development run (`headlessChecks`) passes with the core missing from the jar, because it finds the core on its class path; only the guard and the start from the jar show the jar. In the start from the jar, the check's detail says where the core came from: the embedded jar, by the loader's own class loader.

## Platform notes in the code

Places where NeoForge and Paper differ are tagged in the code comments with `@platform.neoforge`, `@platform.paper` or `@platform.both`. The format and the script that collects the tags are described in the [Paper spike README](../body-paper/README.md#platform-notes-in-the-code).

## Still to do

| Step | Needs |
|---|---|
| Look at it: legs, arm swing, skin, inventory screen, on an unmodded client | The Paper spike has a [visual demo](../body-paper/README.md#visual-demo). This mod has none yet; it would show the input route instead of the velocity route. |
| ~~Repeat on the pinned Minecraft version~~ | Done 2026-12-04: see "Run on" at the top |
| Server cost of the extra target goal on a few hundred mobs | A load check |
