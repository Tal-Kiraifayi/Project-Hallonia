package dev.hallonia.spike.paper.world;

import dev.hallonia.spike.core.Reach;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.Leaves;

/**
 * A tree as a companion sees one: logs of one kind that touch each other, with their lowest log standing on
 * soil, and leaves near the top that the game grew.
 *
 * <p>The leaves are what tell a tree from a building. The game marks every leaf block a player places as
 * persistent, and leaves that grew are not. A log wall, a post or a cabin has no grown leaves over it and is
 * left alone. Stripped logs and bark blocks are never a trunk. {@code trunk} is the kind of log, kept because
 * the foot block no longer shows it once it has been cut.
 *
 * <p>A tree's logs are found from its foot: straight up, along a trunk that leans, and in any other direction
 * only where grown leaves are close. So a wall, a fence post or a house of the same logs that touches the
 * trunk below its crown is not part of the tree and is left standing.
 *
 * <p>Known limits: logs someone built in among a tree's grown leaves still count as part of it. A post or
 * wall of logs standing on soil within 2 blocks of a tree's grown leaves, and no more than 4 below them,
 * is taken for a tree of its own, since a low leaf near its top is all that tells a tree from a build.
 * A wall whose top is diagonally under the bend of a leaning trunk looks, from its own foot, exactly like
 * the lower part of that trunk, and is felled with it. A log built directly under such a bend makes the
 * search stop there, so the trunk above the bend is left. A branch
 * that leaves a straight trunk below the crown is left standing. A trunk four logs wide is seen as four
 * trees, one for each log of its foot, felled one after another; whether the four saplings then grow back
 * as one tree has not been tried. For its height, two trees of the same kind that grew side by side, with
 * their crowns joined, count as one trunk four logs wide.
 *
 * <p>It looks only where the world is loaded: a block in a chunk that is not loaded is not read, so neither a search nor
 * a question asked of a tree found earlier makes the server load or generate land ({@link LoadedColumn}). A tree is
 * taken only if it is seen whole: every column within {@link #SEEN_WHOLE_SIDEWAYS} blocks sideways of each of its logs
 * loaded. A tree at the rim of the loaded land could otherwise look like less than it is, a part of a trunk taken for a
 * whole small tree, or a log whose torch is on a face beyond the rim taken for a bare one; such a tree is passed over,
 * as a foot in a column not loaded already is.
 *
 * @platform.paper tree-search: Block#getType with the DIRT tag for soil, and Leaves#isPersistent on the block
 *     data for grown leaves. Tested with trees built in the arena, not with a tree the game grew.
 * @platform.neoforge tree-search: BlockState.is(BlockTags.DIRT) and the LeavesBlock.PERSISTENT property. Not built.
 * @platform.paper tree-sight: World#isChunkLoaded(chunkX, chunkZ) before a column is read (LoadedColumn), for every
 *     block the search and a found tree's questions read, and for every column within 3 of a tree's logs before it is
 *     taken. Tested headless (the tree checks in RimReadChecks).
 * @platform.neoforge tree-sight: The mod's FullChunks.isFull (ServerChunkCache#getChunkNow) before a column is read,
 *     true only once the full chunk is there (a chunk the server thread's own task is making full counts as there, on
 *     Paper too; FullChunks), as World#isChunkLoaded, and for the same columns round a tree's logs before it is taken.
 *     Not built.
 */
