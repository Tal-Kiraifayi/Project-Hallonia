# Hallonia playbook

How Hallonia's work runs: a Scrum team where the Developers are AI sessions, an orchestrator runs the Sprint, and a review session keeps the system improving. The orchestrator loads this folder as the backbone of what it does; everything it learns comes back here through the retrospectives.

Status: **Proposed**, 2026-12-05, for the owner's decision. Labels as elsewhere: Confirmed, Proposed, Open.

| File | What it holds | Who reads it, when |
|---|---|---|
| This file | Roles, events, artifacts, the flow of a Sprint | Every session, at start |
| [human-in-the-loop-protocol.md](human-in-the-loop-protocol.md) | How the agents think, where the owner steps in, how to phrase requests; the insights log | The owner, while working; the review session adds to it |
| [automation-kaizen.md](automation-kaizen.md) | Which model or script does each kind of work, the brief template, the lessons register | The orchestrator, before every dispatch |
| [definition-of-done.md](definition-of-done.md) | When a backlog item is done | Every Developer, before reporting done |
| [`.claude/agents/`](../../.claude/agents/) | One role card per kind of individual contributor: model, effort, tools, turn cap, rules | Loaded by Claude Code as sub-agent definitions; a worker session reads its card first |
| [../retrospectives/](../retrospectives/) | One dated file per day of review, entries appended | The review session writes; the orchestrator reads the open actions at Sprint Planning |

## 1. Roles

Disposition: **Adapt** the Scrum Guide (2020). Scrum has three accountabilities; here the Scrum Master's is split between two sessions, and the Developers are AI sessions with a human-shaped stance.

```mermaid
flowchart TB
    PO["Owner<br/>Product Owner and mentor"]
    RS["Review session<br/>Scrum Master: effectiveness<br/>technical program manager, architect"]
    ORC["Orchestrator (ORC)<br/>Scrum Master: events<br/>Developers' lead"]
    subgraph DEV["Developers: role cards"]
        direction LR
        RV["reviewer<br/>Sonnet"]
        RF["refactorer<br/>Sonnet / Opus"]
        TW["test writer<br/>Sonnet"]
        DW["doc writer<br/>Sonnet"]
        RE["researcher<br/>Sonnet"]
        BU["builder<br/>Opus"]
    end
    CK["Checker<br/>Codex, read-only"]
    PO -- "goal, order, decisions" --> ORC
    ORC -- "briefs" --> DEV
    DEV -- "reports" --> ORC
    ORC -- "merged work" --> CK
    CK -- "findings" --> ORC
    RS -. "reviews, retrospectives,<br/>playbook changes" .-> ORC
    RS -. "insights, questions" .-> PO
    ORC -- "Increment, questions" --> PO
```

| Scrum accountability | Who | What they do here |
|---|---|---|
| Product Owner | The owner | Owns the Product Goal and the order of the Product Backlog. Decides scope, accepts Increments at Sprint Review, plays the game as the real tester. Decisions are recorded in their own words with a date. |
| Scrum Master: effectiveness of the team | The review session (technical program manager and solution architect) | Reviews what the orchestrator and Developers did, runs the Sprint Retrospective, keeps the playbook, role cards and Kaizen document, checks standards alignment (TOGAF: architecture compliance review). Does not build. |
| Scrum Master: events and impediments | The orchestrator ("ORC") | Facilitates Planning, the Daily Scrum and Review; removes impediments; keeps the board current |
| Developers: lead | The orchestrator | Turns the Sprint Goal into a plan, writes briefs, dispatches, verifies every worker's result before reporting it, merges, deploys the test server, tests as a player |
| Developers: individual contributors | Sub-agents and sessions from the role cards, mostly Sonnet | Bounded work from one brief: review, refactor, tests, docs, research, feature builds, fixes |
| Checker | A second model family (Codex), read-only | Adversarial review after each wave of merges (maker-checker) |

Rules that hold for every role:

- The checker is never the maker. The orchestrator verifies workers; the review session verifies the orchestrator; the owner accepts the Increment.
- A worker's report is a finding, not a verdict, until the orchestrator has checked it.
- Only the owner decides scope, policy and anything irreversible or public (change authority).

## 2. Artifacts and their commitments

| Artifact | Commitment | Where | State on 2026-12-05 |
|---|---|---|---|
| Product Backlog | Product Goal: the V1 definition of done ([proposal section 8](../v1-companion-proposal.md)) | GitHub Project "Hallonia" | Empty: 0 items, no issues. Work so far was driven from chat. |
| Sprint Backlog | Sprint Goal: one sentence the owner agrees at Planning | Same project, filtered by the Sprint field | Not started |
| Increment | Definition of done ([definition-of-done.md](definition-of-done.md)) | `main`, deployed to the test server | `main` is green in CI; the test server redeploys after each merge |

Backlog hierarchy (requirements section 11, Confirmed): Version > Epic > Feature > User Story > Work item (Task, Test, Bug). A spike is a Task titled "Spike: …". Every Task has a Test beside it.

