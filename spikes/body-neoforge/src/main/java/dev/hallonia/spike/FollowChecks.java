package dev.hallonia.spike;

import static dev.hallonia.spike.CheckAnswers.fmt;

import dev.hallonia.spike.core.CompanionSession;
import dev.hallonia.spike.core.HeldBodies;
import dev.hallonia.spike.core.HorizontalDistance;
import dev.hallonia.spike.core.Position;
import dev.hallonia.spike.core.SessionCompanion;
import dev.hallonia.spike.core.Stance;
import dev.hallonia.spike.core.Steering;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Following and holding in the mod's session, each in its own arena: the body the mod makes, walked by the game's own
 * movement input, on the way the core finds. The checks named {@code follow_} have the names, the scenes and the
 * bounds of the Paper plugin's (its {@code WayRoundChecks} and {@code FollowProofChecks}), written out here; the two
 * named {@code session_} are the mod's own, for the input a body keeps until it is taken away. The owner is a place
 * the check moves, and every block is conjured by command.
 */
final class FollowChecks {
    /** Less than this across in a tick is no progress: the steering's own "blocked" figure. */
    static final double NO_PROGRESS = 0.003;
    /** What following's stop distance is to be, written here and not read from the steering. */
    static final double STOP = 3.0;
    private static final BlockState FENCE = Blocks.OAK_FENCE.defaultBlockState();
    private static final BlockState STONE = Blocks.STONE.defaultBlockState();

    private FollowChecks() {
    }

    static List<Check> all(HeldBodies held) {
        return List.of(
                new FollowsAWalkedOwner(held),
                new JumpsAStep(held),
                new HopsUpAStepMetAtAnAngle(held),
                new RoundFencedYard(held),
                new NoWayWaits(held),
                new HoldStays(held),
                new LetsGoWhenFollowingThrows(held));
    }

    /**
     * How far a walking player moves in a tick on ground of this friction, at their pace: a push of
     * {@code 0.1 * 0.98 * (0.21600002 / f^3)}, kept at {@code 0.91 * f} a tick. The game's numbers; on stone (0.6)
     * 0.2159, on ice (0.98) 0.2079.
     */
    static double walkingPlayerStep(float friction) {
        return 0.1 * 0.98 * (0.21600002F / (friction * friction * friction)) / (1.0 - 0.91 * friction);
    }

    /**
     * A companion with its owner, watched each tick: when it left the ground, whether it went round or had no way, and
     * when it first stood within the stop distance of its owner. The owner joins on the check's first tick and the
     * companion appears 2 blocks from them along +X. From then on the session is ticked first and looked at after.
     */
    abstract static class Following extends SessionCheck {
        static final int OWNER_START_DX = -7;
        static final int OWNER_MOVES_AT = 20;
        /** Jumps are counted from here: the body is put on the floor on its first tick and has settled by then. */
        private static final int WATCH_FROM = 10;
        final UUID id = idOf(id());
        CompanionSession<ModOwner, SessionCompanion<MannequinBody>> session;
        CheckOwner owner;
        /** Where the check put the owner: read here and not asked of the owner, who may be made to throw. */
        private Position ownerStands;
        int jumps;
        boolean wentRound;
        int noWayTicks;
        int arrivedAt = -1;
        /** How many bodies the check has staged: one, unless its owner leaves and joins again. */
        int bodies = 1;
        private boolean wasOnGround = true;

        Following(HeldBodies held) {
            super(held);
        }

        /** The blocks of the scene, before the owner joins. */
        void build(Arena arena) {
        }

        /** Where the owner joins. */
        Position ownerJoinsAt(Arena arena) {
            return new Position(OVERWORLD, arena.x(OWNER_START_DX), FEET, arena.z(0));
        }

        /** What the owner and the world do before the session's tick. */
        abstract void script(Arena arena, int tick);

        /** What is seen after the session's tick: an outcome to finish, or null to go on. */
        abstract Outcome observe(Arena arena, int tick);

