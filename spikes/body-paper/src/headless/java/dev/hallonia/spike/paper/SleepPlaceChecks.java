package dev.hallonia.spike.paper;

import static dev.hallonia.spike.paper.SleepScene.SET_OFF_FOR_A_BED;
import static dev.hallonia.spike.paper.SleepScene.TO_THE_FLOOR;
import static dev.hallonia.spike.paper.SleepScene.bed;
import static dev.hallonia.spike.paper.SleepScene.feetCell;
import static dev.hallonia.spike.paper.SleepScene.isMarked;
import static dev.hallonia.spike.paper.SleepScene.isSamePlace;
import static dev.hallonia.spike.paper.SleepScene.liesBesideTheOwnersBed;
import static dev.hallonia.spike.paper.SleepScene.liesOnBed;
import static dev.hallonia.spike.paper.SleepScene.markAsAPlayer;
import static dev.hallonia.spike.paper.SleepScene.verdict;
import static dev.hallonia.spike.paper.SleepScene.wallRound;

import dev.hallonia.spike.core.BedSide;
import dev.hallonia.spike.core.Cell;
import dev.hallonia.spike.paper.SleepScene.Scene;
import java.util.Collections;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.Slab;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Pose;
import org.bukkit.entity.Zombie;
import org.bukkit.inventory.ItemStack;

/**
 * Where and when a companion lies down (issue #44, docs/lie-down-in-a-bed-design.md, section 5): the other eleven rows
 * of the design's checks, twelve checks, as the row for water has two runs. They cover the walk to a cell beside the
 * bed, the three places and what closes them, the bed read on the way, and the meal. The scenes that need no more than
 * the sleep tick a body and its steering and a {@link Sleep}, as {@link SleepWalkChecks} does; the ones that need a
 * fight, a death, the leash or a meal use the demo companion.
 *
 * <p>On 2026-12-26, on b0a4165, eleven of the twelve passed in five full runs of five and
 * {@code sleep_not_in_deep_water} failed in all five. With its demand mended all twelve passed in five of five the same
 * day, on 73aae51b (run 51996715669, includes 0faacaaa): Tested.
 */
final class SleepPlaceChecks {
    /** The half width of an arena: a wall across it, from one edge to the other, leaves no way round. */
    private static final int ARENA_HALF_WIDTH = 6;
    /** A gap that is in no arena: a wall across with no gap. */
    private static final int NO_GAP = 99;
    private static final int OWNER_TO_BED_AT = 5;

    private SleepPlaceChecks() {
    }

    static List<Check> all() {
        return List.of(
                new FromTheNextCell(),
                new WalksRoundToABed(),
                new NoWayAtAll(),
                new AfterFollowingWithNoWay(),
                new NotInWater("sleep_not_in_shallow_water", false),
                new NotInWater("sleep_not_in_deep_water", true),
                new WayRoundLeavesTheLeash(),
                new NewBodyStartsAfresh(),
                new NotABedClosesNothing(),
                new FightReopensNothing(),
                new BedTakenAndNoFloor(),
                new EndsItsMeal());
    }

    /** A wall two blocks tall across the arena at this dx, with a one block gap at gapDz, or none. */
    private static void wallAcross(Arena arena, int dx, int gapDz) {
        for (int dz = -ARENA_HALF_WIDTH; dz <= ARENA_HALF_WIDTH; dz++) {
            if (dz != gapDz) {
                arena.block(dx, 1, dz, Material.STONE);
                arena.block(dx, 2, dz, Material.STONE);
            }
        }
    }

    /**
     * It stands still 0.6 blocks from the middle of the cell at the foot end of an empty bed, in the cell further
     * out. It walks the 0.2 in and lies down from there. With a start of 0.7 it would not walk, would stand in a cell
     * that is not beside the bed, and would find no way to it.
     */
    private static final class FromTheNextCell extends Scene {
        private static final double OFF_THE_MIDDLE = 0.6;
        private Block emptyBed;
        private double startedOff;
        private boolean startedBeside;

        @Override
        public String id() {
            return "sleep_from_the_next_cell";
        }

        @Override
        public String claim() {
            return "Standing still 0.6 blocks from the middle of the cell beside an empty bed, in the cell further "
                    + "out, the companion walks into the cell beside the bed and lies down in the bed from there";
        }

        @Override
        public int timeoutTicks() {
            return 200;
        }

