# AI decision design

Where Hallonia's bot decisions live, and how that logic is curated instead of left in prompts.

Status: **Proposed**, 2026-12-04; brought up to date with `main` on 2026-12-05 (CI, decisions 3 and 4, the spike's standards alignment). This is a direction for the epic behind `A-06` ("more advanced logic and heuristic thought chains"). It changes no Confirmed requirement and settles no spike. Requirement IDs point to [hallonia-refined-requirements.md](hallonia-refined-requirements.md).

Method: **comply or explain.** Every element uses an established standard and its terms. Each one is marked **Adopt** (used as it is), **Adapt** (tailored, with the reason) or **Deviate** (replaced because the standard is unacceptable here, with the reason and a decision record). Section 4 is the full alignment table.

## 1. The problem

As written, the AI loop sends the AI a snapshot on each event and lets its instructions decide (`AI-05`, `E-03`, `E-04`). That puts the bots' decision logic in prompts. Prompt logic:

- has no version history or tests of its own;
- behaves differently on Claude, Codex and Copilot, although providers are meant to share components (`AI-10`);
- costs AI attention on every event, including events with an obvious answer.

## 2. Tiered decision model

**Adapt** of ITIL tiered support with functional escalation. Support tiers grade who resolves a ticket by cost and skill; here they grade who makes a decision. Each decision goes to the cheapest tier that can make it correctly. A case no tier covers is escalated; it never fails silently.

| Tier | Who decides | In Hallonia | Status |
|---|---|---|---|
| 0 Automation | Game, every tick | Follow, fight back, eat, step around obstacles, pause and resume errands | Verified in the spike (`FollowSteering`, `HuntCompanionGoal`, `Hunger`, `Errand`) |
| 1 Policy | Game server | Decision tables per mode (DMN style): event and situation in, order or escalation out. Values in settings (`PT-11`) | Proposed |
| 2 Worker model | Cheaper model sub-agent | Bounded tasks: a Cohort bot's chat line (`C-05`); turning an owner's request into an order from the fixed list (`E-01`) | Proposed |
| 3 Planner model | Capable model | Goals and plans (`E-02`), escalated events, Auto's reasoning (`A-07`). Offline: drafting rule changes (section 3) | Proposed |
| Change authority | The owner | Starting bots and spending points (`PT-05`); approving rule changes that alter policy | Confirmed for points; Proposed for rules |

Invariants stay at tiers 0 and 1 on the server, never in instructions (`PT-13`, `T-02`).

How closely tier 0 copies the game's own rules is settled by [decision 4](decisions/0004-mechanics-fidelity-by-what-a-player-sees.md): what the game supplies first, then an equivalent effect, and a player's rule only where a watcher would notice or fairness needs it.

### Example tier 1 table

Illustrative only. Which events exist and how each is handled is the `E-06` spike.

| Event | Situation | Decision | Tier |
|---|---|---|---|
| Bot badly hurt | Food in pack | Eat | 0 (already in the spike) |
| Bot badly hurt | No food, owner nearby | Return to owner | 1 |
| Path blocked | Leaves in the way | Break them | 0 (already in `GatherWood`) |
| Path blocked | Anything else | Escalate | 3 |
| Goal finished | Order named a next goal | Start it | 1 |
| Goal finished | No next goal | Escalate | 3 |
| Any | No row matches | Escalate | 3 |

### Tier 0 option: the vanilla Brain

Vanilla Minecraft ships its own behaviour system (brain, activities, behaviours, sensors, memories). By the comply-or-explain rule it is the stock option for tier 0, and the spike's own behaviour code is currently a **Deviate** from it. The recorded reason: the NeoForge spike's `vanilla_brain_on_mannequin` check passed only after the brain replaced the entity's protected `brain` field by reflection. A real build would need an access transformer on NeoForge and internals on Paper ([spike findings](../spikes/body-neoforge/README.md)). Whether that cost is acceptable is Open, for a spike.

## 3. Shift-left curation

**Adopt** ITIL problem management and the KCS (Knowledge-Centered Service) Evolve Loop. The goal is **shift-left**: moving decisions to cheaper tiers over time.

| Step | Established term | In Hallonia |
|---|---|---|
| Record | Event record | Each tier 2 and 3 decision is logged: event, snapshot reference, decision, outcome, provider and model. Built on Paper: the decision log, a file a day on the server ([loop contract](epic-0-loop-contract.md), section 5). It cannot tell tier 2 from tier 3. |
| Analyze | Problem management, trend analysis | Per build, recurring escalations with the same answer become problems |
| Document | Known error and workaround | The answer is written as a candidate tier 1 row |
| Change | Change enablement | A row inside pre-approved bounds is a **standard change**. A row that alters policy or an invariant is a **normal change**; the owner is the change authority. Each row ships with a unit test in `core` in the same change, so CI runs it ([decision 3](decisions/0003-server-checks-stay-out-of-ci.md) keeps server checks out of CI), plus a headless check (`Check`) where the row needs a running server. |
| Retire | Problem management | A row that owners override, or that causes incidents, is withdrawn back to escalation, with the reason |
| Improve | Continual improvement | Track the shift-left rate per build ([definition](ai-decision-measures.md), Proposed). If it is flat, curation is not happening. |

## 4. Standards alignment

This table covers the AI decision design. The spike code's own elements (the core and its adapters, the stand-in owner as a Fake, errands as Strategy) are in [standards-alignment.md](standards-alignment.md) and are not repeated here.

| Hallonia element | Standard and term | Disposition | Reason |
|---|---|---|---|
| Behaviour code in the spike | Vanilla Minecraft brain | Deviate, pending a spike | Section 2: the vanilla brain needs reflection or an access transformer |
| Fixed order list (`E-01`) exposed as tools (`T-01`) | Command (GoF); MCP tools | Adopt | — |
| Local bridge (`T-03`) | [Ambassador](https://learn.microsoft.com/azure/architecture/patterns/ambassador) | Adopt | — |
| Wait for the next event (`AI-05`) | Long polling (RFC 6202) | Adopt | AI apps cannot be pushed events in normal use (`AI-05`, Verified) |
| Late reply discarded (`E-05`) | Optimistic concurrency control (a version stamp on each order) | Adopt | — |
| Points checked before a start (`PT-05` to `PT-09`) | [Throttling](https://learn.microsoft.com/azure/architecture/patterns/throttling), as quota-based admission control | Adapt | The quota measures AI attention per connection, not request rate |
| Bots keep their last order when the AI is gone (`X-04`) | [Circuit Breaker](https://learn.microsoft.com/azure/architecture/patterns/circuit-breaker) with graceful degradation | Adapt | When open, the bot keeps their last order instead of failing fast. For the AI app closed mid-play only: superseded for the product by the owner's ruling of 2026-12-25 (spike E-06, section 4.4); this line stands for the proof. |
| Link code from an in-game command, entered in the AI app | Candidate: OAuth 2.0 Device Authorization Grant (RFC 8628) | Open | Not yet evaluated. Comply or explain requires the check before a custom pairing flow is built. |
| Minion: one sub-agent, 1 to 5 bots | [Single agent with tools](https://learn.microsoft.com/azure/architecture/ai-ml/guide/ai-agent-design-patterns#start-with-the-right-level-of-complexity) | Adopt | The game's code does the work; one agent reasons |
| Cohort: one sub-agent per bot | Several independent single agents | Adopt | No coordination between sessions in V1 |
| Auto (`A-07`) | Single agent with tools first, per the complexity ladder | Adopt | Multi-agent only if a single-agent test fails. V3 |
| An Auto player starting Minion or Cohort sessions on another connection (`A-09`) | Handoff, or Magentic if the plan changes as it runs | Adopt, after V3 | The first real multi-agent case: it crosses a connection boundary |
| Profiles (`P-04`) | [Agent Skills](https://agentskills.io/specification) | Adopt | — |
| Tier 1 tables | [DMN](https://www.omg.org/dmn/) decision tables | Adopt | — |
| Tiers and escalation | ITIL tiered support, functional escalation | Adapt | Section 2 |
| Curation | ITIL problem management; KCS Evolve Loop; shift-left | Adopt | Section 3 |
| Rule changes | ITIL change enablement (standard and normal changes) | Adopt | Section 3 |
| Maturity | MLOps maturity model, extended per GenAIOps guidance | Adopt and adapt | Section 5 |
| Spikes, bug bashes | Agile (XP) spike; bug bash | Adopt | Already the project's method (requirements section 11) |

## 5. Maturity

Scale: the [MLOps maturity model](https://learn.microsoft.com/azure/architecture/ai-ml/guide/mlops-maturity-model) (levels 0 to 4), extended for generative AI as Microsoft's [GenAIOps guidance](https://learn.microsoft.com/azure/architecture/ai-ml/guide/genaiops-for-mlops#assess-operational-maturity) recommends: workload-specific levels, assessed per area, with measurable exit criteria. The MLOps "model" is the tier 1 tables and tier 2 skills; "training" is shift-left curation.

| Level | Name | Exit criteria |
|---|---|---|
| 0 | No MLOps (logic in prompts) | Every decision point inventoried and tiered; prompts and skills in version control |
| 1 | DevOps but no MLOps | Tier 1 tables with one check per row and escalation; tier 2 and 3 decisions logged |
| 2 | Curated (MLOps: automated training) | Table checks and skill evaluations run in CI on every change; each decision traces to the table or skill version that made it |
| 3 | Automated deployment | Thresholds for escalation rate, override rate, evaluation score and token cost defined and monitored ([the measures' definitions](ai-decision-measures.md), Proposed) |
| 4 | Automated operations | Threshold breaches open problem records automatically. A policy-changing row is still a normal change needing the owner (a recorded Deviate from MLOps level 4) |

### Baseline, 2026-12-05 (Verified from the repository)

| Area | Level | Evidence |
|---|---|---|
| Code and builds | 1 | Code is in git. CI (`.github/workflows/checks.yml`) builds the Paper spike and runs the script tests on every pull request and every push to `main`. The NeoForge spike is built by hand. |
| Tier 0 tests | 1, partly | Unit tests of `core` run in CI. The headless checks (`Check`, `StandInOwner`) run on a workstation, by [decision 3](decisions/0003-server-checks-stay-out-of-ci.md). |
| Decision logic | 0 | No AI loop yet; every decision is tier 0 game code. No tier 1 tables. |
| Decision log and curation | 0 | Not started. |
| Evaluation of model output | 0 | Not started. Manual test plans cover game behaviour, not AI decisions. |
| Token and quota monitoring | 0 | Not measured (proposal section 8.1). |

**Since that baseline** (read from the repository on 2027-01-01; the levels above are of 2026-12-05 and have not been
assessed again):

- **Decision logic:** the AI loop is built on Paper, and the first tier 1 table is code in `core` (`CompanionEvents`),
  with unit tests.
- **Decision log and curation:** the decision log is built on Paper (story S0.2.5), and
  [`decision_log_measures.py`](../spikes/decision_log_measures.py) reads it. No hour has been played with it, so there
  is nothing to curate from yet.
- **Evaluation of model output:** an [evaluation set](epic-0-evaluation-set.md) exists and was scored on two models
  ([results](epic-0-evaluation-results.md)).
- **Token and quota monitoring:** [`loop_tokens.py`](../spikes/loop_tokens.py) reads a run's tokens; no run of play has
  been measured.

Target: level 2 in every area by the V1 release, CI now exists; the next step is putting tier 1 tables in `core`, so their tests run in it. Proposed, for the owner's decision.

## 6. Operational standards

Checked against Microsoft's [operational standards for AI agents](https://learn.microsoft.com/azure/cloud-adoption-framework/ai-agents/operational-standards) and the reliability and security rules in the [orchestration guide](https://learn.microsoft.com/azure/architecture/ai-ml/guide/ai-agent-design-patterns#implementation-considerations), each mapped to the ITIL practice that owns it. Hallonia's agents act in a shared world, so the risk class is "takes actions", not "answers questions".

| Standard (ITIL practice) | Hallonia today | Gap |
|---|---|---|
| Action permissions by impact (change enablement) | Orders come from a fixed list (`E-01`); points are checked before starts (`PT-05`) | Which orders, if any, need the owner's approval: Open |
| Least privilege (information security management) | Every tool call is tied to an owner (`T-02`) | A bot must never act on another owner's bots or property: needs a check |
| Validate output before acting | Unknown orders are refused (`E-01`); late replies discarded (`E-05`) | Covered once built |
| Iteration caps and fallback | Bots keep their last order when the AI is gone (`X-04`; For the AI app closed mid-play only: superseded for the product by the owner's ruling of 2026-12-25 (spike E-06, section 4.4); this line stands for the proof) | A cap on decisions per event, and on retries: Open |
| Runtime safeguards, OWASP LLM01 prompt injection (information security management) | None yet | See risks: in-game text reaches the AI |
| Memory and retention (information security management) | The AI app's own conversation and memory (`C-04`) | What the server keeps and for how long: part of the `P-07` spike |
| Evaluation with acceptance thresholds (service validation and testing) | Manual test plans for game behaviour | An [evaluation set](epic-0-evaluation-set.md) for the owner's requests exists; its threshold is set at the gate |
| Re-evaluation on change (change enablement) | — | A model or skill change re-runs the evaluation set before release |
| Telemetry and quality (monitoring and event management) | Server log lines (`Report`); the decision log (section 3), on Paper | Token use per decision (proposal section 8.1): counted per run only. The decision log on NeoForge |
| Suspension (incident management) | "Stop" is in the tool list (`T-01`); bots leave with the owner | An operator-side switch to stop all AI-driven bots on a server: Open |
| Cost per successful task (service financial management) | [Defined](ai-decision-measures.md) (Proposed), with a script | Measure tokens per completed goal, not per call: no value yet, it waits for the played hour |
| Retirement (service configuration management) | Bots leave when the owner leaves | Unlinking an AI connection revokes its link code: needs a check |

## 7. Proposed planning changes

Owner, 2026-12-06: "turn section 7 into backlog items". Each change is now an issue on the [Hallonia project](https://github.com/users/Tal-Kiraifayi/projects/1), status Todo. The requirements themselves are not changed yet.

| Change | Type | Backlog item |
|---|---|---|
| Reframe the `E-06` spike: for each event, decide tier 0 or 1, or escalation. Its output is the first tier 1 table. | Spike scope | [#22](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/22); result: [spike-e06-decision-events.md](spike-e06-decision-events.md) |
| The `A-06` epic delivers tier 1 tables and shift-left curation. | Epic scope | [#20](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/20) |
| Spike: can Codex and Copilot run a sub-agent on a cheaper model? Claude Code can (the sub-agent `model` setting). | New spike | [#23](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/23); result: [spike-cheaper-sub-agents.md](spike-cheaper-sub-agents.md) |
| Spike: build tier 0 on the vanilla brain (Adopt), or keep the spike's own code (Deviate, with a decision record). | New spike | [#24](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/24) |
| Evaluate RFC 8628 for the link code before a custom pairing flow is designed. | New spike | [#25](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/25); result, Proposed: [spike-link-code-device-flow.md](spike-link-code-device-flow.md) |
| Measures: shift-left rate; escalation rate per build; tokens per completed goal. | Defined (Proposed), unmeasured | [#21](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/21), under [#20](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/20); result: [ai-decision-measures.md](ai-decision-measures.md) |
| Extend CI to build the NeoForge spike. Server checks stay out of CI by decision 3, so tier 1 rows are tested in `core`. | New task | [#26](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/26), tests [#27](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/27) and [#28](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/28) |
| Close the section 6 gaps marked Open; each becomes a task with its test, in the epic that owns it. | Planning | [#29](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/29) |

## 8. Risks

| Risk | Mitigation |
|---|---|
| Prompt injection (OWASP LLM01) through the game: other players' chat, sign text or item names reach the AI in a snapshot and steer a bot | Mark player-written text as untrusted in the snapshot; tier 1 validation and server-side invariants decide what is allowed, whatever the AI says |
| Tables harden into a brittle rules engine | Every table ends in escalation; problem management withdraws bad rows |
| Tier 1 makes Minion bots feel scripted | Judged by the owner in "confirm via human in the loop" tests |
| The decision log grows without limit | Retention in settings |
