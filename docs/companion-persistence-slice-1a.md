# Slice 1a: a companion that leaves by itself is put away, and comes back on `/companion come`

- **Status:** Proposed. A specification to build from; part of [the persistence design](companion-persistence-design.md)
  for issue [#426](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/426). On top of pull request #424.
- **Read at:** #424 at `c53bb998`, which this slice builds on; methods are named, and a line number is that
  commit's. Facts about our code are Verified by reading; nothing was run.
- **The owner, 2026-12-26:** the pack is "Kept for its return (Recommended)"; it returns by "AI app or command
  (Recommended)". This slice builds the command; the AI app's contact is slice 1b (the design, section 6).
- **What it does not do:** the job in hand and the waiting jobs are dropped. A log-out, a server stop or a crash
  while the companion is put away loses the pack, as LIM-5 does today, until the stored record is built.
- **Why a transition of its own:** keeping the companion object is not enough. The owner's leave
  (`DemoCompanion.remove`) does not end a meal, so one piece is outside the pack (`Meal.begin` takes it out). It
  keeps no health, and `BodyPresence.remove` leaves the `body` field set: the next tick would read that body as
  gone with its area (`wasUnloaded`) and run `lostWithItsChunk`, which aims at the old place, writes over the
  kept health, counts a suspect loss and tells the wrong line.

## 1. States and transitions

**States** of an owner's companion in the session: *here* (ticked), *waits* for a second login (#270, body stays),
*put away* (new: no body, not ticked, the object kept). Put away is a mark beside `waiting`
(`CompanionSession.waiting`), with a number: the session numbers each owner's companion, and the number goes up
when one is made, replaced or ended. A return names the owner and that number, and one with an old number does
nothing.

**The leave, in the loop** (`Loop.askWhetherToLeave`; on #424 it lets go of its lock and then calls `game.leave`):

- *Under the lock, one step:* the conditions are read, `toLeave` is cleared, and the companion is marked as
  leaving, which takes it off the candidates. No game call is made here.
- *After the lock, on the server thread, in the same call:* the owner's line, then T1. A throw from the line does
  not stop T1.
- *A wait call in between* (the endpoint's thread, after the lock is let go): it finds no candidate and is
  answered as with no companion; it counts as contact. In 1a that changes nothing more; in 1b it asks for the
  return, which waits for the server thread and so runs after T1.
- If the session then has nobody to put away (they left in that moment), the loop hears that it ended, as today.

**T1, put away** (`DemoMode.leaveFor` calls it in place of the leave). First the body is read as `comeToOwner`
reads it: one gone with its area that its own tick has not seen yet is taken for gone now (`lostWithItsChunk`),
so its health is kept and it counts as away, not as here. Then the companion is one of four: *here* (a body in
the world, alive), *dead*, *not arrived*, *away* (`Presence`). In this order, each step on its own so that a throw
does not stop the next, all in one tick:

1. Close the pack and request screens; run the pack's tidying now, not a tick later. What the tidying cannot
   place goes into the owner's inventory, and what does not fit there falls at the owner's feet, as today
   (`PackScreens.tidyNextTick`). From here a tidying still queued for this pack does nothing (a mark on the pack,
   as `isHandedOver` is).
2. Here only: end the meal (the piece goes back into the pack), lower the shield, wake it and give the bed back,
   as `DemoCompanion.pause` does.
3. Forget the job in hand and the waiting jobs (`Workload.forgetAll`).
4. The body, by a new `BodyPresence.putAway`, never by `remove`:
   - *Here:* keep its health (`KeptHealth`), take the body out of the world, **clear the `body` field**, aim the
     next body beside the owner. No suspect loss is counted and no line is told.
   - *Away:* forget the place of the unload and aim beside the owner; the health kept at the unload stays.
   - *Dead:* nothing; the dead body stays referenced, so the return after death goes on later. That it still
     reads as dead once the game has cleared it away is a Hypothesis; the check of the dead one shows it.
   - *Not arrived:* nothing.
   - *Here and away, besides:* the time away ends with nothing said (`timeAway`), as at an owner's leave, so no
     "too far away" follows; and a run of suspect losses ends (`remakes.startOver`), since the place it was about
     is forgotten, so the first tick after T2 may try for a body at once.
   - `changes.leavingWithItsArea` is not called: steps 2 and 3 have done what it does (meal, work, sleep), and
     its "cannot keep up" line would be untrue here.
5. The session marks it put away and its guard forgets it (`guard.forget`), as on every way out, so a trouble
   from before is not carried over. The loop is told by a telling of its own (`SessionListener`, beside `waits`):
   it keeps the companion as known and not a candidate, as for one that waits (`PaperLoopGame.waits`), and does
   not hear that it ended. The owner's line: it has left with its pack, `/companion come` brings it back, its
   job was dropped, and logging out before it is back loses what it carries (HAL-DEF-16 asks for that warning;
   the last part goes once the stored record is built).

**T2, come back** (`/companion come` by the owner; in 1b also the loop's request). Only if put away with the same
number. The mark goes; the loop is told it came back (the second telling) and clears its own "leaving" mark in
that same telling, so the companion is a candidate again; the companion is ticked again. Nothing else: its own
tick makes the body (`BodyPresence.tick`: with no body, a new one is tried), at the kept health, with no kit,
since no companion is made.

What it was when put away decides the rest; a contact or `come` never gets round a death or a hold:

- **Alive:** no body while away, its health kept. Back: a body beside the owner; with no ground there, tried
  again each tick, one companion throughout.
- **Dead, counting down or held:** the count stands still while away. Back: the count goes on from where it
  stood, the return is at home as always, and `come` answers the dead line.
- **Not arrived yet:** back, the arrival goes on trying beside the owner.
- **Gone with its unloaded area:** its health was kept at the unload. Back: a body beside the owner, as `come`
  does today for one far away.

## 2. The rest

**Other ways out while put away:** a quit, the stop and a throw end it as today. `fresh` and every word but `come`
answer one line, "it has left; `/companion come` brings it back" (until 1c). A second login keeps it, put away: the
join's `isBack` (`CompanionSession.keep`) is not told for it, so it does not become a candidate by a login.

**Files:** core `CompanionSession`, `SessionMember`, `SessionListener`, `SessionCompanion`, `BodyPresence`, the loop's
`Loop` (the leave decided and the candidate taken off in one step) and their tests; Paper `DemoCompanion`, `DemoMode`,
`CompanionCommand`, `CompanionPack`, `PackScreens`, `LoopCompanions`, `PaperLoopGame`; the checks' file of #424,
`expected-results.tsv`, the README; `known-issues.md` (LIM-5), the loop contract (N15). About 20. The mod: Not built,
but for the core's part.

**Unit tests (core):** each transition and each case of the list above; a return with an old number does nothing;
after a return the loop offers the companion as a candidate again; a second login while put away tells no
`isBack`.

**Server checks,** seven. Each names what it must fail on.

- `put_away_keeps_the_pack_and_takes_the_body_out`: after the count, no body, no item on the ground, the same
  companion in the session, a named item in its slot, one line to the owner. Fails on #424 as built.
- `put_away_companion_comes_back_as_it_went`: put away hurt, the owner walks 40 blocks, then `come`: the same
  companion within 16 blocks of the owner, its health the hurt value, the same food level, the named item in its
  slot, one of each kit piece; no "unloaded with its chunk" in the log and no "too far away" to the owner. Fails
  on a `body` field left set (old place, health written over, the wrong lines), a body made at full health, a
  kit given again, a new companion.
- `put_away_unnoticed_unload_keeps_its_health`: hurt, its area unloaded and its tick not yet run, then put away
  and `come`: the hurt value. Fails on a T1 that takes it for here or for not arrived.
- `put_away_in_a_meal_puts_the_piece_back`: put away while eating; the pack of the companion still in the
  session holds as much of that food as before the meal, and the body's hand held none of it as it went. Fails on
  a T1 without its step 2: one piece fewer.
- `put_away_while_dead_keeps_the_count`: killed, put away, then `come`: the dead line and no body; the return
  later, at home. Fails on a `come` that makes a body at once, and on a count begun again.
- `put_away_with_no_ground_is_tried_again`: `come` with no ground beside the owner: no body, one companion; the
  ground comes: one body. Fails on a second companion and on giving up.
- `put_away_ends_at_the_owners_quit`: the quit leaves nobody in the session and the loop told it ended. Fails on a
  companion left behind.
