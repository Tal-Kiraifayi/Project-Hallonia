package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.CompanionEvents;
import dev.hallonia.spike.core.HealthWatch;
import dev.hallonia.spike.paper.world.FollowSteering;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Mannequin;

/**
 * Checks that prove four proof cases of the body test plan in the plan's own words: MOV-01 (it follows a walking owner
 * and stops about 3 blocks from them), MOV-05 (it hops up a step without stopping for long), MOV-09 (across water two
 * blocks deep it stays afloat and keeps following) and MOV-19 (on ice it comes to rest plainly later, and nearer, than
 * on stone). Each bound was chosen from five measured runs of the same scene, in which every figure was the same each run.
 *
 * <p>Every step, pool and strip of ice is conjured by command on the arena's flat stone floor, which the harness lays.
 * The stand-in owner is moved by the check: walked a walking player's step each tick in MOV-01 and MOV-19, moved in one
 * step in MOV-05 and MOV-09. They prove what the server does, not what a client draws.
 */
final class FollowProofChecks {
    /** Less than this across in a tick is no progress: the steering's own "blocked" figure ({@code FollowSteering}). */
    private static final double NO_PROGRESS = 0.003;
    /**
     * A player's movement speed, the game's own number ({@code Player.createAttributes}), written here so that the
     * owner's pace does not follow a retuned companion speed.
     */
    private static final double PLAYER_WALK_SPEED = 0.1;

    private FollowProofChecks() {
    }

    static List<Check> all() {
        return List.of(
                new FollowsAWalkedOwner(),
                new HopsUpWithoutALongPause("follow_hops_up_a_step_without_a_long_pause", false),
                new HopsUpWithoutALongPause("follow_hops_up_a_step_met_at_an_angle_without_a_long_pause", true),
                new AfloatInWaterTwoDeep(),
                new SlidesOnIce());
    }

    /**
     * How far a walking player moves in one tick on ground of the given friction, once at their walking pace: the push of
     * a tick, {@code speed * 0.98 * (0.21600002 / f^3)}, kept as speed at {@code 0.91 * f} a tick, settles at
     * {@code push / (1 - 0.91 * f)}. The game's numbers (26.3), as the body test plan lists them under "What the proof
     * cases show of spike 1": movement speed 0.1 ({@code Player.createAttributes}), input taken at 0.98
     * ({@code LocalPlayer.modifyInput}), the friction factor ({@code LivingEntity.getFrictionInfluencedSpeed}) and 0.91
     * of the friction kept ({@code LivingEntity.travelInAir}). Stone (0.6): 0.2159 a tick; ice (0.98): 0.2079.
     */
    static double walkingPlayerStep(float friction) {
        double push = PLAYER_WALK_SPEED * 0.98 * (0.21600002F / (friction * friction * friction));
        return push / (1.0 - 0.91 * friction);
    }

    /**
     * One owner walked along +X and their companion, in a lane of an arena. The owner stands at {@code startDx} facing
     * back along -X, so the companion appears 2 blocks behind them. From {@link #WALK_FROM} the owner is walked a walking
     * player's step each tick for the floor under them, before the companion's look, as a player moves between its
     * looks, and stops dead at {@code stopDx}, the middle of a block. Counted from the tick they stop: when the companion
     * comes to rest (its first tick from which it moves less than {@link #NO_PROGRESS} a tick for the rest of the watch)
     * and its gap to its owner then.
     *
     * @platform.paper walked-owner: The stand-in owner is a place the check moves; the floor's friction under it is read
     *     with Material#getSlipperiness of the block below. Tested headless.
     */
    private static final class WalkedOwnerLane {
        static final int WALK_FROM = 20;
        static final int WATCH_AFTER_STOP = 120;
        /** At rest for the last this many ticks of the watch, at least: it has come to rest, not stopped by chance. */
        static final int STILL_AT_THE_END = 20;
        private final Arena arena;
        private final double laneDz;
        private final int startDx;
        private final int stopDx;
        private final StandInOwner owner;
        private final DemoCompanion companion;
        private final List<String> said = new ArrayList<>();
        private final List<Double> movesAfterStop = new ArrayList<>();
        private Mannequin tracked;
        private int stoppedAt = -1;
        private double gapAtStop = Double.NaN;
        private double leastGapWalking = Double.MAX_VALUE;
        private double mostGapWalking;
        private Location last;

