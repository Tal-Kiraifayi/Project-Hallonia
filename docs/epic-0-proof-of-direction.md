# Epic 0: Proof of direction

Status: **Proposed**, 2026-12-06, for the owner's review. Nothing here is Confirmed until the owner says so, feature by feature (requirements section 11: "Confirm an epic's feature list first, then go one feature at a time").

This file is the design for Epic 0: its features, user stories and acceptance criteria. It says **what** must be proven and how it is judged. How each item is built, tested and run is decided when the item is picked up, inside the limits written here. A behaviour this file does not settle is never the builder's to choose: it is listed as an open point for the owner, or as a question for a spike.

Sources: the [refined requirements](hallonia-refined-requirements.md) (section 10, Epic 0; the requirement IDs), the [V1 proposal](v1-companion-proposal.md) (sections 4, 5, 8.1 and 9), the [AI decision design](ai-decision-design.md), [spike E-06](spike-e06-decision-events.md) and the [body test plan](manualTest_companionBody.md). Labels are those of the requirements: Confirmed, Proposed, Verified, Tested, Open.

## 1. Goal

From the requirements, section 10: "Two proofs that gate the rest. (1) An AI app drives a bot through the wait-for-event loop, in Claude Code and in Codex. (2) A player-shaped bot walks, follows and fights on both Paper and NeoForge, visible to unmodded players."

Scope is the proposal's proof-of-concept stage (section 4): one companion, on the owner's own server, the AI app on the same PC.

## 2. Where it stands (read on `main` at `e89f198`)

| Proof | Part | State | Evidence |
|---|---|---|---|
| 2. Body | Paper | Built well past the proof, and seen in a client. Of the 15 proof cases in F0.5: 5 Pass, 2 Partial, 1 fixed and needing a retest, 6 Not run, 1 not written | [Body test plan](manualTest_companionBody.md) |
| 2. Body | NeoForge | Server checks only (33 of 35 pass). No demo; nothing seen in a client | [NeoForge spike](../spikes/body-neoforge/README.md) |
| 1. AI loop | Claude Code | Not started (spike 8) | Proposal section 9 |
| 1. AI loop | Codex | Not started (spike 9) | Proposal section 9 |
| Prior art | — | Not started (spike 10) | Proposal section 9 |

The proposal marks the decision loop a Hypothesis (section 5.1, step 5: "Epic 0 proof 1") and lists "AI usage per hour of play is unmeasured" as a main risk. It is the part of the direction with no evidence yet.

## 3. What Epic 0 does not build

Each belongs to a later epic. A spike here may stub it, never build it.

| Not in Epic 0 | Where it belongs | What the proof uses in its place |
|---|---|---|
| Link code (`O-03`) and tying each call to an owner (`T-02`) | Epics 3 and 2 | The endpoint listens on the local machine only. **No secret is created.** If a build finds it needs one, it stops and asks (decision 6) |
| The loop on NeoForge | Epics 1 and 2 | Proof 1 runs on Paper, the only platform with a demo companion (decision 6) |
| Profiles, points, mode lock | Epics 6 and 7 | One companion, started as the demo starts it |
| Squads of 2 to 5, Cohort capabilities | Epics 8 and 9 | One companion |
| Marketplace install | Epic 5 | Installed by hand from the repository; the owner adds the tool allow rule (`AI-09`) |
| A product `core` module and platform adapters | Epic 1 | Spike code under `spikes/`, throwaway by intent |
| Table rows 8 to 12 of spike E-06 (pack nearly full, tool worn, badly hurt, path blocked) | The epic that owns them (E-06, decision 3) | Rows 6, 13 and 14 only |
| New body behaviours, and the movement limits in issues 42 to 47 | Backlog | Only a defect that blocks a proof is fixed |
| "AI allowance used up" (`X-04`) | Epic 11 | Recorded if it happens during a run |

## 4. Features

Seven features. The order is the order of risk: evidence first for what has none.

