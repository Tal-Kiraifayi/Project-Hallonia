# Epic 0 gate: the reviews on record

Some criteria of the Epic 0 gate ask for a review. This page is the record of those reviews: what was compared, the
result, and the evidence.

- **Commit reviewed:** `a870451d`, `main` after pull request #548.
- **Date:** 2027-01-01.
- **Reviewer:** an independent review by an AI agent, Claude Opus.
- **How:** by reading the code, its history and the pull requests. Two things were built for this page afterwards, on a
  workstation: the jars of 24 changes, and the Paper `check` with a failing core test. No server was run.
- **Judged again** the same day at `8133743c`, after pull request #553: S0.4.4, criteria 7 and 10, with the port lists
  and the jar comparisons in place. Neither the core nor a class of the Paper plugin changed in between.
- **Labels:** "Verified" means read in the source at this commit, or counted there by the command given. Test results
  are quoted from their own records and were not run again. "Tested" means built or run for this page, at the commits
  named.

Paths are shortened: **core** is `core/src/main/java/dev/hallonia/spike/core/`, **paper** is
`spikes/body-paper/src/main/java/dev/hallonia/spike/paper/`, **mod** is
`spikes/body-neoforge/src/main/java/dev/hallonia/spike/`.

| Criterion | Asks | Result |
|---|---|---|
| S0.2.5 / 4 | The decision log holds no secret, and only the player text the contract lists | **Met**, with one remark (TD-42) |
| S0.4.4 / 7 | Ports in plain types on both platforms, rule classes in the core with tests, against ruled lists | **Partly**: the code and the lists are there; the lists of the later moves were written after them, not ruled at their reading, and three ports are implemented on the mod only (TD-44) |
| S0.4.4 / 8 | No companion rule exists on both sides; a difference is in an adapter and tagged | **Not met**: of 21 things written on both sides, 11 are companion rules and 5 are so in part; the other 5 are an adapter's facts (TD-29, TD-43). The tags are complete |
| S0.4.4 / 10 | Nothing on the list of the story's section 6 has changed | **Partly**: one task name changed its meaning in a change of this story, with no question recorded; and of the 78 later changes of the core, 58 have no jar comparison (TD-44) |
| S0.4.4 / 2 | The Paper jar holds the same files as before the first change, the version stamp apart | **Met**, with one remark: the change's own new check is in the jar |
| S0.4.4 / 3 | The Paper `check` runs the core's tests exactly once, and a failing core test fails it | **Met** |

## S0.2.5 / 4: what the decision log holds

**Result: Met.** Verified by reading every place that makes a line.

**One way in.** All 13 kinds of line are made in `core/loop/DecisionLines.java`. Only `core/loop/Loop.java` calls it.
The lines go through `LoopGame.log` (`LoopGame.java:98`, `paper/PaperLoopGame.java:303`) to `DecisionLogFile`, which
`paper/AiLoop.java:148` opens. The mod has no AI loop and writes no decision log. A failure to write goes to the
server's log, not into this one.

| What a line can hold | Where it comes from | A player's or another plugin's text? |
|---|---|---|
| `words` of a request's `event_made` line | What the owner typed after `/companion ask`, cut at 256 characters (`Loop.java:828`) | Yes: the one field the contract lists for it |
| The snapshot: items, mobs, positions, pose, work | Item and mob ids, codes, numbers and fixed words (`paper/CompanionSnapshot.java`) | No. An item's given name is not read |
| The snapshot: the companion's name | The name the plugin gives, a constant | No |
| The snapshot: the world's name, cut at 64 | The server | The server's operator or a plugin chose it; the contract lists the field |
| `companion` | The owner's id, not their name | No |
| The reason and tally of a finished goal | Fixed words with item ids and counts. No exception's text | No |
| A typed order | The word from a fixed list, and its checked arguments | No. A word that fits no row is not written |
| `model`, the client's `name` and `version`, and `event_id`, `word`, `kind`, `count` as the AI sent them | The AI app on the same machine | Not directly; see the remark |

**No secret.** No kind of line has a field for one, and the loop has no token or link code (decision 6 of the proof's
design). What an owner types in a request is written as typed, so a secret typed there would be written. The contract
lists that field, and the log stays on the server.

