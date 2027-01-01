package dev.hallonia.spike.paper;

import dev.hallonia.spike.paper.world.FollowSteering;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Item;
import org.bukkit.util.Vector;

/**
 * Two cases of known issue HAL-DEF-12 (issue 215), in the scene of {@code StopsWhenPackFull}: room in the pack for
 * one more log, so that one log is cut and its drop fetched. On the tick that log breaks, the check puts the drop and
 * the body where the case wants them, as {@code gather_breaks_a_leaf_only_the_body_side_meets} does, and the body
 * faces the drop. Each case has a closed way for the straight walk, so the errand must walk round (one walk round),
 * pick the drop up and give up on nothing. Case 2 of the issue, the corner of two solid columns on an exact diagonal,
 * has a unit test only ({@code StraightWayTest}): without the mend the body's first step off the exact line makes one
 * of the two columns the next one asked, so a server scene would end the same with and without it.
 */
final class DropAtACornerChecks {
    private DropAtACornerChecks() {
    }

    /** One drop and one body put in place on the tick the log breaks; the case builds the blocks between them. */
    abstract static class StagedDrop extends GatherChecks.GatherCheck {
        /** How far from its place the body or the drop may be after it was put there. */
        private static final double OFF_BY_AT_MOST = 0.02;
        private static final double NEAR_THE_TRUNK = 2.5;
        private Block foot;
        private boolean broken;
        private boolean staged;
        private boolean putInPlace;
        private Location bodyPlacedAt;
        private Location dropPlacedAt;
        private int stagedAt = -1;
        /** How much higher the body's feet were than the drop once the body rested: NaN until it did. */
        private double bodyHigherBy = Double.NaN;

        /** The blocks of the case, and nothing else. */
        abstract void build(Arena arena);

        /** Where the body is put, facing the drop. */
        abstract Location bodyAt(Arena arena);

        /** Where the drop is put. */
        abstract Location dropAt(Arena arena);

        /** True if the scene is the one the case names, from where the body really stood once it rested, and how high. */
        abstract boolean sceneHappened(Location bodyPlaced, double restedHigherBy);

        /** Takes the blocks of the case down again. */
        abstract void takeDown(Arena arena);

        @Override
        int wanted() {
            return ROOM_FOR_ONE_TREE;
        }

        @Override
        void scene(Arena arena) {
            foot = treeWithRoomForOneMoreLog(arena, this);
            build(arena);
        }

        @Override
        void watch(Arena arena, int tick, List<String> fresh) {
            broken |= !breakTicks(fresh, "oak_log").isEmpty();
            if (staged && Double.isNaN(bodyHigherBy) && tick > stagedAt && body().isOnGround()) {
                bodyPlacedAt = body().getLocation();
                bodyHigherBy = bodyPlacedAt.getY() - dropPlacedAt.getY();
            }
            if (!broken || staged) {
                return;
            }
            Location trunk = foot.getLocation().add(0.5, 0.0, 0.5);
            Item drop = arena.world.getNearbyEntitiesByType(Item.class, trunk.add(0.0, 0.5, 0.0), NEAR_THE_TRUNK,
                    item -> item.getItemStack().getType() == Material.OAK_LOG).stream().findFirst().orElse(null);
            if (drop != null) {
                Location dropAt = dropAt(arena);
                Location bodyAt = bodyAt(arena);
                putInPlace = drop.teleport(dropAt) && body().teleport(bodyAt)
                        && FollowSteering.horizontalDistance(drop.getLocation(), dropAt) <= OFF_BY_AT_MOST
                        && FollowSteering.horizontalDistance(body().getLocation(), bodyAt) <= OFF_BY_AT_MOST;
                drop.setVelocity(new Vector());
                dropPlacedAt = dropAt;
                stagedAt = tick;
                staged = true;
            }
        }

        @Override
        Check.Outcome judge(Arena arena) {
            int standing = logsStanding(foot, ROOM_FOR_ONE_TREE);
            String detail = Checks.fmt("body and drop put in place: %b, the body higher than the drop by %.2f; logs of"
                            + " the tree still there: %d of 4; oak logs picked up: %d, in the pack: %d (63 before),"
                            + " lying in the arena: %d; it left a drop: %d time(s); gave up on a drop: %d time(s);"
                            + " walks round: %d; log: %s",
                    putInPlace, bodyHigherBy, standing, pickedUp("oak_log"), inPack(Material.OAK_LOG),
                    lyingInArena(arena, Material.OAK_LOG), timesSaid("left "), timesSaid("gave up on a drop"),
                    walksRound(), log());
            boolean happened = putInPlace && bodyPlacedAt != null && sceneHappened(bodyPlacedAt, bodyHigherBy);
            if (!happened) {
                return verdict(false, "the scene did not happen; " + detail);
            }
            return verdict(standing == ROOM_FOR_ONE_TREE - 1 && pickedUp("oak_log") == 1
                    && inPack(Material.OAK_LOG) == ONE_SHORT_OF_A_STACK + 1
                    && lyingInArena(arena, Material.OAK_LOG) == 0 && timesSaid("left ") == 0
                    && timesSaid("gave up on a drop") == 0 && walksRound() == 1, detail);
        }

