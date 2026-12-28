package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Expectations: the stored-record page, section 3: only a slot that changed is turned into bytes again. Items here are
 * strings; their bytes are their characters.
 */
class ChangedSlotsTest {
    private final List<String> encodedItems = new ArrayList<>();
    private final ChangedSlots<String> changes = new ChangedSlots<>(item -> item, String::equals, item -> {
        if (item.equals("bad")) {
            throw new IllegalArgumentException("cannot");
        }
        encodedItems.add(item);
        return item.getBytes();
    });

    @Test
    void onlyAChangedSlotIsEncodedAgain() {
        changes.update(Map.of(0, "sword", 1, "bread", 2, "log"));
        encodedItems.clear();
        ChangedSlots.Result result = changes.update(Map.of(0, "sword", 1, "bread", 2, "plank"));
        assertEquals(List.of("plank"), encodedItems);
        assertEquals(1, result.encoded());
        assertEquals("plank", new String(result.slots().get(2)));
        assertEquals("sword", new String(result.slots().get(0)));
        assertTrue(result.changed());
    }

    @Test
    void aPackThatDidNotChangeEncodesNothingAndIsNotChanged() {
        changes.update(Map.of(0, "sword"));
        encodedItems.clear();
        ChangedSlots.Result result = changes.update(Map.of(0, "sword"));
        assertEquals(List.of(), encodedItems);
        assertFalse(result.changed());
    }

    @Test
    void aSlotThatWasEmptiedIsGoneAndCountsAsAChange() {
        changes.update(Map.of(0, "sword", 1, "bread"));
        ChangedSlots.Result result = changes.update(Map.of(0, "sword"));
        assertEquals(Map.of(0, "sword").keySet(), result.slots().keySet());
        assertEquals(1, result.removed());
        assertTrue(result.changed());
    }

    @Test
    void anItemThatCannotBeEncodedIsReportedAndLeftOut() {
        ChangedSlots.Result result = changes.update(Map.of(0, "sword", 3, "bad"));
        assertEquals(List.of(3), result.failed());
        assertEquals(Map.of(0, "sword").keySet(), result.slots().keySet());
    }

    @Test
    void aSlotWhoseItemCannotBeEncodedAnymoreIsALostByteChange() {
        changes.update(Map.of(0, "sword"));
        ChangedSlots.Result result = changes.update(Map.of(0, "bad"));
        assertEquals(List.of(0), result.failed());
        assertEquals(1, result.removed());
        assertTrue(result.changed());
        assertFalse(changes.update(Map.of(0, "bad")).changed());
    }

    @Test
    void anItemChangedInPlaceAfterAWriteIsEncodedAgain() {
        ChangedSlots<StringBuilder> mutable = new ChangedSlots<>(StringBuilder::new,
                (a, b) -> a.toString().equals(b.toString()), item -> item.toString().getBytes());
        StringBuilder stack = new StringBuilder("log x37");
        mutable.update(Map.of(5, stack));
        stack.append("+1");
        ChangedSlots.Result result = mutable.update(Map.of(5, stack));
        assertEquals(1, result.encoded());
        assertEquals("log x37+1", new String(result.slots().get(5)));
    }

    @Test
    void anItemThatCannotBeEncodedIsNotTriedAgainWhileItIsTheSameItem() {
        int[] tries = new int[1];
        ChangedSlots<String> counting = new ChangedSlots<>(item -> item, String::equals, item -> {
            tries[0]++;
            throw new IllegalArgumentException("cannot");
        });
        counting.update(Map.of(3, "bad"));
        ChangedSlots.Result again = counting.update(Map.of(3, "bad"));
        assertEquals(1, tries[0]);
        assertEquals(List.of(3), again.failed());
        counting.update(Map.of(3, "other"));
        assertEquals(2, tries[0]);
    }

    /** Issue 478: a look at a pack that did not change encodes nothing, however often it is made. */
    @Test
    void oneHundredIdleLooksEncodeNothing() {
        Map<Integer, String> pack = Map.of(0, "sword", 1, "bread", 2, "log");
        changes.update(pack);
        encodedItems.clear();
        for (int tick = 0; tick < 100; tick++) {
            assertFalse(changes.update(pack).changed());
        }
        assertEquals(List.of(), encodedItems);
    }

    /** Never missed: an item altered in place is no longer equal to the copy kept of it, so the next look sees it. */
    @Test
    void anItemAlteredInPlaceIsSeenAtTheNextLook() {
        List<String> encodedNow = new ArrayList<>();
        ChangedSlots<StringBuilder> mutable = new ChangedSlots<>(StringBuilder::new,
                (kept, now) -> kept.toString().contentEquals(now), item -> {
                    encodedNow.add(item.toString());
                    return item.toString().getBytes();
                });
        StringBuilder sword = new StringBuilder("sword 0");
        mutable.update(Map.of(0, sword));
        encodedNow.clear();
        sword.append(" damaged");
        ChangedSlots.Result result = mutable.update(Map.of(0, sword));
        assertTrue(result.changed());
        assertEquals(List.of("sword 0 damaged"), encodedNow);
        assertEquals("sword 0 damaged", new String(result.slots().get(0)));
    }

    /**
     * The case as it happened: fails if the bytes are removed after the copy (the old way, together with a clean-up
     * over the copies only). It passes with the clean-up over the bytes' keys taken out alone: that clean-up is
     * defensive, since no path leaves bytes without a copy once they are removed first (see the test of the order).
     */
    @Test
    void aSlotWhoseNewItemCannotBeEncodedNorCopiedLosesTheOldBytesAtOnce() {
        ChangedSlots<String> stubborn = new ChangedSlots<>(item -> {
            if (item.equals("bad")) {
                throw new IllegalStateException("cannot copy");
            }
            return item;
        }, String::equals, item -> {
            if (item.equals("bad")) {
                throw new IllegalArgumentException("cannot encode");
            }
            return item.getBytes();
        });
        stubborn.update(Map.of(0, "sword", 1, "bread"));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> stubborn.update(Map.of(0, "bad", 1, "bread")));
        ChangedSlots.Result emptied = stubborn.update(Map.of(1, "bread"));
        assertEquals(java.util.Set.of(1), emptied.slots().keySet(), "sword's bytes are not written again");
        assertEquals("bread", new String(emptied.slots().get(1)));
    }

    /**
     * The order alone: the copy throws once, in the catch. Fails if the bytes are removed after the copy: they are then
     * still there at the next look, which removes them and counts a removal that was already due.
     */
    @Test
    void theBytesOfASlotWhoseCopyThrowsAreRemovedBeforeTheCopyIsTried() {
        boolean[] copyThrowsOnce = {true};
        ChangedSlots<String> once = new ChangedSlots<>(item -> {
            if (item.equals("bad") && copyThrowsOnce[0]) {
                copyThrowsOnce[0] = false;
                throw new IllegalStateException("cannot copy");
            }
            return item;
        }, String::equals, item -> {
            if (item.equals("bad")) {
                throw new IllegalArgumentException("cannot encode");
            }
            return item.getBytes();
        });
        once.update(Map.of(0, "sword", 1, "bread"));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> once.update(Map.of(0, "bad", 1, "bread")));
        ChangedSlots.Result next = once.update(Map.of(0, "bad", 1, "bread"));
        assertEquals(java.util.Set.of(1), next.slots().keySet(), "the sword's bytes are gone");
        assertEquals(0, next.removed(), "nothing is removed now: it was done at the throw");
    }
}
