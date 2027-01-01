package dev.hallonia.spike.paper.world;

import dev.hallonia.spike.core.Aim;
import dev.hallonia.spike.core.DoorsOnTheWay;
import dev.hallonia.spike.core.Facing;
import dev.hallonia.spike.core.Gait;
import dev.hallonia.spike.core.HorizontalDistance;
import dev.hallonia.spike.core.Position;
import dev.hallonia.spike.core.Standing;
import dev.hallonia.spike.core.SteeredBody;
import dev.hallonia.spike.core.Steering;
import dev.hallonia.spike.core.WayRound;
import dev.hallonia.spike.core.WayTurns;
import dev.hallonia.spike.paper.owner.Locations;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Mannequin;

/**
 * Walks a mannequin by the core's {@link Steering}, which decides all of it: when to walk, sprint, jump, go round or
 * stand. This class has the mannequin do it, and turns the game's {@link Location} into the core's {@link Position}.
 *
 * <p>Two walks to a spot go round ({@link #walkRoundTo}): to a drop whose straight way is closed by something solid,
 * and to the cell beside a bed or on the floor by the owner's bed, from which it lies down.
 *
 * @platform.paper jump-when-blocked: The API has no collision flag, so one tick of no forward progress (under
 *     0.003 blocks across), once it has walked more than 5 ticks since it last stood still, stands in for
 *     "blocked" ({@link Steering}). Tested.
 * @platform.paper way-round: A mannequin is not a Mob, so Paper's Pathfinder (Mob#getPathfinder) does not
 *     apply; the way is found by Hallonia's own search over the blocks ({@link BlockTerrain}). Tested headless.
 * @platform.neoforge way-round: A mannequin is not a Mob there either, so the game's PathNavigation does not
 *     apply as it is. Not built.
 * @platform.paper push-once-per-age: Walking adds to the velocity ({@link Walker}), so it is done once per
 *     Entity#getTicksLived of the body ({@link dev.hallonia.spike.core.OnePushPerAge}); the age stands still while the
 *     server does not tick the body. Hypothesis: the check walk_pushes_a_body_once_however_often_called has not run on
 *     a server; in play Hypothesis too.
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
    public static final double STOP_DISTANCE = Steering.STOP_DISTANCE;
    /** What a place with no world is called: no world has an empty name, so such a place is in another world. */
    private static final String NO_WORLD = "";

    /** The mannequin as the core's steering walks it. */
    private record OnFoot(Mannequin mannequin, Walker walker) implements SteeredBody {
        @Override
        public Standing standing() {
            return Locations.standing(mannequin.getLocation());
        }

        @Override
        public boolean isOnTheGround() {
            return mannequin.isOnGround();
        }

        @Override
        public boolean isInWater() {
            return mannequin.isInWater();
        }

        @Override
        public int ageInTicks() {
            return mannequin.getTicksLived();
        }

        @Override
        public long gameTime() {
            return mannequin.getWorld().getGameTime();
        }

        /**
         * @platform.paper keep-up-reach: World#getSimulationDistance. Tested headless at the default, 10.
         * @platform.neoforge keep-up-reach: ServerLevel.getServer().getPlayerList().getSimulationDistance(). Not built.
         */
        @Override
        public int simulationDistanceInChunks() {
            return mannequin.getWorld().getSimulationDistance();
        }

        @Override
        public void face(Facing facing) {
            mannequin.setRotation(facing.yaw(), facing.pitch());
        }

        @Override
        public void jump(boolean jumps) {
            mannequin.setJumping(jumps);
        }

        @Override
        public void walk(float yaw, Gait gait) {
            walker.step(yaw, gait);
        }

        /** Nothing to do: a walk is a push for one tick ({@link Walker}), so a tick without one is already none. */
        @Override
        public void stopWalking() {
        }
    }

    private final Mannequin mannequin;
    private final Steering rules;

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
        this.rules = new Steering(new OnFoot(mannequin, new Walker(mannequin)), new WorldGround(), maySprint, turns);
    }

    /** The core's steering of this body, for the core's rules that are given one. */
    public Steering rules() {
        return rules;
    }

    /**
     * From now on it opens the wooden doors and fence gates on its way round; walking straight it opens none.
     *
     * @platform.paper refusal-clock: Bukkit#getCurrentTick, one count for all worlds, for how long a door that its
     *     owner may not open is left alone.
     * @platform.neoforge refusal-clock: MinecraftServer#getTickCount. Not built.
     */
    public void opensDoors(DoorsOnTheWay onItsWay) {
        rules.opensDoors(onItsWay, Bukkit::getCurrentTick);
    }

    /** At its owner's word: every door on its way may be asked about again, at once. */
    public void askDoorsAgain() {
        rules.askDoorsAgain();
    }

    /** Where its body is on its way, for the doors that are to be closed behind it ({@link CompanionDoors#tick}). */
    public WayRound.Heading heading() {
        return rules.heading();
    }

    /** One tick of following ({@link Steering#tick}). */
    public void tick(Location leader) {
        rules.tick(position(leader));
    }

    /** Why it cannot get nearer a leader ({@link Steering#whyOutOfReach}); empty while it can. */
    public Optional<String> whyOutOfReach(Location leader) {
        return rules.whyOutOfReach(position(leader));
    }

    /** Walks straight up to a target and faces it, stopping at the given distance ({@link Steering#closeIn}). */
    public boolean closeIn(Location target, double stopDistance) {
        return rules.closeIn(position(target), stopDistance);
    }

    /**
     * Walks round to a spot that does not move ({@link Steering#walkRoundTo}). The walks to a spot go straight
     * ({@link Steering#closeIn} says why); two callers go round: fetching a drop whose straight way is closed by
     * something solid ({@link dev.hallonia.spike.core.StraightWay}), which walking straight at would never reach
     * (known issue HAL-DEF-10), and the walk to the cell beside a bed or on the floor by the owner's bed
     * ({@link dev.hallonia.spike.paper.home.Sleep}). With no way it stands, as following does; the caller decides when
     * it gives up: the drop's own time, or the sleep's closing of the place.
     *
     * @platform.paper walk-round-to-a-spot: The way is Hallonia's own search over the blocks, as for following
     *     (way-round above), called for a drop's place or the cell beside a bed. Tested headless for the drop
     *     (gather_walks_round_to_a_drop_behind_the_trunk) and for the bed (sleep_way_round_leaves_the_leash).
     * @platform.neoforge walk-round-to-a-spot: Neither gathering nor sleep is built on NeoForge, so nothing calls a
     *     walk round to a spot there. Not built.
     */
    public boolean walkRoundTo(Location spot, double stopDistance, double startDistance) {
        return walkRoundTo(spot, stopDistance, startDistance, Steering.OUT_OF_REACH_DISTANCE);
    }

    /**
     * As {@link #walkRoundTo(Location, double, double)}, with the straight-line reach beyond which it answers false
     * given by the caller: the walk to a bed up to 30 blocks from the owner's may start further than 24 from it. What
     * bounds the walk then is the way-finding's own budget ({@code WayFinder.MOST_EXPANDED}).
     */
    public boolean walkRoundTo(Location spot, double stopDistance, double startDistance, double reach) {
        return rules.walkRoundTo(position(spot), stopDistance, startDistance, reach);
    }

    /** Any way round it has is from an earlier walk: the next {@link #walkRoundTo} looks afresh from where it is. */
    public void forgetTheWayRound() {
        rules.forgetTheWayRound();
    }

    public boolean isWalking() {
        return rules.isWalking();
    }

    /** {@link Steering#isAfterItsLeader}. */
    public boolean isAfterItsLeader() {
        return rules.isAfterItsLeader();
    }

    /** {@link Steering#isSprinting}. */
    public boolean isSprinting() {
        return rules.isSprinting();
    }

    /** {@link Steering#isJumpingObstacle}. */
    public boolean isJumpingObstacle() {
        return rules.isJumpingObstacle();
    }

    /** {@link Steering#hasNoWay}. */
    public boolean hasNoWay() {
        return rules.hasNoWay();
    }

    /** {@link Steering#isKeptOutByADoor}. */
    public boolean isKeptOutByADoor() {
        return rules.isKeptOutByADoor();
    }

    /** {@link Steering#isWaitingAtADoor}. */
    public boolean isWaitingAtADoor() {
        return rules.isWaitingAtADoor();
    }

    /** {@link Steering#hasNoWayAtAll}. */
    public boolean hasNoWayAtAll() {
        return rules.hasNoWayAtAll();
    }

    /** {@link Steering#isLeftBehind}. */
    public boolean isLeftBehind() {
        return rules.isLeftBehind();
    }

    /** {@link Steering#isGoingRound}. */
    public boolean isGoingRound() {
        return rules.isGoingRound();
    }

    /** {@link Steering#isWalkingBack}. */
    public boolean isWalkingBack() {
        return rules.isWalkingBack();
    }

    /** {@link Steering#isWaitingForATurn}. */
    public boolean isWaitingForATurn() {
        return rules.isWaitingForATurn();
    }

    /** {@link Steering#searches}. */
    public int searches() {
        return rules.searches();
    }

    /** {@link Steering#reason}. */
    public String reason() {
        return rules.reason();
    }

    /**
     * Puts its body at a place, as {@code /companion come} and lying down in a bed do: everything that moves the body
     * other than walking goes through here, so that the way-finding knows it was put there ({@link Steering#put}). True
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
        rules.put();
        return true;
    }

    /** Stands still; friction does the braking. Any way round it had is forgotten. */
    public void stop() {
        rules.stop();
    }

    private static Position position(Location at) {
        return at.getWorld() == null ? new Position(NO_WORLD, at.getX(), at.getY(), at.getZ()) : Locations.position(at);
    }

    public static float yawTowards(Location from, Location to) {
        return Aim.yaw(from.getX(), from.getZ(), to.getX(), to.getZ());
    }

    /** Straight across, height not asked: the core's one measure, which the work area and the join rule use too. */
    public static double horizontalDistance(Location a, Location b) {
        return HorizontalDistance.between(a.getX(), a.getZ(), b.getX(), b.getZ());
    }
}
