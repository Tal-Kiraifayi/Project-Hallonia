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
 * <p>Only {@link #of} makes one, so a piece is in it either as an item or as unread bytes, never as both, and
 * {@link RecordKeeper#open} can be given no other unread pieces than those of the pack that was made with them. A
 * second login that finds the record as the quit left it restores nothing: {@link RecordKeeper#openOnThePackInMemory}.
 *
 * @param <I> the platform's item
 */
public final class Restored<I> {
    private final Map<Integer, I> slots;
    private final List<I> beside;
    private final List<CompanionRecord.Unread> unread;

    private Restored(Map<Integer, I> slots, List<I> beside, List<CompanionRecord.Unread> unread) {
        this.slots = Collections.unmodifiableMap(slots);
        this.beside = List.copyOf(beside);
        this.unread = List.copyOf(unread);
    }

    /** The items by slot. */
    public Map<Integer, I> slots() {
        return slots;
    }

    /** The companion's items that are in no slot. */
    public List<I> beside() {
        return beside;
    }

    /** The bytes that could not be read this time, with their slot. */
    public List<CompanionRecord.Unread> unread() {
        return unread;
    }

    /**
     * What was unread before is tried again. Once read it leaves {@code unread} and goes to its slot, or beside the
     * pack if an item that could be read has that slot.
     *
     * @param decode the item of these bytes; empty if this server cannot read them. It gets a copy, so nothing it does
     *     to them reaches the bytes that are kept. A throw goes on to the caller
     */
    public static <I> Restored<I> of(CompanionRecord record, Function<byte[], Optional<I>> decode) {
        Map<Integer, I> slots = new TreeMap<>();
        List<I> beside = new ArrayList<>();
        List<CompanionRecord.Unread> unread = new ArrayList<>();
        record.slots().forEach((slot, bytes) -> decode.apply(bytes.clone()).ifPresentOrElse(
                item -> slots.put(slot, item),
                () -> unread.add(new CompanionRecord.Unread(slot, bytes))));
        for (byte[] bytes : record.beside()) {
            decode.apply(bytes.clone()).ifPresentOrElse(beside::add,
                    () -> unread.add(new CompanionRecord.Unread(CompanionRecord.BESIDE, bytes)));
        }
        for (CompanionRecord.Unread before : record.unread()) {
            decode.apply(before.bytes().clone()).ifPresentOrElse(item -> {
                if (before.slot() == CompanionRecord.BESIDE || slots.putIfAbsent(before.slot(), item) != null) {
                    beside.add(item);
                }
            }, () -> unread.add(before));
        }
        return new Restored<>(slots, beside, unread);
    }
}
