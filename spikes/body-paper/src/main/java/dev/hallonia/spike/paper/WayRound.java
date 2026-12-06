package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Cell;
import dev.hallonia.spike.core.Destination;
import dev.hallonia.spike.core.Route;
import dev.hallonia.spike.core.SearchBackoff;
import dev.hallonia.spike.core.Step;
import dev.hallonia.spike.core.Steps;
import dev.hallonia.spike.core.StuckSteps;
import dev.hallonia.spike.core.WayFinder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.bukkit.Location;
import org.bukkit.entity.Mannequin;
import org.bukkit.util.BoundingBox;

/**
 * Going round what it cannot cross, for one body that follows a leader. While the straight line works it has
 * nothing to say. When the body makes no headway it looks at the step ahead: one it can jump, it jumps, as the
 * plain steering always did. Anything else, it finds a way ({@link WayFinder}) to a cell within the stop
 * distance of its leader and no more than a block above or below them, and walks it cell to cell, jumping only
 * where the floor ahead rises more than a step. A leader beyond the search's reach is gone towards leg by leg
 * ({@link Route.Outcome#TOWARDS}), searching again at the end of each. With no way it stands, and looks again.
 *
 * <p>Hallonia's own rules: on a route it searches again when its leader has moved more than {@link #LEADER_MOVED}
 * blocks since the last search, and when it has not reached the next cell within {@link #RECHECK_TICKS} ticks.
 * While it has no way it searches again when the wait is up ({@link SearchBackoff}: 40 ticks, doubling after each
 * search in a row that finds nothing, up to 400, and back to 40 when its leader has moved more than
 * {@link #LEADER_MOVED} blocks or a search finds a way). A step it was stuck on is left out of its searches for
 * {@link StuckSteps#FORGET_AFTER_TICKS} ticks, so the next search goes another way if there is one. It says it
 * has no way when a search finds none, or when {@link #MOST_STUCK_ROUTES} routes in a row each got it stuck; the
 * log then names the step it was last stuck on.
 *
 * @platform.paper stuck-clock: World#getGameTime times how long a step is left out. Tested headless.
 * @platform.neoforge stuck-clock: Level.getGameTime(). Not built.
 */
final class WayRound {
    static final int RECHECK_TICKS = 40;
    static final double LEADER_MOVED = 2.0;
    /** Hallonia's own: this close to the middle of a cell, it is there and aims at the next. */
    private static final double AT_CELL = 0.5;
    /** Hallonia's own: this close to the middle of a higher cell it jumps for it; pressed against its face it is 0.8. */
    private static final double JUMP_FROM = 1.2;
    /** Hallonia's own: routes in a row that each got it stuck, before it says it has no way. */
    static final int MOST_STUCK_ROUTES = 5;
    /** The destination is a block's height above or below the leader, at most, as the design asks. */
    private static final int HEIGHT_SLACK = 1;

    enum Mode {
        /** The plain steering: straight at the leader. */
        STRAIGHT,
        /** Walking a route, cell by cell. */
        ON_ROUTE,
        /** No way found: it stands and looks again. */
        NO_WAY,
        /** It cannot get nearer a leader beyond its reach, or out of every reach: it stands and looks again. */
        BEHIND
    }

    /** What the body does this tick: walk towards a point, jumping or not, or stand where it is. */
    record Stride(Location aim, boolean jump) {
        /** The plain steering's stride: straight at the leader, jumping whenever it makes no headway. */
        static Stride straight(Location leader, boolean blocked) {
            return new Stride(leader, blocked);
        }

        static Stride stand() {
            return new Stride(null, false);
        }

        boolean stands() {
            return aim == null;
        }
    }

    /** One step of a route, onto its next cell, and whether it takes a jump. */
    private record Leg(Step step, boolean jump) {
        Cell cell() {
            return step.to();
        }
    }

    private final Mannequin body;
    private final StuckSteps stuckSteps = new StuckSteps();
    private final SearchBackoff backoff = new SearchBackoff();
    private Mode mode = Mode.STRAIGHT;
    private List<Leg> legs = List.of();
    private int nextLeg;
    private int ticksOnLeg;
    private int ticksSinceSearch;
    private int stuckRoutes;
    private int searches;
    private Step lastStuck;
    private Location searchedFor;
    private String reason = "";
    /** True while the route it walks is a leg towards a leader beyond its reach, not the way to them. */
    private boolean towards;
    /** True while it is behind because its leader is out of every reach, not because a search found no way nearer. */
    private boolean outOfReach;

