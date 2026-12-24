package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.BodyReset;
import dev.hallonia.spike.core.loop.EventDetail;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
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
                new ErrandThatKeepsThrowing(), new PartThatKeepsThrowingGetsANewBody(),
                new PartThatThrowsAfterItsNewBody());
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

    /**
     * The pack's real items counted by what they are, for comparing before and after. The row's markers and the hunger
     * gauge are left out: the gauge shows the food level as its count, and is brought up to date only by a tick.
     */
    private static Map<Material, Integer> packCounts(DemoCompanion companion) {
        Map<Material, Integer> counts = new EnumMap<>(Material.class);
        for (ItemStack stack : companion.pack().getInventory().getContents()) {
            if (stack != null && !CompanionPack.isMarker(stack)) {
                counts.merge(stack.getType(), stack.getAmount(), Integer::sum);
            }
        }
        return counts;
    }

    /**
     * What both checks of a new body share: a hurt companion with a known food level and a known item in the pack, no
     * food to eat, and a part of its tick that throws on each tick it stays hurt. Noting the damage taken is that
     * part: it logs what it noticed before it keeps what it read, so while the health is below that it throws on each
     * tick.
     */
    private abstract static class NewBodyCheck extends SessionTroubleChecks.Trouble {
        static final double HURT_HEALTH = 10.0;
        static final int FOOD_LEVEL = 17;
        static final int COBBLESTONE = 7;
        static final String RESET_LINE = "Ranger kept running into a problem and was reset on the spot. They still"
                + " have everything they carry.";
        StandInPlayer player;
        DemoCompanion companion;
        Mannequin body;
        int idBefore;
        FollowSteering steeringBefore;
        Map<Material, Integer> packBefore;
        int heardBefore;

        long resetLinesHeard() {
            return player.heard().subList(heardBefore, player.heard().size()).stream().filter(RESET_LINE::equals)
                    .count();
        }

        @Override
        void begin() {
            player = playerAt(4.0);
            companion = join(player);
            body = companion.body();
            idBefore = body.getEntityId();
            steeringBefore = companion.steering();
            // No food to eat: a hurt companion with bread would eat, and its pack would change.
            companion.pack().getInventory().remove(Material.BREAD);
            companion.pack().getInventory().addItem(new ItemStack(Material.COBBLESTONE, COBBLESTONE));
            companion.hunger().set(FOOD_LEVEL, 0.0F);
            packBefore = packCounts(companion);
            expect(packBefore.get(Material.COBBLESTONE) == COBBLESTONE && !packBefore.containsKey(Material.BREAD),
                    "the pack is not as staged: " + packBefore);
            heardBefore = player.heard().size();
            // Health below what it last read throws at the line "took ..." each tick.
            faultOf(player.id()).onEveryEventStarting = "took ";
            body.setHealth(HURT_HEALTH);
        }

        /** The new body is another entity, where the old one stood, with the health, pack and food it had. */
        void expectTheSameCompanionInANewBody(Location oldAt) {
            Mannequin now = companion.body();
            expect(now != null && now != body && now.getEntityId() != idBefore, "the body is not a new one");
            if (now == null) {
                return;
            }
            Location at = now.getLocation();
            expect(at.getWorld() == oldAt.getWorld() && Math.abs(at.getX() - oldAt.getX()) < 1e-6
                    && Math.abs(at.getY() - oldAt.getY()) < 1e-6 && Math.abs(at.getZ() - oldAt.getZ()) < 1e-6
                    && Math.abs(Math.IEEEremainder(at.getYaw() - oldAt.getYaw(), 360.0)) < 0.01
                    && Math.abs(at.getPitch() - oldAt.getPitch()) < 0.01,
                    "the new body stands at " + at + ", the old one stood at " + oldAt);
            expect(Math.abs(now.getHealth() - HURT_HEALTH) < 1e-6, "the new body has " + now.getHealth() + " health");
            expect(packCounts(companion).equals(packBefore),
                    "the pack is " + packCounts(companion) + ", it was " + packBefore);
            expect(companion.hunger().foodLevel() == FOOD_LEVEL, "the food level is " + companion.hunger().foodLevel());
            expect(!body.isValid() && now.isValid(), "the old body is valid or the new one is not");
            expect(MealThatThrowsChecks.handsAsThePackSays(now, companion.pack()),
                    "the hands are not as the pack says");
            expect(companion.steering() != steeringBefore, "the steering is still the old body's");
            expect(bodiesInTheArena() == 1, bodiesInTheArena() + " bodies in the arena");
            expect(demo.of(player.id()) == companion, "the companion is not the one from before");
        }
    }

    private static final class PartThatKeepsThrowingGetsANewBody extends NewBodyCheck {
        private static final int TICKS_AFTER = 20;
        private boolean at99Seen;
        private Mannequin first;
        private int after;
        private String detail;

        @Override
        public String id() {
            return "demo_tick_part_that_keeps_throwing_gets_a_new_body";
        }

        @Override
        public String claim() {
            return "A hurt companion whose noting of damage taken throws on every tick is not given a new body at the"
                    + " 99th throw, and at the 100th is: another entity, at the same place and facing, with the same"
                    + " health, pack and food level, and exactly one body of that companion in the world; its owner"
                    + " hears \"" + RESET_LINE + "\" once, the companion is the one from before, and the log says"
                    + " it was given a new body; over the next 20 ticks nothing throws and it keeps that body";
        }

        @Override
        public int timeoutTicks() {
            return 200;
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            noThrow("tick " + tick, demo::tick);
            int thrown = faultOf(player.id()).thrown;
            if (first != null) {
                if (++after < TICKS_AFTER) {
                    return null;
                }
                expect(thrown == 100, "it threw again with its new body: " + thrown);
                expect(companion.body() == first && first.isValid(), "it did not keep its new body");
                expect(resetLinesHeard() == 1, "the player heard " + player.heard());
                return finish(detail);
            }
            if (thrown < 99) {
                return null;
            }
            if (thrown == 99) {
                at99Seen = true;
                expect(companion.body() == body && body.isValid(), "a new body before the 100th throw");
                expect(resetLinesHeard() == 0, "the owner was told before the 100th throw");
                return null;
            }
            expect(at99Seen && thrown == 100, "the 100th throw came as throw " + thrown);
            expectTheSameCompanionInANewBody(body.getLocation());
            expect(resetLinesHeard() == 1, "the player heard " + player.heard());
            expect(faultOf(player.id()).seen.stream().filter(BodyReset.RESET_LINE::equals).count() == 1,
                    "the companion's lines were " + faultOf(player.id()).seen);
            first = companion.body();
            detail = "the 99th throw left the body " + idBefore + " in place; the 100th gave body "
                    + companion.body().getEntityId() + " at " + companion.body().getLocation() + ", health "
                    + companion.body().getHealth() + ", food " + companion.hunger().foodLevel() + ", pack "
                    + packCounts(companion) + "; the owner heard \"" + RESET_LINE + "\" once; " + TICKS_AFTER
                    + " ticks later the same body, no throw";
            return null;
        }
    }

    private static final class PartThatThrowsAfterItsNewBody extends NewBodyCheck {
        private static final int TICKS = 350;
        private static final String STILL = BodyReset.STILL_THROWING_LINE;
        private StagedErrand errand;
        private Mannequin first;
        private boolean hurtAgain;

        @Override
        public String id() {
            return "demo_tick_part_that_throws_after_its_new_body_is_not_reset_again";
        }

        @Override
        public String claim() {
            return "A companion whose noting of damage taken never stops throwing, over 350 ticks, is given a new body"
                    + " once, at the 100th throw; its owner hears the reset line once, the log says once that its tick"
                    + " still throws with the new body, no third body is made, the errand it holds is still worked on"
                    + " nearly every tick, and it is the same companion";
        }

        @Override
        public int timeoutTicks() {
            return 500;
        }

        @Override
        void begin() {
            super.begin();
            errand = new StagedErrand(null);
            expect(companion.start(errand), "the errand was not taken on");
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            Mannequin now = companion.body();
            if (first == null && now != body) {
                first = now;
            }
            if (first != null && !hurtAgain && now == first) {
                // The new body starts at the health kept and is watched at it; hurt again, it throws on each tick too.
                first.setHealth(HURT_HEALTH / 2);
                hurtAgain = true;
            }
            noThrow("tick " + tick, demo::tick);
            if (faultOf(player.id()).thrown < TICKS) {
                return null;
            }
            List<String> seen = faultOf(player.id()).seen;
            expect(companion.body() == first && first != null && first.isValid(),
                    "the body now is not the one made at the first reset");
            expect(resetLinesHeard() == 1, "the player heard " + player.heard());
            expect(seen.stream().filter(BodyReset.RESET_LINE::equals).count() == 1,
                    "it said it was given a new body " + seen.stream().filter(BodyReset.RESET_LINE::equals).count()
                            + " times");
            expect(seen.stream().filter(STILL::equals).count() == 1, "it said it still throws "
                    + seen.stream().filter(STILL::equals).count() + " times");
            expect(companion.workload().inHand().orElse(null) == errand, "the errand is not in hand");
            expect(errand.tried >= TICKS - 10, "the errand was worked only " + errand.tried + " times");
            expect(bodiesInTheArena() == 1, bodiesInTheArena() + " bodies in the arena");
            expect(demo.of(player.id()) == companion, "the companion is not the one from before");
            return finish("350 throws: one reset and one owner's line, one line that it still throws, the errand"
                    + " worked " + errand.tried + " times, " + bodiesInTheArena() + " body in the arena");
        }
    }
}
