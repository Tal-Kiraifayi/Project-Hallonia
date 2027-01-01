package dev.hallonia.spike;

import static dev.hallonia.spike.CheckAnswers.fmt;

import dev.hallonia.spike.core.CompanionSession;
import dev.hallonia.spike.core.HeldBodies;
import dev.hallonia.spike.core.HorizontalDistance;
import dev.hallonia.spike.core.Owner;
import dev.hallonia.spike.core.Position;
import dev.hallonia.spike.core.SessionCompanion;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Following through deep water and over ice in the mod's session, each in its own arena: two proof cases of the body
 * test plan, with the names, the scenes and the bounds of the Paper plugin's {@code FollowProofChecks}, written out
 * here. Every pool and strip of ice is conjured by command; the owner is a place the check moves.
 */
final class FollowWaterAndIceChecks {
    private static final BlockState STONE = Blocks.STONE.defaultBlockState();

    private FollowWaterAndIceChecks() {
    }

    static List<Check> all(HeldBodies held) {
        return List.of(new AfloatInWaterTwoDeep(held), new SlidesOnIce(held));
    }

    /**
     * MOV-09, "Lead it across water two blocks deep: it stays afloat and keeps following". The floor is raised two
     * blocks of stone everywhere but a pool from dx -2 to dx 6, two blocks of water deep across the whole width,
     * walled at its sides two blocks higher than the banks, so there is no dry way round it; no roof. The owner is
     * moved in one step to dx 12 on the far bank. The water's surface is 8/9 of a block up in the top one. It is in
     * the water for at least 30 ticks over the pool; its feet are never more than 1.0 block under the surface for more
     * than 10 ticks in a row, its air never leaves its maximum and its health never falls; it gets to the far bank
     * within the stop distance of its owner.
     *
     * @platform.neoforge afloat-air: Entity#getAirSupply and #getMaxAirSupply. Tested headless by this check
     *     (GitHub run 53073703827: least air 300 of 300, health never fell).
     */
    private static final class AfloatInWaterTwoDeep extends FollowChecks.Following {
        private static final int POOL_FROM_DX = -2;
        private static final int POOL_TO_DX = 6;
        private static final int LAND_DY = 2;
        private static final int WALL_ABOVE_BANK = 2;
        private static final double SURFACE_Y = Arena.FLOOR_Y + LAND_DY + 8.0 / 9.0;
        private static final double DEEPEST_FOR_LONG = 1.0;
        private static final int LONGEST_UNDER = 10;
        private static final int LEAST_IN_WATER = 30;
        private static final int OWNER_TO_DX = 12;
        private static final int ARRIVE_WITHIN = 500;
        private static final int AFTER_ARRIVAL = 20;
        private double deepest;
        private int runUnder;
        private int longestUnder;
        private int inWaterTicks;
        private int leastAir = Integer.MAX_VALUE;
        private float lastHealth;
        private int healthFalls;
        private int onTheFarBankAt = -1;

        AfloatInWaterTwoDeep(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "follow_across_water_two_deep_afloat";
        }

        @Override
        public String claim() {
            return "Led across water two blocks deep with no dry way round, the companion crosses in the water and gets"
                    + " to its owner on the far bank, its feet never more than 1.0 block under the surface for more"
                    + " than 10 ticks, its air and health never down";
        }

        @Override
        public int timeoutTicks() {
            return OWNER_MOVES_AT + ARRIVE_WITHIN;
        }

        @Override
        void build(Arena arena) {
            BlockState air = Blocks.AIR.defaultBlockState();
            for (int dx = -Arena.HALF_LENGTH; dx <= Arena.HALF_LENGTH; dx++) {
                for (int dz = -Arena.HALF_WIDTH; dz <= Arena.HALF_WIDTH; dz++) {
                    boolean side = Math.abs(dz) == Arena.HALF_WIDTH;
                    boolean alongThePool = dx >= POOL_FROM_DX && dx <= POOL_TO_DX;
                    for (int dy = 1; dy <= LAND_DY; dy++) {
                        arena.block(dx, dy, dz, alongThePool && !side ? Blocks.WATER.defaultBlockState() : STONE);
                    }
                    for (int dy = LAND_DY + 1; dy <= Arena.ROOF_DY; dy++) {
                        boolean wall = alongThePool && side && dy <= LAND_DY + WALL_ABOVE_BANK;
                        arena.block(dx, dy, dz, wall ? STONE : air);
                    }
                }
            }
        }

        @Override
        Position ownerJoinsAt(Arena arena) {
            return new Position(OVERWORLD, arena.x(OWNER_START_DX), FEET + LAND_DY, arena.z(0));
        }

