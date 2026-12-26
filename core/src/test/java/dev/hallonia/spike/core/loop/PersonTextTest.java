package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;
import org.junit.jupiter.api.Test;

/** The form of a text written by a person (loop contract, section 2). */
class PersonTextTest {
    /**
     * Contract section 2 (line 79): "{@code from} is {@code owner} for the companion's owner and {@code player} for
     * anyone else", in the object {"text", "from", "cut"} (line 76). A player's text marked as the owner's would
     * be trusted as an instruction.
     */
    @Test
    void aPlayersTextIsAnObjectMarkedAsFromAPlayer() {
        assertEquals(Map.of("text", "hello", "from", "player", "cut", false),
                new PersonText("hello", PersonText.Writer.PLAYER, false).toMap());
    }
}
