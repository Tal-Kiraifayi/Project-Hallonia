package dev.hallonia.spike.core;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import java.util.function.ObjIntConsumer;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/**
 * What a companion that takes the place of another does with the other's pack: every slot is handed over on its own,
 * and what one slot throws never stops the next. Nothing the owner owns may be lost or doubled, so each slot ends in
 * one of four ways: the item is in the same slot of the new pack and gone from the old; it is on the ground beside the
 * owner; it is on the ground where the companion stands; or it is lost and the log names the slot and the item.
 *
 * <p>For each slot, in the order given: the item is read. Nothing, or a marker, is passed over. A copy is put in the
 * new pack's same slot. If that throws, the new slot is looked at: if it holds the item after all, that is done; if it
 * does not, or looking throws, the item is dropped beside the owner, then, if that throws, where the companion stands.
 * Then the old slot is cleared; a throw there is logged. A slot that cannot be read is logged with its number and
 * counted as lost, as the item in it is not known to be safe. An item that could not be dropped at all stays in the old
 * slot, which is not cleared: it is on the ground nowhere and in the new pack nowhere, so clearing it would only hide it.
 *
 * <p>The game's types are not known here: the caller gives how to read, copy, write, look at, drop and clear.
 *
 * @param <T> one item, as the caller's game has it
 */
public final class SlotHandOver<T> {
    /** Looks at one slot of the new pack. */
    @FunctionalInterface
    public interface SlotLook<T> {
        /** True if the slot of the new pack holds this item. */
        boolean holds(int slot, T item);
    }

    /**
     * What the caller gives: each is one step on one slot, and may throw.
     *
     * @param read the item in an old slot; null if there is none
     * @param isNothing true for an item that is nothing, as an empty stack is
     * @param isMarker true for a marker, which is not an item and never leaves a screen
     * @param copy a copy of an item, which is what is put in the new pack
     * @param putInNew puts the item in the new pack's slot
     * @param look looks at the new pack's slot
     * @param dropBesideOwner drops the item on the ground beside the owner
     * @param dropWhereItStands drops the item on the ground where the companion stands
     * @param clearOld empties the old pack's slot
     * @param describe the item, for the log
     * @param log where a line goes
     */
    public record Ports<T>(IntFunction<T> read, Predicate<T> isNothing, Predicate<T> isMarker, UnaryOperator<T> copy,
                           ObjIntConsumer<T> putInNew, SlotLook<T> look, Consumer<T> dropBesideOwner,
                           Consumer<T> dropWhereItStands, IntConsumer clearOld, Function<T, String> describe,
                           Consumer<String> log) {
    }

    /**
     * What came of it, in stacks.
     *
     * @param dropped how many stacks are on the ground, beside the owner or where the companion stands
     * @param lost how many could not be saved: a slot that could not be read, or an item that could not be dropped
     */
    public record Result(int dropped, int lost) {
    }

    private final Ports<T> ports;
    private int dropped;
    private int lost;

    private SlotHandOver(Ports<T> ports) {
        this.ports = ports;
    }

    /** Hands over each of these slots, in this order, and says how many stacks were dropped and how many lost. */
    public static <T> Result carry(List<Integer> slots, Ports<T> ports) {
        SlotHandOver<T> run = new SlotHandOver<>(ports);
        for (int slot : slots) {
            run.handOver(slot);
        }
        return new Result(run.dropped, run.lost);
    }

    private void handOver(int slot) {
        T item;
        try {
            item = ports.read().apply(slot);
            if (item == null || ports.isNothing().test(item) || ports.isMarker().test(item)) {
                return;
            }
        } catch (RuntimeException unreadable) {
            lost++;
            say("slot " + slot + " could not be read, so what it holds is not handed over: " + unreadable);
            return;
        }
        if (!putSomewhere(slot, item)) {
            return;
        }
        try {
            ports.clearOld().accept(slot);
        } catch (RuntimeException notCleared) {
            say("slot " + slot + " of the old pack could not be cleared: " + notCleared);
        }
    }

    /** True if the item is safe: in the new pack, or on the ground. */
    private boolean putSomewhere(int slot, T item) {
        try {
            ports.putInNew().accept(ports.copy().apply(item), slot);
            return true;
        } catch (RuntimeException refused) {
            say("slot " + slot + " could not be put in the new pack: " + refused);
        }
        if (newSlotHolds(slot, item)) {
            return true;
        }
        return drop(slot, item);
    }

    private boolean newSlotHolds(int slot, T item) {
        try {
            return ports.look().holds(slot, item);
        } catch (RuntimeException unseen) {
            say("slot " + slot + " of the new pack could not be looked at: " + unseen);
            return false;
        }
    }

    private boolean drop(int slot, T item) {
        try {
            ports.dropBesideOwner().accept(item);
            dropped++;
            return true;
        } catch (RuntimeException notDropped) {
            say("slot " + slot + " could not be dropped beside the owner: " + notDropped);
        }
        try {
            ports.dropWhereItStands().accept(item);
            dropped++;
            return true;
        } catch (RuntimeException notDropped) {
            say("slot " + slot + " could not be dropped where the companion stands: " + notDropped);
        }
        lost++;
        say("slot " + slot + " is lost: " + describe(item));
        return false;
    }

    private String describe(T item) {
        try {
            return ports.describe().apply(item);
        } catch (RuntimeException unknown) {
            return "an item that could not be described";
        }
    }

    private void say(String line) {
        try {
            ports.log().accept(line);
        } catch (RuntimeException unheard) {
            // A log that throws must not stop the hand-over of the next slot.
        }
    }
}
