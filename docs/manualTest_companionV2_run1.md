# Run 1 checklist: V2 behaviours

One pass through the three V2 plans ([crafting and smelting](manualTest_companionCrafting.md), [gathering](manualTest_companionGathering.md), [hunger](manualTest_companionHunger.md)) on the build the server runs. The server runs `main` and is redeployed after every merge, so read the build off it: `/version HalloniaBodySpike` in game shows `0.0.1+<commit>`, and the server log has `SPIKE|build|0.0.1+<commit>` at start. Give that commit with a result. (The five cases added with `64c1f4f` on 2026-12-04 are REQ-16, GTH-31, GTH-32, HUN-09 and HUN-36.) All 127 cases are here once. Each case is a task with its own sub-steps, so no case sends you to another case to find out what to do. The plans stay the record: results from this run are written back into them.

- **Server:** `localhost:25598`, unmodded Minecraft 26.3 client. V2 now runs on the old V1 port; the V1 server is retired. The companion is "Ranger".
- **Lines quoted in results:** the game's lines call the companion "they" since 2026-12-08 (the owner: companions are "they", not "it"). A result recorded before that quotes the lines as they read then.
- **Time (estimate):** part 1 about 15 minutes, part 2 about 15, part 3 about 35 (seven and a half of them waiting), part 4 about 45, part 5 about 45.
- **In pieces:** every case states where it starts, so you can stop after any case and pick up at any other.
- **Reporting:** say or type the case ID and the result, for example "REQ-04 pass" or "REQ-05 fail, a log stayed in the trade slot". Anything not mentioned stays "Not run".
- **Evidence:** `F2` for a screenshot (`F5` third person, `F1` hides the hotbar). `Win`+`Alt`+`R` records, for anything about motion. The server log records every craft, smelt, meal and broken block by itself, and Claude reads it.
- **The body cases:** the 76 cases in [the run 3 checklist](manualTest_companionBody_run3.md) are run against this same server. Five of them no longer apply: TRD-01 and TRD-02 (REQ-01 onward replaces them), and EAT-02, EAT-03 and EAT-06 (HUN-20, HUN-22 and HUN-32 replace them).
- **The world:** parts 1 to 4 were run in the flat standard test world. Since 2026-12-05 the test server runs a copy of a world the owner has played in instead, so [Places in the test world](#places-in-the-test-world) and every coordinate in this file describe a world that is no longer served. Part 5, and any rerun, is to be set up by play: see [player heuristics](player-heuristics.md).

## How a case is written

- [ ] **ID** Name of the case
  - [ ] Where it starts, then each step in order.
  - [ ] **Check:** what should be true. A case passes when every check holds.

A step marked "added" or "changed" is not in the plan: it is a tip or a different way to set the case off, and it says whether it is an estimate or untested.

## When Claude drives the client

Run 1 was driven this way from 2026-12-05: Claude opens the launcher, joins the server and works the game with screenshots, clicks and typed chat, while the owner watches.

| It can | It cannot |
|---|---|
| Type any chat command | Hold `Shift` during a click, so no sneak and right-click and no shift-click |
| Click slots, trade lines and result slots; scroll a list; hover for a tooltip | Turn the view with the mouse. `/tp @s ~ ~ ~ ~90 ~` turns it instead. |
| Right-click what the crosshair is on | Read small numbers drawn on items. The screen is captured at about a third of its size. |
| Hold a key to walk | Anything timed to less than a few seconds |

So, in a result from this way of running:

- "Sneak and right-click Ranger" was done as `/companion trade`, and "shift-click" as pick up and put down.
- Chat lines and item counts come from the client's own log (`.minecraft/logs/latest.log`, the `[CHAT]` lines), where `/clear @s <item> 0` counts an item without removing it and `/data get entity @s Inventory` lists what the player carries. Crafts, smelts and errands come from the server log. Screens and tooltips are read from the screen.
- A step that needs `Shift`, or a judgement about motion, stays with the owner. REQ-08 is the first.
- A block is placed or removed by command, not by hand: `/execute at @e[type=minecraft:mannequin,limit=1,sort=nearest] run setblock ~6 ~ ~ minecraft:crafting_table` puts a table 6 blocks from Ranger, and `/fill <corner> <corner> minecraft:air replace minecraft:crafting_table` takes tables away.
- Where a case needs an order to arrive while Ranger walks (CRF-08, CRF-10), the server is slowed with `/tick rate 5` and put back with `/tick rate 20`.
- Ranger's position and what it wears are read with `/data get entity @e[type=minecraft:mannequin,limit=1,sort=nearest] Pos` (or `equipment`).
- A furnace is set down empty with `/setblock <x> <y> <z> minecraft:furnace` and read with `/data get block <x> <y> <z> Items`. What Ranger's pack holds is counted by moving a stack to the player and reading the player's inventory.
- One call to the tool lasts five minutes at most, so a long wait is split into waits of a minute or two.
- To throw an item down, press the client's own drop key, which on the owner's client is the comma and not `Q`. Look down at about 60 degrees to land it one block ahead.
- A tree is placed at fixed coordinates (`/place feature minecraft:oak 46 -60 20`) so that it can be tested and removed by command. `/execute if block 46 -56 20 minecraft:oak_log` tells an oak of 5 or more logs from one of 4: an oak of 4 has its leaves at head height, which hides the work and behaves differently (GTH-12). After a case, `/fill <corner> <corner> minecraft:air replace #minecraft:logs`, the same for `#minecraft:leaves` and `#minecraft:saplings`, and `/kill @e[type=minecraft:item,distance=..30]`. The count each `/fill` reports is how many blocks were still there.
- Daylight lasts about ten minutes from `/time set 1000`, so the time is set again every few cases.
- Stand more than a block from where drops land: a player in creative picks them up before Ranger does.
- A bed is set by command just before it is used (`/setblock` for the head, then the foot), and the player stands within 3 blocks of its head. A bed left free for half a minute is taken by a villager.
- `/companion mob zombie` puts the zombie 8 blocks ahead of where the player looks. It goes for a villager or a wandering trader before it goes for Ranger, so look away from them, and not at a spot under leaves.
- With `/tick rate 5` the work is slow enough to see the tool in its hand and to read `equipment.mainhand` while it cuts.

## Named steps

| Name | What to do |
|---|---|
| Fresh Ranger | `/companion fresh`, from build `d7a187d` on: a new Ranger with its iron kit worn, 8 bread and nothing else, food 20, without leaving the server. What was in its pack is gone. Before that build: disconnect and join again. Your own inventory, the world and the difficulty stay as they were. |
| Empty hands | `/clear @s` |
| Load the pack | `/give @s <item> <count>`, right-click Ranger without sneaking, shift-click the item (it goes to the top four rows), `Esc`. |
| Request screen | Sneak and right-click Ranger, or `/companion trade`. |
| Look in the pack | Right-click Ranger without sneaking, or `/companion pack`. |
| Take the bread out, put it back | Shift-click it in the pack screen. |
| Hurt Ranger by N | `/damage @e[type=minecraft:mannequin,limit=1,sort=nearest] N`. A vanilla command, untried on this build. Fallback: `/gamemode survival` and punch it. |
| Kill Ranger | `/kill @e[type=minecraft:mannequin]` |
| Plant an oak | `/place feature minecraft:oak ~4 ~ ~`. Untried on this build. Fallback: `/give @s oak_sapling 4`, `/give @s bone_meal 32`, plant and feed. Other trees take `birch`, `spruce`, `fancy_oak`, `acacia` or `dark_oak` in the same command. |
| Fill the pack | `/give @s cobblestone 2240`, open the pack, shift-click each stack until no slot in the top four rows is free. What does not fit stays with you. |
| A smelt to watch | Fresh Ranger. Place a furnace within 8 blocks of Ranger and leave it empty. Load the pack with 10 oak logs. `/companion smelt charcoal`. It lasts about 90 seconds (estimate: 9 logs at 10 seconds each). |
| A field | Stand on grass with 8 clear blocks to one side and do not move between the two commands: `/fill ~1 ~-1 ~ ~8 ~-1 ~ minecraft:farmland[moisture=7]`, then `/fill ~1 ~ ~ ~8 ~ ~ minecraft:wheat[age=7]`. Untested helper. Fallback: a hoe, seeds and bone meal. Do not use `/setblock ~ ~ ~` while standing on farmland: it replaces the farmland. |

## Places in the test world

Until 2026-12-05 the server ran the [standard test world](../spikes/body-paper/test-world/README.md), and this table is that world's. North is negative z.

| Place | Go there | What is there |
|---|---|---|
| World spawn | `/tp @s 0 -60 0` | Where you join |
| Yard | `/tp @s 0 -60 -2` | Crafting table at 3 -4, furnace at 5 -4, chest at 7 -4, two beds at -3 -4 and -6 -4. Four oaks to the west, a birch at 12 -8, a spruce at 18 -5. |
| Trades row | `/tp @s 0 -60 -45` | 13 buildings, one for each profession, each with its villager |
| Farm | `/tp @s 30 -60 -25` | The farmer's building: crops and two composters |
| Town | `/tp @s 0 -60 150` | Streets, houses with beds, two bells, an iron golem |
| Open ground | `/tp @s 40 -60 20` | Grass, with no crafting table, furnace or tree in reach |

- Where a case says to place a crafting table, a furnace or a bed, the yard's will do: stand in the yard.
- Where a case needs none within 8 blocks, or no tree within 12, go to open ground first.
- Where a case says to plant an oak, a yard tree will do while one still stands.
- To put the world back as it was built, tell Claude "reset the test world". The server has to stop for about a minute.

## Part 1: the request screen

`/difficulty peaceful`, `/gamemode creative`, `/time set day`.

The list on the request screen is built from Ranger's pack and from what you carry, so "you carry nothing" matters. It shows only recipes the items satisfy as they stand, in alphabetical order: first what the pack can make alone, then what it can smelt, then lines that need your items.

- [ ] **REQ-02** Nothing to offer
  - [x] Start: Fresh Ranger. `/clear @s`.
  - [ ] Sneak and right-click Ranger.
  - [x] **Check:** no screen opens.
  - [x] **Check:** chat says Ranger can make nothing yet and what to put in its pack.
  - **Run 1, `29e5c8f`: partial.** No screen, and the chat line "Ranger can make nothing from its pack or from what you carry. Put logs, planks or ore in its pack (right-click it) and ask again." Opened with `/companion trade`, not by sneak and right-click. The sneak and right-click part of the case was not checked.

- [ ] **REQ-01** The list
  - [x] Start: Fresh Ranger. `/clear @s`.
  - [x] `/give @s oak_log 2`. Right-click Ranger without sneaking. Shift-click the logs. `Esc`. You now carry nothing.
  - [x] Sneak and right-click Ranger.
  - [x] **Check:** a trade screen titled "Ranger can make" opens.
  - [ ] **Check:** it has two lines: 1 oak log for 4 oak planks, and 2 oak logs for 2 charcoal.
  - [x] Leave the screen open if you go on to REQ-03.
  - **Run 1, `29e5c8f`: partial.** The title and both lines seen; the tooltips give 1 oak_log and 2 oak_log. The counts drawn on the lines themselves were too small to read from the screen capture. Opened with `/companion trade`, not by sneak and right-click.

- [x] **REQ-03** Tooltip
  - [x] Start: the request screen is open, Ranger's pack holds 2 oak logs, you carry nothing. (Straight after REQ-01 it is. Otherwise: Fresh Ranger, `/clear @s`, `/give @s oak_log 2`, right-click Ranger, shift-click the logs, `Esc`, sneak and right-click Ranger.)
  - [x] Hover over the planks on the right of the first line.
  - [x] **Check:** the tooltip reads "Uses from its pack: 1 oak_log" and "Choose this line to ask for it".
  - [x] Hover over the charcoal on the right of the second line.
  - [x] **Check:** the tooltip reads "Smelts all it holds: 2 oak_log", "Choose this line to ask for it" and "In a furnace within 8 blocks".
  - [x] `Esc`.
  - **Run 1, `29e5c8f`: pass.** Both tooltips read as expected, each under the item's name.

- [ ] **REQ-15** By command
  - [x] Start: Ranger's pack holds 2 oak logs, you carry nothing, no screen is open. (Straight after REQ-03 it is so. Otherwise: Fresh Ranger, `/clear @s`, `/give @s oak_log 2`, right-click Ranger, shift-click the logs, `Esc`.)
  - [x] `/companion trade`
  - [ ] **Check:** the same screen as sneak and right-click: titled "Ranger can make", with the planks line and the charcoal line.
  - [x] `Esc`.
  - **Run 1, `29e5c8f`: partial.** The command opens the screen with both lines. It was not compared with sneak and right-click, which Claude could not do.

- [x] **REQ-13** Nothing can be bought
  - [x] Start: Ranger's pack holds 2 oak logs, you carry nothing. (Straight after REQ-15 it is so. Otherwise: Fresh Ranger, `/clear @s`, `/give @s oak_log 2`, right-click Ranger, shift-click the logs, `Esc`.)
  - [x] `/give @s oak_log 1`. Keep this one.
  - [x] Sneak and right-click Ranger. Do not click a line.
  - [x] Pick up your oak log and put it in the left of the two trade slots.
  - [x] If planks show in the result slot, click them.
  - [x] **Check:** you get no planks.
  - [x] `Esc`.
  - [x] **Check:** you still have your log.
  - [x] `/clear @s`.
  - **Run 1, `29e5c8f`: pass.** Planks showed in the result slot; clicking them gave nothing and chat said "Ranger needs nothing from you for that. Choose its line to ask for it." The log came back on `Esc`.

- [x] **REQ-04** Choosing a line is the request
  - [x] Start: Ranger's pack holds 2 oak logs and no planks; you carry nothing. (Straight after REQ-13 it does. Otherwise: Fresh Ranger, `/clear @s`, `/give @s oak_log 2`, right-click Ranger, shift-click the logs, `Esc`.)
  - [x] Sneak and right-click Ranger.
  - [x] Left-click the oak planks line in the list on the left, once.
  - [x] **Check:** the screen closes by itself.
  - [x] **Check:** chat reads "Ranger crafted 4 oak_planks from 1 oak_log. Look in its pack."
  - [x] Right-click Ranger without sneaking.
  - [x] **Check:** its pack holds 4 oak planks and 1 oak log.
  - **Run 1, `29e5c8f`: pass.** The screen closed by itself, chat as expected, and the server log has `crafted 4 oak_planks from 1 oak_log`. Seen in a client for the first time.

- [x] **REQ-05** Your items are left alone
  - [x] Start: Fresh Ranger. `/clear @s`.
  - [x] `/give @s oak_log 2`. Right-click Ranger, shift-click the logs, `Esc`.
  - [x] `/give @s oak_log 3`. Keep these three.
  - [x] Sneak and right-click Ranger. With logs on you another line (oak wood) may show; ignore it.
  - [x] Left-click the oak planks line.
  - [x] **Check:** the screen closes by itself, and chat reads "Ranger crafted 4 oak_planks from 1 oak_log. Look in its pack."
  - [x] **Check:** you still have all 3 of your logs.
  - [x] **Check:** no item is left on your cursor, and none was left showing in the trade slots.
  - [x] **Check:** Ranger's pack holds 4 oak planks and 1 oak log.
  - **Run 1, `29e5c8f`: pass.** Carried 3 logs, still 3 after the click (counted by `/clear`). With logs carried a third line showed, as the checklist says it may.

- [x] **REQ-06** A line that needs your items
  - [x] Start: Fresh Ranger. `/clear @s`.
  - [x] `/give @s oak_log 2`. Right-click Ranger, shift-click the logs, `Esc`.
  - [x] `/give @s coal 1` and `/give @s stick 5`. Keep them.
  - [x] Sneak and right-click Ranger.
  - [x] **Check:** a third line shows: 1 coal and 1 stick for 4 torches.
  - [x] Hover over the torches on that line.
  - [x] **Check:** the tooltip reads "Needs from you: 1 coal, 1 stick" and "Choose this line, then click the result to hand them over".
  - [x] Left-click the torch line.
  - [x] **Check:** your coal and sticks sit in the two trade slots and torches show in the result slot.
  - [x] **Check:** nothing has been made yet: no chat line, and the screen is still open.
  - [x] Leave the screen open if you go on to REQ-10.
  - **Run 1, `29e5c8f`: pass.** Third line and tooltip as expected; after the click coal and sticks sat in the trade slots, torches in the result slot, no chat line, screen open.

- [x] **REQ-10** Changing your mind
  - [x] Start: the request screen is open with your coal and sticks in the two trade slots and torches in the result slot. (Straight after REQ-06 it is. Otherwise: Fresh Ranger, `/clear @s`, `/give @s oak_log 2`, right-click Ranger, shift-click the logs, `Esc`, `/give @s coal 1`, `/give @s stick 5`, sneak and right-click Ranger, left-click the torch line.)
  - [x] Press `Esc`. Do not click the result.
  - [x] **Check:** the coal and the 5 sticks are back in your inventory.
  - [x] **Check:** nothing was made: no chat line, and no torches in Ranger's pack.
  - **Run 1, `29e5c8f`: pass.** 1 coal and 5 sticks back after `Esc`; no chat line and no craft in the server log.

- [x] **REQ-07** Handing over
  - [x] Start: Ranger's pack holds 2 oak logs; you carry 1 coal and 5 sticks. (Straight after REQ-10 it is so. Otherwise: Fresh Ranger, `/clear @s`, `/give @s oak_log 2`, right-click Ranger, shift-click the logs, `Esc`, `/give @s coal 1`, `/give @s stick 5`.)
  - [x] Sneak and right-click Ranger.
  - [x] Left-click the torch line. Your coal and sticks move into the trade slots.
  - [x] Left-click the torches in the result slot.
  - [x] **Check:** you get no torches.
  - [x] **Check:** the screen closes.
  - [x] **Check:** chat reads "Ranger crafted 4 torch from 1 coal, 1 stick. Look in its pack."
  - [x] Right-click Ranger without sneaking.
  - [x] **Check:** the pack holds 4 torches.
  - **Run 1, `29e5c8f`: pass.** Chat as expected, no torch on the player, torches in the pack; the server log has `crafted 4 torch from 1 coal, 1 stick`.

- [x] **REQ-09** Spare items come back
  - [x] Start: you have just handed over 1 coal and 1 stick for torches while carrying 1 coal and 5 sticks, and the screen has closed. (Straight after REQ-07 it is so. Otherwise: Fresh Ranger, `/clear @s`, `/give @s oak_log 2`, right-click Ranger, shift-click the logs, `Esc`, `/give @s coal 1`, `/give @s stick 5`, sneak and right-click Ranger, left-click the torch line, left-click the torches in the result slot.)
  - [x] Open your own inventory (`E`).
  - [x] **Check:** 4 sticks are back with you.
  - [x] **Check:** the coal is gone.
  - **Run 1, `29e5c8f`: pass.** 4 sticks and no coal on the player afterwards (counted by `/clear ... 0`).

- [ ] **REQ-08** Shift-click hands over too
  - [ ] Start: Ranger's pack holds 2 oak logs (torches from earlier do not matter); you carry sticks and no coal. (Straight after REQ-09 it is so, with 4 sticks. Otherwise: Fresh Ranger, `/clear @s`, `/give @s oak_log 2`, right-click Ranger, shift-click the logs, `Esc`, `/give @s stick 5`.)
  - [ ] `/give @s coal 1`.
  - [ ] Sneak and right-click Ranger.
  - [ ] Left-click the torch line. Your coal and sticks move into the trade slots.
  - [ ] Shift-click the torches in the result slot.
  - [ ] **Check:** the screen closes, and chat reads "Ranger crafted 4 torch from 1 coal, 1 stick. Look in its pack."
  - [ ] **Check:** no torch reaches your inventory.
  - [ ] **Check:** Ranger's pack holds 4 more torches than before.
  - **Run 1, `29e5c8f`: not run.** Not tried. It needs Shift held during a click, which the tool Claude drives the client with cannot do. For the owner.

- [x] **REQ-11** Three kinds of ingredient
  - [x] Start: Fresh Ranger. `/clear @s`.
  - [x] `/give @s brown_mushroom 1`, `/give @s spider_eye 1`, `/give @s sugar 1`.
  - [x] Right-click Ranger. Shift-click each of the three items. `Esc`. You now carry nothing.
  - [x] Sneak and right-click Ranger.
  - [x] **Check:** one line for a fermented spider eye, showing two of the three ingredients.
  - [x] Hover over the fermented spider eye.
  - [x] **Check:** the tooltip lists all three ingredients.
  - [x] Left-click the line.
  - [x] **Check:** it makes one: the screen closes, chat reports it, and the pack holds 1 fermented spider eye.
  - **Run 1, `29e5c8f`: pass.** One line showing two ingredients; the tooltip lists all three; one was made.

- [x] **REQ-12** Three kinds from you
  - [x] Start: Fresh Ranger. `/clear @s`.
  - [x] `/give @s brown_mushroom 1`, `/give @s spider_eye 1`, `/give @s sugar 1`. Keep all three; put none in the pack.
  - [x] Sneak and right-click Ranger.
  - [x] **Check:** there is no line for a fermented spider eye: the screen has two trade slots.
  - [x] Added, an estimate from the code: with nothing else on offer no screen opens at all, and chat reads "Ranger can make nothing from its pack or from what you carry. Put logs, planks or ore in its pack (right-click it) and ask again." Say which you saw.
  - [x] `/clear @s`.
  - **Run 1, `29e5c8f`: pass.** No screen opened; chat gave the "can make nothing" line of REQ-02, as the checklist estimated. Opened with `/companion trade`, not by sneak and right-click.

- [ ] **REQ-14** A line that needs a table
  - [x] Start: Fresh Ranger. `/clear @s`.
  - [x] `/give @s oak_planks 3` and `/give @s stick 2`. Right-click Ranger, shift-click both, `Esc`.
  - [x] `/give @s crafting_table`. Place it 5 or 6 blocks from Ranger (anywhere within 8 blocks).
  - [x] Sneak and right-click Ranger. The list is long with planks and sticks in the pack: scroll to the wooden pickaxe.
  - [x] Hover over the wooden pickaxe.
  - [x] **Check:** the tooltip contains the line "At a crafting table within 8 blocks".
  - [x] Left-click the wooden pickaxe line.
  - [x] **Check:** the screen closes.
  - [ ] **Check:** Ranger walks to the table.
  - [x] **Check:** chat reports the pickaxe.
  - **Run 1, `29e5c8f`: partial.** With the yard's crafting table: tooltip, closing screen and chat ("... at the crafting table") as expected, and the server log has `going to a crafting table`. The walk was not watched: Ranger was behind the camera and crafted one second later. The tooltip does not end with the table line: the game adds its own attack lines for a tool below it. The tooltip does contain the line, and the check now says so.

- [x] **REQ-16** A hand-over with no room is refused
  - [x] Start: Fresh Ranger. `/clear @s`.
  - [x] `/give @s oak_planks 1`. Right-click Ranger, shift-click the plank, `Esc`.
  - [x] `/give @s cobblestone 2176` (34 stacks). Right-click Ranger and shift-click every stack, `Esc`. The top four rows are now full: 34 of cobblestone, the bread, the plank.
  - [x] `/give @s oak_planks[custom_name="Heirloom"] 1`. Keep it.
  - [x] Sneak and right-click Ranger. Left-click the stick line. Added, not known: if the named plank does not move into a trade slot by itself, put it there by hand.
  - [x] Left-click the sticks in the result slot.
  - [x] **Check:** chat reads "Ranger has no room in its pack for 1 oak_planks. Nothing was taken."
  - [x] **Check:** the named plank is still in the trade slot.
  - [x] `Esc`.
  - [x] **Check:** the named plank is back in your inventory, still named.
  - [x] `/clear @s`.
  - **Run 1, `29e5c8f`: pass.** Chat as expected; the named plank moved into the trade slot by itself when the line was chosen, stayed there after the click, and came back still named on `Esc`; the pack was unchanged.

## Part 2: crafting by command

Peaceful, creative, day. No crafting table within 8 blocks of Ranger unless a step places one: break any left over from part 1.

- [ ] **CRF-01** From the pack, no table
  - [x] Start: Fresh Ranger. No crafting table within 8 blocks.
  - [x] `/give @s oak_log 3`. Right-click Ranger, shift-click the logs, `Esc`.
  - [x] `/companion craft oak_planks 8`
  - [x] **Check:** chat reads "Ranger crafted 8 oak_planks from 2 oak_log. Look in its pack."
  - [ ] **Check:** one arm swing.
  - [x] **Check:** the pack holds 8 planks and 1 log.
  - **Run 1, `29e5c8f`: partial.** Chat as expected and the server log has `crafted 8 oak_planks from 2 oak_log`; the pack showed planks and a log. The arm swing was not watched: Claude sees a screenshot every second or so.

- [x] **CRF-05** Needed items are made first
  - [x] Start: Fresh Ranger.
  - [x] `/give @s oak_log 1`. Right-click Ranger, shift-click the log, `Esc`.
  - [x] `/companion craft stick 4`
  - [x] **Check:** chat reports 4 sticks.
  - [x] **Check:** the pack holds 4 sticks and 2 planks.
  - [x] **Check (Claude reads the log):** the line `crafted 4 oak_planks from 1 oak_log on the way to stick` comes first.
  - **Run 1, `29e5c8f`: pass.** The server log has `crafted 4 oak_planks from 1 oak_log on the way to stick` and then `crafted 4 stick from 2 oak_planks`; chat reported the sticks.

- [x] **CRF-06** Missing ingredient
  - [x] Start: Fresh Ranger, so its pack holds no planks and no logs.
  - [x] `/companion craft stick`
  - [x] **Check:** chat reads "Ranger cannot craft stick: it needs 2 more planks of any kind."
  - **Run 1, `29e5c8f`: pass.** Chat as expected.

- [x] **CRF-12** Worn items are not ingredients
  - [x] Start: Fresh Ranger, so its pack holds only its kit and bread. This is the same start and command as CRF-06: if you have just run that, do not run it again, only look.
  - [x] `/companion craft stick`
  - [x] **Check:** it is refused: "Ranger cannot craft stick: it needs 2 more planks of any kind."
  - [x] **Check:** Ranger still wears its kit and holds its sword and shield.
  - **Run 1, `29e5c8f`: pass.** Refused as CRF-06; `/data get entity ... equipment` listed the helmet, chestplate, leggings, boots, sword and shield.

- [x] **CRF-11** Wrong words
  - [x] Start: any Ranger.
  - [x] `/companion craft`
  - [x] **Check:** a plain chat answer on how to use the command: "/companion craft <item> [count]. Items go by their game id, for example oak_planks."
  - [x] `/companion craft nosuchitem`
  - [x] **Check:** chat reads "The game has no item called nosuchitem."
  - [x] `/companion craft stick 999`
  - [x] **Check:** chat gives the allowed count: "The count is a number from 1 to ..." and the largest count.
  - **Run 1, `29e5c8f`: pass.** The three answers as expected; the count line is "The count is a number from 1 to 64."

- [x] **CRF-03** No table in reach
  - [x] Start: Fresh Ranger. No crafting table within 8 blocks.
  - [x] `/give @s oak_planks 3` and `/give @s stick 2`. Right-click Ranger, shift-click both, `Esc`.
  - [x] `/companion craft wooden_pickaxe`
  - [x] **Check:** chat reads "Ranger cannot craft wooden_pickaxe: it needs a crafting table within 8 blocks."
  - [x] **Check:** it does not move.
  - [x] **Check:** the pack is unchanged: 3 oak planks and 2 sticks.
  - **Run 1, `29e5c8f`: pass.** On open ground: the refusal as expected; its position was the same before and after, and nothing was crafted.

- [x] **CRF-04** Table too far
  - [x] Start: Ranger's pack holds 3 oak planks and 2 sticks; no crafting table within 8 blocks. (Straight after CRF-03 it is so. Otherwise: Fresh Ranger, `/give @s oak_planks 3`, `/give @s stick 2`, right-click Ranger, shift-click both, `Esc`.)
  - [x] `/give @s crafting_table`. Place it 12 blocks from Ranger.
  - [x] Walk back so that Ranger stands 12 blocks from the table.
  - [x] `/companion craft wooden_pickaxe`
  - [x] **Check:** the same refusal: "Ranger cannot craft wooden_pickaxe: it needs a crafting table within 8 blocks."
  - [x] Break the table.
  - **Run 1, `29e5c8f`: pass.** Table set 12 blocks from Ranger by command: the same refusal.

- [ ] **CRF-02** At a crafting table
  - [x] Start: Ranger's pack holds 3 oak planks and 2 sticks. (Straight after CRF-04 it does. Otherwise: Fresh Ranger, `/give @s oak_planks 3`, `/give @s stick 2`, right-click Ranger, shift-click both, `Esc`.)
  - [x] `/give @s crafting_table`. Place it 5 or 6 blocks from Ranger. Stand to one side to watch.
  - [x] `/companion craft wooden_pickaxe`
  - [x] **Check:** it walks to the table and stops within 2 blocks, facing it.
  - [ ] **Check:** it swings its arm once.
  - [x] **Check:** chat reports the pickaxe "at the crafting table".
  - [x] **Check:** then it follows you again.
  - **Run 1, `29e5c8f`: partial.** Table set 6 blocks away by command: it walked to the table and stopped 1.7 blocks from its centre, facing it (seen in screenshots, position read by command); chat reported the pickaxe "at the crafting table"; in a second run it was back 2.6 blocks from the player nine seconds later. The arm swing was not watched: Claude sees a screenshot every second or so.

- [x] **CRF-08** Table broken on the way
  - [x] Start: Fresh Ranger. `/give @s oak_planks 3`, `/give @s stick 2`, right-click Ranger, shift-click both, `Esc`.
  - [x] `/give @s crafting_table`. Place it 8 blocks from Ranger. Added: the plan says 5 or 6 blocks, but that walk takes about 1 second and 8 blocks about 2 (estimate), so 8 gives you more time.
  - [x] Stand at the table with your crosshair on it.
  - [x] `/companion craft wooden_pickaxe`, then break the table at once, while Ranger walks to it.
  - [x] **Check:** chat reads "Ranger cannot craft wooden_pickaxe: the crafting table is gone."
  - [x] **Check:** the pack is unchanged.
  - [x] If the table broke too late, say "could not time it". That is a valid report, not a fail.
  - **Run 1, `29e5c8f`: pass.** With the server slowed to 5 ticks a second so the table could be removed during the walk (`/tick rate 5`, then `/fill ... air replace crafting_table`): chat as expected, and nothing was crafted.

- [ ] **CRF-10** A new order ends it
  - [x] Start: Fresh Ranger. `/give @s oak_planks 3`, `/give @s stick 2`, right-click Ranger, shift-click both, `Esc`.
  - [x] `/give @s crafting_table`. Place it 8 blocks from Ranger (added, for time: about 2 seconds of walking, an estimate).
  - [x] Added: run `/companion follow` once now, so that it is in your chat history.
  - [x] `/companion craft wooden_pickaxe`, then at once `T`, `Up`, `Up`, `Enter` to send `/companion follow` while it walks.
  - [ ] **Check:** it turns back to you.
  - [x] **Check:** the pack is unchanged: no pickaxe.
  - [x] **Check (Claude reads the log):** the log says `errand ended early`.
  - [x] If it had crafted before the order arrived, say "could not time it". That is a valid report, not a fail.
  - **Run 1, `29e5c8f`: partial.** At 5 ticks a second: the server log has `errand ended early` one second after `going to a crafting table`, and the planks and sticks were still there for the next craft. Whether it turned back to the player was not watched.

- [ ] **CRF-09** A fight comes first
  - [x] Start: Fresh Ranger, creative. `/give @s oak_planks 3`, `/give @s stick 2`, right-click Ranger, shift-click both, `Esc`.
  - [x] `/give @s crafting_table`. Place it 5 or 6 blocks from Ranger.
  - [x] Changed from the plan: the plan spawns the zombie while Ranger walks to the table, which leaves about a second. Instead run `/companion mob zombie` first (it switches the world to easy), then `/companion craft wooden_pickaxe` straight after. This gives the order during a fight already going, so it does not test a fight that interrupts an errand in hand.
  - [x] **Check:** it fights the zombie.
  - [x] **Check:** then it goes to the table and crafts: chat reports the pickaxe.
  - [ ] **Check:** a fight that starts while it walks to the table interrupts the errand, and it goes on afterwards. Not tested.
  - [x] `/difficulty peaceful`.
  - **Run 1, `29e5c8f`: partial.** The server log has the zombie as opponent, three strikes in about a second, `no opponent`, then `going to a crafting table` and the pickaxe. The errand was asked for during the fight. The fight itself was too short to watch. On easy, slimes also spawn on the flat world. Not checked: a fight starting while Ranger walks to the table.

- [x] **CRF-07** No room
  - [x] Start: Fresh Ranger. `/clear @s`.
  - [x] `/give @s oak_log 2`. Right-click Ranger, shift-click the logs, `Esc`.
  - [x] `/give @s cobblestone 2240`. Open the pack and shift-click each stack until no slot in the top four rows is free.
  - [x] **Check before the command:** every slot of the top four rows is taken, one of them by the 2 oak logs.
  - [x] `/companion craft oak_planks`
  - [x] **Check:** chat reads "Ranger cannot craft oak_planks: its pack has no room for 4 oak_planks."
  - [x] **Check:** the pack is unchanged.
  - [x] `/clear @s`.
  - **Run 1, `29e5c8f`: pass.** With the bread, 2 oak logs and 34 stacks of cobblestone in the top four rows: chat as expected; the pack looked the same before and after.

## Part 3: smelting and fuel

Peaceful, creative, day. `/give @s furnace` once and place it where a case says. A request by `/companion smelt` does not open the furnace screen; only a request from the request screen does. Right-click the furnace yourself to look inside.

- [x] **SML-05** No furnace in reach
  - [x] Start: Fresh Ranger. No furnace within 8 blocks of Ranger.
  - [x] `/give @s oak_log 3`. Right-click Ranger, shift-click the logs, `Esc`.
  - [x] `/companion smelt charcoal`
  - [x] **Check:** chat reads "Ranger cannot smelt charcoal: it needs a furnace within 8 blocks."
  - **Run 1, `29e5c8f`: pass.** On open ground: chat as expected.

- [x] **SML-07** One log only
  - [x] Start: Fresh Ranger. Place a furnace within 8 blocks of Ranger and leave it empty.
  - [x] `/give @s oak_log 1`. Right-click Ranger, shift-click the log, `Esc`. The pack holds no other fuel.
  - [x] `/companion smelt charcoal`
  - [x] **Check:** it is refused: chat says it has no fuel left.
  - [x] **Check:** the log is still a log in the pack.
  - **Run 1, `29e5c8f`: pass.** Refused with "Ranger cannot smelt charcoal: it has no fuel left after 0 (it burns charcoal, saplings, leaf litter, planks and logs)." The log was still an oak log in the pack.

- [x] **FUE-04** Planks before logs
  - [x] Start: Fresh Ranger. An empty furnace within 8 blocks of Ranger.
  - [x] `/give @s oak_log 3`. Right-click Ranger, shift-click the logs, `Esc`.
  - [x] `/companion smelt charcoal`. Wait about 25 seconds (estimate) for the chat line.
  - [x] **Check:** the chat line says "fuel used: 1 oak_planks, then 1 charcoal".
  - [x] **Check:** the pack ends with 1 charcoal and 3 planks.
  - [x] **Check (Claude reads the log):** the log says `crafted 4 oak_planks from 1 oak_log for fuel`.
  - **Run 1, `29e5c8f`: pass.** The server log has `crafted 4 oak_planks from 1 oak_log for fuel`; chat read "... fuel used: 1 oak_planks, then 1 charcoal ..."; the pack showed charcoal and planks.

- [x] **FUE-01** Saplings before logs
  - [x] Start: Fresh Ranger. An empty furnace within 8 blocks of Ranger.
  - [x] `/give @s oak_log 2` and `/give @s oak_sapling 2`. Right-click Ranger, shift-click both, `Esc`.
  - [x] `/companion smelt charcoal`. Wait for the chat line, about 25 seconds (estimate).
  - [x] **Check:** the chat line says "fuel used: 2 oak_sapling, then 1 charcoal".
  - [x] **Check:** no log is burnt.
  - **Run 1, `29e5c8f`: pass.** Chat read "... fuel used: 2 oak_sapling, then 1 charcoal ..."; both logs became charcoal.

- [x] **FUE-02** Charcoal first
  - [x] Start: Fresh Ranger. An empty furnace within 8 blocks of Ranger.
  - [x] `/give @s charcoal 1`, `/give @s oak_sapling 4`, `/give @s oak_log 4`. Right-click Ranger, shift-click all three, `Esc`.
  - [x] `/companion smelt charcoal`. Wait for the chat line, about 45 seconds (estimate).
  - [x] **Check:** the chat line says "fuel used: 1 charcoal".
  - [x] **Check:** the 4 saplings are untouched in the pack.
  - **Run 1, `29e5c8f`: pass.** Chat read "Ranger smelted 4 charcoal, fuel used: 1 charcoal. Look in its pack." The saplings were still in the pack.

- [x] **FUE-03** Coal is never burnt
  - [x] Start: Fresh Ranger. An empty furnace within 8 blocks of Ranger.
  - [x] `/give @s raw_iron 2` and `/give @s coal 4`. Right-click Ranger, shift-click both, `Esc`. The pack holds no wood.
  - [x] `/companion smelt iron_ingot`
  - [x] **Check:** it is refused: chat says it has no fuel left, and the message names what it burns.
  - [x] **Check:** the coal and the iron are in the pack.
  - **Run 1, `29e5c8f`: pass.** Refused with "Ranger cannot smelt iron_ingot: it has no fuel left after 0 (it burns charcoal, saplings, leaf litter, planks and logs)." The raw iron and the coal were still in the pack.

- [x] **SML-09** Something that is not wood
  - [x] Start: Fresh Ranger. An empty furnace within 8 blocks of Ranger.
  - [x] `/give @s raw_iron 2` and `/give @s oak_log 1`. Right-click Ranger, shift-click both, `Esc`.
  - [x] `/companion smelt iron_ingot`. Wait for the chat line, about 25 seconds (estimate).
  - [x] **Check:** it reports 2 iron ingots.
  - [x] **Check:** the chat line says "fuel used: 2 oak_planks".
  - **Run 1, `29e5c8f`: pass.** Chat read "Ranger smelted 2 iron_ingot, fuel used: 2 oak_planks. Look in its pack."

- [x] **SML-08** A count
  - [x] Start: Fresh Ranger. An empty furnace within 8 blocks of Ranger.
  - [x] `/give @s oak_log 6`. Right-click Ranger, shift-click the logs, `Esc`.
  - [x] `/companion smelt charcoal 2`. Wait for the chat line, about 25 seconds (estimate).
  - [x] **Check:** it puts 2 logs in the furnace (right-click the furnace to look, or Claude reads `put 2 oak_log in the furnace` in the log).
  - [x] **Check:** it reports 2 charcoal.
  - [x] **Check:** the pack ends with 1 charcoal, 3 planks and 3 logs. The first charcoal fuels the second.
  - **Run 1, `29e5c8f`: pass.** The server log has `put 2 oak_log in the furnace`; chat reported 2 charcoal; the pack held 3 oak logs, 3 oak planks and 1 charcoal, counted by moving them to the player.

- [x] **SML-06** Furnace in use
  - [x] Start: Fresh Ranger. An empty furnace within 8 blocks of Ranger.
  - [x] `/give @s oak_log 3`. Right-click Ranger, shift-click the logs, `Esc`.
  - [x] `/give @s raw_iron 1`. Right-click the furnace, put the iron in the top slot, `Esc`.
  - [x] `/companion smelt charcoal`
  - [x] **Check:** it walks to the furnace.
  - [x] **Check:** chat reads "Ranger cannot smelt charcoal: the furnace is in use for something else."
  - [x] **Check:** your iron is untouched in the furnace.
  - [x] Take the iron out.
  - **Run 1, `29e5c8f`: pass.** With the iron put in the furnace by command: it walked to the furnace (2.4 blocks, position read by command), chat as expected, and the furnace still held 1 raw iron.

The next four cases need a smelt that is still running. One smelt carries SML-10 and SML-11 if you let it run to the end. SML-12 and SML-13 each end the smelt, so each needs its own.

- [ ] **SML-10** It stays at the furnace
  - [x] Start: a smelt to watch. (Fresh Ranger, an empty furnace within 8 blocks of Ranger, `/give @s oak_log 10`, right-click Ranger, shift-click the logs, `Esc`, `/companion smelt charcoal`. About 90 seconds, an estimate.)
  - [x] Walk 10 blocks away and turn to watch.
  - [ ] **Check:** Ranger stays at the furnace, facing it.
  - [ ] **Check:** it swings its arm when it loads or takes something.
  - [x] **Check, at the end of the smelt:** it follows you again when it has finished. If you run SML-11 in the same smelt, look for this after the fight.
  - **Run 1, `29e5c8f`: partial.** With the player 11 blocks away: Ranger's position was the same 11 seconds apart, beside the furnace, where it was also seen standing; which way it faced could not be told from the screenshot. When the smelt ended it was 2.7 blocks from the player half a minute later. The arm swing was not watched.

- [x] **SML-11** A fight during a smelt
  - [x] Start: a smelt is running, creative. (Straight after the walk in SML-10 one is. Otherwise: Fresh Ranger, an empty furnace within 8 blocks of Ranger, `/give @s oak_log 10`, right-click Ranger, shift-click the logs, `Esc`, `/companion smelt charcoal`.)
  - [x] `/companion mob zombie`. It switches the world to easy.
  - [x] **Check:** it fights.
  - [x] **Check:** then it walks back to the furnace and carries on.
  - [x] **Check:** the furnace kept cooking meanwhile (right-click the furnace during the fight: the arrow still moves).
  - [x] `/difficulty peaceful`.
  - **Run 1, `29e5c8f`: pass.** In the same smelt as SML-10: the server log has the zombie as opponent and three strikes; Ranger was back at the furnace afterwards; the furnace went from 7 logs to 6 across the fight (read by command), and the smelt ended with all 9 charcoal.

- [x] **SML-12** A new order ends it
  - [x] Start: a smelt to watch, newly started. (Fresh Ranger, an empty furnace within 8 blocks of Ranger, `/give @s oak_log 10`, right-click Ranger, shift-click the logs, `Esc`, `/companion smelt charcoal`.)
  - [x] Wait until Ranger has loaded the furnace, then `/companion follow`.
  - [x] **Check:** it comes back to you.
  - [x] Right-click the furnace.
  - [x] **Check:** what is in the furnace stays in the furnace for you to take.
  - [x] Empty the furnace.
  - **Run 1, `29e5c8f`: pass.** With the player 11 blocks away: the server log has `errand ended early`; Ranger came to the player; the furnace still held 8 oak logs and 1 charcoal.

- [x] **SML-13** Furnace broken during a smelt
  - [x] Start: a smelt to watch, newly started. (Fresh Ranger, an empty furnace within 8 blocks of Ranger, `/give @s oak_log 10`, right-click Ranger, shift-click the logs, `Esc`, `/companion smelt charcoal`.)
  - [x] Wait until Ranger has loaded the furnace, then break the furnace.
  - [x] **Check:** chat reads "Ranger cannot smelt charcoal: the furnace is gone."
  - [x] **Check:** the furnace drops what it held, as it does for anyone.
  - **Run 1, `29e5c8f`: pass.** Furnace broken by command (`/setblock ... air destroy`): chat as expected; a furnace and 9 oak logs lay on the ground.

The next two cases use the furnace screen, so the smelt is asked for from the request screen. The plan words them with spruce logs during SML-01; they are run here in a smelt of their own with oak, so that SML-01's numbers stay clean (changed, same expectations).

- [x] **SML-03** Adding your own material
  - [x] Start: Fresh Ranger. `/clear @s`. An empty furnace within 8 blocks of Ranger.
  - [x] `/give @s oak_log 10`. Right-click Ranger, shift-click the logs, `Esc`.
  - [x] `/give @s oak_log 4` and `/give @s coal 1`. Keep these.
  - [x] Sneak and right-click Ranger. Left-click the charcoal line. The furnace screen opens for you. (If it closes, right-click the furnace.)
  - [x] Once Ranger has put its logs in, put your 4 oak logs on the stack in the top slot.
  - [x] **Check:** they are cooked too.
  - [x] **Check:** Ranger takes that charcoal into its pack. Nothing is left in the furnace's result slot at the end.
  - **Run 1, `29e5c8f`: pass.** In a smelt of 10 oak logs asked for from the request screen: 4 of the player's logs added to the top slot. Chat reported 13 charcoal (9 and 4), and the furnace was empty at the end.

- [x] **SML-04** Your fuel is used first
  - [x] Start: a smelt asked for from the request screen is running and you have the furnace screen open, with 1 coal on you. (Straight after SML-03's steps it is so. Otherwise: Fresh Ranger, `/clear @s`, an empty furnace within 8 blocks of Ranger, `/give @s oak_log 10`, right-click Ranger, shift-click the logs, `Esc`, `/give @s coal 1`, sneak and right-click Ranger, left-click the charcoal line.)
  - [x] Before the fire runs low, put your coal in the fuel slot. Added: the first plank burns for 15 seconds and the fuel slot is empty while it burns, so do it in those 15 seconds (estimate).
  - [x] **Check:** Ranger adds no fuel while that slot holds something.
  - [x] Say what the final chat line lists after "fuel used:".
  - **Run 1, `29e5c8f`: pass.** In the same smelt as SML-03: the player's coal went into the fuel slot while the plank burned. Ranger added no fuel for the 80 seconds the coal burned and added a charcoal the second it ran out. The final line lists "fuel used: 1 oak_planks, then 1 charcoal": the player's coal is not counted.

The last run of this part is the owner's example. It takes seven and a half minutes. Do not add logs or fuel during it, or the numbers change. SML-14, SML-01 and SML-02 are all seen in this one run.

- [x] **SML-14** The furnace screen from a distance
  - [x] Start: Fresh Ranger. `/clear @s`. An empty furnace.
  - [x] `/give @s spruce_log 45`. Right-click Ranger, shift-click the logs, `Esc`.
  - [x] Added: walk in a straight line away from the furnace until you are 10 blocks from it. Ranger trails between you and the furnace, so it is still within 8 blocks of it (it stops about 3 blocks from you, an estimate).
  - [x] `/companion trade`. Left-click the charcoal line.
  - [x] **Check:** the furnace screen still opens, although you stand more than 8 blocks from the furnace.
  - [x] **Check:** it stays open.
  - **Run 1, `29e5c8f`: pass.** With Ranger told to hold beside the furnace and the player 13 blocks from it: the furnace screen opened and stayed open for the whole seven and a half minutes. In creative mode the game's own reach for an open container is about 9 blocks (an estimate from the game's code), so the player stood well beyond that.

- [x] **SML-01** The owner's example
  - [x] Start: Ranger's pack holds 45 spruce logs, a furnace stands within 8 blocks of Ranger, and you have just clicked the charcoal line on the request screen. (Straight after SML-14's steps it is so. Otherwise: Fresh Ranger, `/clear @s`, an empty furnace within 8 blocks of Ranger, `/give @s spruce_log 45`, right-click Ranger, shift-click the logs, `Esc`, sneak and right-click Ranger, left-click the charcoal line.)
  - [x] **Check:** the furnace's own screen opens for you.
  - [x] **Check:** Ranger walks to the furnace.
  - [x] **Check:** one spruce plank goes in as fuel and 44 logs to be cooked.
  - [x] **Check:** after 10 seconds the first charcoal is done.
  - [x] **Check:** at 15 seconds the plank is spent and a charcoal takes its place.
  - [x] Wait about seven and a half minutes. Add nothing to the furnace.
  - [x] **Check:** chat reads "Ranger smelted 44 charcoal, fuel used: 1 spruce_planks, then 6 charcoal. Look in its pack."
  - [x] **Check:** the pack holds 38 charcoal and 3 spruce planks.
  - **Run 1, `29e5c8f`: pass.** Chat read "Ranger smelted 44 charcoal, fuel used: 1 spruce_planks, then 6 charcoal. Look in its pack." 440 seconds after the request. The pack held 38 charcoal and 3 spruce planks, counted by moving both stacks to the player. The server log has the plank and 44 logs going in, a charcoal as fuel 15 seconds later and then every 80 seconds, six in all. The first charcoal at 10 seconds is inferred from that: the charcoal burnt at 15 seconds can only have been it.

