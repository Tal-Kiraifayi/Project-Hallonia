package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Expectations: the stored-record page, section 10.4, "A drag": until a dragged slot has changed the record gets the
 * pack with the slots as the drag will leave them; once one has changed, the pack as it is. Items are strings.
 */
class DragImageTest {
    private final DragImage<String> drag = new DragImage<>(Set.of(1, 2), Map.of(),
            Map.of(1, "log x3", 2, "log x3"), String::equals);

    @Test
    void whileNothingIsFilledTheDraggedSlotsAreAsTheDragWillLeaveThem() {
        Optional<Map<Integer, String>> end = drag.endState(Map.of(0, "bread"));
        assertEquals(Map.of(0, "bread", 1, "log x3", 2, "log x3"), end.orElseThrow());
    }

    @Test
    void oneSlotFilledMeansTheGameHasFilledAndThePackIsWrittenAsItIs() {
        assertTrue(drag.endState(Map.of(1, "log x3", 0, "bread")).isEmpty());
    }

    @Test
    void aSlotThatHoldsSomethingElseNowIsFilledToo() {
        assertTrue(drag.endState(Map.of(2, "plank")).isEmpty());
    }

    @Test
    void aSlotThatHeldAStackAndHoldsTheSameAmountAndDataIsNotFilledYet() {
        DragImage<String> onto = new DragImage<>(Set.of(1), Map.of(1, "log x2"), Map.of(1, "log x5"), String::equals);
        assertEquals(Map.of(1, "log x5"), onto.endState(Map.of(1, "log x2")).orElseThrow());
        assertTrue(onto.endState(Map.of(1, "log x5")).isEmpty());
        assertTrue(onto.endState(Map.of(1, "log x2 named")).isEmpty());
    }

    @Test
    void aSlotNotDraggedIsNeverTouched() {
        Map<Integer, String> end = drag.endState(Map.of(5, "stick")).orElseThrow();
        assertEquals("stick", end.get(5));
    }

    @Test
    void aDraggedSlotTheEventEmptiesIsTakenOutOfTheEndState() {
        DragImage<String> emptied = new DragImage<>(Set.of(3), Map.of(3, "log x1"), Map.of(), String::equals);
        assertEquals(Map.of(), emptied.endState(Map.of(3, "log x1")).orElseThrow());
    }
}
