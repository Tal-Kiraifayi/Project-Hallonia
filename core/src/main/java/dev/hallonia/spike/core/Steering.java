package dev.hallonia.spike.core;

import java.util.Locale;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

/**
 * Walks a body after a leader the way a pet follows: stop when close, walk when further, sprint when
 * far, float in water. It walks straight only onto steps it can take; blocked, it jumps a step it can clear and
 * goes round anything else ({@link WayRound}), or stands and says it has no way. However far its leader, it follows on
 * foot, leg by leg; it is never put beside them. Out of every reach it stands, and says it cannot keep up. Whether it
 * may sprint is asked each tick, so a hungry companion walks; and it says whether it is sprinting or jumping, because
 * both cost hunger.
 *
 * <p>Following finds a way round. Closing in on a spot or an attacker ({@link #closeIn}) walks straight and
 * jumps whenever it is blocked, and gives up beyond 24 blocks. A shut door is a wall to it, but on a way round, where a
 * companion opens wooden doors and fence gates as its owner may ({@link #opensDoors}).
 *
 * <p>Blocked means no headway: under 0.003 blocks across in a tick, once it has walked more than 5 ticks since it last
 * stood still; and, for a walk that finds a way round (following, not {@link #closeIn}), 5 ticks in a row of moving
 * but mostly not towards its aim, as along a wall. The same on both platforms, as only one of them has a collision
 * flag.
 *
 * <p>One steering belongs to one body. Nothing here knows a game class.
 */
public final class Steering {
    public static final double STOP_DISTANCE = 3.0;
    private static final double RESUME_DISTANCE = 4.0;
    private static final double CLOSE_IN_SLACK = 0.5;
    private static final double SPRINT_DISTANCE = 8.0;
    /** How far a walk to work or to an attacker goes; beyond it {@link #closeIn} gives up. Following has no limit. */
    public static final double OUT_OF_REACH_DISTANCE = 24.0;
    private static final double NO_PROGRESS = 0.003;
    private static final int TICKS_BEFORE_BLOCKED = 5;
    /** Of what it moved in a tick, the share that must be towards its aim for that to be headway. */
    private static final double HEADWAY_SHARE = 0.5;
    /** Ticks in a row of moving without headway before that is blocked. */
    private static final int SLIDING_TICKS_BEFORE_BLOCKED = 5;
    private static final int CHUNKS_SHORT_OF_TICKING = 2;
    private static final int BLOCKS_PER_CHUNK = 16;

    /** How the body picks each stride towards its target. */
    private interface Pace {
        WayRound.Stride towards(Position target, double stopDistance, boolean blocked);
    }

    /** The plain steering's pace: straight at the target, jumping whenever it makes no headway. */
    private static final Pace STRAIGHT = (target, stopDistance, blocked) -> WayRound.Stride.straight(target, blocked);

    private final SteeredBody body;
    private final BooleanSupplier maySprint;
    private final WayRound wayRound;
    private boolean walking;
    /** True while it walks after its leader ({@link #tick}); false on any other walk ({@link #closeIn}). */
    private boolean afterItsLeader;
    private boolean sprinting;
    private boolean jumpingObstacle;
    private int walkingTicks;
    /** Ticks in a row it moved, but mostly not towards where it aimed. */
    private int slidingTicks;
    private Position lastPosition;
    /** Where the last stride aimed, for judging headway; empty when the last tick did not walk. */
    private Optional<Position> lastAim = Optional.empty();
    /** Walking may add to the body's velocity, so it is done only for a body ticked since the last push. */
    private final OnePushPerAge pushes = new OnePushPerAge();

    /**
     * @param ground where the way round reads the blocks
     * @param maySprint asked on every tick the leader is far enough away to sprint after
     * @param turns the server's, shared by every companion's search for a way
     */
    public Steering(SteeredBody body, Ground ground, BooleanSupplier maySprint, WayTurns turns) {
        this.body = body;
        this.maySprint = maySprint;
        this.wayRound = new WayRound(body, ground, body::gameTime, turns);
        this.lastPosition = here();
    }

    /** Where its body is. */
    public Position here() {
        return body.standing().at();
    }

    /**
     * From now on it opens the wooden doors and fence gates on its way round; walking straight it opens none.
     * {@code serverTickNow} is one count of ticks for all worlds, for how long a door that its owner may not open is
     * left alone.
     */
    public void opensDoors(DoorsOnTheWay onItsWay, LongSupplier serverTickNow) {
        wayRound.opensDoors(onItsWay, serverTickNow);
    }

    /** At its owner's word: every door on its way may be asked about again, at once. */
    public void askDoorsAgain() {
        wayRound.askDoorsAgain();
    }

    /** Where its body is on its way, for the doors that are to be closed behind it ({@link OpenedDoors}). */
    public WayRound.Heading heading() {
        return wayRound.heading();
    }

