# Our own reflexes or the game's brain: which is cheaper for the server

- **Status:** Proposed. That there is a comparison on both platforms is Confirmed (section 1). Nothing is built.
- **Part of:** issue [#24](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/24). It is step 4 of [how server
  time is measured](server-time-measurement-design.md), called "the first page" here. Its runs, blocks, jobs, clock
  test, lost jobs and intervals hold here too, unless this page says otherwise.
- **Read at:** `main`, `eb292d4e`, and the source of Minecraft 26.3 as NeoForge patches it. Of Paper only the public API
  and its documentation were read. Labels as on the first page. "Own number" is a value this page chose.

## 1. What the owner chose

On 2026-12-26 the owner was asked what should be known before they decide whether companions keep reflexes we wrote.
They chose "Compare on both". The card said under it: "Takes the longest. For this test only, it may use hidden parts of
Paper that any update can change." (Confirmed)

The decision on [record 11](decisions/0011-tier-0-stays-own-code.md) comes after this comparison, so after companions on
NeoForge can walk and fight.

## 2. The two sides

A brain cannot walk, turn or strike for a mannequin: the game's own parts for that need a `Mob` (record 11). So both
sides use the same code of ours for it. What is compared is the rest: **noticing, choosing, and what comes first.**

| | Ours | The brain |
|---|---|---|
| Who notices | `Fight#nearestAttacker` asks the world | The game's sensor, or a behaviour of ours (section 3) |
| Where it is kept | A field | The brain's memory `ATTACK_TARGET` |
| What comes first | The order in `DemoCompanion#tickParts` | The game's activities: fight, else follow or rest |
| Who does it | Our fight and our following | The same, called by two behaviours written here |
| Hunger, health, sleep, errands, meals, pose | Our code | The same code, called the same way |

- **How the brain gets in:** when a body is made, the comparison puts a brain into the body's protected field `brain`,
  by reflection, as the check `vanilla_brain_on_mannequin` does (Tested on NeoForge). Our loop ticks it.
- **That behaviours run on a mannequin** is a Hypothesis: that check has none. It is shown first, before anything is
  measured (section 5).

## 3. The same job on both sides

A block in which this does not hold is invalid, as on the first page.

| Must be the same | How it is made so | How it is checked |
|---|---|---|
| What is sensed | 10 blocks to each side (see `FOLLOW_RANGE` below) | The same creatures in it |
| What is decided | The nearest that is after the companion, its owner or their pet | The dry check below |
| What is reached | The same code walks, turns and strikes | Blows landed differ by 5% at most (own number) |
| How often | Two paces, each the same on both sides: every tick, and every 20 ticks | The count of looks |

- **`FOLLOW_RANGE`** is how far the game's sensor looks. A mannequin has no such attribute (Verified:
  `DefaultAttributes`), so part c adds it, with 10: on NeoForge as the checks do today, on Paper with
  `registerAttribute`.
- **Why two paces:** today ours looks at every tick, and the game's sensors look every 20 (Verified: `Sensor`,
  `DEFAULT_SCAN_RATE`). To set one against the other would measure the pace, not the way. Ours could look less often
  too.
- **Why the game's sensor is not used at every tick:** its pace is fixed, and a sensor of our own would need one more
  closed part of the game, the constructor of `SensorType` (Verified). We choose a behaviour of ours that looks at every
  tick. So at that pace no sensor of the game is measured.
- **A brain starts and ends a fight up to one tick later,** because it changes its activity after its own tick, as the
  piglin's does (Verified: `Piglin#customServerAiStep`). At the slow pace the sensor starts at a random tick of its 20
  (Verified: `Sensor#randomlyDelayStart`), so there the start may differ by up to 20 ticks. Both are allowed, and
  written down.
- **Dry check, not measured:** for 1,200 ticks of the crowd and of the fight, both sides are asked in the same tick
  about the same scene, at every tick. They must name the same attacker each time. If not, nothing is measured.

## 4. What is measured, and the verdict

- **Scenes:** at rest, crowd, following and fighting, with 25 companions. "No way" is left out: the search is the same
  code on both sides.
- **Blocks:** ours, brain, brain, ours, or the reverse, for each scene and pace. Twelve jobs for each platform.
- **The value for a job** is the time in our calls: the median of each block, ours less the brain's in each half of the
  job, and the mean of the two. The brain's side is clocked round the same loop, with its tick inside. The whole server
  tick is shown beside it. If its interval lies wholly beyond 0.5 ms the other way, there is no verdict. Drift is the
  first block less the last, which are the same side; its limit is the first page's.
- **What matters:** 0.5 ms for all 25, 1% of a tick (own number, fixed before the run).

| The interval of ours less the brain's | Verdict for that scene, pace and platform |
|---|---|
| Wholly at 0.5 ms or more | The brain is cheaper by enough to matter |
| Wholly at -0.5 ms or less | Ours is cheaper by enough to matter |
| Wholly between the two | No difference that matters; which is cheaper is said if 0 lies outside |
| Anything else | Inconclusive, with the interval |

**The headline is named before the run:** the fight and the crowd, at both paces. That is eight intervals on two
platforms, and one can miss by chance. So one that stands alone is a flag to look closer. Paper and NeoForge are never
put together: if they disagree, the report says so.

**What does not count as an answer:**

- **Our tick at rest** (step 1) is the most another way could save *at rest*. It says nothing about the other scenes.
- **The game's two sensors with empty tasks** decide nothing and reach nothing. That is a stand-in, and no lower limit.
- **The brain's side here is small too:** only the fight, following and rest are in it. If it wins, that justifies a
  prototype and no more. If it loses, this way of building it is dearer, not every one.

