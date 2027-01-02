# Manual test plan: the Book of Life

What a person checks of `/companion book`, that the entries read well in chat, in the right order, and that the switch
for places and words does what it says; and of the book itself, that it opens, reads and can be written in. The design is [book-of-life-design.md](book-of-life-design.md), sections 2 to 6.

- **Covers:** the entries told in chat on Paper: a job that ended, deaths with their job, returns, counts, what you asked
  the AI, and the setting `companion.book-shows-places-and-words`; the book in the pack's window, its copies, and the
  owner's pages 4 to 9.
- **Test rig:** `hallonia.jar` in `plugins` of a test server, a copy of a played world on `normal`, an unmodded client of
  the same Minecraft version, and the server's console. The companion is called "Ranger". Sleep once in a bed of your
  own, so that Ranger comes back there.
- **Does not cover:** NeoForge (it keeps no log and has no book), or how the job goes on after a death:
  that is [GTH-55 to GTH-57](manualTest_companionGathering.md#wood-a-second-order), also not run.
- **Naming:** `docs/manualTest_<testname>.md`; this one is `companionBook`.

## Where it stands

New on 2027-01-01. Nobody has played it. The server checks that back it passed on Paper in 5 of 5 starts of
server run 199 at a0906d39 (GitHub run 53251517767), 2027-01-01; what was merged after that head needs a new run.

| Result | Cases |
|---|---|
| Not run | 18 |
| **Total** | **18** |

## Cases

"Kill Ranger" is `/kill @e[type=minecraft:mannequin,limit=1,sort=nearest]` in the console or as an operator, beside
Ranger. Times are real seconds. `<place>` is three numbers, as in "120, 64, -310".

| ID | Case | Steps | Expected | Req | Result | Build | Note |
|---|---|---|---|---|---|---|---|
| BOK-01 | Nothing yet | On a server whose log has no entry of yours, join and type `/companion book` | "Nothing is written in Ranger's book yet." | P-08 | Not run | | |
| BOK-02 | A job that ended | Two small oaks in range. `/companion gather wood 2`; wait until Ranger says that they have stopped. `/companion book` | "Ranger's book, the newest last:", then a line that begins "Day 1: Ranger's job ended, gather wood: " and goes on with the words Ranger told you. The day is a higher number if you have been here on earlier days | P-08 | Not run | | |
| BOK-03 | A death with its cause and its job, and the return | Oaks in range, `/companion gather wood 8`. When the first log has fallen, take their armour off and type `/companion mob zombie` as an operator. Wait for the return, then `/companion book` | "Day N: Ranger died at <place> by a zombie, while gathering wood." and after it "Day N: Ranger came back at <place>." The places are where Ranger fell and your bed. Each is told once | P-08, P-09 | Not run | | Backed by `companion_book_tells_a_death_and_a_return`. |
| BOK-04 | The same death again and again | Kill Ranger three times, each after their return, with no job. `/companion book` | One line for the deaths and one for the returns, each with "3 times", not six lines. If Ranger fell at different places: "(3 times, the last one there)" | P-08 | Not run | | The counts are Proposed. Backed by unit tests (`DiaryTest`). |
| BOK-05 | The newest ten | Have more than ten entries of different kinds, for example by jobs of different counts. `/companion book` | Ten lines under the heading, the newest at the bottom; all can be read without opening the chat twice | P-08 | Not run | | Look at how it fits in the chat. |
| BOK-06 | While Ranger is dead, and asked twice | Kill Ranger and type `/companion book` at once, then again within 3 seconds | Both times the same entries, the death last | P-08 | Not run | | |
| BOK-07 | Places and words off | Stop the server. In `plugins/Hallonia/config.yml`, which you write yourself, set `book-shows-places-and-words: false` under `companion`. Start, join, `/companion book` with the entries of BOK-02 and BOK-03 there | The same entries with no numbers of a place; the job's end has only a short reason, such as "count reached"; nothing that you asked the AI is shown | P-08 | Not run | | Backed by `companion_book_with_places_off`. |
| BOK-08 | Places and words on again | With an AI app attached and the switch off, `/companion ask stay here`; `/companion book`. Then set the switch to `true`, start again, `/companion book` | Off: no line of what you asked. On: "Day N: you asked: \"stay here\"", and the places are back in the older entries too, as the log kept them | P-08 | Not run | | With no AI attached an `ask` is not kept, so there is nothing to show. |
| BOK-09 | The book in the pack | With the entries of BOK-02 and BOK-03 there, right-click Ranger and point at the last row, second place from the right. Then right-click it with an empty cursor | A book named "Ranger's Book of Life" with two lines: "Left click: take a copy", "Right click: read it here". The window closes and the book opens: page 1 the name and "Since" with a date, page 2 "Logins: " with a number and the times, newest first, page 3 "About me", pages 4 to 9 blank, page 10 the diary, newest first | P-08 | Not run | | Look at each page: no line is cut off at the right or the bottom, and the words of page 3 are true. Backed by `life_book_draws_its_pages_from_the_log`. |
| BOK-10 | Copies | Left-click the book again and again, with an empty cursor each time, for about 3 seconds. Put one copy in a chiseled bookshelf, one on a lectern, one in a chest | A copy on the cursor at most once a second; the book stays in the pack. Each copy can be put down; the one on the lectern can be read there | P-08 | Not run | | Look at what the lectern shows: not known. Backed by `life_book_slot_gives_copies_and_never_empties`. |
| BOK-11 | Writing on your pages | Hold a copy and right-click. Write "Hello" on page 4 and something on page 9, and something on pages 1 and 12 too; "Done". Right-click the copy again, then read the book in the pack | Pages 4 and 9 are as you wrote them, in both. Pages 1 and 12 are as they were before | P-08 | Not run | | That a client opens its editor for this item was only read in its code. Backed by `life_book_keeps_its_owners_pages_and_no_other`. |
| BOK-12 | Your pages stay | After BOK-11: kill Ranger and wait for the return; `/companion fresh` as an operator; leave and join; stop and start the server. Read the book in the pack after each | Pages 4 and 9 are there each time. The diary has the death and the return, page 2 the new logins | P-08 | Not run | | Backed by `life_book_pages_after_a_death_a_login_and_a_restart`. |
| BOK-13 | Going stale, and an old copy | Take two copies; one in a chest, one in your hand. Kill Ranger and wait for the return. Look at both. Then write on page 5 in the one in your hand, take the one from the chest, open it at once, write on page 6 and "Done" | The one in your hand has the death within a second or two, the one in the chest doesn't until you hold it. At the end pages 5 and 6 both have what you wrote | P-08 | Not run | | Look at your hand as the copy is renewed: does it dip or flicker? Does an open book close? Backed by `life_book_stale_copy_puts_no_old_page_back`. |
| BOK-14 | Somebody else with your copy | A second player holds a copy of yours, reads it, writes on page 4, "Done", and opens it again | They can read all of it. What they wrote is gone, in the copy and in your book | P-08 | Not run | | Needs two clients. Backed by `life_book_takes_nothing_from_another_players_or_a_forged_copy`. |
| BOK-15 | Nobody buys it | With copies in your inventory, open the window of a librarian of the highest level and of a wandering trader. Put a copy and an empty book and quill in a crafting grid | No trade takes the copy, and the grid makes nothing | P-08 | Not run | | Backed by `life_book_is_wanted_by_nobody`. |
| BOK-16 | The book with places and words off | As BOK-07, then read the book in the pack and hold an old copy | No place and nothing that you asked the AI in the book, nor in the old copy a second or two after you hold it | P-08 | Not run | | |
| BOK-17 | Signing a copy | With text on pages 4 and 5, hold a copy and right-click. Write on page 6, press "Sign", give a title and sign. Look at the copy in your hand, open it, then read the book in the pack | You are told: "The Book of Life can't be signed, so nothing of this was kept. Write again, and press \"Done\"." Pages 4 and 5 are as they were, page 6 is blank, and the copy can still be written in | P-08 | Not run | | Backed by `life_book_signed_copy_empties_no_page`. |
| BOK-18 | Two players at once | Two players on the server, each with entries of their own. Both type `/companion book` at the same moment | Each hears their own companion's entries, once, with no wait to speak of | P-08 | Not run | | One book is read at a time. Backed by unit tests (`OneAtATimeTest`). |
