# The Book of Life: design

Status: the layout, the free copies, the kept log and the job after a death are **Confirmed** (the owner, 2027-01-01,
section 1). How they are built, sections 3 to 7, and what section 2 marks so are **Proposed**. Delivery 1 is Tested
(section 7). Deliveries 2 and 3 are Tested on Paper by their server checks: server run 199 at a0906d39 (GitHub run
53251517767), 2027-01-01, 5 of 5 starts, 878 of 882 checks passing and the 4 known gaps failing as named. Merged after
that head and not run on a server yet: the bound and the order of the log's reads (LIM-37), the count of typed orders
(LIM-36) and a job dropped while the companion is dead. Nothing here was seen in a client. Other statements about the
game's or our own code were read by a design spike on 2027-01-01 and not run, sizes were computed by its script.

Every companion gets a book: name and first day, every visit, facts about them, six pages for its owner to write on,
then a diary of jobs, deaths and errors. Requirements: [P-03, P-08, P-09, X-03](hallonia-refined-requirements.md).

## 1. The owner's words, 2027-01-01

Each answer is quoted here only. Words in quotation marks after an option's name are the option's own text.

| # | On | Answer |
|---|---|---|
| A1 | How profiles are kept (P-03), typed in place of an option | "We can store this in Minecraft books, which will be sourced from probably some file underneath the hood. But I'm taking inspiration from the Minecraft library of banned books and articles. And we can call each of these the Book of Life for the companion. And these books would be stored with the companion in their own inventory. And that way everything that happens to them is documented in a log type journal. And this also allows the companion a faster way to restore when they die. So if we want to evaluate them for improvement, we can review the books of life of all of these different companions." |
| A2 | A book item, or drawn fresh from the file each time | "A real book item": "You can hold and shelve it, but it goes stale, can be copied, and takes a pack slot." |
| A3 | Order of work | "Diary and errors (Recommended)": "Three small deliveries: error codes, the diary, the book itself." |
| A4 | The layout, typed | "This new book of life should start out where the first page is the name of the companion, the day that it was first instantiated, and then a second page would be the log of logins, where it would just be comma separated values of the date, time, and just literally all of the different logins using this companion. Third page would actually be the introduction to this companion of any configurable facts that we decide to include there. And then from page 10 onward, you would have your sort of diary logging there. And the reason why we leave the blank pages in between is those are left for the owner of the companion to fill in as they see fit. And these are basically custom pages that they can fill out. They don't do anything yet, but we may convert that to a section of user instructions that are secondary with limits later on. But that's like a V5 feature. For right now, we just want the space and the template of how the book will be laid out defined." |
| A5 | How long the diary remembers | Everything, for good: quoted in [decision 16](decisions/0016-the-decision-log-keeps-every-file.md) |
| A6 | The price of a copy, typed | "We don't need a quill." "And this book, what you can do is make it unsellable. That way, they can have as many copies of the book as they frickin' want, but they're worthless. Nobody will actually take them at the vendor. Now, conversely, I would like to consider that if there isn't a bookshelf mechanic already, which I think there is, we may even consider creating a master copy bookshelf that if a person designates a bookshelf as a place for their books of life, that they can have them all there. So that's also an option for like a V3 on." |
| A7 | The job after a death, typed | "Their cause of death goes in book of life and a note of their current task for rezz and resume" |
| A8 | A stop after two deaths at the same job, typed | "No. What you can do is it will keep going, and then the person will tell the companion to stop and go to something new if they actually want that. There may be cases where you just end up dying a lot, and that goes for the player as much as the companion. That's part of playing Minecraft on something other than peaceful or easy." |
| A9 | May it be built, in three steps, with plain facts on page 3 (what the companion does, when it comes back, how long it waits for you) | "Yes, all three steps (Recommended)": "Each step merges after review and all tests, and is listed for you. You see the finished book in a recording." |
| A10 | Whether the diary shows places and the owner's words | "Yes, as in the log (Recommended)": "Day 12: Ranger died at 120, 64, -310 by a creeper, while mining iron." And: "A settings switch turns places and words off." |
| A11 | Page 2 when there are more logins than it has lines for | "Newest 13 and a count (Recommended)": "One page, always the same size. Nothing is deleted from the log." |

