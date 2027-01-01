package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.CompanionEvents;
import dev.hallonia.spike.core.FuelRule;
import dev.hallonia.spike.core.loop.EventDetail.ReasonCode;
import dev.hallonia.spike.paper.errand.CraftErrand;
import dev.hallonia.spike.paper.errand.RecipeBook;
import dev.hallonia.spike.paper.errand.SmeltErrand;
import dev.hallonia.spike.paper.items.Items;
import dev.hallonia.spike.paper.pack.PackStore;
import dev.hallonia.spike.paper.work.ErrandEnding;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.Furnace;
import org.bukkit.inventory.FurnaceInventory;
import org.bukkit.inventory.FurnaceRecipe;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;

/**
 * Issue #333, the part left: work that has begun when a data pack takes its recipe away. The pack first has a furnace
 * recipe, dirt to chain command block (cooking time 6000 ticks, so no piece is done before the reload), and a shapeless
 * recipe, dirt to jigsaw, and a third that stays, dirt to structure block (so that a clean server is not taken for a
 * finished reload). A companion with 3 dirt and 2 oak planks is given the smelt; when its furnace holds dirt
 * and fuel the smelt has begun, the pack is changed (both files deleted) and the data reloaded. Expected, from the
 * rules in {@code SmeltErrand}'s class text (what the errand puts in the furnace and does not get done comes back, as
 * at the end of the fuel) and the existing reason for a smelt no recipe makes:
 * <ul>
 * <li>within {@value #END_WITHIN} ticks of the reload showing, the smelt ends, with the code {@code other} and the
 *     reason "nothing smelts into it in a furnace", and all 3 dirt are in the pack again, none in the furnace;</li>
 * <li>a craft of 1 jigsaw asked after that ends within {@value #END_WITHIN} ticks with the code {@code other},
 *     takes none of the 3 dirt and makes no jigsaw. (A craft that has begun holds nothing: it takes and gives in
 *     one tick, {@code PackCrafter.craft}, so "begun" is its first tick; this is the case left.)</li>
 * </ul>
 * Without the mend the smelt never ends: the furnace cooks no more, the fuel stays in its slot, and each tick of the
 * errand loads nothing and waits ({@code SmeltErrand.tend}): the verdict is a FAIL after {@value #END_WITHIN} ticks.
 * If the smelt never begins, the check FAILs with "the scene did not happen".
 *
 * @platform.paper data-reload: Bukkit#reloadData twice, the second after both recipe files were deleted. Stopped at its own start
 *     in run 182, in 4 of 4 reload jobs, a fault of the check; mended. Tested 2027-01-01, one start at 388974b6 on a
 *     developer's PC: passed; with the mend in SmeltErrand switched off it failed, the smelt had not ended.
 * @platform.neoforge data-reload: MinecraftServer#reloadResources. Not built.
 */
final class RecipeReloadBegunWorkCheck extends RecipeReloadTwice {
    private static final String NAMESPACE = "hallonia_reload_begun";
    private static final String SMELT = "smelt_chain_command_block";
    private static final String CRAFT = "craft_jigsaw";
    private static final String SMELTS_INTO = "chain_command_block";
    private static final String CRAFTS = "jigsaw";
    /** A recipe that stays live through both reloads, as in the removed-recipe check; no other check makes it. */
    private static final String STAYS = "structure_block";
    private static final int DIRT = 3;
    private static final int PLANKS = 2;
    /** Ten seconds after the reload shows: a smelt ends at its next tick, so this is the generous side of "at once". */
    static final int END_WITHIN = 200;
    private static final int FURNACE_DX = 0;
    private static final int FURNACE_DZ = 2;
    private static final String FINISHED = "errand finished";

    private final List<String> said = new ArrayList<>();
    private DemoCompanion companion;
    private StandInOwner owner;
    private Block furnace;
    private SmeltErrand smelt;
    private CraftErrand craft;
    private boolean tracked;
    private boolean begun;

    RecipeReloadBegunWorkCheck() {
        super(NAMESPACE, 1200 + 2400 + 2400 + 2400 + 1200 + 2 * END_WITHIN, END_WITHIN);
    }

    static List<Check> all() {
        return List.of(new RecipeReloadBegunWorkCheck());
    }

    @Override
    public String id() {
        return "recipe_reload_removed_recipe_ends_work_begun";
    }

    @Override
    public String claim() {
        return "A smelt that has begun when a data-pack reload removes its recipe ends within " + END_WITHIN
                + " ticks, with its dirt back in the pack, and a craft asked for afterwards ends and takes nothing";
    }

    @Override
    Map<String, String> before() {
        return Map.of(SMELT + ".json", "{\"type\": \"minecraft:smelting\", \"category\": \"misc\", \"ingredient\":"
                + " \"minecraft:dirt\", \"result\": {\"id\": \"minecraft:" + SMELTS_INTO + "\"}, \"experience\": 0.0,"
                + " \"cookingtime\": 6000}", CRAFT + ".json", shapeless(CRAFTS, 1, "dirt"),
                STAYS + ".json", shapeless(STAYS, 1, "dirt"));
    }

    @Override
    Map<String, String> after() {
        Map<String, String> files = new HashMap<>();
        files.put(SMELT + ".json", null);
        files.put(CRAFT + ".json", null);
        return files;
    }

    @Override
    boolean beforeIsLive() {
        return liveSmelting(NAMESPACE + ":" + SMELT) && live(NAMESPACE + ":" + CRAFT) != null
                && live(NAMESPACE + ":" + STAYS) != null;
    }

    @Override
    boolean afterIsLive() {
        // The recipe that stays is live: a clean server has none of the three, and a reload half way shows neither.
        return !liveSmelting(NAMESPACE + ":" + SMELT) && live(NAMESPACE + ":" + CRAFT) == null
                && live(NAMESPACE + ":" + STAYS) != null;
    }