        @Override
        void script(Arena arena, int tick) {
            if (tick == OWNER_MOVES_AT) {
                lastHealth = body().getHealth();
                moveOwner(arena, OWNER_TO_DX, LAND_DY, 0);
            }
        }

        @Override
        Outcome observe(Arena arena, int tick) {
            if (tick < OWNER_MOVES_AT) {
                return null;
            }
            watchTheWater(arena);
            boolean overTheFarBank = body().getX() > arena.x(POOL_TO_DX) + 0.5 && body().onGround();
            if (onTheFarBankAt < 0 && overTheFarBank && gap() <= FollowChecks.STOP) {
                onTheFarBankAt = tick;
            }
            if (onTheFarBankAt < 0 || tick < onTheFarBankAt + AFTER_ARRIVAL) {
                return null;
            }
            answers.record(fmt("on the far bank within %.1f blocks of its owner %d ticks after they moved; %s",
                    FollowChecks.STOP, onTheFarBankAt - OWNER_MOVES_AT, figures()), inWaterTicks >= LEAST_IN_WATER
                    && longestUnder <= LONGEST_UNDER && leastAir == body().getMaxAirSupply() && healthFalls == 0
                    && toldSinceTheWelcome().isEmpty());
            return finish(arena.level);
        }

        private void watchTheWater(Arena arena) {
            double x = body().getX();
            boolean overThePool = x > arena.x(POOL_FROM_DX) - 0.5 && x < arena.x(POOL_TO_DX) + 0.5;
            double depth = SURFACE_Y - body().getY();
            deepest = overThePool ? Math.max(deepest, depth) : deepest;
            runUnder = overThePool && depth > DEEPEST_FOR_LONG ? runUnder + 1 : 0;
            longestUnder = Math.max(longestUnder, runUnder);
            inWaterTicks += overThePool && body().isInWater() ? 1 : 0;
            leastAir = Math.min(leastAir, body().getAirSupply());
            healthFalls += body().getHealth() < lastHealth ? 1 : 0;
            lastHealth = body().getHealth();
        }

        private String figures() {
            return fmt("in the water %d ticks (at least %d); lowest feet %.3f blocks under the surface; longest run"
                    + " more than %.1f under: %d ticks (at most %d); least air %d (%d); health fell %d times (0); told"
                    + " after the welcome %s (none)", inWaterTicks, LEAST_IN_WATER, deepest, DEEPEST_FOR_LONG,
                    longestUnder, LONGEST_UNDER, leastAir, body().getMaxAirSupply(), healthFalls,
                    toldSinceTheWelcome());
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            answers.note(figures());
            return super.onTimeout(arena);
        }
    }

    /**
     * MOV-19, "When you stop, they slide on: they come to rest plainly later, and nearer to you, than on the stone".
     * Two owners walked from dx -10 to dx 9, each with their companion: the lane at dz -3 on ice from dx -15 to dx 8,
     * so that the owner stops past its end and does not slide; the lane at dz 3 on stone throughout. On ice the
     * companion comes to rest at least 20 ticks later and at least 1.0 block nearer its owner than on stone. The scene
     * held: the ice lane's companion rests on ice, the stone lane's on stone.
     */
    private static final class SlidesOnIce extends SessionCheck {
        private static final int ICE_TO_DX = 8;
        private static final int LATER_BY = 20;
        private static final double NEARER_BY = 1.0;
        private CompanionSession<Owner, SessionCompanion<MannequinBody>> session;
        private Lane ice;
        private Lane stone;

        SlidesOnIce(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "follow_slides_on_ice_rests_later_and_nearer";
        }

        @Override
        public String claim() {
            return "Behind an owner walked at a walking player's pace who stops, the companion comes to rest at least"
                    + " 20 ticks later and at least 1.0 block nearer them on ice than on stone";
        }

        @Override
        public int timeoutTicks() {
            return Lane.WALK_FROM + 200 + Lane.WATCH;
        }

        @Override
        Outcome step(Arena arena, int tick) {
            if (tick == 1) {
                for (int dx = -Arena.HALF_LENGTH; dx <= ICE_TO_DX; dx++) {
                    for (int dz = -Arena.HALF_WIDTH; dz <= -1; dz++) {
                        arena.block(dx, 0, dz, Blocks.ICE.defaultBlockState());
                    }
                }
                session = session(arena.level.getServer());
                ice = join(arena, "ice lane", -3);
                stone = join(arena, "stone lane", 3);
                if (made.size() != 2) {
                    answers.cannotStage(fmt("%d bodies made by the two joins, lines %s", made.size(), lines));
                    return finish(arena.level);
                }
                return null;
            }
            ice.walkTheOwner(tick);
            stone.walkTheOwner(tick);
            session.tick();
            ice.observe(tick);
            stone.observe(tick);
            if (!ice.isWatched(tick) || !stone.isWatched(tick)) {
                return null;
            }
            judge();
            return finish(arena.level);
        }

