# Automation Kaizen

How Hallonia's orchestrator dispatches work to cheaper models and to code, and what each dispatch taught. Living document: small changes after every wave of work, never a rewrite.

- **Read before** dispatching any sub-agent or session: section 2 (which model) and section 3 (the brief).
- **Write after** each dispatch: one row in section 5. A lesson that recurs becomes a row in section 4 and, if it changes the routing, a row in section 2.
- **Baseline:** [retrospective 2026-12-05](../retrospectives/2026-12-05.md), entry 1. How the team around this runs: [playbook](README.md).
- **Labels:** **Tested** (a dispatch at this tier was accepted: merged, or passed review), **Trial** (being tried, no result yet), **Hypothesis** (not tried).

## 1. Standards alignment

| Element | Standard and term | Disposition | Reason |
|---|---|---|---|
| This document | Kaizen; ITIL continual improvement register | Adopt | Small, recorded, measured improvements |
| Lessons | KCS article (Evolve Loop): issue, cause, resolution | Adopt | Section 4 uses its fields |
| Choosing a model | Decision table (DMN style), a tier 1 rule in the owner's SOP | Adopt | Section 2. Ends in escalation, as the SOP requires |
| Orchestrator and workers | Anthropic orchestrator-workers; the SOP's section 7 | Adopt | The orchestrator plans, decides and verifies; workers do bounded work |
| The brief | The SOP's brief fields: goal, inputs, out of scope, done criteria, output shape | Adapt | Adds the fields Hallonia's dispatches showed were missing (section 3) |
| Review of worker output | Maker-checker | Adopt | The checker is never the maker; a second model family for adversarial review |
| Measures | ITIL continual improvement; DORA change failure rate applied to dispatches | Adapt | Section 6 |

## 2. Routing table: which tier does the work

First row that matches wins. The role card holds the model, effort, tools and turn cap; this table says which card, and why. Effort "default" means unset.

```mermaid
flowchart TD
    W["A piece of work"] --> Q1{"Fixed steps,<br/>same every time?"}
    Q1 -- "yes" --> SC["Script, no model<br/>row 1"]
    Q1 -- "no" --> Q2{"Read-only?"}
    Q2 -- "yes" --> Q2b{"Code against principles,<br/>or facts from sources?"}
    Q2b -- "code" --> RV["reviewer · Sonnet<br/>row 2"]
    Q2b -- "facts" --> RE["researcher · Sonnet<br/>row 6"]
    Q2 -- "no" --> Q3{"Behaviour must<br/>not change?"}
    Q3 -- "yes" --> Q3b{"Needs design<br/>judgement?"}
    Q3b -- "no" --> RF["refactorer · Sonnet<br/>row 3"]
    Q3b -- "yes" --> RFO["refactorer · Opus<br/>row 7"]
    Q3 -- "no" --> Q4{"Tests, docs,<br/>or behaviour?"}
    Q4 -- "tests" --> TW["test writer · Sonnet<br/>row 4"]
    Q4 -- "docs" --> DW["doc writer · Sonnet<br/>row 5"]
    Q4 -- "behaviour or defect" --> BU["builder · Opus high<br/>rows 8, 9"]
    Q4 -- "none of these" --> ESC["ORC decides,<br/>review session adds a row<br/>row 14"]
```

Testing as a player (row 11), planning (row 12) and review (row 13) stay with the orchestrator and the review session, not with workers.

