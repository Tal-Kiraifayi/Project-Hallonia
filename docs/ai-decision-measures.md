# AI decision measures

What each measure of the [AI decision design](ai-decision-design.md) means, how it is worked out, from which fields, and
what it can and cannot show. For issue [#21](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/21).

Status: **Proposed**, 2027-01-01, until the owner confirms the definitions. **No value has been measured**: the baseline
waits for the played hour (story S0.2.7, [the hour plan](manualTest_theHour.md)).

- **Extends, does not repeat.** "Hour of play", "decision" and "completed goal" (N12) are the loop contract's
  ([section 10](epic-0-loop-contract.md#10-the-measures)); its words rule. The method for reading tokens is the
  [results page](epic-0-evaluation-results.md)'s, "The allowance used", step 4.
- **Evidence.** What the log and the scripts write is read from the code at commit `8133743c`; file and line numbers are
  of that commit. The forms are Tested by the unit tests `DecisionLogTest`, `test_decision_log_measures.py` and
  `test_loop_tokens.py`. Every expected size of a number below is a Hypothesis.

## 1. The four measures

Goal, in the form of Goal-Question-Metric: *analyse* the decisions of one companion's AI loop, *to* move them to the
cheapest tier that makes them correctly, *from the viewpoint of* the owner, who pays for the AI and plays beside it.

| Measure | Question it answers | Formula | What is changed when it moves |
|---|---|---|---|
| Shift-left rate | Of the situations the game raised, what share did the table settle without asking the AI? | `T / (T + E)` | Flat over builds: the most frequent escalation with one usual answer becomes a candidate table row (design, section 3) |
| Escalation rate | How often in an hour of play does the table hand a situation to the AI? | `E / H` | Up after a change: that build's new escalations are looked at as a problem. Down: the new row is kept |
| Tokens per completed goal | What does one finished job cost? | `K / G`, for each of four kinds of token | Up: the loop's model, its instructions, the snapshot's size or the wait timer are looked at, before more sessions are offered |
| Override rate | How often does the owner undo what was decided? | `O / D`, for the table and for the AI apart | Up for a table row: the row is withdrawn to escalation (design, section 3, "Retire"). Up for the AI: the failing requests go into the evaluation set |

The override rate is the fourth, because the design already names it ([section 5](ai-decision-design.md#5-maturity),
level 3: "escalation rate, override rate, evaluation score and token cost") and gives it no definition. The evaluation
score is defined (contract, section 9) and measured ([results](epic-0-evaluation-results.md)); it is not defined again.

**Per build:** add up the numerators and the denominators of all the build's runs and divide once. Never average the
runs' rates: a short run would weigh as much as a long one.

## 2. What is counted

**The run.** All four are read over the same lines: from one `attached` line to the first `gone` after it, both
included, as `loop_tokens.py` cuts it (`lines_of_the_run`, `spikes/loop_tokens.py:300`). Table rows also decide while no
AI is attached; those are outside the run, since nothing could be escalated to an AI then. A log with no `gone` line
gives no token figure; the other three then end at the log's last line, and the result says so.

- **Hours of play can end before the run does:** `H` also stops at a `companion_ended` line, and goes on at the next
  `companion_made` while the AI is still attached (contract, section 10).
- **One `attached` line only:** `loop_tokens.py` gives no figure for a log with more than one, so the log is cut to the
  one run first.
- **Nothing to divide by:** where `T + E`, `H`, `G` or `D` is 0, that measure is recorded as not measurable, with no
  figure, never as 0.

| Letter | Counted | Exact rule on the log's lines |
|---|---|---|
| `T` | Situations the table settled | `table_row` lines whose `row` is `"2"` (job set aside for a far owner) or `"4"` (next errand started) |
| `E` | Escalations | `event_made` lines whose `tier` is `1`: `goal_finished`, `timer`, `no_row_matches` |
| `H` | Hours of play | The contract's: attached time while the companion exists |
| `K` | Tokens of one kind | The loop's own replies in the run, each once: input, output, cache written, cache read |
| `G` | Completed goals | `event_made` lines with `kind` `goal_finished`, `reason_code` `count_reached` and `errand` `gather wood` or `gather crops` (N12) |
| `D` table | Table decisions that could be undone | The same lines as `T` |
| `D` AI | AI orders that changed what the companion does | `order_received` lines whose `outcome` raises the version: `done`, `started`, `starts_after_unit`, `resumed`, `busy`, `waiting_out_of_range` |
| `O` | Overrides | `order_typed` lines that are the next order after a line of `D`, for the same companion, at most 60 seconds later. Each typed order counts once for the table and once for the AI at most, against the latest line of `D` before it |

**What counts as what:**

- **A decision** is the contract's: one `order_received` line, refusals and `NO_CHANGE` included. It is the measure
  "decisions per hour", and is the denominator of none of the four: a refused order would make a rate look better.
- **An escalation** is the table handing a situation over, whatever becomes of it. The log cannot say whether tier 2 or
  tier 3 answered (contract, section 5, "Tiers"), so the issue's "tier 3 escalations" is counted as "to the AI".
- **Not an escalation:** a `request` (tier `owner`: the owner asked, the table did not hand it over) and a `returned`
  event (tier `0`: the game's own notice).
- **Carved out of the shift-left rate:** requests and `returned` events, for the reason above; row `"1"`, which fits in
  an order somebody else decided, so each AI order would add a table decision; and row `"14"`, `ask_owner`, which asks
  the owner and settles nothing. Each is reported beside the rate as a count.
- **A completed goal** is N12's. A job stopped early, set aside, or replaced is not one; nor is a craft or a smelt.
- **Overtaken:** an escalation dropped because a newer order came (`event_dropped`, `why` `ai_order` or `typed_order`).
- **Lost:** one dropped for another reason (`queue_full`, `ai_gone`, `companion_ended`).
- **Unanswered:** one with an `event_sent` line and no `order_received`. Overtaken, lost and unanswered escalations stay
  in `E`, because the table did not settle them, and their counts are given beside it.
- **The next order** after a line is the first `order_typed`, or `order_received` whose `outcome` raises the version,
  that comes later in the log. A table row is no order itself, so for a row it is the first such line after the row; a
  second row in between does not end the search, and the typed order then counts against that later row only.
- **An `order_typed` line with `times`** stands for that many typed orders, of which it is the newest: the log writes 10
  a minute of the words that give no job ([LIM-36](known-issues.md)). It counts once in `O`, as the orders it stands for
  came one after another with no line of `D` of that companion between them, and only the first after a decision counts.
  A count of typed orders adds `times`, or 1 without it; `decision_log_measures.py` counts lines.
- **A `table_row` line of row 1 with `times`** stands for that many refused orders in the same way: a count of refusals
  adds `times`, or 1 without it.
- **A merged timer** writes no line (contract, section 5), so it is in no count.

## 3. Where each field comes from

The decision log is `decision-log/<yyyy-mm-dd>.jsonl`. Every line has `t`, `line`, `companion` and `tier`
(`LogLine.java:69`). Java files are in `core/src/main/java/dev/hallonia/spike/core/loop/`.

| For | Line | Fields read | Written at | Read by |
|---|---|---|---|---|
| The run, `H` | `attached`, `gone` | `t`, `companion` | `DecisionLines.java:73`, `:78` | `runs_and_stretches`, `decision_log_measures.py:208` |
| `H` | `companion_made`, `companion_ended` | `t`, `companion`, `why` | `DecisionLines.java:59`, `:63` | The same |
| `T`, `D` table | `table_row` | `row`, `decision` | `DecisionLines.java:197`; which rows: `TableRow.java:46` | By hand (gap 5) |
| `E` | `event_made` | `tier`, `kind`, `event_id` | `DecisionLines.java:92` (the tier: `:99`) | `measures`, `decision_log_measures.py:398` |
| `G` | `event_made` | `kind`, `errand`, `reason_code` | `EventDetail.java:50` | `goals_reached`, `decision_log_measures.py:438`; the errands, `:108` |
| `D` AI, the usual answer | `order_received` | `event_id`, `word`, `outcome` | `DecisionLines.java:141`; which outcomes: `Outcome.java:72` | By hand (gap 5) |
| `O` | `order_typed` | `t`, `word`, `companion`; `times` for a count of orders | `DecisionLines.java:184` | By hand (gap 5) |
| Overtaken, lost | `event_dropped` | `event_id`, `why` | `DecisionLines.java:126` | By hand |
| Unanswered | `event_sent` | `event_id` | `DecisionLines.java:111` | By hand |

An `event_id` starts again after a server restart, so lines are matched by it inside one run only.

`K` is not in the decision log. `loop_tokens.py` reads it from the AI app's own session records, which are the app's
form, not ours, and not documented by its maker:

| Printed as | Field of `message.usage` | OpenTelemetry's name |
|---|---|---|
| input | `input_tokens` | Part of `gen_ai.usage.input_tokens` (see below) |
| output | `output_tokens` | `gen_ai.usage.output_tokens` |
| cache written | `cache_creation_input_tokens` | `gen_ai.usage.cache_write.input_tokens` |
| cache read | `cache_read_input_tokens` | `gen_ai.usage.cache_read.input_tokens` |

(`loop_tokens.py:78`.) A reply is the loop's by `attributionAgent`, and is counted once by `message.id` (`:340`,
`:410`). **The trap in the names:** OpenTelemetry's input total should include the two cache counts; our "input"
leaves them out. To compare with a tool that follows OpenTelemetry, add our input, cache written and cache read.

## 4. Each measure: reading it, and how it misleads

**Nothing here is a target.** A measure that becomes a target stops measuring (Goodhart's law), so each is read with its
counter-measure, and a change counts as an improvement only when the counter-measure did not get worse.

### Shift-left rate

- **It is a floor.** Rows 3, 5 and 5a settle situations and write no line (`TableRow.java`, its table), so the table
  does more than `T` shows. What tier 0 decides each tick is in no line at all.
- **Misleads when** a row that used to be silent starts to write lines: the rate rises and no AI call is saved. Or
  when a situation is settled wrongly, which looks as good as settled rightly.
- **Read beside it:** the escalation rate, which must fall when the gain is real, and the table's override rate.
- **Not the script's "Lines by tier".** That is a share of lines. It counts an escalation as a tier 1 line, so it rises
  when the table escalates more. It stays useful as a picture of the log, not as the shift-left rate.

### Escalation rate

- **Misleads when** the pace of play differs: an owner who gives more jobs ends more jobs. Or when the nudge interval
  (`ai-loop.nudge-minutes`, 5) is changed: each delivered event starts it again, so a busy hour has few timers and a
  quiet one up to 12. It can also fall because escalations are lost or because the table answers what it should not.
- **Read beside it:** `E` by kind; the requests per hour; the overtaken, lost and unanswered counts; the override rate.
- **The usual answer.** For each kind of escalation: the commonest `word` among the first `order_received` for each
  event, and its share of them. A share near 1 is the sign section 3 of the design looks for: a question with one answer
  needs no model. Expected near 1 today for all kinds (Hypothesis), because the package tells the loop to answer every
  event that is no request with `NO_CHANGE` ([the agent](../ai/claude-code/agents/companion-minion.md), step 2).

### Tokens per completed goal

- **All the run's tokens are in it,** those of waiting, of `NO_CHANGE` and of jobs that failed included. That is the
  point of cost per successful task. Starting the loop is printed beside it and never added.
- **Four numbers, never one sum:** a token read from the cache and one put out do not cost the same. If one falls and
  another rises, the change is recorded as mixed, not as a saving.
- **Misleads when** the owner asks for more or smaller jobs. The loop calls about 140 to 160 tools an hour however
  little it is asked ([the package's README](../ai/claude-code/README.md)), so the figure falls with more goals in the
  hour, and ten gathers of one log look ten times better than one gather of ten. Also when goals are missed (gap 1) or
  were typed by the owner (gap 2).
- **Read beside it:** the loop's tokens per hour of play; completed goals over gathers taken on; the counts asked for
  (`count` of the `gather` orders, 8 when `null`); the model; the evaluation score, so that a cheaper model that
  chooses worse is not a saving.

### Override rate

- **It is an inference.** No line says "this undoes that". An owner who types a new order within 60 seconds may simply
  want something new. That 60 seconds tells the two apart is a Hypothesis; the plan has a request every 2 to 3 minutes,
  so a correction should come before the next one.
- **Misses** the owner who asks again in words (`/companion ask`) instead of typing an order, and the one who puts up
  with a wrong order. Telling a second request from a correction needs its words, which stay out of the results.
- **Read beside it:** the owner's own words on the hour, and the evaluation score. In the hour the owner can be asked
  about each override found; that is the check of the 60 seconds.

## 5. What one hour can and cannot show

The unit of observation is one situation for the shift-left rate, one hour of play for the escalation rate, one **run**
for tokens per completed goal (the script gives a run's totals, never a goal's own), and one decision for the override
rate. The design expects 20 to 30 requests in the hour; about 10 situations are assumed below (Hypothesis).

| Measure | Interval, at 95% | One hour shows, for example |
|---|---|---|
| Shift-left rate | Wilson score interval | 4 of 10: between 0.17 and 0.69 |
| Escalation rate | Exact Poisson interval on `E`, divided by `H` | 10 in an hour: between 4.8 and 18.4 |
| Tokens per completed goal | 1 run: none, the value alone. 2 to 9 runs: every value and the range. From 10 runs: percentile bootstrap, whole runs drawn again, `K` and `G` added up each time | One value with no interval |
| Override rate | Wilson score interval | 0 of 10: between 0 and 0.28, so "none seen" is not "none" |

**One hour can show** that every field is there and the sums can be made; the order of size; each escalation's kind and
usual answer; and a first baseline. **It cannot show** that one build is better than another, a trend, or a saving.

**The smallest run that could show a change.** For each of two builds, two-sided 5%, power 80%:

| Measure | Change to be seen | Needed for each build |
|---|---|---|
| Shift-left rate | 0.40 to 0.60 | 97 situations, about 10 hours at 10 an hour |
| Shift-left rate | 0.40 to 0.80 | 23 situations, about 2.5 hours |
| Escalation rate | 10 to 5 an hour | 5 hours |
| Escalation rate | 10 to 7 an hour | 15 hours |
| Tokens per completed goal | Half | 9 runs, if runs vary by half their mean; 3 if by 30% |
| Tokens per completed goal | 30% less | 31 runs, if runs vary by half their mean; 12 if by 30% |
| Override rate | 0.10 to 0.30 | 62 decisions |

The sizes are the usual normal approximations, with `z = 1.96 + 0.84` and `p` the mean of the two shares:

- shares: `(1.96 √(2p(1−p)) + 0.84 √(p₁(1−p₁) + p₂(1−p₂)))² / (p₁−p₂)²` situations;
- rates: `z² (r₁+r₂) / (r₁−r₂)²` hours;
- tokens: `2 z² v² / ln(ratio)²` runs, with `v` the spread between runs over their mean, which nobody has
  measured yet.

**These sizes are the least, not enough for certain.** They take each situation as independent; in one play session
they come in bursts, and one owner's hour is not another's. A longer run with one owner says nothing about a second.

## 6. Worked example: every number here is made up

A run of 1.1 hours: 24 requests, 5 table decisions (row 2 twice, row 4 three times), 7 escalations (6 `goal_finished`,
1 `timer`), one of them overtaken, and the other 6 all answered `NO_CHANGE`. Four of the six jobs reached their count.
18 AI orders changed something, and the owner typed a new order 20 seconds after one of them.

| Measure | Worked out | Interval |
|---|---|---|
| Shift-left rate | 5 / (5 + 7) = 0.42 | 0.19 to 0.68 |
| Escalation rate | 7 / 1.1 = 6.4 an hour | 2.6 to 13.1 |
| Usual answer | `NO_CHANGE`, 6 of 6 | 0.61 to 1 |
| Tokens per completed goal | input 6,000 / 4 = 1,500; output 18,000 / 4 = 4,500; cache written 90,000 / 4 = 22,500; cache read 2,400,000 / 4 = 600,000 | None: one run |
| Override rate, AI | 1 / 18 = 0.06 | 0.01 to 0.26 |
| Override rate, table | 0 / 5 = 0 | 0 to 0.43 |

What would follow: escalations that are always answered `NO_CHANGE` are put to the owner as a candidate row. Nothing
would follow from 0.42 itself. A made-up log with these counts was run through `decision_log_measures.py`, which gave
the same hours, escalations and completed goals; the token numbers were not run through a script.

## 7. The baseline

**None yet.** No hour has been played (gate page, [S0.2.7](epic-0-gate-results.md)), so no log of play with an AI exists
to read. The server checks write decision logs, but their requests are scripted and no AI answers: they test the form
and are never a baseline.

It is recorded from the hour's kept cut copy, with its counts, intervals and the numbers read beside it, in the page the
hour plan names for its results. It carries the commit, the app, the model, the nudge interval and the spread of counts
asked for, because a later build is comparable only if those are the same. Thresholds wait for story S0.7.2.

## 8. Gaps: what is not written today

No code is changed by this page. Each row gives the smallest change that would close it.

| # | Gap | What it does to the measures | Smallest change |
|---|---|---|---|
| 1 | A job that reaches its count while another waits writes no `goal_finished` line: the table starts the next one (row 4) or the backlog (rows 5, 5a) (`spikes/body-paper/…/workload/Workload.java:537`) | `G` is too low, so tokens per completed goal is too high, most of all for an owner who queues jobs | A line kind `errand_ended` (tier 0), one each time an errand ends by its own tick, with `errand` and `reason_code`. The contract, the script's field list and N12's source change in the same commit, as the script stops at a line kind it does not know |
| 2 | No line says who ordered the job that ended | A gather the owner typed counts as a goal the AI's tokens paid for | `ordered_by` (`ai` or `owner`) on the line of gap 1. Until then: note whether the run has an `order_typed` with `word` `gather`, and if so that `G` may be too high |
| 3 | No line names the build or the settings | "Per build" rests on a hand record | `build` and `nudge_minutes` on the `attached` line. The plugin knows its version (`spikes/body-paper/…/AiLoop.java:154`); the script accepts fields it does not know |
| 4 | Rows 3, 5 and 5a write no line | `T` is a floor | A `table_row` line where the idle tick takes up a waiting job (row 5), at most one for each job. Rows 3 and 5a: none, for the reasons in `TableRow.java` |
| 5 | The script does not print the shift-left rate, the usual answer, the override rate or any interval | They are counted by hand | Three counts and the two intervals in `decision_log_measures.py`, each with a test |
| 6 | Tier 2 and tier 3 cannot be told apart | "Tier 3 escalations" cannot be counted | None now: one sub-agent answers everything. To be looked at when a second model does |
| 7 | Nothing links an override to what it undid | The 60 seconds are a guess | None until the hour shows whether the guess holds |

**The order matters.** Closing gap 1 changes what `G` counts, so a baseline taken before it cannot be compared with one
after. Gaps 1 to 3 are best closed before the hour; if the hour comes first, its tokens per completed goal is recorded
with "goals may be missed".

## 9. Standards alignment

| Element | Standard and term | Disposition | Reason |
|---|---|---|---|
| Measure from a goal and a question, never from the data at hand | [Goal-Question-Metric](https://www.cs.umd.edu/~mvz/handouts/gqm.pdf) (Basili, Caldiera, Rombach) | Adopt | Sections 1 and 4 |
| Measures serve decisions and improvement | ITIL 4, measurement and reporting practice | Adopt | The last column of section 1. The practice guide itself was not read; its purpose is known from secondary sources |
| Shift-left rate | HDI, [Net First Level Resolution](https://www.thinkhdi.com/library/supportworld/2017/metric-of-month-first-level-resolution-rate): resolved at level 1 over what could be resolved there, less carve-outs | Adapt | Level 1 is the table; the situations are the game's, not tickets; the carve-outs are in section 2. "Shift-left" is the design's word for moving this rate |
| Escalation rate | ITIL functional escalation, as an event rate | Adapt | Help-desk usage divides by tickets handled. That would be 1 less the shift-left rate and say nothing new, and the Epic 0 design (S0.2.5, criterion 2) already asks for escalations per hour |
| Tokens per completed goal | "Cost per successful task", Microsoft's [operational standards for AI agents](https://learn.microsoft.com/azure/cloud-adoption-framework/ai-agents/operational-standards), section 6 | Adapt | In tokens, as the owner's plan is not billed by token. The source calls it useful "when outcomes are comparable", hence the counts asked for beside it |
| Kinds of token | OpenTelemetry [GenAI conventions](https://github.com/open-telemetry/semantic-conventions-genai) (status Development) | Adapt | The four kinds map to its names. The names in our output stay the app's, and input leaves the cache out (section 3) |
| Override rate | No standard definition found in the sources above; the term is the design's own | Bespoke, recorded | Section 2; to be revisited after the hour |
| Interval for a share | [Wilson score interval, NIST handbook 7.2.4.1](https://www.itl.nist.gov/div898/handbook/prc/section2/prc241.htm) | Adopt | For very small counts the handbook prefers an exact binomial interval; Wilson is kept so that one method serves every size |
| Interval for a rate; for a ratio of totals | Exact Poisson interval (Garwood, 1936); percentile bootstrap (Efron, 1979) | Adopt | Textbook methods, named from general knowledge; the papers were not read for this page |

## 10. For the owner

To confirm, all Proposed: the four definitions; that the owner's own requests stay out of the shift-left rate; the 60
seconds of an override; and whether gaps 1 to 3 are closed before the hour.