        @Override
        public void start(Arena arena) {
            Block owners = bed(arena, 0, 1, 0, true);
            emptyBed = bed(arena, 0, 1, 3, false);
            begin(arena, owners, -1 - OFF_THE_MIDDLE, 3);
            startedOff = FollowSteering.horizontalDistance(body.getLocation(), arena.at(-1, 3, 0.0F));
            startedBeside = isBesideTheBed(arena, body.getLocation());
        }

        private boolean isBesideTheBed(Arena arena, Location at) {
            return BedSide.isBeside(new BlockTerrain(arena.world),
                    new Cell(emptyBed.getX(), emptyBed.getY(), emptyBed.getZ()), 1, 0, feetCell(at));
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            Location before = body.getLocation();
            tickSleep();
            if (!sleep.isAsleep()) {
                return null;
            }
            boolean beside = isBesideTheBed(arena, before);
            boolean onBed = liesOnBed(body.getLocation(), emptyBed);
            boolean claimed = isMarked(emptyBed);
            sleep.wake(body);
            String detail = Checks.fmt("it started %.2f blocks from the middle of the cell beside the bed, %.1f asked, "
                + "and in a cell beside the bed: %b; it set off for the bed: %b; lay down at tick %d, in a cell beside "
                + "the bed the tick before: %b; on the bed: %b, marked while asleep: %b; log: %s",
                startedOff, OFF_THE_MIDDLE, startedBeside, setOffForABed(), tick, beside, onBed, claimed, log());
            return verdict(Math.abs(startedOff - OFF_THE_MIDDLE) < 0.01 && !startedBeside && setOffForABed() && beside
                    && onBed && claimed, detail);
        }
    }

    /**
     * The bed of {@code sleep_walks_the_whole_way}, 14 blocks off, behind a wall across the arena with a gap at one
     * side: it lies in the bed, and crossed the wall in the gap. It is not put there.
     */
    private static final class WalksRoundToABed extends Scene {
        private static final int WALL_DX = -6;
        private static final int GAP_DZ = 5;
        private Block emptyBed;
        private int crossedAt = -1;
        private double crossedAtDz;

        @Override
        public String id() {
            return "sleep_walks_round_to_a_bed";
        }

        @Override
        public String claim() {
            return "With an empty bed behind a wall across the arena that has a gap at one side, "
                    + "the companion lies in that bed and crossed the wall in the gap";
        }

        @Override
        public int timeoutTicks() {
            return 400;
        }

        @Override
        public void start(Arena arena) {
            Block owners = bed(arena, 0, 1, 0, true);
            emptyBed = bed(arena, 0, 1, 3, false);
            wallAcross(arena, WALL_DX, GAP_DZ);
            begin(arena, owners, -13, 3);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            tickSleep();
            Location at = body.getLocation();
            if (crossedAt < 0 && at.getX() >= arena.x(WALL_DX)) {
                crossedAt = tick;
                crossedAtDz = at.getZ() - arena.z(0);
            }
            if (!sleep.isAsleep()) {
                return null;
            }
            boolean inTheGap = crossedAt >= 0 && Math.abs(crossedAtDz - GAP_DZ) < 0.5;
            boolean onBed = liesOnBed(at, emptyBed);
            boolean claimed = isMarked(emptyBed);
            sleep.wake(body);
            String detail = Checks.fmt("it set off for the bed: %b; it was past the wall at tick %d, at %.2f along it, "
                + "the gap at %d: %b; lay down at tick %d, on the bed: %b, marked while asleep: %b; log: %s",
                setOffForABed(), crossedAt, crossedAtDz, GAP_DZ, inTheGap, tick, onBed, claimed, log());
            return verdict(setOffForABed() && inTheGap && onBed && claimed, detail);
        }
    }

    /**
     * A wall across the arena with no gap, the body on one side and both the empty bed and the owner's bed on the
     * other: it tries the bed and the floor, finds no way to either, and lies where it stood. The floor and where it
     * stands say the same line when it sets off, so it is said twice.
     */
    private static final class NoWayAtAll extends Scene {
        private static final int WALL_DX = -6;
        private Block emptyBed;
        private boolean everMarked;
        private double farthest = Double.NEGATIVE_INFINITY;

        @Override
        public String id() {
            return "sleep_no_way_at_all";
        }

        @Override
        public String claim() {
            return "With the empty bed and the floor beside its owner's bed both behind a wall across the arena, "
                    + "the companion lies where it stood, behind the wall, and no bed is marked";
        }

        @Override
        public int timeoutTicks() {
            return 500;
        }

