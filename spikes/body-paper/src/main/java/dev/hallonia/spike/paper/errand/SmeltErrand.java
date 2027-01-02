package dev.hallonia.spike.paper.errand;

import dev.hallonia.spike.core.ArrivalAsk;
import dev.hallonia.spike.core.CraftPlan;
import dev.hallonia.spike.core.ItemLine;
import dev.hallonia.spike.core.Formula;
import dev.hallonia.spike.core.FuelRule;
import dev.hallonia.spike.core.PutBack;
import dev.hallonia.spike.core.Smelting;
import dev.hallonia.spike.core.SmeltingGone;
import dev.hallonia.spike.core.WorkLines;
import dev.hallonia.spike.core.Stock;
import dev.hallonia.spike.core.TypedWord;
import dev.hallonia.spike.paper.items.ItemPlaces;
import dev.hallonia.spike.paper.items.Items;
import dev.hallonia.spike.paper.owner.ProtectedPlaces;
import dev.hallonia.spike.paper.pack.CompanionPack;
import dev.hallonia.spike.paper.pack.PackFuel;
import dev.hallonia.spike.paper.pack.PackStore;
import dev.hallonia.spike.paper.work.Errand;
import dev.hallonia.spike.paper.work.ErrandEnding;
import dev.hallonia.spike.paper.work.Report;
import dev.hallonia.spike.paper.work.Toolbelt;
import dev.hallonia.spike.paper.work.Worker;
import dev.hallonia.spike.paper.world.LoadedColumn;
import dev.hallonia.spike.paper.world.Workplaces;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.Furnace;
import org.bukkit.inventory.FurnaceInventory;
import org.bukkit.inventory.ItemStack;

/**
 * Smelts what the pack holds in a furnace that is already in the world. The companion walks to the nearest
 * one in reach, puts in what is to be cooked, feeds the fire, and takes out what is done until nothing is
 * left to cook. The furnace is the game's own, so the cooking, its timing and the fuel values are the
 * game's; anyone can open that furnace and add to it while the companion works.
 *
 * <p>Fuel goes in one piece at a time, as the fire is about to go out, and the {@link FuelRule} is asked
 * afresh for every piece. That is how "logs until the first charcoal is made" comes about: once the first
 * charcoal is out of the furnace and in the pack, it is the next piece of fuel.
 *
 * <p>A fight, a meal or its owner's bedtime leaves the furnace running on what is in it. If the errand is
 * ended early, what is in the furnace stays there.
 *
 * @platform.paper furnace: The block's state as org.bukkit.block.Furnace: getInventory() for the three live
 *     slots and getBurnTime() for how long the fire has left. Tested. Every move between the pack and a slot is
 *     two writes, the pack's and the slot's; if either throws, the pack is put back slot for slot as it was
 *     ({@link PackStore#move}), names included, so an item is in one place.
 *     Read in the code and staged with a stand-in slot; never seen in play.
 * @platform.neoforge furnace: The AbstractFurnaceBlockEntity at the block: getItem and setItem on slots 0 to
 *     2. Its remaining burn time is not public, so it needs an access transformer or the menu's data. Not built.
 * @platform.both furnace-experience: Taking the result out through the block's inventory gives no
 *     experience; the game hands that out when a player takes from the result slot. Read from code.
 */
public final class SmeltErrand implements Errand {
    /** Log lines start or end with these; the headless checks match by them. */
    public static final String FUEL_PREFIX = "fuel: ";
    public static final String PUT_PREFIX = "put ";
    public static final String IN_THE_FURNACE = " in the furnace";

