package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Cell;
import dev.hallonia.spike.core.Destination;
import dev.hallonia.spike.core.LastStanding;
import dev.hallonia.spike.core.ReachablePlace;
import dev.hallonia.spike.core.Route;
import dev.hallonia.spike.core.SearchBackoff;
import dev.hallonia.spike.core.Step;
import dev.hallonia.spike.core.Steps;
import dev.hallonia.spike.core.StraightAhead;
import dev.hallonia.spike.core.StuckSteps;
import dev.hallonia.spike.core.Terrain;
import dev.hallonia.spike.core.WayFinder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.bukkit.Location;
import org.bukkit.entity.Mannequin;

/**
 * Going round what it cannot cross, for one body that follows a leader. While the straight line works it has
 * nothing to say. Walking straight, before each stride it asks whether the step its middle takes next, into the
 * column the line to its leader enters, is one {@link Steps} allows ({@link StraightAhead}), the same question a
 * route's legs answer; if not, it searches at once. When it makes no headway it looks at the step ahead: one it can
 * jump, it jumps, as the plain steering always did. Anything else, it finds a way ({@link WayFinder}) to a cell
 * within the stop distance of its leader and no more than a block above or below them, and walks it cell to cell,
 * jumping only where the floor ahead rises more than a step; a cell is reached when its middle is near across and,
 * after a drop, once it is down there ({@link Step#isDownAt}). A leader beyond the search's reach is gone towards leg
 * by leg ({@link Route.Outcome#TOWARDS}), searching again at the end of each. With no way it stands, and looks again.
 *
 * <p>A search starts where a body can stand. It remembers the last cell its middle stood in ({@link LastStanding}).
 * When its middle is in a cell where it cannot stand, pressed into a fence's cell, say, it first walks back to the
 * middle of that cell, one leg and no search, and searches from there; with none remembered (it was just put
 * there), to the nearest standing place it can get to ({@link ReachablePlace#nearestItCanGetTo}). It says it has no
 * way only after that, and the log says where its search started and whether a body can stand there.
 *
 * <p>Hallonia's own rules: on a route it searches again when its leader has moved more than {@link #LEADER_MOVED}
 * blocks since the last search, and when it has not reached the next cell within {@link #RECHECK_TICKS} ticks.
 * While it has no way it searches again when the wait is up ({@link SearchBackoff}: 40 ticks, doubling after each
 * search in a row that finds nothing, up to 400, and back to 40 when its leader has moved more than
 * {@link #LEADER_MOVED} blocks or a search finds a way). A step it was stuck on is left out of its searches for
 * {@link StuckSteps#FORGET_AFTER_TICKS} ticks, so the next search goes another way if there is one. It says it
 * has no way when a search finds none, when {@link #MOST_STUCK_ROUTES} routes in a row each got it stuck, or when
 * it cannot get back to where it can stand; the log then names the step it was last stuck on. Walking back that
 * has not got there in {@link #RECHECK_TICKS} ticks is given up.
 *
 * @platform.paper stuck-clock: World#getGameTime times how long a step is left out. Tested headless.
 * @platform.neoforge stuck-clock: Level.getGameTime(). Not built.
 * @platform.paper stuck-world: World#getName names the world a step was stuck in, so that a body brought to another
 *     world by {@code /companion come} does not leave out the same cells there. Unit tested in core.
 * @platform.neoforge stuck-world: Level.dimension().location().toString(). Not built.
 * @platform.paper in-the-air: Entity#isOnGround tells a body in the air, half way up a jump or falling, from one
 *     standing where it cannot stand. Tested headless.
 * @platform.neoforge in-the-air: Entity.onGround(). Not built.
 */
final class WayRound {
    static final int RECHECK_TICKS = 40;
    static final double LEADER_MOVED = 2.0;
    /** Hallonia's own: this close to the middle of a cell, it is there and aims at the next. */
    private static final double AT_CELL = 0.5;
    /**
     * Hallonia's own: walking back to where it can stand, this close to the cell's middle its whole body is in the
     * cell: half a block less half the body's width.
     */
    private static final double IN_CELL = 0.2;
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
        /** Its middle where it cannot stand: walking back to a cell where it can, before it searches. */
        BACK,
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
    private final LastStanding lastStanding = new LastStanding();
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

    /**
     * Looked at every tick it follows, before it strides: where its middle is, and the cell it is in if a body can
     * stand there ({@link LastStanding}).
     */
    void noteWhereItStands() {
        Location at = body.getLocation();
        lastStanding.at(at.getX(), at.getZ());
        Cell middle = middleCell();
        if (new BlockTerrain(body.getWorld()).standingHeight(middle).isPresent()) {
            lastStanding.standsIn(middle);
        }
    }

    /** Its body was put somewhere, not walked there: where it last stood, and any route it had, are from before. */
    void put() {
        lastStanding.put();
        forget();
    }

