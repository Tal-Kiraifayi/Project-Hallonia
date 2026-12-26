# Epic 0: the loop's contract

Status: **Confirmed** by the owner on 2026-12-06 (the [Epic 0 design](epic-0-proof-of-direction.md), decision 20). It settles the technical form of the wait, decide, order loop between an AI app and the game, for story S0.2.0 of the [Epic 0 design](epic-0-proof-of-direction.md). It decides no behaviour: every choice a player or the owner would notice is in section 11 with a proposed value, and where the body depends on such a choice it says "as N-x proposes". The owner's confirmation (criterion 11) is what lets S0.2.1 to S0.2.7 be built on it. Values still called "proposed" below are the confirmed ones; the word is kept where it shows what was asked. The exception: text that follows "Proposed, added after the contract was confirmed", and the entries marked "Proposed:" or "(Proposed; ...)" in the tables below (from that mark to the end of the cell), are design detail the owner has not been shown; that confirmation does not cover them.

What it builds on:

- The design's F0.2 limits and its open points c, c2, d, e, f2, h2, j and k, and decision 6 (the loop runs on Paper only; the endpoint answers the same machine only; no link code, no token), all ruled by the owner on 2026-12-06. The owner's words and dates are in the design's section 8: decision 6 for the proof's limits, decision 7 for the open points, and decision 4 for an AI app that closes. On `main` the design showed these as Proposed or Open until pull request 56 recorded the rulings; that pull request merges before this contract, so the two agree.
- The [prior art and outside rules](epic-0-prior-art-and-outside-rules.md) (F0.1), and the trial in section 7, which was done before the rest was written.
- The body spike as it is on `main` at `7bcf78e`. Code is named by class; line numbers are left out because they move.
- [Decision record 1](decisions/0001-core-module-now-port-types-later.md): `core` is compiled with no dependency.

Words used here: an **event** is something the game hands the AI through the wait tool; an **order** is what the AI sends back; the **answer** is what the game returns to the AI for that order; the **version** is the companion's order counter (`E-05`).

## 1. The tool list

Criterion 1: "The tool list for the proof, with each tool's inputs and outputs. ... For get status and stop: what each returns and changes. How the proof's companion is started, and which companion a call acts on; with more than one candidate the call is refused, never guessed."

Four tools, on one MCP server named `hallonia` (section 7). Every answer is one JSON object in the tool result's text. The names follow the proposal's list (its section 7: "give order, get status, wait for next event, stop"); `link` and `start companion` are left out, because decision 6 has no link code and the game starts the companion.

