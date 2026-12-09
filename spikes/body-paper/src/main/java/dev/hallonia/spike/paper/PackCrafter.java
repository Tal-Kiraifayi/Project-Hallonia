package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.CraftPlan;
import dev.hallonia.spike.core.Formula;
import dev.hallonia.spike.core.Stock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.inventory.ItemCraftResult;
import org.bukkit.inventory.ItemStack;

/**
 * Carries out a craft plan on a pack. The plan says which items go into which recipe; the game itself
 * assembles each item from a crafting grid laid out to the recipe's shape, so the result, and anything a
 * recipe gives back (an empty bucket), are the game's and not this code's. The pack then loses the
 * ingredients and gains what the game returned.
 *
 * @platform.paper craft-assemble: Bukkit.craftItemResult(nine-slot grid, world) finds the recipe, assembles
 *     the result and returns what is left in the grid. No player or open screen is needed. Tested.
 * @platform.neoforge craft-assemble: RecipeManager.getRecipeFor(RecipeType.CRAFTING, CraftingInput, level),
 *     then the recipe's assemble and getRemainingItems. Not built.
 */
final class PackCrafter {
    private static final int GRID_WIDTH = 3;

    private PackCrafter() {
    }

    /**
     * Tries the plan on a copy of the pack and, if everything fits, carries it out on the pack itself.
     * Returns null when it is done, or the reason nothing was changed.
     */
    static String craft(CraftPlan plan, PackStore store, World world) {
        if (plan.isRefused()) {
            return plan.refusal();
        }
        String refusal = carryOut(plan, store.copy(), world);
        return refusal != null ? refusal : carryOut(plan, store, world);
    }

    /** The reason the plan cannot be carried out as the pack stands, or null if it can. Changes nothing. */
    static String refusalFor(CraftPlan plan, PackStore store, World world) {
        return plan.isRefused() ? plan.refusal() : carryOut(plan, store.copy(), world);
    }

    private static String carryOut(CraftPlan plan, PackStore store, World world) {
        for (CraftPlan.Step step : plan.steps()) {
            Map<Set<String>, Stock> toUse = new LinkedHashMap<>();
            step.picked().forEach((kind, picked) -> toUse.put(kind, picked.copy()));
            for (int craft = 0; craft < step.crafts(); craft++) {
                String refusal = craftOnce(step.formula(), toUse, store, world);
                if (refusal != null) {
                    return refusal;
                }
            }
        }
        return null;
    }

    private static String craftOnce(Formula formula, Map<Set<String>, Stock> toUse, PackStore store, World world) {
        ItemStack[] grid = layOut(formula, toUse);
        ItemCraftResult crafted = Bukkit.craftItemResult(grid, world);
        if (crafted.getResult().isEmpty()) {
            return "the game does not make " + formula.makes() + " from that";
        }
        for (ItemStack ingredient : grid) {
            if (ingredient != null && store.take(ingredient.getType(), 1) == 0) {
                return "their pack no longer holds " + Items.id(ingredient.getType());
            }
        }
        for (ItemStack gained : gainedFrom(crafted)) {
            int noRoomFor = store.add(gained);
            if (noRoomFor > 0) {
                return "their pack has no room for " + noRoomFor + " " + Items.id(gained.getType());
            }
        }
        return null;
    }

    /** One item in each filled cell of the recipe, in the top left of a crafting table's grid. */
    private static ItemStack[] layOut(Formula formula, Map<Set<String>, Stock> toUse) {
        ItemStack[] grid = new ItemStack[GRID_WIDTH * GRID_WIDTH];
        for (int cell = 0; cell < formula.cells().size(); cell++) {
            Set<String> kind = formula.cells().get(cell);
            if (kind.isEmpty()) {
                continue;
            }
            Stock pool = toUse.get(kind);
            String id = pool.ids().iterator().next();
            pool.take(id, 1);
            int row = cell / formula.width();
            int column = cell % formula.width();
            grid[row * GRID_WIDTH + column] = new ItemStack(Items.material(id));
        }
        return grid;
    }

    /** The result, and whatever the recipe left behind in the grid or beside it. */
    private static List<ItemStack> gainedFrom(ItemCraftResult crafted) {
        List<ItemStack> gained = new ArrayList<>();
        gained.add(crafted.getResult());
        for (ItemStack left : crafted.getResultingMatrix()) {
            if (!Items.isNothing(left)) {
                gained.add(left);
            }
        }
        gained.addAll(crafted.getOverflowItems());
        return gained;
    }
}