        @Override
        void tidyUp(Arena arena) {
            takeDown(arena);
        }
    }

    /**
     * Case 3: a solid block that only the body's side meets. The body is 3 blocks before the drop on one row, its
     * middle 0.2 from the edge of its column, so its side reaches 0.1 into the next column, where a pillar two blocks
     * high stands a column ahead; the middle's line meets nothing. The straight way is closed by the pillar, so it
     * walks round. Before the mend the way counted as open, the body stood against the pillar, and the drop was given
     * up after 80 ticks (Hypothesis, traced by reading).
     */
    static final class PillarOnlyTheSideMeets extends StagedDrop {
        private static final int PILLAR_DX = 0;
        private static final int PILLAR_DZ = -1;
        private static final double ROW_DZ = -1.7;

        @Override
        public String id() {
            return "gather_walks_round_a_block_only_the_body_side_meets";
        }

        @Override
        public String claim() {
            return "With a solid block two high in the column ahead that only the side of its body meets, and a drop"
                    + " straight ahead, the demo companion walks round the block, picks the drop up and gives up on"
                    + " nothing";
        }

        @Override
        void build(Arena arena) {
            arena.block(PILLAR_DX, 1, PILLAR_DZ, Material.STONE);
            arena.block(PILLAR_DX, 2, PILLAR_DZ, Material.STONE);
        }

        @Override
        Location bodyAt(Arena arena) {
            return arena.at(-1.0, ROW_DZ, Arena.FACING_PLUS_X);
        }

        @Override
        Location dropAt(Arena arena) {
            return arena.at(2.0, ROW_DZ, 0.0F);
        }

        /** The body's middle 0.8 across its column, so its side reaches 0.1 into the pillar's column. */
        @Override
        boolean sceneHappened(Location bodyPlaced, double restedHigherBy) {
            double across = bodyPlaced.getZ() - Math.floor(bodyPlaced.getZ());
            boolean sideOverTheEdge = Math.floor(bodyPlaced.getZ() + 0.3) == Math.floor(bodyPlaced.getZ()) + 1;
            return Math.abs(across - 0.8) <= 0.03 && sideOverTheEdge;
        }

        @Override
        void takeDown(Arena arena) {
            arena.block(PILLAR_DX, 1, PILLAR_DZ, Material.AIR);
            arena.block(PILLAR_DX, 2, PILLAR_DZ, Material.AIR);
        }
    }

    /**
     * Case 1: a drop lying lower than the pickup reaches. Stone one block high in the body's column and in the
     * two columns of the next row beside it; in the row's second column a pillar three high, too high to step on;
     * and the drop on the floor in the row's third column. The body stands on the stone, one block above the drop.
     * The straight way is closed by the
     * pillar, so it walks round over the stone.
     * Before the mend the walk round stopped within 1.225 across of the drop, on the stone, 1 above it, out of the
     * pickup's vertical reach (0.5), and the drop was given up after 80 ticks (Hypothesis, traced by reading).
     */
    static final class LowerDropBeyondAPillar extends StagedDrop {
        private static final int ROW = -2;
        private static final int BODY_DX = 0;

        @Override
        public String id() {
            return "gather_walks_on_to_a_drop_lying_lower_than_the_pickup_reaches";
        }

        @Override
        public String claim() {
            return "With its drop on the floor one block below the stone it stands on, and a pillar too high to step"
                    + " on between them, the demo companion walks round the pillar over the stone and steps down to the"
                    + " drop,"
                    + " picks it up and gives up on nothing";
        }

        @Override
        void build(Arena arena) {
            arena.block(BODY_DX, 1, ROW, Material.STONE);
            arena.block(BODY_DX, 1, ROW + 1, Material.STONE);
            arena.block(BODY_DX + 1, 1, ROW + 1, Material.STONE);
            arena.block(BODY_DX + 1, 1, ROW, Material.STONE);
            arena.block(BODY_DX + 1, 2, ROW, Material.STONE);
            arena.block(BODY_DX + 1, 3, ROW, Material.STONE);
        }

        @Override
        Location bodyAt(Arena arena) {
            return arena.at(BODY_DX, ROW, Arena.FACING_PLUS_X).add(0.0, 1.0, 0.0);
        }

        @Override
        Location dropAt(Arena arena) {
            return arena.at(BODY_DX + 2, ROW, 0.0F);
        }

        /** The body rests on the stone, about one block above the drop. */
        @Override
        boolean sceneHappened(Location bodyPlaced, double restedHigherBy) {
            return Math.abs(restedHigherBy - 1.0) <= 0.1;
        }

        @Override
        void takeDown(Arena arena) {
            for (int dy = 1; dy <= 3; dy++) {
                arena.block(BODY_DX, dy, ROW, Material.AIR);
                arena.block(BODY_DX, dy, ROW + 1, Material.AIR);
                arena.block(BODY_DX + 1, dy, ROW + 1, Material.AIR);
                arena.block(BODY_DX + 1, dy, ROW, Material.AIR);
            }
        }
    }
}
