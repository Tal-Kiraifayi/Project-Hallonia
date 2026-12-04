package dev.hallonia.spike.paper;

import org.bukkit.Location;
import org.bukkit.entity.Mannequin;

/**
 * Walks a mannequin after a leader the way a pet follows: stop when close, walk when further, sprint when
 * far, jump when blocked, float in water. It reports when the leader is out of reach instead of teleporting,
 * so the caller decides what "catch up" means.
 *
 * @platform.paper jump-when-blocked: The API has no collision flag, so no forward progress for 5 ticks
 *     stands in for "blocked". Tested.
 * @platform.paper turn: setRotation turns the yaw and the head together; the body is turned with setBodyYaw.
 *     Seen in a client.
 * @platform.neoforge turn: setYRot, setYHeadRot and yBodyRot are set separately. Untested beyond walking.
 */
final class FollowSteering {
    static final double STOP_DISTANCE = 3.0;
    private static final double RESUME_DISTANCE = 4.0;
    private static final double CLOSE_IN_SLACK = 0.5;
    private static final double SPRINT_DISTANCE = 8.0;
    private static final double OUT_OF_REACH_DISTANCE = 24.0;
    private static final double NO_PROGRESS = 0.003;
    private static final int TICKS_BEFORE_BLOCKED = 5;

    private final Mannequin mannequin;
    private boolean walking;
    private int walkingTicks;
    private Location lastPosition;

    FollowSteering(Mannequin mannequin) {
        this.mannequin = mannequin;
        this.lastPosition = mannequin.getLocation();
    }

    /** Returns false when the leader is in another world or too far to walk to. */
    boolean tick(Location leader) {
        return steer(leader, STOP_DISTANCE, RESUME_DISTANCE);
    }

    /** Walks up to a target and faces it, stopping at the given distance. Used to close with an attacker. */
    boolean closeIn(Location target, double stopDistance) {
        return steer(target, stopDistance, stopDistance + CLOSE_IN_SLACK);
    }

    private boolean steer(Location leader, double stopDistance, double resumeDistance) {
        Location here = mannequin.getLocation();
        if (leader.getWorld() != here.getWorld() || horizontalDistance(here, leader) > OUT_OF_REACH_DISTANCE) {
            stop();
            return false;
        }
        double distance = horizontalDistance(here, leader);
        walking = walking ? distance > stopDistance : distance > resumeDistance;
        float yaw = yawTowards(here, leader);
        mannequin.setRotation(yaw, pitchTowards(here, leader));
        if (walking) {
            walkingTicks++;
            boolean blocked = walkingTicks > TICKS_BEFORE_BLOCKED && horizontalDistance(here, lastPosition) < NO_PROGRESS;
            mannequin.setJumping(blocked || mannequin.isInWater());
            Walker.step(mannequin, yaw, distance > SPRINT_DISTANCE ? Walker.SPRINT_SPEED : Walker.WALK_SPEED);
        } else {
            walkingTicks = 0;
            mannequin.setJumping(mannequin.isInWater());
        }
        lastPosition = here;
        return true;
    }

    boolean isWalking() {
        return walking;
    }

    /** Stands still; friction does the braking. */
    void stop() {
        walking = false;
        walkingTicks = 0;
        mannequin.setJumping(mannequin.isInWater());
        lastPosition = mannequin.getLocation();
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
