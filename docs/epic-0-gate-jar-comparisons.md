# Epic 0: jar comparisons of the core moves

Status: Tested, 2027-01-01. Evidence for criteria 2 and 10 of story S0.4.4 of the
[shared core story](shared-core-story.md).

This page records, for 24 merged changes, which files of the Paper plugin's jar differ between a change's first parent
and the merge, and why each difference follows from the change's own diff. It answers whether a change kept
the jar's file list as the story's section 6 asks.

## How it was done

For each merge `M`, a detached worktree of `M^1` and one of `M` were built in turn, on a machine with no Minecraft
running, with Java 25 and no server started:

```bash
git worktree add --detach <path-before> <M^1>
git worktree add --detach <path-after> <M>
(cd <path>/spikes/body-paper && ./gradlew clean jar --no-daemon --max-workers=4)
python compare_jars.py <jar-before> <jar-after>
```

Every build succeeded. The jar is `hallonia-body-spike.jar` before #510 and `hallonia.jar` from #537 on. The script
compares two jars by file name: it lists every name in only one jar (gone or added) and every name in both whose
SHA-256 differs, and fails if a name occurs twice in one jar.

```python
import hashlib, sys, zipfile

def files(jar):
    with zipfile.ZipFile(jar) as z:
        names = [i.filename for i in z.infolist() if not i.is_dir()]
        assert len(names) == len(set(names)), "a name is in the jar twice"
        return {n: hashlib.sha256(z.read(n)).hexdigest() for n in names}

before, after = files(sys.argv[1]), files(sys.argv[2])
print(len(before), "files before,", len(after), "after")
for n in sorted(before.keys() - after.keys()): print("gone   ", n)
for n in sorted(after.keys() - before.keys()): print("added  ", n)
for n in sorted(before.keys() & after.keys()):
    if before[n] != after[n]: print("differs", n)
```

A difference is explained when the class's source file (same file name) is in `git diff --name-only M^1 M`. Where the
source did not change, the bytecode was read with `javap -c` (four classes, below). Every change of the list touched
the Paper plugin or the core, which the Paper jar includes, so the Paper jar was compared for all 24. In #261, #266,
#298, #301, #401 and #539 no class of the Paper plugin differs; their jars differ only in core classes. Changes to the
mod only (body-neoforge) do not appear in this jar.

## Summary

"Differs" counts `plugin.yml`, which differs in the version stamp alone in every row.

| Pull request | Before | After | Files before | Files after | Gone | Added | Differs | Unexplained |
|---|---|---|---|---|---|---|---|---|
| #216 | eb01c87c | 63a4147b | 642 | 643 | 0 | 1 | 2 | 0 |
| #230 | d31147ac | 2e0e3339 | 669 | 679 | 8 | 18 | 40 | 0 |
| #242 | 7656d709 | 3adf5d8b | 704 | 704 | 0 | 0 | 4 | 0 |
| #246 | 460afa39 | 7ecc8950 | 704 | 704 | 0 | 0 | 13 | 0 |
| #252 | bccf3d78 | 73eaf5c9 | 704 | 707 | 0 | 3 | 2 | 0 |
| #254 | 73eaf5c9 | e8365e39 | 707 | 707 | 0 | 0 | 3 | 0 |
| #256 | 3c1ac470 | aaf8df55 | 707 | 707 | 0 | 0 | 5 | 0 |
| #261 | aaf8df55 | aef232d5 | 707 | 711 | 0 | 4 | 1 | 0 |
| #266 | 34427550 | 011cb3db | 711 | 711 | 0 | 0 | 5 | 0 |
| #298 | f636a13b | 0c2bb10e | 733 | 733 | 0 | 0 | 2 | 0 |
| #301 | 10c2733f | f460b06d | 740 | 749 | 0 | 9 | 6 | 0 |
| #302 | f460b06d | 40583c12 | 749 | 764 | 0 | 15 | 10 | 0 |
| #307 | 3bc52477 | e785d475 | 781 | 781 | 1 | 1 | 6 | 0 |
| #308 | e785d475 | b1b87ae5 | 781 | 781 | 0 | 0 | 3 | 0 |
| #311 | 2f45222a | adf20e98 | 793 | 794 | 1 | 2 | 15 | 0 |
| #401 | de80150c | 320eab24 | 808 | 815 | 0 | 7 | 1 | 0 |
| #408 | 82855e73 | 24f92060 | 836 | 888 | 6 | 58 | 197 | 0 |
| #537 | 34d54d66 | a53547b3 | 627 | 631 | 4 | 8 | 21 | 0 |
| #539 | a53547b3 | 826c225f | 631 | 631 | 0 | 0 | 2 | 0 |
| #540 | 9ad0efdc | 7a738df8 | 631 | 635 | 0 | 4 | 13 | 0 |
| #542 | 7a738df8 | 75ec1ea3 | 635 | 636 | 7 | 8 | 10 | 0 |
| #544 | 75ec1ea3 | 9300b119 | 636 | 644 | 0 | 8 | 11 | 0 |
| #547 | 9275e361 | b30cc391 | 644 | 668 | 1 | 25 | 25 | 0 |
| #548 | b30cc391 | a870451d | 668 | 669 | 0 | 1 | 13 | 0 |

Unexplained differences: none.

## The four classes whose source did not change

