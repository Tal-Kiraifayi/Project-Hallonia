# Architecture of the companion

Describes main at 1d2a770.

Recounted or corrected at `5f3a103b` on 2026-12-25 (known-issues row L-D): the Java file counts and packages in the
module table, which paper types are public, and which ports live in core; the suite figures in section 2.3 were dated to
the stamp, not recounted. Nothing else was re-read for that change. A static review of the whole document against the
code at `a47877dd`, also on 2026-12-25, then corrected statements in sections 2.1, 2.2, 2.3, 2.7, 2.9, 2.10, 2.11, 3 and
4 (contracts, references between classes, and counts of registered checks and tagged lines). It ran nothing and did not
check every figure or historical statement, so the stamp above stays.

## Purpose

This page shows how the companion is built today. It gives the modules, the class hierarchies and the links between
classes, one feature area at a time. A new contributor can find the classes behind a feature, see how they fit together
and open the code.

It is a description. It does not judge the design. It covers the spikes only: the Paper plugin (`spikes/body-paper`) and
the NeoForge mod (`spikes/body-neoforge`). Nothing here is the finished product.

Status labels used by the project: Confirmed, Proposed, Verified, Tested, Open, Hypothesis. Everything here describes
code that is on main. Where a feature area says Tested or Seen in a client, it gives the status of the behaviours it
describes.

Related reading: [README](../README.md), [Paper spike README](../spikes/body-paper/README.md), [V1 companion
proposal](v1-companion-proposal.md), [decision 0001](decisions/0001-core-module-now-port-types-later.md), [decision
0002](decisions/0002-check-harness-copied-in-both-spikes.md).

### How to read the diagrams

Every arrow is backed by a line in a source file. Each diagram has one sentence under it that says what to notice.

| Arrow | Means |
|---|---|
| `A <\|-- B` | B extends A |
| `A <\|.. B` | B implements A |
| `A *-- B` | A creates B and holds it in a field |
| `A o-- B` | A holds B (or a collection of B) in a field |
| `A --> B` | A holds a reference to B that it was given |
| `A ..> B` | A calls B or creates a B (dependency) |

Method lists are short on purpose. They show the key methods, not all of them.

## 1. Module map

```mermaid
flowchart LR
    paperapi["Paper API (compileOnly)"]
    neoapi["NeoForge and Minecraft (ModDevGradle)"]
    core["core: rules with no game class"]
    paper["paper main: adapter and demo"]
    headless["paper headless: checks and plugin entry point"]
    neo["NeoForge spike: mod and checks"]
    paperapi --> paper
    core -->|"included build, dev.hallonia:core"| paper
    paper -->|"compiled against main output"| headless
    core -.->|"seen through main compile classpath"| headless
    neoapi --> neo
    core -->|"included build, dev.hallonia:core, and jar-in-jar"| neo
```

