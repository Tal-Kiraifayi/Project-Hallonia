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
| Who notices | Our fight asks the world (`Fight#nearestAttacker`) | The game's sensor, or a behaviour of ours |
| Where it is kept | A field | The brain's memory `ATTACK_TARGET` |
| What comes first | Our own order (`DemoCompanion#tickParts`) | The game's activities: fight, else follow or rest |
| Who does it | Our fight and our following | The same, called by two behaviours written here |
| Hunger, health, sleep, errands, meals, pose | Our code | The same code, called the same way |

- **The two names in the table are Paper's only.** NeoForge has neither yet; there it is what S0.4.2 builds.
- **How the brain gets in:** when a body is made, the comparison puts a brain into the body's protected field `brain`,
  by reflection, as the check `vanilla_brain_on_mannequin` does (Tested on NeoForge). Our loop ticks it.
- **That behaviours run on a mannequin** is a Hypothesis: that check has none. It is shown first, before anything is
  measured (section 5).

## 3. The same job on both sides

A block in which this does not hold is invalid, as on the first page.

| Must be the same | How it is made so | How it is checked |
|---|---|---|
| What is sensed | 10 blocks to each side (see `FOLLOW_RANGE` below) | The replay |
| What is decided | One rule: the nearest that is after the companion, its owner or their pet | The replay |
| What is reached | The same code walks, turns and strikes | The live check: lag and blows |
| How often | Two paces, the same on both sides: every tick, every 20 | The count of looks, for each companion |

- **`FOLLOW_RANGE`** is how far the game's sensor looks. A mannequin has no such attribute (Verified:
  `DefaultAttributes`), so part c adds it, with 10: on NeoForge as the checks do today, on Paper with
  `registerAttribute`.
- **Why two paces:** today ours looks at every tick, and the game's sensors look every 20 (Verified: `Sensor`,
  `DEFAULT_SCAN_RATE`). To set one against the other would measure the pace, not the way. Ours could look less often
  too.
- **Why the game's sensor is not used at every tick:** its pace is fixed, and a sensor of our own would need one more
  closed part of the game, the constructor of `SensorType` (Verified). We choose a behaviour of ours that looks at every
  tick. So at that pace no sensor of the game is measured.
- **When each looks, at the slow pace:** the game's sensor starts at a random tick of its 20 (Verified:
  `Sensor#randomlyDelayStart`). Companion by companion, both sides draw that tick from the same seed, so number 7 looks
  at the same ticks on both. The report shows how the looks fall over the 20 ticks.
- **Between two looks** both sides keep the last target. A target that is dead, gone or in another world is dropped at
  the next tick. One that is only no longer after them is dropped at the next look.

**First check, the replay of choices.** Not timed, and nothing live is touched: neither side walks, strikes or changes a
body the other uses.

- Looks are recorded with their tick: who is in the box, where, and whom each is after. Both sides choose from the same
  record, look by look. They must name the same target every time. If two are equally near, either is right.
- The record holds a target that changes, one that is lost (dead, gone, no longer after them), and none at all.
- What the game's sensor lists and what our question lists differ: the sensor lists every living thing, other companions
  too. Asked in the same tick, both must hold the same attackers, the ones the rule chooses from.
- If one choice differs, nothing is measured.

**Second check, the live run.** The two sides run in blocks of their own, so they are not asked to agree tick by tick.
Each is held to the rule:

- **At each look,** the target it names must be the one the rule gives for who was there. The run writes that down
  itself, on both sides, outside the clock.
- **Changes are scripted,** in every block of the fight. Here each companion has two zombies, not one as on the first
  page. Six times the script puts the farther one nearest, and six times it takes both off the companion for 40 ticks
  (own numbers). A count of blows alone would not show an old
  choice.
- **Lag allowed from the look to the act:** none for ours, one tick for the brain, because it changes its activity after
  its own tick, as the piglin's does (Verified: `Piglin#customServerAiStep`). From the change to the look it is 20 ticks
  at most at the slow pace.
- **Blows landed in the fight,** in the two blocks of a pair: for all 25 together they differ by at most 5% of the
  larger number, and for no companion by more than 10% or 2 blows, whichever is more (own numbers). A companion with
  fewer than 5 makes the block invalid, so none has zero. In the other scenes both sides must have zero.

## 4. What is measured, and the verdict

- **Scenes:** at rest, crowd, following and fighting, with 25 companions. "No way" is left out: the search is the same
  code on both sides.
- **Blocks:** ours, brain, brain, ours, or the reverse, for each scene and pace. Twelve jobs for each platform.
- **The value of a block** is all the time in our calls, added up and divided by its 1,200 ticks, at both paces. That is
  60 full rounds of the slow pace. **The value for a job** is ours less the brain's in each half, and the mean of the
  two. The brain's side is clocked round the same loop, with its tick inside.
- **Why not a median of ticks:** 25 looks in one tick, or spread over 20, are the same work. The median would be near 0
  for the first and not for the second.
- **Only to explain:** the median and the slow ticks of both sides. This is apart from the budget, where the typical
  tick stays the owner's mark.
- **Beside it, the whole server tick,** added up and divided the same way. If its interval lies wholly beyond 0.5 ms the
  other way, there is no verdict.
- **Drift** is the first block less the last, which are the same side, by the same sum. Its limit is the first page's.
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

- **Step 1** is no upper limit for what could be saved: it judges how the median of the whole tick changes. Only our
  idle calls, timed directly on fixed inputs, could give a limit, and only for what is inside those calls.
- **The game's two sensors with empty tasks** decide nothing and reach nothing. That is a stand-in, and no lower limit.
- **The brain's side here is small too:** only the fight, following and rest are in it. If it wins, that justifies a
  prototype and no more. If it loses, this way of building it is dearer, not every one.

## 5. What has to be built, and when

| | Part | Where | When |
|---|---|---|---|
| a | One place in a tick where "whom to fight, and what now" is handed in | The core | With S0.4.2 |
| b | A check that behaviours of ours run on a mannequin | The NeoForge spike's checks | Any time before c |
| c | The brain's side, the slow pace for ours, the two checks | Test code for NeoForge | After a and b |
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
>   jar that is given to players. The count of Paper internals used, which is about the product we ship, stays 0. What
>   this test uses is listed by name in its own folder, apart from that count.
> - **It ends** when the owner has decided this record: the folder is then removed, and git keeps it.
> - **What this changes above:** server time can now be measured on Paper too. The decision stays Proposed until it is.

## 7. What it costs

Pull requests are counted from the parts named. Minutes are sums of the blocks, with 5 for warm-up and 3 for the build
(Hypothesis). The comparison has 2 more for the replay, one pass in each job; each further pass adds 2. All steps have
twelve jobs for each platform.

| Step | Work | One job | All jobs |
|---|---|---|---|
| 1. At rest, Paper | 1 pull request, and one on the trial branch | 18 min | 3.6 hours |
| 2. Five scenes, Paper | 1 pull request | 30 min | 6 hours |
| 3. Five scenes, NeoForge | 1 or 2: the run there is new | 30 min | 6 hours |
| 4. Comparison, NeoForge | 3: parts a, b, and c with d and f | 45 min | 9 hours |
| 4. Comparison, Paper | 2: the amendment, and part e | 45 min and more | 9 hours and more |
| Together | 8 or 9, and the trial branch | | About 34 hours |

- **The comparison alone** is about 18 of the 34 hours, and 5 of the pull requests.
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
