# The stored record: a companion's pack in its owner's saved data (slice 2)

- **Status:** Proposed, ready to build; the owner's answers in sections 1 and 3 are Confirmed. For bug
  [#434](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/434) (LIM-5). A page of [the persistence
  design](companion-persistence-design.md). No product code; nothing was run.
- **Read at:** our code at `5b9a205e` (pull request #424, slice 1a as built) and `a0a193ed` (slice 1c, not merged);
  Paper 26.3 build 273, source commit `f9a98983`, its patches and the classes in its jar. Facts P1 to P12 are in
  section 8. "Verified" there means read, not run.
- **Paper only.** The mod: section 9.

## 1. What a player gets

A companion comes back as it went: the same pack, worn and held things, health and hunger, after a log-out, a server
stop or a crash. The kit is given once. The owner, 2026-12-26, on cards:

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
| `beside` | Items that are the companion's and in no slot | Slice 1a's `Meal.keptForThePack`, and the piece in its hand while a meal is under way (`Meal.food`, taken out of the pack as it begins) |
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
session the record has it.

**Once a tick.** `DemoMode.tick`, after the session's tick, compares every companion whose owner is online with what
was last written, and writes if something differs; one leaving or put away too. No part of our code has to remember to
write: a pick-up, a craft, a meal, a replacement, `/companion fresh` are all seen by the comparison. Only a slot that
changed is turned into bytes again. The write goes to the seat's present login, never to a player object kept from
before.

**Why that is enough for the game's own saves.** In a tick the server handles packets (clicks), then runs the
scheduler (the tidying a click queued, then our tick), then the levels, then saves players (P1). So a save the game
makes by itself finds the inventory and the record of one moment.

**Write at once** where no tick of ours follows before a save:

| Moment | What |
|---|---|
| The owner's quit, both kinds | Our quit handler, before the player's last save (P2): tidy now, raise the pack's number so that a queued tidying does nothing, end the meal (`Meal.interrupt`; what finds no room goes to `keptForThePack`), write. Only then `session.left` or `leftForSecondLogin`: their pause and removal find no meal to drop |
| The plugin's stop | The same for every companion, with the screens closed first, before `session.stopping()`. Plugins stop before players are saved (P3), and no quit reaches us then |
| A leave by itself | Write at the end of `startsToLeave` and of each `putAway` try: both can give the owner an item, and the AI loop's own task can run after our tick |
| A tidying, and any later call of ours outside the tick that gives the owner an item | Write at its end; a tidying queued during our tick runs after it |

**A save in the middle of a tick** (a typed `/save-all`, another plugin's `Player.saveData`) can fall between a click
and its tidying. For that the click handler of the pack screen writes at its end, before the game moves anything, the
pack as it is **without the pack slot that was clicked**. A drag, and a click in the owner's own inventory, bring items
into the pack or gather them on the cursor, which is in no file, so there the pack is written whole. Our own moves in
that handler (a click on a marker, a shift-click that puts something on) only bring in. So whatever the click then
does, the item is never in both. If that save is the last one before the process dies, what the click moved can be
missing.

**This replaces the "whole moves by our own code"** of this page's first version. The game goes on moving the items;
no click rule is written a second time.

### The two questions this page left open

1. **A stack picked up from the pack and put down in it again. Settled: the proof's wording gives; no further write.**
   The tidying and our tick run after the put-down and before the game's next save of that player (P1), so no save of
   the game's own can see the gap. Rejected: writing the put-down ahead of the move, which needs the game's placing
   rules copied for each kind of click and drag. The sentence that holds is in section 6.
2. **A server that saves no players, and a second login. Settled: the player's file has the word, always, and there is
   no special case.** Such a server still reads the file at a login (P4), so the inventory goes back to the file's
   moment; a pack kept from memory would double all its owner had put in since. At every second login the record in
   the new login is compared with what was last written, by content, so no revision number is needed:
   - *the same:* memory goes on, nothing is touched;
   - *different:* pack, `beside` and hunger are replaced from the record, and the owner and the log are told. A
     standing body keeps its own health, which is no item;
   - *none:* as for a first companion: kit and rations in place of the old pack. The inventory beside it is as old;
   - *it cannot be read:* the companion ends as at a log-out, nothing is written (section 5).

   A save that failed is the same case. **The owner's ruling, Confirmed, 2026-12-26,** on a card that asked what
   happens to the pack then: "Goes back too (Recommended)": "Pack and inventory always come from the same moment, so
   nothing is doubled and nothing vanishes between them. This only applies when a save failed; a normal second login
   still keeps the companion and its pack as you ruled on December 17."

**Put away.** `/companion come` reads nothing: memory has the word. After a log-out while it was put away, the next
join brings the companion beside its owner like any other, no longer put away, with what it had.

## 4. The cursor, the request slots and the way out

- An item on the cursor or in the request screen's slots is in no file (P5): gone if the process dies then, as the
  owner chose.
- **A log-out with a stack in hand,** or with items in the request slots: the game drops them at the player's feet
  (P2), as for a chest and a villager. Left so: ours to change only at the cost of a second rule for the same hand.
- **A stop:** our stop closes the screens while the player is still connected, so the game puts both back in the
  inventory.
- **Death of the owner, the End, another world:** the player object stays the same and its container is not cleared
  (P6). Nothing to do.
- **Death of the companion** drops nothing of what it wears (P7). The pack stays, as today.

## 5. Size, and what cannot be read

A stored byte array of 16 MiB makes the player's file unreadable; the game then tries the file before it, and if that
is no better the player starts new (P8). The whole player is at stake, not the pack.

- **The bound:** all bytes of the record together at most 1,048,576 (Proposed).
- **Over it, or an item that cannot be turned into bytes:** in our tick the heaviest stack leaves the pack for the
  owner by the way slice 1a has (`GiveToOwner`: inventory, else at their feet), the owner is told, and so on until it
  fits. If nobody takes it, it stays in the pack and the record is written without it: a crash can lose it, nothing
  doubles it. In a click handler it is only left out. One rule for clicks, pick-ups and work; no measuring ahead of a
  move.
- **One item cannot be read** (its data pack is gone): the rest loads, its bytes go to `unread` and are written back
  as they were at every write, and count for the bound. Each join tries again; once read it goes to its slot, or to
  `beside` if that is taken. The owner and the log are told at the join.
- **The record as a whole cannot be read** (a newer `format`, or not our shape): no companion is made, nothing is
  written, the owner and the log are told. `CompanionMaker.make` throws and the session's containment of a join does
  the rest. `/companion fresh` makes none either: with no companion it answers the help text (slice 1c).

## 6. Proof

**The sentence to prove.** In what a save writes, inventory and record together, an item is never twice. At every save
the game makes by itself it is there once, unless it is on the cursor or in the request slots. At a save made in the
middle of a tick it can also be missing if a click moved it in that tick.

**A real player with no person.** The stand-in player has no file and no moves of the game's own. The server's jar
holds the game's own way to make one: `GameTestHelper.makeMockServerPlayerInLevel` puts a real `ServerPlayer` on an
in-memory connection through `PlayerList.placeNewPlayer` (P9). It has a real inventory, container, file, join, quit
and clicks. The checks reach it by reflection, which the check sources may use (`spikes/paper_internals.py` counts
only the plugin and the core), so the build keeps compiling against the API alone. That it runs on Paper outside the
game's test server is a **Hypothesis**: step 1 settles it. If it fails: a client with no screen, not looked into.

### The steps, one pull request each

Every check of steps 3 to 5 needs the real player, but `record_write_time`; those of step 2 need only a server. Steps
1 and 2 can start now and in parallel. Step 3 needs 1a, 1 and 2 merged; step 4 needs 1b, 1c and 3; steps 5 and 6 need
step 4.

**Step 1. A real player for the checks.** Check sources only (`RealPlayer`, `RealPlayerChecks`), the README, the
totals. A player notices nothing. Clicks are sent from another thread, so that the server handles them where it
handles a client's.

- `real_player_file_holds_container_and_inventory`: both set, saved, read back by a second player of the same id.
  Fails if they are not in one file (P10).
- `real_player_quit_handler_writes_into_the_last_save`: a value written in the quit handler is in the file. Fails on
  P2.
- `real_player_click_is_tidied_before_the_game_saves`: players saved every tick; a task queued in the click's handler
  has run before the file is next written. Fails on P1; then question 1 of section 3 is open again.
- `real_player_cursor_and_trade_slots_are_in_no_file`, and at the quit both lie on the ground once. Fails on P5, P2.
- `real_player_container_outlives_death_and_the_end`, with keepInventory on and off. Fails on P6.
- `real_player_second_login_kicks_quits_and_saves_first`: kick cause, quit, save, then the second player reads that
  file. Fails on that half of P11. That the new login waits is not shown: the mock player skips the login; person case
  3 shows it.

**Step 2. The record's form.** Core: `CompanionRecord` (the table of section 2 over plain bytes), what changed, the
bound, `unread`; Paper: `ItemBytes`, `PlayerRecord` (reads and writes the container). Nobody calls it. A player
notices nothing.

- Unit tests: only a changed slot is encoded again; the heaviest goes first until it fits; unread bytes come out as
  they went in; an unknown key survives a write; missing, empty and unreadable are three answers.
- `record_items_go_round`: named, worn down, enchanted, a full box, a stew, one in each worn slot. Fails on any item
  not equal.
- `record_newer_item_is_kept_as_bytes`: bytes with a raised data version. Fails on a lost item or a lost pack.

**Step 3. The record is written; nobody reads it.** `DemoMode` (tick, quit, stop), `DemoCompanion`, `Meal`,
`CompanionPack`, `PackScreens`, `BodyPresence` and `KeptHealth` (health read, not used up). Written under a trial key,
`hallonia:companion_trial`, for the reason in section 7. A player notices one thing: a stack too heavy for the bound
comes back.

- `record_after_each_click`: shift-click, number key and off-hand key both ways, pick up and put down in the pack and
  in the inventory, a drag over both, a double-click, the request hand-over; at the next save by the game, the
  sentence above holds. Fails on a write that misses one.
- `record_saved_in_the_middle_of_a_click`: the same moves, and our own two (a marker, a shift-click that puts on),
  with `saveData` between the move and the tidying. Fails on an item twice.
- `record_follows_work_and_meals`: a pick-up, a craft, a furnace loaded, a meal under way, a piece kept for the pack:
  each once. Fails on a `beside` left out.
- `record_at_a_quit_with_the_window_open`: a piece in the wrong slot, a queued tidying, a meal, a full pack; for both
  kinds of quit. Fails on an item in neither or in both, and on a tidying that runs after the quit.
- `record_while_leaving_and_put_away`: a full pack, a meal, a body that will not go at first. Fails on a record from
  before the leave.
- `record_over_the_bound_gives_back`: a box of written books by click and by pick-up. Fails on a file over the bound,
  on a stack in neither.
- `record_write_time`: a full pack, one slot changed. It only reports the time; a limit is set from what it shows.

**Step 4. The record is read at a join: the fix.** `CompanionMaker.make` reads it before it gives a kit; the key
becomes `hallonia:companion`. With no real record a trial one is taken in its place, with no kit, and then removed;
beside a real one it is only removed. The warning "if you log out before they are back, what they carry is lost" goes
(`OwnerLine.AI_NOT_BACK`, contract W5, AG-05, slice 1a's page), and LIM-5 is rewritten. A player notices the fix.

- `join_brings_the_companion_as_it_went`: named items by slot, worn row, hurt, hungry; no second kit, no bread. Fails
  on `main`.
- `join_kit_is_given_once`: no record: one kit; only a trial record: its pack, no kit; a pack emptied by its owner:
  none at the next join. Fails on a kit for an empty record.
- `join_after_the_companion_died`, `join_after_it_was_put_away`: the pack whole; full after a death, hurt as it was
  after a leave. Fails on a dead or a healed one.
- `join_with_a_record_it_cannot_read`: nobody made, the bytes unchanged after the quit, the owner told. Fails on a
  write over it.
- `fresh_then_join_keeps_the_pack`. Fails on a kit, or on the old pack beside the new.

**Step 5. A second login reads the record** (question 2 of section 3). The session tells a companion that its owner
has a new login (`CompanionSession.keep`). Until this step memory goes on, as today. A player notices nothing, unless
a save failed.

- `second_login_file_has_the_word`: the file of the quit, an older one, none, a broken one. Fails on an item twice,
  and on a healthy case that touches the pack or the paused job.

**Step 6. A stop and a kill.** A start check beside `demo_start_check.py`, its own servers, ended by their handle. A
real player joins, items are put in the pack, then (a) `stop`, (b) the process is killed after a save, (c) killed
after a change that no save has seen. The next start: the same id joins and says what it has. Fails on a pack that is
not of the same moment as the inventory. With it the manual cases below. #434 stays open until a person has seen them.

### What still needs a person: 8 minutes (estimate)

What a client draws, and one real second login. On one build, after step 6; the first two are new cases of [the
companion body plan](manualTest_companionBody.md), beside SES-16:

1. Put five things in the pack and a helmet on, get it hurt, log out, join: 3 minutes.
2. The same after a stop and a start that a session makes: 2 minutes.
3. A second login of the same account from another launcher (with SES-16, which is waiting for it anyway): 3 minutes.

## 7. The first update, and the way back

- **The update itself.** A version from before step 3 stores nothing, so what companions carry at the stop for that
  update is lost one last time; nothing in the new version can prevent it. The release note says: take out what you
  want to keep. Each owner then has no record and gets one kit at the next join, as at every join until now, and never
  again. Going from step 3 to step 4 loses nothing. `/companion kit`, an operator's command (#436), still gives one.
- **Back to a version before step 3.** The server keeps the container unread in the player's file (P10). Companions
  are as before the fix: new at each join. When the new version returns, the pack is there as it was when the new one
  was taken out; nothing in it could be touched meanwhile, so nothing is doubled.
- **Back to a build of step 3 alone.** It would write each new companion's pack over the real record. So step 3 has
  its own key, and beside a real record the trial one never counts.
- **A record in a newer format.** `format` goes up only if an older reader would do harm; a new key alone does not
  raise it, and a writer leaves keys it does not know as they are. A higher format is refused (section 5): no
  companion until the newer version is back, nothing lost.
- **An older game version.** Paper itself does not support it, and refuses the items (P12): each goes to `unread`.
- **A backup of the world put back** brings inventory and pack of one moment: they are one file.
- **Hallonia taken out for good:** owners empty the packs first; after that only a tool that edits player files
  reaches them.
- **Plugins that swap inventories** by world or server do not swap the record unless they carry the container along.
  For the operator's page.

## 8. Platform facts

All read at build 273. None has been run by us; step 1 runs P1, P2, P5, P6, P10 and P11, step 6 runs P3.

| Fact | Where read | Label |
|---|---|---|
| P1. A tick: packets, the scheduler, the levels, then players are saved. A task queued by a click runs in the next scheduler round, before a repeating task due then | `MinecraftServer` `runAllTasksAtTickStart`, `tickServer`, `tickChildren`; `CraftScheduler` | Verified |
| P2. A quit: the player counts as gone, the screen closes (close event first; then cursor and trade slots are dropped, not given back), the quit event, the save | `ServerGamePacketListenerImpl.removePlayerFromWorld`, `PlayerList.remove`, `AbstractContainerMenu`, `MerchantMenu` | Verified |
| P3. A stop, and a crash by an exception in the main loop: plugins are disabled, then all players saved | `MinecraftServer` `runServer`, `stopServer` | Verified |
| P4. `players.disable-saving` stops the writing only; a login still reads the file | `PlayerDataStorage` `save`, `load` | Verified |
| P5. The player's file holds inventory, ender chest and worn things, not the cursor or a trade slot | `Player.addAdditionalSaveData` | Verified |
| P6. A respawn and a return from the End reuse the player object; nothing there clears the container | `PlayerList.respawn`, `ServerPlayer.reset` | Verified |
| P7. A mannequin's death drops no equipment, and its loot table is empty | `LivingEntity.dropEquipment` (empty, not overridden), `mannequin.json` | Verified; a data pack or a plugin can add drops |
| P8. A byte array of 16,777,216 bytes or more is refused on reading; the file is backed up, `.dat_old` is tried, else the player is new. A file is written beside the old one, forced to disk, then swapped | `ByteArrayTag`, `PlayerDataStorage`, `NbtIo` | Verified |
| P9. The game's own mock player, and that it works on Paper in our checks | `GameTestHelper` | It exists: Verified. It works: Hypothesis, step 1 |
| P10. The container is written by the same call and into the same file as the inventory (`BukkitValues`); keys nobody knows are kept | `Entity.saveWithoutId`, `CraftEntity`, `CraftPersistentDataContainer` | Verified |
| P11. A second login: kick event with its cause, then the quit; the new login waits until the old one is out of the world and reads the file after that | `ServerCommonPacketListenerImpl`, `ServerLoginPacketListenerImpl`, `PrepareSpawnTask` | Verified |
| P12. An item's bytes carry the data version: older ones are upgraded, newer ones refused with an exception | `PaperServerInternalAPIBridge.deserializeItem`, `MCUtil` | Verified |

**After a killed process** the player's file is the last one written, at most 6000 ticks old by default
(`ticks-per.autosave`). Chunks are saved at other moments, so an item that moved between the pack and the world (a
pick-up, a furnace) can be in both or in neither, as for a player's own inventory.

**Hypotheses left:** P9; the time of a write (step 3 measures it); that an item inside a box is refused as loudly as
one in a slot when only it cannot be read. P9 changes how this is proven, not the design. A failed P1 would reopen
question 1.

## 9. Standards, and the mod

| Element | Standard | Disposition |
|---|---|---|
| Where the pack is kept | The game's own ender chest: in the player's file | Adopt |
| An item as bytes, and its upgrade | Paper's `ItemStack.serializeAsBytes` | Adopt |
| Reading a record | Tolerant reader with a format number (Fowler) | Adopt |
| Writing it | Compare and write once a tick, in place of a write in each worker | Adapt: a dirty flag would have to be set in every worker, and a forgotten one doubles items |
| A player in the checks | The game's own test helper | Adapt: reached by reflection, outside its test server |

**The mod:** Not built. When the pack is in the core (TD-29): a player attachment with a serializer and `copyOnDeath`,
and our own upgrade of the items, since NeoForge runs no data fixers on a mod's data (S6, S8 of the first page). The
core part of step 2 is shared.
