package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.GiveBack;
import dev.hallonia.spike.core.ItemMoves;
import dev.hallonia.spike.core.PutAwayLines.Place;
import dev.hallonia.spike.core.TickParts;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import org.bukkit.inventory.ItemStack;

/**
 * Gives an owner what their companion cannot keep as it leaves by itself: into the owner's inventory, and what finds
 * no room there on the ground at the owner's feet, never where the companion stood. What neither takes comes back to
 * the caller, who keeps it: an item is never let go of before something else has it. It says what was taken by its
 * answer and not by a throw, so nothing stands between the giving and the caller's note of it. The one throw is
 * {@link GiveBack.UndoFailed}: then the item is in doubt ({@link ItemMoves}), and is nobody's to give on or to keep.
 */
final class GiveToOwner {
    private GiveToOwner() {
    }

    /**
     * What became of an item.
     *
     * @param place where it is; the worst place, if it is in several
     * @param refused what nobody took, for the caller to keep
     * @param inInventory how many of the item went into the owner's inventory; the rest that was not refused is on
     *     the ground
     */
    record Given(Place place, List<ItemStack> refused, int inInventory) {
        /** Nothing of it was given: the caller keeps it whole. */
        static Given nothingOf(ItemStack piece) {
            return new Given(Place.KEPT, List.of(piece), 0);
        }
    }

    /**
     * An inventory that throws has taken nothing in ({@link Owner#takeIn}), so it counts as having no room. A piece the
     * world does not take at the owner's feet, as when another plugin refuses its drop, which throws nothing in the
     * game ({@link PackHandOver#drop} finds it out), is given back and logged. A log that throws changes nothing: what
     * this returns is all there is of the piece, so nothing may keep it from being returned.
     *
     * @param moves the companion's own, whose item this is; with items in doubt nothing is tried, and it is given back
     */
    static Given give(Owner owner, ItemStack item, ItemMoves moves, Consumer<String> say) {
        return moves.inDoubt() ? Given.nothingOf(item) : giveBy(moves::run, owner, item, say);
    }

    /**
     * As {@link #give}, and with items in doubt too ({@link ItemMoves#runLast}): for a piece that is in no record, at
     * the last write of its owner's login, taken out of its place before this. Kept, it would be gone with its
     * companion.
     */
    static Given giveLast(Owner owner, ItemStack item, ItemMoves moves, Consumer<String> say) {
        return giveBy(moves::runLast, owner, item, say);
    }

    /** @param move makes the move, what it is in the log's words first */
    private static Given giveBy(BiConsumer<String, Runnable> move, Owner owner, ItemStack item, Consumer<String> say) {
        List<ItemStack> noRoom = new ArrayList<>();
        try {
            move.accept(item + " into the owner's inventory", () -> noRoom.addAll(owner.takeIn(item.clone())));
        } catch (GiveBack.UndoFailed inDoubt) {
            throw inDoubt;
        } catch (RuntimeException inventoryThrew) {
            noRoom.add(item);
        }
        int inInventory = item.getAmount() - noRoom.stream().mapToInt(ItemStack::getAmount).sum();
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
        return new Given(place, refused, inInventory);
    }
}
