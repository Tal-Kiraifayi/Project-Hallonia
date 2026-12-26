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
| A closed fence gate is a wall by its shape: 1.5 blocks tall | `paper/BlockTerrain.java:33-41` |
| The NeoForge mod restates the same rules in `LevelTerrain`. It has no walker yet, so nothing there would open a door | `neoforge/LevelTerrain.java:306-308`, `docs/shared-core-design.md:54` |
| `WayRound` walks straight while the next step is allowed, and searches when it is not | `paper/WayRound.java:201-227` |
| A step the body was stuck on is left out of the searches for 200 ticks | `core/StuckSteps.java:17` |

So an owner in a house with one closed door cannot be reached, and the companion says that it cannot find a way.

## 3. What the game does

The game has this behaviour already: villagers open doors on their way and close them behind them. This design takes its rules over where they fit.

| Rule of the game | Where |
|---|---|
| A closed door that the body may open is planned through at no extra cost, and never crossed or passed on a diagonal | `PathType.WALKABLE_DOOR`, `WalkNodeEvaluator` |
| The door is opened when it is in the cell the body comes from or goes to. The place is remembered | `InteractWithDoor.create` |
| A remembered door is closed once it is in neither cell. It is left open, and forgotten, if it is more than 3 blocks from the body, or if another mob of the same kind within 2 blocks of it is coming through | `InteractWithDoor.closeDoorsThatIHaveOpenedOrPassedThrough` |
| Opening by hand moves one leaf only. The other leaf of a double door stays as it is, and no door closes by itself | `DoorBlock.useWithoutItem` |
| Redstone moves a door only when its power changes. In between, a hand can open and close a wired wooden door | `DoorBlock.neighborChanged` |
| A gate opened from the side it faces turns, so that it swings away from the player | `FenceGateBlock.useWithoutItem` |
| Which doors are wooden: the block tag `wooden_doors`. It holds the bamboo, crimson and warped doors, and no copper or iron door. Gates: the tag `fence_gates` | The game's data, 26.1.2 |
| When a villager opens a door, Paper raises `EntityInteractEvent` for it and leaves the door shut if a plugin cancels. It raises nothing for the closing | [Paper's patch to `InteractWithDoor`](https://github.com/PaperMC/Paper/blob/28f8027abbe02be5d3dff1b322c6fadbccb4d658/paper-server/patches/sources/net/minecraft/world/entity/ai/behavior/InteractWithDoor.java.patch) |

The game's mobs open no fence gate. For gates the ruling goes further than the game, and the door rules are used for them too.

## 4. Decisions

### D1. Planning a way through a door

**The search runs on the terrain "as if opened": a closed wooden door or fence gate is read with its open shape. The straight walk keeps the terrain as it is today.** A step into or out of such a cell is straight, never diagonal. There is no extra cost.

- The straight walk still stops at a closed door, so a search follows and the body goes through on a route, where the opening belongs.
- The core search does not change. Each adapter gets one flag on its terrain.
- Not chosen: a new question on `Terrain` and a cost for doors. The game does without a cost, and heuristic M2 says to take the door.
- Not chosen: opening only what is on the straight line. It fails in a house with a turn in it.

### D2. Who decides and who acts

**A small class in the core, `DoorsOnTheWay`, decides from plain values. A port, `Doors`, acts: is there a closed one here that a hand may open, open it, close it, is anybody near it.** Paper writes the port with the behaviour. The NeoForge mod writes it when it has a walker (`docs/shared-core-design.md:56`).

- Not chosen: the rule in the Paper adapter. It would be written again for NeoForge.
- Not chosen: the errand. Following is no errand, and needs doors most.

### D3. When it closes

**The game's rule, with two changes.** On each tick, a door the body opened is closed once it is in neither the cell the body comes from nor the one it goes to, and no player and no companion is within 2 blocks of it.

- First change: the game looks for others of the same kind with a path through the door. A player's path cannot be read, so being near is enough.
- Second change: a door that is held open for somebody is tried again on the next ticks, and forgotten only when the body is more than 3 blocks away. So the body does not stand and wait. An owner who follows it through is the last one through and closes the door, as between two players.
- A door that was open already is not touched (question 1).

### D4. A stop in between

**The doors it opened are kept with the body, not with the order.** Following, an errand or a stopped order make no difference: the rule of D3 goes on while the body is ticked. When the body dies or is removed, or the plugin stops, every remembered door is closed in the same step (`paper/Respawn.java:38-40`, `paper/DemoCompanion.java:429-432`).

- After a crash of the server a door can stay open. That is accepted: it is one open door, and a saved list could shut a door that somebody opened since. To be looked at again if play shows it.

### D5. Double doors

**Only the leaf in the body's way.** This is what the game does for a player and for a villager. The body is 0.6 blocks wide and fits.

### D6. Protected places on Paper

**The adapter raises `EntityInteractEvent` before it opens, and leaves the door shut if a plugin cancels.** The step is then remembered as one it was stuck on, so the next searches go another way. Nothing is raised for the closing.

- This follows the adapter's own rule: raise the event the server raises when something that is not a player does the same (`paper/BlockChanges.java:11-15`). For blocks that is `EntityChangeBlockEvent`; for doors it is this one.
- Whether plugins should be asked in the owner's name is an open product question already (`paper/BlockChanges.java:17-20`). It is one question for blocks and doors, and is not answered here.

### D7. Which doors

**The tags `wooden_doors` and `fence_gates`, and nothing else.** Copper and iron doors stay walls. The ruling says wooden, and the game's own list says what that is. Whether a wooden door is wired to redstone is not asked: a player opens it just the same.

### D8. What is seen and heard

A door opened by the companion must sound and swing as one opened by a player. The game plays the sound and raises a game event in `DoorBlock.setOpen`. Setting the block data through the Paper API does neither, as far as the API's documentation says (not verified by a run). The adapter plays the sound itself, and turns a gate away from the body as the game does.

## 5. Tests and checks, written first

Each is seen failing before its code is written, in the same pull request.

In the core, without a server:

| Rule | Test of |
|---|---|
| On a terrain where the door cell can be stood in, the way goes through it, and by the shorter way if there are two | `WayFinder` |
| A door in the cell gone to, or come from, is opened. An open one is not touched and not remembered | `DoorsOnTheWay` |
| Closed when it is in neither cell; not while somebody is near; tried again; forgotten beyond 3 blocks | `DoorsOnTheWay` |
| Death, removal and stop close every remembered door | `DoorsOnTheWay` |
| A door that is gone, or that somebody closed meanwhile, is forgotten | `DoorsOnTheWay` |
| A refused door is reported, so that its step is left out | `DoorsOnTheWay`, `StuckSteps` |

On a server, by the same names on both platforms once both have a walker:

| Check | Passes when |
|---|---|
| `way_terrain_opened_wooden_door_is_a_way` | As if opened: oak, bamboo and crimson doors and a gate are passed straight on, not on a diagonal. Copper and iron doors are not |
| `follow_opens_and_closes_a_wooden_door` | The owner is in a house with one door. The body reaches them, and the door is shut after |
| `follow_opens_and_closes_a_fence_gate` | The same with a pen |
| `follow_leaves_copper_and_iron_doors_shut` | The body says that it finds no way |
| `follow_opens_one_leaf_of_a_double_door` | The other leaf never moved |
| `follow_leaves_a_cancelled_door_shut` | A listener cancels; the door never opened (Paper) |
| `door_closed_when_the_body_goes` | Shut after a death in the doorway and after a removal |

The checks of today, `way_terrain_closed_door_is_a_wall` and `way_terrain_closed_gate_stops`, stay: the terrain as it is still calls both a wall.

## 6. Order of work

| # | Pull request | Proof |
|---|---|---|
| 1 | Core: `DoorsOnTheWay` and the port `Doors` | Its unit tests |
| 2 | Paper: the terrain as if opened | The new terrain check; the two of today unchanged |
| 3 | Paper: the port `Doors`, the search as if opened, the event and the sound | The `follow_…` checks |
| 4 | Paper: closing on death, removal and stop | `door_closed_when_the_body_goes` |
| 5 | Documents: heuristics M7 and N1, the architecture description, the manual test plan | A walk through a house and a pen, seen in a client |
| 6 | NeoForge: the same, when it has a walker | The same checks by the same names |

Number 2 changes `BlockTerrain`. It comes after the terrain is passed in rather than built in each place (issue 125), or the flag is added in every place that builds one.

## 7. Question for the owner

1. The owner walks through a door and leaves it open, and the companion follows. Does it close the door behind them both? Until this is answered it closes only what it opened itself. A villager closes both.

## 8. Standards alignment

| Element | Standard | Disposition | Reason |
|---|---|---|---|
| Opening and closing on the way | The game's `InteractWithDoor` | Adapt | A player's path cannot be read; gates are added by the ruling |
| Which doors | The game's block tags | Adopt | No list of our own to keep |
| Asking other plugins | Paper's `EntityInteractEvent` for a mob at a door | Adopt | The event the server itself raises |
| Core and adapters | Ports and Adapters | Adopt | As in the shared core design |
| How close to the game | [Decision record 4](decisions/0004-mechanics-fidelity-by-what-a-player-sees.md) | Adopt | A door is Visible: sound and swing as a player's |

**Measure:** the number of doors and gates left open at the end of each `follow_…` check. The target is 0.
