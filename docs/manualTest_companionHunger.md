# Manual test plan: companion hunger

What a person has to check about a companion's hunger by joining a server with an unmodded Minecraft client. The headless checks prove the numbers on the server. They cannot see what a client draws, how the pack screen behaves under real clicks, or whether the pace feels right in play.

- **Covers:** V2 hunger for one companion on Paper: reading it, what runs it down, eating (ordinary food, rotten flesh, a golden apple), healing from food, starving, and hunger after a return from death.
- **Test rig:** the visual demo in the Paper body spike ([how to run it](../spikes/body-paper/README.md#visual-demo)). The companion is called "Ranger".
- **Does not cover:** NeoForge, the AI side, more than one companion, crafting, gathering, or anything in the [body plan](manualTest_companionBody.md).
- **Kept the same way as the body plan:** IDs are for good, a result names its build, and a fix moves a case to "Fixed, needs retest". The rules and the result words are in [that file](manualTest_companionBody.md#how-to-keep-this-file).

## Where it stands

Written for build `9dfb129`. Since then the hunger code has moved into the shared core and two reviews changed details of it (see [the spike's README](../spikes/body-paper/README.md#adversarial-review)); this plan has not been re-read against those changes. `main` is at `bb5fa51` (2026-12-05), where 134 of 138 headless checks pass. Not yet run by a person. Headless on `9dfb129`: 65 of 69 checks pass, the 4 failures being the known gaps from before. 19 of the checks are new and are about hunger.

| Result | Cases |
|---|---|
| Pass | 0 |
| Not run | 42 |
| **Total** | **42** |

**Three cases in the body plan change with this build.** EAT-02, EAT-03 and EAT-06 expect a meal to give health back straight away ("ate bread, 5.0 health back"). From this build a meal gives food level and saturation, and health comes back afterwards from being well fed. HUN-20, HUN-22 and HUN-32 replace them, and HUN-23 and HUN-40 cover where the health now comes from.

## Setup

1. [Build the plugin](../spikes/body-paper/README.md#how-to-run) from this build and [start the demo server](../spikes/body-paper/README.md#visual-demo).
2. Join from an unmodded Minecraft 26.3 client. Ranger appears in front of you with an iron kit and 8 bread.
3. **Leave peaceful first.** The demo world starts on peaceful, and on peaceful a food level never drops and refills by itself, for a companion as for a player. Run `/difficulty easy`, then `/gamerule spawn_monsters false` so that nothing spawns while you look, and `/time set day`.
4. `/gamemode creative`, so that you can fly ahead of Ranger and nothing hurts you.

A mannequin has no hunger bar. There are three ways to read Ranger's hunger:

| Where | What it shows |
|---|---|
| `/companion hunger` | One chat line: food level, saturation, exhaustion, health, and what hunger is doing to its health |
| The pack screen, bottom-right slot | An item whose count is the food level. Hover for the saturation. |
| Server log | `HALLONIA\|demo\|Ranger\|` lines: `hungrier: food 17 of 20`, `eating bread`, `ate bread: food 20 of 20, saturation 6.0`, `hunger: healing fast from saturation`, `hunger: starving`, `too hungry to sprint`, `returned fed` |

Commands used below:

| For | Command |
|---|---|
| Read hunger | `/companion hunger` |
| Set food level, with saturation 0 | `/companion hunger 15` |
| Set food level and saturation | `/companion hunger 20 5` |
| Put food in its pack | `/companion hunger give rotten_flesh 4` |
| Hurt Ranger by a set amount, past its armour | `/damage @e[type=minecraft:mannequin,limit=1,sort=nearest] 8` |
| Give Ranger the Hunger effect, strong enough to watch | `/effect give @e[type=minecraft:mannequin,limit=1,sort=nearest] minecraft:hunger 10 39` |
| Kill Ranger | `/kill @e[type=minecraft:mannequin]` |
| Take its food away | Open the pack and take the food out |

`/damage`, `/effect`, `/kill` and `/gamerule spawn_monsters` are the game's own commands and have not been tried against Ranger on this build (the game rule's name is read from the 26.1.2 source; tab completion shows the right one). If one is refused, say so; the fallback for `/damage` is to switch to survival and punch it.

"Health" below is in health points: 20 is full, 2 points are one heart.

## Cases

"Req" points at the decision the case supports: `D-11` is decision 11 in [the proposal](v1-companion-proposal.md), "hunger that runs down with movement and actions, as a player's hunger bar does; consumables give their benefits".

### Reading hunger

| ID | Case | Steps | Expected | Req | Result | Build | Note |
|---|---|---|---|---|---|---|---|
| HUN-01 | The command reads it | `/companion hunger` | One chat line, for a fresh Ranger: "Ranger: food 20 of 20, saturation 5.0, exhaustion 0.00 of 4; health 20.0 of 20.0, not healing or starving." | D-11 | Not run | | The headless check `hunger_command` passes on 9dfb129. |
| HUN-02 | The command says when the world is on peaceful | `/difficulty peaceful`, `/companion hunger`, then `/difficulty easy` again | The line ends with a note that on peaceful food never drops and refills by itself | | Not run | | |
| HUN-03 | The gauge in the pack | Open the pack (right-click Ranger) | The bottom-right slot holds a cooked chicken with the count 20, named "Food 20 of 20". Hovering shows "Saturation 5.0". | D-11 | Not run | | Proposed way to show hunger in play. Say whether it reads well. `hunger_gauge` passes for the item itself. |
| HUN-04 | The gauge cannot be taken | Click it, shift-click it, drag over it, press a number key and the drop key over it | It stays where it is. Nothing lands in your inventory or on your cursor. | | Not run | | It is a marker like the empty-slot panes (PCK-04). |
| HUN-05 | The gauge follows the food level | With the pack open or reopened: `/companion hunger 12` | The count is 12 and the name "Food 12 of 20" | | Not run | | Say whether an open screen updates by itself. |
| HUN-06 | Setting hunger | `/companion hunger 6 2.5` | The answer reads food 6, saturation 2.5, and ends "too hungry to sprint". A second chat line says Ranger is too hungry to sprint. | | Not run | | |
| HUN-07 | A wrong word | `/companion hunger 21`, `/companion hunger give stone` | Each answers with the three forms of the command and changes nothing | | Not run | | |
| HUN-08 | Tab completion | Type `/companion hunger ` and press Tab | Offers `give`, `0`, `6`, `17`, `20` | | Not run | | |
| HUN-09 | Numbers that are not numbers | `/companion hunger 5 NaN`, `/companion hunger 5 Infinity`, `/companion hunger abc` | Each is refused with what was wrong ("Food is 0 to 20 and saturation is 0 or more." or "That is not a number.") and the forms line. `/companion hunger` afterwards shows the food and saturation unchanged. | | Not run | | New in `64c1f4f`. Backed by `hunger_command_refuses`. |

### What runs it down

On easy, with `/companion hunger 20` first (saturation 0), so that the food level itself moves. More than four exhaustion costs one food point.

| ID | Case | Steps | Expected | Req | Result | Build | Note |
|---|---|---|---|---|---|---|---|
| HUN-10 | Peaceful refills it | `/difficulty peaceful`, `/companion hunger 10`, wait 6 seconds, `/companion hunger` | Food is back at 20: one point every half second. Switch back to easy afterwards. | D-11 | Not run | | The arithmetic is checked headless (`hunger_arithmetic`). A live body on peaceful is not: the headless world is on normal. |
| HUN-11 | Walking is free | Walk about for a minute with Ranger close behind (never more than 8 blocks), then `/companion hunger` | Food 20, exhaustion 0.00. Walking costs a player nothing either. | D-11 | Not run | | `hunger_walk_is_free` passes. |
| HUN-12 | Sprinting costs | Fly ahead so that Ranger runs after you from more than 8 blocks behind, for 50 blocks or more. `/companion hunger` | Sprinting costs about 0.1 exhaustion for each block. Each time the exhaustion goes above 4 it drops by 4 and the food level by one (about every 40 blocks), so the command shows what is left over, not the total. Log: "hungrier: food 19 of 20". | D-11 | Not run | | `hunger_sprint_drain`: 14.25 blocks cost 1.424, against a player's 1.425. |
| HUN-13 | Too hungry to sprint | Take its food out. `/companion hunger 7`, fly 20 blocks off and watch it come. Then `/companion hunger 6` and do the same. | At 7 it runs. At 6 it only walks, visibly slower, and chat says once that it is too hungry to sprint. | D-11 | Not run | | Needs eyes or a recording. `hunger_sprint_at_seven` and `hunger_no_sprint_when_low` pass: 0.2806 against 0.2159 blocks a tick. |
| HUN-14 | Jumping costs | Lead it over a one-block step ten times, staying within 8 blocks. `/companion hunger` | Exhaustion is up by 0.05 a jump, about 0.5 | | Not run | | `hunger_jump_cost` passes for one jump. |
| HUN-15 | Water costs | Lead it through 20 blocks of water. `/companion hunger` | Exhaustion is up by about 0.01 a block, less the stretches where it bobs out of the water | | Not run | | `hunger_swim_cost` passes. Low value by hand: the numbers are small. |
| HUN-16 | A fight costs | `/companion hunger 20`, `/companion mob zombie`. After the kill, count the "struck" and "took" lines in the log and run `/companion hunger`. | Exhaustion is 0.1 for each strike and 0.1 for each hit it took, plus any running to the zombie | D-11 | Not run | | `hunger_strike_cost` and `hunger_hit_cost` pass. |
| HUN-17 | The Hunger effect | Take its food out. `/companion hunger 20`, then the `/effect` line from Setup. Watch the pack gauge. | The gauge turns into rotten flesh and its count falls by about one a second for 10 seconds, to about 10. Then it is a cooked chicken again and the count stops falling. | D-11 | Not run | | Say whether Ranger shows effect particles. |

### Eating

Ranger decides by itself when to eat (D-7). The rules, all Proposed: unhurt, it eats when it is hungry enough that none of the food is wasted; hurt, it eats as soon as its food level is below 20; a golden apple is kept until it is down to half its health.

| ID | Case | Steps | Expected | Req | Result | Build | Note |
|---|---|---|---|---|---|---|---|
| HUN-20 | Eats when hungry | `/companion hunger 15` | The sword goes away, it holds bread and eats for about a second and a half, then holds the sword again. `/companion hunger`: food 20, saturation 6.0. One bread fewer in the pack. | D-11 | Not run | | Replaces EAT-02. `hunger_eats_bread` passes: the meal took 32 ticks. |
| HUN-21 | Does not waste food | `/companion hunger 16`, wait 10 seconds | It does not eat: bread gives 5 and there is room for 4 | | Not run | | |
| HUN-22 | Eats sooner when hurt | `/companion hunger 17`, wait 5 seconds (no meal), then hurt it by 4 | It starts eating at once. Food 20 afterwards. | D-11 | Not run | | Replaces EAT-03. |
| HUN-23 | A meal gives no health by itself | In HUN-22, run `/companion hunger` the moment it finishes eating, and again 2 seconds later | Health has not jumped at the end of the meal. It climbs afterwards, and the line says "healing fast from saturation". | D-11 | Not run | | The V1 placeholder (5 health per bread) is gone. |
| HUN-24 | What eating looks and sounds like | Watch and listen during any meal | Say what you see and hear: the eating movement, crumbs, the sound. | | Not run | | Same open point as EAT-02: unverified in a client. |
| HUN-25 | Rotten flesh | Take the bread out. `/companion hunger give rotten_flesh 4`, `/companion hunger 4` | It eats all four, one after another, up to food 20. The gauge turns into rotten flesh. Log: "ate rotten_flesh: ...; it now has hunger". | D-11 | Not run | | The game gives the effect 4 times in 5, so one piece may give none. `hunger_rotten_flesh` passes. |
| HUN-26 | Rotten flesh drains it | Straight after HUN-25, leave Ranger standing and run `/companion hunger` every few seconds for 30 seconds | Exhaustion climbs by 0.1 a second while it does nothing, starting again from 0 each time it passes 4 (that takes a saturation point). It stops when the gauge turns back into a cooked chicken, 30 seconds after the last piece. | D-11 | Not run | | `hunger_rotten_flesh`: 0.500 in 100 ticks, a player's rate. |
| HUN-27 | A golden apple is kept while it is well | `/companion hunger give golden_apple 2`, then `/companion hunger 10` with the bread taken out | It does not eat the apples, hungry or not | D-11 | Not run | | Proposed rule. Put the bread back afterwards. |
| HUN-28 | A golden apple when badly hurt | `/companion hunger 20`, then hurt it by 12 | It eats one golden apple at once, although its food level is full, and before any bread. Log: "ate golden_apple: food 20 of 20, saturation 9.6; it now has regeneration and absorption". The second apple stays in the pack. | D-11 | Not run | | `golden_apple_unaided` and `hunger_golden_apple` pass. Say whether Ranger shows effect particles. |
| HUN-29 | The apple heals | After HUN-28, run `/companion hunger` every few seconds | Health climbs from 8 to about 18 in 5 seconds, and to 20 soon after | D-11 | Not run | | Headless: from 8 to 18.2 in 100 ticks. |
| HUN-30 | The apple's absorption takes a hit | Within 2 minutes of HUN-28, hurt it by 3 and run `/companion hunger` | Its health has not dropped, and the log has no "took ... damage" line | D-11 | Not run | | `golden_apple_unaided`: a 6-damage hit took 2 health. A mannequin shows no yellow hearts. |
| HUN-31 | A stew leaves its bowl | Take the bread out. `/companion hunger give mushroom_stew`, `/companion hunger 10`. Open the pack after the meal. | The stew is gone and a bowl is in the pack | | Not run | | `hunger_stew_bowl` passes. |
| HUN-32 | Other food | Take the bread out. `/companion hunger give cooked_beef 2`, `/companion hunger 12` | It eats one: food 20, saturation 12.8 | D-11 | Not run | | Replaces EAT-06. |
| HUN-33 | A fight interrupts a meal | `/companion hunger 10`, and spawn a zombie while it is eating | It stops eating, takes its sword and fights. Log: "stopped eating". The bread is still in the pack. | | Not run | | Same as EAT-04, on the new code. |
| HUN-34 | Eats on the move | `/companion hunger 10`, walk away while it eats | It follows you and finishes the meal | | Not run | | Same as EAT-07. |
| HUN-35 | Nothing to eat | Take all food out, `/companion hunger 10` | It does not eat, and nothing else goes wrong | | Not run | | |
| HUN-36 | The piece being eaten is out of the pack | Exactly 8 bread in the pack and no other food, full health. Trial 1, no click: `/companion hunger 15`, and open the pack while it eats, without clicking. Reset (8 bread again, then `/companion hunger 15`). Trial 2, interrupted: open the pack while it eats, click an empty pack slot with nothing on the cursor, then leave the pack alone and watch the next meal through. | The bread stack shows 7 while one piece is in its hand, and 7 after the meal. A click in the pack stops the meal: the log says "stopped eating" and the piece goes back. The stack may show 8 only for a moment: with the food level still at 15 it starts the next piece at once (read from code). After the one meal that then completes, 7 remain; 6 would mean the interrupted piece was lost. If no later meal is seen and 8 was not seen, record the count as not checked. | | Not run | | New in `64c1f4f`. Backed by the two `hunger_meal_cut_short` checks. That a click in the pack stops a meal is read from code. |

### Healing and starving

With the food taken out of the pack unless a step says otherwise, so that a meal does not get in the way.

| ID | Case | Steps | Expected | Req | Result | Build | Note |
|---|---|---|---|---|---|---|---|
| HUN-40 | Fast healing when full | `/companion hunger 20 5`, hurt it by 10, `/companion hunger` straight away and 2 seconds later | "healing fast from saturation". About 2 health back in the first second and a half, with the saturation falling. | D-11 | Not run | | `hunger_heals_when_fed`: 2.000 health in 30 ticks. |
| HUN-41 | Slow healing at 18 | `/companion hunger 18`, hurt it by 10, watch for 10 seconds | "healing slowly from food". One health after 4 seconds; that costs a food point, so at 17 it reads "not healing or starving" and the health stays. | D-11 | Not run | | Same check. |
| HUN-42 | The whole loop, no commands | Put the bread back. `/companion mob zombie`, and let the fight hurt it. Then leave it alone for a minute. | It eats bread by itself and is back at full health without a command | D-11 | Not run | | The case that says whether the pace feels right. Say how long it took and how much bread it used. |
| HUN-43 | Starving on easy | `/companion hunger 0`, watch `/companion hunger` for a minute | "starving". It loses 1 health every 4 seconds, down to 10, and stops there. Say what a starvation hit looks and sounds like. | D-11 | Not run | | Easy's floor is in `hunger_arithmetic`. |
| HUN-44 | Starving on normal | `/difficulty normal`, hurt it down to about 4, `/companion hunger 0` | It goes down to 1 health and stays alive | D-11 | Not run | | `hunger_starves` passes on normal: 3, 2, 1, 1. |
| HUN-45 | Starving on hard | `/difficulty hard`, hurt it down to about 3, `/companion hunger 0` | It starves to death, and comes back after 5 seconds. Go back to easy afterwards. | D-11 | Not run | | |

### After a return from death

| ID | Case | Steps | Expected | Req | Result | Build | Note |
|---|---|---|---|---|---|---|---|
| HUN-50 | Returns fed | `/companion hunger 3`, then the `/kill` line from Setup. After it returns: `/companion hunger`, and open the pack. | Food 20, saturation 5.0, exhaustion 0.00, as a respawned player. The gauge shows 20. Log: "returned fed". | D-11 | Not run | | `hunger_after_return` passes. |
| HUN-51 | Killed while eating | Put the bread back in the pack. Have the `/kill` line ready in the chat history (up arrow). `/companion hunger 3`, and when it holds a piece of bread in its hand, kill it during the second and a half it is eating | Log: "stopped eating", then "killed". After it returns it has all its bread and holds its sword. | | Not run | | Same check. |

## What the headless checks already prove

Each passes on `9dfb129`. They prove what the server does, not what a client draws.

| Check | Shows |
|---|---|
| `hunger_arithmetic` | 47 rules of the model against a player's numbers, peaceful and the three starvation floors among them |
| `hunger_walk_is_free`, `hunger_sprint_drain`, `hunger_sprint_at_seven`, `hunger_no_sprint_when_low` | Walking is free, sprinting costs 0.1 a block, and there is no sprinting at 6 food or below |
| `hunger_jump_cost`, `hunger_swim_cost`, `hunger_strike_cost`, `hunger_hit_cost` | 0.05 a jump, 0.01 a block in water, 0.1 a strike, and a hit's own cost (0.1 for a cactus, 0 for a fall) |
| `demo_meal`, `hunger_eats_bread`, `hunger_stew_bowl` | When it eats, what a meal gives, and that a bowl is kept |
| `golden_apple_unaided`, `hunger_golden_apple` | The game gives a mannequin a golden apple's effects by itself; the companion eats one when badly hurt |
| `hunger_rotten_flesh` | The game gives the Hunger effect, and it drains 0.005 a tick |
| `hunger_heals_when_fed`, `hunger_starves` | Both healing paces, and starvation on normal |
| `hunger_after_return` | Hunger after dying, and a meal cut short by death |
| `hunger_gauge`, `hunger_command` | The pack gauge item and the command's answers |
| `hunger_command_refuses`, `hunger_meal_cut_short_midway`, `hunger_meal_cut_short_at_end` | Added in `64c1f4f`: NaN and Infinity are refused; a piece being eaten is out of the pack, and is eaten whole or put back whole |

## Open issues

None yet.

## Run log

| # | Date | Build | Tester | What was run | Outcome |
|---|---|---|---|---|---|
| 1 | | 9dfb129 | | Not run yet. Step-by-step, with each case as a task and its sub-steps: [run 1 checklist](manualTest_companionV2_run1.md). | Suggested order: Setup, HUN-01 to HUN-08, then the eating cases HUN-20 to HUN-32 (they are what the owner asked to see), then HUN-40 to HUN-51, then what runs it down. |
