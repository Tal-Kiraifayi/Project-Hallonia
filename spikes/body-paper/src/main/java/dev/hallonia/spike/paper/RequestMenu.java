package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.FuelRule;
import dev.hallonia.spike.core.RequestList;
import dev.hallonia.spike.core.Stock;
import dev.hallonia.spike.paper.errand.CraftErrand;
import dev.hallonia.spike.paper.errand.RecipeBook;
import dev.hallonia.spike.paper.errand.SmeltErrand;
import dev.hallonia.spike.paper.items.ItemPlaces;
import dev.hallonia.spike.paper.items.Items;
import dev.hallonia.spike.paper.pack.CompanionPack;
import dev.hallonia.spike.paper.pack.PackStore;
import dev.hallonia.spike.paper.work.Errand;
import dev.hallonia.spike.paper.world.Workplaces;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Merchant;
import org.bukkit.inventory.MerchantRecipe;

/**
 * The request screen: the game's trade screen, repurposed to ask a companion to make something (proposal
 * section 4.1). Each line of the trade list is one {@link RequestList.Offer}. Nothing is ever bought:
 *
 * <ul>
 * <li>An offer the pack can fill alone is asked for by choosing its line. The two items a line shows are
 *     what the companion will use, for information.</li>
 * <li>An offer that needs the owner's items shows those items as the price. Choosing the line makes the
 *     game move them from the owner's inventory into the two trade slots; clicking the result then hands
 *     them over. They go into the companion's pack and it makes the item from there.</li>
 * </ul>
 *
 * <p>Known limit: whether an offer that needs the owner's items is listed is decided by kind, as if the items
 * were plain. A named item the pack could stack onto a like-named one is counted as needing a free slot, so
 * with a full pack that offer is left off the list. Nothing is lost by it.
 *
 * <p>A trade line shows at most two kinds of ingredient. A recipe with more shows its two largest, and the
 * result's tooltip lists all of them.
 *
 * @platform.paper trade-screen: Bukkit.createMerchant and openMerchant; no villager is involved. A result
 *     item's lore carries the full ingredient list. The screen itself has been seen in a client; this list
 *     and its tooltips have not. Untested.
 * @platform.neoforge trade-screen: Implement the game's Merchant interface and open its menu. Not built.
 */
final class RequestMenu {
    private static final int SHOWN_INGREDIENTS = 2;

    /** What a click on a result came to: the errand that makes the item, or why nothing was handed over. */
    sealed interface HandOver {
        record Accepted(Errand errand) implements HandOver {
        }

        /** {@code why} is a line for the owner. */
        record Refused(String why) implements HandOver {
        }

        /** Refused, and the owner has been told why by whoever refused it: nothing is left to say. */
        record RefusedAndTold() implements HandOver {
        }
    }

    /** Some of what one trade slot holds: the items themselves, so a name or wear on them is kept. */
    private record Part(int slot, ItemStack items) {
    }

    /** The name of the companion asked, which the screen's title and its lines carry. */
    private final String name;
    private final List<RequestList.Offer> offers;
    private final RecipeBook book;

    private RequestMenu(String name, List<RequestList.Offer> offers, RecipeBook book) {
        this.name = name;
        this.offers = offers;
        this.book = book;
    }

    /**
     * {@code name} is the companion's, whose {@code pack} it is; {@code ownerHolds} is what the owner carries and could
     * hand over.
     */
    static RequestMenu of(String name, CompanionPack pack, Stock ownerHolds, RecipeBook book) {
        PackStore store = PackStore.of(pack);
        return new RequestMenu(name, RequestList.of(book.allFormulas(), book.allSmeltings(), store.stock(), ownerHolds,
                store::hasRoomFor), book);
    }

    List<RequestList.Offer> offers() {
        return offers;
    }

    /**
     * The screen's title, for example "Ranger can make": built here and nowhere else, and given to the trade list
     * {@link #newMerchant} makes, so that what a check reads is the title the owner sees.
     */
    String title() {
        return name + " can make";
    }

