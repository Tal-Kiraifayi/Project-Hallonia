# NeoForge: postponed features and their seams

Status: the list of features and the three rules for the loop are **Confirmed** by the owner (section 4); the seams themselves are Proposed until each is designed. Written at the owner's word of 2026-12-06: "make spec doc md for the postponed neoforge features. So leave the space to enable the feature".

What this file is for: several things are built on Paper first and on NeoForge later. For each, this file names the **seam**: the interface, module boundary or shared format that lets the feature be switched on for NeoForge later without restructuring what was built. It says plainly whether that seam is enough, whether it exists today, and which piece of work makes it. Where no design exists yet, it says so.

It specifies no behaviour. What a companion does is the same on both platforms (requirement G-02); a feature's behaviour is in the design of the epic that builds it.

Sources: the [shared-core design](shared-core-design.md) (Proposed), the [Epic 0 design](epic-0-proof-of-direction.md), the [loop contract](epic-0-loop-contract.md), decision records [1](decisions/0001-core-module-now-port-types-later.md), [2](decisions/0002-check-harness-copied-in-both-spikes.md), [3](decisions/0003-server-checks-stay-out-of-ci.md) and [6](decisions/0006-own-mcp-server-for-epic-0.md), the [conventions research](research/mc-java-mod-conventions.md), the platform notes (`spikes/platform_notes.py`), and the repository on `main` at `5ecaff0`.

## 1. What is not postponed

The body on NeoForge is Epic 0 work (feature F0.4): a companion appears, walks, follows, fights, opens its pack, eats, raises a shield and shows its armour, seen in a client. By the owner's rulings in the shared-core design, the core becomes shared, and the ports those behaviours need move into it, as that feature is built.

## 2. Leaving the space, in the work in hand

The work being built now is the AI loop, on Paper only. Five rules keep NeoForge possible without a later restructure. Rules 2 to 4 are Confirmed by the owner in the short form of NF2 (section 4): one core interface; network and JSON code free of Paper types; each line shown to the owner built in one place. The detail beyond those words in the table is Proposed. Each ready item handed to a builder carries them.

| # | Rule | How it is checked |
|---|---|---|
| 1 | The core holds no game class and no library | The build: the core compiles with nothing on its classpath (decision record 1). Exists today |
| 2 | The loop's core code reaches the game through one interface, defined in the core, that speaks the loop contract's own terms: snapshots, orders, outcomes and events as the contract lists them. It names nothing else of the game | The same build rule, and review. The contract's data shapes are platform-neutral already, so this does not guess at a position or a body |
| 3 | The loop's listener and its JSON handling, which the contract puts in the Paper adapter, import nothing from Paper and sit in a package of their own | A check in CI that fails on a Paper import in that package, built with the first loop story |
| 4 | Each new line the owner is shown is built in one method of its own, which takes its values as arguments, the companion's name among them. No message names are invented now | Review |
| 5 | A platform difference is tagged `@platform.*` beside the code, in the same commit | `spikes/platform_notes.py` in CI. Exists today |

## 3. The postponed features

"Seam today": **Exists**, **Partly**, **Missing**, or **Open** where the feature itself is not decided.

