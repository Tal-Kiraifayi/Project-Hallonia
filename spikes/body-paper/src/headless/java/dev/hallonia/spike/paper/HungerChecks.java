package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Hunger;
import dev.hallonia.spike.core.HungerAppetite;
import dev.hallonia.spike.core.HungerDifficulty;
import dev.hallonia.spike.core.HungerExertion;
import dev.hallonia.spike.core.HungerRules;
import dev.hallonia.spike.paper.pack.CompanionPack;
import dev.hallonia.spike.paper.pack.Meal;
import dev.hallonia.spike.paper.world.FollowSteering;
import io.papermc.paper.datacomponent.DataComponentTypes;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Difficulty;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Zombie;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/**
 * Headless checks for hunger. One runs the arithmetic by itself against a player's numbers; one shows what
 * the game does unaided when a mannequin eats a golden apple; the rest tick a whole companion beside a
 * stand-in owner and read its hunger, its body and its log. They prove what the server does. What a person
 * sees is in docs/manualTest_companionHunger.md.
 */
final class HungerChecks {
    private static final double EXACT = 0.0001;

    private HungerChecks() {
    }

    static List<Check> all() {
        return List.of(
                new Arithmetic(),
                new Run("hunger_walk_is_free", "Walking after its owner costs the demo companion no hunger, as it costs a player none",
                        20, 7.5, false),
                new Run("hunger_sprint_drain", "Sprinting after its owner costs the demo companion 0.1 exhaustion a block, a player's rate",
                        20, 22.0, true),
                new Run("hunger_sprint_at_seven", "At a food level of 7 the demo companion still sprints", 7, 22.0, true),
                new Run("hunger_no_sprint_when_low", "At a food level of 6 the demo companion walks where it would sprint, and so spends nothing",
                        6, 22.0, false),
                new JumpCost(),
                new SwimCost(),
                new StrikeCost(),
                new HitCost(),
                new EatsBread(),
                new GoldenAppleUnaided(),
                new GoldenApple(),
                new RottenFlesh(),
                new StewBowl(),
                new HealsWhenFed(),
                new Starves(),
                new AfterReturn(),
                new Gauge(),
                new Command(),
                new CommandRefuses(),
                new MealCutShort("hunger_meal_cut_short_midway", false),
                new MealCutShort("hunger_meal_cut_short_at_end", true),
                new MealEndsWhenDressed());
    }

    private static boolean near(double actual, double expected, double tolerance) {
        return Math.abs(actual - expected) <= tolerance;
    }

    /**
     * The game's use time for bread and for a golden apple: Consumables.DEFAULT_FOOD, 1.6 seconds, times 20 in
     * Consumable#consumeTicks, which Item#getUseDuration returns (decompiled 26.3), as in {@code eat_bread}.
     */
    private static final int FOOD_USE_TICKS = 32;

    /**
     * True while the game counts a meal down: it has counted at least one tick of it and has not ended it. The checks
     * that act in the middle of a meal act on the first tick this is true, not at a fixed number of ticks in, because
     * Paper ends a meal by the wall clock as well as by its count: see the meal-wall-clock platform note on
     * {@code eat_bread} in ItemUseChecks. Read in the bytecode of LivingEntity#updateUsingItem in the Paper 26.3 build
     * 273 server these checks run on: the remaining use time goes down by one each tick, and the meal ends when it
     * reaches 0 or when more than (1 + use ticks) x 50 ms has passed since it began, so on a server that falls behind a
     * meal of 32 ticks can end after 5. A check that finds the meal already ended before it could act fails as "cannot
     * stage".
     */
    private static boolean underWayByTheGamesCount(Mannequin body) {
        int left = body.getActiveItemRemainingTime();
        return body.hasActiveItem() && left > 0 && left < FOOD_USE_TICKS;
    }

    /** A whole companion with its hunger in reach. */
    private abstract static class Scenario extends ScriptedCompanionCheck {
        Hunger hunger() {
            return companion.hunger();
        }

        /** Replaces the bread it starts with, so a check decides what there is to eat. */
        void packOnly(Material food, int count) {
            companion.pack().getInventory().remove(Material.BREAD);
            if (count > 0) {
                companion.pack().getInventory().addItem(new ItemStack(food, count));
            }
        }

        void packNoFood() {
            packOnly(Material.BREAD, 0);
        }

        int packed(Material material) {
            return companion.pack().getInventory().all(material).values().stream().mapToInt(ItemStack::getAmount).sum();
        }

        Material held() {
            return body().getEquipment().getItemInMainHand().getType();
        }

        boolean heard(List<String> fresh, String start) {
            return fresh.stream().anyMatch(line -> line.startsWith(start));
        }
    }

    // ---- the arithmetic ----

    /** The hunger model by itself, against numbers worked out by hand from FoodData and ServerPlayer. */
    private static final class Arithmetic implements Check {
        private final List<String> wrong = new ArrayList<>();
        private int rules;

        @Override
        public String id() {
            return "hunger_arithmetic";
        }

        @Override
        public String claim() {
            return "The hunger model gives a player's numbers: the exhaustion threshold, saturation spent before food, both healing paces, "
                    + "starvation by difficulty, peaceful, the sprint level, and what each action costs";
        }

        @Override
        public int timeoutTicks() {
            return 5;
        }

        @Override
        public void start(Arena arena) {
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            startsAsAPlayer();
            spendsAboveFour();
            eatingIsCapped();
            actionsCostWhatTheyCostAPlayer();
            healsFastFromSaturation();
            healsSlowlyFromFood();
            starvesByDifficulty();
            peacefulRefills();
            appetite();
            String detail = wrong.isEmpty() ? rules + " rules checked, all as a player's"
                    : wrong.size() + " of " + rules + " rules wrong: " + String.join("; ", wrong);
            return wrong.isEmpty() ? Outcome.pass(detail) : Outcome.fail(detail);
        }

        private void startsAsAPlayer() {
            Hunger hunger = new Hunger();
            expect("a new hunger is 20 food", hunger.foodLevel(), 20);
            expect("a new hunger has 5 saturation", hunger.saturation(), 5.0);
            hunger.exhaust(100.0F);
            expect("exhaustion is capped at 40", hunger.exhaustion(), 40.0);
            hunger.respawn();
            expect("a respawn clears exhaustion", hunger.exhaustion(), 0.0);
            hunger.set(7, 0.0F);
            expect("sprinting at 7", hunger.canSprint(), true);
            hunger.set(6, 0.0F);
            expect("no sprinting at 6", hunger.canSprint(), false);
        }

        private void spendsAboveFour() {
            Hunger hunger = new Hunger();
            hunger.exhaust(4.0F);
            run(hunger, HungerDifficulty.NORMAL, 20.0F, 1);
            expect("exactly 4 exhaustion spends nothing", hunger.saturation(), 5.0);
            hunger.exhaust(0.1F);
            run(hunger, HungerDifficulty.NORMAL, 20.0F, 1);
            expect("above 4 exhaustion one saturation is spent", hunger.saturation(), 4.0);
            expect("and 4 exhaustion with it", hunger.exhaustion(), 0.1);
            hunger.set(20, 1.0F);
            hunger.exhaust(8.5F);
            run(hunger, HungerDifficulty.NORMAL, 20.0F, 1);
            expect("saturation is spent first", hunger.saturation(), 0.0);
            expect("food is untouched while saturation lasts", hunger.foodLevel(), 20);
            run(hunger, HungerDifficulty.NORMAL, 20.0F, 1);
            expect("then food", hunger.foodLevel(), 19);
        }

        private void eatingIsCapped() {
            Hunger hunger = new Hunger();
            hunger.set(17, 0.0F);
            hunger.eat(5, 6.0F);
            expect("bread at 17 fills food to 20", hunger.foodLevel(), 20);
            expect("and gives its 6 saturation", hunger.saturation(), 6.0);
            hunger.set(10, 0.0F);
            hunger.eat(4, 9.6F);
            hunger.eat(4, 9.6F);
            expect("two golden apples at 10 give 18 food", hunger.foodLevel(), 18);
            expect("saturation is capped at the food level", hunger.saturation(), 18.0);
        }

