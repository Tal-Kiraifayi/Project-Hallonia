# Manual test plan: the AI goes away

What a person checks on a running server for story S0.2.4 of the [Epic 0 design](epic-0-proof-of-direction.md): "As the owner, my companion keeps working when the AI app closes." Criterion 1 is played here as case AG-01; criterion 3 is recorded here as AG-02. Criterion 2 (one line when an attached AI goes, none when no AI was ever attached) is proven by the server checks `loop_attached_ai_gone_tells_the_owner_once` and `loop_never_attached_no_gone_line` ([spike README](../spikes/body-paper/README.md#ai-loop-endpoint)); AG-01 sees its line in a client too.

- **Covers:** the AI app closed mid-play, with the companion holding an order the AI gave; the owner's line when the AI has gone; typed orders and requests while it is gone; opening the app again and getting the loop back, and whether the server had to be restarted for it.
- **Test rig:** the Paper body spike in demo mode on the test server, on a copy of a played world ([how to run it](../spikes/body-paper/README.md#visual-demo)), with an unmodded client. The companion is called "Ranger". The endpoint's port is the server's `ai-loop.port`, 25580 unless its settings file says otherwise; `ai-loop.gone-after-seconds` is left at its default, 120.
- **Caller:** the AI app, Claude Code, with the repository's package [`ai/claude-code`](../ai/claude-code/README.md), on the server's machine. Whoever drives the client and the app is "a tester".
- **The owner's conditions for attaching the app (2026-12-08, "A").** The app may be attached to the test server for this plan's two cases, and for a short rehearsal of S0.2.7's hour, and for nothing else. The package is loaded from the repository for one run, on the cheapest model tier, for a few minutes each time, on the build the test server runs. The tester writes nothing to anyone's settings: if the app asks to approve a tool, the tester stops and records that. Runs are kept short, and the owner is at the machine where possible. Each use is recorded: who started it ("a tester"), when, for how long, on which commit, and what it cost by the app's own figure. Nothing is scheduled or left running.
- **Does not cover:** the decision log's `gone` and `attached` lines (S0.2.5); the hour itself (S0.2.7), which stays the owner's own proof; `stop` sent by the AI (the server check `loop_stop_over_http`); two players online.
- **Naming:** `docs/manualTest_<testname>.md`; this one is `aiLoopGone`.

## Expected values

From the design and the loop contract (section 4, N3, N7 and N10):

- The owner's line when an attached AI goes away is "Ranger's AI has gone. They keep their last order." (the design, open point f2; the owner's words of 2026-12-06 in the form the owner confirmed on 2026-12-08, "They/them (Recommended)"). It comes once for each time the AI goes.
- The AI counts as gone 120 seconds after its last wait call arrived, once no wait call is open. The package's AI makes a wait call that lasts up to 45 seconds and calls again as soon as it has answered, so after the app is closed the line comes between about 75 and 121 seconds later.
- While gone, the companion keeps their last order and their game-side behaviour (decision 4); a request typed gets "No AI is attached to Ranger." (open point a2); a typed order works at once, as with no AI.
- Opening the app again and starting the loop attaches it again with its first wait call: nothing is said to the owner for that, and no server restart is needed by the design.

## Where it stands

| Result | Cases |
|---|---|
| Not run | 2 |
| **Total** | **2** |

## Cases

| ID | Set-up | Steps | Expected | Result |
|---|---|---|---|---|
| AG-01 | The test server freshly started from the build under test, on a copy of a played world; the build's commit noted. Open ground near where you join, found in the world, with room to walk 15 blocks away. The app's allow rule for the Hallonia tools (`mcp__plugin_hallonia_hallonia__*`) already in the settings of the account the app runs under, put there by the owner, not by the tester; the tester checks for it by reading, and changes nothing. | 1. Join, and wait until Ranger stands beside you. 2. On the server's machine, from the repository's root, start the app with the package loaded for this run only and the cheapest model tier: `claude --plugin-dir ai/claude-code --model claude-haiku-5-5`. Note the time. If the app asks to approve anything at any step, stop here and record it. 3. In the app, run `/hallonia:companion`, and read its one line. 4. In the game, type `/companion ask stay here while I look around`, and wait up to 2 minutes for the chat. 5. Walk 15 blocks away and back; see that Ranger stays. 6. Read the app's own cost figure for this session, then close the app entirely (its window, or the terminal it runs in). Note the time to the second. 7. Walk 15 blocks away and stand there, typing nothing, for 3 minutes; watch the chat and Ranger. 8. Type `/companion ask come here`. 9. Type `/companion follow`, and walk a few blocks. | Step 3: the app says in one line that the companion's AI is running and that you talk to your companion with `/companion ask <words>`. Step 4: within 2 minutes Ranger is given `hold` and stays put; with no job in hand, a `hold` tells the owner nothing, so the chat shows nothing new from Ranger. Step 5: Ranger stays where they were. Step 7: Ranger still stays where they were and does not follow you; they are not removed and do not walk off. Between about 75 and 121 seconds after the app was closed, the chat shows "Ranger's AI has gone. They keep their last order." once, and it does not come again in the rest of the 3 minutes. Step 8: the chat shows "No AI is attached to Ranger." and Ranger does not move. Step 9: Ranger follows you at once. Record: the commit, when the app was started and closed, how long it ran, the time the line came, and the cost the app gave. | |
| AG-02 | Straight after AG-01, on the same server, which is not restarted; Ranger following you after AG-01's step 9. The allow rule as in AG-01. | 1. Start the app again as in AG-01, step 2, and note the time. Stop and record if it asks to approve anything. 2. In the app, run `/hallonia:companion`. 3. In the game, type `/companion ask stay here`, and wait up to 2 minutes for the chat. 4. Walk 15 blocks away and back. 5. Read the app's own cost figure, then close the app. 6. Write down, in order, every step you had to take to get the loop back, beyond steps 1 and 2, and whether the server had to be restarted. | Steps 1 and 2 are all it takes: nothing is said to the owner when the loop starts again. Step 3: within 2 minutes Ranger is given `hold` and stays put, and the chat shows nothing new from Ranger; step 4: Ranger stays where they were. The server is not restarted. If a restart, or any other step, was needed, that is the finding: it is written down for the gate and does not fail the story (criterion 3). Record: the commit, when the app was started and closed, how long it ran, the steps taken, whether the server was restarted, and the cost the app gave. | |

## Record of criterion 3

Filled in when AG-02 is played.

| Field | Value |
|---|---|
| Played by | a tester |
| Date and time | |
| Commit | |
| Steps the owner had to take to get the loop back | |
| Server restarted | |
| How long the app ran (AG-01, AG-02) | |
| Cost by the app's own figure (AG-01, AG-02) | |