public record Tree(Block foot, Material trunk, List<Block> logs) {
    /** Each trunk the companion knows, and the sapling that grows that tree again. */
    private static final Map<Material, Material> SAPLING_BY_TRUNK = Map.of(
            Material.OAK_LOG, Material.OAK_SAPLING,
            Material.SPRUCE_LOG, Material.SPRUCE_SAPLING,
            Material.BIRCH_LOG, Material.BIRCH_SAPLING,
            Material.JUNGLE_LOG, Material.JUNGLE_SAPLING,
            Material.ACACIA_LOG, Material.ACACIA_SAPLING,
            Material.DARK_OAK_LOG, Material.DARK_OAK_SAPLING,
            Material.CHERRY_LOG, Material.CHERRY_SAPLING,
            Material.PALE_OAK_LOG, Material.PALE_OAK_SAPLING,
            Material.MANGROVE_LOG, Material.MANGROVE_PROPAGULE);
    private static final int SEARCH_UP_AND_DOWN = 6;
    private static final int MOST_LOGS = 128;
    private static final int LEAVES_SIDEWAYS = 2;
    private static final int LEAVES_ABOVE = 4;
    private static final int CROWN_SIDEWAYS = 3;
    private static final int CROWN_HEIGHT = 9;
    /** How close a grown leaf has to be for a log to count as in the crown. */
    private static final int CROWN_NEAR = 2;
    /**
     * How far sideways of each log every column must be loaded for a tree to be seen whole: 1, for a neighbouring log, a
     * face of the log or an item frame on it, plus {@link #CROWN_NEAR}, for the leaves that decide whether a neighbouring
     * log belongs: 1 + 2 = 3. Every block the choice of a tree reads lies this near one of its logs.
     */
    private static final int SEEN_WHOLE_SIDEWAYS = 1 + CROWN_NEAR;
    /** The companion stops this close, sideways, to the middle of the foot to work at a tree. */
    public static final double STAND_DISTANCE = 1.5;

    public static boolean isTrunk(Material material) {
        return SAPLING_BY_TRUNK.containsKey(material);
    }

    /**
     * The tree whose foot is nearest to {@code from}, among those with their foot within {@code range} blocks
     * of {@code centre} and not in {@code skip}. Null if there is none.
     */
    public static Tree nearest(Location from, Location centre, double range, Set<Block> skip) {
        return nearest(from, centre, range, skip, tree -> true);
    }

    /** The same, among the trees that are also {@code wanted}. */
    public static Tree nearest(Location from, Location centre, double range, Set<Block> skip, Predicate<Tree> wanted) {
        List<Block> feet = feetAround(centre.getBlock(), range);
        feet.removeAll(skip);
        feet.sort(Comparator.comparingDouble(foot -> middle(foot).distanceSquared(from)));
        for (Block foot : feet) {
            Tree tree = growFrom(foot);
            if (tree.isSeenWhole() && tree.hasGrownLeaves() && wanted.test(tree)) {
                return tree;
            }
        }
        return null;
    }

    public Material sapling() {
        return SAPLING_BY_TRUNK.get(trunk);
    }

    /** Where to walk to: the middle of the foot block, at ground level. */
    public Location standPoint() {
        return foot.getLocation().add(0.5, 0.0, 0.5);
    }

    public boolean footStands() {
        return typeOf(foot) == trunk;
    }

    /** How many of its logs are still there. */
    public int logsStanding() {
        return (int) logs.stream().filter(log -> typeOf(log) == trunk).count();
    }

    /**
     * How many of its logs the companion can cut from the ground: from anywhere it may stop to work, within
     * {@link #STAND_DISTANCE} of the stand point, with eyes this high over the foot's level. It is the reach
     * rule the cutting uses, made safe for any of those spots, so it may count a log short but never one over.
     * Not counted in: ground around the trunk that is higher or lower than the foot.
     */
    public int logsInReachFromGround(double eyeHeight) {
        Location stand = standPoint();
        return (int) logs.stream()
                .filter(log -> Reach.coversFromAnywhereWithin(STAND_DISTANCE, stand.getX(), foot.getY() + eyeHeight,
                        stand.getZ(), log.getX(), log.getY(), log.getZ()))
                .count();
    }