        @Override
        final Outcome step(Arena arena, int tick) {
            if (tick == 1) {
                build(arena);
                session = session(arena.level.getServer());
                ownerStands = ownerJoinsAt(arena);
                owner = new CheckOwner(ownerStands, lines);
                session.joined(id, owner);
                if (made.size() != 1) {
                    answers.cannotStage(fmt("%d bodies made by the join, lines %s", made.size(), lines));
                    return finish(arena.level);
                }
                return null;
            }
            script(arena, tick);
            session.tick();
            if (made.size() != bodies) {
                answers.cannotStage(fmt("%d bodies made by tick %d, lines %s", made.size(), tick, lines));
                return finish(arena.level);
            }
            watch(tick);
            return observe(arena, tick);
        }

        private void watch(int tick) {
            if (tick < WATCH_FROM || !session.hasCompanion(id)) {
                return;
            }
            boolean onGround = body().onGround();
            jumps += wasOnGround && !onGround ? 1 : 0;
            wasOnGround = onGround;
            wentRound |= steering().isGoingRound();
            noWayTicks += steering().hasNoWay() ? 1 : 0;
        }

        /** Notes the first tick after {@code since} that it stands within the stop distance of its owner. */
        void noteArrival(int tick, int since) {
            if (tick > since && arrivedAt < 0 && gap() <= STOP) {
                arrivedAt = tick;
            }
        }

        Mannequin body() {
            return made.getLast().mannequin();
        }

        SessionCompanion<MannequinBody> companion() {
            return session.companionOf(id).orElseThrow();
        }

        Steering steering() {
            return companion().steering().orElseThrow();
        }

        void moveOwner(Arena arena, double dx, double dy, double dz) {
            moveOwner(new Position(OVERWORLD, arena.x(dx), FEET + dy, arena.z(dz)));
        }

        void moveOwner(Position place) {
            ownerStands = place;
            owner.moveTo(place);
        }

        double gap() {
            return HorizontalDistance.between(body().getX(), body().getZ(), ownerStands.x(), ownerStands.z());
        }

        static double across(Vec3 from, Vec3 to) {
            return HorizontalDistance.between(from.x(), from.z(), to.x(), to.z());
        }

        /** What the owner was told after the welcome. */
        List<String> toldSinceTheWelcome() {
            List<String> told = owner.told();
            return told.subList(Math.min(1, told.size()), told.size());
        }

        String watched() {
            return fmt("jumps %d; went round %s; ticks with no way %d; told after the welcome %s", jumps,
                    yesNo(wentRound), noWayTicks, toldSinceTheWelcome());
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            answers.record(fmt("timed out at (%.2f, %.2f), %.2f blocks from its owner; %s; lines: %s",
                    body().getX() - arena.x(0), body().getZ() - arena.z(0), gap(), watched(), lines), false);
            return finish(arena.level);
        }
    }

    /**
     * MOV-01, "Walk 20 blocks, stop: it follows and stops about 3 blocks from you". On the arena's stone floor the
     * owner is walked from dx -11 to dx 9, past the companion, which stands at dx -9, then stops. In the 120 ticks
     * after, the companion comes to rest, still for the last 20 of them, between 1.5 and 3.0 blocks from its owner.
     *
     * @platform.neoforge walked-owner: The owner is a place the check moves; the floor's friction under them is read
     *     with Block#getFriction. Tested headless (GitHub run 53068089224).
     */
    private static final class FollowsAWalkedOwner extends Following {
        private static final int START_DX = -11;
        private static final int STOP_DX = 9;
        private static final int WATCH = 120;
        private static final int STILL_AT_THE_END = 20;
        private static final double NEAREST = 1.5;
        private double step;
        private double ownerDx = START_DX;
        private int stoppedAt = -1;
        private int lastMoved = -1;
        private Vec3 last;

        FollowsAWalkedOwner(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "follow_a_walked_owner_rests_near_them";
        }

        @Override
        public String claim() {
            return "Its owner walked 20 blocks at a walking player's pace and stopping, the companion follows and comes"
                    + " to rest between 1.5 and 3.0 blocks from them";
        }

        @Override
        public int timeoutTicks() {
            return OWNER_MOVES_AT + 200 + WATCH;
        }

        @Override
        Position ownerJoinsAt(Arena arena) {
            step = walkingPlayerStep(arena.level.getBlockState(arena.pos(0, 0, 0)).getBlock().getFriction());
            return new Position(OVERWORLD, arena.x(START_DX), FEET, arena.z(0));
        }

