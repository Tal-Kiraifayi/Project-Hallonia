# Terrain and going round in the core: design

- **Status:** Proposed. Nothing is built. No behaviour changes, with one exception that play does not reach: a world unloaded and loaded again under the same name (D7).
- **Answers:** [known issues](known-issues.md), row M9, issue [#125](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/125): "`BlockTerrain` is built in 10 places, helpers take the concrete type, and the `WayRound` state machine sits in the adapter. Inject `Terrain` and move `WayRound` to core."
- **Read at:** `main`, `6edfaf8a`. Paper classes are in `spikes/body-paper/src/main/java/dev/hallonia/spike/paper/`, core classes in `core/src/main/java/dev/hallonia/spike/core/`.

**Why it is worth doing now.** The mod cannot follow its owner yet. With `WayRound` in the core, it gets going round from the shared rules. [Decision 1](decisions/0001-core-module-now-port-types-later.md) names that moment as the time to lift port types.

## 1. What is there

| Fact | Where |
|---|---|
| The core has the port `Terrain`: eight questions about cells, in plain numbers. Two adapters answer it: `BlockTerrain` on Paper, `LevelTerrain` on NeoForge | `Terrain.java:20-62` |
| The core also has the port `Ground`, which gives the terrain of a world by its name. Both platforms answer it: `WorldGround` and `LevelGround` | `Ground.java:9-24` |
| A `BlockTerrain` is made in 10 places in production code: 7 in `WayRound`, 1 each in `ReachablePlace`, `TreeDrops` and `WorldGround` | `WayRound.java:154, 205, 227, 256, 269, 292, 359`; `ReachablePlace.java:30`; `TreeDrops.java:243`; `WorldGround.java:30` |
| `BlockTerrain` holds its world and nothing else, so it keeps no answer that could go stale | `BlockTerrain.java:121` |
| Everything `WayRound` decides with is in the core already: `Steps`, `StraightAhead`, `WayFinder`, `StuckSteps`, `SearchBackoff`, `LastStanding`, `Destination`, `Route`. Only the state machine that drives them is on Paper | `WayRound.java:3-12` |
| `WayRound`'s state machine has no unit test; `StrideTest` covers only its small `Stride` record. 16 server checks, and 4 more for long walks, cover it from outside | `WayRoundChecks.java:34-50`, `FollowFarChecks.java:30` |

What `WayRound` takes from Paper is little: where the body is, whether it is on the ground, the name of its world, and that world's game time.

## 2. The design

**D1. Reuse the port that hands out terrain.** `WayRound` is given a `Ground` and asks it for the terrain of the world its body is in, each time it needs one, as it makes a new `BlockTerrain` each time today. No new factory. If the ground has no such world, the body stands. A body is always in a loaded world, so this is a safe answer and not a path anyone takes.

**D2. One new question on `Terrain`: `hasRoomFrom`.** It asks whether a body can move straight from where it stands, not from a cell's middle, to a cell. `BlockTerrain` has it (`BlockTerrain.java:203`); `ReachablePlace` needs it, and `WayRound` needs `ReachablePlace`. `LevelTerrain` gets the same one line over the sweep it already has (`LevelTerrain.java:171`), and its unloaded-chunk check asks the question as Paper's does. A second port for one question would split two adapters that are kept as twins. Three grounds in the core's tests answer `Terrain` too and get it: `BlockWorld`, the wrapper in `FakeGround`, and the one in `StraightWayTest`. Two comments that say the mod has no such question are corrected (`BlockTerrain.java:61-62`, the mod's `UnloadedChunkCheck.java:19`).

**D3. `ReachablePlace` moves to the core.** It then uses only core types. Its rule, the nearest place the body can get to in one straight walk, is Hallonia's own.

**D4. `TreeDrops` stays on Paper.** Whether a block is a grown leaf is the game's to say. Its helper takes a `Terrain`, and asks the world itself whether the chunk is loaded, before it reads the leaf. `Terrain` needs no question for that.

**D5. The body, as the core sees it.** `BodyState` already says where a body stands. `WayRound` needs one thing more, so a small port extends it:

```java
/** A body that walks: where it stands, and whether it is on the ground. */
public interface WalkingBody extends BodyState {
    boolean isOnTheGround();
}
```

The mod's body, `MannequinBody`, answers it too, in the same change. It is a `BodyState` already and the game tells it whether it is on the ground. So the port is shaped by two platforms, as decision 1 asks.

**D6. The game's time is a `LongSupplier`.** Two reads need it, both for how long a stuck step is left out. Pull request [#332](https://github.com/Tal-Kiraifayi/Project-Hallonia/pull/332) gives `Loop` its clock the same way. The adapter supplies the time of the world the body is in. The other waits count calls, not time, and stay as they are.

**D7. Places are `Position`s.** The leader that `WayRound` is given, the leader it last searched for, a stride's aim, and the place that `ReachablePlace` starts from. `FollowSteering` turns Paper's `Location` into one, and a stride's aim back, each in one place; its two ways to pick a stride (`FollowSteering.java:47-53`) take a `Position` as well. `StrideTest` moves with the class and gives its places a world, since a `Position` has one. Three things must stay exactly as they are:

- The leader counts as moved when they are in another world or more than 2 blocks away, height counted (`WayRound.java:401-403`), or when there is no search to compare with. The distance is taken as today, not squared, so that nothing changes at the edge. A `Position` compares worlds by name where Paper compared the world itself. The two differ only if a world is unloaded and loaded again under the same name; then no new search is made for that reason alone.
- The words of each reason. The log shows them, and checks read them.
- What `FollowSteering` tells others: going round, no way, behind, and the count of searches.

**After it,** a `BlockTerrain` is made in 2 production places: `WorldGround`, and `TreeDrops`, a Paper class that reads its own world. The checks make their own, as now.

## 3. The state machine, as the unit tests must hold it

These rows are read from today's code, before the move. The tests take their expected values from here, not from the moved class. "Search" ends in one of the rows X1 to X7. "Its standing cell" is the cell its middle is in, if a body can stand there; else the first cell below that it can stand in, if every cell on the way down has room for it. In the air it looks a safe drop and one cell down; on the ground a safe drop down, and only if the cell its middle is in has room too (`WayRound.java:413-436`).

