# Manual test plan: protected places

What a person checks of a companion at places that another plugin protects. The design's rule: a companion does only
what its owner may do there (issue [#511](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/511)).

- **Covers:** furnaces, and the furnace screen. Breaking, planting and picking up come with the later parts of #511.
- **Test rig:** `hallonia.jar` and one real protection plugin in `plugins`, a copy of a played world, an unmodded client
  of the same Minecraft version. A furnace in a claim of another player, where you may not build or use anything, and
  one in the open. The companion is called "Ranger", the player "Ada". Note the protection plugin and its version.
- **Does not cover:** what the [headless checks](../spikes/body-paper/README.md#results) prove with a stand-in plugin.
- **Naming:** `docs/manualTest_<testname>.md`; this one is `protectedPlaces`.

## Where it stands

| Result | Cases |
|---|---|
| Not run | 5 |
| **Total** | **5** |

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
