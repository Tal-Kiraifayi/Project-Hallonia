# What a search for a way costs, and how to bound it

- **Status:** Proposed. Slice 1 is built (#463) and measured: KEEP (section 4); section 6 is asked. Issue
  [#458](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/458).
- **Why:** 25 companions that search in one tick for a way that doesn't exist take 423 to 704 ms (**Tested**: [the
  server-time measurement](server-time-measurement-design.md), section 5b; HAL-DEF-24 in
  [known-issues.md](known-issues.md)). The mark is 25 ms, a server tick 50 ms.
- **Labels:** **Verified** is read in the source or page named, **Tested** seen in a run, **Hypothesis** neither. Code
  read on `main`, `8f93e39c`. Limits without a source are own.

## 1. One search

- **A failed search is the dear one.** It looks at everything within reach, up to 2,000 cells (`MOST_EXPANDED`); 1,989
  in the scene (Tested).
- **It costs about 17 to 28 ms (Hypothesis):** the interval above divided by 25.

**What a cell reads,** counted from the code for flat open ground (Verified; edges and walls differ):

- **Today 464 block states:** 16 questions for a floor at 16 reads, 8 for room at 8, 4 sides at 12 and 4 corners at 24.
- **With the memory 168:** one floor (16), one room (8), and the edges as before (144).

Each call on Paper's `Block` is taken as one read (Verified in `CraftBlock`, [Paper's `main` at
`3e9f9805`](https://github.com/PaperMC/Paper/tree/3e9f9805c77372666feb7ad6dca14d9b50855581), not the build measured).
Chunk look-ups and a shape's own reads are left out. That time follows reads is a Hypothesis.

## 2. Who searches, and how often

All go through `WayRound.search` (Verified):

- **Following,** one a tick: the straight step is closed, or no headway; on a route, the owner moved over 2 blocks; with
  no way, after 40 ticks, doubling to 400.
- **A drop behind something solid** (`TreeDrops`), one: the same, for 80 ticks at most.
- **Beds, then guard posts** (`Sleep`), **up to six:** a tick has up to 8 steps, and a failed search doesn't end it.
- **None:** fighting, other gathering, harvest, crafting (`closeIn`). The mod: a check only.

**The night's six (Verified in the code, never run):** two beds have failed, and it walks to the third. In one tick that
fails, the fourth is chosen and fails, a post is chosen, and four posts fail: eight steps, up to 12,000 cells.
If each cost what the scene's did, 102 to 169 ms (Hypothesis).

- **Today an owner has one companion** (`CompanionSession`). A closed door is a wall, so an owner indoors can cost a
  failed search every 40 ticks if its wait is reset each time (else up to 400).
- **Several at once:** by chance, or as owners go to bed together; how often isn't known. Likelier with M-02 (5
  Minion sessions for a connection, up to 25 bots).

## 3. The known ways

| Way, standard name | Source | For us |
|---|---|---|
| Remember answers: memoisation, a caching Proxy (GoF) | [1], 17.10, is close; the game's `WalkNodeEvaluator` does it | **Slice 1** |
| Limit searches in a tick: admission control, FIFO queue | [1], 17.11.1: a queue for short ones, one for long | Slices 2 (no queue), 3 |
| See early that the goal is shut in: a flood from it, or zones | [1], 17.11: prefers zones | Later: 99 cells in the scene, not 1,989 |
| A budget of cells a tick: time slicing | Unity: 100 nodes a frame by default [2] | Later: answers can be stale |
| Fewer cells | The game: 256 for a usual mob (`PathNavigation`) | No: longer ways are lost |
| Another thread, from a snapshot | `ChunkSnapshot` has no collision shapes [3]; reading the world from async tasks is unsafe [4] | No: main thread (G-08; no decision record) |

## 4. Slice 1: the memory

**`RememberedTerrain`, in core:** a `Terrain` that keeps the answers of `standingHeight`, `hasRoom` and `hasRoomAcross`.
`WayFinder.find` makes one, uses it and drops it. Nothing passes to the next search.

- **Three maps,** one for each question; "empty" and "no" are kept too.
- **Keys:** the cell; for an edge also the signed direction and the exact feet height. Both ends are not taken as the
  same: the port doesn't promise it.
- **Condition,** written at `WayFinder.find`: terrain, destination and left-out steps don't change during one `find`.
  Both callers (`WayRound.java:369`, `CoreRoute.java:19`) keep it today; another `Terrain`, or a mod's block, could
  break it.
