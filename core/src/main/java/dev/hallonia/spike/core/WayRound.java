package dev.hallonia.spike.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.function.Function;
import java.util.function.LongSupplier;

/**
 * Going round what it cannot cross, for one body that follows a leader. While the straight line works it has
 * nothing to say. Walking straight, before each stride it asks whether the step its middle takes next, into the
 * column the line to its leader enters, is one {@link Steps} allows ({@link StraightAhead}), the same question a
 * route's legs answer; if not, it searches at once. When it makes no headway it looks at the step ahead: one it can
 * jump, it jumps, as the plain steering always did. With no such step, unless it is falling, it
 * finds a way ({@link WayFinder}) to a cell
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
 * @platform.paper stuck-clock: World#getGameTime times how long a step is left out. Not tested headless: no server
 *     check was found that leaves a step out and waits for the time to pass. Unit tested in core, with a clock the
 *     test sets.
 * @platform.neoforge stuck-clock: Level#getGameTime, by the mod's MannequinBody. Not tested headless.
 * @platform.paper stuck-world: World#getName names the world a step was stuck in, so that a body brought to another
 *     world by {@code /companion come} does not leave out the same cells there. Unit tested in core.
 * @platform.neoforge stuck-world: The dimension's key, as the mod's Levels.nameOf writes it. Not tested headless.
 * @platform.paper in-the-air: Entity#isOnGround tells a body in the air, half way up a jump or falling, from one
 *     standing where it cannot stand. The server checks that jump and drop probably pass through it; none was found
 *     for a body in the air with nowhere to land. Unit tested in core, with a fake body.
 * @platform.neoforge in-the-air: Entity.onGround(), answered by the mod's MannequinBody. Run headless
 *     by follow_jumps_a_step, which jumps through it; no check asks for it alone.
 */
public final class WayRound {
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

    public enum Mode {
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
    public record Stride(Position aim, boolean jump) {
        /** The plain steering's stride: straight at the leader, jumping whenever it makes no headway. */
        public static Stride straight(Position leader, boolean blocked) {
            return new Stride(leader, blocked);
        }

        static Stride stand() {
            return new Stride(null, false);
        }

        public boolean stands() {
            return aim == null;
        }
    }

    /** One step of a route, onto its next cell, and whether it takes a jump. */
    private record Leg(Step step, boolean jump) {
        Cell cell() {
            return step.to();
        }
    }

    private final WalkingBody body;
    private final Ground ground;
    private final LongSupplier gameTime;
    private final WayTurns turns;
    /** Empty for a body that opens no doors ({@link #opensDoors}). */
    private Optional<DoorsOnTheWay> doors = Optional.empty();
    private LongSupplier serverTick = () -> 0L;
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
    private Position searchedFor;
    private String reason = "";
    /** How high its feet were at its last look ({@link #noteWhereItStands}); no number before the first. */
    private double feetAtLastLook = Double.NaN;
    /** True if its feet were lower at its last look than at the look before. */
    private boolean cameDown;
    /** True while the route it walks is a leg towards a leader beyond its reach, not the way to them. */
    private boolean towards;
    /** True while it is behind because its leader is out of every reach, not because a search found no way nearer. */
    private boolean outOfReach;
    /** True if its last search found no way with every step open to it, none left out as one it was stuck on. */
    private boolean foundNoneAtAll;
    /** True if its last stride wanted a search and it was not its turn ({@link WayTurns}). */
    private boolean waitingForATurn;
    /** True if its last stride stood at a shut door that can't be asked about now ({@link DoorsOnTheWay.Passage}). */
    private boolean waitingAtADoor;
    /** True if its last search found no way and came as far as a door that its owner may not open. */
    private boolean keptOutByADoor;
    /** Walking straight, the cell it enters next; empty while that is its own, and on any other walk. */
    private Optional<Cell> enteringNext = Optional.empty();

    /** Where it is on its way, for {@link OpenedDoors}: the two cells of its step, and its route's after them. */
    public record Heading(Cell from, Optional<Cell> to, List<Cell> ahead) {
    }

    /** {@code gameTime} is the game's time, in ticks, of the world the body is in. Searches are not limited. */
    public WayRound(WalkingBody body, Ground ground, LongSupplier gameTime) {
        this(body, ground, gameTime, WayTurns.unlimited());
    }

