# Architecture of the companion

Describes main at 194f121. Section 5 lists what open pull requests 7 and 10 add.

## Purpose

This page shows how the companion is built today. It gives the modules, the class hierarchies and the links between classes, one feature area at a time. A new contributor can find the classes behind a feature, see how they fit together and open the code.

It is a description. It does not judge the design. It covers the spikes only: the Paper plugin (`spikes/body-paper`) and the NeoForge mod (`spikes/body-neoforge`). Nothing here is the finished product.

Status labels used by the project: Confirmed, Proposed, Verified, Tested, Open, Hypothesis. Section 5 is Proposed until the pull requests are merged. Everything else describes code that is on main.

Related reading: [README](../README.md), [Paper spike README](../spikes/body-paper/README.md), [V1 companion proposal](v1-companion-proposal.md), [decision 0001](decisions/0001-core-module-now-port-types-later.md), [decision 0002](decisions/0002-check-harness-copied-in-both-spikes.md).

### How to read the diagrams

Every arrow is backed by a line in a source file. Each diagram has one sentence under it that says what to notice.

| Arrow | Means |
|---|---|
| `A <\|-- B` | B extends A |
| `A <\|.. B` | B implements A |
| `A *-- B` | A creates B and holds it in a field |
| `A o-- B` | A holds B (or a collection of B) in a field |
| `A --> B` | A holds a reference to B that it was given |
| `A ..> B` | A calls B or creates a B (dependency) |

Method lists are short on purpose. They show the key methods, not all of them.

## 1. Module map

```mermaid
flowchart LR
    paperapi["Paper API (compileOnly)"]
    neoapi["NeoForge and Minecraft (ModDevGradle)"]
    core["core: rules with no game class"]
    paper["paper main: adapter and demo"]
    headless["paper headless: checks and plugin entry point"]
    neo["NeoForge spike: mod and checks"]
    paperapi --> paper
    core -->|"implementation project core"| paper
    paper -->|"compiled against main output"| headless
    core -.->|"seen through main compile classpath"| headless
    neoapi --> neo
```

The NeoForge spike has no arrow to core: it does not use it. The Paper jar holds all three Paper layers (`jar` takes `headless` and `core` output).

| Module | Gradle project | Source folder | Package | Classes on main |
|---|---|---|---|---|
| core | `:core` of `spikes/body-paper` | [core/src/main](../spikes/body-paper/core/src/main/java/dev/hallonia/spike/core) | `dev.hallonia.spike.core` | 16 |
| paper main | `spikes/body-paper` | [src/main](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper) | `dev.hallonia.spike.paper` | 64 |
| paper headless | same project, source set `headless` | [src/headless](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper) | `dev.hallonia.spike.paper` | 18 |
| NeoForge spike | `spikes/body-neoforge` | [src/main](../spikes/body-neoforge/src/main/java/dev/hallonia/spike) | `dev.hallonia.spike` | 5 |

Build files: [paper](../spikes/body-paper/build.gradle.kts), [core](../spikes/body-paper/core/build.gradle.kts), [NeoForge](../spikes/body-neoforge/build.gradle.kts).

**Core holds no game classes.** Decision 0001 moved the rules that need no game into their own Gradle project. It is compiled with nothing on its classpath, so a Bukkit, Paper or Minecraft class in it fails the build. Its tests are plain unit tests under `core/src/test`. The port types (`Owner`, `Worker`, `Errand`) stay in the paper adapter for now and still use Paper types. That is the dispensation in decision 0001, with its revisit trigger.

The three Paper layers each compile against the ones before them. Production code cannot reach the checks.

## 2. Feature areas

Class names are the names in the code. All paper classes are package-private except `SpikePlugin`.

### 2.1 Companion body, owner and roster

`DemoCompanion` is the companion. It holds the parts (pack, hunger, fight, errand and so on) and runs one `tick()` per game tick. It knows its owner only as an `Owner`, so the checks can run it with a stand-in. `CompanionBody` makes the mannequin. `Companions` tags the body so the rules can tell it from other mannequins. `DemoMode` gives each joining player one companion and is the `CompanionRoster` the command and the screens ask.

`tick()` runs in this order, highest priority first: waiting to return while dead, damage taken and hunger, then a fight if something is after it or its owner and the owner is within the leash (`WorkArea.LEASH`; beyond it `attacker` is null and the companion does not fight), otherwise sleep, the errand or following, and a meal. The pose comes last.

```mermaid
classDiagram
    class Owner {
        <<interface>>
        +location() Location
        +isSleeping() boolean
        +tell(String) void
    }
    class PlayerOwner {
        <<record>>
    }
    class CompanionRoster {
        <<interface>>
        +of(UUID) DemoCompanion
        +all() Collection
    }
    class DemoMode {
        +start() void
        +tick() void
        +onJoin(PlayerJoinEvent) void
    }
    class DemoCompanion {
        +NAME String
        +tick() void
        +order(Order) void
        +start(Errand) void
    }
    class CompanionBody {
        +spawn(Location, ResolvableProfile) Mannequin
        +besideOwner(Owner) Location
    }
    class Companions {
        +mark(Entity) void
        +isCompanion(Entity) boolean
    }
    class Skins
    class TickGuard {
        +tick(K, Runnable) void
        +forget(K) void
    }
    PlayerOwner ..|> Owner
    DemoMode ..|> CompanionRoster
    DemoMode o-- DemoCompanion
    DemoMode *-- TickGuard
    DemoMode ..> PlayerOwner
    CompanionRoster ..> DemoCompanion
    DemoCompanion --> Owner
    DemoCompanion ..> CompanionBody
    DemoCompanion ..> Skins
    CompanionBody ..> Companions
    CompanionBody ..> Owner
```

Notice that `DemoCompanion` depends on the `Owner` interface and never on `PlayerOwner`: only `DemoMode` creates the player-backed owner.

Code: [DemoCompanion](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/DemoCompanion.java), [DemoMode](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/DemoMode.java), [CompanionBody](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/CompanionBody.java), [Companions](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/Companions.java), [Owner](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/Owner.java), [PlayerOwner](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/PlayerOwner.java), [CompanionRoster](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/CompanionRoster.java), [Skins](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/Skins.java), [TickGuard](../spikes/body-paper/core/src/main/java/dev/hallonia/spike/core/TickGuard.java).

### 2.2 Errands and the worker