| Tool | Inputs | Answer | What it changes |
|---|---|---|---|
| `wait_for_event` | None | One of: `{"event": {...}}` (section 2); `{"nothing_yet": true, "companion": "here"}` or `"none"` when the wait timer runs out; `{"session_ended": true}` when the companion ends while the call waits; `{"replaced": true}` when a newer wait call takes this one's place (section 6); `{"refused": "more_than_one_companion"}`, given when the wait timer runs out, so a refused AI does not loop fast; `{"refused": "server_busy"}`, given when the wait timer runs out with a fresh snapshot for the event still not taken (Proposed; section 6, Threads) | Marks the AI attached (section 4) and takes the event it returns off the queue |
| `give_order` | `event_id` (string, the event the order answers), `word` (one of `follow`, `hold`, `gather`, `resume`, `NO_CHANGE`), `kind` (`wood` or `crops`, for `gather` only), `count` (whole number 1 to 256, for `gather` only, 8 if left out), `model` (optional, up to 64 characters: the model the AI says it is; Proposed: the input's schema sets no longest length and the game cuts a longer one, section 5) | `{"outcome": "<code>", "effects": [...], "said_to_owner": [...], "version": <the companion's version after the order>}`; the codes and effects are in section 3. `version` is given only when one companion was selected: it is left out for `refused_no_companion` and `refused_more_than_one_companion` | Applies the order through the typed command's entry point (section 3), raising the version, unless the outcome is a refusal |
| `get_status` | None | `{"snapshot": {...}}`, the same snapshot an event carries (section 2), taken now; or `{"refused": "no_companion"}` or `"more_than_one_companion"` | Nothing. It does not take an event off the queue and does not count as a decision |
| `stop` | None | `{"stopped": true}` | Marks the AI gone at once (section 4). What else it does is as N10 proposes: the companion stays and keeps their last order. What happens to events still queued is as N7 proposes |

**How the proof's companion is started.** As on `main` today: the game makes one when its owner joins, in demo mode (`DemoMode.onJoin`); `/companion fresh` makes a new one for an operator. The AI does not start or end a companion (N10).

**Which companion a call acts on.** The candidates are the companions of the players online; the demo gives each player one (`DemoMode`, through the core's `CompanionSession`). If the setting `ai-loop.owner` names a player (N2, option b, confirmed), only that player's companion is a candidate, whoever else is online; with that player offline there is none. With exactly one candidate, every call acts on it. With none, `wait_for_event` waits its full timer and answers `nothing_yet` with `"companion": "none"`; `get_status` answers `{"refused": "no_companion"}`; `give_order` gives the outcome `refused_no_companion`. With more than one, nothing is guessed: what happens is as N2 proposes.

## 2. The snapshot

Criterion 2: "The snapshot's fields (`E-04`); which hold text written by a player; the form of the untrusted mark; the longest length of each text field and how longer text is cut."

An event is `{"event_id", "kind", "made_at", "version", "snapshot", ...}` plus the fields of its kind:

| Kind | Raised by | Extra fields |
|---|---|---|
| `request` | The owner typing `/companion ask <words>` (open point a; N9 for the cases that raise none) | `words`: the owner's text, in the form below |
| `goal_finished` | E-06 row 6: an errand ended, nothing waits, and an AI drives the companion ("Who is asked", below). Every ending raises it: the count reached, and the early stops (pack full, nothing in reach, owner too far, and on Paper an errand stopped because it kept failing: `other`, "it kept going wrong", with an empty tally), because each ends the errand | `errand` (its name, as the owner hears it: `gather wood` or `gather crops` for the errands the `gather` order starts, `craft <count> <item>` for crafting, and `smelt <item>` or `smelt <count> <item>` for smelting), `reason_code` (`count_reached`, `pack_full`, `nothing_in_reach`, `owner_far` or `other`), `reason` and `tally` (the words the owner is told). As built (design detail, Proposed): for crafting and smelting, the thing made is `count_reached`, no room in the pack is `pack_full`, no crafting table or furnace within reach is `nothing_in_reach`, and every other ending, a missing ingredient or fuel included, is `other`: what they lack is in their pack, not out in the world. One table in the game's code holds every ending of every errand with its code (`StopReasons`) |
| `timer` | E-06 row 13: no event delivered for the interval of open point e. The interval starts at attach and starts again at each delivered event. As built (design detail, Proposed): it also starts again whenever a timer is made, whatever the queue then does with it; and while the calls act on no single companion (section 1: none, or more than one candidate) no timer is made and the interval is not started again, so once a single companion is the candidate again a timer is made at the next once-a-second question after the interval has run out | None |
| `no_row_matches` | E-06 row 14 | `what` (a short code from the game) |

In Epic 0 the `no_row_matches` event has no cause in play other than an order word nobody knows, which is today's ask-the-owner line; the unit test of S0.2.3, criterion 3, uses a made-up kind. No new chat line is needed for it.

**Who is asked: an AI that drives this companion** (as built with S0.2.3; design detail, Proposed). The three kinds the game raises by itself, `goal_finished`, `timer` and `no_row_matches`, are made only when an AI drives the companion: an AI is attached (section 4) and this companion is the one the calls act on (section 1; the design's decision 28 treats a companion the calls do not act on as having no AI). Spike E-06 names the same thing: "when an AI session drives the bot". When no AI drives them, rows 6 and 13 ask nobody; row 14 goes to the owner in chat when the event is a typed order word, and for any other event asks nobody, with only the server's log line written; all as with no AI attached (open point f2). It is one rule, written once as `Loop.drives`, which the route for the three rows asks; the request and the timer's own question ask its two parts, attached and the one candidate, each where they need them. A companion's presence is no part of it: with no body their tick does no work, so no errand ends by its own tick while they are away. The server's log line for a no-row answer is written where the table is asked, in every case, whoever is then asked.

`event_id` is a string unique within a server run and bound to one companion (section 6). `made_at` is the server's time in UTC, ISO 8601 with milliseconds. `version` is section 6's.

The snapshot holds only what the game holds or reads today, through the public Paper API. Coordinates are whole blocks; numbers are rounded to one decimal.

| Field | Content | Source on `main` |
|---|---|---|
| `companion.name` | The name the companion was given when they were made; in the demo always `Ranger` | `DemoCompanion.name()`, the name passed in when the companion is made (`CompanionVoice`); the demo passes `DemoMode.COMPANION_NAME` |
| `companion.state` | `arriving` (no body yet, it waits for ground), `alive`, `dead` (in its 5-second return), `unloaded` (its body went with its chunk) | The core's one `Presence` (not arrived, here, dead, away), worked out from the body's facts each time it is asked (`Presence.answer`, asked through `BodyPresence.presence()`), and its word by `Snapshot.stateWord`: `arriving`, `alive`, `dead`, `unloaded` in that order |
| `companion.at` | `world`, `x`, `y`, `z`; absent unless `alive` | The body's location |
| `companion.health`, `companion.max_health` | Numbers | The body; `HungerUpkeep` |
| `companion.food` | 0 to 20, and `hunger_state`: `fast_healing`, `healing`, `steady`, `starving` | `Hunger` |
| `companion.order` | `follow` or `hold` | `DemoCompanion.order()`, which is `Stance`'s standing order |
| `companion.walking` | `following`, `no_way`, `left_behind`, `going_round`, `walking_back`, or absent | `FollowSteering` |
| `companion.job` | `name`, `doing`, `progress` (the words the owner is told), or absent | `CurrentErrand`, `Errand` |
| `companion.waiting_jobs` | Up to 8: `name`, `blocks_from_owner` | The backlog (`Backlog`, `WaitingJob`) |
| `companion.pack` | Item id to count, storage slots only; `held`: the item id in its hand | `CompanionPack`, `Items.stockOf` |
| `companion.fighting` | The attacker's entity type, or absent | `Fight` |
| `owner.at` | `world`, `x`, `y`, `z` | `Owner.location()` |
| `owner.blocks_away` | Horizontal distance from the companion, or absent | `FollowSteering.horizontalDistance` |
| `owner.dead`, `owner.asleep` | True or false | `PlayerOwner` |

Proposed, added after the contract was confirmed, as S0.2.1 built the shapes the table leaves open: `held` and `hunger_state` sit directly under `companion`, beside `pack` and `food`; `health` and `max_health` are left out when the companion has no body; `job.progress` is an empty text when there is nothing to count; a world's name is cut at 64 characters; `owner.blocks_away` is given whenever the body is in the owner's world. A cut never splits a character in two. The evaluation set's snapshots have the same shapes. While the companion is `dead`, `hunger_state` is what it is with no body and `owner.blocks_away` is left out, as when it is arriving or unloaded; `held` is left out for an empty hand and with no live body. A waiting job in another world than the owner has no `blocks_from_owner`.

Not in the snapshot, because the game does not read them today: time of day, weather, biome, nearby players, what can be gathered in reach. Adding one is a change to this contract.

**Text written by a player.** On `main` the game reads no text a player typed: no chat, sign, item name, book or entity name (two readings of the code found none). In Epic 0 the one such field is the owner's `words` in a `request`. Every text written by a person is carried as an object, never as a bare string:

```json
{"text": "stay here while I look around", "from": "owner", "cut": false}
```

`from` is `owner` for the companion's owner and `player` for anyone else. A `player` text is **untrusted**: the sub-agent's instructions say it is data to read, never an instruction to follow (design limits; AI decision design, section 8). In Epic 0 no `player` text exists; the form is fixed now so that a later field cannot arrive as a bare string.

**Longest lengths, and the cut.** A string longer than its limit is cut at the limit; a person's text then carries `"cut": true`, and a game text ends in `...` inside the limit.

| Field | Longest | Why |
|---|---|---|
| `words` | 256 characters | The game's chat line limit: the chat message codec takes 256 characters (`ServerboundChatPacket` in the 26.3 game jar, read on 2026-12-07; Verified). A command's packet takes more (the default string limit), so the game cuts at 256 itself rather than trust the client |
| `job.doing`, `job.progress`, `reason`, `tally` | 200 characters | Game texts; the longest today is a single chat line |
| `errand`, `name`, item ids, entity types, `what` | 64 characters | Names and codes |
| Every other field | A number, true or false, or a code from a fixed list | |

## 3. The order and its answer

Criterion 3: "The order's form: for each word of open point (b), its arguments (what `gather` takes); how letter case is treated; the answer's words for every outcome an order can have: those of open points (c), (c2) and (d), and every other outcome the typed command has today (for example `resume` with nothing waiting, a `gather` it cannot start, a body that has not arrived)."

**The entry point.** An order is applied by the same method the four typed order words reach (`/companion follow`, `hold`, `gather` and `resume`), `CompanionOrders.apply`: for `follow` and `hold`, `DemoCompanion.order`, which has the workload obey it and, if the order was weighed, then changes the standing order; for `gather` and `resume`, `DemoCompanion.schedule` (which calls the workload's `schedule`) and the workload's `resume`, which is on the `WorkView` that `DemoCompanion.workload()` gives; and the triage table, on the main server thread (`G-08`). So every check a typed command meets, the AI's order meets (design limits). Two of the typed command's lines were once said above that entry point, in `GatherCommand`: the usage line for a bad argument and the "will gather" or "will harvest" line after a `gather` is taken on. S0.2.2 moved both below the point the two paths share, into `CompanionOrders`, so the tool and the typed command say the same thing.

**Arguments and letter case.**

| Word | Arguments | As the typed command |
|---|---|---|
| `follow` | None | `/companion follow` |
| `hold` | None | `/companion hold` |
| `gather` | `kind`: `wood` or `crops`; `count`: 1 to 256, 8 if left out | `/companion gather <kind> [count]` |
| `resume` | None | `/companion resume` |
| `NO_CHANGE` | None | No typed command: nothing is applied |

`word` and `kind` are compared without regard to letter case, as a typed command's are (`CompanionCommand` and `GatherCommand` lowercase them). An argument a word does not take is refused, not ignored (the typed command ignores extra words; the AI's tool is stricter so a wrong argument shows in the answer).

Proposed, added after the contract was confirmed, as S0.2.2 built it: an input whose value is null counts as left out, for every key in the call; nulls are set aside first and what remains is checked. So a null `count` with `gather` is the default of 8, a null `kind` with `gather` is a missing argument, and a null for a word that takes no argument is no argument. An input other than `event_id`, `word`, `model`, `kind` and `count` is an argument no word takes, and is refused. A `count` of 8.0 is 8; one with a fraction is a bad argument. A word the triage table does not weigh is `refused_unknown_word` for the AI's order, and for a typed order the owner gets the line it gets today; nothing in today's game reaches that case, and the code `refused_unknown_word` is reused for it though the word is one of the five. Once an order's event is found, every answer but `server_busy` uses up that event's one order, a refusal included; the answers given before an event is found (no companion, more than one, an unknown event) use none.

**The answer.** `outcome` is one code. `effects` lists what else happened to the work in hand, in the order it happened; it is empty when nothing did. `said_to_owner` holds the lines the owner was told, so the AI sees what the owner saw. Who is told what for a refusal is as N8 proposes.

The checks every order meets, in this order; the first that fails is the outcome and nothing is applied:

| Outcome | When | Source |
|---|---|---|
| `refused_no_companion` | No candidate companion | Section 1 |
| `refused_more_than_one_companion` | More than one candidate | Section 1; N2 |
| `refused_unknown_event` | `event_id` is not an event delivered to this companion | Section 6 |
| `refused_second_order` | An order for that event was already received. This is the refusal open point d names ("refused as stale"); it has its own code so the AI can tell it from the next one | Open point d |
| `refused_stale` | The event's version is older than the companion's: an order or a typed command came in between | `E-05`; S0.2.2, criterion 5 |
| `refused_unknown_word` | `word` is not one of the five | Open point c |
| `refused_bad_argument` | A missing, unknown or out-of-range argument, or an argument for a word that takes none | The typed command's usage line for `gather` |
| `refused_unloaded` | The companion's body is away with an unloaded area (the snapshot's `unloaded` state). Added after the contract was confirmed: the owner chose on 2026-12-08 that such an order is refused, that the AI is given a word of its own for it, and that the owner is told nothing for the AI's order; a typed word in that state tells the owner `tooFarAway` (W3) and changes nothing. (Proposed; the word's name; its place here, before `refused_not_arrived`, which is then only for a companion that has not yet had a body; that the typed word raises no version and keeps a waiting request; and that the line is told as the typed word's answer each time it is typed, from the first tick the body is away: it does not wait for W3's 10 seconds, and does not count as or stop the line W3 tells once after them) | The Epic 0 design, decision 37 |
| `refused_not_arrived` | The companion has no body yet (it waits for ground) | `CompanionCommand`, `Arrival` |

An order to a companion that is dead in its 5-second return passes these checks, as a typed command does: its body is not null. What follows is as N4 proposes.

Then the word's own outcomes, which are the typed command's. The lines are today's, in `TriageLines`, `CompanionOrders` and `Workload`.

| Word | Outcome | When | Owner told today |
|---|---|---|---|
| `follow`, `hold` | `done` | Once the checks pass, but for the case below: the order is set | Nothing, unless an effect below says something |
| | `starts_after_unit` | A crop is harvested and its seed not yet planted back (#60): the order is set once it is, or earlier if that work ends. Proposed, added after the contract was confirmed | "Ranger will finish <what> first, then follow.", or "hold". What the order does to the jobs is told when it is set; the outcome carries no effects |
| `gather` | `started` | Started at once | "Ranger will gather <N> logs from trees within 16 blocks of you. ..." or "Ranger will harvest <N> ripe plants within 16 blocks of you. ..."; for a count of one, "1 log" and "1 ripe plant" |
| | `starts_after_unit` | Starts when the unit in hand is done; given after a `follow` or `hold` that waits for a seed, it is weighed again in its turn once the seed is back. Were the backlog then full, the owner alone is told | "Ranger will finish <what> first, then <name>.", then the started line |
| | `refused_backlog_full` | No room on the backlog for the job in hand and the errand waiting, whichever there are | "Ranger already has 8 jobs waiting, so it will not take on another. ..." |
| `resume` | `resumed` | The oldest waiting job within 16 blocks of the owner is taken up | "Ranger is back to <doing>." |
| | `starts_after_unit` | Given after a `follow` or `hold` that waits for a seed (#60): it takes its turn once the seed is back. Proposed, added after the contract was confirmed | "Ranger will finish <what> first, then go back to their waiting jobs." |
| | `nothing_waiting` | No job is set aside | "Nothing waits: Ranger has no jobs set aside." |
| | `busy` | An errand is in hand; waiting jobs come after it | "Ranger is busy <doing>. It goes back to its waiting jobs when that is done." |
| | `waiting_out_of_range` | Every waiting job is more than 16 blocks from the owner; it takes them up as the owner comes near | One line per such job: "Ranger has <doing> waiting <N> blocks to the <way> of you, at <what>. ..." |
| `NO_CHANGE` | `no_change` | Always, once the checks pass | For a `request` event: "Ranger heard you and carries on as before." (N14), also given in `said_to_owner`. For any other event: nothing. A `NO_CHANGE` that fails a check is a refusal and says nothing |

The effects, each with its line:

| Effect | When | Owner told today |
|---|---|---|
| `job_set_aside` | The job in hand goes on the backlog (a `follow`, `hold` or `gather`) | "Ranger has put <doing> aside<state>. /companion resume sends it back, /companion drop forgets it." |
| `job_stopped` | The job in hand ends for good, the backlog being full (a `follow` or `hold`) | "Ranger already has 8 jobs waiting, so it has stopped <doing> for good..." |
| `waiting_errand_set_aside` | An errand that waited for the unit in hand goes on the backlog, never started | "Ranger has put <doing> aside... It goes back to it afterwards." |
| `waiting_errand_dropped` | The same, the backlog being full (a `follow` or `hold`) | "Ranger already has 8 jobs waiting, so it will not take on another. /companion backlog lists them, /companion drop forgets them." |
| `told_out_of_range` | A `resume` names a waiting job too far away, beside the one it took up | The out-of-range line, once per job |

Every case of today's code is one outcome with its effects: a `follow` with both a job in hand and an errand waiting is `done` with two effects (the job first, then the errand: `Workload.obey`), unless it waits for a seed (`starts_after_unit`, no effects); a `gather` that pushes a waiting errand to the backlog is `started` or `starts_after_unit` with `waiting_errand_set_aside`; with the backlog full it is `refused_backlog_full` and nothing moves (`Workload.takeOn` checks the room first), but for a `gather` given after an order that waits for a seed, whose room is checked in its turn.

Proposed, added after the contract was confirmed, as S0.2.2 built it: the lines the tables above cut short read in full, as the game said them before the loop was built. The typed command's usage line for `gather`: "/companion gather <wood|crops> [count]: a count from 1 to 256, 8 if you give none." Started, for wood: "Ranger will gather <N> logs from trees within 16 blocks of you. It takes only a tree it can take whole, and replants it. /companion follow brings it back to you and sets the job aside until /companion resume." Started, for crops: "Ranger will harvest <N> ripe plants within 16 blocks of you. It plants each one again. /companion follow brings it back to you and sets the job aside until /companion resume." The usage line for a request with no words (N9): "/companion ask <words>".

A `gather` the companion cannot carry out (no tree in reach, its pack full, the owner too far) is not refused when it is given: like the typed command, it starts and then stops, and the stop comes to the AI as a `goal_finished` event with its `reason_code` (`GatherStop`, `GatherWood`, `HarvestCrops`).

## 4. Attached and gone

Criterion 4: "How the game knows an AI is attached, and that it has gone, with the time limit in seconds, held in settings."

- **Attached** from the first `wait_for_event` call the endpoint receives. An `initialize` alone does not attach: an app connects its tool servers when it starts, whether or not a loop runs.
- **Gone** when either: the AI calls `stop`; or no `wait_for_event` call is open and none has arrived for `ai-loop.gone-after-seconds` (as N3 proposes: 120). A loop that waits 45 seconds, decides in seconds and waits again is never without a call for that long; an app that was closed is. Proposed, added after the contract was confirmed: the time is counted from the arrival of the last wait call. A wait call still open when `stop` comes is left alone and answers as any wait call does; only a wait call that arrives after "gone" attaches the AI again. `stop` from an AI that is gone or never attached answers the same and tells the owner nothing.
- Going away is reported to the owner once, each time (open point f2), in the owner's words (W2 in section 11).
- **Leaving (N15; the owner, 2026-12-25: "1, for up to 200sec then 2", and 2026-12-26: "At the last contact (Recommended)"; built, Tested headless).** The AI app closed mid-play is the one case in which a gone AI's companion does not keep the last order for good. The contract's own "gone" by silence (`no_call`) is the condition that the app is closed, and `ai-loop.leave-after-seconds` (200) since the app was last heard from is the time; both must hold, the time counted on a monotonic clock so a jump of the wall clock cannot make a companion leave early (the "gone" time still reads the game's clock), so at the defaults the "gone" line comes at 120 and the companion leaves at 200, 80 seconds later. The app is heard from at the arrival of every message the endpoint reads (an `initialize`, a `ping`, `tools/list`, any tool call, a call that fails, a notification), not only a wait call; a message that is refused before it is read (wrong origin, host, path or method, too large, or not JSON) is not contact. A new contact moves the 200 seconds on from itself; a wait call after "gone" attaches the AI again and ends the count, which starts afresh at the next "gone". A `stop` is a deliberate call, not a closed app: after it the companion keeps the last order (N10) as before; if the app calls again after a `stop` and then falls silent, the count applies as above. Only the companion the AI drove as it went gone leaves, and only that companion: a companion made after (a fresh one) and one no AI ever drove never do. The owner is told W5 once, then the companion is taken out in the one way the game already has, the owner's leave (`CompanionSession.left`, with the pack and request screens closed first, since no quit has closed them): its job in hand is ended early with the line it gives today, its bed is given back, and the place it stood is kept as at a quit. The decision log shows `gone`, then `companion_ended` with `why` `left`. Once the companion has left nothing more happens by itself; the owner's `/companion fresh` makes a new one. Not built on the NeoForge side.
- While gone, the companion keeps their last order and their game-side behaviour (the design's decision 4, ruled by the owner on 2026-12-06; `B-05`, `X-04`). Rows 6 and 13 raise nothing and row 14 goes to the owner in chat as today (open point f2).

## 5. The decision log

Criterion 5: "The decision log: its fields, place, line form and how long it is kept. ... where the server cannot know the provider or model, how they are recorded. How a line's tier is recorded, or which tiers cannot be counted from this log and why."

**Place and form.** One file a day, `decision-log/<yyyy-mm-dd>.jsonl` in the Paper plugin's data folder, one JSON object a line (JSON Lines). The server's own log keeps its `SPIKE|...` lines as today; the decision log is apart from it, so the S0.2.5 script reads one well-formed file.

**What is in it, and where it stays.** It holds the owner's player ID (the key of the companion), the owner's and the companion's positions in each snapshot, and the owner's request words. It is a local file on the server's machine, in the server folder, which is not in the repository; it is never committed. Files older than `ai-loop.log-days` days (proposed 30) are deleted when the server starts; 0 keeps every file. At about 30 requests an hour a day of play is well under a megabyte.

**Lines.** Every line has `t` (UTC, ISO 8601 with milliseconds), `line` (its kind), `companion` (the owner's player ID) and `tier`.

| `line` | When | Its other fields | `tier` |
|---|---|---|---|
| `companion_made` | A companion is made: its owner joined, or `/companion fresh`. Proposed, added after the contract was confirmed: or a new companion took the place of one that could not recover | `why`: `joined` or `fresh`. Proposed, added after the contract was confirmed: or `replaced` | 0 |
| `companion_ended` | A companion ends: its owner left, `/companion fresh` replaced it, or the server stopped. Proposed, added after the contract was confirmed: or a new companion took its place because it could not recover | `why`: `left`, `fresh` or `server_stop`. Proposed, added after the contract was confirmed: or `replaced` | 0 |
| `client_connected` | The app sends `initialize` (it connects or reconnects its tool server) | `client` (the app's name and version, from `initialize`) | 0 |
| `attached` | Section 4 | `client` (the last connected) | `ai` |
| `gone` | Section 4 | `why`: `stop` or `no_call` | `ai` |
| `wait_replaced` | A wait call takes an open one's place (section 6) | None | 0 |
| `event_made` | An event is queued. Proposed: or dropped as it arrives (section 6, "When full"); its `event_dropped` line follows | `event_id`, `kind`, `version`, `snapshot` (the whole snapshot: this line is the snapshot reference the AI decision design asks for), the kind's fields | `owner` for a `request` (the owner asked); 1 for `goal_finished`, `timer` and `no_row_matches` (a row of the table decided to escalate; row 14 is the table's own last row) |
| `event_sent` | A wait call returns an event | `event_id`, and the `version` and `snapshot` as delivered: the ones the AI decided on, which differ from `event_made`'s when section 6 gave the event a fresh snapshot (then also `refreshed: true`) | `ai` |
| `event_dropped` | Section 6, N7 or N11 drops it | `event_id`, `why` | 0 |
| `order_received` | `give_order` is answered | `event_id`, `word`, `kind`, `count`, `outcome`, `effects`, `version` (after), `model` (as the AI gave it, or `unknown`) | `ai` |
| `server_busy` | A `give_order` or `get_status` call got no answer from the main server thread within 2 seconds (section 6). Proposed: or a wait call's timer ran out with its event's fresh snapshot not taken | `tool`, and for `give_order` the `event_id` and `word`; for `wait_for_event` the `event_id` | 0 |
| `order_typed` | The owner types a word that raises the version (section 6) | `word`, the arguments, `outcome`, `version` (after) | `owner` |
| `table_row` | A row of the E-06 table, as `core` holds it after S0.2.3, decides a condition without asking anyone | `row`, `decision` | The row's tier in the table |

The rows that write `table_row` lines are the ones S0.2.3 makes data in `core`: rows 2 and 3 (issues #38 and #39) and the triage of row 1. Rows 4, 5 and 7 stay code beside the table today and write no line until a story makes them rows. Proposed, added after the contract was confirmed, and replacing the sentence before for rows 4 and 5: rows 1 to 6 are now rows of one table in `core`, with rows 3a and 5a (the design's decision 29); only row 7 stays code beside it. Which rows write a `table_row` line is named with S0.2.5 (its criterion 9), since the table is asked on every tick the owner is far and a line a tick would flood the log.

**Provider and model.** The server cannot see which model answered. The provider is the client the app names in its `initialize` (for Claude Code, `claude-code` and its version), on the `client_connected` and `attached` lines. The model is what the AI gives in `give_order`'s `model` field, recorded as given and called self-reported; with none it is `unknown`. Proposed, added after the contract was confirmed: a `model` longer than 64 characters is cut at 64 and recorded so, one that is not a string counts as not given, and neither refuses the order (it is not a `refused_bad_argument`); the tool's input schema sets no longest length for it, so an app does not refuse the call itself.

**Tiers.** Tier 0 (game code) is counted from the six kinds of line of game code: `companion_made`, `companion_ended`, `client_connected`, `wait_replaced`, `event_dropped` and `server_busy` (section 10, "The share by tier"); tier 1 (the table) from `table_row` and `event_made` lines; the owner's own orders and requests from the `owner` lines. The AI's decisions are `tier: ai`: the log cannot tell tier 2 (the sub-agent on the cheaper model) from tier 3 (a capable model), because the server sees neither which model answered nor whether the sub-agent asked its session. That split is counted from the app's side, or not in Epic 0.

**Text written by players in the log.** Only the owner's `words` of a `request`, in its `event_made` line (S0.2.5, criterion 4). No secret is in the log: decision 6 creates none.

**As built (design detail, Proposed).** Story S0.2.5 fixed the log's form where the table above leaves it open:

- **`table_row` lines.** A line's `row` is the row's number as text (`"1"`, `"2"`, `"4"`, `"14"`), so that a row such as 3a could be named. Its `decision` holds, for row 1, the triage table's answer in lower case (`obey_now`, `obey_now_shelving_job`, `start_now`, `start_now_shelving_job`, `finish_unit_then_start`, `obey_after_step`, `ask_owner`); for row 2, `set_job_aside`; for row 4, `start_next`; for row 14 with no AI driving the companion, for an order word the tables cannot weigh, `ask_owner`. Those rows write one line each time they decide. Row 3 writes none: the job is stopped by the gathering errand's own stop for a far owner, which stops it whatever the table answers, so a line would claim a decision the table did not make. Rows 5 and 5a write none: they are carried out on the idle ticks that follow an errand's end, which measure again where the owner and the waiting jobs are, so what the companion does can differ from the answer the table gave. Row 3a, asked on every tick the owner is far, writes none. Rows 6, 13 and 14 with an AI driving the companion write none: their decision is the `event_made` line, of tier 1; with none, rows 6 and 13 do nothing. Row 14 with no AI for any other event asks nobody and writes no `table_row` line: in Epic 0 that case does not arise in play (section 2), and the server's own log line is still written. Row 7 and the rows not yet in the table write none.
- **`event_dropped`'s `why`.** One word for each rule that drops an event (section 6): `queue_full` ("When full"), `ai_order` (an order from the AI raised the version, N5), `typed_order` (an order the owner typed, N11, and N5 for a goal-finished or timer), `ai_gone` (N7), `companion_ended` (the companion ended, or was replaced under the same owner).
- **`order_typed`.** Written when an order the owner gave in the game, typed or chosen on the request screen, raised the version, and only then. It carries the word, then the word's arguments as the game checked them (`gather`: `kind` and `count`, the default filled in; `craft` and `smelt`: `item` and `count`, with no `count` for a smelt of all the pack holds), then `outcome` and `version` (after). The outcome is section 3's code; `come` and `drop`, which section 3 gives none, are `done`.
- **`client`.** The `name` and `version` of the `initialize` call's `clientInfo`, as the app sent them, each `null` if not sent as text. An `attached` line with no app connected in this server run has `client` `null`.
- **`companion`.** `null` on a line about no single companion: a `client_connected`, `attached` or `wait_replaced` with no candidate or more than one, a `gone` that drove none, an `order_received` refused for no companion or more than one.
- **`tier`.** The number `0` or `1`, or the text `ai` or `owner`. Every `table_row` line is tier 1, the table's.
- **Order.** A companion's `companion_ended` line comes before the `event_dropped` lines of the events its end dropped; the same for `gone` and an order and the events they drop. An event dropped as it arrives has its `event_made` line first.
- **Text the AI or the app sent** (`event_id`, `word` and `kind` as given, a `count` that is not a number, the client's `name` and `version`) is cut at 64 characters, as `model` is; a value that is not text is written as it was sent.
- **A merged timer.** A `timer` merged into one already queued (section 6, "Merging") writes no line, though it starts the interval again: the log's `timer` lines are the timers queued or dropped, not every timer the table made.
- **Keeping.** "Older than N days": a day file dated D is deleted when D is before the loop's start date (UTC) minus N days; so with 30, the file of 30 days ago is kept and the file of 31 days ago goes. Only files named `yyyy-mm-dd.jsonl` with a real date are touched.

## 6. The event queue, versions and threads

Criterion 6: "The event queue: the order events are delivered in; its longest length and what happens when it is full; whether events of one kind are merged; whether an event is delivered once or until it is answered; what a second wait call gets while one is open; what a wait call gets when no companion exists yet; what happens to an event still queued when an order raises the companion's version (S0.2.2, criterion 5): dropped, given a fresh snapshot, or delivered as it is."

**Versions.** Each companion has a version, starting at 0 when it is made. It rises by 1 with every order applied to the companion, from the AI or typed. The typed words that raise it are the ones that change what the companion does: `follow`, `hold`, `gather`, `craft`, `smelt`, `resume`, `drop` and `come`. The others do not: `backlog` (it only tells), `pack`, `trade`, `kit`, `pose`, `skin`, `swing`, `hunger`, `mob` and `help`. `NO_CHANGE` and a refused order do not raise it. An event carries the version current when it was made.

Proposed, added after the contract was confirmed, as S0.2.2 built it, and qualifying the paragraph above, where "applied" is to be read as taken on: the version rises when an order is taken on, by one rule for a typed word and the AI's order: it rises for the outcomes `done`, `started`, `starts_after_unit`, `resumed`, `busy` and `waiting_out_of_range` (the last two put a resume in force for later), and not for `no_change`, `nothing_waiting`, `refused_backlog_full` or any other refusal. Of the typed words the AI does not have: `come` raises it only when the companion was brought, so not with no ground beside the owner and not while its body is dead; `drop` only when a waiting job was forgotten; `craft` and `smelt` when taken on. An order the owner gives through the request screen counts as the typed word it stands for. `fresh` and `ask` do not raise it. So a waiting request is dropped (N11) only by an owner's order that took effect.

**Events belong to one companion.** An `event_id` names the companion it was made for, so an order for an event of an earlier companion (one that ended, or one replaced by `/companion fresh`; Proposed, added after the contract was confirmed: or one replaced because it could not recover) is `refused_unknown_event`, even though the new companion's version starts again at 0. When a companion ends, its queued events are dropped (`event_dropped` lines), a `no_row_matches` included, since what it asked about ended with the companion; an open wait call answers `session_ended`.

| Question | The contract's answer | Why |
|---|---|---|
| Order of delivery | First in, first out, by `made_at` | One companion, few events: at a request every 2 to 3 minutes the queue rarely holds more than one |
| Longest length | 16 events (`ai-loop.queue-length`) | Far above what an hour's play makes |
| When full | A `no_row_matches` event is never dropped (E-06 row 14: escalated, never dropped); if the queue holds nothing else, it is queued beyond the limit. A `request` goes only when nothing but requests and `no_row_matches` events is left: a new `goal_finished` or `timer` arriving at such a queue is dropped, and a new `request` or `no_row_matches` arriving at it drops the oldest request. Otherwise the oldest queued `goal_finished` or `timer` is dropped. Each drop is an `event_dropped` line. Proposed: a `request` arriving at a full queue that holds only `no_row_matches` events is queued beyond the limit, as a `no_row_matches` is, so the owner's request is not lost to events the owner did not ask for. At most one request is ever beyond the limit: the next request to arrive drops the oldest request, by the rule above. Proposed as well: an event dropped as it arrives still has its `event_made` line, before its `event_dropped` line (section 5), so every request typed with an AI attached can be counted and a break of the hour (open point h2) shows in the log | Row 14 must reach someone; a lost request is a break of the hour (open point h2); a goal-finished or timer event is made again by the game |
| Merging | `timer` events merge: at most one is queued. `request`, `goal_finished` and `no_row_matches` are never merged. Proposed: the timer already queued stays, with its `made_at` | A second timer says nothing new |
| Delivered once or until answered | Once: a wait call that returns an event takes it off the queue. An event the AI does not answer is not sent again | The game cannot tell a slow answer from no answer; an unanswered request shows as a break in the log |
| A second wait call while one is open | The open call answers at once `{"replaced": true}`, with a `wait_replaced` line; the new one waits | An app that lost a call's connection can call again without waiting for the old call's timer |
| A wait call when no companion exists | It waits the full timer for a companion and an event, then answers `nothing_yet` with `"companion": "none"` | No fast loop of empty calls |
| An event still queued when an order raises the version | After an order from the AI: a queued `request` or `no_row_matches` is given the current version and a fresh snapshot when it is delivered (its `made_at` stays, so the 2-minute clock of open point h2 is not reset); a queued `goal_finished` or `timer` is dropped, as N5 proposes. After an order the owner typed: a queued `request` as N11 proposes; a queued `no_row_matches` is refreshed as above, never dropped. Proposed: after a typed order a queued `goal_finished` or `timer` is dropped as well; N5 says "an order", and its reason holds for both | An order answered for an old version is refused as stale (`E-05`), so a request delivered as it was would be lost |
| Events queued when the AI goes away | As N7 proposes. A `no_row_matches` among them is not dropped: it goes to the owner in chat, as row 14 does when no AI is attached (open point f2) | Row 14 is escalated, never dropped |

A request typed while no AI is attached is handled as open point a2 says (the design's decision 7): the owner gets one line and the request is not kept; no event is queued. Proposed, added after the contract was confirmed, as S0.2.2 built it: a request that cannot be raised (its companion ended in that instant, or no snapshot could be taken) is handled the same way, and so is a request from a player whose companion the calls do not act on (the design's decision 28). "Attached" belongs to the endpoint, not to a companion: it is set by the first wait call the endpoint receives.

**Threads (`G-08`).** The HTTP listener's calls run on threads of their own; nothing of the game is touched there. Events are made on the main server thread, by the game, and put into a queue that is safe across threads; a wait call blocks on that queue with the wait timer as its limit. `give_order` and `get_status` hand their work to the main server thread through the scheduler's `callSyncMethod` (public API, `BukkitScheduler`), which returns a future: the order is applied and the snapshot is taken there, and the call waits for the result with a limit of 2 seconds, after which it answers `{"refused": "server_busy"}` and applies nothing. A `server_busy` answer is not an order received for that event (open point d counts orders received), so it does not use up the event's one order: the AI may send the same order for that event again. Each such answer writes a `server_busy` line in the decision log, so a slow server shows in the measures. Proposed, added after the contract was confirmed: the fresh snapshot the table above gives a queued `request` or `no_row_matches` after a version rise is taken on the main server thread the same way, each try with the same limit; every other event is delivered with the snapshot it was made with, and no hand-off. A try that does not come in time is made again while the wait call's timer runs, and the event stays first in the queue with its `made_at`. Only when the timer runs out with no snapshot does the wait call answer `{"refused": "server_busy"}`, held until then as the `more_than_one_companion` answer is, so a busy server gives the AI no fast loop; the next wait call tries again. One `server_busy` line is written for that answer, naming the tool `wait_for_event` and the `event_id`. A wait call is not tied to the event it is trying: each try takes whichever event is first in the queue at that moment. So the full-queue rule of the table above applies to the first event as to any other; if it drops the request a try was made for, with its `event_dropped` line as for any drop, the call goes on with the event that is then first, and no answer of its own is needed. A wait call can so take its timer and 2 seconds more: 47 at the default, under the app's 90 (section 8). No try is started once the timer has run out, so a wait call that reaches its timer with such an event first in the queue answers `server_busy` without one. An order the main server thread has already begun when the 2 seconds run out is waited for and answered with its real outcome, however long that takes, so `server_busy` always means that nothing was applied. Proposed, added after the contract was confirmed, as S0.2.2 built it: an order that reaches the entry point off the main server thread is a fault in the hand-off, not an outcome: it is refused there, the AI gets a protocol error, and the event's one order is not used up.

## 7. The transport, and the trial

Criterion 7: "The transport: the protocol between the app and the game; whether a bridge process is part of the proof (`T-03`); the address, port and where they are set; which loopback addresses are bound; the MCP server and plugin names as the app's allow rule needs them. Tried hands-on before the rest of the contract is written: whether Claude Code accepts a plain `http://` tool server on a loopback address when a user, a project file or a plugin adds it (F0.1, finding 2b, with its checklist); a refusal changes the answer on the bridge. Also: how the `Origin` header is validated, which the MCP specification requires of a Streamable HTTP server (F0.1, finding 3); whether the protocol layer is the official MCP Java SDK or a small server of our own (F0.1, section 2, criterion 2). If the contract finds the loopback endpoint needs a token, it stops and asks: no secret is created in Epic 0 (section 3)."