- [x] **SML-02** The furnace screen
  - [x] Start: the smelt of 45 spruce logs is running and you have the furnace screen open. (During SML-01 it is so. Otherwise: Fresh Ranger, `/clear @s`, an empty furnace within 8 blocks of Ranger, `/give @s spruce_log 45`, right-click Ranger, shift-click the logs, `Esc`, sneak and right-click Ranger, left-click the charcoal line.)
  - [x] Watch the furnace screen for a minute.
  - [x] **Check:** logs, fuel and the flame behave as in any furnace.
  - [x] **Check:** charcoal leaves the result slot as Ranger takes it.
  - **Run 1, `29e5c8f`: pass.** The furnace screen was looked at six times over the seven and a half minutes: the top stack shrank, the flame burned, and the result slot was empty every time.

## Part 4: gathering

Peaceful, creative, day. Ranger starts with no axe.

### Wood: before there is a tree

- [x] **GTH-17** No tree in range
  - [x] Start: any Ranger. Stand on open flat ground more than 12 blocks from any tree.
  - [x] `/companion gather wood 4`
  - [x] **Check:** a chat line says there is no tree it can cut within 12 blocks of you.
  - [x] **Check:** it stays with you.
  - **Run 1, `29e5c8f`: pass.** On open ground: the chat read "Ranger has stopped gathering wood: there is no tree it can cut within 12 blocks of you. It picked up 0 logs." Its position was the same before and after.

