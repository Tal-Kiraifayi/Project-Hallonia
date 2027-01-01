# Manual test plan: the hour

What a person does, and what is read afterwards, for story S0.2.7 of the [Epic 0 design](epic-0-proof-of-direction.md): "The pass line of spike 8: a Claude Code sub-agent keeps the wait, decide, order loop going for an hour, with decisions per hour and allowance used recorded."

Status: **Proposed**. The rules of the pass line are the design's (S0.2.7 criterion 1; open points h and h2) and the loop contract's (sections 4, 5, 6, 8 and 10). Everything else here is design detail the owner has not been shown.

- **Covers:** one played hour: the owner plays 60 minutes with one companion on the test server, making a request every 2 to 3 minutes, with their own Claude Code running the loop; the reading of the decision log afterwards: the pass line, every break with its cause, the measures of S0.2.5, and the owner's words on whether the companion felt responsive.
- **Test rig:** the Paper body spike in demo mode on the test server, on a copy of a played world made that day ([how to run it](../spikes/body-paper/README.md#visual-demo)), with an unmodded client. The companion is called "Ranger". The endpoint's port is the server's `ai-loop.port`, 25580 unless the server's log says otherwise; `ai-loop.gone-after-seconds` is left at its default, 120.
- **Caller:** the owner's own Claude Code, interactive, with the package [`ai/claude-code`](../ai/claude-code/README.md) loaded from the repository for that run, at the commit of `main` the test server runs. This is the first interactive use of the loop (contract, section 7, "The trial"), so what the headless trial could not show is written down as seen.
- **Who:** the owner plays, in their own game client and their own Claude Code. Nobody else plays and nobody else is online. "A tester" prepares the check before the hour and keeps the files after it; a tester does not attach the app, type a request for the owner, or play.
- **Does not cover:** the evaluation of the AI's choices (S0.2.6); the cases of [`manualTest_aiLoopOrders.md`](manualTest_aiLoopOrders.md) are not staged here (see "The cases of the orders plan"); whether Epic 0's direction is proven, which is the gate's question (S0.7.5), not this plan's.
- **No game code changes** in this story. A defect the hour finds gets its own row in [`known-issues.md`](known-issues.md); it is not mended here.
- **Naming:** `docs/manualTest_<testname>.md`; this one is `theHour`. The results go in `docs/epic-0-hour-results.md`.
- **Rehearsal:** a short rehearsal of this plan may be run first. It proves the set-up and never counts as the hour. One was run by a tester on 2026-12-10, a few minutes long, in the `manual` mode with the allow rule in place. It showed: no approval prompt and no trust question; three requests, each answered within about a second and a half; the game's "gone" line within the expected time after the loop was stopped; the measures' script clean on the whole log and on the cut copy. It did not show: the skill's own stop (the loop was stopped with the interrupt key), the app's `/usage`, the plan's two per cents, or an hour's length.

## Words used here

| Word | Meaning |
|---|---|
| The loop | The AI's cycle: wait for an event from the game, decide one order, send it, wait again |
| The skill | `/hallonia:companion` in the app: it starts the loop (the `companion-minion` sub-agent, in the background) or, with `stop`, ends it |
| Attached | The game counts an AI as attached from the first wait call it receives (contract, section 4). Nothing shows in chat when it happens. The log has an `attached` line |
| Gone | The game counts the AI as gone when no wait call is open and none has arrived for 120 seconds, or when the AI calls `stop` (contract, section 4). The log has a `gone` line |
| A break | A request with no answer in time, a `gone`, or a restart (contract, section 10) |
| A restart | The loop started again after it was attached, read from the log and from the hand record (see "Reading the log") |
| The hand record | The owner's own notes of the hour, kept by the owner's own clock (see "The hand record") |
| The commit named for the hour | The commit of `main` the test server runs on the day. Whoever sets the day writes it in the results' header |

## Read this first: what ends the loop

During the hour, do none of these:

| Do not | Why |
|---|---|
| Log out of the game | The owner leaving ends the companion for the loop (contract, section 6: when a companion ends, an open wait call answers `session_ended`). The sub-agent stops on `session_ended`, and you have to start the loop again. That is a restart, and the hour fails (contract, section 10). |
| Type `/companion fresh` | It ends the companion and makes a new one, with the same effect. |
| Stop the server | The loop ends with it, and the hour fails ("What fails the hour"). A clean stop writes a `companion_ended` line with `why` `server_stop`; nothing is written when the server starts again. The next `client_connected` is then the new run's first connection, so the script counts no restart from it. A crash writes no end line: its only sign in the log is the reconnect, which the script counts as a restart (contract, section 10, "As built", "A new run of the loop" and "A restart"). If either happens, write the time in the hand record. |
| Let a second player join | With the `owner` setting empty, every call answers `more_than_one_companion` while two players are on (contract, N2). Nobody else joins. |
| Close the app, or the terminal it runs in | Closing the app stops the loop. |
| Start the skill a second time while the AI is attached | Starting the loop again is a restart. |

The companion dying is not an end. They come back and the loop goes on.

Log out only after the end of the hour, as step 14 says. The owner never stops the server; after the files are kept it is the tester's to leave running.

## The owner's hour on one screen

Before: you are in the game, in the world, with Ranger within 16 blocks.

1. **First, the allow rule.** Your own Claude Code settings hold this rule, put there by you (the package's README):

```json
"mcp__plugin_hallonia_hallonia__*"
```

If it is not there, the hour is not started.

2. Start the app, from the repository's root folder, with the path in quotes:

```
claude --plugin-dir "<path to ai/claude-code>" --permission-mode manual
```

The last option starts this one session in the mode that asks before any tool your settings do not already allow. It changes nothing in your settings. You may choose a cheaper model for this session: add `--model <name>` to the line (the rehearsal used `--model haiku`).

If the app asks whether to trust the folder, that is your own choice, as for any folder. If you do not trust it, the hour is not started. Write down that it asked. From here on, if the app asks to approve anything, write the time and what it names (step 7 of "The owner's steps").

3. Read the plan's two per cents with their reset times (the desktop app's "Plan usage limits"), and `/usage` in this app; write the time. Start the loop:

```
/hallonia:companion
```

4. Ask your first request, within 10 minutes. If the game says "No AI is attached to Ranger.", wait ten seconds and ask again. Do not start the loop again.

```
/companion ask <words>
```

During: a request every 2 to 3 minutes until minute 60. Never log out, never `/companion fresh`, never start the skill again unless the AI has gone. From the app's start, keep its window where a prompt would be seen. If the game says "Ranger's AI has gone. They keep their last order.", or the app says the sub-agent ended, or a request made after the hour began gets "No AI is attached to Ranger.": run `/hallonia:companion` again, write the time, play on.

After: play to minute 62 and ask nothing more. Stop the loop:

```
/hallonia:companion stop
```

The app stays open. Do not press Ctrl-C in it: that can close it before you have read `/usage`.

Wait for "Ranger's AI has gone. They keep their last order." (about two minutes). Read the two per cents and `/usage` again. Only then close the app: type `/exit`, or close its window. Say how it felt. Then log out.

## Expected values

From the design and the loop contract:

- **The pass line** (design, S0.2.7 criterion 1, open points h and h2; contract, section 10): the hour passes when the owner did not restart the loop and every request was answered within 2 minutes. "Answered" means an `order_received` line for that request's `event_id`, with a `t` within 120 seconds of the `t` of the request's `event_made` line, whatever its outcome: `NO_CHANGE` and refusals are answers.
- **The wait:** a request typed while a wait call is open reaches the AI at once when nothing is queued before it. The wait call lasts up to 45 seconds when nothing comes (contract, section 8), and the AI then calls again. The first sign of an answer is the companion acting, or the line the order's outcome gives (contract, section 3).
- **The game's own "gone":** the game says the AI has gone when no wait call is open and none has arrived for 120 seconds, or when the AI calls `stop` (contract, section 4). The owner is then told once, in chat: "Ranger's AI has gone. They keep their last order." (the design, section 8, decision 46: the line's words; contract, W2). If the app is not heard from for 200 seconds in all, the companion leaves with their pack, and `/companion come` brings them back once the app runs again or without it (contract, N15 and W5). In the hour that is a break and a restart (see "Reading the log"), except after the owner's own stop at the end.
- **A request typed with no AI attached** gets "No AI is attached to Ranger." (contract, W1). Before the first request of the hour that is expected: the AI attaches at the sub-agent's first wait call. During the hour it means the AI is not attached.
- **A request answered `NO_CHANGE`:** the owner is told one line, "Ranger heard you and carries on as before." (contract, N14). Other orders say nothing at the moment a request is typed; the first sign is the companion acting, or the line the order's outcome gives (contract, section 3).
- **One start of the loop lasts the hour.** The sub-agent ends after 300 turns, about 1.9 to 2.1 hours at the hour's pace (the package's README, "How long one start lasts"). When it ends by itself, the app says so in one line.
- **The companion at login:** the companion appears within 16 blocks of the owner when the owner joins. A companion left more than 16 blocks away, or for 30 minutes or more, appears beside the owner at the next join, not where they stood (the design, section 8, decision 38: at login within 1 chunk, which is 16 blocks; the kept place is used only within those 16 blocks and for less than the expiry, by default 30 minutes away).
- **The first minutes:** the companion of a join comes with the pack, health and hunger they went with; an owner's first companion has the starting kit. Work in hand and backlog from before are not kept when the owner leaves or the server stops ([`known-issues.md`](known-issues.md), LIM-5).

## Where it stands

| Result | Cases |
|---|---|
| Not run | 4 |
| **Total** | **4** |

## What a tester prepares

The tester's steps, on the day, before the owner starts the app. Tick each line with what was seen. If any line cannot be ticked, the hour is not started: the reason is written down and reported.

Allow about 15 minutes, before the owner sits down, for the fresh copy of the played world and the redeploy of the test server onto it (an estimate from preparing the rehearsal). The checks below come on top of that.

**Check 1 comes first: the allow rule must be in the owner's own settings. Without it, the hour is not started.**

- The owner stays logged in from check 4 to the hour. A rejoin makes a new companion for the loop, with the pack of the one before but not their work (known issues, LIM-5); that is harmless, but the checks below are about the companion the hour will use.
- The repository is checked out at the commit the server runs, since the scripts are that commit's.

| # | Check | How, and what should be seen | Seen |
|---|---|---|---|
| 1 | **The allow rule is in the owner's own settings** | The owner's own Claude Code settings, `~/.claude/settings.json`, under `permissions.allow`, hold this rule exactly as the package's README gives it: `"mcp__plugin_hallonia_hallonia__*"`. The owner put it there; nobody but the owner writes the rule. The check is ticked on the owner's own word that the rule is there, or by a read that prints only whether the rule is among `permissions.allow`: a yes or no, and how many entries there are. The file can hold other settings of the owner's: nothing else of it is printed, copied or written down, and nothing in it is changed. If the rule is missing, the hour is not started | |
| 2 | The test server runs `main` at the commit named for the hour, on a copy of a played world made that day | The server's log has the line `HALLONIA\|build\|0.0.1+<commit>` at its start, and the commit is the one named. A version ending in `-dirty` is not that commit: the hour is not started. Write the commit | |
| 3 | The loop is on | The server's log has `HALLONIA\|ai-loop\|listening\|127.0.0.1:<port>`. The port is read from this line, never from the settings file. It must be the package's port, 25580 unless the package's `port` setting was changed. Two other forms mean the loop is not running: `HALLONIA\|ai-loop\|off\|...` and `HALLONIA\|ai-loop\|not started\|...`; on either, the hour is not started. The game's `ai-loop.port` and the package's `port` setting must be the same number (the package's README): if they differ, the game's `ai-loop.port` is set to the package's port in the plugin's `config.yml` and the server started again, and the checks are made again from check 2. Two more settings are read in the same file, section `ai-loop`: `owner` is empty or absent, and `gone-after-seconds` is 120 or absent. A server start during the checks means the owner joins again and gets a new companion: checks 2 to 6 are then made again | |
| 4 | One player online at the start: the owner. One companion | The server's player list shows one name. Nobody else is to join. The owner joins, and the companion stands within 16 blocks of them (the design, section 8, decision 38) | |
| 5 | The decision log is being written | In the server folder, `plugins/Hallonia/decision-log/<yyyy-mm-dd>.jsonl` holds a `companion_made` line with `why` `joined` for the owner's join. Write the UTC date. An hour that crosses 00:00 UTC makes two files; both are kept | |
| 6 | No loop is attached from an earlier try | The last `attached` line in the day's file has a `gone` line after it, or there is no `attached` line. If one is open, the owner stops that loop and the tester waits for the game's "gone" line, so the hour's log begins with a clean `attached` | |
| 7 | The measures' script runs clean on the log as it stands | From the repository's root: `python spikes/decision_log_measures.py <the day's file>`. Only exit status 0 ticks this line. Status 2 is a bad line, with its file and line number; status 3 is a time that goes back or a line whose date is not its file's. The script stops on a bad line, so one is found now, not after the hour. It prints "a new run of the loop assumed" where a request's `event_id` was seen before, as it is when a server was started again on the same day; before the hour the day's file may hold earlier runs. The hour is read from its own start (see "Reading the log") | |
| 8 | The owner is ready | The owner has this plan open, the allow rule in their own settings (check 1), the path of the package's folder, the start line of step 3, and a clock | |
| 9 | The app lists the `manual` mode | `claude --help`, which starts no session, lists `manual` among the choices of `--permission-mode`. Write the app's version. If it does not, the hour is not started until the start line names the mode that asks | |