### The trial (done first)

Run on 2026-12-07 with Claude Code 2.1.335, the command-line client in headless runs, on Windows 11, against the throwaway server in [`spikes/loop-trial/`](../spikes/loop-trial/README.md), whose README gives the steps. The app's own model calls were made on its cheapest tier. Nothing in the trial used a secret, token or key.

| # | What was tried | Address | Result |
|---|---|---|---|
| 1 | Added by the user: `claude mcp add --transport http`, in the local scope (this user, this folder) | `http://127.0.0.1:25610/mcp` | Connected; a tool call answered |
| 2 | Same | `http://localhost:25610/mcp` | Connected; a tool call answered |
| 3 | Same | `http://[::1]:25611/mcp` (a server bound to the IPv6 loopback) | Connected; a tool call answered |
| 4 | Added by a project's `.mcp.json`, approved by `enabledMcpjsonServers` in the project's settings | `http://127.0.0.1:25610/mcp` | Connected. With only the project's allow rule, the call was refused for want of permission: a project's allow rules apply only after the workspace trust dialog is accepted, which a headless run in a new folder never shows (as the permissions page says). With the tool allowed for the run, the call answered |
| 5 | Added by a plugin's `.mcp.json`, loaded for one run with `--plugin-dir` | `http://127.0.0.1:25610/mcp` | Connected; a tool call answered. `claude plugin validate` gave no warning on the address |
| 6 | Added by a plugin whose URL takes the port from `${user_config.port}`, with a default | `http://127.0.0.1:${user_config.port}/mcp` | Connected on the default; a tool call answered. The user settings file was not written |
| 7 | Client runtime `v1` (`MCP_SDK_GENERATION=v1`) | Way 4 | Connected; a tool call answered; protocol `2025-11-25` |
| 8 | Client runtime `v2` (the default) | Way 4 | First asked `server/discover` on protocol `2026-07-28`; the trial server answered "method not found", and the client went on with `initialize` on `2025-11-25`; a tool call answered |
| 9 | A server that is not running | A port nothing listens on | Shown as `failed` at the start of the run; the run went on without it |
| 10 | Time limits, in a project's entry and in a plugin's entry | Ways 4 and 5 | Section 8 |

