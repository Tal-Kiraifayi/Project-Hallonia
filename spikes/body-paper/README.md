# Spike: companion body on Paper

Throwaway code. It repeats the [NeoForge body spike](../body-neoforge/README.md) through the real Paper API, to answer one question: can a vanilla mannequin do what a Hallonia companion needs using only Paper's public API?

- **Run on:** Paper 26.3 build 273 (stable), headless, 2026-12-02. Seven runs, the last two on 2026-12-03. Every check gave the same result on each run it was in, except the blaze and the vex, which each failed to land a hit in one of the last two runs.
- **Public API only:** `build.sh` compiles against the API libraries and not the server jar, so any use of server internals fails the build. It built clean.
- **Not covered by the headless checks:** anything a person has to see (leg animation, arm swing, skin, inventory screen). The [visual demo](#visual-demo) is for that. The owner has looked (2026-12-03): 11 of the 16 items have a result, none a failure. Still open: smoothness of movement, jumping, catch-up, fighting back and being punched.
- **Version note:** the NeoForge spike ran on 26.1.2. The numbers still match to two decimal places.

## How to run

1. Put `paper-26.3-273.jar` in `server/` (from papermc.io; sha256 `2279e4e07120679c8847eee24565b37494b8189b7fd9f33767a3757f2f041364`).
2. In `server/`, run `java -Dpaperclip.patchonly=true -jar paper-26.3-273.jar` once. Paper downloads Mojang's 26.3 server jar and unpacks its libraries.
3. Accept the Minecraft EULA: `eula=true` in `server/eula.txt`.
4. Add the settings files listed below to `server/`.
5. From Git Bash in this folder: `bash build.sh`.
6. In `server/`: `java -Xmx2G -jar paper-26.3-273.jar --nogui`.

The server binds to `127.0.0.1:25598`, runs every check at once, writes `server/spike-results.tsv`, logs `SPIKE|...` lines and stops itself. One run takes about 30 seconds.

Settings files (the `server/` folder is not in git):

| File | Content | Why |
|---|---|---|
| `server.properties` | `level-type=minecraft\:flat`, `server-port=25598`, `server-ip=127.0.0.1`, `pause-when-empty-seconds=0` | Fast start, local only, keeps ticking with nobody online |
| `spigot.yml` | every `world-settings.default.entity-activation-range` value set to `0` | With no player online Paper treats all entities as inactive. A real companion is always near its owner, so this only matters for the headless test. |
| `plugins/bStats/config.yml` | `enabled: false` | Stops the server sending usage statistics |

## Results

35 checks; 32 pass in a clean run. The first 32 ran seven times, `follow_over_wall` four times and `demo_body` three, each with the same result every time except two: the blaze failed once and the vex failed once in the last two runs (targeted at tick 1, but no hit landed in time). `pack_worn_row` ran twice: it failed the first run on a bug in the pack code, and passed once that was fixed.

### Mob targeting

Hunting mobs were given one goal through the public `MobGoals` API ([HuntCompanionGoal.java](src/dev/hallonia/spike/paper/HuntCompanionGoal.java)). It finds the nearest visible companion in follow range and calls `setTarget`.

| Check | Result | Detail from run 1 |
|---|---|---|
| `baseline_zombie_ignores` | PASS | Unaided, a zombie 5 blocks away never targets a mannequin |
| Zombie, skeleton, creeper, spider, witch, pillager, vindicator, evoker, ravager, drowned, blaze, vex, endermite, silverfish (`*_hunt_goal`) | PASS: 12 every run, blaze and vex 6 runs of 7 | Targeted at tick 1 every time. The blaze and the vex each missed once: they shoot or fly, and did not always land a hit inside the arena in time, as on NeoForge. First damage between tick 19 (vex) and tick 252 (blaze). The drowned needed the mannequin in water, as it would a player by day. |
| `zombie_set_target_only` | PASS | First damage at tick 54, target still set |
| `enderman_set_target_only` | PASS | First damage at tick 32 |
| `piglin_angry_at_memory` | PASS | `setMemory(MemoryKey.ANGRY_AT, uuid)`, first damage at tick 19 |
| `warden_anger` | PASS | `Warden#setAnger(entity, 150)`, first damage at tick 104 |
| `hoglin_set_target_only` | FAIL | `setTarget` is cleared; no damage |
| `breeze_set_target_only` | FAIL | Cleared; no damage |
| `creaking_set_target_only` | FAIL | Cleared; no damage |

### Movement

The mannequin is walked by adding to its velocity each tick (`setVelocity`), the only public route.

| Check | Paper | NeoForge input route |
|---|---|---|
| `walk_stone`, blocks in 80 ticks | 16.64 | 16.64 |
| `walk_ice` | 14.68 | 14.68 |
| `walk_water` | 7.35 | 7.35 |
| Final walking speed on stone | 0.2159 blocks a tick | 0.2159 |
| `knockback_while_walking`, blocks pushed sideways | 5.17 | 5.17 |
| `step_up_slab` | PASS, crossed at tick 41 | tick 41 |
| `jump_full_block` | PASS, crossed at tick 50 | tick 49 |

### Combat and items

| Check | Result | Detail |
|---|---|---|
| `damage_and_retaliation` | PASS | `attack()` dealt 0. `damage(amount, DamageSource)` naming the mannequin dealt 3.9 and the zombie hit back at tick 63. |
| `attack_damage_attribute` | PASS | Not present by default. After `registerAttribute`: bare-handed 2.0, with an iron sword 7.0. |
| `armour_reduces_damage` | PASS | 10 damage: bare lost 10.0, in full iron lost 6.0 |
| `swing_pose_and_screens` | PASS | Arm swing, sleeping pose, name, hidden "NPC" label, a 45-slot inventory and a trade screen were all accepted. Whether a client shows them is not tested here. |

### Demo code

The visual demo's own code, proven headless so that a join does not fail on first use.

| Check | Result | Detail |
|---|---|---|
| `follow_over_wall` | PASS | Followed a leader 18 blocks away over a full-block wall, arrived at tick 73 and stood 2.62 blocks from it 40 ticks later |
| `demo_body` | PASS | Spawned named, with a built-in skin and not saved with the world. The pack's iron kit showed on the body, and attack damage read 7.0. |
| `pack_worn_row` | PASS | A helmet put in the boots slot ended up worn as a helmet, a block put in the helmet slot went to the pack, boots were refused in the chestplate slot, a shield went straight to the off hand, and no slot marker was worn |

## Findings

1. **Paper needs no internals for the body.** Movement, jumping, damage, armour, the attack attribute and targeting by 16 mob types all work through the public API.
2. **The velocity route is not an approximation.** It matched the NeoForge input route exactly on stone, ice and in water, and under knockback, once it copied vanilla's acceleration rule (0.02 in water or in the air; otherwise speed times 0.216 divided by the cube of the block's slipperiness).
3. **Jumping needs our own "blocked" test.** The API has no collision flag. "No forward progress this tick" worked.
4. **Hoglin is a Paper-only gap.** On NeoForge it attacked once its attack-target memory was set. Paper's `setTarget` does not reach that memory and the public memory keys do not include it. A hoglin still fights back when the companion hits it (not tested here).
5. **Breeze and creaking fail on both platforms**, because the game code only lets them attack players.
6. **With nobody online, Paper freezes entities.** This affects headless tests only, and is switched off in `spigot.yml` here.

