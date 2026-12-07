# Manual test plan: a request becomes an order

What a person checks in a game client for story S0.2.2 of the [Epic 0 design](epic-0-proof-of-direction.md): the owner types `/companion ask <words>`, the AI answers with one order through `give_order`, and the companion does what the same typed command does. The server checks (`loop_ask_*`, `loop_ai_order_*` and the others in the [spike's README](../spikes/body-paper/README.md#ai-loop-endpoint)) prove the same rules with stand-in players; they cannot show what a player sees in chat or how the companion moves in a played world.

- **Covers:** asking with no AI attached and with one; each order word (`follow`, `hold`, `gather`, `resume`, `NO_CHANGE`); a request that changes nothing; a word outside the list; an order typed while the AI waits; an AI order made late by a typed one; asking with no words.
- **Test rig:** the Paper body spike in demo mode on the test server, on a copy of a played world ([how to run it](../spikes/body-paper/README.md#visual-demo)), with an unmodded client. The companion is called "Ranger". The endpoint's port is the server's `ai-loop.port`, 25580 unless its settings file says otherwise.
- **Caller:** the AI's side is played by [`spikes/body-paper/play_the_ai.py`](../spikes/body-paper/play_the_ai.py), run on the server's machine. It calls 127.0.0.1 only. Each result names it as the caller. In S0.2.7 the same cases are played with the AI app as the caller: the steps stay the same, and where a step starts the script with an order, the app is left to choose; each request's words ask for the order the script sends, so the app is expected to send that order.
- **Does not cover:** two players online, or the `ai-loop.owner` setting (the server checks `loop_two_players_no_owner_setting` and `loop_owner_setting_names_one`; a second client would be needed); the AI going away (S0.2.4); the decision log (S0.2.5).
- **Naming:** `docs/manualTest_<testname>.md`; this one is `aiLoopOrders`.

## How to run the caller

From the repository root, on the server's machine, in a terminal of its own:

```
python spikes/body-paper/play_the_ai.py <word> [--kind wood|crops] [--count N]     waits for the next event, then sends <word> for it
python spikes/body-paper/play_the_ai.py --wait                                     only waits, and prints the event
python spikes/body-paper/play_the_ai.py <word> --event <event id>                  sends <word> for that event, without waiting
python spikes/body-paper/play_the_ai.py --status                                   prints get_status
```

Add `--port <n>` if the server's `ai-loop.port` is not 25580. The script prints every answer the game gives. A wait call answers "nothing yet" after 45 seconds; the script then waits again, so start it before typing the request and leave it running.

"Attached" (contract, section 4) starts with the first wait call the endpoint receives, and until S0.2.4 nothing ends it while the server runs. So AO-01 needs a server started since the last wait call; every other case needs one wait call to have come first, which the script's own waiting gives.

## Where it stands

None of these cases has been played.

| Result | Cases |
|---|---|
| Not run | 13 |
| **Total** | **13** |

## Cases

Every case starts with the player standing in the world, Ranger beside them on `follow`, with nothing in hand and nothing waiting, unless its set-up says otherwise. That start is made by playing: join, and type `/companion follow` if Ranger was left on hold, `/companion drop` if anything waits.

| ID | Set-up | Steps | Expected | Result |
|---|---|---|---|---|
| AO-01 | The server started, and no wait call made since: the caller not yet run (made by restarting the server) | 1. Type `/companion ask follow me`. 2. Type it again. 3. Run the caller with `--wait` and leave it for 45 seconds | Each request gets one chat line: "No AI is attached to Ranger." Nothing else is said. The caller prints `{"nothing_yet": true, "companion": "here"}` after 45 seconds: neither request was kept | Not run |
| AO-02 | As every case | 1. Run the caller with `--wait`. 2. Type `/companion ask   stay here while I look around  ` (spaces at both ends) | The caller prints a `request` event: `words` is `{"text": "stay here while I look around", "from": "owner", "cut": false}`, with an `event_id`, a `version` and a snapshot of Ranger where it stands. No chat line at all | Not run |
| AO-03 | Ranger on hold beside the player (made by typing `/companion hold`) | 1. Run the caller with `follow`. 2. Type `/companion ask come with me`. 3. Walk 10 blocks away | The caller prints the event, then `give_order` answered with `outcome` `done`, `effects` `[]`, `said_to_owner` `[]`. No chat line. Ranger walks after the player | Not run |
| AO-04 | As every case | 1. Run the caller with `hold`. 2. Type `/companion ask wait here`. 3. Walk 10 blocks away | `outcome` `done`, no chat line. Ranger stays where it stood | Not run |
| AO-05 | Trees within 16 blocks of the player, found in the world | 1. Run the caller with `gather --kind wood --count 4`. 2. Type `/companion ask fetch four logs` | `outcome` `started`. One chat line, the typed command's: "Ranger will gather 4 logs from trees within 16 blocks of you. It takes only a tree it can take whole, and replants it. /companion follow brings it back to you and sets the job aside until /companion resume." `said_to_owner` holds that same line. Ranger goes to a tree and fells it | Not run |
| AO-06 | Trees within 16 blocks, found in the world. Ranger gathering wood (made by typing `/companion gather wood 8`), with at least one log taken | 1. Run the caller with `hold`. 2. Type `/companion ask stop and wait here` | `outcome` `done`, `effects` `["job_set_aside"]`. One chat line, "Ranger has put gathering wood aside..." with what it has done so far, the same line `/companion hold` gives; `said_to_owner` holds it. Ranger stops and stands | Not run |
| AO-07 | AO-06's state: gathering wood set aside, made by playing AO-06's steps first if it was not just played | 1. Run the caller with `resume`. 2. Type `/companion ask go back to the wood` | `outcome` `resumed`, the version one above the event's. One chat line: "Ranger is back to gathering wood." Ranger goes back to the trees | Not run |
| AO-08 | As every case: nothing waiting | 1. Run the caller with `resume`. 2. Type `/companion ask carry on with what you were doing` | `outcome` `nothing_waiting`, the version unchanged from the event's: an order that comes to nothing raises none. One chat line: "Nothing waits: Ranger has no jobs set aside." | Not run |
| AO-09 | As every case | 1. Run the caller with `NO_CHANGE`. 2. Type `/companion ask nice weather today` | `outcome` `no_change`, the version unchanged from the event's. One chat line: "Ranger heard you and carries on as before." `said_to_owner` holds that line. Ranger goes on following | Not run |
| AO-10 | As every case | 1. Run the caller with `come`. 2. Type `/companion ask come here` | `outcome` `refused_unknown_word`. No chat line. Ranger goes on following, as before | Not run |
| AO-11 | As every case | 1. Run the caller with `--wait`. 2. Type `/companion hold`. 3. Walk 10 blocks away. 4. Wait for the caller | Ranger stops in the same moment the command is typed and stays put. The caller prints nothing until its 45 seconds are up, then `{"nothing_yet": true, "companion": "here"}`: the typed order needed no AI | Not run |
| AO-12 | As every case | 1. Run the caller with `--wait`. 2. Type `/companion ask follow me`, and note the `event_id` the caller prints. 3. Type `/companion hold`. 4. Run the caller with `follow --event <that id>` | `outcome` `refused_stale`, with the version one above the event's. No chat line. Ranger stays on hold | Not run |
| AO-13 | As every case | 1. Type `/companion ask` with nothing after it | One chat line: "/companion ask <words>". Nothing reaches the AI | Not run |
