package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * A {@code give_order} call's inputs (loop contract, section 1), and its {@code model} by section 5: cut at 64
 * characters; not text, it counts as not given; it never refuses an order.
 */
class GiveOrderCallTest {
    @Test
    void theEventTheWordAndTheWordsOwnArgumentsAreReadApart() {
        GiveOrderCall call = GiveOrderCall.read(Map.of("event_id", "3-1", "word", "Gather", "kind", "wood", "count", 4L,
                "model", "a-model"));
        assertEquals("3-1", call.eventId());
        assertEquals(Optional.of(OrderWord.GATHER), call.word());
        assertEquals(Map.of("kind", "wood", "count", 4L), call.arguments());
        assertEquals(Optional.of("a-model"), call.model());
    }

    @Test
    void anEventIdThatIsNotTextIsNone() {
        assertNull(GiveOrderCall.read(Map.of("event_id", 31L, "word", "hold")).eventId());
        assertNull(GiveOrderCall.read(Map.of("word", "hold")).eventId());
    }

    @Test
    void aWordOutsideTheListIsNone() {
        assertEquals(Optional.empty(), GiveOrderCall.read(Map.of("event_id", "3-1", "word", "come")).word());
        assertEquals(Optional.empty(), GiveOrderCall.read(Map.of("event_id", "3-1")).word());
    }

    @Test
    void aModelLongerThan64CharactersIsCutAt64() {
        String long80 = "m".repeat(80);
        assertEquals(Optional.of("m".repeat(64)), GiveOrderCall.read(Map.of("event_id", "1-1", "word", "hold", "model", long80)).model());
        String exactly64 = "n".repeat(64);
        assertEquals(Optional.of(exactly64), GiveOrderCall.read(Map.of("event_id", "1-1", "word", "hold", "model", exactly64)).model());
    }

    /** Contract, section 3 (Proposed): a null input counts as left out, for every input. */
    @Test
    void aNullEventWordOrModelCountsAsLeftOut() {
        Map<String, Object> inputs = new java.util.HashMap<>();
        inputs.put("event_id", null);
        inputs.put("word", null);
        inputs.put("model", null);
        GiveOrderCall call = GiveOrderCall.read(inputs);
        assertNull(call.eventId());
        assertEquals(Optional.empty(), call.word());
        assertEquals(Optional.empty(), call.model());
        assertEquals(Map.of(), call.arguments());
    }

    @Test
    void aModelThatIsNotTextCountsAsNotGivenAndIsNoArgument() {
        GiveOrderCall call = GiveOrderCall.read(Map.of("event_id", "1-1", "word", "hold", "model", 42L));
        assertEquals(Optional.empty(), call.model());
        assertEquals(Map.of(), call.arguments());
    }
}
