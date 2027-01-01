# Slice 1a: a companion that leaves by itself is put away, and comes back on `/companion come`

- **Status:** Proposed. A specification to build from; part of [the persistence design](companion-persistence-design.md)
  for issue [#426](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/426). On top of pull request #424.
- **Base:** pull request #424 at `16f4dc20`, which holds main with #423 (a return after death is beside an owner
  who is far from home) and has 412 server checks. Every method named here was found at that commit; methods
  are named, not lines. Facts about our code are Verified by reading; nothing was run.
- **The owner, 2026-12-26:** the pack is "Kept for its return (Recommended)"; it returns by "AI app or command
  (Recommended)". This slice builds the command; the AI app's contact is slice 1b (the design, section 6).
- **What it does not do:** the job in hand and the waiting jobs are dropped. A log-out, a server stop or a crash
  while the companion is put away loses the pack until the stored record is live (#434): since then the next join
  brings the companion with it.
- **Why a transition of its own:** the owner's leave (`DemoCompanion.remove`) ends no meal, so a piece is outside
  the pack; it keeps no health; and `BodyPresence.remove` leaves the `body` field set, which the next tick would
  read as a body gone with its area (`lostWithItsChunk`: old place, health written over, the wrong lines).

## 1. States

An owner's companion in the session is *here* (ticked), *waits* for a second login (#270, the body stays),
*leaving* (new) or *put away* (new). Leaving and put away are marks beside `CompanionSession.waiting`.

- **Leaving:** T1 has begun and the body's removal is not yet confirmed. Not ticked; no new body is made; the
  reference to the body is held; every `/companion` word answers one line.
- **Put away:** no body, not ticked, the object kept with its pack, health and hunger.
- In both, no click is taken on its pack screen or on its request screen, whether or not they closed.
- **The number.** The session numbers each owner's companion; the number goes up when one is made, replaced or
  ended, and at every putting away. A return names the owner and the number of that putting away, and is used
  up by the first return: one asked for at an earlier leave never matches a later one.
- **The pack's number.** The pack counts up at the start of T1 and again at T2. A tidying carries the number it
  was queued under and does nothing under another (`PackScreens.tidyNextTick`). So one queued before T1 never
  runs, not even after a `come` in the same tick, and one queued by a click after `come` runs as always.

## 2. The leave, in the loop

`Loop.askWhetherToLeave` on #424 lets go of its lock and then calls `game.leave`. Specified:

- *Under the lock, one step:* the conditions are read, `toLeave` is cleared, the companion is marked as leaving,
  which takes it off the candidates. No game call here.
- *After the lock, on the server thread, in the same call:* T1. The owner's line that #424 tells here before the
  leave (`OwnerLine.AI_NOT_BACK`) moves into T1's last step.
- *A wait call in between,* or while it is still leaving, finds no candidate, is answered as with no companion,
  and counts as contact. It asks for nothing: a return (1b) needs a contact that comes once it is put away. An
  AI app's wait call comes again anyway.
- If the session has nobody to put away (they left in that moment), the loop hears that it ended, as today.
- **During a second login's wait** the leave is put off: an owner who is offline is never put away. Once the
  new login is bound, the conditions are read anew, the silence since the last contact included. If the wait
  ends at its limit first, that is the ordinary leave of #270. The same holds if the AI goes gone during the
  wait, when nobody is a candidate: the loop remembers the one candidate it last saw while the AI was attached.

## 3. T1, put away

`DemoMode.leaveFor` calls it in place of the leave. **One rule makes a failure safe: put away counts only once
the body is confirmed out of the world.** The session marks the companion as leaving and raises the pack's
number, then runs the steps. Each step does nothing when there is nothing to do, so the steps not yet done are
tried again each tick while it is leaving, and nothing is done twice.

1. **Screens.** Close the pack and request screens and run the pack's tidying now. With a full pack a misplaced
   piece stays in the slot it lies in, the one that tidying has just emptied. A screen that fails to close
   changes nothing: both screens refuse every click from the moment it is leaving (section 1).
2. **The meal, once.** `Meal.interrupt` already ends a meal only once and knows whether it was eaten: eaten, the
   food is credited and what is left over (a bowl) is kept; not eaten, the piece is kept. New here: what finds
   no room in the pack goes into the owner's inventory, the rest falls at the **owner's** feet, and the owner is
   told. What neither takes, as when another plugin refuses the drop, the companion keeps beside its pack
   (`Meal.keepUntilThereIsRoom`): it goes into the pack on the first tick with room after the return. It reads
   the body while the reference is there; a hand that cannot be read counts as not eaten.
3. **Sleep, shield, work.** `sleep.ownerInBed(false)` and wake, as `leavingWithItsArea` does (the owner may be
   in bed again by the return); lower the shield; forget the job in hand and the waiting jobs.
4. **The body,** by a new `BodyPresence.putAway`, never by `remove` and never by `lostWithItsChunk`:
   - *A body in the world, alive:* read its health, take it out, and only when the world no longer has it: keep
     that health, clear the `body` field, aim beside the owner. If it is still in the world after a throw,
     nothing is cleared and the step is tried again next tick, with the health read again: the last reading
     counts. A body the world no longer has counts as removed, also when the throw came after the world let it
     go. If it dies before the next try, the death has the word: it is put away as dead.
   - *A body gone with its area that no tick has noticed:* the same, with its health as it went. Steps 2 and 3
     have settled it while the reference was there; none of the unload's notices are given
     (`changes.leavingWithItsArea`, "cannot keep up"), and no suspect loss is counted.
   - *No body, a place kept from an unload already dealt with:* the health kept then stays; no second clean-up.
     The place is forgotten and the aim is beside the owner.
   - *No body yet:* aim beside the owner anew, so a place from the join is not used.
   - *Dead:* nothing; the dead body stays referenced and the count stands still. Dead is read from the body, never
     from the return's own count: that count never ends if dressing the new body throws.
   - In all but dead: the time away ends with nothing said (`timeAway`) and a run of suspect losses ends
     (`remakes.startOver`). That helps the first try after T2 only; after a try with no ground the arrival's
     usual pacing holds.
5. **Done** is the moment the mark becomes put away, right after step 4 held. What follows are notices, each
   caught and logged on its own; a notice that fails changes nothing and is not tried again. The guard forgets
   the companion (`guard.forget`), as on every way out. The loop is told by a telling of its own
   (`SessionListener`, beside `waits`), keeps the companion as known and not a candidate, and does not hear that
   it ended. The owner is told, once: it has left with its pack, `/companion come` brings it back, its job was
   dropped. (Until the stored record was live it also said that logging out before it is back loses what it carries,
   as HAL-DEF-16 asks.)

**If step 4 fails on the first try:** one trouble line in the log and one line to the owner, once: it is trying
to leave and does nothing meanwhile. `come` answers the same line, however often. A quit or the stop while it is
leaving or put away is the ordinary take-out (`remove`), as today. One place for every way out (settle, confirm,
mark) was weighed and left for later: a quit and the stop end the companion, so they need no confirmation.

## 4. T2, come back

`/companion come` by the owner; in 1b also the loop's request. Only if put away, with the same number. The mark
goes and the pack's number goes up. The loop is told it came back (the second telling): it raises the version
first, so an order decided before the leave is refused as stale, and then clears its own "leaving" mark, so the
companion is a candidate again. The companion is ticked again. Nothing else: its own tick asks each tick whether
a body may be tried and makes it by the usual pacing (`BodyPresence.tick`), at the kept health, with no kit,
since no companion is made. A dead one goes on with its count from where it stood and returns by its own rule:
neither a contact nor `come` gets round a death or a hold. The owner hears "is back" only when a body stands
there; a dead or held one, or one with no ground, answers `come` with the line it has today.

## 5. The rest

**Other words while leaving or put away:** every word but `come` answers one line; `fresh` too while leaving, but,
from slice 1c, once put away it brings a fresh companion with the kept pack (the design, section 7). A second
login keeps it, put away, and nobody is brought back while their owner is offline: the join's `isBack`
(`CompanionSession.keep`) is not told for it, so a login does not make it a candidate.

**Files:** core `CompanionSession`, `SessionMember`, `SessionListener`, `SessionCompanion`, `BodyPresence`, the
loop's `Loop`, and their tests; Paper `DemoCompanion`, `DemoMode`, `CompanionCommand`, `CompanionPack`,
`PackScreens`, `Meal`, `LoopCompanions`, `PaperLoopGame`; the checks' file of #424, `expected-results.tsv`, the
README; `known-issues.md` (LIM-5), the loop contract (N15). About 21. The mod: Not built, but for the core's part.

**Unit tests (core):** each transition; each reading of the body in step 4; a return with an old number, or a second
one with the same, does nothing; after a return the loop offers the companion again; a second login while put away
tells no `isBack`; a contact while it is leaving asks for nothing; a death between two tries puts it away as dead; a
leave due during a second login's wait is put off.

**Server checks.** Each names what it must fail on. None waits for a fixed tick where the state can be watched;
where a count is checked, the companion's own ticks are counted. The owner stands near a valid home. Each check
whose companion leaves counts every item before and after, in the pack, the hand, the owner's inventory, the
furnaces and on the ground round every place either of them was: none may be lost or doubled.

- `put_away_keeps_the_pack_and_takes_the_body_out`: after the count, no body, the combined count of items over the companion, the owner and the ground nearby the same as
  before (one total; an item moved to the ground would still pass), and separately the same companion in the session, a named item in its slot, the owner's line once. Fails on #424 as built.
- `put_away_companion_comes_back_as_it_went`: put away hurt, the owner walks 40 blocks, then `come`: the same
  companion within 16 blocks of the owner, the hurt value, the same food level, the named item in its slot, one
  of each kit piece; no "unloaded with its chunk" in the log, no "too far away" to the owner. Fails on a `body`
  field left set, a body made at full health, a kit given again, a new companion.
- `put_away_body_that_will_not_go_stays_one_body`: the body's removal throws once, then works. Meanwhile:
  leaving, `come` three times answers the line and makes nothing, one body in the world; then put away, the
  owner's line once. The body is hurt again between the tries: after `come`, one body at the later value. Two
  more cases: a throw right after the world let the body go (it counts as removed: put away, no second try at
  it), and a throw in a notice of step 5 (still put away, logged). Fails on a second body, an orphan left alive,
  the first reading kept, two lines, a notice tried again.
- `put_away_just_unloaded_with_food_in_hand`: hurt, eating, its area unloaded and its tick not yet run, then put
  away and `come`: the hurt value, the food accounted for once, none of the unload's lines. Fails on a T1 that
  runs `lostWithItsChunk`, and on one that skips steps 2 and 3 for it.
- `put_away_in_a_meal_with_a_full_pack`: two cases, the meal eaten and the meal interrupted, the pack full: the
  food is credited once or not at all; the bowl or the piece is in the owner's inventory, or at the owner's feet
  with a line. Fails on a T1 without its step 2, on a piece at the companion's feet, on a meal settled twice.
- `put_away_in_a_meal_with_a_dead_owner`, `put_away_in_a_meal_with_the_drop_refused`,
  `put_away_in_a_meal_with_an_inventory_that_throws`: the same with an owner who takes nothing in, with nobody who
  takes it, and with an inventory that takes it and throws. Fails on an item let go of before something else has
  it, or given twice.
- `put_away_in_a_meal_with_the_drop_refused_and_a_log_that_throws`: nobody takes it, and the log throws as it is told
  so. Fails on a piece that is lost because of what is only said of it.
- `put_away_misplaced_piece_with_a_full_pack_stays_in_the_pack`: fails on a piece tidied away into nothing.
- `put_away_mid_craft_drops_the_job_and_keeps_the_items`, `put_away_mid_smelt_leaves_the_furnace_as_it_is`: no
  job is left once put away, and none goes on after `come`. Fails on a T1 that does not drop the work.
- `put_away_job_that_will_not_be_put_down_is_dropped_too`: the job in hand throws as it is put down, and one waits:
  put away at the first try, no job, and none goes on after `come`. Fails on a job put down before it is out of hand.
- `put_away_while_a_return_that_threw_is_tried_again`: fails on a body the return could not bind that stays in the
  world, on a return given up, and on the owner told of the trouble at each try. Until issue #432 it was
  `put_away_living_body_after_a_return_that_threw`, a living body with the return's count still running, which that
  issue ended: such a body is now taken out.
- `put_away_request_screen_left_open_takes_nothing`: fails on a click taken on a screen that did not close.
- `put_away_closes_its_screens`: fails on a T1 that closes no screen, or another player's.
- `put_away_old_tidying_does_not_run_after_come`: a tidying queued before T1, `come` in the same tick, then a new
  click: the old one moves nothing, the new one tidies. Fails on a flag in place of the number.
- `put_away_while_dead_keeps_the_count`: killed; put away with a known part of the count left; away for longer
  than that part; `come`: the dead line and no body, then the body on the tick the rest of the count ends. Fails
  on a `come` that makes a body at once, a count begun again, a count that ran while away.
- `put_away_old_order_is_refused_after_come`: an event delivered before the leave and not answered; its answer,
  sent after `come`, is refused as stale and nothing is done; the version is one higher, and the decision log has the
  `come` once, with it. Fails on a version not raised, or raised twice. The order inside T2
  is a unit test: a callback that sees the companion offered again reads the version there, already raised.
- `put_away_with_no_ground_is_tried_again`: `come` with no ground beside the owner: no body, one companion, no "is
  back"; the ground comes: one body, by the arrival's usual pacing, and the line. Fails on a second companion, on
  giving up, on a line with no body.
- `put_away_ends_at_the_owners_quit`: the quit leaves nobody in the session and the loop told it ended. Fails on
  a companion left behind.
