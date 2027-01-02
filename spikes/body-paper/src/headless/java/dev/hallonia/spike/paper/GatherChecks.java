package dev.hallonia.spike.paper;

import com.destroystokyo.paper.event.block.BlockDestroyEvent;
import dev.hallonia.spike.core.BreakTime;
import dev.hallonia.spike.core.Cell;
import dev.hallonia.spike.core.Fight;
import dev.hallonia.spike.core.HungerExertion;
import dev.hallonia.spike.core.Meal;
import dev.hallonia.spike.core.Plural;
import dev.hallonia.spike.core.loop.EventDetail;
import dev.hallonia.spike.paper.body.HuntCompanionGoal;
import dev.hallonia.spike.paper.companion.Stance;
import dev.hallonia.spike.paper.errand.BlockBreaker;
import dev.hallonia.spike.paper.errand.Felling;
import dev.hallonia.spike.paper.errand.GatherStop;
import dev.hallonia.spike.paper.errand.GatherWood;
import dev.hallonia.spike.paper.errand.HarvestCrops;
import dev.hallonia.spike.paper.errand.TreeDrops;
import dev.hallonia.spike.paper.work.Errand;
import dev.hallonia.spike.paper.work.ErrandEnding;
import dev.hallonia.spike.paper.work.WorkArea;
import dev.hallonia.spike.paper.work.Worker;
import dev.hallonia.spike.paper.world.BlockTerrain;
import dev.hallonia.spike.paper.world.FollowSteering;
import dev.hallonia.spike.paper.world.Tree;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.TreeType;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.MultipleFacing;
import org.bukkit.block.data.type.Leaves;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.BlockPhysicsEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.util.Vector;

/**
 * Headless checks for gathering: the whole demo companion beside a stand-in owner, sent to fell trees and
 * harvest crops built in the arena. They prove what the server does: which blocks go, when, what ends up in
 * the pack and what the companion reports. They do not prove what a client draws.
 */
final class GatherChecks {
    private GatherChecks() {
    }

    static List<Check> all() {
        return List.of(
                new FellsTree(true),
                new FellsTree(false),
                new BreakingCostsHunger(),
                new PicksUpAndReplants(),
                new TrimsForSapling(),
                new StopsAtCount(),
                new StopsWhenPackFull(),
                new StopsWithNoTree(),
                new StopsWhenOwnerLeaves(),
                new ResumesAfterFight(),
                new ResumesAfterMeal(),
                new LeavesWhatItCannotReach(),
                new KeepsTallTrees(),
                new FellsGameGrownTree(),
                new FetchesLogsBeforeOtherDrops(),
                new BringsDownADropOnALeaf(),
                new AsksBeforeItChangesABlock(),
                new LeavesALogWall(),
                new LeavesAWallOnSoil(),
                new LeavesWhatAStrangerThrew(),
                new LeavesATreeSomeoneUses(),
                new TellsOfLogsLeftStanding(),
                new WaitsForASaplingToFall(),
                new GivesUpWaitingForASapling(),
                new StopsWaitingWhenOwnerLeaves(),
                new FindsATreeFourteenBlocksAway(),
                new PointsToATreeFurtherOff(),
                new HandBreaksOrRefuses("break_unbreakable_refused",
                        "A block that cannot be broken is refused on the tick the hand touches it, and costs no hunger",
                        Material.BEDROCK, false),
                new HandBreaksOrRefuses("break_block_put_back",
                        "A block that still stands after the break, here because a plugin put it back, is not reported as"
                                + " broken and costs no hunger",
                        Material.OAK_LOG, true),
                new HarvestsAndReplants(),
                new HarvestStopsWithNoRipeCrop(),
                new HarvestStopsWhenPackFull(),
                new NoLogWhileADropFalls(),
                new StopsWhenTheLastLogFillsThePack(),
                new GivesUpADropThatNeverLands(),
                new StopsAfterReplantingWithAFullPack(),
                new ReplantsBeforeItEnds(true),
                new ReplantsBeforeItEnds(false),
                new PackFullTellsTheLongLine(),
                new SecondPackFullTellsTheShortLine(),
                new LongLineAgainWithANewCompanion(false),
                new LongLineAgainWithANewCompanion(true),
                new FetchesADropBesideTheTrunk(true),
                new FetchesADropBesideTheTrunk(false),
                new FollowsFromAWalkRound(),
                new BreaksALeafOnlyItsSideMeets("gather_breaks_a_leaf_only_the_body_side_meets", 0.1),
                new StraightWayReadsNoUnloadedChunk(),
                new DropAtACornerChecks.PillarOnlyTheSideMeets(),
                new DropAtACornerChecks.LowerDropBeyondAPillar(),
                new BreaksALeafOnlyItsSideMeets("gather_breaks_a_leaf_the_body_side_meets_by_a_hair", 0.0005));
    }

    /**
     * The owner's lines after a full pack ends an errand, as its owner hears them: the companion's name and a colon in
     * front of the owner's words as typed (the Epic 0 design's decision 34 and the loop contract's W4, section 11; the
     * owner, 2026-12-07). Written out here and not read from the code, so that a change to the words fails the checks.
     */
    static final String HEARD_LONG = "Ranger: My inventory is full. I cannot carry anymore. Take some things from me if I need"
            + " to carry something else.";
    static final String HEARD_SHORT = "Ranger: Aren't you gonna get that?";

    /**
     * From now on what this stand-in owner may do is asked of the server in a player's name, standing where the owner
     * stands, and a plugin that lets it all through listens. The check stops it.
     */
    private static JudgesOwnersBlocks askedAsAPlayer(Arena arena, StandInOwner owner) {
        StandInPlayer player = new StandInPlayer(owner.location());
        owner.asksAs(player.asPlayer());
        return new JudgesOwnersBlocks(player.id(), arena).listen();
    }

    /**
     * Sends the companion on a gathering errand at tick 5, wood unless the subclass says otherwise, and judges
     * it once the errand has finished. A subclass builds the scene, may watch every tick, and gives the verdict.
     */
    abstract static class GatherCheck extends ScriptedCompanionCheck {
        static final int TREE_DX = 2;
        private static final double ARENA_REACH = 24.0;
        private static final int START_AT = 5;
        private static final Pattern BREAK_TICKS = Pattern.compile("in (\\d+) ticks$");
        private static final Pattern PICKED_UP = Pattern.compile("picked up (\\d+) (\\S+)");
        private static final Pattern LEFT_LYING = Pattern.compile("gather stopped: .*, (\\d+) left lying");
        private static final Pattern GAVE_UP_OAK_LOGS = Pattern.compile("left \\d+ oak_log it could not get to");
        private Errand errand;
        private int finishedAt = -1;

        /** Builds what the companion will find, and starts the companion. */
        abstract void scene(Arena arena);

        /** How many logs or plants the owner asks for. */
        abstract int wanted();

        Errand errand() {
            return new GatherWood(wanted());
        }

        /** The errand the check started, to read how it ended. */
        Errand started() {
            return errand;
        }

        /** Called every tick, before the verdict is asked for. */
        void watch(Arena arena, int tick, List<String> fresh) {
        }

        /** Ticks to keep watching after the errand has finished. */
        int ticksAfterFinish() {
            return 0;
        }

        /** How many times an errand of this kind finishes before the verdict: once, unless {@link #watch} starts another. */
        int endingsBeforeVerdict() {
            return 1;
        }

        /** The start of the line that says the errand is over: it finished, unless the scene ends it another way. */
        String overLine() {
            return "errand finished: ";
        }

        abstract Outcome judge(Arena arena);

        /** Called once, on a verdict or a timeout. */
        void tidyUp(Arena arena) {
        }

        @Override
        public int timeoutTicks() {
            return 500;
        }

        /** The world is kept from run to run, and an item an earlier run left lying would be picked up as this run's. */
        @Override
        public final void start(Arena arena) {
            removeItems(arena);
            scene(arena);
            errand = errand();
        }