| # | Feature on NeoForge | Why it waits | The seam | Is that seam enough? | Seam today | Work that makes it |
|---|---|---|---|---|---|---|
| 1 | The behaviours beyond the body: gathering, crafting, smelting, the backlog and triage, sleep | F0.4 builds the body only. Decision record 1 waits for the first such behaviour on NeoForge | The errand port in plain types, and ports for what errands touch: finding and breaking blocks, items and drops, tools (speed and wear), recipes, the furnace, the request and trade screens | No. The rules are in the core already (triage, backlog, craft planning, fuel, hunger, way-finding). None of those ports is designed, and each errand mixes its decisions with Paper calls | Partly | No design yet. It starts with the first errand built on NeoForge |
| 2 | The AI loop: the tool endpoint, events, orders, the decision log | Proof 1 runs on Paper only (Epic 0, decision 6) | (a) The interface of rule 2. Through it the loop asks which companions are candidates and learns when one is made or ends; takes a snapshot; applies an order and gets the outcome, its effects and what the owner was told; and is handed the game's events (a request with the owner's words, goal finished, no row matches). (b) A clock for the nudge, the gone-after and the wait timers and for the limit of calls of one loop (contract N16, `ai-loop.calls-per-loop`: in the core, so it comes with the loop), and a start and stop with the server. (c) The settings record and the place the log's files go. The log is on without the AI too, and `/companion book` reads it (the Book of Life, step 2): both wait for this row. (d) Rule 3, so the listener and JSON code can be shared as they are. (e) What the AI is told of a companion that did not come: the session's `didNotCome` and `leftWithNobody` passed on to the loop, and `LoopGame.errorOf` (loop contract, section 1) | For the protocol, the queue, the log and the timers: yes, if built to rules 2 and 3. Not by itself: NeoForge also needs the request command (feature 4), the reads behind a snapshot (the ports F0.4 lifts), and an owner port that can record what the owner was told | Missing: the loop is not built | The loop's stories (Epic 0, S0.2.1 to S0.2.5), under rules 2 and 3 |
| 3 | Translation | Hallonia's text is English strings today. The owner, 2026-12-06: "3, go with norm". On NeoForge the norm is language files read by the player's own game, and a server must not translate (conventions research, row 15). A game-side part for players is planned, and players without it still join (V1 proposal, decisions 20 and 21); their experience is not guaranteed (requirement G-03) | Lines built in one place from values (rule 4), so each can become a named message. On Paper the server translates; on NeoForge the files travel with what the player installs. Language files are data: they need no client code | No. Message names are not designed. Whether the files ship in this mod, installed by players who want them, or in the separate client project is Open. Whether a line can carry fallback words for a player without the files, on 26.3, is a Hypothesis | Missing | No design yet |
| 4 | Commands through Brigadier | NeoForge has two commands, `/companion follow` and `/companion hold` (the owner lifted NF3 for them on 2026-12-31), and none of Paper's others; Paper's use plugin.yml and an executor. The conventions research leaves this Open | One description of the command tree in the core: words, typed arguments, suggestions, who sent it and how they are answered, and the permission each needs. Each adapter registers it with its platform | Not designed. Today's command interface takes a Paper player and the demo's companion | Missing | No design yet. Until it exists there is no `/companion ask` on NeoForge, so feature 2 waits on it |
| 5 | Permissions as declared nodes | The owner, 2026-12-06: "4, move towards norm". The only checks today guard two test commands | Each command names its permission; the adapter asks the platform | Not designed. NeoForge's permission API has not been read | Missing | A short research item, then the design of feature 4 |
| 6 | Settings | Paper gets a settings file with the loop | One settings record in the core with names, defaults and accepted values (Epic 0, S0.2.1); each adapter fills it from its platform | Yes for the record. On the NeoForge side the configuration types are named differently in its documentation and in its 26.3 kit (conventions research: Conflicting) | Missing | S0.2.1 makes the record, for Paper |
| 7 | Logging | The core has no logger. Paper and NeoForge use different ones | The format of the lines tools read (`SPIKE|...`) is shared. So is an error's line, `HALLONIA\|error\|...`, whole from the core's `KnownError` on both: the mod has `start-mode`, `body-refused`, `earlier-body`, `not-our-shape` and a join's `unknown`. Not on the mod: `earlier-build` (it has no check for an earlier build), `newer-format` (its record has no format number) and `unknown` for a start that throws. The levels are shared too (the core's `LevelledLog`): an error's line is a warning, what was thrown an error with its stack trace (unit tested; Hypothesis on a server of the mod, whose checks read the lines and not their levels). The lines `earlier-body`, `not-our-shape` and a join's `unknown` are Tested on the mod in server run 193 at 2f4ab26c (GitHub run 53217059412), 2027-01-01, a planted fault each. If core code must log, it does so through an interface the adapter implements | Partly designed: the format only | Partly | No design yet |
| 8 | Keeping a companion's state across a restart | Paper keeps pack, gear, health and hunger in the owner's player file since #498 (2026-12-28, [stored-record page](companion-persistence-stored-record.md)); on NeoForge the same four, in an attachment on the owner's player (slice 5 of [the body](neoforge-body-design.md), Tested headless in GitHub run 53094152712, with stand-in owners): built: written in an attachment on the owner's player, so with its owner's data, as on Paper (code read on main); the owner, 2026-12-31: yes | A store interface in the core | Open. The core's plain item type holds ids and counts and would lose an item's wear | Open | Decided (yes, 2026-12-31) and built; nobody has played it |
| 9 | NeoForge's checks through the game's own test runner, and in CI | Server checks stay out of CI (decision record 3) | The results format, the tool that judges a run, and 23 check ids are shared. 12 of NeoForge's 35 ids are its own | No. It needs an adapter from Hallonia's checks to the game's tests, and the owner's decision on a CI machine accepting the game's licence terms | Partly | A spike, if the owner wants NeoForge checks in CI |
| 10 | A stand-in owner for NeoForge's checks | Not built (platform note `stand-in-player`) | The owner port in plain types, which F0.4 lifts into the core | Yes, once that port exists | Missing | F0.4's core story |
| 11 | NeoForge-only platform work the notes already name: an access transformer for the furnace's burn time; the request, trade and furnace screens; tool wear and food through data components; a hunt goal added when a mob enters the world (untested); a body whose chunk unloads; the metadata that keeps an unmodded client from being flagged (Not verified) | Each belongs to the behaviour that needs it | None in the core beyond the ports of feature 1 | Adapter work | Not applicable | The epic that builds each behaviour; the metadata with F0.4's join case |

