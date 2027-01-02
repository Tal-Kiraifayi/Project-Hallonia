# Epic 0: gate results

Status: the first results page of story S0.7.1 of the [Epic 0 design](epic-0-proof-of-direction.md). It is a
count of what is proven today, not a verdict: no threshold is written here, because thresholds are proposed at the
gate (S0.7.2). Read on `main` at `b30cc391`, 2027-01-01, and
brought up to `8133743c`, `main` after pull request #553, the same day. The body-plan rows (S0.5.1, S0.5.2) also carry
the play tests of `5f74cac9` and `8e0936f4`, 2027-01-01. Story S0.1
(prior art and outside rules) is not on this page; it has its own [document](epic-0-prior-art-and-outside-rules.md).

## How to read it

| State | Meaning |
|---|---|
| Met | The criterion's own proof kind has passed, and the proof can be opened |
| Partly | Some of the criterion is proven; the proof column says what is not |
| Not met | It is built and fails, it does not exist, or it waits on a decision that is not made |
| Not measured | No run, reading or review exists. Nothing is claimed either way |

Nothing is called Met because the code exists: a criterion is Met only where a test, a check, a played case or a
document review that can be opened says so.

- **Unit tests, scripts and builds** run in the Checks workflow on `main`: [run 53106246891][CI], success on
  `a870451d`. That workflow does not run the server checks
  ([decision record 3](decisions/0003-server-checks-stay-out-of-ci.md)).
