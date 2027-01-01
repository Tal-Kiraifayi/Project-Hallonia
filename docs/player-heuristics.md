# Player heuristics: testing, and later driving, a companion the way people play

Rules of thumb for judging a companion as a player would, and for setting up tests the way a player's world really is. Written by Claude for its own use as tester. It is also the first draft of what a companion will need to know when it plays a whole session beside its owner.

- **Asked for by the owner on 2026-12-05,** after run 1 of the gathering plan: "create a markdown file for yourself of a testing instruction set of heuristics that you develop to compare how actual players would be doing this, because this will also be the foundation for the heuristics that we'll have to have when we have you developed into a feature where you're basically running a session of full driving like you're a player companion." The same day: "you're manifesting the bare items to test without actually considering the way a player or the mobs would actually be interacting with things."
- **Read it:** before writing or running a manual case, and before designing any companion behaviour.
- **Version:** 0.14, 2026-12-05. Every heuristic is at status Estimate unless marked otherwise (section 11). L2, L7, L8, L9, D5, N7, M5, T1, T2, T7, F2, V6, V8, X5 and the animal group A1 to A4 are the owner's, and M6 was seen in play. Version 0.2 read L2 as "never break what a player placed"; the owner corrected that the same day, and 0.3 is the corrected reading.
- **Where it comes from, said plainly:** Claude has not played. The habits here are its account of how the game is commonly played, from general knowledge, not measured and not yet checked by a player. Rules of the game (numbers, timings) are from general knowledge of vanilla Java and were not checked against the 26.3 source for this file: check one before a rule is built on it. The owner plays. Where the owner's way differs, the owner's way wins and is written into section 9.

## 1. The stance

A check asks whether the code did what the case says. A player asks whether a friend would have done that. Before any case, answer three questions:

1. **Who is playing, and what were they doing a minute ago?** Nobody types an order into an empty field. They are building a roof, coming home at dusk, or half way down a mine.
2. **What will they do next without thinking?** Walk off, open a chest, go to bed, change their mind.
3. **What would make them say "why did it do that"?** That sentence is the failure, whatever the log says.

## 2. What run 1 did, and what a player does

Run 1 of gathering (39 cases, build `29e5c8f`) proved what the server does. This is what it left out.

| Run 1 did | A player does | So run 1 could not see |
|---|---|---|
| Set one tree on a bare flat field by command | Walks into a wood, or to the tree by the house. Trees stand in groups, on slopes, by water, with crowns touching | Which tree is "the" tree when crowns merge, logs falling down a slope or into water, the walk there |
| Set a wall of 6 logs by command to stand for "a building" | Lives among log cabins, fences, lamp posts, bridges, beams under a roof | Whether a real build beside a tree survives |
| Creative, peaceful, daylight, moved by `/tp` | Survival, normal difficulty, on foot, and the day runs out | Hunger, danger, time pressure, distance |
| Gave new items with `/give` | Hands over what they carry: half stacks, a worn axe, the wrong tool | A tool breaking in the middle of a job, room on a part stack |
| Filled the pack with 35 stacks of one block | Comes home with a pack of odds and ends | What "full" means with part stacks in it |
| Put one zombie 8 blocks away at noon | Meets mobs at night, in groups, out of the dark, and fears the creeper and the skeleton more than the zombie | Ranged attackers, a creeper beside a build, several at once, when to run |
| Killed a wandering trader that drew the zombie off | Lives with traders and villagers, and defends them | Whether a companion defends anyone but itself and its owner |
| Set a bed in a field by command | Sleeps in their own bed, in a house, behind a door | Doors, room to lie down indoors, beds that belong to villagers |
| Took a fresh companion for every case | Keeps one companion for hours | A pack that fills, hunger that builds, saplings that pile up |
| Gave one order and waited for the log line | Gives an order and goes back to their own work | An owner who is away, busy in a screen, or who interrupts |
| Counted results from logs | Looks at the companion and at the place | Where it stands, what it left behind, how it looks |
| Looked at a still to confirm a check | Looks at a place and knows what it is: a house, a garden, a wood | What a block is part of, and whether it should be touched at all |
| Made a row of 8 wheat on grass by command | Has a fenced farm with water, paths, crops of every age, and often a farmer villager working it | Gates, water, trampling, sharing the field |

## 3. The heuristics

Each has an ID so that a case, a finding or a rule can cite it. "Test" says how a tester uses it. "Companion" says what it asks of the companion's behaviour.

### 3.1 The world is lived in (L)

| ID | Heuristic | Test | Companion |
|---|---|---|---|
| L1 | Nothing stands alone. A tree has neighbours, a field has a fence, a furnace has a chest beside it | Use the thing where it already stands. Vary what is next to it | Look at what surrounds a target before touching it |
| L2 | What was built for a purpose is not to be griefed. Nobody, the game included, keeps track of who placed a block, and a player does not think that way either: they see a wall, a roof, a bridge, and know it is there for a reason. Status: Owner, 2026-12-05 | Every case that breaks blocks runs beside real builds, and the builds are looked at afterwards | Judge by looking whether a thing was likely built for a purpose (V1 to V5). If it was, leave it. If that is unclear, ask |
| L3 | Mess is a cost: a crown left floating, a hole, a bare plot, items on the ground, a door left open | Look at the place after the job, not only at the pack | Leave a place as tidy as a careful player would |
| L4 | The ground is not flat: slopes, water, caves, ravines, lava | Run the case on a hill, by a river, over a cave | Know where drops will fall, and where it would fall itself |
| L5 | Mobs spawn in the dark, and players light what they own | Check a job done at dusk and one done underground | Do not remove light. Say when it works in the dark |
| L7 | Care where a block comes from. Materials are taken from what is there to be used, not from a structure someone built for a purpose. The same block is a resource in a wood and a wall in a town: what tells them apart is what it is part of. Status: Owner, 2026-12-05 | Run every gathering case where the same block also stands in a build nearby | Decide what a block is part of before taking it. In a nuanced case, talk back: "are you sure we should do this?" |
| L6 | Other creatures have their own business. Villagers own beds and job blocks, animals are penned, pets sit where they were told | Run the case with villagers, pets and livestock present | Take no villager's bed or job block, let no animal out, move no pet |
| L8 | Villagers take any bed that stands free. A player who wants a bed of their own in a village does not fight them for it: they keep setting beds down until every villager has one, and the next bed stays free. Status: Owner, 2026-12-05 | Set a bed in a town and watch who takes it. Count beds against villagers | Never evict a villager. If its owner's party needs a bed and none is free, say so, or set more where there is room for them |
| L9 | Harvest so that it grows back. What holds for a tree holds for every planted thing that is used up: take it, put back what makes the next one, then go to the next. Planted resources are never run down. Status: Owner, 2026-12-05 | After any harvest, count what was taken against what was put back | Finish each plot, tree or animal pen in a state that renews itself before moving on |

### 3.2 The day has a shape (D)

| ID | Heuristic | Test | Companion |
|---|---|---|---|
| D1 | A day is about 20 minutes: chores in the morning, a trip at midday, home at dusk | Give an order at each time of day | Know the time, and what the owner usually does at it |
| D2 | Players sleep as soon as they can: it skips the night, sets where they come back after dying, and keeps phantoms away | Go to bed in the middle of a job, in a real bedroom | Be ready for bed when the owner is. Never be the reason the night is not skipped |
| D3 | A job that cannot finish before dark is cut short, or lit | Start a long job late in the day | Say how long a job will take when that is longer than the daylight left. Whether it also goes home at dusk follows the night ruling of 2026-12-25 (section 9): by the Reading in section 9 (night row), it stays out until its owner gets into a bed, then goes to bed |
| D4 | Players run two things at once: start a smelt, go mining, come back | Give an order and leave for five minutes | Carry on alone, and have the result ready and easy to find |
| D5 | Safe places are made, and a player knows where theirs are: inside walls, lit, roofed, with iron golems about and beds to hand. Outside is the wild. Status: Owner, 2026-12-05 | Run the same case inside the walls and outside them, by day and at dusk | Know the nearest safe place, and treat inside and outside the walls as different ground |