    /** How a smelting errand ends: once, by name, each with its code in {@link StopReasons}. */
    enum Ending {
        /** Nothing is left to cook: what they could smelt is in their pack. */
        SMELTED,
        /** No furnace recipe makes what was asked for. */
        NOTHING_SMELTS_INTO_IT,
        /** The pack holds nothing that smelts into it. */
        NOTHING_TO_SMELT,
        /** No furnace is within reach. */
        NO_FURNACE_IN_REACH,
        /** The furnace they walked to is gone. */
        FURNACE_GONE,
        /** They cannot get to the furnace. */
        NO_WAY_TO_FURNACE,
        /** The furnace holds something else. */
        FURNACE_IN_USE,
        /** The owner may not use the furnace here: a protection plugin refused it, or the owner cannot be asked. */
        PROTECTED_PLACE,
        /** The pack has no room for what is done; the rest stays in the furnace. */
        NO_ROOM,
        /** Nothing is left to burn. */
        NO_FUEL
    }

    /** As many as the pack has the makings of. */
    public static final int ALL = Integer.MAX_VALUE;
    /** The furnace lights the next piece in the same tick the last one burns out, so one tick ahead is in time. */
    private static final int FEED_WHEN_TICKS_LEFT = 1;

    private final String wanted;
    private final int count;
    private final RecipeBook book;
    private final FuelRule rule;
    private final List<String> fuelUsed = new ArrayList<>();
    private Smelting smelting;
    private Approach furnace;
    private boolean decided;
    private final TakenOnAnnouncement announcement = new TakenOnAnnouncement();
    /**
     * What this errand has put into the furnace, by item id, in the order it went in: all of it, not what is there now.
     * Told if the owner refuses later, as the companion does not look into the furnace again after a refusal.
     */
    private final Map<String, Integer> putIn = new LinkedHashMap<>();
    private final ArrivalAsk arrival = new ArrivalAsk();
    private boolean lookedInside;
    private int toLoad;
    private int smelted;
    /** Set when it ends; null until then. */
    private ErrandEnding ending;

    public SmeltErrand(String wanted, int count, RecipeBook book, FuelRule rule) {
        this.wanted = wanted;
        this.count = count;
        this.book = book;
        this.rule = rule;
    }

    @Override
    public String name() {
        return "smelt " + (count == ALL ? "" : count + " ") + wanted;
    }

    @Override
    public String orderWord() {
        return TypedWord.SMELT.wire();
    }

    /** The item's game id and how many are wanted; no count when it smelts all it holds. */
    @Override
    public Map<String, Object> arguments() {
        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put("item", wanted);
        if (count != ALL) {
            arguments.put("count", count);
        }
        return arguments;
    }

    @Override
    public void tellWhenChecksPass(String companionName, Consumer<ItemLine> tell) {
        announcement.expect(() -> tell.accept(count == ALL ? WorkLines.willSmeltAll(companionName, wanted)
                : WorkLines.willSmelt(companionName, wanted, count)));
    }

    @Override
    public String doing() {
        return "smelting " + (count == ALL ? "" : count + " ") + wanted;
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
        return switch (furnace.tick(worker)) {
            case WALKING -> {
                arrival.forget();
                yield true;
            }
            case THERE -> tend(worker);
            case GONE -> refuse(worker, Ending.FURNACE_GONE, "the furnace is gone");
            case NO_WAY -> refuse(worker, Ending.NO_WAY_TO_FURNACE, "they cannot get to the furnace");
        };
    }

    @Override
    public ErrandEnding ending() {
        return Objects.requireNonNull(ending, "asked how it ended before it ended");
    }

    /**
     * Set aside, in a fight, a meal, bed, a follow or a stay-away: the owner's yes for this furnace ends, as a neighbour
     * may claim it before the errand goes on (resume, or back from a pause). Its next arrival asks again.
     */
    @Override
    public void pause(Worker worker) {
        arrival.forget();
    }

