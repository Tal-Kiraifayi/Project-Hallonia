# The shared core story (S0.4.4): design

Status: **Confirmed** by the owner, 2026-12-13, with both choices of section 9 as recommended (the owner's words are there). It is the design that the [shared-core design](shared-core-design.md), section 4, asks for before a builder starts, and it sets the acceptance criteria of story S0.4.4 in the [Epic 0 design](epic-0-proof-of-direction.md). Its evidence labels stand as written: a Hypothesis is still a Hypothesis until its own proof is made. Nothing here changes what a companion does.

Sources: requirement `G-02`; the shared-core design and its rulings; [decision record 1](decisions/0001-core-module-now-port-types-later.md), [2](decisions/0002-check-harness-copied-in-both-spikes.md) and [3](decisions/0003-server-checks-stay-out-of-ci.md); the repository on `main` at `80eb59e`; the vendors' pages linked where they are used; and a build trial of 2026-12-10 (section 1).

Evidence is marked with the project's labels: **Tested** (run and seen in the trial), **Verified** (read from the repository), **Hypothesis** (no evidence yet; the text says how it is found out).

## 1. What the build trial showed

Two ways of letting both builds reach one core were built from `main` and run: Gradle 9.8.2, Java 25, the NeoForge plugin `net.neoforged.moddev` 2.0.148, NeoForge 26.3.0.119, on Windows. The mod called a core class, `WayFinder.find`, over a `Terrain` it implemented on the server's own blocks. In both ways the core stayed in its present folder. Nothing of the trial is merged.

| Question | One root build | The core as an included build | Evidence |
|---|---|---|---|
| Does the NeoForge plugin work | Yes, as a project that is not the root; one line of its build file had to change | Yes; the NeoForge project stays the root of its own build | Tested |
| Is the core loaded in a development run | Yes, with a plain dependency alone, and with the jar inside the jar | Yes, with the plain dependency and the jar inside the jar together. The plain dependency alone was not run apart | Tested |
| Is the core loaded from the built mod jar | **No** with a plain dependency alone: the server stops with `NoClassDefFoundError`. Yes with the core as a jar inside the jar | The same | Tested on the development launcher. On an installed NeoForge server: Hypothesis |
| Do the core's tests run with the Paper build's `check` | Not by themselves: the command must name both projects | Not by themselves: **the build stays green without them**, until the Paper build's `check` is made to depend on the core's | Tested |
| Does a Paper-only command touch NeoForge | It configures the NeoForge project, so a fault in that build file stops Paper too, unless Gradle's incubating configure-on-demand is used; a bare `check` at the root decompiles the game | Never | Tested |
| What else changes | The mod jar's name; two ignore entries at the repository's root; the old entry points stay half alive (two builds can write the same folders) | The recipe that puts the core's classes into the Paper plugin jar | Tested |
| The Paper plugin jar | 642 files, byte for byte as before except the version stamp | The same | Tested |

Two findings shape everything below:

1. **A green development run proves nothing about the jar** (Tested). The NeoForge server checks run in development, so they pass with the core missing from the mod jar, and so does the NeoForge `build`. Only looking inside the jar, or a server started from the jar, shows it.
2. **Few rule classes wait on one port alone** (Verified by an import scan and by reading the call sites; no compile was made). Most classes that name a position need one plain position type, which every port shares. So the position type comes first.

## 2. The eleven points, settled

The shared-core design's section 4 lists what must be fixed "so nobody chooses them while building". Each is fixed here, or the way it gets fixed is; the section named holds the detail.

| # | Point | Settled as | Section |
|---|---|---|---|
| 1 | How the two builds reach the core; its folder, name, wrapper, settings, toolchain | The core is a build of its own that both platform builds include. Its folder is `core/` at the repository's top level. It has a settings file and no wrapper of its own; Java 25 | 3, 9 |
| 2 | How the core reaches the mod when it runs | A dependency, and the same dependency as a jar inside the mod jar (`jarJar`). The core gets a group and a version | 3 |
| 3 | Where the core's tests run in CI, once | In the Paper job, whose `check` depends on the core's `check`. The NeoForge job compiles the core, does not test it, and fails if the core is not inside the mod jar | 3 |
| 4 | The proof that NeoForge uses the core | `WayFinder.find` over a `Terrain` the mod implements; one server check, `core_way_finder_finds_a_route`, that fails without it; one server start from the built jar | 5 |
| 5 | The first port, and the plain types for a position, a body, its steering and its pack | A position type first. Then the ports each behaviour of F0.4 needs, in the change that builds that behaviour. Section 4 gives each port's purpose and a first list of what it asks; the list is closed by a reading at the start of that change, ruled on before anything is built. Steering is a rule and moves into the core. The pack gets no port yet: its one case in S0.4.2 opens a screen, and what eating asks of it is read with S0.4.3 | 4 |
| 6 | Where the companion's name comes from | Done since this point was written: no production class of the Paper side reads the name from anywhere but the companion, and a script in CI says so | 4 |
| 7 | What stays unchanged outside the code | Everything on the list, the mod jar's name included | 6 |
| 8 | How the checks are run for proof | Five full runs on each platform at the head of every change that moves a class or rewires a build; one start from the built jar where the NeoForge build's wiring changes; one played case for each group of behaviour moved | 5 |
| 9 | The paths to correct | The core's old path in every form it is written in; history is exempt | 7 |
| 10 | The ignore entries | One new ignore file in `core/`; one stale entry removed | 7 |
| 11 | The story | Its acceptance criteria are section 8 | 8 |

## 3. The build

**Layout.** Two platform builds as today, and the core as a third build that each of them includes. No build at the repository's root.

```mermaid
flowchart LR
    core["core/ : its own build, no Minecraft class"]
    paper["spikes/body-paper : includes core"] --> core
    neoforge["spikes/body-neoforge : includes core"] --> core
```

| Item | Settled as | Why | In the trial |
|---|---|---|---|
| The core's build | Its own settings and build file; `java-library`; toolchain Java 25; group `dev.hallonia`, name `core`, version `0.0.1` | An included build needs its own settings. Without a group and a version the jar's metadata says "unspecified" | Tested as an included build with its own settings; these coordinates were not the trial's: Hypothesis |
| A wrapper for the core | None. It is built by the build that includes it, with that build's Gradle; alone, its tasks are run through the Paper build | One less copy to keep in step. The two platform wrappers must name one Gradle version and all three builds one Java version; nothing checks that today, so the first change adds the check (section 5) | Tested: Gradle 9.8.2 from the including build |
| The core's folder | `core/` at the top level, named by each platform build as `includeBuild("../../core")` | Section 9, choice B | Hypothesis: the trial left the folder where it is |
| How each platform build depends on it | On the coordinates `dev.hallonia:core`, which Gradle replaces with the included build | [Gradle's manual on composite builds](https://docs.gradle.org/9.8.2/userguide/composite_builds.html): a project path cannot cross into another build | Tested |
| The Paper plugin jar | The core's classes are unpacked from its jar into the plugin jar, as they are copied today. The jar must stay file for file as it is on `main`, the version stamp apart | [Paper's `libraries` entry](https://docs.papermc.io/paper/dev/plugin-yml/) loads from Maven Central only, so the core travels inside the plugin jar | Tested: 642 files, the same bytes |
| The mod jar | `jarJar` on the same dependency. Its name does not change | [NeoForge's page on libraries](https://docs.neoforged.net/toolchain/docs/dependencies/nonmclibs/) says a built mod should use the jar-in-jar system | Tested in development and from the jar |
| The core's tests | The Paper build's `check` depends on the included build's `check`. So `./gradlew check` in `spikes/body-paper` runs them once, as today | Without that line they stop running and nothing fails | Tested, by hand outside the trial's patch |
| A guard on the mod jar | A task in the NeoForge build, part of its `build`: it fails when the jar holds no embedded core. It opens the jar; it starts no server | Finding 1. It is the only proof of the jar that CI can make | Hypothesis: not built in the trial |
| Linux, as CI runs it | The same layout | | Hypothesis: seen first in the change's own CI run |

**Commands.** The two in everyday use stay as they are today, which is the point of this layout.

| What | Command | Runs the core's tests |
|---|---|---|
| Paper: unit tests and the plugin jar | in `spikes/body-paper`: `./gradlew check` | Once |
| NeoForge: the mod jar, with the guard | in `spikes/body-neoforge`: `./gradlew build` | No |
| The core's tests alone | in `spikes/body-paper`: `./gradlew :core:test` | Once |
| Server checks | `./gradlew headlessChecks` in either spike | No |

**CI.** No job is renamed or added. `build-and-unit-tests` runs the Paper `check`, and with it the core's tests, once. `neoforge-build` runs the NeoForge `build`, and with it the guard. The source roots handed to the scripts change with the core's folder (section 7).

**Known issue TD-1** (CI does not run the NeoForge spike's server checks) is not closed by this story. Decision record 3 keeps server checks out of CI, and this layout does not change its reasons. What follows a NeoForge change until then is this story's own rule: five recorded full runs on NeoForge at the head of each change (section 5), and in CI the build with its guard.

**Not chosen: one root build.** It works (section 1). It is the usual shape for a mod with a common module, and it gives one command for everything. It was not chosen because it couples the two platforms where today they are apart: a Paper command configures the NeoForge project, a bare `check` decompiles the game, the mod jar is renamed, and the two old entry points keep half working beside the new one. The shared-core design's target also asks for a core "outside either platform's build". If a third module ever makes three builds a burden, this choice is looked at again.

## 4. Plain types and ports

**What a port is here.** An interface in the core whose signatures name only the core's own types and Java's. Each adapter implements it on its platform's objects. A rule class in the core is given ports, never a game object.

**What is settled, and what is a first reading.** Settled: the position type; that there is one small port for each thing a rule asks, split by who asks; the order; what stays in the adapters; and the three rulings at the end of this section. A first reading: each port's list of questions in the table below. It was read from the Paper side's call sites (Verified for the classes named; the way-round class was read in part). It is closed like this, so that nobody chooses while building:

1. Each change that adds a port starts with a reading of every use of that port's subject in the behaviour's classes, on both sides. Nothing is built in that step.
2. A use the list does not serve, or a question nothing asks, is brought back and ruled on. The ruled list is written into this section in the same change.
3. The port then lands in that change, ahead of the behaviour's own code, and both adapters implement it there.

**The position comes first.** New types in the core, used by every port:

| Type | Holds | Notes |
|---|---|---|
| `Position` | The world's name, and x, y, z as Java `double` values | The cell it is in, and the distance across to another position in the same world, are answered by the types the core has (`Cell`, `HorizontalDistance`). A position in another world is never "near". A position is a value: nobody changes one they were handed, as the Paper side does today with the game's own location |
| `Facing` | Yaw and pitch, in the game's degrees | Apart from the position on purpose: following works out its own facing from two positions, and only standing beside the owner reads the owner's |

The core already has `Cell`, `Step`, `Route`, `JoinRule.Spot` and `Snapshot.Place`; they stay. `Position` does not replace them: it is what an adapter hands in.

**The ports, by the story that needs them.** F0.4's stories are S0.4.1 (a demo: the companion appears for its owner), S0.4.2 (the 15 proof cases: it is there, it walks and follows, it fights, its pack opens) and S0.4.3 (eating and the shield).

| Story | Port | Its purpose, and the first reading of what it asks | What stays in each adapter |
|---|---|---|---|
| This story's own first change | `Terrain` (in the core today) | Standing height and room, by cell | Reading the blocks, and never loading a chunk: a cell in a chunk that is not loaded is neither stood in nor passed |
| S0.4.1 | `Owner` | Where they are; which way they face; whether they are sneaking; their kept home, as a position and its kind, or none; a line told to them | The join event |
| | `Ground` | For a place where no body stands yet: the terrain of a named world; that world's spawn position, for an owner with no kept home | |
| | `BodyLife` | Whether the body is in the world and alive; its health and its greatest health; set its health; take it out of the world | Making the body, its skin and its name plate |
| | `BodyPose` | The body's pose, read and set (standing or sneaking) | |
| S0.4.2, walking and following | `BodyState` | Where the body is; on the ground; in water; its world's simulation distance and time in ticks; the terrain of its world | |
| | `BodyDrive` | Face this way; jump or not; push forward this tick at a walk or a sprint; be put at a position, answering whether that was done | **How a push becomes movement.** Paper adds to the body's velocity, with the game's own friction under its feet; NeoForge sets the game's forward input and speed. This is the one place the two differ, and it stays tagged |
| S0.4.2, fighting | `Opponents` | The hostile mobs near the body that are after it or its owner: each as an id, a position, and whether it is within striking reach | Finding the mobs; the reach test on the game's own boxes |
| | `BodyArms` | Strike this opponent; swing; raise or lower the guard | The damage and its amount, from the body's own attribute. On NeoForge the guard does nothing until S0.4.3 builds the shield, and is tagged so |
| S0.4.2, the pack opens | None | | The pack screen is the adapter's on both sides |
| S0.4.3 | Named by its own reading | Eating asks the pack for food and the body to eat it; the shield asks about what is held. Their ports are read and ruled when S0.4.3 is taken up | |

`BodyDrive`, `Opponents` and `BodyArms` were built under other names, and doors and the return got ports too: see the
lists written afterwards, below.

Three rulings follow from the code as it is:

- **Steering is a rule, not a port.** Following, the way round and the hysteresis use positions, booleans and the core's way-finding (Verified). They move into the core over `BodyState`, `BodyDrive` and `Terrain`.
- **One rule for "blocked".** Today's rule on Paper: after more than five ticks of walking, less than 0.003 blocks of progress across since the tick before. It moves into the core unchanged and judges both platforms. That it also holds under NeoForge's input-driven movement is a Hypothesis: NeoForge's own check reads the game's collision flag today. It is settled by a NeoForge server check in the change that moves steering (a body walked into a wall reports "blocked"). If it does not hold, that comes back as a question; it is not patched in the adapter.
- **`Owner.isTargetOf(mob)` leaves the owner port.** It takes a game object, and one class asks it (Verified). The question moves to `Opponents`.

**The ruled lists: the standing-place rules (S0.4.1, its first change).** The change that moved where a body may be put into the core read every use on both sides, as step 1 asks, and ruled these lists. They replace the first reading above for these ports. Arrival, the pose rule and the body's life land with the next change, with their own lists.

| Port or type | Ruled list | Taken off the first reading, and why |
|---|---|---|
| `Position` | The world's name and x, y, z. `cell()`, the block it is in; `offset(dx, dy, dz)`, a new position; `squaredDistanceTo(other)`, height counted, which throws `IllegalArgumentException` for a position in another world, as the game's own does | |
| `Facing` | Yaw and pitch, as the game's `float` values, so the arithmetic of the usual spot stays bit for bit | |
| `Standing` | A position and a facing together: where to stand and which way to face, the one value a rule returns. `atMiddle(x, height, z)`, the middle of a block at a height, facing the same way | |
| `Owner` | Where they are (`position()`); which way they face (`facing()`): what the standing-place rules ask. The plugin's own owner type extends the port and still declares the rest | Whether they are sneaking, and a line told to them: asked by the pose rule and arrival, so they come with the next change. Their kept home: nothing that moves asks it. Only the return after a death does, by a port of its own (`ReturnWorld`, slice 6 of the [mod's body](neoforge-body-design.md)) |
| `Ground` | The terrain of a named world, none for a world that is not loaded; load the chunk at a position, as a player's arrival there would. The load is asked only by `StandingPlace.nearest`, for a kept place, the home after a death and where a body stood, and only after the world's terrain was given: an adapter refuses a load in a world that is not loaded | That world's spawn position: only the return after a death asks it. Whether a chunk is loaded comes with the rule that waits where a body stood, in the next change |
| `Terrain`, five questions added | The lowest height of the world; whether a cell is water; whether a cell is harmful; whether a cell is in the way of a body falling down its column; whether a column has room for a body with its feet at a height. What counts as a floor, water or harm stays the adapter's to say, so the list of harmful blocks is each terrain's own, the same eleven on both platforms. Asking still loads nothing. On NeoForge all five are answered by the mod's terrain, which reads every block by the Paper terrain's rules and is held to the same terrain checks under the same ids (known issue TD-28 names what guards the twin and what does not) | Room from a body's own place, asked by the way round, comes with steering |

The look beside the owner loads nothing: a column in a chunk that is not loaded is in the way at its first cell, so no place is found there. Before the move a block read there loaded the chunk and the look went on down the column. On flat ground the body stood under its owner then too (measured on the earlier code). Where the usual column's ground lies a block below the owner's feet, the earlier code loaded that chunk and stood the body there, 1 block below its owner, and the body was unloaded with the chunk within 21 ticks (measured on the earlier code, in this check's scene with that floor one block lower); now it stands under its owner and nothing is loaded. That was a defect, fixed by the move (known issue HAL-DEF-14, issue #229): anyone testing should look for the body under its owner, not at the earlier spot. Play does not reach the case: the chunks round a player are loaded. The search within 16 blocks of the owner loads nothing either. `Ground`'s load is for `nearest` alone.

**The ruled lists: arrival, the pose rule and the body's presence (S0.4.1, its second change).** The change that moved arrival, the join's lines, the kept place, the pose rule and the body's presence into the core read every use on both sides and ruled these lists. Each port landed with its first user.

| Port, type or callback | Ruled list | Taken off the first reading, and why |
|---|---|---|
| `Owner`, two questions added | Whether they are sneaking (`isSneaking()`), asked by the pose rule; a line told to them (`tell(line)`), asked by arrival's waiting lines, by the too-far-away line and by `/companion come` while the companion is dead. The plugin's own owner type no longer declares them | Their kept home: asked only by the return after a death, by a port of its own (`ReturnWorld`) |
| `Ground`, one question added | Whether the chunk at a position is loaded, which loads nothing and is false in a world that is not loaded: asked by arrival while a body gone with its chunk waits where it stood | That world's spawn position, as above |
| `Pose` | A pose by its word. The pose rule sets three, standing, sneaking and sleeping; an adapter may hand in others its game knows, which an owner asked for, and they are carried as they came. A game pose maps to it by its name in lower case, and back in upper case | |
| `BodyPose` | The body's pose, read and set | |
| `BodyLife` | Whether the game holds the body in the world and ticks it; whether it is dead; its health and its greatest health; set its health, as no damage or healing would; take it out of the world, one already taken out staying as it was | |
| `BodyState` | Where the body stands and which way it faces (`standing()`) | On the ground, in water, its world's simulation distance and time, its world's terrain: asked by walking and following, so they come with steering |
| `BodyMaker` | A new body at a standing place, facing as it says, given back as the adapter's own handle to that body; empty if the world refused it, as when another plugin or mod cancels its spawn | Making the body, its skin and its name plate stay the adapter's; the port is how the core asks for one |
| `BodyPresence.BodyChanges` (what the presence rule asks of the rest of the companion) | A body made, once its health is set; that body to be dressed, and whether it may be tried again now; a body leaving with its area, with where it stood, before it is taken out; on the first tick dead, letting the body go | What each means (dressing, the steering and the worker, the health watch, hunger, the meal, the errands) is the adapter's |
| `BodyPresence.DeathReturn` (what happens while the companion is dead) | Each tick the body is dead; whether the return is underway; the line their owner hears on `/companion come` while they are dead | Where they come back, the monsters near it and the countdown's lines: the core's `Respawn`, over `Resurrection` and the port `ReturnWorld` (slice 6 of the [mod's body](neoforge-body-design.md)) |

**One difference in behaviour this change owns: a world not loaded.** A body that went with its chunk, whose world is then unloaded while it waits where it stood, now waits on: arrival asks the core's `Ground` whether that chunk is loaded, which is false in a world that is not loaded, so it waits as for a chunk not loaded, with nothing thrown and nothing loaded, and arrival tells nothing; as for any chunk that is not loaded, their owner is told once that they are too far away after 10 seconds gone. The core's unit tests `ArrivalTest.whereItStoodInAWorldNotLoadedWaits`, `BodyPresenceTest.aBodyGoneWithItsChunkInAWorldNotLoadedWaitsAndTellsNothing` and `BodyPresenceTest.aBodyGoneWithItsChunkInAWorldNotLoadedIsToldTooFarAwayOnceAfter200Ticks` hold the new answer. The earlier code asked the world object held by the place where it stood. Read from that code and the Paper API, not run: while that object was still in memory it asked the unloaded world's chunks, and once it had been collected the ask threw "World unloaded" inside the tick, at each try. A kept place is now found by its world's name, where the earlier code tested the world held by the place (`Location#isWorldLoaded`). Also read, not run: the rule turns a kept place in a world other than the owner's away before it is looked at, so the two differ only when that world was unloaded and loaded again under its name while the owner was away; the kept place is tried now, and was not before. The home try after a death still tests the world first (`HomeArrival`). Neither was staged on a server: only a second world can be unloaded, and the earlier code's answer turned on when the game's memory was collected.

**The lists written afterwards: steering, doors, the return, the fight, hunger and the pack.** The changes that moved
these rules did not write their lists here, as step 2 asks. The lists below were written after those changes, on
2027-01-01, read at `0d056533`. So they record what is there; nobody ruled on them before the code was built. For the
same reason, each reason for a question taken off is read from the code and not from a record.

- "Asked by" names the class of the core that holds the rule and asks the question.
- "Row" marks a question whose answer holds a companion's rule in each adapter, not only a fact of the platform. The
  number is the row in the [gate reviews](epic-0-gate-reviews.md#s044--8-rules-found-on-both-sides), where both places
  are named. Whether such a rule moves to the core is not decided here.

What the three ports of the first reading became: `BodyDrive` is `SteeredBody`; `Opponents` is
`FightingBody.mobsWithin` and `Foe`; `BodyArms` is the rest of `FightingBody`, and `Foe.takeHit`.

*Steering and following* (#396, #397 and #408 for the way round, #537 for the steering). On Paper
`FollowSteering.OnFoot` answers, over `Walker`; on the mod `MannequinBody`, over `InputWalker`. The rules are in
`Steering`, `WayRound`, `Stance` (the order and the 16-block leash), `NoWayNotice` and `Aim`.

| Port | Question, in plain types | Asked by | Row |
|---|---|---|---|
| `WalkingBody`, a `BodyState` | On the ground: `isOnTheGround()`, a boolean | `WayRound` | |
| `SteeredBody`, a `WalkingBody` | In water: `isInWater()`, a boolean | `Steering` | |
| | Ticks the body has lived: `ageInTicks()`, an int. It stands still while the server does not tick the body, so one tick gives one push | `Steering` | |
| | The time of the body's world: `gameTime()`, a long | `Steering`, for `WayRound` | |
| | How many chunks round a player the server ticks: `simulationDistanceInChunks()`, an int | `Steering` | |
| | Face this way: `face(Facing)` | `Steering` | |
| | Jump, or swim up, from now on or not: `jump(boolean)` | `Steering` | |
| | One tick of walking this way at this gait: `walk(float yaw, Gait)` | `Steering` | 9, the speeds; how a push is made is the adapter's |
| | Nothing walks it any more: `stopWalking()`. Paper's answer is empty, as a push there lasts one tick; the mod takes its input away | `Steering` | |
| `Terrain`, one question added | Whether a body has room on its way from where it stands, inside its cell or not, to a cell: `hasRoomFrom(x, z, Cell, feet)`, a boolean | `ReachablePlace` | |

Taken off the first reading, and why:

- **The terrain of the body's world:** no question of the body. `Ground.terrainOf` gives it by the world's name, as for
  arrival.
- **Be put at a position, answering whether that was done:** no rule of the core asks it. On Paper
  `FollowSteering.putAt` does it, for Paper's own `Stance` and `Sleep`, and tells the steering by `Steering.put()`. On
  the mod nothing puts a living body elsewhere; a companion that comes back gets a new body, by `BodyMaker`.
- **The world's time in ticks** became two questions, the world's time and the body's age.

The check that the ruling on "blocked" above asks for, a body walked into a wall on NeoForge that reports "blocked",
was not found among the mod's checks. `follow_jumps_a_step` and `follow_round_fenced_yard` run the same steering there
and pass, but neither looks at that answer. The ruling's Hypothesis is left as it stands.

*Doors and gates* (#401 for the rules, #535 for the owner's own doors, #540 for `AskedDoor` and the mod). They were in
no row of the first reading; their rules come from [their own design](doors-and-gates-design.md). On Paper `WorldDoors`
answers, and its `Asked`; on the mod `LevelDoors`, and its `Asked`. The rules are in `DoorsOnTheWay` (when to open),
`OpenedDoors` (when to close), `OwnerPassages` (a door the owner left open) and `ServerDoors` (the server's one list).

| Port | Question, in plain types | Asked by | Row |
|---|---|---|---|
| `Doors` | A closed door or gate that a hand may open stands here: `isClosedAndOpenable(Place)`, a boolean | `DoorsOnTheWay`, `OwnerPassages` | 7, the kinds of block are a fact |
| | The door or gate in this cell, by its lower half: `doorAt(String world, Cell)`, a `Place` or none | `OwnerPassages` | |
| | Open it for a body that comes from this cell, if the body's owner may: `open(Place, Cell)`, an `Opening` (opened, forbidden or not now, and what stands there after) | `DoorsOnTheWay` | 7, the side it comes from |
| | Close it: `close(Place)` | `OpenedDoors` | |
| | What stands here, as text that is equal when the block is: `dataAt(Place)`, or none | `OpenedDoors`, `OwnerPassages` | |
| | The players near it: `playersNear(Place)`, a list of `Position` | `OpenedDoors` | 7, spectators don't count |
| | Whether the space it fills when closed is free: `spaceWhenClosed(Place)`, free, taken or unknown | `OpenedDoors` | 7, spectators don't count |
| `AskedDoor`, one opening | The owner is there to be asked, and holds nothing that a click would use: `canBeAskedNow()`, a boolean | `AskedDoor` | 8, the items |
| | The owner may open it: `mayUse()`, a boolean. Here other plugins and mods are asked | `AskedDoor` | |
| | What stands there now: `look()`, shut, open or gone | `AskedDoor` | |
| | Open it as a hand does: `swingOpen()` | `AskedDoor` | 7, which way a gate swings is a fact |
| | What stands there, as text: `data()` | `AskedDoor` | |
| `Ground`, one question added | The terrain of a named world as if each closed door stood open, but for these: `terrainAsIfOpened(String, Set of Place)`, a `Terrain` or none | `WayRound` | |

`AskedDoor` holds its rule itself, in `openAsItsOwner()`: ask, look again, then open. Both adapters call that one from
their answer to `Doors.open`.

*The return after a death* (#542). On Paper `WorldReturn` answers; on the mod `LevelReturn`. The rules are in
`Respawn`, `ReturnPlace`, `ReturnRule`, `Home`, `HomeArrival`, `Resurrection` and `MonsterClearance` (the distance).

| Port | Question, in plain types | Asked by | Row |
|---|---|---|---|
| `ReturnWorld` | The owner is dead: `isOwnerDead()`, a boolean | `ReturnPlace` | |
| | The owner is in the Nether or the End: `isOwnerInNetherOrEnd()`, a boolean | `ReturnPlace` | 14, the dimension is a fact |
| | Where the owner is: `ownerAt()`, a `Position` or none | `ReturnPlace`, `Respawn` | |
| | The owner's respawn point, and what it is called: `respawnPoint()`, a `Home` or none. The one question here that may load a chunk | `Home` | 13, a fact |
| | The world's spawn: `worldSpawn()`, a `Standing` or none | `Home` | |
| | A living monster is near this place: `isMonsterNear(Position)`, a boolean | `Respawn` | 14, that a living enemy makes a place unsafe |

Taken off the first reading: nothing. The kept home that stood under `Owner`, and the world's spawn that stood under
`Ground`, are asked here, as the two lists above say.

*The fight and the shield* (#543 and #544). On Paper `FightingMannequin` and `MobFoe` answer; on the mod
`MannequinFighter` and `LevelFoe`. The rules are in `Fight` (whom it fights, what it spares for a pet, the reach, the
pause between strikes, when the shield is asked up) and `CubeTouch`.

| Port | Question, in plain types | Asked by | Row |
|---|---|---|---|
| `FightingBody` | Every mob within this many blocks: `mobsWithin(double)`, a list of `Foe` | `Fight` | |
| | Where it is: `at()`, a `Position` | `Fight` | |
| | Turn head and trunk this way: `face(float yaw)` | `Fight` | |
| | Raise, or lower, what blocks: `raiseShield()`, `lowerShield()` | `Fight`; `SessionCompanion` lowers it too | 6, when the arm goes up and down |
| | The swing that others see: `swing()` | `Fight` | |
| | What one hit deals before armour: `attackDamage()`, a double | `Fight` | |
| `Foe` | Its kind, for the log: `kind()`, a text | `Fight` | |
| | Dead: `isDead()`, a boolean | `Fight` | |
| | Whom it is after: `isAfterTheCompanion()`, `isAfterTheOwner()`, `isAfterAPetOfTheOwner()`, booleans | `Fight` | 5, what a pet is: a fact |
| | What it is: `isTamed()`, `isGolemSomebodyMade()`, `isVillagerOrTrader()`, booleans | `Fight` | 5, a fact |
| | Where it is, and how far: `at()`, a `Position`; `distance()`, a double | `Fight` | |
| | Within reach of the body: `isWithinReach(double blocks)`, a boolean | `Fight` | |
| | Its health: `health()`, a double | `Fight` | |
| | One hit for this much damage: `takeHit(double)` | `Fight` | |

Taken off the first reading, or changed, and why:

- **Only the mobs that are after it or its owner:** the adapter now lists every mob near, and `Fight` picks. So which
  mobs count is one rule in the core, with what is spared for a pet.
- **An id for each opponent:** nothing asks for one. Two `Foe`s are equal when they are the same mob.
- **The amount of the damage in the adapter:** `Fight` reads it by `attackDamage()` and hands it to `takeHit`, as its
  log line says it. It still comes from the body's own attribute.
- **`Owner.isTargetOf(mob)`** is `Foe.isAfterTheOwner()`. Paper's own owner type still has the method, and `MobFoe`
  asks it.

Three rules beside the fight have no port, as each adapter holds them whole: who hunts a companion (row 2), which mobs
take part in that (row 3), and when a cube's touch is looked at (row 4).

*Hunger and eating* (#547). The first reading named no port here ("Named by its own reading"), so nothing was taken
off it. On Paper `HungerUpkeep.HungryMannequin`, `Meal.MannequinEater`, `Meal.GameFoods` and `Meal.PackLarder` answer;
on the mod `HungryMannequin`, `FoodItems` and `PackLarder`. The rules are in `HungerUpkeep`, `HealthWatch`, `Hunger`,
`HungerRules`, `HungerAppetite`, `Meal`, and for the mod's companion `Nourishment`, which joins them.

| Port | Question, in plain types | Asked by | Row |
|---|---|---|---|
| `HungryBody` | Where it is: `at()`, a `Position` | `HungerUpkeep` | |
| | On the ground, under water, in water: `isOnTheGround()`, `isUnderWater()`, `isInWater()`, booleans | `HungerUpkeep` | |
| | How fast it moves upward: `upwardSpeed()`, a double | `HungerUpkeep` | |
| | The level of the Hunger effect: `hungerEffect()`, an int or none | `HungerUpkeep`, `Nourishment` | |
| | Its health and its greatest: `health()`, `greatestHealth()`, doubles | `HungerUpkeep`; `Nourishment` the first | |
| | Heal it as a full stomach does, hurt it as starving does: `heal(float)`, `starve(float)` | `HungerUpkeep` | |
| | Its world's difficulty, and whether health comes back there: `difficulty()`, a `HungerDifficulty`; `healsNaturally()`, a boolean | `HungerUpkeep` | |
| `Eater` | Its health and its greatest: `health()`, `greatestHealth()`, doubles | `Meal` | |
| | Start, watch and stop the use of an item: `startEating(item)`, `isUsingAnItem()`, a boolean, `stopUsing()` | `Meal` | |
| | The hand is empty or holds this remainder: `handIsEmptyOrHolds(item or none)`, a boolean | `Meal` | 11, a fact |
| | The effects of a food that are on it: `hasAllEffectsOf(item)`, a boolean; `effectsNowOn(item)`, a list of texts | `Meal` | |
| | Put on what the pack says: `dress()` | `Meal` | |
| | Drop this at its feet: `drop(item)` | `Meal` | |
| `EatingBody`, both of these | What the last hit costs in hunger: `costOfTheLastHit()`, a float. The mod only: Paper's own `HungerUpkeep.chargeHit` does it there | `Nourishment` | |
| `Foods` | What a food gives: `nutrition(item)`, an int; `saturation(item)`, a float | `Meal` | |
| | It is a medicine: `isMedicine(item)`, a boolean | `Meal` | 11, what counts as one |
| | What is left of it, its name, a copy: `remainderOf(item)`, an item or none; `name(item)`, a text; `copyOf(item)` | `Meal` | |
| `Larder` | The first food in the carried rows that is wanted: `firstFood(a test)`, an item or none | `Meal` | 11, which is first |
| | Take a piece out, put one in: `takeOut(item)`, a boolean; `takeIn(item)`, what found no room | `Meal` | |
| | The pack is in doubt, or closed for its record's sake: `isInDoubt()`, `isClosed()`, booleans. The mod answers both with no, always | `Meal` | |

An item is the platform's own type, which the core carries as a type parameter and never looks into. The gauge's words
are the core's (`HungerGauge`); its picture is each adapter's (row 12, a fact).

*The pack* (#545 for the layout, the words and `Carried`, #547 for `OwnersHands`). The first reading named no port, as
the screen is each adapter's. It still is. The two ports came with the mod's companion, which is the core's
`SessionCompanion`. **Only the mod implements them:** Paper's companion is its own class, `DemoCompanion`, which
dresses the body and opens the screen itself and gives items back by `GiveToOwner`.

| Port | Question, in plain types | Asked by | Row |
|---|---|---|---|
| `Carried`, on the mod `CompanionPacks.OwnersPack` | Put what is worn and held on this body: `dress(body)` | `SessionCompanion` | |
| | The owner clicked in the screen since this was last asked: `wasClicked()`, a boolean | `SessionCompanion` | |
| | From now on the owner may open it, or may not: `opens()`, `shuts()` | `SessionCompanion` | |
| `OwnersHands`, on the mod `PlayersHands` | Give the owner this piece: `take(item, what to do with a refused one)`, the place where it went | `Nourishment` | 17, the order of the places |

The pack's other rules take plain values and ask nothing: `PackRules` (the layout and its words, what a worn slot
takes), used by both `CompanionPack`s; `RecordBound` (how much may be stored) and `PackDoorLines`, used by both
`PackDoor`s; and `ComesIntoPack` (what a click brings in), used on Paper by `PackScreens` and `PackRecordEvents` and
on the mod by `PackMenu`. Rules about the pack that each adapter still holds, with no port: the kit a companion starts
with (row 10), a wrong piece in a worn slot and the order of filling (row 15), and armour from a dispenser (row 18).

What else was asked when the first two lists were written, and stayed on the Paper side then: the owner asleep, which
is still asked on Paper only; the owner matched by an id, which each adapter's own owner type answers (`hasId`), with
no port; the hit's cost in hunger, now `EatingBody.costOfTheLastHit` on the mod.

**The companion's name** (the story's outcome 2) is met on the Paper side: `companion_name_reads.py` finds no line that reads the name from anywhere but the companion, and CI runs it (Verified). The script reads the Paper side's source only; a class of the mod that needs the name is given it as a value, by review, until the script is pointed at both.

**What is out.** The errand port and the rules behind it (decision record 1's own revisit, unchanged), and with them any pack port for work; sleeping; every screen.

## 5. Proof

| What is shown | By | Where it runs |
|---|---|---|
| The NeoForge mod calls the core | A class in the mod that implements `Terrain` on the server's blocks, and one new server check in the NeoForge spike, `core_way_finder_finds_a_route`: it asks `WayFinder.find` for the way round a wall in the check arena and passes only on a found route of 8 steps, the count the core's own unit test gives for the same layout, written as a line of the results file. It asserts that the arena's chunks are loaded (the harness holds them) and never loads one; the terrain refuses a cell in a chunk that is not loaded, which a second check, `terrain_refuses_an_unloaded_chunk`, shows on both platforms. With the call taken out, the check fails | The NeoForge server checks (not in CI: decision record 3) |
| The core is inside the mod jar | The guard of section 3 | CI, in `neoforge-build` |
| The mod loads the core from the jar | One server start, on the development launcher, from the built mod jar placed in the server's `mods` folder, with neither the mod's nor the core's classes on the class path; it must log the check's line. A Gradle task of the NeoForge build makes that start | A workstation, once for each change to the NeoForge build's wiring |
| The core's tests run once with the Paper `check` | The task list and the test result files of one run; and a core test made to fail, which must fail `check`, then put back | A workstation, in the first change |
| The builds cannot drift apart in Gradle or Java | A script, with its own test, that reads the two wrappers' Gradle version and the three builds' Java version and fails on a difference | CI, in `build-and-unit-tests` |
| The Paper plugin is unchanged by the rewiring | The jar's file list and each file's bytes against `main`'s, the version stamp apart | A workstation, in the first change |
| Nothing a companion does has changed | Five full runs of the server checks, AS EXPECTED, at the head of every change that moves a class or rewires a build: Paper's 286 and NeoForge's 38 after the first change (285 and 36 before it, read from `expected-results.tsv`; the first change adds `terrain_refuses_an_unloaded_chunk` on both platforms and `core_way_finder_finds_a_route` on NeoForge). The change that moves the standing-place rules adds five Paper checks, written against the code before the move, so Paper's total is 295 with the four gather checks merged beside it, and 299 with the four following checks of the proof cases merged beside those. The long check is included once, in the change that moves steering | A workstation |
| A moved behaviour still looks right | One played case for each group moved, on a copy of a played world: SES-01 after the arrival rules move, MOV-01 after steering moves, CMB-03 after the fight's rule moves. A result recorded before the move is stale for that case. The pack's screen does not move, so PCK-02 is not played again for this story | A tester |

The baseline is `main`: a change is compared with a recorded full run of the commit it branches from.

## 6. What stays as it is

None of these changes in this story. A change that needs one of them to change stops and asks.

- The plugin's name, its main class, its version stamp and the plugin jar's name. The jar's list of files is unchanged by the first change (criterion 2); a later change adds to it only the classes it names, and a class it moves keeps its name.
- The mod id, the mod jar's name, the key namespace.
- The package names, on both sides and in the core.
- The `/companion` command and every line of text a player or a log reader sees, the lines starting `HALLONIA|` among
  them.
- The system properties, the check ids, the results file's name, the server folders.
- The Gradle task names in use, and the commands in the READMEs.
- The workflow's name and its three jobs' names.

The jar's list of files, change by change: the [jar comparisons](epic-0-gate-jar-comparisons.md).

**Where the list stands now.** Some of it has changed since, most by other work than this story's. Compared with the
story's base, `80eb59e`, at the commit that section 4's last lists were read at. What is not in the table is unchanged,
or was only added to.

| On the list | At the story's base | Now | By | What is on record about it |
|---|---|---|---|---|
| The plugin's name | `HalloniaBodySpike` | `Hallonia` | #510, the normal start | "Settled by the owner on 2026-12-29 (relayed)", in [its design](design/normal-start.md), open point 4 |
| The plugin jar's name | `hallonia-body-spike.jar` | `hallonia.jar`; the checks have a jar of their own, `hallonia-checks.jar` | #510 | The same point names `hallonia.jar` |
| The plugin's main class | `SpikePlugin` | `CompanionPlugin`; the checks' jar starts `SpikePlugin` | #510 | The point does not name the class |
| The keys in saved data, on Paper | `hallonia_spike` | `hallonia`; what was saved under the old key is still read | #510 | The same point names the saved keys. The mod's are unchanged |
| The log's prefix, on Paper | `SPIKE` | `HALLONIA`, as the list above says since then. The mod's lines still start with `SPIKE` | #510 | The same point names the prefix |
| The plugin's version stamp | `0.0.1` and the commit | The number in the file `VERSION`, 0.1.0 today, and the commit | #517, the first Paper prerelease | No ruling on the stamp was found |
| The plugin's packages | One, `dev.hallonia.spike.paper`, and `transport` | Fourteen beside it, `transport` among them; 39 classes are still in the one. The core's and the mod's packages are unchanged | Issue #129, in steps from #502 to #533 | The owner's "Yes, bit by bit (Recommended)" of 2026-12-28, as [known issue M15](known-issues.md) quotes it |
| The mod's Gradle task `runServer` | Ran the checks | Starts the mod for play; `runChecks` runs the checks. The name is kept | #246, a change of this story | No question is recorded |
| Two check ids on Paper | `demo_fresh_after_a_hurt_body_went_has_full_health`, `demo_join_after_a_hurt_body_went_has_full_health` | The same, with `shadow_` before them | #434, the stored record | No ruling was looked for |

## 7. Paths and ignore entries

The core's folder moves once, from `spikes/body-paper/core` to `core/`. The move is a commit of its own, the first of the story's first change: it moves the folder, points the Paper build's settings at the new place so that the build still works at that commit, and corrects the paths. The second commit makes the core an included build.

- **To correct:** every live mention of the old place, in each form it is written in. Three searches over the repository, each run at the change and its hits listed in the pull request: `body-paper/core`; the relative form `(core/` in the Paper spike's README, which links into the core many times; and the build's own names for it (`include("core")`, `project(":core")`, `:core`). On `main` today the first search finds 12 files, some of them history. The source roots that the workflow hands to `paper_internals.py` and `platform_notes.py` are corrected in the same commit, and the scripts' own tests are run.
- **Exempt:** history. The decision records, the recorded runs and results, any text that quotes a commit, and this document's own account of the move keep the old path, because it was true when written. Where a live document quotes history, the quote stays and the sentence around it says what the path is now.
- **Ignore entries:** `core/.gitignore` with `.gradle/` and `build/`; the entry `core/build/` in the Paper spike's ignore file goes. The plugin's version stamp reads any untracked file in the repository as "dirty", so the first build after the move is checked for a clean stamp.
- **The deploy gate** counts the core's files as code, as it does today (a file ending `.md` outside a folder named `src` is a document there as anywhere). Nothing in its rule changes.

## 8. The story's acceptance criteria

S0.4.4, the shared core. As a builder of the NeoForge body, I build it on the core the Paper side uses, so no rule is written twice (`G-02`).

| # | Criterion | Proof |
|---|---|---|
| 1 | The core is a build of its own in `core/`, with no Minecraft, Paper or NeoForge class on its compile path, and both platform builds include it | Build: the core's build file names no dependency but the test library |
| 2 | The Paper plugin jar holds the same files as before the change, the version stamp apart | A comparison against `main`, recorded |
| 3 | The Paper build's `check` runs the core's unit tests exactly once, and a failing core test fails it | The task list and result files of one run; one run with a test made to fail, then put back |
| 4 | The NeoForge mod calls `WayFinder.find` over its own `Terrain` in code that runs on the server, and the server check `core_way_finder_finds_a_route` fails without that call | Server check, seen failing first |
| 5 | The NeoForge `build` fails when the core is not inside the mod jar | Seen once with the embedding taken out, then put back |
| 6 | A server started on the development launcher from the built mod jar alone logs the check's line. An installed NeoForge server is not part of this criterion | One recorded start |
| 7 | Before a behaviour of F0.4 is built on NeoForge, the ports it needs are in the core in plain types, with the lists ruled at that change's reading (section 4); both adapters implement them; and the rule classes that needed only those ports and `Position` are in the core with their unit tests, moved in the same change | Review against the ruled lists; unit tests; criterion 1's proof still holds |
| 8 | No companion rule exists on both sides. A difference between the platforms is in an adapter and is tagged | Review at each change; `platform_notes.py` reports no topic with one side missing |
| 9 | Five full runs of the server checks on each platform are AS EXPECTED at the head of each change, and the played case of section 5 is recorded for each group moved | Recorded runs; the body test plan |
| 10 | Nothing on the list of section 6 has changed | Review; the jar comparison of criterion 2 in the first change, and in each later change the jar's file list against `main`'s with every difference named |
| 11 | The two platform wrappers name the same Gradle version and the three builds the same Java version, and CI fails when they differ | A script with its own test, run in CI; seen failing once on a made-up difference |

Criteria 1 to 6 and 11 are met by the story's first change, before any behaviour is built. Criteria 7 to 9 are met again in each change of S0.4.1 and S0.4.2 that builds a behaviour, and in S0.4.3's. The story closes with the last of them.

## 9. The owner's two choices

Both were put to the owner and answered on 2026-12-13.

| Choice | Recommended | The other way | What turns on it |
|---|---|---|---|
| A. How the builds are joined | The core as an included build (section 3) | One root build | The other way gives one command for everything and the usual shape; it also makes a Paper command load the NeoForge build, and renames the mod jar |
| B. Where the core lives | `core/` at the top level, moved now, once | Leave it in `spikes/body-paper/core` | The owner's ruling SC1 fixed that the core is kept as the product's; the folder was left open. Moving now costs the path corrections of section 7 and rides on runs that are made anyway. Moving later costs the same corrections and five runs of its own. The move was not part of the trial |

- **A, Confirmed.** The owner, asked whether the code that Paper and NeoForge share should become its own small build that both include, answered: "Own small build (Recommended)".
- **B, Confirmed, and with it two changes to the Epic 0 design's outcome 3 that section 4 makes** (steering as a rule shared in the core; no pack port yet, since the pack's one case so far opens a screen). The owner, asked whether to move the shared code to its own top-level folder now and to accept those two changes, after which the design merges, answered: "Yes to all, merge it (Recommended)".

## 10. Order of the work, and what is not known

| Change | Holds | Criteria |
|---|---|---|
| 1, this story's first | Two commits. The folder move with its paths (section 7). Then: the core as its own build; both builds include it; the Paper jar's recipe; `check` wired to the core's tests; the mod's `Terrain`, the call, the server check, the guard, the start from the jar; the comparison of Gradle and Java versions | 1 to 6, 9 to 11 |
| 2, with S0.4.1 | `Position`, `Facing`, `Owner`, `Ground`, `BodyLife`, `BodyPose`; the arrival and standing-place rules into the core | 7 to 10 |
| 3, with S0.4.2 | `BodyState`, `BodyDrive`; steering and the way round into the core; the check for "blocked" on NeoForge | 7 to 10 |
| 4, with S0.4.2 | `Opponents`, `BodyArms`; the fight's rule into the core | 7 to 10 |
| 5, with S0.4.3 | The ports its reading names | 7 to 10 |

Each change is small enough to be read whole, and each ends with `main` working on both platforms.

**Hypotheses, and how each is settled:**

- An installed NeoForge server loads the core from the jar (the loader's own jar-in-jar service does the loading). Tried when a NeoForge server is first installed outside Gradle.
- The included build works on Linux, as CI runs it; the guard, the top-level folder and the core's coordinates work as written. Seen in change 1, whose proofs are section 5's.
- Every use of the owner, the body and the terrain in the behaviour's classes fits its port. Settled by each change's reading (section 4).
- The core's rule for "blocked" holds under NeoForge's movement. Settled by the check in change 3.
- A second Gradle or Java version between the builds was not tested, and is not allowed to arise. Nothing compares them today (`verified_versions.py` compares the Minecraft, Paper and NeoForge versions only), so the first change adds that comparison to CI (criterion 11).

**What will need rework, and why that is acceptable:** the adapters stay spike code; the hunt checks' verdict rule stays written once in each harness (known issue TD-6), because the shared core is a home for the product's rules and not for the check harness; the names still carry "spike"; the check harness stays copied (decision record 2); the guard on the mod jar goes when the NeoForge server checks can run from the jar; `companion_name_reads.py` reads one side until it is pointed at both.

**Measures.** The shared-core design's four measures stand. This story adds one: the count of port interfaces that only one adapter implements, read at the end of each change; its target is 0.

## Standards alignment

| Element | Standard and term | Disposition | Reason |
|---|---|---|---|
| Joining the builds | Gradle composite builds (`includeBuild`, dependency substitution) | Adopt | Section 3 |
| The core inside the mod | NeoForge's jar-in-jar | Adopt | The vendor's stated way for a built mod |
| The core inside the plugin | Classes copied into the plugin jar, as today | Adopt, unchanged | Section 3 |
| Ports | Ports and Adapters: a port speaks in the application's own types | Adapt, staged by behaviour | Decision record 1: two adapters shape a port |
| Small interfaces | Interface segregation | Adopt | Section 4 |
| One rule for "blocked" on both platforms | Don't repeat yourself | Adopt | Section 4 |
| Refactoring | Behaviour kept, proven by the existing checks before and after | Adopt | Section 5 |
| Server checks in CI | Continuous integration of every test | Adapt, unchanged | Decision record 3 |
| A root multi-project build with a common module | The usual layout for multi-loader mods | Not adopted; explained | Section 3, "Not chosen" |
