package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.BodyReset;
import dev.hallonia.spike.core.loop.EventDetail;
import dev.hallonia.spike.paper.companion.Stance;
import dev.hallonia.spike.paper.pack.CompanionPack;
import dev.hallonia.spike.paper.pack.PackHandOver;
import dev.hallonia.spike.paper.work.Errand;
import dev.hallonia.spike.paper.work.ErrandEnding;
import dev.hallonia.spike.paper.work.Worker;
import dev.hallonia.spike.paper.world.FollowSteering;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Item;
import org.bukkit.entity.Mannequin;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;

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
                new PartThatThrowsAfterItsNewBody(), new ReplacementThatCannotTakeAnItem(),
                new ReplacementWhoseWriteLandsUnseen(), new ReplacementWithNoPlaceToDrop(),
                new ReplacementOfOneWithItemsInDoubt());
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

    /**
     * What both checks of a replacement share. A companion whose noting of damage taken throws on every tick it is
     * hurt, with a pack that a mix-up would show: a renamed and half-worn axe, two stacks of cobblestone in chosen
     * slots, a diamond helmet where the iron one was, an empty off hand and no bread. It holds its post. The first
     * reset comes at the 100th throw and the replacement at the 200th: the checks judge at throw counts, never at
     * server ticks. The throws come one a tick, so the old one's values are recorded once it has thrown 199 times,
     * just before the tick of the 200th throw, and read again once the replacement stands.
     *
     * <p>Why no compared value can change between the recording and the reading, the one tick between them included:
     * <ul>
     *   <li>The pack's items: the errand is a stand-in that never touches the pack or the ground, no food is in the
     *       pack to be eaten, nobody has a screen open, and no other part of the tick writes to the pack. The hunger
     *       gauge and the markers are not compared.
     *   <li>Food level, saturation, exhaustion: the world is on normal (SpikeRun), where peaceful's refill does not
     *       act; the food level 17 is below the 18 that natural healing needs, so no healing spends saturation or
     *       exhaustion; the exhaustion is spent only above 4 and nothing charges it: the companion holds its post, so
     *       it neither sprints, swims nor jumps, no hit is taken, no Hunger effect is on it, and no food level
     *       reaches 0.
     *   <li>Health: the same hunger does not heal it, nothing hits it, and a mannequin does not heal by itself.
     *   <li>Place and facing: it holds its post, on the floor of a roofed arena, with nobody to push it.
     *   <li>Hold and the errand: nothing orders the companion in between.
     *   <li>No item lies on the ground: a replacement drops nothing, and the arena has none at the start (checked).
     * </ul>
     * A recording that the throw count did not reach, or a replacement before the recording, fails the check.
     */
    private abstract static class ReplacedCheck extends SessionTroubleChecks.Trouble {
        static final int FOOD_LEVEL = 17;
        static final float SATURATION = 3.0F;
        static final double HEALTH = 13.0;
        static final double HEALTH_AFTER_THE_FIRST_RESET = 14.0;
        static final int AXE_SLOT = 3;
        static final int BIG_STACK_SLOT = 5;
        static final int SMALL_STACK_SLOT = 17;
        static final int HELMET_SLOT = 36;
        /** The last slot that holds an item: written out here, so that a wrong list in the pack's code shows. */
        static final int OFF_HAND_SLOT = 41;
        static final String RESET_LINE = NewBodyCheck.RESET_LINE;
        static final String REPLACEMENT_LINE = "Ranger could not recover, so a new Ranger has taken their place."
                + " They have everything the old one carried.";
        static final String WORK_SENTENCE = " Their work is forgotten, so ask them again.";
        StandInPlayer player;
        DemoCompanion old;
        Mannequin oldBody;
        Mannequin firstReset;
        int heardBefore;
        private int itemsOnTheGroundAtTheStart;
        private final Map<Integer, ItemStack> packBefore = new TreeMap<>();
        private Location placeBefore;
        private double healthBefore = Double.NaN;
        private int foodBefore;
        private float saturationBefore;
        private float exhaustionBefore;
        private boolean recorded;
        boolean replaced;

        /** What the pack is given besides the iron kit. */
        abstract void stagePack();

        /** True if the errand in hand is staged, so that the owner's line has the work sentence. */
        abstract boolean hasAnErrand();

        /** Called once the replacement stands and has been read; may end the check. */
        abstract Outcome afterTheReplacement();

        @Override
        public int timeoutTicks() {
            return 500;
        }

        @Override
        void begin() {
            player = playerAt(4.0);
            old = join(player);
            oldBody = old.body();
            // The post is held before the errand is given: an order to hold would set an errand in hand aside.
            expect(old.order(Stance.Order.HOLD).isPresent(), "the order to hold was not obeyed");
            stagePack();
            old.pack().tidy();
            old.hunger().set(FOOD_LEVEL, SATURATION);
            itemsOnTheGroundAtTheStart = itemsOnTheGround().size();
            expect(itemsOnTheGroundAtTheStart == 0,
                    itemsOnTheGroundAtTheStart + " items lie in the arena at the start");
            heardBefore = player.heard().size();
            // Health below what it last read throws at the line "took ..." each tick.
            faultOf(player.id()).onEveryEventStarting = "took ";
            oldBody.setHealth(HEALTH_AFTER_THE_FIRST_RESET);
        }

        List<Item> itemsOnTheGround() {
            return List.copyOf(arena.world.getNearbyEntitiesByType(Item.class, arena.at(0, 0, 0.0F), 20.0));
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            int thrownBefore = faultOf(player.id()).thrown;
            DemoCompanion current = demo.of(player.id());
            if (!recorded && thrownBefore == 199 && current == old && firstReset != null) {
                record();
            }
            noThrow("tick " + tick, demo::tick);
            current = demo.of(player.id());
            int thrown = faultOf(player.id()).thrown;
            if (!replaced && current == old && firstReset == null && old.body() != oldBody) {
                // The new body starts at the health kept and is watched at it; hurt again, it throws on each tick too.
                firstReset = old.body();
                expect(thrown == 100, "the first reset came at throw " + thrown);
                firstReset.setHealth(HEALTH);
                return null;
            }
            if (!replaced && current != old) {
                expect(thrown == 200, "the replacement came at throw " + thrown);
                expect(recorded, "the replacement came before the old companion's values were recorded");
                replaced = true;
                verifyTheReplacement(current);
                return afterTheReplacement();
            }
            return afterTheReplacementTick(current, thrown);
        }

        /** Ticks after the replacement; none until the check that goes on asks for them. */
        Outcome afterTheReplacementTick(DemoCompanion current, int thrown) {
            return null;
        }

        private void record() {
            recorded = true;
            // The body it has now, made at the 100th throw: the first one is gone.
            placeBefore = old.body().getLocation().clone();
            healthBefore = old.body().getHealth();
            foodBefore = old.hunger().foodLevel();
            saturationBefore = old.hunger().saturation();
            exhaustionBefore = old.hunger().exhaustion();
            for (int slot = 0; slot <= OFF_HAND_SLOT; slot++) {
                ItemStack item = old.pack().getInventory().getItem(slot);
                if (item != null && !CompanionPack.isMarker(item) && !item.isEmpty()) {
                    packBefore.put(slot, item.clone());
                }
            }
            expect(old.workload().hasErrand() == hasAnErrand(), "the errand is not as staged");
            expect(healthBefore == HEALTH, "the old body's health is " + healthBefore);
            expect(foodBefore == FOOD_LEVEL && saturationBefore == SATURATION,
                    "the old one's food is " + foodBefore + ", saturation " + saturationBefore);
            expect(old.pack().getInventory().getItem(OFF_HAND_SLOT) != null
                    && CompanionPack.isMarker(old.pack().getInventory().getItem(OFF_HAND_SLOT)),
                    "the old one's off hand is not empty");
        }

        /** The pack as the old one's was just before: every slot but the markers and the gauge, by whole item. */
        Map<Integer, ItemStack> packBefore() {
            return packBefore;
        }

        /** What the new pack holds in each carried slot, the markers left out. */
        private static Map<Integer, ItemStack> carriedIn(CompanionPack pack) {
            Map<Integer, ItemStack> carried = new TreeMap<>();
            for (int slot = 0; slot <= OFF_HAND_SLOT; slot++) {
                ItemStack item = pack.getInventory().getItem(slot);
                if (item != null && !CompanionPack.isMarker(item) && !item.isEmpty()) {
                    carried.put(slot, item.clone());
                }
            }
            return carried;
        }

        /** What is read of the new companion at the replacement, against what was recorded just before. */
        private void verifyTheReplacement(DemoCompanion next) {
            Mannequin body = next.body();
            expect(next != old && demo.of(player.id()) == next, "the companion is not another one");
            expect(body != null && body != oldBody && body != firstReset && body.isValid(),
                    "the body is not a new one");
            expect(!oldBody.isValid() && !firstReset.isValid(), "an old body is still valid");
            expect(bodiesInTheArena() == 1, bodiesInTheArena() + " bodies in the arena");
            if (body == null) {
                return;
            }
            Location at = body.getLocation();
            expect(at.getWorld() == placeBefore.getWorld() && Math.abs(at.getX() - placeBefore.getX()) < 1e-6
                    && Math.abs(at.getY() - placeBefore.getY()) < 1e-6
                    && Math.abs(at.getZ() - placeBefore.getZ()) < 1e-6
                    && Math.abs(Math.IEEEremainder(at.getYaw() - placeBefore.getYaw(), 360.0)) < 0.01
                    && Math.abs(at.getPitch() - placeBefore.getPitch()) < 0.01,
                    "the new body stands at " + at + ", the old one stood at " + placeBefore);
            expect(Math.abs(body.getHealth() - healthBefore) < 1e-6, "the new body has " + body.getHealth()
                    + " health, the old one had " + healthBefore);
            expect(next.hunger().foodLevel() == foodBefore && next.hunger().saturation() == saturationBefore
                    && next.hunger().exhaustion() == exhaustionBefore, "its hunger is food "
                    + next.hunger().foodLevel() + ", saturation " + next.hunger().saturation() + ", exhaustion "
                    + next.hunger().exhaustion() + ", it was " + foodBefore + ", " + saturationBefore + ", "
                    + exhaustionBefore);
            expect(next.order() == Stance.Order.HOLD, "it does not hold its post");
            expect(!next.workload().hasErrand() && next.workload().waitingJobs() == 0,
                    "it has an errand or a backlog");
            expect(wearsWhatThePackSays(body, next.pack()), "the body does not wear what its pack says");
            expectOfTheOldPack(next);
            expect(packBefore.get(AXE_SLOT) != null && packBefore.size() >= 7, "the staged pack was not recorded: "
                    + packBefore);
            expect(next.steering() != null && old.steering() != next.steering(), "the steering is the old one's");
        }

        /** The old companion has nothing left, unless a check says the pack itself went over. */
        void expectOfTheOldPack(DemoCompanion next) {
            expect(carriedIn(old.pack()).isEmpty(), "the old pack still holds " + carriedIn(old.pack()));
        }

        /** Whether the new pack holds every recorded slot as it was, whole items, and nothing else. */
        Map<Integer, ItemStack> carriedByTheNewCompanion() {
            return carriedIn(demo.of(player.id()).pack());
        }

        void expectTheNewPackIs(Map<Integer, ItemStack> expected) {
            Map<Integer, ItemStack> carried = carriedByTheNewCompanion();
            expect(carried.equals(expected), "the new pack holds " + carried + ", expected " + expected);
        }

        long heardOnce(String line) {
            return player.heard().subList(heardBefore, player.heard().size()).stream().filter(line::equals).count();
        }

        /** Every worn and held slot of the body shows what the pack's slot holds; nothing where that is a marker. */
        private static boolean wearsWhatThePackSays(Mannequin body, CompanionPack pack) {
            EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET,
                    EquipmentSlot.HAND, EquipmentSlot.OFF_HAND};
            for (int i = 0; i < slots.length; i++) {
                ItemStack said = pack.getInventory().getItem(HELMET_SLOT + i);
                ItemStack worn = body.getEquipment().getItem(slots[i]);
                boolean none = said == null || CompanionPack.isMarker(said) || said.isEmpty();
                if (none ? !worn.isEmpty() : !said.isSimilar(worn)) {
                    return false;
                }
            }
            return true;
        }

        /** A renamed axe worn down by half, which a pack that gave a new axe in its place would show. */
        static ItemStack halfWornRenamedAxe() {
            ItemStack axe = new ItemStack(Material.IRON_AXE);
            axe.editMeta(Damageable.class, meta -> meta.setDamage(Material.IRON_AXE.getMaxDurability() / 2));
            axe.editMeta(meta -> meta.displayName(Component.text("Old Faithful")));
            return axe;
        }

        void stageTheMixUpPack() {
            Inventory pack = old.pack().getInventory();
            pack.remove(Material.BREAD);
            pack.setItem(AXE_SLOT, halfWornRenamedAxe());
            pack.setItem(BIG_STACK_SLOT, new ItemStack(Material.COBBLESTONE, 64));
            pack.setItem(SMALL_STACK_SLOT, new ItemStack(Material.COBBLESTONE, 23));
            pack.setItem(HELMET_SLOT, new ItemStack(Material.DIAMOND_HELMET));
            pack.setItem(OFF_HAND_SLOT, null);
        }
    }

    private static final class PartThatThrowsAfterItsNewBody extends ReplacedCheck {
        private StagedErrand errand;
        private int thrownAtTheEnd;

        @Override
        public String id() {
            return "demo_tick_part_that_throws_after_its_new_body_is_not_reset_again";
        }

        @Override
        public String claim() {
            return "A companion whose noting of damage taken never stops throwing is given a new body at the 100th"
                    + " throw, a replacement companion at the 200th, and at the 300th only the log speaks. At the"
                    + " 200th: another companion and another body, one companion body in the arena, at the same place,"
                    + " facing and health; every slot of the new pack equal to the old one's just before, whole items"
                    + " (a renamed half-worn axe, two stacks of cobblestone in their slots, a diamond helmet, an empty"
                    + " off hand), nothing in the old pack and no item on the ground; the same food level and"
                    + " saturation, holding its post, no errand and no backlog, wearing what its pack says; the owner"
                    + " heard the reset line once, the replacement line once with the sentence that its work is"
                    + " forgotten, and the trouble line once. At the 300th the log says once that its tick still"
                    + " throws, and nothing else is done";
        }

        @Override
        void stagePack() {
            stageTheMixUpPack();
            errand = new StagedErrand(null);
            expect(old.start(errand), "the errand was not taken on");
        }

        @Override
        boolean hasAnErrand() {
            return true;
        }

        @Override
        Outcome afterTheReplacement() {
            Map<Integer, ItemStack> before = packBefore();
            expectTheNewPackIs(before);
            expect(itemsOnTheGround().isEmpty(), itemsOnTheGround().size() + " items lie in the arena");
            expect(heardOnce(RESET_LINE) == 1, "the player heard " + player.heard());
            expect(heardOnce(REPLACEMENT_LINE + WORK_SENTENCE) == 1, "the player heard " + player.heard());
            expect(heardOnce(SessionTroubleChecks.IN_TROUBLE) == 1, "the player heard " + player.heard());
            expect(errand.tried > 100, "the errand was worked only " + errand.tried + " times");
            // The replacement's body is hurt again, so that it throws on each tick too.
            demo.of(player.id()).body().setHealth(HEALTH - 1.0);
            return null;
        }

        @Override
        Outcome afterTheReplacementTick(DemoCompanion current, int thrown) {
            if (thrown < 300) {
                return null;
            }
            thrownAtTheEnd = thrown;
            List<String> seen = faultOf(player.id()).seen;
            expect(thrownAtTheEnd == 300, "the check ended at throw " + thrownAtTheEnd);
            expect(demo.of(player.id()) == current && current != old, "the companion at the 300th is not the new one");
            expect(seen.stream().filter(BodyReset.STILL_THROWING_LINE::equals).count() == 1,
                    "it said it still throws " + seen.stream().filter(BodyReset.STILL_THROWING_LINE::equals).count()
                            + " times");
            expect(seen.stream().filter(BodyReset.RESET_LINE::equals).count() == 1,
                    "it said it was given a new body "
                            + seen.stream().filter(BodyReset.RESET_LINE::equals).count() + " times");
            expect(bodiesInTheArena() == 1, bodiesInTheArena() + " bodies in the arena at the 300th throw");
            expect(heardOnce(REPLACEMENT_LINE + WORK_SENTENCE) == 1 && heardOnce(RESET_LINE) == 1,
                    "the player heard " + player.heard());
            expect(itemsOnTheGround().isEmpty(), "items lie in the arena at the 300th throw");
            expectTheNewPackIs(packBefore());
            return finish("throws 100, 200 and 300: a new body, a replacement with its " + packBefore().size()
                    + " stacks, food " + current.hunger().foodLevel() + ", saturation " + current.hunger().saturation()
                    + ", holding, and then only the log; the owner heard the reset, replacement and trouble lines"
                    + " once each");
        }
    }

    /**
     * What the three checks share whose new pack is not surely filled (TD-40): diamonds in one slot, and a hand-over
     * that goes wrong there. The new companion then has the old one's pack itself: every slot as it was, each item
     * once, nothing on the ground, and the line its owner hears is the plain one.
     */
    private abstract static class ReplacementWithABadSlot extends ReplacedCheck {
        static final int BAD_SLOT = 9;
        private static final int DIAMONDS = 3;
        int writesAtTheBadSlot;

        /** What the write at the bad slot does before it throws, if anything. */
        abstract void writeAtTheBadSlot(CompanionPack pack, ItemStack item);

        /** Whether the scene came about: what the check itself has counted. */
        abstract void expectTheFaults();

        @Override
        void stagePack() {
            stageTheMixUpPack();
            old.pack().getInventory().setItem(BAD_SLOT, new ItemStack(Material.DIAMOND, DIAMONDS));
            packWrite = (pack, slot, item) -> {
                if (slot == BAD_SLOT && item != null) {
                    writesAtTheBadSlot++;
                    writeAtTheBadSlot(pack, item);
                    return;
                }
                PackHandOver.PLAIN.put(pack, slot, item);
            };
        }

        @Override
        boolean hasAnErrand() {
            return false;
        }

        @Override
        void expectOfTheOldPack(DemoCompanion next) {
            expect(next.pack() == old.pack(), "the new companion has another pack");
            expect(!next.pack().takesNothing(), "no click may move anything in the pack it has");
        }

        @Override
        Outcome afterTheReplacement() {
            expect(writesAtTheBadSlot == 1, "the bad slot was written " + writesAtTheBadSlot + " times");
            expectTheFaults();
            expect(packBefore().get(BAD_SLOT) != null, "the staged item was not recorded");
            expectTheNewPackIs(packBefore());
            expect(diamondsOf(demo.of(player.id())) == DIAMONDS, "the new companion has "
                    + diamondsOf(demo.of(player.id())) + " diamonds");
            expect(itemsOnTheGround().isEmpty(), "on the ground: "
                    + itemsOnTheGround().stream().map(Item::getItemStack).toList());
            expect(heardOnce(REPLACEMENT_LINE) == 1, "the player heard " + player.heard());
            expect(heardOnce(RESET_LINE) == 1 && heardOnce(SessionTroubleChecks.IN_TROUBLE) == 1,
                    "the player heard " + player.heard());
            itemsOnTheGround().forEach(Item::remove);
            return finish("the " + DIAMONDS + " diamonds whose slot " + BAD_SLOT + " went wrong are in the pack once,"
                    + " with the other " + (packBefore().size() - 1) + " stacks; nothing on the ground; the owner heard"
                    + " the plain line");
        }
    }

    private static final class ReplacementThatCannotTakeAnItem extends ReplacementWithABadSlot {
        @Override
        public String id() {
            return "demo_replacement_that_cannot_take_an_item_keeps_the_old_pack";
        }

        @Override
        public String claim() {
            return "When one slot of the new pack refuses an item at a replacement, the new companion has the old one's"
                    + " pack itself: every slot as it was, the refused item in it once, nothing on the ground, and the"
                    + " owner is told once that they have everything";
        }

        @Override
        void writeAtTheBadSlot(CompanionPack pack, ItemStack item) {
            throw new IllegalStateException("staged: the new pack's slot refuses");
        }

        @Override
        void expectTheFaults() {
        }
    }

    /** TD-40, the item that was there twice: the write landed, and nobody could see that it had. */
    private static final class ReplacementWhoseWriteLandsUnseen extends ReplacementWithABadSlot {
        private boolean landed;

        @Override
        public String id() {
            return "demo_replacement_whose_write_lands_and_throws_and_cannot_be_read_back_has_each_item_once";
        }

        @Override
        public String claim() {
            return "At a replacement the write of one slot lands and then throws, and every look at that slot throws"
                    + " too: the new companion has the old one's pack itself, the item is in it once and not on the ground"
                    + " as well, every other slot is as it was, and the owner is told once that they have everything";
        }

        @Override
        void stagePack() {
            super.stagePack();
            packLook = (pack, slot) -> {
                if (slot == BAD_SLOT) {
                    throw new IllegalStateException("staged: the new pack's slot cannot be looked at");
                }
                return PackHandOver.PLAIN_LOOK.at(pack, slot);
            };
        }

        @Override
        void writeAtTheBadSlot(CompanionPack pack, ItemStack item) {
            PackHandOver.PLAIN.put(pack, BAD_SLOT, item);
            landed = item.equals(pack.getInventory().getItem(BAD_SLOT));
            throw new IllegalStateException("staged: the write landed and then threw");
        }

        @Override
        void expectTheFaults() {
            expect(landed, "cannot stage: the write did not land");
        }
    }

    /** TD-40, the item that was gone: its slot never got it, and the world took it nowhere. */
    private static final class ReplacementWithNoPlaceToDrop extends ReplacementWithABadSlot implements Listener {
        private int dropsRefused;

        @Override
        public String id() {
            return "demo_replacement_whose_write_never_lands_and_nothing_can_be_dropped_loses_no_item";
        }

        @Override
        public String claim() {
            return "At a replacement the write of one slot never lands and another plugin refuses the item on the"
                    + " ground: the new companion has the old one's pack itself with the item in it once, nothing was"
                    + " even tried to be dropped, and the owner is told once that they have everything";
        }

        @Override
        void stagePack() {
            super.stagePack();
            Checks.listen(this);
        }

        @EventHandler
        public void onItemSpawn(ItemSpawnEvent event) {
            Location at = event.getLocation();
            if (event.getEntity().getItemStack().getType() == Material.DIAMOND && at.getWorld().equals(arena.world)
                    && at.distance(arena.at(0, 0, 0.0F)) < 20.0) {
                dropsRefused++;
                event.setCancelled(true);
            }
        }

        @Override
        void writeAtTheBadSlot(CompanionPack pack, ItemStack item) {
            throw new IllegalStateException("staged: the write never lands");
        }

        @Override
        void expectTheFaults() {
            expect(dropsRefused == 0, dropsRefused + " items were tried to be dropped");
        }

        @Override
        void whenItEnds() {
            HandlerList.unregisterAll(this);
        }
    }

    /** Issue 450: with items in doubt no slot is moved, so the pack itself goes over, and the doubt with it. */
    private static final class ReplacementOfOneWithItemsInDoubt extends ReplacedCheck {
        private int written;

        @Override
        public String id() {
            return "demo_replacement_of_one_with_items_in_doubt_has_the_same_pack_and_the_doubt";
        }

        @Override
        public String claim() {
            return "A companion with items in doubt and a golden apple in its hand as they got so, replaced after 200"
                    + " throws, every slot of the new pack refusing: no slot is written, the new companion has the old"
                    + " one's pack itself, every slot as it was, and the apple kept beside it once; nothing lies on the"
                    + " ground; it is still in doubt and refuses a job with the owner's line; the owner is not told"
                    + " that anything was dropped or lost";
        }

        @Override
        void stagePack() {
            stageTheMixUpPack();
            // Hurt to under half its health it wants the golden apple; the doubt comes while that is in its hand.
            old.pack().getInventory().addItem(new ItemStack(Material.GOLDEN_APPLE));
            oldBody.setHealth(8.0);
            for (int tries = 0; tries < 5 && !old.isEating(); tries++) {
                noThrow("a tick before the doubt", demo::tick);
            }
            expect(old.isEating(), "cannot stage: it does not eat the apple");
            old.pack().tidy();
            OneMoveChecks.putInDoubt(old.pack());
            // Whole again, and seen so by a tick: the fault of these checks is health below what was last seen.
            oldBody.setHealth(20.0);
            noThrow("a tick after the doubt", demo::tick);
            packWrite = (pack, slot, item) -> {
                written++;
                throw new IllegalStateException("staged: every slot of the new pack refuses");
            };
        }

        @Override
        boolean hasAnErrand() {
            return false;
        }

        @Override
        void expectOfTheOldPack(DemoCompanion next) {
            expect(next.pack() == old.pack(), "the new companion has another pack");
            expect(old.keptForThePack().isEmpty(), "the old one still keeps " + old.keptForThePack());
        }

        @Override
        Outcome afterTheReplacement() {
            DemoCompanion next = demo.of(player.id());
            expect(written == 0, written + " slots were written");
            expectTheNewPackIs(packBefore());
            expect(next.keptForThePack().equals(List.of(new ItemStack(Material.GOLDEN_APPLE))),
                    "kept beside the pack: " + next.keptForThePack());
            expect(itemsOnTheGround().isEmpty(), itemsOnTheGround().size() + " items lie in the arena");
            expect(next.pack().moves().inDoubt(), "the doubt did not go over");
            expect(heardOnce(OneMoveChecks.IN_DOUBT_LINE) == 0, "the player heard " + player.heard());
            expect(!next.start(new StagedErrand(null)) && !next.workload().hasErrand(), "it took a job on");
            expect(heardOnce(OneMoveChecks.IN_DOUBT_LINE) == 1 && heardOnce(REPLACEMENT_LINE) == 1,
                    "the player heard " + player.heard());
            return finish("the same pack with its " + packBefore().size() + " stacks, the apple beside it, no slot"
                    + " written, nothing on the ground, a job refused");
        }
    }
}
