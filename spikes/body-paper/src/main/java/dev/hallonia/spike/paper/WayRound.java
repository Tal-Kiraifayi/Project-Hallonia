package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Cell;
import dev.hallonia.spike.core.Destination;
import dev.hallonia.spike.core.Route;
import dev.hallonia.spike.core.Steps;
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
 * where the floor ahead rises more than a step. With no way it stands, and looks again.
 *
 * <p>Hallonia's own rules, from the design of this change: it searches again when its leader has moved more
 * than {@link #LEADER_MOVED} blocks since the last search, when it has not reached the next cell within
 * {@link #RECHECK_TICKS} ticks, and, while it has no way, every {@link #RECHECK_TICKS} ticks. A route it keeps
 * getting stuck on is given up as no way ({@link #MOST_STUCK_SEARCHES}).
 */
final class WayRound {
    static final int RECHECK_TICKS = 40;
    static final double LEADER_MOVED = 2.0;
    /** Hallonia's own: this close to the middle of a cell, it is there and aims at the next. */
    private static final double AT_CELL = 0.5;
    /** Hallonia's own: this close to the middle of a higher cell it jumps for it; pressed against its face it is 0.8. */
    private static final double JUMP_FROM = 1.2;
    /** Hallonia's own: searches in a row that end stuck on the route, before it says it has no way. */
    private static final int MOST_STUCK_SEARCHES = 3;
    /** The destination is a block's height above or below the leader, at most, as the design asks. */
    private static final int HEIGHT_SLACK = 1;

    enum Mode {
        /** The plain steering: straight at the leader. */
        STRAIGHT,
        /** Walking a route, cell by cell. */
        ON_ROUTE,
        /** No way found: it stands and looks again. */
        NO_WAY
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

    /** One cell of a route, and whether the step onto it takes a jump. */
    private record Leg(Cell cell, boolean jump) {
    }

    private final Mannequin body;
    private Mode mode = Mode.STRAIGHT;
    private List<Leg> legs = List.of();
    private int nextLeg;
    private int ticksOnLeg;
    private int ticksSinceSearch;
    private int stuckSearches;
    private Location searchedFor;
    private String noWayReason = "";

    WayRound(Mannequin body) {
        this.body = body;
    }

    Mode mode() {
        return mode;
    }

    /** Why it has no way, for the log: what the last search came to. */
    String noWayReason() {
        return noWayReason;
    }

    /** The leader is close enough, or the steering was stopped: whatever route it had is done with. */
    void forget() {
        mode = Mode.STRAIGHT;
        legs = List.of();
        stuckSearches = 0;
        searchedFor = null;
    }

    /** One tick of walking towards a leader that is further than {@code stopDistance}. */
    Stride stride(Location leader, double stopDistance, boolean blocked) {
        return switch (mode) {
            case STRAIGHT -> straight(leader, stopDistance, blocked);
            case ON_ROUTE -> alongRoute(leader, stopDistance, blocked);
            case NO_WAY -> waiting(leader, stopDistance);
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
            stuckSearches = 0;
        }
        if (nextLeg == legs.size()) {
            forget();
            return Stride.straight(leader, false);
        }
        if (++ticksOnLeg > RECHECK_TICKS) {
            return searchAfterStuck(leader, stopDistance);
        }
        return strideOnto(legs.get(nextLeg), here, blocked);
    }

    private Stride searchAfterStuck(Location leader, double stopDistance) {
        if (++stuckSearches >= MOST_STUCK_SEARCHES) {
            return noWay(String.format(Locale.ROOT, "stuck on its route %d times", stuckSearches));
        }
        return search(new BlockTerrain(body.getWorld()), leader, stopDistance);
    }

    private Stride strideOnto(Leg leg, Location here, boolean blocked) {
        Location aim = middleOf(leg.cell());
        boolean jump = leg.jump() && (blocked || FollowSteering.horizontalDistance(here, aim) < JUMP_FROM);
        return new Stride(aim, jump);
    }

    private Stride waiting(Location leader, double stopDistance) {
        if (++ticksSinceSearch >= RECHECK_TICKS || hasMoved(leader)) {
            return search(new BlockTerrain(body.getWorld()), leader, stopDistance);
        }
        return Stride.stand();
    }

    private Stride search(BlockTerrain terrain, Location leader, double stopDistance) {
        Cell start = cellOf(terrain);
        double radius = Math.max(stopDistance - AT_CELL, AT_CELL);
        Route route = WayFinder.find(terrain, start, Destination.near(leader.getX(), leader.getY(), leader.getZ(), radius, HEIGHT_SLACK));
        searchedFor = leader.clone();
        ticksSinceSearch = 0;
        if (!route.isFound()) {
            return noWay(String.format(Locale.ROOT, "%s after looking at %d cells", route.outcome().name().toLowerCase(Locale.ROOT).replace('_', ' '),
                    route.expanded()));
        }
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

    private Stride noWay(String reason) {
        mode = Mode.NO_WAY;
        legs = List.of();
        ticksSinceSearch = 0;
        noWayReason = reason;
        return Stride.stand();
    }

    private static List<Leg> legsOf(BlockTerrain terrain, Cell start, List<Cell> steps) {
        List<Leg> legs = new ArrayList<>();
        Cell from = start;
        for (Cell step : steps) {
            legs.add(new Leg(step, Steps.needsJump(terrain, from, step)));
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
