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

- **What the budget check gives:** whether a server can bear our companions. If it can, server time is no reason to go
  looking for another way, and the owner can decide record 11 on its other reasons.
- **What it does not give:** whether the game's brain would be cheaper. Nobody would know.
- **Why the contest is not worth its price now:** to be fair, both sides must notice the same things, choose the same
  and do the same, equally often. The mod's companion does not walk or fight yet, so on NeoForge both sides would have
  to be built first. On Paper the brain is reached only through server internals, which record 11 rules out.
- **What stays unmet:** issue #24 asks for "the cost of each route" on both platforms. The budget check does not meet
  that. Only the owner can accept less: question 1.

| Step | What | When |
|---|---|---|
| 1 | At rest on Paper: a screen, and a test of the method | First slice, section 5 |
| 2 | The budget check on Paper, five scenes | After step 1 |
| 3 | The same check on NeoForge | Once the mod's companion walks and fights (S0.4.2) |
| 4 | The contest, section 6 | Only if the owner asks for it, or step 2 gives a reason |

## 2. The budget

**What the documents give.** A tick has 50 ms ([conventions research](research/mc-java-mod-conventions.md), 5.3), and
that is for everything: the game itself, its mobs, chunks and other plugins are in it. One session drives up to 5
companions, one connection up to 25 (requirement M-02, Confirmed). How many connections an owner may have is left
undefined (O-09). No document says how many companions a server should bear or what share of a tick they may take. So
the owner is asked for the number **N** (question 2), and the shares below are a **proposal** (question 3), not a
promise that nobody would notice.

| Bar, for N companions together | What is compared with it, for each job | Proposed | Share |
|---|---|---|---|
| **Typical tick** | Median of the whole server tick, with our tick less without | 2.5 ms | 5% |
| **Slow tick** | 99th percentile of the time inside our own ticks | 5 ms | 10% |
| **Search tick** | Median time inside our ticks when all N search at once | 25 ms | 50% |

The bars are fixed before the first run and serve issue #24 only (story S0.7.2 takes Epic 0's from its baseline). The
report also says how much of the 50 ms the server used without us, since what is left over depends on that.

## 3. The runs

- **With and without.** Both sides have the same bodies, owner, animals, monsters, clock reads and notes. On the side
  "without", our `companion.tick()` is not called, and nothing else differs.
- **A block** is 1,200 ticks (60 seconds) at the normal 20 ticks a second. Each scene has four in each job, in the order
  with, without, without, with, or the reverse; the job's number decides which, half of the jobs each.
- **Between blocks** everything is made anew: bodies, places, health, food, targets, dropped items. Then 100 ticks to
  settle.
- **Warm-up:** 6,000 ticks through every scene and both sides, thrown away. The game can run ticks without waiting
  (`ServerTickManager#requestGameToSprint`), which may shorten it (Hypothesis).
- **Slow ticks stay in,** those with a garbage collection too, and are listed on both sides.

### The scenes, and when one counts

A block that did not have what it is meant to have is **invalid, not quiet**. The run checks it on every tick.

| Scene | What happens | It counts only if |
|---|---|---|
| At rest | They stand by their owner | No target, no search, no step, no meal, no job in hand |
| Crowd | At rest, 20 cows with their AI off | Each companion has all 20 within its 10 blocks, and no target |
| Following | Their owner walks a loop round a wall | Each one moves, and gets back within reach of their owner |
| Fighting | One zombie for each | Each has a target, and blows land on both sides |
| No way | Their owner is walled in | All N search in the same tick, when staged, and find no way |

On the side "without" the rule is the scene's outside: the same animals, monsters and owner in the same places. In the
fight all health is put back after every tick, on both sides and outside our clock, so that nobody dies.

**Searches are staged, not waited for.** A companion with no way searches at once when its owner has moved more than 2
blocks and its last search is 40 ticks old or more (Verified: `WayRound#waiting`, `WayRound.java:451-453`). So the check
moves the owner 3 blocks inside the walls every 100 ticks, and all N search together, then and once more 40 ticks later:
24 times in a block. A player can cause that by walking about. It is not proven to be the worst case.

**Written down for each tick:** which bodies really ticked, their targets, their distance to the owner, searches
(`WayRound#searches`) and the cells looked at (from the reason that is logged), time in our ticks, time of the whole
server tick, and garbage collection. That N companions can share one stand-in owner, and stay at rest when 100 push each
other, is a Hypothesis; step 1 shows it. If not, they get several owners.

- **Time in our ticks:** `System.nanoTime` round `companion.tick()`, which the checks already call themselves
  (`FollowProofChecks.java:97`), so the product does not change. The cost of the clock is measured and reported; its
  resolution is not promised [1]. It misses what our push makes the game do later, in the body's own tick.