## Visual demo

A second mode of the same plugin. Everyone who joins gets one companion, "Ranger", that follows them, fights back and carries a pack. It is there to answer what the headless checks cannot: what an unmodded client draws.

### How to run

1. Build as above, and set `white-list=false` in `server/server.properties`. The server only listens on this machine.
2. In `server/`, from PowerShell: `java -Xmx2G '-Dhallonia.spike.mode=demo' -jar paper-26.3-273.jar --nogui --world demo`. The quotes matter in PowerShell. `--world demo` keeps the demo out of the world the checks build their arenas in.
3. In an unmodded Minecraft 26.3 client: Multiplayer, Direct Connection, `localhost:25598`.
4. Type `stop` in the server window when done.

In demo mode the plugin makes everyone who joins an operator, so `/time set night` and `/gamemode creative` work. Do not copy that outside a throwaway local server.

The demo world starts on peaceful difficulty every time the server starts, so nothing attacks while you look. `/companion mob <type>` switches it to easy, because peaceful removes monsters as they spawn. `/difficulty peaceful` clears them again, and `/difficulty normal` or `hard` are there for a harder fight.

### Commands

| Command | What it does |
|---|---|
| `/companion follow`, `/companion hold` | Follow you, or stand still |
| `/companion come` | Brings it to you |
| `/companion swing` | One arm swing |
| `/companion pose <pose>` | `standing`, `sneaking`, `sleeping`, `swimming` and the other poses a mannequin accepts. For looking only: it lasts while the companion stands idle and is dropped when it walks or fights. |
| `/companion skin <choice>` | `own` copies your skin; `alex`, `ari`, `efe`, `kai`, `makena`, `noor`, `steve`, `sunny`, `zuri` are built in; anything else is looked up as a player name |
| `/companion kit` | Iron armour, sword and shield. It starts with this kit; the command gives it again. |
| `/companion pack`, or right-click it | Opens its pack |
| `/companion trade`, or sneak and right-click it | Opens a trade screen |
| `/companion mob <type>` | Spawns `zombie`, `skeleton`, `spider`, `creeper`, `witch`, `pillager` or `vindicator` 8 blocks in front of you. Switches a peaceful world to easy first. |

