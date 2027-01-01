package dev.hallonia.spike.paper.errand;

import dev.hallonia.spike.paper.world.LoadedColumn;
import dev.hallonia.spike.paper.world.Tree;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Directional;
import org.bukkit.entity.ItemFrame;
import org.bukkit.util.BoundingBox;

/**
 * What a player puts on a tree they are using: a torch to light a path, a lantern, a sign, a ladder, a bee
 * nest or hive, an item frame. A tree with one of these on a log is somebody's, and a companion leaves it
 * standing. Vines and cocoa are not on the list: the game grows them.
 *
 * <p>On a log means: on top of it or hanging under it, whatever the thing is; on a side of it only if it is
 * fixed to a wall (a wall torch, a wall sign, a ladder, a hive), so a torch standing on the ground beside the
 * trunk does not count. A wall-fixed thing beside a log counts even if it hangs on the block next to it: a
 * near miss leaves a tree standing, never a tree with someone's torch on it felled. An item frame counts on
 * the log it hangs on.
 *
 * @platform.paper tree-fixtures: Block#getBlockData instanceof Directional for a wall-fixed block, the LANTERNS
 *     and ALL_SIGNS tags, and Hanging#getAttachedFace for an item frame's log. Tested with a wall torch and an
 *     item frame.
 * @platform.neoforge tree-fixtures: BlockState.hasProperty(HorizontalDirectionalBlock.FACING), BlockTags.LANTERNS
 *     and BlockTags.ALL_SIGNS, and ItemFrame.getDirection for the log it hangs on. Not built.
 */
public final class PlayerFixtures {
    /** One kind of thing a player puts on a tree, with the word the owner is told. */
    private record Fixture(String word, Predicate<Material> isOne) {
    }

    private static final Set<Material> TORCHES = Set.of(
            Material.TORCH, Material.WALL_TORCH,
            Material.SOUL_TORCH, Material.SOUL_WALL_TORCH,
            Material.REDSTONE_TORCH, Material.REDSTONE_WALL_TORCH,
            Material.COPPER_TORCH, Material.COPPER_WALL_TORCH);

    /** The list itself. Item frames are entities, not blocks, and are looked for apart from it. */
    private static final List<Fixture> ON_A_TREE = List.of(
            new Fixture("torch", TORCHES::contains),
            new Fixture("lantern", Tag.LANTERNS::isTagged),
            new Fixture("sign", Tag.ALL_SIGNS::isTagged),
            new Fixture("ladder", kind -> kind == Material.LADDER),
            new Fixture("bee nest", kind -> kind == Material.BEE_NEST),
            new Fixture("beehive", kind -> kind == Material.BEEHIVE));

    private static final String ITEM_FRAME = "item frame";
    private static final List<BlockFace> AROUND = List.of(
            BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST);

    private PlayerFixtures() {
    }

    /** The word for the first thing a player put on one of the tree's logs, or null if there is none. */
    public static String firstOn(Tree tree) {
        for (Block log : tree.logs()) {
            for (BlockFace face : AROUND) {
                String word = fixtureOn(log, face);
                if (word != null) {
                    return word;
                }
            }
        }
        return hasItemFrame(tree) ? ITEM_FRAME : null;
    }

    /**
     * The word for what is on this face of the log; null for nothing, and for a face whose column is not loaded. That null
     * cannot decide a choice: the tree search takes only a tree seen whole, every column within 3 of its logs loaded
     * ({@link Tree}).
     */
    private static String fixtureOn(Block log, BlockFace face) {
        Block next = log.getRelative(face);
        if (!LoadedColumn.isLoaded(next)) {
            return null;
        }
        boolean sideways = face != BlockFace.UP && face != BlockFace.DOWN;
        if (sideways && !(next.getBlockData() instanceof Directional)) {
            return null;
        }
        return ON_A_TREE.stream()
                .filter(fixture -> fixture.isOne().test(next.getType()))
                .map(Fixture::word)
                .findFirst()
                .orElse(null);
    }

    private static boolean hasItemFrame(Tree tree) {
        Set<Block> logs = new HashSet<>(tree.logs());
        BoundingBox around = BoundingBox.of(tree.foot());
        tree.logs().forEach(log -> around.union(BoundingBox.of(log)));
        around.expand(1.0);
        return tree.foot().getWorld().getNearbyEntities(around, ItemFrame.class::isInstance).stream()
                .map(ItemFrame.class::cast)
                .anyMatch(frame -> logs.contains(frame.getLocation().getBlock().getRelative(frame.getAttachedFace())));
    }
}
