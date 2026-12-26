# Doors and gates: design

Status: **Proposed, not built.** The ruling in section 1 is the owner's. Every decision in section 4 is Proposed. Issue 45, backlog for Epic 4 (Bots); Epic 0 adds no body behaviour.

This note changes no code. Repository lines are read on `main` at `6edfaf8a`. The game's rules are read in its decompiled source, 26.1.2 and 26.3 (the version the Paper plugin builds against), named by class and method. Anything not read or not tried is marked "not verified".

Short names: `core/` is `core/src/main/java/dev/hallonia/spike/core/`, `paper/` is `spikes/body-paper/src/main/java/dev/hallonia/spike/paper/`, `neoforge/` is `spikes/body-neoforge/src/main/java/dev/hallonia/spike/`.

## 1. The ruling

Owner, 2026-12-06, "Yes to all.", to this ruling as it was put: "Doors and gates: open and close behind it; wooden doors and fence gates only." (`docs/player-heuristics.md:393`)

It fits heuristic N1, "Doors and gates are closed behind you" (`docs/player-heuristics.md:133`), and F3 for a fenced farm (`docs/player-heuristics.md:94`).

## 2. Today

| Fact | Where |
|---|---|
| The core asks one port, `Terrain`, where a body can stand. "A closed door or gate" is a place it cannot | `core/Terrain.java:17-20` |
| The search drops every step the terrain rules out. It cannot tell a door it could open from a wall | `core/WayFinder.java:113-126` |
| On Paper a closed door of any kind is a wall by a test of its own, since its thin shape alone would let a body through | `paper/BlockTerrain.java:53-55`, `paper/BlockTerrain.java:345-348` |
| A closed fence gate is a wall by its shape: 1.5 blocks tall | `paper/BlockTerrain.java:29-30` |
| The NeoForge mod restates the same rules in `LevelTerrain`. It has no walker yet, so nothing there would open a door | `neoforge/LevelTerrain.java:306-308`, `spikes/body-neoforge/README.md:319` |
| `WayRound` walks straight while the next step is allowed, and searches when it is not | `paper/WayRound.java:201-227` |
| A step the body was stuck on is left out of the searches for 200 ticks | `core/StuckSteps.java:17` |

So an owner in a house with one closed door cannot be reached, and the companion says that it cannot find a way.

## 3. What the game does

The game has this behaviour already: villagers open doors on their way and close them behind them. This design takes its rules over where they fit.

