package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.BedSide;
import dev.hallonia.spike.core.Cell;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.Bed;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Pose;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityTeleportEvent;

/**
 * Lying down in a bed by walking to it and lying down from beside it (issue #44, docs/lie-down-in-a-bed-design.md,
 * section 5: the first seven of the design's checks, the others come in a second round). Each ticks the sleep as
 * {@code sleep_in_empty_bed} does ({@link PluginRuleChecks}), a body and its steering and a {@link Sleep}, except the
 * last, which needs the companion's own tick for an area that unloads.
 *
 * <p>Every scene is built to fail on the code before the walk, where the body was put on the bed from wherever it stood
 * after 40 ticks. None has run on a server yet: Hypothesis.
 */
final class SleepWalkChecks {
    /** The most a body walking or sprinting moves across in a tick (the long-walk checks measured 0.281). */
    private static final double MOST_A_SPRINT_MOVES = 0.3;
    private static final double SAME_PLACE = 0.05;

    private SleepWalkChecks() {
    }

    static List<Check> all() {
        return List.of(
                new WalksTheWholeWay(),
                new FromTheWrongFloor(),
                new NoWayToTheBed(),
                new BedTakenOnTheWay(),
                new MoveRefused(),
                new BedBrokenUnderIt(),
                new GivesTheBedBackWhenItsAreaUnloads());
    }

