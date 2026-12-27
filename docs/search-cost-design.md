# What a search for a way costs, and how to bound it

- **Status:** Proposed. Nothing here is built. Issue
  [#458](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/458).
- **Why:** 25 companions that search in one tick for a way that doesn't exist take 423 to 704 ms (**Tested**: [the
  server-time measurement](server-time-measurement-design.md), section 5b; HAL-DEF-24 in
  [known-issues.md](known-issues.md)). The mark is 25 ms, a server tick
  50 ms.
- **Labels:** **Verified** is read in the source or page named, **Tested** seen in a run, **Hypothesis** neither. Code
  read on `main`, `8f93e39c`. Limits without a source are own numbers.

## 1. One search

- **A failed search is the dear one.** It looks at everything within reach, up to 2,000 cells (`MOST_EXPANDED`); 1,989
  in the scene (Tested). In "Following" a tick with a search that finds a way took 0.41 ms, without 0.17 (Tested,
  medians).
- **It costs about 17 to 28 ms (Hypothesis):** the interval above divided by 25. None was timed alone.
- **The same is asked again and again:** each of eight directions asks for the floor it leaves, each neighbour too.

**What a cell reads,** counted from the code for flat open ground (Verified; edges and walls differ):

- **Today 464 block states:** 16 questions for a floor at 16 reads, 8 for room at 8, 4 sides at 12 and 4 corners at 24.
- **With the memory 168:** one floor (16), one room (8), and the edges as before (144).

Each call on Paper's `Block` is taken as one read (Verified in `CraftBlock`, [Paper's `main` at
`3e9f9805`](https://github.com/PaperMC/Paper/tree/3e9f9805c77372666feb7ad6dca14d9b50855581), not the build measured).
Chunk look-ups and what a shape reads itself are left out. That time follows reads is a Hypothesis.

## 2. Who searches, and how often

All go through `WayRound.search` (Verified):

- **Following,** one a tick: the straight step is closed, or no headway; on a route, the owner moved over 2 blocks; with
  no way, after 40 ticks, doubling to 400.
- **A drop behind something solid** (`TreeDrops`), one: the same, for 80 ticks at most.
- **Beds, then guard posts** (`Sleep`), **up to six:** a tick has up to 8 steps, and a failed search doesn't end it.
- **None:** fighting, other gathering, harvest, crafting: they walk straight (`closeIn`). The mod: a check only.

**The night's six (Verified in the code, never run):** two beds have failed, and it walks to the third. In one tick that
fails, the fourth is chosen and fails, a post is chosen, and four posts fail: eight steps, up to 12,000 cells. If each cost what the scene's did, 102 to 169 ms (Hypothesis).

**How likely is a bad tick?**

- **Today an owner has one companion** (`CompanionSession`). A closed door counts as a wall, so an owner who moves about
  indoors can cost a failed search every 40 ticks.
- **Several at once:** by chance, or because owners go to bed together; how often is not known. All 25 is staged.
  Likelier with several companions for an owner (M-02).

## 3. The known ways

| Way, standard name | Source | For us |
|---|---|---|
| Remember answers: memoisation, a caching Proxy (GoF) | [1], 17.10, is close; the game's `WalkNodeEvaluator` does it | **Slice 1** |
| Limit searches in a tick: admission control, FIFO queue | [1], 17.11.1: a queue for short ones, one for long | Slices 2 (no queue), 3 |
| See early that the goal is shut in: a flood from it, or zones | [1], 17.11: prefers zones | Later: 99 cells in the scene, not 1,989 |
| A budget of cells a tick: time slicing | Unity: 100 nodes a frame by default [2] | Later: bounds a single search, but answers can be stale |
| Fewer cells | The game: 256 for a usual mob (`PathNavigation`) | No: longer ways are lost |
| Another thread, from a snapshot | `ChunkSnapshot` has no collision shapes [3]; reading the world from async tasks is unsafe [4] | No: main thread (G-08; no decision record) |

The game's pet searches about every 10 ticks (`FollowOwnerGoal`), an attacker after 4 to 10, later after a failure
(`MeleeAttackGoal`). No limit for the whole server was found. (Verified, 26.3.)

## 4. Slice 1: the memory

**`RememberedTerrain`, in core:** a `Terrain` that keeps the answers of `standingHeight`, `hasRoom` and `hasRoomAcross`.
`WayFinder.find` makes one, uses it and drops it. Nothing passes from one search to the next, not even in the same tick.

- **Keys:** the cell; for an edge also the signed direction and the exact feet height. From both ends is not taken as
  the same: the port doesn't promise it.
- **Condition:** terrain, destination and left-out steps don't change during one `find`. Both callers
  (`WayRound.java:369`, `CoreRoute.java:19`) keep it today. The main thread alone doesn't prove it: another `Terrain`,
  or a mod's block, could break it. Written at `WayFinder.find`.
- **Size:** seven files: two of the product (`RememberedTerrain`, `WayFinder`), two of tests, three for the measurement
  (its class, `SpikePlugin`, `build.gradle.kts`). `find` gets a sibling without memory, for tests and measurement only.
  The mod gains too, unmeasured.
- **Expected:** 64% fewer reads. If time follows them and a look-up costs 50 ns (a scenario, no ceiling), one failed
  search takes 6 to 14 ms (Hypothesis).
- **Not promised: the mark.** 25 at once stay far over it, about 150 to 350 ms (Hypothesis). Nor is a single search
  promised to fit a tick.

**Unit tests,** each with its fault:

- One search asks the world for each answer once. (Nothing remembered.)
- A block changed between two searches changes the second. (Memory kept too long.)
- Same route and cells with and without, in every world of `WayFinderTest`. (A wrong answer kept.)
- One edge, at two heights and from both ends, over a terrain that answers each differently. (Height or sign left out.)

**Measurement, before slice 3 is decided:**

1. **Paired:** the same start, goal and cells, with and without, order alternating; a difference in route or cells is a
   fault. After a warm-up, one search a tick; also 25 in a row.
2. **Places:** the "No way" floor; a long way that is found; uneven ground (slabs, stairs, fences, drops); a small
   pen.
3. **Count and time in separate runs.** The counter, between memory and world, sees questions, not the reads inside
   them.
4. **Twelve jobs;** for each place both times and their ratio, by the method's interval. Kept if the failed search gets
   faster and no place more than 5% slower.
5. **"No way" again, unchanged:** all 25 still search in the named ticks, so marks and judge stay. The search tick is
   reported before and after.

## 5. Slice 2: the night, one companion

**The cure, in `Sleep.tick`,** after each step:

1. If `isEnoughForThisTick` returns true, the tick ends as today, even if the step searched. A way just found keeps its
   route and its jump.
2. Only if it returns false and the step searched (`FollowSteering#searches` rose), the steering stops and the tick ends.
   The next bed or post is chosen on the next tick.

The rule moves to a small core class, to be unit-tested. No queue.

- **Enough for one companion:** at most 2,000 cells in any tick. Not for several whose owners go to bed together.
- **A player notices** at most 5 ticks, a quarter of a second.

**Tests,** each with its fault:

- Unit, with the real `WayRound`: a wall cuts two beds and four posts off from a large floor. One search a tick, six
  ticks, each place tried once. (The loop goes on; a place skipped.)
- A detour found that needs a jump: the route still lives, the jump is made, the first search isn't repeated. (An
  unconditional stop.)
