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
        return List.of(new ErrandThatThrows(), new EarlyPartThatThrows());
    }

    /** An errand that is never finished: it counts how often it was asked to work, and throws each time if told to. */
    private static final class StagedErrand implements Errand {
        private final String thrownMessage;
        int tried;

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
        private static final int VERDICT_AT = 140;
        private static final double FOLLOWS_WITHIN = 4.5;
        private StandInPlayer player;
        private DemoCompanion companion;
        private Mannequin body;
        private StagedErrand errand;
        private Location ownerAt;
        private int breadBefore;

        @Override
        public String id() {
            return "demo_tick_errand_that_throws_still_follows_and_eats";
        }

        @Override
        public String claim() {
            return "A companion whose errand throws on every tick it works is kept with that errand in hand and asked"
                    + " again; it still follows its owner to where they stand and eats when it is hungry; its owner is"
                    + " told the warning line once, word for word, and it is logged once";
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
            ownerAt = arena.at(12.0, 0, Arena.FACING_PLUS_X);
            player.moveTo(ownerAt);
            expect(FollowSteering.horizontalDistance(body.getLocation(), ownerAt) > FOLLOWS_WITHIN + 1.0,
                    "the owner is not far enough off for following to be seen");
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            noThrow("tick " + tick, demo::tick);
            if (tick < VERDICT_AT) {
                return null;
            }
            double apart = FollowSteering.horizontalDistance(body.getLocation(), ownerAt);
            expect(apart <= FOLLOWS_WITHIN, "the companion stands " + apart + " blocks from its owner");
            expect(companion.hunger().foodLevel() > 15 && breadIn(companion) < breadBefore,
                    "it did not eat: food " + companion.hunger().foodLevel() + ", bread " + breadIn(companion)
                            + " of " + breadBefore);
            expect(companion.workload().inHand().orElse(null) == errand, "the errand is not in hand");
            expect(errand.tried >= 10 && faultOf(player.id()).thrown == errand.tried,
                    "the errand was asked " + errand.tried + " times and threw " + faultOf(player.id()).thrown);
            expect(demo.of(player.id()) == companion && companion.body() == body && body.isValid(),
                    "the companion or its body is not the one from before");
            expect(player.heard().size() == 2 && player.heard().getLast().equals(SessionTroubleChecks.IN_TROUBLE),
                    "the player heard " + player.heard());
            expect(logged.size() == 1 && logged.getFirst().startsWith("SEVERE " + SessionTroubleChecks.LINE
                    + "its tick threw"), "the log " + logged);
            return finish("stood " + apart + " blocks from its owner, food " + companion.hunger().foodLevel()
                    + ", bread " + breadIn(companion) + " of " + breadBefore + ", the errand asked " + errand.tried
                    + " times; the owner heard \"" + player.heard().getLast() + "\" once; logged " + logged);
        }
    }

    private static final class EarlyPartThatThrows extends SessionTroubleChecks.Trouble {
        private static final int VERDICT_AT = 30;
        private static final double HURT_HEALTH = 10.0;
        private StandInPlayer player;
        private DemoCompanion companion;
        private Mannequin body;
        private StagedErrand errand;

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
            expect(player.heard().size() == 2 && player.heard().getLast().equals(SessionTroubleChecks.IN_TROUBLE),
                    "the player heard " + player.heard());
            expect(logged.size() == 1 && logged.getFirst().startsWith("SEVERE " + SessionTroubleChecks.LINE
                    + "its tick threw"), "the log " + logged);
            return finish("the errand worked " + errand.tried + " times in " + VERDICT_AT + " ticks of " + thrown
                    + " throws; the owner heard \"" + player.heard().getLast() + "\" once; logged " + logged);
        }
    }
}