    WayRound(Mannequin body) {
        this.body = body;
    }

    Mode mode() {
        return mode;
    }

    /** How many searches it has made, for the checks: one costs up to 2,000 cells. */
    int searches() {
        return searches;
    }

    /** Why it has no way, or cannot keep up, for the log: what the last search came to, or where its leader is. */
    String reason() {
        return reason;
    }

    /** The leader is close enough, or the steering was stopped: whatever route it had is done with. */
    void forget() {
        mode = Mode.STRAIGHT;
        legs = List.of();
        stuckRoutes = 0;
        lastStuck = null;
        searchedFor = null;
        outOfReach = false;
    }

    /** Its leader is out of every reach (another world, or further than it can be kept moving): it stands. */
    void leftBehind(String why) {
        mode = Mode.BEHIND;
        legs = List.of();
        outOfReach = true;
        reason = why;
    }

    /** One tick of walking towards a leader that is further than {@code stopDistance}, and within reach. */
    Stride stride(Location leader, double stopDistance, boolean blocked) {
        if (outOfReach) {
            forget();
        }
        return switch (mode) {
            case STRAIGHT -> straight(leader, stopDistance, blocked);
            case ON_ROUTE -> alongRoute(leader, stopDistance, blocked);
            case NO_WAY, BEHIND -> waiting(leader, stopDistance);
        };
    }

    private Stride straight(Location leader, double stopDistance, boolean blocked) {
        if (!blocked) {
            return Stride.straight(leader, false);
        }
        BlockTerrain terrain = new BlockTerrain(body.getWorld());
        Cell here = cellOf(terrain);
        int[] towards = directionTowards(leader);
        Optional<Cell> ahead = Steps.next(terrain, here, towards[0], towards[1]);
        if (ahead.isPresent() && Steps.isClimb(here, ahead.get())) {
            return Stride.straight(leader, true);
        }
        return search(terrain, leader, stopDistance);
    }

    private Stride alongRoute(Location leader, double stopDistance, boolean blocked) {
        if (hasMoved(leader)) {
            return search(new BlockTerrain(body.getWorld()), leader, stopDistance);
        }
        Location here = body.getLocation();
        while (nextLeg < legs.size() && FollowSteering.horizontalDistance(here, middleOf(legs.get(nextLeg).cell())) < AT_CELL) {
            nextLeg++;
            ticksOnLeg = 0;
        }
        if (nextLeg == legs.size()) {
            return endOfRoute(leader, stopDistance);
        }
        if (++ticksOnLeg > RECHECK_TICKS) {
            return searchAfterStuck(legs.get(nextLeg).step(), leader, stopDistance);
        }
        return strideOnto(legs.get(nextLeg), here, blocked);
    }

    /** At the end of a way to its leader it walks straight again; at the end of a leg towards them it looks again. */
    private Stride endOfRoute(Location leader, double stopDistance) {
        if (towards) {
            stuckRoutes = 0;
            return search(new BlockTerrain(body.getWorld()), leader, stopDistance);
        }
        forget();
        return Stride.straight(leader, false);
    }

    /** Stuck on a step: it is left out of the searches for a while, and a route that keeps doing this is given up. */
    private Stride searchAfterStuck(Step stuckOn, Location leader, double stopDistance) {
        stuckSteps.remember(stuckOn, body.getWorld().getGameTime());
        lastStuck = stuckOn;
        if (++stuckRoutes >= MOST_STUCK_ROUTES) {
            return noWay(String.format(Locale.ROOT, "stuck on %d routes in a row", stuckRoutes));
        }
        return search(new BlockTerrain(body.getWorld()), leader, stopDistance);
    }

    private Stride strideOnto(Leg leg, Location here, boolean blocked) {
        Location aim = middleOf(leg.cell());
        boolean jump = leg.jump() && (blocked || FollowSteering.horizontalDistance(here, aim) < JUMP_FROM);
        return new Stride(aim, jump);
    }

    /**
     * Standing with no way, it looks again when the wait since its last search is up ({@link SearchBackoff}): the
     * wait doubles after each search in a row that found nothing, and starts over when its leader has moved.
     */
    private Stride waiting(Location leader, double stopDistance) {
        if (hasMoved(leader)) {
            backoff.startOver();
        }
        if (++ticksSinceSearch >= backoff.waitTicks()) {
            return search(new BlockTerrain(body.getWorld()), leader, stopDistance);
        }
        return Stride.stand();
    }

