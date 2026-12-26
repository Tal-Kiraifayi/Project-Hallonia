# What a companion keeps when it goes away, and how it comes back

- **Status:** Proposed. A design page with evidence; no product code. Nothing here was run.
- **Answers:** issue [#426](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/426). Known today as LIM-5
  ([known issues](known-issues.md)); the exception is #270 (a second login); HAL-DEF-16 gave the rule that a recovery
  must not lose what a companion holds.
- **Read at:** `c7b571f5` (main), and the leave after the AI app was closed on `c53bb998` (pull request #424, a
  draft). Facts about our code are Verified by reading. Paper classes are in
  `spikes/body-paper/src/main/java/dev/hallonia/spike/paper/`, the mod's in
  `spikes/body-neoforge/src/main/java/dev/hallonia/spike/`, the core's in
  `core/src/main/java/dev/hallonia/spike/core/`.
- **Outside sources** are in section 9, each Verified (the source was read on 2026-12-26) or Hypothesis. Paper's
  were read on its `main` branch and its current pages, not pinned to 26.3.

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
| `/companion fresh` [f] | Lost; a new kit | Full | New | Forgotten | Given back | Not touched |
| New body after trouble [r] | Kept | Kept | Kept | Paused, kept | Woken | Same place |
| New companion after trouble [x] | Handed over | Kept | Kept | Forgotten, owner told | Woken | Same place |
| Death [d] | Kept | Full on return | Full, 5 saturation [h] | Forgotten | Given back | Returns at home |
| Server stop, plugin reload [t] | Lost | Lost | Lost | Forgotten | Given back, saved [o] | Forgotten |
| Server crash [n] | Lost | Lost | Lost | Lost | Mark undone later [m] | Forgotten |
| Owner changes world [g] | Kept | Kept [v] | Kept | Paused, kept | Woken | Waits where it stood |

After a loss, the next join makes a new companion: full health, new hunger, a new kit.

- [a] `DemoMode.java:403-413` calls `CompanionSession.java:183-185`; `leave` 226-235; `takeOut` 389-404;
  `DemoCompanion.java:461-470` (`remove`).
- [k] The kit and rations are given in the constructor, `DemoCompanion.java:164-167`, on every join and every
  `fresh`; `CompanionPack.java:176-190`.
- [w] `Workload.java:436` (`forgetAll`), called first in `remove`, `DemoCompanion.java:464`. [p]
  `CompanionSession.java:80` and 233; the rule is `JoinRule.java:10-33`.
- [s] `DemoMode.java:395-400` and 408-409; `CompanionSession.java:200-215`; the limit at a tick, 246-251; the
  re-bind, 123-130.
- [u] `DemoCompanion.java:480-490` (`pause`): the meal's food goes back into the pack, the errand is paused.
- [l] On `c53bb998`: `DemoMode.java:396` (`leaveFor`) closes the screens, then takes the owner's ordinary leave.
- [c] No command brings it back: with no companion every word answers the help text, `CompanionCommand.java:98-101`.
  Only the next login makes one, a new one with a new kit, at the kept place if that is still good.
- [f] `DemoMode.java:387-389`; `CompanionSession.java:159-173`.
- [r] `BodyPresence.java:242` (`remakeInPlace`); the companion object stays, so all it has stays.
- [x] `CompanionSession.java:289-312`; `CompanionReplacement.java:34-45`; `DemoCompanion.java:182` and 195-203. This
  is the one path today that moves a pack; what the new pack does not take is dropped beside the owner. Its rule
  is the one to keep: nothing lost, nothing doubled, the owner told.
- [d] `DemoCompanion.java:721-731` (`lettingGo`) does not touch the pack. That the dead body drops nothing of what
  it wears is read for the mod (`IronKit.java:114-115`) and a Hypothesis on Paper; if it did, the next body,
  dressed from the pack, would wear the same items a second time.
- [h] `Respawn.java:130-134`; full health, `KeptHealth.java:7-8`. [v] `KeptHealth.java:10-28`.
- [t] The plugin's stop, `SpikePlugin.java:132-136` (headless source set), `DemoMode.java:363-371`,
  `CompanionSession.java:319-324`. A reload is a stop and a start. [o] The worlds are saved after it, 138-139.
- [n] Nothing runs. The body is never written to a save (`CompanionBody.java:34`); one found saved is removed
  (`SavedBodies.java:54-65`).
- [m] The bed's mark is in its chunk's saved data (`WorldBeds.java:25-29`) and is undone at the next start or as
  its area loads.
- [g] No handler for a change of world. The body stands (`FollowSteering.java:117`) or goes with its area
  (`BodyPresence.java:368-384`, `DemoCompanion.java:703-720`); `/companion come` fetches it.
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
- **Size, and what an operator sees.** A: nothing. B: a few kB in each player's file, which follows every tool
  that copies or resets a player. C: a body standing in the world. D: one file a player, easy to read and easy
  to forget in a backup.

What decides it is whom the pack trades with. The owner puts items in and takes them out, by hand or on the
request screen; that is the one move a player can repeat on purpose. Only B has both sides of that move in one
file, written in one step (S3), so no crash and no restored backup can leave an item on both sides or on neither.
C and D both put the pack in another file than the owner's inventory. The game has the same answer for the same
need: the ender chest is in the player's file (S9).

B's weak side: a player's data cannot be written while they are offline (S1). Today that costs nothing, since a
companion changes its pack only while its owner is online (it is not ticked during the second-login wait,
`CompanionSession.java:246-251`). A companion that works while its owner is away, a later epic, would need
option C's first form and a new decision.

## 4. Ways items could be doubled or lost (question 3)

The rule that closes most of them: **one copy has the word.** While a companion is in the session its pack in
memory has the word, and the stored copy is written again in the same tick as every change. When it is not in the
session the stored copy has the word, and a companion is made from it, never beside it.

1. **The kit given again** on a join or `fresh`. Closed: the kit is given only when the owner has no record.
2. **A pack both kept and dropped or handed over.** Closed by "kept" (section 8, question 1): nothing moves.
3. **The owner takes an item out, the stored copy is older, a crash follows.** Closed: written in the same tick.
4. **A restored world beside a newer file of ours.** Closed: there is no file of ours.
5. **A click on a pack screen after the companion left.** Closed: the screens are closed first, as #424 does.
6. **A second login:** the new login reads the copy saved at the quit. Closed if the pause comes first and the
   write after it, inside the quit handler (S10), and later writes go to the new login.
7. **The record cannot be read** (a game downgrade, S2b, or a damaged file). A loss if we wrote over it. Rule:
   leave it as it is, make no companion, tell the owner and the log.
8. **The owner dies.** Paper: Hypothesis that a player's container outlives death. Mod: lost unless the
   attachment is marked to be copied on death (S6).
9. **The companion picks up, breaks, crafts or smelts, then a crash.** Open, as for any player: the chunk and the
   player's file are saved at different moments (S4), so an item can be in both or in neither.
10. **Overflow dropped beside the owner at a replacement.** Open, as window 9; it also despawns after 5 minutes.
11. **An operator copies, resets or edits a player's file,** or has the saving of players off (S3). The pack
    follows the file, as the ender chest does; a reset player gets a new kit.
12. **Until slice 2: a quit, a stop or a crash while a companion is away.** A loss, as LIM-5 today.

Windows 9 and 10 are the game's own; a player and an operator know them from their own inventory.

## 5. As a player and as a server operator

- **A player** compares with four things. A tamed pet stays in the world and can die while you are away (Hypothesis: not read in a source). A chest
  stays where it is and anyone can open it. An ender chest follows you and nobody else can reach it. Your own
  inventory drops when you die. A companion's pack today is none of these: it vanishes. With option B it is the
  ender chest: yours, safe, wherever you are. A player expects the companion to come back as it went: same
  armour, same wear on the sword, same hunger.
- **An operator** expects four things: a backup of the world folder is a whole backup; removing a plugin leaves no
  bodies and no broken chunks; nothing can be used to make items from nothing; one command shows what a player's
  companion holds. B gives the first three. The fourth is not in the first slices.

## 6. How it comes back (questions 4 and 5)

- **When:** at the AI app's next contact, and on the owner's `/companion come`; at the next login as today.
- **Who may:** the owner, for their own companion only; the AI app, only for the companion it drove when it left.
  Nobody else, and no operator command in the first slices.
- **Where:** beside the owner, by the join rule's "near the owner" (`JoinRule.java:27-30`). Not where it stood:
  the owner may be far away by now.
- **What the AI app is told:** that the companion left and why, on its next call; then the usual first event with
  the snapshot, in which the pack, health and food are what they were and no job is in hand.
- **Silence is not proof** (question 5). The game cannot tell a closed app from one that is thinking, or from a
  short network fault. So the leave will sometimes be wrong, and it must be built so that being wrong costs
  little: nothing is lost, and the next contact undoes it without a question to anyone. That is the main reason
  for "kept" and for "comes back when the AI app talks again". What a wrong leave still costs is the job in hand.

## 7. Recommendation (Proposed)

Keep the pack, "the kit was given", health and hunger in the owner's own saved data (option B), written in the
same tick as every change, and make every arriving companion from that record. Build it in two slices, the first
with no stored data at all.

**Slice 1: a companion that leaves by itself is put away, not ended.** On top of #424. Its body leaves the world;
the companion object, with its pack, health and hunger, stays in the session in a third state beside "here" and
"waits for a second login". It is not ticked. The AI app's next contact or `/companion come` puts a body beside
the owner. Work in hand and backlog are forgotten and the owner is told. It adds no file and no window of
section 4 but number 12.

- Changes: the core's `CompanionSession`, `SessionMember` and `SessionListener` with unit tests; on Paper
  `DemoCompanion`, `DemoMode`, `CompanionCommand` and the loop's adapter; `known-issues.md` and the loop contract.
  About 12 files with the checks. The mod: Not built.
- Server checks that prove it: (1) after the count, with a named item in the pack and the owner online, the body
  is gone, no item lies on the ground and the session still holds the companion; (2) a new contact brings the same
  companion within 16 blocks of the owner with the named item in its slot, the same food level and health, and
  one sword, not two; (3) `/companion come` does the same with no AI app; (4) the owner quits while it is away:
  an ordinary leave, nothing left in the session.

**Slice 2: the stored record.** A port in the core (keep, take, "kit given") with the rule of section 4; on Paper
the player's container, items written with `ItemStack.serializeItemsAsBytes` (S2); a join makes the companion from
the record; `fresh` follows the owner's answer to question 4. About 8 files. Proof: unit tests for the rule; a
headless check that items come back equal from their bytes; a played case over a quit, a stop and a restart,
because the checks' stand-in player has no player file (`StandInPlayer.java:19-31`). This ends LIM-5 for the
pack, health and hunger.

**Left out:** work in hand and backlog across any leave; the mod (it has no pack yet; when it has, a player
attachment copied on death, with our own version number); a companion that works while its owner is offline;
an operator's command to look into a pack; moving a pack between servers; the kept place across a restart.

**Standards:** the player's own data is the game's pattern for the ender chest, and the item bytes are Paper's
own serialiser (both adopted); `KeptIdsFile`'s file pattern is not reused, for the reason in section 3.

## 8. Questions for the owner

1. **When a companion leaves by itself, what happens to its pack?** (asked on 2026-12-26; "We need a spike for this")
   - *Kept for its return (recommended).* It comes back wearing and carrying exactly what it had. Nothing can go
     missing or appear twice.
   - *Handed to you.* Its items land in your inventory; what does not fit falls at your feet and is gone after
     five minutes.
   - *Dropped where it stood.* A pile on the ground, maybe far from you, gone after five minutes.
2. **How does it come back?** (asked on 2026-12-26; "Part of proposed spike")
   - *When its AI app talks again, or when you type `/companion come` (recommended).* Usually it just walks up
     again; you can also call it yourself.
   - *Only when you call it.* It stays away until you type the command.
   - *Only at your next login.* You play on without it until you log out and in.
3. **When its AI app has been silent for 200 seconds, what should you see?** Your ruling of 2026-12-25 says it
   leaves; this asks whether that is still what you want, now that leaving loses nothing.
   - *It leaves and comes back later (as ruled; recommended with answers 1 and 2 as above).* It is gone from the
     world and cannot be hurt.
   - *It stays beside you and follows, without new orders.* You keep the help and the pack; it does nothing clever.
   - *It sits down and waits where it is.* You can see it and open its pack; a monster can hurt it.
4. **`/companion fresh`: what happens to the old pack?** Today it is destroyed and a new starting kit is given.
   - *The new companion keeps the old pack; no new kit (recommended).* Fresh mends a stuck companion and gives
     no free iron.
   - *The old pack is handed to you and the new one starts empty.* You sort it out yourself.
   - *As today.* What it carried is gone; each fresh is a new set of iron armour.

## 9. Outside sources

Paper's source is <https://github.com/PaperMC/Paper> (`main`); its pages are under <https://docs.papermc.io/paper/>;
NeoForge's are under <https://docs.neoforged.net/docs/datastorage/>. All Verified unless a line says Hypothesis.

- **S1.** Players, entities, chunks, worlds and items have a persistent data container; an offline player's is
  read-only. Paper's page `dev/pdc/`.
- **S2.** `ItemStack.serializeAsBytes` and `serializeItemsAsBytes` store the game's data version; reading gives items
  "migrated to this version of Minecraft if needed" (`paper-api`, `ItemStack.java`). **S2b, Hypothesis:** reading
  bytes written by a newer game version fails; no source found.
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
  `MinecraftServer.java.patch`.
- **S12.** Paper writes an entity's container into that entity's own saved data, under `BukkitValues`
  (`CraftEntity.java`, `storeBukkitValues`, called from the entity's save in `Entity.java.patch`); NeoForge writes
  an entity's attachments the same way, under `neoforge:attachments` (its `Entity.java.patch`, branch `1.21.x`,
  and `AttachmentHolder.java`). For a player that is the player's file. The recommendation rests on this row;
  that it holds on 26.3 as on the branches read is a Hypothesis until a played case shows it.