    /** As above, and a search starts only on this body's turn among those of the server ({@link WayTurns}). */
    public WayRound(WalkingBody body, Ground ground, LongSupplier gameTime, WayTurns turns) {
        this.body = body;
        this.ground = ground;
        this.gameTime = gameTime;
        this.turns = turns;
    }

    /**
     * From now on it opens the doors and gates on its way: it searches as if they stood open, and walks straight as
     * they stand. Until it is told so a shut door is a wall. {@code serverTickNow} is one count of ticks for all
     * worlds, for how long a refusal is remembered.
     */
    public void opensDoors(DoorsOnTheWay onItsWay, LongSupplier serverTickNow) {
        doors = Optional.of(onItsWay);
        serverTick = serverTickNow;
    }

    /**
     * True while its last stride wanted a search and it was not its turn: it stood, or walked on its route, as it does
     * between two searches. That is no failed search, uses up no limit of tries or time, and is no mode of its own:
     * {@link #mode()} stays what it was, so nothing reads it as "no way" or "behind".
     */
    public boolean isWaitingForATurn() {
        return waitingForATurn;
    }

    public Mode mode() {
        return mode;
    }

    /** True while it stands on its route at a shut door that can't be asked about now. It counts as no failed walk. */
    public boolean isWaitingAtADoor() {
        return waitingAtADoor;
    }

    /**
     * True while it has no way, or none nearer a leader beyond its search, and that search came as far as a door its
     * owner may not open.
     */
    public boolean isKeptOutByADoor() {
        return (mode == Mode.NO_WAY || mode == Mode.BEHIND) && keptOutByADoor;
    }

    /** Its owner's word: every door may be asked about again, and if one was refused it looks for a way at once. */
    public void askDoorsAgain() {
        if (doors.map(DoorsOnTheWay::forgetRefusals).orElse(false)) {
            forget();
        }
    }

    /**
     * On a route the step it is on; walking straight its own cell and the next; else only its own. So too while it
     * waits at a shut door, which may last: it holds no other door open meanwhile.
     */
    public Heading heading() {
        if (waitingAtADoor || mode != Mode.ON_ROUTE || nextLeg >= legs.size()) {
            return new Heading(middleCell(), enteringNext, List.of());
        }
        Step step = legs.get(nextLeg).step();
        return new Heading(step.from(), Optional.of(step.to()),
                legs.subList(nextLeg + 1, legs.size()).stream().map(Leg::cell).toList());
    }

    /**
     * True while it stands because there is no way, as far as a search looks: one found none, or none nearer, and had
     * no step left out. False when it was stuck, could not get back to where it can stand, or found none only without
     * the steps it was stuck on ({@link StuckSteps}): what was in the way then may go.
     */
    public boolean hasNoWayAtAll() {
        return (mode == Mode.NO_WAY || mode == Mode.BEHIND) && foundNoneAtAll;
    }

    /** How many searches it has made, for the checks: one costs up to 2,000 cells. */
    public int searches() {
        return searches;
    }

    /** Why it has no way, or cannot keep up, for the log: what the last search came to, or where its leader is. */
    public String reason() {
        return reason;
    }

    /**
     * Looked at every tick it follows, before it strides: where its middle is, and the cell it is in if a body can
     * stand there ({@link LastStanding}); and whether it came down since the last look.
     */
    public void noteWhereItStands() {
        Position at = at();
        lastStanding.at(at.x(), at.z());
        cameDown = at.y() < feetAtLastLook;
        feetAtLastLook = at.y();
        Cell middle = at.cell();
        if (terrain().filter(terrain -> terrain.standingHeight(middle).isPresent()).isPresent()) {
            lastStanding.standsIn(middle);
        }
    }

    /** Its body was put somewhere, not walked there: where it last stood, and any route it had, are from before. */
    public void put() {
        lastStanding.put();
        feetAtLastLook = Double.NaN;
        forget();
    }

    /**
     * The leader is close enough, or the steering was stopped: whatever route it had is done with, and so is the wait
     * between searches that found nothing. Following again is a new time of following, and its first wait the first.
     */
    public void forget() {
        backoff.startOver();
        mode = Mode.STRAIGHT;
        legs = List.of();
        stuckRoutes = 0;
        lastStuck = null;
        searchedFor = null;
        outOfReach = false;
        standsAtNoDoor();
        waitingForATurn = false;
        turns.leave(this);
    }