Errors in the book, and when the owner hears of an order of the AI's that was refused: the answers on X-03, in the
[requirements](hallonia-refined-requirements.md), section 5.11.

## 2. The template (A4)

A page shows 14 lines of about 20 characters; a book holds 100 pages.

| Page | Content | Who writes | Limit (Proposed) |
|---|---|---|---|
| 1 | Name; the day first made | Server | 2 lines |
| 2 | "Logins: 8", then `2026-12-30,20:55`, newest first, UTC as in the log | Server | The newest 13 under a count (Confirmed, A11) |
| 3 | "About me": what they do, when they come back, how long they wait (A9) | Server | 14 lines |
| 4 to 9 | Blank | **The owner** | 14 lines, 1,024 bytes a page |
| 10 on | The diary, newest day first | Server | To page 100 in the companion's pack, to page 30 in a copy |

Older days leave the book, not the log.

**Proposed by the design spike, not the owner's words:**

- The same result of the same job in a row is one line with a count. As built, so is any sentence that comes again, and
  so are a death and the return after it: the same cause and job, on the same day, wherever it was, with the newest
  place. One that dies 30 times so takes two lines, each "(30 times, the last one there)".
- A second login within 120 seconds is the same visit. The owner asked for all logins: section 8, question 1.
- The spike's diary without places or the owner's words is replaced by A10. The switch is
  `companion.book-shows-places-and-words`, on by default; off, a sentence has no place, a job's end only its code, and
  what the owner asked the AI is left out. It changes what is shown, not what the log keeps.

## 3. One log, and the book is drawn from it

