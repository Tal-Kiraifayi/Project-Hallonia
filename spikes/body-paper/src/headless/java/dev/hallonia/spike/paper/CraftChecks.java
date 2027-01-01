package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.FuelRule;
import dev.hallonia.spike.core.RequestList;
import dev.hallonia.spike.core.Stock;
import dev.hallonia.spike.core.loop.EventDetail.ReasonCode;
import dev.hallonia.spike.paper.errand.Approach;
import dev.hallonia.spike.paper.errand.CraftErrand;
import dev.hallonia.spike.paper.errand.RecipeBook;
import dev.hallonia.spike.paper.errand.SmeltErrand;
import dev.hallonia.spike.paper.items.Items;
import dev.hallonia.spike.paper.owner.OwnerLines;
import dev.hallonia.spike.paper.pack.CompanionPack;
import dev.hallonia.spike.paper.pack.PackFuel;
import dev.hallonia.spike.paper.pack.PackStore;
import dev.hallonia.spike.paper.work.Errand;
import dev.hallonia.spike.paper.work.ErrandEnding;
import dev.hallonia.spike.paper.world.FollowSteering;
import dev.hallonia.spike.paper.world.Workplaces;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.Furnace;
import org.bukkit.inventory.FurnaceInventory;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MerchantRecipe;

/**
 * Headless checks for crafting and smelting. Each one gives a whole demo companion a known pack beside a
 * stand-in owner, asks for something the way the command and the request screen do, and reads what the
 * pack, the furnace and the companion's own log say afterwards. They prove what the server does. What a
 * client draws, and what a click on the request screen sends, is in docs/manualTest_companionCrafting.md.
 */
final class CraftChecks {
    private static final int ASK_AT = 5;
    private static final String BREAD = "bread";
    /** The owner's long full-pack line, with the companion's name in front (the loop contract, W4; decision 34). */
    private static final String LONG_FULL_PACK_LINE = "Ranger: My inventory is full. I cannot carry anymore. Take some things"
            + " from me if I need to carry something else.";
    /** The owner's short full-pack line, for each further full-pack ending within 30 minutes of the long one. */
    private static final String SHORT_FULL_PACK_LINE = "Ranger: Aren't you gonna get that?";

    /** What a stand-in owner keeps of an item the owner is told by the game's own name: its translation key in braces. */
    static String k(String id) {
        return OwnerLines.flatItem(id);
    }

    private CraftChecks() {
    }

    /**
     * Set to true (-Dhallonia.spike.long=true) to add the owner's own example, 45 spruce logs to charcoal.
     * It is left out of an ordinary run because the furnace takes seven and a half minutes over it.
     */
    private static final String LONG_CHECKS_PROPERTY = "hallonia.spike.long";

    static List<Check> all() {
        List<Check> checks = new ArrayList<>(everyRun());
        if (Boolean.getBoolean(LONG_CHECKS_PROPERTY)) {
            // The tally's "fuel used: ..." is the fuel list below in the words the owner is told, written out.
            checks.add(new Smelts("smelt_45_spruce_logs",
                    "The owner's example: a companion with 45 spruce logs makes charcoal, and the charcoal fuels the rest",
                    Map.of(Material.SPRUCE_LOG, 45), true, FuelRule.withPlanksBeforeLogs(),
                    List.of("spruce_planks", "charcoal", "charcoal", "charcoal", "charcoal", "charcoal", "charcoal"),
                    "smelted 44 charcoal",
                    "smelted 44 \u00d7 " + k("charcoal") + ", fuel used: 1 \u00d7 " + k("spruce_planks") + ", then 6 \u00d7 " + k("charcoal"), "38 charcoal, 3 spruce_planks",
                    succeeded("smelted 44 charcoal, fuel used: 1 spruce_planks, then 6 charcoal")));
        }
        return checks;
    }