- Unit: a step without a search doesn't end the tick. (Every step costs a tick.)
- Headless, one companion: four beds and four posts shut off. The searches in each tick are the proof, time is shown
  beside. (`Sleep` not using the rule.) By the code this scene makes five in one tick today; six needs a third bed it
  first walks towards. All sleep checks: five full runs.

## 6. Slice 3: turns across companions

**Only if** owners get several companions, or slice 1's measurement asks: two failed searches together over 25 ms.

Rules, with tests in brackets:

- A search may start while those finished on this tick looked at fewer than 250 cells; each is charged before the next
  is let in. So at most 2,249. (Short searches compete.)
- **Ask before anything is remembered.** `WayRound.java:291-331` notes the blocked step and raises `stuckRoutes`, then
  searches. A stuck step is charged once, when the turn comes. (Refused more often than the stuck limit: no "no way".)
- **Waiting is a mode of its own:** not `NO_WAY`, not `BEHIND`, and `walking` stays true, so `Sleep` and `NoWayNotice`
  read "on its way". (A waiting bed stays open; the owner is told nothing.)
- It walks on while its route has cells left; route used up, or stuck: it stands. (A leg towards a far owner ends.)
- **One ticket for each companion,** oldest first, spent on service, dropped when walk, body or order changes; the next
  goal joins the tail. (Body replaced; order changed.)
- Tickets and cells go by the server's tick, never a world's time. (Daylight stopped.)
- **First in line absent:** it may still call later in this tick, so the others are refused. A ticket not renewed on the
  tick before lapses; those gone together lapse together, so one tick is lost. (Callers in reverse order; first in line
  gone.)
- `TreeDrops` doesn't count waiting ticks in a drop's 80. (The last in line still gets its 80.)

**Two delays:** to a first turn, 24 ticks (1.2 seconds) for one batch of 25. To finish a job, far more: 25 with four
posts each need 100 turns, about 5 seconds, without the scans.

**Its measurement needs new rules, fixed before any data:**

- All 1,200 ticks stay in the typical tick's paired median. Beside it: the mean and the whole tick's 99th percentile.
- The slow tick without search ticks is a separate figure, with the number left out.
- For each companion and round: due, let in, finished, result, cells. Due comes from the owner's move and its own wait,
  not from when it was served. 25 different answers a round, no extras; a missed deadline is a failure. Settling gets
  longer, as turns delay it.
- Each round's sum and longest tick are shown, never as meeting the old mark: 25 ms was the owner's for "all at once".

## 7. Standards alignment and risks

| Element | Standard term, disposition |
|---|---|
| `RememberedTerrain` | Memoisation; Proxy (GoF). Adopt |
| One search a tick in `Sleep` | Rate limit. Adopt |
| Turns | Admission control; FIFO queue. Adapt: one queue, as short searches share a tick |
| Measurement | The server-time method. Adopt; slice 3 adapts (section 6) |

**Risks:** short searches get slower (measured); an answer used after a death or a new order (slice 3 only: tickets).

## 8. Questions for the owner

None for slices 1 and 2. With slice 3: may the last of many wait about a second for its way, and a crowd at night about
five? And which mark holds once searches are spread?

## Sources, read on 2026-12-27

1. Rabin and Sturtevant, *Game AI Pro*, chapter 17: http://www.gameaipro.com/GameAIPro/GameAIPro_Chapter17_Pathfinding_Architecture_Optimizations.pdf
2. Unity: https://docs.unity.com/en-us/engine/current/script-reference/unityengine/ai/navmesh/pathfindingiterationsperframe
3. Paper: https://jd.papermc.io/paper/26.3/org/bukkit/ChunkSnapshot.html
4. Paper: https://docs.papermc.io/paper/dev/scheduler/

The game's source was read locally; other standard names are general knowledge.
