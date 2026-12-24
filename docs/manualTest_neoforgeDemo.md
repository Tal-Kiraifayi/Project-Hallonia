# Manual test plan: the mod's play start

What a person has to check by joining the NeoForge server's play start with an unmodded Minecraft client. The headless checks drive the play start's session with owners made by the check, not with a real player, and see nothing a client draws, so this plan covers that part.

- **Covers:** the companion the mod's play start gives each player who joins: the join, the name plate and the welcome, sneaking with its owner, the leave and where they stood when you join again, a second player, the movement a second player sees (APP-05b), the server's stop, what an owner is told when something goes wrong (on a build with a fault put in), and what the companion does not do yet.
- **Test rig:** the mod's play start, `runServer` ([how to run](../spikes/body-neoforge/README.md#how-to-run), [the join on the mod](../spikes/body-neoforge/README.md#the-join-on-the-mod)). The companion is called "Ranger".
- **Does not cover:** Paper ([its own plan](manualTest_companionBody.md)), the client tier, the AI side, or anything the [headless checks](../spikes/body-neoforge/README.md#the-join-on-the-mod) already prove.
- **Naming:** manual test plans are `docs/manualTest_<testname>.md`, one per area. This one is `neoforgeDemo`.
- **Where each expected result comes from:** the mod's README and the literal values of the mod's checks, named in each case's note. None comes from a run of the play start.

## Where it stands

No sitting yet: every case is Not run.

| Result | Cases |
|---|---|
| Pass | 0 |
| Partial | 0 |
| Fail, open | 0 |
| Fixed, needs retest | 0 |
| Known gap | 0 |
| Not run | 19 |
| Retired | 0 |
| **Total** | **19** |

## How to keep this file

1. **A case keeps its ID for good.** Add new cases at the end of their group with the next number. A case that no longer applies is marked Retired, not deleted.
2. **Every behaviour change adds or updates a case in the same commit**: a new feature adds cases, a fix adds a case for the fault if there was none. When the mod's companion gains something listed under "Not there yet", that case's expected result changes with the change that builds it.
3. **A result always names the build it was seen on** (short commit ID). A result from an older build stays until someone reruns the case.
4. **A fix does not make a case pass.** It moves the case to "Fixed, needs retest" until a person sees it work.
5. **Each sitting gets a line in the run log** at the end of this file.
6. **Update the counts in "Where it stands"** whenever a result changes.

Result words: as in [the Paper plan](manualTest_companionBody.md#how-to-keep-this-file) (Pass, Partial, Fail, Fixed, needs retest, Known gap, Not run, Retired).

## Setup

1. **A copy of a played world, never the world itself.** Stop the Paper server that plays it, copy its world folder, and convert the copy with [paper_world_to_vanilla.py](../spikes/body-neoforge/README.md#converting-a-copy-of-a-world-paper-opened): `python paper_world_to_vanilla.py <copy> <target>`. The tool only reads its source and prints "source unchanged" with a count. Put the target in the play start's server folder under the world name the server starts with (the README's "Use"). Write down which build of the tool made it; the marker `.hallonia-converted` in the target names the tool's version and date.
2. **Start the play start:** `./gradlew runServer -x downloadAssets` in `spikes/body-neoforge`. Note the commit you built from. The server's log has, once: `SPIKE|demo|started: registered entity join level (the companion body's entry rule), command (a summon with the companion's tag refused before it runs), player logged in, player logged out, server tick post and server stopping; a player who joins gets one companion, Ranger` (README, the run table). It does not stop on its own: type `stop` in its console.
3. **Join** at the server's address and port from an unmodded Minecraft 26.3 client. No operator right is given on a join (README), so the queries below are typed in the server's console, where the game takes commands without the leading `/`.
4. **Nothing in the copy is conjured** for these cases: no block placed or mob made by command. What a case needs is found in the world or made by playing.
5. **Where Ranger stood.** On the mod Ranger does not move yet, so where they stood when you left is where they appeared. Every distance in these cases is straight across (x and z; height does not count), as the join rule measures it. To leave at a given distance from them, walk that far from Ranger yourself, reading it by F3 from the x and z between you and where they stand, or by counting blocks.

Ways to record evidence, least effort first:

| Evidence | How | Good for |
|---|---|---|
| Server log | Lines starting `SPIKE\|demo\|Ranger\|` record the join (`joining: no kept place`, or the kept place's row on joining again), the body (`body spawned`) and any trouble (README, the join on the mod) | Joins, leaves, trouble |
| Console query | `execute if entity @e[type=minecraft:mannequin,name=Ranger]` typed in the server's console; the answer reads "Test passed, count: N" (the query the Paper plan uses, SES-09) | How many Rangers there are |
| Screenshot | `F2` in game. `F5` switches to third person, `F1` hides the hotbar | The name plate, a pose |
| Tester's word | Say what you saw | Anything, when nothing else caught it |

Screenshots show the tester's player name, so they stay on the tester's machine and out of this repository.

## Cases

"Req" points at the requirement the case supports: `B-xx` in [the requirements](hallonia-refined-requirements.md), `D-x` for a decision in [the proposal](v1-companion-proposal.md) section 2, as the Paper plan's matching case gives it.

### The play start

| ID | Case | Steps | Expected | Req | Result | Build | Note |
|---|---|---|---|---|---|---|---|
| NFD-01 | A join gives one companion | Join the server. Note every chat line, where Ranger appears, and what is above their head. In the server's console, count the Rangers | One Ranger appears beside you, or failing that at the nearest standing place within 16 blocks of you, not in a harmful place and not where there is no floor. Above their head the name plate reads "Ranger" and is shown. They wear the default skin. One chat line, word for word: "Ranger is your companion." with nothing after it. The count is 1. The server log has `SPIKE\|demo\|Ranger\|joining: no kept place`, then `SPIKE\|demo\|Ranger\|body spawned` | B-06 | Not run | | Source: the README, the join on the mod ("A player who joins gets one companion, Ranger, with a name plate and the default skin, put by the core's join rule and arrival: beside them, or failing that at the nearest standing place within 16 blocks of them. They are told "Ranger is your companion.", the core's line, with no help after it, as the mod has no commands"); the check `session_first_join_one_body_within_16_blocks_not_harmful_not_unstandable`, whose literal values are 1 body made, at most 16 blocks across, at neither the harmful place nor the place with no floor, the name plate "Ranger" shown, and the lines `SPIKE\|demo\|Ranger\|joining: no kept place`, `SPIKE\|demo\|Ranger\|body spawned`, "Ranger is your companion.". Paper's matching cases: SES-01, APP-03 |
| NFD-02 | Sneaks with you | Stand near Ranger. Hold sneak and watch them; let go and watch them | While you sneak, Ranger crouches; when you stand, Ranger stands | D-7 | Not run | | Source: the README ("Ranger sneaks when the owner sneaks"); the check `session_sneaks_with_its_owner_and_a_dead_body_is_not_posed`: the owner sneaks, after the next tick the pose is "sneaking"; the owner stands, after the next tick "standing". Paper's matching case: POS-01 |
| NFD-03 | A leave, then a second join | Walk 10 blocks away from Ranger, no more than 16 (they stay where they are). Leave the server. In the console, count the Rangers. Join again at once. Note where Ranger appears, and count again | After the leave the count is 0. After the join one Ranger, a new one, appears where the old one stood, not beside you; the count is 1 | B-01 | Not run | | Source: the README ("When the owner leaves, the body leaves"; where Ranger stood is kept, and joining again within 16 blocks of it and within 30 minutes they appear there); the check `session_join_where_it_stood`; the check `session_leave_takes_the_body_out`: after the leave the body is not in the world, its id not held, the owner has no companion; the check `session_join_after_a_hurt_body_went_has_full_health`: the join after a leave makes a new body, its health 20. Paper's matching case: SES-03 |
| NFD-04 | A second player | With the first player on and their Ranger out, a second player joins with an unmodded client. Each notes their own Ranger. In the console, count the Rangers. The first player watches their own Ranger while the second joins | The second player gets a Ranger of their own. The first player's Ranger stays where they were, the same one. The count is 2 | B-06 | Not run | | Source: the README ("A player who joins gets one companion"); the checks `session_leave_takes_the_body_out` (the other owner's companion and body stay there through a leave) and `session_throwing_owner_on_join` (the other owner's companion keeps the same body, in the world, while another owner joins). A second client must reach the server's address |
| NFD-05 | The stop and the next start | With Ranger out, type `stop` in the server's console. Start the play start again the same way. Join. In the console, count the Rangers | After the start and the join: exactly one Ranger, the new one, beside you; none left from before the stop | B-01 | Not run | | Source: the README, the join on the mod ("At the server's stop the session takes every body out and drops every companion"; "The companions are kept in memory only, so a restart forgets them"); the check `session_stopping_takes_its_bodies_out`: after the stop, bodies in the world 0, ids held 0, companions 0. A server that crashes is another matter, not played here: the README says the bodies are then saved with their chunks and refused at the next start (Read, not run). Paper's matching case: SES-04 |
| NFD-12 | Where they stood is used nearby | Set-up as above (where they stood is where they appeared). Note where Ranger appears, then walk 8 blocks away from them, straight across (x and z; height does not count). Leave the server there and join again at once | Ranger appears where they stood when you left, facing as they did, not beside you (they stood within 16 blocks of where you joined, and you were away less than 30 minutes). The count is 1. The server log has `SPIKE\|demo\|Ranger\|joining: at the kept place` | B-06 | Not run | | Source: the README, the join on the mod and the kept place on a rejoin; the checks `session_join_where_it_stood` (under 0.75 blocks from where they stood, over 3 from the place beside the owner) and `session_join_where_it_stood_faces_as_it_did` (yaw and pitch within 0.01). Paper's matching cases: SES-01 (joining again), SES-07 (8 blocks away) |
| NFD-13 | Not where they stood, more than 16 blocks off | Set-up as above. Walk until you are 25 blocks or more from Ranger straight across: by F3, the x and z between you and where they stand (height does not count). Leave the server there and join again at once | Ranger appears beside you, not where they stood (more than 16 blocks off). The server log has `SPIKE\|demo\|Ranger\|joining: more than a chunk away` | | Not run | | Source: the README, the kept place on a rejoin; the check `session_join_more_than_16_blocks_from_where_it_stood_appears_beside_them` (under 0.01 blocks from the place beside the owner). Paper's matching case: SES-07 (25 blocks away) |
| NFD-14 | Where they stood expires | Set-up as above. Walk 8 blocks away from Ranger, straight across (x and z; height does not count). Leave the server. Wait 31 minutes by a clock (the mod reads no settings file: the core's default, 30 minutes, holds). Join again where you left | Ranger appears beside you, not where they stood. The server log has `SPIKE\|demo\|Ranger\|joining: away for the expiry` | | Not run | | Source: the README, the kept place on a rejoin; the check `session_join_after_the_kept_place_expired_appears_beside_them` (exactly 30 minutes by the session's clock counts as expired; under 0.01 blocks from the place beside the owner). Paper's matching case: SES-12, with the setting at 1 minute; the mod has no setting, so the wait is the default's |
| NFD-17 | A summon with the companion's tag is refused | With no player on (so no companion is out), type in the server's console: `summon minecraft:mannequin ~ ~ ~ {Tags:["hallonia_spike_companion"]}`. Note every line the console prints for it. Then type `execute if entity @e[tag=hallonia_spike_companion]` | For the summon, one line: "No companion was summoned: the tag hallonia_spike_companion is kept for companions Hallonia makes.", and no "Summoned new" line. The test after it fails: nothing with the tag is in the world | none | Not run | | Source: decided by the owner, 2026-12-17: "Refuse before it runs (Recommended)", with the line approved character for character (issue #255); the check `summon_of_a_tagged_mannequin_is_refused_before_it_runs`, its case (1): the approved line alone, red, no success, none at its spot. By reading, the console's log line starts "System chat: ", the game's prefix for each line sent to the console. Known limit LIM-12 names what gets no line. Paper's matching case: SES-15 |

### When something goes wrong

These two need a throwaway build with a fault put in on purpose, as nothing in play is known to cause either trouble. Make it in a worktree of its own, never commit it, and delete it after the sitting. Both lines go into [PlayerOwner.java](../spikes/body-neoforge/src/main/java/dev/hallonia/spike/PlayerOwner.java), each as the first line of its method:

| Method | Line to add | What sets it off |
|---|---|---|
| `isSneaking()` | `if (player().isShiftKeyDown()) throw new IllegalStateException("staged fault, tick");` | You sneak: Ranger's tick throws until you stand |
| `position()` | `if (player().isCreative()) throw new IllegalStateException("staged fault, join");` | You join in creative mode: the join throws |

Name the build as the commit it was made from, "with the staged faults". A result here says nothing about any other case, and no other case is played on this build.

| ID | Case | Steps | Expected | Req | Result | Build | Note |
|---|---|---|---|---|---|---|---|
| NFD-15 | Ranger's tick fails | On the build with the staged faults, in survival, join and stand near Ranger; if a second player can join, have them on too. 1. Hold sneak for 10 seconds. Note every chat line, and watch Ranger. In the console, count the Rangers while you still sneak. 2. Let go and wait 5 seconds. 3. Sneak again for 5 seconds. The second player notes every chat line of theirs throughout | 1: one chat line, word for word, once and not every tick: "Ranger has run into a problem and may not respond." Ranger stays where they stood, the same one, and does not crouch. The count is 1, or 2 with a second player on. 2: no line. 3: the same line once more. The second player is told nothing about it. The server log has `SPIKE\|demo\|Ranger\|its tick threw; the other companions carry on, and this is not logged again while it lasts: java.lang.IllegalStateException: staged fault, tick` twice, once for each time you sneaked | | Not run | | Source: the README, the join on the mod ("Nothing a companion throws reaches the game"), known issue HAL-DEF-16; the check `session_throwing_owner_on_tick` and `JoinLinesTest`. What only a client shows: that the line reaches a real player's chat, once, and that Ranger is still seen |
| NFD-16 | Ranger's join fails, then works | On the build with the staged faults, join in survival. In the console type `gamemode creative <your name>`. Leave the server and join again. Note every chat line, and count the Rangers in the console. Then type `gamemode survival <your name>` in the console, leave and join again, note every chat line and count again | After the join in creative: you are on the server and can play. One chat line about Ranger, word for word: "Ranger could not join you because of a problem on the server. Leave and join again to try once more." No "Ranger is your companion." and no Ranger: the count is 0, with nobody else on. The server log has `SPIKE\|demo\|Ranger\|joining threw; the companion is taken out: java.lang.IllegalStateException: staged fault, join`. After the join in survival: "Ranger is your companion.", one Ranger, the count is 1 | | Not run | | Source: as NFD-15; the check `session_throwing_owner_on_join` and `JoinLinesTest`. What only a client shows: that the line reaches a real player's chat as they join, and that doing what it says works |

### Seen by a second player

This case keeps the id APP-05b: it is the movement half of [the Paper plan's](manualTest_companionBody.md) APP-05.

| ID | Case | Steps | Expected | Req | Result | Build | Note |
|---|---|---|---|---|---|---|---|
| APP-05b | Movement seen by a second player | Set-up: the mod's play start, as the plan's set-up says, in daylight, on open level ground found in the world, not made by command, with no drop of two blocks or more and no closed door or gate on the line walked. The owner is on, with the Ranger that came by joining. A second player joins with an unmodded Minecraft client of the server's version and stands still about 10 blocks to one side of the line the owner will walk, where they can see all of it. The second player says aloud what they see; the owner writes it down. 1. The owner walks about 20 blocks along the line and stops: where the owner's Ranger goes, and how their legs and arms move while they walk and once they stop. 2. The owner sprints about 20 blocks back and stops: the same. 3. The owner stands still for 10 seconds: whether Ranger stands still. The owner says whether they saw the same from where they stood | The second player sees the owner's Ranger follow the owner and come to rest near them. Legs and arms swing while Ranger moves and are still when they stop. Ranger is not seen sliding with still limbs, jumping from one place to another, or snapping back | B-06 | Not run: waits for walking on the mod | | Written down, not judged: whether the owner saw the same. Do not be surprised: the second player has a companion of their own, also called Ranger, with the same skin; the owner's Ranger is the one that follows the owner. A second client must run where it can reach the server's address; write in this note how it did. Three steps, about five minutes |
| NFD-18 | A second login of the same account keeps Ranger | Set-up: the mod's play start, as the plan's set-up says, on a copy of a played world; one account on two clients of the server's version, A and B (the case needs one account on two clients). A is on with Ranger out; note where Ranger stands and count the Rangers in the console. Log in from B with the same account. Note what A shows, where Ranger stands in B, every chat line B sees, and count the Rangers again (the server's log has one `left for a second login: the companion waits` line and one `joining: their companion is still here`) | A is disconnected with the game's duplicate-login message. In B the same Ranger stands where they stood; one welcome line; exactly one Ranger. The log has no `taking the body out` line and no new Ranger made | #270 | Not run | | The expected values are the owner's rule of 2026-12-17 ("A leave caused by a second login keeps the companion and what it carries"). That the mod's reader finds the waiting login at the logout (the README's access transformer and platform note `second-login-cause`) is Read in the source and is seen here only; the limit (120 seconds) is not played: it is shown by `session_second_login_keeps_the_companion_until_the_limit`, with the check's clock. The mod's companion has no pack, so the case says body and place only. The twin of SES-16 in [the Paper plan](manualTest_companionBody.md) |

### Not there yet

Each case below is something the README says the mod's companion does not do yet ("What the mod's companion does not do yet", known limit LIM-13). Its expected result is that nothing happens. When one is built, its case changes with that change. No settings file is read; that is not a case, as nothing a player sees shows it.

| ID | Case | Steps | Expected | Req | Result | Build | Note |
|---|---|---|---|---|---|---|---|
| NFD-06 | Does not walk or follow | With Ranger beside you, walk 20 blocks away and wait 10 seconds | Nothing happens: Ranger stays where they appeared and does not walk after you | B-05 | Not run | | Source: the README ("walk, follow" in what it does not do yet; "Ranger ... stays where they appeared: an owner who walks far away leaves them behind") |
| NFD-07 | Does not fight | If a monster comes near you in the world (found in the world, not made by command), stay near Ranger and watch | Nothing happens: Ranger does not fight it | | Not run | | Source: the README ("fight" in what it does not do yet). If no monster comes in the sitting, the case stays Not run |
| NFD-08 | Carries no pack | Right-click Ranger | Nothing happens: no pack opens | | Not run | | Source: the README ("carry a pack" in what it does not do yet). On Paper a right-click opens the pack |
| NFD-09 | Answers no command | Type `/companion follow` in chat | Nothing happens to Ranger: the mod has no commands | | Not run | | Source: the README ("answer a command" in what it does not do yet; "as the mod has no commands") |
| NFD-10 | Does not come back after a death | With Ranger beside you, type in the server's console `kill @e[type=minecraft:mannequin,name=Ranger,limit=1]` (conjured: there is no other way to it without fighting them). Wait 30 seconds. Then leave the server and join again | Nothing happens while you stay: Ranger does not come back. After you leave and join again, one Ranger appears beside you | | Not run | | Source: the README (`death-return`: "a dead companion stays gone until their owner joins again, its dead body referenced and its id held until then") |
| NFD-11 | No operator right on a join | Type `/time query gametime` in chat, a command only an operator may use | Nothing happens for you: the command is refused, as you are not made an operator | | Not run | | Source: the README (`join-operator-rights`: "No operator right is given on a join"). If the tester is already an operator on this server for another reason, say so and leave the case Not run |

## Run log

| # | Date | Build | Tester | What was run | Outcome |
|---|---|---|---|---|---|