The [decision log](epic-0-loop-contract.md#5-the-decision-log) is the closest record there is. It changes in three ways:

1. **Always on.** The plugin's start opens it, with the AI port off or taken too.
2. **Four new kinds of line:** `job_ended`, `companion_died` with its cause and the job in hand, `companion_returned`
   and `error`. Their fields: [contract, section 5](epic-0-loop-contract.md#5-the-decision-log).
3. **Nothing deleted** by default ([decision 16](decisions/0016-the-decision-log-keeps-every-file.md)).

No index, which would be a second store: the server reads backwards from the newest file, off its main thread, until
it has enough. Hypothesis: about a second for each 100 MB when someone was away for long.

**As built on Paper (Tested in server run 199 but for the bound and the order of the reads; the choices are Proposed).**

- `/companion book` tells the newest 10 entries in chat, the newest last: jobs that ended, deaths, returns, errors and
  what the owner asked the AI. It works while the companion is dead or away, and if nobody came. One read at a time
  for each owner, and a pause of 3 seconds after each answer: typed in it, the same answer is told again from memory.
- Day 1 is the UTC day of the oldest file with a line of the companion's own, looked up by reading from the oldest file
  on, once for all companions between two starts; nothing older is read for them. Each request reads back until the
  entries it tells have their whole count, or to that day, but 200 entries at most: a count cut off there says so,
  "(at least 100 times)". One read goes back 64 MB at most and one book is read at a time on the server, in chat or in
  the pack, with 8 reads in line at most; one whose owner has left is dropped in its turn ([LIM-37](known-issues.md)).
  Pages 1 and 2 have the first day and the logins from the log in the same way, so no line has a visit's number: a
  login is a `companion_made` line with the reason `joined`. If a limit of days deletes old files, both begin later. If
  the bound ends the count of the logins, page 2 says "Logins: at least 20".
- A job that goes on after a death has no `job_ended` line then, as the death's line names it; nor has one dropped with
  all the companion's work, as a leave's or a fresh start's own line says why.
- A death is written at the companion's first dead tick, or before that if a quit, the server's stop,
  `/companion fresh`, its leaving by itself or an order comes first, so that the line has the job it died at. Once for
  each death.
- An error is written for the companion's owner when nobody came, when a body was refused or its making threw, and when
  the saved pack could not be read. What only throws in a tick has no row in the table of errors and no line here.
- The mod keeps no log: not built there.

## 4. The job after a death (A7, A8)

- The cause of death and the job in hand go into the log and are shown in the book.
- After **every** return the companion goes on with that job by itself. It asks nothing, and there is no stop after a
  number of deaths. Its owner ends the job by giving another order.
- This changes the line "Bot dies" of [spike E-06](spike-e06-decision-events.md), by which the job and the backlog were
  forgotten.

**As built on Paper (Tested in server run 199 but for a job dropped while it is dead; each choice is Proposed).**

- The companion itself keeps the job over its return; it is not read back from the book. The job is carried on from where
  it was: a tree part cut is finished.
- It goes on once it is near its owner again (16 blocks, as for all its work), not at the bed it comes back at if that
  is far off. It walks there also if it was on hold before the job; the hold stands, and it holds where the job ends.
  If the job's place is too far from the owner it waits, and the owner is told where, once.
- The jobs that waited are kept too. The job in hand comes first, before older ones. It always finds room, so the
  backlog of 8 can hold 9 for a while, never more, however often the companion dies: until the kept job is taken up
  again or dropped, a new job is refused as with any full backlog, also with none in hand. That refusal has unit tests
  and was not run on a server yet.
- A job put aside for a follow or hold stays aside after a death, until `/companion resume`. A follow or hold that
  waited for a seed is obeyed at the death; an errand that waited for the tree or plot in hand goes first.
- An order typed while it is dead counts as in life: after `follow` or `hold` the job waits for `/companion resume`, a
  new job comes before it, `/companion drop` forgets what waits; on hold before the job, it then holds at its bed.
- Killed again before it has gone on, its second death's line names that job too, unless a `follow` or `hold` typed
  since makes it wait.
- If the job's target is gone, the job ends in its usual way: no tree in reach, and its owner is told.
- Its owner hears no new line, only "Ranger is back to gathering wood." as after any wait.
- A log-out, a server stop, `/companion fresh` or its leaving by itself before the return ends the job, as in life
  ([LIM-5](known-issues.md)).

## 5. The owner's pages

Each "Done" sends all pages. The server saves pages 4 to 9 if the writer is the companion's owner, and writes every
other page anew, so text typed there vanishes. The pages are kept in the companion's
[stored record](companion-persistence-stored-record.md), beside the pack, and not in the log. **No AI reads them:** they
do nothing in V1.

**As built on Paper (Tested in server run 199; each choice is Proposed).**

- Plain text only: formatting codes, control characters and halves of characters are left out, and blanks at the end.
- A page is changed only if it differs from what its writer had opened. So "Done" in an old copy changes the page
  written there and puts no older page back. Opened within a second after a renewal, the client may still show the
  older pages, so those count as opened too. The price: a page put back to its older text in that second is not taken.
- **A page that had text becomes blank only if its owner sent it blank.** One that is missing from what was sent (the
  client leaves out blank pages at a book's end), or has nothing in it that can be kept, stays as it was, and the writer
  is told. One case can't be told apart: on a server with `text-filtering-config` set and the filter on for that player,
  every page that is not blank comes blank if the filter service fails, so one "Done" can empty all six owner pages
  (known limit, LIM-35).
- **A copy can't be signed.** "Sign" sends all pages, but in the event's new data the game has taken out the writable
  ones: nothing is kept, and the writer is told. Paper changes the item only for a book and quill, so no signed copy
  comes to be; if one did, it would have no writable pages and not count as the Book of Life. Tested in server run 199
  (`life_book_signed_copy_empties_no_page`).
- Another player's "Done" changes nothing, and neither does a book without our mark, whatever its name. Someone who can
  make items with any data could give one our mark with their own id: it does no more than a copy they could take.
- Nothing is kept while the companion stands still because its pack can't be saved, or is not there; the writer is told.
- The game's own editor stops at 1,024 characters and 14 lines (`BookEditScreen`, read), so few players will see a page
  cut.

## 6. The book item (A2, A6)

- **Place:** slot 43 of the pack window, a filler today, so none of the pack's own slots is used up. With an empty hand, one click takes a copy and the
  other reads the book in place (the server's side Tested in run 199, not seen in a client). The slot never empties.
- **Unsellable without refusing anything:** the item is of the written-book kind and holds writable pages. As read in
  the game's trade files, no villager and no wandering trader takes a written book, and it can't be copied by crafting (Tested in server run
  199: `life_book_is_wanted_by_nobody`).
  Chiseled bookshelves and lecterns accept it.
- **The event for an edited book hands over the new pages for this kind of item.** Tested in server run 199
  (`life_book_edit_event_hands_over_the_pages`); the client's part was only read: the client opens the editor for any item that holds writable pages
  (`LocalPlayer.openItemGui`); Paper 26.3, build 273, asks only for those pages and fires the event
  (`ServerGamePacketListenerImpl.updateBookContents`). `BookMeta.getPages()` is empty there, but the book's new data, put
  on an item, have the pages. The game itself changes only a book and quill, so the writer's client is put right. The
  book and quill, refused in the villager's window, is not needed.
- **Going stale:** the copy its owner holds is renewed, at most once a second. In a chest, on a shelf or in another's
  hand it stays as it was, and whoever holds it can read it.
- **Not stopped:** shops of other plugins that look only at the kind of item, data packs with new trades, players who
  pay each other.

**As built on Paper (Tested in server run 199; each choice is Proposed).** A left click takes a copy, a right click closes the window
and shows the book. Copies don't stack. The diary in the book goes back 600 entries at most. Until the log is read for
the first time the owner is told to try again; if it can't be read, or has nothing of the companion's within the bound
of a read, the diary says so and page 2 says "Logins: ?". The
mod has no book.

**Size.** The worry about a limit (A5) is right in substance: a packet over 8,388,608 bytes, or 2,097,151 compressed,
ends the connection. Two guards: copies end at page 30, and an owner's page is cut at 1,024 bytes with a line to the
owner.

| Worst case, before / after compression | No guard | With the guards |
|---|---|---|
| One book | 46,453 / 23,812 bytes | 12,949 / 7,936 bytes |
| A double chest of them and your own 36 slots | 4.18 / 2.18 MB, too big | 1.17 / 0.64 MB |
| A double chest of full shulker boxes | 67.7 / 35.4 MB | 18.9 / 10.4 MB, too big from the 11th box on |

The table's text is of mixed characters. With four-byte characters on every page of every copy, the second row is about
2.62 / 1.68 MB (computed from the text alone): still under both limits.
`life_book_fullest_chest_fits_in_a_packet` measures it: 2,688,243 / 1,715,349 bytes in server run 199.

On Paper the last row passes, as it sends such a chest slot by slot. On NeoForge it doesn't, as in the unmodded game:
Proposed: accept that, and document it. Taking is one copy a second for each player.

## 7. Errors, and the three deliveries (A3)

One table in the core, a row for each known error: code, cause, where, what to do, the player's sentence, its
[known-issues](known-issues.md) row. The player sees the sentence, the AI the code and what to do, the log one line;
an unknown error also logs its stack trace. Counting a code over all books shows a pattern.

**When the AI gives up (Proposed, not built).** By the owner's answer on X-03, a refused order of the AI's is told in
chat only if what the owner asked is not being done. Every refusal is in the log today, as `order_received` with its
outcome. Proposed:

- **When:** the AI's order for a `request` was refused, no later order for that request was taken on, and then the
  first of these comes: the AI makes its next wait call; it goes away (contract, section 4); 120 seconds pass.
- **Not** for an event that is no request, nor if the owner gave an order of their own since. Once for each request.
- **The line:** "Ranger isn't doing what you asked: <why>." By outcome: `refused_unknown_word`, "the AI gave an order
  they don't know"; `refused_bad_argument`, "the AI's order was not complete"; `refused_not_arrived`, "they are not here
  yet"; `refused_unloaded`, "they are too far away"; any other, "the AI's order came too late or didn't fit".
- It would change the contract's N8 and the Epic 0 design's open point c, which say that the owner is not told.

| # | Delivery | Size (estimate) |
|---|---|---|
| 1 | The error table; codes to the log and the AI. Built; Tested on Paper in server run 193 at 2f4ab26c (GitHub run 53217059412), 2027-01-01, and its lines on the mod | 200 to 300 lines |
| 2 | The log: always on, the four kinds, the backward read, `/companion book`. The job after a death (put here by this page, Proposed), a step of its own. Built; Tested on Paper in server run 199 | 250 to 400 lines, without the job; written: about 600 with comments, 420 without; the job about 100 more |
| 3 | The book, its guards, its [played cases](manualTest_companionBook.md). Built; Tested on Paper in server run 199, not seen in a client | 400 to 600 lines; written: about 850 with comments, 560 without |

Undone by one revert for each. Server checks for delivery 3 cover at least: the page limits, an edit by the owner and
by another, the pages after a restart and after a death, no trade that wants the book, and the fullest chest and pack
under the limit.

## 8. Not decided

1. **Page 2:** the owner asked for all logins (A4); one page holds 13. Settled by A11, Confirmed: the page
   shows the newest 13 and a count, and all logins stay in the log (`LifeBook.LOGINS_SHOWN`). Still Proposed,
   and also less than all: a second login within 120 seconds is not listed as a visit of its own.
2. **Profiles:** A1 answers a question about profile files, and A4 says that the owner's pages do nothing yet. How a
   profile is written and loaded in V1 stays open ([requirements, open conflicts](hallonia-refined-requirements.md)).
3. **The backlog after a death:** A7 names the current job only. Built so that the jobs that wait are kept too (section
   4, Proposed).
4. **A log-out between a death and the return:** the job is lost, as a job in hand is at any log-out (LIM-5). Proposed:
   it stays so.
5. **Copies to page 30:** set by the size guard after A5; the owner was told and has not answered. Built so, in one
   constant (`LifeBook.PAGES_IN_A_COPY`).
6. **When the AI gives up,** and the line's words: section 7, Proposed.

Settled on 2027-01-01: places and the owner's words in the diary (A10). Whoever holds a copy of the book can read them.

**Later, ideas of the owner:** a bookshelf that its owner marks as the home of their books, kept up to date by the
server (A6, version 3 or later); the owner's pages as user instructions with limits (A4, version 5).

## 9. Standards alignment

| Element | Standard | Disposition | Reason |
|---|---|---|---|
| Diary | Append-only log with a read-only projection, from [Event Sourcing](https://learn.microsoft.com/azure/architecture/patterns/event-sourcing) | Adapt | The book is drawn from the log; a companion's state is not: the stored record holds it |
| How long the log is kept | Storage limitation (GDPR, article 5(1)(e)) | Deviate | [Decision 16](decisions/0016-the-decision-log-keeps-every-file.md) |
| Item | The game's own item parts | Adapt | The written kind with writable pages |
| Errors | ITIL known error | Adapt | The record is the row in the known issues |
| Text a player writes | [OWASP LLM01, prompt injection](https://genai.owasp.org/llmrisk/llm01-prompt-injection/) | Adopt | No AI reads it |
