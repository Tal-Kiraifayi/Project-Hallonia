package dev.hallonia.spike.core;

import java.util.Optional;
import java.util.OptionalDouble;

/**
 * Where one step takes a body from a cell, in one of the eight directions across: level, up by a jump, or down
 * a drop it can take unhurt. Both the search and the steering ask this, so a step the steering jumps is a step
 * the search would plan, and no other.
 *
 * <p>The game's own rules for a walking mob, read from the 26.1.2 source ({@code WalkNodeEvaluator}):
 * <ul>
 *   <li>Up: {@code findAcceptedNode} turns a neighbour away when its floor is more than
 *       {@code getMobJumpHeight()} above the floor here, which is {@code DEFAULT_MOB_JUMP_HEIGHT}, 1.125, for a
 *       mob with the default step height. A full block (1.0) is jumped; a fence or a wall (1.5) is not.</li>
 *   <li>A jump needs room overhead: {@code getNeighbors} allows a jump only when the cell above the mob is
 *       passable.</li>
 *   <li>Down: {@code tryFindFirstGroundNodeBelow} looks no further down than {@code getMaxFallDistance()},
 *       which is 3 for a mob with no target ({@code LivingEntity.getComfortableFallDistance(0)}).</li>
 *   <li>No cutting corners: {@code isDiagonalValid} allows a diagonal only when both cells beside it are open
 *       at this height.</li>
 * </ul>
 * Left out: a mob with a target may drop further when it has health to spare; this body never does.
 *
 * <p>Hallonia's own, where the game's rule lets a mob plan what it cannot walk: every step is also asked whether
 * the body can cross the edge between the two cells ({@link Terrain#hasRoomAcross}), at the height it crosses
 * at: the higher of the two floors for a level step or a rise, the floor it lands on for a jump, its own floor
 * for a drop (it moves across, then falls). The game checks a mob's box along a step only when it starts beside a
 * fence or a closed door ({@code canReachWithoutCollision}), so it plans across the board of a trapdoor set
 * upright and past the end of one on a corner, where a body is then stuck. Also Hallonia's own: a diagonal step
 * that takes a jump, onto a block or up a rise of more than a step in the same cell, needs both cells beside it open
 * one block up too, where the jump carries the body; the game's {@code isDiagonalValid} asks only at this height.
 * And a drop is judged by the fall from floor to floor as well as by blocks: no more than {@link #SAFE_DROP}, the
 * game's safe fall distance ({@code Attributes.SAFE_FALL_DISTANCE}, 3.0; fall damage is the fall less that, rounded
 * down, {@code LivingEntity.calculateFallDamage}, 26.3). Counted by blocks only, as the game counts, a drop off a
 * slab or a path is up to a block longer (3.5, 3.9375), which costs nothing only by that rounding, with nothing
 * to spare for the height of a jump or a landing a little lower.
 */
public final class Steps {
    /** The game's jump height for a walking mob: {@code WalkNodeEvaluator.DEFAULT_MOB_JUMP_HEIGHT}. */
    public static final double JUMP_HEIGHT = 1.125;
    /** The game's default step height ({@code Attributes.STEP_HEIGHT}, 0.6): a rise walked up with no jump. */
    public static final double STEP_HEIGHT = 0.6;
    /**
     * The game's safe drop for a mob with no target, in blocks ({@code LivingEntity.getMaxFallDistance()}, 3), and,
     * by Hallonia's own rule above, the most a drop may fall from floor to floor.
     */
    public static final int SAFE_DROP = 3;
    /** The most blocks a step lands above the cell it starts from: {@link #next} tries the level cell and the one above it. */
    static final int HIGHEST_CLIMB = 1;

