# Server time of a companion's reflexes: how to measure it

- **Status:** Proposed. Nothing is built and nothing is measured.
- **Part of:** issue [#24](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/24) and [decision record
  11](decisions/0011-tier-0-stays-own-code.md) (Proposed). Asked on 2026-12-26 whether to accept that record, the owner
  answered "Measure first": the issue stays open until server time is measured on Paper and NeoForge.
- **Read at:** `main`, `c7b571f5`. **Verified** is read in the source or page named, **Tested** is seen in a run,
  **Hypothesis** is neither. "The game's source" is Minecraft 26.3 as NeoForge patches it. Of Paper only the public API
  was read, not the server's source. "Own number" is a value this document chose.

1. The two routes differ only in **who decides what comes next and who looks around**. Walking, turning and striking are
   Hallonia's code on both, because the game's versions need a `Mob` (record 11).
2. So the first thing measured is our own tick when a companion has nothing to do. **That is the most the game's brain
   could save.** If it is too small to matter, server time is no reason to change route, whatever the brain costs. Then
   the game's own brain on the same body, and a brain-driven mob as a yardstick.

## 1. What is compared

| | What is timed | What it proves | What it does not prove |
|---|---|---|---|
| **A** | Our whole tick for each companion, in five scenes | What companions cost a server | Anything on the brain |
| **B** | Our tick with nothing to do, alone and in a crowd | The most the brain could save | What the brain costs |
| **C** | The game's brain on a mannequin, with no real task | The least the brain route costs | A finished one's cost |
| **D** | A villager and a piglin brute, brain on and off | What the game spends on such a mob | Either route's cost |

- **B against C is the honest comparison:** the same body, scene, machine and job. C is the brain of the check
  `vanilla_brain_on_mannequin` (two sensors, four memories), given six of the game's `DoNothing` behaviours, so that its
  scheduler has something to run; it accepts any `LivingEntity` (Verified: the game's source). C is a floor: a real
  brain has more behaviours and memories, and our walking and fighting on top.
- **D is only a yardstick,** and no result of it changes the route. A villager also looks for beds, work and other
  villagers. The search for its path is asked for inside its brain's tick (`MoveToTargetSink`), but following that path
  is a separate step, `Mob#serverAiStep` (Verified). In our tick both are in one.
- **Where the brain could really be cheaper:** we look for an attacker on every tick (`Fight#nearestAttacker`, all
  entities within 10 blocks); the game's sensors look once in 20 ticks by default (Verified: `Sensor`). That is a
  choice, not a gift of the brain: our code could look less often too, at the price of a later reaction.

| Can it be measured? | Paper | NeoForge |
|---|---|---|
| **A** | Yes, all five scenes | Not yet: the mod's companion stands and sneaks, no more |
| **B** | Yes | In part: the look for an attacker, written again in check code (about ten lines) |
| **C** | Only through server internals, see "Doubts" | Yes: the check exists and ticks its brain by hand |
| **D** | Yes, public API (`Mob#setAware`) | Yes (`Mob#setNoAi`, which also stops its walking physics) |

## 2. The bar, set before measuring

**What the documents give.** A tick has 50 ms ([conventions research](research/mc-java-mod-conventions.md), 5.3). One
session drives 1 to 5 companions, one connection up to 25 (requirement M-02, Confirmed). How many connections an owner
may have is left undefined (O-09), and no document says how many companions a server should bear, nor what share of a
tick they may take. So both are asked below; until they are answered, 25 companions and the shares here are own numbers.
With another number of companions the shares stay and the time for each changes.

| Bar | For 25 companions together | Of a tick | For each |
|---|---|---|---|
| **Good** | Median at most 2.5 ms, 99th percentile at most 5 ms | 5%, 10% | 0.1 ms |
| **Too much** | Median over 5 ms, or 99th percentile over 12.5 ms | 10%, 25% | 0.2 ms |
| **Worst search tick** | All 25 look for a way in one tick: at most 25 ms | 50% | 1 ms |
| **A difference that matters** between routes | 0.5 ms in the median | 1% | 0.02 ms |

| # | Outcome (B is read in the crowd scene) | Decision it leads to |
|---|---|---|
| 1 | B is at most 0.5 ms | The brain cannot save enough to matter: record 11 goes to the owner |
| 2 | B is over 0.5 ms, C less than 0.5 ms cheaper | Time does not speak for the brain: as row 1 |
| 3 | B is over 0.5 ms, C at least 0.5 ms cheaper | Look around less often, measure again; see below |
| 4 | A is "too much" in a scene, or the worst search tick is | A defect to mend, not a reason to change route |
| 5 | A is between "good" and "too much" | An issue for the slowest scene; no change of route |
| 6 | The range (section 3) crosses a bar | Ten more jobs, once; then "not decided" |

- Row 3: if C still wins after that, record 11 is written anew with server time on the brain's side. Row 4: walking,
  fighting and searching are the same code on both routes.
- Each platform is read by itself. If they disagree, record 11 says so, and the owner decides with both numbers.
- Story S0.7.2 takes Epic 0's thresholds from the baseline. These serve only issue #24, and are set first so that the
  numbers cannot bend them.

## 3. How: the tool

- **`System.nanoTime` round our tick is the measure** for A, B and C. Two clock reads for each companion; their cost is
  measured at the start of each run and reported. The clock's resolution is not promised [1]. It misses what our push
  makes the game do later, in the body's own tick.
- **The whole server tick, with and without,** checks A and is the measure for D. It sees that too, but also chunks,
  saving and garbage collection, so small differences drown.
- **spark explains a bad number, it gives no verdict.** It samples every 4 ms by default [3], so it gives shares, not a
  percentile. It is free of safe-point bias on Linux and macOS only [4]. It uploads its report unless told
  `--save-to-file` [3], so that is always given. Paper brings it along; on NeoForge it is one more mod (1.10.199 names
  26.3 [8]).
- **JFR,** Java's own recorder, is for garbage collection. It aims at no more than 1% [5]; its sampler sees only Java
  code and can miss samples without saying so [6]. The game's own tick event holds a smoothed average (Verified:
  `MinecraftServer`), no use for percentiles.
