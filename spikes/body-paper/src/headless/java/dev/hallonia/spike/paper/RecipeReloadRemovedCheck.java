package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.CraftPlan;
import dev.hallonia.spike.core.Stock;
import dev.hallonia.spike.paper.errand.RecipeBook;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Issue #333, a data pack that REMOVES a recipe. The pack first has two shapeless recipes, dirt to 1 command block and
 * dirt to 1 structure void; the reload that follows deletes the file of the first and leaves the second as it is. The
 * second is there to show the reload is done (the first is gone and the second is live) and that the book did not
 * lose everything. Expected, from those files and the planner's rule (no formula, no plan):
 * <ul>
 * <li>the book gives no formula for command block, and its whole list, which the request screen offers from, has none
 *     that makes it;</li>
 * <li>a plan for 1 command block from a stock of 1 dirt is refused; with the removed recipe it would be one craft;</li>
 * <li>the book still gives exactly one formula for structure void.</li>
 * </ul>
 * The fault it catches is a {@link RecipeBook} that kept its old instance (or only added what is new) over the second
 * reload: it still plans and offers the command block that no recipe makes any more.
 *
 * @platform.paper data-reload: the second Bukkit#reloadData does not see a recipe file that was deleted from the pack
 *     folder. Tested, run 182 (2027-01-01).
 * @platform.neoforge data-reload: MinecraftServer#reloadResources. Not built.
 */
final class RecipeReloadRemovedCheck extends RecipeReloadTwice {
    private static final String NAMESPACE = "hallonia_reload_removed";
    private static final String GONE = "command_block";
    private static final String STAYS = "structure_void";

    RecipeReloadRemovedCheck() {
        super(NAMESPACE, 1200 + 2400 + 2400);
    }

    static List<Check> all() {
        return List.of(new RecipeReloadRemovedCheck());
    }

    @Override
    public String id() {
        return "recipe_reload_removed_recipe_is_no_longer_planned_or_offered";
    }

    @Override
    public String claim() {
        return "After the server's data is reloaded with a recipe taken away, the recipe book, also the one held since"
                + " before, neither plans nor offers it, and keeps the recipes that stay";
    }

    @Override
    Map<String, String> before() {
        return Map.of(GONE + ".json", shapeless(GONE, 1, "dirt"), STAYS + ".json", shapeless(STAYS, 1, "dirt"));
    }

    @Override
    Map<String, String> after() {
        Map<String, String> files = new HashMap<>();
        files.put(GONE + ".json", null);
        return files;
    }

    @Override
    boolean beforeIsLive() {
        return live(NAMESPACE + ":" + GONE) != null && live(NAMESPACE + ":" + STAYS) != null;
    }

    /** Done when the removed recipe is gone and the one that stays is live: a reload that is half way shows neither. */
    @Override
    boolean afterIsLive() {
        return live(NAMESPACE + ":" + GONE) == null && live(NAMESPACE + ":" + STAYS) != null;
    }

    @Override
    String seen(RecipeBook book) {
        return book.formulasFor(GONE).size() + " formula(s) for " + GONE + " and " + book.formulasFor(STAYS).size()
                + " for " + STAYS;
    }

    /** Both old recipes planned and offered: one formula each, and a plan for 1 command block from 1 dirt. */
    @Override
    Outcome beforeState(RecipeBook book) {
        Stock stock = new Stock();
        stock.add("dirt", 1);
        CraftPlan plan = book.planner().plan(GONE, 1, stock);
        int gone = book.formulasFor(GONE).size();
        int stays = book.formulasFor(STAYS).size();
        long offered = book.allFormulas().stream().filter(formula -> formula.makes().equals(GONE)).count();
        String detail = Checks.fmt("the book gives %d formula(s) for %s and %d for %s; offered for %s: %d;"
                + " plan for 1 %s from 1 dirt: %s", gone, GONE, stays, STAYS, GONE, offered, GONE,
                plan.isRefused() ? "refused" : plan.steps().size() + " step(s)");
        boolean right = gone == 1 && stays == 1 && offered == 1 && !plan.isRefused() && plan.steps().size() == 1;
        return right ? Outcome.pass(detail) : Outcome.fail(detail);
    }

    @Override
    Outcome judge(RecipeBook book) {
        Stock stock = new Stock();
        stock.add("dirt", 1);
        CraftPlan plan = book.planner().plan(GONE, 1, stock);
        int gone = book.formulasFor(GONE).size();
        long offered = book.allFormulas().stream().filter(formula -> formula.makes().equals(GONE)).count();
        int stays = book.formulasFor(STAYS).size();
        String detail = Checks.fmt("reload done; the book gives %d formula(s) for %s and %d for %s; offered for %s: %d;"
                + " plan for 1 %s from 1 dirt: %s", gone, GONE, stays, STAYS, GONE, offered, GONE,
                plan.isRefused() ? "refused" : plan.steps().size() + " step(s)");
        boolean right = gone == 0 && offered == 0 && plan.isRefused() && stays == 1;
        return right ? Outcome.pass(detail) : Outcome.fail(detail);
    }
}