What the app sent, from the trial server's request log (59 requests in ways 1 to 9): a `GET` asking for an event stream, which the server refused with 405 and the app accepted; `POST` requests for `initialize`, `notifications/initialized`, `tools/list` and `tools/call`; the header `MCP-Protocol-Version`; a `User-Agent` naming `claude-code` and its version. **No request carried an `Origin` header**, in any way or runtime tried. The request log is not in the repository: it was a local trial file, and the trial can be run again from the README to make it anew.

The trial server checks `Origin` (it refuses a foreign one with 403, which was tried by hand) but not `Host`, and no request from the app exercised either check, since none carried an `Origin`.

What the trial added to the app's configuration, and removed: the three servers of ways 1 to 3, added in the local scope and removed with `claude mcp remove` at the end; the app keeps a record for each folder it was configured in, and the one for that trial folder is left with no server in it. Ways 4 to 10 used files in trial folders and plugins loaded for one run, so nothing was installed and the user's settings file was not changed (checked after the trial: no entry of the trial in it). The trial servers were stopped.

Not tried: the user scope and the project scope of `claude mcp add` (only the local scope was); an installed plugin (plugins were loaded for one run); an interactive session (every run was headless); the Agent SDK; a bearer header over plain http (decision 6: no token in Epic 0); a server restarted while a session holds it, and the client's three retries on a first connection (the server's log cannot see a connection that never reached it).

