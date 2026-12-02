# Spike: companion body on Paper

Throwaway code. It repeats the [NeoForge body spike](../body-neoforge/README.md) through the real Paper API, to answer one question: can a vanilla mannequin do what a Hallonia companion needs using only Paper's public API?

- **Run on:** Paper 26.3 build 273 (stable), headless, 2026-12-02. Three runs, identical results.
- **Public API only:** `build.sh` compiles against the API libraries and not the server jar, so any use of server internals fails the build. It built clean.
- **Not covered:** anything a person has to see (leg animation, arm swing, skin, inventory screen).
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

32 checks, 29 pass on all three runs.

### Mob targeting

Hunting mobs were given one goal through the public `MobGoals` API ([HuntCompanionGoal.java](src/dev/hallonia/spike/paper/HuntCompanionGoal.java)). It finds the nearest visible companion in follow range and calls `setTarget`.

| Check | Result | Detail from run 1 |
|---|---|---|
| `baseline_zombie_ignores` | PASS | Unaided, a zombie 5 blocks away never targets a mannequin |
| Zombie, skeleton, creeper, spider, witch, pillager, vindicator, evoker, ravager, drowned, blaze, vex, endermite, silverfish (`*_hunt_goal`) | PASS, all 14 | Targeted at tick 1 every time. First damage between tick 19 (vex) and tick 252 (blaze). The drowned needed the mannequin in water, as it would a player by day. |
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

## Findings

1. **Paper needs no internals for the body.** Movement, jumping, damage, armour, the attack attribute and targeting by 16 mob types all work through the public API.
2. **The velocity route is not an approximation.** It matched the NeoForge input route exactly on stone, ice and in water, and under knockback, once it copied vanilla's acceleration rule (0.02 in water or in the air; otherwise speed times 0.216 divided by the cube of the block's slipperiness).
3. **Jumping needs our own "blocked" test.** The API has no collision flag. "No forward progress this tick" worked.
4. **Hoglin is a Paper-only gap.** On NeoForge it attacked once its attack-target memory was set. Paper's `setTarget` does not reach that memory and the public memory keys do not include it. A hoglin still fights back when the companion hits it (not tested here).
5. **Breeze and creaking fail on both platforms**, because the game code only lets them attack players.
6. **With nobody online, Paper freezes entities.** This affects headless tests only, and is switched off in `spigot.yml` here.

## Still to do

| Step | Needs |
|---|---|
| Look at it: legs, arm swing, skin, inventory screen, on an unmodded client | A demo mode and a person joining |
| Server cost of the extra goal on a few hundred mobs | A load check |
| Phantom, slime, magma cube, ghast, ender dragon | More checks; phantom needs open sky |