| Row | In | When | Then | Lines |
|---|---|---|---|---|
| S1 | Straight | It has a standing cell, the next step is open, it makes headway | Walks at the leader, no jump | 204-216 |
| S2 | Straight | In the air, no standing cell | Walks at the leader, where they are now, no jump | 207-208 |
| S2a | Straight | In the air, its feet below the floor it last stood on, over a lower cell, a block or more above it | Walks at the middle of that lower cell, no jump, no search, as on a route. In a jump its feet are above that floor. The cell it last stood in is remembered, its floor is read anew on each tick. Not in the move: it came with #42, which mends HAL-DEF-7 | `isFallingInto` |
| S3 | Straight | On the ground, no standing cell | Search | 208 |
| S4 | Straight | The next step is not one it can take | Search | 211-213 |
| S5 | Straight | No headway, and the step ahead is a climb | Walks at the leader and jumps | 217-220 |
| S6 | Straight | No headway, and no climb ahead | Search, unless it is falling: off the ground, the cell its feet are in not water by `Terrain.isWater`, and lower than a tick ago. Then it walks at the leader, no jump, no search, and is judged again when it is down. Going up in a jump it searches; the way down of a jump is a fall. Sinking in kelp or a bubble column, which it does not name water, is a fall on every tick of the way down. S2a, S4 and S5 come first, in a fall too. The exception was not in the move: it came with #42 | 222 |
| R1 | On a route | The leader has moved: by the rule of D7, against where they were at the last search | Search | 226-228, 401-403 |
| R2 | On a route | Cells are reached: each less than 0.5 across from its middle, and down after a drop | Every cell reached is passed in the same tick. The 40 ticks start over, and this tick is the first of them for the cell that is next | 230-237, 248-250 |
| R3 | On a route | The last cell is reached, and the route led to the leader | As E3, then as in Straight, in the same tick and as if it made headway, even if it makes none: with a climb ahead that is S1, not S5 | 253-259 |
| R4 | On a route | The last cell is reached, and the route only led towards them | Search; the count of stuck routes starts over | 254-256 |
| R5 | On a route | More than 40 ticks on one cell | That step is left out, and one more stuck route is counted. With 5 or more counted and a standing cell: no way, "stuck on N routes in a row", with the count. Otherwise search | 237-238, 266-275 |
| R6 | On a route | None of these | Walks at the cell's middle. It jumps only if the step needs a jump and, besides, it makes no headway or is less than 1.2 across from the middle. Being near is not enough on a step that needs none | 240, 277-281 |
| B1 | Walking back | It stands, less than 0.2 across from the cell's middle | Search | 362-365 |
| B2 | Walking back | More than 40 ticks, and it stands | Search | 366-367 |
| B3 | Walking back | More than 40 ticks, and it does not stand | No way: "not back where it can stand after 40 ticks" | 366-368 |
| B4 | Walking back | None of these | Walks at that cell's middle, with the jump rule of R6 | 370 |
| W1 | No way, or behind | The leader has moved, by the rule of D7. That is so on every tick, too, if there was no search since it last started over (E3), as when it gave up in X2 or B3 before one | The length of the wait goes back to 40 ticks; the ticks already waited still count. Then W2 or W3 | 288-290, 401-403 |
| W2 | No way, or behind | It has waited that long since it last searched or gave up | Search | 291-293 |
| W3 | No way, or behind | It has not | Stands | 294 |
| X1 | Search | In the air, no standing cell | Stands; the mode stays | 302-304 |
| X2 | Search | On the ground, no standing cell | Walks back to the cell it last stood in, if a body can still stand there; else to the nearest it can get to. Its first stride is an entry (below). With neither, no way: "nowhere it can stand within reach". The wait's length does not change | 304, 342-355 |
| X3 | Search | The outcome is TOWARDS, with no steps: the leader is beyond the search's reach, and nothing gets it nearer | Behind: "no way nearer after looking at N cells"; one more search that found nothing | 313-317 |
| X4 | Search | The outcome is NO_ROUTE | No way: "no route after looking at N cells"; one more search that found nothing | 318-322 |
| X5 | Search | The outcome is OUT_OF_BUDGET | No way: "out of budget after looking at N cells"; one more search that found nothing | 318-322 |
| X6 | Search | The outcome is FOUND, with no steps | Straight, to the middle of the cell it is in, no jump; the wait goes back to 40 | 325-329 |
| X7 | Search | The outcome is FOUND or TOWARDS, with steps | On the route, its first cell; the wait goes back to 40. Its first stride is an entry (below) | 330-334 |
| E1 | Any | Told that its leader is out of every reach | Behind | 180-185 |
| E2 | Behind, from E1 | Asked for a stride again | As E3, then as in Straight | 189-191 |
| E3 | Any | The walk ends, or it is told to forget | Straight; the route, the last search, the wait's length, the count of stuck routes and the step it was last stuck on (which a reason names) start over. The steps left out stay left out | 169-177 |
| E4 | Any | The body was put somewhere | Where it last stood is forgotten, then as E3 | 160-163 |
| N1 | Any, each tick it follows or walks to a spot | Its middle is in a cell where a body can stand | That cell is remembered as the last it stood in. In a cell where it cannot stand the memory stays. Before either, on every such tick: if its middle is more than 1 block across from where it was at the last look, it was put there, and the memory is forgotten (`LastStanding.java:24`) | 150-157 |

Four things are easy to get wrong:

- **An entry.** The first stride back (X2) and the first on a route (X7) are taken as if it made headway, whatever the walker says on that tick (`WayRound.java:334`, `:354`). So on a step that needs a jump, 1.2 or more from the cell's middle, it does not jump on that tick even if it makes no headway; from the next tick on R6 and B4 hold. R3 does the same (`:259`). A copy that hands on "no headway" there behaves differently.
- **The length of the wait** after a search that found nothing (X3 to X5): 40 ticks after the first, then 80, 160, 320, and 400 from the fifth on. "The first" is the first since the wait went back to 40 by W1, X6, X7 or E3 (`SearchBackoff.java:23-33`).

