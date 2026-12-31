package dev.hallonia.spike.paper.errand;

import dev.hallonia.spike.core.CraftPlan;
import dev.hallonia.spike.core.Formula;
import dev.hallonia.spike.core.ItemLine;
import dev.hallonia.spike.core.PutBack;
import dev.hallonia.spike.core.Stock;
import dev.hallonia.spike.paper.items.Items;
import dev.hallonia.spike.paper.pack.PackStore;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
public final class PackCrafter {
    private static final int GRID_WIDTH = 3;

    /** Why nothing was crafted: the crafting errand's ending, and the reason in the words the owner is told. */
    public record Refusal(CraftErrand.Ending ending, String reason, ItemLine reasonForPlayer) {
    }

    private PackCrafter() {
    }

    /**
     * Tries the plan on a copy of the pack and, if everything fits, carries it out on the pack itself.
     * Returns empty when it is done, or why nothing was changed. If it throws, the pack is as it was.
     */
    public static Optional<Refusal> craft(CraftPlan plan, PackStore store, World world) {
        if (plan.isRefused()) {
            return Optional.of(planRefused(plan));
        }
        Optional<Refusal> refusal = carryOut(plan, store.copy(), world);
        if (refusal.isPresent()) {
            return refusal;
        }
        List<Refusal> refused = new ArrayList<>();
        store.move("what a craft takes and makes", () -> carryOut(plan, store, world).ifPresent(refused::add),
                new PutBack(List.of()));
        return refused.stream().findFirst();
    }

    /** Why the plan cannot be carried out as the pack stands, or empty if it can. Changes nothing. */
    static Optional<Refusal> refusalFor(CraftPlan plan, PackStore store, World world) {
        return plan.isRefused() ? Optional.of(planRefused(plan)) : carryOut(plan, store.copy(), world);
    }

    /** The planner's refusal: no crafting recipe makes it, or the pack lacks an ingredient ({@code CraftPlanner}). */
    private static Refusal planRefused(CraftPlan plan) {
        return new Refusal(CraftErrand.Ending.CANNOT_PLAN, plan.refusal(), plan.refusalForPlayer());
    }

    private static Optional<Refusal> carryOut(CraftPlan plan, PackStore store, World world) {
        for (CraftPlan.Step step : plan.steps()) {
            Map<Set<String>, Stock> toUse = new LinkedHashMap<>();
            step.picked().forEach((kind, picked) -> toUse.put(kind, picked.copy()));
            for (int craft = 0; craft < step.crafts(); craft++) {
                Optional<Refusal> refusal = craftOnce(step.formula(), toUse, store, world);
                if (refusal.isPresent()) {
                    return refusal;
                }
            }
        }
        return Optional.empty();
    }

    private static Optional<Refusal> craftOnce(Formula formula, Map<Set<String>, Stock> toUse, PackStore store, World world) {
        ItemStack[] grid = layOut(formula, toUse);
        ItemCraftResult crafted = Bukkit.craftItemResult(grid, world);
        if (crafted.getResult().isEmpty()) {
            return Optional.of(new Refusal(CraftErrand.Ending.GAME_MAKES_NOTHING,
                    "the game does not make " + formula.makes() + " from that",
                    ItemLine.of("the game does not make ").item(formula.makes()).then(" from that")));
        }
        for (ItemStack ingredient : grid) {
            if (ingredient != null && store.take(ingredient.getType(), 1) == 0) {
                return Optional.of(new Refusal(CraftErrand.Ending.INGREDIENT_GONE,
                        "their pack no longer holds " + Items.id(ingredient.getType()),
                        ItemLine.of("their pack no longer holds ").item(Items.id(ingredient.getType()))));
            }
        }
        for (ItemStack gained : gainedFrom(crafted)) {
            int noRoomFor = store.add(gained);
            if (noRoomFor > 0) {
                return Optional.of(new Refusal(CraftErrand.Ending.NO_ROOM,
                        "their pack has no room for " + noRoomFor + " " + Items.id(gained.getType()),
                        ItemLine.of("their pack has no room for ").count(noRoomFor, Items.id(gained.getType()))));
            }
        }
        return Optional.empty();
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