    /**
     * Refuses at once what cannot be smelted, before any walking. Returns false if it refused. Not private, as
     * {@link #collect}, {@link #feed}, {@link #load} and {@link #runOutOfFuel} are not, for the headless checks of the
     * slot moves (#269, #450).
     */
    public boolean decide(Worker worker) {
        Optional<Smelting> known = book.smeltingInto(wanted);
        if (known.isEmpty()) {
            return refuse(worker, Ending.NOTHING_SMELTS_INTO_IT, "nothing smelts into it in a furnace");
        }
        smelting = known.get();
        int held = inputsIn(PackStore.of(worker.pack()).stock()).total();
        if (held == 0) {
            return refuse(worker, Ending.NOTHING_TO_SMELT,
                    "they hold nothing that smelts into it (" + Formula.describe(smelting.accepts()) + ")",
                    ItemLine.of("they hold nothing that smelts into it (").kind(smelting.accepts()).then(")"));
        }
        Block nearest = Workplaces.nearest(worker.body().getLocation(), Material.FURNACE);
        if (nearest == null) {
            return refuse(worker, Ending.NO_FURNACE_IN_REACH, "they need a furnace within " + Workplaces.SEARCH_RADIUS + " blocks");
        }
        furnace = new Approach(nearest);
        toLoad = Math.min(count, held);
        worker.say().accept("going to a furnace for " + wanted);
        return true;
    }

    /**
     * One tick at the furnace: take out what is done, feed the fire if it is about to go out, put more in. While its
     * owner is dead it waits with the question and touches nothing; a yes it holds already asks nobody, and goes on.
     */
    private boolean tend(Worker worker) {
        ProtectedPlaces owners = worker.owner().protectedPlaces();
        if (!owners.mayGoOnUsing(furnace.block())) {
            arrival.forget();
        }
        if (!arrival.holdsAYes() && owners.mustWaitToAskAbout(furnace.block())) {
            return true;
        }
        switch (arrival.allows(() -> owners.mayUse(furnace.block()))) {
            case NO -> {
                return owners.mustWaitToAskAbout(furnace.block()) || refuseProtectedPlace(worker);
            }
            case CANCELLED -> {
                // A listener set the errand aside inside the question: this tick moves nothing, and the next asks again.
                return true;
            }
            case YES -> {
            }
        }
        // Another plugin's listener ran inside the question and may have taken the furnace away, or its chunk.
        if (!LoadedColumn.isLoaded(furnace.block()) || furnace.block().getType() != Material.FURNACE) {
            return refuse(worker, Ending.FURNACE_GONE, "the furnace is gone");
        }
        // Reached only from the walk's THERE, in the same call: Approach.tick's first line has just tested this column
        // (LoadedColumn) and returns GONE for one not loaded, so this read loads nothing.
        Furnace state = (Furnace) furnace.block().getState(false);
        FurnaceInventory slots = state.getInventory();
        PackStore store = PackStore.of(worker.pack());
        if (!lookedInside) {
            lookedInside = true;
            if (isInUse(slots)) {
                return refuse(worker, Ending.FURNACE_IN_USE, "the furnace is in use for something else");
            }
        }
        if (!collect(worker, slots, store)) {
            return refuse(worker, Ending.NO_ROOM, "their pack has no room; the rest is in the furnace");
        }
        Optional<Smelting> now = book.smeltingInto(wanted);
        ItemStack inInput = slots.getSmelting();
        if (SmeltingGone.hasEnded(now, Items.isNothing(inInput) ? null : Items.id(inInput.getType()),
                smelting.accepts())) {
            return stopForARemovedRecipe(worker, slots, store, now.isEmpty());
        }
        boolean cooking = !Items.isNothing(slots.getSmelting());
        if (!cooking && (toLoad == 0 || inputsIn(store.stock()).isEmpty())) {
            return finish(worker);
        }
        boolean fireGoingOut = Items.isNothing(slots.getFuel()) && state.getBurnTime() <= FEED_WHEN_TICKS_LEFT;
        if (fireGoingOut && !feed(worker, slots, store) && state.getBurnTime() == 0) {
            return runOutOfFuel(worker, slots, store);
        }
        load(worker, slots, store);
        return true;
    }

    /** What puts the furnace's slots back as they are now. */
    private static PutBack asTheyAre(FurnaceInventory slots) {
        return new PutBack(List.of(
                ItemPlaces.place("the furnace's input", slots::getSmelting, slots::setSmelting),
                ItemPlaces.place("the furnace's fuel", slots::getFuel, slots::setFuel),
                ItemPlaces.place("the furnace's result", slots::getResult, slots::setResult)));
    }

