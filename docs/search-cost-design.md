# What a search for a way costs, and how to bound it

- **Status:** Proposed. Nothing here is built.
- **Why:** 25 companions that search in one tick for a way that doesn't exist take 423 to 704 ms. The mark is 25 ms, a
  server tick 50 ms (**Tested**, [#444](https://github.com/Tal-Kiraifayi/Project-Hallonia/pull/444), run 52083472129,
  twelve machines; HAL-DEF-24 there). Every other mark is met.
- **Labels:** **Verified** is read in the source or page named, **Tested** seen in a run, **Hypothesis** neither. Code
  read on `main`, `8f93e39c`. "Own number": chosen here.

## 1. One search

- **One failed search costs 17 to 28 ms,** 1,989 cells at 9 to 14 µs (Tested, the interval above divided by 25). Alone in
  its tick it may be dearer: the 25 ran in a row, on warm caches (Hypothesis).
- **A search that finds a way is cheap:** in "Following" a tick with one took 0.41 ms, without 0.17 (Tested, medians).
- The failed one looks at everything within reach, up to `MOST_EXPANDED`, 2,000 cells.

### Where a cell's time goes

Counted with a small model of `Steps` and `BlockTerrain` on the scene's floor (not committed). **Hypothesis until
counted in the game.**

| For each cell | Today | Answers remembered during one search |
|---|---|---|
| Questions to `Terrain` | 33 | 33, about 11 new |
| Block states read, each with a chunk look-up | 469 | 171 |

- **The same thing is asked again and again.** `Steps.next` asks for the floor of the cell it leaves in each of eight
  directions, and each neighbour asks again. A whole search reads 940,000 states of 7,000 blocks.
- **Paper's `Block` keeps nothing:** each `getType`, `getBlockData` and `getCollisionShape` reads the state anew
  (Verified: `CraftBlock`,
  [Paper's `main` at `3e9f9805`](https://github.com/PaperMC/Paper/tree/3e9f9805c77372666feb7ad6dca14d9b50855581);
  the measured 26.3 build was not read).
- **What settles it,** one job of the headless source set: count the port's calls, as `CountingGround` does. Then time
  one search over `BlockTerrain` and over a terrain that answers from a map; the difference is the blocks' share. Time
  one alone too. spark comes second.

## 2. Who searches, and how often

All go through `WayRound.search`, at most 2,000 cells each (Verified):

| Caller | When | Searches in one tick |
|---|---|---|
| Following | The straight step is closed, or no headway; on a route, once the owner moved over 2 blocks; with no way, after 40 ticks, doubling to 400 | 1 |
| A drop behind something solid (`TreeDrops`) | The same, for 80 ticks at most | 1 |
| Bed, then guard posts (`Sleep`) | Up to 8 steps a tick; a failed search doesn't end the tick | **Up to 5:** a bed, 4 posts; 10,000 cells |

Fighting, other gathering, harvest and crafting walk straight (`closeIn`). On the mod only a check searches (`CoreRoute`).

**One companion alone** costs 17 to 28 ms in an ordinary failed search. Its worst tick is the night one, about 85 to
140 ms, if the first step to each place is closed (Hypothesis: read in the code, never run).

### How likely is the bad tick?

- **Today an owner has one companion** (`CompanionSession`), and a closed door counts as a wall. An owner who moves about
  indoors costs a failed search every 40 ticks: ordinary play, and under 50 ms alone.
- **By chance:** with 25 such owners, 13% of ticks would hold two searches or more; all 25, practically never
  (Hypothesis, calculated).
- **By cause:** owners who go to bed together. Bed scans take turns; posts don't.
- **Later:** up to 25 on one connection (M-02), some sharing an owner. One closed door then stops them within a few
  ticks: several together become usual, all in one tick stays rare (Hypothesis).

## 3. The known ways

| Way, standard name | Source | For us |
|---|---|---|
| Remember answers during one search: memoisation, behind a caching Proxy (GoF) | [1], 17.10, is close. The game's `WalkNodeEvaluator` does it (Verified, 26.3) | **Slice 1** |
| Only so many searches a tick: admission control, with a first-in, first-out queue | [1], 17.11.1: queues, one for short searches and one for long | **Slice 1** |
| Notice early that the goal is shut in: a flood from the goal, or zones | [1], "continent and island": prefers zones | Slice 2 |
| A budget of cells a tick: time slicing | Unity: 100 nodes a frame by default [2] | Slice 3, if needed |
| Fewer cells for each search | The game: 256 for a usual mob, follow range times 16 (Verified: `PathNavigation`, `Mob`) | No: longer ways are lost, and 25 at 500 cells still take over 100 ms |
| Off the main thread, from a snapshot | `ChunkSnapshot` is thread-safe but has no collision shapes [3]; reading the world from async tasks is unsafe [4] | No: G-08 says main thread (no decision record on threads), and the copying would run there |

**What the game's mobs do** (Verified, 26.3): a pet searches for its owner about every 10 ticks (`FollowOwnerGoal`); an
attacker 4 to 10 ticks after its last search, 15 later after a failure (`MeleeAttackGoal`). Each limit is for one mob; I
found none for the server.

## 4. Recommendation

### Slice 1: remember, and take turns

**1a. `RememberedTerrain`, in core.** `WayFinder` wraps the terrain for that one search and keeps the answers of
`standingHeight`, `hasRoom` and `hasRoomAcross`. Routes stay the same: no block changes while a search runs on the main
thread.

**1b. `WayTurns`, in core, one for the server.** `WayRound` asks before each search.

- A search may start while those begun on this tick have looked at fewer than **250 cells** (own number). Short ones
  still share a tick; the most is 249 + 2,000.
- **Oldest first.** The bed scan's `SearchTurns` serves whoever asks first; here that would starve companions late in
  the list.
- One that doesn't ask again by the next tick loses its place, so death, leaving or a new order needs no clean-up.
- **"Not yet" is not "no way":** the wait doesn't double and the owner is told nothing. On a route it walks on;
  otherwise it stands and asks again. In `Sleep` that ends the tick.

**Worst tick at 25 (Hypothesis): 6 to 16 ms with both.** 1a alone: 150 to 350. 1b alone: 17 to 32, not surely under 25.
This assumes that time follows reads, plus up to 50 ns a look-up. On the slowest machines 1a must save a quarter.

### Later, only if the measurement or play asks

- **Slice 2, goal side first.** Flood from the goal, at most 250 cells. If it runs out without meeting the start, there
  is no way: 99 cells in "No way", not 1,989. Drops go one way, so it must allow every step that might lead in.
- **Slice 3, a search over several ticks.** The only one that bounds a single search; it brings the first three risks of
  section 6.

**What a player notices:** a start a few ticks later. When all 25 fail together, the last says so after 24 ticks, 1.2
seconds.

**The mod** gets both classes with its walker, and gives its own server tick number. `LevelTerrain` asks the same
questions; its cost is not measured.

## 5. Proof

| Check | Fault it must catch |
|---|---|
| Unit: one search asks the terrain for each answer once | Nothing remembered |
| Unit: a block changed between two searches changes the second | Memory kept too long |
| Unit: same routes and cell counts with and without memory, in every world of `WayFinderTest` | A wrong key |
| Unit: 25 ask on one tick; at most 2,249 cells; served in order | No turns; first asker wins |
| Unit: the first in line stops asking; the next is served | A blocked queue |
| Unit: refused, it keeps its wait and route, and reports no "no way" | Refusal taken for failure |
| Headless: 25 shut out; cells in each tick; all answered within 30 ticks | Turns not wired up |
| Headless: a bed and four posts closed; at most 2,249 cells in a tick | `Sleep` going round the turns |

The order depends only on who asked when, so runs repeat. The checks share one server, so turns can delay each other's
companions: five full runs.

**The measurement: "No way" again, twelve jobs.** As built it can't judge this: a block is invalid unless all 25 search
in 24 named ticks. For the PO to fix before any number:

1. **Search tick:** every tick with a search. A round lasts from the owners' move, or the retry after it, until all are
   answered; a job's value is the median of the rounds' longest ticks. The owner confirmed 25 ms for "all N at once":
   whether it carries over is the PO's call, or a card.
2. **Slow and typical tick:** without the search ticks. Turns spread 50 searches over 50 of every 100 ticks, so the
   typical tick's median would fall by luck on either side.
3. **Valid:** all 25 search once a round, within 30 ticks of being due.
4. **Shown, no mark:** the longest tick, the ticks with a search, the 99th percentile and the mean over all ticks. Turns
   spread the work and only 1a lessens it: the mean falls from 9 to 14 ms to about 3 to 8 (Hypothesis). Too much of that
   calls for slice 2.

## 6. Risks

| Risk | Answer |
|---|---|
| The world changes during a search over several ticks | Not in slice 1. Slice 3: check the steps again before walking |
| A result used after the companion died, left or changed its order | Not in slice 1: asked and answered in one tick. Slice 3: `forget` and `put` drop the search |
| A result for where the owner was | Slice 3: search again if they moved over 2 blocks |
| More demand than turns | 25 need at most 25 turns in 40 ticks. Beyond 40 the queue grows: slice 2 |

## 7. Standards alignment

| Element | Standard term | Disposition | Reason |
|---|---|---|---|
| `RememberedTerrain` | Memoisation; Proxy (GoF) | Adopt | One search long |
| `WayTurns` | Admission control; FIFO queue | Adapt | One queue, not [1]'s two: short searches share a tick; places lapse |
| World access | Main thread only | Adopt | No snapshot |
| Measurement | [The server-time method](server-time-measurement-design.md) | Adapt | Searches no longer share a tick |

## 8. Question for the owner

**When many companions look for a way at the same moment, may the last one stand still for about a second before it
sets off or says it can't find one?** Recommended: yes. Otherwise the whole server stops for about half a second.

## Sources, read on 2026-12-27

1. Rabin and Sturtevant, *Game AI Pro*, chapter 17: http://www.gameaipro.com/GameAIPro/GameAIPro_Chapter17_Pathfinding_Architecture_Optimizations.pdf
2. Unity: https://docs.unity.com/en-us/engine/current/script-reference/unityengine/ai/navmesh/pathfindingiterationsperframe
3. Paper: https://jd.papermc.io/paper/26.3/org/bukkit/ChunkSnapshot.html
4. Paper: https://docs.papermc.io/paper/dev/scheduler/

The game's 26.3 source was read locally. "Admission control", "memoisation" and "time slicing" are general knowledge.