### 3.3 Kit (K)

| ID | Heuristic | Test | Companion |
|---|---|---|---|
| K1 | The right tool for the block, and a weapon in reach whenever there is danger | Hand over the wrong tool, a worse tool, no tool | Choose the tool as a player would, and say when it has none |
| K2 | Players stop using a tool before it breaks, or carry a spare. A tool that breaks in the middle of a job is an event | Hand over an axe with 3 uses left | Stop short of breaking the owner's tool, and say so |
| K3 | Items are not equal. Cobblestone is free. Diamonds, enchanted gear and named items are never spent without a word | Put one precious thing among the plain ones | Never burn, craft away, eat or drop a precious item unasked |
| K4 | A pack fills with odds and ends, and a full pack is the normal end of a trip | Fill the pack by playing, with part stacks | Use the room on part stacks. Say it is nearly full before it is full |
| K5 | Players empty their pockets at home, each kind in its own chest | End a session at the owner's storage | Hand over in one go, or put things where their kind is kept, if allowed (N2) |

### 3.4 Wood (T)

| ID | Heuristic | Test | Companion |
|---|---|---|---|
| T1 | Take the whole tree. A crown left floating is the mark of a careless player. Status: Owner, 2026-12-05: "harvest the entire tree, not leave any hanging" | A small oak or birch. Look up afterwards | Take every log. A tree it would not finish it does not start, and the giant ones are not for felling at all (T7). A tree it has started it finishes before it takes an order that is not urgent (X5) |
| T2 | Replant where it stood, with a sapling the tree itself gave, then move on to the next tree. A dark oak, a big spruce and a big jungle tree each need four saplings in a square. Status: Owner, 2026-12-05 | Fell each kind, then come back a day later | Replant in the pattern that grows. Keep spare saplings. Do not waste one where it cannot grow |
| T3 | Not every tree is wood. The one in the garden, the one holding the treehouse and the one in the avenue are scenery. In the owner's world a planted tree may still be taken, on one condition: the whole tree, and a sapling back in its place (section 9) | Ask for wood while standing in a town with planted trees | Prefer wild trees. Ask before felling a tree that stands among builds |
| T4 | Drops are part of the job: logs, saplings, sticks, apples. Items lie for 5 minutes, then they are gone | Fell on a slope and beside water | Fetch what fell, or say what it could not reach |
| T5 | Leaves fall by themselves once the logs are gone. Players wait for that, they do not punch leaves | Watch what it does after the trunk is down | Do not spend 20 seconds breaking leaves for a sapling that will drop anyway |
| T6 | A number of logs is a means. "Enough for the roof" is the end | Ask in the words a player would use | Turn a purpose into a count, and take whole trees |
| T7 | Leave the giant trees. In the owner's world they are the ones the game generated, and they are kept. Wood comes from the small ones. Status: Owner, 2026-12-05: "Actually I leave the giant trees. They are the generated ones I like to keep. We cull the ones that are smaller than 6 or 7 blocks tall." | Ask for wood beside a big oak or a tall spruce, with a small tree further off | Walk past the giant to a small tree, and say so. Never build up to a top. The line is the trunk's height. Status: Owner, 2026-12-05: "Wood logs for trunk height 6 ok to take 7 you leave." A trunk 6 logs tall or less is taken; one of 7 or more is left. The height is the tallest unbroken column of logs standing on the tree's foot; for a trunk four logs wide, the tallest of its columns. In code: [KeptTrees](../core/src/main/java/dev/hallonia/spike/core/KeptTrees.java), check `gather_keeps_tall_trees` |

### 3.5 Farming (F)

| ID | Heuristic | Test | Companion |
|---|---|---|---|
| F1 | Never trample. Walking on farmland is safe, jumping or dropping onto it turns it to dirt | Make it reach a field from above and across a ditch | Walk the paths. Never jump in a field |
| F2 | Take only what is ripe, plant again at once, leave no bare plot: the seed goes back before the next plant is touched. Status: Owner, 2026-12-05 | Stop it in the middle of a harvest | Finish the plot in hand before obeying a stop |
| F3 | Close the gate | Use a fenced farm with animals next door | Go through gates, not over fences, and close them |
| F4 | Some plants are cut, not dug up: take the melon and the pumpkin and leave the stem, leave the bottom block of sugar cane, bamboo, cactus and kelp, pick berries without breaking the bush | A farm with every kind | Know the way each kind is harvested |
| F5 | A village field feeds the village, and its farmer works it too | Harvest beside a farmer villager | Share. Do not strip the field a village needs |
| F6 | Water and light keep a farm growing | A farm with water channels and torches | Break no water, move no light |

### 3.6 Furnace and crafting (S)

| ID | Heuristic | Test | Companion |
|---|---|---|---|
| S1 | Fuel is counted. One coal or charcoal smelts 8 items, so players load in eights and never spend a lava bucket on three | Ask for 9 and for 20 | Use the cheapest fuel that fits the job, and say what it used |
| S2 | A furnace someone loaded is theirs | Use the furnace the owner is using | Never take from, or mix into, a furnace another player loaded |
| S3 | Players load a furnace and walk away | Leave during a smelt, come back later | Finish alone and keep the result safe |
| S4 | The right furnace: a smoker for food and a blast furnace for ore, each twice as fast | A kitchen with all three | Use the faster one when it is there |
| S5 | Crafting cannot be undone. Logs made into planks stay planks | Ask for something whose recipe eats what the owner was saving | Craft the least that does the job. Ask before using up the last of anything |

### 3.7 Food and health (H)

| ID | Heuristic | Test | Companion |
|---|---|---|---|
| H1 | Players eat to stay able to sprint and to heal: they top up when two or three points down, before a trip and before a fight. At 6 food they cannot sprint, and below 18 they do not heal | Play a long session on normal difficulty | Eat early, in a quiet moment, not in the middle of a swing |
| H2 | Cheap food first. Golden food is for emergencies, rotten flesh for when there is nothing else | Give it a mixed lunch box | Eat in the order a player would |
| H3 | At low health a player backs off, raises a shield and eats. They do not trade blows | Hurt it badly in a fight | Retreat to heal, and say it is hurt |
| H4 | The last food is not for the companion | Leave it one piece while the owner is hungry | Do not eat the owner's last meal. Say when it is running out |

### 3.8 Fighting (C)

| ID | Heuristic | Test | Companion |
|---|---|---|---|
| C1 | Each mob is fought its own way: kill a creeper fast or back away from it, close on a skeleton behind a shield, do not look at an enderman | One of each, then a mixed group at night | A way to fight each kind, and a rule for when to run |
| C2 | Fight away from the house, the farm and the villagers. Never lead mobs home | Start a fight beside a build, with a creeper in it | Draw the fight away from what can be broken |
| C3 | A friend defends what cannot defend itself: villagers, pets, livestock, and an owner who is in a screen or away from the keyboard | A zombie going for a villager beside it | Defend itself, its owner and the owner's tamed animals. Reading: villagers are left out (section 9; the owner's words are "Owner's pets too (Recommended)"). Built for the Paper plugin with issue 418 (Tested headless in run 52015738022 on afb06f8e); for the mod Not built |
| C4 | Weapon out before the first blow | Attack it while its hands are busy | Change to the weapon first, then strike |
| C5 | Some mobs are left alone: wolves, bees, iron golems, piglins, llamas, endermen. Hitting one is a mistake that spreads | Fight with neutral mobs standing by | Never strike a neutral mob, a pet, a villager, a golem or a player first. One that attacks it is hit back: the owner, 2026-12-26: "Yes, hit back (Recommended)", for another player's wolf or an iron golem that attacks it (Reading: it is fought as any mob that has it as its target). Hypothesis: read in `Fight` for the Paper plugin, and no check yet puts another player's wolf or iron golem after the companion or its owner (`Fight`:94-96); a player hitting it and an attack on a pet alone are other cases |
| C6 | The night outside the wall is a choice | Send it outside at dusk | Reading, of the owner's rulings of 2026-12-25 and 2026-12-26 (section 9): stay out until the owner gets into a bed, then go to bed; with no bed within 30 blocks that is safe to reach, stand guard by the owner's bed until dawn, or until a look finds such a bed. Built for the Paper plugin with issue 417 (Tested headless on 2026-12-26 in run 52029772921 on 6108cffc, and the 5 blocks up or down for a monster in run 52035258958 on 3509c2e6); for the mod Not built |