- [x] **GTH-18** It leaves buildings alone
  - [x] Start: any Ranger. Open flat ground with no tree within 12 blocks.
  - [x] `/give @s oak_log 16`. Build a post of 3 oak logs on grass with no leaves, and beside it a wall of logs (for example 4 wide and 2 high).
  - [x] Stand beside them. `/companion gather wood 4`
  - [x] **Check:** it cuts neither the post nor the wall.
  - [x] **Check:** it says there is no tree.
  - **Run 1, `29e5c8f`: pass.** The post and the wall set by command: the same line as GTH-17, and all 3 logs of the post and all 8 of the wall still stood (counted when they were removed).

### Run A: one oak by hand

Set-up for the nine cases below. Each is something to watch in the same run; run it again for any you missed.

- [x] Fresh Ranger, so it has no axe and no sapling.
- [x] Plant an oak: `/place feature minecraft:oak ~4 ~ ~`. For GTH-12 the oak should have 4 logs, with leaves starting at head height; plant another if this one is taller.
- [x] Stand within 12 blocks of the oak, to one side of it. Start a recording if you want one.
- [x] `/companion gather wood 4`

- [x] **GTH-01** The command starts it
  - [x] Start: Run A (Fresh Ranger with no axe and no sapling, an oak within 12 blocks of you, `/companion gather wood 4`).
  - [x] **Check:** a chat line says Ranger will gather 4 logs: "Ranger will gather 4 logs from trees within 12 blocks of you. It finishes the tree it starts and replants it. /companion follow calls it back."
  - [x] **Check:** Ranger walks to the nearest tree and stops beside the trunk.
  - **Run 1, `29e5c8f`: pass.** The chat line as expected; the server log has `going to the oak tree at 46 -60 20`. On an oak of 5 logs it stood 1.2 blocks from the middle of the trunk while it cut (position read by command). On an oak of 4 logs, whose leaves start at head height, it stops at the edge of the leaves: see GTH-12.

