package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigInteger;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * An order's words and arguments, by the loop contract's section 3, "Arguments and letter case", with open points b and
 * c. Expected values are read from the contract's table and the typed command's usage line ("a count from 1 to 256, 8
 * if you give none").
 */
class OrderTest {
    private static Optional<Order> gather(Map<String, ?> arguments) {
        return Order.checked(OrderWord.GATHER, arguments);
    }

    /** The arguments given, name and value in turn; a value may be null, as JSON's null reads. */
    private static Map<String, Object> given(Object... namesAndValues) {
        Map<String, Object> arguments = new HashMap<>();
        for (int i = 0; i < namesAndValues.length; i += 2) {
            arguments.put((String) namesAndValues[i], namesAndValues[i + 1]);
        }
        return arguments;
    }

    // ---- a null input counts as left out (contract, section 3; Proposed) ----

    @Test
    void aCountOfNullWithGatherIsLeftOutAndGivesTheDefault() {
        assertEquals(Optional.of(new Order(OrderWord.GATHER, Order.Kind.WOOD, 8)), gather(given("kind", "wood", "count", null)));
    }

    @Test
    void aKindOfNullWithGatherIsAMissingArgument() {
        assertTrue(gather(given("kind", null)).isEmpty());
        assertTrue(gather(given("kind", null, "count", 4L)).isEmpty());
    }

    @Test
    void aKindOrCountOfNullWithAWordThatTakesNoneIsNoArgument() {
        assertEquals(Optional.of(new Order(OrderWord.FOLLOW, null, 0)), Order.checked(OrderWord.FOLLOW, given("kind", null)));
        assertEquals(Optional.of(new Order(OrderWord.HOLD, null, 0)), Order.checked(OrderWord.HOLD, given("count", null)));
        assertEquals(Optional.of(new Order(OrderWord.NO_CHANGE, null, 0)),
                Order.checked(OrderWord.NO_CHANGE, given("kind", null, "count", null)));
    }

    /** Every key, known or not: a null value is left out first, and what remains is checked. */
    @Test
    void anUnknownKeyWithANullValueIsNoArgument() {
        assertEquals(Optional.of(new Order(OrderWord.HOLD, null, 0)), Order.checked(OrderWord.HOLD, given("speed", null)));
        assertEquals(Optional.of(new Order(OrderWord.GATHER, Order.Kind.WOOD, 8)), gather(given("kind", "wood", "speed", null)));
    }

    @Test
    void anUnknownKeyWithAValueIsABadArgument() {
        assertTrue(Order.checked(OrderWord.RESUME, given("speed", 2L)).isEmpty());
    }

    @Test
    void aCountOf8Point5IsBad() {
        assertTrue(gather(given("kind", "wood", "count", 8.5)).isEmpty());
    }

    @Test
    void theFiveWordsAreKnownWithoutRegardToLetterCase() {
        assertEquals(Optional.of(OrderWord.FOLLOW), OrderWord.of("FOLLOW"));
        assertEquals(Optional.of(OrderWord.HOLD), OrderWord.of("Hold"));
        assertEquals(Optional.of(OrderWord.GATHER), OrderWord.of("gather"));
        assertEquals(Optional.of(OrderWord.RESUME), OrderWord.of("rEsUmE"));
        assertEquals(Optional.of(OrderWord.NO_CHANGE), OrderWord.of("no_change"));
        assertEquals(Optional.of(OrderWord.NO_CHANGE), OrderWord.of("NO_CHANGE"));
    }

    /** Open point b: every other word is outside the list, the demo's other typed words included. */
    @Test
    void everyOtherWordIsOutsideTheList() {
        for (Object word : List.of("come", "craft", "smelt", "backlog", "drop", "hunger", "swing", "pose", "skin", "kit",
                "pack", "trade", "mob", "fresh", "ask", "stop", "", "follow ", "NO CHANGE", 1L, true, Map.of())) {
            assertTrue(OrderWord.of(word).isEmpty(), "taken as an order word: " + word);
        }
        assertTrue(OrderWord.of(null).isEmpty());
    }

    @Test
    void gatherWithNoCountGathersTheTypedCommandsDefaultOf8() {
        assertEquals(Optional.of(new Order(OrderWord.GATHER, Order.Kind.WOOD, 8)), gather(Map.of("kind", "wood")));
    }

    @Test
    void gatherTakesWoodOrCropsWithoutRegardToLetterCase() {
        assertEquals(Optional.of(new Order(OrderWord.GATHER, Order.Kind.CROPS, 4)), gather(Map.of("kind", "Crops", "count", 4L)));
        assertEquals(Optional.of(new Order(OrderWord.GATHER, Order.Kind.WOOD, 8)), gather(Map.of("kind", "WOOD")));
    }

    @Test
    void gatherTakesACountFrom1To256() {
        assertEquals(1, gather(Map.of("kind", "wood", "count", 1L)).orElseThrow().count());
        assertEquals(256, gather(Map.of("kind", "wood", "count", 256L)).orElseThrow().count());
        assertEquals(12, gather(Map.of("kind", "wood", "count", 12)).orElseThrow().count());
        assertEquals(12, gather(Map.of("kind", "wood", "count", BigInteger.valueOf(12))).orElseThrow().count());
    }

    /** JSON Schema's "integer" (the tool's input schema) is any number with no fraction: 8.0 is the whole number 8. */
    @Test
    void aCountWrittenWithANoughtFractionIsTheWholeNumber() {
        assertEquals(8, gather(Map.of("kind", "wood", "count", 8.0)).orElseThrow().count());
    }

    /** "A missing, unknown or out-of-range argument": refused_bad_argument. */
    @Test
    void aMissingUnknownOrOutOfRangeArgumentIsBad() {
        assertTrue(gather(Map.of()).isEmpty(), "no kind");
        assertTrue(gather(Map.of("count", 4L)).isEmpty(), "a count and no kind");
        assertTrue(gather(Map.of("kind", "stone")).isEmpty(), "an unknown kind");
        assertTrue(gather(Map.of("kind", 3L)).isEmpty(), "a kind that is not text");
        for (Object count : List.of(0L, 257L, -1L, 8.5, "8", true, BigInteger.TWO.pow(70), Double.NaN)) {
            assertTrue(gather(Map.of("kind", "wood", "count", count)).isEmpty(), "count " + count);
        }
    }

    /** "An argument a word does not take is refused, not ignored." */
    @Test
    void anArgumentAWordDoesNotTakeIsBad() {
        assertTrue(Order.checked(OrderWord.FOLLOW, Map.of("kind", "wood")).isEmpty());
        assertTrue(Order.checked(OrderWord.HOLD, Map.of("count", 3L)).isEmpty());
        assertTrue(Order.checked(OrderWord.RESUME, Map.of("anything", "x")).isEmpty());
        assertTrue(Order.checked(OrderWord.NO_CHANGE, Map.of("kind", "crops")).isEmpty());
        assertTrue(gather(Map.of("kind", "wood", "speed", 2L)).isEmpty());
    }

    @Test
    void theWordsThatTakeNoArgumentsPassWithNone() {
        for (OrderWord word : List.of(OrderWord.FOLLOW, OrderWord.HOLD, OrderWord.RESUME, OrderWord.NO_CHANGE)) {
            assertEquals(Optional.of(new Order(word, null, 0)), Order.checked(word, Map.of()));
        }
    }
}