        @Override
        public void start(Arena arena) {
            Block owners = bed(arena, 0, 1, 0, true);
            emptyBed = bed(arena, 0, 1, 3, false);
            wallAcross(arena, WALL_DX, NO_GAP);
            begin(arena, owners, -12, 1);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            Location stood = body.getLocation();
            tickSleep();
            everMarked |= isMarked(emptyBed);
            farthest = Math.max(farthest, body.getLocation().getX() - arena.x(0));
            if (!sleep.isAsleep()) {
                return null;
            }
            boolean whereItStood = isSamePlace(body.getLocation(), stood);
            sleep.wake(body);
            int goings = Collections.frequency(said, TO_THE_FLOOR);
            boolean triedBoth = setOffForABed() && goings == 2;
            String detail = Checks.fmt("it set off for the bed: %b, and said %d times that it was going to lie down "
                + "by its owner's bed, 2 asked, the floor and where it stands; the farthest it got was %.2f along, "
                + "the wall at %d; lay down at tick %d where it stood: %b; a bed was marked: %b; log: %s",
                setOffForABed(), goings, farthest, WALL_DX, tick, whereItStood, everMarked, log());
            return verdict(triedBoth && farthest < WALL_DX && whereItStood && !everMarked, detail);
        }
    }

    /**
     * It stands penned in, following its owner far off, until it has no way to them. The pen is opened, and the owner
     * lies down in a bed it can reach, with an empty bed near: the sleep starts afresh, and it lies in that bed.
     */
    private static final class AfterFollowingWithNoWay extends Scene {
        private static final int PEN_DX = -8;
        private static final int STAGED_BY = 200;
        private Block emptyBed;
        private int openedAt = -1;

        @Override
        public String id() {
            return "sleep_after_following_with_no_way";
        }

        @Override
        public String claim() {
            return "With no way to its owner, and then the pen opened and its owner in a bed with an empty bed near, "
                    + "the companion lies in that bed";
        }

        @Override
        public int timeoutTicks() {
            return STAGED_BY + 300;
        }

        @Override
        public void start(Arena arena) {
            Block owners = bed(arena, 0, 1, 0, true);
            emptyBed = bed(arena, 0, 1, 3, false);
            wallRound(arena, PEN_DX - 1, -1, PEN_DX + 1, 1);
            begin(arena, owners, PEN_DX, 0);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (openedAt < 0) {
                steering.tick(arena.at(12, 0, Arena.FACING_PLUS_X));
                if (!steering.hasNoWay()) {
                    return tick < STAGED_BY ? null
                            : Outcome.fail("cannot stage: no way to its owner by tick " + STAGED_BY + "; reason: "
                                    + steering.reason());
                }
                openedAt = tick;
                arena.block(PEN_DX + 1, 1, 0, Material.AIR);
                arena.block(PEN_DX + 1, 2, 0, Material.AIR);
                return null;
            }
            tickSleep();
            if (!sleep.isAsleep()) {
                return null;
            }
            boolean onBed = liesOnBed(body.getLocation(), emptyBed);
            boolean claimed = isMarked(emptyBed);
            sleep.wake(body);
            String detail = Checks.fmt("it had no way to its owner at tick %d, when the pen was opened; "
                + "it set off for the bed: %b; lay down at tick %d, on the bed: %b, marked while asleep: %b; log: %s",
                openedAt, setOffForABed(), tick, onBed, claimed, log());
            return verdict(setOffForABed() && onBed && claimed, detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("had no way to its owner at tick " + openedAt + " and never lay down; log: " + log());
        }
    }

    /**
     * Walled in, in water, with the empty bed and the floor beside its owner's bed out of reach: it finds no way to
     * either and stays awake. The steering has a body in water jump, to swim up. Deep, in water two blocks deep, it so
     * floats: at the surface it jumps, so it is in the water on most of the ticks and out of it for the top of each
     * jump, never down on the floor (the first run on a server, 5 of 5: in the water on 31 of 41 ticks, 2.73 blocks
     * up; Hypothesis: the jump, read in the steering, not tried). Shallow, in the 0.39 blocks of water over a
     * waterlogged slab, the game takes that for a jump from the ground (read in its code: up to 0.4), so it hops, and
     * is on the ground and in water at once each time it lands.
     *
     * <p>Only the shallow one guards the rule that it does not lie down in water where it stands (the question
     * {@code !body.isInWater()} in {@link Sleep}). With that question taken out the deep one alone does not fail: a
     * body afloat is off the ground, and the other half of the rule keeps it awake.
     */
    private static final class NotInWater extends Scene {
        private static final int POOL_DX = -8;
        private static final int STAYS_AWAKE_FOR = 40;
        /** A body afloat in water two deep is more than this above the floor of the arena. */
        private static final double AFLOAT_ABOVE = 1.5;
        private final String id;
        private final boolean deep;
        /** Counted from the tick it settled on, as is how many ticks were counted and the lowest it was. */
        private int inTheWater;
        private int counted;
        private double lowest = Double.MAX_VALUE;
        private int onTheGroundInIt;
        private int settledAt = -1;

