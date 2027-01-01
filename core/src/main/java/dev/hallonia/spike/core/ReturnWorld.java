package dev.hallonia.spike.core;

import java.util.Optional;

/**
 * What a dead companion's return asks of the game ({@link Respawn}): where its owner is, where their home is, and
 * whether a monster is near a place. Each ask is answered as it is at that moment, on the server thread. Only
 * {@link #respawnPoint} may load a chunk, the one the respawn point is in, as a player's own respawn there would load
 * it; every other ask loads nothing.
 */
public interface ReturnWorld {
    /** True while the owner is dead, on the respawn screen too. */
    boolean isOwnerDead();

    /** True if the owner is in the Nether or the End; asked only while {@link #ownerAt} has a place. */
    boolean isOwnerInNetherOrEnd();

    /** Where the owner is; empty if their place has no world to measure in. */
    Optional<Position> ownerAt();

    /** The owner's own respawn point as the game has it now, where a player would stand up; empty if they have none. */
    Optional<Home> respawnPoint();

    /** The world's spawn, where a player without a respawn point comes back; empty if its world is not loaded. */
    Optional<Standing> worldSpawn();

    /** True if a living monster is within {@link MonsterClearance#BLOCKS} of this place, up and down too. */
    boolean isMonsterNear(Position at);
}
