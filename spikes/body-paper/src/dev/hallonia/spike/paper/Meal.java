package dev.hallonia.spike.paper;

import java.util.Locale;
import java.util.function.Consumer;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Mannequin;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/**
 * Eating from the pack when hurt. The companion takes one piece in its main hand and uses it, and the game
 * runs the meal as it does for a player: the animation, the sound, and the piece used up. The game feeds
 * only players, so the health is restored here: one health point per point of the food's nutrition.
 *
 * @platform.both eating: The game runs a meal for any living entity and feeds only players, so what eating
 *     gives a companion is Hallonia's rule on both platforms. Tested on Paper.
 * @platform.paper eating: startUsingItem(EquipmentSlot.HAND) starts the meal; hasActiveItem turning false ends it. Tested.
 * @platform.neoforge eating: The game's startUsingItem(InteractionHand.MAIN_HAND) and isUsingItem. Untested.
 */
final class Meal {
    private final CompanionPack pack;
    private final Consumer<String> say;
    private ItemStack food;

    Meal(CompanionPack pack, Consumer<String> say) {
        this.pack = pack;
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

    /** Call when something more urgent than eating comes up. */
    void interrupt(Mannequin body) {
        if (food == null) {
            return;
        }
        body.clearActiveItem();
        say.accept("stopped eating");
        putAway(body);
    }

    private void begin(Mannequin body) {
        ItemStack choice = pack.foodFor(missingHealth(body));
        if (choice == null) {
            return;
        }
        food = choice;
        body.getEquipment().setItemInMainHand(food);
        body.startUsingItem(EquipmentSlot.HAND);
        say.accept("eating " + name(food));
    }

    /** The meal has ended. If the game used the piece up it was eaten; otherwise something cut it short. */
    private void finish(Mannequin body) {
        if (body.getEquipment().getItemInMainHand().isEmpty()) {
            pack.getInventory().removeItem(food);
            double restored = Math.min(CompanionPack.nutrition(food), missingHealth(body));
            body.setHealth(body.getHealth() + restored);
            say.accept(String.format(Locale.ROOT, "ate %s, %.1f health back, %.1f now", name(food), restored, body.getHealth()));
        }
        putAway(body);
    }

    /** Puts back in its hands what the pack says it holds. */
    private void putAway(Mannequin body) {
        food = null;
        pack.dress(body);
    }

    private static double missingHealth(Mannequin body) {
        return body.getAttribute(Attribute.MAX_HEALTH).getValue() - body.getHealth();
    }

    private static String name(ItemStack item) {
        return item.getType().name().toLowerCase(Locale.ROOT);
    }
}