        NotInWater(String id, boolean deep) {
            this.id = id;
            this.deep = deep;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public String claim() {
            return "With " + (deep ? "water two blocks deep" : "shallow water over a slab") + " round it and no way "
                    + "to the empty bed or the floor beside its owner's bed, the companion stays awake in the water";
        }

        @Override
        public int timeoutTicks() {
            return 500;
        }

        @Override
        public void start(Arena arena) {
            Block owners = bed(arena, 0, 1, 0, true);
            bed(arena, 0, 1, 3, false);
            int rim = deep ? 4 : 3;
            for (int dx = POOL_DX - 2; dx <= POOL_DX + 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    for (int dy = 1; dy <= rim && isOnTheRim(dx, dz); dy++) {
                        arena.block(dx, dy, dz, Material.STONE);
                    }
                }
            }
            Slab slab = (Slab) Material.STONE_SLAB.createBlockData();
            slab.setType(Slab.Type.BOTTOM);
            slab.setWaterlogged(true);
            for (int dx = POOL_DX - 1; dx <= POOL_DX + 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (deep) {
                        arena.block(dx, 1, dz, Material.WATER);
                        arena.block(dx, 2, dz, Material.WATER);
                    } else {
                        arena.blockWithoutUpdates(dx, 1, dz, slab);
                    }
                }
            }
            begin(arena, owners, POOL_DX, 0);
            if (!deep) {
                body.teleport(body.getLocation().add(0.0, 0.5, 0.0));
            }
        }

        private static boolean isOnTheRim(int dx, int dz) {
            return Math.abs(dx - POOL_DX) == 2 || Math.abs(dz) == 2;
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            tickSleep();
            if (sleep.isAsleep()) {
                String detail = Checks.fmt("it lay down at tick %d in the water: %b, on the ground: %b; log: %s", tick,
                        body.isInWater(), body.isOnGround(), log());
                sleep.wake(body);
                return Outcome.fail(detail);
            }
            if (settledAt < 0 && Collections.frequency(said, TO_THE_FLOOR) == 1 && !steering.isWalking()) {
                settledAt = tick;
            }
            if (settledAt < 0) {
                return null;
            }
            boolean wet = body.isInWater();
            counted++;
            lowest = Math.min(lowest, body.getLocation().getY() - Arena.FLOOR_Y);
            inTheWater += wet ? 1 : 0;
            onTheGroundInIt += wet && body.isOnGround() ? 1 : 0;
            if (tick < settledAt + STAYS_AWAKE_FOR) {
                return null;
            }
            double height = body.getLocation().getY() - Arena.FLOOR_Y;
            boolean asStaged = deep ? lowest > AFLOAT_ABOVE && inTheWater * 2 > counted : onTheGroundInIt > 0;
            boolean triedBoth = setOffForABed() && Collections.frequency(said, TO_THE_FLOOR) == 1;
            String staged = deep ? Checks.fmt("%.2f blocks over the arena's floor, the lowest of %d ticks %.2f, "
                    + "afloat above %.1f asked, and in the water on more than half", height, counted, lowest,
                    AFLOAT_ABOVE) : "on the ground in the water on " + onTheGroundInIt + " of them, 1 or more asked";
            String detail = Checks.fmt("it set off for the bed: %b and for the floor once: %b, and stopped walking at "
                + "tick %d; it stayed awake on that tick and the %d after, in the water on %d of them; %s; "
                + "staged as asked: %b; log: %s",
                setOffForABed(), triedBoth, settledAt, STAYS_AWAKE_FOR, inTheWater, staged, asStaged, log());
            return verdict(triedBoth && asStaged, detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("it never gave up walking to the floor, settled at tick " + settledAt
                    + ", walking: " + steering.isWalking() + "; log: " + log());
        }
    }