An errand is work the companion does on its own. A companion has at most one. `CurrentErrand` holds it and logs its start, early end and finish; a pause is passed to the errand without a log line. `Worker` is what an errand works with: the body, the steering, the pack, the hunger, the owner and the log. A companion that returns after dying has a new body, so a new `Worker`. `Report` ends crafting and smelting errands with a log line and a chat line. `GatherStop` does the same for the gathering errands.

```mermaid
classDiagram
    class Errand {
        <<interface>>
        +name() String
        +tick(Worker) boolean
        +pause(Worker) void
    }
    class CurrentErrand {
        +start(Errand, Worker) void
        +work(Worker) void
        +pause(Worker) void
        +endEarly(Worker) void
    }
    class Worker {
        <<record>>
        +body Mannequin
        +say Consumer
    }
    class Report {
        +refuse(Worker, String, String) boolean
        +done(Worker, String) void
    }
    class GatherStop {
        +report(Worker, Consumer, Reason, String, String) boolean
    }
    class CraftErrand
    class SmeltErrand
    class GatherWood
    class HarvestCrops
    class DemoCompanion
    class Owner {
        <<interface>>
    }
    class FollowSteering
    class CompanionPack
    class Hunger
    DemoCompanion *-- CurrentErrand
    DemoCompanion *-- Worker
    DemoCompanion --> Owner
    DemoCompanion *-- CompanionPack
    DemoCompanion *-- Hunger
    DemoCompanion *-- FollowSteering
    DemoCompanion ..> Errand
    CurrentErrand --> Errand
    Errand ..> Worker
    Errand <|.. CraftErrand
    Errand <|.. SmeltErrand
    Errand <|.. GatherWood
    Errand <|.. HarvestCrops
    Worker --> FollowSteering
    Worker --> CompanionPack
    Worker --> Hunger
    Worker --> Owner
    CraftErrand ..> Report
    SmeltErrand ..> Report
    Report ..> Worker
    GatherWood *-- GatherStop
    HarvestCrops *-- GatherStop
    GatherStop ..> Worker
```

Notice that every errand type implements the same three-method `Errand` interface, and `CurrentErrand` is the class that calls `tick` and `pause` on it.

The errand lifecycle, from the `Errand` comment: a fight, a meal or the owner going to bed pauses the errand and it is picked up again afterwards. A follow or hold order, a new errand, or the companion's death ends it.

Code: [Errand](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/Errand.java), [CurrentErrand](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/CurrentErrand.java), [Worker](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/Worker.java), [Report](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/Report.java), [GatherStop](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/GatherStop.java).

### 2.3 Movement

`FollowSteering` walks the body after a leader: stop when close, walk when further, sprint when far, jump when blocked, float in water. It reports when the leader is out of reach and leaves "catch up" to the caller. `Walker` walks the body by adding to its velocity each tick. `Approach` and `WalkToSpot` walk to a block or a spot for work. `ThroughLeaves` is a `WalkToSpot.Stride` that breaks leaves in the way. `Sleep` and `Posture` are the movement-related states: lying in a bed, and the pose that follows from what the companion does.

```mermaid
classDiagram
    class FollowSteering {
        +tick(Location) boolean
        +closeIn(Location, double) boolean
        +stop() void
        +isWalking() boolean
    }
    class Walker {
        +step(Mannequin, float, float) void
    }
    class Approach {
        +tick(Worker) State
    }
    class ApproachState["Approach.State"] {
        <<enumeration>>
        WALKING
        THERE
        GONE
        NO_WAY
    }
    class WalkToSpot {
        +tick(Worker) State
        +restartClock() void
    }
    class Stride["WalkToSpot.Stride"] {
        <<interface>>
        +towards(Worker, Location, double) boolean
    }
    class ThroughLeaves {
        +towards(Worker, Location, double) boolean
    }
    class TreeHands
    class Sleep {
        +tick(Mannequin, FollowSteering, Block) void
        +wake(Mannequin) void
    }
    class Posture {
        +ask(Pose) void
        +update(Mannequin, boolean, boolean) void
    }
    class Workplaces
    class Worker {
        <<record>>
    }
    class Owner {
        <<interface>>
    }
    FollowSteering ..> Walker
    Approach ..> ApproachState
    Approach ..> Workplaces
    Approach ..> FollowSteering
    WalkToSpot ..> ApproachState
    WalkToSpot --> Stride
    Stride <|.. ThroughLeaves
    ThroughLeaves --> TreeHands
    ThroughLeaves ..> FollowSteering
    Sleep ..> FollowSteering
    Posture --> Sleep
    Posture --> Owner
    Worker --> FollowSteering
    Approach ..> Worker
    WalkToSpot ..> Worker
```

Notice that `WalkToSpot` is not an `Approach`: it reports in `Approach`'s states but has its own rule for being there, and the stride (plain steering or `ThroughLeaves`) is passed in.

Code: [FollowSteering](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/FollowSteering.java), [Walker](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/Walker.java), [Approach](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/Approach.java), [WalkToSpot](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/WalkToSpot.java), [ThroughLeaves](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/ThroughLeaves.java), [Sleep](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/Sleep.java), [Posture](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/Posture.java), [Workplaces](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/Workplaces.java).

### 2.4 Combat and safety

`Fight` picks the nearest attacker, closes in and strikes. It raises and lowers the shield through `ShieldArm`. `ShieldRule` is a Paper listener that applies a raised shield's block, because Paper's damage event keeps a shield block only for players. `MobHunting` gives hostile mobs `HuntCompanionGoal`, which makes them pick the companion as a target. `CubeMobTouch` gives slimes and magma cubes their touch damage against the body. `HealthWatch` notices lost health. `Respawn` holds the countdown while the body is dead and brings it back once it is safe.

