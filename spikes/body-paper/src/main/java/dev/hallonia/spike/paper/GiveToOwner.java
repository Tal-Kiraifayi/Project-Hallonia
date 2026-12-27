package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.GiveBack;
import dev.hallonia.spike.core.PutAwayLines.Place;
import dev.hallonia.spike.core.TickParts;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;
import org.bukkit.inventory.ItemStack;

/**
 * Gives an owner what their companion cannot keep as it leaves by itself: into the owner's inventory, and what finds
 * no room there on the ground at the owner's feet, never where the companion stood. What neither takes comes back to
 * the caller, who keeps it: an item is never let go of before something else has it.
 */
final class GiveToOwner {
    private GiveToOwner() {
    }

    /**
     * What became of an item.
     *
     * @param place where it is; the worst place, if it is in several
     * @param refused what nobody took, for the caller to keep
     * @param unknown true if the owner's inventory threw and then could not undo what it had written either: whether
     *     the piece is in it is not known, so it was not dropped and is returned whole in {@code refused}
     * @param inInventory how many of the item went into the owner's inventory; the rest that was not refused is on
     *     the ground
     */
    record Given(Place place, List<ItemStack> refused, int inInventory, boolean unknown) {
        /** Nothing of it was given: the caller keeps it whole. */
        static Given nothingOf(ItemStack piece) {
            return new Given(Place.KEPT, List.of(piece), 0, false);
        }
    }

    /**
     * An inventory that throws has taken nothing in ({@link Owner#takeIn}), so it counts as having no room, unless its
     * undo threw too: then nothing is known and the piece is neither dropped nor counted as in the inventory
     * ({@link Given#unknown}); a caller that keeps what is refused keeps it, as it does when a drop is
     * refused. A piece the
     * world does not take at the owner's feet, as when another plugin refuses its drop, which throws nothing in the
     * game ({@link PackHandOver#drop} finds it out), is given back and logged. A log that throws changes nothing: what
     * this returns is all there is of the piece, so nothing may keep it from being returned.
     */
    static Given give(Owner owner, ItemStack item, Consumer<String> say) {
        Collection<ItemStack> noRoom;
        int inInventory;
        try {
            noRoom = owner.takeIn(item.clone());
            inInventory = item.getAmount() - noRoom.stream().mapToInt(ItemStack::getAmount).sum();
        } catch (RuntimeException inventoryThrew) {
            if (inventoryThrew instanceof GiveBack.UndoFailed) {
                // The undo threw as well (see GiveBack): nothing is known, so give it nowhere else.
                new TickParts().run(() -> say.accept("the owner's inventory threw and could not be put back; "
                        + item + " was given nowhere else, and they keep it: " + inventoryThrew));
                return new Given(Place.KEPT, List.of(item), 0, true);
            }
            noRoom = List.of(item);
            inInventory = 0;
        }
        List<ItemStack> refused = new ArrayList<>();
        for (ItemStack left : noRoom) {
            try {
                PackHandOver.drop(owner.location(), left);
            } catch (RuntimeException notTaken) {
                refused.add(left);
                new TickParts().run(() ->
                        say.accept("could not drop " + left + " beside their owner; they keep it: " + notTaken));
            }
        }
        Place place = !refused.isEmpty() ? Place.KEPT : noRoom.isEmpty() ? Place.INVENTORY : Place.GROUND;
        return new Given(place, refused, inInventory, false);
    }
}
