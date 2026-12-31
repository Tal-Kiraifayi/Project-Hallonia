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

    /** What came of trying to open a door, and, if it is open now, what stands there as {@link #dataAt} says it. */
    record Opening(Result result, Optional<String> dataAfter) {
        public enum Result {
            /** It is open now, whoever moved it while it was asked about: it is the companion's to close. */
            OPENED,
            /** The body's owner may not open it: it stays shut. */
            FORBIDDEN,
            /** Nothing was decided, as the owner can't be asked now: it stays shut, and is tried again soon. */
            NOT_NOW
        }

        public static final Opening FORBIDDEN = new Opening(Result.FORBIDDEN, Optional.empty());
        public static final Opening NOT_NOW = new Opening(Result.NOT_NOW, Optional.empty());

        public static Opening opened(String dataAfter) {
            return new Opening(Result.OPENED, Optional.of(dataAfter));
        }
    }

    /** True if a closed door or gate that a hand may open stands here. */
    boolean isClosedAndOpenable(Place place);

    /**
     * The door or gate that a hand may move and that is in this cell, open or shut, by its lower half; empty if there
     * is none, or its chunk is not loaded.
     */
    Optional<Place> doorAt(String world, Cell cell);

    /**
     * Opens it, for a body that comes from {@code cameFrom}, if the body's owner may. What stands there after is read
     * as part of the opening.
     */
    Opening open(Place place, Cell cameFrom);

    /** Closes it. */
    void close(Place place);

    /** What stands here now, as text that is equal when the block's data is equal; empty if its chunk is not loaded. */
    Optional<String> dataAt(Place place);

    /** The players in this door's world, at least all those within {@link OpenedDoors#NEAR_BLOCKS} of it. */
    List<Position> playersNear(Place place);

    /** Whether the space that it would fill when closed is free: both halves of a door, a gate at its full height. */
    Space spaceWhenClosed(Place place);
}
