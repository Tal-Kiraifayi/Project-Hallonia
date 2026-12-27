package dev.hallonia.spike.core;

import java.util.Collection;
import java.util.List;

/**
 * The keys and values of a stored record, with no game class: the shape of a game's persistent data container (a
 * key holds a number, a byte array or a list of nested containers). The Paper adapter wraps the player's container; a
 * test uses a map. A getter gives null when the key is absent or holds a value of another kind; {@link #has} tells
 * those two apart from a key that is there.
 */
public interface RecordStore {
    boolean has(String key);

    Integer integer(String key);

    Double decimal(String key);

    byte[] bytes(String key);

    List<RecordStore> list(String key);

    void putInteger(String key, int value);

    void putDecimal(String key, double value);

    void putBytes(String key, byte[] value);

    void putList(String key, List<RecordStore> value);

    void remove(String key);

    /**
     * About how many bytes the store holds under keys that are not in {@code ownKeys}: key names and values, nested
     * rows included. Keys a newer version added stay in the container and count for its size. A value that cannot be
     * measured is charged as over the bound ({@code RecordBound.BYTES + 1}): the store says so rather than guess low.
     */
    long bytesOutside(Collection<String> ownKeys);

    /** A new, empty store of the same kind, for a row of a list. */
    RecordStore child();
}
