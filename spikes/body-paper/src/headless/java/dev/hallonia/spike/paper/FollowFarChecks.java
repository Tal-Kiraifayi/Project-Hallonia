package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.TimeAway;
import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;

/**
 * Following an owner far off, on foot, never put beside them (owner, 2026-12-05: "Ranger should not be teleporting
 * to me"). The arena's floor is lengthened by command into a stone strip 47 blocks long and 7 wide, and any wall
 * on it is conjured by command too; the stand-in owner is moved by the check in one step, as a player who ran,
 * rode or was teleported there would be. They prove what the server does, not what a client draws.
 */
final class FollowFarChecks {
    /** The strip runs from dx -23 to 23: the chunks the arena keeps loaded reach that far each way. */
    private static final int STRIP_HALF_LENGTH = 23;
    private static final int STRIP_HALF_WIDTH = 3;
    private static final int OWNER_MOVES_AT = 20;
    /** The most a walking or sprinting body moves in one tick is about 0.3 blocks; anything over a block is a jump in place. */
    private static final double MOST_IN_ONE_TICK = 1.0;

    private FollowFarChecks() {
    }

    static List<Check> all() {
        return List.of(new LongWalk(false), new LongWalk(true), new CannotKeepUp(), new UnloadedBeforeItsNextTick());
    }

    /**
     * Its owner gone 200 blocks off, and its body unloaded with its chunk in that same tick, before its steering has had
     * a tick to see them gone (here by Entity#remove, its chunk staying loaded, as the arrival checks stand in for an
     * unloaded chunk). In the game the chunk stays unloaded and no new body comes to say anything, so its owner is told
     * that it cannot keep up, and where it waits, on the tick its body goes; and only once, though here a new body
     * stands there at once. Back at once, it is never told that it is too far away: that line comes only after 10
     * seconds gone (the owner, 2026-12-07; the loop contract, W3; until then it came on the same tick, after this one). The
     * lines are judged as told on the unload's tick, and the whole list 10 seconds and more after it.
     */
    private static final class UnloadedBeforeItsNextTick extends WayRoundChecks.Following {
        private static final int GONE_AT = 20;
        private static final int VERDICT_AT = GONE_AT + TimeAway.TOO_FAR_AWAY_TICKS + 20;
        private Location stood;
        private int unloadedAt = -1;
        private List<String> toldOnUnloadTick = List.of();
        private int heardBeforeThisTick;

        @Override
        public String id() {
            return "follow_unloaded_as_its_owner_went_says_it_cannot_keep_up";
        }

        @Override
        public String claim() {
            return "Its body unloaded with its chunk in the tick its owner went 200 blocks off, the demo companion's owner is told"
                    + " once, on that tick, that it cannot keep up and where it waits, and, back at once, never that it is too far"
                    + " away";
        }