    /**
     * The empty bed lies in a corridor that is open only at the far end, so that the only way to it leads more than 16
     * blocks from the owner. It sets off for it once, is called back at the leash, and lies on the floor beside the
     * owner's bed without trying the bed again. The owner gets up and goes to bed anew, and it sets off again.
     */
    private static final class WayRoundLeavesTheLeash extends ScriptedCompanionCheck {
        private static final int OWNER_STANDS_DX = -12;
        private static final int OWNER_STANDS_DZ = -4;
        private Block ownerBed;
        private Block emptyBed;
        private double farthest;
        private boolean everMarked;
        private boolean firstNightHeld;
        private String firstNight = "";
        private int upAt = -1;
        private int againAt = -1;

        @Override
        public String id() {
            return "sleep_way_round_leaves_the_leash";
        }

        @Override
        public String claim() {
            return "When the only way to the empty bed leads more than 16 blocks from its owner, the demo companion "
                    + "sets off for it once, is called back at the leash and lies on the floor beside its owner's bed; "
                    + "when its owner has got up and gone to bed again it sets off for the same bed again";
        }

        @Override
        public int timeoutTicks() {
            return 900;
        }

        @Override
        public void start(Arena arena) {
            ownerBed = bed(arena, -14, 1, OWNER_STANDS_DZ, true);
            emptyBed = bed(arena, -10, 1, 3, false);
            wallRound(arena, -11, 2, 6, 4);
            arena.block(6, 1, 3, Material.AIR);
            arena.block(6, 2, 3, Material.AIR);
            startCompanion(arena, OWNER_STANDS_DX, OWNER_STANDS_DZ);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == OWNER_TO_BED_AT) {
                owner.lieIn(ownerBed);
            }
            if (upAt < 0) {
                farthest = Math.max(farthest,
                        FollowSteering.horizontalDistance(body().getLocation(), owner.location()));
                everMarked |= isMarked(emptyBed);
                if (!has(Pose.SLEEPING)) {
                    return null;
                }
                boolean onTheFloor = liesBesideTheOwnersBed(body().getLocation(), ownerBed);
                firstNightHeld = onTheFloor && timesSaid(SET_OFF_FOR_A_BED) == 1 && farthest > WorkArea.LEASH
                        && !everMarked;
                firstNight = Checks.fmt("it set off for the bed %d time(s), 1 asked, and got %.2f blocks from its "
                        + "owner, the leash %.0f; it lay down at tick %d on the floor beside its owner's bed: %b; "
                        + "the bed was marked: %b", timesSaid(SET_OFF_FOR_A_BED), farthest, WorkArea.LEASH, tick,
                        onTheFloor, everMarked);
                upAt = tick;
                owner.moveTo(arena.at(OWNER_STANDS_DX, OWNER_STANDS_DZ, Arena.FACING_PLUS_X));
                return null;
            }
            if (againAt < 0) {
                if (timesSaid("woke up") == 0) {
                    return null;
                }
                againAt = tick;
                owner.lieIn(ownerBed);
                return null;
            }
            String detail = Checks.fmt("%s; its owner got up at tick %d and was in bed again at tick %d; it then "
                    + "set off for a bed %d time(s) in all, 2 asked; log: %s", firstNight, upAt, againAt,
                    timesSaid(SET_OFF_FOR_A_BED), log());
            return verdict(firstNightHeld && timesSaid(SET_OFF_FOR_A_BED) == 2, detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("timed out; asleep first at tick " + upAt + ", in bed again at " + againAt + "; "
                    + firstNight + "; log: " + log());
        }
    }

    /**
     * A wall across the arena with no gap: both the bed and the floor beside its owner's bed are closed to it, and it
     * lies where it stood. It dies there, its owner gets up and goes to bed again while it is away, and the wall is
     * opened. Its new body goes to the bed: the places closed last night were forgotten when the body went, and no tick
     * of a body saw the owner up to forget them.
     */
    private static final class NewBodyStartsAfresh extends ScriptedCompanionCheck {
        private static final int WALL_DX = -2;
        private static final int GAP_DZ = 5;
        private static final int OWNER_UP_AFTER = 5;
        private static final int OWNER_BACK_AFTER = 8;
        private Block ownerBed;
        private Block emptyBed;
        private Mannequin firstBody;
        private int killedAt = -1;
        private boolean closedBoth;
        private boolean stillAway;

        @Override
        public String id() {
            return "sleep_new_body_starts_afresh";
        }