        WalkedOwnerLane(Arena arena, int startDx, double laneDz, int stopDx) {
            this.arena = arena;
            this.laneDz = laneDz;
            this.startDx = startDx;
            this.stopDx = stopDx;
            this.owner = new StandInOwner(arena.at(startDx, laneDz, 90.0F));
            this.companion = ScriptedCompanionCheck.makeCompanion(owner, said::add, CompanionEvents.TABLE);
        }

        void tick(int tick) {
            walkTheOwner(tick);
            companion.tick();
            if (companion.body() != null && companion.body() != tracked) {
                tracked = arena.track(companion.body());
            }
            observe(tick);
        }

        private void walkTheOwner(int tick) {
            if (tick < WALK_FROM || stoppedAt >= 0) {
                return;
            }
            Location at = owner.location();
            float friction = at.clone().subtract(0.0, 0.5, 0.0).getBlock().getType().getSlipperiness();
            double stopX = arena.x(stopDx);
            double x = Math.min(at.getX() + walkingPlayerStep(friction), stopX);
            owner.moveTo(new Location(at.getWorld(), x, at.getY(), at.getZ(), Arena.FACING_PLUS_X, 0.0F));
            if (x >= stopX) {
                stoppedAt = tick;
            }
        }

        private void observe(int tick) {
            Location here = companion.body().getLocation();
            double move = last == null ? 0.0 : FollowSteering.horizontalDistance(last, here);
            last = here;
            double gap = gap();
            if (stoppedAt < 0 && tick > WALK_FROM + 20) {
                leastGapWalking = Math.min(leastGapWalking, gap);
                mostGapWalking = Math.max(mostGapWalking, gap);
            }
            if (stoppedAt < 0) {
                return;
            }
            if (tick == stoppedAt) {
                gapAtStop = gap;
                return;
            }
            movesAfterStop.add(move);
        }

        boolean watched(int tick) {
            return stoppedAt >= 0 && tick >= stoppedAt + WATCH_AFTER_STOP;
        }

        double gap() {
            return FollowSteering.horizontalDistance(companion.body().getLocation(), owner.location());
        }

        /** The first tick, counted from the owner's stop, from which it moves less than {@link #NO_PROGRESS} a tick. */
        int restTick() {
            int lastMoving = -1;
            for (int i = 0; i < movesAfterStop.size(); i++) {
                lastMoving = movesAfterStop.get(i) >= NO_PROGRESS ? i : lastMoving;
            }
            // movesAfterStop[i] is the move seen on the tick stoppedAt + 1 + i.
            return lastMoving + 2;
        }

        boolean cameToRest() {
            // 120 moves, on the ticks stop + 1 to stop + 120; restTick is the first still tick: still from tick 101 on is
            // 20 still ticks of 120, so 101 is the latest asked. A lane watched on past its 120 (the one that stops first
            // of two in one check) has more still ticks for the same rest tick, never fewer.
            int restBy = WATCH_AFTER_STOP - STILL_AT_THE_END + 1;
            return movesAfterStop.size() >= WATCH_AFTER_STOP && restTick() <= restBy;
        }

        String floorUnderTheCompanion() {
            return companion.body().getLocation().subtract(0.0, 0.5, 0.0).getBlock().getType().name();
        }

