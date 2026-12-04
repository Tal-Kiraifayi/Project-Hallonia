# Spike: companion body on NeoForge

Throwaway code. It answers one question: can a vanilla mannequin do what a Hallonia companion needs, on a real server, without changing game classes?

- **Run on:** Minecraft 26.1.2, NeoForge 26.1.2.126, headless dedicated server, 2026-12-02.
- **Why 26.1.2 and not 26.3:** its NeoForge build was already in the local Gradle cache. Repeat on the pinned version before relying on the results.
- **Not covered:** anything a person has to see (leg animation, arm swing, skin, inventory screen). The "velocity" checks emulate Paper's only public movement route on NeoForge; the [Paper spike](../body-paper/README.md) repeats them through the real Paper API.

## How to run

1. Create `run/server.properties` with these lines: `level-type=minecraft\:flat`, `server-port=25599`, `server-ip=127.0.0.1`, `online-mode=true`, `pause-when-empty-seconds=0`. The `run/` folder is not in git, because the server writes a generated secret into that file.
2. Accept the Minecraft EULA for this local server: put `eula=true` in `run/eula.txt`.
3. Create `build/moddev/minecraft_assets.properties` with two lines, `assets_root=<path to .minecraft/assets>` and `asset_index=30`. A server never reads it, but the run task wants the file. The task that normally writes it needs Java 21.
4. Run `gradlew runServer -x downloadAssets`.

The server binds to `127.0.0.1:25599`, runs every check at once in its own roofed arena, writes `run/spike-results.tsv`, logs `SPIKE|...` lines and stops itself. One run takes about 30 seconds.

## Results

35 checks. 32 passed on every run. Two are mob types that cannot be made to attack. Two flying mobs target every time but do not always land a hit inside the arena.

### Mob targeting

Hunting mobs were given vanilla's own `NearestAttackableTargetGoal` for the mannequin class. Nothing else was changed.

| Check | Result | Detail from the last full run |
|---|---|---|
| `baseline_zombie_ignores` | PASS | Unaided, a zombie 5 blocks away never targets a mannequin (200 ticks) |
| `zombie_target_goal` | PASS | Targeted at tick 2, first damage at tick 54 |
| `skeleton_target_goal` | PASS | Targeted at tick 2, first damage at tick 26 |
| `creeper_target_goal` | PASS | Targeted at tick 4, exploded, mannequin left on 1.8 health |
| `spider_target_goal` | PASS | First damage at tick 50 |
| `witch_target_goal` | PASS | First damage at tick 79 |
| `pillager_target_goal` | PASS | First damage at tick 77 |
| `vindicator_target_goal` | PASS | First damage at tick 37 |
| `evoker_target_goal` | PASS | First damage at tick 35 |
| `ravager_target_goal` | PASS | First damage at tick 39 |
| `drowned_target_goal` | PASS | First damage at tick 155, with the mannequin standing in water (see findings) |
| `endermite_target_goal` | PASS | First damage at tick 43 |
| `silverfish_target_goal` | PASS | First damage at tick 43 |
| `blaze_target_goal` | 3 of 4 runs | Targeted in every run. In one run no fireball hit within 400 ticks. |
| `vex_target_goal` | 2 of 4 runs | Targeted in every run. A vex flies through walls and did not always return to hit. |
| `zombie_set_target_only` | PASS | Setting the target once, with no added goal, is enough. Target still set at first damage. |
| `enderman_set_target_only` | PASS | Same, first damage at tick 32 |
| `piglin_angry_at_memory` | PASS | Anger memory naming the mannequin, first damage at tick 19 |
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
3. **Two mob types cannot be made to attack it without changing game classes.** The breeze only accepts a player or an iron golem (`Breeze.canAttack`). The creaking only accepts a player (`CreakingAi.isAttackTargetStillReachable`). Not tested: phantom (needs open sky), slime and magma cube, ghast, ender dragon.
4. **Mobs keep their own rules.** A drowned only attacks a target on land at night; in daylight the target must be in water. That is the same rule a player gets.
5. **A warden needs anger as well as a target.** `increaseAngerAt` then `setAttackTarget`, both public.
6. **The vanilla attack call is useless on a mannequin; a damage source works.** Weapon damage needs the attack-damage attribute added. Neither that attribute nor follow range is marked syncable, so neither is sent to clients.
7. **A real vanilla brain cannot simply sit beside the mannequin.** Sensors write to `body.getBrain()`, the entity's own brain, which is a protected field. Replacing it worked here by reflection. A real mod would need an access transformer on NeoForge and internals on Paper. The nearest-entity sensor also needs the follow-range attribute added.

## Platform notes in the code

Places where NeoForge and Paper differ are tagged in the code comments with `@platform.neoforge`, `@platform.paper` or `@platform.both`. The format and the script that collects the tags are described in the [Paper spike README](../body-paper/README.md#platform-notes-in-the-code).

## Still to do

| Step | Needs |
|---|---|
| Look at it: legs, arm swing, skin, inventory screen, on an unmodded client | The Paper spike has a [visual demo](../body-paper/README.md#visual-demo). This mod has none yet; it would show the input route instead of the velocity route. |
| Repeat on the pinned Minecraft version | NeoForge and Minecraft downloads for that version |
| Server cost of the extra target goal on a few hundred mobs | A load check |
