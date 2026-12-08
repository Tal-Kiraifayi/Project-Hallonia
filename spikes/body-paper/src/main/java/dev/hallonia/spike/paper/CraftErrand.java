package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.CraftPlan;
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
    private final String wanted;
    private final int count;
    private final RecipeBook book;
    private Approach table;
    private boolean decided;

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
        }
        if (table == null) {
            return craft(worker);
        }
        return switch (table.tick(worker)) {
            case WALKING -> true;
            case THERE -> craft(worker);
            case GONE -> refuse(worker, "the crafting table is gone");
            case NO_WAY -> refuse(worker, "they cannot get to the crafting table");
        };
    }

    /** Refuses at once what cannot be made, before any walking. Returns false if it refused. */
    private boolean decide(Worker worker) {
        PackStore store = PackStore.of(worker.pack());
        CraftPlan plan = book.planner().plan(wanted, count, store.stock());
        String refusal = PackCrafter.refusalFor(plan, store, worker.body().getWorld());
        if (refusal != null) {
            return refuse(worker, refusal);
        }
        if (!plan.needsTable()) {
            return true;
        }
        Block nearest = Workplaces.nearest(worker.body().getLocation(), Material.CRAFTING_TABLE);
        if (nearest == null) {
            return refuse(worker, "they need a crafting table within " + Workplaces.SEARCH_RADIUS + " blocks");
        }
        table = new Approach(nearest);
        worker.say().accept("going to a crafting table for " + wanted);
        return true;
    }

    /** Plans again from what the pack holds now, since its owner may have changed it during the walk. */
    private boolean craft(Worker worker) {
        PackStore store = PackStore.of(worker.pack());
        CraftPlan plan = book.planner().plan(wanted, count, store.stock());
        String refusal = PackCrafter.craft(plan, store, worker.body().getWorld());
        if (refusal != null) {
            return refuse(worker, refusal);
        }
        worker.body().swingMainHand();
        for (CraftPlan.Step step : plan.steps().subList(0, plan.steps().size() - 1)) {
            worker.say().accept("crafted " + made(step) + " on the way to " + wanted);
        }
        Report.done(worker, "crafted " + made(plan.steps().getLast()));
        return false;
    }

    private static String made(CraftPlan.Step step) {
        String where = step.formula().needsTable() ? " at the crafting table" : "";
        return step.made() + " " + step.formula().makes() + " from " + step.uses() + where;
    }

    private boolean refuse(Worker worker, String reason) {
        return Report.refuse(worker, "craft " + wanted, reason);
    }
}
