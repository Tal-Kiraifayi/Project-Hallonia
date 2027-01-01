package dev.hallonia.spike.paper;

import static dev.hallonia.spike.paper.HeldArea.UNLOAD_WITHIN;

import dev.hallonia.spike.paper.errand.BlockBreaker;
import dev.hallonia.spike.paper.errand.CraftErrand;
import dev.hallonia.spike.paper.errand.GatherWood;
import dev.hallonia.spike.paper.errand.PlayerFixtures;
import dev.hallonia.spike.paper.errand.RecipeBook;
import dev.hallonia.spike.paper.home.Sleep;
import dev.hallonia.spike.paper.pack.PackStore;
import dev.hallonia.spike.paper.work.WorkArea;
import dev.hallonia.spike.paper.world.Crops;
import dev.hallonia.spike.paper.world.FollowSteering;
import dev.hallonia.spike.paper.world.Tree;
import dev.hallonia.spike.paper.world.Workplaces;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.type.Bed;
import org.bukkit.inventory.ItemStack;

/**
 * The searches round a companion or its owner read no chunk that is not loaded and load none (known issue TD-27): crops,
 * a tree and what is fixed to it, a workplace, a bed. Each is called directly, as its errand calls it, round a stand-in
 * owner at the rim of the loaded land, with what it should find conjured by command on the loaded side.
 *
 * <p>The scene, as {@code demo_come_beside_an_unloaded_chunk} has it: the arena's forced chunks (z -1 to 1) keep chunk
 * z 3 at full load (33) and chunk z 4 below it (34), where {@code World#isChunkLoaded} is false, with no ticket of the
 * check's own. The owner stands in chunk z 3 a few blocks from z 64, so each search reaches into chunk z 4. Building
 * beside z 64 may load chunk z 4 for a moment, so a check first waits until it has seen every chunk z 4 its search
 * reaches not loaded. Then the search is asked once, and asserted: its answer, written in the check, and that no chunk
 * z 4 it reaches is loaded afterwards. The blocks are taken away without physics, so the clearing loads nothing.
 *
 * <p>A tree is taken only if it is seen whole: every column within 3 blocks sideways of each of its logs loaded (1 for a
 * neighbouring log, a face or an item frame, and 2 for the leaves that decide whether a neighbouring log belongs). So
 * what the tree checks should find stands 4 or more columns back from z 64, and three checks stand trees nearer:
 * {@link TorchBeyondTheRim}, {@link LeanIntoTheRim} and {@link MarginOfThree}.
 *
 * <p>Two more are no search, a block looked at again on a later tick after its chunk was let go:
 * {@link BreakAcrossTheRim} (the breaking hand, and the replanting after it) and {@link WalkAcrossTheRim} (the walk to
 * a crafting table).
 */
final class RimReadChecks {
    /** The last row of chunk z 3, the edge of full load: z 64 is chunk z 4, below full. */
    private static final int RIM_Z = 63;
    private static final int BEYOND_CHUNK_Z = 4;
    /**
     * Every search here reaches at most this far from the scene's column, across: the product holds it as
     * {@code WorkArea.SEARCH_RANGE}, the crop and tree searches' range; the workplace and bed searches reach 8.
     */
    private static final int SEARCH_REACH = 16;
    private static final int GROUND_Y = Arena.FLOOR_Y;

    private RimReadChecks() {
    }

    static List<Check> all() {
        return List.of(new CropSearch(), new TreeSearch(), new FixtureSearch(), new WorkplaceSearch(), new BedSearch(),
                new BreakAcrossTheRim(), new TorchBeyondTheRim(), new LeanIntoTheRim(), new MarginOfThree(),
                new WalkAcrossTheRim());
    }

    /** One search at the rim: what is built for it, the search asked, and its answer in words. */
    private abstract static class RimRead implements Check {
        final List<Block> built = new ArrayList<>();
        World world;
        /** The scene's column across: the arena's middle. Offsets in answers are from (x, ground, rim). */
        int x;
        StandInOwner owner;

        /** Conjures, by command, what the search should find on the loaded side. */
        abstract void build();

        /** The search, asked once; its answer in words. */
        abstract String ask();

        /** The answer the search must give, written here. */
        abstract String expected();

        @Override
        public int timeoutTicks() {
            return UNLOAD_WITHIN + 10;
        }

        @Override
        public final void start(Arena arena) {
            world = arena.world;
            x = (int) Math.floor(arena.x(0));
            owner = new StandInOwner(new Location(world, x + 0.5, GROUND_Y + 1, RIM_Z - 2.5, 0.0F, 0.0F));
            build();
        }