```mermaid
flowchart LR
    F1[F0.1 Prior art and outside rules] --> F2[F0.2 Decision loop, Claude Code]
    F2 --> F3[F0.3 Same loop, Codex]
    F4[F0.4 Body on NeoForge, in a client]
    F5[F0.5 Close the body proof on Paper]
    F2 --> F6[F0.6 Usage at scale]
    F3 --> F7[F0.7 Gate review]
    F4 --> F7
    F5 --> F7
    F6 --> F7
```

| # | Feature | Proves | Requirements | Proposal spikes |
|---|---|---|---|---|
| F0.1 | Prior art and outside rules | Nothing already built, and no outside rule, changes the design before code is written | Section 8 (unverified items); section 11 heuristic, itself Proposed: "check outside rules, such as terms of service and platform limits, before committing to a feature" | 10 |
| F0.2 | Decision loop with Claude Code | Proof 1: an AI app keeps the wait, decide, order loop going for an hour | `AI-03` to `AI-09`, `T-01`, `T-03`, `E-01` to `E-05`, `B-05`, `G-08`, `O-07` | 8 |
| F0.3 | The same loop with Codex | Proof 1 on the second app | `AI-02`, `AI-10`, `Q-02` | 9 |
| F0.4 | The body on NeoForge, seen in a client | Proof 2 on the second platform | `G-02` to `G-04`, `B-05`, `B-06`, `Q-01` | 2, 3, 6, 7, 11 |
| F0.5 | Close the body proof on Paper | Proof 2's open points on the first platform | `B-05`, `B-06`; proposal section 1, main risks | 1, 3, 4, 5, 6, 11 |
| F0.6 | Usage at scale | How many companions a plan carries | Proposal 8.1 | 13 |
| F0.7 | Gate review | The owner's go or no-go, from measured results | `Q-03`; requirements section 12, item 1 | — |

## 5. Rules for every story

1. **Acceptance criteria are the test basis.** Each criterion names how it is proven:
   - **Unit:** a unit test in `core` (logic with no game class).
   - **Server check:** a headless check; one whose outcome can vary passes five full runs out of five.
   - **Manual:** a case in `docs/manualTest_<name>.md`, run by a person in an unmodded client. The requirements call this "confirm via human in the loop".
   - **Evaluation:** a scored set for what a model produces (rubric, not exact match).
   - **Review:** a document the owner reads.
2. **A failing check comes first** for every criterion that code can check, and expected values come from this file and its sources, never from running the code.
3. **Builders do not choose behaviour.** If a criterion leaves a behaviour open, the builder stops and the question comes back for the owner. Choices of build, tooling and layout are free inside the limits below.
4. **Platform differences are tagged** `@platform.*` beside the code, in the same commit.
5. **Owner-facing words are the owner's.** A new command word or chat line is an open point until the owner confirms it; the product name is still Open (requirements section 12, item 11).

## 6. Stories and acceptance criteria

### F0.1 Prior art and outside rules

No code. Routed to a research worker; every finding carries a link or a file path and is marked Verified, Not verified or Conflicting.

**S0.1.1 Prior art.** As the owner, I want existing projects checked before anything is designed, so we reuse or learn instead of rebuilding.

| # | Acceptance criterion | Proof |
|---|---|---|
| 1 | Numen, Blockpal AI, RPP (proposal spike 10) and `yuniko-software/minecraft-mcp-server` (requirements 7.5) are each described: what it does, how it connects an AI to the game, its licence as its repository states it | Review |
| 2 | For the bridge and the tool endpoint the result is Adopt, Adapt or build our own, with the reason (comply or explain) | Review |
| 3 | A project that could not be found or opened is recorded as Not verified, with what was tried | Review |

**S0.1.2 Outside rules.** As the owner, I want the unverified items in requirements section 8 settled or listed.

| # | Acceptance criterion | Proof |
|---|---|---|
| 1 | The Minecraft EULA and usage guidelines are read in full for anything on NPCs, AI or bots; the finding is stated with the link | Review |
| 2 | Whether a Claude Code plugin can pre-approve its own tools is settled; the conflict noted at the top of the requirements (`AI-09`) is closed either way | Review |
| 3 | Whether each app accepts a plain `http://` tool server on the local machine is settled, or listed as a question for F0.2 to try | Review |
| 4 | "Long play sessions against 'ordinary, individual usage' limits": what each provider's terms say about an hour-long loop is stated with the link | Review |
| 5 | The other items of section 8 (Copilot's capabilities and billing, OpenAI's position on a program calling Codex, the release cadence) are each marked "bears on Epic 0" or "does not", with the reason | Review |
| 6 | Anything that would block F0.2 is listed first, as a blocker | Review |