```mermaid
classDiagram
    class DemoCompanion
    class Fight {
        +coolDown() void
        +nearestAttacker(Mannequin) Mob
        +engage(Mannequin, FollowSteering, Mob, boolean) void
    }
    class ShieldArm {
        +raise(Mannequin) void
        +lower(Mannequin) void
        +isRaised(Mannequin) boolean
    }
    class ShieldRule {
        +onHit(EntityDamageEvent) void
    }
    class MobHunting {
        +onMobEntersWorld(EntityAddToWorldEvent) void
    }
    class HuntCompanionGoal {
        +attachTo(Mob) void
    }
    class CubeMobTouch {
        +tick(Mannequin) void
    }
    class HealthWatch {
        +noteDamageTaken(Mannequin) void
        +noteHealing(Mannequin) void
    }
    class Respawn {
        +tick() void
    }
    class Companions
    class HungerUpkeep
    class Hunger
    class Owner {
        <<interface>>
    }
    class DemoMode
    DemoCompanion *-- Fight
    DemoCompanion *-- HealthWatch
    DemoCompanion *-- Respawn
    DemoCompanion ..> ShieldArm
    DemoCompanion ..> CubeMobTouch
    DemoCompanion *-- Hunger
    DemoCompanion *-- HungerUpkeep
    DemoCompanion --> Owner
    Fight --> Owner
    Fight --> Hunger
    Fight ..> ShieldArm
    HealthWatch --> HungerUpkeep
    Respawn --> Owner
    Respawn --> Hunger
    ShieldRule ..> ShieldArm
    ShieldRule ..> Companions
    HuntCompanionGoal ..> Companions
    MobHunting ..> HuntCompanionGoal
    DemoMode ..> MobHunting
```

Notice that `ShieldRule` and `MobHunting` are event listeners, not parts of `DemoCompanion`: `SpikePlugin` registers `ShieldRule` in both modes and `DemoMode` registers `MobHunting`: they find companion bodies through the `Companions` tag.

Code: [Fight](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/Fight.java), [ShieldArm](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/ShieldArm.java), [ShieldRule](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/ShieldRule.java), [MobHunting](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/MobHunting.java), [HuntCompanionGoal](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/HuntCompanionGoal.java), [CubeMobTouch](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/CubeMobTouch.java), [HealthWatch](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/HealthWatch.java), [Respawn](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/Respawn.java).

### 2.5 Pack, items and screens

`CompanionPack` is the companion's inventory and an `InventoryHolder`. `PackStore` reads and writes its storage rows and turns them into a core `Stock`. `Items` converts between Bukkit items and `Stock` ids. `PackScreens` handles clicks and closes on the pack screen. `RequestScreens` opens the "ask it to make something" trade screen and `RequestMenu` builds its offers from the core `RequestList`.

```mermaid
classDiagram
    class CompanionPack {
        +getInventory() Inventory
        +dress(Mannequin) void
        +giveIronKit() void
        +showHunger(int, float, boolean) void
    }
    class InventoryHolder {
        <<interface>>
    }
    class PackStore {
        +of(CompanionPack) PackStore
        +stock() Stock
        +hasRoomFor(Stock) boolean
    }
    class Items {
        +stockOf(slots) Stock
    }
    class Stock {
        +add(String, int) void
        +take(String, int) int
    }
    class PackScreens
    class RequestScreens {
        +open(Player, DemoCompanion) void
    }
    class RequestMenu {
        +of(CompanionPack, Stock, RecipeBook) RequestMenu
        +choose(int) Optional
    }
    class RequestList {
        +of(Collection, Collection, Stock, Stock, Predicate) List
    }
    class RecipeBook
    class CompanionRoster {
        <<interface>>
    }
    class DemoCompanion
    InventoryHolder <|.. CompanionPack
    PackStore ..> CompanionPack
    PackStore ..> Stock
    PackStore ..> Items
    Items ..> Stock
    Items ..> CompanionPack
    PackScreens --> CompanionRoster
    PackScreens --> RequestScreens
    PackScreens ..> CompanionPack
    PackScreens ..> DemoCompanion
    RequestScreens ..> RequestMenu
    RequestScreens ..> RecipeBook
    RequestScreens ..> DemoCompanion
    RequestMenu --> RecipeBook
    RequestMenu ..> RequestList
    RequestMenu ..> CompanionPack
    RequestMenu ..> Stock
    DemoCompanion *-- CompanionPack
    RequestMenu ..> PackStore
    RequestList ..> Stock
```

Notice that the pack is turned into a `Stock` (plain ids and counts) before any rule sees it, so the rules in core never touch a Bukkit item.

Code: [CompanionPack](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/CompanionPack.java), [PackStore](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/PackStore.java), [Items](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/Items.java), [PackScreens](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/PackScreens.java), [RequestScreens](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/RequestScreens.java), [RequestMenu](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/RequestMenu.java), [Stock](../spikes/body-paper/core/src/main/java/dev/hallonia/spike/core/Stock.java), [RequestList](../spikes/body-paper/core/src/main/java/dev/hallonia/spike/core/RequestList.java).

### 2.6 Crafting and smelting

The decision of what to craft is in core: `CraftPlanner` turns a wanted item, a count and a `Stock` into a `CraftPlan`, or a refusal with a reason. `FuelRule` says which fuel to use next. The paper side reads the server's recipes into a `RecipeBook` of core `Formula` and `Smelting` values, then carries the plan out in the pack (`PackCrafter`) or in a furnace (`SmeltErrand`).

```mermaid
classDiagram
    class Errand {
        <<interface>>
    }
    class CraftErrand {
        +tick(Worker) boolean
    }
    class SmeltErrand {
        +tick(Worker) boolean
    }
    class RecipeBook {
        +ofServer() RecipeBook
        +planner() CraftPlanner
        +smeltingInto(String) Optional
    }
    class PackCrafter {
        +craft(CraftPlan, PackStore, World) String
        +refusalFor(CraftPlan, PackStore, World) String
    }
    class PackFuel {
        +kindOf(Material) Optional
        +kindsIn(Stock) Set
    }
    class PackStore
    class Approach
    class Report
    class CraftPlanner {
        +plan(String, int, Stock) CraftPlan
        +planDirect(String, int, Stock) CraftPlan
    }
    class CraftPlan {
        +steps List~Step~
        +refusal String
    }
    class Formula {
        <<record>>
    }
    class Smelting {
        <<record>>
    }
    class FuelRule {
        +next(Set) Optional
    }
    Errand <|.. CraftErrand
    Errand <|.. SmeltErrand
    CraftErrand --> RecipeBook
    CraftErrand *-- Approach
    CraftErrand ..> PackStore
    CraftErrand ..> PackCrafter
    CraftErrand ..> CraftPlan
    CraftErrand ..> Report
    SmeltErrand --> RecipeBook
    SmeltErrand --> FuelRule
    SmeltErrand --> Smelting
    SmeltErrand *-- Approach
    SmeltErrand ..> PackStore
    SmeltErrand ..> PackFuel
    SmeltErrand ..> PackCrafter
    SmeltErrand ..> Report
    RecipeBook ..> CraftPlanner
    RecipeBook o-- Formula
    RecipeBook ..> Smelting
    CraftPlanner --> Formula
    CraftPlanner ..> CraftPlan
    CraftPlan ..> Formula
    PackCrafter ..> CraftPlan
    PackCrafter ..> PackStore
    PackCrafter ..> Formula
    PackFuel ..> FuelRule
```

