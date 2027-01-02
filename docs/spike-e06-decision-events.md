# Spike E-06: which events need a decision, and at which tier

Status: **Accepted**, 2026-12-06. Owner, 2026-12-06: "Accept all as proposed", answering the eight decisions in section 8. Backlog item [#22](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/22).

## 1. Question

Requirement `E-06` (Open): "Which events trigger a decision, and the order list for each mode, need spikes." The [AI decision design](ai-decision-design.md), section 7, reframed it: for each event, decide whether **tier 0** (game code), **tier 1** (a row in a decision table) or **escalation** handles it. The output is the first tier 1 table.

The order list per mode is the other half of `E-06`. This spike records what exists and where the documents disagree (section 6); choosing the list is the owner's.

## 2. Method

Two read-only inventories, each checked against the files before use:

- **Documents:** the requirements, the V1 proposal, the player heuristics and the AI decision design. No document defines a list of events. `E-03` gives four examples ("path blocked, bot badly hurt, goal finished, a set time passed"); every other event below is a situation a document mentions in another context.
- **Code:** the Paper spike, which runs every behaviour without an AI today. Its stop, give-up and notice points are the candidate escalation points.

Each event was placed with this rule, applied in order, first match wins:

| # | Question | Yes |
|---|---|---|
| 1 | Must it be handled within a second for safety, or is it an invariant (ownership, points, link, a late reply)? | Tier 0 |
| 2 | Is the answer known from inputs the game already has, so the owner could write it as a rule? | Tier 1 |
| 3 | Does it need the goal, the owner's intent, or judgement over a situation no rule foresaw? | Escalate: tier 2 for a bounded output (a chat line), else tier 3 |
| 4 | None of the above | Escalate (no-match row) |

## 3. Finding: the first tier 1 table already exists

`core/Triage` ([Triage.java](../core/src/main/java/dev/hallonia/spike/core/Triage.java)) is a tier 1 decision table in all but name. Verified 2026-12-06:

- **Inputs:** an order word, mapped to an Eisenhower quadrant (follow and hold are Do; gather, craft and smelt are Schedule), and the job in hand (none, tidy, mid-unit).
- **Hit policy:** first match wins (DMN hit policy *First*).
- **No match:** `ASK_OWNER`: "do nothing, and tell the owner it does not know how to weigh that order". That is functional escalation.
- **Tests:** unit-tested in `core`, so CI runs them ([decision 3](decisions/0003-server-checks-stay-out-of-ci.md)).

Two rules sit beside the table in [Workload.java](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/workload/Workload.java) as plain code: the owner walking more than 16 blocks away mid-unit, and the backlog being full (8 jobs). Both are tier 1 rules in shape. (As found on 2026-12-06. Since 2026-12-07 the first is rows 2, 3 and 3a of the table in section 5; the second is still code.)

**Consequence:** the spike does not need a new mechanism. It extends the same pattern from one event (a new order) to the others. **Adopt** DMN decision tables with hit policy First, as Triage already does.

## 4. Event catalogue

"Today" is what the Paper spike does, with no AI. Modes: the table applies to Minion and Cohort, which share one order list (V1 proposal 6.5). Auto is a real player whose every decision is its own reasoning (`A-07`), so none of this applies to it.

### 4.1 Tier 0: game code, never asked

| Event | Source | Today | Reason |
|---|---|---|---|
| A mob within 10 blocks targets the bot or its owner (owner within 16) | `B-05`; proposal 6.3 | Fights; pauses the errand, wakes it, stops a meal | Safety, within a tick |
| Damage, shield block | `B-05` | Shield rule, damage logged | Safety |
| Hungry or hurt with food in the pack | Proposal decisions 8 and 11; H1 | Eats, golden apple at half health or less | Known rule, every tick |
| Starvation, healing | Proposal decision 11 | The game's own hunger rule ([decision 4](decisions/0004-mechanics-fidelity-by-what-a-player-sees.md)) | Mechanics, not a choice |
| Owner sleeps in a bed (order follow) | Proposal decision 10; D2 | Sleeps beside the owner | Known rule |
| Pose (fighting, owner sneaking, resting) | Proposal decisions 7 and 9 | Posture | Owner, 2026-12-03: "poses should be driven by game ai" |
| Step blocked, stuck, no route yet | M4, M7 | Way round, A* search, back-off 40 to 400 ticks | Movement, within a tick |
| Body unloaded with its chunk | Architecture 2.1 | Waits where it stood | Engine state, nothing to decide |
| Bot dies | Proposal 10.10; ruling of 2026-12-25 (section 4.4) | Returns home after 5 seconds once safe. Until 2027-01-01 it forgot the job and backlog. Changed by the owner that day: goes on with the job after the return ([design](book-of-life-design.md), section 4); built on Paper, not run yet | Safety. Where it returns: the owner's home. By the Reading in section 4.4 of ruling 3, beside the player once safe while adventuring (its owner more than 128 blocks from their own bed or respawn point, or in the Nether or the End, as the owner ruled on 2026-12-26); built for the Paper plugin with issue 419, Not built for the mod |
| Owner joins or logs out | `O-05`, `O-06` (Confirmed) | Arrives; leaves | Confirmed invariant |
| Reply arrives after a newer order | `E-05` | Not built | Invariant: discarded |
| Points limit, mode lock (gone since 2027-01-01, `PT-06`), link code invalid, sixth session | `PT-05` to `PT-09`, `X-04` | Not built | Invariants, server side (`PT-13`); never the AI's |
| AI allowance used up, tool call not approved | `X-04`, `B-05` | Not built | No AI to ask: graceful degradation, the bot keeps their last order. The ruling of 2026-12-25 does not cover these two cases |
| AI app closed mid-play | `X-04`, `B-05`; proposal 10.5 | Built today: the bot keeps their last order for up to 200 seconds, then leaves | No AI to ask: graceful degradation. By the Reading in section 4.4 of the ruling of 2026-12-25 (this case only): keep it for up to 200 seconds counted from the app's last contact, then leave; built on Paper (#420): it is put away with its pack and `/companion come` brings it back; Tested on Paper in trial runs 33, 34 and 52 (GitHub runs 52044963513, 52050612872 and 52070658204) |

### 4.2 Tier 1: a row in a table

| Event | Source | Today | Reason |
|---|---|---|---|
| A new order while a job is in hand | X5 (Owner); heuristics section 8 | **Built:** Triage | Known inputs, the owner's matrix |
| Owner more than 16 blocks away mid-unit | X4, X5 | **Built**, beside the table when this was written; rows 2, 3 and 3a of section 5 since 2026-12-07: sets the job aside | Known rule, owner's: "walking away is not an order, but it is the owner's to make" |
| Backlog full (8 jobs) | Heuristics section 8 | **Built**, beside the table: refuses or stops for good | Known rule |
| Errand ended, something waiting | X5 | **Built:** next errand, else oldest waiting job near the owner (rows 4, 5 and 5a of section 5) | Known rule |
| Pack full | G14 | **Built:** gathering stops, tally told | Known rule |
| Pack nearly full | K4 | Not built | Known rule: tell once |
| Tool nearly worn | K2 | Not built | Known rule: stop short, set the job aside, tell |
| Bot badly hurt, no food, owner near | `E-03`; H3 | Not built | Known rule: retreat to the owner, say it is hurt |
| A tree has a fixture on it, or is 7 logs or taller | T1, T7, L2 (Owner) | **Built:** left standing, told | Known rule |

### 4.3 Escalate

| Event | Source | Today | Reason |
|---|---|---|---|
| Goal finished, no next goal named | `E-03` | Idles or follows | Choosing the next goal is the AI's (`E-02`) |
| No way to the owner after the longest back-off | `E-03` ("path blocked"); M7 | Waits and re-looks, told once | Another goal, or waiting, needs intent |
| Bot badly hurt, no food, owner far | `E-03`; H3 | Not built | No safe known answer |
| A set time passed with no event | `E-03` | Not built | Lets the AI review its plan; interval Open |
| Owner request typed in game | `E-03`; proposal 5.2 | Commands go straight to Triage | In AI-driven modes the request is the AI's to interpret into an order (`E-01`) |
| Something that may be built or used by someone (unclear) | L2, L7, T3 (Owner) | Fixtures only | Owner: in a nuanced case, ask "are you sure we should do this?" |
| An order word no row knows | Triage no-match | `ASK_OWNER` | Functional escalation |

### 4.4 The owner's call before any tier: answered, 2026-12-25

The owner ruled on the four events on 2026-12-25, on button cards. Each row gives the owner's words, then a **Reading:** that is this document's wording and not the owner's. Of what is below, the night is built for the Paper plugin (issue 417; Tested headless on 2026-12-26 in run 52029772921 on 6108cffc, and the 5 blocks up or down for a monster in run 52035258958 on 3509c2e6) and Not built for the mod; the defence of the owner's pets (#418) and the return beside an owner away from home (#419) are built for the Paper plugin and Not built for the mod; the AI app closed is built on Paper and Not built for the mod: the leaving after 200 seconds is built on Paper (#420, #424), the return by command (`/companion come`) is in #424, and the return when the AI app talks is #437. On 2026-12-26 the owner answered the three questions the rulings left, also on button cards, and the answers are in the rows below. The owner's later answers of 2026-12-26 set the distance (128 blocks) and the night with no free bed (stand guard). The 30 blocks are measured from the owner's bed (a Reading, ours, which the owner can change). The tier of each event is **to be set**: the placement rule of section 2 does not give it from the rulings alone, because rule 2 asks whether the answer is known from inputs the game already has, so the owner could write it as a rule, and no owner question remains. Placing each event by section 2 is still owed under #40.

| Event | Source | Owner's words (2026-12-25) | Reading | Tier | Build issue |
|---|---|---|---|---|---|
| Night: home by dusk, or stay out when told | Heuristics section 9; C6, D3 | "It should mirror the player activity i would think"; 2026-12-26: "Whether you sleep" | Then, 2026-12-26: asked what they should go by, answer "Whether you sleep" (card: "They stay out until you get into a bed, then go to bed themselves, wherever you are."; not chosen: "Where you are (Recommended)", "Both"). Reading: the companion stays out until its owner gets into a bed, then goes to bed itself. The earlier default of C6, home before dark unless told, no longer applies, and the earlier Reading (stays out while the player is out, goes home when the player does) is replaced. How it fitted what was built before issue 417: the walk to a bed of issue 44 already did the going to bed (nearest empty bed within 8 blocks of the owner's, else the floor beside the owner's bed, else where it stands, only within a 16-block leash). Then, 2026-12-26, on a card. Asked: "When you go to bed and there's no free bed nearby, what should your companion do?" Answer, in the owner's own words: "If there is a bed that is empty and untaken within 30 blocks, they can go seek out that bed if they don't come to harm and there's no monsters nearby. Otherwise, if there's no bed, they can stand guard by the player's bed until dawn." Reading: this replaces the built fall-back to the floor beside the owner's bed, and lets the 16-block leash yield for the way to a bed at night; the 30 blocks are the range of the search, 30 across and 2 up or down. Reading: a bed whose way is not safe (harm on the way, or a monster near) counts like no bed. With no such bed, the companion stands guard by its owner's bed until dawn. Reading (ours, by PO Winterqueen; the owner can change it): the 30 blocks are measured from the owner's bed (the range in which a bed is looked for, not a limit on the length of the way: a safe detour is allowed), since the question was about a free bed near it and the other half of the answer puts the companion there. Then, 2026-12-26, about 17:55 CT, on a card. Asked: "At night, a monster near your companion keeps it from going to bed, so it stands guard. If the monster is gone later that night, what should the companion do?" Option A: "Go to bed then (Recommended)": "It looks again every so often and lies down once it's safe. It still guards for as long as there is danger." Answer, in the owner's own words: "A, but the companion can ONLY sleep in beds". Then, 2026-12-26, about 18:15 CT, on a card. Asked: "How far up or down should a monster still keep your companion out of bed?" Answer: "5 up or down, like players (Recommended)"; the option said that sideways it stays at 10. | To be set | #417 |
| A villager or pet is attacked | C3; heuristics section 9 | "Owner's pets too (Recommended)" | Reading: the card option meant that it also protects the owner's tamed animals. Villagers are left out. Whom it defends: itself, its owner, and the owner's tamed animals | To be set | #418 |
| Where and when a bot returns after death | Proposal 10.10 | "3, when adventuring for now, mechanics can evolve later" | Reading: option 3 was "Beside you, once safe". While adventuring, it returns beside the player once safe. Otherwise the demo's rule stays: the owner's home, once safe. The owner expects the mechanics to change later. On 2026-12-26, asked what should count as adventuring, the owner answered "Away from home (Recommended)" (card: "You're more than a set distance from your bed or respawn point, or in the Nether or the End. The game always knows this, so nobody has to announce anything."). Then, on how far: Owner, 2026-12-26, on a card. Asked: "How far from your bed or respawn point do you have to be to count as adventuring? If a companion dies while you're that far away, it comes back beside you; any closer, it comes back at home. The Nether and the End always count." Answer: "128 blocks (Recommended)". Reading: the subject is the player. A companion is adventuring when its owner is more than 128 blocks from the owner's own bed or respawn point, or is in the Nether or the End; the game knows this. Settled: the number is 128, no longer a proposal. | To be set | #419 |
| AI app closed mid-play: keep the last order, or leave | Proposal 10.5 | "1, for up to 200sec then 2" | Reading: option 1 was "Keep the last order" and option 2 "Leave". The companion keeps the last order for up to 200 seconds, then leaves. On 2026-12-26, asked when the 200 seconds start, the owner answered "At the last contact (Recommended)" (card: "The count starts when the app was last heard from, so they leave after 200 seconds in all. The game's "gone" line comes at 120 seconds, 80 seconds before they go."). Reading: the count starts at the app's last contact. The "gone" line is counted from the last wait_for_event arrival with no wait open, or comes at once on a stop; 120 seconds is a setting. The card's "80 seconds before they go" holds only at the default, if that wait was the last contact and there was no stop | To be set | #420 |

The 2026-12-06 ruling of the Epic 0 design (decision 4) was given for the proof and stands for the proof; the 2026-12-25 ruling is the product's rule. Code, checks and test plans still do the 2026-12-06 rule until the new one is built.

## 5. The first tier 1 table: companion events

Accepted, 2026-12-06. Hit policy **First**. Rows marked Built exist in the spike today, partly as code beside Triage; Proposed rows are new. Numbers are early values for settings (`PT-11`); limits not yet measured are marked **deferred**, as requirements section 11 asks.

**Escalation target** (the last column's "escalate"): the AI, as an event through the wait tool, when an AI session drives the bot; the owner, in chat, when none does (commands only, AI app closed, allowance gone). Today's `ASK_OWNER` is the second case.

| # | Event | Condition | Decision | Owner told | Status |
|---|---|---|---|---|---|
| 1 | New order | Any | Use the triage table (Triage) | As Triage says | Built |
| 2 | Owner more than 16 blocks away | Job mid-unit, backlog has room | Set the job aside, wait | Yes | Built |
| 3 | Owner more than 16 blocks away | Job mid-unit, backlog full | Stop the job for good | Yes, with the tally | Built |
| 3a | Owner more than 16 blocks away | Job not mid-unit | Carry on: the errand's own rule decides | As the errand says | Built; row added 2026-12-07 |
| 4 | Errand ended | A next errand waits | Start it | No | Built |
| 5 | Errand ended | A waiting job lies within 16 blocks of the owner, working off the backlog | Take up the oldest | Yes | Built |
| 5a | Errand ended | Jobs wait, all beyond 16 blocks of the owner | Work them off as the owner comes near each | Once for each such job | Built; row added 2026-12-07 |
| 6 | Errand ended | Nothing waits | Escalate: "goal finished" | — | Built. With an AI driving the companion, the AI is sent `goal_finished`; with none, nobody is asked |
| 7 | Pack full | Gathering | Stop, report the tally | Yes | Built |
| 8 | Pack nearly full | Gathering; free slots at or below a limit (deferred) | Carry on | Once | Proposed |
| 9 | Tool nearly worn | Durability at or below a limit (deferred) | Set the job aside | Yes | Proposed |
| 10 | Bot badly hurt | Health at or below a limit (deferred), no food in the pack, owner within 16 blocks | Stop the job, return to the owner | Yes: it is hurt | Proposed |
| 11 | Bot badly hurt | Health at or below the limit, no food, owner beyond 16 blocks | Escalate: "badly hurt" | — | Proposed |
| 12 | No way to the owner | Back-off at its longest (400 ticks) | Keep waiting; escalate: "path blocked" | Once (built) | Proposed |
| 13 | Time passed | No event delivered for the interval `ai-loop.nudge-minutes` | Escalate: "timer" | — | Built. With an AI driving the companion, the AI is sent `timer`; with none, nobody is asked |
| 14 | Any | No row matches | Escalate | — | Built. With an AI driving the companion, the AI is sent `no_row_matches`; with none, an order the tables cannot weigh goes to the owner in chat, and nobody is asked about any other event. One line in the server's log names the event in every case |

**Rows 3a and 5a** write down what the companion did before the table held these events; they change nothing the companion does. Without them those states would meet no row, and row 14 would escalate them by mistake. Row 6 answered "nothing" from 2026-12-07 until story S0.2.3 of the Epic 0 design gave it its decision. The owner agreed to rows 3a and 5a, and to row 6's answer for that time, on 2026-12-07 (the Epic 0 design, decision 29).

**What the table decides today, and what it only records.** The table is code in `core` (`CompanionEvents`) for rows 1 to 6, 13 and the fallback of 14. Rows 1 to 5a are decided by it and carried out by the workload (rows 3, 3a, 5 and 5a since issue 122; Tested on Paper: GitHub run 53122228436 (server run 183, commit 57b9164d, 2027-01-01), all five Paper passes, with planted faults shown for rows 3 and 3a and none planted for rows 5 and 5a). Row 3 makes the errand stop, with its own stop line. On row 3a the errand's own rule decides: a gathering errand finishes the unit it has begun and begins no other. Rows 5 and 5a are carried out on the idle ticks that follow an errand's end, each of which asks the table again, because the owner may have moved. Two rules are not rows yet: a full backlog on a new order (section 4.2), and, on row 2, a next errand that waits is dropped when the job in hand takes the backlog's last place. Row 7 stays in the errands' own stop rules.

Rules that keep the table honest:

- Every row ships with a unit test in `core` in the same change (design section 3); row 14 has its own test.
- Tier 0 handles safety first: a fight or a meal interrupts before the table is consulted.
- A row that changes policy (for example, rows 9 and 10) is a normal change: the owner decides.

## 6. Order list per mode: what exists

| Source | List | Status |
|---|---|---|
| Proposal 5.2 and 11 (`E-01`, `E-06`) | `FOLLOW`, `HOLD`, `GUARD_HERE`, `NO_CHANGE` | Proposed |
| Proposal 6.5 | The same list for Minion and Cohort | Proposed |
| `A-07` | Auto has no order list: "a sustained reasoning conversation, not single orders" | Proposed |
| The Paper spike's commands | follow, hold, come, gather, craft, smelt, backlog, resume, drop (plus demo-only commands) | Built |
| Proposal 6.3 | A typed command and an AI order take one path | Proposed |

The disagreements:

1. The spike's errand words (gather, craft, smelt) and backlog words are in no document's AI order list.
2. `GUARD_HERE` is in the list, but guard is Open for V1 (proposal 10.9) and nothing defines it.
3. Following is automatic (decision 9, Confirmed), yet `FOLLOW` is an order. In the spike, follow means "come back to me and set the job aside", which is still needed.

## 7. Documents that disagree (found on the way)

Outside this spike's question; listed so they are not lost.

| Where | What |
|---|---|
| Requirements, note at the top | Says owner decisions 14 to 21 are in the proposal's section 11. They are in its section 2; section 11 is "Effect on the requirements". |
| Proposal 6.7 | Proposes a teleport when 12 blocks behind. The owner ruled it out (M8, 2026-12-05: "Ranger should not be teleporting to me"). |
| Proposal G13 | "Stops at once and leaves any drop." Heuristics X4 and X5 now finish the unit first. |
| Proposal, definition of done item 9 | Says "as decided (section 10, decision 5)", which is still Open. |

## 8. Decisions for the owner

All eight accepted as proposed. Owner, 2026-12-06: "Accept all as proposed". Follow-up items are named beside each.

1. **Tiers:** the placement in section 4. Accepted.
2. **Escalation target:** the AI when one drives the bot, else the owner (section 5). Accepted.
3. **The table:** section 5 is the first tier 1 table, with the deferred limits held in settings until testing sets them. Accepted. The Proposed rows are built in the epic that owns them.
4. **Triage and Workload:** fold Workload's two side rules into the table as rows 2 and 3. Accepted: [#38](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/38), test [#39](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/39).
5. **Order list:** the AI's order list is the typed command words (one path, proposal 6.3), the same for Minion and Cohort, with `NO_CHANGE` added and `GUARD_HERE` left out until guard is defined. Accepted. Auto has none (`A-07`).
6. **`FOLLOW`:** means "come back and set the job aside", since following itself is automatic. Accepted.
7. **Section 4.4:** night, defending others, return after death, and AI app closed each get the owner's ruling, or a spike of their own. Accepted: [#40](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/40). Answered by the owner on 2026-12-25, each ruling placed in section 4.4 (and in the section 4.1 rows for death and app closed):
   - [x] **Night:** "It should mirror the player activity i would think" (owner, 2026-12-25); then "Whether you sleep" (owner, 2026-12-26). Reading: stays out until its owner gets into a bed, then goes to bed itself.
   - [x] **Defending others:** "Owner's pets too (Recommended)" (owner, 2026-12-25). Reading: also protects the owner's tamed animals; villagers are left out.
   - [x] **Return after death:** "3, when adventuring for now, mechanics can evolve later" (owner, 2026-12-25). Reading: option 3 was "Beside you, once safe"; beside the player while adventuring, otherwise the demo's rule (the owner's home, once safe). Adventuring is "Away from home (Recommended)", at "128 blocks (Recommended)" (owner, 2026-12-26), measured on the player.
   - [x] **AI app closed mid-play:** "1, for up to 200sec then 2" (owner, 2026-12-25). Reading: option 1 was "Keep the last order", option 2 "Leave"; keep the last order for up to 200 seconds, then leave; the count starts "At the last contact (Recommended)" (owner, 2026-12-26).

   Tiers: to be set for all four. No table row is added until they are.

   **The three questions of 2026-12-25 are answered** (owner, 2026-12-26, on button cards; the words are in section 4.4): what "adventuring" is, what the companion goes by at night, and when the 200 seconds start.

   **All four rulings and the three questions are answered**, so #40 is fully answered by them (it stays open until the owner closes it). No owner question remains. Placing each event by section 2 is still owed under #40. Owner, 2026-12-26: asked whether to start building them, "Yes, all four (Recommended)". Build issues: night #417, whom it defends #418, return after death #419, AI app closed #420.
8. **Section 7:** fix the four document disagreements as one documentation task. Accepted: [#41](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/41).

## 9. Done when (from #22)

- [x] Every event in scope has a tier or escalation, with the reason (section 4)
- [x] The table ends in escalation for cases it does not cover (section 5, row 14)
- [x] The owner has reviewed the result (confirm via human in the loop): accepted 2026-12-06

## Standards alignment

| Element | Standard and term | Disposition | Reason |
|---|---|---|---|
| The table | DMN decision table, hit policy First | Adopt | Already the form of Triage |
| Orders by urgency and importance | Eisenhower matrix | Adopt | The owner's (heuristics section 8) |
| No-match row, escalation target | ITIL functional escalation | Adapt | The target depends on whether an AI drives the bot |
| AI absent | Graceful degradation (Circuit Breaker) | Adopt | `X-04`: the bot keeps their last order. For the AI app closed mid-play only, by the Reading in section 4.4 of the ruling of 2026-12-25: for up to 200 seconds counted from the last contact, then leaves |
| Limits | Requirements section 11: limits deferred, early numbers in settings | Adopt | Health, durability, pack and timer limits |
| Placement rule (section 2) | Tiered decision model, AI decision design section 2 | Adopt | — |
