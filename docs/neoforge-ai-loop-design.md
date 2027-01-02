# The AI loop on NeoForge: design

- **Status:** Proposed. Nothing is built.
- **When:** follows V1 on Paper ([decision record 13](decisions/0013-v1-comes-out-for-paper-first.md)): V1 comes out for
  Paper first, and this is work for the NeoForge release after it.
- **Answers:** feature 2 of [the postponed features](neoforge-postponed-features.md#3-the-postponed-features): an
  outside AI talks to the companion on Paper, and the NeoForge mod has no loop.
- **Read at:** `main`, `6140c995`, and NeoForge 26.3.0.119 with its loader 12.0.17 (source and class files, read,
  not run).
- **Where the classes are:** `core.loop` is `core/src/main/java/dev/hallonia/spike/core/loop/`; Paper's classes are in
  `spikes/body-paper/src/main/java/dev/hallonia/spike/paper/`, the mod's in
  `spikes/body-neoforge/src/main/java/dev/hallonia/spike/`.
- **Out of scope:** the in-game link code, several AIs for one owner, points, groups of companions, and any code.

**The aim.** The same AI app, with the same four tools, drives the mod's companion as it drives Paper's. The protocol,
the queue, the versions and the timers are in the core already. About 220 lines of network and JSON code move to a
place both builds read. The mod gets only what touches its game.

## 1. What there is, and where it belongs

### Already in the core: stays

`core.loop` has 46 files and compiles with nothing on its class path.

| Class | What it does |
|---|---|
| `Loop` | The queue, versions, attached and gone, leave and return, the four tools' answers |
| `LoopGame` | The one port to the game: snapshot, apply an order, tell the owner, main thread, log |
| `McpEndpoint`, `McpProtocol`, `HttpRules`, `LoopAddress` | MCP's messages; path, method, `Origin`, `Host` and size rules; the address |
| `EndpointStart`, `LoopSettings`, `LoopSettingsReader` | Whether the port opens; names, defaults and ranges, read from a plain map |
| `HandOff` | The limit on waiting for the main thread, and `server_busy` |
| `DecisionLogFile`, `DecisionLines`, `LogLine` | The decision log's files and lines |
| `Snapshot`, `Order`, `OrderWord`, `Outcome`, `OrderResult`, `TypedOrder` | The contract's shapes |
| `Escalation`, `AskRule`, `OwnerLine`, `LoopLines` | Who is asked, and every line told or logged |
| Outside `core.loop`: `CompanionEvents`, `Triage`, `WaitingCompanions`, `CompanionSession` | The event table, and a companion put away and brought back (`putAway`, `comeBack`) |

### In Paper's packages

"Moves": the whole class goes into shared code. "Splits": a part goes, and the part that names Paper's types stays. Both
without a change of behaviour: Paper's own checks prove it. Imports, callers and static members were read for each.

| Class (lines) | What it does | Where it belongs | Moves / new / stays |
|---|---|---|---|
| `transport/LoopListener` (60) | The JDK's HTTP server on 127.0.0.1, 8 threads | The shared endpoint module, below | Moves; its package changes, and so the imports of its callers (`AiLoop`, one class of checks) |
| `transport/McpHttpHandler` (96) | One HTTP call to and from `McpEndpoint` | The same | Moves with its test. Only `LoopListener` calls it |
| `transport/GsonJson` (64) | JSON text to and from plain maps | The same | Moves with its test. `AiLoop`, `ToolListResource`, four classes of checks and three other tests import it |
| `ToolListResource` (47) | Reads `ai/loop-tools.json` from the jar; `entries()` needs no game | Reading and `entries()`: the same. Opening the file: the adapter, as `read` takes Paper's `JavaPlugin` | Splits: the stream is handed in. Each build puts the file in its jar |
| `AiLoop` (218) | The order of the start, its log lines, log keeping, the clock | The start: the same module. The adapter: the plugin, its version and logger, `LoopSettingsFile`, the clock's `BukkitTask` | Splits: settings, version, log and clock are handed in |
| `PaperLoopGame` (306) | The companions known to the loop, candidates, notices to the loop | The book: the core, over the types of companion and owner. The adapter: the main thread, `CompanionOrders`, `CompanionSnapshot`, `EscalationRoute`, `workload().timePassed()` | Splits |
| `LoopCompanions` (152) | What the session tells the loop, and the answers with the loop off | The notices: the core, over the types of companion and owner. The adapter: the route, as `NONE` calls `EscalationRoute` and `made` takes Paper's `Owner` | Splits: the constant `NONE` becomes a method that is given the route. `NONE` is named in 18 lines of Paper's code, checks and tests |
| `CompanionOrders` (228) | The checks before an order, in the contract's order, then the word | The order of the four checks: the core, given the presence and the standstill. The adapter: the words, `WhenRefused` (Paper's `CompanionVoice`), the recording of what the owner is told | Splits |
| `workload/EscalationRoute` (59) | Asks the AI or the owner | The adapter: `askOwner` uses `TriageLines`, which imports Bukkit's `Location` | Stays. Who is asked is the core's already (`Escalation`) |
| `CompanionSnapshot` (142) | Reads the game into a `Snapshot` | The adapter | Stays; the mod needs its own (new) |
| `settings/LoopSettingsFile` (44) | `config.yml` to a plain map | The adapter | Stays; the mod needs its own (new) |
| `CompanionCommand` | `/companion ask`, `come` and the rest | The adapter | Stays; on the mod see question 1 |
| `DemoMode.leaveFor`, `returnFor` | Puts away and brings back through `CompanionSession` | The adapter | Stays; the mod needs its own (new) |

