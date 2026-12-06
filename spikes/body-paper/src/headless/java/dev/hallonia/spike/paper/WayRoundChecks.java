package dev.hallonia.spike.paper;

import java.util.List;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.Gate;

/**
 * Following its owner round what it cannot cross: a fence is gone round, not hopped. The demo companion is
 * run whole beside a stand-in owner. Every house wall, fence, gate and step in these arenas is conjured by
 * command on the arena's flat stone floor, which the harness itself lays; nothing was grown or built by
 * playing. The stand-in owner is moved by the check, in one step at a time, as a player who ran there would
 * be. They prove what the server does, not what a client draws.
 */
final class WayRoundChecks {
    private static final int OWNER_START_DX = -7;
    private static final int OWNER_MOVES_AT = 20;
    /** Jumps are counted from here: the body is put on the floor on its first tick and has settled by then. */
    private static final int WATCH_FROM = 10;

    private WayRoundChecks() {
    }

    static List<Check> all() {
        return List.of(
                new RoundFencedYard(),
                new NoWayWaits(),
                new StillJumpsAStep(),
                new OpenGateNotClosed(),
                new OwnerMovesOnTheWay(),
                new OpenGroundSameWalk());
    }

    /**
     * A companion following its owner, watched each tick: when it left the ground, whether it went round or had
     * no way, and when it first stood within the stop distance of its owner after the owner moved.
     */
    private abstract static class Following extends ScriptedCompanionCheck {
        int jumps;
        int firstJumpAt = -1;
        String firstJumpWhere = "";
        boolean wentRound;
        int noWayTicks;
        int arrivedAt = -1;
        private boolean wasOnGround = true;

        void watch(Arena arena, int tick) {
            if (tick < WATCH_FROM) {
                return;
            }
            boolean onGround = body().isOnGround();
            if (wasOnGround && !onGround) {
                jumps++;
                if (firstJumpAt < 0) {
                    firstJumpAt = tick;
                    firstJumpWhere = where(arena);
                }
            }
            wasOnGround = onGround;
            wentRound |= companion.steering().isGoingRound();
            noWayTicks += companion.steering().hasNoWay() ? 1 : 0;
        }

        /** Notes the first tick after {@code since} that it stands within the stop distance of its owner. */
        void noteArrival(int tick, int since) {
            if (tick > since && arrivedAt < 0 && distanceToOwner() <= FollowSteering.STOP_DISTANCE) {
                arrivedAt = tick;
            }
        }

        double distanceToOwner() {
            return FollowSteering.horizontalDistance(body().getLocation(), owner.location());
        }

        String where(Arena arena) {
            Location at = body().getLocation();
            return Checks.fmt("(%.2f, %.2f)", at.getX() - arena.x(0), at.getZ() - arena.z(0));
        }

        String watched() {
            return Checks.fmt("jumps: %d (the first at tick %d at %s); went round: %b; ticks with no way: %d; owner told: %s",
                    jumps, firstJumpAt, firstJumpWhere, wentRound, noWayTicks, owner.told());
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail(Checks.fmt("timed out at %s, %.2f blocks from its owner; %s; log: %s",
                    where(arena), distanceToOwner(), watched(), log()));
        }
    }

    /**
     * The defect the owner met in play (issue 5 in the body test plan): a yard against a house wall, fenced on
     * its near side and its front, with a fence on the far side that leaves a gap by the house. The companion
     * stands outside the near fence, by the corner where it meets the wall, beside its owner. The owner then
     * runs round the fenced front and in at the far gap, faster than the companion notices: the stand-in is
     * moved in one step to a spot inside the yard, 5 blocks from the companion with the near fence between.
     * Walking straight at its owner it meets the fence 3 to 4 blocks from them.
     *
     * <pre>
     *   dz -6..-4   house: stone from the floor to the roof, dx -15 to 6
     *   dz -3..1    yard: near fence at dx -3, far fence at dx 6 from dz -1 (gap at dz -3 and -2)
     *   dz 2        front fence, dx -3 to 6
     *   companion at (-5, -3), outside the near fence; owner moved from (-7, -3) to (0, -3)
     * </pre>
     *
     * The floor is flat everywhere it can walk, so any time it is off the ground it has jumped.
     */
    static class RoundFencedYard extends Following {
        static final int YARD_DZ = -3;
        /** About 30 blocks round at a walk of 4.3 blocks a second is 140 ticks; this allows twice that. */
        static final int ARRIVE_WITHIN = 300;
        static final int STAYS_FOR = 20;

