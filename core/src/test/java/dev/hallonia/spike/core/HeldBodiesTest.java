package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The set of held body ids: what is added is held until it is dropped, and nothing else is held. */
class HeldBodiesTest {
    private static final UUID BODY = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-000000000002");

    private final HeldBodies held = new HeldBodies();

    @Test
    void anAddedIdIsHeld() {
        held.add(BODY);
        assertTrue(held.holds(BODY));
    }

    @Test
    void aDroppedIdIsNotHeld() {
        held.add(BODY);
        held.drop(BODY);
        assertFalse(held.holds(BODY));
    }

    @Test
    void anIdNeverAddedIsNotHeld() {
        held.add(BODY);
        assertFalse(held.holds(OTHER));
    }

    @Test
    void droppingAnIdNotHeldChangesNothing() {
        held.add(BODY);
        held.drop(OTHER);
        assertTrue(held.holds(BODY));
        assertFalse(held.holds(OTHER));
    }

    /** HeldBodies.java:8: "one set for the whole server"; :10: "taking the body out drops it" (that one only). */
    @Test
    void droppingOneBodyLeavesAnotherHeld() {
        held.add(BODY);
        held.add(OTHER);
        held.drop(BODY);
        assertFalse(held.holds(BODY));
        assertTrue(held.holds(OTHER));
    }
}
