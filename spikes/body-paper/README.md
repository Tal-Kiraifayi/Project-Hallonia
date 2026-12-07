# Spike: companion body on Paper

Throwaway code. It repeats the [NeoForge body spike](../body-neoforge/README.md) through the real Paper API, to answer one question: can a vanilla mannequin do what a Hallonia companion needs using only Paper's public API?

- **Run on:** Paper 26.3 build 273 (stable), headless, 2026-12-02. The first twelve runs of the body checks were made on 2026-12-02 and 2026-12-03, the last seven on 2026-12-03; later runs are in the run history under [Results](#results). Every check gave the same result on each run it was in, except the blaze (no hit landed in 2 runs of 12) and the vex (1 run of 12).
- **Public API only:** the Gradle build compiles against `paper-api` and not the server jar, so any use of server internals fails the build. It builds clean.
- **Three layers, kept apart by the build:** `core` (rules with no game class, compiled with nothing on the classpath), the Paper adapter and demo (`src/main`), and the check harness with the plugin's entry point (`src/headless`). Why, and what is still to come: [decision 1](../../docs/decisions/0001-core-module-now-port-types-later.md).
- **Not covered by the headless checks:** anything a person has to see (leg animation, arm swing, skin, inventory screen). Since run 12 the demo companion's own rules run headless with a stand-in owner (see [Demo companion with a stand-in owner](#demo-companion-with-a-stand-in-owner)), so what is left for a person is how it looks. The [visual demo](#visual-demo) is for that. The owner has looked (2026-12-03), and the results are kept in the [manual test plan](../../docs/manualTest_companionBody.md). Still open there: smoothness of movement, jumping, walking to a far owner, fighting back, being punched, and the shield, eating, sleep, slime damage and safer return added on 2026-12-03.
- **V2 behaviours (2026-12-04):** hunger, crafting and smelting, and gathering were built on the branch `feature/v2-behaviours`, merged into `main` the same day (pull request 1), and are Tested headless (61 checks when merged; 72 as of 2026-12-05, in [Hunger](#hunger), [Crafting and smelting](#crafting-and-smelting) and [Gathering](#gathering)). None of it has been seen in a client. Each has its own manual test plan: [hunger](../../docs/manualTest_companionHunger.md), [crafting](../../docs/manualTest_companionCrafting.md), [gathering](../../docs/manualTest_companionGathering.md).
- **Version note:** both spikes run on Minecraft 26.3 since 2026-12-04. The NeoForge spike first ran on 26.1.2; its numbers were the same there.

## How to run

1. Put `paper-26.3-273.jar` in `server/` (from papermc.io; sha256 `2279e4e07120679c8847eee24565b37494b8189b7fd9f33767a3757f2f041364`).
2. In `server/`, run `java -Dpaperclip.patchonly=true -jar paper-26.3-273.jar` once. Paper downloads Mojang's 26.3 server jar and unpacks its libraries.
3. Accept the Minecraft EULA: `eula=true` in `server/eula.txt`.
4. Add the settings files listed below to `server/`.
5. From Git Bash in this folder: `./gradlew check headlessChecks`.

That one command builds the three layers, runs the core's unit tests, puts the plugin in `server/plugins`, starts the server, and judges the run. It ends with `AS EXPECTED` and exit status 0 only if the results match [expected-results.tsv](expected-results.tsv): every check passes except the known gaps listed there, the known gaps still fail, and the number of checks is as listed. Anything else is listed under `FAILED:` and the command fails.

| Command | What it does | Needs |
|---|---|---|
| `./gradlew check` | Builds the three layers and runs the core's unit tests | Java 25. No server. This is what CI runs. |
| `./gradlew headlessChecks` | The above, then every check in a real server, judged | The `server/` folder from steps 1 to 4, and Python |
| `./gradlew headlessChecks -PserverDir=<folder>` | The same against another server folder | A second server folder, see below |
| `./gradlew jar installPlugin` | Builds the plugin and puts it in `server/plugins` without running anything | The server must not be running: Windows locks the jar |

The server's own output of a headless run is in `build/headless-server.log`.

**The plugin does nothing until it is told which mode.** `-Dhallonia.spike.mode=checks` runs the checks, and the Gradle task passes it. `-Dhallonia.spike.mode=demo` starts the [visual demo](#visual-demo). With anything else, or nothing, it logs `SPIKE|not started` with the reason and touches no world: the checks build their arenas in the first world and stop the server, so they never run unasked.

`./gradlew headlessChecks -Plong` adds the one check that takes seven and a half minutes (45 spruce logs to charcoal).

**A second checkout.** In a git worktree, `bash copy-server.sh <an existing server folder> <port>` copies a working `server/` folder into it and gives it a port of its own. Builds and runs there then leave the first folder alone, so a demo server can stay up while the checks run elsewhere.

**The test server runs a played world.** `bash make-town-server.sh <an existing server folder> <a saved world folder> <port>` makes `<server folder>-town` beside the server folder, with a copy of the saved world in `town/`. The save is only read: the server runs the copy, and the copy can be thrown away and made again from the save. Close the game or server that owns the save while it is copied; a link to a world folder is refused, so that the copy is never the save itself. The copy starts with the plugin its source server had: after every rebuild, with the town server stopped, run `./gradlew jar installPlugin -PserverDir=server-town` before starting it. Start it as the [visual demo](#visual-demo) is started, in that folder and with `--world town`. Since 2026-12-05 this is the test server on `localhost:25598`: a companion is tried where people have built, by playing ([player heuristics](../../docs/player-heuristics.md)). The folder is not in git, and a played world never goes into this repository. Demo mode sets it to peaceful at every start, and Claude's test runs leave it there: the owner's rule is peaceful until a companion can be expected to survive. A person playing may raise it.

**Other tests, no server needed:** `python ../test_check_results.py`, `python ../test_platform_notes.py`, and in `test-world/`, `python test_town_report.py` and `python test_town_datapack.py`.

The server binds to `127.0.0.1:25598`, runs every check at once, writes `server/spike-results.tsv`, logs `SPIKE|...` lines and stops itself. One run takes about 30 seconds.

The check world is kept from run to run, and an arena is cleared when it is built, from its floor up to 16 blocks above it (the roof is at 5), so nothing an earlier run left there stands in a check's way.

Settings files (the `server/` folder is not in git):

| File | Content | Why |
|---|---|---|
| `server.properties` | `level-type=minecraft\:flat`, `server-port=25598`, `server-ip=127.0.0.1`, `pause-when-empty-seconds=0` | Fast start, local only, keeps ticking with nobody online |
| `spigot.yml` | every `world-settings.default.entity-activation-range` value set to `0` | With no player online Paper treats all entities as inactive. A real companion is always near its owner, so this only matters for the headless test. |
| `plugins/bStats/config.yml` | `enabled: false` | Stops the server sending usage statistics |

## AI loop endpoint

Epic 0, stories S0.2.1 ("Waiting") and S0.2.2 ("A request becomes an order"), built to the [loop contract](../../docs/epic-0-loop-contract.md): an AI app calls `wait_for_event` and gets an event or "nothing yet", and answers an event with `give_order`. The plugin serves the contract's MCP tool server `hallonia` itself, with no bridge process. Since S0.2.2 it serves three tools, `wait_for_event`, `give_order` and `get_status`; `stop` comes with S0.2.4.

**A request becomes an order (S0.2.2).** The owner types `/companion ask <words>`; with an AI attached and the typing player's companion the one the calls act on, that raises a `request` event with the words (trimmed, cut at 256 characters) and a snapshot taken then, and tells the owner nothing. Otherwise the first that applies, in this order, is all that happens and nothing is kept: no words, the usage line `/companion ask <words>`; the companion not arrived, the waiting line; the companion not the one driven (the `owner` setting names someone else, or it is empty and more than one player is online), "No AI is attached to Ranger."; no AI attached, the same line. The AI answers with `give_order`, which meets the contract's checks in their order and then goes through the one entry point the typed `/companion follow`, `hold`, `gather` and `resume` reach ([CompanionOrders.java](src/main/java/dev/hallonia/spike/paper/CompanionOrders.java)), so it has the same effect and says the same lines; the answer gives the outcome, the effects, the lines the owner was told (`said_to_owner`) and the version. An input of the AI's order given as null counts as left out, whatever its key: a null `count` takes the default of 8, a null `kind` is missing, and a null under a key no word takes is no argument. A refusal by the checks every order meets tells the owner nothing; `refused_backlog_full`, which is the typed command's own outcome, tells the owner the backlog-full line, as the typed `gather` does. `NO_CHANGE` to a request tells the owner "Ranger heard you and carries on as before." An order raises the companion's version when it is taken on, not when it is given: from the AI or typed, the outcomes `done`, `started`, `starts_after_unit`, `resumed`, `busy` and `waiting_out_of_range` raise it, and `no_change`, `nothing_waiting` and every refusal (`refused_backlog_full` among them) do not. Of the other typed words on the contract's list, `craft` and `smelt` raise it when the errand is taken on (a craft or smelt chosen on the request screen counts as that typed word, by the same rule), `drop` when at least one waiting job is forgotten, and `come` when it finds ground and the companion is brought ([TypedWords.java](core/src/main/java/dev/hallonia/spike/core/loop/TypedWords.java)). A typed order that raises the version drops a request still queued (N11); one that comes to nothing leaves it.

**Attached, until S0.2.4.** An AI counts as attached from the first `wait_for_event` call the endpoint receives, for the whole endpoint, whichever companion. Nothing ends it yet: "gone" comes with S0.2.4. So until then, an AI that has waited once counts as attached for as long as the server runs. A request typed after the app closes waits unanswered, and the owner is told nothing.

| What | Where |
|---|---|
| Address | `http://127.0.0.1:<port>/mcp`, the IPv4 loopback only: not `::1`, not every address. Streamable HTTP, `POST` only, JSON answers, protocol revision `2025-11-25` |
| Port | `ai-loop.port`, 25580 by default. The test server on `localhost:25598` holds 25580; the check server never uses it (below) |
| Settings file | `plugins/HalloniaBodySpike/config.yml` in the server folder, section `ai-loop`. The plugin writes no default file. Read once, when the plugin starts |
| Tool list words | The data file [`ai/loop-tools.json`](../../ai/loop-tools.json), copied into the jar; the endpoint serves its entries for the tools that exist, unchanged |
| Server log | `SPIKE\|ai-loop\|listening\|127.0.0.1:<port>`; `SPIKE\|ai-loop\|off\|...` with `enabled: false`; `SPIKE\|ai-loop\|not started\|port <n>: <reason>` when the port is taken or the tool list is missing; `SPIKE\|ai-loop\|setting\|<key>\|...` for each refused value or unknown key |

The settings (the Epic 0 design, the table under S0.2.1; the owner's decision 22, and the owner's rulings of 2026-12-06 for `enabled` and a port taken at start-up). A missing file or key gives the default with no line; a value of the wrong type or out of range gives the default and one line; an unknown key is ignored with one line.

| Key under `ai-loop` | Default | Accepted |
|---|---|---|
| `enabled` | true | true or false. False: no port is opened and nothing of the loop runs |
| `port` | 25580 | 1024 to 65535 |
| `wait-seconds` | 45 | 5 to 45 |
| `nudge-minutes` | 5 | 1 to 60 (read now, used from S0.2.3) |
| `gone-after-seconds` | 120 | 60 to 600 (read now, used from S0.2.4) |
| `queue-length` | 16 | 1 to 256 |
| `log-days` | 30 | 0 to 365, 0 keeps every file (read now, used from S0.2.5) |
| `owner` | empty | Empty, or a player's name as the game accepts one: 1 to 16 printable ASCII characters, no space; matched without regard to case. A name made only of digits must be written in quotes (`owner: "1234"`): without them the file reads it as a number, which is refused with the log line |

Example, for a server where only one player's companion is driven:

```yaml
ai-loop:
  port: 25580
  owner: YourPlayerName
```

With `owner` empty and more than one player online, each with a companion, no companion is driven, and the tools refuse in two forms: `give_order` answers with an outcome, `{"outcome": "refused_more_than_one_companion", "effects": [], "said_to_owner": []}`, with no `version`; `wait_for_event` (once its timer has run out) and `get_status` answer `{"refused": "more_than_one_companion"}`.

**Three layers, as for the rest of the spike.** The protocol logic is game-free and in `core`, package `dev.hallonia.spike.core.loop`: the settings record, the JSON-RPC dispatch on plain maps and lists, the `Origin`, `Host` and size rules, the tool answers, the events, the queue and its rules, the snapshot and its cuts, and the one interface the loop reaches the game through, `LoopGame` ([LoopGame.java](core/src/main/java/dev/hallonia/spike/core/loop/LoopGame.java)). The listener (the JDK's `com.sun.net.httpserver`) and the JSON text (Gson, which the Paper API hands plugins) are in the package `dev.hallonia.spike.paper.transport`, which names nothing of Paper, Bukkit or Adventure: `python spikes/transport_imports.py spikes/body-paper/src/main/java/dev/hallonia/spike/paper/transport` checks it, in CI. The Paper side of the interface, the settings file, the snapshot's reads and the start with the plugin are in `dev.hallonia.spike.paper` ([AiLoop.java](src/main/java/dev/hallonia/spike/paper/AiLoop.java), [PaperLoopGame.java](src/main/java/dev/hallonia/spike/paper/PaperLoopGame.java), [CompanionSnapshot.java](src/main/java/dev/hallonia/spike/paper/CompanionSnapshot.java)). The demo tells the loop when a companion is made or ends: on join, quit and `/companion fresh`.

**How its checks run.** `./gradlew check` runs the core's unit tests for the loop and the adapter's test of the tool list against `ai/loop-tools.json` (`src/test`). `./gradlew headlessChecks` starts the endpoint in the check server as the demo would: before the server starts, the `headlessRun` task finds a free loopback port and writes it as the only setting in the check server's `plugins/HalloniaBodySpike/config.yml`, replacing any earlier file, so a check run never takes 25580. The two start-up checks call the one method the plugin's own start-up calls, `AiLoop.start`, with a settings file of their own, then give a demo what it returned, as the plugin does. The other checks read the port from the settings the plugin started with, and send their requests from threads of their own, never blocking the main server thread (`get_status` needs it).

| Check | What an AI app or the owner would see |
|---|---|
| `loop_wait_returns_queued_request` | With a request queued, `wait_for_event` returns it at once (within 5 seconds of the call, against a 45-second wait timer) with its id, kind, time made, version, the owner's words as an owner's text, and every snapshot field in the contract's form (`walking` and `fighting` may be absent, as the contract lets them be); `get_status` then answers a snapshot taken through the main server thread |
| `loop_wait_ends_when_owner_quits` | A wait call open while the owner quits answers `{"session_ended": true}` at once |
| `loop_endpoint_on_loopback_only` | The endpoint answers on 127.0.0.1; `[::1]` and every other address of the machine take no connection at its port. A machine with no other address fails the check |
| `loop_endpoint_refuses_foreign_origin` | A foreign `Origin` gets 403 and no body; no `Origin` and a `localhost` one are answered; a wrong `Host` gets 403, a body over 64 KiB 413, a `GET` 405 |
| `loop_setting_out_of_range_logged` | `wait-seconds: 90` gives 45 and one line naming the key, 90 and 45; a mapping where the port goes gives 25580 and a line that says "a mapping"; an unknown key one line of its own; `ai-loop: 5` gives every default and one line |
| `loop_off_opens_no_port` | With the AI endpoint turned off, the plugin starts, nothing listens on its port, the off line naming the port is logged, and the companion still obeys typed orders (`hold`, then `follow`) |
| `loop_tools_list_matches_the_file` | `tools/list` over HTTP serves `wait_for_event`, `give_order` and `get_status` word for word as the repository's `ai/loop-tools.json` has them; the Gradle task passes the server that file's path, so the copy in the jar is not the reference |
| `loop_refreshed_request_after_ai_order` | A request queued before an order from the AI comes back with the new version, a snapshot taken at delivery through the main-thread hand-off, and its `made_at` unchanged |
| `loop_snapshot_reads_the_live_companion` | The snapshot's `held` is the item in the companion's hand (bread put there, not the sword in its pack's slot); it has no `walking` while the companion walks to work, and `following` while it walks after its owner; a waiting job has no `blocks_from_owner` once its owner is in another world; while dead, `hunger_state` reads as with no body and `owner.blocks_away` is left out |
| `loop_port_taken_server_runs_on` | With the endpoint's port already taken, the plugin starts without it, one line names the port and the reason, the server's own endpoint answers on, and the companion still obeys typed orders |

The S0.2.2 checks (`AiOrderChecks`) each start a loop of their own through `AiLoop.start`, on a free loopback port with the wait timer at 5 seconds, and a demo told of it; stand-in players join it. They play the AI from a thread of their own, over HTTP on 127.0.0.1, and do what a player does on the main server thread through the scheduler.

| Check | What an AI app or the owner would see |
|---|---|
| `loop_order_while_dead_in_return` | Contract N4, checked first: killed and in its 5-second return, the companion has already forgotten its errand and backlog, takes the AI's `give_order` `hold` as `done` with the version one higher, obeys a typed `follow`, `hold` and `follow` at once, takes a typed `gather` as started, and works that errand once it is back |
| `loop_ask_reaches_the_waiting_ai` | `/companion ask` reaches a waiting AI as a `request` event with the words trimmed, as an owner's text, the version and a snapshot; the owner is told nothing; 300 characters come cut at 256 and marked cut; `/companion ask` with no words gets the usage line "/companion ask <words>" and nothing reaches the AI |
| `loop_ask_with_no_ai_attached` | With no AI ever attached, the request gets "No AI is attached to Ranger." and is not kept: the first wait call gets nothing yet; after it, a request reaches the AI |
| `loop_off_ask_says_no_ai_attached` | With `ai-loop.enabled` false, the request gets the same line and nothing is queued anywhere |
| `loop_ai_order_same_as_typed` | `gather crops 4`, `hold`, `resume` and `follow` from `give_order` end in the same order, errand in hand, backlog and lines as the same orders typed; `said_to_owner` is those lines, each told on the main server thread |
| `loop_ai_order_outcomes_named` | `give_order` answers `nothing_waiting`, `busy`, `refused_backlog_full`, `done` with `job_stopped`, `starts_after_unit`, `waiting_errand_set_aside`, `done` with `job_set_aside` and `waiting_errand_dropped`, `waiting_out_of_range`, and `resumed` with `told_out_of_range`, each with the typed command's lines, and the version one higher for each but `nothing_waiting` and `refused_backlog_full` |
| `loop_ai_order_refusals_tell_nothing` | A word outside the list, a bad argument and a second order are refused in the answer and tell the owner nothing; the same bad argument typed gets the usage line |
| `loop_ai_order_to_a_companion_not_arrived` | Before arrival, `/companion ask` gets the waiting line and raises nothing; `follow` and `NO_CHANGE` are `refused_not_arrived` and tell nothing |
| `loop_typed_hold_while_the_ai_waits` | With a wait call open, a typed `hold` is the order in the same tick, the companion stays put for 20 ticks as its owner walks off, and the wait call is not answered |
| `loop_two_players_no_owner_setting` | With no owner named and two players online, `give_order` answers `"outcome": "refused_more_than_one_companion"` and `get_status` and `wait_for_event` answer `"refused": "more_than_one_companion"`, neither order changes, and each player's request gets "No AI is attached to Ranger." |
| `loop_owner_setting_names_one` | With the owner setting naming one of two players, calls act on that player's companion only and the other's request gets the a2 line; with the named player gone, calls answer as with no companion |
| `loop_no_change_answers` | `NO_CHANGE` to a request tells the owner "Ranger heard you and carries on as before." and carries it in `said_to_owner`; a second `NO_CHANGE`, and one to an event that is not a request, tell nothing |
| `loop_typed_order_drops_request_and_stales_ai_order` | A typed `hold` drops a queued request; the AI's order for a request delivered before a typed `follow` is `refused_stale` |
| `loop_typed_word_that_comes_to_nothing_keeps_request` | A typed `drop` or `resume` with nothing waiting, `gather wood 0`, and `come` with no ground beside the owner leave a queued request at its version; a `drop` that forgets a job and a `come` that brings the companion each drop it and raise the version |
| `loop_request_screen_order_as_typed` | A craft chosen on the request screen is taken on, raises the version by one and drops a queued request, as the same `craft` typed does |
| `loop_typed_come_while_dead_keeps_request` | A typed `come` while the companion is dead in its 5-second return does not move the body, leaves a waiting request queued, and the request then comes with the version it was made with. Since the owner's parts of 2026-12-07 its owner hears once "Ranger is dead. Resurrection at your respawn point in 00:03": the `come` is typed right after the companion's 41st tick from the kill, 60 ticks left on its countdown. With the line taken out it failed, the owner having heard nothing |

The cases a person plays with a client are in the [manual test plan for orders](../../docs/manualTest_aiLoopOrders.md), with a script, [`play_the_ai.py`](play_the_ai.py), that plays the AI over 127.0.0.1 (Python standard library only; `python play_the_ai.py --help`). All 13 have been played: 13 of 13 pass, on `45401d4`, 2026-12-07.

**Known limits in Epic 0.** A body sent in chunks, with no `Content-Length`, is read up to the 64 KiB limit before it is refused. There is no read timeout, so a process on this machine can hold the listener's 8 threads. Both are left as they are because in Epic 0 the local machine is trusted: the endpoint has no token (Epic 0 design, decision 6), so such a process could already give orders. Revisit when authentication is designed (Epics 2 and 3).

The two start-up cases, the endpoint turned off and its port taken, were played in a client on 2026-12-07 ([manual test plan](../../docs/manualTest_aiLoopEndpoint.md), EP-01 and EP-02, both passed). Use by an AI app is still to come: its first is S0.2.7's hour.

## Results

212 checks; 208 pass in a clean run, and the other 4 are known gaps. (211 until `demo_area_unloaded_twice_tells_its_owner_twice` came to show the line told once for each unload; 210 until `demo_return_held_with_its_home_world_not_loaded` came with the rule that a home whose world is not loaded holds the return as lack of ground; 209 until `demo_come_as_its_chunk_unloads_fetches_it` came with the rule that `come` fetches a body gone with its chunk before the companion's next tick; 203 until the six [death and return checks](#death-and-return-lines) came with the owner's parts for what is said around a companion's death and return, and the check that pins an owner who leaves while it is dead; 202 until `loop_typed_come_while_dead_keeps_request` came with the rule that a typed `come` is taken on only when the companion is brought, so a dead body that cannot be moved leaves a waiting request; 201 until `loop_request_screen_order_as_typed` came with the rule that an order chosen on the request screen counts as the typed word it stands for; 187 until the 14 checks of story S0.2.2 came with `/companion ask` and the AI's orders on the [AI loop's endpoint](#ai-loop-endpoint); 184 until the three [triage checks](#triage-and-the-backlog) for the companion events table's rows 2 and 3, with the backlog full or one short of full; 183 until `loop_snapshot_reads_the_live_companion` came for the snapshot's live reads of the [AI loop's endpoint](#ai-loop-endpoint); 181 until `loop_tools_list_matches_the_file` and `loop_refreshed_request_after_ai_order` came; 174 until the endpoint came with seven checks; 164 until the fixes to following and to where the body is put that came after the walk-rule fixes, which came with ten checks, each written to fail on the fault it covers: six in [Demo companion with a stand-in owner](#demo-companion-with-a-stand-in-owner) and four in [Going round](#going-round); 162 until the fixes to the walk rules in [Going round](#going-round) that came after the fix for issue 10, which came with `way_terrain_under_a_low_floor` and `follow_down_two_drops_on_a_way_round`; 159 until the fix for issue 10 in the body test plan, which came with three [going-round](#going-round) checks: a fence on a base, a body left in a fence's cell, and a drop off a slab; 144 until this change, which came with the fixes for issues 6 to 9 in the body test plan and the owner's rules on where the body is put: the [going-round](#going-round) checks for thin walls, long walks, keeping up and searching less often, and the checks for where it appears and comes back; 138 before the first going-round change, which came with six checks and the fix for issue 5; 130 until 2026-12-05, when `gather_keeps_tall_trees` came with the owner's rule that a trunk of 7 logs or more is kept, and the seven [triage checks](#triage-and-the-backlog) with the backlog; 119 until earlier that day, when seven gathering checks came with the whole-tree rules, and four more with `/companion fresh` and the standing-place rule; 113 until 2026-12-04, when two stand-in player checks and four checks from the [adversarial review](#adversarial-review) were added; the run history below gives the count of its day.) Runs 10 to 13, 15, 16 and 18 to 20 were clean runs. Runs 19 and 20 (2026-12-04, build `64c1f4f`) added 10 checks with the fixes for nine defects a review of the code found (see [Review fixes](#review-fixes)). Between the two, the checks were run once against the code as it was before, for the six files where that still compiles: 7 of the 10 failed there, each on the defect it was written for. On the same day the code was restructured with behaviour unchanged (see [Structure fixes](#structure-fixes)): 14 more runs, all through the one command. Run 13 (2026-12-04) added `demo_errand` and was the first run in a second checkout, on its own port, with the demo server up. Runs 14 and 15 (2026-12-04) were the first with the three V2 behaviours together, which added 51 checks. Run 14 failed one of them, `gather_game_grown_tree`: it gave up on two of the four logs (see [Gathering](#gathering)). That was fixed, with two more checks, and runs 16 to 18 passed every V2 check; run 17 failed only the blaze, which fails about one run in ten. Before they were put together, each behaviour passed all of its own checks on its own branch: hunger on 2 runs, crafting on its runs, gathering on 4. The first 32 ran twelve times, `follow_over_wall` nine times and `demo_body` eight, each with the same result every time except two: the blaze failed in runs 7 and 9 and the vex in run 6 (targeted at tick 1, but no hit landed in time). `pack_worn_row` ran seven times: it failed the first on a bug in the pack code, and has passed since. The four item-use checks ran five times (runs 8 to 12) and `demo_meal` four times, with the same results. The two sleep checks and `slime_touch_damage` ran three times (runs 10 to 12). Run 11 was on the build from `605a194`. The six stand-in owner checks ran once (run 12).

### Mob targeting

Hunting mobs were given one goal through the public `MobGoals` API ([HuntCompanionGoal.java](src/main/java/dev/hallonia/spike/paper/HuntCompanionGoal.java)). It finds the nearest visible companion in follow range and calls `setTarget`.

| Check | Result | Detail from run 1 |
|---|---|---|
| `baseline_zombie_ignores` | PASS | Unaided, a zombie 5 blocks away never targets a mannequin |
| Zombie, skeleton, creeper, spider, witch, pillager, vindicator, evoker, ravager, drowned, blaze, vex, endermite, silverfish (`*_hunt_goal`) | PASS: 12 every run, blaze 10 runs of 12, vex 11 of 12 | Targeted at tick 1 every time. The blaze and the vex sometimes missed: they shoot or fly, and did not always land a hit inside the arena in time, as on NeoForge. First damage between tick 19 (vex) and tick 252 (blaze). The drowned needed the mannequin in water, as it would a player by day. Since 2026-12-07 a skeleton, pillager, blaze or witch passes when it launches its projectile at the mannequin while targeting it, and a vex when it charges at it, or on damage, whichever comes first: whether a shot lands is the game's aim. The detail says whether and when damage came. None is listed as accepted either way. |
| `zombie_set_target_only` | PASS | First damage at tick 54, target still set |
| `enderman_set_target_only` | PASS | First damage at tick 32 |
| `piglin_angry_at_memory` | PASS | `setMemory(MemoryKey.ANGRY_AT, uuid)`, first damage at tick 19 |
| `warden_anger` | PASS | `Warden#setAnger(entity, 150)`, first damage at tick 104 |
| `hoglin_set_target_only` | FAIL | `setTarget` is cleared; no damage |
| `breeze_set_target_only` | FAIL | Cleared; no damage |
| `creaking_set_target_only` | FAIL | Cleared; no damage |
| `slime_touch_damage` | PASS | A size-2 slime with the hunt goal: no damage in 200 ticks, 57 of them touching the mannequin. With the plugin's touch rule, first damage 14 ticks later (finding 10). |

### Movement

The mannequin is walked by adding to its velocity each tick (`setVelocity`), the only public route.

| Check | Paper | NeoForge input route |
|---|---|---|
| `walk_stone`, blocks in 80 ticks | 16.64 | 16.64 |
| `walk_ice` | 14.68 | 14.68 |
| `walk_water` | 7.35 | 7.35 |
| Final walking speed on stone | 0.2159 blocks a tick | 0.2159 |
| `knockback_while_walking`, blocks pushed sideways | 5.17 | 5.17 |
| `step_up_slab` | PASS, crossed at tick 41 | tick 41 |
| `jump_full_block` | PASS, crossed at tick 50 | tick 49 |

### Combat and items

| Check | Result | Detail |
|---|---|---|
| `damage_and_retaliation` | PASS | `attack()` dealt 0. `damage(amount, DamageSource)` naming the mannequin dealt 3.9 and the zombie hit back at tick 63. |
| `attack_damage_attribute` | PASS | Not present by default. After `registerAttribute`: bare-handed 2.0, with an iron sword 7.0. |
| `armour_reduces_damage` | PASS | 10 damage: bare lost 10.0, in full iron lost 6.0 |
| `swing_pose_and_screens` | PASS | Arm swing, sleeping pose, name, hidden "NPC" label, a 45-slot inventory and a trade screen were all accepted. Whether a client shows them is not tested here. |
| `eat_bread` | PASS | `startUsingItem` on a hand holding 2 bread: the meal ended by itself after 32 ticks and 1 piece was left. Health was 12.0 before and after: the game feeds only players. |
| `shield_alone_blocks` | FAIL | Known gap in Paper (finding 7). The shield was up after 11 ticks, and a 6-damage hit from the front still took 6.0. |
| `shield_rule_blocks` | PASS | With the plugin's shield rule: 6 damage from the front took 0.0, from behind 6.0, and with the shield down 6.0. Shield wear 0. |
| `shield_against_zombie` | PASS | With the rule, a zombie's own attacks: 14 hits blocked and no health lost in 300 ticks |

### Demo code

The visual demo's own code, proven headless so that a join does not fail on first use.

| Check | Result | Detail |
|---|---|---|
| `follow_over_wall` | PASS | Followed a leader 18 blocks away over a full-block wall, arrived at tick 73 and stood 2.62 blocks from it 40 ticks later |
| `demo_body` | PASS | Spawned named, with a built-in skin and not saved with the world. The pack's iron kit showed on the body, and attack damage read 7.0. |
| `pack_worn_row` | PASS | A helmet put in the boots slot ended up worn as a helmet, a block put in the helmet slot went to the pack, boots were refused in the chestplate slot, a shield went straight to the off hand, and no slot marker was worn |
| `demo_meal` | PASS | Rewritten for hunger (V2). At 9 health and 12 food with 8 bread: ate two, food 20, saturation 12.0, health still 9.0, held its sword again. A meal now gives food level and saturation, and no health. |
| `sleep_in_empty_bed` | PASS | Owner's bed in use, an empty bed 3 blocks away: asleep at tick 27 on that bed's head block, 0.6875 above the floor as a player is, turned along the bed. The bed was marked occupied while it slept and freed on waking. |
| `sleep_on_floor` | PASS | Owner's bed in use, no other bed: asleep at tick 26 on the floor one block beside the owner's pillow, parallel to the bed |

### Demo companion with a stand-in owner

The whole demo companion, ticked beside an owner that is not a player. The companion knows its owner only through the small [Owner](src/main/java/dev/hallonia/spike/paper/Owner.java) interface. The demo passes a real player; these checks pass a stand-in and script what a player would do: go to bed, get up, sneak, walk off, die. They prove what the server does. They do not prove what a client draws.

| Check | Result | Detail | Manual cases it backs |
|---|---|---|---|
| `demo_fight` | PASS | Crouched beside its sneaking owner, it stood up when a zombie came for it, walked 6.9 blocks to it and never aimed more than 0.0 degrees off it. The fight lasted 44 ticks with the shield up for 42. It struck 3 times, each with the shield down, and lowered the shield after the kill. The zombie landed no hit, so this run shows nothing about blocking; `shield_against_zombie` covers that. | CMB-03, CMB-04, POS-04, SHD-01, SHD-02 |
| `demo_sleep_with_owner` | PASS | Stayed up while its owner was up, lay down 20 ticks after its owner went to bed, and was standing with gravity back on two ticks after its owner got up | SLP-02, SLP-03 |
| `demo_hold_stays_awake` | PASS | On hold with its owner in bed for 80 ticks: never lay down, moved 0.00 blocks | SLP-06 |
| `demo_mob_wakes_it` | PASS | Asleep at tick 25, zombie at tick 35: it woke before its first strike, killed the zombie in 3 strikes, and was lying down again at tick 112 | SLP-05 |
| `demo_safe_return` | PASS | Killed at tick 5. Still away at tick 150 with a monster 10 blocks or less from its owner's bed, and it reported the delay once. The monster taken away and its owner dead at tick 150: back at the bed by tick 153, its owner still dead. Its owner was told once, where it comes back; since the owner's parts of 2026-12-07, also "Ranger cannot resurrect until monsters are gone" when the hold began and "Ranger is resurrected now at your bed." on the return. Changed in the going-round fixes: the monster is near the bed, not the owner, and it comes back there, not beside them. Changed with the owner's ruling of 2026-12-07 that it comes back while its owner is dead: until then it stayed away while its owner was dead, and failed on that rule with the new judge (still dead at tick 153). | CMB-09, CMB-10 |
| `demo_errand` | PASS | Given an errand that takes 10 ticks, it worked 10 ticks and reported it finished. Given a second one and a follow order 5 ticks later, it worked 5 ticks, put the errand away once and set it aside, not on an errand and with 1 waiting; it was not taken up until resume, then worked the other 5 ticks and finished. Until 2026-12-05 a follow order ended it early. | GTH-20 |
| `demo_tick_guard` | PASS | One of two ticked things threw on 3 ticks in a row: the other ticked 3 times and the trouble was reported once. After one clean tick and another throw it was reported again. No server needed. | None |
| `demo_join_commands_quit` | PASS | Through the demo's own join, command and quit handlers, with a stand-in for the player. Joining gave a companion, operator rights and the greeting. No word, a wrong word, `hunger 6`, a wrong pose, `skin` with no name, `pack`, `trade`, `craft` and `kit` each did their job or answered; `backlog`, `resume` and `drop` said nothing waits. Tab completion offered `pose`, `sneaking`, `give`, `resume`, `backlog` and `drop`. `hold` kept it in place while its owner walked 12 blocks off, `follow` brought it, `pose sneaking` showed, `come` put it beside its owner. Quitting removed it. Since the going-round fixes the stand-in has a respawn point 2 blocks in front of it, where the companion first appears. | None: these paths had no check before |
| `demo_right_click_screens` | PASS | Through the demo's own click handler. A right-click on the companion opened the pack screen and was cancelled; the click's second event for the other hand and a click on another mannequin were left to the game; a sneaking right-click went to the request screen, which said it could make nothing from that pack | PCK-01, REQ-01 (the server side only) |
| `demo_dead_body_does_no_work` | PASS | A slime's touch killed it in the middle of its tick: its errand was worked on 10 ticks before that and 0 ticks with a dead body | None |
| `demo_operators_local_only` | PASS | Players are made operators with `server-ip` 127.0.0.1, 127.0.1.1, 127.255.255.255 or ::1, and not with an empty setting, 0.0.0.0, a LAN address, a public one, or anything that is a name and not an address: `localhost`, `127.0.0.1.example.org`, `127.1` | None |
| `demo_fresh` | PASS | Given cobblestone and diamonds, hurt to 8 health, food 5, put on hold and given an errand, then `/companion fresh`: refused for a player who is not an operator; for an operator the errand ended ("errand ended early" in the log, then "made fresh"), and the new companion had only its kit and 8 bread, wore and held the kit, 20 health, food 20, saturation 5.0, the order to follow, on the floor 2.0 blocks from its owner; the owner heard what was lost | None yet |
| `demo_fresh_owner_in_air` | PASS | Made fresh beside an owner hovering 20 blocks up: on the floor from its first tick, never hurt, alive 100 ticks later. Called `demo_join_owner_in_air` until joining stopped placing it beside its owner. | SES-05 |
| `demo_return_owner_in_air` | PASS | Killed beside an owner hovering 20 blocks up who slept in a bed on the floor: back at the bed after 5 seconds, on the floor, never hurt since, killed once only; its owner told "Ranger was killed. It comes back at your bed in 5 seconds, once no monster is within 10 blocks there." and, since the owner's parts of 2026-12-07, "Ranger is resurrected now at your bed." Until the going-round fixes it came back on the floor below them. | CMB-09 |
| `demo_return_at_respawn_point` | PASS | Killed beside its owner, whose bed is 20 blocks off: back at the bed at tick 106, then walked to them in 69 ticks, never more than 0.281 blocks in a tick | CMB-09 |
| `demo_join_where_it_stood` | PASS | Through the demo's join and quit handlers: its owner left, moved 30 blocks and joined again; it appeared 0.58 blocks from where it stood (the middle of that block), 27.0 blocks from them | SES-01, SES-07 |
| `demo_first_join_at_bed` | PASS | A first join by an owner who slept in a red bed set down by command: it appeared at the bed's side; killed, its owner heard it comes back "at your bed" | SES-01, CMB-09 |
| `demo_first_join_at_world_spawn` | PASS | A first join by an owner with no bed: it appeared 0.7 blocks across from the world's spawn and told its owner once that it cannot keep up, and where it waits | SES-01, MOV-16 |
| `demo_unloaded_body_comes_back_where_it_stood` | PASS | Its body taken out of the world as an unloaded chunk takes it: not counted as killed, its owner told once "Ranger is too far away" (until the owner's parts of 2026-12-07, nothing), its next body where it stood | MOV-16 |
| `demo_waits_for_ground` | PASS | Owner over a lava pit beyond the arena: no body for 60 ticks, the owner told once that it is waiting; the lava turned to stone at tick 60 and it was on it at tick 80, unhurt and not burning | None yet: issue 4 |
| `demo_join_where_it_stood_unloaded_as_its_owner_left` | PASS | As `demo_join_where_it_stood`, with its body taken out of the world (standing in for its chunk unloading) in the same tick as its owner left: it appeared 0.58 blocks from where it stood, not at the bed. Failed before the fix: 9.52 blocks from where it stood, at the bed | SES-07 |
| `demo_join_at_bed_after_leaving_while_dead` | PASS | Joining again put it where it stood (0.58 blocks off); killed, and its owner left while it was dead: on the next join it appeared at the bed, not where it stood the visit before. Failed before the fix: 9.22 blocks from the bed, 0.58 from the old place | SES-08 |
| `demo_waiting_names_the_place_it_tries` | PASS | Killed with no bed set; while it was dead its owner slept in a bed with no ground near it (40 blocks up, in the stand-in's word): told it comes back at the world's spawn when it died, then that it waits for ground at their bed, and since the owner's parts of 2026-12-07, "Ranger cannot manifest here". Failed before the fix: the second line said the world's spawn while it tried the bed | CMB-09 |
| `demo_come_while_dead_keeps_the_return_notice` | PASS | Killed with its owner's bed in the air; while it was dead its owner stood over the lava pit and called it with `come`: told there is no ground under them, and later that there is none at their bed. Since the owner's parts of 2026-12-07, the `come` on tick 30 is answered "Ranger is dead. Resurrection at your bed in 00:04" instead, and the wait at the bed is followed by "Ranger cannot manifest here". Failed before the fix: the line about the bed never came | SES-05, CMB-09 |
| `demo_pack_tidied_with_no_body` | PASS | Its pack tidied while it had no body (its owner over the lava pit, as the harness cannot keep a chunk unloaded): nothing thrown, and once there was ground it appeared wearing the diamond helmet put in its pack. Failed before the fix: a NullPointerException | None |
| `demo_come_not_under_a_flooded_roof` | PASS | Called with `come` by an owner swimming in a water tunnel one block high: not put there, stayed where it was held 14 blocks off, never inside a block; its owner told it is waiting. Failed before the fix: put in the water with its head in the stone roof | SES-05 |
| `demo_pose_follows_owner` | PASS | Crouched while its owner sneaked and stood when they stopped. A sneaking pose asked for by command held for 9 idle ticks and ended when it walked after its owner. | POS-01, POS-03 |

Not covered by these: holding ground against a mob on hold (CMB-06), the leash (CMB-07), and a mob that is after the owner and not the companion, because the stand-in has no body for a mob to go for.

### Death and return lines

What its owner hears around a companion's death and return, in chat: the owner's six parts of 2026-12-07, with the owner's names and words as typed, held in one class of the core, [DeathLines.java](core/src/main/java/dev/hallonia/spike/core/DeathLines.java), and the return's countdown and holds in [Resurrection.java](core/src/main/java/dev/hallonia/spike/core/Resurrection.java), both with unit tests. Which parts are told when is the [loop contract](../../docs/epic-0-loop-contract.md)'s row W3 (Proposed). Each check kills the companion on tick 5 and acts on ticks it chooses, so a time in a line is fixed; the lines are judged as written out, in order. [DeathAndReturnChecks.java](src/headless/java/dev/hallonia/spike/paper/DeathAndReturnChecks.java). Each failed on the code before its rule except `demo_owner_leaves_in_its_return_finds_it_at_home_alive`, which pins what that code already did, and failed when the place a dead companion stood was kept for the next join.

| Check | Result | Detail | Manual cases it backs |
|---|---|---|---|
| `demo_come_while_dead_tells_the_time_left` | PASS | `/companion come` on tick 25 (81 ticks left) and tick 66 (40 left): "Ranger is dead. Resurrection at your bed in 00:05", then "... in 00:02"; still dead where it died, not brought | CMB-14 |
| `demo_return_held_by_a_monster_tells_its_owner` | PASS | A zombie with no AI 3 blocks from the bed: on tick 106 "Ranger cannot resurrect until monsters are gone", once; `come` on tick 120 "Ranger is dead. Ranger cannot resurrect until monsters are gone"; the zombie gone on tick 130, then "Ranger is resurrected now at your bed." | CMB-15, CMB-16 |
| `demo_return_held_for_ground_tells_its_owner` | PASS | The bed in the air: on tick 106 the wait for ground as before, then "Ranger cannot manifest here", once; `come` on tick 120 "Ranger is dead. Ranger cannot manifest here" | CMB-09 |
| `demo_return_tells_its_owner_once` | PASS | Back at the bed on tick 106: "Ranger is resurrected now at your bed.", once, nothing more by tick 146 | CMB-16 |
| `demo_area_unloaded_tells_its_owner_too_far_away` | PASS | Following on a stone floor 80 blocks to the side of the arena, in a chunk held only by the check's ticket; on tick 20 its owner goes 200 blocks off and the ticket is taken away; its body went with the chunk on tick 21: "Ranger cannot keep up with you. It waits at x y z.", then "Ranger is too far away"; the owner walked back and the chunk was held again on tick 61; it reappeared on tick 81 and nothing more was said | MOV-16 |
| `demo_area_unloaded_twice_tells_its_owner_twice` | PASS | The same scene twice: its body went with the chunk on tick 21 and, 20 ticks after it reappeared, again on tick 102; each time "Ranger cannot keep up with you. It waits at x y z.", then "Ranger is too far away", the four lines in that order and nothing more | MOV-16 |
| `demo_owner_leaves_in_its_return_finds_it_at_home_alive` | PASS | Killed on tick 40 away from home, its owner left on tick 45 and joined again on tick 50: it was at their respawn point, alive at full health, and alive 20 ticks later | SES-08 |
| `demo_come_as_its_chunk_unloads_fetches_it` | PASS | On hold on the held floor; on tick 20 its owner put on the arena's floor and the chunk let go; on tick 21, its body gone from the world and before the companion's tick, `come`: brought, alive, 2.00 blocks from its owner; its owner told "Ranger is too far away" and not that it is dead. Failed before this rule: not brought (the body could not be moved), the companion's next tick then taking it for gone | SES-05, MOV-16 |
| `demo_return_held_with_its_home_world_not_loaded` | PASS | Its owner's bed a place with no world, which the game reports as not loaded, as for a world unloaded since: on tick 106 the wait for ground naming the bed, then "Ranger cannot manifest here", once; `come` on tick 120 "Ranger is dead. Ranger cannot manifest here"; nothing thrown. Failed before this rule: tick 106 threw a NullPointerException in the monster test, and the return stalled with nothing told. A world made and unloaded during the run was not staged: making one holds up every other check's ticks | CMB-09 |

Checks from before that met the new lines, each changed to them: `demo_safe_return` (the hold and the return are told), `demo_return_owner_in_air` and `demo_return_at_respawn_point` (the return is told), `demo_waiting_names_the_place_it_tries` (the hold for ground is told after the wait), `demo_come_while_dead_keeps_the_return_notice` (`come` while dead is answered with the time left, "00:04", not with the ground beside its owner), and `demo_unloaded_body_comes_back_where_it_stood` and `follow_unloaded_as_its_owner_went_says_it_cannot_keep_up` (an unload is told as too far away).

How often "Ranger is too far away" can come for an owner at the edge of the loaded area: once each time its body goes with its chunk, with no limit of the companion's own. Its next body appears where it stood once that chunk is loaded again, tried every second, and a later unload is told again. So an owner who stands where its chunk is loaded and unloaded in turn hears it once for each unload; how often that can be is the game's. Paper keeps the chunks a player has left for a while before unloading them: `chunks.delay-chunk-unloads-by`, 10s by default and in the check server's world defaults, which Paper's `WorldConfiguration` sets as the player chunk unload delay. So, read from the code and not yet seen with a player: at most about once every 10 seconds, plus the time to walk back into range, and the chunk at the edge has to drop out of range and back each time. The check unloads by a plugin ticket, which that delay does not hold, so its body went on the next tick.

### Hunger

24 checks, all pass. Hunger is Hallonia's own model with a player's numbers (finding 12).

| Check | Result |
|---|---|
| `hunger_arithmetic` | 47 rules of the model against a player's numbers: threshold, saturation before food, cap, eating caps, every cost, both healing paces, the regeneration rule off, starvation on easy, normal and hard, peaceful, the appetite rules |
| `hunger_walk_is_free` | Walked 4.96 blocks: exhaustion 0.000 |
| `hunger_sprint_drain` | 14.25 blocks sprinted: exhaustion 1.424, a player's 1.425 |
| `hunger_sprint_at_seven` | At food 7 it still sprints: same numbers |
| `hunger_no_sprint_when_low` | At food 6 it walked the same 14.20 blocks: fastest tick 0.2159 blocks against 0.2806 sprinting, exhaustion 0.000 |
| `hunger_jump_cost` | One jump over a full block: 0.050 |
| `hunger_swim_cost` | 4.00 blocks in water: 0.0400 |
| `hunger_strike_cost` | 3 strikes on a zombie with no AI: 0.300, no hits taken |
| `hunger_hit_cost` | A cactus hit: 0.100. A fall after it: still 0.100. |
| `hunger_eats_bread` | Unhurt at 16 food: no meal in 30 ticks. At 15: one bread in 32 ticks, food 20, saturation 6.0, health untouched. Hurt at 17: eating within 2 ticks, and 1.00 health back 12 ticks after the meal. |
| `golden_apple_unaided` | A bare mannequin: Regeneration II for 100 ticks, Absorption I for 2400, 4.0 health back, and a 6-damage hit took 2.0 |
| `hunger_golden_apple` | Well at 16 food: apples and bread untouched. At 8 health its first meal was the golden apple, before the bread in the slot ahead of it: food 20, saturation 9.6, both effects, health 18.2 after 100 ticks, second apple kept. |
| `hunger_rotten_flesh` | At food 4 it ate one piece at a time until the game gave the Hunger effect (4 times in 5 a piece), its food set back to 4 after a piece that gave none, at most 12 pieces: food 8 and an empty pack when the effect came. Standing still under it for 100 ticks: 0.500 exhaustion, a player's rate, and no meal in that time. All 12 pieces miss with a chance of 0.2^12, about 4.1 in a billion. Until 2026-12-07 it ate 4 pieces and failed when all 4 missed, once in 625 runs. |
| `hunger_stew_bowl` | Mushroom stew at food 10: food 16, saturation 7.2, the bowl in the pack |
| `hunger_heals_when_fed` | Food 20, saturation 5: 2.000 health in 30 ticks. Food 18, saturation 0: 1 health at tick 80, food 17 the tick after, and no more healing in the next 109 ticks. |
| `hunger_starves` | On normal from 3 health: 2 after 80 ticks, 1 after 160, still 1 after 240 |
| `hunger_after_return` | Killed at food 3 mid-meal: back with food 20, saturation 5.0, exhaustion 0, health 20, all 8 bread |
| `hunger_gauge` | Pack slot 44: 20 cooked chicken named "Food 20 of 20"; 6 at food 6 with "too hungry to sprint"; rotten flesh under the Hunger effect. Owner told once. |
| `hunger_command` | The read line, set with and without saturation, give, and what was wrong plus the forms line for a wrong word |
| `hunger_command_refuses` | A saturation of NaN, Infinity or -1 and a word in place of a number: each refused with what was wrong, food 17 and saturation 2.5 unchanged after all five |
| `hunger_meal_cut_short_midway` | 2 golden apples, a fight cuts in 10 ticks into the meal: 1 apple in the pack while it ate, 2 afterwards, no food and no Regeneration, "stopped eating" |
| `hunger_meal_ends_when_dressed` | Dressed from its pack 10 ticks into a meal, with nothing in the pack's main-hand slot: the meal stopped, the bread went back (8 again), no food added |
| `hunger_meal_cut_short_at_end` | The same with the fight on the tick the game finished the meal (tick 32): 1 apple left, food 10 to 14, Regeneration on, "ate golden_apple" |
| `gather_costs_hunger` | Felling a 3-log tree: 3 blocks broken, 0.0150 exhaustion charged, a player's 0.005 a block |

Not checked on a live body: peaceful, and starvation on easy and hard. Every check shares one world, which stays on normal for the mob checks. The arithmetic for all of them is in `hunger_arithmetic`.

### Crafting and smelting

17 checks, all pass. The game does the work: its own recipes, a real crafting table and a real furnace already in the world.

| Check | Result |
|---|---|
| `craft_own_grid` | 3 oak logs, no table: asked for 8 planks at tick 5, 8 made from 2 logs at tick 6, owner told once |
| `craft_table_missing` | 3 planks, 2 sticks, no table: a wooden pickaxe refused with "it needs a crafting table within 8 blocks", pack unchanged |
| `craft_at_table` | The same pack, table 5.8 blocks away: crafted at tick 25, standing 1.99 blocks from the table |
| `craft_intermediate` | 1 oak log, asked for 4 sticks: 4 planks from the log, then 4 sticks from 2 planks |
| `craft_two_levels` | 2 oak logs and a table, asked for a wooden pickaxe: planks, sticks, planks, pickaxe |
| `craft_missing_ingredient` | 5 cobblestone, asked for a stick: "it needs 2 more planks of any kind", pack unchanged |
| `craft_full_pack` | All 36 slots full: "its pack has no room for 4 oak_planks", pack unchanged |
| `fuel_rule_order` | Picks are charcoal, kindling, planks, logs. A mixed pack burns in exactly that order and never touches coal, sticks or crimson planks. |
| `smelt_charcoal` | 3 oak logs, a real furnace 4.5 blocks away: 1 log crafted into 4 planks, 1 plank put in at tick 19 with 2 logs; the first charcoal went in as fuel at tick 319; finished at tick 419 with 1 charcoal and 3 planks |
| `smelt_charcoal_owner_rule` | The same with the order exactly as the owner gave it: fuel was 1 oak log, then 1 charcoal |
| `smelt_kindling_first` | 2 logs, 2 saplings: saplings in at ticks 19 and 119, the first charcoal at 219. No log burnt. |
| `smelt_no_furnace` | No furnace: refused at tick 6, 3 logs still in the pack |
| `smelt_single_log` | 1 log, a furnace: refused, the log still a log, nothing left in the furnace |
| `request_menu` | Pack 2 oak logs, owner carrying 1 coal and 1 stick. The list a client would be sent: `4 oak_planks for 1 oak_log`, `2 charcoal for 2 oak_log`, `4 torch for 1 coal + 1 stick`. Choosing the planks line made 4 planks. With the price in the trade slots, a click on the result moved the price to the pack and made 4 torches. |
| `request_hand_over_needs_room` | Every slot full, one of them with a single plain oak plank. A named oak plank handed over for sticks: refused with "Ranger has no room in its pack for 1 oak_planks. Nothing was taken.", the plank still in the trade slot with its name, the pack as it was. With one slot freed: accepted, and the plank is in the pack with its name. |
| `request_choice_off_the_list` | A list of 2 lines: choosing line -1, line 2 or the largest number starts nothing and throws nothing; line 0 is an errand |
| `request_list_rules` | A recipe with three kinds of ingredient shows all three in the tooltip. At most two kinds can be handed over, and only with room in the pack. |

One more check is opt-in because it takes seven and a half minutes (`-Dhallonia.spike.long=true`): the owner's own example. It passed once: 45 spruce logs gave 44 charcoal, fuelled by 1 plank and then 6 charcoal, leaving 38 charcoal and 3 planks.

Not run at all: a click on the request screen. A trade view needs a player, and the public API cannot make one headless. The logic behind the two events is checked with a plain inventory standing in for the trade slots (finding 18).

### Gathering

31 checks. `gather_keeps_tall_trees` came on 2026-12-05 with the owner's rule that a trunk of 7 logs or more is kept, and `gather_out_of_reach` was rewritten for it: a tall trunk is now kept before reach is asked, so that check uses a trunk of 6 with a branch out of reach. The seven added earlier that day came with the whole-tree rules: a tree is taken whole or left standing, a tree with a player's things on it is left, the wait for a sapling, and the 16-block range with a pointer to a tree further off. `gather_out_of_reach`, `gather_trims_for_sapling` and `gather_leaves_wall_on_soil` were rewritten for them. Before that: 23 checks. The first 18 pass on runs 16 to 20, and the four added with the review fixes on runs 19 and 20. `gather_leaves_wall_on_soil` came with the adversarial review. On run 14 `gather_game_grown_tree` failed: the companion went for the nearest drop first, spent its one 4-second allowance breaking leaves to reach a stick, and then wrote off the logs still lying at the trunk. It now fetches logs first and gives up on one drop at a time. The gathering session ran the fixed check 80 times with leaf decay 20 times faster: 80 passes.

| Check | Result |
|---|---|
| `gather_wood_axe` | 4-log tree, iron axe in the pack: 10 ticks of hitting per log (rule: 10), 16 ticks from one log to the next, axe in hand at every break, axe wear 4, 4 logs in the pack, its one sapling planted at the foot, sword back in hand, owner told once |
| `gather_wood_hand` | No axe: 61 ticks per log (rule: 61), empty hand at every break, 4 logs in the pack, replanted |
| `gather_replants` | No sapling in the pack, 3 lying by the tree: felled 3 logs, picked up all 3 saplings, planted 1, kept 2 |
| `gather_trims_for_sapling` | No sapling anywhere: broke leaves with an empty hand, 6 ticks each, until one dropped a sapling, or the leaves ran out, it waited the minute and told its owner it could not replant. Both endings pass. Since 2026-12-07 a spruce log stands on the outer side of each of the five leaves, so none can decay and drop a sapling before it trims: a leaf beside a log stays at distance 1, and only a leaf at 7 decays. |
| `gather_stops_at_count` | Asked for 2 with two 3-log trees: felled the nearer whole (3 logs), left the other, "count reached" |
| `gather_stops_pack_full` | Room for exactly 1 log: broke 1, 3 of 4 left standing, "pack full" |
| `gather_stops_no_tree` | A bare log post, a log on stone, a log under a leaf a player placed: all untouched, "no tree in range" |
| `gather_stops_owner_far` | Owner moved off while it walked to the tree, before any log was cut: stopped 16.1 blocks away with 4 of 4 logs standing, told its owner it picked up 0 logs, and followed. Until 2026-12-05 the owner left after the first log; that is now `triage_owner_far_mid_tree` |
| `gather_resumes_after_fight` | Zombie after the first log: 3 strikes with the sword, zombie dead, then the other logs: 4 in the pack |
| `gather_resumes_after_meal` | Hurt after the first log: no log cut while it ate, then 4 logs in the pack |
| `gather_out_of_reach` | An oak with a trunk of 6 and a branch log above it, 6 of its 7 logs in reach from the ground: nothing cut, the owner told once that it left the tree standing and why, "no tree in range". Until 2026-12-05 it was a 10-log oak, and before that it cut the lowest 7 and left 3 hanging. |
| `gather_keeps_tall_trees` | An oak with a trunk of 7 nearer and one of 6 further: the tall one left whole, the owner told once "its trunk is 7 logs tall, and trees of 7 or more are kept", the short one felled whole and replanted, 6 logs in the pack or lying |
| `gather_game_grown_tree` | An oak grown by the game (4 logs, 56 leaves), asked for every log: broke the leaves in its way, felled all 4, 4 logs in the pack and 0 left lying on runs 16 to 18, replanted. It passes when every log is in the pack or counted as left lying and the stop line says which. |
| `gather_logs_before_other_drops` | A stick walled in beside the tree: all 3 logs picked up, the stick alone given up and reported once |
| `gather_drop_on_leaf` | A stick resting on a leaf within reach: that one leaf broken, the stick picked up |
| `gather_asks_before_block_change` | 4 entity-change-block events; 0 block-break, block-destroy or block-drop-item events; the tree whose event a listener cancelled was skipped |
| `gather_leaves_log_wall` | A 4-log oak with a wall of 6 oak logs against its foot and one log on the trunk's corner, asked for 11 logs: the 4 trunk logs felled, 7 of 7 built logs standing, "no tree in range" |
| `gather_leaves_wall_on_soil` | A 2-high wall of oak logs on soil, nearer than a 6-log oak and touching it corner to corner: 2 of 2 wall logs standing, the oak cut whole from its own foot. Until 2026-12-05 the oak was 8 logs and 1 was left. |
| `gather_leaves_strangers_drop` | 3 spruce logs thrown by someone else and a stick thrown by its owner beside a 2-log oak, asked for 2 logs: the spruce logs left lying and not counted, the stick and its own 2 oak logs in the pack |
| `gather_leaves_tree_in_use` | An oak with a wall torch on it and an oak with an item frame: both left whole, the owner told once for each; a third oak with a vine on it felled |
| `gather_tells_logs_left_standing` | A plugin refuses the top log of a 4-log oak: the owner's last line says it left 1 log standing |
| `gather_waits_for_sapling` | No sapling and no leaf in reach: it waits at the stump; a sapling dropped 5 seconds in is fetched and planted at once |
| `gather_gives_up_waiting_for_sapling` | Nothing falls: it waits 1200 ticks, leaves the stump bare, and its last line says it could not replant the oak |
| `gather_wait_ends_when_owner_leaves` | The owner walks off 40 ticks into the wait: on the next tick the job is set aside, the stump not yet replanted, and the owner told; sent back with a sapling, it replants the stump. Until 2026-12-05 it stopped, "owner too far", and the stump stayed bare |
| `gather_range_one_chunk` | An oak 14 blocks from the owner, beyond the old 12: felled |
| `gather_points_to_far_tree` | No tree it can take within 16 blocks (one has a torch): the owner hears of the free oak 24 blocks to the south-west, not of a nearer oak with a torch 20 blocks north |
| `break_unbreakable_refused` | Its hand sent at bedrock: refused on the first tick, no hunger charged, hand free again |
| `break_block_put_back` | Its hand sent at an oak log that a listener puts back while the game removes it: refused after 62 ticks, no "broke" line, no hunger charged |
| `harvest_crops` | Wheat aged 7, 7, 7, 3: now 0, 0, 0, 3, replanted; 3 wheat in the pack |
| `harvest_stops_no_crop` | Only unripe wheat: untouched, stopped at once |
| `harvest_stops_pack_full` | No empty slot: ripe wheat untouched, stopped at once |

### Triage and the backlog

10 checks. Seven were added on 2026-12-05 with the owner's rule "If interrupted, they would use Eisenhower matrix style triage until all backlog hanging tasks are cleared." The trees and fields are conjured by command in the headless arena. Run once before the triage was built, on `40fe1f8`: the four that compile against that code failed, each with `errand ended early: gather wood` and the tree left part cut or the count never reached; the ninth-job and drop checks need the backlog and have no earlier form. `triage_owner_far_mid_tree` came last, with the rule that walking away in the middle of a tree sets the job aside; run first on the code without that rule, it failed with "It left 3 logs standing in a tree it cut". The last three were added on 2026-12-07 with the companion events table (spike E-06, section 5): they pin rows 2 and 3 with the backlog full, or one short of full, using stand-in errands to fill it. Each passed both on the code before the table and on the code with it; with row 3 reversed to "set the job aside", the first two failed.

| Check | Result |
|---|---|
| `triage_crops_mid_tree` | A crops order on the tick the first log of a 3-log oak breaks: "Ranger will finish the oak at ... first, then gather crops."; the oak felled whole and replanted before the crops started; 3 plants harvested and replanted; wood taken up again, a second oak felled, 6 logs, count reached |
| `triage_follow_mid_tree` | Follow on the first log of a 4-log oak: set aside at once, sword in hand, 2.6 blocks from its owner 40 ticks later, no log cut and nothing taken up meanwhile; after resume the oak felled and replanted, 4 logs |
| `triage_schedule_tidy` | A crops order while it walks to the oak: gathering wood set aside and the crops started in the same tick, "with 0 of 3 logs"; afterwards wood taken up and the oak felled |
| `triage_ninth_refused` | Ten stand-in errands in a row: nine taken, 8 waiting, the tenth refused with the line naming `/companion backlog` and `/companion drop`; a follow order then ended the ninth early, "so it has stopped ... for good"; the backlog listed the eight, oldest first |
| `triage_drop_names_tree` | Follow on the first log, then drop: "Ranger has forgotten 1 waiting job. Nothing will finish the oak at ..., which is part cut."; resume and backlog then said nothing waits; the oak still had 3 of 4 logs |
| `triage_owner_far_mid_tree` | The owner walked 20 blocks off on the first log: set aside on the next tick, 18.9 blocks from its owner with 3 of 4 logs standing, "you are more than 16 blocks away, and the oak at ... is part cut"; it followed, held its sword, and did not go back when its owner returned; after resume the oak felled and replanted |
| `triage_waits_out_of_range` | Follow on the first log, owner 20 blocks from the oak, a craft done on the spot: the owner told once, and not again over 60 ticks, "Ranger has gathering wood waiting 20 blocks to the east of you ..."; taken up on the tick after the owner came back within range, the oak finished |
| `triage_owner_far_mid_tree_backlog_full` | 8 jobs waiting; the owner walked off on the first log of a 4-log oak: stopped on the next tick, 18.9 blocks from its owner, by its own owner-far rule, "Ranger has stopped gathering wood: you are more than 16 blocks away. It picked up 0 logs. It cut 1 more that it had to leave lying. It left 3 logs standing in a tree it cut."; still 8 waiting, gathering wood not set aside |
| `triage_owner_far_mid_plot_backlog_full` | 8 jobs waiting; the owner walked off on the tick a wheat plot was harvested, before it was planted again: stopped on the next tick, 19.8 blocks from its owner, "Ranger has stopped gathering crops: you are more than 16 blocks away. It harvested 1 plant."; still 8 waiting, the plot left bare and the other plant still ripe |
| `triage_owner_far_next_errand_dropped` | 7 jobs waiting; on the first log of a 4-log oak a new errand waited for the oak ("Ranger will finish the oak at ... first, then chore 8.") and the owner walked off: on the next tick, 18.9 blocks from its owner, gathering wood set aside as the eighth job with the owner-far line, and the waiting errand dropped, "errand dropped: chore 8", with "Ranger already has 8 jobs waiting, so it will not take on another." |

### Going round

Following, the companion goes round what it cannot cross, never jumps at a thing it cannot clear, and walks to its owner however far they are. Issue 5 in the [body test plan](../../docs/manualTest_companionBody.md), from the owner on 2026-12-05: "When I am at the side of the house and run around the fenced front in to the house, the ranger character is stuck because it is trying to hop the fence rather than run around the fence like I did." Player heuristics M7 (go round) and M4 (say it early).

**Retest by play and what this change fixes.** The first build was retested on a played world on 2026-12-05 (session F). It said it had no way at a yard walled with trapdoors set upright, where there was one (issue 6); brought beside its owner, it was put partly inside a wall and took damage until it died (issue 7); it searched 2,000 cells every 2 seconds while its owner was out of reach (issue 9). The owner ruled on teleporting (issue 8): "Ranger should not be teleporting to me", and, asked which arrivals may still place it beside them, "Only on /companion come". This change fixes the four. Player heuristics M1, M4, M6, M7 and M8.

A second retest by play on a played world found issue 10: twice it walked itself against a fence on a base one block high, its body's middle in the fence's cell, and said it had no way, since a search from a fence's cell can take no step. This change fixes that too (points 2, 5 and 6 below).

**What following does now** ([FollowSteering.java](src/main/java/dev/hallonia/spike/paper/FollowSteering.java), [WayRound.java](src/main/java/dev/hallonia/spike/paper/WayRound.java)):

1. While the straight line works nothing changes: the same speed, stop distance (3 blocks), sprinting (past 8, when its hunger allows) and checks. `follow_open_ground_same_walk` measures it against the code before way-finding.
2. Walking straight, before each stride it asks whether the step its middle takes next, into the block the straight line to its owner enters half a block ahead of it, is one the walk rules below allow: the same question a route's legs answer. If it is not, it searches at once; it does not walk into a fence, a wall or a closed gate first, nor off a drop of more than three blocks from floor to floor. The line is followed as it is, not rounded to the nearest of the eight directions: at a slant of less than 22.5 degrees to a fence the nearest direction runs along the fence while the line runs into it.
3. When it makes no headway all the same, it looks at the step ahead, towards its owner. No headway is one tick in which it moved less than 0.003 blocks across, once it has walked more than 5 ticks since it last stood still: the ticks are counted while it walks, whether it moves or not, so after its first 5 a single tick of stalling is enough, not 5 in a row. A step it can clear (up one block, with room to jump), it jumps. Anything else it does not jump: it searches for a way to a cell it can stand in within the stop distance of its owner, and no more than a block above or below them.
4. With a way, it walks it cell to cell, jumping only where the floor ahead rises more than a step (0.6). It is at the next cell when its middle is within half a block of the cell's middle across and, after a drop, once its feet are within a block of the cell it drops into: until then it keeps aiming at where it lands. It goes back to plain steering at the end, asking each stride as in point 2. It searches again when its owner has moved more than 2 blocks since the last search, or when it has not reached the next cell within 40 ticks.
5. A search starts where a body can stand: the block its middle is in, or, in the air or out over open air at the top of a drop it may take, the block it lands in. If its middle is in a block where its body has no room while it stands on the ground, pressed into a fence's block on the fence's base say, it first walks back to the middle of the last block its middle stood in, one leg and no search, and searches from there. Put there and remembering none, it walks to the nearest block it can stand in and get to in one straight walk. Not back within 40 ticks, it has no way. A body put anywhere (by `/companion come`, or onto a bed to sleep) forgets the block it last stood in, and any way round it had, even when it is put over the same spot on another floor.
6. A step it was stuck on (the next cell not reached in 40 ticks) is left out of its searches for 200 ticks, so the next search goes another way if there is one; only in the world it was stuck in, so the same blocks in another world, where `come` may bring it, are not left out. It says it has no way only when a search from a block it can stand in finds none, when 5 routes in a row each got it stuck, or when it cannot get back to where it can stand.
7. With no way, it stands still facing its owner and does not jump. The log says so once, with where it stands, what the search came to, where the search started and whether a body can stand there (`start x y z, a standing place`, or `not a standing place`), and the step it was last stuck on; and its owner is told once: "Ranger cannot find a way to you. It waits here." It says it again only after it has reached its owner since.
8. While it has no way, it searches again after 40 ticks, then 80, 160, 320 and 400 at most, each wait doubling after a search that found nothing; the wait goes back to 40 when its owner has moved 2 blocks, when a search finds a way, and when it stops following (its owner within the stop distance, or the steering stopped), so that following again starts with the first wait.
9. However far its owner is, it is never put beside them while it follows. An owner beyond the search's reach (32 blocks) is gone towards leg by leg: the search answers with a route to the cell it can reach that is nearest them, which is never reported as a way to them; it walks that, sprinting when it may, and searches again from its end. Reach is measured counting height, and so is how near a cell is to its owner: an owner 30 blocks across and 30 up a stair is beyond reach, and gone towards up the stair, where before it was taken to be within reach and the search found no way.
10. When it cannot get nearer (its owner in another world, more than 128 blocks away, or no cell it can reach nearer them), it stands and its owner is told once: "Ranger cannot keep up with you. It waits at x y z." It goes on by itself when it can get nearer. `/companion come` fetches it. If its body is unloaded with its chunk while it follows an owner who is by then out of its reach, before its steering has had a tick to say so, the unload says it, once, from where it stood.
11. A straight walk elsewhere (to an attacker, to work, to a bed) forgets any way round it had; following again, it looks afresh from where it is.
12. Jumps and sprints are still reported to its hunger.

**Where its body is put** ([Arrival.java](src/main/java/dev/hallonia/spike/paper/Arrival.java), [StandingPlace.java](src/main/java/dev/hallonia/spike/paper/StandingPlace.java), [Home.java](src/main/java/dev/hallonia/spike/paper/Home.java)). Only `/companion come`, and `/companion fresh` (an operator's test command), put it beside its owner. Joining, it appears where its body stood when its owner left, or at the nearest standing place to that within 3 blocks across and 2 up or down; on the first join since the server started, or after its owner left while it was dead, at its owner's respawn point (their bed or respawn anchor) if they have one, else at the world's spawn. A body that went with its chunk just as its owner left still counts as standing where it stood. After dying it comes back at the respawn point, or the world's spawn, after 5 seconds, once its owner is alive and no monster is within 10 blocks of that place; its owner is told "Ranger was killed. It comes back at your bed in 5 seconds, once no monster is within 10 blocks there." (or "at your respawn anchor", "at your respawn point", "at the world's spawn"). From there it follows on foot. Its body is never saved with the world, so when the chunk it stands in is unloaded it goes with it: that is not taken for a death, and its next body stands where it stood once that chunk is loaded again. Every placement stands it in the middle of a block where the way-finding would stand a body, or floats it in water where its body has room. While there is no place, its owner is told once where it waits, named as the place it tries at that moment (a bed set or lost while it is dead is named as it is), and it tries again every second. A `/companion come` that finds no ground beside its owner is answered each time and changes nothing else: the body stays where it is, and a body still to come keeps its own place and its own wait.

**Not on the other walks.** Walking to work (a table, a furnace, a tree, a field, a drop), closing with an attacker and walking to its bed use `closeIn`, which walks straight, jumps when blocked and gives up beyond 24 blocks, as before. Way-finding there was tried: one full run ended not as expected, because `gather_logs_before_other_drops` also left an oak sapling it said it could not get to, which the straight walk had reached. So it stays with following, and the rest is a known limit below.

**Standards alignment:**

| Element | Standard | Disposition |
|---|---|---|
| The search | A* (Hart, Nilsson, Raphael, 1968), with an admissible distance estimate | Adopt: [WayFinder.java](core/src/main/java/dev/hallonia/spike/core/WayFinder.java). The estimate is the straight line to the nearest a cell near the owner could be: what is left across to the circle round them and what is left up or down beyond a block, together. No walk is shorter, and it is measured as the reach is, counting height. |
| Where a body can walk | The game's own walk-node rules for a mob one block wide and two tall (`WalkNodeEvaluator`, 26.1.2 source) | Adapt: read from the game and restated as Hallonia's rules in plain types, [Steps.java](core/src/main/java/dev/hallonia/spike/core/Steps.java) and [BlockTerrain.java](src/main/java/dev/hallonia/spike/paper/BlockTerrain.java). Tailored: a floor must hold the body's footprint (below), every step is swept across the edge it crosses, which the game does only from beside a fence or a closed door, and a search starts only from a block a body can stand in, where the game starts from a block under a corner of the mob's box (below). Left out: the extra cost of water and of cells beside fire or harm, rails, honey, lily pads, big mobs, and a mob with a target dropping further. |
| The sweep across a corner | Separating axis theorem for convex shapes | Adopt: the body's swept box is the hull of its two footprints, tested against each collision box on three axes. |
| Core and plugin | Ports and adapters | Adopt: the search sees the world only through [Terrain.java](core/src/main/java/dev/hallonia/spike/core/Terrain.java), three questions in plain numbers; `BlockTerrain` is the Paper adapter, and `StandingPlace` asks it too, so placing and walking follow one rule. |
| A search that could run on | An expansion budget and a defined fallback | Adopt: at most 2,000 cells looked beyond and none further than 32 blocks from the start, both Hallonia's own numbers. Past either the answer is no route, never part of one, except for an owner beyond reach, where it is a route towards them, marked so. |
| Searching again after none was found | Exponential back-off (the retry pattern's back-off, Azure Architecture Center) | Adopt: [SearchBackoff.java](core/src/main/java/dev/hallonia/spike/core/SearchBackoff.java), 40 ticks doubling to 400, reset by a change (the owner moved) or a success. No jitter: one companion per owner, nothing to spread out. |

**A stock way first.** A mannequin is a `LivingEntity`, not a `Mob` (read from the 26.3 build 273 API jar). Paper hands out its `Pathfinder` only through `Mob#getPathfinder`, and no other type in the API refers to it, so it does not apply to the body.

**The walk rules as built:**

| Rule | Source | Proof |
|---|---|---|
| Up one block at most: a floor up to 1.125 higher, with room overhead to jump | The game's: `WalkNodeEvaluator.DEFAULT_MOB_JUMP_HEIGHT`, `getMobJumpHeight`, `getNeighbors` | `upAStepOfOneBlock`, `notUpAStepOfTwoBlocks`, `noJumpUnderALowCeiling`, `follow_jumps_a_step` |
| A body stands only on a surface that holds it: the top of a collision box under its footprint (0.6 by 0.6 at the cell's middle) by at least half its width each way, with the 1.8 above it free. A board set upright, a pane, bars, a fence post or a lantern's knob is no floor; beside a board at a cell's edge it stands on the ground. A fence or a wall reaches half a block up into the block over it: on a carpet laid on a wall it stands at the wall's top, and on a carpet laid on a fence not at all | Hallonia's own, over the game's `getFloorLevel` (the highest point of the shape below). The game never jumps a mob onto a fence, a wall or a trapdoor (`findAcceptedNode`, `FENCE`, `TRAPDOOR`); that a pane or bars one block high is not climbed either is Hallonia's own, from heuristic M7 | `way_terrain_thin_shapes` (25 answers: slab, carpet, trapdoor laid flat and flush, stair top; upright trapdoor, pane, bars, a line of panes, fence, lantern), `follow_round_trapdoor_yard`, `follow_round_pane_yard`, `follow_round_bars_yard`, `way_terrain_under_a_low_floor` (a carpet on a fence and on a wall) |
| No step across a board or past its end: the body's box is swept from cell middle to cell middle at the higher floor (a jump: the floor it lands on; a drop: its own) | Hallonia's own. The game sweeps a mob's box only from beside a fence or a closed door (`canReachWithoutCollision`) | `aBoardOnTheEdgeAheadIsNoStepAtAll`, `aCornerIsNotCutPastTheEndOfABoard`, `roundAWallOfBoardsByItsGap`, `follow_round_trapdoor_yard` |
| Down 3 blocks at most, counted by block, and a fall of no more than 3.0 from floor to floor: off a slab onto the bare floor three blocks down (3.5) it does not go, onto a slab there (3.0) it does | By block, the game's: `tryFindFirstGroundNodeBelow` with `LivingEntity.getMaxFallDistance` (3 with no target). From floor to floor, Hallonia's own, at the game's safe fall distance (`Attributes.SAFE_FALL_DISTANCE`, 3.0). The game's fall damage is the fall less 3, rounded down (`LivingEntity.calculateFallDamage`, 26.3): counted by block only, a drop off a slab (3.5) or a path (3.9375) costs nothing only by that rounding, with nothing to spare for a jump's height or a landing a little lower | `downADropOfThree`, `notDownADropOfFour`, `aDropOfThreeBlocksCountedByBlockButMoreFromFloorToFloorIsNotTaken`, `aDropOfExactlyThreeFromFloorToFloorIsTakenFromARaisedFloor`, `follow_down_a_slab_drop_unhurt` (3.0 off a slab onto a slab, no damage) |
| On a route, a drop is done only once its feet are within a block of the cell it drops into; until then it keeps aiming at where it lands | The game's: a mob is at a path node only within 1.0 of its height (`PathNavigation.followThePath`, `getMaxVerticalDistanceToWaypoint`, 26.1.2). Falling, a body is carried on across: aiming at the next cell too soon, it passed a step one block wide and fell two drops of three as one, 6 blocks, 3.0 damage | `StepTest`, `follow_down_two_drops_on_a_way_round` |
| No cutting corners: a diagonal only when both cells beside it are open; a diagonal that takes a jump, onto a block or up a rise of more than a step, only when both are open one block up too | The game's: `isDiagonalValid`, at this height. One block up, Hallonia's own: the jump carries the body there | `noCuttingACornerWhenOneSideIsBlocked`, `aCornerIsNotCutPastABlockOnEitherSide`, `aDiagonalJumpOntoABlockIsNotTakenPastABlockBesideItAtJumpHeight`, `aDiagonalRiseThatTakesAJumpIsNotTakenPastABlockBesideItAtJumpHeight` |
| A rise of 0.6 or less is walked up, not jumped | The game's: `Attributes.STEP_HEIGHT` (0.6) | `aRiseNoHigherThanAStepIsNoJump`, `way_terrain_thin_shapes` (onto a slab, a carpet, a trapdoor laid flat, with no jump) |
| Water: it floats at the surface. Put under the surface, it floats half a block up only where its body has the room a standing place has | The game's: `getFloorLevel` for a mob that can float. The room, Hallonia's own: the rule above | Floating while it walks: not in a check yet. Put under a roof: `demo_come_not_under_a_flooded_roof` |
| An open fence gate and an open door are passed; a closed door is a wall | The game's: `DOOR_OPEN`, `DOOR_WOOD_CLOSED`, `DOOR_IRON_CLOSED` | `follow_open_gate_not_closed` (gates). Doors are not in a check yet; MOV-08 covers an open door by hand. |
| Nothing harmful is walked into | The game's: `DAMAGING`, `LAVA`, `FIRE` | The list is [StandingPlace](src/main/java/dev/hallonia/spike/paper/StandingPlace.java)'s, not a second one. Not in a way-round check yet. |
| Walking straight, each stride first asks whether the step into the block its line enters half a block ahead is one these rules allow; if not, it searches | Hallonia's own (issue 10): walking straight it met a fence's rail with its middle inside the fence's block and slid along it | `follow_fence_line_on_a_base_at_a_slant`, `StraightAheadTest` |
| A search starts from the block its middle is in, if a body can stand there; in the air, or out over open air at the top of a drop it may take, from the block it lands in. With its middle on the ground in a block where its body has no room, it walks back to the middle of the last block it stood in first | Hallonia's own, in place of the game's `getStart`, which starts from a block under a corner of the mob's box and, with none to stand in, from the block itself: from a fence's block no step can be taken (issue 10) | `follow_from_inside_a_fence_cell`, `follow_down_a_slab_drop_unhurt`, `LastStandingTest` |
| Put where it cannot stand and remembering no block it stood in, it walks to the nearest block it can stand in, by the order a body is put in, that it can get to in one straight walk: no more than a jump up or a safe drop down, and nothing in its body's way from where it stands | Hallonia's own: the nearest alone was on the far side of the fence it was pressed against | `follow_from_inside_a_fence_cell` (it fails without the last test) |
| A body put somewhere is put in the middle of a block where it can stand, by the rule above | Hallonia's own (issue 7: put off the middle, a body 0.6 wide reached 0.13 into a wall and took the game's in-wall damage, `LivingEntity.baseTick` with `Entity.isInWall`) | `demo_fresh_facing_wall`, `demo_come_facing_wall` |

**Hallonia's own numbers**, each a named constant: a step it was stuck on is left out for 200 ticks (`StuckSteps.FORGET_AFTER_TICKS`); 5 routes in a row stuck before it says it has no way (`WayRound.MOST_STUCK_ROUTES`); the next cell is due within 40 ticks (`WayRound.RECHECK_TICKS`); searching again after none was found waits 40 ticks, doubling to 400 (`SearchBackoff`); a leg towards an owner beyond reach ends within 1 block of the nearest any reachable cell could be (`WayFinder.NEAR_ENOUGH`); a floor holds a body when it lies under half its width each way (`BlockTerrain.HOLDING`); a place near a spot is looked for 3 blocks across and 2 up or down (`NearbyCells`); walking straight, it looks half a block ahead of its middle, more than it moves in a tick (`StraightAhead.LOOK_AHEAD`); a body that moved more than a block across between two ticks was put there, and forgets the block it last stood in (`LastStanding.PUT_THERE`), as a body put anywhere by `come` or onto a bed does wherever it is put; walking back, it is there within 0.2 of the block's middle, its whole body inside the block (`WayRound.IN_CELL`). The 128 blocks it keeps up to are read from the server: `World#getSimulationDistance` (10 chunks on the default settings, 160 blocks, the distance from a player within which the game ticks an entity; its `DistanceManager` gives a player's chunk the entity-ticking level and each chunk further one level more), less 2 chunks so that it stops while it is still moving, whichever block of its chunk its owner is in.

**Checks** ([WayRoundChecks.java](src/headless/java/dev/hallonia/spike/paper/WayRoundChecks.java), [WayTerrainChecks.java](src/headless/java/dev/hallonia/spike/paper/WayTerrainChecks.java), [FollowFarChecks.java](src/headless/java/dev/hallonia/spike/paper/FollowFarChecks.java), [ArrivalChecks.java](src/headless/java/dev/hallonia/spike/paper/ArrivalChecks.java)). Every wall, fence, gate, trapdoor, pane, lantern and step is conjured by command on the arena floor; the stand-in owner is moved by the check. `follow_round_fenced_yard` was written first and run on the code before way-finding, where it failed as the owner saw it. The three checks for issues 6 and 7 were written first and failed on the code before this change: `follow_round_trapdoor_yard` timed out 3.99 blocks from its owner, having walked into the side wall's block and been stuck on its route 3 times, and told its owner "Ranger cannot find a way to you. It waits here."; `demo_join_facing_wall` and `demo_come_facing_wall` (now `demo_fresh_facing_wall` and `demo_come_facing_wall`) put the body 0.17 from the wall's face and it lost 6.5 health to in-wall damage in 100 ticks, inside a block on every tick. `follow_round_pane_yard` and `follow_round_bars_yard` failed there too: it jumped onto the low wall and over it, 2 jumps. The two checks for issue 10 were written first and failed on the code before its fix: `follow_from_inside_a_fence_cell` said "no route after looking at 1 cells" and told its owner it had no way, as in play, and `follow_fence_line_on_a_base_at_a_slant` had its middle in the fence's block for 145 ticks, sliding along the rail. Each was also run against a deliberately broken fix: with the straight walk's question asked in the nearest of the eight directions, the fence line check failed (1 tick in the fence's block), and without the test that the body can get to the nearest standing place, the other walked back into the fence and said after 40 ticks that it had no way. `follow_down_a_slab_drop_unhurt` passed on the code before the fix, which refutes the guess that a drop counted by blocks caused the single hits seen in play; it failed on a first build of the fix that walked back at the edge of a drop. After the fix for issue 10, three walk rules were tightened, each with a check that failed first: `way_terrain_under_a_low_floor` stood a body on both carpets at 0.0625, inside the post below; `follow_down_two_drops_on_a_way_round` took the step's leg as done while the body was still high over it, was carried past the step and fell 6.000 at once, losing 3.0 health; and `follow_down_a_slab_drop_unhurt`, made a fall of 3.0, failed against a rule that refused exactly 3.0. After those, ten checks came with fixes to following and to where the body is put, and all ten were run once against the code before the fixes, where each failed on the fault it was written for (the numbers are in the table rows): `inside_a_block_sees_a_fence_below`, `follow_after_closing_in_leaves_its_old_way`, `follow_searches_soon_after_its_owner_came_close`, `follow_unloaded_as_its_owner_went_says_it_cannot_keep_up`, and six in [Demo companion with a stand-in owner](#demo-companion-with-a-stand-in-owner). Three of the fixes have unit tests only: the estimate counting height (`DestinationTest`, and `WayFinderTest`'s stair, which answered no route before), a body put somewhere forgetting where it stood (`LastStandingTest`), and a step stuck on in one world not left out in another (`StuckStepsTest`).

| Check | Result |
|---|---|
| `follow_round_fenced_yard` | The owner moved into a yard fenced on its near side and front, open by the house on the far side: round and in, 125 ticks after the owner moved, 2.68 blocks from them; no jump; nothing said |
| `follow_no_way_waits` | Fenced in on all sides: stood, moved 0.00 blocks, told once, not again when the owner moved 3 blocks more; a fence taken out, it came 36 ticks later; fenced in again, told again; no jump |
| `follow_jumps_a_step` | A one-block step across the arena: jumped once, at the step, never went round, arrived 37 ticks after the owner moved |
| `follow_open_gate_not_closed` | A closed gate in the straight line, an open one on the far side: in at the open one, 100 ticks, without walking into the closed one first; never had no way; no jump |
| `follow_round_moving_owner` | The yard again, with the owner moving twice more while it was on its way: arrived, 2.70 blocks from where they were at last |
| `follow_open_ground_same_walk` | Open ground, 13 blocks: 43 ticks and 2.8984 blocks, the same as on the code before way-finding; 0.00 off the line; no jump, never went round |
| `follow_round_trapdoor_yard` | Issue 6: a yard walled one block high with upright trapdoors, the side walls' boards towards the yard, a gap one block wide in the front, a path of trapdoors flush with the ground, two lanterns; owner on the path by the house, 5 blocks across the side wall: round to the gap and in, 54 ticks, 2.79 blocks from them, on the ground, never inside a block, no jump, nothing said |
| `follow_round_pane_yard`, `follow_round_bars_yard` | The same yard with its sides of glass panes, or of iron bars: round to the gap, 53 ticks, no jump |
| `way_terrain_thin_shapes` | 25 answers of the port, each as expected (listed in the rule above) |
| `follow_long_walk_open_ground` | The owner 40 blocks off on a stone strip: there in 139 ticks, sprinting 116 of them, never more than 0.281 blocks in a tick, never went round, nothing said |
| `follow_long_walk_round_a_wall` | The same with a wall two high across the strip, open only at its edge, so the owner is beyond the search's reach when it meets the wall: a leg through the gap towards them, then the rest; 157 ticks, never more than 0.281 blocks in a tick |
| `follow_cannot_keep_up` | The owner moved 200 blocks off, then 10 more, then into the nether: it stood (0.00 blocks) and its owner was told once "Ranger cannot keep up with you. It waits at x y z."; back within 10 blocks, it came in 26 ticks; out of reach again, told again |
| `follow_searches_less_often_with_no_way` | Issue 9: fenced in, its owner 8 blocks off: 5 searches in the 800 ticks from its first, where a search every 40 ticks made 21; told once |
| `follow_fence_line_on_a_base_at_a_slant` | Issue 10: a line of fences on the edge of a base one block high, the owner beyond it and below at 14 degrees to the fence: along the base to the fence's end and round, 115 ticks, 2.90 blocks from them (111 and 2.99 until a drop on a route was done only once the body is down at it); its middle never in a fence's block; nothing said |
| `follow_from_inside_a_fence_cell` | Issue 10: its body put on a curb with its middle 0.075 inside a fence's block, a ditch beside the curb, its owner 15 blocks off beyond the fence: walked back into the ditch, then round the fence's end, 103 ticks; never said it had no way |
| `follow_down_a_slab_drop_unhurt` | Off a slab on a platform onto slabs three blocks down, a fall of 3.000 from floor to floor: no damage (20.0 before and after), did not turn back at the edge, arrived 45 ticks after its owner moved. Until the drop was judged from floor to floor it went off the same platform onto the bare floor, a fall of 3.500, also with no damage; that drop it now does not take, and on that platform it says it has no way |
| `follow_down_two_drops_on_a_way_round` | A platform six high with a step one block wide below its edge, three high, reached on a way round past a fence: two falls of 3.000, landing on the step in between, no damage; arrived 94 ticks after its owner moved |
| `way_terrain_under_a_low_floor` | A carpet on a fence: not stood in. A carpet on a wall: stood on at 0.5, the wall's top |
| `demo_fresh_facing_wall`, `demo_come_facing_wall` | Issue 7: an owner facing a wall 2 blocks ahead, standing where in its block the owner stood in play: put in the middle of the block before the wall; no damage and never inside a block in 100 ticks |
| `inside_a_block_sees_a_fence_below` | The checks' own test for a body inside a block: a body a quarter block down into a fence post's top, its feet in the block above the fence, is inside; one on the post's top is not. Failed before the fix: the block below was not asked |
| `follow_after_closing_in_leaves_its_old_way` | The fenced yard, a bare body and steering: on its way round from tick 8, pulled off it by a straight walk for 20 ticks, then following again: 0 ticks on its old way, a new search at tick 60, with its owner at tick 176, 2.92 blocks off. Failed before the fix: 124 ticks on its old way and no new search |
| `follow_searches_soon_after_its_owner_came_close` | Fenced in, 3 searches with no way (waits 40, 80, 160); its owner stepped within the stop distance and it stopped following; its owner walked off: 2 searches in the next 100 ticks. Failed before the fix: 1, the wait doubled to 320 |
| `follow_unloaded_as_its_owner_went_says_it_cannot_keep_up` | Its owner gone 200 blocks and its body unloaded in the same tick: told once, on the unload's tick, "Ranger cannot keep up with you. It waits at x y z." from where it stood, then, since the owner's parts of 2026-12-07, "Ranger is too far away". Failed before the fix: told only a tick later, by the new body the harness puts back, which in the game would not come while the chunk stays unloaded |
| `demo_join_where_it_stood`, `demo_first_join_at_bed`, `demo_first_join_at_world_spawn`, `demo_return_at_respawn_point`, `demo_unloaded_body_comes_back_where_it_stood` | Where it appears and comes back, in [Demo companion with a stand-in owner](#demo-companion-with-a-stand-in-owner) |

**Runs:** with the fixes to following and to where the body is put, the full command ran 5 times in a row, each with 428 unit tests (7 of them new: in `LastStandingTest`, `DestinationTest`, `WayFinderTest` and `StuckStepsTest`) and 174 checks (10 of them new): the first ended not as expected only because the expected total still said 164, and judged against 174 it was as expected; the other 4 ended as expected. Every going-round, terrain, arrival, join and return check gave the same numbers on all 5, and the same as before these fixes, block coordinates aside (the new checks move later arenas along); the known gaps failed and nothing else. With the walk-rule fixes after the fix for issue 10, the full command ran 5 times in a row, each with 421 unit tests (14 of them new: `CellTest`, `StepTest` and seven in `StepsTest`) and 164 checks (2 of them new): all 5 ended as expected, and every going-round, terrain, arrival and return check gave the same numbers on all 5; the known gaps failed and nothing else, and the blaze and the vex passed on all 5. Against the code before those fixes, two numbers changed: `follow_fence_line_on_a_base_at_a_slant` arrived in 115 ticks, 2.90 blocks from its owner, against 111 and 2.99, and `follow_down_a_slab_drop_unhurt` falls 3.000 onto slabs where it fell 3.500 onto the bare floor. On the code with the fix for issue 10 the full command ran 5 times in a row, each with 407 unit tests (21 of them new: `StraightAheadTest` and `LastStandingTest`) and 162 checks (3 of them new): all 5 ended as expected, and every going-round, terrain, arrival and return check gave the same numbers on all 5. The known gaps failed and nothing else; the blaze and the vex passed on all 5. The numbers in the table above are from those runs: a check that meets a fence or a closed gate now looks for a way before it walks into it, so the yards and the gate are a few ticks quicker than before the fix (125 ticks against 130, 100 against 105, 53 against 59). Before the fix for issue 10: the full command ran 5 times in a row, each with 386 unit tests (29 of them new since the first going-round change) and 159 checks (15 of them new): all 5 ended as expected. Every going-round, terrain, arrival and return check above passed on all 5 runs with the same numbers each time. The blaze failed once (run 1), as it does about one run in ten. One earlier run on this change, before the 5, ended not as expected on `gather_game_grown_tree` (2 drops it gave up on, on a tree the game grew), which touches none of this code and passed in all 5.

**Known limits:**

- It opens no door or gate. A closed one is a wall to it.
- It does not walk off a drop of more than three blocks, counted by block, nor one that falls more than 3.0 from floor to floor (off a slab or a path onto ground three blocks down), even where its owner jumped down: with no other way down it says it has no way (the game's safe drop for a mob is 3, and its safe fall distance 3.0). Before the fix for issue 10 the straight walk took any drop: off a ledge of 4 it lost 1.0 health, and of 5, 2.0.
- Walking straight at its owner, not on a way round, it aims at its owner while it falls, so it can be carried past a step one block wide below a drop and fall the next drop too: with the fence taken out of `follow_down_two_drops_on_a_way_round` it walked straight off the platform and fell 6.000 at once, losing 3.0 health. On a way round it keeps aiming at the step until it is down (above). Not fixed.
- It may walk across a field of crops on its way round (M2 asks it not to).
- It does not build or break anything to get through.
- Riding, boats, ladders, climbing and swimming a long way are not built: an owner on a rail, in a boat or in flight leaves it behind, and it says it cannot keep up once it cannot get nearer.
- Nothing is kept across a server restart: not a route, not the steps it was stuck on, not where its body last stood. The first join after a restart is at the owner's respawn point or the world's spawn.
- A body whose chunk is unloaded is not there until a player brings that chunk back; `/companion come` fetches it at once.
- Walking to work, closing with an attacker and walking to its bed do not go round, and give up beyond 24 blocks (see above).
- It does not tell a short swim from a walk: the game's extra cost for water is left out, so it may swim where a player would walk round.
- A floor given by the API as several boxes, each thinner than half a body, is not taken as a floor even where together they would hold it. None such was found among the shapes checked.
- After long waits with no way, it may take up to 20 seconds to notice that a way has opened, unless its owner moves.
- Paper only. NeoForge has none of this.

### Review fixes

On 2026-12-04 the pushed code was reviewed against the clean code foundation (`standards/clean-code-foundation.md` in the owner's standards repository). Nine defects in behaviour came out of it, all of one kind: something went wrong and nothing said so (principle C7). Build `64c1f4f` fixes them. "Old code" is the build before, `5acb658`.

| # | Defect | Fix | Check | Seen failing on the old code |
|---|---|---|---|---|
| 1 | A named or worn item handed over on the request screen was destroyed when the pack had room for a plain one only | The room is asked for the items themselves, on a copy of the pack, before anything moves | `request_hand_over_needs_room` | Not run: the check does not compile against the old code |
| 2 | A refused hand-over was a click that did nothing | `handOver` answers with the errand or with the reason, and the screen sends the reason as chat | `request_hand_over_needs_room`, `request_menu` | Not run, as above. The chat line itself needs a client (REQ-16). |
| 3 | The test-town report could print PASSED with a console answer missing, and never failed on villagers, golems or buildings | Answers are matched by place only when all were given; the counts and the buildings are judged | [test_town_report.py](test-world/test_town_report.py), 11 tests | Yes: the old script passed a log with every yard answer taken out |
| 4 | Logs built against a tree were felled with it | Logs spread sideways only inside the crown | `gather_leaves_log_wall` | Yes: 0 of 7 built logs left, 11 logs in the pack |
| 5 | A meal the game finished on the tick a fight began left its effects on and the apple in the pack. The piece being eaten was in the hand and in the pack at once | The piece leaves the pack when the meal begins and goes back if the meal is cut short; a finished meal counts | `hunger_meal_cut_short_at_end`, `hunger_meal_cut_short_midway` | Yes: Regeneration on with 2 of 2 apples left and no food added |
| 6 | A block that still stood after the break was reported as broken and charged. A block that cannot be broken was hit for ever | The block is looked at again after the break; no damage a tick is refused at once | `break_block_put_back`, `break_unbreakable_refused` | Yes: "broke oak_log" with 0.005 charged; still hitting bedrock after 150 ticks |
| 7 | It picked up what anyone had thrown down and counted logs among it as gathered | An item someone other than its owner threw is left alone | `gather_leaves_strangers_drop` | Yes: 3 spruce logs taken |
| 8 | An exception in one companion's tick stopped every later companion's tick. Every player was made operator whatever the server listened on | Each tick runs through [TickGuard.java](core/src/main/java/dev/hallonia/spike/core/TickGuard.java); operators only when `server-ip` keeps the server on this machine | `demo_tick_guard`, `demo_operators_local_only` | Not run: new code |
| 9 | `/companion hunger 5 NaN` set the saturation to NaN for good | NaN and Infinity are refused, and a refusal says what was wrong | `hunger_command_refuses` | Yes: "saturation NaN" |

What the fixes changed that a tester will notice:

- **Trees:** a branch that leaves a straight trunk below the leaves is now left standing, and a trunk four logs wide is felled as four trees. Neither has been tried on a tree the game grew (GTH-27, GTH-28).
- **Thrown items:** it no longer takes what another player threw down. It still takes what you throw.
- **Meals:** while it eats, the pack shows one piece fewer.
- **Operators:** unchanged on this server, which has `server-ip=127.0.0.1`.

The six structural gaps from the same review are under [Structure fixes](#structure-fixes).

### Structure fixes

The same review found six gaps in how the code is put together. Build `3911429` closes them, with behaviour unchanged. Which standard each part follows, and where it does not and why, is in the [standards alignment table](../../docs/standards-alignment.md).

| Gap (principle) | Before | After |
|---|---|---|
| The shared core existed by comment only (A1, S5, C8) | One package and one source tree. Nothing stopped a rule from importing a game class. Production code used a constant and a helper that lived in the check code. | `core` is a Gradle project of its own, compiled with nothing on its classpath: 16 classes, 968 lines at that change. Three layers, each compiled against the ones before it. The 5 uses of check code from production are gone. The ports still carry Paper types: [decision 1](../../docs/decisions/0001-core-module-now-port-types-later.md). |
| Four classes with several jobs each (S1, C10) | `DemoCompanion` 438 lines, `GatherWood` 424, `DemoMode` 369, `Checks.java` 1,276 | 238, 210, 121 and 73 at that change. The largest production class is now `SmeltErrand` at 265 lines; no production method is longer than 30 lines. |
| The same idea written more than once (C12) | The leash distance twice, the pack's slot count in three places, walking, collecting, replanting and the stop report copied in both gathering errands, the check harness in both spikes | One of each constant. The gathering errands share [WalkToSpot.java](src/main/java/dev/hallonia/spike/paper/WalkToSpot.java), [NearbyDrops.java](src/main/java/dev/hallonia/spike/paper/NearbyDrops.java), [Planting.java](src/main/java/dev/hallonia/spike/paper/Planting.java) and [GatherStop.java](src/main/java/dev/hallonia/spike/paper/GatherStop.java). Left apart on purpose: see below. |
| Pure logic tested only inside a live server (C9, P2) | No unit test | 280 JUnit tests of the core, under a second, no server. 82 tests of the four Python scripts. Writing them found one defect: the request list offered an item twice when the pack could smelt it and the owner could help craft it. Fixed. |
| No one command, no CI, exit 0 whatever happened (C15) | A hand-written `javac` script, then the server by hand; a failed check did not fail anything | `./gradlew check headlessChecks` ends in `AS EXPECTED` or fails. CI builds and runs the unit tests on every pull request: [decision 3](../../docs/decisions/0003-server-checks-stay-out-of-ci.md). The NeoForge spike has the same command, runs on 26.3 too, and shares 23 check ids with this spike. |
| No record of which standard is followed where (comply or explain) | None | The [alignment table](../../docs/standards-alignment.md) and three [decision records](../../docs/decisions/) |

**Proof that behaviour is unchanged:** on the fully merged code the full command ran 14 times one after another on 2026-12-04. 13 ended as expected. The one that did not was the pack-full check below, before it was corrected; the 6 runs after that all ended as expected. Each run is the full command above: 278 unit tests, then 113 checks in a server, judged against [expected-results.tsv](expected-results.tsv).

**Left apart on purpose** (two things that look alike and are not the same rule):

- `Approach` and `WalkToSpot`. A craft or smelt has arrived when the block is within reach; a gatherer has arrived when it has stopped at its spot, and may break a leaf on the way. They share the walking allowance, `Approach.MOST_WALKING_TICKS`.
- Collecting after a tree and after a crop. Wood fetches one drop at a time, logs first, with 80 ticks for each. Crops give everything one plant dropped 60 ticks. The radius differs too: 4.0 blocks and 2.5. Only the search for drops is shared.
- The check harness in the two spikes: [decision 2](../../docs/decisions/0002-check-harness-copied-in-both-spikes.md).

**Two checks were too strict, found by running the checks many times.** Each failed on a run where the companion did everything right, so each was a defect in the check:

- `gather_drop_on_leaf` asked for exactly one stick in the pack. The leaf it breaks drops a stick of its own about one time in fifty. It now asks for at least one.
- `gather_stops_pack_full` asked for exactly one log cut. About one run in ten the first log lands where the companion cannot get to it; it then says so, cuts the one that fits, and reports the one left lying. Both endings now pass, and the pack must hold exactly the one log more in either.

**Still open:**

- The ports in plain types, and with them the recipe book's static instance (decision 1).
- From the adversarial review, left as they are with the reason beside the code: items dropped by a block that something puts back (5), merged item stacks and who threw them (6), an offer for a named item left off a full pack's list (10), a check swapped for another at the same count (14), and that a log was truly out of reach in `gather_stops_pack_full` (16).
- The pack screen's click, drag and close handlers and the request screen's two click handlers have no check: each needs a player's open inventory view. Join, the `/companion` words, quit and the right-click that opens the screens are checked since 2026-12-04 with a stand-in player ([StandInPlayer.java](src/headless/java/dev/hallonia/spike/paper/StandInPlayer.java)). Not through that stand-in: `mob`, which changes the world's difficulty for every check, `swing`, and `skin own`.
- Many checks still assert on the wording of log lines.
- `GatherChecks.java` (about 1,600 lines) and `HungerChecks.java` (about 1,400) are large files of many small checks. They were not split.
- A soak of 20 runs in a row on 2026-12-04 ended as expected 19 times. The one failure was `harvest_crops`, a third check that was too strict: a wheat plant the companion had just put back had grown a stage before the check looked, and the check asked for age 0 exactly. It now asks that the three plots were put back (younger than the plant left alone) and that the young one was left.
- The headless checks are not in CI.

### Adversarial review

On 2026-12-04 a second model family reviewed `main` (commit `d90b885`) with one brief: prove the claims wrong. It was Codex, run read-only, at the owner's suggestion, because the code and the claims were both written by Claude. It reported 22 findings. Each was checked against the code before anything was changed.

**On the restructure it found no regression:** it compared the split classes with the files they replaced and found the order of effects and the gathering clocks unchanged. The defects it found were elsewhere.

| # | Finding | Checked | What was done | Proof |
|---|---|---|---|---|
| 1 | The operator rule accepted any host name starting with 127, and the rights outlived the visit | True | The address has to be written out in full. Rights given on joining are taken back on quitting. A tunnel or proxy on the same machine cannot be seen: written beside the rule. | `demo_operators_local_only` (11 refused, 5 accepted), `demo_join_commands_quit` |
| 2 | Any mode but exactly `demo`, a typing slip included, ran the checks: arenas built in the first world, then the server stopped | True | The checks run only for `mode=checks`. Anything else does nothing. | Started with no mode and with `Demo`: `SPIKE|not started`, no world touched |
| 3 | `/companion mob` changed the difficulty for everyone and needed no rights | True | Operators only | `demo_join_commands_quit` |
| 4 | CI did not compile the check layer or build the jar, though its step said "three layers" | True | `check` depends on the jar | `gradlew check --dry-run` lists `compileHeadlessJava` and `jar` |
| 5 | A block that something puts back has still dropped its items | True, and not ours to close | Written beside the code as a known limit | None |
| 6 | Item stacks that merge take the thrower of the larger one, so a stranger's few logs can be taken, or the companion's own left | True by reading the game's rule, not tried | Written beside the code as a known limit, both ways round | None |
| 7 | The top of a wall beside a taller trunk passed for the lower part of a leaning trunk, so the wall was felled | True, reproduced | A trunk leans only where the log diagonally above has no log under it | `gather_leaves_wall_on_soil`: fails without the fix (0 of 2 wall logs left) |
| 8 | Dressing the body during a meal, with an empty main-hand slot, counted the meal as eaten | True, reproduced | Dressing stops a meal first | `hunger_meal_ends_when_dressed`: fails without the fix (bread lost) |
| 9 | A body killed by a slime's touch went on working for the rest of that tick | True, reproduced. Older than the restructure. | The tick ends there | `demo_dead_body_does_no_work`: fails without the fix (1 tick of work with a dead body) |
| 10 | An offer that needs a named item can be left off the list when the pack is full | True | Written beside the code as a known limit. Nothing is lost by it. | None |
| 11 | A line number from the client outside the list threw in the event handler | True | A line that is not on the list is nothing | `request_choice_off_the_list` |
| 12 | A check that threw was written as FAIL, which a known gap is expected to be | True | A check that threw is written as ERROR, on both platforms, and the verdict never accepts it | 2 tests of the verdict |
| 13 | If the old results file could not be deleted, it could be judged as this run's | True | The task fails if it cannot delete it | Not tried: needs a file that cannot be deleted |
| 14 | A check id that appears twice hides the earlier result. A check swapped for another at the same count is not noticed. | True | The first is fixed: a repeated id fails the verdict. The second is left: the count catches a check added or dropped, and a renamed one shows in the diff of the check's own file. | 2 tests of the verdict |
| 15 | The documented long check could not be run through the one command | True | `-Plong` passes it on, and the expected results list it as optional | 3 tests of the verdict. The long run itself was not made. |
| 16 | `gather_stops_pack_full` took the companion's word that a log was out of reach, and counted items of any kind | Partly | It now counts oak logs. That the log was truly out of reach is still the companion's word: left open. | The check |
| 17 | `gather_drop_on_leaf` could pass with the placed stick lost, if the leaf dropped another | True | The placed stick has a name, and that stick has to be in the pack | The check |
| 18 | The loosening of `harvest_crops` had no evidence behind it | True of what was on `main` | The soak gave the evidence: ages `[1, 0, 0, 3]` on the failing run, a replanted plant one stage on. Only the age assertion was changed. | The soak, run 5 |
| 19 | The test-town report matched answers to questions by their place, so one missing and one doubled answer could still pass | True | Each test's result is stored under its own name and read back | 12 tests, and a trial world built end to end |
| 20 | The NeoForge wrapper was not marked executable | True | Marked | `git ls-tree` |
| 21 | `BreakTime.ticks` never returns for damage too small to add up in single precision | True | Damage below a millionth a tick counts as unbreakable | 3 unit tests |
| 22 | The build stamp called a build clean when it held a new, untracked file | True | The stamp says dirty for any changed or new file git does not ignore | Seen: `0.0.1+6073f04-dirty` with only new files |

It also corrected two numbers on this page: the Python tests were 70, not 69 (82 now), and what CI built.

**Second pass.** The same reviewer was then given only the fixes above (`d90b885..0f27e10`) and the brief to break them. It could not break 8 (findings 2, 3, 4, 9, 11, 13, 17 and 20) and raised 14 points. Each was checked against the code.

| Point | Checked | What was done |
|---|---|---|
| Operator rights given by the demo outlived an ordinary server stop: a server stops its plugins before it lets its players go, so no quit event comes | True | The rights are taken back when the plugin stops too. `demo_right_click_screens` now ends that way. A killed server takes nothing back: said in the demo's instructions. |
| `localhost` was trusted, though it is a name the machine resolves and can point anywhere | True | Only an address written out in full counts. `localhost` is refused. |
| An assertion thrown by a check was not caught by the runner; the server's scheduler swallowed it and the check went on, and could pass | True | The runner catches errors as well. Seen with a trial check that throws on tick 2 and would pass on tick 3: written as ERROR, and the verdict failed. |
| `-Plong` could end as expected with the long check not run | True | A long run names the check to the verdict, which fails if it did not run |
| Yard results were named by their number, so a result could be read for a table that had changed since | True | Each yard test is named for its block and place |
| The iron golem could be anywhere in the world | True | It is counted within 128 blocks of the town centre |
| Both stand-in player checks accepted any chat line as proof that the request screen opened | True | With logs in the pack the request screen has to open; with nothing to make, the message has to come |
| A meal the game had finished was given back as uneaten if the body died in that tick | True | Whether a meal was eaten is read off the hand, dead or alive |
| The build stamp could still miss a new file under one git setting | True | Untracked files are counted whatever the setting |
| A results file whose first line is a result was read as if that line were the header | True | The verdict fails without the header |
| `gather_stops_pack_full`: an item of another kind by the foot and an oak log elsewhere satisfied it | True | The one thing lying by the foot has to be an oak log |
| A wall under the bend of a leaning trunk is still felled with it; a log built directly under a bend stops the search there | True | Left: geometry alone cannot tell them apart. Written beside the code as known limits. |
| The town builder would remove an objective of its name that something else had made | True in principle | Left: the world is new when it runs. Said beside the line. |
| Damage of exactly 2 to the power -20 a tick would add up, and is refused | True | Left on purpose: that is fourteen and a half hours of hitting, and the cut-off says so |

The reviewing stopped there: two passes, the second on the fixes alone.

A second soak, of 12 runs on the first pass's build, ended as expected 10 times. The two failures were `gather_drop_on_leaf`: the leaf under the stick decayed by itself once the trunk was cut, so the stick fell with nothing for the companion to break. The scene now keeps that leaf alive with a log of another kind beside it.

## Findings

1. **Paper needs no internals for the body.** Movement, jumping, damage, armour, the attack attribute and targeting by 16 mob types all work through the public API.
2. **The velocity route is not an approximation.** It matched the NeoForge input route exactly on stone, ice and in water, and under knockback, once it copied vanilla's acceleration rule (0.02 in water or in the air; otherwise speed times 0.216 divided by the cube of the block's slipperiness).
3. **Jumping needs our own "blocked" test.** The API has no collision flag. "No forward progress this tick" worked.
4. **Hoglin is a Paper-only gap.** On NeoForge it attacked once its attack-target memory was set. Paper's `setTarget` does not reach that memory and the public memory keys do not include it. A hoglin still fights back when the companion hits it (not tested here).
5. **Breeze and creaking fail on both platforms**, because the game code only lets them attack players.
6. **With nobody online, Paper freezes entities.** This affects headless tests only, and is switched off in `spigot.yml` here.
7. **A raised shield does nothing for a mannequin on Paper unless the plugin applies the block.** The game works out a block for any living entity. Paper's damage event (`CraftEventFactory.handleLivingEntityDamageEvent`, read from the build 273 server jar) keeps that block only when the entity is a player, so the hit lands in full. [ShieldRule.java](src/main/java/dev/hallonia/spike/paper/ShieldRule.java) applies the same rule through the public API, from the shield's own data (delay, arc, damage types that get past it). This is a stand-in for a fix in Paper, not a design choice: `shield_alone_blocks` will pass when Paper keeps the block for every living entity, and the class can go then. NeoForge runs the game's own code, so no rule should be needed there (not tested).
8. **Two shield behaviours are for players only in the game itself:** a shield wears down, and an axe knocks it aside with a cooldown. A mannequin's shield does neither on any platform unless Hallonia adds it.
9. **A mannequin eats, but the game does not feed it.** `startUsingItem` runs the full meal on the server: it ends by itself after the food's eating time and one piece is used up. What a client draws while it eats has not been looked at yet. Hunger belongs to players, so no health comes back. Restoring health is Hallonia's rule to write. The demo gives back one health point per point of the food's nutrition (bread: 5), which is a placeholder, not a decision. Superseded for health: see finding 12.
10. **A slime's touch needs a rule too.** Slimes and magma cubes hurt by touch, and the game's touch code names only players and iron golems. `slime_touch_damage` confirms it: 57 ticks of contact, no damage. [CubeMobTouch.java](src/main/java/dev/hallonia/spike/paper/CubeMobTouch.java) makes a touching cube use its own melee attack through the public API. This one is the game's own rule, so it is needed on NeoForge as well. Magma cubes use the same code and are not checked.
11. **A mannequin has no public sleep call on Paper.** The demo places the body where the game places a sleeping player (the bed's head block, 0.6875 up, turned along the bed), switches its gravity off, sets the lying pose and marks the bed occupied. Where the body is and the bed's state are checked headless. How it looks is not: a client lines a body up with its heading only while its arm swings, so the demo swings the arm twice as it lies down. That part is from reading the client code and has not been seen.
12. **Hunger is Hallonia's to run, and a player's numbers work unchanged.** Food level, saturation and exhaustion exist on players only. The model (`Hunger`, `HungerRules`) has no Minecraft imports; the Paper side reads what the body did each tick and applies the heal or the starvation hit. Sprinting 14.25 blocks cost 1.424 exhaustion against a player's 1.425. Since V2 a meal gives the food level and saturation the item carries and no health, which replaces the placeholder in finding 9.
13. **The game gives a mannequin a food's effects by itself.** A golden apple gave Regeneration II and Absorption I, 4 health back, and the absorption took the first 4 of a hit. Rotten flesh gave the Hunger effect, which does nothing to a mannequin until the plugin reads it.
14. **Block breaking is the plugin's to time, and a player's numbers work unchanged.** The game times breaking for players only. `BreakTime` holds the rule with no Minecraft imports: a log took 10 ticks with an iron axe and 61 by hand, with the 5-tick rest between blocks. `Block#breakNaturally` drops what the tool would drop for a player.
15. **Nothing on the server hears of a block a mannequin breaks unless the plugin says so.** `breakNaturally` raises no block-break, block-destroy or block-drop-item event. The companion raises the entity-change-block event the server raises for a villager's harvest, and leaves the block alone if a plugin cancels it. A land-protection plugin sees a mannequin, not the owner.
16. **A tree is told from a building by its leaves.** The game marks a leaf block a player places as persistent; grown leaves are not.
17. **A tree built by a check is not a tree.** A game-grown 4-log oak has leaves at head height, which stopped the companion until it broke its way in, and what its decaying leaves drop changes what the companion does next. Gathering needs checks on what the game generates.
18. **The trade screen works as a request menu through two public events.** A click on a line arrives as `TradeSelectEvent` before any item moves; a click on the result slot is an ordinary inventory click, which the plugin always cancels, so nothing is ever bought. Read from Paper's code and the 26.1.2 client, and checked headless behind the events. That a real click raises them has not been run.
19. **Crafting and smelting need no bespoke rules.** `Bukkit.craftItemResult` has the game assemble a recipe from a grid, and a real furnace block cooks at the game's own speed. The companion only moves items.
20. **Paper's pathfinding is for mobs only, and a mannequin is not one.** `Pathfinder` comes only from `Mob#getPathfinder`; a mannequin is a `LivingEntity`. Following finds its own way, by A* over the game's own walk-node rules read from its source ([Going round](#going-round)).

## Visual demo

A second mode of the same plugin. Everyone who joins gets one companion, "Ranger", that follows them, fights back and carries a pack. It is there to answer what the headless checks cannot: what an unmodded client draws.

### How to run

1. With the server stopped, `./gradlew jar installPlugin` (or the full `./gradlew check headlessChecks` in a second checkout first). Set `white-list=false` in `server/server.properties`. The server only listens on this machine.
2. In `server/`, from PowerShell: `java -Xmx2G '-Dhallonia.spike.mode=demo' -jar paper-26.3-273.jar --nogui --world demo`. The quotes matter in PowerShell. `--world demo` keeps the demo out of the world the checks build their arenas in.
3. In an unmodded Minecraft 26.3 client: Multiplayer, Direct Connection, `localhost:25598`.

**Which build is running.** The plugin's version ends in the commit it was built from, for example `0.0.1+e328fa1`, with `-dirty` added if files had been changed since that commit. The server log has it at start as `SPIKE|build|0.0.1+<commit>`, and in game `/version HalloniaBodySpike` shows it. The test server on `localhost:25598` runs `main` and is redeployed after every merge into it, so give that commit with a test result and do not rely on a build named in a document.

4. Type `stop` in the server window when done.

**The world.** Since 2026-12-05 the test server runs a copy of a world the owner has played and built in (see "The test server runs a played world" under [How to run](#how-to-run)), in the folder `server-town` and with `--world town`. Until then it ran the [standard test world](test-world/README.md): flat ground, a yard, 13 trade buildings and a town, built by `test-world/make-test-world.sh`. That world is retired as the test server's world; its scripts are still here.

In demo mode the plugin makes everyone who joins an operator, so `/time set night` and `/gamemode creative` work. It does so only while `server-ip` is a loopback address written out in full (`127.0.0.1`, not `localhost`); with any other setting it logs a warning and makes nobody an operator. The rights are for the visit: they are taken back when the player quits and when the server stops. A server that is killed takes nothing back, so `/deop` the player then. Do not run a tunnel or proxy to the demo server: it cannot see one.

The demo world starts on peaceful difficulty every time the server starts, so nothing attacks while you look. `/companion mob <type>` switches it to easy, because peaceful removes monsters as they spawn. `/difficulty peaceful` clears them again, and `/difficulty normal` or `hard` are there for a harder fight.

On peaceful a companion's food level never drops, as a player's does not. To see hunger, run `/difficulty easy`.

### Commands

| Command | What it does |
|---|---|
| `/companion follow`, `/companion hold` | Follow you, or stand still. Obeyed at once: an errand in hand is set aside as it is, to wait on its backlog |
| `/companion backlog` | Lists the errands set aside, oldest first, one sentence each, with the place of a tree or plot left half done |
| `/companion resume` | Sends it back to the oldest waiting errand within 16 blocks of you; of one further off it tells you where it is |
| `/companion drop` | Forgets every waiting errand, and names each tree or plot left half done that nothing will now finish |
| `/companion come` | Brings it to you |
| `/companion swing` | One arm swing |
| `/companion pose <pose>` | `standing`, `sneaking`, `sleeping`, `swimming` and the other poses a mannequin accepts. For looking only: it lasts while the companion stands idle and is dropped when it walks or fights. |
| `/companion skin <choice>` | `own` copies your skin; `alex`, `ari`, `efe`, `kai`, `makena`, `noor`, `steve`, `sunny`, `zuri` are built in; anything else is looked up as a player name |
| `/companion kit` | Iron armour, sword, shield and 8 bread. It starts with this kit; the command gives it again (bread only if it has none). |
| `/companion pack`, or right-click it | Opens its pack |
| `/companion trade`, or sneak and right-click it | Opens the request screen: a trade list of what it can make from its pack, and what it could make with items you carry. Choose a line to ask for it. |
| `/companion mob <type>` | Spawns `zombie`, `skeleton`, `slime` (medium), `spider`, `creeper`, `witch`, `pillager` or `vindicator` 8 blocks in front of you. Switches a peaceful world to easy first. Operators only. |
| `/companion fresh` | Operators only, for testing. Makes the companion as new: any errand ends, and it has its starting kit, 8 bread and nothing else, full health and food, the order to follow, and stands beside you. What was in its pack is gone. Saves leaving and joining again before each test case. |
| `/companion hunger` | Reads its food level, saturation, exhaustion and health. `/companion hunger <0-20> [saturation]` sets them for testing. `/companion hunger give <food> [count]` puts food in its pack. |
| `/companion craft <item> [count]` | Makes an item from its pack, by game id (`/companion craft stick 4`). It crafts what is missing on the way, and walks to a crafting table within 8 blocks when the recipe needs one. |
| `/companion smelt <item> [count]` | Smelts what its pack holds at a furnace within 8 blocks (`/companion smelt charcoal`). With no count, everything. |
| `/companion gather wood [count]` | Fells trees within 16 blocks of you until it has that many logs (8 if you give none). It takes only a tree it can take whole, leaves a trunk of 7 logs or more, and replants it. |
| `/companion gather crops [count]` | Harvests that many ripe plants within 16 blocks of you and plants each one again. |
| `/companion ask <words>` | Puts a request in your own words to the companion's AI ([AI loop endpoint](#ai-loop-endpoint)). Taken, it is answered by the AI's order. With no AI attached, or another player's companion driven, you are told "No AI is attached to Ranger." and nothing is kept. Paper only for now. |

### Following rules

It follows 3 blocks behind and sprints when more than 8 back. A step one block high it jumps. A fence, a wall or a closed gate it goes round, by the way its owner took or another, without walking into it first, and it passes open gates and doors. It does not drop more than three blocks, from the floor it stands on to the floor below. With no way to its owner it stands still, facing them, and says once: "Ranger cannot find a way to you. It waits here." However far its owner goes it follows on foot, and it is never put beside them while it follows; when it cannot get nearer (more than 128 blocks, another world, no way) it says once: "Ranger cannot keep up with you. It waits at x y z." When its body goes with an unloaded chunk behind its owner, they are then told "Ranger is too far away", each time; nothing is said when it reappears. `/companion come` fetches it. Details under [Going round](#going-round).

### Pose and fighting rules

Nobody sets the companion's pose in play. The demo derives it every tick from what the companion is doing: upright in a fight, lying down while asleep, crouched while its owner sneaks, upright otherwise. This is the shape proposed for the real thing: the AI picks an order, and the game side works out pose and movement from it.

When a mob is after the companion or its owner within 10 blocks, the mob has its attention: it closes in, keeps facing the mob and strikes in reach. On `hold` it stands its ground. It drops the fight when its owner is more than 16 blocks away.

The server log records what it does (`SPIKE|demo|Ranger|...`: opponent, strikes, blocked hits, damage taken, meals, pose changes, deaths), so a fight can be checked without a screenshot.

### Shield and eating rules

Like the pose, nobody tells the companion to block or eat. The game side decides:

- **Shield:** while a mob has its attention and it holds a blocking item in its off hand, the shield is up and turned to the mob. It comes down for each sword swing, as a player's must, and goes back up straight after. The game counts a shield as blocking 5 ticks after it is raised, and the demo swings every 12 ticks, so in melee the shield is blocking roughly half the time. It walks at full speed with the shield up; a player would be slowed.
- **Hunger:** it has a player's food level, saturation and exhaustion. Sprinting, jumping, water, striking, being hit, breaking blocks and healing run it down; walking does not. At a food level of 6 or below it does not sprint. At 18 or more it heals, fast while it is full and has saturation. At 0 it starves, down to where the difficulty stops a player. On peaceful, where the demo starts, the food level never drops. After dying it returns with food 20 and saturation 5.
- **Eating:** with no mob after it, it eats from its pack when it is hungry enough that none of the food is wasted, and as soon as its food level is below 20 when it is hurt. A golden apple is kept until it is at half health, then eaten even when full. Food gives its own food level, saturation and effects, and no health. A new fight interrupts the meal and the piece is not used up. It can eat while following.
- **Reading it:** the last slot of the pack's bottom row shows the food level as an item count.

### Sleep and return rules

- **Sleep:** when its owner gets into a bed and it is following, it goes to the nearest empty bed within 8 blocks of that bed and lies in it. With no empty bed it lies on the floor beside its owner's bed, parallel to it, on whichever side has clear floor; with no clear side it lies where it stands. If it has not walked there in 2 seconds it is put there. It gets up when its owner does, or when a mob comes after either of them. On `hold` it stays at its post, awake. It does not count towards skipping the night: the game counts players only.
- **Return after death:** it comes back at its owner's bed or respawn anchor, or the world's spawn if they have none, 5 seconds after dying, or later: not while a monster is within 10 blocks of that place, and not until there is ground there. Its owner being dead does not hold it back (the owner, 2026-12-07: "So why not resurrect the companions while I am dead? That is fine as long as I am still logged into the server"); until then it also waited for its owner to be alive. Its owner is told where when it dies, and, in chat, in the owner's words of 2026-12-07: when a hold begins, "Ranger cannot resurrect until monsters are gone" or, after the wait for ground, "Ranger cannot manifest here", once each; on its return, "Ranger is resurrected now at your bed." (or wherever it comes back). `/companion come` while it is dead brings nothing and answers "Ranger is dead. Resurrection at your bed in 00:04", the time left rounded up to the second, or "Ranger is dead." with what holds it. [Death and return lines](#death-and-return-lines). Then it walks to them. The owner's rule, 2026-12-05: it is put beside them "Only on /companion come".
- **Joining:** it appears where its body stood when its owner left, or the nearest place near that where a body can stand; on the first join since the server started (nothing is kept across a restart), at their bed or the world's spawn. It is a new companion each time, with its starting kit.
- **Where it is put:** whenever its body is put beside you (`/companion come` and `/companion fresh` only), it goes on ground it can stand on, never in the air and never inside a block: the middle of the block in front of you if a body can stand there, otherwise the nearest standing place straight below that spot or below you. A standing place is what the way-finding stands a body on: a surface that holds its footprint, with room for it above and no lava, fire or other harm, or water to float in. Under water it is floated half a block up only where its body has that room too. With none under you (the void, or lava as the first thing below), it is not put anywhere, and you are told that it is waiting. Made fresh, it tries again beside you every second, and you are told once. Called with `come`, you are told each time you call, and that call is not tried again: a body it has stays where it is, and with no body (its chunk unloaded far off, or not yet put anywhere) its next body still goes where it was going, tried every second: where it stood when its chunk was unloaded, or where it was to appear on joining or come back after dying, never beside you. [StandingPlace.java](src/main/java/dev/hallonia/spike/paper/StandingPlace.java) holds the rule.
- **Slimes:** a slime or magma cube that touches it hurts it, as it would a player (finding 10).

### Errands

Crafting, smelting and gathering are errands: work the companion does on its own. It has one in hand at a time. A fight, a meal or your bedtime pauses the work and it picks it up again afterwards. While it works it does not follow you. Its death ends it.

**A new order is weighed, not just obeyed** (the owner's rule: "If interrupted, they would use Eisenhower matrix style triage until all backlog hanging tasks are cleared"). [Triage.java](core/src/main/java/dev/hallonia/spike/core/Triage.java) holds the table, as data:

| The new order | The job in hand | What it does |
|---|---|---|
| `follow`, `hold` (urgent and important) | None | Obeys |
| `follow`, `hold` | Any | Obeys at once; the job is set aside as it is |
| `gather`, `craft`, `smelt` (important, not urgent) | None | Starts it |
| `gather`, `craft`, `smelt` | Can be put down tidily | Starts it; the job is set aside |
| `gather`, `craft`, `smelt` | In the middle of a tree or a plot | Finishes that tree, felled whole and replanted, or plants that plot again; then sets the job aside and starts the new errand |
| Anything else | Any | Does nothing, and says it does not know how to weigh that order |

What is set aside waits on a backlog, at most 8. An errand that would make a ninth is refused; a follow or hold with 8 waiting ends the job in hand early, as before, and says what is left unfinished. Whenever an errand ends, it takes up the oldest waiting job whose place is within 16 blocks of you, and it carries on from where it was. A job further off waits, and you are told once where it is. After `follow` or `hold` nothing is taken up until you say `/companion resume`. Walking more than 16 blocks away in the middle of a tree or a plot sets the job aside in the same way, while the backlog has room. `/companion fresh`, leaving the server and its death forget the backlog.

### Crafting and smelting rules

- **Crafting:** it makes an item from the top four rows of its pack, using the server's own recipes. A recipe that fits a player's 2 by 2 grid is made on the spot. A larger one is made at a crafting table already in the world: it walks to the nearest within 8 blocks. What is missing is crafted first, two levels deep (logs to planks to sticks to a pickaxe). It refuses in chat when an ingredient is missing, the pack has no room, or no table is near; a refusal changes nothing.
- **Smelting:** at a real furnace within 8 blocks. It puts in what is to be cooked, feeds the fire one piece at a time as it is about to go out, and takes out what is done. The furnace is the game's, so anyone can open it and add to it.
- **Fuel:** always the cheapest first: charcoal, then saplings and leaf litter, then planks, then logs, and a log is made into planks before it is burnt. Nothing else is burnt. Asked for charcoal with only logs, it lights the furnace with one plank and burns the first charcoal after that.
- **Request screen:** the game's trade screen. Choosing a line asks for it. A line that needs your items shows them as the price: choose it, then click the result to hand them over. Nothing is ever bought. A hand-over that cannot go through is refused in chat with the reason, and nothing is taken.

### Gathering rules

- **Wood:** it goes to the nearest tree within 16 blocks of you (one chunk) that it can take whole. A tree with a torch, lantern, sign, ladder, bee nest, beehive or item frame on a log, a tree whose trunk is 7 logs tall or more (the owner keeps the giant trees: "Wood logs for trunk height 6 ok to take 7 you leave"), or a tree with a log it cannot reach from the ground, it leaves standing, and tells you once which tree and why. It breaks the logs lowest first, in the time a player needs, with an axe from its pack in hand if it has one and an empty hand if not. It picks up what fell, the logs first; a drop on a leaf within reach is brought down by breaking the leaf, and a drop it cannot get to is left and reported. It plants one sapling where the trunk stood, and keeps the other saplings and the sticks. With no sapling it breaks leaves until one drops, then waits up to a minute at the stump for the leaves higher up to decay and drop one; if none falls, its last line tells you it could not replant. Logs someone built against the trunk below the leaves are not part of the tree and stay. With no tree it can take within 16 blocks, it tells you the way to the nearest one it sees within 48.
- **Picking up:** as a player does, with one stricter rule: what a player other than you threw on the ground is left alone.
- **Crops:** it harvests fully grown plants on farmland, the ones a farmer villager harvests, and plants each plot again from the seed it picked up.
- **Stopping:** when it has what you asked for, when its pack is full, when nothing is left in range, or when you are more than 16 blocks away. It says why in chat. If you walk away in the middle of a tree or a plot, it sets the job aside instead, says so, and follows; `/companion resume` sends it back.

### What to look at

The cases to check by hand, with steps, expected results and the result from each build, are in the manual test plan: [docs/manualTest_companionBody.md](../../docs/manualTest_companionBody.md). Results are recorded there, not here.

**First join, 2026-12-03.** The owner joined from a Minecraft client. The world was flat grass and Ranger stood in front of them. Three baby zombies (natural spawns: the demo still started on normal difficulty then) killed the owner within moments, then killed Ranger, and the "back in 5 seconds" message showed. Both came back and were killed again, because the mobs were still there: the demo returns the companion beside its owner after 5 seconds whatever is standing there. Nothing else in the table was looked at. The demo has started on peaceful since.

**Second join, 2026-12-03, on peaceful.** Nothing attacked: the server discarded the saved monsters as the area loaded. Results from this join are in the table. The owner slept in a village bed with the companion standing beside it. At sunrise a dozen or so horse-shaped mobs burned in the open; the saved world difficulty still read peaceful, so these were not the plugin's doing (most likely zombie horses, which peaceful does not remove; not confirmed).

### How the demo is built

| File | Job |
|---|---|
| [Walker.java](src/main/java/dev/hallonia/spike/paper/Walker.java) | One tick of walking in a direction. The same code the walking checks measure. |
| [FollowSteering.java](src/main/java/dev/hallonia/spike/paper/FollowSteering.java) | Follow a leader: stop at 3 blocks, sprint past 8, jump a step it can clear and go round the rest, float in water |
| [WayRound.java](src/main/java/dev/hallonia/spike/paper/WayRound.java), [BlockTerrain.java](src/main/java/dev/hallonia/spike/paper/BlockTerrain.java), [NoWayNotice.java](src/main/java/dev/hallonia/spike/paper/NoWayNotice.java) | Going round when following: when to search, walking the way cell by cell, waiting with no way; where a body can stand and pass, read from the blocks; saying once that there is no way |
| [WayFinder.java](core/src/main/java/dev/hallonia/spike/core/WayFinder.java), [Steps.java](core/src/main/java/dev/hallonia/spike/core/Steps.java), [Terrain.java](core/src/main/java/dev/hallonia/spike/core/Terrain.java), [Destination.java](core/src/main/java/dev/hallonia/spike/core/Destination.java), [Route.java](core/src/main/java/dev/hallonia/spike/core/Route.java), [Cell.java](core/src/main/java/dev/hallonia/spike/core/Cell.java) | The A* search, the game's step rules, the port it sees the world through, where it may end, and what it came to. No Bukkit imports. |
| [CompanionPack.java](src/main/java/dev/hallonia/spike/paper/CompanionPack.java) | A player-style inventory: four rows of pack, one row of worn and held items that the body shows |
| [Skins.java](src/main/java/dev/hallonia/spike/paper/Skins.java) | Built-in skin, copy of a player's skin, or lookup by name |
| [ShieldArm.java](src/main/java/dev/hallonia/spike/paper/ShieldArm.java) | Raises and lowers the off-hand shield through the item-use call |
| [ShieldRule.java](src/main/java/dev/hallonia/spike/paper/ShieldRule.java) | Makes a raised shield stop hits on Paper (finding 7) |
| [Meal.java](src/main/java/dev/hallonia/spike/paper/Meal.java) | Eats from the pack when hungry, sooner when hurt, and feeds the companion's hunger |
| [Sleep.java](src/main/java/dev/hallonia/spike/paper/Sleep.java) | Sleeps in an empty bed or beside its owner's bed while its owner sleeps |
| [CubeMobTouch.java](src/main/java/dev/hallonia/spike/paper/CubeMobTouch.java) | Gives slimes and magma cubes their touch damage against a companion (finding 10) |
| [DemoCompanion.java](src/main/java/dev/hallonia/spike/paper/DemoCompanion.java) | One companion: its orders, and the order of priorities in one tick |
| [Fight.java](src/main/java/dev/hallonia/spike/paper/Fight.java), [HealthWatch.java](src/main/java/dev/hallonia/spike/paper/HealthWatch.java) | Picking the attacker, closing in, striking on a cooldown, the shield; and noticing health lost between ticks |
| [Respawn.java](src/main/java/dev/hallonia/spike/paper/Respawn.java), [CompanionBody.java](src/main/java/dev/hallonia/spike/paper/CompanionBody.java) | Death, the delayed safe return, and building the body |
| [CurrentErrand.java](src/main/java/dev/hallonia/spike/paper/CurrentErrand.java), [Posture.java](src/main/java/dev/hallonia/spike/paper/Posture.java) | The one errand in hand, and which pose the body shows |
| [Workload.java](src/main/java/dev/hallonia/spike/paper/Workload.java), [WaitingJob.java](src/main/java/dev/hallonia/spike/paper/WaitingJob.java), [TriageLines.java](src/main/java/dev/hallonia/spike/paper/TriageLines.java) | Raises the companion's events (a new order, its owner more than 16 blocks away, an errand ended) and carries out the events table's answers: the backlog and taking a job up again; a job that waits and where; what the owner is told |
| [CompanionEvents.java](core/src/main/java/dev/hallonia/spike/core/CompanionEvents.java), [Triage.java](core/src/main/java/dev/hallonia/spike/core/Triage.java), [Backlog.java](core/src/main/java/dev/hallonia/spike/core/Backlog.java), [KeptTrees.java](core/src/main/java/dev/hallonia/spike/core/KeptTrees.java) | The companion events table (spike E-06, section 5, rows 1 to 6), the triage table and the order words' quadrants, the backlog of at most 8, and the trunk height from which a tree is kept. No Bukkit imports. |
| [Companions.java](src/main/java/dev/hallonia/spike/paper/Companions.java) | The tag that tells a companion's body from any other mannequin |
| [Owner.java](src/main/java/dev/hallonia/spike/paper/Owner.java), [PlayerOwner.java](src/main/java/dev/hallonia/spike/paper/PlayerOwner.java) | What a companion needs to know about its owner, and a real player as one |
| [Errand.java](src/main/java/dev/hallonia/spike/paper/Errand.java), [Worker.java](src/main/java/dev/hallonia/spike/paper/Worker.java) | Work a companion does on its own (gathering, crafting, a task), and what such work is handed: body, steering, pack, owner, log. One errand in hand at a time. A fight, a meal or its owner's bedtime pauses it; a new order sets it aside or waits for it; its death ends it. |
| [Subcommand.java](src/main/java/dev/hallonia/spike/paper/Subcommand.java) | One word after `/companion` in a file of its own. `HungerCommand`, `CraftCommand`, `SmeltCommand` and `GatherCommand` are the four so far. |
| [DemoChecks.java](src/headless/java/dev/hallonia/spike/paper/DemoChecks.java) | The 13 checks: eight that run the whole companion with a stand-in owner, two that need no companion (the tick guard and the operator rule), and three that run the demo's own handlers with a stand-in player |
| [StandInPlayer.java](src/headless/java/dev/hallonia/spike/paper/StandInPlayer.java) | A player with no client behind it: answers who, where and sneaking, and writes down the chat lines, screens and operator rights the handlers give it |
| [StandInOwner.java](src/headless/java/dev/hallonia/spike/paper/StandInOwner.java), [ScriptedCompanionCheck.java](src/headless/java/dev/hallonia/spike/paper/ScriptedCompanionCheck.java) | The stand-in owner, and the base for any check that ticks a whole companion beside one. `HungerChecks`, `CraftChecks` and `GatherChecks` build on it. |
| [DemoMode.java](src/main/java/dev/hallonia/spike/paper/DemoMode.java) | Who has which companion: join, quit, the tick, the operator rule |
| [CompanionCommand.java](src/main/java/dev/hallonia/spike/paper/CompanionCommand.java), [PackScreens.java](src/main/java/dev/hallonia/spike/paper/PackScreens.java), [MobHunting.java](src/main/java/dev/hallonia/spike/paper/MobHunting.java), [CompanionRoster.java](src/main/java/dev/hallonia/spike/paper/CompanionRoster.java) | The `/companion` command, the pack and request screens' clicks, the hunting goal for hostile mobs, and the narrow view of the companions those three get |
| [WalkToSpot.java](src/main/java/dev/hallonia/spike/paper/WalkToSpot.java), [ThroughLeaves.java](src/main/java/dev/hallonia/spike/paper/ThroughLeaves.java), [Felling.java](src/main/java/dev/hallonia/spike/paper/Felling.java), [TreeHands.java](src/main/java/dev/hallonia/spike/paper/TreeHands.java), [TreeDrops.java](src/main/java/dev/hallonia/spike/paper/TreeDrops.java), [NearbyDrops.java](src/main/java/dev/hallonia/spike/paper/NearbyDrops.java), [Planting.java](src/main/java/dev/hallonia/spike/paper/Planting.java), [GatherStop.java](src/main/java/dev/hallonia/spike/paper/GatherStop.java) | The steps of gathering, one job each: walking to the spot, breaking a leaf in the way, choosing what to do at the trunk, the block in hand, fetching what fell, finding drops, replanting, and the stop report |
| [Hunger.java](core/src/main/java/dev/hallonia/spike/core/Hunger.java), [HungerRules.java](core/src/main/java/dev/hallonia/spike/core/HungerRules.java), [HungerExertion.java](core/src/main/java/dev/hallonia/spike/core/HungerExertion.java), [HungerDifficulty.java](core/src/main/java/dev/hallonia/spike/core/HungerDifficulty.java), [HungerAppetite.java](core/src/main/java/dev/hallonia/spike/core/HungerAppetite.java) | A player's hunger arithmetic and the choice of when to eat. No Bukkit imports. |
| [HungerUpkeep.java](src/main/java/dev/hallonia/spike/paper/HungerUpkeep.java) | Charges the hunger for what the body did each tick, and heals or starves the body |
| [FuelRule.java](core/src/main/java/dev/hallonia/spike/core/FuelRule.java), [Formula.java](core/src/main/java/dev/hallonia/spike/core/Formula.java), [Smelting.java](core/src/main/java/dev/hallonia/spike/core/Smelting.java), [Stock.java](core/src/main/java/dev/hallonia/spike/core/Stock.java), [CraftPlanner.java](core/src/main/java/dev/hallonia/spike/core/CraftPlanner.java), [CraftPlan.java](core/src/main/java/dev/hallonia/spike/core/CraftPlan.java), [RequestList.java](core/src/main/java/dev/hallonia/spike/core/RequestList.java) | The fuel order, recipes as plain data, the plan for a craft with what is missing made first, and what goes on the request screen. No Bukkit imports. |
| [RecipeBook.java](src/main/java/dev/hallonia/spike/paper/RecipeBook.java), [PackStore.java](src/main/java/dev/hallonia/spike/paper/PackStore.java), [PackCrafter.java](src/main/java/dev/hallonia/spike/paper/PackCrafter.java), [PackFuel.java](src/main/java/dev/hallonia/spike/paper/PackFuel.java) | Reads the server's recipes, and takes from and adds to the pack's top four rows only |
| [Workplaces.java](src/main/java/dev/hallonia/spike/paper/Workplaces.java), [Approach.java](src/main/java/dev/hallonia/spike/paper/Approach.java) | Finds the nearest crafting table or furnace within 8 blocks and walks up to it |
| [CraftErrand.java](src/main/java/dev/hallonia/spike/paper/CraftErrand.java), [SmeltErrand.java](src/main/java/dev/hallonia/spike/paper/SmeltErrand.java) | One craft request and one smelt request, each as an errand |
| [RequestMenu.java](src/main/java/dev/hallonia/spike/paper/RequestMenu.java), [RequestScreens.java](src/main/java/dev/hallonia/spike/paper/RequestScreens.java) | The trade screen as a request screen, and the listener that turns a choice into an errand |
| [BreakTime.java](core/src/main/java/dev/hallonia/spike/core/BreakTime.java), [Reach.java](core/src/main/java/dev/hallonia/spike/core/Reach.java) | A player's block-breaking time and reach, as plain arithmetic. No Bukkit imports. |
| [BlockBreaker.java](src/main/java/dev/hallonia/spike/paper/BlockBreaker.java), [Toolbelt.java](src/main/java/dev/hallonia/spike/paper/Toolbelt.java), [ToolHand.java](src/main/java/dev/hallonia/spike/paper/ToolHand.java) | Breaks a block as a player's hand does, with the right tool from the pack, and puts the tool away again |
| [BlockChanges.java](src/main/java/dev/hallonia/spike/paper/BlockChanges.java) | Asks other plugins before a companion breaks or plants a block |
| [Pickup.java](src/main/java/dev/hallonia/spike/paper/Pickup.java) | Picks up what lies within a player's pickup range |
| [Tree.java](src/main/java/dev/hallonia/spike/paper/Tree.java), [GatherWood.java](src/main/java/dev/hallonia/spike/paper/GatherWood.java), [Crops.java](src/main/java/dev/hallonia/spike/paper/Crops.java), [HarvestCrops.java](src/main/java/dev/hallonia/spike/paper/HarvestCrops.java), [WorkArea.java](src/main/java/dev/hallonia/spike/paper/WorkArea.java) | What a tree and a ripe crop are, the two gathering errands, and how far from its owner a companion works |
| [HungerCommand.java](src/main/java/dev/hallonia/spike/paper/HungerCommand.java), [CraftCommand.java](src/main/java/dev/hallonia/spike/paper/CraftCommand.java), [SmeltCommand.java](src/main/java/dev/hallonia/spike/paper/SmeltCommand.java), [GatherCommand.java](src/main/java/dev/hallonia/spike/paper/GatherCommand.java) | The `/companion hunger`, `craft`, `smelt` and `gather` commands |
| [HungerChecks.java](src/headless/java/dev/hallonia/spike/paper/HungerChecks.java), [CraftChecks.java](src/headless/java/dev/hallonia/spike/paper/CraftChecks.java), [GatherChecks.java](src/headless/java/dev/hallonia/spike/paper/GatherChecks.java), [TriageChecks.java](src/headless/java/dev/hallonia/spike/paper/TriageChecks.java), [WayRoundChecks.java](src/headless/java/dev/hallonia/spike/paper/WayRoundChecks.java) | The headless checks for the three behaviours, for a second order and the backlog, and for going round |

The body is spawned as "not persistent", so it is never saved with the world, and it is removed when its owner leaves or the plugin stops.

## Platform notes in the code

Every place where Paper and NeoForge differ carries a tag in the comment beside the code, in both spikes. The tags are written to be collected by a script, so that the per-platform build instructions can be generated from the code and not rewritten from memory.

```
@platform.paper <topic>: what the Paper adapter does or needs
@platform.neoforge <topic>: what the NeoForge adapter does or needs
@platform.both <topic>: a game behaviour that both adapters have to handle
```

Rules:

1. **Topic:** lower-case words joined by hyphens, for example `shield-block`. The Paper note and the NeoForge note for one difference use the same topic, which is how they are paired.
2. **Place:** a tag sits beside the code that does the thing. Where only one platform has that code so far, both tags go beside it, so the other platform's note is not lost.
3. **Long notes:** a continuation line is indented four spaces past the tag.
4. **Evidence:** each note ends with how far it is proven: Tested (a headless check passed on that platform), Seen in a client, Read from code, Untested, or Not built.
5. **Upkeep:** a change that adds or alters a platform difference adds or updates its tags in the same commit.

To collect them into one table, from the repository root:

```
python spikes/platform_notes.py spikes/body-paper/src spikes/body-paper/core/src spikes/body-neoforge/src > platform-notes.md
```

It also reports any topic that has a note for only one platform. On 2026-12-03: 27 topics, 54 notes, none one-sided. On 2026-12-04, with the V2 behaviours: 58 topics, 115 notes, none one-sided. With the review fixes: 60 topics, 119 notes, none one-sided. With the structure fixes: 61 topics, 121 notes, none one-sided. With the triage and the backlog: 65 topics, 129 notes, none one-sided. With going round: 67 topics, 133 notes, none one-sided. With its fixes and the owner's rules on where the body is put: 73 topics, 145 notes, none one-sided. On `fcac741` and with the walk-rule fixes after it: 75 topics, 149 notes, none one-sided. The script now exits 1 on a malformed tag or a one-sided topic, and CI runs it.
With the AI loop's endpoint (S0.2.1): 82 topics, 163 notes, none one-sided. With the request and the AI's orders (S0.2.2): 85 topics, 169 notes, none one-sided.

## Still to do

| Step | Needs |
|---|---|
| The cases not yet run in the [manual test plan](../../docs/manualTest_companionBody.md), and a retest of the three fixes | A person on the visual demo. Smoothness needs eyes or a recording, not a screenshot. |
| Server cost of the extra goal on a few hundred mobs | A load check |
| Phantom, magma cube, ghast, ender dragon | More checks; phantom needs open sky |
| Magma cube | Uses the same touch code as the slime, which now has a rule and a check (finding 10). Not checked itself. |
| Sleep seen in a client | Whether the body lies straight on the bed, at the right height, and whether the two arm swings are noticeable (cases SLP-01 and SLP-02) |
| Shield block on Paper (finding 7) | Report it to the Paper project so the block is kept for every living entity; remove `ShieldRule` when `shield_alone_blocks` passes. Not reported yet. |
| Shield and eating on NeoForge | The same checks there. The shield should need no rule (not tested). |
| The V2 behaviours seen in a client | 127 cases, none run: [hunger](../../docs/manualTest_companionHunger.md) (42), [crafting](../../docs/manualTest_companionCrafting.md) (46), [gathering](../../docs/manualTest_companionGathering.md) (39). The request screen under real clicks comes first (REQ-04, REQ-07). |
| The V2 choices | 43 choices made where the owner had not said: [proposal section 4.3](../../docs/v1-companion-proposal.md#43-v2-as-built-choices-for-the-owner-to-confirm) |
| Drops on a ledge, a roof or a leaf out of reach | Left lying and reported. Getting them needs block placing. |
| Logs above reach, and trees behind something | Needs block placing, and route-finding on the walk to work (proposal 6.7). Following has a way-finder since this change ([Going round](#going-round)); walks to work do not use it yet. |
| Going round on the walks to work, to a fight and to bed | Way-finding for `closeIn` changed what `gather_logs_before_other_drops` found (an oak sapling left lying). The cause was not looked into: where the sapling lay was not logged. |
| Going round, seen in a client | Cases MOV-07, MOV-11 to MOV-13, MOV-15, MOV-18, SES-01 and CMB-09 in the [body test plan](../../docs/manualTest_companionBody.md), which are Partial, Fixed and needing a retest, or not run; MOV-14, MOV-16, MOV-17 and SES-07 pass. Opening doors and gates, keeping off fields, riding and swimming a long way are product decisions not yet made. |
| A leash for crafting and smelting | It stays at the furnace if its owner walks off. Ending a smelt early leaves the items in the furnace. |
| Block changes in the owner's name | A product decision: protection plugins see a mannequin today (finding 15) |
| The V2 behaviours on NeoForge | Nothing built. The rule classes with no Bukkit imports move as they are; every difference is tagged. Not free there: the select-trade packet raises no event, and a furnace's burn time is private. |
| Drawing a bow | Not checked |