### 3.9 Home and other people (N)

| ID | Heuristic | Test | Companion |
|---|---|---|---|
| N1 | Doors and gates are closed behind you | Follow the owner through a house | Use doors. Close them Built for following (issue 45), on Paper: wooden doors and fence gates, asked for in the owner's name. Tested, GitHub server run 166 at c7d18158, 2026-12-31 |
| N2 | What is in a chest belongs to someone | Leave open chests near its work | Take from a container only when told. Put things back where their kind is kept |
| N3 | Do not stand in the way: in a doorway, at the crafting table, in front of the chest, on the block the owner is about to place | Build something with it at your elbow | Stand to one side. Move when the owner comes close with a block in hand |
| N4 | Do not push. Not on a ledge, a scaffold, or beside lava | Work at a height with it following | Keep a block away from an owner at an edge |
| N5 | On a shared world every build has an owner and every shared farm has rules | Run a session in a town built by several people | Treat everything it did not make as someone's |
| N6 | A friend says little, and says it in a player's words | Read a whole session's chat as the owner would | One short line when something matters. No log lines in chat |
| N7 | A base holds a little of everything a player needs: beds, a crafting table, furnaces, chests, a farm. A player uses what the base has before making anything new. Status: Owner, 2026-12-05 | Start sessions at the owner's base and use its own beds, table and furnace | Look for the bed, table or furnace that is already there before asking for one or setting one down |

### 3.10 Moving (M)

| ID | Heuristic | Test | Companion |
|---|---|---|---|
| M1 | Follow like a friend: a few blocks behind or beside, never on top, and as fast as the owner | Sprint, ride, take a boat, go through a portal | Keep up, or say at once that it cannot |
| M2 | Take the path, the stairs, the door, the bridge. Not across the crops, not over the roof | Lead it through a town | Prefer what was built for walking Not built: the way-finder of M7 has no liking for a path or a door and may cross a field. Open |
| M3 | In the wild a player places a block or two to get somewhere, and takes them away again. In a build they never do | A tree across a gap, a ledge two blocks up | Never dig or place inside a build to get through |
| M4 | Being stuck is said aloud, and early | Wall it in, or leave it behind a river | Say where it is and what stops it, inside ten seconds Built for following, Tested headless, not yet seen in a client: with no way to its owner it stands, does not hop, and says so once, within about a second A second line since: beyond its reach it says once that it cannot keep up, and where it waits |
| M5 | Players build their own roads. A rail line or a path between two places is the way to go between them, and a junction the owner is still trying out is left as it was found. Status: Owner, 2026-12-05 | Travel between the owner's places by the line they built, with the companion along | Follow the built line, keep up with a minecart or say that it cannot, and never change a switch it was not asked to |
| M6 | An owner in the air is not standing on ground. Players fly, glide, ride and stand on roofs and scaffolds, and a friend who cannot follow there waits below. Status: Seen, 2026-12-05: beside an owner in creative flight the companion was put in mid-air, fell and died, 17 times in 2 minutes | Join, call it and let it come back from death while flying, on a roof edge and on a tower | Only ever arrive on ground it can stand on. If the owner cannot be reached on foot, wait at the nearest safe ground and say so |
| M7 | Go round what cannot be crossed, the way the owner just did. A fence, a wall or a hedge is not hopped: a player looks for the gap, the gate or the corner and walks there. Status: Owner, 2026-12-05, from play: "When I am at the side of the house and run around the fenced front in to the house, the ranger character is stuck because it is trying to hop the fence rather than run around the fence like I did." | Walk round a fenced yard and in at its open side, with the companion left outside the fence | Find the way the owner took, or another. With no way: stop, do not hop on the spot, and say so (M4) Built for following, Tested headless, not yet seen in a client: [WayFinder](../core/src/main/java/dev/hallonia/spike/core/WayFinder.java) and [Steps](../core/src/main/java/dev/hallonia/spike/core/Steps.java), checks in [WayRoundChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/WayRoundChecks.java). Not built for the walk to a tree, a field, a table, a furnace or an attacker. On a way round it opens wooden doors and fence gates and closes them again (issue 45; Tested, GitHub server run 166 at c7d18158, 2026-12-31) Since the retest on a played world: a thin wall one block high (upright trapdoors, panes, bars) is gone round too, never climbed, and a step it was stuck on is left out of the next search |
| M8 | A companion gets to its owner on its own feet. It is not put beside them. Status: Owner, 2026-12-05: "Ranger should not be teleporting to me". An owner who outruns it, flies off or takes the rail leaves it behind, and it says so (M1, M4) | Run, fly, ride a cart or teleport more than 24 blocks from it | Walk or run the way there, however far it can. When it cannot keep up or cannot get there: stay, and say where it is. The one exception is the owner's own order. Asked which arrivals may still place it beside them, the owner said, 2026-12-05: "Only on /companion come". So on joining it appears where it last stood (on 2026-12-08 the owner said this ruling was about play, not login: "I think prior feedback has tricked wrong. I didn't want them constantly moving to in front of me no matter what was happening during the early tests"; at login a companion appears within 1 chunk of their owner, the Epic 0 design's decision 38; not built yet), after dying it comes back at its owner's bed or the world's spawn (Claude's estimate of where; the owner said only where not), and from there it walks Built, Tested headless: no catch-up teleport, a route towards an owner out of the search's reach, and the line "Ranger cannot keep up with you. They wait at x y z." Checks in [FollowFarChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/FollowFarChecks.java). Seen in a client on a played world, 2026-12-05 and 06: following on foot for 44 blocks and, in the owner's own play, for several hundred; the line that it cannot keep up; `/companion come` without damage; the first join at the owner's bed; the return at the bed after a death; a rejoin where it stood. Not yet seen in a client: a join with no bed. Not covered by the owner's words and left as it was: lying down in a bed still puts the body onto the bed |

### 3.11 When it goes wrong (X)

| ID | Heuristic | Test | Companion |
|---|---|---|---|
| X1 | Death loses things. Dropped items last 5 minutes | Let it die with the owner's goods in its pack | The owner's goods survive its death, or the owner is told where they lie |
| X2 | A player wants one plain sentence about what happened | Read each stop message with the log closed | Say what happened, what is left undone and what it needs |
| X3 | When unsure, do the thing that can be undone, or ask. Breaking a placed block, crafting, burning, eating something rare and killing cannot be undone | Give it an order with two readings | Ask once, briefly, when the cost of a wrong guess cannot be undone |
| X4 | A stopped job leaves a tidy place | Stop every job half way | Put the tool away, plant what it dug up, pick up what it dropped, then obey. Since X5 this holds for an order that is not urgent; an urgent one is obeyed first and the mess waits on the backlog. Relation to [proposal](v1-companion-proposal.md) rule G13 (stop at once when the owner is too far, leaving drops): since 2026-12-05 a job in the middle of a tree or plot is set aside when the owner walks away, and finished later (X5; gathering plan, GTH-19). So X4 changes G13 only for a unit half done, and that change is built (GTH-19 is Fixed, needs retest). When a job stops for distance with nothing half done, drops left lying remain as G13 says |
| X5 | An interruption is sorted, not only obeyed: how urgent is it, how important (the Eisenhower matrix). What is set aside is a hanging task, and hanging tasks are worked off until none is left. Status: Owner, 2026-12-05: "If interrupted, they would use Eisenhower matrix style triage until all backlog hanging tasks are cleared." | Give a second order in the middle of a tree, a field and a smelt | Weigh the new order against the job in hand, keep a list of what it left hanging, and go back until the list is empty. Say what is still open when asked. In code: [Triage](../core/src/main/java/dev/hallonia/spike/core/Triage.java) and [Backlog](../core/src/main/java/dev/hallonia/spike/core/Backlog.java), checks in [TriageChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/TriageChecks.java) |