- **The whole server tick** sees that too: `ServerTickEndEvent#getTickDuration` on Paper. That the scheduler's tasks,
  and so our ticks, lie inside it is a Hypothesis; step 1 tests it with a task that waits 5 ms.
- **On NeoForge,** the server writes down its tick time *before* `ServerTickEvent.Post` (Verified:
  `MinecraftServer#tickServer`), and the mod's companions tick *in* that event. Its own figure would leave us out, so
  there the clock runs from `Pre` to the last listener of `Post`.
- **To explain a bad result, never for a verdict:** spark, Paper's own choice [2]. It samples every 4 ms [3], which
  gives shares and no percentile. It gets `--save-to-file`, or it uploads its report [3].
- **Not used:** JFR (its sampler can miss samples without saying so [4], and the game's own tick event holds a smoothed
  average; Verified: `MinecraftServer`), JMH (for pure core code [5]; our tick needs a server), Paper's Timings (old
  [2]).

## 4. From ticks to a verdict

One job is one start of the server on one machine. Ticks of one server hang together, so jobs are the samples [6].

| Bar | The job's value for a scene |
|---|---|
| Typical tick | Median of each block; "with" less "without" in each half of the job; the mean of the two |
| Slow tick | 99th percentile of the 2,400 ticks of both "with" blocks; with no way, of those without a search |
| Search tick | Median of the ticks of both "with" blocks in which all N search |
| Noise | Median of the first "without" block less that of the second |

The slow tick's value rests on about 24 ticks that hang together. It says how a job's slow ticks usually are, and
nothing about the worst case.

### The interval over the jobs

- **Twelve jobs, fixed before the run, and looked at once.** For each value the twelve are put in order. The third
  lowest and the third highest are the interval for the median job: at least 96% sure, whatever the spread looks like
  (binomial). With nine to eleven values it is the second lowest and second highest, also at least 96%.
- **No second helping.** If the answer is "inconclusive", it is reported so. A later run is a new one with its own fixed
  number, and its data is not added to the old. Step 1's spread may set another number for step 2, before step 2 starts,
  and step 1's data is not used again.
- **Failed jobs.** One that fails before its first measured block is started again, once, with the same number. One that
  fails later is never run again. If it ran out of time or the server stopped, its missing values count as the highest
  of all, because slowness may be the cause. Every start is listed.
- **An invalid block** takes away that job's value for that scene, and is listed.

### The verdict, read in this order

| # | Question | Yes | No |
|---|---|---|---|
| 1 | Is the scene valid in at least nine jobs? | Go on | No verdict: mend the scene, run all anew |
| 2 | Is the noise interval within 0.5 ms (own number) of 0? | Go on | No verdict: too noisy |
| 3 | Is the interval's upper end at or below the bar? | **Within** | Go on |
| 4 | Is its lower end above the bar? | **Over** | **Inconclusive** |

Then, for issue #24:

- **Within every bar in every scene:** our own code is affordable for N companions on machines like these. All must hold
  together, so many scenes do not make this easier to reach by luck.
- **Over in any scene:** spark shows where the time goes. If it is walking, fighting or searching, that is mended; the
  game's own versions of these need a `Mob` (record 11), so another route would need our code for them too. If it is
  looking round and deciding, that is a reason to pay for section 6.
- **Inconclusive:** said so, with the interval. Whether another run is worth it is the owner's call.

### Which machines

- **The verdict comes from GitHub's machines:** 4 cores and 16 GB, a new virtual machine for each job [7]. It holds for
  machines of that kind.
