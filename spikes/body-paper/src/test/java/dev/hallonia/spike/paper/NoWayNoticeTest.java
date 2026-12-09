package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.bukkit.Location;
import org.junit.jupiter.api.Test;

/**
 * The line told when a following companion cannot keep up, written out in full. A place needs no world here: only its
 * blocks are read.
 */
class NoWayNoticeTest {
    /** It names the companion by the name it is given, whatever it is. */
    @Test
    void theCannotKeepUpLineCarriesTheNameGiven() {
        assertEquals("Wren cannot keep up with you. They wait at 3 101 8.",
                NoWayNotice.cannotKeepUp("Wren", new Location(null, 3.5, 101.0, 8.5)));
    }
}