| # | Work shape | Role card | Model, effort | Status | Evidence |
|---|---|---|---|---|---|
| 1 | Fixed steps: build, deploy, restart a server, rebuild a test world, collect check results | None: a script | No model | Tested | `make-town-server.sh`, build stamp, CI |
| 2 | Read-only review of one code area against named principles, findings cite IDs | `hallonia-reviewer` | Sonnet, default | Tested | Five reviews, 2026-12-04, became the six structural gaps |
| 3 | Mechanical change with byte-for-byte rules: move code, split a file, rename | `hallonia-refactorer` | Sonnet, default | Tested | `Checks` and `DemoMode` splits, pull request 3 |
| 4 | Unit tests whose expected values come from stated rules, not from running the code | `hallonia-test-writer` | Sonnet, default | Tested | Core tests and script tests, pull request 3 |
| 5 | Restructure documents from sources named in the brief (checklists, tables, test plans) | `hallonia-doc-writer` | Sonnet, default | Hypothesis | Done once by a Fable fork |
| 6 | Read-only web or source research with URLs and Verified / Not verified marks | `hallonia-researcher` | Sonnet, default | Tested once | Sub-agent format check, 2026-12-05; three earlier runs on an inherited Fable |
| 7 | Refactor that needs design judgement: a class with many jobs, duplicates whose numbers drifted | `hallonia-refactorer`, called with `model: opus` | Opus, default | Tested | `DemoCompanion` split, gathering de-duplication, pull request 3 |
| 8 | New game behaviour from vanilla source with a player's numbers, with its checks | `hallonia-builder` | Opus, high | Trial | Hunger, crafting and gathering were built on an inherited Fable; try the next one on Opus and compare (section 6) |
| 9 | Defect fix from manual run evidence: reproduce with a failing check, then fix | `hallonia-builder` | Opus, high | Hypothesis | — |
| 10 | Adversarial review of merged work | None: Codex CLI, read-only | Codex | Tested | 22 findings, then 13; pull requests 5 and 6 |
| 11 | Testing as a player: driving the client, reading each still as a player before as evidence | None: the orchestrator | Fable, high | Tested | Owner, 2026-12-05: no real-time constraint, so take the time to reason as a player |
| 12 | Planning, owner decisions, requirements, verifying worker reports | None: the orchestrator | Owner's choice (Open) | — | — |
| 13 | Review of the orchestrator, retrospectives, playbook and role cards | None: the review session | Owner's choice | — | Scrum Master accountability (playbook section 1) |
| 14 | No row matches | Orchestrator decides, then the review session adds a row | — | — | Functional escalation |

Rules that hold for every row:

- Dispatch through the role card, and do not pass `model` at call time unless the row says so: a call-time model overrides the card's (Fact, Claude Code sub-agent documentation). Row 7 is the one sanctioned override.
- For a worker **session** (long builds with their own server), pass the card's model and effort to the session start, use a worktree, and make the brief's first line point to the card.
- A sub-agent or session given no model at all inherits the orchestrator's (Fact: all three V2 builders ran on Fable).
- A row moves to a cheaper tier only after a dispatch there is accepted. A row moves up after two rejected dispatches at its tier.
- Work that runs twice with the same shape becomes a script, a skill or a brief template, not a third hand-written brief.

## 3. Brief template

Copy, fill, delete what does not apply. Fields marked * were added after a Hallonia dispatch needed them.

```
Goal: one sentence, and the owner's decision it serves, quoted with its date.
Where: the absolute worktree path and branch. *What "the main checkout" means here, and that it is not to be touched.
*Port: the server port this worker may use (one per worker).
Files: what this worker may create or edit. Everything else is read-only.
Read first: the documents and code to read before designing, by path.
Facts already established: each with Fact / Hypothesis, and how to prove the hypotheses.
Build: numbered steps in order. A stretch step only after the others are committed.
Known limits: what to record, not solve.
Out of scope: by name.
Done criteria:
  - checks that pass, *and for a check that can vary (drops, mob moves): N full runs, all passing (default 5);
  - *test set-ups say how each thing came to be there: found, made by playing, or conjured by command (player heuristics R2, R11);
  - commits made, nothing pushed unless this brief says so.
Report: *first line = branch, commit, "server checks N of M", and what was not seen in a client.
Role card: the card's name and the routing row (section 2). The card sets model and effort.
```

## 4. Lessons register

A lesson's life, by the KCS Evolve Loop:

```mermaid
stateDiagram-v2
    [*] --> Open: observed in a dispatch,<br/>a run or a review
    Open --> Trial: countermeasure chosen
    Trial --> Adopted: measure improved
    Trial --> Open: did not help
    Adopted --> Retired: no longer needed,<br/>reason recorded
    Adopted --> Standards: not Hallonia-specific,<br/>copied to the standards repo
    Retired --> [*]
```

