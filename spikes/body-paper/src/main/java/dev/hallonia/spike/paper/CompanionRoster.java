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

    /** True while this player's companion leaves by itself and its body has not gone out of the world yet. */
    boolean isLeaving(UUID ownerId);

    /** True once this player's companion has left by itself and is put away, until it comes back. */
    boolean isPutAway(UUID ownerId);

    /**
     * Brings this player's companion back, if it is put away: it is ticked again, and its own tick makes its body
     * beside them. True if it was put away.
     */
    boolean bringBack(UUID ownerId);

    /**
     * Ends this player's companion, errand and all, and gives them a new one with nothing of the old pack. The
     * new one is put beside its owner. Joining differs: it aims at where the body last stood, or the nearest
     * standing place to it, and with none at its owner's respawn point or the world's spawn ({@link Arrival}).
     * Returns the new one.
     */
    DemoCompanion makeFresh(Player owner);

    /**
     * Writes the owner's companion's record now, outside the tick: after a tidying, after a click that moved something
     * in the pack's window, as the window closes. Contained: it throws nothing.
     */
    void recordNow(UUID ownerId);
}