        @Override
        public final Outcome tick(Arena arena, int tick) {
            if (beyondLoaded()) {
                return tick > UNLOAD_WITHIN ? finish(Outcome.fail("cannot stage: chunk z 4 was never seen not loaded"))
                        : null;
            }
            if (!world.isChunkLoaded(x >> 4, RIM_Z >> 4)) {
                return finish(Outcome.fail("cannot stage: the owner's chunk, z 3, is not loaded"));
            }
            String answer = ask();
            boolean loadedAfter = beyondLoaded();
            String detail = Checks.fmt("chunk z 4 seen not loaded at tick %d; the answer: %s; expected: %s; a chunk z 4"
                    + " loaded afterwards: %s", tick, answer, expected(), loadedAfter ? "yes" : "no");
            return finish(answer.equals(expected()) && !loadedAfter ? Outcome.pass(detail) : Outcome.fail(detail));
        }

        @Override
        public final Outcome onTimeout(Arena arena) {
            return finish(Outcome.fail("timed out"));
        }

        /** True if any chunk z 4 the search can reach is loaded. */
        private boolean beyondLoaded() {
            for (int chunkX = (x - SEARCH_REACH) >> 4; chunkX <= (x + SEARCH_REACH) >> 4; chunkX++) {
                if (world.isChunkLoaded(chunkX, BEYOND_CHUNK_Z)) {
                    return true;
                }
            }
            return false;
        }

        private Outcome finish(Outcome outcome) {
            built.forEach(block -> block.setType(Material.AIR, false));
            return outcome;
        }

        /** The block at this offset from (x, ground, rim). */
        Block at(int dx, int dy, int dz) {
            return world.getBlockAt(x + dx, GROUND_Y + dy, RIM_Z + dz);
        }

        /** Conjures a block, without physics, so that nothing beside it is asked. */
        Block put(int dx, int dy, int dz, Material type) {
            Block block = at(dx, dy, dz);
            block.setType(type, false);
            built.add(block);
            return block;
        }

        /** A block in words, by its offset from (x, ground, rim); "none" for null. */
        String place(Block block) {
            return block == null ? "none" : Checks.fmt("(%d, %d, %d)", block.getX() - x, block.getY() - GROUND_Y,
                    block.getZ() - RIM_Z);
        }

        /** An oak of four logs on dirt, its foot on the rim row, one grown leaf on top; returns its logs, lowest first. */
        List<Block> oakOnTheRim() {
            return oakAt(0, 0);
        }

        /** An oak of four logs on dirt at this offset, one grown leaf on top; returns its logs, lowest first. */
        List<Block> oakAt(int dx, int dz) {
            put(dx, 0, dz, Material.DIRT);
            List<Block> logs = new ArrayList<>();
            for (int dy = 1; dy <= 4; dy++) {
                logs.add(put(dx, dy, dz, Material.OAK_LOG));
            }
            grownLeaf(dx, 5, dz);
            return logs;
        }

        /** A leaf block the game grew, conjured here. */
        void grownLeaf(int dx, int dy, int dz) {
            Block leaf = at(dx, dy, dz);
            GatherChecks.GatherCheck.placeLeaf(leaf, false);
            built.add(leaf);
        }

        /** A wall torch at this offset, on the face of the block behind it, facing this way. */
        void wallTorch(int dx, int dy, int dz, BlockFace facing) {
            Block torch = at(dx, dy, dz);
            Directional data = (Directional) Material.WALL_TORCH.createBlockData();
            data.setFacing(facing);
            torch.setBlockData(data, false);
            built.add(torch);
        }

        /** The tree search round the owner, as the wood errand asks it: the foot of the tree it takes, or "none". */
        String nearestTreeFoot(Set<Block> skip) {
            Location at = owner.location();
            Tree found = Tree.nearest(at, at, WorkArea.SEARCH_RANGE, skip);
            return found == null ? "none" : place(found.foot());
        }
    }

    /**
     * The crop search round the owner ({@code Crops.nearestRipe}, as the harvest errand asks it, 16 blocks) and the
     * plot's own test ({@code Crops.isRipe}, as the errand asks it of its chosen plot each tick), the plot in chunk z 4.
     */
    private static final class CropSearch extends RimRead {
        @Override
        public String id() {
            return "harvest_crop_search_reads_no_unloaded_chunk_and_loads_none";
        }

        @Override
        public String claim() {
            return "The crop search round an owner at the rim of the loaded land finds the ripe wheat on its side and reads"
                    + " no chunk that is not loaded; a plot in such a chunk is not ripe; asking loads no chunk";
        }

        @Override
        void build() {
            put(-2, 0, -3, Material.FARMLAND);
            Block wheat = at(-2, 1, -3);
            Ageable ripe = (Ageable) Material.WHEAT.createBlockData();
            ripe.setAge(ripe.getMaximumAge());
            wheat.setBlockData(ripe, false);
            built.add(wheat);
        }

