# Manual test plan: protected places

What a person checks of a companion at places that another plugin protects. The design's rule: a companion does only
what its owner may do there (issue [#511](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/511)).

- **Covers:** furnaces, the furnace screen, breaking and planting (trees and crops), picking up what drops,
  and beds.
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

| Result | Cases |
|---|---|
| Not run | 23 |
| **Total** | **23** |

## Cases

### PP-01 A furnace that is not yours

- **Steps:** Give Ranger 8 oak logs. Stand in the claim, with its furnace the only one near. Type
  `/companion smelt charcoal`.
- **Expected:** Once in the chat: "Ada may not use the furnace here: this place is protected, or you may not build
  here." Nothing is in the furnace that was not there before, and all 8 logs are in the pack. The protection plugin's
  own message may come beside it.
- **Result:** Not run

### PP-02 No screen opens

- **Steps:** As PP-01, but order it on the request screen: sneak and right-click Ranger, and choose the charcoal offer.
  Watch your screen until the job has ended.
- **Expected:** The request screen closes, and no furnace screen opens at any time. The refusal of PP-01 is told once.
- **Result:** Not run

### PP-03 A furnace in the open

- **Steps:** With the same plugin installed, order the same at the furnace in the open.
- **Expected:** Ranger smelts as without the plugin, and no refusal is told.
- **Result:** Not run

### PP-04 The place is claimed while the job waits

- **Steps:** Order a smelt of 8 logs in the open. Once the logs are in and the furnace burns, type `/companion follow`.
  Let another player claim the place. Type `/companion resume`.
- **Expected:** Ranger takes nothing out and puts nothing in. The refusal is told once, and says what was put in
  before: "Put in before: 8 oak_log" and the fuel.
- **Result:** Not run

### PP-05 Allowed again

- **Steps:** After PP-04 let the other player give you the right to use the place. Order the smelt again.
- **Expected:** Ranger works at the furnace again, with no start of the server between.
- **Result:** Not run

### PP-06 A tree that is not yours

- **Steps:** One oak in the claim. Type `/companion gather wood 4`.
- **Expected:** All 4 logs stand and Ranger's axe is not worn. Once in the chat, in the line that Ranger has stopped:
  "there is no tree they can cut within 16 blocks of you" and "They may not cut 1 of the trees here: this place is
  protected, or you may not build here."
- **Result:** Not run

### PP-07 A tree in the open

- **Steps:** With the same plugin installed, one oak in the open. Order the same.
- **Expected:** Ranger fells the oak, picks up 4 logs and plants a sapling, as without the plugin. No refusal is told.
- **Result:** Not run

### PP-08 Some trees yours, some not

- **Steps:** One oak in the claim and one in the open, the one in the claim nearer to Ranger. Type
  `/companion gather wood 4`.
- **Expected:** The oak in the claim stands. The one in the open is felled and replanted. Told once, at the end: "they
  have the logs you asked for", and "They may not cut 1 of the trees here: this place is protected, or you may not
  build here."
- **Result:** Not run

### PP-09 Three trees refused

- **Steps:** Four oaks in the claim. Type `/companion gather wood 16`.
- **Expected:** Ranger goes to three of them and not to the fourth. All stand. One line: "Ranger has stopped gathering
  wood: they may not cut 3 of the trees here: this place is protected, or you may not build here. They picked up 0
  logs."
- **Result:** Not run

### PP-10 A crop that is not yours

- **Steps:** One plot of ripe wheat in the claim. Type `/companion gather crops 1`.
- **Expected:** The wheat stands ripe. One line: "Ranger has stopped gathering crops: there is no ripe crop they can
  harvest within 16 blocks of you. They harvested 0 plants. They may not harvest 1 of the crops here: this place is
  protected, or you may not build here."
- **Result:** Not run

### PP-11 Some crops yours, some not

- **Steps:** One plot in the claim and two in the open. Type `/companion gather crops 3`.
- **Expected:** The two in the open are harvested and planted again. The one in the claim stands ripe. One line at the
  end, with "They harvested 2 plants." and that they may not harvest 1 of the crops.
- **Result:** Not run

### PP-12 Three crops refused

- **Steps:** Five plots in the claim. Type `/companion gather crops 5`.
- **Expected:** Ranger goes to three of them and no further. All stand ripe. One line: "Ranger has stopped gathering
  crops: they may not harvest 3 of the crops here: this place is protected, or you may not build here. They harvested
  0 plants."
- **Result:** Not run

### PP-13 Breaking allowed, planting not

- **Steps:** In a region where the plugin lets you break and not place (WorldGuard: `block-break allow`,
  `block-place deny`), one oak. Count the saplings in the pack. Type `/companion gather wood 4`.
- **Expected:** The oak is felled and nothing is planted. The saplings in the pack are as many as before, and those
  picked up under the tree. Told once: "They may not plant 1 of the saplings here: this place is protected, or you may
  not build here."
- **Result:** Not run

### PP-14 Leaves refused after the tree

- **Steps:** Where the plugin lets you break logs and not leaves, one oak, and no sapling in the pack. Type
  `/companion gather wood 4`. Skip it if the plugin cannot tell them apart.
- **Expected:** The oak is felled. No line says that a tree may not be cut.
- **Result:** Not run

### PP-15 You are away

- **Steps:** One oak and one ripe plot in the open. Type `/companion gather wood 4`, and go through a portal to
  another world before Ranger is at the oak. Come back, and do the same with `/companion gather crops 1`.
- **Expected:** Nothing is broken or planted once you have left. If a line comes, it says that you are away or too
  far, and nothing of a protected place.
- **Result:** Not run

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
- **Result:** Not run

### PP-17 Items in the open

- **Steps:** With the same plugin installed, one oak in the open. Order the same.
- **Expected:** Ranger fells the oak, picks up 4 logs and plants a sapling, as without the plugin.
- **Result:** Not run

### PP-18 The only free bed is not yours

- **Steps:** One free bed in the claim, 5 to 10 blocks from yours. Sleep in yours, and stay in bed for a minute (a second
  player who is up keeps the night from passing).
- **Expected:** Ranger walks to the bed once, does not lie in it, comes back and stands guard two blocks from your bed.
  They do not go to that bed again while you lie there. No line of ours comes in the chat; the protection plugin's own
  message may come once.
- **Result:** Not run

### PP-19 One bed not yours, one free

- **Steps:** A free bed in the claim and one in the open, the one in the claim nearer to Ranger. Sleep in yours.
- **Expected:** Ranger goes to the bed in the claim, does not lie in it, goes on to the one in the open and lies in it.
- **Result:** Not run

### PP-20 A free bed in the open

- **Steps:** With the same plugin installed, one free bed in the open. Sleep in yours.
- **Expected:** Ranger lies in it, as without the plugin.
- **Result:** Not run

### PP-21 Allowed on the next night

- **Steps:** After PP-18 let the other player give you the right to use the bed. Get up and sleep again.
- **Expected:** Ranger lies in that bed, with no start of the server between.
- **Result:** Not run

### PP-22 Your respawn point stays yours

- **Steps:** As PP-20. Get up in the morning, set no other bed, and use `/kill` on yourself in a copy of the world.
- **Expected:** You come back at your own bed, not at Ranger's.
- **Result:** Not run

### PP-23 The same with EssentialsX

- **Steps:** With EssentialsX, its `update-bed-at-daytime` on, and `essentials.sethome.bed` given to you, do PP-22. Skip
  it if you do not use EssentialsX.
- **Expected:** You come back at your own bed, not at Ranger's. At Ranger's bed is a fault (LIM-27 was mended in
  pull request 516).
- **Result:** Not run
