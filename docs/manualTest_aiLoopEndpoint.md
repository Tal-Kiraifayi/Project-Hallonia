# Manual test plan: the AI loop's endpoint at server start

What a person checks by starting a real server and joining it, for story S0.2.1 of the [Epic 0 design](epic-0-proof-of-direction.md), criteria 10 and 11. The server checks (`loop_off_opens_no_port`, `loop_port_taken_server_runs_on`) run the plugin's own start method for the loop inside a running check server; they cannot show a real server start, which is what both criteria are about ("when the server starts").

- **Covers:** the endpoint turned off by its setting, and its port already taken, each at a real server start, and that the companion still obeys typed orders.
- **Test rig:** the Paper body spike in demo mode, on a copy of a played world ([how to run it](../spikes/body-paper/README.md#visual-demo)), with an unmodded client. The companion is called "Ranger".
- **Does not cover:** an AI app calling the endpoint (S0.2.7), or anything the [headless checks](../spikes/body-paper/README.md#results) prove.
- **Naming:** `docs/manualTest_<testname>.md`; this one is `aiLoopEndpoint`.

## Where it stands

Both cases were run once on 2026-12-07 on `7ef1e3e`, the head of pull request 73 after its first fix round, by the orchestrator session driving the client, with the server run from that build. Both passed.

| Result | Cases |
|---|---|
| Pass | 2 |
| **Total** | **2** |

## Cases

| ID | Set-up | Steps | Expected | Result |
|---|---|---|---|---|
| EP-01 | In the plugin's data folder, `config.yml` holds `ai-loop:` with `enabled: false`. Nothing else holds the endpoint's port (25580) | 1. Start the server. 2. Read its log. 3. Check what listens on 25580. 4. Join, type `/companion come`, `/companion hold`, move 8 blocks, read Ranger's position, type `/companion follow`, read Ranger's and the player's positions | The server comes up. Its log has the off line naming the port. Nothing listens on 25580. Ranger stays put on hold and comes along on follow | **Pass**, `7ef1e3e`, 2026-12-07. Log: `SPIKE\|ai-loop\|off\|ai-loop.enabled is false; port 25580 not opened`. Nothing listened on 25580. On hold Ranger stayed at x -666.5 while the player moved from -668.2 to -660.2; ten seconds after follow it stood at x -662.7, about 2.5 blocks from the player |
| EP-02 | No `config.yml` (every setting at its default). Another process listens on 127.0.0.1:25580 before the server starts | The same steps as EP-01 | The server comes up. Its log has the port-taken line naming the port. Ranger stays put on hold and comes along on follow | **Pass**, `7ef1e3e`, 2026-12-07. Log: `SPIKE\|ai-loop\|not started\|port 25580: Address already in use: bind`. Only the other process listened on 25580. On hold Ranger stayed at x -662.5 while the player moved to -652.2; ten seconds after follow it stood at x -654.7, about 2.5 blocks from the player |

Notes from the run:
- At each join Ranger had been left 135 to 138 blocks from where the player came in, and said once that it could not keep up, as it does on `main`. `/companion come` fetched it before the orders were tried.
- The other process in EP-02 was a small script that opens the port and answers nothing.
- After the run the setting file was removed, the other process stopped, and the server was given back the build of `main`.