    private boolean isInUse(FurnaceInventory slots) {
        ItemStack cooking = slots.getSmelting();
        ItemStack done = slots.getResult();
        return !Items.isNothing(cooking) && !smelting.accepts().contains(Items.id(cooking.getType()))
                || !Items.isNothing(done) && !Items.id(done.getType()).equals(wanted);
    }

    /** Moves what is done into the pack. Returns false if the pack could not take it all. */
    public boolean collect(Worker worker, FurnaceInventory slots, PackStore store) {
        ItemStack done = slots.getResult();
        if (Items.isNothing(done) || !Items.id(done.getType()).equals(wanted)) {
            return true;
        }
        if (worker.pack().refusalForAJob(done) != null) {
            // The stored record's door: the "no room" this job knows. The piece stays in the furnace.
            return false;
        }
        int made = done.getAmount();
        int[] noRoomFor = new int[1];
        store.move(done + " out of the furnace", () -> {
            noRoomFor[0] = store.add(done.clone());
            slots.setResult(noRoomFor[0] == 0 ? null : done.asQuantity(noRoomFor[0]));
        }, asTheyAre(slots));
        smelted += made - noRoomFor[0];
        worker.body().swingMainHand();
        return noRoomFor[0] == 0;
    }

    /**
     * Puts in the one piece of fuel the rule picks. If the pack holds no fuel but what is cooking would
     * burn, one piece of that comes back out to be the fuel. Returns false if there is nothing to burn.
     */
    public boolean feed(Worker worker, FurnaceInventory slots, PackStore store) {
        Optional<FuelRule.Fuel> pick = rule.next(PackFuel.kindsIn(store.stock()));
        if (pick.isEmpty() && takeBackOneToBurn(worker.pack(), slots, store)) {
            pick = rule.next(PackFuel.kindsIn(store.stock()));
        }
        if (pick.isEmpty() || wouldBurnTheLastInput(pick.get(), slots, store)) {
            return false;
        }
        if (rule.makesPlanksFirst(pick.get()) && makePlanks(worker, store)) {
            pick = rule.next(PackFuel.kindsIn(store.stock()));
        }
        Material fuel = PackFuel.firstOf(store.stock(), pick.get());
        store.move("1 " + Items.id(fuel) + " into the furnace as fuel", () -> {
            store.take(fuel, 1);
            slots.setFuel(new ItemStack(fuel));
        }, asTheyAre(slots));
        fuelUsed.add(Items.id(fuel));
        putIn.merge(Items.id(fuel), 1, Integer::sum);
        worker.say().accept(FUEL_PREFIX + "1 " + Items.id(fuel));
        worker.body().swingMainHand();
        return true;
    }

    private static boolean takeBackOneToBurn(CompanionPack pack, FurnaceInventory slots, PackStore store) {
        ItemStack cooking = slots.getSmelting();
        if (Items.isNothing(cooking) || PackFuel.kindOf(cooking.getType()).isEmpty()) {
            return false;
        }
        if (pack.refusalForAJob(cooking.asQuantity(1)) != null) {
            // The stored record's door: this piece comes into the pack again, so it is asked like any other.
            return false;
        }
        int left = cooking.getAmount() - 1;
        boolean[] room = new boolean[1];
        store.move("1 of " + cooking + " back out of the furnace", () -> {
            room[0] = store.add(cooking.asQuantity(1)) == 0;
            if (room[0]) {
                slots.setSmelting(left == 0 ? null : cooking.asQuantity(left));
            }
        }, asTheyAre(slots));
        return room[0];
    }

    /** One log cannot be both the fuel and the charcoal: burning the last thing to cook would cook nothing. */
    private boolean wouldBurnTheLastInput(FuelRule.Fuel pick, FurnaceInventory slots, PackStore store) {
        Stock held = store.stock();
        boolean fuelIsAnInput = smelting.accepts().contains(Items.id(PackFuel.firstOf(held, pick)));
        int cooking = Items.isNothing(slots.getSmelting()) ? 0 : slots.getSmelting().getAmount();
        return fuelIsAnInput && cooking + inputsIn(held).total() <= 1;
    }

