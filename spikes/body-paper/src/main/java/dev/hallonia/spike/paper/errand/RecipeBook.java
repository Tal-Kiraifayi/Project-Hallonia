package dev.hallonia.spike.paper.errand;

import dev.hallonia.spike.core.CraftPlanner;
import dev.hallonia.spike.core.Formula;
import dev.hallonia.spike.core.Smelting;
import dev.hallonia.spike.paper.items.Items;
import io.papermc.paper.event.server.ServerResourcesReloadedEvent;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.inventory.FurnaceRecipe;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.ShapelessRecipe;

/**
 * The server's own recipes, read once between two reloads and turned into plain data for the planning rules: shaped and
 * shapeless crafting recipes as {@link Formula}s, furnace recipes as {@link Smelting}s. Nothing is added:
 * a companion can make what a player can.
 *
 * <p>Left out: recipes the game works out in code (dyed armour, fireworks, repairs), recipes that ask for
 * an exact item and not a kind of item, and the blast furnace, smoker and campfire.
 *
 * @platform.paper recipe-lookup: Bukkit.recipeIterator() gives every recipe. A ShapedRecipe has getShape and
 *     getChoiceMap, a ShapelessRecipe getChoiceList, a FurnaceRecipe getInputChoice; each choice is a
 *     MaterialChoice listing the items it accepts. Tested.
 * @platform.neoforge recipe-lookup: The server's RecipeManager lists the recipe holders; a ShapedRecipe has
 *     its pattern and a ShapelessRecipe its ingredients, each an Ingredient listing its items. Not built.
 * @platform.paper recipe-reload: ServerResourcesReloadedEvent, called on the main thread as the last step of
 *     MinecraftServer#reloadResources, when the new recipes are in place (read in the 26.3 server's code). It covers
 *     /minecraft:reload and Bukkit#reloadData. Tested with Bukkit#reloadData.
 * @platform.neoforge recipe-reload: No recipe book is built yet, so nothing can go stale. Not built.
 */
public final class RecipeBook {
    /** One for the whole server: whoever holds it has the new recipes after a reload. Main thread only. */
    private static RecipeBook ofServer;

    /** Crafting recipes by the id of what they make. Each list is in the order of the recipes' own names. */
    private Map<String, List<Formula>> crafts;
    private Map<String, Set<String>> smelts;

    private RecipeBook(Iterator<Recipe> recipes) {
        read(recipes);
    }

    /** Puts these recipes in the place of what was read before; if reading them throws, nothing changes. */
    private void read(Iterator<Recipe> recipes) {
        Map<String, Formula> byRecipeName = new TreeMap<>();
        Map<String, List<Formula>> crafted = new TreeMap<>();
        Map<String, Set<String>> smelted = new TreeMap<>();
        while (recipes.hasNext()) {
            Recipe recipe = recipes.next();
            if (recipe instanceof FurnaceRecipe furnace) {
                addSmelting(smelted, furnace);
            } else if (recipe instanceof ShapedRecipe shaped) {
                put(byRecipeName, shaped.getKey().toString(), formulaOf(shaped));
            } else if (recipe instanceof ShapelessRecipe shapeless) {
                put(byRecipeName, shapeless.getKey().toString(), formulaOf(shapeless));
            }
        }
        byRecipeName.values().forEach(formula ->
                crafted.computeIfAbsent(formula.makes(), made -> new ArrayList<>()).add(formula));
        crafts = crafted;
        smelts = smelted;
    }

    /** The recipes of the running server. They are read on first use, and again when its data is reloaded. */
    public static RecipeBook ofServer() {
        if (ofServer == null) {
            ofServer = new RecipeBook(Bukkit.recipeIterator());
        }
        return ofServer;
    }

    /**
     * Reads the recipes again when the server's data has been reloaded (known issue HAL-DEF-17). An errand in hand or
     * waiting holds the same book: a craft plans with it as it is made, so it follows; a smelt that has begun sees at
     * its next tick that its recipe is gone, gives back what is not cooked and ends (issue 333).
     * Registered in every mode.
     */
    public static final class Reloads implements Listener {
        @EventHandler
        public void onReloaded(ServerResourcesReloadedEvent event) {
            if (ofServer != null) {
                ofServer.read(Bukkit.recipeIterator());
            }
        }
    }

    public CraftPlanner planner() {
        return new CraftPlanner(this::formulasFor);
    }

    public List<Formula> formulasFor(String id) {
        return crafts.getOrDefault(id, List.of());
    }

    public Collection<Formula> allFormulas() {
        return crafts.values().stream().flatMap(List::stream).toList();
    }

    Optional<Smelting> smeltingInto(String id) {
        return Optional.ofNullable(smelts.get(id)).map(accepts -> new Smelting(id, accepts));
    }

    public Collection<Smelting> allSmeltings() {
        return smelts.entrySet().stream().map(entry -> new Smelting(entry.getKey(), entry.getValue())).toList();
    }

    private static void addSmelting(Map<String, Set<String>> smelted, FurnaceRecipe recipe) {
        Set<String> accepts = idsOf(recipe.getInputChoice());
        if (accepts != null) {
            smelted.computeIfAbsent(Items.id(recipe.getResult().getType()), made -> new HashSet<>()).addAll(accepts);
        }
    }

    private static void put(Map<String, Formula> byRecipeName, String name, Formula formula) {
        if (formula != null) {
            byRecipeName.put(name, formula);
        }
    }

    private static Formula formulaOf(ShapedRecipe recipe) {
        String[] rows = recipe.getShape();
        int width = 0;
        for (String row : rows) {
            width = Math.max(width, row.length());
        }
        Map<Character, RecipeChoice> choices = recipe.getChoiceMap();
        List<Set<String>> cells = new ArrayList<>();
        for (String row : rows) {
            for (int column = 0; column < width; column++) {
                Set<String> ids = column < row.length() ? idsOf(choices.get(row.charAt(column))) : Set.of();
                if (ids == null) {
                    return null;
                }
                cells.add(ids);
            }
        }
        return formula(recipe.getResult().getType(), recipe.getResult().getAmount(), width, rows.length, cells);
    }

    /** A shapeless recipe of up to four items fits a player's own grid; the cells are filled in any order. */
    private static Formula formulaOf(ShapelessRecipe recipe) {
        List<Set<String>> cells = new ArrayList<>();
        for (RecipeChoice choice : recipe.getChoiceList()) {
            Set<String> ids = idsOf(choice);
            if (ids == null) {
                return null;
            }
            cells.add(ids);
        }
        int side = cells.size() <= 4 ? 2 : 3;
        while (cells.size() < side * side) {
            cells.add(Set.of());
        }
        return formula(recipe.getResult().getType(), recipe.getResult().getAmount(), side, side, cells);
    }

    private static Formula formula(Material makes, int yield, int width, int height, List<Set<String>> cells) {
        boolean hasIngredients = cells.stream().anyMatch(cell -> !cell.isEmpty());
        return hasIngredients ? new Formula(Items.id(makes), yield, width, height, List.copyOf(cells)) : null;
    }

    /** The ids a cell accepts: none for an empty cell, and null for a choice that is not a list of items. */
    private static Set<String> idsOf(RecipeChoice choice) {
        if (choice == null || choice.equals(RecipeChoice.empty())) {
            return Set.of();
        }
        if (!(choice instanceof RecipeChoice.MaterialChoice kinds)) {
            return null;
        }
        Set<String> ids = new HashSet<>();
        kinds.getChoices().forEach(material -> ids.add(Items.id(material)));
        return Set.copyOf(ids);
    }
}