**Why not "unchanged into the core".** The three `transport` classes name no Paper type
(`spikes/transport_imports.py` proves it in CI), but they use Gson, and the core may hold no library
([decision record 1](decisions/0001-core-module-now-port-types-later.md)). So they can move unchanged, but not into
the core.

**Proposed: a small module beside the core,** `endpoint/`, a Gradle build of its own like `core/`:

- It depends on `core`, with Gson `compileOnly`. Both games bring Gson: Paper's API has it, and NeoForge 26.3.0.119's
  own dependency list names `com.google.code.gson:gson:2.14.0`.
- Both spikes include it as they include the core (`includeBuild`; Gradle replaces the coordinates with the included
  build [1]). The mod carries it as it carries the core, with `jarJar` [2]; the guard task `coreInModJar` looks for it
  too. Paper's jars unpack it beside the core's classes (`holdTheCore`).
- Its tests, `GsonJsonTest` and `McpHttpHandlerTest`, move with it. An included build's tests run only if a task asks
  for them, so Paper's `check` must depend on the module's `check`, as it does on the core's.
- `spikes/transport_imports.py` reads the new folder, and forbids `net.minecraft` and `net.neoforged` as well.
  `spikes/build_versions.py` reads its Java version.

**Not chosen.** A copy in the mod: 220 lines that open a port, written twice, drift apart. Gson in the core: breaks
record 1 for 64 lines. A JSON parser of our own in the core: a parser of outside input, for nothing gained.

### New in the mod

| Part | Uses | Notes |
|---|---|---|
| The mod's `LoopGame` | The core's book; `MinecraftServer` | Main thread and world names only |
| The mod's snapshot | `SessionCompanion`, `PlayerOwner`, `CompanionPacks` | Section 2 |
| The mod's settings file | `ModConfigSpec` | Section 3 |
| Start, clock and stop | `SpikeMod`, `DemoEvents` | Section 3 |
| The timer's question | `CompanionEvents`, `Escalation`, `Loop.raiseIfDriven` | Paper asks through `workload().timePassed()`, and the mod has no workload. Section 2, "Events" |
| `CompanionCommands`, extended | `LoopCompanions.typedOrderApplied` | A typed `follow` or `hold` must raise the version, or an AI's old order would be obeyed after it |

Two small readers are missing in the core: `SessionCompanion` gives neither its presence nor its standing order to a
caller, and `PlayerOwner` does not say if the owner is asleep.

## 2. What the mod's companion can do, against what the loop asks

### Orders

| Order | On the mod | The answer |
|---|---|---|
| `follow`, `hold` | Obeyed at once, through `SessionCompanion.order`, as `/companion follow` and `hold` are | `done` |
| `NO_CHANGE` | Nothing to do | `no_change`; to a request the owner is told the line of N14, as on Paper |
| `gather` | No errand exists on the mod (feature 1) | `refused_not_supported` with the reason |
| `resume` | No backlog exists, so nothing can ever wait | `refused_not_supported` with the reason |
| Any order with the body unloaded or not arrived | The core knows (`BodyPresence.presence()`) | `refused_unloaded`, `refused_not_arrived`, as on Paper |

