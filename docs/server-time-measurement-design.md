# Server time of a companion's reflexes: how to measure it

- **Status:** Proposed. Nothing is built and nothing is measured.
- **Part of:** issue [#24](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/24) and [decision record
  11](decisions/0011-tier-0-stays-own-code.md) (Proposed). Asked on 2026-12-26 whether to accept that record, the owner
  answered "Measure first": the issue stays open until server time is measured on Paper and NeoForge.
- **Read at:** `main`, `c7b571f5`. **Verified** is read in the source or page named, **Tested** is seen in a run,
  **Hypothesis** is neither. "The game's source" is Minecraft 26.3 as NeoForge patches it. Of Paper only the public API
  was read. "Own number" is a value this document chose.

## 1. Recommendation

**Measure what our own companions cost, against a budget. Do not pay for a contest with the game's brain now.**

- **What the budget check gives:** whether our companions pass three marks for server time in five test scenes. If they
  do, server time is no reason to go looking for another way.
- **What it does not give:** whether the game's brain would be cheaper, or how many companions a real server can carry.
- **Why the contest is not worth its price now:** to be fair, both sides must notice, choose and do the same, equally
  often. The mod's companion does not walk or fight yet, so on NeoForge both would have to be built first. On Paper the
  brain is reached only through server internals, which record 11 rules out.
- **What stays unmet:** issue #24 wants "the cost of each route" on both platforms. Question 1 asks to give that up.
- **When the owner decides record 11:** after step 3, or step 4 if they ask for it. Steps 1 and 2 alone settle nothing.

| Step | What | When |
|---|---|---|
| 1 | At rest on Paper: a screen, and a test of the method | First slice, section 5 |
| 2 | The budget check on Paper, five scenes | After step 1 says "within" or "inconclusive" |
| 3 | The same check on NeoForge | Once the mod's companion walks and fights (S0.4.2) |
| 4 | The contest, section 6 | Only if the owner asks for it; steps 2 and 3 may give a reason |

## 2. The budget

**What the documents give.** A tick has 50 ms for everything, the game and other plugins too ([conventions
research](research/mc-java-mod-conventions.md), 5.3). One connection drives up to 25 companions (requirement M-02,
Confirmed); how many connections an owner may have is left undefined (O-09). No document says how many companions to
test with or what share of a tick they may take. So the owner is asked for **N**, the number of active companions in all
on the test server (question 2), and for the three shares (question 3). The shares below are a **proposal**.

| Mark, for all N together | What it is, for each job | Proposed | Of a tick |
|---|---|---|---|
| **Typical tick** | What a typical tick gets longer by: median of the whole tick, with less without | 2.5 ms | 5% |
| **Slow tick** | Time in our own ticks: 99th percentile, without the ticks in which all search | 5 ms | 10% |
| **Search tick** | Time in our own ticks when all N search at once: median | 25 ms | 50% |

- **They are marks for the median job, not caps.** A server at 49 ms that gets 2 ms more passes, and still no longer
  reaches 20 ticks a second. So the report also says how much of the 50 ms was used without us.
- **The search mark is the same in every option of question 3:** it is for a moment that passes, not for every tick.
- **The marks are for all N, not for each one.** With 50 companions there is half as much for each; that does not mean
  the cost grows in a straight line. Step 1 shows how it grows at rest, and only there.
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
blocks from the next. A block starts with one companion to a floor block, within 3 blocks of their owner. So 50 are two
groups and 100 are four. Cows, walls and zombies are for each group. That 25 can rest so is a Hypothesis; step 1 shows
it. The report gives owners, group size and distances. A denser crowd is not tested.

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
  there the clock runs from `Pre` to the last listener of `Post`.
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
  `Mob` (record 11), so another route would need our code too. Looking round and deciding speaks for section 6.
- **Inconclusive:** said so, with the interval. Whether another run is worth it is the owner's call.

### Which machines

