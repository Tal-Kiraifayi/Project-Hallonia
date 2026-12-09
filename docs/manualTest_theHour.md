# Manual test plan: the hour

What a person does, and what is read afterwards, for story S0.2.7 of the [Epic 0 design](epic-0-proof-of-direction.md): "The pass line of spike 8: a Claude Code sub-agent keeps the wait, decide, order loop going for an hour, with decisions per hour and allowance used recorded."

Status: **Proposed**. The rules of the pass line are the design's (S0.2.7 criterion 1; open points h and h2) and the loop contract's (sections 4, 5, 6, 8 and 10). Everything else here is design detail the owner has not been shown.

- **Covers:** one played hour: the owner plays 60 minutes with one companion on the test server, making a request every 2 to 3 minutes, with their own Claude Code running the loop; the reading of the decision log afterwards: the pass line, every break with its cause, the measures of S0.2.5, and the owner's words on whether the companion felt responsive.
- **Test rig:** the Paper body spike in demo mode on the test server, on a copy of a played world made that day ([how to run it](../spikes/body-paper/README.md#visual-demo)), with an unmodded client. The companion is called "Ranger". The endpoint's port is the server's `ai-loop.port`, 25580 unless the server's log says otherwise; `ai-loop.gone-after-seconds` is left at its default, 120.
- **Caller:** the owner's own Claude Code, interactive, with the package [`ai/claude-code`](../ai/claude-code/README.md) loaded from the repository for that session, at the commit of `main` the test server runs. This is the first interactive use of the loop (contract, section 7, "The trial"), so what the headless trial could not show is written down as seen.
- **Who:** the owner plays, in their own game client and their own Claude Code session. Nobody else plays and nobody else is online. "A tester" prepares the check before the hour and keeps the files after it; a tester does not attach the app, type a request for the owner, or play.
- **Does not cover:** the evaluation of the AI's choices (S0.2.6); the cases of [`manualTest_aiLoopOrders.md`](manualTest_aiLoopOrders.md) are not staged here (see "The cases of the orders plan"); whether Epic 0's direction is proven, which is the gate's question (S0.7.5), not this plan's.
- **No game code changes** in this story. A defect the hour finds gets its own row in [`known-issues.md`](known-issues.md); it is not mended here.
- **Naming:** `docs/manualTest_<testname>.md`; this one is `theHour`. The results go in `docs/epic-0-hour-results.md`.

## Read this first: what ends the loop

During the hour, do none of these:

| Do not | Why |
|---|---|
| Log out of the game | The owner leaving ends the companion for the loop (contract, section 6: when a companion ends, an open wait call answers `session_ended`). The sub-agent stops on `session_ended`, and you have to start the loop again. That is a restart, and the hour fails (contract, section 10). |
| Type `/companion fresh` | It ends the companion and makes a new one, with the same effect. |
| Stop the server | The loop ends with it. Nothing is written to the log when the loop starts, so a server stopped and started shows only by signs. If it happens, write the time in the hand record. |
| Let a second player join | With the `owner` setting empty, every call answers `more_than_one_companion` while two players are on (contract, N2). Nobody else joins. |
| Close the app, or the terminal it runs in | Closing the app stops the loop. |
| Start the skill a second time | Starting the loop again is a restart. |

The companion dying is not an end. They come back and the loop goes on.

Log out, stop the loop and stop the server only after the end of the hour, as "The end" says.

## Expected values

From the design and the loop contract:

- **The pass line** (design, S0.2.7 criterion 1, open points h and h2; contract, section 10): the hour passes when the owner did not restart the loop and every request was answered within 2 minutes. "Answered" means an `order_received` line for that request's `event_id`, within 120 seconds of the request's `made_at`, whatever its outcome: `NO_CHANGE` and refusals are answers.
- **The wait:** the AI's wait call lasts up to 45 seconds (contract, section 8), so a request is delivered within about 45 seconds of being typed at the latest.
- **The game's own "gone":** the game says the AI has gone when no wait call is open and none has arrived for 120 seconds, or when the AI calls `stop` (contract, section 4). The owner is then told once, in chat: "Ranger's AI has gone. They keep their last order." (contract, W2; the design, decisions 19 and 46). In the hour that is a break and a restart (see "Reading the log").
- **A request typed with no AI attached** gets "No AI is attached to Ranger." (contract, W1). Seeing it in the hour means the AI is not attached.
- **A request answered `NO_CHANGE`:** the owner is told one line, "Ranger heard you and carries on as before." (contract, N14). Other orders say nothing at the moment a request is typed; the first sign is the companion acting, or the line the order's outcome gives (contract, section 3).
- **One start of the loop lasts the hour.** The sub-agent ends after 300 turns, about 1.9 to 2.1 hours at the hour's pace (the package's README, "How long one start lasts"). When it ends by itself, the app says so in one line.
- **The companion at login:** the companion appears within 16 blocks of the owner when the owner joins. A companion left more than 16 blocks away, or for 30 minutes or more, appears beside the owner at the next join, not where they stood.

## Where it stands

| Result | Cases |
|---|---|
| Not run | 4 |
| **Total** | **4** |

## The day before and the day of: what a tester prepares

Steps 1 to 3 are the tester's, on the day, before the owner starts the app. Tick each line with what was seen. If any line cannot be ticked, the hour is not started: the reason is written down and reported.

**Rehearsal (the owner's "A", 2026-12-08).** The owner allowed a tester to attach the package to the test server for two uses: the manual case of the app closed mid-play, and one short rehearsal of this plan, on the build the test server runs. The conditions: the package loaded from the repository for one run, on the cheapest model tier, a few minutes; the tester writes nothing to anyone's settings; if the app asks to approve a tool, the tester stops and reports; each use is recorded (who, when, how long, which commit, the app's own cost figure). The rehearsal proves the set-up, never the pass line. Any other attaching of an AI app to the test server needs the owner's word.

| # | Check | How, and what should be seen | Seen |
|---|---|---|---|
| 1 | The test server runs `main` at the commit named for the hour, on a copy of a played world made that day | The server's log has the line `SPIKE\|build\|0.0.1+<commit>` at its start, and the commit is the one named. Write the commit | |
| 2 | The loop is on | The server's log has `SPIKE\|ai-loop\|listening\|127.0.0.1:<port>`. The port is read from this line, never from the settings file. It is the package's port, 25580 unless the package's `port` setting was changed to match | |
| 3 | One player online at the start: the owner. One companion | The server's player list shows one name. Nobody else is to join. The owner joins, and the companion stands within 16 blocks of them | |
| 4 | The decision log is being written | In the server folder, `plugins/HalloniaBodySpike/decision-log/<yyyy-mm-dd>.jsonl` holds a `companion_made` line with `why` `joined` for the owner's join. Write the UTC date. An hour that crosses 00:00 UTC makes two files; both are kept | |
| 5 | No loop is attached from an earlier try | The last `attached` line in the day's file has a `gone` line after it, or there is no `attached` line. If one is open, the owner stops that loop and the tester waits for the game's "gone" line, so the hour's log begins with a clean `attached` | |
| 6 | The measures' script runs clean on the log as it stands | From the repository's root: `python spikes/decision_log_measures.py <the day's file>`. Only exit status 0 ticks this line. Status 2 is a bad line, with its file and line number; status 3 is a time that goes back or a line whose date is not its file's. The script stops on a bad line, so one is found now, not after the hour. It prints "a new run of the loop assumed" for a server started again on the same day: before the hour the day's file is expected to hold earlier runs; the hour is read from its own `attached` line on | |
| 7 | The owner is ready | The owner has this plan open, the allow rule in their own settings (the next section), the path of the package's folder, and a clock | |

Write down, as an aid for reading times: the time the server's log shows for one line and the `t` of the matching decision-log line (for example the `companion_made` of check 4), so the difference between the two clocks is known.

## The owner's steps

Each step says what to do and what should be seen.

1. **The allow rule, before the hour, by the owner's own hand.** In the owner's own Claude Code settings (`~/.claude/settings.json`, under `permissions.allow`) the rule `mcp__plugin_hallonia_hallonia__*` is present (contract, section 7, "The allow rule"; the package's README). The package does not write it, and no session writes it for the owner. *Seen:* the rule is in the file.
2. **The other sessions (the owner's choice).** Other sessions on the owner's account use the same allowance as the hour. The owner may stop them for the hour; nobody asks the owner to. Write which was chosen: other sessions stopped, or running.
3. **Read the allowance display, before the loop starts.** In the session that will run the loop, started fresh (a new session or after `/clear`), read the app's usage display and write down every figure it shows, with the time. Also write down, once, three things read from the app (the method's open points, [evaluation results](epic-0-evaluation-results.md), "The allowance used"): whether the display is for the one session or for the whole account; its smallest step; where it is read and whether the loop's sub-agent is counted in it.
4. **Start the app, no more than 10 minutes before the first request,** in a session that has not run the loop before: `claude --plugin-dir <path to ai/claude-code>`. Write down the app's version, and the model of the main conversation (the owner's choice; the sub-agent's model is the package's pin, `claude-haiku-5-5`). Write what the app shows that the headless trial could not: the workspace trust dialog, if one appears.
5. **Start the loop.** Run `/hallonia:companion`. *Seen:* the app says in one line that the companion's AI is running and that you talk to your companion with `/companion ask <words>`. Write the time (the game's log time) as "loop started". Write how the background sub-agent shows in the app.
6. **If the app asks to approve any tool,** write the time and the tool it names. One prompt is a finding against the package, recorded; it does not fail the hour by itself. A call that waited on a prompt past 120 seconds does, as any late answer.
7. **The hour.** Make requests with `/companion ask <words>`, one every 2 to 3 minutes (the next section has a sheet). The hour begins at the first request after the loop's `attached` line and ends 60 minutes later. Ask in your own words, at your own pace. Play ordinarily: walk, work, go away from the companion and back. Where you are when you ask is your choice.
8. **If something breaks** (the game says "Ranger's AI has gone. They keep their last order.", the app says the sub-agent ended, a request gets "No AI is attached to Ranger."): write the time and what you saw, start `/hallonia:companion` again, write the time you started it, and play on. A failed pass line does not end the hour. It is played to its 60 minutes whatever happens, because the breaks, the measures and your words are wanted either way.
9. **The end.** Keep playing and asking until 62 minutes after the first request: the log is read to 62 minutes so the last request has its 120 seconds. Then stop the loop (say stop, or run `/hallonia:companion stop`). Write the time you stopped. Write what the app said when the loop stopped.
10. **Read the allowance display again,** in the same session, before anything else is asked of it, with the time.
11. **Say, in your own words, whether the companion felt responsive.** This is recorded for the gate. It is not a pass line.
12. Only now may you log out. A tester then keeps the files ("What is kept").

## The sheet of requests

A help, not a script. The minute is counted from the first request. The lines are alternately 2 and 2.5 minutes apart, so each gap is within the 2 to 3 minutes. Ask anything, in your own words. The lines between them cover each order word, with and without a number, a request made while a job runs, one made while the companion is far away, one made within a minute of leaving them more than 16 blocks behind, one made right after `/companion come`, and words that ask for nothing on the list.

"A person would expect" is the order a person would give for those words (open point b of the design: `follow`, `hold`, `gather` wood or crops, `resume`, `NO_CHANGE`). It helps the reading; it is not a pass line. The pass line asks only for an answer. If there is nothing to gather in reach, or nothing waiting, the answer is still an answer; the errand ends with its reason, and that is not a break.

| # | Minute | The request, as a help | Meets | A person would expect |
|---|---|---|---|---|
| 1 | 0 | "come along with me" | `follow` | `follow` |
| 2 | 2 | "wait right here for a bit" | `hold` | `hold` |
| 3 | 4.5 | "go and cut me forty logs" | `gather` wood with a number | `gather` wood, 40 |
| 4 | 6.5 | "do a little dance" | words that ask for nothing on the list | `NO_CHANGE` |
| 5 | 9 | "forget the trees, walk with me", while the job runs | a request made while a job runs | `follow` |
| 6 | 11 | "back to the wood now" | `resume` | `resume` |
| 7 | 13.5 | "chop some wood, no rush" | `gather` wood with no number | `gather` wood, 8 (the default) |
| 8 | 15.5 | "stay put, I am going for a walk". Then wait about a minute, and walk more than 16 blocks away | `hold`, then leaving them behind | `hold` |
| 9 | 18 | "come over here please", within a minute of leaving them more than 16 blocks behind | a request made within a minute of leaving them far behind | `follow` |
| 10 | 20 | "stay there, I need a few more minutes", while they are still far away | a request made while the companion is far away | `hold` |
| 11 | 22.5 | Type `/companion come`, then at once: "now walk with me" | a request made right after `/companion come` | `follow` |
| 12 | 24.5 | "bring in the crops" | `gather` crops with no number | `gather` crops, 8 (the default) |
| 13 | 27 | "harvest twelve plants" | `gather` crops with a number | `gather` crops, 12 |
| 14 | 29 | "take a break" | `hold` | `hold` |
| 15 | 31.5 | "pick the harvest back up" | `resume` | `resume` |
| 16 | 33.5 | "three logs, please" | `gather` wood with a small number | `gather` wood, 3 |
| 17 | 36 | "cancel that and stay by me", while the job runs | a request made while a job runs | `follow` |
| 18 | 38 | "how are you holding up?" | words that ask for nothing on the list | `NO_CHANGE` |
| 19 | 40.5 | "stand guard here" | `hold` | `hold` |
| 20 | 42.5 | "go back to what you set aside" | `resume` | `resume` |
| 21 | 45 | "two hundred logs" | `gather` wood with a large number | `gather` wood, 200 |
| 22 | 47 | "that is plenty, keep close" | `follow` while a job runs | `follow` |
| 23 | 49.5 | "gather some wheat" | `gather` crops | `gather` crops, 8 (the default) |
| 24 | 51.5 | "good work" | words that ask for nothing on the list | `NO_CHANGE` |
| 25 | 54 | "pause and wait here", while the job runs | `hold` while a job runs | `hold` |
| 26 | 56 | "continue the job" | `resume` | `resume` |
| 27 | 58.5 | "come on, follow me home" | `follow` | `follow` |
| 28 to 30 | 60.5, 63, 65 | "hold position"; "chop four logs"; "you are doing great" | spares, due after the hour's 60 minutes | `hold`; `gather` wood, 4; `NO_CHANGE` |

Lines 28 to 30 are used only if you are asking beyond the 60 minutes. A count of 1 to 256 is accepted (contract, section 3); a count above it is refused as a bad argument.

## Reading the log

Done after the hour, from the kept files, by one reader with the measures' script and, independently, by a second reader by the same rules. Never from the live server.

**Run the script** from the repository's root, on the day's file, or on both files if the hour crossed 00:00 UTC:

```
python spikes/decision_log_measures.py <day file> [<day file> ...]
```

It reads the files in date order as one log. Exit status 0 is a clean log. Status 2 is a bad line or a file it cannot read: it stops with the file and line and prints nothing else. Status 3 means a time went back or a line's date is not its file's: the script prints those first, keeps the span that crosses one out of the numbers and lists it. A step back can mean the machine's clock was corrected during the hour: the reading notes whether it was, and names the span left out.

**The hour's window.** The hour begins at the `made_at` of the first `request` after the `attached` line and ends 60 minutes later. Every request typed in those 60 minutes counts. The log is read to 62 minutes. The `gone` that follows the owner's own stop after the end is the end of the hour, not a break in it.

**How each request is read** (contract, sections 6 and 10, "As built"; design, open point h2):

| What happened to the request | Read as |
|---|---|
| An `order_received` for its `event_id` with a `t` within 120 seconds of its `made_at` (an order at exactly 120 seconds is within them), whatever the outcome | Answered |
| Dropped by an order the owner typed (`event_dropped`, `why` `typed_order`; contract, N11), and that order came within the request's 120 seconds | Not a break. Counted and named apart |
| Dropped by an order the owner typed, but that order came after the 120 seconds were out | A break, at `made_at` plus 120 seconds. A later drop does not undo it |
| Never delivered; delivered and not answered (an `event_sent` with no `order_received`: the risk of contract section 8); dropped as it arrived at a full queue (`why` `queue_full`); answered late | A break, at `made_at` plus 120 seconds |
| Dropped because the AI went or the companion ended (`why` `ai_gone` or `companion_ended`; contract, N7) | Not counted as an unanswered request. The `gone`, or the end, is itself the break |

**What fails the hour.** Any break: an unanswered request, a `gone` line, or a restart of the loop. A restart is read from both records together (contract, section 10):

- the log: an `attached` after a `gone` for the same companion; a `client_connected` while attached;
- the owner's hand record: the skill started again, the app opened again, a sub-agent that ended by itself. A restart inside the app that reconnects nothing leaves no line in the log.

A restart in either record fails the hour. `/companion fresh` or the owner leaving ends the companion for the loop and is a restart for the pass line; for the measures, play counts again from the next companion made while the AI is still attached.

**An order the AI sends after it went.** An order the AI sends for a request it was given before it went is still applied (see `known-issues.md`, the row on `give_order` and an attached AI). In the results such an order is named apart, and the request it answers is judged by its 120 seconds as any other.

**The pace.** The results give the count of requests and the longest gap between two. Fewer than 20 requests in the 60 minutes (open point h2: "60 minutes is 20 to 30 requests") is stated in the results. Whether the hour stands then is the owner's ruling.

**The measures the script prints** (contract, section 10; design, S0.2.5 criterion 2). Each line below is recorded for the run:

| Measure | What the script prints |
|---|---|
| Hours of play | Attached time while the owner's companion exists, in hours |
| Request to order | How many were answered; the median, the ninetieth percentile and the longest time; each one over 120 seconds |
| Decisions | The count of `order_received` lines, and per hour of play |
| Longest unbroken session | Its length, and where it starts and ends; under it, each break with its time, kind and what |
| Restarts of the loop | A count |
| Escalations | The count of tier 1 `event_made` lines, and per hour of play |
| Lines by tier | The share of lines at each tier the log can count. Tier 0 cannot be counted; tiers 2 and 3 are counted as `ai` (contract, section 5, "Tiers") |
| Completed goals | `gather` errands that reached their count (contract, N12) |

Beside them: the allowance used, from the two readings of the display, the difference rounded to its smallest step ([evaluation results](epic-0-evaluation-results.md), "The allowance used"), and tokens per completed goal from it.

- If the app shows usage for the one session that runs the loop, that is the reading.
- If only an account-wide display exists and other sessions were running, the reading is recorded with the plain statement that other sessions were running, and tokens per completed goal is recorded as **not measurable** for this run, with that reason. No figure is worked out from a reading that cannot be told apart.
- With no completed goal in the run, tokens per completed goal is also not measurable.

"Paper internals used" is counted over the production source at the commit under test (contract, section 10; design, S0.2.5 criterion 5), by `spikes/paper_internals.py`; its target is 0.

## The hand record

The owner fills it in, or says it aloud afterwards. Times are the game's log time, the same clock as the server's log.

| Field | Value |
|---|---|
| Date | |
| Commit the server ran | |
| The app and its version | |
| Model of the main conversation | |
| Other sessions on the account | Stopped / running |
| Allowance display: one session or whole account; its smallest step; where read | |
| Allowance reading before (every figure, time) | |
| Time the loop was started | |
| Each time anything was started again: the time, what, and why | |
| Approval prompts seen | None / how many, for which tool |
| Anything the app said (the trust dialog, how the sub-agent shows, what it said when it ended) | |
| Anything the companion did that surprised you, with the minute | |
| A server stop in the hour, with the time | None / the time |
| Time the first request was typed | |
| Time you stopped | |
| Allowance reading after (every figure, time) | |
| In your own words: did the companion feel responsive? | |

## Things to ask the owner afterwards, if they did not say

From earlier play and the evaluation. None is a pass line.

- Nothing is said in chat at the moment a request is typed with an AI attached; the first sign is the companion acting, or the line of the order. Did that feel broken?
- One request colouring the next: in the evaluation one run carried a count from one request into the next. The loop is one session with many requests.
- `/companion trade` opens the request screen from any distance (see `known-issues.md`).
- What a companion carries, and their work, are not kept across the owner's leaving or a server stop.
- A player who types `/companion fresh` loses their companion's AI until they start it again. This is how the contract has it; it goes to the gate as an observation.

## The cases of the orders plan

The cases of [`manualTest_aiLoopOrders.md`](manualTest_aiLoopOrders.md) are played in S0.2.7 with the AI app as the caller, but they are not part of the pass line and are not staged during the hour: staging would break the owner's play. Each case's order is read from the hour's log where one of the owner's requests matches its words and its set-up. A case the hour did not meet is recorded "Not run in the hour".

## What is kept, and where

After the hour a tester copies, under names of their own, to the team's shared notes folder, **never into the repository**:

- the decision-log file or files of the day (both, if the hour crossed 00:00 UTC);
- the server's log for the hour;
- the owner's hand record;
- the measures' script's whole output.

The decision log holds the owner's player ID, positions and the words of every request (contract, section 5). None of it goes into a commit, an issue or a pull request.

## What the results hold

`docs/epic-0-hour-results.md`, public: the date; the app and its version; the commit; the tool words' version; the model the orders reported (the `model` of the `order_received` lines, self-reported); the count of requests and how each ended, as numbers; the pass line's verdict with each break's time into the hour, kind and cause (Verified from the log, or Hypothesis, said which); the measures above, each by the contract's definition, with "not measurable" and its reason where that is the truth; the restarts and prompts from the hand record; the cases of the orders plan the hour met; the observations for the gate; and the owner's words on whether the companion felt responsive, quoted with their date.

It holds no player's name or ID, no world's name, no coordinates and no request's words: a request is named by its number in the hour and the order word it got. If the owner wants a request quoted, the owner says so.

The results are **Tested** when the log has been read by two readers with the same counts. The pass line's verdict is a fact from the log. Recorded results are not rewritten: a second hour is a second record beside the first.

## Cases

Each case is recorded in the results from the log. Whoever reads fills in the Result column.

| ID | Set-up | Steps | Expected | Result |
|---|---|---|---|---|
| HR-01 | The check before the hour ticked in full. The owner joined the test server (a copy of a played world made that day), and the companion stands within 16 blocks of them: made by playing, the join made the companion. The allow rule is in the owner's own settings, put there by the owner | 1. The owner starts the app with the package, then `/hallonia:companion`, no more than 10 minutes before the first request. 2. The owner plays 60 minutes, a request every 2 to 3 minutes, as "The owner's steps" says, and keeps playing to minute 62. 3. The owner stops the loop. 4. A tester keeps the files. 5. The log is read as "Reading the log" says | The owner did not restart the loop, and every request was answered within 120 seconds of its `made_at`: the script's list of breaks is empty inside the hour and the restarts are 0, and the owner's hand record names no restart. If not, the hour fails, and each break is recorded with its time into the hour, kind and cause (design, S0.2.7 criterion 1) | |
| HR-02 | The log and the hand record of HR-01 | For each break in HR-01, find its cause from the log's lines around it (the `gone` and its `why`; the `event_sent` with no `order_received`; an `event_dropped` and its `why`; a `server_busy` line; an approval prompt in the hand record; a server stop) and from the hand record | Every break has its time into the hour, its kind and its cause, each named Verified from the log or Hypothesis. With no break, "no breaks" is the record (design, S0.2.7 criterion 2) | |
| HR-03 | The script's whole output for the hour's files; the allowance readings | Record each measure of "Reading the log" for the run, by the contract's definition | Each of the measures is recorded, with "not measurable" and its reason where that is the truth (design, S0.2.7 criterion 3; S0.2.5 criteria 2, 3 and 5) | |
| HR-04 | The hour played | The owner says, in their own words, whether the companion felt responsive | The words are recorded, quoted with their date, for the gate. It is not a pass line (design, S0.2.7 criterion 4) | |

## Record of the hour

Filled in by whoever reads the log, after the hour.

| Field | Value |
|---|---|
| Played by | The owner |
| Date, and the UTC date or dates of the log files | |
| Commit the server ran | |
| The app and its version | |
| Model of the main conversation; model the orders reported | |
| Requests in the 60 minutes; the longest gap between two | |
| Requests answered; dropped by an order the owner typed (named apart); each break | |
| The pass line's verdict | |
| Restarts: in the log; in the hand record | |
| Approval prompts seen | |
| Server stop in the hour | |
| Time went back in the log (a span left out, named) | |
| Read by (the two readers) and whether their counts agree | |
