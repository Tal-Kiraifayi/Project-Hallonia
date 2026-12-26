package dev.hallonia.spike.core;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Where companions stand guard at night, and who stands where: one post for one companion, so that no two stand in one
 * spot. A post is a cell two blocks from the bed (across, counting from the nearer of its two blocks), which leaves
 * the ring of cells right beside the bed free, where the owner gets up. A guard who finds no way to a post stands where
 * it is, which this rule does not choose and which can be beside the bed. One book for the whole server, as for the beds
 * ({@link BedMarks}). Asked and changed on the server thread only.
 */
public final class GuardPosts {
    /** How far from the bed the nearest posts are: the ring beyond the cells beside it. */
    public static final int DISTANCE = 2;
    /** The farthest ring a post is taken from, when those nearer have no reachable post. */
    public static final int FARTHEST = 4;
    /** How far from the bed's height a post may stand, up or down. */
    static final int HEIGHT_SLACK = 1;

    private record Post(String world, Cell cell) {
    }

    private final Map<Object, Post> held = new IdentityHashMap<>();

    /**
     * The cells where a guard may stand for the bed whose head is {@code head} and which points (dx, dz) from its
     * foot, before the world is asked: two blocks from the nearer half of the bed across, at the bed's height or a
     * block up or down.
     */
    public static List<Cell> cellsAround(Cell head, int dx, int dz) {
        return cellsAround(head, dx, dz, DISTANCE);
    }

    /** As {@link #cellsAround(Cell, int, int)}, for the ring {@code out} blocks from the bed, from 2 to 4. */
    public static List<Cell> cellsAround(Cell head, int dx, int dz, int out) {
        Cell foot = head.offset(-dx, 0, -dz);
        int low = Math.min(head.x(), foot.x());
        int high = Math.max(head.x(), foot.x());
        int near = Math.min(head.z(), foot.z());
        int far = Math.max(head.z(), foot.z());
        List<Cell> cells = new ArrayList<>();
        for (int x = low - out; x <= high + out; x++) {
            for (int z = near - out; z <= far + out; z++) {
                int outHere = Math.max(Math.max(low - x, x - high), Math.max(near - z, z - far));
                if (outHere == out) {
                    for (int rise = -HEIGHT_SLACK; rise <= HEIGHT_SLACK; rise++) {
                        cells.add(new Cell(x, head.y() + rise, z));
                    }
                }
            }
        }
        return cells;
    }

    /** True if some other holder has this post. */
    public boolean isHeldByAnother(String world, Cell cell, Object holder) {
        return held.entrySet().stream()
                .anyMatch(e -> e.getKey() != holder && e.getValue().equals(new Post(world, cell)));
    }

    /**
     * Gives the post to the holder, which gives up the one it had. False, and nothing changed, if another holds it.
     */
    public boolean claim(String world, Cell cell, Object holder) {
        if (isHeldByAnother(world, cell, holder)) {
            return false;
        }
        held.put(holder, new Post(world, cell));
        return true;
    }

    /** Every post in this box of this world is given up: a scene of the checks has ended, and what held them is gone. */
    public void releaseWithin(String world, int minX, int maxX, int minZ, int maxZ) {
        held.values().removeIf(post -> post.world().equals(world) && post.cell().x() >= minX && post.cell().x() <= maxX
                && post.cell().z() >= minZ && post.cell().z() <= maxZ);
    }

    /** The cell this holder has, or null. */
    public Cell postOf(Object holder) {
        Post post = held.get(holder);
        return post == null ? null : post.cell();
    }

    /** The holder has no post any more. Safe when it had none. */
    public void release(Object holder) {
        held.remove(holder);
    }

    /** How many posts are held, for the checks. */
    public int count() {
        return held.size();
    }
}
