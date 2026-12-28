# The stored record: a companion's pack in its owner's saved data (slice 2)

- **Status:** Proposed; only the owner's answers quoted in sections 1 and 3 are Confirmed. For bug
  [#434](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/434) (LIM-5). A page of [the persistence
  design](companion-persistence-design.md). No product code.
- **Read at:** our code on main at `0c7b289f` (slice 1a merged), slice 1c (#436), step 1 (#439) and step 2 (#440),
  none of the three merged; Paper 26.3 build 273, source commit `f9a98983`, its patches and the classes in its jar.
  Facts P1 to P15 are in section 8, each with what is read and what was run.
- **Paper only.** The mod: section 9.

## 1. What a player gets

A companion comes back as it went: the same pack, worn and held things, health and hunger, after a log-out or a server
stop; after a crash, as it was at the last save, like its owner. The kit is given once. The owner, 2026-12-26, on
cards:

- The pack window, "Like a chest (Recommended)": "You pick items up and put them where you like, as you do now. If the
  server crashes at the moment you're holding a stack, that stack can be gone, as with any chest."
- The fix: "Yes, next in line (Recommended)".

## 2. The record

One container, `hallonia:companion`, in the player's own persistent data container. The key is written out in the
code, not taken from the plugin's name, which is a spike's today.

| Key | Holds | Note |
|---|---|---|
| `format` | 1 | Section 7 |
| `slots` | For each filled slot of 0 to 41 (`CompanionPack.CARRIED_SLOTS`): its number and the item's bytes | Worn row too; markers and the gauge are not items. A piece in the wrong worn slot is stored where it lies |
| `beside` | Items that are the companion's and in no slot | `Meal.keptForThePack`, and the piece in its hand while a meal is under way (`Meal.food`, taken out of the pack as it begins) |
| `unread` | Bytes this server could not read as an item, with their slot | Section 5 |
| `food`, `saturation` | As they are | Exhaustion and the timers are not kept: less than one food point |
| `health` | The body's; with no body, what `KeptHealth` holds | Absent: full. `KeptHealth` needs a way to be read without being used up |

- **The record is the proof that the kit was given.** No flag beside it. The kit goes only to an owner with no record.
- **What the body wears is not read.** It wears copies; so does an errand's tool in the hand (`ToolHand`).
- **Dead, or counting down to its return:** stored as it will return, full health and fed (`Respawn`). A join after
  that brings it at once, as a join does today.
- **Not stored,** as today after a join: jobs, follow or hold, effects, the skin.

## 3. Who has the word, and when the record is written

While a companion is in the session, here, leaving or put away, its pack in memory has the word. With none in the
session the record has it. Every write is of the whole pack as it is at that moment; none leaves out a slot on a
guess.

| Moment | Why there |
|---|---|
| Once a tick, after the session's tick, if anything differs from the base (below) | Sees every pick-up, craft, meal, replacement and `/companion fresh`; no worker has to remember to write. The game saves players later in the tick (P1) |
| At the end of a tidying, and of any other call of ours outside the tick that gives the owner an item (`startsToLeave`, a `putAway` try) | It can run after our tick |
| While the pack window is open: when a slot of the owner's inventory has changed (`PlayerInventorySlotChangeEvent`), when they drop an item (`PlayerDropItemEvent`), when the window closes (`InventoryCloseEvent`) | The next paragraph |
| The owner's quit, both kinds, in our quit handler | Tidy now, raise the pack's number so that a queued tidying does nothing, end the meal (`Meal.interrupt`; what finds no room goes to `keptForThePack`), write; only then `session.left` or `leftForSecondLogin`. The window is already closed, and the save comes after (P2) |
| The plugin's stop, for every companion | The same, with the screens closed first, before `session.stopping()`, all by direct calls: a plugin being disabled gets no events, so none of our handlers runs; plugins stop before players are saved (P3) |

**A click, and a save in the same tick** (a typed `/save-all`, another plugin's `Player.saveData`). A click is
announced before the game moves anything, so nothing is written there. After the move, still in the handling of the
same packet, the game compares the window's slots and announces each slot of the owner's inventory that changed (P13).
There the pack is already as the click left it, and no save can come between. So:

- *Shift-click into a full inventory:* nothing moved, no slot changed, nothing is written; the record still has all
  64.
- *Room for one:* one slot changed; the record has 63, the inventory 1. A drag and a double-click the same. A
  number key is an exchange of our own (below).
- *Picked up from the pack on the cursor:* no slot of the owner's changed, so nothing is written, and until our tick
  the record is the one last written, which still holds the item, unless it was put into the pack in this same tick.
  The cursor itself is in no file (P5). A save in that tick has it once, in the pack, or in that rare case nowhere;
  one after our tick has it nowhere. Each way from the cursor into a file or the world is one of the three events: an
  inventory slot, a drop, the closing of the window.

  *The limit this leaves, found by run 57 and named in step 3 (not decided here).* What P13 predicts is "no changed slot
  of the owner's inventory", not "no event": the pack's own slots raise nothing of ours, and our click and drag
  handlers see a click or a drag before the game carries it out. So a stack put from the cursor into the pack by a
  move that changes no slot of the owner's (a put-down, a drag inside the pack) is in no record until the tidying a
  tick later, and a save after the packet and before that leaves it in no file at all, with the cursor empty. That is
  not the mid-click save below: it needs no other plugin. In step 3 only the shadow is behind, and nothing reads it;
  `record_pack_internal_move_is_in_the_record_when_the_packet_is_done` was a known failure, and
  `record_pack_internal_move_trace_has_a_write_before_the_move` replaced the trace check of step 3 when slice 1 of step
  4 closed the gap (Hypothesis until it has run on a server). Step 4 chose one of three: do the move from the cursor into the pack entirely under our control with a
  synchronous write before returning, refuse that move, or prove a later callback that runs before any save. A cursor
  restored into the pack is no longer a cursor exception.

  *Not covered yet by slice 1's checks, and what could go wrong for a player:*

  | Case | Could go wrong for a player |
  |---|---|
  | i. A stack into a bundle in the pack, or out of one | The bundle's contents are counted by the check's tally as nothing, so the case needs a tally that reads contents; a save in the packet could hold the stack twice or not at all |
  | n, o, r. Another plugin swaps the held stack, drops from the off hand in the same click, or moves a dragged piece out after the fill (n and o are untested; r is open). m, the handler after ours at `HIGHEST` and one after our `MONITOR`, is tested only for the first | A stack twice, or one gone, after a crash before the next good save (the open cases of the design) |
  | A drag cancelled by another plugin after our `MONITOR`, and the window closed in the same tick | The pack is written for the drag when it began and again at the close; with the cancel after our MONITOR, a crash in between holds the stack twice (once in the owner's inventory, once in the slots) until the tidying of the next tick |
  | A handler of another plugin that lifts the cancel of a number key or the off-hand key at `MONITOR`, after ours | The plugin has made the exchange and the game then makes it again: both stacks are back where they were, and the record says the opposite until the tick's repair; a crash before the next good save then holds one stack twice and the other not at all. A lift at `HIGHEST` is put back by our handler at `MONITOR` |
  | A slot that throws, or takes nothing, while the plugin makes a key's exchange, and an undo that fails too, or a place that cannot be read after both writes came back | Only unit tests show it (`SlotExchangeTest`): a server's own slots can't be made to fail there. The outcome is UNKNOWN: a stack can be left twice (X/X or Y/Y) or gone, in play and not only in the file, recorded as it stands and logged with the slot, the key and the owner's id. After two writes without a throw, a place that cannot be read is not written over: no guess. It stops the companion as #452 does for items in doubt (`ItemMoves.unknown`): the owner is told once and nothing more is moved or written by the click; built in the join of the two |
  | A handler of another plugin registered before ours at `HIGHEST` or at `MONITOR` | The order of writes differs; not reached by ordinary clicks |
  | Two owners in one demo, the off-hand exchange of one inside a callback of the other | Before slice 1 one flag held back a second owner's write; now kept per owner, with no check yet |
  | `OwnLoginListener` reads public handlers only | A private handler added to a listener later is never heard by a check, which then passes without testing it |

  *The same hole is on `main` today (#473, found in the review of #434):* the NORMAL cancel of a shut pack, of a retired
  one and of someone else's view can be lifted by another plugin's handler at HIGH, and nothing at HIGHEST cancels it
  again there: the game then moves the item with no door asked and no record written (a stack lost or doubled on a
  crash); the off-hand key too.

  *Closed by slice 1b (Hypothesis until it has run on a server):* a number key over a pack slot while another plugin
  changes the hotbar stack inside the click's own event. With the game's own exchange the file at the packet's end held
  one stack twice and lacked the other until the tick's repair (pack X, hotbar X, the hotbar made Y; Tested, one local
  run on 2026-12-27), or, with the hotbar slot empty before and after, nothing was written until the tick. Now the
  plugin makes the exchange, as for the off-hand key, and writes at once; the two checks
  `number_key_hotbar_stack_changed_by_a_handler_is_in_the_file_when_the_packet_is_done` and
  `number_key_stack_made_in_an_empty_hotbar_is_in_the_file_when_the_packet_is_done` are no known gaps any more.

  *Step 4 also has to test, as call sites (unproved in step 3):* `Pickup.take` (the door before `addItem`),
  `SmeltErrand.collect` (the door before the result moves), `SmeltErrand.runOutOfFuel` (the give-back),
  `SmeltErrand.takeBackOneToBurn` (the one fuel input) and `RequestMenu.handOver` (the batch), each with a stack the
  door refuses, a stack that merges and one that splits, on the tree that has #452.
- *The off-hand key and a number key over a slot of the pack:* the off hand is the one slot this window does not show,
  so the game announces nothing; a hotbar slot is announced only if it differs from before the click. Our click handler
  makes both exchanges whole itself at `HIGHEST`, cancels the game's, and writes (`PackRecordEvents.exchange`; the one
  exception, items in doubt before the press, is at the end of this item): both
  stacks are read, the door is asked, each place is written once, both are read again, and if they are not exchanged
  each is given back what it held (`SlotExchange`, in the core). Both go through `ItemMoves` (#452) as the off-hand key's did on main: a move that threw and was undone is written as the pack then is, and one that leaves items in doubt is not written by the click. At `MONITOR` our handler cancels again a key's click
  whose cancel was lifted since, so that the game never makes the exchange as well. Our two other moves there (a click
  on a marker, a shift-click that puts something on) write at their end too. A number key whose hotbar button is not 0
  to 8 (-1, which Paper documents even for the off-hand key, or 9 from a constructed event) is cancelled and reads and
  writes no slot.
  *With items in doubt before the press* (#450) our handler exchanges nothing (`PackRecordEvents.whileInDoubt`). A
  number key's exchange is the game's own then, and the announced hotbar slot brings the write. The off-hand key is
  refused over a live record, since nothing would announce that exchange before the tick, and is the game's own over a
  shadow. The door is not asked then for any way in, and a pack over the bound loses nothing by it: it is still written
  whole and only reported (section 5). A stack that no record can hold at all is left out and the owner is told, as
  without doubt, and at the last write it goes to them in doubt too (`GiveToOwner.giveLast`, `ItemMoves.runLast`):
  - *Why there and not at the door.* A door sees only what comes in. A stack that becomes so inside the pack, or was
    there before the doubt, passes none; and in doubt the number key is the game's own. The last write is the one place
    that all of them reach, and what is kept there ends with the companion.
  - *Why it makes no second one.* In doubt no move of ours is begun, so that at most one move is wrong; it says nothing
    against the owner's inventory, which the game's clicks go on filling. The piece handed over is surely in no record
    (`LeftOutAtTheQuit`) and leaves the pack first; if its slot still holds it, it is not given. What the
    inventory takes is in it once and the rest goes to the ground. If the inventory throws and can't be put back, the
    piece goes nowhere else and the log names it.
  - *Limits.* If the move that left the doubt had doubled this very stack, both stay, as they do for a stack that the
    record holds. A second move can now go wrong in doubt, by this piece alone. A killed server hands nothing over, and
    what the game itself can't save of the piece is not supported (section 3, "What no place can promise").

  Hypothesis: read, not run; its check is `left_out_piece_goes_to_the_owner_at_a_quit_with_items_in_doubt`. A slot that
  keeps the piece when it is emptied is staged by no check.

  *A written exception (the re-cancel at `MONITOR`).* Paper's rule is that a `MONITOR` handler changes nothing; this
  one cancels a key's click again there. Why: without it, a handler that lifts our cancel after us at `HIGHEST` makes
  the game exchange the two places a second time, unseen by the record. Limits: it cannot take back what another
  `MONITOR` handler decided before it, and a lift at `MONITOR` after ours stays open. When to look again: when the
  shadow becomes the live record. It is not watching; it puts back a decision already made. Standards table: Deviate
  from the `MONITOR` convention (Paper 26.3, EventPriority), recorded here. Checked by the cases with a lift in
  `pack_key_exchange_is_made_once_or_not_at_all_when_a_cancel_is_given_or_lifted`, which count each lift and each
  visit of `MONITOR`; the `setCancelled(true)` of `onKeyLeftToTheGame` taken out fails them.

  What a number key does for a player, the game's exchange beside ours. The game's column is Hypothesis: from what is
  known of the game, not read in its source for this page.

  | Pack slot and hotbar slot | The game | Ours |
  |---|---|---|
  | Both empty | Nothing | The same |
  | One empty | The stack changes sides | The same |
  | Both full, also of one kind | The stacks change sides whole, no merge | The same |
  | A marker | Our handler cancelled it before too | The same |
  | A worn slot | The stack goes in; a piece that is not worn there is moved to the storage by our tidying a tick later | The same |
  | A stack too heavy for the record | Our door refused it before too, with its line | The same |
  | A hotbar stack larger than the slot holds (only a command or another plugin makes one) | As much as fits goes in; the rest stays in the hotbar, or what was in the slot is put elsewhere in the inventory or dropped | **Refused with a line, nothing moves. Proposed: the owner decides** |

  For other plugins the click is now a cancelled one, as the off-hand key's is: one that only watches clicks which were
  not cancelled no longer sees a number key over the pack. A plugin that cancels the click before ours and lifts that at
  `HIGHEST` after ours gets no exchange, where the game made one.

**Another plugin that saves in the middle of a click: Proposed, the owner is asked.** For a player: if another plugin
saves you in the very moment you click in the pack window, and the server crashes before the next good save, what that
click moved can be there twice or be gone. Our handlers of these events are at `LOWEST`, but within one priority
Bukkit goes by the order of registering, so another plugin's `LOWEST` handler can run first, and its save holds the
new inventory beside the record last written. For example a shift-click of A out of the pack: then A twice, and one
into it: then A nowhere. The next good save puts the file right. No event comes earlier after the move, and a write
before the move would lose items instead.

**The base: what a write is compared with.** It is the record, as bytes, that this login's container holds now.

- It moves on only once the container has taken the write. A piece without bytes (below) is remembered beside it with
  its slot; as long as that piece is unchanged the comparison passes over it, so it causes no write each tick. A write
  that throws leaves both as they were.
- It is bytes, not stacks: amount and wear change in place. `ChangedSlots` (step 2) keeps copies only to save
  encoding; it moves on before the write and is not the base.
- A new login has no base until its container is read; what is read is its base, also when the pack is put back from
  it. Writes go to the seat's present login, never to a player object kept from before.
- **Apart from it, the quit's image:** the record as the quit handler wrote it. Only the second login's comparison
  uses it, and only once; a quit whose write threw leaves none.

### A write that throws

The game's save then succeeds with an old record beside a new inventory. **The order that keeps this from happening:**

1. *Before a click is let through,* every stack in the pack and what comes in has its bytes made; those made before
   are kept. If it fails for what comes in, the click is refused and the owner told; for a piece already in the pack,
   see below.
2. *The game moves.* Only the same items in other amounts result, or a bundle filled or emptied; the amount is one
   number in the same data.
3. *The new record is built aside, then put in with one `set`.* With ready content nothing in it can throw (P14) but a
   server out of memory or a fault of our own.

**If a write throws all the same, the pack is frozen** until the mended record is in the player's file. Nothing is
undone and nothing given back.

- *Mended:* the write, always of the whole pack, is tried again each tick until one is good. The log says the cause
  once.
- *Lifted, only after a confirmed save.* A save in between may have put the old record beside the new inventory into
  the file, and a killed process or a failed save would bring that back. So right after the good write we save the
  player ourselves (`Player.saveData`).
- *Confirmed* means one of two things only: there was no file just before and there is one now; or just before and
  just after, the file was there, a regular file, could be looked at, and has another time of change. A file that
  vanished, one that can't be looked at, the same time, or a `saveData` that throws: the pack stays frozen, and the
  save is tried again by capped exponential backoff, after 1, 2, 4 and so on up to 60 seconds, since each failed save
  can leave a temporary file behind (P8).
- The time is evidence as long as the server alone writes that file; it is no proof. Stronger, and an option for step
  4, not a duty: a fresh mark in the record for each repair, read back from the file.
- With `players.disable-saving` no save is ever confirmed, and only a new login ends the freeze. The setting can be
  read (`Server.Spigot.getSpigotConfig`), so the owner is then told to log out and back in.
- The companion stands: no job, fight, meal or pick-up. A meal under way ends, its piece kept beside the pack
  (`keepUntilThereIsRoom`), where the record has it. It says once (Proposed): "I can't save my pack right now, so I'm
  standing still until I can."
- The window and the request screen take no click (one exception: a piece whose bytes can't be made, below), no
  tidying runs, `GiveToOwner` gives nothing (what it is handed stays with the companion), and `/companion fresh`,
  `kit` and every order are refused.
- *It dies:* the pack stays in memory and nothing drops, as always. It returns by its usual count, still frozen.
- *It leaves by itself, or a new body or companion takes over after trouble:* pack and freeze go along whole; the
  tries go on while it is put away.
- *A log-out, a stop:* one more try, no tidying; then the ordinary end with the game's own save, and the record in the
  file has the word at the next join. *A second login* ends the freeze, and the new login's container is the base: if
  the try threw there is no quit's image, if only the save failed the image differs from the file, and either way the
  record has the word at once; if both worked, memory goes on.

**Outside the guarantee:** what moved in the tick in which the write failed, as a rule one move (a swap moves two
stacks: one can be there twice and the other missing) or one change by its work, can be there twice or be missing if a
save took it in between and the owner logs out, or the server ends, before the freeze is lifted. After that the file
holds pack and inventory of one moment, and a later save that fails leaves it so. A stack on the cursor that was
picked up in that tick counts as such a move. Nothing later adds to it, since nothing goes into the pack or out of it.

**The owner's ruling, Confirmed, 2026-12-26,** on a button: "Yes, accept (Recommended)" to: the companion stands still
until saving works, and what was being moved at that moment can be there twice or be gone if the owner logs out or the
server stops before then. A Reading, ours: a second login is a log-out, and a killed process a stop.

*What only changed in that tick* (a tool's wear, a craft) is then as it was at the last saved state (Proposed). What
it did to the world does not go back: a broken block stays broken, a placed one stays placed though the pack has it
again.

*What a killed server means,* plainly: what happened since the last save is gone, for inventory and pack alike, and
both are of the same moment. The game does so with the inventory itself, and the owner ruled it for a failed save
("Goes back too", below). While the pack is frozen, the risk of the failed move comes on top: twice or gone, as above.

### A piece whose bytes can't be made

No door takes one in (section 5), so it can only become one inside the pack, or come in while items are in doubt, when
no door is asked. No write throws and nothing freezes: the record is written without it. **The rule: its owner may take
it out as soon as a good write has left it out, nobody puts it in, and it is not lost in silence.**

- *First out of the record, then out of the pack.* It may go only once a good write has left it out, or the record
  would still hold what it was before, and it would be there twice. The base tells: a piece remembered there as left
  out, the same item and amount, in whichever slot, is in no record; any other counts as held. For one that counts as
  held the record is written before the click is let through; if that throws, the click is refused and the pack is
  frozen. Every other click goes on as usual.
- *In a frozen pack* one click alone is let through, and only for a piece remembered as left out: the one that picks
  up the whole stack with an empty cursor. Half of it is refused, since what stayed behind could have bytes again,
  would be in no record and would not be handed over. From the cursor it goes into the inventory as the window closes.
  A piece that became so in the tick in which the write failed stays, and goes back to its earlier form, as above
  (Proposed).
- The owner is told once, by its name (Proposed): "I can't save this: (name). Please take it out before you log out."
- *Still there at a log-out of either kind, or at a stop:* the same handler writes the record, then takes each piece
  remembered as left out from the pack in memory and hands it to the owner before the game's save, after a frozen
  pack's last try too, and with items in doubt: into the inventory, else to the ground at their feet
  (`GiveToOwner`). If another plugin forbids
  that drop, it is gone, or stays in memory at a second login. The log names it each time.
- **What no place can promise:** the game saves the inventory and the ground with the same item codec. What that
  refuses, the game leaves out, or keeps in part, with a line in its log (P14). So handed over, it fares as any such
  item of a player's own; only taking it out and using it up in time is sure. The owner's ruling above is about a
  write that throws and does not cover this; this is the version that loses nothing by our doing.

### A second login: the player's file has the word

A server with `players.disable-saving`, or one whose save failed, still reads the file at a login (P4), so the
inventory goes back to the file's moment. The record in the new login is compared with the quit's image:

- *the same:* memory goes on, nothing is touched;
- *different, or there is no image:* pack, `beside` and hunger are replaced from the record, and the owner and the log
  are told. A standing body keeps its own health, which is no item, and is dressed again from the new pack at once
  (`DemoCompanion.dress`; with no body, the next one is). The paused job and the waiting ones stay, as at every second
  login: a job holds no item and looks into the pack at each step, so it goes on with what is there now, or ends with
  its own line for what is missing. What it had put into the world or taken from it since the file's moment stays as
  it is, as for the owner's own inventory;
- *no record:* the same, with a first companion's kit and rations in place of the old pack. The inventory beside it is
  as old;
- *it cannot be read:* the companion ends as at a log-out, nothing is written (section 5).

**The owner's ruling, Confirmed, 2026-12-26,** on a card that asked what happens to the pack when the save failed:
"Goes back too (Recommended)": "Pack and inventory always come from the same moment, so nothing is doubled and nothing
vanishes between them. This only applies when a save failed; a normal second login still keeps the companion and its
pack as you ruled on December 17."

**Put away.** `/companion come` reads nothing: memory has the word. After a log-out while it was put away, the next
join brings the companion beside its owner like any other, no longer put away, with what it had.

## 4. The cursor, the request slots and the way out

- An item on the cursor or in the request screen's slots is, as such, in no file (P5): if the process dies before a
  later save, it is gone, as the owner chose. Only a save in the very tick it was picked up from the pack still finds
  it, in the record last written (section 3).
- **A log-out or a lost connection.** Mostly the player's own tick sees it first and closes the screen: cursor and
  request slots go back into the inventory, what finds no room falls to the ground. Only if the connection closes
  after that tick and before the server's look at its connections does all of it fall to the ground (P2). Both ways
  our quit handler runs after the closing and before the save, so nothing is in both.
- **A stop:** our stop closes the screens while the player still counts as here: the first way.
- **Death of the owner, the End, another world:** the container outlives them (P6). Nothing to do.
- **Death of the companion** drops nothing of what it wears (P7). The pack stays, as today.

## 5. Size, and what cannot be read

A byte array of 16 MiB makes the player's file unreadable; the game then tries the file before it, and if that is no
better the player starts new (P8). The whole player is at stake, not the pack.

- **What the record can't hold is not taken in.** From outside, items come by four doors: the pack window (cursor,
  shift-click, number key, off-hand key, drag), the request screen's hand-over, a pick-up, and the furnace of a
  smelting job, which the owner can fill too (`SmeltErrand.collect` and `runOutOfFuel`). At each the item is turned
  into bytes first, and the question is asked of the whole record as it would be afterwards: the pack as it is now,
  `beside`, `unread`, our keys and rows, what a newer version added, and the trial record and the live one together if
  both are there. The door says no when the bytes can't be made; and, if the move makes the record larger, when the
  whole would pass 1,048,576 bytes (`RecordBound.BYTES`, Proposed) or while a part can't be measured. The click is
  then cancelled, the hand-over refused, the drop left lying, the piece left in the furnace, and the owner is told.
  For a job it is the "no room" it knows already. The item stays where it was, so a log-out finds it there. Only boxes
  full of written books and the like come near.
- **Why a bound at all.** The disk has none for the sum. But an operator's query of an entity sends the player's whole
  data to the client, whose reader allows 2,097,152 bytes as it charges them (P15). What going over does to a client:
  Hypothesis.
- **Taking out is always allowed,** and so is any move that leaves the record as large as it is or makes it smaller,
  over the bound too. What is in the pack stays. Each question is asked anew, so room made by what left counts at
  once. A click that splits a heavy stack over more slots makes it larger: each part holds all its data.
- **No readable item is ever left out for the sum.** The bound is for the doors. The file has no limit for the sum,
  only for one byte array (P8). So whatever the pack has grown to inside (wear, a craft, a split of our own, an update
  that makes items longer, a stored record that comes in over), it is written whole. As built (#440), `write` ranks
  `slots` and `beside`, without the kept content, and leaves out the heaviest over the bound; step 3 takes that cut
  out and keeps the report.
- **Over is a report, not a fault.** `stillOver` is what the whole, kept content included, has above the bound, or 0.
  Over, with nothing left out and a good write, is a complete save: the base moves on, one warning is given, no
  freeze, nothing handed back, nothing tried again.
- **When "in" stays shut.** Content we only keep pushes no item out and stays as it is, but it counts, and a player
  can't take it out. So if what a newer version added fills the bound, or can't be measured, no net growth is let in,
  and the owner is told why; the way out is to run that newer version again. The same for `unread`, until its data
  pack is back. Items alone never shut it for good: they can be taken out.
  *Step 3 (decided 2026-12-27, PO Winterqueen):* the shadow governs no door, freeze or item. A door judges the pack in
  memory and the incoming item; what a newer version keeps in the container, an unreadable shadow and the other record
  container reach only `stillOver` and the log. The rule above holds from step 4, when the record is the live one. In
  step 3 the newer-key case of `record_over_the_bound_is_whole` is held by the core's unit tests, not by a server check.
- **A limit of the format:** one item whose own bytes reach 16 MiB can't be stored (P8); `write` leaves it out, and it
  is treated as a piece without bytes (section 3). Possible later: its bytes in several arrays in one row, under a new
  `format`, so that an older reader refuses it.
- **A Reading, ours:** that a stack too heavy for the record is not taken in follows from "nothing vanishes"; the
  owner was not asked about it.
- **One item cannot be read** (its data pack is gone): the rest loads, its bytes go to `unread` and are written back
  as they were at every write, never cut. Each join tries again; once read it goes to its slot, or to `beside` if that
  is taken. The owner and the log are told at the join.
- **The record as a whole cannot be read** (a newer `format`, or not our shape): no companion is made, nothing is
  written over it, the owner and the log are told. `CompanionMaker.make` throws and the session's containment of a
  join does the rest. `/companion fresh` makes none either: with no companion it answers the help text (slice 1c).

## 6. Proof

**The sentence to prove.** In what any save writes, inventory and record together, an item is never twice; and it is
there once, unless it was on the cursor or in the request slots in that tick (then once in the record last written, or
not at all). Three exceptions, all in section 3: saves made inside another plugin's handler of the same event, what
moved or changed in the tick in which a write threw (its effects on the world stay), and a piece whose bytes can't be
made, which the game can't save whole either, or reach 16 MiB (section 5). Any other item that a click did not move is
always there.

### The steps, one pull request each

Every check of steps 3 and 4 needs step 1's real player, but `record_write_time`. The checks count an item in the
pack, `beside`, the inventory, on the ground and in the file.

**Step 1. A real player for the checks** (#439, a draft). The game's own mock player, reached by reflection from the
check sources. It works on Paper: Tested, run 37 (P9). It skips the login, so that a new login waits for the old one
is not shown.

**Step 2. The record's form** (#440, a draft). `CompanionRecord`, `RecordBound`, `ChangedSlots`, `PlayerRecord`;
nobody calls it.

**Step 3. A shadow of the record is written; nothing in play ever comes from it.** Needs 1 and 2. All writes of
section 3 under the key `hallonia:companion_trial`, the base, the doors of section 5, and three changes to step 2's
code: the bound as a parameter of `CompanionRecord.write` and `PlayerRecord.write`, the check of each array in place
of the cut for the sum, and a question for the doors, how many bytes all of it would take after the move and whether
all was measured, counted as `write` counts (today only inside `write`, over `PlayerRecord`'s private `Store`), plus
the other record's container as it is serialized, if there is one. No later version takes a shadow for a record: at
this step a second login still goes on from memory, so after a failed save the shadow can hold what the inventory
holds too. It is read for two things only: as the base of a new login, and by the checks. One that can't be read is
logged once, nothing is written over it, and it counts for no door.

**Not at this step:** the freeze with its own save, and the rule for a piece without bytes. Nobody plays from a
shadow, so a write that throws is logged once and tried again next tick, a piece without bytes is left out and logged
once, and the companion and the clicks go on. A player notices one thing: a stack that is too heavy for the record, or
whose bytes can't be made, is not taken.

- First, what step 1 did not show of P1 and P6: `record_click_then_quit_in_the_same_tick`, a click, then a quit, and a
  kick, before the queued tidying has run: each item once, and the tidying does nothing after.
  `record_outlives_a_change_of_world`: from the End to the first world and back.
- `record_shift_click_with_no_room`, `record_shift_click_with_room_for_one`: 64 in the pack; `saveData` right after
  the move, before the tidying: 64 and 0; 63 and 1. The same with the game's own save at the end of the tick. Fails on
  a slot left out on a guess.
- `record_after_each_click`: number key, also as a swap with both slots full (A and B each once), off-hand key, pick
  up and put down, a drag over both, a double-click, a throw from the slot and from the cursor, the same with the drop
  cancelled by another handler, a marker, a shift-click that puts on, the window closed with a stack in hand; each
  with a save in the same packet round and with the game's own. Fails on an item twice, on one missing that was never
  held.
- `record_write_that_throws_is_only_logged`: clicks and a job go on, one line logged; the next good write holds the
  whole pack. Fails on a companion that stands still.
- `record_follows_work_and_meals`: a pick-up, a craft, a furnace loaded, a meal under way, a piece kept for the pack:
  each once. Fails on a `beside` left out.
- `record_at_a_quit`: a piece in the wrong slot, a queued tidying, a meal, a full pack, a stack in hand; both kinds of
  quit, both ways of P2. Fails on an item in neither or in both, and on a tidying that runs after the quit.
- `record_while_leaving_and_put_away`: a full pack, a meal, a body that will not go at first. Fails on a record from
  before the leave.
- `record_too_heavy_is_not_taken`: a box of written books by the window and a pick-up, a log with a heavy text by the
  hand-over and the furnace: it stays where it was, the owner is told once. Fails on a door left open.
- `record_over_the_bound_is_whole`, with a bound made small for the check: over it by a text grown in place, by a
  craft (step 3: the newer version's key, and that key not to be measured, are in the core's unit tests only). Each time every item
  is in the record, one warning, one write, nothing handed back. No net growth is let in, and the owner is told why:
  nothing more goes in, no stack is split, half a stack goes out, a swap for something smaller or as large goes; what
  left makes room at once. The live record's key beside the trial's: both count. Fails on an item left out, on a
  second write with nothing changed.
- Unit tests of the base: a write that throws, then a good one; wear changed in place; a new login. Fails on a base
  that moved on without a write. And of an item of 16 MiB: left out, told once, no write until the pack changes, the
  rest whole. And of a record that is read in over the bound, by its items or by `unread`: written back whole.
- `record_write_time`: a full pack, one slot changed. It only reports the time; a limit is set from what it shows.

**Closed before this slice is merged, from slice 1b:** a key's exchange that ends UNKNOWN (`SlotExchange`) can leave a stack twice
or gone in play; before the record is live, the companion must stop at it, as pull request #452 does for items in
doubt. Not built in the shadow.

**Step 4. The record goes live: the fix.** Needs 1b (#437), 1c (#436) and 3. Reading at a join, writing under
`hallonia:companion` and the second login's comparison go in together: with reading alone, a stack put into the pack
before a failed save would be in the pack in memory and in the inventory from the file, and the next good save would
keep both. The freeze with its own save and the rule for a piece without bytes (section 3) come with it. The shadow is
deleted at the first join, before the first live write, and never read. The kit goes only to an owner with no record.
The warning "if you log out before they are back, what they carry is lost" goes (`OwnerLine.AI_NOT_BACK`, contract W5,
AG-05, slice 1a's page), and LIM-5 is rewritten. A player notices the fix.

- `join_brings_the_companion_as_it_went`: named items by slot, worn row, hurt, hungry; no second kit, no bread. Fails
  on `main`.
- `join_kit_is_given_once`: no record: one kit; only a shadow: one kit, the shadow gone; a pack emptied by its owner:
  none. Fails on a kit for an empty record, on a shadow taken for a record.
- `join_after_the_companion_died`, `join_after_it_was_put_away`: the pack whole; full after a death, hurt as it was
  after a leave. Fails on a dead or a healed one.
- `join_with_a_record_it_cannot_read`: nobody made, the bytes unchanged after the quit, the owner told. Fails on a
  write over it.
- `join_after_a_heavy_box_was_refused`: a box of written books in a full inventory, drops forbidden by another
  handler; offered by a shift-click, by a number key, and from the cursor; the window closed, quit, join: one box, in
  the inventory. Fails on none, on two.
- `second_login_after_a_good_save`: pack and paused job untouched. Fails on a pack replaced.
- `second_login_after_a_failed_save_dresses_and_goes_on`: the body wears what the record says; a paused job goes on,
  one whose ingredient is gone ends with its line. Fails on a body in the old armour, on a job dropped.
- `second_login_after_a_failed_save_counts_one`: X in the inventory, saved; X into the pack; a second login on the
  older file, which the check puts back as a failed save leaves it; then a good save, a quit, a join: X once. The same
  with X taken out of the pack, with no record, and with a broken one. Fails on two, on none.
- `write_that_throws_freezes`: while it throws: clicks, a throw from the slot, the hand-over, a job, a meal under way,
  a pick-up, a tidying, `fresh`, a death and return, a leave and `come`: pack, inventory and ground stay as they are;
  one line said, one logged. A good write that is in the file lifts it. Fails on any item that moves.
- `piece_without_bytes_goes_to_its_owner`: the check makes one in the pack (an amount of 100, say): told once by name,
  no freeze; another stack goes in and out; it comes out by a click and is refused back in. One that became so since
  the last write: written first, then out. In a frozen pack: the whole stack comes out, half of it is refused, and one
  that became so in the tick of the throw stays. Left in until the quit, both kinds, with room and with a full
  inventory: all of it once in the inventory or on the ground as the quit handler ends, not in the record and not in
  the pack in memory. Fails on a click refused, on a piece in neither or in two.
- `join_after_a_write_that_threw`: a shift-click out and one in, a number-key swap, a pick-up. Thrown once: a good
  write, a quit, a join: all once. Thrown until the quit: the last good record beside the new inventory: the stack
  moved out twice, the one moved in missing, both at once for a number-key swap, all else once; a tool worn and a
  craft made in that tick are back in their earlier form. The same at a second login. Fails on any other count.
- `join_after_a_write_that_threw_on_the_old_file`: X out, the write throws, the player is saved, the next write is
  good. While our save is made to fail: still frozen, and tried after 1, 2 and 4 seconds, not each second. Once it
  works: lifted, and the file read back holds X once; then a failed save and a second login on that file, and a join
  on it as after a kill: X once. The file of before put back while still frozen: X twice, and nothing else. A first
  file, none before: lifted. The same time of change, a replacement that fails and leaves no file, a file that can't
  be looked at, a `saveData` that throws: each time still frozen, and tried again. Fails on a freeze lifted over the
  old file.
- `fresh_then_join_keeps_the_pack`. Fails on a kit, or on the old pack beside the new.

**Step 5. A stop and a kill, before any release that holds step 4.** Needs 4. A start check beside
`demo_start_check.py`, its own servers, ended by their handle. A real player joins, items are put in the pack, then
(a) `stop`, with the window open and a stack in hand, (b) the process is killed after a save, (c) killed after a
change that no save has seen. The next start: the same id joins and says what it has. Fails on a pack that is not of
the same moment as the inventory. #434 stays open until a person has seen the cases below.

### What still needs a person: 8 minutes (estimate)

What a client draws, and one real second login. On one build, after step 5; the first two are new cases of [the
companion body plan](manualTest_companionBody.md), beside SES-16:

1. Put five things in the pack and a helmet on, get it hurt, log out, join: 3 minutes.
2. The same after a stop and a start that a session makes: 2 minutes.
3. A second login of the same account from another launcher (SES-16, which is waiting for it anyway): 3 minutes.

## 7. Updating, and going back

**No change of version is promised to keep a pack. Empty the companion's pack before updating to step 4 and before
going back; the release note says so.** What happens otherwise:

- **Updating to step 4,** from any version before it: what companions carry at that stop is lost, as at every stop
  until then; a shadow is not read. Each owner has no record and gets one kit at the next join, and never again.
  `/companion kit`, an operator's command (#436), still gives one.
- **Going back to a version before step 4:** the record stays unread in the player's file (P10), out of reach.
  Companions are new at each join, with a kit, as before the fix. When step 4 returns, the record has the word again:
  the pack is as it was when step 4 was taken out, and what the companion carried in between is lost.
- **A record in a newer format.** `format` goes up if an older reader would do harm, and for any new key inside a row,
  since rows are written whole; a new key at the top does not raise it, and a writer leaves such keys as they are. A
  higher format is refused (section 5): no companion until the newer version is back.
- **An older game version.** Paper itself does not support it, and refuses the items (P12): each goes to `unread`.
- **A backup of the world put back** brings inventory and pack of one moment: they are one file.
- **Hallonia taken out for good:** what is still in a pack is reached only by a tool that edits player files.
- **Plugins that swap inventories** by world or server do not swap the record unless they carry the container along.
  For the operator's page.

## 8. Platform facts

Read at build 273: Verified. Run 37 is [step 1's
run](https://github.com/Tal-Kiraifayi/Project-Hallonia/actions/runs/52053026879), its six checks alone.

| Fact | Where read | Run |
|---|---|---|
| P1. A tick: packets, the scheduler, the levels, then players are saved. A task queued by a click runs in the next scheduler round, before a repeating task due then | `MinecraftServer` `runAllTasksAtTickStart`, `tickServer`, `tickChildren`; `CraftScheduler` | Tested, run 37, for the autosave only: the queued task ran before it. A click followed by a quit or a kick before the task runs: step 3 |
| P2. A log-out or a lost connection. The player's own tick sees it first and closes the screen (reason `CANT_USE`): cursor and trade slots back into the inventory, the rest to the ground. If the connection closes between that tick and `tickConnection`, `PlayerList.remove` closes it (`DISCONNECT`) and all of it falls. Then the quit event, then the save | `ServerPlayer.tick`, `ServerGamePacketListenerImpl.removePlayerFromWorld`, `PlayerList.remove`, `AbstractContainerMenu`, `MerchantMenu` | Tested, run 37: the first way, with room; a write in the quit handler is in the file. The others: step 1's check, not yet run |
| P3. A stop, and a crash by an exception in the main loop: plugins are disabled, then all players saved | `MinecraftServer` `runServer`, `stopServer` | Step 5 |
| P4. `players.disable-saving` stops the writing only; a login still reads the file | `PlayerDataStorage` `save`, `load` | No |
| P5. The player's file holds inventory, ender chest and worn things, not the cursor or a trade slot | `Player.addAdditionalSaveData` | Step 1's check, not yet run as it is now |
| P6. A respawn and a return from the End reuse the player object; nothing there clears the container | `PlayerList.respawn`, `ServerPlayer.reset` | Tested, run 37: two deaths, and the return from the End to a place in the End. With a change of world: step 3 |
| P7. A mannequin's death drops no equipment, and its loot table is empty. A data pack or a plugin can add drops | `LivingEntity.dropEquipment` (empty, not overridden), `mannequin.json` | No |
| P8. A byte array of 16,777,216 bytes or more is refused on reading; the file is backed up, `.dat_old` is tried, else the player is new. The file as a whole is read without a limit on its size (`NbtAccounter.unlimitedHeap`). A file is written beside the old one, forced to disk, then swapped. A save that fails is only logged: nothing is returned or thrown. Replacing the old file can fail, and a temporary file may remain. `Server.getLevelDirectory`, then `players/data` | `ByteArrayTag`, `PlayerDataStorage`, `NbtIo`, `Util.safeReplaceFile`, `CraftPlayer.saveData`, `LevelResource` | Step 4 |
| P9. The game's own mock player works on Paper outside the game's test server | `GameTestHelper` | Tested, run 37 |
| P10. The container is written by the same call and into the same file as the inventory (`BukkitValues`); keys nobody knows are kept | `Entity.saveWithoutId`, `CraftEntity`, `CraftPersistentDataContainer` | Tested, run 37: one file. Unknown keys: no |
| P11. A second login: kick event with its cause, then the quit and the save; the new login waits until the old one is out of the world and reads the file after that | `ServerCommonPacketListenerImpl`, `ServerLoginPacketListenerImpl`, `PrepareSpawnTask` | Tested, run 37, but for the waiting: person case 3 |
| P12. An item's bytes carry the data version: older ones are upgraded, newer ones refused with an exception | `PaperServerInternalAPIBridge.deserializeItem`, `MCUtil` | No |
| P13. A click or a drag in a window a plugin opened: the event, the game's move, then in the same call `broadcastChanges`, which fires `PlayerInventorySlotChangeEvent` for each changed slot of the player's inventory that the window shows (not the off hand). A throw fires `PlayerDropItemEvent` once the item has left its slot or the cursor; cancelled, the item goes to the inventory, and what finds no room there the game itself loses | `ServerGamePacketListenerImpl.handleContainerClick`, `AbstractContainerMenu` `doClick`, `triggerSlotListeners`; the listener in `ServerPlayer`; `CraftHumanEntity.openCustomInventory`, `CraftContainer` (its lower slots are the player's own inventory); `LivingEntity.drop` | Step 3 |
| P14. `set` on a container checks, converts, then does one `HashMap.put`; a nested container read from it is a copy. An item's bytes: the game's item codec (`getOrThrow`; amounts 1 to 99), then compressed NBT. The game's save of the inventory and of an item on the ground uses the same codec: on an error it logs, and stores only the part that could be written, if any | `CraftPersistentDataContainer.set`, `CraftPersistentDataTypeRegistry`, `CraftItemStack.serializeAsBytes`, `MCUtil.serializeTagToBytes`; `Inventory.save`, `ItemEntity.addAdditionalSaveData`, `TagValueOutput` | Step 3; the game's own save: no |
| P15. An operator's entity query answers with all of the entity's data, a player's container included; the reader of that packet allows 2,097,152 charged bytes, the player's file is read without a limit | `ServerGamePacketListenerImpl.handleEntityTagQuery`, `ClientboundTagQueryPacket`, `FriendlyByteBuf.readNbt`, `NbtAccounter.defaultQuota` | No |

**After a killed process** the player's file is the one of the last save that worked: with Paper's default, one is
tried every 6000 ticks (`ticks-per.autosave`), but with saving off or failing there is no limit to its age. Pack and
inventory are of that one moment. Chunks are saved at other moments, so an item that moved between the pack and the
world (a pick-up, a furnace, a drop) can be in both or in neither, as for a player's own inventory.

**Hypotheses left:** the time of a write (step 3 measures it); that an item inside a box is refused as loudly as one
in a slot when only it cannot be read. P13, cancelled drops included, is step 3's go or no-go: the protocol for clicks
rests on it, and if its checks fail, section 3 is open again before anything goes live.

## 9. Standards, and the mod

| Element | Standard | Disposition |
|---|---|---|
| Where the pack is kept | The game's own ender chest: in the player's file | Adopt |
| An item as bytes, and its upgrade | Paper's `ItemStack.serializeAsBytes` | Adopt |
| Reading a record | Tolerant reader with a format number (Fowler) | Adopt |
| Going live | A shadow run first, then one switch (dark launch) | Adapt: the shadow's data is never taken over |
| Writing it | Compare and write once a tick, in place of a write in each worker | Adapt: a dirty flag would have to be set in every worker, and a forgotten one doubles items |
| A save that failed | Capped exponential backoff | Adopt |
| A player in the checks | The game's own test helper | Adapt: reached by reflection, outside its test server |

**The mod:** Not built. When the pack is in the core (TD-29): a player attachment with a serializer and `copyOnDeath`,
and our own upgrade of the items, since NeoForge runs no data fixers on a mod's data (S6, S8 of the first page). The
core part of step 2 is shared.