    /**
     * The leader is close enough, or the steering was stopped: whatever route it had is done with, and so is the wait
     * between searches that found nothing. Following again is a new time of following, and its first wait the first.
     */
    void forget() {
        backoff.startOver();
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
            case BACK -> walkingBack(leader, stopDistance, blocked);
            case NO_WAY, BEHIND -> waiting(leader, stopDistance);
        };
    }

    /**
     * Straight at its leader while the step its middle takes next is one {@link Steps} allows; a search at once when
     * it is not. In the air with nowhere to land within a safe drop, it keeps on as it is.
     */
    private Stride straight(Location leader, double stopDistance, boolean blocked) {
        BlockTerrain terrain = new BlockTerrain(body.getWorld());
        Optional<Cell> here = standingCell(terrain);
        if (here.isEmpty()) {
            return isInTheAir() ? Stride.straight(leader, false) : search(terrain, leader, stopDistance);
        }
        Location at = body.getLocation();
        if (!StraightAhead.towards(at.getX(), at.getZ(), leader.getX(), leader.getZ()).isOpenFrom(terrain, here.get())) {
            return search(terrain, leader, stopDistance);
        }
        if (!blocked) {
            return Stride.straight(leader, false);
        }
        int[] towards = directionTowards(leader);
        Optional<Cell> ahead = Steps.next(terrain, here.get(), towards[0], towards[1]);
        if (ahead.isPresent() && Steps.isClimb(here.get(), ahead.get())) {
            return Stride.straight(leader, true);
        }
        return search(terrain, leader, stopDistance);
    }

    private Stride alongRoute(Location leader, double stopDistance, boolean blocked) {
        if (hasMoved(leader)) {
            return search(new BlockTerrain(body.getWorld()), leader, stopDistance);
        }
        Location here = body.getLocation();
        while (nextLeg < legs.size() && isAt(legs.get(nextLeg), here)) {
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

    /**
     * True once the body is at the end of a leg: within {@link #AT_CELL} of its cell's middle across, and, after a drop,
     * down at that cell ({@link Step#isDownAt}). Falling, it is carried across; were the next leg taken while it is
     * still high over a narrow step, it would be carried past the step and fall the next drop too, as one fall.
     */
    private boolean isAt(Leg leg, Location here) {
        return FollowSteering.horizontalDistance(here, middleOf(leg.cell())) < AT_CELL && leg.step().isDownAt(here.getY());
    }

    /** At the end of a way to its leader it walks straight again, asking each stride; at the end of a leg towards them it looks again. */
    private Stride endOfRoute(Location leader, double stopDistance) {
        if (towards) {
            stuckRoutes = 0;
            return search(new BlockTerrain(body.getWorld()), leader, stopDistance);
        }
        forget();
        return straight(leader, stopDistance, false);
    }

    /**
     * Stuck on a step: it is left out of the searches for a while, and a route that keeps doing this is given up,
     * once it stands where a body can stand.
     */
    private Stride searchAfterStuck(Step stuckOn, Location leader, double stopDistance) {
        stuckSteps.remember(body.getWorld().getName(), stuckOn, body.getWorld().getGameTime());
        lastStuck = stuckOn;
        BlockTerrain terrain = new BlockTerrain(body.getWorld());
        Optional<Cell> here = standingCell(terrain);
        if (++stuckRoutes >= MOST_STUCK_ROUTES && here.isPresent()) {
            return noWay(String.format(Locale.ROOT, "stuck on %d routes in a row", stuckRoutes), here.get(), true);
        }
        return search(terrain, leader, stopDistance);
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

    /**
     * A search from the cell it stands in. With its middle where it cannot stand, it walks back first; in the air
     * with nowhere to land within a safe drop, it waits to land.
     */
    private Stride search(Terrain terrain, Location leader, double stopDistance) {
        Optional<Cell> here = standingCell(terrain);
        if (here.isEmpty()) {
            return isInTheAir() ? Stride.stand() : walkBack(terrain);
        }
        searches++;
        Cell start = here.get();
        double radius = Math.max(stopDistance - AT_CELL, AT_CELL);
        Route route = WayFinder.find(terrain, start, Destination.near(leader.getX(), leader.getY(), leader.getZ(), radius, HEIGHT_SLACK),
                stuckSteps.leftOutAt(body.getWorld().getName(), body.getWorld().getGameTime()));
        searchedFor = leader.clone();
        ticksSinceSearch = 0;
        if (route.outcome() == Route.Outcome.TOWARDS && !route.getsNearer()) {
            backoff.foundNothing();
            return standBehind(Mode.BEHIND, String.format(Locale.ROOT, "no way nearer after looking at %d cells; %s", route.expanded(),
                    describeStart(start, true)));
        }
        if (!route.isFound() && !route.getsNearer()) {
            backoff.foundNothing();
            return noWay(String.format(Locale.ROOT, "%s after looking at %d cells", route.outcome().name().toLowerCase(Locale.ROOT).replace('_', ' '),
                    route.expanded()), start, true);
        }
        backoff.startOver();
        towards = !route.isFound();
        if (route.steps().isEmpty()) {
            mode = Mode.STRAIGHT;
            legs = List.of();
            return new Stride(middleOf(start), false);
        }
        mode = Mode.ON_ROUTE;
        legs = legsOf(terrain, start, route.steps());
        nextLeg = 0;
        ticksOnLeg = 0;
        return strideOnto(legs.get(0), body.getLocation(), false);
    }

    /**
     * Its middle is where it cannot stand: it walks back to the middle of the last cell it stood in, one leg and no
     * search; with none remembered, or that cell no longer one to stand in, to the nearest standing place it can get
     * to. With neither, it has no way.
     */
    private Stride walkBack(Terrain terrain) {
        Location at = body.getLocation();
        Optional<Cell> back = lastStanding.cell().filter(cell -> terrain.standingHeight(cell).isPresent())
                .or(() -> ReachablePlace.nearestItCanGetTo(terrain, Locations.position(at)));
        if (back.isEmpty()) {
            return noWay("nowhere it can stand within reach", middleCell(), false);
        }
        double rise = terrain.standingHeight(back.get()).getAsDouble() - at.getY();
        mode = Mode.BACK;
        legs = List.of(new Leg(new Step(middleCell(), back.get()), rise > Steps.STEP_HEIGHT));
        nextLeg = 0;
        ticksOnLeg = 0;
        return strideOnto(legs.get(0), at, false);
    }

    /** Walking back: once its middle stands in a cell, near enough its middle that its whole body is in it, it searches. */
    private Stride walkingBack(Location leader, double stopDistance, boolean blocked) {
        BlockTerrain terrain = new BlockTerrain(body.getWorld());
        Leg back = legs.get(0);
        Location at = body.getLocation();
        boolean stands = terrain.standingHeight(middleCell()).isPresent();
        if (stands && FollowSteering.horizontalDistance(at, middleOf(back.cell())) < IN_CELL) {
            return search(terrain, leader, stopDistance);
        }
        if (++ticksOnLeg > RECHECK_TICKS) {
            return stands ? search(terrain, leader, stopDistance)
                    : noWay(String.format(Locale.ROOT, "not back where it can stand after %d ticks", RECHECK_TICKS), middleCell(), false);
        }
        return strideOnto(back, at, blocked);
    }

    /** It stands with no way, and says so once ({@link NoWayNotice}); the log says where it started and whether it can stand there. */
    private Stride noWay(String why, Cell start, boolean startStands) {
        return standBehind(Mode.NO_WAY, why + "; " + describeStart(start, startStands));
    }

    private static String describeStart(Cell start, boolean stands) {
        return String.format(Locale.ROOT, "start %d %d %d, %s", start.x(), start.y(), start.z(), stands ? "a standing place" : "not a standing place");
    }

    /** It stands. The log's reason names the step it was last stuck on, if any, so the cause can be read. */
    private Stride standBehind(Mode standing, String why) {
        mode = standing;
        legs = List.of();
        ticksSinceSearch = 0;
        reason = lastStuck == null ? why : why + "; last stuck on the step from " + lastStuck.describe();
        return Stride.stand();
    }

    private static List<Leg> legsOf(Terrain terrain, Cell start, List<Cell> steps) {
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
     * The cell it stands in: the cell its middle is in, if a body can stand there. Otherwise the cell it lands in: in
     * the air, half way up a jump or falling, no more than a safe drop and a block below its middle; and on the ground
     * with its middle out over open air at the top of a drop, stepping off, no more than a safe drop below. Empty when
     * its middle is on the ground in a cell where its body has no room, as pressed into a fence's cell on the fence's
     * base (issue 10): a search from there can take no step. The game starts a mob's path from a cell under a corner
     * of its body ({@code WalkNodeEvaluator.getStart}); this walks back to where it stood instead.
     */
    private Optional<Cell> standingCell(Terrain terrain) {
        Cell middle = middleCell();
        if (terrain.standingHeight(middle).isPresent()) {
            return Optional.of(middle);
        }
        if (isInTheAir()) {
            return landingBelow(terrain, middle, Steps.SAFE_DROP + 1);
        }
        return terrain.hasRoom(middle) ? landingBelow(terrain, middle, Steps.SAFE_DROP) : Optional.empty();
    }

    /** The first cell under this one a body can stand in, no more than {@code deepest} cells down, with room on the way. */
    private static Optional<Cell> landingBelow(Terrain terrain, Cell over, int deepest) {
        for (int depth = 1; depth <= deepest; depth++) {
            Cell below = over.offset(0, -depth, 0);
            if (terrain.standingHeight(below).isPresent()) {
                return Optional.of(below);
            }
            if (!terrain.hasRoom(below)) {
                return Optional.empty();
            }
        }
        return Optional.empty();
    }

    private boolean isInTheAir() {
        return !body.isOnGround();
    }

    /** The cell its middle is in, at its feet. */
    private Cell middleCell() {
        Location at = body.getLocation();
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
