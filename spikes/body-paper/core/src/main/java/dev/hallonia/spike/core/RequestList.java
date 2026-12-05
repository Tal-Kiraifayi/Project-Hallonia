package dev.hallonia.spike.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * What a companion offers to make when its owner opens the request screen (proposal section 4.1): first
 * what it can craft from its pack as it stands, then what it can smelt from its pack, then what it could
 * craft if its owner handed over what is missing.
 *
 * <p>An offer is for one craft of a recipe, or for smelting everything the pack holds that smelts into the
 * item. Only recipes the items satisfy as they are get listed; intermediate crafting is left to a request.
 * An item is listed once: where the pack can make it alone, the owner is not asked for anything.
 *
 * <p>No game types, so the listing rule can move into the core as it is.
 */
public final class RequestList {
    /** A trade screen has two slots for what the customer pays, so that is all an owner can hand over at once. */
    public static final int HAND_OVER_SLOTS = 2;
    /** The most a trade offer can show as its result. */
    private static final int LARGEST_OFFER = 64;

    /**
     * One line of the list. {@code fromPack} is what the companion uses of its own, {@code fromOwner} what
     * its owner has to hand over first; that is empty when the pack is enough.
     */
    public record Offer(String makes, int amount, boolean smelted, boolean needsTable, Stock fromPack, Stock fromOwner) {
        public boolean needsOwnersItems() {
            return !fromOwner.isEmpty();
        }
    }

    private RequestList() {
    }

    /** {@code packHasRoomFor} answers whether the pack could take a handful of items from the owner. */
    public static List<Offer> of(Collection<Formula> crafts, Collection<Smelting> smelts, Stock pack, Stock owner,
                          Predicate<Stock> packHasRoomFor) {
        List<Offer> fromPack = new ArrayList<>();
        List<Offer> withOwnersItems = new ArrayList<>();
        for (Formula formula : crafts) {
            Offer offer = craftOffer(formula, pack, owner);
            if (offer != null && !offer.needsOwnersItems()) {
                fromPack.add(offer);
            } else if (offer != null && canBeHandedOver(offer.fromOwner, packHasRoomFor)) {
                withOwnersItems.add(offer);
            }
        }
        List<Offer> all = new ArrayList<>(oncePerItem(fromPack, Set.of()));
        all.addAll(oncePerItem(smeltOffers(smelts, pack), Set.of()));
        // The pack alone comes first: what it can craft or smelt is not offered again for the owner's items.
        all.addAll(oncePerItem(withOwnersItems, made(all)));
        return all;
    }

    /** One craft of the recipe, filled from the pack first and then from the owner, or null if both fall short. */
    private static Offer craftOffer(Formula formula, Stock pack, Stock owner) {
        Stock packLeft = pack.copy();
        Stock ownerLeft = owner.copy();
        Stock fromPack = new Stock();
        Stock fromOwner = new Stock();
        for (Map.Entry<Set<String>, Integer> kind : formula.cellsByKind().entrySet()) {
            int lacking = kind.getValue() - packLeft.takeAny(kind.getKey(), kind.getValue(), fromPack);
            lacking -= ownerLeft.takeAny(kind.getKey(), lacking, fromOwner);
            if (lacking > 0) {
                return null;
            }
        }
        return new Offer(formula.makes(), formula.yield(), false, formula.needsTable(), fromPack, fromOwner);
    }

    private static boolean canBeHandedOver(Stock items, Predicate<Stock> packHasRoomFor) {
        return items.ids().size() <= HAND_OVER_SLOTS && packHasRoomFor.test(items);
    }

    private static List<Offer> smeltOffers(Collection<Smelting> smelts, Stock pack) {
        List<Offer> offers = new ArrayList<>();
        for (Smelting smelting : smelts) {
            Stock inputs = new Stock();
            pack.copy().takeAny(smelting.accepts(), Integer.MAX_VALUE, inputs);
            if (!inputs.isEmpty()) {
                int amount = Math.min(inputs.total(), LARGEST_OFFER);
                offers.add(new Offer(smelting.makes(), amount, true, false, inputs, new Stock()));
            }
        }
        return offers;
    }

    /** In alphabetical order, keeping the first offer for each item and none for the items already listed. */
    private static List<Offer> oncePerItem(List<Offer> offers, Set<String> alreadyListed) {
        Set<String> seen = new HashSet<>(alreadyListed);
        return offers.stream()
                .sorted(Comparator.comparing(Offer::makes))
                .filter(offer -> seen.add(offer.makes()))
                .toList();
    }

    private static Set<String> made(List<Offer> offers) {
        Set<String> items = new HashSet<>();
        offers.forEach(offer -> items.add(offer.makes()));
        return items;
    }
}
