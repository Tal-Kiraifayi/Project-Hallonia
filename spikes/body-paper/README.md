# Spike: companion body on Paper

Throwaway code. It repeats the [NeoForge body spike](../body-neoforge/README.md) through the real Paper API, to answer one question: can a vanilla mannequin do what a Hallonia companion needs using only Paper's public API?

- **Run on:** Paper 26.3 build 273 (stable), headless, 2026-12-02. Twelve runs, the last seven on 2026-12-03. Every check gave the same result on each run it was in, except the blaze (no hit landed in 2 runs of 12) and the vex (1 run of 12).
- **Public API only:** `build.sh` compiles against the API libraries and not the server jar, so any use of server internals fails the build. It built clean.
- **Not covered by the headless checks:** anything a person has to see (leg animation, arm swing, skin, inventory screen). Since run 12 the demo companion's own rules run headless with a stand-in owner (see [Demo companion with a stand-in owner](#demo-companion-with-a-stand-in-owner)), so what is left for a person is how it looks. The [visual demo](#visual-demo) is for that. The owner has looked (2026-12-03), and the results are kept in the [manual test plan](../../docs/manualTest_companionBody.md). Still open there: smoothness of movement, jumping, catch-up, fighting back, being punched, and the shield, eating, sleep, slime damage and safer return added on 2026-12-03.
- **Version note:** the NeoForge spike ran on 26.1.2. The numbers still match to two decimal places.

## How to run

1. Put `paper-26.3-273.jar` in `server/` (from papermc.io; sha256 `2279e4e07120679c8847eee24565b37494b8189b7fd9f33767a3757f2f041364`).
2. In `server/`, run `java -Dpaperclip.patchonly=true -jar paper-26.3-273.jar` once. Paper downloads Mojang's 26.3 server jar and unpacks its libraries.
3. Accept the Minecraft EULA: `eula=true` in `server/eula.txt`.
4. Add the settings files listed below to `server/`.
5. From Git Bash in this folder: `bash build.sh`.
6. In `server/`: `java -Xmx2G -jar paper-26.3-273.jar --nogui`.

**A second checkout.** In a git worktree, `bash copy-server.sh <an existing server folder> <port>` copies a working `server/` folder into it and gives it a port of its own. Builds and runs there then leave the first folder alone, so a demo server can stay up while the checks run elsewhere.

The server binds to `127.0.0.1:25598`, runs every check at once, writes `server/spike-results.tsv`, logs `SPIKE|...` lines and stops itself. One run takes about 30 seconds.

Settings files (the `server/` folder is not in git):

| File | Content | Why |
|---|---|---|
| `server.properties` | `level-type=minecraft\:flat`, `server-port=25598`, `server-ip=127.0.0.1`, `pause-when-empty-seconds=0` | Fast start, local only, keeps ticking with nobody online |
| `spigot.yml` | every `world-settings.default.entity-activation-range` value set to `0` | With no player online Paper treats all entities as inactive. A real companion is always near its owner, so this only matters for the headless test. |
| `plugins/bStats/config.yml` | `enabled: false` | Stops the server sending usage statistics |

## Results

50 checks; 46 pass in a clean run, and the other 4 are known gaps. Runs 10 to 13 were clean runs. Run 13 (2026-12-04) added `demo_errand` and was the first run in a second checkout, on its own port, with the demo server up. The first 32 ran twelve times, `follow_over_wall` nine times and `demo_body` eight, each with the same result every time except two: the blaze failed in runs 7 and 9 and the vex in run 6 (targeted at tick 1, but no hit landed in time). `pack_worn_row` ran seven times: it failed the first on a bug in the pack code, and has passed since. The four item-use checks ran five times (runs 8 to 12) and `demo_meal` four times, with the same results. The two sleep checks and `slime_touch_damage` ran three times (runs 10 to 12). Run 11 was on the build from `605a194`. The six stand-in owner checks ran once (run 12).

### Mob targeting

Hunting mobs were given one goal through the public `MobGoals` API ([HuntCompanionGoal.java](src/dev/hallonia/spike/paper/HuntCompanionGoal.java)). It finds the nearest visible companion in follow range and calls `setTarget`.