        @Override
        public String claim() {
            return "With the bed and the floor beside its owner's bed closed to it, and it killed in its sleep, its "
                    + "owner up and in bed again and the wall opened while it is away, the demo companion's new body "
                    + "goes to the bed and lies in it";
        }

        @Override
        public int timeoutTicks() {
            return 900;
        }

        @Override
        public void start(Arena arena) {
            ownerBed = bed(arena, 0, 1, 0, true);
            emptyBed = bed(arena, 0, 1, 3, false);
            wallAcross(arena, WALL_DX, NO_GAP);
            startCompanion(arena, OWNER_DX, 1);
            owner.sleptIn(arena.at(-8, 1, 0.0F));
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == OWNER_TO_BED_AT) {
                owner.lieIn(ownerBed);
            }
            if (killedAt < 0) {
                if (!has(Pose.SLEEPING)) {
                    return null;
                }
                killedAt = tick;
                closedBoth = timesSaid(SET_OFF_FOR_A_BED) == 1 && timesSaid(TO_THE_FLOOR) == 2
                        && timesSaid("asleep on the floor") == 1 && body().getLocation().getX() < arena.x(WALL_DX);
                firstBody = body();
                firstBody.setHealth(0.0);
                return null;
            }
            if (tick == killedAt + OWNER_UP_AFTER) {
                owner.moveTo(arena.at(OWNER_DX, 1, Arena.FACING_PLUS_X));
            }
            if (tick == killedAt + OWNER_BACK_AFTER) {
                stillAway = body() == firstBody && firstBody.isDead();
                arena.block(WALL_DX, 1, GAP_DZ, Material.AIR);
                arena.block(WALL_DX, 2, GAP_DZ, Material.AIR);
                owner.lieIn(ownerBed);
                return null;
            }
            if (tick < killedAt + OWNER_BACK_AFTER || body() == firstBody || !has(Pose.SLEEPING)) {
                return null;
            }
            boolean inTheBed = liesOnBed(body().getLocation(), emptyBed) && isMarked(emptyBed);
            String detail = Checks.fmt("the first night it set off for the bed and for the floor and lay down where it "
                + "stood, behind the wall: %b; killed asleep at tick %d; its owner up at tick %d and in bed again at "
                + "tick %d with its body still the dead one: %b, and the wall opened then; the new body set off for a "
                + "bed %d time(s) in all, 2 asked, and lay in the bed, marked: %b; log: %s",
                closedBoth, killedAt, killedAt + OWNER_UP_AFTER, killedAt + OWNER_BACK_AFTER, stillAway,
                timesSaid(SET_OFF_FOR_A_BED), inTheBed, log());
            return verdict(closedBoth && stillAway && timesSaid(SET_OFF_FOR_A_BED) == 2 && inTheBed, detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("killed at tick " + killedAt + "; the first night went as asked: " + closedBoth
                    + "; the new body never lay down; log: " + log());
        }
    }

    /**
     * On its way to an empty bed, the block the owner lies in is no bed for one tick. It ends the walk, and does not
     * close the bed, which only a walk out past the leash does: it sets off for the same bed again and lies in it.
     */
    private static final class NotABedClosesNothing extends ScriptedCompanionCheck {
        private static final int NOT_A_BED_AFTER = 8;
        private Block ownerBed;
        private Block emptyBed;
        private Block notABed;
        private int blankAt = -1;
        private boolean onItsWay;
        private boolean blankSeen;

        @Override
        public String id() {
            return "sleep_not_a_bed_closes_nothing";
        }

        @Override
        public String claim() {
            return "When the block its owner lies in is no bed for one tick, the demo companion on its way to an empty "
                    + "bed sets off for the same bed again and lies in it";
        }

        @Override
        public int timeoutTicks() {
            return 400;
        }