- [ ] **GTH-02** It faces the log and swings
  - [x] Start: Run A (Fresh Ranger with no axe and no sapling, an oak within 12 blocks of you, `/companion gather wood 4`).
  - [x] Watch it cut, from the side.
  - [x] **Check:** its head and body turn to the log it is cutting.
  - [x] **Check:** it looks up for the higher logs.
  - [ ] **Check:** its arm swings without a pause, as a player's does when mining.
  - **Run 1, `29e5c8f`: partial.** Seen from the side on an oak of 5 logs: head and body were turned to the log in every still, the head tilted further up for each higher log, and the arm was in a different place in each still (down, forward, raised). Whether it swings without a pause cannot be told from stills.

- [x] **GTH-03** By hand without an axe
  - [x] Start: Run A (Fresh Ranger with no axe and no sapling, an oak within 12 blocks of you, `/companion gather wood 4`).
  - [x] Watch its hand, and time one log.
  - [x] **Check:** the sword leaves its hand while it cuts; the hand is empty.
  - [x] **Check:** one log takes about 3 seconds.
  - **Run 1, `29e5c8f`: pass.** Its hand was empty in every still of one tree in which it could be seen, and `/data get entity ... equipment.mainhand` found nothing while it cut. The server log has `broke oak_log by hand in 61 ticks` for every log, 3 to 4 seconds from one to the next.

