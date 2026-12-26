package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.BedSide;
import dev.hallonia.spike.core.Cell;
import dev.hallonia.spike.core.loop.EventDetail;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.Bed;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Pose;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityTeleportEvent;

/**
 * Lying down in a bed by walking to it and lying down from beside it (issue #44, docs/lie-down-in-a-bed-design.md,
 * section 5: the first seven of the design's checks, the others come in a second round; and six for what may change
 * or throw on the way). Each ticks the sleep as {@code sleep_in_empty_bed} does ({@link PluginRuleChecks}), a body and
 * its steering and a {@link Sleep}, except the last two, which need the companion's own tick for an area that unloads.
 *
 * <p>The design's seven are built to fail on the code before the walk, where the body was put on the bed from wherever
 * it stood after 40 ticks. On 2026-12-26, on b0a4165, the check of an area that unloads failed in five full runs of
 * five and the eleven before it passed in all five. With the bed given back in the unload (D8 of the design) all
 * thirteen passed in five of five the same day, on 73aae51b (run 51996715669, includes 9623bd4f): Tested.
 */
final class SleepWalkChecks {
    /** The most a body walking or sprinting moves across in a tick (the long-walk checks measured 0.281). */
    private static final double MOST_A_SPRINT_MOVES = 0.3;
    private static final double SAME_PLACE = 0.05;
    private static final String SET_OFF_FOR_A_BED = "going to an empty bed";
    private static final String TO_THE_FLOOR = "going to lie down by its owner's bed";
    private static final String STAGED = "staged by the check";

    private SleepWalkChecks() {
    }

    static List<Check> all() {
        return List.of(
                new WalksTheWholeWay(),
                new FromTheWrongFloor(),
                new NoWayToTheBed(),
                new BedTakenOnTheWay(),
                new MoveComesToNothing("sleep_move_refused",
                        "a listener cancels the move onto the bed", event -> event.setCancelled(true)),
                new MoveComesToNothing("sleep_bed_turned_in_the_move",
                        "a listener turns the bed as the companion is moved onto it",
                        event -> turnRound(event.getTo().getBlock())),
                new MoveBackRefused(),
                new FloorFilledInTheMove(),
                new FloorFilledOnTheWay(),
                new GravityThatThrows(),
                new BedBrokenUnderIt(),
                new GivesTheBedBackWhenItsAreaUnloads("sleep_gives_the_bed_back_when_its_area_unloads", HeldArea.NEAR,
                        false),
                new GivesTheBedBackWhenItsAreaUnloads("sleep_bed_given_back_is_saved_with_its_area", HeldArea.FAR,
                        true));
    }

    /** A bed with its foot at (dx, dz) and its head one block on along +X, at height dy (1 is where a body stands). */
    static Block bed(Arena arena, int dx, int dy, int dz, boolean occupied) {
        Block head = null;
        for (Bed.Part part : Bed.Part.values()) {
            Bed data = (Bed) Material.RED_BED.createBlockData();
            data.setFacing(BlockFace.EAST);
            data.setPart(part);
            data.setOccupied(occupied);
            Block block = arena.blockWithoutUpdates(part == Bed.Part.HEAD ? dx + 1 : dx, dy, dz, data);
            head = part == Bed.Part.HEAD ? block : head;
        }
        return head;
    }

    private static void fill(Arena arena, int dx1, int dz1, int dx2, int dz2, int dy, Material material) {
        for (int dx = dx1; dx <= dx2; dx++) {
            for (int dz = dz1; dz <= dz2; dz++) {
                arena.block(dx, dy, dz, material);
            }
        }
    }

    /** A wall two blocks tall round the rectangle's edge, not to be walked through or jumped. */
    private static void wallRound(Arena arena, int dx1, int dz1, int dx2, int dz2) {
        for (int dx = dx1; dx <= dx2; dx++) {
            for (int dz = dz1; dz <= dz2; dz++) {
                if (dx == dx1 || dx == dx2 || dz == dz1 || dz == dz2) {
                    arena.block(dx, 1, dz, Material.STONE);
                    arena.block(dx, 2, dz, Material.STONE);
                }
            }
        }
    }

    private static Check.Outcome verdict(boolean pass, String detail) {
        return ScriptedCompanionCheck.verdict(pass, detail);
    }

    static boolean isMarked(Block head) {
        return ((Bed) head.getBlockData()).isOccupied();
    }

    /** What a player's lying down does to the bed, as far as the sleep reads it: the head block is marked. */
    private static void markAsAPlayer(Block head) {
        Bed data = (Bed) head.getBlockData();
        data.setOccupied(true);
        head.setBlockData(data, false);
    }

    private static void turnRound(Block head) {
        Bed data = (Bed) head.getBlockData();
        data.setFacing(data.getFacing().getOppositeFace());
        head.setBlockData(data, false);
    }

    private static boolean isSamePlace(Location a, Location b) {
        return a.distanceSquared(b) < SAME_PLACE * SAME_PLACE;
    }

