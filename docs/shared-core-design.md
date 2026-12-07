# The shared core: design

Status: **Proposed**, 2026-12-07, for the owner's review. It answers the owner's ruling of 2026-12-06 on the [conventions research](research/mc-java-mod-conventions.md), gap 1: "1, fix this and abstract correctly in alignment with the clean code std."

This file says **what** the shared core has to become and how each step is judged. How the builds are wired, and how each class is moved, is decided when a step is picked up, inside the limits written here. Nothing here changes what a companion does.

Sources: requirement G-02 (Confirmed: "one shared Java core, each with a thin adapter"), [decision record 1](decisions/0001-core-module-now-port-types-later.md), [decision record 2](decisions/0002-check-harness-copied-in-both-spikes.md), the [architecture description](architecture.md), the [standards alignment](standards-alignment.md), and the repository on `main` at `97a7d06`.

## 1. Where it stands

| Fact | Value |
|---|---|
| Builds | Two separate Gradle builds, `spikes/body-paper` and `spikes/body-neoforge`. No build above them |
| Core | A subproject inside the Paper build. 33 classes, 1,906 lines, 428 unit tests, no import outside the JDK. About 18% of production lines |
| NeoForge | Does not use the core. It holds checks only: 5 classes, no companion rule |
| Ports in the core | One: `Terrain`. Everything else crosses as plain values or functions |
| Ports outside the core | `Owner`, `Worker` and `Errand` sit in the Paper layer and carry Paper types (a position, a mob, the body). The core cannot name them. Decision record 1 allowed this until a second adapter exists |
| Rule logic stranded on the Paper side | 16 classes, about 1,500 lines, with little or no need of a Paper type, held there by those three ports |

Where the dependency rule is broken today, beyond the ports (the rule: nothing inner names anything outer):

| # | Break | Where |
|---|---|---|
| 1 | Production classes name the demo: over a dozen read the companion's name from the demo's class, and two screens use the demo's type | `DemoCompanion.NAME` across `src/main`; `PackScreens`, `RequestScreens` |
| 2 | Rule classes build their own adapter | `WayRound` and `StandingPlace` construct `BlockTerrain` |
| 3 | The recipe book is a lazy static | `RecipeBook.ofServer()` |

## 2. The target

The shape the conventions research found for a project that spans Paper and a mod loader (its section 4: LuckPerms, spark): a core with no Minecraft class, and one thin module per platform that implements the core's ports.

```mermaid
flowchart TB
    subgraph core [core: no Minecraft class]
        rules[Rules, tables, way-finding]
        ports[Ports in plain types: terrain, owner, worker, errand]
    end
    paper[paper adapter: Paper API only] --> core
    neoforge[neoforge adapter: NeoForge only] --> core
    demo[demo and commands] --> paper
    checksP[check harness, Paper] --> paper
    checksN[check harness, NeoForge] --> neoforge
```

Rules the target holds to:

1. The core is a module of its own, outside either platform's build, and both platform builds compile against it.
2. The core names no platform, no demo and no harness. Each adapter names the core and its own platform, never the other adapter.
3. A rule lives in the core once. The same unit test proves it for both platforms (`Q-05`).
4. A platform difference lives in an adapter, tagged `@platform.*` as today.

## 3. Two stages

The ruling asks for two different things. They are separated because one is safe to do now and the other is not.

### Stage 1: make the core shared, and close the breaks that need no new type

A restructure. No behaviour changes, no port is redesigned.

| # | Acceptance criterion | Proof |
|---|---|---|
| 1 | The core is a module at the top level of the repository, outside both platform builds. Its 33 classes and their tests move unchanged | Review: the move shows as renames |
| 2 | The Paper build and the NeoForge build both compile against that one module. Neither holds a copy | The two build checks |
| 3 | The core still compiles with nothing on its classpath, so a game class in it fails the build | Unit: the build; a note in the pull request of the trial that proved it fails |
| 4 | The core's 428 unit tests pass, none edited, and CI runs them once | The build check |
| 5 | No class outside the demo names the demo. The companion's name reaches the classes that say it as a value passed in | Review; a check in CI or a unit test that fails if a class outside the demo group imports or names the demo's class |
| 6 | No rule class constructs its adapter: `WayRound` and `StandingPlace` are given a `Terrain` | Review |
| 7 | The recipe book is passed in, not fetched from a static | Review |
| 8 | Paper's 174 headless checks and NeoForge's 35 read "AS EXPECTED", with both `expected-results.tsv` files unchanged | Server check, run on a workstation as decision record 3 has it |
| 9 | Everything visible from outside is unchanged: the plugin's name and main class, the mod id, the jar's name, the command, the log lines starting `SPIKE|`, the system properties, the check ids | Review; the two builds; one join on the test server after redeploy |
| 10 | The platform notes still pass, with the same count of tags and topics as before the move (153 and 77 on `main` today), and CI scans every source root that holds a tag | The build check |
| 11 | Every path the move changes is corrected where it is written: CI, the README files, the architecture description, the standards alignment, `CLAUDE.md`, the scripts beside the builds | Review: a search for the old path finds nothing |
| 12 | Decision record 1 is brought up to date: the core's present size, and its revisit trigger pointing at stage 2 | Review |