- [ ] **GTH-05** Cracks, particles and sound
  - [x] Start: Run A (Fresh Ranger with no axe and no sapling, an oak within 12 blocks of you, `/companion gather wood 4`).
  - [x] Stand close and watch one log while it is cut by hand.
  - [x] **Check:** cracks spread over the log as on a block a player mines.
  - [ ] **Check:** the log breaks with the usual particles and sound.
  - **Run 1, `29e5c8f`: partial.** Seen from 4 blocks: cracks showed on the lowest log and on a higher one, and each broke into the usual particles. The sound was not checked. Claude sees a still every second or so, and hears nothing.

- [x] **GTH-06** Lowest log first
  - [x] Start: Run A (Fresh Ranger with no axe and no sapling, an oak within 12 blocks of you, `/companion gather wood 4`).
  - [x] Watch the order in which the logs go.
  - [x] **Check:** it cuts from the ground up.
  - **Run 1, `29e5c8f`: pass.** The log on the ground went first, then the second, then the ones in the leaves, with its head tilting higher each time.

- [ ] **GTH-07** It picks the logs up
  - [x] Start: Run A (Fresh Ranger with no axe and no sapling, an oak within 12 blocks of you, `/companion gather wood 4`).
  - [x] Watch the dropped logs.
  - [ ] **Check:** the logs fly to Ranger as they do to a player.
  - [x] When it has finished: `/companion pack`
  - [x] **Check:** the logs are in its pack.
  - **Run 1, `29e5c8f`: partial.** The pack held the 4 oak logs it cut, counted by moving the stack to the player. The logs lay at the foot of the trunk while it cut and were gone afterwards; their flight to it was not caught in a still. On a low oak the logs were once left lying: issue 2.

- [ ] **GTH-12** Leaves in the way
  - [x] Start: Run A with an oak whose leaves start at head height, a 4-log oak (Fresh Ranger with no axe and no sapling, that oak within 12 blocks of you, `/companion gather wood 4`).
  - [x] Watch how it gets to the trunk.
  - [ ] **Check:** it breaks the leaf in front of it and walks in to the trunk.
  - [ ] **Check:** it does the same to get to the dropped logs.
  - **Run 1, `29e5c8f`: fail.** On an oak of 4 logs: it broke one leaf in front of it, then cut all 4 logs from the edge of the leaves, 2.8 blocks from the middle of the trunk (position read by command), and did not walk in to the trunk first. Afterwards it broke 2 leaves and walked in for the logs. In another run on a low oak it left all 4 logs lying. Issues 2 and 4.

- [x] **GTH-10** It breaks leaves for a sapling
  - [x] Start: Run A (Fresh Ranger with no axe and no sapling, an oak within 12 blocks of you, `/companion gather wood 4`).
  - [x] Watch what it does after the trunk is gone.
  - [x] **Check:** it breaks leaves near it, empty-handed, until a sapling drops, then plants it.
  - [x] **Check:** if no sapling drops, it stops when no leaf is in reach and plants nothing. Say which of the two you saw.
  - **Run 1, `29e5c8f`: pass.** Both branches. With no sapling it broke 24 leaves by hand, its hand empty in the stills, picked up the sapling that dropped and planted it. In another run no sapling dropped: it broke leaves for 26 seconds, then the log has `no oak_sapling to replant` and nothing was planted.

- [x] **GTH-14** Gear back afterwards
  - [x] Start: Run A (Fresh Ranger with no axe and no sapling, an oak within 12 blocks of you, `/companion gather wood 4`).
  - [x] Watch its hand when it finishes.
  - [x] **Check:** it holds its sword again.
  - [x] **Check:** it follows you.
  - **Run 1, `29e5c8f`: pass.** The sword was in its hand again in the next still, and it stood 2.7 blocks from the player.

### Run B: an axe and a sapling

Set-up for the five cases below.

- [x] Fresh Ranger.
- [x] `/give @s iron_axe` and `/give @s oak_sapling 1`. Right-click Ranger, shift-click both, `Esc`.
- [ ] Press `F3`+`H` so that tooltips show durability. Open the pack, hover over the axe and note its durability.
- [x] Plant two oaks within 12 blocks of where you will stand: `/place feature minecraft:oak ~4 ~ ~`, take 6 steps sideways, and the same command again.
- [x] `/companion gather wood 8`

- [x] **GTH-04** With an axe from its pack
  - [x] Start: Run B (Fresh Ranger with an iron axe and 1 oak sapling in its pack, two oaks within 12 blocks of you, `/companion gather wood 8`).
  - [x] Watch its hand, and time one log.
  - [x] **Check:** the axe shows in its hand while it cuts.
  - [x] **Check:** one log takes about half a second.
  - **Run 1, `29e5c8f`: pass.** `equipment.mainhand` was the iron axe while it cut (read three times in two runs), the axe was seen raised in its hand in several stills, and the server log has `broke oak_log with iron_axe in 10 ticks` for every log.

- [x] **GTH-08** The axe wears
  - [x] Start: Run B, with the axe's durability noted before the command (Fresh Ranger with an iron axe and 1 oak sapling in its pack, `F3`+`H`, hover over the axe in the pack, two oaks within 12 blocks of you, `/companion gather wood 8`).
  - [x] When it has finished, open the pack and hover over the axe again. Count the logs it cut from the chat line or the pack.
  - [x] **Check:** after 8 logs it has lost 8 uses: one for each log cut.
  - **Run 1, `29e5c8f`: pass.** The axe had `minecraft:damage` 9 after 9 logs, read with `/data get` after moving it to the player. Leaves broken by hand cost it nothing. `F3`+`H` was not pressed: the number was read by command instead of from the tooltip.

- [ ] **GTH-09** It replants
  - [x] Start: Run B (Fresh Ranger with an iron axe and 1 oak sapling in its pack, two oaks within 12 blocks of you, `/companion gather wood 8`).
  - [x] Watch the spot where the first trunk stood when that oak is finished.
  - [x] **Check:** a sapling stands where the trunk was.
  - [ ] **Check:** its arm swings and the planting sound plays.
  - **Run 1, `29e5c8f`: partial.** A sapling stood at the foot of both oaks (`/execute if block` passed for each), and the server log has `replanted oak_sapling at` for both. The arm swing and the sound were not checked. Claude sees a still every second or so, and hears nothing.

- [ ] **GTH-11** It keeps the spare saplings and sticks
  - [x] Start: Run B has finished two trees (Fresh Ranger with an iron axe and 1 oak sapling in its pack, two oaks within 12 blocks of you, `/companion gather wood 8`, wait for the chat line).
  - [x] `/companion pack`
  - [ ] **Check:** saplings beyond the one planted, and any sticks and apples it walked over, are in the pack.
  - **Run 1, `29e5c8f`: partial.** After two trees the pack held 9 logs and 1 stick, counted by moving them to the player. It began with 1 sapling, picked up 1 and planted 2, so none was spare. In the run by hand the pack also kept an apple and a stick it had walked over. The sticks and apples were seen; a spare sapling was not, so that part was not checked.

- [ ] **GTH-30** A drop resting on a leaf
  - [x] Start: Run B, or any felled oak whose leaves are decaying (Fresh Ranger with an iron axe in its pack, an oak within 12 blocks of you, `/companion gather wood 8`).
  - [x] Watch the leaves after the trunk is gone: a sapling or stick often lands on a lower leaf.
  - [ ] **Check:** it breaks the leaf under the drop, the drop falls, and it picks it up. This holds only for a leaf within its reach.
  - [x] If no drop landed on a leaf, say "not seen". That is not a fail.
  - **Run 1, `29e5c8f`: partial.** Not seen on screen. The server log has the order once, in the run by hand: `left 1 oak_sapling it could not get to`, a leaf broken, `picked up 1 oak_sapling`.

### Wood: when it stops

- [x] **GTH-15** The count is reached
  - [x] Start: Fresh Ranger. Two oaks within 12 blocks of you, one nearer to Ranger than the other (`/place feature minecraft:oak ~4 ~ ~`, take 6 steps sideways, the same command again).
  - [x] `/companion gather wood 2`
  - [x] **Check:** it fells the whole nearer tree, not just 2 logs.
  - [x] **Check:** it leaves the other tree.
  - [x] **Check:** a chat line says it has the logs you asked for and how many it picked up.
  - **Run 1, `29e5c8f`: pass.** Asked for 2, it felled the nearer oak, 5 logs, and the chat read "Ranger has stopped gathering wood: it has the logs you asked for. It picked up 5 logs." The other oak still stood.

- [x] **GTH-13** Logs it cannot reach stay
  - [x] Start: Fresh Ranger. No other tree within 12 blocks.
  - [x] `/place feature minecraft:spruce ~4 ~ ~`
  - [x] `/companion gather wood 20`
  - [x] **Check:** it cuts about the lowest 7 logs and leaves the rest hanging.
  - [x] **Check (Claude reads the log):** the log line says how many it left.
  - **Run 1, `29e5c8f`: pass.** On a spruce of 8 logs: the server log has `finished the spruce tree at 46 -60 20: cut 7 logs, left 1 out of reach`. The eighth log still stood (`/execute if block` passed for it and failed one higher). It also replanted the spruce from a sapling that dropped.

- [x] **GTH-26** Birch and spruce
  - [x] Start: Fresh Ranger. No other tree within 12 blocks.
  - [x] `/give @s birch_sapling 1` and `/give @s spruce_sapling 1`. Right-click Ranger, shift-click both, `Esc`.
  - [x] `/place feature minecraft:birch ~4 ~ ~`, take 6 steps sideways, `/place feature minecraft:spruce ~4 ~ ~`.
  - [x] `/companion gather wood 20`
  - [x] **Check:** each tree is felled as far as it can reach.
  - [x] **Check:** each is replanted with its own sapling.
  - **Run 1, `29e5c8f`: pass.** A birch and a spruce sapling in the pack: the server log has `finished the birch tree ... cut 6 logs, left 0 out of reach` and `replanted birch_sapling`, then the same for the spruce with `replanted spruce_sapling`. `/execute if block` passed for each sapling.

- [ ] **GTH-27** Bent and branched trunks
  - [x] Start: Fresh Ranger. No other tree within 12 blocks.
  - [x] `/place feature minecraft:acacia ~4 ~ ~`, take 8 steps sideways, `/place feature minecraft:fancy_oak ~4 ~ ~`.
  - [x] `/companion gather wood 20`
  - [x] **Check:** it takes the trunk, the bend, and the branches among the leaves.
  - [ ] **Check:** a branch that leaves a straight trunk below the leaves stays (changed in `64c1f4f`). Not tried on a tree the game grew.
  - [x] Say what it leaves.
  - **Run 1, `29e5c8f`: partial.** It left nothing. The acacia gave 9 logs with its bend, the fancy oak 9 with its branches, both with `left 0 out of reach`, and no log stood in either place afterwards (counted by command). Neither tree had a branch below its leaves, so that rule was not checked.

- [x] **GTH-28** A trunk four logs wide
  - [x] Start: Fresh Ranger. No other tree within 12 blocks.
  - [x] `/place feature minecraft:dark_oak ~4 ~ ~`. Fallback: four dark oak saplings in a square and bone meal.
  - [x] `/companion gather wood 20`
  - [x] Changed in `64c1f4f`, read from code and not tried: it now sees the four columns as four trees.
  - [x] **Check:** it fells what it can reach of all four columns, one after another.
  - [x] **Check:** it plants a sapling at each foot it has a sapling for. Say how many it planted, and whether they grow back as one tree.
  - **Run 1, `29e5c8f`: pass.** It took the four feet as four trees, in two commands because the count of 20 was reached after two: 29 logs from the first foot (the crown joins the columns), then 3, 3 and 3. It planted 1 sapling, the only one it found, and logged `no dark_oak_sapling to replant` at the other three feet; one dark oak sapling does not grow back alone. 2 logs were left hanging and 1 lay on the ground at the end.

- [ ] **GTH-31** Logs built against a tree stay
  - [x] Start: Fresh Ranger. No other tree within 12 blocks.
  - [x] `/place feature minecraft:oak ~4 ~ ~`
  - [x] `/give @s oak_log 6`. Build a wall of oak logs 3 long and 2 high, starting against the foot of the trunk and running away from it.
  - [x] `/companion gather wood 20`
  - [x] **Check:** it fells the tree.
  - [ ] **Check:** every log of the wall still stands.
  - [x] Known defect, not a limit: logs built in among the leaves still count as tree. By the owner's rule a companion never takes materials from a structure (issue 1).
  - **Run 1, `29e5c8f`: fail.** The wall set by command, run twice. Beside an oak of 6 logs it cut 4 of the 6 wall logs and planted a sapling at the far end of the wall. Beside an oak of 5 logs it cut all 6. Both trees were felled. Issue 1.

