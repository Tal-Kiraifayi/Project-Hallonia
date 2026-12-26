# Lying down: walk to the bed, lie down from beside it

- **Status:** Proposed. Nothing is built.
- **Answers:** issue [#44](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/44). Not issue #47 (a low ceiling over the bed), which needs its own failing check first.
- **Read at:** `a463a084`. Facts about our code are Verified by reading; nothing was run. Paper classes are in `spikes/body-paper/src/main/java/dev/hallonia/spike/paper/`.

## 1. The rulings

- Owner, 2026-12-06: "Yes to all.", to this as it was put: "Bed placement: walk to the bed and lie down from beside it." ([player heuristics](player-heuristics.md), "Lying down in a bed").
- Owner, 2026-12-05, asked which arrivals may still place a companion beside them: "Only on /companion come" (the same list, "Teleporting"; and M8: it gets to its owner on its own feet). The floor beside the owner's bed is such a place, so it is walked to as well.

## 2. Today

- With its owner asleep in a bed, a companion that follows, within 16 blocks and with nothing to fight, picks a place to lie once: the nearest empty bed within 8 blocks of the owner's, else the floor beside the owner's bed, else where it stands (`Sleep.chooseSpot`, `Sleep.onFloorBeside`).
- It walks straight at that place, with no way round, and lies down within 1.2 blocks of it **or after 40 ticks, wherever it is** (`Sleep.java:67`). `lieDown` then puts the body there. That is the put from a distance.
- The bed is marked occupied when it is chosen, before the walk (`Sleep.java:117`), and unmarked by `wake`.
- A meal in hand is not ended when it goes to bed: the sleep branch returns before `meal.tick`, and only a fight calls `meal.interrupt` (`DemoCompanion.restOrFollow`).

## 3. What the game does

Read in the game's 26.3 source. A player may use a bed from up to 3 blocks across and 2 up or down of either half (`ServerPlayer.bedInRange`). A villager walks to its bed and lies down from within 2 blocks (`SleepInBed`). Both are moved onto the bed as they lie down, and the bed is marked occupied then, not before. So one short move onto the bed is the game's own way; what goes is the move from across the room.

## 4. Design

**D1. The 40 ticks go.** It lies down only where it has walked to. No other clock takes their place: the owner getting up ends it, as today.

**D2. Beside the bed is a cell that shares a side with either half of it** and has a standing place (`Terrain.standingHeight`) at the bed's height or one block up or down. Of those, the one nearest the body. The foot end counts, because a bed in an alcove can be reached only from there.
- Not chosen: only the cells beside the pillow. A chest or a wall there would leave a good bed unused.
- Not chosen: the bed itself as the goal. The way could lead over the bed.

**D3. It walks there with `FollowSteering.walkRoundTo`,** the walk that fetches a drop behind a trunk, with a stop of 0.5 and a start of 0.7 from the cell's middle, so that the search ends on that cell. It has arrived when the walk stands, within 0.7 across and one block up or down of the cell, on the ground. For a place on the floor the cell is the place itself.

**D4. Three places, in order; each is tried once in one sleep of the owner.**

| Place | Taken when | Next place when |
|---|---|---|
| 1. The nearest empty bed, by today's search | there is one with a cell beside it | there is no way to it |
| 2. The floor beside the owner's bed, by today's rule | a side has two clear floor blocks | there is no way to it |
| 3. Where it stands, turned as the owner's bed | always, once it is on the ground | |

- "No way" is any of: `walkRoundTo` answers false (more than 24 blocks), `hasNoWay()`, `isLeftBehind()`, or it stands without having arrived. The next place starts with `forgetTheWayRound()`.
- Place 3 is today's answer to a bed in a nook, and moves the body nowhere.
- Not chosen: stay up when there is no way. An empty bed in the next room, behind a shut door, is common, and it would then stand all night beside a free floor.
- Not chosen: try every bed in reach. It is more searches for a case the floor already answers.

**D5. The bed is marked occupied as it lies down,** in `lieDown`, and only if it is still an empty bed on that tick; if not, it chooses again, with the same search. Reason: the walk can now take longer, and a player's bed must not read as taken by a companion still on its way.
- **`wake` must then unmark only a bed this companion marked.** Today it unmarks the bed it chose. Unchanged, it would free a bed that a player took during the walk.

**D6. A meal in hand ends as it sets off,** with `meal.interrupt(body)`, as for a fight.

**Unchanged:** when it goes to bed and when it gets up, the fight before the sleep, the pose, the search for a bed, and the night: a companion is not counted for skipping it.

**Accepted:** with only one player on the server the night can pass about 5 seconds after they lie down, so a companion from far off may arrive too late to lie down. It holds nobody up (heuristic D2). When doors are built (issue #45), a bed behind a shut door may become a bed with a way to it; nothing here changes for that.

**Standards:** the way-finding and the walk are used as they are (Adopt). Where to lie down from is a rule of the game, for which there is no outside standard; the game's own range is made stricter to fit the ruling (Adapt).

## 5. Checks, written first

| Check | Scene | Holds |
|---|---|---|
| `sleep_walks_the_whole_way` | An empty bed 14 blocks from the body, open floor | No tick before it lies down moves it further than a sprint does; on the tick it lies down it was in a cell beside the bed. Fails today |
| `sleep_walks_round_to_a_bed` | The same bed behind a wall with a gap | It lies in the bed, and got there through the gap. Fails today: it is put there |
| `sleep_no_way_to_the_bed` | The empty bed walled in; clear floor beside the owner's bed | It lies on that floor; the walled bed is never marked. Fails today |
| `sleep_no_way_at_all` | Both walled off from the body | It lies where it stood. Fails today |
| `sleep_bed_taken_on_the_way` | A player's mark is put on the bed during the walk | It does not lie there, and the mark is still there after `wake`. Fails today |
| `sleep_ends_its_meal` | It eats as its owner lies down | The meal is over, and nothing is lost from the pack. Fails today |

These hold today and must go on holding: `sleep_in_empty_bed`, `sleep_on_floor`, `demo_sleep_with_owner`, `demo_hold_stays_awake`, `demo_mob_wakes_it`, `sleep_bed_search_reads_no_unloaded_chunk_and_loads_none`. That a walk fits their limits of ticks is a Hypothesis.

By hand, in the [body test plan](manualTest_companionBody.md): SLP-01 and SLP-02 gain "walks all the way, no jump at the end"; SLP-08 stays; new cases for a bed in the next room with the door shut, and for a bed in an alcove.

## 6. Order of work

One pull request: the checks, then `Sleep`, then the one line in `DemoCompanion` for the meal, then the documents (the test plan, and "Not built that way yet" in the heuristics). It goes after #323, which changes `DemoCompanion`. It needs a headless run. The mod has no sleep yet: when it is built there, D2 to D5 hold for it too, as the game's `startSleeping` does not ask how far away the body is.