### 3.12 Looking (V)

Added in 0.3 after the owner's correction: the companion, and Claude as tester, has to read a scene the way a player does before it measures anything in it.

| ID | Heuristic | Test | Companion |
|---|---|---|---|
| V1 | Name the place before touching it: a farmhouse, a town wall, an avenue, a wood, a mine entrance. A player does this in a glance and it decides everything after | Write the name of the place in the notes before the first command | Hold a reading of where it is, and redo it when it moves |
| V2 | Purpose shows. Straight lines, right angles, symmetry and even spacing; worked blocks such as planks, stripped logs, stairs, slabs, glass, doors and fences; light sources; paths; signs, beds and chests; anything nature cannot make | Point at each thing in a still and say whether it shows purpose, and which sign says so | Treat a thing that shows purpose as built for one |
| V3 | The wild shows too. Irregular shapes that follow the ground, trees in the mix their biome grows, crowns of the natural shape, grass and flowers beneath, no light | The same, for what is wild | The wild is where materials come from |
| V4 | Some things are in between, and a player hesitates at them: a lone tree in a courtyard, a planted row, a half-finished wall, a ruin, a village the game generated, a pillar of dirt left from climbing | Seek these out. They are the cases worth a session | Hesitate too. Ask, or leave it |
| V5 | Purpose cuts both ways. A tree farm, a field, a quarry and a chest marked for sharing were built to be taken from | Run a case at something built for harvest | Ask what a thing is for, not only whether it was built |
| V6 | Take the time. Nothing here is real-time play. A companion that looks for ten seconds and leaves the cabin standing is better than one that acts at once. Status: Owner, 2026-12-05 | One still gets full attention before the next command | Looking and reasoning come before speed. Speed is a later engine's job |
| V7 | Say what you see before you act, in one line: "That is a house wall. I will take the oaks behind it." | Write the line in the notes. It makes the judgement checkable | Tell the owner its reading when the reading decides what it does |
| V8 | Look as far as a player looks. A player is aware of at least a chunk, 16 blocks, all round at all times, and the owner looks about three chunks, 48 blocks, in every direction when choosing what to do. Twelve blocks is short-sighted. Status: Owner, 2026-12-05 | Ask for something that stands in plain view 20 to 40 blocks away | Notice everything within a chunk, and choose among what can be seen within three. If the thing is in sight but out of working range, say where it is |

### 3.13 Farmed animals (A)

Added in 0.6 from the owner's description. The companion cannot do any of this yet.

| ID | Heuristic | Test | Companion |
|---|---|---|---|
| A1 | Animals kept in a paddock, or many of one kind together in one place, are being farmed. Status: Owner, 2026-12-05 | Point at a group of animals and say whether it is a herd someone keeps | Treat a herd as a planted resource (L9), not as wild game |
| A2 | A small herd is not run down: with fewer than 10 to 20 animals, take no more than half. Status: Owner, 2026-12-05 | Count the herd before and after | Count first. Never take more than half of a herd under 20 |
| A3 | Breed before culling: if there is food for them, feed the whole herd so that it mates, and only then take any. Status: Owner, 2026-12-05 | Give it the feed and see the order it works in | Feed every adult first when it has the food, then cull |
| A4 | Never cull the young. Status: Owner, 2026-12-05 | A herd with young in it | Only adults are ever taken |

## 4. How to judge what was seen

**The friend test.** Would a competent friend, playing beside the owner on a shared world, have done this? The game's own helpers are the nearer comparison where a friend is too generous: a tamed wolf, an allay, a farmer villager, an iron golem.

**Harm ladder.** Severity is what it cost the player, not how wrong the code was.

| Level | The player lost | Examples |
|---|---|---|
| 1 | Something they cannot get back | A block of their build, a rare item, a pet, a villager, the contents of a chest |
| 2 | Time or goods they can replace | Logs left to vanish, a tool broken, a night not skipped, a job to do again |
| 3 | A tidy world | A floating crown, a bare plot, an open gate, a sapling planted where it cannot grow |
| 4 | Nothing, but it looked wrong | Standing oddly, punching leaves, a slow first blow |
| 5 | Nothing a player sees | A log line, a case worded differently from the behaviour |

## 5. Rules for designing a case