- `find` gets a sibling without memory, for tests and measurement only.
- **Expected (Hypothesis):** 64% fewer reads. If time follows, 17 to 28 ms become 6.1 to 10.2 ms. The memory's 32
  look-ups a cell, at 50 ns (a scenario), add 3.2 ms for 1,989 cells: 9 to 13 ms.
- **Counted (Tested, one untimed run on one PC, #463 at 52909733):** one "No way" search asks the world 24,813 times for a standing height without the memory and 2,081 with it; 13,264 against 2,068 for room; 11,820 across an edge in both. 49,897 questions fall to 15,969. Reads inside them and time are not counted.
- **Not promised: the mark.** 25 at once stay far over it: about 25 times 9.7 ms, about 240 ms (the one-search time with
  the memory at 25 in a row, 9,685,517 ns, times 25: a projection, Hypothesis).
- **Measured (Tested: GitHub run 52094198573, trial/search-cost, on af45dfc2, twelve time jobs and one count job, judged by `spikes/search_cost.py`: KEEP; GitHub's machines, staged scenes):** ratio of the time with the memory to that without, the interval over the jobs. One search at a time: no_way 0.553 to 0.597, long_way 0.526 to 0.546, uneven 0.514 to 0.539, small_pen 0.564 to 0.601. 25 in a row: no_way 0.525 to 0.558, long_way 0.511 to 0.534, uneven 0.492 to 0.517, small_pen 0.462 to 0.481. Faster everywhere; no place more than 5% slower. One failed search takes 40 to 45% less time (25 in a row: 44 to 47%). One "No way" search with the memory, median of each job: interval 8.733 to 12.695 ms (about 11 ms against 18.5 ms without, over all samples). Twice its upper end, 25.390 ms, is a projection, not two searches measured together: inconclusive against 25 ms. These are staged scenes (no_way expanded 1,496 cells), not the server-time scene's 1,989, so nothing here says what 25 companions cost against the mark.

**Unit tests,** each with its fault:

- One search asks the world for each answer once. (Nothing remembered.)
- A block changed between two searches changes the second. (Memory kept too long.)
- Same route and number of cells with and without, in every world of `WayFinderTest`. (A wrong answer kept.)
- From one cell, opposite directions and two heights; one edge from both ends; each answered differently. (Height or
  sign left out.)

**Measurement, before slice 3 is decided:**

1. **Paired:** the same start, goal and cells, with and without, order alternating; another route or number of cells
   is a fault. After a warm-up, one search a tick; also 25 in a row, each with its own memory. Making it is timed too,
   and each route is used.
2. **Places:** the "No way" floor; a long way that is found; uneven ground (slabs, stairs, fences, drops); a small pen.
3. **Count and time in separate runs.** The counter sees questions, not the reads inside them.
4. **Twelve jobs, judged as in #463,** fixed before any data. For each place and size (one, 25) a job gives
   the median of its paired ratios, with to without; the method's interval is taken over the jobs.
   - **Kept:** upper end below 1 for "No way" with **one** search, and at most 1.05 at both sizes in every place.
   - **Dropped:** lower end at least 1 for that one, or above 1.05 anywhere. **Else inconclusive.**
5. **"No way" again,** marks and judge unchanged: the search tick before and after.

## 5. Slice 2: the night, one companion

**The cure, in `Sleep.tick`:** `FollowSteering#searches` is read just before each step, and the step finishes all its
changes. Then:

1. If `isEnoughForThisTick` returned true, the tick ends as today, even after a search. A way just found keeps its route
   and its jump.
2. Only if it returned false and the count rose, the steering stops and the tick ends.

A failed bed is noted at once, and the next step chooses. A failed post is closed and the next one claimed at once, as
today; only its walk waits. The rule moves to a small core class. No queue.

- **Enough for one companion:** at most 2,000 cells in each `Sleep.tick` that ends normally.
- **Known limit, not cured here:** a throw after a failed search (`Sleep.java:402-406`) leaves sleep for that tick
  (`DemoCompanion.java:828-846`), and following may search again (850-871).
- **A player notices,** for example, 5 ticks more in the night's six. No bound: a wait for the scan or a walk adds.
- **The leash:** when the fourth bed fails outside it, normal work or following resumes on the next tick, before a post
  is tried (`DemoCompanion.java:833-871`). If fewer beds have failed and none is left, the empty scan ends the round and
  the first post is walked to outside the leash in that tick (`Sleep.java:198-199`, `315-317`): so before, not mended
  here, an issue of its own.

**Tests,** each with its fault:

- Unit, with the real `WayRound`: a wall cuts two beds and four posts off. One search a tick, each place tried once,
  then **on guard**, with no post held and no seventh search. (The loop goes on; it stays on its way to no post.)
- A detour found that needs a jump: the route lives, the jump is made, the first search isn't repeated. (An
  unconditional stop.)
- A step without a search doesn't end the tick. (Every step costs a tick.)
- Between two posts: another companion can't take the claimed one; an order then frees it. (Claim lost, or leaked.)
- The fourth bed failing outside the leash, staged alone. (A post sought outside it.)
- Headless: four beds and four posts shut off; searches in each tick are the proof, time is shown beside. (`Sleep` not
  using the rule.) By the code up to five in one tick today. All sleep checks: five full runs.

## 6. Slice 3: turns across companions

**Only if** owners get several companions, or slice 1's measurement asks: twice the upper end for one failed search is
over 25 ms. **Asked (Tested, section 4):** the upper end is 12.695 ms, twice it 25.390 ms, over 25 ms by that rule, though the
range is inconclusive (a projection, not two searches measured together). Slice 3 is to be decided with that.

Rules, with tests in brackets:

- A search may start while those finished on this tick looked at fewer than 250 cells; each is charged before the next
  is let in. So at most 2,249. (Short searches compete.)
- **Ask before anything is remembered.** `WayRound.java:291-331` notes the blocked step and raises `stuckRoutes`, then
  searches. A stuck step is charged once, when the turn comes. (Refused more often than the stuck limit: no "no way".)
- **Waiting is a mode of its own:** not `NO_WAY`, not `BEHIND`, and `walking` stays true, so `Sleep` and `NoWayNotice`
  read "on its way". (A waiting bed stays open; no notice.)
- It walks on while its route has cells left, else it stands. (A leg towards a far owner ends.)
- **One ticket for each companion,** oldest first, spent on service, dropped when walk, body or order changes; the next
  goal joins the tail. (Body replaced; order changed.)
- Tickets and cells go by the server's tick, never a world's time. (Daylight stopped.)
- **First in line absent:** it may still call later in this tick, so the others are refused. A ticket not renewed on the
  tick before lapses, so one tick is lost. (Callers in reverse order; first in line gone.)
- `TreeDrops` doesn't count waiting ticks in a drop's 80. (The last in line still gets its 80.)

**Two delays:** to a first turn, 24 ticks (1.2 seconds) for 25 at once. To finish with four posts each, 100 turns, about
5 seconds, without the scans. No bounds: all must ask on every tick.

**Its measurement needs new rules, fixed before any data:**

- All 1,200 ticks stay in the typical tick's paired median, with the mean and the 99th percentile beside it.
- The slow tick without search ticks is a separate figure, with the number left out.
- For each companion and round: due, let in, finished, result, cells. Due comes from the owner's move and its own wait,
  not from when it was served. 25 answers a round, no extras; a missed deadline is a failure.
- Each round's sum and longest tick are shown, never as meeting the old mark, which was for "all at once".

## 7. Standards alignment and risks

| Element | Standard term, disposition |
|---|---|
| `RememberedTerrain` | Memoisation; Proxy (GoF). Adopt |
| One search a tick in `Sleep` | Rate limit. Adopt |
| Turns | Admission control; FIFO queue. Adapt: one queue, as short searches share a tick |
| Measurement | The server-time method. Adopt; slice 3 adapts (section 6) |

**Risks:** short searches may get slower; an answer used after a death or new order (slice 3: tickets).

## 8. Questions for the owner

None for slices 1 and 2. With slice 3: may the last wait about a second for its way, and a crowd at night about
five? And which mark holds once searches are spread?

## Sources, read on 2026-12-27

1. Rabin and Sturtevant, *Game AI Pro*, chapter 17: http://www.gameaipro.com/GameAIPro/GameAIPro_Chapter17_Pathfinding_Architecture_Optimizations.pdf
2. Unity: https://docs.unity.com/en-us/engine/current/script-reference/unityengine/ai/navmesh/pathfindingiterationsperframe
3. Paper: https://jd.papermc.io/paper/26.3/org/bukkit/ChunkSnapshot.html
4. Paper: https://docs.papermc.io/paper/dev/scheduler/

The game's source was read locally.
