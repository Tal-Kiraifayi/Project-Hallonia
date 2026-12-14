package dev.hallonia.spike.paper;

import static dev.hallonia.spike.paper.HeldArea.UNLOAD_WITHIN;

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
 * <p>One more, {@link BreakAcrossTheRim}, is no search: a block in hand looked at again on a later tick, after its chunk
 * was let go.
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
                new BreakAcrossTheRim());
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
            put(0, 0, 0, Material.DIRT);
            List<Block> logs = new ArrayList<>();
            for (int dy = 1; dy <= 4; dy++) {
                logs.add(put(0, dy, 0, Material.OAK_LOG));
            }
            Block leaf = at(0, 5, 0);
            GatherChecks.GatherCheck.placeLeaf(leaf, false);
            built.add(leaf);
            return logs;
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
     * The tree search round the owner ({@code Tree.nearest}, as the wood errand asks it, 16 blocks) with an oak whose foot
     * is on the rim row, so its logs' neighbours and crown lie partly in chunk z 4; then what the errand asks of the tree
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
            return "The tree search round an owner at the rim of the loaded land finds the oak on the rim as it is and reads"
                    + " no chunk that is not loaded; a tree held in such a chunk reads as gone; asking loads no chunk";
        }

        @Override
        void build() {
            oakOnTheRim();
        }

        @Override
        String ask() {
            Location at = owner.location();
            Location eye = new Location(world, x + 0.5, GROUND_Y + 2.62, RIM_Z - 0.5);
            Tree found = Tree.nearest(at, at, WorkArea.SEARCH_RANGE, Set.of());
            String first = found == null ? "no tree" : Checks.fmt("a tree with its foot at %s, %d logs, trunk %d high,"
                    + " a leaf in reach at %s", place(found.foot()), found.logs().size(), found.trunkHeight(),
                    place(found.leafInReach(eye)));
            List<Block> heldLogs = List.of(at(0, 1, 8), at(0, 2, 8), at(0, 3, 8));
            Tree held = new Tree(heldLogs.getFirst(), Material.OAK_LOG, heldLogs);
            Location heldEye = new Location(world, x + 0.5, GROUND_Y + 2.62, RIM_Z + 7.5);
            return first + Checks.fmt("; held in chunk z 4: foot standing %b, %d logs standing, lowest log in reach %s,"
                    + " trunk %d high, a leaf in reach at %s", held.footStands(), held.logsStanding(),
                    place(held.lowestLogInReach(heldEye)), held.trunkHeight(), place(held.leafInReach(heldEye)));
        }

        @Override
        String expected() {
            return "a tree with its foot at (0, 1, 0), 4 logs, trunk 4 high, a leaf in reach at (0, 5, 0); held in chunk"
                    + " z 4: foot standing false, 0 logs standing, lowest log in reach none, trunk 0 high, a leaf in reach"
                    + " at none";
        }
    }

    /**
     * What a player put on a tree ({@code PlayerFixtures.firstOn}, as the wood errand asks it of the tree it chose): the
     * oak on the rim row, with a wall torch on the north face of its second log; the faces of its logs to the south lie in
     * chunk z 4. The tree is made directly from its blocks, so the tree search's own reads are not asked here.
     */
    private static final class FixtureSearch extends RimRead {
        private List<Block> logs = List.of();

        @Override
        public String id() {
            return "gather_tree_fixture_search_reads_no_unloaded_chunk_and_loads_none";
        }

        @Override
        public String claim() {
            return "The look for what a player put on a tree on the rim of the loaded land finds the torch on its side and"
                    + " reads no chunk that is not loaded; asking loads no chunk";
        }

        @Override
        void build() {
            logs = oakOnTheRim();
            Block torch = at(0, 2, -1);
            Directional facingNorth = (Directional) Material.WALL_TORCH.createBlockData();
            facingNorth.setFacing(BlockFace.NORTH);
            torch.setBlockData(facingNorth, false);
            built.add(torch);
        }

        @Override
        String ask() {
            String word = PlayerFixtures.firstOn(new Tree(logs.getFirst(), Material.OAK_LOG, logs));
            return "the first thing on it: " + (word == null ? "none" : word);
        }

        @Override
        String expected() {
            return "the first thing on it: torch";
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
     * down, 8 blocks): the owner's own block stands for their bed, and the head of an empty bed is on the loaded side.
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
     * A log being broken in a chunk that is let go mid-break ({@code BlockBreaker.tick}, which looks at the block in hand
     * again each tick). The companion is sent for 1 log with no axe, so a log takes 61 ticks. The scene: an oak of four
     * logs whose foot is in chunk z 4, at z 64, and the companion and its stand-in owner in chunk z 3, beside it. Both
     * chunks are held by tickets of the check's own ({@link HeldArea}, as the arrival checks unload an area), conjured by
     * command with their floors. 15 ticks after it stood at the trunk, both tickets are let go: chunk z 3 stays at full
     * load (33) through the arena's forced chunks, with the body in it, and chunk z 4 drops below full (34), where
     * {@code World#isChunkLoaded} is false.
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
     * ("not allowed to cut"), so the hand let go of a block that is gone; and, chunk z 4 held again and full, all 4 logs
     * still stand. Printed only: the lines it said and its owner was told in that time.
     */
    private static final class BreakAcrossTheRim extends ScriptedCompanionCheck {
        private static final int TREE_DZ = 56;
        private static final int LOGS = 4;
        private static final int START_AT = 5;
        private static final int LET_GO_AFTER = 15;
        private static final int WATCH_FOR = 100;
        private HeldArea ownersArea;
        private HeldArea treesArea;
        private Block foot;
        private World world;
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
            return 300 + UNLOAD_WITHIN + WATCH_FOR + FloorCount.FULL_WITHIN;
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
            if (tick == START_AT) {
                wood = new GatherWood(1);
                companion.start(wood);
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
                if (treesChunkLoaded()) {
                    loadedAfterTicks++;
                }
                if (tick < unloadedAt + WATCH_FOR) {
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
            boolean broke = since.stream().anyMatch(line -> line.startsWith("broke oak_log"));
            boolean refused = since.stream().anyMatch(line -> line.startsWith("not allowed to cut"));
            int standing = GatherChecks.GatherCheck.logsStanding(foot, LOGS);
            String detail = Checks.fmt("beside the trunk at tick %d, let go at tick %d with the hand busy and nothing"
                            + " broken, the body valid at full load from the tick after the let-go until chunk z 4 was held"
                            + " again at tick %d; chunk z 4 first seen not loaded at tick %d; loaded after the companion's tick on %d of the %d ticks watched; broke a log: %b;"
                            + " refused: %b; held again, %d of %d logs standing; said since: %s; owner told: %s",
                    besideAt, letGoAt, heldAgainAt, unloadedAt, loadedAfterTicks, WATCH_FOR, broke, refused, standing, LOGS, since,
                    owner.told());
            boolean pass = loadedAfterTicks == 0 && !broke && !refused && standing == LOGS;
            return finish(pass ? null : detail, detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return finish("timed out; log: " + log());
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

        /** Clears the tree and both floors, with the tree's chunk held, and gives the verdict: a pass if no failure. */
        private Outcome finish(String failure, String detail) {
            treesArea.hold();
            for (int dy = 0; dy <= LOGS; dy++) {
                foot.getRelative(0, dy, 0).setType(Material.AIR, false);
            }
            foot.getRelative(1, LOGS, 0).setType(Material.AIR, false);
            treesArea.clear();
            ownersArea.clear();
            return failure == null ? Outcome.pass(detail) : Outcome.fail(detail);
        }
    }
}