        @Override
        String ask() {
            Location at = owner.location();
            Block nearest = Crops.nearestRipe(at, at, WorkArea.SEARCH_RANGE, Set.of());
            boolean beyondRipe = Crops.isRipe(at(0, 1, 7));
            return "nearest ripe " + place(nearest) + "; a plot in chunk z 4 ripe: " + beyondRipe;
        }

        @Override
        String expected() {
            return "nearest ripe (-2, 1, -3); a plot in chunk z 4 ripe: false";
        }
    }

    /**
     * The tree search round the owner ({@code Tree.nearest}, as the wood errand asks it, 16 blocks), which reaches into
     * chunk z 4, with an oak 5 columns back from z 64, so that it is seen whole; then what the errand asks of the tree
     * it found (trunk height, a leaf in reach). Also a tree held from before whose chunk, z 4, is not loaded: what the
     * errand asks of it each tick (foot standing, logs standing, lowest log in reach, trunk height, a leaf in reach).
     */
    private static final class TreeSearch extends RimRead {
        @Override
        public String id() {
            return "gather_tree_search_reads_no_unloaded_chunk_and_loads_none";
        }

        @Override
        public String claim() {
            return "The tree search round an owner at the rim of the loaded land finds the oak near the rim as it is and"
                    + " reads no chunk that is not loaded; a tree held in such a chunk reads as gone; asking loads no chunk";
        }

        @Override
        void build() {
            oakAt(0, -4);
        }

        @Override
        String ask() {
            Location at = owner.location();
            Location eye = new Location(world, x + 0.5, GROUND_Y + 2.62, RIM_Z - 4.5);
            Tree found = Tree.nearest(at, at, WorkArea.SEARCH_RANGE, Set.of());
            String first = found == null ? "no tree" : Checks.fmt("a tree with its foot at %s, %d logs, trunk %d high,"
                    + " a leaf in reach at %s", place(found.foot()), found.logs().size(), found.trunkHeight(),
                    place(found.leafInReach(eye, block -> false)));
            List<Block> heldLogs = List.of(at(0, 1, 8), at(0, 2, 8), at(0, 3, 8));
            Tree held = new Tree(heldLogs.getFirst(), Material.OAK_LOG, heldLogs);
            Location heldEye = new Location(world, x + 0.5, GROUND_Y + 2.62, RIM_Z + 7.5);
            return first + Checks.fmt("; held in chunk z 4: foot standing %b, %d logs standing, lowest log in reach %s,"
                    + " trunk %d high, a leaf in reach at %s", held.footStands(), held.logsStanding(),
                    place(held.lowestLogInReach(heldEye, block -> false)), held.trunkHeight(),
                    place(held.leafInReach(heldEye, block -> false)));
        }

        @Override
        String expected() {
            return "a tree with its foot at (0, 1, -4), 4 logs, trunk 4 high, a leaf in reach at (0, 5, -4); held in chunk"
                    + " z 4: foot standing false, 0 logs standing, lowest log in reach none, trunk 0 high, a leaf in reach"
                    + " at none";
        }
    }

    /**
     * What a player put on a tree ({@code PlayerFixtures.firstOn}, as the wood errand asks it of the tree it chose): an
     * oak 5 columns back from z 64, seen whole, with a wall torch on the north face of its second log. Then the same of a
     * tree no search would take, an oak on the rim row 4 blocks east with a wall torch on the south face of its second
     * log, in chunk z 4: the face is not read, and it reads as nothing there. Both trees are made directly from their
     * blocks, so the tree search's own reads are not asked here.
     */
    private static final class FixtureSearch extends RimRead {
        private List<Block> logs = List.of();
        private List<Block> rimLogs = List.of();

        @Override
        public String id() {
            return "gather_tree_fixture_search_reads_no_unloaded_chunk_and_loads_none";
        }

        @Override
        public String claim() {
            return "The look for what a player put on a tree near the rim of the loaded land finds the torch on it, reads no"
                    + " chunk that is not loaded, and loads none";
        }

        @Override
        void build() {
            logs = oakAt(0, -4);
            wallTorch(0, 2, -5, BlockFace.NORTH);
            rimLogs = oakAt(4, 0);
            wallTorch(4, 2, 1, BlockFace.SOUTH);
        }

        @Override
        String ask() {
            String word = PlayerFixtures.firstOn(new Tree(logs.getFirst(), Material.OAK_LOG, logs));
            String rimWord = PlayerFixtures.firstOn(new Tree(rimLogs.getFirst(), Material.OAK_LOG, rimLogs));
            return "the first thing on it: " + (word == null ? "none" : word)
                    + "; on the rim tree, its torch in chunk z 4: " + (rimWord == null ? "none" : rimWord);
        }

