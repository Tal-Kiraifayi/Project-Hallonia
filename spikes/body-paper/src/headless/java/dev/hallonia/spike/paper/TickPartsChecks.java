package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.loop.EventDetail;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Mannequin;
import org.bukkit.inventory.ItemStack;

/**
 * A part of the companion's tick that throws does not stop the others (#269, step 1; {@code TickParts}). Each runs the
 * plugin's own companion through the demo's tick with stand-ins for the players, as {@link SessionTroubleChecks} does,
 * and stages its throw through what that file already holds: an errand of the check's own that throws, and an event
 * line of the companion that throws, which a part of the tick says each time it notices something. The core's unit
 * tests hold the rules of {@code TickParts}; these hold them over the companion's own parts.
 */
final class TickPartsChecks {
    private TickPartsChecks() {
    }

    static List<Check> all() {
        return List.of(new ErrandThatThrows(), new EarlyPartThatThrows(),
                new ErrandThatKeepsThrowing());
    }

    /** An errand that is never finished: it counts how often it was asked to work, and throws each time if told to. */
    private static final class StagedErrand implements Errand {
        private final String thrownMessage;
        int tried;
        int threw;

        /** With a message, it throws that on every tick; with none, it only counts. */
        StagedErrand(String thrownMessage) {
            this.thrownMessage = thrownMessage;
        }

        @Override
        public String name() {
            return "chores";
        }

        @Override
        public String orderWord() {
            return "gather";
        }

        @Override
        public ErrandEnding ending() {
            return new ErrandEnding(EventDetail.ReasonCode.OTHER, "", "");
        }

        @Override
        public boolean tick(Worker worker) {
            tried++;
            if (thrownMessage != null) {
                threw++;
                throw new IllegalStateException(thrownMessage);
            }
            return true;
        }
    }

    private static int breadIn(DemoCompanion companion) {
        return companion.pack().getInventory().all(Material.BREAD).values().stream().mapToInt(ItemStack::getAmount)
                .sum();
    }

    private static final class ErrandThatThrows extends SessionTroubleChecks.Trouble {
        /**
         * The verdict comes at this try of the errand, not at a tick: a meal on a server that is behind ends early, by
         * the wall clock (HAL-CHK-5), and the errand is stopped at its 100th try.
         */
        private static final int VERDICT_AT_TRY = 90;
        private static final double FOLLOWS_WITHIN = 4.5;
        private StandInPlayer player;
        private DemoCompanion companion;
        private Mannequin body;
        private StagedErrand errand;
        private Location ownerAt;
        private int breadBefore;
        /** What the owner had heard before the first tick: the greeting, and whatever taking the errand on said. */
        private int heardBefore;

        @Override
        public String id() {
            return "demo_tick_errand_that_throws_still_follows_and_eats";
        }

        @Override
        public String claim() {
            return "A companion whose errand throws on every tick it works is kept with that errand in hand and asked"
                    + " again; it still follows its owner to where they stand and eats one meal when it is hungry;"
                    + " while it eats the errand is not worked, so that tick is clean and the trouble is told and"
                    + " logged again at the first throw after the meal: its owner hears the warning line twice, word"
                    + " for word, and two lines are logged";
        }

        @Override
        public int timeoutTicks() {
            return 200;
        }

        @Override
        void begin() {
            player = playerAt(4.0);
            companion = join(player);
            body = companion.body();
            errand = new StagedErrand(id());
            expect(companion.start(errand), "the errand was not taken on");
            companion.hunger().set(15, 0.0F);
            breadBefore = breadIn(companion);
            heardBefore = player.heard().size();
            ownerAt = arena.at(12.0, 0, Arena.FACING_PLUS_X);
            player.moveTo(ownerAt);
            expect(FollowSteering.horizontalDistance(body.getLocation(), ownerAt) > FOLLOWS_WITHIN + 1.0,
                    "the owner is not far enough off for following to be seen");
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            noThrow("tick " + tick, demo::tick);
            if (errand.tried < VERDICT_AT_TRY) {
                return null;
            }
            double apart = FollowSteering.horizontalDistance(body.getLocation(), ownerAt);
            expect(apart <= FOLLOWS_WITHIN, "the companion stands " + apart + " blocks from its owner");
            expect(companion.hunger().foodLevel() == 20 && breadIn(companion) == breadBefore - 1,
                    "it did not eat: food " + companion.hunger().foodLevel() + ", bread " + breadIn(companion)
                            + " of " + breadBefore);
            expect(companion.workload().inHand().orElse(null) == errand, "the errand is not in hand");
            expect(errand.tried == VERDICT_AT_TRY && errand.threw == errand.tried,
                    "the errand was asked " + errand.tried + " times and threw " + errand.threw);
            expect(demo.of(player.id()) == companion && companion.body() == body && body.isValid(),
                    "the companion or its body is not the one from before");
            expect(player.heard().subList(heardBefore, player.heard().size())
                    .equals(List.of(SessionTroubleChecks.IN_TROUBLE, SessionTroubleChecks.IN_TROUBLE)),
                    "the player heard " + player.heard());
            expect(logged.size() == 2 && logged.stream().allMatch(line -> line.startsWith("SEVERE "
                    + SessionTroubleChecks.LINE + "its tick threw")), "the log " + logged);
            return finish("stood " + apart + " blocks from its owner, food " + companion.hunger().foodLevel()
                    + ", bread " + breadIn(companion) + " of " + breadBefore + ", the errand asked " + errand.tried
                    + " times; the owner heard \"" + player.heard().getLast() + "\" twice, once either side of the"
                    + " meal; logged " + logged);
        }
    }

