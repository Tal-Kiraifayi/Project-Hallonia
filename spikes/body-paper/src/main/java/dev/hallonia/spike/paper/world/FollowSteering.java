package dev.hallonia.spike.paper.world;

import dev.hallonia.spike.core.DoorsOnTheWay;
import dev.hallonia.spike.core.Gait;
import dev.hallonia.spike.core.HorizontalDistance;
import dev.hallonia.spike.core.OnePushPerAge;
import dev.hallonia.spike.core.Position;
import dev.hallonia.spike.core.Standing;
import dev.hallonia.spike.core.WalkingBody;
import dev.hallonia.spike.core.WayRound;
import dev.hallonia.spike.core.WayTurns;
import dev.hallonia.spike.paper.owner.Locations;
import java.util.Locale;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Mannequin;

/**
 * Walks a mannequin after a leader the way a pet follows: stop when close, walk when further, sprint when
 * far, float in water. It walks straight only onto steps it can take; blocked, it jumps a step it can clear and
 * goes round anything else ({@link WayRound}), or stands and says it has no way. However far its leader, it follows on foot, leg by leg; it is never put
 * beside them. Out of every reach it stands, and says it cannot keep up. Whether it may sprint is asked each
 * tick, so a hungry companion walks; and it says whether it is sprinting or jumping, because both cost hunger.
 *
 * <p>Following finds a way round. Closing in on a spot or an attacker ({@link #closeIn}) walks straight and
 * jumps whenever it is blocked, and gives up beyond 24 blocks. A shut door is a wall to it, but on a way round, where a
 * companion opens wooden doors and fence gates as its owner may ({@link #opensDoors}). Two walks to a spot go round
 * ({@link #walkRoundTo}): to a drop whose straight way is closed by something solid, and to the cell beside a bed or
 * on the floor by the owner's bed, from which it lies down.
 *
 * @platform.paper jump-when-blocked: The API has no collision flag, so one tick of no forward progress (under
 *     0.003 blocks across), once it has walked more than 5 ticks since it last stood still, stands in for
 *     "blocked". Tested.
 * @platform.paper way-round: A mannequin is not a Mob, so Paper's Pathfinder (Mob#getPathfinder) does not
 *     apply; the way is found by Hallonia's own search over the blocks ({@link BlockTerrain}). Tested headless.
 * @platform.neoforge way-round: A mannequin is not a Mob there either, so the game's PathNavigation does not
 *     apply as it is. Not built.
 * @platform.paper push-once-per-age: Walking adds to the velocity ({@link Walker}), so it is done once per
 *     Entity#getTicksLived of the body ({@link OnePushPerAge}); the age stands still while the server does not tick the
 *     body. Hypothesis: the check walk_pushes_a_body_once_however_often_called has not run on a server; in play Hypothesis too.
 * @platform.neoforge push-once-per-age: The mod walks by the movement input, which the game applies only in a tick of
 *     the body, so it has no push to pile up. Not built.
 * @platform.paper turn: setRotation turns the yaw and the head together; the body is turned with setBodyYaw.
 *     Seen in a client.
 * @platform.neoforge turn: setYRot, setYHeadRot and yBodyRot are set separately. Untested beyond walking.
 * @platform.both sprint: A mannequin sprints only in the sense that it is walked at a sprinting player's
 *     speed. The game stops a player sprinting at a food level of 6 in the client, so for a companion the
 *     steering asks its hunger. Tested on Paper.
 */
public final class FollowSteering {
    public static final double STOP_DISTANCE = 3.0;
    private static final double RESUME_DISTANCE = 4.0;
    private static final double CLOSE_IN_SLACK = 0.5;
    private static final double SPRINT_DISTANCE = 8.0;
    /** How far a walk to work or to an attacker goes; beyond it {@link #closeIn} gives up. Following has no such limit. */
    private static final double OUT_OF_REACH_DISTANCE = 24.0;
    private static final double NO_PROGRESS = 0.003;
    private static final int TICKS_BEFORE_BLOCKED = 5;
    private static final int CHUNKS_SHORT_OF_TICKING = 2;
    private static final int BLOCKS_PER_CHUNK = 16;

