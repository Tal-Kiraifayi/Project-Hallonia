# Doors and gates: design

Status: **built on Paper, Tested (GitHub server run 166 at c7d18158, 2026-12-31); NeoForge: built, Tested
(GitHub run 53077029701, 5 of 5, 2026-12-31).** All four steps of section 6 are written. Nobody has played it.
The ruling in section 1 and the answers of 2026-12-31 below it are the owner's. Of D9 only two decisions are the owner's
and Confirmed (2026-12-26): that the companion closes a door the owner left open, and the 30 seconds. Every other
decision in section 4, and every other reading in D9, is Proposed. Issue 45.

Sections 2 and 3 describe the state before the change. Repository lines are read on `main` at `6edfaf8a`. The game's
rules are read in its decompiled source, 26.1.2 and 26.3 (the version the Paper plugin builds against), named by class
and method. Anything not read or not tried is marked "not verified".

Short names: `core/` is `core/src/main/java/dev/hallonia/spike/core/`, `paper/` is `spikes/body-paper/src/main/java/dev/hallonia/spike/paper/`, `neoforge/` is `spikes/body-neoforge/src/main/java/dev/hallonia/spike/`.

## 1. The ruling

Owner, 2026-12-06, "Yes to all.", to this ruling as it was put: "Doors and gates: open and close behind it; wooden doors and fence gates only." (`docs/player-heuristics.md:393`)

It fits heuristic N1, "Doors and gates are closed behind you" (`docs/player-heuristics.md:133`), and F3 for a fenced farm (`docs/player-heuristics.md:94`).

Owner, 2026-12-31, on buttons, all Confirmed:

- "companions open doors and fence gates on their way to you and close them again." "Iron doors and trapdoors stay
  shut."
- The sentence at a protected door: "Ranger may not open a door on the way to you: this place is protected, or you may
  not build here. They wait at 10 64 20."
- A refused door may be asked about again after five minutes; "/companion come makes it ask at once."
- Companions wait at closed doors while the owner holds a claim tool or a sign, and go on as soon as it is put away.
- Companions open doors on every walk that goes round, also to a bed and to drops on the ground.

## 2. Before the change

| Fact | Where |
|---|---|
| The core asks one port, `Terrain`, where a body can stand. "A closed door or gate" is a place it cannot | `core/Terrain.java:17-20` |
| The search drops every step the terrain rules out. It cannot tell a door it could open from a wall | `core/WayFinder.java:113-126` |
| On Paper a closed door of any kind is a wall by a test of its own, since its thin shape alone would let a body through | `paper/world/BlockTerrain.java:53-55`, `paper/world/BlockTerrain.java:345-348` |
| A closed fence gate is a wall by its shape: 1.5 blocks tall | `paper/world/BlockTerrain.java:112-117` |
| The NeoForge mod restates the same rules in `LevelTerrain`. It had no walker, so nothing there would open a door | `neoforge/LevelTerrain.java:306-308`, `spikes/body-neoforge/README.md:273` |
| `WayRound` walks straight while the next step is allowed, and searches when it is not | `core/WayRound.java`, `straight` (moved from Paper; the line numbers were of the old file) |
| A step the body was stuck on is left out of the searches for 200 ticks | `core/StuckSteps.java:17` |

So an owner in a house with one closed door cannot be reached, and the companion says that it cannot find a way.

## 3. What the game does

The game has this behaviour already: villagers open doors on their way and close them behind them. This design takes its rules over where they fit.

