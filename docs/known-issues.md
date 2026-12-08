# Known issues: bugs and technical debt

Everything known to be wrong or owed in Hallonia, in one place, so nothing is left behind unrecorded.

**Rule:** a bug, a failing or flaky check, or a piece of technical debt is added here in the same change that finds it. It is closed here in the same change that fixes it, naming the fixing pull request or commit. A closed row stays, so the history is kept. Severity: High (wrong for the player, or a check we can't trust), Medium (wrong in a rare case, or debt that slows each change), Low. Status labels as in [CLAUDE.md](../CLAUDE.md): Open, Confirmed, Hypothesis, Tested, Verified.

Seeded 2026-12-08 from the open items, the clean-code review of main at 03cedec, and that day's findings. The team keeps it current from here.

## Bugs

| ID | What is wrong | Severity | Status | Where it is handled |
|---|---|---|---|---|
| HAL-DEF-3 | While a companion's body is away with its unloaded area, a typed order gets the false line "there is no ground under you", and the AI's orders are refused as not arrived. The cause is that "arrived" is read as "has a body" (clean-code H1). | High | Closed: fixed, Tested headless; not yet seen in a client (CMB-21 and CMB-22 Not run) | #96 (decision 37), closed 2026-12-08 |
| — | With the request screen open when the companion's body went with their area, the screen acted as if they were there: a line chosen started the craft or smelt, a hand-over on the result slot moved the owner's items from the price slots into the pack and started the craft, and a smelt line's next-tick task threw for want of a body. Found while fixing HAL-DEF-3. | High | Closed: fixed in the same change, Tested headless | #96, closed 2026-12-08 |
| — | `/companion trade` opens the request screen from any distance, so a player can keep it open while the companion's area unloads (CMB-22). An observation only: the owner has not said whether that is wanted. | Low | Open | #96 (CMB-22) |
| HAL-TXT-1 | Player-facing lines call a companion "it", including "cannot keep up with you. It waits at". | Medium | Closed: fixed, Tested headless; not yet seen in a client (SES-10 Not run). Every line a player is shown names the companion first and says they, them and their after (the owner, 2026-12-08) | Decision 36; this change, branch `text/companions-are-they` (pull request number to follow), closed 2026-12-08 |
| HAL-DEF-6 | Three lines a player is shown read as wrong on `main`: the line a gather order tells says "1 logs" and "1 ripe plants" for a count of one, where other lines count with the plural helper; the hunger command's answer while the companion is dead is "Ranger: is away until they return.", with a stray colon; and `/companion hunger give` says "has 2 more golden_apple in their pack", the raw item id with no plural. Whether any of the three is the owner's own wording is not ruled. | Low | Open | Not changed with M8, which changes no words. The check `companion_name_is_given_when_made` holds the first line as it is today ("Wren will gather 1 logs ...") and changes with the fix |
| HAL-CHK-5 | A check failed once, in full run 8. The cause is not known yet; the run's three result files are kept in the team's notes. | High (a check we can't fully trust) | Open | Under investigation |
| NF-26.4-1 | On NeoForge 26.4.0.0-beta, the silverfish targeting check differs from the 26.3 baseline (the silverfish never took its target). One run can't tell chance from change; ten runs on each version are being counted. | Medium | Hypothesis | dev/mc-26.4 |
| HAL-CHK-4 | The gather check `gather_logs_before_other_drops` failed once in 10 runs before the felling change. | — | Closed: not seen in 104 full runs since; cause never found | Closed 2026-12-08 |

## Known limits (accepted, written down)

| ID | Limit | Where |
|---|---|---|
| LIM-1 | Absorption and potion effects are on the body and are not carried to the next body. | #92 |
| LIM-2 | The cap at the body's maximum health is unit-tested only. | #92 |
| LIM-3 | Since Minecraft 26.4 the game takes its path types from block tags, which a data pack can change. Paper's API doesn't follow them; NeoForge's would. | dev/mc-26.4 finding |

## Technical debt

From the clean-code and maintainability review of main at 03cedec (2026-12-08). One independent review; each row names its finding.

| ID | Debt | Severity | Status |
|---|---|---|---|
| M1 | `DemoCompanion` is a god class (509 lines, about 35 members, 8 responsibilities) and the most-changed file. Extract body presence, appearance and stance; remove the middle man to `Workload`. | Medium | Open |
| M2 | Presence (arriving, alive, dead, unloaded) is worked out in 5 places from a nullable body. One `Presence` state with one owner. HAL-DEF-3 is a symptom. | Medium | Open, partly done in #96: there is now one presence answer, `DemoCompanion.presence()`, which every place that worked presence out from the body now reads; and a third small enum now exists, `AskRule.Presence` in the core's ask rule, beside `DemoCompanion.Presence` and the snapshot's state |
| M3 | Decisions with two owners: `Workload` ignores the `CompanionEvents` answer for owner-far and errand-ended, and the errands decide instead, so `CompanionEventsTest` can pass while behaviour differs. | Medium | Open. Partly done in the Epic 0 design's S0.2.3: rows 6 and 13 are acted on from the table's answer, and so is row 14 for every event except an order, through one routing method. The check that fails when the workload does not follow its table (`loop_workload_follows_its_table`, with a table of its own) covers an ended errand: row 6, and the no-row path through it. Row 13's hand-off from the table is checked by `loop_timer_reaches_the_waiting_ai`. An order the tables cannot weigh is escalated by its entry point as the fallback, because the triage table's answer is not an events-table decision. Rows 3, 3a, 5 and 5a are still recorded by the table and decided by the code beside it |
| M5 | Order words are strings in 6 places. One enum in core. | Medium | Open |
| M6 | Two entry paths for errands (`CompanionOrders` and `DemoCompanion.start` for craft, smelt and trade). | Medium | Open |
| M7 | The respawn line hard-codes "5 seconds" while `Resurrection.COUNTDOWN_TICKS` owns the countdown, and it sits outside `DeathLines`. | Medium | Closed with HAL-TXT-1, 2026-12-08: the killed line's seconds come from the countdown (`Resurrection.countdownSeconds`, rounded up as the death lines' clock rounds, over one ticks-a-second value in the core, `GameTime`), with a unit test that ties the two. The line stays in `Respawn`: it is the game's line, not one of the owner's parts |
| M8 | Rule classes depend on `DemoCompanion.NAME` (25 files read it). Pass the name in. | Medium | Closed, 2026-12-08: the game's code has one definition, `DemoMode.COMPANION_NAME`, read only where a companion is made (the demo on join and on `/companion fresh`, and the checks' one maker). A companion is given their name when they are made and answers `name()`; a builder of a line takes the name first, or belongs to an object made with the name, and its caller gets the name from what it already holds: the worker, the name it was made with, or the companion in hand. Every line is as before, shown by the checks' expected lines, now written out; `companion_name_is_given_when_made` makes a companion named Wren and finds no line that says Ranger, and unit tests give each static builder, and the death and return parts as `Respawn` tells them, another name. Lines still shown only with the demo's name, by no check or test with another: the hunger sprint line, the full-pack line, "cannot find a way", the waiting line at the home, the "can make nothing" line, the join line, the request screen's three hand-over refusals, the hunger command's two lines, the pack's title, and the server log's lines. `spikes/companion_name_reads.py` keeps it so in CI. What is left: the AI package's own text (`ai/claude-code/agents/companion-minion.md`) and the evaluation set name the companion in their own words, versioned and scored, until a change that scores them again |
| M9 | `BlockTerrain` is built in 10 places, helpers take the concrete type, and the `WayRound` state machine sits in the adapter. Inject `Terrain` and move `WayRound` to core. | Medium | Open |
| M10 | `Loop` has a callee unlocking the caller's lock, a hard-wired `nanoTime` and wall-clock tests. Add a clock port. | Medium | Open |
| M11 | Checks match production log text by hand-built prefixes. Share the constants. | Medium | Open |
| M12 | `StandInPlayer` answers null, false or 0 silently. Make it a strict stub. | Medium | Open |
| M15 | 85 classes in one flat package. | Medium | Open |
| L1-L16 | 16 low findings: duplicate `spawnBody` methods, stale javadoc and architecture counts, dead code, a repeated waiting line, `FollowSteering` duplication, misplaced geometry helpers, the recipe book Singleton, and similar. | Low | Open |