    /** Crafts one log in the pack into planks, whichever kind of log it has. Returns false if it could not. */
    private boolean makePlanks(Worker worker, PackStore store) {
        for (String planks : PackFuel.kindsOfPlanks()) {
            CraftPlan plan = book.planner().planDirect(planks, 1, store.stock());
            if (PackCrafter.craft(plan, store, worker.body().getWorld()).isEmpty()) {
                CraftPlan.Step step = plan.steps().getLast();
                worker.say().accept("crafted " + step.made() + " " + step.formula().makes() + " from " + step.uses() + " for fuel");
                return true;
            }
        }
        return false;
    }

    /** Tops up the slot for what is to be cooked, with one kind of item at a time as the slot demands. */
    public void load(Worker worker, FurnaceInventory slots, PackStore store) {
        ItemStack cooking = slots.getSmelting();
        Material type = Items.isNothing(cooking) ? firstInputIn(store.stock()) : cooking.getType();
        if (toLoad == 0 || type == null || !smelting.accepts().contains(Items.id(type))) {
            return;
        }
        int already = Items.isNothing(cooking) ? 0 : cooking.getAmount();
        int[] moved = new int[1];
        store.move(Items.id(type) + " into the furnace", () -> {
            moved[0] = store.take(type, Math.min(toLoad, type.getMaxStackSize() - already));
            if (moved[0] > 0) {
                slots.setSmelting(new ItemStack(type, already + moved[0]));
            }
        }, asTheyAre(slots));
        if (moved[0] == 0) {
            return;
        }
        toLoad -= moved[0];
        putIn.merge(Items.id(type), moved[0], Integer::sum);
        worker.say().accept(PUT_PREFIX + moved[0] + " " + Items.id(type) + IN_THE_FURNACE);
        worker.body().swingMainHand();
    }

    private boolean finish(Worker worker) {
        ending = Report.done(worker, StopReasons.of(Ending.SMELTED),
                "smelted " + smelted + " " + wanted + ", fuel used: " + fuelSummary(),
                ItemLine.of("smelted ").count(smelted, wanted).then(", fuel used: ").line(fuelLine()));
        return false;
    }

    /**
     * Issue 333: a data-pack reload took the furnace recipe away, or the one for what lies in the furnace, while this smelt was under way, so the game cooks no
     * more. What has not been cooked comes back as it does with no fuel
     * left, and the errand ends as one for which no recipe smelts into the item does, at once.
     */
    private boolean stopForARemovedRecipe(Worker worker, FurnaceInventory slots, PackStore store, boolean noneLeft) {
        ItemStack inInput = slots.getSmelting();
        // Only what the smelt itself put in comes back; what someone else added stays in the furnace.
        if (SmeltingGone.isTheSmeltsOwn(Items.isNothing(inInput) ? null : Items.id(inInput.getType()),
                smelting.accepts())) {
            takeBackWhatIsNotCooked(worker, slots, store);
        }
        // With another recipe left, "nothing smelts into it" would be untrue. FURNACE_IN_USE keeps its meaning (the
        // furnace holds something this smelt cannot go on with); its sentence here says why (the owner's rule of
        // 2026-12-27: a known corner case gets an error that explains why).
        return noneLeft ? refuse(worker, Ending.NOTHING_SMELTS_INTO_IT, "nothing smelts into it in a furnace")
                : refuse(worker, Ending.FURNACE_IN_USE, "what was in the furnace no longer smelts into it");
    }

    /** With nothing left to burn, what has not been cooked comes back to the pack. */
    public boolean runOutOfFuel(Worker worker, FurnaceInventory slots, PackStore store) {
        takeBackWhatIsNotCooked(worker, slots, store);
        return refuse(worker, Ending.NO_FUEL,
                "they have no fuel left after " + smelted + " (they burn charcoal, saplings, leaf litter, planks and logs)");
    }

