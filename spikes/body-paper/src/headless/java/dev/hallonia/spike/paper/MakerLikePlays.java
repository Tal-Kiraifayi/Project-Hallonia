package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.CompanionRecord;
import dev.hallonia.spike.core.Restored;
import org.bukkit.inventory.ItemStack;

/**
 * A maker of a check's own companions that leaves to play's {@link CompanionMaker} what no check changes: the name, and
 * what a second login makes of the companion in memory. How a companion is made is the check's.
 */
abstract class MakerLikePlays implements StoredPackMaker {
    private final CompanionMaker plays;

    MakerLikePlays(CompanionMaker plays) {
        this.plays = plays;
    }

    @Override
    public final String name() {
        return plays.name();
    }

    @Override
    public final void becomes(DemoCompanion inMemory, Restored<ItemStack> items, CompanionRecord record) {
        plays.becomes(inMemory, items, record);
    }

    @Override
    public final void startsAnew(DemoCompanion inMemory) {
        plays.startsAnew(inMemory);
    }
}
