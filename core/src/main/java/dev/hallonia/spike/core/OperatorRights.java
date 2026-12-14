package dev.hallonia.spike.core;

import java.util.UUID;

/**
 * The game's operator right, given and taken back by a player's id, whether the player is online or not. A port of
 * {@link VisitOperatorRights}; each platform answers it with its own operator list.
 */
public interface OperatorRights {
    /** Makes the player an operator. Throws an unchecked exception when the game refuses. */
    void give(UUID player);

    /** Takes the player's operator right away. Throws an unchecked exception when the game refuses. */
    void takeBack(UUID player);
}