    /** True if the point is within 0.05 of where a body lies in the bed whose head this is. */
    static boolean liesOnBed(Location at, Block head) {
        return Math.abs(at.getX() - (head.getX() + 0.5)) < SAME_PLACE
                && Math.abs(at.getZ() - (head.getZ() + 0.5)) < SAME_PLACE
                && Math.abs(at.getY() - (head.getY() + 0.6875)) < SAME_PLACE;
    }

    /** True if the point is on the floor one block to the side of the owner's head block, as {@code sleep_on_floor}. */
    private static boolean liesBesideTheOwnersBed(Location at, Block ownerBed) {
        return Math.abs(at.getX() - (ownerBed.getX() + 0.5)) < SAME_PLACE
                && Math.abs(Math.abs(at.getZ() - (ownerBed.getZ() + 0.5)) - 1.0) < SAME_PLACE
                && Math.abs(at.getY() - ownerBed.getY()) < SAME_PLACE;
    }

    private static Cell feetCell(Location at) {
        return new Cell(at.getBlockX(), at.getBlockY(), at.getBlockZ());
    }

    /** A body, its steering and a sleep, ticked with its owner's bed as the owner's block. */
    private abstract static class Scene implements Check {
        final List<String> said = new ArrayList<>();
        Mannequin body;
        FollowSteering steering;
        Sleep sleep;
        Block ownerBed;

        void begin(Arena arena, Block owners, double bodyDx, double bodyDz) {
            ownerBed = owners;
            body = arena.mannequin(bodyDx, bodyDz);
            steering = new FollowSteering(body);
            sleep = new Sleep(arena.beds, said::add);
        }

        void tickSleep() {
            sleep.ownerInBed(true);
            sleep.tick(body, steering, ownerBed);
        }

        boolean setOffForABed() {
            return said.contains(SET_OFF_FOR_A_BED);
        }

        String log() {
            return String.join(" / ", said);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("never lay down; log: " + log());
        }
    }

    /**
     * An empty bed 14 blocks from the body, open floor: it walks the whole way. Written to fail on the code before,
     * which put it on the bed after 40 ticks, 10 blocks or so from where it stood.
     */
    private static final class WalksTheWholeWay extends Scene {
        private Block emptyBed;
        private Location before;
        private double biggestStep;

        @Override
        public String id() {
            return "sleep_walks_the_whole_way";
        }

        @Override
        public String claim() {
            return "With its owner in bed and an empty bed 14 blocks away over open floor, the companion walks there, "
                    + "no tick before it lies down moves it further than a sprint does, "
                    + "and on the tick it lies down it stands in a cell beside the bed";
        }

        @Override
        public int timeoutTicks() {
            return 300;
        }

        @Override
        public void start(Arena arena) {
            Block owners = bed(arena, 0, 1, 0, true);
            emptyBed = bed(arena, 0, 1, 3, false);
            begin(arena, owners, -13, 3);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            Location start = body.getLocation();
            if (before != null) {
                biggestStep = Math.max(biggestStep, FollowSteering.horizontalDistance(before, start));
            }
            before = start;
            tickSleep();
            if (!sleep.isAsleep()) {
                return null;
            }
            boolean beside = BedSide.isBeside(new BlockTerrain(arena.world), new Cell(emptyBed.getX(), emptyBed.getY(),
                    emptyBed.getZ()), 1, 0, feetCell(start));
            boolean onBed = liesOnBed(body.getLocation(), emptyBed);
            boolean claimed = isMarked(emptyBed);
            sleep.wake(body);
            String detail = Checks.fmt("lay down at tick %d, in a cell beside the bed the tick before: %b; "
                + "the most it moved in a tick before that %.3f, at most %.2f asked; "
                + "on the bed: %b, marked while asleep: %b; log: %s",
                tick, beside, biggestStep, MOST_A_SPRINT_MOVES, onBed, claimed, log());
            return verdict(beside && biggestStep <= MOST_A_SPRINT_MOVES && onBed && claimed, detail);
        }
    }

    /**
     * A bed up on a platform, the body on the ground straight under the cell beside it, with a floor beside the owner's
     * bed: it is never put on the bed above, which it could not reach, and lies on the owner's floor. The owner's bed
     * is on a raised floor too, 2 up from the ground, so that the bed on the platform, 2 higher still, is in reach of
     * the search for a bed, which takes beds at most 2 up or down from the owner's.
     */
    private static final class FromTheWrongFloor extends Scene {
        private Block emptyBed;
        private double highest = Double.NEGATIVE_INFINITY;
        private boolean everMarked;

        @Override
        public String id() {
            return "sleep_from_the_wrong_floor";
        }

        @Override
        public String claim() {
            return "With an empty bed on a platform and the companion on the ground straight under the cell beside it, "
                    + "it is never put on that bed and the bed is never marked; "
                    + "it lies on the floor beside its owner's bed";
        }

        @Override
        public int timeoutTicks() {
            return 300;
        }