        private void actionsCostWhatTheyCostAPlayer() {
            expect("a block sprinted", cost(hunger -> hunger.sprinted(1.0)), 0.1);
            expect("a block swum", cost(hunger -> hunger.swam(1.0)), 0.01);
            expect("under half a centimetre is no movement", cost(hunger -> hunger.sprinted(0.004)), 0.0);
            expect("a jump", cost(hunger -> hunger.exert(HungerExertion.JUMP)), 0.05);
            expect("a sprinting jump", cost(hunger -> hunger.exert(HungerExertion.SPRINT_JUMP)), 0.2);
            expect("a strike", cost(hunger -> hunger.exert(HungerExertion.STRIKE)), 0.1);
            expect("a block broken", cost(hunger -> hunger.exert(HungerExertion.MINE_BLOCK)), 0.005);
            expect("a tick of Hunger I", cost(hunger -> hunger.hungerEffectTick(0)), 0.005);
            expect("a tick of Hunger III", cost(hunger -> hunger.hungerEffectTick(2)), 0.015);
        }

        private void healsFastFromSaturation() {
            Hunger hunger = new Hunger();
            expect("full food and 5 saturation heal 5/6 + 4/6 + 3/6 in 30 ticks", run(hunger, HungerDifficulty.NORMAL, 10.0F, 30), 2.0);
            expect("leaving 3 saturation", hunger.saturation(), 3.0);
            Hunger noRule = new Hunger();
            float healed = 0.0F;
            for (int i = 0; i < 100; i++) {
                healed += noRule.tick(HungerDifficulty.NORMAL, false, 10.0F, 20.0F).healed();
            }
            expect("no healing with the natural regeneration rule off", healed, 0.0);
        }

        private void healsSlowlyFromFood() {
            Hunger hunger = new Hunger();
            hunger.set(18, 0.0F);
            expect("no heal in the first 79 ticks at 18 food", run(hunger, HungerDifficulty.NORMAL, 10.0F, 79), 0.0);
            expect("one health on the 80th", run(hunger, HungerDifficulty.NORMAL, 10.0F, 1), 1.0);
            run(hunger, HungerDifficulty.NORMAL, 11.0F, 1);
            expect("which costs 6 exhaustion, so food drops to 17", hunger.foodLevel(), 17);
            expect("and at 17 nothing heals", run(hunger, HungerDifficulty.NORMAL, 11.0F, 200), 0.0);
        }

        private void starvesByDifficulty() {
            expect("easy starves above 10 health", starved(HungerDifficulty.EASY, 11.0F), 1.0);
            expect("easy stops at 10", starved(HungerDifficulty.EASY, 10.0F), 0.0);
            expect("normal starves above 1", starved(HungerDifficulty.NORMAL, 2.0F), 1.0);
            expect("normal stops at 1", starved(HungerDifficulty.NORMAL, 1.0F), 0.0);
            expect("hard starves at 1", starved(HungerDifficulty.HARD, 1.0F), 1.0);
        }

        private void peacefulRefills() {
            Hunger hunger = new Hunger();
            hunger.set(10, 0.0F);
            hunger.exhaust(4.5F);
            expect("peaceful heals one health in 20 ticks", run(hunger, HungerDifficulty.PEACEFUL, 10.0F, 20), 1.0);
            expect("peaceful gives a food point every 10 ticks and takes none", hunger.foodLevel(), 12);
            expect("peaceful gives a saturation point every 20 ticks", hunger.saturation(), 1.0);
        }

        private void appetite() {
            expect("healthy at 15 it eats bread", HungerAppetite.wantsFood(15, 5, false), true);
            expect("healthy at 16 it waits", HungerAppetite.wantsFood(16, 5, false), false);
            expect("hurt at 19 it eats", HungerAppetite.wantsFood(19, 5, true), true);
            expect("hurt and full it cannot", HungerAppetite.wantsFood(20, 5, true), false);
            expect("at half health it takes medicine", HungerAppetite.wantsMedicine(10.0F, 20.0F, false), true);
            expect("above half health it keeps it", HungerAppetite.wantsMedicine(10.5F, 20.0F, false), false);
            expect("not while the last one is still working", HungerAppetite.wantsMedicine(5.0F, 20.0F, true), false);
        }

        /** Ticks with natural regeneration on and a full health of 20. Returns the health given. */
        private static float run(Hunger hunger, HungerDifficulty difficulty, float health, int ticks) {
            float healed = 0.0F;
            for (int i = 0; i < ticks; i++) {
                healed += hunger.tick(difficulty, true, health, 20.0F).healed();
            }
            return healed;
        }

        /** Health taken in 80 ticks at a food level of 0, with the regeneration rule off so peaceful does not refill. */
        private static float starved(HungerDifficulty difficulty, float health) {
            Hunger hunger = new Hunger();
            hunger.set(0, 0.0F);
            float taken = 0.0F;
            for (int i = 0; i < HungerRules.HEALTH_TICKS; i++) {
                taken += hunger.tick(difficulty, false, health, 20.0F).starved();
            }
            return taken;
        }

        private static float cost(Consumer<Hunger> action) {
            Hunger hunger = new Hunger();
            action.accept(hunger);
            return hunger.exhaustion();
        }

        private void expect(String rule, double actual, double expected) {
            rules++;
            if (!near(actual, expected, EXACT)) {
                wrong.add(Checks.fmt("%s: %.4f, expected %.4f", rule, actual, expected));
            }
        }

        private void expect(String rule, boolean actual, boolean expected) {
            rules++;
            if (actual != expected) {
                wrong.add(rule + ": " + actual);
            }
        }
    }

    // ---- what effort costs ----

    /** Its owner goes off along +X and it goes after them. Far off it sprints, unless it is too hungry. */
    private static final class Run extends Scenario {
        private static final int OWNER_LEAVES_AT = 5;
        private static final int VERDICT_AT = 150;
        private static final double START_DX = -13.0;
        private static final double SPRINT_BEYOND = 8.0;
        private static final double FASTER_THAN_WALKING = 0.25;
        /** Two ticks of sprinting: the check and the steering may differ by a tick at each end of the sprint. */
        private static final double SPRINT_TOLERANCE = 0.06;
        private final String id;
        private final String claim;
        private final int foodLevel;
        private final double ownerAhead;
        private final boolean sprints;
        private Location last;
        private boolean lastWasFar;
        private double moved;
        private double movedWhileFar;
        private double fastestTick;

        Run(String id, String claim, int foodLevel, double ownerAhead, boolean sprints) {
            this.id = id;
            this.claim = claim;
            this.foodLevel = foodLevel;
            this.ownerAhead = ownerAhead;
            this.sprints = sprints;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public String claim() {
            return claim;
        }

        @Override
        public int timeoutTicks() {
            return VERDICT_AT + 10;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, START_DX, 0);
            packNoFood();
            hunger().set(foodLevel, 0.0F);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == OWNER_LEAVES_AT) {
                Location ahead = body().getLocation().add(ownerAhead, 0.0, 0.0);
                ahead.setYaw(Arena.FACING_PLUS_X);
                owner.moveTo(ahead);
            }
            Location here = body().getLocation();
            if (last != null) {
                double step = FollowSteering.horizontalDistance(last, here);
                moved += step;
                movedWhileFar += lastWasFar ? step : 0.0;
                fastestTick = Math.max(fastestTick, step);
            }
            last = here;
            lastWasFar = FollowSteering.horizontalDistance(here, owner.location()) > SPRINT_BEYOND;
            return tick < VERDICT_AT ? null : judge();
        }