| Check | Result | Detail from run 1 |
|---|---|---|
| `baseline_zombie_ignores` | PASS | Unaided, a zombie 5 blocks away never targets a mannequin |
| Zombie, skeleton, creeper, spider, witch, pillager, vindicator, evoker, ravager, drowned, blaze, vex, endermite, silverfish (`*_hunt_goal`) | PASS: 12 every run, blaze 10 runs of 12, vex 11 of 12 | Targeted at tick 1 every time. The blaze and the vex sometimes missed: they shoot or fly, and did not always land a hit inside the arena in time, as on NeoForge. First damage between tick 19 (vex) and tick 252 (blaze). The drowned needed the mannequin in water, as it would a player by day. |
| `zombie_set_target_only` | PASS | First damage at tick 54, target still set |
| `enderman_set_target_only` | PASS | First damage at tick 32 |
| `piglin_angry_at_memory` | PASS | `setMemory(MemoryKey.ANGRY_AT, uuid)`, first damage at tick 19 |
| `warden_anger` | PASS | `Warden#setAnger(entity, 150)`, first damage at tick 104 |
| `hoglin_set_target_only` | FAIL | `setTarget` is cleared; no damage |
| `breeze_set_target_only` | FAIL | Cleared; no damage |
| `creaking_set_target_only` | FAIL | Cleared; no damage |
| `slime_touch_damage` | PASS | A size-2 slime with the hunt goal: no damage in 200 ticks, 57 of them touching the mannequin. With the plugin's touch rule, first damage 14 ticks later (finding 10). |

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
| `eat_bread` | PASS | `startUsingItem` on a hand holding 2 bread: the meal ended by itself after 32 ticks and 1 piece was left. Health was 12.0 before and after: the game feeds only players. |
| `shield_alone_blocks` | FAIL | Known gap in Paper (finding 7). The shield was up after 11 ticks, and a 6-damage hit from the front still took 6.0. |
| `shield_rule_blocks` | PASS | With the plugin's shield rule: 6 damage from the front took 0.0, from behind 6.0, and with the shield down 6.0. Shield wear 0. |
| `shield_against_zombie` | PASS | With the rule, a zombie's own attacks: 14 hits blocked and no health lost in 300 ticks |

### Demo code

The visual demo's own code, proven headless so that a join does not fail on first use.

| Check | Result | Detail |
|---|---|---|
| `follow_over_wall` | PASS | Followed a leader 18 blocks away over a full-block wall, arrived at tick 73 and stood 2.62 blocks from it 40 ticks later |
| `demo_body` | PASS | Spawned named, with a built-in skin and not saved with the world. The pack's iron kit showed on the body, and attack damage read 7.0. |
| `pack_worn_row` | PASS | A helmet put in the boots slot ended up worn as a helmet, a block put in the helmet slot went to the pack, boots were refused in the chestplate slot, a shield went straight to the off hand, and no slot marker was worn |
| `demo_meal` | PASS | At 9 of 20 health with 8 bread: ate two, got 5.0 back from each (19.0), stopped, held its sword again, 6 bread left |
| `sleep_in_empty_bed` | PASS | Owner's bed in use, an empty bed 3 blocks away: asleep at tick 27 on that bed's head block, 0.6875 above the floor as a player is, turned along the bed. The bed was marked occupied while it slept and freed on waking. |
| `sleep_on_floor` | PASS | Owner's bed in use, no other bed: asleep at tick 26 on the floor one block beside the owner's pillow, parallel to the bed |

### Demo companion with a stand-in owner

The whole demo companion, ticked beside an owner that is not a player. The companion knows its owner only through the small [Owner](src/dev/hallonia/spike/paper/Owner.java) interface. The demo passes a real player; these checks pass a stand-in and script what a player would do: go to bed, get up, sneak, walk off, die. They prove what the server does. They do not prove what a client draws.

| Check | Result | Detail | Manual cases it backs |
|---|---|---|---|
| `demo_fight` | PASS | Crouched beside its sneaking owner, it stood up when a zombie came for it, walked 6.9 blocks to it and never aimed more than 0.0 degrees off it. The fight lasted 44 ticks with the shield up for 42. It struck 3 times, each with the shield down, and lowered the shield after the kill. The zombie landed no hit, so this run shows nothing about blocking; `shield_against_zombie` covers that. | CMB-03, CMB-04, POS-04, SHD-01, SHD-02 |
| `demo_sleep_with_owner` | PASS | Stayed up while its owner was up, lay down 20 ticks after its owner went to bed, and was standing with gravity back on two ticks after its owner got up | SLP-02, SLP-03 |
| `demo_hold_stays_awake` | PASS | On hold with its owner in bed for 80 ticks: never lay down, moved 0.00 blocks | SLP-06 |
| `demo_mob_wakes_it` | PASS | Asleep at tick 25, zombie at tick 35: it woke before its first strike, killed the zombie in 3 strikes, and was lying down again at tick 112 | SLP-05 |
| `demo_safe_return` | PASS | Killed at tick 5. Still away at tick 150 with a monster 10 blocks or less from its owner, and it reported the delay once. Still away at tick 170 with its owner dead. Back 2.0 blocks from its owner by tick 173. Its owner was told once. | CMB-09, CMB-10 |
| `demo_errand` | PASS | Given an errand that takes 10 ticks, it worked 10 ticks and reported it finished. Given a second one and a follow order 5 ticks later, it worked 5 ticks, put the errand away once and reported it ended early. | None yet |
| `demo_pose_follows_owner` | PASS | Crouched while its owner sneaked and stood when they stopped. A sneaking pose asked for by command held for 9 idle ticks and ended when it walked after its owner. | POS-01, POS-03 |

