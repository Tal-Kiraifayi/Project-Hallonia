package dev.hallonia.spike;

import static dev.hallonia.spike.CheckAnswers.fmt;

import dev.hallonia.spike.core.Gait;
import java.util.List;
import net.minecraft.world.entity.decoration.Mannequin;

/**
 * A mannequin walked at a sprint by the mod's {@link InputWalker} moves as a sprinting player does (issue 195, the
 * owner's ruling "Like a player"): the share of its speed kept in water, and the push in the air. Both are worked out
 * from the game's own rule, not from a run. The names, scenes and bounds are the Paper plugin's (its
 * {@code SprintChecks}), written out here.
 */
final class SprintChecks {
    private static final double INPUT_DAMPING = 0.98;

    private SprintChecks() {
    }

    static List<Check> all() {
        return List.of(new SprintThroughWater(), new SprintingJump());
    }

    /**
     * A sprinting player in water: the push {@code p = 0.02 * 0.98} a tick, then its speed times 0.9
     * ({@code LivingEntity.travelInWater}), so the speed before the move is {@code p (1 - 0.9^k) / (1 - 0.9)} on tick
     * k. Summed over the 79 ticks that moved it: {@code p / 0.1 * (n - 9 (1 - 0.9^n))}, 13.72 blocks. A body that keeps
     * the walk's 0.8 covers 7.35 (walk_parity_water).
     */
    private static final class SprintThroughWater implements Check {
        private static final int TICKS_MOVED = 79;
        private static final int AT_TICK = 80;
        private static final double PUSH = 0.02 * INPUT_DAMPING;
        private static final double KEEP = 0.9;
        private static final double TOLERANCE = 0.5;
        private Mannequin mannequin;
        private InputWalker walker;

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
            Checks.flood(arena);
            mannequin = arena.mannequin(-10, 0, Arena.FACING_PLUS_X);
            walker = new InputWalker(mannequin);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            mannequin.setYRot(Arena.FACING_PLUS_X);
            walker.step(Arena.FACING_PLUS_X, Gait.SPRINTING);
            if (tick < AT_TICK) {
                return null;
            }
            double blocks = mannequin.getX() - arena.x(-10);
            double drift = Math.abs(mannequin.getZ() - arena.z(0));
            double expected = expectedBlocks();
            String detail = fmt("%.2f blocks in %d ticks (a player's %.2f), drift %.3f, in water %b", blocks, AT_TICK,
                    expected, drift, mannequin.isInWater());
            return new Outcome(Math.abs(blocks - expected) < TOLERANCE && drift < TOLERANCE, detail);
        }

        private static double expectedBlocks() {
            double lag = KEEP / (1.0 - KEEP);
            return PUSH / (1.0 - KEEP) * (TICKS_MOVED - lag * (1.0 - Math.pow(KEEP, TICKS_MOVED)));
        }
    }

    /**
     * A sprinting jump, measured by what the body did. In the air the game keeps 0.91 of the speed across, after the
     * push of the tick: {@code v' = 0.91 (v + p)}, with {@code p} 0.026 times the input damping 0.98 for a sprint. So
     * after each tick that began and ended in the air, the speed read is 0.91 times the speed read before the walking
     * call plus 0.02548. A walk's push, 0.0196, would leave it 0.0053 lower; the tolerance is 0.0005.
     */
    private static final class SprintingJump implements Check {
        private static final double AIR_KEEP = 0.91;
        private static final double PUSH = 0.026 * INPUT_DAMPING;
        private static final int JUMPS_AT = 30;
        private static final int AT_TICK = 55;
        private static final int FEWEST_AIR_TICKS = 5;
        private static final double TOLERANCE = 0.0005;
        private Mannequin mannequin;
        private InputWalker walker;
        private boolean wasOffTheGround;
        private double speedBeforeTheCall;
        private int airTicks;
        private double furthestOff;

        @Override
        public String id() {
            return "sprint_jump_pushes_a_players_twenty_six_thousandths";
        }

        @Override
        public String claim() {
            return "A sprinting mannequin that jumps has, after each tick in the air, 0.91 of its speed before the push"
                    + " plus 0.02548 (0.026 times 0.98) in x, not the walk's 0.0196";
        }

        @Override
        public int timeoutTicks() {
            return 80;
        }

        @Override
        public void start(Arena arena) {
            mannequin = arena.mannequin(-10, 0, Arena.FACING_PLUS_X);
            walker = new InputWalker(mannequin);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            boolean offTheGround = !mannequin.onGround();
            double speed = mannequin.getDeltaMovement().x;
            if (tick > JUMPS_AT && wasOffTheGround && offTheGround) {
                airTicks++;
                furthestOff = Math.max(furthestOff, Math.abs(speed - AIR_KEEP * (speedBeforeTheCall + PUSH)));
            }
            wasOffTheGround = offTheGround;
            speedBeforeTheCall = speed;
            mannequin.setJumping(tick == JUMPS_AT);
            mannequin.setYRot(Arena.FACING_PLUS_X);
            walker.step(Arena.FACING_PLUS_X, Gait.SPRINTING);
            if (tick < AT_TICK) {
                return null;
            }
            String detail = fmt("%d ticks in the air (at least %d); the speed was at most %.5f from 0.91 (v + %.5f)"
                    + " (under %.4f; a walk's push would be 0.0053 off)", airTicks, FEWEST_AIR_TICKS, furthestOff, PUSH,
                    TOLERANCE);
            return new Outcome(airTicks >= FEWEST_AIR_TICKS && furthestOff < TOLERANCE, detail);
        }
    }
}