Fields the project needs before Sprint 1 (Proposed): **Sprint** (iteration), **Type** (Epic, Feature, Story, Task, Test, Bug), **Role card** (which card does the work), **Size** (S, M, L, from the dispatch log's history).

## 3. Events

Disposition: **Adopt** the five Scrum events; **Adapt** their timing to an owner who works around a job and evenings.

```mermaid
flowchart LR
    PB[("Product Backlog")] --> SP["Sprint Planning<br/>owner + ORC"]
    SP --> SB[("Sprint Backlog<br/>+ Sprint Goal")]
    SB --> WORK["The week's work<br/>dispatch, verify, merge"]
    WORK --> DS["Daily Scrum<br/>ORC, written"]
    DS --> WORK
    WORK --> INC[("Increment<br/>main + test server")]
    INC --> SR["Sprint Review<br/>owner plays it"]
    SR --> RETRO["Retrospective<br/>review session"]
    RETRO -- "actions, Kaizen changes" --> SP
    SR -- "re-ordered" --> PB
```

| Event | When (Proposed) | Who | Output |
|---|---|---|---|
| Sprint | One week (Confirmed, owner 2026-12-05); start day Open | All | An Increment on `main` and on the test server |
| Sprint Planning | First owner session of the Sprint | Owner, orchestrator | Sprint Goal; Sprint Backlog items, each with its role card and size; the open retrospective actions taken in |
| Daily Scrum | Written by the orchestrator at the start of each owner session, five lines at most | Orchestrator | Done since last time, next, impediments, what needs the owner |
| Sprint Review | Last owner session of the Sprint | Owner plays the Increment on the test server; orchestrator shows the evidence | Accepted or returned items; backlog re-ordered |
| Sprint Retrospective | After the Review | Review session | An entry in `docs/retrospectives/<date>.md`: findings, actions with IDs and owners, Kaizen changes |

Between events the review session can append a review entry to the day's file at any time; the owner does not have to wait for a Sprint end to ask for one.

## 4. The flow of one backlog item

```mermaid
flowchart TD
    A["Owner orders the backlog"] --> B["Sprint Planning: item gets<br/>a role card and a size"]
    B --> C["ORC writes the brief<br/>Kaizen section 3"]
    C --> D["Developer works in its own worktree"]
    D --> E["Report: branch, commit,<br/>evidence type, what was not seen"]
    E --> F{"ORC verifies:<br/>diff, checks, repeat runs"}
    F -- "not yet" --> D
    F -- "holds" --> G["Pull request, CI green,<br/>merge, test server redeployed"]
    G --> H{"Manual cases<br/>played in a lived-in world"}
    H -- "fails or partial" --> BUG["Bug on the board"]
    BUG --> B
    H -- "passes" --> I{"Definition of done?"}
    I -- "no" --> D
    I -- "yes" --> J["Done. Row in the dispatch log"]
```

Functional escalation: a worker blocked on a decision sends one question to the orchestrator; the orchestrator asks the owner only for scope, policy or anything irreversible.

## 5. How a dispatch uses a role card

- **As a sub-agent:** call the Agent tool with `subagent_type` set to the card's name and **no `model`**. A model passed at call time overrides the card's (Fact, Claude Code sub-agent documentation).
- **As a session** (for long builds that run their own server): start the session with the card's `model` and `effort`, in its own worktree, and make the brief's first line "Your role card is `.claude/agents/<name>.md`. Read it first."
- A kind of work with no card goes to the orchestrator, which decides and adds a row to the Kaizen routing table (escalation, never a silent default).

## 6. Where these notes go

This folder, the role cards, the retrospectives and `CLAUDE.md` are working notes for Hallonia only. Lessons any project can use are copied to the owner's standards repository, `Tal-Kiraifayi/Claude`, at each Sprint Retrospective; at each LTS release the notes are left out of the release and archived there. [Decision 4](../decisions/0004-working-notes-live-here-until-a-release.md) has the diagram and the details.

## 7. Standards alignment

| Element | Standard and term | Disposition | Reason |
|---|---|---|---|
| Team, events, artifacts | Scrum Guide 2020 | Adapt | Scrum Master accountability split between orchestrator and review session; Developers are AI sessions |
| Board | Kanban (visualise work, limit work in progress) on the GitHub Project | Adopt | Work in progress limit per role card: Open |
| Retrospective record | ITIL continual improvement register | Adopt | `docs/retrospectives/` |
| Role cards | Agent Skills and Claude Code sub-agent definitions; configuration items | Adopt | Versioned in git, changed by pull request |
| Routing of work to models | DMN-style decision table, ending in escalation | Adopt | Kaizen section 2 |
| Architecture review | TOGAF architecture compliance review | Adapt | Done by the review session per Sprint, not by a board |
| Review of merged work | Maker-checker, second model family | Adopt | Already in use |
| Delivery measures | DORA, applied per Sprint | Adopt | Kaizen section 6 |