| Rule of the game | Where |
|---|---|
| A closed door that the body may open is planned through at no extra cost. No diagonal step ends in it or has it at a corner; one that starts in it is not ruled out | `PathType.WALKABLE_DOOR`, `WalkNodeEvaluator.isDiagonalValid` |
| The door is opened when it is in the cell the body comes from or the one it goes to. One in the cell it comes from is remembered even if it stood open; one in the cell it goes to only if the body opened it | `InteractWithDoor.create` |
| A remembered door is closed once it is in neither cell. It is left open, and forgotten, if it is 3 blocks or more from the body, or if another mob of the same kind less than 2 blocks from it has it in its own last or next step. That one can close it, but need not: it may turn back | `InteractWithDoor.closeDoorsThatIHaveOpenedOrPassedThrough` |
| A mob looks at the doors on every tick while its next step stays the same, and up to 20 ticks later when it changes. So it opens a door again that was shut in front of it | `InteractWithDoor`, `COOLDOWN_BEFORE_RERUNNING_IN_SAME_NODE` |
| Opening by hand moves one leaf only. The other leaf of a double door stays as it is, and no door closes by itself | `DoorBlock.useWithoutItem` |
| Redstone moves a door only when its power changes. In between, a hand can open and close a wired wooden door | `DoorBlock.neighborChanged` |
| A gate opened from the side it faces turns, so that it swings away from the player | `FenceGateBlock.useWithoutItem` |
| Which doors are wooden: the block tag `wooden_doors`. It holds the bamboo, crimson, warped and poplar doors, and no copper or iron door. Gates: the tag `fence_gates`. A villager also opens copper doors: its own tag, `mob_interactable_doors`, holds both | The game's data, 26.3 |
| When a villager opens a door, Paper raises `EntityInteractEvent` for it and leaves the door shut if a plugin cancels. It raises nothing for the closing | [Paper's patch to `InteractWithDoor`](https://github.com/PaperMC/Paper/blob/28f8027abbe02be5d3dff1b322c6fadbccb4d658/paper-server/patches/sources/net/minecraft/world/entity/ai/behavior/InteractWithDoor.java.patch) |

The game's mobs open no fence gate. For gates the ruling goes further than the game, and the door rules are used for them too.

## 4. Decisions

### D1. Planning a way through a door

**The search runs on the terrain "as if opened": a closed wooden door or fence gate is read with its open shape. The straight walk keeps the terrain as it is today.** There is no extra cost.

- The straight walk still stops at a closed door, so a search follows and the body goes through on a route.
- The core search does not change. Each adapter gives a second terrain, the one as if opened. It is told which doors to read as they stand: those that were refused to this body (D3). On Paper the open shape comes from a copy of the block's data, set open, and its `getCollisionShape`: no block is changed to ask. An open leaf then stands in the way at the side of its cell, as it does in the world, so a body does not plan to walk through it from the side.
- **No diagonal.** The terrain as if opened answers no to a diagonal move (`Terrain#hasRoomAcross`) when a closed door or gate is in either cell or at either corner. The rule sits there because only the adapter knows what is a door. The game does not ask about the cell a step starts in; that is added here, so that a body leaves a doorway straight.
- **Only a door with a floor under it is read as open.** `DoorsOnTheWay` opens the door at a body's feet. A gate over another gate, or alone at the height of a head, has no floor to stand on under it, so it is read as it stands, a wall. A floor is half a block or more, as a slab, a dirt path or farmland: the feet are then in the floor's own block, and the gate in the cell above them is the one that is met. Water counts as well, where a body floats, so a gate over water is read as open.
- Not chosen: a new question on `Terrain` and a cost for doors. The game does without a cost, and heuristic M2 says to take the door.
- Not chosen: opening only what is on the straight line. It fails in a house with a turn in it.

### D2. Who decides and who acts

**Two small classes in the core decide from plain values.** `DoorsOnTheWay`, one for each body, says when to open. `OpenedDoors`, one for the server, keeps every door that a companion opened and says when to close it. **A port, `Doors`, acts:** is there a closed one here that a hand may open, open it, close it, what stands at this place now, which players are near it, and is the space free that it would fill when closed. Paper writes the port with the behaviour. The NeoForge mod writes it when it has a walker (`docs/shared-core-design.md:56`).

- Not chosen: the rule in the Paper adapter. It would be written again for NeoForge.
- Not chosen: the errand. Following is no errand, and needs doors most.

### D3. When it opens and closes

Two cells matter on each tick, **From** and **To**. On a route they are the two cells of the step it is on. Walking straight, they are the cell it stands in and the next one on the line to its leader. Standing still, there is only From.

**Opening.** Only on a route. A closed door in From or To of its present step is opened. Walking straight or standing still, a body opens nothing: a closed door stops the straight walk, the search follows (D1), and the route opens it. So a companion that waits beside a door leaves it alone.

**A refusal.** Two things count as one: a plugin forbids the opening (D6), or the door is shut again, by redstone, a plugin or a player, while the body is still on the step for which it opened it. `DoorsOnTheWay` remembers the door, by its world and its place: one that a plugin forbade for 6,000 ticks, five minutes (the owner, 2026-12-31; "/companion come" ends it at once), one that was shut again for 200 ticks, the time for which a step that a body was stuck on is left out. In that time this body does not try that door again, from any side, and no event is raised for it. The route is given up and it searches at once, with that door read as it stands: a wall while it is shut, a way if somebody has opened it since. Each body remembers for itself, since a plugin may answer differently for another. As built, the companion remembers and not its body: a new body after a death does not ask again sooner.

**Not now.** A third answer, no refusal: the owner is offline or in another world, or is a spectator, or holds what
a click would use (D6). On the way to a bed it counts as stuck: that bed is left for the round, as its owner's hands may
stay as they are until they get up.
The body stands on its step, nothing is remembered and nothing is told, and it looks again on the next tick.

**What is told.** The line of a protected door comes in place of "cannot find a way" when a search ends with no way and
came as far as a door that was forbidden and is still shut; and in place of "cannot keep up" when its owner is beyond
one search's reach and such a door is why it gets no nearer. It is said once until the companion has reached its owner.

**Refused in the doorway.** If the body stands in the door's cell when it is shut, that cell is no place to stand, and the walk back of today takes over: to the cell it last stood in, if a body can stand there, else to the nearest it can get to (`paper/WayRound.java:342-355`). Neither is sure to get it out. The remembered cell may lie across the leaf, since the way to it is not looked at. And the search for the nearest place refuses every way that begins in a closed door's cell (`paper/world/BlockTerrain.java:203-229`). A closed gate is refused by its shape instead: it stands across the middle of its cell, so a body in the middle is in its way from the start, and one at the edge may get out.

So it may stay in the doorway, or press against the leaf, for as long as nobody opens the door. When that time is up it may try the door again, and no more than that: the search then reads the door as if opened, so its cell is a place to start from, and if it finds a route whose step leads through the door, the body opens it and goes on. If there is no such route, because the way beyond is blocked or the search runs out, or if a plugin forbids it again, it stays. The owner can help it by opening the door, or by `/companion come`. This limit is accepted: somebody has to shut the door on the body, or shut it by redstone, in the moment in which it goes through.

- Not chosen: a sweep of its own to get out of a closed door, with the shut leaf's true shape. It is more rules on both platforms for a rare case. To be looked at again if play shows it.

- Not chosen: to leave it to the steps that a body was stuck on (`core/StuckSteps.java`). They are kept by the two cells of the step, so the same door would be tried again from another side.

**Closing.** A door that a companion opened goes into `OpenedDoors`, with the side the companion came from. Each time a companion goes through while it is in the list, the same one or another, the side is set anew, to theirs. Through means that the body goes into its cell on one side and out on another, seen from where it is on each tick, as From and To can lag behind it: who comes near, turns back, or is put elsewhere from the doorway sets no side, and what was seen before its chunk was unloaded does not count. It is closed once nobody has wanted it for 10 ticks in a row. It is wanted by:

- a companion who has it in From or To, or who is on a route, within 2 blocks of the door, with the door further on;
- a player within 2 blocks of it on the side the last companion came from. That player may be about to follow. One who is through already does not hold it open;
  A companion that waits at a shut door ("not now", D3) wants only the cell it stands in, and one that has given up its way the same: neither holds a door open without end;
- anything alive whose body reaches into the space that the closed door would fill: both halves of a door, a gate at its full height. This is asked anew in the tick in which it would close, of every creature and not only of players, by their bodies and not by the middle of them. If the answer cannot be had, the door counts as wanted. So it closes 10 ticks after the body has left.

**Whose door it is.** The list knows a door by its world and its place, a door by its lower half, and keeps the block's data as it was just after the companion opened it. On every tick it compares. If anything in it differs, the door shut, gone, replaced, turned, or its redstone power changed, it leaves the list: somebody else has had a hand in it, and what stands there now is theirs. So a door that a player shut and opened again is not closed for them.

It leaves the list when it is closed, too. While its chunk is not loaded it stays in the list and nothing is done: no chunk is loaded to close a door. It is looked at again in the first tick in which the chunk is there, and in between nobody can have used it by playing. So those ticks count as ticks in which nobody wanted it, and it may be closed in that first tick; but its data, who wants it and its space are asked first, as on any tick.

What cannot be told apart, and is accepted: a door shut and opened again within one tick, and an equal open door put in the same place within one tick or, by a tool, in a chunk that is not loaded. Such a door may be closed though no companion opened it.

The list is looked at on every tick of the plugin, whether or not any companion is there.

A door that stood open and was opened by no companion is not touched, except as D9 says: one that the owner left open.

The 10 ticks keep a door from swinging to and fro when the leader walks to and fro. The number is an estimate, to be set by play.

**What differs from the game.** The list is shared, so that a second companion needs no memory of the first. Only a door that a companion opened is closed, or one that the owner left open and a companion went through (D9); not one it found open otherwise, nor one that somebody else has moved since. Nothing is closed on a body. A player's way cannot be read, so the side they stand on is used. A door that was shut in front of the body is not tried again by that body for 200 ticks after the refusal. The closing waits 10 ticks.

### D4. A stop in between

**The doors are kept in the list, not with a body or an order.** So nothing has to be done for them when an order stops, or when a body dies, is removed, or is put somewhere: that companion no longer wants the door, and it closes 10 ticks later by the same rule. When the plugin stops, every door in the list is closed at once, except one that the owner left open and no companion has gone through (D9), without the 10 ticks, but it is compared, and the space is asked for, just the same. One that somebody else has moved since the last tick is left as it is. One that is not free, or in a chunk that is not loaded, stays open.

- After a crash of the server, every door that is in the list at that moment stays open. That is accepted: it is few doors, those that a companion went through in the last second, that somebody held open, or that an owner left open and that wait for a companion (D9), and a saved list could shut a door that somebody opened since. To be looked at again if play shows it.

### D9. A door the owner left open

Owner, 2026-12-26, on a card. Question: "You leave a door open behind you and your companion follows you through.
Does the companion close it?" Answer: "Yes, close it". The option read: "It closes doors behind you as well; the
design changes before part 2." Status: Confirmed. It changes the line of D3 that said that a door which no companion
opened is not touched, for the case below only.

**Covers:** a door or gate that the companion's OWNER opened, went through and left open, which a companion that follows
that owner then goes through. It is closed as D3 closes a door a companion opened: once nobody has wanted it for 10
free ticks after the exit: the tick in which the companion is out of the doorway on the other side is not one of them. Until then it is kept as it is and
not closed, even if the owner has gone on.

**What the owner decided, and what is the PO's reading.** The owner decided the close itself (above) and the time: card
of 2026-12-26, question "You leave a door open and no companion of yours comes through it. After how long does the
companion stop caring about that door and leave it open for good?", answer "30 seconds". Everything else in this
section is the PO's reading, reversible and open to the owner's veto: that only a companion of that owner counts, that
it must follow, that it must go through and not only come near, that the wait is dropped after 20 ticks without a follower
of that owner, and that each leaf is a door. The reasons are the PO's: a companion that follows is seconds behind, or has
been moved to the owner by the leash (Hypothesis).

**What arms the closing.** A real passage, not an intent. The class already sees a body go into the doorway from one
side and out of it on another, from where it is on each tick. Only that, by a companion following this owner, ends the
wait. A companion that sets the door as its To and turns away, or turns back inside the doorway, does not. An owner's
companion on an errand, another player's companion, or one that follows nobody, does not.

**Following is asked at the exit only** (the PO's reading): a companion that enters on an errand and is switched to follow
inside the doorway comes out behind its owner, and counts.

**Who ends the wait.** In the core the companion carries `following`, the id (`UUID`, the core's id type for a body)
of the owner it follows now, empty if none. Filling it only for a following companion is the duty of step 3 of
section 6; the core does not judge what following is.

**The wait ends by itself.** After 600 ticks (30 s, `OpenedDoors.WAIT_FOR_A_COMPANION_TICKS`, the owner's own number)
with no passage (an exit on the 600th tick still counts: the exit is handled first, then the expiry), or after 20 ticks in a row (`OpenedDoors.NO_FOLLOWER_TICKS`, the PO's reading) in which no
companion follows that owner (the follow ended, or the companion was removed or lost), the entry is dropped and the door is left open, not closed. A later passage arms nothing. A companion missing from one tick's list in the
doorway loses the crossing under way, which leaves the door open, the safe side. Entries of
doors a companion opened are not touched by this. Anyone standing in the doorway holds a door open as in D3.

**Double doors.** Each leaf is its own door (D5). One report for each leaf the owner went through is the duty of
step 3 of section 6. A leaf nobody went through is not reported, so it is not touched.

**Does not cover (today's behaviour stays):** doors left open by other players; doors that were open before, with
nobody seen opening them; doors someone stands in (the space rule holds them open); iron doors; trapdoors. These are
in section 7. Nor a door that a plugin opens a tick or more after the owner's click: at the next look it is still shut,
so the click is forgotten.

**In the core:** `OpenedDoors#leftOpenByTheOwner(place, owner, cameFrom, data)` puts the door in the list as waiting.
The core takes the report; it does not see the owner. A door nobody reports is never in the list. The data
comparison, the space rule, the players' side and D4 are those of any listed door, except that a waiting door is
not closed on a stop.

### D5. Double doors

**Only the leaf in the body's way.** This is what the game does for a player and for a villager. The body is 0.6 blocks wide and fits.

### D6. Protected places on Paper

**The adapter asks `ProtectedPlaces.mayUse` for the door's lower half before it opens, in the owner's name, and leaves
the door shut after a no.** That is a refusal (D3): for five minutes this companion does not ask about this door again.
The spawn's protection and the owner's game mode come with the question ([decision
14](decisions/0014-other-plugins-are-asked-in-the-owners-name.md)).

- **It looks again after the question.** A door that stands open then is gone through and closed behind, also after a
  no: BlockLocker cancels the click and opens the door itself.
- **Nothing is asked while the owner holds a golden shovel or a sign,** in either hand: a click with one could claim
  land or place the sign. The companion waits at the door. Everyday items do not make it wait. Limits: with a stick in
  the main hand GriefPrevention may show the owner a claim; for an owner with the right to use WorldEdit the click may
  set a selection point with a wooden axe, or carry them through a wall with a compass, and WorldEdit cancels it, which
  reads as a no. A claim tool that a server has set to another item is not known.
- **Nothing is asked for an owner who is offline, in another world or a spectator.** The door stays shut and the
  companion waits.

A door that was opened and closed behind the body is no refusal: coming back at once, it asks again. Nothing is raised
for the closing.

- Superseded: the first draft raised `EntityInteractEvent`, as the server does for a villager. GriefPrevention and Towny
  do not judge a mannequin by it.

**On NeoForge** the same order holds, with the mod loader's own event: `PlayerInteractEvent.RightClickBlock` for the
owner's player, after the game's own refusals (`ServerLevel#mayInteract`). Cancelled, or with its `useBlock` FALSE, it
is a no. The event has no way to say that the hand is empty: a listener reads what the owner holds, so the limits named
above for a stick, an axe or a compass are wider there. The tools waited for are Paper's list; no NeoForge mod's claim
tool was looked for. NeoForge's bus passes on what a listener throws: in the question that is a no, and as a door moves
it is logged and the door counts as what the level then says it is. A dead owner is not asked for on either side.

### D7. Which doors

**The tags `wooden_doors` and `fence_gates`, and nothing else.** Copper and iron doors stay walls. The ruling says wooden, and the tag says which doors are. In leaving out copper doors the ruling is narrower than a villager, who opens them. Whether a wooden door is wired to redstone is not asked: a player opens it just the same.

### D8. What is seen and heard

A door opened by the companion must sound and swing as one opened by a player. The game plays the sound and raises a game event in `DoorBlock.setOpen`. Setting the block data through the Paper API does neither, as far as the API's documentation says (not verified by a run). The adapter plays the sound, raises the game event, and turns a gate away from the body as the game does.

## 5. Tests and checks, written first

Each is seen failing before its code is written, in the same pull request.

In the core, without a server:

| Rule | Test of |
|---|---|
| On a terrain where the door cell can be stood in, the way goes through it, and by the shorter way if there are two | `WayFinder` |
| On a route, a closed door in From or To is opened. An open one is not. Walking straight or standing still, none is | `DoorsOnTheWay` |
| Closed after 10 ticks in which nobody wanted it, not after 9; the count starts over when somebody does | `OpenedDoors` |
| Wanted by a companion: in From, in To, further on the route within 2 blocks; not when they stand beside it with no way through it | `OpenedDoors` |
| Wanted by a player on the side the companion came from, not by one on the far side | `OpenedDoors` |
| In the tick in which it would close, the space is not free, or that is not known: it stays open, and closes 10 ticks after it is free. When the plugin stops it stays open; so does one that was changed since the last tick | `OpenedDoors` |
| Shut and opened again by somebody, replaced by another door, or its redstone power changed: not closed. The same place in two worlds is two doors | `OpenedDoors` |
| Two companions in a row, more than 3 blocks apart: closed after the second. The second turns back before the door: closed all the same | `OpenedDoors` |
| A companion comes through the other way, a second one or the same one coming back: a player behind them holds the door, one on the first side does not | `OpenedDoors` |
| A player holds it open and walks away later, with no companion near: closed 10 ticks after | `OpenedDoors` |
| The body that opened it is gone, and no other companion is there: closed by the same rule | `OpenedDoors` |
| A door found open, opened by no companion, and not reported as the owner's (D9), stays open | `DoorsOnTheWay`, `OpenedDoors` |
| A door the owner left open: kept until a companion that follows that owner has gone through it, into the doorway on one side and out on another (not an approach, a turn back, another world, another owner's or a non-following companion; one switched to follow inside the doorway counts), then closed after 10 free ticks after the exit, not 9. The wait ends after 600 ticks, the exit on the 600th still counting, or after 20 ticks in a row without a follower; a gap of 19 keeps it. A stranger's open door is left alone. Shut by somebody meanwhile, or on a stop before a companion came, it is not closed. One a companion opened is not made to wait | `OpenedDoors` |
| A door that is gone or shut meanwhile is forgotten. One in a chunk not loaded is kept, nothing is loaded, and it is closed once the chunk is there | `OpenedDoors` |
| A refused door, or one that is shut again on the same step, is not tried again within its time, 200 ticks for one shut again and 6,000 for one forbidden: not on another step, not from another side, not on a new route. When it is over it is, and at once after "/companion come". Another body may try it meanwhile, and the same place in another world is another door | `DoorsOnTheWay` |
| After a refusal it searches at once, and the search reads that door as it stands: shut, it is a wall; opened by somebody within that time, it is a way | `WayRound` |
| Refused while it stands in the doorway, with no way out: it finds no way, and nothing is opened within that time. After it, with a route whose step leads through the door and nobody forbidding it, it opens the door. After them, with a search that finds no route, it opens nothing. With a cell across the leaf remembered, it gives that up first, and the rest is the same | `WayRound`, `DoorsOnTheWay` |
| A door that a companion opened and that was closed behind them is opened again when they come back at once: that is no refusal | `DoorsOnTheWay` |

On a server, by the same names on both platforms (the one after "come" on Paper only):

| Check | Passes when |
|---|---|
| `way_terrain_opened_wooden_door_is_a_way` | As if opened: oak, bamboo and crimson doors and a gate are passed straight on, not on a diagonal and not through the open leaf from the side. A gate standing free is not passed on a diagonal either. A gate over a slab is passed, and a gate over water, where a body floats. Copper and iron doors, two gates one on the other and a gate at the height of a head are not. No block changed |
| `follow_opens_a_door_its_owner_may_use` | The only way to the owner is one shut wooden door. One question in the owner's name, the body reaches them, and the door is shut after |
| `follow_opens_and_closes_a_fence_gate` | The same with a gate. It opens away from the body, and a listener for the game event hears one opening and one closing |
| `follow_leaves_copper_and_iron_doors_shut` | The body says that it finds no way |
| `follow_opens_one_leaf_of_a_double_door` | The other leaf never moved |
| `follow_leaves_a_cancelled_door_shut` | A listener cancels: the door never opens, one question in 300 ticks and three searches or more, and the owner's sentence once |
| `follow_asks_again_at_a_refused_door_after_come` | Refused with the owner 45 blocks off, who reads the sentence of a protected door; then allowed, and brought by "come": it asks again at once and goes through (Paper) |
| `follow_goes_through_a_door_a_plugin_opened_itself` | A listener cancels and opens the door: gone through, and shut after |
| `follow_waits_at_a_door_while_its_owner_holds_a_tool` | No question while a golden shovel or a sign is held; goes on with a stick and a wooden axe in the hands instead |
| `follow_leaves_a_door_shut_while_its_owner_is_away` | No question and no sentence while the player is in another world, nor while they are a spectator, nor, on NeoForge, while they are dead; goes on once they are back in survival |
| `follow_leaves_a_door_shut_while_its_owner_is_dead` | No question and no sentence while the player is dead; goes on once they are alive (Paper, Tested in server run 170; on NeoForge in the row above) |
| `door_its_owner_left_open_is_shut_behind_the_companion` | D9, with an owner who clicks the door and walks through |
| `door_closed_when_the_body_goes` | Shut 10 ticks after the body was brought to its owner (on NeoForge: after its owner left), and at once when the plugin stops. A death and a removal are in the unit test only: they end in the same rule, no companion there |
| `follow_leaves_a_door_shut_whose_use_a_mod_denies`, `follow_leaves_a_door_shut_beyond_the_worlds_border`, `follow_leaves_a_door_shut_whose_question_throws` | NeoForge only. The other ways to a no: `useBlock` FALSE, the game's own no before any mod is asked, and a listener that throws. As for the cancelled one |
| `follow_shuts_a_door_though_a_listener_throws` | NeoForge only. A listener throws as the door opens and as it shuts: gone through, and shut after |
| `door_does_not_close_on_a_body` | An animal stands in the doorway: the door stays open, and shuts 10 ticks after it is gone |

The sound is heard only in a client, so it is a case in the manual test plan.

The checks of today, `way_terrain_closed_door_is_a_wall` and `way_terrain_closed_gate_stops`, stay: the terrain as it is still calls both a wall.

## 6. Order of work

Steps 1 to 3 are written, the first alone and the other two in one change. The walks to a bed and to a drop on the
ground, which go round as following does, open doors too (the owner, 2026-12-31); the work walks that go straight open
none.

First, issue [#125](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/125): the way round moves to the core and is given its terrain. Until then a second terrain would have to be added in every place that builds one.

| # | Pull request | Proof |
|---|---|---|
| 1 | Core: `DoorsOnTheWay`, `OpenedDoors` and the port `Doors`. Nothing uses them yet | The unit tests |
| 2 | Paper: the terrain as if opened. Only its check uses it | The new terrain check; the two of today unchanged |
| 3 | The behaviour, in the core and on Paper, in one change, so that no version opens doors that it does not close (the reports and `following` of D9 are wired here; the adapter supplies the complete roster of companions that follow, every tick, not only those that move or were ticked without fault: the 20-tick grace is the safety net, not the rule). In the core, `WayRound` is given both terrains: the one as it is for the straight walk, the one as if opened for the search. It tells the step it is on and the cells that are still ahead, and searches again after a refusal. On Paper: the port `Doors`, the event, the sound, and every closing of D3 and D4. Heuristics M7 and N1, the architecture description and the manual test plan change with it | The unit tests of `WayRound`; the `follow_…` and `door_…` checks; a walk through a house and a pen, seen in a client |
| 4 | NeoForge: the same, as slice 3 of [the body there](neoforge-body-design.md). Built, Tested in GitHub run 53077029701 (5 of 5) | The same checks by the same names, but for the one that needs "/companion come", which the mod does not have |

## 7. Open questions

1. Answered: the owner walks through a door and leaves it open, and the companion follows. See D9.
2. Not settled, and today's behaviour stays: a door left open by another player, or one that stood open before and
   that nobody was seen opening, is not touched, also when the owner goes through it. A villager can close a door that it found open.
3. Not settled, today's behaviour stays: a door that somebody stands in. The space rule of D3 holds it open as before.
4. Not settled, today's behaviour stays: iron doors stay walls (D7), and trapdoors are no door here at all.
5. Whether a companion that is not following (on an errand) may close the owner's door: it does not (D9).
6. Answered by the build: `OwnerPassages` in the core sees the owner go through, from where they are on each tick, and
   reports only a door that the owner opened: they clicked it while it was shut, and it stood open at the next look. That
   is kept until it is shut or they are more than 6 blocks from it. So a door that stood open before (question 2), or
   that another player, redstone or a companion opened, stays as it is. Who follows is told by each companion on every
   tick.

## 8. Standards alignment

| Element | Standard | Disposition | Reason |
|---|---|---|---|
| Opening and closing on the way | The game's `InteractWithDoor` | Adapt | The differences in D3; gates are added by the ruling |
| Which doors | The game's block tags | Adapt | The tags for wooden doors and gates, not the villagers' own, which has copper doors and no gates. No list of our own to keep |
| Asking other plugins | Bukkit's `PlayerInteractEvent`, in the owner's name | Adopt | What protection plugins listen to; Paper's `EntityInteractEvent` for a mob at a door is not judged by GriefPrevention and Towny. Its constructor is internal: [decision 14](decisions/0014-other-plugins-are-asked-in-the-owners-name.md) |
| An owner who cannot be asked | Fail-safe defaults | Adopt | The door stays shut |
| Core and adapters | Ports and Adapters | Adopt | As in the shared core design |
| How close to the game | [Decision record 4](decisions/0004-mechanics-fidelity-by-what-a-player-sees.md) | Adopt | A door is Visible: sound and swing as a player's |

**Measure:** the number of doors and gates that a companion opened and that still stand open, with nobody wanting them for 10 ticks and their chunk loaded, and nothing else having changed them since, at the end of each `follow_…` and `door_…` check. The target is 0.