- **JMH** suits pure core code [7], so later `WayFinder` alone. It has no world, so it leaves out the block reads,
  perhaps most of the cost (Hypothesis). **Paper's Timings** are unmaintained, off by default and deprecated [2].
- **Nothing in the product changes.** The checks already call `companion.tick()` themselves
  (`FollowProofChecks.java:97`), so the clock goes round that call, in check code. The check
  `decision_log_line_cost_on_the_main_thread` does the same for the log.
- **A trap on NeoForge:** the server writes down its tick time *before* `ServerTickEvent.Post` (Verified:
  `MinecraftServer#tickServer`), and the mod's companions tick *in* that event. So the server's own tick time does not
  hold our code there. The whole tick is taken from `Pre` to the last listener of `Post`. On Paper the scheduler's tasks
  should lie inside `ServerTickEndEvent#getTickDuration` (Hypothesis; the first run shows it with a task that waits 5
  ms).

### The scenes and counts

All companions of a run stand round **one** stand-in owner on one floor, as they would in play: they see and push each
other, which arenas of their own would hide. That one owner can have 25 in a check is a Hypothesis. The counts are 1, 5,
25 and 50: one companion, one session, one full connection, two of them. The scenes:

| Scene | What happens | Kept going by |
|---|---|---|
| Idle | They stand beside their owner, nothing near | Nothing to do |
| Crowd | Idle, with 20 cows within 10 blocks | Cows with their AI off |
| Following | Their owner walks a loop with a wall and a gap | The check moves the owner, as today |
| Fighting | One zombie for each | Health of both put back between ticks, outside the clock |
| No way | Their owner is walled in | See below |

**No way needs its own figure.** A search looks at up to 2,000 cells, and is asked again after 40 ticks, then 80, up to
400 (Verified: `WayFinder`, `SearchBackoff`). One tick in 400 is too rare for a 99th percentile to show. And when their
owner moves, every companion's wait falls back to 40, so all may search in the same tick. So the cost of a tick with a
search, and the worst tick, are reported by themselves.

### The run

- **Warm-up:** 6,000 ticks of the scenes to come, thrown away. The game can run ticks without waiting
  (`ServerTickManager#requestGameToSprint`), which should make this shorter than five minutes (Hypothesis). Measuring is
  at the normal 20 ticks a second, since a server that rests between ticks is what players have.