Notice that `CraftPlanner` is handed a function that returns formulas for an item (`RecipeBook.formulasFor`), so core never reads the server's recipes itself.

Code: [CraftErrand](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/CraftErrand.java), [SmeltErrand](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/SmeltErrand.java), [RecipeBook](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/RecipeBook.java), [PackCrafter](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/PackCrafter.java), [PackFuel](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/PackFuel.java), [CraftPlanner](../spikes/body-paper/core/src/main/java/dev/hallonia/spike/core/CraftPlanner.java), [CraftPlan](../spikes/body-paper/core/src/main/java/dev/hallonia/spike/core/CraftPlan.java), [Formula](../spikes/body-paper/core/src/main/java/dev/hallonia/spike/core/Formula.java), [Smelting](../spikes/body-paper/core/src/main/java/dev/hallonia/spike/core/Smelting.java), [FuelRule](../spikes/body-paper/core/src/main/java/dev/hallonia/spike/core/FuelRule.java).

### 2.7 Gathering wood and crops

`GatherWood` and `HarvestCrops` are errands that work near the owner (`WorkArea`). Each has a step loop. `GatherWood` goes SEEK, APPROACH, WORK, COLLECT. It builds its own helpers: `TreeHands` (the hand on the block), `ThroughLeaves` (walking among leaves), `TreeDrops` (what fell), `Felling` (what to do at the trunk) and `Pickup` (what it picked up). `HarvestCrops` works on one plot at a time and replants.

Wood:

```mermaid
classDiagram
    class GatherWood {
        +name() String
        +tick(Worker) boolean
        +pause(Worker) void
    }
    class Pickup {
        +tick(Worker) void
        +taken(Predicate) int
    }
    class TreeHands {
        +start(Worker, Block, boolean) void
        +hit(Worker) void
    }
    class ThroughLeaves
    class TreeDrops {
        +fetch(Worker, Tree) boolean
    }
    class Felling {
        +tick(Worker, Tree) Next
    }
    class Tree {
        <<record>>
        +nearest(Location, Location, double, Set) Tree
    }
    class WalkToSpot
    class GatherStop
    class WorkArea {
        +ownerIsFar(Worker) boolean
    }
    class Planting {
        +plant(Worker, Block, Material, BlockData) Result
    }
    class BlockBreaker {
        +start(Worker, Block) Result
        +tick(Worker) Result
    }
    class NearbyDrops
    class Reach {
        +covers(eye, block) boolean
    }
    class Plural
    GatherWood *-- Pickup
    GatherWood *-- TreeHands
    GatherWood *-- ThroughLeaves
    GatherWood *-- TreeDrops
    GatherWood *-- Felling
    GatherWood --> Tree
    GatherWood *-- WalkToSpot
    GatherWood *-- GatherStop
    GatherWood ..> WorkArea
    GatherWood ..> Planting
    GatherWood ..> Plural
    Felling --> TreeHands
    Felling --> TreeDrops
    Felling ..> Tree
    TreeDrops --> TreeHands
    TreeDrops --> ThroughLeaves
    TreeDrops *-- NearbyDrops
    TreeDrops ..> Pickup
    ThroughLeaves --> TreeHands
    TreeHands *-- BlockBreaker
    TreeHands --> Tree
    TreeHands ..> Reach
    Tree ..> Reach
    NearbyDrops ..> Pickup
```

Notice that `GatherWood` creates every helper itself and passes `TreeHands` to the three that need it, so one hand is shared by walking, felling and fetching.

Crops and the shared hand:

```mermaid
classDiagram
    class HarvestCrops {
        +name() String
        +tick(Worker) boolean
        +pause(Worker) void
    }
    class Crops {
        +nearestRipe(Location, Location, double, Set) Block
        +isRipe(Block) boolean
        +seedFor(Material) Material
    }
    class Planting
    class BlockBreaker {
        +isBusy() boolean
        +start(Worker, Block) Result
        +tick(Worker) Result
    }
    class ToolHand {
        +hold(Worker, ItemStack) void
        +putAway(Worker) void
    }
    class Toolbelt {
        +bestFor(CompanionPack, Block) ItemStack
        +wear(Worker, ItemStack, float) void
    }
    class BlockChanges {
        +allowed(Mannequin, Block, BlockData) boolean
    }
    class BreakTime {
        +damagePerTick(hardness, toolSpeed, flags) float
        +ticks(float) int
    }
    class HungerExertion {
        <<enumeration>>
    }
    class Pickup
    class NearbyDrops
    class WalkToSpot
    class GatherStop
    class WorkArea
    HarvestCrops *-- BlockBreaker
    HarvestCrops *-- Pickup
    HarvestCrops *-- NearbyDrops
    HarvestCrops *-- WalkToSpot
    HarvestCrops *-- GatherStop
    HarvestCrops ..> Crops
    HarvestCrops ..> Planting
    HarvestCrops ..> Toolbelt
    HarvestCrops ..> WorkArea
    BlockBreaker *-- ToolHand
    BlockBreaker ..> BreakTime
    BlockBreaker ..> Toolbelt
    BlockBreaker ..> BlockChanges
    BlockBreaker ..> HungerExertion
    Planting ..> BlockChanges
    NearbyDrops ..> Pickup
    Pickup ..> Toolbelt
```

Notice that `BlockBreaker` is the one place where a block is broken: it asks core `BreakTime` how long it takes, asks `BlockChanges` whether it is allowed, and charges hunger.

Code: [GatherWood](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/GatherWood.java), [HarvestCrops](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/HarvestCrops.java), [Felling](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/Felling.java), [Tree](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/Tree.java), [TreeHands](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/TreeHands.java), [TreeDrops](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/TreeDrops.java), [BlockBreaker](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/BlockBreaker.java), [Pickup](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/Pickup.java), [NearbyDrops](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/NearbyDrops.java), [Planting](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/Planting.java), [Crops](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/Crops.java), [WorkArea](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/WorkArea.java), [Reach](../spikes/body-paper/core/src/main/java/dev/hallonia/spike/core/Reach.java), [BreakTime](../spikes/body-paper/core/src/main/java/dev/hallonia/spike/core/BreakTime.java).

