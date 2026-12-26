# Terrain and going round in the core: design

- **Status:** Proposed. Nothing is built. No behaviour changes.
- **Answers:** [known issues](known-issues.md), row M9, issue [#125](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/125): "`BlockTerrain` is built in 10 places, helpers take the concrete type, and the `WayRound` state machine sits in the adapter. Inject `Terrain` and move `WayRound` to core."
- **Read at:** `main`, `6edfaf8a`. Paper classes are in `spikes/body-paper/src/main/java/dev/hallonia/spike/paper/`, core classes in `core/src/main/java/dev/hallonia/spike/core/`.

**Why it is worth doing now.** The mod cannot follow its owner yet. With `WayRound` in the core, it gets going round from the shared rules. [Decision 1](decisions/0001-core-module-now-port-types-later.md) names that moment as the time to lift port types.

## 1. What is there

| Fact | Where |
|---|---|
| The core has the port `Terrain`: eight questions about cells, in plain numbers. Two adapters answer it: `BlockTerrain` on Paper, `LevelTerrain` on NeoForge | `Terrain.java:20-62` |
| The core also has the port `Ground`, which gives the terrain of a world by its name. Both platforms answer it: `WorldGround` and `LevelGround` | `Ground.java:9-24` |
| `new BlockTerrain` stands in 10 places in production code: 7 in `WayRound`, 1 each in `ReachablePlace`, `TreeDrops` and `WorldGround` | `WayRound.java:154, 205, 227, 256, 269, 292, 359`; `ReachablePlace.java:30`; `TreeDrops.java:243`; `WorldGround.java:30` |
| `BlockTerrain` holds its world and nothing else, so it keeps no answer that could go stale | `BlockTerrain.java:121` |
| Everything `WayRound` decides with is in the core already: `Steps`, `StraightAhead`, `WayFinder`, `StuckSteps`, `SearchBackoff`, `LastStanding`, `Destination`, `Route`. Only the state machine that drives them is on Paper | `WayRound.java:3-12` |
| `WayRound` has no unit test. 16 server checks and 4 more for long walks cover it from outside | `WayRoundChecks.java:38-53`, `FollowFarChecks.java:30` |

What `WayRound` takes from Paper is little: where the body is, whether it is on the ground, the name of its world, and that world's game time.

## 2. The design

**D1. Reuse the port that hands out terrain.** `WayRound` is given a `Ground` and asks it for the terrain of the world its body is in, each time it needs one, as it makes a new `BlockTerrain` each time today. No new factory. If the ground has no such world, the body stands. A body is always in a loaded world, so this is a safe answer and not a path anyone takes.

**D2. One new question on `Terrain`: `hasRoomFrom`.** It asks whether a body can move straight from where it stands, not from a cell's middle, to a cell. `BlockTerrain` has it (`BlockTerrain.java:203`); `ReachablePlace` needs it, and `WayRound` needs `ReachablePlace`. `LevelTerrain` gets the same one line over the sweep it already has (`LevelTerrain.java:171`), and its unloaded-chunk check asks the question as Paper's does. A second port for one question would split two adapters that are kept as twins.

**D3. `ReachablePlace` moves to the core.** It then uses only core types. Its rule, the nearest place the body can get to in one straight walk, is Hallonia's own.

**D4. `TreeDrops` stays on Paper.** Whether a block is a grown leaf is the game's to say. Its helper takes a `Terrain`, and asks the world itself whether the chunk is loaded, before it reads the leaf. `Terrain` needs no question for that.

**D5. The body, as the core sees it.** `BodyState` already says where a body stands. `WayRound` needs one thing more, so a small port extends it:

```java
/** A body that walks: where it stands, and whether it is on the ground. */
public interface WalkingBody extends BodyState {
    boolean isOnTheGround();
}
```

**D6. The game's time is a `LongSupplier`.** Two reads need it, both for how long a stuck step is left out. Pull request [#332](https://github.com/Tal-Kiraifayi/Project-Hallonia/pull/332) gives `Loop` its clock the same way. The adapter supplies the time of the world the body is in. The other waits count calls, not time, and stay as they are.

**D7. A stride's aim is a `Position`.** `FollowSteering` turns it into Paper's `Location` in one place. Three things must stay exactly as they are:

- The leader counts as moved when they are in another world or more than 2 blocks away, height counted (`WayRound.java:401-403`). A `Position` compares worlds by name where Paper compared the world itself. The two differ only if a world is unloaded and loaded again under the same name; then no new search is made for that reason alone.
- The words of each reason. The log shows them, and checks read them.
- What `FollowSteering` tells others: going round, no way, behind, and the count of searches.

**After it,** `new BlockTerrain` stands in 2 production places: `WorldGround`, and `TreeDrops`, a Paper class that reads its own world. The checks make their own, as now.

## 3. The state machine, as the unit tests must hold it

These rows are read from today's code, before the move. The tests take their expected values from here, not from the moved class. "Search" ends in one of the rows X1 to X6.

| Row | In | When | Then | Lines |
|---|---|---|---|---|
| S1 | Straight | It stands in a cell, the next step is open, it makes headway | Walks at the leader | 204-216 |
| S2 | Straight | In the air, nowhere to land within a safe drop | Keeps on as it is | 207-208 |
| S3 | Straight | On the ground where it cannot stand | Search | 208 |
| S4 | Straight | The next step is not one it can take | Search | 211-213 |
| S5 | Straight | No headway, and the step ahead is a climb | Walks at the leader and jumps | 217-220 |
| S6 | Straight | No headway, and no climb ahead | Search | 222 |
| R1 | On a route | The leader has moved more than 2 blocks since the search | Search | 226-228 |
| R2 | On a route | A cell is reached: within 0.5 across, and down after a drop | The next cell | 230-233, 248-250 |
| R3 | On a route | The last cell is reached, and the route led to the leader | Straight, in the same tick | 253-259 |
| R4 | On a route | The last cell is reached, and the route only led towards them | Search; the count of stuck routes starts over | 254-256 |
| R5 | On a route | More than 40 ticks on one cell | That step is left out. At the 5th such route in a row, standing in a cell: no way. Otherwise search | 237-238, 266-275 |
| B1 | Walking back | It stands, within 0.2 of the cell's middle | Search | 362-365 |
| B2 | Walking back | More than 40 ticks, and it stands | Search | 366-367 |
| B3 | Walking back | More than 40 ticks, and it does not stand | No way: "not back where it can stand after 40 ticks" | 366-368 |
| W1 | No way, or behind | The leader has moved | The wait starts over at 40 ticks | 288-290 |
| W2 | No way, or behind | The wait is up | Search | 291-293 |
| X1 | Search | In the air, nowhere to land | Stands; the mode stays | 302-304 |
| X2 | Search | On the ground where it cannot stand | Walks back to the cell it last stood in, else to the nearest it can get to; with neither, no way: "nowhere it can stand within reach" | 304, 342-355 |
| X3 | Search | The leader is beyond the search's reach, and nothing gets it nearer | Behind: "no way nearer"; the next wait doubles | 313-317 |
| X4 | Search | No route, and nothing gets it nearer | No way; the next wait doubles | 318-322 |
| X5 | Search | A route with no steps | Straight, to the middle of the cell it is in | 325-329 |
| X6 | Search | A route with steps | On the route | 330-334 |
| E1 | Any | Told that its leader is out of every reach | Behind | 180-185 |
| E2 | Behind, from E1 | Asked for a stride again | Everything is forgotten, then as in Straight | 189-191 |
| E3 | Any | The walk ends, or it is told to forget | Straight; route, wait and stuck routes start over. The steps left out stay left out | 169-177 |
| E4 | Any | The body was put somewhere | Where it last stood is forgotten, then as E3 | 160-163 |

**Nobody checks these today:** S2, R5, B2, B3, X1, X3, X5 and E4, and the end of X2 with nowhere to go. No server check names them, and no unit test can reach them while the class needs a Paper body. The class's note calls its stuck clock "Tested headless" (`WayRound.java:47`); no such check was found. The pull request that moves the class corrects the note.

## 4. The order of the work

Each pull request changes no behaviour. Each is shown by the unit tests, and by the same server checks with the same results before and after it.

| # | Change | Shown by |
|---|---|---|
| 1 | `hasRoomFrom` joins `Terrain`, on both platforms and in the core's test ground. `ReachablePlace` moves to the core with unit tests. The helpers of `WayRound` and `TreeDrops` take `Terrain` | Unit tests; `terrain_refuses_an_unloaded_chunk` on both platforms; `gather_straight_way_reads_no_unloaded_chunk_and_loads_none`; `follow_from_inside_a_fence_cell` |
| 2 | `WayRound` moves to the core, in two commits: first it takes `WalkingBody`, `Ground` and the time where it is; then the file moves, with a unit test for every row of section 3. M9 closes | The unit tests; for each of the nine unchecked cases a broken copy of the class that makes its test fail; `WayRoundChecks` and `FollowFarChecks` |

Both need a run of the server checks, so neither can be finished while the computer that runs them is in use.

The [door design](https://github.com/Tal-Kiraifayi/Project-Hallonia/pull/373) puts its rule beside `WayRound` and waits for pull request 2.

## 5. What was weighed

| Choice | Not taken, and why |
|---|---|
| `Ground` hands out the terrain | A function from world to terrain given to `WayRound`: a second way to ask what `Ground` answers. One terrain made per tick and handed down: fewer objects, but every signature grows, and nothing shows a cost today |
| `WayRound` moves | Leaving it on Paper and only giving it its terrain: the mod would need a copy |
| One class with a `switch` over five modes | A class for each mode (the State pattern): five more types for the same rules. To be looked at again if a mode is added |

## 6. Measures

| Measure | Today | After |
|---|---|---|
| Production places with `new BlockTerrain` | 10 | 2 |
| Methods outside `BlockTerrain` that take one | 6 | 0 |
| Rows of section 3 with a unit test | 0 of 26 | 26 of 26 |

## 7. Standards

| Element | Standard | Disposition |
|---|---|---|
| Terrain, ground and body behind interfaces | Ports and Adapters; the dependency rule | Adopt |
| Handing `WayRound` what it needs | Dependency injection | Adopt |
| Moving a class with its behaviour kept | Refactoring: move class (Fowler) | Adopt |
| Expected values written down from the old code first | Characterization test (Feathers) | Adapt: the old class cannot run without a server, so the rows were read, not recorded |