- **Stuck routes** start over in R4 and in E3, and nowhere else: not when a cell is reached (R2), not with a new route after R1, and not when a search ends in walking straight (X6).
- **Searches,** which checks read, are counted in X3 to X7 only: X1 and X2 end before the way-finder is asked (`WayRound.java:306`).

**Nobody checks these today:** S2, R5, B2, B3, X1, X3, X5, X6, E4, and in X2 both the walk to the nearest place and the end with nowhere to go. No server check names them, and no unit test can reach them while the class needs a Paper body. For S6 no check was found that means to reach it. A note in the class says "Tested headless" of the stuck clock (`WayRound.java:47`); no such check was found. Another says it of telling a body in the air (`:52-53`). The checks that jump and drop probably pass through that, but none was found for a body in the air with nowhere to land. The pull request that moves the class corrects the first note and narrows the second.

## 4. The order of the work

Each pull request changes no behaviour, but for the exception in D7. Each is shown by the unit tests, and by the same server checks with the same results before and after it.

| # | Change | Shown by |
|---|---|---|
| 1 | `hasRoomFrom` joins `Terrain`, on both platforms and in the core's test grounds. `ReachablePlace` moves to the core with unit tests, public, with its platform notes, and takes a `Terrain` and a `Position`; `WayRound` turns its `Location` into one where it asks (`WayRound.java:345`). The helpers of `WayRound` and `TreeDrops` take `Terrain` | Unit tests; `terrain_refuses_an_unloaded_chunk` on both platforms; `gather_straight_way_reads_no_unloaded_chunk_and_loads_none`; `follow_from_inside_a_fence_cell` |
| 2 | `WayRound` moves to the core, in two commits. First, where it is, it takes `WalkingBody`, `Ground`, the time and `Position`s, and `FollowSteering` converts; `StrideTest` changes in the same commit, or it does not compile. After that commit the class names no Paper type. Then the file and `StrideTest` move, and what `FollowSteering` uses of it becomes public (the class, its `Stride`, its `Mode`), with a unit test for every row of section 3. The documents that call it a Paper class change with it: the [architecture description](architecture.md) and the table of ports in the [shared core design](shared-core-design.md). M9 closes | The unit tests; for each case that nobody checks today, a broken copy of the class that makes its test fail; `WayRoundChecks`, `FollowFarChecks`, `FollowProofChecks` and `gather_walks_round_to_a_drop_behind_the_trunk` |

Both need a run of the server checks, so neither can be finished while the computer that runs them is in use.

The [door design](https://github.com/Tal-Kiraifayi/Project-Hallonia/pull/373) puts its rule beside `WayRound` and waited for pull request 2; it is built on Paper since (issue 45).

## 5. What was weighed

| Choice | Not taken, and why |
|---|---|
| `Ground` hands out the terrain | A function from world to terrain given to `WayRound`: a second way to ask what `Ground` answers. One terrain made per tick and handed down: fewer objects, but every signature grows, and nothing shows a cost today |
| `WayRound` moves | Leaving it on Paper and only giving it its terrain: the mod would need a copy |
| One class with a `switch` over five modes | A class for each mode (the State pattern): five more types for the same rules. To be looked at again if a mode is added |

## 6. Measures

| Measure | Today | After |
|---|---|---|
| Production places that make a `BlockTerrain` | 10 | 2 |
| Methods outside `BlockTerrain` that take one | 6 | 0 |
| Rows of section 3 with a unit test | 0 of 31 | 31 of 31 |

## 7. Standards

| Element | Standard | Disposition |
|---|---|---|
| Terrain, ground and body behind interfaces | Ports and Adapters; the dependency rule | Adopt |
| Handing `WayRound` what it needs | Dependency injection | Adopt |
| Moving a class with its behaviour kept | Refactoring: move class (Fowler) | Adopt |
| Expected values written down from the old code first | Characterization test (Feathers) | Adapt: the old class cannot run without a server, so the rows were read, not recorded |
