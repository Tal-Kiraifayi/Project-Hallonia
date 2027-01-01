# Epic 0: the server's cost and the special mobs, results

Results for two stories of the [Epic 0 design](epic-0-proof-of-direction.md), feature F0.5: S0.5.4 (the server's cost) and S0.5.5 (the special mobs). Each result says how it was got, so someone else can repeat it. Evidence labels are those of the [rules](../CLAUDE.md): Hypothesis, Tested, Verified.

## The special mobs (S0.5.5)

The criterion, from the design: "Spike 5's list is piglin, piglin brute, hoglin, breeze, creaking, warden, enderman and phantom: "a working route on each platform, or a recorded gap". The phantom is checked attacking under open sky, or recorded as a gap. The result names each of the eight as working or a gap, per platform."

### The eight, per platform

Every check named here judges a blow landing on the companion's body (a vanilla mannequin), not only a target taken. "Working" means a route exists and a check proves it; it does not mean the [visual demo](../spikes/body-paper/README.md#visual-demo) uses it. The demo gives its hunt goal to hostile mobs that pick targets with goals, the enderman and the phantom among them; the routes for the piglin, the piglin brute and the warden are in checks only.

| Mob | Paper | NeoForge |
|---|---|---|
| Piglin | Working: `piglin_angry_at_memory`. The public anger memory (`MemoryKey.ANGRY_AT`) naming the body | Working: `piglin_angry_at_memory`. The anger memory set directly |
| Piglin brute | Working: `piglin_brute_angry_at_memory`. The same route as the piglin | Working: `piglin_brute_angry_at_memory`. The same route as the piglin |
| Hoglin | Gap: `hoglin_set_target_only`. A hoglin picks its target through its brain, and Paper's public API reaches no memory that sets it; `setTarget` is cleared | Working: `hoglin_attack_target_memory`. The attack-target memory set directly, which Paper's public API cannot do |
| Breeze | Gap: `breeze_set_target_only`. A breeze attacks only a player or an iron golem in the game's own code (`Breeze#canAttack`) | Gap: `breeze_attack_target_memory`. The same rule: the memory is erased at once |
| Creaking | Gap: `creaking_set_target_only`. A creaking keeps only a player as its target in the game's own code (`CreakingAi#isAttackTargetStillReachable`) | Gap: `creaking_attack_target_memory`. The same rule: the memory is erased at once |
| Warden | Working: `warden_anger`. `Warden#setAnger` at the body | Working: `warden_attack_target`. Anger raised, then the target set, with the warden's own public methods |
| Enderman | Working: `enderman_set_target_only`. `setTarget` once | Working: `enderman_set_target_only`. The same |
| Phantom | Working: `phantom_hunt_goal`, under open sky (below) | Working: `phantom_hunt_goal`, under open sky (below); Tested in [run 53109939145](https://github.com/Tal-Kiraifayi/Project-Hallonia/actions/runs/53109939145) |

Where the verdicts come from:
- **Paper:** the spike's [expected results](../spikes/body-paper/expected-results.tsv) list the three special-mob gaps and one other, and every other check must pass. The verdicts rest on five full runs at `5a403ef` on 2026-12-12, the head that gave the phantom its own limit, each AS EXPECTED (and before them one at `f8ac186`, five at `9ea93ee` and five at `73456dd`, the same): "285 checks: 281 passed, 4 failed; 4 known gaps, 0 accepted either way". Tested.
- **NeoForge:** five full runs at `73456dd` on 2026-12-12 (no NeoForge file changed after it), each AS EXPECTED (and five at `f8ac186` before them, the same): "36 checks: 34 passed, 2 failed; 2 known gaps, 0 accepted either way". Every one of the seven checks above gave the same result in all ten. Tested.
- **The two new checks** were each first run against a broken copy of the code, where they failed: the piglin brute with no anger memory set (on both platforms: "timed out"), the phantom with no hunt goal ("never targeted"). With the code as it is, both pass.
- **The reasons for the gaps** were read in the game's 26.3 code (class and member names above). Verified.

### The phantom

**The scene.** `phantom_hunt_goal` is one of the hunt checks: the phantom gets the hunt goal the demo gives it ([HuntCompanionGoal](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/body/HuntCompanionGoal.java)), and the check passes on the first blow that lands on the body, within 600 ticks, a limit of its own.
- Open sky: the arena has no roof, and the air above its floor is cleared 48 blocks up. A phantom with a target circles round a point 20 to 39 blocks above it (the game's `Phantom.PhantomAttackStrategyGoal` and `PhantomCircleAroundAnchorGoal`), so a roof would stand in its way.
- It starts 13 blocks up and 5 across from the body: above the height a roof would have, so the scene stands only under open sky, and inside the reach of the hunt goal, which is the phantom's follow range of 16 blocks.
- Nothing world-wide is changed for it: the world's time of day is left alone. By day a phantom burns, and being hurt ends its swoop. The game's own rule is that anything worn in the head slot shields a mob that burns in daylight (`Mob#burnUndead`, head slot), so the phantom wears a carved pumpkin, and the scene is the same by day and by night.

**What was measured.** Before the check was written, 1,000 scenes were run in throwaway runs, each with one phantom and one body in an arena of its own, open to the sky, the phantom wearing the pumpkin. The runs were not kept in the code.

| Start | Time of day | Scenes | First hit, earliest to latest | Median | Left the scene | Lost its target before hitting |
|---|---|---|---|---|---|---|
| On the floor, 5 across | Night | 400 | tick 26 to 33 | 31 | 0 | 0 |
| On the floor, 5 across | Day | 200 | tick 27 to 33 | 31 | 0 | 0 |
| 13 up, 5 across (the check's scene) | Night | 200 | tick 87 to 117 | 111 | 0 | 0 |
| 13 up, 5 across (the check's scene) | Day | 200 | tick 81 to 117 | 111 | 0 | 0 |

- Every phantom had its target at tick 1, every one hit, and none burned.
- "Left the scene" means it went out of the arena's loaded area (the 3 by 3 chunks held loaded round it, at least 23.5 blocks from the body each way) or died. Before its first hit no phantom went more than 5.3 blocks across from the body.
- In 800 of the scenes the runs went on to the third hit. All 800 landed a second and a third. The second came 224 to 388 ticks after the first, so no swoop in them missed: a missed swoop would have added a further round of at least about 220 ticks between two hits. The phantom rose up to 39.7 blocks above the body between hits, and still stayed inside the loaded area.

**The chance that the check's limit misses a first hit.** Worked out as for the vex check: from the game's rules and the spread of the runs (the [NeoForge spike's README](../spikes/body-neoforge/README.md#mob-targeting)).
- The rules (the game's 26.3 code; Verified by reading): the hunt goal sets the target with no roll, on the first tick the body is in sight. The phantom's first swoop starts 5 ticks after it has a target (`PhantomAttackStrategyGoal`: `adjustedTickDelay(10)`). A swoop ends only when it hits, strikes a block side-on, is hurt, or meets a cat within 16 blocks. The scene has none of the last three. So before the first hit the phantom is in its first swoop, flying at the body every tick.
- The spread in the check's own scene: 400 first hits between tick 81 and 117. Hits land on every other tick. 169 came at tick 113, none at 115, 3 at 117, and none later. The limit is 600 ticks: 483 ticks after the latest.
- Taking a tail that halves only every 10 ticks from the 3 in 400 at tick 117 (3 in 400, halved 48.3 times) gives no hit by tick 600 at about 2 in 10^17 runs. That is an estimate, not a proof.
- What the estimate leaves out: a swoop that circles its target and never closes in. The game's code does not rule that out. In the runs it never happened: none of 2,600 swoops failed (1,000 first swoops and 1,600 later ones). From the count alone that puts it under about 1 in 870 swoops at 95% confidence. That is a bound from the sample size, not an estimate of the chance.
- The limit leaves room for a second swoop. The latest first hit came at tick 117, and the second hit came 224 to 388 ticks after the first, so a second swoop lands by about tick 117 + 388 = 505, inside the 600. One missed swoop still passes. (With the shared limit of 400 it would not have, in part of the cases: that is why the phantom has a limit of its own.) A false failure needs two missed swoops in a row, or one swoop that never closes in.
- Two misses in a row, at the bound of 1 in 870 for each: about 1.3 in a million runs, if one miss does not make the next more likely. That is assumed, not shown.
- Taken as negligible here: about one false failure in a million runs or fewer, far more runs than the spike will ever make. The vex check's estimate is one run in 10^8 to 10^12. By the argument above, two misses in a row are negligible, so the check went in. A swoop that never closes in is not shown to be below one in a million: none was seen in 2,600 swoops, and that is all that can be said of it. If the phantom ever fails to hit, the check fails; it cannot pass a build that is broken.

**What the check does not show.**
- A phantom spawned by the game: the game spawns phantoms 20 to 34 blocks above a player (`PhantomSpawner`), and that is beyond the hunt goal's reach of 16 blocks. So a phantom the game spawns over its owner finds the companion only once it comes within 16 blocks of them. Read in the code, not tested: a Hypothesis.
- Anything a player sees.

### What of S0.5.5 remains for NeoForge

Seven of the eight are named above for NeoForge from the five runs of 2026-12-12. The phantom has a check there since #204 (HAL-CHK-19), `phantom_hunt_goal`, the id of Paper's, in a scene open to the sky: no roof, the air cleared 48 blocks up, and the phantom in a carved pumpkin, so the world's time of day is left alone. Everything the scene changes is put back when the run ends, whatever the outcome. It starts 8 blocks up and 5 across, not 13, because the game's own target goal on the mod's side gives its target up once the mob is over 16 blocks away, and 13 up leaves 2 blocks to spare. The limit is Paper's 600 ticks, which rests on Paper's scenes, not on any measured here. In the game's 26.3 code nothing keeps a phantom from taking a mannequin as its target (Verified by reading), and the check passes: in [run 53109939145](https://github.com/Tal-Kiraifayi/Project-Hallonia/actions/runs/53109939145) on 2027-01-01, 5 of 5, the phantom had its target after 1 to 22 ticks and hurt the body after 66 to 104; with the roof left on, or the phantom started out of reach, the check fails. Tested. So all eight are named on each platform: on NeoForge six work, and the breeze and the creaking are gaps.

## The server's cost with 200 mobs (S0.5.4)

The criterion, from the design: "Tick time is recorded on each platform with 200 mobs of one goal-based type that
carries the extra target rule (spike 4), near one companion, for 5 minutes: the mean and the 95th percentile, with the
rule and without it. The mob type and the place are written in the result. No pass line in Epic 0; a threshold is
proposed at the gate (S0.7.2)."

**Status: Hypothesis. Each platform has been rehearsed in short blocks (Paper in GitHub run 53107424245 at bb37b048,
NeoForge on a PC) and neither has been measured: no number is given here, and none may be given until it has
been.** The NeoForge half is [below](#the-neoforge-half).
The criterion's "each platform" is met by the two runs together, and only once both have been run and judged.

### What is measured, and where

| Element | Choice |
|---|---|
| Mob type | Zombie: a goal-based type (it picks its target with goals), and one the demo gives the rule to |
| The extra target rule | The plugin's `HuntCompanionGoal`, the goal `MobHunting` gives a hostile mob that enters the world |
| The place | The check arena's floor, 31 by 13 blocks, walled round and roofed, so no zombie leaves it or burns |
| Layout | 200 zombies, 20 to a row in 10 rows, 1.5 blocks apart along a row and 1 between rows; the companion in the middle, the farthest zombie 15.3 blocks from it |
| Near | Laid out within 15.3 blocks of the companion's start; guarded in every tick as within 34 blocks of the companion: inside the zombie's follow range of 35 in the game's code (the run writes the one it read) and beyond the floor's diagonal of 33.6, so a zombie on the floor is always in reach |
| Time | 5 minutes: a block of 6,000 ticks at 20 ticks a second, after 100 ticks to settle |
| The number | The server's whole tick in ms (`ServerTickEndEvent`, the clock of the server-time runs), mean and 95th percentile |

### The method

It is the server-time run of [step 2](server-time-measurement-design.md#5a-step-2-built-in-pull-request-444), extended
with one scene, not a second way of measuring (design, [section 5c](server-time-measurement-design.md)).
- **Two sides, one difference.** Side "rule": each zombie gets `HuntCompanionGoal`. Side "norule": nothing. The world,
  the place, the layout, the companion, the warm-up, the clock and the counting are the same.
- **The companion ticks on both sides.** It is the same server with the same companion; only the mobs' rule differs. The
  companion's health is put back every tick and the zombies cannot be hurt (fixtures, so that 200 mobs stay 200 and the
  companion stays); this is the same on both sides.
- **Order and repetition.** One job is one start of the server: one warm-up block for each side (1,200 ticks, rule then
  norule, thrown away), the clock test, then four blocks of 6,000 ticks, rule, norule, norule, rule in odd jobs and
  the reverse in even ones (jobs 5 to 8 the other way round, as in step 1). Six jobs: 12 blocks of each side, 60
  minutes of each.
- **The seed.** The workflow sets one world seed for all six jobs (`level-seed=2000177`) in a new flat world, and the
  layout has no random part. The zombies' own random choices (where they wander, when they turn) are the game's and
  are **not** fixed by anything here: "the same seed" fixes the world and the layout, not the mobs' dice. The
  repetitions are what shows that noise.
- **Guards, on every tick of every block (a run that fails one is INVALID and no figure of it is quoted):** 200 mobs
  alive and within 34 blocks; the companion alive and there; its body growing one tick older; on side "rule" all 200
  carry the rule (found by its key in `MobGoals#getAllGoals`) and the median tick of each block has all 200 with the
  body as target (the lowest is printed too); on side "norule" no
  mob carries it and none has the body as target; no fault line; the clock test; all six jobs.
- **What the judge prints:** for each side the mean and the 95th percentile of all ticks (rank rule: the value at rank
  0.95 times the count, rounded up), the range and the sample standard deviation of the blocks' means and of their
  95th percentiles, the difference between the sides, the difference job by job, and a table of every block. It sets no
  pass line.
- **What the rule side times.** `HuntCompanionGoal` looks for a target only while the mob has none, and nothing in
  the scene clears a target. After the first ticks, side "rule" is 200 zombies that hunt the companion and side
  "norule" is 200 that do not: the difference is the consequence of the rule (pathing, attacks), not the price of
  its search alone. The difference also holds two things the rule brings with it: the companion's own fight (it
  strikes back at zombies that reach it, so its own tick differs between the sides) and the crowding of 200 zombies
  round one body. The judge prints the companion's own tick (`own_ms`) and the server's collection time for each
  block, so that the first and the collections can be weighed; the crowding is not separated. No third scene.
- **The leash.** A companion fights only within 16 blocks of its owner (`Stance.LEASH`) and walks back past it. In the
  first rehearsals it chased zombies into the floor's far corners, 16.1 to 16.3 blocks from the owner in the middle,
  had no opponent in 207 of 600 ticks on NeoForge and in 132 of 600 on Paper, and the time of those ticks was not
  that of a fight. Both scenes now fill the corner cells that lie past the leash with stone
  (`ServerTimeRules.beyondTheLeash`, in the core). The judge counts the ticks on side "rule" with no opponent, shows
  them in the block table, and refuses a block above 1% (own number, a Hypothesis). A body off the floor is a fault
  line on both platforms (Paper's `watchBodies`; `watchBody` on NeoForge).
- **Cramming.** By what the code does: the zombies are made invulnerable and the companion's health is put back
  every tick, so crowding damage (the game's entity-cramming rule) cannot thin the 200 or kill the companion. A run
  has not shown that cramming would have mattered.
- **Idle mobs.** The workflow's `spigot.yml` sets every entity activation range to 0, or with no player online the
  zombies would count as inactive and an idle mob would be measured:
  [body-paper README, the server files](../spikes/body-paper/README.md) (`spigot.yml` row).
- **The scene's own watching** (counting the 200 zombies each tick) runs inside the whole tick on both sides alike. The
  judge prints its median for each block ("Watching") so that it can be weighed; nothing is taken off.

### Starting it (the PO alone starts runs)

- **Activation range 0:** both workflows write `spigot.yml` with every entity activation range at 0, as the
  [check server's setup](../spikes/body-paper/README.md) does (its `spigot.yml` row). Without it, with no player online,
  the zombies would be inactive and idle mobs would be measured.
- **Cost:** 6 jobs of one start each, and one job to judge: 7 GitHub jobs. Each job has 27,000 ticks (2,400 of
  warm-up, 200 of clock test, 24,400 in four blocks with their settling), 22.5 minutes at 20 ticks a second, and
  about 28 with the build and the start: 6 x 28 = about 170 minutes of runner time and about 1 more for the judge.
  Hypothesis: the run has not been timed; step 2's 27,800 ticks took about 26 minutes with the server's start.
- **A short rehearsal first** (one job, one 600-tick block of each side, no figures, about 10 minutes with the
  build): `git push origin trial/server-time-mobs-rehearsal` starts
  `.github/workflows/server-time-mobs-rehearsal.yml` of that branch, which runs job 1 with `-PserverTimeRehearsal` and
  judges it with `--rehearsal`. It is the first compile of the Java too, so start it before the counted run.
- **The counted run:** `git push origin trial/server-time-mobs`. The branch exists only in the worktree that built
  it, on top of the measured commit with one more commit that adds only the workflow
  `.github/workflows/server-time-mobs-trial.yml`; pushing it also publishes the measured commits. It starts on that
  push by the owner's account, measures the commit named in its `MEASURED`, and ends with the judge's report in the
  job summary. Each job runs
  `./gradlew headlessRun -PserverTime=<1 to 6> -PserverTimeMobs -PcheckRunLimitMinutes=40`.
- **Rehearsed, not measured:** the Java compiled and ran in the rehearsals named above; the counted run has not started.
  Those rehearsals ran the scene before its corners were closed (next part); the mended scene on Paper has not run yet.

### The NeoForge half

**Evidence: Hypothesis, no number is given.** One rehearsal ran on a PC on 2027-01-01 (short blocks, code `092df1a7`):
in every tick 200 mobs were alive and near, the companion was there and the clock test passed. But in 207 of 600 ticks
with the rule the companion had no opponent: it had run into a corner of the floor, past its leash of 16 blocks, and
walked back. Since then the corners past the leash are filled with stone on both platforms, for both sides alike; a
second rehearsal of that scene on the same PC had 0 of 600 (its file names a tree with changes not yet committed, so
it is no evidence for a commit). Three zombies of each side start 0.3 blocks into that stone; they can't be hurt and
had the body as target in every tick, and whether they moved out is not recorded. The same scene on the mod
(`ServerTimeMobsScene`, `ServerTimeMobsRun` in `spikes/body-neoforge`), written to the same file,
`server-time-mobs.tsv`, in the same columns, and judged by the same `spikes/server_time_mobs.py`: there is one judge,
and it reads both. What is the same as on Paper: the 200 zombies and their layout, the walled and roofed floor, the
seed-free layout, one companion in the middle, the reach of 34 blocks, the two sides ("rule": the mod's
`HuntCompanionGoal` on every zombie; "norule": nothing), the warm-up of one block of each side, the clock test, the four
blocks of 6,000 ticks after 100 to settle, the order of the blocks (`ServerTimeRules.withFirst` in the core, used by
both runs), the clock test's rule (`ServerTimeRules.clockTestPasses`, the same) and the guards the judge applies to
every tick.

| | Paper | NeoForge |
|---|---|---|
| Start | `./gradlew headlessRun -PserverTime=<1 to 6> -PserverTimeMobs` in `spikes/body-paper` | `./gradlew runServerTimeMobs -PserverTime=<1 to 6>` in `spikes/body-neoforge` (mode `servertimemobs`; refused unless `run/` is a check server's folder) |
| Rehearsal | `-PserverTimeRehearsal` | `-PserverTimeRehearsal`; judged with `--rehearsal` |
| Result file | `server/server-time-mobs.tsv` | `run/server-time-mobs.tsv`; its head says `# platform neoforge` |
| The companion | the plugin's `DemoCompanion` with a stand-in owner | the mod's own session (`CompanionSession`, with `CompanionFights`) and a stand-in owner, as the fight checks make it |
| Whole tick | `ServerTickEndEvent#getTickDuration` | the run's own `System.nanoTime`, from the start of `ServerTickEvent.Pre` to the end of its listener of `ServerTickEvent.Post` |

**The whole tick is not the same measurement on the two platforms, so the two figures are never to be set side by side
as equals.** Compare the rule with the norule on one platform; compare platforms only by those differences, in words.
- **Paper's figure** is the server's own time for the whole of its tick, from the start of `tickServer`, the scheduler's
  tasks (where our companion ticks) and Paper's own work in it included.
- **NeoForge's figure** is taken by the run: the clock starts in the first listener of `ServerTickEvent.Pre` and stops
  at the end of the last listener of `ServerTickEvent.Post`, after the companion's tick and the scene's counting. It
  holds what the game does between the two events (`tickChildren`: the levels, and so the zombies' own ticks, the
  connections, the commands) and what the run does in the listener. It does **not** hold what `tickServer` does before
  `Pre` and after `Post`. The server's own figure (the tick times it records) is written before `Post`, so it would leave
  the companion's tick out, and it was not used.
- **Where they differ in what they hold:** the scheduler's work and Paper's own extras are in Paper's and not in
  NeoForge's; the start and end of `tickServer` outside the two events are in Paper's and not in NeoForge's. Whether
  that is little or much is a Hypothesis until both have run; the clock test (a wait of 5 ms must show as 5 ms in the
  whole tick) checks, on each platform, that what the run takes is inside its figure, and it does not check the rest.
- **The judge names the platform** in its title and in its line on the whole tick, and refuses to judge files of two
  platforms together.
- **What is not the same:** the companion's own tick (`own_ms`) is the session's tick on NeoForge and the plugin
  companion's on Paper; `damage_ns` is 0 on NeoForge, where no blow is counted; the columns `opponent`, `walking`,
  `searched`, `searching` and `said` are filled from the session's own state and are shown, not judged. The floor is
  the mod's arena (31 by 13 blocks, as on Paper) and the world is the check server's overworld, not a world of its
  own, so the terrain under the arena is whatever the run folder's world has.
- **No activation range on NeoForge.** Paper's setting of the activation range to 0 has no counterpart: the game has
  none. What keeps the zombies ticking is the forced chunks of the arena, as in the checks; that the companion's body
  ages in every tick is guarded, that the zombies move is not.
- **Not set:** no game rules are set (no player is on the server, so nothing spawns), and the time of day is not held.
  The judge does not ask for either.

### Result

Not yet measured. The table below is filled in from the judge's report and nothing else.

| Side | Mean (ms) | 95th percentile (ms) | Spread over blocks | Valid blocks |
|---|---|---|---|---|
| With the rule | not measured | not measured | not measured | not measured |
| Without the rule | not measured | not measured | not measured | not measured |
