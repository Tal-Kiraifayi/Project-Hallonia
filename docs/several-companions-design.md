# Several companions for one owner

- **Status:** Proposed. Nothing here is built. Epic 4, steps 4.4 to 4.6 of the version 1 plan.
- **Why:** version 1 ends with up to five companions ([requirements](hallonia-refined-requirements.md), M-01, PT-01). The
  code takes one for each owner for granted, in 28 places. Changed now, the play tests need to be done once.
- **Not in these steps:** a second companion in play. The limit stays one, and a player sees no change.
- **Labels:** **Fact** is read in the source named, at `402df4df`; **Estimate** is counted or guessed from sizes;
  **Hypothesis** is not proven. Nothing was run for this page.

## 1. What exists (Fact)

- `CompanionSession` holds the companions in memory, by the owner's id. Paper and the mod both use it.
- The AI loop takes any text as a companion's key (`Loop.java:52`); Paper gives it the owner's id. The decision log has the
  same text, and the Book of Life finds its lines by it (`DiaryReader.java:107`).
- `PlayerRecord` takes its stored key as a parameter (`PlayerRecord.java:44`); the real one is `hallonia:companion`.
- **Ready for several:** beds (`BedMarks.java:33`), guard posts (`GuardPosts.java:26`) and search turns (`WayTurns`) go by
  the companion or its body, and Paper's doors by the body's id (`DemoCompanion.java:366`). The log's files are named by day.

## 2. The 28 places (Fact; the steps are section 4's; a later epic: harmless while the limit is one)

| # | Place | Where | Step |
|---|---|---|---|
| 1 | The session: nine fields by owner (here, told of, last place, waiting, put away, tick guard, bodies not removed, waiting log-in, nobody came) | `CompanionSession.java:102-127` | 1 |
| 2 | The session's notices name the owner only | `SessionListener.java:21-62` | 1 |
| 3 | The maker gets a seat or a log-in, so the record is found by owner | `MemberMaker.java:31, 39`; `LiveRecords.java:50, 55` | 1 |
| 4 | The mod's doors: the companion's id is its owner's id, so two would be taken for one | `SessionCompanion.java:355` | 1 |
| 5 | The session's log lines don't say which companion | `CompanionSession.java:843` | 1 |
| 6 | The AI loop acts on exactly one candidate; with two it refuses or drives none | `Loop.java:694, 708, 906, 998, 1021, 1062, 1292, 1462` | Epic 2 |
| 7 | The roster: every question is asked by owner | `CompanionRoster.java:16-81` | 4 |
| 8 | Seats, and "whose body is this" | `DemoMode.java:146, 725` | 3 |
| 9 | Log-in and log-out handle one companion | `DemoMode.java:129, 561-580, 814-819, 840-852, 954-980`; `records.ends(ownerId)` ends the record of a whole owner | 3 |
| 10 | The tick: records and doors, one for each owner | `DemoMode.java:747-750, 758` | 3 |
| 11 | Dispensed armour and used totems: from body to owner to "the" companion | `DispensedArmour.java:42-52`; `UsedTotems.java:42-56` | 4 |
| 12 | Typed commands | `CompanionCommand.java:225, 285, 316, 329, 388, 453` | 4 |
| 13 | Pack screen: the click finds the owner's one companion, and writes its record | `PackScreens.java:76, 171, 202, 230, 494` | 4 |
| 14 | A move under way and the cursor are kept by owner | `PackRecordEvents.java:71, 107, 118, 128, 306` | 4 |
| 15 | Request screen: its order and its write name the owner. (One open screen for each player is right and stays, `:84`) | `RequestScreens.java:355, 377` | 4 |
| 16 | The AI link: notices by owner; a key is read back as an id | `LoopCompanions.java:72-180`; `PaperLoopGame.java:79, 330, 340` | 4 |
| 17 | The book's reads, by owner | `BookReads.java:43-46` | 4 |
| 18 | The book's copies: pages by owner; the mark on a copy is the owner's id | `LifeBooks.java:52-55, 130, 213`; `LifeBookItem.java:35, 59` | 4 |
| 19 | The log's `companion` field is the owner's id | `PaperLoopGame.java:79` | 4 |
| 20 | Records in memory, and what the last log-out left | `LiveRecords.java:28, 30`; `ShadowRecords.java:22` | 2 |
| 21 | One stored key | `LiveRecord.java:98`; `PlayerRecord.java:36` | 2 |
| 22 | The bound of 1 MiB is for one record; an owner's file would hold five | `RecordBound.java:19` | Before the limit rises |
| 23 | One name for all | `DemoMode.java:109`; `SpikeMod.java:97`; `spikes/companion_name_reads.py` | Epic 6 |
| 24 | One spot beside the owner, where each arrives | `StandingPlace.java:51` | Epic 8 |
| 25 | The mod's doors, by owner | `CompanionDoors.java:42, 74-76` | 5 |
| 26 | The mod's packs, by owner | `CompanionPacks.java:54, 151` | 5 |
| 27 | The mod's stored pack: one attachment on a player | `CompanionPack.java:68`; `PlayerOwner.java:83` | NeoForge release |
| 28 | The mod's commands, log-in and log-out | `CompanionCommands.java:57`; `DemoEvents.java:80, 84-88` | 5 |