- **Is it warm?** The block medians of the first and second half must differ by less than 5% (own number), else the job
  is marked "not steady". The literature asks for a coefficient of variation under 1 or 2% [9].
- **Blocks:** 600 ticks (30 seconds) for each scene and count, each twice, in random order, 100 ticks between them. The
  order's seed is in the result. A, B and C take turns inside one server, never one per machine.
- **The noise floor:** two blocks of the same thing are compared as if they were different, and no smaller difference is
  reported as one. Ticks with a garbage collection are kept, counted and also reported apart.

**The figures:**

- **For each job:** the median, 99th percentile and worst tick of all companions together, and the mean and 95th, which
  story S0.5.4 asks for. The 99th is taken over both blocks: one block's 600 ticks hold only 6 above it.
- **Over the jobs:** one start of the server is one sample, since ticks of one server are not independent [9]. Reported:
  the middle job's value and a 95% bootstrap range over the jobs.
- **How many jobs:** ten. With both sides on the same machine, ten machines found slowdowns in every case of a cloud
  study, and twenty found one under 10% in about four of five [10]. Ten are enough here if the same thing measured twice
  differs by less than 0.5 ms over all jobs; if not, or if the range crosses a bar, row 6 applies.

**Which machine for which number:**

- **GitHub's machines:** 4 cores, 16 GB, a new virtual machine for each job [11]. Trust differences and ratios inside a
  job, never the milliseconds of one job.
- **The owner's PC, no game running:** a real computer, with Windows and more on it. Trust its milliseconds, for a
  server like it, if a second day says the same.
