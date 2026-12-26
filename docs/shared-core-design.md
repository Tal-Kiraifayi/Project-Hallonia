# The shared core: design

Status: the six rulings in section 5 are **Confirmed** by the owner (SC1 to SC4 by 2026-12-07, SC5 and SC6 on 2026-12-13); the rest is Proposed, 2026-12-07. It answers the owner's ruling of 2026-12-06 on the [conventions research](research/mc-java-mod-conventions.md), gap 1: "1, fix this and abstract correctly in alignment with the clean code std."

This file sets the direction and the order. It is not a builder's instruction: the step-by-step criteria are written, and reviewed, when the work is taken up (section 4). Nothing here changes what a companion does.

Sources: requirement G-02 (Confirmed: "one shared Java core, each with a thin adapter"), [decision record 1](decisions/0001-core-module-now-port-types-later.md), [decision record 2](decisions/0002-check-harness-copied-in-both-spikes.md), the [architecture description](architecture.md), the [Epic 0 design](epic-0-proof-of-direction.md), and the repository on `main` at `5ecaff0`. Counts below were read from the repository on 2026-12-07 (Verified unless marked).

## 1. Where it stands

| Fact | Value |
|---|---|
| Builds | Two separate Gradle builds, `spikes/body-paper` and `spikes/body-neoforge`. No build above them |
| Core | A subproject inside the Paper build: 33 classes, 1,906 lines, 428 unit tests, no import outside the JDK |
| NeoForge | Does not use the core and has nothing that could: 5 classes, checks only, no companion rule |
| Ports in the core | One, `Terrain`. Everything else crosses as plain values or functions |
| Ports outside the core | `Owner`, `Worker` and `Errand` sit in the Paper layer and carry Paper types. `Worker` alone holds the body, its steering, its pack and its owner. The core cannot name any of them. Decision record 1 allowed this, with a revisit "when the first V2 behaviour is built on NeoForge" |
| Rule logic on the Paper side | Five classes import nothing from Paper (441 lines: `Workload`, `CurrentErrand`, `TreeChoice`, `GatherStop`, `Report`) and still cannot move, because they name those ports or the demo's companion class. More classes need little of Paper; how many lines that is in all is a Hypothesis (about 1,500) |

One break of the dependency rule (nothing inner names anything outer) besides the ports: 13 production classes name the demo's companion class. Eleven read only its name, to put it in a line the owner is shown; two inventory screens use its type. (Eight more files name it and are the demo itself: the demo mode and the commands.)

Two things that look like breaks and are not: a rule class that builds its own terrain adapter (`StandingPlace`; `WayRound` did too, and is now in the core, given a `Ground`), and a recipe book fetched from a static. All of those are adapter classes. They are a construction habit to tidy when the classes are next changed; so is this one, which came with the body's presence: the presence hands itself to the maker of its death return. (`StandingPlace` was tidied when it moved into the core: it is handed its ground and builds no adapter.)

## 2. The target

The shape the conventions research found for a project that spans Paper and a mod loader (its section 4: LuckPerms, spark): a core with no Minecraft class, and one thin module per platform that implements the core's ports.