| Change | Class | Reason, from `javap -c` |
|---|---|---|
| #230 | `paper/Workload` | Bytecode identical. Only the constant pool differs: the method reference `owner::tell` names the core's `Owner` where it named `paper.Owner`, as `tell` moved there (read in both class files) |
| #408 | `paper/GatherChecks$StraightWayReadsNoUnloadedChunk` | Two calls to `TreeDrops.isSolidButForLeaves` take `core.Terrain` instead of `paper.BlockTerrain` |
| #537 | `paper/CompanionOrders` | `Stance$Order` moved from `paper.companion` to `core` |
| #537 | `paper/CompanionSnapshot` | The same move of `Stance$Order` |

## Which changes of the core are compared

Criterion 10 asks for the comparison "in each later change" and does not say whose. So this lists every change of
`core/src/main` on `main` from the one after #216 to `8133743c`: 78 in all. **20 are compared,** #228 by the list in
its own pull request. **58 are not.** Some of them are of the same kind as ones that were compared: #273, #284, #290,
#291, #300, #303, #310 and #312 changed the session, the body's
presence or the lines of a refused summon (#284), as #261, #266, #301 and #311 changed the first two.

The text is the pull request's title. "Files" counts the files of `core/src/main` it touched. #395 and #408 each
joined several pull requests.

| Change | Merge | Files | What it is | Compared |
|---|---|---|---|---|
| #222 | 413a4f99 | 1 | Gathering: walk round to a drop the straight way cannot reach | No |
| #223 | b82f76cc | 1 | Text a player reads: counts of one and the line while away | No |
| #228 | d31147ac | 8 | Core: the standing-place rules move into the core, behind ports | By its own pull request |
| #230 | 2e0e3339 | 12 | Core: arrival, the join lines, the kept place, the pose and the body's presence | Yes |
| #246 | 7ecc8950 | 1 | Mod: the adapters behind the core's ports, a play start, and their checks | Yes |
| #254 | e8365e39 | 1 | Mod: a companion's body enters a level only when the mod added it | Yes |
| #256 | aaf8df55 | 2 | Mod: a companion for each player who joins the play start, and their leave | Yes |
| #261 | aef232d5 | 2 | Core: the play start's session in the core, with unit tests | Yes |
| #266 | 011cb3db | 2 | Core: the session keeps where a companion stood, for a rejoin | Yes |
| #290 | c317dd04 | 2 | Presence slows remaking a body read as gone | No |
| #273 | daf0799b | 2 | Core: the session takes its companions' name and line prefix as values | No |
| #291 | 033dc2c9 | 3 | The session keeps a companion whose tick throws, and tells the owner | No |
| #284 | 9ca22074 | 1 | The mod refuses a summon of a tagged mannequin before it runs | No |
| #295 | fc236679 | 1 | Paper: a tagged mannequin enters only if the plugin made it | No |
| #298 | 0c2bb10e | 1 | The mod uses the core's HeldBodies, and its own copy goes | Yes |
| #299 | 9c88dffe | 1 | Paper refuses a summon of a tagged mannequin before it runs | No |
| #300 | 10c2733f | 4 | A join that finds the companion still there keeps them | No |
| #301 | f460b06d | 8 | The core's session takes its companions and listener from its platform | Yes |
| #303 | 1119737d | 10 | A second login keeps the companion, for up to 120 seconds | No |
| #304 | 74e5c65a | 1 | An error halfway through a pick-up or smelting no longer doubles or loses an item | No |
| #305 | 8557d974 | 1 | Paper: a part of the companion's tick that throws no longer stops the rest | No |
| #306 | 3bc52477 | 1 | Stop an errand that keeps failing, and tell its owner | No |
| #307 | e785d475 | 1 | Ranger wears the iron kit on NeoForge | Yes |
| #309 | 66a98c19 | 1 | An error in a meal gives nothing twice, and a meal that keeps failing rests | No |
| #310 | 2f45222a | 5 | A companion that keeps failing gets a new body where they stand | No |
| #311 | adf20e98 | 2 | NeoForge: a new body for a companion whose tick keeps failing | Yes |
| #312 | ae141549 | 12 | Replace a companion that cannot recover, and hand everything over | No |
| #315 | 3a04edfb | 1 | Keep a decision-log line from an interrupted thread | No |
| #401 | 320eab24 | 3 | Doors and gates, 1 of 4: when to open and when to close, in the core | Yes |
| #395 | ff4b1dca | 7 | Integration: 23 reviewed pull requests, compared with the tree that was tested | No |
| #409 | 82855e73 | 1 | Doors: a companion closes a door its owner left open | No |
| #408 | 24f92060 | 13 | Next thirteen: terrain port, steps, doors, beds and a craft line, joined and run together | Yes |
| #414 | ed66bb4a | 3 | Ask about a far home once in 20 ticks while a return waits | No |
| #423 | c3fbff25 | 4 | After a death away from home, a companion comes back beside its owner | No |
| #427 | eb292d4e | 1 | Push a companion's body only if it was ticked since the last push | No |
| #425 | 6eeda5ac | 9 | Night: a companion goes to a free bed within 30 blocks, or stands guard | No |
| #424 | 0c7b289f | 14 | The AI app closed mid-play: keep the last order for 200 seconds from its last contact, then leave | No |
| #433 | 89df1b6b | 2 | A return whose new body stands is over and bound to it, whatever its health or dressing throws | No |
| #437 | 9d11d638 | 11 | Put away: a companion that left for silence also comes back when its AI app talks again | No |
| #436 | 22441109 | 5 | Companion fresh keeps the pack and gives no new kit | No |
| #440 | 599f4dbe | 5 | The companion record's form | No |
| #443 | b1a66160 | 4 | One way to make a body for every return | No |
| #462 | 6051bd12 | 1 | One search a tick at night | No |
| #463 | 5f899630 | 2 | Remember the answers within one search | No |
| #472 | 1f6a2f9e | 1 | A walk's time counts only the ticks in which the companion's body moves on | No |
| #474 | 37495a88 | 1 | A check that a body gets across a low wall in the row below its feet | No |
| #445 | ea07c93c | 1 | Kit command keeps what the companion wears and holds | No |
| #448 | 3ab69710 | 5 | A body whose removal failed outlives the log-out: taken out before another is made | No |
| #452 | e82dafa2 | 5 | Item moves in one piece: a home first, then the old place | No |
| #451 | 035454a5 | 5 | Fixes #201: crafting and smelting lines name items as the game shows them | No |
| #446 | f73bd474 | 7 | The record's shadow: step 3 of the fix for #434 | No |
| #477 | 3d903512 | 3 | Core: one clock port for everything Loop counts | No |
| #479 | 1ec17259 | 3 | Search turns: five a tick, in the order of asking | No |
| #481 | 391b9b42 | 2 | Failed removal: no old place, no standing replacement body | No |
| #482 | aef2d7ed | 34 | Step 4: the companion's pack is stored in its owner's player file (behind an option) | No |
| #489 | cd4428e9 | 3 | An item no record can hold, while items are in doubt: a warning and a written limit (LIM-20) | No |
| #491 | 7011ff6b | 2 | An item in the pack that can't be read is told to the owner and the log | No |
| #496 | 3eab6467 | 4 | The checks whose companions throw run over the live record; the record is written also after a throw | No |
| #498 | b9a24cf5 | 6 | Step 4, slice 9: a companion keeps their pack over a log-out and a stop | No |
| #503 | ef1e9f49 | 5 | A sprinting companion moves like a sprinting player | No |
| #501 | 9037386f | 3 | Request screen only when near, like a chest | No |
| #510 | 51268180 | 12 | The Paper plugin starts as a normal plugin | No |
| #512 | 5c8412f1 | 2 | A companion uses a furnace only where its owner may | No |
| #513 | b2d20209 | 3 | A companion cuts, harvests and plants only where its owner may | No |
| #514 | 14dab612 | 1 | A companion picks up items only where its owner may | No |
| #515 | 949ebda8 | 1 | Small fixes of 2026-12-30: after the last refusal, the replant line, two tests | No |
| #516 | bc870489 | 2 | Issue 511: a companion sleeps only in a bed its owner may use | No |
| #519 | 8d69c678 | 7 | Say it when the server refuses the companion's body, and try again calmly | No |
| #520 | 930f2a5c | 1 | Remove the leftover staging file of the rights record, and a note on missed oaks | No |
| #534 | f41e9cae | 2 | Companions keep the game's own limits for their owner: spawn protection and game mode | No |
| #535 | d1161884 | 9 | Companions open doors and fence gates on their way, and close them | No |
| #537 | a53547b3 | 8 | The companion follows its owner on NeoForge | Yes |
| #539 | 826c225f | 1 | The companion keeps up on NeoForge, in water and at a run | Yes |
| #540 | 7a738df8 | 3 | The companion opens doors and gates on NeoForge | Yes |
| #542 | 75ec1ea3 | 8 | The companion comes back after a death on NeoForge | Yes |
| #544 | 9300b119 | 8 | The fight on NeoForge: the companion fights, is hunted, raises its shield and is hurt by cubes | Yes |
| #547 | b30cc391 | 18 | feat(neoforge): the companion has a pack, gets hungry and eats, and both are stored with it | Yes |
| #548 | a870451d | 2 | NeoForge: /companion follow and hold; dispenser armour goes into the pack | Yes |

Another 63 changes touched the plugin's own sources or its checks and not the core. Four of them are compared: #242,
#252, #302 and #308. The others are not, among them #240, a part of S0.4.1, which changed checks, and comments in one
class of the plugin.

## Each change

Every file is named. Paths leave off `dev/hallonia/spike/` and `.class`. Inner classes stand behind their outer class:
"`X` and `$A`" is `X` with `X$A`; "`X` only `$A`" is `X$A` alone, `X` itself not being gone, added or different.

### #216: eb01c87c to 63a4147b

Jar `hallonia-body-spike.jar`, 642 files before, 643 after. Gone 0, added 1, differs 2.

```
added   paper/UnloadedChunkCheck
differs paper/Checks
differs plugin.yml (version stamp only)
```

Why: one new check class UnloadedChunkCheck (new source); Checks.class registers it; plugin.yml differs in the
version stamp alone (0.0.1+eb01c87 vs 0.0.1+63a4147). Criterion 2 MET.

### #230: d31147ac to 2e0e3339

Jar `hallonia-body-spike.jar`, 669 files before, 679 after. Gone 8, added 18, differs 40.

```
gone    paper/Arrival and $1 $Attempt
gone    paper/BodyPresence and $1 $BodyChanges
gone    paper/DemoMode only $Kept
gone    paper/Posture
added   core/Arrival and $1 $Attempt
added   core/BodyLife
added   core/BodyMaker
added   core/BodyPose
added   core/BodyPresence and $1 $BodyChanges $DeathReturn
added   core/BodyState
added   core/JoinLines
added   core/JoinRule only $Kept
added   core/Pose
added   core/Posture
added   paper/HomeArrival
added   paper/MannequinBody
added   paper/MannequinMaker
differs core/Ground
differs core/JoinRule and $Aim $Place
differs core/Owner
differs paper/Appearance
differs paper/ArrivalChecks and $BodyTakenOutWithoutBeingKilled $ComeBesideAnUnloadedChunk $ComeIntoDeepWater
            $ComeNotUnderAFloodedRoof $ComeWhileDeadKeepsTheReturnNotice $FacingAWall $FreshFacesItsOwner
            $HoveringOwner $InsideAFenceSeenFromAbove $JoinsOnGroundUnderHoveringOwner $PackTidiedWithNoBody
            $ReturnsAtRespawnPointAndWalks $ReturnsOnGroundAfterKill $UnloadedBodyWaitsWhereItStood
            $WaitingNamesTheBedItTries $WaitsForGround
differs paper/CompanionCommand and $1
differs paper/CompanionOrders and $1 $WhenRefused$1 $WhenRefused$2 $WhenRefused
differs paper/DemoCompanion and $1 $BodyChangesHere
differs paper/DemoMode
differs paper/Owner
differs paper/Respawn and $1
differs paper/Workload
differs paper/WorldGround
differs plugin.yml (version stamp only)
```

Why: arrival and body presence move from paper to core (Arrival, BodyPresence, Posture gone from paper, added
in core; new BodyLife, BodyMaker, BodyPose, BodyState, JoinLines, Pose, HomeArrival, MannequinBody/Maker);
Ground, JoinRule, Owner changed; plugin.yml version stamp only. paper/Workload.class differs with no
Workload.java change: javap -c shows identical bytecode; only the constant pool differs (`owner::tell` names core.Owner
where it named paper.Owner). Explained.

### #242: 7656d709 to 3adf5d8b

Jar `hallonia-body-spike.jar`, 704 files before, 704 after. Gone 0, added 0, differs 4.

```
differs paper/Arena
differs paper/BlockTerrain
differs paper/UnloadedChunkCheck
differs plugin.yml (version stamp only)
```

Why: the mod's terrain reads what Paper's reads: Arena, BlockTerrain and UnloadedChunkCheck changed in the
Paper plugin's diff; the mod and check changes are not in the Paper jar.

### #246: 460afa39 to 7ecc8950

Jar `hallonia-body-spike.jar`, 704 files before, 704 after. Gone 0, added 0, differs 13.

```
differs core/BodyPresence
differs paper/BlockTerrain
differs paper/CompanionBody
differs paper/Companions
differs paper/LoadedColumn
differs paper/Locations
differs paper/MannequinBody
differs paper/MannequinMaker
differs paper/PlayerOwner
differs paper/Skins
differs paper/Tree
differs paper/WorldGround
differs plugin.yml (version stamp only)
```

Why: the mod's adapters behind the core's ports: core BodyPresence changed, and BlockTerrain, CompanionBody,
Companions, LoadedColumn, Locations, MannequinBody, MannequinMaker, PlayerOwner, Skins, Tree and WorldGround
changed in the Paper plugin's diff.

### #252: bccf3d78 to 73eaf5c9

Jar `hallonia-body-spike.jar`, 704 files before, 707 after. Gone 0, added 3, differs 2.

```
added   paper/BodyMadeAsItsChunkBecomesFullCheck and $DoNothingChanges $DoNothingDeathReturn
differs paper/Checks
differs plugin.yml (version stamp only)
```

Why: the new check BodyMadeAsItsChunkBecomesFullCheck (new source, three classes) and Checks, which registers
it.

### #254: 73eaf5c9 to e8365e39

Jar `hallonia-body-spike.jar`, 707 files before, 707 after. Gone 0, added 0, differs 3.

```
differs core/BodyPresence
differs paper/CompanionBody
differs plugin.yml (version stamp only)
```

Why: core BodyPresence and Paper's CompanionBody changed in the diff; the rest of the diff is the mod.

### #256: 3c1ac470 to aaf8df55

Jar `hallonia-body-spike.jar`, 707 files before, 707 after. Gone 0, added 0, differs 5.

```
differs core/JoinLines
differs paper/DemoMode
differs paper/Respawn and $1
differs plugin.yml (version stamp only)
```

Why: core JoinLines and Paper's DemoMode and Respawn changed in the diff; the rest is the mod.

### #261: aaf8df55 to aef232d5

Jar `hallonia-body-spike.jar`, 707 files before, 711 after. Gone 0, added 4, differs 1.

```
added   core/CompanionSession
added   core/SessionCompanion and $NoBodyChanges $NoDeathReturn
differs plugin.yml (version stamp only)
```

Why: the merge adds CompanionSession and SessionCompanion (+ two inner classes) to the core (new sources);
plugin.yml version stamp only. No class of the Paper plugin changed.

### #266: 34427550 to 011cb3db

Jar `hallonia-body-spike.jar`, 711 files before, 711 after. Gone 0, added 0, differs 5.

```
differs core/CompanionSession
differs core/SessionCompanion and $NoBodyChanges $NoDeathReturn
differs plugin.yml (version stamp only)
```

Why: core CompanionSession and SessionCompanion changed in the diff. No Paper plugin source changed: the jar
differs only in core classes.

### #298: f636a13b to 0c2bb10e

Jar `hallonia-body-spike.jar`, 733 files before, 733 after. Gone 0, added 0, differs 2.

```
differs core/HeldBodies
differs plugin.yml (version stamp only)
```

Why: the mod's uses of core-held bodies: core HeldBodies changed; the 15 mod files (body-neoforge) are not in
the Paper jar. Nothing added or gone.

### #301: 10c2733f to f460b06d

Jar `hallonia-body-spike.jar`, 740 files before, 749 after. Gone 0, added 9, differs 6.

```
added   core/CompanionSession only $Seated
added   core/MemberMaker
added   core/SessionListener and $1 $Ended $Made
added   core/SessionLog
added   core/SessionMember
added   core/SessionWords
differs core/CompanionSession
differs core/OwnerSeat
differs core/SessionCompanion and $NoBodyChanges $NoDeathReturn
differs plugin.yml (version stamp only)
```

Why: session ports: core adds SessionListener, SessionMember, SessionLog, SessionWords, MemberMaker and
changes CompanionSession, OwnerSeat, SessionCompanion (all in the diff's core/src). The Paper plugin sources
did not change.

### #302: f460b06d to 40583c12

Jar `hallonia-body-spike.jar`, 749 files before, 764 after. Gone 0, added 15, differs 10.

```
added   paper/DemoMode only $1 $2 $3
added   paper/PassingOwner
added   paper/SeatedOwner
added   paper/SessionTroubleChecks and $Fault $JoinThatThrows $LeaveThatThrows $SecondJoin $StopWithOneThatThrows
            $TickThatThrows $Trouble$1 $Trouble$2 $Trouble
differs paper/Checks
differs paper/DemoCompanion and $1 $BodyChangesHere
differs paper/DemoMode
differs paper/RecordingOwner and $Recorded
differs paper/ScriptedCompanionCheck
differs paper/StandInPlayer
differs plugin.yml (version stamp only)
```

Why: Paper onto the core session: 11 body-paper files changed (DemoMode, DemoCompanion, Checks,
RecordingOwner, StandInPlayer; new PassingOwner, SeatedOwner, SessionTroubleChecks). No core source changed.

### #307: 3bc52477 to e785d475

Jar `hallonia-body-spike.jar`, 781 files before, 781 after. Gone 1, added 1, differs 6.

```
gone    core/SessionCompanion only $NoBodyChanges
added   core/SessionCompanion only $PlatformBodyChanges
differs core/SessionCompanion and $NoDeathReturn
differs paper/CompanionPack and $GaugeReading $Worn
differs plugin.yml (version stamp only)
```

Why: core SessionCompanion changed: its inner NoBodyChanges became PlatformBodyChanges (one gone, one added),
and Paper's CompanionPack changed in the diff.

### #308: e785d475 to b1b87ae5

Jar `hallonia-body-spike.jar`, 781 files before, 781 after. Gone 0, added 0, differs 3.

```
differs paper/SpikeRun and $Slot
differs plugin.yml (version stamp only)
```

Why: Paper's SpikeRun changed in the diff; the rest of the change is a mod check.

### #311: 2f45222a to adf20e98

Jar `hallonia-body-spike.jar`, 793 files before, 794 after. Gone 1, added 2, differs 15.

```
gone    paper/DemoCompanion only $2
added   core/BodyReset and $1
differs core/SessionCompanion and $NoDeathReturn $PlatformBodyChanges
differs paper/DemoCompanion and $1 $BodyChangesHere
differs paper/TickPartsChecks and $EarlyPartThatThrows $ErrandThatKeepsThrowing $ErrandThatThrows $NewBodyCheck
            $PartThatKeepsThrowingGetsANewBody $PartThatThrowsAfterItsNewBody $StagedErrand
differs plugin.yml (version stamp only)
```

Why: BodyReset (new source) added to core; SessionCompanion, DemoCompanion, TickPartsChecks changed in the
diff (DemoCompanion$2 anonymous class gone, $BodyChangesHere/$1 reshaped); plugin.yml version stamp only.

### #401: de80150c to 320eab24

Jar `hallonia-body-spike.jar`, 808 files before, 815 after. Gone 0, added 7, differs 1.

```
added   core/Doors and $Place $Space
added   core/DoorsOnTheWay
added   core/OpenedDoors and $Companion $Entry
differs plugin.yml (version stamp only)
```

Why: door rules into the core: 6 core files, Doors, DoorsOnTheWay, OpenedDoors added. Touches no Paper plugin
source and no mod source; the jar gains only core classes.

### #408: 82855e73 to 24f92060

Jar `hallonia-body-spike.jar`, 836 files before, 888 after. Gone 6, added 58, differs 197.

```
gone    paper/ReachablePlace
gone    paper/Sleep only $Spot
gone    paper/WayRound and $Leg $Mode $Stride
added   core/BedMark
added   core/BedMarks
added   core/BedSide
added   core/MarkedBeds
added   core/ReachablePlace
added   core/WalkingBody
added   core/WayRound and $Leg $Mode $Stride
added   core/WorkLines
added   paper/BedAsItsChunkGoesAndComes
added   paper/BedMarkChecks and $AsleepAsItsAreaGoes $CalledWhileAsleep $LeftByAStop $LeftByAStopSeenAtTheStart
            $RecordFromAnotherChunk $RemovedWhileItsAreaIsAway $ReplacedAndSleptIn $SecondBedWhileTheFirstIsAway
added   paper/BedMarkUpkeep
added   paper/FollowSteering only $OnFoot
added   paper/Sleep only $LyingDown $Place $Walk
added   paper/SleepPlaceChecks and $AfterFollowingWithNoWay $BedTakenAndNoFloor $EndsItsMeal $FightReopensNothing
            $FromTheNextCell $NewBodyStartsAfresh $NoWayAtAll $NotABedClosesNothing $NotInWater $WalksRoundToABed
            $WayRoundLeavesTheLeash
added   paper/SleepScene and $Scene
added   paper/SleepWalkChecks and $BedBrokenUnderIt $BedTakenOnTheWay $ErrandNotPutDown $FloorFilledInTheMove
            $FloorFilledOnTheWay $FromTheWrongFloor $GivesTheBedBackWhenItsAreaUnloads $GravityThatThrows
            $MoveBackRefused $MoveComesToNothing $NoWayToTheBed $WalksTheWholeWay
added   paper/TakenOnAnnouncement
added   paper/TriageChecks only $FollowMidPlot $OwnerMovesBeforeTheTakeUp
added   paper/WayTerrainRuleChecks only $ClosedDoorBesideTheWay
added   paper/WorldBeds
differs core/CompanionEvents and $Row
differs core/Terrain
differs core/Triage and $Decision $JobInHand $Row
differs core/loop/LoopSettings
differs paper/AiOrderChecks only $AiOrderOutcomesNamed $AiOrderRefusalsTellNothing $AiOrderSameAsTyped
            $AiOrderToACompanionNotArrived $AiPlayCheck $AskReachesTheWaitingAi $AskWithNoAiAttached
            $AskWithTheLoopOff $FirstHandOffsRefused $HalfDone $NoChangeAnswers $OrderWhileDeadInReturn $OwnLoop
            $OwnerSettingNamesOne $RequestScreenAfterAReload $RequestScreenOrderAsTyped $StagedLoop
            $TwoPlayersAndNoOwnerSetting $TwoPlayersAndNoOwnerSettingAfterServerBusy $TypedComeWhileDeadKeepsRequest
            $TypedHoldWhileTheAiWaits$TwentyTicksOn $TypedHoldWhileTheAiWaits
            $TypedOrderDropsRequestAndStalesAiOrder $TypedWordThatComesToNothingKeepsRequest
differs paper/Arena
differs paper/BlockTerrain
differs paper/BodyMadeAsItsChunkBecomesFullCheck and $DoNothingChanges $DoNothingDeathReturn
differs paper/Checks
differs paper/CompanionMaker
differs paper/CompanionOrders and $1 $WhenRefused$1 $WhenRefused$2 $WhenRefused
differs paper/CraftChecks and $Crafts $FuelOrder $FullPackAfterCraftAndSmelt $NoWayToTheWorkplaces
            $NothingToSmeltThenFuelAlreadyIn $RequestChoiceOffTheList $RequestHandOverNeedsRoom $RequestListRules
            $RequestMenuContents $Smelts $TwoErrands
differs paper/CraftErrand and $1 $Ending
differs paper/CurrentErrand
differs paper/DecisionLogChecks only $LineCostOnTheMainThread $LoopOffMakesNoFolder $RequestAnsweredByAnOrder
differs paper/DemoChecks and $DeadBodyDoesNoWork$WorkWatch $DeadBodyDoesNoWork $DemoWithStandInPlayer
            $ErrandRuns$Counting $ErrandRuns $Fight $HoldStaysAwake $JoinCommandsQuit $JoinsAfterTheKeptPlaceExpired
            $KeptPlaceMinutesOneAt59And60Seconds $KeptPlaceMinutesZeroFromTheFileReachesTheJoin $MadeFresh$1
            $MadeFresh$Chores $MadeFresh $MobWakesIt $OneThrowsOthersTick $OperatorsOnLocalServerOnly
            $PoseFollowsOwner $RightClickOpensScreens $RightTakenBackAfterAHardStop $SafeReturn
            $SearchReadsNoUnloadedChunkAndLoadsNone $SleepsWithOwner $WalksToAMobThatWalksIn
differs paper/DemoCompanion and $1 $BodyChangesHere
differs paper/DemoMode and $1 $2 $3 $4
differs paper/Errand and $PartDone
differs paper/FollowSteering and $Pace
differs paper/GatherChecks only $StraightWayReadsNoUnloadedChunk
differs paper/GatherCommand
differs paper/GatherWood and $1 $Step $Stop
differs paper/HarvestCrops and $1 $Step $Stop
differs paper/HeldArea
differs paper/HungerChecks only $Command $CommandRefuses $MealCutShort $MealEndsWhenDressed
differs paper/LoadedColumn
differs paper/Locations
differs paper/LoopChecks only $ClockRunsWithTheLoop $ClockTaskRunsToATimerEvent$Reply $ClockTaskRunsToATimerEvent
            $EndpointOnLoopbackOnly $EndpointRefusesForeignOriginAndHost $OffOpensNoPort $PortTakenServerRunsOn
            $SettingOutOfRangeLogged $StartAttemptCheck $WaitEndsWhenOwnerQuits
differs paper/NoWayNotice
differs paper/PluginRuleChecks only $SleepSpot
differs paper/PresenceSlowsRemakingCheck and $DoNothingChanges $DoNothingDeathReturn $ReadAsGone
differs paper/SavedBodyChecks and $CompanionStays $LoadedAgain $RemovedAndLogged
differs paper/ScriptedCompanionCheck
differs paper/SessionTroubleChecks only $Trouble
differs paper/Sleep and $1
differs paper/SmeltErrand and $1 $Ending
differs paper/SpikePlugin
differs paper/SpikeRun and $Slot
differs paper/TargetingChecks only $HuntGoal $PiglinAngryAt $SetTargetOnly $WardenAnger
differs paper/TreeDrops
differs paper/TriageChecks and $Chore $CropsOrderMidTree $DropNamesTheTree $FollowMidTree $NinthJobRefused
            $OwnerFarDropsTheNextErrand $OwnerFarMidPlotBacklogFull $OwnerFarMidTreeBacklogFull
            $OwnerFarWithBacklogFull $OwnerWalksOffMidTree $ScheduleWithTidyJob $WaitsOutOfRange
differs paper/TriageLines
differs paper/UnloadedChunkCheck
differs paper/WayRoundChecks and $ClosingInLeavesTheWayRound $DownASlabDropUnhurt $DownTwoDropsOnAWayRound
            $FenceLineOnABaseAtASlant $Following $NoWayWaits $OpenGateNotClosed $OpenGroundSameWalk
            $OwnerMovesOnTheWay $PutInAFenceCell $RoundFencedYard $RoundLowWallYard $RoundTrapdoorYard
            $SearchesLessOftenWithNoWay $SearchesSoonAfterItsOwnerCameClose $StillJumpsAStep
differs paper/WayTerrainRuleChecks and $ClosedDoorIsAWall $ClosedGateStops $FloatsAtAWaterSurface $InTheWayOfAFall
            $KeepsOutOfHarm $NoFloorUnderTheWorldsBottom $RoomAboveAFloor $TerrainAnswers
differs paper/Workload and $1 $TakenUp
differs plugin.yml (version stamp only)
```

Why: way round (WayRound, ReachablePlace), bed marks and WalkingBody move to core or are new (BedMark*, MarkedBeds,
WorkLines); paper gets BedMarkChecks and BedAsItsChunkGoesAndComes; Terrain gets a question (hasRoomFrom).
GatherChecks$StraightWayReadsNoUnloadedChunk differs with source unchanged: javap -c shows only the argument type
BlockTerrain to core.Terrain in two TreeDrops.isSolidButForLeaves calls (TreeDrops changed in the diff). Explained.

### #537: 34d54d66 to a53547b3

Jar `hallonia.jar`, 627 files before, 631 after. Gone 4, added 8, differs 21.

```
gone    core/SessionCompanion only $PlatformBodyChanges
gone    paper/companion/NoWayNotice
gone    paper/companion/Stance only $Order
gone    paper/world/FollowSteering only $Pace
added   core/Aim
added   core/NoWayNotice
added   core/SessionCompanion only $BodyChangesHere
added   core/Stance and $Order
added   core/SteeredBody
added   core/Steering and $Pace
differs core/SessionCompanion and $1 $NoDeathReturn
differs core/WayRound and $1 $Heading $Leg $Mode $Stride
differs paper/CompanionOrders
differs paper/CompanionPlugin
differs paper/CompanionSnapshot
differs paper/DemoCompanion and $BodyChangesHere
differs paper/companion/Stance
differs paper/owner/ProtectedPlaces and $BreakAnswer $PlantAnswer
differs paper/world/FollowSteering and $OnFoot
differs plugin.yml (version stamp only)
```

Why: the steering, the order and the notice move to the core (Steering, Aim, SteeredBody, Stance, NoWayNotice). Paper
keeps its own FollowSteering and Stance as thin adapters over them. SessionCompanion changed. CompanionOrders and
CompanionSnapshot differ with source unchanged: javap -c shows only Stance$Order's package (paper.companion to core).
Explained.

### #539: a53547b3 to 826c225f

Jar `hallonia.jar`, 631 files before, 631 after. Gone 0, added 0, differs 2.

```
differs core/GaitPhysics
differs plugin.yml (version stamp only)
```

Why: core GaitPhysics changed (2 core files in the diff); the one Paper file changed is not in the compiled
classes that differ beyond it; no other class differs. Mostly mod (body-neoforge) work.

### #540: 9ad0efdc to 7a738df8

Jar `hallonia.jar`, 631 files before, 635 after. Gone 0, added 4, differs 13.

```
added   core/AskedDoor and $Now
added   core/ServerDoors
added   paper/world/WorldDoors only $Asked
differs core/SessionCompanion and $1 $BodyChangesHere $NoDeathReturn
differs paper/owner/GameLimits and $1
differs paper/player/AskedPlaces
differs paper/world/BlockTerrain
differs paper/world/CompanionDoors
differs paper/world/FollowSteering
differs paper/world/HandDoor
differs paper/world/WorldDoors
differs plugin.yml (version stamp only)
```

Why: doors: AskedDoor and ServerDoors added to core, WorldDoors$Asked added in paper; HandDoor,
CompanionDoors, BlockTerrain, FollowSteering, GameLimits, AskedPlaces changed in the diff.

### #542: 7a738df8 to 75ec1ea3

Jar `hallonia.jar`, 635 files before, 636 after. Gone 7, added 8, differs 10.

```
gone    core/SessionCompanion only $NoDeathReturn
gone    paper/home/Home
gone    paper/home/HomeArrival
gone    paper/home/Respawn and $1
gone    paper/home/ReturnPlace and $Place
added   core/Home
added   core/HomeArrival
added   core/Respawn and $1
added   core/ReturnPlace and $Place
added   core/ReturnWorld
added   paper/home/WorldReturn
differs core/SessionCompanion and $1 $BodyChangesHere
differs paper/DemoCompanion and $1 $BodyChangesHere $Threat
differs paper/owner/RespawnPoint
differs paper/player/PlayerOwner
differs plugin.yml (version stamp only)
```

Why: home/return: Home, HomeArrival, Respawn, ReturnPlace move from paper/home to core, ReturnWorld added,
WorldReturn added in paper; SessionCompanion$NoDeathReturn gone (its source was changed in the diff);
RespawnPoint, PlayerOwner changed.

### #544: 75ec1ea3 to 9300b119

Jar `hallonia.jar`, 636 files before, 644 after. Gone 0, added 8, differs 11.

```
added   core/CubeTouch
added   core/Fight
added   core/FightingBody and $1
added   core/Foe
added   core/SessionListeners
added   paper/fight/FightingMannequin
added   paper/fight/MobFoe
differs core/SessionCompanion and $1 $BodyChangesHere
differs core/Stance
differs paper/body/MobHunting
differs paper/companion/Stance
differs paper/fight/CubeMobTouch
differs paper/fight/Fight
differs paper/fight/ShieldArm
differs paper/work/WorkArea
differs plugin.yml (version stamp only)
```

Why: fighting: Fight, FightingBody, Foe, CubeTouch, SessionListeners added in core; FightingMannequin, MobFoe
added in paper/fight; Stance, MobHunting, ShieldArm, CubeMobTouch, WorkArea changed in the diff.

### #547: 9275e361 to b30cc391

Jar `hallonia.jar`, 644 files before, 668 after. Gone 1, added 25, differs 25.

```
gone    paper/PackDoor only $1
added   core/Carried and $1
added   core/Eater
added   core/EatingBody
added   core/Feeding and $1
added   core/Foods
added   core/HealthWatch
added   core/HungerGauge
added   core/HungerUpkeep and $1
added   core/HungryBody
added   core/KeptCondition
added   core/Larder
added   core/Meal
added   core/Nourishment
added   core/OwnersHands
added   core/PackDoorLines and $1
added   core/PackRules and $Worn
added   paper/companion/HungerUpkeep only $HungryMannequin
added   paper/pack/Meal only $GameFoods $MannequinEater $PackLarder
differs core/BodyPresence
differs core/SessionCompanion and $1 $BodyChangesHere
differs paper/DemoCompanion and $BodyChangesHere $Threat
differs paper/PackDoor
differs paper/PackScreens
differs paper/PlayerRecord and $Items $Store
differs paper/companion/HealthWatch
differs paper/companion/HungerUpkeep and $1
differs paper/home/WorldReturn
differs paper/items/ItemBytes
differs paper/pack/CompanionPack and $Door$Move $GaugeReading $Moved $Where $Worn
differs paper/pack/Meal
differs plugin.yml (version stamp only)
```

Why: hunger/food: 21 core classes added (Larder, Meal, Foods, Eater, HungerUpkeep, ...) and 4 in paper, the inner
classes of its Meal and HungerUpkeep that answer the ports; PackDoor$1 gone (PackDoor.java changed); pack and record
classes changed in the diff.

### #548: b30cc391 to a870451d

Jar `hallonia.jar`, 668 files before, 669 after. Gone 0, added 1, differs 13.

```
added   paper/DispensedArmour
differs core/BodyPresence
differs core/SessionCompanion and $1 $BodyChangesHere
differs paper/CompanionCommand and $1
differs paper/CompanionRoster
differs paper/DemoCompanion and $1 $BodyChangesHere $Threat
differs paper/DemoMode
differs plugin.yml (version stamp only)
```

Why: DispensedArmour added in paper (new source); CompanionCommand, CompanionRoster, DemoCompanion, DemoMode,
BodyPresence, SessionCompanion changed in the diff.

## What this does not show

It names which files of the jar differ, not that behaviour is the same. Two classes with equal bytes behave the same,
but a differing class may or may not behave differently, and the comparison cannot say. Behaviour is covered by the
unit tests and the server checks, not by this page. The comparison also reads file names: a class renamed and
changed in one change appears as gone and added. Nothing here says anything about the mod's jar.