        @Override
        public int timeoutTicks() {
            return VERDICT_AT + 10;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, -8, 0);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (unloadedAt < 0 && fresh.stream().anyMatch(line -> line.startsWith("unloaded with its chunk"))) {
                unloadedAt = tick;
                toldOnUnloadTick = List.copyOf(owner.told().subList(heardBeforeThisTick, owner.told().size()));
            }
            heardBeforeThisTick = owner.told().size();
            if (tick == GONE_AT) {
                stood = body().getLocation();
                owner.moveTo(arena.at(200, 0, 90.0F));
                body().remove();
            }
            if (tick < VERDICT_AT) {
                return null;
            }
            List<String> expected = List.of(Checks.fmt("Ranger cannot keep up with you. They wait at %d %d %d.", stood.getBlockX(),
                    stood.getBlockY(), stood.getBlockZ()));
            String detail = Checks.fmt("unloaded at tick %d, its owner told on that tick: %s; told in all: %s; log: %s", unloadedAt,
                    toldOnUnloadTick, owner.told(), log());
            return verdict(unloadedAt > GONE_AT && toldOnUnloadTick.equals(expected) && owner.told().equals(expected), detail);
        }
    }

    /** The stone strip, conjured by command at the arena's floor height, with room over it. */
    private static void lengthenFloor(Arena arena) {
        for (int dx = -STRIP_HALF_LENGTH; dx <= STRIP_HALF_LENGTH; dx++) {
            for (int dz = -STRIP_HALF_WIDTH; dz <= STRIP_HALF_WIDTH; dz++) {
                arena.block(dx, 0, dz, Material.STONE);
                for (int dy = 1; dy <= 3; dy++) {
                    arena.block(dx, dy, dz, Material.AIR);
                }
            }
        }
    }

    /**
     * Its owner moved 40 blocks along the strip in one step. On open ground it walks and sprints the whole way. With
     * a wall two high across the strip near its start, open only at its edge, its owner is beyond its search's reach
     * (32 blocks) when it meets the wall: its first leg goes through the gap towards them, and it searches again
     * from there. Either way its body never moves more than a block between two ticks, and nothing is said.
     */
    private static final class LongWalk extends WayRoundChecks.Following {
        private static final int COMPANION_DX = -21;
        private static final int OWNER_TO_DX = 19;
        private static final int WALL_DX = -18;
        private static final int ARRIVE_WITHIN = 400;
        private final boolean wall;
        private Location last;
        private double mostInOneTick;
        private int sprintTicks;

        LongWalk(boolean wall) {
            this.wall = wall;
        }

        @Override
        public String id() {
            return wall ? "follow_long_walk_round_a_wall" : "follow_long_walk_open_ground";
        }

        @Override
        public String claim() {
            return "Its owner 40 blocks off" + (wall ? ", beyond a wall with a gap at its edge," : " across open ground,")
                    + " the demo companion gets to them on foot, sprinting, never moving more than a block in a tick and"
                    + " saying nothing";
        }

        @Override
        public int timeoutTicks() {
            return OWNER_MOVES_AT + ARRIVE_WITHIN;
        }

        @Override
        public void start(Arena arena) {
            lengthenFloor(arena);
            if (wall) {
                for (int dz = -STRIP_HALF_WIDTH; dz < STRIP_HALF_WIDTH; dz++) {
                    arena.block(WALL_DX, 1, dz, Material.STONE);
                    arena.block(WALL_DX, 2, dz, Material.STONE);
                }
            }
            startCompanion(arena.at(COMPANION_DX - 2, 0, Arena.FACING_PLUS_X));
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == OWNER_MOVES_AT) {
                owner.moveTo(arena.at(OWNER_TO_DX, 0, 90.0F));
            }
            watch(arena, tick);
            Location at = body().getLocation();
            if (last != null) {
                mostInOneTick = Math.max(mostInOneTick, at.distance(last));
            }
            last = at;
            sprintTicks += companion.steering().isSprinting() ? 1 : 0;
            noteArrival(tick, OWNER_MOVES_AT);
            if (arrivedAt < 0) {
                return null;
            }
            String detail = Checks.fmt("arrived %d ticks after its owner moved 40 blocks off, %.2f blocks from them; most moved in"
                            + " one tick %.3f; sprinting %d ticks; %s; trail: %s; log: %s", arrivedAt - OWNER_MOVES_AT, distanceToOwner(),
                    mostInOneTick, sprintTicks, watched(), trail(), log());
            return verdict(mostInOneTick <= MOST_IN_ONE_TICK && sprintTicks > 0 && wentRound == wall && noWayTicks == 0
                    && owner.told().isEmpty() && timesSaid("cannot keep up") == 0 && timesSaid("body spawned") == 1, detail);
        }
    }

    /**
     * Its owner goes out of every reach: 200 blocks along the arena's line, then on 10 blocks more, then into another
     * world. It stands where it was and its owner is told once where it waits. Its owner comes back within 10 blocks:
     * it walks to them. Out of reach again after that, it says so again.
     */
    private static final class CannotKeepUp extends WayRoundChecks.Following {
        private static final int GONE_AT = 20;
        private static final int ON_AGAIN_AT = 60;
        private static final int OTHER_WORLD_AT = 100;
        private static final int BACK_AT = 140;
        private static final int GONE_AGAIN_AFTER = 20;
        private static final int VERDICT_AFTER = 20;
        private Location standingAt;
        private double movedWhileBehind;
        private List<String> toldBeforeBack = List.of();
        private int goneAgainAt = -1;
        private String otherWorld = "none";

        @Override
        public String id() {
            return "follow_cannot_keep_up";
        }

        @Override
        public String claim() {
            return "Its owner 200 blocks off and then in another world, the demo companion stands where it is and its owner is"
                    + " told once that it cannot keep up and where it waits; back within reach, it walks to them; out of reach"
                    + " again, it says so again";
        }

        @Override
        public int timeoutTicks() {
            return BACK_AT + 300;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, -8, 0);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            script(arena, tick);
            watch(arena, tick);
            if (tick == GONE_AT + 1) {
                standingAt = body().getLocation();
            }
            if (standingAt != null && tick < BACK_AT) {
                movedWhileBehind = Math.max(movedWhileBehind, FollowSteering.horizontalDistance(standingAt, body().getLocation()));
            }
            if (tick == BACK_AT) {
                toldBeforeBack = List.copyOf(owner.told());
            }
            noteArrival(tick, BACK_AT);
            if (goneAgainAt < 0 || tick < goneAgainAt + VERDICT_AFTER) {
                return null;
            }
            String said = Checks.fmt("Ranger cannot keep up with you. They wait at %d %d %d.", standingAt.getBlockX(),
                    standingAt.getBlockY(), standingAt.getBlockZ());
            String detail = Checks.fmt("moved %.2f blocks while behind; told before its owner came back: %s; came %d ticks after"
                            + " they came back; told in all: %s; logged cannot keep up %d time(s); another world tried: %s; log: %s",
                    movedWhileBehind, toldBeforeBack, arrivedAt - BACK_AT, owner.told(), timesSaid("cannot keep up"), otherWorld, log());
            return verdict(movedWhileBehind < 0.3 && toldBeforeBack.equals(List.of(said)) && arrivedAt > BACK_AT
                    && owner.told().size() == 2 && owner.told().get(1).startsWith("Ranger cannot keep up with you. They wait at ")
                    && timesSaid("cannot keep up") == 2 && timesSaid("body spawned") == 1, detail);
        }

        /** What the owner does, by tick. */
        private void script(Arena arena, int tick) {
            if (tick == GONE_AT) {
                owner.moveTo(arena.at(200, 0, 90.0F));
            } else if (tick == ON_AGAIN_AT) {
                owner.moveTo(arena.at(210, 0, 90.0F));
            } else if (tick == OTHER_WORLD_AT) {
                World other = Bukkit.getWorlds().stream().filter(world -> world != arena.world).findFirst().orElse(null);
                if (other != null) {
                    otherWorld = other.getEnvironment().name();
                    owner.moveTo(new Location(other, 0.5, 100.0, 0.5));
                }
            } else if (tick == BACK_AT) {
                owner.moveTo(arena.at(2, 0, 90.0F));
            } else if (arrivedAt >= 0 && goneAgainAt < 0 && tick >= arrivedAt + GONE_AGAIN_AFTER) {
                goneAgainAt = tick;
                owner.moveTo(arena.at(-300, 0, 90.0F));
            }
        }
    }
}