### F0.2 Decision loop with Claude Code

**Limits the build works inside** (from the sources; not the builder's to change). The last column is how each is proven.

| Limit | Source | Proof |
|---|---|---|
| The AI app calls the game and waits. The game never starts an AI program | `AI-05`, `AI-06`; proposal 5.2 | Review of the code: no process is launched |
| Tools are MCP tools; instructions are a skill and a sub-agent definition (`AI-03`, `AI-04`). Each is a file in the repository with one purpose | Requirements; the owner's agentic engineering standards, section 7 | Review: the files exist and are named for what they do |
| The wait tool answers "nothing yet" on a timer of 30 to 60 seconds, held in settings; the app's tool timeout is set explicitly above it | Proposal 5.3; `AI-08` | Review of the settings; no timeout error in the hour's log |
| The owner approves the tools once, and is not asked again during play | `AI-09` | Manual: no approval prompt during the hour |
| World changes happen on the main server thread | `G-08` | Server check |
| Hallonia never sees an AI credential | `O-07` | Review: none in code, settings or the log |
| The sub-agent is pinned to a cheaper model than the session's | Proposal 5.3 | Review of the sub-agent file |
| Text written by other players (chat, signs, item names) is marked untrusted in a snapshot. The server's own checks decide what is allowed, whatever the AI says | AI decision design, section 8 (OWASP LLM01) | Unit |

**Open points for the owner, before F0.2 is built.** Each is a behaviour or an early number that no source settles. The values are Proposed.

| # | Open point | Proposed | Why it is open |
|---|---|---|---|
| a | The in-game word for a plain-words request | `/companion ask <words>` | The proposal's `/hero ask` is a placeholder; the demo has no such command |
| b | The AI's order words | `follow`, `hold`, `come`, `gather`, `craft`, `smelt`, `backlog`, `resume`, `drop`, plus `NO_CHANGE`. The demo's other words (`swing`, `pose`, `skin`, `kit`, `pack`, `trade`, `mob`, `fresh`) are not orders | E-06 decision 5 says "the typed command words" with `NO_CHANGE` added and `GUARD_HERE` left out; it does not list them one by one |
| c | An order word outside the list | Refused in the tool's answer, so the AI can read why; the active order does not change | `X-03` (whether errors tell the AI) is Open in general |
| d | Orders per event | One. No retry: a refused order waits for the next event | AI decision design, section 6: "A cap on decisions per event, and on retries: Open" |
| e | The interval of "no event for an interval" (E-06 row 13) | 5 minutes, in settings | E-06 defers the value |
| f | What the owner is told when no AI is attached | Once per time the AI goes away: one chat line. After that, each escalation goes to the owner in chat as E-06 decision 2 says | The owner's standards, section 5: "graceful degradation to the last safe state, reported once" |
| g | The size of the evaluation set | 20 requests | No source gives a number |
| h | The hour: how much play counts, and what a break is | The owner makes at least 6 requests, about one every 10 minutes. A break is a request with no order applied within 60 seconds, or the sub-agent no longer calling the wait tool | Spike 8 says only "for an hour" |

**S0.2.0 Spike: the loop's contract.** Technical questions the sources leave open are answered in one short contract before any other F0.2 story is built (requirements section 11: "Open technical questions become spikes").

| # | Acceptance criterion | Proof |
|---|---|---|
| 1 | The tool list for the proof is named, with each tool's inputs and outputs. The proposal (section 7) expects: give order, get status, wait for next event, stop; "The exact list is a spike" | Review |
| 2 | The snapshot's fields are listed (`E-04`), with which of them hold text written by a player | Review |
| 3 | The order's form is given, including the words that take more (`gather`, `craft`, `smelt`) | Review |
| 4 | How the game knows an AI is attached, and that it has gone, is stated | Review |
| 5 | The decision log's fields and place are stated. The AI decision design (section 3) asks for "event, snapshot reference, decision, outcome, provider and model" and says "Where the log lives is Open"; where the server cannot know the provider or model, the contract says how they are recorded | Review |
| 6 | The contract is checked against this file and confirmed by the owner before S0.2.1 is started | Review: confirm via human in the loop |

**S0.2.1 Waiting.** As a companion's AI, I call "wait for the next event" and get either an event or "nothing yet".

| # | Acceptance criterion | Proof |
|---|---|---|
| 1 | With an event queued, the call returns it with the snapshot the contract defines (`E-04`) | Unit; server check |
| 2 | With none queued, the call returns "nothing yet" when the timer runs out, not an error | Unit |
| 3 | When the companion leaves (its owner logs out, or it is ended), a waiting call returns "session ended" | Server check |
| 4 | The endpoint is bound to the local machine's loopback address and to no other | Server check |

**S0.2.2 A request becomes an order.** As the owner, I ask in plain words in game and my companion acts on it. The proposal's first milestone: "`/hero hold` and `/hero ask stay here while I look around` end in the same Java method".

| # | Acceptance criterion | Proof |
|---|---|---|
| 1 | A request typed with the word of open point (a) reaches the waiting sub-agent as an event (`E-03`) carrying the owner's words and a snapshot (`E-04`) | Server check |
| 2 | An order word from the list of open point (b), sent back, becomes the active order by the same code path as the typed command | Server check |
| 3 | `NO_CHANGE` leaves the active order as it is | Unit |
| 4 | A word outside the list is handled as open point (c) says (`E-01`) | Unit; server check |
| 5 | A reply that arrives after a newer order was given is discarded (`E-05`) | Unit |
| 6 | A typed command takes effect within one second, with no AI call, while the loop runs (`B-05`) | Server check |
| 7 | An order is applied on the main server thread (`G-08`) | Server check |

**S0.2.3 The game asks.** As a companion's AI, I am asked when the game meets something its rules do not settle. Rows are those of the table in spike E-06, section 5.

| # | Acceptance criterion | Proof |
|---|---|---|
| 1 | Row 6 (errand ended, nothing waits) reaches the sub-agent as the event "goal finished" | Unit; server check |
| 2 | Row 13 (no event for an interval) reaches it as the event "timer"; the interval is that of open point (e) | Unit |
| 3 | Row 14 (no row matches) is escalated, never dropped | Unit |
| 4 | With no AI attached, each of the three goes to the owner in chat instead (E-06, decision 2) | Unit; server check |

**S0.2.4 The AI goes away.** As the owner, my companion keeps working when the AI app closes.

| # | Acceptance criterion | Proof |
|---|---|---|
| 1 | With the AI app closed mid-play, the companion keeps its last order and its game-side behaviour (`B-05`, `X-04`) | Manual |
| 2 | The owner is told as open point (f) says | Server check |
| 3 | What the owner has to do to get the loop back after opening the app again is recorded, with whether the server had to be restarted | Review |

This story is built as "keeps its last order", the proposal's recommendation (section 10, decision 5). The owner's ruling is still Open ([#40](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/40)); see decision 4 in section 8.

**S0.2.5 The decision log and the measures.** As the owner, I can see what the loop costs and how fast it is.

| # | Acceptance criterion | Proof |
|---|---|---|
| 1 | Every event sent and every order received is one log line with the fields the contract defines (S0.2.0, criterion 5), plus the times needed for criterion 2 | Unit |
| 2 | A script turns a log into: time from event to order applied; AI decisions per hour of play; longest unbroken session (proposal 8.1); and the share of decisions at each tier and escalations per hour ([#21](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/21)) | Unit (the script's own tests) |
| 3 | Allowance used is read from the app's own usage display before and after a run, and the method is written down. Tokens per completed goal (#21) is worked out from it, or recorded as not measurable with the reason | Review |
| 4 | The log holds no secret and, of players' text, only what the contract lists | Review |
| 5 | The other two measures of proposal 8.1 are recorded once: "Paper internals used (target 0)", counted in the spike; and "Hours to move to the next Minecraft release", or the reason it could not be measured in this epic | Review |

**S0.2.6 The evaluation set.** As the owner, I know whether the AI picks the right order before I trust it with a companion.

| # | Acceptance criterion | Proof |
|---|---|---|
| 1 | A set of owner requests of the size of open point (g), each with the order word a person would expect and why, taken from the order list and the [player heuristics](player-heuristics.md). The owner reads and accepts the set | Review: confirm via human in the loop |
| 2 | The set is scored with a rubric per model, and the score and model are recorded | Evaluation |
| 3 | The acceptance threshold is **deferred**: it is set at the gate from this first score (requirements section 11: limits are left undefined until testing requires them) | Review |

**S0.2.7 The hour.** The pass line of spike 8: "A Claude Code sub-agent keeps the wait, decide, order loop going for an hour, with decisions per hour and allowance used recorded."

| # | Acceptance criterion | Proof |
|---|---|---|
| 1 | The owner plays for 60 minutes with one companion on the test server, making requests as open point (h) says; the last request is answered with an order, and the owner did not restart the loop | Manual |
| 2 | Every break, as open point (h) defines it, is recorded with its cause | Review (from the log) |
| 3 | The measures of S0.2.5 are recorded for the run | Review |
| 4 | The owner says whether the companion felt responsive | Manual: confirm via human in the loop |

### F0.3 The same loop with Codex

Starts after F0.2 passes. One bridge and one tool list, with a thin package per app (`AI-10`).

**S0.3.1 The Codex package.**

| # | Acceptance criterion | Proof |
|---|---|---|
| 1 | The bridge and tool list of F0.2 are used unchanged; what differs for Codex is listed (tool timeout, approvals, where instructions live) | Review |
| 2 | The Codex half of [#23](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/23) is answered first: can its sub-agent run on a cheaper model | Review |

**S0.3.2 Evaluation and the hour, on Codex.**

| # | Acceptance criterion | Proof |
|---|---|---|
| 1 | The evaluation set of S0.2.6 is scored on Codex | Evaluation |
| 2 | The hour of S0.2.7 is run on Codex, with the same measures | Manual; review |
| 3 | Each criterion of F0.2 that fails on Codex is recorded against the Codex package (Proposed, by the pattern of `Q-01`, which covers platforms, not apps) | Review |

### F0.4 The body on NeoForge, seen in a client

The proof's three behaviours only: walk, follow, fight. No sleep, no V2 behaviours.

**The proof cases.** The same 15 cases judge the body on both platforms. Fourteen are in the [body test plan](manualTest_companionBody.md) today; one is to be written. On NeoForge each is run under the same ID with the platform named in the result.

| Group | Cases | From |
|---|---|---|
| It is there | SES-01 joining gives a companion; APP-01 default skin; APP-03 name plate | `B-02`, `B-06`, `B-08`; spike 7 |
| It walks and follows | MOV-01 follows and stops; MOV-02 legs and arms; MOV-03 smoothness; MOV-05 step up; MOV-06 sprint to catch up; MOV-09 water; a new case for ice | `B-05`; proposal decision 9; spikes 1, 2 and 3 (spike 1: "walks at a normal pace, slows in water, slides on ice and is knocked back when hit, as seen on an unmodded 26.3 client") |
| It fights | CMB-02 mobs go for it; CMB-03 faces and closes in; CMB-04 strikes; CMB-05 being hit | `B-05`; proposal decision 4; spike 6 |
| Its pack | PCK-02 opening the pack | Spike 11 |

**S0.4.1 A demo on NeoForge.** As a player with an unmodded 26.3 client, I join a NeoForge server and see a companion.

| # | Acceptance criterion | Proof |
|---|---|---|
| 1 | An unmodded client joins with the mod installed and is still connected after 10 minutes of play (`G-03`, `G-04`) | Manual |
| 2 | A companion appears for its owner, as the Paper demo's does | Manual (SES-01) |
| 3 | It does not carry a real player's name or ID (`B-08`) | Server check |

**S0.4.2 The proof cases on NeoForge.**

| # | Acceptance criterion | Proof |
|---|---|---|
| 1 | Each of the 15 proof cases has a result on NeoForge of Pass, or a Known gap recorded with its reason | Manual |
| 2 | A check that proves the same claim carries the same ID as on Paper; where the route differs, the ID says so | Review |

**S0.4.3 Eating and the shield.** Spike 11: "the companion eats and raises a shield". The proposal (section 9) says both passed headless on Paper, "the shield needs a plugin-side rule there", and both are unchecked on NeoForge.

| # | Acceptance criterion | Proof |
|---|---|---|
| 1 | Paper's eating and shield checks pass on NeoForge under the same IDs | Server check |
| 2 | If the shield needs a rule on the mod's side as it does on Paper, that is recorded as a tagged platform difference | Review |

### F0.5 Close the body proof on Paper

No new behaviour. The proposal (section 9) still lists as open on Paper: "smoothness of movement, jumping, catch-up, fighting back and being punched".

| Story | Acceptance criterion | Proof |
|---|---|---|
| S0.5.1 The proof cases on Paper | Each of the 15 proof cases of F0.4 has a result on Paper of Pass, or a Known gap recorded with its reason. Today: 5 Pass (APP-01, APP-03, MOV-01, MOV-02, PCK-02); 2 Partial (SES-01, CMB-02); 1 fixed and needing a retest (CMB-03); 6 Not run (MOV-03, MOV-05, MOV-06, MOV-09, CMB-04, CMB-05); 1 to write (ice) | Manual |
| S0.5.2 Smoothness | MOV-03 is among them and is judged by eyes or a recording. Its own note: "The case that decides the Paper walking route" | Manual: confirm via human in the loop |
| S0.5.3 A second player | A second player on an unmodded client sees the companion, its gear and its movement (`B-06`) | Manual |
| S0.5.4 Server cost | Tick time with 200 mobs carrying the extra target rule is recorded on both platforms (spike 4) | Server check |
| S0.5.5 Phantom | The phantom is checked under open sky, or recorded as a gap (spike 5). The slime, magma cube, ghast and ender dragon are outside spike 5's list and wait for the owner's ruling on mob coverage (proposal section 10, decision 6) | Server check |

### F0.6 Usage at scale

Spike 13 asks for allowance used per hour "for 1, 3 and 5 minions on one session, and for 1 and 2 Cohort sessions". The figure for 1 companion comes from F0.2 and F0.3. Squads and Cohort sessions are not built in Epic 0, so the rest cannot be measured here without building them. See decision 3.

### F0.7 Gate review

| Story | Acceptance criterion | Proof |
|---|---|---|
| S0.7.1 Results | One results document: each criterion above with its result and evidence, and the measured baseline | Review |
| S0.7.2 Thresholds | Thresholds for the proposal's measures (8.1: "Thresholds are set from the Epic 0 baseline") and for the evaluation score are proposed from the baseline | Review |
| S0.7.3 Integration | On one final commit: every unit test and server check of this epic passes together, and the hour is run once more on that build | Server check; manual |
| S0.7.4 Bug bash | The bug bash with Codex and Copilot that closes an epic (`Q-03`), in the scope decision 5 sets | Review |
| S0.7.5 The owner's call | For each proof the owner says go, improve or stop, recorded in their words with the date | Manual: confirm via human in the loop |

If proof 2 fails on a platform, the accepted fallback is body option 4, not player-shaped (owner, 2026-12-05: "yes to both"). If proof 1 fails, no fallback has been agreed; what happens then is the owner's call at the gate.

## 7. The companion agent, recorded

Proposed; the owner accepts the risk and the acceptance criteria.

| Item | Value |
|---|---|
| Accountable owner | The repository owner |
| What it is | One sub-agent per companion in the owner's own AI app, with the game's tools. Solution type: single agent with tools |
| Risk | Proposed: low. It can only send an order word from a fixed list to a companion on the owner's own server, and a wrong order is undone by the next one |
| Worth it? | That is the question Epic 0 answers. Baseline first (S0.2.5 to S0.2.7); stop criteria at the gate (S0.7.5): go, improve or stop |
| Limits | The wait timer, and open point (d) |
| When the model is absent | The companion keeps its last order; the owner is told as open point (f) says (S0.2.4) |

## 8. Decisions for the owner

| # | Decision | Recommended |
|---|---|---|
| 1 | Does Epic 0 gate the other epics (requirements section 12, item 1)? | Yes. Answered through another session on 2026-12-06, "Hallonia Epic 0 yes"; to be confirmed with this file |
| 2 | The feature list F0.1 to F0.7 | Confirm, cut or reorder |
| 3 | Spike 13: build squads and Cohort inside Epic 0 just to measure them, or measure 3 and 5 minions at the first step of Epic 8 and Cohort at the first step of Epic 9? | Move them: Epic 0 records 1 companion |
| 4 | AI app closed mid-play, for the proof: keep the last order, or leave ([#40](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/40))? | Keep, as the proposal recommends |
| 5 | The bug bash at the end of Epic 0 (`Q-03`): Codex is in the proof itself. Is Copilot, not yet vetted (requirements 7.3), run through the loop too, or left to Epic 5? | Leave Copilot to Epic 5 |
| 6 | Two things the proof leaves out: the loop runs on Paper only, and its endpoint is reachable from the local machine only, with no link code and no token | Accept both for the proof |
| 7 | The open points (a) to (h) of F0.2, and the 15 proof cases of F0.4 | Confirmed with their feature, when it is taken up |

## 9. Measures, and where the data comes from

| Measure | Source | Threshold |
|---|---|---|
| Time from event to order applied | Decision log (S0.2.5) | Deferred to the gate |
| AI decisions per hour of play | Decision log | Deferred |
| Longest unbroken session | Decision log | 60 minutes is the pass line of spike 8 |
| Share of decisions at each tier; escalations per hour | Decision log | Deferred |
| Allowance used per hour | The app's usage display | Deferred |
| Evaluation score per model | Evaluation set (S0.2.6) | Deferred |
| Paper internals used | Counted in the spike | Target 0 (proposal 8.1) |
| Proof cases at Pass or Known gap, per platform | Body test plan | 15 of 15; today 5 on Paper, 0 on NeoForge |
| V1 definition-of-done lines in part or done | Proposal section 8, counted for this file on 2026-12-06: 3 of 11 in part (play, mobs, inventory), none done | Counted again at the gate |

## 10. What will need rework, and why that is acceptable

- **Spike code is thrown away.** It answers a question. What carries forward is the contract (S0.2.0), the evaluation set, the measures script and the manual cases.
- **The bridge** may be rebuilt in Epic 5 if F0.1 finds one worth adopting.
- **Local-only endpoint, no token.** Replaced by the tool endpoint and the owner link in Epics 2 and 3.
- **Maturity** (AI decision design, section 5): decision logic and the decision log are at level 0. Epic 0 meets part of level 1's exit: decisions logged, and table rows with a test each.

## Standards alignment

| Element | Standard and term | Disposition | Reason |
|---|---|---|---|
| Work breakdown | Requirements section 11: Version, Epic, Feature, User Story, Work item | Adopt | The owner's method |
| What a story must meet | Acceptance criteria as the test basis (ISTQB) | Adopt | — |
| Ready before build | Definition of Ready (Scrum practice) | Adopt | An item is built only when it traces to a requirement and its criteria and decisions are settled |
| Open technical questions | Spike: a task marked "Spike:" (requirements section 11) | Adopt | S0.2.0 |
| Pilot | Baseline and stop criteria before the pilot (Cloud Adoption Framework, AI agents) | Adopt | Sections 7 and 9 |
| Kind of solution | Single agent with tools (Azure orchestration guide; Anthropic, Building effective agents) | Adopt | One sub-agent per companion |
| Tools and instructions | MCP; Agent Skills | Adopt | `AI-03` |
| Rows that escalate | DMN decision table, hit policy First; ITIL functional escalation | Adopt | Spike E-06 |
| AI absent | Graceful degradation | Adopt | `X-04` |
| Decision log | ITIL monitoring and event management | Adopt | S0.2.5 |
| Model output | Rubric scoring with an acceptance threshold | Adapt | The threshold is deferred until a baseline exists |
| Other players' text in a snapshot | OWASP Top 10 for LLM Applications, LLM01 | Adopt | Marked untrusted |
| The gate | Change enablement: the owner is the change authority | Adopt | S0.7.5 |
