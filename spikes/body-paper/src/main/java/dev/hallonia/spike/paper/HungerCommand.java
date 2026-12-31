package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.FoodWords;
import dev.hallonia.spike.core.Hunger;
import dev.hallonia.spike.core.HungerRules;
import dev.hallonia.spike.core.Presence;
import dev.hallonia.spike.core.loop.TypedOrder;
import dev.hallonia.spike.paper.companion.HungerUpkeep;
import dev.hallonia.spike.paper.items.Items;
import io.papermc.paper.datacomponent.DataComponentTypes;
import java.util.List;
import java.util.Optional;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * {@code /companion hunger}: reads the companion's hunger, which a mannequin has no bar to show, and for
 * testing sets it or puts food in its pack.
 *
 * <ul>
 * <li>{@code /companion hunger}: food level, saturation, exhaustion, health, and what hunger is doing to health.
 * <li>{@code /companion hunger <food 0-20> [saturation]}: sets them. Saturation is 0 when left out, so the
 *     food level starts to drop with the next effort.
 * <li>{@code /companion hunger give <food item> [count]}: puts food in its pack.
 * </ul>
 */
final class HungerCommand implements Subcommand {
    private static final String GIVE = "give";
    private static final String FORMS = "/companion hunger | hunger <food 0-20> [saturation] | hunger give <food item> [count]";

    @Override
    public String usage() {
        return "hunger [<food 0-20> [saturation] | give <food item> [count]]";
    }

    @Override
    public List<String> options() {
        return List.of(GIVE, "0", "6", "17", "20");
    }

    @Override
    public Optional<TypedOrder> run(Player player, DemoCompanion companion, List<String> words) {
        player.sendMessage(Component.text(answer(companion, words)));
        return Optional.empty();
    }

    /** Does what the words ask and returns the line for the player. Kept apart from the player so a check can call it. */
    String answer(DemoCompanion companion, List<String> words) {
        try {
            if (!words.isEmpty() && words.getFirst().equalsIgnoreCase(GIVE)) {
                return give(companion, words.subList(1, words.size()));
            }
            if (!words.isEmpty()) {
                set(companion.hunger(), words);
            }
            return reading(companion);
        } catch (NumberFormatException notANumber) {
            return "That is not a number. " + FORMS;
        } catch (IllegalArgumentException refused) {
            return refused.getMessage() + " " + FORMS;
        }
    }

    private static String reading(DemoCompanion companion) {
        Mannequin body = companion.body();
        // With no body (gone with its chunk, or not yet put anywhere) there is nothing to read: the same answer as dead.
        return companion.presence() == Presence.DEAD || body == null
                ? awayLine(companion.name())
                : companion.name() + ": " + HungerUpkeep.describe(companion.hunger(), body) + ".";
    }

    /** "Ranger is away until they return.": the answer while they are dead, in place of a reading. */
    static String awayLine(String name) {
        return name + " is away until they return.";
    }

    private static void set(Hunger hunger, List<String> words) {
        int foodLevel = Integer.parseInt(words.getFirst());
        float saturation = words.size() > 1 ? Float.parseFloat(words.get(1)) : 0.0F;
        // Float.parseFloat accepts "NaN" and "Infinity", and neither is below 0.
        if (foodLevel < 0 || foodLevel > HungerRules.MAX_FOOD || !Float.isFinite(saturation) || saturation < 0.0F) {
            throw new IllegalArgumentException("Food is 0 to " + HungerRules.MAX_FOOD + " and saturation is 0 or more.");
        }
        hunger.set(foodLevel, saturation);
    }

    private static String give(DemoCompanion companion, List<String> words) {
        Material material = words.isEmpty() ? null : Material.matchMaterial(words.getFirst());
        int count = words.size() > 1 ? Integer.parseInt(words.get(1)) : 1;
        if (material == null || !material.isItem() || !new ItemStack(material).hasData(DataComponentTypes.FOOD) || count < 1) {
            throw new IllegalArgumentException("That is not a food item, or not a count of 1 or more.");
        }
        ItemStack food = new ItemStack(material, count);
        // Asked as the pack's own add is (section 10.4): new food comes in only if the record can hold it. Not told by
        // the door: the answer is the line the owner reads.
        String why = companion.pack().refusalForShiftIn(food);
        if (why != null) {
            return why;
        }
        if (companion.pack().moves().inDoubt()) {
            return companion.itemsInDoubtLine();
        }
        int given = count - companion.pack().takeIn(food).stream()
                .mapToInt(ItemStack::getAmount).sum();
        return gaveLine(companion.name(), given, Items.id(material));
    }

    /** "Ranger has 2 more golden apples in their pack.": how many went in, and the food in words. */
    static String gaveLine(String name, int given, String food) {
        return name + " has " + given + " more " + FoodWords.of(given, food) + " in their pack.";
    }
}
