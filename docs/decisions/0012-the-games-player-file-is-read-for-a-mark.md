# 12. The game's own player file is read, to look for a mark

- **Status:** Confirmed: the owner, on buttons, 2026-12-28: "Yes, read it (Recommended)". They were asked: if saving
  goes wrong the companion stops moving items until the save is proven; the plugin proves it by reading, never
  writing, the game's save file of that player; plugins normally don't touch that file; if a Minecraft update changes
  the file, the companion stays stopped until the log-out.
- **Standard:** a plugin works through the server's public API. Read-after-write verification: what was written is read back.
- **Disposition:** Deviate from the first, to adopt the second.
- **Issue:** [#434](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/434), step 4, slice 6.

Labels: **Tested** is seen in a run. **Hypothesis** is not.

## Context

A companion's record lies in the owner's own container, which the game saves in the player's file beside the inventory. When a write of the record throws, the record is frozen: nothing goes into the pack until a mended record is known to be in that file. The API saves a player (`Player#saveData`), but it returns nothing, throws nothing when the save fails, and fires no event. It has no way to read the file of a player who is online.

## Decision (Confirmed)

Each try to lift a freeze writes the record with a mark, 16 random bytes of that login and the number of the try. It then saves the player and looks for that mark in `players/data/<id>.dat` of the level's folder (`Server#getLevelDirectory`).

- The file is only read, never written, and `.dat_old` is never opened.
- It is read beside the server's thread, by at most 2 threads for all players. An answer is accepted for at most 10 seconds; a read that hangs in the system can hold its thread longer.
- It is opened with `Files.newInputStream`. The game replaces the file by renames at every save. On Windows an open `FileInputStream` makes those fail and costs the player's backup (Tested on Windows 11 with JDK 25.0.5 and a program that does the game's three steps, not on a server).
- Whatever is not surely the mark at its place counts as not found.

One class has the path and the opening, `SavedPlayer`; the core's `SavedMark` has the form of the file.

## Consequences

- A freeze is lifted on proof and not on a guess.
- The file's place and form are the game's and can change with a version. Then no mark is found, a frozen companion stays frozen until its owner's quit, and the check `write_that_threw_is_lifted_by_the_mark` fails (Hypothesis). Today it passes on Linux (Tested, GitHub run 116) and on Windows 11 (Tested, one local full run at ff9f3a9c). To be looked at with each new game version.

## Alternatives

- **The time of the file.** It says that something was saved, not that this record was.
- **Trusting the save.** The game logs a failed save and goes on, so the freeze would be lifted over the old file.
