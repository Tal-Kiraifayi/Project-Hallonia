package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Arrival;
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
     * new one is put beside its owner. Joining differs: it aims at where the body last stood, or the nearest
     * standing place to it, and with none at its owner's respawn point or the world's spawn ({@link Arrival}).
     * Returns the new one.
     */
    DemoCompanion makeFresh(Player owner);
}