        @Override
        final Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == START_AT) {
                companion.start(errand);
            }
            watch(arena, tick, fresh);
            String finished = overLine() + errand.name();
            if (finishedAt < 0 && said.stream().filter(finished::equals).count() >= endingsBeforeVerdict()) {
                finishedAt = tick;
            }
            if (finishedAt < 0 || tick < finishedAt + ticksAfterFinish()) {
                return null;
            }
            Outcome outcome = judge(arena);
            tidyUp(arena);
            removeItems(arena);
            return outcome;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            tidyUp(arena);
            removeItems(arena);
            return Outcome.fail("the errand had not finished after " + timeoutTicks() + " ticks; log: " + log());
        }

        Inventory pack() {
            return companion.pack().getInventory();
        }

        void give(Material kind, int amount) {
            pack().addItem(new ItemStack(kind, amount));
        }

        int inPack(Material kind) {
            int amount = 0;
            for (ItemStack item : pack().getContents()) {
                amount += item != null && item.getType() == kind ? item.getAmount() : 0;
            }
            return amount;
        }

        Material inHand() {
            return body().getEquipment().getItemInMainHand().getType();
        }

        /** True if it reported stopping once, for this reason, with this many logs and none left lying, and told its owner once. */
        boolean stoppedFor(GatherWood.Stop why, int logs) {
            return stoppedFor(why, logs, 0);
        }

        boolean stoppedFor(GatherWood.Stop why, int logs, int leftLying) {
            return stoppedFor(why, logs, leftLying, List.of());
        }

        /** The same, after telling its owner exactly these lines, in this order, before the one that it stopped. */
        boolean stoppedFor(GatherWood.Stop why, int logs, int leftLying, List<String> toldFirst) {
            return stoppedFor(why, logs, leftLying, toldFirst, List.of());
        }

        /** The same, and after the line that it stopped, exactly these lines: after a full pack, the owner's line. */
        boolean stoppedFor(GatherWood.Stop why, int logs, int leftLying, List<String> toldFirst, List<String> toldAfter) {
            List<String> stops = said.stream().filter(line -> line.startsWith(GatherStop.stoppedPrefix(GatherStop.GATHER_WORD))).toList();
            String expected = "gather stopped: " + why.forLog() + "; " + Plural.of(logs, "log") + " gathered"
                    + (leftLying > 0 ? ", " + leftLying + " left lying" : "");
            List<String> told = owner.told();
            int stopLine = toldFirst.size();
            return stops.equals(List.of(expected)) && told.size() == stopLine + 1 + toldAfter.size()
                    && told.subList(0, stopLine).equals(toldFirst) && told.subList(stopLine + 1, told.size()).equals(toldAfter);
        }

        /** How many logs its stop line says it cut and had to leave lying; 0 if the line names none. */
        int leftLyingAsToldAtTheStop() {
            return said.stream().map(LEFT_LYING::matcher).filter(Matcher::matches)
                    .mapToInt(stop -> Integer.parseInt(stop.group(1))).sum();
        }

        /** The last line its owner was told, or "" if none. */
        String lastTold() {
            return owner.told().isEmpty() ? "" : owner.told().getLast();
        }

        /** "x y z" of a block, as the companion words a place. */
        static String place(Block block) {
            return block.getX() + " " + block.getY() + " " + block.getZ();
        }

        /** The tick counts in this tick's "broke <kind> ... in N ticks" lines. */
        static List<Integer> breakTicks(List<String> fresh, String kind) {
            List<Integer> ticks = new ArrayList<>();
            for (String line : fresh) {
                Matcher matcher = BREAK_TICKS.matcher(line);
                if (line.startsWith(BlockBreaker.BROKE_PREFIX + kind + " ") && matcher.find()) {
                    ticks.add(Integer.valueOf(matcher.group(1)));
                }
            }
            return ticks;
        }

        /**
         * How many of this kind its "picked up N <kind>" lines add up to, each line's count read as a number: the
         * game merges like drops lying close together into one stack (ItemEntity, the game's 26.1.2 source), and a
         * stack is picked up in one line, so one drop or several can come in one line of any count.
         */
        int pickedUp(String kind) {
            int picked = 0;
            for (String line : said) {
                Matcher matcher = PICKED_UP.matcher(line);
                if (matcher.matches() && matcher.group(2).equals(kind)) {
                    picked += Integer.parseInt(matcher.group(1));
                }
            }
            return picked;
        }

        /** How many drops of oak logs it gave up on, each a stack of one log or more, picked up later or not. */
        int oakLogDropsGivenUp() {
            return (int) said.stream().filter(line -> GAVE_UP_OAK_LOGS.matcher(line).matches()).count();
        }

        static Block blockAt(Arena arena, int dx, int dy, int dz) {
            return arena.at(dx, dz, 0.0F).getBlock().getRelative(0, dy - 1, 0);
        }

        /**
         * A tree as the game would grow one: soil, an oak trunk this many logs high, and on top one leaf block
         * that no player placed, kept from decaying by a spruce log beside it ({@link #keepTopLeaf}). So nothing
         * falls from the leaf by the game's dice once the trunk is cut, and no check's verdict rests on what it
         * would drop. Returns the foot of the trunk.
         */
        static Block plantTree(Arena arena, int dx, int dz, int logs) {
            Block foot = plantTreeWithLeafThatMayDecay(arena, dx, dz, logs);
            keepTopLeaf(arena, dx, dz, logs);
            return foot;
        }

        /**
         * The same tree with nothing beside its top leaf, so that once its top log is cut the game may let the leaf
         * decay and drop a sapling, a stick or an apple by its dice. Used in two kinds of scene only, each caller
         * saying which: one that keeps its leaves with logs of its own, and a tree outside the arena, whose blocks
         * the check takes down one by one, as the arena's build does not clear them.
         */
        static Block plantTreeWithLeafThatMayDecay(Arena arena, int dx, int dz, int logs) {
            arena.block(dx, 0, dz, Material.DIRT);
            for (int dy = 1; dy <= logs; dy++) {
                arena.block(dx, dy, dz, Material.OAK_LOG);
            }
            placeLeaf(blockAt(arena, dx, logs + 1, dz), false);
            return blockAt(arena, dx, 1, dz);
        }

        /**
         * Keeps the top leaf of a tree from {@link #plantTree} alive once its trunk is cut: a spruce log beside the
         * leaf, on its outer side along +X, standing on air. A leaf beside any log stays at distance 1 and never decays
         * (LeavesBlock, the game's 26.1.2 source: distance through logs and leaves only, decay at 7), so nothing falls
         * from it by the game's dice. The log stands on air, so it is no tree's foot ({@link Tree} takes a foot only on
         * soil), and it is spruce, so it is no part of the oak.
         */
        private static void keepTopLeaf(Arena arena, int dx, int dz, int logs) {
            arena.block(dx + 1, logs + 1, dz, Material.SPRUCE_LOG);
        }

        /** The logs of the tree in the scene with room in the pack for one more log. */
        static final int ROOM_FOR_ONE_TREE = 4;
        /** The oak logs in the pack in that scene: a stack less one. */
        static final int ONE_SHORT_OF_A_STACK = 63;

        /**
         * The scene with room in the pack for exactly one more log: a 4-log oak conjured by command in the headless arena,
         * and the companion beside its owner with an iron axe, 63 oak logs and every other storage slot full of
         * cobblestone. Returns the foot of the trunk.
         */
        static Block treeWithRoomForOneMoreLog(Arena arena, ScriptedCompanionCheck check) {
            Block foot = plantTree(arena, TREE_DX, 0, ROOM_FOR_ONE_TREE);
            check.startCompanion(arena, OWNER_DX, 0);
            Inventory pack = check.companion.pack().getInventory();
            pack.addItem(new ItemStack(Material.IRON_AXE), new ItemStack(Material.OAK_LOG, ONE_SHORT_OF_A_STACK));
            while (pack.firstEmpty() >= 0) {
                pack.setItem(pack.firstEmpty(), new ItemStack(Material.COBBLESTONE, 64));
            }
            return foot;
        }

        /** How many drops the wood errand walked round to ({@link TreeDrops}); 0 for another errand. */
        int walksRound() {
            return started() instanceof GatherWood wood ? wood.walksRound() : 0;
        }

        /** The top leaf of a tree from {@link #plantTree}, found from the foot of its trunk. */
        static Block topLeaf(Block foot, int logs) {
            return foot.getRelative(0, logs, 0);
        }

        /**
         * True while the top leaf of a tree from {@link #plantTree} still stands. A check whose verdict a leaf's
         * drop could change asks it with the verdict, so that a scene whose leaf decayed, and could have dropped a
         * sapling, a stick or an apple (LeavesBlock and the oak leaves' loot table, the game's 26.1.2 source), fails
         * and says so.
         */
        static boolean topLeafStands(Block foot, int logs) {
            return topLeaf(foot, logs).getType() == Material.OAK_LEAVES;
        }

        /** A leaf block beside a log. A grown one is set to "one block from a log", as the game would have it. */
        static void placeLeaf(Block block, boolean placedByAPlayer) {
            Leaves leaf = (Leaves) Material.OAK_LEAVES.createBlockData();
            leaf.setPersistent(placedByAPlayer);
            leaf.setDistance(leaf.getMinimumDistance());
            block.setBlockData(leaf, false);
        }

        static int logsStanding(Block foot, int height) {
            int standing = 0;
            for (int dy = 0; dy < height; dy++) {
                standing += foot.getRelative(0, dy, 0).getType() == Material.OAK_LOG ? 1 : 0;
            }
            return standing;
        }

        static void removeItems(Arena arena) {
            arena.world.getNearbyEntitiesByType(Item.class, arena.at(0, 0, 0.0F), ARENA_REACH).forEach(Item::remove);
        }

        /** How many of this item lie anywhere in the arena, counting each stack by its amount. */
        static int lyingInArena(Arena arena, Material kind) {
            return arena.world.getNearbyEntitiesByType(Item.class, arena.at(0, 0, 0.0F), ARENA_REACH).stream()
                    .map(Item::getItemStack)
                    .filter(item -> item.getType() == kind)
                    .mapToInt(ItemStack::getAmount)
                    .sum();
        }

        /** Puts an item down exactly here, without the hop the game gives a dropped item. */
        static Item lay(Arena arena, Location where, ItemStack item) {
            return arena.track(arena.world.dropItem(where, item, dropped -> dropped.setVelocity(new Vector())));
        }

        static int itemsLyingNear(Block foot) {
            return foot.getWorld().getNearbyEntitiesByType(Item.class, foot.getLocation(), 6.0).size();
        }

        static int oakLogsLyingNear(Block foot) {
            return foot.getWorld().getNearbyEntitiesByType(Item.class, foot.getLocation(), 6.0).stream()
                    .map(Item::getItemStack)
                    .filter(item -> item.getType() == Material.OAK_LOG)
                    .mapToInt(ItemStack::getAmount)
                    .sum();
        }
    }

    /** One tree, felled with an iron axe or by hand: the break times, the tool in hand, the wear, the pack, the sapling. */
    private static final class FellsTree extends GatherCheck {
        private static final int LOGS = 4;
        private static final float LOG_HARDNESS = 2.0F;
        private static final float IRON_AXE_SPEED = 6.0F;
        private static final float BARE_HAND_SPEED = 1.0F;
        private final boolean withAxe;
        private final List<Integer> brokeAt = new ArrayList<>();
        private final List<Integer> reportedTicks = new ArrayList<>();
        private final List<Material> handAtBreak = new ArrayList<>();
        private Block foot;
        private int standing = LOGS;

        FellsTree(boolean withAxe) {
            this.withAxe = withAxe;
        }

        @Override
        public String id() {
            return withAxe ? "gather_wood_axe" : "gather_wood_hand";
        }

        @Override
        public String claim() {
            return "Sent to gather 4 logs " + (withAxe ? "with an iron axe in its pack" : "with no axe")
                    + ", the demo companion fells a 4-log tree in the time a player would need, holding "
                    + (withAxe ? "the axe, which wears by 1 per log" : "nothing")
                    + ", picks the logs up, replants its one sapling, holds its sword again and tells its owner";
        }

        @Override
        public int timeoutTicks() {
            return 600;
        }

        @Override
        int wanted() {
            return LOGS;
        }

        @Override
        void scene(Arena arena) {
            foot = plantTree(arena, TREE_DX, 0, LOGS);
            startCompanion(arena, OWNER_DX, 0);
            give(Material.OAK_SAPLING, 1);
            if (withAxe) {
                give(Material.IRON_AXE, 1);
            }
        }

        @Override
        void watch(Arena arena, int tick, List<String> fresh) {
            reportedTicks.addAll(breakTicks(fresh, "oak_log"));
            int now = logsStanding(foot, LOGS);
            if (now < standing) {
                brokeAt.add(tick);
                handAtBreak.add(inHand());
            }
            standing = now;
        }

        @Override
        Outcome judge(Arena arena) {
            int ruleTicks = BreakTime.ticks(BreakTime.damagePerTick(
                    LOG_HARDNESS, withAxe ? IRON_AXE_SPEED : BARE_HAND_SPEED, true, false, true));
            int expectedTicks = withAxe ? 10 : 61;
            List<Integer> gaps = new ArrayList<>();
            for (int i = 1; i < brokeAt.size(); i++) {
                gaps.add(brokeAt.get(i) - brokeAt.get(i - 1));
            }
            Material tool = withAxe ? Material.IRON_AXE : Material.AIR;
            boolean timed = ruleTicks == expectedTicks
                    && reportedTicks.equals(List.of(expectedTicks, expectedTicks, expectedTicks, expectedTicks))
                    && gaps.stream().allMatch(gap -> gap == expectedTicks + BreakTime.REST_AFTER_BLOCK + 1) && gaps.size() == LOGS - 1;
            boolean held = handAtBreak.stream().allMatch(hand -> hand == tool) && handAtBreak.size() == LOGS;
            int wear = withAxe ? axeWear() : 0;
            boolean replanted = foot.getType() == Material.OAK_SAPLING && inPack(Material.OAK_SAPLING) == 0;
            String detail = Checks.fmt("logs broke at ticks %s: %s ticks of hitting each (rule: %d), %s ticks from one log to the next; "
                            + "in hand at each break: %s; axe wear %d; %d logs in the pack; foot of the trunk is now %s, %d saplings left; "
                            + "leaves broken: %d; top leaf now %s; in hand at the end: %s; owner told: %s; log: %s",
                    brokeAt, reportedTicks, ruleTicks, gaps, handAtBreak, wear, inPack(Material.OAK_LOG), foot.getType(),
                    inPack(Material.OAK_SAPLING), timesSaid("broke oak_leaves"), topLeaf(foot, LOGS).getType(),
                    inHand(), owner.told(), log());
            return verdict(timed && held && wear == (withAxe ? LOGS : 0) && inPack(Material.OAK_LOG) == LOGS && replanted
                    && timesSaid("broke oak_leaves") == 0 && inHand() == Material.IRON_SWORD
                    && stoppedFor(GatherWood.Stop.COUNT_REACHED, LOGS) && topLeafStands(foot, LOGS), detail);
        }

        private int axeWear() {
            for (ItemStack item : pack().getContents()) {
                if (item != null && item.getType() == Material.IRON_AXE) {
                    return ((Damageable) item.getItemMeta()).getDamage();
                }
            }
            return -1;
        }
    }

    /** Each block broken costs the companion what it costs a player: 0.005 exhaustion. Walking to the tree is free. */
    private static final class BreakingCostsHunger extends GatherCheck {
        private static final int LOGS = 3;
        private static final float TOLERANCE = 0.0001F;
        private float exhaustionBefore;

        @Override
        public String id() {
            return "gather_costs_hunger";
        }

        @Override
        public String claim() {
            return "Felling a 3-log tree costs the demo companion's hunger a player's 0.005 exhaustion for each block it breaks";
        }

        @Override
        int wanted() {
            return LOGS;
        }

        @Override
        void scene(Arena arena) {
            plantTree(arena, TREE_DX, 0, LOGS);
            startCompanion(arena, OWNER_DX, 0);
            give(Material.OAK_SAPLING, 1);
            give(Material.IRON_AXE, 1);
            exhaustionBefore = companion.hunger().exhaustion();
        }

        @Override
        Outcome judge(Arena arena) {
            int broken = timesSaid("broke ");
            float charged = companion.hunger().exhaustion() - exhaustionBefore;
            float expected = broken * HungerExertion.MINE_BLOCK.exhaustion();
            String detail = Checks.fmt("blocks broken: %d; exhaustion charged: %.4f (a player's: %.4f); food level %d; log: %s",
                    broken, charged, expected, companion.hunger().foodLevel(), log());
            return verdict(broken == LOGS && Math.abs(charged - expected) < TOLERANCE, detail);
        }
    }

    /** Saplings lying by the tree are picked up, one is planted where the trunk stood, and the others are kept. */
    private static final class PicksUpAndReplants extends GatherCheck {
        private static final int LOGS = 3;
        private Block foot;

        @Override
        public String id() {
            return "gather_replants";
        }

        @Override
        public String claim() {
            return "With no sapling in its pack and three lying by the tree, the demo companion fells the tree, picks up the logs "
                    + "and the saplings, plants one where the trunk stood and keeps the other two, without breaking a leaf";
        }

        @Override
        int wanted() {
            return LOGS;
        }

        @Override
        void scene(Arena arena) {
            foot = plantTree(arena, TREE_DX, 0, LOGS);
            startCompanion(arena, OWNER_DX, 0);
            give(Material.IRON_AXE, 1);
            arena.track(arena.world.dropItem(arena.at(TREE_DX + 1, 2, 0.0F), new ItemStack(Material.OAK_SAPLING, 2)));
            arena.track(arena.world.dropItem(arena.at(TREE_DX - 1, -2, 0.0F), new ItemStack(Material.OAK_SAPLING, 1)));
        }

        @Override
        Outcome judge(Arena arena) {
            String detail = Checks.fmt("foot of the trunk is now %s; in the pack: %d saplings, %d logs; leaves broken: %d; "
                            + "items still lying by the tree: %d; top leaf now %s; log: %s",
                    foot.getType(), inPack(Material.OAK_SAPLING), inPack(Material.OAK_LOG), timesSaid("broke oak_leaves"),
                    itemsLyingNear(foot), topLeaf(foot, LOGS).getType(), log());
            return verdict(foot.getType() == Material.OAK_SAPLING && inPack(Material.OAK_SAPLING) == 2
                    && inPack(Material.OAK_LOG) == LOGS && timesSaid("broke oak_leaves") == 0 && itemsLyingNear(foot) == 0
                    && timesSaid("replanted oak_sapling") == 1 && topLeafStands(foot, LOGS), detail);
        }
    }

    /**
     * With no sapling anywhere it breaks leaves by hand until one drops. Whether one drops is the game's dice
     * (1 leaf in 20 for oak), so both endings pass: a sapling dropped and was planted, or the leaves ran out,
     * it waited the minute at the stump for a sapling to fall, and told its owner it could not replant.
     */
    private static final class TrimsForSapling extends GatherCheck {
        private static final int LOGS = 3;
        private static final int LEAF_TICKS = 6;
        private final List<Integer> leafTicks = new ArrayList<>();
        private final List<Material> handAtLeaf = new ArrayList<>();
        private final List<Block> leaves = new ArrayList<>();
        private Block foot;

        @Override
        public String id() {
            return "gather_trims_for_sapling";
        }

        @Override
        public String claim() {
            return "With no sapling to replant, the demo companion breaks the tree's leaves with an empty hand, 6 ticks each, "
                    + "until a sapling drops and is planted, or no leaf is left in reach and it has waited a minute for one";
        }

        @Override
        public int timeoutTicks() {
            return 1800;
        }

        @Override
        int wanted() {
            return LOGS;
        }

        @Override
        void scene(Arena arena) {
            // Its own spruce logs keep every leaf; the one plantTree adds would stand on top of its +X side leaf.
            foot = plantTreeWithLeafThatMayDecay(arena, TREE_DX, 0, LOGS);
            leaves.add(blockAt(arena, TREE_DX, LOGS + 1, 0));
            // A spruce log on the outer side of each leaf: a leaf beside any log stays at distance 1 and never decays, so no sapling
            // falls before the companion trims (LeavesBlock, the game's 26.1.2 source: distance through logs and leaves only, decay at 7).
            arena.block(TREE_DX, LOGS + 2, 0, Material.SPRUCE_LOG);
            for (int[] side : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                Block leaf = blockAt(arena, TREE_DX + side[0], LOGS, side[1]);
                placeLeaf(leaf, false);
                leaves.add(leaf);
                arena.block(TREE_DX + 2 * side[0], LOGS, 2 * side[1], Material.SPRUCE_LOG);
            }
            startCompanion(arena, OWNER_DX, 0);
            give(Material.IRON_AXE, 1);
        }

        @Override
        void watch(Arena arena, int tick, List<String> fresh) {
            List<Integer> broken = breakTicks(fresh, "oak_leaves");
            leafTicks.addAll(broken);
            broken.forEach(leaf -> handAtLeaf.add(inHand()));
        }

        @Override
        Outcome judge(Arena arena) {
            int leavesLeft = (int) leaves.stream().filter(leaf -> leaf.getType() == Material.OAK_LEAVES).count();
            int saplingsPickedUp = pickedUp("oak_sapling");
            boolean pickedSapling = saplingsPickedUp > 0;
            boolean planted = foot.getType() == Material.OAK_SAPLING;
            boolean byHand = handAtLeaf.stream().allMatch(hand -> hand == Material.AIR);
            boolean timed = leafTicks.stream().allMatch(ticks -> ticks == LEAF_TICKS);
            String detail = Checks.fmt("%d of %d leaves broken by the companion, ticks of hitting each: %s, in hand: %s; "
                            + "leaves left: %d; a sapling dropped and was picked up: %b (%d picked up); planted: %b;"
                            + " %d logs in the pack; owner told: %s; log: %s",
                    leafTicks.size(), leaves.size(), leafTicks, handAtLeaf, leavesLeft, pickedSapling, saplingsPickedUp,
                    planted, inPack(Material.OAK_LOG), owner.told(), log());
            boolean waitedAndSaidSo = timesSaid("waiting up to 60 seconds for oak_sapling to fall") == 1
                    && lastTold().endsWith(" They could not replant the oak at " + place(foot) + ": no sapling fell.");
            return verdict(!leafTicks.isEmpty() && timed && byHand && planted == pickedSapling
                    && (planted || (leavesLeft == 0 && waitedAndSaidSo)) && inPack(Material.OAK_LOG) == LOGS, detail);
        }
    }

    /** It finishes the tree it started and then stops, leaving the next tree alone. */
    private static final class StopsAtCount extends GatherCheck {
        private static final int LOGS = 3;
        private static final int FAR_TREE_DX = 6;
        private Block nearFoot;
        private Block farFoot;

        @Override
        public String id() {
            return "gather_stops_at_count";
        }

        @Override
        public String claim() {
            return "Asked for 2 logs with two 3-log trees in range, the demo companion fells the nearer tree whole, "
                    + "stops with 3 logs, leaves the other tree alone and tells its owner";
        }

        @Override
        int wanted() {
            return 2;
        }

        @Override
        void scene(Arena arena) {
            nearFoot = plantTree(arena, 0, 0, LOGS);
            farFoot = plantTree(arena, FAR_TREE_DX, 0, LOGS);
            startCompanion(arena, OWNER_DX, 0);
            give(Material.IRON_AXE, 1);
            give(Material.OAK_SAPLING, 1);
        }

        @Override
        Outcome judge(Arena arena) {
            int nearStanding = logsStanding(nearFoot, LOGS);
            int farStanding = logsStanding(farFoot, LOGS);
            String detail = Checks.fmt("asked for 2; nearer tree: %d of 3 logs standing; further tree: %d of 3 standing; "
                            + "%d logs in the pack; owner told: %s; log: %s",
                    nearStanding, farStanding, inPack(Material.OAK_LOG), owner.told(), log());
            return verdict(nearStanding == 0 && farStanding == LOGS && inPack(Material.OAK_LOG) == LOGS
                    && stoppedFor(GatherWood.Stop.COUNT_REACHED, LOGS), detail);
        }
    }

    /**
     * With room for one more log it takes one, picks it up, and stops, the rest of the tree unbroken and nothing left
     * lying. Where the log's drop lands is the game's chance; one that lands behind the trunk, which it cannot walk
     * through, it walks round to (known issue HAL-DEF-10; {@link FetchesADropBesideTheTrunk} puts the drop there). So
     * nothing of any kind may lie by the tree, and no oak log anywhere in the arena.
     */
    private static final class StopsWhenPackFull extends GatherCheck {
        private Block foot;

        @Override
        public String id() {
            return "gather_stops_pack_full";
        }

        @Override
        public String claim() {
            return "With room in its pack for exactly one more log, the demo companion fills that room and no more, stops "
                    + "with the rest of the tree unbroken and tells its owner its pack is full, and then the owner's long line"
                    + " with its name in front, leaving nothing lying";
        }

        @Override
        int wanted() {
            return ROOM_FOR_ONE_TREE;
        }

        @Override
        void scene(Arena arena) {
            foot = treeWithRoomForOneMoreLog(arena, this);
        }

        @Override
        Outcome judge(Arena arena) {
            int standing = logsStanding(foot, ROOM_FOR_ONE_TREE);
            String detail = Checks.fmt("%d of 4 logs still there; %d logs in the pack (63 before); left lying by its stop line:"
                            + " %d; items lying by the tree: %d, oak logs in the arena: %d; said it left one: %d time(s); walks"
                            + " round: %d; owner told: %s; log: %s",
                    standing, inPack(Material.OAK_LOG), leftLyingAsToldAtTheStop(), itemsLyingNear(foot),
                    lyingInArena(arena, Material.OAK_LOG), timesSaid("left "), walksRound(), owner.told(), log());
            return verdict(inPack(Material.OAK_LOG) == ONE_SHORT_OF_A_STACK + 1 && standing == ROOM_FOR_ONE_TREE - 1
                    && itemsLyingNear(foot) == 0 && lyingInArena(arena, Material.OAK_LOG) == 0 && timesSaid("left ") == 0
                    && stoppedFor(GatherWood.Stop.PACK_FULL, 1, 0, List.of(), List.of(HEARD_LONG)), detail);
        }
    }

    /**
     * Puts the first oak log's drop of a tree down, at rest, on the tick it appears, on the line from the companion
     * through the trunk's middle, a given distance from that middle: past the trunk if positive, on the companion's side
     * if negative. The game's drop is the same item, moved, so where it lies is not the game's chance and no other drop is
     * left to land. It reads where it put the drop along that line, and how far across that is from the companion.
     */
    static final class DropOnTheLine {
        /** Half a block: the trunk's column ends this far from its middle, so a drop further along is past it. */
        static final double PAST_THE_TRUNK = 0.5;
        private static final double NEAR_THE_TRUNK = 2.5;
        private final double fromTheTrunk;
        private boolean broken;
        private Item drop;
        private double companionAlong = Double.NaN;
        private double dropAlong = Double.NaN;
        private double fromTheCompanion = Double.NaN;

        DropOnTheLine(double fromTheTrunk) {
            this.fromTheTrunk = fromTheTrunk;
        }

        /** Called every tick with the tick's new lines; once the first log has broken, it puts its drop down. */
        void watch(Arena arena, Block foot, Location companionAt, List<String> fresh) {
            broken |= !GatherCheck.breakTicks(fresh, "oak_log").isEmpty();
            if (!broken || drop != null) {
                return;
            }
            Location trunk = foot.getLocation().add(0.5, 0.0, 0.5);
            drop = arena.world.getNearbyEntitiesByType(Item.class, trunk.clone().add(0.0, 0.5, 0.0), NEAR_THE_TRUNK,
                    item -> item.getItemStack().getType() == Material.OAK_LOG).stream().findFirst().orElse(null);
            if (drop != null) {
                Vector along = trunk.clone().subtract(companionAt).toVector().setY(0).normalize();
                companionAlong = companionAt.clone().subtract(trunk).toVector().dot(along);
                drop.teleport(trunk.clone().add(along.clone().multiply(fromTheTrunk)));
                drop.setVelocity(new Vector());
                dropAlong = drop.getLocation().subtract(trunk).toVector().dot(along);
                fromTheCompanion = FollowSteering.horizontalDistance(companionAt, drop.getLocation());
            }
        }

        /** Where the companion stood along the line through the trunk's middle when the drop was put: NaN before. */
        double companionAlong() {
            return companionAlong;
        }

        /** Where the drop was put along that line: NaN before. */
        double dropAlong() {
            return dropAlong;
        }

        /** How far across the drop was put from the companion: NaN before. */
        double fromTheCompanion() {
            return fromTheCompanion;
        }
    }

    /**
     * The scene of {@link StopsWhenPackFull}, room in the pack for one more log, with the first log's drop put down by
     * {@link DropOnTheLine}: one block behind the trunk's middle, on the side away from where the companion stands, or
     * three blocks in front of it, on its own side and beyond its pickup's reach. With the foot log cut, the logs above it
     * begin a block over the floor, so a body has no room in the trunk's column ({@link BlockTerrain}): a drop behind the
     * trunk is walked round to (HAL-DEF-10), and one in front is walked to straight, which the errand's count of walks
     * round tells apart. Either way it is picked up, nothing is left lying, and the rest of the tree stands.
     */
    private static final class FetchesADropBesideTheTrunk extends GatherCheck {
        /** Behind: the middle of the column past the trunk's. */
        private static final double BEHIND_THE_TRUNK = 1.0;
        /** In front: far enough from where the companion stands, about a block short of the trunk, to need a walk. */
        private static final double IN_FRONT_OF_THE_TRUNK = -3.0;
        private final boolean behind;
        private final DropOnTheLine drop;
        private Block foot;

        FetchesADropBesideTheTrunk(boolean behind) {
            this.behind = behind;
            this.drop = new DropOnTheLine(behind ? BEHIND_THE_TRUNK : IN_FRONT_OF_THE_TRUNK);
        }

        @Override
        public String id() {
            return behind ? "gather_walks_round_to_a_drop_behind_the_trunk" : "gather_fetches_a_drop_in_front_of_the_trunk";
        }

        @Override
        public String claim() {
            return "With room in its pack for exactly one more log and that log's drop lying " + (behind
                    ? "behind the trunk, which it cannot walk through, the demo companion walks round the trunk to it"
                    : "in front of the trunk, on its own side and beyond its reach, the demo companion walks straight to it")
                    + ", picks it up, leaves nothing lying and stops with the rest of the tree unbroken, telling its owner"
                    + " its pack is full and then the owner's long line with its name in front";
        }

        @Override
        int wanted() {
            return ROOM_FOR_ONE_TREE;
        }

        @Override
        void scene(Arena arena) {
            foot = treeWithRoomForOneMoreLog(arena, this);
        }

        @Override
        void watch(Arena arena, int tick, List<String> fresh) {
            drop.watch(arena, foot, body().getLocation(), fresh);
        }

        @Override
        Outcome judge(Arena arena) {
            boolean placed = drop.companionAlong() < -DropOnTheLine.PAST_THE_TRUNK && (behind
                    ? drop.dropAlong() > DropOnTheLine.PAST_THE_TRUNK
                    : drop.dropAlong() < -DropOnTheLine.PAST_THE_TRUNK && drop.fromTheCompanion() > TreeDrops.PICKUP_CERTAIN_REACH);
            int standing = logsStanding(foot, ROOM_FOR_ONE_TREE);
            String detail = Checks.fmt("the companion stood %.2f along the line through the trunk's middle when the drop was"
                            + " put %.2f along it, %.2f from the companion; walks round: %d; %d of 4 logs still there; %d logs in"
                            + " the pack (63 before); picked up: %d; oak logs lying by the tree: %d, in the arena: %d; said it left"
                            + " one: %d time(s); owner told: %s; log: %s",
                    drop.companionAlong(), drop.dropAlong(), drop.fromTheCompanion(), walksRound(), standing,
                    inPack(Material.OAK_LOG), pickedUp("oak_log"), oakLogsLyingNear(foot), lyingInArena(arena, Material.OAK_LOG),
                    timesSaid("left 1 oak_log it could not get to"), owner.told(), log());
            return verdict(placed && walksRound() == (behind ? 1 : 0) && pickedUp("oak_log") == 1
                    && inPack(Material.OAK_LOG) == ONE_SHORT_OF_A_STACK + 1 && standing == ROOM_FOR_ONE_TREE - 1
                    && oakLogsLyingNear(foot) == 0 && lyingInArena(arena, Material.OAK_LOG) == 0 && timesSaid("left ") == 0
                    && stoppedFor(GatherWood.Stop.PACK_FULL, 1, 0, List.of(), List.of(HEARD_LONG)), detail);
        }
    }

    /**
     * The owner's follow order while it walks round to a drop it has found no way to. The scene of
     * {@link StopsWhenPackFull} with the first log's drop put one block behind the trunk ({@link DropOnTheLine}), in a
     * pocket walled two blocks high on its other sides, so the walk round to it finds no way and stands; the order comes on
     * the first tick it stands so, walking round with no way, before the drop's 80 ticks run out. Following then
     * starts afresh from where it stands: the errand is set aside, it comes to its owner, and it does not tell them it
     * cannot find a way to them, which was the walk round's "no way" to the drop (known issue HAL-DEF-10).
     */
    private static final class FollowsFromAWalkRound extends ScriptedCompanionCheck {
        private static final int START_AT = 5;
        private static final int WALL_HEIGHT = 2;
        private static final double BEHIND_THE_TRUNK = 1.0;
        /** Ticks after the order to judge: time enough to walk 7 blocks, and one search's wait of 40 ticks. */
        private static final int VERDICT_AFTER = 120;
        private final DropOnTheLine drop = new DropOnTheLine(BEHIND_THE_TRUNK);
        private Block foot;
        private GatherWood errand;
        private int orderAt = -1;
        private boolean noWayAtOrder;

        @Override
        public String id() {
            return "gather_follow_in_a_walk_round_comes_to_the_owner";
        }

        @Override
        public String claim() {
            return "Sent to follow while it walks round to a drop behind a trunk that it has found no way to, the demo"
                    + " companion sets the errand aside and comes to its owner, and does not tell them it cannot find a way"
                    + " to them";
        }

        @Override
        public int timeoutTicks() {
            return 500;
        }

        @Override
        public void start(Arena arena) {
            GatherCheck.removeItems(arena);
            foot = GatherCheck.treeWithRoomForOneMoreLog(arena, this);
            int pocketDx = GatherCheck.TREE_DX + 1;
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    boolean trunkOrPocket = dz == 0 && dx <= 0;
                    for (int dy = 1; dy <= WALL_HEIGHT && !trunkOrPocket; dy++) {
                        arena.block(pocketDx + dx, dy, dz, Material.STONE);
                    }
                }
            }
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == START_AT) {
                errand = new GatherWood(GatherCheck.ROOM_FOR_ONE_TREE);
                companion.start(errand);
            }
            if (errand == null) {
                return null;
            }
            drop.watch(arena, foot, body().getLocation(), fresh);
            if (orderAt < 0 && errand.walksRound() > 0 && companion.steering().hasNoWay()) {
                orderAt = tick;
                noWayAtOrder = true;
                companion.order(Stance.Order.FOLLOW);
            }
            if (orderAt < 0 || tick < orderAt + VERDICT_AFTER) {
                return null;
            }
            double fromOwner = FollowSteering.horizontalDistance(body().getLocation(), owner.location());
            boolean toldNoWay = owner.told().stream().anyMatch(line -> line.contains("cannot find a way"));
            String detail = Checks.fmt("the drop put %.2f along the line through the trunk's middle; the order at tick %d, the"
                            + " walk round then with no way: %b; %.2f blocks from its owner %d ticks later; said no way to its"
                            + " owner: %d time(s); told the owner no way: %b; owner told: %s; log: %s",
                    drop.dropAlong(), orderAt, noWayAtOrder, fromOwner, VERDICT_AFTER, timesSaid("no way to its owner"),
                    toldNoWay, owner.told(), log());
            GatherCheck.removeItems(arena);
            return verdict(drop.dropAlong() > DropOnTheLine.PAST_THE_TRUNK && noWayAtOrder
                    && timesSaid("errand shelved: gather wood") == 1 && fromOwner <= FollowSteering.STOP_DISTANCE + 1.0
                    && timesSaid("no way to its owner") == 0 && !toldNoWay, detail);
        }
    }

    /**
     * A grown leaf at head height that only the body's side meets (known issue HAL-DEF-13). The scene of {@link
     * StopsWhenPackFull}, room in the pack for one more log, so that one log is cut and fetched and the rest of the
     * tree stands. On the tick that log breaks, its drop is put down some 1.7 across from the trunk's row, and the body
     * on the same line, 3 blocks before it, facing it. The body's side then reaches {@code reachesOver} into the next
     * column, where the leaf stands a column ahead; the middle's line meets nothing. A second leaf stands at least 0.4
     * from the body's other side, and must still be there at the end. Both leaves are not persistent, as {@link
     * Tree#isGrownLeaf} wants, and each has a spruce log on top of it, over the body's head, so that it does not decay
     * ({@link #keepTopLeaf} says why).
     *
     * <p>Two scenes: the side reaches 0.1 over, and by a hair, 0.0005. The game stops a body at a block it reaches over
     * by more than 1.0E-7 (VoxelShape.collideX, the game's source), so the hair stops it as the 0.1 does. Nothing moves
     * it off that line: a push sideways of under 0.003 is taken away each tick (LivingEntity, the same source).
     *
     * <p>On code before the mend the body should stall and give the drop up after 80 ticks, and the line that says so
     * names the leaf it is pressed against. It then cuts another log and may meet the leaf on that walk, so the leaf's
     * state at the end tells nothing about the stall.
     */
    private static final class BreaksALeafOnlyItsSideMeets extends GatherCheck {
        private static final double BODY_DX = -1.0;
        /** Where the body's side just touches the leaf's column: its edge, -1.5, less half the body's width. */
        private static final double ONLY_TOUCHING_DZ = -1.5 - 0.3;
        private static final double DROP_DX = 2.0;
        private static final int LEAF_DX = 0;
        private static final int LEAF_DY = 2;
        private static final int LEAF_DZ = -1;
        private static final int NEAR_MISS_DZ = -3;
        private static final double NEAR_THE_TRUNK = 2.5;
        /** How much of what its side reaches over the body or the drop may be off its place or its line. */
        private static final double OFF_BY_SHARE = 0.2;
        private final String id;
        private final double reachesOver;
        private final double offByAtMost;
        /** The line the body walks to the drop, across from the trunk's row. */
        private final double rowDz;
        private Block foot;
        private Block leaf;
        private Block nearMiss;
        private boolean broken;
        private boolean staged;
        private boolean putInPlace;
        private double lineZ;
        /** The farthest the body was from its line while the leaf stood and the drop was not given up. */
        private double offTheLine;

        BreaksALeafOnlyItsSideMeets(String id, double reachesOver) {
            this.id = id;
            this.reachesOver = reachesOver;
            this.offByAtMost = reachesOver * OFF_BY_SHARE;
            this.rowDz = ONLY_TOUCHING_DZ + reachesOver;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public String claim() {
            return "With a grown leaf at head height in the column ahead that only the side of its body meets, by "
                    + Checks.fmt("%.4f", reachesOver) + " of a block, and a drop straight ahead, the demo companion"
                    + " breaks that leaf, picks the drop up and gives up on nothing, and leaves a leaf out of"
                    + " the width of its body standing";
        }

        @Override
        int wanted() {
            return ROOM_FOR_ONE_TREE;
        }

        @Override
        void scene(Arena arena) {
            foot = treeWithRoomForOneMoreLog(arena, this);
            leaf = leafUnderALog(arena, LEAF_DZ);
            nearMiss = leafUnderALog(arena, NEAR_MISS_DZ);
        }

        /** A grown leaf at head height in the row's column {@link #LEAF_DX}, and a spruce log on top of it. */
        private Block leafUnderALog(Arena arena, int dz) {
            Block placed = blockAt(arena, LEAF_DX, LEAF_DY, dz);
            placeLeaf(placed, false);
            arena.block(LEAF_DX, LEAF_DY + 1, dz, Material.SPRUCE_LOG);
            return placed;
        }

        @Override
        void watch(Arena arena, int tick, List<String> fresh) {
            broken |= !breakTicks(fresh, "oak_log").isEmpty();
            if (staged && leaf.getType() == Material.OAK_LEAVES && timesSaid("gave up on a drop") == 0) {
                offTheLine = Math.max(offTheLine, Math.abs(body().getLocation().getZ() - lineZ));
            }
            if (!broken || staged) {
                return;
            }
            Location trunk = foot.getLocation().add(0.5, 0.0, 0.5);
            Item drop = arena.world.getNearbyEntitiesByType(Item.class, trunk.add(0.0, 0.5, 0.0), NEAR_THE_TRUNK,
                    item -> item.getItemStack().getType() == Material.OAK_LOG).stream().findFirst().orElse(null);
            if (drop != null) {
                Location dropAt = arena.at(DROP_DX, rowDz, 0.0F);
                Location bodyAt = arena.at(BODY_DX, rowDz, Arena.FACING_PLUS_X);
                putInPlace = drop.teleport(dropAt) && body().teleport(bodyAt)
                        && FollowSteering.horizontalDistance(drop.getLocation(), dropAt) <= offByAtMost
                        && FollowSteering.horizontalDistance(body().getLocation(), bodyAt) <= offByAtMost;
                drop.setVelocity(new Vector());
                lineZ = bodyAt.getZ();
                staged = true;
            }
        }

        @Override
        Outcome judge(Arena arena) {
            int standing = logsStanding(foot, ROOM_FOR_ONE_TREE);
            boolean leafBroken = timesSaid("broke oak_leaves by hand") == 1 && leaf.getType() == Material.AIR;
            String detail = Checks.fmt("body and drop put in place: %b, on the line z %.4f, body off it by at most"
                            + " %.5f (%.5f asked); the leaf its side meets at %d %d %d is now %s (%s); the leaf out of"
                            + " its width is now %s; leaves broken by the companion: %d; logs of the tree still there:"
                            + " %d of 4; oak logs picked up: %d, in the pack: %d (63 before), lying in the arena: %d;"
                            + " it left a drop: %d time(s); walks round: %d; log: %s",
                    putInPlace, lineZ, offTheLine, offByAtMost, leaf.getX(), leaf.getY(), leaf.getZ(),
                    leaf.getType(), leafBroken ? "broken by the companion" : "not broken by the companion",
                    nearMiss.getType(), timesSaid("broke oak_leaves"), standing, pickedUp("oak_log"),
                    inPack(Material.OAK_LOG), lyingInArena(arena, Material.OAK_LOG), timesSaid("left "), walksRound(),
                    log());
            return verdict(putInPlace && offTheLine <= offByAtMost && leafBroken
                    && nearMiss.getType() == Material.OAK_LEAVES
                    && standing == ROOM_FOR_ONE_TREE - 1 && pickedUp("oak_log") == 1
                    && inPack(Material.OAK_LOG) == ONE_SHORT_OF_A_STACK + 1
                    && lyingInArena(arena, Material.OAK_LOG) == 0 && timesSaid("left ") == 0
                    && timesSaid("gave up on a drop") == 0 && walksRound() == 0, detail);
        }

        /** The leaves and the logs on top of them are taken down, so that they do not stay in the world. */
        @Override
        void tidyUp(Arena arena) {
            for (int dz : new int[] {LEAF_DZ, NEAR_MISS_DZ}) {
                arena.block(LEAF_DX, LEAF_DY, dz, Material.AIR);
                arena.block(LEAF_DX, LEAF_DY + 1, dz, Material.AIR);
            }
        }
    }

    /**
     * The straight way to a drop reads no chunk that is not loaded and loads none: its game side's question, whether a
     * cell is closed by something solid ({@code TreeDrops.isSolidButForLeaves}), called directly, as the straight-way
     * judgement calls it, for the feet cell of a held floor 400 blocks from the arena (conjured by command,
     * {@link HeldArea}), once the floor's chunk has been let go and has unloaded. It answers closed, and the chunk is
     * still not loaded; the floor held again and its chunk loaded, the same cell, with air at both heights, answers open.
     * Staged as {@code demo_join_search_reads_no_unloaded_chunk_and_loads_none} is.
     */
    private static final class StraightWayReadsNoUnloadedChunk implements Check {
        private final List<String> wrong = new ArrayList<>();
        private HeldArea area;
        private Cell cell;
        private int letGoAt = -1;
        private int askedAt = -1;
        private int heldAgainAt = -1;
        private String firstAnswer = "";

        @Override
        public String id() {
            return "gather_straight_way_reads_no_unloaded_chunk_and_loads_none";
        }

        @Override
        public String claim() {
            return "The straight way to a drop counts a cell in a chunk that is not loaded as closed, and asking loads no"
                    + " chunk; the chunk loaded again, an open cell there is open";
        }

        @Override
        public int timeoutTicks() {
            return HeldArea.UNLOAD_WITHIN + FloorCount.FULL_WITHIN + 20;
        }

        @Override
        public void start(Arena arena) {
            area = HeldArea.at(arena, HeldArea.FAR);
            Location feet = area.place();
            cell = new Cell(feet.getBlockX(), feet.getBlockY(), feet.getBlockZ());
            area.letGo();
            letGoAt = 0;
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (askedAt < 0) {
                if (area.isFull()) {
                    return tick > HeldArea.UNLOAD_WITHIN ? finish(Outcome.fail("the floor's chunk never unloaded")) : null;
                }
                boolean closed = TreeDrops.isSolidButForLeaves(new BlockTerrain(arena.world), arena.world, cell);
                boolean loadedAfter = area.isFull();
                firstAnswer = Checks.fmt("unloaded %d ticks after it was let go; the cell answered %s; the chunk loaded"
                        + " afterwards: %s", tick - letGoAt, closed ? "closed" : "open", loadedAfter ? "yes" : "no");
                if (!closed || loadedAfter) {
                    wrong.add(firstAnswer);
                }
                askedAt = tick;
                area.hold();
                heldAgainAt = tick;
                return null;
            }
            if (!area.isFull()) {
                return tick > heldAgainAt + FloorCount.FULL_WITHIN
                        ? finish(Outcome.fail("the floor never loaded again; " + firstAnswer)) : null;
            }
            boolean closedWhenLoaded = TreeDrops.isSolidButForLeaves(new BlockTerrain(arena.world), arena.world, cell);
            if (closedWhenLoaded) {
                wrong.add("held again, the cell over the floor answered closed");
            }
            String done = Checks.fmt("%s; held again, loaded %d ticks later, the cell over the floor answered %s",
                    firstAnswer, tick - heldAgainAt, closedWhenLoaded ? "closed" : "open");
            return finish(wrong.isEmpty() ? Outcome.pass(done) : Outcome.fail("wrong: " + String.join("; ", wrong)));
        }

        private Outcome finish(Outcome outcome) {
            area.putBack();
            return outcome;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return finish(Outcome.fail("timed out; wrong so far: " + wrong + "; " + firstAnswer));
        }

        @Override
        public void onThrow(Arena arena) {
            if (area != null) {
                area.putBack();
            }
        }
    }

    /**
     * With its pack full it stops and tells its owner (E-06, row 7; player heuristic K4), so it starts no log on
     * room that a drop still falling may take. The pack has room for exactly two
     * more logs, and the 4-log tree is conjured by command in the headless arena (rule R11).
     *
     * <p>Nothing here is left to the game's dice. The check itself takes the first log's drop, on the tick it
     * appears, into a pocket walled off beside the tree, which the companion cannot walk into: it gives that drop
     * up. Every other drop appears where the game puts a block's drop, at most a quarter block off the block's
     * middle, with an upward push of 0.2 ({@code Block.popResource} and {@code ItemEntity}, the game's 26.1.2
     * source). So the second log's drop, held down by the log above it, never rises more than 2 blocks above the
     * foot, the height up to which a drop counts as lying, and is counted every run; the third log's drop appears
     * more than 2 blocks up and is still above that height when the hand is free again 6 ticks later, every run.
     * A companion that judged the room then would start the fourth log on room the third log's drop is about to
     * take.
     */
    private static final class NoLogWhileADropFalls extends GatherCheck {
        private static final int LOGS = 4;
        private static final int TWO_SHORT_OF_A_STACK = 62;
        private static final int POCKET_DX = TREE_DX + 3;
        private static final int WALL_HEIGHT = 2;
        private static final double NEAR_THE_TRUNK = 2.5;
        private final List<UUID> moved = new ArrayList<>();
        private Block foot;
        private Location pocket;

        @Override
        public String id() {
            return "gather_no_log_while_a_drop_falls";
        }

        @Override
        public String claim() {
            return "With room in its pack for exactly two more logs and its first log's drop out of reach, the demo companion"
                    + " gives that drop up, does not start a log while the drop of the one before is still falling, picks"
                    + " up the two logs that fit and stops with its pack full and the last log of the tree standing, telling"
                    + " its owner its stop line and then the owner's long line with its name in front";
        }

        @Override
        public int timeoutTicks() {
            return 900;
        }

        @Override
        int wanted() {
            return LOGS;
        }

        @Override
        void scene(Arena arena) {
            foot = plantTree(arena, TREE_DX, 0, LOGS);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    for (int dy = 1; dy <= WALL_HEIGHT && (dx != 0 || dz != 0); dy++) {
                        arena.block(POCKET_DX + dx, dy, dz, Material.STONE);
                    }
                }
            }
            pocket = arena.at(POCKET_DX, 0, 0.0F);
            startCompanion(arena, OWNER_DX, 0);
            give(Material.IRON_AXE, 1);
            give(Material.OAK_LOG, TWO_SHORT_OF_A_STACK);
            while (pack().firstEmpty() >= 0) {
                pack().setItem(pack().firstEmpty(), new ItemStack(Material.COBBLESTONE, 64));
            }
        }

        /** On the tick the first log breaks, its drop is put down in the pocket, at rest. */
        @Override
        void watch(Arena arena, int tick, List<String> fresh) {
            if (!moved.isEmpty() || breakTicks(fresh, "oak_log").isEmpty()) {
                return;
            }
            Location trunk = foot.getLocation().add(0.5, 0.5, 0.5);
            for (Item drop : arena.world.getNearbyEntitiesByType(Item.class, trunk, NEAR_THE_TRUNK,
                    item -> item.getItemStack().getType() == Material.OAK_LOG)) {
                drop.teleport(pocket);
                drop.setVelocity(new Vector());
                moved.add(drop.getUniqueId());
            }
        }

        @Override
        Outcome judge(Arena arena) {
            int standing = logsStanding(foot, LOGS);
            String toOwner = "Ranger has stopped gathering wood: their pack is full. They picked up 2 logs. They cut 1"
                    + " more that they had to leave lying. They left 1 log standing in a tree they cut.";
            String detail = Checks.fmt("drops the check put out of reach: %d; %d of 4 logs still standing; %d logs in the pack (62"
                            + " before); %d oak logs lying in the arena; said it left one: %d time(s); walks round: %d; owner told:"
                            + " %s; log: %s",
                    moved.size(), standing, inPack(Material.OAK_LOG), lyingInArena(arena, Material.OAK_LOG),
                    timesSaid("left 1 oak_log it could not get to"), walksRound(), owner.told(), log());
            return verdict(moved.size() == 1 && standing == 1 && inPack(Material.OAK_LOG) == TWO_SHORT_OF_A_STACK + 2
                    && lyingInArena(arena, Material.OAK_LOG) == 1 && timesSaid("left 1 oak_log it could not get to") == 1
                    && stoppedFor(GatherWood.Stop.PACK_FULL, 2, 1, List.of(), List.of(HEARD_LONG))
                    && owner.told().equals(List.of(toOwner, HEARD_LONG)), detail);
        }
    }

    /**
     * With its pack full it stops and tells its owner whether or not a log still stands (E-06, row 7; player
     * heuristic K4). The pack, filled by command, has room for exactly the two logs of a 2-log oak
     * conjured by command in the headless arena, and none for a sapling: the log that fills the pack is the tree's
     * last, and no sapling it could plant fits. Nothing is left to the game's dice: each log's drop lands within
     * walking reach of the stump once the tree is down, and the stop comes before any leaf is broken.
     */
    private static final class StopsWhenTheLastLogFillsThePack extends GatherCheck {
        private static final int LOGS = 2;
        private static final int TWO_SHORT_OF_A_STACK = 62;
        private Block foot;

        @Override
        public String id() {
            return "gather_stops_pack_full_tree_down";
        }

        @Override
        public String claim() {
            return "With room in its pack for exactly the two logs of a 2-log oak and none for a sapling, the demo companion"
                    + " fells the tree, picks both logs up and stops with its pack full, breaking no leaf and waiting for no"
                    + " sapling, and tells its owner its stop line and then the owner's long line with its name in front";
        }

        @Override
        int wanted() {
            return 2 * LOGS;
        }

        @Override
        void scene(Arena arena) {
            foot = plantTree(arena, TREE_DX, 0, LOGS);
            startCompanion(arena, OWNER_DX, 0);
            give(Material.IRON_AXE, 1);
            give(Material.OAK_LOG, TWO_SHORT_OF_A_STACK);
            while (pack().firstEmpty() >= 0) {
                pack().setItem(pack().firstEmpty(), new ItemStack(Material.COBBLESTONE, 64));
            }
        }

        @Override
        Outcome judge(Arena arena) {
            String toOwner = "Ranger has stopped gathering wood: their pack is full. They picked up 2 logs.";
            String detail = Checks.fmt("%d of 2 logs still standing; %d logs in the pack (62 before); %d oak logs lying in the"
                            + " arena; leaves broken: %d; said it was waiting for a sapling: %d time(s); foot now %s; owner"
                            + " told: %s; log: %s",
                    logsStanding(foot, LOGS), inPack(Material.OAK_LOG), lyingInArena(arena, Material.OAK_LOG),
                    timesSaid("broke oak_leaves"), timesSaid("waiting up to"), foot.getType(), owner.told(), log());
            return verdict(logsStanding(foot, LOGS) == 0 && inPack(Material.OAK_LOG) == TWO_SHORT_OF_A_STACK + LOGS
                    && lyingInArena(arena, Material.OAK_LOG) == 0 && timesSaid("broke oak_leaves") == 0
                    && timesSaid("waiting up to") == 0 && stoppedFor(GatherWood.Stop.PACK_FULL, LOGS, 0, List.of(), List.of(HEARD_LONG))
                    && owner.told().equals(List.of(toOwner, HEARD_LONG))
                    // The ending's reason and tally are the stop line's words, the owner's full-pack line no part of them.
                    && started().ending().equals(new ErrandEnding(EventDetail.ReasonCode.PACK_FULL, "their pack is full",
                            "They picked up 2 logs.")), detail + "; ending: " + started().ending());
        }
    }

    /**
     * A drop that never lands is one it cannot get to: when the wait for it runs out it gives it up, says so, and
     * judges the room again without it, so it does not stop as pack full with room in its pack (E-06, row 7). The
     * pack, filled by command, has room for exactly one more log; the 2-log oak is conjured by command in the
     * headless arena (rule R11).
     *
     * <p>Nothing is left to the game's dice. On the tick the first log breaks, the check takes its drop and holds it
     * still in the air, 3.5 blocks up and 2 blocks to the side of the trunk, with no gravity and no motion: above the
     * height at which a drop counts as lying, out of the companion's pickup reach, and never on the ground. The
     * second log's drop lands by the stump with nothing over it, once the tree is down.
     */
    private static final class GivesUpADropThatNeverLands extends GatherCheck {
        private static final int LOGS = 2;
        private static final int ONE_SHORT_OF_A_STACK = 63;
        private static final int HOLD_DZ = 2;
        private static final double HOLD_HEIGHT = 3.5;
        private static final double NEAR_THE_TRUNK = 2.5;
        private static final String GAVE_UP = "left 1 oak_log it could not get to";
        /**
         * The wait for a falling drop: 40 ticks, 2 seconds ({@code TreeDrops.FALL_BUDGET}, Hallonia's own number). Written
         * out here and not read from the code, so that a shorter wait fails this check.
         */
        private static final int ALLOWANCE = 40;
        private Block foot;
        private Item held;
        private int heldAt = -1;
        private int gaveUpAt = -1;

        @Override
        public String id() {
            return "gather_gives_up_a_drop_that_never_lands";
        }

        @Override
        public String claim() {
            return "With room in its pack for exactly one more log and its first log's drop held in the air, the demo companion"
                    + " waits for the drop, gives it up when the wait runs out and says so, cuts the second log into the room"
                    + " left, picks it up and stops with its pack full, reporting the held log as left lying in its stop"
                    + " line, and then tells the owner's long line with its name in front";
        }

        @Override
        int wanted() {
            return 2 * LOGS;
        }

        @Override
        void scene(Arena arena) {
            foot = plantTree(arena, TREE_DX, 0, LOGS);
            startCompanion(arena, OWNER_DX, 0);
            give(Material.IRON_AXE, 1);
            give(Material.OAK_LOG, ONE_SHORT_OF_A_STACK);
            while (pack().firstEmpty() >= 0) {
                pack().setItem(pack().firstEmpty(), new ItemStack(Material.COBBLESTONE, 64));
            }
        }

        /** On the tick the first log breaks, its drop is held still in the air. The tick it is given up is noted. */
        @Override
        void watch(Arena arena, int tick, List<String> fresh) {
            if (gaveUpAt < 0 && fresh.contains(GAVE_UP)) {
                gaveUpAt = tick;
            }
            if (held != null || breakTicks(fresh, "oak_log").isEmpty()) {
                return;
            }
            Location trunk = foot.getLocation().add(0.5, 0.5, 0.5);
            for (Item drop : arena.world.getNearbyEntitiesByType(Item.class, trunk, NEAR_THE_TRUNK,
                    item -> item.getItemStack().getType() == Material.OAK_LOG)) {
                drop.setGravity(false);
                drop.teleport(arena.at(TREE_DX, HOLD_DZ, 0.0F).add(0.0, HOLD_HEIGHT, 0.0));
                drop.setVelocity(new Vector());
                held = drop;
                heldAt = tick;
            }
        }

        /**
         * The wait begins on the first tick the hand is free after the log breaks. The check holds the drop on the tick
         * the log breaks; the hand then rests {@link BreakTime#REST_AFTER_BLOCK} ticks, and on the tick after those the
         * choice finds the held drop falling and the room short, and starts to wait. {@code TreeDrops.waitForFalling}
         * waits on {@link #ALLOWANCE} ticks in a row from then and gives the drop up on the tick after them. So the
         * give-up comes no earlier than this many ticks after the drop was held.
         */
        private static int earliestGiveUp() {
            return BreakTime.REST_AFTER_BLOCK + 1 + ALLOWANCE;
        }

        @Override
        Outcome judge(Arena arena) {
            boolean stillHeld = held != null && held.isValid() && !held.isOnGround();
            String toOwner = "Ranger has stopped gathering wood: their pack is full. They picked up 1 log. They cut 1"
                    + " more that they had to leave lying.";
            int waited = heldAt < 0 || gaveUpAt < 0 ? -1 : gaveUpAt - heldAt;
            String detail = Checks.fmt("drop held in the air: %b, still there: %b; given up %d ticks after it was held (no"
                            + " earlier than %d allowed); %d of 2 logs still standing; %d logs in the pack"
                            + " (63 before); said it left one: %d time(s); owner told: %s; log: %s",
                    held != null, stillHeld, waited, earliestGiveUp(), logsStanding(foot, LOGS), inPack(Material.OAK_LOG),
                    timesSaid("left 1 oak_log it could not get to"), owner.told(), log());
            return verdict(stillHeld && waited >= earliestGiveUp()
                    && logsStanding(foot, LOGS) == 0 && inPack(Material.OAK_LOG) == ONE_SHORT_OF_A_STACK + 1
                    && timesSaid("left 1 oak_log it could not get to") == 1 && timesSaid("left ") == 1
                    && stoppedFor(GatherWood.Stop.PACK_FULL, 1, 1, List.of(), List.of(HEARD_LONG))
                    && owner.told().equals(List.of(toOwner, HEARD_LONG)), detail);
        }
    }

    /**
     * Setting off for another tree needs room for a log: with the tree down and replanted and no room left in its pack,
     * it stops as pack full where it stands (E-06, row 7). The pack, filled by command, holds two saplings in one slot,
     * so that planting one frees no slot, and has room for exactly the two logs of the nearer of two 2-log oaks, both
     * conjured by command in the headless arena (rule R11).
     * Nothing is left to the game's dice: both drops land by the stump with nothing over them once the tree is down, so
     * the tree's last log fills the pack every run, and the further oak is always there to set off for.
     */
    private static final class StopsAfterReplantingWithAFullPack extends GatherCheck {
        private static final int LOGS = 2;
        private static final int TWO_SHORT_OF_A_STACK = 62;
        private static final int FAR_TREE_DX = 6;
        private static final int SAPLINGS = 2;
        private Block nearFoot;
        private Block farFoot;
        private Location atReplant;
        private Location atStop;

        @Override
        public String id() {
            return "gather_stops_after_replanting_pack_full";
        }

        @Override
        public String claim() {
            return "With two saplings in its pack and room for exactly the two logs of the nearer of two 2-log oaks, the demo"
                    + " companion fells that oak, picks up both logs, replants it, and stops with its pack full where it stands,"
                    + " without setting off for the other oak, and tells its owner its stop line and then the owner's long line"
                    + " with its name in front";
        }

        @Override
        int wanted() {
            return 2 * LOGS;
        }

        @Override
        void scene(Arena arena) {
            nearFoot = plantTree(arena, 0, 0, LOGS);
            farFoot = plantTree(arena, FAR_TREE_DX, 0, LOGS);
            startCompanion(arena, OWNER_DX, 0);
            give(Material.IRON_AXE, 1);
            give(Material.OAK_SAPLING, SAPLINGS);
            give(Material.OAK_LOG, TWO_SHORT_OF_A_STACK);
            while (pack().firstEmpty() >= 0) {
                pack().setItem(pack().firstEmpty(), new ItemStack(Material.COBBLESTONE, 64));
            }
        }

        @Override
        void watch(Arena arena, int tick, List<String> fresh) {
            if (atReplant == null && fresh.stream().anyMatch(line -> line.startsWith(GatherWood.REPLANTED_PREFIX + "oak_sapling"))) {
                atReplant = body().getLocation();
            }
            if (atStop == null && fresh.stream().anyMatch(line -> line.startsWith(GatherStop.stoppedPrefix(GatherStop.GATHER_WORD)))) {
                atStop = body().getLocation();
            }
        }

        @Override
        Outcome judge(Arena arena) {
            double moved = atReplant == null || atStop == null ? -1.0 : FollowSteering.horizontalDistance(atReplant, atStop);
            String toOwner = "Ranger has stopped gathering wood: their pack is full. They picked up 2 logs.";
            String detail = Checks.fmt("nearer oak: %d of 2 logs standing, foot now %s; further oak: %d of 2 standing; %d logs in"
                            + " the pack (62 before), %d saplings (2 before); set off for a tree: %d time(s); moved %.2f blocks between"
                            + " replanting and stopping; owner told: %s; log: %s",
                    logsStanding(nearFoot, LOGS), nearFoot.getType(), logsStanding(farFoot, LOGS), inPack(Material.OAK_LOG),
                    inPack(Material.OAK_SAPLING), timesSaid("going to the"), moved, owner.told(), log());
            return verdict(logsStanding(nearFoot, LOGS) == 0 && nearFoot.getType() == Material.OAK_SAPLING
                    && inPack(Material.OAK_SAPLING) == SAPLINGS - 1 && logsStanding(farFoot, LOGS) == LOGS
                    && inPack(Material.OAK_LOG) == TWO_SHORT_OF_A_STACK + LOGS && timesSaid("going to the") == 1
                    && moved >= 0.0 && moved < 0.5 && stoppedFor(GatherWood.Stop.PACK_FULL, LOGS, 0, List.of(), List.of(HEARD_LONG))
                    && owner.told().equals(List.of(toOwner, HEARD_LONG)), detail);
        }
    }

    /**
     * Replanting needs no room, so it comes first; what it cannot carry decides only how the errand ends after that.
     * A birch log lies by a 2-log oak, put down at rest by the check; the pack, filled by command, holds two saplings in
     * one slot, so that planting one frees no slot, and has no room for a birch log. With the count met by the oak's
     * last log it replants and ends on the count. With the count not met and room for one more oak log, it replants
     * and ends as pack full, for the birch log it would fetch and cannot carry (E-06, row 7).
     *
     * <p>Nothing is left to the game's dice: both oak drops land by the stump with nothing over it once the tree is
     * down, the top leaf is kept from decaying ({@link #plantTree}), and the birch log lies where the check put it.
     * The oak is conjured by command in the headless arena (rule R11).
     */
    private static final class ReplantsBeforeItEnds extends GatherCheck {
        private static final int LOGS = 2;
        private static final int SAPLINGS = 2;
        private static final int STRAY_DZ = -2;
        private final boolean countMet;
        private Block foot;
        private int oakLogsBefore;

        ReplantsBeforeItEnds(boolean countMet) {
            this.countMet = countMet;
        }

        @Override
        public String id() {
            return countMet ? "gather_replants_then_count_reached" : "gather_replants_then_pack_full";
        }

        @Override
        public String claim() {
            return "With a birch log lying by a 2-log oak that its full pack has no room for, two saplings in its pack and "
                    + (countMet ? "the count met by the oak's last log" : "the count not met")
                    + ", the demo companion fells the oak, picks up both logs, replants the stump and only then ends, "
                    + (countMet ? "on the count" : "with its pack full") + ", leaving the birch log lying"
                    + (countMet ? "" : ", and tells its owner its stop line and then the owner's long line with its name"
                            + " in front");
        }

        @Override
        int wanted() {
            return countMet ? LOGS : 2 * LOGS;
        }

        @Override
        void scene(Arena arena) {
            foot = plantTree(arena, TREE_DX, 0, LOGS);
            lay(arena, arena.at(TREE_DX, STRAY_DZ, 0.0F), new ItemStack(Material.BIRCH_LOG));
            startCompanion(arena, OWNER_DX, 0);
            // Count met: room for exactly the oak's two logs. Count not met: room for one more, so that only the
            // birch log, and not the want of room for another oak log, can end it as pack full.
            oakLogsBefore = 64 - LOGS - (countMet ? 0 : 1);
            give(Material.IRON_AXE, 1);
            give(Material.OAK_SAPLING, SAPLINGS);
            give(Material.OAK_LOG, oakLogsBefore);
            while (pack().firstEmpty() >= 0) {
                pack().setItem(pack().firstEmpty(), new ItemStack(Material.COBBLESTONE, 64));
            }
        }

        @Override
        Outcome judge(Arena arena) {
            GatherWood.Stop why = countMet ? GatherWood.Stop.COUNT_REACHED : GatherWood.Stop.PACK_FULL;
            String toOwner = "Ranger has stopped gathering wood: "
                    + (countMet ? "they have the logs you asked for" : "their pack is full") + ". They picked up 2 logs.";
            List<String> toldAfter = countMet ? List.of() : List.of(HEARD_LONG);
            String detail = Checks.fmt("%d of 2 oak logs standing, foot now %s; %d oak logs in the pack (%d before), %d saplings"
                            + " (2 before); birch logs lying: %d, in the pack: %d; owner told: %s; log: %s",
                    logsStanding(foot, LOGS), foot.getType(), inPack(Material.OAK_LOG), oakLogsBefore,
                    inPack(Material.OAK_SAPLING), lyingInArena(arena, Material.BIRCH_LOG), inPack(Material.BIRCH_LOG),
                    owner.told(), log());
            return verdict(logsStanding(foot, LOGS) == 0 && foot.getType() == Material.OAK_SAPLING
                    && inPack(Material.OAK_SAPLING) == SAPLINGS - 1 && inPack(Material.OAK_LOG) == oakLogsBefore + LOGS
                    && lyingInArena(arena, Material.BIRCH_LOG) == 1 && inPack(Material.BIRCH_LOG) == 0
                    && timesSaid("replanted oak_sapling") == 1 && timesSaid("going to the") == 1
                    && stoppedFor(why, LOGS, 0, List.of(), toldAfter)
                    && owner.told().equals(countMet ? List.of(toOwner) : List.of(toOwner, HEARD_LONG)), detail);
        }
    }

    /** Logs that are not a tree are left alone: a post with no leaves, a log not on soil, a log under leaves a player placed. */
    private static final class StopsWithNoTree extends GatherCheck {
        private final List<Block> notTrees = new ArrayList<>();

        @Override
        public String id() {
            return "gather_stops_no_tree";
        }

        @Override
        public String claim() {
            return "With only a bare log post, a log on stone under a leaf, and a log under a leaf a player placed in range, "
                    + "the demo companion breaks none of them, stops at once and tells its owner there is no tree";
        }

        @Override
        public int timeoutTicks() {
            return 60;
        }

        @Override
        int wanted() {
            return 4;
        }

        @Override
        void scene(Arena arena) {
            // Three blocks or more apart, so that no leaf here could be taken for the crown of the next one.
            arena.block(0, 0, -3, Material.DIRT);
            arena.block(0, 1, -3, Material.OAK_LOG);
            arena.block(0, 2, -3, Material.OAK_LOG);
            arena.block(3, 1, 3, Material.OAK_LOG);
            placeLeaf(blockAt(arena, 3, 2, 3), false);
            arena.block(5, 0, 0, Material.DIRT);
            arena.block(5, 1, 0, Material.OAK_LOG);
            placeLeaf(blockAt(arena, 5, 2, 0), true);
            notTrees.addAll(List.of(blockAt(arena, 0, 1, -3), blockAt(arena, 0, 2, -3), blockAt(arena, 3, 1, 3), blockAt(arena, 5, 1, 0)));
            startCompanion(arena, OWNER_DX, 0);
            give(Material.IRON_AXE, 1);
        }

        @Override
        Outcome judge(Arena arena) {
            long standing = notTrees.stream().filter(log -> log.getType() == Material.OAK_LOG).count();
            String detail = Checks.fmt("%d of 4 logs still there; %d logs in the pack; owner told: %s; log: %s",
                    standing, inPack(Material.OAK_LOG), owner.told(), log());
            return verdict(standing == notTrees.size() && inPack(Material.OAK_LOG) == 0
                    && stoppedFor(GatherWood.Stop.NO_TREE, 0), detail);
        }
    }

    /**
     * Its owner walks off while it walks to the tree, before it has cut anything: with nothing half done it stops,
     * holds its sword again and follows. In the middle of a tree it would set the job aside instead
     * ({@code triage_owner_far_mid_tree}).
     */
    private static final class StopsWhenOwnerLeaves extends GatherCheck {
        private static final int LOGS = 4;
        private static final double OWNER_STARTS_DX = -2.0;
        private static final double OWNER_LEAVES_TO_DX = -12.0;
        private static final int FAR_TREE_DX = 8;
        private Block foot;
        private double fromOwnerAtStop = -1.0;
        private int stoppedLogs = -1;
        private boolean left;

        @Override
        public String id() {
            return "gather_stops_owner_far";
        }

        @Override
        public String claim() {
            return "When its owner walks more than 16 blocks away while it walks to a tree and has cut nothing, the demo"
                    + " companion stops, tells its owner, holds its sword again and follows";
        }

        @Override
        int wanted() {
            return LOGS;
        }

        @Override
        int ticksAfterFinish() {
            return 20;
        }

        @Override
        void scene(Arena arena) {
            foot = plantTree(arena, FAR_TREE_DX, 0, LOGS);
            startCompanion(arena, OWNER_STARTS_DX, 0);
        }

        @Override
        void watch(Arena arena, int tick, List<String> fresh) {
            if (!left && fresh.stream().anyMatch(line -> line.startsWith(GatherWood.GOING_TO_THE_PREFIX + "oak tree"))) {
                left = true;
                owner.moveTo(arena.at(OWNER_LEAVES_TO_DX, 0, Arena.FACING_PLUS_X));
            }
            if (fresh.stream().anyMatch(line -> line.startsWith(GatherStop.stoppedPrefix(GatherStop.GATHER_WORD)))) {
                fromOwnerAtStop = FollowSteering.horizontalDistance(body().getLocation(), owner.location());
                stoppedLogs = logsStanding(foot, LOGS);
            }
        }

        @Override
        Outcome judge(Arena arena) {
            double fromOwnerNow = FollowSteering.horizontalDistance(body().getLocation(), owner.location());
            String detail = Checks.fmt("stopped %.1f blocks from its owner with %d of 4 logs still there; 20 ticks later %.1f blocks "
                            + "from its owner, holding %s; owner told: %s; log: %s",
                    fromOwnerAtStop, stoppedLogs, fromOwnerNow, inHand(), owner.told(), log());
            return verdict(fromOwnerAtStop > WorkArea.LEASH && stoppedLogs == LOGS && logsStanding(foot, LOGS) == LOGS
                    && fromOwnerNow < fromOwnerAtStop - 1.0 && inHand() == Material.IRON_SWORD
                    && timesSaid("errand shelved") == 0 && stoppedFor(GatherWood.Stop.OWNER_FAR, 0, 0), detail);
        }
    }

    /** A zombie comes for it after the first log: it fights with its sword, then goes back and finishes the tree. */
    private static final class ResumesAfterFight extends GatherCheck {
        private static final int LOGS = 4;
        private static final int ZOMBIE_DX = TREE_DX + 8;
        private Block foot;
        private Zombie zombie;
        private int strikes;
        private boolean swordOnEveryStrike = true;
        private int logsCutBeforeFight;
        private int logsCutAfterFight;

        @Override
        public String id() {
            return "gather_resumes_after_fight";
        }

        @Override
        public String claim() {
            return "When a zombie comes for it after its first log, the demo companion puts the axe away, kills the zombie "
                    + "with its sword, walks back to the tree and fells the rest";
        }

        @Override
        public int timeoutTicks() {
            return 900;
        }

        @Override
        int wanted() {
            return LOGS;
        }

        @Override
        void scene(Arena arena) {
            foot = plantTree(arena, TREE_DX, 0, LOGS);
            startCompanion(arena, OWNER_DX, 0);
            give(Material.IRON_AXE, 1);
            give(Material.OAK_SAPLING, 1);
        }

        @Override
        void watch(Arena arena, int tick, List<String> fresh) {
            int cutNow = breakTicks(fresh, "oak_log").size();
            if (zombie == null) {
                logsCutBeforeFight += cutNow;
                if (cutNow > 0) {
                    zombie = arena.mob(Zombie.class, ZOMBIE_DX, 0);
                    HuntCompanionGoal.attachTo(zombie);
                }
                return;
            }
            logsCutAfterFight += zombie.isDead() ? cutNow : 0;
            for (String line : fresh) {
                if (line.startsWith(Fight.STRUCK_PREFIX)) {
                    strikes++;
                    swordOnEveryStrike &= inHand() == Material.IRON_SWORD;
                }
            }
        }

        @Override
        Outcome judge(Arena arena) {
            String detail = Checks.fmt("%d log(s) cut before the zombie came; %d strikes, sword in hand on every one: %b; zombie dead: %b; "
                            + "%d logs cut after it died; %d logs in the pack, %d of 4 still standing; health %.1f; log: %s",
                    logsCutBeforeFight, strikes, swordOnEveryStrike, zombie.isDead(), logsCutAfterFight,
                    inPack(Material.OAK_LOG), logsStanding(foot, LOGS), body().getHealth(), log());
            return verdict(logsCutBeforeFight == 1 && strikes >= 1 && swordOnEveryStrike && zombie.isDead()
                    && logsCutAfterFight >= 1 && inPack(Material.OAK_LOG) == LOGS && logsStanding(foot, LOGS) == 0
                    && stoppedFor(GatherWood.Stop.COUNT_REACHED, LOGS), detail);
        }
    }

    /** Hurt after its first log, it stops to eat, the food stays in its hand until it is eaten, and it then finishes the tree. */
    private static final class ResumesAfterMeal extends GatherCheck {
        private static final int LOGS = 4;
        private static final double HURT_TO = 9.0;
        private Block foot;
        private boolean hurt;
        private boolean eating;
        private boolean foodStayedInHand = true;
        private int logsCutWhileEating;

        @Override
        public String id() {
            return "gather_resumes_after_meal";
        }

        @Override
        public String claim() {
            return "Hurt after its first log, the demo companion stops felling to eat, keeps the food in its hand "
                    + "until each piece is eaten, and then fells the rest of the tree";
        }

        @Override
        public int timeoutTicks() {
            return 700;
        }

        @Override
        int wanted() {
            return LOGS;
        }

        @Override
        void scene(Arena arena) {
            foot = plantTree(arena, TREE_DX, 0, LOGS);
            startCompanion(arena, OWNER_DX, 0);
            give(Material.OAK_SAPLING, 1);
        }

        @Override
        void watch(Arena arena, int tick, List<String> fresh) {
            int cutNow = breakTicks(fresh, "oak_log").size();
            if (!hurt && cutNow > 0) {
                hurt = true;
                body().setHealth(HURT_TO);
                return;
            }
            for (String line : fresh) {
                eating = line.startsWith(Meal.EATING_PREFIX)
                        || (eating && !line.startsWith(Meal.ATE_PREFIX) && !line.startsWith(Meal.STOPPED_EATING));
            }
            if (eating) {
                foodStayedInHand &= inHand() == Material.BREAD;
                logsCutWhileEating += cutNow;
            }
        }

        @Override
        Outcome judge(Arena arena) {
            int started = timesSaid("eating");
            int eaten = timesSaid("ate ");
            String detail = Checks.fmt("meals started: %d, eaten: %d; food stayed in its hand through each: %b; logs cut while eating: %d; "
                            + "health %.1f; %d logs in the pack, %d of 4 still standing; in hand at the end: %s;"
                            + " top leaf now %s; log: %s",
                    started, eaten, foodStayedInHand, logsCutWhileEating, body().getHealth(), inPack(Material.OAK_LOG),
                    logsStanding(foot, LOGS), inHand(), topLeaf(foot, LOGS).getType(), log());
            return verdict(started >= 1 && eaten == started && foodStayedInHand && logsCutWhileEating == 0
                    && inPack(Material.OAK_LOG) == LOGS && logsStanding(foot, LOGS) == 0
                    && inHand() == Material.IRON_SWORD && topLeafStands(foot, LOGS), detail);
        }
    }

    /**
     * A trunk short enough to take, with a branch higher than a player can reach from the ground: cutting the
     * logs in reach would leave the branch hanging, so it leaves the whole tree standing and tells its owner
     * why, once. The tree is conjured by command in the headless arena (rule R11: built to be tested on).
     */
    private static final class LeavesWhatItCannotReach extends GatherCheck {
        private static final int TRUNK = 6;
        /** The trunk's 6 logs and one branch log beside the top of the trunk and one higher. */
        private static final int LOGS = TRUNK + 1;
        /** From anywhere within 1.5 blocks of the trunk, eyes 1.62 up reach the sixth log and not the branch. */
        private static final int IN_REACH = 6;
        private Block foot;
        private Block branch;

        @Override
        public String id() {
            return "gather_out_of_reach";
        }

        @Override
        public String claim() {
            return "At an oak with a trunk of 6 logs and a branch above them, 7 logs of which it can reach 6 from the ground, "
                    + "the demo companion cuts nothing, logs and tells its owner once that it left the tree standing and why, "
                    + "and stops because no tree is left";
        }

        @Override
        int wanted() {
            return LOGS;
        }

        @Override
        void scene(Arena arena) {
            // Its branch log takes the block plantTree's spruce log would take, and keeps the leaf itself.
            foot = plantTreeWithLeafThatMayDecay(arena, TREE_DX, 0, TRUNK);
            branch = foot.getRelative(1, TRUNK, 0);
            branch.setType(Material.OAK_LOG, false);
            startCompanion(arena, OWNER_DX, 0);
            give(Material.IRON_AXE, 1);
            give(Material.OAK_SAPLING, 1);
        }

        @Override
        Outcome judge(Arena arena) {
            int standing = logsStanding(foot, TRUNK) + (branch.getType() == Material.OAK_LOG ? 1 : 0);
            String logLine = "left the oak tree at " + place(foot) + " standing: " + LOGS + " logs, " + IN_REACH
                    + " in reach from the ground";
            String toOwner = "Ranger left the oak at " + place(foot) + " standing: it has " + LOGS + " logs and "
                    + "Ranger can reach " + IN_REACH + " from the ground. They only take a tree they can take whole.";
            String stopLine = "Ranger has stopped gathering wood: there is no tree they can cut within "
                    + (int) WorkArea.SEARCH_RANGE + " blocks of you. They picked up 0 logs.";
            String detail = Checks.fmt("%d of %d logs still standing; logs broken: %d; said it left the tree: %d time(s); "
                            + "%d logs in the pack; owner told: %s; log: %s",
                    standing, LOGS, timesSaid("broke oak_log"), timesSaid(logLine), inPack(Material.OAK_LOG), owner.told(), log());
            return verdict(standing == LOGS && timesSaid("broke ") == 0 && timesSaid(logLine) == 1
                    && inPack(Material.OAK_LOG) == 0 && lastTold().equals(stopLine)
                    && stoppedFor(GatherWood.Stop.NO_TREE, 0, 0, List.of(toOwner)), detail);
        }

        /**
         * What this check put above the roof is taken down here, so that it does not stay in the world, which is kept
         * from run to run, until an arena is next built at this place and clears it ({@link Arena}).
         */
        @Override
        void tidyUp(Arena arena) {
            for (int dy = 0; dy <= TRUNK + 1; dy++) {
                foot.getRelative(0, dy, 0).setType(Material.AIR, false);
            }
            branch.setType(Material.AIR, false);
        }
    }

    /**
     * The owner's rule of 2026-12-05: a trunk of 7 logs or more is kept, one of 6 or less may be taken. Two oaks,
     * both conjured by command in the headless arena (rule R11): the nearer has a trunk of 7, the further one of 6.
     * It leaves the nearer standing, says why once, and fells the other.
     */
    private static final class KeepsTallTrees extends GatherCheck {
        private static final int TALL = 7;
        private static final int SHORT = 6;
        private static final int SHORT_DX = 7;
        private static final int SHORT_DZ = 3;
        private Block tallFoot;
        private Block shortFoot;

        @Override
        public String id() {
            return "gather_keeps_tall_trees";
        }

        @Override
        public String claim() {
            return "With an oak whose trunk is 7 logs tall nearer and one of 6 further, the demo companion leaves the tall one "
                    + "standing, tells its owner once that trees of 7 or more are kept, and fells the short one whole";
        }

        @Override
        public int timeoutTicks() {
            return 900;
        }

        @Override
        int wanted() {
            return SHORT;
        }

        @Override
        void scene(Arena arena) {
            tallFoot = plantTree(arena, TREE_DX, 0, TALL);
            shortFoot = plantTree(arena, SHORT_DX, SHORT_DZ, SHORT);
            startCompanion(arena, OWNER_DX, 0);
            give(Material.IRON_AXE, 1);
            give(Material.OAK_SAPLING, 1);
        }

        @Override
        Outcome judge(Arena arena) {
            int tallStanding = logsStanding(tallFoot, TALL);
            int shortStanding = logsStanding(shortFoot, SHORT);
            int logsAsItems = inPack(Material.OAK_LOG) + lyingInArena(arena, Material.OAK_LOG);
            String logLine = "left the oak tree at " + place(tallFoot) + " standing: trunk " + TALL + " logs tall, kept";
            String toOwner = "Ranger left the oak at " + place(tallFoot) + " standing: its trunk is " + TALL
                    + " logs tall, and trees of 7 or more are kept.";
            String detail = Checks.fmt("tall oak: %d of %d logs standing; short oak: %d of %d standing, foot now %s; %d oak logs in "
                            + "the pack or lying; said it left the tall one: %d time(s); owner told: %s; log: %s",
                    tallStanding, TALL, shortStanding, SHORT, shortFoot.getType(), logsAsItems, timesSaid(logLine),
                    owner.told(), log());
            return verdict(tallStanding == TALL && shortStanding == 0 && logsAsItems == SHORT
                    && shortFoot.getType() == Material.OAK_SAPLING && timesSaid(logLine) == 1
                    && owner.told().size() == 2 && owner.told().getFirst().equals(toOwner), detail);
        }

        /**
         * What this check put above the roof is taken down here, so that it does not stay in the world, which is kept
         * from run to run, until an arena is next built at this place and clears it ({@link Arena}).
         */
        @Override
        void tidyUp(Arena arena) {
            for (int dy = 0; dy <= TALL + 1; dy++) {
                tallFoot.getRelative(0, dy, 0).setType(Material.AIR, false);
                shortFoot.getRelative(0, dy, 0).setType(Material.AIR, false);
            }
        }
    }

    /**
     * A tree the game grew itself, crown and all, and not one stacked up by a check, on the arena's flat floor with
     * nothing round it: every log that falls can be walked to, so every log must end in the pack, and none may be given
     * up on the way, one it picks up later included (known issue HAL-DEF-13). Two places out of its reach are the
     * game's chance and not ruled out by the scene: a log at rest on a leaf too high for its hand, and one still
     * falling after the wait. Either fails the check, as a log left lying or given up; in the 948 server starts kept
     * from 2026-12-27 to 2027-01-01 neither happened. Its leaves decay while the companion works and drop what the
     * game's dice say, so what it gives up of other kinds is in the detail only.
     */
    private static final class FellsGameGrownTree extends GatherCheck {
        private static final long SEED = 20261204L;
        private static final int CROWN_REACH = 3;
        private static final int ROOF_DY = 5;
        private static final int TALLEST = 14;
        private Block foot;
        private boolean grew;
        private int trunkLogs;
        private int leavesGrown;

        @Override
        public String id() {
            return "gather_game_grown_tree";
        }

        @Override
        public String claim() {
            return "Asked for every log of an oak that the game grew, the demo companion fells its whole trunk from the ground "
                    + "and replants it; every log is in its pack, none is left lying or given up on the way, and it"
                    + " says it has the logs";
        }

        @Override
        public int timeoutTicks() {
            return 900;
        }

        @Override
        int wanted() {
            return trunkLogs;
        }

        @Override
        void scene(Arena arena) {
            arena.block(TREE_DX, 0, 0, Material.DIRT);
            forEachCrownColumn((dx, dz) -> arena.block(TREE_DX + dx, ROOF_DY, dz, Material.AIR));
            foot = blockAt(arena, TREE_DX, 1, 0);
            grew = arena.world.generateTree(foot.getLocation(), new Random(SEED), TreeType.TREE);
            trunkLogs = logsStanding(foot, TALLEST);
            leavesGrown = countLeaves();
            startCompanion(arena, OWNER_DX, 0);
            give(Material.IRON_AXE, 1);
            give(Material.OAK_SAPLING, 1);
        }

        @Override
        Outcome judge(Arena arena) {
            int inPack = inPack(Material.OAK_LOG);
            int lying = lyingInArena(arena, Material.OAK_LOG);
            String detail = Checks.fmt("the game grew a tree: %b, trunk %d logs high, %d leaves; logs still standing: %d; "
                            + "%d logs in the pack, %d left lying; foot of the trunk is now %s; leaves broken by the companion: %d; "
                            + "drops it gave up on: %d, of logs: %d; walks round: %d; owner told: %s; log: %s",
                    grew, trunkLogs, leavesGrown, logsStanding(foot, TALLEST), inPack, lying, foot.getType(),
                    timesSaid("broke oak_leaves"), timesSaid("left "), oakLogDropsGivenUp(), walksRound(), owner.told(),
                    log());
            return verdict(grew && trunkLogs >= 4 && leavesGrown > 0 && logsStanding(foot, TALLEST) == 0
                    && inPack == trunkLogs && lying == 0 && oakLogDropsGivenUp() == 0
                    && foot.getType() == Material.OAK_SAPLING
                    && stoppedFor(GatherWood.Stop.COUNT_REACHED, trunkLogs), detail);
        }

        /**
         * The crown stands above the arena's roof. It is taken down here, so that it does not stay in the world, which is
         * kept from run to run, until an arena is next built at this place and clears it ({@link Arena}).
         */
        @Override
        void tidyUp(Arena arena) {
            forEachCrownColumn((dx, dz) -> {
                for (int dy = 0; dy < TALLEST; dy++) {
                    foot.getRelative(dx, dy, dz).setType(Material.AIR, false);
                }
            });
        }

        private int countLeaves() {
            int[] leaves = {0};
            forEachCrownColumn((dx, dz) -> {
                for (int dy = 0; dy < TALLEST; dy++) {
                    leaves[0] += Tag.LEAVES.isTagged(foot.getRelative(dx, dy, dz).getType()) ? 1 : 0;
                }
            });
            return leaves[0];
        }

        private static void forEachCrownColumn(Column each) {
            for (int dx = -CROWN_REACH; dx <= CROWN_REACH; dx++) {
                for (int dz = -CROWN_REACH; dz <= CROWN_REACH; dz++) {
                    each.at(dx, dz);
                }
            }
        }

        /** One column of blocks, by its offset from the trunk. */
        private interface Column {
            void at(int dx, int dz);
        }
    }

    /**
     * A stick it cannot get to lies nearer than the logs. It fetches the logs first, gives up on the stick
     * alone after 4 seconds, and still comes back with every log.
     */
    private static final class FetchesLogsBeforeOtherDrops extends GatherCheck {
        private static final int LOGS = 3;
        private static final int POCKET_DX = TREE_DX + 3;
        private static final int WALL_HEIGHT = 2;
        private Block foot;

        @Override
        public String id() {
            return "gather_logs_before_other_drops";
        }

        @Override
        public String claim() {
            return "With a stick lying walled in near the tree, the demo companion picks up all the logs it cut, "
                    + "gives up on the stick alone, says so once, and reports the logs it was asked for";
        }

        @Override
        int wanted() {
            return LOGS;
        }

        @Override
        void scene(Arena arena) {
            foot = plantTree(arena, TREE_DX, 0, LOGS);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    for (int dy = 1; dy <= WALL_HEIGHT && (dx != 0 || dz != 0); dy++) {
                        arena.block(POCKET_DX + dx, dy, dz, Material.STONE);
                    }
                }
            }
            lay(arena, arena.at(POCKET_DX, 0, 0.0F), new ItemStack(Material.STICK));
            startCompanion(arena, OWNER_DX, 0);
            give(Material.IRON_AXE, 1);
            give(Material.OAK_SAPLING, 1);
        }

        @Override
        Outcome judge(Arena arena) {
            String detail = Checks.fmt("%d logs in the pack, %d left lying; sticks in the pack: %d, still lying: %d; "
                            + "said it left the stick: %d time(s); walks round: %d; top leaf now %s; log: %s",
                    inPack(Material.OAK_LOG), lyingInArena(arena, Material.OAK_LOG), inPack(Material.STICK),
                    lyingInArena(arena, Material.STICK), timesSaid("left 1 stick it could not get to"), walksRound(),
                    topLeaf(foot, LOGS).getType(), log());
            return verdict(inPack(Material.OAK_LOG) == LOGS && lyingInArena(arena, Material.OAK_LOG) == 0
                    && inPack(Material.STICK) == 0 && lyingInArena(arena, Material.STICK) == 1
                    && timesSaid("left 1 stick it could not get to") == 1 && timesSaid("left ") == 1
                    && stoppedFor(GatherWood.Stop.COUNT_REACHED, LOGS) && topLeafStands(foot, LOGS), detail);
        }
    }

    /** A drop resting on a grown leaf beside the trunk: it breaks that leaf, and the drop falls to where it can be picked up. */
    private static final class BringsDownADropOnALeaf extends GatherCheck {
        private static final int LOGS = 3;
        private static final int LEAF_DY = 3;
        private Block perch;

        @Override
        public String id() {
            return "gather_drop_on_leaf";
        }

        @Override
        public String claim() {
            return "With a stick resting on a leaf of the tree, out of walking reach, the demo companion breaks that one leaf "
                    + "with an empty hand and picks the stick up from the ground";
        }

        @Override
        int wanted() {
            return LOGS;
        }

        @Override
        void scene(Arena arena) {
            plantTree(arena, TREE_DX, 0, LOGS);
            perch = blockAt(arena, TREE_DX, LEAF_DY, 1);
            placeLeaf(perch, false);
            // A leaf with no log near it decays at random once the trunk is cut, and the stick then falls by
            // itself. A log of another kind beside it keeps it alive, and is neither this tree nor a tree.
            arena.block(TREE_DX, LEAF_DY, 2, Material.SPRUCE_LOG);
            ItemStack placed = new ItemStack(Material.STICK);
            placed.editMeta(meta -> meta.customName(Component.text("the stick on the leaf")));
            lay(arena, perch.getLocation().add(0.5, 1.0, 0.5), placed);
            startCompanion(arena, OWNER_DX, 0);
            give(Material.IRON_AXE, 1);
            give(Material.OAK_SAPLING, 1);
        }

        /** The stick this check put on the leaf has a name, so that a stick the broken leaf drops is not taken for it. */
        private int placedSticksInPack() {
            int named = 0;
            for (ItemStack item : pack().getContents()) {
                named += item != null && item.getType() == Material.STICK && item.getItemMeta().hasCustomName() ? item.getAmount() : 0;
            }
            return named;
        }

        @Override
        Outcome judge(Arena arena) {
            String detail = Checks.fmt("the leaf under the stick is now %s; leaves broken by the companion: %d; sticks in the pack: %d, "
                            + "still lying: %d; %d logs in the pack; log: %s",
                    perch.getType(), timesSaid("broke oak_leaves"), inPack(Material.STICK), lyingInArena(arena, Material.STICK),
                    inPack(Material.OAK_LOG), log());
            // The placed stick itself has to be in the pack. A broken leaf drops a stick of its own about one time
            // in fifty, so more sticks than that one are allowed.
            return verdict(perch.getType() == Material.AIR && timesSaid("broke oak_leaves by hand") == 1
                    && timesSaid("broke oak_leaves") == 1 && placedSticksInPack() == 1 && inPack(Material.OAK_LOG) == LOGS
                    && timesSaid("left ") == 0 && stoppedFor(GatherWood.Stop.COUNT_REACHED, LOGS), detail);
        }
    }

    /**
     * What other plugins hear of a companion's block changes: the event of its owner's breaking or placing, one per
     * block, which they can cancel, and none in the companion's own name (issue 511).
     */
    private static final class AsksBeforeItChangesABlock extends GatherCheck implements Listener {
        private static final int LOGS = 2;
        private static final int ALLOWED_DX = 0;
        private static final int REFUSED_DX = 5;
        private Block allowedFoot;
        private Block refusedFoot;
        private JudgesOwnersBlocks plugin;
        private int destroyEvents;
        private int dropEvents;

        @Override
        public String id() {
            return "gather_asks_before_block_change";
        }

        @Override
        public String claim() {
            return "The demo companion raises one block-break event, of a class of its own, for each block it breaks"
                    + " and one "
                    + "block-place event for each it plants, all in its owner's name and none in its own, and leaves"
                    + " alone a "
                    + "tree where a plugin cancels the event";
        }

        @Override
        int wanted() {
            return 2 * LOGS;
        }

        @Override
        void scene(Arena arena) {
            allowedFoot = plantTree(arena, ALLOWED_DX, 0, LOGS);
            refusedFoot = plantTree(arena, REFUSED_DX, 0, LOGS);
            startCompanion(arena, OWNER_DX, 0);
            give(Material.IRON_AXE, 1);
            give(Material.OAK_SAPLING, 1);
            plugin = askedAsAPlayer(arena, owner).breaks(block -> inColumn(block, refusedFoot)
                    ? JudgesOwnersBlocks.Verdict.CANCEL : JudgesOwnersBlocks.Verdict.ALLOW);
            Checks.listen(this);
        }

        @EventHandler
        public void onDestroy(BlockDestroyEvent event) {
            destroyEvents += isOurs(event.getBlock()) ? 1 : 0;
        }

        @EventHandler
        public void onDrop(BlockDropItemEvent event) {
            dropEvents += isOurs(event.getBlock()) ? 1 : 0;
        }

        private boolean isOurs(Block block) {
            return inColumn(block, allowedFoot) || inColumn(block, refusedFoot);
        }

        private static boolean inColumn(Block block, Block foot) {
            return block.getX() == foot.getX() && block.getZ() == foot.getZ();
        }

        @Override
        Outcome judge(Arena arena) {
            int allowedStanding = logsStanding(allowedFoot, LOGS);
            int refusedStanding = logsStanding(refusedFoot, LOGS);
            long refusals = plugin.breaksAsked().stream().filter(block -> inColumn(block, refusedFoot)).count();
            String detail = Checks.fmt("block-break events in the owner's name: %d (2 logs, 1 refused), cancelled: %d;"
                    + " block-place "
                            + "events: %d; events with a wrong name or class: %s; block-destroy events: %d;"
                            + " block-drop-item "
                            + "events: %d; allowed tree: %d of 2 logs standing, foot now %s; refused tree: %d of 2"
                            + " standing; "
                            + "%d logs in the pack; owner told: %s; log: %s",
                    plugin.breaksAsked().size(), refusals, plugin.placesAsked().size(), plugin.strays(), destroyEvents,
                    dropEvents, allowedStanding, allowedFoot.getType(), refusedStanding, inPack(Material.OAK_LOG),
                    owner.told(), log());
            return verdict(plugin.breaksAsked().size() == 3 && refusals == 1 && plugin.placesAsked().size() == 1
                    && plugin.strays().isEmpty() && destroyEvents == 0 && dropEvents == 0
                    && allowedStanding == 0 && allowedFoot.getType() == Material.OAK_SAPLING && refusedStanding == LOGS
                    && inPack(Material.OAK_LOG) == LOGS && timesSaid("not allowed to cut") == 1
                    && stoppedFor(GatherWood.Stop.NO_TREE, LOGS), detail);
        }

        @Override
        void tidyUp(Arena arena) {
            plugin.stop();
            HandlerList.unregisterAll(this);
        }
    }

    /** A wall of the tree's own logs against its trunk, below the crown: the tree goes and the wall stays. */
    private static final class LeavesALogWall extends GatherCheck {
        private static final int TRUNK = 4;
        private static final int WALL_LENGTH = 3;
        private static final int WALL_HEIGHT = 2;
        private final List<Block> built = new ArrayList<>();
        private Block foot;

        @Override
        public String id() {
            return "gather_leaves_log_wall";
        }

        @Override
        public String claim() {
            return "Oak logs someone built against an oak tree below its crown are not part of the tree: the demo companion"
                    + " fells the " + TRUNK + " logs of the trunk and leaves the 6 logs of a wall and a log on the trunk's corner standing";
        }

        /** More than the trunk holds, so that it would take the built logs too if it counted them as tree. */
        @Override
        int wanted() {
            return TRUNK + WALL_LENGTH * WALL_HEIGHT + 1;
        }

        @Override
        void scene(Arena arena) {
            foot = plantTree(arena, TREE_DX, 0, TRUNK);
            for (int along = 1; along <= WALL_LENGTH; along++) {
                for (int dy = 1; dy <= WALL_HEIGHT; dy++) {
                    build(arena, TREE_DX + along, dy, 0);
                }
            }
            // Diagonally above the foot, where a leaning trunk would go on. This trunk goes straight up.
            build(arena, TREE_DX + 1, WALL_HEIGHT, 1);
            startCompanion(arena, OWNER_DX, 0);
            give(Material.IRON_AXE, 1);
            give(Material.OAK_SAPLING, 1);
        }

        private void build(Arena arena, int dx, int dy, int dz) {
            arena.block(dx, dy, dz, Material.OAK_LOG);
            built.add(blockAt(arena, dx, dy, dz));
        }

        @Override
        Outcome judge(Arena arena) {
            long builtStanding = built.stream().filter(log -> log.getType() == Material.OAK_LOG).count();
            int trunkStanding = logsStanding(foot, TRUNK);
            int logsAsItems = inPack(Material.OAK_LOG) + lyingInArena(arena, Material.OAK_LOG);
            String detail = Checks.fmt("%d of %d built logs still standing; %d of %d trunk logs standing; %d logs in the pack"
                            + " and %d lying; log: %s", builtStanding, built.size(), trunkStanding, TRUNK,
                    inPack(Material.OAK_LOG), lyingInArena(arena, Material.OAK_LOG), log());
            return verdict(builtStanding == built.size() && trunkStanding == 0 && logsAsItems == TRUNK
                    && timesSaid("gather stopped: " + GatherWood.Stop.NO_TREE.forLog()) == 1, detail);
        }

        @Override
        void tidyUp(Arena arena) {
            built.forEach(log -> log.setType(Material.AIR));
        }
    }

    /**
     * A wall on soil whose top is one below and beside a log of a tall trunk. The wall's top has nothing above
     * it, as the top of a leaning trunk's lower part has, and the wall is the nearer foot, so the search starts
     * there. The crown is too far up for the wall to pass as a tree of its own. The trunk is 6 logs, the
     * tallest it takes from the ground, so it is cut whole.
     */
    private static final class LeavesAWallOnSoil extends GatherCheck {
        private static final int TRUNK = 6;
        private static final int WALL_HEIGHT = 2;
        private final List<Block> built = new ArrayList<>();
        private Block foot;

        @Override
        public String id() {
            return "gather_leaves_wall_on_soil";
        }

        @Override
        public String claim() {
            return "A 2-high wall of oak logs on soil, nearer than a 6-log oak and touching it corner to corner, is not "
                    + "taken for the lower part of a leaning trunk: the wall stays and the oak is cut whole from its own foot";
        }

        @Override
        int wanted() {
            return TRUNK + WALL_HEIGHT;
        }

        @Override
        void scene(Arena arena) {
            foot = plantTree(arena, TREE_DX, 0, TRUNK);
            arena.block(TREE_DX - 1, 0, 1, Material.DIRT);
            for (int dy = 1; dy <= WALL_HEIGHT; dy++) {
                arena.block(TREE_DX - 1, dy, 1, Material.OAK_LOG);
                built.add(blockAt(arena, TREE_DX - 1, dy, 1));
            }
            startCompanion(arena, OWNER_DX, 0);
            give(Material.IRON_AXE, 1);
            give(Material.OAK_SAPLING, 1);
        }

        @Override
        Outcome judge(Arena arena) {
            long builtStanding = built.stream().filter(log -> log.getType() == Material.OAK_LOG).count();
            int trunkStanding = logsStanding(foot, TRUNK);
            int logsAsItems = inPack(Material.OAK_LOG) + lyingInArena(arena, Material.OAK_LOG);
            String detail = Checks.fmt("%d of %d wall logs still standing; %d of %d trunk logs standing; %d oak logs in the "
                            + "pack or lying; log: %s", builtStanding, built.size(), trunkStanding, TRUNK, logsAsItems, log());
            return verdict(builtStanding == built.size() && trunkStanding == 0 && logsAsItems == TRUNK, detail);
        }

        @Override
        void tidyUp(Arena arena) {
            built.forEach(log -> log.setType(Material.AIR));
            for (int dy = 0; dy < TRUNK; dy++) {
                foot.getRelative(0, dy, 0).setType(Material.AIR);
            }
        }
    }

    /**
     * Spruce logs a stranger threw down by the tree, and a stick its owner threw. Logs of any kind count
     * towards what it was asked for, so the stranger's would end the errand early if it took them.
     */
    private static final class LeavesWhatAStrangerThrew extends GatherCheck {
        private static final int LOGS = 2;
        private static final int STRANGERS_LOGS = 3;
        private Item strangers;
        private Block foot;

        @Override
        public String id() {
            return "gather_leaves_strangers_drop";
        }

        @Override
        public String claim() {
            return "The demo companion leaves alone logs that someone other than its owner threw down beside the tree and"
                    + " does not count them; it picks up a stick its owner threw, and the logs it cut itself";
        }

        @Override
        int wanted() {
            return LOGS;
        }

        @Override
        void scene(Arena arena) {
            foot = plantTree(arena, TREE_DX, 0, LOGS);
            startCompanion(arena, OWNER_DX, 0);
            strangers = lay(arena, arena.at(TREE_DX - 1, 1, 0.0F), new ItemStack(Material.SPRUCE_LOG, STRANGERS_LOGS));
            strangers.setThrower(UUID.randomUUID());
            lay(arena, arena.at(TREE_DX - 1, -1, 0.0F), new ItemStack(Material.STICK)).setThrower(owner.id());
            give(Material.IRON_AXE, 1);
            give(Material.OAK_SAPLING, 1);
        }

        @Override
        Outcome judge(Arena arena) {
            String detail = Checks.fmt("the stranger's %d spruce logs: %d still lying, %d in the pack; the owner's stick in the"
                            + " pack: %d; oak logs in the pack: %d; top leaf now %s; log: %s", STRANGERS_LOGS,
                    lyingInArena(arena, Material.SPRUCE_LOG), inPack(Material.SPRUCE_LOG), inPack(Material.STICK),
                    inPack(Material.OAK_LOG), topLeaf(foot, LOGS).getType(), log());
            return verdict(!strangers.isDead() && lyingInArena(arena, Material.SPRUCE_LOG) == STRANGERS_LOGS
                    && inPack(Material.SPRUCE_LOG) == 0 && inPack(Material.STICK) == 1 && inPack(Material.OAK_LOG) == LOGS
                    && stoppedFor(GatherWood.Stop.COUNT_REACHED, LOGS) && topLeafStands(foot, LOGS), detail);
        }
    }

    /**
     * Two trees somebody is using, a wall torch on one and an item frame on the other, and a free tree with a
     * vine on it, which the game grows and does not count. The used trees are left whole and told of once each.
     */
    private static final class LeavesATreeSomeoneUses extends GatherCheck {
        private static final int LOGS = 3;
        private static final int USED_LOG_DY = 2;
        private Block torchFoot;
        private Block frameFoot;
        private Block freeFoot;
        private Block torch;
        private ItemFrame frame;

        @Override
        public String id() {
            return "gather_leaves_tree_in_use";
        }

        @Override
        public String claim() {
            return "The demo companion leaves standing, whole, an oak with a wall torch on it and an oak with an item frame "
                    + "on it, tells its owner once for each that someone is using it, and fells a third oak with a vine on it";
        }

        @Override
        int wanted() {
            return LOGS;
        }

        @Override
        void scene(Arena arena) {
            torchFoot = plantTree(arena, 0, -3, LOGS);
            frameFoot = plantTree(arena, 4, 3, LOGS);
            freeFoot = plantTree(arena, 8, 0, LOGS);
            torch = torchFoot.getRelative(0, USED_LOG_DY - 1, -1);
            org.bukkit.block.data.Directional wallTorch = (org.bukkit.block.data.Directional) Material.WALL_TORCH.createBlockData();
            wallTorch.setFacing(BlockFace.NORTH);
            torch.setBlockData(wallTorch, false);
            Block frameSpot = frameFoot.getRelative(0, USED_LOG_DY - 1, 1);
            frame = arena.track(arena.world.spawn(frameSpot.getLocation(), ItemFrame.class,
                    spawned -> spawned.setFacingDirection(BlockFace.SOUTH, true)));
            MultipleFacing vine = (MultipleFacing) Material.VINE.createBlockData();
            vine.setFace(BlockFace.NORTH, true);
            freeFoot.getRelative(0, USED_LOG_DY - 1, 1).setBlockData(vine, false);
            startCompanion(arena, OWNER_DX, 0);
            give(Material.IRON_AXE, 1);
            give(Material.OAK_SAPLING, 1);
        }

        @Override
        Outcome judge(Arena arena) {
            String torchLine = "Ranger left the oak at " + place(torchFoot) + " standing: it has a torch on it,"
                    + " so someone is using it.";
            String frameLine = "Ranger left the oak at " + place(frameFoot) + " standing: it has an item frame"
                    + " on it, so someone is using it.";
            String detail = Checks.fmt("torch tree: %d of 3 logs standing, torch now %s; item frame tree: %d of 3 standing, frame"
                            + " still there: %b, hangs on %s; vine tree: %d of 3 standing; %d logs in the pack; owner told: %s; log: %s",
                    logsStanding(torchFoot, LOGS), torch.getType(), logsStanding(frameFoot, LOGS), frame.isValid(),
                    frame.getAttachedFace(), logsStanding(freeFoot, LOGS), inPack(Material.OAK_LOG), owner.told(), log());
            return verdict(logsStanding(torchFoot, LOGS) == LOGS && torch.getType() == Material.WALL_TORCH
                    && logsStanding(frameFoot, LOGS) == LOGS && frame.isValid() && logsStanding(freeFoot, LOGS) == 0
                    && inPack(Material.OAK_LOG) == LOGS
                    && timesSaid("left the oak tree at " + place(torchFoot) + " standing: it has a torch on it") == 1
                    && timesSaid("left the oak tree at " + place(frameFoot) + " standing: it has an item frame on it") == 1
                    && stoppedFor(GatherWood.Stop.COUNT_REACHED, LOGS, 0, List.of(torchLine, frameLine)), detail);
        }
    }

    /**
     * A tree it started and could not finish: a plugin refuses its owner the top log. The log it had to
     * leave standing is in the owner's last line, not only in its log.
     */
    private static final class TellsOfLogsLeftStanding extends GatherCheck {
        private static final int LOGS = 4;
        private Block foot;
        private Block top;
        private JudgesOwnersBlocks plugin;

        @Override
        public String id() {
            return "gather_tells_logs_left_standing";
        }

        @Override
        public String claim() {
            return "When a log of a tree it started stays standing, here because a plugin refused the change, the demo "
                    + "companion's last line to its owner says how many logs it left standing";
        }

        @Override
        int wanted() {
            return LOGS;
        }

        @Override
        void scene(Arena arena) {
            foot = plantTree(arena, TREE_DX, 0, LOGS);
            top = foot.getRelative(0, LOGS - 1, 0);
            startCompanion(arena, OWNER_DX, 0);
            give(Material.IRON_AXE, 1);
            give(Material.OAK_SAPLING, 1);
            plugin = askedAsAPlayer(arena, owner).breaks(block -> block.equals(top) ? JudgesOwnersBlocks.Verdict.CANCEL
                    : JudgesOwnersBlocks.Verdict.ALLOW);
        }

        @Override
        Outcome judge(Arena arena) {
            String detail = Checks.fmt("%d of 4 logs standing, the top one: %s; %d logs in the pack and %d lying; owner told: %s;"
                            + " log: %s", logsStanding(foot, LOGS), top.getType(), inPack(Material.OAK_LOG),
                    lyingInArena(arena, Material.OAK_LOG), owner.told(), log());
            return verdict(logsStanding(foot, LOGS) == 1 && top.getType() == Material.OAK_LOG
                    && inPack(Material.OAK_LOG) + lyingInArena(arena, Material.OAK_LOG) == LOGS - 1
                    && timesSaid("not allowed to cut") == 1 && owner.told().size() == 1
                    && lastTold().contains(" They left 1 log standing in a tree they cut."), detail);
        }

        @Override
        void tidyUp(Arena arena) {
            plugin.stop();
        }
    }

    /**
     * A 6-log oak whose only grown leaf is out of reach, 2 blocks over the top log, kept alive by a spruce log
     * beside it so that it does not decay by the game's dice. With no sapling in the pack the companion fells
     * the tree and waits at the stump. A subclass says what happens while it waits.
     */
    private abstract static class SaplingWaitCheck extends GatherCheck {
        static final int LOGS = 6;
        static final String WAITING = "waiting up to 60 seconds for oak_sapling to fall";
        private static final int LEAF_DY = LOGS + 2;
        private static final int ROOF_DY = 5;
        private static final int ROOF_GAP = 2;
        Block foot;
        int waitingFrom = -1;

        @Override
        int wanted() {
            return LOGS;
        }

        @Override
        public int timeoutTicks() {
            return 1800;
        }

        @Override
        void scene(Arena arena) {
            arena.block(TREE_DX, 0, 0, Material.DIRT);
            for (int dy = 1; dy <= LOGS; dy++) {
                arena.block(TREE_DX, dy, 0, Material.OAK_LOG);
            }
            arena.block(TREE_DX + 1, LEAF_DY, 0, Material.SPRUCE_LOG);
            placeLeaf(blockAt(arena, TREE_DX, LEAF_DY, 0), false);
            // The logs above the roof would otherwise drop onto it, where nothing can pick them up.
            for (int dx = -ROOF_GAP; dx <= ROOF_GAP; dx++) {
                for (int dz = -ROOF_GAP; dz <= ROOF_GAP; dz++) {
                    if (dx != 0 || dz != 0) {
                        arena.block(TREE_DX + dx, ROOF_DY, dz, Material.AIR);
                    }
                }
            }
            foot = blockAt(arena, TREE_DX, 1, 0);
            startCompanion(arena, OWNER_DX, 0);
            give(Material.IRON_AXE, 1);
        }

        @Override
        final void watch(Arena arena, int tick, List<String> fresh) {
            if (waitingFrom < 0 && fresh.contains(WAITING)) {
                waitingFrom = tick;
            }
            if (waitingFrom >= 0) {
                whileWaiting(arena, tick - waitingFrom);
            }
        }

        /** Called every tick from the first tick of the wait; {@code waited} is 0 on that tick. */
        abstract void whileWaiting(Arena arena, int waited);

        /**
         * What this check put above the roof is taken down here, so that it does not stay in the world, which is kept
         * from run to run, until an arena is next built at this place and clears it ({@link Arena}).
         */
        @Override
        void tidyUp(Arena arena) {
            for (int dy = 0; dy <= LEAF_DY; dy++) {
                foot.getRelative(0, dy, 0).setType(Material.AIR, false);
            }
            foot.getRelative(1, LEAF_DY - 1, 0).setType(Material.AIR, false);
        }
    }

    /** A sapling falls while it waits at the stump: it fetches it and replants straight away. */
    private static final class WaitsForASaplingToFall extends SaplingWaitCheck {
        private static final int DROP_AFTER = 100;
        private static final int DROP_DX = TREE_DX + 2;
        private static final double DROP_HEIGHT = 3.0;
        private int replantedAfter = -1;
        private int tickNow;

        @Override
        public String id() {
            return "gather_waits_for_sapling";
        }

        @Override
        public String claim() {
            return "With no sapling and no leaf in reach once the trunk is down, the demo companion waits at the stump; "
                    + "when a sapling falls 5 seconds into the wait it fetches it and replants at once";
        }

        @Override
        void whileWaiting(Arena arena, int waited) {
            tickNow = waited;
            if (waited == DROP_AFTER) {
                arena.track(arena.world.dropItem(arena.at(DROP_DX, 1, 0.0F).add(0.0, DROP_HEIGHT, 0.0),
                        new ItemStack(Material.OAK_SAPLING)));
            }
            if (replantedAfter < 0 && foot.getType() == Material.OAK_SAPLING) {
                replantedAfter = waited;
            }
        }

        @Override
        Outcome judge(Arena arena) {
            String detail = Checks.fmt("felled: %d of 6 logs standing; said it was waiting: %d time(s); sapling dropped %d ticks"
                            + " into the wait, replanted %d ticks into it; foot now %s; owner told: %s; log: %s",
                    logsStanding(foot, LOGS), timesSaid(WAITING), DROP_AFTER, replantedAfter, foot.getType(), owner.told(), log());
            return verdict(logsStanding(foot, LOGS) == 0 && timesSaid(WAITING) == 1 && replantedAfter > DROP_AFTER
                    && replantedAfter < Felling.SAPLING_WAIT_TICKS && foot.getType() == Material.OAK_SAPLING
                    && timesSaid("replanted oak_sapling") == 1 && timesSaid("no oak_sapling") == 0
                    && owner.told().size() == 1 && !lastTold().contains("could not replant"), detail);
        }
    }

    /** Nothing falls: after the minute it leaves, and its owner's last line says it could not replant. */
    private static final class GivesUpWaitingForASapling extends SaplingWaitCheck {
        private int gaveUpAfter = -1;

        @Override
        public String id() {
            return "gather_gives_up_waiting_for_sapling";
        }

        @Override
        public String claim() {
            return "With no sapling and none falling, the demo companion waits at the stump for 60 seconds, then leaves "
                    + "the stump bare and tells its owner in its last line that it could not replant";
        }

        @Override
        void whileWaiting(Arena arena, int waited) {
            if (gaveUpAfter < 0 && said.contains("no oak_sapling to replant")) {
                gaveUpAfter = waited;
            }
        }

        @Override
        Outcome judge(Arena arena) {
            String note = " They could not replant the oak at " + place(foot) + ": no sapling fell.";
            String detail = Checks.fmt("felled: %d of 6 logs standing; said it was waiting: %d time(s); gave up %d ticks into the"
                            + " wait (allowed: %d); foot now %s; owner told: %s; log: %s",
                    logsStanding(foot, LOGS), timesSaid(WAITING), gaveUpAfter, Felling.SAPLING_WAIT_TICKS, foot.getType(),
                    owner.told(), log());
            return verdict(logsStanding(foot, LOGS) == 0 && timesSaid(WAITING) == 1
                    && gaveUpAfter >= Felling.SAPLING_WAIT_TICKS && foot.getType().isAir()
                    && owner.told().size() == 1 && lastTold().endsWith(note), detail);
        }
    }

    /** Its owner walks off while it waits at the stump: the wait ends as the rest of the errand would. */
    /**
     * The stump is not yet replanted, so the tree is half done: when its owner walks off it sets the job aside on
     * the next tick rather than dropping it. Sent back with a sapling now in its pack (put there by command, as a
     * player would hand one over), it replants the stump. The tree is conjured by command in the headless arena.
     */
    private static final class StopsWaitingWhenOwnerLeaves extends SaplingWaitCheck {
        private static final int LEAVE_AFTER = 40;
        private static final int BACK_AFTER = 40;
        private static final double OWNER_LEAVES_TO_DX = -24.0;
        private int setAsideAfter = -1;
        private Material footWhenSetAside;
        private int waitingWhenSetAside = -1;

        @Override
        public String id() {
            return "gather_wait_ends_when_owner_leaves";
        }

        @Override
        public String claim() {
            return "When its owner walks more than 16 blocks away while it waits at the stump for a sapling, the demo "
                    + "companion stops waiting on the next tick and sets the job aside, the stump not yet replanted, and "
                    + "tells its owner; sent back with a sapling, it replants the stump";
        }

        @Override
        void whileWaiting(Arena arena, int waited) {
            if (waited == LEAVE_AFTER) {
                owner.moveTo(arena.at(OWNER_LEAVES_TO_DX, 0, Arena.FACING_PLUS_X));
            }
            if (setAsideAfter < 0 && said.contains("errand shelved: gather wood")) {
                setAsideAfter = waited;
                footWhenSetAside = foot.getType();
                waitingWhenSetAside = companion.workload().waitingJobs();
            }
            if (waited == LEAVE_AFTER + BACK_AFTER) {
                owner.moveTo(arena.at(OWNER_DX, 0, Arena.FACING_PLUS_X));
                give(Material.OAK_SAPLING, 1);
                companion.resume();
            }
        }

        @Override
        Outcome judge(Arena arena) {
            String setAside = "Ranger has put gathering wood aside: you are more than 16 blocks away, and"
                    + " the oak at " + place(foot) + " is down and not yet replanted. /companion resume sends them back,"
                    + " /companion drop forgets it.";
            String detail = Checks.fmt("owner left %d ticks into the wait; set aside %d ticks into it, foot then %s, %d waiting;"
                            + " foot now %s; owner told: %s; log: %s", LEAVE_AFTER, setAsideAfter, footWhenSetAside,
                    waitingWhenSetAside, foot.getType(), owner.told(), log());
            return verdict(setAsideAfter >= LEAVE_AFTER && setAsideAfter <= LEAVE_AFTER + 1 && timesSaid("no oak_sapling") == 0
                    && footWhenSetAside == Material.AIR && waitingWhenSetAside == 1
                    && !owner.told().isEmpty() && owner.told().getFirst().equals(setAside)
                    && timesSaid("errand taken up again: gather wood") == 1 && foot.getType() == Material.OAK_SAPLING
                    && timesSaid("gather stopped: " + GatherWood.Stop.OWNER_FAR.forLog()) == 0, detail);
        }
    }

    /** A tree 14 blocks from its owner: beyond the old 12, inside one chunk. */
    private static final class FindsATreeFourteenBlocksAway extends GatherCheck {
        private static final int LOGS = 3;
        private static final int TREE_AT_DX = (int) OWNER_DX + 14;
        private Block foot;

        @Override
        public String id() {
            return "gather_range_one_chunk";
        }

        @Override
        public String claim() {
            return "The demo companion looks for trees within 16 blocks of its owner, one chunk: it fells an oak 14 blocks away";
        }

        @Override
        int wanted() {
            return LOGS;
        }

        @Override
        void scene(Arena arena) {
            foot = plantTree(arena, TREE_AT_DX, 0, LOGS);
            startCompanion(arena, OWNER_DX, 0);
            give(Material.IRON_AXE, 1);
            give(Material.OAK_SAPLING, 1);
        }

        @Override
        Outcome judge(Arena arena) {
            String detail = Checks.fmt("search range %.1f; tree %.1f blocks from the owner: %d of 3 logs standing; %d logs in the"
                            + " pack; owner told: %s; log: %s", WorkArea.SEARCH_RANGE,
                    FollowSteering.horizontalDistance(owner.location(), foot.getLocation().add(0.5, 0.0, 0.5)),
                    logsStanding(foot, LOGS), inPack(Material.OAK_LOG), owner.told(), log());
            return verdict(WorkArea.SEARCH_RANGE == 16.0 && logsStanding(foot, LOGS) == 0 && inPack(Material.OAK_LOG) == LOGS
                    && stoppedFor(GatherWood.Stop.COUNT_REACHED, LOGS), detail);
        }
    }

    /**
     * No tree it can take within 16 blocks: one in range has a torch on it. Further off, outside the arena,
     * stand an oak with a torch 20 blocks north and a free oak 24 blocks south-west. It tells its owner of
     * the free one, the nearest it could take, and not of the nearer one it would leave.
     */
    private static final class PointsToATreeFurtherOff extends GatherCheck {
        private static final int LOGS = 3;
        private static final int FAR_DX = (int) OWNER_DX - 17;
        private static final int FAR_DZ = 17;
        private static final int USED_DX = (int) OWNER_DX;
        private static final int USED_DZ = -20;
        private final List<Block> outside = new ArrayList<>();
        private Block nearFoot;
        private Block farFoot;
        private Block usedFoot;

        @Override
        public String id() {
            return "gather_points_to_far_tree";
        }

        @Override
        public String claim() {
            return "With no tree it can take within 16 blocks, the demo companion tells its owner the way and distance to the "
                    + "nearest oak it could take within 48 blocks, passing over a nearer one with a torch on it";
        }

        @Override
        public int timeoutTicks() {
            return 100;
        }

        @Override
        int wanted() {
            return LOGS;
        }

        @Override
        void scene(Arena arena) {
            nearFoot = plantTree(arena, 4, -3, LOGS);
            putTorchOn(nearFoot);
            farFoot = plantOutside(arena, FAR_DX, FAR_DZ);
            usedFoot = plantOutside(arena, USED_DX, USED_DZ);
            putTorchOn(usedFoot);
            outside.add(usedFoot.getRelative(0, 1, -1));
            startCompanion(arena, OWNER_DX, 0);
            give(Material.IRON_AXE, 1);
        }

        /** A tree out past the arena's edge, which the next run does not clear, so each block is noted for tidying. */
        private Block plantOutside(Arena arena, int dx, int dz) {
            // Outside the arena: the blocks noted here are taken down by hand, and plantTree's spruce log is not one.
            Block foot = plantTreeWithLeafThatMayDecay(arena, dx, dz, LOGS);
            for (int dy = -1; dy <= LOGS; dy++) {
                outside.add(foot.getRelative(0, dy, 0));
            }
            return foot;
        }

        private static void putTorchOn(Block foot) {
            org.bukkit.block.data.Directional wallTorch = (org.bukkit.block.data.Directional) Material.WALL_TORCH.createBlockData();
            wallTorch.setFacing(BlockFace.NORTH);
            foot.getRelative(0, 1, -1).setBlockData(wallTorch, false);
        }

        @Override
        Outcome judge(Arena arena) {
            String nearLine = "Ranger left the oak at " + place(nearFoot) + " standing: it has a torch on it,"
                    + " so someone is using it.";
            String stopLine = "Ranger has stopped gathering wood: there is no tree they can cut within 16 blocks"
                    + " of you. The nearest they can see is an oak 24 blocks to the south-west. They picked up 0 logs.";
            String detail = Checks.fmt("tree with a torch in range: %d of 3 standing; far oak at %s: %d of 3 standing; oak with a"
                            + " torch 20 blocks north at %s: %d of 3 standing; owner told: %s; log: %s",
                    logsStanding(nearFoot, LOGS), place(farFoot), logsStanding(farFoot, LOGS), place(usedFoot),
                    logsStanding(usedFoot, LOGS), owner.told(), log());
            return verdict(logsStanding(nearFoot, LOGS) == LOGS && logsStanding(farFoot, LOGS) == LOGS
                    && logsStanding(usedFoot, LOGS) == LOGS && lastTold().equals(stopLine)
                    && timesSaid("nearest tree it could cut: the oak tree at " + place(farFoot) + ", 24 blocks south-west of its owner") == 1
                    && stoppedFor(GatherWood.Stop.NO_TREE, 0, 0, List.of(nearLine)), detail);
        }

        @Override
        void tidyUp(Arena arena) {
            outside.forEach(block -> block.setType(Material.AIR, false));
        }
    }

    /**
     * The companion's hand sent at one block, through an errand of the check's own. With {@code putBack} a
     * listener stands in for a plugin that puts the block back while the game is removing it.
     */
    private static final class HandBreaksOrRefuses extends ScriptedCompanionCheck implements Listener {
        private static final int START_AT = 5;
        private static final int BLOCK_DX = -2;
        private final String id;
        private final String claim;
        private final Material kind;
        private final boolean putBack;
        private final OneBlock errand = new OneBlock();
        private Block target;
        private float exhaustionBefore;
        private int timesPutBack;

        /** Hits the target until the hand gives any answer but "working". */
        private final class OneBlock implements Errand {
            private final BlockBreaker breaker = new BlockBreaker();
            private BlockBreaker.Result answer;
            private int ticks;
            private boolean busyAfterwards;

            @Override
            public String name() {
                return "break one block";
            }

            /** A stand-in tells its owner nothing when it ends: its ending names no reason. */
            @Override
            public ErrandEnding ending() {
                return new ErrandEnding(EventDetail.ReasonCode.OTHER, "", "");
            }

            /** A stand-in for an errand the owner gave, weighed as one: important, not urgent. */
            @Override
            public String orderWord() {
                return "gather";
            }

            @Override
            public boolean tick(Worker worker) {
                ticks++;
                answer = breaker.isBusy() ? breaker.tick(worker) : breaker.start(worker, target);
                busyAfterwards = breaker.isBusy();
                return answer == BlockBreaker.Result.WORKING;
            }
        }

        HandBreaksOrRefuses(String id, String claim, Material kind, boolean putBack) {
            this.id = id;
            this.claim = claim;
            this.kind = kind;
            this.putBack = putBack;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public String claim() {
            return claim;
        }

        @Override
        public int timeoutTicks() {
            return 150;
        }

        @Override
        public void start(Arena arena) {
            arena.block(BLOCK_DX, 1, 0, kind);
            target = arena.at(BLOCK_DX, 0, 0.0F).getBlock();
            startCompanion(arena, OWNER_DX, 0);
            exhaustionBefore = companion.hunger().exhaustion();
            Checks.listen(this);
        }

        /** The game raises this for the block it has just removed and for its neighbours, while it removes it. */
        @EventHandler
        public void onPhysics(BlockPhysicsEvent event) {
            if (putBack && isAtOrBeside(event.getBlock()) && target.getType() != kind) {
                target.setType(kind, false);
                timesPutBack++;
            }
        }

        private boolean isAtOrBeside(Block block) {
            return block.getWorld().equals(target.getWorld())
                    && Math.abs(block.getX() - target.getX()) + Math.abs(block.getY() - target.getY())
                    + Math.abs(block.getZ() - target.getZ()) <= 1;
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == START_AT) {
                companion.start(errand);
            }
            if (!said.contains("errand finished: " + errand.name())) {
                return null;
            }
            HandlerList.unregisterAll(this);
            float charged = companion.hunger().exhaustion() - exhaustionBefore;
            String detail = Checks.fmt("a %s block: the hand answered %s after %d tick(s) and was busy afterwards: %b; the block"
                            + " is now %s; put back %d time(s); exhaustion charged %.4f; said it broke something: %d time(s); log: %s",
                    kind, errand.answer, errand.ticks, errand.busyAfterwards, target.getType(), timesPutBack, charged,
                    timesSaid("broke "), log());
            boolean stillStands = target.getType() == kind;
            target.setType(Material.AIR);
            boolean scenePlayed = putBack ? timesPutBack > 0 : errand.ticks == 1;
            return verdict(errand.answer == BlockBreaker.Result.REFUSED && !errand.busyAfterwards && scenePlayed
                    && stillStands && charged == 0.0F && timesSaid("broke ") == 0, detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            HandlerList.unregisterAll(this);
            target.setType(Material.AIR);
            return Outcome.fail("the hand was still at the " + kind + " block after " + timeoutTicks() + " ticks; log: " + log());
        }
    }

    /** Shared by the crop checks: a row of wheat on watered farmland under open sky, and what became of it. */
    abstract static class HarvestCheck extends GatherCheck {
        static final int FIRST_PLOT_DX = 1;
        private static final int ROOF_DY = 5;
        private static final int WATER_DZ = -1;

        @Override
        Errand errand() {
            return new HarvestCrops(wanted());
        }

        /**
         * Wheat of the given ages in a row along +X. Farmland with nothing growing on it turns to dirt unless
         * water is near, and wheat needs light to be planted, so the row gets a water block and a gap in the roof.
         */
        static List<Block> plantWheat(Arena arena, int... ages) {
            return plantWheatRow(arena, 0, ages);
        }

        /** The same row, {@code dz} blocks to the side, with its water one block further along -Z. */
        static List<Block> plantWheatRow(Arena arena, int dz, int... ages) {
            List<Block> plots = new ArrayList<>();
            for (int i = 0; i < ages.length; i++) {
                int dx = FIRST_PLOT_DX + i;
                arena.block(dx, 0, dz, Material.FARMLAND);
                arena.block(dx, ROOF_DY, dz, Material.AIR);
                Block plot = blockAt(arena, dx, 1, dz);
                Ageable wheat = (Ageable) Material.WHEAT.createBlockData();
                wheat.setAge(ages[i]);
                plot.setBlockData(wheat, false);
                plots.add(plot);
            }
            arena.block(FIRST_PLOT_DX, -1, dz + WATER_DZ, Material.STONE);
            arena.block(FIRST_PLOT_DX, 0, dz + WATER_DZ, Material.WATER);
            return plots;
        }

        /** The water of a row goes back to stone, so that it is not left to flow when the arena is next rebuilt. */
        static void drainWheatRow(Arena arena, int dz) {
            arena.block(FIRST_PLOT_DX, 0, dz + WATER_DZ, Material.STONE);
        }

        static int ageOf(Block plot) {
            return plot.getBlockData() instanceof Ageable wheat && plot.getType() == Material.WHEAT ? wheat.getAge() : -1;
        }

        static List<Integer> agesOf(List<Block> plots) {
            return plots.stream().map(HarvestCheck::ageOf).toList();
        }

        /** True if the companion logged stopping once, for this reason, with this many plants, and told this line. */
        boolean harvestStoppedFor(HarvestCrops.Stop why, int plants, String stopLine) {
            return harvestStoppedFor(why, plants, stopLine, List.of());
        }

        /** The same, and after the line that it stopped, exactly these lines: after a full pack, the owner's line. */
        boolean harvestStoppedFor(HarvestCrops.Stop why, int plants, String stopLine, List<String> toldAfter) {
            List<String> stops = said.stream().filter(line -> line.startsWith(GatherStop.stoppedPrefix(GatherStop.HARVEST_WORD))).toList();
            List<String> told = owner.told();
            return stops.equals(List.of("harvest stopped: " + why.forLog() + "; " + Plural.of(plants, "plant") + " harvested"))
                    && told.size() == 1 + toldAfter.size() && told.getFirst().equals(stopLine)
                    && told.subList(1, told.size()).equals(toldAfter);
        }

        @Override
        void tidyUp(Arena arena) {
            drainWheatRow(arena, 0);
        }
    }

    /** Three ripe plants and a young one: the ripe ones are harvested and planted again, the young one is left. */
    private static final class HarvestsAndReplants extends HarvestCheck {
        private static final int RIPE = 7;
        private static final int YOUNG = 3;
        private List<Block> plots;
        private JudgesOwnersBlocks plugin;

        @Override
        public String id() {
            return "harvest_crops";
        }

        @Override
        public String claim() {
            return "Sent to gather 3 crops at a row of three ripe wheat plants and a young one, the demo companion harvests the "
                    + "three ripe ones, picks up the wheat, plants each plot again from its seeds, leaves the young plant and "
                    + "the farmland as they were, asks once in its owner's name per harvest and per planting, and"
                    + " tells its owner";
        }

        @Override
        int wanted() {
            return 3;
        }

        @Override
        void scene(Arena arena) {
            plots = plantWheat(arena, RIPE, RIPE, RIPE, YOUNG);
            startCompanion(arena, OWNER_DX, 0);
            give(Material.WHEAT_SEEDS, 3);
            plugin = askedAsAPlayer(arena, owner);
        }

        @Override
        Outcome judge(Arena arena) {
            long farmland = plots.stream().filter(plot -> plot.getRelative(0, -1, 0).getType() == Material.FARMLAND).count();
            String detail = Checks.fmt("wheat ages along the row are now %s (were [7, 7, 7, 3]); farmland under %d of 4; "
                            + "in the pack: %d wheat, %d seeds (3 before); asked of the owner: %d breaks, %d placings;"
                            + " wrong questions: %s; in hand at the end: %s; "
                            + "owner told: %s; log: %s",
                    agesOf(plots), farmland, inPack(Material.WHEAT), inPack(Material.WHEAT_SEEDS),
                    plugin.breaksAsked().size(), plugin.placesAsked().size(), plugin.strays(), inHand(),
                    owner.told(), log());
            // The game grows crops at random: a plant put back a few seconds ago can already be a stage on.
            List<Integer> ages = agesOf(plots);
            boolean threePutBack = ages.subList(0, 3).stream().allMatch(age -> age < YOUNG);
            boolean youngOneLeft = ages.get(3) >= YOUNG && ages.get(3) < RIPE;
            return verdict(threePutBack && youngOneLeft && farmland == plots.size()
                    && inPack(Material.WHEAT) == 3 && plugin.breaksAsked().size() == 3
                    && plugin.placesAsked().size() == 3 && plugin.strays().isEmpty()
                    && timesSaid("replanted the wheat") == 3
                    && inHand() == Material.IRON_SWORD && harvestStoppedFor(HarvestCrops.Stop.COUNT_REACHED, 3,
                    "Ranger has stopped gathering crops: they have harvested the plants you asked for. They harvested 3 plants."), detail);
        }

        @Override
        void tidyUp(Arena arena) {
            super.tidyUp(arena);
            plugin.stop();
        }
    }

    /** A field with nothing ripe on it is left alone. */
    private static final class HarvestStopsWithNoRipeCrop extends HarvestCheck {
        private static final int YOUNG = 5;
        private List<Block> plots;

        @Override
        public String id() {
            return "harvest_stops_no_crop";
        }

        @Override
        public String claim() {
            return "With only wheat that is not fully grown in range, the demo companion breaks none of it, stops at once "
                    + "and tells its owner there is no ripe crop";
        }

        @Override
        public int timeoutTicks() {
            return 60;
        }

        @Override
        int wanted() {
            return 2;
        }

        @Override
        void scene(Arena arena) {
            plots = plantWheat(arena, YOUNG, YOUNG);
            startCompanion(arena, OWNER_DX, 0);
        }

        @Override
        Outcome judge(Arena arena) {
            String detail = Checks.fmt("wheat ages are now %s (were [5, 5]); %d wheat in the pack; owner told: %s; log: %s",
                    agesOf(plots), inPack(Material.WHEAT), owner.told(), log());
            // The game grows crops at random, so a plant left alone can be a stage on. A broken plant is no wheat block
            // (age -1 here), and a broken and replanted one is at age 0: either is below the age it was planted at.
            boolean noneBroken = agesOf(plots).stream().allMatch(age -> age >= YOUNG);
            return verdict(noneBroken && inPack(Material.WHEAT) == 0
                    && harvestStoppedFor(HarvestCrops.Stop.NO_CROP, 0,
                    "Ranger has stopped gathering crops: there is no ripe crop within 16 blocks of you. They harvested 0 plants."), detail);
        }
    }

    /** With no empty slot it does not start on a plant whose drops it could not carry. */
    private static final class HarvestStopsWhenPackFull extends HarvestCheck {
        private static final int RIPE = 7;
        private List<Block> plots;

        @Override
        public String id() {
            return "harvest_stops_pack_full";
        }

        @Override
        public String claim() {
            return "With no empty slot in its pack, the demo companion harvests nothing from a ripe field, stops at once "
                    + "and tells its owner its pack is full, and then the owner's long line with its name in front";
        }

        @Override
        public int timeoutTicks() {
            return 60;
        }

        @Override
        int wanted() {
            return 2;
        }

        @Override
        void scene(Arena arena) {
            plots = plantWheat(arena, RIPE, RIPE);
            startCompanion(arena, OWNER_DX, 0);
            while (pack().firstEmpty() >= 0) {
                pack().setItem(pack().firstEmpty(), new ItemStack(Material.COBBLESTONE, 64));
            }
        }

        @Override
        Outcome judge(Arena arena) {
            String detail = Checks.fmt("wheat ages are now %s (were [7, 7]); %d wheat in the pack; owner told: %s; log: %s",
                    agesOf(plots), inPack(Material.WHEAT), owner.told(), log());
            return verdict(agesOf(plots).equals(List.of(RIPE, RIPE)) && inPack(Material.WHEAT) == 0
                    && harvestStoppedFor(HarvestCrops.Stop.PACK_FULL, 0,
                    "Ranger has stopped gathering crops: their pack has no empty slot left. They harvested 0 plants.",
                    List.of(HEARD_LONG)), detail);
        }
    }

    /** The stop line of a gathering-wood errand that a pack with no room ends before it cuts a log. */
    private static final String WOOD_STOPPED_WITH_NOTHING = "Ranger has stopped gathering wood: their pack is full. They picked up"
            + " 0 logs.";

    /** Every slot of this pack with nothing in it gets a stack of cobblestone, so the pack has room for nothing new. */
    private static void fillEveryEmptySlot(Inventory pack) {
        while (pack.firstEmpty() >= 0) {
            pack.setItem(pack.firstEmpty(), new ItemStack(Material.COBBLESTONE, 64));
        }
    }

    /**
     * The first full-pack ending of a visit tells the owner's long line after the errand's own stop line (the Epic 0
     * design's decision 34 and the loop contract's W4, section 11; the owner, 2026-12-07). Set up by command in the
     * headless arena: a 2-log oak, its top leaf kept from decaying, and the companion's pack, its kit as made, with
     * every empty slot then filled with cobblestone. Nothing is left to the game's dice: with no room for a log it cuts
     * nothing and ends at the trunk.
     */
    private static final class PackFullTellsTheLongLine extends GatherCheck {
        private static final int LOGS = 2;
        private Block foot;

        @Override
        public String id() {
            return "gather_pack_full_tells_the_long_line";
        }

        @Override
        public String claim() {
            return "With no room in its pack, sent to gather wood at a 2-log oak, the demo companion cuts nothing and tells its"
                    + " owner its stop line and then, the first time in the visit, the owner's long line with its name in front";
        }

        @Override
        int wanted() {
            return LOGS;
        }

        @Override
        void scene(Arena arena) {
            foot = plantTree(arena, TREE_DX, 0, LOGS);
            startCompanion(arena, OWNER_DX, 0);
            fillEveryEmptySlot(pack());
        }

        @Override
        Outcome judge(Arena arena) {
            List<String> expected = List.of(WOOD_STOPPED_WITH_NOTHING, HEARD_LONG);
            String detail = Checks.fmt("%d of 2 logs standing; owner told: %s; log: %s", logsStanding(foot, LOGS), owner.told(),
                    log());
            return verdict(owner.told().equals(expected) && logsStanding(foot, LOGS) == LOGS, detail);
        }
    }

    /**
     * A second full-pack ending in the same visit, less than 30 minutes after the long line, tells the owner's short line
     * after the stop line (the Epic 0 design's decision 34 and the loop contract's W4, section 11; the owner,
     * 2026-12-07). The scene is that of {@link PackFullTellsTheLongLine}; on the tick the first errand finishes, the
     * owner gives the same order again, and the companion, still at the same oak with the same full pack, ends it the
     * same way. No clock is waited on or moved: the two endings are seconds apart.
     */
    private static final class SecondPackFullTellsTheShortLine extends GatherCheck {
        private static final int LOGS = 2;
        private Block foot;
        private boolean orderedAgain;

        @Override
        public String id() {
            return "gather_second_pack_full_tells_the_short_line";
        }

        @Override
        public String claim() {
            return "Sent to gather wood twice with no room in its pack, the demo companion tells its owner the stop line and the"
                    + " owner's long line the first time, and the stop line and the owner's short line the second time";
        }

        @Override
        int wanted() {
            return LOGS;
        }

        @Override
        int endingsBeforeVerdict() {
            return 2;
        }

        @Override
        void scene(Arena arena) {
            foot = plantTree(arena, TREE_DX, 0, LOGS);
            startCompanion(arena, OWNER_DX, 0);
            fillEveryEmptySlot(pack());
        }

        @Override
        void watch(Arena arena, int tick, List<String> fresh) {
            if (!orderedAgain && fresh.contains("errand finished: gather wood")) {
                orderedAgain = true;
                companion.start(new GatherWood(LOGS));
            }
        }

        @Override
        Outcome judge(Arena arena) {
            List<String> expected = List.of(WOOD_STOPPED_WITH_NOTHING, HEARD_LONG, WOOD_STOPPED_WITH_NOTHING, HEARD_SHORT);
            String detail = Checks.fmt("%d of 2 logs standing; owner told: %s; log: %s", logsStanding(foot, LOGS), owner.told(),
                    log());
            return verdict(owner.told().equals(expected) && logsStanding(foot, LOGS) == LOGS, detail);
        }
    }

    /**
     * The 30 minutes are the companion's, kept for the owner's visit: with a new companion, the next full-pack ending tells
     * the long line again (the Epic 0 design's decision 34 and the loop contract's W4, section 11, the owner's words of
     * 2026-12-07). Two ways to a new companion: the owner leaves and joins again (that this starts the 30 minutes again is
     * Proposed in the design), or {@code /companion fresh} makes one (design detail, a consequence of the count being the
     * companion's). Run through the demo's own join, quit and fresh handlers with a stand-in player. Set up by command in
     * the headless arena: a 2-log oak, its top leaf kept, and each companion's pack, its kit as made, with every empty
     * slot then filled with cobblestone.
     */
    private static final class LongLineAgainWithANewCompanion extends DemoChecks.DemoWithStandInPlayer {
        private static final int LOGS = 2;
        private static final int FIRST_ORDER_AT = 5;
        private final List<List<String>> heardPerErrand = new ArrayList<>();
        private final boolean madeFresh;
        private Block foot;
        private int heardBefore;
        private int orderedAt = -1;
        private boolean betweenCompanions;

        LongLineAgainWithANewCompanion(boolean madeFresh) {
            this.madeFresh = madeFresh;
        }

        @Override
        public String id() {
            return madeFresh ? "gather_pack_full_long_line_again_after_fresh" : "gather_pack_full_long_line_again_after_rejoining";
        }

        @Override
        public String claim() {
            return "After a full pack ended gathering wood with the owner's long line, and "
                    + (madeFresh ? "the companion was made fresh" : "its owner left and joined again")
                    + ", the next full-pack ending tells the stop line and then the long line again";
        }

        @Override
        public int timeoutTicks() {
            return 600;
        }

        @Override
        public void start(Arena arena) {
            GatherCheck.removeItems(arena);
            foot = GatherCheck.plantTree(arena, GatherCheck.TREE_DX, 0, LOGS);
            join(arena);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            demo.tick();
            if (orderedAt < 0) {
                if (tick >= FIRST_ORDER_AT) {
                    order(tick);
                }
                return null;
            }
            if (betweenCompanions) {
                newCompanion();
                betweenCompanions = false;
                order(tick);
                return null;
            }
            if (companion.workload().hasErrand()) {
                return null;
            }
            heardPerErrand.add(List.copyOf(player.heard().subList(heardBefore, player.heard().size())));
            if (heardPerErrand.size() == 1) {
                if (!madeFresh) {
                    quit();
                }
                betweenCompanions = true;
                return null;
            }
            List<String> each = List.of(WOOD_STOPPED_WITH_NOTHING, HEARD_LONG);
            String what = madeFresh ? "heard, for the errand before the companion was made fresh and the one after: "
                    : "heard, for the errand before leaving and the one after joining again: ";
            expect(heardPerErrand.equals(List.of(each, each)), what + heardPerErrand);
            expect(GatherCheck.logsStanding(foot, LOGS) == LOGS, GatherCheck.logsStanding(foot, LOGS) + " of 2 logs standing");
            String done = what + heardPerErrand;
            demo.removeAll();
            GatherCheck.removeItems(arena);
            return verdict(done);
        }

        /** The owner joins again after leaving the tick before, or the companion is made fresh as the command makes it. */
        private void newCompanion() {
            if (madeFresh) {
                companion = demo.makeFresh(player.asPlayer());
                arena.track(companion.body());
            } else {
                rejoin();
            }
        }

        /** The pack of the companion now is filled, and the owner orders 2 logs. */
        private void order(int tick) {
            fillEveryEmptySlot(companion.pack().getInventory());
            heardBefore = player.heard().size();
            orderedAt = tick;
            companion.start(new GatherWood(LOGS));
        }
    }
}