        String describe() {
            return Checks.fmt("rest tick %d after its owner stopped, rest gap %.3f, came to rest %b, at rest on %s; gap when they"
                            + " stopped %.3f; gap while walked (from 20 ticks into the walk) %.3f to %.3f; owner walked %d blocks,"
                            + " stopped at tick %d; lane dz %.0f",
                    restTick(), gap(), cameToRest(), floorUnderTheCompanion(), gapAtStop, leastGapWalking, mostGapWalking,
                    stopDx - startDx, stoppedAt, laneDz);
        }

        String log() {
            return String.join(" / ", said);
        }
    }

    /**
     * MOV-01, "Walk 20 blocks, stop: it follows and stops about 3 blocks from you". On the arena's stone floor its owner
     * is walked 20 blocks, from dx -11 to dx 9, then stops. It follows and comes to rest between 1.5 and 3.0 blocks from
     * them. 3.0 is the case's own number, written here and not read from the steering's stop distance, so that a
     * retuned stop distance fails this check; 1.5 is the lower bound {@code follow_over_wall} uses for standing beside
     * its owner.
     */
    private static final class FollowsAWalkedOwner implements Check {
        private static final int START_DX = -11;
        private static final int STOP_DX = 9;
        private static final double NEAREST = 1.5;
        /** "stops about 3 blocks from you" (MOV-01). */
        private static final double FARTHEST = 3.0;
        private WalkedOwnerLane lane;

        @Override
        public String id() {
            return "follow_a_walked_owner_rests_near_them";
        }

        @Override
        public String claim() {
            return "Its owner walked 20 blocks at a walking player's pace and stopping, the demo companion follows and comes to rest"
                    + " between 1.5 and 3.0 blocks from them";
        }

        @Override
        public int timeoutTicks() {
            return WalkedOwnerLane.WALK_FROM + 200 + WalkedOwnerLane.WATCH_AFTER_STOP;
        }

        @Override
        public void start(Arena arena) {
            lane = new WalkedOwnerLane(arena, START_DX, 0, STOP_DX);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            lane.tick(tick);
            if (!lane.watched(tick)) {
                return null;
            }
            double gap = lane.gap();
            String detail = Checks.fmt("%s; log: %s", lane.describe(), lane.log());
            return ScriptedCompanionCheck.verdict(lane.cameToRest() && gap >= NEAREST && gap <= FARTHEST,
                    detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("timed out; " + lane.describe());
        }
    }

    /**
     * MOV-05, "It hops up without stopping for long". The scene of {@code follow_jumps_a_step}: a one-block step across
     * the whole arena from dx -2, its owner moved in one step from dx -7 onto the step at dx 4. From its first progress
     * across (along +X) after its owner moved until it stands on top of the step, its longest run of ticks with less
     * than {@link #NO_PROGRESS} across is at most 10: half a second (chosen from five measured runs, each a pause of 3).
     * Pauses are counted from its first progress; the wait before that is bounded by the 150 ticks it has to get on top.
     * Met at an angle (HAL-DEF-44), the scene of a play test: the owner joins at dx -11, dz -2 and is put in the lane (dz 0),
     * then walks on steadily along +X, a walking player's step a tick, from dx -11; the companion, 2 blocks beside the
     * lane, walks straight at the owner and reaches the step's face a little beside the lane (about 0.2 to 0.4), where
     * it is held while its z drifts towards the lane: more than 0.003 a tick sideways, and under 0.003 across. The same
     * bound of 10 ticks in a row. The check also demands that the scene happened: at least 3 such ticks at the face
     * and no way round; else it fails as "the scene did not happen".
     */
    private static final class HopsUpWithoutALongPause extends WayRoundChecks.Following {
        private static final int STEP_DX = -2;
        private static final int OWNER_START_DX = -7;
        private static final int OWNER_MOVES_AT = 20;
        private static final int ON_TOP_WITHIN = 150;
        private static final int LONGEST_PAUSE = 10;
        private final String id;
        private static final int ANGLED_START_DX = -11;
        private static final int ANGLED_BESIDE_DZ = -2;
        private static final int ANGLED_OWNER_TO_DX = 12;
        private static final int SIDEWAYS_TICKS_AT_THE_FACE = 3;
        /** Met at an angle: the owner walks on steadily, and the companion starts 2 blocks beside the lane. */
        private final boolean angled;
        private double lastZ = Double.NaN;
        private int slidingTicks;
        /** Where z was when it was first held at the face: how near the cell edge at dz -0.5 it came. */
        private double zAtTheFace = Double.NaN;
        private final List<Double> hopGains = new ArrayList<>();
        private double lastX = Double.NaN;
        private int firstProgressAt = -1;
        private int run;
        private int longestPause;
        private int longestPauseEndsAt = -1;

