package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** The join's lines and the trouble lines, written out in full. */
class JoinLinesTest {
    /** The welcome: the companion's name, then the adapter's help, as given. */
    @Test
    void theWelcomeLineReadsInFull() {
        assertEquals("Ranger is your companion. /companion follow | hold", JoinLines.welcome("Ranger",
                "/companion follow | hold"));
    }

    /** The welcome with no help: the companion's name and the one sentence, its full stop included. */
    @Test
    void theWelcomeLineWithNoHelpReadsInFull() {
        assertEquals("Ranger is your companion.", JoinLines.welcome("Ranger"));
    }

    /** The join rule's answer is named in words: lower case, each '_' a space. */
    @Test
    void theJoiningLineNamesTheAimInWords() {
        assertEquals("joining: more than a chunk away", JoinLines.joining(JoinRule.Aim.MORE_THAN_A_CHUNK_AWAY));
    }

    /** The owner's words, 2026-12-17, for a companion whose tick first throws. */
    @Test
    void theTroubleLineReadsInFull() {
        assertEquals("Ranger has run into a problem and may not respond.", JoinLines.inTrouble("Ranger"));
    }

    /** The owner's words, 2026-12-17, for a join that threw. */
    @Test
    void theCouldNotJoinLineReadsInFull() {
        assertEquals("Ranger could not join you because of a problem on the server. Leave and join again to try once"
                + " more.", JoinLines.couldNotJoin("Ranger"));
    }

    /** Each answer of the rule reads as its own words. */
    @Test
    void theJoiningLineReadsForEachAim() {
        assertEquals("joining: no kept place", JoinLines.joining(JoinRule.Aim.NO_KEPT_PLACE));
        assertEquals("joining: at the kept place", JoinLines.joining(JoinRule.Aim.AT_THE_KEPT_PLACE));
    }
}
