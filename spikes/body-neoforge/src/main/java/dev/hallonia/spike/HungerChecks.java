package dev.hallonia.spike;

import static dev.hallonia.spike.CheckAnswers.fmt;

import dev.hallonia.spike.core.Facing;
import dev.hallonia.spike.core.HeldBodies;
import dev.hallonia.spike.core.Home;
import dev.hallonia.spike.core.HorizontalDistance;
import dev.hallonia.spike.core.Hunger;
import dev.hallonia.spike.core.KeptCondition;
import dev.hallonia.spike.core.OwnersHands;
import dev.hallonia.spike.core.PackRules;
import dev.hallonia.spike.core.Position;
import dev.hallonia.spike.core.Standing;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Checks of a companion's hunger, meals and healing. The names, scenes and numbers are those of the Paper plugin's
 * {@code HungerChecks}, written out here; those from hunger_kept_over_a_restart on are the mod's own. A scene is set
 * after the tick of its number, so what it does is read whole ticks later.
 */
final class HungerChecks {
    /** The game's use time for bread: 1.6 seconds (Consumables.DEFAULT_FOOD), times 20. */
    private static final int BREAD_USE_TICKS = 32;

    private HungerChecks() {
    }

    static List<Check> all(HeldBodies held) {
        return List.of(new EatBread(), new EatsBread(held), new StewBowl(held), new HealsWhenFed(held),
                new NoSprintWhenLow(held), new SprintAtSeven(held), new HitCost(held), new AfterReturn(held),
                new Gauge(held), new OverARestart(held), new AtALeaveWithAFullPack(held),
                new AConditionNotWritten(held), new AWrongNumber(held), new AsThePackCloses(held));
    }

    /** What the game does by itself when a mannequin uses bread, with no companion there: the meals rest on it. */
    private static final class EatBread implements Check {
        private static final int START_AT = 2;
        private Mannequin mannequin;
        private float healthBefore;
        private int useTicks;

        @Override
        public String id() {
            return "eat_bread";
        }

        @Override
        public String claim() {
            return "A hurt mannequin told to use bread eats it: the game gives the meal its use time of 32 ticks, ends"
                    + " it by itself after them, uses up one piece and gives no health";
        }

        @Override
        public int timeoutTicks() {
            return 80;
        }