- **How uneven GitHub's are (Tested):** the same check on the same commit, 15 machines ([trial run
  24](https://github.com/Tal-Kiraifayi/Project-Hallonia/actions/runs/52013235481)): the median cost of a log line was 13
  to 80 microseconds, six times apart. It ran unwarmed beside about 400 other checks; a quiet run should be better.
- **Garbage collection there (Tested):** in 20 full Paper runs (trial runs 17, 18, 20 and 24, the first five of each, 2
  GB) the median pause was 11 to 19 ms, and the longest of a run 51 to 1,090 ms. That is far more than a companion
  should cost (Hypothesis), so these runs need a server of their own with few chunks.
- **A bar counts as met** when the upper end of the range meets it on GitHub **and** a run on the PC does. Each job also
  times one fixed search in the core, so that a slow machine shows itself.

## 4. What exists, and the first slice

On Paper `SpikeRun`, `Arena`, `StandInOwner` and `makeCompanion` make the scenes, and `-Preload` (one check alone, with
its own list of expected results) is the pattern for a run of its own. On NeoForge `vanilla_brain_on_mannequin` is the
start of C, and on both `piglin_brute_angry_at_memory` that of D's fight. The workflow on `trial/github-server-checks`
sets up both servers and runs jobs side by side.

**Slice 1: B on Paper.** The smallest run that can already decide for Paper (row 1), with the public API only.

| File | What it does |
|---|---|
| `spikes/body-paper/src/headless/.../ServerTimeRun.java` | Builds the floor, runs the blocks, writes the raw file |
| `spikes/body-paper/build.gradle.kts` | `-PserverTime`: this run alone, never among the checks |
| `spikes/server_time.py` and `test_server_time.py` | The figures and the row of the decision table; tests in CI |
| A job in the trial workflow | Ten jobs, files kept |

- **Blocks:** idle with 1, idle with 25, crowd with 25, and 25 bodies without our tick. Each twice.
- **Time:** eight blocks are 4 minutes, the gaps under 1, the warm-up at most 5: about 10 minutes, and 12 to 15 with the
  build (Hypothesis). The run limit is 10 minutes today, so it is started with `-PcheckRunLimitMinutes=20`.
- **Raw file,** `server-time-ticks.tsv`, one line for each tick: `block`, `scene`, `count`, `arm`, `tick`, `all_ns`,
  `slowest_ns`, `server_tick_ns`, `gc_ms`. About 4,800 lines. Beside it, `server-time-machine.tsv`: commit, seed,
  processor, cores, Java, heap, cost of a clock read, fixed search.
- **It never passes or fails on a time,** only if a scene did not hold: a body gone, an attacker in the idle scene.

**Then:** slice 2, B in part and C on NeoForge, in one server. Slice 3, A on Paper, all scenes and counts. Slice 4, D on
both. Slice 5, A on NeoForge, once the mod's companion walks and fights (S0.4.2).

## 5. What the result cannot tell

- What a **finished** companion on the game's brain would cost. Nobody will have built one. Nor **NeoForge's full cost**
  until the mod walks and fights: slice 2 is a part, and is to be called one.
- What a **played** server feels like: real players, a real world, other plugins, chunks being made. Stand-in owners
  send nothing over the network, and what clients must be sent about 25 moving bodies is not in our tick.
- Whether the brain is **better**: record 11's other reasons stand or fall without this number. Nor memory, what the AI
  loop costs, a later version of the game, or a server much slower than these machines.

## Questions for the owner

**1. How many companions should one server carry without players feeling it?**
- **25 (recommended).** One player with five full squads, or five players with five each.
- 50. Two such players, or ten with five each. Each companion may then cost half as much.
- 100. A busy public server. Companions might have to react a little later to stay cheap.

**2. How much of the server's working time may all those companions use together?**
- **A twentieth most of the time, a tenth at bad moments (recommended).** Nobody should notice them.
- A tenth, and a quarter at bad moments. Fine on a small server; a full one may stutter sooner.
- As little as can be. Companions may think less often, so they notice an attacker later.

**3. On NeoForge a companion only stands beside you today. When is it measured enough to decide?**
- **Measure what is there now, decide, and measure again once they walk and fight (recommended).** Nothing waits, and a
  bad surprise later is still seen before players get it.
- Wait until they walk and fight there. A fuller number; the decision stays open until then.
- Decide on Paper's number alone. Quickest, but it is not what "Measure first" asked for.

## Doubts

- **C on Paper.** Record 11 says it cannot be measured there without breaking the rule on internals. The [loop
  contract](epic-0-loop-contract.md) (section 10) counts internals in the product's code only and leaves out
  `src/headless`, but it gives as its reason a proxy over a *public* interface. Reaching into the server is another
  case, so it needs a ruling of its own. If row 1 applies, the decision does not need it, though the issue's line "the
  cost of each route is measured on both platforms" is then not met to the letter. If row 1 does not apply on Paper,
  that ruling is needed.
- **B holds a little more than deciding and looking,** such as hunger, which the brain route would keep, so the true
  saving is smaller. That deciding costs no more in a fight than at rest is a Hypothesis; slice 3 shows it.
- `Mob#setAware(false)` may switch off more than the brain ("other unspecified behaviours" [12]).

## Standards alignment

| Element | Standard | Disposition | Reason |
|---|---|---|---|
| Repetition | "Statistically rigorous Java performance evaluation" [9] | Adapt | Random blocks inside one start |
| Shared machines | "Software microbenchmarking in the cloud" [10] | Adopt | Both sides on one machine, random order |
| Tick measure | spark's profile [3] | Adapt | Its 4 ms samples give no percentile; own clock, as in the log's check |
| Profiler | spark, Paper's preferred one [2] | Adopt | For explaining only |
| Benchmark harness | JMH [7] | Adopt, later | For the core's search; our tick needs a running server |

## Sources

All read on 2026-12-26. [12] is the page for 26.2; that the method is in the API for 26.3 was seen in its jar.

1. `System.nanoTime`: https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/lang/System.html
2. Paper, profiling: https://docs.papermc.io/paper/profiling
3. spark, commands: https://spark.lucko.me/docs/Command-Usage
4. spark, async-profiler: https://spark.lucko.me/docs/misc/Using-async-profiler
5. JEP 328, Flight Recorder: https://openjdk.org/jeps/328
6. JEP 509, JFR CPU-time profiling: https://openjdk.org/jeps/509
7. JMH: https://github.com/openjdk/jmh
8. spark's versions for NeoForge: https://api.modrinth.com/v2/project/spark/version
9. Georges and others, 2007, section 4.2: https://dri.es/files/oopsla07-georges.pdf
10. Laaber and others, 2019: https://research.chalmers.se/publication/511491/file/511491_Fulltext.pdf
11. GitHub's runners: https://docs.github.com/en/actions/reference/runners/github-hosted-runners
12. Paper API, `Mob`: https://jd.papermc.io/paper/26.2/org/bukkit/entity/Mob.html
