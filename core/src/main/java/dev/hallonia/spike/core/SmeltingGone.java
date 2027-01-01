package dev.hallonia.spike.core;

import java.util.Optional;
import java.util.Set;

/**
 * When a smelt that has begun can no longer go on (issue 333): a data-pack reload took away every furnace recipe that
 * makes the item, or left some but not one that takes what lies in the furnace's input slot. The game cooks nothing
 * of it then, so waiting for it would never end.
 */
public final class SmeltingGone {
    private SmeltingGone() {
    }

    /**
     * True if the smelt must end now.
     *
     * @param now the smelting recipes that make the item, as the book gives them after the last reload; empty if none
     * @param inputInFurnace the item id in the furnace's input slot, or null if the slot is empty
     * @param acceptedWhenItBegan what the smelting took when the work began: an input that was not among it was
     *     added by someone else (a player, a hopper) and never ends the smelt
     */
    public static boolean hasEnded(Optional<Smelting> now, String inputInFurnace, Set<String> acceptedWhenItBegan) {
        return now.isEmpty() || isTheSmeltsOwn(inputInFurnace, acceptedWhenItBegan)
                && !now.get().accepts().contains(inputInFurnace);
    }

    /** True if the input in the furnace is of a kind the smelt took when it began, and so may have put there itself. */
    public static boolean isTheSmeltsOwn(String inputInFurnace, Set<String> acceptedWhenItBegan) {
        return inputInFurnace != null && acceptedWhenItBegan.contains(inputInFurnace);
    }
}
