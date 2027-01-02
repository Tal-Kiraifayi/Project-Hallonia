# Install Hallonia on a Paper server

**This is a prerelease.** Make a backup of the world before you install it. It is for Paper only. No person has
played this build: [what was and was not played](#what-has-been-played).

## What it is

Hallonia gives each player who joins one companion: a body in the world that follows them, fights, eats, sleeps,
crafts, smelts and gathers wood and crops. The player orders it with `/companion` commands. An AI app on the same
computer can give it orders too, but that is off until you switch it on.

## What you need

| Need | Detail |
|---|---|
| Paper | Minecraft 26.3, Paper build 273 (stable). Other builds were not tried. Not Spigot, not Bukkit, not NeoForge. |
| Java | 25. The plugin is built with it, and the project's test servers run on it. |
| Players | An unmodded Minecraft 26.3 client. |
| Saving | `players.disable-saving` in `spigot.yml` must be `false`. A server that does not save its players is not supported. |

## Install, start, stop, update, remove

**Install.**

1. Back up the server folder. Stop the server.
2. Download `hallonia.jar` and `hallonia.jar.sha256` from the release. Check the SHA-256 of the jar against the
   file. The release also carries a build attestation: `gh attestation verify hallonia.jar --repo Tal-Kiraifayi/Project-Hallonia`.
3. Put `hallonia.jar` in the server's `plugins` folder. Use no other jar of Hallonia.

**Start.** Start the server as usual, with no extra start option. Read the log. You should see
`HALLONIA|build|<version>+<commit>` and `HALLONIA|normal start: no difficulty was set and joining makes nobody an operator`.
The plugin does not change the difficulty and does not make anyone an operator. A new companion has empty hands and
an empty pack.

**Stop.** Type `stop` in the console. A server that is killed instead can lose an item or give it twice
([LIM-19](known-issues.md)).

**Update.** Stop the server, back up, replace `hallonia.jar`, start. Going back to an older version is not supported
([LIM-18](known-issues.md)).

**Remove.** Stop the server and delete `hallonia.jar`. Whatever a companion's pack still holds stays in its owner's
player file, where only a tool that edits player files can reach it. You can delete the folder `plugins/Hallonia`.

## Where its data lives, and what to back up

| What | Where |
|---|---|
| A companion's pack, health and hunger, and its owner's pages in the Book of Life | In its owner's player file, in the world folder |
| Bed marks | In the world's chunks |
| Your settings | `plugins/Hallonia/config.yml`, which you write yourself; the plugin only reads it |
| The decision log, which the Book of Life is read from | `plugins/Hallonia/decision-log/<date>.jsonl`, one file a day; every file is kept unless you set a limit |

Back up the world folders and `plugins/Hallonia` at the same moment. A single player's older file put back on its own
gives items twice or loses them ([LIM-21](known-issues.md)).

## What the log keeps about your players

The decision log is always on, with the AI port off too, and by default nothing in it is ever deleted. **Tell your
players.** It stays on your server; the plugin sends it nowhere. For each owner it holds:

- their player ID (not their name), and when they came and left;
- where their companion died and came back, what killed it, its jobs, and the orders they gave it;
- with an AI attached: where they and the companion stood, what the pack held, and the words they typed after
  `/companion ask`;
- the errors that kept their companion away or its saved pack from being read, as a code.

**How much it grows (estimates, not measured):** about 6 MB a year for one busy player without the AI, about 50 MB
with it.

**Set a limit.** In `plugins/Hallonia/config.yml`; files older than this are deleted at each start. 0 keeps all.

```yaml
ai-loop:
  log-days: 30
```

**Remove one person.** Stop the server. In every file of `plugins/Hallonia/decision-log`, delete each line that holds
their player ID. Every line is whole by itself, so the others stay good. Do the same in your backups.

**Show less in the book.** `/companion book` and the book in the pack show each owner their own companion's entries, with
places and with what they asked the AI. Whoever holds a copy of the book can read them too. To leave both out of the book, but not out of the log:

```yaml
companion:
  book-shows-places-and-words: false
```

## Commands

Only `/companion` exists. Everyone can use the first group. There are no permission nodes; the second group is for
operators. The console is told to join the server and run it as a player.

| Command | What it does |
|---|---|
| `/companion follow`, `hold` | Follow you, or stand still. Either sets aside the job in hand. |
| `/companion come` | Brings the companion to you. |
| `/companion backlog` | Lists the jobs set aside. |
| `/companion resume` | Goes back to the oldest job set aside that is within 16 blocks of you. If the one set aside is further off, it tells you where it is. |
| `/companion drop` | Forgets the jobs set aside. |
| `/companion skin <choice>` | `own` copies your skin. Built in: `alex`, `ari`, `efe`, `kai`, `makena`, `noor`, `steve`, `sunny`, `zuri`. Any other word is looked up as a player name. |
| `/companion pack` | Opens its pack. Right-click the companion does the same. |
| `/companion trade` | Opens the request screen: what it can make from its pack. Sneak and right-click does the same. You must stand within reach of the companion; the screen closes if you walk away. |
| `/companion craft <item> [count]` | Makes an item from its pack, by game id. Needs a crafting table within 8 blocks if the recipe asks for one. |
| `/companion smelt <item> [count]` | Smelts at a furnace within 8 blocks. |
| `/companion gather <wood\|crops> [count]` | Fells trees or harvests ripe crops within 16 blocks of you. A count from 1 to 256; 8 if you give none. |
| `/companion hunger` | Reads its food, saturation and health. |
| `/companion ask <words>` | Sends your words to the AI app. With no AI attached it says so and keeps nothing. |
| `/companion book` | Tells you the newest entries of your companion's Book of Life: jobs that ended, deaths, returns, errors and what you asked the AI. The whole book is in the last row of the companion's pack: left click takes a copy, right click reads it. Pages 4 to 9 are yours to write on. |
| Operators only: `swing`, `pose <pose>`, `hunger <0-20>`, `hunger give <food>`, `kit`, `fresh`, `mob <type>` | Test commands. `kit` puts on the iron kit and gives 8 bread, but no bread if the pack already holds some. `fresh` makes the companion as new, with full health and food; its pack and what it wears and holds stay, and no kit is given. `mob` spawns a mob and sets a peaceful world to easy. |

## The AI port

It is off. With no `config.yml`, or with no `enabled` line, nothing listens and the log says how to switch it on.

To switch it on, stop the server, create `plugins/Hallonia/config.yml` and put this in it:

```yaml
ai-loop:
  enabled: true
```

Start the server. The log then says `HALLONIA|ai-loop|listening|127.0.0.1:25580`. Other keys, such as `port` and
`owner`, are in [the AI loop settings](../spikes/body-paper/README.md#ai-loop-endpoint). The file is read once, at start.

It answers on the server's own machine only, at `127.0.0.1`, and it asks for no password or token. So any program on
that machine can read the companion's state and your request words, and can send it the orders `follow`, `hold`,
`gather` and `resume`. Do not switch it on on a machine where you do not trust every program that runs
([decision 7](decisions/0007-ai-endpoint-loopback-no-token-for-epic-0.md)). The Claude Code package that drives it is
in the repository's folder `ai/claude-code`, not in the jar.

## Protected land

A companion is meant to do only what its owner may do. Other plugins are asked in the owner's name, with the events
of a player ([decision 14](decisions/0014-other-plugins-are-asked-in-the-owners-name.md), Proposed).

- Using a furnace, and its screen
- Breaking blocks and planting (trees, crops)
- Picking up items, on gather and harvest jobs
- Sleeping in a bed

The game's own limits for you hold for your companion too, by your game mode at that moment:

| Where or when | What your companion does |
|---|---|
| Inside the spawn protection of the server, if the server has an operator and you are none | Uses, breaks and plants nothing, crafting tables among it |
| You are in adventure mode | Uses blocks. Breaks only what the item in your main hand may break, and plants only a seed that may be placed on that ground |
| You are a spectator | Uses, breaks, plants and picks up nothing |

On its way to you, to a bed or to drops on the ground your companion opens wooden doors and fence gates, and closes them
behind it; also one that you opened, went through and left open. It asks for you first, as if you had clicked the door.
Iron doors, copper doors and trapdoors stay shut.

| When | What your companion does at a closed door |
|---|---|
| You may not open it | Leaves it shut, looks for another way and, with none, tells you once: "Ranger may not open a door on the way to you: this place is protected, or you may not build here. They wait at 10 64 20." It asks about that door again after five minutes, or at once after `/companion come` |
| You hold a golden shovel or a sign, in either hand | Waits there and says nothing, as a click with one of these can claim land or place the sign. It goes on as soon as you put it away |
| You are offline, in another world or a spectator | Leaves it shut, and waits |

Not in 0.1.0: there a closed door or fence gate is a wall to a companion. The doors passed the automatic checks on
a test server; nobody has played them yet.

Three refusals in one gather job end the job, and the owner is told once. A bed that is refused is left alone until
the owner gets up, and nothing is said of it.

It ran beside one real protection plugin (GriefPrevention) in one play by an AI agent, which passed 12 of the first
23 [manual cases](manualTest_protectedPlaces.md), one of them (PP-09) only on its second try; the beds and four others
were not run, nor were the seven cases added since for the game's own limits and for doors. Treat protected land as not
proven ([HAL-DEF-32](known-issues.md), open, High).

## Good to know

From a play of the normal start by an AI agent ([the run](manualTest_normalStart.md)).

- **A new companion has nothing.** Open its pack (right-click it). The window has slots for armour, the main hand
  and the off hand: put a sword and a shield there. Put food in the pack rows. An operator can give the iron kit with
  `kit`, as often as they like; the 8 bread come only if the pack holds none. A player who is no operator cannot.
- **Jobs.** `gather` takes only a tree it can take whole, so it can bring more logs than you asked for. A tree of 7
  or more logs is left standing, and the companion says so. `follow` sets a job aside and `resume` sends it back.
- **A row on the request screen places the order at once.** There is no second click.
- **Fuel.** At a furnace it may burn planks although coal is in the pack.
- **Food.** It may eat rotten flesh. The item in the pack's bottom-right slot that looks like food is a gauge of its
  food level, not food.

## Limits you may notice

| What you may notice | Number |
|---|---|
| After a log-out or a stop it comes back with its pack, what it wears, its health and hunger, and it follows. The job in hand, the jobs set aside, hold, potion effects and a skin set by command are lost. | LIM-5 |
| Potion effects are lost when a body is replaced. | LIM-1 |
| Hoglins, breezes, creakings, piglins and wardens do not hunt a companion. | [normal start design](design/normal-start.md) |
| A blast or an arrow meant for someone else is not seen as an attack on the companion's owner. | LIM-15 |
| If the server crashes, an item that moved between the pack and the world can be there twice or be gone. | LIM-19, LIM-17 |
| On the request screen and in the lines of a job set aside, items are shown by game id, such as `oak_planks`. | HAL-DEF-11 |
| Monsters are not switched off. A creeper that hunts a companion can break blocks near its owner. | [normal start design](design/normal-start.md) |

All numbers are in [known-issues.md](known-issues.md).

## What has been played

At this commit:

- The normal start, which is what this jar does: [11 of 12](manualTest_normalStart.md) in a copy of a played world,
  which is what the plan asks for; NS-06 (the full movement test for hunger) was inconclusive. No person has played
  it. An AI agent went through the cases on 2026-12-30, on the owner's word, with `main` at 930f2a5c, version 0.1.0;
  NS-10 was played with Claude Code and the plugin of `ai/claude-code`. The release's jar is a later one:
  the spawn's protection and the owner's game mode came after that play. An earlier run in a new world does not count.
- Protected places: [12 of 23](manualTest_protectedPlaces.md), one of them (PP-09) only on its second try, with GriefPrevention
  16.18.8, played by an AI agent on 2026-12-30: one inconclusive, 10 not run (PP-04, 05, 14, 16 and the six bed cases).
- Hunger and eating: [0 of 42](manualTest_companionHunger.md).
- An hour of an AI playing: [0 of 4](manualTest_theHour.md).
- Earlier builds, started as the project's demo and not as a normal start, were played in a client: the
  [body](manualTest_companionBody.md) plan has 33 cases passed of 138, [crafting](manualTest_companionCrafting.md) 23 of 50,
  [gathering](manualTest_companionGathering.md) 35 of 58 and [the AI's orders](manualTest_aiLoopOrders.md) 14 of 15.
- The saving of packs was not seen by a person ([HAL-DEF-21](known-issues.md)).
- What a machine has run: the project's headless checks on a test server, 794 of 798 passing in five of five runs, with
  4 known gaps listed ([HAL-DEF-32](known-issues.md), server run 155). The same run started the server
  the way you do and found no difficulty changed, nobody made an operator and the AI port closed.

## When a companion does not come

The server's log has one line for it: `HALLONIA|error|<code>|<where>|<cause>|do: <what to do>`. Do what it says after
`do:`. With a code other than `unknown` the cause is known, and no stack trace is needed. `unknown` is anything else:
its stack trace is in the log once, near the line. The line is a warning or an error of the log, never information.
Every code is in one table in the code,
[KnownError](../core/src/main/java/dev/hallonia/spike/core/KnownError.java). (Tested on Paper in server run 193,
2027-01-01: the lines `unknown`, of a join, `body-refused` and `earlier-body`, each as a warning. Tested by unit tests
only: the line of a server of another version, where a method is missing.)

## Report a fault

Open an issue on [the project's issues page](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues). Say the
version line from your log (`HALLONIA|build|...`), what you did and what you saw. Post only the log lines that start
with `HALLONIA|`. For an error with the code `unknown`, post its stack trace too: the lines near it that name what was
thrown, and the lines below that start with `at` or `Caused by`. First take out player names, addresses and folder
paths, in the stack trace as well. Do not post `server.properties`, the decision log, or a whole server log. Do not post a password, token or key; if one leaks, see [SECURITY.md](../SECURITY.md).