### Pose and fighting rules

Nobody sets the companion's pose in play. The demo derives it every tick from what the companion is doing: upright in a fight, crouched while its owner sneaks, upright otherwise. This is the shape proposed for the real thing: the AI picks an order, and the game side works out pose and movement from it.

When a mob is after the companion or its owner within 10 blocks, the mob has its attention: it closes in, keeps facing the mob and strikes in reach. On `hold` it stands its ground. It drops the fight when its owner is more than 16 blocks away.

The server log records what it does (`SPIKE|demo|Ranger|...`: opponent, strikes, damage taken, pose changes, deaths), so a fight can be checked without a screenshot.

### What to look at

Fill in the result column. "As a player would" is the bar.

**First join, 2026-12-03.** The owner joined from a Minecraft client. The world was flat grass and Ranger stood in front of them. Three baby zombies (natural spawns: the demo still started on normal difficulty then) killed the owner within moments, then killed Ranger, and the "back in 5 seconds" message showed. Both came back and were killed again, because the mobs were still there: the demo returns the companion beside its owner after 5 seconds whatever is standing there. Nothing else in the table was looked at. The demo has started on peaceful since.

**Second join, 2026-12-03, on peaceful.** Nothing attacked: the server discarded the saved monsters as the area loaded. Results from this join are in the table. The owner slept in a village bed with the companion standing beside it. At sunrise a dozen or so horse-shaped mobs burned in the open; the saved world difficulty still read peaceful, so these were not the plugin's doing (most likely zombie horses, which peaceful does not remove; not confirmed).