- **They are uneven (Tested):** in [trial run
  24](https://github.com/Tal-Kiraifayi/Project-Hallonia/actions/runs/52013235481) the median cost of writing one log
  line was 13 to 80 microseconds over 15 machines, same commit and check, unwarmed, beside about 400 other checks.
- **Garbage collection is large there (Tested):** in 20 full Paper runs with 2 GB (trial runs 17, 18, 20 and 24, the
  first five of each), the longest pause of a run was 51 to 1,090 ms. So this run has a server to itself, with few
  chunks.
- **The owner's PC is a second opinion, without a verdict:** one start on each of three days. All three values and the
  middle one are shown. It is used only when the owner says that no game is being played, and not on 2026-12-31.

## 5. The first slice: at rest, on Paper

| It shows | It does not show |
|---|---|
| What companions at rest cost, in this scene, on these machines | Following, fighting or searching |
| Whether the cost for each one grows with their number | What the game's brain would cost, or could save |
| Whether the method works: noise, clocks, 100 round one owner | Work put off to later ticks; a played server |

- **Judged on the typical tick only,** at the owner's N, or 25 without one. Over: step 2 waits until the reason is
  found. Otherwise step 2 follows. Neither says anything about record 11.
- **Blocks:** 1, 25, 50 and 100 companions, 600 ticks each here, four blocks for each number: 8 minutes. With warm-up
  and settling about 15, with the build about 18 (Hypothesis). Twelve jobs side by side.
- **Step 2** takes the owner's N only: five scenes, four blocks of a minute: 20 minutes, about 30 for a job
  (Hypothesis). `-PcheckRunLimitMinutes` raises today's limit of 10.

| File | What it does |
|---|---|
| `ServerTimeRun.java` in `spikes/body-paper/src/headless` | Makes the scene, runs the blocks, writes one line a tick |
| `spikes/body-paper/build.gradle.kts` | `-PserverTime`: this run alone, as `-Preload` does it |
| `spikes/server_time.py`, `spikes/test_server_time.py` | Validity, values, intervals, verdict; tests in CI |
| The workflow on `trial/github-server-checks` | Twelve jobs; raw files and the list of starts are kept |

It builds on `SpikeRun`, `Arena`, `StandInOwner` and `makeCompanion`. Beside the ticks it writes the commit, processor,
Java, heap and the order of the blocks. A slow time never makes it fail, only a broken scene does.

## 6. The contest, if it is ever wanted

**One platform is enough to learn from:** NeoForge, once our own walking and fighting run there. Both sides are matched:

| Must be the same | How |
|---|---|
| What is noticed | The same creatures within the same 10 blocks |
| What is decided | The same attacker chosen on the same tick; a block where the choices differ is invalid |
| What is reached | The same code of ours walks and strikes; the same blows land |
| How often | Both every tick, then both every 20. Today: ours every tick, the game's sensors every 20 |

- **The value for each job, scene and number** is our whole server tick less the brain's, paired as in section 4. At
  least 0.5 ms (1% of a tick, own number) for N companions is a saving that matters. A lost job has no value here.
- **Lower end of the interval at 0.5 ms or more:** supports a saving that matters. **Upper end below 0.5 ms:** rules it
  out, for that scene and platform. **Anything else:** inconclusive.
- **A win for the brain justifies a prototype,** not a new record 11: that has other reasons too, such as no public way
  in on Paper and one shared order of a tick.
- **Not a shortcut:** the check `vanilla_brain_on_mannequin`, with its two sensors, and perhaps some empty tasks, beside
  our tick at rest. It notices other things, decides nothing and reaches nothing. So it is neither the least nor the
  most the brain route would cost, and our tick at rest is no upper limit on what that route could save.

## 7. What no result here can tell

- What a played server feels like: real players, a real world, other plugins, what clients must be sent.
- The worst case, memory, the AI loop's cost, slower machines, a later version of the game, NeoForge before step 3.

## Questions for the owner

**1. What do you need to know before you decide whether companions keep our own reflexes?**
- **That ours are cheap enough for a server (recommended).** Paper first, NeoForge once they walk and fight there. You
  would decide without knowing whether the game's own way is cheaper, and drop that wish from the issue.
- Also a fair contest between the two on NeoForge. The decision waits until they walk and fight there. For players
  nothing changes.
- A fair contest on both. As above, and for the test on Paper we would have to reach into parts of the server that can
  change with any update.

**2. How many companions should one server carry?**
- **25 (recommended).** One player with five full squads, or five players with one squad each.
- 50. Ten players with a squad each. Each companion may then cost half as much.
- 100. A busy public server. Companions might have to react a little later to stay cheap.

**3. How much of the server's working time may they use together?**
- **A twentieth most of the time, a tenth in slow moments (recommended).** Most is left for the game and other add-ons.
- A tenth, and a fifth in slow moments. More room for clever companions; a full server stutters sooner.
- A fiftieth, and a twentieth in slow moments. Safest for the server; they may notice an attacker later.

## Standards alignment

| Element | Standard | Disposition | Reason |
|---|---|---|---|
| One start is one sample | Georges and others, 2007 [6] | Adopt | Section 4 |
| Both sides on one machine | Laaber and others, 2019 [8] | Adapt | Mirrored order in place of a random one |
| Profiler | spark, Paper's preferred one [2] | Adopt | To explain, not to judge |
| Interval | Order statistics, for a median | Adopt | Holds whatever the spread looks like |
| Tick measure | spark's profile [3] | Adapt | It gives no percentile; own clock, file and script |

## Sources

Read on 2026-12-26:

1. `System.nanoTime`: https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/lang/System.html
2. Paper, profiling: https://docs.papermc.io/paper/profiling
3. spark, commands: https://spark.lucko.me/docs/Command-Usage
4. JEP 509, JFR CPU-time profiling: https://openjdk.org/jeps/509
5. JMH: https://github.com/openjdk/jmh
6. Georges and others, 2007, section 4.2: https://dri.es/files/oopsla07-georges.pdf
7. GitHub's runners: https://docs.github.com/en/actions/reference/runners/github-hosted-runners
8. Laaber and others, 2019: https://research.chalmers.se/publication/511491/file/511491_Fulltext.pdf
