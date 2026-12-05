# Human-in-the-loop protocol

The owner's guide to working with Hallonia's AI team: how the agents think, where you step in, and how to say what you mean so it lands. Kept by the review session; every insight from your sessions with it is added here. Open it in a Markdown preview (in VS Code: `Ctrl+Shift+V`, or `Ctrl+K V` beside the source). Sections marked ▸ expand when clicked. The diagrams are Mermaid: GitHub draws them as they are; VS Code's built-in preview does not, and needs the extension "Markdown Preview Mermaid Support" (`bierner.markdown-mermaid`).

```mermaid
flowchart LR
    YOU(("You"))
    HITL["This protocol<br/>how to work with the team"]
    PB["Playbook<br/>roles, events, flow"]
    KZ["Automation Kaizen<br/>routing, briefs, lessons"]
    DOD["Definition of done"]
    RC["Role cards<br/>.claude/agents"]
    RT["Retrospectives<br/>dated, appended"]
    YOU --> HITL
    HITL --> PB
    PB --> KZ
    PB --> DOD
    KZ --> RC
    RT -- "lessons" --> KZ
    RT -- "insights" --> HITL
```

| Go to | For |
|---|---|
| [Playbook](README.md) | Roles, events, artifacts, the flow of an item |
| [Automation Kaizen](automation-kaizen.md) | Which role card or model does which work; brief template; lessons |
| [Definition of done](definition-of-done.md) | What "done" has to show |
| [Role cards](../../.claude/agents/) | The individual contributors: [reviewer](../../.claude/agents/hallonia-reviewer.md), [refactorer](../../.claude/agents/hallonia-refactorer.md), [test writer](../../.claude/agents/hallonia-test-writer.md), [doc writer](../../.claude/agents/hallonia-doc-writer.md), [researcher](../../.claude/agents/hallonia-researcher.md), [builder](../../.claude/agents/hallonia-builder.md) |
| [Retrospectives](../retrospectives/) | One dated file per review day; the newest holds every open action |
| [Board](https://github.com/users/Tal-Kiraifayi/projects/1) · [Pull requests](https://github.com/Tal-Kiraifayi/Project-Hallonia/pulls) | The backlog and the work waiting for you |

## 1. Your role

You are the **Product Owner** and the team's mentor. The agents do the work and check each other; you decide what only a person should decide.

| Only you | Not you (the team does it) |
|---|---|
| The Product Goal and the order of the backlog | Writing briefs, choosing models, dispatching |
| Policy: what a companion may and may not do | Verifying a worker's report |
| Anything irreversible, public or costly (change authority) | Building, testing headless, merging after CI and review |
| Accepting the Increment at Sprint Review, by playing it | Restating your rules each session (they live in files) |
| What "feels right" in the game | Remembering past lessons (they live in the Kaizen and retrospectives) |

A request is a decision when it changes scope, policy, money, access or anything public. Everything else, say "your call" and the team decides and records it.

```mermaid
flowchart TD
    Q{"Does it change scope, policy,<br/>money, access, or anything public?<br/>Is it irreversible?"}
    Q -- "yes" --> YOU["Your decision<br/>recorded in your words, with the date"]
    Q -- "no" --> FEEL{"Is it about how<br/>the game feels?"}
    FEEL -- "yes" --> PLAY["Your word, from playing it"]
    FEEL -- "no" --> TEAM["Your call to the team<br/>it decides, records why"]
```

## 2. How an agent thinks: the ReAct loop

Every Claude Code session and sub-agent runs one loop, the **ReAct** pattern (Reason + Act):

```mermaid
flowchart LR
    IN["Brief + context<br/>what it can see"] --> T
    T["Thought<br/>reason about what it sees"] --> A["Action<br/>call one tool"]
    A --> O["Observation<br/>the tool's result,<br/>added to context"]
    O --> T
    T -- "goal met: reply,<br/>no tool call" --> OUT["Report"]
```

It is the nursing process run at every step:

```mermaid
flowchart LR
    subgraph R["ReAct"]
        direction TB
        RO["Observation"] --> RT["Thought"] --> RA["Action"]
    end
    subgraph N["Nursing process"]
        direction TB
        NA["Assess"] --> ND["Diagnose and plan"] --> NI["Implement"] --> NE["Evaluate"]
    end
    RO -. "same as" .- NA
    RT -. "same as" .- ND
    RA -. "same as" .- NI
```

The next Observation is the **evaluation** of the last Action, and the loop starts again.

Three consequences drive everything in this protocol:

1. **It knows only what is in its context:** your words, files it read, tool results. What it has not seen does not exist for it.
2. **It stops when it believes the goal is met.** Your done criteria are the stop condition. Without them it stops early or wanders.
3. **Long loops lose detail.** When the context fills, it is summarised (compaction), a lossy shift change. Hence one orchestrator per epic, and a hand-over note between them.

```mermaid
flowchart LR
    C1["Context fills up<br/>every read, every result"] --> C2["Compaction<br/>a summary replaces it"]
    C2 --> C3["Detail not in the summary<br/>is gone"]
    C3 --> C4["You restate it,<br/>or the work drifts"]
    FIX["Fix: rules in files,<br/>short loops, hand-over notes"] -. "prevents" .-> C3
```

A sub-agent is the same loop again, with only its brief to start from:

```mermaid
sequenceDiagram
    participant ORC as Orchestrator
    participant W as Worker (role card)
    participant T as Tools and files
    ORC->>W: Brief (SBAR + done criteria)
    Note over W: Starts empty except<br/>the brief and CLAUDE.md
    loop until done criteria met
        W->>T: Action
        T-->>W: Observation
    end
    W-->>ORC: Report (a finding, not a verdict)
    ORC->>T: Verify: diff, checks, repeat runs
```

<details>
<summary>▸ Deeper: sources and how Claude Code implements the loop</summary>

- The pattern: Yao et al., [ReAct: Synergizing Reasoning and Acting in Language Models](https://arxiv.org/abs/2210.03629) (ICLR 2023).
- Agents as "a model using tools in a loop": Anthropic, [Building effective agents](https://www.anthropic.com/engineering/building-effective-agents). Also names the workflow patterns this project uses (orchestrator-workers, evaluator-optimizer).
- Claude Code's own description: [How Claude Code works](https://code.claude.com/docs/en/how-claude-code-works).
- Orchestration patterns by name (sequential, concurrent, handoff, maker-checker): [Azure AI agent design patterns](https://learn.microsoft.com/azure/architecture/ai-ml/guide/ai-agent-design-patterns).

</details>

## 3. The layers around the loop

| Layer | What it is | Your equivalent | Enforced or advisory | Docs |
|---|---|---|---|---|
| Tools and MCP servers | The actions it can take | The levers on the console | **Enforced:** no tool, no action | [MCP](https://code.claude.com/docs/en/mcp) |
| Permissions | Allow, ask or deny per tool | Access control | **Enforced** | [Permissions](https://code.claude.com/docs/en/permissions) |
| Hooks | Your code, run on events (before a tool call, at stop) | Automation guardrail, tier 0 | **Enforced** | [Hooks](https://code.claude.com/docs/en/hooks) |
| Role card (sub-agent) | A separate loop with its own context, model, tools and turn cap; returns only a report | Escalating a ticket to another tier | Model, tools, cap **enforced**; behaviour advisory | [Sub-agents](https://code.claude.com/docs/en/sub-agents) |
| `CLAUDE.md` | Standing context loaded at every start | Policy and SOP | Advisory: read, can drift | [Memory](https://code.claude.com/docs/en/memory) |
| Skill | A procedure loaded when relevant | Runbook, KCS article | Advisory | [Skills](https://code.claude.com/docs/en/skills), [spec](https://agentskills.io/specification) |
| The brief | This one loop's goal, inputs and stop condition | A ticket, handed over in SBAR form | Advisory | [Brief template](automation-kaizen.md#3-brief-template) |

```mermaid
flowchart TB
    subgraph ENF["Enforced: holds even when the model drifts"]
        direction LR
        TL["Tools and MCP"]
        PM["Permissions"]
        HK["Hooks"]
        CS["Card settings:<br/>model, tools, turn cap"]
    end
    subgraph ADV["Advisory: guidance the model reads"]
        direction LR
        CM["CLAUDE.md"]
        SK["Skills"]
        CB["Card body text"]
        BR["The brief"]
    end
    LOOP(("The ReAct loop"))
    ADV -- "shapes the Thought" --> LOOP
    ENF -- "bounds the Action" --> LOOP
```

**Rule:** what must never happen goes in an enforced layer. Prose in `CLAUDE.md` or a brief is guidance, not a guarantee. That is the standards' "invariants at tier 0 or 1, never only in prompts", applied to the harness itself.

## 4. How to say it so it lands

```mermaid
flowchart LR
    S["Situation<br/>what is happening"] --> B["Background<br/>what led here, the why"]
    B --> A["Assessment<br/>what you think, labelled"]
    A --> R["Recommendation<br/>what you want"]
    R --> D["+ Done<br/>how anyone can tell"]
```

| Principle | Why it works | Say it like |
|---|---|---|
| Hand over in **SBAR** form ([IHI tool](https://www.ihi.org/library/tools/sbar-tool-situation-background-assessment-recommendation)) | A sub-agent sees only its brief: a shift report to someone who was not there | "Situation: … Background: … What I think: … What I want: …" |
| Give the **why** | The Thought step uses it for what the brief did not foresee | "…because players see a wall, not who placed it." |
| **Name the pattern** | One established term carries a page of meaning, and it is the standard term | "Treat this as ITIL problem management", "a Strategy, not a subclass", "maker-checker" |
| Give it **things to observe** | Without inputs it fills gaps from general knowledge: confident and wrong | "Read the server log since 20:00", "the run 1 table in the gathering plan" |
| **State done** | It is the loop's stop condition | "Done when the check fails on main, passes on the branch, five runs out of five." |
| **One goal per loop** | Two goals, two stop conditions; it stops at the first | Split into two requests, or name the order |
| **Mark decisions** | Separates your decision from your thinking aloud | "Decision: …" versus "Thinking aloud: …" |
| **Delegate on purpose** | Saves your attention for the decisions in section 1 | "Your call; record why." |

<details>
<summary>▸ Phrasebook: what to say for common needs</summary>

| You want | Say |
|---|---|
| A decision recorded | "Decision, record it: …" |
| A review of what the team did | "Review session: append a review entry on …" |
| To start a Sprint | "ORC: Sprint Planning. Goal: …" |
| Today's status | "ORC: Daily Scrum." |
| Work done without your involvement | "Do it, report once at the end." |
| A question you want answered first | "Before anything else: …?" |
| The team to stop | "Stop. Report state, change nothing." |
| A lesson kept | "Add this to the Kaizen: …" |
| Something explained | "Teach me: mechanism, primary source, a way to try it." |

</details>

## 5. When you step in

```mermaid
sequenceDiagram
    actor You
    participant ORC as Orchestrator
    participant DEV as Developers
    participant RS as Review session
    You->>ORC: Sprint Planning: agree the goal, order the items
    loop each working day
        ORC->>You: Daily Scrum (five lines)
        ORC->>DEV: Briefs
        DEV-->>ORC: Reports
        ORC-->>You: Questions that are yours only
        You->>ORC: Answers, or "your call"
    end
    ORC->>You: Pull requests and a test server
    You->>ORC: Play it: accept or return (Sprint Review)
    RS->>You: Retrospective entry: findings and actions
    You->>RS: Decide your actions
```

| Checkpoint | What you see | What you do |
|---|---|---|
| Sprint Planning | Proposed Sprint Goal and items, each with a role card and size | Agree the goal; re-order; strike what is not worth it |
| A question from the team | One question, with buttons or options | Answer it, or "your call" |
| A pull request | First line: branch, commit, evidence type, what was not seen | Read the evidence, not the claim. Merge only with CI green |
| Manual testing | A test plan case list and a server on the test port | Play it. Your word is the "feel" evidence no log gives |
| Sprint Review | The Increment on the test server | Accept, or return with what is wrong |
| Retrospective | A new entry in the dated file, actions with IDs | Decide the actions that are yours |
| Anything irreversible or public | A confirmation request | Yes or no; nothing proceeds without you |

## 6. Reading what agents report

- **Labels:** Fact (read or run), Estimate (computed, method given), Hypothesis (not tested). An unlabelled claim is a question to ask.
- **Evidence types:** server check, unit test, seen in a client, your word. "Checks pass" says nothing about what a player sees.
- **Red flags:** "should work"; no build or commit named; a pass count with no total; "fixed" with no failing check first; a set-up made by command presented as play; a worker that ran on the wrong model.
- **Where the detail is:** the pull request, the dispatch log ([Kaizen section 5](automation-kaizen.md#5-dispatch-log)), the newest [retrospective](../retrospectives/).

## 7. Try it

<details>
<summary>▸ Exercise 1: watch the loop</summary>

Ask the orchestrator to run one small review through the [reviewer card](../../.claude/agents/hallonia-reviewer.md) (one file, read-only). Open that sub-agent's transcript: each assistant turn is a Thought plus a tool call; each tool result is an Observation. Count the turns before it answered.

</details>

<details>
<summary>▸ Exercise 2: remove the stop condition</summary>

Run the same brief twice: once with its done criteria, once without. Compare where each stopped and how many turns it used. That difference is what done criteria buy.

</details>

<details>
<summary>▸ Exercise 3: advisory versus enforced</summary>

Find one rule in `CLAUDE.md` that must never be broken (for example: nothing personal in a commit). Ask the review session what it would take to enforce it with a hook instead. Compare the two: which one would still hold when a model drifts?

</details>

## 8. Glossary

| Term | Meaning here |
|---|---|
| Context | Everything the model can see in this loop |
| Compaction | Summarising a full context to continue: lossy |
| Sub-agent | A separate loop started by another, returning only its report |
| Role card | A sub-agent definition in `.claude/agents/`: model, tools, cap, rules |
| Session | A separate Claude Code conversation, with its own loop and worktree |
| Worktree | A separate working copy of the repository on its own branch |
| Orchestrator (ORC) | The session that plans, dispatches and verifies |
| Maker-checker | Whoever made it does not check it |
| Shift-left | Moving a decision to a cheaper tier once its answer is known |
| Hook | Code the harness runs on an event; the model cannot skip it |

## 9. Insights log

Added as they come up in sessions with the owner. Newest last.

| Date | Insight | From |
|---|---|---|
| 2026-12-05 | Claude Code is a ReAct loop; the brief is its stop condition and its whole world. Hand over in SBAR. | Review session, on the owner's question about how agents think |
| 2026-12-05 | Rules that must hold go in enforced layers (tools, permissions, hooks, card settings); prose is guidance. | Same |
| 2026-12-05 | Test as a player, not as an acceptance script: look at a place, ask what it is for, before acting. | Owner, to the orchestrator |
| 2026-12-05 | These working notes are for Hallonia only. General lessons are copied to the standards repository at each retrospective, and the notes are archived there at each LTS release ([decision 4](../decisions/0004-working-notes-live-here-until-a-release.md)). | Owner |
| 2026-12-05 | Convention: every playbook document carries Mermaid diagrams of its concepts, beside the text that explains them. | Owner's direction |
