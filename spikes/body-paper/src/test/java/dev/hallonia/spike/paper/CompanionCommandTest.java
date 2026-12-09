package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** The command's own lines that name the companion, written out in full. */
class CompanionCommandTest {
    /** The line after {@code /companion fresh} names the fresh companion by the name it is given, whatever it is. */
    @Test
    void theFreshReplyCarriesTheNameGiven() {
        assertEquals("Wren is as new: their starting kit, 8 bread and nothing else. What was in their pack is gone.",
                CompanionCommand.freshReply("Wren"));
    }
}