    /**
     * A new trade list to open for the owner: one trade for each offer, in the same order. Another object at each call,
     * so whoever has to know its screen again keeps the one it opened.
     */
    Merchant newMerchant() {
        Merchant merchant = Bukkit.createMerchant(Component.text(title()));
        merchant.setRecipes(offers.stream().map(offer -> tradeFor(name, offer)).toList());
        return merchant;
    }

    /**
     * The owner has chosen a line. Returns the errand that makes it, or nothing if the owner has to hand
     * items over first. The number comes from the client, so a line that is not on the list is nothing too.
     */
    Optional<Errand> choose(int index) {
        if (index < 0 || index >= offers.size()) {
            return Optional.empty();
        }
        RequestList.Offer offer = offers.get(index);
        return offer.needsOwnersItems() ? Optional.empty() : Optional.of(errandFor(offer));
    }

    /**
     * The owner has clicked the result of an offer that needs their items. If the trade slots hold what the
     * offer asks for and the pack has room for those very items, that much moves into the pack and the
     * errand that makes the item is returned. Otherwise nothing moves and the answer says why.
     */
    HandOver handOver(Material result, Inventory tradeSlots, CompanionPack pack) {
        return handOver(result, tradeSlots, pack, errand -> true);
    }

    /**
     * As above, and last before anything moves, {@code roomForTheErrand} is asked: false is a refusal the asker has
     * told the owner of already ({@link HandOver.RefusedAndTold}), the items staying in the slots.
     */
    HandOver handOver(Material result, Inventory tradeSlots, CompanionPack pack, Predicate<Errand> roomForTheErrand) {
        RequestList.Offer offer = offerOf(result);
        if (offer == null) {
            return new HandOver.Refused(name + " no longer offers that. Close this and ask again.");
        }
        if (!offer.needsOwnersItems()) {
            return new HandOver.Refused(name + " needs nothing from you for that. Choose its line to ask for it.");
        }
        if (!holds(tradeSlots, offer.fromOwner())) {
            return new HandOver.Refused("Put " + offer.fromOwner() + " in the two slots first.");
        }
        List<Part> parts = partsAskedFor(tradeSlots, offer.fromOwner());
        PackStore store = PackStore.of(pack);
        if (!store.hasRoomForItems(parts.stream().map(Part::items).toList())) {
            return new HandOver.Refused(name + " has no room in their pack for " + offer.fromOwner()
                    + ". Nothing was taken.");
        }
        // The sum of all parts is judged at once, after the room: a full pack is told as it always was.
        String why = pack.refusalForHandOver(parts.stream().map(Part::items).toList());
        if (why != null) {
            return new HandOver.Refused(why);
        }
        Errand errand = errandFor(offer);
        if (!roomForTheErrand.test(errand)) {
            return new HandOver.RefusedAndTold();
        }
        // All parts or none: a throw puts the pack and the trade slots back as they were, each slot on its own, so that
        // no part is in both places and none is in neither.
        store.move(offer.fromOwner() + " handed over", () -> parts.forEach(part -> move(part, tradeSlots, store)),
                ItemPlaces.slots("the trade screen", tradeSlots, RequestList.HAND_OVER_SLOTS));
        return new HandOver.Accepted(errand);
    }

    /** As much of each trade slot as the offer asks for. Nothing is moved yet. */
    private static List<Part> partsAskedFor(Inventory tradeSlots, Stock wanted) {
        List<Part> parts = new ArrayList<>();
        for (String id : wanted.ids()) {
            int left = wanted.count(id);
            for (int slot = 0; slot < RequestList.HAND_OVER_SLOTS && left > 0; slot++) {
                ItemStack item = tradeSlots.getItem(slot);
                if (!Items.isNothing(item) && Items.id(item.getType()).equals(id)) {
                    int amount = Math.min(left, item.getAmount());
                    parts.add(new Part(slot, item.asQuantity(amount)));
                    left -= amount;
                }
            }
        }
        return parts;
    }