    private static boolean liveSmelting(String key) {
        Iterator<Recipe> recipes = Bukkit.recipeIterator();
        while (recipes.hasNext()) {
            if (recipes.next() instanceof FurnaceRecipe found && found.getKey().toString().equals(key)) {
                return true;
            }
        }
        return false;
    }

    @Override
    String seen(RecipeBook book) {
        return book.allSmeltings().stream().filter(smelting -> smelting.makes().equals(SMELTS_INTO)).count()
                + " smelting(s) into " + SMELTS_INTO + " and " + book.formulasFor(CRAFTS).size() + " formula(s) for "
                + CRAFTS;
    }

    @Override
    Check.Outcome beforeState(RecipeBook book) {
        long smelts = book.allSmeltings().stream().filter(smelting -> smelting.makes().equals(SMELTS_INTO)).count();
        int crafts = book.formulasFor(CRAFTS).size();
        String detail = seen(book);
        int stays = book.formulasFor(STAYS).size();
        return smelts == 1 && crafts == 1 && stays == 1 ? Check.Outcome.pass(detail) : Check.Outcome.fail(detail);
    }

    /** Stages the smelt once the first state is in the book, and says true when its furnace holds dirt and fuel. */
    @Override
    boolean isReadyForTheChange(Arena arena) {
        if (companion == null) {
            owner = new StandInOwner(arena.at(ScriptedCompanionCheck.OWNER_DX, 0, Arena.FACING_PLUS_X));
            companion = ScriptedCompanionCheck.makeCompanion(owner, said::add, CompanionEvents.TABLE);
            PackStore store = PackStore.of(companion.pack());
            store.add(Material.DIRT, DIRT);
            store.add(Material.OAK_PLANKS, PLANKS);
            arena.block(FURNACE_DX, 1, FURNACE_DZ, Material.FURNACE);
            furnace = arena.world.getBlockAt((int) Math.floor(arena.x(FURNACE_DX)), Arena.FLOOR_Y + 1,
                    (int) Math.floor(arena.z(FURNACE_DZ)));
            return false;
        }
        if (smelt == null && companion.body() != null) {
            SmeltErrand asked = new SmeltErrand(SMELTS_INTO, SmeltErrand.ALL, RecipeBook.ofServer(),
                    FuelRule.withPlanksBeforeLogs());
            smelt = companion.start(asked) ? asked : null;
        }
        if (smelt != null && !begun) {
            FurnaceInventory slots = slotsOfTheFurnace();
            // A lit furnace has used its one plank: the fuel slot is empty while the fire burns.
            boolean fire = !Items.isNothing(slots.getFuel()) || ((Furnace) furnace.getState(false)).getBurnTime() > 0;
            begun = !Items.isNothing(slots.getSmelting()) && fire;
        }
        return begun;
    }

    /** The companion works between the reloads too: the check ticks it, as every check with a companion does. */
    @Override
    void whileItRuns(Arena arena) {
        if (companion == null) {
            return;
        }
        companion.tick();
        if (!tracked && companion.body() != null) {
            arena.track(companion.body());
            tracked = true;
        }
        if (begun && craft == null && finishedLines() == 1) {
            CraftErrand asked = new CraftErrand(CRAFTS, 1, RecipeBook.ofServer());
            craft = companion.start(asked) ? asked : null;
        }
    }

    private FurnaceInventory slotsOfTheFurnace() {
        return ((Furnace) furnace.getState(false)).getInventory();
    }

    private int finishedLines() {
        return (int) said.stream().filter(line -> line.startsWith(FINISHED)).count();
    }

    private int inPack(String id) {
        return PackStore.of(companion.pack()).stock().count(id);
    }

    @Override
    Check.Outcome judge(RecipeBook book) {
        FurnaceInventory slots = slotsOfTheFurnace();
        int inFurnace = Items.isNothing(slots.getSmelting()) ? 0 : slots.getSmelting().getAmount();
        int finished = finishedLines();
        String smeltEnd = finished < 1 ? "not ended" : smelt.ending().toString();
        String craftEnd = craft == null ? "not asked" : finished < 2 ? "not ended" : craft.ending().toString();
        String detail = Checks.fmt("reload done; smelt: %s; dirt in the pack %d, in the furnace %d (of %d);"
                + " craft of 1 %s: %s; jigsaw in the pack %d; log: %s", smeltEnd, inPack("dirt"), inFurnace,
                DIRT, CRAFTS, craftEnd, inPack(CRAFTS), String.join(" / ", said));
        boolean smeltRight = finished >= 1 && isOther(smelt.ending())
                && smelt.ending().reason().equals("nothing smelts into it in a furnace") && inFurnace == 0;
        boolean craftRight = craft != null && finished >= 2 && isOther(craft.ending()) && inPack(CRAFTS) == 0;
        boolean dirtKept = inPack("dirt") == DIRT;
        return smeltRight && craftRight && dirtKept ? Check.Outcome.pass(detail) : Check.Outcome.fail(detail);
    }

    private static boolean isOther(ErrandEnding ending) {
        return ending.code() == ReasonCode.OTHER;
    }

    @Override
    public Check.Outcome onTimeout(Arena arena) {
        if (!begun) {
            deleteWhatItMade();
            return Check.Outcome.fail("the scene did not happen: the smelt never began, nothing was removed or"
                    + " reloaded;"
                    + " companion " + (companion == null ? "not made" : "made") + ", smelt "
                    + (smelt == null ? "not started" : "started") + "; log: " + String.join(" / ", said));
        }
        return super.onTimeout(arena);
    }
}
