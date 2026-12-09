import java.util.SplittableRandom;

/**
 * An estimate of how late the vex's first charge comes in the NeoForge spike's vex_hunt_goal check, in its closed room:
 * a Monte Carlo run of a model of the game's 26.3 rules, written here from reading the game's classes. No game code is
 * copied in; the classes and methods it follows are named below. It backs the comment on VEX_LIMIT in Checks.java. It
 * is not part of the build: Gradle compiles only src/.
 *
 * <p>Run with Java 25 from this folder: {@code java VexSim.java <runs> <seed>}. output-seed-1.txt and output-seed-2.txt
 * are 10,000,000 runs each, with seeds 1 and 2. Each prints the median first-charge tick and the share of runs with no
 * charge by ticks 50 to 400.
 *
 * <p>Rules modelled (Vex, Mob.serverAiStep, GoalSelector.tick, NearestAttackableTargetGoal, LivingEntity.travelInAir):
 * - Selectors run their canUse checks when (tickCount + id) is even, or tickCount <= 1; the parity is random.
 * - Target goal: nextInt(reducedTickDelay(10) = 5) == 0; the mannequin is always in sight in the closed room: taken, kept.
 * - Charge (priority 4, checked before the random move): target set, move control free, nextInt(4) == 0 and distance
 *   squared above 4. The first charge ends the run.
 * - Random move (priority 8): move control free and nextInt(4) == 0; three picks round the bound origin, the mannequin's
 *   block: x and z nextInt(15) - 7, y nextInt(11) - 5; the first pick inside the room becomes the wanted point.
 * - Move control each tick: within 0.5333 (the mean of the box's sides 0.4, 0.8, 0.4) of the wanted point: done and the
 *   velocity halved; else velocity += unit(delta) * 0.25 * 0.05. Then position += velocity; x and z * 0.91, y * 0.98.
 *
 * <p>Left out, and so a reason it reads light against the runs (median first charge 86 seen against 61; 4 of 35 after
 * tick 200 against about 2):
 * - Losing the target once taken. TargetGoal.canContinueToUse drops a target unseen for a while; a vex carried past its
 *   pick by its own speed can, flying through blocks, have its eyes in the floor, roof or a wall for a moment.
 * - The longer tail in taking the target that the runs show for every hunt check (latest first target tick 88), which
 *   the roll of 1 in 5 alone does not give.
 * - The vex's own target goals (HurtByTargetGoal for raiders, VexCopyOwnerTargetGoal, NearestAttackableTargetGoal for
 *   players). None can take a target here: the vex is not hurt, has no owner and sees no player.
 * - Small details of movement: velocities under 0.003 set to 0, and the air drag's modifiers.
 * It is not tuned to fit the runs.
 */
public final class VexSim {
    public static void main(String[] args) {
        long runs = Long.parseLong(args[0]);
        SplittableRandom random = new SplittableRandom(Long.parseLong(args[1]));
        int limit = 400;
        long[] noChargeBy = new long[limit + 1];
        long[] histogram = new long[limit + 2];
        for (long run = 0; run < runs; run++) {
            int first = simulate(random, limit);
            histogram[first < 0 ? limit + 1 : first]++;
        }
        long cumulative = 0;
        for (int t = 1; t <= limit; t++) {
            cumulative += histogram[t];
            noChargeBy[t] = runs - cumulative;
        }
        long median = 0;
        long seen = 0;
        for (int t = 1; t <= limit; t++) {
            seen += histogram[t];
            if (seen * 2 >= runs) {
                median = t;
                break;
            }
        }
        System.out.printf("runs %d, seed %s: first charge median tick %d%n", runs, args[1], median);
        for (int t : new int[] {50, 100, 150, 200, 250, 300, 350, 400}) {
            System.out.printf("  no charge by tick %d: %d of %d (%.3g)%n", t, noChargeBy[t], runs, noChargeBy[t] / (double) runs);
        }
    }

    private static int simulate(SplittableRandom random, int limit) {
        double px = 5.5, py = 0.0, pz = 0.5;
        double vx = 0, vy = 0, vz = 0;
        double wx = 0, wy = 0, wz = 0;
        boolean hasWanted = false;
        boolean targeted = false;
        int parity = random.nextInt(2);
        for (int tick = 1; tick <= limit; tick++) {
            boolean selector = (tick + parity) % 2 == 0 || tick <= 1;
            if (selector) {
                if (!targeted && random.nextInt(5) == 0) {
                    targeted = true;
                }
                if (!hasWanted) {
                    double dx = px - 0.5, dy = py, dz = pz - 0.5;
                    if (targeted && random.nextInt(4) == 0 && dx * dx + dy * dy + dz * dz > 4.0) {
                        return tick;
                    }
                    if (random.nextInt(4) == 0) {
                        for (int attempt = 0; attempt < 3; attempt++) {
                            int x = random.nextInt(15) - 7;
                            int y = random.nextInt(11) - 5;
                            int z = random.nextInt(15) - 7;
                            if (y >= 0 && y <= 3 && Math.abs(z) <= 6) {
                                wx = x + 0.5;
                                wy = y + 0.5;
                                wz = z + 0.5;
                                hasWanted = true;
                                break;
                            }
                        }
                    }
                }
            }
            if (hasWanted) {
                double dx = wx - px, dy = wy - py, dz = wz - pz;
                double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (length < (0.4 + 0.8 + 0.4) / 3) {
                    hasWanted = false;
                    vx *= 0.5;
                    vy *= 0.5;
                    vz *= 0.5;
                } else {
                    double scale = 0.25 * 0.05 / length;
                    vx += dx * scale;
                    vy += dy * scale;
                    vz += dz * scale;
                }
            }
            px += vx;
            py += vy;
            pz += vz;
            vx *= 0.91;
            vy *= 0.98;
            vz *= 0.91;
        }
        return -1;
    }
}