- [ ] **GTH-29** Logs first, and a drop it cannot get to
  - [x] Start: Fresh Ranger. Plant an oak: `/place feature minecraft:oak ~4 ~ ~`.
  - [x] Dig a hole one block wide and two blocks deep beside the tree.
  - [x] `/give @s stick 1`. Look down into the hole and throw the stick in (`Q`).
  - [x] `/companion gather wood 4`
  - [ ] **Check:** it picks up every log.
  - [ ] **Check:** it tries for the stick for about 4 seconds, then leaves it.
  - [x] **Check:** the chat line counts all the logs.
  - [ ] **Check (Claude reads the log):** the log says `left 1 stick it could not get to`.
  - **Run 1, `29e5c8f`: fail.** The stick thrown into the hole with the drop key. On an oak of 4 logs it cut 4 and picked up none: the chat read "It picked up 0 logs. It cut 4 more that it had to leave lying." and the logs lay at the foot of the trunk. On an oak of 6 logs it picked up and counted all 6. In neither run does the log have a line about the stick, and the stick was still in the hole. Issues 2 and 3.

- [ ] **GTH-32** It takes what you throw down and leaves what another player throws
  - [x] Start: Fresh Ranger. Plant an oak: `/place feature minecraft:oak ~4 ~ ~`.
  - [x] `/give @s stick 1`. Throw it on the ground beside the tree (`Q`).
  - [x] `/companion gather wood 2`
  - [x] **Check:** it picks up your stick: it is in the pack afterwards.
  - [ ] The second half needs a second player. They stand beside the tree and throw spruce logs down before the command.
  - [ ] **Check:** the other player's logs stay on the ground.
  - [ ] **Check:** the chat line does not count them.
  - [x] With one account, say "second half not run". That is not a fail.
  - **Run 1, `29e5c8f`: partial.** First half only: the stick thrown with the drop key lay 3 blocks from the trunk, the server log has `picked up 1 stick` in the second the last log was picked up, and the spot was empty afterwards. The second half was not run: one account.

- [x] **GTH-19** You walk away
  - [x] Start: Fresh Ranger with no axe (added: by hand a tree takes long enough to walk away from). Plant an oak: `/place feature minecraft:oak ~4 ~ ~`.
  - [x] `/companion gather wood 4`
  - [x] While it cuts, walk more than 16 blocks from it.
  - [x] **Check:** it stops.
  - [x] **Check:** a chat line says you are more than 16 blocks away, and how many logs it cut and had to leave lying.
  - [x] **Check:** it comes after you.
  - **Run 1, `29e5c8f`: pass.** The player moved 26 blocks away by `/tp`: the chat read "Ranger has stopped gathering wood: you are more than 16 blocks away. It picked up 2 logs." No log lay on the ground in this run, so the line had nothing to say about logs left lying. It stood 2 blocks from the player 13 seconds later.

- [x] **GTH-20** A new order calls it off
  - [x] Start: Fresh Ranger with no axe. Plant an oak: `/place feature minecraft:oak ~4 ~ ~`.
  - [x] `/companion gather wood 4`
  - [x] While it cuts: `/companion follow`
  - [x] **Check:** it stops at once.
  - [x] **Check:** it holds its sword again and follows.
  - [x] **Check (Claude reads the log):** the log says `errand ended early: gather wood`.
  - **Run 1, `29e5c8f`: pass.** The server log has `errand ended early: gather wood` in the second the order was given, its hand held the sword 2 seconds later (read by command), and it stood 2.6 blocks from the player.

- [x] **GTH-21** A tree it cannot walk to
  - [x] Start: Fresh Ranger. Open flat ground.
  - [x] Untested helper for the walled tree; or build it by hand, a wall two blocks high all round one tree. Stand where the tree will go and run: `/fill ~-3 ~ ~-3 ~3 ~1 ~-3 minecraft:cobblestone`, `/fill ~-3 ~ ~3 ~3 ~1 ~3 minecraft:cobblestone`, `/fill ~-3 ~ ~-3 ~-3 ~1 ~3 minecraft:cobblestone`, `/fill ~3 ~ ~-3 ~3 ~1 ~3 minecraft:cobblestone`. Then `/place feature minecraft:oak ~ ~ ~` and fly out.
  - [x] Plant a second oak in the open, a few blocks outside the wall and farther from Ranger than the walled one: `/place feature minecraft:oak ~4 ~ ~`.
  - [x] Stand within 12 blocks of both. `/companion gather wood 4`
  - [x] **Check:** it tries for the walled tree for up to 10 seconds.
  - [x] **Check:** it goes to the other tree.
  - [x] **Check (Claude reads the log):** the log says `cannot get to the oak tree`.
  - **Run 1, `29e5c8f`: pass.** The wall set by command: it went to the walled oak and jumped at the wall, after 10 seconds the server log has `cannot get to the oak tree at 26 -60 20`, and it felled the oak in the open.

- [x] **GTH-16** The pack is full
  - [x] Start: Fresh Ranger. `/clear @s`.
  - [x] `/give @s cobblestone 2240`. Open the pack and shift-click each stack until no slot in the top four rows is free.
  - [x] Plant an oak: `/place feature minecraft:oak ~4 ~ ~`.
  - [x] `/companion gather wood 4`
  - [x] **Check:** it cuts nothing, or stops after the last log that fits.
  - [x] **Check:** a chat line says its pack is full.
  - [x] `/clear @s`.
  - **Run 1, `29e5c8f`: pass.** With 35 stacks of cobblestone and the bread in the pack: it cut nothing, and the chat read "Ranger has stopped gathering wood: its pack is full. It picked up 0 logs."

### Wood: interruptions

- [ ] **GTH-22** A fight comes first
  - [x] Start: Fresh Ranger, creative. `/give @s iron_axe`, right-click Ranger, shift-click the axe, `Esc`.
  - [x] Added, for time: plant three oaks within 12 blocks (`/place feature minecraft:oak ~4 ~ ~` from three spots) and ask for 20 logs. With an axe one tree takes only a few seconds (estimate). By hand also works, but then there is no axe to put away.
  - [x] Added: run `/companion mob zombie` once beforehand and `/kill @e[type=minecraft:zombie]`, so that the command is in your chat history.
  - [x] `/companion gather wood 20`
  - [x] While it cuts: `/companion mob zombie`
  - [ ] **Check:** it puts the axe away.
  - [x] **Check:** it fights with its sword and shield.
  - [x] **Check:** then it walks back to the tree and goes on.
  - [x] `/difficulty peaceful`.
  - **Run 1, `29e5c8f`: partial.** Four runs. In one the zombie reached it on its walk to the tree: it was seen with sword and shield, the server log has four strikes in a second, and it then felled the tree with the axe. In the three runs where the zombie came while it cut, the zombie was not after Ranger (it stood under the leaves, chased a wandering trader, or walked past), the log has no strike, and Ranger kept the axe in its hand. So the change from axe to sword in the middle of cutting was not seen.

- [ ] **GTH-23** A meal comes first
  - [x] Start: Fresh Ranger with no axe and its 8 bread. Plant an oak: `/place feature minecraft:oak ~4 ~ ~`.
  - [x] Changed from the plan, same expectation. The plan says "hurt it by 11". On this build a meal needs a food level below 20, and on peaceful the food level stays at 20, so that no longer sets a meal off. This is inferred from the eating rule in the code and is unverified. Instead: `/difficulty easy`.
  - [x] `/companion gather wood 4`
  - [x] While it cuts: `/companion hunger 14`
  - [x] **Check:** it stops cutting and eats.
  - [ ] **Check:** the bread stays in its hand until each piece is eaten.
  - [x] **Check:** then it goes on cutting.
  - [x] `/difficulty peaceful`.
  - **Run 1, `29e5c8f`: partial.** On easy with `/companion hunger 14`: the server log has `eating bread` in the second the command was given and `ate bread: food 19 of 20` a second later, then the other 3 logs. The bread in its hand was not seen: it was watched from behind.

- [x] **GTH-24** Your bedtime comes first
  - [x] Start: Fresh Ranger with no axe. Plant an oak: `/place feature minecraft:oak ~4 ~ ~`.
  - [x] `/give @s red_bed 1`. Place the bed within 16 blocks of the tree.
  - [x] `/time set night`
  - [x] `/companion gather wood 4`. When it has started on the tree, get into the bed.
  - [x] **Check:** it leaves the tree and goes to sleep as it does on any night.
  - [x] **Check:** in the morning it walks back and goes on.
  - [x] `/time set day` if it is not day.
  - **Run 1, `29e5c8f`: pass.** In the second the player got into the bed the server log has `going to lie down by its owner's bed` and `asleep on the floor`; it was seen beside the bed. At morning `woke up`, the next log fell 4 seconds later, and it finished the oak. The bed was set by command just before use: a bed left free for half a minute was taken by a villager.

- [x] **GTH-25** Dying ends it
  - [x] Start: Fresh Ranger with no axe. Plant an oak: `/place feature minecraft:oak ~4 ~ ~`.
  - [x] `/companion gather wood 4`
  - [x] While it cuts: `/kill @e[type=minecraft:mannequin]`
  - [x] **Check:** it comes back after 5 seconds and follows you.
  - [x] **Check:** it does not go back to the tree.
  - **Run 1, `29e5c8f`: pass.** The server log has `killed`, then `body spawned` 5 seconds later. It stood 2 blocks from the player 16 and 32 seconds after, the log has no further `going to`, and the upper logs of the oak still stood.

### Crops

- [x] **HRV-01** The command starts it
  - [x] Start: Fresh Ranger. A field of 8 ripe wheat: stand on grass and run `/fill ~1 ~-1 ~ ~8 ~-1 ~ minecraft:farmland[moisture=7]`, then `/fill ~1 ~ ~ ~8 ~ ~ minecraft:wheat[age=7]` (untested helper; fallback a hoe, seeds and bone meal).
  - [x] Stand within 12 blocks of the wheat. `/companion gather crops 4`
  - [x] **Check:** a chat line says Ranger will harvest 4 ripe plants: "Ranger will harvest 4 ripe plants within 12 blocks of you. It plants each one again. /companion follow calls it back."
  - [x] **Check:** it walks to the nearest ripe plant.
  - **Run 1, `29e5c8f`: pass.** The chat line as expected, and it walked to the plot nearest to it.

- [x] **HRV-02** Only ripe plants
  - [x] Start: Fresh Ranger. A row of ripe wheat and a row of half-grown wheat. Stand on grass and, without moving, run: `/fill ~1 ~-1 ~ ~8 ~-1 ~ minecraft:farmland[moisture=7]`, `/fill ~1 ~ ~ ~8 ~ ~ minecraft:wheat[age=7]`, `/fill ~1 ~-1 ~1 ~8 ~-1 ~1 minecraft:farmland[moisture=7]`, `/fill ~1 ~ ~1 ~8 ~ ~1 minecraft:wheat[age=3]` (untested helper).
  - [x] `/companion gather crops 16`
  - [x] **Check:** it harvests ripe plants only.
  - [x] **Check:** the half-grown ones are untouched.
  - **Run 1, `29e5c8f`: pass.** Asked for 16, it harvested the 8 ripe plants and stopped with "there is no ripe crop within 12 blocks of you". All 8 half-grown plants were still at their stage (counted by command).

- [ ] **HRV-03** It plants each plot again
  - [x] Start: Fresh Ranger. A field of 8 ripe wheat: stand on grass and run `/fill ~1 ~-1 ~ ~8 ~-1 ~ minecraft:farmland[moisture=7]`, then `/fill ~1 ~ ~ ~8 ~ ~ minecraft:wheat[age=7]`.
  - [x] `/companion gather crops 4`. Stand close and watch one plot after it is harvested.
  - [ ] **Check:** the wheat and seeds fly to it.
  - [x] **Check:** then a new sprout stands on the plot.
  - [ ] **Check:** with an arm swing and the planting sound.
  - **Run 1, `29e5c8f`: partial.** A sprout stood on each harvested plot in the stills, and the server log has `picked up 1 wheat`, the seeds and `replanted the wheat at` for each. Its arm was raised in one still. The flight of the drops and the sound were not checked. Claude sees a still every second or so, and hears nothing.

- [x] **HRV-04** The field is not trampled
  - [x] Start: Fresh Ranger. A field of 8 ripe wheat: stand on grass and run `/fill ~1 ~-1 ~ ~8 ~-1 ~ minecraft:farmland[moisture=7]`, then `/fill ~1 ~ ~ ~8 ~ ~ minecraft:wheat[age=7]`.
  - [x] `/companion gather crops 8`. Wait until it has harvested all 8.
  - [x] Look at the farmland.
  - [x] **Check:** every plot is still farmland.
  - **Run 1, `29e5c8f`: pass.** After 8 plants all 8 plots were still farmland and all 8 had a sprout (counted by command).