## 5. What has to be built, and when

| | Part | Where | When |
|---|---|---|---|
| a | One place in a tick where "whom to fight, and what now" is handed in | The core | With S0.4.2 |
| b | A check that behaviours of ours run on a mannequin | The NeoForge spike's checks | Any time before c |
| c | The brain's side, the slow pace for ours, the dry check | Test code for NeoForge | After a and b |
| d | The run on NeoForge | Beside step 3's run | After step 3 |
| e | The run on Paper, with c's classes | A build of its own, below | After d, and the amendment |
| f | The new value and verdict in `server_time.py`, with tests | `spikes` | With d |

- **Part a is the one touch on the product,** which has our way only. Record 11 proposes that the order of a tick moves
  to the core with the behaviours. If S0.4.2 does not do that, a needs a change of its own, on both platforms.
- **Paper could go first,** since companions walk and fight there today. It would gain nothing: the decision waits for
  NeoForge, and part a would be made twice.
- **The Paper build is apart,** in `spikes/brain-comparison-paper`. The plugin's own build knows the public API only, so
  that server internals fail it, and it stays so. The new one uses `paperweight-userdev`, which Paper calls the only
  supported way to its internals [1]; its bundle for our server, 26.3 build 273, exists (Verified) [2]. Its jar holds
  the spike's classes too, since parts it needs are closed to another jar.
- **Can c's classes serve both platforms?** Paper runs with the game's own names [3], so probably (Hypothesis). Paper's
  changes to these classes were not read.
- **It never runs in a normal pull request's CI:** only in the workflow for server runs, which the PO starts.

## 6. The exception for Paper's internals (text for record 11, Proposed)

Record 11 is changed in a pull request of its own, before part e is built. The first point is the owner's; the others
are this design's. The text:

> **Amended 2026-12-26: one test may use Paper's internals**
>
> - **Decided by the owner, 2026-12-26:** asked what should be known before they decide whether companions keep reflexes
>   we wrote, they chose "Compare on both", put as: "Takes the longest. For this test only, it may use hidden parts of
>   Paper that any update can change."
> - **The exception:** the code of that comparison, in `spikes/brain-comparison-paper`, may use the Paper server's own
>   classes and reflection. No other code may.
> - **Never in the product:** not in `core`, not in `spikes/body-paper`, whose build keeps to the public API, and in no
>   jar that is given to players. The count of Paper internals used stays 0.
> - **It ends** when the owner has decided this record: the folder is then removed, and git keeps it.
> - **What this changes above:** server time can now be measured on Paper too. The decision stays Proposed until it is.

## 7. What it costs

Pull requests are counted from the parts named. Minutes are sums of the blocks, with 5 for warm-up and 3 for the build
(Hypothesis). All steps have twelve jobs for each platform.

| Step | Work | One job | All jobs |
|---|---|---|---|
| 1. At rest, Paper | 1 pull request, and one on the trial branch | 18 min | 3.6 hours |
| 2. Five scenes, Paper | 1 pull request | 30 min | 6 hours |
| 3. Five scenes, NeoForge | 1 or 2: the run there is new | 30 min | 6 hours |
| 4. Comparison, NeoForge | 3: parts a, b, and c with d and f | 43 min | 8.6 hours |
| 4. Comparison, Paper | 2: the amendment, and part e | 43 min and more | 8.6 hours and more |
| Together | 9 or 10, and the trial branch | | About 33 hours |

- **The comparison alone** is about 17 of the 33 hours, and about half of the pull requests.
- **Money: none.** GitHub's standard machines are free for public repositories [4]. Up to 20 jobs run at once on the
  free plan [5], so a step's twelve run side by side, if nothing else runs, and take about as long as one.
- **Not known:** how long `paperweight-userdev` takes to prepare on a new machine. A run that gives no verdict costs its
  time again.

## 8. What issue #24 can answer then

| The issue's point | After step 4 |
|---|---|
| "The cost of each route is measured on both platforms, not estimated" | Met for server time, where they differ |
| "A decision record states Adopt or Deviate, with the reason" | Record 11 gets the numbers and is read again |
| "The owner has accepted the decision record" | The owner decides, with the numbers |

An inconclusive interval is a measurement too, but it may not say which way is cheaper.

**Still not measured:** the work to write and keep each way (record 11 counts parts, not hours), a brain with everything
a companion does, and all that the first page lists in its section 6.

## Standards alignment

| Element | Standard | Disposition | Reason |
|---|---|---|---|
| The brain's side | The game's brain | Adapt | Behaviours of ours where the game's need a `Mob` |
| The part handed in (a) | Strategy, from *Design Patterns* | Adopt | One order, two ways to choose |
| Access to Paper's internals | `paperweight-userdev` [1] | Adopt | In a build apart; one field needs reflection |
| No use of internals | Record 11, requirement B-07 (Proposed) | Deviate | The owner's answer, for this test only |
| Verdict "no difference that matters" | Equivalence testing | Adopt | "Not shown" is not "the same" |

## Sources, read on 2026-12-26

1. Paper, `paperweight-userdev`: https://docs.papermc.io/paper/dev/userdev/
2. Paper's development bundles:
   https://repo.papermc.io/repository/maven-public/io/papermc/paper/dev-bundle/maven-metadata.xml
3. Paper, internals: https://docs.papermc.io/paper/dev/internals/
4. GitHub Actions, billing: https://docs.github.com/en/billing/concepts/product-billing/github-actions
5. GitHub Actions, limits: https://docs.github.com/en/actions/reference/limits