    private void takeBackWhatIsNotCooked(Worker worker, FurnaceInventory slots, PackStore store) {
        ItemStack uncooked = slots.getSmelting();
        if (!Items.isNothing(uncooked) && worker.pack().refusalForAJob(uncooked) == null) {
            store.move(uncooked + " back out of the furnace", () -> {
                int noRoomFor = store.add(uncooked.clone());
                slots.setSmelting(noRoomFor == 0 ? null : uncooked.asQuantity(noRoomFor));
            }, asTheyAre(slots));
        } else if (!Items.isNothing(uncooked)) {
            // As a full pack leaves it: it stays in the furnace, and the owner is told where it is.
            worker.say().accept("the " + uncooked.getAmount() + " " + Toolbelt.name(uncooked)
                    + " not cooked stay in the furnace: the pack cannot keep them safely");
        }
    }

    private Stock inputsIn(Stock stock) {
        Stock inputs = new Stock();
        stock.copy().takeAny(smelting.accepts(), Integer.MAX_VALUE, inputs);
        return inputs;
    }

    private Material firstInputIn(Stock stock) {
        return inputsIn(stock).ids().stream().findFirst().map(Items::material).orElse(null);
    }

    /** The fuel in the order it went in, with repeats counted: "1 oak_planks, then 6 charcoal", or in words. */
    private String fuelSummary() {
        List<String> runs = new ArrayList<>();
        for (int from = 0; from < fuelUsed.size(); ) {
            int to = from;
            while (to < fuelUsed.size() && fuelUsed.get(to).equals(fuelUsed.get(from))) {
                to++;
            }
            runs.add((to - from) + " " + fuelUsed.get(from));
            from = to;
        }
        return runs.isEmpty() ? "none of their own" : String.join(", then ", runs);
    }

    /** The same fuel, with each item for the game to name. */
    private ItemLine fuelLine() {
        ItemLine line = ItemLine.of("");
        int runs = 0;
        for (int from = 0; from < fuelUsed.size(); ) {
            int to = from;
            while (to < fuelUsed.size() && fuelUsed.get(to).equals(fuelUsed.get(from))) {
                to++;
            }
            line.then(runs++ == 0 ? "" : ", then ").count(to - from, fuelUsed.get(from));
            from = to;
        }
        return runs == 0 ? ItemLine.of("none of their own") : line;
    }

    /**
     * The owner may not use this furnace, so the companion does not: nothing is looked at or moved. The owner is told
     * once, in the sentence of {@link ProtectedPlaces#refusal}, not in the form of the other refusals; if they could
     * not be asked, in one that says so and nothing of the place. Always false.
     */
    private boolean refuseProtectedPlace(Worker worker) {
        boolean asked = worker.owner().protectedPlaces().canBeAskedAbout(furnace.block());
        String reason = asked ? "the owner may not use the furnace here" : "the owner cannot be asked about the"
                + " furnace";
        // The ending first: if telling the owner throws, the errand stays in hand and asks again, and is refused again.
        ending = new ErrandEnding(StopReasons.of(Ending.PROTECTED_PLACE), reason, "");
        worker.say().accept("cannot smelt " + wanted + ": " + reason);
        worker.owner().tell(asked ? ProtectedPlaces.refusal(worker.name(), "the furnace", putIn)
                : ProtectedPlaces.refusalWhileAway(worker.name(), "the furnace", putIn));
        return false;
    }

    /** Tells the owner why, and keeps that as its ending. Always returns false: the errand is over. */
    private boolean refuse(Worker worker, Ending why, String reason) {
        return refuse(worker, why, reason, ItemLine.of(reason));
    }

    private boolean refuse(Worker worker, Ending why, String reason, ItemLine reasonLine) {
        ending = Report.refuse(worker, "smelt " + wanted, ItemLine.of("smelt ").item(wanted), StopReasons.of(why), reason,
                reasonLine);
        return false;
    }
}
