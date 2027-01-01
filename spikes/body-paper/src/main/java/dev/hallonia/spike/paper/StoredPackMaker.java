package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.CompanionRecord;
import dev.hallonia.spike.core.MemberMaker;
import dev.hallonia.spike.core.OwnerSeat;
import dev.hallonia.spike.core.Restored;
import dev.hallonia.spike.paper.player.PlayerOwner;
import org.bukkit.inventory.ItemStack;

/**
 * A maker of companions that can also make one, or change one, as an owner's stored record has it. The live record
 * reads through this ({@link LiveRecords#readBefore}). Play has one, {@link CompanionMaker}; the checks have others,
 * whose companions throw.
 */
interface StoredPackMaker extends MemberMaker<PlayerOwner, DemoCompanion> {
    /** The name every companion made here is given. */
    String name();

    /**
     * A companion as it was when its owner left, from their stored record, with no body yet. It throws if any slot is
     * not surely as the record has it; what was made is then thrown away, and nothing of it was told or given.
     */
    DemoCompanion makeAsItWent(OwnerSeat<PlayerOwner> seat, Restored<ItemStack> items, CompanionRecord record);

    /**
     * A second login on another record than the one the first login's quit left: the companion in memory has what the
     * record says from now on, in the same body and with its jobs. A throw leaves it half done, and of no use.
     */
    void becomes(DemoCompanion inMemory, Restored<ItemStack> items, CompanionRecord record);

    /** As {@link #becomes}, for a second login with no record at all: it has a new companion's kit and rations. */
    void startsAnew(DemoCompanion inMemory);
}