- [x] **HRV-05** Carrots, potatoes and beetroot
  - [x] Start: Fresh Ranger. Three ripe rows. Stand on grass and, without moving, run: `/fill ~1 ~-1 ~ ~8 ~-1 ~2 minecraft:farmland[moisture=7]`, `/fill ~1 ~ ~ ~8 ~ ~ minecraft:carrots[age=7]`, `/fill ~1 ~ ~1 ~8 ~ ~1 minecraft:potatoes[age=7]`, `/fill ~1 ~ ~2 ~8 ~ ~2 minecraft:beetroots[age=3]` (untested helper; fallback a village farm, or plant them and use bone meal).
  - [x] `/companion gather crops 24`
  - [x] **Check:** each kind is harvested when ripe.
  - [x] **Check:** each plot is planted again from what dropped.
  - **Run 1, `29e5c8f`: pass.** Three rows set by command: the server log has 8 beetroot, 8 potato and 8 carrot plants broken and a `replanted the ... at` line for each of the 24; three rows of sprouts were seen.

- [x] **HRV-06** It stops
  - [x] Start: Fresh Ranger. A field of 8 ripe wheat: stand on grass and run `/fill ~1 ~-1 ~ ~8 ~-1 ~ minecraft:farmland[moisture=7]`, then `/fill ~1 ~ ~ ~8 ~ ~ minecraft:wheat[age=7]`.
  - [x] More than are ripe: `/companion gather crops 20`
  - [x] **Check:** after the 8 ripe plants a chat line says there is no ripe crop within 12 blocks of you.
  - [x] Full pack: make the row ripe again with `/fill ~1 ~ ~ ~8 ~ ~ minecraft:wheat[age=7]` from the same spot. `/give @s cobblestone 2240`, open the pack, shift-click each stack until no slot in the top four rows is free. `/companion gather crops 4`
  - [x] **Check:** a chat line says its pack has no empty slot left.
  - [x] Walk away: Fresh Ranger, `/clear @s`. `/companion gather crops 8`, and while it harvests walk more than 16 blocks away.
  - [x] **Check:** a chat line says you are more than 16 blocks away.
  - **Run 1, `29e5c8f`: pass.** All three lines. "Ranger has stopped gathering crops: there is no ripe crop within 12 blocks of you. It harvested 8 plants." With the pack full: "... its pack has no empty slot left. It harvested 0 plants.", and all 8 plants still stood. With the player moved 25 blocks away by `/tp`: "... you are more than 16 blocks away. It harvested 4 plants."

- [x] **HRV-07** A fight comes first
  - [x] Start: Fresh Ranger, creative. A field of 8 ripe wheat: stand on grass and run `/fill ~1 ~-1 ~ ~8 ~-1 ~ minecraft:farmland[moisture=7]`, then `/fill ~1 ~ ~ ~8 ~ ~ minecraft:wheat[age=7]`. (The note below records 3 plants before the fight and 13 after, 16 in all, so run 1 had more than these 8 ripe. How is not recorded.)
  - [x] `/companion gather crops 8`
  - [x] While it harvests: `/companion mob zombie`
  - [x] **Check:** it fights.
  - [x] **Check:** then it goes back to the field.
  - [x] `/difficulty peaceful`.
  - **Run 1, `29e5c8f`: pass.** The server log has `opponent ZOMBIE at 2.3 blocks` after the third plant, four strikes in a second, `no opponent`, and then the other 13 plants. The zombie was seen beside it in the field.
## Part 5: hunger

Leave peaceful first: on peaceful a food level never drops and refills by itself.

- [ ] `/difficulty easy`
- [ ] `/gamerule spawn_monsters false`. The name is untried on this build; tab completion shows the right one.
- [ ] `/time set day`
- [ ] `/gamemode creative`

A mannequin has no hunger bar. Three ways to read Ranger's hunger:

| Where | What it shows |
|---|---|
| `/companion hunger` | One chat line: food level, saturation, exhaustion, health, and what hunger is doing to its health |
| The pack screen, bottom-right slot | An item whose count is the food level. Hover for the saturation. |
| Server log, read by Claude | `hungrier: food 17 of 20`, `eating bread`, `ate bread: food 20 of 20, saturation 6.0`, `hunger: starving`, `returned fed` and the like |

"Health" is in health points: 20 is full, 2 points are one heart.

### Reading hunger

- [ ] **HUN-01** The command reads it
  - [ ] Start: Fresh Ranger.
  - [ ] `/companion hunger`
  - [ ] **Check:** one chat line: "Ranger: food 20 of 20, saturation 5.0, exhaustion 0.00 of 4; health 20.0 of 20.0, not healing or starving."

- [ ] **HUN-03** The gauge in the pack
  - [ ] Start: Fresh Ranger (food 20, saturation 5.0).
  - [ ] Right-click Ranger without sneaking.
  - [ ] **Check:** the bottom-right slot holds a cooked chicken with the count 20, named "Food 20 of 20".
  - [ ] Hover over it.
  - [ ] **Check:** the tooltip shows "Saturation 5.0".
  - [ ] Say whether it reads well.

- [ ] **HUN-04** The gauge cannot be taken
  - [ ] Start: any Ranger, the pack screen open (right-click Ranger without sneaking).
  - [ ] On the bottom-right slot: click it, shift-click it, drag an item over it, press a number key over it, press the drop key (`Q`) over it.
  - [ ] **Check:** it stays where it is each time.
  - [ ] **Check:** nothing lands in your inventory or on your cursor.

- [ ] **HUN-05** The gauge follows the food level
  - [ ] Start: any Ranger. Added: take the bread out first (open the pack, shift-click the bread, `Esc`); otherwise it eats at once and the count moves. This is inferred from the eating rule.
  - [ ] `/companion hunger 12`
  - [ ] Open the pack.
  - [ ] **Check:** the count is 12 and the name "Food 12 of 20".
  - [ ] If you ever see the count change while the screen is open, say so.

- [ ] **HUN-06** Setting hunger
  - [ ] Start: any Ranger, the bread out of its pack (added, as in HUN-05).
  - [ ] `/companion hunger 6 2.5`
  - [ ] **Check:** the answer reads food 6, saturation 2.5, and ends "too hungry to sprint".
  - [ ] **Check:** a second chat line says Ranger is too hungry to sprint.

- [ ] **HUN-07** A wrong word
  - [ ] Start: any Ranger. Run `/companion hunger` and note the line.
  - [ ] `/companion hunger 21`
  - [ ] **Check:** it answers with the three forms of the command.
  - [ ] `/companion hunger give stone`
  - [ ] **Check:** it answers with the three forms of the command.
  - [ ] `/companion hunger`
  - [ ] **Check:** nothing changed from the line you noted.

- [ ] **HUN-08** Tab completion
  - [ ] Start: any Ranger.
  - [ ] Type `/companion hunger ` with the space at the end, and press `Tab`.
  - [ ] **Check:** it offers `give`, `0`, `6`, `17`, `20`.
  - [ ] `Esc`.

- [ ] **HUN-09** Numbers that are not numbers
  - [ ] Start: any Ranger.
  - [ ] `/companion hunger 17 2.5`
  - [ ] `/companion hunger 5 NaN`
  - [ ] **Check:** chat reads "Food is 0 to 20 and saturation is 0 or more." and then the forms of the command.
  - [ ] `/companion hunger 5 Infinity`
  - [ ] **Check:** the same answer.
  - [ ] `/companion hunger abc`
  - [ ] **Check:** chat reads "That is not a number." and then the forms.
  - [ ] `/companion hunger`
  - [ ] **Check:** food 17, saturation 2.5: nothing was changed.

### Eating

Ranger decides by itself when to eat. Unhurt, it eats when it is hungry enough that none of the food is wasted. Hurt, it eats as soon as its food level is below 20. A golden apple is kept until it is down to half its health. Put the bread back in its pack before HUN-20.

- [ ] **HUN-20** Eats when hungry
  - [ ] Start: Fresh Ranger: unhurt, 8 bread in its pack.
  - [ ] `/companion hunger 15`. Watch it.
  - [ ] **Check:** the sword goes away, it holds bread and eats for about a second and a half, then holds the sword again.
  - [ ] `/companion hunger`
  - [ ] **Check:** food 20, saturation 6.0.
  - [ ] **Check:** one bread fewer in the pack.

- [ ] **HUN-21** Does not waste food
  - [ ] Start: Ranger unhurt, bread in its pack (Fresh Ranger if unsure).
  - [ ] `/companion hunger 16`. Wait 10 seconds.
  - [ ] **Check:** it does not eat: bread gives 5 and there is room for 4.

- [ ] **HUN-22** Eats sooner when hurt
  - [ ] Start: Ranger at full health, bread in its pack (Fresh Ranger if unsure).
  - [ ] `/companion hunger 17`. Wait 5 seconds.
  - [ ] **Check:** no meal in those 5 seconds.
  - [ ] Hurt Ranger by 4: `/damage @e[type=minecraft:mannequin,limit=1,sort=nearest] 4`
  - [ ] **Check:** it starts eating at once.
  - [ ] **Check:** food 20 afterwards (`/companion hunger`).

- [ ] **HUN-23** A meal gives no health by itself
  - [ ] Start: Fresh Ranger, so it is at full health with bread in its pack. `/companion hunger 17`, then hurt Ranger by 4: `/damage @e[type=minecraft:mannequin,limit=1,sort=nearest] 4`. It eats. (These are the steps of HUN-22; if you are in the middle of that meal, use it.)
  - [ ] Have `/companion hunger` ready in chat history. Run it the moment it finishes eating.
  - [ ] **Check:** its health has not jumped at the end of the meal.
  - [ ] Run `/companion hunger` again 2 seconds later.
  - [ ] **Check:** the health is climbing now, and the line says "healing fast from saturation".

- [ ] **HUN-24** What eating looks and sounds like
  - [ ] Start: Ranger unhurt, bread in its pack (Fresh Ranger if unsure). Sound on.
  - [ ] `/companion hunger 15`. Watch and listen during the meal.
  - [ ] Say what you see and hear: the eating movement, crumbs, the sound.

- [ ] **HUN-25** Rotten flesh
  - [ ] Start: Fresh Ranger. Take the bread out (open the pack, shift-click the bread, `Esc`).
  - [ ] `/companion hunger give rotten_flesh 4`
  - [ ] `/companion hunger 4`
  - [ ] **Check:** it eats all four, one after another, up to food 20.
  - [ ] Open the pack.
  - [ ] **Check:** the gauge has turned into rotten flesh. The game gives the effect 4 times in 5, so one piece may give none.
  - [ ] **Check (Claude reads the log):** "ate rotten_flesh: ...; it now has hunger".

- [ ] **HUN-26** Rotten flesh drains it
  - [ ] Start: Ranger has just eaten rotten flesh and its gauge shows rotten flesh. (Straight after HUN-25 it is so. Otherwise: Fresh Ranger, take the bread out, `/companion hunger give rotten_flesh 4`, `/companion hunger 4`, wait for it to eat.)
  - [ ] Leave Ranger standing. Run `/companion hunger` every few seconds for 30 seconds.
  - [ ] **Check:** exhaustion climbs by 0.1 a second while it does nothing, starting again from 0 each time it passes 4 (that takes a saturation point).
  - [ ] **Check:** it stops when the gauge turns back into a cooked chicken, 30 seconds after the last piece.

- [ ] **HUN-27** A golden apple is kept while it is well
  - [ ] Start: Fresh Ranger: unhurt. Take the bread out (open the pack, shift-click the bread, `Esc`).
  - [ ] `/companion hunger give golden_apple 2`
  - [ ] `/companion hunger 10`. Wait 10 seconds.
  - [ ] **Check:** it does not eat the apples, hungry or not.
  - [ ] Put the bread back (open the pack, shift-click the bread in your inventory, `Esc`).

- [ ] **HUN-28** A golden apple when badly hurt
  - [ ] Start: Ranger at full health, with 2 golden apples and bread in its pack. (Straight after HUN-27 it is so once it has eaten its bread. Otherwise: Fresh Ranger, `/companion hunger give golden_apple 2`.)
  - [ ] `/companion hunger 20`
  - [ ] Hurt Ranger by 12: `/damage @e[type=minecraft:mannequin,limit=1,sort=nearest] 12`
  - [ ] **Check:** it eats one golden apple at once, although its food level is full, and before any bread.
  - [ ] **Check:** the second apple stays in the pack.
  - [ ] **Check (Claude reads the log):** "ate golden_apple: food 20 of 20, saturation 9.6; it now has regeneration and absorption".
  - [ ] Say whether Ranger shows effect particles.

- [ ] **HUN-29** The apple heals
  - [ ] Start: Ranger has just eaten a golden apple after being hurt by 12 from full health. (Straight after HUN-28 it is so. Otherwise: Fresh Ranger, `/companion hunger give golden_apple 2`, `/companion hunger 20`, `/damage @e[type=minecraft:mannequin,limit=1,sort=nearest] 12`.)
  - [ ] Run `/companion hunger` every few seconds.
  - [ ] **Check:** health climbs from 8 to about 18 in 5 seconds.
  - [ ] **Check:** and to 20 soon after.

