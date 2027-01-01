package dev.hallonia.spike.paper;

import dev.hallonia.spike.paper.body.Companions;
import dev.hallonia.spike.paper.body.HuntCompanionGoal;
import dev.hallonia.spike.paper.world.FollowSteering;
import io.papermc.paper.datacomponent.DataComponentTypes;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/** Checks that prove item use by a mannequin: a raised shield against hits and a mob, and eating bread. */
final class ItemUseChecks {
    private ItemUseChecks() {
    }

    static List<Check> all() {
        return List.of(
                new ShieldBlocks(false),
                new ShieldBlocks(true),
                new ShieldAgainstZombie(),
                new EatBread());
    }

    /**
     * A raised shield, through the same item-use call a player's client triggers. With the plugin's shield
     * rule it must block; without it, the check records what Paper alone does for a mannequin.
     */
    private static final class ShieldBlocks implements Check {
        private static final double HIT = 6.0;
        private static final int HIT_AT_TICK = 12;
        private final boolean withRule;
        private Mannequin facing;
        private Mannequin turnedAway;
        private Mannequin lowered;
        private Mannequin attacker;

        ShieldBlocks(boolean withRule) {
            this.withRule = withRule;
        }

        @Override
        public String id() {
            return withRule ? "shield_rule_blocks" : "shield_alone_blocks";
        }

        @Override
        public String claim() {
            return (withRule ? "With the plugin's shield rule, a" : "With no help from the plugin, a")
                    + " mannequin that raises a shield takes nothing from a hit in front of it, and full damage from behind or with the shield down";
        }

        @Override
        public int timeoutTicks() {
            return 30;
        }

        @Override
        public void start(Arena arena) {
            attacker = arena.mannequin(3, 0);
            facing = withShield(arena.mannequin(0, 0));
            turnedAway = withShield(arena.mannequin(6, 0));
            lowered = withShield(arena.mannequin(0, 3));
        }

        private Mannequin withShield(Mannequin mannequin) {
            if (!withRule) {
                // The shield rule only acts on tagged companions.
                Companions.unmark(mannequin);
            }
            mannequin.setRotation(Arena.FACING_PLUS_X, 0.0F);
            mannequin.getEquipment().setItemInOffHand(new ItemStack(Material.SHIELD));
            return mannequin;
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (tick == 1) {
                facing.startUsingItem(EquipmentSlot.OFF_HAND);
                turnedAway.startUsingItem(EquipmentSlot.OFF_HAND);
            }
            if (tick < HIT_AT_TICK) {
                return null;
            }
            boolean raised = facing.isHandRaised();
            double fromFront = hit(facing);
            double fromBehind = hit(turnedAway);
            double shieldDown = hit(lowered);
            int wear = facing.getEquipment().getItemInOffHand().getDataOrDefault(DataComponentTypes.DAMAGE, 0);
            String detail = Checks.fmt("shield up after %d ticks: %b; %.0f damage from the front lost %.1f, from behind %.1f, shield down %.1f; shield wear %d",
                    HIT_AT_TICK - 1, raised, HIT, fromFront, fromBehind, shieldDown, wear);
            return raised && fromFront == 0.0 && fromBehind > 0.0 && shieldDown > 0.0 ? Outcome.pass(detail) : Outcome.fail(detail);
        }

        private double hit(Mannequin target) {
            double before = target.getHealth();
            target.damage(HIT, Checks.attackBy(attacker));
            return before - target.getHealth();
        }
    }

    /** The same shield, with the rule, against a real mob's own attack: held up and turned towards it every tick. */
    private static final class ShieldAgainstZombie implements Check, Listener {
        private Mannequin mannequin;
        private Mob zombie;
        private int blockedHits;

        @Override
        public String id() {
            return "shield_against_zombie";
        }

        @Override
        public String claim() {
            return "With the plugin's shield rule, a zombie's hits do nothing to a mannequin that keeps a raised shield turned towards it";
        }

        @Override
        public int timeoutTicks() {
            return 300;
        }

        @Override
        public void start(Arena arena) {
            mannequin = arena.mannequin(0, 0);
            mannequin.getEquipment().setItemInOffHand(new ItemStack(Material.SHIELD));
            zombie = arena.mob(Zombie.class, 4, 0);
            HuntCompanionGoal.attachTo(zombie);
            Checks.listen(this);
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void onDamage(EntityDamageEvent event) {
            if (event.getEntity().equals(mannequin) && event.getFinalDamage() == 0.0) {
                blockedHits++;
            }
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            float yaw = FollowSteering.yawTowards(mannequin.getLocation(), zombie.getLocation());
            mannequin.setRotation(yaw, 0.0F);
            if (!mannequin.hasActiveItem()) {
                mannequin.startUsingItem(EquipmentSlot.OFF_HAND);
            }
            if (Checks.isHurt(mannequin)) {
                HandlerList.unregisterAll(this);
                return Outcome.fail(Checks.fmt("hurt at tick %d after %d blocked hits, health %.1f", tick, blockedHits, mannequin.getHealth()));
            }
            return null;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            HandlerList.unregisterAll(this);
            String detail = Checks.fmt("%d hits blocked and no health lost in %d ticks", blockedHits, timeoutTicks());
            return blockedHits > 0 ? Outcome.pass(detail) : Outcome.fail(detail + "; the zombie never landed a hit to block");
        }
    }