    /** Off its route, or stopped: the step a door was opened for is forgotten; what was refused is not. */
    private void standsAtNoDoor() {
        doors.ifPresent(DoorsOnTheWay::notOnRoute);
        waitingAtADoor = false;
        keptOutByADoor = false;
        enteringNext = Optional.empty();
    }

    /** Its leader is out of every reach (another world, or further than it can be kept moving): it stands. */
    public void leftBehind(String why) {
        mode = Mode.BEHIND;
        legs = List.of();
        outOfReach = true;
        foundNoneAtAll = false;
        standsAtNoDoor();
        waitingForATurn = false;
        turns.leave(this);
        reason = why;
    }

    /** One tick of walking towards a leader that is further than {@code stopDistance}, and within reach. */
    public Stride stride(Position leader, double stopDistance, boolean blocked) {
        if (outOfReach) {
            forget();
        }
        waitingForATurn = false;
        waitingAtADoor = false;
        enteringNext = Optional.empty();
        if (mode != Mode.ON_ROUTE) {
            doors.ifPresent(DoorsOnTheWay::notOnRoute);
        }
        return switch (mode) {
            case STRAIGHT -> onTerrain(terrain -> straight(terrain, leader, stopDistance, blocked));
            case ON_ROUTE -> alongRoute(leader, stopDistance, blocked);
            case BACK -> onSearchTerrain(terrain -> walkingBack(terrain, leader, stopDistance, blocked));
            case NO_WAY, BEHIND -> waiting(leader, stopDistance);
        };
    }

    /**
     * Straight at its leader while the step its middle takes next is one {@link Steps} allows; a search at once when
     * it is not. In the air with nowhere to land within a safe drop, it keeps on as it is. Falling into a lower cell,
     * it aims at that cell's middle until it is down there, as on a route ({@link #isFallingInto}). Where it aims
     * is apart from whether it searches: with no headway and no climb ahead it searches, unless it is falling
     * ({@link #isFalling}): aiming back at a step it is over stops it for a tick, and nothing is in its way. It then
     * walks on at the leader, and is judged again when it is down.
     */
    private Stride straight(Terrain terrain, Position leader, double stopDistance, boolean blocked) {
        Optional<Cell> here = standingCell(terrain);
        if (here.isEmpty()) {
            return isInTheAir() ? Stride.straight(leader, false) : searchAgain(leader, stopDistance);
        }
        Position at = at();
        if (isFallingInto(terrain, here.get(), at.y())) {
            return Stride.straight(middleOf(here.get()), false);
        }
        StraightAhead next = StraightAhead.towards(at.x(), at.z(), leader.x(), leader.z());
        if (!next.isOpenFrom(terrain, here.get())) {
            return searchAgain(leader, stopDistance);
        }
        enteringNext = Optional.of(here.get().offset(next.dx(), 0, next.dz()))
                .filter(cell -> !cell.equals(here.get()));
        if (!blocked) {
            return Stride.straight(leader, false);
        }
        int[] towards = directionTowards(leader);
        Optional<Cell> ahead = Steps.next(terrain, here.get(), towards[0], towards[1]);
        if (ahead.isPresent() && Steps.isClimb(here.get(), ahead.get())) {
            return Stride.straight(leader, true);
        }
        if (isFalling(terrain)) {
            return Stride.straight(leader, false);
        }
        return searchAgain(leader, stopDistance);
    }

    /**
     * True while it falls: off the ground, the cell its feet are in not water ({@link Terrain#isWater}), and lower than
     * a tick ago; the way down of a jump too. Not told by the cell it last stood in: less than a block above the floor
     * it falls to, that is already the cell it lands in. A height from before a gap between looks misleads it for one
     * tick; sinking where the terrain names no water, in kelp or a bubble column, is a fall on every tick down.
     */
    private boolean isFalling(Terrain terrain) {
        Cell middle = middleCell();
        return isInTheAir() && cameDown && !terrain.isWater(middle.x(), middle.y(), middle.z());
    }

    /**
     * True while it falls from the cell it last stood in into this lower one, and is not down there yet
     * ({@link Step#isDownAt}). It falls once its feet are below the floor it last stood on: in a jump they are above
     * it, also when it drifts sideways over a lower cell.
     */
    private boolean isFallingInto(Terrain terrain, Cell landing, double feet) {
        if (!isInTheAir() || lastStanding.cell().isEmpty()) {
            return false;
        }
        Cell from = lastStanding.cell().get();
        OptionalDouble floor = terrain.standingHeight(from);
        return floor.isPresent() && feet < floor.getAsDouble() && !new Step(from, landing).isDownAt(feet);
    }

