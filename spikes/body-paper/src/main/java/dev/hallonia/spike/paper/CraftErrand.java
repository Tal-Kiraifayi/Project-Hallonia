package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.CraftPlan;
import dev.hallonia.spike.core.ItemLine;
import dev.hallonia.spike.core.WorkLines;
import dev.hallonia.spike.paper.errand.Approach;
import dev.hallonia.spike.paper.pack.PackStore;
import dev.hallonia.spike.paper.work.Errand;
import dev.hallonia.spike.paper.work.ErrandEnding;
import dev.hallonia.spike.paper.work.Report;
import dev.hallonia.spike.paper.work.Worker;
import dev.hallonia.spike.paper.world.Workplaces;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import org.bukkit.Material;
import org.bukkit.block.Block;

/**
 * Makes an item from what the pack holds. A recipe that fits a player's own 2 by 2 grid is made on the
 * spot. A larger one is made at a crafting table that is already in the world: the companion walks to the
 * nearest one in reach first. Whatever is missing on the way (planks for sticks) is crafted first.
 *
 * <p>It refuses, in its log and to its owner, when an ingredient is missing, when the pack has no room for
 * what would be made, or when a table is needed and none is near. A refusal changes nothing in the pack.
 */
final class CraftErrand implements Errand {
    /** How a crafting errand ends: once, by name, each with its code in {@link StopReasons}. */
    enum Ending {
        /** What was asked for is made. */
        CRAFTED,
        /** The planner found no way to it: no crafting recipe makes it, or the pack lacks an ingredient. */
        CANNOT_PLAN,
        /** The game made nothing from the grid laid out to the recipe. */
        GAME_MAKES_NOTHING,
        /** An ingredient the plan counted on was no longer in the pack. */
        INGREDIENT_GONE,
        /** The pack has no room for what would be made. */
        NO_ROOM,
        /** A crafting table is needed and none is within reach. */
        NO_TABLE_IN_REACH,
        /** The crafting table they walked to is gone. */
        TABLE_GONE,
        /** They cannot get to the crafting table. */
        NO_WAY_TO_TABLE
    }

    private final String wanted;
    private final int count;
    private final RecipeBook book;
    private Approach table;
    private boolean decided;
    private final TakenOnAnnouncement announcement = new TakenOnAnnouncement();
    /** Set when it ends; null until then. */
    private ErrandEnding ending;

    /** {@code count} is how many are wanted; a recipe that makes several at once may make more. */
    CraftErrand(String wanted, int count, RecipeBook book) {
        this.wanted = wanted;
        this.count = count;
        this.book = book;
    }

    @Override
    public String name() {
        return "craft " + count + " " + wanted;
    }

    @Override
    public String orderWord() {
        return "craft";
    }

    /** The item's game id and how many are wanted. */
    @Override
    public Map<String, Object> arguments() {
        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put("item", wanted);
        arguments.put("count", count);
        return arguments;
    }

    @Override
    public void tellWhenChecksPass(String companionName, Consumer<ItemLine> tell) {
        announcement.expect(() -> tell.accept(WorkLines.willCraft(companionName, wanted, count)));
    }

    @Override
    public String doing() {
        return "crafting " + count + " " + wanted;
    }

    @Override
    public boolean tick(Worker worker) {
        if (!decided) {
            decided = true;
            if (!decide(worker)) {
                return false;
            }
            announcement.checksPassed();
        }
        if (table == null) {
            return craft(worker);
        }
        return switch (table.tick(worker)) {
            case WALKING -> true;
            case THERE -> craft(worker);
            case GONE -> refuse(worker, Ending.TABLE_GONE, "the crafting table is gone");
            case NO_WAY -> refuse(worker, Ending.NO_WAY_TO_TABLE, "they cannot get to the crafting table");
        };
    }

    @Override
    public ErrandEnding ending() {
        return Objects.requireNonNull(ending, "asked how it ended before it ended");
    }

    /** Refuses at once what cannot be made, before any walking. Returns false if it refused. */
    private boolean decide(Worker worker) {
        PackStore store = PackStore.of(worker.pack());
        CraftPlan plan = book.planner().plan(wanted, count, store.stock());
        Optional<PackCrafter.Refusal> refusal = PackCrafter.refusalFor(plan, store, worker.body().getWorld());
        if (refusal.isPresent()) {
            return refuse(worker, refusal.get());
        }
        if (!plan.needsTable()) {
            return true;
        }
        Block nearest = Workplaces.nearest(worker.body().getLocation(), Material.CRAFTING_TABLE);
        if (nearest == null) {
            return refuse(worker, Ending.NO_TABLE_IN_REACH,
                    "they need a crafting table within " + Workplaces.SEARCH_RADIUS + " blocks");
        }
        table = new Approach(nearest);
        worker.say().accept("going to a crafting table for " + wanted);
        return true;
    }

    /** Plans again from what the pack holds now, since its owner may have changed it during the walk. */
    private boolean craft(Worker worker) {
        PackStore store = PackStore.of(worker.pack());
        CraftPlan plan = book.planner().plan(wanted, count, store.stock());
        Optional<PackCrafter.Refusal> refusal = PackCrafter.craft(plan, store, worker.body().getWorld());
        if (refusal.isPresent()) {
            return refuse(worker, refusal.get());
        }
        worker.body().swingMainHand();
        for (CraftPlan.Step step : plan.steps().subList(0, plan.steps().size() - 1)) {
            worker.say().accept("crafted " + made(step) + " on the way to " + wanted);
        }
        ending = Report.done(worker, StopReasons.of(Ending.CRAFTED), "crafted " + made(plan.steps().getLast()),
                ItemLine.of("crafted ").line(madeLine(plan.steps().getLast())));
        return false;
    }

    private static ItemLine madeLine(CraftPlan.Step step) {
        String where = step.formula().needsTable() ? " at the crafting table" : "";
        return ItemLine.of("").count(step.made(), step.formula().makes()).then(" from ").stock(step.uses()).then(where);
    }

    private static String made(CraftPlan.Step step) {
        String where = step.formula().needsTable() ? " at the crafting table" : "";
        return step.made() + " " + step.formula().makes() + " from " + step.uses() + where;
    }

    private boolean refuse(Worker worker, PackCrafter.Refusal refusal) {
        return refuse(worker, refusal.ending(), refusal.reason(), refusal.reasonForPlayer());
    }

    /** Tells the owner why, and keeps that as its ending. Always returns false: the errand is over. */
    private boolean refuse(Worker worker, Ending why, String reason) {
        return refuse(worker, why, reason, ItemLine.of(reason));
    }

    private boolean refuse(Worker worker, Ending why, String reason, ItemLine reasonLine) {
        ending = Report.refuse(worker, "craft " + wanted, ItemLine.of("craft ").item(wanted), StopReasons.of(why),
                reason, reasonLine);
        return false;
    }
}