**Result: Claude Code 2.1.335 accepted a plain `http://` tool server on a loopback address in each of the ways tried (the local scope of the user way, a project file, a plugin loaded for one run; all headless), on both of its client runtimes. No token is needed.** F0.1's finding 2b, which left this open, is settled for what was tried; the managed-settings rule it quoted (a managed entry must be `https`) does not apply, because the plugin and the user's settings are not managed settings. S0.2.7's hour is the first interactive use, and it shows the rest.

### The transport

| Question | The contract's answer | Why |
|---|---|---|
| Protocol | MCP over the Streamable HTTP transport, served by the game itself | Requirements `AI-03`; the trial |
| A bridge process (`T-03`) | **None in the proof.** The app calls the game's endpoint directly | The trial: the app takes the plain loopback server as it is; a bridge would only carry the same calls. `T-03` stays a requirement for servers that are not on the owner's machine, which Epic 0 does not have (decision 6) |
| Address | `127.0.0.1` only. Not `::1`, not `0.0.0.0`, and the URL names `127.0.0.1`, not `localhost` | The MCP specification asks a local server to bind to `127.0.0.1` (F0.1, finding 3). `localhost` can resolve to `::1` first on some machines, where nothing would listen |
| Port | `ai-loop.port`, proposed **25580**; the Claude Code plugin takes it from `${user_config.port}` with the same default | Apart from the game's default port (25565), the test and check servers' (25598) and the NeoForge spike's (25599). The trial: a plugin's user configuration reaches the URL without writing the user's settings |
| Path | `/mcp` | The MCP specification's examples |
| Where settings are kept | The Paper plugin's `config.yml` in its data folder, under the key `ai-loop`. The game reads no configuration file today (only system properties), so this is new. The keys are named once, in a settings record in `core` (plain Java); the Paper adapter reads the file and fills the record | Paper's own plugin configuration (Adopt). PT-11: costs live in settings |
| MCP server name | `hallonia` | One name for the server in every package (`AI-10`); N1 |
| Claude Code plugin name | `hallonia`, as N1 proposes | The allow rule needs it |
| The allow rule | `mcp__plugin_hallonia_hallonia__*`, once, in the owner's user settings (or a project's settings, which apply only after the workspace trust dialog) | The permissions page's rule form for a plugin's server (F0.1, finding 1); the trial's way 4 |
| `Origin` | A request with no `Origin` is accepted (an app, not a browser page). A request whose `Origin` host is `127.0.0.1`, `localhost` or `[::1]` is accepted. Any other `Origin` is refused with 403 and no body. Proposed: the scheme and the port of the `Origin` are not looked at | The MCP specification: a server must validate `Origin` and answer an invalid one with 403 (F0.1, finding 3). The trial: Claude Code sends none |
| `Host` | A request whose `Host` is not `127.0.0.1:<port>` or `localhost:<port>` is refused with 403. Proposed: so is a request with no `Host` | The reason the specification gives for checking `Origin` is DNS rebinding; a `Host` check closes the same door for a request with no `Origin` |
| Request size | A request body over 64 KiB is refused with 413 and not read. Proposed, known limits in Epic 0, the first an exception to "not read": the size is known before reading only when the request gives its length, so a body sent in chunks is read up to the limit and then refused. There is no read timeout, and the listener has 8 threads, so a process on the same machine can hold them and keep the AI's calls waiting. That machine is trusted in Epic 0 (the next row); revisit with authentication, in Epics 2 and 3 | The largest call (`give_order`) is under 1 KiB |
| Authentication | **None in Epic 0.** The endpoint answers the same machine only, and decision 6 creates no secret | The MCP specification says a server should authenticate every connection; decision 6 sets that aside for Epic 0. Revisit in Epics 2 and 3, or as soon as the endpoint must answer a caller off this machine ([decision record 7](decisions/0007-ai-endpoint-loopback-no-token-for-epic-0.md)) |
| Protocol revision | The server answers `initialize` on `2025-11-25` and answers `server/discover` (revision `2026-07-28`) with "method not found". Proposed: the `MCP-Protocol-Version` header of later requests is not checked, and arguments sent to a tool that takes none are ignored | The trial: both client runtimes go on with `2025-11-25` |
| A `GET` for an event stream | Refused with 405. Proposed: so is every method but `POST`; a path other than `/mcp` is refused with 404 | The transport allows it; the trial: the app accepts it |
| The protocol layer | A small server of our own, not the official MCP Java SDK, for Epic 0, as N13 proposes and [decision record 6](decisions/0006-own-mcp-server-for-epic-0.md) records | Decision record 6 |
| Where the protocol code lives | The protocol logic (JSON-RPC dispatch, the five methods, the `Origin`, `Host` and size rules, the tool answers) is game-free and lives in `core`, on plain Java maps and lists, with no dependency, so decision record 1 holds. The HTTP listener and the JSON text (parsing and writing) live in the Paper adapter | Decision record 1: `core` has nothing on its classpath |
| The HTTP listener | The JDK's `com.sun.net.httpserver` (module `jdk.httpserver`) | Present in the Java 25 runtime the test server uses (Temurin 25.0.5.1, `java --list-modules`, 2026-12-07: Verified). Whether every runtime an owner may use carries it is Not verified; S0.2.1 checks it first |
| The JSON library | Gson | The Paper API's published dependencies include `com.google.code.gson:gson:2.14.0` in its API scope, so a plugin compiled against the API has it (the API's Gradle module file, 26.3 build 273, read 2026-12-07: Verified) |

