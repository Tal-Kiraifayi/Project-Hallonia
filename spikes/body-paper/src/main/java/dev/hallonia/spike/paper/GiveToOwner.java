package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.TickParts;
import java.util.Collection;
import java.util.List;
import org.bukkit.inventory.ItemStack;

/**
 * Gives an owner what their companion cannot keep as it leaves by itself: into the owner's inventory, and what finds
 * no room there on the ground at the owner's feet, never where the companion stood.
 */
final class GiveToOwner {
    private GiveToOwner() {
    }

    /**
     * An inventory that throws counts as having no room. A piece the world does not take at the owner's feet is thrown
     * about ({@link PackHandOver#drop}), after the other pieces were dropped.
     *
     * @return true if some of it is on the ground
     */
    static boolean give(Owner owner, ItemStack item) {
        Collection<ItemStack> noRoom;
        try {
            noRoom = owner.takeIn(item.clone());
        } catch (RuntimeException inventoryThrew) {
            noRoom = List.of(item);
        }
        TickParts dropping = new TickParts();
        noRoom.forEach(left -> dropping.run(() -> PackHandOver.drop(owner.location(), left)));
        dropping.finish();
        return !noRoom.isEmpty();
    }
}