        @Override
        void script(Arena arena, int tick) {
            if (tick < OWNER_MOVES_AT || stoppedAt >= 0) {
                return;
            }
            ownerDx = Math.min(ownerDx + step, STOP_DX);
            moveOwner(arena, ownerDx, 0, 0);
            if (ownerDx >= STOP_DX) {
                stoppedAt = tick;
            }
        }

        @Override
        Outcome observe(Arena arena, int tick) {
            Vec3 here = body().position();
            double moved = last == null ? 0.0 : across(last, here);
            last = here;
            if (stoppedAt < 0) {
                return null;
            }
            if (moved >= NO_PROGRESS) {
                lastMoved = tick;
            }
            if (tick < stoppedAt + WATCH) {
                return null;
            }
            int still = tick - Math.max(lastMoved, stoppedAt);
            answers.record(fmt("still for the last %d ticks of %d after its owner stopped (at least %d)", still, WATCH,
                    STILL_AT_THE_END), still >= STILL_AT_THE_END);
            answers.record(fmt("rest gap %.3f (%.1f to %.1f)", gap(), NEAREST, STOP),
                    gap() >= NEAREST && gap() <= STOP);
            answers.note(watched());
            return finish(arena.level);
        }
    }

    /** A step one block high across the whole arena, the owner on top: it walks up to it and jumps it. */
    private static final class JumpsAStep extends Following {
        private static final int STEP_DX = -2;
        private static final int ARRIVE_WITHIN = 150;

        JumpsAStep(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "follow_jumps_a_step";
        }

        @Override
        public String claim() {
            return "Its owner up a one-block step, the companion jumps the step, never goes round, and stands within"
                    + " the stop distance of its owner";
        }

        @Override
        public int timeoutTicks() {
            return OWNER_MOVES_AT + ARRIVE_WITHIN;
        }

        @Override
        void build(Arena arena) {
            for (int dx = STEP_DX; dx <= Arena.HALF_LENGTH; dx++) {
                for (int dz = -Arena.HALF_WIDTH; dz <= Arena.HALF_WIDTH; dz++) {
                    arena.block(dx, 1, dz, STONE);
                }
            }
        }

        @Override
        void script(Arena arena, int tick) {
            if (tick == OWNER_MOVES_AT) {
                moveOwner(arena, 4, 1, 0);
            }
        }

        @Override
        Outcome observe(Arena arena, int tick) {
            noteArrival(tick, OWNER_MOVES_AT);
            if (arrivedAt < 0) {
                return null;
            }
            boolean onTop = body().getY() >= FEET + 1;
            answers.record(fmt("arrived %d ticks after its owner moved, on top of the step %s (yes); %s (at least 1,"
                    + " no, 0, none)", arrivedAt - OWNER_MOVES_AT, yesNo(onTop), watched()), onTop && jumps >= 1
                    && !wentRound && noWayTicks == 0 && toldSinceTheWelcome().isEmpty());
            return finish(arena.level);
        }
    }

    /**
     * MOV-05, "It hops up without stopping for long", the step met at an angle (HAL-DEF-44): the scene of a play
     * test. A one-block step across the arena from dx -2. The owner joins at dx -11, dz -2, the companion appearing
     * 2 blocks along +X of them, is put in the lane (dz 0), and walks on steadily along +X, a walking player's step a
     * tick. The companion, 2 blocks beside the lane, walks straight at them and reaches the step's face a little
     * beside the lane, where it is held while its z drifts towards the lane: more than 0.003 a tick sideways, under
     * 0.003 across. From
     * its first progress across (along +X) until it stands on top, its longest run of ticks with less than
     * {@link #NO_PROGRESS} across is at most 10, the bound of the Paper plugin's check of the same id. The check also
     * demands that the scene happened: at least 3 such ticks at the face and no way round; else it fails as "the scene
     * did not happen".
     */
    private static final class HopsUpAStepMetAtAnAngle extends Following {
        private static final int STEP_DX = -2;
        private static final int JOINS_DX = -11;
        private static final int BESIDE_DZ = -2;
        private static final int OWNER_WALKS_TO_DX = 12;
        private static final int ON_TOP_WITHIN = 150;
        private static final int LONGEST_PAUSE = 10;
        private static final int SIDEWAYS_TICKS_AT_THE_FACE = 3;
        private final List<String> gains = new ArrayList<>();
        private double step;
        private double ownerDx = JOINS_DX;
        private double lastX = Double.NaN;
        private double lastZ = Double.NaN;
        private int firstProgressAt = -1;
        private int run;
        private int longestPause;
        private int slidingTicks;
        /** Where z was when it was first held at the face: how near the cell edge at dz -0.5 it came. */
        private double zAtTheFace = Double.NaN;

