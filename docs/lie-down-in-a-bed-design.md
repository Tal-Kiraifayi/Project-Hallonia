# Lying down: walk to the bed, lie down from beside it

- **Status:** Proposed. Built for the Paper plugin on issue 44, in `Sleep`, `DemoCompanion`, `BedMarkUpkeep`, `WorldBeds` and the core's `BedSide` and `BedMarks`, with all 18 checks of the design written (the row for water as two checks, so 19 in all), and thirteen more of what may change, throw or go away on the way. On 2026-12-26, on `b0a4165`, 22 of the 24 written then passed in five full runs of five. `sleep_gives_the_bed_back_when_its_area_unloads` failed in all five; D8 is the mend. `sleep_not_in_deep_water` failed in all five; its mend is in the check. With both, on `73aae51b` (includes `0faacaaa`), all 29 written by then passed (Tested on 2026-12-26, run 51996715669, five passes). What came after that run (whose bed it is, a record from elsewhere, and a companion moved while asleep, with their three checks) passed in five of five Paper passes of GitHub run 52035258958 on 3509c2e6 (Tested). The manual cases and the mod are not done.
- **Answers:** issue [#44](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/44). Not issue #47 (a low ceiling over the bed), which needs its own failing check first.
- **A design of its time:** section 2 describes the code before issue 417, as read at `a463a084`, and no longer how a companion behaves. What holds today is in [player heuristics](player-heuristics.md), section 9 (House rules, row Night).
- **Read at:** `a463a084`. Facts about our code are Verified by reading; nothing was run. Paper classes are in `spikes/body-paper/src/main/java/dev/hallonia/spike/paper/`; some have since moved into packages below that folder, such as `home` and `world`.

## 1. The rulings

- Owner, 2026-12-06: "Yes to all.", to this as it was put: "Bed placement: walk to the bed and lie down from beside it." ([player heuristics](player-heuristics.md), "Lying down in a bed").
- Owner, 2026-12-05, asked which arrivals may still place a companion beside them: "Only on /companion come" (the same list, "Teleporting").
- **Superseded (owner, 2026-12-26):** the floor beside the owner's bed as the fall-back, which was Proposed and never ruled. The owner ruled on a card: "If there is a bed that is empty and untaken within 30 blocks, they can go seek out that bed if they don't come to harm and there's no monsters nearby. Otherwise, if there's no bed, they can stand guard by the player's bed until dawn." So a free bed within 30 blocks of the owner's bed if the way is safe, otherwise standing guard by the owner's bed until dawn. See [player heuristics](player-heuristics.md), section 9 (Night), and issue 417. Places 1 and 2 below and D4 are read with that change; the floor (place 2) is gone.

## 2. Before issue 417

- Before issue 417 (superseded by the ruling above, see section 9 of the player heuristics): with its owner asleep in a bed, a companion that follows, within 16 blocks and with nothing to fight, picks a place to lie once: the nearest empty bed no more than 8 blocks along either axis and 2 up or down from the owner's, else the floor beside the owner's bed, else where it stands (`Sleep.chooseSpot`, `Sleep.onFloorBeside`).
- It walks straight at that place, with no way round, and lies down within 1.2 blocks of it **or after 40 ticks, wherever it is** (`Sleep.tick`, as read at `a463a084`). `lieDown` then puts the body there. That is the put from a distance.
- The bed is marked occupied when it is chosen, before the walk (`Sleep.chooseSpot`, as read at `a463a084`), and unmarked by `wake`, whoever is in it by then.
- `lieDown` does not look at whether the body was moved: `putAt` answers false when the game or a plugin refuses, and the body is then "asleep", weightless, where it stood (`Sleep.lieDown`, as read at `a463a084`). A bed that is broken under it is never noticed, either.
- A meal in hand is not ended when it goes to bed: the sleep branch returns before `meal.tick`, and of what can come up in a tick only a fight calls `meal.interrupt` (`DemoCompanion.restOrFollow`).

## 3. What the game does

Read in the game's 26.3 source. A player may use a bed from up to 3 blocks across and 2 up or down of either half (`ServerPlayer.bedInRange`). A villager walks to its bed and lies down from within 2 blocks (`SleepInBed`). Both are moved onto the bed as they lie down, and the bed is marked occupied then, not before. So one short move onto the bed is the game's own way; what goes is the move from across the room. A player is refused a bed with a monster within 8 blocks sideways and 5 up or down of it (`ServerPlayer.startSleepInBed`); for the companion it is 10 sideways and 5 up or down (owner, 2026-12-26, heuristics section 9).

**Waking (issue #47).** Read in the 26.3 source (`LivingEntity.stopSleeping`, `AbstractBedBlock.findStandUpPosition`): a body that wakes is put in a cell round the bed where its type fits, and with none the game puts it 0.1 above the bed, inside a ceiling. Ours does the same when a body lying under a low ceiling does not fit standing (`Sleep.standUpWhereItFits`: the nearest cell beside the bed), and where the game would put it inside the ceiling ours stays where it lay. A difference from the game. The stand-up itself is Tested on Paper (`sleep_stands_up_where_a_body_fits`, run 182, 5 of 5, planted faults shown three ways); that a body with no such cell stays where it lay is read in the code and not run.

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

**D4. Three places, in order.** A place to which there was no way is not tried again while the owner sleeps. Since issue 417 (owner, 2026-12-26: "A, but the companion can ONLY sleep in beds") place 1 is several beds: one that fails closes only itself, four at most are tried in a round, and on guard a new round begins every 200 ticks (`NightBeds`). A bed that was taken, broken or had a monster near, or on the way to which the companion got stuck, is open again in the next round; only one that a search found no way to, with no step left out of it, or one straight above or below, or one it was refused, stays closed for the night (`WayRound.hasNoWayAtAll`, `BedSide.isOnTheWrongFloor`).

| Place | Taken when | Next place when |
|---|---|---|
| 1. The nearest empty bed that has a cell beside it, in the reach of today's search | there is one | there is no way to it |
| 2. ~~The floor beside the owner's bed, by today's rule~~ Superseded 2026-12-26: standing guard by the owner's bed until dawn | a side has two clear floor blocks | there is no way to it |
| 3. Where it stands, turned as the owner's bed | it is on the ground and not in water (`isInWater()`) | |

- "No way" is any of: `walkRoundTo` answers false (more than 24 blocks), `hasNoWay()`, `isLeftBehind()`, or it stands on the ground and has not arrived. The last one covers a body straight under or over the cell: the walk measures across only, so it sees no distance to go and looks for no way up or down. It takes the next place, as with a shut door.
- **Every place, the first too, starts with `forgetTheWayRound()`.** A companion that was following may already stand with "no way" to its owner, and `walkRoundTo` keeps that answer. Without this the first two places would be given up with no search made.
- **Which places had no way is kept in `Sleep` until the owner gets up** (or the companion is removed). Until issue 511 an order to hold cleared it too; now that ends the trip only (`stopTheTrip`). `wake` alone does not clear it, because a fight calls `wake` too, and today so does the leash. After a fight it goes on with the places that are left (D7).
- Superseded 2026-12-26 (issue 417): the leash yields to the walk to a bed, so a walk past it closes nothing. Before: **a walk that takes it more than 16 blocks from its owner counts as no way.** The sleep is asked for only within that leash (`Stance.ownerWithinLeash`), and a way round a wall can lead out of it. It would else walk out, be called back, and set off again all night.
- A walk that is left unfinished ends with `forgetTheWayRound()` too, as the fetching of drops does (`TreeDrops.pause`), so that following does not take over the way to the bed.
- Superseded 2026-12-26 (issue 417): it lies down in a bed only; with no post to get to either it stands guard where it is, awake, in water too. That last resort can still be in an exit, or beside the owner's bed where the owner gets up. Before: place 3 is today's answer to a bed in a nook, and moves the body nowhere. In the air it waits to land. In water, shallow or deep, it stays awake (`steering.stop()` on each tick keeps it afloat), where today it lies down in the water. A body that hangs in a cobweb or on a ladder, off the ground, stays awake too.
- Superseded 2026-12-26 (issue 417): the post is read on every tick; built over, another is chosen. Before: **the floor is read on every tick too.** If one of its two blocks is no longer clear floor, it chooses again: the other side if that is clear, else place 3.
- Not chosen: stay up when there is no way. An empty bed in the next room, behind a shut door, is common (written before a companion opened doors, issue #45), and it would then stand all night beside a free floor.
- **One side of a bed is tried.** With no way to the nearest side that bed is given up, though another side might have been reached. (Until the owner's answer of 2026-12-26 only one bed was tried.) The cells round a bed nearly always lie in one room, and the floor answers the rest. Not chosen: a search for every side of every bed.

**D5. The bed is read on every tick, and marked only as the companion lies down in it.**
- **On the walk,** if the block is no longer the head of an empty bed (taken, broken, turned, not loaded), it chooses again, and the next nearest empty bed may be taken: there was no "no way", so place 1 is still open. (Issue 417: that bed is left out until the next round.) With no other bed it goes on to place 2, and from there to place 3. Whether it has arrived is asked of the bed as it is on that tick.
- **Before lying down** it asks whether its owner may use the bed (issue 511, [decision 14](decisions/0014-other-plugins-are-asked-in-the-owners-name.md)): a bed that is refused stays closed for the night, and all is looked at again after the question.
- **Lying down,** the body is moved first. Only if `putAt` answers true are the bed marked, the gravity taken away and the sleep begun. If it answers false, nothing else has changed, and it counts as no way to that place. A plugin asked about the move can let it through and still change the bed or send the body elsewhere, so the bed and the body's place are read again after it. With a bed no longer empty the body is moved back to where it stood, and that counts as no way too: that bed is given up for the night, since a plugin that changes one bed so would change it again. With floor filled in the move the body is moved back as well, and it chooses again as on the way there (D4): the filled side is no longer clear, so it is not chosen twice. If a plugin sent either move elsewhere, or refused the one back, the body is left where it is, awake, with its gravity and no bed marked; that place is given up, and no other is tried until the next tick, which asks first whether its owner is near. Place 3 needs no move.
- **Asleep,** if the block is no longer a bed marked occupied, or someone else sleeps in it, its own mark is gone with the bed: it gets up, unmarks nothing, and chooses again.
- **Moved while asleep,** more than half a block from where it lay (`/companion come`, or a plugin's teleport), it gets up and gives the bed back on its next tick. With its owner still in bed it then chooses again as on any tick, so it walks back to a bed.
- **`wake` unmarks only a bed that this companion marked,** and only if the block is still a bed head, marked, that faces the same way: it can be called on a tick on which the sleep did not look. When no `wake` can do it, D8 does. A bed broken and put back the same way round between two looks, with someone asleep in it, is told apart by the sleeper (D8). One case cannot be: the same, marked by a plugin or a command with nobody in it. Its mark would then be cleared. That is left so, as the looks are one tick apart. If something throws half way, `wake` gives back the mark and the gravity, each on its own, and what could not be given back is tried again on the next call.
- Reason for marking late: the walk can now take longer, and a player's bed must not read as taken by a companion still on its way.

**D6. A meal in hand ends as it sets off,** with `meal.interrupt(body)`, as for a fight.

**D7. `DemoCompanion` tells `Sleep` what has happened, which today looks the same each time.** Every way out of the sleep now calls `wake(body)`, with no reason, so `Sleep` could not keep D4.

| When | Call | What `Sleep` does |
|---|---|---|
| Each tick, before it looks for something to fight | `ownerInBed(the owner sleeps)`, also while it stands still; and `stopTheTrip()` while it does not follow | On false the first clears the memory of places with no way and of refused beds, also in the middle of a fight; the second keeps both |
| A fight begins | `wake(body)`, as today | Gets up. A walk that was going on closes no place |
| The body goes: death, a new body, removal, and its area unloaded | `ownerInBed(false)` first, so that a `wake` that throws does not keep the memory; then `wake(body)`. The `wake` is there today for the first three, and is new in `leavingWithItsArea` | Clears the memory and gets up. While there is no body no tick would clear it, and the next night would begin with last night's closed places |
| The sleep is not asked for on this tick (`DemoCompanion.restOrFollow`) | `leave(body, steering)`, new | Gets up as `wake` does. A walk that was going on ends with `forgetTheWayRound()`. It closes no place (until issue 417 a walk past the leash closed the place it went to). That a throw as the tick reads where the owner is stays inside its protected part is checked by reading only: no check makes it throw there |

- **The area unloaded, before issue 44:** `leavingWithItsArea` does not call `wake`. The bed stays marked as taken until there is a new body and the owner is up (or a fight, or the leash, wakes it). A new body that comes while the owner still sleeps counts as asleep where it stands. Read in the code, not tested. Now `wake` ends the sleep there, and D8 has given the bed back already.

**D8. A bed that a companion marked is given back while its chunk is still loaded, whoever is left to do it.** The marks are held in one set for the whole server (`BedMarks` in the core), apart from the companion and its body. The first two mends failed because they left it to the sleeper: one wrote the bed on the companion's next tick, when the chunk was gone, which loaded the area again and made a body there (five runs of five on 2026-12-26); the other kept the mark in `Sleep` for later, where a removal lost it and a second bed took its place (found in review, not run).

Two ways were compared:

| | (a) Remember the mark apart from the body, and give the bed back as its area loads | (b) Give the bed back in the unload itself |
|---|---|---|
| Remembered after the unload | The mark, until the area loads | Nothing |
| The plugin stopped or taken out while the area is away | The bed stays marked on disk until the plugin is there again | The bed is free on disk |
| Bed A, then bed B while A is away | Needs a list | Nothing to do |
| A hard stop with the area loaded | Covered, if the record is on disk | Not covered |

**Chosen: (b), with the least of (a) for the hard stop alone.** (b) leaves nothing to lose. It can be done, because Paper calls `ChunkUnloadEvent` while the chunk is still loaded (read in Paper's 26.3 source, branch `ver/26.3`, and seen on a server of 26.3 build 273: Tested on 2026-12-26, run 51996715669, five passes). Seen: at each unload the bed is unmarked by the end of the event, the area is not loaded while it is let go, one body, and a bed read back from the save of an area unloaded outright is free. Read:
- `NewChunkHolder.handleFullStatusChange` calls it through `PaperHooks.onChunkNotBorder`. That has by then taken the chunk out of the chunks the world goes through (`World.getLoadedChunks`). Two things still stand in the event and end only after it: the lookup of full chunks, which `onChunkPostNotBorder` clears, and the chunk's own status. `World.isChunkLoaded` asks the lookup, so it is true in the event, and reading or writing a block there loads nothing. A comment in Paper's `ChunkHolder` says it too: "isChunkLoaded is still true and chunk can still be modified by plugins".
- The write is saved: `unloadStage2` saves a chunk that has changes after the event, unless a plugin asked for no save.
- It is called each time a chunk drops below full, also when the chunk stays in memory, which is when the body goes. The body's own event, `EntitiesUnloadEvent`, comes just before it and would do no better: it names entities, and the bed's chunk is what matters.

| When | Who gives the bed back |
|---|---|
| It gets up, dies, is made anew where it stands, is replaced, or is removed (its owner left, `/companion fresh`, the plugin's or the server's stop) with its body in the world | `wake`, as before |
| Its area unloads | `BedMarkUpkeep`, in the unload. Whatever comes later, a removal, a stop, `/companion come` and a second bed, finds nothing left to do |
| A step threw, and nobody asks again | The unload of the chunk, or the plugin's stop, which gives back all that is still held |
| A hard stop or a crash | The next load of the chunk, or the plugin's next start for a chunk loaded before it |

**The hard stop** follows the pattern this repository has for operator rights ([HAL-DEF-5](known-issues.md): written down before it is given, undone at the next start) and for bodies read back from a save (`SavedBodies`: looked at as each chunk loads, and once at the start). The record is kept in the bed's own chunk (Paper's persistent data of a chunk), not in a file: one save holds the mark and the record, so neither is to be on disk without the other (read, Hypothesis), and nothing is forced to disk as it lies down. A mark and its record read back from a save are undone (Tested on 2026-12-26, run 51996715669, five passes); a real crash no check stages. The record goes with the mark, so it is there after a load only if nothing ran to clear it.

- **Only its own mark.** The bed at the place must be a head block, marked, that points as it did, and nobody else may sleep in it. That last is asked of the game's own sleep: each player's bed, and what else sleeps at that place among the loaded entities. A companion's body only lies there and does not count. If someone does, the block is left and only the record goes. This tells a bed replaced after a crash, or between two looks, from the companion's own. A mark is held as an object, not as a place: a companion whose bed was given back cannot free the same bed once another has marked it.
- **Only its own chunk's record.** A chunk copied or moved from elsewhere brings a record of beds in another chunk. What is not of a bed in the chunk that holds the record, by its place and the world's height, is dropped from that record, and the place it names is neither read nor written.
- **Nothing is loaded for a bed.** Every step asks first whether the chunk is loaded, and no body is made for it. A sleeper whose bed no longer stands gets up and chooses again.
- **Not chosen:** to read the bed as a new body is made. The body may come in another place, or never.
- **Limits.** While a chunk unloads or loads, only players are sure to be found asleep: other entities are put away before `ChunkUnloadEvent`, and may come after `ChunkLoadEvent`. A villager's bed could then lose its mark, which lets a player use it. That needs a bed replaced since the mark, and the tick before the unload finds the villager. With the plugin taken out after a hard stop, the bed stays marked until it is broken. The same holds if another plugin asks that the chunk is not saved as it unloads and the plugin is gone afterwards; with the plugin there, the next load frees it.

**Unchanged:** when it goes to bed and when it gets up, the fight before the sleep, the pose, how far it looks for a bed, and the night: a companion is not counted for skipping it.

**A limit of this design:** with only one player on the server the night can pass about 5 seconds after they lie down, so a companion from far off may arrive too late to lie down. It holds nobody up (heuristic D2). Since issue #45 a bed behind a shut wooden door or fence gate that the owner may open is a bed with a way to it (Tested, GitHub server run 166 at c7d18158, 2026-12-31); nothing else here changes for that. The way to one bed may lead over another, as it may today.

**Standards:** the way-finding and the walk are used as they are (Adopt). Where to lie down from is a rule of the game, for which there is no outside standard; the game's own range is made stricter to fit the ruling (Adapt).

## 5. Checks, written first

As designed for issue 44. Since issue 417 every "lies on the floor" and "lies where it stands" below reads "stands guard, awake"; the scenes as they are now are in the [list of checks](../spikes/body-paper/README.md).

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
| `sleep_gives_the_bed_back_when_its_area_unloads` | Asleep in an empty bed when its area is unloaded | The bed is free by the end of the unload, before any new body; the area is not loaded and no body is made there while it is let go; the bed is free as the area loads, before the plugin hears of it, and the new body goes to it. Failed 5 of 5 on 2026-12-26 on the first mend |
| `sleep_bed_given_back_is_saved_with_its_area` | The same, the area far off, saved and unloaded outright | The same, the bed read back from the save. Guards the write in the unload |
| `sleep_removed_while_its_area_is_away_leaves_the_bed_free` | As the first, and the companion removed while the area is away | Nothing loads the area, and the bed is free as it loads. Fails with the mark kept in `Sleep` |
| `sleep_bed_replaced_and_slept_in_is_left_to_the_sleeper` | Between two looks its bed is replaced by one the same way round, and a villager sleeps in that | It is up on the next tick, the bed stays marked, the record is gone. Fails on a look at the block alone. A player in the bed is a unit test (`BedMarksTest`): no check can put a real one there |
| `sleep_called_while_asleep_gives_the_bed_back` | Asleep in a bed, called to its owner's side with the owner still in bed | On the next tick it is up and the bed is free; then it lies in the bed again. Fails on a look at the bed alone |
| `bed_mark_record_from_another_chunk_is_dropped` | A chunk with the record of a marked bed in another chunk, which is let go | The record is dropped, the other chunk is not loaded, and the bed there stays marked. Fails on taking every record as the chunk's own |
| `sleep_second_bed_while_the_first_is_away` | Asleep in bed A as its area goes; called elsewhere, asleep in bed B; bed A's area loads; back to bed A | Bed A is free as its area loads, bed B once it is up, and it sleeps in bed A again. Fails with one mark kept in `Sleep` |
| `bed_mark_left_by_a_stop_is_undone_as_its_area_loads`, `bed_mark_left_by_a_stop_is_undone_at_the_start` | A marked bed with its record and no sleeper; beside it a bed marked by someone else, and one with a record that points another way (the first) or that a villager sleeps in (the second) | The first bed is free and the record gone; the others stay marked. Fails without the record |
| `sleep_not_a_bed_closes_nothing` | On its way to an empty bed, the block the owner lies in is no bed for one tick | It goes on to the same bed. Guards the rule: passes today |
| `sleep_fight_reopens_nothing` | The empty bed walled in, so that place 1 is closed; then a mob comes and is killed while the owner sleeps | It goes back to the floor beside the owner's bed, with no new search for the bed. Fails today |
| `sleep_bed_taken_on_the_way` | A player's mark is put on the bed during the walk; a second empty bed is near | It lies in the second bed, and the first is still marked after `wake`. Fails today |
| `sleep_bed_taken_and_no_floor` | The same with no second bed, and no clear floor beside the owner's bed | It lies where it stands, and the first bed is still marked. Fails today |
| `sleep_move_refused` | A listener cancels the move onto the bed | The bed is not marked, the body keeps its gravity, and it takes the next place. Fails today |
| `sleep_bed_broken_under_it` | The bed is broken while it sleeps, and a new one, marked by a player, is put there two ticks later | It gets up when the bed goes and, with no other bed, goes on guard (issue 417); the new bed stays marked after it leaves. Fails today |
| `sleep_ends_its_meal` | It eats as its owner lies down | The meal is over, and nothing is lost from the pack. Fails today |

These hold today and must go on holding: `sleep_in_empty_bed`, `sleep_on_floor`, `demo_sleep_with_owner`, `demo_hold_stays_awake`, `demo_mob_wakes_it`, `sleep_bed_search_reads_no_unloaded_chunk_and_loads_none`. That a walk fits their limits of ticks is a Hypothesis.

By hand, in the [body test plan](manualTest_companionBody.md): SLP-01 and SLP-02 gain "walks all the way, no jump at the end"; SLP-08 stays; new cases for a bed in the next room with the door shut, and for a bed in an alcove.

## 6. Order of work

One pull request: the checks, then `Sleep`, then `DemoCompanion` (the meal of D6 and the calls of D7), then the documents (the test plan, and "Not built that way yet" in the heuristics). It goes after #323, which changes `DemoCompanion`. It needs a headless run. The mod has no sleep yet: when it is built there, D2 to D5 hold for it too, as the game's `startSleeping` does not ask how far away the body is.