### 2.8 Hunger

The hunger rules are in core and follow the game's rules for a player: `Hunger` holds food level, saturation and exhaustion and has a `tick`. `HungerRules` holds the constants, `HungerExertion` the cost of each action, `HungerDifficulty` the starvation limit per difficulty, `HungerAppetite` when to eat. The paper side feeds the rules: `HungerUpkeep` charges the body's movement, jumps and hits and applies healing and starvation to its health. `Meal` eats from the pack. `CompanionPack.showHunger` draws the food level into the pack screen.

```mermaid
classDiagram
    class Hunger {
        +foodLevel() int
        +exert(HungerExertion) void
        +eat(int, float) void
        +tick(HungerDifficulty, boolean, float, float) HealthChange
    }
    class HungerRules {
        +MAX_FOOD int
        +SPRINT_LEVEL int
    }
    class HungerExertion {
        <<enumeration>>
    }
    class HungerDifficulty {
        <<enumeration>>
    }
    class HungerAppetite {
        +wantsFood(int, int, boolean) boolean
        +wantsMedicine(float, float, boolean) boolean
    }
    class HungerUpkeep {
        +tick(Mannequin, FollowSteering) void
        +chargeHit(Mannequin) void
        +describe(Hunger, Mannequin) String
    }
    class Meal {
        +tick(Mannequin) void
        +interrupt(Mannequin) void
        +isEating() boolean
    }
    class HealthWatch
    class HungerCommand
    class Subcommand {
        <<interface>>
    }
    class CompanionPack
    class FollowSteering
    class DemoCompanion
    Hunger ..> HungerRules
    Hunger ..> HungerExertion
    Hunger ..> HungerDifficulty
    HungerAppetite ..> HungerRules
    HungerUpkeep --> Hunger
    HungerUpkeep ..> HungerDifficulty
    HungerUpkeep ..> HungerExertion
    HungerUpkeep ..> HungerRules
    HungerUpkeep ..> FollowSteering
    Meal --> Hunger
    Meal --> CompanionPack
    Meal ..> HungerAppetite
    HealthWatch --> HungerUpkeep
    Subcommand <|.. HungerCommand
    HungerCommand ..> Hunger
    HungerCommand ..> HungerUpkeep
    CompanionPack ..> HungerRules
    DemoCompanion *-- Hunger
    DemoCompanion *-- HungerUpkeep
    DemoCompanion *-- Meal
    DemoCompanion *-- HealthWatch
    DemoCompanion *-- CompanionPack
    DemoCompanion *-- FollowSteering
```

Notice that `Hunger` knows nothing about Minecraft: `HungerUpkeep` maps the world's difficulty to `HungerDifficulty` and applies the returned health change to the body.

Code: [Hunger](../spikes/body-paper/core/src/main/java/dev/hallonia/spike/core/Hunger.java), [HungerRules](../spikes/body-paper/core/src/main/java/dev/hallonia/spike/core/HungerRules.java), [HungerExertion](../spikes/body-paper/core/src/main/java/dev/hallonia/spike/core/HungerExertion.java), [HungerDifficulty](../spikes/body-paper/core/src/main/java/dev/hallonia/spike/core/HungerDifficulty.java), [HungerAppetite](../spikes/body-paper/core/src/main/java/dev/hallonia/spike/core/HungerAppetite.java), [HungerUpkeep](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/HungerUpkeep.java), [Meal](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/Meal.java), [HungerCommand](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/HungerCommand.java).

### 2.9 Commands

`CompanionCommand` is the `/companion` executor. It handles the body commands itself (follow, hold, come, swing, pose, skin, kit, pack, trade, mob). Each behaviour brings its own command as a `Subcommand` in a file of its own: hunger, craft, smelt, gather. `CompanionCommand` keeps them in a map, shows their usage in the help, and offers their options for tab completion.

```mermaid
classDiagram
    class CompanionCommand {
        +onCommand(sender, command, label, args) boolean
        +onTabComplete(sender, command, alias, args) List
    }
    class TabExecutor {
        <<interface>>
    }
    class Subcommand {
        <<interface>>
        +usage() String
        +run(Player, DemoCompanion, List) void
        +options() List
    }
    class HungerCommand
    class CraftCommand
    class SmeltCommand
    class GatherCommand
    class ItemWords {
        <<record>>
        +read(Player, List, int, String) ItemWords
    }
    class CompanionRoster {
        <<interface>>
    }
    class RequestScreens
    class DemoCompanion
    class GatherWood
    class HarvestCrops
    class CraftErrand
    class SmeltErrand
    TabExecutor <|.. CompanionCommand
    CompanionCommand --> CompanionRoster
    CompanionCommand --> RequestScreens
    CompanionCommand --> Subcommand
    CompanionCommand ..> DemoCompanion
    CompanionCommand ..> HungerCommand
    CompanionCommand ..> CraftCommand
    CompanionCommand ..> SmeltCommand
    CompanionCommand ..> GatherCommand
    Subcommand <|.. HungerCommand
    Subcommand <|.. CraftCommand
    Subcommand <|.. SmeltCommand
    Subcommand <|.. GatherCommand
    Subcommand ..> DemoCompanion
    CraftCommand ..> ItemWords
    CraftCommand ..> CraftErrand
    SmeltCommand ..> ItemWords
    SmeltCommand ..> SmeltErrand
    GatherCommand ..> GatherWood
    GatherCommand ..> HarvestCrops
```

Notice that a new behaviour adds one `Subcommand` class and one entry in `CompanionCommand`'s map, and the command class itself does not change shape.

Code: [CompanionCommand](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/CompanionCommand.java), [Subcommand](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/Subcommand.java), [CraftCommand](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/CraftCommand.java), [SmeltCommand](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/SmeltCommand.java), [GatherCommand](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/GatherCommand.java), [HungerCommand](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/HungerCommand.java), [ItemWords](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/ItemWords.java).

### 2.10 The headless check harness

The harness lives in `src/headless`. It is compiled after main and holds the plugin entry point. `SpikePlugin` reads the system property `hallonia.spike.mode`. In `demo` mode it registers `ShieldRule` and starts `DemoMode`. In `checks` mode it registers `ShieldRule`, builds a `SpikeRun` over `Checks.all()` and runs it every tick. `SpikeRun` gives each `Check` its own `Arena`, runs all of them at once, writes `spike-results.tsv` and stops the server. A Gradle task (`headlessChecks`) then compares the results with `expected-results.tsv`.

