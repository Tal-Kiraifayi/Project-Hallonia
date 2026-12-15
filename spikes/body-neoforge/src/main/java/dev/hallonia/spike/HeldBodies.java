package dev.hallonia.spike;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * The ids of the companion bodies the mod is making or holds on this server, one set for the whole server. The maker
 * adds a body's id before the body enters its level; taking the body out drops it, whatever the game then does with the
 * body. A mannequin whose chunk drops below full is saved with that chunk and comes back from the save, a new object
 * with the same id, when the chunk is full again: this set is what tells such a copy, and one made by hand with the
 * companion's tag, from a body the mod holds. Asked and changed on the server thread only.
 *
 * @platform.neoforge not-saved: No per-entity "not saved" member in 26.3: Entity#shouldBeSaved turns only on the
 *     removal reason, a passenger and a single-player vehicle, and EntityType#canSerialize is per type (26.3 source); a
 *     body is saved with its chunk like any mannequin and comes back from the save (Tested on 26.3). The mod keeps the
 *     ids it holds instead (this set). The refusal at entry of a tagged body whose id it does not hold, which keeps a
 *     saved copy out, is not built yet: until then a body saved with its chunk comes back. Tested headless for the set
 *     (mannequin_taken_out_is_gone_and_not_held, mannequin_below_full_is_not_in_the_world).
 */
final class HeldBodies {
    private final Set<UUID> ids = new HashSet<>();

    void add(UUID id) {
        ids.add(id);
    }

    void drop(UUID id) {
        ids.remove(id);
    }

    boolean holds(UUID id) {
        return ids.contains(id);
    }
}
