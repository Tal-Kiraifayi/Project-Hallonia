package dev.hallonia.spike.core;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * The ids of the companion bodies the platform's maker is making or holds on this server, one set for the whole server.
 * The maker adds a body's id before the body enters its world, and drops it again if the body is not added; taking the
 * body out drops it, whatever the game then does with the body. The entry rule of each platform lets a mannequin with
 * the companion's tag into a world only while this set holds its id. Asked and changed on the server thread only.
 *
 * <p>The mod still has its own copy of this class until issue #283 (TD-38).
 */
public final class HeldBodies {
    private final Set<UUID> ids = new HashSet<>();

    public void add(UUID id) {
        ids.add(id);
    }

    public void drop(UUID id) {
        ids.remove(id);
    }

    public boolean holds(UUID id) {
        return ids.contains(id);
    }
}