| ID | Rule |
|---|---|
| R1 | Start from what the player wants, not from the function. "Wood for a roof", not "gather wood 4". |
| R2 | Use what is in the world. Record how each thing in the case came to be there: **found** (it was in the world), **made** (a player made it by playing), or **conjured** (set by command). A result on a conjured set-up says what the server does and nothing more. |
| R3 | A person testing plays in survival on the world's own difficulty, on foot. Claude's test instance stays on peaceful, by the owner's rule (section 9), until a companion has what it needs to be expected to survive; the case says so. |
| R4 | Keep the companion. Cases run one after another in a session, with the pack, the hunger and the wear they leave. A fresh companion is for cases about a fresh companion. |
| R5 | Let the world interfere and write it down. Never remove a mob, a villager or a block to make a case run. |
| R6 | Vary what a player would vary: the kind and place of the tree, the time of day, the state of the tool, what is in the pack, what the owner is doing. |
| R7 | Look at the place afterwards (L3). |
| R8 | Three kinds of evidence, and a case names which it needs: what the server did (its log), what the client drew (a still or a recording), what it was like (the player's word). A case about feel is not settled by a log. |
| R9 | Give each session a player (below). |
| R10 | Give each session a tour (below). |
| R11 | A block set down only so that a test can break it is declared as that in the case, in so many words. Anything else that is placed is a build (L7), in a test as in play. |
| R13 | Decide what the test is about before choosing how to supply it. A test of harvesting uses the real world, with the intention to maintain and replant. A test of materials and transactions (crafting, smelting, handing over) is supplied by command or from the creative inventory, and then the transaction is tried. Status: Owner, 2026-12-05 |
| R14 | Every session leaves a record: a markdown file of what was tried and what came of it, with scaled-down stills, under `test-sessions/` at the top of the checkout. That folder is not in git, because a still shows the world and the player's name. The records are what the testing itself is reviewed and improved from. Status: Owner, 2026-12-05 |
| R12 | Read every still as a player first and as evidence second: where am I, what is this place for, what here should not be touched, what would I do next. Write that reading down before any measurement (V1, V6, V7). |

### 5.1 Batteries: one login, many checks

Run 1 spent much of its time getting back to where it already was. The server log of that day has 59 joins: a disconnect and a join before most cases, only to have a fresh companion, and the same trees, fields and kit set up again for case after case. The owner, 2026-12-05: "between like test blocks, you actually log out and back in, even though we have the same version up for the same set of tests ... you're logging in and you're doing X battery of tests, because that will actually save a lot of tokens and cycles", and "you're not excessively burning tokens, repeating steps to initialize when you're already back at that sort of starting point to just go."

A **battery** is a set of checks that share a build, a place and a starting state, run in one login, in an order where each leaves what the next one needs.

| ID | Rule |
|---|---|
| B1 | One login for a battery. Join again only when joining is the thing under test, after the server has been redeployed, or when the session is lost. |
| B2 | Reset the least that the next check needs, by the cheapest means: nothing at all if the state already fits; one command for the companion (`/companion fresh`, from the build that has it); one command for a supply (R13). Never a rejoin for a reset. |
| B3 | Set a place up once. Choose where the battery runs, read it once (R12), and reuse it. What one check leaves behind is the next check's start: the logs it gathered are the logs it crafts with, the tree it felled is the stump it replants. |
| B4 | Order by state, not by case number. Walk the checks in the order a player's errand would take them: gather, then craft from it, then smelt, then eat, then sleep. |
| B5 | List the key points before starting: every check the battery must settle, each with the one piece of evidence that settles it. The battery is done when the list is, however many old cases that merges. Nothing is dropped silently: a key point not reached is written down as not reached. |
| B6 | Evidence is gathered once. Note the time before the battery, read the server log and the chat once at the end, and tie each key point to its lines by the time. Take a still only where the check is about what a client draws, at reduced size, and keep it (R14). |
| B7 | Do not test again what this build has already shown, unless the code behind it changed. A rerun is chosen by what changed. |
| B8 | Give the battery a budget before it starts, in minutes and in tool calls, and say afterwards what it took. A battery that has used twice its budget stops and is replanned. |
| B9 | Send commands in one batch where the outcome of one is not needed to choose the next. Look only when something on screen has to be read. |

A battery is written on the charter of section 6, with two more fields: its key points, and its budget against what it took.

**Players (personas).**

| Player | Cares about | Typical moment |
|---|---|---|
| New player, first day | Not dying, the first tools | Punching a tree with nothing in the pack, night falling |
| Builder | Every block of the build | Half way up a roof, short of planks, not looking at the companion |
| Farmer and trader | Crops, animals, villagers | Morning rounds through gates and fields |
| Explorer | Getting far and getting back | A cave at depth, a full pack, a long way from the bed |
| Friend on a shared world | Other people's things | A town built by several hands, shared farms |
| Owner who is away | Coming back to find things as they left them | In a chest screen, or away from the keyboard for ten minutes |

**Tours.** One theme for a session, after Whittaker's exploratory tours.

| Tour | Walk through |
|---|---|
| Chores | A morning: wood, the farm, the furnace, lunch |
| Builder's | A build in progress, with the companion fetching and making |
| Night | Dusk to dawn outside the wall, then the same in bed |
| Long walk | Home to somewhere far and back: doors, water, hills, a boat |
| Full pockets | Everything while the pack is nearly full and the tools nearly worn out |
| Bad neighbour | Try to make it break, take, block or push something it should not |

## 6. A session charter

Sessions follow session-based test management: a charter, a time box, notes, a debrief. One charter fits on a card.

| Field | Content |
|---|---|
| Mission | One sentence in a player's words: what the player is trying to get done |
| Player and tour | From section 5 |
| World and place | Which world, where in it, and what is found there |
| Mode | Survival and difficulty, or the reason for anything else |
| Kit | What the owner and the companion carry at the start, and how they came by it (R2) |
| Heuristics in play | The IDs this session is most likely to stress |
| Time box | 30 to 45 minutes |
| Evidence | Server log always, plus a recording or the player's word where R8 asks |
| Key points | For a battery (5.1): each check to settle and the evidence that settles it |
| Budget | Minutes and tool calls allowed, and afterwards what it took |
| Debrief | What was seen, each finding with a heuristic ID and a harm level, and what the session did not get to |

**Who does what, while Claude drives through screenshots.** Claude cannot hold `Shift`, cannot turn the view with the mouse, sees about one still a second and hears nothing. That slowness is not a reason to look less. The owner, 2026-12-05: "because of the speed constraints, it actually means there's no excuse for you not to take the extra time to do the extra reasoning, because we're not trying to execute real-time play." Real-time play is the manual tester's part now and an engine's later. So:

| Part of the session | Best done by |
|---|---|
| Reading a scene and judging what is in it (section 3.12) | Claude, taking the time it needs |
| Playing in real time: building, fighting, anything timed | The owner, as manual tester. Later an engine built for speed |
| Reading the server log and the client's chat as it happens | Claude |
| Counting and measuring by command, after the fact | Claude |
| Judging motion, sound and feel | The owner, or a recording |
| Writing the notes and the debrief | Claude, read back to the owner |

## 7. Run 1 again, through these heuristics

The findings of run 1 of gathering, judged as a player would. The verdicts are Claude's estimate.

| Finding | Heuristic | A player would say | Harm |
|---|---|---|---|
| A wall of logs against an oak is cut with it (GTH-31) | L2, L7 | "It ate my wall." A cabin with a tree beside it is the common case, not the odd one. The owner has ruled on it: section 9 | 1 |
| Logs left lying under a low oak (issue 2) | T4 | "I asked for wood and got none." | 2 |
| A tree left uncut with "no tree in range" (issue 5) | X2 | "There is one right there." | 2 |
| A spruce and a dark oak left with logs hanging in the air (GTH-13, GTH-28, recorded as passes and a known limit). Since fixed in `d7a187d`, needs retest: a tree it cannot take whole is left standing (issue 6) | T1, L3 | "It left floating trees all over." The plan accepted this, and the owner's rule does not: "not leave any hanging" | 3 |
| One sapling planted under a dark oak (GTH-28) | T2 | "That will never grow." | 3 |
| A plot left bare when stopped in the middle of a harvest | F2, X4 | "It left a gap." | 3 |
| 24 leaves broken by hand to find a sapling | T5 | "Why is it punching leaves?" | 4 |
| First blow at 2.0, then 7.0 | C4 | Not noticed on easy. On hard it could matter | 4 |
| A zombie going for a villager is ignored | C3 | "It just stood there." The owner ruled on 2026-12-25 (section 9). By the Reading there, villagers are left out and the owner's tamed animals are defended; so for a villager this is the rule, not a finding, and that status rests on the Reading | ruled, by the Reading |
| It cuts a low oak from the edge of the leaves (issue 4) | none | Nothing. Players cut any log they can reach from where they stand. Reword the case | 5 |
| It makes no attempt at a stick in a hole, and the log has no line about it (GTH-29, issue 3) | none | Nothing about a climb: nobody would. Keep the case's two checks, an attempt to reach the stick and a log line `left 1 stick it could not get to` if it cannot, and do not ask for a climb. Run 1 saw neither, so both stay open | 5 |

By this reading the order of work is the wall (level 1), then logs left lying and the tree left uncut (level 2). The floating crowns, which run 1 passed, are level 3 and since fixed, needing a retest.

**What run 1 never asked.** Each is a charter waiting to be written:

- A tree beside a house, under a roof beam, in a planted avenue, holding a treehouse.
- A wood: crowns touching, a hill, a river bank.
- An axe that breaks on the third log. A stone axe. A hoe handed over by mistake.
- Night falling during the job, on normal difficulty, outside the wall.
- A creeper walking up while it works beside a build.
- The owner sprinting off, taking a boat, going indoors, opening a chest, dying.
- A real farm: gates, water, a farmer villager, melons and sugar cane.
- A furnace room with a smoker and a blast furnace, and the owner's own smelt running.
- A whole day with one companion, from first light to bed.

## 8. From test heuristics to companion behaviour

This section is Proposed, except item 3 below (the triage of a new order), which the owner decided on 2026-12-05 and which is built.

When a companion plays a session, these heuristics stop being a tester's questions and become its own conduct. Under the owner's agentic standards they do not go into a prompt. Each one is sorted into the tier that can carry it.

| Kind of heuristic | Tier | Form | Proof |
|---|---|---|---|
| Whether a thing is a structure built for a purpose (L2, L7, V1 to V5) | 3, the planning model, looking at the scene. Signs that prove reliable move down to a tier 1 table | A recorded reading of the scene, ending in a question to the owner when it is unclear | A scored set of scenes, and the owner's review of where it asked and where it did not |
| Things it must never do: take from a container without the owner's say (N2; with the owner's say it may, and the output of its own smelt is its own to take from the furnace it loaded), strike a neutral mob or a villager (C5), spend a precious item (K3) | 0 or 1, enforced in the server | A guard in code that refuses the act whatever asked for it | A headless check for each, and a "bad neighbour" session |
| Known choices with known inputs: which fuel (S1), which food (H2), when to eat (H1), when to retreat (H3), which mobs to fight or flee (C1), how low a tool may wear (K2), what to tidy before stopping (X4) | 1, decision tables | One table for each, held as data, ending in "ask the owner" for what it does not cover | One test for each row, and one for no match |
| Saying what happened in a player's words (N6, X2) | 2, a small model with a fixed shape of answer | A narrow skill fed by the log | A scored set of examples |
| Reading a purpose (T6), choosing between jobs, anything new | 3, the planning model | Logged decisions | Reviewed by the owner. Repeats move down a tier |
| Anything that cannot be undone to the owner's property | Change authority | The owner says yes | Recorded |

