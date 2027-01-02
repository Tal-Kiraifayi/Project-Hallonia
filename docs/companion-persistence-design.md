# What a companion keeps when it goes away, and how it comes back

- **Status:** Proposed, but for the owner's answers in section 8, which are Confirmed. A design page with
  evidence; no product code. Nothing here was run. Two more pages: [slice 1a](companion-persistence-slice-1a.md)
  and [the stored record](companion-persistence-stored-record.md).
- **Answers:** issue [#426](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/426). Known today as LIM-5
  ([known issues](known-issues.md)); the exception is #270 (a second login); HAL-DEF-16 gave the rule that a recovery
  must not lose what a companion holds.
- **Since the switch of #434** (merged in #498, 2026-12-28) slice 2 is in use on Paper: a log-out and a stop no
  longer lose the pack, health and hunger, and after a crash they are as at the last save that worked. Sections 1
  and 4 to 6 describe the time before it; what holds now is the stored record's page.
- **Read at:** `ed66bb4a` (main), and the leave after the AI app was closed on `c53bb998` (pull request #424, a
  draft). Facts about our code are Verified by reading. Paper classes are in
  `spikes/body-paper/src/main/java/dev/hallonia/spike/paper/`, the mod's in
  `spikes/body-neoforge/src/main/java/dev/hallonia/spike/`, the core's in
  `core/src/main/java/dev/hallonia/spike/core/`.
- **Outside sources** are in section 9, each Verified (the source was read on 2026-12-26) or Hypothesis. What slice 2
  needs of Paper was read again at 26.3 build 273: facts P1 to P15 of the stored record's page, section 8.

## 1. Every way a companion goes away today (question 1)

Everything a companion has is in one object in memory (`DemoCompanion`); the session holds it by its owner's id
(`CompanionSession.java:76`). When that object goes, all of it goes. "Marked points": no such thing was found by
that name (searched `mark`, `waypoint` in the code and the documents); the nearest are the bed's mark and the kept
place, so those are the last two columns.

**Paper.** Letters point to the list below the table.

| Way | Pack | Health | Hunger | Work in hand, backlog | Bed | Kept place |
|---|---|---|---|---|---|---|
| Owner logs out [a] | Lost; a new kit [k] | Lost | Lost | Forgotten [w] | Given back | 30 min, memory [p] |
| Second login [s] | Kept up to 120 s, then as a log-out | Kept | Kept | Paused, kept [u] | Woken | Not touched |
| AI app closed (#424) [l] | Lost, owner still online | Lost | Lost | Forgotten | Given back | Kept [c] |
| `/companion fresh` [f] | Kept (1c); no new kit | Full | New | Forgotten | Given back | Not touched |
| New body after trouble [r] | Kept | Kept | Kept | Paused, kept | Woken | Same place |
| New companion after trouble [x] | Handed over | Kept | Kept | Forgotten, owner told | Woken | Same place |
| Death [d] | Kept | Full on return | Full, 5 saturation [h] | Kept since 2027-01-01 (not run yet), gone on with after the return | Given back | Returns at home |
| Server stop, plugin reload [t] | Lost | Lost | Lost | Forgotten | Given back, saved [o] | Forgotten |
| Server crash [n] | Lost | Lost | Lost | Lost | Mark undone later [m] | Forgotten |
| Owner changes world [g] | Kept | Kept [v] | Kept | Paused, kept | Woken | Waits where it stood |

After a loss, the next join makes a new companion: full health, new hunger, a new kit.

- [a] `DemoMode.java:403-413` calls `CompanionSession.java:183-185`; `leave` 226-235; `takeOut` 389-404;
  `DemoCompanion.java:464-473` (`remove`). `remove` does not end a meal: the piece in the hand, taken out of the
  pack as the meal began (`Meal.java:119-124`), goes with the body. It keeps no health either
  (`BodyPresence.java:221-226`); the next body starts full (458-463).
- [k] The kit and rations are given in the constructor, `DemoCompanion.java:167-170`, on every join (and, before
  slice 1c, every `fresh`); `CompanionPack.java:176-190`.
- [w] `Workload.java:436` (`forgetAll`), called first in `remove`, `DemoCompanion.java:467`. [p]
  `CompanionSession.java:80` and 233; the rule is `JoinRule.java:10-33`.
- [s] `DemoMode.java:395-400` and 408-409; `CompanionSession.java:200-215`; the limit at a tick, 246-251; the
  re-bind, 123-130.
- [u] `DemoCompanion.java:483-493` (`pause`): the meal's food goes back into the pack, the errand is paused.
- [l] On `c53bb998`: `DemoMode.java:396` (`leaveFor`) closes the screens, then takes the owner's ordinary leave.
- [c] No command brings it back: with no companion every word answers the help text, `CompanionCommand.java:98-101`.
  Only the next login makes one, a new one with a new kit, at the kept place if that is still good.
- [f] `DemoMode.java:387-389`; `CompanionSession.java:159-173`. Since slice 1c the pack goes along (section 7).
- [r] `BodyPresence.java:242` (`remakeInPlace`); the companion object stays, so all it has stays.
- [x] `CompanionSession.java:289-312`; `CompanionReplacement.java:34-45`; `DemoCompanion.java:185` and 198-206. This
  is the one path today that moves a pack. Nothing is dropped: if a slot is not surely in the new pack, the new
  companion has the old one's pack itself (TD-40). Its rule is the one to keep: nothing lost, nothing doubled, the
  owner told.
- [d] `DemoCompanion.java:724-734` (`lettingGo`) leaves the pack as it is, but for a meal's piece, which it puts
  back (731). That the dead body drops nothing of what
  it wears is read for the mod (`IronKit.java:114-115`) and Tested on it (`pack_kept_over_its_death`, GitHub run 53094152712: no item lying in the arena), and a Hypothesis on Paper; if it did, the next body,
  dressed from the pack, would wear the same items a second time.
- [h] `Respawn.java:147-151`; full health, `KeptHealth.java:7-8`. [v] `KeptHealth.java:10-28`.
- [t] The plugin's stop, `SpikePlugin.java:132-136` (headless source set), `DemoMode.java:363-371`,
  `CompanionSession.java:319-324`. A reload is a stop and a start. [o] The worlds are saved after it, 138-139.
- [n] Nothing runs. The body is never written to a save (`CompanionBody.java:34`); one found saved is removed
  (`SavedBodies.java:54-65`).
- [m] The bed's mark is in its chunk's saved data (`WorldBeds.java:25-29`) and is undone at the next start or as
  its area loads.
- [g] No handler for a change of world. The body stands (`FollowSteering.java:117`) or goes with its area
  (`BodyPresence.java:369-385`, `DemoCompanion.java:706-723`); `/companion come` fetches it.
- Screens: a click on a pack screen is the owner's only (`PackScreens.java:28-41`); a replacement and the leave
  of #424 close the pack and request screens first (`DemoMode.java:172-186`, `RequestScreens.java:88`).

**NeoForge.** The mod's companion has no pack, hunger, work or bed (`DemoEvents.java:39-41` and 51-52). Each new
body is given the six kit items again (`IronKit.java:109-110` and 143-147); nobody can take them off it, so nothing
is lost or doubled yet. That changes the day the pack moves into the core (TD-29).

| Way | What happens | `DemoEvents.java` |
|---|---|---|
| Owner logs out | Body out; place kept 30 min; next join a new body, full health, the kit | 72-79 |
| Second login | Body and health kept up to 120 s | 27-36 |
| AI app closed, `/companion fresh` | Not built: no AI loop; its only command code refuses a summon | 15 |
| New body or new companion after trouble | Same place, facing and health; the kit again | 43-54 |
| Death | Stays gone until the owner leaves and joins again | 59-64 |
| Server stop | Every body out, nothing written | 95-97 |
| Server crash | The body is saved with its chunk and refused at the next start | 21-23 |
| Owner changes world | As on Paper: the core's `BodyPresence` (`SessionCompanion.java:29`) | - |

## 2. What to keep, and for how long (question 2)

| Thing | Keep? | Why |
|---|---|---|
| Pack, worn and held items | Yes, until the owner takes them | The owner's property; the part that can be doubled |
| "The kit was given" | Yes, for good | Or every return is free iron |
| Health, food level, saturation | Yes | Or leaving and coming back is a free heal and a free meal |
| Work in hand and backlog | No; the owner and the AI are told | They point at places and blocks that may have changed |
| Bed | No | It is the world's; the mark is already undone by its own rule |
| Kept place | As today, in memory | Decision 38 stands; not part of this page |

## 3. Where to keep it: four options compared

**A. In memory** (today, and the second-login wait). **B. In the owner's own saved data**: on Paper the player's
persistent data container, on the mod a data attachment on the player; both are written into the player's own
file with their inventory and ender chest (S12). **C. In the world's saved data**: either the body stays in the world
and is saved with its chunk, as a pet is, or one record for the whole world. **D. A file of ours** in the plugin's
folder, written as `KeptIdsFile` writes (a new file, forced to disk, moved over the old one).

- **A crash between two saves.** A: all lost. B: the pack and the owner's inventory go back to the same moment.
  C: the body's chunk and the owner's file are from two moments. D: our file and the owner's file are from two
  moments.
- **A world backup restored beside a newer file.** A: nothing to restore. B: the pack is in the backup, with the
  inventory. C: in the backup, if the whole world is restored. D: our file is not in the world folder (S5), so an
  old world meets a new pack: what the owner had put in is there twice, what they had taken out is nowhere.
- **The owner's data saved at another moment than ours.** A: nothing is saved. B: there is no "ours": one file,
  one moment. C and D: the two differ, so a crash between them doubles or loses whatever moved between owner
  and pack.
- **The plugin removed.** A: lost at the stop. B: the record stays unread in the player's file and is there again
  when the plugin is. C: a body left standing, or a record nobody reads. D: the file stays; nobody reads it.
- **A game version upgrade.** A: nothing kept. B and D: the items are upgraded as we read them (S2); the mod must
  do that itself (S8). C: a saved body is upgraded by the game, a record as B.
- **Size, and what an operator sees.** A: nothing. B: a part of each player's file, which takes nothing in
  beyond 1 MB (the stored record's page) and follows every tool that copies or resets a player. C: a body standing in
  the world. D: one file a player, easy to read and easy to forget in a backup.

What decides it is whom the pack trades with. The owner puts items in and takes them out, by hand or on the
request screen; that is the one move a player can repeat on purpose. Only B has both sides of that move in one
file, written in one step (S3). C and D put the pack in another file than the owner's inventory. The game has the
same answer for the same need: the ender chest is in the player's file (S9).

One file is not one step, though. It holds what is in it at the moment of a save: an item on the cursor or in the
request screen's slots is in neither inventory then, and a stored copy written a tick after a click can be older
than the inventory beside it. So B narrows the windows of section 4; it closes them only with the rules of the
stored record's page, section 3: when the copy is written.

B's other weak sides. The record must stay far below the size at which the server refuses a player's file (S13; the
same page, section 5). And a player's data cannot be written while they are offline (S1); today that costs nothing,
since a companion changes its pack only while its owner is online (it is not ticked during the second-login wait,
`CompanionSession.java:246-251`). A companion that works while its owner is away, a later epic, would need option C's
first form and a new decision.

## 4. Ways items could be doubled or lost (question 3)

The rule under all of them: **one copy has the word.** While a companion is in the session its pack in
memory has the word, and the stored copy follows it before the game next saves the player. When
it is not in the session the stored copy has the word, and a companion is made from it, never beside it.

1. **The kit given again** on a join or `fresh`. Closed: the kit is given only when the owner has no record.
2. **A pack both kept and dropped or handed over.** Closed by "kept" (section 8, question 1): nothing moves.
3. **The owner moves an item and the player is saved before the stored copy follows.** Open by itself: a click is
   reported before the items move (`PackScreens.java:46-70`) and the pack is tidied a tick later (96-105).
   Closed by the order of a tick, and by a write right after the game's move for a save in the middle of one (P1,
   P13). An item on the cursor or in the request slots can still be lost at a crash, never doubled (the stored
   record's page, section 3).
4. **A restored world beside a newer file of ours.** Closed: there is no file of ours.
5. **A click, or a tidying still to run, after the companion left.** The screens are closed first, as #424 does;
   the tidying that a close leaves for the next tick must be run at once and fenced (slice 1a, T1).
6. **A second login.** The new login's record has the word: if it differs from what the quit wrote, a save
   failed, and pack and inventory both go back to the file's moment; the stored record's page, section 3.
7. **The record cannot be read, or grows too large.** The same page, section 5: missing, empty and damaged are
   told apart, and a damaged one is never written over.
8. **The owner dies.** Paper: the player's container outlives death (P6, Verified by reading). Mod: lost unless the
   attachment is marked to be copied on death (S6).
9. **The companion picks up, breaks, crafts or smelts, then a crash.** Open, as for any player: the chunk and the
   player's file are saved at different moments (S4), so an item can be in both or in neither.
10. **A replacement whose new pack does not take an item.** Closed: nothing is dropped beside the owner any more; the
    new companion then has the old one's pack itself (TD-40; its checks have not run yet).
11. **An operator copies, resets or edits a player's file,** or has the saving of players off (S3). The pack
    follows the file, as the ender chest does; a reset player gets a new kit.
12. **Until slice 2: a log-out, a stop or a crash, also while a companion is put away.** A loss, as LIM-5 today.
13. **A companion put away in the middle of a meal.** The piece in its hand goes with the body unless the meal
    is ended first (slice 1a, T1); with a full pack the piece falls at its feet (`Meal.java:241-262`).

Window 9 is the game's own; a player and an operator know it from their own inventory.

## 5. As a player and as a server operator

- **A player** compares with four things. A tamed pet stays in the world and can die while you are away
  (Hypothesis: not read in a source). A chest stays where it is and anyone can open it. An ender chest follows
  you and nobody else can reach it. Your own inventory drops when you die. A companion's pack today is none of
  these: it vanishes. With option B it is the ender chest: yours, safe, wherever you are. A player expects the
  companion to come back as it went: same armour, same wear on the sword, same hunger.
- **An operator** expects four things: a backup of the world folder is a whole backup; removing a plugin leaves no
  bodies and no broken chunks; nothing can be used to make items from nothing; one command shows what a player's
  companion holds. B gives the first three. The fourth is not in the first slices.

## 6. How it comes back, and who for whom (questions 4 and 5)

Silence is not proof: the game cannot tell a closed AI app from one that is thinking, or from a short network
fault. So the leave will sometimes be wrong, and being wrong must cost little and undo itself.

**What a leave by itself costs, said plainly.** With slice 1 the pack, health and hunger are kept while the owner
stays online and the server runs. The job in hand and the waiting jobs are dropped, always. A log-out, a server
stop or a crash while the companion is put away loses the pack, as LIM-5 does today, until slice 2.

**One rule for leaving and returning (it also settles the open race of #424).**

- The server, not the caller, says who comes back. A call of the `stop` tool asks for no return (Proposed). Any message on the AI endpoint is only a reason to look; it
  names nobody (the endpoint has no token in Epic 0, decision record 7). A message asks once, at its arrival, never again as its tool runs (Proposed).
- The session numbers each owner's companion: the number goes up when one is made, replaced or ended, and at
  every putting away. A contact makes a request only if a companion is put away at that moment, and the request
  takes the owner's id and the number as they are then. It is carried out on the server thread, only if that
  pair is still the one put away and the owner is online, and it is used up by the first return. So a contact
  from before a leave, or a request left from an earlier leave, never brings back a later one.
- The loop decides the leave and takes the companion off its list of candidates in one step, under its lock, with
  no game call inside. A wait call that arrives before that step moves the count on and attaches. One that
  arrives after it finds no candidate and counts as contact; it asks for the return only if the companion is
  already put away (the rule above), and while it is still leaving it asks for nothing: the next call does.

The cases:

- **A new login of the owner** (they quit while it was away): the quit ended it (LIM-5). The join makes a new
  one with a new number; an old request matches nothing.
- **A contact from before the leave was decided:** it moved the count on; it asks for nothing later.
- **No companion put away by the loop:** a contact does nothing more than today.
- **Several put away** (one is put away, another owner joins, their companion becomes the one candidate and is
  put away later): a contact brings back none, since it names nobody; each owner's `/companion come` works.
- **`/companion come` in the same tick as a contact:** both run on the server thread; the first returns it, the
  second finds it here.
- **The owner offline:** the quit ended it. A second login: the wait of #270 holds it, still put away; nobody is
  brought back during the wait, and a request made then is dropped. A leave that falls due during the wait is
  put off and looked at again once the owner is back.
- **Server stop:** ended with all others; nothing written (LIM-5).

**What the AI app is told, once:** on its first wait call after the return, one event that says the companion had left
for silence, has returned, and that its job and waiting jobs were dropped; "beside its owner" is said only if a body
stands there, and a dead or held one, or one with no ground, is told as what it is; the snapshot shows the pack,
health and food as they were. The return raises the version before the companion is a candidate again (slice 1a, T2),
so an order decided before the leave is refused as stale by the contract's own rule (section 6 there; that the rule
covers it: Tested by a unit test, see slice 1b in the contract's section 4). Follow or hold stays as it was. The
wording of the event is a Proposed change to the contract.

## 7. Recommendation (Proposed) and the slices

Keep the pack, "the kit was given", health and hunger in the owner's own saved data, with the rules of
[the stored record](companion-persistence-stored-record.md). Before that, keep a companion that leaves by itself
in memory. Slice 1 as first written was too large and unsafe in two places (health, the meal); it is now three:

| Slice | What a player gets | Stored data |
|---|---|---|
| 1a | It leaves with its pack and comes back on `/companion come` as it went (built, done) | None |
| 1b | It also comes back when its AI app talks again (built, done) | None |
| 1c | `/companion fresh` keeps the pack and gives no new kit (built, done; Tested in run 52070658204 at 89ed1018) | None |
| 2 | Pack, health and hunger outlive a log-out, a stop and a crash | The owner's saved data |

1a is the smallest useful step: it ends the loss that holds #424 and needs no identity of an AI app. 1b adds
the rule of section 6. 1c is the replacement's hand-over (`CompanionReplacement`) used for `fresh`.

**Slice 1c, as built** (Paper only; the mod has no `fresh`). The owner's ruling is the page's section 8, question 4.
`fresh` is still an operator's test command. What is kept and what is not, by the state the companion is in:

- *Here, alive, or dead and counting down:* a new companion with the old one's pack, worn and held items, each at its
  slot, and what its meal left beside the pack; full health, hunger new, as before. The ruling, and the hand-over of
  `CompanionReplacement`.
- *Put away (it left by itself):* the same, and the put-away mark ends with the old one (slice 1a, section 4).
- *Leaving, its body not yet out:* refused with the line of one who is leaving; nothing moves (slice 1a, section 1:
  every word answers one line).
- *No companion:* the help text, as for every word (section 1, note [c]); no companion is made, so no kit.

- **Order, so that nothing is lost or doubled whatever throws, by staging.** The new companion is made first, with
  no kit (`MemberMaker.makeFresh`, a throw changes nothing). The old one's body then stops what it does: a meal in its
  hand is settled as at a putting away, so no item is outside the pack. Then the new pack, which nobody can see or reach
  yet, is filled with copies of the old pack's slots (`MemberMaker.stage`, `PackStage`), the old pack only read. The old
  pack has the word until every slot is surely in the new one (a write or a look that threw, or an item not there, is
  not sure); the copies are copies until then, and nothing is dropped. On a no, the new one is thrown away, the old one
  stays with its pack and the owner is told in one line that it did not work (Proposed wording). On a yes the old one
  is removed (a body that will not go stops the fresh: the staged copies are thrown away and the old pack is
  untouched), the new one is put in the session and has the word, and only then is the old pack retired and the meal's
  leftovers moved (`MemberMaker.Staged.handOver`, the answer of `stage`: nothing is retired that was not staged, and a maker that forgot `stage` stops fresh, the old one stays with its pack; a maker that keeps nothing says `nothingToKeep`). What a stopped or refused fresh has already done is what ends before the
  pack is tried: the meal in hand is settled, the jobs are forgotten and the screens are closed.
- **The same hole in the replacement, closed** (known issue TD-40). The hand-over of the pack of a companion replaced
  after its tick kept throwing (`CompanionReplacement`) could not say no: a write that landed and threw, with a look that
  threw, was held and dropped both (doubled); a write that never landed with both drops refused left the item in the
  retired pack (lost). It now uses the same staging. On a no it can't stop as `fresh` does, since the old body is gone
  by then, so the staged copies are thrown away and the new companion has the old one's pack itself, as with items in
  doubt. Nothing is dropped. Two checks stage the double faults (Hypothesis: not run yet).
- **With slice 1b.** `fresh` while put away ends that putting away: a return an AI app's contact asked for just
  before names its number, which the session no longer has, so nobody is brought back and no second body is made.
  The loop is told the old one ended and a new one made, so the new one is here and no `returned` event is told for
  it (Verified by reading; `LoopReturnTest` and `CompanionSessionPortsTest`).
- **Screens and the dead.** Both screens of the old companion, its pack window and the owner's request screen, are
  closed before anything moves (`DemoMode`: `old.closeScreens`); a click on either afterwards moves nothing into the
  old pack. A smelt picked just before `fresh` puts off a callback to the next tick: it belongs to the old pack, whose
  number is raised as it is retired, so it closes nothing of the new stay and shows no furnace. A dead one that is made fresh is replaced at once: the old countdown is not ticked any more, so it brings
  nobody and says nothing. Both are server checks (Hypothesis): `fresh_closes_its_screens_and_nothing_goes_into_the_old_pack`,
  `fresh_while_dead_brings_a_fresh_one_at_once_and_the_old_return_brings_nobody`.
- **A second login** has no `fresh`: an owner whose login is paused is logged out and cannot type it, so there is
  no check for it; the wait of #270 is not touched.
- **Not carried:** health and hunger (a fresh companion starts full and fed, as the table in section 1 always said),
  the order, the errand and the backlog (forgotten, as at a replacement), the skin.
- **The kit** is given once, when a companion is made for a join. `fresh` gives none, whatever the pack holds. The
  command `/companion kit` is for operators only (the owner, 2026-12-26, "Operators only (Recommended)": a test
  command like `fresh` and `mob`); a player has the kit once, with the first companion.

Slice 1b is built on Paper as section 6 gives it (Tested in run 52070658204 at 89ed1018); its rules and its
event are in the loop contract's sections 2 and 4.

Slice 1a is written out to build from on a page of its own: [slice 1a](companion-persistence-slice-1a.md), with
its states, two transitions, files, unit tests and ten server checks.

Slice 2 (bug #434) is cut into five pull requests on [the stored record's page](companion-persistence-stored-record.md),
section 6.

**Left out of all slices:** jobs across any leave; the mod's own pack; work while the owner is offline; an
operator's command to look into a pack; a pack moved between servers; the kept place across a restart.
**Standards:** the player's own data is the game's pattern for the ender chest and the item bytes are Paper's
serialiser (both adopted); `KeptIdsFile`'s pattern is not reused, for the reason in section 3.

## 8. The owner's answers (Confirmed, 2026-12-26) and what is still the owner's

Asked on button cards, each answered as recommended:

1. **The pack when a companion leaves by itself:** "Kept for its return (Recommended)".
2. **How it comes back:** "AI app or command (Recommended)", put to the owner as "It returns beside you when its AI app
   talks again, or when you type /companion come".
3. **After 200 silent seconds:** "Leave, as you ruled (Recommended)". The ruling of 2026-12-25 stands.
4. **`/companion fresh`:** "Keep the pack, no new kit (Recommended)".

A Reading, ours: question 3 was put with the words that leaving loses nothing. That is true of the pack only
once slice 2 is built, and never of the job in hand (section 6).

For slice 2, asked the same day:

5. **How the pack window behaves:** "Like a chest (Recommended)", put to the owner as "You pick items up and put them
   where you like, as you do now. If the server crashes at the moment you're holding a stack, that stack can be gone,
   as with any chest."
6. **Whether #434 is fixed next:** "Yes, next in line (Recommended)".

A Reading, ours: items in the request screen's slots count as held. Nothing is open for slice 2.

Two more points are open, in section 6 of [the stored record's page](companion-persistence-stored-record.md).

## 9. Outside sources

Paper's source is <https://github.com/PaperMC/Paper> (`main`); its pages are under <https://docs.papermc.io/paper/>;
NeoForge's are under <https://docs.neoforged.net/docs/datastorage/>. All Verified unless a line says Hypothesis.

- **S1.** Players, entities, chunks, worlds and items have a persistent data container; an offline player's is
  read-only. Paper's page `dev/pdc/`.
- **S2.** `ItemStack.serializeAsBytes` and `serializeItemsAsBytes` store the game's data version; reading gives items
  "migrated to this version of Minecraft if needed" (`paper-api`, `ItemStack.java`). **S2b.** Bytes written by a
  newer game version are refused (P12).
- **S3.** A player's file is written to a temporary file that replaces the old one, kept as `.dat_old`; nothing is
  written with `players.disableSaving`. `PlayerDataStorage.java.patch`.
- **S4.** Players are saved every `player-auto-save.rate` ticks (default `ticks-per.autosave`, 6000); chunks by
  `auto-save-interval`, a few each tick. Paper's pages `reference/global-configuration/` and
  `reference/world-configuration/`. Hypothesis: so a chunk and a player's file differ in age after a crash.
- **S5, Hypothesis.** A plugin's folder is outside the world folder. Paper's pages do not say it.
- **S6.** NeoForge data attachments sit on entities (players too), chunks and levels, are kept only with a
  serializer, and are "not copied on player death" unless `copyOnDeath` is set. Page `attachments/`.
- **S7.** NeoForge saved data is a file under the world folder's `data`, written only after `setDirty`. Page
  `saveddata/`.
- **S8.** "NeoForge does not support data fixers" (the same page). Hypothesis: so a mod upgrades its own stored
  items.
- **S9.** Ender chest items are in the player's own data; a dropped item is gone after 6000 ticks.
  <https://minecraft.wiki/w/Ender_Chest>, <https://minecraft.wiki/w/Item_(entity)>
- **S10.** The quit event comes before the player's last save ("in case plugins need to modify it"),
  `PlayerList.java.patch`; at a stop the plugins are disabled before the players are saved,
  `MinecraftServer.java.patch` (P2, P3).
- **S12.** Paper writes an entity's container into that entity's own saved data, under `BukkitValues`
  (`CraftEntity.java`, `storeBukkitValues`, called from the entity's save in `Entity.java.patch`); NeoForge writes
  an entity's attachments the same way, under `neoforge:attachments` (its `Entity.java.patch`, branch `1.21.x`,
  and `AttachmentHolder.java`). For a player that is the player's file. The recommendation rests on this row; on
  Paper it is read at 26.3 too (P10), and slice 2's first step runs it.
- **S13.** Paper refuses a byte array of 16,777,216 bytes or more as it reads saved data (`ByteArrayTag.java.patch`:
  `checkArgument(length < 1 << 24)`). The player's file is then set aside, the one before it is tried, and failing
  that the player starts new (P8). Hypothesis: what the mod's game does.
- **S14.** An item on the cursor, or in a trade screen's slots, is not in the player's file (P5); the game puts it
  back into the inventory when the screen closes, at a log-out too, but for one moment in a tick (P2).
