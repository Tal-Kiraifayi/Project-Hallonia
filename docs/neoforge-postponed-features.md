# NeoForge: postponed features and their seams

Status: **Proposed**, 2026-12-07, for the owner's review. Written at the owner's word of 2026-12-06: "make spec doc md for the postponed neoforge features. So leave the space to enable the feature".

What this file is for: several things are built on Paper first and on NeoForge later. For each one, this file names the **seam**: the interface, module boundary or shared name that has to exist so the feature can be switched on for NeoForge later without restructuring what was built. It also says whether that seam exists today, and which piece of work makes it.

It specifies no behaviour. What a companion does is the same on both platforms (requirement G-02); a feature's behaviour is in the design of the epic that builds it.

Sources: the [shared-core design](shared-core-design.md), the [Epic 0 design](epic-0-proof-of-direction.md), the [loop contract](epic-0-loop-contract.md), [decision record 1](decisions/0001-core-module-now-port-types-later.md), [decision record 2](decisions/0002-check-harness-copied-in-both-spikes.md), [decision record 3](decisions/0003-server-checks-stay-out-of-ci.md), the conventions research (`docs/research/mc-java-mod-conventions.md`), and the repository on `main` at `97a7d06`.

## 1. What is not postponed

The body on NeoForge is Epic 0 work (feature F0.4): a companion appears, walks, follows, fights, opens its pack, eats and raises a shield, seen in a client. The shared core is built with it (shared-core design, section 3).

## 2. Rules that keep the space open

These hold for everything built from now on, on either platform. They are what "leave the space" means in practice, and each ready item handed to a builder carries them.

| # | Rule | Proven by |
|---|---|---|
| 1 | Logic that needs no game class is written in the core, with unit tests | The core compiles with nothing on its classpath, so a game class in it fails the build (decision record 1) |
| 2 | New core code reaches the game only through an interface defined in the core, which an adapter implements. No platform type crosses it | Review; the same build rule |
| 3 | Each line a player is shown is built in one place, from a named message and its values, not assembled across classes | Review |
| 4 | A name both platforms use is one string: the mod id and key namespace, check ids, message names, setting names, permission names | Review; shared ids are compared by the check tooling |
| 5 | A platform difference is tagged `@platform.*` beside the code, in the same commit | `spikes/platform_notes.py` in CI |
| 6 | Nothing built for Paper assumes Paper is the only adapter: no Paper type in a signature the core or a shared document names | Review |

## 3. The postponed features

"Seam today" uses: **Exists**, **Partly**, **Missing**, or **Open** where the feature itself is not decided.

