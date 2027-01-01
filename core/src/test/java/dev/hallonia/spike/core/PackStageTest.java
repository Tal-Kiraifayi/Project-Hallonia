package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/**
 * What the stage of {@code /companion fresh} decides, with strings as items. Slot 17 stands for a carried slot, 38 for
 * a worn one, 40 for a held one. The old pack is only read: there is no port that writes to it, so "the old one is not
 * touched" holds by construction, and every test counts what the player could reach after the stage said no: the old
 * pack's items, once each.
 */
class PackStageTest {
    private static final int CARRIED = 17;
    private static final int WORN = 38;
    private static final int HELD = 40;
    private static final List<Integer> KINDS = List.of(CARRIED, WORN, HELD);

    private final Map<Integer, String> old = new TreeMap<>(Map.of(CARRIED, "diamond", WORN, "chestplate", HELD, "sword",
            0, "marker", 1, ""));
    private final Map<Integer, String> staged = new TreeMap<>();
    private final List<String> log = new ArrayList<>();
    private int badSlot = -1;
    private Fault fault = Fault.NONE;
    private boolean logThrows;

    /** What goes wrong at the bad slot. */
    private enum Fault {
        NONE,
        /** The write throws and nothing landed. */
        REFUSED,
        /** The write lands and then throws; the look works. */
        LANDS_THEN_THROWS,
        /** The write lands and then throws, and the look throws too: the two faults of the review, together. */
        LANDS_THEN_THROWS_AND_LOOK_THROWS,
        /** The write never lands and does not throw: the look shows nothing. */
        NEVER_LANDS,
        /** The write lands something else. */
        LANDS_ANOTHER,
        /** The read throws. */
        READ_THROWS
    }

    private boolean stage() {
        return PackStage.fill(List.of(0, 1, CARRIED, WORN, HELD), new PackStage.Ports<String>(
                slot -> {
                    if (slot == badSlot && fault == Fault.READ_THROWS) {
                        throw new IllegalStateException("read");
                    }
                    return old.get(slot);
                },
                String::isEmpty,
                "marker"::equals,
                String::toString,
                (item, slot) -> {
                    if (slot == badSlot && fault != Fault.NONE) {
                        switch (fault) {
                            case REFUSED -> throw new IllegalStateException("refused");
                            case LANDS_THEN_THROWS, LANDS_THEN_THROWS_AND_LOOK_THROWS -> {
                                staged.put(slot, item);
                                throw new IllegalStateException("landed, then threw");
                            }
                            case NEVER_LANDS -> {
                                return;
                            }
                            case LANDS_ANOTHER -> {
                                staged.put(slot, "something else");
                                return;
                            }
                            default -> { }
                        }
                    }
                    staged.put(slot, item);
                },
                slot -> {
                    if (slot == badSlot && fault == Fault.LANDS_THEN_THROWS_AND_LOOK_THROWS) {
                        throw new IllegalStateException("look");
                    }
                    return staged.get(slot);
                },
                String::equals,
                line -> {
                    log.add(line);
                    if (logThrows) {
                        throw new IllegalStateException("log");
                    }
                }));
    }

    @Test
    void everySlotSurelyInTheStageSaysYesAndTheMarkerAndTheEmptyOneAreLeftOut() {
        assertAll(
                () -> assertTrue(stage(), log.toString()),
                () -> assertEquals(Map.of(CARRIED, "diamond", WORN, "chestplate", HELD, "sword"), staged));
    }

    /** At each kind of slot, each single fault says no, and the old pack still has each item once. */
    @Test
    void anyFaultAtAnyKindOfSlotSaysNoAndTheOldPackIsUntouched() {
        Map<Integer, String> before = new TreeMap<>(old);
        for (int slot : KINDS) {
            for (Fault one : List.of(Fault.REFUSED, Fault.LANDS_THEN_THROWS_AND_LOOK_THROWS, Fault.NEVER_LANDS,
                    Fault.LANDS_ANOTHER, Fault.READ_THROWS)) {
                staged.clear();
                badSlot = slot;
                fault = one;
                assertFalse(stage(), one + " at " + slot);
                assertEquals(before, old, "the old pack after " + one + " at " + slot);
            }
        }
    }

    /** The two faults of the review together: held in the stage and unseen. The stage goes, nothing is dropped. */
    @Test
    void aWriteThatLandsAndThrowsWithALookThatThrowsSaysNoSoTheItemIsInOnePlaceOnly() {
        badSlot = CARRIED;
        fault = Fault.LANDS_THEN_THROWS_AND_LOOK_THROWS;
        assertAll(
                () -> assertFalse(stage(), "no"),
                () -> assertEquals("diamond", old.get(CARRIED), "the old pack still has it"),
                () -> assertTrue(log.stream().anyMatch(line -> line.contains("could not be put in the staged pack")),
                        log.toString()));
    }

    /** A write that threw is a no at once, though a look would have shown it landed: sure is not decided by a guess. */
    @Test
    void aWriteThatLandedAndThrewSaysNoEvenIfALookWouldHaveShownIt() {
        badSlot = WORN;
        fault = Fault.LANDS_THEN_THROWS;
        assertFalse(stage(), log.toString());
    }

    @Test
    void aLogThatThrowsChangesNeitherTheYesNorTheNo() {
        logThrows = true;
        assertTrue(stage(), "yes");
        staged.clear();
        badSlot = HELD;
        fault = Fault.REFUSED;
        assertFalse(stage(), "no");
    }
}
