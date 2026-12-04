package dev.hallonia.spike.paper;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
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
 * <p>Known limits: a house built of the same logs and touching a tree counts as part of it; a tree whose
 * trunk is four logs wide is seen as one tree but gets one sapling back, which will not grow by itself.
 *
 * @platform.paper tree-search: Block#getType with the DIRT tag for soil, and Leaves#isPersistent on the block
 *     data for grown leaves. Tested with trees built in the arena, not with a tree the game grew.
 * @platform.neoforge tree-search: BlockState.is(BlockTags.DIRT) and the LeavesBlock.PERSISTENT property. Not built.
 */
record Tree(Block foot, Material trunk, List<Block> logs) {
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

    static boolean isTrunk(Material material) {
        return SAPLING_BY_TRUNK.containsKey(material);
    }

    /**
     * The tree whose foot is nearest to {@code from}, among those with their foot within {@code range} blocks
     * of {@code centre} and not in {@code skip}. Null if there is none.
     */
    static Tree nearest(Location from, Location centre, double range, Set<Block> skip) {
        List<Block> feet = feetAround(centre.getBlock(), range);
        feet.removeAll(skip);
        feet.sort(Comparator.comparingDouble(foot -> middle(foot).distanceSquared(from)));
        for (Block foot : feet) {
            Tree tree = growFrom(foot);
            if (tree.hasGrownLeaves()) {
                return tree;
            }
        }
        return null;
    }

    Material sapling() {
        return SAPLING_BY_TRUNK.get(trunk);
    }

    /** Where to walk to: the middle of the foot block, at ground level. */
    Location standPoint() {
        return foot.getLocation().add(0.5, 0.0, 0.5);
    }

    boolean footStands() {
        return foot.getType() == trunk;
    }

    /** How many of its logs are still there. */
    int logsStanding() {
        return (int) logs.stream().filter(log -> log.getType() == trunk).count();
    }

    /** The lowest log still standing that these eyes can reach, the nearest of them first. Null if none. */
    Block lowestLogInReach(Location eye) {
        return logs.stream()
                .filter(log -> log.getType() == trunk && inReach(eye, log))
                .min(Comparator.<Block>comparingInt(Block::getY)
                        .thenComparingDouble(log -> middle(log).distanceSquared(eye)))
                .orElse(null);
    }

    /** The nearest grown leaf block of this tree's crown that these eyes can reach. Null if none. */
    Block leafInReach(Location eye) {
        Block nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        for (int dx = -CROWN_SIDEWAYS; dx <= CROWN_SIDEWAYS; dx++) {
            for (int dz = -CROWN_SIDEWAYS; dz <= CROWN_SIDEWAYS; dz++) {
                for (int dy = 0; dy < CROWN_HEIGHT; dy++) {
                    Block block = foot.getRelative(dx, dy, dz);
                    double distance = middle(block).distanceSquared(eye);
                    if (distance < nearestDistance && isGrownLeaf(block) && inReach(eye, block)) {
                        nearest = block;
                        nearestDistance = distance;
                    }
                }
            }
        }
        return nearest;
    }

    /** For the log, for example "oak tree at 104 101 8". */
    String describe() {
        String kind = trunk.name().toLowerCase(Locale.ROOT).replace("_log", "").replace('_', ' ');
        return kind + " tree at " + foot.getX() + " " + foot.getY() + " " + foot.getZ();
    }

    private static boolean inReach(Location eye, Block block) {
        return Reach.covers(eye.getX(), eye.getY(), eye.getZ(), block.getX(), block.getY(), block.getZ());
    }

    private static List<Block> feetAround(Block centre, double range) {
        List<Block> feet = new ArrayList<>();
        int reach = (int) Math.ceil(range);
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                if (Math.hypot(dx, dz) > range) {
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

    /** Every log of the foot's kind joined to it, corners included, lowest first. */
    private static Tree growFrom(Block foot) {
        Material kind = foot.getType();
        Set<Block> found = new LinkedHashSet<>(List.of(foot));
        Deque<Block> open = new ArrayDeque<>(List.of(foot));
        while (!open.isEmpty() && found.size() < MOST_LOGS) {
            Block log = open.remove();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        Block next = log.getRelative(dx, dy, dz);
                        if (next.getType() == kind && found.add(next)) {
                            open.add(next);
                        }
                    }
                }
            }
        }
        return new Tree(foot, kind, List.copyOf(found));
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

    /** True for a leaf block the game grew; a leaf block a player placed is marked persistent. */
    static boolean isGrownLeaf(Block block) {
        return block.getBlockData() instanceof Leaves leaves && !leaves.isPersistent();
    }

    private static Location middle(Block block) {
        return block.getLocation().add(0.5, 0.5, 0.5);
    }
}
