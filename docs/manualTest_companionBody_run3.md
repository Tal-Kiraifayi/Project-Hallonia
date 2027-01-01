# Run 3 checklist: companion body

One sitting through the [manual test plan](manualTest_companionBody.md) on build `7e4e5b3`, in the order that needs the fewest changes of game mode, time and difficulty. Every one of the plan's 76 cases is here once. The plan stays the record: results from this sitting are written back into it.

- **Server:** `localhost:25598`, unmodded Minecraft 26.3 client. The companion is "Ranger".
- **Since 2026-12-04** that server runs `main`, redeployed after every merge (read the build with `/version Hallonia`,
  or `HALLONIA|build|` in the server log), in the [standard test world](../spikes/body-paper/test-world/README.md). On
  it, skip TRD-01, TRD-02, EAT-02, EAT-03 and EAT-06: the [V2 run 1 checklist](manualTest_companionV2_run1.md) has what
  replaces them (REQ-01 onward, HUN-20, HUN-22, HUN-32). A result for any other case here is recorded against `5acb658`.
- **Time (estimate):** part 1 about 15 minutes, part 2 about 35, part 3 about 20.
- **Reporting:** say or type the case ID and the result, for example "CMB-03 pass" or "SLP-01 fail, it floats half a block above the bed". Anything not mentioned stays "Not run".
- **Evidence:** `F2` for a screenshot (`F5` third person, `F1` hides the hotbar). `Win`+`Alt`+`R` records, for anything about motion. The server log records fights, meals, sleep and poses by itself.

## What decides the V2 review (Proposed)

| Part | Holds | A fail means |
|---|---|---|
| 1 | The 17 cases that passed before and the 5 fixes | A regression or a fix that did not work. Fix it before V2 is looked at. |
| 2 | Sleep, shield, food and fighting: built since run 2 and never seen by a person | A fault in new V1 work, not a regression. It gets an issue and V2 can still be reviewed. |
| 3 | The rest of the never-run cases | As part 2. |

## Commands used below

| For | Command |
|---|---|
| Game mode | `/gamemode creative`, `/gamemode survival` |
| Night, day | `/time set night`, `/time set day` |
| Monsters off, on | `/difficulty peaceful`, `/difficulty easy` (`/companion mob <type>` switches to easy by itself) |
| Hurt Ranger by a set amount | `/damage @e[type=minecraft:mannequin,limit=1,sort=nearest] 8` |
| Kill Ranger | `/kill @e[type=minecraft:mannequin]` |
| A monster that stands still | `/summon minecraft:zombie ~3 ~ ~ {NoAI:1b}` |
| Clear zombies | `/kill @e[type=minecraft:zombie]` |

The `/damage`, `/kill` and `/summon` lines are vanilla commands and have not been tried against Ranger on this build. If one is refused, say so and use the fallback in the step.

## Part 1: what worked before, and the five fixes

Stay on peaceful, in creative, by day.

**1. Join**

- [ ] **SES-01** One Ranger stands in front of you, facing you.
- [ ] **SES-02** One chat message lists the `/companion` commands.
- [ ] **PCK-01** It is dressed from the start: iron helmet, chestplate, leggings, boots, sword in the right hand, shield on the left arm.
- [ ] **APP-01** The "sunny" skin is complete and aligned.
- [ ] **APP-03** The name plate reads "Ranger" with no "NPC" line under it.
- [ ] **DIF-01** Nothing to do: Claude reads the difficulty line from the server log.

**2. Walk**

- [ ] **MOV-01** Walk 20 blocks and stop. It follows and stops about 3 blocks from you.
- [ ] **MOV-02** `F5`: legs and arms swing while it moves and are still when it stops.
- [ ] **MOV-08** Walk through an open door into a building and out. It follows both ways. Skip if no door is near.

**3. Pack** (right-click Ranger)

- [ ] **PCK-02** A chest screen titled "Ranger's pack": four rows, a worn row, your inventory below.
- [ ] **EAT-01** 8 bread in the storage rows. (`/companion kit` gives bread again only to an operator.)
- [ ] **PCK-04** Move the helmet to your inventory and close. The body has no helmet.
- [ ] **PCK-06** (fix) Reopen. Drop the helmet on the **boots** slot. It moves to the helmet slot and the body wears it.
- [ ] **PCK-05** Take it off again, drop it on the helmet slot, close. The body wears it.
- [ ] **PCK-10** `/give @s iron_helmet`, put it in one of the top four rows. It is carried, not worn.

**4. Trade**

