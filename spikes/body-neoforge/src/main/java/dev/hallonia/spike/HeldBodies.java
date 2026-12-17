package dev.hallonia.spike;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * The ids of the companion bodies the mod is making or holds on this server, one set for the whole server. The maker
 * adds a body's id before the body enters its level, and drops it again if the body is not added; taking the body out
 * drops it, whatever the game then does with the body. A mannequin whose chunk drops below full is saved with that
 * chunk, and its copy is read back from the save, a new object with the same id, when the chunk is full again: the
 * entry rule ({@link BodyEntry}) keeps such a copy out by the save it comes from, and a mannequin made by hand with the
 * companion's tag by its id, which this set does not hold. Asked and changed on the server thread only.
 *
 * @platform.neoforge not-saved: No per-entity "not saved" member in 26.3: Entity#shouldBeSaved turns only on the
 *     removal reason, a passenger and a single-player vehicle, and EntityType#canSerialize is per type (26.3 source); a
 *     body is saved with its chunk like any mannequin (Tested on 26.3). The mod keeps the ids it holds instead (this
 *     set), and refuses at entry a tagged mannequin that comes from a save or whose id it does not hold (body-entry),
 *     so the saved copy does not come back. The maker drops a body's id on every way out that does not add the body
 *     (Read). At an ordinary stop the session takes every body out before the chunks are saved; a crash posts no
 *     stopping event, so the bodies are then saved with their chunks and refused at the next start (Read, 26.3 and
 *     NeoForge source, not run). Tested headless for the set (mannequin_taken_out_is_gone_and_not_held,
 *     mannequin_below_full_is_not_in_the_world) and for the refusal of the saved copy
 *     (session_tagged_mannequin_does_not_enter_unless_the_maker_added_it).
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