        private Outcome judge() {
            double spent = hunger().exhaustion();
            double playerWouldSpend = sprints ? HungerRules.SPRINT_PER_BLOCK * movedWhileFar : 0.0;
            String detail = Checks.fmt("food %d: moved %.2f blocks, %.2f of them more than %.0f blocks behind its owner; fastest tick %.4f blocks; "
                            + "exhaustion %.3f, a player's would be %.3f; food level now %d",
                    foodLevel, moved, movedWhileFar, SPRINT_BEYOND, fastestTick, spent, playerWouldSpend, hunger().foodLevel());
            boolean pace = sprints ? fastestTick > FASTER_THAN_WALKING : fastestTick < FASTER_THAN_WALKING;
            boolean cost = sprints ? near(spent, playerWouldSpend, SPRINT_TOLERANCE) && spent > 0.5 : spent == 0.0;
            return verdict(pace && cost && moved > 3.0 && hunger().foodLevel() == foodLevel, detail);
        }
    }

    /** A full block in its way: it jumps it, and each jump costs what a player's jump costs. */
    private static final class JumpCost extends Scenario {
        private static final int WALL_DX = -1;
        private static final int OWNER_LEAVES_AT = 5;
        private static final double OFF_THE_FLOOR = 0.5;
        private boolean wasUp;
        private int jumps;
        private int overAt = -1;

        @Override
        public String id() {
            return "hunger_jump_cost";
        }

        @Override
        public String claim() {
            return "Jumping a full block on the way to its owner costs the demo companion 0.05 exhaustion a jump, and the walking nothing";
        }

        @Override
        public int timeoutTicks() {
            return 200;
        }

        @Override
        public void start(Arena arena) {
            for (int dz = -6; dz <= 6; dz++) {
                arena.block(WALL_DX, 1, dz, Material.STONE);
            }
            startCompanion(arena, OWNER_DX, 0);
            packNoFood();
            hunger().set(20, 0.0F);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == OWNER_LEAVES_AT) {
                owner.moveTo(arena.at(WALL_DX + 3.5, 0, Arena.FACING_PLUS_X));
            }
            boolean up = body().getLocation().getY() > Arena.FLOOR_Y + 1 + OFF_THE_FLOOR;
            jumps += up && !wasUp ? 1 : 0;
            wasUp = up;
            boolean over = body().getLocation().getX() > arena.x(WALL_DX) + 1.0 && body().isOnGround();
            overAt = overAt < 0 && over ? tick : overAt;
            if (overAt < 0 || tick < overAt + 20) {
                return null;
            }
            double spent = hunger().exhaustion();
            String detail = Checks.fmt("over the wall at tick %d after %d jump(s); exhaustion %.3f, a player's would be %.3f",
                    overAt, jumps, spent, jumps * HungerExertion.JUMP.exhaustion());
            return verdict(jumps >= 1 && near(spent, jumps * HungerExertion.JUMP.exhaustion(), EXACT), detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail(Checks.fmt("never got over the wall; %d jump(s), exhaustion %.3f", jumps, hunger().exhaustion()));
        }
    }

    /**
     * In shallow water it floats by jumping, so it bobs in and out. A player pays 0.01 a block while in the
     * water (along the ground with the head out, the whole distance with it under) and nothing in the air.
     */
    private static final class SwimCost extends Scenario {
        private static final int OWNER_LEAVES_AT = 10;
        private static final int VERDICT_AT = 160;
        /** Each tick's movement is charged in whole centimetres, so 150 ticks can be off by this much. */
        private static final double ROUNDING = 0.008;
        private Location last;
        private double along;
        private double chargeable;
        private int ticksInWater;

        @Override
        public String id() {
            return "hunger_swim_cost";
        }

        @Override
        public String claim() {
            return "Moving through water after its owner costs the demo companion 0.01 exhaustion a block, a player's rate";
        }

        @Override
        public int timeoutTicks() {
            return VERDICT_AT + 10;
        }

        @Override
        public void start(Arena arena) {
            arena.flood();
            startCompanion(arena, OWNER_DX, 0);
            packNoFood();
            hunger().set(20, 0.0F);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == OWNER_LEAVES_AT) {
                owner.moveTo(arena.at(OWNER_DX + 2 + 7.5, 0, Arena.FACING_PLUS_X));
            }
            Location here = body().getLocation();
            if (last != null) {
                double step = FollowSteering.horizontalDistance(last, here);
                along += step;
                chargeable += body().isUnderWater() ? last.distance(here) : body().isInWater() ? step : 0.0;
            }
            last = here;
            ticksInWater += body().isInWater() ? 1 : 0;
            if (tick < VERDICT_AT) {
                return null;
            }
            double spent = hunger().exhaustion();
            double playerWouldSpend = HungerRules.SWIM_PER_BLOCK * chargeable;
            String detail = Checks.fmt("in the water for %d of %d ticks, bobbing out for the rest; moved %.2f blocks along, %.2f of them a player "
                            + "pays for; exhaustion %.4f, a player's would be %.4f",
                    ticksInWater, VERDICT_AT, along, chargeable, spent, playerWouldSpend);
            return verdict(along > 3.0 && ticksInWater > VERDICT_AT / 2 && spent > 0.02 && near(spent, playerWouldSpend, ROUNDING), detail);
        }
    }

    /** A zombie that cannot fight back, in reach: nothing costs hunger here but the strikes. */
    private static final class StrikeCost extends Scenario {
        private Zombie zombie;
        private Location startedAt;
        private int deadAt = -1;

        @Override
        public String id() {
            return "hunger_strike_cost";
        }

        @Override
        public String claim() {
            return "Each strike that hurts its target costs the demo companion 0.1 exhaustion, as a player's attack does";
        }

        @Override
        public int timeoutTicks() {
            return 200;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
            packNoFood();
            hunger().set(20, 0.0F);
            startedAt = body().getLocation();
            zombie = arena.mob(Zombie.class, OWNER_DX + 4, 0);
            // With no AI it stands still and never hits back, and keeps the target it is given.
            zombie.setAI(false);
            zombie.setTarget(body());
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (!zombie.isDead()) {
                return null;
            }
            deadAt = deadAt < 0 ? tick : deadAt;
            if (tick < deadAt + 2) {
                return null;
            }
            int strikes = timesSaid("struck");
            double spent = hunger().exhaustion();
            double walked = FollowSteering.horizontalDistance(startedAt, body().getLocation());
            String detail = Checks.fmt("%d strikes killed the zombie at tick %d; exhaustion %.3f, a player's would be %.3f; "
                            + "hits taken %d, walked %.2f blocks",
                    strikes, deadAt, spent, strikes * HungerExertion.STRIKE.exhaustion(), timesSaid("took"), walked);
            return verdict(strikes >= 2 && timesSaid("took") == 0
                    && near(spent, strikes * HungerExertion.STRIKE.exhaustion(), EXACT), detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("the zombie was still alive after " + timeoutTicks() + " ticks; log: " + log());
        }
    }

    /** A hit costs what its damage type says: 0.1 for most, nothing for a fall. */
    private static final class HitCost extends Scenario {
        private static final int CACTUS_AT = 5;
        private static final int FALL_AT = 40;
        private static final int VERDICT_AT = 45;
        private double healthBefore;
        private double lostToCactus;
        private double afterCactus;

        @Override
        public String id() {
            return "hunger_hit_cost";
        }

        @Override
        public String claim() {
            return "A hit taken costs the demo companion its damage type's exhaustion: 0.1 for a cactus, nothing for a fall";
        }

        @Override
        public int timeoutTicks() {
            return VERDICT_AT + 10;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
            packNoFood();
            // Below 18 nothing heals, so the only exhaustion is from the hits.
            hunger().set(17, 0.0F);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == CACTUS_AT) {
                healthBefore = body().getHealth();
                body().damage(4.0, DamageSource.builder(DamageType.CACTUS).build());
            }
            if (tick == FALL_AT) {
                lostToCactus = healthBefore - body().getHealth();
                afterCactus = hunger().exhaustion();
                healthBefore = body().getHealth();
                body().damage(4.0, DamageSource.builder(DamageType.FALL).build());
            }
            if (tick < VERDICT_AT) {
                return null;
            }
            double lostToFall = healthBefore - body().getHealth();
            double afterFall = hunger().exhaustion();
            String detail = Checks.fmt("cactus (the game's cost %.1f): lost %.1f health, exhaustion %.3f; then a fall (cost %.1f): lost %.1f health, "
                            + "exhaustion %.3f",
                    DamageType.CACTUS.getExhaustion(), lostToCactus, afterCactus, DamageType.FALL.getExhaustion(), lostToFall, afterFall);
            return verdict(lostToCactus > 0.0 && lostToFall > 0.0 && near(afterCactus, 0.1, EXACT) && near(afterFall, 0.1, EXACT), detail);
        }
    }

    // ---- eating ----

    /** It eats when hungry enough that no bread is wasted, and as soon as it may when it is hurt. */
    private static final class EatsBread extends Scenario {
        private static final int QUIET = 30;
        private static final double HURT_HEALTH = 15.0;
        private int phase;
        private int phaseBegan;
        private int mealBegan;
        private int mealTicks;
        private boolean waitedAt16;
        private boolean filledByOne;
        private boolean waitedAt17;
        private boolean ateWhenHurt;
        private double healedAfter;

        @Override
        public String id() {
            return "hunger_eats_bread";
        }

        @Override
        public String claim() {
            return "Unhurt, the demo companion leaves its bread alone at 16 food and eats one at 15 (food 20, saturation 6, no health from the meal); "
                    + "at 17 it waits again until it is hurt, then eats at once and starts to heal";
        }

        @Override
        public int timeoutTicks() {
            return 400;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
            hunger().set(16, 0.0F);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            mealBegan = heard(fresh, "eating bread") ? tick : mealBegan;
            boolean ate = heard(fresh, "ate bread");
            switch (phase) {
                case 0 -> {
                    if (tick == QUIET) {
                        waitedAt16 = timesSaid("eating") == 0;
                        hunger().set(15, 0.0F);
                        next(tick);
                    }
                }
                case 1 -> {
                    if (ate) {
                        mealTicks = tick - mealBegan;
                        filledByOne = hunger().foodLevel() == 20 && hunger().saturation() == 6.0F && body().getHealth() == 20.0;
                        hunger().set(17, 0.0F);
                        next(tick);
                    }
                }
                case 2 -> {
                    if (tick == phaseBegan + QUIET) {
                        waitedAt17 = timesSaid("eating") == 1;
                        body().setHealth(HURT_HEALTH);
                        next(tick);
                    }
                }
                case 3 -> {
                    if (ate) {
                        ateWhenHurt = mealBegan <= phaseBegan + 2 && hunger().foodLevel() == 20 && hunger().saturation() == 6.0F;
                        next(tick);
                    }
                }
                default -> {
                    if (tick == phaseBegan + HungerRules.SATURATED_HEALTH_TICKS + 2) {
                        healedAfter = body().getHealth() - HURT_HEALTH;
                        return finish();
                    }
                }
            }
            return null;
        }

        private void next(int tick) {
            phase++;
            phaseBegan = tick;
        }

        private Outcome finish() {
            String detail = Checks.fmt("unhurt at 16 food for %d ticks, no meal: %b; at 15 one bread in %d ticks left food 20, saturation 6.0 and "
                            + "health untouched: %b; unhurt at 17 for %d ticks, no meal: %b; hurt at 17, eating within 2 ticks and full after: %b; "
                            + "%.2f health back in the 12 ticks after that meal; bread left %d, holding %s; log: %s",
                    QUIET, waitedAt16, mealTicks, filledByOne, QUIET, waitedAt17, ateWhenHurt, healedAfter,
                    packed(Material.BREAD), held(), log());
            return verdict(waitedAt16 && filledByOne && waitedAt17 && ateWhenHurt && near(healedAfter, 1.0, EXACT)
                    && packed(Material.BREAD) == 6 && held() == Material.IRON_SWORD, detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("stuck in phase " + phase + "; log: " + log());
        }
    }

    /**
     * What the game does by itself when a mannequin eats a golden apple, with no companion code involved.
     * This is the finding the eating code rests on: the effects need no help.
     */
    private static final class GoldenAppleUnaided implements Check {
        private static final int START_AT = 2;
        private static final int REGENERATION_TICKS = 100;
        private static final double HEALTH_AT_START = 10.0;
        private static final double HIT = 6.0;
        private Mannequin mannequin;
        private int ateAt = -1;
        private String effects;
        private boolean bothEffects;
        private double absorption;
        private double healthAfterRegeneration;

        @Override
        public String id() {
            return "golden_apple_unaided";
        }

        @Override
        public String claim() {
            return "A mannequin that eats a golden apple gets Regeneration II and Absorption I from the game itself: "
                    + "4 health back, and 4 absorption that takes the first 4 of a hit";
        }

        @Override
        public int timeoutTicks() {
            return 200;
        }

        @Override
        public void start(Arena arena) {
            mannequin = arena.mannequin(0, 0);
            mannequin.setHealth(HEALTH_AT_START);
            mannequin.getEquipment().setItemInMainHand(new ItemStack(Material.GOLDEN_APPLE));
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (tick == START_AT) {
                mannequin.startUsingItem(EquipmentSlot.HAND);
            }
            if (tick <= START_AT || mannequin.hasActiveItem()) {
                return null;
            }
            if (ateAt < 0) {
                ateAt = tick;
                noteEffects();
            }
            if (tick == ateAt + REGENERATION_TICKS + 5) {
                healthAfterRegeneration = mannequin.getHealth();
                mannequin.damage(HIT);
            }
            return tick < ateAt + REGENERATION_TICKS + 7 ? null : judge();
        }

        private void noteEffects() {
            PotionEffect regeneration = mannequin.getPotionEffect(PotionEffectType.REGENERATION);
            PotionEffect absorbing = mannequin.getPotionEffect(PotionEffectType.ABSORPTION);
            bothEffects = regeneration != null && regeneration.getAmplifier() == 1 && absorbing != null && absorbing.getAmplifier() == 0;
            effects = describe(regeneration) + ", " + describe(absorbing);
            absorption = mannequin.getAbsorptionAmount();
        }

        private static String describe(PotionEffect effect) {
            return effect == null ? "missing"
                    : Checks.fmt("%s level %d for %d ticks", effect.getType().getKey().getKey(), effect.getAmplifier() + 1, effect.getDuration());
        }

        private Outcome judge() {
            double regained = healthAfterRegeneration - HEALTH_AT_START;
            double lostToHit = healthAfterRegeneration - mannequin.getHealth();
            String detail = Checks.fmt("meal over after %d ticks, apple used up: %b; effects: %s; absorption %.1f; %.1f health back in the next %d ticks; "
                            + "a %.0f-damage hit then took %.1f health and left %.1f absorption",
                    ateAt - START_AT, mannequin.getEquipment().getItemInMainHand().isEmpty(), effects, absorption, regained,
                    REGENERATION_TICKS + 5, HIT, lostToHit, mannequin.getAbsorptionAmount());
            boolean soaked = near(lostToHit, HIT - absorption, EXACT) && mannequin.getAbsorptionAmount() == 0.0;
            return bothEffects && absorption == 4.0 && near(regained, 4.0, EXACT) && soaked ? Outcome.pass(detail) : Outcome.fail(detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("still eating after " + timeoutTicks() + " ticks");
        }
    }

    /** A golden apple is kept for when it is badly hurt, and is then eaten before the bread in front of it. */
    private static final class GoldenApple extends Scenario {
        private static final int HURT_AT = 20;
        private static final int WATCHED_AFTER = 100;
        private static final double HURT_HEALTH = 8.0;
        private boolean keptWhileWell;
        private boolean fed;
        private boolean buffed;
        private double absorption;
        private String firstMeal;
        private int mealBegan = -1;
        private int ateAt = -1;

        @Override
        public String id() {
            return "hunger_golden_apple";
        }

        @Override
        public String claim() {
            return "The demo companion keeps its golden apples while it is well; down to 8 of 20 health it eats one before its bread, "
                    + "gets its food, saturation, Regeneration and Absorption, heals, and leaves the second apple alone";
        }

        @Override
        public int timeoutTicks() {
            return 300;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
            // The bread it starts with stays, in the slot before the apples. At 16 food an unhurt companion wants neither.
            companion.pack().getInventory().addItem(new ItemStack(Material.GOLDEN_APPLE, 2));
            hunger().set(16, 0.0F);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == HURT_AT) {
                keptWhileWell = timesSaid("eating") == 0;
                body().setHealth(HURT_HEALTH);
            }
            firstMeal = firstMeal == null ? fresh.stream().filter(line -> line.startsWith(dev.hallonia.spike.core.Meal.EATING_PREFIX)).findFirst().orElse(null) : firstMeal;
            mealBegan = mealBegan < 0 && heard(fresh, "eating golden_apple") ? tick : mealBegan;
            if (ateAt < 0 && heard(fresh, "ate golden_apple")) {
                ateAt = tick;
                fed = hunger().foodLevel() == 20 && near(hunger().saturation(), 9.6, 0.001);
                buffed = body().hasPotionEffect(PotionEffectType.REGENERATION) && body().hasPotionEffect(PotionEffectType.ABSORPTION);
                absorption = body().getAbsorptionAmount();
            }
            if (ateAt < 0 || tick < ateAt + WATCHED_AFTER) {
                return null;
            }
            String detail = Checks.fmt("well at 16 food for %d ticks, nothing eaten: %b; at %.0f health its first meal was \"%s\", begun %d tick(s) later; "
                            + "after it food 20 and saturation 9.6: %b, Regeneration and Absorption on: %b, absorption %.1f; "
                            + "%d ticks later health %.1f, apples left %d, bread left %d; log: %s",
                    HURT_AT, keptWhileWell, HURT_HEALTH, firstMeal, mealBegan - HURT_AT, fed, buffed, absorption, WATCHED_AFTER,
                    body().getHealth(), packed(Material.GOLDEN_APPLE), packed(Material.BREAD), log());
            return verdict(keptWhileWell && "eating golden_apple".equals(firstMeal) && mealBegan <= HURT_AT + 2 && fed && buffed
                    && absorption == 4.0 && body().getHealth() >= HURT_HEALTH + 4.0 && packed(Material.GOLDEN_APPLE) == 1, detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("never finished a golden apple; log: " + log());
        }
    }

    /**
     * Rotten flesh feeds it, and the Hunger effect the game puts on it then drains it at a player's rate.
     *
     * <p>The game gives the effect 4 times in 5 a piece (Consumables.ROTTEN_FLESH in the game's 26.1.2 source:
     * Hunger for 600 ticks at a chance of 0.8), so the check feeds one piece at a time until a piece gives it, at
     * most 12. All 12 miss with a chance of 0.2^12, about 4.1 in a billion. After a piece that gave nothing its
     * food goes back to 4 and the next single piece goes in the pack. The piece that gave the effect leaves the
     * pack empty, so no meal can start while the drain is measured: the companion begins a meal only on a food in
     * its pack (Meal.begin, with HungerAppetite.wantsFood).
     */
    private static final class RottenFlesh extends Scenario {
        private static final int START_FOOD = 4;
        private static final int MOST_PIECES = 12;
        /** The game's Hunger from rotten flesh lasts 600 ticks; one that has run 2 ticks or less is fresh. */
        private static final int FRESH_DURATION = 598;
        /** A piece takes 32 ticks to eat (a default food, 1.6 seconds, in the game's source), and a tick or two to start. */
        private static final int TICKS_A_PIECE_AT_MOST = 40;
        private static final int WINDOW = 100;
        /** Two ticks of the effect, for the tick the window opens and the tick it closes. */
        private static final double TOLERANCE = 0.011;
        private int eaten;
        private int windowOpened = -1;
        private double reserveAtOpen;
        private int foodAtOpen;
        private boolean effectAtOpen;
        private int eatenInWindow;

        @Override
        public String id() {
            return "hunger_rotten_flesh";
        }

        @Override
        public String claim() {
            return "The demo companion at 4 food eats rotten flesh until the game gives it the Hunger effect (4 times in 5 a piece, "
                    + "so at most 12 pieces are tried), and under it the companion's hunger drains 0.005 exhaustion a tick "
                    + "while it stands still, as a player's does";
        }

        @Override
        public int timeoutTicks() {
            return MOST_PIECES * TICKS_A_PIECE_AT_MOST + WINDOW + TICKS_A_PIECE_AT_MOST;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
            nextPiece();
        }

        /** Food back to 4 and one piece in an otherwise foodless pack. */
        private void nextPiece() {
            packOnly(Material.ROTTEN_FLESH, 1);
            hunger().set(START_FOOD, 0.0F);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (windowOpened >= 0) {
                eatenInWindow += heard(fresh, "ate ") ? 1 : 0;
            } else if (heard(fresh, "ate rotten_flesh")) {
                eaten++;
                PotionEffect effect = body().getPotionEffect(PotionEffectType.HUNGER);
                if (effect != null && effect.getDuration() >= FRESH_DURATION) {
                    windowOpened = tick;
                    reserveAtOpen = reserve();
                    foodAtOpen = hunger().foodLevel();
                    effectAtOpen = true;
                } else if (eaten < MOST_PIECES) {
                    nextPiece();
                } else {
                    return Outcome.fail(Checks.fmt("ate %d pieces, none gave Hunger (the game's chance is 80%% each); log: %s",
                            eaten, log()));
                }
            }
            if (windowOpened < 0 || tick < windowOpened + WINDOW) {
                return null;
            }
            double drained = reserveAtOpen - reserve();
            boolean effectAtClose = body().hasPotionEffect(PotionEffectType.HUNGER);
            int expectedFood = START_FOOD + new ItemStack(Material.ROTTEN_FLESH).getData(DataComponentTypes.FOOD).nutrition();
            String detail = Checks.fmt("ate %d piece(s), the last of them gave Hunger (the game's chance is 80%% each, %d tried at most); "
                            + "food at the window's start %d (expected %d); "
                            + "standing still for %d ticks under the effect (on at the start %b, at the end %b) it spent %.3f exhaustion, "
                            + "a player would spend %.3f; \"ate\" lines heard in the window: %d; log: %s",
                    eaten, MOST_PIECES, foodAtOpen, expectedFood, WINDOW, effectAtOpen, effectAtClose, drained,
                    WINDOW * HungerRules.HUNGER_EFFECT_PER_TICK, eatenInWindow, log());
            return verdict(effectAtOpen && effectAtClose && foodAtOpen == expectedFood && eaten <= MOST_PIECES
                    && eatenInWindow == 0 && near(drained, WINDOW * HungerRules.HUNGER_EFFECT_PER_TICK, TOLERANCE), detail);
        }

        /** Everything it has left, in exhaustion: a point of food or saturation is worth 4. */
        private double reserve() {
            return HungerRules.EXHAUSTION_DROP * (hunger().foodLevel() + hunger().saturation()) - hunger().exhaustion();
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail(Checks.fmt("ate %d of at most %d pieces, window opened at tick %d; log: %s",
                    eaten, MOST_PIECES, windowOpened, log()));
        }
    }

    /** A food that leaves something behind: the bowl goes into the pack, not onto the floor or out of the world. */
    private static final class StewBowl extends Scenario {
        private int ateAt = -1;
        private boolean fed;

        @Override
        public String id() {
            return "hunger_stew_bowl";
        }

        @Override
        public String claim() {
            return "The demo companion at 10 food eats a mushroom stew (food 16, saturation 7.2), keeps the bowl in its pack and holds its sword again";
        }

        @Override
        public int timeoutTicks() {
            return 120;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
            packOnly(Material.MUSHROOM_STEW, 1);
            hunger().set(10, 0.0F);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (ateAt < 0 && heard(fresh, "ate mushroom_stew")) {
                ateAt = tick;
                fed = hunger().foodLevel() == 16 && near(hunger().saturation(), 7.2, 0.001);
            }
            if (ateAt < 0 || tick < ateAt + 3) {
                return null;
            }
            String detail = Checks.fmt("ate at tick %d, food 16 and saturation 7.2: %b; stew left %d, bowls in the pack %d, holding %s; log: %s",
                    ateAt, fed, packed(Material.MUSHROOM_STEW), packed(Material.BOWL), held(), log());
            return verdict(fed && packed(Material.MUSHROOM_STEW) == 0 && packed(Material.BOWL) == 1 && held() == Material.IRON_SWORD, detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("never ate the stew; log: " + log());
        }
    }

    // ---- what hunger does to health ----

    /** Both healing paces on a real body, against a player's numbers. */
    private static final class HealsWhenFed extends Scenario {
        private static final int FAST_FROM = 5;
        private static final int SLOW_FROM = 40;
        private static final double HURT_HEALTH = 10.0;
        private double fastHealed;
        private float saturationAfterFast;
        private double before80;
        private double at80;
        private int foodAfterSlow;

        @Override
        public String id() {
            return "hunger_heals_when_fed";
        }

        @Override
        public String claim() {
            return "Hurt, at a full food level with 5 saturation the demo companion gets 2 health back in 30 ticks; "
                    + "at 18 food with none it gets 1 back on the 80th tick, which costs it a food point, and at 17 it heals no more";
        }

        @Override
        public int timeoutTicks() {
            return SLOW_FROM + 200;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
            packNoFood();
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == FAST_FROM) {
                hunger().set(20, 5.0F);
                body().setHealth(HURT_HEALTH);
            }
            if (tick == FAST_FROM + 30) {
                fastHealed = body().getHealth() - HURT_HEALTH;
                saturationAfterFast = hunger().saturation();
            }
            if (tick == SLOW_FROM) {
                hunger().set(18, 0.0F);
                body().setHealth(HURT_HEALTH);
            }
            if (tick == SLOW_FROM + HungerRules.HEALTH_TICKS - 1) {
                before80 = body().getHealth();
            }
            if (tick == SLOW_FROM + HungerRules.HEALTH_TICKS) {
                at80 = body().getHealth();
            }
            if (tick == SLOW_FROM + HungerRules.HEALTH_TICKS + 1) {
                foodAfterSlow = hunger().foodLevel();
            }
            if (tick < SLOW_FROM + 190) {
                return null;
            }
            double atTheEnd = body().getHealth();
            String detail = Checks.fmt("full food, 5 saturation: %.3f health back in 30 ticks, saturation then %.1f; "
                            + "18 food, no saturation: health %.1f after 79 ticks, %.1f after 80, food %d the tick after; "
                            + "health %.1f another 109 ticks on; world difficulty %s; log: %s",
                    fastHealed, saturationAfterFast, before80, at80, foodAfterSlow, atTheEnd, body().getWorld().getDifficulty(), log());
            boolean fast = near(fastHealed, 2.0, EXACT) && saturationAfterFast == 3.0F;
            boolean slow = before80 == HURT_HEALTH && near(at80, HURT_HEALTH + 1.0, EXACT) && foodAfterSlow == 17;
            return verdict(fast && slow && near(atTheEnd, HURT_HEALTH + 1.0, EXACT), detail);
        }
    }

    /** At a food level of 0 it loses a health point every 80 ticks, down to where the difficulty stops it. */
    private static final class Starves extends Scenario {
        private static final int FROM = 5;
        private static final double HEALTH_AT_START = 3.0;
        private final double[] healthAfter = new double[3];

        @Override
        public String id() {
            return "hunger_starves";
        }

        @Override
        public String claim() {
            return "With no food and a food level of 0 the demo companion loses 1 health every 80 ticks, and on normal difficulty stops at 1";
        }

        @Override
        public int timeoutTicks() {
            return FROM + 3 * HungerRules.HEALTH_TICKS + 20;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
            packNoFood();
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == FROM) {
                hunger().set(0, 0.0F);
                body().setHealth(HEALTH_AT_START);
            }
            for (int hit = 1; hit <= healthAfter.length; hit++) {
                if (tick == FROM + hit * HungerRules.HEALTH_TICKS + 2) {
                    healthAfter[hit - 1] = body().getHealth();
                }
            }
            if (tick < FROM + 3 * HungerRules.HEALTH_TICKS + 5) {
                return null;
            }
            Difficulty difficulty = body().getWorld().getDifficulty();
            String detail = Checks.fmt("from %.1f health on %s: %.1f after 80 ticks, %.1f after 160, %.1f after 240; alive: %b; log: %s",
                    HEALTH_AT_START, difficulty, healthAfter[0], healthAfter[1], healthAfter[2], !body().isDead(), log());
            return verdict(difficulty == Difficulty.NORMAL && healthAfter[0] == 2.0 && healthAfter[1] == 1.0 && healthAfter[2] == 1.0
                    && timesSaid("hunger: starving") == 1, detail);
        }
    }

    /**
     * Dying mid-meal: the piece is kept, hunger waits while it is away, and it comes back as a respawned player. It is
     * killed on the first tick the game counts its meal down ({@link HungerChecks#underWayByTheGamesCount}), not at a fixed tick:
     * on Paper a meal can end after a few ticks on a server that falls behind. The look while it is away and the verdict
     * come the same number of ticks after the kill as they did when it was killed at tick 8: 52 and 117.
     */
    private static final class AfterReturn extends Scenario {
        private static final int HUNGRY_AT = 2;
        /** A meal the game has not counted down by this tick is not staged. */
        private static final int KILLED_BY = 30;
        private static final int AWAY_AFTER = 52;
        private static final int VERDICT_AFTER = 117;
        private int mealBegan = -1;
        private int useTicksAtStart = -1;
        private int killedAt = -1;
        private int leftWhenKilled = -1;
        private boolean wasEating;
        private boolean waitedWhileAway;

        @Override
        public String id() {
            return "hunger_after_return";
        }

        @Override
        public String claim() {
            return "Killed at 3 food in the middle of a meal, the demo companion keeps the bread, its hunger does not run while it is away, "
                    + "and it returns as a respawned player does: 20 food, 5 saturation, no exhaustion, full health";
        }

        @Override
        public int timeoutTicks() {
            return KILLED_BY + VERDICT_AFTER + 10;
        }

        /** The owner slept in a bed 2 blocks in front of where they stand, so it comes back where it was. */
        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
            owner.sleptIn(arena.at(OWNER_DX + 2, 0, 0.0F));
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == HUNGRY_AT) {
                hunger().set(3, 0.0F);
                hunger().exhaust(2.0F);
            }
            if (killedAt < 0) {
                return killWhileTheGameCountsTheMealDown(tick, fresh);
            }
            if (tick == killedAt + AWAY_AFTER) {
                waitedWhileAway = body().isDead() && hunger().foodLevel() == 3 && hunger().exhaustion() == 2.0F;
            }
            if (tick < killedAt + VERDICT_AFTER) {
                return null;
            }
            String detail = Checks.fmt("use time %d ticks as the meal began at tick %d, the game's %d for bread; eating when killed "
                            + "at tick %d, with %d use ticks left: %b; still 3 food and 2.0 exhaustion at tick %d while away: %b; "
                            + "back: %b, food %d, saturation %.1f, exhaustion %.2f, health %.1f, bread %d, holding %s; log: %s",
                    useTicksAtStart, mealBegan, FOOD_USE_TICKS, killedAt, leftWhenKilled, wasEating, killedAt + AWAY_AFTER,
                    waitedWhileAway, !body().isDead(), hunger().foodLevel(), hunger().saturation(), hunger().exhaustion(),
                    body().getHealth(), packed(Material.BREAD), held(), log());
            boolean asRespawned = hunger().foodLevel() == 20 && hunger().saturation() == 5.0F && hunger().exhaustion() == 0.0F;
            return verdict(useTicksAtStart == FOOD_USE_TICKS && wasEating && waitedWhileAway && !body().isDead() && asRespawned
                    && body().getHealth() == 20.0 && packed(Material.BREAD) == 8 && held() == Material.IRON_SWORD
                    && timesSaid("returned fed") == 1, detail);
        }

        /** Kills it on the first tick the game counts its meal down; "cannot stage" if the game ended the meal first. */
        private Outcome killWhileTheGameCountsTheMealDown(int tick, List<String> fresh) {
            if (mealBegan < 0) {
                if (heard(fresh, "eating bread")) {
                    mealBegan = tick;
                    useTicksAtStart = body().getActiveItemRemainingTime();
                    return null;
                }
                return tick < KILLED_BY ? null
                        : Outcome.fail(Checks.fmt("cannot stage: no meal began by tick %d; log: %s", KILLED_BY, log()));
            }
            if (underWayByTheGamesCount(body())) {
                killedAt = tick;
                leftWhenKilled = body().getActiveItemRemainingTime();
                wasEating = timesSaid("eating bread") == 1 && timesSaid("ate") == 0;
                body().setHealth(0.0);
                return null;
            }
            if (body().hasActiveItem() && tick < KILLED_BY) {
                return null;
            }
            return Outcome.fail(Checks.fmt("cannot stage: the meal that began at tick %d was not under way by the game's count at "
                            + "tick %d (holding an item in use: %b, %d use ticks left), so it could not be killed in the middle of it; "
                            + "log: %s", mealBegan, tick, body().hasActiveItem(), body().getActiveItemRemainingTime(), log()));
        }
    }

    /** The gauge in the pack screen, and the one chat line: how an owner reads a hunger that has no bar. */
    private static final class Gauge extends Scenario {
        private String full;
        private String low;
        private String sick;

        @Override
        public String id() {
            return "hunger_gauge";
        }

        @Override
        public String claim() {
            return "The last slot of the demo companion's pack shows its food level as an item count that cannot be taken, turns to rotten flesh "
                    + "under the Hunger effect, and its owner is told once when it gets too hungry to sprint";
        }

        @Override
        public int timeoutTicks() {
            return 20;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
            packNoFood();
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            switch (tick) {
                case 3 -> {
                    full = gauge();
                    hunger().set(6, 0.0F);
                }
                case 6 -> {
                    low = gauge();
                    body().addPotionEffect(new PotionEffect(PotionEffectType.HUNGER, 200, 0));
                }
                case 9 -> sick = gauge();
                default -> {
                }
            }
            if (tick < 10) {
                return null;
            }
            String detail = Checks.fmt("full: %s; at 6 food: %s; with the Hunger effect: %s; owner told %d time(s): %s",
                    full, low, sick, owner.told().size(), owner.told());
            return verdict(full.equals("20 x COOKED_CHICKEN, Food 20 of 20, Saturation 5.0, marker")
                    && low.equals("6 x COOKED_CHICKEN, Food 6 of 20, Saturation 0.0, too hungry to sprint, marker")
                    && sick.equals("6 x ROTTEN_FLESH, Food 6 of 20, Saturation 0.0, too hungry to sprint, Hunger effect, marker")
                    && owner.told().equals(List.of("Ranger is too hungry to sprint. They eat food from their pack by themselves."))
                    && timesSaid("too hungry to sprint") == 1, detail);
        }

        private String gauge() {
            ItemStack item = companion.pack().getInventory().getItem(CompanionPack.HUNGER_GAUGE_SLOT);
            PlainTextComponentSerializer plain = PlainTextComponentSerializer.plainText();
            return Checks.fmt("%d x %s, %s, %s, %s", item.getAmount(), item.getType(), plain.serialize(item.getItemMeta().displayName()),
                    plain.serialize(item.getItemMeta().lore().getFirst()), CompanionPack.isMarker(item) ? "marker" : "an ordinary item");
        }
    }

    /**
     * The /companion hunger command: what each form does and answers, read through its answer without a player, and its give
     * typed by a stand-in player through the command's own entry, read from the lines that player was sent (SES-13, line 3,
     * by decision 9). The stand-in joins a demo of the check's own beside the first scene, so the companion it types to is
     * made by that demo's join, as a player finds them; the golden apples are conjured by the command, as a player's are.
     */
    private static final class Command extends Scenario {
        /** The stand-in stands this far to the side of the first scene's owner, so the two scenes keep apart. */
        private static final int TYPED_DZ = 4;
        private static final String GAVE_2 = "Ranger has 2 more golden apples in their pack.";
        private static final String GAVE_1 = "Ranger has 1 more golden apple in their pack.";
        private final HungerCommand command = new HungerCommand();
        private DemoMode demo;
        private AiOrderChecks.TypedScene typed;

        @Override
        public String id() {
            return "hunger_command";
        }

        @Override
        public String claim() {
            return "The hunger command reads the demo companion's hunger, sets its food level and saturation, puts food in its pack, "
                    + "and answers with its forms when it is given something else; typed by a player, give golden_apple 2 and then "
                    + "give golden_apple 1 send them \"" + GAVE_2 + "\" and then \"" + GAVE_1 + "\", and nothing else";
        }

        @Override
        public int timeoutTicks() {
            return 10;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
            packNoFood();
            demo = new DemoMode(JavaPlugin.getPlugin(SpikePlugin.class), arena.held, arena.beds,
                    CheckRecordFolders.fresh(), CheckDemoRecord.DEFAULT);
            typed = AiOrderChecks.TypedScene.joined(arena, demo, StandInPlayer.NAME, TYPED_DZ);
        }

        @Override
        void beforeCompanionTick(int tick) {
            demo.tick();
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick < 3) {
                return null;
            }
            String read = command.answer(companion, List.of());
            String set = command.answer(companion, List.of("6", "2.5"));
            boolean wasSet = hunger().foodLevel() == 6 && hunger().saturation() == 2.5F;
            String foodOnly = command.answer(companion, List.of("17"));
            boolean saturationCleared = hunger().foodLevel() == 17 && hunger().saturation() == 0.0F;
            String notFood = command.answer(companion, List.of("give", "stone"));
            String tooMuch = command.answer(companion, List.of("21"));
            int applesBefore = applesIn(typed.companion());
            int heard = typed.player.heard().size();
            typed.type("hunger", "give", "golden_apple", "2");
            typed.type("hunger", "give", "golden_apple", "1");
            List<String> sent = typed.heardSince(heard);
            int applesGiven = applesIn(typed.companion()) - applesBefore;
            demo.removeAll();
            String detail = Checks.fmt("read: %s | set 6 2.5: %s | set 17: %s | give stone: %s | set 21: %s | typed give golden_apple 2,"
                    + " then give golden_apple 1, the stand-in was sent: %s (golden apples put in the pack: %d)", read, set, foodOnly,
                    notFood, tooMuch, sent, applesGiven);
            return verdict(read.startsWith("Ranger: food 20 of 20, saturation 5.0, exhaustion 0.00 of 4; health 20.0 of 20.0, not healing or starving")
                    && wasSet && set.contains("food 6 of 20, saturation 2.5") && set.contains("too hungry to sprint")
                    && saturationCleared
                    && notFood.startsWith("That is not a food item") && notFood.contains("/companion hunger")
                    && tooMuch.startsWith("Food is 0 to 20") && tooMuch.contains("/companion hunger")
                    && hunger().foodLevel() == 17
                    && sent.equals(List.of(GAVE_2, GAVE_1)) && applesGiven == 3, detail);
        }

        private static int applesIn(DemoCompanion other) {
            return other.pack().getInventory().all(Material.GOLDEN_APPLE).values().stream().mapToInt(ItemStack::getAmount).sum();
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            demo.removeAll();
            return Outcome.fail("timed out");
        }
    }

    /** What the hunger command does with numbers that are not numbers it can use. */
    private static final class CommandRefuses extends Scenario {
        private static final List<List<String>> REFUSED = List.of(
                List.of("5", "NaN"), List.of("5", "Infinity"), List.of("5", "-1"), List.of("abc"), List.of("5", "abc"));
        private final HungerCommand command = new HungerCommand();

        @Override
        public String id() {
            return "hunger_command_refuses";
        }

        @Override
        public String claim() {
            return "The hunger command refuses a saturation of NaN or Infinity, a negative one and a word, says what was"
                    + " wrong, and leaves the food level and saturation as they were";
        }

        @Override
        public int timeoutTicks() {
            return 10;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick < 3) {
                return null;
            }
            command.answer(companion, List.of("17", "2.5"));
            List<String> answers = new ArrayList<>();
            boolean unchanged = true;
            for (List<String> words : REFUSED) {
                answers.add(String.join(" ", words) + " -> " + command.answer(companion, words));
                unchanged &= hunger().foodLevel() == 17 && hunger().saturation() == 2.5F;
            }
            boolean saidWhy = answers.get(0).contains("-> Food is 0 to 20") && answers.get(1).contains("-> Food is 0 to 20")
                    && answers.get(2).contains("-> Food is 0 to 20") && answers.get(3).contains("-> That is not a number.")
                    && answers.get(4).contains("-> That is not a number.")
                    && answers.stream().allMatch(answer -> answer.contains("/companion hunger"));
            return verdict(unchanged && saidWhy, Checks.fmt("set to 17 and 2.5 first; then %s; food %d and saturation %.1f after all of them",
                    String.join(" | ", answers), hunger().foodLevel(), hunger().saturation()));
        }
    }

    /**
     * Its owner changes the pack while it eats, which dresses the body from the pack. With nothing in the
     * pack's main-hand slot that empties the hand, and an empty hand is also how a finished meal looks. It is dressed on
     * the first tick the game counts the meal down ({@link HungerChecks#underWayByTheGamesCount}), not at a fixed tick: on Paper a
     * meal can end after a few ticks on a server that falls behind.
     *
     * <p>A wave of checks starts on one tick, and the ticks after it are the slowest of the run: one of them can last
     * longer than the 1.65 seconds after which Paper ends this meal by the clock, and then there is nothing left to dress.
     * So the companion is made hungry only at {@link #HUNGRY_AT}, and a meal the clock ended before it could be dressed is
     * staged again, {@link #MEALS} in all. Only the staging is repeated: the first meal that is dressed is judged.
     */
    private static final class MealEndsWhenDressed extends Scenario {
        private static final int MAIN_HAND_SLOT = 40;
        private static final int HUNGRY_AT = 60;
        private static final int MEALS = 3;
        private static final int BREAD = 8;
        private int mealBegan = -1;
        private int useTicksAtStart = -1;
        private int endedByTheClock;

        @Override
        public String id() {
            return "hunger_meal_ends_when_dressed";
        }

        @Override
        public String claim() {
            return "Dressing the demo companion from its pack while the game counts a meal down, with nothing in the pack's "
                    + "main-hand slot, stops the meal: the bread goes back and no food is added";
        }

        @Override
        public int timeoutTicks() {
            return 200;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
        }

        /** Hungry, with the bread it starts with: a meal begins on its next tick. */
        private void makeHungry() {
            mealBegan = -1;
            packOnly(Material.BREAD, BREAD);
            hunger().set(10, 0.0F);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick < HUNGRY_AT) {
                return null;
            }
            if (tick == HUNGRY_AT) {
                makeHungry();
                return null;
            }
            if (mealBegan < 0) {
                if (heard(fresh, "eating bread")) {
                    mealBegan = tick;
                    useTicksAtStart = body().getActiveItemRemainingTime();
                }
                return null;
            }
            if (!underWayByTheGamesCount(body())) {
                if (body().hasActiveItem()) {
                    return null;
                }
                endedByTheClock++;
                if (endedByTheClock < MEALS) {
                    makeHungry();
                    return null;
                }
                return Outcome.fail(Checks.fmt("cannot stage: the game ended %d meals, the last %d ticks in, before a tick on "
                        + "which it had counted the meal down and the check could dress it; log: %s", endedByTheClock,
                        tick - mealBegan, log()));
            }
            int breadWhileEating = packed(Material.BREAD);
            int leftWhenDressed = body().getActiveItemRemainingTime();
            companion.pack().getInventory().setItem(MAIN_HAND_SLOT, null);
            companion.dress();
            String detail = Checks.fmt("8 bread, %d in the pack while it ate; use time %d ticks as the meal began, the game's %d "
                            + "for bread; dressed %d ticks into the meal, with %d use ticks left, with an empty main-hand slot: "
                            + "%d bread in the pack, food %d (was 10), still eating: %b; meals the clock ended before: %d; log: %s",
                    breadWhileEating, useTicksAtStart, FOOD_USE_TICKS, tick - mealBegan, leftWhenDressed,
                    packed(Material.BREAD), hunger().foodLevel(), body().hasActiveItem(), endedByTheClock, log());
            return verdict(useTicksAtStart == FOOD_USE_TICKS && breadWhileEating == BREAD - 1
                    && packed(Material.BREAD) == BREAD && hunger().foodLevel() == 10 && !body().hasActiveItem()
                    && timesSaid("stopped eating") == 1 && timesSaid("ate ") == endedByTheClock, detail);
        }
    }

    /**
     * A meal with something more urgent cutting in, run on a meal of its own with no companion around it. The
     * piece is in the hand and out of the pack while the meal lasts, and it is eaten whole or goes back whole. Midway
     * means on the first tick the game counts the meal down ({@link HungerChecks#underWayByTheGamesCount}), not a fixed number of
     * ticks in: on Paper a meal can end after a few ticks on a server that falls behind.
     */
    private static final class MealCutShort implements Check {
        private static final int START_AT = 2;
        private static final int APPLES = 2;
        private static final int FOOD_AT_START = 10;
        private final String id;
        private final boolean onceTheGameHasFinished;
        private final List<String> said = new ArrayList<>();
        private Mannequin body;
        private CompanionPack pack;
        private Hunger hunger;
        private Meal meal;
        private int begunAt = -1;
        private int cutShortAt = -1;
        private int inPackWhileEating = -1;
        private int useTicksAtStart = -1;
        private int leftWhenCut = -1;

        MealCutShort(String id, boolean onceTheGameHasFinished) {
            this.id = id;
            this.onceTheGameHasFinished = onceTheGameHasFinished;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public String claim() {
            return onceTheGameHasFinished
                    ? "A golden apple the game has finished counts as eaten when a fight cuts in on that same tick: the"
                            + " apple is gone from the pack and its food is added, as its effects already are"
                    : "A golden apple being eaten is in the hand and not in the pack; a fight that cuts in while the game"
                            + " counts the meal down puts it back, and adds no food and no effects";
        }

        @Override
        public int timeoutTicks() {
            return 120;
        }

        /** Hurt to under half its health, so that it wants the apple. */
        @Override
        public void start(Arena arena) {
            body = arena.mannequin(0, 0);
            body.setHealth(8.0);
            pack = new CompanionPack("Ranger");
            pack.getInventory().addItem(new ItemStack(Material.GOLDEN_APPLE, APPLES));
            hunger = new Hunger();
            hunger.set(FOOD_AT_START, 0.0F);
            meal = new Meal(pack, hunger, said::add, "Ranger", said::add);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (tick < START_AT) {
                return null;
            }
            if (cutShortAt >= 0) {
                return judge();
            }
            boolean gameHasFinished = meal.isEating() && !body.hasActiveItem();
            boolean isMidway = meal.isEating() && underWayByTheGamesCount(body);
            if (onceTheGameHasFinished ? gameHasFinished : isMidway) {
                inPackWhileEating = applesInPack();
                leftWhenCut = body.getActiveItemRemainingTime();
                meal.interrupt(body);
                cutShortAt = tick;
                return null;
            }
            if (!onceTheGameHasFinished && gameHasFinished) {
                return Outcome.fail(Checks.fmt("cannot stage: the game ended the meal %d ticks in, before a tick on which it"
                        + " had counted the meal down and the fight could cut in; log: %s", tick - begunAt, String.join(" / ", said)));
            }
            meal.tick(body);
            if (begunAt < 0 && meal.isEating()) {
                begunAt = tick;
                useTicksAtStart = body.getActiveItemRemainingTime();
            }
            return null;
        }

        private Outcome judge() {
            boolean ate = said.stream().anyMatch(line -> line.startsWith(dev.hallonia.spike.core.Meal.ATE_PREFIX + "golden_apple"));
            boolean stopped = said.contains("stopped eating");
            boolean buffed = body.hasPotionEffect(PotionEffectType.REGENERATION);
            String detail = Checks.fmt("%d apples at the start, %d in the pack while it ate; cut short %d ticks into the meal;"
                            + " afterwards %d in the pack, food %d (was %d), Regeneration on: %b, still eating: %b; log: %s",
                    APPLES, inPackWhileEating, cutShortAt - begunAt, applesInPack(), hunger.foodLevel(), FOOD_AT_START,
                    buffed, meal.isEating(), String.join(" / ", said));
            if (!onceTheGameHasFinished) {
                detail = Checks.fmt("use time %d ticks as the meal began, the game's %d for a golden apple; %d use ticks left"
                        + " when cut short; %s", useTicksAtStart, FOOD_USE_TICKS, leftWhenCut, detail);
            }
            boolean pieceWasInHand = inPackWhileEating == APPLES - 1;
            boolean eatenWhole = applesInPack() == APPLES - 1 && hunger.foodLevel() == FOOD_AT_START + 4 && buffed && ate && !stopped;
            boolean putBackWhole = applesInPack() == APPLES && hunger.foodLevel() == FOOD_AT_START && !buffed && !ate && stopped;
            boolean cutInByTheGamesCount = useTicksAtStart == FOOD_USE_TICKS && leftWhenCut > 0 && leftWhenCut < FOOD_USE_TICKS;
            boolean pass = pieceWasInHand && !meal.isEating()
                    && (onceTheGameHasFinished ? eatenWhole : putBackWhole && cutInByTheGamesCount);
            return pass ? Outcome.pass(detail) : Outcome.fail(detail);
        }

        private int applesInPack() {
            return pack.getInventory().all(Material.GOLDEN_APPLE).values().stream().mapToInt(ItemStack::getAmount).sum();
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("the meal was never cut short; log: " + String.join(" / ", said));
        }
    }
}