## Tooling and check debt

| ID | Debt | Severity | Status |
|---|---|---|---|
| TD-1 | CI doesn't run the NeoForge spike's 35 checks, so a NeoForge change isn't followed by a run of them. | High | Open |
| TD-2 | The secret-file guard names `scripts/read_server_property.py` as the way to read a port, but the agents' permission check refuses running it. Ports are read from the server log meanwhile. | Medium | Open, decision with the owner |
| TD-3 | The copy scripts refuse more than the game would join (an escaped backslash at a line's end), drop only the management secret's commented lines, repeat duplicate port lines, and don't read escaped keys. No hard-kill test. | Low | Open (#94 review nits) |
| TD-4 | The verified-versions rule line for CLAUDE.md and AGENTS.md isn't in yet. | Low | Open, needs the owner's own word |
| TD-5 | The spike's README said a dead companion's return waited for the owner to be alive, which no longer matched the code: since the Epic 0 design's decision 31 the companion comes back while the owner is dead, as long as the owner is on the server. Found with HAL-TXT-1. | Low | Closed: corrected in the same change, 2026-12-08 |
| TD-8 | No headless check shows the server's scheduler running the loop's clock task to a `timer` event: a loop built from settings cannot have an interval under a minute (`nudge-minutes` is 1 to 60). The rest of the path is checked: `loop_timer_reaches_the_waiting_ai` builds its own loop with a 2-second interval and asks the task's question itself, which goes through `PaperLoopGame.askWhetherTimeHasPassed`, `DemoCompanion.timePassed`, `Workload.timePassed` and the route's row 13 branch to the `timer` at a wait call; `loop_clock_runs_with_the_loop` shows the task is there with the loop on, and `loop_off_opens_no_port` that it is not with it off; the interval's arithmetic is `LoopNudgeTest`'s. The played case GA-01 sees the whole of it. | Low | Open |
| TD-9 | No check shows that an errand in hand does not go on while the companion's body is away. The code's reason: the companion's tick returns before any work when they have no body (`DemoCompanion.tick`). Closes with a check that unloads the area with an errand in hand and shows the errand has not moved when the body is back. | Low | Open |
| TD-7 | Six lines a player can be shown from inside the crafting and smelting errands have no check or test of their words: "they cannot get to the crafting table", "their pack no longer holds X", "they cannot get to the furnace", "they hold nothing that smelts into it", "their pack has no room; the rest is in the furnace" and "fuel used: none of their own". No check stages a blocked way to a table or furnace, a pack changed mid-craft, or a furnace's leftovers. | Low | Open, five left: "their pack has no room; the rest is in the furnace" is asserted word for word since the Epic 0 design's S0.2.3 (`craft_and_smelt_full_pack_lines`, with a real furnace the check places). The other five close when the checks have a stand-in furnace and table |
