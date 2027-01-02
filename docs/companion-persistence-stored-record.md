# The stored record: a companion's pack in its owner's saved data (slice 2)

- **Status:** Proposed; only the owner's answers quoted in sections 1, 3, 5, 10 and 11, and decision 12, are
  Confirmed. For bug
  [#434](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/434) (HAL-DEF-21). A page of [the persistence
  design](companion-persistence-design.md). Step 4 is built and the plugin uses it: section 10 says what it does,
  section 11 what the switch changed and what is still open. For an operator: "Updating" in section 7.
- **Read at:** for the design, our code on main at `0c7b289f` with #436, #439 and #440, all merged since; Paper 26.3
  build 273, source commit `f9a98983`, its patches and the classes in its jar. Facts P1 to P19 are in section 8, each
  with what is read and what was run. For sections 10 and 11, main at `cd4428e9`.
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
| `pages` | What the owner wrote on pages 4 to 9 of the [Book of Life](book-of-life-design.md), section 5: UTF-8 bytes, a form feed between two pages | Absent: blank. At most 6,149 bytes, counted for the bound (section 5). Read with the same limits as a typed page. A version from before the key keeps it unread, so `format` stays 1. Not run yet |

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

  *A put-down in the pack raises none of the three* (found by run 57). What P13 predicts is "no changed slot of the
  owner's inventory", not "no event". So a stack put from the cursor into the pack by a move that changes no slot of
  the owner's (a put-down, a drag inside the pack) would be in no file until the tidying a tick later. Step 4 closed
  that with the write of a click under way (section 10.4).
  `record_pack_internal_move_is_in_the_record_when_the_packet_is_done`, a known failure before, and
  `record_pack_internal_move_trace_has_a_write_before_the_move` show it: Tested, run 116, on the shadow.

  *Not covered yet by slice 1's checks, and what could go wrong for a player:*

  | Case | Could go wrong for a player |
  |---|---|
  | i. A stack into a bundle in the pack, or out of one | The bundle's contents are counted by the check's tally as nothing, so the case needs a tally that reads contents; a save in the packet could hold the stack twice or not at all |
  | n, o, r. Another plugin swaps the held stack, drops from the off hand in the same click, or moves a dragged piece out after the fill (n and o are untested; r is open). m, the handler after ours at `HIGHEST` and one after our `MONITOR`, is tested only for the first | A stack twice, or one gone, after a crash before the next good save (the open cases of the design) |
  | A drag cancelled by another plugin after our `MONITOR`, and the window closed in the same tick | The pack is written for the drag when it began and again at the close; with the cancel after our MONITOR, a crash in between holds the stack twice (once in the owner's inventory, once in the slots) until the tidying of the next tick |
  | A handler of another plugin that lifts the cancel of a number key or the off-hand key at `MONITOR`, after ours | The plugin has made the exchange and the game then makes it again: both stacks are back where they were, and the record says the opposite until the tick's repair; a crash before the next good save then holds one stack twice and the other not at all. A lift at `HIGHEST` is put back by our handler at `MONITOR` |
  | A slot that throws, or takes nothing, while the plugin makes a key's exchange, and an undo that fails too, or a place that cannot be read after both writes came back | Only unit tests show it (`SlotExchangeTest`): a server's own slots can't be made to fail there. The outcome is UNKNOWN: a stack can be left twice (X/X or Y/Y) or gone, in play and not only in the file, recorded as it stands and logged with the slot, the key and the owner's id. After two writes without a throw, a place that cannot be read is not written over: no guess. An Error between the two writes is taken as UNKNOWN too, and goes on. It stops the companion as #452 does for items in doubt (`ItemMoves.unknown`): the owner is told once and nothing more is moved or written by the click; built in the join of the two |
  | A handler of another plugin registered before ours at `HIGHEST` or at `MONITOR` | The order of writes differs; not reached by ordinary clicks |
  | Two owners in one demo, the off-hand exchange of one inside a callback of the other | Before slice 1 one flag held back a second owner's write; now kept per owner, with no check yet |
  | `OwnLoginListener` reads public handlers only | A private handler added to a listener later is never heard by a check, which then passes without testing it |

  *A refusal that another plugin lifts* (#473, found in the review of #434, closed). The cancel for a shut pack, a
  retired one and someone else's view is given at `NORMAL`, again at `HIGHEST` and again at `MONITOR`, for clicks, keys
  and drags (#492). A lift at `MONITOR` after ours stays open. Shown over the live record too: section 11.

  *A number key while another plugin changes the hotbar stack in the click's own event* (closed by slice 1b). With the
  game's own exchange the file at the packet's end held one stack twice and lacked the other until the tick's repair.
  Now the plugin makes the exchange, as for the off-hand key, and writes at once:
  `number_key_hotbar_stack_changed_by_a_handler_is_in_the_file_when_the_packet_is_done` and
  `number_key_stack_made_in_an_empty_hotbar_is_in_the_file_when_the_packet_is_done`, Tested, run 116, on the shadow.

  *The moves of a job* (a stack the door refuses, one that merges, one that splits) at `Pickup.take` and at
  `SmeltErrand.collect`, `runOutOfFuel` and `takeBackOneToBurn` are Tested on the live record (section 11). The batch
  of a hand-over (`RequestMenu.handOver`) has no such check on the live record.
- *The off-hand key and a number key over a slot of the pack:* the off hand is the one slot this window does not show,
  so the game announces nothing; a hotbar slot is announced only if it differs from before the click. Our click handler
  makes both exchanges whole itself at `HIGHEST`, cancels the game's, and writes (`PackRecordEvents.exchange`; the one
  exception, items in doubt before the press, is at the end of this item): both
  stacks are read, the door is asked, each place is written once, both are read again, and if they are not exchanged
  each is given back what it held (`SlotExchange`, in the core). Both go through `ItemMoves` (#452) as the off-hand
  key's did on main: a move that threw and was undone is written as the pack then is, and one that leaves items in doubt
  is not written by the click. At `MONITOR` our handler cancels again a key's click whose cancel was lifted since (widened in #492, below), so
  that the game never makes the exchange as well. Our two other moves there (a click on a marker, a shift-click that
  puts something on) write at their end too. A number key whose hotbar button is not 0 to 8 (-1, which Paper documents
  even for the off-hand key, or 9 from a constructed event) is cancelled and reads and writes no slot.
  *With items in doubt before the press* (#450) our handler exchanges nothing (`PackRecordEvents.whileInDoubt`). A
  number key's exchange is the game's own then, and the announced hotbar slot brings the write. The off-hand key is
  refused over a live record, since nothing would announce that exchange before the tick, and is the game's own over a
  shadow. The door is not asked then for any way in, and a pack over the bound loses nothing by it: it is still written
  whole and only reported (section 5). Tested, run 115:
  `record_move_with_items_in_doubt_is_in_the_file_when_the_packet_is_done`. A stack that no record can hold at all is a
  known limit, [LIM-20](known-issues.md).

  *A written exception (the re-cancel at `MONITOR`).* Paper's rule is that a `MONITOR` handler changes nothing; this
  one cancels a key's click again there (widened in #492, below). Why: without it, a handler that lifts our cancel after us at `HIGHEST` makes
  the game exchange the two places a second time, unseen by the record. Limits: it cannot take back what another
  `MONITOR` handler decided before it, and a lift at `MONITOR` after ours stays open. **Decided at the switch,
  2026-12-28: it stays** (ours, not the owner's word). Two independent reviews of the switch gave the same reason:
  without it, a cancel lifted later lets the game make the exchange again, unrecorded, and the record now has the word.
  Its checks run on the live record too (section 11). When to look again: when Paper changes the order of a click's
  events. It is not watching; it puts back a decision already made. Standards table: Deviate from the `MONITOR`
  convention (Paper 26.3, EventPriority), recorded here. Checked by the cases with a lift in
  `pack_key_exchange_is_made_once_or_not_at_all_when_a_cancel_is_given_or_lifted`, which count each lift and each visit
  of `MONITOR`; the `setCancelled(true)` of `onKeyLeftToTheGame` taken out fails them. Since #492 the same exception
  holds for any click or drag on a pack that takes nothing or is another player's, for the same reason and with the same
  limits (`PackScreens.onPackClickSeen`, `onPackDragSeen`); its checks are the three of #473 (section 11).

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
  | A hotbar stack larger than the slot holds (only a command or another plugin makes one) | As much as fits goes in; the rest stays in the hotbar, or what was in the slot is put elsewhere in the inventory or dropped | **Refused with a line, nothing moves. Confirmed: the owner, 2026-12-28, "Yes, refuse (Recommended)"** |

  For other plugins the click is now a cancelled one, as the off-hand key's is: one that only watches clicks which were
  not cancelled no longer sees a number key over the pack. A plugin that cancels the click before ours and lifts that at
  `HIGHEST` after ours gets no exchange, where the game made one.

**Another plugin that saves in the middle of a click: Confirmed, the owner, 2026-12-27** ([LIM-17](known-issues.md)).
The same for one that changes the click after our handlers: Confirmed, the owner, 2026-12-28, "Yes, known limit
(Recommended)".
For a player: if another plugin saves you in the very moment you click in the pack window, and the server crashes before
the next good save, what that click moved can be there twice or be gone. Our handlers of a changed slot and of the
window's closing are at `LOWEST`, but within one priority Bukkit goes by the order of registering, so another plugin's
`LOWEST` handler can run first, and its save holds the new inventory beside the record last written. Our handler of a
drop is at `MONITOR`, since a cancelled drop gives its stack back after the event: there every handler of another plugin
at an earlier priority runs first. For example a shift-click of A out of the pack: then A twice, and one into it: then A
nowhere. The next good save puts the file right. No event comes earlier after the move, and a write before the move
would lose items instead.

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
- *Confirmed* by a mark of the try found in the player's file, no longer by the file's time; the tries wait by capped
  exponential backoff, after 1, 2, 4 and so on up to 60 seconds, since each failed save can leave a temporary file
  behind (P8). Section 10.5 holds.
- With `players.disable-saving` no save is ever confirmed, and only a new login ends the freeze. The setting is read,
  and the owner is then told so (10.5).
- The companion stands: no job, fight, meal or pick-up. A meal under way ends, its piece kept beside the pack
  (`keepUntilThereIsRoom`), where the record has it. It says once (Confirmed: the owner, 2026-12-28): "I can't save my
  pack right now, so I'm standing still until I can."
- The window and the request screen take no click, whatever is clicked (`PackScreens.takesNoClick`), no tidying runs,
  `GiveToOwner` gives nothing (what it is handed stays with the companion), and `/companion fresh`, `kit` and every
  order are refused.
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

No door takes one in (section 5), so it can only become one inside the pack. The one exception: while items are in doubt
no door is asked, and the owner can put one in (LIM-20). No write throws and nothing freezes: the record is written
without it. **The rule: its owner may take it out while the pack takes clicks; nobody puts it in, but for that
exception; and it is not lost in silence.**

- *First out of the record, then out of the pack.* There is no rule for the single piece. Before a click that the game
  makes is let through, the whole pack is written (`PackScreens.onPackClickSeen`), and a good write leaves the piece
  out, so it is not in the record and with its owner too. If that write throws, the click is refused and the pack is
  frozen. A key's exchange the plugin makes itself, and writes right after it; if that write throws, it is a move of the
  tick in which the write failed, as above.
- *In a frozen pack* it stays where it is, like everything else. The owner is told of it once the freeze is lifted. A
  piece that became so in the tick in which the write failed goes back to its earlier form, as above (Proposed).
- The owner is told once per name, again when more of it are left out or doubt begins (Confirmed: the owner,
  2026-12-28): "I can't save this: (name). Please take it out before you log out." While items are in doubt the line is
  (Confirmed: the same day): "I can't save this: (name). Something went wrong as I moved items, so I can't hand it back
  when you log out, and you can lose it if it is still in my pack then. Please take it out now."
- *Still there at a log-out of either kind, or at a stop:* the same handler writes the record, then takes each piece
  remembered as left out from the pack in memory and hands it to the owner before the game's save, after a frozen
  pack's last try too: into the inventory, else to the ground at their feet (`GiveToOwner`). If another plugin forbids
  that drop, it is gone, or stays in memory at a second login. The log names it each time. With items in doubt none is
  handed over: a known limit, LIM-20.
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
- *it cannot be read:* an empty pack and no kit. Section 10.3 says what is kept of the old bytes and what the owner is
  told.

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
  shift-click, number key, off-hand key, drag), the request screen's hand-over, a pick-up, and the furnace of a smelting
  job, which the owner can fill too (`SmeltErrand.collect` and `runOutOfFuel`). At each the item is turned into bytes
  first, and the question is asked of the whole record as it would be afterwards: the pack as it is now, `beside`,
  `unread`, our keys and rows, and what a newer version added under the same key. The live door counts the live record's
  key only: a shadow that could not be deleted is not counted (10.4). The door says no when the bytes can't be made;
  and, if the move makes the record larger, when the whole would pass 1,048,576 bytes (1 MiB, `RecordBound.BYTES`) or
  while a part can't be measured. Confirmed: the owner, 2026-12-28, "Yes, keep it (Recommended)", for the bound and for
  the refusal of a heavier stack with "(item) is too heavy to keep safely in the pack, so it is not taken in.". The
  click is then cancelled, the hand-over refused, the drop left lying, the piece left in the furnace, and the owner is
  told. For a job it is the "no room" it knows already. The item stays where it was, so a log-out finds it there. Only
  boxes full of written books and the like come near.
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
  memory and the incoming item; what a newer version keeps in the container reaches only `stillOver` and the log, an
  unreadable shadow only the log, and the other record's container is counted nowhere. The rule above holds from step 4,
  when the record is the live one. In step 3 the newer-key case of `record_over_the_bound_is_whole` is held by the
  core's unit tests, not by a server check.
- **A limit of the format:** one item whose own bytes reach 16 MiB can't be stored (P8); `write` leaves it out, and it
  is treated as a piece without bytes (section 3). Possible later: its bytes in several arrays in one row, under a new
  `format`, so that an older reader refuses it.
- **A Reading, ours:** that a stack too heavy for the record is not taken in follows from "nothing vanishes"; the
  owner was not asked about it.
- **One item cannot be read** (its data pack is gone): the rest loads, its bytes go to `unread` and are written back
  as they were at every write, never cut. Each join tries again; once read it goes to its slot, or to `beside` if that
  is taken. At each login the owner is told once, after the welcome, and the log has one warning (#491,
  `RecordAtJoin.sayOfWhatStaysUnread`; the words are Confirmed: the owner, 2026-12-28).
- **The record as a whole cannot be read** (a newer `format`, or not our shape): the companion comes all the same, with
  an empty pack and no kit. What is kept of the old bytes, and what the owner and the log are told: section 10.3.

## 6. Proof

**The sentence to prove.** In what any save writes, inventory and record together, an item is never twice; and it is
there once, unless it was on the cursor or in the request slots in that tick (then once in the record last written, or
not at all). Four exceptions: saves made inside another plugin's handler of the same event; what moved or changed in
the tick in which a write threw (its effects on the world stay); a move that left items in doubt (#450); and a piece
whose bytes can't be made, which the game can't save whole either, or reach 16 MiB (section 5). Any other item that a
click did not move is always there. The sentence is about the player's file alone: what moves between the pack and the
world as a server is killed is [LIM-19](known-issues.md).

### The steps, one pull request each

Every check of steps 3 and 4 needs step 1's real player, but `record_write_time`. The checks count an item in the
pack, `beside`, the inventory, on the ground and in the file.

**Step 1. A real player for the checks** (#439). The game's own mock player, reached by reflection from the
check sources. It works on Paper: Tested, run 37 (P9). It skips the login, so that a new login waits for the old one
is not shown.

**Step 2. The record's form** (#440). `CompanionRecord`, `RecordBound`, `ChangedSlots`, `PlayerRecord`.

**Step 3. A shadow of the record is written; nothing in play ever comes from it.** Needs 1 and 2. All writes of section
3 under the key `hallonia:companion_trial`, the base, the doors of section 5, and three changes to step 2's code: the
bound as a parameter of `CompanionRecord.write` and `PlayerRecord.write`, the check of each array in place of the cut
for the sum, and a question for the doors, how many bytes all of it would take after the move and whether all was
measured, counted as `write` counts (today only inside `write`, over `PlayerRecord`'s private `Store`). No later version
takes a shadow for a record: at this step a second login still goes on from memory, so after a failed save the shadow
can hold what the inventory holds too. It is read for two things only: as the base of a new login, and by the checks.
One that can't be read is logged once, nothing is written over it, and it counts for no door.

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
- `record_over_the_bound_is_whole`, with a bound made small for the check: over it by a text grown in place, by a craft
  (step 3: the newer version's key, and that key not to be measured, are in the core's unit tests only). Each time every
  item is in the record, one warning, one write, nothing handed back. No net growth is let in, and the owner is told
  why: nothing more goes in, no stack is split, half a stack goes out, a swap for something smaller or as large goes;
  what left makes room at once. Fails on an item left out, on a second write with nothing changed.
- Unit tests of the base: a write that throws, then a good one; wear changed in place; a new login. Fails on a base
  that moved on without a write. And of an item of 16 MiB: left out, told once, no write until the pack changes, the
  rest whole. And of a record that is read in over the bound, by its items or by `unread`: written back whole.
- `record_write_time`: a full pack, one slot changed. It only reports the time; a limit is set from what it shows.

**Step 4. The record goes live: the fix.** Built (section 10); the switch is section 11, which also names the checks
below that are not built. Needs 1b (#437), 1c (#436) and 3. Reading at a join, writing
under `hallonia:companion` and the second login's comparison go in together: with reading alone, a stack put into the
pack before a failed save would be in the pack in memory and in the inventory from the file, and the next good save
would keep both. The freeze with its own save and the rule for a piece without bytes (section 3) come with it. The
shadow is deleted at the first join, before the first live write, and never read. The kit goes only to an owner with no
record. The warning "if you log out before they are back, what they carry is lost" is gone (`OwnerLine.AI_NOT_BACK`,
contract W5, AG-05, slice 1a's page), and LIM-5 is rewritten. A player notices the fix.

- `join_brings_the_companion_as_it_went`: named items by slot, worn row, hurt, hungry; no second kit, no bread. Fails
  on `main`.
- `join_kit_is_given_once`: no record: one kit; only a shadow: one kit, the shadow gone; a pack emptied by its owner:
  none. Fails on a kit for an empty record, on a shadow taken for a record.
- `join_after_the_companion_died`, `join_after_it_was_put_away`: the pack whole; full after a death, hurt as it was
  after a leave. Fails on a dead or a healed one.
- The five `join_with_a_pack_it_cannot_read_` checks: an empty pack and no kit, the owner told once, one log line, the
  old container aside and equal, what is given after kept. Fails on a kit, a line never told, the bytes dropped.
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
  no freeze; another stack goes in and out; it comes out by a click and is refused back in. One that became so since the
  last write: written first, then out. In a frozen pack no click takes it out. Left in until the quit, both kinds, with
  room and with a full inventory: all of it once in the inventory or on the ground as the quit handler ends, not in the
  record and not in the pack in memory. Fails on a click refused while the pack is not frozen, on a piece in neither or
  in two.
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

**Step 5. A stop and a kill, before any release that holds step 4.** Built: `stop_kill_check.py`, Tested, run 116.
Needs 4. A start check beside `demo_start_check.py`, its own servers, ended by their handle. A real player joins, items
are put in the pack, then (a) `stop`, with the window open and a stack in hand, (b) the process is killed after a save,
(c) killed after a change that no save has seen. The next start: the same id joins and says what it has. Fails on a pack
that is not of the same moment as the inventory. #434 stays open until a person has seen the cases below.

### What still needs a person: 8 minutes, and 5 for the update (estimates)

What a client draws, and one real second login. On one build, after step 5; cases of [the companion body
plan](manualTest_companionBody.md):

1. Put five things in the pack and a helmet on, get it hurt, log out, join (SES-22): 3 minutes.
2. The same after a stop and a start that a session makes (SES-27): 2 minutes.
3. A second login of the same account from another launcher (SES-16, which is waiting for it anyway): 3 minutes.

The update itself (SES-28) comes on top: 5 minutes (estimate), with a build from before the live record first.

## 7. Updating, and going back

**No change of version is promised to keep a pack. Empty the companion's pack before this update and before going back;
the words and steps below say so.**

"The update" is the one to the first version whose companions keep their pack. You can tell by the line about records in
the server's log at the start: the older versions say `SPIKE|demo|records|in use: SHADOW`, or have no such line; this
version says `HALLONIA|demo|records|in use: LIVE`.

**The announcement, for the players:**

> From this version on your companion keeps their pack, what they wear and hold, their health and their hunger when you
> log out and when the server stops. **What they carry at the update itself is lost, this one time.** If you are online
> before the update: call your companion back with `/companion come` if they are put away, take what you want to keep
> out of their pack and off their body, and log out. If you are not online there is nothing to do. At your first login
> after the update your companion comes with a starting kit, if the server has no pack saved in the new way for you yet;
> if it has one, from a test of the new version, they come with that pack and no kit. After that no second kit comes.

**For the operator, in this order:**

1. Before anything is restarted, pause every automatic or habitual redeploy, so that none brings the update before the
   packs are empty. Check that the server saves its players: in `spigot.yml`, `disable-saving` under `players` must be
   `false`. If it is `true`, don't update: a server that doesn't save its players is not supported.
2. Announce the update with the words above. Only the packs of players who are online can be lost: the version before
   keeps no pack once its owner has logged out.
3. Wait until those players have emptied their companions' packs and logged out. A companion that is put away must be
   brought back with `/companion come` first, or its pack can't be opened.
4. Stop the server with `stop`. Keep a backup of the world **and** the player files, both of that one moment.
5. Install the new version and start the server. The log says `HALLONIA|demo|records|in use: LIVE`. No setting switches
   it off. Redeploys may be resumed once this server's log has said so, and only with this version or a newer one.

What to know with it:

- *Why the server must save its players.* With `players.disable-saving` on, the game writes no player file any more but
  still reads the old one at each login. So a player without a saved pack in that file gets a kit at every login, and
  one with a saved pack gets that old pack back each time.
- *The kit comes only if the player's file has no saved pack of the new kind.* A pack saved by a test of the new version
  on the same world returns, and no kit. A saved pack that can't be read as a whole gives an empty pack and no kit; the
  server tries to set its old bytes aside in the player's file, and the log says what became of them (section 10.3).
  Single items that can't be read are kept, and the others come.
- *Don't go back to rescue an old pack.* The older version had it in memory only, so it isn't there.
- *Going back to an older version is not supported.* If it is done all the same, have the packs emptied first then too:
  the older version can't reach what is in them. And empty the companion's pack again before this version returns: the
  pack this version had saved comes back as it was, what was put in the pack meanwhile is lost, and what was taken out
  of a kit meanwhile stays with its owner.

**Why this one loss, and why nothing is doubled.** The version before keeps the pack in memory only, so its last stop
drops it, as every stop before it did. It also wrote a shadow of the pack into the player's file, under
`hallonia:companion_trial`. The live record has another key, `hallonia:companion`; the join reads that one alone
(`LiveRecord`, `RecordAtJoin.make`), finds none, gives the kit, sets the first record, and deletes the shadow without
reading it. No code copies a shadow into a record, so what a player took out before the update can't come back from it.
The shadow is deleted once the record is set and before the companion arrives in the world. So a join that throws later
than that has deleted it already, and one that throws earlier leaves it; nothing reads it either way. A player who
never joins again keeps it in their file, and it does nothing.

What happens otherwise:

- **Updating to this version,** the first with step 4, from any version before it: what companions carry at that stop is
  lost, as at every stop until then, also that of a player who is online; a shadow is not read. An owner with no record
  gets one kit at the next join, and never again. One who has a record already, from a test build with the live record
  on that same world, gets that pack and no kit. Tested with files of both kinds, run 115:
  `old_file_with_no_companion_gets_one_kit`, `old_file_left_by_the_shadow_gets_one_kit`. `/companion kit`, an operator's
  command (#436), still gives one.
- **Going back to a version before step 4:** the record stays unread in the player's file (P10), out of reach.
  Companions are new at each join, as before the fix, and each such login gives another kit, which the owner can keep.
  When step 4 returns, the record has the word again: the pack is as it was when step 4 was taken out, nothing in it
  is doubled, and what the companion carried in between is lost. Tested for one login in between, run 115, on the
  checks' own demos: `record_off_and_on_again_brings_the_pack_once`.
- **A record in a newer format.** `format` goes up if an older reader would do harm, and for any new key inside a row,
  since rows are written whole; a new key at the top does not raise it, and a writer leaves such keys as they are. A
  higher format is not read: section 10.3.
- **An older game version.** Paper itself does not support it, and refuses the items (P12): each goes to `unread`.
- **A backup of the world put back** brings inventory and pack of one moment: they are one file. One player's older
  file put back by itself does not fit the world any more: [LIM-21](known-issues.md).
- **Hallonia taken out for good:** what is still in a pack is reached only by a tool that edits player files.
- **Plugins that swap inventories** by world or server do not swap the record unless they carry the container along.
  For the operator's page.

## 8. Platform facts

Read at build 273: Verified. Run 37 is [step 1's
run](https://github.com/Tal-Kiraifayi/Project-Hallonia/actions/runs/52053026879), its six checks alone.

| Fact | Where read | Run |
|---|---|---|
| P1. A tick: packets, the scheduler, the levels, then players are saved. A task queued by a click runs in the next scheduler round, before a repeating task due then | `MinecraftServer` `runAllTasksAtTickStart`, `tickServer`, `tickChildren`; `CraftScheduler` | Tested, run 37, for the autosave only: the queued task ran before it. A click followed by a quit or a kick before the task runs: step 3 |
| P2. A log-out or a lost connection. The player's own tick sees it first and closes the screen (reason `CANT_USE`): cursor and trade slots back into the inventory, the rest to the ground. If the connection closes between that tick and `tickConnection`, `PlayerList.remove` closes it (`DISCONNECT`) and all of it falls. Then the quit event, then the save | `ServerPlayer.tick`, `ServerGamePacketListenerImpl.removePlayerFromWorld`, `PlayerList.remove`, `AbstractContainerMenu`, `MerchantMenu` | Tested, run 37: the first way, with room; a write in the quit handler is in the file. Without room, and closed after the player's tick (made by the check's own call): Tested, run 116, by P5's check |
| P3. A stop, and a crash by an exception in the main loop: plugins are disabled, then all players saved | `MinecraftServer` `runServer`, `stopServer` | A stop: Tested, run 116; a crash by an exception: no |
| P4. `players.disable-saving` stops the writing only; a login still reads the file | `PlayerDataStorage` `save`, `load` | No |
| P5. The player's file holds inventory, ender chest and worn things, not the cursor or a trade slot | `Player.addAdditionalSaveData` | Tested, run 116, for a cursor and trade slots held at a save and three ways of closing: `real_player_cursor_and_trade_slots_are_in_no_file`. Other orders of closing: no |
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
| P16. A click: every branch that adds to a slot of the window begins with a stack on the cursor, or changes a slot of the owner's, or is the off-hand key. A drag: the cursor is lowered before the event; after it, unless refused, each slot is set to the event's own stack, which fills only empty slots or adds to the same item; refused, the old cursor is put back. Between the event and the move nothing else runs | `AbstractContainerMenu` `doClick`, `broadcastFullState`; Paper's patches of `AbstractContainerMenu` and `ServerGamePacketListenerImpl` | Verified by reading. Played by `record_pack_internal_move_is_in_the_record_when_the_packet_is_done` and `record_pack_internal_move_trace_has_a_write_before_the_move` on the shadow, and by their `live_` twins on the live record (Tested, run 119) |
| P17. A player's save fires no event, before or after | Paper's patches of `PlayerList` (`save`) and `PlayerDataStorage` (`save`); the API's event names | No |
| P18. A shift-click from the owner's inventory goes into all 45 slots of the pack's window: first onto equal stacks, then into an empty one | `ChestMenu.quickMoveStack`, `CraftContainer` | `door_asks_where_the_item_goes` on the shadow, `live_door_asks_where_the_item_goes` on the live record (Tested, run 119) |
| P19. The player's file is one gzip stream. `Server.getOfflinePlayer` gives the online player if there is one, so the API can't read the file while the owner is on | `NbtIo.writeCompressed`; `CraftServer.getOfflinePlayer` | `write_that_threw_is_lifted_by_the_mark` |

**After a killed process** the player's file is the one of the last save that worked: with Paper's default, one is
tried every 6000 ticks (`ticks-per.autosave`), but with saving off or failing there is no limit to its age. Pack and
inventory are of that one moment. Chunks are saved at other moments: LIM-19.

**Hypothesis left:** that an item inside a box is refused as loudly as one in a slot when only it cannot be read. The
protocol for clicks rests on P13, cancelled drops included: `record_after_each_click` passes on the shadow (run 116).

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

## 10. Step 4: the live record

- **Status:** built and merged (#482); the plugin's own demo uses it since the switch (section 11). Decisions are
  Proposed unless this section or section 11 says Confirmed.
- **Evidence:** all checks of the live record (10.2) pass in the five full Paper passes of [run
  116](https://github.com/Tal-Kiraifayi/Project-Hallonia/actions/runs/52234429826) on 161f8364, where 652 of 656 checks
  pass and the four known gaps fail as listed: Tested. Between that commit and main at `cd4428e9` no code changed but in
  comments. "On the shadow" marks a check that has not run on the live record. What no run has shown is in 10.8.
- **Where this section and sections 3 to 7 differ, this one holds.**
- **Some section numbers in code comments** (10.2, 10.6 to 10.8) are an earlier draft's and don't fit this page.
- **Solution type:** plain code, tier 0, no model. It degrades by standing still, never by guessing.

| Word | Means |
|---|---|
| *record* | The container `hallonia:companion` in the owner's own saved data (section 2) |
| *shadow* | The same under `hallonia:companion_trial`, written by the versions from step 3 to the switch, never read for play. Only checks write it now |
| *keeper* | `RecordKeeper`: one object for one login, the only writer of the record. States `NEW`, `OPEN`, `FROZEN`, `CLOSED` |
| *the file* | The player's own file: inventory and record together, always of one moment (P10) |

### 10.1 What the owner has settled

The earlier answers are quoted in sections 1 and 3 and in [the first page](companion-persistence-design.md), section 8.
New, 2026-12-27:

| Point | Answer | Confirmed |
|---|---|---|
| The disk is full, or the game can't save the owner. The game tells nobody, so the companion does not know | "No, keep going": the companion does not stand still. Pack and inventory go back together to the last good save, as for a second login. Only our own write that throws freezes (10.5) | Yes |
| The saved pack can't be read | The companion comes all the same, with an error that explains why (10.3), and the case is called not supported ([LIM-18](known-issues.md), with the owner's words) | Yes |
| Items in doubt | "move no more items" ([LIM-20](known-issues.md)) | Yes |

### 10.2 Which record is in use

- `RecordUse` is chosen once for a demo, where it is made: `LIVE`, or `SHADOW`. Nobody has an option, a command or a
  setting for it.
- The plugin's own demo is `LIVE`, in every world (`CompanionPlugin.startCompanions`, the one place that makes it).
  `SHADOW` is asked for by name in the checks alone: by the shadow's own (`ShadowRecordChecks`, two in `BodyCountChecks`), and by
  two of `OldFileChecks` that need a server from before the switch, `old_file_left_by_the_shadow_gets_one_kit` and
  `record_off_and_on_again_brings_the_pack_once`. Whoever takes the shadow out (#478) must deal with those two as well:
  they check the update and the way back, not the shadow, and need another way to stage the older version.
- The start option `-Dhallonia.spike.records=live` no longer chooses the record. It only lets the driver of the stop
  and kill check (`StartCheckDriver`) answer the console, and only if the server's main world is the start check's own
  (`demo-start-check`). In any other world it is ignored, with one line. Only the checks' jar knows the option.
- The plugin says which it uses in its own start line: `HALLONIA|demo|records|in use: LIVE` or `SHADOW`.
- These checks make their demos `LIVE` themselves: `JoinChecks`, `SecondLoginChecks`, `FreezeChecks`,
  `StandstillChecks`, `LeftOutPieceChecks`, `WorkerMoveChecks`, `OldFileChecks` and `DoubtChecks`. Three stop and kill
  rows use the option, for the driver. The entries of `ShadowRecordChecks.all()` run on the shadow, which they ask for,
  and 31 `live_` checks of `ShadowRecordChecks` run the same rules over the live record (#490); the 32nd, the health
  twin `live_demo_join_after_a_hurt_body_went_has_the_health_it_went_with`, is in `BodyCountChecks`.
  `live_record_write_time` covers only part of its shadow rule: it counts writes, not looks. Those that take the default
  demo run on the live record since #495, and so do the three classes that give their own maker since #496 (Tested in
  one local run, 6de8d39c).

### 10.3 Reading at a join

The record is read once for each login: when a companion is made for it (`RecordAtJoin.make`), and at a second login
(`goesOn`). `/companion fresh`, `/companion come`, a replaced companion and the AI app's return read nothing: the keeper
belongs to the login, not to the companion.

| Reading | Companion | Kit | First write |
|---|---|---|---|
| `MISSING` | New | Yes, and in no other case | In the same call, before anything can be moved |
| `EMPTY` or `FOUND` | As it went | No | Only if something differs |
| `UNREADABLE` | New, with an empty pack | No: a record is there, and it is the proof that the kit was given | In the same call: the first record over it. The old bytes: below |
| A throw while reading, decoding or placing | None; the owner is told they could not join | No | None in this login. A throw is never taken for `MISSING` |

- **All or nothing.** The pack is read, decoded and staged in memory before anything is told, shown, given or put in the
  world. The keeper opens only after that, and until it opens nothing is written. After a throw the next login reads
  again what is there. Only an owner who still has no record then gets the kit; once the first record is set, it has
  the one kit. The shadow is deleted at a join where the keeper is open, unread; a failed delete is logged and tried
  again at the next join.
- **A pack that can't be read** (a newer `format`, or not our shape): the companion comes with an empty pack and no kit,
  and what is given to it from then on is saved as usual. Going back to a version that reads the old bytes is not
  supported.
- **What is kept of the old bytes** (`PlayerRecord.setAside`): the old container, whole, under
  `hallonia:companion_unreadable`, and only the latest one. Nothing reads it again. Lost for good are the one set aside
  before it, a value under our key that is no container, and the container itself if setting it aside throws. The log
  line says which. Tested, run 115 (`old_file_set_aside_twice_keeps_the_latest`), but for that throw, which no check
  stages.
- **What is said of it.** To the owner: "(name)'s saved pack can't be read: (cause). That isn't supported, so they came
  with an empty pack." With the cause "it was saved by a newer version of the server" the words are Confirmed: the
  owner, 2026-12-28, "Yes, keep them (Recommended)". The other cause's words, "it is not in a form this version of the
  server knows", were confirmed the same day, on a later button. At a join the line is tried from the first tick on, again at the next
  tick if sending it throws, and once it has not thrown it counts as told; at a second login it is tried once, after the
  welcome. That the owner has seen it is not sure. The log gets one line for the login: the reason code, the format
  found and the format known, the owner's id and what became of the old bytes.
- **One item that can't be read:** section 5.
- **A second login** with a companion in memory: as section 3. If the new login's record is not the quit's image the
  companion's pack is replaced from it, the body is dressed again, and the owner is told ("(name)'s pack is as it was at
  your last save."). No record: a first companion's kit. A record that can't be read: as at a join. A step that throws
  ends the companion with nothing handed out, and the record has the word.

### 10.4 Writing: the click under way, and the doors

- **A click under way.** A left or right click with something on the cursor over a pack slot, and a drag into the pack,
  is under way from our write at `HIGHEST` until the first write after the packet. While it is under way every write of
  ours counts the cursor's stack in `beside`; for a drag, the pack as the drag will leave it (`DragImage`). `MONITOR`
  writes again, whatever became of the event. The end is the tidying, the tick, the owner's next click, the window
  closing, the quit or the stop, which write the pack without the cursor. A save fires no event (P17), so no later event
  could come before it; this way a save between our write and that end has the stack once. What it costs: after a crash
  a stack still on the cursor can be in the pack, where a chest would have lost it.
- **What that does not cover:** another plugin's save inside the click (LIM-17) or its change of the click (section 11);
  items in doubt; what moves between the pack and the world (LIM-19); and a stack picked up from the pack onto an empty
  cursor. That click is not under way, so the next write leaves the stack out; if a save takes that write and the server
  crashes before the stack is put down, it is gone, as with a chest (section 1).
- **A write that is not held** (it throws, or the pack is frozen) cancels the click before the game moves anything.
- **Other entries write at their end:** a hand-over on the request screen, `/companion kit`, `/companion hunger give`,
  `/companion fresh` and a leaving (`DemoMode.leaveFor`), besides the tick, the tidying, the quit and the stop. Also
  when they throw (HAL-DEF-30): what they gave the owner by then is the owner's. Such a write must
  not have less than the last good one had, but for what was given out: an item on its way goes back or is kept after an
  exception. Items in doubt are the exception to it, and an Error is not supported but where HAL-DEF-31 names it
  ([LIM-23](known-issues.md)). `/companion come` has no write of its own, as it gives nothing out: it ends a meal only
  where the area has just unloaded, and what finds no room in the pack there stays beside it (Tested in one local run,
  d7c07ad6: `come_over_an_unloaded_area_in_a_meal_keeps_the_piece_beside_the_pack`).
- **The door** (section 5) at the switch: a shift-click is judged again at `HIGHEST` for the way it really goes, worn or
  into the storage, tried on all 45 slots of the window (P18); a job's add reaches the 36 of storage. The bound is asked
  of the whole live record: the pack, `beside`, `unread` and what a newer version keeps there; where a part can't be
  measured, nothing that makes it larger comes in. The shadow never counts. The pick-up and the furnace of a smelting
  job (`Pickup`, `SmeltErrand`, three sites) ask the door too.
- **The image in between can be over the bound** for up to a tick: a swap is written as the pack plus one entry for the
  cursor's stack. No click is refused for it. Written whole; an operator's query may fail on it (P15, Hypothesis).

### 10.5 The freeze, and when it is lifted

Section 3 holds, with these changes:

| From | Event | To |
|---|---|---|
| `NEW` | A record set, or found and the pack whole | `OPEN` |
| `NEW` | Any throw | `CLOSED` |
| `OPEN` | A write throws | `FROZEN` |
| `FROZEN` | A good write, a save, and the try's mark found in the file | `OPEN` |
| Any | Quit, stop | `CLOSED`, for good |

- **Confirmed by a mark, no longer by the file's time** (replaces section 3's rule; [decision
  12](decisions/0012-the-games-player-file-is-read-for-a-mark.md), Confirmed). Each try writes the mended record with a
  mark, 16 random bytes of the login and the number of the try (`SavedMark`), saves the player, and a task beside the
  server's thread walks the player's `.dat` for that mark (`MarkLook`, read as a stream). Found at its place, of the
  right type, the file read to its end: the freeze is lifted. Anything else, also a late answer, leaves it frozen. The
  API can't read the file of a player who is online (P19), so a small reader of our own does. Tested by
  `write_that_threw_is_lifted_by_the_mark` and, for a save beside an open look,
  `save_replaces_the_file_while_a_look_has_it_open`: on Linux in run 116, on Windows 11 in one local full run at
  ff9f3a9c (2026-12-27) and again in local runs on Windows, 2026-12-28, at 10858a52 and 37a291e2.
- **The ten seconds** (`MarkLook.LIMIT_NANOS`) bound how long an answer is accepted, not how long the system may hang.
  An opening or a read that hangs keeps its thread, one of two for all players (`LookThreads`), until the system lets
  go; until then every later look of that login finds nothing, and the pack stays frozen.
- **Its own clock.** The plugin's tick asks each keeper (`FreezeTries`), whatever the companion does: it goes on while
  the companion is dead, put away or unloaded. The first try is at once; after a try ends without its mark the next save
  waits 1, 2, 4 and so on up to 60 seconds.
- **What the owner is told:** "I can't save my pack right now, so I'm standing still until I can." once for each
  uninterrupted standstill; with `players.disable-saving` another line says the server doesn't save its players. A save
  of the game's that fails is told to nobody (P8), and does not freeze: 10.1.
- **A piece with no bytes** (section 3): the last write at a quit or a stop hands out what no record holds, once, and
  keeps back what is not proven (`LeftOutAtTheQuit`). With items in doubt at that last write it hands out nothing:
  LIM-20.

### 10.6 Updating, and going back

Section 7 holds. Going back, or a newer version run and then this one, is not supported; the release note says to empty
the pack first.

### 10.7 Standards alignment

| Element | Standard and term | Disposition | Reason |
|---|---|---|---|
| The write before a move from the cursor | Write-ahead logging | Adapt | It holds the state and what is in flight, not a list of changes: nothing to play back |
| Reading at a join | Snapshot restore, idempotent; atomicity by staging | Adopt | It sets, never adds; `PackStage` stages |
| A throw at a join | Fail closed | Adopt | Nobody comes, and the next join tries again |
| A write that throws | Fail-stop | Adopt | No work on a state that can't be saved |
| A record that can't be read | Dead-letter: set aside, work goes on | Adapt | The owner's ruling (10.1): the companion comes. One key of ours in place of a queue: it holds the latest only (10.3), and nothing reads it |
| The mark | Read-after-write verification | Adopt | The game's save returns nothing |
| The player's file read for the mark | The server's public API | **Deviate** | The API reads no file of a player who is online. [Decision 12](decisions/0012-the-games-player-file-is-read-for-a-mark.md), Confirmed; its check is Tested (10.5); look again with each game version |

### 10.8 Still Hypothesis

| Claim | How to check it |
|---|---|
| On Windows: the mark's two checks (10.5) pass with the switch's own commit. They passed in a local run on Windows, 2026-12-28, at 10858a52 (685 of 689 as expected, one pass) | Tested: they passed again in local full runs on Windows, 2026-12-28, at 7772e7e7 and at 37a291e2, the switch with main joined (one pass each) |
| The writes of a click under way cost nothing a player feels | `record_write_time` with the cursor counted in |
| What a stack too big for a client's reader does (P15) | Not checked |
| The first-written lines are what a player reads well | SES-22 to SES-26 of [the companion body plan](manualTest_companionBody.md), on a build with the staged change they name |

## 11. The switch

**What it is.** One line in the plugin's start (`CompanionPlugin`): the plugin's own demo uses `RecordUse.LIVE`.
Before it the pack was kept in
memory and a shadow only written; since it the record in the owner's player file is the pack.

**State of slice 9:** built, merged in #498 on 2026-12-28 on the owner's yes, and Tested at 37a291e2 that day: GitHub
run [127](https://github.com/Tal-Kiraifayi/Project-Hallonia/actions/runs/52377913414), five of five
full Paper passes with 696 of 700, and one local full run on Windows with 696 of 700; only the four known gaps failed.
NeoForge in run 127: 82 of 84 in five of five, only its two known gaps failed. Only Markdown was changed after that
commit. The sessions by hand (SES-28 and the others) are not yet played, so #434 stays open for them.
Changed with the line:

- *The lines a player reads.* The line for items in doubt ends "Logging out and back in ends it too, and keeps the pack
  as it was last saved.", or, with a wait for a second login, "...; after a second login, once the server stops waiting
  for you (120 seconds)." (`WorkLines.itemsInDoubt`). A companion that left for its silent AI says "Ranger has left with
  their pack: their AI has not come back. /companion come brings them back. Their job was dropped."
  (`OwnerLine.AI_NOT_BACK`). Confirmed: the owner, 2026-12-28, "Yes, both (Recommended)".
- *The start option* and `stop_kill_check.py`: section 10.2. Its row on another world, which expected the shadow, now
  expects the live record there with the option ignored: what a player's server says.
- LIM-5, LIM-17, LIM-19, LIM-21 and HAL-DEF-21, the loop contract, and the hand-test cases that expected a new companion
  with a kit after a log-out (SES-03, PCK-16, AG-05).

What happens to a pack at the switch, the release note, and what happens if the switch is taken back: section 7. There
is no setting for the way back: it takes a build with `SHADOW` on that line, or an older one.

**What the checks mean now.** No check inside the server starts the plugin's own demo, so none of them sees the line.
The start checks do, from outside.

| Check | With the switch |
|---|---|
| `live_start_option_is_ignored_on_another_world` | Its expectation turned round: `LIVE` in use, not `SHADOW` |
| `demo_start_takes_back_rights_left_from_a_stop` | One demand more: started without the option, as a player's server is, the plugin says `LIVE`, and no answer of the start check's driver is seen within 3 seconds of a line typed for it. Tested, run 127; a demo left on the shadow fails it (Tested, one local run at 2949aa0e). That it fails when a driver does answer is shown by its unit test alone |
| The three stop and kill rows | The same demands; they fail as unproved if the plugin says `SHADOW` |
| Checks that compare the two changed lines: `items_in_doubt_end_the_job_in_hand_refuse_the_next_and_tell_the_owner_once` and the others with `OneMoveChecks.IN_DOUBT_LINE`, `demo_items_in_doubt_last_through_a_quick_second_login_and_end_past_the_wait`, the `put_away_`, `loop_ai_app_` and AI return checks with `PutAwayChecks.LEFT_LINE` | The new words |
| `old_file_left_by_the_shadow_gets_one_kit`, `old_file_of_the_first_shadow_build_gets_one_kit` | The same demands; they are now the update itself |
| `record_off_and_on_again_brings_the_pack_once` | The same; "off" is now only an older build |
| `ShadowRecordChecks.all()` and the two `shadow_demo_` checks | The same demands, but no player has what they check. They go with the shadow (#478) |

The number of checks stays as it was: no row came or went.

**Done.** Each run had five full Paper passes, all as expected: the four known gaps fail, every other check passes.

| What | Shown by | Run |
|---|---|---|
| A job's pick-up and furnace moves, refused, merged and split, each item once | `record_pickup_by_the_worker`, `record_furnace_result_by_the_worker`, `record_furnace_one_back_to_burn`, `record_furnace_rest_comes_back` (#485) | [113](https://github.com/Tal-Kiraifayi/Project-Hallonia/actions/runs/52225706437), 639 of 643 pass |
| A death ends the ask to be replaced: before, the healthy companion would have been replaced and its job dropped | `frozen_companion_that_asked_to_be_replaced_and_died_is_not_replaced` (#486) | [114](https://github.com/Tal-Kiraifayi/Project-Hallonia/actions/runs/52228287306), 642 of 646 |
| A record asked to write for another login writes nothing | `record_of_a_wrong_login_is_skipped` (#486) | 114 |
| An idle look at a pack near the bound writes nothing; the slowest took 1.7 ms, about 220 kB allocated a look, with no limit set (#478; why it is so large is open, Hypothesis: `CompanionPack.isMarker` reads the item meta of every filled slot that has any) | `record_idle_look_near_the_bound_time_and_bytes` (#486) | 114 |
| Players' files from before the record, of an older game version, of a newer format | The seven `old_file_` checks (#487) | [115](https://github.com/Tal-Kiraifayi/Project-Hallonia/actions/runs/52230425278), 651 of 655 |
| The record off and on again | `record_off_and_on_again_brings_the_pack_once` (#487) | 115 |
| The off-hand key is refused while items are in doubt | `record_move_with_items_in_doubt_is_in_the_file_when_the_packet_is_done` (#488) | 115 |
| A stack no record can hold, while items are in doubt: a warning, a log line and LIM-20 | `left_out_piece_with_items_in_doubt_is_lost_at_a_quit_and_said_so` (#489) | 116, 652 of 656 |
| The record's rules over the live record: clicks, keys, drags, a quit, a leave, a change of world | The 32 `live_` checks, 31 in `ShadowRecordChecks` and the health twin in `BodyCountChecks` (#490) | [119](https://github.com/Tal-Kiraifayi/Project-Hallonia/actions/runs/52243208553), 684 of 688 |
| A refusal lifted by another plugin after ours at `HIGHEST` is given again, on a shut pack, one handed over and another player's | The three checks of #473 and their live twins (#492) | [120](https://github.com/Tal-Kiraifayi/Project-Hallonia/actions/runs/52245923016), 685 of 689 |
| One item that can't be read is kept, and the owner and the log are told | `join_an_unreadable_item_is_kept_and_told` (#491) | 120 |
| The meal check that failed in run 111, a fault of the check | HAL-CHK-27 (#483) | [112](https://github.com/Tal-Kiraifayi/Project-Hallonia/actions/runs/52222107921), 635 of 639 |
| The batch of a hand-over on the request screen, refused, merged and split | `request_screen_hand_over_refused_is_whole_in_the_live_record` and its two kin, floors 153 to 155 (#493) | [122](https://github.com/Tal-Kiraifayi/Project-Hallonia/actions/runs/52330408864), 688 of 692 |

**Open.**

| What | State |
|---|---|
| The checks whose companions throw, over the live record | `PutAwayChecks`, `SessionTroubleChecks` and `BackWhenAiTalksChecks` give their own maker, which the live record reads through `StoredPackMaker` like play's: built in #496 (Tested: one local run on Windows, 2026-12-28, at 6de8d39c, 692 of 696, only the known gaps failed). The checks that take the default demo have it on the live record in #495 (Tested: GitHub run 123 on 64d85c06, and one local run on Windows there, 2026-12-28, 689 of 693, only the known gaps failed) |
| `join_after_a_heavy_box_was_refused`, `piece_without_bytes_goes_to_its_owner`, `two_equal_pieces_without_bytes`, `join_after_a_write_that_threw_on_the_old_file` | Named in the design, not built under these names. `LeftOutPieceChecks` holds the hand-over to the owner, `write_that_threw_is_lifted_by_the_mark` the tries after a save that failed |
| The mark's two checks on Windows with today's code (10.8) | Passed in local runs on Windows, 2026-12-28, at 10858a52, and at the switch, 7772e7e7 and 37a291e2 (one pass each); GitHub's machines are Linux |
| `/companion kit` asks no door; the pack is written, with a warning | Open, low |
| #478: the shadow still makes a new copy of the record to compare at every look | Goes with the shadow, after the switch |

Issues #442 and #458 did not block the switch; #456, a check flake, can spoil five of five.

**A trial over the live record** ([run 117](https://github.com/Tal-Kiraifayi/Project-Hallonia/actions/runs/52235587272)
on commit 76e5ba9d, never to be merged): the checks' default demo set to `LIVE`. These are a trial's results, not
evidence for main. 618 of 656 checks pass, the same in five of five Paper passes. Of the other 38, 33 are the entries of
`ShadowRecordChecks.all()`, which can't run there because they reach into the shadow, and 4 are the known gaps. One
differs by design: `demo_join_after_a_hurt_body_went_has_full_health` expects full health, and with the record a new
companion comes with the health it left with. Its expectation changed with the checks' default (#495), not with the
switch's line.

**The owner has decided,** on buttons, 2026-12-28 (Confirmed):

| What | Answer |
|---|---|
| Another plugin changes a click, then a save and a crash: an item can be lost or doubled. No check can show it | "Yes, known limit (Recommended)": [LIM-17](known-issues.md) |
| An oversized hot-bar stack (only a command or another plugin makes one) is refused with a line, and nothing moves | "Yes, refuse (Recommended)": section 3 |
| A server killed between two saves: an item that moved between the pack and the world is there twice or gone | "Yes, like the game (Recommended)": [LIM-19](known-issues.md) |
| One player's older file put back by itself | "Yes, like the game (Recommended)": [LIM-21](known-issues.md) |
| The two lines that said the pack is lost | "Yes, both (Recommended)": the words above |
| The new lines `WorkLines.packNotSaved`, `WorkLines.cannotSave` and `JoinLines.cannotReadSomeOfWhatTheyCarry` | "Yes, keep them (Recommended)": word for word as they are |
| The pack is kept in the player's save file, at most 1 MiB for each pack (1,048,576 bytes for the whole record, half of what a client's reader allows, P15); a heavier stack is refused with "... is too heavy to keep safely in the pack, so it is not taken in." and stays where it was (section 5) | "Yes, keep it (Recommended)" |
| The last lines: `JoinLines.cannotReadWhatTheyCarry` (with the cause of a newer version) and `asAtTheLastSave`, `WorkLines.playersNotSaved` and `cannotSaveOrHandBack` (LIM-20) | "Yes, keep them (Recommended)": word for word as they are |
| [Decision 12](decisions/0012-the-games-player-file-is-read-for-a-mark.md): the game's player file is read, never written, to look for the mark (10.5). Asked: if saving goes wrong the companion stops moving items until the save is proven; the plugin proves it by reading the player's save file; plugins normally don't touch that file; if a Minecraft update changes the file, the companion stays stopped until the log-out | "Yes, read it (Recommended)" |

**The owner still decides:** none of the words is left. Decision 12 is Confirmed (above), and the switch is merged
(#498, 2026-12-28, on the owner's yes).

Confirmed by the owner on 2026-12-28, on a button ("Yes, keep them (Recommended)"): the other cause's words of
`JoinLines.cannotReadWhatTheyCarry` ("it is not in a form this version of the server knows"), and the other lines of
`PackDoor`: "... still keeps things this server can't read, so there is no room for this.", "... cannot be saved, so it
is not taken in." and "...'s pack can't be saved right now, so nothing is taken in."

**The order.**

1. The live twins: done (#490), and the batch of a hand-over on the request screen (#493). The checks' default demo is
   over the live record in #495 (Tested, GitHub run 123). The three classes that give their own maker (`PutAwayChecks`,
   `SessionTroubleChecks`, `BackWhenAiTalksChecks`) are over it in #496 (Tested: one local run on Windows at 6de8d39c;
   merged).
2. The owner's answers: given on 2026-12-28 to the rows under "has decided", decision 12 among them.
3. The switch's run and one full run on Windows, on its own commit: done at 37a291e2, 2026-12-28, and they show all of
   the list below. Merged in #498 on 2026-12-28, on the owner's yes.
4. Before a server is updated to it, the operator's five steps of [section 7](#7-updating-and-going-back) in their
   order, the pause of redeploys first: what the companions of players who are online carry at that stop is lost.
5. SES-16, SES-22, SES-27 and SES-28 (the update itself) played. SES-28 needs an account whose companion has never been
   on the live record in that copy of the world.
6. After that, the shadow taken out, which closes #478.

**The switch's run must show,** and did (Tested: 1 and 2 in run 127 and the local run at 37a291e2; 3 in one local run on
Windows at 2949aa0e, that commit with `SHADOW` planted and not pushed: 691 of 700, and besides the known gaps exactly
these five rows failed):

1. Five full Paper passes, only the known gaps failing. The checks of old files and of off and on again are among them.
2. The plugin's own start line saying `in use: LIVE`: in the start check's world with the option and without it, and in
   another world. The stop and kill rows and both demo start rows pass.
3. A planted `SHADOW` in `SpikePlugin` caught there, in that start line: all four rows of the stop and kill check fail,
   and `demo_start_takes_back_rights_left_from_a_stop`, the only one that gets that far without the option.
   The `join_*` checks do not catch it: they set `LIVE` themselves.