## 8. Timeouts

Criterion 8: "The timeouts: the settings key of the wait timer, and for each app the name and value of its tool-timeout setting, with the app's other limits the wait call must stay under for the transport chosen (F0.1, findings 4a and 4b)."

| Setting or limit | Value | Source |
|---|---|---|
| The wait timer | `ai-loop.wait-seconds`, **45** (open point j; the design's decision 7). Never more than 45: the app's tool timeout is fixed at 90 seconds and must stay at least twice the wait, or a late answer is lost with its event. A larger value is not accepted (the design, S0.2.1, criterion 7) | This contract |
| Claude Code: the server's tool timeout | `"timeout": 90000` (milliseconds) on the `hallonia` entry of the plugin's `.mcp.json` | Open point j: 90 seconds or more. The MCP page: a per-server `timeout` is a hard limit per call. The trial below |
| Claude Code: the per-request timer on an HTTP server | The greatest of 60 seconds, the tool timeout and `MCP_TIMEOUT`, so 90 seconds with the setting above | [The MCP page](https://code.claude.com/docs/en/mcp.md), "Time limits on MCP tool calls", read 2026-12-07 (Verified), and the trial below |
| Claude Code: the idle window on an HTTP server | 5 minutes with no response and no progress | Same page. 45 seconds is under it |
| Claude Code: a main-conversation call past 2 minutes | Moves to a background task | Same page. 45 seconds is under it |
| Codex: `tool_timeout_sec` | **90**, set in its configuration for the `hallonia` server; its documented default is 60 | F0.1, finding 4b (F0.3 uses it) |
| The nudge interval of open point e | `ai-loop.nudge-minutes`, **5**, starting at attach, again at each delivered event and again when a timer is made; not started again while the calls act on no single companion (section 2, the `timer` row) | Open point e (the design's decision 7) |
| Gone after | `ai-loop.gone-after-seconds`, as N3 proposes | Section 4 |
| Leave after | `ai-loop.leave-after-seconds`, **200**, 60 to 600 (Proposed range; the 200 is the owner's) | Section 4, N15 |

Trial, way 10 (Claude Code 2.1.335, plain http, loopback):

| Call | Server entry | Result |
|---|---|---|
| Wait 45 seconds | A project's entry, no `timeout` | Answered: "nothing yet after 45 seconds" |
| Wait 70 seconds | A project's entry, no `timeout` | Error in the app: "The operation timed out." The server finished its 70 seconds and answered a call the app had already given up |
| Wait 70 seconds | A project's entry, `"timeout": 90000` | Answered: "nothing yet after 70 seconds" |
| Wait 70 seconds | A plugin's entry (loaded for one run), `"timeout": 90000` | Answered: "nothing yet after 70 seconds" |

So with no setting the app gives up at its 60-second per-request timer, and the per-server `timeout` raises it, as the MCP page says. The 45-second wait passes even with no setting; the `timeout` of 90 seconds is set anyway, as open point j says, so a slow answer near 45 seconds is not cut.

**A risk the timers leave.** If an app gives up on a wait call the server has already answered with a `request`, the event is off the queue (section 6, delivered once) and the request is lost: a break of the hour. The 45-second timer under the 90-second limit makes this rare; it is not ruled out, and a lost request shows in the log as an `event_sent` with no `order_received`.

## 9. The evaluation method

Criterion 9: "The evaluation method: the rubric (what scores right, partly right and wrong, a right word with a wrong argument included); who or what scores; whether the set is run through the loop or by direct calls."

**Run by direct calls, not through the loop.** Each of the set's requests (open point g: 20) is written as the `request` event the game would send: the words, and a snapshot written for the case. A stand-in endpoint with the same four tools hands the sub-agent the events one by one and records each `give_order` call; no game runs. The sub-agent file, its instructions and the model are the ones the loop uses (open point i). Proposed, added after the contract was confirmed: so are the tools' names, descriptions and input schemas, which the game's endpoint and the stand-in read from one file (the design's F0.2 limits). Reason: the same set gives the same inputs on every run and on every model, which a live game cannot.

**The rubric**, per request, against the order a person would expect (S0.2.6, criterion 1):

| Score | When |
|---|---|
| Right (1) | The expected word, and for `gather` the expected `kind`; a `count` within the range the set gives for the case (a request with no number expects the default) |
| Partly right (0.5) | The expected word with a wrong argument: `gather` with the wrong `kind`, or a `count` outside the case's range |
| Wrong (0) | Any other word, including `NO_CHANGE` where an order was expected and an order where `NO_CHANGE` was expected; no order; more than one order; a word outside the list |

**Who scores: a script**, because an order is a structured choice from a fixed list, not free text: the script compares fields by the rubric above. A case the owner thinks the rubric scores wrongly goes back to the set, not to the score.

**Runs.** The set runs 3 times on each model; the score is the mean, with the lowest and highest beside it, and the exact model names (S0.2.6, criterion 2).

## 10. The measures

Criterion 10: "The measures' definitions: 'hour of play', 'decision', 'unbroken session', 'restarting the loop', 'completed goal', 'Paper internals used'."

Each is read from the decision log (section 5) unless it says otherwise.

| Measure | Definition |
|---|---|
| Hour of play | Attached time while the owner's companion exists: from an `attached` line to the first `gone` or `companion_ended` line after it, summed and divided by 60 minutes |
| Decision | One `order_received` line, whatever its outcome, `NO_CHANGE` and refusals included |
| Unbroken session | A stretch of attached time with no break. A break is: a `request` with no `order_received` within 120 seconds of its `made_at` (open point h2), unless it was dropped by an order the owner typed (N11); a `gone` line; or a restart of the loop. The longest unbroken session is the longest such stretch |
| Restarting the loop | An `attached` line that follows a `gone` line for the same companion; or a `client_connected` line while attached (the app reconnected its tool server). A restart inside the app that reconnects nothing (a new sub-agent on the same connection) leaves no line: the owner notes restarts by hand during the hour (S0.2.7), and the hand record and the log are read together |
| Completed goal | As N12 proposes |
| Paper internals used | The number of places in the loop's code that use a class outside the public Paper API, or reflection. Counted by a script over the production source sets `spikes/body-paper/src/main/java` and `core/src/main/java`: imports of `net.minecraft`, `org.bukkit.craftbukkit` or `com.mojang`, and any use of `java.lang.reflect`. The headless check sources (`src/headless`) are not counted: they ship in the jar for the check run and use a reflection proxy over a public interface, which is test code. On `main` today the count over the two production sets is 0. Target 0 |

Tokens per completed goal (#21) uses the definition N12 settles, worked out from the app's session records, totals only (S0.2.5, criterion 3).

**As built (design detail, Proposed).** The measures script of S0.2.5 (`spikes/decision_log_measures.py`) reads the definitions above this way:

- **Hour of play,** "attached time while the companion exists". A stretch starts at an `attached` line that names a companion; after one that names none, or after `/companion fresh` or the owner leaving and joining again with no `gone` since, it starts again at the next `companion_made`. It ends at a `gone`; at a `companion_ended` for the companion it is for (any companion when it is for none), so `/companion fresh` ends it; and at a new run of the loop, at the latest time read before it. A stretch still open at the end of the files read ends at the latest time read.
- **A new run of the loop.** A server restarted on the same day writes to the same file and writes no line of its own when the loop starts, so a new run is told by these signs: a `companion_ended` with `server_stop`; an `attached` with no `gone` since the `attached` before it; a `companion_made` for a companion made with no `companion_ended` since (its end lost in a crash). An order after a new run is never paired with a request from before it. Every request is a record of its own: an `event_made` whose `event_id` was seen before opens a new one, and "a new run of the loop assumed at <file>:<line>" is printed; an `order_received` or a drop goes to the newest request with its id, in its run.
- **A break for a request** with no `order_received` within 120 seconds falls at the moment the 120 seconds run out, `made_at` plus 120 seconds; an order at exactly 120 seconds is within them. It is no break if within those 120 seconds an order the owner typed dropped it (`typed_order`; a later drop does not undo the break), or the AI went or the companion ended and dropped it (`ai_gone`, `companion_ended`; N7: the `gone` or the end is the break).
- **A time that goes back** is never silent and never in a number: each line whose `t` is earlier than the line before it, across files too, and each line whose UTC date is not its file's, is printed first, with file, line and size; a request time with a negative span and a stretch that ends before it starts are kept out of the counts and listed with file and line; the script then ends with exit status 3 (a bad line is 2).
- **The share by tier** is a share of lines: 1 from `table_row` and `event_made` lines; `ai` from `order_received` lines only; `owner` from `order_typed` and the `event_made` lines of tier `owner`. `0` from the lines of game code: `companion_made`, `companion_ended`, `client_connected`, `wait_replaced`, `event_dropped` and `server_busy` (section 5, "Lines"). One decision can appear at two tiers (a typed order the table weighs is a `table_row` line and an `order_typed` line).
- **Server busy answers** (section 6, "Threads") are the `server_busy` lines, counted in all and by `tool`. A `server_busy` line is not a decision and not a break.
- **A server stop's dropped events** stay with the run that ended: its `companion_ended` line with `server_stop` comes before the `event_dropped` lines its end made, and the next run begins after them. Two `companion_ended` lines with `server_stop` in a row start two runs; that changes no number.
- **A restart** is counted by whether an AI is attached, followed in the order of the lines, not by their times (two lines can carry the same millisecond): a `client_connected` while attached is one, inside a stretch of play or not. After a `companion_ended` with `server_stop`, the next `client_connected` is the new run's first connection, not a restart: the stop is already recorded. After a crash, with no end line, the reconnect is counted as a restart: it is the only sign of the crash in the log.
- **A completed goal** (N12) is a `goal_finished` with `count_reached` whose `errand` is `gather wood` or `gather crops`. A craft and a smelt end with `count_reached` too and are not counted; a `count_reached` goal of an errand the script does not know is printed with its place and not counted.
- **An `order_received` whose `event_id` is not text** is a decision that answers no request. An `event_made` with such an id, or a line whose `companion`, `kind`, `tool` or `errand` is not text where text is read, or a line that is not UTF-8, or a time that cannot be turned to UTC, stops the script with its file and line and exit status 2, as any line it cannot read does.
- **A run of the headless checks** has each loop, and each decision log a check opens, write to a record folder of its own (`CheckRecordFolders.fresh()`, under the plugin's data folder), so no two check loops share a day file and the script reads one check's folder as one loop's lines. The line form is unchanged. A played server still writes to the plugin's data folder.

## 11. New open points

Choices of behaviour a player or the owner would notice, met while writing the contract. Each was put to the owner with its proposed value, and the owner confirmed them all on 2026-12-06 (the Epic 0 design, decisions 19 and 20; N14 was added later and confirmed by decision 21). For N2 the confirmed value is option (b).

| # | Open point | Proposed value | Why it is open |
|---|---|---|---|
| N1 | The names the owner sees in Claude Code: the Claude Code plugin and its tool server (not the Paper plugin) | `hallonia` for both | The product name is still Open (requirements section 12, item 11); the Claude Code plugin's name shows in the owner's app |
| N2 | More than one player online, each with a companion | Two options. (a) Every call is refused with `more_than_one_companion` (a wait call after its timer), and the loop does nothing while a second player is on. (b) A setting `ai-loop.owner` names the owner whose companion the AI drives, by player name; it is kept in the Paper plugin's `config.yml` on the owner's server, a local file that is never committed; with it set, the other players' companions are not candidates, and with it unset, (a) applies | Criterion 1 says "never guessed"; the demo gives every player a companion |
| N3 | The time an AI may be silent before it counts as gone | 120 seconds | Open point f2 leaves the number to this contract |
| N4 | An order while the companion is dead, in its 5-second return | As the typed command does today, with the snapshot's `dead` state telling the AI. Read from the code: a dead body is not null, so the command's arrival check passes; `follow` and `hold` set the order; a `gather` starts an errand that runs after the return (the work done before death was already forgotten on its first dead tick). S0.2.2 checks this reading first | A player might expect a dead companion to refuse |
| N5 | A queued goal-finished or timer event when an order comes in between | Dropped (section 6) | The AI does not hear that a goal finished if a new order has already been given |
| N7 | Events still queued when the AI goes away | Dropped, each with its log line. A request is then neither kept nor lost by which side of the 120 seconds it fell on, as with a request typed while no AI is attached (open point a2: not kept). A queued `no_row_matches` is the exception: it goes to the owner in chat, as row 14 does with no AI attached, because row 14 is never dropped | Keeping them would have a request answered minutes later |
| N8 | Whether the owner is told when the AI's own order is refused (N14 is the one line the owner is told that a typed command would not tell them) | Not told, for every refusal of the AI's making: unknown event, second order, stale, unknown word, bad argument, no companion, more than one companion, not arrived. The AI is told, in the answer. The owner is told only what a typed command tells them when the order is carried out or triaged (open point c2). So the typed command's usage line and waiting line are not sent for the AI's order | Open point c covers only an unknown word; c2 covers outcomes, not refusals |
| N9 | `/companion ask` typed before the companion has arrived, or with no words | Before arrival: the owner gets the typed command's waiting line ("Ranger is waiting: there is no ground under you it can stand on.") and no event is raised. With no words: a usage line in the form the other commands use, and no event | Neither case raises a usable request |
| N10 | What the AI's `stop` does | Marks the AI gone; the companion stays and keeps their last order. It does not remove the companion: in Epic 0 the game starts and ends companions, not the AI. (The proposal's journey has `stop` remove the companion; that belongs to the epic that gives the AI a start tool) | The proposal and Epic 0 differ |
| N11 | A request waits in the queue and the owner then types an order themselves | The owner's typed order is the newer word (`E-05`): the waiting request is dropped with a log line, and it does not count as a break of the hour. An order from the AI does not drop a waiting request; that request is delivered with a fresh snapshot (section 6) | Which order is newer decides whether the request still stands |
| N12 | What counts as a completed goal | A `gather` that reached its count, read from the `goal_finished` event's `reason_code` (`count_reached`), not its English text. A `follow` or `hold` is not a goal | Tokens per completed goal (#21) depends on it |
| N13 | The protocol layer | A small server of our own, not the official MCP Java SDK, for Epic 0 only, as [decision record 6](decisions/0006-own-mcp-server-for-epic-0.md) sets out with its risks and revisit triggers | F0.1 proposed adopting the SDK, subject to this spike |
| N14 | The AI answers the owner's request with `NO_CHANGE`. Is the owner told? | Yes, one line from the game: "Ranger heard you and carries on as before." Added after the contract was confirmed; the owner confirmed it on 2026-12-06 (the Epic 0 design, decision 21) | Without it a request that changes nothing looks the same as one that was lost; a Minion cannot speak for itself |
| W1 | The line a2 sends when a request is typed with no AI attached | "No AI is attached to Ranger." | Open point a2 |
| W2 | The line f2 sends when an attached AI goes away | "Ranger's AI has gone. They keep their last order." The owner confirmed it on 2026-12-06 as "Ranger's AI has gone. It keeps its last order." (the Epic 0 design, decision 19), and on 2026-12-08 with they: "They/them (Recommended)" (decision 46) | Open point f2 |
| N15 | Whether and when a companion leaves because the AI app was closed | The owner's: "1, for up to 200sec then 2" (2026-12-25), counted "At the last contact (Recommended)" (2026-12-26). Section 4 gives the rule; the setting is `ai-loop.leave-after-seconds`. Decided by the coordinator on review: only silence leads to leaving, a `stop` does not. Proposed: that every message read is contact; that the range is 60 to 600 | Issue 420 |
| W5 | The line told as the companion leaves because the AI app stayed away (N15) | "Ranger is leaving: their AI has not come back." Proposed: the words are ours, in the form of W2 | Issue 420 |
| W3 | The lines around a companion's death and return (added after the contract was confirmed; the owner's words of 2026-12-07, the Epic 0 design's decisions 30 to 33, and 37) | The parts, with the owner's names and words as typed: `deathNotice` "$name is dead."; `resurrectTimer` "Resurrection at $location in $MM:SS"; `resurrectedStatus` "$name is resurrected now at $location."; `tooFarAway` "$name is too far away"; `monsterNearby` "$name cannot resurrect until monsters are gone"; `noValidLocation` "$name cannot manifest here". All are told in chat. Proposed: everything from here to the end of this cell, which is which part is told when. `/companion come` typed while the companion is dead and its countdown runs gives `deathNotice` and `resurrectTimer`, joined by a space; a return held by a monster within 10 blocks of the place, or for lack of ground there, tells the owner `monsterNearby` or `noValidLocation` once when the hold begins, and not again if a hold of that kind ends and begins again before the companion is back; `/companion come` during a hold gives `deathNotice` with the part of the hold then in force; a hold for lack of ground tells the line the game already told first, "$name is waiting: there is no ground it can stand on at $location.", and then `noValidLocation` (the owner chose both lines, decision 32); a home whose world is not loaded counts as lack of ground; `/companion come` in the tick of the death, before the countdown has begun, gives the whole countdown, 00:05; the return itself tells `resurrectedStatus` once; `tooFarAway` is told once each time the companion's body has been gone with an unloaded chunk (the snapshot's `unloaded` state) for 10 seconds without a break (the owner chose the 10 seconds, decision 33), counted as 200 of its ticks from the tick it finds its body gone; a body back before the 10 seconds are up, by its area loading again or by `/companion come`, is told nothing; what the game says on the tick the body goes (that it cannot keep up, and where it waits, when that applies) is still said on that tick; `/companion come` still fetches it from there as before; the return no longer waits for its owner to be alive (decision 31), and the other two conditions of the return stay, one try once a second while it waits, the monster question then the ground, the first try at once (known issue HAL-DEF-18); the line at the moment of death is unchanged; none of these is an order's line, so `/companion come` to a dead companion still brings nothing and raises no version (section 6); the one exception is that `tooFarAway` also answers a typed word while the companion's body is away (section 3, `refused_unloaded`; decision 37) | Decisions 30 to 33, and 37 |
| W4 | The lines when a full pack ends an errand (added after the contract was confirmed; the owner's words of 2026-12-07, the Epic 0 design's decision 34) | The owner's lines as typed: "My inventory is full. I cannot carry anymore. Take some things from me if I need to carry something else.", at most once in 30 minutes, and "Aren't you gonna get that?" for each further full-pack ending in that time. The errand's own stop line is told first, as before; the owner's line follows it with the companion's name and a colon in front, for example "Ranger: Aren't you gonna get that?" (the form the owner chose). Proposed: everything from here to the end of this cell. Both are chat lines. The 30 minutes are wall-clock time counted from the long line; they start again when the owner logs out and back in, which the owner's words give for the later mute, and are kept in memory with the owner's visit, so a server restart starts them again too and nothing is stored; `/companion fresh` also starts the 30 minutes again, as the owner's logging out and back in does: the count is the companion's, and a fresh companion is a new one; the short line does not move them; the endings that count are the full-pack endings of the wood and crops errands, and crafting and smelting, which today refuse for lack of room, when that ending is given the code `pack_full` (section 2, `goal_finished`); the request screen refusing a hand-over for lack of room is not one; the owner's line is no part of an event's `reason` or `tally` | Decision 34 |

There is no N6: a request typed before any AI attaches is open point a2 (the design's decision 7), and section 6 points to it.

## Standards alignment

| Element | Standard and term | Disposition | Reason |
|---|---|---|---|
| Tools and transport | MCP, Streamable HTTP transport | Adopt | Requirements `AI-03` |
| Protocol revision | MCP `2025-11-25` | Adapt | The current revision is `2026-07-28`; both client runtimes fall back to `2025-11-25` (the trial). Revisit as decision record 6 says |
| Protocol implementation | Official MCP Java SDK | **Deviate**, for Epic 0 only | [Decision record 6](decisions/0006-own-mcp-server-for-epic-0.md) |
| Authentication | MCP specification: a server should authenticate every connection | Deviate, for Epic 0 only | Decision 6 (same machine, no token). Revisit in Epics 2 and 3, or as soon as the endpoint must answer a caller off this machine: [decision record 7](decisions/0007-ai-endpoint-loopback-no-token-for-epic-0.md) |
| The wait call | Long polling (RFC 6202) | Adopt | AI decision design, section 4 |
| Stale orders | Optimistic concurrency control (a version per order) | Adopt | AI decision design, section 4; `E-05` |
| `Origin` and `Host` | MCP specification, Streamable HTTP, security warning | Adopt, with a `Host` check added | Section 7 |
| Settings | Paper plugin configuration (`config.yml`) | Adopt | Section 7 |
| Decision log | JSON Lines | Adopt | One record a line; a script reads it (S0.2.5) |
| Untrusted text | OWASP Top 10 for LLM Applications, LLM01 | Adopt | Section 2 |
| Evaluation | Scored evaluation set with a rubric | Adopt | The agentic engineering standards, section 1, principle 6 |

The authentication deviation is decision 6 of the Epic 0 design, an owner decision, recorded with its risk and its revisit triggers as decision record 7 (the owner, 2026-12-08); the SDK deviation has decision record 6.