        HopsUpAStepMetAtAnAngle(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "follow_hops_up_a_step_met_at_an_angle_without_a_long_pause";
        }

        @Override
        public String claim() {
            return "Its owner up a one-block step, walking on steadily with the companion starting 2 blocks beside"
                    + " their lane and meeting the step at an angle, it hops up it and never makes less than 0.003"
                    + " blocks of progress across for more than 10 ticks in a row on the way";
        }

        @Override
        public int timeoutTicks() {
            return OWNER_MOVES_AT + ON_TOP_WITHIN;
        }

        @Override
        void build(Arena arena) {
            for (int dx = STEP_DX; dx <= Arena.HALF_LENGTH; dx++) {
                for (int dz = -Arena.HALF_WIDTH; dz <= Arena.HALF_WIDTH; dz++) {
                    arena.block(dx, 1, dz, STONE);
                }
            }
        }

        @Override
        Position ownerJoinsAt(Arena arena) {
            step = walkingPlayerStep(arena.level.getBlockState(arena.pos(0, 0, 0)).getBlock().getFriction());
            return new Position(OVERWORLD, arena.x(JOINS_DX), FEET, arena.z(BESIDE_DZ));
        }

        @Override
        void script(Arena arena, int tick) {
            if (tick < OWNER_MOVES_AT) {
                return;
            }
            if (tick > OWNER_MOVES_AT) {
                ownerDx = Math.min(ownerDx + step, OWNER_WALKS_TO_DX);
            }
            moveOwner(arena, ownerDx, ownerDx >= STEP_DX - 0.5 ? 1 : 0, 0);
        }

        @Override
        Outcome observe(Arena arena, int tick) {
            double x = body().getX();
            double z = body().getZ();
            if (tick > OWNER_MOVES_AT && !Double.isNaN(lastX)) {
                noteGain(tick, x - lastX);
                boolean pressed = x - lastX < NO_PROGRESS && Math.abs(z - lastZ) > NO_PROGRESS && body().onGround();
                slidingTicks += firstProgressAt >= 0 && pressed ? 1 : 0;
                zAtTheFace = Double.isNaN(zAtTheFace) && slidingTicks > 0 ? z - arena.z(0) : zAtTheFace;
            }
            lastX = x;
            lastZ = z;
            boolean onTop = firstProgressAt >= 0 && body().onGround() && body().getY() >= FEET + 1;
            if (!onTop) {
                return null;
            }
            String figures = fmt("longest pause %d ticks, at most %d allowed; %d ticks pressed on the face and drifting"
                    + " sideways (at least %d), z at the face %.2f (the cell edge is at -0.5);"
                    + " first progress at tick %d; progress across each tick: [%s]; %s",
                    longestPause, LONGEST_PAUSE, slidingTicks, SIDEWAYS_TICKS_AT_THE_FACE, zAtTheFace, firstProgressAt,
                    String.join(" ", gains), watched());
            if (slidingTicks < SIDEWAYS_TICKS_AT_THE_FACE || wentRound) {
                answers.record(fmt("the scene did not happen: on top at tick %d; went round %s (no); %s", tick,
                        yesNo(wentRound), figures), false);
            } else {
                answers.record(fmt("on top of the step at tick %d; %s", tick, figures), longestPause <= LONGEST_PAUSE);
            }
            return finish(arena.level);
        }

        private void noteGain(int tick, double gain) {
            if (firstProgressAt < 0) {
                if (gain < NO_PROGRESS) {
                    return;
                }
                firstProgressAt = tick;
            }
            gains.add(fmt("%.3f", gain));
            run = gain < NO_PROGRESS ? run + 1 : 0;
            longestPause = Math.max(longestPause, run);
        }
    }