```mermaid
classDiagram
    class SpikePlugin {
        +onEnable() void
        +onDisable() void
    }
    class JavaPlugin
    class SpikeRun {
        +tick() void
    }
    class Check {
        <<interface>>
        +id() String
        +claim() String
        +start(Arena) void
        +tick(Arena, int) Outcome
    }
    class Checks {
        +all() List~Check~
    }
    class Arena {
        +build() void
        +cleanup() void
    }
    class DemoMode
    class ShieldRule
    class CraftChecks
    class GatherChecks
    class DemoChecks
    JavaPlugin <|-- SpikePlugin
    SpikePlugin ..> SpikeRun
    SpikePlugin ..> Checks
    SpikePlugin *-- DemoMode
    SpikePlugin ..> ShieldRule
    SpikeRun o-- Check
    SpikeRun *-- Arena
    Checks ..> Check
    Checks ..> CraftChecks
    Checks ..> GatherChecks
    Checks ..> DemoChecks
```

Notice that `Checks.all()` is the one registry: each group class adds its checks there, in the order each gets its arena.

Checks that need a companion run it beside scripted stand-ins, so no player has to be online:

```mermaid
classDiagram
    class Check {
        <<interface>>
    }
    class ScriptedCompanionCheck {
        <<abstract>>
        +startCompanion(Arena, double, double) void
        +observe(Arena, int, List) Outcome
    }
    class StandInOwner {
        +moveTo(Location) void
        +lieIn(Block) void
        +told() List
    }
    class StandInPlayer {
        +asPlayer() Player
    }
    class Owner {
        <<interface>>
    }
    class DemoCompanion
    class CraftChecks
    class GatherChecks
    class DemoChecks
    Check <|.. ScriptedCompanionCheck
    Owner <|.. StandInOwner
    ScriptedCompanionCheck *-- StandInOwner
    ScriptedCompanionCheck *-- DemoCompanion
    CraftChecks ..> ScriptedCompanionCheck
    GatherChecks ..> ScriptedCompanionCheck
    DemoChecks ..> ScriptedCompanionCheck
    DemoChecks ..> StandInPlayer
```

The check groups are drawn as depending on `ScriptedCompanionCheck` because their private nested check classes extend it; the outer classes do not. Notice that `StandInOwner` implements the production `Owner` interface, which is why `DemoCompanion` runs unchanged under test.

The other check groups, each a class with a static `all()` that `Checks.all()` adds:

| Group | What it checks (read from the names of its checks) | File |
|---|---|---|
| `TargetingChecks` | how mobs pick the companion as a target | [TargetingChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/TargetingChecks.java) |
| `MovementChecks` | walking, obstacles, knockback | [MovementChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/MovementChecks.java) |
| `CombatChecks` | damage and retaliation, attack attribute, armour | [CombatChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/CombatChecks.java) |
| `DemoBodyChecks` | swing, pose, screens, follow over a wall, the worn pack row | [DemoBodyChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/DemoBodyChecks.java) |
| `ItemUseChecks` | shield and eating | [ItemUseChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/ItemUseChecks.java) |
| `PluginRuleChecks` | the plugin's own rules: meal, sleep spot, slime touch | [PluginRuleChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/PluginRuleChecks.java) |
| `DemoChecks` | fight, sleep, safe return, pose, errand runs | [DemoChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/DemoChecks.java) |
| `HungerChecks` | hunger scenarios | [HungerChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/HungerChecks.java) |
| `CraftChecks` | crafting, smelting, fuel order, the request menu | [CraftChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/CraftChecks.java) |
| `GatherChecks` | gathering wood and crops | [GatherChecks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/GatherChecks.java) |

Other files: [Check](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/Check.java), [Checks](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/Checks.java), [SpikeRun](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/SpikeRun.java), [Arena](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/Arena.java), [SpikePlugin](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/SpikePlugin.java), [ScriptedCompanionCheck](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/ScriptedCompanionCheck.java), [StandInOwner](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/StandInOwner.java), [StandInPlayer](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/StandInPlayer.java).

The unit tests of core are separate: plain JUnit tests under [core/src/test](../spikes/body-paper/core/src/test/java/dev/hallonia/spike/core), run by `gradlew check` with no server.

### 2.11 The NeoForge spike

The NeoForge spike proves the companion body claims on a headless NeoForge server. It is a mod (`SpikeMod`) that runs `Checks.all()` through a `SpikeRun` on a server tick event. It has its own copies of `Check`, `SpikeRun` and `Arena`, written against Minecraft's own types. Decision 0002 records why they are copied and not shared. It does not use core or the Paper adapter.

```mermaid
classDiagram
    class SpikeMod {
        +SpikeMod(IEventBus)
    }
    class SpikeRun {
        +tick() void
    }
    class Checks {
        +all() List~Check~
    }
    class Check {
        <<interface>>
        +id() String
        +claim() String
        +tick(Arena, int) Outcome
    }
    class Arena
    SpikeMod *-- SpikeRun
    SpikeMod ..> Checks
    SpikeRun ..> Check
    SpikeRun ..> Arena
    Checks ..> Check
```

Notice that the structure copies the Paper harness (`SpikeMod` plays the part of `SpikePlugin`), but the NeoForge spike holds checks only, with no companion behaviours.

Code: [SpikeMod](../spikes/body-neoforge/src/main/java/dev/hallonia/spike/SpikeMod.java), [SpikeRun](../spikes/body-neoforge/src/main/java/dev/hallonia/spike/SpikeRun.java), [Checks](../spikes/body-neoforge/src/main/java/dev/hallonia/spike/Checks.java), [Check](../spikes/body-neoforge/src/main/java/dev/hallonia/spike/Check.java), [Arena](../spikes/body-neoforge/src/main/java/dev/hallonia/spike/Arena.java).

### Small helpers

Classes that sit in no diagram of their own, or are used by many:

| Class | Where | What it does |
|---|---|---|
| [Plural](../spikes/body-paper/core/src/main/java/dev/hallonia/spike/core/Plural.java) | core | "1 log", "2 logs" for chat lines (used by `GatherWood`, `HarvestCrops`) |
| [Items](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/Items.java) | paper | item and material ids, `Stock` of a slot array |
| [Skins](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/Skins.java) | paper | built-in and player skins for the body |
| [Workplaces](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/Workplaces.java) | paper | finds the nearest crafting table or furnace, and the middle of a block |
| [BlockChanges](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/BlockChanges.java) | paper | asks whether a block may be changed |
| [ItemWords](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/ItemWords.java) | paper | an item name and a count read from a command |

