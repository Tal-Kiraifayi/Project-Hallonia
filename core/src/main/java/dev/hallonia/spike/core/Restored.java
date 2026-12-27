package dev.hallonia.spike.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Function;

/**
 * What a stored record comes to when a pack is restored from it (the stored-record page of bug #434, sections 5 and
 * 10.2): each item once, in its slot, beside the pack, or still as bytes nobody here can read. It places and never
 * adds, so a second restore of the same record is the same pack. Hypothesis: nobody calls it yet; the Paper adapter
 * has the same rule in its {@code PlayerRecord.Items} until a join reads the record.
 *
 * @param slots the items by slot
 * @param beside the companion's items that are in no slot
 * @param unread the bytes that could not be read this time, with their slot, for {@link RecordKeeper#open}
 * @param <I> the platform's item
 */
public record Restored<I>(Map<Integer, I> slots, List<I> beside, List<CompanionRecord.Unread> unread) {
    public Restored {
        slots = Collections.unmodifiableMap(new TreeMap<>(slots));
        beside = List.copyOf(beside);
        unread = List.copyOf(unread);
    }

    /**
     * What was unread before is tried again. Once read it leaves {@code unread} and goes to its slot, or beside the
     * pack if an item that could be read has that slot.
     *
     * @param decode the item of these bytes; empty if this server cannot read them. A throw goes on to the caller
     */
    public static <I> Restored<I> of(CompanionRecord record, Function<byte[], Optional<I>> decode) {
        Map<Integer, I> slots = new TreeMap<>();
        List<I> beside = new ArrayList<>();
        List<CompanionRecord.Unread> unread = new ArrayList<>();
        record.slots().forEach((slot, bytes) -> decode.apply(bytes).ifPresentOrElse(
                item -> slots.put(slot, item),
                () -> unread.add(new CompanionRecord.Unread(slot, bytes))));
        for (byte[] bytes : record.beside()) {
            decode.apply(bytes).ifPresentOrElse(beside::add,
                    () -> unread.add(new CompanionRecord.Unread(CompanionRecord.BESIDE, bytes)));
        }
        for (CompanionRecord.Unread before : record.unread()) {
            decode.apply(before.bytes()).ifPresentOrElse(item -> {
                if (before.slot() == CompanionRecord.BESIDE || slots.putIfAbsent(before.slot(), item) != null) {
                    beside.add(item);
                }
            }, () -> unread.add(before));
        }
        return new Restored<>(slots, beside, unread);
    }
}