        @Override
        String expected() {
            return "the first thing on it: torch; on the rim tree, its torch in chunk z 4: none";
        }
    }

    /** The workplace search round the body ({@code Workplaces.nearest}, as the craft errand asks it, 8 blocks). */
    private static final class WorkplaceSearch extends RimRead {
        @Override
        public String id() {
            return "craft_workplace_search_reads_no_unloaded_chunk_and_loads_none";
        }

        @Override
        public String claim() {
            return "The workplace search at the rim of the loaded land finds the crafting table on its side and reads no"
                    + " chunk that is not loaded; asking loads no chunk";
        }

        @Override
        void build() {
            put(3, 1, -2, Material.CRAFTING_TABLE);
        }

        @Override
        String ask() {
            return "the nearest crafting table " + place(Workplaces.nearest(owner.location(), Material.CRAFTING_TABLE));
        }

        @Override
        String expected() {
            return "the nearest crafting table (3, 1, -2)";
        }
    }

    /**
     * The bed search round the owner's bed ({@code Sleep.nearestEmptyBed}, as the companion asks it when its owner lies
     * down, 30 blocks): the owner's own block stands for their bed, and the head of an empty bed is on the loaded side.
     */
    private static final class BedSearch extends RimRead {
        @Override
        public String id() {
            return "sleep_bed_search_reads_no_unloaded_chunk_and_loads_none";
        }

        @Override
        public String claim() {
            return "The bed search round an owner in bed at the rim of the loaded land finds the empty bed on its side and"
                    + " reads no chunk that is not loaded; asking loads no chunk";
        }

        @Override
        void build() {
            Block head = at(-3, 1, -2);
            Bed bed = (Bed) Material.RED_BED.createBlockData();
            bed.setPart(Bed.Part.HEAD);
            bed.setFacing(BlockFace.NORTH);
            head.setBlockData(bed, false);
            built.add(head);
        }

        @Override
        String ask() {
            Location at = owner.location();
            return "the nearest empty bed " + place(Sleep.nearestEmptyBed(at, at.getBlock()));
        }

        @Override
        String expected() {
            return "the nearest empty bed (-3, 1, -2)";
        }
    }

    /**
     * A tree on the rim with a player's torch on a face that lies in chunk z 4 (the review's first shape): the oak's foot on
     * the rim row, z 63, and a wall torch on the south face of its second log, at z 64. Before the seen-whole rule the
     * search took it, since the face was not read and so read as nothing there, and the companion would have felled it.
     * Asserted: the tree search round the owner passes over it, and asking loads nothing.
     */
    private static final class TorchBeyondTheRim extends RimRead {
        @Override
        public String id() {
            return "gather_tree_search_passes_over_a_rim_tree_with_a_torch_beyond_it";
        }

        @Override
        public String claim() {
            return "The tree search passes over a tree on the rim of the loaded land whose torch is on a face in a chunk not"
                    + " loaded, and loads nothing";
        }

        @Override
        void build() {
            oakOnTheRim();
            wallTorch(0, 2, 1, BlockFace.SOUTH);
        }

        @Override
        String ask() {
            return "the tree it takes: " + nearestTreeFoot(Set.of());
        }

        @Override
        String expected() {
            return "the tree it takes: none";
        }
    }

    /**
     * A trunk that leans across the rim (the review's second shape, as small as it stages): an oak foot and the log on it
     * in z 63, and two more logs leaning on into z 64, chunk z 4, with grown leaves on both sides. Before the rule the
     * search took the two logs on the loaded side as a whole small tree, against "whole or not at all". Asserted: the
     * tree search passes over it, and asking loads nothing.
     */
    private static final class LeanIntoTheRim extends RimRead {
        @Override
        public String id() {
            return "gather_tree_search_passes_over_a_trunk_leaning_into_an_unloaded_chunk";
        }

        @Override
        public String claim() {
            return "The tree search passes over a trunk that leans from the loaded land into a chunk not loaded, rather than"
                    + " take its loaded part for a small tree, and loads nothing";
        }

        @Override
        void build() {
            put(0, 0, 0, Material.DIRT);
            put(0, 1, 0, Material.OAK_LOG);
            put(0, 2, 0, Material.OAK_LOG);
            put(0, 3, 1, Material.OAK_LOG);
            put(0, 4, 1, Material.OAK_LOG);
            grownLeaf(0, 4, -1);
            grownLeaf(0, 5, 1);
        }

        @Override
        String ask() {
            Location at = owner.location();
            Tree found = Tree.nearest(at, at, WorkArea.SEARCH_RANGE, Set.of());
            return found == null ? "no tree" : Checks.fmt("a tree with its foot at %s, %d logs", place(found.foot()),
                    found.logs().size());
        }

        @Override
        String expected() {
            return "no tree";
        }
    }

