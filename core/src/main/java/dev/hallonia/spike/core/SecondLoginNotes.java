package dev.hallonia.spike.core;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Which players were just kicked because a second login of the same account took their place (#270). A platform that
 * learns the cause before the quit notes the player's id; at the quit it takes the note: noted means the leave is
 * {@link CompanionSession#leftForSecondLogin}, otherwise it is {@link CompanionSession#left}. A note does not outlive
 * the quit or the next join of that id, so a kick that something cancels later cannot mark a later, ordinary quit. No
 * game class here: ids only. Safe to call from any thread.
 */
public final class SecondLoginNotes {
    private final Set<UUID> noted = ConcurrentHashMap.newKeySet();

    /** The player was kicked because a second login of the same account took their place. */
    public void kickedForSecondLogin(UUID id) {
        noted.add(id);
    }

    /** The player joined: a note from before is stale. */
    public void joined(UUID id) {
        noted.remove(id);
    }

    /** The player quit: true if they were noted, and the note is gone. */
    public boolean takeAtQuit(UUID id) {
        return noted.remove(id);
    }
}