    /** How the body picks each stride towards its target. */
    private interface Pace {
        WayRound.Stride towards(Position target, double stopDistance, boolean blocked);
    }

    /** The mannequin as the way round sees it: where it stands, and whether it is on the ground. */
    private record OnFoot(Mannequin mannequin) implements WalkingBody {
        @Override
        public Standing standing() {
            return Locations.standing(mannequin.getLocation());
        }

        @Override
        public boolean isOnTheGround() {
            return mannequin.isOnGround();
        }
    }

    /** The plain steering's pace: straight at the target, jumping whenever it makes no headway. */
    private static final Pace STRAIGHT = (target, stopDistance, blocked) -> WayRound.Stride.straight(target, blocked);

    private final Mannequin mannequin;
    private final BooleanSupplier maySprint;
    private final WayRound wayRound;
    private boolean walking;
    /** True while it walks after its leader ({@link #tick}); false on any other walk ({@link #closeIn}). */
    private boolean afterItsLeader;
    private boolean sprinting;
    private boolean jumpingObstacle;
    private int walkingTicks;
    private Location lastPosition;
    /** Walking adds to the body's velocity, so it is done only for a body that has been ticked since the last push. */
    private final OnePushPerAge pushes = new OnePushPerAge();
    private final Walker walker;

    public FollowSteering(Mannequin mannequin) {
        this(mannequin, () -> true);
    }

    /** {@code maySprint} is asked on every tick the leader is far enough away to sprint after. */
    FollowSteering(Mannequin mannequin, BooleanSupplier maySprint) {
        this(mannequin, maySprint, WayTurns.unlimited());
    }

    /** As above; {@code turns} are the server's, shared by every companion's search for a way. */
    public FollowSteering(Mannequin mannequin, BooleanSupplier maySprint, WayTurns turns) {
        this.mannequin = mannequin;
        this.walker = new Walker(mannequin);
        this.maySprint = maySprint;
        this.wayRound = new WayRound(new OnFoot(mannequin), new WorldGround(),
                () -> mannequin.getWorld().getGameTime(), turns);
        this.lastPosition = mannequin.getLocation();
    }

    /**
     * From now on it opens the wooden doors and fence gates on its way round; walking straight it opens none.
     *
     * @platform.paper refusal-clock: Bukkit#getCurrentTick, one count for all worlds, for how long a door that its
     *     owner may not open is left alone.
     * @platform.neoforge refusal-clock: MinecraftServer#getTickCount. Not built.
     */
    public void opensDoors(DoorsOnTheWay onItsWay) {
        wayRound.opensDoors(onItsWay, Bukkit::getCurrentTick);
    }

    /** At its owner's word: every door on its way may be asked about again, at once. */
    public void askDoorsAgain() {
        wayRound.askDoorsAgain();
    }

    /** Where its body is on its way, for the doors that are to be closed behind it ({@link CompanionDoors#tick}). */
    public WayRound.Heading heading() {
        return wayRound.heading();
    }