    private Stride search(BlockTerrain terrain, Location leader, double stopDistance) {
        searches++;
        Cell start = cellOf(terrain);
        double radius = Math.max(stopDistance - AT_CELL, AT_CELL);
        Route route = WayFinder.find(terrain, start, Destination.near(leader.getX(), leader.getY(), leader.getZ(), radius, HEIGHT_SLACK),
                stuckSteps.leftOutAt(body.getWorld().getGameTime()));
        searchedFor = leader.clone();
        ticksSinceSearch = 0;
        if (route.outcome() == Route.Outcome.TOWARDS && !route.getsNearer()) {
            backoff.foundNothing();
            return standBehind(Mode.BEHIND, String.format(Locale.ROOT, "no way nearer after looking at %d cells", route.expanded()));
        }
        if (!route.isFound() && !route.getsNearer()) {
            backoff.foundNothing();
            return standBehind(Mode.NO_WAY, String.format(Locale.ROOT, "%s after looking at %d cells",
                    route.outcome().name().toLowerCase(Locale.ROOT).replace('_', ' '), route.expanded()));
        }
        backoff.startOver();
        towards = !route.isFound();
        if (route.steps().isEmpty()) {
            mode = Mode.STRAIGHT;
            legs = List.of();
            return Stride.straight(leader, false);
        }
        mode = Mode.ON_ROUTE;
        legs = legsOf(terrain, start, route.steps());
        nextLeg = 0;
        ticksOnLeg = 0;
        return strideOnto(legs.get(0), body.getLocation(), false);
    }

    /** Stuck on routes or with no way found: it stands, and says so once ({@link NoWayNotice}). */
    private Stride noWay(String why) {
        return standBehind(Mode.NO_WAY, why);
    }

    /** It stands. The log's reason names the step it was last stuck on, if any, so the cause can be read. */
    private Stride standBehind(Mode standing, String why) {
        mode = standing;
        legs = List.of();
        ticksSinceSearch = 0;
        reason = lastStuck == null ? why : why + "; last stuck on the step from " + lastStuck.describe();
        return Stride.stand();
    }

    private static List<Leg> legsOf(BlockTerrain terrain, Cell start, List<Cell> steps) {
        List<Leg> legs = new ArrayList<>();
        Cell from = start;
        for (Cell step : steps) {
            legs.add(new Leg(new Step(from, step), Steps.needsJump(terrain, from, step)));
            from = step;
        }
        return legs;
    }

    private boolean hasMoved(Location leader) {
        return searchedFor == null || searchedFor.getWorld() != leader.getWorld() || searchedFor.distance(leader) > LEADER_MOVED;
    }

    /**
     * The cell it stands in. Its middle can be over a block it cannot stand in while its body is beside it,
     * pressed against a fence post, so the cells under the corners of its body are tried next, as the game
     * does for a mob ({@code WalkNodeEvaluator.getStart}); and half way up a jump, the cell it took off from.
     */
    private Cell cellOf(BlockTerrain terrain) {
        Location at = body.getLocation();
        BoundingBox box = body.getBoundingBox();
        double[][] spots = {{at.getX(), at.getZ()}, {box.getMinX(), box.getMinZ()}, {box.getMinX(), box.getMaxZ()},
                {box.getMaxX(), box.getMinZ()}, {box.getMaxX(), box.getMaxZ()}};
        for (double[] spot : spots) {
            Cell cell = new Cell((int) Math.floor(spot[0]), at.getBlockY(), (int) Math.floor(spot[1]));
            for (Cell candidate : List.of(cell, cell.below())) {
                if (terrain.standingHeight(candidate).isPresent()) {
                    return candidate;
                }
            }
        }
        return new Cell(at.getBlockX(), at.getBlockY(), at.getBlockZ());
    }

    /** The nearest of the eight directions across, from the body towards the leader, as (dx, dz). */
    private int[] directionTowards(Location leader) {
        Location here = body.getLocation();
        double angle = Math.atan2(leader.getZ() - here.getZ(), leader.getX() - here.getX());
        double eighth = Math.round(angle / (Math.PI / 4.0)) * (Math.PI / 4.0);
        return new int[] {(int) Math.round(Math.cos(eighth)), (int) Math.round(Math.sin(eighth))};
    }

    private Location middleOf(Cell cell) {
        return new Location(body.getWorld(), cell.middleX(), cell.y(), cell.middleZ());
    }
}