## 3. One flow end to end: gather wood, up to the companion's report

A player types `/companion gather wood 8`. The command finds `GatherCommand` in its map, which starts a `GatherWood` errand. From then on the server's per-tick timer drives it through `DemoMode.tick()`, until the count is reached and the errand reports to the owner.

```mermaid
sequenceDiagram
    participant Player
    participant CC as CompanionCommand
    participant GC as GatherCommand
    participant DC as DemoCompanion
    participant CE as CurrentErrand
    participant DM as DemoMode
    participant GW as GatherWood
    participant F as Felling
    participant TH as TreeHands
    participant GS as GatherStop
    participant Owner
    Player->>CC: /companion gather wood 8
    CC->>CC: onCommand then runBehaviourCommand
    CC->>GC: run(player, companion, words)
    GC->>GW: new GatherWood(count)
    GC->>DC: start(errand)
    DC->>CE: start(newErrand, worker)
    CE->>GW: name()
    GC->>Player: sendMessage "Ranger will gather 8 logs"
    loop every server tick
        DM->>DC: tick() through TickGuard
        DC->>DC: restOrFollow()
        DC->>CE: work(worker)
        CE->>GW: tick(worker)
        GW->>GW: pickup.tick, then WorkArea.ownerIsFar
        alt owner too far, or no tree in range when seeking
            GW->>GS: report(worker, putAway, reason, tallyForLog, tallyForOwner)
            GS->>Owner: tell("Ranger has stopped gathering wood ...")
            GS-->>GW: false
            GW-->>CE: false
            CE->>CE: say "errand finished: gather wood"
        else seek, approach, work or collect
            GW->>F: tick(worker, tree)
            F->>TH: start(worker, log, true) or hit(worker)
            opt count reached
                GW->>GS: report(worker, putAway, reason, tallyForLog, tallyForOwner)
                GS-->>GW: false
                GW-->>CE: false
            end
        end
    end
```

Notice that `CurrentErrand.work` drops the errand when `tick` returns false, and that `GatherStop.report` always returns false, so reporting is what ends the errand.

Methods and lines, from the code:

| Step | Method | File |
|---|---|---|
| Command is looked up | `CompanionCommand.runBehaviourCommand` calls `subcommand.run` | [CompanionCommand](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/CompanionCommand.java) |
| Errand is started | `GatherCommand.run` calls `companion.start(new GatherWood(count))` | [GatherCommand](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/GatherCommand.java) |
| Errand is held | `DemoCompanion.start` calls `CurrentErrand.start` | [DemoCompanion](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/DemoCompanion.java), [CurrentErrand](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/CurrentErrand.java) |
| Per tick | `DemoMode.tick` calls `tickGuard.tick(ownerId, companion::tick)` | [DemoMode](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/DemoMode.java) |
| Per tick | `SpikePlugin.startDemo` schedules `demo::tick` every tick | [SpikePlugin](../spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/SpikePlugin.java) |
| Work step | `GatherWood.tick` switches on SEEK, APPROACH, WORK, COLLECT | [GatherWood](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/GatherWood.java) |
| At the trunk | `Felling.tick` calls `TreeHands.start` or `hit` | [Felling](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/Felling.java), [TreeHands](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/TreeHands.java) |
| Report | `GatherWood.stop` calls `GatherStop.report` | [GatherStop](../spikes/body-paper/src/main/java/dev/hallonia/spike/paper/GatherStop.java) |

## 4. Platform differences

Every place where Paper and NeoForge differ carries a tag in the comment beside the code, in both spikes. The tags are written to be collected by a script.

```
@platform.paper <topic>: what the Paper adapter does or needs
@platform.neoforge <topic>: what the NeoForge adapter does or needs
@platform.both <topic>: a game behaviour that both adapters have to handle
```

