# Manual test plan: companion gathering

What a person has to check by joining a server with an unmodded Minecraft client, for the V2 gathering behaviour: felling trees for wood, and harvesting ripe crops. The headless checks prove what the server does (which blocks go, when, and what ends up in the pack). They cannot see what a client draws, and they use trees and fields built by the check, on flat ground.

- **Covers:** `/companion gather wood [count]` and `/companion gather crops [count]` on Paper: how the work looks, the tool in hand, the pickup, replanting, each way it stops, and what interrupts it. 30 cases for wood and 7 for crops.
- **Test rig:** the visual demo in the Paper body spike ([how to run it](../spikes/body-paper/README.md#visual-demo)). The companion is called "Ranger".
- **Does not cover:** NeoForge (not built), the AI side, hunger (breaking a block costs a player hunger; that is the hunger piece), crafting or smelting with what was gathered, or anything the headless checks below already prove.
- **Kept like** [the companion body plan](manualTest_companionBody.md): the same rules for IDs, results and builds apply ("How to keep this file" there).

## Where it stands

Current build: `b73be3a`, not yet run by a person. Every case is Not run.

| Result | Cases |
|---|---|
| Pass | 0 |
| Not run | 37 |
| **Total** | **37** |

## Setup

1. [Build the plugin](../spikes/body-paper/README.md#how-to-run) and [start the demo server](../spikes/body-paper/README.md#visual-demo). Note the commit you built from.
2. Join from an unmodded Minecraft 26.3 client. Ranger appears in front of you with an iron kit and 8 bread. It has no axe.
3. The world starts on peaceful and you are an operator.

The demo world is flat, so trees and fields have to be made. These are vanilla commands and **have not been tried on this build**; if one is refused, say so and use the fallback.

| For | Command | Fallback |
|---|---|---|
| An oak 4 blocks in front of you | `/place feature minecraft:oak ~4 ~ ~` | `/give @s minecraft:oak_sapling 4` and `/give @s minecraft:bone_meal 32`, plant and feed |
| Other trees | `minecraft:birch`, `minecraft:spruce`, `minecraft:fancy_oak`, `minecraft:acacia`, `minecraft:dark_oak` in the same command | The matching sapling and bone meal (dark oak needs four in a square) |
| An axe for Ranger | `/give @s minecraft:iron_axe`, then `/companion pack` and put it in any pack slot | |
| A ripe field | A village farm, or hoe a row beside water and `/setblock ~ ~ ~ minecraft:wheat[age=7]` on each farmland block | Plant seeds and use bone meal |
| Hurt Ranger by a set amount | `/damage @e[type=minecraft:mannequin,limit=1,sort=nearest] 11` | Punch it |
| Fill its pack | `/gamemode creative`, `/companion pack`, put a full stack in every empty pack slot | |

Evidence, least effort first:

| Evidence | How | Good for |
|---|---|---|
| Server log | Lines starting `SPIKE\|demo\|Ranger\|`. Gathering adds: `going to the oak tree at x y z`, `broke oak_log with iron_axe in 10 ticks`, `picked up 1 oak_log`, `replanted oak_sapling at x y z`, `finished the oak tree at x y z: cut 4 logs, left 0 out of reach`, `left 1 stick it could not get to`, `gather stopped: <reason>; N logs gathered` (with `, M left lying` when it cut logs it could not pick up), and the same for crops with `harvest stopped`. | Timing, counts, stop reasons |
| Recording | `Win`+`Alt`+`R` (Xbox Game Bar) | The arm swing, the cracks, the pickup, anything about motion |
| Screenshot | `F2`; `F5` for third person | The tool in hand, a replanted sapling |
| Tester's word | Say what you saw | Anything |

Screenshots show the tester's player name, so they stay on the tester's machine and out of this repository.

## Cases

"Req" points at a decision in [the proposal](v1-companion-proposal.md) section 2 (`D-x`) or a requirement in [the requirements](hallonia-refined-requirements.md) (`B-xx`). "Backed by" in the note names the headless check that proves the server side of the case on build `b73be3a`; the case still needs a person for what a client shows.

### Wood: the work

| ID | Case | Steps | Expected | Req | Result | Build | Note |
|---|---|---|---|---|---|---|---|
| GTH-01 | The command starts it | Stand within 12 blocks of an oak. `/companion gather wood 4` | A chat line says Ranger will gather 4 logs. Ranger walks to the nearest tree and stops beside the trunk | D-8 | Not run | | Backed by `gather_wood_hand`. |
| GTH-02 | It faces the log and swings | Watch it cut, from the side | Its head and body turn to the log it is cutting, it looks up for the higher logs, and its arm swings without a pause, as a player's does when mining | D-1b, D-7 | Not run | | The server sends a swing every fourth tick; nobody has seen it. |
| GTH-03 | By hand without an axe | Give it no axe. Watch its hand and time one log | The sword leaves its hand while it cuts; the hand is empty. One log takes about 3 seconds | D-1b | Not run | | Backed by `gather_wood_hand`: 61 ticks a log, 67 from one log to the next. |
| GTH-04 | With an axe from its pack | Put an iron axe in its pack. `/companion gather wood 4` | The axe shows in its hand while it cuts. One log takes about half a second | D-1b | Not run | | Backed by `gather_wood_axe`: 10 ticks a log, 16 from one to the next. |
| GTH-05 | Cracks, particles and sound | Watch a log while it is cut by hand | Cracks spread over the log as on a block a player mines, and the log breaks with the usual particles and sound | D-1b | Not run | | The cracks are sent to each player within 32 blocks. Untested in any form. |
| GTH-06 | Lowest log first | Watch the order | It cuts from the ground up | D-8 | Not run | | Backed by `gather_out_of_reach`. |
| GTH-07 | It picks the logs up | Watch the dropped logs, then `/companion pack` | The logs fly to Ranger as they do to a player, and are in its pack | D-1b | Not run | | Backed by `gather_wood_axe` for the pack. The fly-to animation is untested. |
| GTH-08 | The axe wears | Note the axe's durability bar before and after 8 logs | It has lost 8 uses | D-1b | Not run | | Backed by `gather_wood_axe`: 1 per log. |
| GTH-09 | It replants | Put one oak sapling in its pack. Let it finish an oak | A sapling stands where the trunk was. Its arm swings and the planting sound plays | D-12 | Not run | | Backed by `gather_wood_axe`. Swing and sound untested. |
| GTH-10 | It breaks leaves for a sapling | Give it no sapling. Let it finish an oak | After the trunk it breaks leaves near it, empty-handed, until a sapling drops, then plants it. If none drops it stops when no leaf is in reach and plants nothing | D-12 | Not run | | Backed by `gather_trims_for_sapling`. A sapling drops from about 1 oak leaf in 20. |
| GTH-11 | It keeps the spare saplings and sticks | `/companion pack` after two trees | Saplings beyond the one planted, and any sticks and apples it walked over, are in the pack | D-12 | Not run | | Backed by `gather_replants`. |
| GTH-12 | Leaves in the way | Use an oak whose leaves start at head height (a 4-log oak) | It breaks the leaf in front of it and walks in to the trunk, and to the dropped logs | D-8 | Not run | | Backed by `gather_game_grown_tree`. |
| GTH-13 | Logs it cannot reach stay | `/place feature minecraft:spruce ~4 ~ ~`, then `/companion gather wood 20` | It cuts about the lowest 7 logs and leaves the rest hanging. The log line says how many it left | D-8 | Not run | | Backed by `gather_out_of_reach`: cut 7 of 10, left 3. Known limit: the top of a tall tree is left floating. |
| GTH-14 | Gear back afterwards | Watch its hand when it finishes | It holds its sword again and follows you | D-9 | Not run | | Backed by `gather_wood_axe`. |
| GTH-29 | Logs first, and a drop it cannot get to | Throw a stick into a hole two blocks deep beside the tree before it starts | It picks up every log, tries for the stick for about 4 seconds, leaves it, and the log says `left 1 stick it could not get to`. The chat line counts all the logs | D-8 | Not run | | Backed by `gather_logs_before_other_drops`, with the stick walled in on flat ground. |
| GTH-30 | A drop resting on a leaf | Watch a felled oak whose leaves are decaying: a sapling or stick often lands on a lower leaf | It breaks the leaf under the drop, the drop falls, and it picks it up | D-12 | Not run | | Backed by `gather_drop_on_leaf`. Only a leaf within its reach. |
| GTH-31 | Logs built against a tree stay | Plant an oak. Build a wall of oak logs 3 long and 2 high from the foot of the trunk outwards. `/companion gather wood 20` | It fells the tree and leaves every log of the wall. | D-8 | Not run | | New in `64c1f4f`. Backed by `gather_leaves_log_wall`. Known limit: logs built in among the leaves still count as tree. |
| GTH-32 | It takes what you throw down and leaves what another player throws | Throw a stick beside the tree (`Q`). With a second player online, they throw spruce logs beside it too. `/companion gather wood 2` | It picks up your stick. The other player's logs stay on the ground and are not counted in the chat line. | | Not run | | New in `64c1f4f`. The second half needs a second account. Backed by `gather_leaves_strangers_drop`. |

### Wood: when it stops

| ID | Case | Steps | Expected | Req | Result | Build | Note |
|---|---|---|---|---|---|---|---|
| GTH-15 | The count is reached | Two oaks in range. `/companion gather wood 2` | It fells the whole nearer tree, not just 2 logs, leaves the other, and a chat line says it has the logs you asked for and how many it picked up | D-8 | Not run | | Backed by `gather_stops_at_count`. "Finishes the tree it starts" is Proposed. |
| GTH-16 | The pack is full | Fill its pack. `/companion gather wood 4` | It cuts nothing, or stops after the last log that fits, and a chat line says its pack is full | D-8 | Not run | | Backed by `gather_stops_pack_full`. |
| GTH-17 | No tree in range | Stand more than 12 blocks from any tree. `/companion gather wood 4` | A chat line says there is no tree it can cut within 12 blocks of you. It stays with you | D-8 | Not run | | Backed by `gather_stops_no_tree`. |
| GTH-18 | It leaves buildings alone | Build a post of 3 oak logs on grass with no leaves, and a log wall. `/companion gather wood 4` beside them, with no tree in range | It cuts neither, and says there is no tree | D-8 | Not run | | Backed by `gather_stops_no_tree`. Known limit: logs of the same kind touching a real tree count as part of it. |
| GTH-19 | You walk away | While it cuts, walk more than 16 blocks from it | It stops, a chat line says you are more than 16 blocks away and how many logs it cut and had to leave lying, and it comes after you | D-9 | Not run | | Backed by `gather_stops_owner_far`: 0 picked up, 1 left lying. |
| GTH-20 | A new order calls it off | While it cuts, `/companion follow` | It stops at once, holds its sword again and follows. The log says `errand ended early: gather wood` | D-9 | Not run | | Backed by `demo_errand` for the order. |
| GTH-21 | A tree it cannot walk to | Put a tree behind a wall two blocks high, with another tree in the open | It tries for up to 10 seconds, the log says `cannot get to the oak tree`, and it goes to the other tree | D-8 | Not run | | Not backed. There is no route-finding yet (proposal 6.7). |

### Wood: interruptions

| ID | Case | Steps | Expected | Req | Result | Build | Note |
|---|---|---|---|---|---|---|---|
| GTH-22 | A fight comes first | While it cuts, `/companion mob zombie` | It puts the axe away, fights with its sword and shield, then walks back to the tree and goes on | D-8 | Not run | | Backed by `gather_resumes_after_fight`. |
| GTH-23 | A meal comes first | While it cuts, hurt it by 11 | It stops cutting, eats, and the bread stays in its hand until each piece is eaten. Then it goes on | D-11 | Not run | | Backed by `gather_resumes_after_meal`. The meal rule did change with hunger: a meal now needs a food level below 20, which peaceful never gives. The run 1 checklist sets this case off with `/difficulty easy` and `/companion hunger 14` instead (inferred from the eating rule, not yet run). |
| GTH-24 | Your bedtime comes first | `/time set night`, start it on a tree, get into a bed within 16 blocks | It leaves the tree and goes to sleep as it does on any night. In the morning it walks back and goes on | D-10 | Not run | | Not backed by a gathering check; `demo_sleep_with_owner` covers sleep alone. |
| GTH-25 | Dying ends it | While it cuts, `/kill @e[type=minecraft:mannequin]` | It comes back after 5 seconds and follows you. It does not go back to the tree | D-8 | Not run | | Not backed. |

### Wood: other trees

| ID | Case | Steps | Expected | Req | Result | Build | Note |
|---|---|---|---|---|---|---|---|
| GTH-26 | Birch and spruce | Place one of each. `/companion gather wood 20` | Each is felled as far as it can reach and replanted with its own sapling if the pack has one | D-8 | Not run | | Only oak has been run headless. |
| GTH-27 | Bent and branched trunks | `minecraft:acacia` and `minecraft:fancy_oak` | It takes the trunk, the bend, and the branches among the leaves. A branch that leaves a straight trunk below the leaves stays. Say what it leaves | D-8 | Not run | | Changed in `64c1f4f`: logs spread sideways only inside the crown. Not backed. Logs joined at a corner count as one tree. |
| GTH-28 | A trunk four logs wide | `minecraft:dark_oak` | It fells the four columns one after another, as four trees, and plants a sapling at each foot it has a sapling for. Say whether four saplings grow back as one tree | D-8 | Not run | | Changed in `64c1f4f`, by the same rule. Read from code, not tried. |

### Crops

| ID | Case | Steps | Expected | Req | Result | Build | Note |
|---|---|---|---|---|---|---|---|
| HRV-01 | The command starts it | Stand within 12 blocks of ripe wheat. `/companion gather crops 4` | A chat line says Ranger will harvest 4 ripe plants. It walks to the nearest ripe plant | D-8 | Not run | | Backed by `harvest_crops`. |
| HRV-02 | Only ripe plants | Use a field with ripe and half-grown wheat | It harvests ripe plants only. Half-grown ones are untouched | D-8 | Not run | | Backed by `harvest_crops` and `harvest_stops_no_crop`. |
| HRV-03 | It plants each plot again | Watch a plot after it is harvested | The wheat and seeds fly to it, then a new sprout stands on the plot, with an arm swing and the planting sound | D-8 | Not run | | Backed by `harvest_crops` for the block and the pack. |
| HRV-04 | The field is not trampled | Look at the farmland after 8 plants | Every plot is still farmland | D-8 | Not run | | Backed by `harvest_crops` on flat ground. Known limit: a jump onto farmland can trample it. |
| HRV-05 | Carrots, potatoes and beetroot | A village farm with these, or plant them | Each is harvested when ripe and planted again from what dropped | D-8 | Not run | | Only wheat has been run headless. |
| HRV-06 | It stops | Ask for more plants than are ripe; then try with a full pack; then walk away | Chat lines: no ripe crop within 12 blocks, or the pack has no empty slot, or you are more than 16 blocks away | D-8 | Not run | | Backed by `harvest_stops_no_crop` and `harvest_stops_pack_full`. |
| HRV-07 | A fight comes first | While it harvests, `/companion mob zombie` | It fights, then goes back to the field | D-8 | Not run | | Not backed for crops. |

## Open issues

None yet: nothing has been run.

## Run log

| # | Date | Build | Tester | What was run | Outcome |
|---|---|---|---|---|---|
| 1 | | b73be3a | | Not run yet. Step-by-step, with each case as a task and its sub-steps: [run 1 checklist](manualTest_companionV2_run1.md). | Suggested order: GTH-01 to GTH-05 by hand, GTH-04 and GTH-07 to GTH-09 with an axe and a sapling in the pack, GTH-15 to GTH-20, GTH-22, then HRV-01 to HRV-04 at a village farm. |