    /**
     * How tall its trunk is, in logs: the tallest unbroken column of logs standing on its foot. For a trunk four
     * logs wide, a column beside the foot, on soil at the foot's level and joined to this tree higher up, counts
     * too, and the tallest of them is the height. A log wall built against the foot is not joined to the tree
     * (see the class comment), so it does not count. Branches and the crown do not count.
     */
    public int trunkHeight() {
        int tallest = columnHeight(foot);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                Block beside = foot.getRelative(dx, 0, dz);
                if ((dx != 0 || dz != 0) && standsOnSoil(beside) && joinsThisTree(beside)) {
                    tallest = Math.max(tallest, columnHeight(beside));
                }
            }
        }
        return tallest;
    }

    private int columnHeight(Block bottom) {
        int height = 0;
        while (height < MOST_LOGS && typeOf(bottom.getRelative(0, height, 0)) == trunk) {
            height++;
        }
        return height;
    }

    private boolean standsOnSoil(Block bottom) {
        return typeOf(bottom) == trunk && Tag.DIRT.isTagged(typeOf(bottom.getRelative(0, -1, 0)));
    }

    private boolean joinsThisTree(Block bottom) {
        for (int dy = 0; dy < columnHeight(bottom); dy++) {
            if (logs.contains(bottom.getRelative(0, dy, 0))) {
                return true;
            }
        }
        return false;
    }

    /**
     * The lowest log still standing that these eyes can reach, the nearest of them first. Null if none but {@code
     * left}.
     */
    public Block lowestLogInReach(Location eye, Predicate<Block> left) {
        return logs.stream()
                .filter(log -> typeOf(log) == trunk && inReach(eye, log) && !left.test(log))
                .min(Comparator.<Block>comparingInt(Block::getY)
                        .thenComparingDouble(log -> middle(log).distanceSquared(eye)))
                .orElse(null);
    }

    /** The nearest grown leaf block of this tree's crown that these eyes can reach. Null if none but {@code left}. */
    public Block leafInReach(Location eye, Predicate<Block> left) {
        Block nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        for (int dx = -CROWN_SIDEWAYS; dx <= CROWN_SIDEWAYS; dx++) {
            for (int dz = -CROWN_SIDEWAYS; dz <= CROWN_SIDEWAYS; dz++) {
                for (int dy = 0; dy < CROWN_HEIGHT; dy++) {
                    Block block = foot.getRelative(dx, dy, dz);
                    double distance = middle(block).distanceSquared(eye);
                    if (distance < nearestDistance && isGrownLeaf(block) && inReach(eye, block)
                            && !left.test(block)) {
                        nearest = block;
                        nearestDistance = distance;
                    }
                }
            }
        }
        return nearest;
    }

    /** For the log, for example "oak tree at 104 101 8". */
    public String describe() {
        return kind() + " tree at " + place();
    }

    /** For the owner, for example "oak at 104 101 8". */
    public String describeForOwner() {
        return kindForOwner() + " at " + place();
    }

    /** What the owner calls a tree of this kind: "oak", "dark oak", and "jungle tree", since "a jungle" is not one. */
    public String kindForOwner() {
        String kind = kind();
        return kind.equals("jungle") ? "jungle tree" : kind;
    }

    private String kind() {
        return trunk.name().toLowerCase(Locale.ROOT).replace("_log", "").replace('_', ' ');
    }

    private String place() {
        return foot.getX() + " " + foot.getY() + " " + foot.getZ();
    }

    private static boolean inReach(Location eye, Block block) {
        return Reach.covers(eye.getX(), eye.getY(), eye.getZ(), block.getX(), block.getY(), block.getZ());
    }

    private static List<Block> feetAround(Block centre, double range) {
        List<Block> feet = new ArrayList<>();
        int reach = (int) Math.ceil(range);
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                if (Math.hypot(dx, dz) > range || !LoadedColumn.isLoaded(centre.getRelative(dx, 0, dz))) {
                    continue;
                }
                for (int dy = -SEARCH_UP_AND_DOWN; dy <= SEARCH_UP_AND_DOWN; dy++) {
                    Block block = centre.getRelative(dx, dy, dz);
                    if (isTrunk(block.getType()) && Tag.DIRT.isTagged(block.getRelative(0, -1, 0).getType())) {
                        feet.add(block);
                    }
                }
            }
        }
        return feet;
    }

    /**
     * What this block is; air, nothing there, where its column is not loaded, which is then not read ({@link LoadedColumn}).
     * In a tree that is taken it cannot decide the choice: every column the choice reads is loaded ({@link #isSeenWhole}).
     */
    private static Material typeOf(Block block) {
        return LoadedColumn.isLoaded(block) ? block.getType() : Material.AIR;
    }

    /** The logs of the foot's kind that belong to its tree, lowest first. See the class comment for the rule. */
    private static Tree growFrom(Block foot) {
        Material kind = typeOf(foot);
        Set<Block> found = new LinkedHashSet<>(List.of(foot));
        Deque<Block> open = new ArrayDeque<>(List.of(foot));
        while (!open.isEmpty() && found.size() < MOST_LOGS) {
            Block log = open.remove();
            boolean trunkGoesStraightUp = typeOf(log.getRelative(0, 1, 0)) == kind;
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        Block next = log.getRelative(dx, dy, dz);
                        if (typeOf(next) == kind && !found.contains(next)
                                && growsOn(dx, dy, dz, trunkGoesStraightUp, next)) {
                            found.add(next);
                            open.add(next);
                        }
                    }
                }
            }
        }
        return new Tree(foot, kind, List.copyOf(found));
    }

    /**
     * True if the log one step away in this direction is the tree growing on: the log straight above, a log
     * diagonally above where the trunk leans, or any neighbour inside the crown.
     *
     * <p>A trunk leans where it has no log straight above and the log diagonally above has none under it. The
     * second half matters: the top of a wall beside a taller trunk also has nothing above it, but the trunk
     * log diagonally above stands on the trunk's own log, so it is another column and not this one leaning.
     */
    private static boolean growsOn(int dx, int dy, int dz, boolean trunkGoesStraightUp, Block next) {
        boolean straightUp = dy == 1 && dx == 0 && dz == 0;
        boolean leaning = dy == 1 && !trunkGoesStraightUp && typeOf(next.getRelative(0, -1, 0)) != typeOf(next);
        return straightUp || leaning || isInCrown(next);
    }

    /** True if a leaf block the game grew is within 2 blocks of this one in every direction. */
    private static boolean isInCrown(Block block) {
        for (int dx = -CROWN_NEAR; dx <= CROWN_NEAR; dx++) {
            for (int dy = -CROWN_NEAR; dy <= CROWN_NEAR; dy++) {
                for (int dz = -CROWN_NEAR; dz <= CROWN_NEAR; dz++) {
                    if (isGrownLeaf(block.getRelative(dx, dy, dz))) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /**
     * True if every column within {@link #SEEN_WHOLE_SIDEWAYS} blocks sideways of each of its logs is loaded, so that
     * nothing it is, or has on it, lies where it cannot be read. Asking loads nothing.
     */
    private boolean isSeenWhole() {
        Set<Long> chunksAsked = new HashSet<>();
        for (Block log : logs) {
            for (int dx = -SEEN_WHOLE_SIDEWAYS; dx <= SEEN_WHOLE_SIDEWAYS; dx++) {
                for (int dz = -SEEN_WHOLE_SIDEWAYS; dz <= SEEN_WHOLE_SIDEWAYS; dz++) {
                    Block column = log.getRelative(dx, 0, dz);
                    long chunk = ((long) (column.getX() >> 4) << 32) ^ ((column.getZ() >> 4) & 0xffffffffL);
                    if (chunksAsked.add(chunk) && !LoadedColumn.isLoaded(column)) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    /** True if a leaf block the game grew is within 2 blocks sideways of its highest log, level with it or up to 4 above. */
    private boolean hasGrownLeaves() {
        Block top = logs.stream().max(Comparator.comparingInt(Block::getY)).orElse(foot);
        for (int dx = -LEAVES_SIDEWAYS; dx <= LEAVES_SIDEWAYS; dx++) {
            for (int dz = -LEAVES_SIDEWAYS; dz <= LEAVES_SIDEWAYS; dz++) {
                for (int dy = 0; dy <= LEAVES_ABOVE; dy++) {
                    if (isGrownLeaf(top.getRelative(dx, dy, dz))) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /**
     * True for a leaf block the game grew; a leaf block a player placed is marked persistent. A block whose column is not
     * loaded is no leaf, and is not read ({@link LoadedColumn}).
     */
    public static boolean isGrownLeaf(Block block) {
        return LoadedColumn.isLoaded(block) && block.getBlockData() instanceof Leaves leaves && !leaves.isPersistent();
    }

    private static Location middle(Block block) {
        return block.getLocation().add(0.5, 0.5, 0.5);
    }
}