Two things follow at once:

1. **L2 and L7 are a judgement, not a lookup.** The companion's present logic looks for a log and does not ask where the log comes from. Version 0.2 of this file answered that with a record of who placed each block. The owner corrected it: the game keeps no such record, "and even the player sees it that way". A player decides by looking at what a thing is part of and what it is for, and asks when it is not clear. So the companion needs a reading of the scene and a way to ask, not a ledger. Because a judgement can be wrong, cheap rules in code should still stand under it as a net, for example never taking a worked block such as a plank or a stripped log as wood. Issue 1 of run 1 is this gap.
2. **The harm ladder is the risk classification.** Level 1 acts need a guard, level 2 a table, and levels 3 and 4 are tidy-up rules and manners.
3. **An interruption is a triage, and what it sets aside is a backlog (X5).** The owner's rule names the model. This one is built, on Paper, and Tested headless on 2026-12-05 (not yet seen in a client): a tier 1 table held as data in [Triage](../core/src/main/java/dev/hallonia/spike/core/Triage.java), with one unit test for each row and for no match. The quadrants carry the matrix's own names.

| Quadrant | Orders in it | The job in hand | The companion |
|---|---|---|---|
| Do (urgent and important) | follow, hold | None | Obeys at once |
| Do | follow, hold | Any, except a plot harvested and not yet planted | Obeys at once. The job goes on the backlog as it is, with its place and what is left of it |
| Do | follow, hold | A plot harvested and not yet planted | Plants the seed back, then obeys. Says so at once. Tested headless: passed in five full runs in GitHub run 51996715669 |
| Schedule (important, not urgent) | gather, craft, smelt | None | Starts it |
| Schedule | gather, craft, smelt | Can be put down cleanly | Starts it. The job in hand goes on the backlog |
| Schedule | gather, craft, smelt | Leaves a mess if dropped now (a tree part cut, a plot not planted again) | Finishes this tree or plot, puts the rest on the backlog, then starts the new errand. Says so once |
| Delegate, Delete, or an order nobody has placed | none yet | Any | Does nothing and asks the owner (functional escalation) |

Whenever an errand ends, it takes up the oldest waiting job that is within 16 blocks of its owner, until none is left. After follow or hold it takes up nothing until `/companion resume`. `/companion backlog` lists what waits and `/companion drop` forgets it, naming any tree or plot nothing will now finish. At most 8 jobs wait, a number of Hallonia's own: a ninth errand is refused, and a follow or hold with 8 waiting ends the job in hand for good and says what is left unfinished. Its owner walking more than 16 blocks away in the middle of a tree or plot is treated like follow. Which orders are urgent, the cap of 8, and whether a job set aside by walking away should be taken up by itself when the owner comes back are Claude's estimate and the owner's to change.

## 9. House rules

The owner's own way of playing. It overrides anything above. Rows are the owner's rulings; a row that says Open is a question. Rulings of 2026-12-25 are in the rows Whom it defends, Night, Return after death and AI app closed.

