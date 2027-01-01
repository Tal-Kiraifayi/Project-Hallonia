# The body on NeoForge: design

- **Status:** Proposed. Slice 1 is built (Tested in GitHub run 53068089224; nobody has played it). Slice 2 is built (its six checks of movement are Tested in GitHub run 53073703827, 5 of 5; its two commands came after the owner's answer to question 1, Tested in GitHub run 53103259403, 5 of 5; nobody has played it). Slice 3 is built (its sixteen checks are Tested in GitHub run 53077029701, 5 of 5; nobody has played it). Slice 6 is built (its nine checks are Tested in GitHub run 53079240361, 5 of 5; nobody has played it). Slice 4 is built (its seventeen checks are Tested in GitHub run 53082608062, 5 of 5; nobody has played it). Slice 5 is built in two parts, the pack, and hunger with the meal and healing (its twenty-six checks are Tested in GitHub run 53094152712, 5 of 5, with stand-in players as owners; nobody has played it; whether the mod saves pack, health and hunger before Epic 0's gate, NF3, is the owner's to confirm).
- **Answers:** known limit [LIM-13](known-issues.md) (the mod's companion stood still) and feature F0.4 of [Epic 0](epic-0-proof-of-direction.md#f04-the-body-on-neoforge-seen-in-a-client).
- **Read at:** `main`, `d04a2e42`. Paper classes are in `spikes/body-paper/src/main/java/dev/hallonia/spike/paper/`, the mod's in `spikes/body-neoforge/src/main/java/dev/hallonia/spike/`, core classes in `core/src/main/java/dev/hallonia/spike/core/`.

**The aim.** On NeoForge the companion walks, follows, holds, fights, eats and comes back after death as it does on Paper. The rules are the same code. Only what touches the game is written twice.

## 1. What there is, behaviour by behaviour

"Size" is what the mod still needs, moves to the core included: small is under 200 changed lines outside tests, middle under 600, large above that (estimates).

| Behaviour | Decides (core) | Acts (Paper) | The mod today | Missing on the mod | Size |
|---|---|---|---|---|---|
| Follow | `WayRound`, `Steps`; stop, resume and sprint distances only in Paper's `FollowSteering` | `FollowSteering`, `Walker` | Nothing walks | Steering in the core; a body that walks by input | Middle: slice 1 |
| Hold | Nothing: `Stance` is on Paper | `Stance`, `DemoCompanion` | Nothing | `Stance` in the core; a way to give the order | Small: slice 1, the command in slice 2 |
| Way round | `WayRound`, `WayFinder`, `WayTurns` | `FollowSteering`, `BlockTerrain` | `LevelTerrain` is built; only checks use it | A steering that asks it | Small: slice 1 |
| Jump | `Steps`, `WayRound` | `FollowSteering` | A check jumps a block | The jump input, set and let go | Small: slice 1 |
| Swim | `WaterCarry`, `GaitPhysics` | `Walker` | A check walks in water | Floating (slice 1); a sprinting player's speed in water and in the air (slice 2) | Small |
| Doors | `DoorsOnTheWay`, `OpenedDoors`, `OwnerPassages`; the steps of one opening only in Paper's `WorldDoors` | `CompanionDoors`, `HandDoor`, `WorldDoors` | A shut door is a wall | The three Paper classes' twins; asking as the owner | Middle: slice 3 |
| Fight | `Fight`, since slice 4 | `Fight`, `FightingMannequin`, `MobFoe` | Built with slice 4: `LevelFoe`, `MannequinFighter`, `CompanionFights` | Nothing | Middle: slice 4 |
| Shield | When it is up: `Fight` | `ShieldArm`, `ShieldRule` | Built with slice 4: `ShieldArm`. No rule of ours, as the game blocks by itself there (Tested: `shield_alone_blocks`, GitHub run 53082608062) | Nothing | Small: slice 4, second part |
| Hunted by monsters | Nothing | `MobHunting`, `HuntCompanionGoal` | Built with slice 4: `MobHunting`, `HuntCompanionGoal` | Nothing | Small: slice 4, second part |
| Touch of slimes and magma cubes | `CubeTouch`, since slice 4 | `CubeMobTouch`: the game's touch hurts only players and iron golems | Built with slice 4: `CubeMobTouch` | Nothing | Small: slice 4, second part |
| Carry a pack | `PackRules`, since slice 5 | `CompanionPack`, `PackScreens` | Built with slice 5: `CompanionPack`, `PackMenu`, `CompanionPacks` | Nothing | Middle: slice 5, first part |
| Eat | `Hunger` and its rules; since slice 5 `Meal`, `HungerUpkeep`, `HungerGauge` | `Meal`, `HungerUpkeep` | Built with slice 5: `HungryMannequin`, `FoodItems`, `PackLarder`, `FoodGauge` | Nothing | Large: slice 5, second part |
| Heal | `HungerRules`; since slice 5 `HungerUpkeep`, `HealthWatch` | `HungerUpkeep` | Built with slice 5: `HungryMannequin`, `StoredCondition` | Nothing | Small: slice 5, second part |
| Death and return | `Resurrection`, `ReturnRule`, `DeathLines`, `Arrival`; since slice 6 also `Respawn`, `Home`, `ReturnPlace` | `WorldReturn` | Built with slice 6: `LevelReturn`, and the respawn point in `PlayerOwner` | Nothing. It comes back with its food full since slice 5 | Middle: slice 6 |
| Far owner | `WayRound` ("behind") | `FollowSteering.whyOutOfReach`, `NoWayNotice` | Nothing | Both in the core | Small: slice 1, its checks in slice 2 |
| Brought to its owner (`/companion come`) | `Arrival` | `Stance.moveTo`, `FollowSteering.putAt` | Nothing: a companion left in another dimension comes back only when its owner leaves and joins again | The command, and `teleportTo` for the body | Small: in no slice yet, as it is a command (ruling NF3, lifted for two others only: question 1) |
| Log-out and join | `CompanionSession`, `JoinRule`, `Arrival` | `DemoMode` | Built and checked | Stopping the walk as its owner leaves | Small: slice 1 |

## 2. What would be written twice

Decisions that sit in the Paper adapter. Each moves to the core before the mod needs it, as a move with no change of behaviour: Paper's own checks prove it.

| Decision | In Paper's | Moves | To the core's |
|---|---|---|---|
| When to walk, stop, sprint, jump; when it is blocked; out of reach; straight or round | `FollowSteering` | With slice 1 | `Steering`, over a new port `SteeredBody` |
| The yaw and pitch towards a place | `FollowSteering` | With slice 1 | `Aim` |
| Follow or hold, and what each does in a tick | `Stance` | With slice 1 | `Stance` |
| When its owner is told that it has no way or cannot keep up, and the words | `NoWayNotice` | With slice 1 | `NoWayNotice` |
| The server's one list of doors; ask, look again, then open | `CompanionDoors`, `WorldDoors` | With slice 3 | `ServerDoors`, `AskedDoor` |
| The leash a fight keeps to, 16 blocks | `Stance`, `WorkArea` | With slice 4 | `Stance` |
| Which mob it fights, what it spares, reach, cooldown, when the shield is up | `Fight` | With slice 4 | `Fight`, over the ports `Foe` and `FightingBody` |
| The pack's layout and words, what a worn slot takes, where a shift-click puts a thing on | `CompanionPack` | Moved with slice 5, first part | `PackRules` |
| What an owner is told of a thing that is too heavy for the pack | `PackDoor` | Moved with slice 5, first part. The bound and what a click brings in were in the core (`RecordBound`, `ComesIntoPack`) | `PackDoorLines` |
| What a move, a jump or a hit costs in hunger, and the words | `HungerUpkeep`, `HealthWatch`, `CompanionPack` (the gauge) | Moved with slice 5, second part | `HungerUpkeep` and `HealthWatch`, over the port `HungryBody`; `HungerGauge` |
| When a meal starts and ends | `Meal` | Moved with slice 5, second part | `Meal`, over the ports `Eater`, `Larder` and `Foods` |
| Which home, the order of the tries, the lines told | `Respawn`, `Home`, `ReturnPlace`, `HomeArrival` | With slice 6 | The same names, over a new port `ReturnWorld`; `WorldReturn` answers it on Paper and feeds the companion that came back |
| What comes first in a tick: fight, sleep, errand, follow, meal, pose | `DemoCompanion.tick` | Not moved | `SessionCompanion.tick` holds the mod's order, and grows by one part per slice |

The last row stays written twice. `DemoCompanion` also holds sleep and errands, which the mod does not get in Epic 0 ([postponed features](neoforge-postponed-features.md), row 1). Each slice keeps Paper's order, and its review compares the two.

`FollowSteering` stays on Paper as a thin adapter with the methods it has. Some 45 source files, checks included, use it with the game's `Location`, and none of them has to change.

Two things differ on Paper after the move. By reading, neither is reached in play, where a player's place always has a loaded world:

- **An owner's place without a world throws.** `owner.position()` names the world, so it throws where the steering used to say "in another world". The tick reports it like any other throw.
- **Worlds are compared by name**, not as the same object. Names are unique among a server's loaded worlds (the `join-world` note).

## 3. Moving by input: what the arena checks prove

These pass today on the mod, each on a bare mannequin that the check itself drives.

| Check | What it shows |
|---|---|
| `walk_by_input` | The movement input walks a mannequin at a walking player's pace |
| `walk_by_velocity`, `walk_parity_ice`, `walk_parity_water` | The input and Paper's added velocity go the same way, within 0.3 blocks, also on ice and in water |
| `step_up_slab`, `jump_full_block` | It steps up a slab, and jumps a block when told to jump |
| `knockback_input` | A hit still pushes it while it walks |
| `core_way_finder_finds_a_route`, `terrain_room_over_a_wall_in_the_row_below` | The core's search finds a way over the mod's terrain, and a mannequin walks it |

Where NeoForge differs from Paper:

| | Paper | NeoForge |
|---|---|---|
| How it walks | The plugin adds to the velocity. A tick without a push brakes | The mod writes the input (`zza`) and the speed. **The input stays until it is written again**: each tick the game keeps 0.98 of it. So the body is let go at the start of each of the companion's ticks, and a rule that throws leaves it standing |
| Ground, ice, water | The plugin works out the friction | The game does |
| Sprint | The speed, and the air push added | The speed. The air push and the water keep are not in the input: the mod adds them to the velocity between two ticks, by the core's rules (`InputWalker`, slice 2). Not by marking the body as sprinting: the game would then also lengthen each jump, stop it sinking in water and draw a sprinter's dust, which Paper's does not |
| Blocked | No progress across, as there is no collision flag | The game has one (`horizontalCollision`). Not used: one rule for both |
| When | Before the server ticks the worlds | After it. The input written after one tick is read in the next, as in the checks above |
| Shield | The plugin blocks the damage itself | The game's own blocking runs for the companion's body (Tested: `shield_alone_blocks`, GitHub run 53082608062: 6 damage from the front lost 0.0, from behind 6.0) |

## 4. The slices

Each is one review and one server run. Check names are Paper's where the rule is the same. **The rows are in the order they are built;** the numbers stay as names.

| Built | # | What a player sees | Checks | Planted fault, one for each check |
|---|---|---|---|---|
| First | 1 | It walks after you, goes round a fence, jumps a step, waits and says so when there is no way | `follow_a_walked_owner_rests_near_them`, `follow_jumps_a_step`, `follow_round_fenced_yard`, `follow_no_way_waits`; the mod's own `session_hold_stays_at_its_post` and `session_lets_the_body_go_when_following_throws` | It stops 1 block from its owner instead of 3; the jump is never passed on; every way is straight; the notice is never given; hold follows; the input is not let go when a rule throws |
| Second | 2 | It keeps up at a run, in water and off a ledge, and says when it can't. `/companion follow` and `/companion hold` (question 1, answered) | `sprint_through_water_keeps_a_players_nine_tenths`, `sprint_jump_pushes_a_players_twenty_six_thousandths`, `follow_across_water_two_deep_afloat`, `follow_slides_on_ice_rests_later_and_nearer`, `follow_cannot_keep_up`, `follow_unloaded_as_its_owner_went_says_it_cannot_keep_up`; of the mod's own, `companion_command_is_its_owners_alone`, `companion_hold_lasts_over_its_death_not_over_a_leave` | The water keep left at 0.8; the air push left at 0.02; it never swims up; it stops dead wherever it stands; reach without limit; nothing said as its area goes |
| Third | 3 | It opens wooden doors and gates on its way, and shuts them | `follow_opens_a_door_its_owner_may_use`, `follow_opens_and_closes_a_fence_gate`, `follow_leaves_copper_and_iron_doors_shut`, `follow_leaves_a_cancelled_door_shut`, Paper's others for doors but the one that needs `come`, and the mod's own four for a listener that throws, a use denied and the world's border ([the README's table](../spikes/body-neoforge/README.md#doors-and-gates)); and, for the body, `mannequin_out_again_when_adding_it_throws` | The door left open; the gate left open; any door opened; the event's answer not read; for the others, in the planted-fault runs |
| Fourth | 6 | After a death it comes back at your bed, the world's spawn or beside you, and says when | `demo_return_at_respawn_point`, `demo_safe_return`, `demo_return_beside_an_owner_far_from_home`, `demo_return_tells_its_owner_once`, and the mod's own five ([the README's table](../spikes/body-neoforge/README.md#death-and-return)) | The spawn instead of the bed; monsters not asked about; always home; told in each tick; for the others, in the planted-fault runs |
| Fifth | 4 | Monsters go for it. It raises its shield, closes in and strikes back, for you too | First part: `demo_fight`, Paper's five `defend_pets_`, and the mod's own three ([the README's table](../spikes/body-neoforge/README.md#the-fight)). Second part: `demo_fight` with the shield, `shield_alone_blocks`, `shield_against_zombie`, `slime_touch_damage`, `sulfur_cube_touch_is_harmless`, `fight_spawned_zombie_goes_for_it_and_hits`, and the mod's own `shield_stays_up_against_an_axe`, `fight_a_magma_cubes_touch_hurts_it` and `fight_a_listener_that_throws_at_a_touch_is_told_once` | In the planted-fault runs. First part: no attack damage counted; pets not asked about; another's pets taken for the owner's; tamed attackers not spared; no leash; the owner not known by their id; a listener's throw let through. Second part: the shield never raised; the shield up in a strike; no goal added; any mannequin hunted; no cube's touch counts; a cube not asked for its attack damage; the companion not given the touch; a refused hit taken for one that went well. None for the axe: that is the game's own rule |
| Sixth | 5 | A right click opens its pack. It gets hungry, eats and heals | First part, the pack: the mod's own `pack_` checks ([the README's table](../spikes/body-neoforge/README.md#the-pack)). Second part: `eat_bread`, `hunger_eats_bread`, `hunger_heals_when_fed`, `hunger_no_sprint_when_low`, `hunger_sprint_at_seven`, `hunger_hit_cost`, `hunger_stew_bowl`, `hunger_after_return`, `hunger_gauge`, and the mod's own `hunger_kept_over_a_restart`, `hunger_meal_at_a_leave_with_a_full_pack`, `hunger_never_keeps_the_pack_from_its_file`, `hunger_piece_kept_with_a_wrong_number` and `hunger_meal_ends_as_the_pack_closes` | First part, in the planted-fault runs: a marker is an item in a click; the other hand opens it; a new body wears the kit and not the pack; the pack stays with the dead player; a worn slot takes anything; what is taken out stays on the body; the screen outlives the stay; a click on another's companion opens one's own; an unreadable item is dropped; a wrong piece stays on an armour slot; the pack has no bound. Second part: the food not used up; the meal never started; no healing; sprints at any hunger; a hit costs nothing; the gauge is an item in a click; what was stored is not given back; a death leaves the piece in its hand; an unreadable condition is lost; the bowl is not seen; a meal's piece at a leave is not given to the owner; a piece that cannot be written keeps the pack out of the file; a stored number has no bound; the piece in a condition set aside is lost; closing the pack's screen leaves the meal going; a stack in the pack that cannot be written keeps the pack out of the file (not run yet) |

**Slice 5 is built in two parts.** The whole would have passed 1,200 added lines. The first is the pack: its screen, and
what it keeps. The second has hunger, the meal with its animation and sound, healing, no sprint when hungry, the gauge
in the pack's screen, and the food level that is kept.

**The order is 1, 2, 3, 6, 4, 5** (PO Winterqueen, 2026-12-31): the return after a death comes before the fight. From slice 4 on monsters can kill it, and without slice 6 a dead companion would stay gone until its owner joins again. The return needs nothing from slices 4 and 5: a companion can already die of a fall or in lava.

**What a death costs on the mod.** Since the first part of slice 5, nothing it carried or wore: as on Paper, the pack is
kept, and the new body wears what the old one did, as worn as it was. Since the second part it also comes back with its
food full, as on Paper, and a meal it died in goes back into the pack.

**The pack is its owner's.** It is a data attachment on the player, written in the same file and the same save as their
inventory, so no item can be in both or in neither after a crash. Paper needs a record of its own and a write before
each move for that. The moments in which an item changes its place are a table in
[the README](../spikes/body-neoforge/README.md#the-pack).

**Slice 4 is built in two parts.** The whole would have passed 1,500 changed lines beyond the moves. The first has the moved rules and the strike. The second has the shield, the hunting goal and the touch of cubes.

**`demo_fight_hold` is no check of Paper's.** An earlier version of this table named it; on Paper it is only the key of the modifier that holds the zombie in `demo_fight`. That a holding companion does not close in is the core's rule and has a unit test.

**Slice 4 also registers the attack damage in the play start** (`SpikeMod.giveMannequinAttackDamage`, in both modes). A mannequin has no `ATTACK_DAMAGE` of its own, and without it a strike throws, with every check green. The proof is in that mode: the play start reads the attribute back from the mannequin's type and says so in its "started" line, which comes once the server has started, and a played case sees a monster hurt by a strike.

**The second part also has the touch of slimes and magma cubes:** `slime_touch_damage`, with the touch rule left out as its fault. Only a cube with an attack damage is asked to attack. The sulfur cube, the game's third, has none, and its attack would throw on every tick of touch, as it did on Paper (HAL-DEF-40). The attribute is asked and not the kind, as it is what the attack reads: a harmless cube that another mod or a later version adds is then left alone too.

**After slices 1 to 3:** hold is in the code and its check, but **no player can give the order yet** (question 1).

## 5. Risks

| Risk | What is done |
|---|---|
| Calls that exist on Paper only | For slices 1 to 6 each has a game or NeoForge call, named in the `@platform.neoforge` notes. Most are read, not run |
| Mixins | None needed so far. The air push of a sprint sits in a protected method (`getFlyingSpeed`), but adding to the velocity is public and does the same. The breeze and the creaking pick only players as targets in the game's own code; that is a known gap on both platforms, and no mixin is planned for it |
| Threads | The session ticks on the server thread, from NeoForge's server tick event. Nothing here starts a thread |
| The input outlives the rule that wrote it | Let go at the start of each tick, at a pause and when it is put away; its own check |
| Its chunk unloads while it walks | The game removes the body and `BodyPresence` notices, as today. Following an owner out of reach, its owner is told once that it cannot keep up. Every block read asks first whether the chunk is full, and a search loads nothing |
| The owner in another dimension | The core compares the worlds' names: it stands and says it cannot keep up. It does not follow through a portal, as on Paper |
| Monsters can kill it before it can come back | Not in the order above: slice 6, the return, is built before slice 4 |
| Two bodies of one companion over a death | One way makes every body, and it takes the last one out first. The return lives in the companion, so a leave, a stop or a throw that takes the companion out ends it. Checked for an owner who leaves, joins again, dies or changes dimension, and for a stop |
| The return loads a chunk on the server's thread | The home's chunk, and a neighbour if the bed or anchor is at its edge, the world's spawn included, in tries a second apart, as on Paper (#414): a bed or anchor is read there in each try, and ground is looked for there in each try that no monster holds. A chunk never visited is generated then. Where the spawn is and which monsters are near is read without loading |
| The checks mode has what the play start lacks | Follow range only, which the play start does not read. Slice 4 registers the attack damage in both, with a proof in the play start |
| Many companions at once | One queue of searches for the server, 5 a tick (`WayTurns`), shared by all, as on Paper |
| Nothing was compiled here | The moves and slice 1 were written with no Java on the machine. The names were checked by script and by reading; the build on GitHub is the first compiler |

## 6. Questions for the owner

Only where NeoForge can't behave like Paper as things stand.

| # | Question | Recommendation |
|---|---|---|
| 1 | The mod has no commands, and your ruling NF3 (2026-12-06) leaves them alone until Epic 0's gate. But without one you can't tell a companion on NeoForge to hold. May slice 2 add two words, `/companion follow` and `/companion hold`, saying what they say on Paper? | Yes, those two only. Everything else about commands stays as NF3 left it. **Answered (owner, 2026-12-31, on a button card): yes, those two only** |

**Question 2 is dropped.** It asked whether an axe may knock the companion's shield aside on NeoForge and not on Paper. There is no such difference: only `Player.blockUsingItem` calls `BlocksAttacks.disable`, and the same method of `LivingEntity`, which a mannequin has, does not (Read in the 26.3 source). So the shield stays up against an axe on both platforms. The mod's check `shield_stays_up_against_an_axe` asked the game: a zombie's two hits with an iron axe were both blocked and the shield was up after them (Tested, GitHub run 53082608062; no player's axe was tried).

## 7. Standards

| Element | Standard | Disposition |
|---|---|---|
| Body, ground and owner behind interfaces | Ports and Adapters; the dependency rule | Adopt |
| Moving a class with its behaviour kept, apart from the change that uses it | Refactoring: move class, extract class (Fowler) | Adopt |
| Slices that each end in something seen | Vertical slices (Scrum's increment) | Adopt |
| Same check names on both platforms | Contract tests | Adapt: two runs of two codes, one list of names |