```mermaid
flowchart TB
    subgraph core [core: no Minecraft class]
        rules[Rules, tables, way-finding]
        ports[Ports in plain types]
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

The fix is the NeoForge adapter using the core through ports in plain types. That needs NeoForge code that wants the core. Today there is none, so a restructure done ahead of it would prove nothing: a NeoForge build "compiling against" a core it never calls cannot fail.

The work that gives NeoForge that code is Epic 0, feature F0.4, the body on NeoForge: it appears, walks, follows and fights, opens its pack, eats and raises a shield, seen in a client. The shared core is built as F0.4 is built, in this order:

| Step | What happens | Why here |
|---|---|---|
| 1 | The core becomes a module both builds compile against, and the NeoForge build uses a core class in code that runs. The first candidate is way-finding over `Terrain`, which following needs | The first moment a NeoForge use exists to prove it |
| 2 | The eleven classes that read the companion's name from the demo are given it as a value | A class that names the demo cannot move into the core. This is about the text of a line, not about the ports |
| 3 | Before a behaviour of F0.4 is built on NeoForge, the port it needs is lifted into the core in plain types, and both adapters implement it. For walking, following and fighting that is the owner, and the parts of the worker that are the body, its steering and its pack (since SC6: steering is a rule shared in the core, and the pack has no port yet). No companion rule is written a second time | Two adapters shape the port (decision record 1) |
| 4 | Each rule class that needed only those ports moves into the core, with unit tests, in the same change | The rule becomes provable without a server |

What F0.4 does not reach: the `Errand` port, and the rules that work through it (the backlog, triage, gathering, crafting, smelting). F0.4 builds no errand on NeoForge. Those wait for the first such behaviour there, which is decision record 1's own revisit, unchanged. So the record's dispensation is narrowed by F0.4, not closed. It is listed in [NeoForge: postponed features and their seams](neoforge-postponed-features.md).

**What this changes in the Epic 0 design.** That design says a product core module and platform adapters belong to Epic 1, and that a spike "may stub it, never build it"; its section 10 lists what carries forward, and the core is not on the list; F0.4's stories cover the demo, the fifteen proof cases, eating and the shield, and nothing about the core. With the rulings of section 5, three things there change: the core is built in Epic 0 and carries forward; the adapters stay spike code; and F0.4 gains a story for the steps above. Those edits are made in the Epic 0 design (its decision 23, story S0.4.4), on the owner's ruling SC4.

## 4. What must be settled before a builder starts

The design of F0.4's core story has to fix each of these, so nobody chooses them while building:

| # | To settle | Why it is not a free choice |
|---|---|---|
| 1 | How the two builds reach the core (one root build, an included build, or a published artifact); the core's folder and name; its own wrapper, settings and toolchain | Each changes something visible: CI's commands and run time, whether a build's `check` runs the core's tests, how the core's classes get into the plugin jar |
| 2 | How the core's classes reach the NeoForge mod when it runs (the mod's source-set registration, or a jar inside the jar) | A class on the compile path only fails when the server starts |
| 3 | Where the core's tests run in CI, exactly once, and what the NeoForge build job must now build | An included build's tests do not run with the including build's `check` (Hypothesis, to be tried) |
| 4 | The proof that NeoForge uses the core: the named core class, the code that calls it, and the check that fails without it. That check is a server check and stays out of CI (decision record 3) | A dependency nothing calls proves nothing |
| 5 | The first port, and the plain types for a position, a body, its steering and its pack | The core of the design; shaped by both platforms. Steering differs already: by input on NeoForge, by velocity on Paper. Settled by SC6: steering is a rule shared in the core, and the pack has no port yet |
| 6 | Where the companion's name comes from, and which files count as "the demo" | Eleven classes are waiting for it |
| 7 | The full list of what stays unchanged outside the code: plugin name, main class and version stamp, the plugin jar's name and class list, the mod id, the key namespace, the package names, the command, the log lines starting `SPIKE|`, the system properties, the check ids, the results file, the server folders, task names, CI job names | A renamed CI job can orphan a required check |
| 8 | How the checks are run for proof: how many full runs, how the two checks marked as either-result are treated, whether the long check is included, the baseline on `main` first; and which of the Paper proof cases seen in a client are run again after Paper classes move | The project's rule asks five runs of five where an outcome can vary; a case passed before a change is stale after it |
| 9 | The paths to correct in documents, scripts and CI (the platform notes' source roots among them), with the search used and what is exempt (history in decision records and run logs) | "No old path anywhere" is not achievable as a bare rule |
| 10 | The ignore entries for the new module's build output | The plugin's version stamp reads untracked files as "dirty" |
| 11 | The story itself: its acceptance criteria and the requirement it traces to (G-02) | The project builds only what has a story |

That design is written when F0.4 is taken up, and reviewed before it reaches the owner. It is [the shared core story](shared-core-story.md) (Confirmed by the owner, 2026-12-13).

## 5. The owner's rulings

| # | Point | Ruling |
|---|---|---|
| SC1 | Is the core kept as the product's core, or thrown away with the spikes? | **Confirmed**, owner, 2026-12-06: "8# yes", to the recommendation "in place": the core is fixed where the product will keep it. Proposed, not part of that answer: that its folder moves to the top level of the repository (section 4, item 1) Settled by SC6 |
| SC2 | The ports in plain types: now, from the Paper side alone, or with the NeoForge body? | **Confirmed**, owner, 2026-12-06: "8# yes", to the recommendation "with the NeoForge body" |
| SC3 | Which comes first for the one builder: the AI loop's game-side stories (F0.2), or the NeoForge body with the shared core (F0.4)? | **Confirmed**, owner, 2026-12-06: "loop first". The owner had first answered "8# yes" to a restructure of the core ahead of the loop's stories; that restructure was then withdrawn as unprovable, the owner was told so, and chose the order again |
| SC4 | The Epic 0 design is edited to match: the core is built in Epic 0 and carries forward, and F0.4 gains a story for section 3's steps | **Confirmed**, owner, 2026-12-06 by the owner's date (2026-12-07 UTC): "yes, merging". It moves a piece of Epic 1 into Epic 0, which that design had ruled out; the owner was told so. Done in the Epic 0 design: its decision 23 and story S0.4.4 |
| SC5 | How the two builds are joined to the core: its own small build that both include, or one build for everything ([the shared core story](shared-core-story.md), section 9, choice A) | **Confirmed**, owner, 2026-12-13: "Own small build (Recommended)" |
| SC6 | The core's folder moves to the repository's top level now; steering becomes a rule shared in the core; the pack gets no port yet, since its one case so far opens a screen (the same design, section 9, choice B, and section 4). This settles what SC1 left Proposed | **Confirmed**, owner, 2026-12-13: "Yes to all, merge it (Recommended)" |

What keeps the space open for NeoForge meanwhile, feature by feature, is in the postponed-features file, written at the owner's word.

## 6. Measures

| Measure | Source | Today | Target |
|---|---|---|---|
| Share of lines in the core, of the core and the Paper side together (demo, commands and screens included; harness excluded) | Line counts per module | 18% (1,906 of 10,356) | Rises with each port moved; no threshold set |
| Production classes that read the companion's name from the demo | A script that lists them, with its own test | 11 | 0 after step 2 |
| Companion rules written on both platforms | Review at each F0.4 step | 0 (NeoForge has none) | 0 |
| Platform topics tagged on one side only | The platform notes | 0 | 0 |

## 7. What will need rework, and why that is acceptable

- **The spike adapters.** Still spike code. Epic 1 decides what of them is kept.
- **Names.** Package names, the plugin name and the mod id carry "spike". They change once, with the product's name.
- **The check harness, copied twice.** Decision record 2 stands until the product's own harness is started.
- **The loop's core code** (Epic 0, F0.2) is written in the core where it is today and moves with the module in step 1. A folder move, not a rewrite.
- **61 notes inside Paper files describe the NeoForge side.** 47 of them say it is not built and 9 that it is untested. They are corrected as F0.4 and later work build that side.

## Standards alignment

| Element | Standard and term | Disposition | Reason |
|---|---|---|---|
| Module shape | A Minecraft-free common module with one module per platform (LuckPerms, spark; conventions research, section 4) | Adopt | A Paper and NeoForge pair shares no vanilla layer |
| Direction of dependencies | Dependency rule (Clean Architecture); Ports and Adapters | Adopt | Section 2 |
| Ports in plain types | Ports and Adapters: a port speaks in the application's own types | Adapt, staged | The ports F0.4 needs, with F0.4. The errand port under decision record 1's revisit, unchanged |
| When to abstract | Encapsulate what varies, once the variation is seen | Adopt | SC2 |
| Order of the work | Evidence first for what has none (Epic 0 design, section 4) | Adopt | SC3 |
| One test for both platforms | Requirement `Q-05` (Proposed) | Adopt | Section 2 |
| Check harness | No duplication | Deviate, unchanged | Decision record 2 |
