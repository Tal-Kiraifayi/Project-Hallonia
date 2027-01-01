package dev.hallonia.spike.paper;

import static dev.hallonia.spike.paper.SleepScene.SET_OFF_FOR_A_BED;
import static dev.hallonia.spike.paper.SleepScene.ON_GUARD;
import static dev.hallonia.spike.paper.SleepScene.TO_THE_POST;
import static dev.hallonia.spike.paper.SleepScene.bed;
import static dev.hallonia.spike.paper.SleepScene.feetCell;
import static dev.hallonia.spike.paper.SleepScene.isMarked;
import static dev.hallonia.spike.paper.SleepScene.isSamePlace;
import static dev.hallonia.spike.paper.SleepScene.liesOnBed;
import static dev.hallonia.spike.paper.SleepScene.markAsAPlayer;
import static dev.hallonia.spike.paper.SleepScene.standsAtAPostOf;
import static dev.hallonia.spike.paper.SleepScene.verdict;
import static dev.hallonia.spike.paper.SleepScene.wallRound;

import dev.hallonia.spike.core.BedSide;
import dev.hallonia.spike.core.Cell;
import dev.hallonia.spike.paper.SleepScene.Scene;
import dev.hallonia.spike.paper.body.HuntCompanionGoal;
import dev.hallonia.spike.paper.home.Sleep;
import dev.hallonia.spike.paper.work.WorkArea;
import dev.hallonia.spike.paper.world.BlockTerrain;
import dev.hallonia.spike.paper.world.FollowSteering;
import java.util.ArrayList;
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
import org.bukkit.util.BoundingBox;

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
                new PostNotWalkedToOutsideTheLeash(),
                new NewBodyStartsAfresh(),
                new NotABedClosesNothing(),
                new FightReopensNothing(),
                new BedTakenGoesOnGuard(),
                new EndsItsMeal(),
                new StandsUpWhereABodyFits());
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
     * Issue #47: an empty bed with a stone block right above it. A player may lie in such a bed, and the game puts one
     * who wakes in a cell beside it where the body fits, never up into the ceiling. So: it lies down (the scene
     * happens), and once it has woken it stands where a 0.6 by 1.8 box meets no block. Without the mend it is woken
     * where it lay, 0.6875 above the bed's base, so the box reaches 2.49 and the stone block from 2.0 on is in it. It
     * wakes the way of a morning, {@code ownerInBed(false)} and then {@code leave}, when the sleep has forgotten its
     * bed: a mend that reads the bed it chose is then red.
     */
    private static final class StandsUpWhereABodyFits extends Scene {
        private static final double HALF_WIDTH = 0.3;
        private static final double HEIGHT = 1.8;
        private Block emptyBed;

        @Override
        public String id() {
            return "sleep_stands_up_where_a_body_fits";
        }

        @Override
        public String claim() {
            return "In an empty bed with a block right above it the companion lies down, and on waking stands in a "
                    + "place where a standing body's box meets no block, not in the ceiling";
        }

        @Override
        public int timeoutTicks() {
            return 200;
        }

        @Override
        public void start(Arena arena) {
            Block owners = bed(arena, 0, 1, 0, true);
            emptyBed = bed(arena, 0, 1, 3, false);
            arena.block(0, 2, 3, Material.STONE);
            arena.block(1, 2, 3, Material.STONE);
            begin(arena, owners, -1, 3);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            tickSleep();
            if (!sleep.isAsleep()) {
                return null;
            }
            boolean lay = liesOnBed(body.getLocation(), emptyBed);
            // The way of a morning: the owner is up, which forgets the bed, and only then the body is sent to leave.
            sleep.ownerInBed(false);
            sleep.leave(body, steering);
            Location up = body.getLocation();
            String meets = blocksMetBy(arena, up);
            String detail = Checks.fmt("it lay down at tick %d, on the bed under the block: %b; after waking it is at "
                    + "%.2f %.2f %.2f and a 0.6 by 1.8 box there meets: %s; log: %s",
                    tick, lay, up.getX(), up.getY(), up.getZ(), meets, log());
            return verdict(lay && meets.equals("nothing"), detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("the scene did not happen: it never lay down in the bed under the block; log: "
                    + log());
        }

        private static String blocksMetBy(Arena arena, Location at) {
            BoundingBox box = new BoundingBox(at.getX() - HALF_WIDTH, at.getY(), at.getZ() - HALF_WIDTH,
                    at.getX() + HALF_WIDTH, at.getY() + HEIGHT, at.getZ() + HALF_WIDTH);
            List<String> met = new ArrayList<>();
            for (int x = (int) Math.floor(box.getMinX()); x <= (int) Math.floor(box.getMaxX()); x++) {
                for (int z = (int) Math.floor(box.getMinZ()); z <= (int) Math.floor(box.getMaxZ()); z++) {
                    for (int y = (int) Math.floor(box.getMinY()); y <= (int) Math.floor(box.getMaxY()); y++) {
                        Block block = arena.world.getBlockAt(x, y, z);
                        if (block.isCollidable() && block.getBoundingBox().overlaps(box)) {
                            met.add(block.getType() + " at " + x + " " + y + " " + z);
                        }
                    }
                }
            }
            return met.isEmpty() ? "nothing" : String.join(", ", met);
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
     * other: it tries the bed and the post, finds no way to either, and stands guard where it stood: awake, and no bed
     * is marked. The guard line is said once, as it goes on guard.
     */
    private static final class NoWayAtAll extends Scene {
        private static final int WALL_DX = -6;
        /** It stops walking with no way and slides on a little: where it stands is read once it is at rest. */
        private static final int COMES_TO_REST_IN = 10;
        private static final int STANDS_FOR = 40;
        private Block emptyBed;
        private boolean everMarked;
        private boolean everAsleep;
        private double farthest = Double.NEGATIVE_INFINITY;
        private int onGuardAt = -1;
        private Location settledWhere;

        @Override
        public String id() {
            return "sleep_no_way_at_all";
        }

        @Override
        public String claim() {
            return "With the empty bed and the post beside its owner's bed both behind a wall across the arena, "
                    + "the companion stands guard where it stood, behind the wall, awake, and no bed is marked";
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
            tickSleep();
            everMarked |= isMarked(emptyBed);
            everAsleep |= sleep.isAsleep();
            farthest = Math.max(farthest, body.getLocation().getX() - arena.x(0));
            if (onGuardAt < 0) {
                onGuardAt = said.contains(ON_GUARD) ? tick : -1;
                return null;
            }
            if (tick == onGuardAt + COMES_TO_REST_IN) {
                settledWhere = body.getLocation();
            }
            if (tick < onGuardAt + COMES_TO_REST_IN + STANDS_FOR) {
                return null;
            }
            boolean stayed = isSamePlace(body.getLocation(), settledWhere);
            int goings = Collections.frequency(said, TO_THE_POST);
            String detail = Checks.fmt("it set off for the bed: %b, and said %d time(s) that it was going to stand "
                + "guard, 1 asked; the farthest it got was %.2f along, the wall at %d; on guard at tick %d, and where "
                + "it stood %d ticks later it still was %d ticks after that: %b; asleep at any time: %b; a bed was "
                + "marked: %b; log: %s",
                setOffForABed(), goings, farthest, WALL_DX, onGuardAt, COMES_TO_REST_IN, STANDS_FOR, stayed,
                everAsleep, everMarked, log());
            return verdict(setOffForABed() && goings == 1 && farthest < WALL_DX && stayed && !everAsleep
                    && !everMarked, detail);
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
     * Walled in, in water, with the empty bed and the post by its owner's bed out of reach: it finds no way to
     * either and stays awake. The steering has a body in water jump, to swim up. Deep, in water two blocks deep, it so
     * floats: at the surface it jumps, so it is in the water on most of the ticks and out of it for the top of each
     * jump, never down on the floor (the first run on a server, 5 of 5: in the water on 31 of 41 ticks, 2.73 blocks
     * up; Hypothesis: the jump, read in the steering, not tried). Shallow, in the 0.39 blocks of water over a
     * waterlogged slab, the game takes that for a jump from the ground (read in its code: up to 0.4), so it hops, and
     * is on the ground and in water at once each time it lands.
     *
     * <p>Since issue 417 it lies down in a bed only, so what these two hold is that with no way out it tries the bed
     * and the posts, gives up, stands guard in the water, awake, and does not sink.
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
                    + "to the empty bed or the post by its owner's bed, the companion stays awake in the water";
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
            if (settledAt < 0 && said.contains(ON_GUARD)) {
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
            boolean triedBoth = setOffForABed() && Collections.frequency(said, TO_THE_POST) == 1;
            String staged = deep ? Checks.fmt("%.2f blocks over the arena's floor, the lowest of %d ticks %.2f, "
                    + "afloat above %.1f asked, and in the water on more than half", height, counted, lowest,
                    AFLOAT_ABOVE) : "on the ground in the water on " + onTheGroundInIt + " of them, 1 or more asked";
            String detail = Checks.fmt("it set off for the bed: %b and for the post once: %b, and was on guard at "
                + "tick %d; it stayed awake on that tick and the %d after, in the water on %d of them; %s; "
                + "staged as asked: %b; log: %s",
                setOffForABed(), triedBoth, settledAt, STAYS_AWAKE_FOR, inTheWater, staged, asStaged, log());
            return verdict(triedBoth && asStaged, detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("it never stood guard where it is, or not for long; on guard at tick " + settledAt
                    + ", walking: " + steering.isWalking() + "; log: " + log());
        }
    }

    /**
     * The empty bed lies in a corridor that is open only at the far end, so that the only way to it leads more than 16
     * blocks from the owner. The leash yields to the walk to bed (owner, 2026-12-26: a free bed within 30 blocks of the
     * owner's bed; the way round is not limited): it sets off for it once, goes the whole way and lies in it. The owner
     * gets up and goes to bed anew, and it sets off again.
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
                    + "sets off for it once, walks the whole way out past the leash and lies in the bed, marked; "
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
                if (!has(Pose.SLEEPING)) {
                    return null;
                }
                boolean inTheBed = liesOnBed(body().getLocation(), emptyBed);
                everMarked = isMarked(emptyBed);
                firstNightHeld = inTheBed && timesSaid(SET_OFF_FOR_A_BED) == 1 && farthest > WorkArea.LEASH
                        && everMarked;
                firstNight = Checks.fmt("it set off for the bed %d time(s), 1 asked, and got %.2f blocks from its "
                        + "owner, the leash %.0f; it lay down at tick %d in the bed: %b; "
                        + "the bed was marked: %b", timesSaid(SET_OFF_FOR_A_BED), farthest, WorkArea.LEASH, tick,
                        inTheBed, everMarked);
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
            if (timesSaid(SET_OFF_FOR_A_BED) < 2) {
                return null; // It waits for its turn at the scan; never setting off again is the timeout.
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
     * The only empty bed is walled in more than 16 blocks from its owner. The leash yields to the walk to bed, so the
     * companion goes out past it and finds no way (issue 464, known issue HAL-DEF-27). What its owner sees must then
     * be right: it comes back inside the leash first, and only then goes to stand guard at a post by the bed, awake;
     * it never sets off for a post from outside the leash, tries the bed once, and does not leave the sleep and take
     * it up again on the post. Written to fail on the code before, which chose the post and walked towards it on the
     * tick the round ended, outside the leash.
     */
    private static final class PostNotWalkedToOutsideTheLeash extends ScriptedCompanionCheck {
        private static final int OWNER_STANDS_DX = -12;
        private static final int OWNER_STANDS_DZ = -4;
        private static final int WATCHED_ON_GUARD = 30;
        private Block ownerBed;
        private Block emptyBed;
        private double farthest;
        private double whenItSetOffForAPost = -1.0;
        private boolean everMarked;
        private int guardFrom = -1;
        /** The cell it stood in on the tick it first said "on guard": a body that has just stopped still slides on. */
        private Cell guardCell;
        private int ticksInThatCell;
        private int leftItAt = -1;

        @Override
        public String id() {
            return "sleep_guard_post_not_walked_to_outside_the_leash";
        }

        @Override
        public String claim() {
            return "When the only empty bed is walled in more than 16 blocks from its owner, the demo companion goes "
                    + "out to it once, finds no way, and says it goes to stand guard only once it is back inside the "
                    + "leash (the first notice is what is sampled, not every tick on the way back); it then stands "
                    + "at a post by the bed, awake, and says \"on guard\" once";
        }

        @Override
        public int timeoutTicks() {
            return 900;
        }

        @Override
        public void start(Arena arena) {
            ownerBed = bed(arena, -14, 1, OWNER_STANDS_DZ, true);
            emptyBed = bed(arena, 10, 1, 0, false);
            wallRound(arena, 8, -2, 13, 2);
            startCompanion(arena, OWNER_STANDS_DX, OWNER_STANDS_DZ);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == OWNER_TO_BED_AT) {
                owner.lieIn(ownerBed);
            }
            double away = FollowSteering.horizontalDistance(body().getLocation(), owner.location());
            farthest = Math.max(farthest, away);
            everMarked |= isMarked(emptyBed);
            if (whenItSetOffForAPost < 0.0 && timesSaid(TO_THE_POST) > 0) {
                whenItSetOffForAPost = away;
            }
            if (guardFrom < 0 && timesSaid(ON_GUARD) > 0) {
                guardFrom = tick;
                guardCell = feetCell(body().getLocation());
            }
            if (guardFrom < 0) {
                return null;
            }
            if (tick == guardFrom) {
                return null;
            }
            if (leftItAt < 0 && feetCell(body().getLocation()).equals(guardCell)) {
                ticksInThatCell++;
            } else if (leftItAt < 0) {
                leftItAt = tick;
            }
            if (tick < guardFrom + WATCHED_ON_GUARD && leftItAt < 0) {
                return null;
            }
            boolean stoodStill = leftItAt < 0;
            boolean atAPost = standsAtAPostOf(body().getLocation(), ownerBed);
            boolean wentOut = farthest > WorkArea.LEASH;
            boolean setOffInside = whenItSetOffForAPost >= 0.0 && whenItSetOffForAPost <= WorkArea.LEASH;
            String detail = Checks.fmt("it went out to %.2f blocks from its owner, the leash %.0f; it set off for the "
                    + "bed %d time(s), 1 asked; it said it goes to stand guard at %.2f blocks from its owner; on "
                    + "guard from tick %d at a post by the owner's bed: %b; it stayed in its cell of that tick for %d "
                    + "of the %d ticks watched after the one it first said it (position is not compared: it slides on a little "
                    + "after it stops), and left it at tick %d (-1: never): %b; "
                    + "it said \"on guard\" %d time(s), 1 asked; the bed was marked: %b; log: %s", farthest,
                    WorkArea.LEASH, timesSaid(SET_OFF_FOR_A_BED), whenItSetOffForAPost, guardFrom, atAPost,
                    ticksInThatCell, WATCHED_ON_GUARD, leftItAt, stoodStill, timesSaid(ON_GUARD), everMarked,
                    log());
            return verdict(wentOut && setOffInside && timesSaid(SET_OFF_FOR_A_BED) == 1 && atAPost && stoodStill
                    && timesSaid(ON_GUARD) == 1 && !everMarked, detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("timed out; it went out to " + farthest + " blocks, the leash " + WorkArea.LEASH
                    + "; it said it goes to stand guard at " + whenItSetOffForAPost + " blocks from its owner; on "
                    + "guard from tick " + guardFrom + "; log: " + log());
        }
    }

    /**
     * A wall across the arena with no gap: both the bed and the post by its owner's bed are closed to it, and it
     * stands guard where it stood. It dies there, its owner gets up and goes to bed again while it is away, and the
     * wall is opened. Its new body goes to the bed: the places closed last night were forgotten when the body went, and
     * no tick of a body saw the owner up to forget them.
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
            return "With the bed and the post by its owner's bed closed to it, and it killed on guard, its "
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
                if (timesSaid(ON_GUARD) == 0) {
                    return null;
                }
                killedAt = tick;
                closedBoth = timesSaid(SET_OFF_FOR_A_BED) == 1 && timesSaid(TO_THE_POST) == 1
                        && timesSaid(ON_GUARD) == 1 && body().getLocation().getX() < arena.x(WALL_DX);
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
            String detail = Checks.fmt("the first night it set off for the bed and for the post and stood guard where "
                + "it stood, behind the wall: %b; killed on guard at tick %d; its owner up at tick %d and in bed "
                + "again at tick %d with its body still the dead one: %b, and the wall opened then; the new body set "
                + "off for a bed %d time(s) in all, 2 asked, and lay in the bed, marked: %b; log: %s",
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
     * close the bed: it sets off for the same bed again and lies in it.
     */
    private static final class NotABedClosesNothing extends ScriptedCompanionCheck {
        /** Counted from the tick it was seen to set off, which its turn at the scan can move. */
        private static final int NOT_A_BED_AFTER = 8;
        private Block ownerBed;
        private Block emptyBed;
        private Block notABed;
        private int setOffAt = -1;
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
            if (setOffAt < 0) {
                setOffAt = timesSaid(SET_OFF_FOR_A_BED) > 0 ? tick : -1;
                return null;
            }
            if (tick == setOffAt + NOT_A_BED_AFTER) {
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
            String detail = Checks.fmt("it set off at tick %d; on its way to the bed at tick %d, set off once: %b; the "
                + "block its owner lay in was no bed on the next tick: %b; it set off for a bed %d time(s) in all, 2 "
                + "asked; lay down at tick %d in the same bed, marked: %b; log: %s",
                setOffAt, blankAt, onItsWay, blankSeen, timesSaid(SET_OFF_FOR_A_BED), tick, inTheSame, log());
            return verdict(onItsWay && blankSeen && timesSaid(SET_OFF_FOR_A_BED) == 2 && inTheSame, detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("on its way at tick " + blankAt + ": " + onItsWay + "; never lay down; log: " + log());
        }
    }

    /**
     * The empty bed walled in, so that it is closed to it; on guard at a post by its owner's bed, a mob comes and is
     * killed. The fight ends the guard and goes: it is on guard again, with no new search for the bed.
     */
    private static final class FightReopensNothing extends ScriptedCompanionCheck {
        private static final int MOB_AFTER = 10;
        private Block ownerBed;
        private Block emptyBed;
        private Zombie zombie;
        private int firstGuardAt = -1;
        private boolean closedFirst;
        private boolean everMarked;

        @Override
        public String id() {
            return "sleep_fight_reopens_nothing";
        }

        @Override
        public String claim() {
            return "With the empty bed walled in, on guard at a post by its owner's bed, the demo companion "
                    + "fights a zombie that comes, kills it, and is on guard again with no new search for the bed";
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
            if (firstGuardAt < 0) {
                if (timesSaid(ON_GUARD) == 1) {
                    firstGuardAt = tick;
                    closedFirst = timesSaid(SET_OFF_FOR_A_BED) == 1 && timesSaid(TO_THE_POST) == 1
                            && standsAtAPostOf(body().getLocation(), ownerBed);
                }
                return null;
            }
            if (tick == firstGuardAt + MOB_AFTER) {
                zombie = arena.mob(Zombie.class, 9, 0);
                HuntCompanionGoal.attachTo(zombie);
            }
            if (zombie == null || !zombie.isDead() || timesSaid(ON_GUARD) < 2) {
                return null;
            }
            boolean fought = timesSaid("struck") > 0;
            boolean atAPost = standsAtAPostOf(body().getLocation(), ownerBed);
            String detail = Checks.fmt("on guard first at tick %d at a post after one set-off for the bed: %b; the "
                + "zombie came at tick %d and was killed after %d strike(s): %b; "
                + "on guard again at tick %d at a post by its owner's bed: %b; it set off for a bed %d "
                + "time(s) in all, 1 asked, and the bed was marked: %b; log: %s",
                firstGuardAt, closedFirst, firstGuardAt + MOB_AFTER, timesSaid("struck"),
                fought, tick, atAPost, timesSaid(SET_OFF_FOR_A_BED), everMarked, log());
            return verdict(closedFirst && fought && atAPost && timesSaid(SET_OFF_FOR_A_BED) == 1 && !everMarked,
                    detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail(Checks.fmt("first on guard at tick %d; zombie dead: %b; times on guard: %d; log: %s",
                    firstGuardAt, zombie != null && zombie.isDead(), timesSaid(ON_GUARD), log()));
        }
    }

    /**
     * A player's mark is put on the only empty bed while it walks to it: no bed is left, so it goes on guard at a post
     * by its owner's bed, awake, and the bed stays marked as the player left it.
     */
    private static final class BedTakenGoesOnGuard extends Scene {
        private static final int STANDS_FOR = 30;
        private Block firstBed;
        /** The player takes it on the tick after it was seen to set off: its turn at the scan can move that tick. */
        private int takenAt = -1;
        private boolean onItsWay;
        private int onGuardAt = -1;
        private boolean everAsleep;

        @Override
        public String id() {
            return "sleep_bed_taken_goes_on_guard";
        }

        @Override
        public String claim() {
            return "When a player takes the only empty bed while the companion walks to it, the companion goes on "
                    + "guard at a post by its owner's bed, awake, and the bed is still marked";
        }

        @Override
        public int timeoutTicks() {
            return 400;
        }

        @Override
        public void start(Arena arena) {
            Block owners = bed(arena, 0, 1, 0, true);
            firstBed = bed(arena, 0, 1, 3, false);
            begin(arena, owners, -6, 1);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (takenAt < 0 && setOffForABed()) {
                takenAt = tick;
                onItsWay = !sleep.isAsleep() && steering.isWalking() && !isMarked(firstBed);
                markAsAPlayer(firstBed);
            }
            tickSleep();
            everAsleep |= sleep.isAsleep();
            if (onGuardAt < 0) {
                onGuardAt = said.contains(ON_GUARD) ? tick : -1;
                return null;
            }
            if (tick < onGuardAt + STANDS_FOR) {
                return null;
            }
            boolean atAPost = standsAtAPostOf(body.getLocation(), ownerBed);
            boolean stillMarked = isMarked(firstBed);
            String detail = Checks.fmt("the bed taken at tick %d, unmarked until then and the companion walking to it: "
                + "%b; on guard at tick %d, %d ticks on at a post two blocks from its owner's bed: %b, awake all "
                + "along: %b; the bed is still marked: %b; log: %s",
                takenAt, onItsWay, onGuardAt, STANDS_FOR, atAPost, !everAsleep, stillMarked, log());
            return verdict(onItsWay && atAPost && !everAsleep && stillMarked, detail);
        }
    }

    /**
     * It eats as its owner lies down, in a room with no empty bed: the meal is over as it sets off for bed or to guard,
     * and what was in its hand is back in the pack.
     */
    private static final class EndsItsMeal extends ScriptedCompanionCheck {
        private Block ownerBed;
        private int breadAtStart;
        private int lyingDownAt = -1;
        private boolean wasEating;
        private final MealWatch meal = new MealWatch();

        @Override
        public String id() {
            return "sleep_ends_its_meal";
        }

        @Override
        public String claim() {
            return "Eating as its owner lies down, the demo companion ends the meal as it sets off to stand guard, "
                    + "and loses nothing from its pack";
        }

        @Override
        public int timeoutTicks() {
            return 200;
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
                // The look that sees the meal begin also switches the wall-clock rule off for it. A meal said but not
                // yet seen in use is waited for, not taken as begun: it can then end in a time-out, never in a
                // different staging, as the check judges the body's state at the look that takes lyingDownAt.
                if (timesSaid("eating bread") == 0 || !meal.seenToBegin(companion)) {
                    return null;
                }
                lyingDownAt = tick;
                wasEating = timesSaid("eating bread") == 1 && body().hasActiveItem() && bread() == breadAtStart - 1;
                owner.lieIn(ownerBed);
                return null;
            }
            if (!said.contains(TO_THE_POST)) {
                return null; // It waits for its turn at the scan.
            }
            if (timesSaid("ate") != 0) {
                // Paper ends a meal by the wall clock when the server falls behind: the scene was not staged.
                return verdict(false, "not staged: the bread was eaten before the scan took its turn, so the meal"
                        + " did not outlast the wait for it, at tick " + tick + ", eaten in the pack " + bread()
                        + " of " + breadAtStart + "; log: " + log());
            }
            boolean ended = timesSaid("stopped eating") == 1 && !body().hasActiveItem();
            boolean nothingLost = bread() == breadAtStart && timesSaid("ate") == 0;
            String detail = Checks.fmt("it was eating when its owner lay down at tick %d, with the bread in its hand "
                + "and %d of %d in the pack: %b; as it set off, at tick %d, the meal was over: %b, "
                + "with %d bread in the pack and none eaten: %b; log: %s",
                lyingDownAt, breadAtStart - 1, breadAtStart, wasEating, tick, ended, bread(), nothingLost, log());
            return verdict(wasEating && ended && nothingLost, detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail((lyingDownAt < 0 ? "it never began a meal" : "eating as its owner lay down at tick "
                    + lyingDownAt + ", it never set off") + "; log: " + log());
        }
    }
}
