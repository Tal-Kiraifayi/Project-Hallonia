package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.BoundedLog;
import dev.hallonia.spike.core.loop.Standstill;
import dev.hallonia.spike.paper.pack.CompanionPack;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** The records of a demo's owners, by owner, in the one way the demo was made with ({@link RecordUse}). */
interface OwnerRecords {
    /**
     * This login joins, before its companion is made or goes on.
     *
     * @return false if this very login has joined already: a doubled event, for which nothing more is to be done
     */
    boolean begins(Player login);

    /**
     * True if this very login has no record here any more, or never had one: its quit is done, a newer login of the
     * same owner has begun, or its record could not be set up. Its late events change nothing of another login's.
     */
    boolean isOver(Player login);

    /** The join of this owner's login is over, and they have no companion. */
    void nobodyCame(UUID ownerId);

    /** The record of this owner's login; empty if they are not here. */
    Optional<OwnerRecord> of(UUID ownerId);

    /**
     * Whether the pack's word is the record in this owner's login, so that anything may go into the pack and be handed
     * over from it. The one place that answers it: false while a record is frozen, closed or not this login's.
     *
     * @param present the login that is on the server and in the companion's seat; else empty
     */
    boolean isOpen(UUID ownerId, Optional<Player> present);

    /**
     * Why this owner's companion stands still: the record of the present login is frozen. Empty for one that is closed,
     * whose quit still hands things over, and always where the records are shadows.
     *
     * @param present as for {@link #isOpen}
     */
    Optional<Standstill> standstill(UUID ownerId, Optional<Player> present);

    /**
     * Whether an item may move after a write that came to this. A shadow's never holds a move back; a live record's
     * does unless it is held: one that was skipped threw nothing, and yet nothing holds the pack.
     */
    boolean letsMoveOn(WriteOutcome before);

    /**
     * The door of this owner's companion's pack.
     *
     * @param present the login that is on the server and in the companion's seat, if this companion is the owner's now;
     *     else empty
     * @return why this may not come in, a line for the owner; null if it may
     */
    String refusal(UUID ownerId, Optional<Player> present, DemoCompanion companion, List<ItemStack> incoming,
                   List<ItemStack> displaced, CompanionPack.Door.Move move);

    /** This owner's login is over, and its last write, if there is a companion, is done. */
    void ends(UUID ownerId);

    /** This owner's companion is no longer in the session: nothing in memory is left to go on with. */
    void companionEnded(UUID ownerId);

    /** The demo is over, and so is every login: nothing goes on beside the server's thread, and nobody waits for it. */
    void demoEnds();

    /** Where the demo says what its own handling of the records met: bounded, once for each cause. */
    BoundedLog log();
}
