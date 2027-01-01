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

Not yet measured.
