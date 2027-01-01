package dev.hallonia.spike.core;

import java.util.Optional;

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
     */
    public static boolean hasEnded(Optional<Smelting> now, String inputInFurnace) {
        return now.isEmpty() || inputInFurnace != null && !now.get().accepts().contains(inputInFurnace);
    }
}
