package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.RecordBound;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

/**
 * The door of a companion's pack (section 5 of the stored-record page): the item must be made into bytes, and a move
 * that makes the record larger must leave the whole under the bound. It judges the pack in memory and the item.
 */
final class PackDoor {
    private final PackDraft pack;
    private final Set<String> told = new HashSet<>();
    private volatile long bound;

    PackDoor(PackDraft pack, long bound) {
        this.pack = pack;
        this.bound = bound;
    }

    long bound() {
        return bound;
    }

    void boundTo(long newBound) {
        bound = newBound;
    }

    int toldByJobs() {
        return told.size();
    }

    /** What the pack in memory takes of the record, counted as a write counts it. */
    long counted(DemoCompanion companion) {
        return pack.asItIs(companion).record().counted(0L);
    }

    /** See {@link OwnerRecord#refusal}. What it reads may throw: whoever asks says what that means for the item. */
    String refusal(DemoCompanion companion, List<ItemStack> incoming, List<ItemStack> displaced,
                   CompanionPack.Door.Move move) {
        String first = nameOfTheFirst(incoming);
        if (first == null) {
            return null;
        }
        long before = counted(companion);
        long delta;
        try {
            delta = move == CompanionPack.Door.Move.CLICK ? rowsOf(incoming) - rowsOf(displaced)
                    : growthOfAdding(companion, incoming, move);
        } catch (RuntimeException cannot) {
            return first + " cannot be saved, so it is not taken in.";
        }
        return RecordBound.doorTakes(before, before + delta, true, bound) ? null
                : first + " is too heavy to keep safely in the pack, so it is not taken in.";
    }

    /**
     * A click's refusal is told by its caller each time; a job's is told here, once for each line. A login who cannot
     * be told throws, and the refusal stands all the same.
     */
    void tellOnce(Player login, String line) {
        if (told.add(line)) {
            login.sendMessage(Component.text(line));
        }
    }

    private static String nameOfTheFirst(List<ItemStack> incoming) {
        for (ItemStack part : incoming) {
            if (!Items.isNothing(part) && !CompanionPack.isMarker(part)) {
                return Toolbelt.name(part);
            }
        }
        return null;
    }

    /** The rows these stacks would be, one for each; a stack whose bytes cannot be made throws. */
    private static long rowsOf(List<ItemStack> stacks) {
        long rows = 0L;
        for (ItemStack stack : stacks) {
            rows += costOf(stack);
        }
        return rows;
    }

    private static long costOf(ItemStack stack) {
        if (Items.isNothing(stack) || CompanionPack.isMarker(stack)) {
            return 0L;
        }
        return RecordBound.rowCost(ItemBytes.write(stack).length);
    }

    /**
     * What the record grows by if these stacks are added as the real add does it, tried on a copy: a part that merges
     * into a stack adds no row, one that splits over a partial stack and a new slot adds one, and every slot the add
     * may reach counts (a job's add and a shift-click reach all of the window's 45, a hand-over's only the 36).
     */
    private static long growthOfAdding(DemoCompanion companion, List<ItemStack> incoming, CompanionPack.Door.Move move) {
        Inventory real = companion.pack().getInventory();
        int slots = move == CompanionPack.Door.Move.HAND_OVER ? CompanionPack.STORAGE_SLOTS : real.getSize();
        Inventory scratch = Bukkit.createInventory(null, slots);
        for (int slot = 0; slot < slots; slot++) {
            ItemStack item = real.getItem(slot);
            scratch.setItem(slot, item == null ? null : item.clone());
        }
        for (ItemStack part : incoming) {
            if (!Items.isNothing(part) && !CompanionPack.isMarker(part)) {
                scratch.addItem(part.clone());
            }
        }
        long growth = 0L;
        for (int slot = 0; slot < slots; slot++) {
            ItemStack was = real.getItem(slot);
            ItemStack now = scratch.getItem(slot);
            if (!Objects.equals(was, now)) {
                growth += costOf(now) - costOf(was);
            }
        }
        return growth;
    }
}