        @Override
        public void start(Arena arena) {
            fill(arena, -2, -3, 3, 3, 1, Material.STONE);
            Block owners = bed(arena, 0, 2, 0, true);
            fill(arena, -1, 4, 2, 6, 3, Material.STONE);
            fill(arena, -2, 3, 3, 6, 5, Material.AIR);
            emptyBed = bed(arena, 0, 4, 5, false);
            begin(arena, owners, -1, 5);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            tickSleep();
            highest = Math.max(highest, body.getLocation().getY());
            everMarked |= isMarked(emptyBed);
            if (!sleep.isAsleep()) {
                return null;
            }
            Location at = body.getLocation();
            boolean onTheFloor = liesBesideTheOwnersBed(at, ownerBed);
            boolean neverUp = highest < emptyBed.getY();
            String detail = Checks.fmt("lay down at tick %d at %.2f, %.2f, %.2f; "
                + "beside its owner's bed on the floor: %b; the highest it was %.2f, the bed above at %d: "
                + "never up there: %b; the bed was marked: %b; it set off for that bed first: %b; log: %s",
                tick, at.getX(), at.getY(), at.getZ(), onTheFloor, highest, emptyBed.getY(), neverUp, everMarked,
                setOffForABed(), log());
            sleep.wake(body);
            return verdict(setOffForABed() && onTheFloor && neverUp && !everMarked, detail);
        }
    }

    /**
     * The only empty bed walled in, a floor beside the owner's bed: it finds no way to the bed and lies on the floor,
     * and the bed is never marked. Written to fail on the code before, which put it on the walled bed.
     */
    private static final class NoWayToTheBed extends Scene {
        private Block emptyBed;
        private boolean everMarked;

        @Override
        public String id() {
            return "sleep_no_way_to_the_bed";
        }

        @Override
        public String claim() {
            return "With the only empty bed walled in and clear floor beside its owner's bed, "
                    + "the companion lies on that floor and the walled bed is never marked";
        }

        @Override
        public int timeoutTicks() {
            return 300;
        }

        @Override
        public void start(Arena arena) {
            Block owners = bed(arena, 0, 1, 0, true);
            emptyBed = bed(arena, 0, 1, 4, false);
            wallRound(arena, -2, 2, 3, 6);
            begin(arena, owners, -8, 2);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            tickSleep();
            everMarked |= isMarked(emptyBed);
            if (!sleep.isAsleep()) {
                return null;
            }
            boolean onTheFloor = liesBesideTheOwnersBed(body.getLocation(), ownerBed);
            sleep.wake(body);
            String detail = Checks.fmt("lay down at tick %d; on the floor beside its owner's bed: %b; "
                + "the walled bed was marked: %b; log: %s", tick, onTheFloor, everMarked, log());
            return verdict(setOffForABed() && onTheFloor && !everMarked, detail);
        }
    }

    /**
     * A player's mark is put on the bed it walks to, and a second empty bed is near: it lies in the second, and the
     * first is still marked after it wakes. Written to fail on the code before, which marked the first when it chose
     * it, took it, and gave it back to the player on waking.
     */
    private static final class BedTakenOnTheWay extends Scene {
        private static final int TAKEN_AT = 10;
        /** How much nearer the first bed it must be by then, to have been walking to it. */
        private static final double NEARER_BY = 0.5;
        private Block firstBed;
        private Block secondBed;
        private double farAtFirst;
        private double nearer;
        private boolean onItsWayToTheFirst;

        @Override
        public String id() {
            return "sleep_bed_taken_on_the_way";
        }

        @Override
        public String claim() {
            return "When a player takes the bed it is walking to, the companion lies in a second empty bed, "
                    + "and the first is still marked after it wakes";
        }

        @Override
        public int timeoutTicks() {
            return 400;
        }

        @Override
        public void start(Arena arena) {
            Block owners = bed(arena, 0, 1, 0, true);
            firstBed = bed(arena, 0, 1, 3, false);
            secondBed = bed(arena, 0, 1, -3, false);
            begin(arena, owners, -6, 1);
            farAtFirst = body.getLocation().distance(firstBed.getLocation());
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (tick == TAKEN_AT) {
                nearer = farAtFirst - body.getLocation().distance(firstBed.getLocation());
                onItsWayToTheFirst = !sleep.isAsleep() && setOffForABed() && nearer >= NEARER_BY && !isMarked(firstBed);
                markAsAPlayer(firstBed);
            }
            tickSleep();
            if (!sleep.isAsleep()) {
                return null;
            }
            boolean inTheSecond = liesOnBed(body.getLocation(), secondBed) && isMarked(secondBed);
            sleep.wake(body);
            boolean firstStillMarked = isMarked(firstBed);
            boolean secondFreed = !isMarked(secondBed);
            String detail = Checks.fmt("the first bed taken at tick %d, unmarked until then and the companion on its "
                + "way there: %b, %.2f blocks nearer it than at first, at least %.1f asked; "
                + "lay down at tick %d in the second bed, marked: %b; "
                + "after waking the first bed is still marked: %b and the second is given back: %b; log: %s",
                TAKEN_AT, onItsWayToTheFirst, nearer, NEARER_BY, tick, inTheSecond, firstStillMarked, secondFreed,
                log());
            return verdict(onItsWayToTheFirst && inTheSecond && firstStillMarked && secondFreed, detail);
        }
    }