- [ ] **HUN-30** The apple's absorption takes a hit
  - [ ] Start: within 2 minutes of Ranger eating a golden apple. (Within 2 minutes of HUN-28 it is so. Otherwise: Fresh Ranger, `/companion hunger give golden_apple 2`, `/companion hunger 20`, `/damage @e[type=minecraft:mannequin,limit=1,sort=nearest] 12`, wait for it to eat.)
  - [ ] `/companion hunger`. Note the health.
  - [ ] Hurt Ranger by 3: `/damage @e[type=minecraft:mannequin,limit=1,sort=nearest] 3`
  - [ ] `/companion hunger`
  - [ ] **Check:** its health has not dropped.
  - [ ] **Check (Claude reads the log):** the log has no "took ... damage" line for that hit.

- [ ] **HUN-31** A stew leaves its bowl
  - [ ] Start: Fresh Ranger. Take the bread out (open the pack, shift-click the bread, `Esc`).
  - [ ] `/companion hunger give mushroom_stew`
  - [ ] `/companion hunger 10`. Wait for the meal to end.
  - [ ] Open the pack.
  - [ ] **Check:** the stew is gone and a bowl is in the pack.

- [ ] **HUN-32** Other food
  - [ ] Start: Fresh Ranger. Take the bread out (open the pack, shift-click the bread, `Esc`).
  - [ ] `/companion hunger give cooked_beef 2`
  - [ ] `/companion hunger 12`. Wait for the meal to end.
  - [ ] `/companion hunger`
  - [ ] **Check:** it ate one: food 20, saturation 12.8. One cooked beef is left in the pack.

- [ ] **HUN-33** A fight interrupts a meal
  - [ ] Start: Fresh Ranger, creative: unhurt, 8 bread in its pack.
  - [ ] Added: run `/companion mob zombie` once and `/kill @e[type=minecraft:zombie]`, so that the command is in your chat history.
  - [ ] `/companion hunger 10`, then at once `/companion mob zombie` from history, while it is eating.
  - [ ] **Check:** it stops eating, takes its sword and fights.
  - [ ] **Check:** the bread it was eating is still in the pack.
  - [ ] **Check (Claude reads the log):** "stopped eating".

- [ ] **HUN-34** Eats on the move
  - [ ] Start: Ranger unhurt, bread in its pack (Fresh Ranger if unsure).
  - [ ] `/companion hunger 10`, and walk away while it eats.
  - [ ] **Check:** it follows you.
  - [ ] **Check:** it finishes the meal.

- [ ] **HUN-35** Nothing to eat
  - [ ] Start: Fresh Ranger. Take all food out (open the pack, shift-click the bread, `Esc`).
  - [ ] `/companion hunger 10`. Wait 10 seconds.
  - [ ] **Check:** it does not eat.
  - [ ] **Check:** nothing else goes wrong: it still follows you.

- [ ] **HUN-36** The piece being eaten is out of the pack
  - [ ] Start: Fresh Ranger, unhurt, 8 bread in its pack.
  - [ ] `/companion hunger 10`, and at once right-click Ranger without sneaking. Do not click in the pack.
  - [ ] **Check:** the bread stack shows 7 while Ranger holds a piece.
  - [ ] **Check:** it still shows 7 after the meal.
  - [ ] `Esc`. `/companion hunger 10` again, open the pack while it eats, and this time click an empty slot.
  - [ ] **Check:** the bread stack shows as many as before that meal: the piece went back.
  - [ ] **Check (Claude reads the log):** "stopped eating". That a click in the pack stops a meal is read from code.

### Healing and starving

The food is out of the pack unless a step says otherwise, so that a meal does not get in the way.

- [ ] **HUN-40** Fast healing when full
  - [ ] Start: Fresh Ranger. Take the bread out (open the pack, shift-click the bread, `Esc`).
  - [ ] `/companion hunger 20 5`
  - [ ] Hurt Ranger by 10: `/damage @e[type=minecraft:mannequin,limit=1,sort=nearest] 10`
  - [ ] `/companion hunger` straight away, and again 2 seconds later.
  - [ ] **Check:** the line says "healing fast from saturation".
  - [ ] **Check:** about 2 health back in the first second and a half, with the saturation falling.

- [ ] **HUN-41** Slow healing at 18
  - [ ] Start: Fresh Ranger. Take the bread out (open the pack, shift-click the bread, `Esc`).
  - [ ] `/companion hunger 18`
  - [ ] Hurt Ranger by 10: `/damage @e[type=minecraft:mannequin,limit=1,sort=nearest] 10`
  - [ ] Run `/companion hunger` every couple of seconds for 10 seconds.
  - [ ] **Check:** the line says "healing slowly from food".
  - [ ] **Check:** one health after 4 seconds.
  - [ ] **Check:** that costs a food point, so at food 17 it reads "not healing or starving" and the health stays.

- [ ] **HUN-42** The whole loop, no commands
  - [ ] Start: Fresh Ranger, creative: 8 bread in its pack.
  - [ ] `/companion mob zombie`, and let the fight hurt it. Run the command two or three times if one zombie lands no hit.
  - [ ] Leave it alone for a minute. No hunger commands.
  - [ ] **Check:** it eats bread by itself.
  - [ ] **Check:** it is back at full health without a command (one `/companion hunger` at the end to read it).
  - [ ] Say how long it took and how much bread it used.

- [ ] **HUN-43** Starving on easy
  - [ ] Start: Fresh Ranger, `/difficulty easy`. Take the bread out (open the pack, shift-click the bread, `Esc`).
  - [ ] `/companion hunger 0`
  - [ ] Run `/companion hunger` every few seconds for a minute.
  - [ ] **Check:** the line says "starving".
  - [ ] **Check:** it loses 1 health every 4 seconds, down to 10, and stops there.
  - [ ] Say what a starvation hit looks and sounds like.

- [ ] **HUN-44** Starving on normal
  - [ ] Start: any Ranger with the food out of its pack (Fresh Ranger, open the pack, shift-click the bread, `Esc`).
  - [ ] `/difficulty normal`
  - [ ] Hurt it down to about 4 health: run `/companion hunger` to read its health, then `/damage @e[type=minecraft:mannequin,limit=1,sort=nearest] N` with N as the difference.
  - [ ] `/companion hunger 0`. Run `/companion hunger` every few seconds.
  - [ ] **Check:** it goes down to 1 health and stays alive.

- [ ] **HUN-45** Starving on hard
  - [ ] Start: any Ranger with the food out of its pack (Fresh Ranger, open the pack, shift-click the bread, `Esc`).
  - [ ] `/difficulty hard`
  - [ ] Hurt it down to about 3 health: run `/companion hunger` to read its health, then `/damage @e[type=minecraft:mannequin,limit=1,sort=nearest] N` with N as the difference.
  - [ ] `/companion hunger 0`
  - [ ] **Check:** it starves to death.
  - [ ] **Check:** it comes back after 5 seconds.
  - [ ] `/difficulty easy`.

### After a return from death

- [ ] **HUN-50** Returns fed
  - [ ] Start: Fresh Ranger, `/difficulty easy`. Added: take the bread out (open the pack, shift-click the bread, `Esc`), so that it does not start a meal at food 3.
  - [ ] `/companion hunger 3`
  - [ ] `/kill @e[type=minecraft:mannequin]`. Wait for it to return.
  - [ ] `/companion hunger`
  - [ ] **Check:** food 20, saturation 5.0, exhaustion 0.00, as a respawned player.
  - [ ] Open the pack.
  - [ ] **Check:** the gauge shows 20.
  - [ ] **Check (Claude reads the log):** "returned fed".

- [ ] **HUN-51** Killed while eating
  - [ ] Start: Ranger unhurt with 8 bread in its pack (Fresh Ranger if unsure).
  - [ ] Have the kill line ready in chat history: if you have not used it this sitting, run `/kill @e[type=minecraft:mannequin]` once and wait for Ranger to return.
  - [ ] `/companion hunger 3`, then at once `T`, `Up` until the kill line shows, `Enter`: kill it during the second and a half it is eating.
  - [ ] Wait for it to return. Open the pack.
  - [ ] **Check:** it has all its bread.
  - [ ] **Check:** it holds its sword.
  - [ ] **Check (Claude reads the log):** "stopped eating", then "killed".
  - [ ] If the kill came after the meal ended, say "could not time it". That is not a fail.

### What runs it down

On easy, each case starting with `/companion hunger 20`, which sets saturation to 0 so that the food level itself moves. Four exhaustion cost one food point.

- [ ] **HUN-11** Walking is free
  - [ ] Start: Fresh Ranger, `/difficulty easy`. `/companion hunger 20`
  - [ ] Walk about for a minute with Ranger close behind, never more than 8 blocks from it.
  - [ ] `/companion hunger`
  - [ ] **Check:** food 20, exhaustion 0.00.

- [ ] **HUN-12** Sprinting costs
  - [ ] Start: Fresh Ranger, `/difficulty easy`, creative. `/companion hunger 20`
  - [ ] Fly ahead so that Ranger runs after you from more than 8 blocks behind, for 50 blocks or more.
  - [ ] `/companion hunger`
  - [ ] **Check:** exhaustion has risen by about 0.1 for each block it ran, and the food level has dropped by one for every 40 blocks.
  - [ ] **Check (Claude reads the log):** "hungrier: food 19 of 20".

- [ ] **HUN-13** Too hungry to sprint
  - [ ] Start: Fresh Ranger, `/difficulty easy`, creative. Take its food out (open the pack, shift-click the bread, `Esc`).
  - [ ] `/companion hunger 7`. Fly 20 blocks off and watch it come.
  - [ ] **Check:** at 7 it runs.
  - [ ] `/companion hunger 6`. Fly 20 blocks off and watch it come.
  - [ ] **Check:** at 6 it only walks, visibly slower.
  - [ ] **Check:** chat says once that it is too hungry to sprint.

- [ ] **HUN-14** Jumping costs
  - [ ] Start: Fresh Ranger, `/difficulty easy`. `/companion hunger 20`. A one-block step nearby (place a row of blocks).
  - [ ] Lead it over the one-block step ten times, staying within 8 blocks of it.
  - [ ] `/companion hunger`
  - [ ] **Check:** exhaustion is up by 0.05 a jump, about 0.5.

- [ ] **HUN-15** Water costs
  - [ ] Start: Fresh Ranger, `/difficulty easy`. `/companion hunger 20`
  - [ ] 20 blocks of water: any water in the world, or this untested helper, standing on grass: `/fill ~1 ~-1 ~ ~20 ~-1 ~ minecraft:water`.
  - [ ] Lead it through the 20 blocks of water, staying within 8 blocks of it.
  - [ ] `/companion hunger`
  - [ ] **Check:** exhaustion is up by about 0.01 a block, less the stretches where it bobs out of the water.

- [ ] **HUN-16** A fight costs
  - [ ] Start: Fresh Ranger, `/difficulty easy`, creative.
  - [ ] `/companion hunger 20`
  - [ ] `/companion mob zombie`. Wait for the kill.
  - [ ] `/companion hunger`. Tell Claude the exhaustion; Claude counts the "struck" and "took" lines in the log.
  - [ ] **Check:** exhaustion is 0.1 for each strike and 0.1 for each hit it took, plus any running to the zombie.

- [ ] **HUN-17** The Hunger effect
  - [ ] Start: Fresh Ranger, `/difficulty easy`. Take its food out (open the pack, shift-click the bread, `Esc`).
  - [ ] `/companion hunger 20`
  - [ ] `/effect give @e[type=minecraft:mannequin,limit=1,sort=nearest] minecraft:hunger 10 39` (a vanilla command, untried on this build). Open the pack at once and watch the gauge.
  - [ ] **Check:** the gauge turns into rotten flesh and its count falls by about one a second for 10 seconds, to about 10.
  - [ ] **Check:** then it is a cooked chicken again and the count stops falling.
  - [ ] Say whether Ranger shows effect particles.

### On peaceful

The last two cases switch to peaceful. Go back to easy after each.

- [ ] **HUN-02** The command says when the world is on peaceful
  - [ ] Start: any Ranger.
  - [ ] `/difficulty peaceful`
  - [ ] `/companion hunger`
  - [ ] **Check:** the line ends with a note that on peaceful food never drops and refills by itself.
  - [ ] `/difficulty easy`

- [ ] **HUN-10** Peaceful refills it
  - [ ] Start: any Ranger. Added: take the bread out (open the pack, shift-click the bread, `Esc`), so that a meal is not what refills it.
  - [ ] `/difficulty peaceful`
  - [ ] `/companion hunger 10`. Wait 6 seconds.
  - [ ] `/companion hunger`
  - [ ] **Check:** food is back at 20: one point every half second.
  - [ ] `/difficulty easy`

## Coverage

| Part | Cases | Count |
|---|---|---|
| 1. Request screen | REQ-01 to REQ-16 | 16 |
| 2. Crafting by command | CRF-01 to CRF-12 | 12 |
| 3. Smelting and fuel | SML-01 to SML-14, FUE-01 to FUE-04 | 18 |
| 4. Gathering | GTH-01 to GTH-32, HRV-01 to HRV-07 | 39 |
| 5. Hunger | HUN-01 to HUN-17, HUN-20 to HUN-36, HUN-40 to HUN-45, HUN-50, HUN-51 | 42 |
| **Total** | | **127** |
