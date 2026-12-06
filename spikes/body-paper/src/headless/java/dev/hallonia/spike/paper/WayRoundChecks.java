package dev.hallonia.spike.paper;

import java.util.List;
import org.bukkit.Location;
import org.bukkit.Material;

/**
 * Following its owner round what it cannot cross: a fence is gone round, not hopped. The demo companion is
 * run whole beside a stand-in owner. Every house wall, fence and gate in these arenas is conjured by command
 * on the arena's flat stone floor, which the harness itself lays; nothing was grown or built by playing.
 * They prove what the server does, not what a client draws.
 */
final class WayRoundChecks {
    private WayRoundChecks() {
    }

    static List<Check> all() {
        return List.of(new RoundFencedYard());
    }

    /**
     * The defect the owner met in play (issue 5 in the body test plan): a yard against a house wall, fenced on
     * its near side and its front, with a fence on the far side that leaves a gap by the house. The companion
     * stands outside the near fence, by the corner where it meets the wall, beside its owner. The owner then
     * runs round the fenced front and in at the far gap, faster than the companion notices: the stand-in is
     * moved in one step to a spot inside the yard, 7 blocks from the companion with the near fence between.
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
    static class RoundFencedYard extends ScriptedCompanionCheck {
        static final int OWNER_START_DX = -7;
        static final int YARD_DZ = -3;
        static final int OWNER_INSIDE_DX = 0;
        static final int OWNER_MOVES_AT = 20;
        /** About 30 blocks round at a walk of 4.3 blocks a second is 140 ticks; this allows twice that. */
        static final int ARRIVE_WITHIN = 300;
        private static final int STAYS_FOR = 20;
        double floorY;
        int jumps;
        int firstJumpAt = -1;
        String firstJumpWhere = "";
        int arrivedAt = -1;
        private boolean wasOnGround = true;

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
            floorY = arena.at(0, 0, 0.0F).getY();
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

        /** Where the owner goes: inside the yard, facing back towards the companion. */
        Location ownerInside(Arena arena) {
            return arena.at(OWNER_INSIDE_DX, YARD_DZ, 90.0F);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == OWNER_MOVES_AT) {
                owner.moveTo(ownerInside(arena));
            }
            watchJumps(arena, tick);
            double distance = FollowSteering.horizontalDistance(body().getLocation(), owner.location());
            if (tick > OWNER_MOVES_AT && arrivedAt < 0 && distance <= FollowSteering.STOP_DISTANCE) {
                arrivedAt = tick;
            }
            if (arrivedAt < 0 || tick < arrivedAt + STAYS_FOR) {
                return null;
            }
            String detail = Checks.fmt("arrived %d ticks after its owner moved, %.2f blocks from them %d ticks later; jumps: %d;"
                            + " owner told: %s", arrivedAt - OWNER_MOVES_AT, distance, STAYS_FOR, jumps, owner.told());
            return verdict(arrivedAt - OWNER_MOVES_AT <= ARRIVE_WITHIN && distance <= FollowSteering.STOP_DISTANCE + 0.5
                    && jumps == 0 && owner.told().isEmpty(), detail);
        }

        /** Counts each time the body leaves the floor, and where it was the first time. */
        void watchJumps(Arena arena, int tick) {
            Location at = body().getLocation();
            boolean onGround = at.getY() < floorY + 0.01;
            if (wasOnGround && !onGround) {
                jumps++;
                if (firstJumpAt < 0) {
                    firstJumpAt = tick;
                    firstJumpWhere = Checks.fmt("(%.2f, %.2f)", at.getX() - arena.x(0), at.getZ() - arena.z(0));
                }
            }
            wasOnGround = onGround;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            Location at = body().getLocation();
            return Outcome.fail(Checks.fmt("never stood within %.1f blocks of its owner; it ended at (%.2f, %.2f), %.2f blocks"
                            + " from them; jumps: %d, the first at tick %d at %s; owner told: %s; log: %s",
                    FollowSteering.STOP_DISTANCE, at.getX() - arena.x(0), at.getZ() - arena.z(0),
                    FollowSteering.horizontalDistance(at, owner.location()), jumps, firstJumpAt, firstJumpWhere, owner.told(), log()));
        }
    }
}