    /**
     * A plugin asked about the move onto a bed cancels it, or changes the bed. The bed is not marked, the body keeps
     * its gravity and is where it stood, and it takes the next place: the floor beside its owner's bed. That
     * Entity.teleport calls EntityTeleportEvent for a mannequin, and that a cancelled event makes it answer false and
     * move nothing, is read in the server's code, and seen in five full runs on 2026-12-26: Tested.
     */
    private static final class MoveComesToNothing extends Scene implements Listener {
        private final String id;
        private final String what;
        private final Consumer<EntityTeleportEvent> meddling;
        private Block emptyBed;
        private int moves;
        private int meddledAt = -1;
        private boolean whereItStood;
        private boolean gravityKept;
        private boolean bedFree;
        private boolean awakeAfterwards;
        private boolean everMarked;

        MoveComesToNothing(String id, String what, Consumer<EntityTeleportEvent> meddling) {
            this.id = id;
            this.what = what;
            this.meddling = meddling;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public String claim() {
            return "When " + what + ", the bed is not marked, the companion is where it stood, keeps its gravity "
                    + "and takes the next place, the floor beside its owner's bed";
        }

        @Override
        public int timeoutTicks() {
            return 400;
        }

        @Override
        public void start(Arena arena) {
            Block owners = bed(arena, 0, 1, 0, true);
            emptyBed = bed(arena, 0, 1, 3, false);
            begin(arena, owners, -5, 1);
            Checks.listen(this);
        }

        @EventHandler
        public void onTeleport(EntityTeleportEvent event) {
            boolean ontoABed = event.getTo() != null && event.getTo().getBlock().getType() == Material.RED_BED;
            if (event.getEntity().equals(body) && ontoABed) {
                moves++;
                meddling.accept(event);
            }
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            Location stood = body.getLocation();
            tickSleep();
            everMarked |= isMarked(emptyBed);
            if (moves > 0 && meddledAt < 0) {
                meddledAt = tick;
                whereItStood = isSamePlace(body.getLocation(), stood);
                gravityKept = body.hasGravity();
                bedFree = !isMarked(emptyBed);
                awakeAfterwards = !sleep.isAsleep();
            }
            if (!sleep.isAsleep()) {
                return null;
            }
            boolean onTheFloor = liesBesideTheOwnersBed(body.getLocation(), ownerBed);
            HandlerList.unregisterAll(this);
            sleep.wake(body);
            String detail = Checks.fmt("moves onto the bed asked for: %d, 1 asked, the first at tick %d; "
                + "after that tick it was where it stood: %b, kept its gravity: %b, the bed was free: %b, "
                + "it was still up: %b; the bed was ever marked: %b; "
                + "it lay down at tick %d on the floor beside its owner's bed: %b; log: %s",
                moves, meddledAt, whereItStood, gravityKept, bedFree, awakeAfterwards, everMarked, tick, onTheFloor,
                log());
            return verdict(moves == 1 && whereItStood && gravityKept && bedFree && awakeAfterwards && !everMarked
                    && onTheFloor, detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            HandlerList.unregisterAll(this);
            return Outcome.fail("never lay down; moves onto the bed asked for: " + moves + "; log: " + log());
        }

        @Override
        public void onThrow(Arena arena) {
            HandlerList.unregisterAll(this);
        }
    }

    /**
     * A plugin turns the bed as the body is moved onto it, and then refuses the move back: the body is left where it
     * is, awake, with its gravity and no bed marked, and no other place is tried on that tick. What it does after is
     * not asked here.
     */
    private static final class MoveBackRefused extends Scene implements Listener {
        private Block emptyBed;
        private int movesOnto;
        private int movesAfter;

        @Override
        public String id() {
            return "sleep_move_back_refused";
        }

        @Override
        public String claim() {
            return "When a listener turns the bed as the companion is moved onto it and cancels the move back, "
                    + "the companion is awake on that tick, with its gravity and no bed marked, "
                    + "and goes nowhere else";
        }

        @Override
        public int timeoutTicks() {
            return 300;
        }

        @Override
        public void start(Arena arena) {
            Block owners = bed(arena, 0, 1, 0, true);
            emptyBed = bed(arena, 0, 1, 3, false);
            begin(arena, owners, -5, 1);
            Checks.listen(this);
        }

        @EventHandler
        public void onTeleport(EntityTeleportEvent event) {
            if (!event.getEntity().equals(body)) {
                return;
            }
            if (movesOnto == 0) {
                movesOnto++;
                turnRound(emptyBed);
            } else {
                movesAfter++;
                event.setCancelled(true);
            }
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            tickSleep();
            if (movesOnto == 0 && !sleep.isAsleep()) {
                return null;
            }
            HandlerList.unregisterAll(this);
            if (movesOnto == 0) {
                return Outcome.fail("lay down with no move seen; log: " + log());
            }
            boolean awake = !sleep.isAsleep();
            boolean noOtherPlace = !said.contains(TO_THE_FLOOR) && !steering.isWalking();
            boolean gravity = body.hasGravity();
            boolean free = !isMarked(emptyBed);
            boolean leftOnTheBed = liesOnBed(body.getLocation(), emptyBed);
            sleep.wake(body);
            String detail = Checks.fmt("the bed turned in the move at tick %d, moves asked for after it: %d, 1 asked; "
                + "on that tick it was awake: %b, with its gravity: %b, the bed was free: %b, "
                + "it was where the first move put it: %b, and it chose no other place and was not walking: %b; "
                + "log: %s",
                tick, movesAfter, awake, gravity, free, leftOnTheBed, noOtherPlace, log());
            return verdict(movesAfter == 1 && awake && gravity && free && leftOnTheBed && noOtherPlace, detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            HandlerList.unregisterAll(this);
            return super.onTimeout(arena);
        }

        @Override
        public void onThrow(Arena arena) {
            HandlerList.unregisterAll(this);
        }
    }

    /**
     * The only clear floor beside its owner's bed is filled while it walks there, at the foot end, not in the cell it
     * walks to: it does not lie there with its feet in a block, but where it stands.
     */
    private static final class FloorFilledOnTheWay extends Scene {
        private static final int FILLED_AT = 10;
        private boolean onItsWay;

        @Override
        public String id() {
            return "sleep_floor_filled_on_the_way";
        }

        @Override
        public String claim() {
            return "When the block at the foot end of the floor it walks to is filled on its way, "
                    + "the companion does not lie down there but where it stands";
        }

        @Override
        public int timeoutTicks() {
            return 300;
        }

        @Override
        public void start(Arena arena) {
            Block owners = bed(arena, 0, 1, 0, true);
            arena.block(1, 1, -1, Material.STONE);
            begin(arena, owners, -6, 1);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (tick == FILLED_AT) {
                onItsWay = !sleep.isAsleep() && said.contains(TO_THE_FLOOR);
                arena.block(0, 1, 1, Material.STONE);
            }
            Location stood = body.getLocation();
            tickSleep();
            if (!sleep.isAsleep()) {
                return null;
            }
            boolean whereItStood = isSamePlace(body.getLocation(), stood);
            boolean onTheFloor = liesBesideTheOwnersBed(body.getLocation(), ownerBed);
            sleep.wake(body);
            String detail = Checks.fmt("the floor filled at tick %d, the companion on its way there: %b; "
                + "it lay down at tick %d where it stood: %b, beside its owner's bed: %b; log: %s",
                FILLED_AT, onItsWay, tick, whereItStood, onTheFloor, log());
            return verdict(onItsWay && whereItStood && !onTheFloor, detail);
        }
    }

    /**
     * Both sides of its owner's bed are clear; a plugin fills the foot end of the one it chose as it is moved onto it:
     * it is put back where it stood, and then lies on the other side.
     */
    private static final class FloorFilledInTheMove extends Scene implements Listener {
        private int moves;
        private boolean chosenSideFirst;
        private boolean awakeAfterIt;
        private boolean whereItStood;
        private int filledAt = -1;

        @Override
        public String id() {
            return "sleep_floor_filled_in_the_move";
        }

        @Override
        public String claim() {
            return "When a listener fills the foot end of the floor beside its owner's bed as the companion is moved "
                    + "onto it, the companion is put back where it stood and then lies on the other side of the bed";
        }

        @Override
        public int timeoutTicks() {
            return 500;
        }

        @Override
        public void start(Arena arena) {
            Block owners = bed(arena, 0, 1, 0, true);
            begin(arena, owners, -5, 1);
            Checks.listen(this);
        }

        @EventHandler
        public void onTeleport(EntityTeleportEvent event) {
            if (!event.getEntity().equals(body)) {
                return;
            }
            moves++;
            if (moves == 1) {
                chosenSideFirst = isOnTheSideItCameFrom(event.getTo());
                BlockFace towardsHead = ((Bed) ownerBed.getBlockData()).getFacing();
                ownerBed.getRelative(BlockFace.SOUTH).getRelative(towardsHead.getOppositeFace())
                        .setType(Material.STONE, false);
            }
        }

        /** The body starts south of the bed, so that side is the nearer. */
        private boolean isOnTheSideItCameFrom(Location at) {
            return at.getZ() > ownerBed.getZ() + 1.0;
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            Location stood = body.getLocation();
            tickSleep();
            if (moves > 0 && filledAt < 0) {
                filledAt = tick;
                awakeAfterIt = !sleep.isAsleep();
                whereItStood = isSamePlace(body.getLocation(), stood);
            }
            if (!sleep.isAsleep()) {
                return null;
            }
            HandlerList.unregisterAll(this);
            Location at = body.getLocation();
            boolean onTheOtherSide = liesBesideTheOwnersBed(at, ownerBed) && !isOnTheSideItCameFrom(at);
            sleep.wake(body);
            String detail = Checks.fmt("moved first to the side it came from: %b, its foot end filled in that move at "
                + "tick %d; after that tick it was awake: %b, where it stood: %b; it lay down at tick %d on the other "
                + "side: %b; moves asked for: %d, 3 asked; log: %s",
                chosenSideFirst, filledAt, awakeAfterIt, whereItStood, tick, onTheOtherSide, moves, log());
            return verdict(chosenSideFirst && awakeAfterIt && whereItStood && onTheOtherSide && moves == 3, detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            HandlerList.unregisterAll(this);
            return Outcome.fail("never lay down; moves asked for: " + moves + "; log: " + log());
        }

        @Override
        public void onThrow(Arena arena) {
            HandlerList.unregisterAll(this);
        }
    }

    /**
     * The body's gravity throws as it is taken away and as it is given back: the bed is free again after each waking,
     * and the gravity comes back with the next one that does not throw. The body given to the sleep is the real one in
     * everything but that.
     */
    private static final class GravityThatThrows extends Scene {
        private Block emptyBed;
        private Location start;
        /** The value of the gravity that throws as it is set; null for none. */
        private Boolean throwsFor;
        private boolean lyingDownThrew;
        private boolean backAtTheStart;
        private boolean markedHalfWay;
        private boolean freeAfterIt;

        @Override
        public String id() {
            return "sleep_gravity_that_throws_leaves_no_bed_marked";
        }

        @Override
        public String claim() {
            return "When the body's gravity throws as the companion lies down and as it gets up, "
                    + "the bed is free again each time, and the gravity comes back on the next try";
        }

        @Override
        public int timeoutTicks() {
            return 400;
        }

        @Override
        public void start(Arena arena) {
            Block owners = bed(arena, 0, 1, 0, true);
            emptyBed = bed(arena, 0, 1, 3, false);
            begin(arena, owners, -3, 1);
            start = body.getLocation();
            body = throwingAsAsked(body);
        }

        private Mannequin throwingAsAsked(Mannequin real) {
            return (Mannequin) Proxy.newProxyInstance(Mannequin.class.getClassLoader(),
                    new Class<?>[] {Mannequin.class}, (proxy, method, args) -> {
                        if (method.getName().equals("setGravity") && args[0].equals(throwsFor)) {
                            throw new IllegalStateException(STAGED);
                        }
                        try {
                            return method.invoke(real, args);
                        } catch (InvocationTargetException wrapped) {
                            throw wrapped.getCause();
                        }
                    });
        }

        /** Runs it with setting the gravity to this value throwing. True if that throw came out of it. */
        private boolean threwFor(boolean gravity, Runnable step) {
            throwsFor = gravity;
            try {
                step.run();
                return false;
            } catch (IllegalStateException thrown) {
                if (!STAGED.equals(thrown.getMessage())) {
                    throw thrown;
                }
                return true;
            } finally {
                throwsFor = null;
            }
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (!lyingDownThrew) {
                lyingDownThrew = threwFor(false, this::tickSleep);
                if (lyingDownThrew) {
                    markedHalfWay = isMarked(emptyBed);
                    freeAfterIt = threwFor(true, () -> sleep.wake(body)) && !isMarked(emptyBed);
                    // From the top of the bed the walk would be another scene.
                    backAtTheStart = steering.putAt(start) && isSamePlace(body.getLocation(), start);
                }
                return null;
            }
            tickSleep();
            if (!sleep.isAsleep()) {
                return null;
            }
            boolean inTheBed = liesOnBed(body.getLocation(), emptyBed) && isMarked(emptyBed);
            boolean freeAfterWaking = threwFor(true, () -> sleep.wake(body)) && !isMarked(emptyBed);
            boolean stillWeightless = !body.hasGravity();
            sleep.wake(body);
            String detail = Checks.fmt("lying down threw with the bed marked: %b; the waking after it threw "
                + "and the bed was free: %b; put back at its start: %b; then asleep in the bed at tick %d: %b; "
                + "that waking threw and the bed was free: %b, with no gravity yet: %b; gravity after one more: %b; "
                + "log: %s",
                markedHalfWay, freeAfterIt, backAtTheStart, tick, inTheBed, freeAfterWaking, stillWeightless,
                body.hasGravity(), log());
            return verdict(markedHalfWay && freeAfterIt && backAtTheStart && inTheBed && freeAfterWaking
                    && stillWeightless && body.hasGravity(), detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("lying down threw: " + lyingDownThrew + ", and it did not lie down after; log: "
                    + log());
        }
    }

    /**
     * The bed it lies in is broken, and two ticks later a new one, marked by a player, is put in the same place: it
     * gets up when the bed goes, and the new bed is still marked after it wakes. Written to fail on the code before,
     * which stayed asleep on nothing and gave the new bed back to the player on waking.
     */
    private static final class BedBrokenUnderIt extends Scene {
        private static final int ASLEEP_FOR = 5;
        private static final int NEW_BED_AFTER = 2;
        private Block emptyBed;
        private int firstAsleepAt = -1;
        private int brokenAt = -1;
        private boolean inTheBed;
        private boolean upWhenBroken;
        private int woke;

        @Override
        public String id() {
            return "sleep_bed_broken_under_it";
        }

        @Override
        public String claim() {
            return "When the bed it sleeps in is broken, the companion gets up, "
                    + "and a new bed put there and marked by a player stays marked after the companion wakes";
        }

        @Override
        public int timeoutTicks() {
            return 400;
        }

        @Override
        public void start(Arena arena) {
            Block owners = bed(arena, 0, 1, 0, true);
            emptyBed = bed(arena, 0, 1, 3, false);
            begin(arena, owners, -2, 1);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (brokenAt >= 0 && tick == brokenAt + NEW_BED_AFTER) {
                emptyBed = bed(arena, 0, 1, 3, true);
            }
            tickSleep();
            if (firstAsleepAt < 0) {
                firstAsleepAt = sleep.isAsleep() ? tick : -1;
                return null;
            }
            if (brokenAt < 0 && tick == firstAsleepAt + ASLEEP_FOR) {
                brokenAt = tick;
                inTheBed = sleep.isAsleep() && liesOnBed(body.getLocation(), emptyBed) && isMarked(emptyBed);
                arena.block(0, 1, 3, Material.AIR);
                arena.block(1, 1, 3, Material.AIR);
                return null;
            }
            if (brokenAt >= 0 && tick == brokenAt + 1) {
                upWhenBroken = !sleep.isAsleep();
                woke = (int) said.stream().filter("woke up"::equals).count();
            }
            if (brokenAt < 0 || tick <= brokenAt + NEW_BED_AFTER || !sleep.isAsleep()) {
                return null;
            }
            sleep.wake(body);
            boolean newBedStillMarked = isMarked(emptyBed);
            String detail = Checks.fmt("asleep at tick %d, the bed broken at tick %d under it: %b, "
                + "up on the next tick: %b, "
                + "\"woke up\" said %d time(s) by then; "
                + "a new bed marked by a player at tick %d, still marked after waking: %b; log: %s",
                firstAsleepAt, brokenAt, inTheBed, upWhenBroken, woke, brokenAt + NEW_BED_AFTER, newBedStillMarked,
                log());
            return verdict(inTheBed && upWhenBroken && woke == 1 && newBedStillMarked, detail);
        }
    }

    /**
     * Asleep in an empty bed in an area that is let go: the bed is free by the end of the chunk's unload, nothing loads
     * the area again and no body is made there while it is let go, the bed is still free as the chunk loads, before the
     * plugin hears of that, and the new body goes to it as an empty one. The bed is read only as its chunk unloads and
     * loads ({@link BedAsItsChunkGoesAndComes}): a read in between would load it. Written to fail on the code that kept
     * the mark for the next body, and on the code that wrote the bed after the unload, which loaded the area and made a
     * body there at once. The area is let go as the checks of a body gone with its area do ({@link HeldArea}): near, so
     * that the chunk stays in memory, and far, so that it is saved, unloaded outright and read back from the save,
     * which an armour stand put beside the bed shows. Its errand throws as it is put down for that, once.
     */
    private static final class GivesTheBedBackWhenItsAreaUnloads extends ScriptedCompanionCheck {
        private static final int OWNER_TO_BED_AT = 5;
        private static final int ASLEEP_FOR = 5;
        /** Ticks the area is left let go, after the body went, to show that nothing loads it again. */
        private static final int STAYS_GONE_FOR = 40;
        private static final double STAND_REACH = 8.0;
        private static final String UNLOADED = "unloaded with its chunk";
        private final String id;
        private final double floorDz;
        private final boolean outright;
        private final ErrandNotPutDown errand = new ErrandNotPutDown();
        private HeldArea area;
        private GoneWithItsArea watch;
        private BedAsItsChunkGoesAndComes bedWatch;
        private ArmorStand stand;
        private Block ownerBed;
        private Block emptyBed;
        private int asleepAt = -1;
        private boolean markedWhileAsleep;
        private int goneAt = -1;
        private int heldAt = -1;
        private boolean goneWithItsArea;
        private boolean threwAtTheLoss;

        GivesTheBedBackWhenItsAreaUnloads(String id, double floorDz, boolean outright) {
            this.id = id;
            this.floorDz = floorDz;
            this.outright = outright;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public String claim() {
            return "Asleep in an empty bed when its area is unloaded" + (outright ? ", saved and read back" : "")
                    + ", the demo companion leaves the bed free as the chunk goes and as it comes back, the area is "
                    + "not loaded for it and no body is made meanwhile, also when putting its errand down throws";
        }

        @Override
        public int timeoutTicks() {
            return OWNER_TO_BED_AT + 120 + ASLEEP_FOR + 2 * HeldArea.UNLOAD_WITHIN + STAYS_GONE_FOR + 300;
        }

        @Override
        public void start(Arena arena) {
            area = HeldArea.at(arena, floorDz);
            watch = new GoneWithItsArea(area);
            Location place = area.place();
            ownerBed = area.bed(0, -2, false);
            emptyBed = area.bed(0, 2, false);
            stand = arena.track(place.getWorld().spawn(place.clone().add(-3.0, 0.0, 3.0), ArmorStand.class));
            bedWatch = BedAsItsChunkGoesAndComes.watch(emptyBed);
            startCompanion(place);
        }

        @Override
        void beforeCompanionTick(int tick) {
            watch.look(tick, body());
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (goneAt < 0) {
                if (fresh.stream().anyMatch(line -> line.startsWith(UNLOADED))) {
                    goneAt = tick;
                    goneWithItsArea = watch.seen() && !watch.fullWhenGone();
                    threwAtTheLoss = errand.threw;
                } else {
                    untilItGoes(tick);
                    return null;
                }
            }
            if (heldAt < 0) {
                return whileGone(tick);
            }
            return bedChosenByTheNewBody() ? finish(judge()) : null;
        }

        private void untilItGoes(int tick) {
            if (tick == OWNER_TO_BED_AT) {
                companion.start(errand);
                owner.lieIn(ownerBed);
            }
            if (asleepAt < 0 && has(Pose.SLEEPING)) {
                asleepAt = tick;
                markedWhileAsleep = isMarked(emptyBed);
            }
            if (asleepAt >= 0 && tick == asleepAt + ASLEEP_FOR) {
                watch.letGo(tick);
            }
        }

        /** Nothing is read in the area here. It must stay let go, with no body, from the tick its body went. */
        private Outcome whileGone(int tick) {
            if (area.isFull() || bedWatch.loads() != 0 || timesSaid("body spawned") != 1 || body() != null) {
                return finish(Outcome.fail(Checks.fmt("the area was loaded again, or a body made, without a word from "
                        + "this check: its body went at tick %d, at tick %d the area is full: %b, its chunk's loads: "
                        + "%d (0 asked), bodies made: %d (1 asked), body now: %b; %s; log: %s", goneAt, tick,
                        area.isFull(), bedWatch.loads(), timesSaid("body spawned"), body() != null, bedWatch,
                        log())));
            }
            if (tick >= goneAt + STAYS_GONE_FOR && (!outright || stand.isDead())) {
                heldAt = tick;
                area.hold();
            }
            return null;
        }

        /** True once the new body, made after the area was held again, has gone to the bed as an empty one. */
        private boolean bedChosenByTheNewBody() {
            int newBodyAt = said.lastIndexOf("body spawned");
            return timesSaid("body spawned") == 2 && body() != null
                    && said.subList(newBodyAt, said.size()).contains("going to an empty bed");
        }

        private Outcome judge() {
            String detail = Checks.fmt("asleep at tick %d with the bed marked: %b; its body went with the area at tick "
                    + "%d, the area no longer full: %b, putting its errand down threw: %b; %s; the area stayed let go "
                    + "with no body until tick %d, unloaded outright: %b; then the new body went to the bed as an "
                    + "empty one; log: %s", asleepAt, markedWhileAsleep, goneAt, goneWithItsArea, threwAtTheLoss,
                    bedWatch, heldAt, stand.isDead(), log());
            return verdict(markedWhileAsleep && goneWithItsArea && threwAtTheLoss && bedWatch.wentAndCameFreeOnce(),
                    detail);
        }

        private Outcome finish(Outcome outcome) {
            companion.remove();
            putBack();
            return outcome;
        }

        private void putBack() {
            if (bedWatch != null) {
                bedWatch.stop();
            }
            if (area != null) {
                area.hold();
                area.place().getNearbyEntitiesByType(ArmorStand.class, STAND_REACH).forEach(Entity::remove);
                area.putBack();
            }
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return finish(Outcome.fail(Checks.fmt("timed out; asleep at tick %d, its body went at tick %d, held again "
                    + "at tick %d; the armour stand gone: %b; %s; log: %s", asleepAt, goneAt, heldAt, stand.isDead(),
                    bedWatch, log())));
        }

        @Override
        public void onThrow(Arena arena) {
            putBack();
        }
    }

    /** Work with nothing to do, that throws once as it is put down with its body gone from the world. */
    private static final class ErrandNotPutDown implements Errand {
        private boolean threw;

        @Override
        public String name() {
            return "chores";
        }

        @Override
        public String orderWord() {
            return "gather";
        }

        @Override
        public boolean tick(Worker worker) {
            return true;
        }

        @Override
        public ErrandEnding ending() {
            return new ErrandEnding(EventDetail.ReasonCode.OTHER, "", "");
        }

        @Override
        public void pause(Worker worker) {
            if (!threw && !worker.body().isValid()) {
                threw = true;
                throw new IllegalStateException(STAGED);
            }
        }
    }
}
