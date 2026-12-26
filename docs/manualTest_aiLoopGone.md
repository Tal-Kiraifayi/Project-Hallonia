# Manual test plan: the AI goes away

What a person checks on a running server for story S0.2.4 of the [Epic 0 design](epic-0-proof-of-direction.md): "As the owner, my companion keeps working when the AI app closes." Criterion 1 is played here as case AG-01; criterion 3 is recorded here as AG-02. Criterion 2 (one line when an attached AI goes, none when no AI was ever attached) is proven by the server checks `loop_attached_ai_gone_tells_the_owner_once` and `loop_never_attached_no_gone_line` ([spike README](../spikes/body-paper/README.md#ai-loop-endpoint)); AG-01 sees its line in a client too.

- **Covers:** the AI app closed mid-play, with the companion keeping an order the AI gave; the owner's line when the AI has gone; typed orders and requests while it is gone; opening the app again and getting the loop back, and whether the server had to be restarted for it.
- **Test rig:** the Paper body spike in demo mode on the test server, on a copy of a played world ([how to run it](../spikes/body-paper/README.md#visual-demo)), with an unmodded client. The companion is called "Ranger". The endpoint's port is the server's `ai-loop.port`, 25580 unless its settings file says otherwise; `ai-loop.gone-after-seconds` is left at its default, 120.
- **Caller:** the AI app, Claude Code, with the repository's package [`ai/claude-code`](../ai/claude-code/README.md), on the server's machine. Whoever drives the client and the app is "a tester".
- **The owner's conditions for attaching the app (2026-12-08, "A").** The app may be attached to the test server for this plan's two cases, and for a short rehearsal of S0.2.7's hour, and for nothing else. The package is loaded from the repository for one run, on the cheapest model tier, for a few minutes each time, on the build the test server runs. The tester writes nothing to anyone's settings: if the app asks to approve a tool, the tester stops and records that. Runs are kept short, and the owner is at the machine where possible. Each use is recorded: who started it ("a tester"), when, for how long, on which commit, and what it cost by the app's own figure. Nothing is scheduled or left running.
- **Does not cover:** the decision log's `gone` and `attached` lines (S0.2.5); the hour itself (S0.2.7), which stays the owner's own proof; `stop` sent by the AI (the server check `loop_stop_over_http`); two players online.
- **Naming:** `docs/manualTest_<testname>.md`; this one is `aiLoopGone`.

## Expected values

From the design and the loop contract (section 4, N3, N7 and N10):

- The owner's line when an attached AI goes away is "Ranger's AI has gone. They keep their last order." (the design, open point f2; the owner's words of 2026-12-06 in the form the owner confirmed on 2026-12-08, "They/them (Recommended)"). It comes once for each time the AI goes.
- The AI counts as gone 120 seconds after its last wait call arrived, once no wait call is open. The package's AI makes a wait call that lasts up to 45 seconds and calls again as soon as it has answered, so the line comes no later than about 121 seconds after the app is closed: about 75 seconds at the soonest when a wait call was open at the close, and sooner only by the time since the last call was answered when it was closed between two calls.
- While gone, the companion keeps their last order and their game-side behaviour (decision 4); a request typed gets "No AI is attached to Ranger." (open point a2); a typed order works at once, as with no AI.
- Opening the app again and starting the loop attaches it again with its first wait call: nothing is said to the owner for that, and no server restart is needed by the design.

## Where it stands

| Result | Cases |
|---|---|
| Pass | 2 |
| **Total** | **2** |

## Reading the companion's order

Neither the chat nor the server's log names the order the AI gives: a `follow` or `hold` to a companion with no job in hand tells the owner nothing, and the decision log (since S0.2.5) records the word the AI gave and its outcome, not the order the companion is under. So the order is read from the game's own snapshot. On the server's machine, from the repository's root, run:

```
python spikes/body-paper/play_the_ai.py --status
```

Add `--port <n>` if the server's `ai-loop.port` is not 25580. It calls `get_status`, which changes nothing and attaches no AI (the loop contract, sections 1 and 4). The order is the snapshot's `"order"` under `"companion"`: `follow` or `hold`. The cases call the order read after the AI's answer "that order", and record it. With `follow`, Ranger walks after you; with `hold`, they stay where they are.

## Cases

| ID | Set-up | Steps | Expected | Result |
|---|---|---|---|---|
| AG-01 | The test server freshly started from the build under test, on a copy of a played world; the build's commit noted. Open ground near where you join, found in the world, with room to walk 15 blocks away. | 1. Join, and wait until Ranger stands beside you. 2. On the server's machine, check, by reading only, that the settings of the account the app runs under (`~/.claude/settings.json`, under `permissions.allow`) hold the allow rule `mcp__plugin_hallonia_hallonia__*`, put there by the owner. Change nothing; if it is missing, stop and record that. 3. From the repository's root, start the app with the package loaded for this run only and the cheapest model tier: `claude --plugin-dir ai/claude-code --model claude-haiku-5-5`. Note the time. If the app asks to approve anything at any step, stop there and record it. 4. In the app, run `/hallonia:companion`, and read its one line. 5. In the game, type `/companion ask stay here while I look around`, and wait up to 2 minutes. 6. Read the order as "Reading the companion's order" says, and record it: that order. 7. Walk 15 blocks away and back, watching Ranger. 8. Read the app's own cost figure for this session, then close the app entirely (its window, or the terminal it runs in). Note the time to the second. 9. Walk 15 blocks away and stand there, typing nothing, for 3 minutes; watch the chat and Ranger. 10. Type `/companion ask come here`. 11. Read the order again. 12. Type `/companion follow`, and walk a few blocks. | Step 4: the app says in one line that the companion's AI is running and that you talk to your companion with `/companion ask <words>`. Step 6: within the 2 minutes of step 5 the AI has given an order: the snapshot's order is `follow` or `hold`. Step 7: Ranger carries out that order. Step 9: Ranger still carries out that order (with `follow` they come after you, with `hold` they stay where they were); they are not removed. No later than about 121 seconds after the app was closed (about 75 seconds at the soonest if a wait call was open at the close, sooner only by the time since the last call was answered if it was closed between two), the chat shows "Ranger's AI has gone. They keep their last order." once, and it does not come again in the rest of the 3 minutes. Step 10: the chat shows "No AI is attached to Ranger." and nothing about Ranger changes. Step 11: the order is still that order. Step 12: Ranger follows you at once. Record: the commit, that order, when the app was started and closed, how long it ran, the time the line came, and the cost the app gave. | Pass, 2026-12-09, `86f3a72`, by a tester. Step 4: the one line as expected. Step 6: that order was `hold`, read 30 s after the first request (13 s after the second). Step 7: Ranger stayed where they were. Step 9: Ranger kept `hold` and was not removed; the line came 88 s after the app was closed, once, and not again in the 3 minutes. Step 10: "No AI is attached to Ranger.", and the order stayed `hold`. Step 12: Ranger followed at once. One departure: step 5's request was typed twice, 17 s apart, because a request gets no line in the chat and the first looked lost; the server's log shows both, and the order read was `hold`. The app asked to approve nothing. |
| AG-02 | The test server running the build under test, on a copy of a played world, with no AI attached and the server not restarted since an AI app was last closed: AG-01 played on it just before is one way to get there. Open ground found in the world, with room to walk 15 blocks away. | 1. Join if you are not in the game, and wait until Ranger stands beside you. 2. On the server's machine, check, by reading only, that the settings of the account the app runs under (`~/.claude/settings.json`, under `permissions.allow`) hold the allow rule `mcp__plugin_hallonia_hallonia__*`, put there by the owner. Change nothing; if it is missing, stop and record that. 3. From the repository's root, start the app with the package loaded for this run only and the cheapest model tier: `claude --plugin-dir ai/claude-code --model claude-haiku-5-5`. Note the time. If the app asks to approve anything at any step, stop there and record it. 4. In the app, run `/hallonia:companion`, and read its one line. 5. In the game, type `/companion ask stay here while I look around`, and wait up to 2 minutes. 6. Read the order as "Reading the companion's order" says, and record it: that order. 7. Walk 15 blocks away and back, watching Ranger. 8. Read the app's own cost figure, then close the app. 9. Write down, in order, every step you had to take to get the loop back beyond steps 3 and 4, and whether the server had to be restarted. | Steps 3 and 4 are all it takes: the app says in one line that the companion's AI is running, and nothing is said to the owner in the game when the loop starts again. Step 6: within the 2 minutes of step 5 the AI has given an order: the snapshot's order is `follow` or `hold`. Step 7: Ranger carries out that order. The server is not restarted. If a restart, or any other step, was needed, that is the finding: it is written down for the gate and does not fail the story (criterion 3). Record: the commit, that order, when the app was started and closed, how long it ran, the steps taken, whether the server was restarted, and the cost the app gave. | Pass, 2026-12-09, `86f3a72`, by a tester, straight after AG-01 on the same server. Steps 3 and 4 were all it took: the one line as expected, and nothing said in the game when the loop started again. Step 6: that order was `hold` (it had been `follow`), read 7 s after the request. Step 7: Ranger stayed where they were. The server was not restarted. The app asked to approve nothing. |

## Record of criterion 3

Played on 2026-12-09, by a tester.

| Field | Value |
|---|---|
| Played by | a tester |
| Date and time | 2026-12-09: AG-01 started 16:37:01, closed 16:39:38; AG-02 started 16:43:48, closed 16:44:31 |
| Commit | `86f3a72` |
| Steps the owner had to take to get the loop back | None beyond steps 3 and 4 |
| Server restarted | No |
| How long the app ran (AG-01, AG-02) | 2 min 37 s; 43 s |
| Cost by the app's own figure (AG-01, AG-02) | Not read for either: the app showed no cost figure while it ran or when it closed |