    /**
     * One tick of following, on foot however far: it is never put beside its leader (owner, 2026-12-05: "Ranger
     * should not be teleporting to me"). A leader in another world, or further than the server keeps it moving
     * ({@link #keepUpReach}), it cannot get nearer: it stands, and {@link #isLeftBehind} says so.
     */
    public void tick(Position leader) {
        afterItsLeader = true;
        wayRound.noteWhereItStands();
        Optional<String> outOfReach = whyOutOfReach(leader);
        if (outOfReach.isPresent()) {
            standBehind(leader, outOfReach.get());
            return;
        }
        steer(leader, STOP_DISTANCE, RESUME_DISTANCE, keepUpReach(), wayRound::stride);
    }

    /** Why it cannot get nearer a leader in another world, or further than {@link #keepUpReach}; empty while it can. */
    public Optional<String> whyOutOfReach(Position leader) {
        Position here = here();
        if (!isInOneWorld(leader, here)) {
            return Optional.of("its owner is in another world");
        }
        double distance = across(here, leader);
        double reach = keepUpReach();
        return distance > reach
                ? Optional.of(String.format(Locale.ROOT, "its owner is %.0f blocks away, beyond %.0f", distance, reach))
                : Optional.empty();
    }

    /**
     * How far from its owner the body can be and still be moved. The server ticks an entity only in chunks within
     * its simulation distance of a player (in the game's DistanceManager a player's ticket reaches entity-ticking
     * level that many chunks round them): 10 chunks, 160 blocks, on the default settings. Hallonia's own: two
     * chunks short of that, so the body stops while it is still ticking, whatever block of its chunk its owner is
     * in. 128 blocks on the default.
     */
    double keepUpReach() {
        return Math.max(body.simulationDistanceInChunks() - CHUNKS_SHORT_OF_TICKING, 1) * BLOCKS_PER_CHUNK;
    }

    private void standBehind(Position leader, String why) {
        Position here = here();
        walking = true;
        wayRound.leftBehind(why);
        if (isInOneWorld(leader, here)) {
            body.face(Aim.at(here, leader));
        }
        standStill();
        lastAim = Optional.empty();
        lastPosition = here;
    }

    /**
     * Walks up to a target and faces it, stopping at the given distance: to work at a block or a spot, to
     * close with an attacker. It walks straight, as before way-finding: going round on these walks
     * changed what a gathering check found (an oak sapling left that it used to reach), so it is not used here. A way
     * round it had while following is from where it was before this walk, so it is forgotten: following again, it
     * looks afresh from where it is.
     */
    public boolean closeIn(Position target, double stopDistance) {
        afterItsLeader = false;
        wayRound.forget();
        return steer(target, stopDistance, stopDistance + CLOSE_IN_SLACK, OUT_OF_REACH_DISTANCE, STRAIGHT);
    }

    /**
     * Walks round to a spot that does not move, with the way round that following uses ({@link WayRound}), and stops at
     * {@code stopDistance}, facing it; standing, it starts again only beyond {@code startDistance}, which the caller
     * works out, as it knows what reaches the spot from where. The way is kept from tick to tick and looked for again
     * only as following looks again; {@link #forgetTheWayRound} starts it afresh. With no way it stands, as following
     * does; the caller decides when it gives up. Beyond {@code reach} in a straight line it answers false.
     */
    public boolean walkRoundTo(Position spot, double stopDistance, double startDistance, double reach) {
        afterItsLeader = false;
        wayRound.noteWhereItStands();
        return steer(spot, stopDistance, startDistance, reach, wayRound::stride);
    }

    /** Any way round it has is from an earlier walk: the next {@link #walkRoundTo} looks afresh from where it is. */
    public void forgetTheWayRound() {
        wayRound.forget();
    }

    private boolean steer(Position leader, double stopDistance, double resumeDistance, double reach, Pace pace) {
        Position here = here();
        if (!isInOneWorld(leader, here) || across(here, leader) > reach) {
            stop();
            return false;
        }
        double distance = across(here, leader);
        walking = walking ? distance > stopDistance : distance > resumeDistance;
        if (walking && pushes.pushedAt(body.ageInTicks())) {
            // Not ticked since the last push (the server holds the body, or a second call in one tick; the first
            // direction wins, another goal is asked again next tick): no push, no count towards "blocked", no new
            // search; reach and stop were checked above.
            lastPosition = here;
            return true;
        }
        if (walking) {
            walkingTicks++;
            slidingTicks = pace != STRAIGHT && isSliding(here) ? slidingTicks + 1 : 0;
            boolean blocked = slidingTicks >= SLIDING_TICKS_BEFORE_BLOCKED
                    || walkingTicks > TICKS_BEFORE_BLOCKED && across(here, lastPosition) < NO_PROGRESS;
            take(pace.towards(leader, stopDistance, blocked), here, leader, distance);
        } else {
            wayRound.forget();
            lastAim = Optional.empty();
            body.face(Aim.at(here, leader));
            standStill();
        }
        lastPosition = here;
        return true;
    }