| Subject | The owner's rule | Source |
|---|---|---|
| The town | "we actually do have a full wall" | Owner, 2026-12-05 |
| Villagers | "the villagers are staying within my city because, well, they don't survive outside of it very long" | Owner, 2026-12-05 |
| Where materials come from | "I don't want my AI companions cannibalizing my structures. I want them to be actually going and getting actual resources that are available to be repurposed and used." | Owner, 2026-12-05 |
| Placed blocks | "generally when you're placing blocks, whether they be log or any other type, you're building a building", and "there will be built buildings using these same blocks" | Owner, 2026-12-05 |
| Blocks placed for a test | "you can put in a line of self-awareness of I'm placing this block so I can destroy it testing" (rule R11) | Owner, 2026-12-05 |
| What to discern | "What you should be discerning is whether the structure is likely a structure that you shouldn't grief because somebody else has built it for a purpose." Not who placed a block: "the game doesn't record who placed the log, and even the player sees it that way" | Owner, 2026-12-05 |
| Nuanced cases | "talking back to the player and going, are you sure we should do this? Because that's also appropriate in, you know, nuanced cases" | Owner, 2026-12-05 |
| Looking | "you're not actually looking at the image and analyzing it the way a player would. You're looking at it from an acceptance testing point of view." | Owner, 2026-12-05 |
| Where to test | The house at the world's spawn: "the spawn house has beds in it, and it has other random structures, and it basically has a smattering of all the things that you would need", so "if you're wanting to just do random environmental tests, that is a good space to do it" | Owner, 2026-12-05 |
| Getting to the city | A rail leaves spawn: "it goes straight until it gets to a roundabout that I've already been experimenting with different types of switches for switching rails. And then it makes a 90-degree turn, and it is a straight run into the main metropolis that I've built" | Owner, 2026-12-05 |
| Inside the walls | "Once you're inside the walls of the metropolis, it's fairly safe because I have a high density of golems, enclosed structures, and a fair amount of beds" | Owner, 2026-12-05 |
| Beds and villagers | "if you're in a situation where you have villagers stealing beds, you can continue setting beds until the villagers have been satisfied, and then that way you have the open one for your testing crew". Some buildings in the city "aren't fully filled out yet", and beds may go there | Owner, 2026-12-05 |
| Difficulty for Claude's runs | "I play in actual survival as a fully featured player, human being in the loop, but for you, you're going to want to set your testing instance to peaceful until we actually have features where we can expect them to survive." Said after Claude had put the test server on normal | Owner, 2026-12-05 |
| Records | "We should probably be keeping a series of markdown files of our testing and results, and probably just scaled down or smaller resolution of the PNGs that you're taking as screenshots. That way we can actually have a record of your testing data, and we can then improve and iterate your testing process and heuristics" | Owner, 2026-12-05 |
| How far to look | "looking only 12 blocks forward is pretty myopic compared to how a player would be looking at the environment and choosing something ... We should probably be able to look at least one chunk all around us at all times and noticing what's around us. I would say that I even look as far out as about 3 chunks on average in all my directions." | Owner, 2026-12-05 |
| Everything that is harvested | "the tree logic extends to the other harvestable consumables in the game. So for instance, if you're harvesting the wheat, you're going to then replant the seed before you move to the next one. That way you're making sure that you're leaving it to grow back, and we're not depleting the resources planted." | Owner, 2026-12-05 |
| Farmed animals | "you'll usually see them in paddocks or in large numbers in certain areas. What I generally encourage is if there is less than 10 to 20 of them in that mob, that you don't deplete more than half of them, and that if you have the food for them to be fed to, you know, mate and make new ones, that you actually feed the entire population to do the mating before you do any culling, and that you avoid ever culling the young." | Owner, 2026-12-05 |
| How a test sitting is run | One login and a battery of tests, without repeating the set-up "when you're already back at that sort of starting point to just go" (rules B1 to B9) | Owner, 2026-12-05 |
| Planted trees | "if there are planted trees that you're taking down, the rule of thumb is that you will harvest the entire tree, not leave any hanging, and then when you gather the saplings from it, you would replant the sapling for the tree in the spot where the tree sapling originally grew from. And then you would move on." Enough trees taken that way give what is needed | Owner, 2026-12-05 |
| Supplies in a test | "it is always okay to switch into creative mode, open your inventory, and you can generate directly into your inventory, or you can use the commands to add those items and quantities into your inventory directly as an op without moving modes. But if you're testing harvesting, definitely interact with the real world with the intention to maintain and replant". For materials and transactions: "use op commands to pre-supply yourself and then attempt the transaction" | Owner, 2026-12-05 |
| Whom it defends | Owner, 2026-12-25: "Owner's pets too (Recommended)". Reading: it also protects the owner's tamed animals; villagers are left out. Livestock and other players: not asked; open. Built for the Paper plugin with issue 418 (Tested headless in run 52015738022 on afb06f8e); for the mod Not built; not tried in play while Claude's runs are on peaceful | Owner, 2026-12-25 |
| Chests | Open: which may it open, and may it put things away? | |
| Fuel | Open: what may it burn, and what never? | |
| Floating crowns | Answered by the rule on planted trees: none is left hanging. A companion does not need to reach a high top: the tall trees are kept (next row) | Owner, 2026-12-05 |
| Giant trees | "Actually I leave the giant trees. They are the generated ones I like to keep. We cull the ones that are smaller than 6 or 7 blocks tall." And, asked which: "Wood logs for trunk height 6 ok to take 7 you leave." | Owner, 2026-12-05 |
| Interruptions | "If interrupted, they would use Eisenhower matrix style triage until all backlog hanging tasks are cleared." | Owner, 2026-12-05 |
| Getting round a fence | "When I am at the side of the house and run around the fenced front in to the house, the ranger character is stuck because it is trying to hop the fence rather than run around the fence like I did." Seen by the owner at the spawn house, with two screenshots: the companion at the corner where the yard's fence meets the house wall, jumping at the fence | Owner, 2026-12-05 |
| Teleporting | "Ranger should not be teleporting to me". Said after a retest in which the companion, brought beside its owner by the 24-block catch-up, was put against a dirt wall and died there. Asked which arrivals may still place it beside them: "Only on /companion come" | Owner, 2026-12-05 |
| Appearing at login | "A, but companions tbh should be at this minion level and cohort level just appearing at login if you are using the mod, within 1 chunk". Said when asked whether the place a companion stood when their owner left should expire (option A: after a time away, with the default held in settings). On that default: "For number 1, I'm okay with 30 minutes." And of the ruling above: "I think prior feedback has tricked wrong. I didn't want them constantly moving to in front of me no matter what was happening during the early tests". So "Only on /companion come" is about play; it had been read as covering login too (the Epic 0 design, decision 38) | Owner, 2026-12-08 |
| Doors and gates | Owner, 2026-12-06: "Yes to all.", to this ruling as it was put: "Doors and gates: open and close behind it; wooden doors and fence gates only." Built on Paper for every walk that goes round, to its owner, to a bed and to drops (the owner, 2026-12-31), Tested, GitHub server run 166 at c7d18158, 2026-12-31; the work walks that go straight open none; NeoForge: Not built; issue 45 | Owner, 2026-12-06 |
| Doors left open | Owner, 2026-12-26, on a card. Asked: "You leave a door open behind you and your companion follows you through. Does the companion close it?" Answer: "Yes, close it". Covers a door or gate the owner left open that the companion passes while following; other open doors are not settled. Built on Paper, Tested, GitHub server run 166 at c7d18158, 2026-12-31; NeoForge: Not built; issue 45, design D9 | Owner, 2026-12-26 |
| Keeping up, the far limit | Owner, 2026-12-06: "Yes to all.", to this ruling as it was put: "128-block detour cut: keep as a known limit for V1." A detour that would take it more than 128 blocks from its owner is cut short, and it says it cannot keep up and where it waits; issue 43 | Owner, 2026-12-06 |
| Lying down in a bed | Owner, 2026-12-06: "Yes to all.", to this ruling as it was put: "Bed placement: walk to the bed and lie down from beside it." It is not put on a bed from a distance. Built that way for the Paper plugin on issue 44 (the walk, and giving the bed back as its area unloads, Tested headless on 2026-12-26; the manual cases SLP-01 and SLP-02 are owed); not yet for the mod. A low ceiling over the bed is issue 47, not built | Owner, 2026-12-06 |
| A drop on the way | Owner, 2026-12-06: "Yes to all.", to this ruling as it was put: "Drops over 3 blocks: keep, go round, else wait." As built: it does not walk off a drop of more than 3 blocks | Owner, 2026-12-06 |
| The stuck line | Owner, 2026-12-06: "Yes to all.", to this ruling as it was put: "'Cannot find a way' line: add the place it waits; the wording stays the owner's." The wording, confirmed the same day: "Ranger cannot find a way to you. It waits at x y z." Built with #59, as "They wait at x y z.": every line a player is shown says "they" (the owner, 2026-12-08). Not yet seen in a client. | Owner, 2026-12-06 |
| Follow against a step in hand | Owner, 2026-12-06: "Yes to all.", to this ruling as it was put: "Follow against a step in hand: finish the plant-back, then follow." A follow given in the middle of a harvest waits for the seed to go back (F2), then is obeyed. Built, evidence Tested headless: its check (`triage_follow_mid_plot`) passed in five full runs in GitHub run 51996715669 | Owner, 2026-12-06 |
| Night | Owner, 2026-12-25: "It should mirror the player activity i would think". Then, 2026-12-26, on a card. Asked: "You ruled that at night companions should mirror what you're doing. What should they go by?" Answer: "Whether you sleep". The card said: "They stay out until you get into a bed, then go to bed themselves, wherever you are." (Not chosen: "Where you are (Recommended)", "Both".) Reading: the companion stays out until its owner gets into a bed, then goes to bed itself, wherever the owner is. It no longer goes home at dusk, and it does not go home when the owner does; the owner's sleep is the signal, not where the owner is. What was built before issue 417 (the Paper plugin, issue 44): with its owner asleep, a companion that follows within 16 blocks walks to the nearest empty bed within 8 blocks of the owner's, else lies on the floor beside the owner's bed, else where it stands ([lying-down design](lie-down-in-a-bed-design.md), section 2). Then, 2026-12-26, on a card. Asked: "When you go to bed and there's no free bed nearby, what should your companion do?" Answer, in the owner's own words: "If there is a bed that is empty and untaken within 30 blocks, they can go seek out that bed if they don't come to harm and there's no monsters nearby. Otherwise, if there's no bed, they can stand guard by the player's bed until dawn." Reading: this replaces the built fall-back to the floor beside the owner's bed, and lets the 16-block leash yield for the way to a bed at night. The 30 blocks are the range of the search, 30 across and 2 up or down (`BedReach`), with no limit on the length of the way round. Reading: a bed whose way is not safe (harm on the way, or a monster near) counts like no bed. With no such bed, the companion stands guard by its owner's bed until dawn. Reading (ours, by PO Winterqueen; the owner can change it): the 30 blocks are measured from the owner's bed (the range in which a bed is looked for, not a limit on the length of the way: a safe detour is allowed), since the question was about a free bed near it and the other half of the answer puts the companion there. Then, 2026-12-26, about 17:55 CT, on a card. Asked: "At night, a monster near your companion keeps it from going to bed, so it stands guard. If the monster is gone later that night, what should the companion do?" Option A: "Go to bed then (Recommended)": "It looks again every so often and lies down once it's safe. It still guards for as long as there is danger." Answer, in the owner's own words: "A, but the companion can ONLY sleep in beds". Reading (ours): on guard it looks again every 10 seconds (200 ticks, `NightBeds`), until its owner gets up; a bed that failed closes only itself, four are tried at most before it stands guard, and one that a search found no way to stays closed for the night; the sleeping pose can no longer be asked for by command. Then, 2026-12-26, about 18:15 CT, on a card. Asked: "How far up or down should a monster still keep your companion out of bed?" Answer: "5 up or down, like players (Recommended)"; the option said that sideways it stays at 10. Reading (ours): the 5 up or down count from where the monster stands, for the bed and for the companion alike, as it sets off, on guard and as it lies down; the game counts 8 sideways and 5 up or down for a player's bed (read in its 26.3 source, `ServerPlayer.startSleepInBed`). The rule for coming back after death stays 10 each way. Built for the Paper plugin with issue 417 (`Sleep`; Tested headless on 2026-12-26 in run 52029772921 on 6108cffc, and the 5 up or down in run 52035258958 on 3509c2e6); for the mod Not built. A monster is near within 10 blocks sideways (Reading, ours, then in the owner's card), and until dawn is until the owner gets up (Reading, ours) | Owner, 2026-12-25 and 2026-12-26 |
| Return after death | Owner, 2026-12-25: "3, when adventuring for now, mechanics can evolve later". Reading: option 3 was "Beside you, once safe"; beside the player while adventuring, otherwise the demo's rule (the owner's home, once safe). On what counts as adventuring, Owner, 2026-12-26, on a card. Asked: "You ruled that a companion who dies while you're both adventuring comes back beside you once it's safe, and otherwise comes back at your home. What should count as adventuring?" Answer: "Away from home (Recommended)". The card said: "You're more than a set distance from your bed or respawn point, or in the Nether or the End. The game always knows this, so nobody has to announce anything." Then, on how far: Owner, 2026-12-26, on a card. Asked: "How far from your bed or respawn point do you have to be to count as adventuring? If a companion dies while you're that far away, it comes back beside you; any closer, it comes back at home. The Nether and the End always count." Answer: "128 blocks (Recommended)". Reading: the subject is the player. A companion is adventuring when its owner is more than 128 blocks from the owner's own bed or respawn point, or is in the Nether or the End; the game knows this. Settled: the number is 128, no longer a proposal. Built for the Paper plugin with issue 419 (`ReturnRule` in the core; Tested headless in run 52015738022 on afb06f8e; the played case CMB-23 is Not run); for the mod Not built | Owner, 2026-12-25 and 2026-12-26 |
| AI app closed mid-play | Owner, 2026-12-25: "1, for up to 200sec then 2". Reading: option 1 was "Keep the last order", option 2 "Leave"; keep the last order for up to 200 seconds, then leave, when the AI app is closed mid-play and in no other case. On when the 200 seconds start, Owner, 2026-12-26, on a card. Asked: "When the AI app closes mid-play, companions keep their last order for up to 200 seconds and then leave. When should those 200 seconds start?" Answer: "At the last contact (Recommended)". The card said: "The count starts when the app was last heard from, so they leave after 200 seconds in all. The game's "gone" line comes at 120 seconds, 80 seconds before they go." Reading: the 200 seconds count from the last time the AI app was heard from, so the companion leaves 200 seconds after that contact, in all. The game's own "gone" line is counted from the last wait_for_event arrival with no wait call open, or comes at once on a stop (loop contract, section 4); 120 seconds is a setting. The card's "80 seconds before they go" holds only at the default, if that wait was the last contact and there was no stop. Applies to the AI app closed mid-play only. What becomes of what it carries, Owner, 2026-12-26, on cards: "Kept for its return (Recommended)", and what brings it back: "AI app or command (Recommended)". Built on Paper. `/companion come` is Tested on Paper in trial runs 33, 34 and 52 (GitHub runs 52044963513, 52050612872 and 52070658204); the AI app's own contact (slice 1b) is Tested in trial run 52 alone (GitHub run 52070658204): a message that reaches the endpoint while exactly one companion is put away brings that one back, at the next once-a-second question of the main server thread; with two put away, or while it is still leaving, a contact brings back none, and an owner who is offline or in a second login's wait is not brought back. The AI app is told once, on its first wait call after the return (event `returned`, Proposed). On the mod: Not built. | Owner, 2026-12-25 and 2026-12-26 |
| Chat | Open: how much may it say? | |