        HopsUpWithoutALongPause(String id, boolean angled) {
            this.id = id;
            this.angled = angled;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public String claim() {
            return "Its owner up a one-block step" + (angled ? ", walking on steadily with the companion starting 2"
                    + " blocks beside their lane and meeting the step at an angle," : ", the demo companion")
                    + " hops up it and never makes less than 0.003 blocks of progress across for more than 10 ticks in a"
                    + " row on the way";
        }

        @Override
        public int timeoutTicks() {
            return OWNER_MOVES_AT + ON_TOP_WITHIN;
        }

        @Override
        public void start(Arena arena) {
            for (int dx = STEP_DX; dx <= 15; dx++) {
                for (int dz = -6; dz <= 6; dz++) {
                    arena.block(dx, 1, dz, Material.STONE);
                }
            }
            if (angled) {
                startCompanion(arena, ANGLED_START_DX, ANGLED_BESIDE_DZ);
            } else {
                startCompanion(arena, OWNER_START_DX, 0);
            }
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == OWNER_MOVES_AT) {
                owner.moveTo(angled ? arena.at(ANGLED_START_DX, 0, 90.0F) : arena.at(4, 0, 90.0F).add(0.0, 1.0, 0.0));
            } else if (angled && tick > OWNER_MOVES_AT) {
                walkTheOwner(arena);
            }
            watch(arena, tick);
            double x = body().getLocation().getX();
            double z = body().getLocation().getZ();
            if (tick > OWNER_MOVES_AT && !Double.isNaN(lastX)) {
                noteGain(tick, x - lastX);
                boolean pressed = x - lastX < NO_PROGRESS && Math.abs(z - lastZ) > NO_PROGRESS && body().isOnGround();
                slidingTicks += firstProgressAt >= 0 && pressed ? 1 : 0;
                zAtTheFace = Double.isNaN(zAtTheFace) && slidingTicks > 0 ? z - arena.z(0) : zAtTheFace;
            }
            lastX = x;
            lastZ = z;
            boolean onTop = firstProgressAt >= 0 && body().isOnGround()
                    && body().getLocation().getY() >= arena.at(0, 0, 0.0F).getY() + 1.0;
            if (!onTop) {
                return null;
            }
            boolean happened = !angled || slidingTicks >= SIDEWAYS_TICKS_AT_THE_FACE && !wentRound;
            if (!happened) {
                return Outcome.fail(Checks.fmt("the scene did not happen: %d ticks at the step with under 0.003 across and over"
                        + " 0.003 sideways (at least %d), z at the face %.2f, went round %b (no); on top at tick %d; %s",
                        slidingTicks, SIDEWAYS_TICKS_AT_THE_FACE, zAtTheFace, wentRound, tick, figures()));
            }
            return verdict(longestPause <= LONGEST_PAUSE, Checks.fmt("on top of the step at tick %d; %d ticks pressed on the"
                    + " face and drifting sideways, z at the face %.2f (the cell edge is at -0.5); %s", tick, slidingTicks,
                    zAtTheFace, figures()));
        }