| Rule of the game | Where |
|---|---|
| A closed door that the body may open is planned through at no extra cost, and never crossed or passed on a diagonal | `PathType.WALKABLE_DOOR`, `WalkNodeEvaluator` |
| The door is opened when it is in the cell the body comes from or goes to. The place is remembered | `InteractWithDoor.create` |
| A remembered door is closed once it is in neither cell. It is left open, and forgotten, if it is more than 3 blocks from the body, or if another mob of the same kind within 2 blocks of it is coming through. That one closes it: a mob also remembers a door that it walked through and found open | `InteractWithDoor.closeDoorsThatIHaveOpenedOrPassedThrough` |
| At one step of its path, a mob looks at the doors again only while it is on that step, and else waits 20 ticks | `InteractWithDoor`, `COOLDOWN_BEFORE_RERUNNING_IN_SAME_NODE` |
| Opening by hand moves one leaf only. The other leaf of a double door stays as it is, and no door closes by itself | `DoorBlock.useWithoutItem` |
| Redstone moves a door only when its power changes. In between, a hand can open and close a wired wooden door | `DoorBlock.neighborChanged` |
| A gate opened from the side it faces turns, so that it swings away from the player | `FenceGateBlock.useWithoutItem` |
| Which doors are wooden: the block tag `wooden_doors`. It holds the bamboo, crimson, warped and poplar doors, and no copper or iron door. Gates: the tag `fence_gates`. A villager also opens copper doors: its own tag, `mob_interactable_doors`, holds both | The game's data, 26.3 |
| When a villager opens a door, Paper raises `EntityInteractEvent` for it and leaves the door shut if a plugin cancels. It raises nothing for the closing | [Paper's patch to `InteractWithDoor`](https://github.com/PaperMC/Paper/blob/28f8027abbe02be5d3dff1b322c6fadbccb4d658/paper-server/patches/sources/net/minecraft/world/entity/ai/behavior/InteractWithDoor.java.patch) |

The game's mobs open no fence gate. For gates the ruling goes further than the game, and the door rules are used for them too.

## 4. Decisions

### D1. Planning a way through a door

**The search runs on the terrain "as if opened": a closed wooden door or fence gate is read with its open shape. The straight walk keeps the terrain as it is today.** There is no extra cost.

- The straight walk still stops at a closed door, so a search follows and the body goes through on a route.
- The core search does not change. Each adapter gives a second terrain, the one as if opened. On Paper the open shape comes from a copy of the block's data, set open, and its `getCollisionShape`: no block is changed to ask. An open leaf then stands in the way at the side of its cell, as it does in the world, so a body does not plan to walk through it from the side.
- **No diagonal.** The terrain as if opened answers no to a diagonal move (`Terrain#hasRoomAcross`) when a closed door or gate is in either cell or at either corner. The rule sits there because only the adapter knows what is a door.
- Not chosen: a new question on `Terrain` and a cost for doors. The game does without a cost, and heuristic M2 says to take the door.
- Not chosen: opening only what is on the straight line. It fails in a house with a turn in it.

### D2. Who decides and who acts

**A small class in the core, `DoorsOnTheWay`, decides from plain values. A port, `Doors`, acts: is there a closed one here that a hand may open, open it, close it, is anybody near it.** Paper writes the port with the behaviour. The NeoForge mod writes it when it has a walker (`docs/shared-core-design.md:56`).

- Not chosen: the rule in the Paper adapter. It would be written again for NeoForge.
- Not chosen: the errand. Following is no errand, and needs doors most.

### D3. When it opens and closes

Two cells matter on each tick. **From** is the cell the body stands in. **To** is the cell it walks to next: on a route the next cell of the route; walking straight, the next cell on the line to its leader; standing still, none.

**It opens** a closed door in either cell. Once per step of its way: if the door is shut again while the body is still on that step, by redstone, a plugin or a player, it is not opened again. The step then ends as any other that does not work out: after 40 ticks it is left out of the searches for 200.

**It remembers** a door that it opened, and a door in its From cell that another companion opened. **It closes** a remembered door once that is in neither cell and nobody is near: no player and no other companion within 2 blocks.

- **Somebody is near.** It tries again on the next ticks and does not stand and wait. Beyond 3 blocks it forgets the door and leaves it open. A player who was near is then the last one through, and closes it as between two players. A companion who was near and goes through has remembered it, and closes it.
- **A door that was open already,** opened by nobody of theirs, is not touched (question 1).
- A door that somebody shut or took away meanwhile is forgotten.

This is the game's rule with two changes: a player's way cannot be read, so being near is enough; and a held door is tried again instead of forgotten at once.

### D4. A stop in between

**The doors it remembers are kept with the body, not with the order.** Following, an errand or a stopped order make no difference: D3 goes on while the body is ticked.

**When the body goes from its place in one step, every remembered door is closed in that same step,** before it goes, unless somebody is near it. That is: on death, on removal, when it is put somewhere (brought to its owner, laid in a bed), and when the plugin stops (`paper/Respawn.java:38-40`, `paper/DemoCompanion.java:429-432`, `paper/FollowSteering.java:270-274`).

- A door in a chunk that is not loaded is left as it is, and no chunk is loaded to close it.
- After a crash of the server a door can stay open. That is accepted: it is one open door, and a saved list could shut a door that somebody opened since. To be looked at again if play shows it.

### D5. Double doors

**Only the leaf in the body's way.** This is what the game does for a player and for a villager. The body is 0.6 blocks wide and fits.

### D6. Protected places on Paper

**The adapter raises `EntityInteractEvent` before it opens, and leaves the door shut if a plugin cancels.** The step is then remembered as one it was stuck on, so the next searches go another way. With no other way, it asks again when that step comes back into the searches, no sooner than every 10 seconds. Nothing is raised for the closing.

- This follows the adapter's own rule: raise the event the server raises when something that is not a player does the same (`paper/BlockChanges.java:11-15`). For blocks that is `EntityChangeBlockEvent`; for doors it is this one.
- Whether plugins should be asked in the owner's name is an open product question already (`paper/BlockChanges.java:17-20`). It is one question for blocks and doors, and is not answered here.

### D7. Which doors

**The tags `wooden_doors` and `fence_gates`, and nothing else.** Copper and iron doors stay walls. The ruling says wooden, and the tag says which doors are. In leaving out copper doors the ruling is narrower than a villager, who opens them. Whether a wooden door is wired to redstone is not asked: a player opens it just the same.

### D8. What is seen and heard

A door opened by the companion must sound and swing as one opened by a player. The game plays the sound and raises a game event in `DoorBlock.setOpen`. Setting the block data through the Paper API does neither, as far as the API's documentation says (not verified by a run). The adapter plays the sound, raises the game event, and turns a gate away from the body as the game does.

## 5. Tests and checks, written first

Each is seen failing before its code is written, in the same pull request.

In the core, without a server:

| Rule | Test of |
|---|---|
| On a terrain where the door cell can be stood in, the way goes through it, and by the shorter way if there are two | `WayFinder` |
| A closed door in From or To is opened, once for each step. An open one is not | `DoorsOnTheWay` |
| Closed when it is in neither cell; not while somebody is near; tried again; forgotten beyond 3 blocks | `DoorsOnTheWay` |
| Two bodies in a row: the first opens and forgets, the second closes | `DoorsOnTheWay` |
| A door found open, opened by no companion, stays open | `DoorsOnTheWay` |
| The body dies, is removed, or is put somewhere: every remembered door is closed, but not one with somebody near | `DoorsOnTheWay` |
| A door that is gone, or that somebody closed meanwhile, is forgotten | `DoorsOnTheWay` |
| A refused door, or one that is shut again, is not opened a second time on that step | `DoorsOnTheWay` |

On a server, by the same names on both platforms once both have a walker:

| Check | Passes when |
|---|---|
| `way_terrain_opened_wooden_door_is_a_way` | As if opened: oak, bamboo and crimson doors and a gate are passed straight on, not on a diagonal and not through the open leaf from the side. A gate standing free is not passed on a diagonal either. Copper and iron doors are not passed. No block changed |
| `follow_opens_and_closes_a_wooden_door` | The owner is in a house with one door. The body reaches them, and the door is shut after |
| `follow_opens_and_closes_a_fence_gate` | The same with a pen |
| `follow_leaves_copper_and_iron_doors_shut` | The body says that it finds no way |
| `follow_opens_one_leaf_of_a_double_door` | The other leaf never moved |
| `follow_leaves_a_cancelled_door_shut` | A listener cancels; the door never opened, and the listener was asked no more than once in 200 ticks (Paper) |
| `door_closed_when_the_body_goes` | Shut after a death in the doorway, after a removal, after being brought to its owner, and after the companions are stopped |
| `door_opening_is_told_to_the_game` | A listener for the game event hears one opening and one closing, and a gate opens away from the body |

The sound is heard only in a client, so it is a case in the manual test plan.

The checks of today, `way_terrain_closed_door_is_a_wall` and `way_terrain_closed_gate_stops`, stay: the terrain as it is still calls both a wall.

## 6. Order of work

First, issue [#125](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/125): the way round moves to the core and is given its terrain. Until then a second terrain would have to be added in every place that builds one.

| # | Pull request | Proof |
|---|---|---|
| 1 | Core: `DoorsOnTheWay` and the port `Doors`. Nothing uses them yet | The unit tests |
| 2 | Paper: the terrain as if opened. Only its check uses it | The new terrain check; the two of today unchanged |
| 3 | Paper: the port `Doors`, the search as if opened, the event, the sound, and every closing of D3 and D4, in one change, so that no version opens doors that it does not close. Heuristics M7 and N1, the architecture description and the manual test plan change with it | The `follow_…` and `door_…` checks; a walk through a house and a pen, seen in a client |
| 4 | NeoForge: the same, when it has a walker | The same checks by the same names |

## 7. Question for the owner

1. The owner walks through a door and leaves it open, and the companion follows. Does it close the door behind them both? Until this is answered it closes only what a companion opened. A villager closes any door it walks through.

## 8. Standards alignment

| Element | Standard | Disposition | Reason |
|---|---|---|---|
| Opening and closing on the way | The game's `InteractWithDoor` | Adapt | A player's path cannot be read; gates are added by the ruling |
| Which doors | The game's block tags | Adapt | The tags for wooden doors and gates, not the villagers' own, which has copper doors and no gates. No list of our own to keep |
| Asking other plugins | Paper's `EntityInteractEvent` for a mob at a door | Adopt | The event the server itself raises |
| Core and adapters | Ports and Adapters | Adopt | As in the shared core design |
| How close to the game | [Decision record 4](decisions/0004-mechanics-fidelity-by-what-a-player-sees.md) | Adopt | A door is Visible: sound and swing as a player's |

**Measure:** the number of doors and gates that a companion opened and that stand open with nobody near, at the end of each `follow_…` and `door_…` check. The target is 0.
