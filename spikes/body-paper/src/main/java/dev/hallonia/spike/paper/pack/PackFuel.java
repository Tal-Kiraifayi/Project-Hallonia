package dev.hallonia.spike.paper.pack;

import dev.hallonia.spike.core.FuelRule;
import dev.hallonia.spike.core.Stock;
import dev.hallonia.spike.paper.items.Items;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.bukkit.Material;
import org.bukkit.Tag;

/**
 * Sorts what a pack holds into the kinds of fuel the {@link FuelRule} knows. Anything else that burns
 * (coal, sticks, wooden tools) is no kind at all, so the rule never picks it.
 *
 * @platform.paper fuel-kinds: The game's own item tags through Tag.SAPLINGS, Tag.PLANKS and
 *     Tag.LOGS_THAT_BURN, and Material.isFuel() to leave out the planks and saplings that do not burn. Tested.
 * @platform.neoforge fuel-kinds: ItemTags.SAPLINGS, PLANKS and LOGS_THAT_BURN, and level.fuelValues().isFuel.
 *     Not built.
 */
public final class PackFuel {
    private PackFuel() {
    }

    public static Optional<FuelRule.Fuel> kindOf(Material material) {
        if (material == null || !material.isFuel()) {
            return Optional.empty();
        }
        if (material == Material.CHARCOAL) {
            return Optional.of(FuelRule.Fuel.CHARCOAL);
        }
        if (Tag.SAPLINGS.isTagged(material) || material == Material.LEAF_LITTER) {
            return Optional.of(FuelRule.Fuel.KINDLING);
        }
        if (Tag.PLANKS.isTagged(material)) {
            return Optional.of(FuelRule.Fuel.PLANKS);
        }
        return Tag.LOGS_THAT_BURN.isTagged(material) ? Optional.of(FuelRule.Fuel.LOGS) : Optional.empty();
    }

    public static Set<FuelRule.Fuel> kindsIn(Stock stock) {
        Set<FuelRule.Fuel> kinds = EnumSet.noneOf(FuelRule.Fuel.class);
        stock.ids().forEach(id -> kindOf(Items.material(id)).ifPresent(kinds::add));
        return kinds;
    }

    /** The id of every kind of planks that burns, in alphabetical order. */
    public static List<String> kindsOfPlanks() {
        return Tag.PLANKS.getValues().stream().filter(Material::isFuel).map(Items::id).sorted().toList();
    }

    /** The first item of this kind in the stock, in alphabetical order, or null. */
    public static Material firstOf(Stock stock, FuelRule.Fuel kind) {
        return stock.ids().stream()
                .map(Items::material)
                .filter(material -> kindOf(material).filter(kind::equals).isPresent())
                .findFirst()
                .orElse(null);
    }
}