    /** The eight directions across, as (dx, dz): the four sides first, then the four corners. */
    static final int[][] DIRECTIONS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};

    private Steps() {
    }

    /**
     * The cell one step from {@code from} lands in, in the direction (dx, dz), each of -1, 0 or 1 and not both
     * 0; empty if the body cannot take that step.
     */
    public static Optional<Cell> next(Terrain terrain, Cell from, int dx, int dz) {
        double floorHere = floorOf(terrain, from);
        boolean diagonal = dx != 0 && dz != 0;
        if (diagonal && !cornerIsOpen(terrain, from, dx, dz, from.y())) {
            return Optional.empty();
        }
        Cell level = from.offset(dx, 0, dz);
        OptionalDouble levelFloor = terrain.standingHeight(level);
        if (levelFloor.isPresent()) {
            double floorThere = levelFloor.getAsDouble();
            boolean canCross = terrain.hasRoomAcross(from.x(), from.z(), dx, dz, Math.max(floorHere, floorThere));
            boolean jumpsACorner = diagonal && floorThere - floorHere > STEP_HEIGHT;
            boolean canJumpTheCorner = !jumpsACorner || cornerIsOpen(terrain, from, dx, dz, from.y() + 1);
            return canCross && canJumpTheCorner && canRiseTo(terrain, from, floorHere, floorThere) ? Optional.of(level) : Optional.empty();
        }
        if (!terrain.hasRoom(level)) {
            return jumpOnto(terrain, from, floorHere, level.above(), diagonal, dx, dz);
        }
        if (!terrain.hasRoomAcross(from.x(), from.z(), dx, dz, floorHere)) {
            return Optional.empty();
        }
        return dropFrom(terrain, level, floorHere);
    }

    /** True if the step lands one block higher. Whether it takes a jump is {@link #needsJump}'s call. */
    public static boolean isClimb(Cell from, Cell to) {
        return to.y() > from.y();
    }

    /**
     * True if the floor there is higher than a body walks up without jumping ({@link #STEP_HEIGHT}). From a
     * field's farmland onto the grass beside it is a block higher by cell, but not by a jump.
     */
    public static boolean needsJump(Terrain terrain, Cell from, Cell to) {
        return floorOf(terrain, to) - floorOf(terrain, from) > STEP_HEIGHT;
    }

    /** Where a body in this cell stands. A body that is where it cannot stand (half way up a jump) is taken to be on its floor. */
    static double floorOf(Terrain terrain, Cell cell) {
        return terrain.standingHeight(cell).orElse(cell.y());
    }

    private static boolean canRiseTo(Terrain terrain, Cell from, double floorHere, double floorThere) {
        double rise = floorThere - floorHere;
        return rise <= STEP_HEIGHT || (rise <= JUMP_HEIGHT && terrain.hasRoom(from.above()));
    }

    private static Optional<Cell> jumpOnto(Terrain terrain, Cell from, double floorHere, Cell up, boolean diagonal, int dx, int dz) {
        if (!terrain.hasRoom(from.above()) || (diagonal && !cornerIsOpen(terrain, from, dx, dz, up.y()))) {
            return Optional.empty();
        }
        OptionalDouble upFloor = terrain.standingHeight(up);
        if (upFloor.isEmpty() || upFloor.getAsDouble() - floorHere > JUMP_HEIGHT
                || !terrain.hasRoomAcross(from.x(), from.z(), dx, dz, upFloor.getAsDouble())) {
            return Optional.empty();
        }
        return Optional.of(up);
    }

    /** The first floor below, if the fall onto it from {@code floorHere} is no more than {@link #SAFE_DROP}. */
    private static Optional<Cell> dropFrom(Terrain terrain, Cell over, double floorHere) {
        for (int depth = 1; depth <= SAFE_DROP; depth++) {
            Cell below = over.offset(0, -depth, 0);
            OptionalDouble landing = terrain.standingHeight(below);
            if (landing.isPresent()) {
                return floorHere - landing.getAsDouble() <= SAFE_DROP ? Optional.of(below) : Optional.empty();
            }
            if (!terrain.hasRoom(below)) {
                return Optional.empty();
            }
        }
        return Optional.empty();
    }

    private static boolean cornerIsOpen(Terrain terrain, Cell from, int dx, int dz, int y) {
        return terrain.hasRoom(from.x() + dx, y, from.z()) && terrain.hasRoom(from.x(), y, from.z() + dz);
    }
}
