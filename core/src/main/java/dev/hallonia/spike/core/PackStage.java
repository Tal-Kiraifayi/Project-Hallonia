package dev.hallonia.spike.core;

import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import java.util.function.ObjIntConsumer;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/**
 * The first half of what {@code /companion fresh}, and the replacement of a companion whose tick kept throwing, do with
 * a pack: a new pack that nobody can see or reach is filled
 * with copies of what the old pack holds, and the old pack is not touched. Which pack has the word at each moment:
 * <ol>
 *   <li>While this runs, and after it says no, the OLD pack has the word on every item; what is in the new pack is
 *       only a copy, in a pack that is thrown away.</li>
 *   <li>Only when it says yes, every slot is surely in the new pack, and the caller may swap: from the swap the NEW
 *       pack has the word, and the old pack is retired ({@code PackHandOver} of the platform).</li>
 * </ol>
 * Nothing is dropped, so nothing can be doubled or lost: an item has one place that counts at each moment. A step that
 * is uncertain, a read that throws, a write that threw whether or not it landed and cannot be seen to have, a look that
 * throws, or a slot that holds something else after the write, says no at once.
 *
 * <p>It says no rather than drop what it cannot see in the new pack: a write that landed and threw, with a look that
 * threw, would then be held and dropped both (TD-40, as the replacement once did).
 *
 * @param <T> one item, as the caller's game has it
 */
public final class PackStage<T> {
    /**
     * What the caller gives: each is one step on one slot, and may throw.
     *
     * @param read the item in an old slot; null if there is none
     * @param isNothing true for an item that is nothing, as an empty stack is
     * @param isMarker true for a marker, which is not an item and never leaves a screen
     * @param copy a copy of an item, which is what is put in the new pack
     * @param putInNew puts the item in the new pack's slot
     * @param lookInNew what the new pack's slot holds
     * @param same true if what was looked at is the item that was put there
     * @param log where a line goes
     */
    public record Ports<T>(IntFunction<T> read, Predicate<T> isNothing, Predicate<T> isMarker, UnaryOperator<T> copy,
                           ObjIntConsumer<T> putInNew, IntFunction<T> lookInNew, BiPredicate<T, T> same,
                           Consumer<String> log) {
    }

    private final Ports<T> ports;

    private PackStage(Ports<T> ports) {
        this.ports = ports;
    }

    /** True if every slot's item is surely in the new pack, as a copy; false at the first slot that is not sure. */
    public static <T> boolean fill(List<Integer> slots, Ports<T> ports) {
        PackStage<T> run = new PackStage<>(ports);
        for (int slot : slots) {
            if (!run.stage(slot)) {
                return false;
            }
        }
        return true;
    }

    private boolean stage(int slot) {
        T item;
        try {
            item = ports.read().apply(slot);
            if (item == null || ports.isNothing().test(item) || ports.isMarker().test(item)) {
                return true;
            }
        } catch (RuntimeException unreadable) {
            say("slot " + slot + " could not be read, so the pack is not staged: " + unreadable);
            return false;
        }
        try {
            ports.putInNew().accept(ports.copy().apply(item), slot);
        } catch (RuntimeException refused) {
            say("slot " + slot + " could not be put in the staged pack, so it is not staged: " + refused);
            return false;
        }
        try {
            if (ports.same().test(item, ports.lookInNew().apply(slot))) {
                return true;
            }
            say("slot " + slot + " of the staged pack does not hold what was put there");
        } catch (RuntimeException unseen) {
            say("slot " + slot + " of the staged pack could not be looked at, so it is not sure: " + unseen);
        }
        return false;
    }

    private void say(String line) {
        try {
            ports.log().accept(line);
        } catch (RuntimeException unheard) {
            // A log that throws changes nothing.
        }
    }
}
