# What a search for a way costs, and how to bound it

- **Status:** Proposed. Slice 1 is built (#463) and measured: KEEP (section 4); slice 3 is built to the owner's ruling
  (section 6), Tested on a server (GitHub run 104). Giving up early on a goal that is shut in is written (section 9),
  not run. Issue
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

All go through `WayRound.searchFrom` (Verified):

- **Following,** one a tick: the straight step is closed, or no headway; on a route, the owner moved over 2 blocks; with
  no way, after 40 ticks, doubling to 400.
- **A drop behind something solid** (`TreeDrops`), one: the same, for 80 ticks at most.
- **Beds, then guard posts** (`Sleep`), **up to six:** a tick has up to 8 steps, and a failed search doesn't end it.
- **None:** fighting, other gathering, harvest, crafting (`closeIn`). The mod: a check only.

**The night's six (Verified in the code, never run):** two beds have failed, and it walks to the third. In one tick that
fails, the fourth is chosen and fails, a post is chosen, and four posts fail: eight steps, up to 12,000 cells.
If each cost what the scene's did, 102 to 169 ms (Hypothesis).

- **Today an owner has one companion** (`CompanionSession`). A closed door that it may not open is a wall
  (since issue 45 it opens the others), so an owner indoors can cost a failed search every 40 ticks if its wait is
  reset each time (else up to 400).
- **Several at once:** by chance, or as owners go to bed together; how often isn't known. Likelier with M-02 (5
  Minion sessions for a connection, up to 25 bots).

## 3. The known ways

| Way, standard name | Source | For us |
|---|---|---|
| Remember answers: memoisation, a caching Proxy (GoF) | [1], 17.10, is close; the game's `WalkNodeEvaluator` does it | **Slice 1** |
| Limit searches in a tick: admission control, FIFO queue | [1], 17.11.1: a queue for short ones, one for long | Slice 2 (no queue), slice 3 (five a tick) |
| See early that the goal is shut in: a flood from it, or zones | [1], 17.11: prefers zones | A flood from it: section 9. 143 cells in the scene (99 inside, 44 on its walls), not 1,989 |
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
  Both callers (`WayRound.searchFrom`, `CoreRoute.find`) keep it today; another `Terrain`, or a mod's block, could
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
- **Known limit, not cured here:** a throw after a failed search (`Sleep.walk`) leaves sleep for that tick
  (`DemoCompanion.restOrFollow`), and following may search again (also in `restOrFollow`).
- **A player notices,** for example, 5 ticks more in the night's six. No bound: a wait for the scan or a walk adds.
- **The leash:** when the fourth bed fails outside it, normal work or following resumes on the next tick, before a post
  is tried (`DemoCompanion.restOrFollow`). If fewer beds have failed and none is left, the empty scan ends the round and
  the first post is walked to outside the leash in that tick (`Sleep.isOutForTheNight`, `Sleep.chooseBed`): so before, not mended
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

