# 14. Other plugins are asked in the owner's name

- **Status:** Proposed. It follows two answers of the owner, 2026-12-29: plugins are asked with the owner's rights;
  after three refusals in one job the companion stops the job and says so. Beds are built on the owner's go-ahead as
  the PO passed it on; it is not quoted here.
- **Standard:** Bukkit's cancellable events, which protection plugins listen to; the public API only; fail-safe
  defaults (Saltzer and Schroeder); a marked event class (mcMMO's practice).
- **Disposition:** Adopt the events, the default and the marking. Deviate from the public API for the constructors,
  and from the event the game raises for a change by something that is not a player (`EntityChangeBlockEvent`).
- **Issue:** [#511](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/511), the design's steps 1 to 5, and beds.

Labels: **Fact** is read in code or documentation. **Tested** is seen in a run. **Hypothesis** is not.

## Context

A companion used furnaces without asking anyone, and broke and planted blocks after asking in its own name. That
protects almost nothing: GriefPrevention and Towny do not judge a mannequin's change of a block, and WorldGuard judges
it by where the body stands (Fact, their code). They do judge the events of a player.

## Decision (Proposed)

A companion uses, breaks and plants only what its owner may, and sleeps only in a bed its owner may use. One unit behind
the `Owner` port asks: `ProtectedPlaces`, answered on the server by `AskedPlaces`.

| Question | Event, with the owner as its player | A no |
|---|---|---|
| May they use this furnace? | `PlayerInteractEvent`, a right click with nothing in the hand | the block's use denied |
| May they use this bed? | the same right click, on the bed's head block | the block's use denied |
| May they break this block? | `CompanionBreaksBlockEvent`, a class of ours under `BlockBreakEvent` | cancelled; drops switched off is a yes without drops |
| May they plant here? | `BlockPlaceEvent`, with the plant standing there for the question | cancelled, or `canBuild()` false |
| May they take this item off the ground? | `EntityPickupItemEvent`, the owner as its entity, never the companion | cancelled; the item stays where it lies |

- **No answer is a no.** An owner who is offline or in another world cannot be asked. They read a sentence of its own.
  That is looked at again after the question: a listener may have moved them, and a later one judged the wrong place.
- **What the game itself refuses the owner is a no before any question.** The game refuses a player round the world's
  spawn, and by their game mode, before it raises an event, so no plugin hears of it and none is asked here either. See
  [The game's own limits](#the-games-own-limits).
- **After the question everything is looked at again.** Other plugins' listeners run inside it: if the job was paused,
  or the block changed, the answer is not used. A no is heard first, whatever became of the block. A block that a
  listener allows and changes twice is left, and the owner reads why.
- **The seed is out of the pack while the question is asked.** It goes back on a no; if it cannot, it falls on the spot.
  If a listener broke the plant that stands there for the question, or grew it, the seed is spent. The
  other way, to look at the spot and take a seed after a yes, was left: a listener can empty the pack in between, and
  then the plant, or what it dropped, is had for nothing. The price: a listener that sets the spot to air itself costs
  one seed each time, whether it cancels as well or not; with a cancel that is three in a job at most.
- **A log counts once.** A plugin may switch a log's drops off and drop it itself. Only a log of which nothing came is
  told as one that dropped nothing.
- **Three refusals in one job end it.** A refused tree, plot or planting is one refusal, a refused leaf at a tree it
  has cut is none; they are counted together, also over a time set aside. The owner reads of refusals once, in the
  line that says the job has stopped.
- Nothing is raised in the companion's own name for a block any more.
- **An item is asked about before it is taken,** on a gather or harvest job, once it is one to take (free, its delay
  run out, in reach, room in the pack) and before anything is moved. A no is remembered for the job and the item
  entity, as the pickup looks every tick: a refused item is asked about once, stays where it lies, is not counted as
  picked up, is not walked to, does not stand for a log lying without room, and counts once toward the three refusals
  that end the job.
- **A yes is never remembered.** It holds for that tick, for the item where it lay and as it was. One that a listener
  allowed and moved, changed or reserved is not taken then, and is asked about again if it can be taken later. Without
  such a listener no item is asked about twice after a yes: some of it is taken at once, and what still lies there
  found no room, which is looked at before the question. A listener that allows and moves or changes an item at every
  question is asked on every tick while the item is in reach: not supported.
- **Everything is looked at again after the question:** the body valid and not dead, the job not paused or set aside
  by a listener, and all that made the item one to take, its reach, owner, thrower and delay among them. If not,
  nothing is taken, and the item lies where it is. The next item of the same tick is looked at in the same way before
  it is asked about. The tick ends, the job's own step too, when the body or the job is gone. After the limit the answer
  is none, and nothing is remembered.
- **Items the owner threw are asked about too,** as a player's own pickup of them is by the same event.
- An owner who cannot be asked is a no for that moment, not a refusal: it is not remembered for the item and does not
  count toward the three. The job ends with a sentence of its own (below).

### Beds

- **The right click, and only that.** It is what protection plugins judge when a player uses a bed (Fact, their code at
  the versions read): WorldGuard with its `interact` and `sleep` flags, for the foot of the bed too; GriefPrevention
  with its rule for switches, on by default; Towny with `deny_bed_use`, off by default.
- **`PlayerBedEnterEvent` is never raised.** It says that the owner goes to bed: a plugin may count them as asleep or
  act on their respawn point. WorldGuard listens to it, with the same rule as for the click, so nothing is missed there;
  in the player listeners read of the other two it is not heard (Fact). Nothing we call sets a respawn point, puts the
  owner to sleep or counts toward skipping the night.
- **Asked beside the bed, right before lying down.** That is one question each time the companion gets to a bed. Asked
  before the walk it would take two, as a yes is not kept and the place can be claimed on the way. A bed that is out of
  reach, taken, or near a monster is never asked about. The price is a walk to a bed that is then refused.
- **A no is remembered until the owner gets up,** by the bed's place. The bed is left out as one with no way to it is:
  the next bed follows, four in a round, or the guard post, and the looks from the guard post pass it by. So it is asked
  about once in a night. Reading (ours): "remembered for that night's round" is taken as until the owner gets up. If it
  were forgotten with the round of four beds, as a bed that is taken is, it would be walked to and asked about again at
  every look, each 10 seconds.
- **The night is the owner's, not the companion's.** What is remembered of it goes when the owner is up, and is looked at
  on every tick, also while the companion stands still. An order to hold ends the trip to a bed and nothing more: with
  the owner still in bed, a refused bed stays refused when the companion follows again.
- **A yes holds for that moment.** After a fight, or once moved out of the bed, the companion asks again.
- **After the question all is looked at again:** the body valid, not dead and where it stood, the companion still
  following and its owner still in bed, the sleep not ended, the bed there, empty and facing the same way, no monster
  near. If not, it does not lie down. A bed that changed is left for the round, as one taken on the way. The rule is
  `BedVerdict`, in the core.
- **The same is looked at after each move onto a bed or back,** as other plugins' listeners run inside a move too. If one
  paused, removed or killed the companion or had it told to hold, no bed is marked or closed, and the body stays where
  the move left it. This was missing before beds were asked about.
- **An owner who cannot be asked** is a no for the round, and no refusal.
- **Nothing new is told to the owner.** Going to bed and standing guard are lines of the server's log only.

### The game's own limits

The owner's yes, 2026-12-31, to "companions follow the same limits as players near spawn and in adventure mode, and a
chest screen that only looks like a real chest (from another plugin) isn't treated as one". The refusal is the sentence
of any protected place. `GameLimits` reads the server; the rules are `SpawnProtection` and `BuildMode`, in the core.

| Limit | The game's rule (Fact, its code, 26.3) | What the companion does |
|---|---|---|
| Spawn protection | `DedicatedServer#isUnderSpawnProtection`: the respawn world, an operator on the list, the player none, and the greater of the two distances from the spawn at most the radius, whatever the height | uses, breaks and plants nothing there |
| Adventure mode | breaking by the `can_break` of the item in the main hand, placing by the `can_place_on` of the item placed, for the block it is set on; using as ever | the same, with the owner's main hand for breaking and the seed itself for planting |
| Spectator | nothing is used, moved, broken, placed or picked up | nothing of these |

- **With public API.** The game takes the middle of the world border for the spawn while the spawn lies outside it, and
  so do we. The API shows only the blocks of a `can_break` or `can_place_on`: a rule that has a condition besides, on a
  block's state or data, is taken as a no.
- **A crafting table** is asked about for these limits alone: no plugin is asked about one, as before. An owner who
  cannot be asked, offline or in another world, stops no crafting, as before.
- **At the moment of the act.** A yes to a furnace is kept while the companion stays; it ends when the owner becomes a
  spectator.
- **The furnace screen** opens after the question only if the owner still has the same inventory open, compared itself
  and not by its kind and size. Not covered: a screen that another plugin opens before the question is asked.
- Not asked: the world border, outside which the game refuses a player too.
- Tested (GitHub server run 165 at 5235cda0, 2026-12-31): `SpawnProtectionChecks` and six more checks passed in
  five of five passes, and each fails on a planted fault. Nobody has played it.

### Doors and fence gates

The owner's yes, 2026-12-31: "companions open doors and fence gates on their way to you and close them again." and "Iron
doors and trapdoors stay shut." Design: [doors and gates](../doors-and-gates-design.md), D6.

- **The right click, on the lower half,** by `ProtectedPlaces.mayUse`, as for a furnace: with it come the spawn's
  protection and the owner's game mode. Closing asks nobody, as the server asks nobody when a villager closes a door.
- **A no that is a yes.** BlockLocker cancels the click of a player who may use the door, and opens it itself (Fact, its
  code). So the door is looked at again after the question: one that stands open is gone through, and closed behind.
- **A no is remembered for five minutes,** by the companion and the door's place, as a plugin may write to the owner at
  each question. "/companion come makes it ask at once." (the owner, 2026-12-31)
- **Nothing is asked while the owner holds a golden shovel or a sign,** in either hand: GriefPrevention takes a click
  with the shovel for a claim, and BlockLocker puts the sign up (Fact, their code). The companion waits at the door
  until it is put away. Everyday items do not make it wait. Limits: GriefPrevention takes a click with a stick for a
  question about a claim; for an owner with the right to use WorldEdit, that plugin sets a selection point with a wooden
  axe or may carry them through a wall with a compass, and cancels the click, which reads as a no (Fact, its code). Not
  known: another item set as the claim tool.
- **An owner who cannot be asked,** offline, in another world or a spectator, is no refusal: the door stays shut and the
  companion waits.
- Tested, GitHub server run 166 at c7d18158, 2026-12-31 (`DoorChecks`): five of five
  passes, and each of the 13 checks fails on a planted fault. Nobody has played it.

## Consequences

- Job, skill and logging plugins take the companion's blocks for the owner's: they may pay, give experience or log the
  owner's name. They can tell a break by its class (Fact for Jobs Reborn, mcMMO and CoreProtect, their code). A
  planting has no class of its own.
- An anti-cheat, or a plugin that fells a whole tree for one break, may react to a break far from the owner
  (Hypothesis).
- A plugin that listened for the companion's `EntityChangeBlockEvent` no longer hears it.
- The constructors of the four events are marked internal by Paper and can change with a version. One unit holds
  them. To be looked at with each new game version.
- A door is a new place where a plugin may write to the owner, or count the click as theirs, though they are not at it.
- Not covered: pressure plates a companion steps on. They are pressed in the body's name, and nobody is asked.
- **A plugin that acts on a right click on a bed acts for the owner. Hallonia cancels the owner's synchronous Paper
  spawn change during the bed question.** EssentialsX
  moves the clicker's respawn point to the clicked bed, if its `update-bed-at-daytime` is on (the default) and the
  player has `essentials.sethome.bed` (not given by default), at any time of day and unless an earlier listener has
  cancelled the click (Fact, its code at 9e34175d). That is now prevented on Paper: while the question about a bed is
  open, `RespawnPointKept` cancels every `PlayerSetSpawnEvent` for the owner (by unique id) at priority HIGHEST, and
  takes its listener off when the question ends or throws. Other players' events, and the owner's own before and
  after, are not touched. A cancelled event makes Paper's `ServerPlayer#setRespawnPosition` return before it changes
  or says anything (Fact for the server's code, 26.3). Not covered: a plugin that sets the point a tick later, or that
  keeps a home of its own or counts the click; Paper raises `PlayerSpawnChangeEvent` first, which it could note. Not run
  beside EssentialsX: Hypothesis. See LIM-27 in the [known issues](../known-issues.md), mended in pull request 516.
- A protection plugin that refuses a bed may tell the owner so, as they lie in their own bed: once for each refused bed
  and companion.
- Limits for beds: a claim made while the companion sleeps does not wake it. A companion that gets a new body in the
  night knows nothing of the refusals before, and asks again. Two companions of one owner each ask. A listener that
  allows a bed and changes it, or moves the companion, at every question is asked again at each look. A job begun, or
  a standstill, inside the question is seen on the next tick, by when the companion may lie in the bed.
- A companion's home and its return after a death are not asked about: they lie in no bed and mark none. They do read
  the block of the owner's own respawn bed, to find the place beside it and to call it "your bed"; that is unchanged.
- The twenty-three checks of beds are Tested (GitHub server run 153 on af0e991b, 2026-12-30: 793 of 797 in five of
  five passes, the other 4 known gaps; NeoForge 82 in five of five; reload 3 in four of four).
- **Three refused items end the job,** as three refused trees or plots do (owner's button answer, 2026-12-30). An item
  is one refusal for each item entity; the deed is "pick up" "items" in the same count, so the owner reads "Ranger has
  stopped gathering wood: they may not pick up 3 of the items here: this place is protected, or you may not build
  here." After the third no item is asked about; they stay. The job ends before the
  first log of another tree, or another plot, is cut, also while the companion walks there. A tree it has cut from is
  finished and a harvested plot planted again first, unless the pack is full first, which ends the job as it always did:
  it is only a refused block that stops asking for blocks. After the third refused item it also does not trim leaves
  for a sapling, wait for one, or walk to a lying item; a sapling already in the pack is still planted.
  An owner who cannot be asked about an item is not a refusal and is not remembered as one: the job
  ends at the same place with "they may not pick up items here while you are away: what you may do here can only be
  asked while you are in this world".
- A plugin that listens for `EntityPickupItemEvent` hears the owner's name for items the companion takes, and a job or
  skill plugin may count them (Hypothesis).
- Headless checks of steps 1 to 3 and 5 are Tested (GitHub server run 146 on 6d13a898, 2026-12-30: 750 of 754 in five
  of five passes, the other 4 known gaps; NeoForge 82 in five of five; reload 3 in four of four). Those of step 4
  (pickup) are Tested too (run 150 on b6c9aca3, 2026-12-30: 770 of 774 in five of five, the same 4 gaps). Nothing has
  been run beside a real protection plugin: Hypothesis.

## Alternatives

- **The companion's name, as before.** Two of the three plugins read ignore it.
- **Both names.** WorldGuard would refuse a companion that stands outside its owner's region.
- **`Player#breakBlock`.** It asks, but breaks with the item in the owner's hand and wears it.
- **Each plugin's own interface.** No side effects, but one adapter for each plugin, and only those are asked.
