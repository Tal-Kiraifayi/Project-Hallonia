package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.AskedOnce.Answer;
import org.junit.jupiter.api.Test;

/** Issue 511, beds: a companion lies down only after a yes with everything as it was; only a no closes the bed. */
class BedVerdictTest {
    @Test
    void itLiesDownOnlyAfterAYesWithEverythingAsItWas() {
        for (Answer answer : Answer.values()) {
            for (boolean stillGoing : new boolean[] {true, false}) {
                for (boolean asItWas : new boolean[] {true, false}) {
                    assertEquals(answer == Answer.YES && stillGoing && asItWas,
                            BedVerdict.after(answer, stillGoing, asItWas) == BedVerdict.LIE_DOWN,
                            answer + " " + stillGoing + " " + asItWas);
                }
            }
        }
    }

    /** "A no is heard first, whatever became of the block" (decision 14): else the bed would be asked about again. */
    @Test
    void aNoClosesTheBedForTheNightWhateverElseChanged() {
        for (boolean stillGoing : new boolean[] {true, false}) {
            for (boolean asItWas : new boolean[] {true, false}) {
                assertEquals(BedVerdict.CLOSED_FOR_THE_NIGHT, BedVerdict.after(Answer.NO, stillGoing, asItWas));
            }
        }
    }

    /** An owner who cannot be asked has refused nothing: the bed is open again in the next round. */
    @Test
    void anOwnerWhoCannotBeAskedLeavesTheBedForTheRoundOnly() {
        assertEquals(BedVerdict.LEFT_FOR_THE_ROUND, BedVerdict.after(Answer.NO_ANSWER, true, true));
        assertEquals(BedVerdict.LEFT_FOR_THE_ROUND, BedVerdict.after(Answer.NO_ANSWER, true, false));
    }

    @Test
    void aBedThatChangedDuringTheQuestionIsLeftAsOneTakenOnTheWay() {
        assertEquals(BedVerdict.LEFT_FOR_THE_ROUND, BedVerdict.after(Answer.YES, true, false));
    }

    @Test
    void withoutANoNothingIsRememberedOnceItIsNotGoingThere() {
        assertEquals(BedVerdict.NOT_WANTED, BedVerdict.after(Answer.YES, false, true));
        assertEquals(BedVerdict.NOT_WANTED, BedVerdict.after(Answer.NO_ANSWER, false, false));
    }

    /** The memory behind the two verdicts: a refused bed stays shut at each new look, the other opens again. */
    @Test
    void aRefusedBedStaysShutInTheNextRoundsAndOpensOnTheNextNight() {
        NightBeds beds = new NightBeds();
        Cell refused = new Cell(1, 64, 0);
        Cell notAsked = new Cell(2, 64, 0);
        beds.closeForTheNight(refused);
        beds.failed(notAsked);
        beds.newRound();
        assertFalse(beds.isOpen(refused));
        assertTrue(beds.isOpen(notAsked));
        beds.newRound();
        assertFalse(beds.isOpen(refused));
        beds.forget();
        assertTrue(beds.isOpen(refused));
    }
}
