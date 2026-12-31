package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Steps;
import dev.hallonia.spike.paper.body.CompanionBody;
import dev.hallonia.spike.paper.body.Skins;
import dev.hallonia.spike.paper.world.FollowSteering;
import dev.hallonia.spike.paper.world.Walker;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.type.Gate;
import org.bukkit.block.data.type.TrapDoor;
import org.bukkit.entity.Mannequin;
import org.bukkit.util.BoundingBox;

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
                new OpenGroundSameWalk(),
                new RoundTrapdoorYard(),
                new RoundLowWallYard(Material.GLASS_PANE, "follow_round_pane_yard", "glass panes"),
                new RoundLowWallYard(Material.IRON_BARS, "follow_round_bars_yard", "iron bars"),
                new SearchesLessOftenWithNoWay(),
                new FenceLineOnABaseAtASlant(),
                new PutInAFenceCell(),
                new DownASlabDropUnhurt(),
                new DownTwoDropsOnAWayRound(true),
                new DownTwoDropsOnAWayRound(false),
                new ClosingInLeavesTheWayRound(),
                new SearchesSoonAfterItsOwnerCameClose());
    }

    /**
     * Going round the fenced yard of {@link RoundFencedYard}, it is pulled off its way for 20 ticks by a straight walk
     * towards a spot by the house wall 7 blocks west of where it started, further than it gets in that time, as a fight
     * closes in on an attacker ({@link FollowSteering#closeIn}),
     * and then follows again. The way it had is from where it was: it never walks it again, and any way round it
     * takes after is from a search made since. A bare body and steering, with no companion round them, so that the
     * check alone says when it closes in; its owner is a place in the yard. The house and fences are conjured by
     * command on the arena's stone floor.
     */
    private static final class ClosingInLeavesTheWayRound implements Check {
        private static final int CLOSE_IN_FOR = 20;
        private static final int ON_ROUTE_FOR = 10;
        private static final int ARRIVE_WITHIN = 400;
        private Mannequin body;
        private FollowSteering steering;
        private Location ownerAt;
        private int onRouteSince = -1;
        private int closeInFrom = -1;
        private int searchesWhenFollowingAgain = -1;
        private int ticksOnTheOldWay;
        private int searchedAgainAt = -1;

        @Override
        public String id() {
            return "follow_after_closing_in_leaves_its_old_way";
        }

        @Override
        public String claim() {
            return "Pulled off its way round a fenced yard by a straight walk elsewhere, the companion's steering does not walk"
                    + " that way again when it follows on: it searches from where it is, and gets to its owner";
        }

        @Override
        public int timeoutTicks() {
            return ARRIVE_WITHIN;
        }

        @Override
        public void start(Arena arena) {
            RoundFencedYard.buildYard(arena);
            body = arena.track(CompanionBody.spawn(arena.held, "Ranger", arena.at(-5, RoundFencedYard.YARD_DZ, Arena.FACING_PLUS_X),
                    Skins.builtIn(Skins.DEFAULT_BUILT_IN)));
            steering = new FollowSteering(body);
            ownerAt = arena.at(0, RoundFencedYard.YARD_DZ, 90.0F);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (closeInFrom < 0) {
                steering.tick(ownerAt);
                if (onRouteSince < 0 && steering.isGoingRound()) {
                    onRouteSince = tick;
                }
                if (onRouteSince >= 0 && tick >= onRouteSince + ON_ROUTE_FOR) {
                    closeInFrom = tick + 1;
                }
                return null;
            }
            if (tick < closeInFrom + CLOSE_IN_FOR) {
                steering.closeIn(arena.at(-12, RoundFencedYard.YARD_DZ, 0.0F), 0.5);
                return null;
            }
            if (searchesWhenFollowingAgain < 0) {
                searchesWhenFollowingAgain = steering.searches();
            }
            steering.tick(ownerAt);
            if (steering.isGoingRound() && steering.searches() == searchesWhenFollowingAgain) {
                ticksOnTheOldWay++;
            }
            if (searchedAgainAt < 0 && steering.searches() > searchesWhenFollowingAgain) {
                searchedAgainAt = tick;
            }
            double distance = FollowSteering.horizontalDistance(body.getLocation(), ownerAt);
            if (distance > FollowSteering.STOP_DISTANCE) {
                return null;
            }
            String detail = Checks.fmt("on its way round from tick %d, pulled off it at tick %d for %d ticks; following again, ticks"
                    + " on its old way: %d; searched again at tick %d; with its owner at tick %d, %.2f blocks off", onRouteSince,
                    closeInFrom, CLOSE_IN_FOR, ticksOnTheOldWay, searchedAgainAt, tick, distance);
            return ticksOnTheOldWay == 0 && searchedAgainAt > 0 ? Outcome.pass(detail) : Outcome.fail(detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail(Checks.fmt("timed out %.2f blocks from its owner; on its way round from tick %d, pulled off at tick"
                    + " %d; ticks on its old way: %d; searched again at tick %d", FollowSteering.horizontalDistance(body.getLocation(),
                    ownerAt), onRouteSince, closeInFrom, ticksOnTheOldWay, searchedAgainAt));
        }
    }

    /**
     * Fenced in with its owner 4.5 blocks off: it has no way, and searches less often, 40, then 80, then 160 ticks
     * apart. Its owner steps 1.6 blocks nearer, within the stop distance, so that it stops following; then walks 5
     * blocks the other way, out of its reach again. That is a new time of following: its first wait is 40 ticks
     * again, so it searches twice in the next 100 ticks, not once. The pen is conjured by command on the arena's
     * floor; the stand-in owner is moved by the check in one step at a time.
     */
    private static final class SearchesSoonAfterItsOwnerCameClose extends Following {
        private static final int PEN_DX = -5;
        private static final int OWNER_STEPS_IN_AT = 150;
        private static final int OWNER_WALKS_OFF_AT = 160;
        private static final int WATCH_FOR = 100;
        private int searchesBeforeIn;
        private int searchesWhenOff;
        private boolean stoppedWhenIn;

        @Override
        public String id() {
            return "follow_searches_soon_after_its_owner_came_close";
        }

        @Override
        public String claim() {
            return "Fenced in, its waits between searches grown to 160 ticks, its owner having come within the stop distance and"
                    + " gone again, the demo companion searches twice in the next 100 ticks";
        }

        @Override
        public int timeoutTicks() {
            return OWNER_WALKS_OFF_AT + WATCH_FOR + 10;
        }

        @Override
        public void start(Arena arena) {
            NoWayWaits.penAround(arena, PEN_DX, 0);
            startCompanion(arena, OWNER_START_DX, 0);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == OWNER_MOVES_AT) {
                owner.moveTo(arena.at(PEN_DX + 4.5, 0, 90.0F));
            }
            if (tick == OWNER_STEPS_IN_AT) {
                searchesBeforeIn = companion.steering().searches();
                owner.moveTo(arena.at(PEN_DX + 2.9, 0, 90.0F));
            }
            if (tick == OWNER_STEPS_IN_AT + 1) {
                stoppedWhenIn = !companion.steering().isWalking();
            }
            if (tick == OWNER_WALKS_OFF_AT) {
                searchesWhenOff = companion.steering().searches();
                owner.moveTo(arena.at(PEN_DX + 8, 0, 90.0F));
            }
            watch(arena, tick);
            if (tick < OWNER_WALKS_OFF_AT + WATCH_FOR) {
                return null;
            }
            int searches = companion.steering().searches() - searchesWhenOff;
            String detail = Checks.fmt("%d searches before its owner came close; stopped following then: %b; %d searches in the %d"
                    + " ticks after its owner walked off; owner told: %s; log: %s", searchesBeforeIn, stoppedWhenIn, searches, WATCH_FOR,
                    owner.told(), log());
            return verdict(searchesBeforeIn == 3 && stoppedWhenIn && searches == 2 && jumps == 0, detail);
        }
    }

    /** True if the block the body's middle is in, at its feet, is a fence: its middle has gone into a fence's cell. */
    static boolean middleIsInAFence(Mannequin body) {
        Location at = body.getLocation();
        return Tag.FENCES.isTagged(at.getWorld().getBlockAt(at.getBlockX(), at.getBlockY(), at.getBlockZ()).getType());
    }

    /**
     * A companion following its owner, watched each tick: when it left the ground, whether it went round or had
     * no way, and when it first stood within the stop distance of its owner after the owner moved.
     */
    abstract static class Following extends ScriptedCompanionCheck {
        int jumps;
        int firstJumpAt = -1;
        String firstJumpWhere = "";
        boolean wentRound;
        int noWayTicks;
        int arrivedAt = -1;
        private boolean wasOnGround = true;
        /** The blocks its feet were in, in the order it first stood in each, as (dx, dz) from the arena's middle. */
        private final List<String> trail = new ArrayList<>();

        void watch(Arena arena, int tick) {
            Location at = body().getLocation();
            String cell = Checks.fmt("(%d, %d)", (int) Math.floor(at.getX() - arena.x(0) + 0.5), (int) Math.floor(at.getZ() - arena.z(0) + 0.5));
            if (trail.isEmpty() || !trail.get(trail.size() - 1).equals(cell)) {
                trail.add(cell);
            }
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

        /** The blocks it walked through, for a detail line; the last 40 at most. */
        String trail() {
            return String.join(" ", trail.subList(Math.max(0, trail.size() - 40), trail.size()));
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
        private Location toldAgainFrom;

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

        /** The line their owner is told when no way is found, with the block they wait in, written out here. */
        static String noWayAt(Location stood) {
            return Checks.fmt("Ranger cannot find a way to you. They wait at %d %d %d.", stood.getBlockX(),
                    stood.getBlockY(), stood.getBlockZ());
        }

        /** Fences in the eight blocks round one, conjured by command. */
        static void penAround(Arena arena, int centreDx, int centreDz) {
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
                toldAgainFrom = body().getLocation();
            }
            if (toldAgainAt < 0 || tick < toldAgainAt + VERDICT_AFTER_TOLD_AGAIN) {
                return null;
            }
            String detail = Checks.fmt("told %d time(s) before the fence was taken out, moved %.2f blocks while it waited; came"
                            + " %d ticks after the fence was taken out, told %d time(s) by then; penned again at tick %d, told again"
                            + " at tick %d; logged no way %d time(s); %s; log: %s",
                    toldBeforeFenceOut, movedWhileWaiting, arrivedAt - FENCE_TAKEN_OUT_AT, toldBeforeArrival, pennedAgainAt,
                    toldAgainAt, timesSaid("no way to its owner"), watched(), log());
            return verdict(toldBeforeFenceOut == 1 && movedWhileWaiting < 0.3 && arrivedAt - FENCE_TAKEN_OUT_AT <= ARRIVE_WITHIN
                    && toldBeforeArrival == 1
                    && owner.told().equals(List.of(noWayAt(standingAt), noWayAt(toldAgainFrom)))
                    && timesSaid("no way to its owner") == 2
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
     * gate on the far side. It does not walk into the closed gate, as it walks into no fence: the step into it is
     * one it cannot take, so it goes round and in at the open one. A body cannot pass a closed gate, so a route planned through it would end stuck,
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

    /**
     * Issue 6 in the body test plan, the yard where it said it had no way while there was one. A front yard 8 blocks
     * wide and 2 deep against a house wall, walled one block high with trapdoors set upright (open): along the front
     * their boards are on the outer edge of their blocks, along the two sides on the inner edge, so that a body can
     * walk into a side wall's block from outside and meets the board on the far side of it. The front has a gap one
     * block wide. A path of trapdoors laid flat in the ground, flush with it, runs from the gap to the house, and two
     * lanterns stand in the yard. The companion stands outside the east side, by the house; its owner is moved onto
     * the path by the house, 5 blocks west of it across the side wall, and 2.8 blocks from the gap, as in play.
     * What the played world's east side was made of was not read: of the side walls tried on the code before this
     * change (cobblestone walls, panes, bars, upright trapdoors with their boards on either edge), these are the
     * ones on which it said it had no way, as it did there. Every block is conjured by command on the arena's stone
     * floor.
     *
     * <pre>
     *   dz -5..-3   house: stone, dx -9 to 9
     *   dz -2..-1   yard, dx -4 to 3; lanterns at (-3, -1) and (2, -1)
     *   dz 0        front: upright trapdoors dx -4 to 3, boards on their south edge; the gap at dx -2
     *   dx -5, 4    sides: upright trapdoors from dz -2 to 0, boards on the edge towards the yard
     *   path        flat trapdoors in the floor at (-2, 0), (-2, -1), (-2, -2), (-1, -2), (0, -2)
     *   companion at (5, -2); owner moved from (7, -2) to (0, -2)
     * </pre>
     */
    static class RoundTrapdoorYard extends Following {
        static final int GAP_DX = -2;
        private static final int ARRIVE_WITHIN = 300;
        private static final int STAYS_FOR = 20;
        private int ticksInsideABlock;

        @Override
        public String id() {
            return "follow_round_trapdoor_yard";
        }

        @Override
        public String claim() {
            return "Its owner on the path by the house in a yard walled with upright trapdoors, the demo companion outside the"
                    + " yard's side goes round to the gap and stands within the stop distance of its owner, on the ground, never"
                    + " inside a block, never jumping and saying nothing";
        }

        @Override
        public int timeoutTicks() {
            return OWNER_MOVES_AT + ARRIVE_WITHIN + STAYS_FOR;
        }

        @Override
        public void start(Arena arena) {
            for (int dx = -9; dx <= 9; dx++) {
                for (int dz = -5; dz <= -3; dz++) {
                    for (int dy = 1; dy <= 4; dy++) {
                        arena.block(dx, dy, dz, Material.STONE);
                    }
                }
            }
            for (int dz = -2; dz <= 0; dz++) {
                buildSides(arena, dz);
            }
            for (int dx = -4; dx <= 3; dx++) {
                if (dx != GAP_DX) {
                    upright(arena, dx, 0, BlockFace.SOUTH);
                }
            }
            for (int[] cell : new int[][] {{GAP_DX, 0}, {GAP_DX, -1}, {GAP_DX, -2}, {-1, -2}, {0, -2}}) {
                flatInTheGround(arena, cell[0], cell[1]);
            }
            arena.block(-3, 1, -1, Material.LANTERN);
            arena.block(2, 1, -1, Material.LANTERN);
            startCompanion(arena.at(7, -2, 90.0F));
        }

        /** The block of each side wall at this dz: an upright trapdoor, its board towards the yard. */
        void buildSides(Arena arena, int dz) {
            upright(arena, -5, dz, BlockFace.EAST);
            upright(arena, 4, dz, BlockFace.WEST);
        }

        /** An oak trapdoor set upright (open) where a body stands, its board on the given edge of its block. */
        static void upright(Arena arena, int dx, int dz, BlockFace boardOn) {
            Block block = arena.at(dx, dz, 0.0F).getBlock();
            for (BlockFace facing : List.of(BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST)) {
                TrapDoor trapdoor = (TrapDoor) Material.OAK_TRAPDOOR.createBlockData();
                trapdoor.setFacing(facing);
                trapdoor.setOpen(true);
                block.setBlockData(trapdoor, false);
                BoundingBox board = block.getCollisionShape().getBoundingBoxes().iterator().next();
                boolean onEdgeX = Math.abs(board.getCenterX() - 0.5 - boardOn.getModX() * (0.5 - board.getWidthX() / 2.0)) < 1.0E-6;
                boolean onEdgeZ = Math.abs(board.getCenterZ() - 0.5 - boardOn.getModZ() * (0.5 - board.getWidthZ() / 2.0)) < 1.0E-6;
                if (onEdgeX && onEdgeZ) {
                    return;
                }
            }
            throw new IllegalStateException("no facing puts a trapdoor's board on its " + boardOn + " edge");
        }

        /** An oak trapdoor laid flat in the floor block, closed on the block's top half: its top is flush with the floor. */
        static void flatInTheGround(Arena arena, int dx, int dz) {
            TrapDoor trapdoor = (TrapDoor) Material.OAK_TRAPDOOR.createBlockData();
            trapdoor.setHalf(Bisected.Half.TOP);
            trapdoor.setOpen(false);
            arena.at(dx, dz, 0.0F).getBlock().getRelative(0, -1, 0).setBlockData(trapdoor, false);
        }

        /** True if the body is in the yard: between the side walls and behind the line of the front. */
        static boolean isInYard(Arena arena, Location at) {
            double dx = at.getX() - arena.x(0);
            double dz = at.getZ() - arena.z(0);
            return dx > -4.5 && dx < 3.5 && dz > -2.5 && dz < 0.5;
        }

        /** True if it stands on the ground, or on the path flush with it: not up on a wall. */
        boolean onTheFloor(Arena arena) {
            return Math.abs(body().getLocation().getY() - arena.at(0, 0, 0.0F).getY()) < 0.01;
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == OWNER_MOVES_AT) {
                owner.moveTo(arena.at(0, -2, 90.0F));
            }
            watch(arena, tick);
            ticksInsideABlock += Checks.isInsideABlock(body()) ? 1 : 0;
            noteArrival(tick, OWNER_MOVES_AT);
            if (arrivedAt < 0 || tick < arrivedAt + STAYS_FOR) {
                return null;
            }
            double distance = distanceToOwner();
            String detail = Checks.fmt("arrived %d ticks after its owner moved, %.2f blocks from them %d ticks later, in the yard: %b,"
                    + " on the ground: %b, ticks inside a block: %d; %s; trail: %s; log: %s", arrivedAt - OWNER_MOVES_AT, distance, STAYS_FOR,
                    isInYard(arena, body().getLocation()), onTheFloor(arena), ticksInsideABlock, watched(), trail(), log());
            return verdict(arrivedAt - OWNER_MOVES_AT <= ARRIVE_WITHIN && distance <= FollowSteering.STOP_DISTANCE + 0.5
                    && onTheFloor(arena) && ticksInsideABlock == 0 && jumps == 0 && noWayTicks == 0 && owner.told().isEmpty(), detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail(Checks.fmt("timed out at %s, %.2f blocks from its owner; ticks inside a block: %d; %s; trail: %s;"
                    + " log: %s", where(arena), distanceToOwner(), ticksInsideABlock, watched(), trail(), log()));
        }
    }

    /**
     * Issue 9 in the body test plan: with no way to its owner for a long while, it searches less and less often. Fenced
     * in on all sides by command, its owner standing still 8 blocks off, every search finds no route; the waits
     * between them double from 40 ticks to 400. Over 800 ticks from its first search that makes 5 searches (at 0,
     * 40, 120, 280 and 600), where a search every 40 ticks would make 21. Its owner is told once.
     */
    private static final class SearchesLessOftenWithNoWay extends Following {
        private static final int PEN_DX = -5;
        private static final int WATCH_FOR = 800;
        private int firstNoWayAt = -1;
        private int searchesBefore;

        @Override
        public String id() {
            return "follow_searches_less_often_with_no_way";
        }

        @Override
        public String claim() {
            return "Fenced in with its owner out of reach, the demo companion searches 5 times in 800 ticks, its waits doubling from"
                    + " 40 ticks to 400, and its owner is told once";
        }

        @Override
        public int timeoutTicks() {
            return OWNER_MOVES_AT + 100 + WATCH_FOR;
        }

        @Override
        public void start(Arena arena) {
            NoWayWaits.penAround(arena, PEN_DX, 0);
            startCompanion(arena, OWNER_START_DX, 0);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == OWNER_MOVES_AT) {
                owner.moveTo(arena.at(PEN_DX + 8, 0, 90.0F));
            }
            watch(arena, tick);
            if (firstNoWayAt < 0 && companion.steering().hasNoWay()) {
                firstNoWayAt = tick;
                searchesBefore = companion.steering().searches() - 1;
            }
            if (firstNoWayAt < 0 || tick < firstNoWayAt + WATCH_FOR) {
                return null;
            }
            int searches = companion.steering().searches() - searchesBefore;
            String detail = Checks.fmt("%d searches in the %d ticks from its first; owner told: %s; log: %s", searches, WATCH_FOR,
                    owner.told(), log());
            String said = NoWayWaits.noWayAt(body().getLocation());
            return verdict(searches == 5 && owner.told().equals(List.of(said)) && jumps == 0, detail);
        }
    }

    /**
     * The yard of {@link RoundTrapdoorYard} with its two sides a low wall of thin blocks one block high, panes or
     * bars, conjured by command. The top of one is a strip an eighth of a block wide: on the code before this
     * change the companion jumped onto it and over the wall (2 jumps), as the game would let a mob. It is a wall to
     * go round (player heuristic M7), so it goes round to the gap.
     */
    private static final class RoundLowWallYard extends RoundTrapdoorYard {
        private final Material wall;
        private final String id;
        private final String what;

        RoundLowWallYard(Material wall, String id, String what) {
            this.wall = wall;
            this.id = id;
            this.what = what;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public String claim() {
            return "Its owner on the path by the house in a yard walled at the sides with " + what + " one block high, the demo"
                    + " companion outside goes round to the gap and stands within the stop distance of its owner, on the ground,"
                    + " never inside a block, never jumping and saying nothing";
        }

        @Override
        void buildSides(Arena arena, int dz) {
            arena.block(-5, 1, dz, wall);
            arena.block(4, 1, dz, wall);
        }
    }

    /**
     * Issue 10 in the body test plan, as it walked there: a line of fences on a base one block high, the companion on
     * the base, its owner beyond the fence and below, at a slant of 14 degrees to the fence's line, less than half of
     * 45 degrees, so the nearest of the eight directions towards them runs along the fence, not into it. Walking
     * straight at them, a body meets the fence's rail with its middle 0.075 inside the fence's cell (the rail is
     * 0.375 into it, the body 0.3 wide each side) and slides along it. The fence ends three blocks short of the
     * arena's east end, so there is a way round within reach. Every block is conjured by command on the arena's
     * stone floor; the stand-in owner is moved by the check in one step.
     *
     * <pre>
     *   base     stone at dy 1, dx -15 to 12, dz -5 to 0: its top is the floor the companion walks on
     *   fence    oak fences at dy 2 along dz 0, dx -15 to 12, on the base's south edge
     *   owner    moved from (-14, -2) on the base to (12, 4) on the arena floor; the companion starts at (-12, -2)
     * </pre>
     */
    private static final class FenceLineOnABaseAtASlant extends Following {
        private static final int ARRIVE_WITHIN = 400;
        private int ticksInAFence;
        private int firstInAFenceAt = -1;
        private String firstInAFenceWhere = "";

        @Override
        public String id() {
            return "follow_fence_line_on_a_base_at_a_slant";
        }

        @Override
        public String claim() {
            return "On a base one block high with its owner beyond a line of fences on the base's edge, at a slant of 14 degrees"
                    + " to the fence, the demo companion goes round the fence's end and stands within the stop distance of its"
                    + " owner, its middle never in a fence's cell, saying nothing";
        }

        @Override
        public int timeoutTicks() {
            return OWNER_MOVES_AT + ARRIVE_WITHIN;
        }

        @Override
        public void start(Arena arena) {
            for (int dx = -15; dx <= 12; dx++) {
                for (int dz = -5; dz <= 0; dz++) {
                    arena.block(dx, 1, dz, Material.STONE);
                }
                arena.block(dx, 2, 0, Material.OAK_FENCE);
            }
            startCompanion(arena.at(-14, -2, Arena.FACING_PLUS_X).add(0.0, 1.0, 0.0));
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == OWNER_MOVES_AT) {
                owner.moveTo(arena.at(12, 4, 90.0F));
            }
            watch(arena, tick);
            if (middleIsInAFence(body())) {
                ticksInAFence++;
                if (firstInAFenceAt < 0) {
                    firstInAFenceAt = tick;
                    firstInAFenceWhere = where(arena);
                }
            }
            noteArrival(tick, OWNER_MOVES_AT);
            if (arrivedAt < 0) {
                return null;
            }
            String detail = Checks.fmt("arrived %d ticks after its owner moved, %.2f blocks from them; ticks with its middle in a"
                            + " fence's cell: %d (the first at tick %d at %s); %s; trail: %s; log: %s", arrivedAt - OWNER_MOVES_AT,
                    distanceToOwner(), ticksInAFence, firstInAFenceAt, firstInAFenceWhere, watched(), trail(), log());
            return verdict(ticksInAFence == 0 && noWayTicks == 0 && owner.told().isEmpty(), detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail(Checks.fmt("timed out at %s, %.2f blocks from its owner; ticks with its middle in a fence's cell: %d"
                            + " (the first at tick %d at %s); %s; trail: %s; log: %s", where(arena), distanceToOwner(), ticksInAFence,
                    firstInAFenceAt, firstInAFenceWhere, watched(), trail(), log()));
        }
    }

    /**
     * Issue 10 in the body test plan, where it was left: its body's middle inside a fence's cell, on the base the fence
     * stands on, pressed against the rail, with nowhere to stand on either side at its own height. The base is a curb
     * one block high with a ditch one block deep along its near side, so the ground there is two below the curb's
     * top, as the played world's was below the base; beyond the fence the ground is one below. Its owner is 15
     * blocks off, straight beyond the fence, with a way round the fence's end. The companion appears beside its owner
     * on the far side of the ditch, as one made by {@code /companion fresh} does and one that joins does not; then
     * the check puts its body on the curb with its middle 0.075 inside the fence's cell, as it was found in play,
     * and moves its owner. Every block is conjured by command on the arena's stone floor, the ditch's floor one
     * below it.
     *
     * <pre>
     *   curb     stone bricks at dy 1 along dx 0, dz -5 to 5, oak fences on it at dy 2
     *   ditch    dx -1, dz -5 to 5: the arena floor taken out, stone one block lower
     *   body     put at (-0.425, 0) on the curb's top; owner moved from (-8, -3) to (14, 0)
     * </pre>
     */
    private static final class PutInAFenceCell extends Following {
        private static final int PUT_AT = 10;
        private static final int ARRIVE_WITHIN = 400;
        /** The body's middle this far into the fence's cell from its west edge: its east side then touches the rail. */
        private static final double INTO_THE_FENCE = 0.075;
        private boolean putInAFence;
        private boolean walkedBack;

        @Override
        public String id() {
            return "follow_from_inside_a_fence_cell";
        }

        @Override
        public String claim() {
            return "Its body's middle put inside a fence's cell on a curb, nowhere to stand at its height, its owner 15 blocks off"
                    + " beyond the fence with a way round, the demo companion gets back to where it can stand, goes round and"
                    + " stands within the stop distance of its owner, and never says it has no way";
        }

        @Override
        public int timeoutTicks() {
            return PUT_AT + ARRIVE_WITHIN;
        }

        @Override
        public void start(Arena arena) {
            for (int dz = -5; dz <= 5; dz++) {
                arena.block(0, 1, dz, Material.STONE_BRICKS);
                arena.block(0, 2, dz, Material.OAK_FENCE);
                arena.block(-1, 0, dz, Material.AIR);
                arena.block(-1, -1, dz, Material.STONE);
            }
            startCompanion(arena, -8, -3);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == PUT_AT) {
                Location inTheFence = new Location(arena.world, arena.x(-0.5 + INTO_THE_FENCE), Arena.FLOOR_Y + 2.0, arena.z(0),
                        Arena.FACING_PLUS_X, 0.0F);
                body().teleport(inTheFence);
                owner.moveTo(arena.at(14, 0, 90.0F));
            }
            if (tick == PUT_AT + 1) {
                putInAFence = middleIsInAFence(body());
            }
            watch(arena, tick);
            walkedBack |= companion.steering().isWalkingBack();
            noteArrival(tick, PUT_AT);
            if (arrivedAt < 0) {
                return null;
            }
            String detail = Checks.fmt("put with its middle in a fence's cell: %b; walked back to where it can stand: %b; arrived"
                    + " %d ticks after, %.2f blocks from its owner; logged no way %d time(s); %s; trail: %s; log: %s", putInAFence,
                    walkedBack, arrivedAt - PUT_AT, distanceToOwner(), timesSaid("no way to its owner"), watched(), trail(), log());
            return verdict(putInAFence && timesSaid("no way to its owner") == 0 && owner.told().isEmpty(), detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail(Checks.fmt("timed out at %s, %.2f blocks from its owner; put with its middle in a fence's cell: %b;"
                            + " walked back to where it can stand: %b; logged no way %d time(s); %s; trail: %s; log: %s", where(arena),
                    distanceToOwner(), putInAFence, walkedBack, timesSaid("no way to its owner"), watched(), trail(), log()));
        }
    }

    /**
     * The longest drop the walk rules allow, a fall of 3.0 from floor to floor, off a slab: from a stone slab on a
     * platform three blocks high onto stone slabs on the arena floor. The game's fall damage is a whole number,
     * rounded down: the fall less the safe fall distance of 3 ({@code LivingEntity.calculateFallDamage} with
     * {@code Mth.floor}, 26.3), so a fall of 3.0 costs nothing. A drop of three blocks onto the bare floor, a fall of
     * 3.5, is not taken: from floor to floor it is more than 3 ({@code StepsTest}); on this platform with no slabs
     * below, the companion says it has no way. At the edge, its middle out over the drop while it still stands on the
     * slab, it steps off: it does not take that for a cell it cannot stand in and walk back. The platform and the slabs
     * are conjured by command on the arena's stone floor, with the arena's roof taken off over it; the stand-in owner
     * is moved by the check in one step.
     *
     * <pre>
     *   platform  stone at dy 1 to 3, a stone slab (its lower half) at dy 4, dx -13 to -6, dz -3 to 3: floor at 4.5
     *   below     a stone slab (its lower half) at dy 1, dx -5 to 8, dz -4 to 4: floor at 1.5
     *   owner     moved from (-11, 0) on the platform to (4, 0) on the arena floor; the companion starts at (-9, 0)
     * </pre>
     */
    private static final class DownASlabDropUnhurt extends Following {
        private static final double FLOOR_ABOVE = 3.5;
        private static final double FALL = 3.0;
        private static final int ARRIVE_WITHIN = 200;
        private static final int WATCH_FROM_TICK = 5;
        private double startHealth = -1.0;
        private double highest = -Double.MAX_VALUE;
        private double lowest = Double.MAX_VALUE;
        private boolean walkedBack;

        @Override
        public String id() {
            return "follow_down_a_slab_drop_unhurt";
        }

        @Override
        public String claim() {
            return "Following its owner down off a slab onto a slab, a fall of 3.0 from floor to floor, the most the walk rules"
                    + " take, the demo companion walks off without turning back, takes no damage and stands within the stop distance"
                    + " of its owner";
        }

        @Override
        public int timeoutTicks() {
            return OWNER_MOVES_AT + ARRIVE_WITHIN;
        }

        @Override
        public void start(Arena arena) {
            for (int dx = -14; dx <= -4; dx++) {
                for (int dz = -4; dz <= 4; dz++) {
                    arena.block(dx, 5, dz, Material.AIR);
                }
            }
            for (int dx = -13; dx <= -6; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
                    for (int dy = 1; dy <= 3; dy++) {
                        arena.block(dx, dy, dz, Material.STONE);
                    }
                    arena.block(dx, 4, dz, Material.STONE_SLAB);
                }
            }
            for (int dx = -5; dx <= 8; dx++) {
                for (int dz = -4; dz <= 4; dz++) {
                    arena.block(dx, 1, dz, Material.STONE_SLAB);
                }
            }
            startCompanion(arena.at(-11, 0, Arena.FACING_PLUS_X).add(0.0, FLOOR_ABOVE, 0.0));
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == WATCH_FROM_TICK) {
                startHealth = body().getHealth();
            }
            if (tick == OWNER_MOVES_AT) {
                owner.moveTo(arena.at(4, 0, 90.0F));
            }
            watch(arena, tick);
            walkedBack |= companion.steering().isWalkingBack();
            if (tick >= WATCH_FROM_TICK) {
                highest = Math.max(highest, body().getLocation().getY());
                lowest = Math.min(lowest, body().getLocation().getY());
            }
            noteArrival(tick, OWNER_MOVES_AT);
            if (arrivedAt < 0) {
                return null;
            }
            double fell = highest - lowest;
            String detail = Checks.fmt("fell %.3f blocks from floor to floor; health %.1f before, %.1f after; walked back: %b; arrived"
                    + " %d ticks after its owner moved; %s; log: %s", fell, startHealth, body().getHealth(), walkedBack,
                    arrivedAt - OWNER_MOVES_AT, watched(), log());
            return verdict(Math.abs(fell - FALL) < 0.01 && body().getHealth() == startHealth && timesSaid("took") == 0
                    && !walkedBack, detail);
        }
    }

    /**
     * Two drops of three in a row on a way round: off a platform six blocks high onto a step one block wide and three
     * high along its east edge, then off the step to the arena floor. A fence across the platform, open at one end,
     * puts the companion on a way round before it reaches the edge, so it takes both drops as legs of a route. Each
     * drop costs nothing; carried past the step before it lands, it falls six at once and takes 3. A body walking off
     * an edge keeps moving across while it falls ({@link Walker}), so it must keep aiming at the step until it is down
     * on it. Without the fence (issue 42) it walks straight at its owner and must do the same: it lands on the step.
     * The platform, the fence and the step are conjured by command on the arena's stone floor, with the arena's
     * roof taken off over them; the stand-in owner is moved by the check in one step.
     *
     * <pre>
     *   platform  stone at dy 1 to 6, dx -13 to -6, dz -3 to 3: floor at 7
     *   fence     oak fences at dy 7 along dx -10, dz -3 to 2: a gap at dz 3 (not in the check without a fence)
     *   step      stone at dy 1 to 3, dx -5, dz -3 to 3: floor at 4
     *   owner     moved from (-13, -2) on the platform to (5, -2) on the arena floor; the companion starts at (-11, -2)
     * </pre>
     */
    private static final class DownTwoDropsOnAWayRound extends Following {
        private static final double PLATFORM_ABOVE = 6.0;
        /** The step is one block wide: walking off the platform, a body carried on towards the next leg passes it. */
        private static final int STEP_DX = -5;
        /** Where the two falls end, above the arena's floor block: on the step (stone at dy 1 to 3), then the floor. */
        private static final List<Long> STEP_THEN_FLOOR = List.of(4L, 1L);
        private static final int ARRIVE_WITHIN = 300;
        private static final int WATCH_FROM_TICK = 5;
        private double startHealth = -1.0;
        private double longestFall;
        private double fallFrom = Double.NaN;
        private double groundFeet;
        private String groundWhere = "";
        private String leftAt = "";
        private final List<String> fallen = new ArrayList<>();
        private final boolean fenced;
        /** How high it landed after each fall over half a block, in whole blocks above the arena's floor block. */
        private final List<Long> landings = new ArrayList<>();
        private int searchesBefore;

        DownTwoDropsOnAWayRound(boolean fenced) {
            this.fenced = fenced;
        }

        @Override
        public String id() {
            return fenced ? "follow_down_two_drops_on_a_way_round" : "follow_down_two_drops_walking_straight";
        }

        @Override
        public String claim() {
            if (!fenced) {
                return "Walking straight at its owner, with no fence to put it on a way round and without one search,"
                        + " the demo companion falls twice, off a platform onto a step and off the step onto the floor,"
                        + " no more than a safe drop each time, and takes no damage";
            }
            return "Going round to its owner by two drops of three in a row, off a platform onto a step and off the step, the"
                    + " demo companion lands on the step before it takes the second, takes no damage and stands within the stop"
                    + " distance of its owner";
        }

        @Override
        public int timeoutTicks() {
            return OWNER_MOVES_AT + ARRIVE_WITHIN;
        }

        @Override
        public void start(Arena arena) {
            for (int dx = -14; dx <= 0; dx++) {
                for (int dz = -5; dz <= 5; dz++) {
                    arena.block(dx, 5, dz, Material.AIR);
                }
            }
            for (int dx = -13; dx <= -6; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
                    for (int dy = 1; dy <= 6; dy++) {
                        arena.block(dx, dy, dz, Material.STONE);
                    }
                }
            }
            for (int dz = -3; dz <= 2 && fenced; dz++) {
                arena.block(-10, 7, dz, Material.OAK_FENCE);
            }
            for (int dz = -3; dz <= 3; dz++) {
                for (int dy = 1; dy <= 3; dy++) {
                    arena.block(STEP_DX, dy, dz, Material.STONE);
                }
            }
            startCompanion(arena.at(-13, -2, Arena.FACING_PLUS_X).add(0.0, PLATFORM_ABOVE, 0.0));
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == WATCH_FROM_TICK) {
                startHealth = body().getHealth();
            }
            if (tick == OWNER_MOVES_AT) {
                searchesBefore = companion.steering().searches();
                owner.moveTo(arena.at(5, -2, 90.0F));
            }
            watch(arena, tick);
            if (tick >= WATCH_FROM_TICK) {
                noteFall(arena);
            }
            noteArrival(tick, OWNER_MOVES_AT);
            if (arrivedAt < 0) {
                return null;
            }
            int searches = companion.steering().searches() - searchesBefore;
            boolean straight = !wentRound && searches == 0 && landings.equals(STEP_THEN_FLOOR);
            String detail = Checks.fmt("falls over half a block: %s; %d searches since its owner moved; health %.1f"
                            + " before, %.1f after; arrived %d ticks after its owner moved, %.2f blocks from them; %s;"
                            + " trail: %s; log: %s", fallen, searches, startHealth,
                    body().getHealth(), arrivedAt - OWNER_MOVES_AT, distanceToOwner(), watched(), trail(), log());
            return verdict(longestFall <= Steps.SAFE_DROP + 0.01 && body().getHealth() == startHealth && timesSaid("took") == 0
                    && (fenced ? wentRound : straight) && owner.told().isEmpty(), detail);
        }

        /**
         * A fall is measured from the highest its feet were since it last stood on the ground to where it lands. Each one
         * over half a block is kept for the detail: where it left the ground, and where it landed.
         */
        private void noteFall(Arena arena) {
            double feet = body().getLocation().getY();
            if (!body().isOnGround()) {
                if (Double.isNaN(fallFrom)) {
                    fallFrom = groundFeet;
                    leftAt = groundWhere;
                }
                fallFrom = Math.max(fallFrom, feet);
                return;
            }
            if (!Double.isNaN(fallFrom) && fallFrom - feet > 0.5) {
                fallen.add(Checks.fmt("%.3f from %s to %s", fallFrom - feet, leftAt, where(arena)));
                longestFall = Math.max(longestFall, fallFrom - feet);
                landings.add(Math.round(feet - Arena.FLOOR_Y));
            }
            fallFrom = Double.NaN;
            groundFeet = feet;
            groundWhere = where(arena);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail(Checks.fmt("timed out at %s, %.2f blocks from its owner; falls over half a block: %s; health"
                            + " %.1f before, %.1f now; %s; trail: %s; log: %s", where(arena), distanceToOwner(), fallen,
                    startHealth, body().getHealth(), watched(), trail(), log()));
        }
    }
}