    /**
     * A yard against a house wall, fenced on its near side and its front, with a gap by the house on the far side. The
     * companion stands outside the near fence; the owner is moved in one step into the yard, 5 blocks from it with the
     * fence between. The floor is flat, so any time it is off the ground it has jumped.
     *
     * <pre>
     *   dz -6..-4   house: stone from the floor to the roof, dx -15 to 6
     *   dz -3..1    yard: near fence at dx -3, far fence at dx 6 from dz -1 (gap at dz -3 and -2)
     *   dz 2        front fence, dx -3 to 6
     *   companion at (-5, -3); owner moved from (-7, -3) to (0, -3)
     * </pre>
     */
    private static final class RoundFencedYard extends Following {
        private static final int YARD_DZ = -3;
        /** About 30 blocks round at a walk of 4.3 blocks a second is 140 ticks; this allows twice that. */
        private static final int ARRIVE_WITHIN = 300;
        private static final int STAYS_FOR = 20;

        RoundFencedYard(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "follow_round_fenced_yard";
        }

        @Override
        public String claim() {
            return "Its owner gone round a fenced yard and in at the far side, the companion follows them round and"
                    + " stands within the stop distance of them, and never jumps at the fence";
        }

        @Override
        public int timeoutTicks() {
            return OWNER_MOVES_AT + ARRIVE_WITHIN + STAYS_FOR;
        }

        @Override
        void build(Arena arena) {
            for (int dx = -15; dx <= 6; dx++) {
                for (int dz = -6; dz <= -4; dz++) {
                    for (int dy = 1; dy < Arena.ROOF_DY; dy++) {
                        arena.block(dx, dy, dz, STONE);
                    }
                }
            }
            for (int dz = -3; dz <= 2; dz++) {
                arena.block(-3, 1, dz, FENCE);
            }
            for (int dx = -3; dx <= 6; dx++) {
                arena.block(dx, 1, 2, FENCE);
            }
            for (int dz = -1; dz <= 2; dz++) {
                arena.block(6, 1, dz, FENCE);
            }
        }

        @Override
        Position ownerJoinsAt(Arena arena) {
            return new Position(OVERWORLD, arena.x(OWNER_START_DX), FEET, arena.z(YARD_DZ));
        }

        @Override
        void script(Arena arena, int tick) {
            if (tick == OWNER_MOVES_AT) {
                moveOwner(arena, 0, 0, YARD_DZ);
            }
        }

        @Override
        Outcome observe(Arena arena, int tick) {
            noteArrival(tick, OWNER_MOVES_AT);
            if (arrivedAt < 0 || tick < arrivedAt + STAYS_FOR) {
                return null;
            }
            double dx = body().getX() - arena.x(0);
            double dz = body().getZ() - arena.z(0);
            boolean inTheYard = dx > -2.5 && dx < 5.5 && dz > -3.5 && dz < 1.5;
            int took = arrivedAt - OWNER_MOVES_AT;
            answers.record(fmt("arrived %d ticks after its owner moved (at most %d); %d ticks later %.2f blocks from"
                    + " them (at most %.1f), in the yard %s (yes)", took, ARRIVE_WITHIN, STAYS_FOR, gap(), STOP + 0.5,
                    yesNo(inTheYard)), took <= ARRIVE_WITHIN && gap() <= STOP + 0.5 && inTheYard);
            answers.record(fmt("%s (0, yes, not judged, none)", watched()), jumps == 0 && wentRound
                    && toldSinceTheWelcome().isEmpty());
            return finish(arena.level);
        }
    }

    /**
     * Penned in by fences on all sides, one block round it, with its owner walked off: it has no way. It stands, does
     * not jump, and its owner is told once, also when they move again and it looks again. One fence is then taken out,
     * and it comes. Penned in again where it stands, it says so again: it has reached its owner since.
     */
    private static final class NoWayWaits extends Following {
        private static final int PEN_DX = -5;
        private static final int OWNER_MOVES_AGAIN_AT = 60;
        private static final int FENCE_TAKEN_OUT_AT = 100;
        private static final int ARRIVE_WITHIN = 200;
        private static final int PENNED_AGAIN_AFTER = 10;
        private static final int VERDICT_AFTER_TOLD_AGAIN = 20;
        private static final String NO_WAY_LOGGED = LINE + "no way to its owner";
        private Vec3 stood;
        private String firstLine;
        private String secondLine;
        private double moved;
        private int toldBeforeFenceOut;
        private int toldBeforeArrival;
        private int pennedAgainAt = -1;
        private int toldAgainAt = -1;