    private static List<Check> everyRun() {
        return List.of(
                new Crafts("craft_own_grid",
                        "A recipe that fits a player's own 2 by 2 grid is crafted from the pack with no crafting table",
                        Map.of(Material.OAK_LOG, 3), false, "oak_planks", 8,
                        "crafted 8 oak_planks from 2 oak_log",
                        "crafted 8 \u00d7 " + k("oak_planks") + " from 2 \u00d7 " + k("oak_log"), "1 oak_log, 8 oak_planks",
                        succeeded("crafted 8 oak_planks from 2 oak_log")),
                new Crafts("craft_table_missing",
                        "A 3 by 3 recipe is refused when no crafting table is in reach, and the pack is left as it was",
                        Map.of(Material.OAK_PLANKS, 3, Material.STICK, 2), false, "wooden_pickaxe", 1,
                        "cannot craft wooden_pickaxe: they need a crafting table within 8 blocks",
                        "cannot craft " + k("wooden_pickaxe") + ": they need a crafting table within 8 blocks", "3 oak_planks, 2 stick",
                        refused(ReasonCode.NOTHING_IN_REACH, "they need a crafting table within 8 blocks")),
                new Crafts("craft_at_table",
                        "A 3 by 3 recipe is crafted at a crafting table the companion walks to",
                        Map.of(Material.OAK_PLANKS, 3, Material.STICK, 2), true, "wooden_pickaxe", 1,
                        "crafted 1 wooden_pickaxe from 3 oak_planks, 2 stick at the crafting table", "crafted 1 \u00d7 " + k("wooden_pickaxe") + " from 3 \u00d7 " + k("oak_planks") + ", 2 \u00d7 " + k("stick") + " at the crafting table", "1 wooden_pickaxe",
                        succeeded("crafted 1 wooden_pickaxe from 3 oak_planks, 2 stick at the crafting table")),
                new Crafts("craft_intermediate",
                        "An item the recipe needs and the pack lacks is crafted first: planks on the way to sticks",
                        Map.of(Material.OAK_LOG, 1), false, "stick", 4,
                        "crafted 4 stick from 2 oak_planks",
                        "crafted 4 \u00d7 " + k("stick") + " from 2 \u00d7 " + k("oak_planks"), "2 oak_planks, 4 stick",
                        succeeded("crafted 4 stick from 2 oak_planks")),
                new Crafts("craft_two_levels",
                        "Needed items are crafted two levels deep: logs to planks to sticks to a pickaxe",
                        Map.of(Material.OAK_LOG, 2), true, "wooden_pickaxe", 1,
                        "crafted 1 wooden_pickaxe from 3 oak_planks, 2 stick at the crafting table",
                        "crafted 1 \u00d7 " + k("wooden_pickaxe") + " from 3 \u00d7 " + k("oak_planks") + ", 2 \u00d7 " + k("stick") + " at the crafting table",
                        "3 oak_planks, 2 stick, 1 wooden_pickaxe",
                        succeeded("crafted 1 wooden_pickaxe from 3 oak_planks, 2 stick at the crafting table")),
                new Crafts("craft_missing_ingredient",
                        "A request the pack cannot meet is refused with what is missing",
                        Map.of(Material.COBBLESTONE, 5), false, "stick", 1,
                        "cannot craft stick: they need 2 more planks of any kind", "cannot craft " + k("stick") + ": they need 2 more planks of any kind", "5 cobblestone",
                        refused(ReasonCode.OTHER, "they need 2 more planks of any kind")),
                new Crafts("craft_full_pack",
                        "A craft whose result has no room in the pack is refused, the owner's full-pack line follows the"
                                + " refusal, and the pack is left as it was",
                        Map.of(Material.COBBLESTONE, 34 * 64, Material.OAK_LOG, 2), false, "oak_planks", 4,
                        "cannot craft oak_planks: their pack has no room for 4 oak_planks",
                        "cannot craft " + k("oak_planks") + ": their pack has no room for 4 \u00d7 " + k("oak_planks"), "2176 cobblestone, 2 oak_log",
                        refused(ReasonCode.PACK_FULL, "their pack has no room for 4 oak_planks"), List.of(LONG_FULL_PACK_LINE)),
                new Crafts("craft_taken_on_says_a_line",
                        "A craft taken on as the owner's order (typed, or chosen on the request screen) answers with one"
                                + " short line first, \"Ranger will craft 4 \u00d7 Stick.\" (each item by the game's own name), as a gather does, and then says"
                                + " what it made as before",
                        Map.of(Material.OAK_LOG, 1), false, "stick", 4,
                        "crafted 4 stick from 2 oak_planks",
                        "crafted 4 \u00d7 " + k("stick") + " from 2 \u00d7 " + k("oak_planks"), "2 oak_planks, 4 stick",
                        succeeded("crafted 4 stick from 2 oak_planks"))
                        .takenOn("Ranger will craft 4 \u00d7 " + k("stick") + "."),
                new Crafts("craft_refused_at_the_start_says_no_taken_on_line",
                        "A craft the owner orders that its first checks refuse (no planks or logs for a stick) is heard"
                                + " as the refusal alone, with no \"will craft\" line before it",
                        Map.of(Material.COBBLESTONE, 5), false, "stick", 1,
                        "cannot craft stick: they need 2 more planks of any kind", "cannot craft " + k("stick") + ": they need 2 more planks of any kind", "5 cobblestone",
                        refused(ReasonCode.OTHER, "they need 2 more planks of any kind"))
                        .refusedAtTheStart(),
                new FuelOrder(),
                // A smelt's tally ends "fuel used: ...": the scenario's fuel list in the words the owner is told, each
                // run of one fuel counted and the runs joined by ", then", written out here beside the list.
                new Smelts("smelt_charcoal",
                        "Logs are smelted to charcoal in a real furnace: planks from one log light it, and the first"
                                + " charcoal is the next fuel",
                        Map.of(Material.OAK_LOG, 3), true, FuelRule.withPlanksBeforeLogs(),
                        List.of("oak_planks", "charcoal"), "smelted 2 charcoal",
                        "smelted 2 \u00d7 " + k("charcoal") + ", fuel used: 1 \u00d7 " + k("oak_planks") + ", then 1 \u00d7 " + k("charcoal"), "1 charcoal, 3 oak_planks",
                        succeeded("smelted 2 charcoal, fuel used: 1 oak_planks, then 1 charcoal")),
                new Smelts("smelt_taken_on_says_a_line",
                        "A smelt taken on as the owner's order, with no count, answers with one short line first, \"Ranger"
                                + " will smelt all the Charcoal they can.\" (the item by the game's own name), as a gather does, and then says what it"
                                + " smelted as before",
                        Map.of(Material.OAK_LOG, 3), true, FuelRule.withPlanksBeforeLogs(),
                        List.of("oak_planks", "charcoal"), "smelted 2 charcoal",
                        "smelted 2 \u00d7 " + k("charcoal") + ", fuel used: 1 \u00d7 " + k("oak_planks") + ", then 1 \u00d7 " + k("charcoal"), "1 charcoal, 3 oak_planks",
                        succeeded("smelted 2 charcoal, fuel used: 1 oak_planks, then 1 charcoal"))
                        .takenOn("Ranger will smelt all the " + k("charcoal") + " they can."),
                new Smelts("smelt_refused_at_the_start_says_no_taken_on_line",
                        "A smelt the owner orders that its first checks refuse (no furnace in reach) is heard as the"
                                + " refusal alone, with no \"will smelt\" line before it",
                        Map.of(Material.OAK_LOG, 3), false, FuelRule.withPlanksBeforeLogs(),
                        List.of(), "cannot smelt charcoal: they need a furnace within 8 blocks",
                        "cannot smelt " + k("charcoal") + ": they need a furnace within 8 blocks", "3 oak_log",
                        refused(ReasonCode.NOTHING_IN_REACH, "they need a furnace within 8 blocks"))
                        .refusedAtTheStart(),
                new Smelts("smelt_charcoal_owner_rule",
                        "With the fuel order exactly as the owner gave it, a log lights the furnace until the first"
                                + " charcoal is made",
                        Map.of(Material.OAK_LOG, 3), true, FuelRule.asTheOwnerGaveIt(),
                        List.of("oak_log", "charcoal"), "smelted 2 charcoal",
                        "smelted 2 \u00d7 " + k("charcoal") + ", fuel used: 1 \u00d7 " + k("oak_log") + ", then 1 \u00d7 " + k("charcoal"), "1 charcoal",
                        succeeded("smelted 2 charcoal, fuel used: 1 oak_log, then 1 charcoal")),
                new Smelts("smelt_kindling_first",
                        "Saplings are burnt before any log, and the first charcoal replaces them",
                        Map.of(Material.OAK_LOG, 2, Material.OAK_SAPLING, 2), true, FuelRule.withPlanksBeforeLogs(),
                        List.of("oak_sapling", "oak_sapling", "charcoal"), "smelted 2 charcoal",
                        "smelted 2 \u00d7 " + k("charcoal") + ", fuel used: 2 \u00d7 " + k("oak_sapling") + ", then 1 \u00d7 " + k("charcoal"), "1 charcoal",
                        succeeded("smelted 2 charcoal, fuel used: 2 oak_sapling, then 1 charcoal")),
                new Smelts("smelt_no_furnace",
                        "Smelting is refused when no furnace is in reach, and the pack is left as it was",
                        Map.of(Material.OAK_LOG, 3), false, FuelRule.withPlanksBeforeLogs(),
                        List.of(), "cannot smelt charcoal: they need a furnace within 8 blocks",
                        "cannot smelt " + k("charcoal") + ": they need a furnace within 8 blocks", "3 oak_log",
                        refused(ReasonCode.NOTHING_IN_REACH, "they need a furnace within 8 blocks")),
                new Smelts("smelt_single_log",
                        "One log cannot be both the fuel and the charcoal: it is refused and the log stays a log",
                        Map.of(Material.OAK_LOG, 1), true, FuelRule.withPlanksBeforeLogs(),
                        List.of(), "cannot smelt charcoal: they have no fuel left after 0 (they burn charcoal, saplings, leaf litter, planks and logs)",
                        "cannot smelt " + k("charcoal") + ": they have no fuel left after 0 (they burn charcoal, saplings, leaf litter, planks and logs)",
                        "1 oak_log",
                        refused(ReasonCode.OTHER, "they have no fuel left after 0 (they burn charcoal, saplings, leaf litter, planks and logs)")),
                new FullPackAfterCraftAndSmelt(),
                new NoWayToTheWorkplaces(),
                new NothingToSmeltThenFuelAlreadyIn(),
                new RequestMenuContents(),
                new RequestHandOverNeedsRoom(),
                new RequestChoiceOffTheList(),
                new RequestListRules());
    }

