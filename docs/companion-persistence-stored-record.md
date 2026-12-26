# The stored record: a companion's pack in its owner's saved data (slice 2)

- **Status:** Proposed. The second page of [the persistence design](companion-persistence-design.md), for issue
  [#426](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/426). No product code; nothing was run.
- **Read at:** `ed66bb4a`. Facts about our code are Verified by reading. The S numbers are the sources of the
  first page, section 9.
- **Not built before** slices 1a to 1c of the first page.

## 1. What it is

One record for each owner, in the owner's own saved data: on Paper the player's persistent data container, on the
mod a data attachment on the player (S12). It holds a format number, "the kit was given", health, food level and
saturation, and the pack's slots as item bytes (S2). A port in the core has three questions (read, write, is the
kit given) and the rules below; the checks give it a record in memory.

**One copy has the word.** While a companion is in the session, here or put away, its pack in memory has the word
and the record follows. With no companion in the session the record has the word, and a join makes the companion
from it. The record is never read while a companion is in the session.

## 2. Who has an item at each step

A file is not a transaction. The player's file holds what is in the inventory and in the record at the moment of
a save. Two things break "one file, one moment" (both read in `PackScreens.java:46-105`):

- A click and a drag are reported **before** the items move, and the pack is tidied a tick later. A record
  written in the handler is one move old; a save can fall before the next write.
- An item on the cursor or in the request screen's slots is in neither inventory (S14).

**The rule.** A move that takes an item from one inventory to the other in a single step is not left to the game:
the event is cancelled and our code makes the move whole, then writes the record, in the same call. Everything
else may be left to the game, because its in-between place is the cursor, and the cursor is in no file.

- **Shift-click, number key or off-hand key across the border:** our code, one call. No in-between.
- **Pick up from the pack onto the cursor:** the game. A save now finds the record still holding it and no
  cursor: after a crash it is back in the pack, not doubled.
- **Put down from the cursor into the owner's inventory:** the game. The record written in this handler, before
  the move, is already without it.
- **Put down or drag from the cursor into the pack:** the game. Until the tidying's write the record is without
  it and the cursor is in no file: after a crash it is lost, as with a chest.
- **A double-click that gathers onto the cursor:** as a pick up.
- **Request screen, items lying in its slots:** in no file (S14): lost at a crash, as in a trade.
- **Request screen, the hand-over:** our code, one call (`RequestMenu.java:131`); a refusal moves nothing (#416).
- **The late tidying,** what fits nowhere going back to the owner or the ground: our code, one call.

So the record is written in every handler (the state before this move is the state after all earlier ones), after
every move of our own, and after the tidying. What stays open is loss of an item held on the cursor or lying in
the request slots at a crash, the game's own window for a chest (Hypothesis until S14 is read). Nothing is
doubled. The owner's open question on the first page (section 8) is whether to close that too by allowing only
whole moves.

- **A rest that does not fit** stays where it was: a whole move moves what fits and no more.
- **A throw** in a move of ours: the move is tried on copies first and undone from a snapshot
  (`PackStore.java:33-46`); the record is written only after a move that ran to its end.
- **The late tidying** carries the pack's number and the login's number from when it was queued
  (`PackScreens.java:96` keeps the old viewer). If either has changed, it gives nothing to that viewer: what fits
  nowhere goes to the owner's present login, or falls beside them and they are told.
- **A quit with the window open:** in the quit handler, before the game's last save (S10): close, tidy now, put a
  cursor item back in the owner's inventory if the game has not, end the meal, write the record.

## 3. Size, and a record that cannot be read

"A few kB" was a guess with no bound. A pack of boxes full of written books can be megabytes, and the game
refuses a byte array of 16,777,216 bytes or more as it reads saved data (S13): the whole player could fail to
load before the plugin could do anything.

- **The bound:** the encoded record is at most 1,048,576 bytes (Proposed: a sixteenth of the limit). It is
  measured before a move is accepted: our own moves, the companion's pick-ups and what its work puts in the pack.
  Over the bound, or any failure to encode: the move is refused, the item stays where it was (on the ground for
  a pick-up), the owner is told once, the last good record stays.
- A put-down or a drag by the game's own hand is measured in its handler, before the items move: the pack as it
  is plus the whole stack on the cursor, which is never less than the result. Over the bound, the event is
  cancelled and the item stays on the cursor. The tidying measures again as a second guard and gives back what
  was put down last until the record fits.
- **Three answers of a read, told apart:** *missing* (no record: the first companion, with the kit); *empty* (a
  record with no items: a companion with nothing, no kit); *damaged* (bytes that do not decode, a format number
  not known, items from a newer game, S2b: no companion is made, nothing is written, the owner and the log are
  told, and the bytes stay for an operator).
- **Tests of the limits in memory only**, on the port's own record, never on a player's file.

## 4. A second login, and the other ways out

- **A second login** (#270). Memory has the word throughout. In the old login's quit handler: settle as for any
  quit (section 2), then write. At the join the same companion is bound to the new login (`OwnerSeat.java:17`),
  the login's number goes up, and the record is **written** to the new login from memory, never read.
- **A late callback** from the old login (a tidying, a quit handler that runs after the join) carries an old
  number and does nothing.
- **No second arrival:** at the limit the owner is offline and cannot be written to (S1). Nothing changed since
  the quit's write, since a waiting companion is not ticked, so the record already has the word. A hurt taken by
  the standing body in that time is not stored: health can be up to 120 seconds old, items never.
- **A quit whose save failed,** or a server that saves no players (S3): the file is the earlier one, inventory
  and record together. Both go back to the same moment; neither is ahead.
- **An ordinary quit, a death of the owner and a change of world** need no copy of their own: the record is on
  the player and goes where the player's data goes. By reading only; to be shown by the played cases below.

## 5. Proof

Unit tests in the core for sections 1 to 4. Server checks, each comparing the record and the owner's inventory
right after the handler returns, with no tick between: a named item is in exactly one of them.

- `pack_shift_click_is_one_step_both_ways`. Fails on a record written before the move.
- `pack_cursor_item_is_never_in_both`: pick up, put down in the pack and in the inventory. Fails on a record
  that holds a cursor item after its put-down.
- `pack_drag_is_stored_after_it`: a drag over three slots. Fails on a record one drag old after the tidying.
- `request_hand_over_is_one_step`. Fails on items in the pack and still in the slots.
- `pack_full_leaves_the_rest_with_the_owner`: a full pack, and one at the size bound. Fails on a rest in
  neither, and on a record over the bound.
- `pack_quit_with_the_window_open_settles_first`: a quit with a cursor item and a meal. Fails on either in
  neither.
- `record_missing_empty_and_damaged_differ`. Fails on a kit for an empty record, and on a write over a damaged one.
- `second_login_writes_and_never_reads`: a wait, a join, an old callback. Fails on a read at the join, and on an
  old tidying that moves an item.

Played cases, because the checks' stand-in player has no player file (`StandInPlayer.java:19-31`): a quit and a
join; a stop and a start; a stopped server process and a start; the owner's death with keepInventory on and off;
a trip to the End and back; a second login. Each: the pack, the kit count, health and food before and after.

## 6. The mod

Not built. When the pack is in the core (TD-29): a player attachment with a serializer and `copyOnDeath` (S6),
with our own format number, since NeoForge runs no data fixers on a mod's data (S8).