    private Stride alongRoute(Position leader, double stopDistance, boolean blocked) {
        if (hasMoved(leader)) {
            Optional<Stride> looked = searchInTurn(leader, stopDistance);
            if (looked.isPresent()) {
                return looked.get();
            }
        }
        Position here = at();
        while (nextLeg < legs.size() && isAt(legs.get(nextLeg), here)) {
            nextLeg++;
            ticksOnLeg = 0;
        }
        if (nextLeg == legs.size()) {
            return endOfRoute(leader, stopDistance);
        }
        switch (doorsOn(legs.get(nextLeg).step())) {
            case REFUSED -> {
                // Until its turn comes it stands here, still on this route: the door is refused on the next tick too.
                return searchAgain(leader, stopDistance);
            }
            case WAIT -> {
                waitingAtADoor = true;
                return Stride.stand();
            }
            case CLEAR -> { }
        }
        if (++ticksOnLeg > RECHECK_TICKS) {
            Optional<Stride> looked = searchAfterStuck(legs.get(nextLeg).step(), leader, stopDistance);
            if (looked.isPresent()) {
                return looked.get();
            }
        }
        return strideOnto(legs.get(nextLeg), here, blocked);
    }

    /** Opens what is shut on this step, if it may. */
    private DoorsOnTheWay.Passage doorsOn(Step step) {
        return doors.map(way -> way.onRoute(at().world(), step, serverTick.getAsLong()))
                .orElse(DoorsOnTheWay.Passage.CLEAR);
    }

    /**
     * True once the body is at the end of a leg: within {@link #AT_CELL} of its cell's middle across, and, after a drop,
     * down at that cell ({@link Step#isDownAt}). Falling, it is carried across; were the next leg taken while it is
     * still high over a narrow step, it would be carried past the step and fall the next drop too, as one fall.
     */
    private boolean isAt(Leg leg, Position here) {
        return across(here, middleOf(leg.cell())) < AT_CELL && leg.step().isDownAt(here.y());
    }

    /**
     * At the end of a way to its leader it walks straight again, asking each stride; at the end of a leg towards them
     * it looks again.
     */
    private Stride endOfRoute(Position leader, double stopDistance) {
        if (towards) {
            stuckRoutes = 0;
            return searchAgain(leader, stopDistance);
        }
        forget();
        return onTerrain(terrain -> straight(terrain, leader, stopDistance, false));
    }

    /**
     * Stuck on a step: it is left out of the searches for a while, and a route that keeps doing this is given up,
     * once it stands where a body can stand.
     */
    private Optional<Stride> searchAfterStuck(Step stuckOn, Position leader, double stopDistance) {
        Optional<Terrain> terrain = searchTerrain();
        if (terrain.isEmpty()) {
            // As before the turns: a step it was stuck on is noted, and nothing else happens without a terrain.
            stuckSteps.remember(at().world(), stuckOn, gameTime.getAsLong());
            lastStuck = stuckOn;
            return Optional.of(Stride.stand());
        }
        Optional<Cell> here = standingCell(terrain.get());
        boolean givesUp = here.isPresent() && stuckRoutes + 1 >= MOST_STUCK_ROUTES;
        // Asked before anything is noted or counted: a stuck route is charged once, when its turn comes.
        if (here.isPresent() && !givesUp && !turns.take(this)) {
            waitingForATurn = true;
            return Optional.empty();
        }
        stuckSteps.remember(at().world(), stuckOn, gameTime.getAsLong());
        lastStuck = stuckOn;
        stuckRoutes++;
        if (givesUp) {
            return Optional.of(noWay(String.format(Locale.ROOT, "stuck on %d routes in a row", stuckRoutes),
                    here.get(), true));
        }
        return Optional.of(here.isPresent() ? searchFrom(terrain.get(), here.get(), leader, stopDistance)
                : search(terrain.get(), leader, stopDistance));
    }

    private Stride strideOnto(Leg leg, Position here, boolean blocked) {
        Position aim = middleOf(leg.cell());
        boolean jump = leg.jump() && (blocked || across(here, aim) < JUMP_FROM);
        return new Stride(aim, jump);
    }

