# Server time of a companion's reflexes: how to measure it

- **Status:** Proposed; the owner's answers at the end are Confirmed. Step 1 is built (#431) and was measured once,
  with the verdict "within":
  [its results](server-time-step-1-results.md). Step 2 was measured once (2026-12-27), with the verdict "over" in one
  mark: [section 5b](#5b-step-2-the-counted-run-2026-12-27).
- **Part of:** issue [#24](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/24) and [decision record
  11](decisions/0011-tier-0-stays-own-code.md) (Proposed). Asked to accept it, the owner said "Measure first"
  (2026-12-26).
- **Second page:** [the comparison with the game's brain](brain-comparison-design.md), step 4 below.
- **Read at:** `main`, `eb292d4e`. **Verified** is read in the source or page named, **Tested** seen in a run,
  **Hypothesis** neither. Read: the game's 26.3 with NeoForge's patches, Paper's public API. "Own number": chosen here.

## 1. The plan

**Measure what our own companions cost, against a budget. Then compare with the game's brain, on both platforms.**
- **Steps 1 to 3 give** whether our companions pass three marks for server time in five test scenes. **Step 4 gives**
  which way is cheaper, where the two ways differ. None gives how many companions a real server can carry.
- **What each step costs** is on step 4's page, section 7.
- **The owner decides record 11 after step 4,** so after companions on NeoForge can walk and fight.

| Step | What | When |
|---|---|---|
| 1 | At rest on Paper: a screen, and a test of the method | Now: section 5 |
| 2 | The budget check on Paper, four scenes at 25 | Done: "over" in one mark, section 5b |
| 3 | The same check on NeoForge | Once the mod's companion walks and fights (S0.4.2) |
| 4 | The comparison, on NeoForge and on Paper | After step 3, on its [own page](brain-comparison-design.md) |

## 2. The budget

**What the documents give.** A tick has 50 ms for everything, the game and other plugins too ([conventions
research](research/mc-java-mod-conventions.md), 5.3). The owner set **N**, the number of active companions in all on the
test server, to **25** (what one connection drives, M-02), and the three shares below (Confirmed, 2026-12-26).

| Mark, for all N together | What it is, for each job | At most | Of a tick |
|---|---|---|---|
| **Typical tick** | What a typical tick gets longer by: median of the whole tick, with less without | 2.5 ms | 5% |
| **Slow tick** | Time in our own ticks: 99th percentile, without the ticks in which all search | 5 ms | 10% |
| **Search tick** | Time in our own ticks when all N search at once: median | 25 ms | 50% |

- **They are marks for the median job, not caps.** A server at 49 ms that gets 2 ms more passes, and still no longer
  reaches 20 ticks a second. So the report also says how much of the 50 ms was used without us.
- **They are fixed before the first run,** for all 25, not for each one, and for issue #24 only (not S0.7.2).

## 3. The runs

- **With and without.** Both sides have the same bodies, owner, animals, monsters, clock reads and notes. On the side
  "without", our `companion.tick()` is not called; the script does nothing else differently.
- **A block** is 1,200 ticks (60 seconds) at the normal 20 ticks a second. Each scene has four in each job, in the order
  with, without, without, with, or the reverse; the job's number decides which, half of the jobs each (section 5).
- **Between blocks** everything is made anew: bodies, places, health, food, targets, items. Then 100 ticks to settle.
- **Warm-up:** 6,000 ticks through every scene and both sides, thrown away.
- **Slow ticks stay in,** those with a garbage collection too. The report counts those over 50 ms.

### The scenes, and when one counts

A block that did not have what it is meant to have is **invalid, not quiet**. What must hold all the time is checked on
every tick; what must happen has a least number for each block (own numbers).

| Scene | What happens | It counts only if |
|---|---|---|
| At rest | They stand by their owner | No target, no search, no step, no meal, no job in hand |
| Crowd | At rest, 20 cows a group, their AI off | Each companion has all 20 within its 10 blocks, and no target |
| Following | Their owner walks a loop round a wall | Each walks 20 blocks or more, and catches up at least once |
| Fighting | One zombie for each | Each lands 5 blows or more and takes 5 or more |
| No way | Their owner is walled in | All N search in the 24 ticks named below, in no other; no way, or none nearer |

**The side "without" gets what comes from outside,** by the same script: the arena, the owner's moves, and bodies, cows
and zombies at their start. It need not repeat what follows from our ticks, such as bodies that walk: that is our cost.
In the fight all health is put back after every tick, on both sides and outside our clock, so that nobody dies.

**"No way" has its own floor and its own script** (own numbers; built in step 2 and run once: section 5b):

- **Floor:** 48 by 48 blocks, level. In the middle a closed box, 13 by 11 outside, with walls 3 high. In it the owner
  has two places, 3 blocks apart along its longer side, both at least 5.5 blocks from the middle of any floor block
  outside. So all stay beyond the 4 blocks at which following starts, and outside the 2.5 a search aims for.
- **Start:** the 25 stand 5 by 5 before a short side, at most 14 blocks from both places, inside the leash of 16. They
  walk to the box, find no way and stand. A search looks at 1,800 to 2,000 cells there (calculated); 2,000 is the limit.
- **Settling takes 300 ticks here.** At tick 100 of them every owner goes to the second place. Each companion then
  searches by tick 140, again 40 ticks later and again 80 after that, so by tick 260, and next not before tick 380.
- **Before measured tick 1** the run checks that all say `hasNoWay` or `isLeftBehind`, last search 40 ticks old or more.
- **Then every owner changes place at tick 1 and every 100 ticks.** All search at once, since the owner moved more than
  2 blocks, and again 40 ticks later. Then the wait doubles to 80, so the next search would come at 121; but the move at
  101 comes first and starts the wait over (Verified: `WayRound.java:332-339` and `451-453`, `SearchBackoff`). So all
  search at ticks 1, 41, 101, 141 and so on to 1,141: 24 times.

**A group** is at most 25 with one stand-in owner, in an arena 96 blocks from the next. Except in "No way", each starts
on a floor block of its own, within 3 blocks of the owner. That 25 can rest so is a Hypothesis until step 1. The report
gives owners, group size and distances.

**Written down for each tick:** which bodies really ticked, targets, distance to the owner, blows, searches
(`WayRound#searches`) and cells looked at, time in our ticks, time of the whole server tick, garbage collection.

- **Time in our ticks:** `System.nanoTime` round `companion.tick()`, which the checks already call themselves
  (`FollowProofChecks.java:97`), so the product does not change. The cost of the clock is measured and reported; its
  resolution is not promised [1]. It misses what our push makes the game do later, in the body's own tick.
- **The whole server tick** holds that too, in sum, without saying whose it is: `ServerTickEndEvent#getTickDuration` on
  Paper. That the scheduler's tasks, and so our ticks, lie inside it is a Hypothesis. **The clock test** shows it before
  any block is measured: a task that waits must make the tick longer by its wait.
- **On NeoForge,** the server writes down its tick time *before* `ServerTickEvent.Post` (Verified:
  `MinecraftServer#tickServer`), and the mod's companions tick *in* that event. So there the clock runs from `Pre` to
  the last listener of `Post`. If walking moves them into the entity's own tick (`SpikeMod`), that is read again.
- **To explain a bad result, never for a verdict:** spark, Paper's own choice [2]. It samples every 4 ms and uploads its
  report unless told `--save-to-file` [3].

## 4. From ticks to a verdict

One job is one start of the server on one machine. Ticks of one server hang together, so jobs are the samples [4].

| Mark | The job's value for a scene |
|---|---|
| Typical tick | Median of each block; "with" less "without" in each half of the job; the mean of the two |
| Slow tick | 99th percentile of the ticks of both "with" blocks, less those in which all N search |
| Search tick | Only in "No way": median of the ticks of both "with" blocks in which all N search |
| Drift, no mark | Median of the first "without" block less that of the second, with its sign |
| Mean, no mark | Total time in our ticks divided by the ticks, of both "with" blocks |
| Slow whole tick, no mark | The same percentile and ticks, of the whole tick; less that of both "without" blocks |

Typical and slow tick are judged in all five scenes, the search tick only in "No way"; elsewhere it doesn't apply. The
99th percentile is the value at rank 0.99 times the counted ticks, rounded up, counted from the lowest; it says nothing
about the worst case. Large drifts in opposite directions cancel in a median, so each job's drift is also given without
its sign. A median hides work done once in 20 ticks; the mean shows it.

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
| 5 | Is its lower end above the mark? | **Over** | **Inconclusive:** a new run is the owner's call |

- **Within every mark that applies, in every scene:** our own code passes for this crowd on machines like these. All
  must hold together. **The slow tick can still miss something:** our own clock does not see work that the game does
  later because of our push. The slow whole tick stands beside it for that.
- **Over in any scene:** a flag to look closer, not 96% sure: one of many comparisons can be over by chance. spark shows
  where the time goes, and the decision waits for that. Walking, fighting or searching is mended, since the game's own
  need a `Mob` (record 11). Looking round and deciding is what step 4 compares.

### Which machines

- **The verdict comes from GitHub's machines,** and holds for that kind: 4 cores, 16 GB, a new one for each job [5].
- **They are uneven (Tested):** in [trial run
  24](https://github.com/Tal-Kiraifayi/Project-Hallonia/actions/runs/52013235481) writing one log line cost 13 to 80
  microseconds over 15 machines (medians). In 20 full Paper runs (of trial runs 17, 18, 20 and 24) the longest garbage
  collection took 51 to 1,090 ms.
- **The owner's PC is a second opinion, without a verdict:** three starts on three days, all shown. Only when the owner
  says that no game is played, not on 2026-12-31.

## 5. Step 1, built in #431: companions at rest, on Paper

It shows what companions at rest cost, how that grows with their number, and whether the method works. With sections 2
to 4 it is the whole order. **Not in it:** other scenes, NeoForge, the brain, a change in `core` or `src/main`.

| File | What it does |
|---|---|
| `ServerTimeRun.java` in `spikes/body-paper/src/headless` | The run; `SpikePlugin#startChecks` starts it if asked |
| `spikes/body-paper/build.gradle.kts` | `-PserverTime=<job, 1 to 12>` asks for it; see below |
| `spikes/server_time.py`, `spikes/test_server_time.py` | Validity, values, intervals, verdict; tests in CI |
| The workflow on `trial/github-server-checks` | Twelve jobs, then one that runs the script on their files |

`./gradlew headlessRun -PserverTime=3` is job 3: that task starts the server and has no judge; the script judges the
files. As with `-Preload`, it has a world of its own (`server-time`) and is not combined with `-Plong` or `-Preload`.
The limit is 30 minutes. The AI loop is not started. Only the PO starts the workflow. If a new world stalls in garbage
collection here, as one with all checks did, the workflow caches it.

**The run, in this order** (all numbers here are own numbers):

1. **World:** as `SpikeRun` sets it, and noon, with `ADVANCE_TIME` and `SPAWN_MOBS` off. Four of `Arena`, kept loaded to
   the end. It goes on when all four say `isTicking`, and stops if they do not within 1,200 ticks.
2. **Warm-up:** the 6,000 ticks, 750 for each of the four counts on each side.
3. **Clock test:** 200 ticks; in every other one our task waits 5 ms (it reads the clock until then), so 100 with and
   100 without. The wait really made (median time in our task with, less without, so the idle tick's own time of about
   a microsecond is taken off) must be 4.9 to 5.5 ms, and the medians of the whole tick must differ by that wait, give
   or take 0.5 ms. If not, it writes that and stops. The difference in each half of the 200 is written down, not
   judged. **Why (Tested, in two rehearsals whose data is thrown away):**
   before the warm-up, the 100 waits first, it gave 5.892 ms for a wait of 5 (run 30, Actions run 52038206920), the
   server not being warm yet (Hypothesis); in this form 4.98 (run 30b, 52039119693).
4. **Counts:** 1, 25, 50 and 100 companions, in one, one, two and four arenas. Each job starts one count further on: job
   1 with 1, 25, 50, 100, job 2 with 25, 50, 100, 1.
5. **Blocks:** four for each count, of 600 ticks here, each after 100 ticks to settle. Odd jobs: with, without, without,
   with. Even jobs the reverse, but jobs 5 to 8 the other way round (jobs 1 to 4 give 25 the positions 2, 1, 4, 3, and 5
   to 12 repeat them: with the plain parity a position and an order would always go together; now each position has both
   orders, and each order has six jobs). "With" is ticked while it settles, "without" never. The verdict is drawn from
   all twelve; beside it the report shows 25 by order and by position, and flags a split (medians more than 0.5 ms
   apart, an own number) for the owner. Nothing is left out afterwards.
6. **In a block:** one `StandInOwner` in the middle of each arena. Each companion is made by
   `ScriptedCompanionCheck#makeCompanion`, which gives it its body at once, and put in place by `steering().putAt`: on
   the 25 cells at most 2.83 blocks from the owner's, that one included; one alone takes that one. They start to follow
   only beyond 4 blocks. `remove()` for each comes before the next block settles, never in a block's measured tick.

**What it writes:** the commit, processor, Java, heap, the cost of two clock reads and the order of the blocks. Then a
line for each measured tick: job, count, block, side, tick; the time in our ticks (one pair of clock reads round the
loop over all, on both sides); the whole tick from `ServerTickEndEvent`, matched by the tick's number; how many bodies
grew one tick older (`getTicksLived`); how many have an opponent, walk or have searched; how many lines they said; and
garbage collection so far. A slow time never makes the run fail.

- **A block is valid** if every body was put in its own cell, no tick of ours threw (settling too), it stayed noon, all
  bodies grew older in each tick, and the row "At rest" in section 3 holds: no opponent, no walking, no search, and no
  line said (a meal or a job would say one). If not, the job has no value for that count. If one of the 600 ticks or its
  whole-tick time is missing, at any count, there is no verdict (section 4, row 1).
- **Judged on the typical tick only,** at 25, by the table in section 4. No verdict: mend the method, run step 1 anew.
  Over: find the reason first. Only after "within" or "inconclusive" does step 2 follow. Record 11 is not judged by it.
- **Done when** the script's tests pass in CI, twelve jobs ran, and the report gives the verdict; for each count the
  typical tick, the slow tick and the two values without a mark, with their intervals, and the cost for each companion;
  the drift with and without its sign; what the server used without us; every start. A job: 16 minutes (Tested, 30b).
- **Tests of the script:** each row of section 4's table, each kind of lost job, all ranks, a missing tick.

**Step 2** adds the other four scenes to the same run, at 25, in blocks of 1,200 ticks: section 5a below.

## 5a. Step 2, built in pull request #444

**Evidence:** what is built below is unit-tested by CI and ran once (section 5b, **Tested**); the rehearsal notes
below are from before that run. The four scenes of section 3 that
step 1 did not run (Crowd, Following, Fighting, No way), at 25 companions, on Paper, in blocks of 1,200 ticks. Marks,
budget, verdict rules and thresholds are those of sections 2 to 4, unchanged.

| What | Where |
|---|---|
| The run, extended: `-PserverTime=<job> -PserverTimeScenes` writes `server-time-scenes.tsv` | `ServerTimeRun.java`, `build.gradle.kts` |
| The scenes: set up and observe only | `ServerTimeScene.java` (Crowd, Following, Fighting, NoWay, Rest) |
| The owner's loop, pure arithmetic | `OwnerLoop.java`, test `OwnerLoopTest.java` |
| The judge: validity of each scene, values, intervals, verdict | `spikes/server_time_scenes.py`, tests `spikes/test_server_time_scenes.py` |

**Rehearsal:** `-PserverTimeRehearsal` (with the scenes) runs one "with" and one "without" block of each scene, 800 ticks
of warm-up, and the clock test. `server_time_scenes.py --rehearsal <file>` judges it: no verdict, exit status 1 if any
block was not what it claims.

**A job takes** 6,000 ticks of warm-up, 200 of clock test, 12 blocks of 1,300 and 4 of 1,500: 27,800 ticks, about 23
minutes at 20 a second, and about 26 with the server's start. The step 1 limit of 30 minutes is too close, so the
workflows pass `-PcheckRunLimitMinutes=40`. A job the limit ends is "perhaps too slow", with no verdict (section 4).

**How each scene proves it is what it claims** (the judge reads the file; a block that fails is invalid, not quiet):

| Scene | Layout (own numbers) | Judged, on both sides | Judged, side "with" only |
|---|---|---|---|
| Crowd | 20 idle cows without AI on a circle of 4.5 blocks round the owner: the cost of entities near, not of a farm | Every tick: all 25 have all 20 cows within 10 blocks, no target; at rest | |
| Following | Wall 9 by 3; a *scripted* owner loops 16 by 6 at a player's pace, 60 ticks at each corner | Owner walked 20 blocks or more, and its actual route (a hash of its moves) is the same in all blocks of the job | Each companion walked 20 or more and caught up (beyond 4, then within 3) at least once |
| Fighting | 25 zombies 6 blocks to the +X side, each sent at its own companion with full knock-back resistance; health put back each tick; walled in. A sustained contact stress, not an ordinary fight | Every tick: 25 zombies stand | Each lands 5 or more and takes 5 or more blows (damage events) |
| No way | Synchronized searching on a built floor, not how often it happens in play: 48 by 48 floor, box 13 by 11, places 3 apart at -1.5 and +1.5, group 5 by 5 at 8 to 12 | Owner moved 12 times 3 blocks | Before tick 1: 25 with no way, last search 40 ticks old or more; every tick 25 with no way or none nearer; 25 search in the 24 ticks, none in the other 1,176 |

Every scene also needs all 25 bodies to grow one tick older in every tick. The cells a search looks at are written
(read from the steering's own reason text) and shown against the calculated 1,800 to
2,000; outside it is flagged, not judged.

**Rehearsal T2a, at `ddb24c6d`: "Fighting" was invalid on both sides, the others were as claimed.** *Tested* (the file
and the server log): the count of bodies that grew older fell from 25 to 24 at tick 89 ("with") and tick 238
("without"), then stayed below 25 and kept falling (23, 22 ... 20), and the log names the deaths: "fell from a high
place" and "was doomed to fall by Zombie", at x of about 23 and about -9, y of -60, past the arena's two ends (its floor
is x -7 to 23). Zombies' blows knocked bodies off the open edge of the platform; on the side "without" nobody walks
them back. A dead body is made anew and its age starts again, so it counts as not aged. *Hypothesis:* that every
loss was a knock-back over an edge (the file names no body). *Mend, in the scene and not in the judge:* the fight is
walled in, a wall 5 high round the floor, up to the roof. The companions' behaviour is unchanged; only the arena of this
scene differs from the first rehearsal. The rule "all 25 bodies tick in every tick" stays. *Against it happening
unseen in the 1,200-tick blocks:* the judge still makes any block with a lost body invalid, and the scene now writes
the first lost body (which, when, health, place, last damage) as a fault line, so the next loss explains itself.

**Rehearsal T2b, at `c4f786c3`: no body lost; every scene as claimed but Fighting "with".** *Tested* (the file): the 25
companions landed 99 or 100 blows each; they took 0 blows (17 of them), 1 (5), 2, 4 and 4: companion 1 took 2, and five
are needed. On the side "without", where nobody strikes back, they took 49 to 60 each. The file does not say where
companion 1 stood. *Hypothesis:* a companion's strike every 12 ticks knocks its zombie out of reach of its own 20-tick
swing, and a shielded blow may be cancelled and so not seen. *Mend, in the scene:* the zombies have knock-back
resistance 1 (an attribute of the zombies, a fixture of the scene). A blow taken is a blow aimed at the companion that
was not cancelled (a blow the shield stops is not cancelled, and counts); one cancelled for any reason is an *attempt*,
written beside the blows taken and never judged. A blow landed is counted the same way. What the companions do is unchanged; their ticks stay engaged with a zombie in reach for more of
the block, which is what a real fight costs and not more. *Margin, Hypothesis until it runs:* at the rate of the side
"without" (about 55 in 1,200 ticks) every companion takes ten or more, twice the need; landed was 100 against 5.

**When a block is left out (written before any number).** A block that is invalid, or a job that did not finish, is
left out of a scene's values only if its cause is *shown* to have nothing to do with speed. The only such causes are
faults of the set-up found before the block's first tick: "putAt did not succeed" and "not in its intended cell". Any
other cause (bodies that lost ticks, a tick that threw, a rule of the scene not met, a time of day that moved, a job
that stopped) is not shown unrelated: that scene has **no verdict**, even if nine jobs are valid, as section 4 asks.
Times and distances must be finite and not below zero, and each of the 25 companions has exactly one line.

**A fault never stands alone:** every rule runs on every block and every fault line is kept; a block is unrelated to
speed only if a listed set-up fault is its *only* cause. A line of the notes (owner, route, pre) written twice makes its
block invalid. A blow struck inside a companion's own tick is timed in `damage_ns` and taken out of `own_ns`.

**Blows are counted by the server's own tick number**, from the tick of measured tick 1 to that of the last, both
included, and the count is closed when the block is written, after the last tick's blows have come (they come in the
entity phase, after our task). Counted by the moment of our task the range would shift by one tick at both ends. Looked
at the same way, the searches, cells, bodies' age, the owner's route and the walks are all read inside our own task and
have no such edge.

**Blows counted** are timed too, and booked to the server tick in which the event came (the column `damage_ns`), not to
the next one; the judge shows them beside, not inside, the observing.

**Observing:** the scene's own script and counting (the owner's moves, healing, counting blows, reading the searches, and the tick's own sampling)
runs inside the whole tick and is charged to the typical tick, more on the side "with" than on "without". Nothing is
taken off (it errs on the strict side). It is timed on its own (`observing_ns`), the judge prints its median and 99th
percentile for each scene and side, and says in a line of its own when a mark is over by less than the difference
between the sides; the verdict stays.

**Decided by the PO (Winterqueen), 2026-12-27, before any number exists:**
1. *At rest at 25* is not added to step 2; step 1 judged it.
2. *Overall verdict:* over if any mark of any scene is over, even if another has no verdict; else no verdict if any mark
   has none; else inconclusive if any is; else within. Every scene's own line is always printed.
3. *A blocked blow* counts as a blow taken: a damage event not cancelled, the shield included. A cancelled one is an
   attempt, shown and not judged.
4. *A "without" block* is validated by: bodies aged, the scene's mobs standing, the owner's script run. Blows, walks
   and searches follow from our ticks and are asked of "with" only.
5. *Cells looked at:* no getter in core now. They are flagged, not judged, and come from the steering's reason text, so
   they break if that wording changes; a test notices (`CellsSourceTests`).
6. *Scene order:* each job starts one scene further on, as the counts did in step 1.


## 5b. Step 2, the counted run (2026-12-27)

**Evidence: Tested.** GitHub Actions run 52083472129 on the trial branch (trial commit `1133b7ad`: against its own parent it
changes only workflow files, and the workflow pins the measured commit; its own tree is not the measured tree), measuring head `8a91e0d6` of pull request #444: 12 jobs, every scene valid in 12 of 12, no fault. The
rehearsal before it was run 52081992488. Machine: GitHub's `ubuntu-latest`.
The judge's figures are copied below. Each is an interval over the twelve jobs (an estimate of the median job in a
staged scene, not a maximum and not ordinary play), in ms; marks: typical 2.5, slow 5, search 25.

| Scene | Typical tick | Slow tick | Search tick | Valid jobs | Mark | Within or over |
|---|---|---|---|---|---|---|
| Crowd | 0.1503 to 0.2007 | 0.2584 to 0.3088 | none | 12 of 12 | typical 2.5, slow 5 | Within, both |
| Following | 0.1097 to 0.2482 | 0.4023 to 0.5122 | none | 12 of 12 | typical 2.5, slow 5 | Within, both |
| Fighting | 0.1671 to 0.2717 | 0.5414 to 0.7035 | none | 12 of 12 | typical 2.5, slow 5 | Within, both |
| No way | 0.1013 to 0.1664 | 0.2225 to 0.2742 (leaves out the ticks in which all search) | 423.3233 to 703.6896 | 12 of 12 | typical 2.5, slow 5, search 25 | Within, within, **over** (search tick) |

**Verdict: over** (question 5 of section 4), in one mark: "No way", search tick. Its interval, 423.323 to 703.690 ms,
lies wholly above the mark of 25.0 ms; the lower end exceeds the mark by 398.323 ms. The other eight marks are within;
the highest upper end among them is 0.7035 ms (Fighting, slow tick) against 5 ms.

- **The four staged scenes:** at 25 companions the median job's typical tick is 0.1013 to 0.2717 ms over the four
  scenes (0.10 to 0.27 ms), below 2.5 ms; the slow tick's interval ends at 0.7035 ms against 5 ms. Ordinary play was
  not measured.
- **The search tick:** with 25 simultaneous searches, the median search tick has the interval 423.3 to 703.7 ms, about
  17 to 28 times the mark of 25 ms (423.3 / 25 = 16.9; 703.7 / 25 = 28.1). The judge shows the mean own time of the
  scene's ticks, 8.5951 to 14.3483 ms, and 1,989 cells looked at for each search over 14,400 searches. The p99 of the
  whole tick, with less without (not an absolute time), is 422.9 to 703.5 ms.
- **Why it is one tick:** by design the scene makes all 25 companions search in the same tick (section 3: the owner
  changes place every 100 ticks, so all search at once). The figure is the cost of 25 searches in one tick, not of one
  companion's search, and not how often it happens in play. Why the tick costs so much is a **Hypothesis**: no spark
  profile was taken.
- **What "over" means** (section 4, "Over in any scene"): a flag to look closer, not 96% sure on its own, since one of
  many comparisons can be over by chance. Profiling with spark comes next, to show where the time goes, and then the
  mend; nothing is mended yet (issue [#458](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/458), row HAL-DEF-24 in
  [known-issues.md](known-issues.md)). Record 11 is not judged by this run.
- **Not shown by this run:** that the other scenes would stay within with a search in the same tick; how often 25
  companions search together in play; NeoForge (step 3); slower machines.
- **Order effects, shown beside the verdict:** the split by order of blocks and by position is of the typical tick only; the
  medians differ by at most 0.1178 ms (Fighting, by position), far below the mark of 2.5 ms.

## 5c. Step 3 of issue #177 (S0.5.4): 200 mobs with the hunting rule and without it

**Evidence: Tested.** Measured once on each platform: GitHub run 53116736503, six jobs each, judged valid. The figures
and what they do not show are on the results page. What is measured, the place and the method are on the
[results page](epic-0-server-cost-and-mobs-results.md#the-servers-cost-with-200-mobs-s054); this is where it sits in the
run. It answers no question of section 4 and has no mark: the story sets no pass line.

| What | Where |
|---|---|
| The scene: 200 zombies round one companion, the rule given or not | `ServerTimeScene.java`, `Mobs` |
| The plan and the file: `-PserverTime=<1 to 6> -PserverTimeMobs` writes `server-time-mobs.tsv` | `ServerTimeRun.java`, `build.gradle.kts` |
| The same on NeoForge: `runServerTimeMobs -PserverTime=<1 to 6>` | `ServerTimeMobsRun.java`, `ServerTimeMobsScene.java`, `ServerTimeRules.java` (core) |
| The judge and its tests | `spikes/server_time_mobs.py`, `spikes/test_server_time_mobs.py` |

- **Shared with step 2:** the run's clock (the whole tick), the tick numbering, the warm-up and settling, the clock
  test, the block order of step 1 (`with` is "rule"), the rows and their columns; the judge imports
  `server_time.py` for the mean, the clock test and the order. **Own to step 3:** one companion and blocks of 6,000
  ticks (the scene says how many of each), and a file of its own, because its last four columns mean other things.
- **Why a judge of its own and not a flag of `server_time_scenes.py`:** that judge's columns, scenes and marks are
  bound to 25 companions and 1,200 ticks; reading the mob counts into columns called cows and zombies would lie.
- **Blocks not left out.** A block that fails a guard makes the run invalid; there is no "unrelated to speed" list.
- **The NeoForge half (Tested in the same run).** `runServerTimeMobs -PserverTime=<1 to 6>` in
  `spikes/body-neoforge` runs the same scene and plan and writes the same file, which the same judge reads; the
  order of the blocks and the clock test's rule are in the core (`ServerTimeRules`), used by both runs. Its whole tick is
  the run's own clock from the start of `ServerTickEvent.Pre` to the end of the last listener of `ServerTickEvent.Post`
  (the server's own figure is written before `Post` and would leave the companion out, as section 3 says). That is
  **not** what Paper's `ServerTickEndEvent` figure holds, so the two platforms' figures are never compared as equals; the
  [results page](epic-0-server-cost-and-mobs-results.md#the-neoforge-half) says what each holds, and the judge names the
  platform and refuses files of two platforms in one judging.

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
update can change." This page had recommended our own cost only. The questions in full: this page at `5d78b99a`.

## Standards alignment

| Element | Standard | Disposition | Reason |
|---|---|---|---|
| One start is one sample | Georges and others, 2007 [4] | Adopt | Section 4 |
| Both sides on one machine | Laaber and others, 2019 [6] | Adapt | Mirrored order in place of a random one |
| Interval | Order statistics, for a median | Adopt | Holds whatever the spread looks like |
| Tick measure | spark's profile [3] | Adapt | It gives no percentile; own clock, file and script |

## Sources, read on 2026-12-26

1. `System.nanoTime`: https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/lang/System.html
2. Paper, profiling: https://docs.papermc.io/paper/profiling
3. spark, commands: https://spark.lucko.me/docs/Command-Usage
4. Georges and others, 2007, section 4.2: https://dri.es/files/oopsla07-georges.pdf
5. GitHub's runners: https://docs.github.com/en/actions/reference/runners/github-hosted-runners
6. Laaber and others, 2019: https://research.chalmers.se/publication/511491/file/511491_Fulltext.pdf
