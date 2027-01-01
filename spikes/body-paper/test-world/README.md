# Standard test world

**Retired as the test server's world.** In short, the owner retired the flat standard test world as the test server's world on 2026-12-05: "I don't want us to keep the old stripped down one any longer, now that we have a real world to test with." The test server now runs a copy of a played world: see the spike's [README](../README.md#how-to-run). What follows describes the flat world and the scripts that build it, which are kept until someone removes them.

One world, built the same way every time, for testing a companion by hand: a town with a building and a villager for every profession, and a yard with the things the test cases use.

The owner asked for it on 2026-12-04: "testing world should be standardized. Make sure the village has all profession building types and corresponding villagers like a larger village/town to allow better testing for interactive bugs."

- **Built by:** `make-test-world.sh`, from the tables in `town_datapack.py`. Nothing is built by hand.
- **Made of:** the game's own plains village buildings, placed by the game's own commands. No game files are in this repository.
- **Checked by:** the same script, every time it builds. It fails if a profession has no building, no job block on its lot or no villager, if the town has no bell, bed or iron golem or fewer villagers than professions, if anything is missing from the yard, or if the console did not answer every question it was asked. The villager and golem counts and the yard tests are each stored under a name of its own and read back by that name, so an answer cannot be taken for another test's; the professions and the town are read from log lines, and the placed buildings are counted in total.
- **Only in a check server:** it moves a world aside and edits the settings file in the folder it is given, so it first asks [check_server.py](../check_server.py), as a full run of the checks does (known issue TD-25): a folder without `.hallonia-check-server`, or one that holds `town/`, is refused with one line and nothing in it is touched. Tested by `test_make_test_world_guard.py`.
- **Not checked:** how it looks. Nobody has walked through it in a client yet.

## What the standard is

| Part | Value | Why |
|---|---|---|
| Ground | The game's flat world: grass at y -61, you stand at y -60 | No hills between a tester and what they watch |
| Seed | `20261204` | The town's layout follows from the seed and from where it is placed |
| Wild structures | Off (`generate-structures=false`) | The only village is this one |
| Data pack | `hallonia_test_town`, written into the world's `datapacks` folder | Names the buildings and holds the build commands |
| World name | `demo`, the world the visual demo opens | |

## Where things are

Type the command to go there. North is negative z.

| Place | Go there | What is there |
|---|---|---|
| World spawn | `/tp @s 0 -60 0` | Where you join. A path runs north to the trades row and south to the town. |
| Yard | `/tp @s 0 -60 -2` | Crafting table at 3 -4, furnace at 5 -4, chest at 7 -4, two beds at -3 -4 and -6 -4. Four oaks to the west (x -12 to -24), a birch at 12 -8 and a spruce at 18 -5. |
| Trades row | `/tp @s 0 -60 -45` | 13 buildings on two paths, z -30 and z -60, 30 blocks apart. One for each profession, each with its villager. |
| Farm | `/tp @s 30 -60 -25` | The farmer's building in the trades row: crops and two composters |
| Town | `/tp @s 0 -60 150` | A plains village grown larger than a wild one: streets, houses with beds, two bells, an iron golem |
| Open ground | `/tp @s 40 -60 20` | Grass, for cases that need "none in reach". By the tables here the yard, its trees and the trades row are all more than 30 blocks away, and the town's nearest bed or job block is 50 blocks south. Not walked yet. |

## What the build of 2026-12-04 holds

Read from the build's own check and from the world's saved points of interest. The same numbers came out of three builds in a row.

### Trades row

