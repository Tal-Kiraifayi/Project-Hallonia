package dev.hallonia.spike.paper;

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
import dev.hallonia.spike.core.BodyPresence;
import dev.hallonia.spike.core.Cell;
import dev.hallonia.spike.core.GuardPosts;
import dev.hallonia.spike.core.loop.EventDetail;
import dev.hallonia.spike.paper.SleepScene.Scene;
import dev.hallonia.spike.paper.home.Sleep;
import dev.hallonia.spike.paper.work.Errand;
import dev.hallonia.spike.paper.work.ErrandEnding;
import dev.hallonia.spike.paper.work.Worker;
import dev.hallonia.spike.paper.world.BlockTerrain;
import dev.hallonia.spike.paper.world.FollowSteering;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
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
 * section 5: seven of the design's checks, the others are in {@link SleepPlaceChecks}; and six for what may change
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
    private static final String STAGED = "staged by the check";

    private SleepWalkChecks() {
    }

    static List<Check> all() {
        return List.of(
                new WalksTheWholeWay(),
                new FromTheWrongFloor(),
                new NoWayToTheBed(),
                new OneSearchATickAtNight(),
                new FoundWayWithAJumpIsKept(),
                new BedTakenOnTheWay(),
                new MoveComesToNothing("sleep_move_refused",
                        "a listener cancels the move onto the bed", event -> event.setCancelled(true)),
                new MoveComesToNothing("sleep_bed_turned_in_the_move",
                        "a listener turns the bed as the companion is moved onto it",
                        event -> turnRound(event.getTo().getBlock())),
                new MoveBackRefused(),
                new GravityThatThrows(),
                new BedBrokenUnderIt(),
                new GivesTheBedBackWhenItsAreaUnloads("sleep_gives_the_bed_back_when_its_area_unloads", HeldArea.NEAR,
                        false),
                new GivesTheBedBackWhenItsAreaUnloads("sleep_bed_given_back_is_saved_with_its_area", HeldArea.FAR,
                        true));
    }

    private static void fill(Arena arena, int dx1, int dz1, int dx2, int dz2, int dy, Material material) {
        for (int dx = dx1; dx <= dx2; dx++) {
            for (int dz = dz1; dz <= dz2; dz++) {
                arena.block(dx, dy, dz, material);
            }
        }
    }

    static void turnRound(Block head) {
        Bed data = (Bed) head.getBlockData();
        data.setFacing(data.getFacing().getOppositeFace());
        head.setBlockData(data, false);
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
     * A bed up on a platform, the body on the ground straight under the cell beside it: it is never put on the bed
     * above, which it could not reach, and stands guard at a post by the owner's bed. The owner's bed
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
                    + "it stands guard at a post by its owner's bed";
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
            if (!said.contains(ON_GUARD)) {
                return null;
            }
            Location at = body.getLocation();
            boolean atAPost = standsAtAPostOf(at, ownerBed);
            boolean neverUp = highest < emptyBed.getY();
            String detail = Checks.fmt("on guard at tick %d at %.2f, %.2f, %.2f; "
                + "at a post two blocks from its owner's bed: %b; the highest it was %.2f, the bed above at %d: "
                + "never up there: %b; the bed was marked: %b; it set off for that bed first: %b; asleep: %b; "
                + "log: %s",
                tick, at.getX(), at.getY(), at.getZ(), atAPost, highest, emptyBed.getY(), neverUp, everMarked,
                setOffForABed(), sleep.isAsleep(), log());
            return verdict(setOffForABed() && atAPost && neverUp && !everMarked && !sleep.isAsleep(), detail);
        }
    }

    /**
     * The only empty bed walled in: it finds no way to the bed and stands guard at a post by the owner's bed, awake,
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
            return "With the only empty bed walled in, the companion stands guard at a post by its owner's bed, "
                    + "awake, and the walled bed is never marked";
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
            if (!said.contains(ON_GUARD)) {
                return null;
            }
            boolean atAPost = standsAtAPostOf(body.getLocation(), ownerBed);
            String detail = Checks.fmt("on guard at tick %d; at a post by its owner's bed: %b; asleep: %b; "
                + "the walled bed was marked: %b; log: %s", tick, atAPost, sleep.isAsleep(), everMarked, log());
            return verdict(setOffForABed() && atAPost && !sleep.isAsleep() && !everMarked, detail);
        }
    }

    /**
     * One companion, four empty beds and every post by its owner's bed shut in by one wall: every place fails it. It
     * makes one search for a way in each tick (issue 458, docs/search-cost-design.md, section 5), eight in all, one for
     * each of four beds and one for each of four posts, tried in that order; at its first guard it has made all eight,
     * and in the 30 ticks after it, awake, with no post held, it makes none. The beds are seen failed one by one, and
     * the posts as the cells it closed, not in its log. Written to fail on the code before, where a tick of eight steps
     * made up to six searches (by the code, five here). The most searches in a tick is shown, with its tick and the
     * time that tick took, not judged.
     */
    private static final class OneSearchATickAtNight extends Scene {
        private static final int PLACES_TRIED = 8;
        /** Ticks watched on guard: long enough for a search that should not be made to show. */
        private static final int WATCHED_ON_GUARD = 30;
        private final Block[] beds = new Block[4];
        private final List<Cell> failedBeds = new ArrayList<>();
        private final List<Cell> posts = new ArrayList<>();
        private int mostInATick;
        private int tickOfMost;
        private double millisOfMost;
        private int guardFrom = -1;
        private int searchesAtGuard;
        private boolean disturbedOnGuard;
        private boolean outOfOrder;
        private boolean placesMatchSearches = true;

        @Override
        public String id() {
            return "sleep_one_search_a_tick_at_night";
        }

        @Override
        public String claim() {
            return "With four beds and every post shut off by a wall, the companion makes at most one search for a "
                    + "way in each tick: four beds fail it one by one, then four different posts are its goals, "
                    + "eight searches by its first guard; then it stands guard awake with no post held and makes "
                    + "no more";
        }

        @Override
        public int timeoutTicks() {
            return 600;
        }

        @Override
        public void start(Arena arena) {
            Block owners = bed(arena, 0, 1, 0, true);
            beds[0] = bed(arena, 0, 1, 3, false);
            beds[1] = bed(arena, 0, 1, -3, false);
            beds[2] = bed(arena, 3, 1, 3, false);
            beds[3] = bed(arena, 3, 1, -3, false);
            wallRound(arena, -6, -6, 6, 6);
            begin(arena, owners, -9, 0);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            int before = steering.searches();
            long from = System.nanoTime();
            tickSleep();
            double millis = (System.nanoTime() - from) / 1.0E6;
            int made = steering.searches() - before;
            if (made > mostInATick) {
                mostInATick = made;
                tickOfMost = tick;
                millisOfMost = millis;
            }
            int newPlaces = seeThePlaces();
            placesMatchSearches &= newPlaces == made && made <= 1;
            if (guardFrom < 0 && said.contains(ON_GUARD)) {
                guardFrom = tick;
                searchesAtGuard = steering.searches();
            }
            if (guardFrom < 0) {
                return null;
            }
            disturbedOnGuard |= made > 0 || sleep.isAsleep() || sleep.guardPost() != null
                    || !sleep.closedPosts().equals(Set.copyOf(posts));
            if (tick < guardFrom + WATCHED_ON_GUARD) {
                return null;
            }
            boolean fourBeds = failedBeds.size() == beds.length && failedBeds.stream().distinct().count() == 4;
            boolean fourPosts = posts.size() == PLACES_TRIED - beds.length && posts.stream().distinct().count() == 4
                    && posts.stream().allMatch(post -> GuardPosts.cellsAround(cellOf(ownerBed),
                            ((Bed) ownerBed.getBlockData()).getFacing().getModX(),
                            ((Bed) ownerBed.getBlockData()).getFacing().getModZ())
                            .contains(post));
            String detail = Checks.fmt("most searches in one tick: %d (first at tick %d, that tick took %.2f ms); "
                    + "searches at the first guard (tick %d): %d, %d asked, and %d after %d more ticks; beds failed in "
                    + "order: %d of 4 different; posts closed: %d of 4 different, "
                    + "in its ring: %b; the beds "
                    + "failed before any post: %b; each tick's new places as many as its searches: %b; "
                    + "disturbed on guard: %b; log: %s", mostInATick, tickOfMost,
                    millisOfMost, guardFrom, searchesAtGuard, PLACES_TRIED, steering.searches(), WATCHED_ON_GUARD,
                    failedBeds.size(), posts.size(), fourPosts, !outOfOrder, placesMatchSearches,
                    disturbedOnGuard, log());
            return verdict(mostInATick == 1 && searchesAtGuard == PLACES_TRIED
                    && steering.searches() == PLACES_TRIED && fourBeds && fourPosts && !outOfOrder
                    && placesMatchSearches && !disturbedOnGuard, detail);
        }

        /**
         * Sees which beds have failed it and which posts it has closed since the last tick, and answers how many are
         * new. Each tick's new places must be as many as the searches it made: one, or none.
         */
        private int seeThePlaces() {
            int found = 0;
            for (Block bed : beds) {
                Cell head = cellOf(bed);
                if (sleep.hasFailed(bed) && !failedBeds.contains(head)) {
                    failedBeds.add(head);
                    outOfOrder |= !posts.isEmpty();
                    found++;
                }
            }
            for (Cell post : sleep.closedPosts()) {
                if (!posts.contains(post)) {
                    posts.add(post);
                    found++;
                }
            }
            return found;
        }

        private static Cell cellOf(Block block) {
            return new Cell(block.getX(), block.getY(), block.getZ());
        }
    }

    /**
     * The only empty bed is across a wall whose only way round has a block in it one high: the way found needs a jump.
     * With the real {@link Sleep}, the search that finds it is the last of its tick but does not stop the steering:
     * after that tick the route is live, the steering asks for a jump, no second search is made, and it lies in the
     * bed. It counts the steering's request for a jump on or after the tick of the search and the later arrival,
     * not a sight of the first take-off.
     * Written to fail on a loop that stops the steering after every search, which forgets the route and its jump and
     * searches again.
     */
    private static final class FoundWayWithAJumpIsKept extends Scene {
        private Block emptyBed;
        private boolean liveAfterTheSearch;
        private int searchTick = -1;
        private boolean jumped;

        @Override
        public String id() {
            return "sleep_found_way_with_a_jump_keeps_its_route";
        }

        @Override
        public String claim() {
            return "When the way to the empty bed that its search finds needs a jump, the route is still live after "
                    + "the tick of the search, the first jump is made, no second search is made, and it lies in the "
                    + "bed";
        }

        @Override
        public int timeoutTicks() {
            return 600;
        }

        @Override
        public void start(Arena arena) {
            Block owners = bed(arena, 0, 1, 0, true);
            emptyBed = bed(arena, 0, 1, 3, false);
            for (int dz = -6; dz <= 3; dz++) {
                arena.block(-4, 1, dz, Material.STONE);
                arena.block(-4, 2, dz, Material.STONE);
            }
            for (int dz = 4; dz <= 6; dz++) {
                arena.block(-4, 1, dz, Material.STONE);
            }
            begin(arena, owners, -10, 0);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            tickSleep();
            if (searchTick < 0 && steering.searches() > 0) {
                searchTick = tick;
                liveAfterTheSearch = steering.isGoingRound();
            }
            jumped |= searchTick >= 0 && steering.isJumpingObstacle();
            if (!sleep.isAsleep()) {
                return null;
            }
            boolean onBed = liesOnBed(body.getLocation(), emptyBed);
            sleep.wake(body);
            String detail = Checks.fmt("searches: %d (the first at tick %d); route live after that tick: %b; a jump "
                    + "was made: %b; lay in the bed at tick %d: %b; log: %s", steering.searches(), searchTick,
                    liveAfterTheSearch, jumped, tick, onBed, log());
            return verdict(steering.searches() == 1 && liveAfterTheSearch && jumped && onBed, detail);
        }
    }

    /**
     * A player's mark is put on the bed it walks to, and a second empty bed is near: it lies in the second, and the
     * first is still marked after it wakes. Written to fail on the code before, which marked the first when it chose
     * it, took it, and gave it back to the player on waking.
     */
    private static final class BedTakenOnTheWay extends Scene {
        /**
         * The player takes the bed at the first tick the companion is on its way and nearer it, not at a fixed tick:
         * how soon a body's first steps show is not the claim. If that has not happened this many ticks after it set
         * off the check fails; when it sets off depends on its turn at the scan, which other checks' companions share.
         */
        private static final int TAKE_WITHIN = 60;
        /** How much nearer the first bed it must be by then, to have been walking to it. */
        private static final double NEARER_BY = 0.5;
        private Block firstBed;
        private Block secondBed;
        private double farAtFirst;
        private double nearer;
        private boolean onItsWayToTheFirst;
        /** First bed is nearer from the start: 6.32 against 7.21 blocks; its way adds +z, the second's takes it off. */
        private static final double TOWARDS_THE_FIRST_BY = 0.1;
        private int takenAt = -1;
        private double startZ;
        private Location startAt;
        private int firstSetOff = -1;
        private int firstMoved = -1;
        private final StringBuilder trace = new StringBuilder();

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
            startAt = body.getLocation();
            startZ = startAt.getZ();
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (takenAt < 0) {
                nearer = farAtFirst - body.getLocation().distance(firstBed.getLocation());
                boolean towardsTheFirst = body.getLocation().getZ() - startZ >= TOWARDS_THE_FIRST_BY;
                onItsWayToTheFirst = !sleep.isAsleep() && setOffForABed() && nearer >= NEARER_BY && towardsTheFirst
                    && !isMarked(firstBed);
                if (onItsWayToTheFirst) {
                    takenAt = tick;
                    markAsAPlayer(firstBed);
                } else if (firstSetOff >= 0 && tick >= firstSetOff + TAKE_WITHIN) {
                    return Outcome.fail(Checks.fmt("the companion was not on its way to the first bed and at least %.1f"
                        + " blocks nearer it, towards it, %d ticks after it set off (%.2f nearer); log: %s;%s",
                        NEARER_BY, TAKE_WITHIN, nearer, log(), trace));
                }
            }
            if (tick == 1 || tick == 5 || tick == 10) {
                trace.append(Checks.fmt(" t%d: age %d, onGround %b, velocity %s;", tick, body.getTicksLived(),
                    body.isOnGround(), body.getVelocity()));
            }
            tickSleep();
            firstSetOff = firstSetOff < 0 && setOffForABed() ? tick : firstSetOff;
            firstMoved = firstMoved < 0 && body.getLocation().distanceSquared(startAt) > 1.0E-6 ? tick : firstMoved;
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
                + "after waking the first bed is still marked: %b and the second is given back: %b; log: %s; "
                + "set off at tick %d, first moved at tick %d,%s",
                takenAt, onItsWayToTheFirst, nearer, NEARER_BY, tick, inTheSecond, firstStillMarked, secondFreed,
                log(), firstSetOff, firstMoved, trace);
            return verdict(onItsWayToTheFirst && inTheSecond && firstStillMarked && secondFreed, detail);
        }
    }

    /**
     * A plugin asked about the move onto a bed cancels it, or changes the bed. The bed is not marked, the body keeps
     * its gravity and is where it stood, and it takes the next place: standing guard at a post by its owner's bed. That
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
                    + "and takes the next place, a post by its owner's bed";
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
            if (!said.contains(ON_GUARD)) {
                return null;
            }
            boolean atAPost = standsAtAPostOf(body.getLocation(), ownerBed);
            HandlerList.unregisterAll(this);
            String detail = Checks.fmt("moves onto the bed asked for: %d, 1 asked, the first at tick %d; "
                + "after that tick it was where it stood: %b, kept its gravity: %b, the bed was free: %b, "
                + "it was still up: %b; the bed was ever marked: %b; "
                + "it was on guard at tick %d at a post by its owner's bed: %b; log: %s",
                moves, meddledAt, whereItStood, gravityKept, bedFree, awakeAfterwards, everMarked, tick, atAPost,
                log());
            return verdict(moves == 1 && whereItStood && gravityKept && bedFree && awakeAfterwards && !everMarked
                    && atAPost && !sleep.isAsleep(), detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            HandlerList.unregisterAll(this);
            return Outcome.fail("never went on guard; moves onto the bed asked for: " + moves + "; log: " + log());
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
            boolean noOtherPlace = !said.contains(TO_THE_POST) && !steering.isWalking();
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
     * gets up when the bed goes and, as the only other bed is its owner's, goes on guard, awake. Its owner gets up and
     * it leaves: the new bed is still marked. Written to fail on the code before, which stayed asleep on nothing and
     * gave the new bed back to the player on waking.
     */
    private static final class BedBrokenUnderIt extends Scene {
        private static final int ASLEEP_FOR = 5;
        private static final int NEW_BED_AFTER = 2;
        private Block emptyBed;
        private int firstAsleepAt = -1;
        private int brokenAt = -1;
        private boolean inTheBed;
        private boolean upWhenBroken;
        private boolean asleepAgain;

        @Override
        public String id() {
            return "sleep_bed_broken_under_it";
        }

        @Override
        public String claim() {
            return "When the bed it sleeps in is broken, the companion gets up and, with no other bed, goes on guard, "
                    + "and a new bed put there and marked by a player stays marked after the companion leaves";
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
            if (brokenAt < 0) {
                return null;
            }
            if (tick == brokenAt + 1) {
                upWhenBroken = !sleep.isAsleep() && timesWoken() == 1;
            }
            asleepAgain |= sleep.isAsleep();
            if (tick <= brokenAt + NEW_BED_AFTER || !said.contains(ON_GUARD)) {
                return null;
            }
            boolean markedOnGuard = isMarked(emptyBed);
            sleep.ownerInBed(false);
            sleep.leave(body, steering);
            boolean newBedStillMarked = isMarked(emptyBed);
            String detail = Checks.fmt("asleep at tick %d, the bed broken at tick %d under it: %b, "
                + "up on the next tick, \"woke up\" said once by then: %b; "
                + "a new bed marked by a player at tick %d; on guard at tick %d, asleep again at any time: %b, the new "
                + "bed marked then: %b, and after it left: %b; \"woke up\" said %d time(s) in all, 1 asked; log: %s",
                firstAsleepAt, brokenAt, inTheBed, upWhenBroken, brokenAt + NEW_BED_AFTER, tick, asleepAgain,
                markedOnGuard, newBedStillMarked, timesWoken(), log());
            return verdict(inTheBed && upWhenBroken && !asleepAgain && markedOnGuard && newBedStillMarked
                    && timesWoken() == 1, detail);
        }

        private int timesWoken() {
            return Collections.frequency(said, "woke up");
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail(Checks.fmt("asleep at tick %d, the bed broken at tick %d, up on the next tick: %b; "
                    + "never on guard after it; log: %s", firstAsleepAt, brokenAt, upWhenBroken, log()));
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
        private static final String UNLOADED = BodyPresence.UNLOADED_PREFIX;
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
