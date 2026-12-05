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
     * Ends this player's companion, errand and all, and gives them a new one exactly as joining does, with
     * nothing of the old pack. Returns the new one.
     */
    DemoCompanion makeFresh(Player owner);
}