    /**
     * Standing with no way, it looks again when the wait since its last search is up ({@link SearchBackoff}): the
     * wait doubles after each search in a row that found nothing, and starts over when its leader has moved.
     */
    private Stride waiting(Position leader, double stopDistance) {
        if (hasMoved(leader)) {
            backoff.startOver();
        }
        if (++ticksSinceSearch >= backoff.waitTicks()) {
            return searchAgain(leader, stopDistance);
        }
        return Stride.stand();
    }

    /**
     * A search from the cell it stands in. With its middle where it cannot stand, it walks back first; in the air
     * with nowhere to land within a safe drop, it waits to land.
     */
    private Stride search(Terrain terrain, Position leader, double stopDistance) {
        Optional<Cell> here = standingCell(terrain);
        if (here.isEmpty()) {
            foundNoneAtAll = false;
            return isInTheAir() ? Stride.stand() : walkBack(terrain);
        }
        if (!turns.take(this)) {
            waitingForATurn = true;
            return Stride.stand();
        }
        return searchFrom(terrain, here.get(), leader, stopDistance);
    }

    /**
     * A search now, or empty when one would start and it is not this body's turn ({@link WayTurns}): the caller then
     * does what it does between two searches.
     */
    private Optional<Stride> searchInTurn(Position leader, double stopDistance) {
        Optional<Terrain> terrain = searchTerrain();
        if (terrain.isEmpty()) {
            return Optional.of(Stride.stand());
        }
        Optional<Cell> here = standingCell(terrain.get());
        if (here.isPresent() && !turns.take(this)) {
            waitingForATurn = true;
            return Optional.empty();
        }
        return Optional.of(here.isPresent() ? searchFrom(terrain.get(), here.get(), leader, stopDistance)
                : search(terrain.get(), leader, stopDistance));
    }

