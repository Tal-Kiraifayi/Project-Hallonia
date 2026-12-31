package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.WayTurns;
import dev.hallonia.spike.paper.companion.StartingItems;
import dev.hallonia.spike.paper.world.FollowSteering;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Mannequin;

/**
 * Turns for the search for a way across companions (issue 458, slice 3; docs/search-cost-design.md, section 6; core
 * {@link WayTurns}). Six companions, each fenced in on its own with its leader out of reach of every way, all following
 * on the same server ticks, with turns of their own for the check (the server's tick, as the plugin's).
 */
final class SearchTurnChecks {
    private SearchTurnChecks() {
    }

    static List<Check> all() {
        return List.of(new SixAskTogether(), new OneQueueForTheServer());
    }

    /**
     * Six fenced in, each asking for a search on the tick it can first stand: five start on that tick and the sixth on
     * the next, none is passed over, and the sixth, while it waits, is not "without a way". The pens are conjured by
     * command on the arena's floor, 4 blocks apart; the leaders are places 5 blocks beyond each pen. Tested on a
     * server (GitHub run 104, five of five); the unit tests of {@link WayTurns} hold the rule, and this check is how
     * the platform code is seen to ask them.
     */
    private static final class SixAskTogether implements Check {
        private static final int COMPANIONS = 6;
        private static final int PEN_SPACING = 4;
        private static final int FIRST_PEN_DX = -10;
        private static final int LEADER_DZ = 5;
        /** Long enough to see the first round of searches and the second one, after a wait of 40 ticks. */
        private static final int WATCH_TICKS_AFTER_FIRST = 50;
        private final List<Mannequin> bodies = new ArrayList<>();
        private final List<FollowSteering> steerings = new ArrayList<>();
        private final List<Location> leaders = new ArrayList<>();
        /** How many searches started on each tick, by the tick's number: a check's first tick is 1. */
        private final Map<Integer, Integer> madeOnTick = new HashMap<>();
        private int firstSearchTick = -1;
        private int mostInATick;
        private boolean waitingCalledNoWay;
        private boolean sawAWaiter;
        private final int[] firstSearch = new int[COMPANIONS];

        @Override
        public String id() {
            return "follow_six_asking_together_five_start_the_sixth_next_tick";
        }

        @Override
        public String claim() {
            return "Six companions, each fenced in with its owner out of reach, all asking for a search on the "
                    + "same tick: five start on it and the sixth on the next, none starts later than that and none "
                    + "is passed over, no tick has more than five, and the one that waits is not told or taken as "
                    + "having no way";
        }

        @Override
        public int timeoutTicks() {
            return 200;
        }

        @Override
        public void start(Arena arena) {
            WayTurns turns = new WayTurns(Bukkit::getCurrentTick);
            for (int i = 0; i < COMPANIONS; i++) {
                int dx = FIRST_PEN_DX + i * PEN_SPACING;
                for (int fx = -1; fx <= 1; fx++) {
                    for (int fz = -1; fz <= 1; fz++) {
                        if (fx != 0 || fz != 0) {
                            arena.block(dx + fx, 1, fz, Material.OAK_FENCE);
                        }
                    }
                }
                Mannequin body = arena.mannequin(dx, 0);
                bodies.add(body);
                steerings.add(new FollowSteering(body, () -> true, turns));
                leaders.add(arena.at(dx, LEADER_DZ, 90.0F));
                firstSearch[i] = -1;
            }
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            int made = 0;
            for (int i = 0; i < COMPANIONS; i++) {
                FollowSteering steering = steerings.get(i);
                int before = steering.searches();
                steering.tick(leaders.get(i));
                int now = steering.searches() - before;
                made += now;
                if (now > 0 && firstSearch[i] < 0) {
                    firstSearch[i] = tick;
                }
                if (steering.isWaitingForATurn()) {
                    sawAWaiter = true;
                    waitingCalledNoWay |= steering.hasNoWay() || steering.isLeftBehind();
                }
            }
            madeOnTick.put(tick, made);
            mostInATick = Math.max(mostInATick, made);
            if (firstSearchTick < 0 && made > 0) {
                firstSearchTick = tick;
            }
            if (firstSearchTick < 0 || tick < firstSearchTick + WATCH_TICKS_AFTER_FIRST) {
                return null;
            }
            int asFirst = madeOnTick.get(firstSearchTick);
            int asNext = madeOnTick.get(firstSearchTick + 1);
            boolean eachSearchedOnTime = true;
            for (int i = 0; i < COMPANIONS; i++) {
                int expected = firstSearchTick + (i < WayTurns.MOST_AT_ONCE ? 0 : 1);
                eachSearchedOnTime &= firstSearch[i] == expected;
            }
            String detail = Checks.fmt("first search on tick %d: %d on it, %d on the next; most in one tick: %d; first "
                    + "search of each (tick): %s; a waiter seen: %b; a waiter taken as without a way: %b",
                    firstSearchTick, asFirst, asNext, mostInATick, java.util.Arrays.toString(firstSearch), sawAWaiter,
                    waitingCalledNoWay);
            boolean pass = asFirst == WayTurns.MOST_AT_ONCE && asNext == 1 && mostInATick <= WayTurns.MOST_AT_ONCE
                    && eachSearchedOnTime && sawAWaiter && !waitingCalledNoWay;
            return pass ? Outcome.pass(detail) : Outcome.fail(detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail(Checks.fmt("timed out; first search of each (tick): %s; most in one tick: %d",
                    java.util.Arrays.toString(firstSearch), mostInATick));
        }
    }

    /**
     * Companions made the way the product makes them ({@link DemoCompanion}'s constructor, with the plugin's one set of
     * beds) hold one and the same {@link WayTurns}, the server's, so that their searches share the five a tick. A
     * queue of each would let every companion start at once and the check above, which builds its own, would not see.
     */
    private static final class OneQueueForTheServer implements Check {
        @Override
        public String id() {
            return "follow_companions_of_one_server_share_one_search_queue";
        }

        @Override
        public String claim() {
            return "Two companions made the way the plugin makes them hold the same turns for the search for a way, "
                    + "and they are the turns of the server's set of beds";
        }

        @Override
        public int timeoutTicks() {
            return 20;
        }

        @Override
        public void start(Arena arena) {
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            DemoCompanion first = new DemoCompanion(arena.held, arena.beds, "First",
                    new StandInOwner(arena.at(0, 0, Arena.FACING_PLUS_X)), line -> { }, StartingItems.KIT_AND_BREAD);
            DemoCompanion second = new DemoCompanion(arena.held, arena.beds, "Second",
                    new StandInOwner(arena.at(0, 0, Arena.FACING_PLUS_X)), line -> { }, StartingItems.KIT_AND_BREAD);
            boolean shared = first.wayTurns() == second.wayTurns() && first.wayTurns() == arena.beds.wayTurns();
            String detail = Checks.fmt("the two hold one queue: %b", shared);
            return shared ? Outcome.pass(detail) : Outcome.fail(detail);
        }
    }
}