    /**
     * The margin's edge: two oaks, one 4 columns back from z 64 (its foot at z 60, 4 west of the owner) and one 3 back
     * (z 61, 2 east). Every column within 3 of the first is loaded, and one column within 3 of the second, z 64, is not.
     * Asserted: the search takes the first, though the second is nearer the owner; with the first passed over, it takes
     * none; asking loads nothing.
     */
    private static final class MarginOfThree extends RimRead {
        private List<Block> fourBack = List.of();

        @Override
        public String id() {
            return "gather_tree_search_takes_a_tree_seen_whole_and_passes_over_one_three_from_the_rim";
        }

        @Override
        public String claim() {
            return "The tree search takes an oak 4 columns from a chunk not loaded and passes over one 3 columns from it,"
                    + " though nearer, and loads nothing";
        }

        @Override
        void build() {
            fourBack = oakAt(-4, -3);
            oakAt(2, -2);
        }

        @Override
        String ask() {
            return "the tree it takes: " + nearestTreeFoot(Set.of()) + "; with that one passed over: "
                    + nearestTreeFoot(Set.of(fourBack.getFirst()));
        }

        @Override
        String expected() {
            return "the tree it takes: (-4, 1, -3); with that one passed over: none";
        }
    }

    /**
     * A log being broken in a chunk that is let go mid-break ({@code BlockBreaker.tick}, which looks at the block in hand
     * again each tick). The companion is sent for 1 log with no axe, so a log takes 61 ticks. The scene: an oak of four
     * logs whose foot is in chunk z 4, at z 64, and the companion and its stand-in owner in chunk z 3, beside it. Both
     * chunks are held by tickets of the check's own ({@link HeldArea}, as the arrival checks unload an area), conjured by
     * command with their floors. 15 ticks after it stood at the trunk, both tickets are let go: chunk z 3 stays at full
     * load (33) through the arena's forced chunks, with the body in it, and chunk z 4 drops below full (34), where
     * {@code World#isChunkLoaded} is false.
     *
     * <p>The errand is given once the server ticks the body, seen by its age going up, and not before tick 5. Its chunk
     * lies beyond the arena's nine, so the wait before the check says nothing of it ({@link Arena#isTicking}), and a
     * body not ticked does not move while the walk's allowance runs out
     * ({@code dev.hallonia.spike.paper.errand.WalkToSpot}; known issue HAL-CHK-25). A
     * body whose age is not seen to go up on ticks 5 to 600, a cap and not a wait, fails the check as "cannot stage".
     * Every detail says how long the order waited, the body's age and its chunk's load level then, and the ticks from
     * the order to the trunk. So an order given to a body that is not ticked, which can time out in play too, is not
     * shown here (issue 469).
     *
     * <p>The scene is staged only if, at the let-go, a break is running: the errand says its hand is busy
     * ({@code GatherWood.isHandBusy}) and it has broken nothing yet, so the hand holds a block and is not resting after
     * one (a rest follows only a "broke" line); and if, from the tick after the let-go until chunk z 4 is held again, the
     * body is valid after every companion tick with its chunk loaded, so at full load. If either is missing, the check
     * fails as "cannot stage", the harness's only outcomes being a pass and a fail, and shows nothing about the breaking
     * hand.
     *
     * <p>Asserted, over the 100 ticks after chunk z 4 is first seen not loaded (seen before the companion's tick): it is
     * not loaded after any of the companion's ticks; no log was broken ("broke oak_log") and the break was not refused
     * ("not allowed to cut"), so the hand let go of a block that is gone; the replanting after it was refused, "could not
     * replant where the trunk stood" ({@code Planting.plant}, whose spot is the foot in chunk z 4); and, chunk z 4 held
     * again and full, all 4 logs still stand. Printed only: the lines it said and its owner was told in that time.
     */
    private static final class BreakAcrossTheRim extends ScriptedCompanionCheck {
        private static final int TREE_DZ = 56;
        private static final int LOGS = 4;
        private static final int START_AT = 5;
        /** The check's own cap for the body to be ticked; the longest wait worked out from past runs is about 190. */
        private static final int TICKED_WITHIN = 600;
        private static final int LET_GO_AFTER = 15;
        private static final int WATCH_FOR = 100;
        private HeldArea ownersArea;
        private HeldArea treesArea;
        private Block foot;
        private World world;
        private int ageAtLastLook;
        private int orderedAt = -1;
        private int ageAtOrder;
        private String chunkAtOrder = "";
        private int besideAt = -1;
        private int letGoAt = -1;
        private int unloadedAt = -1;
        private int loadedAfterTicks;
        private int saidBefore;
        private int heldAgainAt = -1;
        private GatherWood wood;

        @Override
        public String id() {
            return "gather_break_in_a_chunk_let_go_mid_break_loads_nothing";
        }

