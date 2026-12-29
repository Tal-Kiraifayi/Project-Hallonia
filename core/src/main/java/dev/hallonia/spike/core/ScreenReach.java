package dev.hallonia.spike.core;

/**
 * How near an owner must be to a companion for a screen of theirs to stay open, with no game classes: the game's
 * rule for a chest. A container's menu stays valid while the nearest point of its block is less than the block
 * interaction range plus 4 blocks from the player's eyes ({@code AbstractContainerMenu.stillValid}, which asks
 * {@code Player.isWithinBlockInteractionRange(pos, 4.0)}; the range is {@link Reach#BLOCK_REACH}). A companion is no
 * block, so the nearest point of their body's box stands for the block's cube. Another world is always too far.
 *
 * <p>4.5 is the survival range. In creative the game's range is 5.0 and a chest allows 9 blocks; this rule takes the
 * survival figure for both, and the creative figure is not asked for.
 *
 * <p>The owner's decision, issue 115, 2026-12-25: the request screen opens only when near, "about as for a chest",
 * and closes if they walk away.
 */
public final class ScreenReach {
    /** What the game lets a container stay open beyond the interaction range. */
    public static final double CONTAINER_LEEWAY = 4.0;
    public static final double LIMIT = Reach.BLOCK_REACH + CONTAINER_LEEWAY;

    private ScreenReach() {
    }

    /**
     * True if the nearest point of the body's box is less than {@link #LIMIT} blocks from the eyes.
     *
     * @param eyes the owner's eyes
     * @param feet the middle of the bottom face of the body's box
     * @param width the box's width, both ways
     * @param height the box's height
     */
    public static boolean covers(Position eyes, Position feet, double width, double height) {
        if (!eyes.world().equals(feet.world())) {
            return false;
        }
        double half = width / 2;
        double dx = Reach.gap(eyes.x(), feet.x() - half, feet.x() + half);
        double dy = Reach.gap(eyes.y(), feet.y(), feet.y() + height);
        double dz = Reach.gap(eyes.z(), feet.z() - half, feet.z() + half);
        return dx * dx + dy * dy + dz * dz < LIMIT * LIMIT;
    }
}
