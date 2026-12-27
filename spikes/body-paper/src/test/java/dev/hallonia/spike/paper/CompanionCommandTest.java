package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The command's own lines that name the companion, written out in full. */
class CompanionCommandTest {
    private static final String KEPT = "Wren is as new: full health and food."
            + " Their new body appears beside you when there is ground for it."
            + " Their pack, what they wear and what they hold are theirs still, and there is no new kit.";

    /** The line after {@code /companion fresh} names the fresh companion by the name it is given, whatever it is. */
    @Test
    void theFreshReplyCarriesTheNameGiven() {
        assertEquals(KEPT, CompanionCommand.freshReply("Wren"));
    }

    /** What the new pack did not take is told, as a replacement tells it: dropped beside the owner, or not saved. */
    @Test
    void theFreshReplySaysWhatWasDroppedAndWhatWasNotSaved() {
        assertAll(
                () -> assertEquals(KEPT, CompanionCommand.freshReply("Wren", 0, 0)),
                () -> assertEquals(KEPT + " Some of it is on the ground beside you.",
                        CompanionCommand.freshReply("Wren", 2, 0)),
                () -> assertEquals(KEPT + " Not everything they carried could be saved.",
                        CompanionCommand.freshReply("Wren", 0, 1)),
                () -> assertEquals(KEPT + " Some of it is on the ground beside you."
                                + " Not everything they carried could be saved.",
                        CompanionCommand.freshReply("Wren", 1, 1)));
    }

    /** A stopped fresh says the pack was not touched and that what the companion was doing may have ended. */
    @Test
    void theStoppedFreshLineNamesTheCompanionAndPromisesOnlyWhatIsTrue() {
        assertEquals("Making Wren fresh did not work and was stopped: their pack was not touched and they stay as they"
                + " are. What they were doing may have ended.", CompanionCommand.freshStopped("Wren"));
    }

    /** Kit is a test command for operators, like fresh and mob. */
    @Test
    void theKitRefusalNamesTheCompanionAndTheHelpSaysWhoMayUseIt() {
        assertAll(
                () -> assertEquals("Only an operator can give Wren the kit again: it is a test command. You have it once,"
                        + " with your first companion.", CompanionCommand.OPERATOR_ONLY_KIT.formatted("Wren")),
                () -> assertTrue(CompanionCommand.HELP.contains("kit and fresh are test commands for operators"),
                        CompanionCommand.HELP));
    }

    /** The help no longer says the pack is gone, and does not promise a kit. */
    @Test
    void theHelpSaysFreshKeepsThePackAndGivesNoKit() {
        assertAll(
                () -> assertTrue(CompanionCommand.HELP.contains("their pack and what they wear stay theirs, and no new kit"),
                        CompanionCommand.HELP),
                () -> assertFalse(CompanionCommand.HELP.contains("was in their pack is gone"), CompanionCommand.HELP));
    }
}
