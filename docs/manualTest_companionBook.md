# Manual test plan: the Book of Life

What a person checks of `/companion book`: that the entries read well in chat, in the right order, and that the switch
for places and words does what it says. The design is [book-of-life-design.md](book-of-life-design.md), sections 3 and 4.

- **Covers:** the entries told in chat on Paper: a job that ended, deaths with their job, returns, counts, what you asked
  the AI, and the setting `companion.book-shows-places-and-words`.
- **Test rig:** `hallonia.jar` in `plugins` of a test server, a copy of a played world on `normal`, an unmodded client of
  the same Minecraft version, and the server's console. The companion is called "Ranger". Sleep once in a bed of your
  own, so that Ranger comes back there.
- **Does not cover:** a book as an item (not built), NeoForge (it keeps no log), or how the job goes on after a death:
  that is [GTH-55 and GTH-56](manualTest_companionGathering.md#wood-a-second-order), also not run.
- **Naming:** `docs/manualTest_<testname>.md`; this one is `companionBook`.

## Where it stands

New on 2027-01-01. Nobody has played it, and the server checks that back it have not run either.

| Result | Cases |
|---|---|
| Not run | 9 |
| **Total** | **9** |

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
| BOK-18 | Two players at once | Two players on the server, each with entries of their own. Both type `/companion book` at the same moment | Each hears their own companion's entries, once, with no wait to speak of | P-08 | Not run | | One book is read at a time. Backed by unit tests (`OneAtATimeTest`). |