**First harvest by play, 2026-12-05.** At a farm beside the spawn house, on foot: an oak in a row of trees between a wheat field and a paddock, and the field itself. The wheat went as a player would do it: eight ripe plants taken and each plot planted again. The oak did not: 12 of its 21 logs cut, 9 left in the air, no sapling found and so none planted, and a torch from the tree carried off (T1, T2, L5). Claude finished the tree and set the sapling by command. What the session taught about looking: the row of trees stood on managed ground, lit and fenced, with bees about; a player would check a tree for a bees' nest and for torches before felling it.

**First visit, 2026-12-05.** Claude looked at the owner's world from the air, in creative flight, and walked nothing. The route is as the owner described it: a rail runs west from the spawn house past one small junction to a round plaza with a target-shaped hub, and from there a wide paved track runs north over a causeway into the city. Seen at the city's edge: a long glass-roofed rail hall, a very large glass-walled park, plazas, a row of planted trees along the track and a grove of cherry trees round a red building. Every tree seen inside the city reads as planted scenery (T3, V2). The walls, the golems, the beds and the villagers were not looked at.

## 10. Standards alignment

| Element | Standard and its term | Disposition | Reason |
|---|---|---|---|
| Testing by play | Exploratory testing, an experience-based technique (ISTQB) | Adopt | |
| Sessions with a charter, a time box and a debrief | Session-based test management (Bach) | Adopt | Section 6 |
| Tours | Exploratory testing tours (Whittaker) | Adapt | The tours are named for this game |
| The friend test | Test oracle heuristics: consistency with comparable products and with user expectations (Bach and Bolton) | Adapt | Reduced to the two that a game needs |
| Players | Personas, and use case testing (ISTQB) | Adopt | |
| The cases in the manual plans | Acceptance test, checklist-based (ISTQB) | Adopt | Unchanged. This file adds a second, exploratory level beside them |
| Harm ladder | Severity classification; risk classification of an agent's actions (CAF AI agents, NIST AI RMF "Map") | Adapt | Graded by what the player loses |
| Section 8 | The tiered decision model and shift-left of the owner's agentic engineering standards, sections 5 and 6 | Adopt | |
| Section 8, later | Behaviour trees and utility AI for an embodied agent | Not yet chosen | For the design of the driving feature |
| The heuristic IDs | None named. No search was made for version 0.1: look for an established catalogue of player conduct before version 1.0 | Local, for now | A catalogue of the project's own, kept small |

## 11. Keeping this file

1. A heuristic keeps its ID. New ones go at the end of their group.
2. Each has a status: **Estimate** (Claude's account, unchecked), **Owner** (the owner said so, with the date) or **Seen** (seen in a play session, with the session). At version 0.14 L2, L7, L8, L9, D5, N7, M5, T1, T2, T7, F2, V6, V8, X5, A1 to A4, R13, R14 and the battery rules B1 to B9 are Owner, M6 is Seen and the rest are Estimate.
3. A finding in a test plan cites the heuristic it breaks and its harm level.
4. A heuristic that becomes a rule in code is linked from here to the rule and its check.
5. When the owner corrects one, the owner's words are quoted in section 9 and the heuristic is changed to match.
6. Whenever the owner describes how they play or how their world works, it is written in here in the same session, in their words, and turned into a heuristic if it is one. The owner, 2026-12-05: "these are the types of concepts ... that we're going to want to add into the player heuristics type of markdown notes for our auto mode that we're keeping. That way you can pick up these pieces of knowledge of how a player thinks as I'm describing them to you like this."