The platform notes are the fine-grained list: 61 notes in Paper files describe the NeoForge side, 47 as not built and 9 as untested.

## 4. The owner's rulings

Each row was put to the owner as it reads here. Owner, 2026-12-06 by the owner's date (2026-12-07 UTC): "yes, merging".

| # | Point | Ruling |
|---|---|---|
| NF1 | Is this the right list? Anything postponed for NeoForge that is missing, or listed that should not wait | **Confirmed:** the eleven above |
| NF2 | Rules 2, 3 and 4 bind the AI loop's stories from now on | **Confirmed.** As the owner was asked: the loop reaches the game through one interface in the core; its network and JSON code is kept free of Paper types; each new line the owner is shown is built in one place |
| NF3 | Features 3, 4, 5, 7, 8 and 9 have no design and no epic. Leave them so until Epic 0's gate | **Confirmed.** Owner, 2026-12-31, on a button card: lifted for two commands of feature 4, `/companion follow` and `/companion hold`, and for nothing else |

## 5. Measures

| Measure | Source | Today |
|---|---|---|
| Seams, of the ten that have one | Section 3, re-read at each Epic 0 feature's acceptance | 0 exist, 3 partly, 6 missing, 1 open |
| Notes that describe a NeoForge side not built or untested | The platform notes | 56 of 61 |

## Standards alignment

| Element | Standard and term | Disposition | Reason |
|---|---|---|---|
| Seams | Ports and Adapters: the application defines the port, the platform implements it | Adopt | Rule 2; section 3 |
| The core | Dependency rule (Clean Architecture) | Adopt | Rule 1 |
| When a port is designed | Encapsulate what varies, once the variation is seen | Adopt | Features 1 and 3 to 5 are not designed from one platform |
| Translation | Paper: server-side translation. NeoForge: language files on the player's side | Adopt, not yet designed | Feature 3 |
| Platform differences | Tags beside the code, collected by a script | Bespoke, recorded in the standards alignment | No published equivalent found |
