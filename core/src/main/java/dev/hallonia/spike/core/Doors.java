package dev.hallonia.spike.core;

import java.util.List;
import java.util.Optional;

/**
 * The port through which the door rules ask about and move doors and gates, in plain values. A door is known by its
 * world and its place, a door by its lower half. The game side says what is a wooden door or a gate, and may refuse to
 * open one (a plugin forbids it). Asking never loads a chunk.
 */
public interface Doors {
    /** A door or gate by its world's name and the cell of its lower half. */
    record Place(String world, Cell cell) {
    }

    /** Whether the space that a door would fill when closed is free of anything alive. */
    enum Space { FREE, TAKEN, UNKNOWN }

    /** True if a closed door or gate that a hand may open stands here. */
    boolean isClosedAndOpenable(Place place);

    /**
     * Opens it, for a body that comes from {@code cameFrom}. What stands there right after, as {@link #dataAt} says it,
     * read as part of the opening; empty only if it was refused, and then it stays shut.
     */
    Optional<String> open(Place place, Cell cameFrom);

    /** Closes it. */
    void close(Place place);

    /** What stands here now, as text that is equal when the block's data is equal; empty if its chunk is not loaded. */
    Optional<String> dataAt(Place place);

    /** The players in this door's world, at least all those within {@link OpenedDoors#NEAR_BLOCKS} of it. */
    List<Position> playersNear(Place place);

    /** Whether the space that it would fill when closed is free: both halves of a door, a gate at its full height. */
    Space spaceWhenClosed(Place place);
}