    /** A bed with its foot at (dx, dz) and its head one block on along +X, at height dy (1 is where a body stands). */
    private static Block bed(Arena arena, int dx, int dy, int dz, boolean occupied) {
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

    private static boolean isMarked(Block head) {
        return ((Bed) head.getBlockData()).isOccupied();
    }

    /** What a player's lying down does to the bed, as far as the sleep reads it: the head block is marked. */
    private static void markAsAPlayer(Block head) {
        Bed data = (Bed) head.getBlockData();
        data.setOccupied(true);
        head.setBlockData(data, false);
    }

    /** True if the point is within 0.05 of where a body lies in the bed whose head this is. */
    private static boolean liesOnBed(Location at, Block head) {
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
            sleep = new Sleep(said::add);
        }

        void tickSleep() {
            sleep.ownerInBed(true);
            sleep.tick(body, steering, ownerBed);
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
                + "never up there: %b; the bed was marked: %b; log: %s",
                tick, at.getX(), at.getY(), at.getZ(), onTheFloor, highest, emptyBed.getY(), neverUp, everMarked,
                log());
            sleep.wake(body);
            return verdict(onTheFloor && neverUp && !everMarked, detail);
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
            return verdict(onTheFloor && !everMarked, detail);
        }
    }

    /**
     * A player's mark is put on the bed it walks to, and a second empty bed is near: it lies in the second, and the
     * first is still marked after it wakes. Written to fail on the code before, which marked the first when it chose
     * it, took it, and gave it back to the player on waking.
     */
    private static final class BedTakenOnTheWay extends Scene {
        private static final int TAKEN_AT = 10;
        private Block firstBed;
        private Block secondBed;
        private boolean walkingAtTheTime;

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
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (tick == TAKEN_AT) {
                walkingAtTheTime = !sleep.isAsleep();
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
            String detail = Checks.fmt("the first bed taken at tick %d, while it was still walking: %b; "
                + "lay down at tick %d in the second bed, marked: %b; "
                + "after waking the first bed is still marked: %b and the second is given back: %b; log: %s",
                TAKEN_AT, walkingAtTheTime, tick, inTheSecond, firstStillMarked, secondFreed, log());
            return verdict(walkingAtTheTime && inTheSecond && firstStillMarked && secondFreed, detail);
        }
    }

    /**
     * A plugin cancels the move onto a bed. The body is not marked on the bed nor weightless, and it takes the next
     * place: the floor beside its owner's bed. That Entity.teleport calls EntityTeleportEvent for a mannequin, and
     * that a cancelled event makes it answer false and move nothing, is read in the server's code, not yet run:
     * Hypothesis.
     */
    private static final class MoveRefused extends Scene implements Listener {
        private Block emptyBed;
        private int refusals;
        private int refusedAt = -1;
        private boolean gravityKept;
        private boolean bedFree;
        private boolean awakeAfterwards;
        private boolean everMarked;

        @Override
        public String id() {
            return "sleep_move_refused";
        }

        @Override
        public String claim() {
            return "When a listener cancels the move onto the bed, the bed is not marked, "
                    + "the companion keeps its gravity and takes the next place, the floor beside its owner's bed";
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
                refusals++;
                event.setCancelled(true);
            }
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            tickSleep();
            everMarked |= isMarked(emptyBed);
            if (refusals > 0 && refusedAt < 0) {
                refusedAt = tick;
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
            String detail = Checks.fmt("the move onto the bed was refused %d time(s), first at tick %d; "
                + "on that tick it kept its gravity: %b, the bed was free: %b, it was still up: %b; "
                + "the bed was ever marked: %b; it lay down at tick %d on the floor beside its owner's bed: %b; "
                + "log: %s",
                refusals, refusedAt, gravityKept, bedFree, awakeAfterwards, everMarked, tick, onTheFloor, log());
            return verdict(refusals == 1 && gravityKept && bedFree && awakeAfterwards && !everMarked && onTheFloor,
                    detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            HandlerList.unregisterAll(this);
            return Outcome.fail("never lay down; refused " + refusals + " time(s); log: " + log());
        }

        @Override
        public void onThrow(Arena arena) {
            HandlerList.unregisterAll(this);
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
            String detail = Checks.fmt("asleep at tick %d, the bed broken at tick %d, up on the next tick: %b, "
                + "\"woke up\" said %d time(s) by then; "
                + "a new bed marked by a player at tick %d, still marked after waking: %b; log: %s",
                firstAsleepAt, brokenAt, upWhenBroken, woke, brokenAt + NEW_BED_AFTER, newBedStillMarked, log());
            return verdict(upWhenBroken && woke == 1 && newBedStillMarked, detail);
        }
    }

    /**
     * Asleep in an empty bed in an area that is let go: once its body has gone with the area, and before any new body,
     * the bed is no longer marked. Written to fail on the code before, which kept the bed marked until a new body came
     * and its owner was up. The area is let go as the checks of a body gone with its area do ({@link HeldArea}).
     */
    private static final class GivesTheBedBackWhenItsAreaUnloads extends ScriptedCompanionCheck {
        private static final int OWNER_TO_BED_AT = 5;
        private static final int ASLEEP_FOR = 5;
        private static final String UNLOADED = "unloaded with its chunk";
        private HeldArea area;
        private GoneWithItsArea watch;
        private Block ownerBed;
        private Block emptyBed;
        private int asleepAt = -1;
        private boolean markedWhileAsleep;
        private boolean letGo;

        @Override
        public String id() {
            return "sleep_gives_the_bed_back_when_its_area_unloads";
        }

        @Override
        public String claim() {
            return "Asleep in an empty bed when its area is unloaded, the demo companion gives the bed back "
                    + "as its body goes, with no new body yet";
        }

        @Override
        public int timeoutTicks() {
            return OWNER_TO_BED_AT + 120 + ASLEEP_FOR + HeldArea.UNLOAD_WITHIN + 40;
        }

        @Override
        public void start(Arena arena) {
            area = HeldArea.besideArena(arena);
            watch = new GoneWithItsArea(area);
            Location place = area.place();
            ownerBed = bedAt(place, 0, -2);
            emptyBed = bedAt(place, 0, 2);
            startCompanion(place);
        }

        /** A bed whose foot is this far from the place across and along, head along +X, in the area's air. */
        private static Block bedAt(Location place, int dx, int dz) {
            Block head = null;
            for (Bed.Part part : Bed.Part.values()) {
                Bed data = (Bed) Material.RED_BED.createBlockData();
                data.setFacing(BlockFace.EAST);
                data.setPart(part);
                Block block = place.getBlock().getRelative(part == Bed.Part.HEAD ? dx + 1 : dx, 0, dz);
                block.setBlockData(data, false);
                head = part == Bed.Part.HEAD ? block : head;
            }
            return head;
        }

        @Override
        void beforeCompanionTick(int tick) {
            watch.look(tick, body());
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (fresh.stream().anyMatch(line -> line.startsWith(UNLOADED))) {
                boolean given = !isMarked(emptyBed);
                boolean noNewBody = timesSaid("body spawned") == 1;
                String detail = Checks.fmt("asleep at tick %d with the bed marked: %b; "
                        + "its body went with the area at tick %d, the bed then given back: %b, "
                        + "bodies made so far: %d (1 asked); log: %s",
                        asleepAt, markedWhileAsleep, tick, given, timesSaid("body spawned"), log());
                return finish(verdict(markedWhileAsleep && given && noNewBody, detail));
            }
            if (tick == OWNER_TO_BED_AT) {
                owner.lieIn(ownerBed);
            }
            if (asleepAt < 0 && has(Pose.SLEEPING)) {
                asleepAt = tick;
                markedWhileAsleep = isMarked(emptyBed);
            }
            if (asleepAt >= 0 && !letGo && tick == asleepAt + ASLEEP_FOR) {
                watch.letGo(tick);
                letGo = true;
            }
            return null;
        }

        private Outcome finish(Outcome outcome) {
            companion.remove();
            area.putBack();
            return outcome;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return finish(Outcome.fail("its body did not go with the area, or never slept; asleep at tick " + asleepAt
                    + "; log: " + log()));
        }

        @Override
        public void onThrow(Arena arena) {
            if (area != null) {
                area.putBack();
            }
        }
    }
}
