package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import org.junit.jupiter.api.Test;

/** P1's note of who was kicked for a second login, over plain ids: what the platform's events do with it is theirs. */
class SecondLoginNotesTest {
    private static final UUID ANN = new UUID(0, 1);
    private static final UUID BO = new UUID(0, 2);
    private final SecondLoginNotes notes = new SecondLoginNotes();

    @Test
    void aKickThenTheQuitIsALeaveForASecondLogin() {
        notes.kickedForSecondLogin(ANN);
        assertTrue(notes.takeAtQuit(ANN));
    }

    @Test
    void aQuitWithNoKickIsAnOrdinaryLeave() {
        assertFalse(notes.takeAtQuit(ANN));
    }

    /** A kick another plugin cancels later must not mark a later, ordinary quit. */
    @Test
    void aKickWithNoQuitThenAJoinThenAQuitIsAnOrdinaryLeave() {
        notes.kickedForSecondLogin(ANN);
        notes.joined(ANN);
        assertFalse(notes.takeAtQuit(ANN));
    }

    /** The note is removed at the quit: a second quit with no kick between is ordinary. */
    @Test
    void theNoteIsRemovedAtTheQuit() {
        notes.kickedForSecondLogin(ANN);
        assertTrue(notes.takeAtQuit(ANN));
        assertFalse(notes.takeAtQuit(ANN));
    }

    @Test
    void aJoinOfAnotherIdKeepsTheNote() {
        notes.kickedForSecondLogin(ANN);
        notes.joined(BO);
        assertTrue(notes.takeAtQuit(ANN));
    }

    @Test
    void twoPlayersAreNotedEachOnTheirOwn() {
        notes.kickedForSecondLogin(ANN);
        assertFalse(notes.takeAtQuit(BO), "the other player's quit");
        assertTrue(notes.takeAtQuit(ANN), "the kicked player's quit");
        notes.kickedForSecondLogin(BO);
        notes.kickedForSecondLogin(ANN);
        notes.joined(BO);
        assertFalse(notes.takeAtQuit(BO), "the one who joined again");
        assertTrue(notes.takeAtQuit(ANN), "the one who did not");
    }

    @Test
    void aSecondKickForTheSameIdIsStillOneNote() {
        notes.kickedForSecondLogin(ANN);
        notes.kickedForSecondLogin(ANN);
        assertTrue(notes.takeAtQuit(ANN));
        assertFalse(notes.takeAtQuit(ANN));
    }
}
