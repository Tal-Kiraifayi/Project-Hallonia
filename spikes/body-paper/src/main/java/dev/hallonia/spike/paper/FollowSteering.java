package dev.hallonia.spike.paper;

import java.util.function.BooleanSupplier;
import org.bukkit.Location;
import org.bukkit.entity.Mannequin;

/**
 * Walks a mannequin after a leader the way a pet follows: stop when close, walk when further, sprint when
 * far, float in water. Blocked, it jumps a step it can clear and goes round anything else ({@link WayRound}),
 * or stands and says it has no way. It reports when the leader is out of reach instead of teleporting,
 * so the caller decides what "catch up" means. Whether it may sprint is asked each tick, so a hungry
 * companion walks; and it says whether it is sprinting or jumping, because both cost hunger.
 *
 * <p>Following finds a way round. Closing in on a spot or an attacker ({@link #closeIn}) walks straight and
 * jumps whenever it is blocked, as before.
 *
 * @platform.paper jump-when-blocked: The API has no collision flag, so no forward progress for 5 ticks
 *     stands in for "blocked". Tested.
 * @platform.paper way-round: A mannequin is not a Mob, so Paper's Pathfinder (Mob#getPathfinder) does not
 *     apply; the way is found by Hallonia's own search over the blocks ({@link BlockTerrain}). Tested headless.
 * @platform.neoforge way-round: A mannequin is not a Mob there either, so the game's PathNavigation does not
 *     apply as it is. Not built.
 * @platform.paper turn: setRotation turns the yaw and the head together; the body is turned with setBodyYaw.
 *     Seen in a client.
 * @platform.neoforge turn: setYRot, setYHeadRot and yBodyRot are set separately. Untested beyond walking.
 * @platform.both sprint: A mannequin sprints only in the sense that it is walked at a sprinting player's
 *     speed. The game stops a player sprinting at a food level of 6 in the client, so for a companion the
 *     steering asks its hunger. Tested on Paper.
 */
final class FollowSteering {
    static final double STOP_DISTANCE = 3.0;
    private static final double RESUME_DISTANCE = 4.0;
    private static final double CLOSE_IN_SLACK = 0.5;
    private static final double SPRINT_DISTANCE = 8.0;
    private static final double OUT_OF_REACH_DISTANCE = 24.0;
    private static final double NO_PROGRESS = 0.003;
    private static final int TICKS_BEFORE_BLOCKED = 5;

    /** How the body picks each stride towards its target. */
    private interface Pace {
        WayRound.Stride towards(Location target, double stopDistance, boolean blocked);
    }

    /** The plain steering's pace: straight at the target, jumping whenever it makes no headway. */
    private static final Pace STRAIGHT = (target, stopDistance, blocked) -> WayRound.Stride.straight(target, blocked);

    private final Mannequin mannequin;
    private final BooleanSupplier maySprint;
    private final WayRound wayRound;
    private boolean walking;
    private boolean sprinting;
    private boolean jumpingObstacle;
    private int walkingTicks;
    private Location lastPosition;

    FollowSteering(Mannequin mannequin) {
        this(mannequin, () -> true);
    }

    /** {@code maySprint} is asked on every tick the leader is far enough away to sprint after. */
    FollowSteering(Mannequin mannequin, BooleanSupplier maySprint) {
        this.mannequin = mannequin;
        this.maySprint = maySprint;
        this.wayRound = new WayRound(mannequin);
        this.lastPosition = mannequin.getLocation();
    }

    /** Returns false when the leader is in another world or too far to walk to. */
    boolean tick(Location leader) {
        return steer(leader, STOP_DISTANCE, RESUME_DISTANCE, wayRound::stride);
    }

    /**
     * Walks up to a target and faces it, stopping at the given distance: to work at a block or a spot, to
     * close with an attacker, to lie down. It walks straight, as before way-finding: going round on these walks
     * changed what a gathering check found (an oak sapling left that it used to reach), so it is not used here.
     */
    boolean closeIn(Location target, double stopDistance) {
        return steer(target, stopDistance, stopDistance + CLOSE_IN_SLACK, STRAIGHT);
    }

    private boolean steer(Location leader, double stopDistance, double resumeDistance, Pace pace) {
        Location here = mannequin.getLocation();
        if (leader.getWorld() != here.getWorld() || horizontalDistance(here, leader) > OUT_OF_REACH_DISTANCE) {
            stop();
            return false;
        }
        double distance = horizontalDistance(here, leader);
        walking = walking ? distance > stopDistance : distance > resumeDistance;
        if (walking) {
            walkingTicks++;
            boolean blocked = walkingTicks > TICKS_BEFORE_BLOCKED && horizontalDistance(here, lastPosition) < NO_PROGRESS;
            take(pace.towards(leader, stopDistance, blocked), here, leader, distance);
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
        float yaw = yawTowards(here, stride.aim());
        mannequin.setRotation(yaw, pitchTowards(here, stride.aim()));
        jumpingObstacle = stride.jump() && !mannequin.isInWater();
        sprinting = distance > SPRINT_DISTANCE && maySprint.getAsBoolean();
        mannequin.setJumping(stride.jump() || mannequin.isInWater());
        Walker.step(mannequin, yaw, sprinting ? Walker.SPRINT_SPEED : Walker.WALK_SPEED);
    }

    boolean isWalking() {
        return walking;
    }

    /** True while it is being walked at a sprinting player's speed. */
    boolean isSprinting() {
        return sprinting;
    }

    /** True while it is asking the body to jump because something is in its way (not to float in water). */
    boolean isJumpingObstacle() {
        return jumpingObstacle;
    }

    /** True while it wants to be nearer its leader and has found no way there: it stands and looks again. */
    boolean hasNoWay() {
        return walking && wayRound.mode() == WayRound.Mode.NO_WAY;
    }

    /** True while it walks a way round, not straight at its leader. */
    boolean isGoingRound() {
        return walking && wayRound.mode() == WayRound.Mode.ON_ROUTE;
    }

    /** Why it has no way: what its last search came to. */
    String noWayReason() {
        return wayRound.noWayReason();
    }

    /** Stands still; friction does the braking. Any way round it had is forgotten. */
    void stop() {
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

    static float yawTowards(Location from, Location to) {
        return (float) Math.toDegrees(Math.atan2(-(to.getX() - from.getX()), to.getZ() - from.getZ()));
    }

    private static float pitchTowards(Location from, Location to) {
        double rise = to.getY() - from.getY();
        return (float) -Math.toDegrees(Math.atan2(rise, Math.max(horizontalDistance(from, to), 0.001)));
    }

    static double horizontalDistance(Location a, Location b) {
        return Math.hypot(a.getX() - b.getX(), a.getZ() - b.getZ());
    }
}