        @Override
        public void start(Arena arena) {
            ownerBed = bed(arena, 0, 1, 0, true);
            emptyBed = bed(arena, 5, 1, 3, false);
            notABed = arena.at(0, -2, 0.0F).getBlock();
            startCompanion(arena, OWNER_DX, 1);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == OWNER_TO_BED_AT) {
                owner.lieIn(ownerBed);
            }
            if (tick == OWNER_TO_BED_AT + NOT_A_BED_AFTER) {
                blankAt = tick;
                onItsWay = timesSaid(SET_OFF_FOR_A_BED) == 1 && companion.steering().isWalking()
                        && !has(Pose.SLEEPING);
                owner.lieIn(notABed);
                return null;
            }
            if (tick == blankAt + 1 && blankAt >= 0) {
                blankSeen = notABed.getType() == Material.AIR && owner.location().getBlock().equals(notABed);
                owner.lieIn(ownerBed);
                return null;
            }
            if (blankAt < 0 || tick <= blankAt + 1 || !has(Pose.SLEEPING)) {
                return null;
            }
            boolean inTheSame = liesOnBed(body().getLocation(), emptyBed) && isMarked(emptyBed);
            String detail = Checks.fmt("on its way to the bed at tick %d, set off once: %b; the block its owner lay in "
                + "was no bed on the next tick: %b; it set off for a bed %d time(s) in all, 2 asked; lay down at "
                + "tick %d in the same bed, marked: %b; log: %s",
                blankAt, onItsWay, blankSeen, timesSaid(SET_OFF_FOR_A_BED), tick, inTheSame, log());
            return verdict(onItsWay && blankSeen && timesSaid(SET_OFF_FOR_A_BED) == 2 && inTheSame, detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("on its way at tick " + blankAt + ": " + onItsWay + "; never lay down; log: " + log());
        }
    }

    /**
     * The empty bed walled in, so that it is closed to it; asleep on the floor beside its owner's bed, a mob comes and
     * is killed. A fight wakes it and goes: it lies on the floor again, with no new search for the bed.
     */
    private static final class FightReopensNothing extends ScriptedCompanionCheck {
        private static final int MOB_AFTER = 10;
        private Block ownerBed;
        private Block emptyBed;
        private Zombie zombie;
        private int firstAsleepAt = -1;
        private boolean closedFirst;
        private boolean everMarked;

        @Override
        public String id() {
            return "sleep_fight_reopens_nothing";
        }

        @Override
        public String claim() {
            return "With the empty bed walled in, asleep on the floor beside its owner's bed, the demo companion "
                    + "gets up for a zombie that comes, kills it, and lies on the floor again with no new search for "
                    + "the bed";
        }

        @Override
        public int timeoutTicks() {
            return 900;
        }

        @Override
        public void start(Arena arena) {
            ownerBed = bed(arena, 0, 1, 0, true);
            emptyBed = bed(arena, 0, 1, 4, false);
            wallRound(arena, -2, 2, 3, 6);
            startCompanion(arena, OWNER_DX, 1);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            everMarked |= isMarked(emptyBed);
            if (tick == OWNER_TO_BED_AT) {
                owner.lieIn(ownerBed);
            }
            if (firstAsleepAt < 0) {
                if (has(Pose.SLEEPING)) {
                    firstAsleepAt = tick;
                    closedFirst = timesSaid(SET_OFF_FOR_A_BED) == 1 && timesSaid("asleep on the floor") == 1;
                }
                return null;
            }
            if (tick == firstAsleepAt + MOB_AFTER) {
                zombie = arena.mob(Zombie.class, 9, 0);
                HuntCompanionGoal.attachTo(zombie);
            }
            if (zombie == null || !zombie.isDead() || timesSaid("asleep") < 2) {
                return null;
            }
            boolean fought = timesSaid("woke up") == 1 && timesSaid("struck") > 0;
            boolean onTheFloor = timesSaid("asleep on the floor") == 2 && has(Pose.SLEEPING)
                    && liesBesideTheOwnersBed(body().getLocation(), ownerBed);
            String detail = Checks.fmt("asleep first at tick %d on the floor after one set-off for the bed: %b; the "
                + "zombie came at tick %d and was killed after %d strike(s), it woke up %d time(s): %b; "
                + "lying down again at tick %d on the floor beside its owner's bed: %b; it set off for a bed %d "
                + "time(s) in all, 1 asked, and the bed was marked: %b; log: %s",
                firstAsleepAt, closedFirst, firstAsleepAt + MOB_AFTER, timesSaid("struck"), timesSaid("woke up"),
                fought, tick, onTheFloor, timesSaid(SET_OFF_FOR_A_BED), everMarked, log());
            return verdict(closedFirst && fought && onTheFloor && timesSaid(SET_OFF_FOR_A_BED) == 1 && !everMarked,
                    detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail(Checks.fmt("first asleep at tick %d; zombie dead: %b; times asleep: %d; log: %s",
                    firstAsleepAt, zombie != null && zombie.isDead(), timesSaid("asleep"), log()));
        }
    }