Rules, from the [Paper spike README](../spikes/body-paper/README.md#platform-notes-in-the-code):

- The topic is lower-case words joined by hyphens, for example `shield-block`. The Paper note and the NeoForge note for one difference use the same topic. That pairs them.
- A tag sits beside the code that does the thing. Where only one platform has that code so far, both tags go beside it.
- Each note ends with how far it is proven: Tested, Seen in a client, Read from code, Untested, or Not built.
- A change that adds or alters a difference updates its tags in the same commit.

The script [platform_notes.py](../spikes/platform_notes.py) collects the tags and reports a topic that has a note for only one platform. It exits 1 on a malformed tag or a one-sided topic, and CI runs it. Run it as the README says:

```
python spikes/platform_notes.py spikes/body-paper/src spikes/body-paper/core/src spikes/body-neoforge/src > platform-notes.md
```

Where the tags are on main (each cell is the number of lines in the file that carry an `@platform` tag; examples are topics seen in those files):

| File | Tagged lines | Example topics |
|---|---|---|
| `CompanionBody`, `Companions` | 3, 2 | `attack-attribute`, `not-saved`, `companion-tag` |
| `FollowSteering`, `Walker`, `Posture`, `Sleep` | 4, 1, 2, 3 | `jump-when-blocked`, `turn`, `sprint`, `walk`, `pose`, `sleep` |
| `ShieldArm`, `ShieldRule` | 3, 2 | `shield-raise`, `shield-wear`, `shield-block` |
| `HuntCompanionGoal`, `MobHunting`, `CubeMobTouch` | 1, 4, 3 | `mob-targeting`, `mob-enters-world`, `brain-mobs`, `slime-touch` |
| `DemoCompanion` | 2 | `arm-swing` |
| `Fight` | 2 | `strike` |
| `Pickup` | 5 | `item-pickup`, `item-thrower` |
| `BlockBreaker`, `BlockChanges`, `Crops`, `Planting`, `Tree`, `Workplaces` | 7, 2, 2, 4, 2, 2 | see the tags in each file |
| `HungerUpkeep`, `Meal`, `PackCrafter`, `PackFuel` | 14, 7, 2, 2 | see the tags in each file |
| `CompanionPack`, `PlayerOwner`, `RecipeBook`, `RequestMenu`, `RequestScreens`, `Skins`, `SmeltErrand`, `Toolbelt` | 8, 2, 2, 2, 4, 2, 3, 5 | see the tags in each file |
| `SpikePlugin`, `SpikeRun`, `StandInPlayer` (paper headless) | 1, 2, 2 | `per-tick`, `headless-freeze`, `stand-in-player` |
| `SpikeMod`, `Checks` (NeoForge) | 2, 7 | `attack-attribute`, `per-tick` |

Core has no `@platform` tag: it holds no game class, so it has nothing that differs. On main at 194f121 the script reports 62 topics and 123 notes, none one-sided.

## 5. In review, not on main (pull requests 7 and 10)

Status: Proposed. This section describes open pull requests, read on the branch tip at commit 1a53ec8, with the tables updated to ce81a8e. Nothing here is on main. The class files named below exist on that branch only, so they carry no links. Names and lines can change before the merge.

### What the branches add

| Class | Module | What it does (from its comment) |
|---|---|---|
| `Article` | core | puts "a" or "an" in front of a noun for chat lines |
| `Compass` | core | the way from one place to another as one of eight compass words |
| `StandingPlace` | paper | finds ground the body can stand on beside the owner, never in the air |
| `Arrival` | paper | puts the body beside its owner, or waits and retries every second until there is ground |
| `TreeChoice` | paper | decides whether the companion takes a tree: only a tree it can take whole, and not one a player has put something on |
| `PlayerFixtures` | paper | finds what a player put on a tree: torch, lantern, sign, ladder, bee nest, beehive, item frame |
| `ArrivalChecks` | paper headless | three checks of arrival on ground, registered in `Checks.all()` |
| `Triage` | core | weighs a new order against the job in hand, using the Eisenhower matrix (urgent and important) |
| `Backlog` | core | the jobs a companion has set aside and not yet gone back to |
| `KeptTrees` | core | which trees a companion leaves standing because of their size |
| `Workload` | paper | everything a companion has been asked to do and has not done: the errand in hand, a new errand waiting, the backlog |
| `WaitingJob` | paper | an errand set aside on the backlog, with where it waits |
| `TriageLines` | paper | what the owner is told when an order is weighed against the job in hand, and about the backlog |
| `TriageChecks` | paper headless | checks of order triage and the backlog |

`PlayerFixtures` is in the paper main source folder on the branch, not in headless.

The diagram below was drawn at commit 1a53ec8. The triage classes (the last seven rows of the table above) were added at ce81a8e and are not in it.

### What the branches change

| Class | Change seen on the branch |
|---|---|
| `Reach` | adds `coversFromAnywhereWithin` |
| `Tree` | adds `logsInReachFromGround`, `kindForOwner`, a `nearest` overload that takes a predicate, `STAND_DISTANCE`, and a loaded-chunk check before a column is read |
| `Felling` | waits for a sapling to drop (`SAPLING_WAIT_TICKS`) and adds `newTree()` |
| `GatherCommand` | changed text only |
| `GatherWood` | asks `TreeChoice` before walking to a tree, says why it left one standing, and tells the owner where the nearest tree it could take is, using `Compass` and `Article` |
| `WorkArea` | search range 16 blocks (12 on main), and a new `FAR_SIGHT` of 48 blocks |
| `DemoCompanion` | holds an `Arrival`, places the body through it, has no body until there is ground, adds `hasArrived()` |
| `Respawn` | its `newBody` is a `BooleanSupplier`: false means no ground, and it is tried again on a later tick |
| `CompanionRoster` | adds `makeFresh(Player)` |
| `DemoMode` | implements `makeFresh`: ends the old companion and gives a new one as joining does |
| `CompanionCommand` | adds `/companion fresh` (operator only), and tells the owner it is waiting when `hasArrived()` is false |
| `GatherStop` | its `Reason` gains an `and` method that adds a sentence for the owner |
| `Checks` | adds `ArrivalChecks.all()` and `TriageChecks` |
| `Errand` | gains `orderWord`, and defaults for `doing`, `progress` and `partDone` |
| `CurrentErrand` | gains `setAside` and `takeUp`, so an errand can wait on the backlog and come back |
| `DemoCompanion` | holds a `Workload` |

```mermaid
classDiagram
    class Arrival {
        +place() Location
        +placeNow() Location
    }
    class StandingPlace {
        +besideOwner(Owner) Location
        +groundBelow(Location) Location
    }
    class TreeChoice {
        +refusal(Tree, double) Refusal
    }
    class PlayerFixtures {
        +firstOn(Tree) String
    }
    class Article {
        +of(String) String
    }
    class Compass {
        +way(double, double) String
    }
    class Plural
    class DemoCompanion {
        +hasArrived() boolean
    }
    class GatherWood
    class Tree {
        +logsInReachFromGround(double) int
        +kindForOwner() String
    }
    class Reach {
        +coversFromAnywhereWithin(radius, eye, block) boolean
    }
    class Owner {
        <<interface>>
    }
    class CompanionBody
    class WorkArea {
        +FAR_SIGHT double
    }
    class CompanionCommand
    DemoCompanion *-- Arrival
    DemoCompanion ..> CompanionBody
    Arrival --> Owner
    Arrival ..> StandingPlace
    StandingPlace ..> CompanionBody
    StandingPlace ..> Owner
    GatherWood ..> TreeChoice
    GatherWood ..> Compass
    GatherWood ..> Article
    GatherWood ..> WorkArea
    GatherWood ..> Tree
    TreeChoice ..> PlayerFixtures
    TreeChoice ..> Article
    TreeChoice ..> Plural
    TreeChoice ..> Tree
    PlayerFixtures ..> Tree
    Tree ..> Reach
    CompanionCommand ..> Arrival
    CompanionCommand ..> DemoCompanion
```

Notice that `StandingPlace` is now the one way a body is placed beside its owner, and `Arrival` is the only class that calls it, which keeps the wait-and-retry rule in one place.

`ArrivalChecks` has three checks: `JoinsOnGroundUnderHoveringOwner`, `ReturnsOnGroundAfterKill` (both on a base class `HoveringOwner`) and `WaitsForGround`. All extend `ScriptedCompanionCheck`.

New platform tags: `StandingPlace` carries `standing-place` for Paper and NeoForge (NeoForge: Not built). `PlayerFixtures` carries `tree-fixtures` for both (NeoForge: Not built). `Tree` adds `tree-sight`, a loaded-chunk check before a column is read, for both (NeoForge: Not built).