    // ---- shared ----

    /**
     * The ending a refusal hands back: its code by the item's rule (the Epic 0 design, S0.2.3: no room in the pack
     * {@code pack_full}, no table or furnace within reach {@code nothing_in_reach}, anything else {@code other}), its
     * reason as the owner is told it, and an empty tally.
     */
    private static ErrandEnding refused(ReasonCode code, String reason) {
        return new ErrandEnding(code, reason, "");
    }

    /** The ending a success hands back: {@code count_reached}, an empty reason, and what it did as the owner is told it. */
    private static ErrandEnding succeeded(String whatItDid) {
        return new ErrandEnding(ReasonCode.COUNT_REACHED, "", whatItDid);
    }

    static void give(DemoCompanion companion, Map<Material, Integer> items) {
        PackStore store = PackStore.of(companion.pack());
        items.forEach(store::add);
    }

    /** What the pack carries apart from the bread every demo companion starts with. */
    static String carried(DemoCompanion companion) {
        Stock stock = PackStore.of(companion.pack()).stock();
        stock.take(BREAD, Integer.MAX_VALUE);
        return stock.toString();
    }

    private static String describe(Map<Material, Integer> items) {
        Stock stock = new Stock();
        items.forEach((material, amount) -> stock.add(Items.id(material), amount));
        return stock.toString();
    }

    private static boolean saidLine(List<String> lines, String start) {
        return lines.stream().anyMatch(line -> line.startsWith(start));
    }

    /**
     * The owner was told one line, built here from the check's own log line: a refusal is that line after the name, with
     * a full stop; what was made starts the same and ends by telling the owner where to look.
     */
    private static boolean toldOnce(List<String> told, String expectedLine) {
        return toldThen(told, expectedLine, List.of());
    }

    /** As {@link #toldOnce}, and after that line exactly these: after a full pack, the owner's line. */
    private static boolean toldThen(List<String> told, String expectedLine, List<String> thenTold) {
        if (told.size() != 1 + thenTold.size() || !told.subList(1, told.size()).equals(thenTold)) {
            return false;
        }
        String line = told.getFirst();
        return expectedLine.startsWith("cannot ") ? line.equals("Ranger " + expectedLine + ".")
                : line.startsWith("Ranger " + expectedLine) && line.endsWith(". Look in their pack.");
    }

    /**
     * The lines after the taken-on line, which must come first; the lines as they are when none is expected. Null when the
     * line expected is not the first the owner heard.
     */
    private static List<String> afterTakenOn(List<String> told, String takenOnLine) {
        if (takenOnLine == null) {
            return told;
        }
        return !told.isEmpty() && told.getFirst().equals(takenOnLine) ? told.subList(1, told.size()) : null;
    }

    // ---- crafting ----

    /** Gives the companion a pack, asks for one item, and compares its last word and its pack with what is expected. */
    private static final class Crafts extends ScriptedCompanionCheck {
        private static final int TABLE_DX = 1;
        private static final int TABLE_DZ = 3;
        private final String id;
        private final String claim;
        private final Map<Material, Integer> given;
        private final boolean withTable;
        private final String wanted;
        private final int count;
        private final String expectedLine;
        /** The same line in the words the owner hears: item names as the game shows them, not ids. */
        private final String heard;
        private final String expectedPack;
        private final ErrandEnding expectedEnding;
        private final List<String> thenTold;
        private CraftErrand errand;
        private String takenOnLine;
        private boolean asOrder;
        private Block table;
        private int answeredAt;
        private double distanceToTable = -1.0;

        Crafts(String id, String claim, Map<Material, Integer> given, boolean withTable, String wanted, int count,
               String expectedLine, String heard, String expectedPack, ErrandEnding expectedEnding) {
            this(id, claim, given, withTable, wanted, count, expectedLine, heard, expectedPack, expectedEnding, List.of());
        }

        /** {@code thenTold}: the lines the owner hears after the refusal or the success, in order. */
        Crafts(String id, String claim, Map<Material, Integer> given, boolean withTable, String wanted, int count,
               String expectedLine, String heard, String expectedPack, ErrandEnding expectedEnding,
               List<String> thenTold) {
            this.id = id;
            this.claim = claim;
            this.given = given;
            this.withTable = withTable;
            this.wanted = wanted;
            this.count = count;
            this.expectedLine = expectedLine;
            this.heard = heard;
            this.expectedPack = expectedPack;
            this.expectedEnding = expectedEnding;
            this.thenTold = thenTold;
        }

        /** Gives the errand as the owner's order, as the typed word and the request screen do; the line is the first told. */
        Crafts takenOn(String line) {
            this.takenOnLine = line;
            this.asOrder = true;
            return this;
        }