        @Override
        public String id() {
            return "follow_round_fenced_yard";
        }

        @Override
        public String claim() {
            return "Its owner gone round a fenced yard and in at the far side, the demo companion follows them round and stands"
                    + " within the stop distance of them, and never jumps at the fence";
        }

        @Override
        public int timeoutTicks() {
            return OWNER_MOVES_AT + ARRIVE_WITHIN + STAYS_FOR;
        }

        @Override
        public void start(Arena arena) {
            buildYard(arena);
            startCompanion(arena, OWNER_START_DX, YARD_DZ);
        }

        /** The house, and the yard's three fences. Conjured by command. */
        static void buildYard(Arena arena) {
            for (int dx = -15; dx <= 6; dx++) {
                for (int dz = -6; dz <= -4; dz++) {
                    for (int dy = 1; dy <= 4; dy++) {
                        arena.block(dx, dy, dz, Material.STONE);
                    }
                }
            }
            for (int dz = -3; dz <= 2; dz++) {
                arena.block(-3, 1, dz, Material.OAK_FENCE);
            }
            for (int dx = -3; dx <= 6; dx++) {
                arena.block(dx, 1, 2, Material.OAK_FENCE);
            }
            for (int dz = -1; dz <= 2; dz++) {
                arena.block(6, 1, dz, Material.OAK_FENCE);
            }
        }

