package dev.hallonia.spike.paper;

import java.util.Collection;
import java.util.UUID;
import org.bukkit.entity.Player;

/** What the demo's listeners and command need to know about the companions, and nothing more. */
interface CompanionRoster {
    /** The companion of this player, or null if the player has none. */
    DemoCompanion of(UUID ownerId);

    Collection<DemoCompanion> all();

    /**
     * Ends this player's companion, errand and all, and gives them a new one with nothing of the old pack. The
     * new one is put beside its owner, unlike on joining, which puts it where its body last stood ({@link Arrival}).
     * Returns the new one.
     */
    DemoCompanion makeFresh(Player owner);
}