Not covered by these: holding ground against a mob on hold (CMB-06), the leash (CMB-07), and a mob that is after the owner and not the companion, because the stand-in has no body for a mob to go for.

## Findings

1. **Paper needs no internals for the body.** Movement, jumping, damage, armour, the attack attribute and targeting by 16 mob types all work through the public API.
2. **The velocity route is not an approximation.** It matched the NeoForge input route exactly on stone, ice and in water, and under knockback, once it copied vanilla's acceleration rule (0.02 in water or in the air; otherwise speed times 0.216 divided by the cube of the block's slipperiness).
3. **Jumping needs our own "blocked" test.** The API has no collision flag. "No forward progress this tick" worked.
4. **Hoglin is a Paper-only gap.** On NeoForge it attacked once its attack-target memory was set. Paper's `setTarget` does not reach that memory and the public memory keys do not include it. A hoglin still fights back when the companion hits it (not tested here).
5. **Breeze and creaking fail on both platforms**, because the game code only lets them attack players.
6. **With nobody online, Paper freezes entities.** This affects headless tests only, and is switched off in `spigot.yml` here.
7. **A raised shield does nothing for a mannequin on Paper unless the plugin applies the block.** The game works out a block for any living entity. Paper's damage event (`CraftEventFactory.handleLivingEntityDamageEvent`, read from the build 273 server jar) keeps that block only when the entity is a player, so the hit lands in full. [ShieldRule.java](src/dev/hallonia/spike/paper/ShieldRule.java) applies the same rule through the public API, from the shield's own data (delay, arc, damage types that get past it). This is a stand-in for a fix in Paper, not a design choice: `shield_alone_blocks` will pass when Paper keeps the block for every living entity, and the class can go then. NeoForge runs the game's own code, so no rule should be needed there (not tested).
8. **Two shield behaviours are for players only in the game itself:** a shield wears down, and an axe knocks it aside with a cooldown. A mannequin's shield does neither on any platform unless Hallonia adds it.
9. **A mannequin eats, but the game does not feed it.** `startUsingItem` runs the full meal on the server: it ends by itself after the food's eating time and one piece is used up. What a client draws while it eats has not been looked at yet. Hunger belongs to players, so no health comes back. Restoring health is Hallonia's rule to write. The demo gives back one health point per point of the food's nutrition (bread: 5), which is a placeholder, not a decision.
10. **A slime's touch needs a rule too.** Slimes and magma cubes hurt by touch, and the game's touch code names only players and iron golems. `slime_touch_damage` confirms it: 57 ticks of contact, no damage. [CubeMobTouch.java](src/dev/hallonia/spike/paper/CubeMobTouch.java) makes a touching cube use its own melee attack through the public API. This one is the game's own rule, so it is needed on NeoForge as well. Magma cubes use the same code and are not checked.
11. **A mannequin has no public sleep call on Paper.** The demo places the body where the game places a sleeping player (the bed's head block, 0.6875 up, turned along the bed), switches its gravity off, sets the lying pose and marks the bed occupied. Where the body is and the bed's state are checked headless. How it looks is not: a client lines a body up with its heading only while its arm swings, so the demo swings the arm twice as it lies down. That part is from reading the client code and has not been seen.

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
| `/companion kit` | Iron armour, sword, shield and 8 bread. It starts with this kit; the command gives it again (bread only if it has none). |
| `/companion pack`, or right-click it | Opens its pack |
| `/companion trade`, or sneak and right-click it | Opens a trade screen |
| `/companion mob <type>` | Spawns `zombie`, `skeleton`, `slime` (medium), `spider`, `creeper`, `witch`, `pillager` or `vindicator` 8 blocks in front of you. Switches a peaceful world to easy first. |

### Pose and fighting rules

Nobody sets the companion's pose in play. The demo derives it every tick from what the companion is doing: upright in a fight, lying down while asleep, crouched while its owner sneaks, upright otherwise. This is the shape proposed for the real thing: the AI picks an order, and the game side works out pose and movement from it.

When a mob is after the companion or its owner within 10 blocks, the mob has its attention: it closes in, keeps facing the mob and strikes in reach. On `hold` it stands its ground. It drops the fight when its owner is more than 16 blocks away.

The server log records what it does (`SPIKE|demo|Ranger|...`: opponent, strikes, blocked hits, damage taken, meals, pose changes, deaths), so a fight can be checked without a screenshot.

### Shield and eating rules

Like the pose, nobody tells the companion to block or eat. The game side decides:

- **Shield:** while a mob has its attention and it holds a blocking item in its off hand, the shield is up and turned to the mob. It comes down for each sword swing, as a player's must, and goes back up straight after. The game counts a shield as blocking 5 ticks after it is raised, and the demo swings every 12 ticks, so in melee the shield is blocking roughly half the time. It walks at full speed with the shield up; a player would be slowed.
- **Eating:** with no mob after it, when it has lost at least as much health as a food in its pack gives back, it takes one piece in its main hand and eats it (32 ticks for bread), then holds its weapon again. It repeats until food would be wasted. A new fight interrupts the meal and the piece is not used up. It can eat while following.

### Sleep and return rules

- **Sleep:** when its owner gets into a bed and it is following, it goes to the nearest empty bed within 8 blocks of that bed and lies in it. With no empty bed it lies on the floor beside its owner's bed, parallel to it, on whichever side has clear floor; with no clear side it lies where it stands. If it has not walked there in 2 seconds it is put there. It gets up when its owner does, or when a mob comes after either of them. On `hold` it stays at its post, awake. It does not count towards skipping the night: the game counts players only.
- **Return after death:** it comes back beside its owner 5 seconds after dying, or later: not while its owner is dead, and not while a monster is within 10 blocks of its owner. This stops it returning into the fight that killed it. The rule is a placeholder for a product decision.
- **Slimes:** a slime or magma cube that touches it hurts it, as it would a player (finding 10).

### What to look at

The cases to check by hand, with steps, expected results and the result from each build, are in the manual test plan: [docs/manualTest_companionBody.md](../../docs/manualTest_companionBody.md). Results are recorded there, not here.

**First join, 2026-12-03.** The owner joined from a Minecraft client. The world was flat grass and Ranger stood in front of them. Three baby zombies (natural spawns: the demo still started on normal difficulty then) killed the owner within moments, then killed Ranger, and the "back in 5 seconds" message showed. Both came back and were killed again, because the mobs were still there: the demo returns the companion beside its owner after 5 seconds whatever is standing there. Nothing else in the table was looked at. The demo has started on peaceful since.

**Second join, 2026-12-03, on peaceful.** Nothing attacked: the server discarded the saved monsters as the area loaded. Results from this join are in the table. The owner slept in a village bed with the companion standing beside it. At sunrise a dozen or so horse-shaped mobs burned in the open; the saved world difficulty still read peaceful, so these were not the plugin's doing (most likely zombie horses, which peaceful does not remove; not confirmed).

### How the demo is built

| File | Job |
|---|---|
| [Walker.java](src/dev/hallonia/spike/paper/Walker.java) | One tick of walking in a direction. The same code the walking checks measure. |
| [FollowSteering.java](src/dev/hallonia/spike/paper/FollowSteering.java) | Follow a leader: stop at 3 blocks, sprint past 8, jump when blocked, float in water |
| [CompanionPack.java](src/dev/hallonia/spike/paper/CompanionPack.java) | A player-style inventory: four rows of pack, one row of worn and held items that the body shows |
| [Skins.java](src/dev/hallonia/spike/paper/Skins.java) | Built-in skin, copy of a player's skin, or lookup by name |
| [ShieldArm.java](src/dev/hallonia/spike/paper/ShieldArm.java) | Raises and lowers the off-hand shield through the item-use call |
| [ShieldRule.java](src/dev/hallonia/spike/paper/ShieldRule.java) | Makes a raised shield stop hits on Paper (finding 7) |
| [Meal.java](src/dev/hallonia/spike/paper/Meal.java) | Eats from the pack when hurt, and restores the health the game does not |
| [Sleep.java](src/dev/hallonia/spike/paper/Sleep.java) | Sleeps in an empty bed or beside its owner's bed while its owner sleeps |
| [CubeMobTouch.java](src/dev/hallonia/spike/paper/CubeMobTouch.java) | Gives slimes and magma cubes their touch damage against a companion (finding 10) |
| [DemoCompanion.java](src/dev/hallonia/spike/paper/DemoCompanion.java) | One companion: body, order, fighting back, respawn |
| [Owner.java](src/dev/hallonia/spike/paper/Owner.java), [PlayerOwner.java](src/dev/hallonia/spike/paper/PlayerOwner.java) | What a companion needs to know about its owner, and a real player as one |
| [Errand.java](src/dev/hallonia/spike/paper/Errand.java), [Worker.java](src/dev/hallonia/spike/paper/Worker.java) | Work a companion does on its own (gathering, crafting, a task), and what such work is handed: body, steering, pack, owner, log. One errand at a time. A fight, a meal or its owner's bedtime pauses it; an order or its death ends it. |
| [Subcommand.java](src/dev/hallonia/spike/paper/Subcommand.java) | One word after `/companion` in a file of its own. `HungerCommand`, `CraftCommand` and `GatherCommand` are placeholders. |
| [DemoChecks.java](src/dev/hallonia/spike/paper/DemoChecks.java) | The seven checks that run the whole companion with a stand-in owner |
| [StandInOwner.java](src/dev/hallonia/spike/paper/StandInOwner.java), [ScriptedCompanionCheck.java](src/dev/hallonia/spike/paper/ScriptedCompanionCheck.java) | The stand-in owner, and the base for any check that ticks a whole companion beside one. `HungerChecks`, `CraftChecks` and `GatherChecks` are empty lists waiting for theirs. |
| [DemoMode.java](src/dev/hallonia/spike/paper/DemoMode.java) | Events and the `/companion` command |

The body is spawned as "not persistent", so it is never saved with the world, and it is removed when its owner leaves or the plugin stops.

## Platform notes in the code

Every place where Paper and NeoForge differ carries a tag in the comment beside the code, in both spikes. The tags are written to be collected by a script, so that the per-platform build instructions can be generated from the code and not rewritten from memory.

```
@platform.paper <topic>: what the Paper adapter does or needs
@platform.neoforge <topic>: what the NeoForge adapter does or needs
@platform.both <topic>: a game behaviour that both adapters have to handle
```

Rules:

1. **Topic:** lower-case words joined by hyphens, for example `shield-block`. The Paper note and the NeoForge note for one difference use the same topic, which is how they are paired.
2. **Place:** a tag sits beside the code that does the thing. Where only one platform has that code so far, both tags go beside it, so the other platform's note is not lost.
3. **Long notes:** a continuation line is indented four spaces past the tag.
4. **Evidence:** each note ends with how far it is proven: Tested (a headless check passed on that platform), Seen in a client, Read from code, Untested, or Not built.
5. **Upkeep:** a change that adds or alters a platform difference adds or updates its tags in the same commit.

To collect them into one table, from the repository root:

```
python spikes/platform_notes.py spikes/body-paper/src spikes/body-neoforge/src > platform-notes.md
```

It also reports any topic that has a note for only one platform. On 2026-12-03: 27 topics, 54 notes, none one-sided.

## Still to do

| Step | Needs |
|---|---|
| The cases not yet run in the [manual test plan](../../docs/manualTest_companionBody.md), and a retest of the three fixes | A person on the visual demo. Smoothness needs eyes or a recording, not a screenshot. |
| Server cost of the extra goal on a few hundred mobs | A load check |
| Phantom, magma cube, ghast, ender dragon | More checks; phantom needs open sky |
| Magma cube | Uses the same touch code as the slime, which now has a rule and a check (finding 10). Not checked itself. |
| Sleep seen in a client | Whether the body lies straight on the bed, at the right height, and whether the two arm swings are noticeable (cases SLP-01 and SLP-02) |
| Shield block on Paper (finding 7) | Report it to the Paper project so the block is kept for every living entity; remove `ShieldRule` when `shield_alone_blocks` passes. Not reported yet. |
| Shield and eating on NeoForge | The same checks there. The shield should need no rule (not tested). |
| How a companion heals | An owner decision: the demo's one health per nutrition point is a placeholder |
| Drawing a bow | Not checked |