    /**
     * Puts one part in the pack, which was asked beforehand whether it fits, and only then takes it out of its trade
     * slot: the home first. A pack that took less throws before the slot is touched.
     */
    private static void move(Part part, Inventory tradeSlots, PackStore store) {
        if (store.add(part.items().clone()) > 0) {
            throw new IllegalStateException("the pack took less of " + part.items().getType() + " than its copy did");
        }
        ItemStack inSlot = tradeSlots.getItem(part.slot());
        int stays = inSlot.getAmount() - part.items().getAmount();
        tradeSlots.setItem(part.slot(), stays == 0 ? null : inSlot.asQuantity(stays));
    }

    private RequestList.Offer offerOf(Material result) {
        return offers.stream().filter(offer -> offer.makes().equals(Items.id(result))).findFirst().orElse(null);
    }

    private static boolean holds(Inventory tradeSlots, Stock wanted) {
        Stock there = CompanionPack.stockOf(new ItemStack[] {tradeSlots.getItem(0), tradeSlots.getItem(1)});
        return wanted.ids().stream().allMatch(id -> there.count(id) >= wanted.count(id));
    }

    /** A craft offer is for one craft of its recipe. A smelt offer is for everything the pack holds of it. */
    private Errand errandFor(RequestList.Offer offer) {
        return offer.smelted()
                ? new SmeltErrand(offer.makes(), SmeltErrand.ALL, book, FuelRule.withPlanksBeforeLogs())
                : new CraftErrand(offer.makes(), offer.amount(), book);
    }

    // ---- what a line shows ----

    private static MerchantRecipe tradeFor(String name, RequestList.Offer offer) {
        Material makes = Items.material(offer.makes());
        ItemStack result = new ItemStack(makes, Math.min(offer.amount(), makes.getMaxStackSize()));
        result.editMeta(meta -> meta.lore(tooltip(name, offer).stream().map(RequestMenu::plain).toList()));
        MerchantRecipe trade = new MerchantRecipe(result, Integer.MAX_VALUE);
        trade.setIngredients(shown(offer.needsOwnersItems() ? offer.fromOwner() : offer.fromPack()));
        return trade;
    }

    /** The two largest kinds of ingredient, each as one stack. */
    private static List<ItemStack> shown(Stock ingredients) {
        return ingredients.ids().stream()
                .sorted(Comparator.comparingInt(ingredients::count).reversed())
                .limit(SHOWN_INGREDIENTS)
                .map(id -> {
                    Material material = Items.material(id);
                    return new ItemStack(material, Math.min(ingredients.count(id), material.getMaxStackSize()));
                })
                .toList();
    }

    /** The lines of an offer's tooltip, naming the companion, who has this name, whose pack it uses. */
    static List<String> tooltip(String name, RequestList.Offer offer) {
        List<String> lines = new ArrayList<>();
        if (offer.needsOwnersItems()) {
            lines.add("Needs from you: " + offer.fromOwner());
            if (!offer.fromPack().isEmpty()) {
                lines.add("Adds from " + name + "'s pack: " + offer.fromPack());
            }
            lines.add("Choose this line, then click the result to hand them over");
        } else {
            if (offer.smelted()) {
                lines.add("Smelts all " + name + " holds: " + offer.fromPack());
            } else {
                lines.add("Uses from " + name + "'s pack: " + offer.fromPack());
            }
            lines.add("Choose this line to ask for it");
        }
        if (offer.smelted()) {
            lines.add("In a furnace within " + Workplaces.SEARCH_RADIUS + " blocks");
        } else if (offer.needsTable()) {
            lines.add("At a crafting table within " + Workplaces.SEARCH_RADIUS + " blocks");
        }
        return lines;
    }

    private static Component plain(String line) {
        return Component.text(line, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false);
    }
}