        /** A walking player's step along +X on the floor below, up on the step's level from its face on. */
        private void walkTheOwner(Arena arena) {
            Location at = owner.location();
            float friction = at.clone().subtract(0.0, 0.5, 0.0).getBlock().getType().getSlipperiness();
            double x = Math.min(at.getX() + walkingPlayerStep(friction), arena.x(ANGLED_OWNER_TO_DX));
            double y = arena.at(0, 0, 0.0F).getY() + (x >= arena.x(STEP_DX) - 0.5 ? 1.0 : 0.0);
            owner.moveTo(new Location(at.getWorld(), x, y, at.getZ(), Arena.FACING_PLUS_X, 0.0F));
        }

        private void noteGain(int tick, double gain) {
            if (firstProgressAt < 0) {
                if (gain < NO_PROGRESS) {
                    return;
                }
                firstProgressAt = tick;
            }
            hopGains.add(gain);
            run = gain < NO_PROGRESS ? run + 1 : 0;
            if (run > longestPause) {
                longestPause = run;
                longestPauseEndsAt = tick;
            }
        }

        private String figures() {
            List<String> each = new ArrayList<>();
            hopGains.forEach(gain -> each.add(Checks.fmt("%.3f", gain)));
            return Checks.fmt("longest pause %d ticks (ending at tick %d), at most %d allowed; owner moved at tick %d, first progress"
                            + " at tick %d; progress across each tick: [%s]; %s", longestPause, longestPauseEndsAt, LONGEST_PAUSE,
                    OWNER_MOVES_AT, firstProgressAt, String.join(" ", each), watched());
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail(Checks.fmt("never stood on top of the step: at %s; %s", where(arena), figures()));
        }
    }

    /**
     * MOV-09, "Lead it across water two blocks deep: it stays afloat and keeps following". The arena's floor is raised
     * two blocks of stone everywhere but a pool from dx -2 to dx 6, two blocks of water deep across the whole width,
     * walled at its sides two blocks higher than the banks, so there is no dry way round it; under open sky. Its owner
     * is moved in one step, as {@code hunger_swim_cost} moves its owner, from the near bank to dx 12 on the far one; it
     * is not walked. The water's surface is the top water block's own
     * height, 8/9 of a block (a source with no water over it, {@code FlowingFluid.getOwnHeight}); the pool's floor is
     * 1.889 under it. It crosses in the water: in it for at least 30 ticks while over the pool. Afloat: its feet are
     * never more than 1.0 block under the surface for more than 10 ticks in a row, its air never leaves its maximum, its
     * health never falls and its log has no "took" line (chosen from five measured runs: in the water 58 ticks, at most
     * 0.746 under, air 300 of 300, health 20.0 throughout). Keeps following: it gets to the far bank within the stop
     * distance of its owner.
     *
     * @platform.paper afloat-air: LivingEntity#getRemainingAir and #getMaximumAir. Tested headless.
     */
    private static final class AfloatInWaterTwoDeep extends ScriptedCompanionCheck {
        private static final int POOL_FROM_DX = -2;
        private static final int POOL_TO_DX = 6;
        private static final int LAND_DY = 2;
        private static final double SURFACE_IN_TOP_BLOCK = 8.0 / 9.0;
        private static final double DEEPEST_FOR_LONG = 1.0;
        private static final int LONGEST_UNDER = 10;
        private static final int LEAST_IN_WATER = 30;
        private static final int WALL_ABOVE_BANK = 2;
        private static final int OWNER_MOVES_AT = 20;
        private static final int OWNER_TO_DX = 12;
        private static final int ARRIVE_WITHIN = 500;
        private static final int AFTER_ARRIVAL = 20;
        private double surfaceY;
        private double deepest = Double.NEGATIVE_INFINITY;
        private int runUnder;
        private int longestUnder;
        private int inWaterTicks;
        private int leastAir = Integer.MAX_VALUE;
        private int maxAir;
        private double healthBefore = Double.NaN;
        private double lastHealth = Double.NaN;
        private int healthFalls;
        private int arrivedAt = -1;
        private int heardBefore;

