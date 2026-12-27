package dev.hallonia.spike.paper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import org.bukkit.Bukkit;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.ShapelessRecipe;

/**
 * Issue #333, the cases the check of an added recipe leaves open: a data pack that changes a recipe, and one that
 * takes a recipe away. Both need two reloads of the server's data, so this is the one shape they share. It asks for
 * the book as an errand in hand holds it ({@link RecipeBook#ofServer()}, got before anything), puts a data pack with
 * the recipes of {@link #before()} in the world's datapacks folder and reloads; when the live recipe iterator shows
 * {@link #beforeIsLive()} it notes what the book gives, makes the pack what {@link #after()} says (files rewritten or
 * deleted) and reloads again; when the iterator shows {@link #afterIsLive()} it judges {@link #judge(RecipeBook)}. If
 * a state never shows, the check throws "inconclusive", which is not a FAIL. The book is not asked to be right in
 * between: a book that never refreshes ends in a FAIL, not in "inconclusive", after the grace of {@link ReloadGrace}.
 *
 * <p>Like {@link RecipeReloadCheck} it runs alone, with {@code -Dhallonia.spike.reload=true}, in the world of its own
 * ({@link #WORLD}), makes its own pack folder and takes away the files it made, and only those (README, "A reload
 * check"). A pack folder that is there already stops it at once and changes nothing. What the pack holds comes from the
 * data pack's own files; what is expected comes from the planner's rule in docs and the recipe files, not from running.
 *
 * @platform.paper data-reload: Bukkit#reloadData twice in a row, the second after the pack's files were rewritten or
 *     deleted; the check waits for the live recipe iterator each time. Hypothesis until run.
 * @platform.neoforge data-reload: MinecraftServer#reloadResources puts a new RecipeManager in place each time. The mod
 *     has no recipe book yet. Not built.
 */
abstract class RecipeReloadTwice implements Check {
    /** The world the build starts for the reload checks (build.gradle.kts). */
    static final String WORLD = "reload-check";
    /** The 26.3 data pack format, as the test world's pack has it (version.json: data_major 121, data_minor 0). */
    private static final String PACK_META = "{\"pack\": {\"description\": \"Recipe reload check\","
            + " \"min_format\": [121, 0], \"max_format\": [121, 0]}}";

    private final String namespace;
    /** What this check made, in the order it made it: the only files and folders it deletes. */
    private final List<Path> made = new ArrayList<>();
    private RecipeBook held;
    private String atTheFirstState;
    private boolean reloadedAgain;
    private final ReloadGrace grace = new ReloadGrace();

    RecipeReloadTwice(String namespace) {
        this.namespace = namespace;
    }

    /** Recipe files (name to json) the pack has first. */
    abstract Map<String, String> before();

    /** What the pack is made into: a file name to its new json, or to null if the file is taken away. */
    abstract Map<String, String> after();

    abstract boolean beforeIsLive();

    abstract boolean afterIsLive();

    /** What the book gives for the first state, for the detail. */
    abstract String seen(RecipeBook book);

    /** The verdict on the book once the second state is live; its detail says what was seen. */
    abstract Outcome judge(RecipeBook book);

    @Override
    public int timeoutTicks() {
        return 2400;
    }

    @Override
    public void start(Arena arena) {
        String world = Bukkit.getWorlds().get(0).getName();
        if (!world.equals(WORLD)) {
            throw new IllegalStateException("inconclusive: started in the world " + world + ", not in " + WORLD);
        }
        Path packs = Bukkit.getWorldContainer().toPath().resolve(WORLD).resolve("datapacks");
        Path pack = packs.resolve(namespace);
        if (Files.exists(pack) || beforeIsLive() || afterIsLive()) {
            throw new IllegalStateException("inconclusive: the pack " + pack + " is there already, perhaps from a"
                    + " run that was killed; the check did not change it (README, \"A reload check\")");
        }
        held = RecipeBook.ofServer();
        try {
            Files.createDirectories(packs);
            makeFolder(pack);
            makeFile(pack.resolve("pack.mcmeta"), PACK_META);
            Path data = makeFolder(pack.resolve("data"));
            Path recipes = makeFolder(makeFolder(data.resolve(namespace)).resolve("recipe"));
            for (Map.Entry<String, String> file : before().entrySet()) {
                makeFile(recipes.resolve(file.getKey()), file.getValue());
            }
        } catch (IOException e) {
            throw new UncheckedIOException("inconclusive: could not make the pack " + pack, e);
        }
        Bukkit.reloadData();
    }

    @Override
    public Outcome tick(Arena arena, int tick) {
        if (!reloadedAgain) {
            if (!beforeIsLive()) {
                return null;
            }
            atTheFirstState = seen(held);
            rewrite();
            reloadedAgain = true;
            Bukkit.reloadData();
            return null;
        }
        if (!afterIsLive()) {
            return null;
        }
        Outcome outcome = judge(held);
        Outcome settled = grace.settled(tick, new Outcome(outcome.pass(),
                outcome.detail() + "; after the first reload the book gave " + atTheFirstState));
        if (settled != null) {
            deleteWhatItMade();
        }
        return settled;
    }

    @Override
    public Outcome onTimeout(Arena arena) {
        throw new IllegalStateException("inconclusive: the reload never brought the "
                + (reloadedAgain ? "second" : "first") + " state of the recipes of " + namespace);
    }

    @Override
    public void onThrow(Arena arena) {
        deleteWhatItMade();
    }

    private void rewrite() {
        Path recipes = Bukkit.getWorldContainer().toPath().resolve(WORLD).resolve("datapacks").resolve(namespace)
                .resolve("data").resolve(namespace).resolve("recipe");
        try {
            for (Map.Entry<String, String> file : after().entrySet()) {
                Path path = recipes.resolve(file.getKey());
                if (file.getValue() == null) {
                    Files.delete(path);
                    made.remove(path);
                } else {
                    Files.writeString(path, file.getValue());
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("inconclusive: could not change the pack", e);
        }
    }

    /** The last made first. No third reload: nothing else runs in this server, and it stops after the verdict. */
    private void deleteWhatItMade() {
        try {
            while (!made.isEmpty()) {
                Files.deleteIfExists(made.get(made.size() - 1));
                made.remove(made.size() - 1);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("could not take the pack away again", e);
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

    /** The server's own live shapeless recipe under this key, or null. */
    static ShapelessRecipe live(String key) {
        Iterator<Recipe> recipes = Bukkit.recipeIterator();
        while (recipes.hasNext()) {
            if (recipes.next() instanceof ShapelessRecipe shapeless && shapeless.getKey().toString().equals(key)) {
                return shapeless;
            }
        }
        return null;
    }

    /** A shapeless crafting recipe file: the ingredient ids, the result id and its count. */
    static String shapeless(String result, int count, String... ingredients) {
        StringBuilder items = new StringBuilder();
        for (String ingredient : ingredients) {
            items.append(items.length() == 0 ? "" : ", ").append("\"minecraft:").append(ingredient).append('"');
        }
        return "{\"type\": \"minecraft:crafting_shapeless\", \"category\": \"misc\", \"ingredients\": [" + items
                + "], \"result\": {\"id\": \"minecraft:" + result + "\", \"count\": " + count + "}}";
    }
}
