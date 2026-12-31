package dev.hallonia.spike.paper.companion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.Triage;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * A companion's standing order. No owner and no body are needed here: none of what is tested asks either anything.
 */
class StanceTest {
    /**
     * Stance.java:37, an order obeyed is "The order from now on". Catches an order that is not kept, and a following
     * that does not go by the order kept.
     */
    @Test
    void anOrderObeyedIsTheOrderFromThenOn() {
        Stance stance = new Stance(null);

        stance.obeyed(Stance.Order.HOLD);
        assertEquals(Stance.Order.HOLD, stance.order());
        assertFalse(stance.isFollowing());

        stance.obeyed(Stance.Order.FOLLOW);
        assertEquals(Stance.Order.FOLLOW, stance.order());
        assertTrue(stance.isFollowing());
    }

    /**
     * Stance.java:16, an order's word is "The word the owner gives it by", and the Paper README's commands:
     * {@code /companion follow} and {@code /companion hold}. Catches the two words swapped, and both orders given one
     * word.
     */
    @Test
    void eachOrdersWordIsTheOneTheOwnerTypes() {
        assertEquals("follow", Stance.Order.FOLLOW.word());
        assertEquals("hold", Stance.Order.HOLD.word());
    }

    /**
     * Stance.java:16, an order's word is the one "which the triage table knows it by", and the Paper README's
     * commands: follow and hold are "Obeyed at once". Catches a word the triage table does not know, which the
     * companion would answer by asking its owner, and one it would put off.
     */
    @Test
    void theTriageTableKnowsEachOrdersWordAsOneToDoNow() {
        for (Stance.Order order : Stance.Order.values()) {
            assertEquals(Optional.of(Triage.Quadrant.DO), Triage.quadrantOf(order.word()), order.name());
        }
    }

    /**
     * Stance.java:57, brought beside its owner: "with none ... it stays. True if moved". Catches a move tried with no
     * standing place: the steering here is null, so asking it anything throws.
     */
    @Test
    void withNoStandingPlaceItStaysAndTheSteeringIsNotAsked() {
        assertFalse(new Stance(null).moveTo(null, null));
    }
}
