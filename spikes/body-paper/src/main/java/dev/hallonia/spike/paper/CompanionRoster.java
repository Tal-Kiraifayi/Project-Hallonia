package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Arrival;
import dev.hallonia.spike.core.DragImage;
import dev.hallonia.spike.paper.pack.CompanionPack;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** What the demo's listeners and command need to know about the companions, and nothing more. */
interface CompanionRoster {
    /** The companion of this player, or null if the player has none. */
    DemoCompanion of(UUID ownerId);

    Collection<DemoCompanion> all();

    /** Whose companion this is the body of, if it is one's. */
    Optional<UUID> ownerOf(Mannequin body);

    /** True if this owner's login, the one their companion belongs to now, is on the server. */
    boolean isHere(UUID ownerId);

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
     * in the pack's window, as the window closes. It says what came of it. An exception is contained, and answered
     * with {@link WriteOutcome#FAILED}; an Error goes on to the caller.
     */
    WriteOutcome recordNow(UUID ownerId);

    /**
     * True if this very player, not only one of this id, is the owner's login that is on the server now. Asked of an
     * event's own player before what is kept by the owner's id is touched for it.
     */
    boolean isThePresentLogin(org.bukkit.entity.HumanEntity who);

    /**
     * True if this very player, not only one of this id, is the login that the pack's companion belongs to now: the
     * event's own player is compared with the seat's, so that a view another plugin opened for someone else is no one's.
     */
    boolean ownsPack(org.bukkit.entity.HumanEntity who, CompanionPack pack);

    /**
     * A click that can put the cursor into the pack is under way (section 10.4): from now every write counts the cursor
     * beside the pack, until {@link #moveEnded}. Writes now, and says what came of it.
     */
    WriteOutcome moveUnderWay(UUID ownerId);

    /** As {@link #moveUnderWay}, for a drag into the pack: the writes have the pack as the drag will leave it. */
    WriteOutcome dragUnderWay(UUID ownerId, DragImage<ItemStack> image);

    /** Whether a move may go on after the write before it came to this ({@link OwnerRecords#letsMoveOn}). */
    boolean letsMoveOn(WriteOutcome before);

    /** The end of a click under way only, if there is one: a drag's image is left, it ends itself. */
    void clickEnded(UUID ownerId);

    /** The end of the move under way, if any: the pack is read after the move and written without the cursor. */
    void moveEnded(UUID ownerId);
}