        /** True if the body is inside the yard. */
        static boolean isInYard(Arena arena, Location at) {
            double dx = at.getX() - arena.x(0);
            double dz = at.getZ() - arena.z(0);
            return dx > -2.5 && dx < 5.5 && dz > -3.5 && dz < 1.5;
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == OWNER_MOVES_AT) {
                owner.moveTo(arena.at(0, YARD_DZ, 90.0F));
            }
            watch(arena, tick);
            noteArrival(tick, OWNER_MOVES_AT);
            if (arrivedAt < 0 || tick < arrivedAt + STAYS_FOR) {
                return null;
            }
            double distance = distanceToOwner();
            String detail = Checks.fmt("arrived %d ticks after its owner moved, %.2f blocks from them %d ticks later, in the yard:"
                    + " %b; %s", arrivedAt - OWNER_MOVES_AT, distance, STAYS_FOR, isInYard(arena, body().getLocation()), watched());
            return verdict(arrivedAt - OWNER_MOVES_AT <= ARRIVE_WITHIN && distance <= FollowSteering.STOP_DISTANCE + 0.5
                    && isInYard(arena, body().getLocation()) && wentRound && jumps == 0 && owner.told().isEmpty(), detail);
        }
    }

    /**
     * Penned in by fences on all sides, one block round it, with its owner walked off: it has no way. It stands,
     * does not jump, and its owner is told once, even when the owner moves again and it looks again. One fence is
     * then taken out, and it comes. Penned in again where it stands, it says so again: it has reached its owner
     * since.
     */
    private static final class NoWayWaits extends Following {
        private static final int PEN_DX = -5;
        private static final int OWNER_MOVES_AGAIN_AT = 60;
        private static final int FENCE_TAKEN_OUT_AT = 100;
        private static final int ARRIVE_WITHIN = 200;
        private static final int PENNED_AGAIN_AFTER = 10;
        private static final int VERDICT_AFTER_TOLD_AGAIN = 20;
        private Location standingAt;
        private double movedWhileWaiting;
        private int toldBeforeFenceOut;
        private int toldBeforeArrival;
        private int pennedAgainAt = -1;
        private int toldAgainAt = -1;
        private int jumpsWhilePenned;

        @Override
        public String id() {
            return "follow_no_way_waits";
        }

        @Override
        public String claim() {
            return "Fenced in with its owner walked off, the demo companion stands without jumping and its owner is told once;"
                    + " a fence taken out, it comes; fenced in again after reaching its owner, its owner is told again";
        }

        @Override
        public int timeoutTicks() {
            return FENCE_TAKEN_OUT_AT + ARRIVE_WITHIN + PENNED_AGAIN_AFTER + 100;
        }

        @Override
        public void start(Arena arena) {
            penAround(arena, PEN_DX, 0);
            startCompanion(arena, OWNER_START_DX, 0);
        }

        /** Fences in the eight blocks round one, conjured by command. */
        private static void penAround(Arena arena, int centreDx, int centreDz) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx != 0 || dz != 0) {
                        arena.block(centreDx + dx, 1, centreDz + dz, Material.OAK_FENCE);
                    }
                }
            }
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            script(arena, tick);
            watch(arena, tick);
            if (tick == OWNER_MOVES_AT + 20) {
                standingAt = body().getLocation();
            }
            if (standingAt != null && tick < FENCE_TAKEN_OUT_AT) {
                movedWhileWaiting = Math.max(movedWhileWaiting, FollowSteering.horizontalDistance(standingAt, body().getLocation()));
            }
            if (tick == FENCE_TAKEN_OUT_AT) {
                toldBeforeFenceOut = owner.told().size();
            }
            noteArrival(tick, FENCE_TAKEN_OUT_AT);
            if (arrivedAt == tick) {
                toldBeforeArrival = owner.told().size();
            }
            if (pennedAgainAt >= 0) {
                jumpsWhilePenned = jumps;
            }
            if (toldAgainAt < 0 && pennedAgainAt >= 0 && owner.told().size() > toldBeforeArrival) {
                toldAgainAt = tick;
            }
            if (toldAgainAt < 0 || tick < toldAgainAt + VERDICT_AFTER_TOLD_AGAIN) {
                return null;
            }
            String said = DemoCompanion.NAME + NoWayNotice.NO_WAY;
            String detail = Checks.fmt("told %d time(s) before the fence was taken out, moved %.2f blocks while it waited; came"
                            + " %d ticks after the fence was taken out, told %d time(s) by then; penned again at tick %d, told again"
                            + " at tick %d; logged no way %d time(s); %s; log: %s",
                    toldBeforeFenceOut, movedWhileWaiting, arrivedAt - FENCE_TAKEN_OUT_AT, toldBeforeArrival, pennedAgainAt,
                    toldAgainAt, timesSaid("no way to its owner"), watched(), log());
            return verdict(toldBeforeFenceOut == 1 && movedWhileWaiting < 0.3 && arrivedAt - FENCE_TAKEN_OUT_AT <= ARRIVE_WITHIN
                    && toldBeforeArrival == 1 && owner.told().equals(List.of(said, said)) && timesSaid("no way to its owner") == 2
                    && jumps == 0 && jumpsWhilePenned == 0, detail);
        }

        /** What the owner and the world do, by tick. */
        private void script(Arena arena, int tick) {
            if (tick == OWNER_MOVES_AT) {
                owner.moveTo(arena.at(3, 0, 90.0F));
            } else if (tick == OWNER_MOVES_AGAIN_AT) {
                owner.moveTo(arena.at(6, 0, 90.0F));
            } else if (tick == FENCE_TAKEN_OUT_AT) {
                arena.block(PEN_DX + 1, 1, 0, Material.AIR);
            } else if (arrivedAt >= 0 && pennedAgainAt < 0 && tick == arrivedAt + PENNED_AGAIN_AFTER) {
                pennedAgainAt = tick;
                Location at = body().getLocation();
                int dx = (int) Math.floor(at.getX() - arena.x(0) + 0.5);
                int dz = (int) Math.floor(at.getZ() - arena.z(0) + 0.5);
                penAround(arena, dx, dz);
                owner.moveTo(arena.at(Math.min(dx + 8, 14), 0, 90.0F));
            }
        }
    }

    /**
     * A step one block high across the whole arena, the owner on top: it walks up to it and jumps it, as it
     * always did, and never goes round.
     */
    private static final class StillJumpsAStep extends Following {
        private static final int STEP_DX = -2;
        private static final int ARRIVE_WITHIN = 150;

        @Override
        public String id() {
            return "follow_jumps_a_step";
        }

        @Override
        public String claim() {
            return "Its owner up a one-block step, the demo companion jumps the step as before, never goes round, and stands within"
                    + " the stop distance of its owner";
        }

        @Override
        public int timeoutTicks() {
            return OWNER_MOVES_AT + ARRIVE_WITHIN;
        }

        @Override
        public void start(Arena arena) {
            for (int dx = STEP_DX; dx <= 15; dx++) {
                for (int dz = -6; dz <= 6; dz++) {
                    arena.block(dx, 1, dz, Material.STONE);
                }
            }
            startCompanion(arena, OWNER_START_DX, 0);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == OWNER_MOVES_AT) {
                owner.moveTo(arena.at(4, 0, 90.0F).add(0.0, 1.0, 0.0));
            }
            watch(arena, tick);
            noteArrival(tick, OWNER_MOVES_AT);
            if (arrivedAt < 0) {
                return null;
            }
            boolean onTop = body().getLocation().getY() >= arena.at(0, 0, 0.0F).getY() + 1.0;
            String detail = Checks.fmt("arrived %d ticks after its owner moved, on top of the step: %b; %s",
                    arrivedAt - OWNER_MOVES_AT, onTop, watched());
            return verdict(onTop && jumps >= 1 && !wentRound && noWayTicks == 0 && owner.told().isEmpty(), detail);
        }
    }

    /**
     * A pen of fences with a closed gate on the near side, in the straight line to its owner inside, and an open
     * gate on the far side. It walks straight into the closed gate first, as it does any fence, then goes round
     * and in at the open one. A body cannot pass a closed gate, so a route planned through it would end stuck,
     * with no way said; this one arrives with neither.
     *
     * <pre>
     *   fences on the edge of dx -3..5, dz -3..3; closed gate at (-3, 0), open gate at (5, 0), both turned east
     *   companion at (-5, 0); owner moved from (-7, 0) to (1, 0)
     * </pre>
     */
    private static final class OpenGateNotClosed extends Following {
        private static final int ARRIVE_WITHIN = 300;
        private boolean throughOpenGate;

        @Override
        public String id() {
            return "follow_open_gate_not_closed";
        }

        @Override
        public String claim() {
            return "With its owner in a fenced pen, the demo companion goes in at the open gate on the far side, is never stuck at"
                    + " the closed gate on the near side, and never jumps";
        }

        @Override
        public int timeoutTicks() {
            return OWNER_MOVES_AT + ARRIVE_WITHIN;
        }

        @Override
        public void start(Arena arena) {
            for (int dx = -3; dx <= 5; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
                    if (dx == -3 || dx == 5 || Math.abs(dz) == 3) {
                        arena.block(dx, 1, dz, Material.OAK_FENCE);
                    }
                }
            }
            gate(arena, -3, false);
            gate(arena, 5, true);
            startCompanion(arena, OWNER_START_DX, 0);
        }

        /** A gate in the line of fence at dx, turned to open along X. Conjured by command. */
        private static void gate(Arena arena, int dx, boolean open) {
            Gate gate = (Gate) Material.OAK_FENCE_GATE.createBlockData();
            gate.setFacing(BlockFace.EAST);
            gate.setOpen(open);
            Block block = arena.at(dx, 0, 0.0F).getBlock();
            block.setBlockData(gate);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == OWNER_MOVES_AT) {
                owner.moveTo(arena.at(1, 0, 90.0F));
            }
            watch(arena, tick);
            Location at = body().getLocation();
            throughOpenGate |= Math.abs(at.getX() - arena.x(5)) < 0.5 && Math.abs(at.getZ() - arena.z(0)) < 0.5;
            noteArrival(tick, OWNER_MOVES_AT);
            if (arrivedAt < 0) {
                return null;
            }
            boolean inside = at.getX() > arena.x(-3) + 0.5 && at.getX() < arena.x(5) - 0.5 && Math.abs(at.getZ() - arena.z(0)) < 2.5;
            String detail = Checks.fmt("arrived %d ticks after its owner moved, inside the pen: %b, came through the open gate: %b; %s;"
                    + " log: %s", arrivedAt - OWNER_MOVES_AT, inside, throughOpenGate, watched(), log());
            return verdict(arrivedAt - OWNER_MOVES_AT <= ARRIVE_WITHIN && inside && throughOpenGate && wentRound && noWayTicks == 0
                    && jumps == 0 && owner.told().isEmpty(), detail);
        }
    }

    /**
     * The fenced yard of {@link RoundFencedYard}, and its owner moves twice more while the companion is on its way
     * round: it looks again and still arrives where the owner is at last.
     */
    private static final class OwnerMovesOnTheWay extends RoundFencedYard {
        private static final int SECOND_MOVE_AFTER = 40;
        private int firstMoveAt = -1;

        @Override
        public String id() {
            return "follow_round_moving_owner";
        }

        @Override
        public String claim() {
            return "Its owner moving twice more inside the fenced yard while it is on its way round, the demo companion still"
                    + " arrives within the stop distance of where they are at last, and never jumps";
        }

        @Override
        public int timeoutTicks() {
            return OWNER_MOVES_AT + ARRIVE_WITHIN + SECOND_MOVE_AFTER + STAYS_FOR;
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == OWNER_MOVES_AT) {
                owner.moveTo(arena.at(0, YARD_DZ, 90.0F));
            }
            watch(arena, tick);
            if (firstMoveAt < 0 && wentRound) {
                firstMoveAt = tick;
                owner.moveTo(arena.at(3, -1, 90.0F));
            } else if (firstMoveAt >= 0 && tick == firstMoveAt + SECOND_MOVE_AFTER) {
                owner.moveTo(arena.at(1, 0, 90.0F));
            }
            noteArrival(tick, firstMoveAt < 0 ? Integer.MAX_VALUE : firstMoveAt + SECOND_MOVE_AFTER);
            if (arrivedAt < 0 || tick < arrivedAt + STAYS_FOR) {
                return null;
            }
            double distance = distanceToOwner();
            String detail = Checks.fmt("owner moved again at ticks %d and %d; arrived at tick %d, %.2f blocks from them %d ticks"
                            + " later, in the yard: %b; %s", firstMoveAt, firstMoveAt + SECOND_MOVE_AFTER, arrivedAt, distance,
                    STAYS_FOR, isInYard(arena, body().getLocation()), watched());
            return verdict(distance <= FollowSteering.STOP_DISTANCE + 0.5 && isInYard(arena, body().getLocation())
                    && jumps == 0 && owner.told().isEmpty(), detail);
        }
    }

    /**
     * Open ground, the owner 13 blocks off along a straight line: the walk is the one the plain steering gave
     * before way-finding came in. The numbers were read from a run of the same walk on the code before this
     * change: it arrived 43 ticks after its owner moved, 2.8984 blocks from them, drifted 0.0000 blocks off the
     * line and was never off the ground.
     */
    private static final class OpenGroundSameWalk extends Following {
        private static final int ARRIVED_BEFORE = 43;
        private static final double DISTANCE_BEFORE = 2.8984;
        private double drift;

        @Override
        public String id() {
            return "follow_open_ground_same_walk";
        }

        @Override
        public String claim() {
            return "On open ground the demo companion follows as it did before way-finding: the same ticks to arrive, the same"
                    + " stopping distance, straight along the line, no jump and no way round";
        }

        @Override
        public int timeoutTicks() {
            return OWNER_MOVES_AT + 200;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_START_DX, 0);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == OWNER_MOVES_AT) {
                owner.moveTo(arena.at(8, 0, 90.0F));
            }
            watch(arena, tick);
            drift = Math.max(drift, Math.abs(body().getLocation().getZ() - arena.z(0)));
            noteArrival(tick, OWNER_MOVES_AT);
            if (arrivedAt < 0) {
                return null;
            }
            double distance = distanceToOwner();
            String detail = Checks.fmt("arrived %d ticks after its owner moved (before: %d), %.4f blocks from them (before: %.4f),"
                    + " drifted %.2f off the line; %s", arrivedAt - OWNER_MOVES_AT, ARRIVED_BEFORE, distance, DISTANCE_BEFORE, drift,
                    watched());
            return verdict(arrivedAt - OWNER_MOVES_AT == ARRIVED_BEFORE && Math.abs(distance - DISTANCE_BEFORE) < 0.0005
                    && drift < 0.01 && jumps == 0 && !wentRound && noWayTicks == 0, detail);
        }
    }
}
