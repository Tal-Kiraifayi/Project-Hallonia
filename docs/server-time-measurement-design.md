# Server time of a companion's reflexes: how to measure it

- **Status:** Proposed. The owner's three answers at the end are Confirmed. Nothing is built, nothing is measured.
- **Part of:** issue [#24](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/24) and [decision record
  11](decisions/0011-tier-0-stays-own-code.md) (Proposed). Asked on 2026-12-26 whether to accept that record, the owner
  answered "Measure first".
- **Second page:** [the comparison with the game's brain](brain-comparison-design.md), step 4 below.
- **Read at:** `main`, `eb292d4e`. **Verified** is read in the source or page named, **Tested** is seen in a run,
  **Hypothesis** is neither. "The game's source" is Minecraft 26.3 as NeoForge patches it. Of Paper only the public API
  was read. "Own number" is a value this document chose.

## 1. The plan

**Measure what our own companions cost, against a budget. Then compare with the game's brain, on both platforms.**

- **Steps 1 to 3 give** whether our companions pass three marks for server time in five test scenes.
- **Step 4 gives** which way is cheaper, for the part of a tick in which the two ways differ.
- **None gives** how many companions a real server can carry.
- **The owner decides record 11 after step 4,** so after companions on NeoForge can walk and fight.

| Step | What | When |
|---|---|---|
| 1 | At rest on Paper: a screen, and a test of the method | Now: section 5 |
| 2 | The budget check on Paper, five scenes | After step 1 says "within" or "inconclusive" |
| 3 | The same check on NeoForge | Once the mod's companion walks and fights (S0.4.2) |
| 4 | The comparison, on NeoForge and on Paper | After step 3, on its [own page](brain-comparison-design.md) |

What each step costs in work and in GitHub's time is on that page, section 7.

## 2. The budget

**What the documents give.** A tick has 50 ms for everything, the game and other plugins too ([conventions
research](research/mc-java-mod-conventions.md), 5.3). One connection drives up to 25 companions (requirement M-02,
Confirmed); how many connections an owner may have is left undefined (O-09). The owner set **N**, the number of active
companions in all on the test server, to **25**, and the three shares below (Confirmed, 2026-12-26).

| Mark, for all N together | What it is, for each job | At most | Of a tick |
|---|---|---|---|
| **Typical tick** | What a typical tick gets longer by: median of the whole tick, with less without | 2.5 ms | 5% |
| **Slow tick** | Time in our own ticks: 99th percentile, without the ticks in which all search | 5 ms | 10% |
| **Search tick** | Time in our own ticks when all N search at once: median | 25 ms | 50% |

- **They are marks for the median job, not caps.** A server at 49 ms that gets 2 ms more passes, and still no longer
  reaches 20 ticks a second. So the report also says how much of the 50 ms was used without us.
- **The marks are for all 25, not for each one.** Step 1 shows how the cost grows with their number, at rest only.
- They are fixed before the first run and serve issue #24 only (story S0.7.2 takes Epic 0's from its baseline).

## 3. The runs

- **With and without.** Both sides have the same bodies, owner, animals, monsters, clock reads and notes. On the side
  "without", our `companion.tick()` is not called, and nothing else differs.
- **A block** is 1,200 ticks (60 seconds) at the normal 20 ticks a second. Each scene has four in each job, in the order
  with, without, without, with, or the reverse; the job's number decides which, half of the jobs each.
- **Between blocks** everything is made anew: bodies, places, health, food, targets, items. Then 100 ticks to settle.
- **Warm-up:** 6,000 ticks through every scene and both sides, thrown away.
- **Slow ticks stay in,** those with a garbage collection too, and are listed on both sides.

### The scenes, and when one counts

A block that did not have what it is meant to have is **invalid, not quiet**. What must hold all the time is checked on
every tick; what must happen has a least number for each block (own numbers).

| Scene | What happens | It counts only if |
|---|---|---|
| At rest | They stand by their owner | No target, no search, no step, no meal, no job in hand |
| Crowd | At rest, 20 cows a group, their AI off | Each companion has all 20 within its 10 blocks, and no target |
| Following | Their owner walks a loop round a wall | Each walks 20 blocks or more, and catches up at least once |
| Fighting | One zombie for each | Each lands 5 blows or more and takes 5 or more |
| No way | Their owner is walled in | All N search in the 24 ticks named below, in no other, and find no way |

On the side "without" the rule is the scene's outside: the same animals, monsters and owner in the same places. In the
fight all health is put back after every tick, on both sides and outside our clock, so that nobody dies.

**Searches are staged, not waited for.** With no way, a companion searches at once when its owner has moved more than 2
blocks since its last search and that is 40 ticks old or more; if it finds nothing, again 40 ticks later (Verified:
`WayRound.java:332-339` and `451-453`, `SearchBackoff`). So every owner moves 3 blocks inside the walls at measured tick
1, after the 100 ticks of settling, and then every 100 ticks. The run checks that the last search is at least 40 ticks
old at each move, and that all N search, and find nothing, at ticks 1, 41, 101, 141 and so on to 1,141: 24 times.

**The crowd is the same in every scene:** groups of at most 25, each with one stand-in owner, in an arena of its own, 96
blocks from the next. A block starts with one companion to a floor block, within 3 blocks of their owner. Cows, walls
and zombies are for each group. That 25 can rest so is a Hypothesis; step 1 shows it. The report gives owners, group
size and distances. A denser crowd is not tested.

**Written down for each tick:** which bodies really ticked, targets, distance to the owner, blows, searches
(`WayRound#searches`) and cells looked at, time in our ticks, time of the whole server tick, garbage collection.

- **Time in our ticks:** `System.nanoTime` round `companion.tick()`, which the checks already call themselves
  (`FollowProofChecks.java:97`), so the product does not change. The cost of the clock is measured and reported; its
  resolution is not promised [1]. It misses what our push makes the game do later, in the body's own tick.
- **The whole server tick** holds that too, in sum, without saying whose it is: `ServerTickEndEvent#getTickDuration` on
  Paper. That the scheduler's tasks, and so our ticks, lie inside it is a Hypothesis. **The clock test** shows it before
  any block is measured: a task that waits 5 ms must make the tick 5 ms longer.
- **On NeoForge,** the server writes down its tick time *before* `ServerTickEvent.Post` (Verified:
  `MinecraftServer#tickServer`), and the mod's companions tick *in* that event. Its own figure would leave us out, so
  there the clock runs from `Pre` to the last listener of `Post`. If walking moves them into the entity's own tick, as
  `SpikeMod` notes, that is read again before step 3.
- **To explain a bad result, never for a verdict:** spark, Paper's own choice [2]. It samples every 4 ms [3], which
  gives shares and no percentile. It gets `--save-to-file`, or it uploads its report [3].
- **Not used:** JFR, whose sampler can miss samples without saying so [4]; JMH, for code that needs no server [5].

## 4. From ticks to a verdict

One job is one start of the server on one machine. Ticks of one server hang together, so jobs are the samples [6].

| Mark | The job's value for a scene |
|---|---|
| Typical tick | Median of each block; "with" less "without" in each half of the job; the mean of the two |
| Slow tick | 99th percentile of the ticks of both "with" blocks, less those in which all N search |
| Search tick | Only in "No way": median of the ticks of both "with" blocks in which all N search |
| Drift, no mark | Median of the first "without" block less that of the second, with its sign |

Typical and slow tick are judged in all five scenes, the search tick only in "No way"; elsewhere it doesn't apply. The
99th percentile is the value at rank 0.99 times the counted ticks, rounded up, counted from the lowest; it says nothing
about the worst case. Large drifts in opposite directions cancel in a median, so each job's drift is also given without
its sign.

### The interval over the jobs

- **Twelve jobs, fixed before the run, and looked at once.** For each value the twelve are put in order. The third
  lowest and the third highest are the interval for the median job: at least 96% sure, whatever the spread looks like
  (binomial), if the jobs are independent and alike. That is assumed.
- **No second helping.** An "inconclusive" is reported so. A later run, step 2 too, is a new one with its own number of
  jobs, fixed before it starts. No data is carried over.
- **Lost jobs.** Every start is listed. A job that fails before its server starts (download, build) is started again,
  once. After that, a scene without a valid result was **perhaps too slow** if time or memory ran out, the server
  stopped, ticks are missing or the reason is not known. It then gets **no verdict**: otherwise a slow job would vanish,
  and the fast ones would say "within". If the log shows **a fault that has nothing to do with speed,** such as a body
  that was never made, that job has no value for the scene. With nine to eleven values left, the interval is the second
  lowest to the second highest, also at least 96%. No value is ever made up.

### The verdict, read in this order

| # | Question | Yes | No |
|---|---|---|---|
| 1 | Did the clock pass its test, and is every measured tick counted? | Go on | No verdict: mend, run all anew |
| 2 | Is no job lost that may have been too slow, and is the scene valid in nine or more? | Go on | No verdict |
| 3 | Is the drift's interval within 0.5 ms (own number) of 0? | Go on | No verdict: too much drift |
| 4 | Is the interval's upper end at or below the mark? | **Within** | Go on |
| 5 | Is its lower end above the mark? | **Over** | **Inconclusive** |

- **Within every mark that applies, in every scene:** our own code passes for this crowd on machines like these. All
  must hold together, so many scenes do not make this easier to reach by luck.
- **Over in any scene:** a flag to look closer, not 96% sure: one of many comparisons can be over by chance. spark shows
  where the time goes, and the decision waits for that. Walking, fighting or searching is mended: the game's own need a
  `Mob` (record 11), so another route would need our code too. Looking round and deciding is what step 4 compares.
- **Inconclusive:** said so, with the interval. Whether another run is worth it is the owner's call.

### Which machines

- **The verdict comes from GitHub's machines,** and holds for that kind: 4 cores, 16 GB, a new one for each job [7].
- **They are uneven (Tested):** in [trial run
  24](https://github.com/Tal-Kiraifayi/Project-Hallonia/actions/runs/52013235481) the median cost of writing one log
  line was 13 to 80 microseconds over 15 machines. In 20 full Paper runs with 2 GB (trial runs 17, 18, 20 and 24, the
  first five of each), the longest garbage collection was 51 to 1,090 ms. So this run has a server to itself.
- **The owner's PC is a second opinion, without a verdict:** one start on each of three days, all three shown. Only when
  the owner says that no game is being played, and not on 2026-12-31.

## 5. Step 1, to be built now: companions at rest, on Paper

It shows what companions at rest cost, how that grows with their number, and whether the method works. This section,
with sections 2 to 4, is the whole order for the building session. **Not in it:** the other scenes, NeoForge, the brain,
and any change in `core` or `src/main`.

| File | What it does |
|---|---|
| `ServerTimeRun.java` in `spikes/body-paper/src/headless` | The run; `SpikePlugin#startChecks` starts it if asked |
| `spikes/body-paper/build.gradle.kts` | `-PserverTime=<job, 1 to 12>` asks for it; see below |
| `spikes/server_time.py`, `spikes/test_server_time.py` | Validity, values, intervals, verdict; tests in CI |
| The workflow on `trial/github-server-checks` | Twelve jobs, then one that runs the script on their files |

`./gradlew headlessRun -PserverTime=3` is job 3: that task starts the server and has no judge; the script judges the
files. As with `-Preload`, it has a world of its own (`server-time`) and is not combined with `-Plong` or `-Preload`.
The limit is 30 minutes. The AI loop is not started. Only the PO starts the workflow. That a new world with four arenas
does not stall in garbage collection, as one with all checks did, is a Hypothesis; if it does, the workflow keeps the
world in its cache.

**The run, in this order** (all numbers here are own numbers):

1. **World:** as `SpikeRun` sets it, and noon, with `ADVANCE_TIME` and `SPAWN_MOBS` off. Four of `Arena`, kept loaded to
   the end. It goes on when all four say `isTicking`.
2. **Clock test:** 100 ticks in which our task waits 5 ms (it reads the clock until then), and 100 without. The medians
   of the whole tick must differ by 4.5 to 5.5 ms. If not, it writes that and stops.
3. **Warm-up:** the 6,000 ticks, spread evenly over the counts and both sides.
4. **Counts:** 1, 25, 50 and 100 companions, in one, one, two and four arenas. Each job starts one count further on.
5. **Blocks:** four for each count, of 600 ticks here, each after 100 ticks to settle. Odd jobs: with, without, without,
   with. Even jobs the reverse. "With" is ticked while it settles, "without" never.
6. **In a block:** one `StandInOwner` in the middle of each arena. Each companion is made by
   `ScriptedCompanionCheck#makeCompanion`, which gives it its body at once, and put in place by `steering().putAt`: on
   the 25 cells at most 2.83 blocks from the owner's, that one included. They start to follow only beyond 4 blocks.
   After the block, `remove()` for each.

**What it writes:** the commit, processor, Java, heap, the cost of two clock reads and the order of the blocks. Then a
line for each measured tick: job, count, block, side, tick; the time in our ticks (one pair of clock reads round the
loop over all, on both sides); the whole tick from `ServerTickEndEvent`, matched by the tick's number; how many bodies
grew one tick older (`getTicksLived`); how many have an opponent, walk or have searched; how many lines they said; and
garbage collection so far. A slow time never makes the run fail.

- **A block is valid** if all 600 ticks are there, all bodies grew older in each, and the row "At rest" in section 3
  holds: no opponent, no walking, no search, and no line said (a meal or a job would say one).
- **Judged on the typical tick only,** at 25, by the table in section 4. No verdict: the method is mended and step 1 run
  anew. Over: the reason is found first. Only after "within" or "inconclusive" does step 2 follow. None of these says
  anything about record 11.
- **Done when** the script's tests pass in CI, twelve jobs have run, and the report gives: the verdict; for each count
  the typical and the slow tick with their intervals, and the cost for each companion; the drift with and without its
  sign; what the server used without us; every start. A job takes about 18 minutes (Hypothesis).
- **Tests of the script,** on made-up ticks: each row of the table in section 4, a lost job of each kind, the ranks for
  9 to 12 values, the 99th percentile's rank, and a missing tick.

**Step 2** adds the other four scenes to the same run, at 25, with blocks of 1,200 ticks.

## 6. What no result here can tell

- What a played server feels like: real players, a real world, other plugins, what clients must be sent.
- The worst case, memory, the AI loop's cost, slower machines, a later version of the game, NeoForge before step 3.

## The owner's answers (Confirmed, 2026-12-26)

| Asked on a card | The answer chosen, as put |
|---|---|
| 1. What should be known before you decide whether companions keep reflexes we wrote? | "Compare on both" |
| 2. How many active companions in all should be on our test server? | "25 (Recommended)" |
| 3. What share of a step of the server may all test companions take? | "5%, slow 10%, search 50% (Recommended)" |

Under the first answer the card said: "Takes the longest. For this test only, it may use hidden parts of Paper that any
update can change." This page had recommended to measure our own cost only. The questions in full are in this page at
`5d78b99a`.

## Standards alignment

| Element | Standard | Disposition | Reason |
|---|---|---|---|
| One start is one sample | Georges and others, 2007 [6] | Adopt | Section 4 |
| Both sides on one machine | Laaber and others, 2019 [8] | Adapt | Mirrored order in place of a random one |
| Profiler | spark, Paper's preferred one [2] | Adopt | To explain, not to judge |
| Interval | Order statistics, for a median | Adopt | Holds whatever the spread looks like |
| Tick measure | spark's profile [3] | Adapt | It gives no percentile; own clock, file and script |

## Sources, read on 2026-12-26

1. `System.nanoTime`: https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/lang/System.html
2. Paper, profiling: https://docs.papermc.io/paper/profiling
3. spark, commands: https://spark.lucko.me/docs/Command-Usage
4. JEP 509, JFR CPU-time profiling: https://openjdk.org/jeps/509
5. JMH: https://github.com/openjdk/jmh
6. Georges and others, 2007, section 4.2: https://dri.es/files/oopsla07-georges.pdf
7. GitHub's runners: https://docs.github.com/en/actions/reference/runners/github-hosted-runners
8. Laaber and others, 2019: https://research.chalmers.se/publication/511491/file/511491_Fulltext.pdf