        private Lane join(Arena arena, String name, int dz) {
            UUID id = idOf(name);
            CheckOwner owner = ownerAt(arena, Lane.START_DX, dz);
            session.joined(id, owner);
            return new Lane(arena, dz, owner, bodyOf(session, id).map(MannequinBody::mannequin).orElse(null));
        }

        private void judge() {
            int later = ice.restTick() - stone.restTick();
            double nearer = stone.gap() - ice.gap();
            answers.record(fmt("on ice at rest %d ticks later (at least %d) and %.3f blocks nearer (at least %.1f)",
                    later, LATER_BY, nearer, NEARER_BY), later >= LATER_BY && nearer >= NEARER_BY);
            judge("ice", ice, Blocks.ICE);
            judge("stone", stone, Blocks.STONE);
        }

        private void judge(String which, Lane lane, Block floor) {
            answers.record(fmt("%s lane: %s, at rest on %s", which, lane.describe(), lane.floorUnderTheBody()),
                    lane.cameToRest() && lane.floorUnderTheBody() == floor);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            answers.record(fmt("timed out; ice lane: %s; stone lane: %s", ice.describe(), stone.describe()), false);
            return finish(arena.level);
        }
    }

    /** One owner walked along +X at a walking player's pace for the floor under them, and their companion's rest. */
    private static final class Lane {
        static final int START_DX = -10;
        static final int STOP_DX = 9;
        static final int WALK_FROM = 20;
        static final int WATCH = 120;
        private static final int STILL_AT_THE_END = 20;
        private final Arena arena;
        private final int dz;
        private final SessionCheck.CheckOwner owner;
        private final Mannequin body;
        private final List<Double> movesAfterStop = new ArrayList<>();
        private double ownerDx = START_DX;
        private int stoppedAt = -1;
        private double lastX = Double.NaN;
        private double lastZ = Double.NaN;

        Lane(Arena arena, int dz, SessionCheck.CheckOwner owner, Mannequin body) {
            this.arena = arena;
            this.dz = dz;
            this.owner = owner;
            this.body = body;
        }

        void walkTheOwner(int tick) {
            if (tick < WALK_FROM || stoppedAt >= 0) {
                return;
            }
            float friction = floorUnder(arena.x(ownerDx), SessionCheck.FEET, arena.z(dz)).getFriction();
            ownerDx = Math.min(ownerDx + FollowChecks.walkingPlayerStep(friction), STOP_DX);
            owner.moveTo(new Position(SessionCheck.OVERWORLD, arena.x(ownerDx), SessionCheck.FEET, arena.z(dz)));
            if (ownerDx >= STOP_DX) {
                stoppedAt = tick;
            }
        }

        void observe(int tick) {
            if (stoppedAt >= 0 && tick > stoppedAt) {
                movesAfterStop.add(HorizontalDistance.between(lastX, lastZ, body.getX(), body.getZ()));
            }
            lastX = body.getX();
            lastZ = body.getZ();
        }

        boolean isWatched(int tick) {
            return stoppedAt >= 0 && tick >= stoppedAt + WATCH;
        }

        /** The first tick, counted from the owner's stop, from which it makes no progress for the rest of the watch. */
        int restTick() {
            int lastMoving = -1;
            for (int i = 0; i < movesAfterStop.size(); i++) {
                lastMoving = movesAfterStop.get(i) >= FollowChecks.NO_PROGRESS ? i : lastMoving;
            }
            return lastMoving + 2; // move i was seen on the tick i + 1 after the stop
        }

        boolean cameToRest() {
            return movesAfterStop.size() >= WATCH && restTick() <= WATCH - STILL_AT_THE_END + 1;
        }

        double gap() {
            return HorizontalDistance.between(body.getX(), body.getZ(), arena.x(ownerDx), arena.z(dz));
        }

        Block floorUnderTheBody() {
            return floorUnder(body.getX(), body.getY(), body.getZ());
        }

        private Block floorUnder(double x, double y, double z) {
            return arena.level.getBlockState(BlockPos.containing(x, y - 0.5, z)).getBlock();
        }

        String describe() {
            return fmt("rest tick %d after its owner stopped (at most %d), rest gap %.3f", restTick(),
                    WATCH - STILL_AT_THE_END + 1, gap());
        }
    }
}