    /** The search itself, from the cell it stands in, its turn taken. */
    private Stride searchFrom(Terrain terrain, Cell start, Position leader, double stopDistance) {
        foundNoneAtAll = false;
        keptOutByADoor = false;
        searches++;
        double radius = Math.max(stopDistance - AT_CELL, AT_CELL);
        Set<Step> leftOut = stuckSteps.leftOutAt(at().world(), gameTime.getAsLong());
        Destination nearLeader = Destination.near(leader.x(), leader.y(), leader.z(), radius, HEIGHT_SLACK);
        // With a door refused, whether that kept it out is read from all the cells it could get to.
        Route route = refusedDoors().isEmpty() ? WayFinder.findUnlessShutIn(terrain, start, nearLeader, leftOut)
                : WayFinder.find(terrain, start, nearLeader, leftOut);
        searchedFor = leader;
        ticksSinceSearch = 0;
        if (route.outcome() == Route.Outcome.TOWARDS && !route.getsNearer()) {
            backoff.foundNothing();
            foundNoneAtAll = leftOut.isEmpty() && refusedDoors().isEmpty();
            keptOutByADoor = cameToAForbiddenDoor(route);
            return standBehind(Mode.BEHIND, String.format(Locale.ROOT, "no way nearer after looking at %d cells%s; %s",
                    route.expanded(), atTheDoor(), describeStart(start, true)));
        }
        if (!route.isFound() && !route.getsNearer()) {
            backoff.foundNothing();
            foundNoneAtAll = leftOut.isEmpty() && refusedDoors().isEmpty();
            keptOutByADoor = cameToAForbiddenDoor(route);
            return noWay(String.format(Locale.ROOT, "%s after looking at %d cells%s",
                    route.outcome().name().toLowerCase(Locale.ROOT).replace('_', ' '), route.expanded(),
                    atTheDoor()), start, true);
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
        Step first = legs.get(0).step();
        // A shut door is met on the next tick; until then it does not press against it.
        return doors.filter(way -> way.isShutOn(at().world(), first)).isPresent() ? Stride.stand()
                : strideOnto(legs.get(0), at(), false);
    }

    private boolean cameToAForbiddenDoor(Route route) {
        return doors.filter(way -> way.isForbiddenBeside(route.lookedAt(), at().world(), serverTick.getAsLong()))
                .isPresent();
    }

    private String atTheDoor() {
        return keptOutByADoor ? ", as far as a door its owner may not open" : "";
    }

    /**
     * Its middle is where it cannot stand: it walks back to the middle of the last cell it stood in, one leg and no
     * search; with none remembered, or that cell no longer one to stand in, to the nearest standing place it can get
     * to. With neither, it has no way.
     */
    private Stride walkBack(Terrain terrain) {
        Position at = at();
        Optional<Cell> back = lastStanding.cell().filter(cell -> terrain.standingHeight(cell).isPresent())
                .or(() -> ReachablePlace.nearestItCanGetTo(terrain, at));
        if (back.isEmpty()) {
            return noWay("nowhere it can stand within reach", middleCell(), false);
        }
        double rise = terrain.standingHeight(back.get()).getAsDouble() - at.y();
        mode = Mode.BACK;
        legs = List.of(new Leg(new Step(middleCell(), back.get()), rise > Steps.STEP_HEIGHT));
        nextLeg = 0;
        ticksOnLeg = 0;
        return strideOnto(legs.get(0), at, false);
    }

    /** Walking back: once its middle stands in a cell, near enough its middle that its whole body is in it, it searches. */
    private Stride walkingBack(Terrain terrain, Position leader, double stopDistance, boolean blocked) {
        Leg back = legs.get(0);
        Position at = at();
        boolean stands = terrain.standingHeight(middleCell()).isPresent();
        if (stands && across(at, middleOf(back.cell())) < IN_CELL) {
            return search(terrain, leader, stopDistance);
        }
        if (++ticksOnLeg > RECHECK_TICKS) {
            // Refused while walking back, it asks again on the next tick: the count stays over the limit.
            return stands ? search(terrain, leader, stopDistance)
                    : noWay(String.format(Locale.ROOT, "not back where it can stand after %d ticks", RECHECK_TICKS),
                            middleCell(), false);
        }
        return strideOnto(back, at, blocked);
    }

    /**
     * It stands with no way. The log says where the search started and whether a body can stand there (the plugin
     * says it once, in {@link NoWayNotice}).
     */
    private Stride noWay(String why, Cell start, boolean startStands) {
        return standBehind(Mode.NO_WAY, why + "; " + describeStart(start, startStands));
    }

    private static String describeStart(Cell start, boolean stands) {
        return String.format(Locale.ROOT, "start %d %d %d, %s", start.x(), start.y(), start.z(),
                stands ? "a standing place" : "not a standing place");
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

    private boolean hasMoved(Position leader) {
        return searchedFor == null || !searchedFor.world().equals(leader.world())
                || Math.sqrt(searchedFor.squaredDistanceTo(leader)) > LEADER_MOVED;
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
        return !body.isOnTheGround();
    }

    /** Where its middle is, at its feet. */
    private Position at() {
        return body.standing().at();
    }

    /**
     * The terrain of the world it is in. Empty if the ground has no such world: a stride that asks for
     * it then stands.
     */
    private Optional<Terrain> terrain() {
        return ground.terrainOf(at().world());
    }

    private Stride onTerrain(Function<Terrain, Stride> stride) {
        return terrain().map(stride).orElseGet(Stride::stand);
    }

    /**
     * What it plans its way over: the world as it stands, or, for a body that opens doors, as if they stood open but
     * for those it was refused.
     */
    private Optional<Terrain> searchTerrain() {
        return doors.isEmpty() ? terrain() : ground.terrainAsIfOpened(at().world(), refusedDoors());
    }

    private Set<Doors.Place> refusedDoors() {
        return doors.map(way -> way.readAsTheyStand(at().world(), serverTick.getAsLong())).orElse(Set.of());
    }

    private Stride onSearchTerrain(Function<Terrain, Stride> stride) {
        return searchTerrain().map(stride).orElseGet(Stride::stand);
    }

    private Stride searchAgain(Position leader, double stopDistance) {
        return onSearchTerrain(terrain -> search(terrain, leader, stopDistance));
    }

    /** The cell its middle is in, at its feet. */
    private Cell middleCell() {
        return at().cell();
    }

    /** The nearest of the eight directions across, from the body towards the leader, as (dx, dz). */
    private int[] directionTowards(Position leader) {
        Position here = at();
        double angle = Math.atan2(leader.z() - here.z(), leader.x() - here.x());
        double eighth = Math.round(angle / (Math.PI / 4.0)) * (Math.PI / 4.0);
        return new int[] {(int) Math.round(Math.cos(eighth)), (int) Math.round(Math.sin(eighth))};
    }

    private Position middleOf(Cell cell) {
        return new Position(at().world(), cell.middleX(), cell.y(), cell.middleZ());
    }

    /** Straight across, height not asked. */
    private static double across(Position a, Position b) {
        return HorizontalDistance.between(a.x(), a.z(), b.x(), b.z());
    }
}