        @Override
        public String claim() {
            return "Breaking a log whose chunk is let go mid-break, the companion lets go of it, breaks nothing and loads no"
                    + " chunk";
        }

        @Override
        public int timeoutTicks() {
            return TICKED_WITHIN + 300 + UNLOAD_WITHIN + WATCH_FOR + FloorCount.FULL_WITHIN;
        }

        @Override
        public void start(Arena arena) {
            world = arena.world;
            ownersArea = HeldArea.at(arena, TREE_DZ - 6);
            treesArea = HeldArea.at(arena, TREE_DZ);
            foot = GatherChecks.GatherCheck.plantTree(arena, 0, TREE_DZ, LOGS);
            startCompanion(arena, -3, TREE_DZ - 3);
            companion.pack().getInventory().addItem(new ItemStack(Material.OAK_SAPLING, 1));
        }

        @Override
        void beforeCompanionTick(int tick) {
            if (letGoAt >= 0 && unloadedAt < 0 && !treesChunkLoaded()) {
                unloadedAt = tick;
                saidBefore = said.size();
            }
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (orderedAt < 0) {
                return orderOnceTicked(arena, tick);
            }
            if (besideAt < 0 && body() != null && timesSaid("going to the oak tree") > 0
                    && FollowSteering.horizontalDistance(body().getLocation(), foot.getLocation().add(0.5, 0.0, 0.5))
                    <= Tree.STAND_DISTANCE + 0.25) {
                besideAt = tick;
            }
            if (letGoAt < 0) {
                if (besideAt >= 0 && tick == besideAt + LET_GO_AFTER) {
                    boolean handBusy = wood.isHandBusy();
                    int brokenBefore = timesSaid("broke ");
                    if (body() == null || !handBusy || brokenBefore > 0) {
                        return finish(Checks.fmt("cannot stage: no break running at the let-go, at tick %d (beside the"
                                + " trunk at tick %d): a body %b, the hand busy %b, blocks broken %d", tick, besideAt,
                                body() != null, handBusy, brokenBefore));
                    }
                    ownersArea.letGo();
                    treesArea.letGo();
                    letGoAt = tick;
                }
                return null;
            }
            if (heldAgainAt < 0 && !bodyAtFullLoad()) {
                return finish(Checks.fmt("cannot stage: at tick %d, after the let-go at tick %d, the body was not valid"
                        + " with its chunk at full load (valid %b)", tick, letGoAt, body() != null && body().isValid()));
            }
            if (unloadedAt < 0) {
                return tick > letGoAt + UNLOAD_WITHIN ? finish("cannot stage: chunk z 4 was never seen not loaded") : null;
            }
            if (heldAgainAt < 0) {
                if (tick < unloadedAt + WATCH_FOR) {
                    if (treesChunkLoaded()) {
                        loadedAfterTicks++;
                    }
                    return null;
                }
                treesArea.hold();
                heldAgainAt = tick;
                return null;
            }
            if (!treesChunkLoaded()) {
                return tick > heldAgainAt + FloorCount.FULL_WITHIN ? finish("chunk z 4 never loaded again") : null;
            }
            List<String> since = said.subList(saidBefore, said.size());
            boolean broke = since.stream().anyMatch(line -> line.startsWith(BlockBreaker.BROKE_PREFIX + "oak_log"));
            boolean refused = since.stream().anyMatch(line -> line.startsWith("not allowed to cut"));
            boolean replantRefused = since.contains("could not replant where the trunk stood");
            int standing = GatherChecks.GatherCheck.logsStanding(foot, LOGS);
            String detail = Checks.fmt("beside the trunk at tick %d, let go at tick %d with the hand busy and nothing"
                            + " broken, the body valid at full load from the tick after the let-go until chunk z 4 was held"
                            + " again at tick %d; chunk z 4 first seen not loaded at tick %d; loaded after the companion's tick on %d of the %d ticks watched; broke a log: %b;"
                            + " refused: %b; the replanting refused: %b; held again, %d of %d logs standing; said since: %s;"
                            + " owner told: %s",
                    besideAt, letGoAt, heldAgainAt, unloadedAt, loadedAfterTicks, WATCH_FOR, broke, refused, replantRefused,
                    standing, LOGS, since, owner.told());
            boolean pass = loadedAfterTicks == 0 && !broke && !refused && replantRefused && standing == LOGS;
            return finish(pass ? null : detail, detail);
        }

