package dev.hallonia.spike;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import java.util.List;

/**
 * A list whose entries are each written on their own. One that cannot be written is left out, and the game's log says
 * so: an error with nothing to write beside it would leave the whole pack out of its owner's file.
 *
 * @param entry one of them
 * @param where where they lie, in words for the log
 */
record EachOnItsOwn<E>(Codec<E> entry, String where) implements Codec<List<E>> {
    @Override
    public <T> DataResult<Pair<List<E>, T>> decode(DynamicOps<T> ops, T stored) {
        return entry.listOf().decode(ops, stored);
    }

    @Override
    public <T> DataResult<T> encode(List<E> entries, DynamicOps<T> ops, T prefix) {
        List<E> writable = entries.stream().filter(one -> entry.encodeStart(ops, one).isSuccess()).toList();
        DataResult<T> written = entry.listOf().encode(writable, ops, prefix);
        int leftOut = entries.size() - writable.size();
        return leftOut == 0 ? written : written.flatMap(list ->
                DataResult.error(() -> leftOut + " of the pieces " + where + " cannot be written", list));
    }
}