Limits for stage 1:
- The two platform folders stay where they are. Their server folders and the scripts beside them are found by relative path, and the test server lives there.
- Package names, the plugin's name and the mod id do not change. They wait for the product's name.
- The check harness stays copied in both spikes (decision record 2).
- Refactoring only: a failing test is not "fixed" by changing what it expects.

### Stage 2: the ports in plain types, shaped by two adapters

`Owner`, `Worker` and `Errand` move into the core in plain types, and the stranded rule logic follows them. This is the "abstract correctly" half of the ruling.

It is **not** done from the Paper side alone. Decision record 1 gives the reason, and it still holds: a port designed from one example is a guess, and the foundation asks for an abstraction when the variation is seen. The second example arrives with the body on NeoForge (Epic 0, feature F0.4), which needs the companion to walk, follow and fight there.

So stage 2 is done port by port, as part of F0.4:

| # | Acceptance criterion | Proof |
|---|---|---|
| 1 | Before a behaviour is built on NeoForge, the port it needs is lifted into the core in plain types, and both adapters implement it. No companion rule is written a second time on NeoForge | Review |
| 2 | Each rule class that needed only that port moves into the core with unit tests, in the same change | Unit |
| 3 | The share of production lines in the core is recorded at each step. It is 18% today | Measurement |
| 4 | When the last of the three ports has moved, decision record 1's dispensation is closed | Review |

Stage 2 gets its own design before it starts: which port first, and the plain types for a position and a body. That design is written when F0.4 is taken up.

## 4. What this does to the order of work

- Stage 1 comes before the stories that change the game's code for the AI loop (Epic 0, S0.2.1 to S0.2.5). Reason: they touch the same files (the build files, the demo's classes, the commands), and two changes in the same files at once collide. The loop's new core code is then written in the core's final place.
- The stories that need no game code (the Claude Code package, the evaluation set and its tools) do not wait.
- Stage 2 rides with F0.4.

## 5. Open points for the owner

| # | Open point | Proposed | Why it is open |
|---|---|---|---|
| SC1 | Fix this in place, in the product's shape, or inside the spikes as throwaway? | In place: the top-level core is the product's core from now on. The spikes' adapters stay spike code until Epic 1 replaces or keeps them | The Epic 0 design calls spike code throwaway and puts the product's core in Epic 1. The core's rules and 428 tests are worth keeping, and doing this twice is waste. It brings one piece of Epic 1 forward, ahead of the Epic 0 gate |
| SC2 | The ports: plain types now, from Paper alone, or with the NeoForge body? | With the NeoForge body (stage 2 above) | "Abstract correctly" can be read as "now". Doing it now means designing a position and a body from one platform and redoing them when the second arrives |
| SC3 | Stage 1 before the loop's game-side stories? | Yes | It delays the first loop story by the length of stage 1 |

## 6. Measures

| Measure | Source | Today | Target |
|---|---|---|---|
| Share of production lines in the core | Line counts per module | 18% | Rises with each port moved; no threshold set |
| Classes outside the demo that name the demo | The check of stage 1, criterion 5 | Over a dozen | 0 |
| Rules written on both platforms | Review at each F0.4 step | 0 (NeoForge has none) | 0 |
| Platform topics tagged on one side only | The platform notes | 0 | 0 |

## 7. What will need rework, and why that is acceptable

- **The spike adapters.** Still spike code. Epic 1 decides what of them is kept.
- **Names.** Package names, the plugin name and the mod id carry "spike". They change once, with the product's name.
- **The check harness, copied twice.** Decision record 2 stands until the product's own harness is started.
- **59 NeoForge notes inside Paper files** describe NeoForge code that is not built. They become real, or are corrected, as stage 2 builds that code.

## Standards alignment

| Element | Standard and term | Disposition | Reason |
|---|---|---|---|
| Module shape | A Minecraft-free common module with one module per platform (LuckPerms, spark; conventions research, section 4) | Adopt | A Paper and NeoForge pair shares no vanilla layer |
| Direction of dependencies | Dependency rule (Clean Architecture); Ports and Adapters | Adopt | Section 2, rules 1 and 2 |
| Stage 1 | Refactoring: behaviour unchanged, proven by the existing tests and checks | Adopt | Section 3 |
| Ports in plain types | Ports and Adapters: a port speaks in the application's own types | Adapt, staged | Stage 2, with the second adapter. Decision record 1, kept and updated |
| When to abstract | Encapsulate what varies, once the variation is seen | Adopt | SC2 |
| One test for both platforms | Requirement `Q-05` | Adopt | Section 2, rule 3 |
| Check harness | No duplication | Deviate, unchanged | Decision record 2 |
