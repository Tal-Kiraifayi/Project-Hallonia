package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.CraftPlan;
import dev.hallonia.spike.core.Formula;
import dev.hallonia.spike.core.Stock;
import dev.hallonia.spike.paper.errand.RecipeBook;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.bukkit.Material;
import org.bukkit.inventory.ShapelessRecipe;

/**
 * Issue #333, a data pack that CHANGES a recipe. The pack first has one shapeless recipe, dirt to 1 barrier; the
 * reload that follows rewrites the file to cobblestone and sand to 3 barriers (key and file name stay). Expected, from
 * those two files and from the planner's rule (docs/architecture.md, crafting: the recipe is worked from the pack's
 * stock, {@code ceil(count / yield)} crafts, each kind of cell taken from the stock):
 * <ul>
 * <li>the book gives exactly one formula for barrier, with yield 3 and the kinds {cobblestone, sand}, one each;</li>
 * <li>the book's whole list, which the request screen offers from, has that one and none that asks for dirt;</li>
 * <li>a plan for 3 barriers from a stock of 3 dirt, 1 cobblestone and 1 sand is one craft of the new recipe that uses
 *     the cobblestone and the sand and no dirt. With the old recipe it would be three crafts that use the 3 dirt.</li>
 * </ul>
 * The fault it catches is a {@link RecipeBook} that kept its old instance (or its old list) over the second reload:
 * it still gives dirt to 1 barrier, three crafts, and the request screen still offers the old price.
 *
 * @platform.paper data-reload: the second Bukkit#reloadData sees the rewritten recipe file in the pack folder.
 *     Tested, run 182 (2027-01-01).
 * @platform.neoforge data-reload: MinecraftServer#reloadResources. Not built.
 */
final class RecipeReloadChangedCheck extends RecipeReloadTwice {
    private static final String NAMESPACE = "hallonia_reload_changed";
    private static final String KEY = NAMESPACE + ":barrier";
    private static final String FILE = "barrier.json";
    private static final String MADE = "barrier";

    RecipeReloadChangedCheck() {
        super(NAMESPACE, 1200 + 2400);
    }

    static List<Check> all() {
        return List.of(new RecipeReloadChangedCheck());
    }

    @Override
    public String id() {
        return "recipe_reload_changed_recipe_replaces_the_old";
    }

    @Override
    public String claim() {
        return "After the server's data is reloaded with a recipe changed to other ingredients and another yield, the"
                + " recipe book, also the one held since before, plans and offers the new recipe and not the old";
    }

    @Override
    Map<String, String> before() {
        return Map.of(FILE, shapeless(MADE, 1, "dirt"));
    }

    @Override
    Map<String, String> after() {
        return Map.of(FILE, shapeless(MADE, 3, "cobblestone", "sand"));
    }

    @Override
    boolean beforeIsLive() {
        ShapelessRecipe recipe = live(KEY);
        return recipe != null && recipe.getResult().getType() == Material.BARRIER
                && recipe.getResult().getAmount() == 1 && recipe.getChoiceList().size() == 1;
    }

    @Override
    boolean afterIsLive() {
        ShapelessRecipe recipe = live(KEY);
        return recipe != null && recipe.getResult().getType() == Material.BARRIER
                && recipe.getResult().getAmount() == 3 && recipe.getChoiceList().size() == 2;
    }

    @Override
    String seen(RecipeBook book) {
        return describe(book.formulasFor(MADE));
    }

    /** The old recipe, dirt to 1 barrier, planned and offered: one formula, yield 1, one craft per barrier. */
    @Override
    Outcome beforeState(RecipeBook book) {
        List<Formula> formulas = book.formulasFor(MADE);
        Stock stock = new Stock();
        stock.add("dirt", 3);
        CraftPlan plan = book.planner().plan(MADE, 1, stock);
        boolean one = formulas.size() == 1 && formulas.get(0).yield() == 1
                && formulas.get(0).cellsByKind().equals(Map.of(Set.of("dirt"), 1));
        long offered = book.allFormulas().stream().filter(formula -> formula.makes().equals(MADE)).count();
        boolean planned = !plan.isRefused() && plan.steps().size() == 1 && plan.steps().get(0).crafts() == 1
                && plan.steps().get(0).uses().count("dirt") == 1;
        String detail = Checks.fmt("the book gives %s; offered: %d; plan for 1 %s from 3 dirt: %s", describe(formulas),
                offered, MADE, text(plan));
        return one && offered == 1 && planned ? Outcome.pass(detail) : Outcome.fail(detail);
    }

    @Override
    Outcome judge(RecipeBook book) {
        List<Formula> formulas = book.formulasFor(MADE);
        Stock stock = new Stock();
        stock.add("dirt", 3);
        stock.add("cobblestone", 1);
        stock.add("sand", 1);
        CraftPlan plan = book.planner().plan(MADE, 3, stock);
        boolean one = formulas.size() == 1 && formulas.get(0).yield() == 3
                && formulas.get(0).cellsByKind().equals(Map.of(Set.of("cobblestone"), 1, Set.of("sand"), 1));
        boolean offered = book.allFormulas().stream().filter(formula -> formula.makes().equals(MADE)).count() == 1
                && book.allFormulas().stream().noneMatch(formula -> formula.makes().equals(MADE)
                        && formula.cellsByKind().containsKey(Set.of("dirt")));
        boolean planned = !plan.isRefused() && plan.steps().size() == 1 && plan.steps().get(0).crafts() == 1
                && plan.steps().get(0).uses().count("cobblestone") == 1 && plan.steps().get(0).uses().count("sand") == 1
                && plan.steps().get(0).uses().count("dirt") == 0;
        String detail = Checks.fmt("reload done; the book gives %s; offered once and not for dirt: %s;"
                + " plan for 3 %s from 3 dirt, 1 cobblestone and 1 sand: %s",
                describe(formulas), offered, MADE, text(plan));
        return one && offered && planned ? Outcome.pass(detail) : Outcome.fail(detail);
    }

    private static String text(CraftPlan plan) {
        return plan.isRefused() ? "refused: " + plan.refusal() : plan.steps().isEmpty() ? "no step"
                : plan.steps().size() + " step(s), first " + plan.steps().get(0).crafts() + " craft(s) using "
                        + plan.steps().get(0).uses();
    }

    private static String describe(List<Formula> formulas) {
        return formulas.size() + " formula(s)" + formulas.stream()
                .map(formula -> " [yield " + formula.yield() + " from " + formula.cellsByKind() + "]").toList();
    }
}
