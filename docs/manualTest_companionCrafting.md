# Manual test plan: companion crafting and smelting

What a person has to check by joining a server with an unmodded Minecraft client. The headless checks prove what the server does with a pack, a crafting table and a furnace. They cannot click a trade screen, and they cannot see what a client draws, so this plan covers that part.

- **Covers:** one companion on Paper asked to make things: the request screen (the game's trade screen, repurposed), crafting from its pack, crafting at a crafting table, smelting in a furnace, and the fuel it chooses.
- **Test rig:** the visual demo in the Paper body spike ([how to run it](../spikes/body-paper/README.md#visual-demo)). The companion is called "Ranger".
- **Does not cover:** NeoForge (no demo there), gathering the wood and saplings (a separate behaviour: put the items in its pack by hand), hunger, or anything the headless checks already prove.
- **Format:** the same as [the companion body plan](manualTest_companionBody.md), including its rules for keeping the file and its result words.

## Where it stands

Current build: `29e5c8f`, on `main`. Run 1 began on 2026-12-05 and covered the request screen, crafting by command, and smelting and fuel: Claude drove the owner's unmodded 26.3 client on the test server while the owner watched. How that is done, and what it cannot do, is in [the run 1 checklist](manualTest_companionV2_run1.md#when-claude-drives-the-client).

| Result | Cases |
|---|---|
| Pass | 38 |
| Partial | 7 |
| Not run | 1 |
| **Total** | **46** |

**The cases that need a person most** are REQ-04 to REQ-10: how a click on the request screen reaches the server was worked out by reading Paper's code and could not be run without a client. In run 1, REQ-04 to REQ-07, REQ-09 and REQ-10 passed; REQ-08 is still to do. If REQ-04 or REQ-07 fails, every other case can still be run with the `/companion craft` and `/companion smelt` commands.

**This changes two cases in the companion body plan.** TRD-01 there expects "1 emerald for 3 bread": the placeholder bread trade is gone, and sneak and right-click now opens the request screen (REQ-01 here). TRD-02, making that trade, no longer applies.

## What the headless checks already prove

On `9b7a816`, the build this plan was written against, 61 of 65 checks pass (115 of 119 on `29e5c8f`); the other 4 are the known gaps of the body spike. The 15 below are the crafting ones. A headless pass shows what the server does. It does not change a case's result here.

| Check | What it proves | Cases it backs |
|---|---|---|
| `craft_own_grid` | 3 oak logs, no crafting table: asked for 8 planks, made 8 from 2 logs one tick later, 1 log left | CRF-01 |
| `craft_table_missing` | 3 planks and 2 sticks, no table: a wooden pickaxe is refused, pack unchanged, owner told once | CRF-03 |
| `craft_at_table` | The same pack with a table 5.8 blocks away: walked there in 20 ticks, crafted 1.99 blocks from it | CRF-02, REQ-14 |
| `craft_intermediate` | 1 oak log, asked for 4 sticks: 4 planks first, then 4 sticks, 2 planks left | CRF-05 |
| `craft_two_levels` | 2 oak logs and a table, asked for a wooden pickaxe: planks, sticks, planks, pickaxe | CRF-05 |
| `craft_missing_ingredient` | 5 cobblestone, asked for a stick: refused with "it needs 2 more planks of any kind" | CRF-06 |
| `craft_full_pack` | A pack with no free slot: 4 planks refused, pack unchanged | CRF-07 |
| `fuel_rule_order` | The order charcoal, saplings and leaf litter, planks, logs; coal, sticks and planks that do not burn are never picked | FUE-01 to FUE-03 |
| `smelt_charcoal` | 3 oak logs in a real furnace: 1 plank lit it at tick 19, the first charcoal went in as fuel at tick 319, done at tick 419 with 1 charcoal and 3 planks in the pack | SML-01 |
| `smelt_charcoal_owner_rule` | The same with the fuel order exactly as the owner gave it: a log lit the furnace, then the first charcoal | FUE-04 |
| `smelt_kindling_first` | 2 logs and 2 saplings: both saplings burnt first, then the first charcoal | FUE-01 |
| `smelt_no_furnace` | No furnace in reach: refused, pack unchanged | SML-05 |
| `smelt_single_log` | One log cannot be both fuel and charcoal: refused, the log is still a log | SML-07 |
| `request_menu` | Pack of 2 oak logs, owner carrying 1 coal and 1 stick: the list is planks, charcoal, torch; choosing planks makes them; coal and stick handed over become torches, and the 4 spare sticks stay in the trade slots | REQ-01, REQ-04, REQ-07, REQ-09 |
| `request_list_rules` | A recipe with three kinds of ingredient lists all three in its tooltip; three kinds cannot be handed over; nothing is asked of the owner when the pack has no room | REQ-11, REQ-12 |

`smelt_45_spruce_logs`, the owner's own example, takes seven and a half minutes and runs only when asked for (`-Dhallonia.spike.long=true`). It passed once on this build, 62 of 66 with it included; its numbers are in the note on SML-01.

## Setup

1. [Build the plugin](../spikes/body-paper/README.md#how-to-run) and [start the demo server](../spikes/body-paper/README.md#visual-demo). Note the commit you built from.
2. Join from an unmodded Minecraft 26.3 client. Ranger appears in front of you with an iron kit and 8 bread.
3. Give yourself what the cases use: `/give @s oak_log 16`, `/give @s spruce_log 45`, `/give @s crafting_table`, `/give @s furnace`, `/give @s coal 4`, `/give @s stick 5`, `/give @s oak_sapling 4`, `/give @s raw_iron 2`.
4. Items reach Ranger through its pack: right-click it and move them into the top four rows.

Commands used here:

| Command | What it does |
|---|---|
| Sneak and right-click Ranger, or `/companion trade` | Opens the request screen |
| Right-click Ranger, or `/companion pack` | Opens its pack |
| `/companion craft <item> [count]` | Asks for an item by its game id, for example `/companion craft stick 4`. Count 1 if left out. |
| `/companion smelt <item> [count]` | Asks for what comes out of the furnace, for example `/companion smelt charcoal`. Everything it holds if the count is left out. |
| `/companion follow`, `/companion hold` | A new order. It ends whatever Ranger was making. |

Evidence: the server log records every step as `SPIKE|demo|Ranger|...` lines, for example `crafted 4 oak_planks from 1 oak_log`, `fuel: 1 oak_planks`, `put 2 oak_log in the furnace`, `smelted 2 charcoal, fuel used: 1 oak_planks, then 1 charcoal`, `cannot craft stick: it needs 2 more planks of any kind`. Ranger tells you the outcome in chat as well. Screenshots show the tester's player name, so they stay on the tester's machine and out of this repository.

## Cases

"Req" points at a decision in [the proposal](v1-companion-proposal.md) section 2 (`D-x`) or at its section 4.1.

### Request screen

| ID | Case | Steps | Expected | Req | Result | Build | Note |
|---|---|---|---|---|---|---|---|
| REQ-01 | The list | Put 2 oak logs in Ranger's pack. Empty your own inventory. Sneak and right-click Ranger. | A trade screen titled "Ranger can make" with two lines: 1 oak log for 4 oak planks, and 2 oak logs for 2 charcoal | D-12 | Partial | `29e5c8f` | Run 1: the title and both lines seen; the tooltips give 1 oak_log and 2 oak_log. The counts drawn on the lines themselves were too small to read from the screen capture. Opened with `/companion trade`, not by sneak and right-click. The list itself is checked headless (`request_menu`). |
| REQ-02 | Nothing to offer | With only its kit and bread in the pack and your own inventory empty, sneak and right-click | No screen opens. Chat says Ranger can make nothing yet and what to put in its pack. | D-12 | Pass | `29e5c8f` | Run 1: no screen, and the chat line "Ranger can make nothing from its pack or from what you carry. Put logs, planks or ore in its pack (right-click it) and ask again." Opened with `/companion trade`, not by sneak and right-click. |
| REQ-03 | Tooltip | As REQ-01. Hover over the planks on the right of the first line, then over the charcoal. | Planks: "Uses from its pack: 1 oak_log", "Choose this line to ask for it". Charcoal: "Smelts all it holds: 2 oak_log", "Choose this line to ask for it", "In a furnace within 8 blocks". | 4.1 | Pass | `29e5c8f` | Run 1: both tooltips read as expected, each under the item's name. The game draws a tooltip for the price and the result of each line (read from the 26.1.2 client code). |
| REQ-04 | Choosing a line is the request | As REQ-01. Click the oak planks line. | The screen closes. Chat: "Ranger crafted 4 oak_planks from 1 oak_log. Look in its pack." Its pack holds 4 oak planks and 1 oak log. | D-12 | Pass | `29e5c8f` | Run 1: the screen closed by itself, chat as expected, and the server log has `crafted 4 oak_planks from 1 oak_log`. Seen in a client for the first time. The click reaches the plugin as a trade-select event. Read from Paper's code; never run. |
| REQ-05 | Your items are left alone | Carry oak logs yourself. Open the screen, click the oak planks line. | As REQ-04, and you still have every log you carried. No item is left on your cursor or shown in the trade slots. | D-12 | Pass | `29e5c8f` | Run 1: carried 3 logs, still 3 after the click (counted by `/clear`). With logs carried a third line showed, as the checklist says it may. The client moves your logs into the trade slots before the server answers; the server then puts that right. Worth a close look. |
| REQ-06 | A line that needs your items | Pack: 2 oak logs. Carry 1 coal and 5 sticks. Open the screen. Hover the torch line's result, then click the line. | A third line: 1 coal and 1 stick for 4 torches. Tooltip: "Needs from you: 1 coal, 1 stick", "Choose this line, then click the result to hand them over". After the click your coal and sticks sit in the two trade slots and torches show in the result slot. Nothing has been made yet. | D-12 | Pass | `29e5c8f` | Run 1: third line and tooltip as expected; after the click coal and sticks sat in the trade slots, torches in the result slot, no chat line, screen open. |
| REQ-07 | Handing over | Continue from REQ-06: click the torches in the result slot. | You get no torches. The screen closes. Chat: "Ranger crafted 4 torch from 1 coal, 1 stick. Look in its pack." The pack holds 4 torches. | D-12 | Pass | `29e5c8f` | Run 1: chat as expected, no torch on the player, torches in the pack; the server log has `crafted 4 torch from 1 coal, 1 stick`. Server side checked headless with a stand-in for the trade slots (`request_menu`). |
| REQ-08 | Shift-click hands over too | As REQ-06, then shift-click the result | As REQ-07. No torch reaches your inventory. | D-12 | Not run | | Run 1: not tried. It needs Shift held during a click, which the tool Claude drives the client with cannot do. For the owner. |
| REQ-09 | Spare items come back | After REQ-07, look at your inventory | 4 sticks are back with you; the coal is gone | D-12 | Pass | `29e5c8f` | Run 1: 4 sticks and no coal on the player afterwards (counted by `/clear ... 0`). The game returns what is left in the trade slots when the screen closes. |
| REQ-10 | Changing your mind | As REQ-06, then press Esc instead of clicking the result | The coal and sticks are back in your inventory. Nothing was made. | D-12 | Pass | `29e5c8f` | Run 1: 1 coal and 5 sticks back after `Esc`; no chat line and no craft in the server log. |
| REQ-11 | Three kinds of ingredient | Pack: 1 brown mushroom, 1 spider eye, 1 sugar. Open the screen, hover the result, click the line. | One line for a fermented spider eye, showing two of the three ingredients. The tooltip lists all three. Clicking it makes one. | 4.1 | Pass | `29e5c8f` | Run 1: one line showing two ingredients; the tooltip lists all three; one was made. A trade line has room for two kinds. Listing checked headless (`request_list_rules`). |
| REQ-12 | Three kinds from you | Carry the three items of REQ-11 yourself, with none in the pack. Open the screen. | No line for a fermented spider eye: the screen has two trade slots. Put the items in the pack instead. | 4.1 | Pass | `29e5c8f` | Run 1: no screen opened; chat gave the "can make nothing" line of REQ-02, as the checklist estimated. Opened with `/companion trade`, not by sneak and right-click. A known limit of the vanilla screen. |
| REQ-13 | Nothing can be bought | As REQ-01. Without choosing a line, drag an oak log of your own into the left trade slot. If planks show as a result, click them. | You get no planks and keep your log | D-12 | Pass | `29e5c8f` | Run 1: planks showed in the result slot; clicking them gave nothing and chat said "Ranger needs nothing from you for that. Choose its line to ask for it." The log came back on `Esc`. |
| REQ-14 | A line that needs a table | Pack: 3 oak planks, 2 sticks. Place a crafting table within 8 blocks. Open the screen, hover the wooden pickaxe, click its line. | Tooltip ends "At a crafting table within 8 blocks". The screen closes, Ranger walks to the table, and chat reports the pickaxe. | D-12 | Partial | `29e5c8f` | Run 1, with the yard's crafting table: tooltip, closing screen and chat ("... at the crafting table") as expected, and the server log has `going to a crafting table`. The walk was not watched: Ranger was behind the camera and crafted one second later. The tooltip does not end with the table line: the game adds its own attack lines for a tool below it. |
| REQ-15 | By command | `/companion trade` | The same screen as sneak and right-click | | Partial | `29e5c8f` | Run 1: the command opens the screen with both lines. It was not compared with sneak and right-click, which Claude could not do. |
| REQ-16 | A hand-over with no room is refused | Fill every slot of the pack's top four rows: the bread, one single oak plank, and cobblestone in the other 34. Carry one named plank (`/give @s oak_planks[custom_name="Heirloom"] 1`). Open the request screen, click the stick line, then click the sticks in the result slot. | Chat: "Ranger has no room in its pack for 1 oak_planks. Nothing was taken." The named plank is still in the trade slot and comes back to you on `Esc`. The pack is unchanged. | | Pass | `29e5c8f` | Run 1: chat as expected; the named plank moved into the trade slot by itself when the line was chosen, stayed there after the click, and came back still named on `Esc`; the pack was unchanged. New in `64c1f4f`. Backed by `request_hand_over_needs_room`, with a plain inventory standing in for the trade slots. Not known: whether the game moves a named plank into the trade slot by itself when the line is clicked; if it does not, put it there by hand. |

### Crafting

| ID | Case | Steps | Expected | Req | Result | Build | Note |
|---|---|---|---|---|---|---|---|
| CRF-01 | From the pack, no table | Pack: 3 oak logs. No crafting table near. `/companion craft oak_planks 8` | Chat: "Ranger crafted 8 oak_planks from 2 oak_log. Look in its pack." One arm swing. The pack holds 8 planks and 1 log. | D-12 | Partial | `29e5c8f` | Run 1: chat as expected and the server log has `crafted 8 oak_planks from 2 oak_log`; the pack showed planks and a log. The arm swing was not watched: Claude sees a screenshot every second or so. |
| CRF-02 | At a crafting table | Pack: 3 oak planks, 2 sticks. Place a table 5 or 6 blocks from Ranger. `/companion craft wooden_pickaxe` | It walks to the table, stops within 2 blocks facing it, swings its arm once, and chat reports the pickaxe "at the crafting table". Then it follows you again. | D-12 | Partial | `29e5c8f` | Run 1, table set 6 blocks away by command: it walked to the table and stopped 1.7 blocks from its centre, facing it (seen in screenshots, position read by command); chat reported the pickaxe "at the crafting table"; in a second run it was back 2.6 blocks from the player nine seconds later. The arm swing was not watched: Claude sees a screenshot every second or so. How the walk and the swing look is the part nobody has seen. |
| CRF-03 | No table in reach | As CRF-02 with no table placed | Chat: "Ranger cannot craft wooden_pickaxe: it needs a crafting table within 8 blocks." It does not move. The pack is unchanged. | D-12 | Pass | `29e5c8f` | Run 1, on open ground: the refusal as expected; its position was the same before and after, and nothing was crafted. |
| CRF-04 | Table too far | As CRF-02 with the table 12 blocks away | The same refusal as CRF-03 | D-12 | Pass | `29e5c8f` | Run 1, table set 12 blocks from Ranger by command: the same refusal. The reach is 8 blocks, as for a bed. Proposed, for the owner to confirm. |
| CRF-05 | Needed items are made first | Pack: 1 oak log. `/companion craft stick 4` | The log line `crafted 4 oak_planks from 1 oak_log on the way to stick`, then chat reports 4 sticks. The pack holds 4 sticks and 2 planks. | D-12 | Pass | `29e5c8f` | Run 1: the server log has `crafted 4 oak_planks from 1 oak_log on the way to stick` and then `crafted 4 stick from 2 oak_planks`; chat reported the sticks. |
| CRF-06 | Missing ingredient | Pack: no planks or logs. `/companion craft stick` | Chat: "Ranger cannot craft stick: it needs 2 more planks of any kind." | D-12 | Pass | `29e5c8f` | Run 1: chat as expected. |
| CRF-07 | No room | Fill every slot of the top four rows, one of them with 2 oak logs. `/companion craft oak_planks` | Chat: "Ranger cannot craft oak_planks: its pack has no room for 4 oak_planks." The pack is unchanged. | D-12 | Pass | `29e5c8f` | Run 1, with the bread, 2 oak logs and 34 stacks of cobblestone in the top four rows: chat as expected; the pack looked the same before and after. |
| CRF-08 | Table broken on the way | As CRF-02, and break the table while Ranger walks to it | Chat: "Ranger cannot craft wooden_pickaxe: the crafting table is gone." The pack is unchanged. | | Pass | `29e5c8f` | Run 1, with the server slowed to 5 ticks a second so the table could be removed during the walk (`/tick rate 5`, then `/fill ... air replace crafting_table`): chat as expected, and nothing was crafted. |
| CRF-09 | A fight comes first | As CRF-02 on easy difficulty, with `/companion mob zombie` while it walks | It fights the zombie, then goes back to the table and crafts | | Pass | `29e5c8f` | Run 1: the server log has the zombie as opponent, three strikes in about a second, `no opponent`, then `going to a crafting table` and the pickaxe. The errand was asked for during the fight. The fight itself was too short to watch. On easy, slimes also spawn on the flat world. An errand is paused, not ended, by a fight. |
| CRF-10 | A new order ends it | As CRF-02, and `/companion follow` while it walks | It turns back to you. The log says `errand ended early`. The pack is unchanged. | | Partial | `29e5c8f` | Run 1, at 5 ticks a second: the server log has `errand ended early` one second after `going to a crafting table`, and the planks and sticks were still there for the next craft. Whether it turned back to the player was not watched. |
| CRF-11 | Wrong words | `/companion craft`, `/companion craft nosuchitem`, `/companion craft stick 999` | Three plain chat answers: how to use the command, "The game has no item called nosuchitem.", and the allowed count | | Pass | `29e5c8f` | Run 1: the three answers as expected; the count line is "The count is a number from 1 to 64." |
| CRF-12 | Worn items are not ingredients | Pack: only its kit and bread. `/companion craft stick` | Refused as CRF-06. It still wears its kit and holds its sword and shield. | D-12 | Pass | `29e5c8f` | Run 1: refused as CRF-06; `/data get entity ... equipment` listed the helmet, chestplate, leggings, boots, sword and shield. It crafts from the top four rows only. |

### Smelting

| ID | Case | Steps | Expected | Req | Result | Build | Note |
|---|---|---|---|---|---|---|---|
| SML-01 | The owner's example | Pack: 45 spruce logs. Place a furnace within 8 blocks. Open the request screen and click the charcoal line. | The furnace's own screen opens for you. Ranger walks to the furnace. One spruce plank goes in as fuel and 44 logs to be cooked. After 10 seconds the first charcoal is done; at 15 seconds the plank is spent and a charcoal takes its place. About seven and a half minutes later chat says: "Ranger smelted 44 charcoal, fuel used: 1 spruce_planks, then 6 charcoal. Look in its pack." The pack holds 38 charcoal and 3 spruce planks. | D-12 | Pass | `29e5c8f` | Run 1: chat read "Ranger smelted 44 charcoal, fuel used: 1 spruce_planks, then 6 charcoal. Look in its pack." 440 seconds after the request. The pack held 38 charcoal and 3 spruce planks, counted by moving both stacks to the player. The server log has the plank and 44 logs going in, a charcoal as fuel 15 seconds later and then every 80 seconds, six in all. The first charcoal at 10 seconds is inferred from that: the charcoal burnt at 15 seconds can only have been it. Server side: the long headless check `smelt_45_spruce_logs` passed with these numbers. The plank went in at tick 19, charcoal at ticks 319, 1919, 3519, 5119, 6719 and 8319, and it finished at tick 8819. |
| SML-02 | The furnace screen | During SML-01, watch the furnace screen | Logs, fuel and the flame behave as in any furnace. Charcoal leaves the result slot as Ranger takes it. | D-12 | Pass | `29e5c8f` | Run 1: the furnace screen was looked at six times over the seven and a half minutes: the top stack shrank, the flame burned, and the result slot was empty every time. An unmodded client cannot show Ranger's pack on the same screen; see SML-03 and SML-04 for what you can do from it. |
| SML-03 | Adding your own material | During a smelt, put spruce logs of your own on the stack in the furnace | They are cooked too, and Ranger takes that charcoal into its pack | D-12 | Pass | `29e5c8f` | Run 1, in a smelt of 10 oak logs asked for from the request screen: 4 of the player's logs added to the top slot. Chat reported 13 charcoal (9 and 4), and the furnace was empty at the end. |
| SML-04 | Your fuel is used first | Before the fire runs low, put coal of your own in the fuel slot | Ranger adds no fuel while that slot holds something | D-12 | Pass | `29e5c8f` | Run 1, in the same smelt as SML-03: the player's coal went into the fuel slot while the plank burned. Ranger added no fuel for the 80 seconds the coal burned and added a charcoal the second it ran out. The final line lists "fuel used: 1 oak_planks, then 1 charcoal": the player's coal is not counted. |
| SML-05 | No furnace in reach | Pack: 3 oak logs. No furnace near. `/companion smelt charcoal` | Chat: "Ranger cannot smelt charcoal: it needs a furnace within 8 blocks." | D-12 | Pass | `29e5c8f` | Run 1, on open ground: chat as expected. |
| SML-06 | Furnace in use | Put raw iron in a furnace yourself, then `/companion smelt charcoal` with logs in the pack | It walks there, then chat: "Ranger cannot smelt charcoal: the furnace is in use for something else." Your iron is untouched. | | Pass | `29e5c8f` | Run 1, with the iron put in the furnace by command: it walked to the furnace (2.4 blocks, position read by command), chat as expected, and the furnace still held 1 raw iron. |
| SML-07 | One log only | Pack: 1 oak log and no other fuel. `/companion smelt charcoal` | Refused: it has no fuel left. The log is still a log in the pack. | 4.1 | Pass | `29e5c8f` | Run 1: refused with "Ranger cannot smelt charcoal: it has no fuel left after 0 (it burns charcoal, saplings, leaf litter, planks and logs)." The log was still an oak log in the pack. |
| SML-08 | A count | Pack: 6 oak logs. `/companion smelt charcoal 2` | It puts 2 logs in the furnace and reports 2 charcoal | | Pass | `29e5c8f` | Run 1: the server log has `put 2 oak_log in the furnace`; chat reported 2 charcoal; the pack held 3 oak logs, 3 oak planks and 1 charcoal, counted by moving them to the player. The first charcoal fuels the second, so 1 is left in the pack, with 3 planks and 3 logs. |
| SML-09 | Something that is not wood | Pack: 2 raw iron, 1 oak log. `/companion smelt iron_ingot` | 2 iron ingots, "fuel used: 2 oak_planks" | D-12 | Pass | `29e5c8f` | Run 1: chat read "Ranger smelted 2 iron_ingot, fuel used: 2 oak_planks. Look in its pack." |
| SML-10 | It stays at the furnace | Walk 10 blocks away during a smelt | Ranger stays at the furnace, facing it, and swings its arm when it loads or takes something. It follows you again when it has finished. | | Partial | `29e5c8f` | Run 1, with the player 11 blocks away: Ranger's position was the same 11 seconds apart, beside the furnace, where it was also seen standing; which way it faced could not be told from the screenshot. When the smelt ended it was 2.7 blocks from the player half a minute later. The arm swing was not watched. Whether it should break off when you walk far away is open; see the report. |
| SML-11 | A fight during a smelt | On easy difficulty, `/companion mob zombie` during a smelt | It fights, then walks back to the furnace and carries on. The furnace kept cooking meanwhile. | | Pass | `29e5c8f` | Run 1, in the same smelt as SML-10: the server log has the zombie as opponent and three strikes; Ranger was back at the furnace afterwards; the furnace went from 7 logs to 6 across the fight (read by command), and the smelt ended with all 9 charcoal. |
| SML-12 | A new order ends it | `/companion follow` during a smelt | It comes back to you. What is in the furnace stays in the furnace for you to take. | | Pass | `29e5c8f` | Run 1, with the player 11 blocks away: the server log has `errand ended early`; Ranger came to the player; the furnace still held 8 oak logs and 1 charcoal. |
| SML-13 | Furnace broken during a smelt | Break the furnace during a smelt | Chat: "Ranger cannot smelt charcoal: the furnace is gone." The furnace drops what it held, as it does for anyone. | | Pass | `29e5c8f` | Run 1, furnace broken by command (`/setblock ... air destroy`): chat as expected; a furnace and 9 oak logs lay on the ground. |
| SML-14 | The furnace screen from a distance | In SML-01, stand more than 8 blocks from the furnace when you click the line | The furnace screen still opens and stays open | D-12 | Pass | `29e5c8f` | Run 1, with Ranger told to hold beside the furnace and the player 13 blocks from it: the furnace screen opened and stayed open for the whole seven and a half minutes. In creative mode the game's own reach for an open container is about 9 blocks (an estimate from the game's code), so the player stood well beyond that. Expected from reading the server code; never run. |

### Fuel

| ID | Case | Steps | Expected | Req | Result | Build | Note |
|---|---|---|---|---|---|---|---|
| FUE-01 | Saplings before logs | Pack: 2 oak logs, 2 oak saplings. `/companion smelt charcoal` | "fuel used: 2 oak_sapling, then 1 charcoal". No log is burnt. | 4.1 | Pass | `29e5c8f` | Run 1: chat read "... fuel used: 2 oak_sapling, then 1 charcoal ..."; both logs became charcoal. |
| FUE-02 | Charcoal first | Pack: 1 charcoal, 4 oak saplings, 4 oak logs. `/companion smelt charcoal` | "fuel used: 1 charcoal". The saplings are untouched. | 4.1 | Pass | `29e5c8f` | Run 1: chat read "Ranger smelted 4 charcoal, fuel used: 1 charcoal. Look in its pack." The saplings were still in the pack. |
| FUE-03 | Coal is never burnt | Pack: 2 raw iron, 4 coal, no wood. `/companion smelt iron_ingot` | Refused: it has no fuel left, and the message names what it burns. The coal and the iron are in the pack. | 4.1 | Pass | `29e5c8f` | Run 1: refused with "Ranger cannot smelt iron_ingot: it has no fuel left after 0 (it burns charcoal, saplings, leaf litter, planks and logs)." The raw iron and the coal were still in the pack. The owner's rule names charcoal, saplings, leaf litter and logs. Leaving coal alone is proposed, for the owner to confirm. |
| FUE-04 | Planks before logs | Pack: 3 oak logs. `/companion smelt charcoal` | The log says `crafted 4 oak_planks from 1 oak_log for fuel`. "fuel used: 1 oak_planks, then 1 charcoal". The pack ends with 1 charcoal and 3 planks. | 4.1 | Pass | `29e5c8f` | Run 1: the server log has `crafted 4 oak_planks from 1 oak_log for fuel`; chat read "... fuel used: 1 oak_planks, then 1 charcoal ..."; the pack showed charcoal and planks. The refinement proposed in section 4.1. With the order exactly as the owner gave it, a whole log is burnt and no planks are left (`smelt_charcoal_owner_rule`). |

## Open issues

No case has failed. Two things seen in run 1 that are not failures:

- **A warning on rejoining.** The server logged `moved too quickly!` for the player at most rejoins, 34 lines over 25 joins, on `29e5c8f`. Nothing was seen to go wrong in the client. Cause not looked into.
- **REQ-14's wording.** The tooltip of a tool does not end with the crafting table line: the game adds its own attack damage and speed lines below it. The expectation should say "has the line".
- **The no-fuel message.** When nothing has been smelted yet it reads "it has no fuel left after 0 (it burns ...)" (SML-07, FUE-03). "After 0" is correct and reads oddly.

## Run log

| # | Date | Build | Tester | What was run | Outcome |
|---|---|---|---|---|---|
| 1 | 2026-12-05 | `29e5c8f` | Claude driving the owner's client, the owner watching | The request screen (REQ-01 to REQ-07 and REQ-09 to REQ-16), crafting by command (CRF-01 to CRF-12), and smelting and fuel (SML-01 to SML-14, FUE-01 to FUE-04), from [the run 1 checklist](manualTest_companionV2_run1.md). REQ-08 left for the owner. Chat lines and item counts were read from the client's own log, crafts from the server log, screens and tooltips from the screen. | Request screen: 12 pass, 3 partial, 1 not run. Crafting: 9 pass, 3 partial. Smelting and fuel: 17 pass, 1 partial. No failure. The partials are checks about motion or small numbers that could not be read this way. |