        /** Gives the errand on the first tick, from {@link #START_AT}, on which the body is older than a tick ago. */
        private Outcome orderOnceTicked(Arena arena, int tick) {
            int age = body() == null ? 0 : body().getTicksLived();
            boolean ticked = age > ageAtLastLook;
            ageAtLastLook = age;
            if (ticked && tick >= START_AT) {
                wood = new GatherWood(1);
                companion.start(wood);
                orderedAt = tick;
                ageAtOrder = age;
                chunkAtOrder = bodysChunk(arena);
                return null;
            }
            return tick < TICKED_WITHIN ? null : finish(Checks.fmt("cannot stage: no age increase of the body seen"
                    + " on ticks %d to %d: a body %b, its age %d, its chunk %s", START_AT, TICKED_WITHIN,
                    body() != null, age, bodysChunk(arena)));
        }

        /** How far the body's chunk is loaded; asking loads nothing. */
        private String bodysChunk(Arena arena) {
            if (body() == null) {
                return "unknown";
            }
            Location at = body().getLocation();
            return arena.loadLevel(at.getBlockX() >> 4, at.getBlockZ() >> 4).name();
        }

        /** For every detail: what the order waited for, and how long the walk took from it. */
        private String settling() {
            if (orderedAt < 0) {
                return "no errand given";
            }
            return Checks.fmt("the errand given at tick %d, %d ticks waited for the body to be ticked, its age then %d,"
                    + " its chunk %s; from the errand to the trunk: %s", orderedAt, orderedAt - START_AT, ageAtOrder,
                    chunkAtOrder, besideAt < 0 ? "not reached" : (besideAt - orderedAt) + " ticks");
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return finish("timed out; log: " + log());
        }

        @Override
        public void onThrow(Arena arena) {
            if (treesArea != null) {
                treesArea.putBack();
            }
            if (ownersArea != null) {
                ownersArea.putBack();
            }
        }

        /** True if the body is valid and its chunk loaded, which {@code World#isChunkLoaded} says only at full load. */
        private boolean bodyAtFullLoad() {
            Location at = body() == null ? null : body().getLocation();
            return at != null && body().isValid() && world.isChunkLoaded(at.getBlockX() >> 4, at.getBlockZ() >> 4);
        }

        private boolean treesChunkLoaded() {
            return world.isChunkLoaded(foot.getX() >> 4, foot.getZ() >> 4);
        }

        private Outcome finish(String failure) {
            return finish(failure, failure);
        }

        /**
         * Takes the tree down, puts both floors back to what was there, with the tree's chunk held, and gives the
         * verdict, with {@link #settling} after the detail: a pass if no failure. The tree's blocks are set to air, not
         * put back: its trunk and leaf stand in open air, so air is what was there; by reading, not seen.
         */
        private Outcome finish(String failure, String detail) {
            treesArea.hold();
            for (int dy = 0; dy <= LOGS; dy++) {
                foot.getRelative(0, dy, 0).setType(Material.AIR, false);
            }
            foot.getRelative(1, LOGS, 0).setType(Material.AIR, false);
            treesArea.putBack();
            ownersArea.putBack();
            String told = detail + "; " + settling();
            return failure == null ? Outcome.pass(told) : Outcome.fail(told);
        }
    }

    /**
     * A walk to a crafting table whose chunk is let go during the walk ({@code Approach.tick}, which looks at the table
     * again each tick). The companion is asked for a wooden pickaxe, with the planks and sticks for it, and a crafting
     * table stands in chunk z 4, at z 64, within the workplace search's 8 blocks of where it stands in chunk z 3. Both
     * chunks are held by tickets of the check's own ({@link HeldArea}), conjured by command with their floors. On the
     * tick it says it is going to the table, both tickets are let go: chunk z 3 stays at full load through the arena's
     * forced chunks, and chunk z 4 drops below full.
     *
     * <p>Staged only if the walk is under way at the let-go (it said "going to a crafting table" and has neither crafted
     * nor refused), and, from the tick after the let-go to the end of the watch, the body is valid with its chunk at full
     * load; otherwise it fails as "cannot stage". Asserted, over the 100 ticks after chunk z 4 is first seen not loaded
     * (seen before the companion's tick): it is not loaded after any of the companion's ticks; the errand ended with the
     * existing line "cannot craft wooden_pickaxe: the crafting table is gone"; nothing was crafted. Printed only: the
     * lines it said and its owner was told.
     */
    private static final class WalkAcrossTheRim extends ScriptedCompanionCheck {
        private static final int TABLE_DZ = 56;
        private static final int START_AT = 5;
        private static final int WATCH_FOR = 100;
        private static final String GONE_LINE = "cannot craft wooden_pickaxe: the crafting table is gone";
        private HeldArea ownersArea;
        private HeldArea tablesArea;
        private Block table;
        private World world;
        private int letGoAt = -1;
        private int unloadedAt = -1;
        private int loadedAfterTicks;
        private int saidBefore;

        @Override
        public String id() {
            return "craft_walk_to_a_table_let_go_mid_walk_loads_nothing";
        }