**Built (Tested: unit tests in the build, and the server checks in GitHub run 104, five of five on 7537cb98):** `WayTurns` in core, asked in
`WayRound`; issue [#458](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/458).

**The owner's ruling, 2026-12-27:** "I think you need to do a middle-of-the-road solution here. If it's a small group,
say 5 or less, they all at once should go. But when you get above 5, then you can do a sort of round-robin procking
where 1 and then 2 and then 3 and then 4 and then 5 across all 5 groups in that instant."

**Read as:** 5 or fewer waiting searches in a tick all start in that tick. With more, the waiting ones are dealt into
five groups in the order they asked, and the groups take turns: each tick starts one search from each group that has
one, so at most five start in a tick, and nobody is passed over (first asked, first served within a group; no
starvation when new ones keep asking). 25 are through in five ticks, a quarter of a second. Dealing into five groups and
taking one from each group a tick is the same as one first-in first-out queue that lets five through a tick, so the
code is that queue (`WayTurns.MOST_AT_ONCE`, 5). This replaces the earlier proposal of this section (a charge of
cells, tickets with a mode of their own, a limit of 250 cells), which the ruling did not ask for.

Rules, with tests in brackets (`WayTurnsTest`, `WayRoundTest`, section T):

- **One queue, five a tick** (1, 5, 6, 25 and 26 waiting: 5 start at once, the sixth the next tick, 25 in five ticks,
  26 in six, in the order of asking).
- **A body asks on each tick it wants a search; its place is kept while it does.** Asking twice keeps one place
  (twice on one tick: one place). A place not asked for on the tick before lapses, so one that left or no longer needs
  its search holds one place for one tick more at most; `forget`, `put` and `leftBehind` free it at once. A body
  replaced has a new `WayRound`, so the old place lapses.
- **New ones go behind those waiting** (five new ones every tick don't starve the one waiting).
- **Only the server's tick counts,** never a world's time (as `SearchTurns`).
- **Ask before anything is remembered.** A stuck route is charged to `stuckRoutes` and `StuckSteps` once, when its turn
  comes (ten refused ticks after three stuck routes make the fourth, not the fifth).
- **A turn is asked only where a search would start:** with its middle where it cannot stand it walks back, which costs
  no search, and no turn.
- **Between two searches it does what it does today:** on a route (it moved, or stuck on a cell) it walks on while the
  route has cells left; with no route, or at the end of a leg, it stands. `mode()` stays what it was, so nothing reads
  the wait as "no way" or "behind", and `FollowSteering.isWaitingForATurn` says it (a flag, not a mode of its own: the
  smallest change that keeps every reader of `mode()` as it was).

**The limits a wait must not use up** (each named, with what the wait does to it):

| Limit | Where | What the wait does |
|---|---|---|
| 40 ticks on a cell, then stuck | `RECHECK_TICKS`, `ticksOnLeg` | Not changed: the count stays over the limit, so it asks again on the next tick |
| 5 stuck routes in a row, then "no way" | `WayRound.MOST_STUCK_ROUTES` | Counted once, when the search is let in |
| A step left out for 200 ticks | `StuckSteps` | Noted when the search is let in, not at the refusal |
| Wait after a search that found nothing (40 to 400) | `SearchBackoff` | Not advanced: only a search that ran moves it |
| 40 ticks walking back | `walkingBack`, `ticksOnLeg` | Not changed: refused, it asks again on the next tick |
| A drop's 80 ticks | `TreeDrops.COLLECT_BUDGET`, `dropTicks` | A tick on the way round that waited is not counted |
| The night walk (bed, post) | `Sleep`, by the steering's answers | None says "no way" while it waits; no tick limit |
| `closeIn` and the errands' straight walks | `FollowSteering`, `Approach` | They don't search: no turn asked |

**Nothing changes for one companion:** with no one ahead of it, it is let in on the tick it asks; the existing unit
tests, which use a round with no limit, and the existing server checks, which have one companion, are unchanged.

**Delays:** 25 at once: the last starts 4 ticks after the first (0.2 s). 26: 5 ticks. A crowd at night with up to six
searches each is five a tick, so about eight ticks for the first search of each of 40; no bound is promised while all
ask on every tick.

**Not changed by this slice:** a failed search still costs 8.7 to 12.7 ms (slice 1); five a tick is up to about 64 ms
in a tick (Hypothesis: 5 times the upper end), above the mark of 25 ms. The owner's ruling sets five; the mark and the
five are not both met by one rule if each search costs 9 to 13 ms. Which mark holds is still the question of section 8.

**Measurement** still needs the rules fixed before data (paired medians over all 1,200 ticks with the mean and the
99th percentile; the slow tick shown apart; for each companion and round: due, let in, finished; a missed deadline is a
failure; each round's sum and longest tick shown, never as meeting the old mark, which was for "all at once").
The server check `follow_six_asking_together_five_start_the_sixth_next_tick` shows six asking together: five on the
first tick, the sixth on the next, and no tick has more than five (Tested, run 104: five of five). A second check,
`follow_companions_of_one_server_share_one_search_queue`, shows that the companions of a server share one queue
(Tested, run 104). Planted faults failed each: all six on one tick, and a queue for each companion.

## 7. Standards alignment and risks

| Element | Standard term, disposition |
|---|---|
| `RememberedTerrain` | Memoisation; Proxy (GoF). Adopt |
| One search a tick in `Sleep` | Rate limit. Adopt |
| Turns (`WayTurns`) | Admission control; FIFO queue; round-robin scheduling with a per-tick budget. Adapt: one queue of bodies, five a tick (the owner's ruling) |
| Measurement | The server-time method. Adopt; slice 3 adapts (section 6) |

**Risks:** short searches may get slower (they queue behind long ones; no length is looked at); a place held
for one tick by a body that stopped asking.
A body in `STRAIGHT` mode that waits stands for the tick, where it searched and walked on in that tick before: it
waits up to four ticks (25 at once) with no stride.

## 8. Questions for the owner

None for slices 1 and 2. Slice 3 is decided by the owner's ruling (section 6). Left: which mark holds once searches
are spread, 25 ms a tick or five searches a tick?

## 9. A goal that is shut in

**Written a second time, not run (Hypothesis):** `WayFinder.findUnlessShutIn`, which `WayRound` calls. Its first form was
measured and not kept (the table "Time" below); the second starts later and ends sooner. `find` is
unchanged, and so are the frozen counts of the cost run (section 4), which therefore doesn't measure this.

- **The look:** once the search has looked at 384 cells, it also looks backwards from the goal, once. When no cell is left
  there and the search has reached none of them, the goal is shut in: no route.
- **Its limit counts the cells found:** with more than 150 found the look ends. In a closed place each cell found is looked
  beyond in the end, so one with more could not be seen to be shut by looking beyond 150 either.
- **A step back is no second rule.** For each cell a step could come from (one below to three above, eight directions)
  `Steps.next` is asked from there, and it counts if it lands here and isn't left out. So drops, climbs, corners, edges
  and doors are as they are for the search.
- **Why no answer changes:** a way's cells, from the first after the start, can each be stood in, lie within reach and
  lead to the next. So the look back meets them, up to one the search has reached; only with none met and none left does
  it give up. Otherwise (more found than the limit, a goal that doesn't list its cells, a goal beyond reach) the
  search goes on. It isn't steered by the look, so its route is the same.
- **Why not before the search, or from its first cell:** most searches are short, and would pay for a look they don't
  need. This way one within 384 cells looks at none more, and a longer one at no more than 150 more.
- **With a door refused** the whole search runs: the words about a door its owner may not open need all its cells.
- **What differs without a way:** the log's count is smaller, and "out of budget" can become "no route". What a player
  reads doesn't change.

**Cells looked at, before and after (expected, Hypothesis:** from a copy of the search outside the build, which gives
section 4's counted 1,496 cells, 24,813, 2,081, 2,068 and 11,820 questions exactly; `ShutInGoalTest` holds them):

| Scene | Before | After |
|---|---|---|
| The closed box of section 4, its leader inside | 1,496 | 527 |
| A goal of one cell, walled in | 2,000 | 393 |
| A goal inside a block, or in the air | 2,000 | 384 |
| A shut pen of fences, 7 by 7 | 2,000 | 433 (on Paper 409: no body stands on a fence post there) |
| A goal on a ledge two up, or in a pit four down | 532 | 393 |
| A goal in a pit three down: a way | 533 | 582 |
| An open way | 46 | 46 |
| A start that is shut in | 9 | 9 |
| The long way of section 4: a way | 565 | 692 |
| A shut-in goal of 150 cells | 2,000 | 534 |
| One of 151 cells | 2,000 | 2,141 |
| One of 441 cells | 2,000 | 2,105 |

- **Questions to the world, with the memory (expected):** the closed box 15,969 before, 5,586 after; the long way 6,125
  before, 7,023 after.
- **The price:** a way longer than 384 cells costs up to 150 cells more. Section 4's rule (at most 5% slower) was for the
  memory; this has its own, in pull request #582, fixed before any time was taken and
  narrowed once since (below).
- **Answers compared (by the copy, Hypothesis for the Java):** 14,400 made-up worlds from six seeds, 12,610 of them with the
  goal within reach, each of these again with a step of its way left out: the same outcome and the same steps every time,
  and none called shut in that has a way. It gave up early in 775 and found a way after a look in 1,675.
- **Not measured: time** of 25 or five searches at once. The "No way" scene needs a new run.

**Time of the first form,** from 64 cells on and at most 200 looked beyond **(Tested:** GitHub run 53272287988 on
409d75e4, 12 valid jobs, Paper; intervals over the jobs, third lowest to third highest). Verdict by the rule: **NOT KEPT**. Every route was the same.

| Scene | Cells before, after | Time, after to before | More for one search, ms | Limit | Holds |
|---|---|---|---|---|---|
| Closed box | 1,496, 286 | 0.138 to 0.143 | less | 0.5 | yes |
| One walled-in cell | 2,000, 73 | 0.035 to 0.036 | less | 0.5 | yes |
| Goal in the air | 2,000, 64 | 0.034 to 0.035 | less | 0.5 | yes |
| Pen of fences | 2,000, 89 | 0.039 to 0.040 | less | 0.5 | yes |
| Long way | 565, 765 | 1.152 to 1.158 | 0.505 to 0.764 | 1.25 and 1.0 ms | yes |
| Uneven ground | 204, 303 | 1.256 to 1.298 | 0.343 to 0.488 | 1.25 and 1.0 ms | **no** |
| Shut-in goal of 441 cells | 2,000, 2,200 | 1.072 to 1.078 | 0.901 to 1.349 | 1.25 and 1.0 ms | **no** |
| Open way | 46, 46 | 0.967 to 1.019 | -0.013 to 0.010 | 1.05 | yes |

**Why 150 found and 384 (Hypothesis:** calculated from these times with a copy of the search that gives all the counts of
this table). No other pair of the two numbers met the rule with a margin as long as the limit counted cells looked beyond:

- **The closed box needs a limit of at least 143:** it has 99 cells inside and 44 on its walls.
- **The goal of 441 cells pays for the whole limit,** whenever the look starts. At 143 looked beyond that is about 1 ms. With
  150 found the look ends there after 105.
- **A way a little longer than the start pays most.** By what a cell cost on the uneven ground, the start has to be about
  2.5 times the limit to keep every such way within 1.25: 384 for 150.

**The rule was changed after the first measurement** (run 53272287988, NOT KEPT; PO Winterqueen, 2027-01-02): point 1 speaks
of a shut-in goal of up to 150 cells, where it said 200, and point 2 of one of more than 150. This narrows what is promised
and loosens no limit on time: every ratio and the 1 ms stay. A room of 150 to 200 cells is no longer seen early (exactly: of
151 or more, wall tops counted where a body can drop in from them).

**Predicted for the second run, before it runs (Hypothesis):** every point holds, KEEP.

| Scene | Cells before, after | Time, after to before | More for one search, ms |
|---|---|---|---|
| Closed box | 1,496, 527 | about 0.36 | less |
| One walled-in cell | 2,000, 393 | about 0.20 | less |
| Goal in the air | 2,000, 384 | about 0.19 | less |
| Pen of fences | 2,000, 409 | about 0.20 | less |
| Long way | 565, 692 | about 1.10 | 0.32 to 0.51 |
| Uneven ground | 204, 204 | about 1.0 | about 0 |
| Shut-in goal of 441 cells | 2,000, 2,105 | about 1.04 | 0.47 to 0.78; 0.92 in the slowest job |
| Open way | 46, 46 | about 1.0 | about 0 |

The goal of 441 cells has the thinnest margin: 0.92 of 1.0 ms in the slowest job. **Measured again: not run yet.**

## Sources, read on 2026-12-27

1. Rabin and Sturtevant, *Game AI Pro*, chapter 17: http://www.gameaipro.com/GameAIPro/GameAIPro_Chapter17_Pathfinding_Architecture_Optimizations.pdf
2. Unity: https://docs.unity.com/en-us/engine/current/script-reference/unityengine/ai/navmesh/pathfindingiterationsperframe
3. Paper: https://jd.papermc.io/paper/26.3/org/bukkit/ChunkSnapshot.html
4. Paper: https://docs.papermc.io/paper/dev/scheduler/

The game's source was read locally.
