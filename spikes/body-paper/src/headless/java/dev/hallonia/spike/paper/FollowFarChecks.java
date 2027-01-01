package dev.hallonia.spike.paper;

import static dev.hallonia.spike.paper.HeldArea.UNLOAD_WITHIN;

import dev.hallonia.spike.core.BodyPresence;
import dev.hallonia.spike.core.TimeAway;
import dev.hallonia.spike.paper.world.FollowSteering;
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
     * Their owner gone 200 blocks off in the very tick their body goes with their area, before their steering has had a
     * tick to see them gone. A real unload: the demo companion follows their owner on the floor of a {@link HeldArea};
     * on tick 20 the check lets the floor's chunk go, with their owner still beside them (a stand-in, who holds no
     * chunk loaded). The wait for the body to go is bounded and its ticks are in the detail. The check looks each tick,
     * before the companion's tick, for their body no longer valid, and on that tick reads that the area is not full, so
     * that the body is known to have gone because the area unloaded, and moves their owner 200 blocks off; the
     * companion's tick that follows is the first to find the body gone. No body comes while the chunk stays
     * unloaded, so their owner is told that they cannot keep up, and where they wait, on that tick. 40 ticks after, the
     * area is held again with their owner still away, and their next body says nothing more: the line is told once in
     * all, up to the verdict, 10 seconds and more after the unload, so never that they are too far away either (the
     * owner, 2026-12-07; the loop contract, W3).
     */
    private static final class UnloadedBeforeItsNextTick extends WayRoundChecks.Following {
        private static final int LET_GO_AT = 20;
        private static final int HELD_AGAIN_AFTER = 40;
        private HeldArea area;
        private FloorCount floor;
        private GoneWithItsArea watch;
        private Location away;
        private Location stood;
        private int unloadedAt = -1;
        private int heldAgainAt = -1;
        private int backAt = -1;
        private List<String> toldOnUnloadTick = List.of();
        private int heardBeforeThisTick;

        @Override
        public String id() {
            return "follow_unloaded_as_its_owner_went_says_it_cannot_keep_up";
        }

        @Override
        public String claim() {
            return "Their body gone with their area unloaded in the tick their owner went 200 blocks off, the demo"
                    + " companion's owner is told once, on that tick, that they cannot keep up and where they wait, and"
                    + " nothing more, their next body included";
        }

        @Override
        public int timeoutTicks() {
            return LET_GO_AT + UNLOAD_WITHIN + TimeAway.TOO_FAR_AWAY_TICKS + 30;
        }

        @Override
        public void start(Arena arena) {
            area = HeldArea.besideArena(arena);
            floor = new FloorCount(area);
            watch = new GoneWithItsArea(area);
            away = arena.at(200, 0, 90.0F);
            startCompanion(area.place());
        }

        @Override
        void beforeCompanionTick(int tick) {
            watch.look(tick, body(), () -> {
                stood = body().getLocation();
                owner.moveTo(away);
            });
            heardBeforeThisTick = owner.told().size();
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            floor.watch(tick);
            if (tick == LET_GO_AT) {
                watch.letGo(tick);
            }
            if (unloadedAt < 0 && fresh.stream().anyMatch(line -> line.startsWith(BodyPresence.UNLOADED_PREFIX))) {
                unloadedAt = tick;
                toldOnUnloadTick = List.copyOf(owner.told().subList(heardBeforeThisTick, owner.told().size()));
            }
            if (unloadedAt < 0) {
                return tick > LET_GO_AT + UNLOAD_WITHIN ? finish(Outcome.fail(Checks.fmt("their body never"
                        + " went with their area, let go at tick %d, %d ticks before; the area still full: %b; log: %s",
                        LET_GO_AT, tick - LET_GO_AT, area.isFull(), log()))) : null;
            }
            if (stood == null) {
                return finish(Outcome.fail(Checks.fmt("their body went with the area at tick %d, but the check never"
                        + " saw it gone before the companion's tick, so their owner was not moved; log: %s", unloadedAt,
                        log())));
            }
            if (tick == unloadedAt + HELD_AGAIN_AFTER) {
                floor.holdAgain(tick);
                heldAgainAt = tick;
            } else if (heldAgainAt >= 0 && backAt < 0 && fresh.contains("body spawned")) {
                backAt = tick;
            }
            if (tick < unloadedAt + TimeAway.TOO_FAR_AWAY_TICKS + 20) {
                return null;
            }
            List<String> expected = List.of(Checks.fmt("Ranger cannot keep up with you. They wait at %d %d %d.", stood.getBlockX(),
                    stood.getBlockY(), stood.getBlockZ()));
            String detail = Checks.fmt("let go at tick %d; their body first seen gone at tick %d, the area full then:"
                            + " %b; went with the area at tick %d, %d ticks after the let-go; their owner went 200"
                            + " blocks off at tick %d; told on that tick: %s; held again at tick %d, full at tick %d;"
                            + " next body at tick %d; told in all by tick %d: %s; log: %s", LET_GO_AT, watch.seenAt(),
                    watch.fullWhenGone(), unloadedAt, unloadedAt - LET_GO_AT, watch.seenAt(), toldOnUnloadTick,
                    heldAgainAt, floor.fullAt(), backAt, tick, owner.told(), log());
            return finish(verdict(!watch.fullWhenGone() && watch.seenAt() == unloadedAt
                    && toldOnUnloadTick.equals(expected)
                    && backAt > heldAgainAt && owner.told().equals(expected), detail));
        }

        private Outcome finish(Outcome outcome) {
            companion.remove();
            area.putBack();
            return outcome;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return finish(Outcome.fail(Checks.fmt("timed out: let go at tick %d, went at tick %d, owner went at tick"
                    + " %d, held again at tick %d, next body at tick %d; owner told: %s; log: %s", LET_GO_AT,
                    unloadedAt, watch.seenAt(), heldAgainAt, backAt, owner.told(), log())));
        }

        @Override
        public void onThrow(Arena arena) {
            if (area != null) {
                area.putBack();
            }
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
