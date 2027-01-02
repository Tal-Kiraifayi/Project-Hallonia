# Manual test plan: protected places

What a person checks of a companion at places that another plugin protects. The design's rule: a companion does only
what its owner may do there (issue [#511](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/511)).

- **Covers:** furnaces, the furnace screen, breaking and planting (trees and crops), picking up what drops,
  beds, and the game's own limits: the spawn's protection and the owner's game mode.
- **Test rig:** `hallonia.jar` and one real protection plugin in `plugins`, a copy of a played world, an unmodded client
  of the same Minecraft version. A furnace in a claim of another player, where you may not build or use anything, and
  one in the open. For PP-06 on: oaks of 4 logs and plots of ripe wheat, as many as the case says, in such a claim and
  in the open, with no other tree or ripe crop within 16 blocks of you. Ranger has an axe, 8 oak saplings and 8 wheat
  seeds. The companion is called "Ranger", the player "Ada". Note the protection plugin and its version.
  For PP-18 on: your own bed in the open or where you may build, no monster within 30 blocks, night, and no bed within
  30 blocks of yours but those the case names. Ranger follows you. Towny refuses beds only with `deny_bed_use` on.
- **Does not cover:** what the [headless checks](../spikes/body-paper/README.md#results) prove with a stand-in plugin.
- **Naming:** `docs/manualTest_<testname>.md`; this one is `protectedPlaces`.

## Where it stands

**Round 3, 2026-12-30: 12 of 23 cases passed (PP-09 on its second try), 1 is inconclusive and 10 were not run.** PP-24
to PP-30 were added on 2026-12-31 and PP-31 on 2027-01-02; they have not been run. No person has played this plan.
Round 3 was played in the rig described below, which differs from the plan's rig.

| Result | Cases |
|---|---|
| Pass | 11 |
| Pass on the retry, after a failed first try | 1 (PP-09) |
| Inconclusive | 1 (PP-13) |
| Not run | 18 (PP-04, PP-05, PP-14, PP-16, and PP-18 to PP-31) |
| **Total** | **31** |

**Round 3.** Played by an AI agent at the screen on the owner's word; no person has played it. Build: `main` at
949ebda8. Paper 26.3 build 273, GriefPrevention 16.18.8 (the one protection plugin), an unmodded 26.3 client on the same
machine, a direct connection, and a player who was no operator in the cases. What the console staged: GriefPrevention's
three world modes set to Survival; the player's game mode set to survival; an administrative claim from one corner to
the other (made with a golden shovel while the player was an operator for that step only, then taken away); the
furnaces, trees, wheat plots and portal; and Ranger's items (an iron axe, saplings and seeds, whose numbers varied from
job to job and were not exactly 8). In PP-15 the console moved the player through a Nether portal and back.

What differs from the test rig above:

- The claim is an administrator's claim, not that of another player; the plugin's refusals read "You don't have an
  administrator's permission to ...". One account played, so PP-04 and PP-05 could not be run.
- The world was an isolated test world with the fixtures made in it, and the report does not say that it was a copy of
  a played world.
- Most oaks were built by hand with console commands; some of those were missed (PP-07, PP-09;
  [known issues](known-issues.md), HAL-CHK-30). PP-07 passed on an oak grown with bone meal.
- No region was set up that lets you break and not place (PP-13), break logs and not leaves (PP-14), or break and not
  pick up (PP-16).
- The beds, PP-18 to PP-23, were not part of this round.
- The plugin spoke to the player during the companion's work. It did not give a line for every allowed action, and no
  record of whose action it counted was found, so whether it counts the companion's actions as the player's is not
  verified.
- Earlier the same day, a first attempt in the same rig was stopped before any case: the body would not stay (the plugin's
  creative rules cancelled the body's spawn event and the companion was treated as one whose area had unloaded;
  HAL-DEF-34). No case of it counts.

The "Result" line of PP-01 to PP-23 below is what round 3 showed.

## Cases

### PP-01 A furnace that is not yours

- **Steps:** Give Ranger 8 oak logs. Stand in the claim, with its furnace the only one near. Type
  `/companion smelt charcoal`.
- **Expected:** Once in the chat: "Ada may not use the furnace here: this place is protected, or you may not build
  here." Nothing is in the furnace that was not there before, and all 8 logs are in the pack. The protection plugin's
  own message may come beside it.
- **Result:** Pass. The furnace was empty before and after, and the 8 logs stayed in the pack. One refusal from the
  protection plugin and one of ours.

### PP-02 No screen opens

- **Steps:** As PP-01, but order it on the request screen: sneak and right-click Ranger, and choose the charcoal offer.
  Watch your screen until the job has ended.
- **Expected:** The request screen closes, and no furnace screen opens at any time. The refusal of PP-01 is told once.
- **Result:** Pass. Done with a real sneak and right-click on Ranger and the 8-log offer. The request screen closed
  and no furnace screen opened. Two refusals from the protection plugin, one of ours; the furnace stayed empty.

### PP-03 A furnace in the open

- **Steps:** With the same plugin installed, order the same at the furnace in the open.
- **Expected:** Ranger smelts as without the plugin, and no refusal is told.
- **Result:** Pass. The furnace in the open burned and made 8 charcoal; 2 saplings and 1 charcoal were used as fuel
  and 7 charcoal were kept. No refusal.

### PP-04 The place is claimed while the job waits

- **Steps:** Order a smelt of 8 logs in the open. Once the logs are in and the furnace burns, type `/companion follow`.
  Let another player claim the place. Type `/companion resume`.
- **Expected:** Ranger takes nothing out and puts nothing in. The refusal is told once, and says what was put in
  before: "Put in before: 8 oak_log" and the fuel.
- **Result:** Not run: one account, and no second player to claim the place.

### PP-05 Allowed again

- **Steps:** After PP-04 let the other player give you the right to use the place. Order the smelt again.
- **Expected:** Ranger works at the furnace again, with no start of the server between.
- **Result:** Not run: one account, and no second player to give the right.

### PP-06 A tree that is not yours

- **Steps:** One oak in the claim. Type `/companion gather wood 4`.
- **Expected:** All 4 logs stand and Ranger's axe is not worn. Once in the chat, in the line that Ranger has stopped:
  "there is no tree they can cut within 16 blocks of you" and "They may not cut 1 of the trees here: this place is
  protected, or you may not build here."
- **Result:** Pass. All 4 logs stood. One refusal from the plugin and one summary naming 1 refused tree and 0 logs.
  The axe's wear read 207 of 250 before and after.

### PP-07 A tree in the open

- **Steps:** With the same plugin installed, one oak in the open. Order the same.
- **Expected:** Ranger fells the oak, picks up 4 logs and plants a sapling, as without the plugin. No refusal is told.
- **Result:** Pass on a grown oak. Four trunk blocks were checked on an oak grown with bone meal: 4 logs picked up,
  the pack 8 to 12, one sapling used and the replant confirmed by a block check. A second oak in the open gave 12 to
  16 and a sapling at its foot. No refusal. Oaks built with console commands were missed several times first
  (HAL-CHK-30).

### PP-08 Some trees yours, some not

- **Steps:** One oak in the claim and one in the open, the one in the claim nearer to Ranger. Type
  `/companion gather wood 4`.
- **Expected:** The oak in the claim stands. The one in the open is felled and replanted. Told once, at the end: "they
  have the logs you asked for", and "They may not cut 1 of the trees here: this place is protected, or you may not
  build here."
- **Result:** Pass. The nearer oak in the claim stood; the one in the open was cut and replanted. One refusal from the
  plugin and one closing line, with 4 logs collected and 1 tree refused.

### PP-09 Three trees refused

- **Steps:** Four oaks in the claim. Type `/companion gather wood 16`.
- **Expected:** Ranger goes to three of them and not to the fourth. All stand. One line: "Ranger has stopped gathering
  wood: they may not cut 3 of the trees here: this place is protected, or you may not build here. They picked up 0
  logs."
- **Result:** Failed on the first try, passed on the retry. Four oaks built by hand in the claim, all 16 logs stood
  throughout. The first order visited two oaks and stopped with "no tree in range", with 0 logs.
  After a move to a second spot with the same trees, the retry had three refusals from the plugin, one line for 3
  refused trees and 0 logs, and no visit to a fourth. All four were within 16 blocks of both spots. No cause is
  claimed.

### PP-10 A crop that is not yours

- **Steps:** One plot of ripe wheat in the claim. Type `/companion gather crops 1`.
- **Expected:** The wheat stands ripe. One line: "Ranger has stopped gathering crops: there is no ripe crop they can
  harvest within 16 blocks of you. They harvested 0 plants. They may not harvest 1 of the crops here: this place is
  protected, or you may not build here."
- **Result:** Pass. The wheat stood ripe. One refusal from the plugin and one summary: 0 harvested, 1 refused.

### PP-11 Some crops yours, some not

- **Steps:** One plot in the claim and two in the open. Type `/companion gather crops 3`.
- **Expected:** The two in the open are harvested and planted again. The one in the claim stands ripe. One line at the
  end, with "They harvested 2 plants." and that they may not harvest 1 of the crops.
- **Result:** Pass. The two plots in the open were harvested and planted again; the one in the claim stood ripe. One
  summary with 2 harvested and 1 refused. The plugin added a line of advice with a help link.

### PP-12 Three crops refused

- **Steps:** Five plots in the claim. Type `/companion gather crops 5`.
- **Expected:** Ranger goes to three of them and no further. All stand ripe. One line: "Ranger has stopped gathering
  crops: they may not harvest 3 of the crops here: this place is protected, or you may not build here. They harvested
  0 plants."
- **Result:** Pass. Five ripe plots checked before and after: all stood. Three refusals from the plugin, one summary
  with 0 harvested, and the server's log shows the stop at three.

### PP-13 Breaking allowed, planting not

- **Steps:** In a region where the plugin lets you break and not place (WorldGuard: `block-break allow`,
  `block-place deny`), one oak. Count the saplings in the pack. Type `/companion gather wood 4`.
- **Expected:** The oak is felled and nothing is planted. The saplings in the pack are as many as before, and those
  picked up under the tree. Told once: "They may not plant 1 of the saplings here: this place is protected, or you may
  not build here."
- **Result:** Inconclusive. No region that lets you break and not place was set up, and no stock was matched before
  and after. A planting was refused once at an oak in the open, which was not expected; planting by hand at that spot
  worked, and an oak grown there was replanted. This shows nothing about a plugin that allows breaking and refuses
  planting.

### PP-14 Leaves refused after the tree

- **Steps:** Where the plugin lets you break logs and not leaves, one oak, and no sapling in the pack. Type
  `/companion gather wood 4`. Skip it if the plugin cannot tell them apart.
- **Expected:** The oak is felled. No line says that a tree may not be cut.
- **Result:** Not run: no separate permission for logs and leaves was set up with this plugin.

### PP-15 You are away

- **Steps:** One oak and one ripe plot in the open. Type `/companion gather wood 4`, and go through a portal to
  another world before Ranger is at the oak. Come back, and do the same with `/companion gather crops 1`.
- **Expected:** Nothing is broken or planted once you have left. If a line comes, it says that you are away or too
  far, and nothing of a protected place.
- **Result:** Pass. A wall slowed the approach. After each order the player was moved into a Nether portal from the
  console and brought back the same way. Both jobs stopped with "owner too far", 0 gathered, and no word of a
  protected place. Block checks showed the 4 logs and the ripe wheat unchanged. Earlier wood orders with an oak
  farther away ended before the transit and do not count.

### PP-16 Items that are not yours to take

- **Steps:** Where the plugin lets you break and not pick up (WorldGuard: `item-pickup deny` and
  `block-break allow` for you in one region), one oak. Type `/companion gather wood 4`. Skip it if the plugin cannot
  tell breaking from picking up.
- **Expected:** The oak is felled. The 4 logs lie where they fell, with the count they dropped with, and none is in
  Ranger's pack. Ranger does not walk to them again and again. With more trees, once three items were refused the line says:
  "Ranger has stopped gathering wood: they may not pick up 3 of the items here: this place is protected, or you may not
  build here." With one oak it ends for another reason, and its line adds "They may not pick up N of the items here:
  this place is protected, or you may not build here." It says that they picked up 0 logs and cut 4 more that they had
  to leave lying. No line says that a tree may not be cut.
- **Result:** Not run: no separate permission for breaking and picking up was set up with this plugin.

### PP-17 Items in the open

- **Steps:** With the same plugin installed, one oak in the open. Order the same.
- **Expected:** Ranger fells the oak, picks up 4 logs and plants a sapling, as without the plugin.
- **Result:** Pass. The oak in the open was felled, 4 logs were picked up, a sapling stood at its foot, and no refusal
  was told.

### PP-18 The only free bed is not yours

- **Steps:** One free bed in the claim, 5 to 10 blocks from yours. Sleep in yours, and stay in bed for a minute (a second
  player who is up keeps the night from passing).
- **Expected:** Ranger walks to the bed once, does not lie in it, comes back and stands guard two blocks from your bed.
  They do not go to that bed again while you lie there. No line of ours comes in the chat; the protection plugin's own
  message may come once.
- **Result:** Not run: this round played PP-01 to PP-17 only, and the report says nothing of beds.

### PP-19 One bed not yours, one free

- **Steps:** A free bed in the claim and one in the open, the one in the claim nearer to Ranger. Sleep in yours.
- **Expected:** Ranger goes to the bed in the claim, does not lie in it, goes on to the one in the open and lies in it.
- **Result:** Not run: this round played PP-01 to PP-17 only, and the report says nothing of beds.

### PP-20 A free bed in the open

- **Steps:** With the same plugin installed, one free bed in the open. Sleep in yours.
- **Expected:** Ranger lies in it, as without the plugin.
- **Result:** Not run: this round played PP-01 to PP-17 only, and the report says nothing of beds.

### PP-21 Allowed on the next night

- **Steps:** After PP-18 let the other player give you the right to use the bed. Get up and sleep again.
- **Expected:** Ranger lies in that bed, with no start of the server between.
- **Result:** Not run: this round played PP-01 to PP-17 only, and the report says nothing of beds.

### PP-22 Your respawn point stays yours

- **Steps:** As PP-20. Get up in the morning, set no other bed, and use `/kill` on yourself in a copy of the world.
- **Expected:** You come back at your own bed, not at Ranger's.
- **Result:** Not run: this round played PP-01 to PP-17 only, and the report says nothing of beds.

### PP-23 The same with EssentialsX

- **Steps:** With EssentialsX, its `update-bed-at-daytime` on, and `essentials.sethome.bed` given to you, do PP-22. Skip
  it if you do not use EssentialsX.
- **Expected:** You come back at your own bed, not at Ranger's. At Ranger's bed is a fault (LIM-27 was mended in
  pull request 516).
- **Result:** Not run: this round played PP-01 to PP-17 only, and the report says nothing of beds.

### PP-24 Round the world's spawn

- **Steps:** No claim is needed. On a server whose spawn protection is on (the game's default is 16 blocks), with
  another player as operator and you as none, in the world where new players appear: one oak, a furnace and a crafting
  table within that distance of the spawn. Give Ranger 8 oak logs, 3 planks and 2 sticks. Type
  `/companion gather wood 4`, then `/companion craft wooden_pickaxe`, then `/companion smelt charcoal` (last, as it
  burns planks first). Then become an operator and do the same in the same order.
- **Expected:** At first all 4 logs stand, nothing is made and the furnace stays as it was. Each job tells you once that
  "this place is protected, or you may not build here", with "may not cut 1 of the trees", "may not use the crafting
  table" and "may not use the furnace". As an operator all three are done.
- **Result:** Not run.

### PP-25 In adventure mode, and as a spectator

- **Steps:** In the open, away from the spawn: one oak and a furnace. Have your game mode set to adventure, nothing in
  your hand. Type `/companion gather wood 4`, then `/companion smelt charcoal` with 8 oak logs in the pack. Once the
  furnace burns, have your game mode set to spectator.
- **Expected:** The oak stands, and the refusal is told once. The furnace is loaded and lit, as in survival. As soon as
  you are a spectator the smelt ends: "may not use the furnace here", with what was put in before.
- **Result:** Not run.

### PP-26 Another plugin's window stays

- **Steps:** With a plugin that opens a window of its own on a right click on a furnace, or a small test plugin that
  does. Order a smelt on the request screen, beside that furnace.
- **Expected:** The plugin's window stays open. No furnace screen takes its place.
- **Result:** Not run.

### PP-27 A door that is not yours

- **Steps:** In the claim, a room with one shut wooden door and no other way in. Order `/companion follow` and stand
  outside the claim, Ranger beside you, nothing in your hands. Get into the room without opening the door (as an
  operator: `/tp`). Wait a minute.
- **Expected:** The door does not move. Once in the chat: "Ranger may not open a door on the way to you: this place is
  protected, or you may not build here. They wait at" and where Ranger stands. The protection plugin's own message may
  come beside it, once and not again and again.
- **Result:** Not run.

### PP-28 Asked again

- **Steps:** After PP-27 let the other player give you the right to use the door, and stay in the room. Watch for five
  minutes. Then PP-27 again from the start, and, once the line has come and the right is given, type
  `/companion come`, go out through the wall as you came in, and wait.
- **Expected:** The first time Ranger comes through the door within about five and a half minutes of the line, and the
  door is shut behind them. The second time they stand beside you at once, and then come out through the door to you
  with no wait of minutes.
- **Result:** Not run.

### PP-29 A claim tool or a sign in your hand

- **Steps:** In the open, with GriefPrevention, a room with one shut wooden door. Leave Ranger outside, following you,
  and hold a golden shovel as you get into the room and shut the door. Wait 20 seconds. Put the shovel away. Do the
  same with a sign in the off hand. Then once more with a stick in your hand, and keep it there.
- **Expected:** While you hold it Ranger stands at the door, no line comes from Ranger or the plugin, no claim is begun
  or changed, and the sign is not placed. As soon as it is put away Ranger opens the door, comes in and shuts it.
  With the stick Ranger does not wait and comes in at once; GriefPrevention may show you a claim.
- **Result:** Not run.

### PP-30 A plugin that opens the door itself

- **Steps:** With BlockLocker: a wooden door locked to you, with its sign. Stand inside, Ranger outside, following you.
- **Expected:** Ranger comes in, the door is shut behind them, and no refusal is told.
- **Result:** Not run.

### PP-31 You are dead while Ranger works

- **Steps:** In the open, one oak and, apart from it, one ripe plot near your bed. Type `/companion gather wood 4`, and
  die before Ranger has cut a log. Stay on the respawn screen for 30 seconds, then respawn. Do the same with
  `/companion gather crops 1`, and with `/companion smelt charcoal` at a furnace, Ranger holding 8 oak logs.
- **Expected:** While you are dead Ranger stands at the log, the plant or the furnace; nothing breaks or goes in, and no
  line comes from Ranger or the protection plugin about the place. Once you are back the job goes on to its end.
- **Result:** Not run.