        /** Gives the errand as the owner's order, one that is refused at the start: only the refusal is heard. */
        Crafts refusedAtTheStart() {
            this.asOrder = true;
            return this;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public String claim() {
            return claim;
        }

        @Override
        public int timeoutTicks() {
            return 300;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
            give(companion, given);
            if (withTable) {
                arena.block(TABLE_DX, 1, TABLE_DZ, Material.CRAFTING_TABLE);
                table = arena.world.getBlockAt((int) Math.floor(arena.x(TABLE_DX)), Arena.FLOOR_Y + 1,
                        (int) Math.floor(arena.z(TABLE_DZ)));
            }
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == ASK_AT) {
                errand = new CraftErrand(wanted, count, RecipeBook.ofServer());
                if (!asOrder) {
                    companion.start(errand);
                } else {
                    companion.take(errand);
                }
            }
            if (saidLine(fresh, "crafted") || saidLine(fresh, "cannot craft")) {
                answeredAt = tick;
                if (table != null) {
                    distanceToTable = FollowSteering.horizontalDistance(body().getLocation(), Workplaces.middleOf(table));
                }
            }
            if (!saidLine(fresh, "errand finished")) {
                return null;
            }
            String pack = carried(companion);
            boolean atTable = table == null || !expectedLine.startsWith("crafted")
                    || (distanceToTable >= 0.0 && distanceToTable <= Approach.WORK_DISTANCE);
            ErrandEnding ending = errand.ending();
            List<String> afterTheLine = afterTakenOn(owner.told(), takenOnLine);
            boolean pass = saidLine(said, expectedLine) && pack.equals(expectedPack)
                    && afterTheLine != null && toldThen(afterTheLine, heard, thenTold) && atTable && ending.equals(expectedEnding);
            String where = table == null ? "no crafting table in the arena"
                    : Checks.fmt("a crafting table %.1f blocks away, %.2f blocks from it when it answered",
                            FollowSteering.horizontalDistance(arena.at(OWNER_DX + 2.0, 0, 0), Workplaces.middleOf(table)),
                            distanceToTable);
            return verdict(pass, Checks.fmt("pack: %s; %s; asked for %d %s at tick %d, answered at tick %d; pack after:"
                            + " %s; owner told: %s; ending: %s; log: %s",
                    describe(given), where, count, wanted, ASK_AT, answeredAt, pack, owner.told(), ending, log()));
        }
    }

    // ---- fuel ----

    /** The fuel rule's order, first on bare kinds of fuel and then on game items sorted into those kinds. */
    private static final class FuelOrder implements Check {
        @Override
        public String id() {
            return "fuel_rule_order";
        }

        @Override
        public String claim() {
            return "Fuel is burnt in the owner's order: charcoal, then saplings and leaf litter, then planks, then logs;"
                    + " nothing else is burnt";
        }

        @Override
        public int timeoutTicks() {
            return 5;
        }

        @Override
        public void start(Arena arena) {
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            FuelRule owners = FuelRule.asTheOwnerGaveIt();
            FuelRule refined = FuelRule.withPlanksBeforeLogs();
            List<String> picks = new ArrayList<>();
            Set<FuelRule.Fuel> held = EnumSet.allOf(FuelRule.Fuel.class);
            while (!held.isEmpty()) {
                FuelRule.Fuel pick = owners.next(held).orElseThrow();
                picks.add(pick.name());
                held.remove(pick);
            }
            boolean kindsInOrder = picks.equals(List.of("CHARCOAL", "KINDLING", "PLANKS", "LOGS"))
                    && owners.next(Set.of()).isEmpty()
                    && refined.next(EnumSet.of(FuelRule.Fuel.LOGS, FuelRule.Fuel.KINDLING)).equals(Optional.of(FuelRule.Fuel.KINDLING));
            boolean planksRefinement = !owners.makesPlanksFirst(FuelRule.Fuel.LOGS) && refined.makesPlanksFirst(FuelRule.Fuel.LOGS)
                    && !refined.makesPlanksFirst(FuelRule.Fuel.PLANKS);

            Stock pack = new Stock();
            Map.of("coal", 5, "stick", 6, "crimson_planks", 2, "spruce_log", 2, "birch_planks", 1, "oak_sapling", 2,
                    "leaf_litter", 1, "charcoal", 1).forEach(pack::add);
            List<String> burnt = new ArrayList<>();
            for (Optional<FuelRule.Fuel> pick = refined.next(PackFuel.kindsIn(pack)); pick.isPresent();
                    pick = refined.next(PackFuel.kindsIn(pack))) {
                Material fuel = PackFuel.firstOf(pack, pick.get());
                pack.take(Items.id(fuel), 1);
                burnt.add(Items.id(fuel));
            }
            boolean itemsInOrder = burnt.equals(List.of("charcoal", "leaf_litter", "oak_sapling", "oak_sapling",
                    "birch_planks", "spruce_log", "spruce_log"));
            boolean restKept = pack.toString().equals("5 coal, 2 crimson_planks, 6 stick");
            return ScriptedCompanionCheck.verdict(kindsInOrder && planksRefinement && itemsInOrder && restKept,
                    Checks.fmt("kinds, one of each held: %s; none held: no fuel; a log is made into planks first: %b as the"
                                    + " owner gave it, %b with the proposed refinement; a pack of 1 charcoal, 1 leaf_litter,"
                                    + " 2 oak_sapling, 1 birch_planks, 2 spruce_log, 5 coal, 6 stick, 2 crimson_planks burnt"
                                    + " one piece at a time: %s; never burnt: %s",
                            picks, owners.makesPlanksFirst(FuelRule.Fuel.LOGS), refined.makesPlanksFirst(FuelRule.Fuel.LOGS),
                            burnt, pack));
        }
    }

    // ---- smelting ----

    /** Gives the companion a pack and, in most cases, a furnace, asks for charcoal, and reads the fuel it used. */
    private static final class Smelts extends ScriptedCompanionCheck {
        private static final int FURNACE_DX = 0;
        private static final int FURNACE_DZ = 2;
        private static final String FUEL_LINE = "fuel: 1 ";
        private static final int COOK_TICKS = 200;
        private static final int WALK_ALLOWANCE = 200;
        private final String id;
        private final String claim;
        private final Map<Material, Integer> given;
        private final boolean withFurnace;
        private final FuelRule rule;
        private final List<String> expectedFuel;
        private final String expectedLine;
        /** The same line in the words the owner hears: item names as the game shows them, not ids. */
        private final String heard;
        private final String expectedPack;
        private final List<String> fuel = new ArrayList<>();
        private final List<Integer> fuelTicks = new ArrayList<>();
        private final ErrandEnding expectedEnding;
        private Block furnace;
        private SmeltErrand errand;
        private String takenOnLine;
        private boolean asOrder;

        Smelts(String id, String claim, Map<Material, Integer> given, boolean withFurnace, FuelRule rule,
               List<String> expectedFuel, String expectedLine, String heard, String expectedPack,
               ErrandEnding expectedEnding) {
            this.id = id;
            this.claim = claim;
            this.given = given;
            this.withFurnace = withFurnace;
            this.rule = rule;
            this.expectedFuel = expectedFuel;
            this.expectedLine = expectedLine;
            this.heard = heard;
            this.expectedPack = expectedPack;
            this.expectedEnding = expectedEnding;
        }

