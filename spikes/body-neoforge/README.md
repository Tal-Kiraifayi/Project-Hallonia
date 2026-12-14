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

That starts the server, which runs the checks, and then judges the run. It ends with `AS EXPECTED` and exit status 0 only if the results match [expected-results.tsv](expected-results.tsv): every check passes except the known gaps listed there, the known gaps still fail, and 38 checks ran. `./gradlew runServer -x downloadAssets` runs the server without the verdict.

The server binds to `127.0.0.1:25599`, runs every check at once in its own roofed arena, writes `run/spike-results.tsv`, logs `SPIKE|...` lines and stops itself. One run takes about 30 seconds.

**In a second checkout** (a git worktree), steps 1 and 2 are replaced by `bash copy-run.sh <a run folder that already works> <port>`, the twin of Paper's [copy-server.sh](../body-paper/copy-server.sh). Give every copy its own port, from 1024 to 65535.
- **Copied:** the EULA file as it is (the script accepts nothing on anyone's behalf), `config` and `defaultconfigs`, and the settings file, written filtered: the generated management secret left out, the given port and the level `world`. The copy binds to that port instead of 25599.
- **Not copied:** the world, `mods` (the spike's mod is loaded from the build), logs, results and the lists of players.
- **Refused, naming the key and never its value:** a source with a remote console, query or management server switched on (`true` in any case), or with a remote-console password, keystore or keystore password set, or with no EULA or settings file. Keys are read as the game reads them, with `=`, `:` or a space between key and value. A refused or failed copy leaves nothing behind; the copy is moved into place only when it is complete.
- **Still needed in each checkout:** step 3, the assets file.
- **Tested** with Paper's script by [test_copy_scripts.py](../body-paper/test_copy_scripts.py), which CI runs.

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

The V2 behaviours (hunger, crafting and smelting, gathering) and the demo companion are on Paper only: 78 further checks there have no counterpart here yet, and nor has the Paper spike's `phantom_hunt_goal`, which needs a scene open to the sky that this spike does not have.

## Results

38 checks since `core_way_finder_finds_a_route` and `terrain_refuses_an_unloaded_chunk` came with the shared core's first change (S0.4.4); the 36 before it: 34 passed in every one of the five runs of 2026-12-12; the 33 of them that were there then passed in every one of the thirty runs of 2026-12-08. The other two are mob types that cannot be made to attack. The eight special mobs of story S0.5.5, per platform: [results](../../docs/epic-0-server-cost-and-mobs-results.md).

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

The mod builds on the shared core in `core/` at the repository's top level, a build of its own that this build and the Paper spike's include ([the shared core story](../../docs/shared-core-story.md)). So far it uses it in one place: [CoreRoute.java](src/main/java/dev/hallonia/spike/CoreRoute.java) asks the core's way-finding over [LevelTerrain.java](src/main/java/dev/hallonia/spike/LevelTerrain.java), the core's `Terrain` answered from the server's own blocks (full and empty blocks only so far). The check `core_way_finder_finds_a_route` asks it for the way round a stone wall three wide and two high, closed at one end by the arena's edge, and passes only on a found route of 8 steps: the count the core's own unit test gives for the same layout over a fake terrain (`WayFinderTest.roundTheOpenEndOfAWallInTheNeoForgeCheckArena`). With the call taken out it fails. The check `terrain_refuses_an_unloaded_chunk`, under the same id as on Paper, asks `LevelTerrain` about a cell in a chunk far from every arena, first found not loaded: standing, room and room across must each be refused and the chunk still not loaded afterwards. It failed first on a copy whose terrain read the block without asking.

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
