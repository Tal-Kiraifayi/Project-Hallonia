package dev.hallonia.spike.paper;

import dev.hallonia.spike.paper.errand.RecipeBook;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.ShapelessRecipe;

/**
 * Issue #333: after the server's data is reloaded in place, {@link RecipeBook#ofServer()} may still give the recipes
 * from before. It asks for the formulas of an item the game has no recipe for (bedrock) and counts them, n. It puts a
 * data pack with one shapeless recipe, dirt to bedrock under a key of its own, in the world's datapacks folder and
 * reloads the data. It waits until the live recipe iterator shows that key; if that never happens the check throws
 * "inconclusive", which is not a FAIL. Then it asks the book again: n + 1 passes, n fails, any other count is
 * inconclusive too, and the detail gives the live and the cached side separately.
 *
 * <p>A reload changes the whole server, so this check runs alone, with {@code -Dhallonia.spike.reload=true}, which
 * {@link Checks#all()} answers with the three reload checks only, one after the other ({@link ReloadTurn}), in a world
 * of its own, {@link ReloadTurn#WORLD}, which no other run starts (README, "A reload check"). It takes away the files
 * it made, and only those. A run killed half way leaves them in that world, and the next one then stops at once and
 * changes nothing. It failed on the code as it was on
 * 2026-12-26 (HAL-DEF-17).
 *
 * @platform.paper data-reload: Bukkit#reloadData reloads the server's data, taken to do what /minecraft:reload does, a
 *     new pack in the folder included; the check waits, as it may return before it is done. Bukkit#recipeIterator shows
 *     the recipes the server has now. Tested.
 * @platform.neoforge data-reload: MinecraftServer#reloadResources, which puts a new RecipeManager in place. The mod has
 *     no recipe book to go stale yet. Not built.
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

    /** What this check made, in the order it made it: the only files and folders it deletes. */
    private final List<Path> made = new ArrayList<>();
    /** The server's book as an errand in hand holds it: got before the reload. */
    private RecipeBook held;
    private int before;
    private boolean reloaded;
    private final ReloadTurn.Place place = new ReloadTurn.Place(NAMESPACE);
    private final ReloadGrace grace = new ReloadGrace();

    static List<Check> all() {
        return List.of(new RecipeReloadCheck());
    }

    @Override
    public String id() {
        return "recipe_reload_refresh";
    }

    @Override
    public String claim() {
        return "After the server's data is reloaded in place with a new recipe, the recipe book gives that recipe too,"
                + " also to who held the book since before";
    }

    @Override
    public int timeoutTicks() {
        // Its own 1200 ticks; the checks after it add theirs (ReloadTurn).
        return 1200;
    }

    @Override
    public void start(Arena arena) {
        ReloadTurn.preflight();
        if (isLive()) {
            throw new IllegalStateException("inconclusive: the recipe " + KEY + " is live already; no check changed"
                    + " anything");
        }
    }

    /** Makes the pack and reloads, once, when it is this check's turn (ReloadTurn). */
    private void makePackAndReload() {
        Path pack = Bukkit.getWorldContainer().toPath().resolve(ReloadTurn.WORLD).resolve("datapacks")
                .resolve(NAMESPACE);
        held = RecipeBook.ofServer();
        before = held.formulasFor(MADE_UP_OUTPUT).size();
        try {
            Files.createDirectories(pack.getParent());
            makeFolder(pack);
            makeFile(pack.resolve("pack.mcmeta"), PACK_META);
            Path data = makeFolder(pack.resolve("data"));
            Path recipes = makeFolder(makeFolder(data.resolve(NAMESPACE)).resolve("recipe"));
            makeFile(recipes.resolve("bedrock_from_dirt.json"), RECIPE);
        } catch (IOException e) {
            throw new UncheckedIOException("inconclusive: could not make the pack " + pack, e);
        }
        Bukkit.reloadData();
        reloaded = true;
    }

    @Override
    public Outcome tick(Arena arena, int tick) {
        if (!place.myTurn()) {
            return null;
        }
        if (!reloaded) {
            makePackAndReload();
            return null;
        }
        if (!isLive()) {
            return null;
        }
        int cached = RecipeBook.ofServer().formulasFor(MADE_UP_OUTPUT).size();
        int inHand = held.formulasFor(MADE_UP_OUTPUT).size();
        String detail = Checks.fmt("live=true cached=%s; formulas for %s: %d before, %d from the book after,"
                + " %d from the book held since before", cached == before + 1, MADE_UP_OUTPUT, before, cached, inHand);
        Outcome now = cached == before + 1 && inHand == before + 1 ? Outcome.pass(detail) : Outcome.fail(detail);
        Outcome settled = grace.settled(tick, now);
        if (settled == null) {
            return null;
        }
        deleteWhatItMade();
        if (cached != before && cached != before + 1) {
            throw new IllegalStateException("inconclusive: " + detail);
        }
        return settled;
    }

    @Override
    public Outcome onTimeout(Arena arena) {
        throw new IllegalStateException("inconclusive: the reload never brought the live recipe " + KEY);
    }

    @Override
    public void onThrow(Arena arena) {
        deleteWhatItMade();
    }

    /** The last made first, then the next check may begin (ReloadTurn). No reload of its own for this. */
    private void deleteWhatItMade() {
        try {
            while (!made.isEmpty()) {
                Files.deleteIfExists(made.get(made.size() - 1));
                made.remove(made.size() - 1);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("could not take the pack away again", e);
        } finally {
            place.done();
        }
    }

    /** Fails, and changes nothing, if the folder is there already. */
    private Path makeFolder(Path folder) throws IOException {
        made.add(Files.createDirectory(folder));
        return folder;
    }

    /** Fails, and changes nothing, if the file is there already. */
    private void makeFile(Path file, String text) throws IOException {
        made.add(Files.createFile(file));
        Files.writeString(file, text);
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