| Profession | Building | Job block | Lot (x, z) | Job block found at (x, z) | Villager |
|---|---|---|---|---|---|
| Armorer | Armorer house | Blast furnace | -90, -30 | -86, -28 | Yes |
| Butcher | Butcher shop | Smoker | -60, -30 | -58, -38 | Yes |
| Cartographer | Cartographer | Cartography table | -30, -30 | -24, -30 | Yes |
| Cleric | Temple | Brewing stand | 0, -30 | 7, -30 | Yes |
| Farmer | Large farm | Composter | 30, -30 | 31, -33 | Yes |
| Fisherman | Fisher cottage | Barrel | 60, -30 | 65, -28 | Yes |
| Fletcher | Fletcher house | Fletching table | 90, -30 | 86, -36 | Yes |
| Leatherworker | Tannery | Cauldron | -75, -60 | -73, -63 | Yes |
| Librarian | Library | Lectern | -45, -60 | -40, -58 | Yes |
| Mason | Mason's house | Stonecutter | -15, -60 | -18, -56 | Yes |
| Shepherd | Shepherd's house | Loom | 15, -60 | 17, -57 | Yes |
| Toolsmith | Tool smith | Smithing table | 45, -60 | 39, -54 | Yes |
| Weaponsmith | Weaponsmith | Grindstone | 75, -60 | 73, -62 | Yes |

There is also one nitwit, placed at 0 -10.

### Town

| What | Count |
|---|---|
| Beds | 23 |
| Bells | 2 |
| Job blocks | 12: armorer 1, cartographer 1, cleric 2, farmer 3, leatherworker 4, mason 1, toolsmith 1 |
| Villagers in the whole world | 37: the 14 placed above and 23 the town's houses came with |
| Iron golems | 1 |
| Extent of its beds, bells and job blocks | x -85 to 62, z 70 to 231 |

The town by itself has no butcher, fisherman, fletcher, librarian, shepherd or weaponsmith building. That is why the trades row exists: a village the game grows never promises every profession.

## How to build it

The server must be stopped. From `spikes/body-paper`, in Git Bash:

```
bash test-world/make-test-world.sh server
```

It takes about 30 seconds and ends with a report and `PASSED` or `FAILED`. A world called `demo` that is already there is moved aside as `demo-before-<date>-<time>`, never deleted. `server.properties` is put back as it was. The report is kept as `server/test-world-report.txt` and the full log as `server/test-world-build.log`.

To use another world name or port: `bash test-world/make-test-world.sh <server folder> <world name> <port>`.

**To reset the world** after tests have cut its trees and moved its villagers, run the same command again.

Then start the visual demo as in [the spike's README](../README.md#visual-demo), in the same server folder and with the same world name: for a custom world, replace only `demo` in its command's `--world demo` with that name (for example `--world meadow`), and add `--port <port>` if you gave a port here.

## What can differ between two builds

| What | Why |
|---|---|
| The shape of the six yard trees | The game shapes each tree as it likes |
| Which crops grow in the farms, and how ripe | The game picks them when it places a farm |
| Where villagers stand, and which job block each has taken | They start moving as soon as someone is near. The 13 in the trades row keep their profession whatever they do. |

Which way each trades building faces is the game's choice too, but it is the same in every build with this seed.

## Files

| File | Job |
|---|---|
| [town_datapack.py](town_datapack.py) | The tables: professions, buildings, lots, yard, paths. Writes the data pack. |
| [make-test-world.sh](make-test-world.sh) | Moves an old world aside, writes the pack, starts the server once, types the build and check commands at its console, stops it |
| [town_report.py](town_report.py) | Reads the log of that run and prints the report |
| [test_town_datapack.py](test_town_datapack.py) | 24 tests of the tables and of the pack they write. `python test_town_datapack.py`, no server needed. |
| [test_town_report.py](test_town_report.py) | 13 tests of what the report passes and fails. `python test_town_report.py`, no server needed. |

The data pack it writes holds one single-building pool for each profession (so that `/place jigsaw` can pick only that building), one structure (`hallonia:test_town`, the plains village with more street depth and reach), and three functions an operator can also run by hand: `hallonia:town/prepare`, `hallonia:town/build`, `hallonia:town/release`.

## To change it

Edit a table in `town_datapack.py` and build again. The build, the check and the report all read the same tables. Then update the tables in this file from the new report.

## Limits

- **Paper only so far.** The pack and the commands are the game's own and should work on any 26.3 server, but the script looks for a `paper-*.jar` and has only been run there.
- **Plains buildings only.** The game has desert, savanna, snowy and taiga versions of each building; none are placed.
- **The trades row is a grid, not a street.** Buildings stand 30 blocks apart and face whichever way the game turned them.
