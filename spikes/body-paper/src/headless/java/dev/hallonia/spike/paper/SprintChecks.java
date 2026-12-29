package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Gait;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.entity.Mannequin;
import org.bukkit.util.Vector;

/**
 * Checks that a companion sprints as a player does (issue 195, the owner's ruling "Like a player"): the push in the
 * air and the share of its speed kept in water. Both are worked out from the game's own rule, not from a run.
 */
final class SprintChecks {
    private static final double INPUT_DAMPING = 0.98;
    private static final double WALKING_AIR_PUSH = 0.02 * INPUT_DAMPING;
    private static final double SPRINTING_AIR_PUSH = 0.026 * INPUT_DAMPING;
    private static final double SPRINTING_WATER_KEEP = 0.9;
    private static final double WATER_PUSH = 0.02 * INPUT_DAMPING;

    private SprintChecks() {
    }

    static List<Check> all() {
        return List.of(new SprintThroughWater(), new SprintingJump());
    }

    /**
     * A sprinting player in water: the push {@code p = 0.02 * 0.98} a tick, then its speed times 0.9
     * ({@code LivingEntity.travelInWater}), so the speed before the move is {@code p (1 - 0.9^k) / (1 - 0.9)} on tick
     * k. Summed over the ticks that moved it: {@code p / 0.1 * (n - 9 (1 - 0.9^n))}. With n = 79 (the walking check
     * {@code walk_water} reads 7.35 by the same sum at keep 0.8, n = 79) that is 13.72 blocks; a body that keeps 0.8
     * covers 7.35.
     *
     * @platform.paper sprint-like-a-player: see Walker. Hypothesis: not run on a server.
     */
    private static final class SprintThroughWater implements Check {
        private static final int TICKS_MOVED = 79;
        private static final int AT_TICK = 80;
        private static final double TOLERANCE = 0.5;
        private Mannequin mannequin;
        private Walker walker;

        @Override
        public String id() {
            return "sprint_through_water_keeps_a_players_nine_tenths";
        }

        @Override
        public String claim() {
            return "Walked at a sprint in water for 80 ticks, a mannequin covers what a sprinting player does, about"
                    + " 13.7 blocks (a walk covers 7.35), within half a block";
        }

        @Override
        public int timeoutTicks() {
            return 100;
        }

        @Override
        public void start(Arena arena) {
            arena.floor(Material.STONE);
            arena.flood();
            mannequin = arena.mannequin(-10, 0);
            walker = new Walker(mannequin);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            mannequin.setRotation(Arena.FACING_PLUS_X, 0.0F);
            walker.step(Arena.FACING_PLUS_X, Gait.SPRINTING);
            if (tick < AT_TICK) {
                return null;
            }
            double blocks = mannequin.getLocation().getX() - arena.x(-10);
            double drift = Math.abs(mannequin.getLocation().getZ() - arena.z(0));
            double expected = expectedBlocks();
            String detail = Checks.fmt("%.2f blocks in %d ticks (a player's %.2f), drift %.3f, in water %b", blocks,
                    AT_TICK, expected, drift, mannequin.isInWater());
            return Math.abs(blocks - expected) < TOLERANCE && drift < TOLERANCE ? Outcome.pass(detail)
                    : Outcome.fail(detail);
        }

        private static double expectedBlocks() {
            double settled = WATER_PUSH / (1.0 - SPRINTING_WATER_KEEP);
            double lag = SPRINTING_WATER_KEEP / (1.0 - SPRINTING_WATER_KEEP);
            return settled * (TICKS_MOVED - lag * (1.0 - Math.pow(SPRINTING_WATER_KEEP, TICKS_MOVED)));
        }
    }

    /**
     * A sprinting player in the air gains {@code 0.026} a tick ({@code Player.getFlyingSpeed}) times the input damping
     * 0.98: 0.02548 in x on every tick off the ground, where a walk gains 0.0196. Read as the change in the body's own
     * velocity across the walking call, which only the push changes.
     *
     * @platform.paper sprint-like-a-player: see Walker. Hypothesis: not run on a server.
     */
    private static final class SprintingJump implements Check {
        private static final int SPRINTS_UNTIL = 30;
        private static final int JUMPS_AT = 30;
        private static final int AT_TICK = 55;
        private static final int FEWEST_AIR_TICKS = 5;
        private static final double TOLERANCE = 0.0005;
        private Mannequin mannequin;
        private Walker walker;
        private int airTicks;
        private double furthestOff;

        @Override
        public String id() {
            return "sprint_jump_pushes_a_players_twenty_six_thousandths";
        }

        @Override
        public String claim() {
            return "A sprinting mannequin that jumps gains 0.02548 (0.026 times 0.98) a tick of its speed in x while"
                    + " off the ground, not the walk's 0.0196";
        }

        @Override
        public int timeoutTicks() {
            return 80;
        }

        @Override
        public void start(Arena arena) {
            arena.floor(Material.STONE);
            mannequin = arena.mannequin(-10, 0);
            walker = new Walker(mannequin);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            mannequin.setJumping(tick == JUMPS_AT);
            mannequin.setRotation(Arena.FACING_PLUS_X, 0.0F);
            boolean offTheGround = !mannequin.isOnGround();
            Vector before = mannequin.getVelocity();
            walker.step(Arena.FACING_PLUS_X, Gait.SPRINTING);
            if (offTheGround && tick > SPRINTS_UNTIL) {
                airTicks++;
                double gained = mannequin.getVelocity().getX() - before.getX();
                furthestOff = Math.max(furthestOff, Math.abs(gained - SPRINTING_AIR_PUSH));
            }
            if (tick < AT_TICK) {
                return null;
            }
            String detail = Checks.fmt("%d ticks off the ground; the push was at most %.5f from %.5f (a walk's %.5f)",
                    airTicks, furthestOff, SPRINTING_AIR_PUSH, WALKING_AIR_PUSH);
            boolean right = airTicks >= FEWEST_AIR_TICKS && furthestOff < TOLERANCE;
            return right ? Outcome.pass(detail) : Outcome.fail(detail);
        }
    }
}