- [ ] **TRD-01** Sneak and right-click Ranger. The trade screen titled "Ranger" offers 1 emerald for 3 bread.

**5. Pose fix**

- [ ] **POS-03** (fix) `/companion pose sneaking`, then walk away. It stands up and follows normally.

**6. Fight fixes** (creative, so the mobs go for Ranger and not you)

- [ ] **CMB-01** `/companion mob zombie`. A message says the difficulty is now easy, and a zombie appears 8 blocks ahead.
- [ ] **CMB-03** (fix) Stand to one side. Ranger walks to the zombie and keeps facing it, not you.
- [ ] **CMB-12** (fix) `/companion mob slime`. When the slime reaches Ranger it takes damage, and it fights the slime.

**7. Death and return fixes**

- [ ] **CMB-10** (fix) Go well away from your bed (from the world's spawn, if you have no bed): it comes back at that place, not beside you. Note the coordinates of your bed (or of the world's spawn), then `/summon minecraft:zombie <x> <y> <z> {NoAI:1b}` there, then `/kill @e[type=minecraft:mannequin]`. Chat says Ranger was killed. Wait 10 seconds: it does **not** come back while the zombie stands within 10 blocks of that place. Then `/kill @e[type=minecraft:zombie]`: Ranger appears at your bed (or the world's spawn) within a second or two, and walks to you. Fallback: take its armour and sword off and let three zombies kill it.
- [ ] **PCK-13** It returned wearing what it wore.
- [ ] **CMB-09** With no monster within 10 blocks of your bed (or the world's spawn), and you away from there, `/kill @e[type=minecraft:mannequin]` again. A new Ranger appears at your bed (or the world's spawn) after about 5 seconds, and walks to you.
- [ ] **CMB-08** Either time: it falls over and fades like a player.
- [ ] **DIF-03** `/difficulty peaceful`. Monsters vanish.
- [ ] **DIF-02** Nothing hostile comes near while you are on peaceful, through the sleep steps below.

## Part 2: new since run 2

**8. Smoothness** (the case that decides how Paper companions walk)

- [ ] **MOV-03** Start a recording. Walk and sprint for a minute with Ranger behind you, `F5` to watch it. Say whether it stutters, slides or snaps back.

**9. Sleep** (peaceful, `/give @s red_bed 2`, `/time set night`)

- [ ] **SLP-01** Place two beds a few blocks apart and sleep in one. Ranger walks all the way to the other and lies in it from beside it, with no jump at the end: head on the pillow, lined up with the bed, on top of the covers. `F5`, then `F2`. Say if it jumps at the end, lies crooked, floats or sinks, and whether its arm moves twice as it lies down.
- [ ] **APP-04** While it is dark: Ranger is lit like any player, with no black or glowing parts.
- [ ] **SLP-03** Leave the bed. It stands up and follows you.
- [ ] **SLP-04** Right-click the bed it used. You can sleep in it.
- [ ] **SLP-02** Break the second bed, `/time set night`, sleep. Ranger walks all the way to the floor right beside your bed, with no jump at the end, and lies there, parallel to it, head level with your pillow. `F2`.
- [ ] **SLP-07** Stay in bed. Morning comes as it does without a companion.
- [ ] **SLP-06** `/time set night`, `/companion hold`, sleep. It stays standing where it is. Then `/companion follow`.
- [ ] **SLP-08** Put your bed in a nook with a wall on both long sides and sleep. It lies where it stands, turned parallel to your bed.
- [ ] **SLP-05** Creative, night, Ranger asleep. Get out of bed, `/companion mob zombie`, get back in. It gets up and fights, and lies down again once the zombie is dead and you are still in bed.

**10. Shield and sword** (creative, `/time set day`)

One zombie usually dies before it lands a hit: the headless check took 3 strikes and no damage. For the blocking cases, run the mob command three times in a row.

- [ ] **POS-04** `/companion pose sneaking`, then `/companion mob zombie`. It stands up to fight.
- [ ] **SHD-01** Watch from the side. While the zombie is after it, the shield is up in front of it, turned to the zombie.
- [ ] **SHD-02** The shield comes down for each sword swing and goes straight back up. Say whether it looks right or twitchy.
- [ ] **CMB-04** Its arm swings and the zombie flashes red.
- [ ] **CMB-02** Watched from start to finish: the zombie walks to Ranger and attacks it, not you.
- [ ] **SHD-05** When the zombie is dead the shield comes down and it follows you.
- [ ] **SHD-03** Three zombies at once. Some hits make the shield sound, with no red flash on Ranger.
- [ ] **SHD-04** With zombies on opposite sides, hits from behind land: red flash.
- [ ] **CMB-05** A hit that lands: red flash and a small knock back.
- [ ] **SHD-07** `/companion mob skeleton`. Arrows from the front stop on the shield, and it closes in and fights.
- [ ] **CMB-06** `/companion hold`, then `/companion mob zombie`. It stays where it is, faces the zombie and strikes when it arrives. Then `/companion follow`.
- [ ] **CMB-07** Start a fight, then fly more than 16 blocks away. It leaves the fight and follows you.
- [ ] **SHD-06** Take the shield out of the off-hand slot and start a fight. No block pose. Put the shield back.
- [ ] **SHD-08** Known gap, optional: `/companion mob vindicator`. Its axe should not knock Ranger's shield aside. Nothing to pass or fail.
- [ ] **CMB-13** `/companion swing`. One arm swing.
- [ ] **CMB-11** `/gamemode survival`, punch it. Knock back and a red flash. Back to creative.

**11. Food** (the cases below set their own difficulty: peaceful refills food)

- [ ] **EAT-02** `/damage @e[type=minecraft:mannequin,limit=1,sort=nearest] 12`. The sword goes away, it holds bread and eats for about a second and a half, then holds the sword again. Say what you see and hear. Fallback: take its shield and sword off and let a zombie hit it.
- [ ] **EAT-03** It eats a second bread, then stops with 2 health still missing. Two bread are gone from the pack.
- [ ] **EAT-07** Bread in the pack. `/difficulty easy`, then `/companion hunger 15` so that it starts a meal (damage alone at full food does not, and peaceful refills food). Walk away while it eats. It follows and finishes the meal.
- [ ] **EAT-04** Bread in the pack. `/difficulty easy`, then `/companion hunger 15` so that it starts a meal, and run `/companion mob zombie` while it eats. It stops eating, takes its sword and fights. That bread is still in the pack.
- [ ] **EAT-06** `/give @s cooked_beef 4`. Swap it for the bread in the pack. Damage it by 8. It eats one beef.
- [ ] **EAT-05** Take all food out, `/difficulty easy`, `/companion hunger 15` (it would eat now if it had food). It does not eat and nothing else goes wrong. Put the bread back.

## Part 3: the rest

**12. Movement and pose**

- [ ] **MOV-04** Circle it while it stands. Head and body turn to keep facing you.
- [ ] **MOV-05** Lead it over a one-block step. It hops up without stopping for long.
- [ ] **MOV-06** Sprint until you are more than 8 blocks ahead. It speeds up.
- [ ] **MOV-07** Fly 30 to 100 blocks away across open, loaded ground. It walks to catch up and is never put beside you. Beyond 128 blocks (on the default settings) it stands where it is.
- [ ] **MOV-09** Lead it across water two blocks deep. It stays afloat and keeps following.
- [ ] **MOV-10** `/companion hold` and walk away: it stays. `/companion follow`: it follows. `/companion come`: it appears beside you.
- [ ] **POS-01** Hold sneak, then let go. It crouches while you sneak and stands when you stop.
- [ ] **POS-02** Standing still: `/companion pose sleeping`, `sneaking`, `swimming`. It takes each pose and keeps its gear on.

**13. Pack and trade**

- [ ] **PCK-03** Take every worn item out and hover the bottom row. Each empty slot shows a pane named for it, for example "Helmet (empty)".
- [ ] **PCK-07** With a worn slot empty, shift-click a matching piece in your own inventory. It goes straight onto the body.
- [ ] **PCK-08** Drop a dirt block on an armour slot. It moves to the storage rows.
- [ ] **PCK-09** Click, shift-click, press a number key and press drop on a slot marker and on the grey fillers. Nothing moves, drops or reaches your inventory.
- [ ] **PCK-11** Put a pickaxe on the main-hand slot and a torch on the off-hand slot. Both show in its hands. Then `/companion kit` (as an operator; anyone else is refused).
- [ ] **PCK-12** Put items in storage, close, reopen. Everything is where you left it.
- [ ] **TRD-02** `/give @s emerald`, make the trade. You lose 1 emerald and gain 3 bread.

**14. Skins**

- [ ] **APP-02** `/companion skin own`, `/companion skin alex`, `/companion skin <a player name>`. The skin changes each time.

**15. Leaving and restarting**

- [ ] **SES-03** Disconnect and rejoin. No old Ranger is left behind, and you get a fresh one.
- [ ] **SES-04** Stay joined and tell Claude "restart the demo". After it is back, join: exactly one Ranger, the new one.