        @Override
        public String id() {
            return "follow_across_water_two_deep_afloat";
        }

        @Override
        public String claim() {
            return "Led across water two blocks deep with no dry way round, the demo companion crosses in the water and gets to its"
                    + " owner on the far bank, its feet never more than 1.0 block under the surface for more than 10 ticks, its air"
                    + " and health never down, and no took line";
        }

        @Override
        public int timeoutTicks() {
            return OWNER_MOVES_AT + ARRIVE_WITHIN;
        }

        @Override
        public void start(Arena arena) {
            arena.openToTheSky();
            for (int dx = -15; dx <= 15; dx++) {
                for (int dz = -6; dz <= 6; dz++) {
                    boolean pool = dx >= POOL_FROM_DX && dx <= POOL_TO_DX && Math.abs(dz) < 6;
                    for (int dy = 1; dy <= LAND_DY; dy++) {
                        arena.block(dx, dy, dz, pool ? Material.WATER : Material.STONE);
                    }
                }
            }
            for (int dx = POOL_FROM_DX; dx <= POOL_TO_DX; dx++) {
                for (int dy = LAND_DY + 1; dy <= LAND_DY + WALL_ABOVE_BANK; dy++) {
                    arena.block(dx, dy, -6, Material.STONE);
                    arena.block(dx, dy, 6, Material.STONE);
                }
            }
            surfaceY = Arena.FLOOR_Y + LAND_DY + SURFACE_IN_TOP_BLOCK;
            startCompanion(arena.at(OWNER_DX, 0, Arena.FACING_PLUS_X).add(0.0, LAND_DY, 0.0));
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == OWNER_MOVES_AT) {
                healthBefore = body().getHealth();
                lastHealth = healthBefore;
                heardBefore = said.size();
                owner.moveTo(arena.at(OWNER_TO_DX, 0, Arena.FACING_PLUS_X).add(0.0, LAND_DY, 0.0));
            }
            if (tick < OWNER_MOVES_AT) {
                return null;
            }
            Location at = body().getLocation();
            double depth = surfaceY - at.getY();
            boolean overThePool = at.getX() > arena.x(POOL_FROM_DX) - 0.5 && at.getX() < arena.x(POOL_TO_DX) + 0.5;
            deepest = overThePool ? Math.max(deepest, depth) : deepest;
            runUnder = overThePool && depth > DEEPEST_FOR_LONG ? runUnder + 1 : 0;
            longestUnder = Math.max(longestUnder, runUnder);
            inWaterTicks += overThePool && body().isInWater() ? 1 : 0;
            leastAir = Math.min(leastAir, body().getRemainingAir());
            maxAir = body().getMaximumAir();
            healthFalls += body().getHealth() < lastHealth ? 1 : 0;
            lastHealth = body().getHealth();
            boolean onTheFarBank = at.getX() > arena.x(POOL_TO_DX) + 0.5 && body().isOnGround();
            if (arrivedAt < 0 && onTheFarBank && FollowSteering.horizontalDistance(at, owner.location()) <= FollowSteering.STOP_DISTANCE) {
                arrivedAt = tick;
            }
            if (arrivedAt < 0 || tick < arrivedAt + AFTER_ARRIVAL) {
                return null;
            }
            int took = took().size();
            return verdict(inWaterTicks >= LEAST_IN_WATER && longestUnder <= LONGEST_UNDER && leastAir == maxAir && healthFalls == 0
                    && took == 0,
                    Checks.fmt("arrived on the far bank at tick %d; %s", arrivedAt, figures()));
        }

        private List<String> took() {
            List<String> took = new ArrayList<>();
            for (String line : said.subList(Math.min(heardBefore, said.size()), said.size())) {
                if (line.startsWith(HealthWatch.TOOK_PREFIX)) {
                    took.add(line);
                }
            }
            return took;
        }