**Remark (TD-42).** What the AI sent as `event_id`, `word`, `kind` or `count` is cut at 64 characters, but only when
the value is a string (`DecisionLines.java:203`). A list or an object is written whole, up to the 64 KiB a request may
have (`core/loop/HttpRules.java:21`). An AI could so write a player's words into the log a second time, outside `words`.
The [contract](epic-0-loop-contract.md) says in section 5 that such a value is written as it was sent, so the log
agrees with the contract; the limit does not do its work there.

**Tests.** `DecisionLogTest` holds `theOnlyFieldThatHoldsTextAPlayerWroteIsTheRequestsWordsOnItsEventMadeLine` and
`noLineKindHasAFieldForASecret`. They use a made-up game, so they do not cover what the Paper snapshot puts in, nor a
value that is not a string.

## S0.4.4 / 7: ports, adapters and rule classes

**Result: Partly.** By its own wording the ports are to be in the core "with the lists ruled at that change's
reading", and "both adapters implement them". Every port has its list now, but only the lists of two changes were
ruled at their reading; and three ports have one adapter.

| Behaviour | Ports in the core | Paper's adapter | The mod's adapter | Rule classes in the core |
|---|---|---|---|---|
| Standing place, arrival, pose, presence (#228, #230) | `Owner`, `Ground`, `Terrain`, `BodyLife`, `BodyState`, `BodyPose`, `BodyMaker` | `PlayerOwner`, `WorldGround`, `BlockTerrain`, `MannequinBody`, `MannequinMaker` | `PlayerOwner`, `LevelGround`, `LevelTerrain`, `MannequinBody`, `MannequinMaker` | `StandingPlace`, `Arrival`, `Posture`, `BodyPresence` |
| Walk, follow, hold (#396, #397, #537, #539) | `SteeredBody`, `WalkingBody` | `FollowSteering` | `MannequinBody` | `Steering`, `WayRound`, `Stance`, `NoWayNotice`, `Aim` |
| Doors and gates (#401, #540) | `Doors`, `AskedDoor` | `WorldDoors` | `LevelDoors` | `DoorsOnTheWay`, `OpenedDoors`, `ServerDoors` |
| Return after a death (#542) | `ReturnWorld` | `WorldReturn` | `LevelReturn` | `Respawn`, `Home`, `ReturnPlace`, `HomeArrival` |
| Fight and shield (#543, #544) | `Foe`, `FightingBody` | `MobFoe`, `FightingMannequin` | `LevelFoe`, `MannequinFighter` | `Fight`, `CubeTouch` |
| Hunger and eating (#547) | `HungryBody`, `Eater`, `Foods`, `Larder` | `HungerUpkeep`, `Meal` | `HungryMannequin`, `FoodItems`, `PackLarder` | `HungerUpkeep`, `HealthWatch`, `Meal`, `HungerGauge` |
| Pack (#545, #547) | `Carried`, `OwnersHands`; the screen is each adapter's | None: `DemoCompanion` and `GiveToOwner` do it, behind no port | `CompanionPacks.OwnersPack`, `PlayersHands` | `PackRules`, `PackDoorLines` |

- **Plain types: holds.** Verified: no file in the core imports anything but `java.*` and the core's own packages
  (`grep -rhE "^import" core/src/main/java`), and `core/build.gradle.kts` names no dependency but the test library.
- **Both adapters: holds but for three ports** (Verified by a search for the classes that implement each).
  `EatingBody`, `Carried` and `OwnersHands` are implemented on the mod only, as Paper's companion is still its own
  class.
- **Unit tests: hold**, with a remark. There are 190 test classes in the core. `HomeArrival`, `ReturnPlace`, `Home`,
  `Aim`, `Nourishment` and `HealthWatch` have no test class of their own name; `RespawnTest`, `SteeringTest`,
  `HungerUpkeepTest` and `SessionCompanionEatsTest` reach them through the class that uses them.
- **Ruled lists: written, but not when the criterion asks.** Step 2 of the story's
  [section 4](shared-core-story.md#4-plain-types-and-ports) has the ruled list written in the same change. That was done
  for the standing-place rules and for arrival, pose and presence. The lists for steering, doors, the return, the fight,
  hunger and the pack were written on 2027-01-01, after those changes, and read from the code. So they show what each
  port asks; that the code agrees with them proves nothing, and nobody ruled on them before it was built.
- **To close it:** the time of the ruling can't be made up for. It takes a ruling on the lists as they stand, or a
  recorded word that lists written afterwards will do; and the same for the three ports, or a second adapter for each.
- **Issue #209** is behind the code: its boxes that say `Owner` and `Ground` are answered on Paper only are out of
  date.

## S0.4.4 / 8: rules found on both sides

**Result: Not met** as it is worded. The large decisions are in the core, once. The two adapters were then compared
class by class, and 21 things are written in both. All are Verified by reading. The column "Kind" says what each is:

- **Companion rule** (11): a choice of ours about what a companion does, which the criterion wants once. These rows
  carry the result.
- **Adapter's fact** (5): what the game's own objects say, or a part the story leaves to the adapter. No breach.
- **Both** (5): a rule and a fact in one place.

**Three rows do not decide the same on both sides,** each written down before this review:

- Row 19: the mod refuses any entity with the companion's tag (`BodyEntry.java:48`), Paper a mannequin only
  (`body/BodyEntry.java:52`). So an armour stand with the tag enters on Paper and not on the mod. Both are Tested
  headless by their own checks, and known limit LIM-12 has both.
- Row 18: the mod also takes in a piece that `/item` or another mod put on, as the game does not say who did
  (HAL-DEF-42).
- Row 10: a normal start on Paper gives a new companion nothing (`companion/StartingItems.java:36`, point 2 of
  [its design](design/normal-start.md)); the mod has the demo's start only.

In the other rows no difference in what is decided was found. In row 20, a sneaking click opens the request screen on
Paper, and the mod has no such screen. This review did not look for a check that holds each pair together.

| # | What is written twice | Kind | The mod | Paper | Known before |
|---|---|---|---|---|---|
| 1 | What the terrain calls a floor, room, water or harm: eleven harmful blocks, the sizes, and the sums over shapes. Paper writes the step height as 0.6; the mod reads the core's | Adapter's fact: section 4 of the story leaves floor, water and harm to it | `LevelTerrain.java:57-435` | `world/BlockTerrain.java:103-463` | TD-28 |
| 2 | Who hunts a companion: a mob with no target takes the nearest living companion it can see, in its follow range, 16 blocks if it has none | Companion rule: whom a monster picks | `HuntCompanionGoal.java:25-78` | `body/HuntCompanionGoal.java:24-78` | No |
| 3 | Which mobs get that goal: every enemy but six kinds that choose by their brain | Companion rule: which monsters take part | `MobHunting.java:30-45` | `body/MobHunting.java:26-42` | No |
| 4 | When a cube's touch is asked about: alive, has attack damage, touches, in sight | Companion rule: when a touch counts | `CubeMobTouch.java:31-48` | `fight/CubeMobTouch.java:33-49` | No |
| 5 | What counts as the owner's pet, a golem, a villager or trader | Adapter's fact: what the game's own types say | `LevelFoe.java:56-85` | `fight/MobFoe.java:50-72` | No |
| 6 | The shield goes up only with nothing in use and a blocking item in the off hand; it is lowered only if it was raised | Companion rule: when the arm goes up and down | `ShieldArm.java:27` | `fight/ShieldArm.java:24` | No |
| 7 | Doors: which blocks a hand opens, which way a gate swings, from which side the companion comes, whether the space is free, spectators not counted | Both: blocks, gates and shapes are facts; the side it comes from and that spectators don't count are rules | `HandDoor.java:30`, `LevelDoors.java:183-246` | `world/HandDoor.java:34`, `world/WorldDoors.java:127-188` | No |
| 8 | What in an owner's hand makes a click on a door mean something else | Companion rule: the list of items is ours | `LevelDoors.java:163` | `player/AskedPlaces.java:104-117` | No |
| 9 | Walking speed 0.1, sprinting 0.13, damping 0.98, and the speed made good from them | Both: the speeds are a rule; how the push is made is the adapter's, by section 4 | `InputWalker.java:36-90` | `world/Walker.java:31-74` | No |
| 10 | The iron kit, and a new companion's 8 bread | Companion rule: what a companion starts with | `IronKit.java:23-50`, `CompanionPack.java:101` | `pack/CompanionPack.java:479`, `:548`, `companion/StartingItems.java:17` | TD-29, the kit only |
| 11 | Food: what is medicine, the first food in the pack's order, and when the hand is free again | Both: what is medicine and which food is first are rules; the hand is a fact | `FoodItems.java:53`, `PackLarder.java:20`, `HungryMannequin.java:144` | `pack/Meal.java:131`, `:179`, `pack/CompanionPack.java:561` | No |
| 12 | The hunger gauge's picture: rotten flesh under the hunger effect, else cooked chicken | Adapter's fact: the picture in its own screen | `FoodGauge.java:20-30` | `pack/CompanionPack.java:572-584` | No |
| 13 | What a respawn point is called: a bed, an anchor, or other | Adapter's fact: which block it is | `PlayerOwner.java:119` | `player/PlayerOwner.java:62` | No |
| 14 | When a home is not safe: a living enemy in the box round it; and that the Nether and the End count as away | Both: that a living enemy in the box makes a home unsafe is a rule; the dimension is a fact | `LevelReturn.java:56`, `:93` | `home/WorldReturn.java:64`, `:94` | No |
| 15 | A wrong piece in a worn slot is put right, and the order the pack is filled in | Companion rule: where a piece goes | `CompanionPack.java:198-230` | `pack/CompanionPack.java:361-394` | No |
| 16 | What a click adds to the pack's stored size | Adapter's fact: its own stacks and their stored size; the limit and the words are in the core | `PackDoor.java:43-73` | `PackDoor.java:61-77`, `:150-174` | No |
| 17 | An item for the owner goes to the inventory, then to their feet, and else is kept; a drop counts only once it is in the world | Companion rule: the order of the places | `PlayersHands.java:19-34`, `ItemDrop.java:14` | `pack/GiveToOwner.java:47-72`, `pack/PackHandOver.java:158` | No |
| 18 | Armour from a dispenser goes in only if the slot is free, the pack takes it and the owner is there | Companion rule: when a piece goes in | `CompanionPacks.java:226` | `DispensedArmour.java:51` | HAL-DEF-42, the difference |
| 19 | A body with the companion's tag that we did not make is refused: any entity on the mod, a mannequin only on Paper. The mod refuses one from a save here too; Paper does that in `SavedBodies` | Companion rule: who may enter with the tag | `BodyEntry.java:48` | `body/BodyEntry.java:52` | LIM-12 |
| 20 | The name "Ranger", the built-in skin "sunny", the line for a sender who is no player, and a main-hand click that opens the pack | Both: the skin is the adapter's, by section 4; the name, the line and the click are rules | `SpikeMod.java:91`, `Skins.java:16`, `CompanionCommands.java:34`, `CompanionPacks.java:148` | `DemoMode.java:107`, `body/Skins.java:18`, `CompanionCommand.java:200`, `PackScreens.java:72` | No |
| 21 | The order of a tick. Compared part by part: cooldown, damage taken, hunger, cube touch, fight or follow, meal, pose, in the same order on both; Paper has sleep and errands beside them | Companion rule: what comes first | `core/SessionCompanion.java:146-201` | `DemoCompanion.java:1085-1289` | The body's design, section 2 |

- **What could move.** The rules in rows 8 to 11, 15, 17, 18 and 20, and the side in row 7 (`walkingFrom`, a sum over
  two core cells), need few or no game types. Rows 2, 3, 4, 6, 14 and 19 ask the game for facts first, but the choice
  made from them could be the core's. Row 21 waits on sleep and errands for the mod.
- **Not counted as rules:** translations of the game's own values (difficulty, poses, loaded chunks) and the refusal
  of a typed `/summon`, whose words are in the core.
- **The second half holds.** `python spikes/platform_notes.py spikes/body-paper/src core/src spikes/body-neoforge/src
  spikes/body-neoforge/paper_world_to_vanilla.py` ends with 0: 216 topics, 482 notes, none with one side missing. The
  script reads tags; it cannot see a rule written twice.
- **The review at each change** is not in the pull requests: none of #537 to #548 lists what stays on both sides.
- **To close it:** move the rules of the 16 rows that hold one, or have the owner rule which of them may stay on both
  sides.

## S0.4.4 / 10: what was to stay as it is

**Result: Partly.** The story's base, `80eb59e`, was compared with `a870451d`, and each difference traced to its
change.

| On the list of section 6 | Now | By |
|---|---|---|
| Plugin name, main class, jar name | `HalloniaBodySpike` is `Hallonia`, `SpikePlugin` is `CompanionPlugin`, `hallonia-body-spike.jar` is `hallonia.jar` | #510, the normal start. The owner's ruling of 2026-12-29 on the names is recorded as relayed in [its design](design/normal-start.md) |
| Version stamp | `0.0.1+commit` is now the `VERSION` file's number and the commit | #517, the prerelease |
| Mod id, mod jar name, the mod's key namespace | Unchanged. Paper's keys moved from `hallonia_spike` to `hallonia` | #510 |
| Package names | The core's and the mod's unchanged. Paper's one package is sorted into several | Issue #129, by the owner's "Yes, bit by bit (Recommended)" (2026-12-28) |
| `/companion` and the lines a reader sees | The core moves changed none (see below). Paper's log prefix is `HALLONIA`, the mod's still `SPIKE` | #510, which also edited section 6 to match |
| System properties | All kept; new ones added | |
| Check ids | The mod's all kept. On Paper two are renamed: `demo_fresh_after_a_hurt_body_went_has_full_health` and `demo_join_after_a_hurt_body_went_has_full_health` now start with `shadow_demo_` | The stored record (#434) |
| Gradle task names and README commands | Every name is kept, but **the mod's `runServer` changed its meaning**: it ran the checks, and since #246 it is the play start; `runChecks` runs the checks | #246, a change of this story |
| The workflow's name and its three jobs | Unchanged | |

- **The moves themselves.** For #216, #228, #230, #261, #311, #537, #540, #542, #544, #547 and #548, the text
  constants of the core and the Paper plugin before and after the merge were compared. No line a player sees was lost
  or reworded. #408, which brought the way round into the core, also joined other work, and there the line for no way
  found was reworded for issue #59. `/companion` got `follow` and `hold` on the mod, as its stories ask.
- **Missing 1: the question before #246.** Section 6 says a change that needs something on the list changed "stops and
  asks". The pull request tells of the change; no question or answer is recorded.
- **The jar's file list in each later change: done for 20 of the 78 that touched the core** up to `8133743c`. #228
  recorded its own, by class; for 19 it was made afterwards, and for #216, #242, #252, #302 and #308 too. There every
  difference is named, and traced to a source the change touched or to one it uses: the [jar
  comparisons](epic-0-gate-jar-comparisons.md).
- **Missing 2: that list for the other 58.** Which they are, one line each: [the
  list](epic-0-gate-jar-comparisons.md#which-changes-of-the-core-are-compared). The criterion says "in each later
  change" and not whose. Eight of them (#273, #284, #290, #291, #300, #303, #310, #312) changed the session, the body's
  presence or, #284, the lines of a refused summon, much as some of the compared ones did; most of the rest
  are other work's. #240, a part of S0.4.1 that changed checks and comments only, has none either.
  Earlier readings of this page named too few.
- **Section 6 is level with the code:** its table says what has changed since the story's base, by which change, and
  what is on record about it.
- **To close it:** the missing comparisons, or the owner's word on which changes the criterion means; and the owner's
  word on `runServer`, as its change can't be asked about beforehand any more.
- **Remark:** two classes got new names as they moved from the mod to the core in #261: `DemoMode` is
  `CompanionSession` and `DemoCompanion` is `SessionCompanion`. Section 6 keeps the names of moved classes of the
  plugin's jar; these were the mod's.

## S0.4.4 / 2 and 3: the jars and the failing test

**Result: both Met.** Tested on 2027-01-01, by the steps at the end of this page.

### The jars, compared

For 24 changes the jar of the merge was compared with the jar of its first parent: both built with `clean jar`, and
every file compared by its SHA-256. The counts and every difference by name are in the
[jar comparisons](epic-0-gate-jar-comparisons.md). Their lists were checked against the raw output, name by name, and
agree.

- **Criterion 2 is #216,** the story's first change. Nothing is gone. Added: `UnloadedChunkCheck.class`.
  Differ: `Checks.class`, which lists that check, and `plugin.yml`, in its version stamp alone. **Remark:** taken by the
  letter, the jar holds one file more. It is the new server check that section 5 of the
  [story](shared-core-story.md) asks of this change, and the jar held the checks then.
- **Gone, 28 in all:** 20 are in the core after the change under the same class name (#230: `Arrival`, `BodyPresence`
  and `Posture`; #408: `ReachablePlace` and `WayRound`; #537: `NoWayNotice` and `Stance$Order`; #542: `Home`,
  `HomeArrival`, `Respawn` and `ReturnPlace`; each with its inner classes). The other 8 are inner classes of classes
  that stayed: `DemoMode$Kept` (#230), `SessionCompanion$NoBodyChanges` (#307), `DemoCompanion$2` (#311), `Sleep$Spot`
  (#408), `SessionCompanion$PlatformBodyChanges` and `FollowSteering$Pace` (#537), `SessionCompanion$NoDeathReturn`
  (#542), `PackDoor$1` (#547).
- **Four classes differ though their own source did not change:** `Workload` (#230),
  `GatherChecks$StraightWayReadsNoUnloadedChunk` (#408), `CompanionOrders` and `CompanionSnapshot` (#537). Each uses a
  class that changed or moved; the page has the reason for each, read with `javap -c`.
- **No difference is left unexplained.**

### The Paper check with a failing core test

At `99d77034`, `main` after #551, in a fresh worktree. This is criterion 3.

| Run of `./gradlew check` | Exit | What it showed |
|---|---|---|
| As it is | 0 | `:core:test` once in the log; 190 result files of the core's test classes |
| With `PluralTest` made to fail, one line in one file | 1 | `PluralTest > oneIsSingular() FAILED`, `:core:test FAILED`, `BUILD FAILED` |
| With the file put back | 0 | `git status` shows nothing |

## S0.4.4 / 2, 3 and 10: the steps to run again

They need Java 25 and no server. Run them from the repository's root, in Git Bash, on a clean clone: an uncommitted
file changes the version stamp.

### The same files in the jar

The first change is the merge `63a4147b` (#216); the commit before it is `eb01c87c`. What #216 recorded covers the
classes. This comparison covers every file.

```bash
git worktree add --detach ../jar-before eb01c87c
git worktree add --detach ../jar-after 63a4147b
(cd ../jar-before/spikes/body-paper && ./gradlew clean jar)
(cd ../jar-after/spikes/body-paper && ./gradlew clean jar)
# the script of the jar comparisons page, saved as ../compare_jars.py
JAR=spikes/body-paper/build/libs/hallonia-body-spike.jar
python ../compare_jars.py ../jar-before/$JAR ../jar-after/$JAR
git worktree remove --force ../jar-before
git worktree remove --force ../jar-after
```

**Met if** nothing is gone, the one file added is `UnloadedChunkCheck.class`, and only `Checks.class` and `plugin.yml`
differ, `plugin.yml` in its version stamp alone (`unzip -p <jar> plugin.yml` on both). Any other line is a finding to
explain. Record the whole output with both commits.

**For criterion 10,** do the same for a later change, its merge against that merge's first parent. Still to do:
`7656d709` (#240) and those with "No" in [the
list](epic-0-gate-jar-comparisons.md#which-changes-of-the-core-are-compared). From #510 on the jar is `hallonia.jar`.
Name every difference in the record.

### A failing core test fails the Paper check

On `main`, in a fresh worktree, so that no earlier result is taken for this run's:

```bash
git worktree add --detach ../core-test origin/main
cd ../core-test/spikes/body-paper
set -o pipefail
./gradlew check --no-build-cache --console=plain | tee ../../../check-green.log; echo "exit $?"
grep -c '^> Task :core:test$' ../../../check-green.log
ls ../../core/build/test-results/test/TEST-*.xml | wc -l
sed -i 's/assertEquals("1 log", Plural.of(1/assertEquals("2 log", Plural.of(1/' \
  ../../core/src/test/java/dev/hallonia/spike/core/PluralTest.java
git diff --stat
./gradlew check --no-build-cache --console=plain 2>&1 | tee ../../../check-red.log; echo "exit $?"
grep -E 'PluralTest|FAILED' ../../../check-red.log
git restore ../../core/src/test/java/dev/hallonia/spike/core/PluralTest.java
./gradlew check --no-build-cache --console=plain; echo "exit $?"
git status --short
cd - && git worktree remove --force ../core-test
```

**Met if** all of these hold; record each with the commit:

1. The first run ends with exit 0, and `:core:test` is in its log exactly once. The `$` in the `grep` matters: without
   it the line of `:core:testClasses` is counted too.
2. The core's result files are there (190 test classes at `a870451d`).
3. `git diff --stat` names one changed file, and the second run ends with an exit other than 0, with `:core:test
   FAILED` and `PluralTest > oneIsSingular()`.
4. After the file is put back, the third run ends with exit 0 and `git status` shows nothing.