| # | Feature on NeoForge | Why it waits | Belongs to | The seam | Seam today | Made by |
|---|---|---|---|---|---|---|
| 1 | The ports in plain types (owner, worker, errand), and the rule logic behind them in the core | A port shaped by one platform is a guess (decision record 1; owner, 2026-12-06, shared-core design SC2) | Epic 0, F0.4 | The ports themselves, in the core | Partly: `Terrain` is in the core; the other three carry Paper types | The shared-core steps 2 and 3 |
| 2 | The AI loop (the tool endpoint, events, orders, the decision log) | Proof 1 runs on Paper only (Epic 0, decision 6) | Epics 1 and 2 | The loop's core code reaches the game through core interfaces: giving an order and reading its outcome, taking a snapshot, raising an event, handing work to the main server thread, reading settings, writing the log. The protocol logic is already to be game-free (loop contract, section 7; decision record 6) | Missing: the loop is not built | The loop's stories (Epic 0, S0.2.1 to S0.2.5), under rule 2 |
| 3 | The behaviours beyond the body: gathering, crafting, smelting, hunger, sleep, the backlog and triage | F0.4 is the body only | The epic that takes each up, after Epic 0 | The errand port, and each errand's decisions in the core. The rules those errands use are in the core already (triage, backlog, craft planning, hunger, way-finding) | Partly: the rules exist; the errands mix decisions with Paper calls | The shared-core step 3, errand by errand |
| 4 | Translation: language files carried by an optional client side of the mod | Hallonia's text is English strings today; a client side is a later project (requirement G-03) | Not assigned: Open | Named messages with their values (rule 3), held in the core. Paper translates them on the server; NeoForge sends each as a translatable text. Whether a translatable text can carry fallback words for a player without the mod on 26.3 is a Hypothesis, to be read in the game's source | Missing: lines are built as English strings in several Paper classes | The shared-core steps 3 and 4 move the lines; the message names come with the design of translation |
| 5 | A second entry point of the mod for the client | The mod loads on a dedicated server only today | With feature 4 | The mod's entry is split by side, and all game logic stays on the server side | Missing. Whether single-player is in scope is Open | The design of feature 4 |
| 6 | Commands through Brigadier | NeoForge has no command today; Paper's use the older route | With the first product commands | One description of the command tree (words, arguments, the permission each needs) in the core; each adapter registers it with its platform | Missing: parsing is hand-written on the Paper side | The design of commands and permissions |
| 7 | Permissions as declared nodes | The only checks today guard two test commands | With feature 6 | Each command in the tree names its permission; the adapter asks the platform. NeoForge's permission API is Not verified | Missing | The same design, after a short research item |
| 8 | Settings | Paper gets a settings file with the loop; NeoForge has none | With feature 2 on NeoForge | One settings record in the core, with names and defaults; each adapter fills it from its platform's configuration | Missing: made for Paper by the loop's first story | S0.2.1, under rule 4 |
| 9 | Keeping a companion's state across a restart | Not decided for either platform | Not assigned: Open | A store interface in the core; Paper and NeoForge each have their own place to keep data | Open | A product decision first |
| 10 | NeoForge's checks through the game's own test runner, and in CI | Server checks stay out of CI (decision record 3) | Not assigned: Open | Check ids and the expected-results format are shared already; one tool judges both platforms' runs | Exists: 23 check ids are the same on both platforms | A spike, if the owner wants NeoForge checks in CI |
| 11 | One check harness for both platforms | Copied in both spikes on purpose (decision record 2) | With the product's own harness | The check interface is the same file on both sides today | Partly | Decision record 2's revisit |

Feature by feature, the fine detail of what NeoForge still lacks is in the platform notes: 61 notes in Paper files describe a NeoForge side that is not built. `spikes/platform_notes.py` prints the table.

## 4. Open points for the owner

| # | Open point | Proposed |
|---|---|---|
| NF1 | Is this the right list? Anything postponed for NeoForge that is missing, or listed that should not wait | The eleven above |
| NF2 | Rule 3, one place per player-facing line, applies to new work now. Existing lines are moved when their class is next changed, not in a sweep | Yes |
| NF3 | Features 4, 5, 9 and 10 have no epic. Leave them unassigned until Epic 0's gate | Yes |

## 5. Measures

| Measure | Source | Today |
|---|---|---|
| Seams that exist, of the eleven | This table, re-read at each Epic 0 feature's acceptance | 1 exists, 3 partly, 6 missing, 1 open |
| Platform topics with a NeoForge side not built | The platform notes | 61 notes |

## Standards alignment

| Element | Standard and term | Disposition | Reason |
|---|---|---|---|
| Seams | Ports and Adapters: the application defines the port, the platform implements it | Adopt | Section 2, rule 2 |
| Rules in the core | Dependency rule (Clean Architecture) | Adopt | Rule 1 |
| Player-facing text | Translation keys with values (Paper: server-side translation; NeoForge: language files) | Adopt, staged | Feature 4; rule 3 now, keys with the design |
| Shared names | One name for one thing | Adopt | Rule 4 |
| Platform differences | Tags beside the code, collected by a script | Bespoke, recorded in the standards alignment | No published equivalent found |
