package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * The one answer to a companion's presence, from four facts about their body, one test per row of
 * {@link Presence#answer}'s table, then the combinations no caller makes. Expectations: the Epic 0 design, decision 37,
 * and the loop contract, section 3, the row {@code refused_unloaded}: away is asked first, so a body gone with its area
 * is away even while it is dead to the game, and not arrived is only for a companion that has not yet had a body.
 */
class PresenceTest {
    private static final boolean BODY = true;
    private static final boolean NO_BODY = false;
    private static final boolean GONE = true;
    private static final boolean NOT_GONE = false;
    private static final boolean DEAD = true;
    private static final boolean ALIVE = false;
    private static final boolean PLACE_KEPT = true;
    private static final boolean NO_PLACE_KEPT = false;

    @Test
    void noBodyAndNoPlaceKeptIsNotArrived() {
        assertEquals(Presence.NOT_ARRIVED, Presence.answer(NO_BODY, NOT_GONE, ALIVE, NO_PLACE_KEPT));
    }

    @Test
    void noBodyWithAPlaceKeptFromAnUnloadIsAway() {
        assertEquals(Presence.AWAY, Presence.answer(NO_BODY, NOT_GONE, ALIVE, PLACE_KEPT));
    }

    @Test
    void aBodyGoneWithItsAreaIsAway() {
        assertEquals(Presence.AWAY, Presence.answer(BODY, GONE, ALIVE, NO_PLACE_KEPT));
    }

    /** A body taken out with its area while its health is above 0 is dead to the game: away is asked first. */
    @Test
    void aBodyGoneWithItsAreaThatIsDeadToTheGameIsAway() {
        assertEquals(Presence.AWAY, Presence.answer(BODY, GONE, DEAD, NO_PLACE_KEPT));
    }

    @Test
    void aDeadBodyIsDead() {
        assertEquals(Presence.DEAD, Presence.answer(BODY, NOT_GONE, DEAD, NO_PLACE_KEPT));
    }

    @Test
    void aLiveBodyIsHere() {
        assertEquals(Presence.HERE, Presence.answer(BODY, NOT_GONE, ALIVE, NO_PLACE_KEPT));
    }

    /** No caller makes these: with no body there is no body to be gone or dead. Only the kept place is asked. */
    @Test
    void withNoBodyWhetherThatBodyIsGoneOrDeadIsNotAsked() {
        for (boolean gone : new boolean[] {NOT_GONE, GONE}) {
            for (boolean dead : new boolean[] {ALIVE, DEAD}) {
                assertEquals(Presence.NOT_ARRIVED, Presence.answer(NO_BODY, gone, dead, NO_PLACE_KEPT));
                assertEquals(Presence.AWAY, Presence.answer(NO_BODY, gone, dead, PLACE_KEPT));
            }
        }
    }

    /**
     * With a body the kept place is not asked. A place is kept with a body only inside the step that takes a body gone
     * with its area out of the world, so with gone; no caller makes it with a body that is not gone.
     */
    @Test
    void withABodyAPlaceKeptIsNotAsked() {
        assertEquals(Presence.AWAY, Presence.answer(BODY, GONE, ALIVE, PLACE_KEPT));
        assertEquals(Presence.AWAY, Presence.answer(BODY, GONE, DEAD, PLACE_KEPT));
        assertEquals(Presence.DEAD, Presence.answer(BODY, NOT_GONE, DEAD, PLACE_KEPT));
        assertEquals(Presence.HERE, Presence.answer(BODY, NOT_GONE, ALIVE, PLACE_KEPT));
    }
}
