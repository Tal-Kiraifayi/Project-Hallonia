# 10. The presence slows down, and never stops, remaking a body the platform keeps reading as gone

- **Status:** Confirmed. The owner, 2026-12-21, answering the questions in the pull request that proposed this record: "1.B", "2 yes, 3 add recovery line, 4 log only" and, on the constants, "Keep all". Everything below that goes beyond those words is this record's own wording. Nothing is built. Every constant below is still an estimate, kept by the owner.
- **Standard:** exponential back-off on a repeated failure, as the core already does for a way search ([`SearchBackoff`](../../core/src/main/java/dev/hallonia/spike/core/SearchBackoff.java)); the circuit breaker (Nygard, *Release It!*) as the option it is weighed against.
- **Disposition:** Adapt. A back-off, keyed to this fault's own sign, with no open state: the presence never stops trying.
- **Issue:** [#250](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/250); known issue TD-30. Related: [#248](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/248) (HAL-DEF-15) and [#251](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/251) (TD-31).

Labels used here: **Fact** is read in the code at `ed85372`; **Tested** is seen in a headless run, as the row or issue named reports it; **Hypothesis** is not seen; **Estimate** is a number chosen, not measured.

## Context

What the core does today (Fact):

- `BodyPresence.tick()` reads a body that is not in the world, with health above 0, as gone with its chunk (`wasUnloaded`). It says "unloaded with its chunk: waits at x y z until that is loaded again", tells the rest of the companion (`leavingWithItsArea`: on Paper, work paused and a meal stopped), takes the body out and aims the next body where it stood (`Arrival.aimWhereItStood`).
- In the same call, with no body, it tries for one. If the chunk where it stood reads loaded, a new body is made at once, in the same tick, and it says "body spawned" (`bodyMade`: a new steering and worker on Paper). The unit test `theNextBodyStartsAtTheHealthKept` shows both in one tick.
- If that chunk reads not loaded, nothing is made: the arrival tries again every 20 ticks (`Arrival.RETRY_TICKS`). A real unload goes this way.
- So a platform that keeps reading a live body as gone gets one new body per companion per tick and two presence lines per tick. Nothing limits it.

What has been seen:

- **Tested (TD-30, #250).** With the Paper plugin's `MannequinBody#isInTheWorld` made to answer no for every body, a checks run made bodies tick after tick, ran out of memory after about two minutes and was ended by hand. Confined to one check's chunk, the same fault made 21 bodies in 21 ticks. The fault was staged in the product's adapter for the whole run; that is why it flooded everything.
- **Tested (HAL-DEF-15, #248).** On the mod, before the fix, a body made in the tick its chunk became full was not found by the level's lookup for 3 to 15 ticks, by run, in the runs made. On each of those ticks the presence made another body: 7 bodies in the failing check. The fix is in the mod's adapter; the presence was not changed.
- **Hypothesis.** On Paper, if another plugin cancels the body's spawn, `World#spawn` returns a mannequin that never entered the world. It would read as not in the world at full health, and today's rule would make one every tick. Not read in Paper's source for this record, not tested. If true, this loop can be reached without any fault of ours.

## The sign of the fault

A real loss and a misread differ at the moment the loss is found:

- **Real loss.** The body's chunk has dropped below full. Both platforms' ground then reads that chunk as not loaded. Paper's `WorldGround` asks `World#isChunkLoaded` (Fact), which is true only once the chunk is full, as TD-28 says. The mod's `LevelGround` asks `FullChunks.isFull` (Fact), Tested by `ground_chunk_loaded_only_when_full`. So the presence waits.
- **Misread.** The body reads gone while the chunk where it stood reads loaded. That is the staged fault and the #248 case.

This record calls the second a **suspect loss**: a body found gone with its chunk on a tick when the ground reads that chunk loaded. **Hypothesis:** a real loss is almost never suspect; it would need a chunk to unload and load again between two of the companion's ticks. To be noted in the checks (see "Measured before and after").

A run of suspect losses is always at one place: each new body is aimed where the last one stood (Fact). So the count needs no place of its own.

## Options

Two cases for each: a **short misread** (#248-like: 3 to 15 ticks, then right) and a **lasting misread** (the staged fault, or a spawn refused every time). Numbers are per companion. The back-off and stop numbers use the constants under "Constants" (Estimate).

| Option | Short misread | Lasting misread | What undoes it |
|---|---|---|---|
| **A. Leave it** | As today: one body per tick of the misread, then kept (Tested: 7 bodies on the mod before the fix) | 20 bodies a second, 1,200 a minute; 2,400 presence lines a minute (two per remake, derived from the code). Memory ran out in about 2 minutes in the staged run (Tested, cause not measured) | Nothing: it lasts as long as the misread |
| **B. Back-off** (recommended) | Up to 16 in a row: as today, nothing new logged. A longer one: the body is back at most one wait after the misread ends (1 second for a misread up to about 36 ticks) | 16 remakes at once, then waits of 1, 2, 4, 8, 16 and 20 seconds, then one every 20 seconds. About 22 remakes and 46 lines in the first minute, then about 3 remakes and 6 lines a minute. One notice line as it slows, one as a body stays again | By itself: a body that stays 5 seconds ends the run of losses. Also a real loss, a death, a new presence (join, `fresh`, restart). `come` makes a body at once at any time |
| **C. Stop after N, one log line** | Up to 16: as today. Longer: no body at all until something undoes the stop; the owner stands by the place and is told the companion is too far away | 16 remakes and about 34 lines, then nothing. The companion is away from then on: every command is answered "too far away" | Only from outside: the owner's `come`, a join, `fresh`, a restart, or the chunk read not loaded on a try |
| **D. Grace for a new body** | A body made fewer than G ticks ago is not taken out when it reads gone. Covers #248 without a second body | Still one remake every G ticks, without end. Bounded, not slowed | Nothing needed |
| **E. Keep the body, stop remaking** | The misread body stays; no second one | No new bodies; the old one is kept while it reads gone | When it reads in the world again |
| **F. One budget for the whole server** | As today unless many companions misread at once | A cap on remakes per tick across all companions; each companion's own loop goes on at its share | Nothing needed |

Why not the others:

- **A** leaves a log and memory flood one adapter mistake away, and the spawn-refused case (Hypothesis) away from any mistake of ours.
- **C** strands a companion in a real case. The longest misread seen is 15 ticks (Tested); a stop at 16 has one tick of margin, on a number measured in a few runs on a quiet server. A stopped companion also needs the owner to know to type `come`. A variant that takes the companion out, as the session does for a throw, is the same with a harder undo.
- **D** changes what the presence answers: for G ticks a body that is gone reads as here. It does not slow a lasting misread enough, and #248 is already fixed in the adapter.
- **E** cannot tell a live misread body from one the game removed. On Paper a body kept in a chunk below full comes back valid beside the next body (Fact, the javadoc of `lostWithItsChunk`). Two bodies is worse than a flood.
- **F** is not needed once each companion is slowed: the total is the number of companions times a small rate.

## Decision (Confirmed)

**B.** The presence counts suspect losses in a row. The first 16 are remade at once, as today. From the 17th, the next body is tried only after a wait, which starts at 1 second and doubles after each further suspect loss, up to 20 seconds. The first time a run of losses is slowed, the presence says so once in the log, and once more when a body stays again. The presence never stops trying. Nothing new is said in chat.

In detail:

- **What is gated:** only the making of the next body. The body that reads gone is still taken out on the tick it is found, as today, for the reason in E.
- **What counts:** a suspect loss. A loss whose chunk reads not loaded is a real one: it is not counted and it ends the run.
- **What ends a run** (count to 0, wait back to the first):
  - a body that stays in the world for 5 seconds;
  - a real loss, its chunk read not loaded;
  - the companion's death (`letGo`);
  - a new presence: a join, `/companion fresh` or a restart. The count is held in memory only, in the presence.
- **A later chunk load.** The core has no chunk-load event; it only asks the ground at each try (Fact). If the place's chunk unloads during a wait, the next try finds it not loaded: that is a real wait, and the run ends. When it loads again the body is made as today.
- **`/companion come`.** It still makes a body beside the owner at once when there is none, wait or not (as today). It does not end the run: if the platform still misreads, the next loss is slowed at the next wait. The owner's own typing bounds how often that can happen.
- **The notices.** One line in the log when the run is first slowed, for example: "its body keeps reading as gone where it stands: the next body waits, longer each time, until one stays". One line when a slowed run ends because a body stayed 5 seconds, for example: "its body stays again where it stands: the next loss is remade at once". A run that was never slowed ends with no line. Wording for the change to settle. Today's two lines per loss and remake are kept; the wait bounds them.
- **Log only.** Neither notice is told to the owner in chat; what the owner hears is the existing "too far away" line, as below.
- **Both platforms.** The rule is in the core and acts the same on both, so it needs no platform tag (Fact: the tag rule is for differences).

### Constants (all Estimate, kept by the owner)

| Constant | Value | Why that number |
|---|---|---|
| Suspect losses remade at once | 16 | Above the longest misread seen, 15 ticks (HAL-DEF-15), so no case seen so far would have been slowed. Costs under a second of the flood |
| First wait | 20 ticks (1 s) | The arrival's own retry (`Arrival.RETRY_TICKS`) |
| Longest wait | 400 ticks (20 s) | The way search's longest wait (`SearchBackoff.LONGEST_WAIT_TICKS`). Also how long a body can be late once the fault ends |
| A body that has stayed | 100 ticks (5 s) | Many times the longest misread seen; short next to the waits |

How the lasting-misread numbers follow (per companion, body living one tick each): losses at ticks 0 to 15 are remade at once; the 17th, at tick 16, waits 20 ticks; then 40, 80, 160, 320, 400 and 400. By tick 1,200: 23 losses, 22 remakes, 1 notice, so 46 lines. After that, one loss and one remake about every 401 ticks. Off by a tick either way by how the change counts.

### What the owner hears while slowed

`TimeAway` tells the owner "too far away" once a time away reaches 200 ticks, and the time away ends only when the presence no longer answers away (Fact). During a wait the presence is away: no body, the place kept (Fact). A body made in the same tick is asked at once, and a body that already reads gone is away too (Fact: `Presence.answer` asks away first). So under the staged fault, the #248 shape and a refused spawn, the time away never ends: the owner is told once, about 10 seconds in, today and under B alike. **Hypothesis:** it repeats only if each new body reads in the world for at least one tick before it reads gone again; then each wait of 200 ticks or more (320 and 400) gives one line, about three a minute at the longest wait. **Confirmed (question 2):** the too-far-away line is told at most once in a run of suspect losses, for that case too. "Cannot keep up" is said once until the steering resets it (Fact, `NoWayNotice`); whether a run of new bodies resets it was not traced.

## Measured before and after

The numbers, per companion, over a fixed scene:

1. Bodies made per tick and per minute, counted by the check's own maker. Count only: keep no body.
2. Presence lines per minute, by kind: "unloaded with its chunk", "body spawned", the notice.
3. Lines told to the owner per minute: "too far away", "cannot keep up".
4. Memory: used heap at the start and end of the scene. **Noted, not judged:** a heap reading in a shared server moves with the collector and with other checks, so it would make a check vary. The bound that matters is judged through 1 and 2. Paper's checks run with `-Xmx2G` (Fact, `spikes/body-paper/build.gradle.kts`); the mod's limit was not read.
5. For the short misread: bodies made in the #248 scene. Today 1 on both platforms (Tested); it must stay 1.

**Staging the fault safely, on each platform.** Never in the product's adapter: that is how TD-30's run flooded every check, and with TD-31 open nothing ends such a run. Instead:

- The fault lives in one check. The check wraps the platform's own maker so that each body it makes answers "not in the world" while the fault is on, and passes every other call through, taking out included. The pattern is already there: the #248 check wraps the maker to count bodies, and the mod's `ThrowingBody` stands in for one call of a body.
- In a far chunk no other check uses, loaded and held by the check's own ticket, as `presence_keeps_a_body_made_as_its_chunk_becomes_full` does.
- For a fixed number of ticks, inside the check's own tick limit.
- On every way out, a throw and a timeout included, every body made is taken out and the chunk let go.
- A guard: the scene ends early, as failed, once more than 100 bodies are made. Today's core reaches that in about 100 ticks, so the "before" run is bounded. The change should never reach it.

**Unit tests, over the core's fakes** (`BodyPresenceTest` with `FakeBody.goneWithItsChunk` and `FakeGround.notLoaded`; a small pure class for the count and the wait, tested as `SearchBackoffTest` tests its class):

- A body that reads gone every tick with its chunk loaded: the first 16 remade at once, then at waits of 20, 40, 80, 160, 320, 400 and 400 ticks; an exact count of bodies over 2,000 ticks.
- The slowing notice is logged once per run; each loss and each remake still logs today's line.
- The recovery notice is logged once when a slowed run ends because a body stayed 100 ticks, and never for a run that was not slowed, nor for a run ended by a real loss, a death or a new presence.
- The body that reads gone is taken out on the tick it is found, also while slowed.
- A loss with its chunk not loaded is not counted and ends a run (today's `aBodyGoneWithItsChunkWaitsWhereItStood` stays as it is).
- A body that stays 100 ticks ends a run: the next 16 are at once again, and the notices may come again.
- A death ends a run.
- `come` during a wait makes a body beside the owner at once; the run is kept.
- The #248 shape: 15 suspect losses, then a body that stays: the same bodies and lines as today, no notice of either kind.
- Under a lasting misread, "too far away" told once, on the 200th tick away, as today.
- Told once in a run also when each new body reads in the world for one tick before it reads gone (question 2).
- Every existing core test passes unchanged. None stages more than one suspect loss in a row (Fact, read in `BodyPresenceTest` and `CompanionSessionTest`).

**Headless checks, each platform:**

- **New, on both, by the same id, scene and expected values:** `presence_slows_remaking_a_body_read_as_gone`. The fault on for 1,200 ticks, then off for 600. Judged: bodies made during the fault (the exact count from the constants), the slowing notice said once, the recovery notice said once after the fault ends, the lines counted exactly, what the owner was told, one body made after the fault ends and kept to the end, one companion mannequin in the chunk at the end. Memory noted. Seen failing first on today's core, where the guard ends it at 100 bodies. Five full runs out of five, as for any check whose outcome might vary.
- **A note in the checks of a real loss** (noted, not judged at first): whether the ground read the chunk loaded on the tick the loss was found. On Paper in `demo_unloaded_body_comes_back_where_it_stood`. On the mod, no check id read for this record names a presence losing its body with its chunk; the change finds the closest one or adds one. This tests the hypothesis in "The sign of the fault".
- **Unchanged, and must still pass:** `presence_keeps_a_body_made_as_its_chunk_becomes_full` (both); on Paper `demo_unloaded_body_comes_back_where_it_stood`, `demo_one_body_after_it_dies_as_its_area_unloads`, `demo_come_as_its_chunk_unloads_fetches_it`, `demo_come_beside_an_unloaded_chunk`, `follow_unloaded_as_its_owner_went_says_it_cannot_keep_up` and the loop's checks of a companion away; on the mod `mannequin_below_full_is_not_in_the_world` and the `session_*` checks.
- **No played case.** The scene cannot be made in a client without a fault build, and what it changes a player could see is lines of text, which [decision 9](0009-a-case-of-text-is-read-from-the-servers-output.md) lets be read from the server's output.

## What stays unknown

- **What filled the memory** in the staged run: the bodies, the lines held by the run, or the game's own bookkeeping. Not measured. That about 3 remakes a minute grows nothing is a Hypothesis.
- **Whether a real loss is ever suspect.** Hypothesis that it is not, or very rarely. The note above is how it gets tested.
- **The longest real misread.** 3 to 15 ticks in the runs made on one machine (Tested). A slow or busy server may take longer. If one goes past 16, the cost under B is a body up to one wait late, not a lost companion.
- **The spawn refused on Paper.** Hypothesis, above. If true, it is the likeliest real way into this loop, and a check could stage it by cancelling the spawn event in a far chunk.
- **The mod's heap limit** for its checks: not read.
- **How many companions** the staged run had: not in TD-30.

## Consequences, when built

- `BodyPresence` gets the count and the wait; its javadoc and the presence paragraph in [architecture](../architecture.md) say so.
- TD-30 is closed by that change, naming it; anything left (the open questions here) is a row of its own.
- The new check is added to each spike, with its expected result.
- TD-31 stays open: a time limit on a whole run is still what would end a run that floods in some other way.

## Revisit when

- A real misread longer than 16 ticks is seen, or a real loss is seen to be suspect.
- A third platform comes.