        /** Gives the errand as the owner's order, as the typed word and the request screen do; the line is the first told. */
        Smelts takenOn(String line) {
            this.takenOnLine = line;
            this.asOrder = true;
            return this;
        }

        /** Gives the errand as the owner's order, one that is refused at the start: only the refusal is heard. */
        Smelts refusedAtTheStart() {
            this.asOrder = true;
            return this;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public String claim() {
            return claim;
        }

        /** Each item takes 200 ticks to cook, and the companion has to walk there first. */
        @Override
        public int timeoutTicks() {
            int items = given.values().stream().mapToInt(Integer::intValue).sum();
            return COOK_TICKS * items + WALK_ALLOWANCE;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
            give(companion, given);
            if (withFurnace) {
                arena.block(FURNACE_DX, 1, FURNACE_DZ, Material.FURNACE);
                furnace = arena.world.getBlockAt((int) Math.floor(arena.x(FURNACE_DX)), Arena.FLOOR_Y + 1,
                        (int) Math.floor(arena.z(FURNACE_DZ)));
            }
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == ASK_AT) {
                errand = new SmeltErrand("charcoal", SmeltErrand.ALL, RecipeBook.ofServer(), rule);
                if (!asOrder) {
                    companion.start(errand);
                } else {
                    companion.take(errand);
                }
            }
            for (String line : fresh) {
                if (line.startsWith(FUEL_LINE)) {
                    fuel.add(line.substring(FUEL_LINE.length()));
                    fuelTicks.add(tick);
                }
            }
            if (!saidLine(fresh, "errand finished")) {
                return null;
            }
            String pack = carried(companion);
            String left = furnace == null ? "no furnace in the arena" : "left in the furnace: " + leftIn(furnace);
            boolean furnaceEmptied = furnace == null || leftIn(furnace).startsWith("nothing");
            ErrandEnding ending = errand.ending();
            List<String> afterTheLine = afterTakenOn(owner.told(), takenOnLine);
            boolean pass = saidLine(said, expectedLine) && fuel.equals(expectedFuel) && pack.equals(expectedPack)
                    && furnaceEmptied && afterTheLine != null && toldOnce(afterTheLine, heard) && ending.equals(expectedEnding);
            return verdict(pass, Checks.fmt("pack: %s; asked for all the charcoal it can make at tick %d; fuel it put in:"
                            + " %s at ticks %s; finished at tick %d; pack after: %s; %s; owner told: %s; ending: %s; log: %s",
                    describe(given), ASK_AT, fuel, fuelTicks, tick, pack, left, owner.told(), ending, log()));
        }

        /** What is still in the furnace's three slots, and how long its fire has left. */
        static String leftIn(Block block) {
            Furnace state = (Furnace) block.getState(false);
            FurnaceInventory slots = state.getInventory();
            Stock inside = CompanionPack.stockOf(new ItemStack[] {slots.getSmelting(), slots.getFuel(), slots.getResult()});
            return (inside.isEmpty() ? "nothing" : inside.toString()) + ", fire burning for " + state.getBurnTime() + " more ticks";
        }
    }

    // ---- the full-pack rule reaches crafting and smelting ----

    /**
     * The owner's full-pack lines follow a crafting and a smelting refusal for want of room, through the one notice the
     * gathering errands use, with the same 30 minutes (the loop contract, W4: crafting and smelting count when the ending
     * is given the code {@code pack_full}; the Epic 0 design, decision 34 and S0.2.3). One companion, one visit: the craft's
     * full pack tells the long line, the smelt's after it the short one. How the set-up came to be: the pack is filled by
     * the check, created directly, with 34 stacks of cobblestone and a stack of oak logs beside the starting bread, so no
     * storage slot is empty; the furnace is a real one, placed by the check as the smelting checks place theirs; the
     * errands are given as the command gives them. Every line the owner hears is written out here, in order.
     */
    private static final class FullPackAfterCraftAndSmelt extends ScriptedCompanionCheck {
        private static final int FURNACE_DX = 0;
        private static final int FURNACE_DZ = 2;
        private static final List<String> TOLD = List.of(
                "Ranger cannot craft " + k("oak_planks") + ": their pack has no room for 4 \u00d7 " + k("oak_planks") + ".",
                LONG_FULL_PACK_LINE,
                "Ranger cannot smelt " + k("charcoal") + ": their pack has no room; the rest is in the furnace.",
                SHORT_FULL_PACK_LINE);
        private Block furnace;
        private int finished;
        private String packAfterTheCraft = "";
        private CraftErrand craft;
        private SmeltErrand smelt;

        @Override
        public String id() {
            return "craft_and_smelt_full_pack_lines";
        }

        @Override
        public String claim() {
            return "With no room in the pack, a craft's refusal is followed by the owner's long full-pack line, and a smelt's"
                    + " refusal after it, its first charcoal left in the furnace, by the short one: the same notice and the same"
                    + " 30 minutes as gathering";
        }