- **Server checks** are cited from [run 53103259403][R176], Tested: Paper 822 of 826 and NeoForge 170 of 172, five
  passes each, only the known gaps missing ([mod README](../spikes/body-neoforge/README.md), "Results"). The
  run's code is `5f74cac9`. Up to `a870451d`, `main` after it changes only comments in Java files and documents.
  [Run 53108058744](https://github.com/Tal-Kiraifayi/Project-Hallonia/actions/runs/53108058744) checked the small
  change after that (HAL-DEF-43): NeoForge 171 of 173, Paper as before.
  [Run 53109939145][R553] checked the phantom check of #553, before that small change was joined: NeoForge 171 of 173,
  Paper as before. The 174 mod checks of `8133743c` have not run together.
- **S0.4.4** sets its criteria in its own design, the [shared core story](shared-core-story.md), section 8. Its
  eleven criteria are listed, and the design's four outcomes are covered by them: outcome 1 by criteria 1 and 4,
  outcome 3 by 7, outcome 4 by 7 and its unit tests, and outcome 2 by the name-reads script,
  [`companion_name_reads.py`](../spikes/companion_name_reads.py) with
  [its test](../spikes/test_companion_name_reads.py), a step of [CI][CI],
  which reads Paper's source only: it finds no read of the name but the companion's.
- Evidence labels are those of [CLAUDE.md](../CLAUDE.md).

## Count

| State | Criteria |
|---|---|
| Met | 79 |
| Partly | 6 |
| Not met | 11 |
| Not measured | 14 |
| **All** | **110** |

| Feature | Met | Partly | Not met | Not measured |
|---|---|---|---|---|
| F0.2 Loop with Claude Code (S0.2.0 to S0.2.8) | 62 | 2 | 1 | 6 |
| F0.3 Codex (S0.3) | 1 | 0 | 4 | 0 |
| F0.4 NeoForge (S0.4) | 12 | 3 | 1 | 5 |
| F0.5 Paper body proof (S0.5) | 4 | 0 | 1 | 2 |
| F0.6 Usage (S0.6) | 0 | 0 | 0 | 1 |
| F0.7 Gate review (S0.7) | 0 | 1 | 4 | 0 |

## Every criterion

Criterion numbers are those of the [Epic 0 design](epic-0-proof-of-direction.md). S0.5 and S0.6 have one
criterion per story. The criterion text is shortened here; the design's text rules.

| Story and criterion | Criterion | State | Proof |
|---|---|---|---|
| S0.2.0 / 1 | The tool list, with inputs and outputs | Met | [loop contract](epic-0-loop-contract.md), section 1 |
| S0.2.0 / 2 | The snapshot's fields and the mark on players' text | Met | [loop contract](epic-0-loop-contract.md), section 2 |
| S0.2.0 / 3 | The order's form and every answer an order can get | Met | [loop contract](epic-0-loop-contract.md), section 3 |
| S0.2.0 / 4 | How the game knows an AI is attached, and gone | Met | [loop contract](epic-0-loop-contract.md), section 4 |
| S0.2.0 / 5 | The decision log's fields, place and keeping | Met | [loop contract](epic-0-loop-contract.md), section 5 |
| S0.2.0 / 6 | The event queue's rules | Met | [loop contract](epic-0-loop-contract.md), section 6 |
| S0.2.0 / 7 | The transport | Met | [loop contract](epic-0-loop-contract.md), section 7 |
| S0.2.0 / 8 | The timeouts | Met | [loop contract](epic-0-loop-contract.md), section 8 |
| S0.2.0 / 9 | The evaluation method | Met | [loop contract](epic-0-loop-contract.md), section 9 |
| S0.2.0 / 10 | The measures' definitions | Met | [loop contract](epic-0-loop-contract.md), section 10 |
| S0.2.0 / 11 | The contract is checked and confirmed by the owner | Met | Status line of the [loop contract](epic-0-loop-contract.md): Confirmed 2026-12-06 (design decision 20) |
| S0.2.1 / 1 | A queued event is returned with its snapshot | Met | `loop_wait_returns_queued_request` in [LoopChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/LoopChecks.java), [R176]; unit: [LoopTest](../core/src/test/java/dev/hallonia/spike/core/loop/LoopTest.java) |
| S0.2.1 / 2 | No event: "nothing yet" when the timer runs out | Met | unit: [LoopTest](../core/src/test/java/dev/hallonia/spike/core/loop/LoopTest.java) (`withNothingQueuedTheCallAnswersNothingYetHereWhenTheTimerRunsOut`) |
| S0.2.1 / 3 | A waiting call gets "session ended" when the companion leaves | Met | `loop_wait_ends_when_owner_quits` in [LoopChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/LoopChecks.java), [R176] |
| S0.2.1 / 4 | The endpoint is bound to the contract's loopback addresses only | Met | `loop_endpoint_on_loopback_only` in [LoopChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/LoopChecks.java), [R176] |
| S0.2.1 / 5 | The queue behaves as the contract says, one test per case | Met | unit: [EventQueueTest](../core/src/test/java/dev/hallonia/spike/core/loop/EventQueueTest.java), [LoopTest](../core/src/test/java/dev/hallonia/spike/core/loop/LoopTest.java) |
| S0.2.1 / 6 | A foreign Origin header is refused | Met | `loop_endpoint_refuses_foreign_origin` in [LoopChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/LoopChecks.java), [R176]; unit: [HttpRulesTest](../core/src/test/java/dev/hallonia/spike/core/loop/HttpRulesTest.java) |
| S0.2.1 / 7 | Settings: ranges, defaults, one log line for a bad value | Met | unit: [LoopSettingsTest](../core/src/test/java/dev/hallonia/spike/core/loop/LoopSettingsTest.java); `loop_setting_out_of_range_logged` in [LoopChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/LoopChecks.java), [R176] |
| S0.2.1 / 8 | The loop's interface is in the core, which names no game type | Met | Review on main: no `org.bukkit`, `net.minecraft` or `io.papermc` name under `core/src/main`; the core builds in [CI][CI] |
| S0.2.1 / 9 | Listener and JSON code import no Paper, Bukkit or Adventure type | Met | [`transport_imports.py`](../spikes/transport_imports.py) with [its test](../spikes/test_transport_imports.py), a step of [CI][CI] |
| S0.2.1 / 10 | The setting `enabled` turns the endpoint off | Met | `loop_off_opens_no_port` in [LoopChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/LoopChecks.java), [R176]; unit: [EndpointStartTest](../core/src/test/java/dev/hallonia/spike/core/loop/EndpointStartTest.java); a normal start has it off (`LoopSettings.NORMAL_START`); played: EP-01 Pass, 2026-12-07, in the [endpoint plan](manualTest_aiLoopEndpoint.md) |
| S0.2.1 / 11 | A taken port: the game starts without the loop, one log line | Met | `loop_port_taken_server_runs_on` in [LoopChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/LoopChecks.java), [R176]; played: EP-02 Pass, 2026-12-07, in the [endpoint plan](manualTest_aiLoopEndpoint.md) |
| S0.2.2 / 1 | A typed request reaches the waiting AI as an event | Met | `loop_ask_reaches_the_waiting_ai` in [AiOrderChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/AiOrderChecks.java), [R176] |
| S0.2.2 / 2 | `follow`, `hold`, `gather`, `resume` enter by the typed command's entry point | Met | `loop_ai_order_same_as_typed` in [AiOrderChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/AiOrderChecks.java), [R176] |
| S0.2.2 / 3 | `NO_CHANGE` leaves the active order | Met | unit: [LoopOrderTest](../core/src/test/java/dev/hallonia/spike/core/loop/LoopOrderTest.java) |
| S0.2.2 / 4 | A word outside the list is refused | Met | unit: [LoopOrderTest](../core/src/test/java/dev/hallonia/spike/core/loop/LoopOrderTest.java); `loop_ai_order_refusals_tell_nothing` in [AiOrderChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/AiOrderChecks.java), [R176] |
| S0.2.2 / 5 | Every order raises the version; an older event's order is discarded | Met | unit: [LoopOrderTest](../core/src/test/java/dev/hallonia/spike/core/loop/LoopOrderTest.java), [LoopTest](../core/src/test/java/dev/hallonia/spike/core/loop/LoopTest.java); `loop_typed_order_drops_request_and_stales_ai_order` in [AiOrderChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/AiOrderChecks.java), [R176] |
| S0.2.2 / 6 | A second order for the same event is refused | Met | unit: [LoopOrderTest](../core/src/test/java/dev/hallonia/spike/core/loop/LoopOrderTest.java) |
| S0.2.2 / 7 | The answer names the outcome as the contract says | Met | unit: [OutcomeNamesTest](../core/src/test/java/dev/hallonia/spike/core/loop/OutcomeNamesTest.java), [LoopOrderTest](../core/src/test/java/dev/hallonia/spike/core/loop/LoopOrderTest.java); `loop_ai_order_outcomes_named` in [AiOrderChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/AiOrderChecks.java), [R176] |
| S0.2.2 / 8 | A typed command takes effect within one second, with no AI call | Met | `loop_typed_hold_while_the_ai_waits` in [AiOrderChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/AiOrderChecks.java), [R176] (same tick) |
| S0.2.2 / 9 | An order is applied on the main server thread | Met | unit: [LoopOrderTest](../core/src/test/java/dev/hallonia/spike/core/loop/LoopOrderTest.java) (`theOrderIsAppliedOnTheMainServerThread`); `loop_ai_order_same_as_typed` in [AiOrderChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/AiOrderChecks.java), [R176] |
| S0.2.2 / 10 | A request with no AI attached gets the open-point (a2) line | Met | `loop_ask_with_no_ai_attached`, `loop_off_ask_says_no_ai_attached` in [AiOrderChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/AiOrderChecks.java), [R176] |
| S0.2.2 / 11 | Two players, `owner` setting empty: every call refused | Met | `loop_two_players_no_owner_setting` in [AiOrderChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/AiOrderChecks.java), [R176] |
| S0.2.2 / 12 | `owner` setting names one player: only that companion is acted on | Met | `loop_owner_setting_names_one` in [AiOrderChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/AiOrderChecks.java), [R176] |
| S0.2.2 / 13 | `NO_CHANGE` to a request tells the owner one line | Met | `loop_no_change_answers` in [AiOrderChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/AiOrderChecks.java), [R176]; unit: [LoopOrderTest](../core/src/test/java/dev/hallonia/spike/core/loop/LoopOrderTest.java) |
| S0.2.2 / 14 | A companion the AI does not drive gets the (a2) line, nothing kept | Met | `loop_two_players_no_owner_setting`, `loop_owner_setting_names_one` in [AiOrderChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/AiOrderChecks.java), [R176]; unit: [AskRuleTest](../core/src/test/java/dev/hallonia/spike/core/loop/AskRuleTest.java) |
| S0.2.2 / 15 | A request at a full queue is queued beyond the limit | Met | unit: [EventQueueTest](../core/src/test/java/dev/hallonia/spike/core/loop/EventQueueTest.java) (`aRequestAtAFullQueueOfNoRowMatchesIsQueuedBeyondTheLimit`) |
| S0.2.3 / 1 | Row 6: an errand ends with nothing waiting, the AI gets `goal_finished` | Met | `loop_goal_finished_count_reached` in [GameAsksChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/GameAsksChecks.java), [R176]; unit: [EscalationTest](../core/src/test/java/dev/hallonia/spike/core/loop/EscalationTest.java); played: GA-02 Pass in the [game-asks plan](manualTest_aiLoopGameAsks.md) |
| S0.2.3 / 2 | Row 13: after the interval with no event, the AI gets `timer` | Met | unit: [LoopNudgeTest](../core/src/test/java/dev/hallonia/spike/core/loop/LoopNudgeTest.java); `loop_timer_reaches_the_waiting_ai` in [GameAsksChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/GameAsksChecks.java), [R176]; played: GA-01 Pass in the [game-asks plan](manualTest_aiLoopGameAsks.md) |
| S0.2.3 / 3 | Row 14: an event no row matches is escalated, never dropped | Met | unit: [EscalationTest](../core/src/test/java/dev/hallonia/spike/core/loop/EscalationTest.java) (`row14AnEventMadeForTheTestThatNoRowMatchesGoesToTheAi`) |
| S0.2.3 / 4 | With no AI attached, rows 6, 13 and 14 do what (f2) says | Met | unit: [EscalationTest](../core/src/test/java/dev/hallonia/spike/core/loop/EscalationTest.java); `loop_goal_finished_with_no_ai_raises_nothing` in [GameAsksChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/GameAsksChecks.java), [R176] |
| S0.2.3 / 5 | Jobs waiting only beyond 16 blocks raise no event | Met | unit: [CompanionEventsTest](../core/src/test/java/dev/hallonia/spike/core/CompanionEventsTest.java) (`row5a…`); `loop_jobs_out_of_range_raise_nothing` in [GameAsksChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/GameAsksChecks.java), [R176] |
| S0.2.3 / 6 | With the loop off no timer runs | Met | unit: [LoopNudgeTest](../core/src/test/java/dev/hallonia/spike/core/loop/LoopNudgeTest.java); `loop_clock_runs_with_the_loop`, `loop_off_opens_no_port` in [LoopChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/LoopChecks.java), [R176] |
| S0.2.4 / 1 | AI app closed mid-play: the companion keeps its order (played) | Partly | Server check `loop_attached_ai_gone_tells_the_owner_once` holds `hold` after the AI has gone (`loop_attached_ai_gone_tells_the_owner_once` in [AiGoneChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/AiGoneChecks.java), [R176]). Played: AG-01 Pass on `86f3a72`, 2026-12-09, but its steps changed with issue 420 and it is Not run in its present form ([gone plan](manualTest_aiLoopGone.md)); the plan's summary table ("Total 6") is out of date: it lists nine cases, one Pass (AG-02), eight Not run |
| S0.2.4 / 2 | One chat line when an attached AI goes; none if none was attached | Met | `loop_attached_ai_gone_tells_the_owner_once`, `loop_never_attached_no_gone_line` in [AiGoneChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/AiGoneChecks.java), [R176] |
| S0.2.4 / 3 | What the owner does to get the loop back is recorded | Met | AG-02 Pass on `86f3a72`, 2026-12-09, in the [gone plan](manualTest_aiLoopGone.md): nothing said, no server restart needed |
| S0.2.5 / 1 | Each event and order is one log line with the contract's fields | Met | unit: [DecisionLogTest](../core/src/test/java/dev/hallonia/spike/core/loop/DecisionLogTest.java), [DecisionLogFileTest](../core/src/test/java/dev/hallonia/spike/core/loop/DecisionLogFileTest.java); `decision_log_request_answered_by_an_order` in [DecisionLogChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/DecisionLogChecks.java), [R176] |
| S0.2.5 / 2 | A script turns a log into the measures | Met | [`decision_log_measures.py`](../spikes/decision_log_measures.py) with [its test](../spikes/test_decision_log_measures.py), a step of [CI][CI] |
| S0.2.5 / 3 | Allowance used is read from the app's display; method written down | Not measured | The method is written and Proposed ([results page](epic-0-evaluation-results.md), "The allowance used"); no reading has been taken: the readings are the hour's (S0.2.7). The token script is [`loop_tokens.py`](../spikes/loop_tokens.py) |
| S0.2.5 / 4 | The log holds no secret and only the player text the contract lists | Met | unit: [DecisionLogTest](../core/src/test/java/dev/hallonia/spike/core/loop/DecisionLogTest.java) tests both halves (its "criterion 4" section, `noLineKindHasAFieldForASecret`); the review the criterion asks for: [the gate reviews](epic-0-gate-reviews.md#s025--4-what-the-decision-log-holds), with one remark (TD-42 in the [known issues](known-issues.md)) |
| S0.2.5 / 5 | Paper internals used (target 0) is counted | Met | 0, by [`paper_internals.py`](../spikes/paper_internals.py) over the production sources, a step of [CI][CI]; count in the [results page](epic-0-evaluation-results.md) |
| S0.2.5 / 6 | Hours to move to the next Minecraft release | Not measured | Minecraft 26.4 came out on 2026-12-08, so the measure applies, but no time was recorded for the move: "Hours: Not measured" in the [results page](epic-0-evaluation-results.md) |
| S0.2.5 / 7 | With the loop off, no decision-log file or folder is made. Superseded 2027-01-01: the log is on in every start | Met | `decision_log_loop_off_makes_no_folder`, since replaced by `decision_log_is_on_without_the_endpoint`, in [DecisionLogChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/DecisionLogChecks.java), [R176] |
| S0.2.5 / 8 | A dropped event has its `event_made` line before its `event_dropped` line | Met | unit: [DecisionLogTest](../core/src/test/java/dev/hallonia/spike/core/loop/DecisionLogTest.java) (`anEventDroppedAsItArrivesHasItsEventMadeLineBeforeItsEventDroppedLine`) |
| S0.2.5 / 9 | Which rows write a `table_row` line is named, and no row writes one a tick | Met | unit: [DecisionLogTest](../core/src/test/java/dev/hallonia/spike/core/loop/DecisionLogTest.java) (`row1…`, `row2…`, `row4…`, `rows3And5And5a…`); `decision_log_row_2_once_for_a_far_owner`, `decision_log_row_4_when_the_next_errand_starts` in [DecisionLogGameChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/DecisionLogGameChecks.java), [R176] |
| S0.2.6 / 1 | A set of owner requests with expected orders | Met | [Evaluation set](epic-0-evaluation-set.md): 20 cases, accepted by the owner (design decision 27); [`test_set.py`](../ai/evaluation/test_set.py) |
| S0.2.6 / 2 | The set is scored on each model; score and model recorded | Met | [Results](epic-0-evaluation-results.md), 2026-12-07: `claude-haiku-5-5` 0.975, 1.00, 1.00; `claude-sonnet-5-5` 1.00 in each of three runs. Scored with tool words version 1; the file is now version 4 and was not scored again |
| S0.2.6 / 3 | The acceptance threshold is set at the gate | Not met | Open by design: set at S0.7.2, from the scores above. No threshold is written here |
| S0.2.6 / 4 | A stand-in endpoint with the four tools, no game | Met | [`standin_endpoint.py`](../ai/evaluation/standin_endpoint.py) with [its test](../ai/evaluation/test_standin_endpoint.py), a step of [CI][CI] |
| S0.2.6 / 5 | A script scores the stand-in's records by the rubric | Met | [`score.py`](../ai/evaluation/score.py) with [its test](../ai/evaluation/test_score.py), a step of [CI][CI] |
| S0.2.7 / 1 | The hour: 60 minutes, no restart, every request answered within 2 minutes | Not measured | No hour has been played: 4 of 4 cases Not run in the [hour plan](manualTest_theHour.md) |
| S0.2.7 / 2 | Every break is recorded with its cause | Not measured | No hour has been played: 4 of 4 cases Not run in the [hour plan](manualTest_theHour.md) |
| S0.2.7 / 3 | The measures of S0.2.5 are recorded for the run | Not measured | No hour has been played: 4 of 4 cases Not run in the [hour plan](manualTest_theHour.md) |
| S0.2.7 / 4 | The owner says whether the companion felt responsive | Not measured | No hour has been played: 4 of 4 cases Not run in the [hour plan](manualTest_theHour.md) |
| S0.2.8 / 1 | The package is one folder holding manifest, tool server entry, one skill, one sub-agent | Met | Listing of [`ai/claude-code`](../ai/claude-code/README.md) on main: `.claude-plugin/plugin.json`, `.mcp.json`, `skills/companion`, `agents/companion-minion.md` |
| S0.2.8 / 2 | Tool server entry: name, address, port setting (default 25580), timeout 90000 | Met | [`.mcp.json`](../ai/claude-code/.mcp.json) and [`plugin.json`](../ai/claude-code/.claude-plugin/plugin.json) read on main |
| S0.2.8 / 3 | The sub-agent pins the cheapest tier and names the model | Met | [`companion-minion.md`](../ai/claude-code/agents/companion-minion.md): `model: claude-haiku-5-5`, `maxTurns: 300`. Its instructions, read on main 2027-01-01 against the design's table under S0.2.8: each of the 12 rows is there ("server busy" to a wait call under `refused`), and nothing decides beyond the listed orders |
| S0.2.8 / 4 | `claude plugin validate` gives no error and no warning on the plugin | Met | [Pull request 68](https://github.com/Tal-Kiraifayi/Project-Hallonia/pull/68) records Claude Code 2.1.335: "Validation passed", no error and no warning on the plugin; only the plugin-directory warnings (icon, privacy address) the criterion allows; [README](../ai/claude-code/README.md), "Checks" |
| S0.2.8 / 5 | Loaded for one run, the package connects to the stand-in and each of the four tools answers | Met | [Pull request 68](https://github.com/Tal-Kiraifayi/Project-Hallonia/pull/68), 2026-12-07, Claude Code 2.1.335: `get_status`, `wait_for_event`, `give_order` and `stop` each answered through the package |
| S0.2.8 / 6 | The README says how to approve the tools once; no prompt appears in the hour | Partly | The README gives the one allow rule ([README](../ai/claude-code/README.md)); that no prompt appears is proven only in the hour (S0.2.7), Not measured |
| S0.2.8 / 7 | The package holds no secret, token or personal data, and writes nothing to settings | Met | Review on main: the folder holds two manifests, one agent file, one skill, one README; CI scans the history for secrets ([workflow](../.github/workflows/checks.yml)) |
| S0.3.1 / 1 | A Codex package exists in the repository | Not met | `ai/` holds only `claude-code` and the shared files |
| S0.3.1 / 2 | Can a Codex sub-agent run on a cheaper model? | Met | [Spike](spike-cheaper-sub-agents.md): yes for the desktop app, CLI and IDE extension, from the vendor's pages; not tried in Codex; two surfaces unsettled |
| S0.3.2 / 1 | The evaluation set is scored on Codex | Not met | No Codex package, so no run |
| S0.3.2 / 2 | The hour is run on Codex | Not met | No Codex package, so no run |
| S0.3.2 / 3 | Each other F0.2 criterion that fails on Codex is recorded | Not met | No Codex package, so no record |
| S0.4.1 / 1 | An unmodded client joins and stays connected after 10 minutes | Not measured | [NeoForge plan](manualTest_neoforgeDemo.md): 44 of 44 cases Not run; the [mod's README](../spikes/body-neoforge/README.md) says nobody has played it |
| S0.4.1 / 2 | A companion appears for its owner when the owner joins | Not measured | [NeoForge plan](manualTest_neoforgeDemo.md): NFD-01 Not run |
| S0.4.1 / 3 | The companion's ID is not a real player's | Met | `session_companions_id_is_not_a_players` in [SessionChecks](../spikes/body-neoforge/src/main/java/dev/hallonia/spike/SessionChecks.java), [R176] (stand-in player, no client) |
| S0.4.1 / 4 | A second player sees the companion, its gear and its movement | Not measured | [NeoForge plan](manualTest_neoforgeDemo.md): no case run; needs two players |
| S0.4.2 / 1 | Each of the 15 proof cases has a result on NeoForge, and meets the pass rule | Not measured | 0 of 15 run. [NeoForge plan](manualTest_neoforgeDemo.md) names a case for each of the 15 under its Paper id; all its 44 cases are Not run. The mod has `/companion follow` and `/companion hold` since [#548][pr548]; their server checks passed in [R176], nobody has played them |
| S0.4.2 / 2 | A check proving the same claim has the same ID as on Paper | Met | Table of ids in the [mod's README](../spikes/body-neoforge/README.md), e.g. `shield_alone_blocks`: "The same id" |
| S0.4.3 / 1 | `eat_bread` and `shield_against_zombie` pass on NeoForge | Met | `eat_bread` in [HungerChecks](../spikes/body-neoforge/src/main/java/dev/hallonia/spike/HungerChecks.java), `shield_against_zombie` in [BareBodyFightChecks](../spikes/body-neoforge/src/main/java/dev/hallonia/spike/BareBodyFightChecks.java); both pass in [R176]: NeoForge 170 of 172, the two misses being the known gaps |
| S0.4.3 / 2 | `shield_alone_blocks` is run on NeoForge and its result recorded | Met | `shield_alone_blocks` in [BareBodyFightChecks](../spikes/body-neoforge/src/main/java/dev/hallonia/spike/BareBodyFightChecks.java); it passes on NeoForge (not in the mod's [expected results](../spikes/body-neoforge/expected-results.tsv)), a known gap on Paper |
| S0.4.3 / 3 | If it passes alone, no rule is built and `shield_rule_blocks` is not applicable; tags agree | Met | [Mod's README](../spikes/body-neoforge/README.md): no rule here; `@platform.neoforge shield-block` in [ShieldArm](../spikes/body-neoforge/src/main/java/dev/hallonia/spike/ShieldArm.java); `platform_notes.py` reports no one-sided topic (run here) |
| S0.4.3 / 4 | Worn armour shows in an unmodded client with the attack-damage attribute set | Not measured | No client has seen it; [NeoForge plan](manualTest_neoforgeDemo.md) Not run |
| S0.4.4 / 1 | The core is a build of its own in `core/`, no game class on its path, both builds include it | Met | [`core/build.gradle.kts`](../core/build.gradle.kts) names only the test library; [pull request 216](https://github.com/Tal-Kiraifayi/Project-Hallonia/pull/216) (core as its own build, both builds include it); [CI][CI] builds it |
| S0.4.4 / 2 | The Paper plugin jar holds the same files as before the change | Met | [pull request 216](https://github.com/Tal-Kiraifayi/Project-Hallonia/pull/216): the jar holds main's classes byte for byte but for the new check's class and the check list; 640 against 639 classes. Every file compared, Tested: [jar comparisons](epic-0-gate-jar-comparisons.md). Nothing gone; one file added, the change's own new check; `Checks.class` and the version stamp in `plugin.yml` differ |
| S0.4.4 / 3 | The Paper `check` runs the core's unit tests exactly once, and a failing core test fails it | Met | The Paper build file makes `check` depend on the core's `check` ([`build.gradle.kts`](../spikes/body-paper/build.gradle.kts)); [pull request 216](https://github.com/Tal-Kiraifayi/Project-Hallonia/pull/216) records the core's tests run once by it, 963 pass. Tested at `99d77034`: the core's tests run once, `check` fails with one core test made to fail, and passes with it put back: [the gate reviews](epic-0-gate-reviews.md#the-paper-check-with-a-failing-core-test) |
| S0.4.4 / 4 | The mod calls `WayFinder.find` in running code; `core_way_finder_finds_a_route` fails without the call | Met | `core_way_finder_finds_a_route` in [CoreRouteCheck](../spikes/body-neoforge/src/main/java/dev/hallonia/spike/CoreRouteCheck.java), [R176]; [pull request 216](https://github.com/Tal-Kiraifayi/Project-Hallonia/pull/216): seen failing without the call ("NO_ROUTE") |
| S0.4.4 / 5 | The NeoForge `build` fails when the core is not inside the mod jar | Met | [pull request 216](https://github.com/Tal-Kiraifayi/Project-Hallonia/pull/216): seen failing with the embedding taken out ("the core is not embedded"), then put back |
| S0.4.4 / 6 | A server started from the built mod jar alone logs the check's line | Met | [pull request 216](https://github.com/Tal-Kiraifayi/Project-Hallonia/pull/216): one start from the built jar, the core loaded from the embedded jar, 36 of 38 AS EXPECTED |
| S0.4.4 / 7 | Before a behaviour is built on NeoForge, its ports are in the core, both adapters implement them, and the rule classes that needed only them move with their unit tests | Partly | Changes with a record read here: [pull request 228](https://github.com/Tal-Kiraifayi/Project-Hallonia/pull/228), [pull request 230](https://github.com/Tal-Kiraifayi/Project-Hallonia/pull/230), [pull request 246](https://github.com/Tal-Kiraifayi/Project-Hallonia/pull/246), [pull request 261](https://github.com/Tal-Kiraifayi/Project-Hallonia/pull/261), with unit tests ([ArrivalTest](../core/src/test/java/dev/hallonia/spike/core/ArrivalTest.java), [ArrivalAskTest](../core/src/test/java/dev/hallonia/spike/core/ArrivalAskTest.java), [SteeringTest](../core/src/test/java/dev/hallonia/spike/core/SteeringTest.java), [WayFinderTest](../core/src/test/java/dev/hallonia/spike/core/WayFinderTest.java)) and independent reviews. Mod adapters [LevelGround](../spikes/body-neoforge/src/main/java/dev/hallonia/spike/LevelGround.java) and [ModOwner](../spikes/body-neoforge/src/main/java/dev/hallonia/spike/ModOwner.java). The review of every move so far: [the gate reviews](epic-0-gate-reviews.md#s044--7-ports-adapters-and-rule-classes). Ports in plain types and the unit tests hold, and section 4 of the [story](shared-core-story.md) lists every port. Missing by the criterion's own words: the lists for steering, doors, the return, the fight, hunger and the pack were written after the changes, not ruled at their reading; and `EatingBody`, `Carried` and `OwnersHands` are implemented on the mod only (TD-44 in the [known issues](known-issues.md)). Issue [#209][i209] still has its Owner and Ground boxes unticked, though the mod answers both |
| S0.4.4 / 8 | No companion rule exists on both sides; a difference is in a tagged adapter | Not met | `platform_notes.py` reports no one-sided topic: 216 topics, 483 notes (run here; a step of [CI][CI]); [pull request 228](https://github.com/Tal-Kiraifayi/Project-Hallonia/pull/228), [pull request 230](https://github.com/Tal-Kiraifayi/Project-Hallonia/pull/230) and [pull request 246](https://github.com/Tal-Kiraifayi/Project-Hallonia/pull/246) each record it. The review finds 21 things written on both sides, 11 of them companion rules and 5 in part: [the gate reviews](epic-0-gate-reviews.md#s044--8-rules-found-on-both-sides) (TD-43 in the [known issues](known-issues.md)) |
| S0.4.4 / 9 | Five full runs on each platform AS EXPECTED at each change, and the played case recorded for each group moved | Partly | Five of five on both platforms, [R176] and in [pull request 216](https://github.com/Tal-Kiraifayi/Project-Hallonia/pull/216). The runs of the changes between them were not read for this page. Played after the moves: MOV-01 and CMB-03 are Pass on `5f74cac9`, 2027-01-01; not played: SES-01 is not Pass after the moves ([body plan](manualTest_companionBody.md)), so the criterion stays Partly |
| S0.4.4 / 10 | Nothing on the list of section 6 has changed | Partly | The jar's files are compared for the first change and 23 later ones, 19 of them changes of the core, every difference named, Tested: [jar comparisons](epic-0-gate-jar-comparisons.md); [pull request 228](https://github.com/Tal-Kiraifayi/Project-Hallonia/pull/228) recorded its own. The review: [the gate reviews](epic-0-gate-reviews.md#s044--10-what-was-to-stay-as-it-is). Missing: a recorded question before pull request 246 changed what the mod's `runServer` does, and the comparison for 58 of the 78 later changes of the core, [listed](epic-0-gate-jar-comparisons.md#which-changes-of-the-core-are-compared), and for [pull request 240](https://github.com/Tal-Kiraifayi/Project-Hallonia/pull/240), a change of checks (TD-44 in the [known issues](known-issues.md)) |
| S0.4.4 / 11 | The wrappers name one Gradle version and the builds one Java version; CI fails when they differ | Met | [`build_versions.py`](../spikes/build_versions.py) with [its test](../spikes/test_build_versions.py), steps of [CI][CI]; [pull request 216](https://github.com/Tal-Kiraifayi/Project-Hallonia/pull/216): seen failing on each made-up difference in its six places |
| S0.5.1 / 1 | Each of the 15 proof cases has a result on Paper that meets the pass rule | Not met | [body plan](manualTest_companionBody.md): of the 11 cases that must pass, 10 are Pass, played 2027-01-01 by an AI agent at the screen: 8 on `5f74cac9` (MOV-01, MOV-02, MOV-06, MOV-09, MOV-19, CMB-02, CMB-03, CMB-04) and 2 replayed on `8e0936f4` (MOV-05, HAL-DEF-44 confirmed mended; CMB-05, shield off: pushed 1.989 blocks, red flash seen). MOV-03 is Not run (the owner's case), so the pass rule is not met. Of the other four, SES-01 is Pass on `1e04297` and APP-01, APP-03 and PCK-02 on `b2de009`, carried forward, not replayed |
| S0.5.2 / 1 | Smoothness (MOV-03) judged by eyes or a recording | Not measured | MOV-03 Not run in the [body plan](manualTest_companionBody.md): it is the owner's case; on `5f74cac9` an AI agent took position data only (largest step 0.216 blocks a tick, no stall), which cannot settle how it looks in a client |
| S0.5.3 / 1 | A second player sees the companion, its gear and its movement | Not measured | APP-05 Not run in the [body plan](manualTest_companionBody.md) |
| S0.5.4 / 1 | Tick time with 200 mobs, with and without the rule, each platform | Met | Recorded on each platform, with the rule and without, Tested: [run 53116736503][R177] on `f84c07d1`, 6 of 6 jobs each, judged valid (see the [results page](epic-0-server-cost-and-mobs-results.md#result)). Paper: mean 3.0303 and 1.8772 ms, 95th percentile 4.1041 and 2.4282 ms; NeoForge: mean 3.9953 and 2.2299 ms, 95th percentile 6.4920 and 3.2573 ms (with the rule, then without). Zombie, one companion, GitHub's machines; the two platforms' clocks hold different things. It sets no pass line, as the criterion says: a threshold is for the gate (S0.7.2), and what the figures mean for a played server is not shown. Issue [#177][i177] |
| S0.5.5 / 1 | The eight special mobs are named as working or a gap, per platform; the phantom is checked under open sky | Met | [Results page](epic-0-server-cost-and-mobs-results.md). Paper: all eight named (five working, hoglin, breeze and creaking gaps; phantom by `phantom_hunt_goal` in [TargetingChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/TargetingChecks.java)). NeoForge: all eight named (six working, breeze and creaking gaps), the phantom by the same id under open sky, Tested in [run 53109939145][R553], 5 of 5 |
| S0.5.6 / 1 | The ice case is written into the body plan; each spike-1 clause names its case | Met | MOV-19 and "What the proof cases show of spike 1" in the [body plan](manualTest_companionBody.md) |
| S0.5.7 / 1 | Issues 42 to 47 are each marked against the 15 cases | Met | "Issues 42 to 47, issue 557 and the proof cases" in the [body plan](manualTest_companionBody.md): none of the six stops a case |
| S0.6.1 / 1 | The allowance per hour with one companion is recorded for each app | Not measured | Needs the hour (S0.2.7) and, for Codex, its package (S0.3.2); neither exists |
| S0.7.1 / 1 | One results document: each criterion with its result and evidence, and the measured baseline | Partly | This page has every criterion of S0.2 to S0.7 and its result; S0.1 is not on it (it has its own [document](epic-0-prior-art-and-outside-rules.md)); the baseline is mostly Not measured |
| S0.7.2 / 1 | Thresholds are proposed from the baseline | Not met | Proposed at the gate from the baseline; none is written here |
| S0.7.3 / 1 | One final commit: every unit test and server check passes together, and the hour is run again | Not met | Not run: no final commit is named and the hour has not been played |
| S0.7.4 / 1 | The bug bash, run with Codex; each finding marked blocks or does not block | Not met | Not run; depends on the Codex package (S0.3.1) |
| S0.7.5 / 1 | For each proof the owner says go, improve or stop | Not met | Not made; the design has the owner's call after the results |

## Who can close each open line

Open means anything not Met. Each line appears under the one who can close it; a few need more than one.

| Who | Lines | What it takes |
|---|---|---|
| The owner, on the hour | S0.2.5 / 3, S0.2.7 / 1 to 4, S0.2.8 / 6, S0.6.1 | The design has the owner play the hour in their own client and app, and say in their own words whether it felt responsive. Who plays is not decided here |
| The owner, at the gate | S0.5.2, S0.7.5; S0.2.6 / 3 and S0.7.2 to confirm | The design marks S0.5.2 and S0.7.5 as human in the loop: eyes or a recording, and a go, improve or stop |
| An agent at a screen | S0.2.4 / 1, S0.4.1 / 1 and 2, S0.4.4 / 9, S0.4.2 / 1, S0.4.3 / 4, S0.5.1 | Drives a client on a test server in a copy of a played world and records each case in its plan. The walking cases need a key held; a run on 2026-12-30 could not hold one (NS-06, [normal-start plan](manualTest_normalStart.md)); that another tool can is a Hypothesis |
| A server run | S0.7.3 (its checks) | Started on GitHub's machines, not by CI. S0.5.4 ([#177][i177]) is Met: counted in [run 53116736503][R177] (code from [pull request 552][pr552]) |
| Two players | S0.4.1 / 4, S0.5.3 | A second client; [decision record 8](decisions/0008-app-05-may-be-played-on-a-new-world.md) lets APP-05 be played on a new world |
| Nothing yet | S0.4.4 / 10 (the missing jar comparisons, or the owner's word on which changes are meant; and their word on `runServer`), 7 (a ruling on the lists written afterwards, and on three ports with one adapter) and 8 (rules to move, or the owner's word on which may stay), by [the gate reviews](epic-0-gate-reviews.md); S0.3.1 / 1, S0.3.2, S0.7.4; S0.2.5 / 6; S0.7.1 (this page: the baseline waits on the lines above) | The Codex package and its runs do not exist; S0.2.5 / 6 cannot be recovered, as no time was recorded, and waits for the next release |

## Links

[R176]: https://github.com/Tal-Kiraifayi/Project-Hallonia/actions/runs/53103259403
[R553]: https://github.com/Tal-Kiraifayi/Project-Hallonia/actions/runs/53109939145
[CI]: https://github.com/Tal-Kiraifayi/Project-Hallonia/actions/runs/53106246891
[pr548]: https://github.com/Tal-Kiraifayi/Project-Hallonia/pull/548
[i177]: https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/177
[pr552]: https://github.com/Tal-Kiraifayi/Project-Hallonia/pull/552
[R177]: https://github.com/Tal-Kiraifayi/Project-Hallonia/actions/runs/53116736503
[i209]: https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/209

