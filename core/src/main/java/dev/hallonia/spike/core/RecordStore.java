package dev.hallonia.spike.core;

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

    /** A new, empty store of the same kind, for a row of a list. */
    RecordStore child();
}
