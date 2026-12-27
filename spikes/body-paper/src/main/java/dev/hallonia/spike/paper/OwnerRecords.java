package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.BoundedLog;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.entity.Player;

/** The records of a demo's owners, by owner, in the one way the demo was made with ({@link RecordUse}). */
interface OwnerRecords {
    /** This login joins, before its companion is made or goes on. */
    void begins(Player login);

    /** The record of this owner's login; empty if they are not here. */
    Optional<OwnerRecord> of(UUID ownerId);

    /** This owner's login is over, and its last write is done. */
    void ends(UUID ownerId);

    /** Where the demo says what its own handling of the records met: bounded, once for each cause. */
    BoundedLog log();
}