| ID | Date | Observed | Cause | Countermeasure | Status |
|---|---|---|---|---|---|
| K1 | 12-04 | Three V2 builders, a fork and three research agents ran on Fable | `model` not set, so inherited | Routing table; "always set model" rule | Adopted |
| K2 | 12-04 | All three builders needed the same clarifying message 1 to 2 minutes after start | "The main checkout" was not defined in the brief | Brief field "Where" | Adopted |
| K3 | 12-04 | A gathering check failed 1 run in 2 after the builder reported done; a second round followed | Done criteria had no repeat-run rule for checks that vary | Brief done criteria: N runs, all passing | Adopted |
| K4 | 12-04 to 12-05 | Builders reported 61 to 65 checks passing; manual run 1 found 16 partial and 3 failing | A server check proves what the server did, not what a player sees | Report leads with evidence type; a feature is done when its manual cases are run | Adopted |
| K5 | 12-05 | Owner corrected the test approach in four messages: props set by command, mobs removed, villagers killed | Tests designed as acceptance checks, not as play | `docs/player-heuristics.md` in every test brief; tests on a copy of a played world | Trial |
| K6 | 12-02 to 12-05 | Orchestrator thread: 706 shell calls, 139 desktop batches, 213 file edits and writes, 12 compactions | Hands-on work kept on the orchestrator | Routing rows 1 and 5; one deploy script; a new orchestrator session per epic with a hand-over note | Trial |
| K7 | 12-05 | Three sessions share the main checkout; it is 31 commits behind `main` with another session's uncommitted files | Sessions started without a worktree | Every writing session gets a worktree | Trial |
| K8 | 12-02 | Owner had to say "commit first", "push branch first" before tests | No rule | A tested build is already pushed | Adopted (project memory) |
| K9 | 12-05 | A second model family found 22 issues in merged work, 13 more in the fixes | — (good practice) | Maker-checker with Codex after each wave | Adopted |
| K10 | 12-04 | A fork wrote one file while the orchestrator built the test town, with no collision | Brief gave the fork one file and forbade git, servers and terminals | Single-file ownership for parallel doc work | Adopted |
| K11 | 12-05 | Routing lived only in prose, so each dispatch chose its model by hand | No configuration item held the routing | Role cards in `.claude/agents/` pin model, effort, tools and turn caps; this table points to them | Trial |
| K12 | 12-05 | The Product Backlog was empty (0 items) while three versions of work were planned in chat | Planning stayed in conversation and documents | Sprint 0 fills the board from the requirements and the proposal before Sprint 1 | Open |

## 5. Dispatch log

One row per dispatch. "Rounds" counts follow-up messages needed before the result was accepted.

| Date | Work | Routing row | Model | Rounds | Result |
|---|---|---|---|---|---|
| 12-02 | Plugin, body and cross-app research (3) | 6 | Fable (inherited) | 0 | Used in the proposal |
| 12-04 | V2 hunger | 8 | Fable (inherited) | 1 (path clarification) | Merged, pull request 1 |
| 12-04 | V2 crafting | 8 | Fable (inherited) | 1 (path clarification) | Merged, pull request 1 |
| 12-04 | V2 gathering | 8 | Fable (inherited) | 2 (path, flaky check) | Merged, pull request 1 |
| 12-04 | Run 1 checklist | 5 | Fable (fork) | 0 | Committed |
| 12-04 | Code reviews (5) | 2 | Sonnet | 0 | Six structural gaps |
| 12-05 | Structural refactors and tests (4) | 3, 4 | Sonnet | 0 | Merged, pull request 3 |
| 12-05 | Structural refactors (2) | 7 | Opus | 0 | Merged, pull request 3 |
| 12-05 | Adversarial review (2 passes) | 10 | Codex | — | Pull requests 5 and 6 |
| 12-05 | Claude Code sub-agent and skill file format (review session) | 6 | Sonnet | 0 | Used for the role cards |

## 6. Measures

| Measure | How | Baseline 2026-12-05 | Target |
|---|---|---|---|
| Share of output tokens on the top tier | Transcript usage per model | 89% | Falls each wave, without the first-pass rate falling |
| First-pass acceptance | Dispatches with 0 rounds / all dispatches | 15 of 18 | Hold or rise |
| Rounds per dispatch | Section 5 | 0.2 | Falls |
| Orchestrator hands-on calls per day | Shell, edit, write and desktop calls on its own thread | About 270 a day over 4 days (Estimate) | Falls as rows 1 and 5 take the work |
| Compactions per orchestrator day | Transcript | 3 | Falls |
| Escaped defects per feature | Manual-run fails and partials not caught by checks | 19 in run 1 of crafting, smelting and gathering (16 partial, 3 fail) | Falls |

The usage counts come from a read-only script that sums each transcript's token usage per model. Transcripts stay on the owner's machine; only the counts belong here. The script is project-agnostic, so its proposed home is the owner's standards repository.
