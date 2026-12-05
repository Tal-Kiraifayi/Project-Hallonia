package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Hunger;
import dev.hallonia.spike.core.HungerAppetite;
import dev.hallonia.spike.core.HungerRules;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.Consumable;
import io.papermc.paper.datacomponent.item.FoodProperties;
import io.papermc.paper.datacomponent.item.UseRemainder;
import io.papermc.paper.datacomponent.item.consumable.ConsumeEffect;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Mannequin;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/**
 * Eating from the pack. The companion takes one piece out of the pack into its main hand and uses it, and
 * the game runs the meal as it does for a player: the animation, the sound, the piece used up, and the
 * food's own status effects. The piece is in the hand or in the pack and never in both: a meal that is cut
 * short puts it back. The game feeds only players, so the food level and saturation the item gives go to the
 * companion's {@link Hunger} here. When it chooses to eat is in {@link HungerAppetite}. Eating gives no
 * health by itself: healing comes from being well fed.
 *
 * @platform.both eating: The game runs a meal for any living entity and feeds only players, so the food
 *     level and saturation a meal gives a companion are Hallonia's to add on both platforms. Tested on Paper.
 * @platform.paper eating: startUsingItem(EquipmentSlot.HAND) starts the meal; hasActiveItem turning false ends it. Tested.
 * @platform.neoforge eating: The game's startUsingItem(InteractionHand.MAIN_HAND) and isUsingItem. Untested.
 * @platform.both food-effects: The game applies a food's own effects (a golden apple's Regeneration and
 *     Absorption, rotten flesh's Hunger with its 80% chance) to any living entity at the end of the meal, so
 *     the adapter adds none. Tested on Paper.
 * @platform.both food-remainder: The game leaves what a food turns into (a stew's bowl) in the hand that
 *     ate it. The adapter moves it to the pack. Tested on Paper.
 * @platform.paper food-remainder: item.getData(DataComponentTypes.USE_REMAINDER).transformInto(). Tested.
 * @platform.neoforge food-remainder: stack.get(DataComponents.USE_REMAINDER).convertInto(). Not built.
 */
final class Meal {
    private final CompanionPack pack;
    private final Hunger hunger;
    private final Consumer<String> say;
    private ItemStack food;

    Meal(CompanionPack pack, Hunger hunger, Consumer<String> say) {
        this.pack = pack;
        this.hunger = hunger;
        this.say = say;
    }

    /** Call every tick the companion is free to eat. */
    void tick(Mannequin body) {
        if (food == null) {
            begin(body);
        } else if (!body.hasActiveItem()) {
            finish(body);
        }
    }

    boolean isEating() {
        return food != null;
    }

    /**
     * Call when something more urgent than eating comes up. A meal the game has already finished counts as
     * eaten: its effects are on the body by then, so the piece is used up and the food is added.
     */
    void interrupt(Mannequin body) {
        if (food == null) {
            return;
        }
        if (!body.hasActiveItem()) {
            // The game has ended the meal already. Whether it was eaten is read off the hand, dead or alive.
            finish(body);
            return;
        }
        body.clearActiveItem();
        say.accept("stopped eating");
        keep(food, body);
        putAway(body);
    }

    /** Medicine comes before food: a companion in trouble takes the golden apple, not the bread in front of it. */
    private void begin(Mannequin body) {
        ItemStack choice = pack.firstFood(item -> isMedicine(item) && wantsMedicine(body, item));
        if (choice == null) {
            choice = pack.firstFood(item -> !isMedicine(item) && wantsFood(body, item));
        }
        if (choice == null || !pack.getInventory().removeItem(choice.clone()).isEmpty()) {
            return;
        }
        food = choice;
        body.getEquipment().setItemInMainHand(food);
        body.startUsingItem(EquipmentSlot.HAND);
        say.accept("eating " + name(food));
    }

    /** A food a player may eat on a full food level, and that gives status effects: a golden apple. */
    private static boolean isMedicine(ItemStack item) {
        return item.getData(DataComponentTypes.FOOD).canAlwaysEat() && !effectsOf(item).isEmpty();
    }

    private static boolean wantsMedicine(Mannequin body, ItemStack item) {
        boolean stillRunning = effectsOf(item).stream().allMatch(body::hasPotionEffect);
        return HungerAppetite.wantsMedicine((float) body.getHealth(), maxHealth(body), stillRunning);
    }

    private boolean wantsFood(Mannequin body, ItemStack item) {
        int nutrition = item.getData(DataComponentTypes.FOOD).nutrition();
        return HungerAppetite.wantsFood(hunger.foodLevel(), nutrition, body.getHealth() < maxHealth(body));
    }

    private static float maxHealth(Mannequin body) {
        return (float) body.getAttribute(Attribute.MAX_HEALTH).getValue();
    }

    /** The meal has ended. If the game used the piece up it was eaten; otherwise something cut it short. */
    private void finish(Mannequin body) {
        ItemStack inHand = body.getEquipment().getItemInMainHand();
        ItemStack remainder = remainderOf(food);
        if (inHand.isEmpty() || inHand.isSimilar(remainder)) {
            keep(remainder, body);
            FoodProperties eaten = food.getData(DataComponentTypes.FOOD);
            hunger.eat(eaten.nutrition(), eaten.saturation());
            say.accept(String.format(Locale.ROOT, "ate %s: food %d of %d, saturation %.1f%s", name(food),
                    hunger.foodLevel(), HungerRules.MAX_FOOD, hunger.saturation(), effectsNowOn(body, food)));
        } else {
            say.accept("stopped eating");
            keep(food, body);
        }
        putAway(body);
    }

    /** Puts back in its hands what the pack says it holds. */
    private void putAway(Mannequin body) {
        food = null;
        pack.dress(body);
    }

    /**
     * A bowl or bottle, or a piece it did not eat after all, goes into the pack; with no room there it is
     * dropped at the companion's feet.
     */
    private void keep(ItemStack remainder, Mannequin body) {
        if (remainder == null) {
            return;
        }
        pack.getInventory().addItem(remainder.clone()).values()
                .forEach(dropped -> body.getWorld().dropItem(body.getLocation(), dropped));
    }

    private static ItemStack remainderOf(ItemStack item) {
        UseRemainder remainder = item.getData(DataComponentTypes.USE_REMAINDER);
        return remainder == null ? null : remainder.transformInto();
    }

    /** The status effects a food gives when eaten, whatever their chance. */
    private static List<PotionEffectType> effectsOf(ItemStack item) {
        Consumable consumable = item.getData(DataComponentTypes.CONSUMABLE);
        if (consumable == null) {
            return List.of();
        }
        return consumable.consumeEffects().stream()
                .filter(ConsumeEffect.ApplyStatusEffects.class::isInstance)
                .flatMap(effect -> ((ConsumeEffect.ApplyStatusEffects) effect).effects().stream())
                .map(PotionEffect::getType)
                .toList();
    }

    /** For the log: which of the food's effects the game has put on the body. */
    private static String effectsNowOn(Mannequin body, ItemStack eaten) {
        List<String> names = effectsOf(eaten).stream()
                .filter(body::hasPotionEffect)
                .map(type -> type.getKey().getKey())
                .toList();
        return names.isEmpty() ? "" : "; it now has " + String.join(" and ", names);
    }

    private static String name(ItemStack item) {
        return item.getType().name().toLowerCase(Locale.ROOT);
    }
}
