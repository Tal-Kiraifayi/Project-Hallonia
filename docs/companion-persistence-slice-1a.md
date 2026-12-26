# Slice 1a: a companion that leaves by itself is put away, and comes back on `/companion come`

- **Status:** Proposed. A specification to build from; part of [the persistence design](companion-persistence-design.md)
  for issue [#426](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/426). On top of pull request #424.
- **Read at:** `ed66bb4a`, and #424 at `c53bb998`. Facts about our code are Verified by reading; nothing was run.
- **The owner, 2026-12-26:** the pack is "Kept for its return (Recommended)"; it returns by "AI app or command
  (Recommended)". This slice builds the command; the AI app's contact is slice 1b (the design, section 6).
- **What it does not do:** the job in hand and the waiting jobs are dropped. A log-out, a server stop or a crash
  while the companion is put away loses the pack, as LIM-5 does today, until the stored record is built.
- **Why a transition of its own:** keeping the companion object is not enough. The owner's leave (`remove`,
  `DemoCompanion.java:464-473`) does not end a meal, so one piece is outside the pack (`Meal.java:119-124`); it
  keeps no health (`BodyPresence.java:221-226`), and the next body starts full (458-463).

## 1. States and transitions

**States** of an owner's companion in the session: *here* (ticked), *waits* for a second login (#270, body stays),
*put away* (new: no body, not ticked, the object kept). Put away is a mark beside `waiting`
(`CompanionSession.java:84`), with a number: the session numbers each owner's companion, and the number goes up
when one is made, replaced or ended. A return names the owner and that number, and one with an old number does
nothing.

**T1, put away** (`DemoMode.leaveFor` of #424 calls it in place of the leave). The loop decides the leave and
takes the companion off its candidates in one step, so no wait call attaches in between (the design, section 6;
#424's open race). In this order, each step on its own
so that a throw does not stop the next, all in one tick:

1. Close the pack and request screens; run the pack's tidying now, not a tick later; from here a tidying still
   queued for this pack does nothing (the mark is on the pack, as `isHandedOver` is).
2. With a live body: end the meal (the piece goes back into the pack), lower the shield, wake it and give the bed
   back, as `pause` does (`DemoCompanion.java:483-493`).
3. Forget the job in hand and the waiting jobs (`Workload.java:436`).
4. With a live body: keep its health once (`KeptHealth`), aim the next body beside the owner, take the body out.
   With no live body nothing is taken out and nothing is aimed: see the list below. That a dead body still reads
   as dead after the game has cleared it away is a Hypothesis; the fourth check shows it.
5. Mark it put away; tell the loop so, by a telling of its own (`SessionListener`, beside `waits`): the loop
   keeps the companion as known and not a candidate, as it does for one that waits (`PaperLoopGame.java:87-94`),
   and does not hear that it ended. Tell the owner one line: it has left with its pack, `/companion come` brings
   it back, its job was dropped, and logging out before it is back loses what it carries (HAL-DEF-16 asks for
   that warning; the last part goes once the stored record is built).

**T2, come back** (`/companion come` by the owner; in 1b also the loop's request). Only if put away with the same
number. The mark goes, the loop is told it came back (the second telling), the companion is ticked again. Nothing
else: its own tick makes the body (`BodyPresence.java:163-181`), at the kept health, with no kit, since no companion
is made.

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
join's `isBack` (`CompanionSession.java:123-130`) is not told for it, so it does not become a candidate by a login.

**Files:** core `CompanionSession`, `SessionMember`, `SessionListener`, `SessionCompanion`, `BodyPresence`, the loop's
`Loop` (the leave decided and the candidate taken off in one step) and their tests; Paper `DemoCompanion`, `DemoMode`,
`CompanionCommand`, `CompanionPack`, `PackScreens`, `LoopCompanions`, `PaperLoopGame`; the checks' file of #424,
`expected-results.tsv`, the README; `known-issues.md` (LIM-5), the loop contract (N15). About 20. The mod: Not built,
but for the core's part.

**Unit tests (core):** each transition and each case of the list above; a return with an old number does nothing; a
second login while put away tells no `isBack`.

**Server checks.** Each names what it must fail on.

- `put_away_keeps_the_pack_and_takes_the_body_out`: after the count, no body, no item on the ground, the same
  companion in the session, a named item in its slot, one line to the owner. Fails on #424 as built.
- `put_away_companion_comes_back_as_it_went`: after `come`, the same companion within 16 blocks, its health the
  hurt value from before, the same food level, the named item in its slot, one of each kit piece. Fails on a body
  made at full health, a kit given again, a new companion.
- `put_away_in_a_meal_puts_the_piece_back`: put away while eating, as much of that food in the pack as before the
  meal. Fails on `remove` in place of T1.
- `put_away_while_dead_keeps_the_count`: killed, put away, then `come`: the dead line and no body; the return
  later, at home. Fails on a `come` that makes a body at once, and on a count begun again.
- `put_away_with_no_ground_is_tried_again`: `come` with no ground beside the owner: no body, one companion; the
  ground comes: one body. Fails on a second companion and on giving up.
- `put_away_ends_at_the_owners_quit`: the quit leaves nobody in the session and the loop told it ended. Fails on a
  companion left behind.