        @Override
        public String claim() {
            return "Walking to a crafting table whose chunk is let go on the way, the companion finds the table gone, says"
                    + " so as it would of a table someone broke, and loads no chunk";
        }

        @Override
        public int timeoutTicks() {
            return 300 + UNLOAD_WITHIN + WATCH_FOR;
        }

        @Override
        public void start(Arena arena) {
            world = arena.world;
            ownersArea = HeldArea.at(arena, TABLE_DZ - 6);
            tablesArea = HeldArea.at(arena, TABLE_DZ);
            arena.block(0, 1, TABLE_DZ, Material.CRAFTING_TABLE);
            table = arena.world.getBlockAt((int) Math.floor(arena.x(0)), Arena.FLOOR_Y + 1,
                    (int) Math.floor(arena.z(TABLE_DZ)));
            startCompanion(arena, -3, TABLE_DZ - 7);
            PackStore store = PackStore.of(companion.pack());
            store.add(Material.OAK_PLANKS, 3);
            store.add(Material.STICK, 2);
        }

        @Override
        void beforeCompanionTick(int tick) {
            if (letGoAt >= 0 && unloadedAt < 0 && !tablesChunkLoaded()) {
                unloadedAt = tick;
                saidBefore = said.size();
            }
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == START_AT) {
                companion.start(new CraftErrand("wooden_pickaxe", 1, RecipeBook.ofServer()));
            }
            if (letGoAt < 0) {
                if (fresh.stream().anyMatch(line -> line.startsWith(CraftErrand.GOING_TO_TABLE_PREFIX))) {
                    boolean answered = timesSaid("crafted") > 0 || timesSaid("cannot craft") > 0;
                    if (body() == null || answered) {
                        return finish(Checks.fmt("cannot stage: no walk under way at the let-go, at tick %d: a body %b,"
                                + " answered %b", tick, body() != null, answered));
                    }
                    ownersArea.letGo();
                    tablesArea.letGo();
                    letGoAt = tick;
                    return null;
                }
                return tick > START_AT + 40 ? finish("cannot stage: it never said it was going to a crafting table; log: "
                        + log()) : null;
            }
            if (!bodyAtFullLoad()) {
                return finish(Checks.fmt("cannot stage: at tick %d, after the let-go at tick %d, the body was not valid"
                        + " with its chunk at full load", tick, letGoAt));
            }
            if (unloadedAt < 0) {
                return tick > letGoAt + UNLOAD_WITHIN ? finish("cannot stage: chunk z 4 was never seen not loaded") : null;
            }
            if (tick < unloadedAt + WATCH_FOR) {
                if (tablesChunkLoaded()) {
                    loadedAfterTicks++;
                }
                return null;
            }
            List<String> since = said.subList(saidBefore, said.size());
            boolean gone = since.contains(GONE_LINE);
            boolean crafted = since.stream().anyMatch(line -> line.startsWith(CraftErrand.CRAFTED_PREFIX));
            String detail = Checks.fmt("let go at tick %d, as it set off; chunk z 4 first seen not loaded at tick %d; loaded"
                            + " after the companion's tick on %d of the %d ticks watched; the table gone: %b; crafted: %b;"
                            + " said since: %s; owner told: %s",
                    letGoAt, unloadedAt, loadedAfterTicks, WATCH_FOR, gone, crafted, since, owner.told());
            boolean pass = loadedAfterTicks == 0 && gone && !crafted;
            return finish(pass ? null : detail, detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return finish("timed out; log: " + log());
        }

        @Override
        public void onThrow(Arena arena) {
            if (tablesArea != null) {
                tablesArea.putBack();
            }
            if (ownersArea != null) {
                ownersArea.putBack();
            }
        }

        /** True if the body is valid and its chunk loaded, which {@code World#isChunkLoaded} says only at full load. */
        private boolean bodyAtFullLoad() {
            Location at = body() == null ? null : body().getLocation();
            return at != null && body().isValid() && world.isChunkLoaded(at.getBlockX() >> 4, at.getBlockZ() >> 4);
        }

        private boolean tablesChunkLoaded() {
            return world.isChunkLoaded(table.getX() >> 4, table.getZ() >> 4);
        }

        private Outcome finish(String failure) {
            return finish(failure, failure);
        }

        /**
         * Takes the table away, puts both floors back to what was there, with the table's chunk held, and gives the
         * verdict: a pass if no failure. The table is set to air, not put back: it stands in open air, so air is what
         * was there; by reading, not seen.
         */
        private Outcome finish(String failure, String detail) {
            tablesArea.hold();
            table.setType(Material.AIR, false);
            tablesArea.putBack();
            ownersArea.putBack();
            return failure == null ? Outcome.pass(detail) : Outcome.fail(detail);
        }
    }
}
