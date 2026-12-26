# Lying down: walk to the bed, lie down from beside it

- **Status:** Proposed. Built for the Paper plugin on issue 44, in `Sleep`, `DemoCompanion` and the core's `BedSide`, with all 18 checks of section 5 written (the row for water as two checks, so 19 in all), and five more of what may change or throw on the way; Hypothesis, no server has run it. The manual cases and the mod are not done.
- **Answers:** issue [#44](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/44). Not issue #47 (a low ceiling over the bed), which needs its own failing check first.
- **Read at:** `a463a084`. Facts about our code are Verified by reading; nothing was run. Paper classes are in `spikes/body-paper/src/main/java/dev/hallonia/spike/paper/`.

## 1. The rulings

- Owner, 2026-12-06: "Yes to all.", to this as it was put: "Bed placement: walk to the bed and lie down from beside it." ([player heuristics](player-heuristics.md), "Lying down in a bed").
- Owner, 2026-12-05, asked which arrivals may still place a companion beside them: "Only on /companion come" (the same list, "Teleporting").
- **Proposed, not ruled:** the floor beside the owner's bed is walked to in the same way. Neither ruling names it; it follows from both.

## 2. Today

- With its owner asleep in a bed, a companion that follows, within 16 blocks and with nothing to fight, picks a place to lie once: the nearest empty bed no more than 8 blocks along either axis and 2 up or down from the owner's, else the floor beside the owner's bed, else where it stands (`Sleep.chooseSpot`, `Sleep.onFloorBeside`).
- It walks straight at that place, with no way round, and lies down within 1.2 blocks of it **or after 40 ticks, wherever it is** (`Sleep.java:67`). `lieDown` then puts the body there. That is the put from a distance.
- The bed is marked occupied when it is chosen, before the walk (`Sleep.java:117`), and unmarked by `wake`, whoever is in it by then.
- `lieDown` does not look at whether the body was moved: `putAt` answers false when the game or a plugin refuses, and the body is then "asleep", weightless, where it stood (`Sleep.java:91-98`). A bed that is broken under it is never noticed, either.
- A meal in hand is not ended when it goes to bed: the sleep branch returns before `meal.tick`, and of what can come up in a tick only a fight calls `meal.interrupt` (`DemoCompanion.restOrFollow`).

## 3. What the game does

Read in the game's 26.3 source. A player may use a bed from up to 3 blocks across and 2 up or down of either half (`ServerPlayer.bedInRange`). A villager walks to its bed and lies down from within 2 blocks (`SleepInBed`). Both are moved onto the bed as they lie down, and the bed is marked occupied then, not before. So one short move onto the bed is the game's own way; what goes is the move from across the room.

## 4. Design

**D1. The 40 ticks go.** It lies down only where it has walked to. No other clock takes their place: the owner getting up ends it, as today.

**D2. Beside the bed is a cell that shares a side with either half of it** and has a standing place (`Terrain.standingHeight`) at the bed's height or one block up or down. Of those, the one nearest the body. The foot end counts, because a bed in an alcove can be reached only from there.
- Not chosen: only the cells beside the pillow. A chest or a wall there would leave a good bed unused.
- Not chosen: the bed itself as the goal. It would end standing on the bed, and the ruling says from beside it.

**D3. It walks there with `FollowSteering.walkRoundTo`,** the walk that fetches a drop behind a trunk, with 0.4 blocks from the cell's middle as both the stop and the start. So a body that stands is inside that column, and never in the next one, 0.6 off, which a start of 0.7 would let pass. Starting and stopping on one distance does no harm here: it lies down on the tick it stands.

**It has arrived when all of this holds:**
- the call answered true and `isWalking()` is false (a body can stand still for a stride and yet be walking);
- it is on the ground;
- the cell its feet are in is itself beside the bed by D2. The search may end in the right column one block up or down of the cell it was sent to, so where it stands is asked, not where it was sent. For a place on the floor the cell must be that place, at its height.

**D4. Three places, in order.** A place to which there was no way is not tried again while the owner sleeps.

| Place | Taken when | Next place when |
|---|---|---|
| 1. The nearest empty bed that has a cell beside it, in the reach of today's search | there is one | there is no way to it |
| 2. The floor beside the owner's bed, by today's rule | a side has two clear floor blocks | there is no way to it |
| 3. Where it stands, turned as the owner's bed | it is on the ground and not in water (`isInWater()`) | |

- "No way" is any of: `walkRoundTo` answers false (more than 24 blocks), `hasNoWay()`, `isLeftBehind()`, or it stands on the ground and has not arrived. The last one covers a body straight under or over the cell: the walk measures across only, so it sees no distance to go and looks for no way up or down. It takes the next place, as with a shut door.
- **Every place, the first too, starts with `forgetTheWayRound()`.** A companion that was following may already stand with "no way" to its owner, and `walkRoundTo` keeps that answer. Without this the first two places would be given up with no search made.
- **Which places had no way is kept in `Sleep` until the owner gets up** (or the companion is told to hold, or is removed). `wake` alone does not clear it, because a fight calls `wake` too, and today so does the leash. After a fight it goes on with the places that are left (D7).
- **A walk that takes it more than 16 blocks from its owner counts as no way.** The sleep is asked for only within that leash (`Stance.ownerWithinLeash`), and a way round a wall can lead out of it. It would else walk out, be called back, and set off again all night.
- A walk that is left unfinished ends with `forgetTheWayRound()` too, as the fetching of drops does (`TreeDrops.pause`), so that following does not take over the way to the bed.
- Place 3 is today's answer to a bed in a nook, and moves the body nowhere. In the air it waits to land. In water, shallow or deep, it stays awake (`steering.stop()` on each tick keeps it afloat), where today it lies down in the water. A body that hangs in a cobweb or on a ladder, off the ground, stays awake too.
- **The floor is read on every tick too.** If one of its two blocks is no longer clear floor, it chooses again: the other side if that is clear, else place 3.
- Not chosen: stay up when there is no way. An empty bed in the next room, behind a shut door, is common, and it would then stand all night beside a free floor.
- **One bed and one side of it are tried.** With no way to the nearest side, place 1 is given up, though another side or another bed might have been reached. The cells round a bed nearly always lie in one room, and the floor answers the rest. Not chosen: a search for every side of every bed.

**D5. The bed is read on every tick, and marked only as the companion lies down in it.**
- **On the walk,** if the block is no longer the head of an empty bed (taken, broken, turned, not loaded), it chooses again, and the next nearest empty bed may be taken: there was no "no way", so place 1 is still open. With no other bed it goes on to place 2, and from there to place 3. Whether it has arrived is asked of the bed as it is on that tick.
- **Lying down,** the body is moved first. Only if `putAt` answers true are the bed marked, the gravity taken away and the sleep begun. If it answers false, nothing else has changed, and it counts as no way to that place. A plugin asked about the move can let it through and still change the bed or send the body elsewhere, so the bed and the body's place are read again after it. With a bed no longer empty the body is moved back to where it stood, and that counts as no way too: place 1 is given up, since a plugin that changes one bed so would change it again. With floor filled in the move the body is moved back as well, and it chooses again as on the way there (D4): the filled side is no longer clear, so it is not chosen twice. If a plugin sent either move elsewhere, or refused the one back, the body is left where it is, awake, with its gravity and no bed marked; that place is given up, and no other is tried until the next tick, which asks first whether its owner is near. Place 3 needs no move.
- **Asleep,** if the block is no longer a bed marked occupied, its own mark is gone with the bed: it gets up, unmarks nothing, and chooses again.
- **`wake` unmarks only a bed that this companion marked,** and only if the block is still a bed head that faces the same way: it can be called on a tick on which the sleep did not look. One case cannot be told apart: the bed is broken, and the same bed is put back and taken by a player, all between two looks. Its mark would then be cleared. That is left so, as the looks are one tick apart. If something throws half way, `wake` gives back the mark and the gravity, each on its own, and what could not be given back is tried again on the next call.
- Reason for marking late: the walk can now take longer, and a player's bed must not read as taken by a companion still on its way.

**D6. A meal in hand ends as it sets off,** with `meal.interrupt(body)`, as for a fight.

**D7. `DemoCompanion` tells `Sleep` what has happened, which today looks the same each time.** Every way out of the sleep now calls `wake(body)`, with no reason, so `Sleep` could not keep D4.

| When | Call | What `Sleep` does |
|---|---|---|
| Each tick, before it looks for something to fight | `ownerInBed(following and the owner sleeps)` | On false it clears the memory of places with no way, also in the middle of a fight |
| A fight begins | `wake(body)`, as today | Gets up. A walk that was going on closes no place |
| The body goes: death, a new body, removal, and its area unloaded | `ownerInBed(false)` first, so that a `wake` that throws does not keep the memory; then `wake(body)`. The `wake` is there today for the first three, and is new in `leavingWithItsArea` | Clears the memory and gets up. While there is no body no tick would clear it, and the next night would begin with last night's closed places |
| The sleep is not asked for on this tick (`DemoCompanion.java:569`) | `leave(body, steering, beyondLeash)`, new | Gets up as `wake` does. A walk that was going on ends with `forgetTheWayRound()`. The place it walked to is closed only if `beyondLeash` is true and the owner is still in bed |

- **`beyondLeash` is asked for itself** (`!stance.ownerWithinLeash(body)`; a throw counts as false). That the sleep was not asked for is no proof: the same line is reached when the block the owner lies in is not a bed, and when the question throws. Neither closes a place.
- **The area unloaded, today:** `leavingWithItsArea` does not call `wake`. The bed stays marked as taken until there is a new body and the owner is up (or a fight, or the leash, wakes it). A new body that comes while the owner still sleeps counts as asleep where it stands. Read in the code, not tested. Giving the mark back may load the bed's chunk once; it is asked for on a tick, not in the unload itself.

**Unchanged:** when it goes to bed and when it gets up, the fight before the sleep, the pose, how far it looks for a bed, and the night: a companion is not counted for skipping it.

**A limit of this design:** with only one player on the server the night can pass about 5 seconds after they lie down, so a companion from far off may arrive too late to lie down. It holds nobody up (heuristic D2). When doors are built (issue #45), a bed behind a shut door may become a bed with a way to it; nothing here changes for that. The way to one bed may lead over another, as it may today.

**Standards:** the way-finding and the walk are used as they are (Adopt). Where to lie down from is a rule of the game, for which there is no outside standard; the game's own range is made stricter to fit the ruling (Adapt).

## 5. Checks, written first

| Check | Scene | Holds |
|---|---|---|
| `sleep_walks_the_whole_way` | An empty bed 14 blocks from the body, open floor | No tick before it lies down moves it further than a sprint does; on the tick it lies down it was in a cell beside the bed. Fails today |
| `sleep_from_the_next_cell` | It stands still 0.6 blocks from the middle of the cell beside the bed, in the cell further out | On the tick before it lies down, its feet are in the cell beside the bed. Guards the start of 0.4: a start of 0.7 fails it. Today's code may pass it |
| `sleep_from_the_wrong_floor` | The bed is on a platform four blocks up; the body stands on the ground, with room over its head, straight under the cell beside the bed. Clear floor beside the owner's bed | It is never put on the bed above, the bed is never marked, and it lies on the floor beside the owner's bed. Fails today |
| `sleep_walks_round_to_a_bed` | The same bed behind a wall with a gap | It lies in the bed, and got there through the gap. Fails today: it is put there |
| `sleep_no_way_to_the_bed` | The empty bed walled in; clear floor beside the owner's bed | It lies on that floor; the walled bed is never marked. Fails today |
| `sleep_no_way_at_all` | Both walled off from the body | It lies where it stood. Fails today |
| `sleep_after_following_with_no_way` | It stands with no way to its owner; then the owner lies down in a place it can reach, with an empty bed near | It lies in that bed. Guards `forgetTheWayRound()` for the first place: passes today, by the 40 ticks |
| `sleep_not_in_shallow_water` and `sleep_not_in_deep_water` (one run each) | It stands in shallow water, and in a second run floats in deep water, with no way to either place | It stays awake. Fails today |
| `sleep_way_round_leaves_the_leash` | An empty bed near the owner's, whose only way leads more than 16 blocks from the owner; clear floor beside the owner's bed | It sets off for the bed once, is called back at the leash, and lies on the floor without trying the bed again. The owner gets up and goes to bed anew, and it sets off for the same bed again. Fails today: it is put on the bed |
| `sleep_new_body_starts_afresh` | Places 1 and 2 are closed; the companion dies; while it is away the owner gets up and lies down again, and the way to the bed is opened. With the owner still up as it came back, its first tick would forget the places, and the check would not see the clearing with the body | It goes to the bed. Guards the clearing with the body. Fails today, at its first step: nothing is closed, and it is put on the bed the first night |
| `sleep_gives_the_bed_back_when_its_area_unloads` | Asleep in an empty bed when its area is unloaded | The bed is given back without loading the area: no body is made there while it is let go, and once it is loaded the bed is given back before the new body chooses one. Fails today |
| `sleep_not_a_bed_closes_nothing` | On its way to an empty bed, the block the owner lies in is no bed for one tick | It goes on to the same bed. Guards the rule: passes today |
| `sleep_fight_reopens_nothing` | The empty bed walled in, so that place 1 is closed; then a mob comes and is killed while the owner sleeps | It goes back to the floor beside the owner's bed, with no new search for the bed. Fails today |
| `sleep_bed_taken_on_the_way` | A player's mark is put on the bed during the walk; a second empty bed is near | It lies in the second bed, and the first is still marked after `wake`. Fails today |
| `sleep_bed_taken_and_no_floor` | The same with no second bed, and no clear floor beside the owner's bed | It lies where it stands, and the first bed is still marked. Fails today |
| `sleep_move_refused` | A listener cancels the move onto the bed | The bed is not marked, the body keeps its gravity, and it takes the next place. Fails today |
| `sleep_bed_broken_under_it` | The bed is broken while it sleeps, and a new one, marked by a player, is put there two ticks later | It gets up when the bed goes, and the new bed stays marked after `wake`. Fails today |
| `sleep_ends_its_meal` | It eats as its owner lies down | The meal is over, and nothing is lost from the pack. Fails today |

These hold today and must go on holding: `sleep_in_empty_bed`, `sleep_on_floor`, `demo_sleep_with_owner`, `demo_hold_stays_awake`, `demo_mob_wakes_it`, `sleep_bed_search_reads_no_unloaded_chunk_and_loads_none`. That a walk fits their limits of ticks is a Hypothesis.

By hand, in the [body test plan](manualTest_companionBody.md): SLP-01 and SLP-02 gain "walks all the way, no jump at the end"; SLP-08 stays; new cases for a bed in the next room with the door shut, and for a bed in an alcove.

## 6. Order of work

One pull request: the checks, then `Sleep`, then `DemoCompanion` (the meal of D6 and the calls of D7), then the documents (the test plan, and "Not built that way yet" in the heuristics). It goes after #323, which changes `DemoCompanion`. It needs a headless run. The mod has no sleep yet: when it is built there, D2 to D5 hold for it too, as the game's `startSleeping` does not ask how far away the body is.