    /**
     * It moved since the last tick, but what it moved was mostly not towards where that tick's stride aimed (under
     * {@link #HEADWAY_SHARE} of it): sliding along a wall. Five of these in a row are blocked, so a step in its way
     * gets the hop as in line with it, and not once the slide has brought it in line (HAL-DEF-44). Standing still is
     * the other test ({@link #NO_PROGRESS}). Not so with no aim to judge by: it did not walk last tick.
     */
    private boolean isSliding(Position here) {
        double moved = across(here, lastPosition);
        if (moved < NO_PROGRESS || lastAim.isEmpty()) {
            return false;
        }
        double dx = lastAim.get().x() - lastPosition.x();
        double dz = lastAim.get().z() - lastPosition.z();
        double length = Math.hypot(dx, dz);
        if (length < NO_PROGRESS) {
            return false;
        }
        double along = ((here.x() - lastPosition.x()) * dx + (here.z() - lastPosition.z()) * dz) / length;
        return along < HEADWAY_SHARE * moved;
    }

    /** Walks the stride, facing where it goes; or stands facing the leader. */
    private void take(WayRound.Stride stride, Position here, Position leader, double distance) {
        lastAim = stride.stands() ? Optional.empty() : Optional.of(stride.aim());
        if (stride.stands()) {
            body.face(Aim.at(here, leader));
            standStill();
            return;
        }
        Facing ahead = Aim.at(here, stride.aim());
        body.face(ahead);
        jumpingObstacle = stride.jump() && !body.isInWater();
        sprinting = distance > SPRINT_DISTANCE && maySprint.getAsBoolean();
        body.jump(stride.jump() || body.isInWater());
        body.walk(ahead.yaw(), sprinting ? Gait.SPRINTING : Gait.WALKING);
        pushes.record(body.ageInTicks());
    }

    public boolean isWalking() {
        return walking;
    }

    /** True if its last walk was after its leader, not to a target of its own: work, a fight, a bed. */
    public boolean isAfterItsLeader() {
        return afterItsLeader;
    }

    /** True while it is being walked at a sprinting player's speed. */
    public boolean isSprinting() {
        return sprinting;
    }

    /** True while it is asking the body to jump because something is in its way (not to float in water). */
    public boolean isJumpingObstacle() {
        return jumpingObstacle;
    }

    /** True while it wants to be nearer its leader and has found no way there: it stands and looks again. */
    public boolean hasNoWay() {
        return walking && wayRound.mode() == WayRound.Mode.NO_WAY;
    }

    /** True while it has no way because of a door on it that its owner may not open. */
    public boolean isKeptOutByADoor() {
        return walking && wayRound.isKeptOutByADoor();
    }

    /** True while it stands at a shut door that can't be asked about now, and goes on once it can. */
    public boolean isWaitingAtADoor() {
        return walking && wayRound.isWaitingAtADoor();
    }

    /** True while it stands because there is no way as far as a search looks, not because it was stuck. */
    public boolean hasNoWayAtAll() {
        return walking && wayRound.hasNoWayAtAll();
    }

    /** True while it cannot get nearer its leader: out of every reach, or no way nearer one beyond its search. */
    public boolean isLeftBehind() {
        return walking && wayRound.mode() == WayRound.Mode.BEHIND;
    }

    /** True while it walks a way round, not straight at its leader. */
    public boolean isGoingRound() {
        return walking && wayRound.mode() == WayRound.Mode.ON_ROUTE;
    }

    /** True while its middle is where it cannot stand and it walks back to where it can, before it searches. */
    public boolean isWalkingBack() {
        return walking && wayRound.mode() == WayRound.Mode.BACK;
    }

    /** True while it wanted a search and it was not its turn: it does what it does between two searches. */
    public boolean isWaitingForATurn() {
        return walking && wayRound.isWaitingForATurn();
    }

    /** How many way-finding searches it has made since its body appeared, for the checks. */
    public int searches() {
        return wayRound.searches();
    }

    /** Why it has no way, or is left behind: what its last search came to, or where its leader is. */
    public String reason() {
        return wayRound.reason();
    }

    /**
     * Its body was put somewhere by anything other than walking. The adapter that puts it there says so here, so that
     * the way-finding knows ({@link WayRound#put}).
     */
    public void put() {
        wayRound.put();
    }

    /** Stands still; friction does the braking. Any way round it had is forgotten. */
    public void stop() {
        walking = false;
        wayRound.forget();
        standStill();
        lastAim = Optional.empty();
        lastPosition = here();
    }

    /** It stands, and swims up in water. */
    private void standStill() {
        walkingTicks = 0;
        slidingTicks = 0;
        sprinting = false;
        jumpingObstacle = false;
        letGo();
    }

    /**
     * What the last call had its body do is over: nothing walks it and it does not jump, but swims up in water. What it
     * was after stays as it was, so the next call goes on with it. A body walked by input is let go before each of its
     * companion's ticks, so that a tick that throws before it walks leaves it standing, not walking on.
     */
    public void letGo() {
        body.stopWalking();
        body.jump(body.isInWater());
    }

    private static boolean isInOneWorld(Position a, Position b) {
        return a.world().equals(b.world());
    }

    private static double across(Position a, Position b) {
        return HorizontalDistance.between(a.x(), a.z(), b.x(), b.z());
    }
}