        private String figures() {
            return Checks.fmt("lowest feet %.3f blocks under the surface; longest run more than %.1f under: %d ticks, at most %d allowed;"
                            + " air least %d of %d; health before %.1f, now %.1f, ticks it fell %d; took lines %s; in the water %d"
                            + " ticks over the pool, at least %d asked", deepest, DEEPEST_FOR_LONG, longestUnder, LONGEST_UNDER, leastAir, maxAir, healthBefore,
                    body().getHealth(), healthFalls, took(), inWaterTicks, LEAST_IN_WATER);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            Location at = body().getLocation();
            return Outcome.fail(Checks.fmt("never got to the far bank within the stop distance: at (%.2f, %.2f, y %.3f); %s; log: %s",
                    at.getX() - arena.x(0), at.getZ() - arena.z(0), at.getY(), figures(), log()));
        }
    }

    /**
     * MOV-19, "When you stop, they slide on: they come to rest plainly later, and nearer to you, than on the stone". Two
     * lanes in one arena, each an owner walked from dx -10 to dx 9 ({@link WalkedOwnerLane}) with their companion behind
     * them: the lane at dz -3 on ice from dx -15 to dx 8, so a strip of 23 blocks ends at solid ground and its owner
     * stops half a block past its end, so that they do not slide; the lane at dz 3 on stone throughout. On ice the
     * companion comes to rest at least 20 ticks later and at least 1.0 block nearer its owner than on stone: a second and
     * a block (chosen from five measured runs, each 37 ticks later and 1.378 blocks nearer). The scene held: the ice
     * lane's companion comes to rest on ice, the stone lane's on stone.
     */
    private static final class SlidesOnIce implements Check {
        private static final int START_DX = -10;
        private static final int STRIP_TO_DX = 8;
        private static final int STOP_DX = 9;
        private static final double ICE_LANE_DZ = -3;
        private static final double STONE_LANE_DZ = 3;
        private static final int LATER_BY = 20;
        private static final double NEARER_BY = 1.0;
        private WalkedOwnerLane ice;
        private WalkedOwnerLane stone;

        @Override
        public String id() {
            return "follow_slides_on_ice_rests_later_and_nearer";
        }

        @Override
        public String claim() {
            return "Behind an owner walked at a walking player's pace who stops, the demo companion comes to rest at least 20 ticks"
                    + " later and at least 1.0 block nearer them on ice than on stone";
        }

        @Override
        public int timeoutTicks() {
            return WalkedOwnerLane.WALK_FROM + 200 + WalkedOwnerLane.WATCH_AFTER_STOP;
        }

        @Override
        public void start(Arena arena) {
            for (int dx = -15; dx <= STRIP_TO_DX; dx++) {
                for (int dz = -6; dz <= -1; dz++) {
                    arena.block(dx, 0, dz, Material.ICE);
                }
            }
            ice = new WalkedOwnerLane(arena, START_DX, ICE_LANE_DZ, STOP_DX);
            stone = new WalkedOwnerLane(arena, START_DX, STONE_LANE_DZ, STOP_DX);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            ice.tick(tick);
            stone.tick(tick);
            if (!ice.watched(tick) || !stone.watched(tick)) {
                return null;
            }
            int later = ice.restTick() - stone.restTick();
            double nearer = stone.gap() - ice.gap();
            String detail = Checks.fmt("on ice at rest %d ticks later (at least %d) and %.3f blocks nearer (at least %.1f); ice: %s;"
                    + " stone: %s", later, LATER_BY, nearer, NEARER_BY, ice.describe(), stone.describe());
            boolean sceneHeld = ice.floorUnderTheCompanion().equals(Material.ICE.name())
                    && stone.floorUnderTheCompanion().equals(Material.STONE.name());
            return ScriptedCompanionCheck.verdict(ice.cameToRest() && stone.cameToRest() && sceneHeld && later >= LATER_BY
                    && nearer >= NEARER_BY, detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("timed out; ice: " + ice.describe() + "; stone: " + stone.describe());
        }
    }
}
