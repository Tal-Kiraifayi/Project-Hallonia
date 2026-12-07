# Manual test plan: companion body

What a person has to check by joining a server with an unmodded Minecraft client. The automated checks cannot see what a client draws or how a screen behaves under real clicks, so this plan covers that part.

- **Covers:** one companion's body on Paper: how it looks, moves, holds a pose, wears and carries gear, trades, fights, blocks with a shield, eats, sleeps, dies and returns.
- **Test rig today:** the visual demo in the Paper body spike ([how to run it](../spikes/body-paper/README.md#visual-demo)). The companion is called "Ranger".
- **Does not cover:** NeoForge (no demo there yet), the AI side, more than one companion, or anything the [headless checks](../spikes/body-paper/README.md#results) already prove.
- **Naming:** manual test plans are `docs/manualTest_<testname>.md`, one per area. This one is `companionBody`.

## Where it stands

Latest build with results from a person: `99941b4` (session I, 2026-12-06, on a played world), the code that was merged. It holds the fixes made after `fcac741` (the last two paragraphs before the counts); session I ran the retest battery on it, and each case's row is the record of what a person has seen. The counts below are from the Result column of each case.

Going round (issue 5) came first: following, the companion goes round a fence, a wall or a closed gate instead of jumping at it, and says once when it finds no way (MOV-11 to MOV-13). Session F retested it on a played world on `8f55b30` and found issues 6, 7 and 9, and the owner ruled on issue 8: "Ranger should not be teleporting to me", and, asked which arrivals may still place it beside them, "Only on /companion come".

The fixes for issues 6 to 9 (in `5f01a7f`) were played on a played world in session G, the fix for issue 10, found in that session (in `0520886`), in session H, and the code that was merged (`99941b4`) in session I. What the rows record:

- **Pass:** walking a long way on foot (MOV-14), appearing where it stood when its owner left (SES-07) and walking round a fence on a raised base, issue 10 (MOV-17), all three on `99941b4`; saying once that it cannot keep up (MOV-16), on `5f01a7f`.
- **Partial:** going round the fenced yard (MOV-11, on `99941b4`): it reached its owner each time with no line about having no way, but whether it hopped was not watched between stills. The first join at the owner's bed (SES-01, on `5f01a7f`): the join with no bed was not tried.
- **Fixed, needs retest:** no way, and searching less often while there is none (MOV-12, issues 6 and 9): its last result is session F's on `8f55b30`.
- **Not run:** leaving while it is dead (SES-08, new), the trapdoor yard (MOV-15), gates (MOV-13), a walk across open ground (MOV-07), the return after death (CMB-09; issue 8's note records a return at the bed seen on `5f01a7f`), and MOV-03, MOV-05 and MOV-06, which touch the same steering. MOV-01 passed on `b2de009`, before the steering changed, and is worth a rerun.

After `fcac741` three walk rules were tightened, each with a server check, none seen by a person (MOV-18): a drop is judged by the fall from floor to floor as well as by blocks, so it no longer steps off a slab or a path onto ground three blocks down (a fall of 3.5 or more), and with no other way down says it has no way; on a way round it keeps aiming at the block it drops to until it is down there, so it is not carried past a narrow step into the next drop; and a carpet laid on a fence or a wall is judged by the post under it. A fourth, with unit tests only: a diagonal step that takes a jump needs room beside it one block up, as a jump onto a block already did.

After those, fixes to following and to where the body is put, each with a server check or unit tests, none seen by a person: a `/companion come` that finds no ground is answered each time and leaves the wait for a body still to come as it was, and the line about that wait names the place it tries as it is (SES-05, CMB-09); an owner who leaves while it is dead finds it at their bed next time (SES-08, new), and one who leaves just as its chunk unloads finds it where it stood (SES-07); it is not put into a roof over water (SES-05); an unload while it follows an owner out of reach says once that it cannot keep up (MOV-16); a straight walk to an attacker forgets the way round it had, and the wait between searches starts over each time it starts following again (MOV-12); an owner high up a stair, beyond the search's reach counting height, is gone towards up it.

| Result | Cases |
|---|---|
| Pass | 19 |
| Partial | 9 |
| Fail, open | 0 |
| Fixed, needs retest | 6 |
| Known gap | 1 |
| Not run | 48 |
| Retired | 5 |
| **Total** | **88** |

## How to keep this file

1. **A case keeps its ID for good.** Add new cases at the end of their group with the next number. A case that no longer applies is marked Retired, not deleted.
2. **Every behaviour change adds or updates a case in the same commit**: a new feature adds cases, a fix adds a case for the fault if there was none.
3. **A result always names the build it was seen on** (short commit ID). A result from an older build stays until someone reruns the case.
4. **A fix does not make a case pass.** It moves the case to "Fixed, needs retest" until a person sees it work.
5. **Each sitting gets a line in the run log** at the end of this file.
6. **Update the counts in "Where it stands"** whenever a result changes.

Result words:

| Word | Means |
|---|---|
| Pass | Seen working as expected |
| Partial | Part seen working, the rest not looked at; the note says which |
| Fail | Seen not working; an issue is listed under Open issues |
| Fixed, needs retest | Failed, the code has changed since, nobody has seen it work yet |
| Known gap | Cannot work yet for a known reason outside this code |
| Not run | Nobody has tried it |

## Setup

1. [Build the plugin](../spikes/body-paper/README.md#how-to-run) and [start the demo server](../spikes/body-paper/README.md#visual-demo). Note the commit you built from.
2. Join `localhost:25598` from an unmodded Minecraft 26.3 client. Ranger appears in front of you, wearing an iron kit and carrying 8 bread.
3. The world starts on peaceful. You are an operator, so `/gamemode`, `/time` and `/give` work.

Ways to record evidence, least effort first:

| Evidence | How | Good for |
|---|---|---|
| Server log | Lines starting `SPIKE\|demo\|Ranger\|` record opponent, strikes, blocked hits, damage taken, meals, going to sleep and waking, pose changes, deaths and a delayed return. Player commands are logged too. | Fights, poses, commands |
| Screenshot | `F2` in game. `F5` switches to third person, `F1` hides the hotbar. | Looks, screens, a pose |
| Recording | `Win`+`Alt`+`R` (Xbox Game Bar) | Smoothness and anything about motion |
| Tester's word | Say what you saw | Anything, when nothing else caught it |

Screenshots show the tester's player name, so they stay on the tester's machine and out of this repository.

## Cases

"Req" points at the requirement or decision the case supports: `B-xx` in [the requirements](hallonia-refined-requirements.md), `D-x` for a decision in [the proposal](v1-companion-proposal.md) section 2.

### Session

| ID | Case | Steps | Expected | Req | Result | Build | Note |
|---|---|---|---|---|---|---|---|
| SES-01 | Joining gives a companion | Join the server: first after a restart, then leave and join again somewhere else | One Ranger appears. On the first join after a restart: at your bed or respawn anchor if you have one, else at the world's spawn; if that is far from you, one chat line says it cannot keep up and where it waits. Joining again: where it stood when you left, not beside you | B-06 | Partial | `5f01a7f` | Session G, 2026-12-05 to 06, on the played world, by play: the first join after a server start: it appeared at its owner's bed, 518 blocks away, with the one line that it cannot keep up and where it waits. The join with no bed was not tried. Before: Rewritten in this change: it no longer appears in front of you (owner, 2026-12-05: "Only on /companion come"). Under the old expectation it was Pass on b2de009. Backed by `demo_first_join_at_bed`, `demo_first_join_at_world_spawn` and `demo_join_where_it_stood`. |
| SES-02 | Help on join | Read chat after joining | One message lists the `/companion` commands | | Pass | b2de009 | |
| SES-03 | Leaving removes it | Disconnect, rejoin | No Ranger is left behind; rejoining gives a fresh one | B-01 | Partial | b2de009 | A fresh one on rejoin was seen. Nobody checked that the old body was gone. |
| SES-04 | Not saved with the world | Stop the server with Ranger out, start it, join | Exactly one Ranger, the new one | B-01 | Not run | | The headless check `demo_body` shows the body is flagged as unsaved. |
| SES-05 | It arrives on the ground | Fly 12 blocks up in creative, then `/companion fresh`, and `/companion come`. Also stand over lava and do the same | Ranger appears on the ground below you, unhurt, not in the air and not inside a block. Over lava or the void it does not appear and a chat line says it is waiting for ground | D-1b | Partial | `cb52a1a` | Session D, on the played world: with the player 45 blocks up, `/companion fresh` put Ranger on the ground below (its height read by command), with no damage and no death in the log. Changed in this change: joining while hovering and the return after death no longer put it below you (SES-01, CMB-09), so they are not part of this case; `/companion come` is. Every placement now stands it in the middle of a block where a body can stand (issue 7). Backed by `demo_fresh_owner_in_air`, `demo_waits_for_ground`, `demo_fresh_facing_wall` and `demo_come_facing_wall`. Issue 4. Changed since, not yet seen by a person: a `/companion come` that finds no ground says so each time you give it, and leaves Ranger where it is; called while you swim under a roof one block high it is not put there, into the roof (`demo_come_not_under_a_flooded_roof`, `demo_come_while_dead_keeps_the_return_notice`). |
| SES-06 | A fresh companion without rejoining | Put things in its pack, set it an errand, then `/companion fresh` | A chat line says Ranger is as new and that what was in its pack is gone. It stands beside you with its starting kit, 8 bread and nothing else, following |  | Pass | `cb52a1a` | Session D, on the played world: the reply as expected, the server log has `made fresh`, and its pack went from bread, birch logs, wheat and seeds to the bread alone (two stills). Run twice in one login. New in `d7a187d`. Backed by `demo_fresh`. A test command, operators only. Since `2e4e60b` it also forgets any jobs set aside on its backlog (the log has `backlog cleared: N waiting`); not yet seen by a person. |
| SES-07 | It waits where it stood | Put Ranger on hold (`/companion hold`) and walk 25 blocks or more away from it, still connected. Leave the server there and join again | Ranger appears where it stood when you left, not beside you, and walks to you | | Pass | `99941b4` | Session I, 2026-12-06, on the played world, by play, after the last fixes: on hold it stayed where it was while its owner stood 26 blocks off (position read); after its owner logged out there and in again it was 5 blocks from them and coming at 6 seconds, and stopped 2.7 blocks off. Before: Steps rewritten to the order session H used: a player who has left cannot walk, so the distance is made before leaving. Session H, 2026-12-06, on the played world, by play: left on hold, where it stayed (its position read twice while its owner stood 26 blocks off); its owner logged out there and in again. Six seconds later it was 5 blocks from them and coming, and it stopped 2.7 blocks off. Where it stood in the first second was not read. Before: Session G, 2026-12-05 to 06, on the played world, by play: left on hold, its owner logged out 26 blocks away and in again: it was not beside them. Two seconds later it stood 8 blocks from where it had been, against a fence, and said it could find no way (issue 10). Where it stood in the first second was not read. Before: New in this change. Backed by `demo_join_where_it_stood`, and `demo_join_where_it_stood_unloaded_as_its_owner_left` for a body whose chunk unloads just as you leave. Nothing is kept across a server restart. |
| SES-08 | Leaving while it is dead | With a bed slept in, made by playing, and Ranger far from it: let a mob kill Ranger (switch off peaceful with `/companion mob`), or kill it yourself. Leave the server within 5 seconds, before it comes back. Join again | Ranger appears at your bed, not where it stood before it died. With no bed set: at the world's spawn | | Not run | | New in this change: until then it appeared where it stood when you last left with it alive. Backed by `demo_join_at_bed_after_leaving_while_dead`. |

### Appearance

| ID | Case | Steps | Expected | Req | Result | Build | Note |
|---|---|---|---|---|---|---|---|
| APP-01 | Default skin | Look at Ranger in daylight | The built-in "sunny" skin, complete and aligned | B-02 | Pass | b2de009 | |
| APP-02 | Changing skin | `/companion skin own`, `skin alex`, `skin <a player name>` | The skin changes each time | B-02 | Not run | | |
| APP-03 | Name plate | Look above its head | "Ranger", with no "NPC" line under it | B-08 | Pass | b2de009 | |
| APP-04 | Low light | Look at it at dusk and at night | Lit like any player, no black or glowing parts | B-06 | Pass | b2de009 | |

### Movement

| ID | Case | Steps | Expected | Req | Result | Build | Note |
|---|---|---|---|---|---|---|---|
| MOV-01 | Follows and stops | Walk 20 blocks, stop | It follows and stops about 3 blocks from you | B-05 | Pass | b2de009 | Seen in screenshots over a long walk. Rerun on the current build: the steering code changed. |
| MOV-02 | Legs and arms | Watch it walk (`F5`), then stop | Legs and arms swing while it moves and are still when it stops | B-02 | Pass | b2de009 | On screenshots only: a leg forward mid-stride in three consecutive shots, legs together when standing. |
| MOV-03 | Smoothness | Walk and sprint with it behind you for a minute | No stutter, sliding or snapping back | B-06 | Not run | | The case that decides the Paper walking route. Needs eyes or a recording, not a screenshot. |
| MOV-04 | Faces you | Circle it while it stands | Head and body turn to keep facing you | | Partial | b2de009 | Faced the tester in every screenshot. Circling not tried. |
| MOV-05 | Step up | Lead it over a one-block step | It hops up without stopping for long | B-05 | Not run | | Since this change it jumps only a step it can clear; anything taller it goes round (MOV-11). Backed by `follow_jumps_a_step`. |
| MOV-06 | Sprint to catch up | Sprint until you are more than 8 blocks ahead | It speeds up | B-05 | Not run | | |
| MOV-07 | Walks to you, however far | Sprint, ride or teleport 30 to 100 blocks away across open ground, then over ground with a wall in the way | It walks, sprinting when it is not hungry, and gets to about 3 blocks from you on its own. It is never put beside you. No chat line | B-05 | Not run | | Rewritten in this change. Until now: beyond 24 blocks it was brought beside you; the owner, 2026-12-05: "Ranger should not be teleporting to me". Beyond 128 blocks see MOV-16. Backed by `follow_long_walk_open_ground` and `follow_long_walk_round_a_wall`. |
| MOV-08 | Doors | Walk through an open door into a house and out | It follows in and out | B-05 | Pass | b2de009 | |
| MOV-09 | Water | Lead it across water two blocks deep | It stays afloat and keeps following | B-05 | Not run | | |
| MOV-10 | Orders | `/companion hold`, walk away; `/companion follow`; `/companion come` | It stays; it follows again; it appears beside you | B-05 | Not run | | Since this change `/companion come` is, with `/companion fresh`, the only way it is put beside you. Backed by `demo_come_facing_wall`. |
| MOV-11 | Round a fence | With Ranger beside you outside a fenced yard that is open on another side (the owner's own case: from the side of the house, round the fenced front and in), walk round the fence and in at the opening, and stand 3 to 4 blocks from it with the fence between you. Then do it again, walking on inside the yard while it is on its way | It walks round the fence, by the way you took or another open one, and stops about 3 blocks from you. It never hops at the fence. No chat line | B-05 | Partial | `99941b4` | Session I, 2026-12-06, on the played world, by play, after the last fixes: from outside the yard's east side it reached its owner on the path by the door (2.7 blocks off) and, after the 44-block walk, came in at the gap. Whether it hopped was not watched between stills; the server checks cover that. Before: Session H, 2026-12-06, on the played world, by play: from outside the yard's east side it reached its owner on the path by the door again (2.7 blocks off), and after a walk of 44 blocks it came in at the gap. No line about having no way in the whole session. Whether it hopped was still not watched between stills; the server checks cover that. Before: Session G, 2026-12-05 to 06, on the played world, by play: from outside the yard's east side it reached its owner both times, on the path by the door (2.7 blocks off, across the low wall) and at the yard's west end (2.6 blocks off, at the gap, inside 6 seconds). No line about having no way. Whether it hopped was not watched between stills. Before: Issue 6 is fixed in this change. Session F, 2026-12-05, on the played world, by play, at the yard where the fault was seen. With the companion outside the yard's east side and its owner inside on the grass, it walked round to the gap in the front and stopped 2.8 blocks away, inside 4 seconds, without jumping. With its owner on the path by the door, 5 blocks from it, it said after 9 seconds that it could find no way, and stayed outside: the log has `stuck on its route 3 times`. The gap was 3 blocks from its owner (issue 6). Before: Issue 5, seen in play on `bb5fa51`; this is the case for that fault. New in this change. Backed by `follow_round_fenced_yard` and `follow_round_moving_owner`. Watch whether it walks across crops on the way: nothing stops it yet. |
| MOV-12 | No way | Shut Ranger in: fence it round, or walk into a pen and close the gate behind you, and walk 6 to 20 blocks off. Wait 10 seconds, walk 3 blocks more. Then open a way: break a fence or open the gate | It stands still facing you and does not hop. Within a second one chat line: "Ranger cannot find a way to you. It waits here." Nothing more while you wait or move. Once there is a way it comes, within about 2 seconds if you have moved, and within 20 seconds if you have not (it looks less often the longer it waits). The server log has one `no way to its owner` line saying where it stands | B-05 | Fixed, needs retest | `8f55b30` | Issues 6 and 9 are fixed in this change. Session F, 2026-12-05: with its owner hovering 11 blocks up it stood and said once "Ranger cannot find a way to you. It waits here."; the log has `out of budget after looking at 2000 cells`. It said the same once when there was a way (MOV-11, issue 6). Coming once there is a way was not seen. Before: New in this change. Backed by `follow_no_way_waits`. It opens no gate or door itself. It is never brought to you: beyond 128 blocks see MOV-16. |
| MOV-13 | Gates | Stand in a fenced pen with a closed gate on Ranger's side and an open gate on the far side | It goes round to the open gate and in. It does not open the closed gate, and does not hop at it for long | B-05 | Not run | | New in this change. Backed by `follow_open_gate_not_closed`. Since the fix for issue 10 it does not walk into the closed gate first: the step into it is one it cannot take, so it looks for a way before it gets there. |
| MOV-14 | A long walk | With Ranger beside you, sprint 60 blocks across open ground, then 40 more past a long wall with one gap | It follows all the way on foot, sprinting, and through the gap; no jumping in place, no snapping forward | B-05 | Pass | `99941b4` | Session I, 2026-12-06, on the played world, by play, after the last fixes: 44 blocks: about three quarters of the way at 10 seconds, at the yard's gap by 25. No jump in position. Before: Session G, 2026-12-05 to 06, on the played world, by play: its owner 41 blocks off round a house: it was half way after 10 seconds and beside them after 18, read by position four times; no jump in position. The owner, playing the same build, led it from the house to the town several hundred blocks away on foot (server log). Before: New in this change. Backed by `follow_long_walk_open_ground` and `follow_long_walk_round_a_wall`. Watch for stutter when it starts each leg (every 32 blocks or so it looks again). |
| MOV-15 | A yard walled with trapdoors | The yard of issue 6: a low wall of trapdoors set upright, a gap in the front, a flat-trapdoor path to the door, lanterns inside. With Ranger outside a side wall, stand on the path by the door | It walks round to the gap and in, and stops about 3 blocks from you. It does not hop at the wall, does not stand on it, does not step on the lanterns, and says nothing | B-05 | Not run | | New in this change, for issue 6. Backed by `follow_round_trapdoor_yard`, `follow_round_pane_yard`, `follow_round_bars_yard` and `way_terrain_thin_shapes`. Session F's yard is the place to try it. |
| MOV-16 | Cannot keep up | Teleport or fly more than 128 blocks away; then go to another world; then come back within 20 blocks | Within a second one chat line: "Ranger cannot keep up with you. It waits at x y z." with where it stands, and nothing more while you are away. When you come back it walks to you. `/companion come` brings it at once at any time | B-05 | Pass | `5f01a7f` | Session G, 2026-12-05 to 06, on the played world, by play: its owner 446 blocks off: "Ranger cannot keep up with you. It waits at ...", once, and it stayed. The same line came three times in the owner's own play, each time once. Before: New in this change. Backed by `follow_cannot_keep_up`. 128 is the server's simulation distance less 2 chunks (10 chunks by default). If you go far enough that its chunk is unloaded, its body goes with it and comes back where it stood when that chunk is loaded again. Changed since, not yet seen by a person: if its chunk unloads before it has had a tick to see you gone, the line is said then, once, from where it stood (`follow_unloaded_as_its_owner_went_says_it_cannot_keep_up`). |
| MOV-17 | A fence on a raised base | Find a line of fences standing on a base one block high, such as a wall or curb with a fence on it, as it was built in the world (the paddock where issue 10 was seen will do). With Ranger following on the base, beside the fence, walk round the end of the fence and stand beyond it, 10 to 20 blocks from Ranger, so that a straight line from it to you meets the fence at a slant. Wait 20 seconds. Then stand straight beyond the fence from it and wait again. Then stand on the base beside the fence, `/companion come`, and walk round the end and beyond the fence again | Each time it walks along the base to the end of the fence, round it and to about 3 blocks from you, within about 20 seconds. It does not press into the fence or slide along it, and it does not hop. No chat line. If it does say "Ranger cannot find a way to you. It waits here.", read the `no way to its owner` line in the server log: it ends with where its search started and "a standing place" or "not a standing place"; note which, and where it stands | B-05 | Pass | `99941b4` | Session I, 2026-12-06, on the played world, by play, after the last fixes: past the same paddock fence twice more, from the same starting place with its owner 26 blocks off: beside them inside 7 seconds, and after a rejoin inside 23. No line about having no way in the session's log. Before: Session H, 2026-12-06, on the played world, by play: at the fenced paddock where issue 10 was seen, twice. From the same starting place its owner went 26 blocks off past the fence; it was beside them inside 7 seconds the first time, and after a rejoin inside 15. No line about having no way, and none in the log. Before: New in the fix for issue 10. Backed by `follow_fence_line_on_a_base_at_a_slant` (fences on a base, the owner at a slant) and `follow_from_inside_a_fence_cell` (its body put with its middle in a fence's cell). The set-up is found in the world, as built by its players; nothing is conjured. |
| MOV-18 | Down a drop | Find drops in the world as its players left them: a ledge three blocks above the ground below it (a terrace, a cliff step, the top of a wall), and, if there is one, a ledge three high topped with a slab or a dirt path. If there is none, make one by playing, in survival, on the copy of the world: a slab on a three-high ledge, and a drop of six with a step one block wide half way down. With Ranger following, step down each one and walk on 10 blocks; watch it, and read the server log for `took` | Off a ledge three blocks high it steps down and follows, with no damage. Off a slab or a path three blocks above the ground below, it does not step down: it goes round by another way down if there is one, else says once "Ranger cannot find a way to you. It waits here.". Down the drop of six by its step, when it goes round to get there, it lands on the step and then drops again, with no damage | B-05 | Not run | | New after `fcac741`. Backed by `follow_down_a_slab_drop_unhurt` (off a slab onto a slab, a fall of 3.0), `follow_down_two_drops_on_a_way_round` and `StepsTest`. Known: walking straight at you rather than on a way round, it can be carried past a step one block wide and fall both drops at once (6 blocks, 3.0 damage), seen in a server check run with that check's fence taken out; not fixed. |

### Pose

| ID | Case | Steps | Expected | Req | Result | Build | Note |
|---|---|---|---|---|---|---|---|
| POS-01 | Crouches with you | Hold sneak, then let go | It crouches while you sneak and stands when you stop | D-7 | Not run | | New in 360227a. Server side: the headless check `demo_pose_follows_owner` passes on 7e4e5b3. |
| POS-02 | Pose by command | Standing still: `/companion pose sleeping`, `sneaking`, `swimming` | It takes each pose and keeps its gear on | | Partial | b2de009 | Sleeping and sneaking seen. Swimming not tried. |
| POS-03 | Commanded pose ends when it moves | `/companion pose sneaking`, then walk away | It stands up and follows normally | D-7 | Fixed, needs retest | b2de009 | Failed on b2de009: it walked crouched. Changed in 360227a. Server side: the headless check `demo_pose_follows_owner` passes on 7e4e5b3. |
| POS-04 | Upright in a fight | Start a fight while it is crouched or lying down | It stands up to fight | D-7 | Not run | | New in 360227a. Server side: the headless check `demo_fight` passes on 7e4e5b3. |

### Gear and pack

| ID | Case | Steps | Expected | Req | Result | Build | Note |
|---|---|---|---|---|---|---|---|
| PCK-01 | Starts dressed | Join and look at it | Iron helmet, chestplate, leggings and boots, sword in the right hand, shield on the left arm | B-04 | Not run | | New in 360227a. The same kit given by command showed correctly on b2de009. |
| PCK-02 | Opening the pack | Right-click Ranger | A chest screen titled "Ranger's pack": four rows, then a worn row, your inventory below | D-1b | Pass | b2de009 | |
| PCK-03 | Empty worn slots are labelled | Take every worn item out, hover the bottom row | Each empty worn slot shows a pane named for its slot, for example "Helmet (empty)" | D-1b | Not run | | New in 360227a. |
| PCK-04 | Taking gear off | Move the helmet from the worn row to your inventory, close the pack | The body has no helmet; the helmet is a normal item you can wear | B-04 | Pass | b2de009 | |
| PCK-05 | Putting gear on, right slot | Drop a helmet on the helmet slot, close the pack | The body wears it | B-04 | Pass | b2de009 | Tester's word. |
| PCK-06 | Putting gear on, wrong slot | Drop a helmet on the boots slot | It moves to the helmet slot and the body wears it | D-1b | Fixed, needs retest | b2de009 | Failed on b2de009: it stayed put and did not show. Changed in 360227a; the headless check `pack_worn_row` passes. |
| PCK-07 | Shift-click to wear | With a worn slot empty, shift-click a matching piece in your own inventory | It goes straight onto the body | D-1b | Not run | | New in 360227a. |
| PCK-08 | Not wearable | Drop a dirt block on an armour slot | It moves to the storage rows | | Not run | | The headless check `pack_worn_row` passes. |
| PCK-09 | Markers stay put | Click, shift-click, press a number key and press drop on a slot marker and on the grey fillers | Nothing moves, drops or reaches your inventory | | Not run | | New in 360227a. |
| PCK-10 | Storage is only storage | Put a helmet in one of the top four rows | It is carried, not worn | D-1b | Pass | b2de009 | Tester's word. |
| PCK-11 | Hands hold anything | Put a pickaxe on the main-hand slot and a torch on the off-hand slot | Both show in its hands | B-04 | Not run | | |
| PCK-12 | Pack keeps its contents | Put items in storage, close, reopen | Everything is where you left it | | Not run | | |
| PCK-13 | Gear survives death | Let it die and return | It returns wearing what it wore | | Not run | | |

### Trade

| ID | Case | Steps | Expected | Req | Result | Build | Note |
|---|---|---|---|---|---|---|---|
| TRD-01 | Trade screen | Sneak and right-click Ranger | The vanilla trade screen titled "Ranger", offering 1 emerald for 3 bread | D-1b | Retired | b2de009 | Retired 2026-12-04, when V2 was merged into `main`: replaced by REQ-01 onwards. On V1 it was "Pass" on `b2de009`. |
| TRD-02 | Making a trade | `/give @s emerald`, make the trade | You lose 1 emerald and gain 3 bread | D-1b | Retired | | Retired 2026-12-04, when V2 was merged into `main`: replaced by REQ-01 onwards. On V1 it was "Not run". |

### Fighting

For these, first `/gamemode creative` so mobs ignore you, and `/time set night` so undead mobs do not burn.

| ID | Case | Steps | Expected | Req | Result | Build | Note |
|---|---|---|---|---|---|---|---|
| CMB-01 | Mob command | On peaceful: `/companion mob zombie` | A message says the difficulty is now easy; a zombie appears 8 blocks ahead | | Pass | b2de009 | |
| CMB-02 | Mobs go for it | Spawn a zombie and watch | The zombie walks to Ranger and hits it | D-4 | Partial | b2de009 | Baby zombies killed it (8dbe890). Slimes chased it (b2de009, tester's word). Not yet watched from start to finish. |
| CMB-03 | Faces and closes in | Spawn a mob 8 blocks away, stand to one side | Ranger walks to the mob and keeps facing it, not you | B-05 | Fixed, needs retest | b2de009 | Failed on b2de009: it stood and turned back to face the tester. Changed in 360227a. Server side: the headless check `demo_fight` passes on 7e4e5b3. |
| CMB-04 | Strikes | Watch a fight; read the log | Its arm swings, the mob flashes red, the log shows "struck ZOMBIE for 7.0" | B-05 | Not run | | Server side: the headless check `demo_fight` passes on 7e4e5b3. |
| CMB-05 | Being hit | Watch it take a hit | Red flash and a small knock back; the log shows "took ... damage" | D-4 | Not run | | |
| CMB-06 | Holding ground | `/companion hold`, then spawn a mob | It stays where it is, faces the mob and strikes when the mob arrives | B-05 | Not run | | New in 360227a. |
| CMB-07 | Leash | Start a fight, then go more than 16 blocks away | It leaves the fight and follows you | B-05 | Not run | | New in 360227a. |
| CMB-08 | Death | Take its armour off and let mobs kill it | It falls over and fades like a player; a chat message says it will be back | D-4 | Partial | 8dbe890 | It died and the message showed. Nobody noted the animation. |
| CMB-09 | Return | With no monster within 10 blocks of your bed, wait 5 seconds after it dies. Then again with no bed set | It appears at your bed, then walks to you. With no bed: at the world's spawn. The chat line when it dies says where: "Ranger was killed. It comes back at your bed in 5 seconds, once no monster is within 10 blocks there." | | Not run | | Rewritten in this change (owner, 2026-12-05: "Only on /companion come"). Under the old expectation, beside you, it was Pass on 8dbe890. Backed by `demo_return_at_respawn_point`, `demo_return_owner_in_air` and `demo_first_join_at_bed`. Changed since, not yet seen by a person: with no ground at the place it comes back to, the line that it waits names that place as it is when it tries, so a bed set or lost while it is dead is named as it is (`demo_waiting_names_the_place_it_tries`). |
| CMB-10 | Return is safe | Let it die with mobs near your bed | It stays away while a monster is within 10 blocks of your bed (or the world's spawn), then appears there. The chat message says so; the log shows "return delayed". | | Fixed, needs retest | 8dbe890 | Issue 1. Failed on 8dbe890: it returned beside the tester and was killed again. Changed in 1a2a877. Changed again in this change: the monsters that count are those near where it comes back, not near you. Changed again since, not yet seen by a person: you being dead no longer holds it back (the owner, 2026-12-07: "So why not resurrect the companions while I am dead? That is fine as long as I am still logged into the server"), so the case no longer has you die. Server side: `demo_safe_return`. |
| CMB-11 | Hit by you | In survival, punch it | Knock back and a red flash | B-03 | Not run | | |
| CMB-12 | Slimes | `/companion mob slime` (a medium slime), let it reach Ranger | The slime's touch damages it (log: "took ... damage"), and Ranger fights it | D-4 | Fixed, needs retest | b2de009 | Issue 2. On b2de009 slimes chased it but could never hurt it. A touch rule was added in 1a2a877; the headless check `slime_touch_damage` passes. |
| CMB-13 | Arm swing by command | `/companion swing` | One arm swing | | Partial | b2de009 | The command was sent and the tester saw no problem. Not captured. |

### Shield and food

Nobody tells Ranger to block or eat; it decides from what is happening (D-7). For these, `/gamemode creative` and `/time set night` as for Fighting. To hurt Ranger without a mob, switch to survival and punch it.

| ID | Case | Steps | Expected | Req | Result | Build | Note |
|---|---|---|---|---|---|---|---|
| SHD-01 | Shield up in a fight | `/companion mob zombie`, watch from the side | While the zombie is after it, Ranger holds its shield up in front of it, turned to the zombie | B-04 | Not run | | New in 9a361f8. Server side: the headless check `demo_fight` passes on 7e4e5b3. |
| SHD-02 | Shield drops to swing | Keep watching the fight | The shield comes down for each sword swing and goes straight back up | B-04 | Not run | | New in 9a361f8. Say whether the up-and-down looks right or twitchy. Server side: the headless check `demo_fight` passes on 7e4e5b3. |
| SHD-03 | Blocked hits | Let the zombie hit it; read the log | Some hits make the shield sound with no red flash and no health lost; the log shows "blocked ... damage with its shield" | D-4 | Not run | | New in 9a361f8. The headless checks `shield_rule_blocks` and `shield_against_zombie` pass. In melee about half the hits should be blocked. |
| SHD-04 | Hits from behind land | Spawn two zombies and let them get on opposite sides of it | It faces one; hits from the other take health (log: "took ... damage") | D-4 | Not run | | New in 9a361f8. |
| SHD-05 | Shield down after the fight | Kill the mob, or `/difficulty peaceful` | The shield comes down and it follows you normally | | Not run | | New in 9a361f8. |
| SHD-06 | No shield, no block | Take the shield out of the off-hand slot, start a fight | It fights with no block pose; the log has no "blocked" lines | | Not run | | New in 9a361f8. |
| SHD-07 | Arrows | `/companion mob skeleton` | Arrows from the front stop on the shield (log: "blocked"); it closes in and fights | D-4 | Not run | | New in 9a361f8. |
| SHD-08 | Axe against the shield | `/companion mob vindicator` | For a player an axe hit knocks the shield aside for a few seconds | D-4 | Known gap | | Issue 3. The game does this for players only, so Ranger's shield stays usable. Its shield never wears down either. |
| EAT-01 | Starts with food | Open the pack | 8 bread in the storage rows | B-04 | Not run | | New in 9a361f8. `/companion kit` gives bread again only if it has none. |
| EAT-02 | Eats when hurt | Get it hurt by 5 health or more, then leave it with no mob near | The sword goes away, it holds bread and eats for about a second and a half, then holds the sword again. Log: "eating bread", then "ate bread, 5.0 health back" | B-04 | Retired | | Retired 2026-12-04, when V2 was merged into `main`: replaced by HUN-20. On V1 it was "Not run". New in 9a361f8. The headless checks `eat_bread` and `demo_meal` pass. Say what you see and hear while it eats: that part is unverified. |
| EAT-03 | Stops when food would be wasted | Keep watching; open the pack afterwards | It eats again until less than 5 health is missing, then stops. One bread is gone per meal. | | Retired | | Retired 2026-12-04, when V2 was merged into `main`: replaced by HUN-22. On V1 it was "Not run". New in 9a361f8. |
| EAT-04 | A fight interrupts a meal | Spawn a mob while it is eating | It stops eating, takes its sword and fights. Log: "stopped eating". That piece of bread is still in the pack. | | Not run | | New in 9a361f8. |
| EAT-05 | No food | Take all the bread out, get it hurt | It does not eat, and nothing else goes wrong | | Not run | | New in 9a361f8. |
| EAT-06 | Other food | `/give @s cooked_beef 4`, put it in the pack in place of the bread, get it hurt by 8 or more | It eats the beef and gets 8.0 health back | B-04 | Retired | | Retired 2026-12-04, when V2 was merged into `main`: replaced by HUN-32. On V1 it was "Not run". New in 9a361f8. |
| EAT-07 | Eats on the move | Walk away while it is eating | It follows you and finishes the meal | | Not run | | New in 9a361f8. |

### Sleep

Ranger sleeps when you do (D-10). Beds: `/give @s red_bed 2`. Night: `/time set night`. Nobody tells it to sleep or wake.

| ID | Case | Steps | Expected | Req | Result | Build | Note |
|---|---|---|---|---|---|---|---|
| SLP-01 | Sleeps in an empty bed | Place two beds a few blocks apart, sleep in one at night | Ranger walks to the other bed and lies in it: head on the pillow, lined up with the bed, on top of the covers | D-10 | Not run | | New in 1a2a877. The headless check `sleep_in_empty_bed` passes for where it lies. How it looks is unverified: say if it lies crooked, floats or sinks, and whether you notice its arm move twice as it lies down. |
| SLP-02 | Sleeps on the floor | With only your own bed in reach, sleep in it | Ranger lies on the floor right beside your bed, parallel to it, head level with your pillow | D-10 | Not run | | New in 1a2a877. The headless check `sleep_on_floor` passes for where it lies. Same things to look for as SLP-01. Server side: the headless check `demo_sleep_with_owner` passes on 7e4e5b3. |
| SLP-03 | Wakes with you | Leave the bed, or sleep until morning | It stands up and follows you. Log: "woke up" | D-10 | Not run | | New in 1a2a877. Server side: the headless check `demo_sleep_with_owner` passes on 7e4e5b3. |
| SLP-04 | Gives the bed back | After SLP-01 and waking, right-click the bed it used | You can sleep in it; it is not "occupied" | | Not run | | New in 1a2a877. |
| SLP-05 | A mob wakes it | In creative, with Ranger asleep, get out of bed, `/companion mob zombie`, get back in | It gets up, or does not lie down, and fights. It lies down again once the mob is dead and you are still in bed. | D-7 | Not run | | New in 1a2a877. Server side: the headless check `demo_mob_wakes_it` passes on 7e4e5b3. |
| SLP-06 | On hold it stays up | `/companion hold`, then sleep | It stays standing where it is | | Not run | | New in 1a2a877. Server side: the headless check `demo_hold_stays_awake` passes on 7e4e5b3. |
| SLP-07 | The night still passes | Sleep through to morning with Ranger asleep | Morning comes as it does without a companion | D-10 | Not run | | New in 1a2a877. The game counts players only (read from the game code). |
| SLP-08 | No clear floor | Put your bed in a nook with a wall on both long sides, no other bed near; sleep | It lies where it stands, turned parallel to your bed | D-10 | Not run | | New in 1a2a877. |

### Difficulty

| ID | Case | Steps | Expected | Req | Result | Build | Note |
|---|---|---|---|---|---|---|---|
| DIF-01 | Starts on peaceful | Start the server, read the log | `SPIKE\|demo\|difficulty\|demo\|PEACEFUL` | | Pass | b2de009 | |
| DIF-02 | Nothing attacks on peaceful | Stand around through a night | No hostile mob comes near | | Pass | b2de009 | |
| DIF-03 | Back to peaceful | After a mob command: `/difficulty peaceful` | Monsters vanish and stop spawning | | Not run | | |

## Cases that change with V2

These five cases described the V1 build. V2 was merged into `main` on 2026-12-04 (pull request 1, code build `64c1f4f`), where the behaviour is different on purpose. They are marked Retired in the tables above, with the cases in the last column in their place.

| Case | On the V1 build | Since V2 | Replaced by |
|---|---|---|---|
| TRD-01, TRD-02 | Sneak and right-click opens a trade: 1 emerald for 3 bread | It opens the request screen: what the companion can craft or smelt | REQ-01 onwards in [crafting](manualTest_companionCrafting.md) |
| EAT-02, EAT-03, EAT-06 | It eats when hurt, and each meal gives health back | It eats when hungry, sooner when hurt. A meal gives food level and saturation; health comes from being well fed. | HUN-20, HUN-22, HUN-32 in [hunger](manualTest_companionHunger.md) |

The V2 plans: [hunger](manualTest_companionHunger.md) (42 cases), [crafting and smelting](manualTest_companionCrafting.md) (46), [gathering](manualTest_companionGathering.md) (39). None has been run.

## Open issues

| # | Issue | Case | Seen on | State |
|---|---|---|---|---|
| 1 | After dying, the companion returned beside its owner after 5 seconds whatever was standing there, so it could die again at once | CMB-10 | 8dbe890 | Changed in 1a2a877, needs retest. Where it returns was decided by the owner on 2026-12-05 and built in this change: at their bed or the world's spawn, not beside them (issue 8), with the monster test made about that place. |
| 2 | Slimes, and by the same game code the other cube mobs, chase a companion but cannot damage it. Their contact damage applies only to players and iron golems (read from the 26.3 game jar). | CMB-12 | b2de009 | Changed in 1a2a877 for slimes, needs retest: a touching slime now makes its own attack. Magma cubes use the same rule and are unchecked. |
| 3 | A companion's shield never wears down, and an axe does not knock it aside. The game does both for players only (read from the game code, not seen by a person). | SHD-08 | 9a361f8 | Open. Hallonia would have to add both. A product decision: should a companion's gear wear out? |
| 4 | Beside an owner who is in the air, the companion is put in the air too, falls, and after dying is put back in the same place 5 seconds later. On joining a world where the owner was hovering 11 blocks up it fell and took 7.0 damage. While the owner flew at 40 to 90 blocks up it died 17 times in 2 minutes 8 seconds. Telling it to hold did not help: it is the return after death that places it. The same family as issue 1. See [player heuristics](player-heuristics.md), M6. | SES-05 | `29e5c8f` | Fixed in `d7a187d`, needs retest: every placement of the body goes through one rule that only uses ground it can stand on. |
| 5 | Following, the companion walks straight at its owner and jumps when it makes no headway. It does not look for a way round. The owner, 2026-12-05, on the played world, in survival: "When I am at the side of the house and run around the fenced front in to the house, the ranger character is stuck because it is trying to hop the fence rather than run around the fence like I did." In the owner's screenshots it stands outside the yard at the corner where the fence meets the house wall, jumping at a fence it cannot clear (a fence stops anything that jumps one block), while the owner stands inside, 3 to 4 blocks away. The server log has no line about it: it does not say it is stuck ([player heuristics](player-heuristics.md), M7 and M4). It only reaches its owner again when they are more than 24 blocks away and it is brought to them. Read from the code: `FollowSteering` steers by direction only. The same steering walks it to a tree, a field, a table or a furnace, where it gives up after 200 ticks. | MOV-05, MOV-08, MOV-11 | `bb5fa51` | Fixed in part on `8f55b30` (a branch build): it goes round a plain fence (server checks) and went round at the yard in one of two tries by play. The rest, issue 6, is fixed in this change, needs retest. |
| 6 | It says it has no way when there is one. At a yard walled with upright trapdoors one block high, with a gap 3 blocks from its owner, it planned a route it could not walk, was stuck on it three times, and after 9 seconds said "Ranger cannot find a way to you. It waits here." The hypothesis that the search took the top of the thin wall for a step it could jump onto was refuted for trapdoors by a check on that build (it held for panes and bars, which it jumped). What a check found instead: with the side wall's boards on the yard side, it walks into the wall's block, the search starts from the cell beyond the board and plans straight through it, and every route is stuck on its first step. Giving up after three tries at the same route, with other routes untried, was a fault too | MOV-11, MOV-12, MOV-15 | `8f55b30` | Fixed in this change, needs retest: a body stands only on what holds its footprint, every step is swept across the edge it crosses, a step it was stuck on is left out of the next searches, and it gives up only after 5 routes in a row stuck or none found. The log line names the step it was last stuck on. |
| 7 | Brought beside its owner, the companion was put where it takes damage. Its owner stood facing a dirt wall 2 blocks ahead; the companion appeared 2 blocks in front of them and took 1.0 damage every half second from its first tick, with its armour not counted, as a body does inside a block. It died after 61 seconds. After it came back it took none in the 20 seconds watched. Reproduced by a check: the body was put where the owner's facing put it, 0.17 from the wall's face, so its body, 0.6 wide, reached 0.13 into the wall | SES-05, MOV-07, MOV-10 | `8f55b30` | Fixed in this change, needs retest: every placement stands it in the middle of a block where the way-finding would stand a body. Seen working on `5f01a7f`: brought by `/companion come` to the same place facing the wall, it stood in the middle of the block before the wall and took no damage. |
| 8 | The companion is teleported to its owner. Beyond 24 blocks it is put beside them, as it is on joining, after dying and on `/companion come`. The owner, 2026-12-05: "Ranger should not be teleporting to me". ([player heuristics](player-heuristics.md), M8.) For following this is decided: it walks. Asked which arrivals may still place it beside them, the owner, 2026-12-05: "Only on /companion come" | MOV-07, MOV-14, MOV-16, SES-01, SES-07, CMB-09 | `8f55b30` | Fixed in `5f01a7f`: following walks however far, and says once when it cannot keep up; joining is where it stood, or at the owner's bed or the world's spawn; it comes back after dying at the bed or the world's spawn; `/companion come` and `/companion fresh` put it beside its owner. Retested by play and passing: a long walk on foot with no jump in position (MOV-14) and appearing where it stood on joining again (SES-07), both on `99941b4`; the one line that it cannot keep up (MOV-16), on `5f01a7f`. Its other cases are not closed: SES-01 is Partial (on `5f01a7f` it appeared at the bed on a first join; the join with no bed was not tried), and MOV-07 and CMB-09 have not been run as cases (seen on `5f01a7f` outside a case: after a death it came back at the bed, "It comes back at your bed in 5 seconds", and `/companion come` fetched it). |
| 9 | While its owner is where it cannot follow (in the air), it makes a search of 2,000 cells every 2 seconds for as long as that lasts | MOV-12 | `8f55b30` | Fixed in this change, needs retest: after a search that finds nothing the wait doubles, from 2 seconds to 20, and goes back to 2 when its owner moves. |
| 10 | It walks itself against a fence and then finds no way. Twice in 20 minutes on `5f01a7f`, both beside a fenced paddock: the log has `no way to its owner: ... no route after looking at 1 cells`, and it stood still until fetched. The second time, read by block tests: its body's middle was inside the cell of a fence in a line of fences, on a base one block high, pressed against the fence from one side, 19 blocks from its owner, having walked 8 blocks towards them in 2 seconds. A search that starts in a fence's cell can take no step. Walking straight at its owner is what put it there | MOV-11, MOV-17, SES-07 | `5f01a7f` | Fixed in this change, needs retest. Proved by a check on the code before the fix: with its middle put in a fence's cell on a curb, it said "no route after looking at 1 cells", as in play; walking straight at an owner beyond a fence at a slant, its middle was in the fence's cell for 145 ticks, sliding along it. Now, walking straight, before each stride it asks whether the step into the next block its line enters is one it could take, and looks for a way at once if not; with its middle where it cannot stand, it first walks back to the middle of the last block it stood in (or, just put there, the nearest it can get to) and looks from there; and it says it has no way only after that, with the log saying where its search started and whether a body can stand there. The two single hits of fall damage seen in the same play were looked at too. The guess that a drop the walk rules allow (three blocks, counted by block) is a longer fall from floor to floor, and that this hurts, is refuted: the game rounds fall damage down to a whole number, the fall less 3, so a fall of 3.5 off a slab costs nothing (check `follow_down_a_slab_drop_unhurt`). Walking straight off a ledge of 4 blocks did cost 1.0, and of 5, 2.0; walking straight now asks the same question as a route, so it stops at such a ledge. A hit of 0.5 cannot be fall damage by the game's rule, and its cause is not known. Seen working on the played world on `0520886` (MOV-17): past the same fence twice, with no line about having no way. Seen working again on `99941b4`, the last build before the merge (MOV-17, twice). |

Fixed and waiting for a retest:

| Issue | Case | Seen on | Fixed in |
|---|---|---|---|
| In a fight it kept turning back to face its owner | CMB-03 | b2de009 | 360227a |
| A pose set by command stuck, so it walked crouched | POS-03 | b2de009 | 360227a |
| Gear only showed from one exact unmarked slot each | PCK-06, PCK-03 | b2de009 | 360227a |
| It returned into the fight that killed it | CMB-10 | 8dbe890 | 1a2a877 |
| Slimes could not hurt it | CMB-12 | b2de009 | 1a2a877 |
| Following, it hopped at a fence instead of going round (issue 5) | MOV-11 | `bb5fa51` | `8f55b30` and `5f01a7f`. Seen in part on `0520886`: it went round the yard each time, but whether it hopped was not watched (MOV-11 Partial) |
| It said it had no way at a yard walled with upright trapdoors (issue 6) | MOV-11, MOV-12, MOV-15 | `8f55b30` | `5f01a7f`. Seen in part: no line about having no way at the same yard on `5f01a7f` or `0520886`; MOV-12 and MOV-15 not yet rerun |
| Brought beside its owner, it was put partly inside a wall (issue 7) | SES-05, MOV-10 | `8f55b30` | `5f01a7f`, seen working there: `/companion come` facing the wall, no damage. SES-05 and MOV-10 not yet rerun |
| It was teleported to its owner (issue 8) | MOV-07, MOV-14, MOV-16, SES-01, SES-07, CMB-09 | `8f55b30` | `5f01a7f`. Retested and passing: MOV-14 and SES-07 on `99941b4`, MOV-16 on `5f01a7f`. MOV-07 and CMB-09 not yet run as cases; SES-01 Partial |
| It searched every 2 seconds while there was no way (issue 9) | MOV-12 | `8f55b30` | `5f01a7f`. Not yet retested |
| It walked itself against a fence on a base and then found no way (issue 10) | MOV-11, MOV-17, SES-07 | `5f01a7f` | `0520886`, retested and passing (MOV-17, SES-07) |
| On normal difficulty, night spawns killed the tester before anything could be looked at | DIF-01, DIF-02 | 8dbe890 | b2de009, retested and passing |

Found by the headless checks, and worked around:

- On Paper a raised shield stops nothing for a companion unless the plugin applies the block, because Paper's damage event keeps a block only for players. The plugin applies it ([finding 7](../spikes/body-paper/README.md#findings)), so SHD-03 should pass. Not yet reported to the Paper project.

Seen, and not a fault in this code:

- On peaceful, about a dozen horse-shaped mobs burned at sunrise. Most likely zombie horses, which peaceful does not remove (not confirmed).

## Run log

| # | Date | Build | Tester | What was run | Outcome |
|---|---|---|---|---|---|
| 1 | 2026-12-03 | 8dbe890 | Owner | First join, normal difficulty | Killed within moments by baby zombies, twice. SES-01 and CMB-09 seen; issue 1 found. |
| 2 | 2026-12-03 | b2de009 | Owner | About 20 minutes on peaceful, then easy. 49 screenshots and the server log. | Looks, pack, trade, two poses and walking passed. Three faults found (fight facing, stuck pose, worn row), all changed in 360227a. Issue 2 found. |
| 3 | | 7e4e5b3 | | Not run yet. Step-by-step order: [run 3 checklist](manualTest_companionBody_run3.md). On 2026-12-04 the owner moved testing to the V2 build ("Lets move wholesale to v2"): the server on `localhost:25598` now runs it, in the [standard test world](../spikes/body-paper/test-world/README.md), and these cases are run there. | Start with the five "Fixed, needs retest" cases (CMB-03, POS-03, PCK-06, CMB-10, CMB-12), then MOV-03, then the sleep, shield and food cases. |
