package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.RecordBound;
import dev.hallonia.spike.paper.items.ItemBytes;
import dev.hallonia.spike.paper.items.Items;
import dev.hallonia.spike.paper.pack.CompanionPack;
import dev.hallonia.spike.paper.pack.PackStore;
import dev.hallonia.spike.paper.work.Toolbelt;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

/**
 * The door of a companion's pack (section 5 of the stored-record page): the item must be made into bytes, and a move
 * that makes the record larger must leave the whole under the bound. It judges the pack in memory, the item and what
 * the record keeps beside them (section 10.4, the door's rule 2).
 */
final class PackDoor {
    private final PackDraft pack;
    private final Supplier<RecordBound.Kept> kept;
    private final Set<String> told = new HashSet<>();
    private volatile long bound;

    /** @param kept what the record holds that is not the companion's to use, asked at each move */
    PackDoor(PackDraft pack, long bound, Supplier<RecordBound.Kept> kept) {
        this.pack = pack;
        this.bound = bound;
        this.kept = kept;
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

    /**
     * See {@link OwnerRecord#refusal}. What it reads may throw: whoever asks says what that means for the item. The
     * line of a stack that is too heavy is Confirmed (the owner, 2026-12-28); the wording of the other two is Proposed.
     */
    String refusal(DemoCompanion companion, List<ItemStack> incoming, List<ItemStack> displaced,
                   CompanionPack.Door.Move move) {
        String first = nameOfTheFirst(incoming);
        if (first == null) {
            return null;
        }
        long before = counted(companion);
        long delta;
        try {
            delta = move == CompanionPack.Door.Move.CLICK ? rowsOf(incoming) - countedRowsOf(displaced)
                    : growthOfAdding(companion, incoming, move);
        } catch (RuntimeException cannot) {
            return first + " cannot be saved, so it is not taken in.";
        }
        return switch (RecordBound.doorAnswers(before, before + delta, kept.get(), bound)) {
            case TAKES -> null;
            case TOO_HEAVY -> first + " is too heavy to keep safely in the pack, so it is not taken in.";
            case KEPT_FILLS_IT -> companion.name()
                    + " still keeps things this server can't read, so there is no room for this.";
        };
    }

    /**
     * The door of a pack whose record is not written now: nothing comes in, and what goes out is not asked here. The
     * wording is Proposed.
     *
     * @return the line for the owner; null if this move brings nothing in
     */
    static String whileNothingIsWritten(String companionName, List<ItemStack> incoming) {
        return nameOfTheFirst(incoming) == null ? null
                : companionName + "'s pack can't be saved right now, so nothing is taken in.";
    }

    /**
     * A click's refusal is told by its caller each time; a job's is told here, once for each line. The refusal stands
     * whether or not the owner could be told.
     *
     * @param untold what is done with the throw of a login who cannot be told
     */
    void tellOnce(Player login, String line, Consumer<RuntimeException> untold) {
        if (told.add(line)) {
            try {
                login.sendMessage(Component.text(line));
            } catch (RuntimeException threw) {
                untold.accept(threw);
            }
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

    /** The rows these stacks have in the record now; one whose bytes cannot be made is not in it, so it has none. */
    private static long countedRowsOf(List<ItemStack> stacks) {
        long rows = 0L;
        for (ItemStack stack : stacks) {
            try {
                rows += costOf(stack);
            } catch (RuntimeException notInTheRecord) {
                // Its leaving makes no room, and is no reason to refuse what takes its place.
            }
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
     * may reach counts: the 45 of the window for the game's own shift-click, the 36 of storage for a job or a
     * hand-over ({@link PackStore#add}).
     */
    private static long growthOfAdding(DemoCompanion companion, List<ItemStack> incoming,
                                       CompanionPack.Door.Move move) {
        Inventory real = companion.pack().getInventory();
        // The game's own shift-click reaches all of the window's 45 slots; the pack's own add reaches the 36 of storage.
        int slots = move == CompanionPack.Door.Move.SHIFT_CLICK ? real.getSize() : CompanionPack.STORAGE_SLOTS;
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