        NoWayWaits(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "follow_no_way_waits";
        }

        @Override
        public String claim() {
            return "Fenced in with its owner walked off, the companion stands without jumping and its owner is told"
                    + " once; a fence taken out, it comes; fenced in again after reaching its owner, its owner is told"
                    + " again";
        }

        @Override
        public int timeoutTicks() {
            return FENCE_TAKEN_OUT_AT + ARRIVE_WITHIN + PENNED_AGAIN_AFTER + 100;
        }

        @Override
        void build(Arena arena) {
            penAround(arena, PEN_DX, 0);
        }

        private static void penAround(Arena arena, int centreDx, int centreDz) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx != 0 || dz != 0) {
                        arena.block(centreDx + dx, 1, centreDz + dz, FENCE);
                    }
                }
            }
        }

        /** The line their owner is told, with the block it waits in, written out here. */
        private String noWayLine() {
            return fmt("Ranger cannot find a way to you. They wait at %d %d %d.", body().getBlockX(),
                    body().getBlockY(), body().getBlockZ());
        }

        @Override
        void script(Arena arena, int tick) {
            if (tick == OWNER_MOVES_AT) {
                moveOwner(arena, 3, 0, 0);
            } else if (tick == OWNER_MOVES_AGAIN_AT) {
                moveOwner(arena, 6, 0, 0);
            } else if (tick == FENCE_TAKEN_OUT_AT) {
                arena.block(PEN_DX + 1, 1, 0, Blocks.AIR.defaultBlockState());
            } else if (arrivedAt >= 0 && pennedAgainAt < 0 && tick == arrivedAt + PENNED_AGAIN_AFTER) {
                pennedAgainAt = tick;
                int dx = (int) Math.floor(body().getX() - arena.x(0) + 0.5);
                int dz = (int) Math.floor(body().getZ() - arena.z(0) + 0.5);
                penAround(arena, dx, dz);
                moveOwner(arena, Math.min(dx + 8, 14), 0, 0);
            }
        }

        @Override
        Outcome observe(Arena arena, int tick) {
            int told = toldSinceTheWelcome().size();
            if (tick == OWNER_MOVES_AT + 20) {
                stood = body().position();
                firstLine = noWayLine();
            }
            if (stood != null && tick < FENCE_TAKEN_OUT_AT) {
                moved = Math.max(moved, across(stood, body().position()));
                toldBeforeFenceOut = told;
            }
            noteArrival(tick, FENCE_TAKEN_OUT_AT);
            if (arrivedAt == tick) {
                toldBeforeArrival = told;
            }
            if (toldAgainAt < 0 && pennedAgainAt >= 0 && told > toldBeforeArrival) {
                toldAgainAt = tick;
                secondLine = noWayLine();
            }
            if (toldAgainAt < 0 || tick < toldAgainAt + VERDICT_AFTER_TOLD_AGAIN) {
                return null;
            }
            answers.record(fmt("fenced in: told %d times (1), moved %.2f blocks (under 0.3)", toldBeforeFenceOut,
                    moved), toldBeforeFenceOut == 1 && moved < 0.3);
            int came = arrivedAt - FENCE_TAKEN_OUT_AT;
            answers.record(fmt("a fence taken out: came in %d ticks (at most %d), told %d times by then (1)", came,
                    ARRIVE_WITHIN, toldBeforeArrival), came <= ARRIVE_WITHIN && toldBeforeArrival == 1);
            List<String> expected = List.of(firstLine, secondLine);
            long logged = lines.stream().filter(line -> line.startsWith(NO_WAY_LOGGED)).count();
            answers.record(fmt("fenced in again: told in all %s (%s), logged %d times (2), jumps %d (0)",
                    toldSinceTheWelcome(), expected, logged, jumps), toldSinceTheWelcome().equals(expected)
                    && logged == 2 && jumps == 0);
            return finish(arena.level);
        }
    }

    /**
     * On hold, its owner 12 blocks off for 100 ticks, it stays where it stands and says nothing; told to follow, it
     * comes. The check gives the order itself; typed, it is {@link CommandChecks}'.
     */
    private static final class HoldStays extends Following {
        private static final int HOLD_AT = 10;
        private static final int FOLLOW_AT = OWNER_MOVES_AT + 100;
        private static final int ARRIVE_WITHIN = 150;
        private Vec3 post;
        private double moved;

        HoldStays(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "session_hold_stays_at_its_post";
        }

        @Override
        public String claim() {
            return "On hold, the companion stays where it stands while its owner goes 12 blocks off, and tells them"
                    + " nothing; on follow it comes";
        }

        @Override
        public int timeoutTicks() {
            return FOLLOW_AT + ARRIVE_WITHIN;
        }

        @Override
        void script(Arena arena, int tick) {
            if (tick == HOLD_AT) {
                companion().order(Stance.Order.HOLD);
                post = body().position();
            } else if (tick == OWNER_MOVES_AT) {
                moveOwner(arena, 7, 0, 0);
            } else if (tick == FOLLOW_AT) {
                companion().order(Stance.Order.FOLLOW);
            }
        }

        @Override
        Outcome observe(Arena arena, int tick) {
            if (post != null && tick < FOLLOW_AT) {
                moved = Math.max(moved, across(post, body().position()));
            }
            noteArrival(tick, FOLLOW_AT);
            if (arrivedAt < 0) {
                return null;
            }
            answers.record(fmt("on hold moved %.2f blocks (under 0.5)", moved), moved < 0.5);
            answers.record(fmt("on follow came in %d ticks (at most %d); told after the welcome %s (none)",
                    arrivedAt - FOLLOW_AT, ARRIVE_WITHIN, toldSinceTheWelcome()),
                    arrivedAt - FOLLOW_AT <= ARRIVE_WITHIN && toldSinceTheWelcome().isEmpty());
            return finish(arena.level);
        }
    }

    /**
     * The game keeps a body's movement input until it is written again. Its owner 14 blocks off, the companion walks;
     * once it has gone 2 blocks, every ask of its owner throws for 30 ticks, so nothing says where to walk. It comes to
     * rest within half a block: what is left of a sprint of 0.281 a tick, 0.546 of it kept each tick on stone, is 0.34.
     * The throwing over, it comes.
     */
    private static final class LetsGoWhenFollowingThrows extends Following {
        private static final int THROWS_FOR = 30;
        private static final int ARRIVE_WITHIN = 150;
        private Vec3 from;
        private Vec3 whenItThrew;
        private int threwAt = -1;
        private double moved;
        private final List<Float> inputs = new ArrayList<>();

        LetsGoWhenFollowingThrows(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "session_lets_the_body_go_when_following_throws";
        }

        @Override
        public String claim() {
            return "When the companion's tick throws before it walks, its body comes to rest within half a block"
                    + " instead of walking on; when the throwing stops, it follows again";
        }

        @Override
        public int timeoutTicks() {
            return OWNER_MOVES_AT + 60 + THROWS_FOR + ARRIVE_WITHIN;
        }

        @Override
        void script(Arena arena, int tick) {
            if (tick == OWNER_MOVES_AT) {
                from = body().position();
                moveOwner(arena, 9, 0, 0);
            } else if (from != null && threwAt < 0 && across(from, body().position()) >= 2.0) {
                threwAt = tick;
                whenItThrew = body().position();
                owner.throwOnEveryAskButBeingTold();
            } else if (threwAt >= 0 && tick == threwAt + THROWS_FOR) {
                owner.stopThrowing();
            }
        }

        @Override
        Outcome observe(Arena arena, int tick) {
            if (threwAt < 0) {
                return null;
            }
            if (tick < threwAt + THROWS_FOR) {
                moved = Math.max(moved, across(whenItThrew, body().position()));
                inputs.add(body().zza);
                return null;
            }
            noteArrival(tick, threwAt + THROWS_FOR);
            if (arrivedAt < 0) {
                return null;
            }
            long walked = inputs.stream().filter(input -> input != 0.0F).count();
            answers.record(fmt("its ticks throwing for %d ticks: moved %.2f blocks (at most 0.5), still walked after %d"
                    + " of them (0)", THROWS_FOR, moved, walked), moved <= 0.5 && walked == 0);
            int came = arrivedAt - threwAt - THROWS_FOR;
            answers.record(fmt("the throwing over, came in %d ticks (at most %d)", came, ARRIVE_WITHIN),
                    came <= ARRIVE_WITHIN);
            return finish(arena.level);
        }
    }
}