    /**
     * Eating, through the same item-use call. What the game does for a non-player is the finding.
     *
     * <p>The verdict rests on what the game's rules fix and Paper's wall-clock rule below cannot change: the use
     * time the game gives bread as the meal starts, and that the meal then ends by itself in time, with one piece
     * used up and health unchanged. How many ticks the meal took is in the detail and judged from above only,
     * because on Paper a meal can end sooner when the server falls behind.
     *
     * @platform.paper meal-wall-clock: Paper finishes a food item early once more wall time than
     *     (1 + use ticks) x 50 ms has passed since it was started: LivingEntity#updateUsingItem, "lag compensate
     *     eating", with eatStartTime set to System.nanoTime() in startUsingItem (Paper's
     *     LivingEntity.java.patch at f9a9898, the Paper 26.3 build these checks run on). For bread that is
     *     1650 ms, so on a server that falls behind a meal can last fewer than 32 ticks. Tested: in a staged run,
     *     with the server held at check tick 30 until 1700 ms after the meal began by a temporary edit that was
     *     not committed, the meal ended after 29 ticks and this check passed.
     * @platform.neoforge meal-wall-clock: No wall-clock rule. LivingEntity#updateUsingItem in NeoForge 26.3.0.119's
     *     patched source counts the remaining use time down by one each tick and completes the item at 0 or below;
     *     each tick it first fires the item-use tick event, through which a mod may change the remaining time.
     *     Read from code.
     */
    private static final class EatBread implements Check {
        private static final int PIECES = 2;
        private static final int START_AT_TICK = 2;
        /**
         * The game's use time for bread: Consumables.DEFAULT_FOOD, 1.6 seconds, times 20 in Consumable#consumeTicks,
         * which Item#getUseDuration returns (decompiled 26.3).
         */
        private static final int BREAD_USE_TICKS = 32;
        private Mannequin mannequin;
        private double healthBefore;
        private int useTicksAtStart;

        @Override
        public String id() {
            return "eat_bread";
        }

        @Override
        public String claim() {
            return "A hurt mannequin told to use bread eats it: the game gives the meal its use time of 32 ticks, "
                    + "ends it by itself no later than that, uses up one piece and gives no health";
        }

        @Override
        public int timeoutTicks() {
            return 80;
        }

        @Override
        public void start(Arena arena) {
            mannequin = arena.mannequin(0, 0);
            mannequin.getEquipment().setItemInMainHand(new ItemStack(Material.BREAD, PIECES));
            mannequin.damage(8.0);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (tick < START_AT_TICK) {
                return null;
            }
            if (tick == START_AT_TICK) {
                healthBefore = mannequin.getHealth();
                mannequin.startUsingItem(EquipmentSlot.HAND);
                useTicksAtStart = mannequin.getActiveItemRemainingTime();
                return mannequin.hasActiveItem() ? null : Outcome.fail("startUsingItem did not start a meal");
            }
            return mannequin.hasActiveItem() ? null : judgeEndedMeal(tick - START_AT_TICK);
        }

        private Outcome judgeEndedMeal(int mealTicks) {
            int left = mannequin.getEquipment().getItemInMainHand().getAmount();
            double healthAfter = mannequin.getHealth();
            String detail = Checks.fmt("use time %d ticks at the start, the game's %d for bread; meal ended by itself after %d ticks, "
                            + "%d of %d pieces left, health %.1f before and %.1f after (the game feeds only players)",
                    useTicksAtStart, BREAD_USE_TICKS, mealTicks, left, PIECES, healthBefore, healthAfter);
            // No later than the game's use time: a meal on time counts exactly 32 here, and Paper's wall-clock
            // rule can only shorten a meal, so a count above 32 is a finding, not noise.
            boolean byTheGamesRule = useTicksAtStart == BREAD_USE_TICKS && mealTicks <= BREAD_USE_TICKS
                    && left == PIECES - 1 && healthAfter == healthBefore;
            return byTheGamesRule ? Outcome.pass(detail) : Outcome.fail(detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("still eating after " + timeoutTicks() + " ticks");
        }
    }
}