        @Override
        public void start(Arena arena) {
            mannequin = arena.mannequin(0, 0, Arena.FACING_PLUS_X);
            mannequin.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BREAD, 2));
            mannequin.hurtServer(arena.level, mannequin.damageSources().generic(), 8.0F);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (tick == START_AT) {
                healthBefore = mannequin.getHealth();
                mannequin.startUsingItem(InteractionHand.MAIN_HAND);
                useTicks = mannequin.getUseItemRemainingTicks();
            }
            if (tick < START_AT || mannequin.isUsingItem()) {
                return null;
            }
            CheckAnswers answers = new CheckAnswers();
            answers.record(fmt("use time: %d ticks (%d)", useTicks, BREAD_USE_TICKS), useTicks == BREAD_USE_TICKS);
            answers.record(fmt("the meal ended after %d ticks (%d)", tick - START_AT, BREAD_USE_TICKS),
                    tick - START_AT == BREAD_USE_TICKS);
            answers.record(fmt("bread left: %d (1)", mannequin.getMainHandItem().getCount()),
                    mannequin.getMainHandItem().getCount() == 1);
            answers.record(fmt("health: %.1f before, %.1f after (the same)", healthBefore, mannequin.getHealth()),
                    healthBefore < 20.0F && mannequin.getHealth() == healthBefore);
            return answers.outcome();
        }
    }

    /** A companion of the session with a pack, its hunger in reach. */
    private abstract static class Hungry extends PackChecks.Packed {
        CheckOwner owner;

        Hungry(HeldBodies held) {
            super(held);
        }

        /** The owner stands at {@code dx}; this lies in the pack's first slot, where a new companion has 8 bread. */
        final void joinsWith(Arena arena, double dx, ItemStack food) {
            session = session(arena.level.getServer());
            player = new PackChecks.PackPlayer(arena.level, id);
            player.pack().setItem(0, food);
            joins(arena, dx);
        }

        final void joins(Arena arena, double dx) {
            owner = ownerAt(arena, dx, 0);
            owner.has(player.pack());
            session.joined(id, owner);
        }

        final Hunger hunger() {
            return packs.nourishmentOf(id).orElseThrow().hunger();
        }

        final MannequinBody body() {
            return made.getLast();
        }

        /** How many of the companion's log lines start so. */
        final int said(String start) {
            return (int) lines.stream().filter(line -> line.startsWith(LINE + start)).count();
        }

        final void recordFood(String when, String expected) {
            record(when, fmt("food %d, saturation %.1f, health %.1f", hunger().foodLevel(), hunger().saturation(),
                    body().health()), expected);
        }

        final void recordPack(String what, int slot, String expected) {
            record(what, PackChecks.named(player.pack().getItem(slot)), expected);
        }

        final void recordBeside(String when, String expected) {
            record("beside the pack " + when, player.pack().condition().now().beside().stream().map(PackChecks::named)
                    .toList().toString(), expected);
        }

        /** The server comes up again on this file: a session and a login of their own, and no tick yet. */
        final void isBackFrom(Arena arena, CompoundTag file) {
            player = readFrom(file, arena);
            session = session(arena.level.getServer());
            joins(arena, 0);
        }

        static CompoundTag conditionIn(CompoundTag file) {
            return PackChecks.packIn(file).getCompoundOrEmpty("condition");
        }
    }

    private static final class EatsBread extends Hungry {
        private static final int QUIET = 30;
        private int phase;
        private int began;
        private int mealBegan;

        EatsBread(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "hunger_eats_bread";
        }

        @Override
        public String claim() {
            return "Unhurt, the companion leaves its bread alone at 16 food and eats one at 15 (food 20, saturation 6,"
                    + " no health from the meal); at 17 it waits again until it is hurt, then eats at once and starts"
                    + " to heal; each piece leaves its pack once, and it holds its sword again";
        }

        @Override
        public int timeoutTicks() {
            return 200;
        }

        @Override
        Outcome step(Arena arena, int tick) {
            if (tick == 1) {
                joinsWith(arena, 0, new ItemStack(Items.BREAD, 8));
                hunger().set(16, 0.0F);
                began = tick;
            }
            int meals = said("eating bread");
            session.tick();
            mealBegan = said("eating bread") > meals ? tick : mealBegan;
            if (phase == 0 && tick == began + QUIET) {
                record("meals at 16 food", "" + said("eating"), "0");
                hunger().set(15, 0.0F);
                next(tick);
            } else if (phase == 1 && said("ate bread") == 1) {
                record("ticks of the meal", "" + (tick - mealBegan), "" + BREAD_USE_TICKS);
                recordFood("after one at 15", "food 20, saturation 6.0, health 20.0");
                recordPack("in the pack", 0, "7 bread");
                record("in its hand", worn(EquipmentSlot.MAINHAND), "1 iron_sword");
                hunger().set(17, 0.0F);
                next(tick);
            } else if (phase == 2 && tick == began + QUIET) {
                record("meals at 17 food", "" + (said("eating") - 1), "0");
                body().setHealth(15.0);
                next(tick);
            } else if (phase == 3 && said("ate bread") == 2) {
                record("it ate within 2 ticks of the hurt", yesNo(mealBegan <= began + 2), "yes");
                next(tick);
            } else if (phase == 4 && tick == began + 12) {
                record("health 12 ticks after", fmt("%.1f", body().health()), "16.0");
                recordPack("in the pack", 0, "6 bread");
                return finish(arena.level);
            }
            return null;
        }

        private void next(int tick) {
            phase++;
            began = tick;
        }
    }

    private static final class StewBowl extends Hungry {
        StewBowl(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "hunger_stew_bowl";
        }

        @Override
        public String claim() {
            return "The companion at 10 food eats a mushroom stew (food 16, saturation 7.2), has the bowl in its pack"
                    + " and holds its sword again";
        }

        @Override
        public int timeoutTicks() {
            return 60;
        }

        @Override
        Outcome step(Arena arena, int tick) {
            if (tick == 1) {
                joinsWith(arena, 0, new ItemStack(Items.MUSHROOM_STEW));
                hunger().set(10, 0.0F);
            }
            session.tick();
            if (said("ate mushroom_stew") == 0) {
                return null;
            }
            recordFood("after the stew", "food 16, saturation 7.2, health 20.0");
            recordPack("in the pack", 0, "1 bowl");
            record("in its hand", worn(EquipmentSlot.MAINHAND), "1 iron_sword");
            return finish(arena.level);
        }
    }

    private static final class HealsWhenFed extends Hungry {
        private static final int FAST_FROM = 5;
        private static final int SLOW_FROM = 40;

        HealsWhenFed(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "hunger_heals_when_fed";
        }

        @Override
        public String claim() {
            return "Hurt, at a full food level with 5 saturation the companion gets 2 health back in 30 ticks; at 18"
                    + " food with none it gets 1 back on the 80th tick, which costs it a food point, and at 17 it heals"
                    + " no more";
        }

        @Override
        public int timeoutTicks() {
            return SLOW_FROM + 200;
        }

        @Override
        Outcome step(Arena arena, int tick) {
            if (tick == 1) {
                joinsWith(arena, 0, ItemStack.EMPTY);
            }
            session.tick();
            switch (tick) {
                case FAST_FROM -> hurt(20, 5.0F);
                case FAST_FROM + 30 -> recordFood("after 30 ticks", "food 20, saturation 3.0, health 12.0");
                case SLOW_FROM -> hurt(18, 0.0F);
                case SLOW_FROM + 79 -> recordFood("after 79 ticks", "food 18, saturation 0.0, health 10.0");
                case SLOW_FROM + 80 -> recordFood("after 80 ticks", "food 18, saturation 0.0, health 11.0");
                case SLOW_FROM + 81 -> recordFood("after 81 ticks", "food 17, saturation 0.0, health 11.0");
                case SLOW_FROM + 190 -> {
                    recordFood("after 190 ticks", "food 17, saturation 0.0, health 11.0");
                    return finish(arena.level);
                }
                default -> {
                }
            }
            return null;
        }

        private void hurt(int food, float saturation) {
            hunger().set(food, saturation);
            body().setHealth(10.0);
        }
    }

    /** Its owner goes off 22 blocks along +X and it goes after them: beyond 8 blocks it sprints, if it may. */
    private abstract static class Run extends Hungry {
        private static final int OWNER_LEAVES_AT = 5;
        private static final int VERDICT_AT = 150;
        private static final double FASTER_THAN_WALKING = 0.25;
        private final int food;
        private final boolean sprints;
        private Position last;
        private boolean lastWasFar;
        private double moved;
        private double movedWhileFar;
        private double fastestTick;

        Run(HeldBodies held, int food, boolean sprints) {
            super(held);
            this.food = food;
            this.sprints = sprints;
        }

        @Override
        public int timeoutTicks() {
            return VERDICT_AT + 10;
        }

        @Override
        Outcome step(Arena arena, int tick) {
            if (tick == 1) {
                joinsWith(arena, -13, ItemStack.EMPTY);
                hunger().set(food, 0.0F);
            }
            session.tick();
            Position here = body().standing().at();
            if (tick == OWNER_LEAVES_AT) {
                owner.moveTo(here.offset(22.0, 0.0, 0.0));
            }
            if (last != null) {
                double step = HorizontalDistance.between(last.x(), last.z(), here.x(), here.z());
                moved += step;
                movedWhileFar += lastWasFar ? step : 0.0;
                fastestTick = Math.max(fastestTick, step);
            }
            last = here;
            Position theirs = owner.position();
            lastWasFar = HorizontalDistance.between(here.x(), here.z(), theirs.x(), theirs.z()) > 8.0;
            return tick < VERDICT_AT ? null : judged(arena);
        }

        private Outcome judged(Arena arena) {
            double spent = hunger().exhaustion();
            double playerWouldSpend = sprints ? 0.1 * movedWhileFar : 0.0;
            answers.record(fmt("moved %.2f blocks, %.2f of them more than 8 behind (over 3)", moved, movedWhileFar),
                    moved > 3.0);
            answers.record(fmt("the fastest tick: %.4f blocks (%s 0.25)", fastestTick, sprints ? "over" : "under"),
                    fastestTick > FASTER_THAN_WALKING == sprints);
            // Two ticks of sprinting: check and steering may differ by one at each end of it, as on Paper.
            answers.record(fmt("exhaustion: %.3f (a player's %.3f)", spent, playerWouldSpend),
                    sprints ? Math.abs(spent - playerWouldSpend) <= 0.06 && spent > 0.5 : spent == 0.0);
            return finish(arena.level);
        }
    }

    private static final class NoSprintWhenLow extends Run {
        NoSprintWhenLow(HeldBodies held) {
            super(held, 6, false);
        }

        @Override
        public String id() {
            return "hunger_no_sprint_when_low";
        }

        @Override
        public String claim() {
            return "At a food level of 6 the companion walks where it would sprint, and so spends nothing";
        }
    }

    private static final class SprintAtSeven extends Run {
        SprintAtSeven(HeldBodies held) {
            super(held, 7, true);
        }

        @Override
        public String id() {
            return "hunger_sprint_at_seven";
        }

        @Override
        public String claim() {
            return "At a food level of 7 the companion still sprints, at a player's 0.1 exhaustion a block";
        }
    }

    private static final class HitCost extends Hungry {
        HitCost(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "hunger_hit_cost";
        }

        @Override
        public String claim() {
            return "A hit taken costs the companion its damage type's exhaustion: 0.1 for a cactus, nothing for a fall";
        }

        @Override
        public int timeoutTicks() {
            return 60;
        }

        @Override
        Outcome step(Arena arena, int tick) {
            if (tick == 1) {
                joinsWith(arena, 0, ItemStack.EMPTY);
                // Below 18 nothing heals, so the only exhaustion is from the hits.
                hunger().set(17, 0.0F);
            }
            session.tick();
            Mannequin mannequin = body().mannequin();
            switch (tick) {
                case 5 -> mannequin.hurtServer(arena.level, mannequin.damageSources().cactus(), 4.0F);
                case 40 -> {
                    recordExhaustion("after the cactus");
                    mannequin.hurtServer(arena.level, mannequin.damageSources().fall(), 4.0F);
                }
                case 45 -> {
                    recordExhaustion("after the fall");
                    record("hits it took", "" + said("took"), "2");
                    return finish(arena.level);
                }
                default -> {
                }
            }
            return null;
        }

        private void recordExhaustion(String when) {
            record("exhaustion " + when, fmt("%.3f", hunger().exhaustion()), "0.100");
        }
    }

    private static final class AfterReturn extends Hungry {
        private static final int KILLED_AT = 10;
        private int backAt;

        AfterReturn(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "hunger_after_return";
        }

        @Override
        public String claim() {
            return "Killed at 3 food in the middle of a meal, the companion keeps the bread, its hunger does not run"
                    + " while it is away, a save then has it fed, and it returns as a respawned player does: 20 food, 5"
                    + " saturation, no exhaustion, full health";
        }

        /** 5 seconds from the kill, and one try a second. */
        @Override
        public int timeoutTicks() {
            return KILLED_AT + 130;
        }

        @Override
        Outcome step(Arena arena, int tick) {
            if (tick == 1) {
                joinsWith(arena, 0, new ItemStack(Items.BREAD, 8));
                owner.respawnsAt(() -> Optional.of(new Home(Optional.of(new Standing(
                        new Position(OVERWORLD, arena.x(-4), FEET, arena.z(0)), new Facing(0.0F, 0.0F))), "your bed")));
                hunger().set(3, 0.0F);
                hunger().exhaust(2.0F);
            }
            if (tick == KILLED_AT) {
                record("in its hand as it is killed", worn(EquipmentSlot.MAINHAND), "1 bread");
                recordPack("in the pack then", 0, "7 bread");
                body().mannequin().kill(arena.level);
            }
            session.tick();
            if (tick == KILLED_AT + 52) {
                record("away", fmt("food %d, exhaustion %.1f", hunger().foodLevel(), hunger().exhaustion()),
                        "food 3, exhaustion 2.0");
                KeptCondition<ItemStack> saved = player.pack().condition().now();
                record("in a save then", fmt("food %d, full health: %s, beside the pack: %d", saved.food(),
                        yesNo(saved.health().isEmpty()), saved.beside().size()),
                        "food 20, full health: yes, beside the pack: 0");
            }
            backAt = made.size() == 2 && backAt == 0 ? tick : backAt;
            if (backAt == 0 || tick < backAt + 2) {
                return null;
            }
            recordFood("back", "food 20, saturation 5.0, health 20.0");
            record("exhaustion", fmt("%.1f", hunger().exhaustion()), "0.0");
            recordPack("in the pack", 0, "8 bread");
            record("in its hand", worn(EquipmentSlot.MAINHAND), "1 iron_sword");
            return finish(arena.level);
        }
    }

    private static final class Gauge extends Hungry {
        private static final int SLOT = 44;

        Gauge(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "hunger_gauge";
        }

        @Override
        public String claim() {
            return "The last slot of the companion's pack shows its food level as an item count that cannot be taken,"
                    + " turns to rotten flesh under the Hunger effect, and its owner is told once when it gets too"
                    + " hungry to sprint";
        }

        @Override
        Outcome step(Arena arena, int tick) {
            if (tick == 1) {
                joinsWith(arena, 0, ItemStack.EMPTY);
                opens();
                if (!answers.staged()) {
                    return finish(arena.level);
                }
            }
            session.tick();
            if (tick == 3) {
                record("full", gauge(), "20 cooked_chicken, Food 20 of 20, Saturation 5.0");
                hunger().set(6, 0.0F);
            } else if (tick == 6) {
                record("at 6", gauge(), "6 cooked_chicken, Food 6 of 20, Saturation 0.0, too hungry to sprint");
                body().mannequin().addEffect(new MobEffectInstance(MobEffects.HUNGER, 200, 0));
            } else if (tick == 9) {
                record("with the Hunger effect", gauge(),
                        "6 rotten_flesh, Food 6 of 20, Saturation 0.0, too hungry to sprint, Hunger effect");
                player.clicks(SLOT, ContainerInput.QUICK_MOVE);
                player.clicks(SLOT, ContainerInput.PICKUP);
                record("on the cursor after clicks on it", PackChecks.named(player.containerMenu.getCarried()),
                        "nothing");
                record("taken by the player", "" + player.count(Items.ROTTEN_FLESH), "0");
                record("its owner was told",
                        owner.told().stream().filter(line -> line.contains("hungry")).toList().toString(),
                        "[Ranger is too hungry to sprint. They eat food from their pack by themselves.]");
                return finish(arena.level);
            }
            return null;
        }

        private String gauge() {
            ItemStack shown = player.containerMenu.getSlot(SLOT).getItem();
            return fmt("%s, %s, %s", PackChecks.named(shown), shown.getHoverName().getString(),
                    shown.get(DataComponents.LORE).lines().getFirst().getString());
        }
    }

    private static final class OverARestart extends Hungry {
        private static final int LEAVES_AT = 10;

        OverARestart(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "hunger_kept_over_a_restart";
        }

        @Override
        public String claim() {
            return "An owner leaves in the middle of their hurt companion's meal: read back from the file, the"
                    + " companion is as hungry and as hurt as it was and has the piece, once. A condition this game"
                    + " cannot read loses nothing of the pack, and is written again as it was";
        }

        @Override
        Outcome step(Arena arena, int tick) {
            if (tick == 1) {
                joinsWith(arena, 0, new ItemStack(Items.BREAD, 8));
                hunger().set(12, 3.0F);
            }
            session.tick();
            if (tick < LEAVES_AT) {
                return null;
            }
            body().setHealth(7.0);
            record("bread beside the pack in a save in the middle of the meal",
                    "" + besideIn(player.saved()), "1");
            session.left(id);
            CompoundTag file = player.saved();
            isBackFrom(arena, file);
            recordFood("back from the file", "food 12, saturation 3.0, health 7.0");
            recordPack("in the pack", 0, "8 bread");
            record("beside it", "" + player.pack().condition().now().beside().size(), "0");
            session.left(id);

            StringTag unreadable = StringTag.valueOf("no condition");
            PackChecks.packIn(file).put("condition", unreadable);
            isBackFrom(arena, file);
            recordFood("back from an unreadable condition", "food 20, saturation 5.0, health 20.0");
            recordPack("in the pack then", 0, "8 bread");
            record("written again", yesNo(PackChecks.packIn(player.saved()).getListOrEmpty("unread_conditions")
                    .contains(unreadable)), "yes");
            return finish(arena.level);
        }

        private static int besideIn(CompoundTag file) {
            return conditionIn(file).getListOrEmpty("beside").size();
        }
    }

    /** Paper's rule for the last write of a login: {@code DemoCompanion.settlesForTheRecord} there. */
    private static final class AtALeaveWithAFullPack extends Hungry {
        private static final String MEAL_LINE = "Ranger's pack is full: what was left of their meal ";
        private static final String IN_THE_INVENTORY = "is in your inventory.";
        private static final String ON_THE_GROUND = "is on the ground beside you.";

        AtALeaveWithAFullPack(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "hunger_meal_at_a_leave_with_a_full_pack";
        }

        @Override
        public String claim() {
            return "An owner leaves in the middle of a meal with no room in the pack: the piece is in their inventory,"
                    + " also before a second login; with no room there, or for a dead owner, on the ground at their"
                    + " feet; and beside the pack if nobody takes it. It is there once, and they are told where";
        }

        @Override
        Outcome step(Arena arena, int tick) {
            player = new PackChecks.PackPlayer(arena.level, id);
            player.setPos(arena.x(0), FEET, arena.z(0));
            OwnersHands<ItemStack> theirs = new PlayersHands(player);
            leaves(arena, "a leave", theirs, () -> session.left(id), "1, 0, 0", IN_THE_INVENTORY);
            player.getInventory().clearContent();
            leaves(arena, "a second login", theirs, () -> {
                packs.ownerLeaves(id);
                session.leftForSecondLogin(id);
            }, "1, 0, 0", IN_THE_INVENTORY);
            player.getInventory().clearContent();
            session.left(id);
            fill(player.getInventory(), 36);
            leaves(arena, "no room with them", theirs, () -> session.left(id), "0, 1, 0", ON_THE_GROUND);
            player.getInventory().clearContent();
            player.setHealth(0.0F);
            leaves(arena, "dead", theirs, () -> session.left(id), "0, 1, 0", ON_THE_GROUND);
            leaves(arena, "nobody takes it", (piece, refused) -> {
                throw new IllegalStateException("the check's owner takes nothing");
            }, () -> session.left(id), "0, 0, 1", "could not be put anywhere: they keep it.");
            return finish(arena.level);
        }

        private void leaves(Arena arena, String how, OwnersHands<ItemStack> hands, Runnable leave, String places,
                String told) {
            session = session(arena.level.getServer());
            player.pack().clearContent();
            player.pack().setItem(0, new ItemStack(Items.BREAD));
            joins(arena, 0);
            owner.hasHands(hands);
            hunger().set(12, 0.0F);
            session.tick();
            record(how + ", in its hand", worn(EquipmentSlot.MAINHAND), "1 bread");
            fill(player.pack(), PackRules.STORAGE_SLOTS);
            leave.run();
            record(how + ", bread in the inventory, on the ground, beside the pack", fmt("%d, %d, %d",
                    player.getInventory().countItem(Items.BREAD), breadPickedOffTheGround(arena),
                    player.pack().condition().now().beside().size()), places);
            record(how + ", told", owner.told().stream().filter(line -> line.contains("meal")).toList().toString(),
                    "[" + MEAL_LINE + told + "]");
        }

        private static void fill(Container container, int slots) {
            for (int slot = 0; slot < slots; slot++) {
                container.setItem(slot, new ItemStack(Items.GRAVEL, 64));
            }
        }

        private int breadPickedOffTheGround(Arena arena) {
            List<ItemEntity> lying = arena.level.getEntitiesOfClass(ItemEntity.class,
                    player.getBoundingBox().inflate(2.0), item -> item.getItem().is(Items.BREAD));
            lying.forEach(ItemEntity::discard);
            return lying.stream().mapToInt(item -> item.getItem().getCount()).sum();
        }
    }

    private static final class AConditionNotWritten extends Hungry {
        AConditionNotWritten(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "hunger_never_keeps_the_pack_from_its_file";
        }

        @Override
        public String claim() {
            return "A stored saturation of 1e300 is read as a finite one, and the pack is in the file again at the next"
                    + " save. With a piece beside the pack that the game cannot write, the pack, the hunger and the"
                    + " other piece are in the file all the same";
        }

        @Override
        Outcome step(Arena arena, int tick) {
            // Not the 8 of a new companion, which a pack that is not in the file might bring.
            joinsWith(arena, 0, new ItemStack(Items.BREAD, 5));
            hunger().set(12, 3.0F);
            CompoundTag file = player.saved();
            session.left(id);
            conditionIn(file).putDouble("saturation", 1.0e300);
            isBackFrom(arena, file);
            record("saturation is finite", yesNo(Float.isFinite(hunger().saturation())), "yes");
            savedAndBack(arena);
            recordPack("in the pack after the next save", 0, "5 bread");
            record("food after the next save", "" + hunger().foodLevel(), "12");

            session.left(id);
            player.pack().condition().staysAs(new KeptCondition<>(List.of(new ItemStack(Items.BREAD, 100),
                    new ItemStack(Items.APPLE)), 12, 3.0, OptionalDouble.empty()));
            CompoundTag withoutOne = player.saved();
            isBackFrom(arena, withoutOne);
            recordPack("in the pack after a piece of 100 that cannot be written", 0, "5 bread");
            recordBeside("then", "[1 apple]");
            recordFood("then", "food 12, saturation 3.0, health 20.0");
            return finish(arena.level);
        }

        private void savedAndBack(Arena arena) {
            CompoundTag file = player.saved();
            session.left(id);
            isBackFrom(arena, file);
        }
    }

    private static final class AWrongNumber extends Hungry {
        private static final String SET_ASIDE = "the stored hunger and health of owner ";

        AWrongNumber(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "hunger_piece_kept_with_a_wrong_number";
        }

        @Override
        public String claim() {
            return "Stored in the middle of a meal, a food level of 21 is read as 20 and nothing else changes. One that"
                    + " is no number has the condition set aside, with one line in the log, and the companion is fed;"
                    + " the meal's piece is kept both times, and is there once";
        }

        @Override
        Outcome step(Arena arena, int tick) {
            joinsWith(arena, 0, new ItemStack(Items.BREAD, 8));
            hunger().set(12, 3.0F);
            session.tick();
            body().setHealth(7.0);
            CompoundTag file = player.saved();
            session.left(id);

            conditionIn(file).putInt("food", 21);
            isBackFrom(arena, file);
            recordFood("back with a food level of 21", "food 20, saturation 3.0, health 7.0");
            recordBeside("with a food level of 21", "[1 bread]");
            recordLogLines("with a food level of 21", 0);
            session.left(id);

            conditionIn(file).putString("food", "plenty");
            isBackFrom(arena, file);
            recordFood("back with one that is no number", "food 20, saturation 5.0, health 20.0");
            recordBeside("with one that is no number", "[1 bread]");
            recordLogLines("with one that is no number", 1);
            CompoundTag again = player.saved();
            session.left(id);
            CompoundTag setAside = PackChecks.packIn(again).getListOrEmpty("unread_conditions").getCompoundOrEmpty(0);
            record("set aside in the file", fmt("food %s, the piece too: %s", setAside.getStringOr("food", "none"),
                    yesNo(setAside.contains("beside"))), "food plenty, the piece too: no");
            isBackFrom(arena, again);
            recordBeside("after one more save", "[1 bread]");
            recordLogLines("after one more save", 0);
            return finish(arena.level);
        }

        private void recordLogLines(String when, int expected) {
            record("log lines " + when, "" + linesOfTwoTicks().stream().filter(line -> line.startsWith(SET_ASIDE))
                    .count(), "" + expected);
        }
    }

    /** Paper's rule: {@code PackScreens.onPackClose} there has the companion dressed anew, which ends a meal. */
    private static final class AsThePackCloses extends Hungry {
        AsThePackCloses(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "hunger_meal_ends_as_the_pack_closes";
        }

        @Override
        public String claim() {
            return "With its owner looking into its pack a companion goes on eating; as they close the screen, without"
                    + " a click, the meal ends, and the next one begins with the same piece";
        }

        @Override
        Outcome step(Arena arena, int tick) {
            joinsWith(arena, 0, new ItemStack(Items.BREAD, 8));
            opens();
            if (!answers.staged()) {
                return finish(arena.level);
            }
            hunger().set(12, 0.0F);
            session.tick();
            session.tick();
            recordMeals("with the screen open", "1 begun, 0 stopped");
            player.doCloseContainer();
            session.tick();
            session.tick();
            recordMeals("after it closed", "2 begun, 1 stopped");
            recordPack("in the pack", 0, "7 bread");
            return finish(arena.level);
        }

        private void recordMeals(String when, String expected) {
            record("meals " + when, fmt("%d begun, %d stopped", said("eating bread"), said("stopped eating")),
                    expected);
        }
    }
}