The core is a build of its own in `core/` that both platform builds include ([the shared core
story](shared-core-story.md), section 3). The NeoForge spike's adapters answer the core's `Owner`, `Ground` and body
ports, `ReturnWorld` for the return after a death, and `Foe` and `FightingBody` for the fight (`LevelFoe`,
`MannequinFighter`; `PlayerOwner`, `LevelGround`, `MannequinBody`, `MannequinMaker`,
`LevelReturn`; the mod's own owner type, `ModOwner`, adds to the core's whether they are dead, their respawn
point and whether an id is theirs),
asked directly by their checks and used by the
play start's session, the core's `CompanionSession` with `SessionCompanion`, which the mod drives in its demo mode
through its handlers (`DemoEvents`): the session's policy is core, held by the core's unit tests
(`CompanionSessionTest`, and `CompanionSessionPortsTest` for its ports: the companion itself, `SessionMember`, made by a
`MemberMaker`, and who is told of one made or ended, `SessionListener`), and the mod's session checks prove it over the
real adapters. The session has two ways out: an ordinary leave (`left`: the companion and its body are taken out, the
place kept) and, for a leave caused by a second login of the same account, `leftForSecondLogin` (#270): the companion
and its body stay, not ticked, for up to the limit it is given (`CompanionSettings.secondLoginWait`, by its clock; 0 is
the rule off and the call an ordinary leave); as the wait begins the companion is paused once (`SessionMember.pause`:
what its body is doing, which no tick ends now, stops, and it keeps everything it has; a throw is logged as a trouble
and it waits all the same; Paper's stops walking and jumping, gives a meal back to the pack, pauses its errand, lowers
the shield and wakes, the mod's session companion stops walking and jumping and has nothing else to stop), the listener is told that
it waits and later that it is back (`SessionListener.waits` and `isBack`, neither is `ended`; Paper's loop game then
lists it as no candidate and gives no snapshot of it, so a queued event stays queued), and a join of the same owner in
time is the still-here join, the next tick carrying on as after any pause; at the limit a tick gives an ordinary leave.
Paper tells the cause from `PlayerKickEvent` (`SecondLoginNotes` in core holds the note); the mod tells it at the logout
event by reading the login connections the server holds (`SecondLoginReader`, the mod's only user of its access
transformer, which opens the login listener's `State` type, `state` and `authenticatedProfile`; the deciding is core's
`SecondLoginWait`, over plain values), and gives the session the limit `CompanionSettings.DEFAULTS.secondLoginWait()`
(its `second-login-cause` note). Beyond those, it uses the core in one place: `CoreRoute` asks the core's way-finding
over `LevelTerrain`, the mod's `Terrain` on the server's blocks, for the server check `core_way_finder_finds_a_route`;
`LevelTerrain` reads every block shape by the rules of the Paper spike's `BlockTerrain` and is held to the same terrain
checks under the same ids (`way_terrain_*`); and `terrain_refuses_an_unloaded_chunk` asks `LevelTerrain` about a chunk
that is not loaded, as the Paper spike's check of the same id asks `BlockTerrain`; the core travels inside the mod jar
as an embedded jar, and the mod's `build` fails without it. The Paper jar holds all three Paper layers (`jar` takes
`headless` output and the core jar's classes).

| Module | Gradle project | Source folder | Package | Java files at `5f3a103b` |
|---|---|---|---|---|
| core | its own build in `core/`, `dev.hallonia:core`, included by both platform builds | [core/src/main](../core/src/main/java/dev/hallonia/spike/core) | `dev.hallonia.spike.core`, with `core.loop` | 133 (90, and 43 in `core.loop`) |
| paper main | `spikes/body-paper` | [src/main](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper) | `dev.hallonia.spike.paper`, with `paper.transport` and, since #502, `paper.settings` and, since the second step of #129, `paper.items` and, since the third, `paper.owner` and, since the fourth, `paper.home` and, since the fifth, `paper.body` and, since the sixth, `paper.pack` and, since the seventh, `paper.world` and, since the eighth, `paper.work` and, since the ninth, `paper.fight` and, since the tenth, `paper.workload` and `paper.companion` and, since the eleventh, `paper.errand` and, since the thirteenth, `paper.player` | 144 files counted with `ls` on 2026-12-31: 38 in the flat package, 3 in `paper.transport`, 2 in `paper.settings`, 4 in `paper.items`, 10 in `paper.owner`, 7 in `paper.home`, 11 in `paper.body`, 6 in `paper.pack`, 11 in `paper.world`, 7 in `paper.work`, 4 in `paper.fight`, 10 in `paper.workload`, 5 in `paper.companion`, 22 in `paper.errand`, 4 in `paper.player` (the figure of 2026-12-29, 111 in the flat package, did not count the classes added since) |
| paper headless | same project, source set `headless` | [src/headless](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper) | `dev.hallonia.spike.paper` | 132 files counted with `ls` on 2026-12-31 |
| NeoForge spike | `spikes/body-neoforge` | [src/main](../spikes/body-neoforge/src/main/java/dev/hallonia/spike) | `dev.hallonia.spike` | 39 |

Build files: [paper](../spikes/body-paper/build.gradle.kts), [core](../core/build.gradle.kts),
[NeoForge](../spikes/body-neoforge/build.gradle.kts).

**Core holds no game classes.** Decision 0001 moved the rules that need no game into their own Gradle project. It is
compiled with nothing on its classpath, so a Bukkit, Paper or Minecraft class in it fails the build. Its tests are plain
unit tests under `core/src/test`. The paper-side port types (`Worker`, `Errand`, and the paper `Owner`, which extends
the core's `Owner`) stay in the paper adapter for now and still use Paper types. That is the dispensation in decision
0001, with its revisit trigger. Core already holds `Ground` and the base `Owner` that the paper one extends, and
`Terrain`, the questions walking and standing ask of the world, in plain numbers. `BlockTerrain` in the paper adapter
answers them from the blocks (see 2.3).

The three Paper layers each compile against the ones before them. Production code cannot reach the checks.

## 2. Feature areas

No two of these packages, the flat one included, may use each other, directly or round a corner:
`spikes/package_circles.py` reads the sources and fails CI on a circle (Acyclic Dependencies Principle).

Class names are the names in the code. The top-level types in the flat paper package are package-private, in main and in
the headless source set alike, except the two start classes, `CompanionPlugin` in main and `SpikePlugin` in the headless
source set; `GsonJson` and `LoopListener`, in `paper.transport`, and `CompanionSettingsFile` and `LoopSettingsFile`, in
`paper.settings`, and `ItemBytes`, `ItemPlaces`, `ItemWords` and `Items`, in `paper.items`, and `Owner`, `RespawnPoint`,
`Locations`, `PassingOwner`, `SeatedOwner`, `RecordingOwner`, `FullPackNotice`, `OwnerLines`, `ProtectedPlaces` and
`GameLimits`, in `paper.owner` (the companion's owner: who and where they are, what they are told, and what they may
do), and `WorldReturn`, `WorldBeds`, `BedMarkUpkeep` and `Sleep`, in `paper.home` (what a return after a death asks of
the server, and where a body sleeps), and
`Companions`, `CompanionBody`, `BodyEntry`, `SavedBodies`, `SummonRefusal`, `HuntCompanionGoal`, `MobHunting`, `Skins`,
`Appearance`, `MannequinBody` and `MannequinMaker`, in `paper.body` (the tag that tells a companion's body from any
other mannequin, and the rules that go with it), and `CompanionPack`, `PackStore`, `GiveToOwner`, `PackHandOver`, `Meal`
and `PackFuel`, in `paper.pack` (the companion's pack: what it holds, hands over and eats from), and `BlockTerrain`,
`WorldGround`, `LoadedColumn`, `Walker`, `FollowSteering`, `Tree`, `Crops`, `Workplaces`, `HandDoor`, `WorldDoors` and
`CompanionDoors`, in `paper.world` (what a body reads of the world around it, how it walks in it; doors), and `Worker`, `Errand`, `ErrandEnding`, `WorkArea`,
`Toolbelt`, `ToolHand` and `Report`, in `paper.work` (what an errand works with, at and how it ends), and `Fight`,
`FightingMannequin`, `MobFoe`, `ShieldArm`, `ShieldRule` and `CubeMobTouch`, in `paper.fight` (how a companion fights and keeps its shield up), and
`Workload`, `WorkView`, `WaitingJob`, `WorkOutcome`, `TriageLines`, `Escalate`, `TableAnswers`, `EscalationRoute` and
`CompanionVoice`, in `paper.workload` (the companion's work: the job in hand, the backlog, the tables' answers and who
is told; `CurrentErrand` stays package-private, as only `Workload` uses it), and `HungerUpkeep`, `HealthWatch`,
`Stance` and `StartingItems`, in `paper.companion` (what the companion keeps up between ticks: hunger,
health, follow or hold, what a new one starts with), and `Approach`, `BlockBreaker`, `GatherStop`,
`Pickup`, `Planting`, `GatherWood`, `HarvestCrops`, `CraftErrand`, `SmeltErrand`, `PackCrafter`, `RecipeBook`,
`TreeDrops`, `Felling` and `PlayerFixtures`, in `paper.errand` (what an errand does on the ground and at the bench:
walking up to a block or a spot, breaking, picking up, planting, felling, harvesting, crafting, smelting, the recipe
book, what was refused and how it stops; `WalkToSpot`, `RefusedWork`, `NearbyDrops`, `TreeHands`, `ThroughLeaves`,
`TreeChoice`, `StopReasons` and `TakenOnAnnouncement` stay package-private, as only `paper.errand` uses them), and
`PlayerOwner` and `AskedPlaces`, in `paper.player` (a real player as the owner, and the questions asked of the other
plugins in the owner's name; `CompanionBreaksBlockEvent` was public before, `RespawnPointKept` stays package-private, as
only `AskedPlaces` uses it), are public too (the first thirteen steps of splitting the flat package, known issue M15).

### 2.1 Companion body, owner and roster

`DemoCompanion` is the companion. It holds the parts (pack, hunger, fight, errand and so on) and runs one `tick()` per
game tick. It knows its owner only as an `Owner`, so the checks can run it with a stand-in. Three parts carry the body.
`BodyPresence` owns the one body: making it, losing it with its area, letting it go when it dies, and taking it out,
with the place and the health kept from an unload and the time away; it answers the companion's presence. A body found
gone with its chunk while the ground still reads that chunk loaded is a suspect loss: up to 16 in a row are remade at
once, and from the 17th the next body waits, 1 second doubling to 20, until a body stays 5 seconds, with one line in the
log when the remaking slows and one when it is at once again; the count and the wait are the core's `RemakeBackoff`
([decision 10](decisions/0010-presence-slows-remaking-a-body-read-as-gone.md)). It is the core's, over the body's ports
`BodyLife` and `BodyState`; each body is made through `BodyMaker`, and what happens while the companion is dead is
passed in as `BodyPresence.DeathReturn` (the core's `Respawn`, over the port `ReturnWorld`; on Paper: `MannequinBody`,
`MannequinMaker` and `WorldReturn`; on the mod `LevelReturn` answers the port). `Appearance` is how the body looks:
skin, pose, swing and dressing. `Stance` is follow or hold, and the walking that carries it out: the core's, to which
Paper's adds the leash a fight keeps to and being put beside the owner. None of the three knows `DemoCompanion`: what a body's coming and going
means for the rest of the companion is passed to `BodyPresence` as `BodyPresence.BodyChanges`, and each body is handed
to `Appearance` and `Stance` when they act on it.
The workload is reached as `companion.workload()`, a `WorkView` that reads it and tells it `resume`, `drop` and
`timePassed`; an order or an errand goes through `DemoCompanion.order` or `schedule`. `CompanionBody` makes the
mannequin. `Companions` tags the body so the rules can tell it from other mannequins. `DemoMode` gives each joining
player one companion and is the `CompanionRoster` the command and the screens ask, both through the core's
`CompanionSession`, which `DemoMode` gives its companions' maker, its words, the join rule, its log and the AI loop as
listener. The session keeps, in memory only, where each owner's companion stood when the owner left and when the owner
left; on each join it asks the core's `JoinRule` where the companion is aimed (the Epic 0 design, decision 38) and hands
the answer, the places to try in order, to the companion's `arrive`. `makeFresh(Player)` on the roster ends a player's
companion, errand and all, and gives them a new one beside them.

A body the world refuses, as when another plugin cancels its spawn, is an answer of its own from `BodyMaker` (empty),
never a loss: [RefusedBody](../core/src/main/java/dev/hallonia/spike/core/RefusedBody.java) tells the log and the owner
once, and the next body waits by the same steps of `RemakeBackoff`, from the first refusal on (HAL-DEF-34).

The known errors that keep a companion away are one table,
[KnownError](../core/src/main/java/dev/hallonia/spike/core/KnownError.java): code, where, cause, what to do, the owner's
sentence and the known-issues row. The log's line, what the AI app is told (`Answers.because`) and the owner's sentence
all come from the row. The closest things there were each hold one part: `Reading.Cause` two codes (the table takes its
codes from there), `JoinLines` the sentences (the table calls them), `ThrownCauses` the fingerprint of a throw with no row
(the table's `unknown` uses it), and `Outcome` the answers to an order. An error's line is a warning in the server's log
on both platforms, and what was thrown goes there as an error with its stack trace: one rule in the core,
[LevelledLog](../core/src/main/java/dev/hallonia/spike/core/LevelledLog.java), given each platform's logger (the warning Tested on Paper in server run 193; on the mod unit tests only). `CompanionSession` tells its listener of a login
that got no companion (`didNotCome`), and that its owner left (`leftWithNobody`).

On Paper the loop's core and its decision log are made in every start, and only the endpoint depends on
`ai-loop.enabled` and the port (`AiLoop.Started`). What happens to a companion goes into the log as one
[LifeEvent](../core/src/main/java/dev/hallonia/spike/core/loop/LifeEvent.java) each: a job's end, a death, a return, a
known error. `/companion book` reads them back:
[DiaryReader](../core/src/main/java/dev/hallonia/spike/core/loop/DiaryReader.java) from the newest line on, off the main
thread, and [Diary](../core/src/main/java/dev/hallonia/spike/core/loop/Diary.java) makes the sentences. All reads, for
the chat and for the book in the pack, go one at a time over the core's
[OneAtATime](../core/src/main/java/dev/hallonia/spike/core/OneAtATime.java), and each ends at 64 MB. The log and the
sentences are Tested on Paper in server run 199 at a0906d39; the order and the bound came after it and have not run.

The book in the pack is drawn from the same log. [BookLog](../core/src/main/java/dev/hallonia/spike/core/loop/BookLog.java)
keeps what one owner's book needs of it and reads only what is new;
[LifeBook](../core/src/main/java/dev/hallonia/spike/core/loop/LifeBook.java) makes the pages, all of them plain text; and
[OwnerPages](../core/src/main/java/dev/hallonia/spike/core/OwnerPages.java) holds the six the owner writes, with their
limits, in the pack's stored record. On Paper `LifeBookItem` is the item and how it is known for ours, and `LifeBooks` its
clicks, the copies, their renewal and its owner's edits. Tested on Paper in server run 199 at a0906d39.

A companion whose tick still throws after its new body is replaced (`CompanionReplacement`, made by `CompanionMaker` for
the session). The new `DemoCompanion` takes the old one's place through the core's `BodyPresence.takeThePlaceOf`, goes
on with its `BodyTrouble`, and gets no starting kit. What the old one has is handed over in `DemoCompanion.takeOver`,
after the new body stands and before it is dressed: the hunger (`Hunger.takeOver`), follow or hold, and the pack. The pack
goes as in `/companion fresh`: the new one is filled with copies (`PackHandOver.stage`, over the core's `PackStage`, which
has no game types and says no at the first slot that is not surely there), and only after a yes the old one is cleared and
marked handed over, so that no screen or tidying writes to it again (`PackHandOver.retire`). After a no, or with items in
doubt, the new companion has the old one's pack itself (`DemoCompanion.adoptsThePackOf`). Nothing is dropped. The skin is
the new one's from the start. `DemoMode` closes every open screen of the old pack and the owner's request screen for it
before anything moves.

How a demo uses the owners' stored records is a release toggle, `RecordUse`, asked in one place, `DemoMode.wayOf`, which
answers with an `OwnerRecords` and the companions' maker that goes with it. `SHADOW`, asked for by name in the checks
alone until it is taken out (#478), by the shadow's own and by two of `OldFileChecks`, which play a server from before
the switch: `ShadowRecords`, written in the background and never read. `LIVE`, the plugin's own demo in every world, and
the checks' demos (Tested in a local full run at ff9f3a9c on 2026-12-27: the join, second-login, freeze and left-out
checks): `LiveRecords`, which holds one `LiveRecord` for each login by the owner's id, and with it that login's one core
`RecordKeeper`; its maker reads the record before a companion is made, by the core's `RecordAtJoin`. A record that
cannot be read keeps nobody away: the companion comes with an empty pack and no kit, the keeper's
`openOverWhatCannotBeRead` sets the first record over it and puts the old bytes under a key of their own, and
`RecordAtJoin` has the owner's line and the log's line for the cause (`JoinLines`; Tested in one local full run at
a064e740). `StaysAway` stays for a maker that stays away on purpose. A quit leaves `LiveRecords` a copy of what its
container holds, and a second login that finds the companion in memory compares its own container with it
(`RecordAtJoin.goesOn`): the same, and the companion goes on as it is; else it has what the record says, in the same
body and with its jobs. At the last write of a login, a quit's or the stop's, the core's `LeftOutAtTheQuit` says which
pieces no record holds, after a good write by the keeper's own count and after one that threw by the container read
back, and those go to the owner, once (with items in doubt none does, and the log says what is lost: LIM-20); while the
login is on the owner is told of each once (`OmissionNotice`). A write that throws freezes the record: nothing goes into
the pack, and once a tick, from `DemoMode`'s own task and not the companion's tick, the core's `FreezeTries` is asked to
go on: it writes the pack with a mark, saves the player, and has the core's `MarkLook` look for the mark in the player's
file (`SavedPlayer`) on the one pool of `LiveRecords`, `LookThreads` ([decision
12](decisions/0012-the-games-player-file-is-read-for-a-mark.md)). Only that mark opens it again. `OwnerRecords.isOpen`
answers for everybody whether a record is open. Both ways share `PackDraft`, the pack as a record while a click is under
way, and `PackDoor`, which refuses what would take the record over its bound.

The body is put only on ground it can stand on, never in the air. Where it is aimed depends on why it is being put. The
owner ruled on 2026-12-05, "Ranger should not be teleporting to me", and, asked which arrivals may still place the
companion beside them, "Only on /companion come". On 2026-12-08 the owner said that ruling was about play, and that at
login a companion should appear within 1 chunk of them (the Epic 0 design, decision 38): "A, but companions tbh should
be at this minion level and cohort level just appearing at login if you are using the mod, within 1 chunk". One rule in
the core decides where a joining companion is aimed, `JoinRule.aim`, game-free and with unit tests; the demo asks it on
every join, and `Arrival` tries the places it names. `Arrival` holds the aim and the wait; `StandingPlace` finds the
ground; `Home` says where home is.

| When | Where the body is put | Aimed by |
|---|---|---|
| `/companion come` | Beside its owner, at once. With no ground there the owner is told, each time | `Arrival.placeNow` |
| `/companion fresh` (an operator's test command) | Beside its owner | `Arrival.aimBesideOwner` |
| Joining | By `JoinRule` (decision 38): where its body last stood when its owner left, or the nearest standing place to it, only when that place is in the owner's world, within 16 blocks of them straight across and they were away for less than `companion.kept-place-minutes` (30 by default), and the standing place found near it is itself within 16 blocks of the owner at that try; otherwise, and with no place kept (the first join since the server started, or the owner left while it was dead), near the owner: beside them, else the nearest standing place within 16 blocks of them. With none, it waits and the owner is told once | `Arrival.aimOnJoining` |
| After dying | At home | `HomeArrival.tries` through `Arrival.aimAt` |
| Its body unloaded with its chunk | Where it stood, once that chunk is loaded again. Putting it back says nothing, since it has not gone anywhere; a body that was following an owner out of its reach, with no errand in hand, when it unloaded has by then told them that it cannot keep up (`NoWayNotice.leftBehind`, see 2.3) | `Arrival.aimWhereItStood` |

The rule's table, first row that holds: (1) no place kept, (2) the kept place in another world, (3) more than 16 blocks
from the owner, (4) the owner away for the expiry or longer, or the expiry 0: near the owner; (5) otherwise: the kept
place, then near the owner; anything else (a place no row can read): near the owner. "16 blocks" is measured as the work
area measures its own 16 blocks, straight across with height not asked (`HorizontalDistance`, in core, which
`FollowSteering.horizontalDistance` also calls), exactly 16 counting as within. The time away is wall-clock time from
the quit to the join, through the clock `DemoMode` is given; exactly the expiry counts as expired. Every place found, at
every try, is taken only if `JoinRule.withinAChunk` says it is within 16 blocks of where the owner is then, so a
companion appears within 16 blocks of their owner whatever place is tried. The setting is read once at start-up from the
`companion` section of the plugin's settings file into the core's `CompanionSettings` (`DemoMode.withSettingsFile`,
which the plugin's start calls), as the loop's are: both readers ask the core's `WholeNumbers` for a whole number in a
range, and both clean text from the file with the core's `LogText`. `Home` is now only where a companion comes back
after dying.

Home is the core's `Home.of`: the owner's respawn point (their bed or respawn anchor, which the port
`ReturnWorld.respawnPoint()` gives, empty if they have none; on Paper from the `RespawnPoint` that
`Owner.respawnPoint()` gives) or else the world's spawn. Where a companion comes back after
dying is decided afresh in each try by the core's `ReturnRule` and `ReturnPlace`: beside its owner, if the owner is
alive and more than 128 blocks (flat) from `Home` or in the Nether or the End, else at `Home`; a try resolves one home
(`Home.of`) and measures, asks about monsters and places from that one answer. Following never places the body: it walks
(see 2.3). `FollowSteering.putAt` moves an existing body for `come` and for lying down in a bed, and tells the
way-finding that it was put there.

`StandingPlace`, in core, has two ways to find ground. It sees a world only through `Ground` and `Terrain`; the plugin
hands it positions through `Locations` and the server's worlds through `WorldGround`. `besideOwner` takes the usual spot
in front of the owner or the spot under the owner, whichever of the two has a standing place nearer the usual spot, and
loads nothing. `nearest` takes a spot of its own, then the cells round it, nearest first (`NearbyCells`, in core), and
loads the chunk to look, through `Ground`, once the world is found loaded. `withinAChunkOf` takes every cell whose
middle is within 16 blocks, straight across, of where the owner stands (the join rule's own measure, from where they are
in their block, not from the block's middle) and 2 up or down from the owner's feet, the nearest to them first: 794 to
812 columns, by where in their block they stand, 4,060 cells at most, put in order at each try; it loads nothing, a
chunk not loaded being neither stood in nor passed, and it is asked only on joining, when there is no standing place
beside the owner. A standing place is what the way-finding stands a body on (`BlockTerrain`, one rule for walking and
for placing): a surface under the body's footprint that holds it, with the body's height above it free of anything it
would collide with and of anything that harms. Looking straight down from a spot, the first thing a falling body would
land on or in decides: if it is no standing place, or it harms, or it is the void, there is none. Water under its
surface is floated in, half a block up, where the body has room. With no standing place `Arrival` tells the owner once,
naming the place it tried, and asks again every second. A new companion has no body until there is ground (`presence()`
is `NOT_ARRIVED`), and commands to it other than `fresh` and `come` are answered with the wait.

Status: Tested headless (sixteen registered checks in `ArrivalChecks` and fifteen in `DemoChecks` for joining, three of
them for the setting, see 2.10; `JoinRuleTest`, `CompanionSettingsTest`, `NearbyCellsTest`, `StandingPlaceTest`,
`WholeNumbersTest` and `LogTextTest` in core). Seen in a client on a played world on 2026-12-05: arrival on ground under
an owner in the air, and `/companion fresh`. Seen in a client on a copy of a played world on 2026-12-05 and 2026-12-06:
`/companion come` without damage, the first join at the bed, the return at the bed after a death, and a rejoin from
where it stood. Not seen in a client: a join with no bed. Seen in a client on a copy of a played world on 2026-12-09, on
`1e04297`: decision 38's arrival on joining (SES-01, SES-07, SES-08 and SES-12, each Pass).

`tick()` runs in this order, highest priority first: placing a body if it has none, waiting to return while dead, damage
taken and hunger, then a fight if something is after it or its owner and the owner is within the leash
(the core's `Stance.LEASH`; beyond it `attacker` is null and the companion does not fight, except on the walk to a bed at night,
or in one, where it defends itself, its owner and the owner's pets against a mob already within strike reach and goes
after nothing; on guard past the leash, with no bed, it does not fight: `DemoCompanion.threatNow`), otherwise sleep
(going to bed, or standing guard by the owner's bed when there is none: `Sleep`, owner 2026-12-26, issue 417), the
errand or following, and a meal. The pose comes last. A guard is awake, so a fight takes it from its post as it takes
anything, and it goes back to its post once there is nothing to fight. On guard it looks for a bed again every 200 ticks
and goes to one that is safe (owner, 2026-12-26). It stops when the owner gets up, and follows again.

```mermaid
classDiagram
    class Owner {
        <<interface>>
        +location() Location
        +isSleeping() boolean
        +respawnPoint() Optional
        +tell(String) void
    }
    class PlayerOwner {
        <<record>>
    }
    class RespawnPoint {
        <<record>>
    }
    class Home {
        <<record>>
        +of(ReturnWorld) Home
    }
    class CompanionRoster {
        <<interface>>
        +of(UUID) DemoCompanion
        +all() Collection
        +makeFresh(Player) DemoCompanion
    }
    class DemoMode {
        +COMPANION_NAME String
        +start() void
        +tick() void
        +onJoin(PlayerJoinEvent) void
        +makeFresh(Player) DemoCompanion
    }
    class DemoCompanion {
        +name() String
        +tick() void
        +order(Stance.Order) Optional
        +start(Errand) boolean
        +presence() Presence
        +comeToOwner() boolean
        +workload() WorkView
        +schedule(Errand) Optional
    }
    class BodyPresence~B~ {
        +presence() Presence
        +lastPlace() Optional~Standing~
        +tick() boolean
        +comeToOwner(Predicate~Standing~) boolean
        +remove(Consumer~B~) void
        +letGo(Supplier~Attempt~) void
        +spawnBody() boolean
        +remakeInPlace() boolean
        +takeThePlaceOf(BodyPresence, Runnable) boolean
        +refusedLine() Optional~String~
    }
    class RemakeBackoff {
        +suspectLoss() boolean
        +refused() void
        +mayTry() boolean
        +stayedATick() boolean
        +mayTellTooFarAway() boolean
        +startOver() void
    }
    class RefusedBody {
        +refused() void
        +refusedOnCome() void
        +isNoLongerWhy() void
        +startOver() void
        +line() Optional~String~
    }
    class BodyLife {
        <<interface>>
        +isInTheWorld() boolean
        +isDead() boolean
        +health() double
        +greatestHealth() double
        +setHealth(double) void
        +takeOutOfTheWorld() void
    }
    class BodyState {
        <<interface>>
        +standing() Standing
    }
    class BodyMaker~B~ {
        <<interface>>
        +make(Standing) Optional~B~
    }
    class DeathReturn {
        <<interface>>
        +tick() void
        +isUnderway() boolean
        +comeLine() String
    }
    note for DeathReturn "BodyPresence.DeathReturn, nested in BodyPresence. Respawn realises it"
    class MannequinBody {
        +mannequin() Mannequin
    }
    class MannequinMaker {
        <<record>>
    }
    class Respawn
    class ReturnWorld {
        <<interface>>
    }
    class WorldReturn {
        +fedReturn(...) Respawn
    }
    class Appearance {
        +skin(ResolvableProfile, Mannequin) void
        +pose(Pose) void
        +dress(Mannequin) void
    }
    class Stance {
        +order() Order
        +followOrHold(Steering, NoWayNotice) void
    }
    class CompanionVoice {
        <<interface>>
        +name() String
        +tellOwner(String) void
        +unlessRefused(String) String
    }
    class BodyChanges {
        <<interface>>
        +bodyMade(B) void
        +dress(B) void
        +mayDressAgain(B) boolean
        +remaking(B) void
        +leavingWithItsArea(Standing, B) void
        +lettingGo(B) void
    }
    note for BodyChanges "BodyPresence.BodyChanges, nested in BodyPresence. DemoCompanion realises it through its private inner class BodyChangesHere, which makes the steering and the worker with each body and then dresses it, and which, as a body is remade where it stands, ends its sleep and meal and pauses its errand, each on its own, and ends its sleep as its area unloads"
    note for CompanionVoice "who speaks, and how their owner is told: given to the refusals in CompanionOrders and to EscalationRoute in place of a name beside a way to tell"
    class Presence {
        <<enumeration>>
        NOT_ARRIVED
        HERE
        DEAD
        AWAY
        +answer(boolean, boolean, boolean, boolean) Presence
    }
    class JoinRule {
        +aim(Optional~KeptPlace~, Spot) Aim
        +keep(Spot) KeptPlace
    }
    class CompanionSettings {
        +readSection(Object, Consumer~String~) CompanionSettings
        +secondLoginWait() Duration
    }
    class Arrival {
        +place() Optional~Standing~
        +placeNow() Optional~Standing~
        +aimBesideOwner() void
        +aimOnJoining(List~Place~, Optional~Standing~) void
        +aimWhereItStood(Standing) void
        +aimAt(Supplier~Attempt~) void
    }
    class HomeArrival {
        +tries(String, Owner, ReturnPlace, Ground) Supplier~Attempt~
    }
    class StandingPlace {
        +usualSpot(Position, Facing) Standing
        +besideOwner(Ground, Owner) Optional~Standing~
        +groundBelow(Terrain, Standing) Optional~Standing~
        +nearest(Ground, Standing) Optional~Standing~
        +withinAChunkOf(Ground, Standing) Optional~Standing~
    }
    class Ground {
        <<interface>>
        +terrainOf(String) Optional~Terrain~
        +isChunkLoadedAt(Position) boolean
        +loadChunkAt(Position) void
    }
    class WorldGround
    class Locations {
        +standing(Location) Standing
        +location(Standing) Location
    }
    class BlockTerrain
    class CompanionBody {
        +spawn(Location, ResolvableProfile) Mannequin
    }
    class Companions {
        +mark(Entity) void
        +isCompanion(Entity) boolean
    }
    class Skins
    class TickGuard {
        +tick(K, Runnable) void
        +forget(K) void
    }
    class TickParts {
        +run(Runnable) void
        +ask(Supplier, T) T
        +runUncounted(Runnable) void
        +askUncounted(Supplier, T) T
        +countedPartThrew() boolean
        +finish() void
        +suppressInto(RuntimeException) void
    }
    class PartTrouble {
        +threw() boolean
        +ranClean() void
        +forget() void
    }
    class MealTrouble {
        +mayTry() boolean
        +threw() Answer
        +eaten() void
    }
    class BodyReset {
        +count(boolean) void
        +startOver() void
    }
    class MemberMaker {
        <<interface>>
        +make(OwnerSeat) SessionMember
        +makeInPlaceOf(OwnerSeat, SessionMember) Optional
    }
    class PackStage {
        +fill(List, Ports) boolean
    }
    class BodyTrouble {
        +threw() Answer
        +ranClean() void
        +startOver() void
    }
    class CompanionSession {
        +joined(UUID, Owner) void
        +left(UUID) void
        +tick() void
        +stopping() void
        +fresh(UUID, Owner) SessionMember
    }
    class SessionMember {
        <<interface>>
        +arrive(List, Optional) void
        +arriveBesideOwner() void
        +lastPlace() Optional
        +tick() void
        +asksToBeReplaced() boolean
        +remove() void
    }
    PlayerOwner ..|> Owner
    DemoMode ..|> CompanionRoster
    CompanionSession o-- SessionMember
    CompanionSession --> MemberMaker : asks to replace
    DemoMode *-- CompanionSession
    DemoMode ..> DemoCompanion : makes
    DemoMode ..> PlayerOwner
    CompanionSession ..> JoinRule
    CompanionSession *-- TickGuard
    DemoCompanion ..> TickParts
    DemoCompanion ..|> SessionMember
    CompanionRoster ..> DemoCompanion
    DemoCompanion --> Owner
    DemoCompanion ..> Presence
    DemoCompanion *-- BodyPresence
    DemoCompanion *-- Appearance
    DemoCompanion *-- Stance
    CompanionVoice <|.. DemoCompanion
    BodyChanges <|.. DemoCompanion
    BodyPresence --> BodyChanges
    BodyPresence --> DeathReturn
    BodyPresence --> BodyMaker
    BodyPresence ..> BodyLife
    BodyPresence ..> BodyState
    BodyPresence ..> Presence
    BodyPresence *-- Arrival
    BodyPresence *-- RemakeBackoff
    BodyPresence *-- RefusedBody
    BodyLife <|.. MannequinBody
    BodyState <|.. MannequinBody
    BodyMaker <|.. MannequinMaker
    DeathReturn <|.. Respawn
    MannequinMaker ..> CompanionBody
    MannequinMaker --> Appearance
    DemoCompanion ..> WorldReturn
    WorldReturn ..> Respawn
    ReturnWorld <|.. WorldReturn
    Respawn --> ReturnWorld
    Respawn ..> HomeArrival
    Appearance ..> Skins
    Stance --> Owner
    Arrival --> Owner
    Arrival ..> StandingPlace
    Arrival --> Ground
    Arrival ..> JoinRule
    HomeArrival ..> Home
    HomeArrival ..> StandingPlace
    JoinRule ..> CompanionSettings
    Home ..> ReturnWorld
    WorldReturn --> Owner
    WorldReturn ..> RespawnPoint
    PlayerOwner ..> RespawnPoint
    Owner ..> RespawnPoint
    StandingPlace ..> Owner
    StandingPlace ..> Ground
    Ground <|.. WorldGround
    WorldGround ..> BlockTerrain
    CompanionBody ..> Companions
```

Notice that `DemoCompanion` depends on the `Owner` interface and never on `PlayerOwner`: only `DemoMode` creates the
player-backed owner. `Arrival` asks `StandingPlace` where to put a body and holds the wait-and-retry rule, which keeps
that rule in one place (the core's `HomeArrival` gives it the try home after a death, and itself asks
`StandingPlace.nearest` for that place) (`WayRound` asks the core's `ReachablePlace`, over `StandingPlace.firstAmong`,
only for the nearest place a walking body can get to). The list of what harms and the rule for where a body can stand
are both `BlockTerrain`'s, which `StandingPlace` asks through `Terrain`. `Presence` is the core's, the only enum for
whether the companion has not arrived, is here, is dead in the return or is away with an unloaded area.
`BodyPresence.presence()` works it out on each call from four facts it holds, with the core's `Presence.answer`, away
first; `DemoCompanion.presence()` reads it. The commands, the order entry point, the ask rule (`AskRule`, in core) and
the AI loop's snapshot read that answer. The snapshot puts it in the loop contract's words with `Snapshot.stateWord`, in
core.

Code: [Arrival](../core/src/main/java/dev/hallonia/spike/core/Arrival.java),
[HomeArrival](../core/src/main/java/dev/hallonia/spike/core/HomeArrival.java),
[StandingPlace](../core/src/main/java/dev/hallonia/spike/core/StandingPlace.java),
[Ground](../core/src/main/java/dev/hallonia/spike/core/Ground.java),
[Locations](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/owner/Locations.java),
[WorldGround](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/world/WorldGround.java),
[Home](../core/src/main/java/dev/hallonia/spike/core/Home.java),
[RespawnPoint](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/owner/RespawnPoint.java),
[BlockTerrain](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/world/BlockTerrain.java),
[DemoCompanion](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/DemoCompanion.java),
[BodyPresence](../core/src/main/java/dev/hallonia/spike/core/BodyPresence.java),
[BodyLife](../core/src/main/java/dev/hallonia/spike/core/BodyLife.java),
[BodyState](../core/src/main/java/dev/hallonia/spike/core/BodyState.java),
[BodyMaker](../core/src/main/java/dev/hallonia/spike/core/BodyMaker.java),
[MannequinBody](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/body/MannequinBody.java),
[MannequinMaker](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/body/MannequinMaker.java),
[Respawn](../core/src/main/java/dev/hallonia/spike/core/Respawn.java),
[ReturnWorld](../core/src/main/java/dev/hallonia/spike/core/ReturnWorld.java),
[WorldReturn](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/home/WorldReturn.java),
[Appearance](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/body/Appearance.java),
[Stance](../core/src/main/java/dev/hallonia/spike/core/Stance.java) and
[Paper's Stance](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/companion/Stance.java),
[Presence](../core/src/main/java/dev/hallonia/spike/core/Presence.java),
[DemoMode](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/DemoMode.java),
[CompanionBody](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/body/CompanionBody.java),
[Companions](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/body/Companions.java),
[Owner](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/owner/Owner.java),
[PlayerOwner](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/player/PlayerOwner.java),
[CompanionRoster](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/CompanionRoster.java),
[Skins](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/body/Skins.java),
[TickGuard](../core/src/main/java/dev/hallonia/spike/core/TickGuard.java).

### 2.2 Errands and the worker

An errand is work the companion does on its own. A companion has at most one in hand. `Workload` holds everything the
companion has been asked to do and has not done: the errand in hand, a new errand waiting for the piece of work in hand
to be finished, and the backlog of errands set aside. `CurrentErrand` holds the one in hand and logs its start, its
being set aside and taken up again, its early end and its finish; a pause is passed to the errand without a log line.
`Worker` is what an errand works with: the body, the steering, the pack, the hunger, the owner and the log. A companion
that returns after dying has a new body, so a new `Worker`. `Report` ends crafting and smelting errands with a log line
and a chat line. `GatherStop` does the same for the gathering errands; its `Reason` can carry one more sentence for the
owner (`and`).

A new order is weighed against the job in hand by `Triage` in core, which is the Eisenhower matrix (urgent and
important) as a decision table. Each order word has a quadrant, the job in hand is none, tidy, mid-unit (a tree cut into
and not yet down and replanted) or harvested and not planted (a plot whose crop is broken and whose seed is not yet
back), and each pair has one answer. `Workload` carries the answer out. A case the table does not cover, and an order
word it does not know, is put to the owner (`ASK_OWNER`), never guessed at.

| Order word | Quadrant | No job in hand | Job in hand, tidy | Job in hand, mid-unit | Job in hand, harvested and not planted |
|---|---|---|---|---|---|
| `follow`, `hold` | Do | obey now | obey now, job set aside as it is | obey now, job set aside as it is | wait for the seed, then obey, job set aside |
| `gather`, `craft`, `smelt` | Schedule | start now | start now, job set aside | finish the unit, set the job aside, then start | finish the unit, set the job aside, then start |

A follow or hold that waits for a seed is kept in `Workload` and obeyed on the tick the seed is planted back; the owner
is told at once that the plot is finished first. It is obeyed early, with the plot as it is, when the errand ends or is
set aside, when a fight starts and when the companion goes to bed. A meal is waited out. Whatever is asked after it
(`gather`, `craft`, `smelt`, `resume`, another follow or hold) waits behind it, and the owner is told so; then all of it
is carried out in the order given, as if there had been no wait. So a follow and then a `resume` go to the oldest
waiting job near the owner, which may be another than the one in hand. A `drop` in the wait forgets nothing, and the
owner is told to say it again after the plot. At a death what waited is carried out; a companion who is made fresh or
is removed forgets it.

The set-aside jobs wait on a `Backlog` (core), oldest first, at most 8 (`Backlog.MOST_WAITING`). Each is a `WaitingJob`:
the errand and the place it waits, which is the place of the piece of work it left half done or else where the companion
stood. A job is taken up again only when that place is within `WorkArea.SEARCH_RANGE` of the owner. Whenever an errand
ends, the oldest waiting job near the owner is taken up, until none is left; a follow or hold order stops that until
`/companion resume`, or until another errand ends. The owner walking more than the leash away in the middle of a tree or
a plot sets the errand aside like a follow order. With the backlog full, the errand ends early as it did before triage.
`TriageLines` holds what the owner is told, and `/companion backlog`, `resume` and `drop` list, send back and forget the
waiting jobs.

Status: Tested headless (fourteen registered triage checks, see 2.10: the ten tested earlier, and four added since,
`triage_follow_mid_plot`, `triage_follow_then_work_mid_plot` and the two for the owner moving as an errand ends, which
passed in five full runs in GitHub run 51996715669; two more, a follow or hold in the middle of a plot with items in
doubt, issue 450, are a Hypothesis). Seen in a client on a played world on 2026-12-05: an errand waiting for the tree in
hand, follow setting a job aside, backlog, resume and drop. Not seen in a client: the ninth waiting job refused, a
waiting job out of range, walking away in the middle of a tree. The wait for a seed (`triage_follow_mid_plot`,
`triage_follow_then_work_mid_plot`) passed in GitHub run 51996715669.

```mermaid
classDiagram
    class Errand {
        <<interface>>
        +name() String
        +orderWord() String
        +ending() ErrandEnding
        +partDone() Optional
        +tick(Worker) boolean
        +pause(Worker) void
    }
    class WorkView {
        <<interface>>
        +hasErrand() boolean
        +waitingJobs() int
        +inHand() Optional
        +waiting() List
        +resume() WorkOutcome
        +tellBacklog() void
        +drop() boolean
        +timePassed() void
    }
    class Workload {
        +schedule(Errand) boolean
        +obey(String) boolean
        +work() void
        +resume() void
        +drop() void
    }
    class CurrentErrand {
        +start(Errand, Worker) void
        +takeUp(Errand, Worker) void
        +work(Worker) Optional~GoalFinished~
        +pause(Worker) void
        +setAside(Worker) Errand
        +endEarly(Worker) void
    }
    class Triage {
        +decide(String, JobInHand) Decision
    }
    class Backlog {
        +add(J) boolean
        +takeOldest(Predicate) Optional
        +hasRoomFor(int) boolean
    }
    class WaitingJob {
        +errand() Errand
        +isNear(Owner) boolean
    }
    class TriageLines
    class Bearing
    class Worker {
        <<record>>
        +body Mannequin
        +say Consumer
    }
    class Report {
        +refuse(Worker, String, ItemLine, ReasonCode, String, ItemLine) ErrandEnding
        +done(Worker, ReasonCode, String, ItemLine) ErrandEnding
    }
    class GatherStop {
        +report(Worker, Consumer, ReasonCode, Reason, String, String) ErrandEnding
    }
    class CraftErrand
    class SmeltErrand
    class GatherWood
    class HarvestCrops
    class DemoCompanion
    class BodyPresence
    class Owner {
        <<interface>>
    }
    class FollowSteering
    class CompanionPack
    class Hunger
    DemoCompanion *-- Workload
    Workload ..|> WorkView
    DemoCompanion *-- BodyPresence
    DemoCompanion *-- Worker
    Workload *-- CurrentErrand
    Workload *-- Backlog
    Workload --> Owner
    Workload --> Errand
    Workload ..> Triage
    Workload *-- TriageLines
    Workload ..> WaitingJob
    Workload ..> Worker
    note for Workload "reads the current Worker once as each call begins, through a Supplier that DemoCompanion gives (the worker made with the current body)"
    CurrentErrand ..> Triage
    CurrentErrand *-- PartTrouble
    MealTrouble *-- PartTrouble
    BodyTrouble *-- PartTrouble
    DemoCompanion *-- BodyReset
    BodyReset *-- BodyTrouble
    BodyReset --> BodyPresence
    WaitingJob --> Errand
    WaitingJob ..> Owner
    TriageLines ..> Errand
    TriageLines ..> WaitingJob
    TriageLines ..> Backlog
    TriageLines ..> Bearing
    WaitingJob ..> FollowSteering
    DemoCompanion --> Owner
    DemoCompanion *-- CompanionPack
    DemoCompanion *-- Hunger
    DemoCompanion *-- FollowSteering
    DemoCompanion ..> Errand
    CurrentErrand --> Errand
    Errand ..> Worker
    Errand <|.. CraftErrand
    Errand <|.. SmeltErrand
    Errand <|.. GatherWood
    Errand <|.. HarvestCrops
    Worker --> FollowSteering
    Worker --> CompanionPack
    Worker --> Hunger
    Worker --> Owner
    CraftErrand ..> Report
    SmeltErrand ..> Report
    Report ..> Worker
    GatherWood *-- GatherStop
    HarvestCrops *-- GatherStop
    GatherStop ..> Worker
```

Notice that every errand type implements the same `Errand` interface, whose only required methods are `name`,
`orderWord`, `tick` and `ending` (`arguments`, `doing`, `progress`, `partDone` and `pause` have defaults), that
`CurrentErrand` is the class that calls `tick`, `pause` and `ending` on it, and that `Workload` is the class that
decides what is in hand.

The errand lifecycle, from the `Errand` comment: a fight, a meal or the owner going to bed pauses the errand and it is
picked up again afterwards. A new order is weighed against it (`Workload`): the errand may be set aside on the backlog,
as it is, and taken up again later, carrying on from where it was.

A death ends no work (the owner, 2027-01-01: [Book of Life](book-of-life-design.md), section 4). `Workload.died` puts
the job in hand first on the backlog, also on a full one, and works the backlog off, so rows 5 and 5a take the job up
after the return. The companion may return far from its owner, where row 2 would set a job aside for good, so
`Workload.isOnTheWayBack` holds all work until it is near its owner for the first time; with a job to do it walks there
also on hold (`Workload.walksBackToItsOwner`). Tested on Paper in server run 199 at a0906d39; that a job dropped while it
is dead leaves it on hold came after that and has not run.

Code: [Errand](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/work/Errand.java),
[CurrentErrand](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/workload/CurrentErrand.java),
[Workload](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/workload/Workload.java),
[WaitingJob](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/workload/WaitingJob.java),
[TriageLines](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/workload/TriageLines.java),
[Triage](../core/src/main/java/dev/hallonia/spike/core/Triage.java),
[Backlog](../core/src/main/java/dev/hallonia/spike/core/Backlog.java),
[Worker](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/work/Worker.java),
[Report](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/work/Report.java),
[GatherStop](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/errand/GatherStop.java).

### 2.3 Movement

`Steering`, in core, walks a body after a leader: stop when close, walk when further, sprint when far, jump a step it can
clear, go round anything else, float in water. It moves the body through the port `SteeredBody`. On Paper
`FollowSteering` holds it, answers the port for a mannequin and turns the game's `Location` into a `Position`; `Walker`
walks the body by adding to its velocity each tick. `Approach`
and `WalkToSpot` walk to a block or a spot for work. `ThroughLeaves` is a `WalkToSpot.Stride` that breaks leaves in the
way. `Sleep` and `Posture` are the movement-related states: walking to a bed and lying in it, and the pose that follows
from what the companion does. `Sleep` takes three places in order, a bed, the floor beside the owner's bed, where it
stands, and does not try a place again to which it found no way until the owner gets up. `DemoCompanion` tells it when
the owner is in bed (`ownerInBed`) and when the sleep is not asked for (`leave`), and ends a meal as it sets off for
bed. The beds that companions have marked are held apart from them, in the core's `BedMarks`, one set for the server:
`BedMarkUpkeep` tells it of each chunk that unloads or loads, so that a bed is given back while its chunk is still
loaded, and one left marked by a hard stop as its chunk loads; `WorldBeds` reads and writes the beds and their record.

**Following.** The owner ruled on 2026-12-05, "Ranger should not be teleporting to me". Within its keep-up reach the
body follows on foot, leg by leg, however far that is, and it is never put beside its leader; beyond that reach it
stands and says so (step 2). `Steering.tick` does this each tick, through `WayRound`:

| Step | What happens | Where |
|---|---|---|
| 1 | `WayRound.noteWhereItStands` notes where its middle is and, if a body can stand there, the cell (`LastStanding`) | `WayRound` |
| 2 | A leader in another world, or further than `keepUpReach()` (the server's simulation distance less 2 chunks, 128 blocks on the default of 10), is out of every reach: it stands facing them and `NoWayNotice` says it cannot keep up | `Steering.whyOutOfReach` |
| 3 | Otherwise it stops within `STOP_DISTANCE` (3 blocks), walks again beyond `RESUME_DISTANCE` (4) and sprints beyond `SPRINT_DISTANCE` (8) if its hunger allows | `Steering.steer` |
| 4 | Walking straight, before each stride `StraightAhead` asks whether the step into the column the line to its leader enters next is one `Steps` allows. If it is not, it searches at once | `WayRound.straight` |
| 5 | Making no headway, it looks at the step ahead. A step up it can clear, it jumps. Anything else, it searches | `WayRound.straight` |
| 6 | A search is `WayFinder` over `Steps`, through the `Terrain` port, with `BlockTerrain` as the adapter. It looks for a cell within the stop distance less half a block of the leader (2.5 blocks across when following) and no more than a block above or below them | `WayRound.search` |
| 7 | A route is walked cell to cell as legs, jumping only where the floor ahead rises more than a step. At its end it walks straight again, asking at each stride as in step 4 | `WayRound.alongRoute` |
| 8 | With no way it stands and looks again when `SearchBackoff` says so. `NoWayNotice` says once that it cannot find a way | `WayRound.waiting` |

**Turns:** before step 6 starts a search, `WayRound` asks `WayTurns` (one for the server, in `BedMarks`): five bodies
start on a tick, the rest wait in the order they asked and ask again on the next tick. A body that waits does what it
does between two searches (walks on its route, or stands), and its mode, its counts of stuck routes and its waits are
not changed ([search-cost-design.md](search-cost-design.md), section 6).

**Doors:** the straight walk reads a closed door as it stands, a wall; the search reads the terrain as if every closed
wooden door and fence gate stood open, but for those refused (`Ground.terrainAsIfOpened`). On a route, `DoorsOnTheWay`
(one for each companion) opens a closed one on the present step through the port `Doors`, which `WorldDoors` is on
Paper: it asks `ProtectedPlaces.mayUse` in the owner's name and looks again after the question. Its answer is go on,
wait here (the owner is away, a spectator, or holds a claim tool or a sign), or refused: then the route is given
up and searched again with that door as a wall, for 6,000 ticks. `OpenedDoors`, one for the server, closes each door 10
ticks after nobody wants it; `OwnerPassages` tells it of a door the owner opened, went through and left open.
`ServerDoors` holds both for the server, and the steps of one opening are `AskedDoor`'s. On Paper `CompanionDoors`
hears which doors the owners click, and `DemoMode` ticks it after all companions; on the mod a class of the same name
does both over `LevelDoors`, ticked by `DemoEvents` ([doors-and-gates-design.md](doors-and-gates-design.md)). On Paper
Tested, GitHub server run 166 at c7d18158, 2026-12-31; on the mod Tested, GitHub run 53077029701.

The search, from the code's own words: A* over the steps `Steps` allows, shortest first, capped. `Steps` follows the
game's rules for a walking mob (jump height 1.125, a drop of at most 3, no cutting corners) and adds Hallonia's own:
every step is also swept across the edge it crosses, and a drop is judged from floor to floor. Past its cap, or beyond
reach, the search never hands over a part of a route as if it were the way. A leader beyond the search's reach is gone
towards leg by leg: the search answers with a route towards them (`Route.Outcome.TOWARDS`), and it searches again at the
end of each leg. A leg that gets no nearer is "no way nearer", and the body stands (`WayRound.Mode.BEHIND`) and says it
cannot keep up, or, if a door its owner may not open is why, that.

What `WayRound` keeps between ticks:

| Part | What it does | Hallonia's own number, as the code names it |
|---|---|---|
| `StuckSteps` | A step the body was stuck on is left out of the next searches, only in the world it was stuck in | `FORGET_AFTER_TICKS`, 200 ticks |
| `SearchBackoff` | The wait before it searches again after a search found nothing, doubling each time, back to the first when the leader has moved or a search finds a way | `FIRST_WAIT_TICKS`, 40; `LONGEST_WAIT_TICKS`, 400 |
| `LastStanding` | The last cell its middle stood in, where it walks back to if its middle gets into a cell it cannot stand in; forgotten when it is put somewhere | `PUT_THERE`, 1.0 block moved between two looks |
| `WayRound` itself | Searches again when the next cell is not reached in time, or the leader has moved; says it has no way after routes in a row each got it stuck | `RECHECK_TICKS`, 40; `LEADER_MOVED`, 2.0 blocks; `MOST_STUCK_ROUTES`, 5 |
| `StraightAhead` | How far ahead of its middle the straight walk looks | `LOOK_AHEAD`, 0.5 block |
| `WayFinder` | The most cells one search looks beyond, the furthest cell from the start it looks at, and how near the nearest reachable cell a leg towards a far leader must end | `MOST_EXPANDED`, 2,000; `FURTHEST`, 32; `NEAR_ENOUGH`, 1.0 |
| `NearbyCells` | How far from a spot a place it looks for may be | `ACROSS`, 3; `UP_OR_DOWN`, 2 |

The three notices to the owner are `NoWayNotice`, one for each case and each said once, again only after the body has
reached its owner since: "Ranger cannot find a way to you. They wait at x y z."; "Ranger cannot keep up with you. They
wait at x y z."; and in place of either, where the search came as far as a door the owner may not open, "Ranger may not
open a door on the way to you: this place is protected, or you may not build here. They wait at x y z." If the body is
unloaded with its chunk while it follows an owner by then out of reach, `DemoCompanion` asks `NoWayNotice.leftBehind`
to say it, since no tick of the steering may come to.

What stays straight: `closeIn` walks straight at a target, jumping whenever it makes no headway, and gives up beyond
`OUT_OF_REACH_DISTANCE` (24 blocks). `Approach`, `WalkToSpot` and `ThroughLeaves` (work at a block or a spot) and
`Fight` (closing in on an attacker) use it. `Sleep` does not: it goes round with `walkRoundTo`, to a cell beside a bed
or on the floor beside the owner's bed, and lies down from there (`BedSide` in the core says which cell, whether it has
arrived and when there is no way). `closeIn` forgets any way round the body had; following again, it looks afresh from
where it is.

Status: Tested headless: 17 checks in `WayRoundChecks`, 2 in `WayTerrainChecks` and 4 in `FollowFarChecks` (see 2.10),
and a unit test file for each core class above except `Route` and `Terrain`; the whole suite at the stamp of 2026-12-06
(`1d2a770`) was 174 server checks, of which 170 passed and 4 were known gaps, and 428 unit tests. Seen in a client on a
copy of a played world on 2026-12-05 and 2026-12-06: going round a yard wall and a fence on a raised base, following on
foot for 44 blocks and, in the owner's own play, several hundred, and the cannot-keep-up line. Not seen in a client:
whether it ever hops at a wall (it was not watched between stills), and gates.

Following and going round:

```mermaid
classDiagram
    class FollowSteering {
        +tick(Location) void
        +closeIn(Location, double) boolean
        +putAt(Location) boolean
        +rules() Steering
    }
    class Steering {
        +tick(Position) void
        +closeIn(Position, double) boolean
        +put() void
        +stop() void
        +isWalking() boolean
        +hasNoWay() boolean
        +isLeftBehind() boolean
    }
    class SteeredBody {
        <<interface>>
        +isInWater() boolean
        +ageInTicks() int
        +gameTime() long
        +simulationDistanceInChunks() int
        +face(Facing) void
        +jump(boolean) void
        +walk(float, Gait) void
        +stopWalking() void
    }
    class WayRound {
        +stride(Position, double, boolean) Stride
        +noteWhereItStands() void
        +put() void
        +forget() void
        +leftBehind(String) void
    }
    class WayRoundMode["WayRound.Mode"] {
        <<enumeration>>
        STRAIGHT
        ON_ROUTE
        BACK
        NO_WAY
        BEHIND
    }
    class Stride["WayRound.Stride"] {
        <<record>>
        +aim Position
        +jump boolean
    }
    class NoWayNotice {
        +update(Steering) void
        +leftBehind(Position, String) void
    }
    class BlockTerrain
    class DoorsOnTheWay {
        +onRoute(String, Step, long) Passage
        +readAsTheyStand(String, long) Set
        +forgetRefusals() boolean
    }
    class OpenedDoors {
        +tick(List~Companion~) void
        +stop() void
    }
    class OwnerPassages {
        +tick(Map) void
    }
    class Doors {
        <<interface>>
        +open(Place, Cell) Opening
        +close(Place) void
    }
    class AskedDoor {
        <<interface>>
        +openAsItsOwner() Opening
    }
    class ServerDoors {
        +forOneOf(Doors) DoorsOnTheWay
        +clicked(UUID, Place) void
        +tick(Map, List~Companion~) void
        +stop() void
    }
    class WorldDoors
    class CompanionDoors
    class ReachablePlace {
        +nearestItCanGetTo(Terrain, Position) Optional
    }
    class StandingPlace {
        +firstAmong(Terrain, List~Cell~, BiPredicate) Optional
    }
    class Terrain {
        <<interface>>
        +standingHeight(int, int, int) OptionalDouble
        +hasRoom(int, int, int) boolean
        +hasRoomAcross(int, int, int, int, double) boolean
        +hasRoomFrom(double, double, Cell, double) boolean
        +lowestHeight() int
        +isWater(int, int, int) boolean
        +isHarmful(int, int, int) boolean
        +isInTheWay(int, int, int) boolean
        +hasRoomAt(int, int, double) boolean
    }
    class WayFinder {
        +find(Terrain, Cell, Destination, Set) Route
    }
    class Steps {
        +next(Terrain, Cell, int, int) Optional
        +needsJump(Terrain, Cell, Cell) boolean
    }
    class StraightAhead {
        <<record>>
        +towards(double, double, double, double) StraightAhead
        +isOpenFrom(Terrain, Cell) boolean
    }
    class Destination {
        <<interface>>
        +isReachedAt(Cell) boolean
        +estimateFrom(Cell) double
    }
    class Route {
        <<record>>
        +isFound() boolean
        +getsNearer() boolean
    }
    class Step {
        <<record>>
        +isDrop() boolean
        +isDownAt(double) boolean
    }
    class Cell {
        <<record>>
    }
    class StuckSteps {
        +remember(String, Step, long) void
        +leftOutAt(String, long) Set
    }
    class SearchBackoff {
        +waitTicks() int
        +foundNothing() void
        +startOver() void
    }
    class LastStanding {
        +at(double, double) void
        +put() void
        +standsIn(Cell) void
    }
    class NearbyCells {
        +around(Cell) List
        +withinReachOf(double, int, double, int, int) List
    }
    class Walker
    class DemoCompanion
    class BodyPresence
    class Stance
    class Owner {
        <<interface>>
    }
    DemoCompanion *-- BodyPresence
    DemoCompanion *-- Stance
    DemoCompanion *-- FollowSteering
    DemoCompanion *-- NoWayNotice
    Stance ..> Steering
    Stance ..> NoWayNotice
    FollowSteering *-- Steering
    FollowSteering ..> Walker
    Steering --> SteeredBody
    Steering *-- WayRound
    Steering ..> Stride
    Steering ..> WayRoundMode
    SteeredBody --|> WalkingBody
    NoWayNotice --> Owner
    NoWayNotice ..> Steering
    WayRound o-- WayRoundMode
    WayRound *-- StuckSteps
    WayRound *-- SearchBackoff
    WayRound *-- LastStanding
    WayRound ..> Stride
    WayRound ..> Ground
    WayRound ..> WalkingBody
    WayRound ..> ReachablePlace
    WayRound ..> WayFinder
    WayRound ..> Steps
    WayRound ..> StraightAhead
    WayRound ..> Destination
    WayRound ..> Route
    WayRound o-- Step
    WayRound ..> Cell
    Terrain <|.. BlockTerrain
    WayRound o-- DoorsOnTheWay
    DoorsOnTheWay ..> Doors
    DoorsOnTheWay ..> OpenedDoors
    OpenedDoors ..> Doors
    OwnerPassages ..> OpenedDoors
    Doors <|.. WorldDoors
    WorldDoors ..> AskedDoor
    ServerDoors *-- OpenedDoors
    ServerDoors *-- OwnerPassages
    CompanionDoors *-- ServerDoors
    ReachablePlace ..> StandingPlace
    ReachablePlace ..> Terrain
    ReachablePlace ..> NearbyCells
    ReachablePlace ..> Steps
    StandingPlace ..> Terrain
    StandingPlace ..> NearbyCells
    WayFinder ..> Terrain
    WayFinder ..> Steps
    WayFinder ..> Destination
    WayFinder ..> Route
    WayFinder ..> Step
    Steps ..> Terrain
    StraightAhead ..> Steps
    StraightAhead ..> Terrain
    Destination ..> Cell
    Route o-- Cell
    Step o-- Cell
    StuckSteps o-- Step
    LastStanding o-- Cell
    NearbyCells ..> Cell
    WayFinder ..> Cell
    Steps ..> Cell
    Terrain ..> Cell
    StraightAhead ..> Cell
    BlockTerrain ..> Cell
    StandingPlace ..> Cell
```

Notice that the rules are in core and the game is on one side of one port: `WayFinder`, `Steps` and `StraightAhead` see
the world only through `Terrain`, and of the way-finding classes only `BlockTerrain` reads blocks; `StandingPlace`, in
core since it moved, looks for ground below a spot through `Terrain` too. `WayRound` is the one class that holds the
state of a way round. It is in core: it is given a `WalkingBody`, a `Ground`, the game's time and `Position`s, and names
no game class. `Steering` creates and holds it; Paper's `FollowSteering` turns the game's `Location` into a `Position`.

Walking for work, and lying down:

```mermaid
classDiagram
    class FollowSteering {
        +closeIn(Location, double) boolean
        +putAt(Location) boolean
        +stop() void
        +isWalking() boolean
    }
    class Walker {
        +step(float, Gait) void
    }
    class Approach {
        +tick(Worker) State
    }
    class ApproachState["Approach.State"] {
        <<enumeration>>
        WALKING
        THERE
        GONE
        NO_WAY
    }
    class WalkToSpot {
        +tick(Worker) State
        +restartClock() void
    }
    class Stride["WalkToSpot.Stride"] {
        <<interface>>
        +towards(Worker, Location, double) boolean
    }
    class ThroughLeaves {
        +towards(Worker, Location, double) boolean
    }
    class TreeHands
    class Sleep {
        +ownerInBed(boolean) void
        +stopTheTrip() void
        +tick(Mannequin, FollowSteering, Block) void
        +wake(Mannequin) void
        +leave(Mannequin, FollowSteering, boolean) void
    }
    class BedMarks {
        +take(BedMark) void
        +stands(BedMark) boolean
        +giveBack(BedMark) void
        +unloading(String, int, int) void
        +loaded(List~BedMark~) void
        +giveAllBack() void
    }
    class MarkedBeds {
        <<interface>>
    }
    class WorldBeds
    class BedMarkUpkeep {
        +onChunkUnload(ChunkUnloadEvent) void
        +onChunkLoad(ChunkLoadEvent) void
        +atStart(Iterable~World~) void
    }
    class Posture {
        +ask(Pose) void
        +update(BodyPose, boolean, boolean) void
    }
    class BooleanSupplier {
        <<interface>>
    }
    class Appearance
    class Workplaces
    class Worker {
        <<record>>
    }
    class Owner {
        <<interface>>
    }
    FollowSteering ..> Walker
    Approach ..> ApproachState
    Approach ..> Workplaces
    Approach ..> FollowSteering
    WalkToSpot ..> ApproachState
    WalkToSpot --> Stride
    WalkToSpot --> WalkAllowance
    Approach --> WalkAllowance
    Stride <|.. ThroughLeaves
    ThroughLeaves --> TreeHands
    ThroughLeaves ..> FollowSteering
    Sleep ..> FollowSteering
    Sleep --> BedMarks
    BedMarkUpkeep --> BedMarks
    BedMarkUpkeep --> WorldBeds
    BedMarks --> MarkedBeds
    MarkedBeds <|.. WorldBeds
    Posture --> BooleanSupplier
    Appearance --> Posture
    Appearance ..> Sleep
    Posture --> Owner
    Worker --> FollowSteering
    Approach ..> Worker
    WalkToSpot ..> Worker
```

Notice that `WalkToSpot` is not an `Approach`: it reports in `Approach`'s states but has its own rule for being there,
and the stride (plain steering or `ThroughLeaves`) is passed in. Both count their time with the core's
[WalkAllowance](../core/src/main/java/dev/hallonia/spike/core/WalkAllowance.java), which leaves out the ticks in which
the server did not tick the body. `Posture` asks a `BooleanSupplier` whether the companion is asleep: on Paper
`Appearance` passes it `Sleep`'s `isAsleep`, and the core's `SessionCompanion`, which the NeoForge spike uses, passes
one that always says false. Sleeping cannot be asked for by command.

Code: [Steering](../core/src/main/java/dev/hallonia/spike/core/Steering.java),
[SteeredBody](../core/src/main/java/dev/hallonia/spike/core/SteeredBody.java),
[Aim](../core/src/main/java/dev/hallonia/spike/core/Aim.java),
[FollowSteering](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/world/FollowSteering.java),
[Walker](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/world/Walker.java),
[Approach](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/errand/Approach.java),
[WalkToSpot](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/errand/WalkToSpot.java),
[ThroughLeaves](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/errand/ThroughLeaves.java),
[Sleep](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/home/Sleep.java),
[BedMarks](../core/src/main/java/dev/hallonia/spike/core/BedMarks.java),
[BedMark](../core/src/main/java/dev/hallonia/spike/core/BedMark.java),
[MarkedBeds](../core/src/main/java/dev/hallonia/spike/core/MarkedBeds.java),
[WorldBeds](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/home/WorldBeds.java),
[BedMarkUpkeep](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/home/BedMarkUpkeep.java),
[Posture](../core/src/main/java/dev/hallonia/spike/core/Posture.java),
[BodyPose](../core/src/main/java/dev/hallonia/spike/core/BodyPose.java),
[Pose](../core/src/main/java/dev/hallonia/spike/core/Pose.java),
[Workplaces](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/world/Workplaces.java),
[WayRound](../core/src/main/java/dev/hallonia/spike/core/WayRound.java),
[BlockTerrain](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/world/BlockTerrain.java),
[Doors](../core/src/main/java/dev/hallonia/spike/core/Doors.java),
[DoorsOnTheWay](../core/src/main/java/dev/hallonia/spike/core/DoorsOnTheWay.java),
[OpenedDoors](../core/src/main/java/dev/hallonia/spike/core/OpenedDoors.java),
[OwnerPassages](../core/src/main/java/dev/hallonia/spike/core/OwnerPassages.java),
[AskedDoor](../core/src/main/java/dev/hallonia/spike/core/AskedDoor.java),
[ServerDoors](../core/src/main/java/dev/hallonia/spike/core/ServerDoors.java),
[HandDoor](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/world/HandDoor.java),
[WorldDoors](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/world/WorldDoors.java),
[CompanionDoors](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/world/CompanionDoors.java),
[NoWayNotice](../core/src/main/java/dev/hallonia/spike/core/NoWayNotice.java),
[StandingPlace](../core/src/main/java/dev/hallonia/spike/core/StandingPlace.java),
[Terrain](../core/src/main/java/dev/hallonia/spike/core/Terrain.java),
[WayFinder](../core/src/main/java/dev/hallonia/spike/core/WayFinder.java),
[Steps](../core/src/main/java/dev/hallonia/spike/core/Steps.java),
[StraightAhead](../core/src/main/java/dev/hallonia/spike/core/StraightAhead.java),
[Destination](../core/src/main/java/dev/hallonia/spike/core/Destination.java),
[Route](../core/src/main/java/dev/hallonia/spike/core/Route.java),
[Step](../core/src/main/java/dev/hallonia/spike/core/Step.java),
[Cell](../core/src/main/java/dev/hallonia/spike/core/Cell.java),
[StuckSteps](../core/src/main/java/dev/hallonia/spike/core/StuckSteps.java),
[SearchBackoff](../core/src/main/java/dev/hallonia/spike/core/SearchBackoff.java),
[LastStanding](../core/src/main/java/dev/hallonia/spike/core/LastStanding.java),
[NearbyCells](../core/src/main/java/dev/hallonia/spike/core/NearbyCells.java).

### 2.4 Combat and safety

The core's `Fight` picks the nearest attacker, closes in, strikes and says when the shield is up. It sees the game
through two ports: `FightingBody` (the companion's body) and `Foe` (one mob near it). On Paper, `paper.fight.Fight` holds
it for the companion, and `FightingMannequin` and `MobFoe` answer the ports; the shield goes through `ShieldArm`.
`ShieldRule` is a Paper listener that applies a raised shield's block, because Paper's damage event keeps a shield block
only for players. `MobHunting` gives hostile mobs `HuntCompanionGoal`, which makes them pick the companion as a target.
`CubeMobTouch` gives slimes and magma cubes their touch damage against the body, by the core's `CubeTouch`. `HealthWatch` notices lost health.
The core's `Respawn` holds the countdown while the body is dead and brings it back at home (`Home`: the owner's respawn
point, else the world's spawn), or beside an owner away from home, once it is safe: no monster is near that place, and
there is ground there to put it on. Its new body is made by a `BooleanSupplier` that says false when there is
no ground, and it is tried again on a later tick.

```mermaid
classDiagram
    class DemoCompanion
    class BodyPresence
    class Fight {
        +coolDown() void
        +nearestAttacker(Mannequin) Mob
        +engage(Mannequin, FollowSteering, Mob, boolean) void
    }
    note for Fight "paper.fight.Fight, over the core's Fight"
    class FightingMannequin
    class MobFoe
    class ShieldArm {
        +raise(Mannequin) void
        +lower(Mannequin) void
        +isRaised(Mannequin) boolean
    }
    class ShieldRule {
        +onHit(EntityDamageEvent) void
    }
    class MobHunting {
        +onMobEntersWorld(EntityAddToWorldEvent) void
    }
    class HuntCompanionGoal {
        +attachTo(Mob) void
    }
    class CubeMobTouch {
        +tick(Mannequin) void
    }
    class HealthWatch {
        +noteDamageTaken(Mannequin) void
        +noteHealing(Mannequin) void
    }
    class DeathReturn {
        <<interface>>
        +tick() void
    }
    note for DeathReturn "BodyPresence.DeathReturn, the core's"
    class Respawn {
        +tick() void
    }
    class Home {
        <<record>>
    }
    class WorldReturn
    class Companions
    class HungerUpkeep
    class Hunger
    class Owner {
        <<interface>>
    }
    class DemoMode
    DemoCompanion *-- Fight
    DemoCompanion *-- HealthWatch
    DemoCompanion *-- BodyPresence
    DemoCompanion ..> WorldReturn
    WorldReturn ..> Respawn
    BodyPresence --> DeathReturn
    Respawn ..|> DeathReturn
    DemoCompanion ..> ShieldArm
    DemoCompanion ..> CubeMobTouch
    DemoCompanion *-- Hunger
    DemoCompanion *-- HungerUpkeep
    DemoCompanion --> Owner
    Fight --> Owner
    Fight --> Hunger
    Fight ..> FightingMannequin
    Fight ..> MobFoe
    FightingMannequin ..> ShieldArm
    HealthWatch --> HungerUpkeep
    Respawn --> Owner
    WorldReturn ..> Hunger
    Respawn ..> Home
    ShieldRule ..> ShieldArm
    ShieldRule ..> Companions
    HuntCompanionGoal ..> Companions
    MobHunting ..> HuntCompanionGoal
    DemoMode ..> MobHunting
```

Notice that `ShieldRule` and `MobHunting` are event listeners, not parts of `DemoCompanion`: the plugin's start
registers `ShieldRule` in every mode and `DemoMode` registers `MobHunting`: they find companion bodies through the
`Companions` tag.

Code: the core's [Fight](../core/src/main/java/dev/hallonia/spike/core/Fight.java),
[FightingBody](../core/src/main/java/dev/hallonia/spike/core/FightingBody.java),
[Foe](../core/src/main/java/dev/hallonia/spike/core/Foe.java) and
[CubeTouch](../core/src/main/java/dev/hallonia/spike/core/CubeTouch.java); Paper's
[Fight](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/fight/Fight.java),
[FightingMannequin](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/fight/FightingMannequin.java),
[MobFoe](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/fight/MobFoe.java),
[ShieldArm](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/fight/ShieldArm.java),
[ShieldRule](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/fight/ShieldRule.java),
[MobHunting](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/body/MobHunting.java),
[HuntCompanionGoal](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/body/HuntCompanionGoal.java),
[CubeMobTouch](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/fight/CubeMobTouch.java),
[HealthWatch](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/companion/HealthWatch.java),
[Respawn](../core/src/main/java/dev/hallonia/spike/core/Respawn.java),
[WorldReturn](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/home/WorldReturn.java).

### 2.5 Pack, items and screens

`CompanionPack` is the companion's inventory and an `InventoryHolder`. `PackStore` reads and writes its storage rows and
turns them into a core `Stock`. `Items` converts between Bukkit items and `Stock` ids. `PackScreens` handles clicks and
closes on the pack screen. `RequestScreens` opens the "ask them to make something" trade screen and `RequestMenu` builds
its offers from the core `RequestList`. `DispensedArmour` takes armour that a dispenser puts on the body into the pack; on
the mod `CompanionPacks` does (HAL-DEF-42, Tested headless on both in GitHub run 53103259403).

```mermaid
classDiagram
    class CompanionPack {
        +getInventory() Inventory
        +dress(Mannequin) void
        +giveIronKit(Owner, Consumer) List~Moved~
        +showHunger(int, float, boolean) void
        +stockOf(slots) Stock
    }
    class InventoryHolder {
        <<interface>>
    }
    class PackStore {
        +of(CompanionPack) PackStore
        +stock() Stock
        +hasRoomFor(Stock) boolean
    }
    class Stock {
        +add(String, int) void
        +take(String, int) int
    }
    class PackScreens
    class RequestScreens {
        +open(Player, DemoCompanion) void
    }
    class RequestMenu {
        +of(String, CompanionPack, Stock, RecipeBook) RequestMenu
        +title() String
        +choose(int) Optional
    }
    class RequestList {
        +of(Collection, Collection, Stock, Stock, Predicate) List
    }
    class RecipeBook
    class CompanionRoster {
        <<interface>>
    }
    class DemoCompanion
    InventoryHolder <|.. CompanionPack
    PackStore ..> CompanionPack
    PackStore ..> Stock
    CompanionPack ..> Stock
    PackScreens --> CompanionRoster
    PackScreens --> RequestScreens
    PackScreens ..> CompanionPack
    PackScreens ..> DemoCompanion
    RequestScreens ..> RequestMenu
    RequestScreens ..> RecipeBook
    RequestScreens ..> DemoCompanion
    RequestMenu --> RecipeBook
    RequestMenu ..> RequestList
    RequestMenu ..> CompanionPack
    RequestMenu ..> Stock
    DemoCompanion *-- CompanionPack
    RequestMenu ..> PackStore
    RequestList ..> Stock
```

Notice that the pack is turned into a `Stock` (plain ids and counts) before any rule sees it, so the rules in core never
touch a Bukkit item.

A move of an item between two places, into or out of the pack, goes through the core's `GiveBack`, with a `PutBack` that
holds each place the move writes to as it was (`ItemPlaces` makes them from slots, a cursor or a ground item). A throw
puts every place back on its own; if one cannot be put back, `GiveBack.UndoFailed` says so. The companion's moves share
one `ItemMoves`, kept by its pack: after the first `UndoFailed` items are in doubt, and no other move is begun with that
pack, whoever has it; `/companion fresh` ends it, or the companion's own end (Confirmed: the owner, 2026-12-27, "Yes,
finish (Recommended)", issue 450). What does not go this way, among it the hand over of a whole pack and the breaking of
a block, is listed in the [spike's README](../spikes/body-paper/README.md#an-error-halfway-through-an-item-move).

Code: [CompanionPack](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/pack/CompanionPack.java),
[PackStore](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/pack/PackStore.java),
[Items](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/items/Items.java),
[PackScreens](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/PackScreens.java),
[RequestScreens](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/RequestScreens.java),
[RequestMenu](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/RequestMenu.java),
[Stock](../core/src/main/java/dev/hallonia/spike/core/Stock.java),
[RequestList](../core/src/main/java/dev/hallonia/spike/core/RequestList.java).

### 2.6 Crafting and smelting

The decision of what to craft is in core: `CraftPlanner` turns a wanted item, a count and a `Stock` into a `CraftPlan`,
or a refusal with a reason. `FuelRule` says which fuel to use next. The paper side reads the server's recipes into a
`RecipeBook` of core `Formula` and `Smelting` values, then carries the plan out in the pack (`PackCrafter`) or in a
furnace (`SmeltErrand`). When the owner orders one (typed, or chosen on the request screen), `DemoCompanion.take` asks
the errand to tell them one short line, from core `WorkLines`, as a gather does ("Ranger will craft 4 stick."); the
errand says it once, when its own first checks have passed (`TakenOnAnnouncement`), so a job refused at the start is
heard alone. `DemoCompanion.start`, for work given as work, says nothing.

```mermaid
classDiagram
    class Errand {
        <<interface>>
    }
    class CraftErrand {
        +tick(Worker) boolean
    }
    class SmeltErrand {
        +tick(Worker) boolean
    }
    class RecipeBook {
        +ofServer() RecipeBook
        +planner() CraftPlanner
        +smeltingInto(String) Optional
    }
    class PackCrafter {
        +craft(CraftPlan, PackStore, World) Optional~Refusal~
        +refusalFor(CraftPlan, PackStore, World) Optional~Refusal~
    }
    class PackFuel {
        +kindOf(Material) Optional
        +kindsIn(Stock) Set
    }
    class PackStore
    class Approach
    class Report
    class CraftPlanner {
        +plan(String, int, Stock) CraftPlan
        +planDirect(String, int, Stock) CraftPlan
    }
    class CraftPlan {
        +steps List~Step~
        +refusal String
    }
    class Formula {
        <<record>>
    }
    class Smelting {
        <<record>>
    }
    class FuelRule {
        +next(Set) Optional
    }
    Errand <|.. CraftErrand
    Errand <|.. SmeltErrand
    CraftErrand --> RecipeBook
    CraftErrand *-- Approach
    CraftErrand ..> PackStore
    CraftErrand ..> PackCrafter
    CraftErrand ..> CraftPlan
    CraftErrand ..> Report
    SmeltErrand --> RecipeBook
    SmeltErrand --> FuelRule
    SmeltErrand --> Smelting
    SmeltErrand *-- Approach
    SmeltErrand ..> PackStore
    SmeltErrand ..> PackFuel
    SmeltErrand ..> PackCrafter
    SmeltErrand ..> Report
    RecipeBook ..> CraftPlanner
    RecipeBook o-- Formula
    RecipeBook ..> Smelting
    CraftPlanner --> Formula
    CraftPlanner ..> CraftPlan
    CraftPlan ..> Formula
    PackCrafter ..> CraftPlan
    PackCrafter ..> PackStore
    PackCrafter ..> Formula
    PackFuel ..> FuelRule
```

Notice that `CraftPlanner` is handed a function that returns formulas for an item (`RecipeBook.formulasFor`), so core
never reads the server's recipes itself.

Code: [CraftErrand](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/errand/CraftErrand.java),
[SmeltErrand](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/errand/SmeltErrand.java),
[RecipeBook](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/errand/RecipeBook.java),
[PackCrafter](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/errand/PackCrafter.java),
[PackFuel](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/pack/PackFuel.java),
[CraftPlanner](../core/src/main/java/dev/hallonia/spike/core/CraftPlanner.java),
[CraftPlan](../core/src/main/java/dev/hallonia/spike/core/CraftPlan.java),
[Formula](../core/src/main/java/dev/hallonia/spike/core/Formula.java),
[Smelting](../core/src/main/java/dev/hallonia/spike/core/Smelting.java),
[FuelRule](../core/src/main/java/dev/hallonia/spike/core/FuelRule.java).

### 2.7 Gathering wood and crops

`GatherWood` and `HarvestCrops` are errands that work near the owner (`WorkArea`: a search range of 16 blocks, and a far
sight of 48 blocks that is used only to tell the owner where the nearest tree is when none is in range). Each has a step
loop. `GatherWood` goes SEEK, APPROACH, WORK, COLLECT. It builds its own helpers: `TreeHands` (the hand on the block),
`ThroughLeaves` (walking among leaves), `TreeDrops` (what fell), `Felling` (what to do at the trunk) and `Pickup` (what
it picked up). `HarvestCrops` works on one plot at a time and replants.

In SEEK, `GatherWood` takes the nearest tree and asks `TreeChoice` before it walks there. It takes a tree whole or not
at all. `TreeChoice` leaves a tree standing, in this order, when a player has put something on it (`PlayerFixtures`:
torch, lantern, sign, ladder, bee nest, beehive, item frame), when its trunk is tall enough to be kept (`KeptTrees` in
core: 7 logs or more), and when it has a log that cannot be cut from the ground, such as a high branch. The owner is
told why, once. With no tree it may take in range, the owner is also told where the nearest one it could take is, if it
sees one within the far sight, using `Bearing` and `Article`. At the stump `Felling` waits up to a minute
(`SAPLING_WAIT_TICKS`) for a sapling to drop from leaves it cannot reach. `Tree` also gives the trunk height, the number
of logs reachable from the ground, and the owner's word for the kind of tree, and it reads only loaded chunks.

Status: Tested headless (server checks and unit tests). Seen in a client on a played world on 2026-12-05: whole-tree
felling and replanting, a tree with a player's fixture left, a tall tree kept, and the nearest-tree line.

Wood:

```mermaid
classDiagram
    class GatherWood {
        +name() String
        +tick(Worker) boolean
        +pause(Worker) void
    }
    class Pickup {
        +tick(Worker) boolean
        +taken(Predicate) int
    }
    class TreeHands {
        +start(Worker, Block, boolean) void
        +hit(Worker) void
    }
    class ThroughLeaves
    class TreeDrops {
        +fetch(Worker, Tree) boolean
    }
    class Felling {
        +tick(Worker, Tree) Next
        +newTree() void
    }
    class Tree {
        <<record>>
        +nearest(Location, Location, double, Set) Tree
        +logsInReachFromGround(double) int
        +trunkHeight() int
        +kindForOwner() String
    }
    class TreeChoice {
        +refusal(String, Tree, double) Refusal
    }
    class PlayerFixtures {
        +firstOn(Tree) String
    }
    class KeptTrees {
        +isKept(int) boolean
    }
    class Article {
        +of(String) String
    }
    class Bearing {
        <<record>>
        +of(double, double, double, double) Bearing
    }
    class WalkToSpot
    class GatherStop
    class WorkArea {
        +SEARCH_RANGE double
        +FAR_SIGHT double
        +ownerIsFar(Worker) boolean
    }
    class Planting {
        +plant(Worker, Block, Material, BlockData) Result
    }
    class BlockBreaker {
        +start(Worker, Block) Result
        +tick(Worker) Result
    }
    class NearbyDrops
    class Reach {
        +covers(eye, block) boolean
        +coversFromAnywhereWithin(radius, eye, block) boolean
    }
    class Plural
    GatherWood *-- Pickup
    GatherWood *-- TreeHands
    GatherWood *-- ThroughLeaves
    GatherWood *-- TreeDrops
    GatherWood *-- Felling
    GatherWood --> Tree
    GatherWood *-- WalkToSpot
    GatherWood *-- GatherStop
    GatherWood ..> WorkArea
    GatherWood ..> Planting
    GatherWood ..> Plural
    GatherWood ..> TreeChoice
    GatherWood ..> Bearing
    GatherWood ..> Article
    TreeChoice ..> PlayerFixtures
    TreeChoice ..> KeptTrees
    TreeChoice ..> Article
    TreeChoice ..> Plural
    TreeChoice ..> Tree
    PlayerFixtures ..> Tree
    Felling --> TreeHands
    Felling --> TreeDrops
    Felling ..> Tree
    TreeDrops --> TreeHands
    TreeDrops --> ThroughLeaves
    TreeDrops *-- NearbyDrops
    TreeDrops ..> Pickup
    ThroughLeaves --> TreeHands
    TreeHands *-- BlockBreaker
    TreeHands --> Tree
    TreeHands ..> Reach
    Tree ..> Reach
    NearbyDrops ..> Pickup
```

Notice that `GatherWood` creates every helper itself and passes `TreeHands` to the three that need it, so one hand is
shared by walking, felling and fetching. The choice of tree is made once, in `TreeChoice`, before the walk.

Crops and the shared hand:

```mermaid
classDiagram
    class HarvestCrops {
        +name() String
        +tick(Worker) boolean
        +pause(Worker) void
    }
    class Crops {
        +nearestRipe(Location, Location, double, Set) Block
        +isRipe(Block) boolean
        +seedFor(Material) Material
    }
    class Planting
    class BlockBreaker {
        +isBusy() boolean
        +start(Worker, Block) Result
        +tick(Worker) Result
    }
    class ToolHand {
        +hold(Worker, ItemStack) void
        +putAway(Worker) void
    }
    class Toolbelt {
        +bestFor(CompanionPack, Block) ItemStack
        +wear(Worker, ItemStack, float) void
    }
    class ProtectedPlaces {
        <<interface>>
        +canBeAskedAbout(Block) boolean
        +mayGoOnUsing(Block) boolean
        +ignoresClicks() boolean
        +mustWaitToAskAbout(Block) boolean
        +mayBreak(Block) BreakAnswer
        +mayPlant(Block, BlockData, ItemStack) PlantAnswer
    }
    class RefusedWork {
        +refused(Deed) void
        +isTooMuch() boolean
        +note() Optional
    }
    class BreakTime {
        +damagePerTick(hardness, toolSpeed, flags) float
        +ticks(float) int
    }
    class HungerExertion {
        <<enumeration>>
    }
    class Pickup
    class NearbyDrops
    class WalkToSpot
    class GatherStop
    class WorkArea
    HarvestCrops *-- BlockBreaker
    HarvestCrops *-- Pickup
    HarvestCrops *-- NearbyDrops
    HarvestCrops *-- WalkToSpot
    HarvestCrops *-- GatherStop
    HarvestCrops ..> Crops
    HarvestCrops ..> Planting
    HarvestCrops ..> Toolbelt
    HarvestCrops ..> WorkArea
    BlockBreaker *-- ToolHand
    BlockBreaker ..> BreakTime
    BlockBreaker ..> Toolbelt
    BlockBreaker ..> ProtectedPlaces
    BlockBreaker ..> HungerExertion
    Planting ..> ProtectedPlaces
    HarvestCrops *-- RefusedWork
    NearbyDrops ..> Pickup
    Pickup ..> Toolbelt
```

Notice that `BlockBreaker` is the one place where a block is broken: it asks core `BreakTime` how long it takes, asks
the owner's `ProtectedPlaces` whether they may break it, looks at the block again, and charges hunger. `RefusedWork`,
which `GatherWood` has too, counts what the owner may not and ends the errand at the third refusal. `Planting` takes the
seed out of the pack before it asks and gives it back unless it was planted, so that what a listener makes of the plant
in the meantime is paid for. For `GatherWood`, core `LogTally` counts each log once, whoever dropped it.

Code: [GatherWood](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/errand/GatherWood.java),
[HarvestCrops](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/errand/HarvestCrops.java),
[Felling](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/errand/Felling.java),
[Tree](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/world/Tree.java),
[TreeChoice](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/errand/TreeChoice.java),
[PlayerFixtures](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/errand/PlayerFixtures.java),
[TreeHands](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/errand/TreeHands.java),
[TreeDrops](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/errand/TreeDrops.java),
[BlockBreaker](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/errand/BlockBreaker.java),
[Pickup](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/errand/Pickup.java),
[NearbyDrops](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/errand/NearbyDrops.java),
[Planting](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/errand/Planting.java),
[Crops](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/world/Crops.java),
[WorkArea](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/work/WorkArea.java),
[Reach](../core/src/main/java/dev/hallonia/spike/core/Reach.java),
[KeptTrees](../core/src/main/java/dev/hallonia/spike/core/KeptTrees.java),
[BreakTime](../core/src/main/java/dev/hallonia/spike/core/BreakTime.java).

### 2.8 Hunger

The hunger rules are in core and follow the game's rules for a player: `Hunger` holds food level, saturation and
exhaustion and has a `tick`. `HungerRules` holds the constants, `HungerExertion` the cost of each action,
`HungerDifficulty` the starvation limit per difficulty, `HungerAppetite` when to eat. Core classes feed the rules on
both platforms: `HungerUpkeep` charges the body's movement and jumps and applies healing and starvation to its health,
`HealthWatch` charges the hits, `Meal` eats from the pack, and `HungerGauge` has the words of the gauge. They ask the
ports `HungryBody`, `Eater`, `Larder` and `Foods`. Paper's `HungerUpkeep` and `Meal`, drawn below, answer them for the
plugin, and its `CompanionPack.showHunger` draws the gauge. On the mod `Nourishment` (core) holds the parts together for
a `SessionCompanion`, and `HungryMannequin`, `PackLarder`, `FoodItems`, `FoodGauge` and `StoredCondition` answer.

```mermaid
classDiagram
    class Hunger {
        +foodLevel() int
        +exert(HungerExertion) void
        +eat(int, float) void
        +tick(HungerDifficulty, boolean, float, float) HealthChange
        +takeOver(Hunger) void
    }
    class HungerRules {
        +MAX_FOOD int
        +SPRINT_LEVEL int
    }
    class HungerExertion {
        <<enumeration>>
    }
    class HungerDifficulty {
        <<enumeration>>
    }
    class HungerAppetite {
        +wantsFood(int, int, boolean) boolean
        +wantsMedicine(float, float, boolean) boolean
    }
    class HungerUpkeep {
        +tick(Mannequin, FollowSteering) void
        +chargeHit(Mannequin) void
        +describe(Hunger, Mannequin) String
    }
    class Meal {
        +tick(Mannequin) void
        +interrupt(Mannequin) void
        +isEating() boolean
    }
    class HealthWatch
    class HungerCommand
    class Subcommand {
        <<interface>>
    }
    class CompanionPack
    class FollowSteering
    class DemoCompanion
    Hunger ..> HungerRules
    Hunger ..> HungerExertion
    Hunger ..> HungerDifficulty
    HungerAppetite ..> HungerRules
    HungerUpkeep --> Hunger
    HungerUpkeep ..> HungerDifficulty
    HungerUpkeep ..> HungerExertion
    HungerUpkeep ..> HungerRules
    HungerUpkeep ..> FollowSteering
    Meal --> Hunger
    Meal --> CompanionPack
    Meal ..> HungerAppetite
    HealthWatch --> HungerUpkeep
    Subcommand <|.. HungerCommand
    HungerCommand ..> Hunger
    HungerCommand ..> HungerUpkeep
    CompanionPack ..> HungerRules
    DemoCompanion *-- Hunger
    DemoCompanion *-- HungerUpkeep
    DemoCompanion *-- Meal
    DemoCompanion *-- HealthWatch
    DemoCompanion *-- CompanionPack
    DemoCompanion ..> FollowSteering
```

Notice that `Hunger` knows nothing about Minecraft: `HungerUpkeep` maps the world's difficulty to `HungerDifficulty` and
applies the returned health change to the body.

Code: [Hunger](../core/src/main/java/dev/hallonia/spike/core/Hunger.java),
[HungerRules](../core/src/main/java/dev/hallonia/spike/core/HungerRules.java),
[HungerExertion](../core/src/main/java/dev/hallonia/spike/core/HungerExertion.java),
[HungerDifficulty](../core/src/main/java/dev/hallonia/spike/core/HungerDifficulty.java),
[HungerAppetite](../core/src/main/java/dev/hallonia/spike/core/HungerAppetite.java),
[HungerUpkeep](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/companion/HungerUpkeep.java),
[Meal](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/pack/Meal.java),
[HungerCommand](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/HungerCommand.java).

### 2.9 Commands

`CompanionCommand` is the `/companion` executor. It handles the body commands itself (follow, hold, come, swing, pose,
skin, kit, pack, trade, mob) and the commands for the backlog (backlog, resume, drop), which go to the companion's
`Workload` (`DemoCompanion.workload()`). `fresh` asks the roster to end the companion and give the player a new one; it
takes an operator, like `mob`. Every command but `fresh`, `come` and `ask` is first answered by what
`DemoCompanion.presence()` says: a companion that has not arrived yet, with no body ever (`NOT_ARRIVED`), gets the wait,
`Arrival.waitingLine` with their name, and a companion whose body is away with an unloaded area (`AWAY`) gets "Ranger is
too far away"; `come` is asked first, since with its body unloaded far off it is how the owner fetches it. Each
behaviour brings its own command as a `Subcommand` in a file of its own: hunger, craft, smelt, gather.
`CompanionCommand` keeps them in a map, shows their usage in the help, and offers their options for tab completion.

The mod has two commands, `/companion follow` and `/companion hold` (the owner, 2026-12-31), in its
[CompanionCommands](../spikes/body-neoforge/src/main/java/dev/hallonia/spike/CompanionCommands.java). Both platforms ask
the core whether an order is taken and what the owner is told if not (`BodyPresence.whyNoOrderIsTaken`). Tested headless
on the mod in GitHub run 53103259403: the two checks of
the commands, among them the answer for a body with no ground.

```mermaid
classDiagram
    class CompanionCommand {
        +onCommand(sender, command, label, args) boolean
        +onTabComplete(sender, command, alias, args) List
    }
    class TabExecutor {
        <<interface>>
    }
    class Subcommand {
        <<interface>>
        +usage() String
        +run(Player, DemoCompanion, List) Optional~TypedOrder~
        +options() List
    }
    class HungerCommand
    class CraftCommand
    class SmeltCommand
    class GatherCommand
    class ItemWords {
        <<record>>
        +read(Player, List, int, String) ItemWords
    }
    class CompanionRoster {
        <<interface>>
    }
    class RequestScreens
    class DemoCompanion
    class Arrival
    class CompanionOrders
    class GatherWood
    class HarvestCrops
    class CraftErrand
    class SmeltErrand
    TabExecutor <|.. CompanionCommand
    CompanionCommand ..> Arrival
    CompanionCommand --> CompanionRoster
    CompanionCommand --> RequestScreens
    CompanionCommand --> Subcommand
    CompanionCommand ..> DemoCompanion
    CompanionCommand ..> HungerCommand
    CompanionCommand ..> CraftCommand
    CompanionCommand ..> SmeltCommand
    CompanionCommand ..> GatherCommand
    Subcommand <|.. HungerCommand
    Subcommand <|.. CraftCommand
    Subcommand <|.. SmeltCommand
    Subcommand <|.. GatherCommand
    Subcommand ..> DemoCompanion
    CraftCommand ..> ItemWords
    CraftCommand ..> CraftErrand
    SmeltCommand ..> ItemWords
    SmeltCommand ..> SmeltErrand
    GatherCommand ..> CompanionOrders
    CompanionOrders ..> GatherWood
    CompanionOrders ..> HarvestCrops
```

Notice that a new behaviour adds one `Subcommand` class and one entry in `CompanionCommand`'s map, and the command class
itself does not change shape.

Code: [CompanionCommand](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/CompanionCommand.java),
[Subcommand](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/Subcommand.java),
[CraftCommand](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/CraftCommand.java),
[SmeltCommand](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/SmeltCommand.java),
[GatherCommand](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/GatherCommand.java),
[CompanionOrders](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/CompanionOrders.java),
[HungerCommand](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/HungerCommand.java),
[ItemWords](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/items/ItemWords.java).

### 2.10 The headless check harness

The harness lives in `src/headless`. It is compiled after main and is only in the checks' JAR. The plugin starts in
main's `CompanionPlugin`, which reads the system property `hallonia.spike.mode`: with none it makes the normal start,
with `demo` the demo ([the design](design/normal-start.md)). In both it first takes back the operator rights a stop left
(`DemoMode.takeBackRightsLeftFromAStop`, which needs no settings and no demo), then starts the AI loop and `DemoMode`
and registers `ShieldRule`. `SpikePlugin`, the start class of the checks' JAR, extends it by the mode `checks`: there it
registers `ShieldRule`, builds a `SpikeRun` over `Checks.all()` and runs it every tick. `SpikeRun` gives each `Check`
its own `Arena`, runs up to 130 of them at a time, each started in the list's order once its arena's chunks tick, writes
`spike-results.tsv` and stops the server. When that server has ended, `demo_start_check.py` starts it twice in `demo`
mode, because no check inside a server can call the demo's own start, and adds a row for each start to the results. A
Gradle task (`headlessChecks`) then compares the results with `expected-results.tsv`.

```mermaid
classDiagram
    class CompanionPlugin {
        +onEnable() void
        +onDisable() void
    }
    class SpikePlugin
    class JavaPlugin
    class SpikeRun {
        +tick() void
    }
    class Check {
        <<interface>>
        +id() String
        +claim() String
        +start(Arena) void
        +tick(Arena, int) Outcome
    }
    class Checks {
        +all() List~Check~
    }
    class Arena {
        +build() void
        +cleanup() void
    }
    class DemoMode
    class ShieldRule
    class CraftChecks
    class GatherChecks
    class DemoChecks
    class TriageChecks
    class ArrivalChecks
    class WayRoundChecks
    class WayTerrainChecks
    class FollowFarChecks
    JavaPlugin <|-- CompanionPlugin
    CompanionPlugin <|-- SpikePlugin
    SpikePlugin ..> SpikeRun
    SpikePlugin ..> Checks
    CompanionPlugin *-- DemoMode
    CompanionPlugin ..> ShieldRule
    SpikePlugin ..> ShieldRule
    SpikeRun o-- Check
    SpikeRun *-- Arena
    Checks ..> Check
    Checks ..> CraftChecks
    Checks ..> GatherChecks
    Checks ..> DemoChecks
    Checks ..> TriageChecks
    Checks ..> ArrivalChecks
    Checks ..> WayRoundChecks
    Checks ..> WayTerrainChecks
    Checks ..> FollowFarChecks
```

Notice that `Checks.all()` is the one registry: each group class adds its checks there, in the order each gets its
arena.

Checks that need a companion run it beside scripted stand-ins, so no player has to be online:

```mermaid
classDiagram
    class Check {
        <<interface>>
    }
    class ScriptedCompanionCheck {
        <<abstract>>
        +startCompanion(Arena, double, double) void
        +observe(Arena, int, List) Outcome
    }
    class StandInOwner {
        +moveTo(Location) void
        +lieIn(Block) void
        +told() List
    }
    class StandInPlayer {
        +asPlayer() Player
    }
    class Owner {
        <<interface>>
    }
    class DemoCompanion
    class CraftChecks
    class GatherChecks
    class DemoChecks
    class TriageChecks
    class ArrivalChecks
    class WayRoundChecks
    class FollowFarChecks
    Check <|.. ScriptedCompanionCheck
    Owner <|.. StandInOwner
    ScriptedCompanionCheck *-- StandInOwner
    ScriptedCompanionCheck *-- DemoCompanion
    CraftChecks ..> ScriptedCompanionCheck
    GatherChecks ..> ScriptedCompanionCheck
    DemoChecks ..> ScriptedCompanionCheck
    TriageChecks ..> ScriptedCompanionCheck
    TriageChecks ..> GatherChecks
    ArrivalChecks ..> ScriptedCompanionCheck
    WayRoundChecks ..> ScriptedCompanionCheck
    FollowFarChecks ..> WayRoundChecks
    DemoChecks ..> StandInPlayer
```

The check groups are drawn as depending on `ScriptedCompanionCheck` because their private nested check classes extend
it; the outer classes do not. `FollowFarChecks` depends on `WayRoundChecks` because its nested checks extend
`WayRoundChecks.Following`, which extends `ScriptedCompanionCheck`. `WayTerrainChecks` has no companion: its checks ask
`BlockTerrain` directly. Notice that `StandInOwner` implements the production `Owner` interface, which is why
`DemoCompanion` runs unchanged under test.

The other check groups, each a class with a static `all()` that `Checks.all()` adds:

| Group | What it checks (read from the names of its checks) | File |
|---|---|---|
| `TargetingChecks` | how mobs pick the companion as a target | [TargetingChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/TargetingChecks.java) |
| `MovementChecks` | walking, obstacles, knockback, the push of one hit and the slide after walking, each against the game's rule | [MovementChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/MovementChecks.java) |
| `CombatChecks` | damage and retaliation, attack attribute, armour | [CombatChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/CombatChecks.java) |
| `DemoBodyChecks` | swing, pose, screens, follow over a wall, the worn pack row | [DemoBodyChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/DemoBodyChecks.java) |
| `ItemUseChecks` | shield and eating | [ItemUseChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/ItemUseChecks.java) |
| `PluginRuleChecks` | the plugin's own rules: meal, sleep spot, slime touch | [PluginRuleChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/PluginRuleChecks.java) |
| `SleepWalkChecks`, `SleepPlaceChecks` | lying down by walking to a bed and lying down from beside it (eleven checks and twelve, issue 44, changed with issue 417: the floor is a post to guard; their shared scene is `SleepScene`) | [SleepWalkChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/SleepWalkChecks.java), [SleepPlaceChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/SleepPlaceChecks.java) |
| `NightGuardChecks` | the night by the owner's 2026-12-26 ruling: a bed 28 blocks away, no pursuit past the leash, a monster near the only bed or near the companion as it gets there, a second bed after one out of reach, to bed once the monster has gone and on guard while it stays, a monster 8 blocks below and one 4 below, a bed tried again after it got stuck, the sleeping pose only in a marked bed, two guards at two posts (twelve checks, issue 417) | [NightGuardChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/NightGuardChecks.java) |
| `BedMarkChecks` | a bed given back when its sleeper no longer can: removed while its area is away, asleep in a second bed, a hard stop, a record from another chunk; the bed replaced and slept in by another, and the companion called away from it (seven checks, issue 44) | [BedMarkChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/BedMarkChecks.java) |
| `DemoChecks` | fight, sleep, safe return, pose, errand runs, and where the body appears on joining (fifteen checks, three of them the setting: read from the file, reaching a join from the file, and passed in) | [DemoChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/DemoChecks.java) |
| `HungerChecks` | hunger scenarios | [HungerChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/HungerChecks.java) |
| `CraftChecks` | crafting, smelting, fuel order, the request menu | [CraftChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/CraftChecks.java) |
| `GatherChecks` | gathering wood and crops | [GatherChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/GatherChecks.java) |
| `TriageChecks` | order triage and the backlog: fourteen checks registered, built in the arena (conjured by command in the headless arena) | [TriageChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/TriageChecks.java) |
| `ArrivalChecks` | where the body is put and where it comes back, sixteen checks registered: ground under a hovering owner (`JoinsOnGroundUnderHoveringOwner` and `ReturnsOnGroundAfterKill`, both on a base class `HoveringOwner`), waiting for ground, facing a wall, the return at the respawn point, an unloaded body waiting where it stood, `come` and the notices | [ArrivalChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/ArrivalChecks.java) |
| `WayRoundChecks` | following and going round: a fenced yard, no way, a step jumped, gates, thin and low walls, a fence on a base, a drop off a slab, searching less often, and what closing in does to a way round; seventeen checks | [WayRoundChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/WayRoundChecks.java) |
| `WayTerrainChecks` | what `BlockTerrain` answers about thin and low shapes, asked directly: two checks | [WayTerrainChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/WayTerrainChecks.java) |
| `FollowFarChecks` | following far off on foot: a long walk on open ground and round a wall, cannot keep up, a body unloaded as its owner went; four checks | [FollowFarChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/FollowFarChecks.java) |

The table is a selection. `Checks.all` registers 67 groups with `addAll` and one more check,
`SavedBodyChecks.atTheStart()`, and holds the full list in run order; the groups from `LoopChecks` onward are not in the
table.

Other files: [Check](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/Check.java),
[Checks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/Checks.java),
[SpikeRun](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/SpikeRun.java),
[Arena](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/Arena.java),
[SpikePlugin](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/SpikePlugin.java),
[ScriptedCompanionCheck](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/ScriptedCompanionCheck.java),
[StandInOwner](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/StandInOwner.java),
[StandInPlayer](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/StandInPlayer.java).

The unit tests of core are separate: plain JUnit tests under
[core/src/test](../core/src/test/java/dev/hallonia/spike/core), run by `gradlew check` with no server.

### 2.11 The NeoForge spike

The NeoForge spike proves the companion body claims on a headless NeoForge server. It is a mod (`SpikeMod`) that runs
`Checks.all()` through a `SpikeRun` on a server tick event. It has its own copies of `Check`, `SpikeRun` and `Arena`,
written against Minecraft's own types. Decision 0002 records why they are copied and not shared. It uses the shared core
and its own adapters, and does not use the Paper adapter.

```mermaid
classDiagram
    class SpikeMod {
        +SpikeMod(IEventBus)
    }
    class SpikeRun {
        +tick() void
    }
    class Checks {
        +all() List~Check~
    }
    class Check {
        <<interface>>
        +id() String
        +claim() String
        +tick(Arena, int) Outcome
    }
    class Arena
    SpikeMod *-- SpikeRun
    SpikeMod ..> Checks
    SpikeRun ..> Check
    SpikeRun ..> Arena
    Checks ..> Check
```

Notice that the structure copies the Paper harness (`SpikeMod` plays the part of `SpikePlugin`), and the NeoForge spike
holds its checks and the play start's handlers, which drive the core's session (`CompanionSession`): a player who joins
gets one companion, who stands beside them, or where they stood when their owner left if the owner joins again within 16
blocks of it and within 30 minutes (decision 38, as on Paper), follows them on foot and sneaks with them. The rest is
[the body on NeoForge](neoforge-body-design.md), slice by slice.

Code: [SpikeMod](../spikes/body-neoforge/src/main/java/dev/hallonia/spike/SpikeMod.java),
[SpikeRun](../spikes/body-neoforge/src/main/java/dev/hallonia/spike/SpikeRun.java),
[Checks](../spikes/body-neoforge/src/main/java/dev/hallonia/spike/Checks.java),
[Check](../spikes/body-neoforge/src/main/java/dev/hallonia/spike/Check.java),
[Arena](../spikes/body-neoforge/src/main/java/dev/hallonia/spike/Arena.java).

### Small helpers

Classes that sit in no diagram of their own, or are used by many:

| Class | Where | What it does |
|---|---|---|
| [Plural](../core/src/main/java/dev/hallonia/spike/core/Plural.java) | core | "1 log", "2 logs" for chat lines (used by `GatherWood`, `HarvestCrops`, `TreeChoice`, `TriageLines`, `CompanionOrders`, `DemoMode`) |
| [FoodWords](../core/src/main/java/dev/hallonia/spike/core/FoodWords.java) | core | a food's id in words after a count: "golden apple", "golden apples" (used by `HungerCommand`, for its give line) |
| [Article](../core/src/main/java/dev/hallonia/spike/core/Article.java) | core | puts "a" or "an" in front of a noun for chat lines (used by `GatherWood`, `TreeChoice`) |
| [BedSide](../core/src/main/java/dev/hallonia/spike/core/BedSide.java) | core | which cells are beside a bed and nearest a body, whether a body has arrived in one, and when there is no way to it (used by `Sleep`; unit tests in `BedSideTest`) |
| [SpawnProtection](../core/src/main/java/dev/hallonia/spike/core/SpawnProtection.java), [BuildMode](../core/src/main/java/dev/hallonia/spike/core/BuildMode.java) | core | the square round the world's spawn that is kept from players who are no operators, and what a game mode lets a player use, break and place (`SpawnProtectionTest`, `BuildModeTest`) |
| [BedReach](../core/src/main/java/dev/hallonia/spike/core/BedReach.java), [NightBeds](../core/src/main/java/dev/hallonia/spike/core/NightBeds.java), [BedVerdict](../core/src/main/java/dev/hallonia/spike/core/BedVerdict.java), [MonsterClearance](../core/src/main/java/dev/hallonia/spike/core/MonsterClearance.java), [GuardPosts](../core/src/main/java/dev/hallonia/spike/core/GuardPosts.java), [SearchTurns](../core/src/main/java/dev/hallonia/spike/core/SearchTurns.java), [WayTurns](../core/src/main/java/dev/hallonia/spike/core/WayTurns.java) | core | the 30 blocks a free bed is looked for within, which beds are still tried on a night and when it looks again (`NightBedsTest`), what follows once its owner was asked about a bed (`BedVerdictTest`), how near a monster is near: within 10 blocks each way of where a companion comes back, and within 10 sideways and 5 up or down of a bed or of the companion that goes to it, the posts where companions stand guard, one for each, and one scan of the beds' range on a tick of the server, for all worlds (used by `Sleep`, `Respawn`; unit tests in `NightRulesTest`), and the turns at the search for a way: five start on a tick, in the order they asked (`WayRound`; unit tests in `WayTurnsTest`) |
| [Compass](../core/src/main/java/dev/hallonia/spike/core/Compass.java) | core | the way from one place to another as one of eight compass words (used by `Bearing`) |
| [Bearing](../core/src/main/java/dev/hallonia/spike/core/Bearing.java) | core | how many blocks away and which way a place lies from the owner, for chat lines (used by `GatherWood`, `TriageLines`) |
| [DiscColumns](../core/src/main/java/dev/hallonia/spike/core/DiscColumns.java) | core | the columns of a disc round a centre, in the order a search visits them (used by `Tree`, `Crops`) |
| [Cell](../core/src/main/java/dev/hallonia/spike/core/Cell.java) | core | the block a body's feet are in, by whole-block coordinates; the unit the way-finding works in (used by `WayFinder`, `Steps`, `Terrain`, `Destination`, `Route`, `Step`, `LastStanding`, `NearbyCells`, `WayRound`, `StandingPlace`) |
| [NearbyCells](../core/src/main/java/dev/hallonia/spike/core/NearbyCells.java) | core | the cells round a spot, or within a reach of where one stands, nearest first, for finding the nearest place a body can stand (used by `StandingPlace`) |
| [JoinRule](../core/src/main/java/dev/hallonia/spike/core/JoinRule.java) | core | where a joining companion is aimed: the rule of decision 38, its table and its clock (used by `DemoMode`, `CompanionSession`, `Arrival`) |
| [CompanionSettings](../core/src/main/java/dev/hallonia/spike/core/CompanionSettings.java) | core | the `companion` section of the settings file: `kept-place-minutes` (used by `JoinRule`) and `second-login-wait-seconds` (0 to 600, default 120; given to the session as how long a second login's leave keeps the companion), and `book-shows-places-and-words` (default true; used by `/companion book`) |
| [HorizontalDistance](../core/src/main/java/dev/hallonia/spike/core/HorizontalDistance.java) | core | distance straight across, which following, the work area's leash, the join rule and `NearbyCells` measure with (`Tree` and `Crops` take their columns from `DiscColumns`, by the same measure) |
| [WholeNumbers](../core/src/main/java/dev/hallonia/spike/core/WholeNumbers.java) | core | a whole number in a range, for both settings readers |
| [LogText](../core/src/main/java/dev/hallonia/spike/core/LogText.java) | core | text from outside made safe for the server's log, for both settings readers and the loop's lines |
| [Home](../core/src/main/java/dev/hallonia/spike/core/Home.java) | core | the owner's respawn point, else the world's spawn: where a body comes back after dying unless its owner is away from home (`ReturnPlace`) (used by `HomeArrival`, `Respawn`) |
| [RespawnPoint](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/owner/RespawnPoint.java) | paper | an owner's bed or respawn anchor, and how the owner is told of it (given by `Owner.respawnPoint()`, used by `WorldReturn`, which makes the core's `Home` of it) |
| [CompanionSettingsFile](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/settings/CompanionSettingsFile.java) | paper | reads the `companion` section into `CompanionSettings` |
| [OwnerLines](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/owner/OwnerLines.java) | paper | an item line as a component the player's client names in their own language, and as flat text for a stand-in owner |
| [Items](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/items/Items.java) | paper | item and material ids, bundles and empty stacks (`CompanionPack.stockOf` makes the `Stock` of a slot array) |
| [Skins](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/body/Skins.java) | paper | built-in and player skins for the body |
| [Workplaces](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/world/Workplaces.java) | paper | finds the nearest crafting table or furnace, and the middle of a block |
| [AskedPlaces](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/player/AskedPlaces.java) | paper | asks the other plugins, in the owner's name, whether a block may be used, broken or planted |
| [GameLimits](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/owner/GameLimits.java) | paper | what the game itself refuses the owner before any event: the spawn's protection and their game mode (`GameLimitsTest`) |
| [RespawnPointKept](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/player/RespawnPointKept.java) | paper | keeps the owner's respawn point while a click on a bed is asked about, by cancelling `PlayerSetSpawnEvent` |
| [RefusedWork](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/errand/RefusedWork.java) | paper | what a gathering job was refused, and when that ends it |
| [ItemWords](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/items/ItemWords.java) | paper | an item name and a count read from a command |

## 3. One flow end to end: gather wood, up to the companion's report

A player types `/companion gather wood 8`. The command finds `GatherCommand` in its map, which hands the order to
`CompanionOrders`, which starts a `GatherWood` errand through the companion's `Workload`. From then on the server's
per-tick timer drives it through `DemoMode.tick()`, until the count is reached and the errand reports to the owner.

```mermaid
sequenceDiagram
    participant Player
    participant CC as CompanionCommand
    participant GC as GatherCommand
    participant CO as CompanionOrders
    participant DC as DemoCompanion
    participant W as Workload
    participant CE as CurrentErrand
    participant DM as DemoMode
    participant GW as GatherWood
    participant F as Felling
    participant TH as TreeHands
    participant GS as GatherStop
    participant Owner
    Player->>CC: /companion gather wood 8
    CC->>CC: onCommand then runBehaviourCommand
    CC->>GC: run(player, companion, words)
    GC->>CO: apply(companion, GATHER, arguments, TYPED)
    CO->>GW: new GatherWood(count)
    CO->>DC: schedule(errand)
    DC->>W: schedule(errand)
    W->>CE: start(newErrand, worker)
    CE->>GW: name()
    W-->>DC: Optional of WorkOutcome
    DC-->>CO: Optional of WorkOutcome
    opt the order was carried out
        CO->>DC: tellOwner("Ranger will gather 8 logs ...")
        DC->>Owner: tell("Ranger will gather 8 logs ...")
    end
    loop every server tick
        DM->>DC: tick() through TickGuard
        DC->>DC: each part through TickParts; restOrFollow()
        DC->>W: work()
        W->>CE: work(worker)
        CE->>GW: tick(worker)
        GW->>GW: pickup.tick, then WorkArea.ownerIsFar
        alt owner too far, or no tree in range when seeking
            GW->>GS: report(worker, putAway, code, why, tallyForLog, tallyForOwner)
            GS->>Owner: tell("Ranger has stopped gathering wood ...")
            GS-->>GW: ErrandEnding
            GW->>GW: keeps the ending
            GW-->>CE: false
            CE->>CE: say "errand finished: gather wood"
            CE->>GW: ending()
            GW-->>CE: ErrandEnding
        else seek, approach, work or collect
            GW->>GW: when seeking, TreeChoice.refusal(name, tree, eyeHeight) before it walks
            GW->>F: tick(worker, tree)
            F->>TH: start(worker, log, true) or hit(worker)
            opt count reached
                GW->>GS: report(worker, putAway, code, why, tallyForLog, tallyForOwner)
                GS-->>GW: ErrandEnding
                GW->>GW: keeps the ending
                GW-->>CE: false
            end
        end
    end
```

Notice that `CurrentErrand.work` drops the errand when `tick` returns false, and that `GatherStop.report` returns the
`ErrandEnding`, not a flag: `GatherWood.stop` keeps it and returns false from `tick`, so reporting is what ends the
errand, and `CurrentErrand` then reads the ending for the finished outcome.

Methods and lines, from the code:

| Step | Method | File |
|---|---|---|
| Command is looked up | `CompanionCommand.runBehaviourCommand` calls `subcommand.run` | [CompanionCommand](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/CompanionCommand.java) |
| Errand is started | `GatherCommand.run` calls `companion.start(new GatherWood(count))` | [GatherCommand](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/GatherCommand.java) |
| Errand is weighed and held | `DemoCompanion.start` calls `take`, which calls `Workload.schedule` and escalates an errand the table cannot weigh; `CompanionOrders.gather` calls `DemoCompanion.schedule`, which calls `Workload.schedule` without that escalation. `Workload.schedule` asks `Triage` and, for a free hand, calls `CurrentErrand.start` | [DemoCompanion](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/DemoCompanion.java), [Workload](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/workload/Workload.java), [CurrentErrand](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/workload/CurrentErrand.java) |
| Per tick | `DemoMode.tick` calls the core's `CompanionSession.tick`, which runs each companion's tick inside its `TickGuard`; on Paper and on the mod (the core's `SessionCompanion`) the companion's tick runs its parts through `TickParts`, so a part that throws does not stop the others and the first throw leaves at the end of the tick (#269, step 1) | [DemoMode](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/DemoMode.java) |
| Per tick | `CompanionPlugin.startCompanions` schedules `demo::tick` every tick | [CompanionPlugin](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/CompanionPlugin.java) |
| Tree choice | `GatherWood.seek` calls `TreeChoice.refusal` before it walks to a tree | [TreeChoice](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/errand/TreeChoice.java) |
| Work step | `GatherWood.tick` switches on SEEK, APPROACH, WORK, COLLECT | [GatherWood](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/errand/GatherWood.java) |
| At the trunk | `Felling.tick` calls `TreeHands.start` or `hit` | [Felling](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/errand/Felling.java), [TreeHands](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/errand/TreeHands.java) |
| Report | `GatherWood.stop` calls `GatherStop.report` | [GatherStop](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/errand/GatherStop.java) |

## 4. Platform differences

Every place where Paper and NeoForge differ carries a tag in the comment beside the code, in both spikes. The tags are
written to be collected by a script.

```
@platform.paper <topic>: what the Paper adapter does or needs
@platform.neoforge <topic>: what the NeoForge adapter does or needs
@platform.both <topic>: a game behaviour that both adapters have to handle
```

Rules, from the [Paper spike README](../spikes/body-paper/README.md#platform-notes-in-the-code):

- The topic is lower-case words joined by hyphens, for example `shield-block`. The Paper note and the NeoForge note for
  one difference use the same topic. That pairs them.
- A tag sits beside the code that does the thing. Where only one platform has that code so far, both tags go beside it.
- Each note ends with how far it is proven: Tested, Seen in a client, Read from code, Untested, or Not built.
- A change that adds or alters a difference updates its tags in the same commit.

The script [platform_notes.py](../spikes/platform_notes.py) collects the tags and reports a topic that has a note for
only one platform. It exits 1 on a malformed tag or a one-sided topic, and CI runs it. Run it as the README says:

```
python spikes/platform_notes.py spikes/body-paper/src core/src spikes/body-neoforge/src spikes/body-neoforge/paper_world_to_vanilla.py > platform-notes.md
```

Where the tags are on main (each cell is the number of lines in the file that carry an `@platform` tag; examples are
topics seen in those files):

| File | Tagged lines | Example topics |
|---|---|---|
| `CompanionBody`, `Companions`, `BodyEntry`, `SavedBodies`, `SummonRefusal` | 4, 1, 2, 2, 1 | `attack-attribute`, `body-refused` (NeoForge: in `MannequinMaker`), `not-saved`, `body-entry`, `summon-refusal`, `hidden-description`, `companion-tag` (NeoForge: built and tested headless, in the mod's `BodyEntry`, `SummonRefusal`, `MannequinMaker` and `Companions`, with the core's `HeldBodies`: the set of held ids, the refusal at entry of a tagged entity that comes from a save or whose id is not held, and the refusal of a tagged mannequin's summon before it runs; Paper: `body-entry` built in `BodyEntry`, for mannequins only, and tested headless; `body-entry-saved` built in `SavedBodies` and tested headless; `summon-refusal` built in `SummonRefusal`, which reads the command's text with the core's `SummonText`, for the forms people type, and tested headless) |
| `WorldGround`, `Locations`, `ReachablePlace`, `PlayerFixtures` | 3, 1, 2, 2 | `home-world-loaded`, `ground-chunk-loaded`, `standing-near`, `join-world`, `standing-reach`, `tree-fixtures` (NeoForge: `ground-chunk-loaded` and `standing-near` built in `LevelGround`, `join-world` in `Levels`, `home-world-loaded` in `LevelReturn`; the other two Not built) |
| `WorldBeds`, `BedMarkUpkeep` | 4, 4 | `bed-mark-record`, `bed-slept-in`, `bed-mark-unload`, `bed-mark-load` (NeoForge: Not built) |
| `FollowSteering`, `Walker`, `Sleep` | 12, 2, 3 | `jump-when-blocked`, `way-round`, `keep-up-reach`, `put-body`, `turn`, `sprint`, `sprint-like-a-player`, `walk`, `sleep` (NeoForge, in the mod's `MannequinBody` and `InputWalker`: `way-round`, `jump-when-blocked`, `walk`, `sprint-like-a-player` and `keep-up-reach` tested headless (GitHub run 53073703827, and 53077029701 with shut doors read as opened, 5 of 5 each; swimming up, ice and the pace in water and air included); `turn` built, not tested headless; `refusal-clock` built in its `CompanionDoors` and tested headless, GitHub run 53077029701; `put-body` Not built) |
| `WayRound` (in core), `BlockTerrain` | 6, 10 | `stuck-clock`, `stuck-world`, `in-the-air`, `way-terrain`, `way-terrain-chunk`, `standing-place`, `standing-within-a-chunk`, `harmful-blocks`, `water-cell` (NeoForge: `way-terrain`, `way-terrain-chunk`, `harmful-blocks`, `water-cell` and `way-terrain-opened` built, in `LevelTerrain`, the last tested headless, GitHub run 53077029701; `standing-place` and `standing-within-a-chunk` Not built) |
| `LevelTerrain` (NeoForge) | 5 | `way-terrain`, `way-terrain-chunk`, `harmful-blocks`, `water-cell`, `way-terrain-opened`, all built, the last tested headless, GitHub run 53077029701 |
| `HandDoor`, `LevelDoors`, `CompanionDoors`, `DoorChecks` (NeoForge) | 1, 7, 2, 1 | `hand-doors`, `doors`, `listener-throws`, `owner-opens-a-door`, `refusal-clock`, and, for a door only, `protected-places`, `spawn-protection`, `game-mode-limits`, `held-tools`; `stand-in-player`; built, and tested headless in GitHub run 53077029701 but for `spawn-protection` and a real protection mod |
| `PlayerOwner`, `LevelGround`, `Levels`, `MannequinBody`, `InputWalker`, `MannequinMaker`, `Skins`, `Companions`, `BodyEntry`, `SummonRefusal`, `MannequinChecks`, `BodyMadeAsItsChunkBecomesFullCheck`, `PresenceSlowsRemakingCheck`, `PresenceWaitsWhileRefusedCheck` (NeoForge) | 2, 2, 1, 11, 2, 6, 1, 1, 1, 1, 1, 1, 1, 1 | `owner`, `respawn-point`, `ground-chunk-loaded`, `standing-near`, `join-world`, `unloaded-body`, `body-health`, `body-removal`, `body-place`, `pose-asked`, `pose`, `body-made-at`, `name-plate`, `hidden-description`, `skin`, `companion-tag`, `not-saved`, `body-entry`, `summon-refusal`, `chunk-unload-by-scene`, `chunk-full-by-scene`, `body-refused`, and for the walking `way-round`, `push-once-per-age`, `keep-up-reach`, `turn`, `jump-when-blocked`, `walk`, `sprint-like-a-player`; built, and tested headless but for `owner` against a real player, `push-once-per-age` and `turn`; `walk`, `jump-when-blocked`, `sprint-like-a-player` and `keep-up-reach` Tested in GitHub run 53073703827, the maker's `listener-throws` in 53077029701, `respawn-point` in 53079240361 |
| `ShieldArm`, `ShieldRule` | 3, 2 | `shield-raise`, `shield-wear`, `shield-block` |
| `HuntCompanionGoal`, `MobHunting`, `CubeMobTouch` | 1, 4, 3 | `mob-targeting`, `mob-enters-world`, `brain-mobs`, `slime-touch` |
| `MannequinBody`, `MannequinMaker`, `Appearance` | 6, 2, 2 | `unloaded-body`, `body-removal`, `body-health`, `body-place`, `pose-asked`, `pose`, `body-made-at`, `name-plate`, `arm-swing` (NeoForge: all but `arm-swing` built, in the mod's `MannequinBody` and `MannequinMaker`) |
| `MobFoe` | 4 | `defend-pets`, `strike` |
| `LevelFoe`, `MannequinFighter`, `FightChecks`, `ShieldArm`, `MobHunting`, `HuntCompanionGoal`, `CubeMobTouch`, `BareBodyFightChecks` (NeoForge) | 2, 1, 1, 2, 2, 1, 1, 1 | `defend-pets`, `strike`, `attack-attribute`, `defend-pets-checks`, `shield-raise`, `shield-block`, `mob-enters-world`, `brain-mobs`, `mob-targeting`, `slime-touch`, `mob-spawn-route`: built, and tested headless in GitHub run 53082608062 but for `brain-mobs`, left out, and LIM-29's listener at the shield |
| `Pickup` | 5 | `item-pickup`, `item-thrower` |
| `HandDoor`, `WorldDoors`, `CompanionDoors` | 2, 2, 2 | `hand-doors`, `doors`, `owner-opens-a-door` (NeoForge: built in the mod's `HandDoor`, `LevelDoors` and `CompanionDoors`, Tested headless, GitHub run 53077029701) |
| `BlockBreaker`, `AskedPlaces`, `Crops`, `Planting`, `Tree`, `Workplaces` | 9, 12, 2, 4, 4, 2 | `tree-search`, `tree-sight` (Tree; NeoForge: Not built), see the tags in each file |
| `GameLimits` | 4 | `spawn-protection`, `game-mode-limits` (NeoForge: built for doors only, in `LevelDoors`) |
| `LoadedColumn` | 2 | `way-terrain-chunk`: the one loaded test for the searches round a companion and for a block found earlier read again (NeoForge: Not built) |
| `HungerUpkeep`, `Meal`, `PackCrafter`, `PackFuel` | 7, 2, 2, 2 | see the tags in each file; what is the same on both platforms is in the core's classes of the same names |
| `HungryMannequin`, `FoodItems` (NeoForge) | 7, 2 | `hunger-movement`, `hunger-jump`, `hunger-effect`, `hunger-hit-cost`, `hunger-health`, `hunger-world-rules`, `eating`, `food-values`, `food-remainder`: built, and tested headless in GitHub run 53094152712 but for `hunger-jump`, the world's rules (difficulty and natural regeneration are not varied) and starving |
| `CompanionPack`, `PlayerOwner`, `RecipeBook`, `RequestMenu`, `RequestScreens`, `Skins`, `SmeltErrand`, `Toolbelt` | 6, 4, 2, 2, 8, 1, 3, 5 | `respawn-point`, `owner` and `skin` (NeoForge: built, in the mod's `PlayerOwner` and `Skins`; `respawn-point` tested headless, GitHub run 53079240361), see the tags in each file |
| `CompanionPlugin` | 6 | `start-mode`, `per-tick`, `scan-turn`, `way-turn` (NeoForge: `per-tick` built, `way-turn` built in `RunningServer`, not tested headless; the others Not built) |
| `SpikePlugin`, `SpikeRun`, `StandInPlayer`, `ArrivalChecks`, `BodyMadeAsItsChunkBecomesFullCheck`, `PresenceSlowsRemakingCheck`, `PresenceWaitsWhileRefusedCheck`, `RealPlayer`, `RealPlayerChecks` (paper headless) | 2, 5, 2, 1, 1, 1, 1, 2, 2 | `records-option`, `headless-freeze`, `check-weather`, `name-cache`, `stand-in-player`, `real-player` and `screen-at-a-quit` (NeoForge: only `stand-in-player`, in `DoorChecks`), `chunk-unload-by-scene`, `chunk-full-by-scene` |
| `DemoMode`, `WorldReturn` | 6, 4 | `session-trouble`, `join-operator-rights`, `join-settings`, `second-login-cause`, `session-events`, `running-server`, `death-return`, `home-world-loaded`, `owner-dimension`, `world-spawn` (NeoForge: the session's join, leave, tick and stop built, the place kept on a leave among them, in the core's `CompanionSession` and `SessionCompanion`, driven by the mod's `DemoEvents` and `RunningServer`, the notes in `DemoEvents`; the return after a death built in `LevelReturn`, tested headless, GitHub run 53079240361; operator rights and the settings file Not built) |
| `DemoEvents`, `RunningServer` (NeoForge) | 9, 2 | `body-reset` and `tick-parts` (tested headless), `companion-replacement` (tested headless; the replacement companion; on Paper it also hands over the pack and the skin, in `DemoCompanion`; the hunger on both, on the mod a Hypothesis: only a unit test of the core hands it over, no server check does), `session-trouble` (tested headless), `join-operator-rights`, `join-settings`, `second-login-cause` (Read, not tested headless), `death-return` (built, tested headless, GitHub run 53079240361), `session-events`, `running-server`, `way-turn` (built, not tested headless) |
| `CompanionPack`, `PackMenu`, `PackDoor`, `CompanionPacks` (NeoForge) | 2, 2, 2, 2 | `stored-record` and `set-aside` (Paper: `PlayerRecord`), `pack-screen`, `hunger-gauge` (Paper: `CompanionPack` for both), `pack-opens` and `pack-door` (Paper: `PackScreens`), `item-bytes` (Paper: `ItemBytes`): built, and tested headless in GitHub run 53094152712 with stand-in players; what a client draws is not seen; `dispenser-armour` (Paper: `DispensedArmour`): built, and tested headless on both in GitHub run 53103259403 |
| `IronKit` (NeoForge) | 2 | `equipment` (the pair's NeoForge side, moved here from `CompanionPack`, whose Paper side stays), `starting-kit` (Paper: `CompanionPack`) |
| `SessionChecks` (NeoForge) | 1 | `name-cache` (the pair's Paper side is in `SpikeRun`, paper headless): the stand-in player's two name files, put back by the checks run |
| `SpikeMod`, `Checks` (NeoForge) | 15, 11 | `attack-attribute`, `per-tick`, and the `ai-loop-*`, `main-thread-*`, and `companion-ask` notes, Not built |
| `LevelReturn`, `ReturnChecks` (NeoForge) | 4, 1 | `death-return`, `home-world-loaded`, `owner-dimension`, `world-spawn`; for the checks, `stand-in-player` (a fake player who holds a respawn point): built, and tested headless in GitHub run 53079240361 but for the Nether, an anchor and a custom dimension |
| `paper_world_to_vanilla.py` (the NeoForge spike's conversion tool, a Python script) | 2 | `world-data-layout` |

Core has no `@platform` tag, because a note sits beside the platform's own code. Both platforms' play starts use the
core's one session (`CompanionSession`, issue [#260](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/260)), so
what a second join or a throw does has no note of its own; only how the trouble is logged differs (`session-trouble`).
At 194f121 the script reported 62 topics and 123 notes, none one-sided. On main at bb5fa51 a count of the tagged lines
gives 129 in the two spikes, six more, from `StandingPlace`, `PlayerFixtures` and `Tree`; the script was not re-run for
this page, so its topic count at bb5fa51 is Not verified. At 1d2a770 the script reports 77 topics and 153 notes, none
one-sided; the per-file counts in the table are the tagged lines in each file. The new topics are the way-finding's
(`way-round`, `way-terrain`, `stuck-clock`, `stuck-world`, `in-the-air`, `keep-up-reach`, `put-body`) and where a body
is put (`standing-near`, `standing-reach`, `world-spawn`, `respawn-point`, `unloaded-body`). Each has a NeoForge note
that says Not built. With the collector reading Python files too, and the conversion tool named on its command line, the
script reported 132 topics and 275 notes, none one-sided. With the plugin on the core's session, and the pair
`second-join` withdrawn, as both platforms now do the same, it reports 131 topics and 273 notes, none one-sided. With
the pairs `second-login-cause` and `tick-parts`, 133 topics and 277 notes, none one-sided. With the companion's starting
kit (`starting-kit`, a new pair, and the `equipment` pair's NeoForge side moved to `IronKit`), 134 topics and 279 notes,
none one-sided. With the pair `name-cache` (a stand-in player on the NeoForge server's list for one check; none on
Paper), 135 topics and 281 notes, none one-sided. With the pair `body-reset` (Paper: `DemoCompanion`; NeoForge:
`DemoEvents`, Not built), 136 topics and 283 notes, none one-sided.