- **The verdict comes from GitHub's machines,** and holds for that kind: 4 cores, 16 GB, a new one for each job [7].
- **They are uneven (Tested):** in [trial run
  24](https://github.com/Tal-Kiraifayi/Project-Hallonia/actions/runs/52013235481) the median cost of writing one log
  line was 13 to 80 microseconds over 15 machines. In 20 full Paper runs with 2 GB (trial runs 17, 18, 20 and 24, the
  first five of each), the longest garbage collection was 51 to 1,090 ms. So this run has a server to itself.
- **The owner's PC is a second opinion, without a verdict:** one start on each of three days, all three shown. Only when
  the owner says that no game is being played, and not on 2026-12-31.

## 5. The first slice: at rest, on Paper

It shows what companions at rest cost, how that grows with their number, and whether the method works: clocks, drift, 25
round one owner. It does not show the other scenes, or what the game's brain would cost.

- **Judged on the typical tick only,** at the owner's N, or 25 without one, by the table in section 4. No verdict: the
  method is mended and step 1 run anew. Over: the reason is found first. Only after "within" or "inconclusive" does step
  2 follow. None of these says anything about record 11.
- **Built on what exists:** `SpikeRun`, `Arena`, `StandInOwner`, `makeCompanion`. A slow time never makes the run fail.
- **Blocks:** 1, 25, 50 and 100 companions, 600 ticks each here, four blocks for each number. About 18 minutes for a job
  with the build (Hypothesis), twelve side by side.
- **Step 2** takes the owner's N only, in five scenes: about 30 minutes for a job (Hypothesis); a run's time limit is 10
  today.

| File | What it does |
|---|---|
| `ServerTimeRun.java` in `spikes/body-paper/src/headless` | Runs the blocks and writes one line for each tick |
| `spikes/body-paper/build.gradle.kts` | `-PserverTime`: this run alone, as `-Preload` does it |
| `spikes/server_time.py`, `spikes/test_server_time.py` | Validity, values, intervals, verdict; tests in CI |
| The workflow on `trial/github-server-checks` | Twelve jobs; raw files and the list of starts are kept |

## 6. The contest, if it is ever wanted

On NeoForge, once our own walking and fighting run there; which is cheaper on Paper then stays unknown. On Paper as well
only if the owner makes an exception to record 11's "no server internals", for test code alone. Both sides are matched,
or the block is invalid: they notice the same creatures within the same 10 blocks, choose the same attacker on the same
tick, and use the same code of ours to walk and strike. Both do so every tick, then both every 20; today ours looks
every tick and the game's sensors every 20.

- **The value for each job, scene and number** is our whole server tick less the brain's, paired as in section 4. At
  least 0.5 ms (1% of a tick, own number) for N companions is a saving that matters. Lost jobs count as in section 4.
- **Lower end of the interval at 0.5 ms or more:** supports a saving that matters, and justifies a prototype, not a new
  record 11, which has other reasons too. **Upper end below 0.5 ms:** rules it out, for that scene and platform.
  **Anything else:** inconclusive.
- **Not a shortcut:** the check `vanilla_brain_on_mannequin` beside our tick at rest. It decides nothing and reaches
  nothing, so it gives neither the least nor the most that the brain route would cost or save.

## 7. What no result here can tell

- What a played server feels like: real players, a real world, other plugins, what clients must be sent.
- The worst case, memory, the AI loop's cost, slower machines, a later version of the game, NeoForge before step 3.

## Questions for the owner

**1. What should be known before you decide whether companions keep reflexes we wrote, rather than use the game's own
way of steering its creatures? In every case you decide after companions on NeoForge can walk and fight. The first test
alone settles nothing.**
- **Whether ours take little enough of the server's time, in five situations, on Paper and NeoForge (recommended).** You
  give up knowing which way is cheaper; issue 24 stops asking.
- The same, plus a comparison with the game's way on NeoForge. Later. You give up the comparison on Paper: which is
  cheaper there stays unknown.
- The same, plus a comparison on both. Latest. You give up a rule, for this test only: it may use hidden parts of Paper
  that any update can change.

**2. How many active companions in all should be on our test server? This sets the size of the test crowd. It does not
tell how many a real server can carry.**
- **25 (recommended).** As many as one link to an AI app may have. For example five squads of five.
- 50. For example ten squads of five. Twice as many share the same part of the server's time.
- 100. For example twenty squads of five. Four times as many share the same part of the server's time.

**3. The server works in steps, 20 a second. What share of one may all test companions take? Typical: what a usual step
grows by. Slow: the time our own calls fit into on 99 in 100 steps, apart from group searches. Searching: a typical step
when all search together. We judge the middle run, not a cap. These last two miss later work caused by those calls.**
- **Typical 5%, slow 10%, searching 50% (recommended).** Pass marks for our tests, not limits: a server that is almost
  full can still fall behind.
- Typical 10%, slow 20%, searching 50%. Easier to pass, so heavier companions are accepted. A busy server has less room
  left.
- Typical 2%, slow 5%, searching 50%. Harder to pass. If companions miss a mark, we look for the cause first, and your
  decision comes later.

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
