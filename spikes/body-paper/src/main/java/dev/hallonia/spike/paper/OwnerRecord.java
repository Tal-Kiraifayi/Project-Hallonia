package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.DragImage;
import dev.hallonia.spike.paper.pack.CompanionPack;
import java.util.List;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * What a demo asks of one owner's record, whichever way it is used ({@link RecordUse}): that it is written, that it
 * knows of a click or a drag under way in the pack, and what its door says of an item.
 */
interface OwnerRecord {
    /**
     * Writes the pack if it differs from what the container holds. A move may be under way in it.
     *
     * @param player the login the seat holds now
     */
    WriteOutcome write(Player player, DemoCompanion companion);

    /**
     * {@link #write} at the tick: no click, drag or other move is under way in the pack. Asked at every tick, whatever
     * the companion does; a frozen record goes on with its tries here.
     */
    WriteOutcome writeSettled(Player player, DemoCompanion companion);

    /** {@link #write} at the quit or the stop, with its screens closed: the last one of this login. */
    WriteOutcome writeLast(Player player, DemoCompanion companion);

    /** A click that can put the cursor into the pack is under way: every write counts the cursor beside the pack. */
    void beginClick();

    /** A drag into the pack is under way: a write has the pack as the drag will leave it, and no cursor. */
    void beginDrag(DragImage<ItemStack> image);

    /** The end of a click under way, not of a drag's image. True if a click was under way. */
    boolean endClick();

    /** The end of what is under way: the next write has the pack as it is. True if something was under way. */
    boolean endMove();

    /** The door of the pack for this companion, asked through {@link OwnerRecords#refusal}. */
    String refusal(DemoCompanion companion, List<ItemStack> incoming, List<ItemStack> displaced,
                   CompanionPack.Door.Move move);

    /** For the checks: what the pack in memory takes of the record, counted as the door and a write count it. */
    long counted(DemoCompanion companion);

    /** For the checks: the bound for the sum from now on, so that a check can set it to a size it has counted. */
    void boundTo(long bound);

    /** How many lines of refusal a job told its owner: once for each line, however often it was refused. */
    int toldByJobs();
}
