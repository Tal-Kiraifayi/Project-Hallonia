# Manual test plan: the game asks

What a person checks on a running server for story S0.2.3 of the [Epic 0 design](epic-0-proof-of-direction.md): with an AI driving the companion, the game asks it when its rules do not settle what to do. After the interval of `ai-loop.nudge-minutes` with no event, the AI gets `timer` (spike E-06, row 13). When an errand ends with nothing waiting, the AI gets `goal_finished` (row 6). The server checks (`loop_goal_finished_*` and the others in the [spike's README](../spikes/body-paper/README.md#ai-loop-endpoint)) prove row 6 with stand-in players. The server check `loop_timer_reaches_the_waiting_ai` proves row 13 on the game side, from the once-a-second question to the `timer` at a wait call, on a loop it builds with a 2-second interval: a loop built from settings cannot have an interval under a minute. What no server check shows is the server's scheduler running the clock's task (known issue TD-8); case GA-01 is where the clock is seen end to end, with the interval the settings give.

- **Covers:** the `timer` event after the interval on a server left alone; the `goal_finished` event of a gather that reaches its count, with its words as the chat lines.
- **Test rig:** the Paper body spike in demo mode on the test server, on a copy of a played world ([how to run it](../spikes/body-paper/README.md#visual-demo)), with an unmodded client. The companion is called "Ranger". The endpoint's port is the server's `ai-loop.port`, 25580 unless its settings file says otherwise. `ai-loop.nudge-minutes` is left at its default, 5.
- **Caller:** the AI's side is played by [`spikes/body-paper/play_the_ai.py`](../spikes/body-paper/play_the_ai.py), run on the server's machine. It calls 127.0.0.1 only. Each result names it as the caller.
- **Does not cover:** row 14, which nothing in play reaches (its unit tests and `loop_no_row_for_an_order_is_logged`); two players or the `ai-loop.owner` setting (`loop_owner_setting_other_players_gather_raises_nothing`); the AI going away (S0.2.4).
- **Naming:** `docs/manualTest_<testname>.md`; this one is `aiLoopGameAsks`.

## How to run the caller

From the repository root, on the server's machine, in a terminal of its own:

```
python spikes/body-paper/play_the_ai.py --wait
```

Add `--port <n>` if the server's `ai-loop.port` is not 25580. The script waits, asking again after each "nothing yet" (every 45 seconds), and prints the first event the game sends, then stops. It sends no order. "Attached" (loop contract, section 4) starts with its first wait call.

## Where it stands

| Result | Cases |
|---|---|
| Not run | 2 |
| **Total** | **2** |

## Cases

The expected values come from the loop contract: section 2 for the kinds and their fields (`timer` has none; `goal_finished` has `errand`, `reason_code`, `reason` and `tally`, the last two the words the owner is told), and section 8 for the interval (`ai-loop.nudge-minutes`, 5, counted from the AI's attaching and again from each event delivered).

| ID | Set-up | Steps | Expected | Result |
|---|---|---|---|---|
| GA-01 | The test server freshly started from the build under test, on a copy of a played world, so that no AI has attached since it started. `ai-loop.nudge-minutes` not set (5). | 1. Join, and wait until Ranger stands beside you. 2. Note the time, then start `play_the_ai.py --wait`. That is its first wait call. 3. Leave the game alone: type nothing, give no order, and stand still. 4. Read what the script prints, and the chat. | Before the 5-minute mark the script prints only "nothing yet" answers, one about every 45 seconds, and no event. Within 5 minutes and 5 seconds of the first wait call it prints one event with `"kind": "timer"`, a snapshot, and no other fields beyond the event's own (`event_id`, `made_at`, `version`). The chat shows nothing new from Ranger for the timer. If the script is left running, it stops after its 20 wait calls, about 15 minutes in. | Not run |
| GA-02 | The test server running on a copy of a played world, with a tree that Ranger may take found in the world within 16 blocks of you: a straight trunk of 6 logs or fewer, with nothing a player put on it. | 1. Join, and wait until Ranger stands beside you. 2. Type `/companion backlog` and see "Nothing waits: Ranger has no jobs set aside." 3. Start `play_the_ai.py --wait`. 4. Type `/companion gather wood 2`. 5. Wait until Ranger stops and the chat says why. 6. Read what the script prints. | The chat shows the started line, then the stop line, which begins "Ranger has stopped gathering wood: they have the logs you asked for. They picked up N logs.", N being 2 or more, as Ranger finishes the tree they started. The script prints one event with `"kind": "goal_finished"`, `"errand": "gather wood"`, `"reason_code": "count_reached"`, `"reason": "they have the logs you asked for"`, and `"tally"` word for word the rest of the stop line after that reason and its full stop, beginning "They picked up N logs." with the same N. The chat shows nothing more from Ranger after the stop line. | Not run |