| # | Look at | How | Result |
|---|---|---|---|
| 1 | Skin | On join it wears the built-in "sunny" skin. Try `skin own` and `skin alex`. | Pass for the default, 2026-12-03: an in-game screenshot shows the full "sunny" skin, correctly drawn. `skin own` and `skin alex` are not yet tried. |
| 2 | Name | "Ranger" above its head, and no "NPC" line under it | Pass, 2026-12-03: an in-game screenshot in daylight shows "Ranger" above its head and no second line. |
| 3 | Legs and arms while walking | Walk away. Its legs and arms should swing while it moves and stop when it stops. | Pass on stills, 2026-12-03: it kept up across open ground to a village, through a door into a house and back out. Screenshots show the arms at different angles and, in three consecutive shots, a leg forward mid-stride; standing shots show the legs together. Motion itself has not been judged (row 4). |
| 4 | Smoothness | No stutter, sliding or rubber-banding while it follows. This is the one most at risk: the server sets its velocity every tick. | |
| 5 | Turning | Body and head face you as you circle it | Partly, 2026-12-03: it faces the owner in all 5 screenshots it appears in, taken from different places. Circling it is not yet tried. |
| 6 | Jump | Lead it over a one-block step | |
| 7 | Catch-up | Sprint away: it sprints past 8 blocks and is brought to you past 24 | |
| 8 | Arm swing | `swing` | Not captured, 2026-12-03: the command was sent and the owner reported no problem. No screenshot caught the swing. |
| 9 | Gear | `kit`: armour, sword and shield show on the body | Pass, 2026-12-03: an in-game screenshot shows the iron helmet, chestplate, leggings and boots on the body, the sword in the right hand and the shield on the left arm. |
| 10 | Pack | Right-click. Move an item into the bottom row and the body should change within a tick. | Pass, 2026-12-03: right-click opens a chest-style screen titled "Ranger's pack", with the owner's inventory below. After `kit` the bottom row shows the six items in order. The owner took the helmet out and the body lost it; the helmet then worked as a normal item on the owner. Owner's feedback: gear only showed on the body from one exact slot each, with nothing saying which, and the pack started empty. Changed since: each empty worn slot shows a named marker, a piece put in the wrong worn slot moves to its own, shift-clicking something wearable puts it straight on, and the companion starts in the iron kit. The rules pass a headless check; the screen is not yet seen in a client. |
| 11 | Trade screen | Sneak and right-click | Pass, 2026-12-03: the vanilla trade screen opens, titled "Ranger", listing 1 emerald for 3 bread. No trade was made. |
| 12 | Being attacked | `/gamemode creative`, then `mob zombie`. The zombie should go for it, and it should flash red when hit. `/difficulty peaceful` afterwards. | Partly, 2026-12-03: baby zombies killed it. Whether they went for it while the owner was alive, and the red flash, were not noted. Second join, on peaceful: `mob zombie` switched the world to easy with the message shown, and a zombie appeared and burned in daylight. No screenshot shows it attacking the companion. Slimes on easy: the owner reports they kept going for the companion. They cannot hurt it, though: in 26.3 a slime's contact damage applies only to players and iron golems (read from the game jar), so cube mobs need the plugin to deal that damage. |
| 13 | Fighting back | It turns to the zombie and swings as it strikes | Partly, 2026-12-03 (owner's report, slimes): it stopped and tried to fight, but kept turning back to face the owner instead of the mob. Cause: it only reacted to an attacker within 3 blocks and otherwise followed. Changed since: it notices attackers within 10 blocks, closes in, and keeps facing the attacker until the fight is over or the owner is more than 16 blocks away. The change compiles and is not yet seen in a client. |
| 14 | Death | Let a few mobs kill it: death animation, then back in 5 seconds | Partly, 2026-12-03: it died, the return message showed, and it came back (into the same mobs, which killed it again). The death animation was not noted. |
| 15 | Being hit by you | Punch it: knockback and a red flash | |
| 16 | Poses | `pose sleeping`, `pose sneaking`, `pose swimming` | Partly, 2026-12-03: `sleeping` lays the body flat on the ground and `sneaking` crouches it, both with gear still shown. It keeps a set pose while following, so it walked crouched. `swimming` is not yet tried. Owner's feedback: a pose set by command stuck, so it walked crouched, and poses should not be driven by hand at all. Changed since: pose now follows context (see the rules above). Not yet seen in a client. |

### How the demo is built

| File | Job |
|---|---|
| [Walker.java](src/dev/hallonia/spike/paper/Walker.java) | One tick of walking in a direction. The same code the walking checks measure. |
| [FollowSteering.java](src/dev/hallonia/spike/paper/FollowSteering.java) | Follow a leader: stop at 3 blocks, sprint past 8, jump when blocked, float in water |
| [CompanionPack.java](src/dev/hallonia/spike/paper/CompanionPack.java) | A player-style inventory: four rows of pack, one row of worn and held items that the body shows |
| [Skins.java](src/dev/hallonia/spike/paper/Skins.java) | Built-in skin, copy of a player's skin, or lookup by name |
| [DemoCompanion.java](src/dev/hallonia/spike/paper/DemoCompanion.java) | One companion: body, order, fighting back, respawn |
| [DemoMode.java](src/dev/hallonia/spike/paper/DemoMode.java) | Events and the `/companion` command |

The body is spawned as "not persistent", so it is never saved with the world, and it is removed when its owner leaves or the plugin stops.

## Still to do

| Step | Needs |
|---|---|
| Look at it: legs, arm swing, skin, inventory screen, on an unmodded client | 11 of 16 items have a result. Left: smoothness of movement, jumping, catch-up, fighting back and being punched. Smoothness needs a person's eyes or a recording, not a screenshot. |
| Server cost of the extra goal on a few hundred mobs | A load check |
| Phantom, magma cube, ghast, ender dragon | More checks; phantom needs open sky |
| Slime and the other cube mobs | They target the companion but cannot damage it (see row 12). Needs a contact-damage rule in the plugin, then a check. |