    private static final class ErrandThatKeepsThrowing extends SessionTroubleChecks.Trouble {
        private static final int TRIES = 100;
        private static final String STOP_LINE = "Ranger has stopped chores for good: it kept going wrong.";
        private StandInPlayer player;
        private DemoCompanion companion;
        private Mannequin body;
        private StagedErrand errand;
        private StagedErrand second;
        private int heardBefore;
        private boolean secondStarted;

        @Override
        public String id() {
            return "demo_tick_errand_that_keeps_throwing_is_stopped";
        }

        @Override
        public String claim() {
            return "An errand that throws on every tick, with its owner standing near and the companion not hungry, is"
                    + " tried exactly 100 times and then stopped for good: no errand is in hand, nothing is on the"
                    + " backlog, the owner hears the stop line \"" + STOP_LINE + "\" exactly once and the warning line"
                    + " exactly once; a second errand that does not throw is then started and is worked by the same"
                    + " companion and body";
        }

        @Override
        public int timeoutTicks() {
            return 250;
        }

        @Override
        void begin() {
            player = playerAt(4.0);
            companion = join(player);
            body = companion.body();
            errand = new StagedErrand(id());
            second = new StagedErrand(null);
            expect(companion.start(errand), "the errand was not taken on");
            companion.hunger().set(20, 0.0F);
            heardBefore = player.heard().size();
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            noThrow("tick " + tick, demo::tick);
            if (!secondStarted) {
                if (errand.tried < TRIES) {
                    return null;
                }
                // The 100th try was in this tick: the errand is stopped, and nothing is tried after it.
                expect(errand.tried == TRIES && errand.threw == TRIES,
                        "the errand was tried " + errand.tried + " times and threw " + errand.threw);
                expect(companion.workload().inHand().isEmpty(), "an errand is still in hand");
                expect(companion.workload().waitingJobs() == 0,
                        "the backlog holds " + companion.workload().waitingJobs());
                List<String> told = player.heard().subList(heardBefore, player.heard().size());
                expect(told.stream().filter(STOP_LINE::equals).count() == 1, "the player heard " + told);
                expect(told.stream().filter(SessionTroubleChecks.IN_TROUBLE::equals).count() == 1,
                        "the player heard " + told);
                expect(companion.start(second), "the second errand was not taken on");
                secondStarted = true;
                return null;
            }
            if (second.tried < 10) {
                return null;
            }
            expect(errand.tried == TRIES, "the first errand was tried " + errand.tried + " times in all");
            expect(companion.workload().inHand().orElse(null) == second, "the second errand is not in hand");
            expect(demo.of(player.id()) == companion && companion.body() == body && body.isValid(),
                    "the companion or its body is not the one from before");
            List<String> told = player.heard().subList(heardBefore, player.heard().size());
            expect(told.stream().filter(STOP_LINE::equals).count() == 1, "the player heard " + told);
            expect(told.stream().filter(SessionTroubleChecks.IN_TROUBLE::equals).count() == 1,
                    "the player heard " + told);
            return finish("the errand was tried " + errand.tried + " times, then stopped; the owner heard " + told
                    + "; the second errand was worked " + second.tried + " times");
        }
    }

    private static final class EarlyPartThatThrows extends SessionTroubleChecks.Trouble {
        private static final int VERDICT_AT = 30;
        private static final double HURT_HEALTH = 10.0;
        private StandInPlayer player;
        private DemoCompanion companion;
        private Mannequin body;
        private StagedErrand errand;
        private int heardBefore;

        @Override
        public String id() {
            return "demo_tick_early_part_that_throws_still_works_the_errand";
        }

        @Override
        public String claim() {
            return "A companion whose noting of damage taken throws on every tick, which comes before its hunger and"
                    + " its errand in the tick, still works its errand in each tick; its owner is told the warning"
                    + " line once, word for word, and it is logged once";
        }

        @Override
        void begin() {
            player = playerAt(4.0);
            companion = join(player);
            body = companion.body();
            // No meal to stop the errand while it is hurt.
            companion.pack().getInventory().remove(Material.BREAD);
            errand = new StagedErrand(null);
            expect(companion.start(errand), "the errand was not taken on");
            // Health below what it last read throws at the line "took ..." each tick, as that is kept only after it.
            faultOf(player.id()).onEveryEventStarting = "took ";
            heardBefore = player.heard().size();
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            body.setHealth(HURT_HEALTH);
            noThrow("tick " + tick, demo::tick);
            if (tick < VERDICT_AT) {
                return null;
            }
            int thrown = faultOf(player.id()).thrown;
            expect(thrown >= VERDICT_AT - 1, "the damage noted threw only " + thrown + " times");
            expect(errand.tried >= VERDICT_AT - 1, "the errand worked only " + errand.tried + " times");
            expect(companion.workload().inHand().orElse(null) == errand, "the errand is not in hand");
            expect(demo.of(player.id()) == companion && companion.body() == body && body.isValid(),
                    "the companion or its body is not the one from before");
            expect(player.heard().subList(heardBefore, player.heard().size())
                    .equals(List.of(SessionTroubleChecks.IN_TROUBLE)), "the player heard " + player.heard());
            expect(logged.size() == 1 && logged.getFirst().startsWith("SEVERE " + SessionTroubleChecks.LINE
                    + "its tick threw"), "the log " + logged);
            return finish("the errand worked " + errand.tried + " times in " + VERDICT_AT + " ticks of " + thrown
                    + " throws; the owner heard \"" + player.heard().getLast() + "\" once; logged " + logged);
        }
    }
}
