package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Gait;
import dev.hallonia.spike.paper.world.Walker;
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
        return List.of(new SprintThroughWater(), new SprintingJump(), new SprintAfloat());
    }

    /**
     * A sprinting player in water: the push {@code p = 0.02 * 0.98} a tick, then its speed times 0.9
     * ({@code LivingEntity.travelInWater}), so the speed before the move is {@code p (1 - 0.9^k) / (1 - 0.9)} on tick
     * k. Summed over the ticks that moved it: {@code p / 0.1 * (n - 9 (1 - 0.9^n))}. With n = 79 (the walking check
     * {@code walk_water} reads 7.35 by the same sum at keep 0.8, n = 79) that is 13.72 blocks; a body that keeps 0.8
     * covers 7.35.
     *
     * @platform.paper sprint-like-a-player: see Walker. Tested in server run 188 (GitHub run 53145179547 at 45427a29), five of five passes.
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
     * A sprinting jump, measured by what the body did, not by what the walker added. In the air the game keeps 0.91 of
     * the speed across ({@code LivingEntity.travelInAir}, as {@code MovementChecks} has it), after the push of the
     * tick: {@code v' = 0.91 (v + p)}, with {@code p} 0.026 times the input damping 0.98 for a sprint, 0.0196 for a
     * walk. So each tick that began and ended in the air, the speed read now is 0.91 times the speed read before the
     * walking call plus 0.02548. A walk's push would leave it 0.0053 lower; the tolerance is 0.0005.
     *
     * @platform.paper sprint-like-a-player: see Walker. Tested in server run 188 (GitHub run 53145179547 at 45427a29), five of five passes.
     */
    private static final class SprintingJump implements Check {
        private static final float AIR_DRAG = 0.91F;
        private static final int SPRINTS_UNTIL = 30;
        private static final int JUMPS_AT = 30;
        private static final int AT_TICK = 55;
        private static final int FEWEST_AIR_TICKS = 5;
        private static final double TOLERANCE = 0.0005;
        private Mannequin mannequin;
        private Walker walker;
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
            arena.floor(Material.STONE);
            mannequin = arena.mannequin(-10, 0);
            walker = new Walker(mannequin);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            boolean offTheGround = !mannequin.isOnGround();
            double speed = mannequin.getVelocity().getX();
            if (tick > SPRINTS_UNTIL && wasOffTheGround && offTheGround) {
                airTicks++;
                double expected = AIR_DRAG * (speedBeforeTheCall + SPRINTING_AIR_PUSH);
                furthestOff = Math.max(furthestOff, Math.abs(speed - expected));
            }
            mannequin.setJumping(tick == JUMPS_AT);
            mannequin.setRotation(Arena.FACING_PLUS_X, 0.0F);
            wasOffTheGround = offTheGround;
            speedBeforeTheCall = speed;
            walker.step(Arena.FACING_PLUS_X, Gait.SPRINTING);
            if (tick < AT_TICK) {
                return null;
            }
            String detail = Checks.fmt("%d ticks in the air; the speed was at most %.5f from 0.91 (v + %.5f)"
                    + " (a walk's push %.5f would be 0.0053 off)", airTicks, furthestOff, SPRINTING_AIR_PUSH,
                    WALKING_AIR_PUSH);
            boolean right = airTicks >= FEWEST_AIR_TICKS && furthestOff < TOLERANCE;
            return right ? Outcome.pass(detail) : Outcome.fail(detail);
        }
    }

    /**
     * Sprinting afloat over deep water: a pool three blocks deep under open sky, walled at its ends and sides, the body
     * dropped in from above and kept up by asking it to jump while in water, as the follow does, and walked at a
     * sprint. The roof stays away so that the body can come up out of the water and fall back in (under the roof,
     * 4.0 above the floor, the feet stay 0.69 or more under the surface at 2.89, and it never bobs).
     *
     * <p>Two things are read. (1) The mean speed across over ticks 30 to 70. Bounds from the rule: a walk's top speed
     * in water is {@code 0.0196 / (1 - 0.8)}, 0.098 a tick, and in the air {@code 0.0196 / (1 - 0.91)}, 0.218; a body
     * that bobs spends at most a third of its ticks in the air, so a walk's mean is under 0.098 + (0.218 - 0.098) / 3 =
     * 0.138. A sprint in water settles at {@code 0.0196 / (1 - 0.9)}, 0.196 and in the air at
     * {@code 0.02548 / (1 - 0.91)}, 0.283, so a sprinting player's mean is above 0.15 once up to speed, never above
     * 0.283. (2) Every tick that began out of the water, told by what the body did and not by what was read: it
     * kept the air's 0.91 of the speed the walker had set (a share above 0.855, half way between 0.8 and 0.91), not
     * the water's 0.8. There is no slowdown to make good after it, so the walk adds only its push to the speed
     * (0.0196 read in water, 0.02548 in the air; the tolerance 0.0001 is float rounding). A walk that makes it good
     * as well adds 0.125 of the speed more, about 0.02. At least one such tick must happen, or the check says so and
     * fails: the drop in from above makes them. A body that leaves the water and falls straight back in, read wet
     * both times, counts the same way if it happens.
     *
     * @platform.paper sprint-like-a-player: see Walker. Tested in server run 188 (GitHub run 53145179547 at 45427a29), five of five passes.
     */
    private static final class SprintAfloat implements Check {
        private static final int DEPTH = 3;
        private static final double DROP_ABOVE_THE_FLOOR = DEPTH + 1.5;
        private static final int FROM_TICK = 30;
        private static final int AT_TICK = 70;
        private static final double ABOVE_A_WALK = 0.15;
        private static final double BELOW_THE_AIR_TOP = 0.283;
        private static final double TOLERANCE = 0.0001;
        private static final double AIR_SHARE_FROM = 0.855;
        private static final double MIN_SPEED_SET = 0.05;
        private Mannequin mannequin;
        private Walker walker;
        private double xAtStart;
        private double speedSet;
        private int ticksBeganOutOfWater;
        private double mostOverThePush;

        @Override
        public String id() {
            return "sprint_afloat_over_deep_water_is_faster_than_a_walk_and_not_faster_than_a_player";
        }

        @Override
        public String claim() {
            return "Sprinting afloat over water three deep under open sky, a mannequin goes between 0.15 and 0.283"
                    + " blocks a tick across (a walk afloat, under 0.138) over the 40 ticks from the 30th, and the"
                    + " walk after each fall into water adds the water's push of 0.0196 and no more";
        }

        @Override
        public int timeoutTicks() {
            return 100;
        }

        @Override
        public void start(Arena arena) {
            arena.openToTheSky();
            arena.floor(Material.STONE);
            for (int dx = -15; dx <= 15; dx++) {
                for (int dz = -6; dz <= 6; dz++) {
                    boolean wall = Math.abs(dx) == 15 || Math.abs(dz) == 6;
                    for (int dy = 1; dy <= DEPTH + 1; dy++) {
                        arena.block(dx, dy, dz, wall ? Material.STONE : dy <= DEPTH ? Material.WATER : Material.AIR);
                    }
                }
            }
            mannequin = arena.mannequin(-10, 0);
            mannequin.teleport(arena.at(-10, 0, Arena.FACING_PLUS_X).add(0.0, DROP_ABOVE_THE_FLOOR, 0.0));
            walker = new Walker(mannequin);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            boolean inWater = mannequin.isInWater();
            mannequin.setJumping(inWater);
            mannequin.setRotation(Arena.FACING_PLUS_X, 0.0F);
            Vector kept = mannequin.getVelocity();
            double speedNow = Math.hypot(kept.getX(), kept.getZ());
            walker.step(Arena.FACING_PLUS_X, Gait.SPRINTING);
            Vector set = mannequin.getVelocity();
            double speedAfter = Math.hypot(set.getX(), set.getZ());
            if (speedSet > MIN_SPEED_SET && speedNow / speedSet > AIR_SHARE_FROM && speedNow / speedSet < 1.0) {
                ticksBeganOutOfWater++;
                double push = inWater ? WATER_PUSH : SPRINTING_AIR_PUSH;
                mostOverThePush = Math.max(mostOverThePush, speedAfter - speedNow - push);
            }
            speedSet = speedAfter;
            double x = mannequin.getLocation().getX();
            if (tick == FROM_TICK) {
                xAtStart = x;
            }
            if (tick < AT_TICK) {
                return null;
            }
            double mean = (x - xAtStart) / (AT_TICK - FROM_TICK);
            String detail = Checks.fmt("%.4f blocks a tick across ticks %d to %d (more than %.2f, at most %.3f); %d"
                    + " ticks began out of the water, the walk after one added at most %.5f over its push (at most"
                    + " %.4f)", mean, FROM_TICK, AT_TICK, ABOVE_A_WALK, BELOW_THE_AIR_TOP, ticksBeganOutOfWater,
                    mostOverThePush, TOLERANCE);
            if (ticksBeganOutOfWater == 0) {
                return Outcome.fail("no tick began out of the water, so the walk after one was not read: " + detail);
            }
            boolean right = mean > ABOVE_A_WALK && mean <= BELOW_THE_AIR_TOP && mostOverThePush <= TOLERANCE;
            return right ? Outcome.pass(detail) : Outcome.fail(detail);
        }
    }
}
