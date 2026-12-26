package dev.hallonia.spike.paper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.stream.Stream;
import org.bukkit.Bukkit;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.ShapelessRecipe;

/**
 * Issue #333: after the server's data is reloaded in place, {@link RecipeBook#ofServer()} may still give the recipes
 * from before. It asks for the formulas of an item the game has no recipe for (bedrock) and counts them, n. It puts a
 * data pack with one shapeless recipe, dirt to bedrock under a key of its own, in the world's datapacks folder and
 * reloads the data. It waits until the live recipe iterator shows that key; if that never happens the check throws
 * "inconclusive", which is not a FAIL. Then it asks the book again: n + 1 passes, n fails, and the detail gives the
 * live and the cached side separately. At the end it removes the pack and reloads again.
 *
 * <p>A reload changes the whole server, so this check never runs among the others: only with
 * {@code -Dhallonia.spike.reload=true}, which {@link Checks#all()} answers with this check alone (README, "A reload
 * check"). It is expected to fail on the code as it is, if the hypothesis holds.
 *
 * @platform.paper data-reload: Bukkit#reloadData reloads the server's data, taken to do what /minecraft:reload does, a
 *     new pack in the folder included; the check waits, as it may return before it is done. Bukkit#recipeIterator shows
 *     the recipes the server has now. Not run (Hypothesis).
 */
final class RecipeReloadCheck implements Check {
    static final String PROPERTY = "hallonia.spike.reload";
    private static final String NAMESPACE = "hallonia_reload_check";
    private static final String KEY = NAMESPACE + ":bedrock_from_dirt";
    private static final String MADE_UP_OUTPUT = "bedrock";
    /** The 26.3 data pack format, as the test world's pack has it (version.json: data_major 121, data_minor 0). */
    private static final String PACK_META = "{\"pack\": {\"description\": \"Recipe reload check\","
            + " \"min_format\": [121, 0], \"max_format\": [121, 0]}}";
    private static final String RECIPE = "{\"type\": \"minecraft:crafting_shapeless\", \"category\": \"misc\","
            + " \"ingredients\": [\"minecraft:dirt\"], \"result\": {\"id\": \"minecraft:bedrock\", \"count\": 1}}";

    private int before;
    private Path pack;
    /** The verdict, once the new recipe is live and the book has been asked; null before. */
    private Outcome verdict;

    static List<Check> all() {
        return List.of(new RecipeReloadCheck());
    }

    @Override
    public String id() {
        return "recipe_reload_refresh";
    }

    @Override
    public String claim() {
        return "After the server's data is reloaded in place with a new recipe, the recipe book gives that recipe too";
    }

    @Override
    public int timeoutTicks() {
        return 1200;
    }

    @Override
    public void start(Arena arena) {
        if (isLive()) {
            throw new IllegalStateException("inconclusive: the made-up recipe " + KEY + " was live before the pack");
        }
        before = RecipeBook.ofServer().formulasFor(MADE_UP_OUTPUT).size();
        Path container = Bukkit.getWorldContainer().toPath();
        pack = container.resolve(Bukkit.getWorlds().get(0).getName()).resolve("datapacks").resolve(NAMESPACE);
        write(pack.resolve("pack.mcmeta"), PACK_META);
        write(pack.resolve("data").resolve(NAMESPACE).resolve("recipe").resolve("bedrock_from_dirt.json"), RECIPE);
        Bukkit.reloadData();
    }

    @Override
    public Outcome tick(Arena arena, int tick) {
        if (verdict == null) {
            if (!isLive()) {
                return null;
            }
            int cached = RecipeBook.ofServer().formulasFor(MADE_UP_OUTPUT).size();
            String detail = Checks.fmt("live=true cached=%s; formulas for %s: %d before, %d from the book after",
                    cached == before + 1, MADE_UP_OUTPUT, before, cached);
            verdict = cached == before + 1 ? Outcome.pass(detail) : Outcome.fail(detail);
            putBack();
            return null;
        }
        return isLive() ? null : verdict;
    }

    @Override
    public Outcome onTimeout(Arena arena) {
        throw new IllegalStateException(verdict == null
                ? "inconclusive: the live recipe iterator never showed " + KEY + " after the reload"
                : "the recipe was still live after the pack was removed and the data reloaded");
    }

    /** Removes the pack and reloads again, if the pack is there. Deleting what is gone is safe. */
    @Override
    public void onThrow(Arena arena) {
        if (pack != null && Files.exists(pack)) {
            putBack();
        }
    }

    private void putBack() {
        try (Stream<Path> files = Files.walk(pack)) {
            for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(file);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("could not remove the pack " + pack, e);
        }
        Bukkit.reloadData();
    }

    private static void write(Path file, String text) {
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, text);
        } catch (IOException e) {
            throw new UncheckedIOException("could not write " + file, e);
        }
    }

    /** True if the server's own recipe iterator has the made-up recipe now. */
    private static boolean isLive() {
        Iterator<Recipe> recipes = Bukkit.recipeIterator();
        while (recipes.hasNext()) {
            if (recipes.next() instanceof ShapelessRecipe shapeless && shapeless.getKey().toString().equals(KEY)) {
                return true;
            }
        }
        return false;
    }
}