Fighting, eating, healing, the pack and coming back after death are the game's own work on both platforms. No order
asks for them; the snapshot reports them.

**Why not `nothing_waiting` for `resume`.** It would be true, and would hide the cause: an AI would think a job could
wait later.

**The rule for a case that is not supported.** The owner, 2026-12-27, on a saved pack that cannot be read: "you need to
be throwing an error that explains why, so that way we can say it's not supported and move on", and "we shouldn't be
not summoning a companion because of a pack error". It was given for that case
([LIM-18](known-issues.md) has it in the documents); it is applied here to an order the mod cannot do, as this design's
reading:

- The code is new, `refused_not_supported`. The contract lets a later code be added if it starts with `refused_`
  (section 6), so an app that does not know it takes it for a refusal.
- The answer gains one field, `reason`, present with this code only, for example: "Gathering is not built on NeoForge
  yet. Ranger can follow and hold."
- It is checked after `refused_bad_argument` and before `refused_unloaded`: waiting does not change it.
- It raises no version, changes nothing the companion does, and uses up the event's one order, as every refusal does.
- The companion always comes, and the loop always starts. A missing feature never stops either.

### How an AI learns what this game can do

1. **From the answer.** The reason is in the same message as the refusal, so the AI learns at its first try.
2. **From the tool list.** `ai/loop-tools.json` stays one file for both games. `give_order`'s text gains one sentence:
   an order this game cannot do is answered with `refused_not_supported` and the reason; do not send it again.
3. **Not chosen:** a tool list for each platform. The stand-in endpoint and the evaluation set read the same file, and
   two lists would be two contracts.
4. **Later, if AIs keep trying:** a list of the possible words in the snapshot. The decision log shows how often the
   refusal is given, so that is the measure.

### Events

| Event | On the mod |
|---|---|
| `request` | Needs `/companion ask`, which the mod does not have. Question 1 |
| `timer` | Can work, with one new call. `Loop.nudgeDue` says when, about every 5 minutes. Then Paper calls `workload().timePassed()`, which the mod does not have: there the adapter asks the core's `CompanionEvents` table for `TIME_PASSED` with no job in hand, tells the loop the answer for the log, and hands it to `Escalation` and `Loop.raiseIfDriven` |
| `goal_finished`, `no_row_matches` | Never raised: no errands, and no order kind the table does not know |
| `returned` | Works once leaving and returning are built (step 6) |

**What follows.** An order is given only in answer to an event. Without `/companion ask` the AI hears a `timer` every
5 minutes, at most a `returned` besides, and nothing else. Such a loop proves the connection; it is no
feature for a player.

### The snapshot

| Field | On the mod |
|---|---|
| `state`, `at`, health, food, `order`, `walking` | From the core's `SessionCompanion`, `Steering` and the body, with the two readers above |
| `job`, `waiting_jobs` | Absent, and empty: true on the mod |
| `pack`, `held`, `fighting` | From `CompanionPacks`, the body and `Fight`. The game's own ids without `minecraft:`, as on Paper; an id of another mod keeps its namespace (Proposed) |
| `world` | `Levels.nameOf`, such as `minecraft:overworld`. Paper gives the world's folder name. The field is a name to compare, so no app needs to read it; the contract gains a note |
| `owner.*` | `PlayerOwner`. It throws for a player who has left the list, so the snapshot answers empty then |

### Leaving because the AI app was closed

On Paper the companion leaves after 200 seconds of silence and comes back when the app talks, or by `/companion come`.
Two facts of the code matter here:

- `Loop.askWhetherToLeave` takes a `false` from `LoopGame.leave` to mean that the companion has ended. A mod that
  simply answers `false` would leave a living companion that no AI can drive again. So until step 6 the mod's clock
  does not ask that question, and the companion keeps its last order. The owner's rule of 200 seconds does not apply on
  the mod until then, and never if the answer to question 1 is no.
- The lines `AI_NOT_BACK` and `HAS_LEFT` name `/companion come`. They would be untrue on a mod without that command.
  `AI_NOT_BACK` also says "Their job was dropped."; on a mod with no jobs the line must end before that.

