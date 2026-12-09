# Known issues: bugs and technical debt

Everything known to be wrong or owed in Hallonia, in one place, so nothing is left behind unrecorded.

**Rule:** a bug, a failing or flaky check, or a piece of technical debt is added here in the same change that finds it. It is closed here in the same change that fixes it, naming the fixing pull request or commit. A closed row stays, so the history is kept. Severity: High (wrong for the player, or a check we can't trust), Medium (wrong in a rare case, or debt that slows each change), Low. Status labels as in [CLAUDE.md](../CLAUDE.md): Open, Confirmed, Hypothesis, Tested, Verified.

Seeded 2026-12-08 from the open items, the clean-code review of main at 03cedec, and that day's findings. The team keeps it current from here.

## Bugs

| ID | What is wrong | Severity | Status | Where it is handled |
|---|---|---|---|---|
| HAL-DEF-3 | While a companion's body is away with its unloaded area, a typed order gets the false line "there is no ground under you", and the AI's orders are refused as not arrived. The cause is that "arrived" is read as "has a body" (clean-code H1). | High | Closed: fixed, Tested headless; seen in a client 2026-12-08 (CMB-21 and CMB-22 Pass) | #96 (decision 37), closed 2026-12-08 |
| HAL-DEF-4 | With the request screen open when the companion's body went with their area, the screen acted as if they were there: a line chosen started the craft or smelt, a hand-over on the result slot moved the owner's items from the price slots into the pack and started the craft, and a smelt line's next-tick task threw for want of a body. Found while fixing HAL-DEF-3. | High | Closed: fixed in the same change, Tested headless; seen in a client 2026-12-08 (CMB-22 Pass) | #96, closed 2026-12-08 |
| HAL-OBS-1 | `/companion trade` opens the request screen from any distance, so a player can keep it open while the companion's area unloads (CMB-22). An observation only: the owner has not said whether that is wanted. | Low | Open | #96 (CMB-22) |
| HAL-TXT-1 | Player-facing lines call a companion "it", including "cannot keep up with you. It waits at". | Medium | Closed: fixed, Tested headless; seen in a client 2026-12-08 (SES-10 Pass). Every line a player is shown names the companion first and says they, them and their after (the owner, 2026-12-08) | Decision 36; #106, closed 2026-12-08 |
| HAL-CHK-5 | A check failed once, in full run 8: `eat_bread` saw a meal of 29 ticks against the game's 32. The cause: Paper ends a food item's use by the wall clock when the server is still behind at the meal's end (`LivingEntity#updateUsingItem`, "lag compensate eating"), and the check judged the tick count. It now judges the game's use time of 32 and that the meal ends by itself no later than that, uses up one piece and gives no health. | High (a check we can't fully trust) | Closed: cause found, the check judges the game's rule | Closed 2026-12-08, #98 |
| NF-26.4-1 | On NeoForge 26.4.0.0-beta, the silverfish targeting check differs from the 26.3 baseline (the silverfish never took its target). One run can't tell chance from change; ten runs on each version are being counted. | Medium | Closed: the game's chance on both versions, not a change in 26.4. It failed 3 runs of 34, 2 of them on 26.3: with no target yet, the game's merge goal can take the silverfish into the arena's stone floor. The scene is mended under HAL-CHK-6: the check's floor is smooth stone, which the game cannot infest | Closed 2026-12-08 with HAL-CHK-6 |
| HAL-CHK-6 | Two NeoForge checks, `blaze_hunt_goal` and `vex_hunt_goal`, were accepted either way. Each judged a blow landing within 400 ticks, where the claim is that the mob attacks. A blaze fires its small fireballs three to a volley, at most six in that time, and all can miss: 3 failed runs of 22. In the open arena a vex can fly out through the floor or the roof, lose its target and never charge: 5 of 22, then 6 of 12. | Medium | Closed: each now asks for the attack made at the mannequin, or the mannequin hurt, whichever comes first, as the Paper checks do. For the blaze, a small fireball launched while its target is the mannequin. For the vex, its charge while its target is the mannequin, with the vex bound to the mannequin's block in a room closed round it, and the Paper check's limit of 2,000 ticks for the first charge (no charge by then is estimated at about one run in 10^8 to one in 10^12). Both either-way rows are gone | Closed 2026-12-08 in a36e04f and 3a531ba, #99 |
| HAL-CHK-7 | The Paper vex check `vex_hunt_goal` has the same 2,000-tick limit as the NeoForge one, but an open room, where a vex can leave through the floor or the roof, so it rests on the 2,000 ticks alone. | Low | Hypothesis: it has passed every kept Paper run judged on the attack, 355, in its open room with the 2,000-tick limit (its first charge as late as tick 523), while the NeoForge vex left the open room in 6 runs of 12. Why the two differ is not known | Not yet; the NeoForge check's bound origin and closed room would take that away |
| HAL-CHK-4 | The gather check `gather_logs_before_other_drops` failed once in 10 runs before the felling change. | — | Closed: not seen in 104 full runs since; cause never found | Closed 2026-12-08 |

## Known limits (accepted, written down)

| ID | Limit | Where |
|---|---|---|
| LIM-1 | Absorption and potion effects are on the body and are not carried to the next body. | #92 |
| LIM-2 | The cap at the body's maximum health is unit-tested only. | #92 |
| LIM-3 | Since Minecraft 26.4 the game takes its path types from block tags, which a data pack can change. Paper's API doesn't follow them; NeoForge's would. | dev/mc-26.4 finding |
| LIM-4 | On a server that falls behind, a meal can end early, a companion's own included: Paper finishes it once more wall time than the meal's use time and one tick has passed (1650 ms for bread). The companion then eats sooner and does not lose the food. A stall early in the meal is made up; the rule fires only when the server is still about 100 ms or more behind at the time the meal would end. | #98, found with HAL-CHK-5 |
| LIM-5 | A companion's pack, work in hand, backlog and health are not kept when their owner leaves or the server stops: the next join makes a new companion with the starting kit, so a player loses what the companion carried. Keeping a companion across visits belongs to a later epic. | #106, found while playing CMB-22 |

## Technical debt

From the clean-code and maintainability review of main at 03cedec (2026-12-08). One independent review; each row names its finding.

**Scheduled by the owner, 2026-12-08:** "A", to the row "Fold the refactors into the work: M8 (one definition of the companion name) and M1/M2 (split `DemoCompanion` into presence, appearance and stance, with one Presence state) go next, before more features land there. M3/M6/M5 and M9/M10 ride along with the features that touch those areas. One PR per step, no behaviour change, proven by the existing checks." This paragraph is the schedule: the rows below keep their status until the change that closes each. Proposed, beyond the owner's words: the order M8, then M2, then M1; that the changes already built when the owner decided (the fix for HAL-DEF-3, the pronoun change of HAL-TXT-1 and the Epic 0 design's S0.2.3) land before M8; and that what is left of M2 after the fix for HAL-DEF-3, which changed behaviour as a bug fix, is a refactoring only.

| ID | Debt | Severity | Status |
|---|---|---|---|
| M1 | `DemoCompanion` is a god class (509 lines, about 35 members, 8 responsibilities) and the most-changed file. Extract body presence, appearance and stance; remove the middle man to `Workload`. | Medium | Open |
| M2 | Presence (arriving, alive, dead, unloaded) is worked out in 5 places from a nullable body. One `Presence` state with one owner. HAL-DEF-3 is a symptom. | Medium | Open, partly done in #96: there is now one presence answer, `DemoCompanion.presence()`, which every place that worked presence out from the body now reads; and a third small enum now exists, `AskRule.Presence` in the core's ask rule, beside `DemoCompanion.Presence` and the snapshot's state |
| M3 | Decisions with two owners: `Workload` ignores the `CompanionEvents` answer for owner-far and errand-ended, and the errands decide instead, so `CompanionEventsTest` can pass while behaviour differs. | Medium | Open |
| M5 | Order words are strings in 6 places. One enum in core. | Medium | Open |
| M6 | Two entry paths for errands (`CompanionOrders` and `DemoCompanion.start` for craft, smelt and trade). | Medium | Open |
| M7 | The respawn line hard-codes "5 seconds" while `Resurrection.COUNTDOWN_TICKS` owns the countdown, and it sits outside `DeathLines`. | Medium | Closed with HAL-TXT-1, 2026-12-08: the killed line's seconds come from the countdown (`Resurrection.countdownSeconds`, rounded up as the death lines' clock rounds, over one ticks-a-second value in the core, `GameTime`), with a unit test that ties the two. The line stays in `Respawn`: it is the game's line, not one of the owner's parts |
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
| TD-2 | The secret-file guard names `scripts/read_server_property.py` as the way to read a port, but the agents' permission check refuses running it. Ports are read from the server log meanwhile. | Medium | Closed 2026-12-08: the owner chose "B". The guard has no reader exception; agents read ports from the copy scripts' output and the server log; the reader stays for people. |
| TD-3 | The copy scripts refuse more than the game would join (an escaped backslash at a line's end), drop only the management secret's commented lines, repeat duplicate port lines, and don't read escaped keys. No hard-kill test. | Low | Open (#94 review nits) |
| TD-4 | The verified-versions rule line for CLAUDE.md and AGENTS.md isn't in yet. | Low | Open, needs the owner's own word |
| TD-5 | The spike's README said a dead companion's return waited for the owner to be alive, which no longer matched the code: since the Epic 0 design's decision 31 the companion comes back while the owner is dead, as long as the owner is on the server. Found with HAL-TXT-1. | Low | Closed: corrected in the same change, 2026-12-08 |
| TD-6 | The verdict's rule for the hunt checks (the attack made at the mannequin, or the mannequin hurt, then the watch for damage, and the limits) exists twice, once per platform: the Paper spike's `TargetingChecks.HuntGoal` and the NeoForge spike's `TargetGoal`, held in step by a comment. A shared home needs the two builds to share code. | Low | Open |
| TD-7 | Six lines a player can be shown from inside the crafting and smelting errands have no check or test of their words: "they cannot get to the crafting table", "their pack no longer holds X", "they cannot get to the furnace", "they hold nothing that smelts into it", "their pack has no room; the rest is in the furnace" and "fuel used: none of their own". No check stages a blocked way to a table or furnace, a pack changed mid-craft, or a furnace's leftovers. | Low | Open; closes when the checks have a stand-in furnace and table |
| TD-10 | The deploy gate has two small windows between what was checked and what is installed. The build's stamp is read once, when the build is set up: a file changed after that and before the compile goes into the jar while the plugin's version still shows a clean commit, and the same holds for the stamp the judge records. `redeploy.sh` asks the rule before building the jar and again after, but the install step can still rebuild the jar if a file changes in its last seconds. Meanwhile, by hand: the build the test server shows after its start (`/version HalloniaBodySpike`, or `SPIKE\|build\|` in its log) must be the commit the script named, with no "-dirty"; if it is not, stop and redeploy ([Paper spike README](../spikes/body-paper/README.md#deploying-a-build-for-testing), step 4). Step 4 catches what changed before the last build was set up. | Low | Open |