    /**
     * A player's mark is put on the only empty bed while it walks to it, and neither side of the owner's bed is clear
     * floor: it lies down where it stands, and the bed is still marked after it wakes.
     */
    private static final class BedTakenAndNoFloor extends Scene {
        private static final int TAKEN_AT = 10;
        /** The most a body that was stopped slides on. */
        private static final double SLIDES_NOT_MORE_THAN = 0.5;
        private Block firstBed;
        private boolean onItsWay;
        private Location stoodWhenTaken;

        @Override
        public String id() {
            return "sleep_bed_taken_and_no_floor";
        }

        @Override
        public String claim() {
            return "When a player takes the only empty bed while the companion walks to it, and neither side of its "
                    + "owner's bed is clear floor, the companion lies down where it stands, and the bed is still "
                    + "marked after it wakes";
        }

        @Override
        public int timeoutTicks() {
            return 400;
        }

        @Override
        public void start(Arena arena) {
            Block owners = bed(arena, 0, 1, 0, true);
            arena.block(1, 1, -1, Material.STONE);
            arena.block(1, 1, 1, Material.STONE);
            firstBed = bed(arena, 0, 1, 3, false);
            begin(arena, owners, -6, 1);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (tick == TAKEN_AT) {
                onItsWay = !sleep.isAsleep() && setOffForABed() && steering.isWalking() && !isMarked(firstBed);
                stoodWhenTaken = body.getLocation();
                markAsAPlayer(firstBed);
            }
            Location stood = body.getLocation();
            tickSleep();
            if (!sleep.isAsleep()) {
                return null;
            }
            Location at = body.getLocation();
            boolean whereItStood = isSamePlace(at, stood);
            double slid = FollowSteering.horizontalDistance(stoodWhenTaken, at);
            sleep.wake(body);
            boolean stillMarked = isMarked(firstBed);
            String detail = Checks.fmt("the bed taken at tick %d, unmarked until then and the companion walking to it: "
                + "%b; lay down at tick %d where it stood: %b, %.2f blocks from where the bed was taken, "
                + "at most %.1f asked; "
                + "after waking the bed is still marked: %b; log: %s",
                TAKEN_AT, onItsWay, tick, whereItStood, slid, SLIDES_NOT_MORE_THAN, stillMarked, log());
            return verdict(onItsWay && whereItStood && slid <= SLIDES_NOT_MORE_THAN && stillMarked, detail);
        }
    }

    /**
     * It eats as its owner lies down, in a room with no empty bed: the meal is over as it sets off for the floor, and
     * what was in its hand is back in the pack.
     */
    private static final class EndsItsMeal extends ScriptedCompanionCheck {
        private Block ownerBed;
        private int breadAtStart;
        private int lyingDownAt = -1;
        private boolean wasEating;

        @Override
        public String id() {
            return "sleep_ends_its_meal";
        }

        @Override
        public String claim() {
            return "Eating as its owner lies down, the demo companion ends the meal as it sets off for bed, "
                    + "and loses nothing from its pack";
        }

        @Override
        public int timeoutTicks() {
            return 100;
        }

        @Override
        public void start(Arena arena) {
            ownerBed = bed(arena, 0, 1, 0, true);
            startCompanion(arena, OWNER_DX, 1);
            companion.hunger().set(15, 0.0F);
            breadAtStart = bread();
        }

        private int bread() {
            return companion.pack().getInventory().all(Material.BREAD).values().stream()
                    .mapToInt(ItemStack::getAmount).sum();
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (lyingDownAt < 0) {
                if (timesSaid("eating bread") == 0) {
                    return null;
                }
                lyingDownAt = tick;
                wasEating = timesSaid("eating bread") == 1 && body().hasActiveItem() && bread() == breadAtStart - 1;
                owner.lieIn(ownerBed);
                return null;
            }
            boolean ended = timesSaid("stopped eating") == 1 && !body().hasActiveItem();
            boolean nothingLost = bread() == breadAtStart && timesSaid("ate") == 0;
            String detail = Checks.fmt("it was eating when its owner lay down at tick %d, with the bread in its hand "
                + "and %d of %d in the pack: %b; on the next tick it had set off: %b, the meal was over: %b, "
                + "with %d bread in the pack and none eaten: %b; log: %s",
                lyingDownAt, breadAtStart - 1, breadAtStart, wasEating, said.contains(TO_THE_FLOOR), ended, bread(),
                nothingLost, log());
            return verdict(wasEating && said.contains(TO_THE_FLOOR) && ended && nothingLost, detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("it never began a meal; log: " + log());
        }
    }
}
