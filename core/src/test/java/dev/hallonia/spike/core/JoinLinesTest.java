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

    /** The line for a companion whose tick first throws. */
    @Test
    void theTroubleLineReadsInFull() {
        assertEquals("Ranger has run into a problem and may not respond.", JoinLines.inTrouble("Ranger"));
    }

    /** The owner's words of 2026-12-30, word for word. */
    @Test
    void theLineForARefusedBodyIsTheOwnersWords() {
        assertEquals("Wren can't appear here: something on this server, probably a plugin or a mod, doesn't allow it."
                + " They'll keep trying.", JoinLines.bodyRefused("Wren"));
    }

    /** The line for a companion given a new body where it stands. */
    @Test
    void theReplacementLineReadsInFull() {
        assertEquals("Ranger could not recover, so a new Ranger has taken their place. They have everything the old"
                + " one carried.", JoinLines.replaced("Ranger"));
    }

    @Test
    void theReplacementLineWithNothingElseIsTheShortOne() {
        assertEquals(JoinLines.replaced("Ranger"), JoinLines.replaced("Ranger", false, 0, 0));
    }

    @Test
    void theReplacementLineSaysTheWorkIsForgottenWhenTheOldOneHadAnErrandOrABacklog() {
        assertEquals("Ranger could not recover, so a new Ranger has taken their place. They have everything the old"
                + " one carried. Their work is forgotten, so ask them again.",
                JoinLines.replaced("Ranger", true, 0, 0));
    }

    @Test
    void theReplacementLineSaysSomeIsOnTheGroundWhenSomethingWasDropped() {
        assertEquals("Ranger could not recover, so a new Ranger has taken their place. They have everything the old"
                + " one carried. Some of it is on the ground beside you.",
                JoinLines.replaced("Ranger", false, 2, 0));
    }

    @Test
    void theReplacementLineWithWorkAndDropsHasTheWorkSentenceFirst() {
        assertEquals("Ranger could not recover, so a new Ranger has taken their place. They have everything the old"
                + " one carried. Their work is forgotten, so ask them again. Some of it is on the ground beside you.",
                JoinLines.replaced("Ranger", true, 1, 0));
    }

    @Test
    void theReplacementLineDoesNotClaimEverythingWasCarriedWhenSomethingWasLost() {
        assertEquals("Ranger could not recover, so a new Ranger has taken their place. Not everything the old one"
                + " carried could be saved.", JoinLines.replaced("Ranger", false, 0, 1));
    }

    @Test
    void theReplacementLineWithEverythingThatCanHappenKeepsTheOrder() {
        assertEquals("Ranger could not recover, so a new Ranger has taken their place. Not everything the old one"
                + " carried could be saved. Their work is forgotten, so ask them again. Some of it is on the ground"
                + " beside you.", JoinLines.replaced("Ranger", true, 3, 2));
    }

    @Test
    void theResetLineReadsInFull() {
        assertEquals("Ranger kept running into a problem and was reset on the spot. They still have everything they"
                + " carry.", JoinLines.reset("Ranger"));
    }

    /** The line for a join that threw. */
    @Test
    void theCouldNotJoinLineReadsInFull() {
        assertEquals("Ranger could not join you because of a problem on the server. Leave and join again to try once"
                + " more.", JoinLines.couldNotJoin("Ranger"));
    }

    /** The line of the stored-record page, section 10.3, for a record that cannot be read. */
    @Test
    void theLinesOfAPackThatCannotBeReadReadInFullForEachCause() {
        assertEquals("Ranger's saved pack can't be read: it was saved by a newer version of the server. That isn't"
                + " supported, so they came with an empty pack.",
                JoinLines.cannotReadWhatTheyCarry("Ranger", Reading.Cause.NEWER_FORMAT));
        assertEquals("Ranger's saved pack can't be read: it is not in a form this version of the server knows. That"
                + " isn't supported, so they came with an empty pack.",
                JoinLines.cannotReadWhatTheyCarry("Ranger", Reading.Cause.NOT_OUR_SHAPE));
    }

    @Test
    void theLogLineNamesTheReasonCodeBothFormatsTheOwnerAndWhereTheOldBytesAre() {
        assertEquals("the saved pack of owner 7 cannot be read, and the companion came with an empty pack and no kit:"
                + " reason newer-format, format found 99, format known " + CompanionRecord.FORMAT
                + "; the old bytes are set aside under k",
                JoinLines.unreadablePackForTheLog(Reading.newer("format 99", 99), "owner 7", "set aside under k"));
        assertEquals("the saved pack of owner 7 cannot be read, and the companion came with an empty pack and no kit:"
                + " reason not-our-shape, format found none, format known " + CompanionRecord.FORMAT
                + "; the old bytes are dropped",
                JoinLines.unreadablePackForTheLog(Reading.unreadable("no format number"), "owner 7", "dropped"));
    }

    @Test
    void theLineOfAPackAsAtTheLastSaveReadsInFull() {
        assertEquals("Ranger's pack is as it was at your last save.", JoinLines.asAtTheLastSave("Ranger"));
    }

    @Test
    void theLogLineOfACompanionPutBackReadsInFull() {
        assertEquals("joining: their companion is put back to what the stored record holds", JoinLines.PUT_BACK);
    }

    /** Each answer of the rule reads as its own words. */
    @Test
    void theJoiningLineReadsForEachAim() {
        assertEquals("joining: no kept place", JoinLines.joining(JoinRule.Aim.NO_KEPT_PLACE));
        assertEquals("joining: at the kept place", JoinLines.joining(JoinRule.Aim.AT_THE_KEPT_PLACE));
    }

    /** One item of the pack that cannot be read, in the companion's voice. The wording is Proposed. */
    @Test
    void theLineOfOneUnreadItemReadsInFull() {
        assertEquals("I can't read 1 of the things in my pack, so I'm keeping it safe but can't show it. It may come"
                + " back when the server has what it was made with.", JoinLines.cannotReadSomeOfWhatTheyCarry(1));
    }

    @Test
    void theLineOfSeveralUnreadItemsIsInThePlural() {
        assertEquals("I can't read 3 of the things in my pack, so I'm keeping them safe but can't show them. They may"
                + " come back when the server has what they were made with.",
                JoinLines.cannotReadSomeOfWhatTheyCarry(3));
    }

    @Test
    void theLogLineOfOneUnreadItemSaysTheBytesAreKeptAndWhatUsuallyCausesIt() {
        assertEquals("the stored record of owner 42 has 1 item that could not be read; its bytes are kept in the record"
                + " and written back as they were; usual causes are an item of a data pack, a plugin or a newer"
                + " version that is not on the server now", JoinLines.unreadItemsForTheLog(1, "owner 42"));
    }

    @Test
    void theLogLineOfSeveralUnreadItemsCountsThemInThePlural() {
        assertEquals("the stored record of owner 42 has 3 items that could not be read; their bytes are kept in the"
                + " record and written back as they were; usual causes are an item of a data pack, a plugin or a newer"
                + " version that is not on the server now", JoinLines.unreadItemsForTheLog(3, "owner 42"));
    }
}