    /**
     * One tick of following, on foot however far: it is never put beside its leader (owner, 2026-12-05: "Ranger
     * should not be teleporting to me"). A leader in another world, or further than the server keeps it moving
     * ({@link #keepUpReach}), it cannot get nearer: it stands, and {@link #isLeftBehind} says so.
     */
    public void tick(Location leader) {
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
    public Optional<String> whyOutOfReach(Location leader) {
        Location here = mannequin.getLocation();
        if (leader.getWorld() != here.getWorld()) {
            return Optional.of("its owner is in another world");
        }
        double distance = horizontalDistance(here, leader);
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
     *
     * @platform.paper keep-up-reach: World#getSimulationDistance. Tested headless at the default, 10.
     * @platform.neoforge keep-up-reach: ServerLevel.getServer().getPlayerList().getSimulationDistance(). Not built.
     */
    double keepUpReach() {
        return Math.max(mannequin.getWorld().getSimulationDistance() - CHUNKS_SHORT_OF_TICKING, 1) * BLOCKS_PER_CHUNK;
    }

    private void standBehind(Location leader, String why) {
        Location here = mannequin.getLocation();
        walking = true;
        wayRound.leftBehind(why);
        if (leader.getWorld() == here.getWorld()) {
            mannequin.setRotation(yawTowards(here, leader), pitchTowards(here, leader));
        }
        standStill();
        mannequin.setJumping(mannequin.isInWater());
        lastPosition = here;
    }

    /**
     * Walks up to a target and faces it, stopping at the given distance: to work at a block or a spot, to
     * close with an attacker. It walks straight, as before way-finding: going round on these walks
     * changed what a gathering check found (an oak sapling left that it used to reach), so it is not used here. A way
     * round it had while following is from where it was before this walk, so it is forgotten: following again, it
     * looks afresh from where it is.
     */
    public boolean closeIn(Location target, double stopDistance) {
        afterItsLeader = false;
        wayRound.forget();
        return steer(target, stopDistance, stopDistance + CLOSE_IN_SLACK, OUT_OF_REACH_DISTANCE, STRAIGHT);
    }

    /**
     * Walks round to a spot that does not move, with the way round that following uses ({@link WayRound}), and stops at
     * {@code stopDistance}, facing it; standing, it starts again only beyond {@code startDistance}, which the caller
     * works out, as it knows what reaches the spot from where. The way is kept from tick to tick and looked for again
     * only as following looks again; {@link #forgetTheWayRound} starts it afresh. The walks to a spot go straight
     * ({@link #closeIn} says why); two callers go round: fetching a drop whose straight way is closed by something
     * solid ({@link dev.hallonia.spike.core.StraightWay}), which walking straight at would never reach (known issue
     * HAL-DEF-10), and the walk to the cell beside a bed or on the floor by the owner's bed
     * ({@link dev.hallonia.spike.paper.home.Sleep}). With no way it stands, as following does; the caller decides when
     * it gives up: the drop's own time, or the sleep's
     * closing of the place.
     *
     * @platform.paper walk-round-to-a-spot: The way is Hallonia's own search over the blocks, as for following
     *     (way-round above), called for a drop's place or the cell beside a bed. Tested headless for the drop
     *     (gather_walks_round_to_a_drop_behind_the_trunk) and for the bed (sleep_way_round_leaves_the_leash).
     * @platform.neoforge walk-round-to-a-spot: Neither gathering nor sleep is built on NeoForge, so nothing calls a
     *     walk round to a spot there. Not built.
     */
    public boolean walkRoundTo(Location spot, double stopDistance, double startDistance) {
        return walkRoundTo(spot, stopDistance, startDistance, OUT_OF_REACH_DISTANCE);
    }

    /**
     * As {@link #walkRoundTo(Location, double, double)}, with the straight-line reach beyond which it answers false
     * given by the caller: the walk to a bed up to 30 blocks from the owner's may start further than 24 from it. What
     * bounds the walk then is the way-finding's own budget ({@code WayFinder.MOST_EXPANDED}).
     */
    public boolean walkRoundTo(Location spot, double stopDistance, double startDistance, double reach) {
        afterItsLeader = false;
        wayRound.noteWhereItStands();
        return steer(spot, stopDistance, startDistance, reach, wayRound::stride);
    }

    /** Any way round it has is from an earlier walk: the next {@link #walkRoundTo} looks afresh from where it is. */
    public void forgetTheWayRound() {
        wayRound.forget();
    }

    private boolean steer(Location leader, double stopDistance, double resumeDistance, double reach, Pace pace) {
        Location here = mannequin.getLocation();
        if (leader.getWorld() != here.getWorld() || horizontalDistance(here, leader) > reach) {
            stop();
            return false;
        }
        double distance = horizontalDistance(here, leader);
        walking = walking ? distance > stopDistance : distance > resumeDistance;
        if (walking && pushes.pushedAt(mannequin.getTicksLived())) {
            // Not ticked since the last push (the server holds the body, or a second call in one tick; the first direction wins, another goal is asked again next tick): no push, no
            // count towards "blocked", no new search; reach and stop were checked above.
            lastPosition = here;
            return true;
        }
        if (walking) {
            walkingTicks++;
            boolean blocked = walkingTicks > TICKS_BEFORE_BLOCKED && horizontalDistance(here, lastPosition) < NO_PROGRESS;
            take(pace.towards(Locations.position(leader), stopDistance, blocked), here, leader, distance);
        } else {
            wayRound.forget();
            mannequin.setRotation(yawTowards(here, leader), pitchTowards(here, leader));
            standStill();
            mannequin.setJumping(mannequin.isInWater());
        }
        lastPosition = here;
        return true;
    }

    /** Walks the stride, facing where it goes; or stands facing the leader. */
    private void take(WayRound.Stride stride, Location here, Location leader, double distance) {
        if (stride.stands()) {
            mannequin.setRotation(yawTowards(here, leader), pitchTowards(here, leader));
            standStill();
            mannequin.setJumping(mannequin.isInWater());
            return;
        }
        Location aim = Locations.location(stride.aim());
        float yaw = yawTowards(here, aim);
        mannequin.setRotation(yaw, pitchTowards(here, aim));
        jumpingObstacle = stride.jump() && !mannequin.isInWater();
        sprinting = distance > SPRINT_DISTANCE && maySprint.getAsBoolean();
        mannequin.setJumping(stride.jump() || mannequin.isInWater());
        walker.step(yaw, sprinting ? Gait.SPRINTING : Gait.WALKING);
        pushes.record(mannequin.getTicksLived());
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
     * Puts its body at a place, as {@code /companion come} and lying down in a bed do: everything that moves the body
     * other than walking goes through here, so that the way-finding knows it was put there ({@link WayRound#put}). True
     * if the body was put there; false, and the way-finding left as it was, if the game refused (a dead body cannot be
     * moved).
     *
     * @platform.paper put-body: Entity#teleport, to any world; it answers false and moves nothing for an entity that is
     *     not alive or not valid (CraftEntity#teleport0, read on Paper's main branch). Tested headless
     *     (loop_typed_come_while_dead_keeps_request for a dead body).
     * @platform.neoforge put-body: Entity.teleportTo(ServerLevel, x, y, z, relatives, yaw, pitch, true), which answers a
     *     boolean too (the 26.3 game jar); whether it refuses a dead entity is not read. Not built.
     */
    public boolean putAt(Location place) {
        if (!mannequin.teleport(place)) {
            return false;
        }
        wayRound.put();
        return true;
    }

    /** Stands still; friction does the braking. Any way round it had is forgotten. */
    public void stop() {
        walking = false;
        wayRound.forget();
        standStill();
        mannequin.setJumping(mannequin.isInWater());
        lastPosition = mannequin.getLocation();
    }

    private void standStill() {
        walkingTicks = 0;
        sprinting = false;
        jumpingObstacle = false;
    }

    public static float yawTowards(Location from, Location to) {
        return (float) Math.toDegrees(Math.atan2(-(to.getX() - from.getX()), to.getZ() - from.getZ()));
    }

    private static float pitchTowards(Location from, Location to) {
        double rise = to.getY() - from.getY();
        return (float) -Math.toDegrees(Math.atan2(rise, Math.max(horizontalDistance(from, to), 0.001)));
    }

    /** Straight across, height not asked: the core's one measure, which the work area and the join rule use too. */
    public static double horizontalDistance(Location a, Location b) {
        return HorizontalDistance.between(a.getX(), a.getZ(), b.getX(), b.getZ());
    }
}