## 3. Security, settings and threads

**Same as Paper, by using the same code:** bound to 127.0.0.1 only; path `/mcp`; the `Origin` and `Host` rules; 64 KiB
for a request, then 413; 8 listener threads; 2 seconds for the main thread, then `server_busy`; a queue of 16; the same
settings and ranges. The gaps are the same too: no time limit on reading a request
([the contract](epic-0-loop-contract.md), section 7), and no limit on the rate of calls (none found in the code).

**The key.** There is none on Paper ([decision record 7](decisions/0007-ai-endpoint-loopback-no-token-for-epic-0.md)),
so this design makes none. Any program on the same PC can read the snapshot, give the listed orders and end the AI's
session. Record 7 speaks for Epic 0, whose loop is on Paper only, so it does not cover the mod by itself: question 2.

**Off until switched on.** The owner's rule of 2026-12-29 ([normal start](design/normal-start.md)). On the mod it holds
for every start a player can make: `LoopSettings.NORMAL_START`, so no port without `enabled = true`. Off says so in one
line and makes no folder.

### Every difference from Paper

| Point | Paper | The mod | Why |
|---|---|---|---|
| Settings file | `config.yml` in the plugin's folder | A TOML file in the server's `config` folder | Each platform's own place |
| Who writes the file | Nobody: without it, safe defaults | NeoForge writes one with the defaults, so with `enabled = false`. It adds missing keys, takes out unknown ones, and replaces a file it cannot read by the defaults, keeping a copy | `ConfigTracker` [6] and `ModConfigSpec`, source read. Each of these leaves the port shut or as the operator set it |
| The play start (demo) | The loop is on | Off, until the file says on | The stricter of the two. Checks switch it on for themselves |
| The off line | Names "the plugin's config.yml" | Must name its own file, and the line to write in TOML's form | `LoopLines.off(int port)` has both fixed today, `config.yml` and YAML's `enabled: true`. Step 2 makes them arguments; Paper's line stays word for word |
| Hand-over to the main thread | `callSyncMethod` | A `FutureTask` through `MinecraftServer.executeIfPossible` | See "Threads" |
| The clock | A repeating scheduler task | Every 20th `ServerTickEvent.Post` | NeoForge has no scheduler like Bukkit's. An empty, paused server posts no tick event, and has no companion to ask about |
| The decision log | The plugin's data folder | A folder of the mod's own in the server's folder | The same file format and days kept |
| The same port | 25580 | 25580 | Both servers on one PC: the second logs one line and runs on without the loop. The port is a setting |

### Settings

The file is registered in the mod's constructor with `ModContainer.registerConfig` [3]. **The documentation and the
loader disagree on the types:** the page lists STARTUP, CLIENT, COMMON and SERVER; loader 12.0.17's `ModConfig.Type` has
`LOCAL`, `CLIENT`, `SYNCED` and `STARTUP` (class file read). Proposed: `STARTUP`, read at once when registered and never
sent to a player. Never `SYNCED`: a player's game has no use for these values.

The core's `LoopSettingsReader` stays the one place that knows the ranges, and logs a wrong value as on Paper. So each
value is defined with a check that accepts anything given: a range in `ModConfigSpec` would put the default in place of
the operator's value before the core could name it.

### Threads

- **Network and AI:** the listener's own threads, as on Paper. A waiting call holds one of them, never the server's.
- **World reads and changes:** on the main server thread only, through `LoopGame.onMainThread` and `HandOff`.
- **`executeIfPossible`, not `submit` or `execute`:** once the server has stopped, those two run the work on the calling
  thread (`BlockableEventLoop`, with `MinecraftServer.scheduleExecutables`, source read): a network thread would touch
  the world. `executeIfPossible` throws then, and `HandOff` answers `server_busy`.
- **`candidates()`** is asked from network threads. It reads the core's book, never the server's player list.
- **Start** on `ServerStartedEvent`. **Stop** on `ServerStoppingEvent`, and again on `ServerStoppedEvent`, which also
  comes after a crash; the second stop does nothing if the first was done.

## 4. Steps

Each merges alone. Sizes are active hours, label Estimate. "Unit" runs in CI; "headless" is a full run of a spike's
checks in a real server on GitHub, as the repository does it now.

