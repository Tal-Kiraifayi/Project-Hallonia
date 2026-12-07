# The shared core: design

Status: **Proposed**, 2026-12-07, for the owner's review. It answers the owner's ruling of 2026-12-06 on the conventions research (`docs/research/mc-java-mod-conventions.md`, gap 1): "1, fix this and abstract correctly in alignment with the clean code std."

This file sets the direction and the order. It is not yet a set of instructions a builder can follow: the step-by-step criteria are written, and reviewed, when the work is taken up (section 4). Nothing here changes what a companion does.

Sources: requirement G-02 (Confirmed: "one shared Java core, each with a thin adapter"), [decision record 1](decisions/0001-core-module-now-port-types-later.md), [decision record 2](decisions/0002-check-harness-copied-in-both-spikes.md), the [architecture description](architecture.md), the [Epic 0 design](epic-0-proof-of-direction.md), and the repository on `main` at `97a7d06`. Counts below were read from the repository on 2026-12-07.

## 1. Where it stands

| Fact | Value |
|---|---|
| Builds | Two separate Gradle builds, `spikes/body-paper` and `spikes/body-neoforge`. No build above them |
| Core | A subproject inside the Paper build: 33 classes, 1,906 lines, 428 unit tests, no import outside the JDK |
| NeoForge | Does not use the core and has nothing that could: 5 classes, checks only, no companion rule |
| Ports in the core | One, `Terrain`. Everything else crosses as plain values or functions |
| Ports outside the core | `Owner`, `Worker` and `Errand` sit in the Paper layer and carry Paper types (a position, a mob, the body). The core cannot name them. Decision record 1 allowed this until a second adapter exists |
| Rule logic on the Paper side | Classes that decide but hold a Paper type only through those three ports. Five have no Paper import at all (441 lines); more need little. An estimate puts the whole group near 1,500 lines (Hypothesis) |

One real break of the dependency rule (nothing inner names anything outer) besides the ports: 21 production classes on the Paper side name the demo's companion class, 16 of them only to read its name, and two inventory screens and the command interface use its type.

Two things that look like breaks and are not: rule classes that build their own terrain adapter (`WayRound`, `StandingPlace`), and a recipe book fetched from a static. All of those are adapter classes. They are a construction habit to tidy when the classes are next changed, not a reason for a change of their own.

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

1. The core is a module of its own, outside either platform's build, and both platform builds compile against it.
2. The core names no platform, no demo and no harness. Each adapter names the core and its own platform, never the other adapter.
3. A rule lives in the core once, proven by one unit test for both platforms (`Q-05`, Proposed).
4. A platform difference lives in an adapter, tagged `@platform.*` as today. A class that moves into the core leaves its platform notes in the adapters.

## 3. How it is done: with the body on NeoForge, not before it

The fix is the NeoForge adapter using the core through ports in plain types. That needs NeoForge code that wants the core. Today there is none, so a restructure done now would move folders and prove nothing: a NeoForge build "compiling against" a core it never calls cannot fail.

The work that gives NeoForge that code already exists in the plan: Epic 0, feature F0.4, the body on NeoForge (it walks, follows and fights, seen in a client). So the shared core is built as F0.4 is built, in this order:

| Step | What happens | Why here |
|---|---|---|
| 1 | The core becomes a module at the top level of the repository, and the NeoForge build uses a core class in code that runs | The first moment a NeoForge use exists to prove it |
| 2 | Before a behaviour is built on NeoForge, the port it needs is lifted into the core in plain types, and both adapters implement it. No companion rule is written a second time | Two adapters shape the port (decision record 1) |
| 3 | Each rule class that needed only that port moves into the core, with unit tests, in the same change | The rule becomes provable without a server |
| 4 | The production classes stop naming the demo's companion class: the name is passed in, and the screens and commands work through an interface the companion implements | It is the same seam the ports need; designing it apart would do it twice |
| 5 | When the last of the three ports has moved, decision record 1's dispensation is closed | — |

Decision record 1 set its revisit for "the first V2 behaviour built on NeoForge". The owner's ruling brings it forward: F0.4's behaviours (walk, follow, fight) are the trigger now. The record gets a dated note saying so, with its present numbers, when step 1 is done.

## 4. What must be settled before a builder starts

An independent review of an earlier draft of this file found that a restructure cannot be handed over on the lines above alone. The design for F0.4's first step has to fix each of these, so nobody chooses them while building:

| # | To settle | Why it is not a free choice |
|---|---|---|
| 1 | How the two builds reach the core (one root build, an included build, or a published artifact), the core's folder and name, its own wrapper and settings | Each changes something visible: CI's commands and run time, whether a build's `check` runs the core's tests, how the core's classes get into the plugin jar |
| 2 | Where the core's tests run in CI, exactly once | An included build's tests do not run with the including build's `check` (Hypothesis, to be tried) |
| 3 | The proof that NeoForge uses the core: a named core class used in code that runs, and the check that fails without it | A dependency nothing calls proves nothing |
| 4 | The first port, and the plain types for a position and a body | The core of the design; shaped by both platforms |
| 5 | The interface that replaces the demo's companion class for the screens and commands, its methods, and which files count as "the demo" | A new interface is a design choice, not a move |
| 6 | The full list of what stays unchanged outside the code: plugin name, main class and version stamp, the plugin jar's name and class list, the mod id, the key namespace, the command, the log lines starting `SPIKE|`, the system properties, the check ids, the results file, the server folders, task names, CI job names | A renamed CI job can orphan a required check |
| 7 | How the checks are run for proof: how many full runs, how the two checks marked as either-result are treated, whether the long check is included, the baseline on `main` first | The project's rule asks five runs of five where an outcome can vary |
| 8 | The paths to correct in documents and scripts, with the search used and what is exempt (history in decision records and run logs) | "No old path anywhere" is not achievable as a bare rule |
| 9 | The ignore entries for the new module's build output | The plugin's version stamp reads untracked files as "dirty" |

That design is written when F0.4 is taken up, and reviewed before it reaches the owner.

## 5. Open points for the owner

What keeps the space open for NeoForge meanwhile, feature by feature, is in [NeoForge: postponed features and their seams](neoforge-postponed-features.md), written at the owner's word.

| # | Open point | Proposed | What it changes | Status |
|---|---|---|---|---|
| SC1 | Is the core kept as the product's core, or thrown away with the spikes? | Kept: the top-level core is the product's core from then on | The Epic 0 design says spike code is thrown away and lists what carries forward; the core is not on that list. This adds it. The spikes' adapters stay spike code | **Confirmed**, owner, 2026-12-06: "8# yes", to the three open points of this file as they then stood |
| SC2 | The ports in plain types: now, from the Paper side alone, or with the NeoForge body? | With the NeoForge body (section 3) | "Abstract correctly" can be read as "now". Now means designing a position and a body from one platform and redoing them when the second arrives | **Confirmed**, owner, 2026-12-06: "8# yes" |
| SC3 | Which comes first for the one builder: the AI loop's game-side stories (F0.2), or the NeoForge body with the shared core (F0.4)? | The AI loop first | The Epic 0 design orders features by risk, evidence first for what has none, and the loop has none. The cost: the shared core is fixed after the loop's stories, not before. The other order is possible: the two features do not depend on each other | **Open.** The owner's "8# yes" answered an earlier form of this point: a restructure of the core ahead of the loop's stories. This file no longer proposes that restructure, so the answer does not carry over |

This file no longer proposes a restructure ahead of both. An earlier draft did; the review showed it would have moved folders without a proof that could fail.

## 6. Measures

| Measure | Source | Today | Target |
|---|---|---|---|
| Share of the Paper side's and the core's lines that are in the core | Line counts: core main against core main plus Paper main | 18% (1,906 of 10,356) | Rises with each port moved; no threshold set |
| Production classes outside the demo that name the demo's companion class | A script that lists them, with its own test | 21 | 0 after step 4 |
| Companion rules written on both platforms | Review at each F0.4 step | 0 (NeoForge has none) | 0 |
| Platform topics tagged on one side only | The platform notes | 0 | 0 |

## 7. What will need rework, and why that is acceptable

- **The spike adapters.** Still spike code. Epic 1 decides what of them is kept.
- **Names.** Package names, the plugin name and the mod id carry "spike". They change once, with the product's name.
- **The check harness, copied twice.** Decision record 2 stands until the product's own harness is started.
- **The loop's core code** (Epic 0, F0.2) is written in the core where it is today and moves with the module in step 1. A folder move, not a rewrite.
- **61 NeoForge notes inside Paper files** describe NeoForge code that is not built. They become real, or are corrected, as F0.4 builds that code.

## Standards alignment

| Element | Standard and term | Disposition | Reason |
|---|---|---|---|
| Module shape | A Minecraft-free common module with one module per platform (LuckPerms, spark; conventions research, section 4) | Adopt | A Paper and NeoForge pair shares no vanilla layer |
| Direction of dependencies | Dependency rule (Clean Architecture); Ports and Adapters | Adopt | Section 2 |
| Ports in plain types | Ports and Adapters: a port speaks in the application's own types | Adapt, staged | With the second adapter. Decision record 1, kept, its trigger brought forward to F0.4 |
| When to abstract | Encapsulate what varies, once the variation is seen | Adopt | SC2 |
| Order of the work | Evidence first for what has none (Epic 0 design, section 4) | Adopt | SC3 |
| One test for both platforms | Requirement `Q-05` (Proposed) | Adopt | Section 2 |
| Check harness | No duplication | Deviate, unchanged | Decision record 2 |
