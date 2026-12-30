package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.StartMode;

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

    /** The meal's leftovers that did not come over are told as not saved; the pack never is (it is staged first). */
    @Test
    void theFreshReplySaysWhenNotEverythingWasKept() {
        assertAll(
                () -> assertEquals(KEPT, CompanionCommand.freshReply("Wren", true)),
                () -> assertEquals(KEPT + " Not everything they carried could be saved.",
                        CompanionCommand.freshReply("Wren", false)));
    }

    /** A stopped fresh says they keep their pack and that what the companion was doing may have ended. */
    @Test
    void theStoppedFreshLineNamesTheCompanionAndPromisesOnlyWhatIsTrue() {
        assertEquals("Making Wren fresh did not work and was stopped: they keep their pack and stay as they"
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

    /** Confirmed by the owner, 2026-12-30: a normal start gives no kit, so its refusal does not say "once, with your first companion". */
    @Test
    void theKitRefusalOfANormalStartPromisesNoKit() {
        assertAll(
                () -> assertEquals("Only an operator can give Wren a kit: it is a test command.",
                        CompanionCommand.operatorOnlyKit(StartMode.NORMAL, "Wren")),
                () -> assertEquals(CompanionCommand.OPERATOR_ONLY_KIT.formatted("Wren"),
                        CompanionCommand.operatorOnlyKit(StartMode.DEMO, "Wren")));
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