| # | Step | Needs | Checks | Hours |
|---|---|---|---|---|
| 1 | **Pure move:** `endpoint/` with the three `transport` classes. Paper uses it. Their two tests move too, wired into Paper's `check`. The two CI guards follow | Nothing | Unit, with the moved tests seen to run; the Paper jar holds the three classes under their new package and every other class as before; headless on Paper | 1.5 to 2 |
| 2 | **Contract and core:** `refused_not_supported` with `reason`; the tool list's sentence and version; the stand-in endpoint; the contract's rows. `LoopLines.off` and `EndpointStart.offLine` take the settings file's name and the line to write | Nothing | Unit: `OutcomeNamesTest`, `test_loop_tools.py`, the stand-in's tests, that Paper never answers the new code, and `EndpointStartTest` with Paper's line unchanged; headless on Paper | 1.5 to 2 |
| 3 | **Split, same behaviour:** the book of companions, the notices and the checks' order to the core; the start and the reading of the tool list to `endpoint/` | 1, 2 | Unit, new for the book; headless on Paper, what each loop check demands unchanged | 2.5 to 3.5 |
| 4 | **The mod's snapshot,** with the two readers. No port | Nothing | Unit for the readers; headless on NeoForge: each field against a live companion | 1.5 to 2 |
| 5 | **The mod's loop:** settings, start, clock, stop, hand-over, log; `follow`, `hold`, `NO_CHANGE`, `timer`; typed words raise the version | 1 to 4, question 2 | Headless on NeoForge, and a start from the built jar. The list is below | 3 to 4 |
| 6 | **Leaving and returning,** with `/companion come` and the lines made true for the mod | 5, question 1 | Headless: it leaves after the count, comes back by the app and by the word, and is one body | 2 to 3 |
| 7 | **`/companion ask`** | 5, question 1 | Headless: a request reaches the waiting AI; no AI attached says so; the loop off says so | 1 to 1.5 |
| 8 | **Played cases and documents:** a test plan with a real AI app, install page, platform notes, known limits | 6, 7 | A person plays it | 1 to 2 |

**Total:** 14 to 20 hours.

**In parallel:** 1, 2 and 4 at once. 3 after 1 and after 2, as 2 and 3 both change `CompanionOrders`. Then 5. Then 6
and 7 at once, though both change `CompanionCommands`, so the second to merge takes the first in. 8 last.

**Step 5's checks.** The same ids as Paper's where the claim is the same, so the two result lists can be compared:

- `loop_normal_start_with_no_setting_opens_no_port`, `loop_off_opens_no_port`, `decision_log_is_on_without_the_endpoint`
- `loop_endpoint_on_loopback_only`, `loop_endpoint_refuses_foreign_origin`, `loop_port_taken_server_runs_on`
- `loop_setting_out_of_range_logged`, `loop_tools_list_matches_the_file`, `loop_snapshot_reads_the_live_companion`
- `loop_ai_order_same_as_typed` (for `follow` and `hold`), `loop_typed_hold_while_the_ai_waits`,
  `loop_timer_reaches_the_waiting_ai`
- New: `gather` and `resume` are answered `refused_not_supported` with a reason, and the companion goes on as before
- New: a call in flight while the server stops changes nothing in the world

Paper's test client `LoopHttp` needs only the JDK and `GsonJson`. Step 5 decides whether it is shared or copied, as the
check harness is today ([decision record 2](decisions/0002-check-harness-copied-in-both-spikes.md)).

**If the answer to question 1 is no,** steps 6 and 7 are not built. Step 5 alone is a proof of the connection, and the
owner's rule that the companion leaves after 200 seconds of silence never applies on the mod.

## 5. Standards alignment