**The clocks.** The owner cannot read the server's console while playing, so the hand record is kept by the owner's own clock. Write three times for one moment: the owner's clock, the time the server's log shows for a line, and the `t` of the matching decision-log line (for example the `companion_made` of check 5). The server's log shows local time with no date, and the decision log is UTC, so the difference between them holds the time zone. This is an aid for reading times; the sources do not give it.

## The owner's steps

Each step says what to do and what should be seen.

1. **First, the allow rule, by the owner's own hand.** In the owner's own Claude Code settings (`~/.claude/settings.json`, under `permissions.allow`) this rule is present, exactly as the package's README gives it: `"mcp__plugin_hallonia_hallonia__*"` (contract, section 7, "The allow rule"; the package's README, "Before you start"). The owner puts it there. The package does not write it, the check before the hour asks the owner or reads only whether it is there (check 1), and nothing else writes it for the owner. If it is missing, the hour is not started. *Seen:* the owner says the rule is there, or that read says yes.
2. **The other sessions (the owner's choice).** Other sessions on the owner's account use the same allowance as the hour. The owner may stop them for the hour; nobody asks the owner to. Write which was chosen: other sessions stopped, or running.
3. **Start the app,** a new run, not a resumed one, from the repository's root folder, with the path in quotes: `claude --plugin-dir "<path to ai/claude-code>" --permission-mode manual`. Write down the app's version, the permission mode the session runs in, and the model of the main conversation (the owner's choice; the sub-agent's model is the package's pin, `claude-haiku-5-5`). In the rehearsal the app's own conversation was already large at its first replies, before any request was made, so the owner may choose a cheaper model for that conversation; the loop keeps the package's pinned model either way. Write what the app shows that the headless trial could not: the workspace trust dialog, if one appears.

   *If the app asks whether to trust the folder.* The vendor's page says the app asks this when it is started in a folder not trusted before. The folder is the repository's root. The answer is the owner's own choice, as for any folder they work in; if the owner does not trust it, the hour is not started. Write down that the question came. In the rehearsal it did not come; whether it comes on the day is not known.

   *The mode.* `manual` asks before any tool the owner's settings do not already allow. It is used because in a mode that approves on the owner's behalf no prompt can appear, so "no prompt appeared" would show nothing about the package (the design, S0.2.8 criterion 6: no prompt appears). It is for this one session and changes nothing in the owner's settings. The owner's decision, Confirmed: Owner, 2026-12-09: "Yes, prompting for that session (Recommended)". The app's help text named `manual` at version 2.1.341. If a later version lists another name for the asking mode, that name is used in the start line and written down.
4. **Read the allowance, before the loop starts** ([evaluation results](epic-0-evaluation-results.md), "The allowance used"). Two readings, each written down with the time:
   - *The plan's limits.* In the desktop app: the "Plan usage limits" popover above the message box, beside the model and effort picker, or its Settings, Usage page. Two rows, each a whole per cent with a reset time: the 5-hour limit, and the weekly limit for all models. Write both per cents and both reset times, and where they were read. They are for the account, not for one session, so the record says whether other sessions were running (step 2). Their smallest step is one per cent. *The trap:* "Current session" on the Usage page is the plan's 5-hour window, not one session of the app; it is never written down as a figure for one session. If a limit resets inside the hour, that row's difference is not usable, and the record says so. Starting the hour soon after a 5-hour reset makes that less likely; it is the owner's choice.
   - *The command-line `/usage` Session block,* in this app run. This is the owner's own look during the hour, and only that: no session opens the app or types into an interactive session to read it. Type `/usage` and write down every figure of its Session block. Look for a line for the loop's sub-agent, or only the main conversation. The Session block is described from the vendor's page and has not been seen in the app; by that page its steps are 100 tokens for a count shown as `1.2k` and one cent for a cost, and the page does not say whether it holds a sub-agent's tokens.
5. **Start the loop,** no more than 10 minutes before the first request. Run `/hallonia:companion`. *Seen:* the app says in one line that the companion's AI is running and that you talk to your companion with `/companion ask <words>`. Write the time as "loop started". Write how the background sub-agent shows in the app.
6. **The first request.** The AI is attached at the sub-agent's first wait call, and nothing shows in chat when it is. The first request of the hour is the first one that does not get "No AI is attached to Ranger." If that line comes, wait ten seconds and ask again. Do not start the loop again: the skill does not start a second loop while one runs, and trying is a restart in the hand record. Such a line before the hour's first request is no break. A tester watching the day's file may tell the owner when the `attached` line is in, but the owner does not depend on it.
7. **If the app asks to approve any tool, at any time from its start** (step 3), not only during the hour, write the time and the tool it names, and keep the app's window where a prompt would be seen. Allowing the one call once lets the loop go on and writes nothing. "Always allow" writes a rule to the owner's settings, which is the owner's to choose. The prompt is recorded either way as a finding against the package (the design, S0.2.8 criterion 6: no prompt appears). It does not fail the hour by itself; a call that waits on a prompt past 120 seconds is a late answer, and fails it. The session runs in `manual` mode (step 3), so an hour with no prompt is a result for criterion 6. If the hand record names any other mode, criterion 6 is recorded as not shown by this hour, and the hour's pass line is judged as before.
8. **The hour.** Make requests with `/companion ask <words>`, one every 2 to 3 minutes, until minute 60 (the next section has a sheet). The hour begins at the first request after the loop's `attached` line and ends 60 minutes later. Ask in your own words, at your own pace. Play ordinarily: walk, work, go away from the companion and back. Where you are when you ask is your choice. Make no request after minute 60.
9. **If the AI goes,** the cues are only these: the game says "Ranger's AI has gone. They keep their last order." during the hour; the app says the sub-agent ended; or a request made after the hour has begun gets "No AI is attached to Ranger." Then write the time and what you saw, run `/hallonia:companion` again, write the time you started it, and play on. A failed pass line does not end the hour. It is played to its 60 minutes whatever happens, because the breaks, the measures and your words are wanted either way.
10. **The end.** From minute 60 keep playing and ask nothing more, until minute 62: the log is read to 62 minutes so the last request has its 120 seconds. Then stop the loop (say stop, or run `/hallonia:companion stop`). Write the time you stopped, and what the app said. The app itself stays open: step 12 needs it. Do not press the interrupt key (Ctrl-C) before the readings of step 12:
    - By the vendor's page on the interactive mode, it interrupts what is running, and when nothing is running a second press closes the app.
    - In the rehearsal of 2026-12-10, it stopped the loop and left the app open, also when pressed three more times in the next half minute. So a stopped loop is not a closed app.
11. **Wait for the game's "gone" line.** The skill's stop ends the sub-agent; neither the skill nor the sub-agent's file says that stopping calls the `stop` tool (the skill calls it only before a start) (`ai/claude-code/skills/companion/SKILL.md`, "To stop"; `ai/claude-code/agents/companion-minion.md`, "The loop"). So the loop only stops calling, and the game says "Ranger's AI has gone. They keep their last order." after the 120 seconds of the contract (section 4), counted from the last wait call's arrival: about 75 to 121 seconds after the stop, at the default settings (`ai-loop.wait-seconds` 45, `ai-loop.gone-after-seconds` 120). That line is expected. It means do nothing. It is the end of the hour, not a break. Wait for it, so the log ends with a clean `gone`.
12. **Read the allowance again,** before anything else is asked of the app run, with the time: the plan's two per cents with their reset times, where they were read, and whether a limit reset inside the hour; and `/usage`'s Session block in the same app run. Look whether the Session block shows a line for the loop's sub-agent, or a count that moved by an hour's worth of calls (about 140 to 160 tool calls: the package's README, "How long one start lasts"). A count that hardly moved does not hold the sub-agent. Only when both readings are written down, close the app: type `/exit` (the vendor's page of commands names it, `claude --help` does not, and the rehearsal did not try it), or close its window.
13. **Say, in your own words, whether the companion felt responsive.** This is recorded for the gate. It is not a pass line.
14. Only now may you log out. A tester then keeps the files ("What is kept").

## The sheet of requests

A help, not a script. The minute is counted from the first request. The lines are alternately 2 and 2.5 minutes apart, so each gap is within the 2 to 3 minutes. Ask anything, in your own words. The lines between them cover each order word, with and without a number, a request made while a job runs, one made while the companion is far away, one made within a minute of leaving them more than 16 blocks behind, one made right after `/companion come`, and words that ask for nothing on the list.

Where to be: for the wood lines, within reach of trees; for the crops lines, beside a field with ripe crops. Lines marked "job" assume a job is in hand from the line before. Where there is nothing in reach, the errand ends with its reason; that is an answer, not a break, and completed goals may then be few. If a job has already ended, ask anyway.

"Likely order (not judged)" is the order a person would give for those words (open point b of the design: `follow`, `hold`, `gather` wood or crops, `resume`, `NO_CHANGE`). A different order is not a break. Do not stop to judge it. The pass line asks only for an answer.

| # | Minute | The request, as a help | Meets | Set-up | Likely order (not judged) |
|---|---|---|---|---|---|
| 1 | 0 | "come along with me" | `follow` | | `follow` |
| 2 | 2 | "wait right here for a bit" | `hold` | | `hold` |
| 3 | 4.5 | "go and cut me forty logs" | `gather` wood with a number | trees in reach | `gather` wood, 40 |
| 4 | 6.5 | "do a little dance" | words that ask for nothing on the list | | `NO_CHANGE` |
| 5 | 9 | "forget the trees, walk with me" | a request made while a job runs | job: line 3 | `follow` |
| 6 | 11 | "back to the wood now" | `resume` | the job of line 3, set aside by line 5 | `resume` |
| 7 | 13.5 | "fell a few trees for me" | `gather` wood with no number | trees in reach | `gather` wood, 8 (the default) |
| 8 | 15.5 | "stay put, I am going for a walk". Then wait about a minute, and walk more than 16 blocks away | `hold`, then leaving them behind | | `hold` |
| 9 | 18 | "meet me over here", within a minute of leaving them more than 16 blocks behind | a request made within a minute of leaving them far behind | line 8's walk | `follow` |
| 10 | 20 | "stay there, I need a few more minutes", while they are still far away | a request made while the companion is far away | line 9 brought them back: hold them again and walk more than 16 blocks away first | `hold` |
| 11 | 22.5 | Type `/companion come`, then at once: "now walk with me" | a request made right after `/companion come` | | `follow` |
| 12 | 24.5 | "reap the field" | `gather` crops with no number | a field with ripe crops | `gather` crops, 8 (the default) |
| 13 | 27 | "harvest twelve plants" | `gather` crops with a number | a field with ripe crops | `gather` crops, 12 |
| 14 | 29 | "take a break" | `hold` | | `hold` |
| 15 | 31.5 | "pick the harvest back up" | `resume` | the job of line 13, set aside by line 14 | `resume` |
| 16 | 33.5 | "three logs, please" | `gather` wood with a small number | trees in reach | `gather` wood, 3 |
| 17 | 36 | "cancel that and stay by me" | a request made while a job runs | job: line 16 (if it has ended, ask anyway) | `follow` |
| 18 | 38 | "how are you holding up?" | words that ask for nothing on the list | | `NO_CHANGE` |
| 19 | 40.5 | "stand guard here" | `hold` | | `hold` |
| 20 | 42.5 | "take up that job again" | `resume` | a job set aside | `resume` |
| 21 | 45 | "two hundred logs" | `gather` wood with a large number | trees in reach | `gather` wood, 200 |
| 22 | 47 | "that is plenty, keep close" | `follow` while a job runs | job: line 21 | `follow` |
| 23 | 49.5 | "cut me some wheat" | `gather` crops | a field with ripe crops | `gather` crops, 8 (the default) |
| 24 | 51.5 | "good work" | words that ask for nothing on the list | | `NO_CHANGE` |
| 25 | 54 | "pause and wait here" | `hold` while a job runs | job: line 23 | `hold` |
| 26 | 56 | "continue the job" | `resume` | the job of line 23, set aside by line 25 | `resume` |
| 27 | 58.5 | "come on, follow me home" | `follow` | | `follow` |

A count of 1 to 256 is accepted (contract, section 3); a count above it is refused as a bad argument.

## Reading the log

Done after the hour, from the kept files, by one reader with the measures' script and, independently, by a second reader by the same rules. Never from the live server.

**The cut copy.** The script reads whole files. The day's file holds earlier runs, so the hour's own `attached` would follow an earlier `gone` for the same companion and be counted as a restart, and every total would include the earlier runs. So a tester makes a second copy of the day's file (or files), cut to begin at the line that begins the hour's loop: its `client_connected` line, or its `attached` line if that comes first. The cut takes whole lines off the top of the file, and nothing else. The copy is in a folder of its own, and keeps the day file's own name. If the hour crossed 00:00 UTC, only the first day's file is cut; the second is kept whole. In Git Bash, with N the number of the line that begins the hour's loop:

```
tail -n +<N> "<whole copy>" > "<cut copy>"
```

No editor, and no PowerShell redirection: either can change the file's encoding, and the script reads UTF-8 and stops on anything else (status 2). The script's line numbers for the cut copy are N minus 1 lower than the whole copy's, so a place is always given with which copy it is from.

**Run the script,** the one of the commit the server runs, once from the whole copy's folder and once from the cut copy's folder, giving the day files by their bare names:

```
python "<the repository>/spikes/decision_log_measures.py" <yyyy-mm-dd>.jsonl [<yyyy-mm-dd>.jsonl ...]
```

The script prints each file as it was given, in its `file:line` places and its `stopped:` line, so a bare name keeps every folder out of its output. When a place is copied into the results, it is the file's name and line, not a path.

- on the cut copy: for the pass line and the measures;
- on the whole copy: for the check, and to show what came before.

Both outputs are kept. The script reads the files in the order of their names, as one log. Exit status 0 is a clean log. Status 2 is a bad line or a file it cannot read: it stops with the file and line. Status 3 means a time went back or a line's date is not its file's: the script prints those first, keeps a request whose time is negative and a stretch that ends before it starts out of the numbers, and lists them. A step back can mean the machine's clock was corrected during the hour: the reading notes whether it was, and names what was left out.

**The hour's window.** The hour begins at the `t` of the first `event_made` line whose `kind` is `request`, after the hour's `attached` line, and ends 60 minutes later. Every request typed in those 60 minutes counts. The log is read to 62 minutes. The `gone` that follows the owner's own stop after the end is the end of the hour, not a break in it. A request that got "No AI is attached to Ranger." before the hour's first request queues nothing and is no part of the hour.

**How each request is read** (contract, sections 6 and 10, "As built"; design, open point h2). A request's time is the `t` of its `event_made` line; an order's time is the `t` of its `order_received` line.

| What happened to the request | Read as |
|---|---|
| An `order_received` for its `event_id` with a `t` within 120 seconds of the request's time (an order at exactly 120 seconds is within them), whatever the outcome | Answered |
| Dropped by an order the owner typed (`event_dropped`, `why` `typed_order`; contract, N11), and that order came within the request's 120 seconds | Not a break. Counted and named apart |
| Dropped by an order the owner typed, but that order came after the 120 seconds were out | A break, at the request's time plus 120 seconds. A later drop does not undo it |
| Never delivered; delivered and not answered (an `event_sent` with no `order_received`: the risk of contract section 8); dropped as it arrived at a full queue (`why` `queue_full`); answered late | A break, at the request's time plus 120 seconds |
| Dropped because the AI went or the companion ended (`why` `ai_gone` or `companion_ended`; contract, N7), within the request's 120 seconds | Not counted as an unanswered request. The `gone`, or the end, is itself the break |
| A `server_busy` line for its event: `tool` `give_order` with its `event_id` and `word`, or `tool` `wait_for_event` with its `event_id` (contract, section 5) | An answer the contract allows, and not an order received: nothing was applied, and the event's one order is not used up, so the AI may send the same order for that event again; after a `wait_for_event` one, the next wait call tries again (contract, section 6, "Threads"). It neither stops nor starts again the request's 120 seconds, which run from the request's time: an `order_received` within them answers the request, as for any other; with none, the request is a break at its time plus 120 seconds, and the `server_busy` line is named among its causes (HR-02) |

**What the measures' script does with a `server_busy` line.** It reads it as every line: it checks its fields for its `tool` (a tool other than `give_order`, `wait_for_event` and `get_status` stops it, status 2), its tier, 0, and its time. It counts it: a `server_busy` line is not a decision and not a break, and the script prints the count of them, in all and by tool ("Server busy answers"), over every line of the files it reads; it is also a tier 0 line in the lines by tier. A request is answered, for the script, only by an `order_received` for its `event_id`. The count is of the whole cut copy, so when the copy runs on past 62 minutes after the first request, the lines after that are taken off by hand (the table below).

**What fails the hour.** Any break: an unanswered request, a `gone` line, or a restart of the loop. A restart is read from both records together (contract, section 10):

- the log: an `attached` after a `gone` for the same companion; a `client_connected` while attached; a `companion_ended` line with a `t` from the first request's `t` to 62 minutes after it, whatever its `why` (`left`, `fresh` or `server_stop`);
- the owner's hand record: the skill started again, the app opened again, a sub-agent that ended by itself. A restart inside the app that reconnects nothing leaves no line in the log.

A restart in either record fails the hour. `/companion fresh`, the owner leaving and a server stop each end the companion for the loop, so the loop has to be started again: a restart for the pass line. The script's list of breaks and its count of restarts do not hold a `companion_ended` line, so it is found by hand ("Counted by hand from the cut copy"). For the measures, after `/companion fresh` or the owner leaving, play counts again from the next companion made while the AI is still attached. If the loop went on by itself after such a line, with nothing started again, what was seen is recorded; whether the hour then stands is the owner's ruling.

**An order the AI sends after it went.** An order the AI sends for a request it was given before it went is still applied (see `known-issues.md`, the row on `give_order` and an attached AI). In the results such an order is named apart, and the request it answers is judged by its 120 seconds as any other.

**The pace.** The results give the count of requests and the longest gap between two. Fewer than 20 requests in the 60 minutes (open point h2: "60 minutes is 20 to 30 requests") is stated in the results. Whether the hour then stands is the owner's ruling. A request that got "No AI is attached to Ranger." is not kept and writes no line (design, open point a2; contract, W1), so neither number holds it: the results give the hand record's count of such requests beside the log's.

**Counted by hand from the cut copy,** because the script does not print them, except the count of `server_busy` lines, which it prints and which the last row here checks against the hour's window:

| Number | How |
|---|---|
| Requests in the 60 minutes | `event_made` lines whose `kind` is `request`, with a `t` from the first request's `t` to 60 minutes after it |
| The longest gap between two requests | The largest difference between the `t` of one such line and the next |
| Requests dropped by an order the owner typed | `event_dropped` lines whose `why` is `typed_order` |
| Each break's time into the hour | The break's time, as the script prints it, minus the first request's `t` |
| `companion_ended` lines, each with its `why` | Lines whose `line` is `companion_ended`, with a `t` from the first request's `t` to 62 minutes after it. Each is a restart for the pass line ("What fails the hour") |
| `server_busy` lines | Lines whose `line` is `server_busy`, with a `t` from the first request's `t` to 62 minutes after it, each with its `tool` and, where it has one, its `event_id`. Each such answer writes one, so a slow server shows in them (contract, section 6, "Threads"). The script prints the count of the cut copy, by tool; this row checks it against the hour's window |

**The measures the script prints** (contract, section 10; design, S0.2.5 criterion 2). Each is recorded for the run, from the cut copy:

| Measure | What the script prints |
|---|---|
| Hours of play | Attached time while the owner's companion exists, in hours |
| Request to order | How many were answered; the median, the ninetieth percentile and the longest time; each one over 120 seconds |
| Decisions | The count of `order_received` lines, and per hour of play |
| Longest unbroken session | Its length, and where it starts and ends; under it, each break with its time, kind and what |
| Restarts of the loop | A count |
| Escalations | The count of tier 1 `event_made` lines, and per hour of play |
| Lines by tier | The share of lines at each tier the log can count. Tier 0 is the `companion_made`, `companion_ended`, `client_connected`, `wait_replaced`, `event_dropped` and `server_busy` lines; tiers 2 and 3 are counted as `ai` (contract, section 5, "Tiers") |
| Server busy answers | The count of `server_busy` lines, and how many for each tool (contract, section 6, "Threads") |
| Completed goals | `gather` errands that reached their count (contract, N12) |
| Paper internals used | Not from the script: see below |
| Hours to move to the next Minecraft release | Not from the script, and not measured by the hour (design, S0.2.5 criterion 6: recorded if a release lands during the epic) |

Beside them, from the owner's two readings ([evaluation results](epic-0-evaluation-results.md), "The allowance used"):

- **The allowance used:** both per cents before and after, with their reset times. It is the account's change, not the run's, so the record says whether other sessions were running. A row whose limit reset inside the hour has no usable difference, and the record says so.
- **Tokens per completed goal:** after the "gone" line, and at least a minute later, a tester runs `spikes/loop_tokens.py` on the app's session records of that run (that one session's file and its folder, never the whole folder of records) and the cut copy, on the machine where the records are. It prints totals only, never the session's text. Its four numbers for each completed goal are recorded. The records are not copied, kept or committed. (Owner, 2026-12-10: "Yes, totals only (Recommended)".)
- Otherwise it is recorded as **not measurable** for this run, with the reason the script prints. On the records: "no reply in the records carries the loop's mark"; the mark is on replies, "none of them between attached and gone"; the loop's replies "are in 2 record files" or "are of 2 main sessions"; "the loop's replies hold no give_order call", or fewer than the decision log's order_received lines. On the decision log: it "has no attached line", "has 2 attached lines" or "has no gone line after its attached line", or it holds times "that go back or are not of its file's date". The displays give no figure in its place: the plan's display shows a per cent of a plan limit, not tokens; it is for the whole account; and one per cent of a weekly limit is far coarser than one goal. Both readings are still recorded in full.
- With no completed goal in the run, tokens per completed goal is also not measurable.
- **The shift-left and override rates** are counted by hand from the same cut copy after the hour, by
  [AI decision measures](ai-decision-measures.md) (Proposed), sections 2 and 5. They ask nothing more of the owner while
  playing.

**Paper internals used** (contract, section 10; design, S0.2.5 criterion 5; target 0). From the repository's root, at the commit the server runs:

```
python spikes/paper_internals.py spikes/body-paper/src/main/java core/src/main/java
```

It prints each place, as `file:line: text`, and the count last. Exit status 0 is a count of 0; 1 is a count above 0; 2 is a missing or empty folder, so nothing was counted.

## The hand record

The owner fills it in, or says it aloud afterwards. Times are by the owner's own clock; the clocks' difference is written down before the hour ("The clocks").

| Field | Value |
|---|---|
| Date | |
| Commit the server ran | |
| The app and its version | |
| Model of the main conversation | |
| Permission mode of the session (from the start line) | |
| Other sessions on the account | Stopped / running |
| Plan limits before: where read (popover or Usage page); the 5-hour and the weekly per cent, each with its reset time; the time | |
| `/usage` Session block before: every figure; a line for the sub-agent, yes or no; the time | |
| Time the loop was started | |
| Each request that got "No AI is attached to Ranger.": the time, and whether before the hour or in it | |
| Each time anything was started again: the time, what, and why | |
| Approval prompts seen | None / how many, for which tool |
| Anything the app said (the trust dialog, how the sub-agent shows, what it said when it ended) | |
| Anything the companion did that surprised you, with the minute | |
| A server stop in the hour, with the time | None / the time |
| Time the first request was typed | |
| Time you stopped the loop | |
| Plan limits after: as before; a limit that reset inside the hour, which row | |
| `/usage` Session block after: every figure; a line for the sub-agent, or did the counts move by an hour's worth of calls; the time | |
| In your own words: did the companion feel responsive? | |

## Things to ask the owner afterwards, if they did not say

From earlier play and the evaluation. None is a pass line.

- Nothing is said in chat at the moment a request is typed with an AI attached; the first sign is the companion acting, or the line of the order. Did that feel broken?
- One request colouring the next: in the evaluation one run carried a count from one request into the next. The loop is one session with many requests.
- `/companion trade` opens the request screen only within the reach of a chest, 8.5 blocks, and a screen out of reach closes by itself (issue 115, Tested on a server without a person playing; see `known-issues.md`).
- A companion's work in hand and backlog are not kept across the owner's leaving or a server stop (known issues, LIM-5); their pack, health and hunger are.
- A player who types `/companion fresh` loses their companion's AI until they start it again. This is how the contract has it; it goes to the gate as an observation.

## The cases of the orders plan

The cases of [`manualTest_aiLoopOrders.md`](manualTest_aiLoopOrders.md) are played in S0.2.7 with the AI app as the caller, but they are not part of the pass line and are not staged during the hour: staging would break the owner's play. Each case's order is read from the hour's log where one of the owner's requests matches its words and its set-up. A case the hour did not meet is recorded "Not run in the hour".

## What is kept, and where

After the hour a tester copies, to a folder outside the repository, never committed:

- the decision-log file or files of the day, whole, **under the day files' own names** (`yyyy-mm-dd.jsonl`), because the script reads files in the order of their names and checks a line's date against the name; both files if the hour crossed 00:00 UTC;
- the cut copy of "Reading the log", in a folder of its own, with the same names;
- the server's log for the hour;
- the owner's hand record;
- both outputs of the measures' script, whole.

The decision log holds the owner's player ID, positions and the words of every request (contract, section 5). None of it goes into a commit, an issue or a pull request.

## What the results hold

`docs/epic-0-hour-results.md`, public: the date; the app and its version; the permission mode of the session; the commit; the tool words' version (the `version` in `ai/loop-tools.json` at that commit); the model the orders reported (the `model` of the `order_received` lines, self-reported); the count of requests and how each ended, as numbers; the pass line's verdict with each break's time into the hour, kind and cause (Verified from the log, or Hypothesis, said which); the measures above, each by the contract's definition, with "not measurable" and its reason where that is the truth; the restarts and prompts from the hand record; the cases of the orders plan the hour met; the observations for the gate; and the owner's words on whether the companion felt responsive, quoted with their date.

Hours of play run from `attached` to `gone`, so they will be over 1 for the hour (the minutes before the first request and after the stop count). Say so beside decisions per hour.

Of the owner's allowance it holds only the hour's own two readings, as the owner chooses to record them: no other per cent or reset time, and not the name of the owner's subscription. It holds no player's name or ID, no world's name, no coordinates, no file path and no request's words: a request is named by its number in the hour and the order word it got. If the owner wants a request quoted, the owner says so.

The results are **Tested** when the log has been read by two readers with the same counts. The pass line's verdict is a fact from the log. Recorded results are not rewritten: a second hour is a second record beside the first.

## Cases

Each case is recorded in the results from the log. Whoever reads fills in the Result column.

| ID | Set-up | Steps | Expected | Result |
|---|---|---|---|---|
| HR-01 | The check before the hour ticked in full. The owner joined the test server (a copy of a played world made that day), and the companion stands within 16 blocks of them: made by playing, the join made the companion. The allow rule is in the owner's own settings, put there by the owner | 1. The owner starts the app with the package, in `manual` mode (step 3). 2. The owner reads the allowance (the plan's two per cents and `/usage`) and runs `/hallonia:companion`. 3. The owner makes the first request that does not get "No AI is attached to Ranger.", within 10 minutes. 4. The owner plays 60 minutes, a request every 2 to 3 minutes. 5. The owner plays to minute 62, asking nothing, and stops the loop. 6. The owner waits for the game's "gone" line. 7. A tester keeps the files and makes the cut copy. 8. The script is run on the cut copy and the whole copy, and the counts of "Reading the log" are made | On the cut copy: the owner did not restart the loop, and every request was answered within 120 seconds of its time: the script's list of breaks is empty inside the hour, the restarts are 0, the owner's hand record names no restart, and no `companion_ended` line is in the log from the first request to minute 62. If not, the hour fails, and each break is recorded with its time into the hour, kind and cause (design, S0.2.7 criterion 1) | |
| HR-02 | The kept log and the hand record of the hour | For each break found, find its cause from the log's lines around it (the `gone` and its `why`; the `event_sent` with no `order_received`; an `event_dropped` and its `why`; a `companion_ended` and its `why`; a `server_busy` line) and from the hand record (an approval prompt; a server stop; the allowance ran out; the app was closed) | Every break has its time into the hour, its kind and its cause, each named Verified from the log or Hypothesis. With no break, "no breaks" is the record (design, S0.2.7 criterion 2) | |
| HR-03 | The kept log, the script's whole output for the hour's files, and the allowance readings | Record each measure of "Reading the log" for the run, by the contract's definition, with the Paper internals count at the commit | Each of the measures is recorded, with "not measurable" and its reason where that is the truth (design, S0.2.7 criterion 3; S0.2.5 criteria 2, 3 and 5). Hours to move to the next Minecraft release: not measured by the hour (S0.2.5 criterion 6) | |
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
| Permission mode of the session | |
| Requests in the 60 minutes; the longest gap between two; beside them, the hand record's count of requests that got "No AI is attached to Ranger." | |
| Requests answered; dropped by an order the owner typed (named apart); each break | |
| The pass line's verdict | |
| Restarts: in the log; in the hand record | |
| Approval prompts seen | |
| `companion_ended` lines from the first request's `t` to 62 minutes after it, each with its `why`; a server stop in the hour | |
| Time went back in the log (what was left out, named) | |
| Read by (the two readers) and whether their counts agree | |