**Rightly by owner, and stays:** the player present, operator rights, the note of a second log-in, the owner's own doorways (`OwnerPassages`), what other plugins allow the owner. **Not looked at:** two companions that choose the same tree or furnace.

## 3. The key

**`CompanionKey(owner, number)`:** the owner's id and a whole number from 1. A small record in core.

- **As text,** number 1 is the owner's id alone, exactly as today. Number 2 is `<owner's id>/2`.
- **Why this one:** the first companion's log lines, book, AI key and stored record stay the same, so nothing is
  converted. The number also says which stored record is whose, with no list to keep beside it.
- **No mixing in the log:** a line counts only if its whole `companion` text is equal (`DiaryReader.java:107`, Fact).
- **Not chosen:** a random id (needs a stored list, and a conversion for the first); the name (two may come from one
  profile, P-06, and a name can change); the body's id (each new body has a new one).

## 4. The steps

Each merges alone. The limit is an argument of the session, 1 in both starts; tests and checks may give 2.

1. **Core (4.4).** The key; rows 1 to 5. A further companion comes by a start of its own, refused above the limit. "An
   owner left" ends all of theirs. The methods that take an owner's id stay and mean the first: about 600 calls in tests
   and checks use them (Estimate, by search). Both platforms compile on, with the first key.
2. **Paper: the stored record (4.6).** Rows 20 and 21. **Before 4.5, other than in the plan:** the record is found by
   the owner's log-in (row 3), so a second companion in a check would read the first one's pack.
3. **Paper: log-in, log-out, tick (4.5).** Rows 8 to 10, with the order of section 6.
4. **Paper: who is meant (4.5).** Rows 7, 11 to 19. The body or the open pack says who, never "the owner's one".
5. **The mod (4.5).** Rows 25, 26, 28. Any time after step 1; V1 is Paper ([decision 13](decisions/0013-v1-comes-out-for-paper-first.md)).

**The limit may rise only after** all five, row 22, the AI loop for several (Epic 2), and the answers of section 9.

## 5. The stored record

- **The first keeps `hallonia:companion`.** Same key, same format 1. An existing world's companion is read as today.
- **A further one gets `hallonia:companion_2` up to `companion_5`,** in the same player file, in the same form. What can't be read is set aside under the key's own name, as today (`PlayerRecord.java:46`): `companion_2_unreadable`.
- **While the limit is one** no further key is written, read or removed.
- **A further one gets no starting kit** (Proposed): else each new number would give one.
- **Going back to an older version on Paper** stays "not supported", as [today](companion-persistence-stored-record.md)
  (section 7). What would happen: the first companion is as today. The others don't come; their records stay in the file,
  unread, and are there again after the update. Nothing is doubled. Hypothesis: that unknown keys are kept is read, not tested (P10 there).
- **On the mod it is worse:** NeoForge drops an attachment it has no type for at the next save (`SpikeMod.java:105`, Fact),
  so a further pack would be lost. To be solved before the mod stores one.

## 6. If two sessions of one owner race

| Race | What fails | The rule |
|---|---|---|
| One record is frozen and saves the player while another isn't written yet | The try saves the whole file (`FreezeTries.java:80`), inside that record's turn in the tick. With two records the second is still of the last tick, the inventory is of now. A crash before the next save: an item twice or gone (Hypothesis) | Rounds in each tick: end all moves; write all records; then begin the tries of all frozen ones, which alone write them (`RecordKeeper.compareAndWrite` writes nothing while frozen, Fact); only then save the player, once. To be built: today each try saves by itself, right after its own write (`FreezeTries.java:77-83`) |
| A second log-in of the account | The note of it is used up by the first question (`SecondLoginNotes.takeAtQuit`, Fact). Asked for each companion, the first waits and the others leave | Ask once for each log-out, then tell all |
| An old log-in's log-out comes after the new join | The new one's companions would end. Today the old one is known by its record (`DemoMode.java:957`) | All records of a log-in begin and end together |
| One companion's join throws, or waits for an old body | Today this is "the owner has nobody" | It counts for that key only; the others come |
| A click with something on the cursor | Counted in two records, the stack is there twice | Only the record of the open pack counts it |
| Two starts for one number | Two bodies, one record | Starts run on the main thread; a number in use is refused |
| Two AI apps, or one with two companions | There is one loop: the newer wait call replaces the older. With two companions, status and orders are refused (`Loop.java:1224, 906, 1062`, Fact) | The limit waits for Epic 2 |

## 7. Standards alignment

| Element | Standard and term | Disposition | Reason |
|---|---|---|---|
| `CompanionKey` | Value Object (Evans, *Domain-Driven Design*) | Adopt | Equal by content, no identity of its own |
| Owner and number as one key | Composite key (relational model) | Adopt | The owner's account is the primary key already (O-01) |
| Number 1 written as today | Backward compatibility | Adapt | One special form for the first, so no data is converted |
| Limit of one while the code can hold more | Feature toggle, release kind (Hodgson) | Adapt | A constructor argument, no setting: nobody can switch it on by mistake |
| Step 1 before its callers | Parallel Change: expand, migrate, contract (Sato) | Adopt | The methods by owner's id go when the limit rises |
| A start refused when the number is taken or above the limit | Admission control | Adopt | As PT-07 and PT-08 ask |
| The stored record | Paper's PersistentDataContainer, one key for each record | Adopt | No new store, no list |

## 8. Checks and sizes

Each check is shown to fail without its step. Lines include tests (Estimate).

| Step | Checks that fail without it | Lines |
|---|---|---|
| 1 | Unit: with a limit of 2, one of two throws at its join, tick or leave, and the other stays; the last place is kept for each; with a limit of 1 a second is refused. The first key's text is the owner's id. Two of the mod's companions in one doorway are two | 350-450 |
| 2 | Server: a file of today gives the same pack, and the same bytes under `hallonia:companion`; a planted `companion_2` is untouched by a visit with a limit of 1; the second's record writes its own key only | 300-420 |
| 3 | Unit: no try before the last write of the tick. Server, limit 2: a second log-in finds both waiting; a log-out ends both; both packs come back after a stop, and no second kit; with the first frozen, the saved file has the second's pack of this tick | 200-330 |
| 4 | Server, limit 2: a click on the second's body opens the second's pack; a dispenser's helmet and a used totem change that pack alone; a copy of the second's book never takes the first's pages | 400-550 |
| 5 | Mod, limit 2: both packs open, each for its own body; a log-out ends both | 120-180 |

Sum: 1,370 to 1,930 lines, against 900 in the plan. Why more: the listeners and the tests by owner's id. All existing checks pass unchanged at every step: that is the proof of "no change for a player". Checks that can vary run five times of five.

## 9. What the owner decides

**Decided already** (the limit rises in Epic 8; that is a reading of M-04):

- **How many:** "One AI session drives 1 to 5 bots toward one shared goal." (M-01) **When:** "Build order: 1 bot, then 2, 3, 4 and 5." (M-04)
- **Log-out:** "When the owner logs out, all their bots leave." (O-06) **Book:** "Each companion has a Book of Life" (P-08).
- **An AI's call that could mean two:** "with more than one candidate the call is refused, never guessed" ([loop contract](epic-0-loop-contract.md), criterion 1, for the proof).
- **Two AI apps at once:** "Each has its own budget." (O-08); "Each AI connection has a budget of 5 points in V1" (PT-01). So two apps can drive ten companions; a cap for each owner is the operator's (O-10, Proposed).

**Open.** None stops a step; all are needed before the limit rises:

1. **Two companions from one profile: what are they called?** Recommended: the profile's name, then a number: Ranger, Ranger 2.
2. **You type an order and name nobody: who answers?** Recommended: the first companion, as today. Others by name, and a word for all. "The nearest" changes as they walk, so you'd have to guess.
3. **You log in: who comes by itself?** Recommended: the first only. The others come when started, with the pack they had, as points are checked before a start (P-05).
4. **How heavy may the packs be together?** This asks you to change a ruling: on 2026-12-28 you said yes to "at most 1 MiB for each pack". Five could reach 5 MiB in one file; an operator's client reads 2 MiB at most ([stored record](companion-persistence-stored-record.md), P15). Recommended: 1 MiB for all of an owner's packs together.

## 10. Risks

- **The biggest:** the order of writes in the tick (section 6, first row). It can double or lose an item, and only a crash shows it.
- A place forgotten in section 2 stays silent while the limit is one. Cure: each step's checks with a limit of 2.
- Ending a companion for good, and what becomes of its pack, is in no step here. Epic 8 needs an answer.