| Element | Standard and term | Disposition | Reason |
|---|---|---|---|
| The endpoint | Model Context Protocol, revision 2025-11-25, Streamable HTTP; tools | Adopt | The contract's transport, and the same code |
| The MCP server | The official Java SDK | Deviate, as today | [Decision record 6](decisions/0006-own-mcp-server-for-epic-0.md): an own small server. Nothing new here |
| "Not supported here" | MCP tool result; business errors as `isError: true` [4] | Adapt | It stays an outcome code like every other refusal of the contract, so an AI reads one form |
| Rate of calls | MCP: servers must limit the rate of tool calls [4] | Deviate, as today | Paper has no limit either, and the mod gets no rule of its own. To be settled for both together, with the key |
| Access | MCP: proper access control; `Origin` checked, bound to localhost | Adapt | Loopback and the two header rules, no token: record 7, question 2 |
| Core and adapters | Ports and Adapters (Cockburn) | Adopt | `LoopGame` is the port; the mod is its second adapter |
| The shared module | Gradle composite build; NeoForge jar-in-jar | Adopt | As the core is shared today |
| Settings | NeoForge `ModConfigSpec` | Adapt | The platform's file, with the ranges left to the core |
| Commands | Brigadier, `RegisterCommandsEvent` | Adopt | As `/companion follow` and `hold` on the mod |
| The moves | Refactoring: behaviour kept, proved by existing tests | Adopt | Steps 1 and 3; what the checks demand stays, only their imports and calls follow |
| The decision log | JSON Lines | Adopt | The same file format |

**No new library.** Gson and the HTTP server come with the game and the JDK.

## 6. Questions for the owner

| # | Question | Recommendation | What it costs |
|---|---|---|---|
| 1 | May the mod get two more commands, `/companion ask` and `/companion come`? (On 2026-12-31 you allowed `follow` and `hold` and nothing else.) | Yes, these two only | 3 to 4.5 hours (Estimate). With a no, you cannot ask the AI for anything in the game, and your rule that Ranger leaves 200 seconds after the AI app was last heard from never applies on the mod: Ranger stays and keeps the last order |
| 2 | May the mod open the AI's port without a key, as Paper does: this PC only, and off until switched on? | Yes, until both platforms get a key in Epic 2 or 3 | Until then any program on that PC can read what the companion sees and give it orders |
| 3 | When you ask for something the mod cannot do yet, such as wood, should Ranger tell you so in chat? (Today a refused AI order tells you nothing.) | Yes, one line, for your own request only | One line of text and one exception to the contract's N8. Without it you ask and hear nothing |

## 7. Least certain

All are Hypothesis until the step named has run.

1. **The HTTP server and Gson inside an installed NeoForge server.** The mod must reach the JDK's `jdk.httpserver`
   module and the game's Gson from a jar inside its own jar. The loader's notes say "Remove Bootstrap Launcher"
   (10.0.9) [5], and no module list was found that would hide them. An installed server's start line was not read.
   Step 5's start from the built jar proves it. If it fails, the listener needs another way in, and steps 1 and 5
   change.
2. **How NeoForge corrects the settings file:** whether a wrong value reaches the core as it was written, and whether a
   number comes as an `Integer` or a `Long`. Step 5's check of a value out of range shows it.
3. **Calls during a stop.** The order of `ServerStoppingEvent`, the last ticks and waiting calls was read, not run.
   Step 5's stop check.
4. **The split of `PaperLoopGame`.** It is typed on Paper's `DemoCompanion` in many places. If the book needs more than
   the two types as parameters and the route handed in, step 3 grows by an hour or two (Estimate).
5. **What an AI does with `refused_not_supported`.** Whether a small model stops trying after the reason is not known.
   The decision log counts it.

## Sources

Read on 2027-01-01 or the day before. Game and loader facts without a number are from the source and class files of the
versions named at the top.

1. Gradle, composite builds: https://docs.gradle.org/current/userguide/composite_builds.html
2. NeoForge toolchain, jar-in-jar: https://docs.neoforged.net/toolchain/docs/dependencies/jarinjar/ (it shows outside
   libraries only; `jarJar("dev.hallonia:core")` in the mod's build file shows that an included build works)
3. NeoForge, configuration: https://docs.neoforged.net/docs/misc/config/
4. MCP, tools, revision 2025-11-25: https://modelcontextprotocol.io/specification/2025-11-25/server/tools
5. NeoForge's loader, change list of 10.0.21:
   https://maven.neoforged.net/releases/net/neoforged/fancymodloader/loader/10.0.21/loader-10.0.21-changelog.txt
6. NeoForge's loader, `ConfigTracker` and `ModConfig` on its `main` branch, which can differ from 12.0.17:
   https://github.com/neoforged/FancyModLoader/tree/main/loader/src/main/java/net/neoforged/fml/config
