# Known issues: bugs and technical debt

Everything known to be wrong or owed in Hallonia, in one place, so nothing is left behind unrecorded.

**Rule:** a bug, a failing or flaky check, or a piece of technical debt is added here in the same change that finds it. It is closed here in the same change that fixes it, naming the fixing pull request or commit. A closed row stays, so the history is kept. Severity: High (wrong for the player, or a check we can't trust), Medium (wrong in a rare case, or debt that slows each change), Low. Status labels as in [CLAUDE.md](../CLAUDE.md): Open, Confirmed, Hypothesis, Tested, Verified.

Seeded 2026-12-08 from the open items, the clean-code review of main at 03cedec, and that day's findings. The team keeps it current from here.

## Bugs

| ID | What is wrong | Severity | Status | Where it is handled |
|---|---|---|---|---|
| HAL-DEF-3 | While a companion's body is away with its unloaded area, a typed order gets the false line "there is no ground under you", and the AI's orders are refused as not arrived. The cause is that "arrived" is read as "has a body" (clean-code H1). | High | Open, fix in review | #96 (decision 37) |
| HAL-TXT-1 | Player-facing lines call a companion "it", including "cannot keep up with you. It waits at". | Medium | Open, queued after HAL-DEF-3 | Decision 36 |
| HAL-CHK-5 | A check failed once, in full run 8: `eat_bread` saw a meal of 29 ticks against the game's 32. The cause: Paper ends a food item's use by the wall clock when the server is still behind at the meal's end (`LivingEntity#updateUsingItem`, "lag compensate eating"), and the check judged the tick count. It now judges the game's use time of 32 and that the meal ends by itself no later than that, uses up one piece and gives no health. | High (a check we can't fully trust) | Closed: cause found, the check judges the game's rule | Closed 2026-12-08, #98 |
| NF-26.4-1 | On NeoForge 26.4.0.0-beta, the silverfish targeting check differs from the 26.3 baseline (the silverfish never took its target). One run can't tell chance from change; ten runs on each version are being counted. | Medium | Hypothesis | dev/mc-26.4 |
| HAL-CHK-4 | The gather check `gather_logs_before_other_drops` failed once in 10 runs before the felling change. | — | Closed: not seen in 104 full runs since; cause never found | Closed 2026-12-08 |

## Known limits (accepted, written down)

| ID | Limit | Where |
|---|---|---|
| LIM-1 | Absorption and potion effects are on the body and are not carried to the next body. | #92 |
| LIM-2 | The cap at the body's maximum health is unit-tested only. | #92 |
| LIM-3 | Since Minecraft 26.4 the game takes its path types from block tags, which a data pack can change. Paper's API doesn't follow them; NeoForge's would. | dev/mc-26.4 finding |
| LIM-4 | On a server that falls behind, a meal can end early, a companion's own included: Paper finishes it once more wall time than the meal's use time and one tick has passed (1650 ms for bread). The companion then eats sooner and does not lose the food. A stall early in the meal is made up; the rule fires only when the server is still about 100 ms or more behind at the time the meal would end. | #98, found with HAL-CHK-5 |

## Technical debt

From the clean-code and maintainability review of main at 03cedec (2026-12-08). One independent review; each row names its finding.

| ID | Debt | Severity | Status |
|---|---|---|---|
| M1 | `DemoCompanion` is a god class (509 lines, about 35 members, 8 responsibilities) and the most-changed file. Extract body presence, appearance and stance; remove the middle man to `Workload`. | Medium | Open |
| M2 | Presence (arriving, alive, dead, unloaded) is worked out in 5 places from a nullable body. One `Presence` state with one owner. HAL-DEF-3 is a symptom. | Medium | Open, partly with HAL-DEF-3 |
| M3 | Decisions with two owners: `Workload` ignores the `CompanionEvents` answer for owner-far and errand-ended, and the errands decide instead, so `CompanionEventsTest` can pass while behaviour differs. | Medium | Open |
| M5 | Order words are strings in 6 places. One enum in core. | Medium | Open |
| M6 | Two entry paths for errands (`CompanionOrders` and `DemoCompanion.start` for craft, smelt and trade). | Medium | Open |
| M7 | The respawn line hard-codes "5 seconds" while `Resurrection.COUNTDOWN_TICKS` owns the countdown, and it sits outside `DeathLines`. | Medium | Open, with HAL-TXT-1 |
| M8 | Rule classes depend on `DemoCompanion.NAME` (25 files read it). Pass the name in. | Medium | Open |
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