        /** The walk to the furnace, then one log cooking for 200 ticks (the game's furnace time), and room to spare. */
        @Override
        public int timeoutTicks() {
            return 700;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
            give(companion, Map.of(Material.COBBLESTONE, 34 * 64, Material.OAK_LOG, 64));
            arena.block(FURNACE_DX, 1, FURNACE_DZ, Material.FURNACE);
            furnace = arena.world.getBlockAt((int) Math.floor(arena.x(FURNACE_DX)), Arena.FLOOR_Y + 1,
                    (int) Math.floor(arena.z(FURNACE_DZ)));
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == ASK_AT) {
                craft = new CraftErrand("oak_planks", 4, RecipeBook.ofServer());
                companion.start(craft);
            }
            if (!saidLine(fresh, "errand finished")) {
                return null;
            }
            finished++;
            if (finished == 1) {
                packAfterTheCraft = carried(companion);
                smelt = new SmeltErrand("charcoal", 2, RecipeBook.ofServer(), FuelRule.asTheOwnerGaveIt());
                companion.start(smelt);
                return null;
            }
            String inFurnace = Smelts.leftIn(furnace);
            boolean pass = owner.told().equals(TOLD) && packAfterTheCraft.equals("2176 cobblestone, 64 oak_log")
                    && inFurnace.contains("1 charcoal")
                    && craft.ending().equals(refused(ReasonCode.PACK_FULL, "their pack has no room for 4 oak_planks"))
                    && smelt.ending().equals(refused(ReasonCode.PACK_FULL, "their pack has no room; the rest is in the furnace"));
            return verdict(pass, Checks.fmt("owner told, in order: %s; pack after the craft: %s; left in the furnace: %s;"
                    + " endings: %s, %s; log: %s", owner.told(), packAfterTheCraft, inFurnace, craft.ending(), smelt.ending(),
                    log()));
        }
    }

    // ---- a way that is shut, and a furnace that needs no fuel of theirs ----

    /**
     * Two errands one after the other, for a companion in a small staged scene. Every block the scene places is
     * written down in a {@link PutBack} first, and put back when the check ends, by verdict, timeout or throw.
     */
    private abstract static class TwoErrands extends ScriptedCompanionCheck {
        final PutBack placed = new PutBack();
        private int finished;

        abstract Errand first();

        abstract Errand second();

        /** The verdict, taken when both errands have ended. */
        abstract Outcome judge(Arena arena);

        final Block place(Arena arena, int dx, int dy, int dz, Material material) {
            Block block = arena.world.getBlockAt((int) Math.floor(arena.x(dx)), Arena.FLOOR_Y + dy,
                    (int) Math.floor(arena.z(dz)));
            placed.record(block).setType(material);
            return block;
        }

        @Override
        final Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == ASK_AT) {
                companion.start(first());
            }
            if (!saidLine(fresh, "errand finished")) {
                return null;
            }
            finished++;
            if (finished == 1) {
                companion.start(second());
                return null;
            }
            Outcome outcome = judge(arena);
            placed.putBack();
            return outcome;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            placed.putBack();
            return Outcome.fail(Checks.fmt("timed out with %d of 2 errands ended; owner told: %s; log: %s", finished,
                    owner.told(), log()));
        }

        @Override
        public void onThrow(Arena arena) {
            placed.putBack();
        }
    }

    /**
     * A crafting table and a furnace behind a wall four blocks high, which the companion walks straight at and cannot
     * cross. Asserted: the words of both refusals and what the pack holds after them. The scene is laid out for walks
     * that last {@link Approach#MOST_WALKING_TICKS} ticks; how long they lasted is not asserted.
     */
    private static final class NoWayToTheWorkplaces extends TwoErrands {
        private static final int WALL_DX = -2;
        private static final int WALL_HALF_WIDTH = 3;
        private static final int WALL_HEIGHT = 4;
        private static final Map<Material, Integer> GIVEN =
                Map.of(Material.OAK_PLANKS, 3, Material.STICK, 2, Material.OAK_LOG, 3);
        private static final String CRAFT_REASON = "they cannot get to the crafting table";
        private static final String SMELT_REASON = "they cannot get to the furnace";
        /** Ticks each errand is allowed besides its walk: the first one decides, the last one tells the owner. */
        private static final int ENDING_ALLOWANCE = 20;
        private CraftErrand craft;
        private SmeltErrand smelt;

        @Override
        public String id() {
            return "craft_and_smelt_no_way_to_the_workplace";
        }

        @Override
        public String claim() {
            return "With a wall before a crafting table and a furnace, the craft is refused with \"they cannot get to"
                    + " the crafting table\" and the smelt with \"they cannot get to the furnace\", and the pack holds"
                    + " as much of each item as before (bread apart)";
        }

        /** The two walks one after the other, each at most the walk's limit, and a few ticks for each to end. */
        @Override
        public int timeoutTicks() {
            return ASK_AT + 2 * (Approach.MOST_WALKING_TICKS + ENDING_ALLOWANCE);
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
            give(companion, GIVEN);
            for (int dz = -WALL_HALF_WIDTH; dz <= WALL_HALF_WIDTH; dz++) {
                for (int dy = 1; dy <= WALL_HEIGHT; dy++) {
                    place(arena, WALL_DX, dy, dz, Material.STONE);
                }
            }
            place(arena, 1, 1, 0, Material.CRAFTING_TABLE);
            place(arena, 1, 1, 2, Material.FURNACE);
        }

        @Override
        Errand first() {
            craft = new CraftErrand("wooden_pickaxe", 1, RecipeBook.ofServer());
            return craft;
        }

        @Override
        Errand second() {
            smelt = new SmeltErrand("charcoal", SmeltErrand.ALL, RecipeBook.ofServer(),
                    FuelRule.withPlanksBeforeLogs());
            return smelt;
        }

        @Override
        Outcome judge(Arena arena) {
            String pack = carried(companion);
            List<String> told = List.of("Ranger cannot craft " + k("wooden_pickaxe") + ": " + CRAFT_REASON + ".",
                    "Ranger cannot smelt " + k("charcoal") + ": " + SMELT_REASON + ".");
            boolean pass = said.contains("cannot craft wooden_pickaxe: " + CRAFT_REASON)
                    && said.contains("cannot smelt charcoal: " + SMELT_REASON) && owner.told().equals(told)
                    && craft.ending().equals(refused(ReasonCode.OTHER, CRAFT_REASON))
                    && smelt.ending().equals(refused(ReasonCode.OTHER, SMELT_REASON))
                    && pack.equals(describe(GIVEN));
            return verdict(pass, Checks.fmt("pack: %s; a wall at offset %d, a table and a furnace beyond it;"
                            + " owner told: %s; endings: %s, %s; pack after: %s; log: %s",
                    describe(GIVEN), WALL_DX, owner.told(), craft.ending(), smelt.ending(), pack, log()));
        }
    }

    /**
     * A smelt for an item nothing in the pack smelts into, refused at once with no furnace needed; then a smelt in a
     * furnace that already holds a piece of coal, so that the companion puts in no fuel of their own.
     */
    private static final class NothingToSmeltThenFuelAlreadyIn extends TwoErrands {
        private static final Map<Material, Integer> GIVEN = Map.of(Material.OAK_LOG, 1);
        private static final String REFUSAL = "they hold nothing that smelts into it (cod)";
        private static final String TALLY = "smelted 1 charcoal, fuel used: none of their own";
        private static final String TALLY_HEARD = "smelted 1 \u00d7 " + k("charcoal") + ", fuel used: none of their own";
        private static final String REFUSAL_HEARD = "they hold nothing that smelts into it (" + k("cod") + ")";
        private SmeltErrand nothing;
        private SmeltErrand fuelled;
        private Block furnace;

        @Override
        public String id() {
            return "smelt_nothing_to_smelt_and_fuel_already_in";
        }

        @Override
        public String claim() {
            return "A smelt for cooked_cod from a pack with no cod says \"they hold nothing that smelts into it\" and"
                    + " what would; a smelt in a furnace already holding coal ends \"fuel used: none of their own\"";
        }

        /** The walk to the furnace, then one log cooking for the game's 200 ticks. */
        @Override
        public int timeoutTicks() {
            return ASK_AT + Smelts.WALK_ALLOWANCE + Smelts.COOK_TICKS * GIVEN.get(Material.OAK_LOG);
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
            give(companion, GIVEN);
            furnace = place(arena, 0, 1, 2, Material.FURNACE);
            ((Furnace) furnace.getState(false)).getInventory().setFuel(new ItemStack(Material.COAL));
        }

        @Override
        Errand first() {
            nothing = new SmeltErrand("cooked_cod", SmeltErrand.ALL, RecipeBook.ofServer(),
                    FuelRule.withPlanksBeforeLogs());
            return nothing;
        }

        @Override
        Errand second() {
            fuelled = new SmeltErrand("charcoal", SmeltErrand.ALL, RecipeBook.ofServer(),
                    FuelRule.withPlanksBeforeLogs());
            return fuelled;
        }

        @Override
        Outcome judge(Arena arena) {
            String pack = carried(companion);
            String left = Smelts.leftIn(furnace);
            List<String> told = List.of("Ranger cannot smelt " + k("cooked_cod") + ": " + REFUSAL_HEARD + ".",
                    "Ranger " + TALLY_HEARD + ". Look in their pack.");
            boolean pass = said.contains("cannot smelt cooked_cod: " + REFUSAL) && said.contains(TALLY)
                    && timesSaid("fuel: ") == 0 && owner.told().equals(told)
                    && nothing.ending().equals(refused(ReasonCode.OTHER, REFUSAL))
                    && fuelled.ending().equals(succeeded(TALLY)) && pack.equals("1 charcoal")
                    && left.startsWith("nothing");
            return verdict(pass, Checks.fmt("pack: %s; a furnace holding 1 coal; owner told: %s; endings: %s, %s;"
                            + " fuel the companion put in: %d; pack after: %s; left in the furnace: %s; log: %s",
                    describe(GIVEN), owner.told(), nothing.ending(), fuelled.ending(), timesSaid("fuel: "), pack, left,
                    log()));
        }
    }

    // ---- the request screen ----

    /**
     * The request list for a known pack and a known owner, as the trade list a client is sent; then what
     * choosing a line and handing items over do. The trade slots are stood in for by a plain inventory.
     */
    private static final class RequestMenuContents extends ScriptedCompanionCheck {
        private static final int HAND_OVER_AT = ASK_AT + 5;
        private static final int VERDICT_AT = HAND_OVER_AT + 5;
        private String trades;
        private boolean listAsExpected;
        private boolean handOverLineNeedsItems;
        private boolean refusedWithoutItems;
        private boolean planksMade;
        private String tradeSlotsAfter;

        @Override
        public String id() {
            return "request_menu";
        }

        @Override
        public String claim() {
            return "The request screen lists what the pack can make and what it could make with the owner's items;"
                    + " choosing a line, or handing the items over, makes it";
        }

        @Override
        public int timeoutTicks() {
            return VERDICT_AT + 10;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
            give(companion, Map.of(Material.OAK_LOG, 2));
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == ASK_AT) {
                RequestMenu menu = menu();
                trades = describe(menu.newMerchant().getRecipes());
                listAsExpected = trades.equals("4 oak_planks for 1 oak_log | 2 charcoal for 2 oak_log | 4 torch for 1 coal + 1 stick");
                handOverLineNeedsItems = menu.choose(2).isEmpty();
                companion.start(menu.choose(0).orElseThrow());
            }
            if (tick == HAND_OVER_AT) {
                planksMade = carried(companion).equals("1 oak_log, 4 oak_planks");
                RequestMenu menu = menu();
                Inventory tradeSlots = Bukkit.createInventory(null, 9);
                refusedWithoutItems = menu.handOver(Material.TORCH, tradeSlots, companion.pack())
                        instanceof RequestMenu.HandOver.Refused;
                tradeSlots.setItem(0, new ItemStack(Material.COAL, 1));
                tradeSlots.setItem(1, new ItemStack(Material.STICK, 5));
                if (menu.handOver(Material.TORCH, tradeSlots, companion.pack()) instanceof RequestMenu.HandOver.Accepted accepted) {
                    companion.start(accepted.errand());
                }
                tradeSlotsAfter = CompanionPack.stockOf(tradeSlots.getContents()).toString();
            }
            if (tick < VERDICT_AT) {
                return null;
            }
            String pack = carried(companion);
            boolean pass = listAsExpected && handOverLineNeedsItems && planksMade && refusedWithoutItems
                    && tradeSlotsAfter.equals("4 stick") && pack.equals("1 oak_log, 4 oak_planks, 4 torch");
            return verdict(pass, Checks.fmt("pack: 2 oak_log; owner carries 1 coal, 1 stick; trade list: %s; choosing the"
                            + " torch line alone starts nothing: %b; choosing the planks line made the planks: %b; a click"
                            + " on the torch result with empty trade slots starts nothing: %b; with 1 coal and 5 stick in"
                            + " the trade slots, left there afterwards: %s; pack after: %s; log: %s",
                    trades, handOverLineNeedsItems, planksMade, refusedWithoutItems, tradeSlotsAfter, pack, log()));
        }

        private RequestMenu menu() {
            Stock ownerCarries = new Stock();
            ownerCarries.add("coal", 1);
            ownerCarries.add("stick", 1);
            return RequestMenu.of(companion.name(), companion.pack(), ownerCarries, RecipeBook.ofServer());
        }

        private static String describe(List<MerchantRecipe> trades) {
            List<String> lines = new ArrayList<>();
            for (MerchantRecipe trade : trades) {
                List<String> price = trade.getIngredients().stream()
                        .map(item -> item.getAmount() + " " + Items.id(item.getType()))
                        .toList();
                lines.add(trade.getResult().getAmount() + " " + Items.id(trade.getResult().getType())
                        + " for " + String.join(" + ", price));
            }
            return String.join(" | ", lines);
        }
    }

    /**
     * A hand-over the pack cannot hold as it is. A named item does not stack with plain ones of its kind, so
     * it needs a slot of its own where a plain one would have gone onto a stack.
     */
    private static final class RequestHandOverNeedsRoom extends ScriptedCompanionCheck {
        private static final String NAME_ON_ITEM = "Heirloom";
        private static final int SLOTS_OF_COBBLESTONE = 34;

        @Override
        public String id() {
            return "request_hand_over_needs_room";
        }

        @Override
        public String claim() {
            return "A named item handed over on the request screen is refused with the reason while the pack has no free"
                    + " slot for it, and stays in the trade slot; with a free slot it arrives in the pack with its name";
        }

        @Override
        public int timeoutTicks() {
            return ASK_AT + 10;
        }

        /** With the bread it starts with, that fills every slot: 34 of cobblestone, 1 of bread, 1 with a single plank. */
        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
            give(companion, Map.of(Material.COBBLESTONE, SLOTS_OF_COBBLESTONE * 64, Material.OAK_PLANKS, 1));
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick < ASK_AT) {
                return null;
            }
            Inventory tradeSlots = Bukkit.createInventory(null, 9);
            tradeSlots.setItem(0, namedPlank());
            String packBefore = carried(companion);

            RequestMenu.HandOver whileFull = menu().handOver(Material.STICK, tradeSlots, companion.pack());
            String answer = whileFull instanceof RequestMenu.HandOver.Refused refused ? refused.why() : "accepted";
            boolean keptInSlot = isNamed(tradeSlots.getItem(0));
            boolean packUntouched = carried(companion).equals(packBefore) && namedInPack() == 0;

            PackStore.of(companion.pack()).take(Material.COBBLESTONE, 64);
            RequestMenu.HandOver withRoom = menu().handOver(Material.STICK, tradeSlots, companion.pack());
            boolean accepted = withRoom instanceof RequestMenu.HandOver.Accepted;
            boolean slotEmptied = Items.isNothing(tradeSlots.getItem(0));

            boolean pass = answer.equals("Ranger has no room in their pack for 1 oak_planks. Nothing was taken.") && keptInSlot && packUntouched
                    && accepted && slotEmptied && namedInPack() == 1;
            return verdict(pass, Checks.fmt("pack full (%s), owner hands over 1 named oak_planks for sticks; answer: \"%s\";"
                            + " still in the trade slot with its name: %b; pack as it was: %b; with one slot freed,"
                            + " accepted: %b, trade slot emptied: %b, named planks in the pack: %d",
                    packBefore, answer, keptInSlot, packUntouched, accepted, slotEmptied, namedInPack()));
        }

        private RequestMenu menu() {
            Stock ownerCarries = new Stock();
            ownerCarries.add("oak_planks", 1);
            return RequestMenu.of(companion.name(), companion.pack(), ownerCarries, RecipeBook.ofServer());
        }

        private static ItemStack namedPlank() {
            ItemStack plank = new ItemStack(Material.OAK_PLANKS);
            plank.editMeta(meta -> meta.customName(Component.text(NAME_ON_ITEM)));
            return plank;
        }

        private static boolean isNamed(ItemStack item) {
            return !Items.isNothing(item) && item.getItemMeta().hasCustomName();
        }

        private int namedInPack() {
            int named = 0;
            for (ItemStack item : companion.pack().getInventory().getContents()) {
                named += isNamed(item) && item.getType() == Material.OAK_PLANKS ? item.getAmount() : 0;
            }
            return named;
        }
    }

    /** The line a client says it chose is a number from outside: one that is not on the list must do nothing. */
    private static final class RequestChoiceOffTheList extends ScriptedCompanionCheck {
        @Override
        public String id() {
            return "request_choice_off_the_list";
        }

        @Override
        public String claim() {
            return "Choosing a line that is not on the request list, below the first or past the last, starts nothing and "
                    + "throws nothing";
        }

        @Override
        public int timeoutTicks() {
            return ASK_AT + 10;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
            give(companion, Map.of(Material.OAK_LOG, 2));
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick < ASK_AT) {
                return null;
            }
            RequestMenu menu = RequestMenu.of(companion.name(), companion.pack(), new Stock(), RecipeBook.ofServer());
            int lines = menu.offers().size();
            boolean belowTheFirst = menu.choose(-1).isEmpty();
            boolean pastTheLast = menu.choose(lines).isEmpty() && menu.choose(Integer.MAX_VALUE).isEmpty();
            boolean onTheList = menu.choose(0).isPresent();
            return verdict(lines > 0 && belowTheFirst && pastTheLast && onTheList,
                    Checks.fmt("a list of %d lines: line -1 starts nothing: %b; line %d and the largest number start nothing: %b;"
                            + " line 0 is an errand: %b", lines, belowTheFirst, lines, pastTheLast, onTheList));
        }
    }

    /** The listing rules that a trade line cannot show by itself: three kinds of ingredient, two trade slots, room. */
    private static final class RequestListRules implements Check {
        private static final String WANTED = "fermented_spider_eye";

        @Override
        public String id() {
            return "request_list_rules";
        }

        @Override
        public String claim() {
            return "A recipe with three kinds of ingredient is listed with all three in its tooltip; the owner can hand"
                    + " over two kinds at most, and only what the pack has room for";
        }

        @Override
        public int timeoutTicks() {
            return 5;
        }

        @Override
        public void start(Arena arena) {
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            Stock all = stock("brown_mushroom", "spider_eye", "sugar");
            Stock sugar = stock("sugar");
            Stock others = stock("brown_mushroom", "spider_eye");

            List<RequestList.Offer> fromPack = list(all, new Stock(), true);
            List<String> tooltip = fromPack.size() == 1 ? RequestMenu.tooltip("Ranger", fromPack.getFirst()) : List.of();
            boolean threeKindsListed = fromPack.size() == 1 && fromPack.getFirst().makes().equals(WANTED)
                    && tooltip.getFirst().equals("Uses from Ranger's pack: 1 brown_mushroom, 1 spider_eye, 1 sugar");
            List<RequestList.Offer> threeFromOwner = list(new Stock(), all, true);
            List<RequestList.Offer> twoFromOwner = list(sugar, others, true);
            boolean twoKindsHandedOver = threeFromOwner.isEmpty() && twoFromOwner.size() == 1
                    && twoFromOwner.getFirst().fromOwner().toString().equals("1 brown_mushroom, 1 spider_eye")
                    && twoFromOwner.getFirst().fromPack().toString().equals("1 sugar");
            List<RequestList.Offer> noRoom = list(sugar, others, false);
            return ScriptedCompanionCheck.verdict(threeKindsListed && twoKindsHandedOver && noRoom.isEmpty(),
                    Checks.fmt("%s, three kinds of ingredient. All three in the pack: %d line, tooltip %s. All three with"
                                    + " the owner: %d lines. Sugar in the pack and two with the owner: %d line, tooltip %s."
                                    + " The same with no room in the pack: %d lines.",
                            WANTED, fromPack.size(), tooltip, threeFromOwner.size(), twoFromOwner.size(),
                            twoFromOwner.isEmpty() ? List.of() : RequestMenu.tooltip("Ranger", twoFromOwner.getFirst()), noRoom.size()));
        }

        private static List<RequestList.Offer> list(Stock pack, Stock owner, boolean packHasRoom) {
            RecipeBook book = RecipeBook.ofServer();
            return RequestList.of(book.allFormulas(), book.allSmeltings(), pack, owner, items -> packHasRoom);
        }

        private static Stock stock(String... ids) {
            Stock stock = new Stock();
            for (String id : ids) {
                stock.add(id, 1);
            }
            return stock;
        }
    }
}
